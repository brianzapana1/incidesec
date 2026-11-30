"""Analisis de un candidato ya entrenado sobre SU particion de validacion (nunca test): metricas por fuente e idioma, errores peligrosos, curva cobertura-error,
tamano del modelo y del vocabulario, tiempo de carga e inferencia y memoria.

  python -m incidesec_ia.analizar_candidato --corrida <dir_corrida> --dataset <dataset_ampliado.csv> --salida <analisis.json>

Lee modelo/particiones.json para saber que ids son de validacion; el modelo se carga con cargar_modelo (verifica el SHA-256 del manifiesto). No abre test, no guarda textos.
Error PELIGROSO = un mensaje PHISHING que el modelo decide como LEGITIMO (sin abstencion y, por separado, con el umbral de abstencion del manifiesto)."""
from __future__ import annotations

import argparse
import json
import re
import statistics
import time
import tracemalloc
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
from sklearn.metrics import balanced_accuracy_score, confusion_matrix, precision_recall_fscore_support

from .entrenar import cargar_modelo
from .evaluar import margenes
from .importar import leer_filas

CLASES = ["LEGITIMO", "SPAM", "PHISHING"]


def _origen(f) -> str:
    m = re.search(r"origen=([A-Z_]+)", f.get("procedencia", ""))
    return m.group(1) if m else "DESCONOCIDO"


def _idioma(f) -> str:
    m = re.search(r"idioma=(\w\w)", f.get("procedencia", ""))
    return m.group(1) if m else "??"


def _metricas(y, p) -> dict:
    pr, rc, f1, sop = precision_recall_fscore_support(y, p, labels=CLASES, zero_division=0)
    pres = [i for i, s in enumerate(sop) if s > 0]  # macro solo sobre las clases con soporte en el subconjunto
    return {"n": len(y), "accuracy": float(np.mean(np.array(y) == np.array(p))), "balanced_accuracy": float(balanced_accuracy_score(y, p)),
            "precision_macro": float(np.mean([pr[i] for i in pres])), "recall_macro": float(np.mean([rc[i] for i in pres])), "f1_macro": float(np.mean([f1[i] for i in pres])),
            "por_clase": {CLASES[i]: {"precision": float(pr[i]), "recall": float(rc[i]), "f1": float(f1[i]), "soporte": int(sop[i])} for i in range(3)},
            "clases_con_soporte": [CLASES[i] for i in pres]}


def analizar(corrida: Path, dataset: Path) -> dict:
    t0 = time.perf_counter()
    pipe, man = cargar_modelo(Path(corrida) / "modelo")
    carga_s = time.perf_counter() - t0
    ids_val = set(json.loads((Path(corrida) / "modelo" / "particiones.json").read_text(encoding="utf-8"))["val"])
    val = [f for f in leer_filas(Path(dataset)) if f["id_ejemplo"] in ids_val]
    X, y = [f["texto"] for f in val], [f["etiqueta"] for f in val]
    pred, marg = margenes(pipe, X)
    marg = np.array(marg)
    umbral = float(man["umbral_abstencion"])
    out = {"version_modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"], "estado": man["estado"], "n_val": len(val), "umbral_abstencion": umbral,
           "parametros": man["parametros"], "sin_abstencion": _metricas(y, pred)}
    out["matriz_sin_abstencion"] = {"filas_real_columnas_pred": CLASES, "valores": confusion_matrix(y, pred, labels=CLASES).tolist()}
    for nombre, clave in (("por_fuente", _origen), ("por_idioma", _idioma)):
        grupos = defaultdict(list)
        for i, f in enumerate(val):
            grupos[clave(f)].append(i)
        out[nombre] = {g: _metricas([y[i] for i in ix], [pred[i] for i in ix]) for g, ix in sorted(grupos.items())}
    arr_y, arr_p = np.array(y), np.array(pred)
    peligrosos = (arr_y == "PHISHING") & (arr_p == "LEGITIMO")
    cubierto = marg >= umbral
    out["errores_peligrosos"] = {"phishing_decidido_como_legitimo_sin_abstencion": int(peligrosos.sum()), "denominador_phishing": int((arr_y == "PHISHING").sum()),
                                 "tasa_sin_abstencion": float(peligrosos.sum() / max(1, (arr_y == "PHISHING").sum())),
                                 "con_umbral": int((peligrosos & cubierto).sum()), "tasa_con_umbral": float((peligrosos & cubierto).sum() / max(1, (arr_y == "PHISHING").sum())),
                                 "legitimo_decidido_como_phishing_sin_abstencion": int(((arr_y == "LEGITIMO") & (arr_p == "PHISHING")).sum())}
    curva = []
    for q in (0.0, 0.1, 0.2, 0.3, 0.5, 0.7, 0.9):
        u = float(np.quantile(marg, q)) if q else 0.0
        c = marg >= u
        curva.append({"umbral": round(u, 4), "cobertura": float(c.mean()), "accuracy_entre_cubiertos": float((arr_y[c] == arr_p[c]).mean()) if c.any() else None,
                      "riesgo_entre_cubiertos": float((arr_y[c] != arr_p[c]).mean()) if c.any() else None})
    out["curva_cobertura_error"] = curva
    c = cubierto
    out["con_abstencion"] = {"cobertura": float(c.mean()), "abstenciones": int((~c).sum()), "accuracy_entre_cubiertos": float((arr_y[c] == arr_p[c]).mean()), "metricas_cubiertos": _metricas(list(arr_y[c]), list(arr_p[c]))}
    # recursos
    vec = pipe.steps[0][1] if hasattr(pipe, "steps") else None
    modelo_bytes = (Path(corrida) / "modelo" / "modelo.joblib").stat().st_size
    tracemalloc.start()
    tiempos = []
    muestra = X[:200]
    for t in muestra:
        s = time.perf_counter(); pipe.decision_function([t]); tiempos.append((time.perf_counter() - s) * 1000)
    pico = tracemalloc.get_traced_memory()[1]
    tracemalloc.stop()
    out["recursos"] = {"modelo_joblib_bytes": modelo_bytes, "vocabulario": int(len(getattr(vec, "vocabulary_", {}) or {})) if vec is not None and hasattr(vec, "vocabulary_") else None,
                       "tiempo_carga_s": round(carga_s, 3), "inferencia_ms_mediana": round(statistics.median(tiempos), 2), "inferencia_ms_p95": round(sorted(tiempos)[int(.95 * len(tiempos))], 2),
                       "pico_memoria_inferencia_python_mb": round(pico / 1048576, 1), "mensajes_medidos": len(muestra)}
    return out


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--corrida", required=True)
    p.add_argument("--dataset", required=True)
    p.add_argument("--salida", required=True)
    a = p.parse_args(argv)
    r = analizar(Path(a.corrida), Path(a.dataset))
    Path(a.salida).write_text(json.dumps(r, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: r[k] for k in ("version_modelo", "n_val", "errores_peligrosos", "recursos")}, indent=1))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
