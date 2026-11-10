"""Metricas, abstencion por margen y comparacion con baseline. Produce informes; no declara aprobado ningun modelo."""
from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np
from sklearn.metrics import accuracy_score, confusion_matrix, precision_recall_fscore_support

from .entrenar import BaselinePalabrasClave, baseline_mayoritario, cargar_modelo
from .esquema import ABSTENCION
from .importar import leer_filas


def metricas(y_true, y_pred, etiquetas=None) -> dict:
    etiquetas = etiquetas or sorted(set(y_true) | set(y_pred))
    p, r, f, s = precision_recall_fscore_support(y_true, y_pred, labels=etiquetas, average=None, zero_division=0)
    return {
        "etiquetas": etiquetas,
        "accuracy": float(accuracy_score(y_true, y_pred)),
        "f1_macro": float(np.mean(f)),
        "precision_macro": float(np.mean(p)),
        "recall_macro": float(np.mean(r)),
        "por_clase": {e: {"precision": float(p[i]), "recall": float(r[i]), "f1": float(f[i]), "soporte": int(s[i])}
                      for i, e in enumerate(etiquetas)},
        "matriz_confusion": confusion_matrix(y_true, y_pred, labels=etiquetas).tolist(),
    }


def margenes(pipe, textos):
    """Devuelve (predicciones, margen top1-top2 de decision_function). Caso binario: |score|*2."""
    s = np.asarray(pipe.decision_function(textos))
    clases = pipe.classes_
    if s.ndim == 1:
        pred = [clases[1] if v > 0 else clases[0] for v in s]
        return pred, [float(2 * abs(v)) for v in s]
    orden = np.sort(s, axis=1)
    return [clases[i] for i in s.argmax(axis=1)], [float(v) for v in (orden[:, -1] - orden[:, -2])]


def con_abstencion(pred, marg, umbral):
    return [ABSTENCION if m < umbral else p for p, m in zip(pred, marg)]


def cobertura_riesgo(y_true, pred, marg, umbrales) -> list[dict]:
    """Cobertura = fraccion que NO se abstiene; riesgo = tasa de error dentro de lo cubierto (None si no hay cubiertos)."""
    filas = []
    for u in umbrales:
        cub = [(t, p) for t, p, m in zip(y_true, pred, marg) if m >= u]
        filas.append({"umbral": u, "cobertura": len(cub) / len(y_true),
                      "riesgo": (sum(t != p for t, p in cub) / len(cub)) if cub else None})
    return filas


def evaluar(pipe, filas, umbral_margen=0.0, baselines=None, umbrales_curva=None) -> dict:
    textos, y = [f["texto"] for f in filas], [f["etiqueta"] for f in filas]
    pred, marg = margenes(pipe, textos)
    final = con_abstencion(pred, marg, umbral_margen)
    inf = {
        "n": len(y),
        "umbral_margen": umbral_margen,
        "sin_abstencion": metricas(y, pred),
        "con_abstencion": metricas(y, final),
        "tasa_abstencion": sum(p == ABSTENCION for p in final) / len(final),
        "cobertura_riesgo": cobertura_riesgo(y, pred, marg, umbrales_curva or [0.0, 0.25, 0.5, 0.75, 1.0]),
        "baselines": {},
    }
    for nombre, b in (baselines or {}).items():
        inf["baselines"][nombre] = metricas(y, list(b.predict(textos)))["f1_macro"]
    return inf


def a_markdown(inf, titulo="Informe de evaluacion (borrador)") -> str:
    l = [f"# {titulo}", "", "> Generado automaticamente. No es una validacion: requiere revision humana.", "",
         f"- n = {inf['n']}", f"- umbral de margen = {inf['umbral_margen']}",
         f"- tasa de abstencion = {inf['tasa_abstencion']:.4f}",
         f"- F1 macro sin abstencion = {inf['sin_abstencion']['f1_macro']:.4f}",
         f"- F1 macro con abstencion = {inf['con_abstencion']['f1_macro']:.4f}"]
    for k, v in inf["baselines"].items():
        l.append(f"- F1 macro baseline {k} = {v:.4f}")
    l += ["", "## Por clase (con abstencion)", "", "| clase | precision | recall | f1 | soporte |", "|---|---|---|---|---|"]
    for e, m in inf["con_abstencion"]["por_clase"].items():
        l.append(f"| {e} | {m['precision']:.4f} | {m['recall']:.4f} | {m['f1']:.4f} | {m['soporte']} |")
    l += ["", "## Matriz de confusion (filas = real; columnas = prediccion)", "",
          "Etiquetas: " + ", ".join(inf["con_abstencion"]["etiquetas"]), "", "```"]
    l += [" ".join(f"{c:4d}" for c in fila) for fila in inf["con_abstencion"]["matriz_confusion"]]
    l += ["```", "", "## Cobertura / riesgo", "", "| umbral | cobertura | riesgo |", "|---|---|---|"]
    for c in inf["cobertura_riesgo"]:
        r = "n/a" if c["riesgo"] is None else f"{c['riesgo']:.4f}"
        l.append(f"| {c['umbral']} | {c['cobertura']:.4f} | {r} |")
    return "\n".join(l) + "\n"


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--dataset", required=True)
    p.add_argument("--modelo-dir", required=True)
    p.add_argument("--particion", choices=["val", "test"], default="val")
    p.add_argument("--umbral-margen", type=float, default=0.0)
    p.add_argument("--palabras-clave", help="JSON {etiqueta: [palabras]} para baseline opcional")
    p.add_argument("--salida", required=True)
    a = p.parse_args(argv)
    pipe, man = cargar_modelo(a.modelo_dir)
    ids = json.loads((Path(a.modelo_dir) / "particiones.json").read_text(encoding="utf-8"))
    por_id = {f["id_ejemplo"]: f for f in leer_filas(a.dataset)}
    train = [por_id[i] for i in ids["train"]]
    ev = [por_id[i] for i in ids[a.particion]]
    maj = baseline_mayoritario().fit([f["texto"] for f in train], [f["etiqueta"] for f in train])
    baselines = {"mayoritario": maj}
    if a.palabras_clave:
        baselines["palabras_clave"] = BaselinePalabrasClave(json.loads(Path(a.palabras_clave).read_text("utf-8")))
    inf = evaluar(pipe, ev, a.umbral_margen, baselines)
    inf.update({"particion": a.particion, "version_modelo": man["version_modelo"], "sha256_dataset": man["sha256_dataset"]})
    s = Path(a.salida)
    s.mkdir(parents=True, exist_ok=True)
    (s / "informe.json").write_text(json.dumps(inf, indent=2), encoding="utf-8")
    (s / "informe.md").write_text(a_markdown(inf), encoding="utf-8")
    print(f"Informe escrito en {s} (revisar manualmente; no es validacion)")


if __name__ == "__main__":
    main()
