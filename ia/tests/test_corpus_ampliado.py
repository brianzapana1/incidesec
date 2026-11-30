"""preparar_corpus_ampliado.limpiar: los artefactos de cada fuente (URL desactivadas, marcadores de anonimizacion) no deben delatar la clase. Texto inventado."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "datos" / "propio"))
from preparar_corpus_ampliado import asunto_mime, limpiar  # noqa: E402


def test_url_desactivada_y_normal_quedan_igual():
    a = limpiar("Visite hxxp://sitio[.]ejemplo[.]invalid/ya ahora")
    b = limpiar("Visite http://sitio.ejemplo.invalid/ya ahora")
    assert a == b == "Visite [URL] ahora"


def test_marcadores_y_correos_se_unifican():
    t = limpiar("Escriba a <EMAIL> o a ana@ejemplo.invalid, tel <TELEFONO>3")
    assert "<" not in t and "@" not in t and t.count("[EMAIL]") == 2 and "[DATO]" in t


def test_asunto_mime_se_decodifica_y_el_roto_se_conserva():
    assert asunto_mime("=?UTF-8?B?SG9sYSBtdW5kbw==?=") == "Hola mundo"
    assert asunto_mime(None) == ""


def test_regla_nigerian_exige_pretexto_y_peticion_y_longitud():
    from preparar_corpus_ampliado import cumple_definicion_phishing as ok
    base = "Dear friend, I am the bank manager of a foreign partner. " + "x " * 80
    assert ok(base + "Please reply with your full name and account number.")
    assert not ok(base)  # pretexto sin peticion
    assert not ok("Please reply with your account number.")  # peticion sin pretexto y demasiado corto
