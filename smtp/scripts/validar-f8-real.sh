#!/usr/bin/env bash
# Validacion F8 REAL: SMTP propio en Ubuntu -> backend IncideSec REAL (Spring Boot + PostgreSQL Incidesec_test) -> FastAPI
# (IA 1: TF-IDF+LinearSVC) -> motor determinista (motor-correo-v2) -> veredicto -> entrega Maildir. Nexo (Ollama/Qwen) solo EXPLICA la decision despues, sin
# afectar al veredicto. Distinto de los guiones F2-F4 y F5-F7. La cola SMTP conserva PENDIENTE_EVALUACION tanto si IncideSec aun no decidio como si la
# evaluacion quedo INCIERTA (fallo cerrado: IA 1 se abstuvo o no estuvo disponible): el SMTP no puede distinguirlas; Windows si (verificar-f8.ps1).
# Uso, desde el clon:  bash smtp/scripts/validar-f8-real.sh
#
# PRECONDICIONES (el guion FALLA si no puede comprobarlas; NUNCA arranca un backend simulado):
#   INCIDESEC_F8_URL            URL de /api/ingesta/correo del backend REAL. HTTPS, o http://127.0.0.1:<puerto> si llega por
#                               un tunel privado autorizado (p. ej. ssh -L 18080:127.0.0.1:8080 <windows>): asi la clave no
#                               sale del canal cifrado. Ver docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/23_F8_VALIDACION_REAL.md.
#   INCIDESEC_SMTP_CLAVE_INGESTA, _POLITICAS, _ORDENES   las tres claves de la fuente CORREO creadas en IncideSec (React).
#                               Cargarlas con `read -rs` (sin eco, fuera del historial); el guion nunca las imprime.
#   Backend con F8 desplegado y V10 aplicada en Incidesec_test, fuente con evaluacionObligatoria=true, FastAPI con los
#   modelos de correo y Ollama con el modelo autorizado (lo comprueba IncideSec; aqui se comprueba que responde F8).
#   ESPERA_SEGUNDOS (opcional, 900): cuanto esperar los veredictos (IA 1 es rapida; el tope cubre reintentos y la espera si IA 1 esta ocupada).
#
# - Solo loopback para el SMTP (127.0.0.1:2530); mensajes SINTETICOS (escenarios_f8.py); no se envia nada a terceros.
# - DNS de laboratorio (F7). La resolucion DNS real es de F9.
# - Evidencias en ~/incidesec-lab/evidencias/f8/<fecha>-<commit>/ (ids.tsv se lleva a Windows para verificar la BD).
# - Solo termina procesos que arranco el propio guion (PID comprobado). SIGKILL de un proceso NO es un corte de energia.
set -u

RAIZ=$(git rev-parse --show-toplevel) || { echo "ejecutar dentro del clon de IncideSec"; exit 2; }
cd "$RAIZ" || exit 2
COMMIT=$(git rev-parse --short HEAD)
FECHA=$(date +%Y%m%d-%H%M%S)
EVID="$HOME/incidesec-lab/evidencias/f8/$FECHA-$COMMIT"
mkdir -p "$EVID"
LAB=$(mktemp -d "$HOME/incidesec-lab/f8-XXXXXXXX")
chmod 700 "$LAB"
COLA="$LAB/cola"
BUZONES="$LAB/buzones"
ESC="$RAIZ/smtp/scripts"
PUERTO=2530
ESPERA=${ESPERA_SEGUNDOS:-900}
FALLOS=0
PID=""

exec > >(tee "$EVID/resumen.txt") 2>&1

paso() { echo; echo "=== $1 ==="; }
resultado() {
  if [ "$2" = "OK" ]; then echo "RESULTADO $1: OK"; else echo "RESULTADO $1: FALLO ($3)"; FALLOS=$((FALLOS + 1)); fi
}
propio() { [ -n "$1" ] && kill -0 "$1" 2>/dev/null && grep -qa 'incidesec-smtp' "/proc/$1/cmdline"; }
limpiar() {
  local rc=$?
  if propio "$PID"; then kill -9 "$PID" 2>/dev/null; fi
  # Si la corrida falla se CONSERVAN la cola y los buzones (mensajes sinteticos; las claves nunca estan ahi) junto a la evidencia, con permisos 700.
  # Los originales SOLO se borran si la copia se hizo y se verifico (diff -rq): si falla (disco lleno, permisos), se dejan en $LAB y se avisa.
  local borrar=1
  if { [ "$rc" -ne 0 ] || [ "${FALLOS:-0}" -gt 0 ]; } && [ -d "$COLA" ]; then
    if mkdir -p "$EVID/conservado" && chmod 700 "$EVID/conservado"         && cp -a "$COLA" "$EVID/conservado/cola" && diff -rq "$COLA" "$EVID/conservado/cola" >/dev/null         && { [ ! -d "$BUZONES" ] || { cp -a "$BUZONES" "$EVID/conservado/buzones" && diff -rq "$BUZONES" "$EVID/conservado/buzones" >/dev/null; }; }; then
      echo "cola y buzones CONSERVADOS en $EVID/conservado (la corrida tuvo fallos)"
    else
      borrar=0
      echo "AVISO: la copia a $EVID/conservado FALLO o no coincide: NO se borran los originales; siguen en $LAB (cola y buzones). Copielos a mano antes de limpiar." >&2
    fi
  fi
  [ "$borrar" -eq 1 ] && rm -rf "$LAB"
  return 0
}
trap limpiar EXIT
esperar_puerto() { for _ in $(seq 1 75); do ss -ltn "sport = :$1" | grep -q LISTEN && return 0; sleep 0.2; done; return 1; }

# Peticion autenticada sin poner la clave en la linea de ordenes: la cabecera va en un archivo 0600 (curl -H @archivo).
api() { # $1 = ambito, $2 = ruta; escribe el cuerpo en $LAB/resp y devuelve el codigo HTTP por stdout
  local var="INCIDESEC_SMTP_CLAVE_$1"
  ( umask 077; printf 'X-Incidesec-Api-Key: %s\n' "${!var}" > "$LAB/cab" )
  curl -sS --max-time 20 --proto '=https,http' --max-redirs 0 -o "$LAB/resp" -w '%{http_code}' -H @"$LAB/cab" "$INCIDESEC_F8_URL$2"
  rm -f "$LAB/cab"
}

paso "1 Precondiciones (sin ellas no hay validacion real)"
{
  echo "commit=$(git rev-parse HEAD)"; echo "fecha=$(date -Is)"; uname -a; java -version 2>&1; python3 --version; curl --version | head -1
  echo "cambios locales en smtp/:"; git status --short -- smtp
} | tee "$EVID/entorno.txt"
[ -z "$(git status --short -- smtp)" ] || { resultado "1-arbol" FALLO "smtp/ tiene cambios locales"; exit 1; }
[ -n "${INCIDESEC_F8_URL:-}" ] || { resultado "1-url" FALLO "falta INCIDESEC_F8_URL (backend real)"; exit 1; }
case "$INCIDESEC_F8_URL" in
  https://*|http://127.0.0.1:*/api/ingesta/correo) ;;
  *) resultado "1-url" FALLO "solo https:// o http://127.0.0.1:<puerto>/api/ingesta/correo (tunel)"; exit 1 ;;
esac
for A in INGESTA POLITICAS ORDENES; do
  V="INCIDESEC_SMTP_CLAVE_$A"
  [[ "${!V:-}" =~ ^isc_[A-Za-z0-9]{16,32}\.[A-Za-z0-9_-]{43}$ ]] || { resultado "1-claves" FALLO "falta o es invalida la clave $A"; exit 1; }
done
ss -ltn "sport = :$PUERTO" | grep -q LISTEN && { echo "el puerto $PUERTO ya esta ocupado"; exit 2; }
C1=$(api ORDENES /ordenes); B1=$(head -c 300 "$LAB/resp")
C2=$(api ORDENES /ordenes/veredictos); B2=$(head -c 300 "$LAB/resp")
C3=$(api POLITICAS /politicas); B3=$(head -c 300 "$LAB/resp")
printf 'GET /ordenes %s\nGET /ordenes/veredictos %s\nGET /politicas %s\n' "$C1" "$C2" "$C3" | tee "$EVID/precondiciones.txt"
if [ "$C1" = 200 ] && [[ "$B1" == *'"ordenes"'* ]] && [ "$C2" = 200 ] && [[ "$B2" == *'"veredictos"'* ]] && [ "$C3" = 200 ] && [[ "$B3" == *'"despliegues"'* ]]; then
  resultado "1-backend-real-f8" OK
else
  resultado "1-backend-real-f8" FALLO "el backend no responde el contrato F8 (401=clave, 404=sin F8 o V10, 000=sin canal)"; exit 1
fi

paso "2 Suite SMTP completa (mvn clean verify)"
mvn -B -ntp -f smtp/pom.xml clean verify > "$EVID/maven-verify.txt" 2>&1
CODIGO_MVN=$?
grep -E "Pruebas ejecutadas|BUILD" "$EVID/maven-verify.txt"
if [ $CODIGO_MVN -eq 0 ] && grep -q "fallos: 0, omitidas: 0" "$EVID/maven-verify.txt"; then resultado "2-maven" OK; else resultado "2-maven" FALLO "codigo $CODIGO_MVN"; fi
JAR=$(ls smtp/target/incidesec-smtp-*.jar | head -1)
sha256sum "$JAR" | tee "$EVID/jar-sha256.txt"

arrancar() { # $1 = registro
  java -jar "$JAR" --puerto=$PUERTO --directorio-cola="$COLA" \
    --buzones="$BUZONES" --dns-zona="$ESC/zona-laboratorio.txt" --incidesec-url="$INCIDESEC_F8_URL" \
    --evaluacion-obligatoria=true --integracion-intervalo-ms=2000 > "$1" 2>&1 &
  PID=$!
  esperar_puerto $PUERTO
}
export INCIDESEC_SMTP_CLAVE_INGESTA INCIDESEC_SMTP_CLAVE_POLITICAS INCIDESEC_SMTP_CLAVE_ORDENES

paso "3 Arranque con evaluacion obligatoria (solo loopback)"
if arrancar "$EVID/servidor-1.log"; then
  ss -ltnp "sport = :$PUERTO" | tee "$EVID/ss-escucha.txt"
  if ss -ltn "sport = :$PUERTO" | awk 'NR>1 {print $4}' | grep -vqE "^(127\.0\.0\.1|\[::ffff:127\.0\.0\.1\]):$PUERTO$"; then
    resultado "3-escucha" FALLO "escucha fuera de loopback"
  else resultado "3-escucha" OK; fi
else resultado "3-escucha" FALLO "no arranco"; exit 1; fi

paso "4 Mensajes sinteticos (aceptacion durable; la IA decide despues)"
python3 -I "$ESC/escenarios_f8.py" $PUERTO "$EVID/ids.tsv" | tee "$EVID/envio.txt"
if [ "${PIPESTATUS[0]}" -eq 0 ]; then resultado "4-envio" OK; else resultado "4-envio" FALLO "ver envio.txt"; fi

estado_de() { grep -h "^$2=" "$COLA/estado/$1.properties" 2>/dev/null | cut -d= -f2-; }
paso "5 Antes del veredicto nada se entrega"
sleep 3
N0=$(ls "$BUZONES"/buzon@lab.invalid/new 2>/dev/null | wc -l)
PEND=$(grep -l '^estado=PENDIENTE_EVALUACION' "$COLA"/estado/*.properties 2>/dev/null | wc -l)
echo "copias en el buzon: $N0; pendientes de evaluacion: $PEND"
ENTREGADO_ANTES=0
for ID in $(cut -f3 "$EVID/ids.tsv"); do
  [ "$(estado_de "$ID" evaluacion.veredicto)" = "" ] && grep -lq "X-IncideSec-Cola: $ID" "$BUZONES"/buzon@lab.invalid/new/* 2>/dev/null && ENTREGADO_ANTES=1
done
if [ "$ENTREGADO_ANTES" -eq 0 ]; then resultado "5-sin-veredicto-sin-entrega" OK; else resultado "5-sin-veredicto-sin-entrega" FALLO "se entrego sin veredicto"; fi

paso "6 Veredictos de IncideSec REAL (hasta $ESPERA s)"
FIN=$((SECONDS + ESPERA))
INICIO_ESPERA=$SECONDS
QUEDAN=0; INCIERTAS=0; BACKEND_ESTADOS=1
# Consulta autorizada (clave ORDENES, la misma del gateway; sin permisos nuevos) para distinguir INCIERTA (terminal: no se entrega) de pendiente real.
# Si el backend es anterior a esta consulta (no responde 200) se avisa y se vuelve a la condicion antigua: fin cuando ninguna cola sigue PENDIENTE_EVALUACION.
backend_estados() { # escribe $EVID/estados_backend.tsv (cola, estado, veredicto); 0 si el backend respondio 200
  local q; q=$(cut -f3 "$EVID/ids.tsv" | sed 's/^/cola=/' | paste -sd'&')
  [ "$(api ORDENES "/ordenes/evaluaciones/estado?$q")" = "200" ] || return 1
  python3 -I -c 'import json,sys
for e in json.load(open(sys.argv[1]))["evaluaciones"]: print("	".join([e["cola"], e["estado"], e.get("veredicto") or ""]))' "$LAB/resp" > "$EVID/estados_backend.tsv" 2>/dev/null
}
while [ $SECONDS -lt $FIN ]; do
  QUEDAN=0; INCIERTAS=0
  if [ $BACKEND_ESTADOS -eq 1 ] && backend_estados; then
    for ID in $(cut -f3 "$EVID/ids.tsv"); do
      E=$(awk -F'	' -v c="$ID" '$1 == c {print $2}' "$EVID/estados_backend.tsv")
      case "$E" in
        INCIERTA) INCIERTAS=$((INCIERTAS + 1)) ;;                                  # terminal: IA 1 se abstuvo o fallo; no se entrega
        DECIDIDA) [ "$(estado_de "$ID" estado)" = "PENDIENTE_EVALUACION" ] && QUEDAN=$((QUEDAN + 1)) ;;  # decidida; falta que el SMTP aplique el veredicto
        *) QUEDAN=$((QUEDAN + 1)) ;;                                                # PENDIENTE, EN_PROCESO o sin evaluacion todavia
      esac
    done
  else
    if [ $BACKEND_ESTADOS -eq 1 ]; then echo "AVISO: el backend no respondio a /ordenes/evaluaciones/estado (version anterior?): se espera hasta el tope sin distinguir INCIERTA de pendiente."; fi
    BACKEND_ESTADOS=0
    for ID in $(cut -f3 "$EVID/ids.tsv"); do [ "$(estado_de "$ID" estado)" = "PENDIENTE_EVALUACION" ] && QUEDAN=$((QUEDAN + 1)); done
  fi
  [ $QUEDAN -eq 0 ] && break
  # Diagnostico temprano (una vez, a los 120 s): si NINGUN mensaje recibio veredicto, el problema esta del lado de IncideSec, no del SMTP.
  if [ "${AVISO_TEMPRANO:-0}" -eq 0 ] && [ $((SECONDS - INICIO_ESPERA)) -ge 120 ]; then
    HAY=0; for ID in $(cut -f3 "$EVID/ids.tsv"); do [ -n "$(estado_de "$ID" evaluacion.veredicto)" ] && HAY=1; done
    if [ $HAY -eq 0 ]; then
      echo "DIAGNOSTICO TEMPRANO: ningun veredicto tras 120 s. Compruebe en Windows: planificador ENCENDIDO (jstack: hilo scheduling-1), FastAPI y Ollama vivos, y verificar-f8.ps1 (estado/intentos)."
    fi
    AVISO_TEMPRANO=1
  fi
  sleep 10
done
sleep 5 # una vuelta de entrega
printf 'caso\tid\testado\tveredicto\tcategoria\tentrega\n' > "$EVID/estados.tsv"
while IFS=$'\t' read -r CASO COD ID; do
  printf '%s\t%s\t%s\t%s\t%s\t%s\n' "$CASO" "$ID" "$(estado_de "$ID" estado)" "$(estado_de "$ID" evaluacion.veredicto)" \
    "$(estado_de "$ID" evaluacion.categoria)" "$(estado_de "$ID" destinatario.1.entrega)" >> "$EVID/estados.tsv"
done < "$EVID/ids.tsv"
column -t -s $'\t' "$EVID/estados.tsv"
if [ $BACKEND_ESTADOS -eq 1 ]; then
  echo "evaluaciones INCIERTAS (terminales, no se entregan): $INCIERTAS; aun sin terminar tras la espera: $QUEDAN (estados del backend en estados_backend.tsv)"
  [ "$QUEDAN" -gt 0 ] && resultado "6-espera" FALLO "$QUEDAN evaluacion(es) sin llegar a estado terminal en $ESPERA s"
else
  echo "sin veredicto al terminar la espera: $QUEDAN (sin consulta de estado del backend no se distingue INCIERTA de pendiente; use verificar-f8.ps1 en Windows)"
fi
if [ "$QUEDAN" -gt 0 ]; then echo "AVISO: $QUEDAN mensaje(s) sin entregar por abstencion/indisponibilidad de IA 1 o por no haber terminado: no se ocultan ni se cuentan como aprobados."; fi
# Lo que decidio la IA se REGISTRA; no se compara con una etiqueta fija (los modelos pueden discrepar del caso sintetico).
# Pero F8 NO se aprueba si no hubo ningun veredicto real o ninguna entrega real: todo PENDIENTE/INCIERTA no demuestra nada.
DECIDIDOS=0
for ID in $(cut -f3 "$EVID/ids.tsv"); do [ -n "$(estado_de "$ID" evaluacion.veredicto)" ] && DECIDIDOS=$((DECIDIDOS + 1)); done
ENTREGAS=$(ls "$BUZONES"/buzon@lab.invalid/new 2>/dev/null | wc -l)
echo "mensajes con veredicto de IncideSec: $DECIDIDOS de $(cut -f3 "$EVID/ids.tsv" | wc -l); copias entregadas en el buzon: $ENTREGAS"
if [ "$DECIDIDOS" -eq 0 ]; then
  resultado "6-veredictos-reales" FALLO "ningun mensaje recibio veredicto (todo pendiente o INCIERTA): F8 NO demostrado"
elif [ "$ENTREGAS" -eq 0 ]; then
  resultado "6-veredictos-reales" FALLO "hubo veredictos pero ninguna entrega real (IA 1 no clasifico ningun mensaje como LEGITIMO sin retencion de politica o DMARC): la entrega no se demostro"
else
  resultado "6-veredictos-reales" OK
fi

paso "7 Invariantes de entrega (independientes de lo que decida la IA)"
INV=0
for F in "$BUZONES"/buzon@lab.invalid/new/*; do
  [ -e "$F" ] || continue
  ID=$(grep -m1 -o 'X-IncideSec-Cola: [0-9A-Z]\{20\}' "$F" | awk '{print $2}')
  V=$(estado_de "$ID" evaluacion.veredicto)
  if [ "$V" != "ENTREGAR" ] && [ "$(estado_de "$ID" orden.liberar.id)" = "" ]; then echo "INVARIANTE ROTA: $ID entregado con veredicto '$V'"; INV=1; fi
done
for ID in $(grep -l '^estado=BLOQUEADO' "$COLA"/estado/*.properties 2>/dev/null | xargs -r -n1 basename | sed 's/\.properties$//'); do
  grep -lq "X-IncideSec-Cola: $ID" "$BUZONES"/buzon@lab.invalid/new/* 2>/dev/null && { echo "INVARIANTE ROTA: BLOQUEADO $ID en el buzon"; INV=1; }
done
for ID in $(cut -f3 "$EVID/ids.tsv"); do [ -e "$COLA/evaluaciones/$ID" ] || { echo "sin entrada enviada: $ID"; INV=1; }; done
if [ $INV -eq 0 ]; then resultado "7-invariantes" OK; else resultado "7-invariantes" FALLO "ver arriba"; fi

paso "8 Lectura del buzon (visor real) y traza de la copia"
java -cp "$JAR" com.incidesec.smtp.entrega.VisorBuzon "$BUZONES" buzon@lab.invalid | tee "$EVID/visor.txt"
for F in "$BUZONES"/buzon@lab.invalid/new/*; do [ -e "$F" ] && head -8 "$F"; done > "$EVID/copias-cabeceras.txt"
resultado "8-visor" OK

paso "9 kill -9 y reinicio: sin perdida, sin reentrega y sin cambiar decisiones"
cp "$EVID/estados.tsv" "$LAB/antes.tsv"
N1=$(ls "$BUZONES"/buzon@lab.invalid/new 2>/dev/null | wc -l)
propio "$PID" && kill -9 "$PID"; wait "$PID" 2>/dev/null; PID=""
arrancar "$EVID/servidor-2.log" || { resultado "9-reinicio" FALLO "no rearranco"; exit 1; }
sleep 15
N2=$(ls "$BUZONES"/buzon@lab.invalid/new 2>/dev/null | wc -l)
CAMBIOS=0
while IFS=$'\t' read -r CASO ID ESTADO V CAT ENT; do
  [ "$CASO" = caso ] && continue
  [ "$ESTADO" = "PENDIENTE_EVALUACION" ] && continue # puede decidirse ahora; no es un cambio de decision
  [ "$(estado_de "$ID" evaluacion.veredicto)" = "$V" ] || CAMBIOS=1
done < "$LAB/antes.tsv"
DUP=$(grep -ho 'X-IncideSec-Cola: [0-9A-Z]\{20\}' "$BUZONES"/buzon@lab.invalid/new/* 2>/dev/null | sort | uniq -d | wc -l)
echo "copias antes=$N1 despues=$N2 colas con copia duplicada=$DUP"
if [ "$N2" -ge "$N1" ] && [ "$DUP" -eq 0 ] && [ $CAMBIOS -eq 0 ] && [ "$(ls "$COLA"/mensajes | wc -l)" -eq "$(cut -f3 "$EVID/ids.tsv" | wc -l)" ]; then
  resultado "9-reinicio" OK
else resultado "9-reinicio" FALLO "copias o decisiones cambiaron"; fi

paso "10 Parada ordenada (SIGTERM, 143)"
propio "$PID" && kill -TERM "$PID"; wait "$PID"; CODIGO=$?; PID=""
echo "codigo de salida: $CODIGO"
if [ "$CODIGO" -eq 143 ] || [ "$CODIGO" -eq 0 ]; then resultado "10-parada" OK; else resultado "10-parada" FALLO "codigo $CODIGO"; fi

paso "Resumen"
echo "Lleve $EVID/ids.tsv a Windows y ejecute backend/scripts/verificar-f8.ps1 -Ids <ruta> (solo lectura de Incidesec_test)."
echo "fallos: $FALLOS"
[ $FALLOS -eq 0 ] && exit 0 || exit 1
