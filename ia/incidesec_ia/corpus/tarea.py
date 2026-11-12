"""Exporta un corpus con etiquetas ORIGINALES a un dataset de experimento independiente (formato v2 de experimento.py) y su configuracion.

La tarea declara su propio conjunto de etiquetas (p. ej. PHISHING_SEGUN_FUENTE / LEGITIMO_SEGUN_FUENTE): no es la taxonomia IncideSec y
sus resultados no validan el clasificador multiclase. La configuracion se escribe ANTES de correr (criterio de abstencion incluido).

  python -m incidesec_ia.corpus.tarea spaphish [--raiz ...]"""
from __future__ import annotations

import argparse
import csv
import json
from pathlib import Path

from ..esquema import COLUMNAS_V2
from ..importar import sha256_archivo
from .comun import leer_jsonl
from .descarga import RAIZ_POR_DEFECTO

TAREAS = {
    "spaphish": {"jsonl": "spaphish/derivado/spaphish_v5.jsonl", "corpus": "B", "nombre": "binaria-phishing-es-spaphish-v5-ETIQUETAS-DE-LA-FUENTE",
                 "categorias": ["LEGITIMO_SEGUN_FUENTE", "PHISHING_SEGUN_FUENTE"]},
    # Diseno declarado el 2026-11-12 ANTES de correr: test FUERA DE DISTRIBUCION = trec7 completo (otro anio y otra coleccion);
    # train/val = trec5 + trec6 por grupos. Rejilla reducida por costo (100k correos); abstencion con riesgo_max 0,02 elegido en val.
    "meajor": {"jsonl": "meajor/derivado/meajor_v2.jsonl", "corpus": "C", "nombre": "binaria-no-deseado-en-meajor-v2-trec-ETIQUETAS-DE-LA-FUENTE",
               "categorias": ["DESEADO_SEGUN_FUENTE", "NO_DESEADO_SEGUN_FUENTE"], "test_subfuente": "trec7", "val_fraccion": 0.15,
               "rejilla": {"C": [0.1, 1.0], "ngram_range": [[1, 1], [1, 2]], "min_df": [2], "class_weight": ["balanced"]},
               "semillas": [42], "cv_pliegues": 3, "criterio_abstencion": {"riesgo_max": 0.02}, "excluir_conflictos": True},
}


def excluir_conflictos(filas) -> list[str]:
    """Ids de TODOS los miembros de pares duplicados/casi duplicados con etiquetas originales distintas (se repite hasta no quedar
    conflictos: quitar un par puede exponer otro). No se decide cual etiqueta es la correcta."""
    from ..esquema import etiqueta_combinada
    from ..limpieza import deduplicar
    fuera: set[str] = set()
    for _ in range(5):
        _, inf = deduplicar([f for f in filas if f["id_ejemplo"] not in fuera], etiqueta=etiqueta_combinada)
        nuevos = {i for par in inf["conflictos_etiqueta"] for i in par}
        if not nuevos:
            return sorted(fuera)
        fuera |= nuevos
    raise ValueError("los conflictos de etiqueta no convergen en 5 pasadas")


def particion_por_subfuente(filas: list, subfuente: dict, test_subfuente: str, val_fraccion: float, semilla: int = 42) -> dict:
    """Particion fija sin fuga: todo grupo (casi duplicados o similares, mismas funciones que experimento.py) que toque la subfuente de
    test va entero a test; el resto se reparte en train/val por grupos, en orden determinista (sha256 del grupo con semilla)."""
    import hashlib
    from ..esquema import etiqueta_combinada
    from ..limpieza import agrupar_relacionados, deduplicar
    unicas, _ = deduplicar(filas, etiqueta=etiqueta_combinada)
    grupos = agrupar_relacionados(unicas)
    miembros: dict[str, list[str]] = {}
    for i, g in grupos.items():
        miembros.setdefault(g, []).append(i)
    ids = {"train": [], "val": [], "test": []}
    resto = []
    for g, ms in miembros.items():
        (ids["test"].extend(ms) if any(subfuente[i] == test_subfuente for i in ms) else resto.append((g, ms)))
    resto.sort(key=lambda x: hashlib.sha256(f"{semilla}:{x[0]}".encode()).hexdigest())
    meta = val_fraccion * sum(len(ms) for _, ms in resto)
    for g, ms in resto:
        (ids["val"] if len(ids["val"]) < meta else ids["train"]).extend(ms)
    quitados = [f["id_ejemplo"] for f in filas if f["id_ejemplo"] not in grupos]
    ids["train"].extend(quitados)  # duplicados ya descartados por experimento.py: se listan para que la particion sea completa
    no_test = sum(1 for i in ids["test"] if subfuente[i] != test_subfuente)
    return {"ids": ids, "semilla": semilla, "test_subfuente": test_subfuente, "test_de_otras_subfuentes_por_similitud": no_test,
            "tamanos": {p: len(v) for p, v in ids.items()}, "grupos": len(miembros)}


def exportar(tarea: str, raiz=RAIZ_POR_DEFECTO) -> dict:
    t = TAREAS[tarea]
    raiz = Path(raiz)
    d = raiz / "experimentos" / tarea
    d.mkdir(parents=True, exist_ok=True)
    ruta = d / "dataset_tarea.csv"
    subfuente, filas = {}, []
    for r in leer_jsonl(raiz / t["jsonl"]):
        if r["etiqueta_original"] not in t["categorias"]:
            raise ValueError("etiqueta original fuera de la tarea declarada")
        filas.append({"id_ejemplo": r["id_ejemplo"], "texto": r["texto"], "etiqueta": r["etiqueta_original"], "fuente": r["fuente"],
                      "tipo_ejemplo": r["tipo_ejemplo"], "procedencia": r["procedencia"], "grupo_escenario": r["grupo_escenario"],
                      "estado": "CATEGORIA_CONOCIDA", "corpus": t["corpus"]})
        subfuente[r["id_ejemplo"]] = (r.get("metadatos") or {}).get("subfuente_original", "")
    conflictos = excluir_conflictos(filas) if t.get("excluir_conflictos") else []
    if conflictos:
        fuera = set(conflictos)
        filas = [f for f in filas if f["id_ejemplo"] not in fuera]
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(COLUMNAS_V2), lineterminator="\n")
        w.writeheader()
        w.writerows(filas)
    n = len(filas)
    cfg = {"nombre": t["nombre"], "tarea": t["nombre"], "categorias": t["categorias"], "dataset": ruta.name, "sha256_dataset": sha256_archivo(ruta),
           "semillas": t.get("semillas", [42, 7, 1234]), "cv_pliegues": t.get("cv_pliegues", 5), "criterio_abstencion": t.get("criterio_abstencion", {}),
           "bootstrap": 1000, "version_modelo": f"{tarea}-exploratorio-0",
           "aviso": "Experimento EXPLORATORIO independiente con etiquetas de la fuente; no valida el clasificador multiclase de IncideSec. "
                    + ("Criterio de abstencion declarado antes de correr: " + json.dumps(t["criterio_abstencion"]) if t.get("criterio_abstencion")
                       else "Criterio de abstencion: ninguno (sin abstencion), declarado antes de correr; la curva cobertura/riesgo se informa igual.")}
    if t.get("rejilla"):
        cfg["rejilla"] = t["rejilla"]
    if conflictos:
        cfg["excluidos_conflicto_etiqueta"] = sorted(conflictos)
        cfg["aviso"] += (f" Ruido de etiqueta de la fuente: {len(conflictos)} correos excluidos (ambos miembros de cada par duplicado o casi duplicado"
                         " con etiquetas originales distintas; no se eligio etiqueta).")
    if t.get("test_subfuente"):
        from ..importar import leer_filas
        part = particion_por_subfuente(leer_filas(ruta), subfuente, t["test_subfuente"], t["val_fraccion"])
        (d / "particiones.json").write_text(json.dumps(part, ensure_ascii=False), encoding="utf-8")
        (d / "subfuentes.json").write_text(json.dumps(subfuente), encoding="utf-8")
        cfg["particiones"] = "particiones.json"
        cfg["aviso"] += f" Test FUERA DE DISTRIBUCION: subfuente {t['test_subfuente']} completa (train/val de las demas)."
    (d / "config.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")
    return {"filas": n, "dataset": str(ruta), "config": str(d / "config.json"), "sha256": cfg["sha256_dataset"]}


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("tarea", choices=sorted(TAREAS))
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    a = p.parse_args(argv)
    print(json.dumps(exportar(a.tarea, a.raiz), ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
