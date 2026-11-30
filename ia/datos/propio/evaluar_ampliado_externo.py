"""Evaluacion de SENSIBILIDAD A LA FUENTE y EXTERNA EN DOMINIO del modelo ampliado (informativa; NO abre el test sellado de ningun dataset).

  python evaluar_ampliado_externo.py --corrida <ampliado_v1/corrida_1> --asistido <dataset_asistido_v1> --salida informe.json

1. Externa: mensajes de train+val del dataset asistido de 143 (los 21 de su test sellado se excluyen) clasificados con el modelo ampliado y su umbral de abstencion.
2. Dejar una fuente fuera (SPAPHISH, SPEARPHISHMX, NAZARIO): se reentrena con los mismos hiperparametros SIN esa fuente y se mide la exhaustividad sobre ella con el mismo
   umbral (no se vuelve a ajustar). Una caida fuerte indica que el modelo aprendio la fuente y no el concepto.
Las etiquetas del asistido son de un asistente (no humanas): los numeros orientan, no validan.
"""
from __future__ import annotations

import argparse
import csv
import json
import sys
from collections import Counter
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.entrenar import cargar_modelo, construir_pipeline  # noqa: E402
from incidesec_ia.limpieza import _tokens, jaccard, normalizar  # noqa: E402

csv.field_size_limit(10**9)
PELIGRO = {"SPAM", "PHISHING"}


def margen_y_clase(pipe, textos):
    s = np.asarray(pipe.decision_function(textos), dtype=float)
    o = np.sort(s, axis=1)
    return o[:, -1] - o[:, -2], [str(pipe.classes_[i]) for i in s.argmax(axis=1)]


def resumen(real, pred, abst, idioma=None):
    n = len(real)
    dec = [i for i in range(n) if not abst[i]]
    ok = sum(pred[i] == real[i] for i in dec)
    peligrosos = sum(1 for i in dec if real[i] in PELIGRO and pred[i] == "LEGITIMO")
    n_pel = sum(1 for r in real if r in PELIGRO)
    por_clase = {}
    for c in ("LEGITIMO", "SPAM", "PHISHING"):
        idx = [i for i in range(n) if real[i] == c]
        if idx:
            por_clase[c] = {"n": len(idx), "decididos": sum(not abst[i] for i in idx), "correctos": sum((not abst[i]) and pred[i] == c for i in idx),
                            "abstenciones": sum(abst[i] for i in idx), "decididos_como": dict(Counter(pred[i] for i in idx if not abst[i]))}
    return {"n": n, "decididos": len(dec), "cobertura": round(len(dec) / n, 4) if n else None, "exactitud_entre_decididos": round(ok / len(dec), 4) if dec else None,
            "exactitud_forzada_abstencion_es_error": round(ok / n, 4) if n else None, "errores_peligrosos": peligrosos, "spam_o_phishing_reales": n_pel, "por_clase": por_clase}


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--corrida", required=True)
    p.add_argument("--asistido", required=True)
    p.add_argument("--salida", required=True)
    a = p.parse_args(argv)
    corrida = Path(a.corrida)
    pipe, man = cargar_modelo(corrida / "modelo")
    umbral = float(man["umbral_abstencion"])
    informe = {"modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"], "umbral_abstencion": umbral}

    # 1. externa en dominio
    ast = Path(a.asistido)
    part = json.loads((ast / "corrida_1/modelo/particiones.json").read_text(encoding="utf-8"))
    ids = set(part["train"]) | set(part["val"])  # el test (21) queda sellado y fuera
    with open(ast / "dataset_propio_asistido.csv", encoding="utf-8", newline="") as fh:
        filas = [r for r in csv.DictReader(fh) if r["id_ejemplo"] in ids]
    m, pred = margen_y_clase(pipe, [r["texto"] for r in filas])
    abst = [bool(x < umbral) for x in m]
    real = [r["etiqueta"] for r in filas]
    idi = ["en" if "idioma=en" in r["procedencia"] else "es" for r in filas]
    informe["externa_asistido_train_val"] = {"global": resumen(real, pred, abst),
                                             **{f"idioma_{l}": resumen([r for r, i in zip(real, idi) if i == l], [q for q, i in zip(pred, idi) if i == l],
                                                                      [x for x, i in zip(abst, idi) if i == l]) for l in ("es", "en")},
                                             "aviso": "etiquetas de un asistente, n pequeno: orientativo"}

    # 2. dejar una fuente fuera
    cfg = json.loads((corrida / "config_congelada.json").read_text(encoding="utf-8"))
    with open(cfg["dataset"], encoding="utf-8", newline="") as fh:
        ds = list(csv.DictReader(fh))
    # 1b. solapamiento entre los 122 externos y el corpus de entrenamiento/validacion/test del modelo ampliado (exacto y Jaccard por palabras)
    tk = [(_tokens(f["texto"]), normalizar(f["texto"])) for f in ds]
    exactos = near5 = near8 = 0
    for r in filas:
        tr, nr = _tokens(r["texto"]), normalizar(r["texto"])
        mx = max((jaccard(tr, tt) for tt, _ in tk), default=0.0)
        exactos += any(nr == nn for _, nn in tk)
        near5 += mx >= 0.5
        near8 += mx >= 0.8
    informe["solapamiento_externo_vs_corpus_ampliado"] = {"externos": len(filas), "texto_exacto": exactos, "jaccard_ge_0_5": near5, "jaccard_ge_0_8": near8,
                                                          "nota": "el builder excluye por texto exacto normalizado los 210 del dataset asistido; los casi duplicados se informan aqui"}
    for f in ds:
        f["origen"] = f["grupo_escenario"].split(":")[0]
    params = man["parametros"]
    loso = {}
    fuentes = sorted({f["origen"] for f in ds})
    for fuente in fuentes:
        tr = [f for f in ds if f["origen"] != fuente]
        te = [f for f in ds if f["origen"] == fuente]
        mod = construir_pipeline(int(man.get("semilla", 42)), params).fit([f["texto"] for f in tr], [f["etiqueta"] for f in tr])
        mm, pp = margen_y_clase(mod, [f["texto"] for f in te])
        ab = [bool(x < umbral) for x in mm]
        loso[fuente] = {"entrenado_con": len(tr), "evaluado_en": len(te),
                        **resumen([f["etiqueta"] for f in te], pp, ab)}
    informe["dejando_una_fuente_fuera"] = loso
    Path(a.salida).write_text(json.dumps(informe, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({"externa": informe["externa_asistido_train_val"]["global"], "loso": {k: {x: v[x] for x in ("evaluado_en", "cobertura", "exactitud_entre_decididos", "exactitud_forzada_abstencion_es_error")} for k, v in loso.items()}}, indent=1, ensure_ascii=False))


if __name__ == "__main__":
    main()
