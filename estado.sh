#!/usr/bin/env bash
# SOLO LECTURA. Estado del perfil local de Ubuntu: Wazuh (Manager, Indexer, Dashboard, Filebeat), SMTP Java, Maildir, firewall y tunel hacia el backend de Windows.
# Uso:  bash estado.sh          (codigo 0 = todo lo esperado esta activo)
#       bash estado.sh logs [N|-f]   registro del SMTP Java (40 lineas por defecto; -f sigue en vivo)
set -u
source "$(cd "$(dirname "$0")" && pwd)/deploy/ubuntu/comun.sh"
if [ "${1:-}" = "logs" ]; then shift; exec bash "$REPO/smtp/scripts/lab/operar-smtp.sh" logs "$@"; fi
mal=0
echo "== Wazuh"
for s in $SERVICIOS_WAZUH; do if activo "$s"; then fila OK "$s" "activo"; else fila FALLA "$s" "no activo"; mal=1; fi; done
for p in 1514 9200 55000 443; do if escucha "$p"; then fila OK "puerto $p" "escucha"; else fila FALLA "puerto $p" "no escucha"; mal=1; fi; done
echo "== SMTP Java"
if pgrep -f 'incidesec-smtp.*\.jar' >/dev/null 2>&1; then fila OK "proceso SMTP" "vivo (pid $(pgrep -f 'incidesec-smtp.*\.jar' | head -1))"; else fila FALLA "proceso SMTP" "no esta corriendo"; mal=1; fi
if escucha "${INCIDESEC_SMTP_PUERTO:-2530}"; then fila OK "puerto SMTP ${INCIDESEC_SMTP_PUERTO:-2530}" "escucha"; else fila FALLA "puerto SMTP ${INCIDESEC_SMTP_PUERTO:-2530}" "no escucha"; mal=1; fi
BUZ="${INCIDESEC_BUZONES:-${INCIDESEC_LAB_DIR:-$HOME/incidesec-lab/smtp}/buzones}"
if [ -d "$BUZ" ]; then fila INFO "Maildir $BUZ" "$(find "$BUZ" -path '*/new/*' -type f 2>/dev/null | wc -l) mensajes entregados (new)"; else fila INFO "Maildir" "no encontrado en $BUZ (INCIDESEC_BUZONES)"; fi
if [ -x "$REPO/smtp/scripts/lab/credenciales-smtp.sh" ]; then bash "$REPO/smtp/scripts/lab/credenciales-smtp.sh" estado >/dev/null 2>&1 && fila OK "claves SMTP" "permisos y forma correctos (600/700)" || { fila FALLA "claves SMTP" "bash smtp/scripts/lab/credenciales-smtp.sh estado"; mal=1; }; fi
echo "== IMAP auxiliar de demostracion (Dovecot propio; opcional: solo INFO, no cuenta como falla)"
if escucha 1143; then
  saludo=$( (exec 3<>/dev/tcp/127.0.0.1/1143 && head -c 40 <&3 | head -1) 2>/dev/null )
  case "$saludo" in "* OK"*) fila INFO "IMAP 127.0.0.1:1143" "escucha y responde su saludo";; *) fila INFO "IMAP 127.0.0.1:1143" "escucha pero NO respondio el saludo «* OK» (¿otro proceso?)";; esac
  if ss -ltn 2>/dev/null | awk '{print $4}' | grep -E ':(143|993)$' | grep -vE '^(127\.0\.0\.1|\[::1\]):' >/dev/null; then fila INFO "Dovecot del paquete" "ATENCION: 143/993 escuchan fuera de loopback (desactive dovecot.service)"; fi
else fila INFO "IMAP 127.0.0.1:1143" "no escucha (bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh iniciar)"; fi
echo "== Red y firewall"
fila INFO "ufw" "$(estado_ufw) (solo lectura de /etc/ufw/ufw.conf)"
code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 4 "${INCIDESEC_BACKEND_URL:-http://127.0.0.1:18080}/api/auth/me" 2>/dev/null || true)
if [ "$code" = 401 ]; then fila OK "backend de Windows" "responde (401 de IncideSec) por ${INCIDESEC_BACKEND_URL:-http://127.0.0.1:18080}"; else fila INFO "backend de Windows" "sin respuesta (${code:-sin conexion}); tunel SSH inverso abierto desde Windows?"; fi
exit $mal
