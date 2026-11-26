#!/usr/bin/env bash
# Validacion acumulativa F5-F7 del servidor SMTP propio en Ubuntu (laboratorio). Incluye la regresion F2-F4 (mvn verify).
# Uso, desde cualquier carpeta del clon:  bash smtp/scripts/validar-f5-f7-ubuntu.sh
# - Solo herramientas ya instaladas (git, Java 21 con keytool, Maven, Python 3, ss, sha256sum, findmnt, stat).
# - Solo loopback: SMTP en 127.0.0.1:2525 y backend SIMULADO en 127.0.0.1:18089 (no es IncideSec real).
# - DNS de laboratorio (smtp/scripts/zona-laboratorio.txt): no consulta DNS reales ni a terceros.
# - Certificado y clave TLS de laboratorio generados aqui en una carpeta temporal 0700 y borrados al final.
# - Evidencias en ~/incidesec-lab/evidencias/f5-f7/<fecha>-<commit>/ (no toca las de F1 ni F2-F4).
# - Solo termina procesos que arranco el propio guion (PID guardado y comprobado). Salida 0 solo si TODO pasa.
set -u

RAIZ=$(git rev-parse --show-toplevel) || { echo "ejecutar dentro del clon de IncideSec"; exit 2; }
cd "$RAIZ" || exit 2
COMMIT=$(git rev-parse --short HEAD)
FECHA=$(date +%Y%m%d-%H%M%S)
EVID="$HOME/incidesec-lab/evidencias/f5-f7/$FECHA-$COMMIT"
mkdir -p "$EVID" "$HOME/incidesec-lab"
LAB=$(mktemp -d "$HOME/incidesec-lab/f5-f7-XXXXXXXX")
chmod 700 "$LAB"
COLA="$LAB/cola"
BUZONES="$LAB/buzones"
ESC="$RAIZ/smtp/scripts"
FALLOS=0
PID=""
PID_SIM=""

exec > >(tee "$EVID/resumen.txt") 2>&1

paso() { echo; echo "=== $1 ==="; }
resultado() {
  if [ "$2" = "OK" ]; then echo "RESULTADO $1: OK"; else echo "RESULTADO $1: FALLO ($3)"; FALLOS=$((FALLOS + 1)); fi
}
propio() { # $1 = PID; true solo si sigue vivo y es nuestro java o python
  [ -n "$1" ] && kill -0 "$1" 2>/dev/null && grep -qaE 'incidesec-smtp|backend_simulado_f5' "/proc/$1/cmdline"
}
limpiar() {
  if propio "$PID"; then kill -9 "$PID" 2>/dev/null; fi
  if propio "$PID_SIM"; then kill -TERM "$PID_SIM" 2>/dev/null; fi
  rm -rf "$LAB"
}
trap limpiar EXIT

esperar_puerto() { # $1 = puerto; como mucho 15 s
  for _ in $(seq 1 75); do
    ss -ltn "sport = :$1" | grep -q LISTEN && return 0
    sleep 0.2
  done
  return 1
}

paso "1 Entorno"
{
  echo "commit=$(git rev-parse HEAD)"
  echo "fecha=$(date -Is)"
  uname -a
  java -version 2>&1
  mvn -v 2>&1 | head -3
  python3 --version
  echo "sistema de archivos del laboratorio:"; findmnt -no FSTYPE,OPTIONS -T "$LAB"
  echo "cambios locales en smtp/:"; git status --short -- smtp
} | tee "$EVID/entorno.txt"
if [ -z "$(git status --short -- smtp)" ]; then resultado "1-entorno" OK; else resultado "1-entorno" FALLO "smtp/ tiene cambios locales"; fi
for P in 2525 18089; do ss -ltn "sport = :$P" | grep -q LISTEN && { echo "el puerto $P ya esta ocupado"; exit 2; }; done

paso "2 Compilacion y suite completa F1-F7 (mvn clean verify)"
mvn -B -ntp -f smtp/pom.xml clean verify > "$EVID/maven-verify.txt" 2>&1
CODIGO_MVN=$?
grep -E "Pruebas ejecutadas|OMITIDA|FALLO|BUILD" "$EVID/maven-verify.txt"
if [ $CODIGO_MVN -eq 0 ] && grep -q "fallos: 0, omitidas: 0" "$EVID/maven-verify.txt"; then
  resultado "2-maven" OK
else
  resultado "2-maven" FALLO "codigo $CODIGO_MVN o hay fallos u omitidas (en Linux F2-RUT-01 debe ejecutarse)"
fi

JARS=$(ls smtp/target/incidesec-smtp-*.jar 2>/dev/null)
JAR=$(echo "$JARS" | head -1)
paso "3 Huella del JAR"
sha256sum $JARS | tee "$EVID/jar-sha256.txt"
if [ "$(echo "$JARS" | grep -c .)" -eq 1 ]; then resultado "3-jar" OK; else resultado "3-jar" FALLO "se esperaba un solo JAR"; exit 1; fi

paso "4 Certificado TLS de laboratorio (keytool del JDK; nunca se versiona)"
INCIDESEC_SMTP_TLS_CLAVE=$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')
export INCIDESEC_SMTP_TLS_CLAVE
keytool -genkeypair -alias smtp -keyalg EC -groupname secp256r1 -dname "CN=smtp.lab.invalid" -ext "SAN=dns:smtp.lab.invalid" \
  -validity 2 -keystore "$LAB/smtp-lab.p12" -storetype PKCS12 -storepass:env INCIDESEC_SMTP_TLS_CLAVE -keypass:env INCIDESEC_SMTP_TLS_CLAVE >/dev/null 2>&1
keytool -exportcert -rfc -alias smtp -keystore "$LAB/smtp-lab.p12" -storepass:env INCIDESEC_SMTP_TLS_CLAVE -file "$LAB/smtp-lab.pem" >/dev/null 2>&1
chmod 600 "$LAB/smtp-lab.p12"
keytool -printcert -file "$LAB/smtp-lab.pem" | grep -E "Owner|Propietario|Valid|SHA256" | tee "$EVID/certificado.txt"
if [ -s "$LAB/smtp-lab.p12" ] && [ "$(stat -c %a "$LAB/smtp-lab.p12")" = "600" ]; then resultado "4-certificado" OK; else resultado "4-certificado" FALLO "almacen"; fi

arrancar() { # $1 = registro
  java -jar "$JAR" --puerto=2525 --directorio-cola="$COLA" --buzones="$BUZONES" --tls-almacen="$LAB/smtp-lab.p12" \
    --tls-obligatorio=true --dns-zona="$ESC/zona-laboratorio.txt" --politicas="$ESC/politica-f7.properties" \
    --integracion-intervalo-ms=1000 > "$1" 2>&1 &
  PID=$!
  esperar_puerto 2525
}

paso "5 Arranque F6+F7 (TLS obligatorio, DNS de laboratorio, buzones) solo en loopback"
if arrancar "$EVID/servidor-1.log"; then
  ss -ltnp 'sport = :2525' | tee "$EVID/ss-escucha.txt"
  if ss -ltn 'sport = :2525' | awk 'NR>1 {print $4}' | grep -vqE '^(127\.0\.0\.1|\[::ffff:127\.0\.0\.1\]):2525$'; then
    resultado "5-escucha" FALLO "escucha fuera de 127.0.0.1"
  else
    resultado "5-escucha" OK
  fi
else
  resultado "5-escucha" FALLO "no arranco; ver servidor-1.log"; exit 1
fi

paso "6 Escenarios F7 (STARTTLS, SPF, DKIM, DMARC, inyeccion)"
python3 -I "$ESC/escenarios_f5_f7.py" 2525 "$LAB/smtp-lab.pem" | tee "$EVID/escenarios-f7.txt"
if [ "${PIPESTATUS[0]}" -eq 0 ]; then resultado "6-escenarios" OK; else resultado "6-escenarios" FALLO "ver escenarios-f7.txt"; fi

paso "7 Entrega F6: buzon, copia con traza, estado por destinatario, permisos"
sleep 3
java -cp "$JAR" com.incidesec.smtp.entrega.VisorBuzon "$BUZONES" buzon@lab.invalid | tee "$EVID/visor.txt"
COPIA=$(ls "$BUZONES"/buzon@lab.invalid/new/* 2>/dev/null | head -1)
{
  head -6 "$COPIA"
  stat -c '%a %n' "$BUZONES" "$BUZONES"/buzon@lab.invalid "$BUZONES"/buzon@lab.invalid/new "$COPIA"
  grep -hE '^(estado|destinatario\.[0-9]+\.entrega|autenticacion\.(spf|dkim|dmarc|tls))=' "$COLA"/estado/*.properties
} | tee "$EVID/entrega.txt"
if grep -q "^1 mensaje" "$EVID/visor.txt" && grep -q "with ESMTPS" "$COPIA" && grep -q "^Authentication-Results: smtp.lab.invalid; spf=pass" "$COPIA" \
   && grep -q "^estado=ENTREGADO" "$EVID/entrega.txt" && [ "$(stat -c %a "$COPIA")" = "600" ]; then
  resultado "7-entrega" OK
else
  resultado "7-entrega" FALLO "ver entrega.txt"
fi

paso "8 kill -9 y reinicio: recuperacion sin reentrega ni duplicados"
propio "$PID" && kill -9 "$PID"; wait "$PID" 2>/dev/null; PID=""
if arrancar "$EVID/servidor-2.log"; then
  sleep 3
  N=$(ls "$BUZONES"/buzon@lab.invalid/new | wc -l)
  echo "copias en el buzon tras reiniciar: $N" | tee "$EVID/recuperacion.txt"
  grep "cola: recuperacion" "$EVID/servidor-2.log" | tee -a "$EVID/recuperacion.txt"
  if [ "$N" -eq 1 ] && grep -q "recuperacion validos=1 " "$EVID/servidor-2.log"; then resultado "8-recuperacion" OK; else resultado "8-recuperacion" FALLO "ver recuperacion.txt"; fi
else
  resultado "8-recuperacion" FALLO "no arranco"
fi
propio "$PID" && kill -TERM "$PID"; wait "$PID"; PID=""

paso "9 F5 con backend SIMULADO: evento FILTRADO, procedencia propia, clave sin filtrar al registro"
python3 -I "$ESC/backend_simulado_f5.py" 18089 "$EVID/backend-simulado.jsonl" &
PID_SIM=$!
esperar_puerto 18089
INCIDESEC_SMTP_CLAVE_INGESTA="isc_LABORATORIOF5LAB0.$(printf 'a%.0s' $(seq 1 43))" \
  java -jar "$JAR" --puerto=2525 --directorio-cola="$LAB/cola-f5" --incidesec-url=http://127.0.0.1:18089/api/ingesta/correo \
  --integracion-intervalo-ms=1000 > "$EVID/servidor-f5.log" 2>&1 &
PID=$!
esperar_puerto 2525
python3 -I -c "import smtplib; s=smtplib.SMTP('127.0.0.1',2525,local_hostname='cliente.test'); s.sendmail('a@origen.test',['buzon@lab.invalid'],'From: a@origen.test\r\nSubject: f5\r\n\r\nhola\r\n'); s.quit()"
sleep 4
python3 -I -c "
import json,sys
l=[json.loads(x) for x in open('$EVID/backend-simulado.jsonl')]
e=l[0]['eventos'][0]
ok = l[0]['clave_presente'] and e['fase']=='FILTRADO' and e['motivoTecnico'].startswith('motor=incidesec-smtp/') \
     and not any(k in e for k in ('accionRspamd','puntuacionRspamd','simbolosRspamd'))
print('evento:', {k: e[k] for k in ('smtpQueueId','fase','accionSmtp','codigoRespuestaSmtp','estadoRelay')})
sys.exit(0 if ok else 1)" | tee "$EVID/f5-evento.txt"
F5=${PIPESTATUS[0]}
if [ "$F5" -eq 0 ] && ! grep -q "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" "$EVID/servidor-f5.log" && [ -n "$(ls "$LAB/cola-f5/outbox/enviados")" ]; then
  resultado "9-f5" OK
else
  resultado "9-f5" FALLO "ver f5-evento.txt y servidor-f5.log"
fi

paso "10 Parada ordenada (SIGTERM solo a Java): codigo 143 y puerto libre"
propio "$PID" && kill -TERM "$PID"; wait "$PID"; CODIGO=$?; PID=""
echo "codigo de salida tras SIGTERM: $CODIGO" | tee "$EVID/parada.txt"
if [ "$CODIGO" -eq 143 ] && ! ss -ltn 'sport = :2525' | grep -q LISTEN; then resultado "10-parada" OK; else resultado "10-parada" FALLO "codigo $CODIGO"; fi

echo
echo "Evidencias: $EVID"
echo "Pasos con fallo: $FALLOS"
[ "$FALLOS" -eq 0 ]
