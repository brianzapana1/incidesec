#!/usr/bin/env bash
# Funciones comunes del perfil LOCAL de Ubuntu (SMTP Java + Wazuh). Se carga con `source`; no hace nada por si sola. No instala, no migra, no toca el firewall.
SERVICIOS_WAZUH="wazuh-manager wazuh-indexer wazuh-dashboard filebeat"
UNIDAD_SMTP="${INCIDESEC_UNIDAD_SMTP:-incidesec-smtp}"
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd); REPO=$(cd "$AQUI/../.." && pwd)
tiene_systemd() { command -v systemctl >/dev/null 2>&1 && [ -d /run/systemd/system ]; }
activo() { tiene_systemd && systemctl is-active --quiet "$1" 2>/dev/null; }
existe_unidad() { tiene_systemd && systemctl list-unit-files "$1.service" --no-legend 2>/dev/null | grep -q "$1"; }
escucha() { ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE "[:.]$1$"; }
fila() { printf '%-9s %-34s %s\n' "$1" "$2" "$3"; }
# ufw.service es oneshot: la verdad es ENABLED de ufw.conf (mismo criterio que deploy/wazuh/wazuh-ubuntu.sh)
estado_ufw() { local c="${UFW_CONF:-/etc/ufw/ufw.conf}" v; if [ -r "$c" ]; then v=$(sed -n 's/^ENABLED=//p' "$c" | head -1 | tr -d ' "\r' | tr 'A-Z' 'a-z'); case "$v" in yes) echo ACTIVO;; no) echo INACTIVO;; *) echo DESCONOCIDO;; esac; else echo DESCONOCIDO; fi; }
