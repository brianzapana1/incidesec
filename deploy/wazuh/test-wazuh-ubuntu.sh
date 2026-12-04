#!/usr/bin/env bash
# Regresion de wazuh-ubuntu.sh SIN sudo real, SIN instalador oficial y SIN firewall: curl, sudo, ss y systemctl son falsos (delante del PATH); los certificados
# son de un servidor `openssl s_server` temporal en 127.0.0.1. Codigo 0 = todo pasa.   bash deploy/wazuh/test-wazuh-ubuntu.sh
set -u
AQUI=$(cd "$(dirname "$0")" && pwd); S="$AQUI/wazuh-ubuntu.sh"
D=$(mktemp -d); SRV=""; trap 'kill $SRV 2>/dev/null; rm -rf "$D"' EXIT
mkdir -p "$D/bin" "$D/home"
export FAKE_DIR=$D HOME="$D/home" MSYS_NO_PATHCONV=1
PERMISOS=si; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) PERMISOS=no; echo "(Windows: los permisos POSIX no se pueden comprobar aqui; se omiten. En Ubuntu si)";; esac
cat > "$D/bin/curl" <<'X'
#!/usr/bin/env bash
echo "curl $*" >> "$FAKE_DIR/curl.log"
while [ $# -gt 0 ]; do if [ "$1" = "-o" ]; then cp "$FAKE_DIR/instalador.sh" "$2"; exit 0; fi; shift; done
exit 1
X
cat > "$D/bin/sudo" <<'X'
#!/usr/bin/env bash
echo "sudo $*" >> "$FAKE_DIR/sudo.log"
if [ "${1:-}" = "bash" ]; then echo "INFO: instalando"; echo "admin password: SECRETO123"; : > wazuh-install-files.tar; exit "${FAKE_SUDO_RC:-0}"; fi
exit 0
X
cat > "$D/bin/ss" <<'X'
#!/usr/bin/env bash
:
X
cat > "$D/bin/systemctl" <<'X'
#!/usr/bin/env bash
for a in "$@"; do s=$a; done
case " ${FAKE_ACTIVOS:-} " in *" $s "*) exit 0;; esac
exit 3
X
chmod +x "$D/bin/"*
export PATH="$D/bin:$PATH"
# La deteccion de instalacion previa mira rutas reales y paquetes: se aisla para que el resultado no dependa de si este equipo YA tiene Wazuh (fallo 47/1 en Ubuntu tras instalar).
mkdir -p "$D/raiz-vacia"; export WAZUH_RAIZ="$D/raiz-vacia" WAZUH_OMITIR_DPKG=si
instalador() { printf '#!/bin/sh\necho %s\n' "$1" > "$D/instalador.sh"; }
instalador falso; SHA=$(sha256sum "$D/instalador.sh" | cut -d' ' -f1)
printf 'version=4.14\nsha256=%s\n' "$SHA" > "$D/aprobado.txt"; export WAZUH_APROBADO_ARCHIVO="$D/aprobado.txt"
ok=0; mal=0
v() { if [ "$2" = "$3" ]; then ok=$((ok+1)); else mal=$((mal+1)); echo "  FALLO: $1 (esperado '$3', obtenido '$2')"; fi; }
limpiar() { : > "$D/curl.log"; : > "$D/sudo.log"; rm -rf "$D/home/wazuh-instalacion"; }
n() { wc -l < "$1" | tr -d ' '; }

echo "== instalar: confirmacion, version, aprobado, hash"
limpiar; bash "$S" instalar >/dev/null 2>&1; v "sin confirmacion: codigo" "$?" 2
v "sin confirmacion: sin descarga ni sudo" "$(n "$D/curl.log")$(n "$D/sudo.log")" "00"
limpiar; INCIDESEC_CONFIRMO_INSTALAR=si WAZUH_VERSION_ASISTENTE='4.14;touch x' bash "$S" instalar >/dev/null 2>&1; v "version invalida" "$?" 2
v "version invalida: sin descarga" "$(n "$D/curl.log")" "0"
limpiar; INCIDESEC_CONFIRMO_INSTALAR=si WAZUH_APROBADO_ARCHIVO="$D/no-existe" bash "$S" instalar >/dev/null 2>&1; v "sin aprobado" "$?" 2
v "sin aprobado: sin sudo" "$(n "$D/sudo.log")" "0"
limpiar; instalador otro; INCIDESEC_CONFIRMO_INSTALAR=si bash "$S" instalar >/dev/null 2>&1; v "hash distinto" "$?" 3
v "hash distinto: no se ejecuta" "$(n "$D/sudo.log")" "0"
v "hash distinto: archivo borrado" "$([ -e "$D/home/wazuh-instalacion/wazuh-install.sh" ] && echo existe || echo borrado)" borrado
instalador falso

echo "== instalar: exito, secretos y permisos"
limpiar; SAL=$(INCIDESEC_CONFIRMO_INSTALAR=si bash "$S" instalar 2>&1); v "exito: codigo" "$?" 0
v "sudo ejecuto el archivo verificado" "$(grep -c '^sudo bash ./wazuh-install.sh -a$' "$D/sudo.log")" 1
v "credencial no se imprime" "$(printf '%s' "$SAL" | grep -c SECRETO123)" 0
v "credencial si esta en el log" "$(grep -c SECRETO123 "$D/home/wazuh-instalacion/instalacion.log")" 1
if [ "$PERMISOS" = si ]; then
  v "permisos directorio" "$(stat -c %a "$D/home/wazuh-instalacion")" 700
  v "permisos log" "$(stat -c %a "$D/home/wazuh-instalacion/instalacion.log")" 600
  v "permisos tar" "$(stat -c %a "$D/home/wazuh-instalacion/wazuh-install-files.tar")" 600
fi

echo "== instalar: el fallo del instalador NO se oculta"
limpiar; SAL=$(FAKE_SUDO_RC=7 INCIDESEC_CONFIRMO_INSTALAR=si bash "$S" instalar 2>&1); v "codigo propagado" "$?" 7
v "mensaje de fallo" "$(printf '%s' "$SAL" | grep -c 'codigo 7')" 1
v "credencial no se imprime al fallar" "$(printf '%s' "$SAL" | grep -c SECRETO123)" 0

echo "== firewall: validacion, minimo privilegio, sin eval"
limpiar
for malo in "192.168.1.0/33" "0.0.0.0/0" "abc" "192.168.1.0/24;touch $D/pwn" "\$(touch $D/pwn)/24" "300.1.1.1/24" "192.168.1.0"; do
  bash "$S" firewall --agentes "$malo" --backend 192.168.18.10 >/dev/null 2>&1; v "agentes invalido '$malo'" "$?" 2
done
bash "$S" firewall --agentes 192.168.18.0/24 --backend "1.2.3.4;ls" >/dev/null 2>&1; v "backend invalido" "$?" 2
v "sin archivo creado por inyeccion" "$([ -e "$D/pwn" ] && echo creado || echo no)" no
SAL=$(bash "$S" firewall --agentes 192.168.18.0/24 --backend 192.168.18.10 --dashboard 192.168.18.20/32 --ssh 192.168.18.0/24 2>&1); v "valido sin confirmar: codigo" "$?" 0
v "reglas propuestas" "$(printf '%s' "$SAL" | grep -c "^sudo ufw allow")" 6
v "9200 solo backend" "$(printf '%s' "$SAL" | grep -c 'from 192.168.18.10 to any port 9200')" 1
v "9200 no abierto a la LAN" "$(printf '%s' "$SAL" | grep -c 'from 192.168.18.0/24 to any port 9200')" 0
v "no aplica sin confirmacion" "$(n "$D/sudo.log")" 0
v "nunca ufw enable" "$(printf '%s' "$SAL" | grep -c '^sudo ufw enable')" 0
INCIDESEC_CONFIRMO_FIREWALL=si bash "$S" firewall --agentes 192.168.18.0/24 --backend 192.168.18.10 --ssh 192.168.18.0/24 >/dev/null 2>&1
v "con confirmacion aplica" "$(grep -c '^sudo ufw allow from' "$D/sudo.log")" 5
v "sin enable" "$(grep -c enable "$D/sudo.log")" 0

echo "== ufw: ufw.service 'active' (oneshot) NO significa firewall activo (defecto 2026-12-03)"
printf 'ENABLED=no
' > "$D/ufw-no.conf"; printf 'ENABLED=yes
' > "$D/ufw-si.conf"; printf '# sin bandera
' > "$D/ufw-raro.conf"
ufw_fila() { FAKE_ACTIVOS="$1" UFW_CONF="$2" bash "$S" antes 2>&1 | grep -E "^(MANUAL|PASS|FALLA) +ufw +" | head -1; }
SAL=$(ufw_fila ufw "$D/ufw-no.conf"); v "servicio activo + ENABLED=no: inactivo" "$(printf '%s' "$SAL" | grep -c 'inactivo o no instalado')" 1
v "servicio activo + ENABLED=no: no dice ACTIVO" "$(printf '%s' "$SAL" | grep -c 'ACTIVO')" 0
SAL=$(ufw_fila "" "$D/ufw-si.conf"); v "ENABLED=yes: ACTIVO aunque systemctl no lo vea" "$(printf '%s' "$SAL" | grep -c 'ACTIVO (ENABLED=yes)')" 1
SAL=$(ufw_fila ufw "$D/ufw-raro.conf"); v "sin bandera: estado no determinado" "$(printf '%s' "$SAL" | grep -c 'no determinado')" 1
SAL=$(UFW_CONF="$D/ufw-no.conf" bash "$S" firewall --agentes 192.168.18.0/24 --backend 192.168.18.10 2>&1); v "firewall con ENABLED=no avisa inactivo" "$(printf '%s' "$SAL" | grep -c 'ufw esta inactivo o ausente')" 1
SAL=$(UFW_CONF="$D/ufw-si.conf" bash "$S" firewall --agentes 192.168.18.0/24 --backend 192.168.18.10 2>&1); v "firewall con ENABLED=yes avisa activo" "$(printf '%s' "$SAL" | grep -c 'ufw esta ACTIVO')" 1
echo "== instalacion previa: se detecta con rastros y no con una raiz vacia (aislamiento)"
SAL=$(bash "$S" antes 2>&1); v "raiz vacia: sin rastros" "$(printf '%s' "$SAL" | grep -c 'PASS .*instalacion previa')" 1
mkdir -p "$D/raiz-con/var/ossec"; SAL=$(WAZUH_RAIZ="$D/raiz-con" bash "$S" antes 2>&1); v "con /var/ossec: FALLA" "$(printf '%s' "$SAL" | grep -c 'FALLA .*instalacion previa')" 1
echo "== verificar frente al aprobado"
instalador falso; SAL=$(bash "$S" verificar 2>&1); v "coincide" "$(printf '%s' "$SAL" | grep -c 'PASS .*frente al aprobado')" 1
instalador cambiado; SAL=$(bash "$S" verificar 2>&1); v "difiere: FALLA" "$(printf '%s' "$SAL" | grep -c 'FALLA .*frente al aprobado')" 1

echo "== despues: clasificacion"
bash "$S" despues >/dev/null 2>&1; v "ninguno activo (equipo sin Wazuh)" "$?" 0
SAL=$(FAKE_ACTIVOS="wazuh-manager" bash "$S" despues 2>&1); v "parcial: codigo" "$?" 1
v "parcial: texto" "$(printf '%s' "$SAL" | grep -c 'ESTADO: PARCIAL')" 1
SAL=$(FAKE_ACTIVOS="wazuh-manager wazuh-indexer wazuh-dashboard" bash "$S" despues 2>&1); v "completo: codigo" "$?" 0
v "completo: texto" "$(printf '%s' "$SAL" | grep -c 'ESTADO: COMPLETO')" 1

echo "== certificados: cadena, identidad y expiracion con una CA temporal"
if command -v openssl >/dev/null 2>&1; then
  cd "$D" || exit 1
  openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -days 90 -subj "/CN=ca-prueba" >/dev/null 2>&1
  openssl req -x509 -newkey rsa:2048 -nodes -keyout otra.key -out otra.pem -days 90 -subj "/CN=otra-ca" >/dev/null 2>&1
  openssl req -newkey rsa:2048 -nodes -keyout srv.key -out srv.csr -subj "/CN=srv" >/dev/null 2>&1
  printf 'subjectAltName=IP:127.0.0.1\n' > ext.cnf
  openssl x509 -req -in srv.csr -CA ca.pem -CAkey ca.key -CAcreateserial -out srv.pem -days 90 -extfile ext.cnf >/dev/null 2>&1
  openssl s_server -accept 19443 -cert srv.pem -key srv.key -www >/dev/null 2>&1 &
  SRV=$!
  sleep 2
  bash "$S" certificados 127.0.0.1 --ca ca.pem --puertos 19443 >/dev/null 2>&1; v "CA correcta" "$?" 0
  bash "$S" certificados 127.0.0.1 --ca otra.pem --puertos 19443 >/dev/null 2>&1; v "CA equivocada: FALLA" "$?" 1
  bash "$S" certificados 127.0.0.2 --ca ca.pem --puertos 19443 >/dev/null 2>&1; v "identidad distinta (IP fuera del SAN)" "$?" 1
  bash "$S" certificados 127.0.0.1 --ca ca.pem --puertos 19443 --min-dias 99999 >/dev/null 2>&1; v "expira antes del minimo exigido" "$?" 1
  bash "$S" certificados 127.0.0.1 --puertos 19443 >/dev/null 2>&1; v "sin --ca no hay PASS" "$?" 2
else echo "  (openssl no disponible: omitido)"; fi
echo; echo "Resultado: $ok correctas, $mal con fallo"
[ "$mal" -eq 0 ]
