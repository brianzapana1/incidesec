#!/usr/bin/env bash
# Demostracion grafica de correo (Ubuntu): Dovecot AUXILIAR (IMAP de lectura) sobre los buzones que entrega el SMTP Java. NO instala nada por si solo.
#   bash demo-correo.sh inspeccionar   SOLO LECTURA: versiones, ruta de buzones, estructura Maildir, permisos, puertos
#   bash demo-correo.sh usuarios       crea/actualiza las cuentas IMAP de laboratorio-a.test (contrasena propia por buzon, aleatoria; se guardan en un archivo 0600; NUNCA se imprimen)
#   bash demo-correo.sh configurar     genera la configuracion de Dovecot desde la plantilla y la valida con doveconf (no arranca nada)
#   bash demo-correo.sh iniciar|estado|detener   un Dovecot de usuario (no root) en 127.0.0.1:1143
#   bash demo-correo.sh servicio       alternativa persistente a `iniciar`: unidad systemd DE USUARIO (no root)
#   bash demo-correo.sh probar <direccion>      login IMAP real (127.0.0.1:1143) y conteo de INBOX
#   bash demo-correo.sh contrasena <direccion>   muestra la contrasena IMAP de ESA cuenta (la pega usted en Thunderbird)
# Reglas: sin chmod 777, sin tocar /home de otros, sin leer cola/originales/outbox. Dovecot marca leido moviendo new/ -> cur/ con ":2,S" (la entrega del SMTP ya lo tolera: busca por prefijo).
set -u
AQUI=$(cd "$(dirname "$0")" && pwd)
LAB="${INCIDESEC_LAB_DIR:-$HOME/incidesec-lab/smtp}"; BUZ="${INCIDESEC_BUZONES:-$LAB/buzones}"
DIR="${INCIDESEC_DEMO_DIR:-$HOME/.config/incidesec/demo-correo}"
DOMINIO="laboratorio-a.test"
# Cuentas de laboratorio acordadas + los buzones HISTORICOS (se conservan; sirven para ver en Thunderbird el mensaje ya entregado)
CUENTAS="admin@$DOMINIO ventas@$DOMINIO contabilidad@$DOMINIO soporte@$DOMINIO proveedor@$DOMINIO buzon@lab.invalid postmaster@lab.invalid"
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
  command -v doveadm >/dev/null || { echo "Falta doveadm (paquete dovecot-core): vea DEMO_CORREO.md, paso 1 (requiere autorizacion para instalar)"; return 1; }
  local f="$DIR/usuarios.passwd" c="$DIR/contrasenas.txt"; touch "$f" "$c"; chmod 600 "$f" "$c"
  for d in $CUENTAS; do
    if grep -q "^$d:" "$f" 2>/dev/null; then echo "ya existe: $d (no se cambia su contrasena)"; continue; fi
    local pw; pw=$(head -c 18 /dev/urandom | base64 | tr -d '/+=' | head -c 20)
    printf '%s:%s\n' "$d" "$(doveadm pw -s SHA512-CRYPT -p "$pw")" >> "$f"; printf '%s %s\n' "$d" "$pw" >> "$c"; echo "creada: $d"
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
cmd_estado() { ss -ltn '( sport = :1143 )' 2>/dev/null | grep -q 1143 && echo "IMAP auxiliar: ACTIVO 127.0.0.1:1143" || echo "IMAP auxiliar: detenido"; }
cmd_detener() { [ -f "$DIR/run/master.pid" ] && kill "$(cat "$DIR/run/master.pid")" 2>/dev/null && echo "detenido" || echo "no habia un Dovecot propio en marcha (no se toca ninguno ajeno)"; }

cmd_probar() { # login IMAP real con la contrasena de la cuenta y conteo del INICIO (solo lectura; no imprime la contrasena)
  local d="${1:?direccion}" pw; pw=$(cmd_contrasena "$d"); [ -n "$pw" ] || { echo "sin contrasena para $d"; return 1; }
  IMAP_U="$d" IMAP_P="$pw" python3 - <<'PY'
import imaplib, os
m = imaplib.IMAP4("127.0.0.1", 1143); m.login(os.environ["IMAP_U"], os.environ["IMAP_P"]); t, d = m.select("INBOX", readonly=True)
print("IMAP OK:", os.environ["IMAP_U"], "mensajes en INBOX =", d[0].decode()); m.logout()
PY
}

case "${1:-}" in servicio) cmd_servicio;; probar) cmd_probar "${2:-}";; inspeccionar) cmd_inspeccionar;; usuarios) cmd_usuarios;; contrasena) cmd_contrasena "${2:-}";; configurar) cmd_configurar;; iniciar) cmd_iniciar;; estado) cmd_estado;; detener) cmd_detener;; *) sed -n 2,9p "$0"; exit 2;; esac
