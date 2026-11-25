#!/usr/bin/env bash
# Validacion acumulativa F2-F4 del servidor SMTP propio en Ubuntu (laboratorio).
# Uso, desde cualquier carpeta del clon:  bash smtp/scripts/validar-f2-f4-ubuntu.sh
# - Solo usa herramientas ya instaladas (git, Java 21, Maven, Python 3, ss, sha256sum, findmnt).
# - Solo escucha en 127.0.0.1:2525. No toca otras colas: usa una carpeta temporal propia y la borra al final.
# - Evidencias en ~/incidesec-lab/evidencias/f2-f4/<fecha>-<commit>/ (nunca sobrescribe las de F1).
# - Codigo de salida 0 solo si TODOS los pasos pasan. Cada paso imprime "RESULTADO <paso>: OK|FALLO".
set -u

RAIZ=$(git rev-parse --show-toplevel) || { echo "ejecutar dentro del clon de IncideSec"; exit 2; }
cd "$RAIZ" || exit 2
COMMIT=$(git rev-parse --short HEAD)
FECHA=$(date +%Y%m%d-%H%M%S)
EVID="$HOME/incidesec-lab/evidencias/f2-f4/$FECHA-$COMMIT"
mkdir -p "$EVID" "$HOME/incidesec-lab"
LAB=$(mktemp -d "$HOME/incidesec-lab/cola-prueba-XXXXXXXX")
COLA="$LAB/cola"
POLITICA="$RAIZ/smtp/scripts/politica-laboratorio.properties"
FALLOS=0
PID=""

exec > >(tee "$EVID/resumen.txt") 2>&1

paso() { echo; echo "=== $1 ==="; }
resultado() {
  if [ "$2" = "OK" ]; then echo "RESULTADO $1: OK"; else echo "RESULTADO $1: FALLO ($3)"; FALLOS=$((FALLOS + 1)); fi
}
limpiar() {
  if [ -n "$PID" ] && kill -0 "$PID" 2>/dev/null; then kill -9 "$PID" 2>/dev/null; fi
  rm -rf "$LAB"
}
trap limpiar EXIT

esperar_puerto() { # espera a que el 2525 escuche (como mucho 15 s)
  for _ in $(seq 1 75); do
    ss -ltn 'sport = :2525' | grep -q LISTEN && return 0
    sleep 0.2
  done
  return 1
}

arrancar() { # $1 = archivo de registro
  java -jar "$JAR" --puerto=2525 --directorio-cola="$COLA" --politicas="$POLITICA" > "$1" 2>&1 &
  PID=$!
  esperar_puerto
}

paso "1 Entorno (commit, herramientas, sistema de archivos de la cola)"
{
  echo "commit=$(git rev-parse HEAD)"
  echo "fecha=$(date -Is)"
  uname -a
  java -version 2>&1
  mvn -v 2>&1 | head -3
  python3 --version
  echo "sistema de archivos de la cola:"; findmnt -no FSTYPE,OPTIONS -T "$LAB"
  echo "cambios locales en smtp/:"; git status --short -- smtp
} | tee "$EVID/entorno.txt"
if [ -z "$(git status --short -- smtp)" ]; then resultado "1-entorno" OK; else resultado "1-entorno" FALLO "smtp/ tiene cambios locales"; fi
ss -ltn 'sport = :2525' | grep -q LISTEN && { echo "el puerto 2525 ya esta ocupado: parar el F1 antes"; exit 2; }

paso "2 Compilacion y suite completa (mvn verify)"
mvn -B -ntp -f smtp/pom.xml clean verify > "$EVID/maven-verify.txt" 2>&1
CODIGO_MVN=$?
grep -E "Pruebas ejecutadas|OMITIDA|FALLO|BUILD" "$EVID/maven-verify.txt"
if [ $CODIGO_MVN -eq 0 ] && grep -q "fallos: 0, omitidas: 0" "$EVID/maven-verify.txt"; then
  resultado "2-maven" OK
else
  resultado "2-maven" FALLO "codigo $CODIGO_MVN o hay fallos u omitidas (en Linux F2-RUT-01 debe ejecutarse)"
fi

# Tras "clean verify" solo debe existir el JAR recien compilado (R1: nunca arrancar un JAR viejo de F1).
JARS=$(ls smtp/target/incidesec-smtp-*.jar 2>/dev/null)
JAR=$(echo "$JARS" | head -1)
paso "3 Huella del JAR"
sha256sum $JARS | tee "$EVID/jar-sha256.txt"
if [ "$(echo "$JARS" | grep -c .)" -eq 1 ]; then resultado "3-jar" OK; else resultado "3-jar" FALLO "se esperaba un solo JAR en smtp/target"; exit 1; fi

paso "4 Arranque con cola y politica; escucha solo en loopback"
if arrancar "$EVID/servidor-1.log"; then
  ss -ltnp 'sport = :2525' | tee "$EVID/ss-escucha.txt"
  if ss -ltn 'sport = :2525' | awk 'NR>1 {print $4}' | grep -vqE '^(127\.0\.0\.1|\[::ffff:127\.0\.0\.1\]):2525$'; then
    resultado "4-escucha" FALLO "escucha fuera de 127.0.0.1"
  else
    resultado "4-escucha" OK
  fi
else
  resultado "4-escucha" FALLO "no arranco; ver servidor-1.log"; exit 1
fi

paso "5 Escenarios SMTP F2-F4 (smtplib y socket)"
python3 -I smtp/scripts/escenarios_f2_f4.py 2525 | tee "$EVID/escenarios.txt"
if [ "${PIPESTATUS[0]}" -eq 0 ]; then resultado "5-escenarios" OK; else resultado "5-escenarios" FALLO "ver escenarios.txt"; fi

paso "6 Contenido de la cola: estados, decisiones y permisos (sin cuerpos)"
{
  stat -c '%a %n' "$COLA" "$COLA"/*
  stat -c '%a %n' "$COLA"/mensajes/* "$COLA"/estado/* 2>/dev/null
  grep -hE '^(estado|decision\.accion|decision\.regla|analisis\.indicadores)=' "$COLA"/estado/*.properties
} | tee "$EVID/cola-listado.txt"
ACEPTADOS=$(ls "$COLA"/estado/*.properties 2>/dev/null | wc -l)
if [ "$ACEPTADOS" -eq 3 ] && [ -z "$(ls -A "$COLA/tmp")" ]; then resultado "6-cola" OK; else resultado "6-cola" FALLO "aceptados=$ACEPTADOS (se esperaban 3) o tmp/ no vacio"; fi

paso "7 Caida sin shutdown hook (kill -9) y recuperacion al reiniciar"
kill -9 "$PID"; wait "$PID" 2>/dev/null; PID=""
ss -ltn 'sport = :2525' | tee "$EVID/ss-tras-kill9.txt"
if arrancar "$EVID/servidor-2.log" && grep -q "cola: recuperacion validos=3 temporales_borrados=0 corruptos=0 huerfanos=0" "$EVID/servidor-2.log"; then
  resultado "7-recuperacion" OK
else
  resultado "7-recuperacion" FALLO "ver servidor-2.log"
fi

paso "8 Parada ordenada con SIGTERM solo a Java (sin tee en medio): codigo 143, puerto libre y registro final"
# R2: un proceso lanzado con & desde un guion no interactivo hereda SIGINT ignorado y la JVM no instala su
# manejador; SIGTERM no se ignora y ejecuta los mismos shutdown hooks que Ctrl+C.
kill -TERM "$PID"; wait "$PID"; CODIGO_PARADA=$?; PID=""
echo "codigo de salida tras SIGTERM: $CODIGO_PARADA" | tee "$EVID/parada.txt"
ss -ltn 'sport = :2525' | tee -a "$EVID/parada.txt"
grep -n "servidor detenido" "$EVID/servidor-2.log" | tee -a "$EVID/parada.txt"
if [ "$CODIGO_PARADA" -eq 143 ] && ! ss -ltn 'sport = :2525' | grep -q LISTEN; then
  resultado "8-parada" OK
else
  resultado "8-parada" FALLO "codigo $CODIGO_PARADA o puerto ocupado"
fi
if grep -q "servidor detenido" "$EVID/servidor-2.log"; then
  echo "OBSERVACION F1: 'servidor detenido' SI aparece sin tee (apoya la hipotesis 1 de 12_APAGADO_Y_REGISTRO_F1.md)"
else
  echo "OBSERVACION F1: 'servidor detenido' NO aparece aun sin tee (apoya la hipotesis 2: carrera con LogManager.reset)"
fi

echo
echo "Evidencias: $EVID"
echo "Pasos con fallo: $FALLOS"
[ "$FALLOS" -eq 0 ]
