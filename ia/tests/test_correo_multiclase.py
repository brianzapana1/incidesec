"""Candidato multiclase de correo (correo.Multiclase) y su seleccion en FastAPI. Modelos SINTETICOS de vocabulario inventado: verifican contrato, abstencion, categoria,
version, hash, seleccion y rollback; NO miden la calidad de ningun modelo. El contrato JSON replica lo que valida el backend (ClienteIa.validarClasificacionCorreo)."""
import json
import random

import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")
from fastapi.testclient import TestClient  # noqa: E402

from incidesec_ia import correo  # noqa: E402
from incidesec_ia.entrenar import entrenar, guardar  # noqa: E402
from servicio.app import create_app  # noqa: E402
from test_correo import COMUN, LEGIT_EN, LEGIT_ES, PHISH, SPAM  # noqa: E402

CATEGORIAS_BACKEND = {"LEGITIMO", "SPAM", "PHISHING"}
MANIFIESTO = {"datos_ensayo": False, "version_taxonomia": correo.TAXONOMIA_MULTICLASE, "etiquetas": ["LEGITIMO", "SPAM", "PHISHING"], "umbral_abstencion": 0.5}


def _modelo(tmp_path, nombre="multi", umbral=0.5, **extra):
    rng = random.Random(5)
    txt = lambda vocab: " ".join(rng.choice(vocab) for _ in range(8)) + " " + " ".join(rng.choice(COMUN) for _ in range(2))
    filas = [{"id_ejemplo": f"{e[:2]}{n}-{i}", "texto": txt(v), "etiqueta": e} for n, (e, v) in enumerate((("PHISHING", PHISH), ("SPAM", SPAM), ("LEGITIMO", LEGIT_ES + LEGIT_EN))) for i in range(40)]
    d = tmp_path / nombre
    guardar(entrenar(filas), d, "propio-prueba-multiclase-1", 42, None, "0" * 64, {}, extra={**MANIFIESTO, "umbral_abstencion": umbral, **extra})
    return d


def _valido_para_backend(r: dict):
    """Lo que exige ClienteIa.validarClasificacionCorreo."""
    assert isinstance(r["abstencion"], bool) and isinstance(r["margenes"], dict) and isinstance(r["umbrales"], dict) and isinstance(r["version_cascada"], str)
    assert isinstance(r["modelos"], list) and 1 <= len(r["modelos"]) <= 5
    assert all(isinstance(m[k], str) for m in r["modelos"] for k in ("version_modelo", "sha256_modelo", "estado", "version_taxonomia"))
    assert (r["categoria"] in CATEGORIAS_BACKEND) if r["categoria"] is not None else r["abstencion"] is True


def test_carga_y_contrato_categoria_version_y_hash(tmp_path):
    m = correo.cargar_multiclase(_modelo(tmp_path, umbral=0.0))
    r = m.clasificar("Aviso", "verifique cuenta urgente banco clave suspendida enlace confirme")
    _valido_para_backend(r)
    assert r["categoria"] == "PHISHING" and r["abstencion"] is False and r["version_cascada"] == "propio-prueba-multiclase-1"
    assert r["modelos"][0]["estado"] == "BORRADOR" and len(r["modelos"][0]["sha256_modelo"]) == 64 and r["modelos"][0]["version_taxonomia"] == correo.TAXONOMIA_MULTICLASE
    assert r["margenes"]["phishing"] == r["margenes"]["top1_top2"] > 0 and {"puntaje_legitimo", "puntaje_spam", "puntaje_phishing"} <= set(r["margenes"])
    assert r["umbrales"] == {"abstencion": 0.0} and r["tipo_clasificador"] == "multiclase"
    assert m.clasificar("", "viagra premio gratis oferta loteria ganador")["categoria"] == "SPAM"
    assert m.clasificar("", "reunion informe agenda equipo proyecto cliente")["categoria"] == "LEGITIMO"


def test_abstencion_por_margen_bajo_el_umbral_no_da_categoria(tmp_path):
    m = correo.cargar_multiclase(_modelo(tmp_path, umbral=1e9))
    r = m.clasificar("Aviso", "verifique cuenta urgente banco clave")
    _valido_para_backend(r)
    assert r["abstencion"] is True and r["categoria"] is None and "phishing" not in {k for k in r["margenes"] if not k.startswith("puntaje") and k != "top1_top2"}


def test_el_hash_del_manifiesto_y_las_clases_se_verifican(tmp_path):
    d = _modelo(tmp_path)
    (d / "modelo.joblib").write_bytes(b"alterado")
    with pytest.raises(ValueError):
        correo.cargar_multiclase(d)  # hash distinto
    with pytest.raises(ValueError):
        correo.cargar_multiclase(_modelo(tmp_path, "otra_taxonomia", version_taxonomia="v2-incidentes"))
    with pytest.raises(ValueError):
        correo.cargar_multiclase(_modelo(tmp_path, "ensayo", datos_ensayo=True))  # modelo de ensayo no permitido
    assert correo.cargar_multiclase(_modelo(tmp_path, "ensayo_ok", datos_ensayo=True), permitir_ensayo=True)
    # las variantes ampliadas de la misma tarea (multiclase-correo-ampliado-vN) se cargan; otras taxonomias no
    assert correo.cargar_multiclase(_modelo(tmp_path, "ampliado", version_taxonomia="multiclase-correo-ampliado-v3"))


def _cliente(**kw):
    return TestClient(create_app(permitir_sin_token=True, permitir_ensayo=False, **kw))


CUERPO = {"asunto": "Aviso", "texto": "verifique cuenta urgente banco clave suspendida enlace confirme", "urls": []}


def test_fastapi_modo_multiclase_estado_y_clasificacion(tmp_path):
    c = _cliente(correo_modo="multiclase", modelo_correo_multiclase_dir=str(_modelo(tmp_path, umbral=0.0)))
    e = c.get("/v1/estado").json()["clasificador_correo"]
    assert e["disponible"] is True and e["modo"] == "multiclase" and e["version_cascada"] == "propio-prueba-multiclase-1" and e["modelos"][0]["estado"] == "BORRADOR"
    r = c.post("/v1/clasificar-correo", json=CUERPO)
    assert r.status_code == 200
    _valido_para_backend(r.json())
    assert r.json()["categoria"] == "PHISHING"
    # el clasificador de incidentes es independiente: sigue SIN_MODELO
    assert c.get("/v1/estado").json()["clasificador"]["motivo"] == "SIN_MODELO"


@pytest.mark.parametrize("kw,motivo", [({"correo_modo": "multiclase"}, "SIN_MODELO"), ({"correo_modo": "otro"}, "MODO_CORREO_INVALIDO"),
                                       ({"correo_modo": "multiclase", "modelo_correo_multiclase_dir": "no-existe"}, "MODELO_INVALIDO")])
def test_modo_sin_modelo_modo_invalido_o_artefacto_malo_responde_503_sin_tumbar_el_servicio(kw, motivo):
    c = _cliente(**kw)
    r = c.post("/v1/clasificar-correo", json=CUERPO)
    assert r.status_code == 503 and r.json() == {"codigo": "MODELO_NO_DISPONIBLE", "motivo": motivo}
    assert c.get("/v1/estado").status_code == 200


def test_rollback_a_la_cascada_es_el_modo_por_defecto_y_no_carga_el_multiclase(tmp_path, monkeypatch):
    monkeypatch.delenv("INCIDESEC_IA_CORREO_MODO", raising=False)
    monkeypatch.setenv("INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR", str(_modelo(tmp_path)))  # presente pero sin modo multiclase: se ignora
    e = _cliente().get("/v1/estado").json()["clasificador_correo"]
    assert e["modo"] == "cascada" and e["disponible"] is False and e["motivo"] == "SIN_MODELO"  # sin los tres artefactos de la cascada: 503, igual que antes
    monkeypatch.setenv("INCIDESEC_IA_CORREO_MODO", "multiclase")
    assert _cliente().get("/v1/estado").json()["clasificador_correo"]["modo"] == "multiclase"
    json.dumps(e)


def test_modo_sombra_agrega_el_resultado_del_segundo_modelo_sin_cambiar_el_principal(tmp_path):
    sin = _cliente(correo_modo="multiclase", modelo_correo_multiclase_dir=str(_modelo(tmp_path, "p", umbral=0.0)))
    con = _cliente(correo_modo="multiclase", modelo_correo_multiclase_dir=str(_modelo(tmp_path, "p", umbral=0.0)), modelo_correo_sombra_dir=str(_modelo(tmp_path, "s", umbral=1e9)))
    a, b = sin.post("/v1/clasificar-correo", json=CUERPO).json(), con.post("/v1/clasificar-correo", json=CUERPO).json()
    assert "sombra" not in a
    assert {k: v for k, v in b.items() if k != "sombra"} == a  # la decision del principal no cambia
    s = b["sombra"]
    assert s["abstencion"] is True and s["categoria"] is None and s["version"] == "propio-prueba-multiclase-1" and s["latencia_ms"] >= 0
    assert con.get("/v1/estado").json()["clasificador_correo"]["sombra"]["disponible"] is True
    assert sin.get("/v1/estado").json()["clasificador_correo"]["sombra"] == {"disponible": False, "motivo": "SIN_MODELO"}


def test_sombra_invalida_se_apaga_sin_tumbar_el_principal(tmp_path):
    c = _cliente(correo_modo="multiclase", modelo_correo_multiclase_dir=str(_modelo(tmp_path, umbral=0.0)), modelo_correo_sombra_dir="no-existe")
    assert c.get("/v1/estado").json()["clasificador_correo"]["sombra"]["motivo"] == "MODELO_INVALIDO"
    r = c.post("/v1/clasificar-correo", json=CUERPO)
    assert r.status_code == 200 and "sombra" not in r.json()
