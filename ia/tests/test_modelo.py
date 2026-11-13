"""Pruebas de LOGICA de entrenamiento y metricas (no evaluacion cientifica). Sin asserts sobre calidad predictiva."""
import pytest

from incidesec_ia.entrenar import BaselinePalabrasClave, baseline_complement_nb, cargar_modelo, entrenar, guardar
from incidesec_ia.evaluar import (bootstrap_ic, cobertura_riesgo, con_abstencion, elegir_umbral, errores, margenes, metricas,
                                  selectiva)
from incidesec_ia.esquema import ABSTENCION_V2


def _cls(filas):
    return [f for f in filas if f["etiqueta"] != "DESCONOCIDA"]


def test_entrenamiento_determinista_con_semilla(filas):
    textos = [f["texto"] for f in filas]
    a, b = entrenar(_cls(filas), 42), entrenar(_cls(filas), 42)
    assert list(a.predict(textos)) == list(b.predict(textos))
    assert margenes(a, textos) == margenes(b, textos)


def test_exige_dos_clases():
    from conftest import fila
    with pytest.raises(ValueError):
        entrenar([fila("1", "uno"), fila("2", "dos")])


def test_manifiesto_hash_y_deteccion_de_alteracion(filas, tmp_path):
    m = guardar(entrenar(_cls(filas)), tmp_path, "v-prueba", 42, None, "0" * 64, {"train": ["E01"]}, extra={"datos_ensayo": True})
    assert m["estado"] == "BORRADOR" and m["semilla"] == 42 and m["sha256_dataset"] == "0" * 64 and m["datos_ensayo"] is True
    assert {"scikit-learn", "numpy", "python"} <= set(m["librerias"])
    cargar_modelo(tmp_path)  # hash correcto
    (tmp_path / "modelo.joblib").write_bytes(b"alterado")
    with pytest.raises(ValueError):
        cargar_modelo(tmp_path)


def test_abstencion_no_es_una_clase_del_promedio_macro():
    y, p = ["A", "A", "B", "B"], ["A", "A", "B", "B"]
    marg = [2.0, 0.1, 2.0, 0.1]
    # con abstencion como prediccion, las metricas con clases fijas la cuentan como error, nunca como clase
    m = metricas(y, con_abstencion(p, marg, 1.0), ["A", "B"])
    assert m["etiquetas"] == ["A", "B"] and m["predichas_fuera_de_clases"] == 2
    s = selectiva(y, p, marg, 1.0, ["A", "B"])
    assert s["cobertura"] == 0.5 and s["riesgo"] == 0.0 and s["metricas_cubiertos"]["f1_macro"] == 1.0


def test_cobertura_riesgo_logica_manual():
    y, p, m = ["A", "A", "B", "B"], ["A", "B", "B", "A"], [2.0, 0.1, 1.5, 0.2]
    r = cobertura_riesgo(y, p, m, [0.0, 1.0, 5.0])
    assert r[0] == {"umbral": 0.0, "cobertura": 1.0, "riesgo": 0.5}
    assert r[1] == {"umbral": 1.0, "cobertura": 0.5, "riesgo": 0.0}
    assert r[2]["cobertura"] == 0.0 and r[2]["riesgo"] is None


def test_elegir_umbral_por_riesgo_y_por_cobertura():
    y, p, m = ["A", "A", "B", "B"], ["A", "B", "B", "A"], [2.0, 0.1, 1.5, 0.2]
    assert elegir_umbral(y, p, m, riesgo_max=0.0)["umbral"] == 1.5  # el menor umbral con riesgo 0
    assert elegir_umbral(y, p, m, cobertura_min=0.75)["umbral"] == 0.2  # el mayor umbral que cubre >= 75 %
    assert elegir_umbral(y, p, m)["umbral"] == 0.0
    nada = elegir_umbral(["A"], ["B"], [1.0], riesgo_max=0.0)
    assert nada["cumple"] is False and nada["umbral"] == 0.0
    with pytest.raises(ValueError):
        elegir_umbral(y, p, m, riesgo_max=0.1, cobertura_min=0.5)


def test_metricas_valores_conocidos_weighted_y_normalizada():
    m = metricas(["A", "A", "B", "B"], ["A", "B", "B", "B"], ["A", "B"])
    assert m["por_clase"]["A"]["precision"] == 1.0 and m["por_clase"]["A"]["recall"] == 0.5
    assert m["matriz_confusion"] == [[1, 1], [0, 2]]
    assert m["matriz_normalizada_por_fila"] == [[0.5, 0.5], [0.0, 1.0]]
    assert m["f1_weighted"] == pytest.approx((2 / 3 + 0.8) / 2)


def test_clase_sin_casos_cuenta_en_el_macro_con_f1_cero():
    m = metricas(["A", "A"], ["A", "A"], ["A", "B"])
    assert m["por_clase"]["B"]["soporte"] == 0 and m["f1_macro"] == 0.5


def test_bootstrap_determinista_y_contiene_el_punto():
    y, p = ["A", "B"] * 10, ["A", "B"] * 9 + ["B", "A"]
    a, b = bootstrap_ic(y, p, ["A", "B"], 200, 1), bootstrap_ic(y, p, ["A", "B"], 200, 1)
    assert a == b and a["accuracy"][0] <= 0.9 <= a["accuracy"][1]


def test_errores_sin_textos_ordenados_por_margen():
    e = errores(["x", "y", "z"], ["A", "A", "B"], ["B", "A", "A"], [0.2, 1.0, 0.9])
    assert [x["id"] for x in e["errores_con_margen_alto_primero"]] == ["z", "x"] and e["total_errores"] == 2


def test_baselines_palabras_clave_abstiene_y_complement_nb_entrena(filas):
    b = BaselinePalabrasClave({"PHISHING": ["enlace"], "MALWARE": ["troyano"]})
    assert b.predict(["hay un enlace raro", "troyano detectado", "nada relevante"]) == ["PHISHING", "MALWARE", ABSTENCION_V2]
    nb = baseline_complement_nb().fit([f["texto"] for f in _cls(filas)], [f["etiqueta"] for f in _cls(filas)])
    assert set(nb.predict(["troyano"])) <= {f["etiqueta"] for f in _cls(filas)}


def test_aportes_reconstruyen_el_margen_exacto_multiclase_y_binario(filas):
    """La explicacion no se inventa: la suma de TODOS los aportes mas la diferencia de interceptos es el margen."""
    import numpy as np
    from incidesec_ia.evaluar import aportes
    cls = _cls(filas)
    binario = [f for f in cls if f["etiqueta"] in {cls[0]["etiqueta"], next(g["etiqueta"] for g in cls if g["etiqueta"] != cls[0]["etiqueta"])}]
    for datos in (cls, binario):
        pipe = entrenar(datos, 42)
        texto = datos[0]["texto"]
        a = aportes(pipe, texto, k=10_000)
        _, m = margenes(pipe, [texto])
        clf = pipe.named_steps["clf"]
        s = np.asarray(clf.decision_function(pipe.named_steps["tfidf"].transform([texto])))
        if clf.coef_.shape[0] == 1:
            base = 2 * float(np.sign(s[0])) * float(clf.intercept_[0])  # margen = 2|w.x+b|
        else:
            o = np.argsort(s[0])
            base = float(clf.intercept_[o[-1]] - clf.intercept_[o[-2]])
        assert abs(sum(x["aporte"] for x in a) + base - m[0]) < 1e-4
        assert {x["termino"] for x in a} <= set(pipe.named_steps["tfidf"].build_analyzer()(texto))  # solo n-gramas del propio texto
        assert len(aportes(pipe, texto)) <= 8
