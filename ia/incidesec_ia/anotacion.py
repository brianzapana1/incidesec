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

VERSION_TAXONOMIA = "v2-PROPUESTA-no-aprobada"
CATEGORIAS = ("PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS", "VULNERABILIDAD_CONFIGURACION", "EVENTO_BENIGNO")
ESTADOS = ("CATEGORIA_CONOCIDA", "EVIDENCIA_INSUFICIENTE", "FUERA_DE_ALCANCE")  # ABSTENCION la produce solo el modelo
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
    a = p.parse_args(argv)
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
