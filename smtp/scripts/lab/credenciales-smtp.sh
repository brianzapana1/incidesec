#!/usr/bin/env bash
# Credenciales PERSISTENTES del SMTP propio en Ubuntu (laboratorio). Las 3 claves (INGESTA, POLITICAS, ORDENES) viven en archivos privados FUERA del
# repositorio y se cargan al entorno SOLO del proceso que se lanza (no van en argumentos, ni en logs, ni en Git). NO regenera nada: las claves se
# crean en IncideSec (React) y aqui solo se guardan, comprueban y sustituyen.
#
# Uso:  bash credenciales-smtp.sh configurar [AMBITO...]   pide cada clave con read -rs, la valida y la guarda (600) en un directorio 700
#       bash credenciales-smtp.sh estado                    permisos, forma y vigencia declarada (no imprime claves)       [salida 0 = todo bien]
#       bash credenciales-smtp.sh probar                    GET /politicas y /ordenes con las claves (200 = vigentes; 401 = invalida/revocada/caducada)
#       bash credenciales-smtp.sh ejecutar [-- orden...]    carga las 3 en el entorno del hijo y ejecuta (por defecto validar-f8-real.sh)
#       bash credenciales-smtp.sh vigencia AMBITO AAAA-MM-DD  corrige SOLO la fecha de vencimiento declarada (no toca la clave)
#       bash credenciales-smtp.sh rotar AMBITO              sustituye una clave conservando la anterior como .prev (recuperable)
#       bash credenciales-smtp.sh recuperar AMBITO          vuelve a la clave anterior (.prev)
#       bash credenciales-smtp.sh descartar-prev AMBITO     borra la .prev cuando la nueva ya funciona (probar -> 200)
# Variables opcionales: INCIDESEC_CRED_DIR (por defecto ~/.config/incidesec/smtp), INCIDESEC_F8_URL, INCIDESEC_CURL_SHIM (por defecto el curl_shim.py del repositorio).
# Permisos 600/700 limitan QUIEN LEE el archivo en este equipo; NO cifran: root y quien tenga el disco los leen. Cifrado en reposo: ver el servicio systemd.
set -u
umask 077
# Archivos temporales que pueden contener una clave: se registran en TEMPORALES (variable GLOBAL) y un unico trap EXIT los borra al terminar, sea cual sea la
# salida. NO usar `trap '... $variable_local ...'` dentro de una funcion: el trap EXIT pertenece al proceso, y al salir la `local` ya no existe (con set -u:
# "variable sin asignar" y el borrado no ocurre). INT/TERM/HUP terminan el guion (exit) para que se ejecute el trap EXIT; antes el manejador seguia el guion.
TEMPORALES=()
limpiar_temporales() { local t; for t in ${TEMPORALES[@]+"${TEMPORALES[@]}"}; do rm -f -- "$t"; done; return 0; }
trap limpiar_temporales EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
DIR="${INCIDESEC_CRED_DIR:-$HOME/.config/incidesec/smtp}"
URL="${INCIDESEC_F8_URL:-http://127.0.0.1:18080/api/ingesta/correo}"
SHIM="${INCIDESEC_CURL_SHIM:-$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/../curl_shim.py}"   # el repositorio ya lo trae (smtp/scripts/curl_shim.py): no hace falta copiarlo a ~/lab-bin
TODOS=(INGESTA POLITICAS ORDENES)
FORMA='^isc_[A-Za-z0-9]{16,32}\.[A-Za-z0-9_-]{43}$'

archivo() { echo "$DIR/$(echo "$1" | tr '[:upper:]' '[:lower:]').key"; }
ambito_valido() { case "$1" in INGESTA|POLITICAS|ORDENES) return 0 ;; *) echo "ambito no valido: $1 (INGESTA|POLITICAS|ORDENES)"; return 1 ;; esac; }
preparar() { mkdir -p "$DIR" && chmod 700 "$DIR" && [ "$(stat -c %a "$DIR")" = "700" ] || { echo "no se pudo dejar $DIR con permisos 700"; exit 2; }; }

guardar() { # $1 = ambito; lee la clave sin eco; la sustituye de forma atomica conservando la anterior como .prev
  local a="$1" f c tmp
  f=$(archivo "$a")
  printf 'Clave %s (se teclea sin eco; vacio = omitir): ' "$a" >&2
  IFS= read -rs c; echo >&2
  [ -z "$c" ] && { echo "  $a omitida" >&2; return 0; }
  [[ "$c" =~ $FORMA ]] || { echo "  forma invalida para $a (isc_<id>.<43 caracteres>): no se guarda nada" >&2; unset c; return 1; }
  tmp=$(mktemp "$DIR/.tmp.XXXXXX") || return 1
  TEMPORALES+=("$tmp")
  printf '%s' "$c" > "$tmp"; chmod 600 "$tmp"; unset c
  if [ -f "$f" ]; then cp -p "$f" "$f.prev" && chmod 600 "$f.prev" || { echo "  no se pudo conservar la clave anterior (.prev): no se sustituye nada" >&2; rm -f "$tmp"; return 1; }; fi
  mv -f "$tmp" "$f"                       # atomico en el mismo sistema de archivos
  echo "  $a guardada ($f, 600)" >&2
  printf 'Fecha de vencimiento de %s segun IncideSec (AAAA-MM-DD; vacio = no registrar): ' "$a" >&2
  local fecha; IFS= read -r fecha
  TEMPORALES+=("$DIR/vigencia.tmp")
  # Una clave NUEVA nunca hereda la fecha de la anterior: sin fecha valida, la entrada vieja se elimina ("vigencia no registrada" en lugar de una fecha desactualizada).
  if [[ "$fecha" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]]; then
    { grep -v "^$a=" "$DIR/vigencia.txt" 2>/dev/null; echo "$a=$fecha"; } > "$DIR/vigencia.tmp" && mv -f "$DIR/vigencia.tmp" "$DIR/vigencia.txt"; chmod 600 "$DIR/vigencia.txt"
  elif [ -f "$DIR/vigencia.txt" ]; then
    { grep -v "^$a=" "$DIR/vigencia.txt" 2>/dev/null || true; } > "$DIR/vigencia.tmp" && mv -f "$DIR/vigencia.tmp" "$DIR/vigencia.txt"; chmod 600 "$DIR/vigencia.txt"
  fi
}

cmd_configurar() {
  preparar
  local lista=("$@"); [ ${#lista[@]} -eq 0 ] && lista=("${TODOS[@]}")
  for a in "${lista[@]}"; do ambito_valido "$a" || exit 1; guardar "$a" || exit 1; done
  cmd_estado
}

cmd_estado() {
  local mal=0 a f perm c hoy venc dias
  [ -d "$DIR" ] || { echo "no existe $DIR: ejecute 'configurar'"; return 1; }
  [ "$(stat -c %a "$DIR")" = "700" ] || { echo "PROBLEMA: $DIR no tiene permisos 700"; mal=1; }
  [ -L "$DIR" ] && { echo "PROBLEMA: $DIR es un enlace simbolico"; mal=1; }
  [ "$(stat -c %u "$DIR")" = "$(id -u)" ] || { echo "PROBLEMA: $DIR no pertenece a este usuario"; mal=1; }
  hoy=$(date +%s)
  for a in "${TODOS[@]}"; do
    f=$(archivo "$a")
    if [ ! -f "$f" ]; then echo "$a: FALTA"; mal=1; continue; fi
    if [ -L "$f" ]; then echo "PROBLEMA: $f es un enlace simbolico (no se acepta)"; mal=1; continue; fi
    [ "$(stat -c %u "$f")" = "$(id -u)" ] || { echo "PROBLEMA: $f no pertenece a este usuario"; mal=1; }
    perm=$(stat -c %a "$f"); c=$(cat "$f")
    [[ "$c" =~ $FORMA ]] && forma=OK || { forma="FORMA INVALIDA"; mal=1; }
    unset c
    [ "$perm" = "600" ] || { echo "PROBLEMA: $f tiene permisos $perm (se esperaba 600)"; mal=1; }
    venc=$(grep "^$a=" "$DIR/vigencia.txt" 2>/dev/null | cut -d= -f2)
    if [ -n "$venc" ]; then
      dias=$(( ( $(date -d "$venc" +%s) - hoy ) / 86400 ))
      if [ "$dias" -lt 0 ]; then vig="CADUCADA ($venc)"; mal=1; elif [ "$dias" -le 30 ]; then vig="vence en $dias dias ($venc): ROTAR"; else vig="vigente hasta $venc ($dias dias)"; fi
    else vig="vigencia no registrada"; fi
    echo "$a: presente, permisos $perm, forma $forma, $vig$( [ -f "$f.prev" ] && echo ', con .prev pendiente de descartar')"
  done
  return $mal
}

cmd_probar() {
  cmd_estado >/dev/null || { echo "corrija 'estado' antes de probar"; return 1; }
  [ -f "$SHIM" ] || { echo "falta $SHIM (curl_shim.py)"; return 1; }
  local a ruta cab cod r=0
  for par in "POLITICAS /politicas" "ORDENES /ordenes"; do
    a=${par%% *}; ruta=${par#* }
    cab=$(mktemp "$DIR/.cab.XXXXXX") || { echo "no se pudo crear un archivo temporal en $DIR"; return 1; }
    TEMPORALES+=("$cab")
    printf 'X-Incidesec-Api-Key: %s\n' "$(cat "$(archivo "$a")")" > "$cab"
    cod=$(python3 -I "$SHIM" -sS --max-time 20 --proto '=https,http' --max-redirs 0 -o /dev/null -w '%{http_code}' -H @"$cab" "$URL$ruta"); rm -f "$cab"
    echo "$a GET $ruta -> HTTP $cod$( [ "$cod" = 200 ] && echo ' (vigente y fuente activa)' || echo ' (revisar: 401 = clave invalida, revocada, caducada o fuente inactiva; 000 = sin canal)')"
    [ "$cod" = 200 ] || r=1
  done
  echo "INGESTA no tiene GET seguro: se comprueba con el paso 4 de validar-f8-real.sh (POST /evaluaciones)."
  return $r
}

cmd_ejecutar() {
  cmd_estado >/dev/null || { cmd_estado; echo "no se lanza: corrija las credenciales"; return 1; }
  [ "${1:-}" = "--" ] && shift
  local orden=("$@"); [ ${#orden[@]} -eq 0 ] && orden=(bash smtp/scripts/validar-f8-real.sh)
  # El entorno se carga solo en este subproceso (y sus hijos); no hay secretos en argv ni en el historial.
  ( for a in "${TODOS[@]}"; do export "INCIDESEC_SMTP_CLAVE_$a=$(cat "$(archivo "$a")")"; done
    export INCIDESEC_F8_URL="$URL"; exec "${orden[@]}" )
}

cmd_rotar() {
  ambito_valido "${1:-}" || exit 1; preparar
  if guardar "$1"; then cmd_estado; echo "Pruebe con 'probar'; si falla, 'recuperar $1'; si funciona, 'descartar-prev $1'."; else exit 1; fi
}
cmd_recuperar() { ambito_valido "${1:-}" || exit 1; local f; f=$(archivo "$1"); [ -f "$f.prev" ] || { echo "no hay .prev"; exit 1; }; mv -f "$f.prev" "$f" && echo "restaurada la clave anterior de $1"; }
cmd_descartar() { ambito_valido "${1:-}" || exit 1; rm -f "$(archivo "$1").prev" && echo "descartada la .prev de $1 (rm no es borrado seguro en discos con journaling)"; }

# Corrige SOLO la fecha de vencimiento declarada (metadato local); no toca ninguna clave.
cmd_vigencia() {
  ambito_valido "${1:-}" || exit 1
  [[ "${2:-}" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || { echo "uso: vigencia AMBITO AAAA-MM-DD"; exit 1; }
  preparar; TEMPORALES+=("$DIR/vigencia.tmp")
  { grep -v "^$1=" "$DIR/vigencia.txt" 2>/dev/null || true; echo "$1=$2"; } > "$DIR/vigencia.tmp" && mv -f "$DIR/vigencia.tmp" "$DIR/vigencia.txt"; chmod 600 "$DIR/vigencia.txt"
  echo "vigencia de $1 registrada: $2 (la clave no se modifico)"
}

c="${1:-ayuda}"; shift || true
case "$c" in
  configurar) cmd_configurar "$@" ;; estado) cmd_estado ;; probar) cmd_probar ;; ejecutar) cmd_ejecutar "$@" ;;
  vigencia) cmd_vigencia "$@" ;; rotar) cmd_rotar "$@" ;; recuperar) cmd_recuperar "$@" ;; descartar-prev) cmd_descartar "$@" ;;
  *) sed -n '2,15p' "$0" ;;
esac
