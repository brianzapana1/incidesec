#!/usr/bin/env bash
# Configuracion INICIAL (una sola vez) de la operacion: deja HABILITADO de forma permanente el temporizador del servicio de ORDENES, para que las
# liberaciones que se pulsen en IncideSec (React) se ejecuten solas. NO es una accion por cada mensaje: despues de esto nadie entra a Ubuntu.
# Uso (en la VM, DESPUES de instalar-ordenes.sh):  sudo bash activar-ordenes.sh [--intervalo SEGUNDOS]      (3 a 60; sin la opcion se conserva el actual, 10 s)
#
# ANTES DE EJECUTARLO compruebe en IncideSec (Correo retenido > Ordenes) que no queda ninguna orden APROBADA de un mensaje que NO quiera liberar:
# desde la primera vuelta el servicio ejecuta las APROBADAS que tenga pendientes. Las SOLICITADAS (falta aprobacion) no se ejecutan; las APROBADAS sin tomar
# a los 60 min las cancela el backend; un mensaje que ya no esta en HOLD o cuyo destinatario no coincide se rechaza en el gateway sin tocar nada.
#
# Que hace: comprueba que todo esta instalado (por nombre, sin leer secretos), fija el intervalo opcional con un drop-in (no toca el archivo del
# instalador), habilita e inicia el temporizador y muestra la primera vuelta real. No instala paquetes, no abre puertos, no toca Postfix ni mensajes.
# Reversa: sudo systemctl disable --now incidesec-ordenes.timer ; sudo rm -r /etc/systemd/system/incidesec-ordenes.timer.d ; sudo systemctl daemon-reload
set -euo pipefail

USUARIO=incidesec-adaptador
ENTORNO=/etc/incidesec-adaptador.env
INTERVALO=""
fallo() { echo "ERROR: $*" >&2; exit 1; }
[ "$(id -u)" -eq 0 ] || fallo "ejecute con sudo"
while [ $# -gt 0 ]; do
  case "$1" in
    --intervalo) INTERVALO="${2:-}"; shift 2 ;;
    *) fallo "opcion desconocida: $1" ;;
  esac
done
if [ -n "$INTERVALO" ]; then
  case "$INTERVALO" in *[!0-9]*|"") fallo "--intervalo debe ser un entero de segundos" ;; esac
  [ "$INTERVALO" -ge 3 ] && [ "$INTERVALO" -le 60 ] || fallo "--intervalo entre 3 y 60 s (el backend admite 120 peticiones por minuto y cada vuelta hace 2)"
fi

echo "1/4 Comprobando la instalacion (solo lectura)"
for f in /etc/systemd/system/incidesec-ordenes.service /etc/systemd/system/incidesec-ordenes.timer /usr/local/sbin/incidesec-postsuper /usr/local/sbin/incidesec-postcat /etc/sudoers.d/incidesec-ordenes; do
  [ -e "$f" ] || fallo "falta $f: ejecute antes instalar-ordenes.sh"
done
id "$USUARIO" >/dev/null 2>&1 || fallo "no existe $USUARIO"
for v in INCIDESEC_URL INCIDESEC_CLAVE_ORDENES; do
  grep -qE "^${v}=.+" "$ENTORNO" || fallo "$ENTORNO no define $v (en React: Fuentes > Claves del gateway > ORDENES; peguela con read -rs, nunca en el chat)"
done
echo "   instalado y configurado"

echo "2/4 Intervalo"
if [ -n "$INTERVALO" ]; then
  mkdir -p /etc/systemd/system/incidesec-ordenes.timer.d
  printf '[Timer]\nOnUnitInactiveSec=\nOnUnitInactiveSec=%ss\n' "$INTERVALO" > /etc/systemd/system/incidesec-ordenes.timer.d/intervalo.conf
  chmod 0644 /etc/systemd/system/incidesec-ordenes.timer.d/intervalo.conf
  systemctl daemon-reload
  echo "   una vuelta cada ${INTERVALO} s tras terminar la anterior (drop-in intervalo.conf)"
else
  echo "   se conserva el actual: $(systemctl show incidesec-ordenes.timer -p TimersMonotonic --value 2>/dev/null || echo desconocido)"
fi

echo "3/4 Habilitando de forma permanente (arranca solo tras cada reinicio de la VM)"
systemctl enable --now incidesec-ordenes.timer

echo "4/4 Primera vuelta real (espera hasta 40 s)"
for _ in $(seq 1 40); do
  sleep 1
  r=$(journalctl -u incidesec-ordenes.service -n 1 --no-pager -o cat --since "-45s" 2>/dev/null || true)
  [ -n "$r" ] && break
done
echo "   habilitado=$(systemctl is-enabled incidesec-ordenes.timer) activo=$(systemctl is-active incidesec-ordenes.timer)"
echo "   ultima vuelta: ${r:-(aun sin salida; revise: journalctl -u incidesec-ordenes.service -n 5 --no-pager)}"
echo "   proxima: $(systemctl list-timers incidesec-ordenes.timer --no-pager 2>/dev/null | sed -n 2p | awk '{print $1, $2, $3}')"
cat <<'FIN'

HABILITADO. A partir de ahora: React > Correo retenido > «Liberar correo» (con el modo de liberacion elegido por su organizacion) y el estado avanza solo:
Liberando correo… -> Liberado de HOLD -> Entregado (o Diferido / Entrega fallida, segun lo que informe Postfix). No hace falta entrar a Ubuntu.
Vigilar:  journalctl -u incidesec-ordenes.service -n 5 --no-pager      (cada vuelta imprime un JSON; "error": null = correcto)
FIN
