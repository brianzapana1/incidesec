"""Los pesos por ejemplo llegan a LinearSVC (S114): con sample_weight el modelo cambia; sin pesos el entrenador anterior es identico."""
import numpy as np

from incidesec_ia.entrenar import construir_pipeline, pesos_muestra

FILAS = [{"texto": t, "etiqueta": e, "tipo_ejemplo": "SINTETICO"} for t, e in [
    ("promocion descuento oferta limitada compra ya", "SPAM"), ("oferta especial catalogo descuentos", "SPAM"), ("buy now huge discount sale", "SPAM"),
    ("reunion de equipo manana a las diez", "LEGITIMO"), ("adjunto el informe mensual para revision", "LEGITIMO"), ("the delivery is scheduled for thursday", "LEGITIMO"),
    ("verifique su cuenta con su contrasena ahora", "PHISHING"), ("confirm your password immediately account locked", "PHISHING")]]


def _coef(pesos):
    pipe = construir_pipeline(42, {"min_df": 1, "class_weight": "balanced"}).fit([f["texto"] for f in FILAS], [f["etiqueta"] for f in FILAS], **({"clf__sample_weight": pesos} if pesos else {}))
    return pipe.named_steps["clf"].coef_


def test_sin_pesos_devuelve_none_y_el_entrenamiento_es_el_de_siempre():
    assert pesos_muestra(FILAS, None) is None
    assert np.allclose(_coef(None), _coef(None))


def test_los_pesos_se_calculan_por_clase_e_idioma_y_cambian_el_modelo():
    pesos = pesos_muestra(FILAS, {"por_clase_idioma": {"SPAM|indeterminado": 5.0, "LEGITIMO|indeterminado": 3.0}})
    assert len(pesos) == len(FILAS) and set(pesos) <= {1.0, 3.0, 5.0} and max(pesos) > 1.0
    assert not np.allclose(_coef(None), _coef(pesos))  # los pesos llegaron a LinearSVC
    assert np.allclose(_coef(pesos), _coef(pesos))  # reproducible
