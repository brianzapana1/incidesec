"""AVISO: estas pruebas verifican la LOGICA (formato, no-fuga, determinismo, abstencion, aislamiento,
prompt injection como dato, inmutabilidad). NO son evaluacion cientifica ni se reportan metricas como
resultado del modelo. Los ejemplos son SINTETICO_PRUEBA y no representan incidentes reales."""
from pathlib import Path

import pytest

from incidesec_ia.importar import leer_filas

CSV = Path(__file__).resolve().parents[1] / "datos" / "ejemplo_sintetico_prueba.csv"


@pytest.fixture
def filas():
    return leer_filas(CSV)


def fila(i, texto, etiqueta="PHISHING", grupo=None, fuente="CORREO"):
    return {"id_ejemplo": i, "texto": texto, "etiqueta": etiqueta, "fuente": fuente,
            "tipo_ejemplo": "SINTETICO_PRUEBA", "procedencia": "inline-prueba", "grupo_escenario": grupo or i}
