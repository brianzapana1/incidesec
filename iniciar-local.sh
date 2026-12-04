#!/usr/bin/env bash
# Arranque NORMAL del perfil local de Ubuntu: inicia lo que este parado (Wazuh y SMTP Java). No instala, no descarga, no migra, no toca el firewall, no reinicia lo que ya corre.
# Uso:  bash iniciar-local.sh        (pide la contrasena de sudo solo si hay algo que iniciar)
set -u
source "$(cd "$(dirname "$0")" && pwd)/deploy/ubuntu/comun.sh"
tiene_systemd || { echo "Este equipo no usa systemd: inicie los servicios a mano." >&2; exit 2; }
for s in $SERVICIOS_WAZUH; do
  if activo "$s"; then echo "ya activo: $s"; elif existe_unidad "$s"; then echo "iniciando: $s"; sudo systemctl start "$s" || echo "NO inicio: $s (journalctl -u $s -n 30)"; else echo "no instalado: $s (instalacion: deploy/wazuh/wazuh-ubuntu.sh, procedimiento aparte)"; fi
  sleep 1
done
if pgrep -f 'incidesec-smtp.*\.jar' >/dev/null 2>&1; then echo "ya activo: SMTP Java (no se duplica)";
elif existe_unidad "$UNIDAD_SMTP"; then echo "iniciando: $UNIDAD_SMTP"; sudo systemctl start "$UNIDAD_SMTP" || echo "NO inicio el SMTP (journalctl -u $UNIDAD_SMTP -n 30)";
else echo "El SMTP no esta instalado como servicio ($UNIDAD_SMTP). Lanzador manual con las claves persistentes: bash smtp/scripts/lab/credenciales-smtp.sh ejecutar -- bash smtp/scripts/lab/smtp-servicio-lanzador.sh (requiere INCIDESEC_SMTP_JAR e INCIDESEC_SMTP_ARGS; ver smtp/scripts/lab/incidesec-smtp.service.ejemplo)"; fi
echo; bash "$REPO/estado.sh"
