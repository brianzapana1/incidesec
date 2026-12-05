#!/usr/bin/env bash
# ESCENARIO 1, Ubuntu: operacion del SMTP Java. Ejemplos:  bash smtp.sh iniciar | estado | logs -f | detener | buzon | descubrir | config
#   bash smtp.sh enviar --de zapanabrian2017@gmail.com --para buzon@lab.invalid --asunto "Prueba" --texto "Hola" [--tipo legitimo|phishing|spam]
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR 1] no se encuentra la raiz del repositorio" >&2; exit 1; }
exec bash "$RAIZ/smtp/scripts/lab/operar-smtp.sh" "$@"
