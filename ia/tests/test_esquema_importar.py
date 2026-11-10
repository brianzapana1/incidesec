"""Pruebas de LOGICA (no evaluacion cientifica). Ver aviso en conftest.py."""
import hashlib
import json

import pytest

from conftest import CSV
from incidesec_ia.esquema import validar_filas
from incidesec_ia.importar import importar


def test_fixture_valido_solo_con_permiso_de_prueba(filas):
    assert validar_filas(filas, permitir_prueba=True) == []
    assert any("SINTETICO_PRUEBA" in e for e in validar_filas(filas))


def test_detecta_columna_faltante(filas):
    for f in filas:
        del f["grupo_escenario"]
    assert any("grupo_escenario" in e for e in validar_filas(filas, permitir_prueba=True))


def test_etiqueta_tipo_procedencia_invalidos(filas):
    filas[0]["etiqueta"] = "INVENTADA"
    filas[1]["tipo_ejemplo"] = "OTRO"
    filas[2]["procedencia"] = " "
    e = " ".join(validar_filas(filas, permitir_prueba=True))
    assert "etiqueta" in e and "tipo_ejemplo" in e and "procedencia" in e


def test_errores_no_filtran_texto(filas):
    filas[0]["etiqueta"] = "INVENTADA"
    assert filas[0]["texto"] not in " ".join(validar_filas(filas, permitir_prueba=True))


def test_abstencion_es_etiqueta_valida(filas):
    assert any(f["etiqueta"] == "DESCONOCIDA" for f in filas)
    assert validar_filas(filas, permitir_prueba=True) == []


def test_importar_manifiesto_hash_y_sin_contenido_en_stdout(tmp_path, capsys):
    m = importar(CSV, tmp_path / "d", "Persona Autorizada (prueba)", permitir_prueba=True)
    assert m["sha256_origen"] == hashlib.sha256(CSV.read_bytes()).hexdigest()
    assert m["total_registros"] == 24 and m["contiene_sintetico_prueba"] is True
    escrito = json.loads((tmp_path / "d" / "manifiesto_dataset.json").read_text(encoding="utf-8"))
    assert escrito["sha256_origen"] == m["sha256_origen"]
    assert "Correo urgente" not in json.dumps(escrito)
    assert capsys.readouterr().out == ""


def test_importar_exige_autorizacion_y_rechaza_prueba_por_defecto(tmp_path):
    with pytest.raises(ValueError):
        importar(CSV, tmp_path / "a", "  ", permitir_prueba=True)
    with pytest.raises(ValueError):
        importar(CSV, tmp_path / "b", "alguien")
