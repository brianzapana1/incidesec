#!/usr/bin/env bash
# Procedimiento UNICO de Wazuh (Manager + Indexer + Dashboard, todo en uno) para Ubuntu 24.04, orientado a IncideSec en red local.
#   bash wazuh-ubuntu.sh verificar                 SOLO LECTURA: recursos, puertos libres, version del asistente y si su SHA-256 coincide con el aprobado (no instala)
#   bash wazuh-ubuntu.sh antes                     SOLO LECTURA: lista de comprobaciones previas a instalar; termina con 0 solo si no hay FALLA
#   bash wazuh-ubuntu.sh instalar                  descarga el asistente, EXIGE que su SHA-256 sea el aprobado y lo ejecuta (-a) con sudo; exige INCIDESEC_CONFIRMO_INSTALAR=si
#   bash wazuh-ubuntu.sh despues                   SOLO LECTURA: clasifica la instalacion (NO_INSTALADO / PARCIAL / COMPLETO) y comprueba servicios y puertos
#   bash wazuh-ubuntu.sh certificados HOST_O_IP --ca ruta/root-ca.pem [--puertos "9200 55000"] [--min-dias 30]
#                                                  verifica cadena de confianza (CA), identidad (IP/nombre) y expiracion de cada puerto; nunca desactiva la verificacion TLS
#   bash wazuh-ubuntu.sh firewall --agentes CIDR --backend IP [--dashboard CIDR] [--ssh CIDR]
#                                                  MUESTRA reglas ufw de minimo privilegio; con INCIDESEC_CONFIRMO_FIREWALL=si las aplica (nunca activa ufw)
#   bash wazuh-ubuntu.sh estado                    alias de `despues`
# Las credenciales de admin que genera el asistente quedan SOLO en archivos 600 dentro de un directorio 700; este script nunca las imprime. No van a Git, chat ni capturas.
# No toca agentes existentes (ver deploy/wazuh/README.md), DNS, router ni puertos publicos. No usa `eval`.
set -u -o pipefail
umask 077
AQUI=$(cd "$(dirname "$0")" && pwd)
VERSION_ASISTENTE="${WAZUH_VERSION_ASISTENTE:-4.14}"
APROBADO_ARCHIVO="${WAZUH_APROBADO_ARCHIVO:-$AQUI/instalador-aprobado.txt}"
PUERTOS="443 1514 1515 9200 55000"
DIR_INSTALACION="${HOME}/wazuh-instalacion"
fallas=0
fila() { printf '%-9s %-40s %s\n' "$1" "$2" "$3"; if [ "$1" = "FALLA" ]; then fallas=$((fallas+1)); fi; return 0; }

# ---------- validaciones ----------
version_valida() { [[ "$1" =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]; }
ipv4_valida() {
  local ip=$1 o IFS=.
  [[ "$ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || return 1
  for o in $ip; do [ "${#o}" -le 3 ] && [ "$((10#$o))" -le 255 ] || return 1; done
}
cidr_valido() { # IPv4/prefijo con prefijo 8..32 (rechaza 0.0.0.0/0 y prefijos de «todo Internet»)
  local ip=${1%%/*} p=${1##*/}
  [[ "$1" == */* ]] || return 1
  ipv4_valida "$ip" || return 1
  [[ "$p" =~ ^[0-9]+$ ]] && [ "$p" -ge 8 ] && [ "$p" -le 32 ]
}
URL="https://packages.wazuh.com/${VERSION_ASISTENTE}/wazuh-install.sh"   # unica fuente autorizada
descargar() { # descargar <destino>: solo la URL oficial fija; curl o wget, nunca otra fuente
  if command -v curl >/dev/null 2>&1; then curl -fsSL --proto '=https' --tlsv1.2 --max-time 120 -o "$1" "$URL"
  elif command -v wget >/dev/null 2>&1; then wget -q --https-only --timeout=120 -O "$1" "$URL"
  else echo "ni curl ni wget disponibles" >&2; return 1; fi
}
sha_de() { sha256sum "$1" | cut -d' ' -f1; }
aprobado() { # imprime el SHA-256 aprobado para VERSION_ASISTENTE o nada
  [ -r "$APROBADO_ARCHIVO" ] || return 0
  local v h; v=$(sed -n 's/^version=//p' "$APROBADO_ARCHIVO" | head -1); h=$(sed -n 's/^sha256=//p' "$APROBADO_ARCHIVO" | head -1)
  if [ "$v" = "$VERSION_ASISTENTE" ] && [[ "$h" =~ ^[0-9a-f]{64}$ ]]; then printf '%s' "$h"; fi
}

# ---------- verificar / antes ----------
recursos() {
  local kb gb disco cpu
  kb=$(awk '/MemTotal/ {print $2}' /proc/meminfo 2>/dev/null || echo 0); gb=$((kb/1024/1024))
  disco=$(df -BG --output=avail / 2>/dev/null | tail -1 | tr -dc '0-9'); cpu=$(nproc 2>/dev/null || echo 0)
  if [ "${gb:-0}" -ge 8 ]; then fila PASS "memoria" "${gb} GiB totales (minimo recomendado 8)"; else fila FALLA "memoria" "${gb} GiB totales (minimo recomendado 8)"; fi
  if [ "${disco:-0}" -ge 50 ]; then fila PASS "disco libre en /" "${disco} GiB (minimo recomendado 50)"; else fila FALLA "disco libre en /" "${disco:-0} GiB (minimo recomendado 50)"; fi
  if [ "${cpu:-0}" -ge 4 ]; then fila PASS "procesadores" "$cpu (minimo recomendado 4)"; else fila FALLA "procesadores" "$cpu (minimo recomendado 4)"; fi
}
puertos_libres() {
  local p ocupados=""
  for p in $PUERTOS; do if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE "[:.]${p}\$"; then ocupados="$ocupados $p"; fi; done
  if [ -z "$ocupados" ]; then fila PASS "puertos $PUERTOS" "libres"; else fila FALLA "puertos $PUERTOS" "OCUPADOS:$ocupados"; fi
}
instalador_vs_aprobado() { # descarga a un temporal privado, compara y borra
  local tmp ref sha
  if ! version_valida "$VERSION_ASISTENTE"; then fila FALLA "version del asistente" "no valida: $VERSION_ASISTENTE"; return 0; fi
  tmp=$(mktemp -d) || return 0
  if ! descargar "$tmp/wazuh-install.sh"; then fila FALLA "descarga del asistente $VERSION_ASISTENTE" "no se pudo descargar de $URL"; rm -rf "$tmp"; return 0; fi
  sha=$(sha_de "$tmp/wazuh-install.sh"); ref=$(aprobado)
  fila PASS "asistente $VERSION_ASISTENTE" "$(wc -c < "$tmp/wazuh-install.sh") bytes, sha256 $sha"
  if [ -z "$ref" ]; then fila MANUAL "SHA-256 aprobado" "no hay uno aprobado para la version $VERSION_ASISTENTE en $(basename "$APROBADO_ARCHIVO"); inspeccione el archivo y apruebelo por Git"
  elif [ "$ref" = "$sha" ]; then fila PASS "SHA-256 frente al aprobado" "coincide (limitacion: el aprobado se calculo localmente, no es una prueba de autenticidad independiente)"
  else fila FALLA "SHA-256 frente al aprobado" "DIFIERE del aprobado ($ref): NO instalar; inspeccione el archivo nuevo"; fi
  rm -rf "$tmp"
}
verificar() { echo "== recursos"; recursos; echo "== puertos"; puertos_libres; echo "== asistente oficial"; instalador_vs_aprobado; }
# ufw.service es de tipo oneshot: puede figurar "active" con el firewall INACTIVO (defecto observado 2026-12-03 en Ubuntu). La fuente de verdad es ENABLED de ufw.conf
# (legible sin root; ufw enable/disable lo escriben) y no hace falta sudo ni el idioma de `ufw status`. UFW_CONF permite probarlo sin firewall real.
estado_ufw() {
  local conf=${UFW_CONF:-/etc/ufw/ufw.conf} v
  if [ -r "$conf" ]; then
    v=$(sed -n 's/^ENABLED=//p' "$conf" | head -1 | tr -d ' "' | tr 'A-Z' 'a-z')
    case "$v" in yes) echo ACTIVO; return ;; no) echo INACTIVO; return ;; esac
    echo DESCONOCIDO; return
  fi
  if command -v ufw >/dev/null 2>&1 || [ -x /usr/sbin/ufw ]; then echo DESCONOCIDO; else echo AUSENTE; fi
}

# WAZUH_RAIZ (solo pruebas) antepone un prefijo a las rutas inspeccionadas y WAZUH_OMITIR_DPKG=si ignora los paquetes: la regresion no depende de que el equipo tenga Wazuh instalado.
instalacion_previa() { # imprime NINGUNA o la lista de rastros
  local r="" raiz="${WAZUH_RAIZ:-}"
  [ -d "$raiz/var/ossec" ] && r="$r /var/ossec"
  [ -d "$raiz/var/lib/wazuh-indexer" ] && r="$r /var/lib/wazuh-indexer"
  [ -d "$raiz/usr/share/wazuh-dashboard" ] && r="$r /usr/share/wazuh-dashboard"
  if [ "${WAZUH_OMITIR_DPKG:-no}" != si ] && command -v dpkg >/dev/null 2>&1 && dpkg -l 'wazuh-*' 2>/dev/null | grep -q '^ii'; then r="$r paquetes-wazuh"; fi
  printf '%s' "${r:-NINGUNA}"
}
antes() {
  echo "== comprobaciones previas (solo lectura)"
  recursos; puertos_libres
  local previa; previa=$(instalacion_previa)
  if [ "$previa" = NINGUNA ]; then fila PASS "instalacion previa" "ninguna"; else fila FALLA "instalacion previa" "rastros:$previa (no se instala encima; revise 'despues' y el procedimiento de recuperacion)"; fi
  if [ "$(id -u)" -eq 0 ]; then fila MANUAL "usuario" "ejecuta como root: use un usuario normal con sudo"; else fila PASS "usuario" "no es root"; fi
  if command -v sudo >/dev/null 2>&1; then fila PASS "sudo" "disponible (solo se usa en 'instalar' y 'firewall' confirmados)"; else fila FALLA "sudo" "no disponible"; fi
  if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE '[:.]22$'; then fila PASS "SSH local" "escucha en 22: no se toca"; else fila MANUAL "SSH local" "no escucha en 22 (otro puerto?): antes de activar ufw permita el que use"; fi
  case "$(estado_ufw)" in
    ACTIVO) fila MANUAL "ufw" "ACTIVO (ENABLED=yes): las reglas del script se aplicarian de inmediato; confirme que SSH esta permitido" ;;
    DESCONOCIDO) fila MANUAL "ufw" "estado no determinado (no se pudo leer ufw.conf): compruebelo con 'sudo ufw status verbose' antes de aplicar reglas" ;;
    *) fila MANUAL "ufw" "inactivo o no instalado: agregar reglas no filtra nada hasta activarlo; activarlo sin permitir SSH lo cortaria" ;;
  esac
  instalador_vs_aprobado
  echo; if [ "$fallas" -eq 0 ]; then echo "Sin FALLA: se puede evaluar 'instalar' (requiere su autorizacion)."; else echo "$fallas FALLA(s): NO instalar todavia."; fi
  if [ "$fallas" -eq 0 ]; then return 0; else return 1; fi
}

# ---------- instalar ----------
instalar() {
  if [ "${INCIDESEC_CONFIRMO_INSTALAR:-}" != "si" ]; then echo "Esto instala servicios del sistema. Revise 'antes' y repita con INCIDESEC_CONFIRMO_INSTALAR=si"; return 2; fi
  if ! version_valida "$VERSION_ASISTENTE"; then echo "version del asistente no valida: $VERSION_ASISTENTE"; return 2; fi
  local ref; ref=$(aprobado)
  if [ -z "$ref" ]; then echo "No hay SHA-256 aprobado para la version $VERSION_ASISTENTE en $APROBADO_ARCHIVO. No se instala un archivo no aprobado."; return 2; fi
  if ! mkdir -p "$DIR_INSTALACION"; then echo "no se pudo crear $DIR_INSTALACION"; return 1; fi
  chmod 700 "$DIR_INSTALACION"   # umask 077 ya lo crea 700; esto lo garantiza si existia
  cd "$DIR_INSTALACION" || return 1
  rm -f wazuh-install.sh
  if ! descargar wazuh-install.sh; then echo "descarga fallida desde $URL"; return 1; fi
  local sha; sha=$(sha_de wazuh-install.sh)
  if [ "$sha" != "$ref" ]; then echo "SHA-256 distinto del aprobado (obtenido $sha; aprobado $ref). NO se ejecuta."; rm -f wazuh-install.sh; return 3; fi
  chmod 500 wazuh-install.sh
  echo "SHA-256 coincide con el aprobado ($sha). Se ejecuta ESE archivo, sin volver a descargarlo."
  : > instalacion.log; chmod 600 instalacion.log
  # Sin tuberias: el codigo de salida es el del instalador, y su salida (con credenciales) solo va al log 600; no se muestra.
  sudo bash ./wazuh-install.sh -a > instalacion.log 2>&1
  local rc=$?
  chmod 600 instalacion.log wazuh-install-files.tar 2>/dev/null || true
  if [ "$rc" -ne 0 ]; then
    echo "El instalador termino con codigo $rc: instalacion NO completada. Ejecute 'despues' para clasificarla y revise el procedimiento de recuperacion."
    echo "Ultimas lineas del registro (sin lineas con credenciales):"; grep -viE 'password|contrase|user:|admin' instalacion.log | tail -15
    return "$rc"
  fi
  echo "Instalador terminado (codigo 0). Credenciales: estan en $DIR_INSTALACION/instalacion.log y wazuh-install-files.tar (600). Guardelas en un gestor y borre el log; no las copie al chat."
  return 0
}

# ---------- despues / estado ----------
despues() {
  echo "== clasificacion de la instalacion (solo lectura)"
  local s activos=0 total=0 previa rc
  previa=$(instalacion_previa)
  for s in wazuh-manager wazuh-indexer wazuh-dashboard; do
    total=$((total+1))
    if systemctl is-active --quiet "$s" 2>/dev/null; then activos=$((activos+1)); fila PASS "$s" "activo"; else fila MANUAL "$s" "no activo"; fi
  done
  for p in $PUERTOS; do
    if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE "[:.]${p}\$"; then fila PASS "puerto $p" "a la escucha"; else fila MANUAL "puerto $p" "sin escucha"; fi
  done
  if [ "$previa" = NINGUNA ] && [ "$activos" -eq 0 ]; then echo "ESTADO: NO_INSTALADO"; rc=0
  elif [ "$activos" -eq "$total" ]; then echo "ESTADO: COMPLETO (tres servicios activos; verifique ademas certificados y agentes)"; rc=0
  else echo "ESTADO: PARCIAL (rastros:$previa; servicios activos $activos de $total). No reinstale encima: vea 'Recuperacion' en deploy/wazuh/README.md"; rc=1; fi
  return $rc
}

# ---------- certificados ----------
certificados() {
  local host="${1:-}" ca="" puertos="9200 55000" mindias=30 p out rc
  [ -n "$host" ] || { echo "uso: certificados HOST_O_IP --ca root-ca.pem [--puertos \"9200 55000\"] [--min-dias 30]"; return 2; }
  shift
  while [ $# -gt 0 ]; do case "$1" in --ca) ca=${2:-}; shift 2;; --puertos) puertos=${2:-}; shift 2;; --min-dias) mindias=${2:-30}; shift 2;; *) echo "opcion desconocida: $1"; return 2;; esac; done
  [[ "$mindias" =~ ^[0-9]+$ ]] || { echo "--min-dias debe ser entero"; return 2; }
  if [ -z "$ca" ] || [ ! -r "$ca" ]; then echo "Falta --ca con el root-ca.pem del asistente (esta dentro de wazuh-install-files.tar). Sin CA la cadena no se puede verificar y NO se declara PASS."; return 2; fi
  local flag=-verify_hostname; if ipv4_valida "$host"; then flag=-verify_ip; fi
  for p in $puertos; do
    [[ "$p" =~ ^[0-9]+$ ]] || { fila FALLA "puerto $p" "no valido"; continue; }
    out=$(echo | openssl s_client -connect "$host:$p" -CAfile "$ca" -verify_return_error "$flag" "$host" 2>&1); rc=$?
    if printf '%s' "$out" | grep -q 'Verify return code: 0 (ok)' && [ "$rc" -eq 0 ]; then fila PASS "$host:$p cadena e identidad" "confiable con la CA indicada y valida para $host"
    else fila FALLA "$host:$p cadena o identidad" "$(printf '%s' "$out" | grep -E 'Verify return code|verify error|Verification' | head -2 | tr '\n' ' ')"; fi
    local pem; pem=$(echo | openssl s_client -connect "$host:$p" -CAfile "$ca" 2>/dev/null | openssl x509 2>/dev/null)
    if [ -z "$pem" ]; then fila FALLA "$host:$p certificado" "no se pudo leer"; continue; fi
    fila PASS "$host:$p datos" "$(printf '%s' "$pem" | openssl x509 -noout -subject -issuer -enddate 2>/dev/null | tr '\n' ' ')"
    if printf '%s' "$pem" | openssl x509 -noout -checkend $((mindias*86400)) >/dev/null 2>&1; then fila PASS "$host:$p expiracion" "vigente al menos $mindias dias"; else fila FALLA "$host:$p expiracion" "vence o vencio en menos de $mindias dias"; fi
  done
  if [ "$fallas" -eq 0 ]; then return 0; else return 1; fi
}

# ---------- firewall ----------
firewall() {
  local agentes="" backend="" dash="" ssh="" r
  while [ $# -gt 0 ]; do case "$1" in --agentes) agentes=${2:-}; shift 2;; --backend) backend=${2:-}; shift 2;; --dashboard) dash=${2:-}; shift 2;; --ssh) ssh=${2:-}; shift 2;; *) echo "opcion desconocida: $1"; return 2;; esac; done
  [ -n "$agentes" ] && [ -n "$backend" ] || { echo "uso: firewall --agentes 192.168.X.0/24 --backend 192.168.X.Y [--dashboard CIDR_ADMIN] [--ssh CIDR]"; return 2; }
  cidr_valido "$agentes" || { echo "--agentes no es un CIDR IPv4 valido (prefijo 8-32; no se acepta 0.0.0.0/0): $agentes"; return 2; }
  ipv4_valida "$backend" || { echo "--backend no es una IPv4 valida: $backend"; return 2; }
  [ -z "$dash" ] || cidr_valido "$dash" || { echo "--dashboard no es un CIDR valido: $dash"; return 2; }
  [ -z "$ssh" ] || cidr_valido "$ssh" || { echo "--ssh no es un CIDR valido: $ssh"; return 2; }
  # Minimo privilegio: agentes -> 1514/1515; backend IncideSec -> Indexer 9200 y API 55000; dashboard 443 solo para administracion. La comunicacion interna del
  # Indexer (9300) y el Dashboard -> API/Indexer son locales (127.0.0.1): no necesitan regla.
  local -a reglas=()
  [ -z "$ssh" ] || reglas+=("allow from $ssh to any port 22 proto tcp")
  reglas+=("allow from $agentes to any port 1514 proto tcp" "allow from $agentes to any port 1515 proto tcp")
  reglas+=("allow from $backend to any port 9200 proto tcp" "allow from $backend to any port 55000 proto tcp")
  [ -z "$dash" ] || reglas+=("allow from $dash to any port 443 proto tcp")
  echo "== reglas propuestas (ufw)"; for r in "${reglas[@]}"; do echo "sudo ufw $r"; done
  case "$(estado_ufw)" in
    ACTIVO) echo "AVISO: ufw esta ACTIVO: estas reglas surten efecto al aplicarlas." ;;
    DESCONOCIDO) echo "AVISO: no se pudo determinar si ufw esta activo; compruebelo con 'sudo ufw status verbose'." ;;
    *) echo "AVISO: ufw esta inactivo o ausente: agregar reglas no filtra nada hasta activarlo (el script nunca lo activa)." ;;
  esac
  if [ -z "$ssh" ]; then echo "AVISO: no indico --ssh; si va a activar ufw, permita su SSH primero."; fi
  if [ "${INCIDESEC_CONFIRMO_FIREWALL:-}" != "si" ]; then echo "(no aplicado: defina INCIDESEC_CONFIRMO_FIREWALL=si para aplicarlas)"; return 0; fi
  local -a partes
  for r in "${reglas[@]}"; do read -r -a partes <<< "$r"; sudo ufw "${partes[@]}" || { echo "fallo al aplicar: $r"; return 1; }; done
  echo "reglas aplicadas (ufw no se activo)."
}

caso="${1:-}"; [ $# -gt 0 ] && shift
case "$caso" in
  verificar) verificar; if [ "$fallas" -eq 0 ]; then exit 0; else exit 1; fi ;;
  antes) antes; exit $? ;;
  instalar) instalar; exit $? ;;
  despues|estado) despues; exit $? ;;
  certificados) certificados "$@"; exit $? ;;
  firewall) firewall "$@"; exit $? ;;
  *) sed -n 2,16p "$0"; exit 2 ;;
esac
