"""Leave-One-Source-Out (LOSO) con detalle por pliegue, SOLO sobre la particion train (no lee val ni test).

  python -m incidesec_ia.loso --dataset d.csv --particiones p.json --variantes base,neutral,neutral_pesos --salida out.json

Por cada fuente excluida se entrena con las demas y se evalua en la excluida. Se informan clases presentes en entrenamiento y evaluacion, soporte, recall por clase
(solo de las clases PRESENTES), exactitud, exactitud balanceada (promedio de recall de las clases presentes), F1 macro (solo clases presentes), matriz de confusion,
cobertura con el umbral de abstencion dado (NO calibrado para el pliegue) y errores peligrosos con denominador. Un pliegue es `evaluable_multiclase` solo si la fuente
excluida tiene >= 2 clases; las fuentes de una clase miden solo el recall de esa clase. No se promedian pliegues con clases distintas como si fueran iguales:
el agregado se da por separado para pliegues multiclase y de una clase.
Variantes (cada una responde a una hipotesis declarada en docs/ia): base = configuracion 3b tal cual; neutral = quita artefactos de fuente conocidos del texto
(marcadores [URL]/[EMAIL]/[DATO], prefijos re:/fw:, `simbol`, U+FFFD y cifras -> 0); neutral_pesos = neutral + peso por muestra que iguala fuentes dentro de cada clase."""
from __future__ import annotations

import argparse
import csv
import json
import re
import time
from pathlib import Path

import numpy as np
from sklearn.metrics import confusion_matrix
from sklearn.svm import LinearSVC

from .optimizar import _origen, _vec, pesos_fuente

CLASES = ["LEGITIMO", "SPAM", "PHISHING"]
REP_3B = {"analyzer": "char", "ngram_range": [3, 5], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000}
C_3B, LOSS_3B, CW_3B = 3.0, "squared_hinge", "balanced"
RE_MARC = re.compile(r"\[(?:URL|EMAIL|DATO)\]")
RE_PREF = re.compile(r"^\s*(?:(?:re|fw|fwd|rv|enc)\s*:\s*)+", re.I)
RE_SIMB = re.compile(r"simbol|�", re.I)
RE_DIG = re.compile(r"\d")


def neutralizar(t: str) -> str:
    t = RE_PREF.sub("", t or "")
    t = RE_MARC.sub(" ", t)
    t = RE_SIMB.sub(" ", t)
    t = RE_DIG.sub("0", t)
    return re.sub(r"[ \t]+", " ", t).strip()


VARIANTES = {"base": (lambda t: t, False), "neutral": (neutralizar, False), "neutral_pesos": (neutralizar, True)}


def cargar_train(dataset: Path, particiones: Path) -> tuple[list[str], np.ndarray, np.ndarray]:
    ids = set(json.loads(Path(particiones).read_text(encoding="utf-8"))["train"])
    csv.field_size_limit(10**9)
    with Path(dataset).open(encoding="utf-8", newline="") as f:
        filas = [r for r in csv.DictReader(f) if r["id_ejemplo"] in ids]
    return [r["texto"] for r in filas], np.array([r["etiqueta"] for r in filas]), np.array([_origen(r) for r in filas])


def metricas_pliegue(y_real, y_pred, margen, umbral) -> dict:
    y_real, y_pred = np.asarray(y_real), np.asarray(y_pred)
    presentes = [c for c in CLASES if (y_real == c).any()]
    cm = confusion_matrix(y_real, y_pred, labels=CLASES)
    recall = {c: round(float((y_pred[y_real == c] == c).mean()), 4) for c in presentes}
    precision = {c: (round(float((y_real[y_pred == c] == c).mean()), 4) if (y_pred == c).any() else None) for c in presentes}
    f1 = {c: (round(2 * precision[c] * recall[c] / (precision[c] + recall[c]), 4) if precision[c] and (precision[c] + recall[c]) else 0.0) for c in presentes}
    decidido = margen >= umbral
    n = len(y_real)
    n_phi = int((y_real == "PHISHING").sum())
    return {
        "n": n, "soporte": {c: int((y_real == c).sum()) for c in presentes}, "recall_por_clase": recall, "precision_por_clase": precision, "f1_por_clase": f1,
        "accuracy": round(float((y_pred == y_real).mean()), 4), "exactitud_balanceada": round(float(np.mean(list(recall.values()))), 4),
        "f1_macro_clases_presentes": round(float(np.mean(list(f1.values()))), 4),
        "matriz_filas_real_columnas_pred": {"orden": CLASES, "valores": cm.tolist()},
        "con_umbral": {"umbral": umbral, "cobertura": round(float(decidido.mean()), 4), "recall_efectivo_abstencion_cuenta_como_fallo": {c: round(float(((y_pred == c) & decidido)[y_real == c].mean()), 4) for c in presentes},
                       "phishing_decidido_legitimo": {"n": int(((y_pred == "LEGITIMO") & decidido & (y_real == "PHISHING")).sum()), "de": n_phi}},
        "phishing_a_legitimo_sin_abstencion": {"n": int(((y_pred == "LEGITIMO") & (y_real == "PHISHING")).sum()), "de": n_phi},
    }


def loso(textos, y, src, variante: str, umbral: float, semilla: int = 42, params: dict | None = None) -> dict:
    transf, pesos = VARIANTES[variante]
    X = [transf(t) for t in textos]
    res = {}
    for s in sorted(set(src)):
        te, tr = np.flatnonzero(src == s), np.flatnonzero(src != s)
        t0 = time.time()
        if params:  # P1: la configuracion CONGELADA del candidato (mismo constructor que el entrenamiento: entrenar.construir_pipeline), sin busqueda de hiperparametros
            from .entrenar import construir_pipeline
            pipe = construir_pipeline(semilla, params)
            pipe.fit([X[i] for i in tr], y[tr], **({"clf__sample_weight": pesos_fuente(y[tr], src[tr])} if pesos else {}))
            clf = pipe.named_steps["clf"]
            S = np.asarray(pipe.decision_function([X[i] for i in te]), dtype=float)
        else:
            v = _vec(REP_3B)
            Xtr = v.fit_transform([X[i] for i in tr])
            clf = LinearSVC(C=C_3B, class_weight=CW_3B, loss=LOSS_3B, dual="auto", max_iter=20000, random_state=semilla)
            clf.fit(Xtr, y[tr], sample_weight=pesos_fuente(y[tr], src[tr]) if pesos else None)
            S = np.asarray(clf.decision_function(v.transform([X[i] for i in te])), dtype=float)
        if S.ndim == 1:  # entrenamiento con solo 2 clases: decision_function devuelve un vector; se expande a (-d, d)
            S = np.column_stack([-S, S])
        o = np.sort(S, axis=1)
        pred = np.array([str(clf.classes_[k]) for k in S.argmax(axis=1)])
        m = metricas_pliegue(y[te], pred, o[:, -1] - o[:, -2], umbral)
        m.update({"clases_en_entrenamiento": sorted(set(y[tr])), "n_entrenamiento": int(len(tr)), "evaluable_multiclase": len(m["soporte"]) >= 2, "segundos": round(time.time() - t0)})
        res[s] = m
        print(f"{variante:14s} {s:13s} n={m['n']:5d} acc={m['accuracy']:.3f} bal={m['exactitud_balanceada']:.3f} recall={m['recall_por_clase']} ({m['segundos']}s)", flush=True)
    multi = [r["exactitud_balanceada"] for r in res.values() if r["evaluable_multiclase"]]
    una = {s: r["accuracy"] for s, r in res.items() if not r["evaluable_multiclase"]}
    return {"variante": variante, "umbral_abstencion_dado": umbral, "pliegues": res,
            "agregado": {"media_exactitud_balanceada_pliegues_multiclase": round(float(np.mean(multi)), 4) if multi else None, "pliegues_multiclase": [s for s, r in res.items() if r["evaluable_multiclase"]],
                         "recall_de_la_unica_clase_pliegues_de_una_clase": una}}


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--dataset", required=True)
    p.add_argument("--particiones", required=True)
    p.add_argument("--variantes", default="base,neutral")
    p.add_argument("--umbral", type=float, default=0.295336, help="umbral de abstencion del 3b (referencia; no calibrado por pliegue)")
    p.add_argument("--salida", required=True)
    p.add_argument("--manifiesto", help="manifiesto_modelo.json de un candidato: usa sus `parametros` congelados (P1) en vez de la configuracion 3b")
    a = p.parse_args(argv)
    params = json.loads(Path(a.manifiesto).read_text(encoding="utf-8"))["parametros"] if a.manifiesto else None
    textos, y, src = cargar_train(Path(a.dataset), Path(a.particiones))
    out = {"n_train": len(y), "fuentes": {s: int((src == s).sum()) for s in sorted(set(src))}, "protocolo": __doc__.split("\n")[0],
           "config": params or {**REP_3B, "C": C_3B, "loss": LOSS_3B, "class_weight": CW_3B, "semilla": 42}, "resultados": []}
    for v in a.variantes.split(","):
        out["resultados"].append(loso(textos, y, src, v, a.umbral, params=params))
        Path(a.salida).parent.mkdir(parents=True, exist_ok=True)
        Path(a.salida).write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
