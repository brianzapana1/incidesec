#!/usr/bin/env bash
# Lanzador del SMTP propio para systemd (o a mano). Carga las 3 claves de API desde $CREDENTIALS_DIRECTORY (systemd LoadCredential=: un directorio
# tmpfs visible solo para este servicio) o, si no existe, desde INCIDESEC_CRED_DIR (credenciales-smtp.sh). Las deja SOLO en el entorno del proceso Java:
# nunca en argumentos, logs ni Git. Las opciones NO secretas vienen de /etc/incidesec/smtp.conf (EnvironmentFile): INCIDESEC_SMTP_JAR e INCIDESEC_SMTP_ARGS.
set -eu
FUENTE="${CREDENTIALS_DIRECTORY:-${INCIDESEC_CRED_DIR:-$HOME/.config/incidesec/smtp}}"
for a in INGESTA POLITICAS ORDENES; do
  f="$FUENTE/$(echo "$a" | tr '[:upper:]' '[:lower:]')"; [ -f "$f" ] || f="$f.key"
  [ -r "$f" ] || { echo "falta la credencial $a en $FUENTE (no se arranca)" >&2; exit 78; }
  export "INCIDESEC_SMTP_CLAVE_$a=$(cat "$f")"
done
: "${INCIDESEC_SMTP_JAR:?falta INCIDESEC_SMTP_JAR}"
# shellcheck disable=SC2086  # las opciones no secretas se separan por espacios a proposito
exec java -jar "$INCIDESEC_SMTP_JAR" ${INCIDESEC_SMTP_ARGS:-}
