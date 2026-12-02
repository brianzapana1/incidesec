import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "datos" / "propio"))
from hojas_revisores import sanear_texto  # noqa: E402


def test_nombre_tras_saludo():
    assert sanear_texto("Hola Martha Orozco De la Cruz,\nx") == "Hola [NOMBRE],\nx"
    assert sanear_texto("Hola José Ángel Encinas Macías,\nTexto") == "Hola [NOMBRE],\nTexto"
    assert sanear_texto("Estimado cliente, su cuenta") == "Estimado cliente, su cuenta"


def test_numeros_largos_si_fechas_no():
    assert "[NUMERO]" in sanear_texto("T: (+34) 915 674 494 (Ext. 2960)")
    assert "[NUMERO]" in sanear_texto("REPORTE: 04232090876")
    assert sanear_texto("El 2025.07.29 y 01-25-2024") == "El 2025.07.29 y 01-25-2024"


def test_dominio_desactivado_y_correo_marcado_intacto():
    assert sanear_texto("enlace: //cineplanet.net/restablecer") == "enlace: //cineplanet[.]net/restablecer"
    assert sanear_texto("ver posgrados.ibero.mx hoy") == "ver posgrados[.]ibero[.]mx hoy"
    assert sanear_texto("[EMAIL] y [URL]") == "[EMAIL] y [URL]"
