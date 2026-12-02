"""similares-coseno-3 (CANDIDATO que conserva no/sin/ni/not) frente a coseno-2 (vigente): pruebas de MECANISMO con casos sinteticos en espanol e ingles.
No demuestran comprension semantica: la similitud sigue siendo lexica. El umbral sigue provisional y coseno-2 sigue siendo el valor por defecto."""
import pytest

from incidesec_ia.recuperar import MECANISMOS, NEGACIONES, Recuperador

CASOS_NEGACION = [  # (ancla, opuesto por negacion)
    ("El acceso fue autorizado por el responsable del area", "El acceso fue sin autorizado por el responsable del area"),
    ("Se aplico el parche de seguridad en el servidor", "No se aplico el parche de seguridad en el servidor"),
    ("The backup completed with encryption enabled", "The backup completed not encryption enabled"),
    ("El usuario reporto el correo sospechoso", "El usuario no reporto el correo sospechoso"),
]


def _sim(version, a, b):
    r = Recuperador({"x": b}, version).consultar(a, k=1)
    return r[0][1] if r else 0.0


def test_coseno3_conserva_las_cuatro_negaciones_y_coseno2_no():
    assert NEGACIONES <= MECANISMOS["similares-coseno-2"] and not (NEGACIONES & MECANISMOS["similares-coseno-3"])
    assert MECANISMOS["similares-coseno-2"] - NEGACIONES == MECANISMOS["similares-coseno-3"]  # solo cambia eso


@pytest.mark.parametrize("ancla,opuesto", CASOS_NEGACION)
def test_con_negacion_la_similitud_baja_de_1_en_coseno3(ancla, opuesto):
    assert _sim("similares-coseno-3", ancla, opuesto) < 0.999  # ve la diferencia
    assert _sim("similares-coseno-3", ancla, ancla) > 0.999    # texto identico sigue en 1


def test_coseno2_no_distingue_la_negacion_en_los_casos_donde_la_unica_diferencia_es_la_negacion():
    iguales = sum(1 for a, o in CASOS_NEGACION if _sim("similares-coseno-2", a, o) > 0.999)
    assert iguales >= 2  # el defecto documentado: «no»/«sin» se descartan (los casos con otras diferencias lexicas no cuentan)


def test_incidentes_realmente_semejantes_superan_a_los_distintos_con_vocabulario_parecido_en_ambos_mecanismos():
    corpus = {
        "mismo-tipo": "Un empleado ingreso su contrasena en un enlace falso del banco",
        "vocab-parecido-distinto": "El banco de pruebas del laboratorio ingreso un enlace de red nuevo",
        "ajeno": "Inundacion en el sotano por la lluvia",
    }
    for v in MECANISMOS:
        r = Recuperador(corpus, v).consultar("Correo falso del banco pidio ingresar la contrasena en un enlace", k=3)
        ids = [i for i, _ in r]
        assert ids[0] == "mismo-tipo" and "ajeno" not in ids


def test_version_desconocida_se_rechaza():
    with pytest.raises(ValueError):
        Recuperador({"a": "texto"}, "similares-coseno-9")


def test_servicio_usa_coseno2_por_defecto_y_coseno3_solo_si_se_pide(monkeypatch):
    pytest.importorskip("fastapi")
    pytest.importorskip("httpx")
    from fastapi.testclient import TestClient
    from servicio.app import create_app
    cuerpo = {"consulta": {"titulo": "No se aplico el parche"}, "documentos": [{"id": "d", "campos": {"titulo": "Se aplico el parche"}}], "umbral": 0.0}
    monkeypatch.delenv("INCIDESEC_IA_SIMILARES_VERSION", raising=False)
    r2 = TestClient(create_app(token="", permitir_sin_token=True)).post("/v1/similares", json=cuerpo).json()
    r3 = TestClient(create_app(token="", permitir_sin_token=True, version_similares="similares-coseno-3")).post("/v1/similares", json=cuerpo).json()
    assert r2["version_mecanismo"] == "similares-coseno-2" and r3["version_mecanismo"] == "similares-coseno-3"
    assert r2["resultados"][0]["similitud"] > 0.999 and r3["resultados"][0]["similitud"] < r2["resultados"][0]["similitud"]
    with pytest.raises(ValueError):
        create_app(token="", permitir_sin_token=True, version_similares="coseno-x")
