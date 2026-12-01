"""Verificacion reproducible de un candidato YA entrenado (sin reentrenar y sin abrir test): comprueba hashes y vuelve a calcular las metricas de
validacion desde las PREDICCIONES del artefacto congelado, las compara con las que se informaron y detalla los errores peligrosos.

  python -m incidesec_ia.verificar_candidato --corrida <dir_corrida> --dataset <dataset_ampliado.csv> --salida <verificacion.json> [--tolerancia 1e-9]

Comprueba: SHA-256 del modelo (manifiesto), del dataset (manifiesto) y de la configuracion congelada; que particiones.json no se solape (train/val/test sin ids
repetidos) y que val tiene la cantidad esperada; que las metricas recalculadas coincidan con analisis_val.json e informe_validacion.json.
Metricas: accuracy, balanced accuracy, precision macro/micro/weighted, recall macro y por clase, F1 macro/weighted, matriz, cobertura, abstenciones, exactitud entre
decididos (con y sin abstencion) e intervalo bootstrap del 95 % (semilla 42). Los 'errores peligrosos' (PHISHING decidido como LEGITIMO) se listan SIN texto:
id, fuente, idioma, longitud, enlaces, margen y puntuaciones. El archivo de salida es privado (no se versiona)."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from pathlib import Path

import numpy as np
from sklearn.metrics import balanced_accuracy_score, confusion_matrix, f1_score, precision_recall_fscore_support, precision_score, recall_score

from .analizar_candidato import CLASES, _idioma, _origen
from .entrenar import cargar_modelo
from .evaluar import margenes
from .experimento import _sha256_texto
from .importar import leer_filas

_URL = re.compile(r"(?i)\b(?:https?://|www\.)\S+")


def sha256(ruta: Path) -> str:
    h = hashlib.sha256()
    with open(ruta, "rb") as f:
        for bloque in iter(lambda: f.read(1 << 20), b""):
            h.update(bloque)
    return h.hexdigest()


def metricas_completas(y, p) -> dict:
    y, p = np.array(y), np.array(p)
    pr, rc, f1, sop = precision_recall_fscore_support(y, p, labels=CLASES, zero_division=0)
    return {"n": int(len(y)), "accuracy": float((y == p).mean()), "balanced_accuracy": float(balanced_accuracy_score(y, p)),
            "precision_macro": float(precision_score(y, p, labels=CLASES, average="macro", zero_division=0)),
            "precision_micro": float(precision_score(y, p, labels=CLASES, average="micro", zero_division=0)),
            "precision_weighted": float(precision_score(y, p, labels=CLASES, average="weighted", zero_division=0)),
            "recall_macro": float(recall_score(y, p, labels=CLASES, average="macro", zero_division=0)),
            "f1_macro": float(f1_score(y, p, labels=CLASES, average="macro", zero_division=0)),
            "f1_weighted": float(f1_score(y, p, labels=CLASES, average="weighted", zero_division=0)),
            "por_clase": {CLASES[i]: {"precision": float(pr[i]), "recall": float(rc[i]), "f1": float(f1[i]), "soporte": int(sop[i])} for i in range(3)},
            "matriz_filas_real_columnas_pred": confusion_matrix(y, p, labels=CLASES).tolist()}


def bootstrap(y, p, n=1000, semilla=42) -> dict:
    rng = np.random.default_rng(semilla)
    y, p = np.array(y), np.array(p)
    acc, f1 = [], []
    for _ in range(n):
        ix = rng.integers(0, len(y), len(y))
        acc.append((y[ix] == p[ix]).mean())
        f1.append(f1_score(y[ix], p[ix], labels=CLASES, average="macro", zero_division=0))
    return {"accuracy_ic95": [float(np.percentile(acc, 2.5)), float(np.percentile(acc, 97.5))], "f1_macro_ic95": [float(np.percentile(f1, 2.5)), float(np.percentile(f1, 97.5))],
            "remuestreos": n, "semilla": semilla}


def verificar(corrida: Path, dataset: Path, tolerancia: float) -> dict:
    mod = corrida / "modelo"
    pipe, man = cargar_modelo(mod)  # verifica el SHA-256 del modelo contra el manifiesto
    res = {"version_modelo": man["version_modelo"], "estado": man["estado"], "umbral_abstencion": float(man["umbral_abstencion"]), "controles": {}}
    c = res["controles"]
    c["sha256_modelo"] = {"manifiesto": man["sha256_modelo"], "calculado": sha256(mod / "modelo.joblib")}
    c["sha256_dataset"] = {"manifiesto": man["sha256_dataset"], "calculado": sha256(dataset)}
    cfg = corrida / "config_congelada.json"
    if cfg.exists() and man.get("sha256_config"):
        c["sha256_config"] = {"manifiesto": man["sha256_config"], "calculado": _sha256_texto(cfg.read_text(encoding="utf-8"))}  # el manifiesto hashea el TEXTO (saltos de linea normalizados)
    part = json.loads((mod / "particiones.json").read_text(encoding="utf-8"))
    ids = {k: set(v) for k, v in part.items() if k in ("train", "val", "test")}
    c["particiones"] = {k: len(v) for k, v in ids.items()}
    c["solapes"] = {"train_val": len(ids["train"] & ids["val"]), "train_test": len(ids["train"] & ids["test"]), "val_test": len(ids["val"] & ids["test"])}
    filas = {f["id_ejemplo"]: f for f in leer_filas(dataset)}
    val = [filas[i] for i in part["val"] if i in filas]
    c["val_encontrados_en_dataset"] = {"esperados": len(part["val"]), "encontrados": len(val)}
    X, y = [f["texto"] for f in val], [f["etiqueta"] for f in val]
    pred, marg = margenes(pipe, X)
    marg = np.array(marg)
    pred = np.array(pred)
    umbral = res["umbral_abstencion"]
    cub = marg >= umbral
    res["sin_abstencion"] = metricas_completas(y, pred)
    res["bootstrap_sin_abstencion"] = bootstrap(y, pred)
    yy = np.array(y)
    res["con_abstencion"] = {"cobertura": float(cub.mean()), "decididos": int(cub.sum()), "abstenciones": int((~cub).sum()), "accuracy_entre_decididos": float((yy[cub] == pred[cub]).mean()),
                             "metricas_decididos": metricas_completas(list(yy[cub]), list(pred[cub])),
                             "abstenciones_que_eran_correctas": int(((yy == pred) & ~cub).sum()), "abstenciones_que_eran_errores": int(((yy != pred) & ~cub).sum())}
    res["por_idioma"] = {}
    res["por_fuente"] = {}
    for nombre, clave in (("por_idioma", _idioma), ("por_fuente", _origen)):
        for g in sorted({clave(f) for f in val}):
            ix = [i for i, f in enumerate(val) if clave(f) == g]
            res[nombre][g] = {"n": len(ix), "accuracy": float((yy[ix] == pred[ix]).mean()), "accuracy_entre_decididos": float((yy[ix][cub[ix]] == pred[ix][cub[ix]]).mean()) if cub[ix].any() else None,
                              "cobertura": float(cub[ix].mean()), "clases": {k: int((yy[ix] == k).sum()) for k in CLASES}}
    clases = list(pipe.classes_) if hasattr(pipe, "classes_") else list(pipe.steps[-1][1].classes_)
    puntos = pipe.decision_function(X)
    pel = []
    for i in np.where((yy == "PHISHING") & (pred == "LEGITIMO"))[0]:
        f = val[i]
        t = f["texto"]
        pel.append({"id_ejemplo": f["id_ejemplo"], "fuente": _origen(f), "idioma": _idioma(f), "longitud_caracteres": len(t), "enlaces": len(_URL.findall(t)), "margen": round(float(marg[i]), 4),
                    "decidido_con_umbral": bool(cub[i]), "puntuaciones": {clases[k]: round(float(puntos[i][k]), 4) for k in range(len(clases))}, "procedencia_etiqueta": f.get("procedencia", "")})
    res["errores_peligrosos"] = {"phishing_decidido_como_legitimo": len(pel), "denominador_phishing": int((yy == "PHISHING").sum()), "con_umbral": int(sum(1 for e in pel if e["decidido_con_umbral"])),
                                 "detalle_sin_texto": pel}
    # comparacion con lo informado
    cmp = {}
    for archivo, claves in (("analisis_val.json", lambda d: d["sin_abstencion"]), ("informe_validacion.json", lambda d: d["sin_abstencion"])):
        ruta = corrida / archivo
        if not ruta.exists():
            continue
        ref = claves(json.loads(ruta.read_text(encoding="utf-8")))
        dif = {k: abs(res["sin_abstencion"][k] - ref[k]) for k in ("accuracy", "precision_macro", "recall_macro", "f1_macro") if k in ref}
        cmp[archivo] = {"diferencias_absolutas": dif, "coincide": all(v <= tolerancia for v in dif.values())}
    res["comparacion_con_lo_informado"] = cmp
    res["ok"] = (c["sha256_modelo"]["manifiesto"] == c["sha256_modelo"]["calculado"] and c["sha256_dataset"]["manifiesto"] == c["sha256_dataset"]["calculado"]
                 and all(v == 0 for v in c["solapes"].values()) and c["val_encontrados_en_dataset"]["esperados"] == c["val_encontrados_en_dataset"]["encontrados"]
                 and all(x["coincide"] for x in cmp.values()) and ("sha256_config" not in c or c["sha256_config"]["manifiesto"] == c["sha256_config"]["calculado"]))
    return res


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--corrida", required=True)
    p.add_argument("--dataset", required=True)
    p.add_argument("--salida", required=True)
    p.add_argument("--tolerancia", type=float, default=1e-9)
    a = p.parse_args(argv)
    r = verificar(Path(a.corrida), Path(a.dataset), a.tolerancia)
    Path(a.salida).write_text(json.dumps(r, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({"ok": r["ok"], "controles": r["controles"], "comparacion": r["comparacion_con_lo_informado"], "peligrosos": r["errores_peligrosos"]["phishing_decidido_como_legitimo"],
                      "accuracy": r["sin_abstencion"]["accuracy"], "precision_macro": r["sin_abstencion"]["precision_macro"]}, indent=1))
    return 0 if r["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
