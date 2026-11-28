"""Comparacion cascada frente a multiclase (comparar_cascada_multiclase.py). Modelos y datos SINTETICOS de vocabulario inventado: verifican la MECANICA
(misma particion, mismas metricas, abstencion como no entrega, bootstrap pareado, bloqueo del test), no la calidad de ningun modelo."""
import csv
import hashlib
import json
import random

import pytest

from incidesec_ia.comparar_cascada_multiclase import bootstrap_pareado, comparar, main, resumen
from incidesec_ia.entrenar import entrenar, guardar
from test_correo import COMUN, LEGIT_EN, LEGIT_ES, PHISH, SPAM, calibrado, exps  # noqa: F401  (fixtures de la cascada sintetica)

COLS = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]


def test_resumen_cuenta_abstencion_como_no_entrega_y_marca_errores_peligrosos():
    y = ["LEGITIMO", "LEGITIMO", "SPAM", "PHISHING", "PHISHING"]
    dec = ["LEGITIMO", None, "LEGITIMO", "PHISHING", None]
    r = resumen(y, dec)
    assert r["abstenciones"] == 2 and r["cobertura"] == pytest.approx(3 / 5)
    assert r["exactitud_forzada"] == pytest.approx(2 / 5) and r["exactitud_sobre_decididos"] == pytest.approx(2 / 3)
    assert r["errores_peligrosos"] == {"n": 1, "sobre_mensajes_de_riesgo": 3, "tasa": pytest.approx(1 / 3)}  # SPAM entregado como LEGITIMO
    assert r["legitimos_entregados"] == {"n": 1, "sobre_legitimos": 2}
    assert r["por_clase"]["PHISHING"]["abstenciones"] == 1 and r["por_clase"]["PHISHING"]["exhaustividad"] == pytest.approx(1 / 2)


def test_bootstrap_pareado_usa_los_mismos_remuestreos_y_es_determinista():
    y = ["LEGITIMO"] * 20 + ["SPAM"] * 20
    a = list(y)
    b = ["LEGITIMO"] * 40
    r1, r2 = bootstrap_pareado(y, a, b, 200, 7), bootstrap_pareado(y, a, b, 200, 7)
    assert r1 == r2
    assert r1["A_cascada"]["exactitud_forzada"] == 1.0 and r1["B_multiclase"]["exactitud_forzada"] == 0.5
    lo, hi = r1["diferencia_A_menos_B"]["ic95"]
    assert 0 < lo < 0.5 < hi <= 1.0  # el IC de la diferencia (valor 0,5) excluye el cero


def _multiclase(tmp_path):
    """Corrida multiclase de 3 clases con el diseno de directorios real, sobre vocabulario inventado."""
    rng = random.Random(3)
    txt = lambda vocab: " ".join(rng.choice(vocab) for _ in range(8)) + " " + " ".join(rng.choice(COMUN) for _ in range(2))
    filas = []
    for etq, vocab, idioma in (("PHISHING", PHISH, "es"), ("SPAM", SPAM, "en"), ("LEGITIMO", LEGIT_ES, "es"), ("LEGITIMO", LEGIT_EN, "en")):
        for i in range(40):
            filas.append({"id_ejemplo": f"{etq[:2]}{idioma}-{i}", "texto": txt(vocab), "etiqueta": etq, "fuente": "CORREO", "tipo_ejemplo": "SINTETICO_PRUEBA",
                          "procedencia": f"prueba; idioma={idioma}; solapa_cascada={'SI' if i % 2 == 0 else 'NO'}(prueba)", "grupo_escenario": f"{etq}{idioma}{i}", "estado": "CATEGORIA_CONOCIDA", "corpus": "ENSAYO"})
    rng.shuffle(filas)
    d = tmp_path / "multi"
    d.mkdir()
    ds = d / "dataset.csv"
    with open(ds, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=COLS)
        w.writeheader()
        w.writerows(filas)
    ids = [f["id_ejemplo"] for f in filas]
    part = {"train": ids[:100], "val": ids[100:130], "test": ids[130:]}
    por_id = {f["id_ejemplo"]: f for f in filas}
    pipe = entrenar([por_id[i] for i in part["train"]])
    guardar(pipe, d / "corrida" / "modelo", "multiclase-sintetica", 42, None, hashlib.sha256(ds.read_bytes()).hexdigest(), part,
            extra={"datos_ensayo": True, "version_taxonomia": "sintetica-prueba", "etiquetas": ["LEGITIMO", "PHISHING", "SPAM"], "umbral_abstencion": 0.2})
    (d / "corrida" / "config_congelada.json").write_text(json.dumps({"dataset": str(ds)}), encoding="utf-8")
    return d / "corrida"


def test_comparacion_de_extremo_a_extremo_misma_particion_y_sin_test_por_defecto(exps, calibrado, tmp_path):  # noqa: F811
    corrida = _multiclase(tmp_path)
    dp, ds, _ = exps
    args = dict(dir_phishing=dp / "corrida_1" / "modelo", dir_spam=ds / "corrida_1" / "modelo", umbrales=calibrado[0] / "umbrales_correo.json", permitir_ensayo=True, n_boot=100)
    inf = comparar(corrida, particion="val", permitir_test=False, **args)
    assert inf["particion"] == "val" and inf["n"] == 30 and sum(inf["distribucion"].values()) == 30
    for k in ("A_cascada", "B_multiclase"):
        assert inf[k]["n"] == 30 and 0.0 <= inf[k]["cobertura"] <= 1.0 and set(inf[k]["por_clase"]) == {"LEGITIMO", "SPAM", "PHISHING"}
    assert set(inf["por_idioma"]) <= {"es", "en"} and sum(v["n"] for v in inf["por_idioma"].values()) == 30
    assert inf["bootstrap_pareado"]["n_remuestreos"] == 100 and "aviso" in inf
    # determinista: misma entrada, mismo informe
    assert comparar(corrida, particion="val", permitir_test=False, **args) == inf
    # el test no se mira sin permiso explicito
    with pytest.raises(SystemExit):
        comparar(corrida, particion="test", permitir_test=False, **args)
    assert comparar(corrida, particion="test", permitir_test=True, **args)["n"] == 30


def test_dataset_alterado_aborta(exps, calibrado, tmp_path):  # noqa: F811
    corrida = _multiclase(tmp_path)
    ds = json.loads((corrida / "config_congelada.json").read_text(encoding="utf-8"))["dataset"]
    with open(ds, "a", encoding="utf-8") as f:
        f.write("\n")
    with pytest.raises(SystemExit):
        comparar(corrida, exps[0] / "corrida_1" / "modelo", exps[1] / "corrida_1" / "modelo", calibrado[0] / "umbrales_correo.json", "val", False, True, 10)
    assert callable(main)


def test_excluir_solapamiento_descarta_lo_que_la_cascada_ya_vio_y_avisa_si_no_se_excluye(exps, calibrado, tmp_path):  # noqa: F811
    corrida = _multiclase(tmp_path)
    dp, ds, _ = exps
    args = dict(dir_phishing=dp / "corrida_1" / "modelo", dir_spam=ds / "corrida_1" / "modelo", umbrales=calibrado[0] / "umbrales_correo.json", particion="val",
                permitir_test=False, permitir_ensayo=True, n_boot=20)
    todo = comparar(corrida, **args)
    assert todo["solapamiento"]["vistas_por_la_cascada"] > 0 and "inflada" in todo["solapamiento"]["advertencia"] and todo["excluye_solapamiento"] is False
    assert todo["tipo_comparacion"].startswith("A_cascada_historica_vs_B_multiclase_reentrenado")
    limpio = comparar(corrida, excluir_solapamiento=True, **args)
    assert limpio["n"] == todo["n"] - todo["solapamiento"]["vistas_por_la_cascada"] - todo["solapamiento"]["no_verificadas"] and limpio["n"] > 0
    assert limpio["solapamiento"]["advertencia"] is None and limpio["excluye_solapamiento"] is True
