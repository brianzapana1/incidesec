"""Clasificador de correo `correo-cascada-v1`: cascada de DOS modelos binarios TF-IDF + LinearSVC ya entrenados (sin reentrenar).

  1. modelo de phishing (SpaPhish, espanol):  margen hacia PHISHING >= umbral_phishing            -> PHISHING
  2. modelo de spam (MeAJOR/TREC, ingles):    margen hacia NO_DESEADO >= umbral_spam               -> SPAM
  3. ambos con margen claramente hacia lo legitimo (<= -umbral_legitimo_* de cada modelo)         -> LEGITIMO
  4. cualquier otro caso                                                                           -> ABSTENCION (categoria = None)
Puerta de idioma (D-CORREO-IA-02): el modelo de spam se entreno con TREC en ingles y falla fuera de distribucion en espanol. Si el
texto no se detecta como ingles (es o indeterminado) la etapa SPAM NO se aplica: PHISHING si el modelo de phishing >= umbral;
LEGITIMO solo si ese modelo esta seguro de lo legitimo; si no, abstencion. Consecuencia: el spam en espanol NO lo detecta esta IA.

Por que cascada y no un modelo multiclase mezclado: los dos corpus difieren en idioma, epoca y origen; un modelo unico de 3 clases
podria aprender "idioma/corpus" como atajo para la clase. Cada modelo se evalua y se calibra en su propio corpus.

El margen es la distancia firmada de LinearSVC al hiperplano (`decision_function`; positivo = PHISHING / NO_DESEADO). NO es una
probabilidad: nunca se presenta como porcentaje. Los modelos siguen en estado BORRADOR; este modulo no cambia ese estado.
Los umbrales se eligen SOLO con la particion de validacion de cada corpus (`calibrar`); el test se informa despues, con los umbrales
ya fijos y declarado como segunda mirada a un test que ya se abrio (no es un test sellado nuevo).

  python -m incidesec_ia.correo calibrar --spaphish <dir> --meajor <dir> --salida <dir fuera del repo> [--corrida corrida_1]"""
from __future__ import annotations

import argparse
import json
import math
import platform
import random
import re
import sys
import time
import tracemalloc
import unicodedata
from datetime import datetime, timezone
from pathlib import Path

import numpy as np

from .corpus.comun import redactar_contactos
from .entrenar import cargar_modelo  # verifica el SHA-256 del manifiesto ANTES de joblib.load (pickle: solo modelos propios)
from .experimento import RAIZ_IA, entorno
from .importar import leer_filas, sha256_archivo
from .preprocesado import PREPROCESADOS, sha256_preprocesado

VERSION_CASCADA = "correo-cascada-v1"
ETIQ_PHISHING, ETIQ_LEGIT_PHISH = "PHISHING_SEGUN_FUENTE", "LEGITIMO_SEGUN_FUENTE"
ETIQ_SPAM, ETIQ_LEGIT_SPAM = "NO_DESEADO_SEGUN_FUENTE", "DESEADO_SEGUN_FUENTE"
MAX_TEXTO_MODELO = 100_000  # truncado del importador de MeAJOR; irrelevante bajo el limite de 20 000 del servicio
PRECISION_MIN = 0.98  # PHISHING y SPAM: precision >= 0,98 en validacion; LEGITIMO: tasa de positivos entre lo "seguro" <= 0,02
# shortcut: detector de idioma por palabras vacias (sin dependencias); solo distingue es/en y falla con textos muy cortos, mezclados,
# sin palabras vacias o en otros idiomas (-> "indeterminado", tratado como no ingles). Mejorar si hace falta otro idioma o mas precision.
PALABRAS_ES = frozenset("de la el los las que y en un una por con para es del se su al lo como mas pero sus ya este esta entre cuando muy sin "
                        "sobre tambien hasta hay donde desde todo nos usted estimado gracias saludos favor cuenta".split())
PALABRAS_EN = frozenset("the of and to in is you that it for was on are with as your this be at or from by have not but we will can if all our "
                        "an has they their would there been which more about what".split())
MIN_PALABRAS_VACIAS = 4  # menos coincidencias en total -> "indeterminado"
_PALABRA = re.compile(r"[a-z]+")
CLAVES_UMBRAL = ("phishing", "spam", "legitimo_phishing", "legitimo_spam")
CAMPOS_MODELO = ("version_modelo", "sha256_modelo", "estado", "version_taxonomia")
CRITERIO = ("Por modelo y SOLO en su validacion: umbral_phishing / umbral_spam = el menor umbral >= 0 con precision >= 0,98 de la "
            "decision positiva (maxima cobertura); umbral_legitimo_* = el menor umbral >= 0 con tasa de positivos (phishing / no deseado) "
            "<= 0,02 entre los correos con margen <= -umbral. Sin umbral que cumpla: null (esa decision no se emite).")


# ---------------------------------------------------------------- texto y modelos
def unir(asunto: str, texto: str) -> str:
    """Misma construccion que los importadores de entrenamiento: asunto y cuerpo recortados, unidos por una linea en blanco."""
    return "\n\n".join(x for x in ((asunto or "").strip(), (texto or "").strip()) if x)


def preparar(clave: str, unido: str) -> str:
    """Preprocesado propio de cada modelo. spam (MeAJOR): URLs y correos -> <URL>/<CORREO> como en su entrenamiento. phishing
    (SpaPhish): texto tal cual. Las URLs de la peticion NO se anexan: ningun modelo se entreno con una lista de URLs aparte."""
    if clave == "spam":
        return redactar_contactos(unido)[0][:MAX_TEXTO_MODELO]
    return unido


def detectar_idioma(texto: str) -> str:
    """"en" | "es" | "indeterminado": una lengua gana si tiene al menos el doble de palabras vacias que la otra (y hay >= 4 en total)."""
    t = unicodedata.normalize("NFKD", texto.lower())
    palabras = _PALABRA.findall("".join(c for c in t if not unicodedata.combining(c)))
    es = sum(p in PALABRAS_ES for p in palabras)
    en = sum(p in PALABRAS_EN for p in palabras)
    if es + en < MIN_PALABRAS_VACIAS:
        return "indeterminado"
    if en >= 2 * es:
        return "en"
    return "es" if es >= 2 * en else "indeterminado"


def puntuar(pipe, textos) -> np.ndarray:
    """Margen firmado (decision_function); positivo = clase positiva (PHISHING / NO_DESEADO)."""
    return np.asarray(pipe.decision_function(list(textos)), dtype=float)


def _cargar_binario(directorio, positiva: str, negativa: str):
    pipe, man = cargar_modelo(directorio)
    if list(pipe.classes_) != [negativa, positiva]:
        raise ValueError(f"las clases del modelo no son [{negativa}, {positiva}]")
    return pipe, man


def info_modelo(man: dict) -> dict:
    return {k: man.get(k) for k in CAMPOS_MODELO}


def _alcanza(valor: float, umbral) -> bool:
    return umbral is not None and valor >= umbral


def decidir(sp: float, ss: float, u: dict, spam_aplica: bool = True) -> str | None:
    """Regla de la cascada; None = abstencion. Un umbral null no emite esa decision. spam_aplica=False (puerta de idioma): solo decide
    el modelo de phishing (PHISHING; LEGITIMO si esta seguro de lo legitimo; si no, abstencion)."""
    if _alcanza(sp, u["phishing"]):
        return "PHISHING"
    if not spam_aplica:
        return "LEGITIMO" if _alcanza(-sp, u["legitimo_phishing"]) else None
    if _alcanza(ss, u["spam"]):
        return "SPAM"
    if _alcanza(-sp, u["legitimo_phishing"]) and _alcanza(-ss, u["legitimo_spam"]):
        return "LEGITIMO"
    return None


def cargar_umbrales(ruta, man_phishing: dict, man_spam: dict) -> dict:
    """Los umbrales solo valen para los modelos con los que se calibraron: se exige el mismo sha256_modelo."""
    d = json.loads(Path(ruta).read_text(encoding="utf-8"))
    if d.get("version_cascada") != VERSION_CASCADA:
        raise ValueError("umbrales de otra version de cascada")
    for clave, man in (("phishing", man_phishing), ("spam", man_spam)):
        if d["modelos"][clave]["sha256_modelo"] != man["sha256_modelo"]:
            raise ValueError(f"los umbrales no corresponden al modelo {clave} cargado")
    u = d["umbrales"]
    for k in CLAVES_UMBRAL:
        if u[k] is not None and not (isinstance(u[k], (int, float)) and math.isfinite(u[k]) and u[k] >= 0):
            raise ValueError(f"umbral {k} invalido")
    return {k: u[k] for k in CLAVES_UMBRAL}


class Cascada:
    version = VERSION_CASCADA
    modo = "cascada"

    def __init__(self, pipe_phishing, man_phishing, pipe_spam, man_spam, umbrales):
        self.pipes = {"phishing": pipe_phishing, "spam": pipe_spam}
        self.modelos = [info_modelo(man_phishing), info_modelo(man_spam)]
        self.umbrales = umbrales

    def margenes_lote(self, unidos) -> tuple[np.ndarray, np.ndarray]:
        return (puntuar(self.pipes["phishing"], [preparar("phishing", t) for t in unidos]),
                puntuar(self.pipes["spam"], [preparar("spam", t) for t in unidos]))

    def clasificar(self, asunto: str, texto: str, urls=None) -> dict:
        """urls se acepta por contrato pero no altera el texto (ver `preparar`)."""
        unido = unir(asunto, texto)
        sp, ss = (float(v[0]) for v in self.margenes_lote([unido]))
        idioma = detectar_idioma(unido)
        cat = decidir(sp, ss, self.umbrales, idioma == "en")
        return {"categoria": cat, "abstencion": cat is None,
                "margenes": {"phishing": round(sp, 6), "spam": round(ss, 6)},
                "umbrales": dict(self.umbrales), "modelos": list(self.modelos), "version_cascada": VERSION_CASCADA,
                "idioma": idioma, "etapa_spam": "APLICADA" if idioma == "en" else "NO_APLICABLE_IDIOMA"}


def cargar_cascada(dir_phishing, dir_spam, ruta_umbrales, permitir_ensayo: bool = False) -> Cascada:
    """Lanza ValueError/OSError si algo falla (hash distinto, clases, umbrales de otros modelos, modelo de ensayo no permitido)."""
    pp, mp = _cargar_binario(dir_phishing, ETIQ_PHISHING, ETIQ_LEGIT_PHISH)
    ps, ms = _cargar_binario(dir_spam, ETIQ_SPAM, ETIQ_LEGIT_SPAM)
    if (mp.get("datos_ensayo") or ms.get("datos_ensayo")) and not permitir_ensayo:
        raise ValueError("modelo de ensayo no permitido")
    return Cascada(pp, mp, ps, ms, cargar_umbrales(ruta_umbrales, mp, ms))


# ---------------------------------------------------------------- candidato multiclase (alternativa configurable a la cascada)
TAXONOMIA_MULTICLASE = "multiclase-correo-propio-v1"
CLASES_MULTICLASE = ("LEGITIMO", "SPAM", "PHISHING")


class Multiclase:
    """Un unico TF-IDF + LinearSVC de tres clases con abstencion por margen top1-top2 (umbral fijado en VALIDACION por el experimento). Mismo contrato de respuesta que la
    cascada para el backend; `version_cascada` lleva la version del modelo. Sirve para laboratorio con el modelo en BORRADOR: el backend lo trata como no validado."""
    modo = "multiclase"

    def __init__(self, pipe, man: dict):
        self.pipe = pipe
        self.modelos = [info_modelo(man)]
        self.umbral = float(man["umbral_abstencion"])
        self.version = str(man["version_modelo"])
        # Solo si el manifiesto lo declara (modelos entrenados con texto normalizado): misma limpieza que el entrenamiento. Sin el campo, texto tal cual.
        prep = man.get("preprocesado")
        if prep is not None and prep not in PREPROCESADOS:
            raise ValueError("preprocesado desconocido en el manifiesto")
        if prep is not None and man.get("preprocesado_sha256") != sha256_preprocesado(prep):
            raise ValueError("la huella del preprocesado no coincide con el manifiesto (la limpieza cambio o falta la huella)")
        self.preprocesado = PREPROCESADOS.get(prep)
        # Solo si el manifiesto lo declara (variante con guarda): umbral propio para cada clase PREDICHA; las no listadas usan `umbral_abstencion`. Sin el campo, un umbral global.
        por_clase = man.get("umbrales_por_clase")
        if por_clase is not None and (not isinstance(por_clase, dict) or not por_clase or not set(por_clase) <= set(CLASES_MULTICLASE)
                                      or any(not isinstance(v, (int, float)) or isinstance(v, bool) or v < 0 for v in por_clase.values())):
            raise ValueError("umbrales_por_clase invalido en el manifiesto")
        self.umbrales_por_clase = {k: float(v) for k, v in (por_clase or {}).items()}

    def clasificar(self, asunto: str, texto: str, urls=None) -> dict:
        unido = unir(asunto, texto)
        if self.preprocesado:
            unido = self.preprocesado(unido)
        s = np.asarray(self.pipe.decision_function([unido]), dtype=float)[0]
        clases = [str(c) for c in self.pipe.classes_]
        orden = np.sort(s)
        margen = float(orden[-1] - orden[-2])
        prevista = clases[int(s.argmax())]
        abst = margen < self.umbrales_por_clase.get(prevista, self.umbral)
        cat = None if abst else prevista
        margenes = {"top1_top2": round(margen, 6), **{f"puntaje_{c.lower()}": round(float(v), 6) for c, v in zip(clases, s)}}
        if cat is not None:
            margenes[cat.lower()] = round(margen, 6)  # el backend muestra el margen bajo la clave de la categoria decidida
        return {"categoria": cat, "abstencion": abst, "margenes": margenes, "umbrales": {"abstencion": self.umbral, **{f"abstencion_{k.lower()}": v for k, v in self.umbrales_por_clase.items()}}, "modelos": list(self.modelos),
                "version_cascada": self.version, "idioma": detectar_idioma(unido), "etapa_spam": "NO_APLICA_MULTICLASE", "tipo_clasificador": "multiclase"}


def cargar_multiclase(directorio, permitir_ensayo: bool = False) -> Multiclase:
    """Lanza ValueError/OSError si algo falla (hash distinto, clases o taxonomia que no son de correo, sin umbral, modelo de ensayo no permitido)."""
    pipe, man = cargar_modelo(directorio)
    if sorted(map(str, pipe.classes_)) != sorted(CLASES_MULTICLASE):
        raise ValueError("las clases del modelo no son LEGITIMO/SPAM/PHISHING")
    if not str(man.get("version_taxonomia") or "").startswith("multiclase-correo-") or "umbral_abstencion" not in man or not man.get("version_modelo"):
        raise ValueError("manifiesto no es de correo multiclase")
    if man.get("datos_ensayo") and not permitir_ensayo:
        raise ValueError("modelo de ensayo no permitido")
    return Multiclase(pipe, man)


# ---------------------------------------------------------------- calibracion
def elegir_umbral(score: np.ndarray, bueno: np.ndarray, precision_min: float = PRECISION_MIN) -> dict:
    """Menor umbral t >= 0 tal que, entre los casos con score >= t, la fraccion de `bueno` es >= precision_min (maxima cobertura).
    score: mayor = mas seguro de la decision; bueno: el caso pertenece de verdad a la clase decidida. Solo umbrales = scores observados."""
    orden = np.argsort(-score, kind="stable")
    ss, bb = score[orden], bueno[orden].astype(float)
    k = np.arange(1, len(ss) + 1)
    prec = np.cumsum(bb) / k
    fin_grupo = np.append(ss[:-1] != ss[1:], True)  # empates: el umbral incluye todos los casos con ese score
    ok = fin_grupo & (prec >= precision_min) & (ss >= 0)
    if not ok.any():
        return {"umbral": None, "cumple": False, "decididos": 0, "precision": None}
    i = int(np.flatnonzero(ok).max())  # el ultimo punto valido = menor umbral = mayor cobertura
    return {"umbral": float(ss[i]), "cumple": True, "decididos": int(k[i]), "precision": float(prec[i])}


def _div(a, b):
    return a / b if b else None


def tabla_modelo(s: np.ndarray, positivo: np.ndarray, u_pos, u_leg) -> dict:
    """Tres decisiones por modelo: POSITIVA (s >= u_pos), LEGITIMA_SEGURA (s <= -u_leg), ABSTENCION; frente a la etiqueta de la fuente."""
    pos_dec = np.zeros(len(s), bool) if u_pos is None else s >= u_pos
    leg_dec = (np.zeros(len(s), bool) if u_leg is None else s <= -u_leg) & ~pos_dec
    abst = ~pos_dec & ~leg_dec
    n, P = len(s), int(positivo.sum())
    N = n - P
    conf = {"positivo_real": {"POSITIVA": int((pos_dec & positivo).sum()), "LEGITIMA_SEGURA": int((leg_dec & positivo).sum()),
                              "ABSTENCION": int((abst & positivo).sum())},
            "negativo_real": {"POSITIVA": int((pos_dec & ~positivo).sum()), "LEGITIMA_SEGURA": int((leg_dec & ~positivo).sum()),
                              "ABSTENCION": int((abst & ~positivo).sum())}}
    tp, fp = conf["positivo_real"]["POSITIVA"], conf["negativo_real"]["POSITIVA"]
    fn_seguro, tn_seguro = conf["positivo_real"]["LEGITIMA_SEGURA"], conf["negativo_real"]["LEGITIMA_SEGURA"]
    return {"n": n, "positivos_reales": P, "negativos_reales": N, "confusion": conf,
            "decision_positiva": {"decididos": tp + fp, "cobertura": _div(tp + fp, n), "precision": _div(tp, tp + fp),
                                  "recall": _div(tp, P)},
            "decision_legitima_segura": {"decididos": fn_seguro + tn_seguro, "cobertura": _div(fn_seguro + tn_seguro, n),
                                         "tasa_positivos_entre_seguros": _div(fn_seguro, fn_seguro + tn_seguro),
                                         "recall_legitimos": _div(tn_seguro, N)},
            "abstencion": {"n": int(abst.sum()), "tasa": _div(int(abst.sum()), n)}}


def distribucion_cascada(sp: np.ndarray, ss: np.ndarray, positivo: np.ndarray | None, u: dict, idiomas=None) -> dict:
    """Cuantos mensajes recibe cada categoria de la cascada (opcionalmente separados por etiqueta de la fuente) y la cobertura.
    idiomas=None: cascada original sin puerta; con idiomas, la etapa SPAM solo se aplica a los detectados como "en"."""
    cats = [decidir(float(a), float(b), u, True if idiomas is None else idiomas[i] == "en") or "ABSTENCION"
            for i, (a, b) in enumerate(zip(sp, ss))]
    out = {"n": len(cats), "total": {c: cats.count(c) for c in ("PHISHING", "SPAM", "LEGITIMO", "ABSTENCION")}}
    out["cobertura"] = 1 - out["total"]["ABSTENCION"] / len(cats) if cats else None
    if idiomas is not None:
        out["idioma_detectado"] = {k: list(idiomas).count(k) for k in ("es", "en", "indeterminado")}
    if positivo is not None:
        for nombre, m in (("etiqueta_positiva_fuente", positivo), ("etiqueta_negativa_fuente", ~positivo)):
            sub = [c for c, v in zip(cats, m) if v]
            out[nombre] = {c: sub.count(c) for c in ("PHISHING", "SPAM", "LEGITIMO", "ABSTENCION")}
            if idiomas is not None:
                sub_i = [i for i, v in zip(idiomas, m) if v]
                out[nombre]["idioma_detectado"] = {k: sub_i.count(k) for k in ("es", "en", "indeterminado")}
    return out


def _leer_corpus(dir_exp: Path, corrida: str, man: dict, positiva: str):
    """Filas por particion (solo texto y etiqueta binaria). Verifica el SHA-256 del dataset contra el manifiesto del modelo."""
    ruta = dir_exp / "dataset_tarea.csv"
    if sha256_archivo(ruta) != man["sha256_dataset"]:
        raise ValueError(f"el dataset {ruta.name} no coincide con el SHA-256 del manifiesto del modelo")
    filas = {f["id_ejemplo"]: f for f in leer_filas(ruta)}
    part = json.loads((dir_exp / corrida / "modelo" / "particiones.json").read_text(encoding="utf-8"))
    part = part.get("ids", part)
    sal = {}
    for p in ("train", "val", "test"):
        faltan = [i for i in part[p] if i not in filas]
        if faltan:
            raise ValueError(f"particion {p}: {len(faltan)} ids no estan en el dataset")
        sal[p] = ([filas[i]["texto"] for i in part[p]], np.array([filas[i]["etiqueta"] == positiva for i in part[p]], bool))
    return sal


def _puntuar_corpus(textos, clave, pipe):
    return puntuar(pipe, [preparar(clave, t) for t in textos])


def _latencia(casc: Cascada, muestra: list[str]) -> dict:
    for t in muestra[:5]:
        casc.clasificar("", t[:20_000])  # calentamiento
    ms = []
    for t in muestra:
        t0 = time.perf_counter()
        casc.clasificar("", t[:20_000])
        ms.append((time.perf_counter() - t0) * 1000)
    return {"mensajes": len(ms), "mediana_ms": float(np.median(ms)), "p95_ms": float(np.percentile(ms, 95)), "max_ms": float(max(ms)),
            "equipo": f"{platform.processor() or platform.machine()} / Python {platform.python_version()} / 1 hilo, una peticion a la vez",
            "nota": "tiempo de clasificar() de un mensaje (preprocesado + 2 modelos); sin HTTP ni cola"}


def calibrar(dir_spaphish, dir_meajor, salida, corrida: str = "corrida_1") -> dict:
    dsp, dme, salida = Path(dir_spaphish), Path(dir_meajor), Path(salida).resolve()
    if salida == RAIZ_IA.parent or RAIZ_IA.parent in salida.parents:
        raise ValueError("la salida debe estar FUERA del repositorio (los informes de datos reales no se versionan)")
    # --- carga verificada y memoria (tracemalloc: aproximacion, cuenta las asignaciones de Python y de numpy/scipy)
    memoria, cargados = {}, {}
    for clave, d, pos, neg in (("phishing", dsp, ETIQ_PHISHING, ETIQ_LEGIT_PHISH), ("spam", dme, ETIQ_SPAM, ETIQ_LEGIT_SPAM)):
        ruta_modelo = d / corrida / "modelo"
        tracemalloc.start()
        cargados[clave] = _cargar_binario(ruta_modelo, pos, neg)
        memoria[clave] = {"archivo_bytes": (ruta_modelo / "modelo.joblib").stat().st_size, "tracemalloc_carga_bytes": tracemalloc.get_traced_memory()[0]}
        tracemalloc.stop()
    (pp, mp), (ps, ms) = cargados["phishing"], cargados["spam"]
    sp_corpus = _leer_corpus(dsp, corrida, mp, ETIQ_PHISHING)
    me_corpus = _leer_corpus(dme, corrida, ms, ETIQ_SPAM)

    # --- umbrales: SOLO validacion de cada corpus
    t_val, y_val = sp_corpus["val"]
    s_val = _puntuar_corpus(t_val, "phishing", pp)
    t_val_m, y_val_m = me_corpus["val"]
    s_val_m = _puntuar_corpus(t_val_m, "spam", ps)
    el = {"phishing": elegir_umbral(s_val, y_val), "legitimo_phishing": elegir_umbral(-s_val, ~y_val),
          "spam": elegir_umbral(s_val_m, y_val_m), "legitimo_spam": elegir_umbral(-s_val_m, ~y_val_m)}
    umbrales = {k: el[k]["umbral"] for k in CLAVES_UMBRAL}
    env = entorno()
    ahora = datetime.now(timezone.utc).replace(microsecond=0).isoformat()
    modelos = {"phishing": {**info_modelo(mp), "sha256_dataset": mp["sha256_dataset"], "semilla": mp["semilla"]},
               "spam": {**info_modelo(ms), "sha256_dataset": ms["sha256_dataset"], "semilla": ms["semilla"]}}
    doc_umbrales = {"version_cascada": VERSION_CASCADA, "umbrales": umbrales, "criterio": CRITERIO, "precision_min": PRECISION_MIN,
                    "tasa_max_positivos_entre_legitimos": round(1 - PRECISION_MIN, 6), "modelos": modelos, "creado_utc": ahora,
                    "commit_codigo": env["commit_codigo"], "codigo_con_cambios_sin_confirmar": env["codigo_con_cambios_sin_confirmar"],
                    "semilla": mp["semilla"], "elegido_en": "validacion de cada corpus (particiones.json del modelo); el test no interviene",
                    "estado_modelos": "BORRADOR: los umbrales no validan los modelos"}

    # --- validacion y test (test: SEGUNDA MIRADA, umbrales ya fijos) por modelo
    t_te, y_te = sp_corpus["test"]
    t_te_m, y_te_m = me_corpus["test"]
    s_te_pp = _puntuar_corpus(t_te, "phishing", pp)     # phishing en su test
    s_te_ss = _puntuar_corpus(t_te_m, "spam", ps)       # spam en su test
    s_te_ps = _puntuar_corpus(t_te, "spam", ps)         # OOD: spam sobre test SpaPhish
    s_te_pm = _puntuar_corpus(t_te_m, "phishing", pp)   # OOD: phishing sobre test MeAJOR
    u = umbrales
    informe = {
        "aviso": ("Umbrales elegidos SOLO en validacion. Las cifras de test son una SEGUNDA MIRADA a particiones de test que ya se abrieron "
                  "una vez (sellos del experimento); no son un test sellado nuevo y no se usaron para ajustar nada. Etiquetas de la fuente, "
                  "no humanas. Los margenes no son probabilidades."),
        "umbrales": umbrales, "criterio": CRITERIO, "seleccion_en_validacion": el, "modelos": modelos,
        "validacion": {"phishing": tabla_modelo(s_val, y_val, u["phishing"], u["legitimo_phishing"]),
                       "spam": tabla_modelo(s_val_m, y_val_m, u["spam"], u["legitimo_spam"])},
        "test_segunda_mirada": {"phishing": tabla_modelo(s_te_pp, y_te, u["phishing"], u["legitimo_phishing"]),
                                "spam": tabla_modelo(s_te_ss, y_te_m, u["spam"], u["legitimo_spam"])},
        "fuera_de_distribucion": {
            "phishing_sobre_test_meajor": {"nota": "etiqueta positiva de la fuente = NO_DESEADO (spam/fraude, ingles), no phishing estricto",
                                           "distribucion_modelo": tabla_modelo(s_te_pm, y_te_m, u["phishing"], u["legitimo_phishing"]),
                                           "margen_percentiles": {str(q): float(np.percentile(s_te_pm, q)) for q in (5, 50, 95)}},
            "spam_sobre_test_spaphish": {"nota": "etiqueta positiva de la fuente = PHISHING (espanol); el modelo de spam se entreno en ingles",
                                         "distribucion_modelo": tabla_modelo(s_te_ps, y_te, u["spam"], u["legitimo_spam"]),
                                         "margen_percentiles": {str(q): float(np.percentile(s_te_ps, q)) for q in (5, 50, 95)}}},
        "cascada_completa_en_test": {"spaphish": distribucion_cascada(s_te_pp, s_te_ps, y_te, u, [detectar_idioma(t) for t in t_te]),
                                     "meajor": distribucion_cascada(s_te_pm, s_te_ss, y_te_m, u, [detectar_idioma(t) for t in t_te_m])},
        "cascada_sin_puerta_de_idioma_en_test": {"spaphish": distribucion_cascada(s_te_pp, s_te_ps, y_te, u),
                                                 "meajor": distribucion_cascada(s_te_pm, s_te_ss, y_te_m, u)},
        "tamanos": {"spaphish": {p: len(v[0]) for p, v in sp_corpus.items()}, "meajor": {p: len(v[0]) for p, v in me_corpus.items()}},
        "memoria": memoria,
    }
    # --- latencia: cascada cargada como en produccion, muestra fija (semilla 42) de validacion de ambos corpus
    casc = Cascada(pp, mp, ps, ms, umbrales)
    rng = random.Random(42)
    muestra = rng.sample(t_val, min(200, len(t_val))) + rng.sample(t_val_m, min(200, len(t_val_m)))
    informe["latencia"] = _latencia(casc, muestra)
    salida.mkdir(parents=True, exist_ok=True)
    (salida / "umbrales_correo.json").write_text(json.dumps(doc_umbrales, indent=2, ensure_ascii=False), encoding="utf-8")
    (salida / "informe_calibracion.json").write_text(json.dumps({**informe, "creado_utc": ahora}, indent=2, ensure_ascii=False), encoding="utf-8")
    (salida / "informe_calibracion.md").write_text(a_markdown(informe, doc_umbrales), encoding="utf-8")
    return informe


# ---------------------------------------------------------------- informe
def _f(v, d=4):
    return "n/a" if v is None else f"{v:.{d}f}"


def _filas_modelo(t: dict) -> list[str]:
    p, l, a, c = t["decision_positiva"], t["decision_legitima_segura"], t["abstencion"], t["confusion"]
    return [f"- n = {t['n']} (positivos reales {t['positivos_reales']}, negativos reales {t['negativos_reales']})",
            f"- decision positiva: decididos {p['decididos']}, cobertura {_f(p['cobertura'])}, precision {_f(p['precision'])}, recall {_f(p['recall'])}",
            f"- legitimo seguro: decididos {l['decididos']}, cobertura {_f(l['cobertura'])}, positivos entre los seguros {_f(l['tasa_positivos_entre_seguros'])}, "
            f"recall de legitimos {_f(l['recall_legitimos'])}",
            f"- abstencion: {a['n']} ({_f(a['tasa'])})",
            "", "| real \\ decision | POSITIVA | LEGITIMA_SEGURA | ABSTENCION |", "|---|---|---|---|",
            f"| positivo | {c['positivo_real']['POSITIVA']} | {c['positivo_real']['LEGITIMA_SEGURA']} | {c['positivo_real']['ABSTENCION']} |",
            f"| negativo | {c['negativo_real']['POSITIVA']} | {c['negativo_real']['LEGITIMA_SEGURA']} | {c['negativo_real']['ABSTENCION']} |", ""]


def a_markdown(inf: dict, doc_umbrales: dict) -> str:
    l = [f"# Calibracion de {VERSION_CASCADA}", "", f"> {inf['aviso']}", "", "## Umbrales (margen firmado de decision_function)", "",
         "```", json.dumps(inf["umbrales"], indent=1), "```", "", f"Criterio: {inf['criterio']}", "",
         f"Commit del codigo: `{doc_umbrales['commit_codigo']}` (cambios sin confirmar: {doc_umbrales['codigo_con_cambios_sin_confirmar']}) · "
         f"{doc_umbrales['creado_utc']}", ""]
    for k, m in inf["modelos"].items():
        l.append(f"- modelo {k}: `{m['version_modelo']}` sha256 `{m['sha256_modelo']}` dataset `{m['sha256_dataset']}` estado {m['estado']}")
    for titulo, bloque in (("Validacion (donde se eligieron los umbrales)", "validacion"),
                           ("Test: segunda mirada con umbrales ya fijados (test ya abierto antes; no es un test sellado nuevo)", "test_segunda_mirada")):
        l += ["", f"## {titulo}"]
        for k, t in inf[bloque].items():
            l += ["", f"### Modelo {k}", ""] + _filas_modelo(t)
    l += ["## Fuera de distribucion (cruzado)"]
    for k, b in inf["fuera_de_distribucion"].items():
        l += ["", f"### {k}", "", f"{b['nota']}", ""] + _filas_modelo(b["distribucion_modelo"])
    l += ["## Cascada completa en cada test CON puerta de idioma (D-CORREO-IA-02)", "", "```", json.dumps(inf["cascada_completa_en_test"], indent=1), "```", "",
          "## Cascada original SIN puerta de idioma (referencia)", "", "```", json.dumps(inf["cascada_sin_puerta_de_idioma_en_test"], indent=1), "```", ""]
    lat = inf["latencia"]
    l += ["## Latencia y memoria", "", f"- {lat['mensajes']} mensajes: mediana {lat['mediana_ms']:.2f} ms, p95 {lat['p95_ms']:.2f} ms, max {lat['max_ms']:.2f} ms ({lat['nota']})",
          f"- equipo: {lat['equipo']}"]
    l += [f"- modelo {k}: archivo {m['archivo_bytes']} bytes, memoria al cargar (tracemalloc) {m['tracemalloc_carga_bytes']} bytes" for k, m in inf["memoria"].items()]
    return "\n".join(l) + "\n"


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sp = p.add_subparsers(dest="cmd", required=True)
    c = sp.add_parser("calibrar")
    c.add_argument("--spaphish", required=True, help="directorio del experimento spaphish (dataset_tarea.csv y <corrida>/modelo)")
    c.add_argument("--meajor", required=True, help="directorio del experimento meajor")
    c.add_argument("--salida", required=True, help="directorio FUERA del repositorio")
    c.add_argument("--corrida", default="corrida_1")
    a = p.parse_args(argv)
    try:
        inf = calibrar(a.spaphish, a.meajor, a.salida, a.corrida)
    except (ValueError, OSError) as ex:
        print(f"ABORTADO: {ex}", file=sys.stderr)
        return 2
    print("OK umbrales=" + json.dumps(inf["umbrales"]))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
