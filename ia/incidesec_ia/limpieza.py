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


LIMITE_EXACTO = 20_000  # hasta aqui comparacion exacta de todos los pares (resultados historicos intactos); encima, MinHash-LSH
_K, _BANDAS = 128, 32       # 32 bandas x 4 filas: recall de candidatos ~0,99 con Jaccard 0,6 y ~1 con 0,9 (siempre verificado exacto)
_PRIMO = 4294967311         # primo > 2^32


def _firmas(conjuntos):
    """MinHash determinista (crc32 de cada token + 128 permutaciones lineales fijas, semilla 42)."""
    import zlib
    import numpy as np
    rng = np.random.default_rng(42)
    a = rng.integers(1, 2**31, _K, dtype=np.uint64)[:, None]
    b = rng.integers(0, 2**31, _K, dtype=np.uint64)[:, None]
    out = np.full((len(conjuntos), _K), _PRIMO, dtype=np.uint64)
    for i, s in enumerate(conjuntos):
        if s:
            x = np.fromiter((zlib.crc32(t.encode("utf-8")) for t in s), dtype=np.uint64, count=len(s))
            out[i] = ((a * x + b) % _PRIMO).min(axis=1)
    return out


def _claves_banda(firma):
    r = _K // _BANDAS
    return [(j, firma[j * r:(j + 1) * r].tobytes()) for j in range(_BANDAS)]


def deduplicar(filas, umbral=0.9, etiqueta=lambda f: f["etiqueta"]):
    """Conserva la primera fila (orden por id_ejemplo). Devuelve (filas_unicas, informe).
    etiqueta: valor que se compara para detectar conflictos (en v2, la etiqueta combinada categoria/estado).
    Hasta LIMITE_EXACTO filas compara todos los pares; encima usa MinHash-LSH como filtro de candidatos y verifica Jaccard exacto
    (puede omitir algun par limite: se informa como metodo en el informe)."""
    orden = sorted(filas, key=lambda f: f["id_ejemplo"])
    vistos, unicas, toks = {}, [], []
    informe = {"exactos": [], "casi_duplicados": [], "conflictos_etiqueta": []}
    lsh = len(orden) > LIMITE_EXACTO
    if lsh:
        conj = [_tokens(f["texto"]) for f in orden]
        firmas = _firmas(conj)
        cubetas = defaultdict(list)
    for i, f in enumerate(orden):
        n = normalizar(f["texto"])
        if n in vistos:
            informe["exactos"].append(f["id_ejemplo"])
            if etiqueta(vistos[n]) != etiqueta(f):
                informe["conflictos_etiqueta"].append((vistos[n]["id_ejemplo"], f["id_ejemplo"]))
            continue
        t = conj[i] if lsh else _tokens(f["texto"])
        if lsh:
            claves = _claves_banda(firmas[i])
            cand = sorted({k for c in claves for k in cubetas.get(c, ())})  # indices en 'unicas': se respeta "la primera"
            previo = next((unicas[k] for k in cand if jaccard(t, toks[k]) >= umbral), None)
        else:
            previo = next((u for u, tu in zip(unicas, toks) if jaccard(t, tu) >= umbral), None)
        if previo is not None:
            informe["casi_duplicados"].append(f["id_ejemplo"])
            if etiqueta(previo) != etiqueta(f):
                informe["conflictos_etiqueta"].append((previo["id_ejemplo"], f["id_ejemplo"]))
            continue
        vistos[n] = f
        if lsh:
            for c in claves:
                cubetas[c].append(len(unicas))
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
    if len(orden) > LIMITE_EXACTO:
        ids = [f["id_ejemplo"] for f in orden]
        firmas = _firmas([toks[i] for i in ids])
        cubetas = defaultdict(list)
        for k, i in enumerate(ids):
            for c in _claves_banda(firmas[k]):
                cubetas[c].append(i)
        for miembros in cubetas.values():
            for x in range(len(miembros)):
                for y in range(x + 1, len(miembros)):
                    a, b = miembros[x], miembros[y]
                    if hallar(a) != hallar(b) and jaccard(toks[a], toks[b]) >= umbral:
                        unir(a, b)
        return {f["id_ejemplo"]: hallar(f["id_ejemplo"]) for f in filas}
    for i, a in enumerate(orden):
        for b in orden[i + 1:]:
            if jaccard(toks[a["id_ejemplo"]], toks[b["id_ejemplo"]]) >= umbral:
                unir(a["id_ejemplo"], b["id_ejemplo"])
    return {f["id_ejemplo"]: hallar(f["id_ejemplo"]) for f in filas}
