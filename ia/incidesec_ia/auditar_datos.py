"""Auditoria de solo lectura de un corpus de correo (matriz fuente x clase x idioma x particion, duplicados, casi duplicados, plantillas, longitudes).

No reentrena, no modifica el CSV ni las particiones y no abre el test para elegir nada: la particion `test` solo se CUENTA (tamano), nunca se evalua.
Uso:  python -m incidesec_ia.auditar_datos <dataset.csv> <particiones.json> <salida.json>
"""
from __future__ import annotations

import csv
import hashlib
import json
import re
import statistics
import sys
from collections import Counter, defaultdict
from pathlib import Path

from .correo import detectar_idioma

csv.field_size_limit(10_000_000)
RE_ORIGEN = re.compile(r"origen=([A-Z_]+)")
RE_NO_ALNUM =re.compile(r"[^a-z0-9áéíóúñü]+")


def normalizar(t: str) -> str:
    """Minusculas y solo alfanumericos: dos mensajes que solo difieren en espacios, signos o mayusculas dan la misma clave."""
    return RE_NO_ALNUM.sub(" ", (t or "").lower()).strip()


def _huella(t: str) -> str:
    return hashlib.sha1(t.encode("utf-8")).hexdigest()[:16]


def auditar(filas: list[dict], particiones: dict[str, list[str]]) -> dict:
    parte = {i: p for p, ids in particiones.items() for i in ids}
    n = Counter()
    por_celda = Counter()
    largos = defaultdict(list)
    claves = defaultdict(list)       # clave normalizada completa -> [(id, particion, clase, fuente)]
    prefijos = defaultdict(list)     # primeros 200 caracteres normalizados -> idem
    plantillas = defaultdict(Counter)  # (fuente, clase) -> primeras 6 palabras -> n
    sin_particion = 0
    for f in filas:
        i, clase = f["id_ejemplo"], f["etiqueta"]
        fuente = (RE_ORIGEN.search(f.get("procedencia", "")) or [None, f.get("fuente", "?")])[1]  # la columna `fuente` solo dice CORREO
        p = parte.get(i)
        if p is None:
            sin_particion += 1
            p = "SIN_PARTICION"
        idioma = detectar_idioma(f["texto"])
        por_celda[(fuente, clase, idioma, p)] += 1
        n[p] += 1
        largos[(fuente, clase)].append(len(f["texto"]))
        k = normalizar(f["texto"])
        meta = (i, p, clase, fuente)
        claves[_huella(k)].append(meta)
        prefijos[_huella(k[:200])].append(meta)
        plantillas[(fuente, clase)][" ".join(k.split()[:6])] += 1

    def grupos(d, minimo=2):
        return [v for v in d.values() if len(v) >= minimo]

    exactos = grupos(claves)
    cercanos = grupos(prefijos)
    def resumen_dup(gs):
        cruzan = [g for g in gs if len({m[1] for m in g}) > 1]
        conflicto = [g for g in gs if len({m[2] for m in g}) > 1]
        return {"grupos": len(gs), "mensajes_en_grupos": sum(len(g) for g in gs), "grupos_que_cruzan_particiones": len(cruzan),
                "mensajes_val_o_test_con_gemelo_en_train": sum(1 for g in cruzan for m in g if m[1] != "train" and any(x[1] == "train" for x in g)),
                "grupos_con_etiquetas_distintas": len(conflicto)}
    return {
        "mensajes": len(filas), "sin_particion": sin_particion, "por_particion": dict(n),
        "matriz": [{"fuente": a, "clase": b, "idioma": c, "particion": d, "n": v} for (a, b, c, d), v in sorted(por_celda.items())],
        "longitud_caracteres": {f"{a}|{b}": {"n": len(v), "mediana": int(statistics.median(v)), "p10": int(sorted(v)[len(v) // 10]), "p90": int(sorted(v)[(len(v) * 9) // 10])} for (a, b), v in sorted(largos.items())},
        "duplicados_exactos_normalizados": resumen_dup(exactos),
        "casi_duplicados_prefijo_200": resumen_dup(cercanos),
        "plantillas_mas_repetidas": {f"{a}|{b}": c.most_common(3) for (a, b), c in sorted(plantillas.items())},
    }


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(__doc__)
        return 2
    with open(argv[0], encoding="utf-8", newline="") as fh:
        filas = list(csv.DictReader(fh))
    particiones = json.loads(Path(argv[1]).read_text(encoding="utf-8"))
    Path(argv[2]).write_text(json.dumps(auditar(filas, particiones), ensure_ascii=False, indent=1), encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
