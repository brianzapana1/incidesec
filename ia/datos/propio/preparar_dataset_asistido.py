"""Prepara un dataset EXPERIMENTAL de correo a partir de etiquetado ASISTIDO (propuesta de un asistente) con revision humana OPCIONAL, compatible con `incidesec_ia.experimento`.

NO sustituye a `hojas_revisores.py` + `unir_etiquetas_humanas.py` (procedimiento de dos revisores independientes, con kappa). Aqui NO hay dos revisores: no se simula acuerdo, no se
calcula kappa y ninguna etiqueta se declara aprobada por una persona si la persona no figura en el archivo de aprobaciones.

  python preparar_dataset_asistido.py --corpus corpus.csv --mapa mapa_origen.csv --propuesta propuesta.csv --salida <carpeta_fuera_del_repo>
        [--aprobaciones aprobaciones.csv] [--solo-revisados] [--spaphish spaphish_v5.jsonl] [--meajor meajor_v2.jsonl]

Entradas (UTF-8, fuera del repositorio):
  corpus.csv       id_ejemplo, texto, procedencia, tipo_ejemplo (REAL_AUTORIZADO|SINTETICO), idioma, grupo_escenario
  mapa_origen.csv  id_ejemplo, origen (SEMILLA_SINTETICA|SPAPHISH|MEAJOR), id_original, etiqueta_fuente   (PRIVADO; solo para procedencia y solapamiento)
  propuesta.csv    id_ejemplo, texto, idioma, etiqueta (LEGITIMO|SPAM|PHISHING|vacio), dudoso (SI|NO), notas
  aprobaciones.csv (opcional) id_ejemplo, etiqueta_final, revisor: lo que una PERSONA reviso y aprobo (o corrigio); es la unica via para incorporar dudosos o sin etiqueta.

Reglas: sin etiqueta y no aprobado -> excluido; dudoso y no aprobado -> excluido; `--solo-revisados` deja solo lo aprobado por una persona. Cada fila declara en `procedencia` su
estado: ETIQUETA_ASISTIDA_SIN_REVISION_HUMANA o ETIQUETA_ASISTIDA_REVISADA_POR_HUMANO(<revisor>[; corregida]). Solapamiento con los datos con que se entreno la cascada activa
(SpaPhish, MeAJOR): las filas de origen SPAPHISH/MEAJOR son esos mismos corpora (`solapa_cascada=SI`); las demas se comparan por texto normalizado y por contencion de n-gramas de
palabras (>= 0,5) frente a los jsonl si se indican (si no, `solapa_cascada=NO_VERIFICADO`). La salida (dataset con textos) debe quedar FUERA del repositorio y no se versiona.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

CLASES = ("LEGITIMO", "SPAM", "PHISHING")
COLS = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]
ORIGENES_ENTRENAMIENTO = {"SPAPHISH", "MEAJOR"}
N_GRAMA = 5
UMBRAL_CONTENCION = 0.5


class Abortado(SystemExit):
    pass


def _leer(ruta) -> list[dict]:
    csv.field_size_limit(10**9)
    with open(ruta, encoding="utf-8", newline="") as fh:
        return list(csv.DictReader(fh))


def _norm(t: str) -> str:
    return " ".join(re.findall(r"\w+", (t or "").lower()))


def _huellas(t: str) -> set[int]:
    p = _norm(t).split()
    if len(p) < N_GRAMA:
        return {hash(tuple(p))} if p else set()
    return {hash(tuple(p[i:i + N_GRAMA])) for i in range(len(p) - N_GRAMA + 1)}


def _dentro_de_repo(ruta: Path) -> bool:
    return any((p / ".git").exists() for p in [ruta.resolve(), *ruta.resolve().parents])


def verificar_integridad(corpus, propuesta, mapa) -> dict:
    """Aborta ante cualquier incoherencia entre corpus y propuesta; devuelve contadores. No corrige nada en silencio."""
    errores = []
    ids_c = [f["id_ejemplo"] for f in corpus]
    for nombre, filas in (("corpus", corpus), ("propuesta", propuesta), ("mapa_origen", mapa)):
        ids = [f["id_ejemplo"] for f in filas]
        if len(set(ids)) != len(ids):
            errores.append(f"{nombre}: id_ejemplo repetido")
    if set(ids_c) != {f["id_ejemplo"] for f in propuesta} or set(ids_c) != {f["id_ejemplo"] for f in mapa}:
        errores.append("los ids de corpus, propuesta y mapa_origen no coinciden")
    por_c = {f["id_ejemplo"]: f for f in corpus}
    for f in propuesta:
        c = por_c.get(f["id_ejemplo"])
        if c is None:
            continue
        if f["texto"] != c["texto"]:
            errores.append(f"{f['id_ejemplo']}: el texto de la propuesta difiere del corpus")
        if (f.get("idioma") or "") != (c.get("idioma") or ""):
            errores.append(f"{f['id_ejemplo']}: el idioma difiere del corpus")
        if (f.get("etiqueta") or "").strip().upper() not in CLASES + ("",):
            errores.append(f"{f['id_ejemplo']}: etiqueta no permitida '{f.get('etiqueta')}'")
        if (f.get("dudoso") or "").strip().upper() not in ("SI", "NO"):
            errores.append(f"{f['id_ejemplo']}: dudoso debe ser SI o NO")
    for c in corpus:
        if c.get("tipo_ejemplo") not in ("REAL_AUTORIZADO", "SINTETICO"):
            errores.append(f"{c['id_ejemplo']}: tipo_ejemplo invalido")
        if not (c.get("texto") or "").strip():
            errores.append(f"{c['id_ejemplo']}: texto vacio")
        if not (c.get("procedencia") or "").strip() or not (c.get("grupo_escenario") or "").strip():
            errores.append(f"{c['id_ejemplo']}: falta procedencia o grupo_escenario")
    for m in mapa:
        if m.get("origen") not in ("SEMILLA_SINTETICA", "SPAPHISH", "MEAJOR"):
            errores.append(f"{m['id_ejemplo']}: origen desconocido")
    if errores:
        raise Abortado("integridad: " + "; ".join(errores[:15]) + (f" (+{len(errores) - 15} mas)" if len(errores) > 15 else ""))
    grupos = Counter(c["grupo_escenario"] for c in corpus)
    textos = Counter(_norm(c["texto"]) for c in corpus)
    return {"n": len(corpus), "grupos_con_mas_de_un_mensaje": sum(1 for v in grupos.values() if v > 1),
            "textos_duplicados_normalizados": sum(1 for v in textos.values() if v > 1)}


def solapamiento(corpus, mapa, spaphish=None, meajor=None) -> dict[str, dict]:
    """id -> {estado: SI|NO|NO_VERIFICADO, motivo, contencion}. Las filas de origen SpaPhish/MeAJOR son SI por construccion."""
    origen = {m["id_ejemplo"]: m["origen"] for m in mapa}
    res = {}
    pendientes = {}
    for c in corpus:
        i = c["id_ejemplo"]
        if origen[i] in ORIGENES_ENTRENAMIENTO:
            res[i] = {"estado": "SI", "motivo": f"ORIGEN_{origen[i]}", "contencion": 1.0}
        else:
            pendientes[i] = c["texto"]
    if not (spaphish or meajor):
        for i in pendientes:
            res[i] = {"estado": "NO_VERIFICADO", "motivo": "SIN_CORPUS_DE_ENTRENAMIENTO", "contencion": None}
        return res
    norm_q = {i: _norm(t) for i, t in pendientes.items()}
    indice = defaultdict(set)  # huella -> ids
    huellas_q = {}
    for i, t in pendientes.items():
        h = _huellas(t)
        huellas_q[i] = h
        for x in h:
            indice[x].add(i)
    exacto = {n: i for i, n in norm_q.items() if n}
    mejor = {i: 0.0 for i in pendientes}
    motivo = {i: "SIN_COINCIDENCIA" for i in pendientes}
    for ruta in (spaphish, meajor):
        if not ruta:
            continue
        with open(ruta, encoding="utf-8") as fh:
            for linea in fh:
                t = json.loads(linea).get("texto", "")
                n = _norm(t)
                if n in exacto:
                    i = exacto[n]
                    mejor[i], motivo[i] = 1.0, "TEXTO_EXACTO_NORMALIZADO"
                comunes = Counter()
                for x in _huellas(t):
                    for i in indice.get(x, ()):
                        comunes[i] += 1
                for i, k in comunes.items():
                    cont = k / max(1, len(huellas_q[i]))
                    if cont > mejor[i]:
                        mejor[i], motivo[i] = cont, "CONTENCION_NGRAMAS"
    for i in pendientes:
        res[i] = {"estado": "SI" if mejor[i] >= UMBRAL_CONTENCION else "NO", "motivo": motivo[i] if mejor[i] >= UMBRAL_CONTENCION else "SIN_COINCIDENCIA", "contencion": round(mejor[i], 3)}
    return res


def construir(corpus, mapa, propuesta, aprobaciones, solo_revisados, solapa):
    """Devuelve (filas del dataset, excluidos[(id, motivo)], conteo de aprobaciones usadas)."""
    por_c = {f["id_ejemplo"]: f for f in corpus}
    origen = {m["id_ejemplo"]: m for m in mapa}
    prop = {f["id_ejemplo"]: f for f in propuesta}
    aprob = {}
    for a in aprobaciones:
        i, e, r = a["id_ejemplo"], (a.get("etiqueta_final") or "").strip().upper(), (a.get("revisor") or "").strip()
        if i not in por_c:
            raise Abortado(f"aprobaciones: id desconocido {i}")
        if e not in CLASES or not r:
            raise Abortado(f"aprobaciones: {i} necesita etiqueta_final valida y revisor (no se aprueba a nombre de nadie)")
        if i in aprob:
            raise Abortado(f"aprobaciones: id repetido {i}")
        aprob[i] = (e, r)
    filas, excluidos = [], []
    for i, c in por_c.items():
        p = prop[i]
        etiqueta = (p.get("etiqueta") or "").strip().upper()
        dudoso = (p.get("dudoso") or "").strip().upper() == "SI"
        if i in aprob:
            final, revisor = aprob[i]
            estado = f"ETIQUETA_ASISTIDA_REVISADA_POR_HUMANO({revisor}{'; corregida' if final != etiqueta else ''})"
        else:
            if not etiqueta:
                excluidos.append((i, "SIN_ETIQUETA_NO_APROBADA"))
                continue
            if dudoso:
                excluidos.append((i, "DUDOSO_NO_APROBADO"))
                continue
            if solo_revisados:
                excluidos.append((i, "NO_REVISADO_POR_HUMANO(solo-revisados)"))
                continue
            final, estado = etiqueta, "ETIQUETA_ASISTIDA_SIN_REVISION_HUMANA"
        s = solapa[i]
        proc = (f"{estado}; origen={origen[i]['origen']}; solapa_cascada={s['estado']}({s['motivo']}); tipo={c['tipo_ejemplo']}; idioma={c.get('idioma', '')}; "
                f"{c['procedencia']}")
        filas.append({"id_ejemplo": i, "texto": c["texto"], "etiqueta": final, "fuente": "CORREO", "tipo_ejemplo": c["tipo_ejemplo"], "procedencia": proc,
                      "grupo_escenario": c["grupo_escenario"], "estado": "CATEGORIA_CONOCIDA", "corpus": "E"})
    return filas, excluidos, len(aprob)


def escribir(salida: Path, filas, excluidos, solapa, corpus, mapa, entradas, n_aprob, solo_revisados, integridad):
    salida.mkdir(parents=True, exist_ok=True)
    ruta = salida / "dataset_propio_asistido.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=COLS)
        w.writeheader()
        w.writerows(filas)
    sha = hashlib.sha256(ruta.read_bytes()).hexdigest()
    idioma = {c["id_ejemplo"]: c.get("idioma", "") for c in corpus}
    origen = {m["id_ejemplo"]: m["origen"] for m in mapa}
    revisadas = sum(1 for f in filas if "REVISADA_POR_HUMANO" in f["procedencia"])
    por_clase_idioma = Counter(f"{f['etiqueta']}|{idioma[f['id_ejemplo']]}" for f in filas)
    manifiesto = {
        "version": "dataset-propio-asistido-v1", "archivo": ruta.name, "sha256": sha, "mensajes": len(filas),
        "estado_etiquetas": ("EXPERIMENTAL_ASISTIDO_SIN_REVISION_HUMANA" if revisadas == 0 else "EXPERIMENTAL_ASISTIDO_SOLO_REVISADOS" if solo_revisados else "EXPERIMENTAL_ASISTIDO_PARCIALMENTE_REVISADO"),
        "revisadas_por_humano": revisadas, "sin_revision_humana": len(filas) - revisadas, "aprobaciones_usadas": n_aprob,
        "kappa": None, "dos_revisores_independientes": False,
        "apto_para_validar_un_modelo": False,
        "aviso": "Etiquetas propuestas por un asistente: NO equivalen a etiquetado humano independiente. Sirve para ensayar el pipeline y comparar disenos; un modelo entrenado aqui no puede pasar a VALIDADO por este dataset.",
        "por_clase": dict(Counter(f["etiqueta"] for f in filas)), "por_idioma": dict(Counter(idioma[f["id_ejemplo"]] for f in filas)),
        "por_clase_e_idioma": dict(por_clase_idioma), "por_origen": dict(Counter(origen[f["id_ejemplo"]] for f in filas)),
        "solapamiento_cascada": dict(Counter(solapa[f["id_ejemplo"]]["estado"] for f in filas)),
        "excluidos": dict(Counter(m for _, m in excluidos)), "integridad": integridad, "entradas_sha256": entradas,
    }
    cfg = json.loads((Path(__file__).with_name("config_ejemplo.json")).read_text(encoding="utf-8"))  # sin BOM (el experimento lee UTF-8 estricto)
    cfg.update({"dataset": str(ruta.resolve()), "sha256_dataset": sha, "version_modelo": "propio-asistido-multiclase-1"})
    (salida / "config.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")
    (salida / "manifiesto_dataset.json").write_text(json.dumps(manifiesto, indent=2, ensure_ascii=False, sort_keys=True), encoding="utf-8")
    with open(salida / "excluidos.csv", "w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["id_ejemplo", "motivo"])
        w.writerows(excluidos)
    with open(salida / "solapamientos.csv", "w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["id_ejemplo", "solapa_cascada", "motivo", "contencion"])
        for i, s in sorted(solapa.items()):
            w.writerow([i, s["estado"], s["motivo"], s["contencion"]])
    md = [f"# Informe de procedencia del dataset propio asistido ({manifiesto['version']})", "",
          f"- Archivo `{ruta.name}` · SHA-256 `{sha}` · {len(filas)} mensajes (sin textos en este informe).",
          f"- Etiquetas: **{manifiesto['estado_etiquetas']}**. Revisadas por una persona: {revisadas}; sin revision humana: {len(filas) - revisadas}. Kappa: no aplica (no hay dos revisores).",
          f"- Por clase: {manifiesto['por_clase']} · por idioma: {manifiesto['por_idioma']} · por origen: {manifiesto['por_origen']}.",
          f"- Solapamiento con los corpora de entrenamiento de la cascada: {manifiesto['solapamiento_cascada']}. Las filas `SI` NO sirven para evaluar la cascada historica.",
          f"- Excluidos: {manifiesto['excluidos']}.", "", "**Limitaciones:** " + manifiesto["aviso"], ""]
    (salida / "informe_procedencia.md").write_text("\n".join(md), encoding="utf-8")
    return manifiesto


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for k in ("corpus", "mapa", "propuesta", "salida"):
        p.add_argument("--" + k, required=True)
    p.add_argument("--aprobaciones")
    p.add_argument("--solo-revisados", action="store_true")
    p.add_argument("--spaphish")
    p.add_argument("--meajor")
    a = p.parse_args(argv)
    salida = Path(a.salida)
    if _dentro_de_repo(salida):
        raise Abortado("la salida contiene textos de correo: debe quedar FUERA del repositorio")
    corpus, mapa, propuesta = _leer(a.corpus), _leer(a.mapa), _leer(a.propuesta)
    aprobaciones = _leer(a.aprobaciones) if a.aprobaciones else []
    integridad = verificar_integridad(corpus, propuesta, mapa)
    solapa = solapamiento(corpus, mapa, a.spaphish, a.meajor)
    filas, excluidos, n_aprob = construir(corpus, mapa, propuesta, aprobaciones, a.solo_revisados, solapa)
    if not filas:
        raise Abortado("no queda ningun mensaje incluido")
    entradas = {k: hashlib.sha256(Path(getattr(a, k)).read_bytes()).hexdigest() for k in ("corpus", "mapa", "propuesta") if getattr(a, k)}
    if a.aprobaciones:
        entradas["aprobaciones"] = hashlib.sha256(Path(a.aprobaciones).read_bytes()).hexdigest()
    m = escribir(salida, filas, excluidos, solapa, corpus, mapa, entradas, n_aprob, a.solo_revisados, integridad)
    print(f"OK {m['mensajes']} mensajes incluidos, {len(excluidos)} excluidos; sha256={m['sha256']}; estado_etiquetas={m['estado_etiquetas']}")
    print(f"por clase: {m['por_clase']}; solapamiento con la cascada: {m['solapamiento_cascada']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
