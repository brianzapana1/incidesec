"""Lotes de REVISION HUMANA de las senales Wazuh historicas de Laboratorio A (solo lectura, anonimizadas, fuera del repositorio).

  python preparar_lotes_wazuh.py <senales_crudo.csv> <carpeta_salida> [--azar 42] [--piloto 40] [--lote 100]

Entrada: exportacion de solo lectura (`\\copy ... TO ...`) de `senales` (fuente WAZUH, organizacion de laboratorio autorizada). Salida (NO versionar):
  piloto/hoja_R01.csv, piloto/hoja_R02.csv      mismas filas, ORDEN distinto, SIN prediccion de IA, SIN severidad, SIN estado del sistema ni familia propuesta (la familia solo va en claves_privadas.csv); columnas del revisor vacias
  piloto/resolucion_discrepancias.csv           plantilla para el arbitro
  lotes/lote_NN_hoja_R01.csv / _R02.csv         el resto, sin redundancia excesiva (maximo K representantes por regla+descripcion)
  claves_privadas.csv                           id_caso -> id de senal real (NO se entrega a los revisores)
  inventario.json                               conteos (sin textos)
Nunca rellena etiquetas. Las columnas de respuesta salen vacias. Anonimizacion: IPv4, correo, rutas de usuario, nombres de equipo (AGENTE_n)."""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
import re
from collections import Counter, defaultdict
from pathlib import Path

csv.field_size_limit(10**9)
ETIQUETAS = ("PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS", "VULNERABILIDAD_CONFIGURACION", "EVENTO_BENIGNO", "EVIDENCIA_INSUFICIENTE", "FUERA_DE_ALCANCE")
COLUMNAS_REVISOR = ["etiqueta", "confianza", "comentario", "evidencia_que_faltaria"]
ENTRADA = ["id_caso", "texto_alerta", "grupos_wazuh", "canal_evento"]
MAX_POR_COMBO = 2


def sin_formula(t: str) -> str:
    return "'" + t if t[:1] in ("=", "+", "-", "@", "\t", "\r") else t


def anonimizar(t: str, agentes: dict) -> str:
    for nombre, alias in agentes.items():
        t = t.replace(nombre, alias)
    t = re.sub(r"\b(?:\d{1,3}\.){3}\d{1,3}\b", "<IP>", t)
    t = re.sub(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+", "<CORREO>", t)
    t = re.sub(r"(?i)c:[\\/]+users[\\/]+[^\\/\s\"]+", "C:/Users/<USUARIO>", t)
    return t


def familia(regla: int, titulo: str) -> str:
    if 19000 <= regla <= 19999:
        return "SCA_CIS_CUMPLIMIENTO"
    if regla in (550, 551, 552, 553, 554, 594, 597, 750, 751, 752, 753, 754, 755, 756) or "Integrity" in titulo:
        return "INTEGRIDAD_ARCHIVOS_REGISTRO"
    if 62100 <= regla <= 62199 or "Defender" in titulo:
        return "WINDOWS_DEFENDER"
    if 500 <= regla <= 599:
        return "AGENTE_WAZUH"
    if 67000 <= regla <= 67099 or "logon" in titulo.lower() or "logged" in titulo.lower():
        return "AUTENTICACION_WINDOWS"
    return "OTROS_EVENTOS_WINDOWS"


def cargar(ruta: Path):
    filas = list(csv.DictReader(open(ruta, encoding="utf-8", newline="")))
    nombres = {}
    for r in filas:
        m = re.search(r"Agente: (\S+) \((.*?)\)", r["descripcion"] or "")
        if m and m.group(2) not in nombres:
            nombres[m.group(2)] = f"AGENTE_{len(nombres) + 1}"
    out = []
    for r in filas:
        m = re.match(r"Wazuh regla (\d+): (.*)", r["titulo"])
        regla = int(m.group(1)) if m else -1
        desc = m.group(2) if m else r["titulo"]
        texto = anonimizar((r["titulo"] or "") + "\n\n" + (r["descripcion"] or ""), nombres)
        ev = re.search(r"Evento Windows: (.*)", r["descripcion"] or "")
        out.append({"senal": r["id"], "regla": regla, "familia": familia(regla, r["titulo"]), "combo": (regla, desc), "texto": texto[:1500], "grupos": r["grupos"].replace('"', "").strip("[]"),
                    "canal": ev.group(1) if ev else "", "dia": r["fecha_evento"][:10], "estado_sistema": r["estado"]})
    return out, nombres


def asignar_piloto(items, n, rng):
    """Piloto diverso: cuotas por familia (minimo 3), una senal por regla distinta primero; nunca duplicados exactos de texto."""
    por_fam = defaultdict(list)
    for i in items:
        por_fam[i["familia"]].append(i)
    total = len(items)
    cuotas = {f: max(3, round(n * len(v) / total)) for f, v in por_fam.items()}
    while sum(cuotas.values()) > n:  # recorta la familia mayor
        f = max(cuotas, key=lambda k: cuotas[k])
        cuotas[f] -= 1
    elegidos, textos = [], set()
    for f, v in sorted(por_fam.items()):
        rng.shuffle(v)
        por_combo = defaultdict(list)
        for i in v:
            por_combo[i["combo"]].append(i)
        combos = list(por_combo)
        rng.shuffle(combos)
        n_f = 0
        for c in combos:
            if n_f >= cuotas[f]:
                break
            i = por_combo[c][0]
            if i["texto"] in textos:
                continue
            textos.add(i["texto"])
            elegidos.append(i)
            n_f += 1
    return elegidos, cuotas


def escribir_hoja(ruta, filas, orden_semilla, claves):
    r = random.Random(orden_semilla)
    f = list(filas)
    r.shuffle(f)
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=ENTRADA + COLUMNAS_REVISOR, lineterminator="\n")
        w.writeheader()
        for i in f:
            w.writerow({"id_caso": claves[i["senal"]], "texto_alerta": sin_formula(i["texto"]), "grupos_wazuh": i["grupos"], "canal_evento": i["canal"],
                        **{c: "" for c in COLUMNAS_REVISOR}})


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("crudo")
    ap.add_argument("salida")
    ap.add_argument("--azar", type=int, default=42)
    ap.add_argument("--piloto", type=int, default=40)
    ap.add_argument("--lote", type=int, default=100)
    a = ap.parse_args(argv)
    sal = Path(a.salida)
    (sal / "piloto").mkdir(parents=True, exist_ok=True)
    (sal / "lotes").mkdir(parents=True, exist_ok=True)
    items, agentes = cargar(Path(a.crudo))
    rng = random.Random(a.azar)
    # id de caso opaco y estable (hash con semilla): no revela orden ni id real
    claves = {i["senal"]: "WZ-" + hashlib.sha256(f"{a.azar}:{i['senal']}".encode()).hexdigest()[:8] for i in items}
    piloto, cuotas = asignar_piloto(items, a.piloto, rng)
    ids_p = {i["senal"] for i in piloto}
    # resto: maximo MAX_POR_COMBO representantes por (regla, descripcion), preferiblemente de dias distintos
    por_combo = defaultdict(list)
    for i in items:
        if i["senal"] not in ids_p:
            por_combo[i["combo"]].append(i)
    resto, omitidos = [], 0
    for c, v in sorted(por_combo.items()):
        rng.shuffle(v)
        vistos_dia, tomados = set(), []
        for i in v:
            if len(tomados) < MAX_POR_COMBO and (i["dia"] not in vistos_dia or len(tomados) == 0):
                tomados.append(i)
                vistos_dia.add(i["dia"])
        resto += tomados
        omitidos += len(v) - len(tomados)
    # el resto se reparte en lotes con familias mezcladas (evita fatiga por bloque homogeneo)
    rng.shuffle(resto)
    lotes = [resto[k:k + a.lote] for k in range(0, len(resto), a.lote)]
    escribir_hoja(sal / "piloto/hoja_R01.csv", piloto, 101, claves)
    escribir_hoja(sal / "piloto/hoja_R02.csv", piloto, 202, claves)
    with open(sal / "piloto/resolucion_discrepancias.csv", "w", encoding="utf-8", newline="") as fh:
        csv.writer(fh, lineterminator="\n").writerow(["id_caso", "etiqueta_R01", "etiqueta_R02", "etiqueta_arbitro", "motivo_del_arbitro", "excluir_por_ambiguedad(SI/NO)", "fecha"])
    for n, l in enumerate(lotes, 1):
        escribir_hoja(sal / f"lotes/lote_{n:02d}_hoja_R01.csv", l, 1000 + n, claves)
        escribir_hoja(sal / f"lotes/lote_{n:02d}_hoja_R02.csv", l, 2000 + n, claves)
    with open(sal / "claves_privadas.csv", "w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh, lineterminator="\n")
        w.writerow(["id_caso", "senal_id", "estado_sistema", "regla", "familia", "grupo"])
        for i in items:
            w.writerow([claves[i["senal"]], i["senal"], i["estado_sistema"], i["regla"], i["familia"], "piloto" if i["senal"] in ids_p else "lotes" if any(i in l for l in lotes) else "no_incluida_por_redundancia"])
    inv = {"senales_historicas": len(items), "reglas_distintas": len({i["regla"] for i in items}), "combos_regla_descripcion": len({i["combo"] for i in items}),
           "por_familia": dict(Counter(i["familia"] for i in items)), "agentes_anonimizados": len(agentes), "piloto": len(piloto), "cuotas_piloto": cuotas,
           "piloto_por_familia": dict(Counter(i["familia"] for i in piloto)), "resto_incluido_en_lotes": len(resto), "lotes": [len(l) for l in lotes],
           "omitidas_por_redundancia": omitidos, "max_representantes_por_combo": MAX_POR_COMBO, "semilla": a.azar,
           "advertencia": "El conjunto historico es casi todo cumplimiento CIS, integridad de registro y eventos del propio agente; contiene pocas alertas de ataque. No es representativo de incidentes."}
    (sal / "inventario.json").write_text(json.dumps(inv, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(inv, indent=1, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
