"""Normalizacion, deduplicacion determinista y agrupacion de escenarios relacionados."""
from __future__ import annotations

import re
import unicodedata
from collections import defaultdict


def normalizar(texto: str) -> str:
    t = unicodedata.normalize("NFKC", texto).casefold()
    return re.sub(r"\s+", " ", t).strip()


def _tokens(texto: str) -> frozenset:
    return frozenset(re.findall(r"\w+", normalizar(texto)))


def jaccard(a: frozenset, b: frozenset) -> float:
    return len(a & b) / len(a | b) if a or b else 1.0


def deduplicar(filas, umbral=0.9, etiqueta=lambda f: f["etiqueta"]):
    """Conserva la primera fila (orden por id_ejemplo). Devuelve (filas_unicas, informe).
    etiqueta: valor que se compara para detectar conflictos (en v2, la etiqueta combinada categoria/estado).
    shortcut: comparacion O(n^2); migrar a MinHash si el dataset supera ~20 000 filas."""
    orden = sorted(filas, key=lambda f: f["id_ejemplo"])
    vistos, unicas, toks = {}, [], []
    informe = {"exactos": [], "casi_duplicados": [], "conflictos_etiqueta": []}
    for f in orden:
        n = normalizar(f["texto"])
        if n in vistos:
            informe["exactos"].append(f["id_ejemplo"])
            if etiqueta(vistos[n]) != etiqueta(f):
                informe["conflictos_etiqueta"].append((vistos[n]["id_ejemplo"], f["id_ejemplo"]))
            continue
        t = _tokens(f["texto"])
        previo = next((u for u, tu in zip(unicas, toks) if jaccard(t, tu) >= umbral), None)
        if previo is not None:
            informe["casi_duplicados"].append(f["id_ejemplo"])
            if etiqueta(previo) != etiqueta(f):
                informe["conflictos_etiqueta"].append((previo["id_ejemplo"], f["id_ejemplo"]))
            continue
        vistos[n] = f
        unicas.append(f)
        toks.append(t)
    return unicas, informe


def agrupar_relacionados(filas, umbral=0.6) -> dict:
    """id_ejemplo -> grupo efectivo: une grupo_escenario declarado y ejemplos muy similares (union-find)."""
    padre = {}

    def hallar(x):
        padre.setdefault(x, x)
        while padre[x] != x:
            padre[x] = padre[padre[x]]
            x = padre[x]
        return x

    def unir(a, b):
        ra, rb = hallar(a), hallar(b)
        if ra != rb:
            padre[max(ra, rb)] = min(ra, rb)  # determinista

    declarado = defaultdict(list)
    for f in filas:
        declarado[f["grupo_escenario"]].append(f["id_ejemplo"])
        hallar(f["id_ejemplo"])
    for ids in declarado.values():
        for otro in ids[1:]:
            unir(ids[0], otro)
    orden = sorted(filas, key=lambda f: f["id_ejemplo"])
    toks = {f["id_ejemplo"]: _tokens(f["texto"]) for f in orden}
    for i, a in enumerate(orden):
        for b in orden[i + 1:]:
            if jaccard(toks[a["id_ejemplo"]], toks[b["id_ejemplo"]]) >= umbral:
                unir(a["id_ejemplo"], b["id_ejemplo"])
    return {f["id_ejemplo"]: hallar(f["id_ejemplo"]) for f in filas}
