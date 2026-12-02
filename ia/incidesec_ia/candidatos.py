"""Variantes VERSIONADAS de un artefacto multiclase, sin tocar el original: mismos pesos (mismo SHA-256 del modelo), manifiesto propio y estado BORRADOR.

  python -m incidesec_ia.candidatos --origen <dir modelo> --destino <dir NUEVO> --version <v> [--preprocesado ampliado-v3-limpiar] [--umbrales-por-clase LEGITIMO=0.7515,SPAM=0.2956]

--preprocesado: el servicio aplica en inferencia la misma limpieza del entrenamiento (D-IA-COR-05). --umbrales-por-clase: guarda (umbral propio por clase PREDICHA; las no listadas
usan `umbral_abstencion`). Ninguna variante sustituye a un modelo operativo: se activa solo arrancando FastAPI con su directorio. El destino NO puede existir."""
from __future__ import annotations

import argparse
import json
import shutil
from pathlib import Path

from .entrenar import cargar_modelo
from .preprocesado import PREPROCESADOS, sha256_preprocesado

CLASES = ("LEGITIMO", "SPAM", "PHISHING")


def crear_variante(origen: Path, destino: Path, version: str, preprocesado: str | None = None, umbrales_por_clase: dict | None = None, notas: str = "") -> dict:
    origen, destino = Path(origen), Path(destino)
    if destino.exists():
        raise FileExistsError(f"el destino ya existe: {destino}")
    if preprocesado is not None and preprocesado not in PREPROCESADOS:
        raise ValueError("preprocesado desconocido")
    if umbrales_por_clase is not None and (not umbrales_por_clase or not set(umbrales_por_clase) <= set(CLASES) or any(v < 0 for v in umbrales_por_clase.values())):
        raise ValueError("umbrales_por_clase invalido")
    _, man = cargar_modelo(origen)  # verifica el SHA-256 del original
    destino.mkdir(parents=True)
    shutil.copy2(origen / "modelo.joblib", destino / "modelo.joblib")
    if (origen / "particiones.json").exists():
        shutil.copy2(origen / "particiones.json", destino / "particiones.json")
    nuevo = dict(man)
    nuevo.update({"version_modelo": version, "estado": "BORRADOR", "origen_candidato": {"version_modelo": man["version_modelo"], "sha256_modelo": man["sha256_modelo"]},
                  "notas": notas or "Mismos pesos que el artefacto de origen; solo cambia la inferencia (preprocesado y/o umbrales por clase). Experimental."})
    if preprocesado is not None:
        nuevo.update({"preprocesado": preprocesado, "preprocesado_sha256": sha256_preprocesado(preprocesado)})
    if umbrales_por_clase is not None:
        nuevo["umbrales_por_clase"] = {k: float(v) for k, v in umbrales_por_clase.items()}
    (destino / "manifiesto_modelo.json").write_text(json.dumps(nuevo, ensure_ascii=False, indent=2), encoding="utf-8")
    cargar_modelo(destino)  # la variante tambien verifica su SHA-256
    return nuevo


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--origen", required=True)
    p.add_argument("--destino", required=True)
    p.add_argument("--version", required=True)
    p.add_argument("--preprocesado")
    p.add_argument("--umbrales-por-clase", help="CLASE=valor,CLASE=valor")
    a = p.parse_args(argv)
    um = {k: float(v) for k, v in (x.split("=") for x in a.umbrales_por_clase.split(","))} if a.umbrales_por_clase else None
    m = crear_variante(a.origen, a.destino, a.version, a.preprocesado, um)
    print(json.dumps({k: m.get(k) for k in ("version_modelo", "preprocesado", "umbrales_por_clase", "sha256_modelo", "estado")}, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
