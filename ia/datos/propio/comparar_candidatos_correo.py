"""Comparacion de DESARROLLO de modelos de correo (TF-IDF + LinearSVC multiclase) sobre una bateria comun que NINGUN candidato vio al entrenar.
NO es validacion formal ni admision: no usa el test sellado, no ajusta umbrales ni hiperparametros y cada modelo usa su propio umbral y preprocesado (via cargar_multiclase,
el mismo codigo que sirve FastAPI). Bateria: filas de fuentes ausentes del corpus F y del dataset propio (SpamAssassin, Ling, CEAS_08 ham, Phishing Pot), muestreo estratificado
con semilla fija. Uso (desde ia/):  python datos/propio/comparar_candidatos_correo.py <corpus.csv> <salida.md> [--por-celda 300]"""
import argparse
import csv
import json
import os
import random
import sys
import time
from collections import defaultdict
from pathlib import Path

csv.field_size_limit(2**30)
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase, detectar_idioma  # noqa: E402

EXP = Path(os.path.expandvars(r"%LOCALAPPDATA%\IncideSec\datos-ia\experimentos"))
CANDIDATOS = {
    "ACTIVO propio-asistido-1": EXP / "propio_humano_v1/dataset_asistido_v1/corrida_1/modelo",
    "s77-F-E": EXP / "s77/corrida_F_E/modelo",
    "s77-L-B": EXP / "s77/corrida_L_B/modelo",
    "s77-L-C": EXP / "s77/corrida_L_C/modelo",
    "s77-L-D": EXP / "s77/corrida_L_D/modelo",
    "s77-L-E": EXP / "s77/corrida_L_E/modelo",
    "ampliado-3b": EXP / "ampliado_v3/corrida_3b/modelo",
}
CORPUS_NUEVOS = {"v4_dev", "PP"}  # columna `corpus` del csv de desarrollo: v4_dev = SpamAssassin/Ling/CEAS ham; PP = Phishing Pot (ninguno esta en F ni en el dataset propio)
CLASES = ["LEGITIMO", "SPAM", "PHISHING"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("corpus")
    ap.add_argument("salida")
    ap.add_argument("--por-celda", type=int, default=300)
    a = ap.parse_args()
    filas = [r for r in csv.DictReader(open(a.corpus, encoding="utf-8", newline="")) if r["corpus"] in CORPUS_NUEVOS and r["etiqueta"] in CLASES]
    for r in filas:
        r["fuente"] = r["procedencia"] or r["corpus"]
    celdas = defaultdict(list)
    for r in filas:
        celdas[(r["fuente"].upper(), r["etiqueta"])].append(r)
    rnd = random.Random(42)
    bateria = []
    for k in sorted(celdas):
        rnd.shuffle(celdas[k])
        bateria += celdas[k][: a.por_celda]
    for r in bateria:
        r["texto"] = r["texto"][:20000]
        r["idioma"] = detectar_idioma(r["texto"])
    out = [f"# Comparacion de desarrollo de candidatos de correo (bateria comun, NO validacion formal)\n",
           f"Bateria: {len(bateria)} mensajes de fuentes no vistas en entrenamiento por ningun candidato (corpus `{os.path.basename(a.corpus)}`, semilla 42, hasta {a.por_celda} por fuente y clase). "
           "Idioma detectado por `detectar_idioma` (palabras vacias). Abstencion = no decide (cuenta como fallo en recall, aparte en cobertura).\n",
           "Composicion: " + ", ".join(f"{k[0]}/{k[1]}={sum(1 for r in bateria if (r['fuente'].upper(), r['etiqueta']) == k)}" for k in sorted(celdas)) + "\n"]
    resumen = []
    for nombre, ruta in CANDIDATOS.items():
        if not (ruta / "manifiesto_modelo.json").exists():
            out.append(f"\n## {nombre}\nartefacto ausente\n")
            continue
        man = json.load(open(ruta / "manifiesto_modelo.json", encoding="utf-8"))
        try:
            m = cargar_multiclase(str(ruta), permitir_ensayo=True)
        except Exception as e:  # noqa: BLE001
            out.append(f"\n## {nombre}\nno cargable: {type(e).__name__}\n")
            continue
        t0 = time.perf_counter()
        res = [m.clasificar("", r["texto"]) for r in bateria]
        lat = (time.perf_counter() - t0) / len(bateria) * 1000
        conf = defaultdict(int)
        porid = defaultdict(lambda: [0, 0])  # (clase,idioma) -> [aciertos, total]
        porfu = defaultdict(lambda: [0, 0])
        for r, p in zip(bateria, res):
            real, pred = r["etiqueta"], p["categoria"] or "ABSTIENE"
            conf[(real, pred)] += 1
            for d, k in ((porid, (real, r["idioma"])), (porfu, (r["fuente"].upper(), real))):
                d[k][1] += 1
                d[k][0] += pred == real
        n = len(bateria)
        decididos = sum(v for (re, pr), v in conf.items() if pr != "ABSTIENE")
        rec = {c: sum(conf[(c, c)] for _ in [0]) / max(1, sum(v for (re, _), v in conf.items() if re == c)) for c in CLASES}
        f1 = []
        for c in CLASES:
            tp = conf[(c, c)]
            fp = sum(v for (re, pr), v in conf.items() if pr == c and re != c)
            fn = sum(v for (re, pr), v in conf.items() if re == c and pr != c)
            f1.append(2 * tp / max(1, 2 * tp + fp + fn))
        ph_leg = conf[("PHISHING", "LEGITIMO")]; sp_leg = conf[("SPAM", "LEGITIMO")]; leg_amen = conf[("LEGITIMO", "SPAM")] + conf[("LEGITIMO", "PHISHING")]
        n_ph = sum(v for (re, _), v in conf.items() if re == "PHISHING"); n_sp = sum(v for (re, _), v in conf.items() if re == "SPAM"); n_lg = sum(v for (re, _), v in conf.items() if re == "LEGITIMO")
        resumen.append((nombre, man.get("version_modelo"), str(man.get("sha256_modelo"))[:10], decididos / n, sum(f1) / 3, rec, ph_leg, n_ph, sp_leg, n_sp, leg_amen, n_lg, lat))
        out.append(f"\n## {nombre} (`{man.get('version_modelo')}`, sha256 `{str(man.get('sha256_modelo'))[:12]}…`, umbral {m.umbral}, estado {man.get('estado')})\n")
        out.append("| real \\ predicho | LEGITIMO | SPAM | PHISHING | ABSTIENE |\n|---|---:|---:|---:|---:|")
        for c in CLASES:
            out.append(f"| {c} | " + " | ".join(str(conf[(c, p)]) for p in CLASES + ["ABSTIENE"]) + " |")
        out.append("\nRecall por clase e idioma (acierto / total): " + "; ".join(f"{k[0]}-{k[1]} {v[0]}/{v[1]}" for k, v in sorted(porid.items())) + ".")
        out.append("\nRecall por fuente y clase: " + "; ".join(f"{k[0]}-{k[1]} {v[0]}/{v[1]} ({v[0] / max(1, v[1]):.2f})" for k, v in sorted(porfu.items())) + ".\n")
    out.append("\n## Resumen comparable\n")
    out.append("| Modelo | Cobertura | F1 macro (abst. = fallo) | Recall LEG / SPAM / PHI | PHI->LEG | SPAM->LEG | LEG->amenaza | ms/msg |\n|---|---:|---:|---|---:|---:|---:|---:|")
    for nombre, ver, sha, cob, f1m, rec, a1, na, b1, nb, c1, nc, lat in resumen:
        out.append(f"| {nombre} `{sha}` | {cob:.3f} | {f1m:.3f} | {rec['LEGITIMO']:.2f} / {rec['SPAM']:.2f} / {rec['PHISHING']:.2f} | {a1}/{na} ({a1 / max(1, na):.1%}) | {b1}/{nb} ({b1 / max(1, nb):.1%}) | {c1}/{nc} ({c1 / max(1, nc):.1%}) | {lat:.2f} |")
    open(a.salida, "w", encoding="utf-8").write("\n".join(out) + "\n")
    print("\n".join(out[-(len(resumen) + 4):]))


if __name__ == "__main__":
    main()
