"""Corpus AMPLIADO de correo (LEGITIMO / SPAM / PHISHING) con etiquetas DE LAS FUENTES PUBLICAS, para entrenar TF-IDF + LinearSVC con `incidesec_ia.experimento`.

  python preparar_corpus_ampliado.py --salida <carpeta_fuera_del_repo> --datos <datos-ia> [--corpus-210 corpus.csv] [--tope 500] [--azar 42]

Fuentes (todas CC BY 4.0; se leen como TEXTO, nunca se ejecutan adjuntos ni enlaces):
  SpaPhish v5 (es)                  PHISHING_SEGUN_FUENTE -> PHISHING, LEGITIMO_SEGUN_FUENTE -> LEGITIMO
  SpearPhishMX v1 (es)              etiqueta=1 (spear-phishing) -> PHISHING; etiqueta=0 (legitimo segun los autores) -> LEGITIMO. La definicion publicada de la etiqueta es solo
                                    «1 = spear-phishing, 0 = legitimo», sin describir el origen de los legitimos; publicidad, lenguaje comercial o urgencia no demuestran por si solos
                                    que un correo sea ilegitimo, asi que se respeta la etiqueta de los autores y se declara la incertidumbre. Aporta AMBAS clases en espanol desde
                                    una misma fuente (permite medir dentro de la fuente).
  Phishing Email Curated Datasets, Nazario (en)  todo es phishing -> PHISHING.
  Nigerian_Fraud (en)               estafa de adelanto de pago. Solo se incluyen los mensajes que cumplen la definicion de PHISHING del proyecto (engano por suplantacion o pretexto para
                                    obtener datos o pagos): longitud >= 200, un marcador de pretexto/identidad Y una peticion de datos, contacto o pago (`cumple_definicion_phishing`).
                                    Los demas se excluyen y se cuentan en el manifiesto. Es una regla auditable, NO una revision humana.
  MeAJOR v2.0 (en/es; TREC 2005-07) DESEADO -> LEGITIMO, NO_DESEADO -> SPAM, mensajes de un unico idioma `en` o `es` (el espanol aporta 308 SPAM y 22 LEGITIMO; el idioma lo
                                    detecto la fuente, no IncideSec).
Limitaciones que el informe repite: el SPAM en espanol es una sola fuente pequena (308, TREC 2005-07); LEGITIMO/SPAM son de 2005-2007; cada clase esta ligada a una fuente (riesgo de aprender la fuente, no el
concepto): por eso se normalizan los artefactos de cada fuente (URL desactivadas, marcadores de anonimizacion) y se evalua tambien por fuente. Las etiquetas son DE LOS AUTORES de
cada fuente, no de IncideSec ni de dos revisores: un modelo entrenado aqui permanece BORRADOR.
Se excluyen mensajes que ya estan en `corpus.csv` (los 210 del dataset asistido, incluido su test sellado) por texto normalizado, para no contaminar la evaluacion externa.
Salida: dataset_ampliado.csv (columnas del esquema + estado/corpus), manifiesto_ampliado.json (SHA-256, conteos, exclusiones), config.json. Todo FUERA del repositorio.
"""
from __future__ import annotations

import argparse
import ast
import csv
import hashlib
import json
import random
import re
import sys
from collections import Counter
from email.header import decode_header, make_header
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.limpieza import deduplicar, normalizar  # noqa: E402

csv.field_size_limit(10**9)
MAX_CHARS = 4000
RE_URL = re.compile(r"(?i)\b(?:hxxps?|https?|ftp)://[^\s<>\]\"')]+|\bwww[.\[]+[^\s<>\]\"')]+")
RE_URL_DEF = re.compile(r"(?i)\[?(?:hxxps?|https?)\[?:?\]?//[^\s]*")
RE_EMAIL = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
RE_MARC = re.compile(r"<(EMAIL|TELEFONO|RFC|CLABE|[A-Z_]{3,15})>")


def limpiar(t: str) -> str:
    t = (t or "").replace("\xa0", " ").replace("‌", "").replace("​", "")
    t = RE_URL_DEF.sub("[URL]", t)
    t = RE_URL.sub("[URL]", t)
    t = RE_EMAIL.sub("[EMAIL]", t)
    t = RE_MARC.sub(lambda m: "[EMAIL]" if m.group(1) == "EMAIL" else "[DATO]", t)
    t = re.sub(r"[ \t]+", " ", t)
    t = re.sub(r"\n{3,}", "\n\n", t).strip()
    return t[:MAX_CHARS]


RE_PRETEXTO = re.compile(r"\b(barrister|attorney|next of kin|late (husband|father|client|mr|dr)|inherit\w*|beneficiar\w*|bank (manager|director)|foreign partner|on behalf of|"
                         r"diplomat|minister|prince|estate|security company|deposit)\b", re.I)
RE_PETICION = re.compile(r"\b(reply|contact me|send (me|us|your)|provide|forward|your (full )?name|bank account|account number|telephone|phone number|(telephone|fax|phone) (no|number)|"
                         r"address|percent|\d+ ?%|share)\b", re.I)


def cumple_definicion_phishing(texto: str) -> bool:
    """Regla auditable para Nigerian_Fraud: pretexto de identidad + peticion de datos/contacto/pago + cuerpo suficiente. NO es una revision humana."""
    return len(texto) >= 200 and bool(RE_PRETEXTO.search(texto)) and bool(RE_PETICION.search(texto))


def asunto_mime(s: str) -> str:
    try:
        return str(make_header(decode_header(s or "")))
    except Exception:  # asunto mal codificado: se conserva tal cual
        return s or ""


def _jsonl(ruta):
    with open(ruta, encoding="utf-8") as fh:
        for linea in fh:
            yield json.loads(linea)


def _meta(r):
    m = r.get("metadatos")
    if isinstance(m, str):
        try:
            return ast.literal_eval(m)
        except Exception:
            return {}
    return m or {}


def cargar(datos: Path):
    """Devuelve lista de dicts: origen, id_original, texto, etiqueta, idioma, procedencia."""
    out = []
    for r in _jsonl(datos / "spaphish/derivado/spaphish_v5.jsonl"):
        et = {"PHISHING_SEGUN_FUENTE": "PHISHING", "LEGITIMO_SEGUN_FUENTE": "LEGITIMO"}.get(r["etiqueta_original"])
        if et:
            out.append(dict(origen="SPAPHISH", oid=r["id_ejemplo"], texto=r["texto"], etiqueta=et, idioma="es", prov="SpaPhish v5 doi:10.17632/hz2d6gz7pc.5 (CC BY 4.0)"))
    for r in _jsonl(datos / "meajor/derivado/meajor_v2.jsonl"):
        if r["idioma"] not in ("en", "es"):
            continue
        et = {"DESEADO_SEGUN_FUENTE": "LEGITIMO", "NO_DESEADO_SEGUN_FUENTE": "SPAM"}.get(r["etiqueta_original"])
        if et:
            out.append(dict(origen="MEAJOR" if r["idioma"] == "en" else "MEAJOR_ES", oid=r["id_ejemplo"], texto=r["texto"], etiqueta=et, idioma=r["idioma"],
                            prov="MeAJOR v2.0 doi:10.5281/zenodo.18471483 (CC BY 4.0)"))
    with open(datos / "spearphishmx_v1/SpearPhishMX_dataset_publico.csv", encoding="utf-8", newline="") as fh:
        for r in csv.DictReader(fh, delimiter=";"):
            if r["etiqueta"] in ("0", "1"):
                out.append(dict(origen="SPEARPHISHMX", oid=r["hash"], texto=(r["asunto"] or "") + "\n\n" + (r["cuerpo_sanitizado"] or ""),
                                etiqueta="PHISHING" if r["etiqueta"] == "1" else "LEGITIMO", idioma="es", prov="SpearPhishMX v1 doi:10.17632/h4bxjk84jb.1 (CC BY 4.0)"))
    with open(datos / "phishing_curated_8339691/Nazario.csv", encoding="utf-8", newline="", errors="replace") as fh:
        for i, r in enumerate(csv.DictReader(fh)):
            out.append(dict(origen="NAZARIO", oid=f"NAZ-{i}", texto=asunto_mime(r["subject"]) + "\n\n" + (r["body"] or ""), etiqueta="PHISHING", idioma="en",
                            prov="Phishing Email Curated Datasets (Nazario) doi:10.5281/zenodo.8339691 (CC BY 4.0)"))
    with open(datos / "phishing_curated_8339691/Nigerian_Fraud.csv", encoding="utf-8", newline="", errors="replace") as fh:
        for i, r in enumerate(csv.DictReader(fh)):
            cuerpo = (r["body"] or "")
            out.append(dict(origen="NIGERIAN" if cumple_definicion_phishing(cuerpo) else "NIGERIAN_EXCLUIDO", oid=f"NIG-{i}", texto=asunto_mime(r["subject"]) + "\n\n" + cuerpo,
                            etiqueta="PHISHING", idioma="en", prov="Phishing Email Curated Datasets (Nigerian_Fraud) doi:10.5281/zenodo.8339691 (CC BY 4.0)"))
    return out


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--salida", required=True)
    p.add_argument("--datos", required=True, help="carpeta datos-ia (spaphish/, meajor/, spearphishmx_v1/, phishing_curated_8339691/)")
    p.add_argument("--corpus-210", help="corpus.csv del dataset asistido: sus textos se excluyen")
    p.add_argument("--tope", type=int, default=500, help="maximo de mensajes por (clase, idioma)")
    p.add_argument("--azar", type=int, default=42)
    p.add_argument("--cerrar-casi-duplicados", action="store_true", help="aplica la deduplicacion final (necesario por encima de 20.000 mensajes); sin ella la salida es la historica de v2")
    p.add_argument("--version", default="2", help="sufijo de version del modelo y de la tarea (nombre del experimento)")
    a = p.parse_args(argv)
    datos, salida = Path(a.datos), Path(a.salida)
    salida.mkdir(parents=True, exist_ok=True)
    rng = random.Random(a.azar)
    excl_210 = set()
    if a.corpus_210:
        with open(a.corpus_210, encoding="utf-8", newline="") as fh:
            excl_210 = {normalizar(limpiar(r["texto"])) for r in csv.DictReader(fh)}
    todo = cargar(datos)
    brutos = Counter((x["origen"], x["etiqueta"]) for x in todo)
    vistos, utiles, quitados = set(), [], Counter()
    rng.shuffle(todo)
    for x in todo:
        if x["origen"] == "NIGERIAN_EXCLUIDO":
            quitados["nigerian_no_cumple_definicion_phishing"] += 1
            continue
        t = limpiar(x["texto"])
        if len(t) < 40:
            quitados["demasiado_corto"] += 1
            continue
        n = normalizar(t)
        if n in excl_210:
            quitados["en_corpus_asistido_210"] += 1
            continue
        if n in vistos:
            quitados["duplicado_exacto"] += 1
            continue
        vistos.add(n)
        x["texto"] = t
        utiles.append(x)
    # tope por (clase, idioma) repartido a partes iguales entre las fuentes de esa celda
    celdas = {}
    for x in utiles:
        celdas.setdefault((x["etiqueta"], x["idioma"]), {}).setdefault(x["origen"], []).append(x)
    elegidos = []
    for (cl, idi), por_fuente in sorted(celdas.items()):
        cuota = max(1, a.tope // len(por_fuente))
        restante = a.tope
        for k, (fu, xs) in enumerate(sorted(por_fuente.items(), key=lambda kv: len(kv[1]))):  # primero las fuentes pequenas
            tomar = min(len(xs), max(cuota, restante // (len(por_fuente) - k)))
            elegidos += xs[:tomar]
            restante -= tomar
    elegidos.sort(key=lambda x: (x["etiqueta"], x["idioma"], x["origen"], x["oid"]))
    filas = []
    for i, x in enumerate(elegidos, 1):
        ide = f"A{i:05d}"
        filas.append({"id_ejemplo": ide, "texto": x["texto"], "etiqueta": x["etiqueta"], "fuente": "CORREO", "tipo_ejemplo": "PUBLICO",
                      "procedencia": f"ETIQUETA_DE_LA_FUENTE_NO_REVISADA_POR_INCIDESEC; origen={x['origen']}; idioma={x['idioma']}; {x['prov']}",
                      "grupo_escenario": f"{x['origen']}:{x['oid']}", "estado": "CATEGORIA_CONOCIDA", "corpus": "C" if x["origen"].startswith("MEAJOR") else "B"})  # B correo publico, C MeAJOR (esquema.CORPUS)
    # Casi duplicados con etiquetas DISTINTAS (la fuente se contradice): se descartan ambos; no se elige una etiqueta.
    _, inf_dup = deduplicar(filas)
    malos = {i for par in inf_dup["conflictos_etiqueta"] for i in par}
    quitados["conflicto_de_etiquetas_casi_duplicado"] += len(malos)
    filas = [f for f in filas if f["id_ejemplo"] not in malos]
    if a.cerrar_casi_duplicados:
        # Por encima de LIMITE_EXACTO la deduplicacion usa MinHash-LSH y el resultado depende de que filas se conservan: se repite hasta que el experimento (que vuelve a
        # deduplicar) no encuentre conflictos nuevos, y se entregan ya SIN casi duplicados (se cuentan aparte; no se cambian etiquetas).
        for _ in range(10):
            unicas, inf_dup = deduplicar(filas)
            malos = {i for par in inf_dup["conflictos_etiqueta"] for i in par}
            quitados["casi_duplicado_cerrado"] += len(filas) - len(unicas) - len(malos) if not malos else 0
            if not malos:
                filas = unicas
                break
            quitados["conflicto_de_etiquetas_casi_duplicado"] += len(malos)
            filas = [f for f in filas if f["id_ejemplo"] not in malos]
        else:
            raise SystemExit("no se pudo cerrar la deduplicacion")
    ruta = salida / "dataset_ampliado.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"])
        w.writeheader()
        w.writerows(filas)
    sha = hashlib.sha256(ruta.read_bytes()).hexdigest()
    man = {"archivo": ruta.name, "sha256_dataset": sha, "mensajes": len(filas), "semilla_muestreo": a.azar, "tope_por_clase_idioma": a.tope,
           "por_clase_idioma_fuente": {f"{k[0]}|{k[1]}|{k[2]}": v for k, v in sorted(Counter((f["etiqueta"], f["procedencia"].split("idioma=")[1][:2], f["grupo_escenario"].split(":")[0]) for f in filas).items())},
           "disponibles_antes_de_muestrear": {f"{k[0]}|{k[1]}": v for k, v in sorted(brutos.items())}, "descartados": dict(quitados),
           "no_usado": ["MeAJOR en idiomas distintos de en/es", "Nigerian_Fraud que no cumple la regla de pretexto+peticion"],
           "ausencias": ["SPAM en espanol de mas de una fuente", "LEGITIMO/SPAM posteriores a 2007"],
           "estado_etiquetas": "ETIQUETA_DE_LA_FUENTE_NO_REVISADA_POR_INCIDESEC", "apto_para_validar_un_modelo": False}
    (salida / "manifiesto_ampliado.json").write_text(json.dumps(man, indent=2, ensure_ascii=False), encoding="utf-8")
    cfg = {"nombre": f"multiclase-correo-ampliado-v{a.version}", "tarea": f"multiclase-correo-ampliado-v{a.version}", "categorias": ["LEGITIMO", "SPAM", "PHISHING"], "dataset": ruta.name,
           "sha256_dataset": sha, "semillas": [42, 7, 1234], "cv_pliegues": 5, "criterio_abstencion": {"riesgo_max": 0.02}, "bootstrap": 1000,
           "version_modelo": f"ampliado-multiclase-{a.version}",
           "aviso": "Criterios de aceptacion fijados ANTES de abrir el test: ver ia/datos/propio/CRITERIOS_ACEPTACION_AMPLIADO.md"}
    (salida / "config.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: man[k] for k in ("mensajes", "sha256_dataset", "por_clase_idioma_fuente", "descartados")}, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
