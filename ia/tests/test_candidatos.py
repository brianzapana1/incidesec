"""Variantes versionadas: mismos pesos, original intacto, guarda por clase y preprocesado declarado (modelo SINTETICO)."""
import json

import pytest

from incidesec_ia import correo
from incidesec_ia.candidatos import crear_variante
from incidesec_ia.entrenar import cargar_modelo

from test_correo_multiclase import _modelo

PHISH = "verifique cuenta urgente banco clave suspendida enlace confirme"


def test_variante_conserva_pesos_y_original_y_no_sobrescribe(tmp_path):
    origen = _modelo(tmp_path, umbral=0.0)
    antes = (origen / "manifiesto_modelo.json").read_bytes()
    m = crear_variante(origen, tmp_path / "v", "prueba-guarda", umbrales_por_clase={"LEGITIMO": 5.0})
    assert m["sha256_modelo"] == cargar_modelo(origen)[1]["sha256_modelo"] and m["estado"] == "BORRADOR"
    assert (origen / "manifiesto_modelo.json").read_bytes() == antes
    with pytest.raises(FileExistsError):
        crear_variante(origen, tmp_path / "v", "otra")


def test_guarda_abstiene_solo_la_clase_predicha_listada_y_declara_los_umbrales(tmp_path):
    origen = _modelo(tmp_path, umbral=0.0)
    base = correo.cargar_multiclase(origen).clasificar("x", PHISH)
    assert base["categoria"] == "PHISHING"
    crear_variante(origen, tmp_path / "g", "g", umbrales_por_clase={"LEGITIMO": 99.0})   # LEGITIMO nunca se acepta; PHISHING usa el global (0)
    r = correo.cargar_multiclase(tmp_path / "g").clasificar("x", PHISH)
    assert r["categoria"] == "PHISHING" and r["umbrales"]["abstencion_legitimo"] == 99.0 and r["umbrales"]["abstencion"] == 0.0
    crear_variante(origen, tmp_path / "h", "h", umbrales_por_clase={"PHISHING": 99.0})
    h = correo.cargar_multiclase(tmp_path / "h").clasificar("x", PHISH)
    assert h["categoria"] is None and h["abstencion"] is True


def test_manifiesto_con_umbrales_por_clase_invalidos_no_carga(tmp_path):
    d = _modelo(tmp_path, umbral=0.0, umbrales_por_clase={"OTRA": 1.0})
    with pytest.raises(ValueError):
        correo.cargar_multiclase(d)


def test_variante_con_preprocesado_declara_su_huella(tmp_path):
    origen = _modelo(tmp_path, umbral=0.0)
    m = crear_variante(origen, tmp_path / "p", "p", preprocesado="ampliado-v3-limpiar")
    assert m["preprocesado"] == "ampliado-v3-limpiar" and len(m["preprocesado_sha256"]) == 64
    assert correo.cargar_multiclase(tmp_path / "p").preprocesado is not None
