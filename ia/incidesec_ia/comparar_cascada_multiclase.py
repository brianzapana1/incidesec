"""Comparacion REPRODUCIBLE entre la cascada activa (correo-cascada-v1) y el modelo multiclase propio (TF-IDF + LinearSVC) sobre LA MISMA particion y con LAS MISMAS metricas.

  python -m incidesec_ia.comparar_cascada_multiclase --corrida <corrida_multiclase> --dir-phishing <modelo> --dir-spam <modelo> --umbrales <json> --salida <informe.json>
        [--particion val|test] [--permitir-test] [--permitir-ensayo] [--bootstrap 1000] [--excluir-solapamiento]

TIPO DE COMPARACION (metodologia): A es la cascada HISTORICA (entrenada con SpaPhish/MeAJOR) y B es un multiclase REENTRENADO con la particion propia. NO es una comparacion de
arquitecturas en igualdad de datos: es "modelo historico frente a modelo propio". Las filas que la cascada ya vio (`solapa_cascada=SI` en la procedencia, por origen o por texto) inflan
su metrica: `--excluir-solapamiento` las descarta (y las `NO_VERIFICADO`) para evaluar A solo con datos que no vio. Una comparacion de arquitecturas exige entrenar AMBAS (cascada de dos
etapas binarias y multiclase) con el mismo train y evaluarlas en el mismo val/test: pendiente de implementar (ver docs/ia/PROCEDIMIENTO_ETIQUETADO_Y_ENTRENAMIENTO_IA1.md).

- Las particiones salen de `<corrida>/modelo/particiones.json` (las del propio experimento): el multiclase no entrena con ellas y la cascada nunca entreno con datos propios.
- Cada sistema produce UNA decision por mensaje: categoria o abstencion (el multiclase se abstiene bajo su umbral de validacion; la cascada, por sus reglas). La abstencion
  cuenta como NO ENTREGA y como error de exhaustividad: no se oculta ni se reparte.
- Metricas comunes: cobertura, abstencion, exactitud sobre decididos, exactitud forzada (abstencion = error), precision/exhaustividad/F1 por clase, F1 macro, errores PELIGROSOS
  (SPAM o PHISHING decididos como LEGITIMO), legitimos entregados, desglose por idioma, y bootstrap PAREADO (mismos remuestreos) con IC de la diferencia.
- `val` por defecto. `test` exige --permitir-test y debe hacerse UNA vez, junto con `experimento abrir-test`, con los criterios ya fijados: es una segunda mirada al test.
- NO inventa etiquetas ni resultados: solo lee el dataset humano del experimento. Con la semilla sintetica el resultado demuestra la mecanica, no la calidad.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

import numpy as np

from .correo import cargar_cascada
from .entrenar import cargar_modelo
from .esquema import CATEGORIA_CONOCIDA
from .evaluar import con_abstencion, margenes
from .importar import leer_filas, sha256_archivo

CLASES = ("LEGITIMO", "SPAM", "PHISHING")
PELIGROSAS = ("SPAM", "PHISHING")


def _idioma(fila: dict) -> str:
    m = re.search(r"idioma=([a-z]{2})", fila.get("procedencia", "") or "")
    return m.group(1) if m else "desconocido"


def resumen(y: list[str], dec: list[str | None]) -> dict:
    """y = etiquetas humanas; dec = decision del sistema (None = abstencion)."""
    n = len(y)
    decididos = [i for i in range(n) if dec[i] is not None]
    ok = [dec[i] == y[i] for i in range(n)]
    por_clase = {}
    for c in CLASES:
        tp = sum(1 for i in range(n) if dec[i] == c and y[i] == c)
        pred = sum(1 for i in range(n) if dec[i] == c)
        real = sum(1 for i in range(n) if y[i] == c)
        p, r = (tp / pred if pred else None), (tp / real if real else None)
        f1 = (2 * p * r / (p + r)) if p and r else (0.0 if real else None)
        por_clase[c] = {"precision": p, "exhaustividad": r, "f1": f1, "soporte": real, "abstenciones": sum(1 for i in range(n) if y[i] == c and dec[i] is None)}
    f1s = [v["f1"] for v in por_clase.values() if v["f1"] is not None]
    peligrosos = sum(1 for i in range(n) if y[i] in PELIGROSAS and dec[i] == "LEGITIMO")
    riesgo = sum(1 for i in range(n) if y[i] in PELIGROSAS)
    legit = sum(1 for i in range(n) if y[i] == "LEGITIMO")
    return {"n": n, "cobertura": len(decididos) / n if n else None, "abstenciones": n - len(decididos), "tasa_abstencion": (n - len(decididos)) / n if n else None,
            "exactitud_sobre_decididos": (sum(ok[i] for i in decididos) / len(decididos)) if decididos else None,
            "exactitud_forzada": sum(ok) / n if n else None, "f1_macro_forzado": float(np.mean(f1s)) if f1s else None, "por_clase": por_clase,
            "errores_peligrosos": {"n": peligrosos, "sobre_mensajes_de_riesgo": riesgo, "tasa": peligrosos / riesgo if riesgo else None},
            "legitimos_entregados": {"n": sum(1 for i in range(n) if y[i] == "LEGITIMO" and dec[i] == "LEGITIMO"), "sobre_legitimos": legit}}


def bootstrap_pareado(y, dec_a, dec_b, n_boot: int, semilla: int) -> dict:
    """Mismos remuestreos para ambos sistemas: IC 95 % de la exactitud forzada de cada uno y de la diferencia (A - B)."""
    rng = np.random.default_rng(semilla)
    n = len(y)
    a = np.array([dec_a[i] == y[i] for i in range(n)], dtype=float)
    b = np.array([dec_b[i] == y[i] for i in range(n)], dtype=float)
    if n == 0:
        return {}
    idx = rng.integers(0, n, size=(n_boot, n))
    ma, mb = a[idx].mean(axis=1), b[idx].mean(axis=1)
    ic = lambda v: [float(np.percentile(v, 2.5)), float(np.percentile(v, 97.5))]
    return {"n_remuestreos": n_boot, "semilla": semilla, "A_cascada": {"exactitud_forzada": float(a.mean()), "ic95": ic(ma)},
            "B_multiclase": {"exactitud_forzada": float(b.mean()), "ic95": ic(mb)}, "diferencia_A_menos_B": {"valor": float(a.mean() - b.mean()), "ic95": ic(ma - mb)}}


def comparar(corrida: Path, dir_phishing, dir_spam, umbrales, particion: str, permitir_test: bool, permitir_ensayo: bool, n_boot: int, excluir_solapamiento: bool = False) -> dict:
    if particion == "test" and not permitir_test:
        raise SystemExit("la particion test exige --permitir-test (segunda mirada al test: coordinela con experimento abrir-test)")
    pipe, man = cargar_modelo(corrida / "modelo")
    cfg = json.loads((corrida / "config_congelada.json").read_text(encoding="utf-8"))
    ruta_ds = Path(cfg["dataset"])
    if sha256_archivo(ruta_ds) != man["sha256_dataset"]:
        raise SystemExit("el dataset cambio desde el entrenamiento")
    filas = {f["id_ejemplo"]: f for f in leer_filas(ruta_ds)}
    ids = json.loads((corrida / "modelo" / "particiones.json").read_text(encoding="utf-8"))[particion]
    cls = [filas[i] for i in ids if filas[i]["estado"] == CATEGORIA_CONOCIDA]
    vistas = [f for f in cls if "solapa_cascada=SI" in (f.get("procedencia") or "")]
    sin_verificar = [f for f in cls if "solapa_cascada=NO_VERIFICADO" in (f.get("procedencia") or "")]
    if excluir_solapamiento:
        quitar = {f["id_ejemplo"] for f in vistas + sin_verificar}
        cls = [f for f in cls if f["id_ejemplo"] not in quitar]
    if not cls:
        raise SystemExit(f"la particion {particion} no tiene casos con categoria conocida")
    y = [f["etiqueta"] for f in cls]
    # B: multiclase propio (su umbral de abstencion lo fijo la validacion, no esta particion)
    pred, marg = margenes(pipe, [f["texto"] for f in cls])
    dec_b = [None if d == "ABSTENCION" or d not in CLASES else d for d in con_abstencion(pred, marg, man["umbral_abstencion"])]
    # A: cascada activa
    casc = cargar_cascada(dir_phishing, dir_spam, umbrales, permitir_ensayo)
    dec_a = []
    for f in cls:
        r = casc.clasificar("", f["texto"])
        dec_a.append(None if r["abstencion"] else r["categoria"])
    idiomas = [_idioma(f) for f in cls]
    por_idioma = {i: {"n": idiomas.count(i), "A_cascada": resumen([y[k] for k in range(len(y)) if idiomas[k] == i], [dec_a[k] for k in range(len(y)) if idiomas[k] == i]),
                      "B_multiclase": resumen([y[k] for k in range(len(y)) if idiomas[k] == i], [dec_b[k] for k in range(len(y)) if idiomas[k] == i])} for i in sorted(set(idiomas))}
    return {"tipo_comparacion": "A_cascada_historica_vs_B_multiclase_reentrenado (no es igualdad de datos)", "excluye_solapamiento": excluir_solapamiento,
            "solapamiento": {"vistas_por_la_cascada": len(vistas), "no_verificadas": len(sin_verificar), "advertencia": None if excluir_solapamiento or not (vistas or sin_verificar) else "La metrica de A esta inflada por datos que la cascada ya vio: use --excluir-solapamiento."},
            "particion": particion, "n": len(y), "dataset_sha256": man["sha256_dataset"], "version_modelo_multiclase": man["version_modelo"],
            "modelos_cascada": [m.get("version_modelo") for m in casc.modelos], "umbral_abstencion_multiclase": man["umbral_abstencion"],
            "distribucion": {c: y.count(c) for c in CLASES}, "A_cascada": resumen(y, dec_a), "B_multiclase": resumen(y, dec_b), "por_idioma": por_idioma,
            "bootstrap_pareado": bootstrap_pareado(y, dec_a, dec_b, n_boot, man["semilla"]),
            "aviso": "Con un dataset sintetico esto demuestra la mecanica, no la calidad. Un modelo solo pasa a VALIDADO por decision humana con criterios fijados antes de medir."}


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--corrida", required=True)
    p.add_argument("--dir-phishing", required=True)
    p.add_argument("--dir-spam", required=True)
    p.add_argument("--umbrales", required=True)
    p.add_argument("--salida", required=True)
    p.add_argument("--particion", choices=("val", "test"), default="val")
    p.add_argument("--permitir-test", action="store_true")
    p.add_argument("--permitir-ensayo", action="store_true", help="solo para la semilla sintetica (datos de ensayo)")
    p.add_argument("--bootstrap", type=int, default=1000)
    p.add_argument("--excluir-solapamiento", action="store_true")
    a = p.parse_args(argv)
    inf = comparar(Path(a.corrida), a.dir_phishing, a.dir_spam, a.umbrales, a.particion, a.permitir_test, a.permitir_ensayo, a.bootstrap, a.excluir_solapamiento)
    texto = json.dumps(inf, indent=2, ensure_ascii=False, sort_keys=True)
    Path(a.salida).write_text(texto, encoding="utf-8")
    print(f"OK particion={inf['particion']} n={inf['n']} sha256_informe={hashlib.sha256(texto.encode()).hexdigest()}")
    for k in ("A_cascada", "B_multiclase"):
        r = inf[k]
        print(f"{k}: cobertura={r['cobertura']:.3f} exactitud_forzada={r['exactitud_forzada']:.3f} peligrosos={r['errores_peligrosos']['n']}/{r['errores_peligrosos']['sobre_mensajes_de_riesgo']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
