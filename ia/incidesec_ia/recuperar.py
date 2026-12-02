"""Recuperacion de incidentes similares por coseno TF-IDF. Solo busca dentro del corpus que pasa el llamador (nunca global).

Que se compara: el texto normalizado (minusculas, sin acentos) de los campos que Spring entrega ya autorizados y filtrados por la
organizacion de la sesion (titulo, descripcion, categoria). Ponderacion opcional por repeticion de campo (componer()).
Similitud lexica NO significa equivalencia: un resultado es un candidato a antecedente que una persona debe revisar.
El umbral de relevancia por defecto es PROVISIONAL (no ajustado): se ajusta con juicios humanos (elegir_umbral_relevancia)."""
from __future__ import annotations

import json

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import linear_kernel

UMBRAL_PROVISIONAL = 0.10  # sin juicios humanos todavia: NO es un valor validado
CAMPOS_POR_DEFECTO = {"titulo": 1, "descripcion": 1, "categoria": 1}
# Palabras funcionales (espanol e ingles, sin acentos: se aplican tras la normalizacion). Sin ellas "en el", "de la" o "por" daban una similitud artificial
# entre incidentes sin relacion y superaban el umbral provisional (medido 2026-11-30, tests/test_similares_casos.py). shortcut: lista corta fija, no un
# analizador linguistico; revisarla si los juicios humanos muestran terminos que aportan ruido.
PALABRAS_FUNCIONALES = frozenset("""
a al algo ante antes como con contra cual cuando de del desde donde durante e el ella ellas ellos en entre era eran es esa esas ese eso esos esta estaba estan estas este esto
estos fue fueron ha han hasta hay la las le les lo los mas me mi mis muy ni no nos o otra otro para pero por porque que quien se ser si sin sobre son su sus tambien tiene tienen
todo todos tu tus un una uno unos y ya
a an and are as at be but by for from has have in is it its of on or that the their they this to was were with you your not
""".split())


NEGACIONES = frozenset({"no", "ni", "sin", "not"})
# Mecanismos versionados. coseno-2 (vigente por defecto) elimina las negaciones: «con» y «sin autorizacion» se parecen en exceso (diagnostico 2026-12-01: ve la negacion 2/12).
# coseno-3 (CANDIDATO, no activo por defecto) conserva negaciones. Mismas reglas de ponderacion, vocabulario y normalizacion; solo cambia la lista de palabras funcionales.
MECANISMOS = {"similares-coseno-2": PALABRAS_FUNCIONALES, "similares-coseno-3": PALABRAS_FUNCIONALES - NEGACIONES}
VERSION_POR_DEFECTO = "similares-coseno-2"


def componer(campos: dict, pesos: dict | None = None) -> str:
    """Texto comparable: cada campo permitido se repite 'peso' veces (peso entero >= 0). Campos ajenos se ignoran."""
    pesos = pesos or CAMPOS_POR_DEFECTO
    partes = []
    for c, p in pesos.items():
        v = campos.get(c)
        if isinstance(v, str) and v.strip():
            partes += [v.strip()] * int(p)
    return "\n".join(partes)


class Recuperador:
    """corpus: dict id -> texto, ya filtrado y autorizado por el llamador (Spring). Sin estado persistente."""

    def __init__(self, corpus: dict[str, str], version: str = VERSION_POR_DEFECTO):
        if not corpus:
            raise ValueError("corpus vacio")
        if version not in MECANISMOS:
            raise ValueError("version de mecanismo desconocida")
        self._palabras = MECANISMOS[version]
        self._ids = sorted(corpus)  # orden determinista
        self._textos = [corpus[i] for i in self._ids]

    def consultar(self, texto: str, k: int = 5, excluir: set[str] | str | None = None, umbral: float = 0.0) -> list[tuple[str, float]]:
        """Top-k con similitud >= umbral (y > 0). excluir: id o conjunto de ids (la propia consulta y su grupo).
        El vocabulario se ajusta con corpus + consulta: si solo se usara el corpus, las palabras de la consulta ausentes del corpus
        desaparecerian de su vector y una sola palabra comun daria una similitud artificialmente alta."""
        excluir = {excluir} if isinstance(excluir, str) else (excluir or set())
        vec = TfidfVectorizer(strip_accents="unicode", sublinear_tf=True, stop_words=sorted(self._palabras)).fit([*self._textos, texto])
        sims = linear_kernel(vec.transform([texto]), vec.transform(self._textos)).ravel()
        par = sorted(((i, float(s)) for i, s in zip(self._ids, sims) if i not in excluir and s > 0 and s >= umbral),
                     key=lambda x: (-x[1], x[0]))  # desempate por id
        return par[:k]


def cargar_juicios(ruta) -> dict[str, set[str]]:
    """JSON {id_consulta: [ids relevantes]} elaborado por una persona (lista vacia = la consulta no tiene antecedentes relevantes)."""
    with open(ruta, encoding="utf-8") as f:
        return {q: set(v) for q, v in json.load(f).items()}


def evaluar_recuperacion(rec: Recuperador, consultas: dict[str, str], juicios: dict[str, set[str]], k: int = 5,
                         grupos: dict[str, str] | None = None, umbral: float = 0.0, juicios_completos: bool = False) -> dict:
    """MRR, precision@k y (solo con juicios completos) recall@k. Excluye la consulta y todo su grupo (evita inflar con duplicados).
    Consultas con juicio [] se usan para medir 'sin antecedentes': acierto si el sistema no devuelve nada."""
    rr, pk, rk, omitidas, sin_rel, sin_rel_ok = [], [], [], 0, 0, 0
    for q, texto in consultas.items():
        if q not in juicios:
            omitidas += 1
            continue
        rel = juicios[q]
        excl = {i for i, g in (grupos or {}).items() if g == (grupos or {}).get(q)} | {q}
        top = [i for i, _ in rec.consultar(texto, k=k, excluir=excl, umbral=umbral)]
        if not rel:
            sin_rel += 1
            sin_rel_ok += not top
            continue
        rr.append(next((1 / (n + 1) for n, i in enumerate(top) if i in rel), 0.0))
        hits = sum(i in rel for i in top)
        pk.append(hits / k)
        rk.append(hits / len(rel))
    n = len(rr)
    media = lambda v: (sum(v) / n) if n else None
    return {"k": k, "umbral": umbral, "consultas_evaluadas": n, "consultas_omitidas_sin_juicio": omitidas,
            "mrr": media(rr), "precision_at_k": media(pk), "recall_at_k": media(rk) if juicios_completos else None,
            "recall_nota": None if juicios_completos else "recall@k no se informa: los juicios no son completos",
            "consultas_sin_antecedentes": sin_rel,
            "sin_antecedentes_correctos": (sin_rel_ok / sin_rel) if sin_rel else None}


def elegir_umbral_relevancia(rec: Recuperador, consultas, juicios, k=5, grupos=None, candidatos=(0.0, 0.05, 0.1, 0.15, 0.2, 0.3, 0.4)) -> dict:
    """Ajusta el umbral con juicios HUMANOS de un conjunto de desarrollo: maximiza P@k + aciertos en 'sin antecedentes' (pesos iguales).
    El conjunto usado aqui no debe reutilizarse para informar el resultado final."""
    filas = []
    for u in candidatos:
        r = evaluar_recuperacion(rec, consultas, juicios, k, grupos, u)
        puntaje = (r["precision_at_k"] or 0) + (r["sin_antecedentes_correctos"] or 0)
        filas.append({"umbral": u, "puntaje": puntaje, **{x: r[x] for x in ("mrr", "precision_at_k", "sin_antecedentes_correctos")}})
    return {"elegido": max(filas, key=lambda f: (f["puntaje"], -f["umbral"]))["umbral"], "curva": filas}
