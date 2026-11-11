"""Cruces entre corpus para detectar posibles duplicados (no se fusiona ni se borra nada: se informa para decision humana).

- VCDB ampliado <-> EuRepoC: coincidencias exactas de texto normalizado y pares con coseno TF-IDF >= umbral (POSIBLES; revisar a mano).
- SpaPhish <-> MeAJOR: coincidencias exactas de texto normalizado y de los primeros 300 caracteres normalizados.
Solo se escriben ids y similitudes, nunca textos.

  python -m incidesec_ia.corpus.cruce [--raiz ...] [--umbral 0.6]"""
from __future__ import annotations

import argparse
import json
from datetime import datetime, timezone
from pathlib import Path

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import linear_kernel

from ..importar import leer_filas
from . import comun
from .comun import huella, leer_jsonl, normalizar, ruta_publica
from .descarga import RAIZ_POR_DEFECTO


def similares_entre(a: dict[str, str], b: dict[str, str], umbral: float, bloque: int = 500) -> list[tuple[str, str, float]]:
    """Pares (id_a, id_b, coseno) con coseno >= umbral; vocabulario comun ajustado con ambos corpus. Por bloques (memoria acotada)."""
    ia, ib = sorted(a), sorted(b)
    vec = TfidfVectorizer(strip_accents="unicode", sublinear_tf=True, min_df=1, stop_words="english").fit([a[i] for i in ia] + [b[i] for i in ib])
    mb = vec.transform([b[i] for i in ib])
    pares = []
    for s in range(0, len(ia), bloque):
        ids = ia[s:s + bloque]
        sims = linear_kernel(vec.transform([a[i] for i in ids]), mb)
        for fila, x in enumerate(ids):
            for j in (sims[fila] >= umbral).nonzero()[0]:
                pares.append((x, ib[j], round(float(sims[fila, j]), 4)))
    return sorted(pares, key=lambda p: (-p[2], p[0], p[1]))


def exactos(a: dict[str, str], b: dict[str, str], prefijo: int | None = None) -> list[tuple[str, str]]:
    clave = (lambda t: huella(normalizar(t)[:prefijo])) if prefijo else huella
    hb = {}
    for i, t in b.items():
        hb.setdefault(clave(t), []).append(i)
    return sorted((i, j) for i, t in a.items() for j in hb.get(clave(t), []))


def ejecutar(raiz=RAIZ_POR_DEFECTO, umbral=0.6) -> dict:
    raiz = Path(raiz)
    vcdb = {f["id_ejemplo"]: f["texto"] for f in leer_filas(raiz / "vcdb" / "ampliado" / "vcdb_piloto.jsonl")}
    eur = {r["id_ejemplo"]: r["texto"] for r in leer_jsonl(raiz / "eurepoc" / "derivado" / "eurepoc_1_3_2.jsonl")}
    spa = {r["id_ejemplo"]: r["texto"] for r in leer_jsonl(raiz / "spaphish" / "derivado" / "spaphish_v5.jsonl")}
    mea = {r["id_ejemplo"]: r["texto"] for r in leer_jsonl(raiz / "meajor" / "derivado" / "meajor_v2.jsonl")}
    pares_ve = similares_entre(vcdb, eur, umbral)
    det = {"vcdb_eurepoc_exactos": exactos(vcdb, eur), "vcdb_eurepoc_coseno": pares_ve,
           "spaphish_meajor_exactos": exactos(spa, mea), "spaphish_meajor_prefijo300": exactos(spa, mea, 300)}
    d = raiz / "cruces"
    d.mkdir(parents=True, exist_ok=True)
    (d / "cruces_detalle.json").write_text(json.dumps(det, indent=1), encoding="utf-8")
    res = {"generado_utc": datetime.now(timezone.utc).replace(microsecond=0).isoformat(), "umbral_coseno": umbral,
           "vcdb_eurepoc": {"vcdb": len(vcdb), "eurepoc": len(eur), "exactos": len(det["vcdb_eurepoc_exactos"]), "pares_coseno_ge_umbral": len(pares_ve),
                            "vcdb_con_algun_par": len({p[0] for p in pares_ve}), "eurepoc_con_algun_par": len({p[1] for p in pares_ve}),
                            "nota": "POSIBLES coincidencias del mismo hecho publico (idioma ingles ambos); confirmar a mano antes de excluir"},
           "spaphish_meajor": {"spaphish": len(spa), "meajor": len(mea), "exactos": len(det["spaphish_meajor_exactos"]),
                               "prefijo300": len(det["spaphish_meajor_prefijo300"])},
           "detalle_privado": ruta_publica(d / "cruces_detalle.json"), "fuente": "cruces"}
    comun.guardar_manifiesto(res, None)
    return res


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    p.add_argument("--umbral", type=float, default=0.6)
    a = p.parse_args(argv)
    r = ejecutar(a.raiz, a.umbral)
    print(json.dumps({k: v for k, v in r.items() if k != "detalle_privado"}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
