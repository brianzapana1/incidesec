"""P5: procesamiento reproducible de dos hojas de revision humana (R01, R02) y preparacion de la hoja ciega del tercer revisor (R03). Solo biblioteca estandar.

  python p5_procesar.py calcular hoja_revisor1.csv hoja_revisor2.csv corpus_revision.csv salida.json
  python p5_procesar.py r03      hoja_revisor1.csv hoja_revisor2.csv corpus_revision.csv carpeta_salida [--semilla 20261207]
  python p5_procesar.py r03analizar hoja_revisor1.csv hoja_revisor2.csv corpus_revision.csv carpeta_r03 (con hoja_R03_COMPLETADA.csv y r03_manifiesto_NO_ENTREGAR.json)

`calcular` valida (ids unicos y coincidentes, texto/idioma coincidentes con el corpus, etiquetas permitidas) y calcula acuerdo, kappa de Cohen global y por categoria (uno contra el resto) ANTES
de cualquier arbitraje, sobre las 150 filas (principal) y excluyendo las filas que alguno marco `dudoso=SI` (sensibilidad). Informa tambien indicadores de INDEPENDENCIA (coincidencias exactas de
`dudoso` y `notas`): son un dato a aclarar, no una acusacion. NO lee la clave de referencia ni predicciones de ningun modelo.
`r03` escribe `hoja_R03_ciega.csv` (id, texto, idioma, etiqueta, dudoso, notas: sin etiquetas, notas ni predicciones previas) con el 10 % de los acuerdos (semilla fija) MAS todos los mensajes que
algun revisor marco dudoso (no se descartan), en orden aleatorio, y `r03_manifiesto_NO_ENTREGAR.json` con la pertenencia de cada id y los SHA-256. Las hojas contienen correo de fuentes publicas:
no versionar. Un campo `etiqueta` vacio no vota; `dudoso=SI` con etiqueta vacia queda como «sin etiqueta» y cuenta en el denominador de acuerdo como desacuerdo (se informa aparte)."""
import argparse
import csv
import hashlib
import json
import math
import random
import sys
from collections import Counter
from pathlib import Path

CLASES = ("LEGITIMO", "SPAM", "PHISHING")


def _leer(ruta):
    csv.field_size_limit(10**9)
    with open(ruta, encoding="utf-8-sig", newline="") as fh:
        return list(csv.DictReader(fh))


def _sha(ruta):
    return hashlib.sha256(Path(ruta).read_bytes()).hexdigest()


def kappa(a, b, clases):
    n = len(a)
    po = sum(x == y for x, y in zip(a, b)) / n
    pe = sum((a.count(c) / n) * (b.count(c) / n) for c in clases)
    return po, pe, (1.0 if pe == 1 else (po - pe) / (1 - pe))


def validar(h1, h2, corpus):
    err = []
    i1, i2, ic = [r["id_ejemplo"] for r in h1], [r["id_ejemplo"] for r in h2], {r["id_ejemplo"]: r for r in corpus}
    if len(set(i1)) != len(i1) or len(set(i2)) != len(i2):
        err.append("ids repetidos en una hoja")
    if set(i1) != set(i2) or set(i1) != set(ic):
        err.append("los ids no coinciden entre hojas y corpus")
    for h, nombre in ((h1, "R01"), (h2, "R02")):
        for r in h:
            c = ic.get(r["id_ejemplo"])
            if c and (r["texto"] != c["texto"] or r["idioma"] != c["idioma"]):
                err.append(f"{nombre} {r['id_ejemplo']}: texto o idioma distinto del corpus")
            if r["etiqueta"].strip() and r["etiqueta"].strip() not in CLASES:
                err.append(f"{nombre} {r['id_ejemplo']}: etiqueta no permitida «{r['etiqueta']}»")
    return err


def calcular(h1, h2, corpus, salida):
    err = validar(h1, h2, corpus)
    if err:
        print("VALIDACION FALLIDA:\n- " + "\n- ".join(err[:20]))
        return 1
    p1, p2 = {r["id_ejemplo"]: r for r in h1}, {r["id_ejemplo"]: r for r in h2}
    ids = sorted(p1)
    e1, e2 = [p1[i]["etiqueta"].strip() or "SIN_ETIQUETA" for i in ids], [p2[i]["etiqueta"].strip() or "SIN_ETIQUETA" for i in ids]
    clases = CLASES + (("SIN_ETIQUETA",) if "SIN_ETIQUETA" in e1 + e2 else ())
    po, pe, k = kappa(e1, e2, clases)
    por_cat = {}
    for c in CLASES:
        a, b = [x == c for x in e1], [y == c for y in e2]
        pc, pec, kc = kappa(a, b, (True, False))
        por_cat[c] = {"acuerdo": round(pc, 4), "kappa_uno_contra_resto": round(kc, 4), "n_r01": sum(a), "n_r02": sum(b)}
    d1, d2 = [p1[i]["dudoso"].strip().upper() == "SI" for i in ids], [p2[i]["dudoso"].strip().upper() == "SI" for i in ids]
    limpio = [j for j in range(len(ids)) if not d1[j] and not d2[j]]
    sens = kappa([e1[j] for j in limpio], [e2[j] for j in limpio], clases) if limpio else (None, None, None)
    res = {
        "n": len(ids), "idiomas": dict(Counter(p1[i]["idioma"] for i in ids)),
        "sha256": {"hoja_R01": None, "hoja_R02": None},
        "R01": dict(Counter(e1)), "R02": dict(Counter(e2)),
        "acuerdo_observado": round(po, 6), "acuerdo_esperado": round(pe, 6), "kappa_cohen": round(k, 6),
        "matriz": {f"{a}|{b}": v for (a, b), v in sorted(Counter(zip(e1, e2)).items())},
        "por_categoria": por_cat,
        "sensibilidad_sin_dudosos": {"n": len(limpio), "acuerdo": None if sens[0] is None else round(sens[0], 6), "kappa": None if sens[2] is None else round(sens[2], 6)},
        "dudoso": {"R01_SI": sum(d1), "R02_SI": sum(d2), "algun_SI": sum(1 for a, b in zip(d1, d2) if a or b), "ambos_SI": sum(1 for a, b in zip(d1, d2) if a and b)},
        "independencia_indicadores": {
            "etiquetas_identicas": sum(x == y for x, y in zip(e1, e2)),
            "dudoso_identico": sum(a == b for a, b in zip(d1, d2)),
            "notas_identicas_literalmente": sum(p1[i]["notas"].strip() == p2[i]["notas"].strip() for i in ids),
            "notas_no_vacias_R01": sum(bool(p1[i]["notas"].strip()) for i in ids), "notas_no_vacias_R02": sum(bool(p2[i]["notas"].strip()) for i in ids),
            "criterio": "con revisores realmente independientes se espera algun desacuerdo de etiqueta, de dudoso y notas redactadas distinto; 100 % de coincidencia en los tres exige aclarar como se hicieron las revisiones",
        },
        "umbral_kappa": 0.60, "cumple_umbral_numerico": k >= 0.60,
        "advertencia": "kappa mide concordancia entre revisores, no exactitud del modelo ni de la etiqueta de la fuente; no es valido como P5 si las revisiones no fueron independientes",
    }
    Path(salida).write_text(json.dumps(res, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: res[k] for k in ("n", "R01", "R02", "acuerdo_observado", "acuerdo_esperado", "kappa_cohen", "sensibilidad_sin_dudosos", "dudoso", "independencia_indicadores")}, ensure_ascii=False, indent=1))
    return 0


def r03(h1, h2, corpus, carpeta, semilla):
    err = validar(h1, h2, corpus)
    if err:
        print("VALIDACION FALLIDA:\n- " + "\n- ".join(err[:20]))
        return 1
    p1, p2, pc = {r["id_ejemplo"]: r for r in h1}, {r["id_ejemplo"]: r for r in h2}, {r["id_ejemplo"]: r for r in corpus}
    acuerdos = sorted(i for i in p1 if p1[i]["etiqueta"].strip() and p1[i]["etiqueta"].strip() == p2[i]["etiqueta"].strip())
    desacuerdos = sorted(i for i in p1 if i not in acuerdos)
    dudosos = sorted(i for i in p1 if p1[i]["dudoso"].strip().upper() == "SI" or p2[i]["dudoso"].strip().upper() == "SI")
    rnd = random.Random(semilla)
    muestra = sorted(rnd.sample(acuerdos, max(1, math.ceil(0.10 * len(acuerdos))))) if acuerdos else []
    todos = sorted(set(muestra) | set(dudosos) | set(desacuerdos))
    rnd.shuffle(todos)
    d = Path(carpeta)
    d.mkdir(parents=True, exist_ok=True)
    hoja = d / "hoja_R03_ciega.csv"
    with open(hoja, "w", encoding="utf-8-sig", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["id_ejemplo", "texto", "idioma", "etiqueta", "dudoso", "notas"])
        for i in todos:
            w.writerow([i, pc[i]["texto"], pc[i]["idioma"], "", "", ""])
    man = {"semilla": semilla, "regla": "10 % de los acuerdos (redondeo hacia arriba) + todos los marcados dudoso por algun revisor + todos los desacuerdos",
           "n_hoja": len(todos), "muestra_10pct_de_acuerdos": muestra, "dudosos": dudosos, "desacuerdos": desacuerdos,
           "sha256": {"hoja_R03_ciega.csv": _sha(hoja)}}
    (d / "r03_manifiesto_NO_ENTREGAR.json").write_text(json.dumps(man, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"hoja R03: {len(todos)} filas ({len(muestra)} muestra de acuerdos, {len(dudosos)} dudosos, {len(desacuerdos)} desacuerdos; con solapes); {hoja}")
    return 0


def r03analizar(h1, h2, corpus, carpeta):
    """Resultado formal del tercer revisor: acuerdo con el consenso R01=R02 en las 45 filas y POR SEPARADO en la muestra del 10 % de acuerdos y en los casos dudosos; discrepancias (solo ids)."""
    err = validar(h1, h2, corpus)
    if err:
        print("VALIDACION FALLIDA:\n- " + "\n- ".join(err[:20]))
        return 1
    d = Path(carpeta)
    r3 = _leer(d / "hoja_R03_COMPLETADA.csv")
    man = json.loads((d / "r03_manifiesto_NO_ENTREGAR.json").read_text(encoding="utf-8"))
    p1, p2, pc = {r["id_ejemplo"]: r for r in h1}, {r["id_ejemplo"]: r for r in h2}, {r["id_ejemplo"]: r for r in corpus}
    ids3 = [r["id_ejemplo"] for r in r3]
    err3 = []
    if len(set(ids3)) != len(ids3) or set(ids3) != set(man["muestra_10pct_de_acuerdos"]) | set(man["dudosos"]) | set(man["desacuerdos"]):
        err3.append("los ids de R03 no coinciden con el manifiesto")
    err3 += [f"{r['id_ejemplo']}: etiqueta no permitida «{r['etiqueta']}»" for r in r3 if r["etiqueta"].strip() not in CLASES]
    err3 += [f"{r['id_ejemplo']}: texto o idioma distinto del corpus" for r in r3 if r["texto"] != pc[r["id_ejemplo"]]["texto"] or r["idioma"] != pc[r["id_ejemplo"]]["idioma"]]
    if err3:
        print("VALIDACION R03 FALLIDA:\n- " + "\n- ".join(err3[:20]))
        return 1
    q3 = {r["id_ejemplo"]: r for r in r3}
    muestra, dudosos = set(man["muestra_10pct_de_acuerdos"]), set(man["dudosos"])

    def bloque(ids):
        ids = sorted(ids)
        ok = sum(q3[i]["etiqueta"].strip() == p1[i]["etiqueta"].strip() for i in ids)
        return {"n": len(ids), "coinciden_con_R01_R02": ok, "acuerdo": round(ok / len(ids), 4) if ids else None}
    disc = sorted(i for i in ids3 if q3[i]["etiqueta"].strip() != p1[i]["etiqueta"].strip())
    e3 = [q3[i]["etiqueta"].strip() for i in sorted(ids3)]
    ec = [p1[i]["etiqueta"].strip() for i in sorted(ids3)]
    po, pe, k = kappa(e3, ec, CLASES)
    res = {
        "n": len(ids3), "idiomas": dict(Counter(q3[i]["idioma"] for i in ids3)), "R03": dict(Counter(e3)),
        "dudoso_SI_R03": sum(q3[i]["dudoso"].strip().upper() == "SI" for i in ids3), "notas_no_vacias": sum(bool(q3[i]["notas"].strip()) for i in ids3),
        "todas_45": bloque(ids3), "muestra_10pct_de_acuerdos": bloque(muestra), "casos_dudosos_de_R01_R02": bloque(dudosos), "solapes": len(muestra & dudosos),
        "kappa_R03_vs_consenso_45_informativo": round(k, 4),
        "discrepancias": [{"id": i, "consenso_R01_R02": p1[i]["etiqueta"].strip(), "R03": q3[i]["etiqueta"].strip(), "en_muestra_10pct": i in muestra, "marcado_dudoso_por_R01_R02": i in dudosos,
                           "R03_dudoso": q3[i]["dudoso"].strip().upper() == "SI"} for i in disc],
        "dudoso_SI_R03_en_muestra": sum(q3[i]["dudoso"].strip().upper() == "SI" for i in muestra),
        "sha256": {"hoja_R03_COMPLETADA.csv": _sha(d / "hoja_R03_COMPLETADA.csv")},
        "nota": "los desacuerdos NO se resuelven automaticamente hacia ninguna categoria: R03 contradice un consenso 2-1; el caso queda DISPUTADO y se informa; el 42/45 mezcla dos poblaciones distintas y no es el resultado de la muestra de 15",
    }
    (d / "p5_r03_resultado.json").write_text(json.dumps(res, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: v for k, v in res.items() if k != "discrepancias"}, ensure_ascii=False, indent=1))
    print("discrepancias:", json.dumps(res["discrepancias"], ensure_ascii=False))
    return 0


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("accion", choices=("calcular", "r03", "r03analizar"))
    p.add_argument("hoja1")
    p.add_argument("hoja2")
    p.add_argument("corpus")
    p.add_argument("salida")
    p.add_argument("--semilla", type=int, default=20261207)
    a = p.parse_args()
    h1, h2, c = _leer(a.hoja1), _leer(a.hoja2), _leer(a.corpus)
    if a.accion == "calcular":
        rc = calcular(h1, h2, c, a.salida)
        if rc == 0:
            r = json.loads(Path(a.salida).read_text(encoding="utf-8"))
            r["sha256"] = {"hoja_R01": _sha(a.hoja1), "hoja_R02": _sha(a.hoja2), "corpus_revision": _sha(a.corpus)}
            Path(a.salida).write_text(json.dumps(r, ensure_ascii=False, indent=1), encoding="utf-8")
        return rc
    if a.accion == "r03analizar":
        return r03analizar(h1, h2, c, a.salida)
    return r03(h1, h2, c, a.salida, a.semilla)


if __name__ == "__main__":
    sys.exit(main())
