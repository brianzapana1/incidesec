#!/usr/bin/env bash
# ESCENARIO 1, Ubuntu. Sin logica propia: delega en iniciar-local.sh de la raiz (funciona desde cualquier directorio).
#   bash iniciar.sh          Wazuh (si esta parado; pide sudo) + SMTP Java        bash iniciar.sh smtp     solo el SMTP (sin sudo)
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR 1] no se encuentra la raiz del repositorio" >&2; exit 1; }
exec bash "$RAIZ/iniciar-local.sh" "$@"
