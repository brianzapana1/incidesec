#!/usr/bin/env bash
# Arranque NORMAL del perfil local de Ubuntu: inicia lo que este parado (Wazuh y SMTP Java). No instala, no descarga, no migra, no toca el firewall, no reinicia lo que ya corre.
# Uso:  bash iniciar-local.sh          inicia Wazuh (si esta parado) y el SMTP Java (pide sudo solo para Wazuh)
#       bash iniciar-local.sh smtp     inicia SOLO el SMTP Java (sin sudo, sin tocar Wazuh)
# Operacion del SMTP (detener, logs, enviar, buzon...): bash smtp/scripts/lab/operar-smtp.sh   (sin argumentos muestra la ayuda)
set -u
source "$(cd "$(dirname "$0")" && pwd)/deploy/ubuntu/comun.sh"
OPERAR="$REPO/smtp/scripts/lab/operar-smtp.sh"
if [ "${1:-}" = "smtp" ]; then bash "$OPERAR" iniciar; echo; bash "$OPERAR" estado; exit $?; fi
tiene_systemd || { echo "Este equipo no usa systemd: inicie Wazuh a mano y el SMTP con: bash iniciar-local.sh smtp" >&2; exit 2; }
for s in $SERVICIOS_WAZUH; do
  if activo "$s"; then echo "ya activo: $s"; elif existe_unidad "$s"; then echo "iniciando: $s"; sudo systemctl start "$s" || echo "NO inicio: $s (journalctl -u $s -n 30)"; else echo "no instalado: $s (instalacion: deploy/wazuh/wazuh-ubuntu.sh, procedimiento aparte)"; fi
  sleep 1
done
# SMTP: si hay unidad systemd instalada se usa; si no, el lanzador de usuario (sin root; cola y Maildir persistentes en ~/incidesec-lab/smtp).
if existe_unidad "$UNIDAD_SMTP"; then
  if activo "$UNIDAD_SMTP"; then echo "ya activo: $UNIDAD_SMTP"; else echo "iniciando: $UNIDAD_SMTP"; sudo systemctl start "$UNIDAD_SMTP" || echo "NO inicio el SMTP (journalctl -u $UNIDAD_SMTP -n 30)"; fi
else bash "$OPERAR" iniciar; fi
echo; bash "$REPO/estado.sh"
