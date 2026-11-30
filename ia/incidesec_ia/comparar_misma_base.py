"""Comparacion de ARQUITECTURAS en igualdad de datos: cascada de dos modelos binarios frente a un unico multiclase, entrenados con el MISMO train y evaluados en el MISMO val.

  python -m incidesec_ia.comparar_misma_base --corrida <corrida_multiclase> --salida informe.json [--bootstrap 1000]

Diseno (declarado antes de medir):
- Mismo texto, mismas particiones (`modelo/particiones.json` de la corrida), mismos hiperparametros TF-IDF + LinearSVC que eligio el multiclase por validacion cruzada
  agrupada dentro de train. La cascada NO re-optimiza hiperparametros (no se favorece a ninguna arquitectura).
- Cascada: modelo binario PHISHING vs LEGITIMO y modelo binario SPAM vs LEGITIMO, entrenados con las filas de train de esas clases. Regla de `correo.decidir` con los cuatro
  umbrales elegidos en VALIDACION por `correo.elegir_umbral` (precision >= PRECISION_MIN) sobre todos los mensajes de val (no solo los de su clase). La etapa SPAM se aplica en
  cualquier idioma (el corpus ya contiene SPAM en espanol; la puerta de idioma historica solo existia por falta de datos).
- Multiclase: el de la corrida, con su umbral de abstencion de validacion.
- Particion `val` (nunca `test`). Metricas comunes y bootstrap pareado de `comparar_cascada_multiclase`. Si el IC95 de la diferencia incluye 0 no se declara ganadora.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np

from .comparar_cascada_multiclase import CLASES, _idioma, bootstrap_pareado, resumen
from .correo import PRECISION_MIN, decidir, elegir_umbral
from .entrenar import cargar_modelo, construir_pipeline
from .esquema import CATEGORIA_CONOCIDA
from .evaluar import con_abstencion, margenes
from .importar import leer_filas, sha256_archivo


def _entrenar_binario(train, positivo, params, semilla):
    filas = [f for f in train if f["etiqueta"] in (positivo, "LEGITIMO")]
    return construir_pipeline(semilla, params).fit([f["texto"] for f in filas], [f["etiqueta"] for f in filas])


def _puntaje(pipe, textos, positivo):
    """decision_function con signo: positivo = mas seguro de la clase `positivo`."""
    d = np.asarray(pipe.decision_function(textos), dtype=float)
    return d if list(pipe.classes_)[1] == positivo else -d


def comparar(corrida: Path, n_boot: int) -> dict:
    pipe, man = cargar_modelo(corrida / "modelo")
    cfg = json.loads((corrida / "config_congelada.json").read_text(encoding="utf-8"))
    ruta = Path(cfg["dataset"])
    if sha256_archivo(ruta) != man["sha256_dataset"]:
        raise SystemExit("el dataset cambio desde el entrenamiento")
    filas = {f["id_ejemplo"]: f for f in leer_filas(ruta)}
    part = json.loads((corrida / "modelo" / "particiones.json").read_text(encoding="utf-8"))
    train = [filas[i] for i in part["train"] if i in filas and filas[i]["estado"] == CATEGORIA_CONOCIDA]
    val = [filas[i] for i in part["val"] if i in filas and filas[i]["estado"] == CATEGORIA_CONOCIDA]
    params, semilla = man["parametros"], int(man.get("semilla", 42))
    y = [f["etiqueta"] for f in val]
    textos = [f["texto"] for f in val]
    mp, ms = _entrenar_binario(train, "PHISHING", params, semilla), _entrenar_binario(train, "SPAM", params, semilla)
    sp, ss = _puntaje(mp, textos, "PHISHING"), _puntaje(ms, textos, "SPAM")
    esp = np.array([c == "PHISHING" for c in y]), np.array([c == "SPAM" for c in y]), np.array([c == "LEGITIMO" for c in y])
    u = {"phishing": elegir_umbral(sp, esp[0])["umbral"], "spam": elegir_umbral(ss, esp[1])["umbral"],
         "legitimo_phishing": elegir_umbral(-sp, esp[2])["umbral"], "legitimo_spam": elegir_umbral(-ss, esp[2])["umbral"]}
    dec_a = [decidir(float(a), float(b), u, True) for a, b in zip(sp, ss)]
    pred, marg = margenes(pipe, textos)
    dec_b = [None if d == "ABSTENCION" or d not in CLASES else d for d in con_abstencion(pred, marg, man["umbral_abstencion"])]
    idi = [_idioma(f) for f in val]
    por_idioma = {i: {"n": idi.count(i), "A_cascada": resumen([y[k] for k in range(len(y)) if idi[k] == i], [dec_a[k] for k in range(len(y)) if idi[k] == i]),
                      "B_multiclase": resumen([y[k] for k in range(len(y)) if idi[k] == i], [dec_b[k] for k in range(len(y)) if idi[k] == i])} for i in sorted(set(idi))}
    return {"tipo_comparacion": "arquitecturas con el MISMO train y MISMO val (hiperparametros del multiclase para ambas)", "particion": "val", "n": len(y),
            "dataset_sha256": man["sha256_dataset"], "version_modelo_multiclase": man["version_modelo"], "hiperparametros": params, "precision_min_cascada": PRECISION_MIN,
            "umbrales_cascada_elegidos_en_val": u, "umbral_abstencion_multiclase": man["umbral_abstencion"], "distribucion": {c: y.count(c) for c in CLASES},
            "A_cascada": resumen(y, dec_a), "B_multiclase": resumen(y, dec_b), "por_idioma": por_idioma, "bootstrap_pareado": bootstrap_pareado(y, dec_a, dec_b, n_boot, semilla),
            "aviso": "Los umbrales de la cascada y del multiclase se calibraron en el mismo val que se usa aqui: las dos cifras son optimistas por igual; el test sigue sellado. "
                     "No se atribuye superioridad si el IC95 de la diferencia incluye 0."}


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--corrida", required=True)
    p.add_argument("--salida", required=True)
    p.add_argument("--bootstrap", type=int, default=1000)
    a = p.parse_args(argv)
    inf = comparar(Path(a.corrida), a.bootstrap)
    Path(a.salida).write_text(json.dumps(inf, indent=2, ensure_ascii=False), encoding="utf-8")
    b = inf["bootstrap_pareado"]
    print(json.dumps({"n": inf["n"], "umbrales": inf["umbrales_cascada_elegidos_en_val"],
                      "cascada": {k: inf["A_cascada"][k] for k in ("cobertura", "exactitud_sobre_decididos", "exactitud_forzada", "f1_macro_forzado")},
                      "multiclase": {k: inf["B_multiclase"][k] for k in ("cobertura", "exactitud_sobre_decididos", "exactitud_forzada", "f1_macro_forzado")},
                      "peligrosos": {"A": inf["A_cascada"]["errores_peligrosos"], "B": inf["B_multiclase"]["errores_peligrosos"]},
                      "diferencia_A_menos_B": b["diferencia_A_menos_B"]}, indent=1, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
