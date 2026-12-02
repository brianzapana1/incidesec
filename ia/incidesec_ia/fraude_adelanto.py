"""Etiqueta AUXILIAR EXPERIMENTAL `FRAUDE_ADELANTO` (solo archivos de investigacion; no es categoria operativa ni toca PostgreSQL ni la taxonomia de tres clases).

  python -m incidesec_ia.fraude_adelanto preparar --dataset d.csv --salida d_fa.csv [--origen NIGERIAN]
      Las filas del origen indicado pasan a estado EVIDENCIA_INSUFICIENTE con etiqueta vacia (salen del entrenamiento supervisado) y conservan
      `etiqueta_aux = FRAUDE_ADELANTO` y `etiqueta_original` (la de la fuente). El dataset original NO se modifica.
  python -m incidesec_ia.fraude_adelanto comparar --dataset d.csv --particiones p.json --modelos nombre=dir [nombre=dir ...] --salida out.json
      Sobre la VALIDACION (nunca el test): por modelo, (a) las filas que NO son del origen (mismas filas para todos: comparables) y (b) las del origen por separado,
      con la distribucion de decisiones (la etiqueta original de la fuente es PHISHING, pero NO se toma como verdad: se informa cuantas decide cada clase y cuantas abstiene)."""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
from pathlib import Path

from .comparar_variantes import CLASES, resumen
from .correo import cargar_multiclase
from .optimizar import _origen

AUX = "FRAUDE_ADELANTO"


def preparar(dataset: Path, salida: Path, origen: str = "NIGERIAN") -> dict:
    csv.field_size_limit(10**9)
    with Path(dataset).open(encoding="utf-8", newline="") as f:
        rd = csv.DictReader(f)
        campos = list(rd.fieldnames) + [c for c in ("etiqueta_aux", "etiqueta_original") if c not in rd.fieldnames]
        filas = list(rd)
    movidas = 0
    for r in filas:
        r.setdefault("etiqueta_aux", "")
        r.setdefault("etiqueta_original", "")
        if _origen(r) == origen:
            r["etiqueta_original"], r["etiqueta_aux"] = r["etiqueta"], AUX
            r["etiqueta"], r["estado"] = "", "EVIDENCIA_INSUFICIENTE"
            movidas += 1
    with Path(salida).open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=campos)
        w.writeheader()
        w.writerows(filas)
    sha = hashlib.sha256(Path(salida).read_bytes()).hexdigest()
    return {"filas": len(filas), "movidas_a_fraude_adelanto": movidas, "origen": origen, "sha256_salida": sha}


def comparar(dataset: Path, particiones: Path, modelos: dict, origen: str = "NIGERIAN") -> dict:
    ids = set(json.loads(Path(particiones).read_text(encoding="utf-8"))["val"])
    csv.field_size_limit(10**9)
    with Path(dataset).open(encoding="utf-8", newline="") as f:
        filas = [r for r in csv.DictReader(f) if r["id_ejemplo"] in ids]
    resto = [r for r in filas if _origen(r) != origen]
    aparte = [r for r in filas if _origen(r) == origen]
    out = {"particion": "val", "origen_separado": origen, "n_resto": len(resto), "n_origen": len(aparte), "modelos": {}}
    for nombre, d in modelos.items():
        m = cargar_multiclase(d)
        dec_resto = [m.clasificar("", r["texto"])["categoria"] for r in resto]
        dec_aparte = [m.clasificar("", r["texto"])["categoria"] for r in aparte]
        dist = {k: sum(1 for x in dec_aparte if x == k) for k in CLASES}
        dist["ABSTIENE"] = sum(1 for x in dec_aparte if x is None)
        out["modelos"][nombre] = {"version": m.version, "resto_mismas_filas": resumen([r["etiqueta"] for r in resto], dec_resto),
                                  "origen_separado_decisiones": dist,
                                  "origen_separado_nota": "etiqueta de la fuente = PHISHING; no se usa como verdad (clase no homologada)"}
    return out


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    s = p.add_subparsers(dest="orden", required=True)
    a = s.add_parser("preparar")
    a.add_argument("--dataset", required=True)
    a.add_argument("--salida", required=True)
    a.add_argument("--origen", default="NIGERIAN")
    b = s.add_parser("comparar")
    b.add_argument("--dataset", required=True)
    b.add_argument("--particiones", required=True)
    b.add_argument("--modelos", nargs="+", required=True)
    b.add_argument("--salida", required=True)
    b.add_argument("--origen", default="NIGERIAN")
    x = p.parse_args(argv)
    if x.orden == "preparar":
        r = preparar(Path(x.dataset), Path(x.salida), x.origen)
    else:
        r = comparar(Path(x.dataset), Path(x.particiones), dict(m.split("=", 1) for m in x.modelos), x.origen)
        Path(x.salida).write_text(json.dumps(r, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: v for k, v in r.items() if k != "modelos"}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
