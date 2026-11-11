"""EuRepoC Global Dataset v1.3.2 (Zenodo, CC BY-NC 4.0: USO NO COMERCIAL) -> parte del corpus A (incidentes publicos), separado de VCDB.

Solo el archivo principal (un registro por incidente). Los archivos de receptores, atribuciones y diadas NO se importan como incidentes.
Texto = nombre + descripcion publicados por EuRepoC (no se redacta nada). incident_type y MITRE se guardan como METADATOS, no como etiquetas
IncideSec. Discrepancia: la ficha cita 3 416 incidentes; el CSV publicado tiene las filas que informe el manifiesto.

  python -m incidesec_ia.corpus.eurepoc [--raiz ...]"""
from __future__ import annotations

import argparse
import csv
from collections import Counter
from pathlib import Path

from .comun import deduplicar_exactos, escribir_jsonl, guardar_manifiesto, leer_obtencion, manifiesto, registro, verificar_archivo
from .descarga import RAIZ_POR_DEFECTO

ARCHIVO = "eurepoc_global_dataset_1_3.csv"
COLUMNAS_MINIMAS = ("incident_id", "name", "description", "start_date", "incident_type", "receiver_country", "mitre_initial_access", "mitre_impact")


def convertir(filas, procedencia: str):
    excl, salida, vistos = Counter(), [], set()
    for f in filas:
        iid = (f.get("incident_id") or "").strip()
        texto = "\n\n".join(x for x in ((f.get("name") or "").strip(), (f.get("description") or "").strip()) if x)
        if not iid:
            excl["sin_identificador"] += 1
            continue
        if iid in vistos:
            excl["incident_id_repetido"] += 1
            continue
        if not (f.get("description") or "").strip():
            excl["sin_descripcion"] += 1
            continue
        vistos.add(iid)
        salida.append(registro(
            id_ejemplo=f"EUR-{iid}", texto=texto, corpus="A", fuente="REPORTE_PUBLICO", tipo_ejemplo="PUBLICO", procedencia=procedencia,
            grupo_escenario=f"EUR:{iid}", idioma="en", etiqueta_original=(f.get("incident_type") or "").strip() or "SIN_TIPO",
            estado_revision_etiqueta="CODIFICACION_EUREPOC_METADATO_NO_ES_ETIQUETA_INCIDESEC",
            metadatos={"incident_id": iid, "start_date": (f.get("start_date") or "")[:10], "receiver_country": (f.get("receiver_country") or "")[:200],
                       "receiver_category": (f.get("receiver_category") or "")[:200], "mitre_initial_access": (f.get("mitre_initial_access") or "")[:300],
                       "mitre_impact": (f.get("mitre_impact") or "")[:300], "source_disclosure": (f.get("source_disclosure") or "")[:200]}))
    return salida, excl


def importar(raiz=RAIZ_POR_DEFECTO) -> dict:
    raiz = Path(raiz)
    ob = leer_obtencion(raiz, "eurepoc")
    ruta = verificar_archivo(raiz, ob, ARCHIVO)
    csv.field_size_limit(50 * 1024 * 1024)
    with open(ruta, encoding="utf-8", newline="") as f:
        r = csv.DictReader(f)
        faltan = [c for c in COLUMNAS_MINIMAS if c not in (r.fieldnames or [])]
        if faltan:
            raise ValueError(f"EuRepoC: faltan columnas {faltan}")
        filas = list(r)
    proc = f"EuRepoC Global Dataset v{ob['version']} doi:{ob['doi']} ({ob['licencia']}) archivo '{ARCHIVO}'"
    regs, excl = convertir(filas, proc)
    unicas, dup = deduplicar_exactos(regs)
    excl["duplicado_exacto_texto_normalizado"] += len(dup)
    d = raiz / "eurepoc" / "derivado"
    sha = escribir_jsonl(unicas, d / "eurepoc_1_3_2.jsonl")
    tipos = Counter(t.strip() for r in unicas for t in r["etiqueta_original"].split(";") if t.strip())
    m = manifiesto("eurepoc", ob, conteo_fuente=len(filas), filas=unicas, excluidos=excl, sha256_derivado=sha, ruta_derivado=d / "eurepoc_1_3_2.jsonl",
                   extra={"tarea": "incidentes publicos (metadatos y texto descriptivo); separado de VCDB",
                          "restriccion_licencia": "CC BY-NC 4.0: solo uso no comercial; derivados en almacenamiento privado; atribucion obligatoria",
                          "tipos_incidente_individuales": dict(tipos.most_common()),
                          "discrepancias": [f"la ficha cita 3416 incidentes; el CSV principal tiene {len(filas)} filas"],
                          "publicado": {"registros": 3416}})
    m["combinaciones_incident_type"] = len(m.pop("por_etiqueta_original"))  # el detalle por tipo esta en tipos_incidente_individuales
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
