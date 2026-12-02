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


def test_titulo_firma_y_direccion():
    assert sanear_texto("Gracias\nDr. Edmundo A. Gutiérrez D.\nDirector") == "Gracias\nDr. [NOMBRE]\nDirector"
    assert sanear_texto("Saludos,\nJosé Ponce Cárdenas\nCompras") == "Saludos,\n[NOMBRE]\nCompras"
    assert sanear_texto("Saludos,\nEl equipo de Facebook").startswith("Saludos,\n")
    assert "[DIRECCION]" in sanear_texto("Av. Ceylán 468, Industrial Vallejo")
    assert "880" not in sanear_texto("Reforma número 880, Lomas")


def test_celda_no_puede_ser_formula():
    for ini in ("=1+1", "+cmd", "-Acción requerida", "@SUM(A1)"):
        assert sanear_texto(ini).startswith("'")
    assert sanear_texto("Hola mundo") == "Hola mundo"
