"""Acuerdo entre DOS evaluadores independientes (kappa de Cohen) y lista de desacuerdos.

Entrada: CSV con columnas id, evaluador, etiqueta, confianza, comentario, fecha (ver datos/plantilla_anotaciones.csv).
Salida: resumen en consola (sin textos) y, con --desacuerdos, un CSV de ids en desacuerdo para el protocolo de resolucion."""
from __future__ import annotations

import argparse
import csv
from collections import Counter
from pathlib import Path

from .esquema import CATEGORIAS_V2, ETIQUETAS_PROPUESTAS, EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE

ETIQUETAS_V2_REVISION = CATEGORIAS_V2 + (EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE)  # una columna: eje A + eje B (hojas de revision humana)

COLUMNAS_ANOTACION = ("id", "evaluador", "etiqueta", "confianza", "comentario", "fecha")


def leer_anotaciones(ruta) -> list[dict]:
    with open(ruta, encoding="utf-8", newline="") as f:
        r = csv.DictReader(f)
        faltan = [c for c in COLUMNAS_ANOTACION if c not in (r.fieldnames or [])]
        if faltan:
            raise ValueError(f"faltan columnas: {faltan}")
        return [f for f in r if any((v or "").strip() for v in f.values())]


def kappa_cohen(a: list[str], b: list[str]) -> float | None:
    """None si el acuerdo esperado es 1 (ambos usan una sola etiqueta: kappa indefinido)."""
    n = len(a)
    if n == 0 or n != len(b):
        raise ValueError("listas vacias o de distinto largo")
    po = sum(x == y for x, y in zip(a, b)) / n
    ca, cb = Counter(a), Counter(b)
    pe = sum(ca[k] * cb.get(k, 0) for k in ca) / (n * n)
    return None if pe == 1 else (po - pe) / (1 - pe)


def comparar(filas, evaluador_a=None, evaluador_b=None, etiquetas=ETIQUETAS_PROPUESTAS) -> dict:
    evs = sorted({f["evaluador"].strip() for f in filas})
    if evaluador_a is None or evaluador_b is None:
        if len(evs) != 2:
            raise ValueError(f"se esperan exactamente 2 evaluadores, hay {len(evs)}: indique --a y --b")
        evaluador_a, evaluador_b = evs
    if evaluador_a == evaluador_b:
        raise ValueError("los evaluadores deben ser distintos")
    por = {evaluador_a: {}, evaluador_b: {}}
    invalidas = []
    for f in filas:
        ev, i, et = f["evaluador"].strip(), f["id"].strip(), f["etiqueta"].strip()
        if ev not in por:
            continue
        if et not in etiquetas:
            invalidas.append((ev, i))
            continue
        if i in por[ev]:
            raise ValueError(f"{ev} anoto dos veces el id {i}")
        por[ev][i] = et
    comunes = sorted(set(por[evaluador_a]) & set(por[evaluador_b]))
    if not comunes:
        raise ValueError("no hay ids anotados por ambos evaluadores")
    a = [por[evaluador_a][i] for i in comunes]
    b = [por[evaluador_b][i] for i in comunes]
    return {
        "evaluadores": [evaluador_a, evaluador_b], "n_comunes": len(comunes),
        "solo_uno": sorted(set(por[evaluador_a]) ^ set(por[evaluador_b])),
        "etiquetas_invalidas": invalidas,
        "acuerdo_observado": sum(x == y for x, y in zip(a, b)) / len(a),
        "kappa": kappa_cohen(a, b),
        "desacuerdos": [(i, x, y) for i, x, y in zip(comunes, a, b) if x != y],
        "uso_abstencion": {evaluador_a: a.count("DESCONOCIDA"), evaluador_b: b.count("DESCONOCIDA")},
    }


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--anotaciones", required=True)
    p.add_argument("--a")
    p.add_argument("--b")
    p.add_argument("--desacuerdos", help="CSV de salida con id, etiqueta_A, etiqueta_B")
    p.add_argument("--v2", action="store_true", help="etiquetas de las hojas de revision (6 categorias v2 + EVIDENCIA_INSUFICIENTE + FUERA_DE_ALCANCE)")
    a = p.parse_args(argv)
    r = comparar(leer_anotaciones(a.anotaciones), a.a, a.b, ETIQUETAS_V2_REVISION if a.v2 else ETIQUETAS_PROPUESTAS)
    k = "indefinido" if r["kappa"] is None else f"{r['kappa']:.3f}"
    print(f"n={r['n_comunes']} acuerdo={r['acuerdo_observado']:.3f} kappa={k} desacuerdos={len(r['desacuerdos'])} "
          f"sin_par={len(r['solo_uno'])} invalidas={len(r['etiquetas_invalidas'])}")
    if a.desacuerdos:
        with open(Path(a.desacuerdos), "w", encoding="utf-8", newline="") as f:
            w = csv.writer(f)
            w.writerow(["id", "etiqueta_" + r["evaluadores"][0], "etiqueta_" + r["evaluadores"][1], "etiqueta_final", "evaluador_3_o_consenso", "motivo"])
            w.writerows((i, x, y, "", "", "") for i, x, y in r["desacuerdos"])


if __name__ == "__main__":
    main()
