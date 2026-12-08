#!/usr/bin/env bash
# ROLLBACK de la persistencia: desactiva y borra SOLO las dos unidades de usuario de IncideSec y (opcionalmente) deshabilita linger.
#   bash escenarios/01-local/ubuntu/systemd/revertir-persistencia.sh [--linger]
# NO toca la cola durable, el Maildir, las cuentas, las claves, Wazuh ni el firewall. Despues deja SMTP y Dovecot arrancados a mano como antes (si no corrian).
set -u
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd); RAIZ=$(cd "$AQUI/../../../.." && pwd); UBU="$RAIZ/escenarios/01-local/ubuntu"
systemctl --user disable --now incidesec-smtp.service incidesec-dovecot.service 2>/dev/null
rm -f "$HOME/.config/systemd/user/incidesec-smtp.service" "$HOME/.config/systemd/user/incidesec-dovecot.service"
systemctl --user daemon-reload
[ "${1:-}" = "--linger" ] && loginctl disable-linger "$(id -un)"
echo "unidades retiradas. Arrancando a mano (si no corrian):"
bash "$UBU/smtp.sh" iniciar; bash "$UBU/demo-correo/demo-correo.sh" iniciar
ss -ltn '( sport = :2530 or sport = :1143 )' | tail -n +2
