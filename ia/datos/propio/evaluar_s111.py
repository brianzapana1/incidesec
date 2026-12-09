"""S111: comparacion de candidatos de correo por CONJUNTO, IDIOMA y LARGO, mas barrido de umbral (solo experimento controlado) y casos de diagnostico del propietario.
Conjuntos (ninguno se usa para entrenar ni para elegir el umbral):
  OOD      bateria comun de S105 (2450; mayoria ingles/aleman).
  ES110    reserva S110 (128 mensajes, 16 familias de plantillas).
  ES111    reserva S111 (660 mensajes, INTENCIONES distintas de las de entrenamiento, otros saludos y cierres; incluye la intencion «informe_ventas», fuera del entrenamiento).
  SONDA18  18 mensajes escritos a mano despues de entrenar S110 (n=18).
Los ejemplos ES110/ES111 son SINTETICOS (un solo autor); NO equivalen a correo real. Los casos del propietario son diagnostico, no prueba independiente.
Uso (desde ia/): python datos/propio/evaluar_s111.py <salida.md> nombre=ruta_modelo ... [--barrido nombre]
"""
import csv
import json
import os
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from evaluar_s110 import CASOS, CLASES, EXP, bateria, metricas, reserva  # noqa: E402
from incidesec_ia.correo import cargar_multiclase, detectar_idioma  # noqa: E402
from sonda_independiente_s110 import S as SONDA  # noqa: E402

CASOS["D legitimo informe de ventas (propietario)"] = ("LEGITIMO", "Informe de ventas", "Buenas tardes estimado, aqui le envio el informe de ventas, estoy atento a cualquier observación.\n\nMuy atentamente, Brian Zapana")


def es111():
    return [(r["etiqueta"], r["texto"], r["grupo_escenario"]) for r in csv.DictReader(open(EXP / "s111/es_s111_reserva.csv", encoding="utf-8", newline=""))]


def lista_a_pares(x):
    return [(a, b) for a, b, *_ in x]


def breve(texto):
    return "corto(<200)" if len(texto) < 200 else "largo(>=200)"


def tasa(m, datos, clave):
    """accuracy total y abstencion por (clase, subgrupo)."""
    g = defaultdict(lambda: [0, 0, 0])
    for real, t in datos:
        p = m.clasificar("", t)["categoria"] or "ABSTIENE"
        k = (real, clave(t))
        g[k][0] += 1
        g[k][1] += p == real
        g[k][2] += p == "ABSTIENE"
    return "; ".join(f"{k[0][:3]}-{k[1]} n={v[0]} ok={v[1]} abst={v[2]}" for k, v in sorted(g.items()))


def main():
    args = sys.argv[1:]
    salida = args[0]
    barrer = None
    if "--barrido" in args:
        barrer = args[args.index("--barrido") + 1]
        args = [a for a in args if a not in ("--barrido", barrer)]
    cands = dict(a.split("=", 1) for a in args[1:])
    B, E110, E111full = bateria(), reserva(), es111()
    E111 = lista_a_pares(E111full)
    IV = [(r, t) for r, t, g in E111full if g.endswith("informe_ventas")]
    SOND = [(real, a + "\n\n" + t) for real, a, t in SONDA]
    out = ["# S111: comparacion por conjunto, idioma y largo (NO validacion formal)\n",
           f"OOD {len(B)}; ES110 {len(E110)}; ES111 {len(E111)} (de ellos «informe_ventas» {len(IV)}); SONDA18 {len(SOND)}. Abstencion = fallo en accuracy total.\n"]
    tabla = []
    for nombre, ruta in cands.items():
        m = cargar_multiclase(ruta, permitir_ensayo=True)
        man = json.load(open(Path(ruta) / "manifiesto_modelo.json", encoding="utf-8"))
        out.append(f"\n## {nombre} (`{man['version_modelo']}`, sha256 `{str(man['sha256_modelo'])[:12]}`, umbral {m.umbral})")
        fila = {}
        for k, d in (("OOD", B), ("ES110", E110), ("ES111", E111), ("INFORME_VENTAS", IV), ("SONDA18", SOND)):
            v = metricas(m, d)
            fila[k] = v
            out.append(f"- {k}: cobertura {v['cob']:.3f}; acc total {v['acc_total']:.3f}; acc entre decididos {v['acc_dec']:.3f}; F1m {v['f1m']:.3f}; PHI->LEG {v['ph_leg']}; SPAM->LEG {v['sp_leg']}; LEG->SPAM {v['leg_sp']}; LEG->PHI {v['leg_ph']}")
            if k in ("OOD", "ES111"):
                out.append("  - " + " | ".join(v["clases"]))
        out.append("- ES111 por largo: " + tasa(m, E111, lambda t: breve(t)))
        out.append("- OOD por idioma: " + tasa(m, B, lambda t: detectar_idioma(t[:3000])))
        casos = []
        for c, (real, a, t) in CASOS.items():
            r = m.clasificar(a, t)
            casos.append(f"{c.split(' (')[0]}: {r['categoria'] or 'ABSTIENE'} (m {r['margenes']['top1_top2']})")
        out.append("- casos: " + " || ".join(casos))
        tabla.append((nombre, fila))
        if barrer == nombre:
            out.append(f"\n### Barrido de umbral de {nombre} (experimento controlado; NO se elige por mis ejemplos)\n| umbral | OOD cob | OOD LEG->amenaza | OOD PHI->LEG | OOD SPAM->LEG | ES111 cob | ES111 acc total | ES111 LEG->amenaza | ES111 amenaza->LEG |\n|---|---:|---|---|---|---:|---:|---|---|")
            u0 = m.umbral
            for u in (0.15, 0.25, u0, 0.5, 0.7, 1.0):
                m.umbral = u
                o, e = metricas(m, B), metricas(m, E111)
                la = lambda x: str(int(x['leg_sp'].split('/')[0]) + int(x['leg_ph'].split('/')[0])) + "/" + x['leg_sp'].split('/')[1]
                al = str(int(e['ph_leg'].split('/')[0]) + int(e['sp_leg'].split('/')[0]))
                out.append(f"| {u:.3f}{' (actual)' if u == u0 else ''} | {o['cob']:.3f} | {la(o)} | {o['ph_leg']} | {o['sp_leg']} | {e['cob']:.3f} | {e['acc_total']:.3f} | {la(e)} | {al} |")
            m.umbral = u0
    out.append("\n## Resumen\n| modelo | OOD cob | OOD F1m | OOD PHI->LEG | OOD SPAM->LEG | OOD LEG->amen. | ES111 cob | ES111 acc | ES111 F1m | ES111 LEG->amen. | ES111 amen.->LEG | SONDA18 acc | INFORME_VENTAS acc |\n|---|---:|---:|---|---|---|---:|---:|---:|---|---|---:|---:|")
    la = lambda x: str(int(x['leg_sp'].split('/')[0]) + int(x['leg_ph'].split('/')[0])) + "/" + x['leg_sp'].split('/')[1]
    for nombre, f in tabla:
        o, e, s, iv = f["OOD"], f["ES111"], f["SONDA18"], f["INFORME_VENTAS"]
        al = str(int(e['ph_leg'].split('/')[0]) + int(e['sp_leg'].split('/')[0])) + "/" + str(e['n']['PHISHING'] + e['n']['SPAM'])
        out.append(f"| {nombre} | {o['cob']:.3f} | {o['f1m']:.3f} | {o['ph_leg']} | {o['sp_leg']} | {la(o)} | {e['cob']:.3f} | {e['acc_total']:.3f} | {e['f1m']:.3f} | {la(e)} | {al} | {s['acc_total']:.3f} | {iv['acc_total']:.3f} |")
    Path(salida).write_text("\n".join(out) + "\n", encoding="utf-8")
    print("\n".join(out))


if __name__ == "__main__":
    main()
