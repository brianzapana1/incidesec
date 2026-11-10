"""Entrenamiento reproducible: Pipeline TF-IDF + LinearSVC, con baselines. NO se ejecuta contra datos reales en este repo."""
from __future__ import annotations

import argparse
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
from sklearn.pipeline import Pipeline
from sklearn.svm import LinearSVC

from .esquema import ABSTENCION, exigir_valido
from .importar import leer_filas, sha256_archivo
from .limpieza import agrupar_relacionados, deduplicar
from .particion import clases_ausentes, dividir, verificar_fuga

PARAMETROS_POR_DEFECTO = {"ngram_range": [1, 2], "min_df": 1, "sublinear_tf": True, "C": 1.0, "max_iter": 10000}


def construir_pipeline(semilla: int, parametros: dict | None = None) -> Pipeline:
    p = {**PARAMETROS_POR_DEFECTO, **(parametros or {})}
    return Pipeline([
        ("tfidf", TfidfVectorizer(ngram_range=tuple(p["ngram_range"]), min_df=p["min_df"],
                                  sublinear_tf=p["sublinear_tf"], lowercase=True, strip_accents="unicode")),
        ("clf", LinearSVC(C=p["C"], max_iter=p["max_iter"], random_state=semilla)),
    ])


def baseline_mayoritario() -> DummyClassifier:
    return DummyClassifier(strategy="most_frequent")


class BaselinePalabrasClave:
    """Baseline opcional: reglas {etiqueta: [palabras]} declaradas por una persona. Sin coincidencia -> DESCONOCIDA."""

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
            salida.append(mejor if puntos[mejor] > 0 else ABSTENCION)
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


def guardar(pipe, directorio, version, semilla, parametros, sha256_dataset, particiones_ids, notas="") -> dict:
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
        "estado": "BORRADOR",  # nunca VALIDADO desde este script: requiere evaluacion humana aprobada
        "notas": notas,
    }
    (d / "manifiesto_modelo.json").write_text(json.dumps(manifiesto, indent=2), encoding="utf-8")
    return manifiesto


def cargar_modelo(directorio):
    """joblib usa pickle: cargar SOLO modelos propios. Verifica el hash del manifiesto antes de cargar."""
    d = Path(directorio)
    m = json.loads((d / "manifiesto_modelo.json").read_text(encoding="utf-8"))
    if sha256_archivo(d / "modelo.joblib") != m["sha256_modelo"]:
        raise ValueError("el hash del modelo no coincide con el manifiesto")
    return joblib.load(d / "modelo.joblib"), m


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--dataset", required=True, help="dataset.jsonl o .csv autorizado")
    p.add_argument("--salida", required=True)
    p.add_argument("--version", required=True)
    p.add_argument("--semilla", type=int, default=42)
    p.add_argument("--permitir-prueba", action="store_true", help="solo pruebas de logica")
    a = p.parse_args(argv)
    filas = leer_filas(a.dataset)
    exigir_valido(filas, permitir_prueba=a.permitir_prueba)
    filas, info = deduplicar(filas)
    grupos = agrupar_relacionados(filas)
    parts = dividir(filas, grupos, semilla=a.semilla)
    fuga = verificar_fuga(parts, grupos)
    if fuga["grupos_en_varias_particiones"] or fuga["textos_duplicados_entre_particiones"]:
        raise SystemExit("fuga entre particiones: abortado")
    pipe = entrenar(parts["train"], a.semilla)
    m = guardar(pipe, a.salida, a.version, a.semilla, None, sha256_archivo(a.dataset),
                {k: [f["id_ejemplo"] for f in v] for k, v in parts.items()})
    print(f"OK modelo={a.version} train={len(parts['train'])} val={len(parts['val'])} test={len(parts['test'])} "
          f"duplicados_quitados={len(info['exactos']) + len(info['casi_duplicados'])} "
          f"clases_ausentes={clases_ausentes(parts)} sha256_modelo={m['sha256_modelo']}")


if __name__ == "__main__":
    main()
