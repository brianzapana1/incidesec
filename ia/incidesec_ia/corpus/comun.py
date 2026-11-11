"""Piezas comunes de los importadores: registro normalizado, huella de texto, escritura JSONL y manifiesto seguro.

Registro de corpus (NO es la taxonomia v2): id_ejemplo, texto, corpus, fuente, tipo_ejemplo, procedencia, grupo_escenario, idioma,
etiqueta_original (tal como la publico la fuente, nunca convertida a categorias IncideSec), estado_revision_etiqueta, metadatos.
Los manifiestos que se versionan en el repo contienen solo conteos, hashes y procedencia: nunca textos ni datos personales."""
from __future__ import annotations

import hashlib
import json
import re
import unicodedata
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

from ..importar import sha256_archivo

CAMPOS = ("id_ejemplo", "texto", "corpus", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "idioma", "etiqueta_original",
          "estado_revision_etiqueta", "metadatos")
REPO_MANIFIESTOS = Path(__file__).resolve().parents[2] / "datos" / "manifiestos"


_URL = re.compile(r"(?i)\b(?:https?://|www\.)\S+")
_CORREO = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")


def redactar_contactos(t: str) -> tuple[str, int]:
    """Sustituye URLs y direcciones de correo por marcadores (minimizacion); devuelve (texto, sustituciones)."""
    t, a = _URL.subn("<URL>", t)
    t, b = _CORREO.subn("<CORREO>", t)
    return t, a + b


def ruta_publica(p) -> str:
    """Ruta sin el usuario de Windows: los manifiestos versionados no deben revelar datos personales."""
    s = str(p)
    for base in (str(Path.home() / "AppData" / "Local"),):
        if s.lower().startswith(base.lower()):
            return "%LOCALAPPDATA%" + s[len(base):]
    return s


def normalizar(t: str) -> str:
    t = unicodedata.normalize("NFKC", t or "").casefold()
    return re.sub(r"\s+", " ", t).strip()


def huella(t: str) -> str:
    """SHA-256 del texto normalizado (deteccion de duplicados exactos sin guardar el texto en el manifiesto)."""
    return hashlib.sha256(normalizar(t).encode("utf-8")).hexdigest()


def registro(**kw) -> dict:
    faltan = [c for c in CAMPOS if c not in kw]
    if faltan:
        raise ValueError(f"registro incompleto: {faltan}")
    if not isinstance(kw["texto"], str) or not kw["texto"].strip():
        raise ValueError("registro sin texto")
    return {c: kw[c] for c in CAMPOS}


def escribir_jsonl(filas, ruta: Path) -> str:
    ruta.parent.mkdir(parents=True, exist_ok=True)
    with open(ruta, "w", encoding="utf-8", newline="\n") as f:
        for r in filas:
            f.write(json.dumps(r, ensure_ascii=False, sort_keys=True) + "\n")
    return sha256_archivo(ruta)


def leer_jsonl(ruta: Path):
    with open(ruta, encoding="utf-8") as f:
        for l in f:
            if l.strip():
                yield json.loads(l)


def deduplicar_exactos(filas) -> tuple[list, list]:
    """Conserva la primera aparicion de cada texto normalizado (orden de entrada). Devuelve (unicas, ids_quitados)."""
    vistos, unicas, quitados = set(), [], []
    for r in filas:
        h = huella(r["texto"])
        if h in vistos:
            quitados.append(r["id_ejemplo"])
            continue
        vistos.add(h)
        unicas.append(r)
    return unicas, quitados


def manifiesto(fuente: str, obtencion: dict, *, conteo_fuente: int, filas: list, excluidos: dict, sha256_derivado: str, ruta_derivado: Path,
               extra: dict | None = None) -> dict:
    """Manifiesto sin textos. excluidos: motivo -> numero de registros."""
    m = {
        "fuente": fuente, "titulo": obtencion.get("titulo"), "autores": obtencion.get("autores"), "version": obtencion.get("version"),
        "doi": obtencion.get("doi"), "url": obtencion.get("url"), "licencia": obtencion.get("licencia"),
        "fecha_publicacion": obtencion.get("fecha_publicacion"), "fecha_obtencion_utc": obtencion.get("fecha_obtencion_utc"),
        "archivos_fuente": [{k: a[k] for k in ("nombre", "tamano", "sha256", "md5") if k in a} for a in obtencion.get("archivos", [])],
        "conteo_fuente": conteo_fuente, "importados": len(filas), "excluidos_por_motivo": dict(sorted(excluidos.items())),
        "por_idioma": dict(Counter(r["idioma"] for r in filas).most_common()),
        "por_etiqueta_original": dict(Counter(str(r["etiqueta_original"]) for r in filas).most_common()),
        "grupos": len({r["grupo_escenario"] for r in filas}),
        "tipo_ejemplo": dict(Counter(r["tipo_ejemplo"] for r in filas)),
        "sha256_derivado_jsonl": sha256_derivado, "derivado_privado": ruta_publica(ruta_derivado),
        "generado_utc": datetime.now(timezone.utc).replace(microsecond=0).isoformat(),
        "aviso": "Etiquetas ORIGINALES de la fuente: no son categorias IncideSec ni etiquetas humanas del proyecto.",
        **(extra or {}),
    }
    return m


def guardar_manifiesto(m: dict, dir_derivado: Path | None) -> None:
    """Copia privada (si dir_derivado) y copia versionada en ia/datos/manifiestos (REPO_MANIFIESTOS se lee en tiempo de llamada)."""
    t = json.dumps(m, indent=2, ensure_ascii=False)
    if dir_derivado is not None:
        (dir_derivado / "manifiesto.json").write_text(t, encoding="utf-8")
    destino = globals()["REPO_MANIFIESTOS"]
    destino.mkdir(parents=True, exist_ok=True)
    (destino / f"{m['fuente']}.json").write_text(t, encoding="utf-8")


def leer_obtencion(raiz: Path, fuente: str) -> dict:
    p = Path(raiz) / fuente / "obtencion.json"
    if not p.exists():
        raise ValueError(f"falta {p}: ejecute primero la descarga oficial (procedencia obligatoria)")
    ob = json.loads(p.read_text(encoding="utf-8"))
    if not ob.get("licencia") or not ob.get("archivos"):
        raise ValueError("obtencion sin licencia o sin archivos verificados")
    return ob


def verificar_archivo(raiz: Path, ob: dict, nombre: str) -> Path:
    """El archivo crudo debe tener el SHA-256 registrado al descargarlo Y el hash PUBLICADO por el repositorio oficial (descarga.FUENTES):
    un obtencion.json editado junto con un crudo alterado no pasa."""
    from .descarga import FUENTES, verificar
    a = next((x for x in ob["archivos"] if x["nombre"] == nombre), None)
    if a is None:
        raise ValueError(f"{nombre} no figura en obtencion.json")
    p = Path(raiz) / ob["fuente"] / "crudo" / nombre
    if not p.exists() or sha256_archivo(p) != a["sha256"]:
        raise ValueError(f"{nombre}: falta o su SHA-256 cambio desde la descarga")
    publicado = next((x for x in FUENTES.get(ob["fuente"], {}).get("archivos", []) if x["nombre"] == nombre), None)
    if publicado is not None:
        verificar(p, publicado)
    return p
