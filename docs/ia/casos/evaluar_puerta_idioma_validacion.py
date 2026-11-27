"""Evaluacion SOLO LECTURA (sin entrenar, sin tocar artefactos) de una variante de la cascada: puerta de idioma SIMETRICA.
Mide en las particiones de VALIDACION (nunca en test) cuantos mensajes cambian de salida si, en ingles, decide solo el modelo de spam.
Uso (desde la carpeta ia/ del repositorio):  python docs/../ia ... ->  cd ia ; <python del venv-ia> ..\\docs\\ia\\casos\\evaluar_puerta_idioma_validacion.py
Los umbrales ya fueron elegidos en validacion: las cifras son de la MISMA particion (optimistas); no sustituyen una evaluacion independiente."""
import collections
import json
import os
import sys
from pathlib import Path

sys.path.insert(0, os.getcwd())
from incidesec_ia import correo as C  # noqa: E402

E = Path(os.environ["LOCALAPPDATA"]) / "IncideSec" / "datos-ia" / "experimentos"
casc = C.cargar_cascada(E / "spaphish" / "corrida_1" / "modelo", E / "meajor" / "corrida_1" / "modelo", E / "correo_cascada_v1" / "umbrales_correo.json")
U = casc.umbrales


def decidir_simetrica(sp, ss, idioma):
    """en: solo el modelo de spam (SPAM o legitimo seguro, si no abstiene); es/indeterminado: igual que la cascada actual."""
    if idioma == "en":
        if C._alcanza(ss, U["spam"]):
            return "SPAM"
        return "LEGITIMO" if C._alcanza(-ss, U["legitimo_spam"]) else None
    return C.decidir(sp, ss, U, False)


def medir(nombre, directorio, positiva, clave_modelo):
    pipe_man = json.loads((E / directorio / "corrida_1" / "modelo" / "manifiesto_modelo.json").read_text(encoding="utf-8"))
    corpus = C._leer_corpus(E / directorio, "corrida_1", pipe_man, positiva)
    textos, y = corpus["val"]  # SOLO validacion
    unidos = [C.unir("", t) for t in textos]
    sp, ss = casc.margenes_lote(unidos)
    res = {"corpus": nombre, "particion": "validacion", "n": len(unidos), "por_idioma_detectado": dict(collections.Counter(C.detectar_idioma(t) for t in unidos))}
    for regla in ("actual", "simetrica"):
        tabla = collections.defaultdict(collections.Counter)
        for i, t in enumerate(unidos):
            idioma = C.detectar_idioma(t)
            cat = (C.decidir(float(sp[i]), float(ss[i]), U, idioma == "en") if regla == "actual" else decidir_simetrica(float(sp[i]), float(ss[i]), idioma))
            tabla[("positivo" if y[i] else "negativo", idioma)][cat or "ABSTENCION"] += 1
        res[regla] = {f"{k[0]}|{k[1]}": dict(v) for k, v in sorted(tabla.items())}
    return res


salida = [medir("MeAJOR (spam TREC frente a legitimo, ingles)", "meajor", C.ETIQ_SPAM, "spam"),
          medir("SpaPhish (phishing frente a legitimo, espanol)", "spaphish", C.ETIQ_PHISHING, "phishing")]
print(json.dumps(salida, ensure_ascii=False, indent=1))
