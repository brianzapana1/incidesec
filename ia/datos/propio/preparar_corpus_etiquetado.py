"""Arma `corpus.csv` para etiquetado independiente con datos DISPONIBLES y AUTORIZADOS: semilla sintetica propia + muestra de SpaPhish (CC BY 4.0, es) y MeAJOR (CC BY 4.0, en).

  python preparar_corpus_etiquetado.py <carpeta_salida_fuera_del_repo> [--semilla-sintetica <csv>] [--spaphish <jsonl>] [--meajor <jsonl>] [--n-es 60] [--n-en 60] [--azar 42]

Salida (todo FUERA del repositorio):
  corpus.csv        id_ejemplo (opaco: M001...), texto, procedencia (dataset publico; SIN la etiqueta de la fuente), tipo_ejemplo, idioma, grupo_escenario (= id)
  mapa_origen.csv   id opaco -> origen, id original, etiqueta de la fuente: PRIVADO, NO se entrega a los revisores; sirve despues para comparar el acuerdo humano con la
                    etiqueta original (calidad de las etiquetas de la fuente), nunca para etiquetar.
Los ids opacos y el orden aleatorio evitan que el id o el grupo revelen la clase. Las etiquetas de la fuente son de sus autores, no de IncideSec. MeAJOR solo se muestrea en
ingles sin mezcla de idiomas (el spam de otros idiomas esta confundido con la clase). No se inventa ninguna etiqueta humana.
"""
import argparse
import csv
import json
import random
from pathlib import Path

MAX_CHARS = 4000


def _jsonl(ruta):
    with open(ruta, encoding="utf-8") as fh:
        for linea in fh:
            yield json.loads(linea)


def _muestra(filas, n, rng):
    filas = list(filas)
    rng.shuffle(filas)
    return filas[:n]


def construir(salida, sintetica, spaphish, meajor, n_es, n_en, azar):
    rng = random.Random(azar)
    items = []  # (origen, id_original, texto, procedencia, tipo, idioma, etiqueta_fuente)
    if sintetica:
        for f in csv.DictReader(open(sintetica, encoding="utf-8", newline="")):
            idioma = "en" if "idioma=en" in f["procedencia"] else "es"
            items.append(("SEMILLA_SINTETICA", f["id_ejemplo"], f["texto"], "sintetico inventado (generar_semilla_sintetica.py)", "SINTETICO", idioma, f["etiqueta"]))
    if spaphish:
        filas = [r for r in _jsonl(spaphish) if r["idioma"] == "es"]
        for et in ("PHISHING_SEGUN_FUENTE", "LEGITIMO_SEGUN_FUENTE"):
            for r in _muestra((x for x in filas if x["etiqueta_original"] == et), n_es // 2, rng):
                items.append(("SPAPHISH", r["id_ejemplo"], r["texto"][:MAX_CHARS], "SpaPhish doi:10.17632/hz2d6gz7pc.5 (CC BY 4.0)", "REAL_AUTORIZADO", "es", r["etiqueta_original"]))
    if meajor:
        filas = [r for r in _jsonl(meajor) if r["idioma"] == "en"]
        for et in ("DESEADO_SEGUN_FUENTE", "NO_DESEADO_SEGUN_FUENTE"):
            for r in _muestra((x for x in filas if x["etiqueta_original"] == et), n_en // 2, rng):
                items.append(("MEAJOR", r["id_ejemplo"], r["texto"][:MAX_CHARS], "MeAJOR v2.0 doi:10.5281/zenodo.18471483 (CC BY 4.0)", "REAL_AUTORIZADO", "en", r["etiqueta_original"]))
    rng.shuffle(items)
    salida = Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    with open(salida / "corpus.csv", "w", encoding="utf-8", newline="") as c, open(salida / "mapa_origen.csv", "w", encoding="utf-8", newline="") as m:
        wc = csv.DictWriter(c, fieldnames=["id_ejemplo", "texto", "procedencia", "tipo_ejemplo", "idioma", "grupo_escenario"])
        wm = csv.DictWriter(m, fieldnames=["id_ejemplo", "origen", "id_original", "etiqueta_fuente"])
        wc.writeheader()
        wm.writeheader()
        for n, (origen, idf, texto, proc, tipo, idioma, et) in enumerate(items, 1):
            i = f"M{n:03d}"
            wc.writerow({"id_ejemplo": i, "texto": texto, "procedencia": proc, "tipo_ejemplo": tipo, "idioma": idioma, "grupo_escenario": i})
            wm.writerow({"id_ejemplo": i, "origen": origen, "id_original": idf, "etiqueta_fuente": et})
    return len(items)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("salida")
    p.add_argument("--semilla-sintetica")
    p.add_argument("--spaphish")
    p.add_argument("--meajor")
    p.add_argument("--n-es", type=int, default=60)
    p.add_argument("--n-en", type=int, default=60)
    p.add_argument("--azar", type=int, default=42)
    a = p.parse_args()
    n = construir(a.salida, a.semilla_sintetica, a.spaphish, a.meajor, a.n_es, a.n_en, a.azar)
    print(f"{n} mensajes en {a.salida}/corpus.csv (mapa_origen.csv es PRIVADO: no se entrega a los revisores)")


if __name__ == "__main__":
    main()
