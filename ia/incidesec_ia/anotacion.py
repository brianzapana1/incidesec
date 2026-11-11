"""Fichas de anotacion INDEPENDIENTES (A/B) para el piloto, validacion y acuerdo con la taxonomia v2 (dos ejes).

Principios (docs/ia/PROTOCOLO_ANOTACION_PILOTO.md):
- Las fichas NO llevan etiquetas predichas por IA ni la referencia VERIS (para no anclar a los evaluadores).
- La muestra de CALIBRACION sale solo de la particion TRAIN provisional; los casos de TEST quedan en la fase SELLADO_TEST: se anotan, pero
  jamas se usan para ajustar la taxonomia ni los criterios.
- Cada evaluador recibe su propio orden (permutacion con semilla) dentro de cada fase.
- Nada de esto simula a un segundo evaluador humano: los CSV salen vacios.
Los mensajes de error nunca incluyen textos de los casos."""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
from pathlib import Path

from .acuerdo import kappa_cohen
from .esquema import CATEGORIAS_V2 as CATEGORIAS, ESTADOS_V2 as ESTADOS, VERSION_TAXONOMIA
CONFIANZAS = ("ALTA", "MEDIA", "BAJA")
FASES = ("CALIBRACION", "PRINCIPAL", "SELLADO_TEST")
COLUMNAS_FICHA = ("orden", "fase", "id", "texto", "evaluador", "etiqueta", "estado", "confianza", "comentario", "fecha")
COLUMNAS_AMBIGUOS = ("id", "evaluador", "motivo", "frase_que_decide", "otra_etiqueta_plausible", "comentario")
MOTIVOS_AMBIGUO = ("VARIAS_ACCIONES", "TEXTO_INSUFICIENTE", "FUERA_DE_ALCANCE_DUDOSO", "CATEGORIA_FRONTERA", "OTRO")
SEMILLA = 42


def _sha256(ruta: Path) -> str:
    return hashlib.sha256(ruta.read_bytes()).hexdigest()


def _escribir(ruta: Path, columnas, filas) -> None:
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=columnas, lineterminator="\n")
        w.writeheader()
        w.writerows(filas)


def fases_por_id(particion: dict, n_calibracion: int, semilla: int = SEMILLA) -> dict[str, str]:
    """id -> fase. CALIBRACION = muestra de TRAIN; PRINCIPAL = resto de TRAIN y VAL; SELLADO_TEST = TEST."""
    train = sorted(particion["ids"]["train"])
    if n_calibracion > len(train):
        raise ValueError("n_calibracion mayor que la particion train")
    calibracion = set(random.Random(f"calibracion:{semilla}").sample(train, n_calibracion))
    fases = {i: ("CALIBRACION" if i in calibracion else "PRINCIPAL") for i in train}
    fases.update({i: "PRINCIPAL" for i in particion["ids"]["val"]})
    fases.update({i: "SELLADO_TEST" for i in particion["ids"]["test"]})
    return fases


def preparar(piloto, salida, n_calibracion: int = 20, semilla: int = SEMILLA) -> dict:
    piloto, salida = Path(piloto), Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    with open(piloto / "vcdb_piloto.csv", encoding="utf-8", newline="") as f:
        textos = {r["id_ejemplo"]: r["texto"] for r in csv.DictReader(f)}
    particion = json.loads((piloto / "particiones_provisionales.json").read_text(encoding="utf-8"))
    if particion.get("fuga_detectada"):
        raise ValueError("la particion provisional tiene fuga: rehacerla antes de preparar las fichas")
    fases = fases_por_id(particion, n_calibracion, semilla)
    if set(fases) != set(textos):
        raise ValueError("los ids de la particion y del piloto no coinciden")
    archivos = {}
    for ev in ("A", "B"):
        filas, orden = [], 0
        for fase in FASES:  # fases en orden fijo; dentro de cada una, permutacion propia del evaluador
            ids = sorted(i for i, f in fases.items() if f == fase)
            random.Random(f"{semilla}:{ev}:{fase}").shuffle(ids)
            for i in ids:
                orden += 1
                filas.append({"orden": orden, "fase": fase, "id": i, "texto": textos[i], "evaluador": ev, "etiqueta": "", "estado": "",
                              "confianza": "", "comentario": "", "fecha": ""})
        ruta = salida / f"ficha_{ev}.csv"
        _escribir(ruta, COLUMNAS_FICHA, filas)
        archivos[ruta.name] = _sha256(ruta)
    ruta = salida / "registro_ambiguos_plantilla.csv"
    _escribir(ruta, COLUMNAS_AMBIGUOS, [])
    archivos[ruta.name] = _sha256(ruta)
    manifiesto = {
        "version_taxonomia": VERSION_TAXONOMIA, "semilla": semilla, "n_calibracion": n_calibracion,
        "casos_por_fase": {f: sum(1 for v in fases.values() if v == f) for f in FASES},
        "particion_origen": {"semilla": particion["semilla"], "provisional": particion["provisional"], "tamanos": particion["tamanos"]},
        "sha256_piloto_csv": _sha256(piloto / "vcdb_piloto.csv"), "sha256_archivos": archivos,
        "nota": "Fichas vacias: sin etiquetas predichas ni referencia VERIS. Los CSV contienen texto de VCDB (CC BY-SA 4.0): no versionar. "
                "SELLADO_TEST no se usa para ajustar la taxonomia."}
    (salida / "manifiesto_anotacion.json").write_text(json.dumps(manifiesto, indent=2, ensure_ascii=False), encoding="utf-8")
    return manifiesto


def validar_ficha(filas, evaluador: str | None = None, permitir_vacias: bool = False) -> list[str]:
    """Errores de forma y coherencia (sin textos). permitir_vacias: aceptar filas aun no anotadas (estado y etiqueta vacios)."""
    errores = []
    ids = set()
    for n, f in enumerate(filas, start=1):
        i = (f.get("id") or "").strip()
        if not i:
            errores.append(f"fila {n}: id vacio")
        if i in ids:
            errores.append(f"fila {n}: id repetido")
        ids.add(i)
        if evaluador and f.get("evaluador") != evaluador:
            errores.append(f"fila {n}: evaluador distinto de {evaluador}")
        if f.get("fase") not in FASES:
            errores.append(f"fila {n}: fase invalida")
        et, es, co = (f.get("etiqueta") or "").strip(), (f.get("estado") or "").strip(), (f.get("confianza") or "").strip()
        if permitir_vacias and not (et or es or co):
            continue
        if es not in ESTADOS:
            errores.append(f"fila {n}: estado invalido o vacio")
            continue
        if es == "CATEGORIA_CONOCIDA" and et not in CATEGORIAS:
            errores.append(f"fila {n}: CATEGORIA_CONOCIDA exige una categoria valida")
        if es != "CATEGORIA_CONOCIDA" and et:
            errores.append(f"fila {n}: con estado {es} la etiqueta debe ir vacia")
        if co not in CONFIANZAS:
            errores.append(f"fila {n}: confianza invalida")
        if (co == "BAJA" or es != "CATEGORIA_CONOCIDA") and not (f.get("comentario") or "").strip():
            errores.append(f"fila {n}: comentario obligatorio (confianza BAJA o estado distinto de CATEGORIA_CONOCIDA)")
    return errores


def etiqueta_combinada(f) -> str:
    """Valor comparable entre evaluadores: la categoria, o el estado cuando no hay categoria."""
    return f["etiqueta"].strip() if f["estado"].strip() == "CATEGORIA_CONOCIDA" else f["estado"].strip()


def acuerdo(filas_a, filas_b) -> dict:
    """Acuerdo entre dos fichas (sin textos). Excluye los casos sin par. Reporta tambien por fase."""
    a = {f["id"]: f for f in filas_a}
    b = {f["id"]: f for f in filas_b}
    comunes = sorted(set(a) & set(b))
    if not comunes:
        raise ValueError("no hay casos en comun")
    ea = [etiqueta_combinada(a[i]) for i in comunes]
    eb = [etiqueta_combinada(b[i]) for i in comunes]
    k = kappa_cohen(ea, eb)
    por_fase = {}
    for fase in FASES:
        idx = [n for n, i in enumerate(comunes) if a[i]["fase"] == fase]
        if idx:
            por_fase[fase] = {"n": len(idx), "acuerdo_observado": sum(ea[n] == eb[n] for n in idx) / len(idx)}
    return {"n": len(comunes), "sin_par": len(set(a) ^ set(b)), "acuerdo_observado": sum(x == y for x, y in zip(ea, eb)) / len(comunes),
            "kappa": k, "desacuerdos": [i for i, x, y in zip(comunes, ea, eb) if x != y], "por_fase": por_fase,
            "uso_evidencia_insuficiente": {"A": sum(x == "EVIDENCIA_INSUFICIENTE" for x in ea), "B": sum(x == "EVIDENCIA_INSUFICIENTE" for x in eb)}}


def _leer(ruta):
    with open(ruta, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


# --- Ampliacion de la anotacion (hito IA-DATA): lotes estratificados, adjudicacion y consolidacion ------------------------------------
def _cuotas_estrato(por_estrato: dict[str, list[str]], n: int, rng: random.Random) -> list[str]:
    """Muestreo estratificado que suma EXACTAMENTE n: reserva 1 por estrato no vacio (las acciones raras quedan representadas) y reparte el
    resto por resto mayor. Si n es menor que el numero de estratos, no se puede garantizar la cobertura: se aborta."""
    estratos = {k: sorted(v) for k, v in por_estrato.items() if v}
    total = sum(len(v) for v in estratos.values())
    n = min(n, total)
    if n < len(estratos):
        raise ValueError(f"n={n} menor que el numero de estratos ({len(estratos)}): no se garantiza 1 por estrato")
    cuota = {k: 1 for k in estratos}
    libre = n - len(estratos)
    disp = {k: len(v) - 1 for k, v in estratos.items()}
    base = sum(disp.values())
    if libre and base:
        ideal = {k: libre * disp[k] / base for k in estratos}
        extra = {k: min(disp[k], int(ideal[k])) for k in estratos}
        faltan = libre - sum(extra.values())
        for k in sorted(estratos, key=lambda k: (-(ideal[k] - int(ideal[k])), k)):
            if faltan <= 0:
                break
            if extra[k] < disp[k]:
                extra[k] += 1
                faltan -= 1
        for k in estratos:
            cuota[k] += extra[k]
    elegidos = []
    for k in sorted(estratos):
        ids = list(estratos[k])
        rng.shuffle(ids)
        elegidos += ids[:cuota[k]]
    return sorted(elegidos)


def preparar_lote(corpus_jsonl, particiones_json, veris_csv, salida, nombre: str, n_principal: int, n_sellado: int, excluir=(),
                  semilla: int = SEMILLA) -> dict:
    """Nuevo lote de anotacion del VCDB ampliado: n_principal de train+val y n_sellado de test_nuevo, estratificados por estrato VERIS
    (metadato SOLO para cobertura). Nunca toma casos del test sellado del piloto ni ids ya anotados (excluir). Fichas A/B vacias."""
    salida = Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    textos = {}
    with open(corpus_jsonl, encoding="utf-8") as f:
        for l in f:
            if l.strip():
                r = json.loads(l)
                textos[r["id_ejemplo"]] = r["texto"]
    part = json.loads(Path(particiones_json).read_text(encoding="utf-8"))["ids"]
    with open(veris_csv, encoding="utf-8", newline="") as f:
        estrato = {r["id_ejemplo"]: r["estrato_muestreo"] for r in csv.DictReader(f)}
    prohibidos = set(excluir) | set(part.get("test_piloto_sellado", []))
    rng = random.Random(f"lote:{nombre}:{semilla}")

    def pool(parts):
        d = {}
        for p in parts:
            for i in part.get(p, []):
                if i not in prohibidos:
                    d.setdefault(estrato.get(i, "Unknown"), []).append(i)
        return d

    fases = {i: "PRINCIPAL" for i in _cuotas_estrato(pool(("train", "val")), n_principal, rng)}
    fases.update({i: "SELLADO_TEST" for i in _cuotas_estrato(pool(("test_nuevo",)), n_sellado, rng)})
    archivos = {}
    for ev in ("A", "B"):
        filas, orden = [], 0
        for fase in ("PRINCIPAL", "SELLADO_TEST"):
            ids = sorted(i for i, f in fases.items() if f == fase)
            random.Random(f"{semilla}:{nombre}:{ev}:{fase}").shuffle(ids)
            for i in ids:
                orden += 1
                filas.append({"orden": orden, "fase": fase, "id": i, "texto": textos[i], "evaluador": ev, "etiqueta": "", "estado": "", "confianza": "",
                              "comentario": "", "fecha": ""})
        ruta = salida / f"ficha_{nombre}_{ev}.csv"
        _escribir(ruta, COLUMNAS_FICHA, filas)
        archivos[ruta.name] = _sha256(ruta)
    from collections import Counter
    man = {"lote": nombre, "version_taxonomia": VERSION_TAXONOMIA, "semilla": semilla, "casos_por_fase": dict(Counter(fases.values())),
           "por_estrato_veris": dict(Counter(estrato.get(i, "Unknown") for i in fases)), "excluidos_previos": len(set(excluir)),
           "sha256_archivos": archivos, "nota": "Fichas vacias, sin etiquetas sugeridas. El estrato VERIS solo garantiza cobertura; no es etiqueta."}
    (salida / f"manifiesto_lote_{nombre}.json").write_text(json.dumps(man, indent=2, ensure_ascii=False), encoding="utf-8")
    return man


COLUMNAS_ADJUDICACION = ("id", "fase", "valor_A", "valor_B", "confianza_A", "confianza_B", "etiqueta_final", "estado_final", "adjudicador", "motivo", "fecha")


def preparar_adjudicacion(filas_a, filas_b, ruta) -> int:
    """Hoja de adjudicacion SOLO con los desacuerdos (sin textos; el adjudicador abre la ficha). Devuelve el numero de desacuerdos."""
    r = acuerdo(filas_a, filas_b)
    a = {f["id"]: f for f in filas_a}
    b = {f["id"]: f for f in filas_b}
    filas = [{"id": i, "fase": a[i]["fase"], "valor_A": etiqueta_combinada(a[i]), "valor_B": etiqueta_combinada(b[i]), "confianza_A": a[i]["confianza"],
              "confianza_B": b[i]["confianza"], "etiqueta_final": "", "estado_final": "", "adjudicador": "", "motivo": "", "fecha": ""} for i in r["desacuerdos"]]
    _escribir(Path(ruta), COLUMNAS_ADJUDICACION, filas)
    return len(filas)


def consolidar(filas_a, filas_b, adjudicacion, corpus_jsonl, salida_csv) -> dict:
    """Dataset v2 final: acuerdo A=B se toma tal cual; desacuerdo exige una fila de adjudicacion completa (adjudicador y motivo).
    Casos dificiles (confianza BAJA en alguno) se cuentan y se marcan en procedencia. Falla si falta cualquier decision humana."""
    errores = validar_ficha(filas_a, "A") + validar_ficha(filas_b, "B")
    if errores:
        raise ValueError(f"fichas invalidas: {len(errores)} errores (valide primero)")
    a = {f["id"]: f for f in filas_a}
    b = {f["id"]: f for f in filas_b}
    if set(a) != set(b):
        raise ValueError("las fichas A y B no cubren los mismos casos")
    adj = {f["id"]: f for f in adjudicacion}
    corpus = {}
    with open(corpus_jsonl, encoding="utf-8") as f:
        for l in f:
            if l.strip():
                r = json.loads(l)
                corpus[r["id_ejemplo"]] = r
    salida, dificiles, adjudicados = [], 0, 0
    for i in sorted(a):
        va, vb = etiqueta_combinada(a[i]), etiqueta_combinada(b[i])
        if va == vb:
            est, et = a[i]["estado"].strip(), a[i]["etiqueta"].strip()
        else:
            x = adj.get(i)
            if not x or not (x.get("adjudicador") or "").strip() or not (x.get("motivo") or "").strip() or (x.get("estado_final") or "").strip() not in ESTADOS:
                raise ValueError(f"desacuerdo sin adjudicacion completa: {i}")
            est, et = x["estado_final"].strip(), (x.get("etiqueta_final") or "").strip()
            if (est == "CATEGORIA_CONOCIDA") != (et in CATEGORIAS):
                raise ValueError(f"adjudicacion incoherente: {i}")
            adjudicados += 1
        dif = "BAJA" in (a[i]["confianza"], b[i]["confianza"])
        dificiles += dif
        c = corpus[i]
        salida.append({"id_ejemplo": i, "texto": c["texto"], "etiqueta": et if est == "CATEGORIA_CONOCIDA" else "", "estado": est, "fuente": c["fuente"],
                       "tipo_ejemplo": c["tipo_ejemplo"], "corpus": "A", "procedencia": c["procedencia"] + (" | caso_dificil" if dif else ""),
                       "grupo_escenario": c["grupo_escenario"]})
    from .esquema import COLUMNAS_V2, exigir_valido_v2
    from .limpieza import agrupar_relacionados
    from .particion import dividir
    exigir_valido_v2(salida)
    _escribir(Path(salida_csv), COLUMNAS_V2, salida)
    # El sello de anotacion se conserva: SELLADO_TEST va SIEMPRE a test; el resto se reparte en train/val por grupos (sin test).
    sellado = {i for i in a if a[i]["fase"] == "SELLADO_TEST"}
    grupos = agrupar_relacionados(salida)
    g_sell = {grupos[i] for i in sellado}
    vinculados = sorted(f["id_ejemplo"] for f in salida if f["id_ejemplo"] not in sellado and grupos[f["id_ejemplo"]] in g_sell)
    resto = [f for f in salida if f["id_ejemplo"] not in sellado and f["id_ejemplo"] not in vinculados]
    from .esquema import etiqueta_combinada as _comb
    parts = dividir(resto, grupos, fracciones=(0.85, 0.15, 0.0), etiqueta=_comb) if resto else {"train": [], "val": []}
    particiones = {"ids": {"train": sorted(f["id_ejemplo"] for f in parts["train"]), "val": sorted(f["id_ejemplo"] for f in parts["val"]),
                           "test": sorted(sellado)},
                   "excluidos_por_vinculo_con_test": vinculados,
                   "nota": "test = casos SELLADO_TEST de las fichas; usar con 'particiones' en la configuracion del experimento"}
    if vinculados:  # el CSV no debe contener casos sin particion (experimento.py lo exige)
        _escribir(Path(salida_csv), COLUMNAS_V2, [f for f in salida if f["id_ejemplo"] not in vinculados])
    ruta_p = Path(salida_csv).with_suffix(".particiones.json")
    ruta_p.write_text(json.dumps(particiones, indent=2), encoding="utf-8")
    return {"casos": len(salida), "adjudicados": adjudicados, "dificiles": dificiles, "sha256": _sha256(Path(salida_csv)),
            "particiones": str(ruta_p), "test_sellado": len(sellado)}


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    sp = p.add_subparsers(dest="cmd", required=True)
    c = sp.add_parser("preparar")
    c.add_argument("--piloto", required=True)
    c.add_argument("--salida", required=True)
    c.add_argument("--n-calibracion", type=int, default=20)
    v = sp.add_parser("validar")
    v.add_argument("--ficha", required=True)
    v.add_argument("--evaluador")
    v.add_argument("--permitir-vacias", action="store_true")
    k = sp.add_parser("acuerdo")
    k.add_argument("--ficha-a", required=True)
    k.add_argument("--ficha-b", required=True)
    lo = sp.add_parser("lote", help="nuevo lote estratificado del VCDB ampliado")
    for x in ("--corpus", "--particiones", "--veris", "--salida", "--nombre"):
        lo.add_argument(x, required=True)
    lo.add_argument("--n-principal", type=int, required=True)
    lo.add_argument("--n-sellado", type=int, required=True)
    lo.add_argument("--excluir", nargs="*", default=[], help="fichas ya anotadas cuyos ids no deben repetirse")
    ad = sp.add_parser("adjudicar")
    ad.add_argument("--ficha-a", required=True)
    ad.add_argument("--ficha-b", required=True)
    ad.add_argument("--salida", required=True)
    co = sp.add_parser("consolidar")
    for x in ("--ficha-a", "--ficha-b", "--adjudicacion", "--corpus", "--salida"):
        co.add_argument(x, required=True)
    a = p.parse_args(argv)
    if a.cmd == "lote":
        excl = {f["id"] for ruta in a.excluir for f in _leer(ruta)}
        m = preparar_lote(a.corpus, a.particiones, a.veris, a.salida, a.nombre, a.n_principal, a.n_sellado, excl)
        print(f"OK lote={m['lote']} casos_por_fase={m['casos_por_fase']}")
        return 0
    if a.cmd == "adjudicar":
        print(f"desacuerdos={preparar_adjudicacion(_leer(a.ficha_a), _leer(a.ficha_b), a.salida)}")
        return 0
    if a.cmd == "consolidar":
        print(json.dumps(consolidar(_leer(a.ficha_a), _leer(a.ficha_b), _leer(a.adjudicacion), a.corpus, a.salida)))
        return 0
    if a.cmd == "preparar":
        m = preparar(a.piloto, a.salida, a.n_calibracion)
        print(f"OK casos_por_fase={m['casos_por_fase']} semilla={m['semilla']}")
        return 0
    if a.cmd == "validar":
        e = validar_ficha(_leer(a.ficha), a.evaluador, a.permitir_vacias)
        print(f"errores={len(e)}")
        for x in e[:50]:
            print(" -", x)
        return 1 if e else 0
    r = acuerdo(_leer(a.ficha_a), _leer(a.ficha_b))
    print(json.dumps({k_: v_ for k_, v_ in r.items() if k_ != "desacuerdos"} | {"n_desacuerdos": len(r["desacuerdos"])}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
