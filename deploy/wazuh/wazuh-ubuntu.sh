#!/usr/bin/env bash
# Procedimiento UNICO de Wazuh (Manager + Indexer + Dashboard, todo en uno) para Ubuntu 24.04, orientado a IncideSec en red local.
#   bash wazuh-ubuntu.sh verificar            solo lectura: recursos, puertos libres, version del asistente y SHA-256 (no instala nada)
#   bash wazuh-ubuntu.sh instalar             descarga el asistente oficial y lo ejecuta (-a) CON sudo; exige INCIDESEC_CONFIRMO_INSTALAR=si
#   bash wazuh-ubuntu.sh certificados IP      comprueba que los certificados del Indexer (9200) y de la API (55000) tengan IP como SAN (IncideSec verifica TLS)
#   bash wazuh-ubuntu.sh firewall CIDR        muestra (no aplica) las reglas ufw LAN; con INCIDESEC_CONFIRMO_FIREWALL=si las aplica. Nada hacia Internet
#   bash wazuh-ubuntu.sh estado               servicios y puertos tras instalar
# Las credenciales de admin que imprime el asistente se guardan en un gestor de secretos: NUNCA en Git, chat ni capturas.
# No toca agentes existentes (ver deploy/wazuh/README.md), DNS, router ni puertos publicos.
set -u
VERSION_ASISTENTE="${WAZUH_VERSION_ASISTENTE:-4.14}"
URL="https://packages.wazuh.com/${VERSION_ASISTENTE}/wazuh-install.sh"
PUERTOS="443 1514 1515 9200 55000"

verificar() {
  echo "== recursos"; free -h | sed -n 1,2p; df -h / | tail -1; nproc
  echo "== puertos que Wazuh necesita (deben estar libres antes de instalar)"
  ocupados=$(ss -ltn 2>/dev/null | awk '{print $4}' | grep -E ":($(echo $PUERTOS | tr ' ' '|'))$" || true)
  [ -z "$ocupados" ] && echo "libres: $PUERTOS" || echo "OCUPADOS: $ocupados"
  echo "== asistente oficial ${VERSION_ASISTENTE}"
  python3 - <<PY
import urllib.request, hashlib, sys
try:
    d = urllib.request.urlopen("$URL", timeout=30).read()
    print("tamano", len(d), "sha256", hashlib.sha256(d).hexdigest())
    print("compare ese SHA-256 con el publicado por Wazuh antes de ejecutar 'instalar'")
except Exception as e:
    print("no se pudo descargar el asistente:", type(e).__name__); sys.exit(1)
PY
}

instalar() {
  [ "${INCIDESEC_CONFIRMO_INSTALAR:-}" = "si" ] || { echo "Esto instala servicios del sistema. Revise 'verificar' y repita con INCIDESEC_CONFIRMO_INSTALAR=si"; exit 2; }
  mkdir -p "$HOME/wazuh-instalacion" && cd "$HOME/wazuh-instalacion" || exit 1
  python3 -c "import urllib.request;urllib.request.urlretrieve('$URL','wazuh-install.sh')" || exit 1
  sha256sum wazuh-install.sh
  sudo bash ./wazuh-install.sh -a 2>&1 | tee instalacion.log | sed -E 's/(password|contrase)[^ ]*[: ]+\S+/\1 ***/I'
  echo "Credenciales: busque el bloque al final de instalacion.log (permisos 600) y guardelas en un gestor; luego borre el archivo."
  chmod 600 instalacion.log
}

certificados() {
  ip="${1:?uso: certificados IP_O_NOMBRE}"
  for p in 9200 55000; do
    echo "== $ip:$p"; echo | openssl s_client -connect "$ip:$p" 2>/dev/null | openssl x509 -noout -subject -enddate -ext subjectAltName 2>&1 | head -6
  done
  echo "Si la IP/nombre no aparece en subjectAltName, regenere los certificados con ese nombre (config.yml del asistente); no desactive la verificacion TLS en IncideSec."
}

firewall() {
  cidr="${1:?uso: firewall 192.168.X.0/24}"
  reglas=(); for p in 1514 1515 55000 9200 443; do reglas+=("sudo ufw allow from $cidr to any port $p proto tcp"); done
  printf '%s\n' "${reglas[@]}"
  [ "${INCIDESEC_CONFIRMO_FIREWALL:-}" = "si" ] && for r in "${reglas[@]}"; do eval "$r"; done || echo "(no aplicado: defina INCIDESEC_CONFIRMO_FIREWALL=si para aplicarlas)"
}

estado() {
  for s in wazuh-manager wazuh-indexer wazuh-dashboard; do printf '%-18s %s\n' "$s" "$(systemctl is-active $s 2>&1)"; done
  ss -ltn | grep -E ":($(echo $PUERTOS | tr ' ' '|'))\b" || echo "sin puertos de Wazuh a la escucha"
  /var/ossec/bin/wazuh-control info 2>/dev/null | head -3 || true
}

case "${1:-}" in
  verificar) verificar ;; instalar) instalar ;; certificados) certificados "${2:-}" ;; firewall) firewall "${2:-}" ;; estado) estado ;;
  *) sed -n 2,10p "$0"; exit 2 ;;
esac
