#!/usr/bin/env bash
# Instala la PERSISTENCIA de IncideSec en Ubuntu (unidades systemd DE USUARIO, sin root): incidesec-smtp.service e incidesec-dovecot.service. AUTORIZADO por el propietario (S99).
#   bash escenarios/01-local/ubuntu/systemd/instalar-persistencia.sh            instala y verifica (SIN linger)
#   bash escenarios/01-local/ubuntu/systemd/instalar-persistencia.sh --linger   ademas habilita linger (arranque al encender el equipo sin sesion abierta)
# Garantias: no duplica procesos (detiene primero SOLO los lanzados a mano por estos mismos scripts); no toca la cola durable, el Maildir, las cuentas, las claves ni sus permisos;
# no toca Wazuh ni el firewall; no expone puertos (2530 y 1143 siguen en 127.0.0.1); no usa sudo salvo `loginctl enable-linger` con --linger (puede pedir su contrasena en ESTA consola).
# Si algo falla se detiene y dice como volver atras: bash escenarios/01-local/ubuntu/systemd/revertir-persistencia.sh
set -u
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd); RAIZ=$(cd "$AQUI/../../../.." && pwd)
UBU="$RAIZ/escenarios/01-local/ubuntu"; UNIDADES="$HOME/.config/systemd/user"
LINGER=0; [ "${1:-}" = "--linger" ] && LINGER=1
fallo() { echo "[ERROR] $*" >&2; echo "Nada irreparable: vuelva atras con: bash $AQUI/revertir-persistencia.sh" >&2; exit 1; }
ok() { echo "OK    $*"; }
escucha() { ss -ltn "( sport = :$1 )" 2>/dev/null | grep -q ":$1"; }

echo "== 0. Comprobaciones previas (solo lectura)"
[ "$(id -u)" -ne 0 ] || fallo "No ejecute esto como root: son unidades de USUARIO."
command -v systemctl >/dev/null || fallo "No hay systemctl."
systemctl --user show-environment >/dev/null 2>&1 || fallo "systemd de usuario no responde (inicie sesion normal o 'export XDG_RUNTIME_DIR=/run/user/\$(id -u)')."
[ -f "$AQUI/incidesec-smtp.service" ] || fallo "falta incidesec-smtp.service en $AQUI (haga git pull --ff-only)."
grep -q "WorkingDirectory=%h/proyectos/incidesec" "$AQUI/incidesec-smtp.service" && [ "$RAIZ" != "$HOME/proyectos/incidesec" ] && fallo "la unidad asume el repositorio en ~/proyectos/incidesec y esta en $RAIZ: edite WorkingDirectory y ExecStart/ExecStop de la unidad antes."
[ -f "$HOME/.config/incidesec/demo-correo/dovecot.conf" ] || fallo "Dovecot auxiliar sin configurar: bash $UBU/demo-correo/demo-correo.sh configurar"
command -v dovecot >/dev/null || fallo "dovecot no esta instalado."
echo "estado previo:"; bash "$UBU/estado.sh" 2>&1 | sed -n '1,40p'; bash "$UBU/demo-correo/demo-correo.sh" estado
escucha 2530 && echo "2530 escucha ahora (SMTP manual o servicio)"; escucha 1143 && echo "1143 escucha ahora (Dovecot manual o servicio)"

echo "== 1. SMTP Java: unidad de usuario y transicion"
mkdir -p "$UNIDADES" && cp "$AQUI/incidesec-smtp.service" "$UNIDADES/" && systemctl --user daemon-reload || fallo "no se pudo instalar la unidad del SMTP"
mp0=$(systemctl --user show incidesec-smtp.service -p MainPID --value 2>/dev/null)
supervisado=0; [ -n "$mp0" ] && [ "$mp0" != "0" ] && ps -p "$mp0" -o args= 2>/dev/null | grep -q 'incidesec-smtp.*[.]jar' && supervisado=1
if systemctl --user is-active --quiet incidesec-smtp.service && [ "$supervisado" -eq 1 ]; then ok "incidesec-smtp.service ya esta activo y supervisa Java directamente (no se duplica)"
elif systemctl --user is-active --quiet incidesec-smtp.service; then
  # S101: unidad ANTERIOR (oneshot) activa: Java NO es su proceso principal, asi que no se recuperaria sola. Se transiciona solo si no hay recepcion en curso.
  ocupadas=$(ss -tn state established '( sport = :2530 )' 2>/dev/null | tail -n +2 | wc -l)
  [ "$ocupadas" -eq 0 ] || fallo "hay $ocupadas conexion(es) SMTP activa(s) en 2530: espere a que terminen y repita (no se interrumpe una recepcion)."
  echo "unidad oneshot anterior activa: se detiene y se reemplaza por la supervisada (la cola durable, el Maildir y las cuentas no se tocan)"
  systemctl --user stop incidesec-smtp.service; bash "$UBU/smtp.sh" detener >/dev/null 2>&1; sleep 2
  escucha 2530 && fallo "el 2530 sigue ocupado tras detener la unidad anterior: no se inicia la nueva"
  systemctl --user enable --now incidesec-smtp.service || fallo "no arranco incidesec-smtp.service (journalctl --user -u incidesec-smtp -n 40)"
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do escucha 2530 && break; sleep 2; done
else
  bash "$UBU/smtp.sh" detener >/dev/null 2>&1; sleep 2   # solo el SMTP lanzado por operar-smtp.sh; la cola y el Maildir se conservan
  escucha 2530 && fallo "el 2530 sigue ocupado por un proceso que no es el SMTP de IncideSec: no se inicia el servicio"
  systemctl --user enable --now incidesec-smtp.service || fallo "no arranco incidesec-smtp.service (journalctl --user -u incidesec-smtp -n 40)"
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do escucha 2530 && break; sleep 2; done
fi
escucha 2530 && ok "SMTP escucha en 2530" || fallo "el SMTP no escucha en 2530 tras iniciar la unidad"
[ "$(pgrep -fc 'incidesec-smtp.*[.]jar')" -le 1 ] && ok "un solo proceso del SMTP" || fallo "hay mas de un proceso del SMTP (duplicado)"
tipo=$(systemctl --user show incidesec-smtp.service -p Type --value 2>/dev/null); reinicio=$(systemctl --user show incidesec-smtp.service -p Restart --value 2>/dev/null)
[ "$tipo" = "simple" ] && [ "$reinicio" = "on-failure" ] && ok "la unidad supervisa Java directamente (Type=$tipo, Restart=$reinicio)" || fallo "la unidad instalada no es Type=simple/Restart=on-failure (es $tipo/$reinicio): copia antigua; vuelva a ejecutar tras git pull"
mp=$(systemctl --user show incidesec-smtp.service -p MainPID --value); ps -p "$mp" -o args= 2>/dev/null | grep -q 'incidesec-smtp.*[.]jar' && ok "el proceso principal de la unidad (PID $mp) es Java" || fallo "el proceso principal de la unidad no es Java"

echo "== 2. Dovecot auxiliar: unidad de usuario (la genera demo-correo.sh servicio)"
if systemctl --user is-active --quiet incidesec-dovecot.service; then ok "incidesec-dovecot.service ya esta activo"; else
  bash "$UBU/demo-correo/demo-correo.sh" servicio || fallo "no se pudo instalar la unidad de Dovecot"
fi
for _ in 1 2 3 4 5; do escucha 1143 && break; sleep 1; done
escucha 1143 && ok "Dovecot auxiliar escucha en 1143" || fallo "Dovecot auxiliar no escucha en 1143"

echo "== 3. Direcciones de escucha (deben ser solo loopback)"
ss -ltn '( sport = :2530 or sport = :1143 )' | tail -n +2
ss -ltn '( sport = :2530 or sport = :1143 )' | tail -n +2 | grep -qv '127.0.0.1' && fallo "algun puerto no esta en 127.0.0.1" || ok "2530 y 1143 solo en 127.0.0.1"

if [ "$LINGER" -eq 1 ]; then
  echo "== 4. linger (arranque sin sesion abierta)"
  loginctl enable-linger "$(id -un)" || fallo "no se pudo habilitar linger"
fi
echo "== Resultado"
systemctl --user is-active incidesec-smtp incidesec-dovecot
echo "linger: $(loginctl show-user "$(id -un)" -p Linger 2>/dev/null)"
echo "Siguiente (recuperacion de comunicacion con el backend): en Windows 'escenarios\\01-local\\ssh\\Estado.bat' y aqui 'bash escenarios/01-local/ubuntu/estado.sh' (backend 401 por 127.0.0.1:18080)."
echo "Prueba de persistencia al cerrar consola: cierre esta terminal, abra otra y ejecute  systemctl --user is-active incidesec-smtp incidesec-dovecot  (deben seguir 'active'; con linger tambien sin sesion abierta)."
