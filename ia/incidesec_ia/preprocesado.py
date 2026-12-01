"""Normalizacion de texto del corpus ampliado (URL -> [URL], correos -> [EMAIL], marcadores -> [DATO]).

Es la UNICA definicion: la usa `datos/propio/preparar_corpus_ampliado.py` al construir el entrenamiento y `correo.Multiclase` en la inferencia solo cuando el
manifiesto del modelo declara `"preprocesado": "ampliado-v3-limpiar"`. Un modelo sin ese campo recibe el texto tal cual (comportamiento anterior).
Motivo: el entrenamiento vio `[URL]` y la inferencia veia la URL cruda (n-gramas de caracteres distintos); ver D-IA-COR-05.
"""
import re

VERSION_AMPLIADO_V3 = "ampliado-v3-limpiar"
MAX_CHARS = 4000
RE_URL = re.compile(r"(?i)\b(?:hxxps?|https?|ftp)://[^\s<>\]\"')]+|\bwww[.\[]+[^\s<>\]\"')]+")
RE_URL_DEF = re.compile(r"(?i)\[?(?:hxxps?|https?)\[?:?\]?//[^\s]*")
RE_EMAIL = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
RE_MARC = re.compile(r"<(EMAIL|TELEFONO|RFC|CLABE|[A-Z_]{3,15})>")


def limpiar_ampliado(t: str) -> str:
    t = (t or "").replace("\xa0", " ").replace("\u200c", "").replace("\u200b", "")
    t = RE_URL_DEF.sub("[URL]", t)
    t = RE_URL.sub("[URL]", t)
    t = RE_EMAIL.sub("[EMAIL]", t)
    t = RE_MARC.sub(lambda m: "[EMAIL]" if m.group(1) == "EMAIL" else "[DATO]", t)
    t = re.sub(r"[ \t]+", " ", t)
    t = re.sub(r"\n{3,}", "\n\n", t).strip()
    return t[:MAX_CHARS]


PREPROCESADOS = {VERSION_AMPLIADO_V3: limpiar_ampliado}
