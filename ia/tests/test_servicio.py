"""OPCIONAL: requiere requirements-servicio.txt. Pruebas de contrato/limites, no de calidad del modelo."""
import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")
from fastapi.testclient import TestClient  # noqa: E402

from incidesec_ia.entrenar import entrenar, guardar  # noqa: E402
from servicio.app import MAX_TEXTO, create_app  # noqa: E402

pytestmark = pytest.mark.servicio


def test_clasificar_503_sin_modelo():
    assert TestClient(create_app()).post("/clasificar", json={"texto": "hola"}).status_code == 503


def test_clasificar_con_modelo_de_prueba(filas, tmp_path):
    guardar(entrenar(filas), tmp_path, "v-prueba", 42, None, "0" * 64, {})
    c = TestClient(create_app(str(tmp_path), umbral_margen=1e9))
    r = c.post("/clasificar", json={"texto": "troyano detectado"})
    assert r.status_code == 200 and r.json()["abstencion"] is True and r.json()["etiqueta"] == "DESCONOCIDA"
    assert r.json()["version_modelo"] == "v-prueba" and r.json()["estado_modelo"] == "BORRADOR"


def test_rechaza_organizacion_del_cliente_y_limite_de_tamano():
    c = TestClient(create_app())
    assert c.post("/clasificar", json={"texto": "x", "organizacion_id": "o1"}).status_code == 422
    assert c.post("/clasificar", json={"texto": "x" * (MAX_TEXTO + 1)}).status_code == 422


def test_similares_solo_sobre_documentos_enviados():
    c = TestClient(create_app())
    docs = [{"id": "a", "texto": "troyano en ejecutable"}, {"id": "b", "texto": "fuerza bruta rdp"}]
    r = c.post("/similares", json={"consulta": "troyano", "documentos": docs, "k": 3})
    assert r.status_code == 200 and [x["id"] for x in r.json()["resultados"]] == ["a"]


def test_resumen_trazable():
    r = TestClient(create_app()).post("/resumen", json={"campos": {"titulo": "T", "descripcion": "Una frase."}})
    assert r.status_code == 200 and {f["campo"] for f in r.json()["frases"]} == {"titulo", "descripcion"}
