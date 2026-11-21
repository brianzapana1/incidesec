#!/usr/bin/env bash
# Instalacion INICIAL (una sola vez) de la INGESTA de correo: los eventos reales de Postfix y Rspamd llegan solos a IncideSec.
# Uso (en la VM, DESPUES de instalar-politicas.sh):  sudo bash instalar-ingesta.sh [/ruta/del/paquete/incidesec_adaptador.py]
# Instala tres servicios del usuario `incidesec-adaptador` y un temporizador. NO instala `ordenes`: no libera, retiene ni borra mensajes.
# No instala paquetes. No lee ni imprime secretos: solo comprueba POR NOMBRE que /etc/incidesec-adaptador.env define INCIDESEC_CLAVE_COLECTOR.
# Idempotente. Reversa al final del archivo.
set -euo pipefail

USUARIO=incidesec-adaptador
ENTORNO=/etc/incidesec-adaptador.env
ADAPTADOR=/opt/incidesec-adaptador/incidesec_adaptador.py
SPOOL=/var/spool/incidesec-adaptador
REGISTRO=/var/log/mail.log
CONF_RSPAMD=/etc/rspamd/local.d/metadata_exporter.conf

fallo() { echo "ERROR: $*" >&2; exit 1; }
[ "$(id -u)" -eq 0 ] || fallo "ejecute con sudo"
id "$USUARIO" >/dev/null 2>&1 || fallo "no existe $USUARIO: ejecute antes instalar-politicas.sh"
[ -f "$ADAPTADOR" ] || fallo "falta $ADAPTADOR: ejecute antes instalar-politicas.sh"
[ -d "$SPOOL" ] || fallo "falta $SPOOL: ejecute antes instalar-politicas.sh"

# Adaptador: si se pasa la ruta del paquete (recomendado) se instala la MISMA version que este script (copia previa con fecha);
# sin argumento se exige que el instalado ya traiga el seguimiento persistente (una version antigua no lo tiene).
if [ $# -ge 1 ]; then
  [ -f "$1" ] || fallo "no existe $1"
  if ! cmp -s "$1" "$ADAPTADOR"; then
    cp -a "$ADAPTADOR" "$ADAPTADOR.$(date +%Y%m%d-%H%M%S).previo"
    install -o root -g root -m 0644 "$1" "$ADAPTADOR"
    echo "   adaptador actualizado desde $1"
  fi
fi
grep -q "def seguir_registro" "$ADAPTADOR" || fallo "$ADAPTADOR es una version antigua (sin seguimiento persistente): vuelva a ejecutar  sudo bash $0 /ruta/al/paquete/incidesec_adaptador.py"
echo "   adaptador instalado: sha256=$(sha256sum "$ADAPTADOR" | cut -d' ' -f1)"

echo "1/6 Entorno: solo nombres de variables"
for v in INCIDESEC_URL INCIDESEC_CLAVE_COLECTOR INCIDESEC_CF_ACCESS_CLIENT_ID INCIDESEC_CF_ACCESS_CLIENT_SECRET; do
  grep -qE "^${v}=.+" "$ENTORNO" || fallo "falta $v en $ENTORNO (la clave INGESTA se genera en React: Fuentes > Claves del gateway; peguela con read -rs, nunca en el chat)"
done

echo "2/6 Registro de Postfix ($REGISTRO)"
[ -f "$REGISTRO" ] || fallo "no existe $REGISTRO (¿rsyslog desactivado? el adaptador necesita un archivo de registro de Postfix)"
GRUPO_LOG=$(stat -c %G "$REGISTRO")
[ -n "$GRUPO_LOG" ] && [ "$GRUPO_LOG" != "UNKNOWN" ] || fallo "no se pudo determinar el grupo de $REGISTRO"
echo "   grupo de lectura del registro: $GRUPO_LOG (el servicio entra con ese grupo, solo lectura)"
systemd-run --quiet --wait --pipe -p "User=$USUARIO" -p "SupplementaryGroups=$GRUPO_LOG" test -r "$REGISTRO" \
  || fallo "el grupo $GRUPO_LOG no puede leer $REGISTRO"

echo "3/6 Unidades systemd (endurecidas: NoNewPrivileges, sistema de archivos de solo lectura salvo el spool)"
COMUN="User=$USUARIO
Group=$USUARIO
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ProtectKernelTunables=true
ProtectControlGroups=true
ReadWritePaths=$SPOOL
UMask=0077"
cat > /etc/systemd/system/incidesec-ingesta-postfix.service <<EOF
[Unit]
Description=IncideSec ingesta: seguir el registro de Postfix (posicion persistente)
After=postfix.service

[Service]
$COMUN
SupplementaryGroups=$GRUPO_LOG
ExecStart=/usr/bin/python3 -I $ADAPTADOR postfix --archivo $REGISTRO --desde-inicio
Restart=always
RestartSec=5
# sin red: solo lee un archivo local y escribe en el spool
IPAddressDeny=any
RestrictAddressFamilies=AF_UNIX

[Install]
WantedBy=multi-user.target
EOF
cat > /etc/systemd/system/incidesec-ingesta-rspamd.service <<EOF
[Unit]
Description=IncideSec ingesta: receptor local de metadatos de Rspamd (127.0.0.1:8765)
Before=rspamd.service

[Service]
$COMUN
ExecStart=/usr/bin/python3 -I $ADAPTADOR escuchar
Restart=always
RestartSec=5
# solo loopback: ni sale a Internet ni acepta conexiones externas
IPAddressDeny=any
IPAddressAllow=localhost
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX

[Install]
WantedBy=multi-user.target
EOF
cat > /etc/systemd/system/incidesec-ingesta-enviar.service <<EOF
[Unit]
Description=IncideSec ingesta: entregar la cola de eventos a IncideSec (una vuelta)
After=network-online.target
Wants=network-online.target

[Service]
Type=oneshot
$COMUN
EnvironmentFile=$ENTORNO
ExecStart=/usr/bin/python3 -I $ADAPTADOR enviar
TimeoutStartSec=120
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
EOF
cat > /etc/systemd/system/incidesec-ingesta-enviar.timer <<'EOF'
[Unit]
Description=IncideSec ingesta: entregar eventos cada 30 s

[Timer]
OnBootSec=30s
# se mide desde que TERMINA la vuelta anterior: nunca hay dos a la vez
OnUnitInactiveSec=30s
AccuracySec=1s

[Install]
WantedBy=timers.target
EOF
systemctl daemon-reload

echo "4/6 Receptor y seguimiento del registro (antes de tocar Rspamd)"
systemctl enable --now incidesec-ingesta-rspamd.service incidesec-ingesta-postfix.service
sleep 2
systemctl is-active --quiet incidesec-ingesta-rspamd.service || fallo "el receptor no arranco: journalctl -u incidesec-ingesta-rspamd.service -n 20"
systemctl is-active --quiet incidesec-ingesta-postfix.service || fallo "el seguimiento de Postfix no arranco: journalctl -u incidesec-ingesta-postfix.service -n 20"

echo "5/6 Rspamd: metadata_exporter hacia el receptor local"
if [ -f "$CONF_RSPAMD" ]; then
  echo "   $CONF_RSPAMD ya existe: NO se sobrescribe. Compruebe que apunta a http://127.0.0.1:8765/ con formatter = \"json\":"
  grep -nE 'url|formatter|backend' "$CONF_RSPAMD" | sed 's/^/   /' || true
else
  cat > "$CONF_RSPAMD" <<'EOF'
rules {
  INCIDESEC {
    backend = "http";
    url = "http://127.0.0.1:8765/";
    selector = "default";
    formatter = "json";
  }
}
EOF
  chmod 0644 "$CONF_RSPAMD"
  if rspamadm configtest >/dev/null 2>&1; then
    systemctl reload rspamd
    echo "   configuracion valida; Rspamd recargado"
  else
    rm -f "$CONF_RSPAMD"
    fallo "rspamadm configtest rechazo metadata_exporter.conf: se retiro y Rspamd no se toco"
  fi
fi

echo "6/6 Entrega de eventos"
systemctl enable --now incidesec-ingesta-enviar.timer
echo "--- estado (sin secretos) ---"
for u in incidesec-ingesta-postfix.service incidesec-ingesta-rspamd.service incidesec-ingesta-enviar.timer; do
  echo "$u: habilitado=$(systemctl is-enabled $u) activo=$(systemctl is-active $u)"
done
echo "Siguiente: journalctl -u incidesec-ingesta-enviar.service -n 5 --no-pager   (cada linea es un JSON; \"error\": null = correcto)"
echo "           ls $SPOOL/pendientes | wc -l ; ls $SPOOL/rechazados 2>/dev/null | head"

# REVERSA (no borra la cola ni el registro de IncideSec):
#   sudo systemctl disable --now incidesec-ingesta-enviar.timer incidesec-ingesta-postfix.service incidesec-ingesta-rspamd.service
#   sudo rm /etc/systemd/system/incidesec-ingesta-*.{service,timer}; sudo systemctl daemon-reload
#   sudo rm /etc/rspamd/local.d/metadata_exporter.conf && sudo systemctl reload rspamd      # solo si lo creo este script
