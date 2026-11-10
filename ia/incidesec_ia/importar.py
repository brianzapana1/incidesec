"""Importa un CSV/JSONL AUTORIZADO, lo valida y escribe un manifiesto de procedencia (SHA-256)."""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

from .esquema import exigir_valido


def sha256_archivo(ruta) -> str:
    h = hashlib.sha256()
    with open(ruta, "rb") as f:
        for bloque in iter(lambda: f.read(1 << 20), b""):
            h.update(bloque)
    return h.hexdigest()


def leer_filas(ruta) -> list[dict]:
    ruta = Path(ruta)
    if ruta.suffix.lower() == ".jsonl":
        with open(ruta, encoding="utf-8") as f:
            return [json.loads(l) for l in f if l.strip()]
    if ruta.suffix.lower() == ".csv":
        with open(ruta, encoding="utf-8", newline="") as f:
            return list(csv.DictReader(f))
    raise ValueError("formato no soportado: use .csv o .jsonl")


def escribir_jsonl(filas, ruta):
    with open(ruta, "w", encoding="utf-8", newline="\n") as f:
        for fila in filas:
            f.write(json.dumps(fila, ensure_ascii=False, sort_keys=True) + "\n")


def importar(origen, destino, autorizado_por, permitir_prueba=False) -> dict:
    """Valida y escribe destino/dataset.jsonl + destino/manifiesto_dataset.json. Solo registra conteos."""
    if not autorizado_por or not autorizado_por.strip():
        raise ValueError("se exige indicar quien autoriza el uso del dataset")
    filas = leer_filas(origen)
    exigir_valido(filas, permitir_prueba=permitir_prueba)
    destino = Path(destino)
    destino.mkdir(parents=True, exist_ok=True)
    escribir_jsonl(filas, destino / "dataset.jsonl")
    manifiesto = {
        "archivo_origen": Path(origen).name,
        "sha256_origen": sha256_archivo(origen),
        "sha256_dataset_jsonl": sha256_archivo(destino / "dataset.jsonl"),
        "total_registros": len(filas),
        "por_etiqueta": dict(Counter(f["etiqueta"] for f in filas)),
        "por_tipo_ejemplo": dict(Counter(f["tipo_ejemplo"] for f in filas)),
        "procedencias": sorted({f["procedencia"] for f in filas}),
        "autorizado_por": autorizado_por,
        "importado_utc": datetime.now(timezone.utc).isoformat(),
        "contiene_sintetico_prueba": any(f["tipo_ejemplo"] == "SINTETICO_PRUEBA" for f in filas),
    }
    (destino / "manifiesto_dataset.json").write_text(
        json.dumps(manifiesto, indent=2, ensure_ascii=False), encoding="utf-8")
    return manifiesto


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--origen", required=True)
    p.add_argument("--destino", required=True)
    p.add_argument("--autorizado-por", required=True)
    p.add_argument("--permitir-prueba", action="store_true")
    a = p.parse_args(argv)
    m = importar(a.origen, a.destino, a.autorizado_por, a.permitir_prueba)
    print(f"OK registros={m['total_registros']} sha256={m['sha256_origen']}")  # sin contenido de ejemplos


if __name__ == "__main__":
    main()
