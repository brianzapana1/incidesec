"""P2-P4 por idioma y fuente SOLO en validacion (el test sellado NO se abre) + auditoria de contaminacion entre particiones, para un candidato congelado.

Uso:  python evaluar_p2_p4_validacion.py <carpeta_corrida> <salida_dir>
Lee el artefacto PROPIO (hash comprobado contra su manifiesto antes de cargar joblib) y el corpus de la config congelada (hash comprobado). Nada se reentrena ni se re-elige:
el umbral es el del manifiesto. Wilson 95 % para toda proporcion. Un denominador < 100 se rotula «informativo». Idioma heuristico (como en evaluar_candidatos_s77).
Contaminacion: ids solapados entre particiones y textos normalizados IDENTICOS en particiones distintas (duplicados exactos que cruzan train/val/test).
"""
import hashlib
import json
import math
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
from incidesec_ia.entrenar import cargar_modelo  # noqa: E402
from incidesec_ia.evaluar import margenes  # noqa: E402
from incidesec_ia.importar import leer_filas  # noqa: E402
from evaluar_candidatos_s77 import idioma  # noqa: E402

ETQ = ["LEGITIMO", "SPAM", "PHISHING"]


def sha(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def wilson(k, n, z=1.96):
    if n == 0:
        return None
    p = k / n
    d = 1 + z * z / n
    c = (p + z * z / (2 * n)) / d
    h = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / d
    return [round(max(0.0, c - h), 4), round(min(1.0, c + h), 4)]


def prop(k, n):
    return {"k": k, "n": n, "p": round(k / n, 4) if n else None, "wilson95": wilson(k, n), "informativo_n_menor_100": n < 100}


def norm(t):
    return re.sub(r"\W+", " ", t.lower()).strip()


def bloque(filas, pred, marg, umbral):
    y = [f["etiqueta"] for f in filas]
    n = len(y)
    dec = [i for i in range(n) if marg[i] >= umbral]
    out = {"n": n, "P2_cobertura": prop(len(dec), n)}
    out["P3_recall_abstencion_cuenta_como_fallo"] = {c: prop(sum(1 for i in dec if y[i] == c and pred[i] == c), y.count(c)) for c in ETQ}
    out["P3_recall_sin_abstencion"] = {c: prop(sum(1 for i in range(n) if y[i] == c and pred[i] == c), y.count(c)) for c in ETQ}
    out["P3_recall_entre_decididos"] = {c: prop(sum(1 for i in dec if y[i] == c and pred[i] == c), sum(1 for i in dec if y[i] == c)) for c in ETQ}
    ph, sp, lg = y.count("PHISHING"), y.count("SPAM"), y.count("LEGITIMO")
    out["P4_A_phishing_a_legitimo_decidido"] = prop(sum(1 for i in dec if y[i] == "PHISHING" and pred[i] == "LEGITIMO"), ph)
    out["P4_B_spam_a_legitimo_decidido"] = prop(sum(1 for i in dec if y[i] == "SPAM" and pred[i] == "LEGITIMO"), sp)
    out["P4_C1_legitimo_a_phishing_decidido"] = prop(sum(1 for i in dec if y[i] == "LEGITIMO" and pred[i] == "PHISHING"), lg)
    out["P4_C2_legitimo_a_spam_decidido"] = prop(sum(1 for i in dec if y[i] == "LEGITIMO" and pred[i] == "SPAM"), lg)
    out["abstenciones_por_clase"] = {c: sum(1 for i in range(n) if y[i] == c and i not in set(dec)) for c in ETQ}
    return out


def main(carpeta, salida):
    carpeta, salida = Path(carpeta), Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    man = json.loads((carpeta / "modelo" / "manifiesto_modelo.json").read_text(encoding="utf-8"))
    cfg = json.loads((carpeta / "config_congelada.json").read_text(encoding="utf-8"))
    assert sha(carpeta / "modelo" / "modelo.joblib") == man["sha256_modelo"], "el modelo no coincide con su manifiesto: no se carga"
    assert sha(Path(cfg["dataset"])) == man["sha256_dataset"] == cfg["sha256_dataset"], "el corpus no coincide con el manifiesto"
    pipe, man = cargar_modelo(carpeta / "modelo")
    umbral = float(man["umbral_abstencion"])
    por_id = {f["id_ejemplo"]: f for f in leer_filas(Path(cfg["dataset"]))}
    ids = json.loads((carpeta / "modelo" / "particiones.json").read_text(encoding="utf-8"))
    ids = ids.get("ids", ids)
    res = {"version_modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"], "sha256_dataset": man["sha256_dataset"], "umbral_abstencion": umbral, "test_abierto": False,
           "particiones": {p: len(ids[p]) for p in ("train", "val", "test")}}
    # contaminacion
    sol = {f"{a}-{b}": len(set(ids[a]) & set(ids[b])) for a, b in (("train", "val"), ("train", "test"), ("val", "test"))}
    textos = defaultdict(set)
    for p in ("train", "val", "test"):
        for i in ids[p]:
            if i in por_id:
                textos[hashlib.sha256(norm(por_id[i]["texto"]).encode()).hexdigest()].add(p)
    cruzan = Counter("+".join(sorted(v)) for v in textos.values() if len(v) > 1)
    res["contaminacion"] = {"ids_solapados": sol, "textos_identicos_en_varias_particiones": dict(cruzan), "ids_sin_fila_en_corpus": sum(1 for p in ids for i in ids[p] if i not in por_id)}
    filas = [por_id[i] for i in ids["val"] if i in por_id]
    pred, marg = margenes(pipe, [f["texto"] for f in filas])
    res["val_global"] = bloque(filas, pred, marg, umbral)
    res["val_por_idioma"] = {}
    for lg in ("es", "en", "ind"):
        idx = [i for i, f in enumerate(filas) if idioma(f["texto"]) == lg]
        if idx:
            res["val_por_idioma"][lg] = bloque([filas[i] for i in idx], [pred[i] for i in idx], [marg[i] for i in idx], umbral)
    res["val_por_fuente"] = {}
    for src in sorted({f.get("corpus", "?") for f in filas}):
        idx = [i for i, f in enumerate(filas) if f.get("corpus", "?") == src]
        res["val_por_fuente"][src] = bloque([filas[i] for i in idx], [pred[i] for i in idx], [marg[i] for i in idx], umbral)
    (salida / "p2_p4_validacion.json").write_text(json.dumps(res, indent=1, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({"contaminacion": res["contaminacion"], "P2": res["val_global"]["P2_cobertura"]}, ensure_ascii=False))
    for nombre, b in [("GLOBAL", res["val_global"])] + [(f"idioma {k}", v) for k, v in res["val_por_idioma"].items()] + [(f"fuente {k}", v) for k, v in res["val_por_fuente"].items()]:
        r3 = b["P3_recall_abstencion_cuenta_como_fallo"]
        print(f"{nombre:12} n={b['n']:5} cob={b['P2_cobertura']['p']} | P3(abst=fallo) L={r3['LEGITIMO']['p']} S={r3['SPAM']['p']} P={r3['PHISHING']['p']} | "
              f"P4 A={b['P4_A_phishing_a_legitimo_decidido']['k']}/{b['P4_A_phishing_a_legitimo_decidido']['n']} {b['P4_A_phishing_a_legitimo_decidido']['wilson95']} "
              f"B={b['P4_B_spam_a_legitimo_decidido']['k']}/{b['P4_B_spam_a_legitimo_decidido']['n']} {b['P4_B_spam_a_legitimo_decidido']['wilson95']}")


if __name__ == "__main__":
    main(*sys.argv[1:3]) if len(sys.argv) == 3 else sys.exit(__doc__)
