#!/usr/bin/env bash
# ESCENARIO 1, Ubuntu, SOLO LECTURA: Wazuh, SMTP, Maildir, claves, firewall y backend de Windows (por el tunel). Codigo 0 = todo lo esperado esta activo.  `bash estado.sh logs [N|-f]` = registro del SMTP.
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR 1] no se encuentra la raiz del repositorio" >&2; exit 1; }
exec bash "$RAIZ/estado.sh" "$@"
