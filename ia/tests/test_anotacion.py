"""Pruebas de LOGICA de las fichas de anotacion con datos SINTETICOS inventados en linea (no son datos de VCDB ni una evaluacion)."""
import csv
import json

import pytest

from incidesec_ia import anotacion as an


@pytest.fixture
def piloto(tmp_path):
    ids = [f"SINT-{i:03d}" for i in range(40)]
    with open(tmp_path / "vcdb_piloto.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["id_ejemplo", "texto"])
        w.writeheader()
        w.writerows({"id_ejemplo": i, "texto": f"texto sintetico {i}"} for i in ids)
    part = {"semilla": 42, "provisional": True, "tamanos": {"train": 28, "val": 6, "test": 6}, "fuga_detectada": False,
            "ids": {"train": ids[:28], "val": ids[28:34], "test": ids[34:]}}
    (tmp_path / "particiones_provisionales.json").write_text(json.dumps(part), encoding="utf-8")
    return tmp_path, part


def leer(ruta):
    with open(ruta, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def test_calibracion_solo_sale_de_train_y_test_queda_sellado(piloto, tmp_path_factory):
    d, part = piloto
    salida = tmp_path_factory.mktemp("salida")
    m = an.preparar(d, salida, n_calibracion=5)
    assert m["casos_por_fase"] == {"CALIBRACION": 5, "PRINCIPAL": 29, "SELLADO_TEST": 6}
    a = leer(salida / "ficha_A.csv")
    cal = {f["id"] for f in a if f["fase"] == "CALIBRACION"}
    assert cal <= set(part["ids"]["train"])
    assert {f["id"] for f in a if f["fase"] == "SELLADO_TEST"} == set(part["ids"]["test"])
    assert not cal & set(part["ids"]["test"]) and not cal & set(part["ids"]["val"])


def test_fichas_independientes_vacias_y_sin_referencia(piloto, tmp_path_factory):
    d, _ = piloto
    salida = tmp_path_factory.mktemp("salida")
    an.preparar(d, salida, n_calibracion=5)
    a, b = leer(salida / "ficha_A.csv"), leer(salida / "ficha_B.csv")
    assert {f["id"] for f in a} == {f["id"] for f in b} and len(a) == 40
    assert [f["id"] for f in a] != [f["id"] for f in b], "cada evaluador recibe su propio orden"
    for f in a + b:
        assert f["etiqueta"] == f["estado"] == f["confianza"] == f["comentario"] == f["fecha"] == ""
    assert not any("veris" in c.lower() or "estrato" in c.lower() for c in a[0])
    assert {f["evaluador"] for f in a} == {"A"} and {f["evaluador"] for f in b} == {"B"}
    fases = [f["fase"] for f in a]
    assert fases == sorted(fases, key=an.FASES.index), "las fases van en orden fijo (calibracion, principal, sellado)"


def test_es_reproducible_y_el_manifiesto_no_lleva_textos(piloto, tmp_path_factory):
    d, _ = piloto
    s1, s2 = tmp_path_factory.mktemp("s1"), tmp_path_factory.mktemp("s2")
    m1, m2 = an.preparar(d, s1, 5), an.preparar(d, s2, 5)
    assert m1["sha256_archivos"] == m2["sha256_archivos"]
    assert "texto sintetico" not in json.dumps(m1)


def test_rechaza_particion_con_fuga_o_ids_distintos(piloto, tmp_path_factory):
    d, part = piloto
    part["fuga_detectada"] = True
    (d / "particiones_provisionales.json").write_text(json.dumps(part), encoding="utf-8")
    with pytest.raises(ValueError):
        an.preparar(d, tmp_path_factory.mktemp("x"), 5)


def fila(i, et="", es="", co="", com="", ev="A", fase="PRINCIPAL"):
    return {"orden": "1", "fase": fase, "id": i, "texto": "", "evaluador": ev, "etiqueta": et, "estado": es, "confianza": co, "comentario": com, "fecha": ""}


def test_validacion_de_coherencia_entre_ejes():
    ok = [fila("1", "PHISHING", "CATEGORIA_CONOCIDA", "ALTA"), fila("2", "", "EVIDENCIA_INSUFICIENTE", "BAJA", "TEXTO_INSUFICIENTE")]
    assert an.validar_ficha(ok, "A") == []
    assert an.validar_ficha([fila("1", "", "CATEGORIA_CONOCIDA", "ALTA")])  # categoria vacia con CATEGORIA_CONOCIDA
    assert an.validar_ficha([fila("1", "PHISHING", "FUERA_DE_ALCANCE", "ALTA", "x")])  # etiqueta con estado distinto
    assert an.validar_ficha([fila("1", "INVENTADA", "CATEGORIA_CONOCIDA", "ALTA")])
    assert an.validar_ficha([fila("1", "", "ABSTENCION", "ALTA", "x")])  # la abstencion no se anota a mano
    assert an.validar_ficha([fila("1", "MALWARE", "CATEGORIA_CONOCIDA", "BAJA")])  # BAJA exige comentario
    assert an.validar_ficha([fila("1", "MALWARE", "CATEGORIA_CONOCIDA", "ALTA"), fila("1", "MALWARE", "CATEGORIA_CONOCIDA", "ALTA")])  # repetido
    assert an.validar_ficha([fila("1")]) and an.validar_ficha([fila("1")], permitir_vacias=True) == []


def test_acuerdo_con_dos_ejes_y_por_fase():
    a = [fila(str(i), et, es, "ALTA", "c" if es != "CATEGORIA_CONOCIDA" else "", "A", fase) for i, (et, es, fase) in enumerate([
        ("PHISHING", "CATEGORIA_CONOCIDA", "CALIBRACION"), ("MALWARE", "CATEGORIA_CONOCIDA", "PRINCIPAL"),
        ("", "EVIDENCIA_INSUFICIENTE", "PRINCIPAL"), ("PHISHING", "CATEGORIA_CONOCIDA", "SELLADO_TEST")])]
    b = [fila(str(i), et, es, "ALTA", "c" if es != "CATEGORIA_CONOCIDA" else "", "B", fase) for i, (et, es, fase) in enumerate([
        ("PHISHING", "CATEGORIA_CONOCIDA", "CALIBRACION"), ("MALWARE", "CATEGORIA_CONOCIDA", "PRINCIPAL"),
        ("", "FUERA_DE_ALCANCE", "PRINCIPAL"), ("MALWARE", "CATEGORIA_CONOCIDA", "SELLADO_TEST")])]
    r = an.acuerdo(a, b)
    assert r["n"] == 4 and r["desacuerdos"] == ["2", "3"] and r["acuerdo_observado"] == 0.5
    assert r["por_fase"]["CALIBRACION"]["acuerdo_observado"] == 1.0 and r["por_fase"]["SELLADO_TEST"]["acuerdo_observado"] == 0.0
    assert r["uso_evidencia_insuficiente"] == {"A": 1, "B": 0}
    assert r["kappa"] is not None
    assert an.etiqueta_combinada(fila("1", "", "FUERA_DE_ALCANCE", "ALTA", "x")) == "FUERA_DE_ALCANCE"
