"""Pruebas de LOGICA (no evaluacion cientifica). Ver aviso en conftest.py."""
import pytest

from incidesec_ia.recuperar import Recuperador, evaluar_recuperacion
from incidesec_ia.resumir import cobertura_campos, resumir, verificar_trazabilidad

CORPUS = {
    "I1": "troyano detectado por defender en ejecutable",
    "I2": "fuerza bruta contra escritorio remoto",
    "I3": "correo falso pide credenciales bancarias",
}


def test_recupera_solo_dentro_del_corpus_pasado():
    rec = Recuperador(CORPUS)
    res = rec.consultar("troyano en ejecutable", k=5)
    assert res[0][0] == "I1"
    assert {i for i, _ in res} <= set(CORPUS)  # aislamiento: nada fuera del corpus del llamador


def test_excluye_la_propia_consulta_y_es_determinista():
    rec = Recuperador(CORPUS)
    assert "I1" not in [i for i, _ in rec.consultar(CORPUS["I1"], excluir_id="I1")]
    assert rec.consultar("fuerza bruta", 3) == Recuperador(CORPUS).consultar("fuerza bruta", 3)


def test_corpus_vacio_falla():
    with pytest.raises(ValueError):
        Recuperador({})


def test_mrr_y_precision_valores_manuales():
    rec = Recuperador(CORPUS)
    consultas = {"Q1": "troyano ejecutable defender", "Q2": "fuerza bruta escritorio"}
    juicios = {"Q1": {"I1"}, "Q2": {"I2"}, "Q3": set()}
    r = evaluar_recuperacion(rec, consultas, juicios, k=1)
    assert r["mrr"] == 1.0 and r["precision_at_k"] == 1.0 and r["consultas_evaluadas"] == 2
    r2 = evaluar_recuperacion(rec, {"Q1": "troyano ejecutable"}, {"Q1": {"I3"}}, k=3)
    assert r2["mrr"] in (0.0, 0.5, 1 / 3) and r2["recall_at_k"] in (0.0, 1.0)


DATOS = {"titulo": "Correo sospechoso", "descripcion": "El usuario recibio un enlace extrano. Hizo clic. Nada mas.",
         "fuente_tipo": "CORREO", "estado": "ABIERTO", "campo_no_permitido": "no debe aparecer"}


def test_resumen_trazable_y_fiel():
    r = resumir(DATOS)
    assert verificar_trazabilidad(r, DATOS) == []
    assert all(f["campo"] in DATOS for f in r["frases"])
    assert "campo_no_permitido" not in r["campos_usados"]
    assert cobertura_campos(r, DATOS) == 1.0


def test_resumen_no_inventa_campos_ausentes():
    r = resumir({"titulo": "Solo titulo"})
    assert r["campos_usados"] == ["titulo"]


def test_trazabilidad_detecta_texto_inventado():
    r = resumir(DATOS)
    r["frases"].append({"texto": "texto inventado", "campo": "titulo", "etiqueta": "Titulo"})
    assert verificar_trazabilidad(r, DATOS) == ["titulo"]
