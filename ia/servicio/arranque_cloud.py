"""Arranque del servicio de IA en la nube (Render). SOLO inferencia: no entrena, no guarda estado y no recibe datos privados de entrenamiento.

Flujo: (1) exige INCIDESEC_IA_TOKEN de 32+ caracteres; (2) descarga por HTTPS un paquete .zip de artefactos PROPIOS (INCIDESEC_IA_ARTEFACTO_URL)
y lo acepta solo si su SHA-256 coincide con INCIDESEC_IA_ARTEFACTO_SHA256, fijado FUERA del paquete (si el paquete trajera su propio hash, quien lo alterara
alteraria tambien el hash; joblib/pickle puede ejecutar codigo al cargar); (3) extrae solo los nombres esperados, sin rutas; (4) lanza uvicorn con UN worker.
Estructura del paquete: correo/{manifiesto_modelo.json,modelo.joblib} y, opcional, incidentes/{manifiesto_modelo.json,modelo.joblib}.
Los modelos BORRADOR siguen siendo BORRADOR: este arranque no cambia su estado; Spring decide si los usa (permitir-no-validado, apagado por defecto)."""
from __future__ import annotations

import hashlib
import io
import os
import sys
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

MAX_PAQUETE = 50 * 1024 * 1024
PERMITIDOS = {"manifiesto_modelo.json", "modelo.joblib"}
SUBDIRS = ("correo", "incidentes")
TOKEN_MIN = 32


class _RedireccionSegura(urllib.request.HTTPRedirectHandler):
    """Solo sigue redirecciones HTTPS y NO reenvia el token a otro host (GitHub redirige los assets privados a un almacen firmado que rechaza Authorization)."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not newurl.startswith("https://"):
            raise ValueError("redireccion no https")
        nuevo = super().redirect_request(req, fp, code, msg, headers, newurl)
        if nuevo is not None and urllib.parse.urlparse(newurl).netloc != urllib.parse.urlparse(req.full_url).netloc:
            nuevo.remove_header("Authorization")
        return nuevo


def descargar(url: str, token: str | None = None) -> bytes:
    if not url.startswith("https://"):
        raise ValueError("INCIDESEC_IA_ARTEFACTO_URL debe ser https")
    pedido = urllib.request.Request(url, headers={"Accept": "application/octet-stream", **({"Authorization": f"Bearer {token}"} if token else {})})
    with urllib.request.build_opener(_RedireccionSegura).open(pedido, timeout=60) as r:  # noqa: S310 (esquema https verificado arriba)
        datos = r.read(MAX_PAQUETE + 1)
    if len(datos) > MAX_PAQUETE:
        raise ValueError("paquete de artefactos demasiado grande")
    return datos


def extraer(datos: bytes, sha256_esperado: str, destino: Path) -> list[str]:
    """Verifica el hash ANTES de abrir el zip; extrae solo <correo|incidentes>/<archivo permitido>. Devuelve los subdirectorios extraidos."""
    if len(sha256_esperado) != 64 or hashlib.sha256(datos).hexdigest() != sha256_esperado.lower():
        raise ValueError("el SHA-256 del paquete no coincide con el esperado")
    hechos: set[str] = set()
    with zipfile.ZipFile(io.BytesIO(datos)) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            partes = info.filename.split("/")
            if len(partes) != 2 or partes[0] not in SUBDIRS or partes[1] not in PERMITIDOS or info.file_size > MAX_PAQUETE:
                raise ValueError(f"entrada no permitida en el paquete: {info.filename!r}")
            (destino / partes[0]).mkdir(parents=True, exist_ok=True)
            (destino / partes[0] / partes[1]).write_bytes(z.read(info))
            hechos.add(partes[0])
    if "correo" not in hechos and "incidentes" not in hechos:
        raise ValueError("el paquete no contiene modelos")
    return sorted(hechos)


def preparar(env: dict[str, str], destino: Path, descargador=descargar) -> list[str]:
    if len(env.get("INCIDESEC_IA_TOKEN", "")) < TOKEN_MIN:
        raise ValueError(f"INCIDESEC_IA_TOKEN debe tener al menos {TOKEN_MIN} caracteres")
    url, sha = env.get("INCIDESEC_IA_ARTEFACTO_URL"), env.get("INCIDESEC_IA_ARTEFACTO_SHA256")
    if not url:  # sin paquete el servicio arranca igual: /v1/estado informa SIN_MODELO y Spring trata la IA como no disponible
        return []
    if not sha:
        raise ValueError("INCIDESEC_IA_ARTEFACTO_SHA256 es obligatorio cuando hay URL")
    hechos = extraer(descargador(url, env.get("INCIDESEC_IA_ARTEFACTO_TOKEN")), sha, destino)
    if "correo" in hechos:
        env["INCIDESEC_IA_CORREO_MODO"] = "multiclase"
        env["INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR"] = str(destino / "correo")
    if "incidentes" in hechos:
        env["INCIDESEC_IA_MODELO_DIR"] = str(destino / "incidentes")
    return hechos


def main() -> None:
    destino = Path(os.environ.get("INCIDESEC_IA_ARTEFACTOS_DIR", "/tmp/incidesec-modelos"))
    destino.mkdir(parents=True, exist_ok=True)
    try:
        preparar(os.environ, destino)  # type: ignore[arg-type]
    except Exception as e:  # el mensaje no incluye URL ni token
        print(f"arranque cloud IA abortado: {e}", file=sys.stderr)
        sys.exit(2)
    import uvicorn
    from servicio.app import create_app
    uvicorn.run(create_app(), host="0.0.0.0", port=int(os.environ.get("PORT", "10000")), workers=1, access_log=False)  # noqa: S104 (TLS lo termina Render; todo exige token)


if __name__ == "__main__":
    main()
