"""optimizar.py: origen de fuente, pliegues agrupados dentro de train y prueba 'dejar una fuente fuera' (datos sinteticos de ensayo, sin datasets reales)."""
from incidesec_ia.optimizar import Particiones, _origen

REP = {"analyzer": "word", "ngram_range": [1, 1], "min_df": 1, "max_df": 1.0, "sublinear_tf": True}


def _fila(i, et, texto, origen):
    return {"id_ejemplo": f"X{i}", "texto": texto, "etiqueta": et, "procedencia": f"x; origen={origen}; idioma=es", "grupo_escenario": f"{origen}:{i}"}


def test_origen_de_procedencia_o_de_grupo():
    assert _origen({"procedencia": "a; origen=SPAPHISH; idioma=es"}) == "SPAPHISH"
    assert _origen({"procedencia": "", "grupo_escenario": "NAZARIO:NAZ-1"}) == "NAZARIO"
    assert _origen({}) == "DESCONOCIDO"


def test_cv_loso_sobre_datos_sinteticos_separables():
    filas = []
    for i in range(60):
        filas.append(_fila(i, "PHISHING", f"verifique su cuenta clave banco urgente {i}", "SPAPHISH" if i % 2 else "NAZARIO"))
        filas.append(_fila(100 + i, "LEGITIMO", f"reunion agenda informe semanal proyecto {i}", "SPAPHISH" if i % 2 else "MEAJOR"))
    grupos = {f["id_ejemplo"]: f["id_ejemplo"] for f in filas}
    P = Particiones(filas, grupos, 3, 42)
    r = P.evaluar(REP, 1.0, "balanced", "squared_hinge", 42)
    assert r["cv_f1_macro_media"] > 0.95 and r["pliegues"] == 3
    assert set(r["loso_exactitud_balanceada"]) == {"SPAPHISH", "NAZARIO"}  # MEAJOR/otras no estan en FUENTES_LOSO
    assert r["loso_media"] > 0.9
    # los pliegues no comparten grupos (cada ejemplo es su grupo) ni ids entre entrenamiento y prueba
    for tr, te in P.cv:
        assert not set(tr) & set(te)


def test_union_palabras_y_caracteres():
    filas = []
    for i in range(40):
        filas.append(_fila(i, "PHISHING", f"verifique su cuenta clave banco urgente {i}", "SPAPHISH" if i % 2 else "NAZARIO"))
        filas.append(_fila(100 + i, "LEGITIMO", f"reunion agenda informe semanal proyecto {i}", "SPAPHISH" if i % 2 else "MEAJOR"))
    P = Particiones(filas, {f["id_ejemplo"]: f["id_ejemplo"] for f in filas}, 3, 42)
    rep = {"union": [REP, {**REP, "analyzer": "char_wb", "ngram_range": [3, 4]}]}
    assert P.evaluar(rep, 1.0, None, "hinge", 42, con_loso=False)["cv_f1_macro_media"] > 0.95


def test_pesos_por_fuente_igualan_fuentes_dentro_de_cada_clase():
    import numpy as np
    from incidesec_ia.optimizar import pesos_fuente
    y = np.array(["A"] * 6 + ["B"] * 2)
    s = np.array(["X"] * 5 + ["Y"] + ["Z", "Z"])
    w = pesos_fuente(y, s)
    assert abs(w.mean() - 1.0) < 1e-9
    assert abs(w[s == "X"].sum() - w[s == "Y"].sum()) < 1e-9          # dentro de A, X e Y aportan lo mismo
    assert abs(w[y == "A"].sum() - w[y == "B"].sum()) < 1e-9          # cada clase aporta lo mismo
