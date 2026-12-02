"""Correspondencia CANDIDATA Error.Misconfiguration -> VULNERABILIDAD_CONFIGURACION: criterio estricto (accion unica Error y variedad unica Misconfiguration)."""
import importlib.util
from pathlib import Path

_ruta = Path(__file__).resolve().parents[1] / "datos" / "propio" / "preparar_tareas_incidentes.py"
_spec = importlib.util.spec_from_file_location("preparar_tareas_incidentes", _ruta)
_m = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_m)


def test_solo_error_con_variedad_unica_misconfiguration_cuenta():
    assert _m.solo_misconfiguracion({"action": {"Error": {"variety": ["Misconfiguration"]}}})
    assert _m.solo_misconfiguracion({"action": {"error": {"variety": ["Misconfiguration"]}, "Environmental": {}}})  # environmental no cuenta como accion
    assert not _m.solo_misconfiguracion({"action": {"Error": {"variety": ["Misconfiguration", "Loss"]}}})
    assert not _m.solo_misconfiguracion({"action": {"Error": {"variety": ["Misdelivery"]}}})
    assert not _m.solo_misconfiguracion({"action": {"Error": {"variety": ["Misconfiguration"]}, "Hacking": {"variety": ["Exploit vuln"]}}})
    assert not _m.solo_misconfiguracion({"action": {"Hacking": {"variety": ["Misconfiguration"]}}})
    assert not _m.solo_misconfiguracion({})
