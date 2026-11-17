#!/usr/bin/env bash
# Instalacion INICIAL (una sola vez) de la sincronizacion automatica de politicas en el gateway Ubuntu. Idempotente: se puede repetir.
# Uso (en la VM, con el adaptador ya copiado):  sudo bash instalar-politicas.sh /ruta/a/incidesec_adaptador.py
# Instala SOLO la sincronizacion de politicas (orden `politicas`, cada ~30 s). No instala `enviar` ni `ordenes`: no libera ni retiene mensajes.
# No instala paquetes. No lee, imprime ni escribe secretos: solo comprueba POR NOMBRE que /etc/incidesec-adaptador.env los define.
# Reversa: ver el final de este archivo.
set -euo pipefail

ADAPTADOR="${1:-}"
USUARIO=incidesec-adaptador
GRUPO_RSPAMD=_rspamd
ENTORNO=/etc/incidesec-adaptador.env
DESTINO=/opt/incidesec-adaptador/incidesec_adaptador.py
LIB=/var/lib/incidesec-adaptador
SPOOL=/var/spool/incidesec-adaptador
REGISTRO=/var/log/rspamd/rspamd.log
FECHA=$(date +%F-%H%M)

fallo() { echo "ERROR: $*" >&2; exit 1; }
[ "$(id -u)" -eq 0 ] || fallo "ejecute con sudo"
[ -f "$ADAPTADOR" ] || fallo "uso: sudo bash $0 /ruta/a/incidesec_adaptador.py"
python3 -I -m py_compile "$ADAPTADOR" || fallo "el adaptador no compila"
getent group "$GRUPO_RSPAMD" >/dev/null || fallo "no existe el grupo $GRUPO_RSPAMD (¿esta instalado Rspamd?)"
command -v rspamadm >/dev/null || fallo "no se encuentra rspamadm"

echo "1/8 Entorno ($ENTORNO): solo se comprueban los nombres de variables"
[ -f "$ENTORNO" ] || fallo "falta $ENTORNO (URL, Service Token de Cloudflare y clave POLITICAS)"
faltan=0
for v in INCIDESEC_URL INCIDESEC_CLAVE_POLITICAS INCIDESEC_CF_ACCESS_CLIENT_ID INCIDESEC_CF_ACCESS_CLIENT_SECRET; do
  grep -qE "^${v}=.+" "$ENTORNO" || { echo "   falta $v"; faltan=1; }
done
[ "$faltan" -eq 0 ] || fallo "complete $ENTORNO (no pegue secretos en el chat; use read -rs)"
chmod 0600 "$ENTORNO"; chown root:root "$ENTORNO"   # systemd lo lee como root antes de ceder al usuario del servicio

echo "2/8 Usuario de servicio sin shell ni privilegios"
id "$USUARIO" >/dev/null 2>&1 || useradd --system --home-dir "$LIB" --shell /usr/sbin/nologin "$USUARIO"

echo "3/8 Directorios: $LIB es setgid con grupo $GRUPO_RSPAMD (los archivos nuevos heredan el grupo); el spool es privado"
install -d -o "$USUARIO" -g "$GRUPO_RSPAMD" -m 2750 "$LIB"
install -d -o "$USUARIO" -g "$USUARIO" -m 0750 "$SPOOL"
if [ -f "$LIB/politicas.json" ]; then   # repara una instalacion manual anterior sin tocar su contenido
  chown "$USUARIO:$GRUPO_RSPAMD" "$LIB/politicas.json"; chmod 0640 "$LIB/politicas.json"
fi

echo "4/8 Adaptador en $DESTINO (propiedad de root: el servicio no puede modificar su propio codigo)"
install -d -o root -g root -m 0755 "$(dirname "$DESTINO")"
[ -f "$DESTINO" ] && cp -a "$DESTINO" "$DESTINO.$FECHA.previo"
install -o root -g root -m 0644 "$ADAPTADOR" "$DESTINO"
sha256sum "$DESTINO"

echo "5/8 sudoers: UNA sola orden, la recarga de Rspamd"
TMP=$(mktemp); trap 'rm -f "$TMP"' EXIT
echo "$USUARIO ALL=(root) NOPASSWD: /usr/bin/systemctl reload rspamd" > "$TMP"
visudo -cf "$TMP" >/dev/null || fallo "sudoers invalido"
install -o root -g root -m 0440 "$TMP" /etc/sudoers.d/incidesec-adaptador

echo "6/8 Lectura del registro de Rspamd (comprueba que Lua cargo las politicas)"
EXTRA=""
if ! runuser -u "$USUARIO" -- test -r "$REGISTRO"; then
  G=$(stat -c %G "$REGISTRO")
  [ -n "$G" ] && [ "$G" != "UNKNOWN" ] || fallo "no se puede leer $REGISTRO y no se pudo determinar su grupo"
  EXTRA="SupplementaryGroups=$G"
  echo "   el servicio entrara con el grupo $G (solo lectura del registro)"
fi
runuser -u "$USUARIO" -- rspamadm configtest >/dev/null 2>&1 || echo "   AVISO: rspamadm configtest falla para $USUARIO; la sincronizacion confirmara FALLIDO hasta resolverlo"

echo "7/8 Unidades systemd"
cat > /etc/systemd/system/incidesec-politicas.service <<EOF
[Unit]
Description=IncideSec adaptador: sincronizar politicas de correo (una vuelta)
After=network-online.target rspamd.service
Wants=network-online.target

[Service]
Type=oneshot
User=$USUARIO
Group=$USUARIO
$EXTRA
EnvironmentFile=$ENTORNO
UMask=0027
ExecStart=/usr/bin/python3 -I $DESTINO politicas
TimeoutStartSec=120
# Endurecimiento. NoNewPrivileges no se activa: el servicio ejecuta "sudo systemctl reload rspamd" (una unica regla en sudoers).
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ProtectKernelTunables=true
ProtectControlGroups=true
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
ReadWritePaths=$LIB $SPOOL
EOF
cat > /etc/systemd/system/incidesec-politicas.timer <<'EOF'
[Unit]
Description=IncideSec: sincronizar politicas de correo cada 30 s

[Timer]
OnBootSec=30s
# se mide desde que TERMINA la vuelta anterior: nunca hay dos a la vez
OnUnitInactiveSec=30s
AccuracySec=1s

[Install]
WantedBy=timers.target
EOF
systemctl daemon-reload

echo "8/8 Arranque automatico"
systemctl enable --now incidesec-politicas.timer
echo "--- estado (sin secretos) ---"
echo "habilitado al arranque: $(systemctl is-enabled incidesec-politicas.timer)"
echo "activo: $(systemctl is-active incidesec-politicas.timer)"
systemctl list-timers incidesec-politicas.timer --no-pager | head -3
echo "Siguiente: journalctl -u incidesec-politicas.service -n 5 --no-pager   (cada linea es un JSON; \"error\": null = correcto)"

# REVERSA:
#   sudo systemctl disable --now incidesec-politicas.timer; sudo rm /etc/systemd/system/incidesec-politicas.{service,timer}; sudo systemctl daemon-reload
#   sudo rm /etc/sudoers.d/incidesec-adaptador
#   sudo cp -a /opt/incidesec-adaptador/incidesec_adaptador.py.<fecha>.previo /opt/incidesec-adaptador/incidesec_adaptador.py
# Rspamd conserva las politicas ya instaladas; no se borra ningun dato ni se toca Postfix ni Dovecot.
