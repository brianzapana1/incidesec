"""Construye un piloto AUDITABLE desde un clon fijado de VCDB (CC BY-SA 4.0). NO asigna etiquetas IncideSec.

Uso: python -m incidesec_ia.vcdb_piloto construir --repo <clon> --obtencion <obtencion.json> --salida <dir>
     python -m incidesec_ia.vcdb_piloto particionar --piloto <dir>
El texto se conserva ORIGINAL (ingles, sin traducir). Las etiquetas VERIS van en un archivo aparte
(veris_referencia.csv) para no anclar a quien anota; nunca se convierten solas a categorias IncideSec."""
from __future__ import annotations

import argparse
import csv
import json
import random
import re
from collections import Counter, defaultdict
from pathlib import Path

from .esquema import exigir_valido
from .importar import escribir_jsonl, leer_filas, sha256_archivo
from .limpieza import agrupar_relacionados, normalizar
from .particion import clases_ausentes, dividir, verificar_fuga

SEMILLA = 42
N_OBJETIVO = 200
LONG_MIN, LONG_MAX = 200, 2500
RATIO_STOPWORDS_MIN = 0.25  # fraccion de tokens que son palabras funcionales del ingles
RATIO_ASCII_MIN = 0.97
CATEGORIAS_ACCION = ("Hacking", "Malware", "Social", "Misuse", "Error", "Physical", "Environmental", "Unknown")
STOP_EN = frozenset("the of and to a in is was that for with on by as at from it an be were been this which his her their has had have are or not but its after into than also other".split())

PATRONES_PII = {
    "correo": re.compile(r"[\w.+-]+@[\w-]+\.[\w.-]+"),
    "telefono": re.compile(r"(?<!\d)(?:\+?\d{1,2}[\s.-])?\(?\d{3}\)?[\s.-]\d{3}[\s.-]\d{4}(?!\d)"),
    "ssn": re.compile(r"(?<!\d)\d{3}-\d{2}-\d{4}(?!\d)"),
    "digitos_largos": re.compile(r"(?<!\d)\d{13,19}(?!\d)"),
    "ipv4": re.compile(r"(?<!\d)(?:\d{1,3}\.){3}\d{1,3}(?!\d)"),
    "persona_con_titulo": re.compile(r"\b(?:Dr|Mr|Mrs|Ms|Miss)\.?\s+[A-Z][a-z]+"),  # nombres sin titulo no se detectan
    "texto_corrupto": re.compile("�"),
}


def acciones_veris(j) -> list[str]:
    return sorted(k.capitalize() for k in (j.get("action") or {}) if k.capitalize() in CATEGORIAS_ACCION)


def es_ingles(t: str) -> bool:
    letras = [c for c in t if c.isalpha()]
    toks = re.findall(r"[a-z']+", t.casefold())
    if not letras or not toks:
        return False
    ascii_r = sum(c.isascii() for c in letras) / len(letras)
    return ascii_r >= RATIO_ASCII_MIN and sum(w in STOP_EN for w in toks) / len(toks) >= RATIO_STOPWORDS_MIN


def pii_evidente(t: str) -> list[str]:
    return [n for n, p in PATRONES_PII.items() if p.search(t)]


def evaluar_registro(j) -> str | None:
    """Devuelve el motivo de exclusion o None si cumple todos los criterios."""
    s = j.get("summary")
    if not isinstance(s, str) or not s.strip():
        return "sin_summary"
    if not LONG_MIN <= len(s) <= LONG_MAX:
        return "longitud_fuera_de_rango"
    if "encoded by ai" in str((j.get("plus") or {}).get("analyst_notes", "")).casefold():
        return "codificado_por_ia"
    if not es_ingles(s):
        return "no_ingles_verificable"
    if pii_evidente(s):
        return "pii_evidente"
    return None


def estrato(j) -> str:
    a = acciones_veris(j)
    return "Multiple" if len(a) > 1 else (a[0] if a else "Unknown")


def _grupo_declarado(j) -> str:
    v = normalizar(str((j.get("victim") or {}).get("victim_id", "")))
    return f"V:{v}" if v and v not in {"unknown", "n/a", "na", "none"} else f"I:{j['incident_id']}"


def construir(repo, obtencion, salida, n=N_OBJETIVO, semilla=SEMILLA) -> dict:
    repo, salida = Path(repo), Path(salida)
    ob = json.loads(Path(obtencion).read_text(encoding="utf-8"))
    carpeta = repo / "data" / "json" / "validated"
    excl, cand, vistos = Counter(), [], {}
    archivos = sorted(carpeta.glob("*.json"))
    for ruta in archivos:
        try:
            j = json.loads(ruta.read_text(encoding="utf-8"))
        except ValueError:
            excl["json_invalido"] += 1
            continue
        if not isinstance(j, dict) or not j.get("incident_id"):
            excl["sin_incident_id"] += 1
            continue
        m = evaluar_registro(j)
        if m is None:
            clave = normalizar(j["summary"])
            if clave in vistos:
                m = "duplicado_exacto"
            else:
                vistos[clave] = j["incident_id"]
        if m:
            excl[m] += 1
        else:
            cand.append((ruta, j))
    # Muestreo estratificado por categoria de accion VERIS (solo para cobertura; NO es etiqueta IncideSec).
    por_estrato = defaultdict(list)
    for ruta, j in sorted(cand, key=lambda x: x[1]["incident_id"]):
        por_estrato[estrato(j)].append((ruta, j))
    rng = random.Random(semilla)
    for k in sorted(por_estrato):
        rng.shuffle(por_estrato[k])
    elegidos, colas = [], {k: list(v) for k, v in sorted(por_estrato.items())}
    while len(elegidos) < n and any(colas.values()):
        for k in sorted(colas):
            if colas[k] and len(elegidos) < n:
                elegidos.append(colas[k].pop())
    elegidos.sort(key=lambda x: x[1]["incident_id"])

    filas, ref = [], []
    for ruta, j in elegidos:
        sha = sha256_archivo(ruta)
        iid = j["incident_id"]
        v = j.get("victim") or {}
        filas.append({
            "id_ejemplo": f"VCDB-{ruta.stem}", "texto": j["summary"], "etiqueta": "", "fuente": "REPORTE_PUBLICO",
            "tipo_ejemplo": "PUBLICO",
            "procedencia": f"VCDB {ob['commit'][:12]} data/json/validated/{ruta.name} (CC BY-SA 4.0)",
            "grupo_escenario": _grupo_declarado(j),
            "incident_id": iid,
            "url_origen": f"https://github.com/vz-risk/VCDB/blob/{ob['commit']}/data/json/validated/{ruta.name}",
            "commit": ob["commit"], "fecha_obtencion_utc": ob["fecha_obtencion_utc"], "sha256_json": sha,
            "archivo_json": ruta.name,
            "idioma": "en", "texto_traducido": "NO",
        })
        ref.append({
            "id_ejemplo": f"VCDB-{ruta.stem}", "acciones_veris": "|".join(acciones_veris(j)), "estrato_muestreo": estrato(j),
            "anio_incidente": (j.get("timeline") or {}).get("incident", {}).get("year", ""),
            "pais_victima": "|".join(v.get("country", []) or []), "industria_naics": v.get("industry", ""),
            "security_incident": j.get("security_incident", ""), "schema_version": j.get("schema_version", ""),
        })
    exigir_valido(filas, permitir_sin_etiqueta=True)
    salida.mkdir(parents=True, exist_ok=True)
    escribir_jsonl(filas, salida / "vcdb_piloto.jsonl")
    for nombre, datos in (("vcdb_piloto.csv", filas), ("veris_referencia.csv", ref)):
        with open(salida / nombre, "w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(datos[0]))
            w.writeheader()
            w.writerows(datos)
    grupos = agrupar_relacionados(filas)
    tam = Counter(grupos.values())
    man = {
        "fuente": "VERIS Community Database (VCDB)", "licencia": ob["licencia"], "url": ob["url"], "commit": ob["commit"],
        "fecha_commit": ob["fecha_commit"], "fecha_obtencion_utc": ob["fecha_obtencion_utc"], "metodo": ob["metodo"],
        "sha256_LICENSE_txt": ob["sha256_LICENSE_txt"],
        "semilla": semilla, "n_objetivo": n, "n_piloto": len(filas),
        "criterios": {"carpeta": "data/json/validated", "longitud_summary": [LONG_MIN, LONG_MAX],
                      "ingles": f"heuristica: >={RATIO_ASCII_MIN} letras ASCII y >={RATIO_STOPWORDS_MIN} tokens palabras funcionales EN (no verificado por persona)",
                      "pii": sorted(PATRONES_PII), "excluye_codificado_por_ia": True, "duplicados": "texto normalizado (NFKC, casefold, espacios)",
                      "muestreo": "round-robin entre estratos de accion VERIS con barajado por semilla; NO representa la distribucion de VCDB"},
        "archivos_validated_totales": len(archivos), "candidatos_tras_filtros": len(cand), "exclusiones": dict(excl),
        "por_estrato_muestreo": dict(Counter(r["estrato_muestreo"] for r in ref)),
        "grupos_efectivos": len(tam), "grupos_con_mas_de_un_caso": sum(1 for c in tam.values() if c > 1),
        "sha256_vcdb_piloto_jsonl": sha256_archivo(salida / "vcdb_piloto.jsonl"),
        "sha256_vcdb_piloto_csv": sha256_archivo(salida / "vcdb_piloto.csv"),
        "sha256_veris_referencia_csv": sha256_archivo(salida / "veris_referencia.csv"),
        "incident_id_repetidos_en_piloto": len(filas) - len({f["incident_id"] for f in filas}),
        "sha256_json_fuente": {f["id_ejemplo"]: f["sha256_json"] for f in filas},
        "etiquetas_incidesec": "VACIAS: pendientes de anotacion humana independiente (2 evaluadores)",
    }
    (salida / "manifiesto_vcdb_piloto.json").write_text(json.dumps(man, indent=2, ensure_ascii=False), encoding="utf-8")
    return man


def particionar(piloto, semilla=SEMILLA) -> dict:
    """Particion por GRUPOS (sin fuga). Sin etiquetas humanas se estratifica por el estrato VERIS como
    PROXY solo para repartir; es una asignacion provisional que debe rehacerse con las etiquetas aprobadas."""
    piloto = Path(piloto)
    filas = leer_filas(piloto / "vcdb_piloto.jsonl")
    ref = {r["id_ejemplo"]: r for r in leer_filas(piloto / "veris_referencia.csv")}
    grupos = agrupar_relacionados(filas)
    proxy = [{**f, "etiqueta": ref[f["id_ejemplo"]]["estrato_muestreo"]} for f in filas]
    parts = dividir(proxy, grupos, semilla)
    fuga = verificar_fuga(parts, grupos)
    informe = {"semilla": semilla, "provisional": True, "estratificado_por": "estrato VERIS (proxy, no etiqueta IncideSec)",
               "tamanos": {p: len(v) for p, v in parts.items()}, "fuga": fuga,
               "ids": {p: [f["id_ejemplo"] for f in v] for p, v in parts.items()}}
    informe["fuga_detectada"] = bool(fuga["grupos_en_varias_particiones"] or fuga["textos_duplicados_entre_particiones"])
    informe["estratos_ausentes_por_particion"] = clases_ausentes(parts)
    (piloto / "particiones_provisionales.json").write_text(json.dumps(informe, indent=2), encoding="utf-8")
    return informe


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    sp = p.add_subparsers(dest="cmd", required=True)
    c = sp.add_parser("construir")
    c.add_argument("--repo", required=True)
    c.add_argument("--obtencion", required=True)
    c.add_argument("--salida", required=True)
    c.add_argument("--n", type=int, default=N_OBJETIVO)
    q = sp.add_parser("particionar")
    q.add_argument("--piloto", required=True)
    a = p.parse_args(argv)
    if a.cmd == "construir":
        m = construir(a.repo, a.obtencion, a.salida, a.n)
        print(f"OK n={m['n_piloto']} candidatos={m['candidatos_tras_filtros']} exclusiones={m['exclusiones']}")
    else:
        i = particionar(a.piloto)
        print(f"OK tamanos={i['tamanos']} fuga_detectada={i['fuga_detectada']}")


if __name__ == "__main__":
    main()
