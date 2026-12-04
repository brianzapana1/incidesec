"""Descarga de archivos oficiales con verificacion del hash publicado por el repositorio (Zenodo md5 / Mendeley sha256).

Solo URLs fijadas aqui (repositorios oficiales). Escribe en <raiz>/<fuente>/crudo/ (fuera de Git y OneDrive) y deja obtencion.json con
fecha UTC, URL, tamano, md5 y sha256 de cada archivo. Un archivo cuyo hash o tamano no coincide se borra y la descarga falla.

  python -m incidesec_ia.corpus.descarga <fuente> [--raiz %LOCALAPPDATA%\\IncideSec\\datos-ia]"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

RAIZ_POR_DEFECTO = Path(os.environ.get("LOCALAPPDATA", ".")) / "IncideSec" / "datos-ia"
_Z = "https://zenodo.org/records/{rec}/files/{f}?download=1"
_M = "https://data.mendeley.com/public-files/datasets/hz2d6gz7pc/files/{fid}/file_downloaded"
_W = "https://data.mendeley.com/public-files/datasets/b8fmtzvpy8/files/{fid}/file_downloaded"

FUENTES = {
    "spaphish": {
        "titulo": "SpaPhish: A Spanish Dataset for Phishing and Psychological Pattern Detection", "version": "5",
        "doi": "10.17632/hz2d6gz7pc.5", "url": "https://data.mendeley.com/datasets/hz2d6gz7pc/5", "licencia": "CC BY 4.0",
        "autores": "Bustio-Martinez, L.; Fuentes-Fuentes, V.; Agudelo-Fuentes, L. F.; Herrera-Semenets, V.; Llanes-Guilarte, D.; Trujillo-Fernandez, F. A.; "
                   "Cardena-Matamoros, C. A.; Betancourt-Moreno, C. F.; Haase-Hernandez, J. I.; Molano-Jimenez, A. G.; van den Berg, J.",
        "fecha_publicacion": "2026-05-12",
        "archivos": [
            {"nombre": "Spaphish dataset - DiB.csv", "url": _M.format(fid="f796c8e2-3768-4c2d-8b73-48f0d7771de5"), "tamano": 5098917,
             "sha256": "656b2245d58da72d640680e5c2a168673a130b38607f2a427c773bbb167e995e"},
            {"nombre": "README.txt", "url": _M.format(fid="6c446cb1-0094-43dd-85cc-09b9860f2d5e"), "tamano": 3212,
             "sha256": "ce44b6c86de0873f8b5d8baf4aaeb1a1710916e81966b97bbc549cfd294ab7ca"},
            {"nombre": "dataset_schema.json", "url": _M.format(fid="eb378c47-8c13-44d2-afef-328cb1a03a43"), "tamano": 17798,
             "sha256": "51d501037e05f2dd117f8d46c4131d08971fa1f21b220bcc401670741605cdba"},
            {"nombre": "annotation_guidelines.pdf", "url": _M.format(fid="da706f6e-a0c2-4993-952e-60795569d34e"), "tamano": 256271,
             "sha256": "8f6230bdf67994c5125ee8230f84ba1a36dd6e25c9d52d6a6f285866897667aa"},
            {"nombre": "SpaPhish_Dataset_Schema.pdf", "url": _M.format(fid="d9195a1d-62b1-4b68-b9dc-f78a2429f7ee"), "tamano": 8823,
             "sha256": "8c3691b894c5eace3986e7ff342a3df37325bdc4795cd55b296c0a30ea2a0c72"},
        ],
        "no_descargado": {"SpaPhish_html_report.zip": "renderizados HTML de los correos (pueden contener enlaces); no necesario"},
    },
    "meajor": {
        "titulo": "MeAJOR: Merged email Assets from Joint Open-source Repositories", "version": "2.0", "doi": "10.5281/zenodo.18471483",
        "url": "https://zenodo.org/records/18471483", "licencia": "CC BY 4.0", "fecha_publicacion": "2026-02",
        "autores": "Cardoso, F.; Vitorino, J.; Mendes, P.; Maia, E.; Praca, I.",
        "archivos": [{"nombre": "meajor_cleaned_preprocessed.csv", "url": _Z.format(rec=18471483, f="meajor_cleaned_preprocessed.csv"),
                      "md5": "aa8f59e96787cbd696c0b650e5400dc9"}],
        "no_descargado": {"meajor_cleaned_preprocessed.parquet.gzip": "mismo contenido; leerlo exige pyarrow, no instalado (se usa el CSV oficial)"},
    },
    "eurepoc": {
        "titulo": "Global Dataset of Cyber Incidents (EuRepoC)", "version": "1.3.2", "doi": "10.5281/zenodo.14965395",
        "url": "https://zenodo.org/records/14965395", "licencia": "CC BY-NC 4.0 (uso NO comercial)", "fecha_publicacion": "2025-03-04",
        "autores": "Zettl-Schabath, K.; Bund, J.; Muller, M.; Borrett, C.; Hemmelskamp, J.; Alibegovic, A.; et al.",
        "archivos": [{"nombre": n, "url": _Z.format(rec=14965395, f=n), "md5": m} for n, m in (
            ("eurepoc_global_dataset_1_3.csv", "46d5006f6211d15c87fccb5a38b66626"),
            ("eurepoc_codebook_1_2.pdf", "90f2adcbdf3bc8964a33e1cd67682b87"),
            ("version.txt", "509b70814fea8bd1bc5aef5f1e308517"),
            ("version_changelog.txt", "ff882d16cca03dd283ef985f8e59651c"))],
        "no_descargado": {"receiver/attribution/dyadic": "un registro por victima/atribucion/diada: NO son incidentes adicionales"},
    },
    "windows_apt": {
        "titulo": "Windows-APT 2025: A Dataset for APT-Inspired Attack Scenarios on Windows Systems", "version": "4",
        "doi": "10.17632/b8fmtzvpy8.4", "url": "https://data.mendeley.com/datasets/b8fmtzvpy8/4", "licencia": "CC BY 4.0",
        "autores": "Mozaffari, M.; Yazdinejad, A.; Dehghantanha, A.", "fecha_publicacion": "2026-07-03",
        "articulo": "https://doi.org/10.1016/j.dib.2026.112569",
        "archivos": [
            {"nombre": "combined.csv", "url": _W.format(fid="66e190d1-1aff-48a4-9f15-ced362e1a4b9"), "tamano": 247934817,
             "sha256": "0f7eaa4027482c81cae56a5b759e7058e9e9df225ae060933c7015f6f16e8465"},
            {"nombre": "README.md", "url": _W.format(fid="0108e52b-651e-4af8-8090-488656e20ea6"), "tamano": 9214,
             "sha256": "02d192e575851bcf342a7abfb617b5bc219d8bb0f825e47a7ee4a0e97835822b"},
            {"nombre": "scenario_manifest.csv", "url": _W.format(fid="502347ac-7dd9-456d-8bf4-c9d137953cc4"), "tamano": 28317,
             "sha256": "77b881e662b2b912fa466a2510fb65597342b3869d0113118f49558dbb1fa81f"},
            {"nombre": "validation_summary.csv", "url": _W.format(fid="95d7719e-d007-4b7f-84f9-4b7f27545484"), "tamano": 7318,
             "sha256": "61afe9da2c7ea32f6ab58a700163c0bbb23c0b8b70e5142580d4a3113d731781"},
            {"nombre": "checksums.sha256", "url": _W.format(fid="e8037ed9-cf86-462d-9534-ff2174b264b8"), "tamano": 1762,
             "sha256": "d9401239cc2c1b692edf480fb66dc561ac17be69e157e2789af13338be86aa17"},
        ],
        "no_descargado": {"16 CSV por periodo": "combined.csv los contiene (se comprueba contra checksums.sha256/README); evita duplicar 230 MB"},
    },
    "ait_ads": {
        "titulo": "AIT Alert Data Set", "version": "1", "doi": "10.5281/zenodo.8263181", "url": "https://zenodo.org/records/8263181",
        "licencia": "CC BY 4.0", "fecha_publicacion": "2023-08-18", "autores": "Landauer, M.; Skopik, F.; Wurzenberger, M.",
        "archivos": [{"nombre": n, "url": _Z.format(rec=8263181, f=n), "md5": m} for n, m in (
            ("ait_ads.zip", "43db6b1f0996e0024befd617706c50e9"), ("labels.csv", "60ff33796c77fd2136c4d1a4bc841bd9"))],
    },
}
MAX_BYTES = 500 * 1024 * 1024  # ningun archivo esperado supera ~250 MB (combined.csv de windows_apt)


def _hashes(ruta: Path) -> tuple[str, str]:
    md5, sha = hashlib.md5(), hashlib.sha256()
    with open(ruta, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            md5.update(b)
            sha.update(b)
    return md5.hexdigest(), sha.hexdigest()


def verificar(ruta: Path, a: dict) -> dict:
    md5, sha = _hashes(ruta)
    tam = ruta.stat().st_size
    if ("md5" in a and md5 != a["md5"]) or ("sha256" in a and sha != a["sha256"]) or ("tamano" in a and tam != a["tamano"]):
        raise ValueError(f"hash o tamano distinto del publicado: {a['nombre']}")
    return {"nombre": a["nombre"], "url": a["url"], "tamano": tam, "md5": md5, "sha256": sha}


def descargar(fuente: str, raiz=RAIZ_POR_DEFECTO) -> dict:
    meta = FUENTES[fuente]
    d = Path(raiz) / fuente / "crudo"
    d.mkdir(parents=True, exist_ok=True)
    archivos = []
    for a in meta["archivos"]:
        destino = d / a["nombre"]
        if destino.exists():
            try:
                archivos.append(verificar(destino, a))
                continue
            except ValueError:
                destino.unlink()  # copia previa corrupta o alterada: se descarta y se vuelve a bajar
        parcial = destino.with_name(destino.name + ".part")
        try:
            req = urllib.request.Request(a["url"], headers={"User-Agent": "IncideSec-investigacion/1.0"})
            with urllib.request.urlopen(req, timeout=120) as r, open(parcial, "wb") as f:
                total = 0
                for b in iter(lambda: r.read(1 << 20), b""):
                    total += len(b)
                    if total > MAX_BYTES:
                        raise ValueError(f"descarga mayor que el maximo permitido: {a['nombre']}")
                    f.write(b)
            verificar(parcial, a)
            parcial.replace(destino)
        finally:
            if parcial.exists():
                parcial.unlink()  # red caida, tamano excedido o hash distinto: no queda basura
        archivos.append(verificar(destino, a))
    ob = {k: v for k, v in meta.items() if k != "archivos"}
    ob.update({"fuente": fuente, "fecha_obtencion_utc": datetime.now(timezone.utc).replace(microsecond=0).isoformat(), "archivos": archivos})
    (d.parent / "obtencion.json").write_text(json.dumps(ob, indent=2, ensure_ascii=False), encoding="utf-8")
    return ob


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("fuente", choices=sorted(FUENTES))
    p.add_argument("--raiz", default=str(RAIZ_POR_DEFECTO))
    a = p.parse_args(argv)
    ob = descargar(a.fuente, a.raiz)
    for x in ob["archivos"]:
        print(f"OK {x['nombre']} {x['tamano']} B sha256={x['sha256']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
