#!/usr/bin/env bash
# ESCENARIO 1, Ubuntu, SOLO LECTURA: estado FISICO de mensajes en la cola del SMTP Java y si llegaron al Maildir. Solo metadatos y nombres: NUNCA imprime el contenido del correo.
# Uso:  bash escenarios/01-local/ubuntu/estado-mensaje.sh <id-cola> [<id-cola> ...]     (el id de 20 caracteres que muestra probar-correo-resultado.ps1; acepta prefijo de 10)
# Lee cola/estado/<id>.properties (estado y evaluacion.*/entrega.*/orden.*) y busca archivos <id>.*.incidesec en buzones/*/{new,cur}. Un mensaje RETENIDO, BLOQUEADO o
# PENDIENTE_EVALUACION NO debe tener archivo en el Maildir; solo PENDIENTE_ENTREGA/ENTREGADO lo tiene.
set -u
BASE="${INCIDESEC_LAB_DIR:-$HOME/incidesec-lab/smtp}"   # misma semantica que operar-smtp.sh y demo-correo.sh (la carpeta que contiene cola/ y buzones/)
COLA="${INCIDESEC_COLA:-$BASE/cola}"; BUZONES="${INCIDESEC_BUZONES:-$BASE/buzones}"
[ $# -ge 1 ] || { echo "Uso: $0 <id-cola> [<id-cola> ...]" >&2; exit 2; }
[ -d "$COLA/estado" ] || { echo "No existe $COLA/estado (¿SMTP no iniciado o INCIDESEC_LAB_DIR distinto?)" >&2; exit 1; }
for ID in "$@"; do
  [[ "$ID" =~ ^[0-9A-Z]{10,20}$ ]] || { echo "id invalido: $ID" >&2; continue; }
  echo "=== $ID"
  F=$(ls "$COLA/estado/$ID"*.properties 2>/dev/null | head -n1)
  if [ -z "$F" ]; then echo "   sin registro en la cola (no aceptado o id incorrecto)"; continue; fi
  # solo claves seguras; nunca remitente/destinatario/asunto
  grep -E '^(estado|decision\.accion|evaluacion\.(veredicto|categoria|motor|instante)|entrega\.[0-9]+\.estado|orden\.[a-z]+\.(id|instante))=' "$F" | sed 's/^/   /'
  FULL=$(basename "$F" .properties)
  N=$(find "$BUZONES" -type f -name "$FULL.*.incidesec*" 2>/dev/null | wc -l)
  echo "   archivos en Maildir (new/cur): $N"
  find "$BUZONES" -type f -name "$FULL.*.incidesec*" 2>/dev/null | sed "s#$BUZONES/#   buzon: #; s#/\(new\|cur\)/.*#  (\1)#"
done
