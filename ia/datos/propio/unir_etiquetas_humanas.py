"""Une el etiquetado de DOS personas independientes y produce el dataset v2 listo para `python -m incidesec_ia.experimento`.
Entrada (CSV UTF-8): id_ejemplo, texto, procedencia, tipo_ejemplo (REAL_AUTORIZADO o SINTETICO), idioma, revisor1, revisor2, arbitraje
  - revisor1 y revisor2: LEGITIMO | SPAM | PHISHING (las dos etiquetas originales se CONSERVAN en el informe).
  - arbitraje: obligatorio solo si revisor1 != revisor2 (decision de una tercera persona o consenso documentado).
Reglas: sin etiqueta final no hay fila (no se inventan etiquetas); filas con desacuerdo sin arbitraje se excluyen y se listan; se calcula kappa de Cohen
(informativo, antes del arbitraje) y se aborta si es menor que --kappa-min (por defecto 0,6: acuerdarlo ANTES de etiquetar).
Los textos de entrada contienen correo real autorizado: la carpeta de entrada/salida debe estar FUERA del repositorio y nunca se versiona.
Uso:  python unir_etiquetas_humanas.py entrada.csv carpeta_salida [--kappa-min 0.6]"""
import argparse
import csv
import hashlib
import json
from collections import Counter
from pathlib import Path

CLASES = ("LEGITIMO", "SPAM", "PHISHING")
COLUMNAS = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]


def kappa(a, b):
    n = len(a)
    if n == 0:
        return float("nan")
    po = sum(x == y for x, y in zip(a, b)) / n
    ca, cb = Counter(a), Counter(b)
    pe = sum(ca[c] / n * cb[c] / n for c in CLASES)
    return 1.0 if pe == 1 else (po - pe) / (1 - pe)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("entrada")
    ap.add_argument("salida")
    ap.add_argument("--kappa-min", type=float, default=0.6)
    a = ap.parse_args()
    csv.field_size_limit(10**9)
    filas = list(csv.DictReader(open(a.entrada, encoding="utf-8", newline="")))
    r1 = [f["revisor1"].strip().upper() for f in filas]
    r2 = [f["revisor2"].strip().upper() for f in filas]
    if any(x not in CLASES for x in r1 + r2):
        raise SystemExit("hay etiquetas fuera de LEGITIMO/SPAM/PHISHING; corrija antes de unir")
    k = kappa(r1, r2)
    print(f"kappa de Cohen (antes del arbitraje) = {k:.3f} sobre {len(filas)} mensajes")
    if k < a.kappa_min:
        raise SystemExit(f"kappa {k:.3f} < {a.kappa_min}: corrija la guia de etiquetado y repita; no se produce dataset")
    salida, excluidas, finales = Path(a.salida), [], []
    for f, x, y in zip(filas, r1, r2):
        final = x if x == y else f.get("arbitraje", "").strip().upper()
        if final not in CLASES:
            excluidas.append(f["id_ejemplo"])
            continue
        tipo = f.get("tipo_ejemplo") or "REAL_AUTORIZADO"
        finales.append({"id_ejemplo": f["id_ejemplo"], "texto": f["texto"], "etiqueta": final, "fuente": "CORREO", "tipo_ejemplo": tipo,
                        "procedencia": f"ETIQUETA_HUMANA(2 revisores{'' if x == y else ' + arbitraje'}); " + (f.get("procedencia") or "") + f"; idioma={f.get('idioma', '')}",
                        "grupo_escenario": f.get("grupo_escenario") or f["id_ejemplo"], "estado": "CATEGORIA_CONOCIDA", "corpus": "E"})
    salida.mkdir(parents=True, exist_ok=True)
    ruta = salida / "dataset_propio_humano.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=COLUMNAS)
        w.writeheader()
        w.writerows(finales)
    inf = {"kappa": k, "mensajes": len(filas), "incluidos": len(finales), "excluidos_sin_arbitraje": excluidas,
           "desacuerdos": sum(x != y for x, y in zip(r1, r2)), "sha256": hashlib.sha256(ruta.read_bytes()).hexdigest(),
           "por_clase": dict(Counter(f["etiqueta"] for f in finales))}
    (salida / "informe_etiquetado.json").write_text(json.dumps(inf, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(inf, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
