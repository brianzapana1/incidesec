"""VCDB ampliado (corpus A): TODOS los candidatos que pasan los filtros del piloto, desde el mismo clon fijado (commit f6f98c00...).

Reutiliza vcdb_piloto.construir (mismos filtros: summary 200-2500 caracteres, ingles verificable, sin PII evidente, sin 'encoded by AI', sin
duplicado exacto). Las acciones VERIS quedan como metadato aparte; no hay etiquetas IncideSec.
El piloto NO cambia: sus 200 casos, hashes y particiones (20 calibracion / 152 principal / 28 test sellado) se conservan. Particion del
ampliado: cada grupo que contiene casos del piloto hereda la particion del piloto; los casos nuevos de un grupo del test sellado NO se
agregan al test antiguo (quedan excluidos del experimento ampliado); los grupos nuevos se reparten en train/val/test_nuevo (test nuevo e
independiente del sellado). Un grupo que mezcla particiones del piloto se informa como conflicto.

  python -m incidesec_ia.corpus.vcdb_ampliado [--raiz ...]"""
from __future__ import annotations

import argparse
import json
from collections import Counter, defaultdict
from pathlib import Path

from ..importar import leer_filas, sha256_archivo
from ..limpieza import agrupar_relacionados
from ..particion import dividir, verificar_fuga
from ..vcdb_piloto import construir
from .comun import guardar_manifiesto, ruta_publica
from .descarga import RAIZ_POR_DEFECTO

PILOTO = Path(__file__).resolve().parents[2] / "datos" / "vcdb_piloto"


def particionar(filas, ref, piloto_part: dict, semilla=42) -> dict:
    """piloto_part: id -> train|val|test (particion provisional sellada del piloto)."""
    grupos = agrupar_relacionados(filas)
    miembros = defaultdict(list)
    for f in filas:
        miembros[grupos[f["id_ejemplo"]]].append(f)
    forzado, conflictos, libres, excluidos = {}, [], [], []
    for g, fs in miembros.items():
        ps = {piloto_part[f["id_ejemplo"]] for f in fs if f["id_ejemplo"] in piloto_part}
        if len(ps) > 1:
            conflictos.append(g)
            for f in fs:
                if f["id_ejemplo"] in piloto_part:
                    p = piloto_part[f["id_ejemplo"]]
                    forzado[f["id_ejemplo"]] = "test_piloto_sellado" if p == "test" else p
                else:
                    excluidos.append(f["id_ejemplo"])
        elif ps == {"test"}:
            for f in fs:
                if f["id_ejemplo"] in piloto_part:
                    forzado[f["id_ejemplo"]] = "test_piloto_sellado"
                else:
                    excluidos.append(f["id_ejemplo"])  # nunca se agregan al test antiguo
        elif ps:
            p = ps.pop()
            for f in fs:
                forzado[f["id_ejemplo"]] = p
        else:
            libres.extend(fs)
    proxy = [{**f, "etiqueta": ref[f["id_ejemplo"]]["estrato_muestreo"]} for f in libres]
    parts = dividir(proxy, grupos, semilla)
    asign = dict(forzado)
    for p, fs in parts.items():
        for f in fs:
            asign[f["id_ejemplo"]] = "test_nuevo" if p == "test" else p
    por = defaultdict(list)
    for f in filas:
        if f["id_ejemplo"] in asign:
            por[asign[f["id_ejemplo"]]].append(f)
    sellados = {i for i, p in piloto_part.items() if p == "test"}
    if {f["id_ejemplo"] for f in por.get("test_piloto_sellado", [])} != sellados & {f["id_ejemplo"] for f in filas}:
        raise ValueError("el test sellado del piloto cambio en la particion ampliada")
    fuga = verificar_fuga(dict(por), grupos)
    return {"ids": {p: sorted(f["id_ejemplo"] for f in fs) for p, fs in sorted(por.items())}, "excluidos_por_vinculo_con_test_sellado": sorted(excluidos),
            "grupos_en_conflicto": len(conflictos), "fuga": fuga, "fuga_detectada": bool(fuga["grupos_en_varias_particiones"] or fuga["textos_duplicados_entre_particiones"]),
            "tamanos": {p: len(fs) for p, fs in sorted(por.items())}, "semilla": semilla, "provisional": True,
            "estratificado_por": "estrato VERIS (proxy) solo en grupos nuevos"}


def importar(raiz=RAIZ_POR_DEFECTO, semilla=42) -> dict:
    raiz = Path(raiz)
    base = raiz / "vcdb"
    salida = base / "ampliado"
    man = construir(base / "repo", base / "obtencion.json", salida, n=10 ** 9, semilla=semilla)
    filas = leer_filas(salida / "vcdb_piloto.jsonl")
    ref = {r["id_ejemplo"]: r for r in leer_filas(salida / "veris_referencia.csv")}
    man_p = json.loads((PILOTO / "manifiesto_vcdb_piloto.json").read_text(encoding="utf-8"))
    piloto = json.loads((PILOTO / "particiones_provisionales.json").read_text(encoding="utf-8"))
    piloto_part = {i: p for p, ids in piloto["ids"].items() for i in ids}
    por_id = {f["id_ejemplo"]: f for f in filas}
    faltan = [i for i in piloto_part if i not in por_id]
    hash_distinto = [i for i, h in man_p["sha256_json_fuente"].items() if i in por_id and por_id[i]["sha256_json"] != h]
    if faltan or hash_distinto:
        raise ValueError(f"el piloto no esta contenido intacto en el ampliado: faltan {len(faltan)}, hash distinto {len(hash_distinto)}")
    part = particionar(filas, ref, piloto_part, semilla)
    (salida / "particiones_ampliado.json").write_text(json.dumps(part, indent=2), encoding="utf-8")
    m = {
        "fuente": "vcdb_ampliado", "titulo": "VERIS Community Database (VCDB)", "autores": "VERIS Community / vz-risk", "url": man["url"], "commit": man["commit"],
        "licencia": man["licencia"], "fecha_obtencion_utc": man["fecha_obtencion_utc"], "sha256_LICENSE_txt": man["sha256_LICENSE_txt"],
        "archivos_validated_totales": man["archivos_validated_totales"], "candidatos_tras_filtros": man["candidatos_tras_filtros"],
        "importados": man["n_piloto"], "excluidos_por_motivo": man["exclusiones"], "criterios": man["criterios"],
        "por_estrato_veris_metadato": man["por_estrato_muestreo"], "grupos_efectivos": man["grupos_efectivos"],
        "grupos_con_mas_de_un_caso": man["grupos_con_mas_de_un_caso"], "incluye_piloto_intacto": {"casos": len(piloto_part), "hash_verificados": len(man_p["sha256_json_fuente"])},
        "particion": {k: part[k] for k in ("tamanos", "grupos_en_conflicto", "fuga_detectada", "semilla", "estratificado_por")},
        "excluidos_por_vinculo_con_test_sellado": len(part["excluidos_por_vinculo_con_test_sellado"]),
        "sha256_vcdb_ampliado_jsonl": man["sha256_vcdb_piloto_jsonl"], "sha256_veris_referencia_csv": man["sha256_veris_referencia_csv"],
        "sha256_particiones_ampliado": sha256_archivo(salida / "particiones_ampliado.json"), "derivado_privado": ruta_publica(salida),
        "etiquetas_incidesec": "VACIAS: requieren anotacion humana (dos evaluadores)", "idioma": "en (texto original, sin traducir)",
    }
    guardar_manifiesto(m, None)
    return m


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    m = importar(p.parse_args(argv).raiz)
    print(f"OK validated={m['archivos_validated_totales']} candidatos={m['candidatos_tras_filtros']} importados={m['importados']} "
          f"particion={m['particion']['tamanos']} conflictos={m['particion']['grupos_en_conflicto']} excluidos_test={m['excluidos_por_vinculo_con_test_sellado']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
