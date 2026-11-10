"""Pruebas de LOGICA del flujo entrenar/evaluar (no evaluacion cientifica). Sin asserts sobre calidad predictiva."""
import json

import pytest

from incidesec_ia.entrenar import BaselinePalabrasClave, cargar_modelo, entrenar, guardar
from incidesec_ia.evaluar import cobertura_riesgo, evaluar, margenes, metricas


def _entrenado(filas, semilla=42):
    return entrenar(filas, semilla)


def test_entrenamiento_determinista_con_semilla(filas):
    textos = [f["texto"] for f in filas]
    a, b = _entrenado(filas), _entrenado(filas)
    assert list(a.predict(textos)) == list(b.predict(textos))
    assert margenes(a, textos) == margenes(b, textos)


def test_exige_dos_clases():
    from conftest import fila
    with pytest.raises(ValueError):
        entrenar([fila("1", "uno"), fila("2", "dos")])


def test_manifiesto_hash_y_deteccion_de_alteracion(filas, tmp_path):
    pipe = _entrenado(filas)
    m = guardar(pipe, tmp_path, "v-prueba", 42, None, "0" * 64, {"train": ["E01"]})
    assert m["estado"] == "BORRADOR" and m["semilla"] == 42 and m["sha256_dataset"] == "0" * 64
    assert {"scikit-learn", "numpy", "python"} <= set(m["librerias"])
    cargar_modelo(tmp_path)  # hash correcto
    (tmp_path / "modelo.joblib").write_bytes(b"alterado")
    with pytest.raises(ValueError):
        cargar_modelo(tmp_path)


def test_abstencion_por_umbral_y_cobertura(filas):
    pipe = _entrenado(filas)
    todo = evaluar(pipe, filas, umbral_margen=1e9)
    assert todo["tasa_abstencion"] == 1.0
    assert set(todo["con_abstencion"]["etiquetas"]) <= {"DESCONOCIDA"} | {f["etiqueta"] for f in filas}
    nada = evaluar(pipe, filas, umbral_margen=-1.0)
    # El dataset de prueba ya trae la clase DESCONOCIDA: el modelo puede predecirla sin umbral.
    # Con umbral negativo solo cuenta esa prediccion directa, nunca una abstencion por margen.
    pred, _ = margenes(pipe, [f["texto"] for f in filas])
    assert nada["tasa_abstencion"] == pred.count("DESCONOCIDA") / len(pred)
    assert nada["con_abstencion"]["matriz_confusion"] == nada["sin_abstencion"]["matriz_confusion"]


def test_cobertura_riesgo_logica_manual():
    y = ["A", "A", "B", "B"]
    p = ["A", "B", "B", "A"]
    m = [2.0, 0.1, 1.5, 0.2]
    r = cobertura_riesgo(y, p, m, [0.0, 1.0, 5.0])
    assert r[0] == {"umbral": 0.0, "cobertura": 1.0, "riesgo": 0.5}
    assert r[1] == {"umbral": 1.0, "cobertura": 0.5, "riesgo": 0.0}
    assert r[2]["cobertura"] == 0.0 and r[2]["riesgo"] is None


def test_metricas_valores_conocidos():
    m = metricas(["A", "A", "B", "B"], ["A", "B", "B", "B"])
    assert m["por_clase"]["A"]["precision"] == 1.0 and m["por_clase"]["A"]["recall"] == 0.5
    assert m["matriz_confusion"] == [[1, 1], [0, 2]]


def test_baseline_palabras_clave_y_abstencion():
    b = BaselinePalabrasClave({"PHISHING": ["enlace"], "MALWARE": ["troyano"]})
    assert b.predict(["hay un enlace raro", "troyano detectado", "nada relevante"]) == ["PHISHING", "MALWARE", "DESCONOCIDA"]
