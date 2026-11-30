"""Arranque cloud del servicio de IA: descarga fijada por SHA-256, extraccion segura, token minimo, sonda /salud. Sin red (el descargador se inyecta)."""
import hashlib
import io
import zipfile

import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")
from fastapi.testclient import TestClient  # noqa: E402

from servicio.app import create_app  # noqa: E402
from servicio.arranque_cloud import extraer, preparar  # noqa: E402

TOKEN = "t" * 40


def _zip(entradas: dict[str, bytes]) -> bytes:
    b = io.BytesIO()
    with zipfile.ZipFile(b, "w") as z:
        for n, d in entradas.items():
            z.writestr(n, d)
    return b.getvalue()


def _env(**kw):
    return {"INCIDESEC_IA_TOKEN": TOKEN, **kw}


def test_extrae_con_hash_correcto(tmp_path):
    p = _zip({"correo/manifiesto_modelo.json": b"{}", "correo/modelo.joblib": b"x"})
    env = _env(INCIDESEC_IA_ARTEFACTO_URL="https://ejemplo.invalid/a.zip", INCIDESEC_IA_ARTEFACTO_SHA256=hashlib.sha256(p).hexdigest())
    assert preparar(env, tmp_path, lambda u, t: p) == ["correo"]
    assert env["INCIDESEC_IA_CORREO_MODO"] == "multiclase" and env["INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR"].endswith("correo")
    assert (tmp_path / "correo" / "modelo.joblib").read_bytes() == b"x"


def test_hash_distinto_no_extrae_nada(tmp_path):
    p = _zip({"correo/modelo.joblib": b"x"})
    with pytest.raises(ValueError, match="SHA-256"):
        extraer(p, "0" * 64, tmp_path)
    assert not any(tmp_path.iterdir())


@pytest.mark.parametrize("nombre", ["../x.joblib", "/abs/modelo.joblib", "correo/sub/modelo.joblib", "otro/modelo.joblib", "correo/evil.py"])
def test_entradas_no_permitidas(tmp_path, nombre):
    p = _zip({nombre: b"x"})
    with pytest.raises(ValueError, match="no permitida"):
        extraer(p, hashlib.sha256(p).hexdigest(), tmp_path)


def test_exige_https_hash_y_token_largo(tmp_path):
    with pytest.raises(ValueError, match="32"):
        preparar({"INCIDESEC_IA_TOKEN": "corto"}, tmp_path)
    with pytest.raises(ValueError, match="SHA256"):
        preparar(_env(INCIDESEC_IA_ARTEFACTO_URL="https://ejemplo.invalid/a.zip"), tmp_path)
    from servicio.arranque_cloud import descargar
    with pytest.raises(ValueError, match="https"):
        descargar("http://ejemplo.invalid/a.zip")
    assert preparar(_env(), tmp_path) == []  # sin URL: arranca sin modelos (SIN_MODELO)


def test_salud_sin_token_y_resto_protegido():
    c = TestClient(create_app(token=TOKEN))
    assert c.get("/salud").json() == {"estado": "UP"}
    r = c.get("/v1/estado")
    assert r.status_code == 401 and r.json()["codigo"] == "TOKEN_INVALIDO"
    assert c.post("/salud").status_code == 401 and c.get("/openapi.json").status_code == 401
    assert c.get("/v1/estado", headers={"X-Incidesec-Ia-Token": TOKEN}).status_code == 200


def test_redireccion_no_reenvia_token_a_otro_host_ni_acepta_http():
    import urllib.request
    from servicio.arranque_cloud import _RedireccionSegura
    h = _RedireccionSegura()
    req = urllib.request.Request("https://api.ejemplo.test/a", headers={"Authorization": "Bearer s"})
    otro = h.redirect_request(req, None, 302, "Found", {}, "https://almacen.ejemplo.test/firmado?x=1")
    assert otro.get_header("Authorization") is None
    mismo = h.redirect_request(req, None, 302, "Found", {}, "https://api.ejemplo.test/b")
    assert mismo.get_header("Authorization") == "Bearer s"
    with pytest.raises(ValueError, match="no https"):
        h.redirect_request(req, None, 302, "Found", {}, "http://almacen.ejemplo.test/x")
