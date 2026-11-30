"""Busqueda de hiperparametros de TF-IDF + LinearSVC con validacion cruzada AGRUPADA y robustez entre FUENTES, SOLO dentro de la particion train.

  python -m incidesec_ia.optimizar --config cfg.json --salida <dir> [--semilla 42] [--pliegues 5] [--etapa-a-solo]

Respeta el protocolo (docs/ia/ESTRATEGIA_OPTIMIZACION_2026-12-01.md): usa la MISMA deduplicacion, agrupacion y particion que `experimento.ejecutar`
(semilla = semillas[0] de la configuracion) y NO lee val ni test: la validacion cruzada y la prueba "dejar una fuente fuera" ocurren dentro de train.
  Etapa A: representacion (analyzer, n-gramas, min_df, max_df, sublinear_tf, max_features) con C=1 y class_weight="balanced".
  Etapa B: sobre las mejores representaciones, C, class_weight y loss de LinearSVC.
Criterio PRIMARIO (declarado antes de mirar resultados): F1 macro medio de la validacion cruzada agrupada. SECUNDARIO, solo informativo y para desempatar
(diferencia < 0,005): exactitud balanceada media al dejar fuera cada fuente de `FUENTES_LOSO` (generalizacion a una fuente no vista).
No selecciona ni abre test. Escribe optimizacion.json (todas las configuraciones probadas) y optimizacion.md; los informes no contienen textos."""
from __future__ import annotations

import argparse
import itertools
import json
import re
import time
from pathlib import Path

import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.pipeline import FeatureUnion
from sklearn.metrics import balanced_accuracy_score, f1_score
from sklearn.model_selection import StratifiedGroupKFold
from sklearn.svm import LinearSVC

from .esquema import CATEGORIA_CONOCIDA, etiqueta_combinada
from .importar import leer_filas, sha256_archivo
from . import limpieza
from .limpieza import agrupar_relacionados, deduplicar
from .particion import dividir

FUENTES_LOSO = ("SPAPHISH", "SPEARPHISHMX", "NAZARIO", "NIGERIAN")  # fuentes cuyo contenido se puede predecir con las demas presentes en train
REPRESENTACIONES_A = [
    {"analyzer": "word", "ngram_range": [1, 1], "min_df": 2, "max_df": 1.0, "sublinear_tf": True},
    {"analyzer": "word", "ngram_range": [1, 2], "min_df": 2, "max_df": 1.0, "sublinear_tf": True},
    {"analyzer": "word", "ngram_range": [1, 2], "min_df": 2, "max_df": 1.0, "sublinear_tf": False},
    {"analyzer": "word", "ngram_range": [1, 2], "min_df": 5, "max_df": 1.0, "sublinear_tf": True},
    {"analyzer": "word", "ngram_range": [1, 2], "min_df": 2, "max_df": 0.5, "sublinear_tf": True},
    {"analyzer": "word", "ngram_range": [1, 3], "min_df": 3, "max_df": 1.0, "sublinear_tf": True},
    {"analyzer": "char_wb", "ngram_range": [2, 4], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000},
    {"analyzer": "char_wb", "ngram_range": [3, 5], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000},
    {"analyzer": "char", "ngram_range": [3, 5], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000},
]
_W = {"analyzer": "word", "ngram_range": [1, 2], "min_df": 5, "max_df": 1.0, "sublinear_tf": True}
_CW = {"analyzer": "char_wb", "ngram_range": [3, 5], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000}
_C = {"analyzer": "char", "ngram_range": [3, 5], "min_df": 3, "max_df": 1.0, "sublinear_tf": True, "max_features": 300000}
# Experimento limitado y declarado (hipotesis: palabras y caracteres son complementarios): solo dos uniones, con los mejores C/loss de la etapa B de cada familia.
REPRESENTACIONES_PESOS = [(_CW, 3.0, None, "hinge"), (_C, 3.0, None, "squared_hinge")]  # hipotesis: igualar el aporte de cada fuente por clase (pesos_fuente) mejora el LOSO
REPRESENTACIONES_UNION = [({"union": [_W, _CW]}, 3.0, None, "hinge"), ({"union": [_W, _C]}, 3.0, None, "squared_hinge")]
C_B = [0.03, 0.1, 0.3, 1.0, 3.0, 10.0]
CW_B = [None, "balanced"]
LOSS_B = ["squared_hinge", "hinge"]


def _origen(f) -> str:
    m = re.search(r"origen=([A-Z_]+)", f.get("procedencia", "")) or re.match(r"([A-Z_]+):", f.get("grupo_escenario", ""))
    return m.group(1) if m else "DESCONOCIDO"


def _vec(rep: dict):
    if "union" in rep:  # word + char: sklearn FeatureUnion de dos TfidfVectorizer (cada uno con sus parametros); LinearSVC sigue siendo el unico clasificador
        return FeatureUnion([(f"v{i}", _vec(r)) for i, r in enumerate(rep["union"])])
    return TfidfVectorizer(analyzer=rep["analyzer"], ngram_range=tuple(rep["ngram_range"]), min_df=rep["min_df"], max_df=rep["max_df"], sublinear_tf=rep["sublinear_tf"],
                           lowercase=True, strip_accents="unicode", max_features=rep.get("max_features"), dtype=np.float32)


def _clave(rep: dict) -> str:
    return json.dumps(rep, sort_keys=True)


def pesos_fuente(y, src) -> np.ndarray:
    """Peso por muestra que iguala el aporte de cada fuente DENTRO de cada clase y el de las clases entre si: w = 1 / (n(clase,fuente) * fuentes_de_la_clase), media 1.
    Hipotesis: MeAJOR (60 % de train) domina; si la causa de la mala generalizacion entre fuentes es ese peso, igualar fuentes la reduce. No se usa para elegir el modelo final sin LOSO."""
    y, src = np.asarray(y), np.asarray(src)
    w = np.zeros(len(y), dtype=np.float64)
    for c in set(y):
        m = y == c
        fuentes = set(src[m])
        for s in fuentes:
            k = m & (src == s)
            w[k] = 1.0 / (k.sum() * len(fuentes))
    return w * len(w) / w.sum()


class Particiones:
    """Pliegues agrupados dentro de train y particiones 'sin la fuente s'. Las matrices TF-IDF se calculan una vez por (particion, representacion)."""

    def __init__(self, train, grupos, pliegues, semilla):
        self.X = [f["texto"] for f in train]
        self.y = np.array([f["etiqueta"] for f in train])
        self.src = np.array([_origen(f) for f in train])
        g = [grupos[f["id_ejemplo"]] for f in train]
        k = min(pliegues, min(len({gi for gi, yi in zip(g, self.y) if yi == c}) for c in set(self.y)))
        self.cv = list(StratifiedGroupKFold(n_splits=k, shuffle=True, random_state=semilla).split(self.X, self.y, g))
        self.loso = {s: (np.flatnonzero(self.src != s), np.flatnonzero(self.src == s)) for s in FUENTES_LOSO if (self.src == s).any()}
        self.cache: dict[tuple, tuple] = {}
        self.etiquetas = sorted(set(self.y))

    def matrices(self, nombre, tr, te, rep):
        clave = (nombre, _clave(rep))
        if clave not in self.cache:
            v = _vec(rep)
            Xtr = v.fit_transform([self.X[i] for i in tr])
            self.cache[clave] = (Xtr, v.transform([self.X[i] for i in te]))
        return self.cache[clave]

    def liberar(self, rep=None):
        for k in [k for k in self.cache if rep is None or k[1] != _clave(rep)]:
            del self.cache[k]

    def evaluar(self, rep, C, cw, loss, semilla, con_loso=True, pesos=False) -> dict:
        f1s, accs = [], []
        for i, (tr, te) in enumerate(self.cv):
            Xtr, Xte = self.matrices(f"cv{i}", tr, te, rep)
            pred = LinearSVC(C=C, class_weight=cw, loss=loss, dual=True if loss == "hinge" else "auto", max_iter=20000, random_state=semilla).fit(Xtr, self.y[tr], sample_weight=pesos_fuente(self.y[tr], self.src[tr]) if pesos else None).predict(Xte)
            f1s.append(f1_score(self.y[te], pred, labels=self.etiquetas, average="macro", zero_division=0))
            accs.append(float((pred == self.y[te]).mean()))
        out = {"parametros": {**rep, "C": C, "class_weight": cw, "loss": loss}, "cv_f1_macro_media": float(np.mean(f1s)), "cv_f1_macro_desv": float(np.std(f1s)),
               "cv_accuracy_media": float(np.mean(accs)), "pliegues": len(f1s)}
        if con_loso:
            ba = {}
            for s, (tr, te) in self.loso.items():
                Xtr, Xte = self.matrices(f"loso_{s}", tr, te, rep)
                pred = LinearSVC(C=C, class_weight=cw, loss=loss, dual=True if loss == "hinge" else "auto", max_iter=20000, random_state=semilla).fit(Xtr, self.y[tr], sample_weight=pesos_fuente(self.y[tr], self.src[tr]) if pesos else None).predict(Xte)
                ba[s] = float(balanced_accuracy_score(self.y[te], pred)) if len(set(self.y[te])) > 1 else float((pred == self.y[te]).mean())
            out["loso_exactitud_balanceada"] = ba
            out["loso_media"] = float(np.mean(list(ba.values())))
        return out


def optimizar(cfg_ruta: Path, salida: Path, semilla: int | None = None, pliegues: int = 5, solo_a: bool = False, top_b: int = 2, union: bool = False, pesos: bool = False) -> dict:
    cfg = json.loads(Path(cfg_ruta).read_text(encoding="utf-8"))
    limpieza.LIMITE_EXACTO = cfg.get("limite_exacto", limpieza.LIMITE_EXACTO)
    base = Path(cfg_ruta).resolve().parent
    ruta_ds = (base / cfg["dataset"]).resolve()
    sha = sha256_archivo(ruta_ds)
    if cfg.get("sha256_dataset") and cfg["sha256_dataset"] != sha:
        raise SystemExit("el SHA-256 del dataset no coincide con la configuracion")
    semilla = semilla if semilla is not None else cfg.get("semillas", [42])[0]
    filas = leer_filas(ruta_ds)
    unicas, dedup = deduplicar(filas, etiqueta=etiqueta_combinada)
    if dedup["conflictos_etiqueta"]:
        raise SystemExit("duplicados con etiquetas distintas: resolverlos antes")
    grupos = agrupar_relacionados(unicas, umbral=cfg.get("umbral_grupo", 0.6))
    parts = dividir(unicas, grupos, semilla=cfg.get("semillas", [42])[0], etiqueta=etiqueta_combinada)
    train = [f for f in parts["train"] if f["estado"] == CATEGORIA_CONOCIDA]  # val y test NO se leen
    P = Particiones(train, grupos, pliegues, semilla)
    t0 = time.time()
    res_a = []
    for rep in ([] if (union or pesos) else REPRESENTACIONES_A):
        r = P.evaluar(rep, 1.0, "balanced", "squared_hinge", semilla, con_loso=False)
        res_a.append(r)
        print(f"A {rep['analyzer']:7s} {rep['ngram_range']} min_df={rep['min_df']} max_df={rep['max_df']} sub={rep['sublinear_tf']}: F1cv={r['cv_f1_macro_media']:.4f} +-{r['cv_f1_macro_desv']:.4f} ({time.time()-t0:.0f}s)", flush=True)
        P.liberar()
    mejores = sorted(res_a, key=lambda r: -r["cv_f1_macro_media"])[:top_b]
    res_b = []
    if not solo_a:
        for r in mejores:
            rep = {k: v for k, v in r["parametros"].items() if k not in ("C", "class_weight", "loss")}
            for C, cw, loss in itertools.product(C_B, CW_B, LOSS_B):
                rb = P.evaluar(rep, C, cw, loss, semilla, con_loso=True)
                res_b.append(rb)
                print(f"B {rep['analyzer']} {rep['ngram_range']} C={C} cw={cw} loss={loss}: F1cv={rb['cv_f1_macro_media']:.4f} LOSO={rb['loso_media']:.4f} ({time.time()-t0:.0f}s)", flush=True)
            P.liberar()
    if pesos:
        res_p = [P.evaluar(rep, C, cw, loss, semilla, con_loso=True, pesos=True) for rep, C, cw, loss in REPRESENTACIONES_PESOS]
        (Path(salida)).mkdir(parents=True, exist_ok=True)
        (Path(salida) / "optimizacion_pesos_fuente.json").write_text(json.dumps(res_p, indent=2, ensure_ascii=False), encoding="utf-8")
        for x in res_p: print("PESOS", x["parametros"]["analyzer"], f"F1cv={x['cv_f1_macro_media']:.4f} LOSO={x['loso_media']:.4f} {x['loso_exactitud_balanceada']}", flush=True)
        return {"pesos": res_p}
    if union:
        res_u = [P.evaluar(rep, C, cw, loss, semilla, con_loso=True) for rep, C, cw, loss in REPRESENTACIONES_UNION]
        for rep, _, _, _ in REPRESENTACIONES_UNION: P.liberar(rep)
        (Path(salida)).mkdir(parents=True, exist_ok=True)
        (Path(salida) / "optimizacion_union.json").write_text(json.dumps(res_u, indent=2, ensure_ascii=False), encoding="utf-8")
        for x in res_u: print("UNION", [r["analyzer"] for r in x["parametros"]["union"]], f"F1cv={x['cv_f1_macro_media']:.4f} LOSO={x['loso_media']:.4f}", flush=True)
        return {"union": res_u}
    pool = res_b or res_a
    mejor_cv = max(r["cv_f1_macro_media"] for r in pool)
    empatadas = [r for r in pool if mejor_cv - r["cv_f1_macro_media"] < 0.005]  # indistinguibles por CV: desempata la robustez entre fuentes, luego la menor complejidad (C menor)
    elegido = max(empatadas, key=lambda r: (r.get("loso_media", 0.0), -r["parametros"]["C"])) if res_b else max(pool, key=lambda r: r["cv_f1_macro_media"])
    por_defecto = P.evaluar({"analyzer": "word", "ngram_range": [1, 2], "min_df": 1, "max_df": 1.0, "sublinear_tf": True}, 1.0, None, "squared_hinge", semilla, True)
    inf = {"dataset": str(ruta_ds), "sha256_dataset": sha, "semilla": semilla, "n_train": len(train), "pliegues": P.cv.__len__(),
           "distribucion_train": {c: int((P.y == c).sum()) for c in P.etiquetas}, "fuentes_train": {s: int((P.src == s).sum()) for s in sorted(set(P.src))},
           "etapa_a": res_a, "etapa_b": res_b, "elegido": elegido, "linea_base_parametros_por_defecto": por_defecto,
           "criterio": "F1 macro medio de CV agrupada en train; empates (<0,005) por exactitud balanceada al dejar una fuente fuera y luego C menor",
           "tiempo_s": round(time.time() - t0)}
    Path(salida).mkdir(parents=True, exist_ok=True)
    (Path(salida) / "optimizacion.json").write_text(json.dumps(inf, indent=2, ensure_ascii=False), encoding="utf-8")
    return inf


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--config", required=True)
    p.add_argument("--salida", required=True)
    p.add_argument("--semilla", type=int)
    p.add_argument("--pliegues", type=int, default=5)
    p.add_argument("--etapa-a-solo", action="store_true")
    p.add_argument("--pesos-fuente", action="store_true", help="solo el experimento limitado de pesos por muestra que igualan las fuentes")
    p.add_argument("--union", action="store_true", help="solo el experimento limitado word+char (FeatureUnion); no repite las etapas A y B")
    a = p.parse_args(argv)
    inf = optimizar(a.config, a.salida, a.semilla, a.pliegues, a.etapa_a_solo, union=a.union, pesos=a.pesos_fuente)
    if "elegido" in inf:
        print(json.dumps(inf["elegido"], indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
