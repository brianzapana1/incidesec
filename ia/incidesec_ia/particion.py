"""Particion train/val/test estratificada por clase, con semilla y SIN fuga entre grupos de escenarios."""
from __future__ import annotations

import random
from collections import Counter, defaultdict

from .limpieza import normalizar

PARTICIONES = ("train", "val", "test")


def dividir(filas, grupos, semilla=42, fracciones=(0.7, 0.15, 0.15), etiqueta=lambda f: f["etiqueta"]) -> dict:
    """grupos: id_ejemplo -> grupo efectivo. Un grupo completo va a UNA sola particion. etiqueta: clave de estratificacion.
    Asignacion voraz por deficit de clase; determinista para una semilla dada."""
    if abs(sum(fracciones) - 1.0) > 1e-9:
        raise ValueError("las fracciones deben sumar 1")
    por_grupo = defaultdict(list)
    for f in sorted(filas, key=lambda f: f["id_ejemplo"]):
        por_grupo[grupos[f["id_ejemplo"]]].append(f)
    claves = sorted(por_grupo)
    random.Random(semilla).shuffle(claves)
    claves.sort(key=lambda g: -len(por_grupo[g]))  # estable: conserva el barajado entre iguales
    total = Counter(etiqueta(f) for f in filas)
    objetivo = {p: {c: n * fr for c, n in total.items()} for p, fr in zip(PARTICIONES, fracciones)}
    actual = {p: Counter() for p in PARTICIONES}
    salida = {p: [] for p in PARTICIONES}
    for g in claves:
        cls = Counter(etiqueta(f) for f in por_grupo[g])
        mejor = max(PARTICIONES, key=lambda p: sum(objetivo[p][c] - actual[p][c] for c in cls))
        salida[mejor].extend(por_grupo[g])
        actual[mejor].update(cls)
    return salida


def verificar_fuga(particiones, grupos) -> dict:
    """Grupos y textos normalizados presentes en mas de una particion (vacio/0 = sin fuga)."""
    g_en, t_en = defaultdict(set), defaultdict(set)
    for p, filas in particiones.items():
        for f in filas:
            g_en[grupos[f["id_ejemplo"]]].add(p)
            t_en[normalizar(f["texto"])].add(p)
    return {
        "grupos_en_varias_particiones": sorted(g for g, ps in g_en.items() if len(ps) > 1),
        "textos_duplicados_entre_particiones": sum(1 for ps in t_en.values() if len(ps) > 1),
    }


def clases_ausentes(particiones) -> dict:
    todas = {f["etiqueta"] for fs in particiones.values() for f in fs}
    return {p: sorted(todas - {f["etiqueta"] for f in fs}) for p, fs in particiones.items()}
