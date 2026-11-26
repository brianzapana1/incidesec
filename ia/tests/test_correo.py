"""Cascada de correo (correo.py) y POST /v1/clasificar-correo. Todo con modelos SINTETICOS entrenados en la prueba (vocabulario inventado):
verifican la logica (decision, umbrales, verificacion de hash, contrato), NO la calidad de los modelos reales ni de la cascada."""
import csv
import hashlib
import json
import random

import numpy as np
import pytest

from incidesec_ia import correo
from incidesec_ia.entrenar import entrenar, guardar

PHISH = ["verifique", "cuenta", "urgente", "banco", "clave", "suspendida", "enlace", "confirme"]
LEGIT_ES = ["reunion", "informe", "agenda", "equipo", "proyecto", "cliente", "factura", "horario"]
SPAM = ["viagra", "premio", "gratis", "oferta", "loteria", "dinero", "ganador", "descuento"]
LEGIT_EN = ["meeting", "report", "schedule", "team", "project", "client", "invoice", "minutes"]
COMUN = ["hola", "gracias", "saludos", "mensaje", "favor"]
CAMPOS_RESPUESTA = {"categoria", "abstencion", "margenes", "umbrales", "modelos", "version_cascada", "idioma", "etapa_spam"}  # 5.4 + 2 aditivos
SYN = {"datos_ensayo": True, "version_taxonomia": "sintetica-prueba", "etiquetas": []}


def _texto(rng, vocab):
    return " ".join(rng.choice(vocab) for _ in range(8)) + " " + " ".join(rng.choice(COMUN) for _ in range(2))


def _corpus(rng, pos, neg, etq_pos, etq_neg, n):
    filas = [{"id_ejemplo": f"{etq_pos[:2]}-{i}", "texto": _texto(rng, pos), "etiqueta": etq_pos} for i in range(n)]
    filas += [{"id_ejemplo": f"{etq_neg[:2]}-{i}", "texto": _texto(rng, neg), "etiqueta": etq_neg} for i in range(n)]
    rng.shuffle(filas)
    return filas


def _experimento(tmp_path, nombre, pos, neg, etq_pos, etq_neg, seed):
    """Replica el diseno de directorios real: <dir>/dataset_tarea.csv y <dir>/corrida_1/modelo/{modelo.joblib, manifiesto, particiones}."""
    rng = random.Random(seed)
    filas = _corpus(rng, pos, neg, etq_pos, etq_neg, 60)
    d = tmp_path / nombre
    d.mkdir()
    with open(d / "dataset_tarea.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["id_ejemplo", "texto", "etiqueta"])
        w.writeheader()
        w.writerows(filas)
    ids = [f["id_ejemplo"] for f in filas]
    part = {"train": ids[:60], "val": ids[60:90], "test": ids[90:]}
    por_id = {f["id_ejemplo"]: f for f in filas}
    pipe = entrenar([por_id[i] for i in part["train"]])
    sha_ds = hashlib.sha256((d / "dataset_tarea.csv").read_bytes()).hexdigest()
    guardar(pipe, d / "corrida_1" / "modelo", f"{nombre}-sintetico", 42, None, sha_ds, part, extra=SYN)
    return d


@pytest.fixture(scope="module")
def exps(tmp_path_factory):
    t = tmp_path_factory.mktemp("cascada")
    return (_experimento(t, "phish", PHISH, LEGIT_ES, correo.ETIQ_PHISHING, correo.ETIQ_LEGIT_PHISH, 1),
            _experimento(t, "spam", SPAM, LEGIT_EN, correo.ETIQ_SPAM, correo.ETIQ_LEGIT_SPAM, 2), t)


@pytest.fixture(scope="module")
def calibrado(exps):
    dp, ds, t = exps
    salida = t / "salida"
    inf = correo.calibrar(dp, ds, salida)
    return salida, inf


# ---- decision
U = {"phishing": 1.0, "spam": 1.0, "legitimo_phishing": 0.5, "legitimo_spam": 0.5}


@pytest.mark.parametrize("sp,ss,esperado", [
    (1.0, 5.0, "PHISHING"),      # phishing tiene prioridad aunque spam tambien alcance
    (0.2, 1.0, "SPAM"),
    (-0.5, -0.5, "LEGITIMO"),    # igualdad en el umbral cuenta como alcanzado
    (-2.0, 0.0, None),           # spam no esta seguro de lo legitimo -> abstencion
    (0.99, -3.0, None),          # sin umbral alcanzado en ninguno
])
def test_decidir_cascada(sp, ss, esperado):
    assert correo.decidir(sp, ss, U) == esperado


def test_puerta_de_idioma_en_decidir():
    # sin la etapa SPAM: spam alto no cuenta; phishing y legitimo (solo por el modelo de phishing) siguen
    assert correo.decidir(0.2, 9.0, U, spam_aplica=False) is None
    assert correo.decidir(1.0, 9.0, U, spam_aplica=False) == "PHISHING"
    assert correo.decidir(-0.5, 9.0, U, spam_aplica=False) == "LEGITIMO"
    assert correo.decidir(0.2, 0.9, U, spam_aplica=True) is None


@pytest.mark.parametrize("texto,esperado", [
    ("Estimado cliente, le informamos que su cuenta de la empresa sera revisada por el banco", "es"),
    ("Dear customer, we are writing to you about the status of your account and the payment", "en"),
    ("zzz qqq xxx", "indeterminado"),                       # sin palabras vacias
    ("de the la of el and que to", "indeterminado"),        # mezcla pareja
    ("", "indeterminado"),
])
def test_detectar_idioma(texto, esperado):
    assert correo.detectar_idioma(texto) == esperado


def test_umbral_null_no_emite_esa_decision():
    assert correo.decidir(9.0, 9.0, {**U, "phishing": None, "spam": None}) is None
    assert correo.decidir(-9.0, -9.0, {**U, "legitimo_spam": None}) is None


def test_unir_y_preparar_replican_el_entrenamiento():
    assert correo.unir(" Asunto ", " cuerpo \n") == "Asunto\n\ncuerpo"
    assert correo.unir("", "solo cuerpo") == "solo cuerpo"
    crudo = "ver https://x.example/a y mail a@b.com"
    assert correo.preparar("phishing", crudo) == crudo
    assert correo.preparar("spam", crudo) == "ver <URL> y mail <CORREO>"


# ---- umbrales
def test_elegir_umbral_maxima_cobertura_con_precision():
    score = np.array([5.0, 4.0, 3.0, 2.0, 1.0, 0.5, -1.0])
    bueno = np.array([1, 1, 1, 1, 0, 1, 0], bool)
    r = correo.elegir_umbral(score, bueno, 0.98)
    assert r["umbral"] == 2.0 and r["decididos"] == 4 and r["precision"] == 1.0
    assert correo.elegir_umbral(score, bueno, 0.8)["umbral"] == 0.5  # 5/6 >= 0.8: mas cobertura
    assert correo.elegir_umbral(np.array([-1.0, -2.0]), np.array([1, 1], bool))["umbral"] is None  # nunca por debajo de 0


def test_elegir_umbral_empates_incluyen_todo_el_grupo():
    r = correo.elegir_umbral(np.array([2.0, 1.0, 1.0]), np.array([1, 1, 0], bool), 0.98)
    assert r["umbral"] == 2.0  # el empate en 1.0 arrastra al malo: no se puede cortar entre ellos


def test_tabla_modelo_conteos_y_tasas():
    s = np.array([3.0, 2.0, 0.1, -0.1, -2.0, -3.0])
    y = np.array([1, 0, 1, 0, 1, 0], bool)
    t = correo.tabla_modelo(s, y, 1.0, 1.0)
    assert t["confusion"]["positivo_real"] == {"POSITIVA": 1, "LEGITIMA_SEGURA": 1, "ABSTENCION": 1}
    assert t["confusion"]["negativo_real"] == {"POSITIVA": 1, "LEGITIMA_SEGURA": 1, "ABSTENCION": 1}
    assert t["decision_positiva"]["precision"] == 0.5 and t["decision_legitima_segura"]["tasa_positivos_entre_seguros"] == 0.5
    assert correo.tabla_modelo(s, y, None, None)["abstencion"]["n"] == 6


# ---- cascada con modelos sinteticos
def test_calibrar_sintetico_cumple_criterio_y_escribe_informes(calibrado):
    salida, inf = calibrado
    u = json.loads((salida / "umbrales_correo.json").read_text(encoding="utf-8"))
    assert set(u["umbrales"]) == set(correo.CLAVES_UMBRAL) and all(v is not None and v >= 0 for v in u["umbrales"].values())
    assert u["modelos"]["phishing"]["estado"] == "BORRADOR" and "validacion" in u["elegido_en"]
    for k in ("phishing", "spam"):
        assert inf["validacion"][k]["decision_positiva"]["precision"] >= 0.98
        assert inf["validacion"][k]["decision_legitima_segura"]["tasa_positivos_entre_seguros"] <= 0.02
    assert "SEGUNDA MIRADA" in inf["aviso"] and "segunda mirada" in (salida / "informe_calibracion.md").read_text(encoding="utf-8").lower()
    assert inf["latencia"]["mensajes"] > 0 and inf["memoria"]["spam"]["archivo_bytes"] > 0
    assert set(inf["fuera_de_distribucion"]) == {"phishing_sobre_test_meajor", "spam_sobre_test_spaphish"}


def test_calibrar_rechaza_salida_dentro_del_repo(exps):
    with pytest.raises(ValueError, match="FUERA del repositorio"):
        correo.calibrar(exps[0], exps[1], correo.RAIZ_IA / "salidas" / "no-aqui")


def test_calibrar_rechaza_dataset_alterado(tmp_path):
    dp = _experimento(tmp_path, "phish", PHISH, LEGIT_ES, correo.ETIQ_PHISHING, correo.ETIQ_LEGIT_PHISH, 1)
    ds = _experimento(tmp_path, "spam", SPAM, LEGIT_EN, correo.ETIQ_SPAM, correo.ETIQ_LEGIT_SPAM, 2)
    with open(dp / "dataset_tarea.csv", "a", encoding="utf-8") as f:
        f.write("X-1,texto nuevo,PHISHING_SEGUN_FUENTE\n")
    with pytest.raises(ValueError, match="SHA-256"):
        correo.calibrar(dp, ds, tmp_path / "s")


def _cascada(exps, calibrado):
    return correo.cargar_cascada(exps[0] / "corrida_1" / "modelo", exps[1] / "corrida_1" / "modelo", calibrado[0] / "umbrales_correo.json",
                                 permitir_ensayo=True)


def test_cascada_clasifica_las_tres_categorias_sinteticas(exps, calibrado):
    c = _cascada(exps, calibrado)
    r = c.clasificar("Aviso", "verifique cuenta urgente banco clave suspendida enlace confirme", [])
    assert r["categoria"] == "PHISHING" and not r["abstencion"]
    ingles = "the offer is for you and the prize is free to all of the team "
    r = c.clasificar("", ingles + "viagra premio gratis oferta loteria dinero ganador descuento", ["http://x"])
    assert r["categoria"] == "SPAM" and r["idioma"] == "en" and r["etapa_spam"] == "APLICADA"
    r = c.clasificar("", " ".join(LEGIT_ES + LEGIT_EN))  # cada modelo conoce solo su mitad: ambos deben estar seguros de lo legitimo
    assert r["categoria"] == "LEGITIMO"
    r = c.clasificar("", "zzz qqq xxx")  # vocabulario desconocido: margen cercano a 0 -> abstencion
    assert r["categoria"] is None and r["abstencion"] is True
    assert set(r) == CAMPOS_RESPUESTA
    assert r["version_cascada"] == "correo-cascada-v1" and [m["estado"] for m in r["modelos"]] == ["BORRADOR", "BORRADOR"]


def test_espanol_o_indeterminado_no_aplica_etapa_spam(exps, calibrado):
    c = _cascada(exps, calibrado)
    texto = "viagra premio gratis oferta loteria dinero ganador descuento"
    es = c.clasificar("Estimado cliente", "le informamos que su premio es para usted y que la oferta es gratis para todo el equipo. " + texto)
    assert es["idioma"] == "es" and es["etapa_spam"] == "NO_APLICABLE_IDIOMA" and es["categoria"] != "SPAM"
    ind = c.clasificar("", texto)  # muy corto: indeterminado se trata como no ingles
    assert ind["idioma"] == "indeterminado" and ind["etapa_spam"] == "NO_APLICABLE_IDIOMA" and ind["categoria"] != "SPAM"
    assert set(es["margenes"]) == {"phishing", "spam"}  # los margenes siguen informados (aditivo)


def test_urls_no_alteran_el_resultado(exps, calibrado):
    c = _cascada(exps, calibrado)
    assert c.clasificar("a", "verifique cuenta", []) == c.clasificar("a", "verifique cuenta", ["http://a.example", "http://b.example"])


def test_lote_y_unitario_coinciden(exps, calibrado):
    c = _cascada(exps, calibrado)
    textos = ["verifique cuenta banco", "viagra premio gratis", "reunion equipo informe"]
    sp, ss = c.margenes_lote(textos)
    for i, t in enumerate(textos):
        m = c.clasificar("", t)["margenes"]
        assert m["phishing"] == round(float(sp[i]), 6) and m["spam"] == round(float(ss[i]), 6)


def test_cargar_rechaza_modelo_alterado(exps, calibrado, tmp_path):
    import shutil
    copia = tmp_path / "m"
    shutil.copytree(exps[0] / "corrida_1" / "modelo", copia)
    with open(copia / "modelo.joblib", "ab") as f:
        f.write(b"x")
    with pytest.raises(ValueError, match="hash"):
        correo.cargar_cascada(copia, exps[1] / "corrida_1" / "modelo", calibrado[0] / "umbrales_correo.json", True)


def test_cargar_rechaza_umbrales_de_otros_modelos_y_modelo_de_ensayo(exps, calibrado, tmp_path):
    u = json.loads((calibrado[0] / "umbrales_correo.json").read_text(encoding="utf-8"))
    u["modelos"]["spam"]["sha256_modelo"] = "0" * 64
    otro = tmp_path / "u.json"
    otro.write_text(json.dumps(u), encoding="utf-8")
    dp, ds = exps[0] / "corrida_1" / "modelo", exps[1] / "corrida_1" / "modelo"
    with pytest.raises(ValueError, match="no corresponden"):
        correo.cargar_cascada(dp, ds, otro, True)
    with pytest.raises(ValueError, match="ensayo"):
        correo.cargar_cascada(dp, ds, calibrado[0] / "umbrales_correo.json", False)


def test_cargar_rechaza_clases_invertidas(exps, calibrado):
    # el modelo de spam en el lugar del de phishing: sus clases no son [LEGITIMO_SEGUN_FUENTE, PHISHING_SEGUN_FUENTE]
    with pytest.raises(ValueError, match="clases"):
        correo.cargar_cascada(exps[1] / "corrida_1" / "modelo", exps[0] / "corrida_1" / "modelo", calibrado[0] / "umbrales_correo.json", True)


# ---- endpoint
pytest.importorskip("fastapi")
pytest.importorskip("httpx")
from fastapi.testclient import TestClient  # noqa: E402

from servicio.app import create_app  # noqa: E402


def _cliente(exps, calibrado, **kw):
    args = dict(modelo_phishing_dir=str(exps[0] / "corrida_1" / "modelo"), modelo_spam_dir=str(exps[1] / "corrida_1" / "modelo"),
                umbrales_correo=str(calibrado[0] / "umbrales_correo.json"), permitir_ensayo=True)
    return TestClient(create_app(permitir_sin_token=True, **{**args, **kw}))


def test_endpoint_clasifica_con_los_campos_exactos(exps, calibrado):
    r = _cliente(exps, calibrado).post("/v1/clasificar-correo", json={"asunto": "Aviso", "texto": "verifique cuenta urgente banco clave", "urls": ["http://x.example"]})
    assert r.status_code == 200
    j = r.json()
    assert set(j) == CAMPOS_RESPUESTA and j["etapa_spam"] == "NO_APLICABLE_IDIOMA" and j["idioma"] == "indeterminado"
    assert j["categoria"] == "PHISHING" and set(j["margenes"]) == {"phishing", "spam"} and set(j["umbrales"]) == set(correo.CLAVES_UMBRAL)
    assert all(set(m) == set(correo.CAMPOS_MODELO) for m in j["modelos"]) and j["modelos"][0]["estado"] == "BORRADOR"


def test_endpoint_503_sin_modelos_y_modelo_invalido(exps, calibrado):
    cuerpo = {"asunto": "a", "texto": "b", "urls": []}
    r = TestClient(create_app(permitir_sin_token=True)).post("/v1/clasificar-correo", json=cuerpo)
    assert r.status_code == 503 and r.json() == {"codigo": "MODELO_NO_DISPONIBLE", "motivo": "SIN_MODELO"}
    r = _cliente(exps, calibrado, permitir_ensayo=False).post("/v1/clasificar-correo", json=cuerpo)  # modelo de ensayo no permitido
    assert r.status_code == 503 and r.json()["motivo"] == "MODELO_INVALIDO"


def test_endpoint_exige_token(exps, calibrado):
    c = TestClient(create_app(token="secreto", modelo_phishing_dir=str(exps[0] / "corrida_1" / "modelo"),
                              modelo_spam_dir=str(exps[1] / "corrida_1" / "modelo"),
                              umbrales_correo=str(calibrado[0] / "umbrales_correo.json"), permitir_ensayo=True))
    cuerpo = {"asunto": "a", "texto": "b", "urls": []}
    assert c.post("/v1/clasificar-correo", json=cuerpo).status_code == 401
    assert c.post("/v1/clasificar-correo", json=cuerpo, headers={"X-Incidesec-Ia-Token": "secreto"}).status_code == 200


@pytest.mark.parametrize("cuerpo", [
    {"asunto": "a" * 999, "texto": "b", "urls": []},
    {"asunto": "a", "texto": "b" * 20_001, "urls": []},
    {"asunto": "a", "texto": "b", "urls": ["http://x"] * 51},
    {"asunto": "a", "texto": "b", "urls": ["h" * 2049]},
    {"asunto": "  ", "texto": "", "urls": []},
    {"asunto": "a", "texto": "b", "urls": [], "organizacion_id": "x"},
    {"asunto": "a"},
])
def test_endpoint_limites_422(exps, calibrado, cuerpo):
    r = _cliente(exps, calibrado).post("/v1/clasificar-correo", json=cuerpo)
    assert r.status_code == 422 and r.json()["codigo"] == "SOLICITUD_INVALIDA"


def test_endpoint_en_los_limites_exactos(exps, calibrado):
    r = _cliente(exps, calibrado).post("/v1/clasificar-correo", json={"asunto": "a" * 998, "texto": "b" * 20_000, "urls": ["h" * 2048] * 50})
    assert r.status_code == 200
