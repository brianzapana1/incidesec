#!/usr/bin/env bash
# ESCENARIO 2 (Azure), servidor Linux: operacion del SMTP Java (mismo operar-smtp.sh). Diagnostico de recepcion publica de SOLO LECTURA:  bash smtp.sh diagnostico-f9 [opciones de diagnostico-f9.sh]
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR 1] no se encuentra la raiz del repositorio" >&2; exit 1; }
if [ "${1:-}" = "diagnostico-f9" ]; then shift; exec bash "$RAIZ/smtp/scripts/f9/diagnostico-f9.sh" "$@"; fi
exec bash "$RAIZ/smtp/scripts/lab/operar-smtp.sh" "$@"
