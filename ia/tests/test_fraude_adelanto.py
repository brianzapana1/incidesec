import csv

from incidesec_ia.fraude_adelanto import AUX, preparar


def _csv(ruta, filas):
    campos = ["id_ejemplo", "texto", "etiqueta", "estado", "procedencia"]
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=campos)
        w.writeheader()
        w.writerows(filas)


def test_preparar_mueve_solo_el_origen_y_conserva_el_original(tmp_path):
    ent, sal = tmp_path / "d.csv", tmp_path / "d_fa.csv"
    _csv(ent, [
        {"id_ejemplo": "1", "texto": "dinero herencia", "etiqueta": "PHISHING", "estado": "CATEGORIA_CONOCIDA", "procedencia": "origen=NIGERIAN; idioma=en"},
        {"id_ejemplo": "2", "texto": "clave banco", "etiqueta": "PHISHING", "estado": "CATEGORIA_CONOCIDA", "procedencia": "origen=NAZARIO; idioma=en"},
        {"id_ejemplo": "3", "texto": "hola", "etiqueta": "LEGITIMO", "estado": "CATEGORIA_CONOCIDA", "procedencia": "origen=MEAJOR; idioma=en"},
    ])
    antes = ent.read_bytes()
    r = preparar(ent, sal)
    assert r["movidas_a_fraude_adelanto"] == 1 and ent.read_bytes() == antes
    f = {x["id_ejemplo"]: x for x in csv.DictReader(open(sal, encoding="utf-8"))}
    assert (f["1"]["etiqueta"], f["1"]["estado"], f["1"]["etiqueta_aux"], f["1"]["etiqueta_original"]) == ("", "EVIDENCIA_INSUFICIENTE", AUX, "PHISHING")
    assert (f["2"]["etiqueta"], f["2"]["estado"], f["2"]["etiqueta_aux"]) == ("PHISHING", "CATEGORIA_CONOCIDA", "")
    assert f["3"]["etiqueta"] == "LEGITIMO"
