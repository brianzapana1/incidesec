#!/usr/bin/env bash
# Demostracion grafica de correo (Ubuntu): Dovecot AUXILIAR (IMAP de lectura) sobre los buzones que entrega el SMTP Java. NO instala nada por si solo.
#   bash demo-correo.sh inspeccionar   SOLO LECTURA: versiones, ruta de buzones, estructura Maildir, permisos, puertos
#   bash demo-correo.sh usuarios       crea/actualiza las cuentas IMAP de laboratorio-a.test (contrasena propia por buzon, aleatoria; se guardan en un archivo 0600; NUNCA se imprimen)
#   bash demo-correo.sh configurar     genera la configuracion de Dovecot desde la plantilla y la valida con doveconf (no arranca nada)
#   bash demo-correo.sh iniciar|estado|detener   un Dovecot de usuario (no root) en 127.0.0.1:1143
#   bash demo-correo.sh permisos       SOLO LECTURA: permisos efectivos y alcance de otros usuarios
#   bash demo-correo.sh servicio       alternativa persistente a `iniciar`: unidad systemd DE USUARIO (no root)
#   bash demo-correo.sh probar <direccion>      login IMAP real (127.0.0.1:1143) y conteo de INBOX
#   bash demo-correo.sh contrasena <direccion>   muestra la contrasena IMAP de ESA cuenta (la pega usted en Thunderbird)
# Reglas: sin chmod 777, sin tocar /home de otros, sin leer cola/originales/outbox. Dovecot marca leido moviendo new/ -> cur/ con ":2,S" (la entrega del SMTP ya lo tolera: busca por prefijo).
set -u
AQUI=$(cd "$(dirname "$0")" && pwd)
LAB="${INCIDESEC_LAB_DIR:-$HOME/incidesec-lab/smtp}"; BUZ="${INCIDESEC_BUZONES:-$LAB/buzones}"
DIR="${INCIDESEC_DEMO_DIR:-$HOME/.config/incidesec/demo-correo}"
DOMINIO="${INCIDESEC_DEMO_DOMINIO:-laboratorio-a.test}"   # otra organizacion (p. ej. Mayecy en su propia VM): INCIDESEC_DEMO_DOMINIO y INCIDESEC_DEMO_CUENTAS
# Cuentas de laboratorio acordadas + los buzones HISTORICOS (se conservan; sirven para ver en Thunderbird el mensaje ya entregado)
CUENTAS="${INCIDESEC_DEMO_CUENTAS:-admin@$DOMINIO ventas@$DOMINIO contabilidad@$DOMINIO soporte@$DOMINIO proveedor@$DOMINIO buzon@lab.invalid postmaster@lab.invalid}"
mkdir -p "$DIR" && chmod 700 "$DIR"

cmd_inspeccionar() {
  echo "== Programas (solo lectura)"
  for p in dovecot doveconf doveadm thunderbird; do if command -v "$p" >/dev/null 2>&1; then echo "$p: $(command -v $p) $($p --version 2>/dev/null | head -1)"; else echo "$p: NO instalado"; fi; done
  echo "== Buzones del SMTP Java: $BUZ"
  if [ ! -d "$BUZ" ]; then echo "no existe (inicie el SMTP: bash escenarios/01-local/ubuntu/smtp.sh iniciar)"; return 1; fi
  ls -ld "$BUZ"; id -un
  for b in "$BUZ"/*/; do [ -d "${b}new" ] || continue; printf '%-48s new=%s cur=%s tmp=%s  %s\n' "$(basename "$b")" "$(ls "${b}new" | wc -l)" "$(ls "${b}cur" | wc -l)" "$(ls "${b}tmp" | wc -l)" "$(stat -c '%U %a' "$b")"; done
  echo "== Ejemplo de nombre de archivo entregado (sin contenido)"; ls "$BUZ"/*/new 2>/dev/null | head -3
  echo "== Puertos 2530 (SMTP Java) y 1143 (IMAP auxiliar)"; ss -ltn '( sport = :2530 or sport = :1143 )' 2>/dev/null
}

cmd_usuarios() {
  # El hash se calcula con openssl (contrasena por stdin, no por argv): `doveadm pw` lee la config del PAQUETE (/etc/dovecot) e intenta el socket de estadisticas
  # /run/dovecot/stats-writer (de root): causa probable del «Permission denied» al crear las 7 primeras cuentas (el hash resultante fue valido, pero no se depende mas de esa config).
  command -v openssl >/dev/null || { echo "Falta openssl"; return 1; }
  local f="$DIR/usuarios.passwd" c="$DIR/contrasenas.txt"; touch "$f" "$c"; chmod 600 "$f" "$c"
  for d in $CUENTAS; do
    if grep -q "^$d:" "$f" 2>/dev/null; then echo "ya existe: $d (no se cambia su contrasena)"; continue; fi
    local pw; pw=$(head -c 18 /dev/urandom | base64 | tr -d '/+=' | head -c 20)
    printf '%s:{SHA512-CRYPT}%s\n' "$d" "$(printf '%s' "$pw" | openssl passwd -6 -stdin)" >> "$f"; printf '%s %s\n' "$d" "$pw" >> "$c"; echo "creada: $d"
    mkdir -p "$BUZ/$d"/{new,cur,tmp}; chmod 700 "$BUZ/$d"
  done
  echo "Contrasenas en $c (0600). Ver una: bash demo-correo.sh contrasena admin@$DOMINIO"
}

cmd_contrasena() { grep "^${1:-?} " "$DIR/contrasenas.txt" 2>/dev/null | cut -d' ' -f2 || echo "sin contrasena para ${1:-}"; }

cmd_configurar() {
  command -v doveconf >/dev/null || { echo "Falta doveconf (dovecot-core)"; return 1; }
  sed -e "s|@DIR@|$DIR|g" -e "s|@BUZONES@|$BUZ|g" -e "s|@USUARIO@|$(id -un)|g" -e "s|@UID@|$(id -u)|g" -e "s|@GID@|$(id -g)|g" -e "s|@HOME@|$HOME|g" "$AQUI/dovecot-incidesec.conf.plantilla" > "$DIR/dovecot.conf"
  mkdir -p "$DIR/run" "$DIR/state"; chmod 700 "$DIR/run" "$DIR/state"
  doveconf -c "$DIR/dovecot.conf" -n >/dev/null && echo "configuracion valida: $DIR/dovecot.conf" || { echo "configuracion INVALIDA"; return 1; }
}

cmd_iniciar() {
  [ -f "$DIR/dovecot.conf" ] || { echo "Primero: configurar"; return 1; }
  if ss -ltn '( sport = :1143 )' 2>/dev/null | grep -q 1143; then echo "1143 ya escucha (no se inicia otro Dovecot)"; return 0; fi
  dovecot -c "$DIR/dovecot.conf" && sleep 1 && ss -ltn '( sport = :1143 )' | grep -q 1143 && echo "Dovecot auxiliar activo en 127.0.0.1:1143" || { echo "no arranco: vea $DIR/dovecot.log"; return 1; }
}
cmd_servicio() { # unidad systemd DE USUARIO (sin root): arranca con la sesion, se reinicia si cae. Equivale a `iniciar`, pero persistente
  [ -f "$DIR/dovecot.conf" ] || { echo "Primero: configurar"; return 1; }
  # UNA sola instancia: si la instancia manual (pid propio) vive, se detiene primero; si el 1143 lo ocupa otro proceso, no se toca.
  if [ -f "$DIR/run/master.pid" ] && kill -0 "$(cat "$DIR/run/master.pid")" 2>/dev/null; then
    kill "$(cat "$DIR/run/master.pid")"; for _ in 1 2 3 4 5 6 7 8 9 10; do ss -ltn '( sport = :1143 )' 2>/dev/null | grep -q 1143 || break; sleep 1; done; echo "instancia manual detenida"
  fi
  if ss -ltn '( sport = :1143 )' 2>/dev/null | grep -q 1143; then echo "el 1143 sigue ocupado por otro proceso: no se inicia el servicio"; return 1; fi
  mkdir -p "$HOME/.config/systemd/user"
  cat > "$HOME/.config/systemd/user/incidesec-dovecot.service" <<UNIT
[Unit]
Description=Dovecot AUXILIAR de demostracion IncideSec (IMAP de lectura, 127.0.0.1:1143)
[Service]
ExecStart=$(command -v dovecot) -F -c $DIR/dovecot.conf
Restart=on-failure
[Install]
WantedBy=default.target
UNIT
  systemctl --user daemon-reload && systemctl --user enable --now incidesec-dovecot.service && echo "servicio de usuario activo (si debe arrancar sin sesion abierta: loginctl enable-linger $(id -un))"
}
cmd_estado() {
  local modo="manual"; systemctl --user is-active --quiet incidesec-dovecot.service 2>/dev/null && modo="servicio systemd de usuario"
  if ss -ltn '( sport = :1143 )' 2>/dev/null | grep -q 1143; then echo "IMAP auxiliar: ACTIVO 127.0.0.1:1143 ($modo)"; else echo "IMAP auxiliar: detenido"; fi
}
cmd_detener() {
  if systemctl --user is-active --quiet incidesec-dovecot.service 2>/dev/null; then systemctl --user stop incidesec-dovecot.service && echo "servicio detenido"; return; fi
  [ -f "$DIR/run/master.pid" ] && kill "$(cat "$DIR/run/master.pid")" 2>/dev/null && echo "detenido" || echo "no habia un Dovecot propio en marcha (no se toca ninguno ajeno)"
}

cmd_permisos() { # SOLO LECTURA: permisos efectivos de lo sensible y alcance REAL de otros usuarios (no cambia nada)
  echo "== Cadena de directorios hasta run/ (otros necesitan x en cada uno para llegar)"; namei -l "$DIR/run" 2>/dev/null | tail -n +2
  echo "== Modos (esperado: directorios 700 salvo run 755, que Dovecot fija a proposito; archivos con secretos 600)"
  stat -c '%a %U %n' "$DIR" "$DIR/run" "$DIR/state" "$DIR/dovecot.conf" "$DIR/usuarios.passwd" "$DIR/contrasenas.txt" "$DIR/dovecot.log" 2>/dev/null
  echo "== Sockets"; find "$DIR/run" -type s -exec stat -c '%a %U %n' {} \; 2>/dev/null
  echo "== Buzones (700 esperado)"; stat -c '%a %U %n' "$BUZ"/*/ 2>/dev/null
  echo "== Alcance de OTROS usuarios dentro de $DIR (find -perm /o+rwx; vacio = nada accesible por otros)"; find "$DIR" -perm /o+rwx -not -type l 2>/dev/null
  if grep -qiE "cola|outbox|originales" "$DIR/dovecot.conf" 2>/dev/null; then echo "ATENCION: dovecot.conf menciona la cola"; else echo "OK: dovecot.conf no referencia la cola"; fi
}

cmd_probar() { # login IMAP real con la contrasena de la cuenta y conteo del INICIO (solo lectura; no imprime la contrasena)
  local d="${1:?direccion}" pw; pw=$(cmd_contrasena "$d"); [ -n "$pw" ] || { echo "sin contrasena para $d"; return 1; }
  IMAP_U="$d" IMAP_P="$pw" python3 - <<'PY'
import imaplib, os
m = imaplib.IMAP4("127.0.0.1", 1143); m.login(os.environ["IMAP_U"], os.environ["IMAP_P"]); t, d = m.select("INBOX", readonly=True)
print("IMAP OK:", os.environ["IMAP_U"], "mensajes en INBOX =", d[0].decode()); m.logout()
PY
}

case "${1:-}" in permisos) cmd_permisos;; servicio) cmd_servicio;; probar) cmd_probar "${2:-}";; inspeccionar) cmd_inspeccionar;; usuarios) cmd_usuarios;; contrasena) cmd_contrasena "${2:-}";; configurar) cmd_configurar;; iniciar) cmd_iniciar;; estado) cmd_estado;; detener) cmd_detener;; *) sed -n 2,9p "$0"; exit 2;; esac
