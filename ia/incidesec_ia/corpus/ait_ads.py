"""AIT Alert Data Set v1 (Zenodo, CC BY 4.0) -> corpus D: alertas Wazuh de TESTBEDS SIMULADOS (no son incidentes reales de empresas).

Lectura en streaming desde el ZIP oficial, sin extraer a disco, con protecciones: tamano descomprimido total y por miembro, razon de
compresion, nombres de miembro seguros, lineas acotadas. Nunca se cargan millones de alertas en PostgreSQL ni en memoria.
Etiqueta por VENTANA TEMPORAL de labels.csv (escenario, fase de ataque, inicio, fin): una alerta dentro de una ventana se marca con esa fase;
fuera de toda ventana, SIN_VENTANA_DE_ATAQUE. Es la verdad de terreno publicada a nivel de ventana, no una etiqueta revisada alerta por alerta.
Muestra reproducible estratificada por (escenario, etiqueta de ventana, rule.id) en dos pasadas. Grupo = escenario completo (anti-fuga).
Una alerta NO es un incidente confirmado.

  python -m incidesec_ia.corpus.ait_ads [--raiz ...] [--muestra 50000] [--semilla 42]"""
from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import re
import zipfile
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path

from .comun import escribir_jsonl, guardar_manifiesto, leer_obtencion, manifiesto, registro, verificar_archivo
from .descarga import RAIZ_POR_DEFECTO

MAX_TOTAL = 4 * 1024 ** 3
MAX_MIEMBRO = 1024 ** 3
MAX_RAZON = 200
MAX_LINEA = 1024 * 1024
MIEMBRO = re.compile(r"^([a-z]+)_wazuh\.json$")
SIN_VENTANA = "SIN_VENTANA_DE_ATAQUE"


def abrir_zip_seguro(ruta: Path) -> zipfile.ZipFile:
    z = zipfile.ZipFile(ruta)
    total = 0
    for i in z.infolist():
        if i.filename.startswith(("/", "\\")) or ".." in i.filename or ":" in i.filename:
            raise ValueError(f"nombre de miembro inseguro en el ZIP: {i.filename!r}")
        if i.file_size > MAX_MIEMBRO or (i.compress_size and i.file_size / i.compress_size > MAX_RAZON):
            raise ValueError(f"miembro sospechoso (tamano o razon de compresion): {i.filename}")
        total += i.file_size
    if total > MAX_TOTAL:
        raise ValueError("el ZIP descomprimido supera el maximo permitido")
    return z


def leer_ventanas(ruta: Path) -> dict[str, list[tuple[float, float, str]]]:
    v = defaultdict(list)
    with open(ruta, encoding="utf-8", newline="") as f:
        r = csv.DictReader(f)
        if [c for c in ("scenario", "attack", "start", "end") if c not in (r.fieldnames or [])]:
            raise ValueError("labels.csv sin columnas scenario, attack, start, end")
        for x in r:
            ini, fin = float(x["start"]), float(x["end"])
            if fin < ini:
                raise ValueError("labels.csv: ventana con fin anterior al inicio")
            v[x["scenario"].strip()].append((ini, fin, x["attack"].strip()))
    return v


def etiqueta(ts: float, ventanas) -> str:
    for ini, fin, ataque in ventanas:
        if ini <= ts <= fin:
            return ataque
    return SIN_VENTANA


def _ts(s: str) -> float:
    t = datetime.fromisoformat(s.replace("Z", "+00:00"))
    return (t if t.tzinfo else t.replace(tzinfo=timezone.utc)).timestamp()  # sin zona = UTC (no la hora local del equipo)


def _lineas(f):
    """Lineas en binario acotadas a MAX_LINEA: lo que excede se descarta sin cargarlo entero en memoria (None = demasiado larga)."""
    while True:
        b = f.readline(MAX_LINEA + 1)
        if not b:
            return
        if len(b) > MAX_LINEA and not b.endswith(b"\n"):
            while True:
                resto = f.readline(MAX_LINEA)
                if not resto or resto.endswith(b"\n"):
                    break
            yield None
            continue
        yield b.decode("utf-8", errors="replace")


def miembros_omitidos(z: zipfile.ZipFile) -> list[str]:
    return sorted(i.filename for i in z.infolist() if not MIEMBRO.match(i.filename))


def alertas(z: zipfile.ZipFile, ventanas):
    """Genera (escenario, alerta_json, etiqueta) recorriendo todos los *_wazuh.json en streaming. Lineas invalidas se cuentan aparte."""
    for i in sorted(z.infolist(), key=lambda x: x.filename):
        m = MIEMBRO.match(i.filename)
        if not m:
            continue
        esc = m.group(1)
        with z.open(i) as f:
            for linea in _lineas(f):
                if linea is None:
                    yield esc, None, "linea_demasiado_larga"
                    continue
                if not linea.strip():
                    continue
                try:
                    a = json.loads(linea)
                    ts = _ts(a["@timestamp"])
                except (ValueError, KeyError, TypeError):
                    yield esc, None, "alerta_malformada"
                    continue
                yield esc, a, etiqueta(ts, ventanas.get(esc, []))


def _estrato(esc, a, lab):
    return (esc, lab, str((a.get("rule") or {}).get("id", "?")))


def _clave(semilla, esc, a) -> int:
    return int.from_bytes(hashlib.sha256(f"{semilla}|{esc}|{a.get('id')}|{a.get('@timestamp')}".encode()).digest()[:8], "big")


def cuotas(conteo: Counter, n: int) -> dict:
    """Reparto proporcional (piso) con minimo 1 por estrato: los estratos raros quedan representados, por eso el total puede superar
    ligeramente n (se informa la muestra obtenida)."""
    total = sum(conteo.values())
    if total <= n:
        return dict(conteo)
    q = {k: max(1, int(v * n / total)) for k, v in conteo.items()}
    return {k: min(v, conteo[k]) for k, v in q.items()}


def texto_alerta(a: dict) -> str:
    r = a.get("rule") or {}
    partes = [f"rule {r.get('id', '')} nivel {r.get('level', '')}: {r.get('description', '')}", "grupos: " + ",".join(r.get("groups") or []),
              f"ubicacion: {a.get('location', '')}", f"decoder: {(a.get('decoder') or {}).get('name', '')}",
              "log: " + str(a.get("full_log") or "")[:1500]]
    return "\n".join(partes)


def importar(raiz=RAIZ_POR_DEFECTO, n_muestra=50_000, semilla=42) -> dict:
    raiz = Path(raiz)
    ob = leer_obtencion(raiz, "ait_ads")
    z = abrir_zip_seguro(verificar_archivo(raiz, ob, "ait_ads.zip"))
    ventanas = leer_ventanas(verificar_archivo(raiz, ob, "labels.csv"))
    conteo, invalidas, por_esc, por_lab = Counter(), Counter(), Counter(), Counter()
    for esc, a, lab in alertas(z, ventanas):  # pasada 1: solo conteos
        if a is None:
            invalidas[lab] += 1
            continue
        conteo[_estrato(esc, a, lab)] += 1
        por_esc[esc] += 1
        por_lab[lab] += 1
    q = cuotas(conteo, n_muestra)
    elegidas = defaultdict(list)  # pasada 2: por estrato, las q[k] alertas de menor clave pseudoaleatoria (reproducible)
    for esc, a, lab in alertas(z, ventanas):
        if a is None:
            continue
        k = _estrato(esc, a, lab)
        lst = elegidas[k]
        r = a.get("rule") or {}
        compacta = {"id": a.get("id"), "@timestamp": a.get("@timestamp"), "location": a.get("location"), "full_log": str(a.get("full_log") or "")[:1500],
                    "decoder": {"name": (a.get("decoder") or {}).get("name", "")}, "agent": {"name": (a.get("agent") or {}).get("name", "")},
                    "rule": {x: r.get(x) for x in ("id", "level", "description", "groups", "mitre")}}  # solo lo que se usa: memoria acotada
        lst.append((_clave(semilla, esc, a), esc, lab, compacta))
        if len(lst) > 4 * q[k] + 100:
            lst.sort(key=lambda x: x[0])
            del lst[q[k]:]
    proc = f"AIT-ADS v{ob['version']} doi:{ob['doi']} ({ob['licencia']}) ait_ads.zip, testbed simulado"
    regs = []
    for k in sorted(elegidas):
        for clave, esc, lab, a in sorted(elegidas[k], key=lambda x: x[0])[:q[k]]:
            r = a.get("rule") or {}
            regs.append(registro(
                id_ejemplo=f"AIT-{esc}-{a.get('id', clave)}", texto=texto_alerta(a), corpus="D", fuente="WAZUH", tipo_ejemplo="SIMULADO_LABORATORIO",
                procedencia=proc, grupo_escenario=f"AIT:{esc}", idioma="en", etiqueta_original=lab,
                estado_revision_etiqueta="VENTANA_TEMPORAL_DE_LOS_AUTORES_NO_REVISADA_POR_ALERTA",
                metadatos={"escenario": esc, "rule_id": str(r.get("id", "")), "rule_level": r.get("level"), "rule_groups": r.get("groups") or [],
                           "agente": (a.get("agent") or {}).get("name", ""), "timestamp": a.get("@timestamp"), "mitre": (r.get("mitre") or {}).get("id", [])}))
    regs.sort(key=lambda x: x["id_ejemplo"])
    ids = Counter(x["id_ejemplo"] for x in regs)
    if any(v > 1 for v in ids.values()):
        raise ValueError("ids de alerta repetidos en la muestra")
    d = raiz / "ait_ads" / "derivado"
    sha = escribir_jsonl(regs, d / f"ait_ads_muestra_{n_muestra}_s{semilla}.jsonl")
    m = manifiesto("ait_ads", ob, conteo_fuente=sum(por_esc.values()), filas=regs, excluidos=dict(invalidas), sha256_derivado=sha,
                   ruta_derivado=d / f"ait_ads_muestra_{n_muestra}_s{semilla}.jsonl",
                   extra={"tarea": "alertas Wazuh de laboratorio simulado: normalizacion, similitud, correlacion y lotes (NO incidentes reales)",
                          "naturaleza": "SIMULACION de testbeds del AIT; no son incidentes reales de empresas ni datos bolivianos",
                          "alertas_wazuh_por_escenario": dict(sorted(por_esc.items())), "alertas_por_etiqueta_de_ventana": dict(por_lab.most_common()),
                          "estratos": len(conteo), "muestra": {"objetivo": n_muestra, "obtenida": len(regs), "semilla": semilla,
                                                               "metodo": "estratos (escenario, ventana, rule.id), cuota proporcional con minimo 1"},
                          "excluye": "archivos *_aminer.json (otro detector, no Wazuh)", "miembros_omitidos": miembros_omitidos(z),
                          "discrepancias": [f"la ficha cita 2293628 alertas Wazuh; los *_wazuh.json contienen {sum(por_esc.values())} lineas validas "
                                            "(diferencia no explicada en la ficha; se informa, no se corrige)"],
                          "publicado": {"alertas_totales": 2655821, "alertas_wazuh": 2293628, "escenarios": 8}})
    guardar_manifiesto(m, d)
    return m


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    p.add_argument("--muestra", type=int, default=50_000)
    p.add_argument("--semilla", type=int, default=42)
    a = p.parse_args(argv)
    m = importar(a.raiz, a.muestra, a.semilla)
    print(f"OK wazuh_total={m['conteo_fuente']} muestra={m['importados']} invalidas={m['excluidos_por_motivo']} sha256={m['sha256_derivado_jsonl']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
