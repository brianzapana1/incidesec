"""Metricas de clasificacion, clasificacion selectiva (abstencion por margen), intervalos bootstrap y analisis de errores.

Reglas (docs/ia/AUDITORIA_CIENTIFICA_IA.md §7 y §12):
- Los promedios macro/weighted usan SIEMPRE el conjunto fijo de clases aprobadas, nunca la union de lo predicho.
- La abstencion no es una clase: con abstencion se reporta cobertura + metricas sobre los casos cubiertos.
- El margen top1-top2 de LinearSVC es una distancia al hiperplano, NO una probabilidad calibrada.
Produce informes; no declara aprobado ningun modelo. Nunca incluye textos de los casos."""
from __future__ import annotations

import random
from collections import Counter

import numpy as np
from sklearn.metrics import accuracy_score, confusion_matrix, precision_recall_fscore_support

from .esquema import ABSTENCION_V2


def metricas(y_true, y_pred, etiquetas) -> dict:
    """etiquetas: clases aprobadas (orden fijo). Predicciones fuera de ese conjunto (p. ej. ABSTENCION) cuentan como error."""
    etiquetas = list(etiquetas)
    p, r, f, s = precision_recall_fscore_support(y_true, y_pred, labels=etiquetas, average=None, zero_division=0)
    _, _, fw, _ = precision_recall_fscore_support(y_true, y_pred, labels=etiquetas, average="weighted", zero_division=0)
    cm = confusion_matrix(y_true, y_pred, labels=etiquetas)
    filas = cm.sum(axis=1, keepdims=True)
    norm = np.divide(cm, filas, out=np.zeros_like(cm, dtype=float), where=filas > 0)
    return {
        "etiquetas": etiquetas,
        "n": len(y_true),
        "accuracy": float(accuracy_score(y_true, y_pred)) if y_true else None,
        "f1_macro": float(np.mean(f)) if etiquetas else None,
        "f1_weighted": float(fw),
        "precision_macro": float(np.mean(p)),
        "recall_macro": float(np.mean(r)),
        "por_clase": {e: {"precision": float(p[i]), "recall": float(r[i]), "f1": float(f[i]), "soporte": int(s[i])}
                      for i, e in enumerate(etiquetas)},
        "matriz_confusion": cm.tolist(),
        "matriz_normalizada_por_fila": [[round(float(v), 6) for v in fila] for fila in norm],
        "predichas_fuera_de_clases": int(sum(1 for x in y_pred if x not in etiquetas)),
    }


def margenes(pipe, textos):
    """(predicciones, margen top1-top2 de decision_function). Caso binario: 2*|score| (distancia entre las dos clases)."""
    s = np.asarray(pipe.decision_function(textos))
    clases = pipe.classes_
    if s.ndim == 1:
        return [clases[1] if v > 0 else clases[0] for v in s], [float(2 * abs(v)) for v in s]
    orden = np.sort(s, axis=1)
    return [clases[i] for i in s.argmax(axis=1)], [float(v) for v in (orden[:, -1] - orden[:, -2])]


def aportes(pipe, texto: str, k: int = 8) -> list[dict]:
    """Terminos del PROPIO texto que mas aportan al margen de la prediccion (TF-IDF x diferencia de pesos top1-top2 de LinearSVC).

    Es exacto: suma(aportes de todos los terminos) + diferencia de interceptos = margen. Es un indicio del comportamiento lineal
    del modelo, no una prueba causal de que el incidente sea de esa clase. Solo salen n-gramas presentes en el texto recibido
    (nunca ejemplos ni vocabulario de entrenamiento)."""
    x = pipe.named_steps["tfidf"].transform([texto])
    clf = pipe.named_steps["clf"]
    w, b = np.asarray(clf.coef_), np.asarray(clf.intercept_)
    if w.shape[0] == 1:  # binario: margen = 2*|w.x+b|; el signo indica la clase predicha
        s = float((x @ w[0])[0] + b[0])
        dif = 2 * (1 if s > 0 else -1) * w[0]
    else:
        orden = np.argsort(np.asarray(clf.decision_function(x))[0])
        dif = w[orden[-1]] - w[orden[-2]]
    nombres = pipe.named_steps["tfidf"].get_feature_names_out()
    filas = [(nombres[j], float(v * dif[j])) for j, v in zip(x.indices, x.data)]
    filas.sort(key=lambda t: -abs(t[1]))
    return [{"termino": t, "aporte": round(a, 6)} for t, a in filas[:k]]


def con_abstencion(pred, marg, umbral):
    return [ABSTENCION_V2 if m < umbral else p for p, m in zip(pred, marg)]


def cobertura_riesgo(y_true, pred, marg, umbrales) -> list[dict]:
    """Cobertura = fraccion que NO se abstiene; riesgo = tasa de error dentro de lo cubierto (None si no hay cubiertos)."""
    filas = []
    for u in umbrales:
        cub = [(t, p) for t, p, m in zip(y_true, pred, marg) if m >= u]
        filas.append({"umbral": u, "cobertura": len(cub) / len(y_true) if y_true else 0.0,
                      "riesgo": (sum(t != p for t, p in cub) / len(cub)) if cub else None})
    return filas


def umbrales_candidatos(marg) -> list[float]:
    """0 (sin abstencion) y cada margen observado: la curva completa de cobertura/riesgo."""
    return sorted({0.0, *(round(m, 6) for m in marg)})


def elegir_umbral(y_true, pred, marg, riesgo_max=None, cobertura_min=None) -> dict:
    """Elige el umbral SOLO con datos de desarrollo (validacion), con un criterio declarado antes de la corrida.
    riesgo_max: menor umbral (= mayor cobertura) cuyo riesgo <= riesgo_max. cobertura_min: mayor umbral con cobertura >= minima
    (= menor riesgo posible). Sin criterio: umbral 0 (sin abstencion). Si nada cumple, se informa y se usa 0."""
    if riesgo_max is not None and cobertura_min is not None:
        raise ValueError("declare un solo criterio: riesgo_max o cobertura_min")
    curva = cobertura_riesgo(y_true, pred, marg, umbrales_candidatos(marg))
    if riesgo_max is None and cobertura_min is None:
        return {"umbral": 0.0, "criterio": "ninguno (sin abstencion)", "cumple": True, "curva": curva}
    if riesgo_max is not None:
        ok = [c for c in curva if c["riesgo"] is not None and c["riesgo"] <= riesgo_max]
        mejor = min(ok, key=lambda c: c["umbral"]) if ok else None
        criterio = f"riesgo_max={riesgo_max}"
    else:
        ok = [c for c in curva if c["cobertura"] >= cobertura_min]
        mejor = max(ok, key=lambda c: c["umbral"]) if ok else None
        criterio = f"cobertura_min={cobertura_min}"
    return {"umbral": mejor["umbral"] if mejor else 0.0, "criterio": criterio, "cumple": mejor is not None, "curva": curva}


def selectiva(y_true, pred, marg, umbral, etiquetas) -> dict:
    """Clasificacion selectiva: cobertura, riesgo y metricas solo sobre los casos cubiertos (margen >= umbral)."""
    cub = [i for i, m in enumerate(marg) if m >= umbral]
    yt, yp = [y_true[i] for i in cub], [pred[i] for i in cub]
    return {"umbral": umbral, "n": len(y_true), "cubiertos": len(cub),
            "cobertura": len(cub) / len(y_true) if y_true else 0.0,
            "riesgo": (sum(a != b for a, b in zip(yt, yp)) / len(cub)) if cub else None,
            "metricas_cubiertos": metricas(yt, yp, etiquetas) if cub else None}


def tasa_abstencion(marg, umbral) -> float | None:
    return (sum(m < umbral for m in marg) / len(marg)) if marg else None


def bootstrap_ic(y_true, y_pred, etiquetas, n=1000, semilla=42, nivel=0.95) -> dict:
    """Intervalo percentil bootstrap (remuestreo de casos) para F1 macro y exactitud. Con n pequeno el intervalo es ancho: se reporta."""
    if not y_true:
        return {"n_remuestreos": 0}
    rng = random.Random(semilla)
    idx = range(len(y_true))
    f1s, accs = [], []
    for _ in range(n):
        m = [rng.choice(idx) for _ in idx]
        yt, yp = [y_true[i] for i in m], [y_pred[i] for i in m]
        _, _, f, _ = precision_recall_fscore_support(yt, yp, labels=list(etiquetas), average=None, zero_division=0)
        f1s.append(float(np.mean(f)))
        accs.append(sum(a == b for a, b in zip(yt, yp)) / len(yt))
    a = (1 - nivel) / 2

    def ic(v):
        return [float(np.quantile(v, a)), float(np.quantile(v, 1 - a))]

    return {"n_remuestreos": n, "semilla": semilla, "nivel": nivel, "f1_macro": ic(f1s), "accuracy": ic(accs)}


def errores(ids, y_true, y_pred, marg, max_lista=50) -> dict:
    """Pares (real -> predicha) mas confundidos y lista de ids mal clasificados con su margen (sin textos)."""
    pares = Counter((t, p) for t, p in zip(y_true, y_pred) if t != p)
    mal = sorted(({"id": i, "real": t, "predicha": p, "margen": round(m, 6)} for i, t, p, m in zip(ids, y_true, y_pred, marg) if t != p),
                 key=lambda x: (-x["margen"], x["id"]))
    return {"pares_mas_confundidos": [{"real": t, "predicha": p, "n": n} for (t, p), n in pares.most_common(10)],
            "errores_con_margen_alto_primero": mal[:max_lista], "total_errores": len(mal)}


def distribucion(etiquetas_por_particion: dict[str, list[str]]) -> dict:
    return {p: dict(sorted(Counter(v).items())) for p, v in etiquetas_por_particion.items()}
