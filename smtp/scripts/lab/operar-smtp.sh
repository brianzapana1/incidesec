#!/usr/bin/env bash
# Operacion DIARIA del servidor SMTP Java de IncideSec en Ubuntu (laboratorio), SIN root, con cola y buzones PERSISTENTES entre reinicios.
# No instala, no compila, no descarga, no migra, no toca el firewall ni Wazuh. Las 3 claves (INGESTA, POLITICAS, ORDENES) se leen de
# ~/.config/incidesec/smtp/*.key (credenciales-smtp.sh) y solo llegan al ENTORNO del proceso Java: nunca van en argumentos, logs ni Git.
#
# Uso:  bash smtp/scripts/lab/operar-smtp.sh <orden>
#   iniciar     lanza el SMTP en segundo plano (nohup, pid guardado). Si ya vive o el puerto ya escucha, NO duplica.
#   primer-plano  (systemd) Java como proceso principal de la unidad: supervisado y reiniciado por systemd; sin duplicados
#   detener     SIGTERM al SMTP de este script (apagado ordenado; la cola y el Maildir se conservan)
#   estado      proceso, puerto y direccion de escucha, cola por estado, Maildir, claves, backend de Windows. Codigo 0 = SMTP vivo y escuchando
#   logs [N]    ultimas N lineas (40) del registro; `logs -f` sigue en vivo (Ctrl+C sale)
#   enviar [--de X] [--para Y[,Z]] [--asunto T] [--texto T] [--tipo legitimo|phishing|spam]   envia UN correo al SMTP local (python3 smtplib); todo es elegible. Sin opciones: legitimo
#               a buzon@lab.invalid. Antes del DATA va un sobre real (MAIL FROM/RCPT TO): el remitente es SIMULADO (no hay DNS/Internet), todo lo demas es real. Use contenido inocuo.
#               250 = aceptado y en cola durable, NO entregado. Un destinatario fuera de INCIDESEC_SMTP_DESTINATARIOS da 550 (antirelay).
#               El tipo solo cambia el TEXTO; lo que IncideSec decida (entregar/retener/bloquear) depende de las politicas y del modelo (BORRADOR).
#   buzon       lista el Maildir con el visor del propio JAR (VisorBuzon)
#   descubrir   SOLO LECTURA: busca colas y buzones anteriores (F8, /var/lib/incidesec, ~/incidesec-lab) y cuenta mensajes
#   config      imprime la configuracion efectiva y el comando java real (sin claves)
# Variables opcionales (todas NO secretas):
#   INCIDESEC_SMTP_JAR        ruta del JAR (por defecto el mas reciente de smtp/target/incidesec-smtp-*.jar)
#   INCIDESEC_LAB_DIR         raiz de datos (por defecto ~/incidesec-lab/smtp: cola/, buzones/, logs/, smtp.pid)
#   INCIDESEC_COLA, INCIDESEC_BUZONES   sustituyen cola y buzones (para ADOPTAR a proposito una cola existente)
#   INCIDESEC_SMTP_PUERTO     2530 por defecto (>1024: no requiere root)
#   INCIDESEC_F8_URL          URL de ingesta del backend vista DESDE Ubuntu (tunel inverso): http://127.0.0.1:18080/api/ingesta/correo
#   INCIDESEC_CRED_DIR        directorio de claves (~/.config/incidesec/smtp)
set -u
[ "$(id -u)" -ne 0 ] || { echo "No ejecute el SMTP como root: use su usuario normal (el puerto 2530 no lo necesita)." >&2; exit 2; }
AQUI=$(cd "$(dirname "$0")" && pwd); REPO=$(cd "$AQUI/../../.." && pwd)
LAB="${INCIDESEC_LAB_DIR:-$HOME/incidesec-lab/smtp}"
COLA="${INCIDESEC_COLA:-$LAB/cola}"; BUZ="${INCIDESEC_BUZONES:-$LAB/buzones}"; LOGS="$LAB/logs"; PIDF="$LAB/smtp.pid"; LOG="$LOGS/smtp.log"
PUERTO="${INCIDESEC_SMTP_PUERTO:-2530}"
URL="${INCIDESEC_F8_URL:-http://127.0.0.1:18080/api/ingesta/correo}"
CRED="${INCIDESEC_CRED_DIR:-$HOME/.config/incidesec/smtp}"
ZONA="$REPO/smtp/scripts/zona-laboratorio.txt"
DEST="${INCIDESEC_SMTP_DESTINATARIOS:-buzon@lab.invalid,postmaster@lab.invalid,admin@laboratorio-a.test,ventas@laboratorio-a.test,contabilidad@laboratorio-a.test,soporte@laboratorio-a.test,proveedor@laboratorio-a.test}"

jar() { [ -n "${INCIDESEC_SMTP_JAR:-}" ] && { echo "$INCIDESEC_SMTP_JAR"; return; }; ls -t "$REPO"/smtp/target/incidesec-smtp-*.jar 2>/dev/null | grep -v -- '-sources\|-javadoc\|original' | head -1; }
es_smtp() { [ -n "${1:-}" ] && kill -0 "$1" 2>/dev/null && tr '\0' ' ' < "/proc/$1/cmdline" 2>/dev/null | grep -q 'incidesec-smtp'; }
pid_vivo() { local p; p=$(cat "$PIDF" 2>/dev/null) && es_smtp "$p" && echo "$p"; }
escucha() { ss -ltnH 2>/dev/null | awk '{print $4}' | grep -E "[:.]$PUERTO\$"; }
args() { echo "--puerto=$PUERTO --directorio-cola=$COLA --buzones=$BUZ --dns-zona=$ZONA --destinatarios=$DEST --incidesec-url=$URL --evaluacion-obligatoria=true --integracion-intervalo-ms=2000"; }

cmd_config() {
  local j; j=$(jar)
  cat <<E
JAR              : ${j:-<NO ENCONTRADO: compile con  mvn -B -ntp -f smtp/pom.xml clean verify>}
SHA-256 del JAR  : $( [ -n "$j" ] && sha256sum "$j" | cut -d' ' -f1 )
Puerto / escucha : $PUERTO en 127.0.0.1 (solo loopback: sin --escucha el servidor no se abre a la red)
Cola durable     : $COLA
Maildir          : $BUZ
Logs             : $LOG
Pid              : $PIDF
Backend (tunel)  : $URL
Destinatarios    : $DEST  (los demas dan 550: proteccion antirelay)
Claves           : $CRED/{ingesta,politicas,ordenes}.key (entorno del proceso; nunca en argumentos)
Comando real     : java -jar ${j:-<jar>} $(args)
E
}

cmd_iniciar() {
  local j p; j=$(jar)
  [ -n "$j" ] && [ -f "$j" ] || { echo "No hay JAR del SMTP. Compile (no descarga nada nuevo si Maven ya tiene sus dependencias):  mvn -B -ntp -f smtp/pom.xml clean verify" >&2; exit 2; }
  command -v java >/dev/null || { echo "No hay java en el PATH (se necesita Java 21)." >&2; exit 2; }
  if p=$(pid_vivo); then echo "SMTP ya activo (pid $p): no se duplica."; return 0; fi
  # Un solo consumidor por fuente: otro SMTP de IncideSec vivo (aunque sea en otro puerto o lanzado a mano, p. ej. una corrida F8) usaria las MISMAS claves y ordenes.
  local otros; otros=$(pgrep -f 'incidesec-smtp.*\.jar' | grep -vx "$(cat "$PIDF" 2>/dev/null || echo 0)" | tr '
' ' ')
  [ -z "$otros" ] || { echo "Ya hay OTRO proceso SMTP de IncideSec (pid $otros): no se arranca un segundo consumidor. Revise: pgrep -af 'incidesec-smtp'; si es una corrida anterior, detengala usted." >&2; exit 2; }
  if escucha >/dev/null; then echo "El puerto $PUERTO ya esta en uso por OTRO proceso: no se arranca (no se termina nada ajeno). Vea: ss -ltnp 'sport = :$PUERTO'" >&2; exit 2; fi
  bash "$AQUI/credenciales-smtp.sh" estado >/dev/null 2>&1 || { echo "Las claves SMTP faltan o tienen permisos/forma incorrectos: bash smtp/scripts/lab/credenciales-smtp.sh estado  (y  configurar  la primera vez)" >&2; exit 78; }
  mkdir -p "$COLA" "$BUZ" "$LOGS" && chmod 700 "$LAB" "$COLA" "$BUZ" "$LOGS" 2>/dev/null
  local f k; for a in ingesta politicas ordenes; do f="$CRED/$a.key"; [ -r "$f" ] || { echo "falta $f" >&2; exit 78; }; done
  # Las claves se exportan SOLO dentro de este subproceso; java las hereda en su entorno. No hay secretos en argv (ps/cmdline).
  ( export INCIDESEC_SMTP_CLAVE_INGESTA="$(cat "$CRED/ingesta.key")" INCIDESEC_SMTP_CLAVE_POLITICAS="$(cat "$CRED/politicas.key")" INCIDESEC_SMTP_CLAVE_ORDENES="$(cat "$CRED/ordenes.key")"
    # shellcheck disable=SC2046
    nohup java -jar "$j" $(args) >> "$LOG" 2>&1 < /dev/null &
    echo $! > "$PIDF" )
  for _ in $(seq 1 30); do sleep 1; escucha >/dev/null && break; p=$(cat "$PIDF" 2>/dev/null); es_smtp "$p" || { echo "El SMTP termino al arrancar. Ultimas lineas del registro:" >&2; tail -n 15 "$LOG" >&2; rm -f "$PIDF"; exit 3; }; done
  escucha >/dev/null && echo "SMTP ACTIVO (pid $(cat "$PIDF")) escuchando en $(escucha | head -1). Registro: $LOG" || { echo "No abrio el puerto $PUERTO en 30 s; revise: bash $0 logs" >&2; exit 3; }
}

cmd_detener() {
  local p; p=$(pid_vivo) || { echo "El SMTP (de este script) ya estaba parado."; rm -f "$PIDF"; return 0; }
  echo "SIGTERM al SMTP (pid $p): apagado ordenado; la cola y el Maildir se conservan."
  kill -TERM "$p"; for _ in $(seq 1 20); do es_smtp "$p" || { rm -f "$PIDF"; echo "SMTP detenido."; return 0; }; sleep 1; done
  echo "Sigue vivo tras 20 s. NO se fuerza (kill -9 no es un apagado ordenado): revise  bash $0 logs" >&2; exit 1
}

cmd_estado() {
  local mal=0 p c n code
  if p=$(pid_vivo); then echo "OK    proceso SMTP        vivo (pid $p, usuario $(ps -o user= -p "$p"))"; else echo "FALLA proceso SMTP        no corre (inicie con: bash $0 iniciar)"; mal=1; fi
  if c=$(escucha); then echo "OK    puerto $PUERTO         escucha en $(echo "$c" | head -1)$(echo "$c" | grep -qE '^(127\.0\.0\.1|\[::1\]|\[::ffff:127\.0\.0\.1\]):' || echo '  <-- NO es loopback: revise la configuracion')"; else echo "FALLA puerto $PUERTO         no escucha"; mal=1; fi
  if [ -d "$COLA" ]; then n=$(find "$COLA" -type f 2>/dev/null | wc -l); echo "INFO  cola durable        $COLA ($n archivos)"; else echo "INFO  cola durable        todavia no existe ($COLA): se crea al iniciar"; fi
  if [ -d "$BUZ" ]; then n=$(find "$BUZ" -path '*/new/*' -type f 2>/dev/null | wc -l); echo "INFO  Maildir             $BUZ ($n mensajes en new/ = entregados)"; else echo "INFO  Maildir             todavia no existe ($BUZ)"; fi
  bash "$AQUI/credenciales-smtp.sh" estado >/dev/null 2>&1 && echo "OK    claves SMTP         presentes, 600/700" || echo "FALLA claves SMTP         bash smtp/scripts/lab/credenciales-smtp.sh estado"
  code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 4 "${URL%/api/*}/api/auth/me" 2>/dev/null || true)
  [ "$code" = 401 ] && echo "OK    backend (tunel)     responde 401 de IncideSec en ${URL%/api/*}" || echo "INFO  backend (tunel)     sin respuesta ($code): abra el tunel inverso desde Windows (iniciar-local.bat distribuido). Sin backend el SMTP ACEPTA (250) pero el correo queda PENDIENTE_EVALUACION: no se entrega."
  return $mal
}

cmd_logs() { [ -f "$LOG" ] || { echo "no hay registro todavia: $LOG"; return 1; }; if [ "${1:-}" = "-f" ]; then tail -n 20 -f "$LOG"; else tail -n "${1:-40}" "$LOG"; fi; }

cmd_enviar() {
  command -v python3 >/dev/null || { echo "falta python3" >&2; exit 2; }
  escucha >/dev/null || { echo "El SMTP no escucha en $PUERTO: bash $0 iniciar" >&2; exit 1; }
  local de="prueba@remitente.example" para="buzon@lab.invalid" asunto="" texto="" tipo="legitimo"
  [ $# -gt 0 ] && [ "${1#--}" = "$1" ] && { para="$1"; shift; [ $# -gt 0 ] && [ "${1#--}" = "$1" ] && { tipo="$1"; shift; }; }   # compatibilidad: enviar [destino] [tipo]
  while [ $# -gt 0 ]; do case "$1" in --de) de="${2:?falta valor}"; shift 2;; --para) para="${2:?falta valor}"; shift 2;; --asunto) asunto="${2:?falta valor}"; shift 2;; --texto) texto="${2:?falta valor}"; shift 2;; --tipo) tipo="${2:?falta valor}"; shift 2;; *) echo "opcion desconocida: $1 (vea: bash $0)" >&2; exit 2;; esac; done
  python3 -I - "$PUERTO" "$de" "$para" "$asunto" "$texto" "$tipo" <<'PY'
import smtplib, sys, time, email.message, email.utils
puerto, de, para, asunto, texto, tipo = int(sys.argv[1]), *sys.argv[2:6], sys.argv[6]
TEXTOS = {
    "legitimo": ("Reunion de seguimiento", "Hola, te confirmo la reunion de seguimiento del jueves a las 10:00 en la sala 2. Saludos."),
    "phishing": ("URGENTE: verifique su cuenta", "Estimado usuario, su cuenta sera suspendida en 24 horas. Para evitarlo responda a este mensaje con su usuario y contrasena para verificar su identidad. (Texto sintetico de prueba; no hay enlaces.)"),
    "spam": ("Oferta unica solo hoy", "GANE DINERO RAPIDO!!! Oferta increible, compre ahora y reciba un 90% de descuento. Responda YA. (Texto sintetico de prueba; no hay enlaces.)"),
}
if tipo not in TEXTOS: sys.exit("tipo no valido: legitimo | phishing | spam")
a0, c0 = TEXTOS[tipo]
destinos = [x.strip() for x in para.split(",") if x.strip()]
m = email.message.EmailMessage()
m["From"] = de; m["To"] = ", ".join(destinos); m["Subject"] = asunto or (a0 + " [" + time.strftime("%H:%M:%S") + "]"); m["Message-ID"] = email.utils.make_msgid(domain="cliente.lab.invalid"); m["Date"] = email.utils.formatdate(localtime=True)
m.set_content(texto or c0)
with smtplib.SMTP("127.0.0.1", puerto, timeout=20) as s:
    s.ehlo("cliente.lab.invalid")
    try:
        r = s.send_message(m, from_addr=de, to_addrs=destinos)
    except smtplib.SMTPRecipientsRefused as e:
        print("RECHAZADO por el SMTP (antirelay: el destinatario no esta en INCIDESEC_SMTP_DESTINATARIOS):", {k: v[0] for k, v in e.recipients.items()}); sys.exit(1)
    print("De:", de, "| Para:", ", ".join(destinos), "| Asunto:", m["Subject"], "| Message-ID:", m["Message-ID"])
    print("Aceptado por el SMTP (250 llega ANTES de la decision de IncideSec). Rechazados por destinatario:", r or "ninguno")
PY
  echo "250 = el mensaje esta en la COLA DURABLE. Entrega efectiva: solo cuando IncideSec decide ENTREGAR y aparece en $BUZ/<buzon>/new/."
}

cmd_buzon() {
  local j; j=$(jar); [ -n "$j" ] || { echo "no hay JAR" >&2; exit 2; }
  for b in $(echo "$DEST" | tr ',' ' '); do echo "== $b"; java -cp "$j" com.incidesec.smtp.entrega.VisorBuzon "$BUZ" "$b" 2>&1 | head -40; done
}

cmd_descubrir() {
  echo "== Rutas candidatas (SOLO LECTURA; no se crea ni se mueve nada)"
  local d n
  for d in /var/lib/incidesec/buzones /var/lib/incidesec/cola "$HOME/incidesec-lab/smtp/buzones" "$HOME/incidesec-lab/smtp/cola"; do
    if [ -d "$d" ]; then echo "existe   $d ($(find "$d" -type f 2>/dev/null | wc -l) archivos)"; else echo "no existe $d"; fi
  done
  echo "== Corridas F8 y similares bajo ~/incidesec-lab (F8 usa mktemp: cola y buzones se borran al terminar bien y SE CONSERVAN si la corrida fallo)"
  find "$HOME/incidesec-lab" -maxdepth 4 -type d \( -name buzones -o -name cola -o -name conservado \) 2>/dev/null | while read -r d; do
    echo "$d  -> $(find "$d" -type f 2>/dev/null | wc -l) archivos, $(find "$d" -path '*/new/*' -type f 2>/dev/null | wc -l) en new/"
  done
  ls -d "$HOME"/incidesec-lab/f8-* 2>/dev/null | head -20
  echo "== Proceso y unidad systemd"
  pgrep -af 'incidesec-smtp.*jar' | sed 's/INCIDESEC_SMTP_CLAVE_[A-Z]*=[^ ]*/<oculto>/g' || echo "ningun proceso SMTP"
  { systemctl --user is-active --quiet incidesec-smtp.service 2>/dev/null && echo "unidad de usuario incidesec-smtp.service: active"; } || { systemctl list-unit-files 'incidesec-smtp.service' --no-legend 2>/dev/null | grep -q . && systemctl is-active incidesec-smtp; } || echo "sin unidad incidesec-smtp.service activa (arranque por operar-smtp.sh)"
  echo "== Nota: una cola F8 antigua pertenece a OTRA base/backend; adoptarla (INCIDESEC_COLA=...) enviaria sus pendientes al backend actual. No lo haga sin revisar."
}

# S100: PRIMER PLANO para systemd (Type=simple + Restart=on-failure). A diferencia de `iniciar` (nohup + pidfile), aqui el proceso Java REEMPLAZA a este shell (exec):
# es el proceso principal de la unidad, systemd lo supervisa y lo reinicia si muere (SIGKILL, caida, memoria) y `systemctl stop` le envia SIGTERM (apagado ordenado, igual que `detener`).
# Mismas protecciones que `iniciar`: JAR, java, un solo consumidor (si hay OTRO SMTP de IncideSec vivo, manual o nohup, NO arranca: sin duplicados), puerto libre y claves validas.
# No toca la cola durable ni el Maildir. Uso normal: lo lanza la unidad (escenarios/01-local/ubuntu/systemd/incidesec-smtp.service); a mano sirve para depurar.
cmd_primer_plano() {
  local j; j=$(jar)
  [ -n "$j" ] && [ -f "$j" ] || { echo "No hay JAR del SMTP. Compile:  mvn -B -ntp -f smtp/pom.xml clean verify" >&2; exit 2; }
  command -v java >/dev/null || { echo "No hay java en el PATH (se necesita Java 21)." >&2; exit 2; }
  local otros; otros=$(pgrep -f 'incidesec-smtp.*\.jar' | tr '\n' ' ')
  [ -z "${otros// /}" ] || { echo "Ya hay un proceso SMTP de IncideSec (pid $otros): no se arranca un segundo consumidor. Detengalo antes (bash $0 detener) o deje que lo supervise la unidad." >&2; exit 2; }
  if escucha >/dev/null; then echo "El puerto $PUERTO ya esta en uso por OTRO proceso: no se arranca (no se termina nada ajeno)." >&2; exit 2; fi
  bash "$AQUI/credenciales-smtp.sh" estado >/dev/null 2>&1 || { echo "Las claves SMTP faltan o tienen permisos/forma incorrectos: bash smtp/scripts/lab/credenciales-smtp.sh estado" >&2; exit 78; }
  mkdir -p "$COLA" "$BUZ" "$LOGS" && chmod 700 "$LAB" "$COLA" "$BUZ" "$LOGS" 2>/dev/null
  local a f; for a in ingesta politicas ordenes; do f="$CRED/$a.key"; [ -r "$f" ] || { echo "falta $f" >&2; exit 78; }; done
  export INCIDESEC_SMTP_CLAVE_INGESTA="$(cat "$CRED/ingesta.key")" INCIDESEC_SMTP_CLAVE_POLITICAS="$(cat "$CRED/politicas.key")" INCIDESEC_SMTP_CLAVE_ORDENES="$(cat "$CRED/ordenes.key")"
  echo $$ > "$PIDF"   # tras exec, $$ sera el PID de Java: `estado` lo reconoce
  # shellcheck disable=SC2046
  exec java -jar "$j" $(args) >> "$LOG" 2>&1
}

c="${1:-ayuda}"; shift || true
case "$c" in
  iniciar) cmd_iniciar ;; primer-plano) cmd_primer_plano ;; detener) cmd_detener ;; estado) cmd_estado ;; logs) cmd_logs "$@" ;; enviar) cmd_enviar "$@" ;;
  buzon) cmd_buzon ;; descubrir) cmd_descubrir ;; config) cmd_config ;;
  *) sed -n '2,22p' "$0" ;;
esac
