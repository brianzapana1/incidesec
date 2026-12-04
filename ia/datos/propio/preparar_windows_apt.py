"""Tareas EXPLORATORIAS con Windows-APT 2025 v4 (Mendeley b8fmtzvpy8, CC BY 4.0, 102 011 alertas Wazuh de laboratorio simulado).

  python preparar_windows_apt.py <datos-ia> [--azar 42]

Lee <datos-ia>/windows_apt/crudo/combined.csv (descarga verificada con `python -m incidesec_ia.corpus.descarga windows_apt`) y escribe, FUERA del repositorio,
tres experimentos compatibles con `python -m incidesec_ia.experimento ejecutar`:

  wapt-sysmon-tactica-agente   Sysmon EventID 1 (creacion de proceso). Etiqueta = tactica ATT&CK UNICA de la REGLA Wazuh que disparo (no humana, no del escenario).
  wapt-sysmon-tactica-tiempo   Mismos datos; particion cronologica (train antiguo, test reciente).
  wapt-prod-binaria-regla      Texto con SOLO los campos que IncideSec recibe de Wazuh (WazuhNormalizador: regla, descripcion, nivel, agente, evento/canal; sin full_log ni
                               MITRE). Etiqueta = la regla tiene o no tecnica ATT&CK segun el ruleset de Wazuh. Particion por REGLA completa (reglas de test nunca vistas).

Limites declarados (se repiten en cada config): el dataset NO trae etiqueta benigno/malicioso por fila; la etiqueta es una propiedad del ruleset Wazuh, no del
comportamiento; una simulacion contiene mucho evento benigno; el texto de `wapt-sysmon-*` usa campos (linea de comandos) que IncideSec NO recibe hoy, por lo que ese
experimento es de investigacion y no un clasificador desplegable. Textos con rutas de usuario, GUID y hashes normalizados."""
from __future__ import annotations

import argparse
import csv
import hashlib
import re
import sys
from collections import Counter, defaultdict
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from preparar_tareas_incidentes import escribir  # noqa: E402

csv.field_size_limit(10**9)
P = "_source."
PROCEDENCIA = "Windows-APT 2025 v4 doi:10.17632/b8fmtzvpy8.4 (CC BY 4.0) combined.csv sha256 0f7eaa40..."
MIN_POR_ETIQUETA = 50
TOPE_POR_REGLA = 15


def limpiar(t: str) -> str:
    t = t.replace("\\\\", "\\")
    t = re.sub(r"(?i)c:[\\/]users[\\/][^\\/\s\"]+", "C:/Users/USUARIO", t)
    return re.sub(r"\{[0-9a-fA-F-]{36}\}|\b[0-9A-Fa-f]{32,64}\b", "ID", t).strip()


def unica(tactica: str):
    """'["Execution"]' -> 'Execution'; vacio o varias tacticas -> None."""
    t = tactica.strip()
    if not t.startswith("["):
        return None
    xs = [x.strip().strip('"') for x in t[1:-1].split('","')]
    return xs[0].strip('"') if len(xs) == 1 else None


def leer(raiz: Path):
    with open(raiz / "windows_apt/crudo/combined.csv", encoding="utf-8", newline="") as fh:
        for i, row in enumerate(csv.DictReader(fh)):
            yield i, row


def ts(row) -> datetime:
    return datetime.strptime(row[P + "@timestamp"].strip(), "%b %d, %Y @ %H:%M:%S.%f")


def texto_sysmon(row) -> str:
    g = lambda k: (row[P + "data.win.eventdata." + k] or "").strip()  # noqa: E731
    return limpiar(f"proceso {g('image')} original {g('originalFileName')} descripcion {g('description')}\n"
                   f"linea {g('commandLine')}\npadre {g('parentImage')} linea_padre {g('parentCommandLine')} integridad {g('integrityLevel')}")


def texto_produccion(row) -> str:
    """Replica WazuhNormalizador: titulo + descripcion. Solo campos que IncideSec guarda hoy."""
    d = (row[P + "rule.description"] or "").strip()
    nivel = row[P + "rule.level"].strip()
    ev, canal = row[P + "data.win.system.eventID"].strip(), row[P + "data.win.system.channel"].strip()
    s = f"Wazuh regla {row[P + 'rule.id']}: {d}\n\nRegla Wazuh: {row[P + 'rule.id']} (nivel {nivel})\nAgente: {row[P + 'agent.id']} ({row[P + 'agent.name']})"
    if ev:
        s += f"\nEvento Windows: {ev}" + (f" / {canal}" if canal else "")
    return s


def sysmon(raiz: Path):
    filas, tiempos, agentes = [], {}, {}
    descartes = Counter()
    for i, row in leer(raiz):
        if row[P + "data.win.system.eventID"].strip() != "1" or "Sysmon" not in row[P + "data.win.system.providerName"]:
            continue
        t = unica(row[P + "rule.mitre.tactic"])
        if t is None:
            descartes["sin_tactica_o_varias_tacticas"] += 1
            continue
        txt = texto_sysmon(row)
        id_ = f"WAPT-{i}"
        filas.append({"id_ejemplo": id_, "texto": txt, "etiqueta": t, "fuente": "WAZUH", "tipo_ejemplo": "SIMULADO_LABORATORIO",
                      "procedencia": PROCEDENCIA + f"; fila={i}; regla={row[P + 'rule.id']}", "grupo_escenario": id_, "estado": "CATEGORIA_CONOCIDA", "corpus": "D"})
        tiempos[id_], agentes[id_] = ts(row), row[P + "agent.name"]
    # Deduplicacion EXACTA del texto: muchas filas son el mismo comando repetido; se conserva la primera (cronologicamente).
    vistos, unicas = {}, []
    for f in sorted(filas, key=lambda f: tiempos[f["id_ejemplo"]]):
        k = (f["texto"], f["etiqueta"])
        if k in vistos:
            descartes["duplicado_exacto"] += 1
            continue
        vistos[k] = 1
        unicas.append(f)
    cuenta = Counter(f["etiqueta"] for f in unicas)
    validas = sorted(t for t, n in cuenta.items() if n >= MIN_POR_ETIQUETA)
    descartes["etiqueta_con_menos_de_%d_textos_unicos" % MIN_POR_ETIQUETA] = sum(n for t, n in cuenta.items() if t not in validas)
    unicas = [f for f in unicas if f["etiqueta"] in validas]
    return unicas, tiempos, agentes, validas, dict(descartes)


def particion_agente(filas, agentes, azar):
    por = Counter(agentes[f["id_ejemplo"]] for f in filas)
    # Regla declarada ANTES de correr: entrena el agente con mas textos unicos, valida el segundo y testea el MENOR (el agrupamiento anti-fuga mueve a la
    # particion reservada todo grupo casi duplicado que cruce agentes; con el menor como test se mueve lo minimo).
    orden = sorted(por, key=lambda a: -por[a])
    train_a, val_a, test_a = orden[0], orden[1], orden[2]
    return {"train": [f["id_ejemplo"] for f in filas if agentes[f["id_ejemplo"]] not in (val_a, test_a)],
            "val": [f["id_ejemplo"] for f in filas if agentes[f["id_ejemplo"]] == val_a],
            "test": [f["id_ejemplo"] for f in filas if agentes[f["id_ejemplo"]] == test_a]}, {"train": train_a, "val": val_a, "test": test_a, "n_por_agente": dict(por)}


def particion_tiempo(filas, tiempos):
    o = sorted(filas, key=lambda f: tiempos[f["id_ejemplo"]])
    n = len(o)
    c1, c2 = int(n * 0.70), int(n * 0.85)
    return {"train": [f["id_ejemplo"] for f in o[:c1]], "val": [f["id_ejemplo"] for f in o[c1:c2]], "test": [f["id_ejemplo"] for f in o[c2:]]}, \
        {"corte_train_val": str(tiempos[o[c1]["id_ejemplo"]]), "corte_val_test": str(tiempos[o[c2]["id_ejemplo"]]), "ultimo": str(tiempos[o[-1]["id_ejemplo"]])}


def produccion(raiz: Path, azar: int):
    reglas = {}
    for i, row in leer(raiz):
        k = row[P + "rule.id"]
        mitre = row[P + "rule.mitre.tactic"].strip().startswith("[")
        d = reglas.setdefault(k, {"mitre": Counter(), "textos": {}})
        d["mitre"][mitre] += 1
        txt = texto_produccion(row)
        d["textos"].setdefault(txt, f"WAPT-P-{i}")
    filas, regla_de = [], {}
    por_regla = {}
    for k, d in reglas.items():
        con = d["mitre"].most_common(1)[0][0]  # reglas con filas contradictorias (p. ej. 60106) quedan con su mayoria; se declara
        et = "CON_TECNICA_ATTACK_SEGUN_REGLA" if con else "SIN_TECNICA_ATTACK_SEGUN_REGLA"
        por_regla[k] = {"etiqueta": et, "contradictoria": len(d["mitre"]) > 1, "n_textos": len(d["textos"])}
        # tope por regla (declarado): una regla con cientos de textos (agente/evento) no domina; seleccion determinista por hash
        for txt, id_ in sorted(d["textos"].items(), key=lambda x: hashlib.sha256(f"{azar}:{x[1]}".encode()).hexdigest())[:TOPE_POR_REGLA]:
            filas.append({"id_ejemplo": id_, "texto": txt, "etiqueta": et, "fuente": "WAZUH", "tipo_ejemplo": "SIMULADO_LABORATORIO",
                          "procedencia": PROCEDENCIA + f"; regla={k}", "grupo_escenario": id_, "estado": "CATEGORIA_CONOCIDA", "corpus": "D"})
            regla_de[id_] = k
    orden = sorted(por_regla, key=lambda k: hashlib.sha256(f"{azar}:{k}".encode()).hexdigest())
    n = len(orden)
    test_r, val_r = set(orden[: round(n * 0.2)]), set(orden[round(n * 0.2): round(n * 0.4)])
    pa = {"train": [], "val": [], "test": []}
    for f in filas:
        r = regla_de[f["id_ejemplo"]]
        pa["test" if r in test_r else "val" if r in val_r else "train"].append(f["id_ejemplo"])
    return filas, pa, {"reglas": n, "reglas_test": len(test_r), "reglas_val": len(val_r), "reglas_contradictorias": [k for k, v in por_regla.items() if v["contradictoria"]],
                       "reglas_por_etiqueta": dict(Counter(v["etiqueta"] for v in por_regla.values()))}


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("datos_ia")
    ap.add_argument("--azar", type=int, default=42)
    a = ap.parse_args(argv)
    raiz = Path(a.datos_ia)
    aviso = ("Etiqueta = tactica unica de la REGLA Wazuh (no humana). El dataset no trae etiqueta benigno/malicioso por fila. Linea de comandos NO disponible en IncideSec hoy: "
             "experimento de investigacion, no desplegable. ")
    filas, tiempos, agentes, validas, desc = sysmon(raiz)
    pa, inf = particion_agente(filas, agentes, a.azar)
    m1 = escribir(raiz / "experimentos/wapt-sysmon-tactica-agente", "wapt-sysmon-tactica-agente", filas, validas,
                  {"fuente": "Windows-APT 2025 v4 (CC BY 4.0)", "descartes": desc, "agentes": inf, "aviso": aviso + "Particion por AGENTE completo."}, pa, {"riesgo_max": 0.05}, umbral_grupo=0.9)
    pt, inf = particion_tiempo(filas, tiempos)
    m2 = escribir(raiz / "experimentos/wapt-sysmon-tactica-tiempo", "wapt-sysmon-tactica-tiempo", filas, validas,
                  {"fuente": "Windows-APT 2025 v4 (CC BY 4.0)", "descartes": desc, "cortes": inf, "aviso": aviso + "Particion cronologica."}, pt, {"riesgo_max": 0.05}, umbral_grupo=0.9)
    fp, pp, inf = produccion(raiz, a.azar)
    m3 = escribir(raiz / "experimentos/wapt-prod-binaria-regla", "wapt-prod-binaria-regla", fp, ["CON_TECNICA_ATTACK_SEGUN_REGLA", "SIN_TECNICA_ATTACK_SEGUN_REGLA"],
                  {"fuente": "Windows-APT 2025 v4 (CC BY 4.0)", "reglas": inf,
                   "aviso": "Texto con solo campos disponibles en produccion. Etiqueta = propiedad del ruleset Wazuh, no del comportamiento. Particion por REGLA (reglas de test no vistas)."},
                  pp, {"riesgo_max": 0.05}, umbral_grupo=0.9)
    for m in (m1, m2, m3):
        print(m["tarea"], m["mensajes"], m["por_etiqueta"], m.get("tamanos_particion"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
