"""Tareas EXPLORATORIAS del clasificador de incidentes/senales con etiquetas ORIGINALES de cada fuente (no son la taxonomia v2 de IncideSec, que no esta aprobada).

  python preparar_tareas_incidentes.py <datos-ia> [--azar 42] [--tope-ait 12000]

Genera, en <datos-ia>/experimentos/<tarea>/, `dataset_tarea.csv` + `config.json` (+ `particiones.json` cuando la particion es fija) compatibles con
`python -m incidesec_ia.experimento ejecutar`. Tres dominios que NO se mezclan (el vocabulario, la unidad y la etiqueta cambian):
  vcdb-accion-veris   RELATOS historicos de incidentes publicos (VCDB, ingles). Etiqueta = accion VERIS unica del caso (Error, Hacking, Misuse, Malware, Social,
                      Physical). Se excluyen casos con varias acciones o Unknown/Environmental (sin etiqueta unica). Particion fija heredada de `particiones_ampliado.json`:
                      el test sellado del piloto (28) NO se usa; `test_nuevo` (grupos nuevos) es el test.
  eurepoc-tipo        RELATOS de incidentes ciberneticos publicos (EuRepoC, CC BY-NC: uso no comercial). Etiqueta = `incident_type` cuando es un unico tipo.
  otrf-tactica        EVENTOS Windows (Sysmon EventID 1, creacion de proceso) de OTRF Security-Datasets atomic/windows/host (MIT, commit fijado). Etiqueta = tactica MITRE de la
                      carpeta del dataset. Cada dataset es UN ataque de laboratorio con ruido de fondo: la etiqueta es del dataset, no del evento (ruido de etiqueta
                      esperado); NO hay evento benigno etiquetado. Solo tacticas con >= 7 datasets; particion por dataset completo (anti-fuga).
  ait-ventana         ALERTAS Wazuh de testbeds simulados (AIT-ADS). Etiqueta binaria: EN_VENTANA_DE_ATAQUE / SIN_VENTANA_DE_ATAQUE segun las ventanas publicadas por los
                      autores. Una alerta fuera de toda ventana NO esta verificada como benigna ni una dentro como maliciosa: es la verdad de terreno a nivel de ventana.
                      Particion por ESCENARIO completo (anti-fuga): los escenarios de test y validacion no aparecen en train.
Todo FUERA del repositorio. Los criterios de abstencion se escriben ANTES de entrenar.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.corpus.tarea import excluir_conflictos  # noqa: E402
from incidesec_ia.esquema import COLUMNAS_V2  # noqa: E402
from incidesec_ia.limpieza import agrupar_relacionados  # noqa: E402

csv.field_size_limit(10**9)
MAX_CHARS = 3000


def jsonl(ruta):
    with open(ruta, encoding="utf-8") as fh:
        for linea in fh:
            yield json.loads(linea)


def escribir(d: Path, nombre: str, filas: list, categorias: list, extra: dict, particiones=None, criterio=None, umbral_grupo=0.6):
    d.mkdir(parents=True, exist_ok=True)
    # Textos casi identicos con etiquetas distintas (la fuente no distingue): se excluyen ambos miembros; no se elige etiqueta.
    fuera = set(excluir_conflictos(filas))
    extra = {**extra, "excluidos_por_conflicto_de_etiqueta": len(fuera)}
    filas = [f for f in filas if f["id_ejemplo"] not in fuera]
    if particiones:
        particiones = {k: [i for i in v if i not in fuera] for k, v in particiones.items()}
    if particiones:
        # Anti-fuga: todo grupo de textos relacionados (misma funcion que usa el experimento) va ENTERO a la particion mas reservada que toque:
        # test > val > train. Los movimientos se informan; asi ningun grupo queda repartido entre particiones.
        grupos = agrupar_relacionados(filas, umbral=umbral_grupo)
        donde = {i: k for k, v in particiones.items() for i in v}
        miembros = defaultdict(list)
        for i, g in grupos.items():
            miembros[g].append(i)
        nuevas = {k: [] for k in particiones}
        movidos = 0
        for g, ms in miembros.items():
            destino = "test" if any(donde.get(i) == "test" for i in ms) else "val" if any(donde.get(i) == "val" for i in ms) else "train"
            movidos += sum(1 for i in ms if donde.get(i) != destino)
            for i in ms:
                nuevas[destino].append(i)
        particiones = nuevas
        extra = {**extra, "movidos_por_grupo_relacionado": movidos, "grupos_relacionados": len(miembros)}
    ruta = d / "dataset_tarea.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=list(COLUMNAS_V2), lineterminator="\n")
        w.writeheader()
        w.writerows(filas)
    sha = hashlib.sha256(ruta.read_bytes()).hexdigest()
    cfg = {"nombre": nombre, "tarea": nombre, "categorias": categorias, "dataset": ruta.name, "sha256_dataset": sha, "semillas": [42, 7, 1234], "cv_pliegues": 5,
           "criterio_abstencion": criterio or {"riesgo_max": 0.05}, "bootstrap": 1000, "version_modelo": f"{nombre}-1",
           "aviso": "Experimento EXPLORATORIO con etiquetas de la fuente; BORRADOR; no valida la taxonomia v2 de IncideSec. " + extra.get("aviso", "")}
    if umbral_grupo != 0.6:
        cfg["umbral_grupo"] = umbral_grupo
        cfg["aviso"] += (f" Agrupamiento anti-fuga con Jaccard >= {umbral_grupo} (no 0,6): el texto de maquina es plantillado y con 0,6 todo el corpus forma un solo grupo; "
                         "las plantillas compartidas entre escenarios NO se consideran fuga, pero limitan lo que mide el test (reconocer plantillas conocidas).")
    if particiones:
        (d / "particiones.json").write_text(json.dumps({"ids": particiones}), encoding="utf-8")
        cfg["particiones"] = "particiones.json"
    (d / "config.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")
    man = {"tarea": nombre, "mensajes": len(filas), "sha256_dataset": sha, "por_etiqueta": dict(Counter(f["etiqueta"] for f in filas)),
           **{k: v for k, v in extra.items() if k != "aviso"}}
    if particiones:
        man["tamanos_particion"] = {k: len(v) for k, v in particiones.items()}
        man["etiquetas_por_particion"] = {k: dict(Counter(f["etiqueta"] for f in filas if f["id_ejemplo"] in set(v))) for k, v in particiones.items()}
    (d / "manifiesto_tarea.json").write_text(json.dumps(man, indent=2, ensure_ascii=False), encoding="utf-8")
    return man


def fila(r, etiqueta, corpus, fuente=None):
    return {"id_ejemplo": r["id_ejemplo"], "texto": r["texto"][:MAX_CHARS], "etiqueta": etiqueta, "fuente": fuente or r["fuente"], "tipo_ejemplo": r["tipo_ejemplo"],
            "procedencia": r["procedencia"], "grupo_escenario": r["grupo_escenario"], "estado": "CATEGORIA_CONOCIDA", "corpus": corpus}


def vcdb(raiz: Path):
    b = raiz / "vcdb/ampliado"
    ref = {r["id_ejemplo"]: r["acciones_veris"] for r in csv.DictReader(open(b / "veris_referencia.csv", encoding="utf-8", newline=""))}
    part = json.loads((b / "particiones_ampliado.json").read_text(encoding="utf-8"))["ids"]
    validas = ["Error", "Hacking", "Misuse", "Malware", "Social", "Physical"]
    filas, descartes = [], Counter()
    for r in jsonl(b / "vcdb_piloto.jsonl"):
        a = ref.get(r["id_ejemplo"], "")
        if a not in validas:
            descartes["varias_acciones_o_unknown_o_environmental" if a else "sin_referencia_veris"] += 1
            continue
        filas.append(fila(r, a, "A"))
    usables = set(part["train"]) | set(part["val"]) | set(part["test_nuevo"])
    descartes["test_sellado_del_piloto_o_vinculado"] = sum(1 for f in filas if f["id_ejemplo"] not in usables)
    filas = [f for f in filas if f["id_ejemplo"] in usables]
    ids = {f["id_ejemplo"] for f in filas}
    partes = {"train": [i for i in part["train"] if i in ids], "val": [i for i in part["val"] if i in ids], "test": [i for i in part["test_nuevo"] if i in ids]}
    extra = {"descartes": dict(descartes), "excluido_test_sellado_del_piloto": len(part["test_piloto_sellado"]), "fuente": "VCDB f6f98c00 (CC BY-SA 4.0), texto en ingles",
             "aviso": "Relatos de incidentes ya analizados (no alertas). Etiqueta = accion VERIS unica. Test sellado del piloto (28) no usado."}
    return escribir(raiz / "experimentos/vcdb-accion-veris", "vcdb-accion-veris", filas, validas, extra, partes)


# Correspondencia CANDIDATA VERIS -> taxonomia v2 de IncideSec (docs/ia/COMPARACION_VERIS_INCIDESEC.md; NO aprobada). Error se excluye: mezcla errores de entrega
# (USO_INDEBIDO_DE_DATOS) con malas configuraciones (VULNERABILIDAD_CONFIGURACION) y `veris_referencia.csv` no trae la variedad para separarlos. Physical queda fuera de alcance.
VERIS_A_V2 = {"Social": "PHISHING", "Malware": "MALWARE", "Hacking": "ACCESO_NO_AUTORIZADO", "Misuse": "USO_INDEBIDO_DE_DATOS"}


def vcdb_v2(raiz: Path):
    """Mismos relatos y particiones que `vcdb-accion-veris`, con etiquetas de la taxonomia v2 segun VERIS_A_V2 (correspondencia candidata). Modelo BORRADOR en ingles."""
    b = raiz / "vcdb/ampliado"
    ref = {r["id_ejemplo"]: r["acciones_veris"] for r in csv.DictReader(open(b / "veris_referencia.csv", encoding="utf-8", newline=""))}
    part = json.loads((b / "particiones_ampliado.json").read_text(encoding="utf-8"))["ids"]
    usables = set(part["train"]) | set(part["val"]) | set(part["test_nuevo"])
    filas, descartes = [], Counter()
    for r in jsonl(b / "vcdb_piloto.jsonl"):
        a = ref.get(r["id_ejemplo"], "")
        if r["id_ejemplo"] not in usables:
            descartes["test_sellado_del_piloto_o_vinculado"] += 1
        elif a not in VERIS_A_V2:
            descartes["accion_sin_correspondencia_(" + ("varias_o_unknown" if "|" in a or a in ("Unknown", "Environmental", "") else a) + ")"] += 1
        else:
            filas.append(fila(r, VERIS_A_V2[a], "A"))
    ids = {f["id_ejemplo"] for f in filas}
    partes = {"train": [i for i in part["train"] if i in ids], "val": [i for i in part["val"] if i in ids], "test": [i for i in part["test_nuevo"] if i in ids]}
    cats = ["PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS"]
    extra = {"descartes": dict(descartes), "correspondencia_candidata": VERIS_A_V2, "fuente": "VCDB f6f98c00 (CC BY-SA 4.0), texto en ingles",
             "aviso": "Etiquetas v2 por correspondencia CANDIDATA con la accion VERIS (no aprobada, no revisada por personas). Sin VULNERABILIDAD_CONFIGURACION ni EVENTO_BENIGNO."}
    return escribir(raiz / "experimentos/vcdb-v2-candidato", "vcdb-v2-candidato", filas, cats, extra, partes)


def solo_misconfiguracion(j: dict) -> bool:
    """Registro VERIS cuya UNICA accion es Error y cuya UNICA variedad es Misconfiguration (criterio estricto de la correspondencia CANDIDATA Error.Misconfiguration ->
    VULNERABILIDAD_CONFIGURACION; no aprobada). Excluye Misdelivery, Loss, Publishing error, Disposal error y combinaciones, que no son configuracion."""
    acc = {k.lower(): v for k, v in (j.get("action") or {}).items() if k.lower() != "environmental"}
    return list(acc) == ["error"] and sorted(acc["error"].get("variety", [])) == ["Misconfiguration"]


def vcdb_v3(raiz: Path):
    """vcdb-v2-candidato + una quinta categoria VULNERABILIDAD_CONFIGURACION (Error con variedad unica Misconfiguration, leida del JSON original de VCDB). Mismos relatos y
    particiones que `vcdb-accion-veris`. Modelo BORRADOR en ingles; la correspondencia es CANDIDATA (decision 2 pendiente) y sin revision humana."""
    b = raiz / "vcdb/ampliado"
    ref = {r["id_ejemplo"]: r["acciones_veris"] for r in csv.DictReader(open(b / "veris_referencia.csv", encoding="utf-8", newline=""))}
    part = json.loads((b / "particiones_ampliado.json").read_text(encoding="utf-8"))["ids"]
    usables = set(part["train"]) | set(part["val"]) | set(part["test_nuevo"])
    carpeta = raiz / "vcdb/repo/data/json/validated"
    filas, descartes = [], Counter()
    for r in jsonl(b / "vcdb_piloto.jsonl"):
        a = ref.get(r["id_ejemplo"], "")
        if r["id_ejemplo"] not in usables:
            descartes["test_sellado_del_piloto_o_vinculado"] += 1
        elif a in VERIS_A_V2:
            filas.append(fila(r, VERIS_A_V2[a], "A"))
        elif a == "Error" and solo_misconfiguracion(json.loads((carpeta / r["archivo_json"]).read_text(encoding="utf-8"))):
            filas.append(fila(r, "VULNERABILIDAD_CONFIGURACION", "A"))
        else:
            descartes["accion_sin_correspondencia_(" + ("Error_no_misconfiguracion" if a == "Error" else "varias_o_unknown" if "|" in a or a in ("Unknown", "Environmental", "") else a) + ")"] += 1
    ids = {f["id_ejemplo"] for f in filas}
    partes = {"train": [i for i in part["train"] if i in ids], "val": [i for i in part["val"] if i in ids], "test": [i for i in part["test_nuevo"] if i in ids]}
    cats = ["PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS", "VULNERABILIDAD_CONFIGURACION"]
    extra = {"descartes": dict(descartes), "correspondencia_candidata": {**VERIS_A_V2, "Error(variedad unica Misconfiguration)": "VULNERABILIDAD_CONFIGURACION"},
             "fuente": "VCDB f6f98c00 (CC BY-SA 4.0), texto en ingles",
             "aviso": "Etiquetas v2 por correspondencia CANDIDATA con la accion VERIS (no aprobada, no revisada por personas); VULNERABILIDAD_CONFIGURACION solo por Error.Misconfiguration. Sin EVENTO_BENIGNO."}
    return escribir(raiz / "experimentos/vcdb-v3-candidato", "vcdb-v3-candidato", filas, cats, extra, partes)


def eurepoc(raiz: Path):
    filas, descartes = [], Counter()
    for r in jsonl(raiz / "eurepoc/derivado/eurepoc_1_3_2.jsonl"):
        t = (r["etiqueta_original"] or "").strip()
        if not t or ";" in t:
            descartes["varios_tipos_o_vacio"] += 1
            continue
        filas.append(fila(r, t, "A"))
    cats = sorted({f["etiqueta"] for f in filas})
    cont = Counter(f["etiqueta"] for f in filas)
    raros = {c for c, n in cont.items() if n < 30}
    filas = [f for f in filas if f["etiqueta"] not in raros]
    cats = [c for c in cats if c not in raros]
    extra = {"descartes": dict(descartes), "clases_con_menos_de_30_excluidas": sorted(raros), "fuente": "EuRepoC v1.3.2 (CC BY-NC 4.0, USO NO COMERCIAL)",
             "aviso": "Relatos de incidentes ciberneticos publicos con tipo codificado por EuRepoC; uso no comercial."}
    return escribir(raiz / "experimentos/eurepoc-tipo", "eurepoc-tipo", filas, cats, extra)


def ait(raiz: Path, tope: int, azar: int):
    por_esc = defaultdict(list)
    for r in jsonl(raiz / "ait_ads/derivado/ait_ads_muestra_50000_s42.jsonl"):
        e = "SIN_VENTANA_DE_ATAQUE" if r["etiqueta_original"] == "SIN_VENTANA_DE_ATAQUE" else "EN_VENTANA_DE_ATAQUE"
        por_esc[r["grupo_escenario"]].append(fila(r, e, "D"))
    rng = random.Random(azar)
    filas = []
    n_esc = len(por_esc)
    cuota = tope // max(1, n_esc)
    resumen = {}
    for esc, fs in sorted(por_esc.items()):
        resumen[esc] = dict(Counter(f["etiqueta"] for f in fs))
        # tope por escenario conservando ambas clases: mitad y mitad como maximo
        por_et = defaultdict(list)
        for f in fs:
            por_et[f["etiqueta"]].append(f)
        for et, xs in por_et.items():
            rng.shuffle(xs)
            filas += xs[: max(1, cuota // 2)]
    esc_orden = sorted(por_esc, key=lambda e: hashlib.sha256(f"{azar}:{e}".encode()).hexdigest())
    test_e, val_e = esc_orden[:2], esc_orden[2:3]
    pa = {"train": [], "val": [], "test": []}
    for f in filas:
        pa["test" if f["grupo_escenario"] in test_e else "val" if f["grupo_escenario"] in val_e else "train"].append(f["id_ejemplo"])
    for f in filas:  # idem OTRF: el escenario queda en `procedencia`; el grupo es la propia alerta
        f["procedencia"] += "; escenario=" + f["grupo_escenario"].split(":")[-1]
        f["grupo_escenario"] = f["id_ejemplo"]
    extra = {"escenarios_por_etiqueta_en_la_muestra": resumen, "escenarios_test": test_e, "escenarios_val": val_e, "tope_total": tope,
             "fuente": "AIT-ADS v1 doi:10.5281/zenodo.8263181 (CC BY 4.0), testbeds simulados",
             "aviso": "Alertas Wazuh/AMiner de laboratorio simulado: no son incidentes reales. Particion por escenario completo."}
    return escribir(raiz / "experimentos/ait-ventana", "ait-ventana", filas, ["EN_VENTANA_DE_ATAQUE", "SIN_VENTANA_DE_ATAQUE"], extra, pa, {"riesgo_max": 0.02}, umbral_grupo=0.9)


def otrf(raiz: Path, azar: int, tope_por_dataset: int = 40):
    import re
    import zipfile
    base = raiz / "otrf_security_datasets/crudo"
    meta = json.loads((raiz / "otrf_security_datasets/obtencion.json").read_text(encoding="utf-8"))
    por_dataset = {}
    for z in sorted(base.glob("*/*.zip")):
        tact = z.parent.name
        with zipfile.ZipFile(z) as zf:
            for info in zf.infolist():
                if info.file_size > 300 * 1024 * 1024 or not info.filename.endswith(".json") or "/" in info.filename.strip("/") and ".." in info.filename:
                    continue
                vistos, evs = set(), []
                for linea in zf.read(info).decode("utf-8", "replace").splitlines():
                    try:
                        e = json.loads(linea)
                    except ValueError:
                        continue
                    if str(e.get("EventID")) != "1" or "sysmon" not in str(e.get("Channel", "")).lower():
                        continue
                    txt = (f"proceso {e.get('Image', '')} original {e.get('OriginalFileName', '')} descripcion {e.get('Description', '')}\n"
                           f"linea {e.get('CommandLine', '')}\npadre {e.get('ParentImage', '')} linea_padre {e.get('ParentCommandLine', '')} integridad {e.get('IntegrityLevel', '')}")
                    txt = re.sub(r"(?i)c:[\\/]users[\\/][^\\/\s\"]+", "C:/Users/USUARIO", txt)
                    txt = re.sub(r"\{[0-9a-fA-F-]{36}\}|\b[0-9A-Fa-f]{32,64}\b", "ID", txt)
                    if txt in vistos:
                        continue
                    vistos.add(txt)
                    evs.append(txt)
                por_dataset[(tact, z.stem)] = evs
    rng = random.Random(azar)
    conteo = Counter(t for t, _ in por_dataset)
    validas = sorted(t for t, n in conteo.items() if n >= 7)
    filas, pa = [], {"train": [], "val": [], "test": []}
    excl = {t: n for t, n in conteo.items() if t not in validas}
    for tact in validas:
        ds = sorted((d for t, d in por_dataset if t == tact), key=lambda d: hashlib.sha256(f"{azar}:{d}".encode()).hexdigest())
        n = len(ds)
        n_test, n_val = max(1, round(n * 0.2)), max(1, round(n * 0.2))
        asign = {d: ("test" if i < n_test else "val" if i < n_test + n_val else "train") for i, d in enumerate(ds)}
        for d in ds:
            evs = por_dataset[(tact, d)]
            rng.shuffle(evs)
            for j, txt in enumerate(evs[:tope_por_dataset]):
                ide = f"OTRF-{tact}-{d}-{j}"
                filas.append({"id_ejemplo": ide, "texto": txt[:MAX_CHARS], "etiqueta": tact, "fuente": "WAZUH", "tipo_ejemplo": "SIMULADO_LABORATORIO",
                              "procedencia": f"OTRF Security-Datasets commit {meta['commit'][:12]} atomic/windows/{tact}/host/{d}.zip (MIT)", "grupo_escenario": ide,  # grupo propio: el escenario ya decide la particion y declararlo como grupo fusionaria todos los escenarios al primer par parecido
                              
                              "estado": "CATEGORIA_CONOCIDA", "corpus": "D"})
                pa[asign[d]].append(ide)
    extra = {"datasets_por_tactica": dict(conteo), "tacticas_excluidas_por_pocos_datasets": excl, "evento": "Sysmon EventID 1", "tope_por_dataset": tope_por_dataset,
             "commit_otrf": meta["commit"], "fuente": "OTRF Security-Datasets (MIT)",
             "aviso": "Eventos Windows de ataques simulados; etiqueta = tactica del dataset (ruido de etiqueta); sin eventos benignos etiquetados."}
    return escribir(raiz / "experimentos/otrf-tactica", "otrf-tactica", filas, validas, extra, pa, {"riesgo_max": 0.05}, umbral_grupo=0.9)


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("datos")
    p.add_argument("--azar", type=int, default=42)
    p.add_argument("--tope-ait", type=int, default=12000)
    p.add_argument("--solo", choices=["vcdb", "vcdb-v2", "vcdb-v3", "eurepoc", "ait", "otrf"], help="regenerar una sola tarea")
    a = p.parse_args(argv)
    raiz = Path(a.datos)
    for nombre, f in (("vcdb", lambda: vcdb(raiz)), ("vcdb-v2", lambda: vcdb_v2(raiz)), ("vcdb-v3", lambda: vcdb_v3(raiz)), ("eurepoc", lambda: eurepoc(raiz)), ("ait", lambda: ait(raiz, a.tope_ait, a.azar)), ("otrf", lambda: otrf(raiz, a.azar))):
        if a.solo and a.solo != nombre:
            continue
        m = f()
        print(nombre, json.dumps({k: m[k] for k in ("mensajes", "sha256_dataset", "por_etiqueta", "tamanos_particion", "etiquetas_por_particion") if k in m}, ensure_ascii=False))


if __name__ == "__main__":
    main()
