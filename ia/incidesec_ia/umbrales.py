"""Abstencion y umbrales calibrados SIN usar la validacion para elegirlos (etapa E).

  python -m incidesec_ia.umbrales --config config_3b.json --particiones p.json --salida out.json

1. Predicciones FUERA DE MUESTRA sobre train: StratifiedGroupKFold (grupos de casi duplicados) con la configuracion del 3b. Cada mensaje de train se puntua con un modelo que no lo vio.
2. Los umbrales se eligen SOLO con esas predicciones (margen top1-top2 de decision_function; NO es una probabilidad calibrada).
3. La validacion (modelo entrenado con todo train) solo INFORMA el resultado de cada umbral; el test no se lee. El umbral del 3b (0,2953) se eligio mirando la validacion: se
   incluye como referencia con ese aviso.
Estrategias: `global` (menor umbral con riesgo OOF entre decididos <= 2 %), `por_clase` (un umbral por clase predicha con riesgo OOF <= 2 % dentro de esa clase),
`guarda_legitimo` (global, y ademas el umbral de la clase predicha LEGITIMO sube hasta que phishing decidido LEGITIMO <= 1 % del phishing real OOF).
Recall efectivo = aciertos decididos / soporte (una abstencion cuenta como no detectado)."""
from __future__ import annotations

import argparse
import csv
import json
from pathlib import Path

import numpy as np
from sklearn.model_selection import StratifiedGroupKFold
from sklearn.svm import LinearSVC

from . import limpieza
from .correo import detectar_idioma
from .limpieza import agrupar_relacionados
from .optimizar import _origen, _vec

CLASES = ["LEGITIMO", "SPAM", "PHISHING"]
REP = {"analyzer": "char", "ngram_range": [3, 5], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000}
RIESGO_MAX, PHISHING_LEG_MAX = 0.02, 0.01


def ajustar(Xtxt, y, semilla=42):
    v = _vec(REP)
    X = v.fit_transform(Xtxt)
    clf = LinearSVC(C=3.0, class_weight="balanced", loss="squared_hinge", dual="auto", max_iter=20000, random_state=semilla).fit(X, y)
    return v, clf


def puntuar(v, clf, textos):
    S = np.asarray(clf.decision_function(v.transform(textos)), dtype=float)
    o = np.sort(S, axis=1)
    return np.array([str(clf.classes_[k]) for k in S.argmax(axis=1)]), o[:, -1] - o[:, -2]


def oof(textos, y, grupos, pliegues=5, semilla=42):
    pred, marg = np.empty(len(y), dtype=object), np.zeros(len(y))
    for tr, te in StratifiedGroupKFold(n_splits=pliegues, shuffle=True, random_state=semilla).split(textos, y, grupos):
        v, clf = ajustar([textos[i] for i in tr], y[tr], semilla)
        pred[te], marg[te] = puntuar(v, clf, [textos[i] for i in te])
    return pred, marg


def _menor_umbral(ok_fn, candidatos):
    """Menor umbral (maxima cobertura) que cumple la condicion; si ninguno, el mayor candidato + epsilon (abstencion total de esa clase)."""
    for t in candidatos:
        if ok_fn(t):
            return float(t)
    return float(candidatos[-1]) + 1e-6


def elegir(y, pred, marg) -> dict:
    cand = np.unique(np.round(np.concatenate([[0.0], np.quantile(marg, np.linspace(0, 1, 801))]), 4))  # 801 cuantiles bastan; todos los margenes serian O(n^2)
    def riesgo(mask):
        return float((pred[mask] != y[mask]).mean()) if mask.any() else 0.0
    g = _menor_umbral(lambda t: riesgo(marg >= t) <= RIESGO_MAX, cand)
    por_clase = {c: _menor_umbral(lambda t, c=c: riesgo((pred == c) & (marg >= t)) <= RIESGO_MAX, cand) for c in CLASES}
    n_phi = max(1, int((y == "PHISHING").sum()))
    guarda = dict.fromkeys(CLASES, g)
    guarda["LEGITIMO"] = _menor_umbral(lambda t: ((y == "PHISHING") & (pred == "LEGITIMO") & (marg >= max(t, g))).sum() / n_phi <= PHISHING_LEG_MAX, cand)
    guarda["LEGITIMO"] = max(guarda["LEGITIMO"], g)
    return {"global": dict.fromkeys(CLASES, g), "por_clase": por_clase, "guarda_legitimo": guarda}


def evaluar(y, pred, marg, umbrales: dict) -> dict:
    t = np.array([umbrales[p] for p in pred])
    dec = marg >= t
    n, d = len(y), int(dec.sum())
    soporte = {c: int((y == c).sum()) for c in CLASES}
    rec = {c: round(float(((pred == c) & dec & (y == c)).sum() / soporte[c]), 4) if soporte[c] else None for c in CLASES}
    phi = soporte["PHISHING"]
    return {"n": n, "cobertura": round(d / n, 4), "accuracy_entre_decididos": round(float((pred[dec] == y[dec]).mean()), 4) if d else None,
            "recall_efectivo": rec, "soporte": soporte,
            "phishing_decidido_legitimo": {"n": int(((y == "PHISHING") & (pred == "LEGITIMO") & dec).sum()), "de": phi},
            "spam_decidido_legitimo": {"n": int(((y == "SPAM") & (pred == "LEGITIMO") & dec).sum()), "de": soporte["SPAM"]},
            "legitimo_decidido_phishing": {"n": int(((y == "LEGITIMO") & (pred == "PHISHING") & dec).sum()), "de": soporte["LEGITIMO"]},
            "abstenciones_por_clase_predicha": {c: int(((pred == c) & ~dec).sum()) for c in CLASES},
            # filas = clase real; columnas = decidido como LEG/SPAM/PHI o ABSTIENE (suma de cada fila = soporte; permite reconciliar cualquier total, p. ej. los 842 phishing)
            "matriz_con_abstencion": {"columnas": CLASES + ["ABSTIENE"], "filas": {c: [int(((y == c) & dec & (pred == k)).sum()) for k in CLASES] + [int(((y == c) & ~dec).sum())] for c in CLASES}},
            "precision_entre_decididos": {c: (round(float(((y == c) & dec & (pred == c)).sum() / ((pred == c) & dec).sum()), 4) if ((pred == c) & dec).any() else None) for c in CLASES},
            "legitimos_retenidos_o_abstenidos": {"n": int(((y == "LEGITIMO") & ~dec).sum()), "de": soporte["LEGITIMO"]}}


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--config", required=True)
    p.add_argument("--particiones", required=True)
    p.add_argument("--salida", required=True)
    p.add_argument("--umbral-3b", type=float, default=0.295336)
    a = p.parse_args(argv)
    cfg = json.loads(Path(a.config).read_text(encoding="utf-8"))
    limpieza.LIMITE_EXACTO = cfg.get("limite_exacto", limpieza.LIMITE_EXACTO)
    ids = json.loads(Path(a.particiones).read_text(encoding="utf-8"))
    csv.field_size_limit(10**9)
    with (Path(a.config).resolve().parent / cfg["dataset"]).open(encoding="utf-8", newline="") as f:
        filas = [r for r in csv.DictReader(f)]
    train = [r for r in filas if r["id_ejemplo"] in set(ids["train"])]
    val = [r for r in filas if r["id_ejemplo"] in set(ids["val"])]
    grupos = agrupar_relacionados(train, umbral=cfg.get("umbral_grupo", 0.6))
    Xt, yt = [r["texto"] for r in train], np.array([r["etiqueta"] for r in train])
    Xv, yv = [r["texto"] for r in val], np.array([r["etiqueta"] for r in val])
    po, mo = oof(Xt, yt, [grupos[r["id_ejemplo"]] for r in train])
    um = elegir(yt, po, mo)
    um["umbral_3b_elegido_en_validacion"] = dict.fromkeys(CLASES, a.umbral_3b)
    v, clf = ajustar(Xt, yt)
    pv, mv = puntuar(v, clf, Xv)
    idiomas = np.array([detectar_idioma(t) for t in Xv])  # heuristica propia: «indeterminado» = no decidible; el idioma esta confundido con la fuente (ver auditoria)
    IDX = {i: np.flatnonzero(idiomas == i) for i in ("es", "en", "indeterminado")}
    fuentes = np.array([_origen(r) for r in val])
    FIDX = {s: np.flatnonzero(fuentes == s) for s in sorted(set(fuentes))}
    out = {"n_train": len(train), "n_val": len(val), "criterios": {"riesgo_max_oof": RIESGO_MAX, "phishing_a_legitimo_max_oof": PHISHING_LEG_MAX},
           "umbrales": um, "oof_train": {k: evaluar(yt, po, mo, u) for k, u in um.items()}, "validacion": {k: evaluar(yv, pv, mv, u) for k, u in um.items()},
           "validacion_por_idioma": {k: {i: evaluar(yv[ix], pv[ix], mv[ix], u) for i, ix in IDX.items() if len(ix) > 0} for k, u in um.items()},
           "validacion_por_fuente": {k: {s: evaluar(yv[ix], pv[ix], mv[ix], u) for s, ix in FIDX.items()} for k, u in um.items()},
           "aviso": "Umbrales elegidos con predicciones fuera de muestra de train; validacion solo informa. El margen no es una probabilidad."}
    Path(a.salida).parent.mkdir(parents=True, exist_ok=True)
    Path(a.salida).write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
