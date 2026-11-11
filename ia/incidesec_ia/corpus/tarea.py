"""Exporta un corpus con etiquetas ORIGINALES a un dataset de experimento independiente (formato v2 de experimento.py) y su configuracion.

La tarea declara su propio conjunto de etiquetas (p. ej. PHISHING_SEGUN_FUENTE / LEGITIMO_SEGUN_FUENTE): no es la taxonomia IncideSec y
sus resultados no validan el clasificador multiclase. La configuracion se escribe ANTES de correr (criterio de abstencion incluido).

  python -m incidesec_ia.corpus.tarea spaphish [--raiz ...]"""
from __future__ import annotations

import argparse
import csv
import json
from pathlib import Path

from ..esquema import COLUMNAS_V2
from ..importar import sha256_archivo
from .comun import leer_jsonl
from .descarga import RAIZ_POR_DEFECTO

TAREAS = {
    "spaphish": {"jsonl": "spaphish/derivado/spaphish_v5.jsonl", "corpus": "B", "nombre": "binaria-phishing-es-spaphish-v5-ETIQUETAS-DE-LA-FUENTE",
                 "categorias": ["LEGITIMO_SEGUN_FUENTE", "PHISHING_SEGUN_FUENTE"]},
}


def exportar(tarea: str, raiz=RAIZ_POR_DEFECTO) -> dict:
    t = TAREAS[tarea]
    raiz = Path(raiz)
    d = raiz / "experimentos" / tarea
    d.mkdir(parents=True, exist_ok=True)
    ruta = d / "dataset_tarea.csv"
    n = 0
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(COLUMNAS_V2), lineterminator="\n")
        w.writeheader()
        for r in leer_jsonl(raiz / t["jsonl"]):
            if r["etiqueta_original"] not in t["categorias"]:
                raise ValueError("etiqueta original fuera de la tarea declarada")
            w.writerow({"id_ejemplo": r["id_ejemplo"], "texto": r["texto"], "etiqueta": r["etiqueta_original"], "fuente": r["fuente"],
                        "tipo_ejemplo": r["tipo_ejemplo"], "procedencia": r["procedencia"], "grupo_escenario": r["grupo_escenario"],
                        "estado": "CATEGORIA_CONOCIDA", "corpus": t["corpus"]})
            n += 1
    cfg = {"nombre": t["nombre"], "tarea": t["nombre"], "categorias": t["categorias"], "dataset": ruta.name, "sha256_dataset": sha256_archivo(ruta),
           "semillas": [42, 7, 1234], "cv_pliegues": 5, "criterio_abstencion": {}, "bootstrap": 1000, "version_modelo": f"{tarea}-exploratorio-0",
           "aviso": "Experimento EXPLORATORIO independiente con etiquetas de la fuente; no valida el clasificador multiclase de IncideSec. "
                    "Criterio de abstencion: ninguno (sin abstencion), declarado antes de correr; la curva cobertura/riesgo se informa igual."}
    (d / "config.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")
    return {"filas": n, "dataset": str(ruta), "config": str(d / "config.json"), "sha256": cfg["sha256_dataset"]}


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("tarea", choices=sorted(TAREAS))
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    a = p.parse_args(argv)
    print(json.dumps(exportar(a.tarea, a.raiz), ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
