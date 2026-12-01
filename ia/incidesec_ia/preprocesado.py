"""Normalizacion de texto del corpus ampliado (URL -> [URL], correos -> [EMAIL], marcadores -> [DATO]).

Es la UNICA definicion: la usa `datos/propio/preparar_corpus_ampliado.py` al construir el entrenamiento y `correo.Multiclase` en la inferencia solo cuando el
manifiesto del modelo declara `"preprocesado": "ampliado-v3-limpiar"`. Un modelo sin ese campo recibe el texto tal cual (comportamiento anterior).
Motivo: el entrenamiento vio `[URL]` y la inferencia veia la URL cruda (n-gramas de caracteres distintos); ver D-IA-COR-05.
"""
import hashlib
import inspect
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


def sha256_preprocesado(nombre: str) -> str:
    """Huella del comportamiento declarado (patrones, limite y codigo de la funcion): si cambia, el manifiesto de un modelo que la declaro deja de coincidir y la carga falla."""
    f = PREPROCESADOS[nombre]
    codigo = inspect.getsource(f).replace("\r\n", "\n")
    base = "\n".join([RE_URL.pattern, RE_URL_DEF.pattern, RE_EMAIL.pattern, RE_MARC.pattern, str(MAX_CHARS), codigo])
    return hashlib.sha256(base.encode("utf-8")).hexdigest()
