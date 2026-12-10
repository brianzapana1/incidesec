"""Experimento reproducible de clasificacion con la taxonomia v2 (docs/ia/GUIA_PRIMER_EXPERIMENTO.md).

  python -m incidesec_ia.experimento ejecutar   --config cfg.json --salida <dir> [--permitir-prueba]
  python -m incidesec_ia.experimento abrir-test --corrida <dir> [--sellos <dir>]

ejecutar: valida y verifica el SHA-256 del dataset, deduplica, agrupa, particiona sin fuga (o usa una particion fija), elige
hiperparametros SOLO con validacion cruzada agrupada dentro de train, entrena, elige el umbral de abstencion SOLO en validacion con un
criterio declarado en la configuracion, compara con lineas base y escribe modelo, manifiesto, informe de validacion y graficas.
abrir-test: evalua UNA sola vez la particion de test con el diseno congelado y deja un sello por version de dataset; un segundo
intento (o un nuevo 'ejecutar' sobre el mismo dataset) aborta. El sello es evidencia de procedimiento, no una garantia criptografica.
Entrenamiento: solo casos CATEGORIA_CONOCIDA. EVIDENCIA_INSUFICIENTE y FUERA_DE_ALCANCE se usan para medir la abstencion.
Los informes nunca contienen textos de los casos."""
from __future__ import annotations

import argparse
import hashlib
import itertools
import json
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

from sklearn.model_selection import StratifiedGroupKFold
from sklearn.metrics import f1_score

from . import graficas, limpieza
from .entrenar import (BaselinePalabrasClave, pesos_muestra, baseline_complement_nb, baseline_estratificado, baseline_mayoritario,
                       cargar_modelo, construir_pipeline, guardar)
from .esquema import (CATEGORIA_CONOCIDA, CATEGORIAS_V2, EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE, TIPO_PRUEBA, VERSION_TAXONOMIA,
                      etiqueta_combinada, exigir_valido_v2)
from .evaluar import (bootstrap_ic, distribucion, elegir_umbral, errores, margenes, metricas, selectiva, tasa_abstencion)
from .importar import leer_filas, sha256_archivo
from .limpieza import agrupar_relacionados, deduplicar
from .particion import PARTICIONES, dividir, verificar_fuga
from .preprocesado import PREPROCESADOS, sha256_preprocesado

RAIZ_IA = Path(__file__).resolve().parents[1]
SELLOS_POR_DEFECTO = RAIZ_IA / "salidas" / "sellos"
REJILLA_POR_DEFECTO = {"C": [0.1, 1.0, 10.0], "ngram_range": [[1, 1], [1, 2]], "min_df": [1, 2], "class_weight": [None, "balanced"]}
AVISO_ENSAYO = ("DATOS SINTETICOS DE ENSAYO (SINTETICO_PRUEBA): esta corrida solo demuestra que el pipeline funciona. "
                "Sus cifras NO son resultados cientificos ni describen ningun corpus real.")


class Abortado(RuntimeError):
    """Condicion que invalida el experimento (fuga, hash distinto, test ya abierto...)."""


def _sha256_texto(t: str) -> str:
    return hashlib.sha256(t.encode("utf-8")).hexdigest()


def _json(ruta: Path, datos) -> str:
    t = json.dumps(datos, indent=2, ensure_ascii=False, sort_keys=True)
    ruta.write_text(t, encoding="utf-8")
    return _sha256_texto(t)


def entorno() -> dict:
    """Commit de codigo (y si hay cambios sin confirmar) y pip freeze del interprete usado."""
    def run(*a):
        try:
            return subprocess.run(a, capture_output=True, text=True, timeout=60, cwd=RAIZ_IA).stdout.strip()
        except (OSError, subprocess.SubprocessError):
            return ""
    commit = run("git", "rev-parse", "HEAD") or None
    sucio = bool(run("git", "status", "--porcelain", "--", ".")) if commit else None
    freeze = run(sys.executable, "-m", "pip", "freeze")
    return {"commit_codigo": commit, "codigo_con_cambios_sin_confirmar": sucio, "pip_freeze": freeze,
            "sha256_pip_freeze": _sha256_texto(freeze), "interprete": sys.version.split()[0]}


def _combinaciones(rejilla: dict) -> list[dict]:
    claves = sorted(rejilla)
    return [dict(zip(claves, v)) for v in itertools.product(*(rejilla[k] for k in claves))]


def seleccionar_hiperparametros(filas_train, grupos, etiquetas, semillas, pliegues, rejilla, pesos=None) -> dict:
    """Validacion cruzada estratificada y AGRUPADA solo dentro de train. Criterio: F1 macro medio (empate: primera de la rejilla)."""
    X = [f["texto"] for f in filas_train]
    y = [f["etiqueta"] for f in filas_train]
    g = [grupos[f["id_ejemplo"]] for f in filas_train]
    grupos_por_clase = {c: len({gi for gi, yi in zip(g, y) if yi == c}) for c in set(y)}
    k = min(pliegues, min(grupos_por_clase.values()))
    if k < 2:
        return {"posible": False, "motivo": f"alguna clase tiene menos de 2 grupos en train ({grupos_por_clase})",
                "elegidos": {}, "resultados": []}
    resultados = []
    for combo in _combinaciones(rejilla):
        f1s, fallos = [], 0
        for s in semillas:
            for tr, te in StratifiedGroupKFold(n_splits=k, shuffle=True, random_state=s).split(X, y, g):
                ytr = [y[i] for i in tr]
                if len(set(ytr)) < 2:
                    fallos += 1
                    continue
                pipe = construir_pipeline(s, combo).fit([X[i] for i in tr], ytr, **({"clf__sample_weight": [pesos[i] for i in tr]} if pesos else {}))
                f1s.append(float(f1_score([y[i] for i in te], pipe.predict([X[i] for i in te]), labels=etiquetas,
                                          average="macro", zero_division=0)))
        media = sum(f1s) / len(f1s) if f1s else None
        desv = (sum((v - media) ** 2 for v in f1s) / len(f1s)) ** 0.5 if f1s else None
        resultados.append({"parametros": combo, "f1_macro_media": media, "f1_macro_desv": desv, "pliegues_validos": len(f1s),
                           "pliegues_fallidos": fallos})
    validos = [r for r in resultados if r["f1_macro_media"] is not None]
    mejor = max(validos, key=lambda r: r["f1_macro_media"]) if validos else None
    return {"posible": mejor is not None, "pliegues": k, "semillas": semillas, "elegidos": mejor["parametros"] if mejor else {},
            "resultados": resultados}


def _baselines(train, semilla, parametros, palabras_clave):
    X, y = [f["texto"] for f in train], [f["etiqueta"] for f in train]
    b = {"mayoritario": baseline_mayoritario().fit(X, y), "estratificado_azar": baseline_estratificado(semilla).fit(X, y),
         "tfidf_complement_nb": baseline_complement_nb(parametros).fit(X, y)}
    if palabras_clave:
        b["palabras_clave"] = BaselinePalabrasClave(palabras_clave)
    return b


def evaluar_particion(pipe, filas, umbral, etiquetas, baselines, semilla, n_bootstrap) -> dict:
    """Informe de una particion: sin abstencion, selectivo, abstencion frente a juicios humanos, baselines, bootstrap, errores, corpus."""
    cls = [f for f in filas if f["estado"] == CATEGORIA_CONOCIDA]
    ids, X, y = [f["id_ejemplo"] for f in cls], [f["texto"] for f in cls], [f["etiqueta"] for f in cls]
    inf = {"n_total": len(filas), "n_categoria_conocida": len(cls)}
    if cls:
        pred, marg = margenes(pipe, X)
        inf["sin_abstencion"] = metricas(y, pred, etiquetas)
        inf["selectiva"] = selectiva(y, pred, marg, umbral, etiquetas)
        inf["bootstrap_sin_abstencion"] = bootstrap_ic(y, pred, etiquetas, n_bootstrap, semilla)
        inf["errores"] = errores(ids, y, pred, marg)
        inf["baselines"] = {k: metricas(y, list(b.predict(X)), etiquetas) for k, b in baselines.items()}
        inf["por_corpus"] = {}
        for c in sorted({f["corpus"] for f in cls}):
            sel = [i for i, f in enumerate(cls) if f["corpus"] == c]
            inf["por_corpus"][c] = metricas([y[i] for i in sel], [pred[i] for i in sel], etiquetas)
        if any(f.get("ambiguo") for f in cls):
            amb = [i for i, f in enumerate(cls) if str(f.get("ambiguo", "")).upper() == "SI"]
            inf["casos_ambiguos"] = {"n": len(amb), "accuracy": (sum(y[i] == pred[i] for i in amb) / len(amb)) if amb else None}
        inf["_curva"] = (y, pred, marg)
    for estado in (EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE):
        sub = [f["texto"] for f in filas if f["estado"] == estado]
        inf[f"abstencion_en_{estado}"] = {"n": len(sub), "tasa_abstencion": tasa_abstencion(margenes(pipe, sub)[1], umbral) if sub else None}
    if cls:
        inf["abstencion_en_CATEGORIA_CONOCIDA"] = {"n": len(cls), "tasa_abstencion": tasa_abstencion(inf["_curva"][2], umbral)}
    return inf


def _md_metricas(m, titulo) -> list[str]:
    if not m:
        return [f"### {titulo}", "", "Sin casos.", ""]
    l = [f"### {titulo}", "", f"n = {m['n']} · accuracy = {m['accuracy']:.4f} · F1 macro = {m['f1_macro']:.4f} · F1 weighted = {m['f1_weighted']:.4f}",
         "", "| clase | precision | recall | F1 | soporte |", "|---|---|---|---|---|"]
    l += [f"| {e} | {v['precision']:.4f} | {v['recall']:.4f} | {v['f1']:.4f} | {v['soporte']} |" for e, v in m["por_clase"].items()]
    l += ["", "Matriz de confusion (filas = real, columnas = prediccion; orden: " + ", ".join(m["etiquetas"]) + ")", "", "```"]
    l += [" ".join(f"{c:4d}" for c in fila) for fila in m["matriz_confusion"]]
    l += ["```", ""]
    if m["predichas_fuera_de_clases"]:
        l += [f"Predicciones fuera de las clases evaluadas (p. ej. ABSTENCION de palabras clave): {m['predichas_fuera_de_clases']}", ""]
    return l


def a_markdown(inf: dict, titulo: str) -> str:
    l = [f"# {titulo}", ""]
    if inf.get("datos_ensayo"):
        l += [f"> **{AVISO_ENSAYO}**", ""]
    l += ["> Generado automaticamente a partir de la corrida; requiere interpretacion humana. El margen de LinearSVC no es una probabilidad.", "",
          f"- Particion: `{inf['particion']}` · version de modelo `{inf['version_modelo']}` · taxonomia `{inf['version_taxonomia']}`",
          f"- SHA-256 dataset `{inf['sha256_dataset']}` · SHA-256 modelo `{inf['sha256_modelo']}` · commit `{inf.get('commit_codigo')}`",
          f"- Umbral de abstencion (elegido en validacion, criterio `{inf['criterio_abstencion']}`): {inf['umbral_abstencion']:.6f}",
          f"- Casos: {inf['n_total']} (CATEGORIA_CONOCIDA: {inf['n_categoria_conocida']})", ""]
    if "sin_abstencion" in inf:
        sel = inf["selectiva"]
        b = inf["bootstrap_sin_abstencion"]
        l += ["## Resumen", "",
              "| sistema | F1 macro | F1 weighted | accuracy |", "|---|---|---|---|",
              f"| TF-IDF + LinearSVC (sin abstencion) | {inf['sin_abstencion']['f1_macro']:.4f} | {inf['sin_abstencion']['f1_weighted']:.4f} | {inf['sin_abstencion']['accuracy']:.4f} |"]
        l += [f"| baseline {k} | {m['f1_macro']:.4f} | {m['f1_weighted']:.4f} | {m['accuracy']:.4f} |" for k, m in inf["baselines"].items()]
        l += ["", f"IC bootstrap 95 % ({b['n_remuestreos']} remuestreos, semilla {b['semilla']}): F1 macro [{b['f1_macro'][0]:.4f}, {b['f1_macro'][1]:.4f}] · "
                  f"accuracy [{b['accuracy'][0]:.4f}, {b['accuracy'][1]:.4f}]", "",
              f"Clasificacion selectiva: cobertura {sel['cobertura']:.4f} ({sel['cubiertos']}/{sel['n']}), riesgo "
              + ("n/a" if sel["riesgo"] is None else f"{sel['riesgo']:.4f}"), ""]
        l += ["## Abstencion frente a los juicios humanos", "", "| estado humano | n | tasa de abstencion del modelo |", "|---|---|---|"]
        for e in ("CATEGORIA_CONOCIDA", EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE):
            a = inf.get(f"abstencion_en_{e}") or {}
            l.append(f"| {e} | {a.get('n', 0)} | " + ("n/a" if a.get("tasa_abstencion") is None else f"{a['tasa_abstencion']:.4f}") + " |")
        l += ["", "## Distribucion de clases por particion", "", "```", json.dumps(inf["distribucion"], indent=1, ensure_ascii=False), "```", ""]
        l += _md_metricas(inf["sin_abstencion"], "Modelo sin abstencion")
        l += _md_metricas((inf["selectiva"] or {}).get("metricas_cubiertos"), "Modelo con abstencion (solo casos cubiertos)")
        for k, m in inf["baselines"].items():
            l += _md_metricas(m, f"Baseline {k}")
        for c, m in inf["por_corpus"].items():
            l += _md_metricas(m, f"Corpus {c}")
        e = inf["errores"]
        l += ["## Analisis de errores", "", f"Total de errores (sin abstencion): {e['total_errores']}", "", "| real | predicha | n |", "|---|---|---|"]
        l += [f"| {p['real']} | {p['predicha']} | {p['n']} |" for p in e["pares_mas_confundidos"]]
        l += ["", "Errores con mayor margen (los mas 'seguros' y equivocados; revisar a mano por id):", ""]
        l += [f"- `{x['id']}` real {x['real']} -> {x['predicha']} (margen {x['margen']})" for x in e["errores_con_margen_alto_primero"][:15]]
        l.append("")
    l += ["## Limitaciones", ""] + [f"- {x}" for x in inf.get("limitaciones", [])] + [""]
    if inf.get("graficas"):
        l += ["## Graficas", ""] + [f"- `{k}` SHA-256 `{v}`" for k, v in inf["graficas"].items()] + [""]
    return "\n".join(l)


def _limitaciones(inf, etiquetas, categorias=CATEGORIAS_V2) -> list[str]:
    out = []
    sop = (inf.get("sin_abstencion") or {}).get("por_clase", {})
    pocas = [e for e, v in sop.items() if v["soporte"] < 5]
    if pocas:
        out.append(f"Clases con menos de 5 casos en esta particion (metricas por clase muy inestables): {', '.join(pocas)}")
    if inf["n_categoria_conocida"] < 50:
        out.append(f"Solo {inf['n_categoria_conocida']} casos evaluables: diferencias pequenas entre sistemas no son interpretables (ver IC bootstrap).")
    faltan = [c for c in categorias if c not in etiquetas]
    if faltan:
        out.append(f"Categorias declaradas sin casos en el dataset (no evaluadas): {', '.join(faltan)}")
    out.append("Una sola anotacion final por caso; el acuerdo entre evaluadores se informa aparte (anotacion.py acuerdo).")
    return out


def _graficas(inf, salida: Path, prefijo: str, titulo: str) -> dict:
    out = {}
    if "sin_abstencion" not in inf:
        return out
    m = inf["sin_abstencion"]
    for nombre, svg in ((f"{prefijo}_matriz_normalizada.svg", graficas.matriz_confusion(m["etiquetas"], m["matriz_normalizada_por_fila"], m["matriz_confusion"], titulo)),
                        (f"{prefijo}_cobertura_riesgo.svg", graficas.cobertura_riesgo(inf["curva_cobertura_riesgo"], inf["umbral_abstencion"], titulo))):
        (salida / nombre).write_text(svg, encoding="utf-8")
        out[nombre] = _sha256_texto(svg)
    return out


def _cargar_particion_fija(ruta: Path, unicas, quitados) -> dict:
    datos = json.loads(ruta.read_text(encoding="utf-8"))
    ids = datos.get("ids", datos)
    por_id = {f["id_ejemplo"]: f for f in unicas}
    listados = [i for p in PARTICIONES for i in ids.get(p, [])]
    if len(listados) != len(set(listados)):
        raise Abortado("la particion fija repite ids entre particiones")
    desconocidos = set(listados) - set(por_id) - set(quitados)
    if desconocidos:
        raise Abortado(f"la particion fija tiene {len(desconocidos)} ids que no estan en el dataset")
    sin_part = set(por_id) - set(listados)
    if sin_part:
        raise Abortado(f"{len(sin_part)} casos del dataset no tienen particion")
    return {p: [por_id[i] for i in ids.get(p, []) if i in por_id] for p in PARTICIONES}


def ejecutar(ruta_config, salida, permitir_prueba=False, sellos=SELLOS_POR_DEFECTO) -> dict:
    ruta_config = Path(ruta_config).resolve()
    cfg = json.loads(ruta_config.read_text(encoding="utf-8"))
    limpieza.LIMITE_EXACTO = cfg.get("limite_exacto", limpieza.LIMITE_EXACTO)  # corpus grandes: MinHash-LSH desde este tamano (constante en la configuracion congelada)
    base = ruta_config.parent
    ruta_ds = (base / cfg["dataset"]).resolve()
    sha = sha256_archivo(ruta_ds)
    filas = leer_filas(ruta_ds)
    prep = cfg.get("preprocesado")  # opcional: misma limpieza en ENTRENAMIENTO y, por el manifiesto, en INFERENCIA (D-IA-COR-05); sin el campo, texto tal cual
    if prep is not None:
        if prep not in PREPROCESADOS:
            raise Abortado("preprocesado desconocido en la configuracion")
        for f in filas:
            f["texto"] = PREPROCESADOS[prep](f["texto"])
    categorias = tuple(cfg.get("categorias") or CATEGORIAS_V2)  # tarea independiente: etiquetas ORIGINALES declaradas en la configuracion
    tarea = cfg.get("tarea") or VERSION_TAXONOMIA
    exigir_valido_v2(filas, permitir_prueba=permitir_prueba, categorias=categorias)
    tipos = {f["tipo_ejemplo"] == TIPO_PRUEBA for f in filas}
    if len(tipos) > 1:
        raise Abortado("el dataset mezcla datos de ensayo sinteticos con datos reales/publicos")
    ensayo = tipos == {True}
    if cfg.get("sha256_dataset") != sha and not (ensayo and not cfg.get("sha256_dataset")):
        raise Abortado("el SHA-256 del dataset no coincide con el declarado en la configuracion")
    if (Path(sellos) / f"{sha}.json").exists():
        raise Abortado("el test de esta version de dataset ya se abrio: cree una nueva version_dataset para otro diseno")

    semillas = cfg.get("semillas", [42])
    unicas, dedup = deduplicar(filas, etiqueta=etiqueta_combinada)
    if dedup["conflictos_etiqueta"]:
        raise Abortado(f"{len(dedup['conflictos_etiqueta'])} pares duplicados con etiquetas distintas: resolverlos antes de entrenar")
    grupos = agrupar_relacionados(unicas, umbral=cfg.get("umbral_grupo", 0.6))  # 0.6 por defecto; texto de maquina plantillado: ver preparar_tareas_incidentes.py
    if cfg.get("particiones"):
        parts = _cargar_particion_fija((base / cfg["particiones"]).resolve(), unicas, dedup["exactos"] + dedup["casi_duplicados"])
        origen_particion = "fija (" + cfg["particiones"] + ")"
    else:
        parts = dividir(unicas, grupos, semilla=semillas[0], etiqueta=etiqueta_combinada)
        origen_particion = f"calculada por grupos, semilla {semillas[0]}"
    fuga = verificar_fuga(parts, grupos)
    if fuga["grupos_en_varias_particiones"] or fuga["textos_duplicados_entre_particiones"]:
        raise Abortado("fuga entre particiones")

    cls_train = [f for f in parts["train"] if f["estado"] == CATEGORIA_CONOCIDA]
    etiquetas = [c for c in categorias if any(f["estado"] == CATEGORIA_CONOCIDA and f["etiqueta"] == c for f in unicas)]
    if len({f["etiqueta"] for f in cls_train}) < 2:
        raise Abortado("train necesita al menos 2 categorias")
    pesos = pesos_muestra(cls_train, cfg.get("pesos"))  # None si la configuracion no declara pesos (entrenador anterior)
    sel = seleccionar_hiperparametros(cls_train, grupos, etiquetas, semillas, cfg.get("cv_pliegues", 5), cfg.get("rejilla", REJILLA_POR_DEFECTO), pesos)
    params = sel["elegidos"]
    pipe = construir_pipeline(semillas[0], params).fit([f["texto"] for f in cls_train], [f["etiqueta"] for f in cls_train], **({"clf__sample_weight": pesos} if pesos else {}))

    baselines = _baselines(cls_train, semillas[0], params, cfg.get("palabras_clave"))
    criterio = cfg.get("criterio_abstencion") or {}
    val = evaluar_particion(pipe, parts["val"], 0.0, etiquetas, baselines, semillas[0], cfg.get("bootstrap", 1000))
    if "_curva" in val:
        elegido = elegir_umbral(*val["_curva"], **criterio)
        val = evaluar_particion(pipe, parts["val"], elegido["umbral"], etiquetas, baselines, semillas[0], cfg.get("bootstrap", 1000))
    else:
        elegido = {"umbral": 0.0, "criterio": "sin casos de validacion: sin abstencion", "cumple": False, "curva": []}

    salida = Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    cfg_congelada = {**cfg, "dataset": str(ruta_ds), "particiones": str((base / cfg["particiones"]).resolve()) if cfg.get("particiones") else None}
    sha_cfg = _json(salida / "config_congelada.json", cfg_congelada)
    env = entorno()
    (salida / "entorno_pip_freeze.txt").write_text(env["pip_freeze"] + "\n", encoding="utf-8")
    ids = {p: [f["id_ejemplo"] for f in v] for p, v in parts.items()}
    man = guardar(pipe, salida / "modelo", cfg.get("version_modelo", "v0-borrador"), semillas[0], params, sha, ids,
                  notas=AVISO_ENSAYO if ensayo else "", extra={
                      "tipo": "CLASIFICACION", "version_taxonomia": tarea, "categorias_tarea": list(categorias), "etiquetas": etiquetas,
                      "umbral_abstencion": elegido["umbral"], "criterio_abstencion": elegido["criterio"],
                      "criterio_cumplido_en_validacion": elegido["cumple"], "datos_ensayo": ensayo, "sha256_config": sha_cfg,
                      "commit_codigo": env["commit_codigo"], "codigo_con_cambios_sin_confirmar": env["codigo_con_cambios_sin_confirmar"],
                      "sha256_pip_freeze": env["sha256_pip_freeze"], "origen_particion": origen_particion,
                      "metrica_confianza": "margen top1-top2 de decision_function (no es probabilidad)",
                      **({"preprocesado": prep, "preprocesado_sha256": sha256_preprocesado(prep)} if prep else {})})
    val.pop("_curva", None)
    inf = {**val, "particion": "val", "version_modelo": man["version_modelo"], "version_taxonomia": tarea,
           "sha256_dataset": sha, "sha256_modelo": man["sha256_modelo"], "commit_codigo": env["commit_codigo"],
           "umbral_abstencion": elegido["umbral"], "criterio_abstencion": elegido["criterio"], "curva_cobertura_riesgo": elegido["curva"],
           "datos_ensayo": ensayo, "origen_particion": origen_particion, "seleccion_hiperparametros": sel,
           "deduplicacion": {k: len(v) for k, v in dedup.items()}, "fuga": fuga,
           "distribucion": distribucion({p: [etiqueta_combinada(f) for f in v] for p, v in parts.items()})}
    inf["limitaciones"] = _limitaciones(inf, etiquetas, categorias)
    inf["graficas"] = _graficas(inf, salida, "val", "Validacion" + (" (ENSAYO SINTETICO)" if ensayo else ""))
    _json(salida / "informe_validacion.json", inf)
    (salida / "informe_validacion.md").write_text(a_markdown(inf, "Informe de validacion"), encoding="utf-8")
    return inf


def abrir_test(corrida, sellos=SELLOS_POR_DEFECTO) -> dict:
    corrida = Path(corrida)
    pipe, man = cargar_modelo(corrida / "modelo")
    t_cfg = (corrida / "config_congelada.json").read_text(encoding="utf-8")
    if _sha256_texto(t_cfg) != man["sha256_config"]:
        raise Abortado("la configuracion congelada fue modificada despues de entrenar")
    cfg = json.loads(t_cfg)
    ruta_ds = Path(cfg["dataset"])
    if sha256_archivo(ruta_ds) != man["sha256_dataset"]:
        raise Abortado("el dataset cambio desde el entrenamiento")
    sello = Path(sellos) / f"{man['sha256_dataset']}.json"
    if sello.exists():
        raise Abortado("el test de esta version de dataset ya se abrio (ver sello)")
    filas = {f["id_ejemplo"]: f for f in leer_filas(ruta_ds)}
    ids = json.loads((corrida / "modelo" / "particiones.json").read_text(encoding="utf-8"))
    test = [filas[i] for i in ids["test"]]
    train = [filas[i] for i in ids["train"] if filas[i]["estado"] == CATEGORIA_CONOCIDA]
    baselines = _baselines(train, man["semilla"], man["parametros"], cfg.get("palabras_clave"))
    t = evaluar_particion(pipe, test, man["umbral_abstencion"], man["etiquetas"], baselines, man["semilla"], cfg.get("bootstrap", 1000))
    curva = []
    if "_curva" in t:
        curva = elegir_umbral(*t["_curva"])["curva"]  # solo para la grafica; el umbral NO se recalcula
    t.pop("_curva", None)
    inf = {**t, "particion": "test", "version_modelo": man["version_modelo"], "version_taxonomia": man["version_taxonomia"],
           "sha256_dataset": man["sha256_dataset"], "sha256_modelo": man["sha256_modelo"], "commit_codigo": man.get("commit_codigo"),
           "umbral_abstencion": man["umbral_abstencion"], "criterio_abstencion": man["criterio_abstencion"], "curva_cobertura_riesgo": curva,
           "datos_ensayo": man["datos_ensayo"], "abierto_utc": datetime.now(timezone.utc).isoformat(),
           "distribucion": distribucion({"test": [etiqueta_combinada(f) for f in test]})}
    inf["limitaciones"] = _limitaciones(inf, man["etiquetas"], man.get("categorias_tarea") or CATEGORIAS_V2)
    inf["graficas"] = _graficas(inf, corrida, "test", "Test sellado" + (" (ENSAYO SINTETICO)" if man["datos_ensayo"] else ""))
    sha_inf = _json(corrida / "informe_test.json", inf)
    (corrida / "informe_test.md").write_text(a_markdown(inf, "Informe de test (apertura unica)"), encoding="utf-8")
    sello.parent.mkdir(parents=True, exist_ok=True)
    with open(sello, "x", encoding="utf-8") as f:  # 'x': falla si otro proceso lo creo entretanto
        json.dump({"sha256_dataset": man["sha256_dataset"], "sha256_modelo": man["sha256_modelo"], "sha256_config": man["sha256_config"],
                   "sha256_informe_test": sha_inf, "abierto_utc": inf["abierto_utc"], "corrida": str(corrida.resolve()),
                   "datos_ensayo": man["datos_ensayo"]}, f, indent=2)
    return inf


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sp = p.add_subparsers(dest="cmd", required=True)
    e = sp.add_parser("ejecutar")
    e.add_argument("--config", required=True)
    e.add_argument("--salida", required=True)
    e.add_argument("--permitir-prueba", action="store_true", help="aceptar SINTETICO_PRUEBA (solo para demostrar el pipeline)")
    e.add_argument("--sellos", default=str(SELLOS_POR_DEFECTO))
    t = sp.add_parser("abrir-test")
    t.add_argument("--corrida", required=True)
    t.add_argument("--sellos", default=str(SELLOS_POR_DEFECTO))
    a = p.parse_args(argv)
    try:
        if a.cmd == "ejecutar":
            inf = ejecutar(a.config, a.salida, a.permitir_prueba, a.sellos)
        else:
            inf = abrir_test(a.corrida, a.sellos)
    except Abortado as ex:
        print(f"ABORTADO: {ex}", file=sys.stderr)
        return 2
    m = inf.get("sin_abstencion") or {}
    print(f"OK particion={inf['particion']} n={inf['n_categoria_conocida']} f1_macro={m.get('f1_macro')} umbral={inf['umbral_abstencion']} "
          f"ensayo={inf['datos_ensayo']} sha256_modelo={inf['sha256_modelo']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
