"""MeAJOR v2.0 (Zenodo, CC BY 4.0) -> corpus C independiente: correos historicos con etiqueta BINARIA AGREGADA de los autores.

Hallazgo verificado en esta descarga: la columna `source` solo contiene trec5, trec6 y trec7 (corpus de SPAM TREC 2005-2007), no las cinco
fuentes descritas. Por eso la etiqueta positiva se registra como NO_DESEADO_SEGUN_FUENTE (spam/fraude/phishing agregados), nunca como
phishing. Minimizacion de datos: no se copian remitente, destinatario, dominios ni URLs al derivado. Se lee en streaming (CSV oficial;
el Parquet exige pyarrow, no instalado).

  python -m incidesec_ia.corpus.meajor [--raiz ...]"""
from __future__ import annotations

import argparse
import csv
from collections import Counter
from pathlib import Path

from .comun import escribir_jsonl, guardar_manifiesto, huella, leer_obtencion, manifiesto, redactar_contactos, registro, verificar_archivo
from .descarga import RAIZ_POR_DEFECTO

ARCHIVO = "meajor_cleaned_preprocessed.csv"
COLUMNAS_MINIMAS = ("subject", "body", "language", "source", "label")
ETIQUETAS = {"1.0": "NO_DESEADO_SEGUN_FUENTE", "1": "NO_DESEADO_SEGUN_FUENTE", "0.0": "DESEADO_SEGUN_FUENTE", "0": "DESEADO_SEGUN_FUENTE"}
MAX_TEXTO = 100_000


def convertir(filas, procedencia: str):
    """Generador: (registro | None, motivo_exclusion | None). Id estable = posicion en el CSV oficial (no hay id propio)."""
    vistos = set()
    for i, f in enumerate(filas, start=1):
        lab = (f.get("label") or "").strip()
        texto = "\n\n".join(x for x in ((f.get("subject") or "").strip(), (f.get("body") or "").strip()) if x)
        if lab not in ETIQUETAS:
            yield None, "etiqueta_original_invalida_o_vacia"
            continue
        if not texto:
            yield None, "sin_texto"
            continue
        texto, sustituciones = redactar_contactos(texto)  # TREC trae direcciones y URLs reales: no se copian al derivado
        truncado = len(texto) > MAX_TEXTO
        if truncado:
            texto = texto[:MAX_TEXTO]
        h = huella(texto)
        if h in vistos:
            yield None, "duplicado_exacto_texto_normalizado"
            continue
        vistos.add(h)
        src = (f.get("source") or "").strip() or "DESCONOCIDA"
        yield registro(
            id_ejemplo=f"MEA-{i:06d}", texto=texto, corpus="C", fuente="CORREO", tipo_ejemplo="PUBLICO", procedencia=procedencia,
            grupo_escenario=f"MEA:{src}:{h[:16]}", idioma=(f.get("language") or "").strip() or "desconocido", etiqueta_original=ETIQUETAS[lab],
            estado_revision_etiqueta="AGREGADA_POR_LOS_AUTORES_SPAM_FRAUDE_PHISHING_SIN_REVISAR",
            metadatos={"subfuente_original": src, "fila_csv": i, "url_count": (f.get("url_count") or "")[:10],
                       "attachment_count": (f.get("attachment_count") or "")[:10], "contactos_redactados": sustituciones,
                       "truncado": truncado}), None


def importar(raiz=RAIZ_POR_DEFECTO) -> dict:
    raiz = Path(raiz)
    ob = leer_obtencion(raiz, "meajor")
    ruta = verificar_archivo(raiz, ob, ARCHIVO)
    csv.field_size_limit(50 * 1024 * 1024)
    excl, regs, n = Counter(), [], 0
    proc = f"MeAJOR v{ob['version']} doi:{ob['doi']} ({ob['licencia']}) archivo '{ARCHIVO}'"
    with open(ruta, encoding="utf-8", newline="") as f:
        r = csv.DictReader(f)
        faltan = [c for c in COLUMNAS_MINIMAS if c not in (r.fieldnames or [])]
        if faltan:
            raise ValueError(f"MeAJOR: faltan columnas {faltan}")
        def contar(it):
            nonlocal n
            for x in it:
                n += 1
                yield x
        for reg, motivo in convertir(contar(r), proc):
            if reg is None:
                excl[motivo] += 1
            else:
                regs.append(reg)
    d = raiz / "meajor" / "derivado"
    sha = escribir_jsonl(regs, d / "meajor_v2.jsonl")
    sub = Counter((x["metadatos"]["subfuente_original"], x["etiqueta_original"]) for x in regs)
    m = manifiesto("meajor", ob, conteo_fuente=n, filas=regs, excluidos=excl, sha256_derivado=sha, ruta_derivado=d / "meajor_v2.jsonl",
                   extra={"tarea": "binaria agregada deseado / no deseado (spam, fraude y phishing juntos); NO es phishing estricto",
                          "subfuente_x_etiqueta": {f"{a}|{b}": c for (a, b), c in sorted(sub.items())},
                          "discrepancias": ["la descripcion publica cita 5 fuentes; esta descarga solo contiene trec5, trec6 y trec7"],
                          "minimizacion": "remitente, destinatario y dominios no se copian; URLs y direcciones de correo DENTRO del texto se "
                                          "sustituyen por <URL> y <CORREO>",
                          "registros_con_contactos_redactados": sum(1 for x in regs if x["metadatos"]["contactos_redactados"]),
                          "registros_truncados_a_100000_caracteres": sum(1 for x in regs if x["metadatos"]["truncado"]),
                          "publicado": {"registros": 108685}})
    guardar_manifiesto(m, d)
    return m


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    m = importar(p.parse_args(argv).raiz)
    print(f"OK fuente={m['conteo_fuente']} importados={m['importados']} excluidos={m['excluidos_por_motivo']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
