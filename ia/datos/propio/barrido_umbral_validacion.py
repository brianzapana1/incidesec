"""Barrido de umbral SOLO en validacion (candidato F_E congelado, test cerrado): que umbral, si existe, cumple P2/P3/P4 y a que costo."""
import json, sys
from pathlib import Path
RAIZ = Path(r"C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\ia")
sys.path.insert(0, str(RAIZ)); sys.path.insert(0, str(RAIZ / "datos" / "propio"))
from incidesec_ia.entrenar import cargar_modelo
from incidesec_ia.evaluar import margenes
from incidesec_ia.importar import leer_filas
from evaluar_candidatos_s77 import idioma
import evaluar_p2_p4_validacion as E

S = Path(r"C:\Users\zapan\AppData\Local\IncideSec\datos-ia\experimentos\s77\corrida_F_E")
man = json.loads((S / "modelo" / "manifiesto_modelo.json").read_text(encoding="utf-8"))
assert E.sha(S / "modelo" / "modelo.joblib") == man["sha256_modelo"]
pipe, man = cargar_modelo(S / "modelo")
cfg = json.loads((S / "config_congelada.json").read_text(encoding="utf-8"))
por_id = {f["id_ejemplo"]: f for f in leer_filas(Path(cfg["dataset"]))}
ids = json.loads((S / "modelo" / "particiones.json").read_text(encoding="utf-8")); ids = ids.get("ids", ids)
filas = [por_id[i] for i in ids["val"]]
pred, marg = margenes(pipe, [f["texto"] for f in filas])
lang = [idioma(f["texto"]) for f in filas]
y = [f["etiqueta"] for f in filas]


def metr(u, sel=None):
    idx = [i for i in range(len(y)) if sel is None or lang[i] == sel]
    dec = [i for i in idx if marg[i] >= u]
    n = len(idx)
    ph = sum(1 for i in idx if y[i] == "PHISHING"); sp = sum(1 for i in idx if y[i] == "SPAM")
    A = sum(1 for i in dec if y[i] == "PHISHING" and pred[i] == "LEGITIMO"); B = sum(1 for i in dec if y[i] == "SPAM" and pred[i] == "LEGITIMO")
    rec = {c: sum(1 for i in dec if y[i] == c and pred[i] == c) / max(1, sum(1 for i in idx if y[i] == c)) for c in ("LEGITIMO", "SPAM", "PHISHING")}
    return {"cob": len(dec) / n, "A": A / ph if ph else 0, "B": B / sp if sp else 0, "rec": rec, "nA": ph, "nB": sp}


print("umbral | cob | A glob | B glob | A es | B es | A en | B en | recall(abst=fallo) L/S/P glob | L/S/P es")
for u in [0.17, 0.3, 0.5, 0.7, 0.9, 1.0, 1.1, 1.2, 1.3, 1.5]:
    g, es, en = metr(u), metr(u, "es"), metr(u, "en")
    print(f"{u:5.2f} | {g['cob']:.3f} | {g['A']:.4f} | {g['B']:.4f} | {es['A']:.4f} | {es['B']:.4f}(n{es['nB']}) | {en['A']:.4f} | {en['B']:.4f} | "
          f"{g['rec']['LEGITIMO']:.3f}/{g['rec']['SPAM']:.3f}/{g['rec']['PHISHING']:.3f} | {es['rec']['LEGITIMO']:.3f}/{es['rec']['SPAM']:.3f}/{es['rec']['PHISHING']:.3f}")
