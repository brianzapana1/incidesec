"""Normalizacion opcional del texto en la inferencia del multiclase (D-IA-COR-05). Modelos SINTETICOS: verifican contrato y equivalencia con la preparacion
del corpus, NO la calidad de ningun modelo."""
import importlib.util
import sys
from pathlib import Path

import pytest

from incidesec_ia import correo
from incidesec_ia.entrenar import cargar_modelo
from incidesec_ia.preprocesado import VERSION_AMPLIADO_V3, limpiar_ampliado, sha256_preprocesado

from test_correo_multiclase import _modelo

RAIZ = Path(__file__).resolve().parents[1]


def _script_preparacion():
    ruta = RAIZ / "datos" / "propio" / "preparar_corpus_ampliado.py"
    spec = importlib.util.spec_from_file_location("preparar_corpus_ampliado_t", ruta)
    m = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = m
    spec.loader.exec_module(m)
    return m


MUESTRAS = [
    "Verifique su cuenta en https://banco-falso.example.invalid/login?x=1&y=2 hoy mismo",
    "Visit www.ejemplo.invalid/oferta now or hxxps://evil[.]example/a",
    "Contacte a soporte@empresa.example, tel <TELEFONO> y <RFC>",
    "Texto sin enlaces ni correos.\n\n\n\nFin   con  espacios",
    "",
]


@pytest.mark.parametrize("texto", MUESTRAS)
def test_la_inferencia_usa_la_misma_funcion_que_la_preparacion_del_corpus(texto):
    assert _script_preparacion().limpiar(texto) == limpiar_ampliado(texto)


def test_una_url_cruda_queda_como_el_marcador_del_entrenamiento():
    crudo = limpiar_ampliado("Haga clic aqui: https://seguro.example.invalid/verificar?id=7 gracias")
    assert crudo == "Haga clic aqui: [URL] gracias"
    assert limpiar_ampliado("Haga clic aqui: [URL] gracias") == crudo  # forma ya normalizada del corpus: idempotente


def test_sin_el_campo_del_manifiesto_el_texto_no_se_toca(tmp_path):
    pipe, man = cargar_modelo(_modelo(tmp_path))
    m = correo.Multiclase(pipe, man)
    assert m.preprocesado is None


def test_con_el_campo_se_normaliza_antes_de_clasificar(tmp_path):
    pipe, man = cargar_modelo(_modelo(tmp_path, preprocesado=VERSION_AMPLIADO_V3, preprocesado_sha256=sha256_preprocesado(VERSION_AMPLIADO_V3)))
    m = correo.Multiclase(pipe, man)
    vistos = []
    original = m.pipe.decision_function
    m.pipe.decision_function = lambda textos: (vistos.extend(textos), original(textos))[1]
    m.clasificar("Aviso", "entre en https://x.example.invalid/a ahora")
    assert vistos == ["Aviso\n\nentre en [URL] ahora"]


def test_un_preprocesado_desconocido_se_rechaza(tmp_path):
    pipe, man = cargar_modelo(_modelo(tmp_path, preprocesado="inventado"))
    with pytest.raises(ValueError):
        correo.Multiclase(pipe, man)


@pytest.mark.parametrize("huella", [None, "0" * 64])
def test_sin_huella_o_con_huella_distinta_el_modelo_se_rechaza(tmp_path, huella):
    extra = {"preprocesado": VERSION_AMPLIADO_V3}
    if huella:
        extra["preprocesado_sha256"] = huella
    pipe, man = cargar_modelo(_modelo(tmp_path, **extra))
    with pytest.raises(ValueError):
        correo.Multiclase(pipe, man)
