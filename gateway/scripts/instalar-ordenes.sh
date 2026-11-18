#!/usr/bin/env bash
# Instalacion INICIAL (una sola vez) del servicio de ORDENES del gateway: liberar o retener UN mensaje autorizado por IncideSec y devolver el
# resultado REAL de Postfix, y atender las consultas de contenido de un retenido (solo lectura).
# Uso (en la VM, DESPUES de instalar-politicas.sh e instalar-ingesta.sh):  sudo bash instalar-ordenes.sh [/ruta/del/paquete/incidesec_adaptador.py]
#
# ESTE SCRIPT NO ACTIVA EL SERVICIO. Instala y comprueba; el temporizador queda DESHABILITADO. Activar es un acto aparte y deliberado (ver el final):
# desde ese momento el servicio tira y EJECUTA las ordenes APROBADAS pendientes de esta fuente (p. ej. la liberacion aprobada de un HOLD real).
#
# Que instala:
#  - /usr/local/sbin/incidesec-postsuper  (root, 0755): unica forma de `postsuper -H|-h <cola>`; valida la cola; un solo mensaje por llamada.
#  - /usr/local/sbin/incidesec-postcat    (root, 0755): unica forma de `postcat -q <cola>` (solo lectura, salida acotada a 2 MiB).
#  - /etc/sudoers.d/incidesec-ordenes     : el usuario `incidesec-adaptador` puede ejecutar SOLO esos dos archivos como root (nunca postsuper/postcat directos).
#  - incidesec-ordenes.service + .timer   : una vuelta cada 10 s, un solo proceso a la vez (cerrojo), usuario sin shell, sistema de archivos de solo
#                                           lectura salvo el spool propio y la cola de Postfix, clave ORDENES desde /etc/incidesec-adaptador.env.
# No instala paquetes. No lee ni imprime secretos: comprueba POR NOMBRE que el entorno define INCIDESEC_CLAVE_ORDENES. No libera, no retiene y no toca
# ningun mensaje (las verificaciones usan colas invalidas a proposito). Idempotente. Reversa al final del archivo.
set -euo pipefail

AQUI="$(cd "$(dirname "$0")" && pwd)"
USUARIO=incidesec-adaptador
ENTORNO=/etc/incidesec-adaptador.env
ADAPTADOR=/opt/incidesec-adaptador/incidesec_adaptador.py
SPOOL=/var/spool/incidesec-adaptador
COLA_POSTFIX=/var/spool/postfix
FECHA=$(date +%F-%H%M)

fallo() { echo "ERROR: $*" >&2; exit 1; }
[ "$(id -u)" -eq 0 ] || fallo "ejecute con sudo"
id "$USUARIO" >/dev/null 2>&1 || fallo "no existe $USUARIO: ejecute antes instalar-politicas.sh"
[ -d "$SPOOL" ] || fallo "falta $SPOOL: ejecute antes instalar-politicas.sh"
command -v postqueue >/dev/null && [ -x /usr/sbin/postsuper ] && [ -x /usr/sbin/postcat ] || fallo "no se encuentran postqueue, postsuper o postcat (¿esta instalado Postfix?)"
for w in incidesec-postsuper incidesec-postcat; do [ -f "$AQUI/$w" ] || fallo "falta $AQUI/$w: use el paquete completo (empaquetar-pruebas-linux.ps1)"; done

echo "1/7 Adaptador"
if [ $# -ge 1 ]; then
  [ -f "$1" ] || fallo "no existe $1"
  if ! cmp -s "$1" "$ADAPTADOR"; then
    cp -a "$ADAPTADOR" "$ADAPTADOR.$FECHA.previo" 2>/dev/null || true
    install -o root -g root -m 0644 "$1" "$ADAPTADOR"
    echo "   adaptador actualizado desde $1"
  fi
fi
grep -q "def ejecutar_contenido" "$ADAPTADOR" && grep -q "def ejecutar_ordenes" "$ADAPTADOR" \
  || fallo "$ADAPTADOR es una version antigua: vuelva a ejecutar  sudo bash $0 /ruta/al/paquete/incidesec_adaptador.py"
python3 -I -m py_compile "$ADAPTADOR" || fallo "el adaptador no compila"
echo "   adaptador instalado: sha256=$(sha256sum "$ADAPTADOR" | cut -d' ' -f1)"

echo "2/7 Entorno (solo nombres de variables)"
[ -f "$ENTORNO" ] || fallo "falta $ENTORNO"
for v in INCIDESEC_URL INCIDESEC_CLAVE_ORDENES INCIDESEC_CF_ACCESS_CLIENT_ID INCIDESEC_CF_ACCESS_CLIENT_SECRET; do
  grep -qE "^${v}=.+" "$ENTORNO" || fallo "falta $v en $ENTORNO (la clave ORDENES se genera en React: Fuentes > Claves del gateway; peguela con read -rs, nunca en el chat)"
done

echo "3/7 Envoltorios privilegiados (propiedad de root; el servicio no puede modificarlos)"
for w in incidesec-postsuper incidesec-postcat; do
  [ -f "/usr/local/sbin/$w" ] && cp -a "/usr/local/sbin/$w" "/usr/local/sbin/$w.$FECHA.previo"
  install -o root -g root -m 0755 "$AQUI/$w" "/usr/local/sbin/$w"
  cmp -s "$AQUI/$w" "/usr/local/sbin/$w" || fallo "$w no se copio igual"
  echo "   /usr/local/sbin/$w sha256=$(sha256sum "/usr/local/sbin/$w" | cut -d' ' -f1)"
done

echo "4/7 sudoers (archivo propio; no toca el de politicas)"
TMP=$(mktemp); trap 'rm -f "$TMP"' EXIT
printf '%s ALL=(root) NOPASSWD: /usr/local/sbin/incidesec-postsuper, /usr/local/sbin/incidesec-postcat\n' "$USUARIO" > "$TMP"
visudo -cf "$TMP" >/dev/null || fallo "sudoers invalido"
install -o root -g root -m 0440 "$TMP" /etc/sudoers.d/incidesec-ordenes

echo "5/7 Unidades systemd (el temporizador NO se habilita)"
# Sin NoNewPrivileges: sudo necesita elevar a root SOLO para los dos envoltorios. ReadWritePaths incluye la cola de Postfix porque postsuper la modifica.
cat > /etc/systemd/system/incidesec-ordenes.service <<EOF
[Unit]
Description=IncideSec ordenes: ejecutar las ordenes autorizadas de liberar o retener y atender consultas de contenido (una vuelta)
After=network-online.target postfix.service
Wants=network-online.target

[Service]
Type=oneshot
User=$USUARIO
Group=$USUARIO
EnvironmentFile=$ENTORNO
ExecStart=/usr/bin/python3 -I $ADAPTADOR ordenes
TimeoutStartSec=120
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ProtectKernelTunables=true
ProtectControlGroups=true
ReadWritePaths=$SPOOL $COLA_POSTFIX
UMask=0077
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
EOF
cat > /etc/systemd/system/incidesec-ordenes.timer <<'EOF'
[Unit]
Description=IncideSec ordenes: una vuelta cada 10 s

[Timer]
OnBootSec=30s
# se mide desde que TERMINA la vuelta anterior: nunca hay dos a la vez
OnUnitInactiveSec=10s
AccuracySec=1s

[Install]
WantedBy=timers.target
EOF
systemctl daemon-reload
systemd-analyze verify /etc/systemd/system/incidesec-ordenes.service /etc/systemd/system/incidesec-ordenes.timer 2>&1 | sed 's/^/   /' || true

echo "6/7 Verificaciones SIN efecto (colas invalidas a proposito: ninguna toca un mensaje)"
ok=1
rc() { set +e; "$@" >/dev/null 2>&1; local r=$?; set -e; echo "$r"; }
[ "$(rc runuser -u "$USUARIO" -- sudo -n /usr/local/sbin/incidesec-postsuper liberar ALL)" = 65 ] || { echo "   FALLO: postsuper debia rechazar la cola ALL (65)"; ok=0; }
[ "$(rc runuser -u "$USUARIO" -- sudo -n /usr/local/sbin/incidesec-postsuper retener abc)" = 65 ] || { echo "   FALLO: postsuper debia rechazar una cola corta (65)"; ok=0; }
[ "$(rc runuser -u "$USUARIO" -- sudo -n /usr/local/sbin/incidesec-postsuper borrar ABCDEF1234)" = 64 ] || { echo "   FALLO: postsuper debia rechazar una accion desconocida (64)"; ok=0; }
[ "$(rc runuser -u "$USUARIO" -- sudo -n /usr/local/sbin/incidesec-postcat '../etc/passwd')" = 65 ] || { echo "   FALLO: postcat debia rechazar una ruta (65)"; ok=0; }
[ "$(rc runuser -u "$USUARIO" -- sudo -n /usr/sbin/postsuper -H ALL)" != 0 ] || { echo "   FALLO: el usuario NO debe poder ejecutar postsuper directamente"; ok=0; }
[ "$(rc runuser -u "$USUARIO" -- sudo -n /usr/sbin/postcat -q ABCDEF1234)" != 0 ] || { echo "   FALLO: el usuario NO debe poder ejecutar postcat directamente"; ok=0; }
[ "$(rc runuser -u "$USUARIO" -- postqueue -j)" = 0 ] || { echo "   FALLO: el usuario no puede consultar la cola (postqueue -j)"; ok=0; }
# la cola de Postfix debe ser ESCRIBIBLE dentro del entorno restringido de la unidad (si no, postsuper fallaria y la orden se marcaria FALLIDA)
[ "$(rc systemd-run --quiet --wait --pipe -p ProtectSystem=strict -p "ReadWritePaths=$COLA_POSTFIX" test -w "$COLA_POSTFIX/hold")" = 0 ] \
  || { echo "   FALLO: $COLA_POSTFIX/hold no es escribible bajo ProtectSystem=strict"; ok=0; }
[ "$ok" = 1 ] || fallo "alguna verificacion fallo: NO active el servicio hasta corregirla"
echo "   todas correctas"

echo "7/7 Estado"
echo "incidesec-ordenes.timer: habilitado=$(systemctl is-enabled incidesec-ordenes.timer 2>/dev/null || true) activo=$(systemctl is-active incidesec-ordenes.timer 2>/dev/null || true)  (debe seguir deshabilitado)"
cat <<FIN

INSTALADO, NO ACTIVADO. Para activar (acto deliberado: ejecutara las ordenes APROBADAS pendientes de esta fuente, p. ej. liberar un HOLD real):
  1. En React, Correo retenido: compruebe que SOLO estan aprobadas las ordenes que quiere ejecutar. Las demas retenciones no se tocan.
  2. sudo bash activar-ordenes.sh --intervalo 5        # habilita el temporizador DE FORMA PERMANENTE (equivale a: sudo systemctl enable --now incidesec-ordenes.timer)
  3. journalctl -u incidesec-ordenes.service -n 5 --no-pager      # cada vuelta imprime un JSON; "error": null = correcto
  4. En React el estado avanza solo: Ejecutando -> Liberado de HOLD -> Entregado (o Diferido / Entrega fallida segun Postfix).
Para detener: sudo systemctl disable --now incidesec-ordenes.timer
FIN

# REVERSA (no borra ordenes ni auditoria en IncideSec; una orden ya ejecutada no se deshace):
#   sudo systemctl disable --now incidesec-ordenes.timer incidesec-ordenes.service
#   sudo rm /etc/systemd/system/incidesec-ordenes.{service,timer} /etc/sudoers.d/incidesec-ordenes /usr/local/sbin/incidesec-postsuper /usr/local/sbin/incidesec-postcat
#   sudo systemctl daemon-reload
