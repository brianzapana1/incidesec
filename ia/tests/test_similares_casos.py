"""Similitud de incidentes (TF-IDF + coseno): casos de comportamiento del contrato POST /v1/similares. Son pruebas de MECANISMO, no de calidad semantica:
la similitud es LEXICA (palabras compartidas), no equivalencia semantica garantizada, y el umbral es provisional (umbral_validado = false). El aislamiento por
organizacion y la exclusion del incidente original los hace Spring (IaIT); el servicio solo compara los documentos que recibe."""
import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")
from fastapi.testclient import TestClient  # noqa: E402

from servicio.app import UMBRAL_PROVISIONAL, create_app  # noqa: E402

pytestmark = pytest.mark.servicio

DOCS = [
    {"id": "phishing-banco", "campos": {"titulo": "Correo que suplanta al banco", "descripcion": "Un usuario ingreso su contrasena en un enlace falso del banco"}},
    {"id": "phishing-sat", "campos": {"titulo": "Correo falso de la autoridad tributaria", "descripcion": "Pide ingresar la contrasena en un enlace falso"}},
    {"id": "malware-caja", "campos": {"titulo": "Troyano en el equipo de caja", "descripcion": "El antivirus detecto un troyano en un ejecutable"}},
    {"id": "disco-lleno", "campos": {"titulo": "Servidor de archivos sin espacio", "descripcion": "El disco del servidor se lleno por los respaldos"}},
]


def _post(consulta, documentos=DOCS, **kw):
    c = TestClient(create_app(token="", permitir_sin_token=True))
    return c.post("/v1/similares", json={"consulta": consulta, "documentos": documentos, **kw}).json()


def test_texto_identico_es_el_primero_con_similitud_maxima():
    r = _post(DOCS[0]["campos"])
    assert r["resultados"][0]["id"] == "phishing-banco" and r["resultados"][0]["similitud"] > 0.99


def test_texto_parcialmente_parecido_queda_por_debajo_del_identico_y_los_relacionados_antes_que_los_ajenos():
    r = _post({"titulo": "Correo falso pide contrasena en enlace"})
    ids = [x["id"] for x in r["resultados"]]
    assert ids[:2] == ["phishing-sat", "phishing-banco"] or ids[:2] == ["phishing-banco", "phishing-sat"]
    assert "disco-lleno" not in ids
    sims = [x["similitud"] for x in r["resultados"]]
    assert sims == sorted(sims, reverse=True) and all(0 < s <= 1 for s in sims)


def test_incidentes_no_relacionados_no_dan_antecedentes():
    r = _post({"titulo": "Inundacion en el sotano", "descripcion": "Entro agua por la lluvia"})
    assert r["sin_antecedentes"] is True and r["resultados"] == []


def test_texto_insuficiente_o_vacio_no_inventa_resultados():
    assert _post({"titulo": ""})["resultados"] == []
    assert _post({"otro_campo": "troyano"})["resultados"] == []  # campos ajenos se ignoran
    assert _post({"titulo": "a"})["sin_antecedentes"] is True


def test_sin_documentos_el_contrato_lo_rechaza_y_spring_no_llama():
    r = _post({"titulo": "troyano"}, documentos=[])
    assert r["codigo"] == "SOLICITUD_INVALIDA"  # al menos 1 documento; la ausencia de antecedentes la resuelve Spring antes de llamar


def test_las_palabras_funcionales_no_crean_parecido():
    # "en el" y "de la" compartidos no pueden hacer parecidos a dos incidentes sin relacion (v1 los contaba y superaba el umbral provisional)
    r = _post({"titulo": "Entro agua en el sotano de la sucursal"}, documentos=[DOCS[3]])
    assert r["resultados"] == [] and r["version_mecanismo"] == "similares-coseno-2"


def test_el_umbral_filtra_y_k_limita():
    todos = _post({"titulo": "Correo falso pide contrasena en enlace"}, umbral=0.0, k=10)["resultados"]
    pocos = _post({"titulo": "Correo falso pide contrasena en enlace"}, umbral=0.0, k=1)["resultados"]
    estricto = _post({"titulo": "Correo falso pide contrasena en enlace"}, umbral=0.99)["resultados"]
    assert len(pocos) == 1 and len(todos) >= len(pocos) and estricto == []


def test_el_umbral_por_defecto_es_provisional_y_no_validado():
    r = _post({"titulo": "troyano"})
    assert r["umbral"] == UMBRAL_PROVISIONAL and r["umbral_validado"] is False


def test_solo_se_comparan_los_documentos_recibidos_otro_incidente_no_aparece():
    # el servicio no tiene memoria entre llamadas: lo que no se envia (otra organizacion, el propio incidente) no puede aparecer
    r = _post({"titulo": "Troyano en el equipo de caja"}, documentos=[DOCS[3]])
    assert r["resultados"] == []
    r2 = _post({"titulo": "Troyano en el equipo de caja"})
    assert "id" in r2["resultados"][0] and r2["resultados"][0]["id"] == "malware-caja"
