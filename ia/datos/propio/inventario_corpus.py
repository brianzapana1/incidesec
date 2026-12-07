"""Inventario cuantitativo de un corpus de correo (S95): fuente x categoria x idioma, longitudes, procedencia, duplicados exactos/aproximados y CARENCIAS (celdas con pocos ejemplos o clases de una sola fuente).
Solo metadatos y conteos: no entrena, no evalua, no lee predicciones. Los conteos incluyen todas las particiones (no se usa ningun resultado del test sellado).

  python inventario_corpus.py corpus.csv particiones.json salida_dir [--minimo 100]
Escribe inventario.csv (una fila por fuente/categoria/idioma), carencias.md y resumen.json. Requiere el paquete ia (idioma(), _origen())."""
import argparse
import csv
import hashlib
import json
import re
import statistics
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
from incidesec_ia.optimizar import _origen  # noqa: E402
from evaluar_candidatos_s77 import idioma  # noqa: E402

CLASES = ("LEGITIMO", "SPAM", "PHISHING")
IDIOMAS = ("es", "en")


def norm(t):
    return re.sub(r"[^a-z0-9 ]+", "", re.sub(r"\s+", " ", t.lower())).strip()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("corpus")
    p.add_argument("particiones")
    p.add_argument("salida")
    p.add_argument("--minimo", type=int, default=100, help="celdas fuente/clase/idioma con menos ejemplos se informan como carencia")
    a = p.parse_args()
    csv.field_size_limit(10**9)
    filas = list(csv.DictReader(open(a.corpus, encoding="utf-8", newline="")))
    part = {i: k for k, v in json.load(open(a.particiones, encoding="utf-8")).items() for i in v}
    for r in filas:
        r["_src"], r["_lg"], r["_part"], r["_len"] = _origen(r), idioma(r["texto"]), part.get(r["id_ejemplo"], "SIN_PARTICION"), len(r["texto"])
        r["_lg"] = r["_lg"] if r["_lg"] in IDIOMAS else "otro"
    out = Path(a.salida)
    out.mkdir(parents=True, exist_ok=True)
    celdas = defaultdict(list)
    for r in filas:
        celdas[(r["_src"], r["etiqueta"], r["_lg"])].append(r)
    with open(out / "inventario.csv", "w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["fuente", "categoria", "idioma", "n", "train", "val", "test", "len_min", "len_mediana", "len_max", "tipo_ejemplo", "procedencia_principal"])
        for (s, e, lg), v in sorted(celdas.items()):
            L = [r["_len"] for r in v]
            pc = Counter(r["_part"] for r in v)
            w.writerow([s, e, lg, len(v), pc["train"], pc["val"], pc["test"], min(L), int(statistics.median(L)), max(L), "/".join(sorted({r["tipo_ejemplo"] for r in v})), Counter(r["procedencia"][:60] for r in v).most_common(1)[0][0]])
    # duplicados: exactos (texto normalizado completo) y aproximados (primeros 300 caracteres normalizados)
    ex, ap = defaultdict(list), defaultdict(list)
    for r in filas:
        n = norm(r["texto"])
        ex[hashlib.sha1(n.encode()).hexdigest()].append(r)
        ap[hashlib.sha1(n[:300].encode()).hexdigest()].append(r)
    dup_ex = [v for v in ex.values() if len(v) > 1]
    dup_ap = [v for v in ap.values() if len(v) > 1]
    cruza = lambda grupos: sum(1 for g in grupos if len({r["_src"] for r in g}) > 1)
    cruza_part = lambda grupos: sum(1 for g in grupos if len({r["_part"] for r in g}) > 1)
    # carencias
    carencias = []
    for s in sorted({r["_src"] for r in filas}):
        for e in CLASES:
            for lg in IDIOMAS:
                n = len(celdas.get((s, e, lg), []))
                if 0 < n < a.minimo:
                    carencias.append((s, e, lg, n))
    por_clase_idioma = {(e, lg): Counter(r["_src"] for r in filas if r["etiqueta"] == e and r["_lg"] == lg) for e in CLASES for lg in IDIOMAS}
    md = ["# Inventario y carencias del corpus", "", f"Corpus: `{a.corpus}` — {len(filas)} mensajes. Mínimo por celda informativa: {a.minimo}.", "",
          "## Clase × idioma: ¿en cuántas fuentes con ≥ mínimo aparece?", "| categoría | idioma | n total | fuentes con ≥ mínimo | reparto por fuente |", "|---|---|---|---|---|"]
    resumen = {"n": len(filas), "clase_idioma": {}}
    for (e, lg), c in por_clase_idioma.items():
        suf = [s for s, n in c.items() if n >= a.minimo]
        md.append(f"| {e} | {lg} | {sum(c.values())} | {len(suf)} | {dict(c.most_common())} |")
        resumen["clase_idioma"][f"{e}/{lg}"] = {"n": sum(c.values()), "fuentes_suficientes": len(suf), "reparto": dict(c)}
    md += ["", "## Combinaciones que impiden un LOSO válido (clase-idioma con menos de 2 fuentes suficientes)"]
    mal = [f"- **{e} / {lg}**: {len([1 for n in c.values() if n >= a.minimo])} fuente(s) con ≥ {a.minimo}" for (e, lg), c in por_clase_idioma.items() if len([1 for n in c.values() if n >= a.minimo]) < 2]
    md += mal or ["- ninguna"]
    md += ["", f"## Celdas fuente/clase/idioma con 1–{a.minimo - 1} ejemplos (informativas, no deciden)"] + [f"- {s} · {e} · {lg}: {n}" for s, e, lg, n in carencias]
    md += ["", "## Duplicados", f"- exactos (texto normalizado): {len(dup_ex)} grupos; entre fuentes distintas: {cruza(dup_ex)}; entre particiones distintas: {cruza_part(dup_ex)}",
           f"- aproximados (300 primeros caracteres normalizados): {len(dup_ap)} grupos; entre fuentes distintas: {cruza(dup_ap)}; entre particiones distintas: {cruza_part(dup_ap)}",
           "", "## Tipo de ejemplo y procedencia", f"- tipo_ejemplo: {dict(Counter(r['tipo_ejemplo'] for r in filas))}",
           f"- procedencia: {dict(Counter(r['procedencia'][:50] for r in filas).most_common(6))}"]
    (out / "carencias.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    resumen.update({"duplicados_exactos": len(dup_ex), "duplicados_aprox": len(dup_ap), "dup_aprox_entre_fuentes": cruza(dup_ap), "dup_aprox_entre_particiones": cruza_part(dup_ap)})
    (out / "resumen.json").write_text(json.dumps(resumen, ensure_ascii=False, indent=1), encoding="utf-8")
    print("\n".join(md))


if __name__ == "__main__":
    main()
