#!/usr/bin/env bash
# Pruebas de regresion de credenciales-smtp.sh (defecto del trap con variable local, 2026-12-01). Claves FICTICIAS generadas al azar en un directorio temporal propio,
# servidor HTTP falso en 127.0.0.1 con puerto efimero; nunca toca ~/.config/incidesec, claves reales ni el backend. No necesita sudo ni red.
# Uso:  bash smtp/scripts/lab/test-credenciales-smtp.sh        (salida 0 = ninguna prueba FALLO; las OMITIDAS se listan con su motivo)
# Cobertura: 1 probar OK, 2 codigo de salida, 3 limpieza en salida normal, 4 limpieza con error y con TERM, 5 permisos, 6 sin exposicion de claves,
#            7 curl real frente al adaptador, 8 enlaces simbolicos, 9 ausencia del patron defectuoso.
# En sistemas sin permisos POSIX (Git Bash sobre NTFS) las pruebas 5 y 8 se OMITEN y `stat` se sustituye por un doble de prueba SOLO para poder ejecutar el resto:
# en ese caso la salida lo dice. La verificacion real de permisos solo cuenta en Linux.
set -u
AQUI="$(cd "$(dirname "$0")" && pwd)"
SCRIPT="$AQUI/credenciales-smtp.sh"
SHIM="$AQUI/../curl_shim.py"
BASE="$(mktemp -d)" || exit 2
SERV_PID=""
fin() { [ -n "$SERV_PID" ] && kill "$SERV_PID" 2>/dev/null; [ -n "${CONSERVAR:-}" ] && { echo "conservado: $BASE"; return; }; case "$BASE" in /tmp/*|/var/tmp/*|"${TMPDIR:-/tmp}"/*) rm -rf -- "$BASE" ;; esac; }
trap fin EXIT
BIEN=0; MAL=0; OMIT=0
ok() { BIEN=$((BIEN + 1)); echo "  OK       $1"; }
mal() { MAL=$((MAL + 1)); echo "  FALLO    $1"; }
omitida() { OMIT=$((OMIT + 1)); echo "  OMITIDA  $1 ($2)"; }
chequear() { if eval "$2"; then ok "$1"; else mal "$1"; fi; }

# Python utilizable (python3 puede ser un alias de la tienda de Windows que no ejecuta nada).
PY=""; for c in python3 python; do if "$c" -c 'import sys' >/dev/null 2>&1; then PY="$c"; break; fi; done
[ -n "$PY" ] || { echo "falta python3"; exit 2; }
mkdir -p "$BASE/bin"
if ! python3 -c 'import sys' >/dev/null 2>&1; then printf '#!/bin/sh\nexec %s "$@"\n' "$(command -v "$PY")" > "$BASE/bin/python3"; chmod +x "$BASE/bin/python3"; fi
export PATH="$BASE/bin:$PATH"

# Permisos POSIX reales?
DIR="$BASE/cred"
PERMS_REALES=0
mkdir -m 700 "$BASE/probe" 2>/dev/null && [ "$(stat -c %a "$BASE/probe")" = "700" ] && PERMS_REALES=1
if [ "$PERMS_REALES" = 0 ]; then
  echo "AVISO: este sistema no aplica permisos POSIX; stat se sustituye por un doble de prueba y las pruebas 5 y 8 se omiten."
  stat() { local f=""; [ "$1" = "-c" ] && f="$2" && shift 2; case "$f" in %a) if [ -d "$1" ]; then echo 700; else echo 600; fi ;; %u) id -u ;; *) command stat -c "$f" "$@" ;; esac; }
  export -f stat
fi

# Claves ficticias con la forma exigida (isc_<16-32>.<43>).
gen() { "$PY" -c 'import secrets,string;a=string.ascii_letters+string.digits;print("isc_"+"".join(secrets.choice(a) for _ in range(20))+"."+"".join(secrets.choice(a+"_-") for _ in range(43)))'; }
mkdir -p "$DIR"; chmod 700 "$DIR"
for a in ingesta politicas ordenes; do gen | tr -d '\r\n' > "$DIR/$a.key"; chmod 600 "$DIR/$a.key"; done
printf 'INGESTA=2099-01-01\nPOLITICAS=2099-01-01\nORDENES=2099-01-01\n' > "$DIR/vigencia.txt"; chmod 600 "$DIR/vigencia.txt"
KP="$(cat "$DIR/politicas.key")"; KO="$(cat "$DIR/ordenes.key")"; KI="$(cat "$DIR/ingesta.key")"

# Servidor falso: 200 solo si la clave del ambito llega en X-Incidesec-Api-Key; modo (archivo): ok | lento. Registra cada peticion (sin la clave).
cat > "$BASE/servidor.py" <<'PY'
import http.server, os, sys, time
base = sys.argv[1]
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        modo = open(os.path.join(base, "modo")).read().strip()
        open(os.path.join(base, "peticiones.log"), "a").write(self.path + "\n")
        esperada = open(os.path.join(base, "politicas.key" if self.path.endswith("/politicas") else "ordenes.key")).read().strip()
        if modo == "lento":
            time.sleep(6)
        ok = self.headers.get("X-Incidesec-Api-Key", "") == esperada and (self.path.endswith("/politicas") or self.path.endswith("/ordenes"))
        self.send_response(200 if ok else 401); self.send_header("Content-Length", "0"); self.end_headers()
    def log_message(self, *a): pass
s = http.server.ThreadingHTTPServer(("127.0.0.1", 0), H)
open(os.path.join(base, "puerto"), "w").write(str(s.server_address[1]))
s.serve_forever()
PY
cp "$DIR/politicas.key" "$BASE/politicas.key"; cp "$DIR/ordenes.key" "$BASE/ordenes.key"
echo ok > "$BASE/modo"; : > "$BASE/peticiones.log"
"$PY" "$BASE/servidor.py" "$BASE" & SERV_PID=$!
for _ in $(seq 1 50); do [ -s "$BASE/puerto" ] && break; sleep 0.1; done
[ -s "$BASE/puerto" ] || { echo "el servidor falso no arranco"; exit 2; }
PUERTO="$(cat "$BASE/puerto")"
URL="http://127.0.0.1:$PUERTO/api/ingesta/correo"

correr() { INCIDESEC_CRED_DIR="$DIR" INCIDESEC_F8_URL="$URL" INCIDESEC_CURL_SHIM="$SHIM" bash "$SCRIPT" "$@"; }
temporales() { ls -A "$DIR" | grep -cE '^\.(cab|tmp)\.|^vigencia\.tmp$'; }

echo "== 1-3: probar en salida normal"
correr probar > "$BASE/out1" 2> "$BASE/err1"; COD=$?
chequear "1 probar informa 200 para POLITICAS y ORDENES" 'grep -q "POLITICAS GET /politicas -> HTTP 200" "$BASE/out1" && grep -q "ORDENES GET /ordenes -> HTTP 200" "$BASE/out1"'
chequear "1 sin errores en stderr (ni 'variable sin asignar')" '[ ! -s "$BASE/err1" ]'
chequear "2 codigo de salida 0" '[ "$COD" = 0 ]'
chequear "3 sin temporales tras la salida normal" '[ "$(temporales)" = 0 ]'

echo "== 4: limpieza cuando hay error"
echo ok > "$BASE/modo"; printf '%s' "isc_0000000000000000000000.$(printf 'A%.0s' $(seq 1 43))" > "$DIR/ordenes.key"; chmod 600 "$DIR/ordenes.key"
correr probar > "$BASE/out2" 2> "$BASE/err2"; COD=$?
chequear "4 con una clave rechazada (401) sale con codigo 1" '[ "$COD" = 1 ] && grep -q "ORDENES GET /ordenes -> HTTP 401" "$BASE/out2"'
chequear "4 sin temporales tras un error" '[ "$(temporales)" = 0 ] && [ ! -s "$BASE/err2" ]'
cp "$BASE/ordenes.key" "$DIR/ordenes.key"; chmod 600 "$DIR/ordenes.key"
# `env ... bash` (y no la funcion `correr`) para que $! sea el PROCESO del guion: con una funcion en segundo plano TERM mataria solo el subshell.
echo lento > "$BASE/modo"; env INCIDESEC_CRED_DIR="$DIR" INCIDESEC_F8_URL="$URL" INCIDESEC_CURL_SHIM="$SHIM" bash "$SCRIPT" probar > "$BASE/out3" 2> "$BASE/err3" & PID=$!
CAB=""; for _ in $(seq 1 60); do CAB="$(ls -A "$DIR" | grep -E '^\.cab\.' | head -1)"; [ -n "$CAB" ] && break; sleep 0.1; done
chequear "4 durante la peticion existe un unico temporal .cab" '[ -n "$CAB" ]'
if [ "$PERMS_REALES" = 1 ] && [ -n "$CAB" ]; then chequear "5 el temporal .cab nace con permisos 600" '[ "$(stat -c %a "$DIR/$CAB")" = 600 ]'; else omitida "5 permisos del temporal" "sin permisos POSIX"; fi
if [ "$PERMS_REALES" = 1 ] && [ -r /proc/self/cmdline ] && [ -n "$CAB" ]; then
  chequear "6 la clave no aparece en la linea de ordenes de ningun proceso" '! grep -qaF -e "$KP" /proc/[0-9]*/cmdline 2>/dev/null'
else omitida "6 clave ausente de argv (/proc)" "sin /proc"; fi
kill -TERM "$PID" 2>/dev/null; wait "$PID" 2>/dev/null; COD=$?
chequear "4 TERM termina el guion con codigo 143 (no sigue ejecutando)" '[ "$COD" = 143 ]'
chequear "4 TERM deja el directorio sin temporales" '[ "$(temporales)" = 0 ]'
echo ok > "$BASE/modo"

echo "== 5: permisos conservados"
if [ "$PERMS_REALES" = 1 ]; then
  chequear "5 el directorio sigue 700 y las claves 600" '[ "$(stat -c %a "$DIR")" = 700 ] && [ "$(stat -c %a "$DIR/politicas.key")" = 600 ] && [ "$(stat -c %a "$DIR/ordenes.key")" = 600 ] && [ "$(stat -c %a "$DIR/ingesta.key")" = 600 ]'
else omitida "5 permisos 700/600" "sin permisos POSIX"; fi

echo "== 6: sin exposicion de claves"
correr probar > "$BASE/out4" 2> "$BASE/err4"; correr estado >> "$BASE/out4" 2>> "$BASE/err4"
chequear "6 ninguna clave en la salida ni en stderr de probar y estado" '! grep -qF -e "$KP" -e "$KO" -e "$KI" "$BASE/out4" "$BASE/err4" "$BASE/out1" "$BASE/out2" "$BASE/out3" "$BASE/err3"'

echo "== 7: curl real frente al adaptador (mismas opciones que usa probar)"
if command -v curl >/dev/null 2>&1; then
  printf 'X-Incidesec-Api-Key: %s\n' "$KP" > "$BASE/h"
  C1="$(curl -sS --max-time 20 --proto '=https,http' --max-redirs 0 -o /dev/null -w '%{http_code}' -H @"$BASE/h" "$URL/politicas")"
  C2="$(python3 -I "$SHIM" -sS --max-time 20 --proto '=https,http' --max-redirs 0 -o /dev/null -w '%{http_code}' -H @"$BASE/h" "$URL/politicas")"
  chequear "7 curl real y adaptador devuelven el mismo codigo (200)" '[ "$C1" = 200 ] && [ "$C2" = 200 ]'
else omitida "7 curl real" "curl no instalado"; fi

echo "== 8: enlaces simbolicos"
if [ "$PERMS_REALES" = 1 ]; then
  N0="$(wc -l < "$BASE/peticiones.log")"
  mv "$DIR/politicas.key" "$BASE/real_politicas.key"; ln -s "$BASE/real_politicas.key" "$DIR/politicas.key"
  correr estado > "$BASE/out5" 2>&1; E=$?; correr probar > "$BASE/out6" 2>&1; P=$?
  chequear "8 una clave que es enlace simbolico se rechaza (estado y probar fallan)" '[ "$E" != 0 ] && [ "$P" != 0 ] && grep -q "enlace simbolico" "$BASE/out5"'
  chequear "8 con enlace simbolico no se envia ninguna peticion" '[ "$(wc -l < "$BASE/peticiones.log")" = "$N0" ]'
  rm -f "$DIR/politicas.key"; mv "$BASE/real_politicas.key" "$DIR/politicas.key"
  ln -s "$DIR" "$BASE/cred_enlace"; INCIDESEC_CRED_DIR="$BASE/cred_enlace" bash "$SCRIPT" estado > "$BASE/out7" 2>&1; E=$?
  chequear "8 un directorio que es enlace simbolico se rechaza" '[ "$E" != 0 ] && grep -q "enlace simbolico" "$BASE/out7"'
else omitida "8 enlaces simbolicos" "sin permisos ni enlaces POSIX"; fi

echo "== 9: el patron defectuoso no vuelve"
chequear "9 ningun trap referencia variables locales (solo limpiar_temporales y exit N)" '! grep -nE "^[^#]*trap .*\\$" "$SCRIPT"'
chequear "9 set -u sigue activo" 'grep -q "^set -u$" "$SCRIPT"'

echo
echo "RESULTADO: $BIEN correctas, $MAL fallos, $OMIT omitidas (permisos POSIX reales: $([ "$PERMS_REALES" = 1 ] && echo si || echo NO))"
[ "$MAL" = 0 ]
