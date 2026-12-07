"""Corpus v4 DE DESARROLLO (S96): corpus F (SOLO su particion train) + SpamAssassin, Ling y CEAS_08 del registro Zenodo 8339691 (CC BY 4.0; citar Champa, Rabbi y Zibran 2024).
Sirve para medir si una segunda/tercera PROCEDENCIA en ingles de LEGITIMO y SPAM mejora el LOSO. No toca val ni test de F (no se leen) y NO es una evaluacion final.

Reglas de transformacion (documentadas, con sus limites):
  - Ling y SpamAssassin: label 0 = ham -> LEGITIMO; label 1 = spam -> SPAM. (No se convierte ningun positivo en PHISHING.)
  - CEAS_08: label 0 = ham -> LEGITIMO. label 1 mezcla spam y phishing sin distinguirlos: se EXCLUYE (no se inventa una etiqueta).
  - texto = asunto + salto + cuerpo; minimo 30 caracteres; duplicados aproximados (300 primeros caracteres normalizados) dentro de la fuente y contra F se descartan (se queda el primero).
  - tope por fuente y clase (--tope, semilla fija) para que ninguna fuente nueva domine.
  - etiquetas de fuente publica, SIN revision humana de IncideSec (procedencia lo declara).

  python construir_corpus_v4_dev.py corpus_f.csv particiones_F.json carpeta_datos_nuevos salida_dir [--tope 3000] [--semilla 20261207]
Salida: corpus_v4_dev.csv (mismas columnas que corpus F), particiones_v4_dev.json (solo train), manifiesto_v4_dev.json (hashes y conteos)."""
import argparse
import csv
import hashlib
import json
import random
import re
from collections import Counter
from pathlib import Path

CAMPOS = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]
FUENTES = {"SpamAssasin.csv": ("SPAMASSASSIN", {"0": "LEGITIMO", "1": "SPAM"}), "Ling.csv": ("LING", {"0": "LEGITIMO", "1": "SPAM"}), "CEAS_08.csv": ("CEAS08", {"0": "LEGITIMO"})}


def norm(t):
    return re.sub(r"[^a-z0-9 ]+", "", re.sub(r"\s+", " ", t.lower())).strip()


def h300(t):
    return hashlib.sha1(norm(t)[:300].encode()).hexdigest()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("corpus_f")
    p.add_argument("particiones")
    p.add_argument("nuevos")
    p.add_argument("salida")
    p.add_argument("--tope", type=int, default=3000)
    p.add_argument("--semilla", type=int, default=20261207)
    a = p.parse_args()
    csv.field_size_limit(10**9)
    train = set(json.loads(Path(a.particiones).read_text(encoding="utf-8"))["train"])
    base = [r for r in csv.DictReader(open(a.corpus_f, encoding="utf-8", newline="")) if r["id_ejemplo"] in train]
    vistos = {h300(r["texto"]) for r in csv.DictReader(open(a.corpus_f, encoding="utf-8", newline=""))}  # contra TODO F (solo huellas), para no solapar con val/test
    rnd = random.Random(a.semilla)
    filas, cuentas = list(base), {}
    for archivo, (nombre, mapa) in FUENTES.items():
        ruta = Path(a.nuevos) / archivo
        cand = {c: [] for c in set(mapa.values())}
        n_total = n_corto = n_dup = n_excl = 0
        for i, r in enumerate(csv.DictReader(open(ruta, encoding="utf-8", newline=""))):
            n_total += 1
            et = mapa.get(r["label"])
            if et is None:
                n_excl += 1
                continue
            texto = ((r.get("subject") or "") + "\n" + (r.get("body") or "")).strip()
            if len(texto) < 30:
                n_corto += 1
                continue
            h = h300(texto)
            if h in vistos:
                n_dup += 1
                continue
            vistos.add(h)
            cand[et].append((i, texto))
        usados = {}
        for et, lista in cand.items():
            rnd.shuffle(lista)
            for i, texto in lista[: a.tope]:
                filas.append({"id_ejemplo": f"{nombre[:3]}{i:06d}", "texto": texto, "etiqueta": et, "fuente": "CORREO", "tipo_ejemplo": "PUBLICO",
                              "procedencia": f"ETIQUETA_DE_LA_FUENTE_NO_REVISADA_POR_INCIDESEC; origen={nombre}; Zenodo 8339691 CC BY 4.0", "grupo_escenario": f"{nombre}:{i}", "estado": "", "corpus": "v4_dev"})
            usados[et] = min(len(lista), a.tope)
        cuentas[nombre] = {"filas_archivo": n_total, "excluidas_por_etiqueta_ambigua": n_excl, "cortas": n_corto, "casi_duplicadas_descartadas": n_dup, "usadas": usados, "sha256": hashlib.sha256(ruta.read_bytes()).hexdigest()}
    out = Path(a.salida)
    out.mkdir(parents=True, exist_ok=True)
    with open(out / "corpus_v4_dev.csv", "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=CAMPOS, extrasaction="ignore")
        w.writeheader()
        w.writerows(filas)
    (out / "particiones_v4_dev.json").write_text(json.dumps({"train": [r["id_ejemplo"] for r in filas], "val": [], "test": []}), encoding="utf-8")
    man = {"semilla": a.semilla, "tope_por_fuente_y_clase": a.tope, "n_total": len(filas), "n_corpus_f_train": len(base), "nuevas": cuentas,
           "etiquetas": dict(Counter(r["etiqueta"] for r in filas)), "nota": "DESARROLLO: no usa val ni test de F; no es evaluacion final; etiquetas de fuente publica sin revision humana",
           "sha256_corpus": hashlib.sha256((out / "corpus_v4_dev.csv").read_bytes()).hexdigest()}
    (out / "manifiesto_v4_dev.json").write_text(json.dumps(man, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(man, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
