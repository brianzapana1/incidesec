"""Evaluacion controlada de la normalizacion de texto en la inferencia (D-IA-COR-05). NUNCA abre el test sellado: solo la particion indicada (por defecto `val`).
No reentrena, no cambia etiquetas y no modifica el artefacto de origen.

Dos ordenes:
  crear-candidato  copia el artefacto (mismos pesos, mismo SHA-256 del modelo) a un directorio NUEVO con manifiesto propio: version nueva, `preprocesado` y
                   `preprocesado_sha256`. El artefacto original no se toca.
  evaluar          compara, sobre la particion indicada, tres entradas con el MISMO modelo:
                   A  texto del corpus tal cual (con marcadores [URL]/[EMAIL]) = lo que vio el entrenamiento;
                   B  los marcadores sustituidos por URLs/correos crudos sintéticos SIN normalizar (lo que hoy llegaria de un correo real);
                   C  B pasado por la normalizacion coherente con el entrenamiento (lo que haria el candidato).
                   Metricas: precision/recall/F1 macro, accuracy, cobertura, errores peligrosos A/B/C (cifras absolutas, denominadores, Wilson 95 %) por idioma.
                   Ademas: idempotencia de la limpieza sobre todo el texto de la particion y casos de estres (Unicode, cortos, largos, enlaces ofuscados).
LOSO NO se calcula aqui: exige reentrenar (ver PREPARACION_PRUEBAS_PENDIENTES / CRITERIOS P1) y el corpus ya esta normalizado, asi que el reentrenamiento con la
misma limpieza produciria el mismo modelo."""
from __future__ import annotations

import argparse
import csv
import json
import shutil
from math import sqrt
from pathlib import Path

import numpy as np

from .correo import detectar_idioma, unir
from .entrenar import cargar_modelo
from .preprocesado import PREPROCESADOS, VERSION_AMPLIADO_V3, limpiar_ampliado, sha256_preprocesado

CLASES = ("LEGITIMO", "SPAM", "PHISHING")
URLS = ["http://enlace.example.invalid/ruta", "https://www.ejemplo.invalid/a?b=1&c=2", "http://example.invalid/login", "https://seguro.example.invalid/verificar/123", "www.ejemplo.invalid/oferta"]
CORREOS = ["persona@ejemplo.invalid", "soporte.tecnico@empresa.example.invalid"]
ESTRES = {  # casos sinteticos: se comprueba la IGUALDAD de transformacion y que no falle; no se juzga la clase
    "url_cruda": "Verifique su cuenta en https://banco.example.invalid/login?u=1 hoy",
    "marcador": "Verifique su cuenta en [URL] hoy",
    "ofuscada": "Visite hxxps://evil[.]example/a o www.ejemplo.invalid/b",
    "unicode_ancho_cero": "Haga clic en https://x.example.invalid/​a‌b ahora",
    "unicode_acentos": "Atención: su contraseña vence. Ingrese en https://ejemplo.invalid",
    "corto": "ok",
    "vacio": "",
    "espacios": "   \n\n\n\n   texto    con    espacios   \n\n\n  ",
    "largo": ("Aviso importante de seguridad. " * 400) + "https://largo.example.invalid/fin",
}


def wilson(k: int, n: int, z: float = 1.96) -> list:
    if n == 0:
        return [None, None]
    p = k / n
    d = 1 + z * z / n
    c = p + z * z / (2 * n)
    a = z * sqrt(p * (1 - p) / n + z * z / (4 * n * n))
    return [round((c - a) / d, 4), round((c + a) / d, 4)]


def _tasa(k: int, n: int) -> dict:
    return {"n": k, "de": n, "tasa": round(k / n, 4) if n else None, "wilson95": wilson(k, n)}


def crear_candidato(origen: Path, destino: Path, version: str, preprocesado: str = VERSION_AMPLIADO_V3) -> dict:
    if destino.exists():
        raise FileExistsError(f"el destino ya existe: {destino}")
    if preprocesado not in PREPROCESADOS:
        raise ValueError("preprocesado desconocido")
    _, man = cargar_modelo(origen)  # verifica el SHA-256 del original
    destino.mkdir(parents=True)
    shutil.copy2(origen / "modelo.joblib", destino / "modelo.joblib")
    if (origen / "particiones.json").exists():
        shutil.copy2(origen / "particiones.json", destino / "particiones.json")
    nuevo = dict(man)
    nuevo.update({
        "version_modelo": version, "preprocesado": preprocesado, "preprocesado_sha256": sha256_preprocesado(preprocesado), "estado": "BORRADOR",
        "origen_candidato": {"version_modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"]},
        "notas": "Mismos pesos que el artefacto de origen; solo cambia el texto de inferencia (normalizacion coherente con el entrenamiento). Experimental.",
    })
    (destino / "manifiesto_modelo.json").write_text(json.dumps(nuevo, ensure_ascii=False, indent=2), encoding="utf-8")
    cargar_modelo(destino)  # el candidato tambien verifica su SHA-256
    return nuevo


def _cruda(texto: str, i: int) -> str:
    n = [i]

    def sig(lista):
        n[0] += 1
        return lista[n[0] % len(lista)]

    return texto.replace("[URL]", "\0U").replace("[EMAIL]", "\0E").replace("\0U", sig(URLS)).replace("\0E", sig(CORREOS))


def _decidir(pipe, textos: list[str], umbral: float) -> list:
    S = np.asarray(pipe.decision_function(textos), dtype=float)
    o = np.sort(S, axis=1)
    m = o[:, -1] - o[:, -2]
    clases = [str(c) for c in pipe.classes_]
    return [None if mm < umbral else clases[int(S[i].argmax())] for i, mm in enumerate(m)], [clases[int(x)] for x in S.argmax(axis=1)]


def _metricas(y: list, dec: list, bruto: list) -> dict:
    from sklearn.metrics import accuracy_score, f1_score, precision_score, recall_score
    n = len(y)
    d = [i for i, p in enumerate(dec) if p is not None]
    out = {
        "n": n, "decididos": len(d), "abstenciones": n - len(d), "cobertura": round(len(d) / n, 4) if n else None,
        "sin_abstencion": {"accuracy": round(accuracy_score(y, bruto), 4), "precision_macro": round(precision_score(y, bruto, average="macro", labels=list(CLASES), zero_division=0), 4),
                           "recall_macro": round(recall_score(y, bruto, average="macro", labels=list(CLASES), zero_division=0), 4),
                           "f1_macro": round(f1_score(y, bruto, average="macro", labels=list(CLASES), zero_division=0), 4)},
    }
    if d:
        yd, pd = [y[i] for i in d], [dec[i] for i in d]
        out["entre_decididos"] = {"accuracy": round(accuracy_score(yd, pd), 4), "precision_macro": round(precision_score(yd, pd, average="macro", labels=list(CLASES), zero_division=0), 4),
                                  "recall_macro": round(recall_score(yd, pd, average="macro", labels=list(CLASES), zero_division=0), 4),
                                  "f1_macro": round(f1_score(yd, pd, average="macro", labels=list(CLASES), zero_division=0), 4)}
    real = {c: sum(1 for t in y if t == c) for c in CLASES}
    cuenta = lambda a, b: sum(1 for i in d if y[i] == a and dec[i] == b)
    out["errores"] = {
        "A_phishing_decidido_legitimo": _tasa(cuenta("PHISHING", "LEGITIMO"), real["PHISHING"]),
        "B_spam_decidido_legitimo": _tasa(cuenta("SPAM", "LEGITIMO"), real["SPAM"]),
        "C1_legitimo_decidido_phishing": _tasa(cuenta("LEGITIMO", "PHISHING"), real["LEGITIMO"]),
        "C2_legitimo_decidido_spam": _tasa(cuenta("LEGITIMO", "SPAM"), real["LEGITIMO"]),
        "C3_phishing_spam_cruzados": _tasa(cuenta("PHISHING", "SPAM") + cuenta("SPAM", "PHISHING"), real["PHISHING"] + real["SPAM"]),
    }
    out["soporte"] = real
    return out


def _por_idioma(y, dec, bruto, idiomas) -> dict:
    res = {}
    for idioma in sorted(set(idiomas)):
        ix = [i for i, v in enumerate(idiomas) if v == idioma]
        res[idioma] = _metricas([y[i] for i in ix], [dec[i] for i in ix], [bruto[i] for i in ix])
    return res


def evaluar(modelo: Path, dataset: Path, particiones: Path, particion: str = "val") -> dict:
    if particion == "test":
        raise ValueError("el test sellado no se abre aqui")
    pipe, man = cargar_modelo(modelo)
    umbral = float(man["umbral_abstencion"])
    ids = set(json.loads(particiones.read_text(encoding="utf-8"))[particion])
    csv.field_size_limit(10**9)
    with dataset.open(encoding="utf-8", newline="") as f:
        filas = [r for r in csv.DictReader(f) if r["id_ejemplo"] in ids]
    y = [r["etiqueta"] for r in filas]
    A = [r["texto"] for r in filas]
    B = [_cruda(t, i) for i, t in enumerate(A)]
    C = [limpiar_ampliado(t) for t in B]
    idiomas = [detectar_idioma(t) for t in A]
    res = {"modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"], "preprocesado_manifiesto": man.get("preprocesado"), "particion": particion, "n": len(filas),
           "umbral_abstencion": umbral, "condiciones": {}}
    pred = {}
    for nombre, textos in (("A_corpus_con_marcadores", A), ("B_url_cruda_sin_normalizar", B), ("C_url_cruda_normalizada", C)):
        dec, bruto = _decidir(pipe, textos, umbral)
        pred[nombre] = (dec, bruto)
        res["condiciones"][nombre] = {"global": _metricas(y, dec, bruto), "por_idioma": _por_idioma(y, dec, bruto, idiomas)}
    ca = [i for i, t in enumerate(A) if "[URL]" in t or "[EMAIL]" in t]
    res["mensajes_con_marcador"] = len(ca)
    res["cambios_de_prediccion_con_marcador"] = {
        "B_frente_a_A": sum(1 for i in ca if pred["B_url_cruda_sin_normalizar"][0][i] != pred["A_corpus_con_marcadores"][0][i]),
        "C_frente_a_A": sum(1 for i in ca if pred["C_url_cruda_normalizada"][0][i] != pred["A_corpus_con_marcadores"][0][i]),
    }
    res["idempotencia_limpieza_sobre_particion"] = {"textos": len(A), "no_idempotentes": sum(1 for t in A if limpiar_ampliado(limpiar_ampliado(t)) != limpiar_ampliado(t))}
    res["estres"] = {k: {"limpio": limpiar_ampliado(v)[:80], "idempotente": limpiar_ampliado(limpiar_ampliado(v)) == limpiar_ampliado(v), "largo_limpio": len(limpiar_ampliado(v)),
                         "prediccion_cruda": _decidir(pipe, [v], umbral)[0][0], "prediccion_normalizada": _decidir(pipe, [limpiar_ampliado(v)], umbral)[0][0]} for k, v in ESTRES.items()}
    res["avisos"] = ["Particion de validacion: el umbral de abstencion se eligio en esta misma particion (sesgo optimista leve).",
                     "Las URLs/correos crudos son sinteticos y sustituyen a los marcadores: miden sensibilidad al formato, no el rendimiento con correo real.",
                     "Sin LOSO ni test sellado."]
    return res


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = ap.add_subparsers(dest="orden", required=True)
    c = sub.add_parser("crear-candidato")
    c.add_argument("--origen", required=True)
    c.add_argument("--destino", required=True)
    c.add_argument("--version", required=True)
    e = sub.add_parser("evaluar")
    e.add_argument("--modelo", required=True)
    e.add_argument("--dataset", required=True)
    e.add_argument("--particiones", required=True)
    e.add_argument("--particion", default="val")
    e.add_argument("--salida", required=True)
    a = ap.parse_args(argv)
    if a.orden == "crear-candidato":
        m = crear_candidato(Path(a.origen), Path(a.destino), a.version)
        print(json.dumps({k: m[k] for k in ("version_modelo", "preprocesado", "preprocesado_sha256", "sha256_modelo", "estado")}, ensure_ascii=False, indent=2))
        return 0
    r = evaluar(Path(a.modelo), Path(a.dataset), Path(a.particiones), a.particion)
    Path(a.salida).parent.mkdir(parents=True, exist_ok=True)
    Path(a.salida).write_text(json.dumps(r, ensure_ascii=False, indent=2), encoding="utf-8")
    print("escrito", a.salida)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
