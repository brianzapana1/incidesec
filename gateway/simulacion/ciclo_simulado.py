#!/usr/bin/env python3
"""Ciclo SIMULADO del adaptador del gateway contra un backend IncideSec real (solo laboratorio; lo usa GatewayAdaptadorSimulacionIT).

REAL: el codigo del adaptador (incidesec_adaptador.py: traduccion de Rspamd y Postfix, cola en disco, envio, politicas, ordenes) y el backend
IncideSec por HTTP. SIMULADO: Postfix y Rspamd. Los comandos `postqueue -j`, `sudo incidesec-postsuper` y `rspamadm`/`systemctl reload` se
responden desde un archivo JSON de estado; las muestras de registro de Rspamd/Postfix son sinteticas. Que este ciclo pase NO prueba nada
sobre Postfix 3.8.6, Rspamd 4.3.0 ni el gateway de Azure.

Uso: ciclo_simulado.py eventos|politicas|ordenes --url URL --spool DIR [--rspamd ARCHIVO] [--postfix ARCHIVO] [--politicas ARCHIVO] [--postfix-estado ARCHIVO]
La clave llega por INCIDESEC_CLAVE (nunca por argumentos). Imprime un JSON con el resultado.
"""
import argparse
import json
import os
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "adaptador"))
import incidesec_adaptador as ad  # noqa: E402


def ejecutor(estado_f: Path):
    """Postfix simulado: postqueue -j lee el estado; incidesec-postsuper liberar|retener lo modifica; rspamadm y la recarga siempre aciertan."""
    def ejecutar(cmd, **_):
        est = json.loads(estado_f.read_text("utf-8")) if estado_f.exists() else {"colas": {}, "postsuper": []}
        rc, salida = 0, b""
        if cmd[:1] == ["postqueue"]:
            salida = "\n".join(json.dumps({"queue_name": v["queue_name"], "queue_id": k, "recipients": v["recipients"]})
                               for k, v in est["colas"].items()).encode()
        elif cmd[:3] == ["sudo", "-n", "/usr/local/sbin/incidesec-postsuper"]:
            accion, cola = cmd[3], cmd[4]
            if cola not in est["colas"] or accion not in ("liberar", "retener"):
                rc = 1
            else:
                est["colas"][cola]["queue_name"] = "hold" if accion == "retener" else "active"
                est["postsuper"].append([accion, cola])
        elif cmd[:2] == ["rspamadm", "configtest"] or cmd[:5] == ["sudo", "-n", "systemctl", "reload", "rspamd"]:
            pass
        else:
            rc = 127
        estado_f.write_text(json.dumps(est), encoding="utf-8")
        return subprocess.CompletedProcess(cmd, rc, stdout=salida, stderr=b"")
    return ejecutar


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("modo", choices=["eventos", "politicas", "ordenes"])
    p.add_argument("--url", required=True)
    p.add_argument("--spool", required=True)
    p.add_argument("--rspamd")
    p.add_argument("--postfix")
    p.add_argument("--politicas")
    p.add_argument("--postfix-estado")
    a = p.parse_args()
    clave, spool = os.environ["INCIDESEC_CLAVE"], Path(a.spool)
    if a.modo == "eventos":
        if a.rspamd:
            for e in ad.traducir_rspamd(json.loads(Path(a.rspamd).read_text("utf-8"))):
                ad.encolar(spool, e)
        if a.postfix:
            with open(a.postfix, "rb") as f:
                ad.leer_postfix(f, spool)
        res = ad.enviar(spool, a.url, clave)
    elif a.modo == "politicas":
        res = ad.sincronizar(Path(a.politicas), a.url, clave, ordenes=[])  # sin comandos: la recarga de Rspamd es simulada
    else:
        res = ad.ejecutar_ordenes(spool, a.url, clave, ejecutar=ejecutor(Path(a.postfix_estado)))
    print(json.dumps(res))
    return 0


if __name__ == "__main__":
    sys.exit(main())
