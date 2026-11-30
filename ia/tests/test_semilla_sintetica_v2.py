"""Semilla sintetica v2: determinista, marcada como SINTETICO, ambos idiomas y las tres clases, sin enlaces reales."""
import importlib.util
from pathlib import Path

ruta = Path(__file__).resolve().parents[1] / "datos" / "propio" / "generar_semilla_sintetica_v2.py"
spec = importlib.util.spec_from_file_location("semilla_v2", ruta)
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)


def test_determinista_marcada_y_completa():
    a, b = mod.generar(), mod.generar()
    assert a == b and len(a) == 410
    assert {f["tipo_ejemplo"] for f in a} == {"SINTETICO"} and all("SINTETICO_V2_NO_REAL" in f["procedencia"] for f in a)
    assert {(f["etiqueta"], "idioma=es" in f["procedencia"]) for f in a} == {(c, i) for c in ("LEGITIMO", "SPAM", "PHISHING") for i in (True, False)}
    assert len({f["texto"] for f in a}) == len(a) and len({f["id_ejemplo"] for f in a}) == len(a)
    assert all("http" not in f["texto"] or ".invalid" in f["texto"] for f in a)  # ningun enlace real
