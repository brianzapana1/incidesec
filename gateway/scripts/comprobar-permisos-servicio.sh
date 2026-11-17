#!/usr/bin/env bash
# Comprueba, SIN modificar nada, que el usuario del servicio tiene los permisos que necesita la sincronizacion de politicas, ejecutando cada
# comprobacion con las mismas restricciones que la unidad systemd (mismo usuario, ProtectSystem=strict, grupos suplementarios, rutas escribibles).
# Uso en la VM:  sudo bash comprobar-permisos-servicio.sh
# No imprime secretos ni el contenido de archivos; solo OK/FALLO y codigos de salida. No recarga Rspamd ni toca colas.
set -uo pipefail
[ "$(id -u)" -eq 0 ] || { echo "ejecute con sudo" >&2; exit 2; }
USUARIO=incidesec-adaptador; LIB=/var/lib/incidesec-adaptador; SPOOL=/var/spool/incidesec-adaptador; REGISTRO=/var/log/rspamd/rspamd.log
SUP=$(systemctl show -p SupplementaryGroups --value incidesec-politicas.service 2>/dev/null || true)
ARGS=(--quiet --wait --pipe -p "User=$USUARIO" -p "Group=$USUARIO" -p ProtectSystem=strict -p ProtectHome=true -p PrivateTmp=true -p "ReadWritePaths=$LIB $SPOOL")
[ -n "$SUP" ] && ARGS+=(-p "SupplementaryGroups=$SUP")
enjaulado() { systemd-run "${ARGS[@]}" "$@"; }
malo=0
chk() { # descripcion, codigo de salida esperado 0
  if [ "$2" -eq 0 ]; then echo "OK    $1"; else echo "FALLO $1 (codigo $2)"; malo=1; fi
}

echo "Usuario $USUARIO; grupos suplementarios de la unidad: ${SUP:-ninguno}"
salida=$(enjaulado rspamadm configtest 2>&1); cod=$?
chk "rspamadm configtest (debe terminar con 0; los avisos no cuentan)" "$cod"
echo "      avisos 'Permission denied' en la salida: $(printf '%s\n' "$salida" | grep -ci 'permission denied')  (informativo)"
salida=$(enjaulado rspamadm configdump actions 2>&1); cod=$?
chk "rspamadm configdump actions" "$cod"
printf '%s\n' "$salida" | grep -qE '^\s*quarantine\b'; chk "la accion quarantine esta registrada" "$?"
enjaulado test -r "$REGISTRO"; chk "lee $REGISTRO (carga real del Lua)" "$?"
enjaulado sudo -n -l /usr/bin/systemctl reload rspamd >/dev/null 2>&1; chk "sudoers permite exactamente 'systemctl reload rspamd' (no se ejecuta)" "$?"
enjaulado sudo -n -l /usr/bin/systemctl restart rspamd >/dev/null 2>&1; r=$?
[ "$r" -ne 0 ]; chk "sudoers NO permite otras ordenes (restart)" "$?"
enjaulado bash -c "touch '$LIB/.prueba-escritura' && rm -f '$LIB/.prueba-escritura'"; chk "escribe en $LIB (donde instala politicas.json)" "$?"
enjaulado bash -c "touch '$SPOOL/.prueba-escritura' && rm -f '$SPOOL/.prueba-escritura'"; chk "escribe en $SPOOL (cerrojo y colas)" "$?"
if [ -f "$LIB/politicas.json" ]; then
  runuser -u _rspamd -- test -r "$LIB/politicas.json"; chk "_rspamd lee politicas.json" "$?"
  m=$(stat -c '%a %U:%G' "$LIB/politicas.json"); echo "      politicas.json: $m  (esperado: 640 $USUARIO:_rspamd)"
else
  echo "INFO  aun no existe politicas.json (se crea con la primera publicacion)"
fi
echo
[ "$malo" -eq 0 ] && echo "RESULTADO: el servicio tiene los permisos necesarios." || echo "RESULTADO: hay FALLOS; no publique politicas hasta resolverlos."
exit "$malo"
