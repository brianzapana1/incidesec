"""Pruebas de LOGICA del piloto VCDB y del acuerdo entre evaluadores. Datos inventados en linea, no son VCDB real
ni evaluacion cientifica."""
import json

import pytest

from incidesec_ia.acuerdo import comparar, kappa_cohen
from incidesec_ia.vcdb_piloto import construir, es_ingles, evaluar_registro, particionar

LARGO = "The company said that an employee was affected by a breach of the system and that it has notified the people. " * 3


def reg(i, summary=LARGO, **kw):
    return {"incident_id": i, "summary": summary, "action": {"Hacking": {}}, "victim": {"victim_id": f"Org{i}"}, **kw}


def test_kappa_valores_conocidos():
    assert kappa_cohen(["A", "B"], ["A", "B"]) == 1.0
    assert kappa_cohen(["A", "A", "B", "B"], ["A", "B", "A", "B"]) == 0.0
    assert kappa_cohen(["A", "A"], ["A", "A"]) is None  # indefinido
    k = kappa_cohen(["A", "A", "A", "B", "B"], ["A", "A", "B", "B", "B"])
    assert abs(k - (0.8 - 0.48) / (1 - 0.48)) < 1e-9


def test_comparar_desacuerdos_y_validaciones():
    f = [{"id": "1", "evaluador": "u", "etiqueta": "PHISHING"}, {"id": "1", "evaluador": "v", "etiqueta": "MALWARE"},
         {"id": "2", "evaluador": "u", "etiqueta": "MALWARE"}, {"id": "2", "evaluador": "v", "etiqueta": "MALWARE"},
         {"id": "3", "evaluador": "u", "etiqueta": "MALWARE"}]
    r = comparar(f)
    assert r["n_comunes"] == 2 and r["desacuerdos"] == [("1", "PHISHING", "MALWARE")] and r["solo_uno"] == ["3"]
    with pytest.raises(ValueError):
        comparar(f + [{"id": "9", "evaluador": "w", "etiqueta": "MALWARE"}])


def test_filtros_de_inclusion():
    assert evaluar_registro(reg("1")) is None
    assert evaluar_registro(reg("1", "corto")) == "longitud_fuera_de_rango"
    assert evaluar_registro(reg("1", LARGO + " Contact a.b@example.org")) == "pii_evidente"
    assert evaluar_registro(reg("1", LARGO + " said Dr. Smith")) == "pii_evidente"
    assert evaluar_registro(reg("1", plus={"analyst_notes": "Encoded by AI"})) == "codificado_por_ia"
    assert not es_ingles("El incidente afecto a la organizacion y los datos fueron expuestos en la red. " * 4)


def test_construir_reproducible_y_sin_etiquetas(tmp_path):
    val = tmp_path / "repo" / "data" / "json" / "validated"
    val.mkdir(parents=True)
    for i in range(12):
        (val / f"id{i}.json").write_text(json.dumps(reg(f"id{i}", LARGO + f" case {i} " + "x" * i * 7)), encoding="utf-8")
    (val / "dup.json").write_text(json.dumps(reg("dup", (LARGO + " case 3 " + "x" * 21).upper())), encoding="utf-8")
    ob = tmp_path / "ob.json"
    ob.write_text(json.dumps({"url": "u", "commit": "c" * 40, "fecha_commit": "f", "fecha_obtencion_utc": "t",
                              "metodo": "m", "licencia": "CC BY-SA 4.0", "sha256_LICENSE_txt": "0"}), encoding="utf-8")
    m1 = construir(tmp_path / "repo", ob, tmp_path / "s1", n=8)
    m2 = construir(tmp_path / "repo", ob, tmp_path / "s2", n=8)
    assert m1["n_piloto"] == 8 and m1["sha256_vcdb_piloto_jsonl"] == m2["sha256_vcdb_piloto_jsonl"]
    assert m1["exclusiones"].get("duplicado_exacto") == 1
    filas = [json.loads(l) for l in (tmp_path / "s1" / "vcdb_piloto.jsonl").read_text(encoding="utf-8").splitlines()]
    assert all(f["etiqueta"] == "" and f["tipo_ejemplo"] == "PUBLICO" and f["texto_traducido"] == "NO" for f in filas)
    assert particionar(tmp_path / "s1")["fuga_detectada"] is False


def test_acuerdo_v2_acepta_etiquetas_de_revision_wazuh(tmp_path):
    from incidesec_ia.acuerdo import ETIQUETAS_V2_REVISION, comparar
    filas = [{"id": i, "evaluador": ev, "etiqueta": et, "confianza": "ALTA", "comentario": "", "fecha": "2026-12-04"}
             for i, a, b in (("WZ-1", "EVENTO_BENIGNO", "EVENTO_BENIGNO"), ("WZ-2", "EVIDENCIA_INSUFICIENTE", "VULNERABILIDAD_CONFIGURACION"))
             for ev, et in (("R01", a), ("R02", b))]
    r = comparar(filas, etiquetas=ETIQUETAS_V2_REVISION)
    assert r["n_comunes"] == 2 and not r["etiquetas_invalidas"] and r["acuerdo_observado"] == 0.5
    assert comparar(filas)["etiquetas_invalidas"]  # con la taxonomia v1 esas etiquetas no valen
