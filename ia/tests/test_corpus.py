"""Pruebas de LOGICA de los importadores de corpus publicos (archivos pequenos inventados en tmp_path; no son los corpus reales)."""
import csv
import json
import zipfile

import pytest

from incidesec_ia import anotacion
from incidesec_ia.corpus import ait_ads, comun, cruce, descarga, eurepoc, meajor, spaphish, tarea, vcdb_ampliado
from incidesec_ia.esquema import validar_filas_v2
from incidesec_ia.importar import sha256_archivo


def _obtencion(raiz, fuente, archivos, licencia="CC BY 4.0"):
    d = raiz / fuente
    lista = []
    for nombre in archivos:
        p = d / "crudo" / nombre
        lista.append({"nombre": nombre, "url": "https://ejemplo.invalid", "tamano": p.stat().st_size, "sha256": sha256_archivo(p)})
    ob = {"fuente": fuente, "titulo": "t", "version": "1", "doi": "10.0/x", "url": "u", "licencia": licencia, "autores": "a", "archivos": lista,
          "fecha_obtencion_utc": "2026-11-11T00:00:00+00:00"}
    (d / "obtencion.json").write_text(json.dumps(ob), encoding="utf-8")


def _csv(ruta, filas, campos):
    ruta.parent.mkdir(parents=True, exist_ok=True)
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=campos)
        w.writeheader()
        w.writerows(filas)


FUENTES_OFICIALES = descarga.FUENTES


@pytest.fixture(autouse=True)
def _sin_repo(tmp_path, monkeypatch):
    monkeypatch.setattr(comun, "REPO_MANIFIESTOS", tmp_path / "repo_manifiestos")  # las pruebas no escriben manifiestos en el repo
    monkeypatch.setattr(descarga, "FUENTES", {})  # los archivos de prueba son inventados: no tienen el hash publicado (se prueba aparte)


def test_descarga_rechaza_hash_o_tamano_distinto(tmp_path):
    p = tmp_path / "x.bin"
    p.write_bytes(b"hola")
    with pytest.raises(ValueError):
        descarga.verificar(p, {"nombre": "x.bin", "url": "u", "md5": "0" * 32})
    with pytest.raises(ValueError):
        descarga.verificar(p, {"nombre": "x.bin", "url": "u", "tamano": 99})
    assert descarga.verificar(p, {"nombre": "x.bin", "url": "u", "tamano": 4})["sha256"] == sha256_archivo(p)


def test_fuentes_solo_desde_repositorios_oficiales():
    assert set(FUENTES_OFICIALES) == {"spaphish", "meajor", "eurepoc", "ait_ads", "windows_apt"}  # windows_apt: Mendeley b8fmtzvpy8 v4, CC BY 4.0
    for f in FUENTES_OFICIALES.values():
        assert f["licencia"] and f["doi"]
        assert all(a["url"].startswith(("https://zenodo.org/records/", "https://data.mendeley.com/")) for a in f["archivos"])


def test_registro_y_deduplicacion():
    with pytest.raises(ValueError):
        comun.registro(id_ejemplo="x")
    base = dict(corpus="B", fuente="CORREO", tipo_ejemplo="PUBLICO", procedencia="p", grupo_escenario="g", idioma="es", etiqueta_original="L",
                estado_revision_etiqueta="e", metadatos={})
    with pytest.raises(ValueError):
        comun.registro(id_ejemplo="x", texto="  ", **base)
    a, b = comun.registro(id_ejemplo="1", texto="Hola  MUNDO", **base), comun.registro(id_ejemplo="2", texto="hola mundo", **base)
    unicas, q = comun.deduplicar_exactos([a, b])
    assert [x["id_ejemplo"] for x in unicas] == ["1"] and q == ["2"]


def test_procedencia_obligatoria(tmp_path):
    with pytest.raises(ValueError, match="descarga oficial"):
        comun.leer_obtencion(tmp_path, "spaphish")
    (tmp_path / "spaphish").mkdir()
    (tmp_path / "spaphish" / "obtencion.json").write_text(json.dumps({"archivos": []}), encoding="utf-8")
    with pytest.raises(ValueError, match="licencia"):
        comun.leer_obtencion(tmp_path, "spaphish")


SPA_CAMPOS = list(spaphish.COLUMNAS_MINIMAS) + list(spaphish.PERSUASION)


def _spa(raiz, filas):
    _csv(raiz / "spaphish" / "crudo" / spaphish.ARCHIVO, filas, SPA_CAMPOS)
    _obtencion(raiz, "spaphish", [spaphish.ARCHIVO])


def _fila_spa(h, lab="1", body="Cuerpo del correo de prueba", subject="Asunto"):
    return {"hash": h, "subject": subject, "body": body, "date": "2025", "url_count": "1", "attachments_count": "0", "hops_count": "2", "Label": lab,
            **{p: "0" for p in spaphish.PERSUASION}}


def test_spaphish_filtra_invalidos_duplicados_y_es_reproducible(tmp_path):
    _spa(tmp_path, [_fila_spa("a"), _fila_spa("b", lab="7"), _fila_spa("c", body="", subject=""), _fila_spa("d", body="Cuerpo del correo  de prueba"),
                    _fila_spa("e", lab="0", body="otro texto distinto")])
    m = spaphish.importar(tmp_path)
    assert m["importados"] == 2 and m["excluidos_por_motivo"] == {"duplicado_exacto_texto_normalizado": 1, "etiqueta_original_invalida": 1, "sin_texto": 1}
    assert m["por_etiqueta_original"] == {"PHISHING_SEGUN_FUENTE": 1, "LEGITIMO_SEGUN_FUENTE": 1}
    sha = m["sha256_derivado_jsonl"]
    assert spaphish.importar(tmp_path)["sha256_derivado_jsonl"] == sha  # misma importacion, mismo resultado
    texto = (tmp_path / "spaphish" / "derivado" / "manifiesto.json").read_text(encoding="utf-8")
    assert "Cuerpo del correo" not in texto  # el manifiesto nunca lleva textos
    assert json.loads(texto)["licencia"] == "CC BY 4.0"


def test_spaphish_columnas_faltantes_y_archivo_alterado(tmp_path):
    _csv(tmp_path / "spaphish" / "crudo" / spaphish.ARCHIVO, [{"hash": "a", "subject": "s"}], ["hash", "subject"])
    _obtencion(tmp_path, "spaphish", [spaphish.ARCHIVO])
    with pytest.raises(ValueError, match="faltan columnas"):
        spaphish.importar(tmp_path)
    _spa(tmp_path, [_fila_spa("a")])
    with open(tmp_path / "spaphish" / "crudo" / spaphish.ARCHIVO, "a", encoding="utf-8") as f:
        f.write("x")
    with pytest.raises(ValueError, match="SHA-256"):
        spaphish.importar(tmp_path)


def test_meajor_etiqueta_agregada_minimizacion_y_vacios(tmp_path):
    campos = ["sender", "receiver", "subject", "body", "language", "source", "label", "url_count", "attachment_count"]
    filas = [{"sender": "persona@ejemplo.invalid", "receiver": "x@y.invalid", "subject": "Oferta", "body": "Gane dinero", "language": "en", "source": "trec5",
              "label": "1.0", "url_count": "0", "attachment_count": "0"},
             {"sender": "", "receiver": "", "subject": "Oferta", "body": "Gane  dinero", "language": "en", "source": "trec6", "label": "0.0", "url_count": "",
              "attachment_count": ""},
             {k: "" for k in campos}]
    _csv(tmp_path / "meajor" / "crudo" / meajor.ARCHIVO, filas, campos)
    _obtencion(tmp_path, "meajor", [meajor.ARCHIVO])
    m = meajor.importar(tmp_path)
    assert m["importados"] == 1 and m["excluidos_por_motivo"] == {"duplicado_exacto_texto_normalizado": 1, "etiqueta_original_invalida_o_vacia": 1}
    assert m["por_etiqueta_original"] == {"NO_DESEADO_SEGUN_FUENTE": 1}
    derivado = (tmp_path / "meajor" / "derivado" / "meajor_v2.jsonl").read_text(encoding="utf-8")
    assert "persona@ejemplo.invalid" not in derivado  # remitente no se copia


def test_eurepoc_un_registro_por_incidente(tmp_path):
    campos = list(eurepoc.COLUMNAS_MINIMAS)
    base = {c: "" for c in campos}
    filas = [{**base, "incident_id": "1", "name": "N1", "description": "Ataque a un ministerio", "incident_type": "Data theft"},
             {**base, "incident_id": "1", "name": "N1", "description": "Ataque a un ministerio", "incident_type": "Data theft"},
             {**base, "incident_id": "2", "name": "N2", "description": "", "incident_type": "Disruption"},
             {**base, "incident_id": "3", "name": "N3", "description": "Ransomware en hospital", "incident_type": "Disruption;Ransomware"}]
    _csv(tmp_path / "eurepoc" / "crudo" / eurepoc.ARCHIVO, filas, campos)
    _obtencion(tmp_path, "eurepoc", [eurepoc.ARCHIVO], licencia="CC BY-NC 4.0 (uso NO comercial)")
    m = eurepoc.importar(tmp_path)
    assert m["importados"] == 2 and m["excluidos_por_motivo"]["incident_id_repetido"] == 1 and m["excluidos_por_motivo"]["sin_descripcion"] == 1
    assert "NO comercial" in m["licencia"] and m["tipos_incidente_individuales"]["Disruption"] == 1


def _zip(ruta, miembros):
    with zipfile.ZipFile(ruta, "w", zipfile.ZIP_DEFLATED) as z:
        for n, t in miembros.items():
            z.writestr(n, t)


def test_ait_zip_inseguro_se_rechaza(tmp_path):
    _zip(tmp_path / "malo.zip", {"../fuera.json": "x"})
    with pytest.raises(ValueError, match="inseguro"):
        ait_ads.abrir_zip_seguro(tmp_path / "malo.zip")
    _zip(tmp_path / "bomba.zip", {"a_wazuh.json": "0" * 5_000_000})
    with pytest.raises(ValueError, match="razon de compresion"):
        ait_ads.abrir_zip_seguro(tmp_path / "bomba.zip")


def test_ait_ventanas_invalidas_y_etiquetado(tmp_path):
    v = [(10.0, 20.0, "scan"), (30.0, 40.0, "exfil")]
    assert ait_ads.etiqueta(15, v) == "scan" and ait_ads.etiqueta(25, v) == ait_ads.SIN_VENTANA
    assert ait_ads.cuotas({"a": 90, "b": 10, "c": 1}, 10) == {"a": 8, "b": 1, "c": 1}  # proporcional (piso) con minimo 1
    (tmp_path / "l.csv").write_text("scenario,attack,start,end\nalfa,scan,20,10\n", encoding="utf-8")
    with pytest.raises(ValueError, match="fin anterior"):
        ait_ads.leer_ventanas(tmp_path / "l.csv")
    (tmp_path / "m.csv").write_text("escenario,inicio\nalfa,1\n", encoding="utf-8")
    with pytest.raises(ValueError, match="sin columnas"):
        ait_ads.leer_ventanas(tmp_path / "m.csv")


def _alerta(i, ts, regla="5710"):
    return json.dumps({"id": f"id{i}", "@timestamp": ts, "rule": {"id": regla, "level": 5, "description": "sshd: intento fallido", "groups": ["sshd"]},
                       "agent": {"name": "srv"}, "location": "/var/log/auth.log", "decoder": {"name": "sshd"}, "full_log": f"linea {i}"})


def test_ait_importacion_muestra_reproducible_y_lineas_malformadas(tmp_path):
    lineas = [_alerta(i, f"2022-01-21T00:00:{i:02d}.000000Z") for i in range(20)] + ["{no es json"]
    d = tmp_path / "ait_ads" / "crudo"
    d.mkdir(parents=True)
    _zip(d / "ait_ads.zip", {"alfa_wazuh.json": "\n".join(lineas) + "\n", "alfa_aminer.json": "{}\n"})
    t0 = 1642723200.0  # 2022-01-21T00:00:00Z
    (d / "labels.csv").write_text(f"scenario,attack,start,end\nalfa,scan,{t0},{t0 + 9}\n", encoding="utf-8")
    _obtencion(tmp_path, "ait_ads", ["ait_ads.zip", "labels.csv"])
    m = ait_ads.importar(tmp_path, n_muestra=6, semilla=1)
    assert m["conteo_fuente"] == 20 and m["excluidos_por_motivo"] == {"alerta_malformada": 1}
    assert m["alertas_por_etiqueta_de_ventana"] == {"scan": 10, ait_ads.SIN_VENTANA: 10} and m["importados"] == 6
    assert m["tipo_ejemplo"] == {"SIMULADO_LABORATORIO": 6} and m["grupos"] == 1
    assert ait_ads.importar(tmp_path, n_muestra=6, semilla=1)["sha256_derivado_jsonl"] == m["sha256_derivado_jsonl"]


def test_vcdb_ampliado_no_altera_el_test_sellado_y_sin_fuga():
    filas = [{"id_ejemplo": i, "texto": t, "grupo_escenario": g, "etiqueta": ""} for i, t, g in [
        ("P1", "ransomware hit the hospital network servers encrypted", "I:1"), ("N1", "ransomware hit the hospital network servers encrypted again", "I:2"),
        ("P2", "employee emailed spreadsheet to wrong recipient", "I:3"), ("N2", "phishing email stole credentials of bank staff", "I:4"),
        ("N3", "laptop stolen from car parking lot", "I:5"), ("N4", "misconfigured database exposed customer records online", "I:6")]]
    ref = {f["id_ejemplo"]: {"estrato_muestreo": "Hacking"} for f in filas}
    part = vcdb_ampliado.particionar(filas, ref, {"P1": "test", "P2": "train"})
    assert part["ids"]["test_piloto_sellado"] == ["P1"] and "N1" in part["excluidos_por_vinculo_con_test_sellado"]
    assert not part["fuga_detectada"] and "P2" in part["ids"]["train"]
    todos = [i for ids in part["ids"].values() for i in ids]
    assert len(todos) == len(set(todos)) == 5


def test_cruce_detecta_pares_y_exactos():
    a = {"v1": "ransomware attack on city hall systems", "v2": "lost laptop"}
    b = {"e1": "ransomware attack on city hall systems in march", "e2": "election interference"}
    pares = cruce.similares_entre(a, b, 0.5)
    assert pares and pares[0][:2] == ("v1", "e1")
    assert cruce.exactos({"x": "Hola Mundo"}, {"y": "hola  mundo"}) == [("x", "y")]


def test_tarea_independiente_declara_sus_etiquetas(tmp_path):
    _spa(tmp_path, [_fila_spa("a"), _fila_spa("b", lab="0", body="otro texto")])
    spaphish.importar(tmp_path)
    r = tarea.exportar("spaphish", tmp_path)
    cfg = json.loads((tmp_path / "experimentos" / "spaphish" / "config.json").read_text(encoding="utf-8"))
    assert r["filas"] == 2 and cfg["categorias"] == ["LEGITIMO_SEGUN_FUENTE", "PHISHING_SEGUN_FUENTE"] and cfg["sha256_dataset"] == r["sha256"]
    with open(r["dataset"], encoding="utf-8", newline="") as f:
        filas = list(csv.DictReader(f))
    assert validar_filas_v2(filas, categorias=cfg["categorias"]) == []
    assert validar_filas_v2(filas)  # con la taxonomia v2 por defecto se rechaza: no se mezclan


def _ficha(ids, ev, valor):
    return [{"orden": n, "fase": "PRINCIPAL", "id": i, "texto": "", "evaluador": ev, "etiqueta": valor(i), "estado": "CATEGORIA_CONOCIDA",
             "confianza": "ALTA", "comentario": "", "fecha": "2026-11-11"} for n, i in enumerate(ids, 1)]


def test_lote_adjudicacion_y_consolidacion(tmp_path):
    ids = [f"V{i}" for i in range(12)]
    corpus = tmp_path / "c.jsonl"
    corpus.write_text("".join(json.dumps({"id_ejemplo": i, "texto": f"texto {i}", "fuente": "REPORTE_PUBLICO", "tipo_ejemplo": "PUBLICO",
                                          "procedencia": "VCDB", "grupo_escenario": f"I:{i}"}) + "\n" for i in ids), encoding="utf-8")
    (tmp_path / "p.json").write_text(json.dumps({"ids": {"train": ids[:6], "val": ids[6:8], "test_nuevo": ids[8:11], "test_piloto_sellado": ids[11:]}}),
                                     encoding="utf-8")
    _csv(tmp_path / "v.csv", [{"id_ejemplo": i, "estrato_muestreo": "Hacking" if n % 2 else "Error"} for n, i in enumerate(ids)], ["id_ejemplo", "estrato_muestreo"])
    m = anotacion.preparar_lote(corpus, tmp_path / "p.json", tmp_path / "v.csv", tmp_path / "lote", "L1", 4, 2, excluir={"V0"})
    assert m["casos_por_fase"] == {"PRINCIPAL": 4, "SELLADO_TEST": 2}
    ficha = list(csv.DictReader(open(tmp_path / "lote" / "ficha_L1_A.csv", encoding="utf-8")))
    elegidos = {f["id"] for f in ficha}
    assert "V0" not in elegidos and "V11" not in elegidos and all(f["etiqueta"] == "" for f in ficha)  # sin sugerencias ni test sellado
    sel = sorted(elegidos)
    fa = _ficha(sel, "A", lambda i: "MALWARE")
    fb = _ficha(sel, "B", lambda i: "PHISHING" if i == sel[0] else "MALWARE")
    assert anotacion.preparar_adjudicacion(fa, fb, tmp_path / "adj.csv") == 1
    adj = list(csv.DictReader(open(tmp_path / "adj.csv", encoding="utf-8")))
    with pytest.raises(ValueError, match="sin adjudicacion"):
        anotacion.consolidar(fa, fb, adj, corpus, tmp_path / "final.csv")
    adj[0].update({"estado_final": "CATEGORIA_CONOCIDA", "etiqueta_final": "PHISHING", "adjudicador": "Tercera persona", "motivo": "adjunto con enlace"})
    r = anotacion.consolidar(fa, fb, adj, corpus, tmp_path / "final.csv")
    assert r["casos"] == 6 and r["adjudicados"] == 1


def test_consolidar_conserva_el_test_sellado(tmp_path):
    ids = ["S1", "S2", "P1", "P2", "P3", "P4"]
    corpus = tmp_path / "c.jsonl"
    corpus.write_text("".join(json.dumps({"id_ejemplo": i, "texto": f"caso distinto numero {n} sobre tema {i}", "fuente": "REPORTE_PUBLICO",
                                          "tipo_ejemplo": "PUBLICO", "procedencia": "VCDB", "grupo_escenario": f"I:{i}"}) + "\n" for n, i in enumerate(ids)),
                      encoding="utf-8")
    fa, fb = _ficha(ids, "A", lambda i: "MALWARE"), _ficha(ids, "B", lambda i: "MALWARE")
    for f in fa + fb:
        if f["id"].startswith("S"):
            f["fase"] = "SELLADO_TEST"
    r = anotacion.consolidar(fa, fb, [], corpus, tmp_path / "final.csv")
    p = json.loads((tmp_path / "final.particiones.json").read_text(encoding="utf-8"))
    assert r["test_sellado"] == 2 and p["ids"]["test"] == ["S1", "S2"] and not set(p["ids"]["train"] + p["ids"]["val"]) & {"S1", "S2"}


def test_cuotas_exactas_y_cobertura_de_estratos():
    import random
    sel = anotacion._cuotas_estrato({"Error": [f"e{i}" for i in range(50)], "Hacking": [f"h{i}" for i in range(50)], "Misuse": ["m0"]}, 3, random.Random(1))
    assert len(sel) == 3 and "m0" in sel  # el estrato raro no se pierde
    assert len(anotacion._cuotas_estrato({"a": list("abcdefghij"), "b": list("klmno")}, 7, random.Random(1))) == 7
    with pytest.raises(ValueError):
        anotacion._cuotas_estrato({"a": ["1"], "b": ["2"], "c": ["3"]}, 2, random.Random(1))


def test_letras_de_corpus_unicas_por_importador():
    from incidesec_ia.esquema import CORPUS
    usadas = {"spaphish": "B", "meajor": "C", "ait_ads": "D", "eurepoc": "A"}
    assert set(usadas.values()) <= set(CORPUS) and "E" in CORPUS  # E = laboratorio propio, distinto de MeAJOR


def test_redaccion_de_contactos_en_meajor():
    t, n = comun.redactar_contactos("escriba a juan.perez@empresa.example o visite https://malo.invalid/login y www.x.invalid")
    assert n == 3 and "@" not in t and "https" not in t and "<URL>" in t and "<CORREO>" in t


def test_ruta_publica_oculta_el_usuario():
    from pathlib import Path
    assert comun.ruta_publica(Path.home() / "AppData" / "Local" / "IncideSec" / "x").startswith("%LOCALAPPDATA%")


def test_ait_linea_demasiado_larga_y_utc(tmp_path, monkeypatch):
    import io
    monkeypatch.setattr(ait_ads, "MAX_LINEA", 50)
    lineas = list(ait_ads._lineas(io.BytesIO(b"corta\n" + b"x" * 200 + b"\nfinal\n")))
    assert lineas == ["corta\n", None, "final\n"]
    assert ait_ads._ts("2022-01-21T00:00:00") == ait_ads._ts("2022-01-21T00:00:00Z")


def test_vcdb_conflicto_mantiene_el_sellado_en_su_etiqueta():
    filas = [{"id_ejemplo": i, "texto": t, "grupo_escenario": "G", "etiqueta": ""} for i, t in [("P1", "uno dos tres"), ("P2", "cuatro cinco seis")]]
    part = vcdb_ampliado.particionar(filas, {f["id_ejemplo"]: {"estrato_muestreo": "Error"} for f in filas}, {"P1": "test", "P2": "train"})
    assert part["grupos_en_conflicto"] == 1 and part["ids"]["test_piloto_sellado"] == ["P1"]


def test_archivo_debe_coincidir_con_el_hash_publicado(tmp_path, monkeypatch):
    _spa(tmp_path, [_fila_spa("a")])
    publicado = {"archivos": [{"nombre": spaphish.ARCHIVO, "url": "u", "sha256": "0" * 64}]}
    monkeypatch.setitem(descarga.FUENTES, "spaphish", publicado)
    with pytest.raises(ValueError, match="publicado"):
        spaphish.importar(tmp_path)  # obtencion.json coherente con el crudo, pero distinto de lo publicado
