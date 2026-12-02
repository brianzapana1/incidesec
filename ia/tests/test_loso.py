"""LOSO: neutralizacion de artefactos y metricas por pliegue con clases ausentes (datos sinteticos)."""
import numpy as np

from incidesec_ia.loso import loso, metricas_pliegue, neutralizar


def test_neutralizar_quita_marcadores_prefijos_simbol_y_cifras():
    assert neutralizar("RE: Fwd: Pedido 123 [URL] simbol ok [DATO]") == "Pedido 000 ok"


def test_metricas_solo_de_clases_presentes_y_abstencion_cuenta_como_fallo():
    y = ["PHISHING", "PHISHING", "PHISHING", "PHISHING"]
    pred = ["PHISHING", "PHISHING", "LEGITIMO", "PHISHING"]
    marg = np.array([1.0, 0.1, 1.0, 1.0])
    m = metricas_pliegue(y, pred, marg, umbral=0.5)
    assert list(m["soporte"]) == ["PHISHING"] and m["exactitud_balanceada"] == 0.75
    assert m["con_umbral"]["cobertura"] == 0.75
    assert m["con_umbral"]["recall_efectivo_abstencion_cuenta_como_fallo"]["PHISHING"] == 0.5
    assert m["con_umbral"]["phishing_decidido_legitimo"] == {"n": 1, "de": 4}


def test_loso_marca_pliegues_de_una_clase_como_no_multiclase():
    rng = np.random.default_rng(0)
    pal = {"LEGITIMO": "reunion informe lunes saludos cordiales", "SPAM": "oferta gratis premio gana ya", "PHISHING": "verifique cuenta banco clave urgente"}
    textos, y, src = [], [], []
    for s, clases in (("A", ["LEGITIMO", "SPAM"]), ("B", ["PHISHING", "LEGITIMO"]), ("C", ["PHISHING"])):
        for c in clases:
            for i in range(40):
                textos.append(f"{pal[c]} {s} {rng.integers(1000)}")
                y.append(c)
                src.append(s)
    r = loso(textos, np.array(y), np.array(src), "neutral", umbral=0.0)
    assert r["pliegues"]["C"]["evaluable_multiclase"] is False and r["pliegues"]["A"]["evaluable_multiclase"] is True
    assert "C" in r["agregado"]["recall_de_la_unica_clase_pliegues_de_una_clase"]
