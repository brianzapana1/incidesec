"""S111: experimento CONTROLADO del umbral aplicado SOLO cuando la clase candidata es LEGITIMO (unica decision que ENTREGA). Las amenazas (SPAM/PHISHING) y las abstenciones terminan
retenidas en una fuente publica, asi que su umbral no cambia la entrega. Para cada umbral t: legitimos entregados (candidata LEGITIMO y margen > t) y amenazas entregadas por error.
No selecciona nada por los ejemplos del propietario. Uso (desde ia/): python datos/propio/barrido_umbral_legitimo_s111.py <ruta_modelo>"""
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from evaluar_s110 import bateria, reserva  # noqa: E402
from evaluar_s111 import es111, lista_a_pares  # noqa: E402
from incidesec_ia.correo import cargar_multiclase  # noqa: E402

m = cargar_multiclase(sys.argv[1], permitir_ensayo=True)
clases = list(map(str, m.pipe.classes_))
iL = clases.index("LEGITIMO")


def puntajes(datos):
    d = m.pipe.decision_function([t for _, t in datos])
    top = np.argmax(d, axis=1)
    s = np.sort(d, axis=1)
    return top, s[:, -1] - s[:, -2]


print(f"modelo {sys.argv[1]} umbral actual {m.umbral}")
for nombre, datos in (("OOD", bateria()), ("ES110", reserva()), ("ES111", lista_a_pares(es111()))):
    top, mar = puntajes(datos)
    real = np.array([r for r, _ in datos])
    nleg, namen = int((real == "LEGITIMO").sum()), int((real != "LEGITIMO").sum())
    print(f"\n{nombre}: legitimos {nleg}, amenazas {namen}\n| t | legitimos entregados | amenazas entregadas por error |\n|---|---|---|")
    for t in (0.10, 0.20, 0.30, 0.408, 0.50, 0.70, 1.00, 1.50):
        ent = (top == iL) & (mar > t)
        print(f"| {t:.3f} | {int((ent & (real == 'LEGITIMO')).sum())}/{nleg} ({(ent & (real == 'LEGITIMO')).sum() / nleg:.1%}) | {int((ent & (real != 'LEGITIMO')).sum())}/{namen} ({(ent & (real != 'LEGITIMO')).sum() / namen:.2%}) |")
