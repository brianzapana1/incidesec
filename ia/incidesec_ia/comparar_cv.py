"""Comparacion EXPLORATORIA de representaciones SOLO dentro de train (validacion cruzada estratificada y agrupada).

No lee validacion ni test: sirve para estudiar disenos (n-gramas de palabra frente a caracter, regularizacion) sobre un dataset cuyo test
ya se abrio y sello, sin volver a abrirlo. Sus cifras NO sustituyen una evaluacion en test.

  python -m incidesec_ia.comparar_cv --config <cfg.json> --corrida <corrida> --rejilla '<json>' --salida <informe.json>
"""
from __future__ import annotations

import argparse
import json
import time
from pathlib import Path

from .esquema import CATEGORIA_CONOCIDA, etiqueta_combinada
from .experimento import seleccionar_hiperparametros
from .importar import leer_filas, sha256_archivo
from .limpieza import agrupar_relacionados, deduplicar


def comparar(config: Path, corrida: Path, rejilla: dict) -> dict:
    cfg = json.loads(config.read_text(encoding="utf-8"))
    ruta = Path(cfg["dataset"]) if Path(cfg["dataset"]).is_absolute() else config.parent / cfg["dataset"]
    if sha256_archivo(ruta) != cfg["sha256_dataset"]:
        raise SystemExit("el SHA-256 del dataset no coincide con la configuracion")
    ids_train = set(json.loads((corrida / "modelo" / "particiones.json").read_text(encoding="utf-8"))["train"])
    unicas, _ = deduplicar(leer_filas(ruta), etiqueta=etiqueta_combinada)
    grupos = agrupar_relacionados(unicas)
    train = [f for f in unicas if f["id_ejemplo"] in ids_train and f["estado"] == CATEGORIA_CONOCIDA]
    etiquetas = sorted({f["etiqueta"] for f in train})
    t0 = time.perf_counter()
    sel = seleccionar_hiperparametros(train, grupos, etiquetas, cfg.get("semillas", [42]), cfg.get("cv_pliegues", 5), rejilla)
    return {"aviso": "solo train (CV agrupada); test sellado NO abierto", "sha256_dataset": cfg["sha256_dataset"], "n_train": len(train),
            "segundos": round(time.perf_counter() - t0, 1), **sel}


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--config", required=True)
    p.add_argument("--corrida", required=True)
    p.add_argument("--rejilla", required=True, help="JSON (o @archivo.json) con listas por parametro (como 'rejilla' en la configuracion)")
    p.add_argument("--salida", required=True)
    a = p.parse_args(argv)
    rej = Path(a.rejilla[1:]).read_text(encoding="utf-8") if a.rejilla.startswith("@") else a.rejilla  # @archivo.json (PowerShell altera comillas)
    r = comparar(Path(a.config), Path(a.corrida), json.loads(rej))
    Path(a.salida).write_text(json.dumps(r, indent=2, ensure_ascii=False), encoding="utf-8")
    for x in r["resultados"]:
        print(json.dumps({"parametros": x["parametros"], "f1_macro_media": round(x["f1_macro_media"], 4), "desv": round(x["f1_macro_desv"], 4)}))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
