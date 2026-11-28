"""preparar_dataset_asistido.py con datos INVENTADOS: integridad, exclusion/aprobacion de dudosos, procedencia honesta (sin revisores simulados), solapamiento y compatibilidad
con el esquema del experimento. No usa correo real ni mide la calidad de ningun modelo."""
import csv
import importlib.util
import json
from pathlib import Path

import pytest

from incidesec_ia.esquema import validar_filas_v2

RUTA = Path(__file__).resolve().parents[1] / "datos" / "propio" / "preparar_dataset_asistido.py"
spec = importlib.util.spec_from_file_location("preparar_dataset_asistido", RUTA)
pda = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pda)


def _csv(ruta, campos, filas):
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=campos)
        w.writeheader()
        w.writerows(filas)


@pytest.fixture
def datos(tmp_path):
    textos = {
        "M001": ("Buenos dias, le confirmo el pedido de cuarenta cajas de papel para manana a las ocho en la bodega central", "es", "LEGITIMO", "NO", "SEMILLA_SINTETICA"),
        "M002": ("Su cuenta bancaria fue suspendida, verifique su usuario y clave en el enlace seguro dentro de veinticuatro horas", "es", "PHISHING", "NO", "SEMILLA_SINTETICA"),
        "M003": ("Gran oferta limitada compre hoy y obtenga descuento especial en todos los productos de la tienda online", "es", "SPAM", "SI", "SPAPHISH"),
        "M004": ("Reunion de equipo pospuesta al jueves por la tarde en la sala de juntas del segundo piso del edificio", "es", "", "SI", "SEMILLA_SINTETICA"),
        "M005": ("Please find attached the quarterly invoice for the consulting services delivered during october this year", "en", "LEGITIMO", "NO", "MEAJOR"),
    }
    corpus = [{"id_ejemplo": i, "texto": t[0], "procedencia": "prueba", "tipo_ejemplo": "SINTETICO" if t[4] == "SEMILLA_SINTETICA" else "REAL_AUTORIZADO", "idioma": t[1], "grupo_escenario": i}
              for i, t in textos.items()]
    mapa = [{"id_ejemplo": i, "origen": t[4], "id_original": "x", "etiqueta_fuente": "?"} for i, t in textos.items()]
    prop = [{"id_ejemplo": i, "texto": t[0], "idioma": t[1], "etiqueta": t[2], "dudoso": t[3], "notas": ""} for i, t in textos.items()]
    _csv(tmp_path / "corpus.csv", ["id_ejemplo", "texto", "procedencia", "tipo_ejemplo", "idioma", "grupo_escenario"], corpus)
    _csv(tmp_path / "mapa.csv", ["id_ejemplo", "origen", "id_original", "etiqueta_fuente"], mapa)
    _csv(tmp_path / "prop.csv", ["id_ejemplo", "texto", "idioma", "etiqueta", "dudoso", "notas"], prop)
    return tmp_path, corpus, mapa, prop


def _args(d, *extra):
    return ["--corpus", str(d / "corpus.csv"), "--mapa", str(d / "mapa.csv"), "--propuesta", str(d / "prop.csv"), "--salida", str(d / "salida"), *extra]


def test_por_defecto_excluye_dudosos_y_sin_etiqueta_y_no_inventa_revision_humana(datos):
    d, *_ = datos
    assert pda.main(_args(d)) == 0
    filas = list(csv.DictReader(open(d / "salida" / "dataset_propio_asistido.csv", encoding="utf-8")))
    assert [f["id_ejemplo"] for f in filas] == ["M001", "M002", "M005"]
    assert all("ETIQUETA_ASISTIDA_SIN_REVISION_HUMANA" in f["procedencia"] and "REVISADA_POR_HUMANO" not in f["procedencia"] for f in filas)
    m = json.loads((d / "salida" / "manifiesto_dataset.json").read_text(encoding="utf-8"))
    assert m["kappa"] is None and m["dos_revisores_independientes"] is False and m["apto_para_validar_un_modelo"] is False
    assert m["revisadas_por_humano"] == 0 and m["excluidos"] == {"DUDOSO_NO_APROBADO": 1, "SIN_ETIQUETA_NO_APROBADA": 1}
    assert m["por_clase_e_idioma"] == {"LEGITIMO|es": 1, "PHISHING|es": 1, "LEGITIMO|en": 1}
    import hashlib
    assert m["sha256"] == hashlib.sha256((d / "salida" / "dataset_propio_asistido.csv").read_bytes()).hexdigest()
    assert "textos" not in (d / "salida" / "informe_procedencia.md").read_text(encoding="utf-8").lower().split("limitaciones")[0].replace("sin textos en este informe", "")
    # compatible con el esquema que consume incidesec_ia.experimento
    assert validar_filas_v2(filas, categorias=("LEGITIMO", "SPAM", "PHISHING")) == []


def test_las_aprobaciones_de_una_persona_incorporan_dudosos_y_marcan_correcciones(datos):
    d, *_ = datos
    _csv(d / "aprob.csv", ["id_ejemplo", "etiqueta_final", "revisor"], [{"id_ejemplo": "M003", "etiqueta_final": "SPAM", "revisor": "Persona A"},
                                                                       {"id_ejemplo": "M004", "etiqueta_final": "LEGITIMO", "revisor": "Persona A"}])
    pda.main(_args(d, "--aprobaciones", str(d / "aprob.csv")))
    filas = {f["id_ejemplo"]: f for f in csv.DictReader(open(d / "salida" / "dataset_propio_asistido.csv", encoding="utf-8"))}
    assert set(filas) == {"M001", "M002", "M003", "M004", "M005"}
    assert "REVISADA_POR_HUMANO(Persona A)" in filas["M003"]["procedencia"] and "SIN_REVISION_HUMANA" in filas["M001"]["procedencia"]
    assert json.loads((d / "salida" / "manifiesto_dataset.json").read_text(encoding="utf-8"))["revisadas_por_humano"] == 2


def test_solo_revisados_deja_unicamente_lo_aprobado(datos):
    d, *_ = datos
    _csv(d / "aprob.csv", ["id_ejemplo", "etiqueta_final", "revisor"], [{"id_ejemplo": "M004", "etiqueta_final": "LEGITIMO", "revisor": "Persona A"}])
    pda.main(_args(d, "--aprobaciones", str(d / "aprob.csv"), "--solo-revisados"))
    filas = list(csv.DictReader(open(d / "salida" / "dataset_propio_asistido.csv", encoding="utf-8")))
    assert [f["id_ejemplo"] for f in filas] == ["M004"]


@pytest.mark.parametrize("fila", [{"id_ejemplo": "M001", "etiqueta_final": "LEGITIMO", "revisor": ""}, {"id_ejemplo": "M001", "etiqueta_final": "OTRA", "revisor": "A"},
                                  {"id_ejemplo": "ZZZ", "etiqueta_final": "SPAM", "revisor": "A"}])
def test_aprobacion_sin_revisor_o_con_etiqueta_invalida_o_id_ajeno_aborta(datos, fila):
    d, *_ = datos
    _csv(d / "aprob.csv", ["id_ejemplo", "etiqueta_final", "revisor"], [fila])
    with pytest.raises(SystemExit):
        pda.main(_args(d, "--aprobaciones", str(d / "aprob.csv")))


def test_integridad_detecta_texto_idioma_etiqueta_e_ids_distintos(datos):
    d, corpus, mapa, prop = datos
    for cambio in ({"texto": "otro"}, {"idioma": "en"}, {"etiqueta": "MALWARE"}, {"dudoso": "TAL VEZ"}):
        p = [dict(f) for f in prop]
        p[0].update(cambio)
        with pytest.raises(SystemExit):
            pda.verificar_integridad(corpus, p, mapa)
    with pytest.raises(SystemExit):
        pda.verificar_integridad(corpus, prop[:-1], mapa)
    with pytest.raises(SystemExit):
        pda.verificar_integridad(corpus + [corpus[0]], prop, mapa)  # id repetido
    assert pda.verificar_integridad(corpus, prop, mapa)["n"] == 5


def test_solapamiento_origen_exacto_y_contencion_con_los_corpora_de_entrenamiento(datos):
    d, corpus, mapa, _ = datos
    sp = d / "sp.jsonl"
    # M001 aparece casi entero dentro de un documento del corpus de entrenamiento; M002 no
    sp.write_text(json.dumps({"texto": "RE: " + corpus[0]["texto"] + " saludos cordiales"}) + "\n" + json.dumps({"texto": "nada que ver con otros temas del dia"}) + "\n", encoding="utf-8")
    r = pda.solapamiento(corpus, mapa, spaphish=str(sp))
    assert r["M003"]["estado"] == "SI" and r["M003"]["motivo"] == "ORIGEN_SPAPHISH" and r["M005"]["motivo"] == "ORIGEN_MEAJOR"  # son esos corpora
    assert r["M001"]["estado"] == "SI" and r["M001"]["motivo"] == "CONTENCION_NGRAMAS" and r["M001"]["contencion"] >= 0.5
    assert r["M002"]["estado"] == "NO" and r["M004"]["estado"] == "NO"
    sin = pda.solapamiento(corpus, mapa)
    assert sin["M001"]["estado"] == "NO_VERIFICADO" and sin["M003"]["estado"] == "SI"
    # exacto normalizado (mayusculas/puntuacion)
    sp.write_text(json.dumps({"texto": corpus[1]["texto"].upper() + "!!!"}) + "\n", encoding="utf-8")
    assert pda.solapamiento(corpus, mapa, spaphish=str(sp))["M002"]["motivo"] == "TEXTO_EXACTO_NORMALIZADO"


def test_la_salida_dentro_del_repositorio_aborta(datos):
    d, *_ = datos
    repo = Path(__file__).resolve().parents[2]
    with pytest.raises(SystemExit):
        pda.main(["--corpus", str(d / "corpus.csv"), "--mapa", str(d / "mapa.csv"), "--propuesta", str(d / "prop.csv"), "--salida", str(repo / "ia" / "salida_prohibida")])
