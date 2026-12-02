"""Pruebas de LOGICA del experimento completo con el dataset SINTETICO DE ENSAYO (no evaluacion cientifica)."""
import csv
import json

import pytest

from incidesec_ia.ensayo_sintetico import PLANTILLAS, escribir, generar
from incidesec_ia.esquema import validar_filas_v2
from incidesec_ia.experimento import Abortado, abrir_test, ejecutar


@pytest.fixture
def ensayo(tmp_path):
    r = escribir(tmp_path / "datos", variantes=3)
    cfg = json.loads((tmp_path / "datos" / "config_ensayo.json").read_text(encoding="utf-8"))
    cfg.update({"semillas": [42], "bootstrap": 50, "rejilla": {"C": [0.1, 1.0], "ngram_range": [[1, 2]], "min_df": [1], "class_weight": [None]}})
    (tmp_path / "datos" / "config_ensayo.json").write_text(json.dumps(cfg), encoding="utf-8")
    return tmp_path, r


def test_dataset_de_ensayo_valido_y_marcado():
    filas = generar(variantes=2)
    assert validar_filas_v2(filas, permitir_prueba=True) == []
    assert validar_filas_v2(filas) and all(f["tipo_ejemplo"] == "SINTETICO_PRUEBA" and f["corpus"] == "ENSAYO" for f in filas)
    assert filas == generar(variantes=2)  # determinista


def test_v2_rechaza_etiqueta_con_estado_no_conocido_y_categoria_invalida():
    f = generar(variantes=1)[0]
    assert validar_filas_v2([{**f, "estado": "EVIDENCIA_INSUFICIENTE"}], permitir_prueba=True)
    assert validar_filas_v2([{**f, "etiqueta": "DESCONOCIDA"}], permitir_prueba=True)
    assert validar_filas_v2([{**f, "corpus": "A"}], permitir_prueba=True)  # SINTETICO_PRUEBA solo con corpus ENSAYO


def test_ejecutar_sin_fuga_umbral_en_validacion_y_sin_textos(ensayo):
    d, _ = ensayo
    inf = ejecutar(d / "datos" / "config_ensayo.json", d / "corrida", permitir_prueba=True, sellos=d / "sellos")
    assert inf["datos_ensayo"] is True and inf["fuga"]["grupos_en_varias_particiones"] == []
    assert inf["seleccion_hiperparametros"]["posible"] and inf["particion"] == "val"
    man = json.loads((d / "corrida" / "modelo" / "manifiesto_modelo.json").read_text(encoding="utf-8"))
    assert man["estado"] == "BORRADOR" and man["umbral_abstencion"] == inf["umbral_abstencion"] and man["version_taxonomia"].startswith("v2")
    assert "abstencion_en_EVIDENCIA_INSUFICIENTE" in inf and set(inf["baselines"]) >= {"mayoritario", "estratificado_azar", "tfidf_complement_nb"}
    md = (d / "corrida" / "informe_validacion.md").read_text(encoding="utf-8")
    assert "DATOS SINTETICOS DE ENSAYO" in md
    informes = md + (d / "corrida" / "informe_validacion.json").read_text(encoding="utf-8")
    with open(d / "datos" / "dataset_ensayo_v2.csv", encoding="utf-8") as f:
        assert not any(r["texto"] in informes for r in csv.DictReader(f))  # nunca textos de casos
    assert (d / "corrida" / "val_matriz_normalizada.svg").read_text(encoding="utf-8").startswith("<svg")


def test_test_se_abre_una_sola_vez_y_bloquea_nuevos_disenos(ensayo):
    d, _ = ensayo
    ejecutar(d / "datos" / "config_ensayo.json", d / "corrida", permitir_prueba=True, sellos=d / "sellos")
    t = abrir_test(d / "corrida", sellos=d / "sellos")
    assert t["particion"] == "test" and len(list((d / "sellos").iterdir())) == 1
    with pytest.raises(Abortado):
        abrir_test(d / "corrida", sellos=d / "sellos")
    with pytest.raises(Abortado):
        ejecutar(d / "datos" / "config_ensayo.json", d / "otra", permitir_prueba=True, sellos=d / "sellos")


def test_detecta_config_alterada_y_dataset_cambiado(ensayo):
    d, r = ensayo
    ejecutar(d / "datos" / "config_ensayo.json", d / "corrida", permitir_prueba=True, sellos=d / "sellos")
    cfg = d / "corrida" / "config_congelada.json"
    original = cfg.read_text(encoding="utf-8")
    cfg.write_text(original.replace('"bootstrap": 50', '"bootstrap": 51'), encoding="utf-8")
    with pytest.raises(Abortado):
        abrir_test(d / "corrida", sellos=d / "sellos")
    cfg.write_text(original, encoding="utf-8")
    with open(r["dataset"], "a", encoding="utf-8") as f:
        f.write("\n")
    with pytest.raises(Abortado):
        abrir_test(d / "corrida", sellos=d / "sellos")


def test_aborta_sin_permiso_de_prueba_hash_distinto_y_conflictos(ensayo):
    d, r = ensayo
    with pytest.raises(ValueError):
        ejecutar(d / "datos" / "config_ensayo.json", d / "c1", sellos=d / "sellos")  # SINTETICO_PRUEBA no permitido
    cfg = json.loads((d / "datos" / "config_ensayo.json").read_text(encoding="utf-8"))
    (d / "datos" / "mal.json").write_text(json.dumps({**cfg, "sha256_dataset": "0" * 64}), encoding="utf-8")
    with pytest.raises(Abortado):
        ejecutar(d / "datos" / "mal.json", d / "c2", permitir_prueba=True, sellos=d / "sellos")
    filas = generar(variantes=3)
    filas.append({**filas[0], "id_ejemplo": "ENS-9999", "etiqueta": "MALWARE"})  # mismo texto, otra etiqueta
    ruta = d / "datos" / "conflicto.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(filas[0]))
        w.writeheader()
        w.writerows(filas)
    (d / "datos" / "conf.json").write_text(json.dumps({**cfg, "dataset": "conflicto.csv", "sha256_dataset": None}), encoding="utf-8")
    with pytest.raises(Abortado, match="etiquetas distintas"):
        ejecutar(d / "datos" / "conf.json", d / "c3", permitir_prueba=True, sellos=d / "sellos")


def test_particion_fija_se_respeta(ensayo):
    d, _ = ensayo
    filas = generar(variantes=3)
    grupos = sorted({f["grupo_escenario"] for f in filas})
    test_g = set(grupos[::5])
    val_g = set(grupos[1::5])
    ids = {"train": [], "val": [], "test": []}
    for f in filas:
        p = "test" if f["grupo_escenario"] in test_g else "val" if f["grupo_escenario"] in val_g else "train"
        ids[p].append(f["id_ejemplo"])
    (d / "datos" / "part.json").write_text(json.dumps({"ids": ids}), encoding="utf-8")
    cfg = json.loads((d / "datos" / "config_ensayo.json").read_text(encoding="utf-8"))
    (d / "datos" / "fija.json").write_text(json.dumps({**cfg, "particiones": "part.json"}), encoding="utf-8")
    ejecutar(d / "datos" / "fija.json", d / "corrida", permitir_prueba=True, sellos=d / "sellos")
    guardadas = json.loads((d / "corrida" / "modelo" / "particiones.json").read_text(encoding="utf-8"))
    assert set(guardadas["test"]) <= set(ids["test"])  # los duplicados quitados pueden faltar, nunca se mueven


def test_plantillas_cubren_las_seis_categorias_y_los_dos_estados_humanos():
    assert {c for e, c, _, _ in PLANTILLAS if c} == {"PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS",
                                                      "VULNERABILIDAD_CONFIGURACION", "EVENTO_BENIGNO"}
    assert {e for e, _, _, _ in PLANTILLAS} == {"CATEGORIA_CONOCIDA", "EVIDENCIA_INSUFICIENTE", "FUERA_DE_ALCANCE"}


def test_preprocesado_en_la_configuracion_se_declara_en_el_manifiesto_y_desconocido_aborta(ensayo):
    d, _ = ensayo
    ruta = d / "datos" / "config_ensayo.json"
    cfg = json.loads(ruta.read_text(encoding="utf-8"))
    ruta.write_text(json.dumps({**cfg, "preprocesado": "no-existe"}), encoding="utf-8")
    with pytest.raises(Abortado):
        ejecutar(ruta, d / "mala", permitir_prueba=True, sellos=d / "sellos")
    ruta.write_text(json.dumps({**cfg, "preprocesado": "ampliado-v3-limpiar"}), encoding="utf-8")
    ejecutar(ruta, d / "con_prep", permitir_prueba=True, sellos=d / "sellos")
    man = json.loads((d / "con_prep" / "modelo" / "manifiesto_modelo.json").read_text(encoding="utf-8"))
    assert man["preprocesado"] == "ampliado-v3-limpiar" and len(man["preprocesado_sha256"]) == 64
