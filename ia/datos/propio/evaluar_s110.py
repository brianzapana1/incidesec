"""S110: comparacion de candidatos de correo en DOS conjuntos NO usados para entrenar ni elegir (con el mismo codigo que sirve FastAPI: cargar_multiclase) y casos de diagnostico.
 1) bateria OOD comun de S105 (v5b_pp_todos.csv, semilla 42, hasta 250 por fuente y clase; mayoritariamente ingles/aleman).
 2) RESERVA en espanol: 16 familias de plantillas (es_s110_reserva.csv) NUNCA entrenadas ni usadas para elegir. Son 128 mensajes pero ~16 casos independientes (variantes de plantilla).
 3) casos A/B/C del propietario (diagnostico y regresion; NO son prueba estadistica).
Metricas: cobertura (decididos/total), accuracy sobre el total (abstencion = fallo) y entre decididos, F1 macro (abstencion = fallo), matriz y abstencion por clase, errores peligrosos.
Uso (desde ia/): python datos/propio/evaluar_s110.py <salida.md> nombre=ruta_modelo ...
"""
import csv
import json
import os
import random
import sys
from collections import defaultdict
from pathlib import Path

csv.field_size_limit(2**30)
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase  # noqa: E402

EXP = Path(os.path.expandvars(r"%LOCALAPPDATA%\IncideSec\datos-ia\experimentos"))
CLASES = ["LEGITIMO", "SPAM", "PHISHING"]
CASOS = {
    "A legitimo reunion (propietario)": ("LEGITIMO", "Confirmación de reunión y revisión de actividades",
        "Buenos días, Brian:\n\nConfirmamos nuestra reunión de seguimiento del proyecto para mañana a las 10:00.\n\nDurante la reunión revisaremos las actividades pendientes, los avances del equipo y la documentación correspondiente a las próximas entregas.\n\nPor favor, confirma tu disponibilidad para coordinar la agenda.\n\nMuchas gracias por tu colaboración.\n\nSaludos cordiales,\n\nDepartamento de Administración."),
    "B spam promocion (propietario)": ("SPAM", "¡¡OFERTA EXCLUSIVA!! 90% DE DESCUENTO SOLO HOY",
        "¡¡GRAN PROMOCIÓN ESPECIAL!!\n\nAproveche nuestras increíbles ofertas y descuentos de hasta el 90% en miles de productos.\n\n¡COMPRE AHORA! ¡NO PIERDA ESTA OPORTUNIDAD!\n\nTenemos promociones exclusivas, regalos gratuitos, premios especiales y beneficios para todos nuestros nuevos clientes.\n\nOferta limitada. Últimas unidades disponibles. Comparta esta promoción con todos sus amigos y familiares.\n\nPublicidad comercial masiva de productos y servicios."),
    "C phishing cuenta (reconstruido)": ("PHISHING", "URGENTE: Suspensión de su cuenta corporativa",
        "Estimado usuario:\n\nHemos detectado actividad inusual en su cuenta corporativa. Para evitar la suspensión debe verificar sus datos de acceso de inmediato en http://verifica-cuenta.example/acceso y confirmar su contraseña.\n\nDepartamento de Seguridad Informática"),
}


def bateria():
    ruta = EXP / "s99/corpus_v5_dev/v5b_pp_todos.csv"
    filas = [r for r in csv.DictReader(open(ruta, encoding="utf-8", newline="")) if r["corpus"] in {"v4_dev", "PP"} and r["etiqueta"] in CLASES]
    for r in filas:
        r["fuente"] = r["procedencia"] or r["corpus"]
    celdas = defaultdict(list)
    for r in filas:
        celdas[(r["fuente"].upper(), r["etiqueta"])].append(r)
    rnd = random.Random(42)
    out = []
    for k in sorted(celdas):
        rnd.shuffle(celdas[k])
        out += celdas[k][:250]
    return [(r["etiqueta"], r["texto"][:20000]) for r in out]


def reserva():
    return [(r["etiqueta"], r["texto"]) for r in csv.DictReader(open(EXP / "s110/es_s110_reserva.csv", encoding="utf-8", newline=""))]


def metricas(m, datos):
    conf = defaultdict(int)
    for real, t in datos:
        p = m.clasificar("", t)["categoria"] or "ABSTIENE"
        conf[(real, p)] += 1
    n = len(datos)
    dec = sum(v for (r, p), v in conf.items() if p != "ABSTIENE")
    ok = sum(conf[(c, c)] for c in CLASES)
    f1s, filas = [], []
    for c in CLASES:
        tp = conf[(c, c)]
        fp = sum(conf[(r, c)] for r in CLASES if r != c)
        fn = sum(v for (r, p), v in conf.items() if r == c and p != c)
        pr = tp / max(1, tp + fp)
        rc = tp / max(1, tp + fn)
        f1s.append(2 * tp / max(1, 2 * tp + fp + fn))
        tot = sum(v for (r, _), v in conf.items() if r == c)
        filas.append(f"{c}: n={tot} P={pr:.2f} R={rc:.2f} F1={f1s[-1]:.2f} abst={conf[(c, 'ABSTIENE')]}/{tot}")
    ph_leg, sp_leg = conf[("PHISHING", "LEGITIMO")], conf[("SPAM", "LEGITIMO")]
    leg_s, leg_p = conf[("LEGITIMO", "SPAM")], conf[("LEGITIMO", "PHISHING")]
    n = {c: sum(v for (r, _), v in conf.items() if r == c) for c in CLASES}
    return {"n": n, "cob": dec / n if isinstance(n, int) else dec / sum(n.values()), "acc_total": ok / sum(n.values()), "acc_dec": ok / max(1, dec), "f1m": sum(f1s) / 3,
            "ph_leg": f"{ph_leg}/{n['PHISHING']}", "sp_leg": f"{sp_leg}/{n['SPAM']}", "leg_sp": f"{leg_s}/{n['LEGITIMO']}", "leg_ph": f"{leg_p}/{n['LEGITIMO']}", "clases": filas,
            "conf": {f"{r}->{p}": v for (r, p), v in sorted(conf.items())}}


def main():
    salida = sys.argv[1]
    cands = dict(a.split("=", 1) for a in sys.argv[2:])
    B, E = bateria(), reserva()
    out = ["# S110: comparacion de candidatos (bateria OOD S105 y reserva en espanol; NO validacion formal)\n",
           f"Bateria OOD: {len(B)} mensajes. Reserva espanol: {len(E)} mensajes de 16 familias de plantillas (~16 casos independientes, mismo autor que el entrenamiento sintetico).\n"]
    tabla = []
    for nombre, ruta in cands.items():
        m = cargar_multiclase(ruta, permitir_ensayo=True)
        man = json.load(open(Path(ruta) / "manifiesto_modelo.json", encoding="utf-8"))
        res = {"OOD": metricas(m, B), "ES": metricas(m, E)}
        out.append(f"\n## {nombre} (`{man['version_modelo']}`, sha256 `{str(man['sha256_modelo'])[:12]}`, umbral {m.umbral})")
        for k, v in res.items():
            out.append(f"- {k}: cobertura {v['cob']:.3f}; accuracy total {v['acc_total']:.3f}; accuracy entre decididos {v['acc_dec']:.3f}; F1 macro (abst=fallo) {v['f1m']:.3f}; PHI->LEG {v['ph_leg']}; SPAM->LEG {v['sp_leg']}; LEG->SPAM {v['leg_sp']}; LEG->PHI {v['leg_ph']}")
            out.append("  - " + " | ".join(v["clases"]))
            out.append("  - matriz: " + json.dumps(v["conf"]))
        casos = []
        for c, (real, a, t) in CASOS.items():
            r = m.clasificar(a, t)
            casos.append(f"{c}: {r['categoria'] or 'ABSTIENE'} (margen {r['margenes']['top1_top2']}; leg {r['margenes']['puntaje_legitimo']}, phi {r['margenes']['puntaje_phishing']}, spam {r['margenes']['puntaje_spam']})")
        out.append("- casos: " + " || ".join(casos))
        tabla.append((nombre, res))
    out.append("\n## Resumen\n| modelo | OOD cob | OOD F1m | OOD PHI->LEG | OOD SPAM->LEG | OOD LEG->amenaza | ES cob | ES acc total | ES F1m | ES LEG->amenaza | ES PHI->LEG | ES SPAM->LEG |\n|---|---:|---:|---|---|---|---:|---:|---:|---|---|---|")
    for nombre, r in tabla:
        o, e = r["OOD"], r["ES"]
        la = lambda x: str(int(x['leg_sp'].split('/')[0]) + int(x['leg_ph'].split('/')[0])) + "/" + x['leg_sp'].split('/')[1]
        out.append(f"| {nombre} | {o['cob']:.3f} | {o['f1m']:.3f} | {o['ph_leg']} | {o['sp_leg']} | {la(o)} | {e['cob']:.3f} | {e['acc_total']:.3f} | {e['f1m']:.3f} | {la(e)} | {e['ph_leg']} | {e['sp_leg']} |")
    Path(salida).write_text("\n".join(out) + "\n", encoding="utf-8")
    print("\n".join(out))


if __name__ == "__main__":
    main()
