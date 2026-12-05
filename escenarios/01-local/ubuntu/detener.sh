#!/usr/bin/env bash
# ESCENARIO 1, Ubuntu: detiene SOLO el SMTP (cola y Maildir se conservan). `bash detener.sh --wazuh` tambien Wazuh.
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR 1] no se encuentra la raiz del repositorio" >&2; exit 1; }
exec bash "$RAIZ/detener.sh" "$@"
