"""Comparacion de variantes: la matriz con abstencion suma el soporte y la guarda cambia decisiones frente a la referencia (modelo SINTETICO)."""
import csv
import json

from incidesec_ia.candidatos import crear_variante
from incidesec_ia.comparar_variantes import comparar, resumen

from test_correo_multiclase import _modelo


def test_resumen_suma_el_soporte_y_cuenta_la_abstencion():
    r = resumen(["PHISHING", "PHISHING", "LEGITIMO"], ["PHISHING", None, "PHISHING"])
    assert r["matriz_con_abstencion"]["filas"]["PHISHING"] == [0, 0, 1, 1] and r["recall_efectivo"]["PHISHING"] == 0.5 and r["cobertura"] == 0.6667


def test_comparar_detecta_que_la_guarda_cambia_decisiones(tmp_path):
    origen = _modelo(tmp_path, umbral=0.0)
    crear_variante(origen, tmp_path / "g", "g", umbrales_por_clase={"PHISHING": 99.0})  # PHISHING siempre abstiene
    filas = [("E1", "verifique cuenta urgente banco clave suspendida enlace confirme", "PHISHING"), ("E2", "reunion lunes informe adjunto saludos", "LEGITIMO")]
    ds, pt = tmp_path / "d.csv", tmp_path / "p.json"
    with ds.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f); w.writerow(["id_ejemplo", "texto", "etiqueta"]); w.writerows(filas)
    pt.write_text(json.dumps({"train": [], "val": ["E1", "E2"], "test": []}), encoding="utf-8")
    r = comparar(ds, pt, {"base": origen, "guarda": tmp_path / "g"})
    assert r["referencia"] == "base" and r["modelos"]["base"]["A_corpus"]["decisiones_distintas_de_la_referencia"] == 0
    assert r["modelos"]["guarda"]["A_corpus"]["decisiones_distintas_de_la_referencia"] == 1
    assert r["modelos"]["guarda"]["A_corpus"]["global"]["matriz_con_abstencion"]["filas"]["PHISHING"][3] == 1
