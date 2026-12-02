"""Comparacion CONTROLADA de variantes multiclase sobre la validacion (NUNCA el test): cada directorio se carga con `cargar_multiclase` (asi aplican su preprocesado y sus
umbrales como en el servicio) y decide los mismos mensajes en dos condiciones: A = texto del corpus (con marcadores) y B = marcadores sustituidos por URLs/correos crudos SINTETICOS.

  python -m incidesec_ia.comparar_variantes --dataset d.csv --particiones p.json --modelos nombre=dir [nombre=dir ...] --salida out.json

Por modelo y condicion: matriz con abstencion (filas = clase real; columnas = LEGITIMO, SPAM, PHISHING, ABSTIENE), cobertura, recall efectivo (la abstencion cuenta como fallo),
precision entre decididos, legitimos retenidos, global y por idioma; ademas, cuantas decisiones difieren de la primera variante (la de referencia)."""
from __future__ import annotations

import argparse
import csv
import json
import re
from pathlib import Path

from .correo import cargar_multiclase, detectar_idioma
from .evaluar_preprocesado import _cruda

CLASES = ["LEGITIMO", "SPAM", "PHISHING"]
RE_IDIOMA = re.compile(r"idioma=([a-z]{2})")


def idioma_corpus(fila: dict) -> str:
    """Idioma declarado por la fuente en `procedencia` (el que usan los informes del 3b); si falta, `detectar_idioma` (heuristica propia)."""
    m = RE_IDIOMA.search(fila.get("procedencia", ""))
    return m.group(1) if m else detectar_idioma(fila["texto"])


def resumen(y: list, dec: list) -> dict:
    n = len(y)
    filas = {c: [sum(1 for a, d in zip(y, dec) if a == c and d == k) for k in CLASES] + [sum(1 for a, d in zip(y, dec) if a == c and d is None)] for c in CLASES}
    sop = {c: sum(filas[c]) for c in CLASES}
    decididos = sum(1 for d in dec if d is not None)
    prec = {c: (round(filas[c][CLASES.index(c)] / sum(filas[k][CLASES.index(c)] for k in CLASES), 4) if sum(filas[k][CLASES.index(c)] for k in CLASES) else None) for c in CLASES}
    return {"n": n, "cobertura": round(decididos / n, 4) if n else None, "matriz_con_abstencion": {"columnas": CLASES + ["ABSTIENE"], "filas": filas},
            "recall_efectivo": {c: round(filas[c][CLASES.index(c)] / sop[c], 4) if sop[c] else None for c in CLASES}, "precision_entre_decididos": prec,
            "phishing_decidido_legitimo": {"n": filas["PHISHING"][0], "de": sop["PHISHING"]}, "legitimos_retenidos": {"n": filas["LEGITIMO"][3], "de": sop["LEGITIMO"]}}


def comparar(dataset: Path, particiones: Path, modelos: dict) -> dict:
    ids = set(json.loads(Path(particiones).read_text(encoding="utf-8"))["val"])
    csv.field_size_limit(10**9)
    with Path(dataset).open(encoding="utf-8", newline="") as f:
        filas = [r for r in csv.DictReader(f) if r["id_ejemplo"] in ids]
    y = [r["etiqueta"] for r in filas]
    A = [r["texto"] for r in filas]
    textos = {"A_corpus": A, "B_url_cruda": [_cruda(t, i) for i, t in enumerate(A)]}
    idiomas = [idioma_corpus(r) for r in filas]
    out, ref, decisiones = {"n": len(filas), "particion": "val", "modelos": {}}, None, {}
    for nombre, d in modelos.items():
        m = cargar_multiclase(d)
        res = {"version": m.version, "preprocesado": bool(m.preprocesado), "umbral": m.umbral, "umbrales_por_clase": m.umbrales_por_clase}
        for cond, ts in textos.items():
            dec = [m.clasificar("", t)["categoria"] for t in ts]
            decisiones[(nombre, cond)] = dec
            ref = ref or nombre
            res[cond] = {"global": resumen(y, dec), "por_idioma": {i: resumen([a for a, k in zip(y, idiomas) if k == i], [x for x, k in zip(dec, idiomas) if k == i]) for i in sorted(set(idiomas))},
                         "decisiones_distintas_de_la_referencia": sum(1 for a, b in zip(dec, decisiones[(ref, cond)]) if a != b)}
        out["modelos"][nombre] = res
    out["referencia"] = ref
    return out


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--dataset", required=True)
    p.add_argument("--particiones", required=True)
    p.add_argument("--modelos", nargs="+", required=True)
    p.add_argument("--salida", required=True)
    a = p.parse_args(argv)
    r = comparar(Path(a.dataset), Path(a.particiones), dict(x.split("=", 1) for x in a.modelos))
    Path(a.salida).parent.mkdir(parents=True, exist_ok=True)
    Path(a.salida).write_text(json.dumps(r, ensure_ascii=False, indent=1), encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
