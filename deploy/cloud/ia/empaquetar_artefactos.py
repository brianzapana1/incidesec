"""Empaqueta artefactos PROPIOS de IA1 para el servicio cloud: un .zip con correo/ (e incidentes/ opcional) y su SHA-256.
Uso:  python deploy/cloud/ia/empaquetar_artefactos.py --correo <dir_modelo_correo> [--incidentes <dir_modelo_incidentes>] --salida <paquete.zip>
Cada <dir> contiene manifiesto_modelo.json y modelo.joblib generados por ia/incidesec_ia/entrenar.py. Verifica el hash del manifiesto ANTES de empaquetar, copia solo esos
dos archivos, y muestra estado (BORRADOR/VALIDADO), version y el SHA-256 del paquete: ese hash se pega en INCIDESEC_IA_ARTEFACTO_SHA256 (panel de Render), nunca en el repo.
No publica nada. No empaquete modelos entrenados con datos cuya redistribucion no este permitida (ver licencias en ia/datos/manifiestos/)."""
import argparse
import hashlib
import json
import zipfile
from pathlib import Path


def _sha(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def main() -> None:
    a = argparse.ArgumentParser()
    a.add_argument("--correo", required=True)
    a.add_argument("--incidentes")
    a.add_argument("--salida", required=True)
    args = a.parse_args()
    with zipfile.ZipFile(args.salida, "w", zipfile.ZIP_DEFLATED) as z:
        for nombre, d in (("correo", args.correo), ("incidentes", args.incidentes)):
            if not d:
                continue
            d = Path(d)
            m = json.loads((d / "manifiesto_modelo.json").read_text(encoding="utf-8"))
            if _sha(d / "modelo.joblib") != m["sha256_modelo"]:
                raise SystemExit(f"{nombre}: el hash del modelo no coincide con su manifiesto")
            print(f"{nombre}: {m.get('version_modelo')} estado={m.get('estado')} sha256_modelo={m['sha256_modelo']}")
            for f in ("manifiesto_modelo.json", "modelo.joblib"):
                z.write(d / f, f"{nombre}/{f}")
    print(f"paquete: {args.salida}\nSHA-256 (INCIDESEC_IA_ARTEFACTO_SHA256): {_sha(Path(args.salida))}")


if __name__ == "__main__":
    main()
