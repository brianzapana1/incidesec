"""Evaluacion del preprocesado con un modelo SINTETICO de vocabulario inventado: verifica el mecanismo (candidato nuevo, original intacto, condiciones A/B/C, test cerrado)."""
import csv
import json

import pytest

from incidesec_ia import evaluar_preprocesado as ev
from incidesec_ia.entrenar import cargar_modelo
from incidesec_ia.preprocesado import sha256_preprocesado

from test_correo_multiclase import _modelo


def _datos(tmp_path):
    filas = [("E1", "oferta gratis premio [URL] gana ya", "SPAM"), ("E2", "verifique cuenta banco clave [URL] urgente", "PHISHING"),
             ("E3", "reunion lunes informe adjunto saludos [EMAIL]", "LEGITIMO"), ("E4", "acta de la reunion", "LEGITIMO")]
    ds = tmp_path / "d.csv"
    with ds.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["id_ejemplo", "texto", "etiqueta"])
        w.writerows(filas)
    pt = tmp_path / "p.json"
    pt.write_text(json.dumps({"train": [], "val": [f[0] for f in filas], "test": ["T1"]}), encoding="utf-8")
    return ds, pt


def test_el_candidato_conserva_pesos_y_original_y_declara_la_huella(tmp_path):
    origen = _modelo(tmp_path)
    antes = (origen / "manifiesto_modelo.json").read_bytes()
    m = ev.crear_candidato(origen, tmp_path / "cand", "prueba-prep1")
    assert (origen / "manifiesto_modelo.json").read_bytes() == antes
    assert m["sha256_modelo"] == cargar_modelo(origen)[1]["sha256_modelo"] and m["preprocesado_sha256"] == sha256_preprocesado("ampliado-v3-limpiar")
    with pytest.raises(FileExistsError):
        ev.crear_candidato(origen, tmp_path / "cand", "otra")


def test_evaluar_produce_las_tres_condiciones_y_la_normalizacion_restituye_el_marcador(tmp_path):
    ds, pt = _datos(tmp_path)
    r = ev.evaluar(_modelo(tmp_path), ds, pt, "val")
    assert set(r["condiciones"]) == {"A_corpus_con_marcadores", "B_url_cruda_sin_normalizar", "C_url_cruda_normalizada"}
    assert r["mensajes_con_marcador"] == 3 and r["cambios_de_prediccion_con_marcador"]["C_frente_a_A"] == 0
    assert r["idempotencia_limpieza_sobre_particion"]["no_idempotentes"] == 0
    assert all(v["idempotente"] for v in r["estres"].values())


def test_el_test_sellado_no_se_abre(tmp_path):
    ds, pt = _datos(tmp_path)
    with pytest.raises(ValueError):
        ev.evaluar(_modelo(tmp_path), ds, pt, "test")
