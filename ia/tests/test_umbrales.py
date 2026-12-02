"""Umbrales de abstencion con predicciones sinteticas: el umbral sube cuando los aciertos de margen bajo son pocos y la abstencion cuenta como no detectado."""
import numpy as np

from incidesec_ia.umbrales import CLASES, elegir, evaluar


def _datos():
    rng = np.random.default_rng(1)
    y = np.array(["LEGITIMO"] * 300 + ["PHISHING"] * 200)
    marg = rng.uniform(0, 2, len(y))
    pred = y.copy()
    bajo = marg < 0.5  # los de margen bajo se equivocan la mitad de las veces
    flip = bajo & (rng.uniform(size=len(y)) < 0.5)
    pred[flip] = np.where(y[flip] == "PHISHING", "LEGITIMO", "PHISHING")
    return y, pred, marg


def test_el_umbral_global_deja_el_riesgo_decidido_bajo_el_maximo_y_abstiene_en_margen_bajo():
    y, pred, marg = _datos()
    u = elegir(y, pred, marg)
    t = u["global"]["LEGITIMO"]
    assert 0.0 < t <= 2.0
    e = evaluar(y, pred, marg, u["global"])
    assert 1 - e["accuracy_entre_decididos"] <= 0.02 + 1e-9 and e["cobertura"] < 1.0


def test_guarda_legitimo_nunca_es_menor_que_el_global_y_el_recall_efectivo_cuenta_abstenciones():
    y, pred, marg = _datos()
    u = elegir(y, pred, marg)
    assert u["guarda_legitimo"]["LEGITIMO"] >= u["global"]["LEGITIMO"]
    e = evaluar(y, pred, marg, dict.fromkeys(CLASES, 10.0))  # umbral enorme: abstiene todo
    assert e["cobertura"] == 0.0 and e["recall_efectivo"]["PHISHING"] == 0.0


def test_la_matriz_con_abstencion_suma_el_soporte_de_cada_clase():
    y, pred, marg = _datos()
    e = evaluar(y, pred, marg, elegir(y, pred, marg)["guarda_legitimo"])
    for c, fila in e["matriz_con_abstencion"]["filas"].items():
        assert sum(fila) == e["soporte"][c]
    assert e["legitimos_retenidos_o_abstenidos"]["de"] == e["soporte"]["LEGITIMO"]
