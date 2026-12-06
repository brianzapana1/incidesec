"""S77: TF-IDF palabras+caracteres (FeatureUnion) y complemento cotidiano sin solape con la bateria exploratoria."""
import sys
from pathlib import Path

import joblib

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "datos" / "propio"))
from incidesec_ia.entrenar import construir_pipeline  # noqa: E402
from preparar_corpus_s77 import MENSAJES  # noqa: E402
from sensibilidad_abstencion import BATERIA  # noqa: E402


def test_union_palabras_y_caracteres_entrena_predice_y_se_serializa(tmp_path):
    p = construir_pipeline(42, {"analyzer": "word+char_wb", "ngram_range": [1, 2], "char_ngram_range": [3, 5], "min_df": 1})
    X = ["reunion de mañana", "factura adjunta", "gana dinero ya", "oferta compra ya", "verifique su cuenta", "ingrese su clave"]
    y = ["LEGITIMO", "LEGITIMO", "SPAM", "SPAM", "PHISHING", "PHISHING"]
    p.fit(X, y)
    assert p.decision_function(["hola"]).shape == (1, 3)
    joblib.dump(p, tmp_path / "m.joblib")
    assert list(joblib.load(tmp_path / "m.joblib").predict(["factura adjunta"])) == ["LEGITIMO"]


def test_complemento_no_repite_la_bateria_y_tiene_las_tres_clases_en_dos_idiomas():
    textos = {t.strip().lower() for _, t, _ in BATERIA}
    assert not any(m.strip().lower() in textos for _, _, m in MENSAJES)
    assert len({m for _, _, m in MENSAJES}) == len(MENSAJES)
    assert {(i, e) for i, e, _ in MENSAJES} == {(i, e) for i in ("es", "en") for e in ("LEGITIMO", "SPAM", "PHISHING")}
