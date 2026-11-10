"""Recuperacion de similares por coseno TF-IDF. Solo busca dentro del corpus que pasa el llamador (nunca global)."""
from __future__ import annotations

import json

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import linear_kernel


class Recuperador:
    """corpus: dict id -> texto, ya filtrado y autorizado por el llamador (Spring). Sin estado persistente."""

    def __init__(self, corpus: dict[str, str]):
        if not corpus:
            raise ValueError("corpus vacio")
        self._ids = sorted(corpus)  # orden determinista
        self._vec = TfidfVectorizer(strip_accents="unicode", sublinear_tf=True)
        self._m = self._vec.fit_transform([corpus[i] for i in self._ids])

    def consultar(self, texto: str, k: int = 5, excluir_id: str | None = None) -> list[tuple[str, float]]:
        sims = linear_kernel(self._vec.transform([texto]), self._m).ravel()
        par = sorted(((i, float(s)) for i, s in zip(self._ids, sims) if i != excluir_id and s > 0),
                     key=lambda x: (-x[1], x[0]))  # desempate por id
        return par[:k]


def cargar_juicios(ruta) -> dict[str, set[str]]:
    """JSON {id_consulta: [ids relevantes]} elaborado por una persona."""
    with open(ruta, encoding="utf-8") as f:
        return {q: set(v) for q, v in json.load(f).items()}


def evaluar_recuperacion(rec: Recuperador, consultas: dict[str, str], juicios: dict[str, set[str]], k: int = 5) -> dict:
    """MRR, precision@k y recall@k. Consultas sin juicio (o sin relevantes) se omiten y se cuentan."""
    rr, pk, rk, omitidas = [], [], [], 0
    for q, texto in consultas.items():
        rel = juicios.get(q)
        if not rel:
            omitidas += 1
            continue
        top = [i for i, _ in rec.consultar(texto, k=k, excluir_id=q)]
        rr.append(next((1 / (n + 1) for n, i in enumerate(top) if i in rel), 0.0))
        hits = sum(i in rel for i in top)
        pk.append(hits / k)
        rk.append(hits / len(rel))
    n = len(rr)
    media = lambda v: (sum(v) / n) if n else None
    return {"k": k, "consultas_evaluadas": n, "consultas_omitidas": omitidas,
            "mrr": media(rr), "precision_at_k": media(pk), "recall_at_k": media(rk)}
