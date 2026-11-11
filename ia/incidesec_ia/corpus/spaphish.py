"""SpaPhish v5 (Mendeley, CC BY 4.0) -> corpus B independiente de DETECCION BINARIA DE PHISHING EN ESPANOL.

Etiqueta original `Label` (1 phishing, 0 legitimo, asignada por los autores). Un correo legitimo NO es un "evento benigno" de IncideSec.
Discrepancia registrada: el README dice CSV separado por ';' pero el archivo publicado usa ','. Se exige el encabezado esperado.
No se guardan URLs ni nombres de adjuntos en el derivado (solo conteos); el texto (asunto + cuerpo) se conserva tal cual para el experimento.

  python -m incidesec_ia.corpus.spaphish [--raiz ...]"""
from __future__ import annotations

import argparse
import csv
from collections import Counter
from pathlib import Path

from .comun import deduplicar_exactos, escribir_jsonl, guardar_manifiesto, leer_obtencion, manifiesto, registro, verificar_archivo
from .descarga import RAIZ_POR_DEFECTO

ARCHIVO = "Spaphish dataset - DiB.csv"
COLUMNAS_MINIMAS = ("hash", "subject", "body", "date", "url_count", "attachments_count", "hops_count", "Label")
PERSUASION = ("authority", "social_proof", "liking_similarity_deception", "commitment_integrity_reciprocation", "distraction")
ETIQUETAS = {"1": "PHISHING_SEGUN_FUENTE", "0": "LEGITIMO_SEGUN_FUENTE"}


def leer(ruta: Path) -> tuple[list[dict], list[str]]:
    csv.field_size_limit(50 * 1024 * 1024)
    with open(ruta, encoding="utf-8-sig", newline="") as f:
        r = csv.DictReader(f)
        faltan = [c for c in COLUMNAS_MINIMAS if c not in (r.fieldnames or [])]
        if faltan:
            raise ValueError(f"SpaPhish: faltan columnas {faltan}")
        return list(r), list(r.fieldnames)


def _entero(v) -> int | None:
    try:
        return int(float(v))
    except (TypeError, ValueError):
        return None


def convertir(filas: list[dict], procedencia: str) -> tuple[list[dict], Counter]:
    excl, salida = Counter(), []
    for f in filas:
        lab = (f.get("Label") or "").strip()
        texto = "\n\n".join(x for x in ((f.get("subject") or "").strip(), (f.get("body") or "").strip()) if x)
        if lab not in ETIQUETAS:
            excl["etiqueta_original_invalida"] += 1
            continue
        if not texto:
            excl["sin_texto"] += 1
            continue
        if not (f.get("hash") or "").strip():
            excl["sin_identificador"] += 1
            continue
        h = f["hash"].strip()
        salida.append(registro(
            id_ejemplo=f"SPA-{h}", texto=texto, corpus="B", fuente="CORREO", tipo_ejemplo="PUBLICO", procedencia=procedencia, grupo_escenario=f"SPA:{h}",
            idioma="es", etiqueta_original=ETIQUETAS[lab], estado_revision_etiqueta="ETIQUETA_DE_LOS_AUTORES_NO_REVISADA_POR_INCIDESEC",
            metadatos={"hash_original": h, "fecha": (f.get("date") or "")[:40], "url_count": _entero(f.get("url_count")),
                       "attachments_count": _entero(f.get("attachments_count")), "hops_count": _entero(f.get("hops_count")),
                       "persuasion_consenso": {p: _entero(f.get(p)) for p in PERSUASION}}))
    return salida, excl


def importar(raiz=RAIZ_POR_DEFECTO) -> dict:
    raiz = Path(raiz)
    ob = leer_obtencion(raiz, "spaphish")
    ruta = verificar_archivo(raiz, ob, ARCHIVO)
    filas, columnas = leer(ruta)
    proc = f"SpaPhish v{ob['version']} doi:{ob['doi']} ({ob['licencia']}) archivo '{ARCHIVO}'"
    regs, excl = convertir(filas, proc)
    if len({r["id_ejemplo"] for r in regs}) != len(regs):
        raise ValueError("SpaPhish: identificador 'hash' repetido en la fuente")
    unicas, dup = deduplicar_exactos(regs)
    excl["duplicado_exacto_texto_normalizado"] += len(dup)
    d = raiz / "spaphish" / "derivado"
    sha = escribir_jsonl(unicas, d / "spaphish_v5.jsonl")
    m = manifiesto("spaphish", ob, conteo_fuente=len(filas), filas=unicas, excluidos=excl, sha256_derivado=sha, ruta_derivado=d / "spaphish_v5.jsonl",
                   extra={"tarea": "deteccion binaria de phishing en espanol (corpus B, independiente)", "columnas_fuente": len(columnas),
                          "discrepancias": ["README indica separador ';' y el CSV publicado usa ','"],
                          "anonimizacion": "segun los autores; no verificada por IncideSec. El TEXTO conserva las URLs y direcciones tal como las "
                                           "publicaron los autores (el experimento usa el texto exacto); nunca se abren. Las columnas urls y "
                                           "attachments_types no se copian. Derivado solo en almacenamiento privado",
                          "publicado": {"registros": 1395, "phishing": 731, "legitimos": 664}})
    guardar_manifiesto(m, d)
    return m


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    m = importar(p.parse_args(argv).raiz)
    print(f"OK fuente={m['conteo_fuente']} importados={m['importados']} excluidos={m['excluidos_por_motivo']} etiquetas={m['por_etiqueta_original']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
