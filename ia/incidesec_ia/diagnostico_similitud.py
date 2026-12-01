"""Diagnostico de la similitud lexica de incidentes (TF-IDF + coseno) con varias configuraciones de palabras funcionales y n-gramas. SOLO LECTURA, sin modelos
nuevos ni embeddings. Uso:  python -m incidesec_ia.diagnostico_similitud [--salida carpeta]

Que mide y que NO mide:
- CUADRUPLAS de polaridad (SINTETICAS, de diagnostico): ancla, parafrasis, opuesto (negacion) y control que solo cambia palabras funcionales. Metricas: (1) ve_la_negacion:
  sim(ancla, opuesto) < 1; (2) insensible_a_palabras_funcionales: sim(ancla, control) = 1; (3) la parafrasis es mas cercana que el opuesto (esta es una metrica DEBIL: la
  parafrasis cambia varias palabras y la negacion una; un coseno de bolsa de palabras no puede cumplirla). Son propiedades de la construccion, NO juicios humanos de
  relevancia: dos incidentes con polaridad opuesta del mismo tema pueden ser ambos antecedentes utiles.
- RUIDO FUNCIONAL: pares sin relacion tematica; se cuenta cuantos superan el umbral provisional 0,10 (el defecto que corrigio similares-coseno-2).
- PARES de la plantilla (8): solo se informan las similitudes; los juicios humanos siguen VACIOS (no se inventan)."""
from __future__ import annotations

import argparse
import csv
import json
from pathlib import Path

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import linear_kernel

from incidesec_ia.recuperar import PALABRAS_FUNCIONALES, UMBRAL_PROVISIONAL, Recuperador

NEGACIONES = frozenset({"no", "ni", "sin", "not"})
CONFIGS = {
    "original (sin lista, coseno-1)": dict(stop=None, ngram=(1, 1)),
    "actual (coseno-2)": dict(stop=PALABRAS_FUNCIONALES, ngram=(1, 1)),
    "revisada (conserva negaciones)": dict(stop=PALABRAS_FUNCIONALES - NEGACIONES, ngram=(1, 1)),
    "revisada + bigramas": dict(stop=PALABRAS_FUNCIONALES - NEGACIONES, ngram=(1, 2)),
    "actual + bigramas": dict(stop=PALABRAS_FUNCIONALES, ngram=(1, 2)),
}
# (id, ancla, mismo sentido (parafrasis), sentido opuesto, control: SOLO cambia palabras funcionales). Todo SINTETICO.
TRIPLETAS = [
    ("T01", "Inicio de sesion con autorizacion del responsable del sistema", "Inicio de sesion con autorizacion del responsable de la plataforma", "Inicio de sesion sin autorizacion del responsable del sistema", "Inicio de la sesion por autorizacion del responsable del sistema"),
    ("T02", "Malware detectado en el equipo de contabilidad", "Se detecto malware en el equipo del area de contabilidad", "Malware no detectado en el equipo de contabilidad", "Malware detectado en el equipo de la contabilidad"),
    ("T03", "Acceso permitido al servidor de archivos desde la red externa", "Se permitio el acceso al servidor de archivos desde la red externa", "Acceso no permitido al servidor de archivos desde la red externa", "Acceso permitido al servidor de los archivos desde la red externa"),
    ("T04", "Incidente confirmado de fuga de datos de clientes", "Se confirmo el incidente de fuga de datos de los clientes", "Incidente no confirmado de fuga de datos de clientes", "Incidente confirmado de la fuga de los datos de los clientes"),
    ("T05", "La copia de respaldo termino con exito en el servidor", "El respaldo del servidor termino con exito", "La copia de respaldo no termino con exito en el servidor", "La copia del respaldo termino con el exito en el servidor"),
    ("T06", "El usuario cambio su contrasena segun el procedimiento", "Cambio de contrasena realizado segun el procedimiento oficial", "El usuario cambio su contrasena sin seguir el procedimiento", "El usuario cambio la contrasena segun el procedimiento"),
    ("T07", "El antivirus bloqueo la descarga del archivo sospechoso", "La descarga del archivo sospechoso fue bloqueada por el antivirus", "El antivirus no bloqueo la descarga del archivo sospechoso", "El antivirus bloqueo la descarga de el archivo sospechoso"),
    ("T08", "Authorized access to the customer database from the office network", "Access to the customer database from the office network was authorized", "Unauthorized access to the customer database from the office network", "Authorized access to a customer database from the office network"),
    ("T09", "Malware detected on the finance laptop", "The finance laptop had malware detected", "Malware not detected on the finance laptop", "Malware detected on a finance laptop"),
    ("T10", "Incident confirmed: customer records were exposed", "Customer records exposure confirmed as an incident", "Incident not confirmed: customer records were not exposed", "Incident confirmed: the customer records were exposed"),
    ("T11", "Se detecto cifrado de archivos en la carpeta compartida", "Hay cifrado de archivos detectado en la carpeta compartida", "No se detecto cifrado de archivos en la carpeta compartida", "Se detecto cifrado de los archivos en la carpeta compartida"),
    ("T12", "Los intentos de acceso fueron bloqueados por el firewall", "El firewall bloqueo los intentos de acceso", "Los intentos de acceso no fueron bloqueados por el firewall", "Los intentos de acceso fueron bloqueados por un firewall"),
]
# Pares SIN relacion tematica que comparten sobre todo palabras funcionales (diagnostico del defecto de coseno-1).
RUIDO = [
    ("R01", "Correo que suplanta al banco en el area de la gerencia", "Se cayo la impresora de la sala de reuniones por falta de papel"),
    ("R02", "Intentos de acceso a la cuenta de un usuario de la empresa", "Cambio del logo en la pagina de inicio de la web de la empresa"),
    ("R03", "Disco lleno en el servidor de la oficina de ventas", "Laptop perdida en el transporte de la ciudad por la noche"),
    ("R04", "The email was sent to the team by the manager of the office", "The disk of the server is full because of the backups of the week"),
    ("R05", "Se reporto una llamada de un cliente por la factura de la compra", "Se actualizo el firmware del router de la sala de servidores"),
    ("R06", "El certificado del sitio de la empresa esta vencido desde el lunes", "El empleado del area de compras olvido el telefono en la oficina"),
]


def _sim(cfg: dict, consulta: str, candidatos: list[str]) -> list[float]:
    vec = TfidfVectorizer(strip_accents="unicode", sublinear_tf=True, stop_words=sorted(cfg["stop"]) if cfg["stop"] else None, ngram_range=cfg["ngram"]).fit([*candidatos, consulta])
    return [float(x) for x in linear_kernel(vec.transform([consulta]), vec.transform(candidatos)).ravel()]


def _verificar_equivalencia_con_recuperador() -> None:
    """La configuracion 'actual' debe dar EXACTAMENTE los puntajes de Recuperador.consultar (misma construccion)."""
    c = {"a": "acceso sin autorizacion al servidor", "b": "el disco del servidor esta lleno", "c": "correo falso del banco"}
    q = "acceso no autorizado al servidor de la empresa"
    real = dict(Recuperador(c).consultar(q, k=3, umbral=0.0))
    mio = dict(zip(["a", "b", "c"], _sim(CONFIGS["actual (coseno-2)"], q, [c["a"], c["b"], c["c"]])))
    for k, v in real.items():
        assert abs(mio[k] - v) < 1e-12, (k, mio[k], v)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--salida", default=None)
    ap.add_argument("--pares", default=str(Path(__file__).resolve().parents[1] / "datos" / "laboratorio" / "pares_similitud_plantilla.csv"))
    a = ap.parse_args()
    _verificar_equivalencia_con_recuperador()
    res = {}
    for nombre, cfg in CONFIGS.items():
        dist = [(_sim(cfg, a_, [m, o]), t) for t, a_, m, o, _c in TRIPLETAS]
        ok = sum(1 for (sm, so), _ in dist if sm > so)
        iguales = sum(1 for (sm, so), _ in dist if abs(sm - so) < 1e-12)
        dif = sum(sm - so for (sm, so), _ in dist) / len(dist)
        ve_neg = sum(1 for t, a_, m, o, c in TRIPLETAS if _sim(cfg, a_, [o])[0] < 0.999999)
        insensible = sum(1 for t, a_, m, o, c in TRIPLETAS if _sim(cfg, a_, [c])[0] > 0.999999)
        ruido = [_sim(cfg, x, [y])[0] for _, x, y in RUIDO]
        pares = []
        with open(a.pares, encoding="utf-8", newline="") as f:
            for r in csv.DictReader(f):
                pares.append((r["par_id"], _sim(cfg, r["consulta_titulo"] + "\n" + r["consulta_descripcion"], [r["candidato_titulo"] + "\n" + r["candidato_descripcion"]])[0]))
        res[nombre] = {
            "ve_la_negacion (sim ancla-opuesto < 1)": f"{ve_neg}/{len(TRIPLETAS)}", "insensible_a_palabras_funcionales (sim ancla-control = 1)": f"{insensible}/{len(TRIPLETAS)}", "parafrasis_mas_cercana_que_opuesto": f"{ok}/{len(TRIPLETAS)}", "tripletas_identicas": iguales, "diferencia_media_mismo_menos_opuesto": round(dif, 4),
            "ruido_sobre_umbral": f"{sum(1 for s in ruido if s >= UMBRAL_PROVISIONAL)}/{len(ruido)}", "ruido_max": round(max(ruido), 4),
            "pares_plantilla": {p: round(s, 4) for p, s in pares},
            "detalle_tripletas": {t: [round(sm, 4), round(so, 4)] for (sm, so), t in dist},
        }
    out = json.dumps(res, ensure_ascii=False, indent=2)
    if a.salida:
        Path(a.salida).mkdir(parents=True, exist_ok=True)
        (Path(a.salida) / "diagnostico_similitud.json").write_text(out, encoding="utf-8")
    print(out)


if __name__ == "__main__":
    main()
