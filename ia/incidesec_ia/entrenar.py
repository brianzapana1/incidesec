"""Construccion, persistencia y carga del clasificador TF-IDF + LinearSVC y de sus lineas base.

El experimento completo (seleccion de hiperparametros, umbral de abstencion, informes y test sellado) esta en
experimento.py. Este modulo no decide nada: ningun modelo sale de aqui con estado distinto de BORRADOR."""
from __future__ import annotations

import json
import platform
import re
from datetime import datetime, timezone
from pathlib import Path

import joblib
import numpy as np
import scipy
import sklearn
from sklearn.dummy import DummyClassifier
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.naive_bayes import ComplementNB
from sklearn.pipeline import FeatureUnion, Pipeline
from sklearn.svm import LinearSVC

from .esquema import ABSTENCION_V2
from .importar import sha256_archivo

PARAMETROS_POR_DEFECTO = {"ngram_range": [1, 2], "min_df": 1, "sublinear_tf": True, "C": 1.0, "max_iter": 10000, "class_weight": None,
                          "analyzer": "word"}  # "char_wb": n-gramas de caracter (ngram_range en caracteres, p. ej. [3, 5])


def _tfidf(p: dict):
    if p["analyzer"] == "word+char_wb":  # union de dos TF-IDF (palabras + caracteres) con FeatureUnion de scikit-learn; "char_ngram_range" fija los n-gramas de caracter
        return FeatureUnion([("palabras", _tfidf({**p, "analyzer": "word"})),
                             ("caracteres", _tfidf({**p, "analyzer": "char_wb", "ngram_range": p.get("char_ngram_range", [3, 5])}))])
    return TfidfVectorizer(ngram_range=tuple(p["ngram_range"]), min_df=p["min_df"], sublinear_tf=p["sublinear_tf"],
                           lowercase=True, strip_accents="unicode", analyzer=p["analyzer"], max_features=p.get("max_features"),
                           max_df=p.get("max_df", 1.0))


def pesos_muestra(filas: list[dict], cfg_pesos: dict | None) -> list[float] | None:
    """Peso por ejemplo (sample_weight de LinearSVC), multiplicativo y DECLARADO en la configuracion; sin `pesos` devuelve None (comportamiento anterior).
    cfg_pesos = {"por_clase_idioma": {"SPAM|es": 3.0, "LEGITIMO|en": 2.0}, "por_procedencia": {"SINTETICO": 0.8}}. El idioma sale de correo.detectar_idioma (heuristica del proyecto,
    «indeterminado» si no decide) y la procedencia de la columna del corpus; no se inventa ninguna etiqueta. Se combina con class_weight (global): ambos multiplican."""
    if not cfg_pesos:
        return None
    from .correo import detectar_idioma
    pci = cfg_pesos.get("por_clase_idioma", {})
    ppr = cfg_pesos.get("por_procedencia", {})
    salida = []
    for f in filas:
        w = float(pci.get(f"{f['etiqueta']}|{detectar_idioma(f['texto'][:3000])}", 1.0))
        proc = str(f.get("tipo_ejemplo") or "")
        w *= float(ppr.get(proc, 1.0))
        salida.append(w)
    return salida


def construir_pipeline(semilla: int, parametros: dict | None = None) -> Pipeline:
    p = {**PARAMETROS_POR_DEFECTO, **(parametros or {})}
    return Pipeline([("tfidf", _tfidf(p)),
                     ("clf", LinearSVC(C=p["C"], max_iter=p["max_iter"], class_weight=p["class_weight"], random_state=semilla,
                                      loss=p.get("loss", "squared_hinge"), dual=True if p.get("loss") == "hinge" else "auto"))])


def baseline_mayoritario() -> DummyClassifier:
    return DummyClassifier(strategy="most_frequent")


def baseline_estratificado(semilla: int) -> DummyClassifier:
    """Nivel de azar que respeta la distribucion de clases de train."""
    return DummyClassifier(strategy="stratified", random_state=semilla)


def baseline_complement_nb(parametros: dict | None = None) -> Pipeline:
    """Baseline adicional: TF-IDF + ComplementNB (Rennie et al., 2003), estandar en texto corto y desbalanceado."""
    p = {**PARAMETROS_POR_DEFECTO, **(parametros or {})}
    return Pipeline([("tfidf", _tfidf(p)), ("clf", ComplementNB())])


class BaselinePalabrasClave:
    """Baseline opcional: reglas {etiqueta: [palabras]} declaradas por una persona ANTES de abrir test.
    Sin coincidencia -> ABSTENCION (nunca inventa una etiqueta)."""

    def __init__(self, reglas: dict):
        self.reglas = {e: [w.casefold() for w in ws] for e, ws in reglas.items()}

    def fit(self, X, y=None):
        return self

    def predict(self, X):
        salida = []
        for t in X:
            tl = t.casefold()
            puntos = {e: sum(1 for w in ws if re.search(r"\b" + re.escape(w), tl)) for e, ws in self.reglas.items()}
            mejor = max(sorted(puntos), key=lambda e: puntos[e])  # empate: orden alfabetico, determinista
            salida.append(mejor if puntos[mejor] > 0 else ABSTENCION_V2)
        return salida


def entrenar(filas_train, semilla=42, parametros=None) -> Pipeline:
    if len({f["etiqueta"] for f in filas_train}) < 2:
        raise ValueError("se necesitan al menos 2 clases en train")
    pipe = construir_pipeline(semilla, parametros)
    pipe.fit([f["texto"] for f in filas_train], [f["etiqueta"] for f in filas_train])
    return pipe


def versiones_librerias() -> dict:
    return {"python": platform.python_version(), "scikit-learn": sklearn.__version__,
            "numpy": np.__version__, "scipy": scipy.__version__, "joblib": joblib.__version__}


def guardar(pipe, directorio, version, semilla, parametros, sha256_dataset, particiones_ids, notas="", extra=None) -> dict:
    """Escribe modelo.joblib, particiones.json y manifiesto_modelo.json. extra: campos adicionales del experimento."""
    d = Path(directorio)
    d.mkdir(parents=True, exist_ok=True)
    joblib.dump(pipe, d / "modelo.joblib")
    (d / "particiones.json").write_text(json.dumps(particiones_ids, indent=2), encoding="utf-8")
    manifiesto = {
        "version_modelo": version,
        "algoritmo": "TfidfVectorizer+LinearSVC",
        "semilla": semilla,
        "parametros": {**PARAMETROS_POR_DEFECTO, **(parametros or {})},
        "sha256_dataset": sha256_dataset,
        "sha256_modelo": sha256_archivo(d / "modelo.joblib"),
        "librerias": versiones_librerias(),
        "creado_utc": datetime.now(timezone.utc).isoformat(),
        "estado": "BORRADOR",  # nunca VALIDADO desde codigo: lo decide una persona tras la evaluacion
        "notas": notas,
        **(extra or {}),
    }
    (d / "manifiesto_modelo.json").write_text(json.dumps(manifiesto, indent=2, ensure_ascii=False), encoding="utf-8")
    return manifiesto


def cargar_modelo(directorio):
    """joblib usa pickle: cargar SOLO modelos propios. Verifica el hash del manifiesto antes de cargar."""
    d = Path(directorio)
    m = json.loads((d / "manifiesto_modelo.json").read_text(encoding="utf-8"))
    if sha256_archivo(d / "modelo.joblib") != m["sha256_modelo"]:
        raise ValueError("el hash del modelo no coincide con el manifiesto")
    return joblib.load(d / "modelo.joblib"), m
