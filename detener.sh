#!/usr/bin/env bash
# Apagado ordenado del perfil local de Ubuntu. Por defecto detiene SOLO el SMTP Java (conserva la cola y el Maildir). Wazuh solo con --wazuh. No toca el firewall ni procesos ajenos.
# Uso:  bash detener.sh [--wazuh]
set -u
source "$(cd "$(dirname "$0")" && pwd)/deploy/ubuntu/comun.sh"
if existe_unidad "$UNIDAD_SMTP" && activo "$UNIDAD_SMTP"; then echo "deteniendo: $UNIDAD_SMTP"; sudo systemctl stop "$UNIDAD_SMTP";
elif pgrep -f 'incidesec-smtp.*\.jar' >/dev/null 2>&1; then bash "$REPO/smtp/scripts/lab/operar-smtp.sh" detener || { echo "no era el SMTP lanzado por operar-smtp.sh: SIGTERM al proceso incidesec-smtp"; pkill -TERM -f 'incidesec-smtp.*\.jar'; }; else echo "el SMTP ya estaba parado"; fi
if [ "${1:-}" = "--wazuh" ]; then for s in filebeat wazuh-dashboard wazuh-manager wazuh-indexer; do activo "$s" && { echo "deteniendo: $s"; sudo systemctl stop "$s"; }; done; else echo "Wazuh se conserva (use --wazuh para detenerlo)"; fi
