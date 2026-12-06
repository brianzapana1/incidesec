"""Comparacion de candidatos IA 1 (TF-IDF + LinearSVC) de la sesion S77: metricas por particion permitida (train y val; el TEST SELLADO NO se abre) y bateria sintetica EXPLORATORIA.

Uso:  python evaluar_candidatos_s77.py <salida_dir> <nombre>=<carpeta_corrida> [<nombre>=<carpeta_corrida> ...]
Cada carpeta_corrida contiene modelo/ (modelo.joblib, manifiesto_modelo.json, particiones.json) y config_congelada.json (ruta del dataset).
Las cifras de la bateria sintetica NO se usan para elegir modelo (es una sonda exploratoria escrita a mano, sin etiquetas humanas). Margen de LinearSVC != probabilidad.
"""
import json
import re
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase  # noqa: E402
from incidesec_ia.entrenar import cargar_modelo  # noqa: E402
from incidesec_ia.evaluar import bootstrap_ic, margenes, metricas  # noqa: E402
from incidesec_ia.importar import leer_filas  # noqa: E402
from sensibilidad_abstencion import BATERIA  # noqa: E402

ETQ = ["LEGITIMO", "SPAM", "PHISHING"]
_ES = set("de la el que y en los para con por una su se las del al es un no mas como pero muy le lo si ya".split())
_EN = set("the and to of in for is you that with it this are on be your we have not at or from".split())


def idioma(t: str) -> str:
    """Heuristico (palabras funcionales y signos propios del espanol); solo para desglosar el informe, no es un dato del corpus."""
    p = re.findall(r"[a-záéíóúñü]+", t.lower())
    es, en = sum(w in _ES for w in p), sum(w in _EN for w in p)
    if re.search(r"[ñ¿¡]", t.lower()):
        es += 3
    return "es" if es > en else "en" if en > es else "ind"


def evaluar_particion(pipe, filas, umbral):
    y = [f["etiqueta"] for f in filas]
    pred, marg = margenes(pipe, [f["texto"] for f in filas])
    m = metricas(y, pred, ETQ)
    dec = [i for i, mg in enumerate(marg) if mg >= umbral]
    abst = [i for i in range(len(y)) if i not in set(dec)]
    err_dec = [i for i in dec if pred[i] != y[i]]
    por_clase_abst = {c: {"n": y.count(c), "abstiene": sum(1 for i in abst if y[i] == c)} for c in ETQ}
    r = {"n": len(y), "accuracy": m["accuracy"], "balanced_accuracy": m["recall_macro"], "precision_macro": m["precision_macro"], "recall_macro": m["recall_macro"],
         "f1_macro": m["f1_macro"], "por_clase": m["por_clase"], "matriz_confusion": m["matriz_confusion"],
         "bootstrap_ic95": bootstrap_ic(y, pred, ETQ, 1000, 42) if len(y) >= 5 else None,
         "sin_umbral": {"amenaza_a_legitimo": sum(1 for a, b in zip(y, pred) if a in ("SPAM", "PHISHING") and b == "LEGITIMO"),
                        "phishing_a_legitimo": sum(1 for a, b in zip(y, pred) if a == "PHISHING" and b == "LEGITIMO"),
                        "legitimo_a_amenaza": sum(1 for a, b in zip(y, pred) if a == "LEGITIMO" and b in ("SPAM", "PHISHING"))},
         "con_umbral": {"umbral": umbral, "cobertura": len(dec) / len(y) if y else None, "abstenciones": len(abst), "abstencion_por_clase_real": por_clase_abst,
                        "errores_entre_decididos": len(err_dec), "tasa_error_decididos": len(err_dec) / len(dec) if dec else None,
                        "amenaza_decidida_como_legitimo": sum(1 for i in dec if y[i] in ("SPAM", "PHISHING") and pred[i] == "LEGITIMO"),
                        "legitimo_decidido_como_amenaza": sum(1 for i in dec if y[i] == "LEGITIMO" and pred[i] in ("SPAM", "PHISHING"))}}
    leg = [i for i in range(len(y)) if y[i] == "LEGITIMO"]
    r["con_umbral"]["legitimos_abstenidos_pct"] = (sum(1 for i in leg if i in set(abst)) / len(leg)) if leg else None
    r["por_fuente"] = dict(Counter(f.get("corpus", "?") for f in filas))
    r["por_idioma_heuristico"] = dict(Counter(idioma(f["texto"]) for f in filas))
    return r


def bateria(carpeta_modelo):
    m = cargar_multiclase(carpeta_modelo, True)
    filas = [(e, m.clasificar(a, t, [])) for a, t, e in BATERIA]
    out = {"n": len(filas), "por_clase": {}}
    for c in ETQ:
        f = [r for e, r in filas if e == c]
        dec = [r for r in f if not r["abstencion"]]
        out["por_clase"][c] = {"n": len(f), "abstiene": len(f) - len(dec), "acierta": sum(r["categoria"] == c for r in dec), "erra": sum(r["categoria"] != c for r in dec)}
    out["amenazas_decididas_como_legitimo"] = sum(1 for e, r in filas if e != "LEGITIMO" and not r["abstencion"] and r["categoria"] == "LEGITIMO")
    out["legitimos_decididos_como_amenaza"] = sum(1 for e, r in filas if e == "LEGITIMO" and not r["abstencion"] and r["categoria"] != "LEGITIMO")
    return out


def main(argv):
    salida = Path(argv[0])
    salida.mkdir(parents=True, exist_ok=True)
    res = {}
    for par in argv[1:]:
        nombre, carpeta = par.split("=", 1)
        carpeta = Path(carpeta)
        pipe, man = cargar_modelo(carpeta / "modelo")
        cfg = json.loads((carpeta / "config_congelada.json").read_text(encoding="utf-8"))
        por_id = {f["id_ejemplo"]: f for f in leer_filas(Path(cfg["dataset"]))}
        ids = json.loads((carpeta / "modelo" / "particiones.json").read_text(encoding="utf-8"))
        ids = ids.get("ids", ids)
        umbral = float(man["umbral_abstencion"])
        r = {"version_modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"], "sha256_dataset": man["sha256_dataset"], "parametros": man["parametros"],
             "umbral_abstencion": umbral, "estado": man["estado"], "librerias": man.get("librerias"), "origen_particion": man.get("origen_particion"),
             "particiones": {p: len(ids.get(p, [])) for p in ("train", "val", "test")}, "TEST_ABIERTO": False}
        for p in ("train", "val"):  # el test sellado NO se evalua
            r[p] = evaluar_particion(pipe, [por_id[i] for i in ids.get(p, []) if i in por_id], umbral)
        r["bateria_sintetica_exploratoria"] = bateria(carpeta / "modelo")
        res[nombre] = r
    (salida / "resumen_candidatos.json").write_text(json.dumps(res, indent=1, ensure_ascii=False), encoding="utf-8")
    cab = "| candidato | n train/val | acc val | bal.acc val | F1 macro val [IC95] | umbral | cobertura val | abst. LEG val | err. decididos | amenaza->LEG decidida | LEG->amenaza decidida | bateria: LEG abst/18 | bateria: amenazas->LEG |\n|---|---|---|---|---|---|---|---|---|---|---|---|---|"
    lin = [cab]
    for n, r in res.items():
        v, c, b = r["val"], r["val"]["con_umbral"], r["bateria_sintetica_exploratoria"]
        ic = (v["bootstrap_ic95"] or {}).get("f1_macro")
        lin.append(f"| {n} | {r['particiones']['train']}/{r['particiones']['val']} | {v['accuracy']:.3f} | {v['balanced_accuracy']:.3f} | {v['f1_macro']:.3f} {ic if ic else ''} | {r['umbral_abstencion']:.3f} | "
                   f"{c['cobertura']:.3f} | {c['legitimos_abstenidos_pct']:.2f} | {c['errores_entre_decididos']} | {c['amenaza_decidida_como_legitimo']} | {c['legitimo_decidido_como_amenaza']} | "
                   f"{b['por_clase']['LEGITIMO']['abstiene']}/{b['por_clase']['LEGITIMO']['n']} | {b['amenazas_decididas_como_legitimo']} |")
    (salida / "resumen_candidatos.md").write_text("\n".join(lin) + "\n", encoding="utf-8")
    print("\n".join(lin))


if __name__ == "__main__":
    main(sys.argv[1:]) if len(sys.argv) > 2 else sys.exit(__doc__)
