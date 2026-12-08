#!/usr/bin/env bash
# ESCENARIO 2 (Azure/Mayecy), servidor Ubuntu PROPIO de Mayecy: prepara SU SMTP Java, SU Maildir y SU Dovecot con TRES buzones independientes (admin, ventas, soporte).
# NO crea recursos en Azure, no modifica DNS/MX/NSG/firewall, no abre puertos publicos, no comparte cola ni buzones con Laboratorio A. Un unico backend de negocio (el central).
#   bash preparar-mayecy.sh [--dominio mayecy.test] [--ver]       --ver = SOLO muestra lo que haria (por defecto), sin cambiar nada.  Para ejecutar: --aplicar
# Dominio por defecto: mayecy.com (confirmado por el propietario). Para ensayos sin dominio publico: --dominio mayecy.test.
set -u
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR] raiz del repositorio" >&2; exit 1; }
DOM="mayecy.com"; APLICAR=0   # dominio publico DEFINITIVO confirmado por el propietario (2026-12-08); --dominio mayecy.test para ensayos privados
while [ $# -gt 0 ]; do case "$1" in --dominio) DOM="${2:-}"; shift 2;; --aplicar) APLICAR=1; shift;; --ver) APLICAR=0; shift;; *) echo "opcion desconocida: $1" >&2; exit 2;; esac; done
[[ "$DOM" =~ ^[a-z0-9.-]+\.(test|invalid|example|com)$ ]] || { echo "dominio no valido: $DOM" >&2; exit 2; }
[ "$DOM" = "laboratorio-a.test" ] && { echo "Ese es el dominio de Laboratorio A: Mayecy usa el suyo." >&2; exit 2; }
[[ "$DOM" == *.com ]] && echo "AVISO: $DOM es publico: este script NO toca DNS/MX. La recepcion real se monta con LEEME_MAYECY_PUBLICO.md (VM con usuario incidesec-smtp); este script es una ayuda para ensayos en un Ubuntu comun."
BASE="${INCIDESEC_LAB_DIR:-$HOME/incidesec-mayecy}"          # datos PROPIOS: cola/, buzones/, logs/ (distintos de ~/incidesec-lab del laboratorio)
CUENTAS="admin@$DOM ventas@$DOM soporte@$DOM"
DEST=$(echo $CUENTAS | tr ' ' ',')
export INCIDESEC_LAB_DIR="$BASE/smtp" INCIDESEC_DEMO_DIR="$HOME/.config/incidesec/demo-correo-mayecy" INCIDESEC_DEMO_DOMINIO="$DOM" INCIDESEC_DEMO_CUENTAS="$CUENTAS"
export INCIDESEC_SMTP_DESTINATARIOS="$DEST" INCIDESEC_CRED_DIR="$HOME/.config/incidesec/smtp-mayecy"
echo "Dominio ........: $DOM"; echo "Buzones ........: $CUENTAS"; echo "Datos propios ..: $INCIDESEC_LAB_DIR  (cola durable + Maildir)"; echo "Claves propias .: $INCIDESEC_CRED_DIR (0700; una API key POR ORGANIZACION, creada en IncideSec, nunca la de Laboratorio A)"
echo "Backend central : INCIDESEC_F8_URL=${INCIDESEC_F8_URL:-http://127.0.0.1:18080/api/ingesta/correo}  (en Azure: la API HTTPS protegida del backend central; ver config-azure.env.ejemplo)"
if [ "$APLICAR" -ne 1 ]; then echo; echo "(--ver) No se cambio nada. Para aplicar:  bash $0 --dominio $DOM --aplicar"; exit 0; fi
[ "$(id -u)" -ne 0 ] || { echo "No ejecute como root." >&2; exit 2; }
umask 077; mkdir -p "$INCIDESEC_LAB_DIR" "$INCIDESEC_CRED_DIR" "$INCIDESEC_DEMO_DIR"; chmod 700 "$INCIDESEC_CRED_DIR" "$INCIDESEC_DEMO_DIR"
echo "== Cuentas IMAP independientes (contrasena aleatoria por buzon en $INCIDESEC_DEMO_DIR/contrasenas.txt, 0600; NUNCA se imprimen)"
bash "$RAIZ/escenarios/01-local/ubuntu/demo-correo/demo-correo.sh" usuarios && bash "$RAIZ/escenarios/01-local/ubuntu/demo-correo/demo-correo.sh" configurar
echo; echo "Siguiente (a mano, con SUS claves): 1) en IncideSec cree la organizacion y su fuente CORREO/gateway con claves INGESTA y ORDENES propias; 2) guardelas en $INCIDESEC_CRED_DIR (0600);"
echo "3) INCIDESEC_SMTP_PUERTO=<puerto> bash $RAIZ/escenarios/02-azure/servidor/smtp.sh iniciar ;  4) INCIDESEC_DEMO_DIR=... bash demo-correo.sh iniciar (IMAP solo 127.0.0.1; acceso por tunel SSH, nunca publicado)."
