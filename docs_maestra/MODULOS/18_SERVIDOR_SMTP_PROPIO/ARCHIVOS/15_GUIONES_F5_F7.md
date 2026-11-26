# Guiones de laboratorio F5–F7: `smtp/scripts/`

> **Historial (2026-11-25):** A–J escrito sobre `a3fcdb7`. Dos correcciones posteriores tocan `validar-f5-f7-ubuntu.sh` (178 líneas, mismas posiciones): **`08c129c`** añade `propio "$PID" &&` antes de cada `kill` de los pasos 8 y 10 (H-DOC-F5F7-06, §1.13) y **`2709d22`** cambia `-storepass`/`-keypass` por `-storepass:env`/`-keypass:env` (H-DOC-F5F7-07, §1.8). Los guiones de F8 (`validar-f8-real.sh`, `escenarios_f8.py`) se documentan comando a comando en `16_EVALUACION_F8_Y_PERFIL_F9.md` §4 y §5; los demás scripts de este archivo no cambiaron.
>
> **Estado: ESCRITOS y PROBADOS EN WINDOWS solo en parte** (según el coordinador: `escenarios_f5_f7.py` 8/8 contra el JAR y el backend simulado recibió un evento FILTRADO; doc 20 y mensaje del commit `a3fcdb7`). **`validar-f5-f7-ubuntu.sh` NO SE HA EJECUTADO** en Ubuntu (`../21_VALIDACION_UBUNTU_F5_F7.md`). El documentador no ejecutó nada. Archivos leídos con `git show a3fcdb7:smtp/scripts/<archivo>`.

| Archivo | Líneas | Qué es | Quién lo usa |
|---|---:|---|---|
| `validar-f5-f7-ubuntu.sh` | 178 | guion Bash de validación acumulativa en Ubuntu (10 pasos) | el estudiante: `bash smtp/scripts/validar-f5-f7-ubuntu.sh` |
| `escenarios_f5_f7.py` | 83 | 8 escenarios F7 contra el JAR | paso 6 del guion |
| `backend_simulado_f5.py` | 51 | backend HTTP **SIMULADO** (no es IncideSec) | paso 9 del guion |
| `zona-laboratorio.txt` | 15 | zona DNS de laboratorio | `--dns-zona` (pasos 5 y 8) |
| `politica-f7.properties` | 13 | política local de laboratorio con `dmarc` y `spf` | `--politicas` (pasos 5 y 8) |

---

# 1. `validar-f5-f7-ubuntu.sh`

## 1.1 Cabecera y modo (líneas 1–10)
- **1** `#!/usr/bin/env bash`: *shebang*; `env` busca `bash` en el `PATH`. Se invoca de todas formas con `bash …`.
- **2–9** Comentarios: alcance (incluye la regresión F2–F4 vía `mvn verify`), herramientas ya instaladas (git, Java 21 con `keytool`, Maven, Python 3, `ss`, `sha256sum`, `findmnt`, `stat`), solo loopback (SMTP 127.0.0.1:2525 y simulado 127.0.0.1:18089), DNS de archivo, certificado temporal 0700, evidencias en `~/incidesec-lab/evidencias/f5-f7/<fecha>-<commit>/`, y que solo termina procesos propios. Salida 0 solo si todo pasa.
- **10** `set -u`: una variable no definida es error. **No** usa `set -e`: un paso fallido no aborta el guion; se cuenta en `FALLOS` (línea 31).

## 1.2 Variables (12–25)
- **12** `RAIZ=$(git rev-parse --show-toplevel) || { echo …; exit 2; }`: `$( )` = sustitución de orden; si no estamos en un clon, sale con **2**.
- **13** `cd "$RAIZ" || exit 2`.
- **14** `COMMIT=$(git rev-parse --short HEAD)`; **15** `FECHA=$(date +%Y%m%d-%H%M%S)`.
- **16** `EVID=…/$FECHA-$COMMIT`: carpeta de evidencias distinta por ejecución (no pisa las de F1 ni F2–F4).
- **17** `mkdir -p`: crea sin error si ya existe.
- **18** `LAB=$(mktemp -d "$HOME/incidesec-lab/f5-f7-XXXXXXXX")`: directorio temporal con 8 caracteres aleatorios; **19** `chmod 700`.
- **20–22** rutas de cola, buzones y guiones; **23** `FALLOS=0`; **24–25** `PID`, `PID_SIM` vacíos.

## 1.3 Registro de toda la salida (27)
`exec > >(tee "$EVID/resumen.txt") 2>&1`: `exec` sin orden redirige el propio guion; `>( … )` es **sustitución de proceso** (un FIFO hacia `tee`); `tee` escribe a la vez en pantalla y en `resumen.txt`; `2>&1` une la salida de error a la estándar.

## 1.4 Funciones (29–49)
- **29** `paso()`: imprime `=== <título> ===`.
- **30–32** `resultado()`: `$1` nombre, `$2` `OK` u otro, `$3` motivo; si no es OK, `FALLOS=$((FALLOS + 1))` (aritmética de Bash).
- **33–35** `propio()`: verdadero solo si el PID no está vacío (`-n`), el proceso vive (`kill -0` no envía señal: solo comprueba; `2>/dev/null` oculta el error) y `/proc/<pid>/cmdline` contiene `incidesec-smtp` o `backend_simulado_f5` (`grep -qaE`: `-q` silencioso, `-a` trata el binario como texto porque `cmdline` separa con NUL, `-E` expresión extendida). Protege contra la **reutilización de PID**.
- **36–40** `limpiar()`: si `propio`, `kill -9` (SIGKILL) al Java y `kill -TERM` (SIGTERM) al simulado; `rm -rf "$LAB"` (borra certificado, cola y buzones temporales).
- **41** `trap limpiar EXIT`: se ejecuta al salir por cualquier vía (incluido `exit 2` o error).
- **43–49** `esperar_puerto()`: hasta 75 × 0,2 s = 15 s; `ss -ltn "sport = :$1"` (`-l` en escucha, `-t` TCP, `-n` sin resolver; el filtro por puerto origen) `| grep -q LISTEN`; código 0 si aparece, 1 si no.

## 1.5 Paso 1 — Entorno (51–63)
- **52–61** bloque `{ … } | tee entorno.txt`: commit completo, fecha ISO (`date -Is`), `uname -a`, `java -version 2>&1` (Java escribe la versión en *stderr*), `mvn -v | head -3`, `python3 --version`, `findmnt -no FSTYPE,OPTIONS -T "$LAB"` (sistema de archivos y opciones del directorio de laboratorio: relevante para `fsync`), `git status --short -- smtp`.
- **62** `[ -z "$(git status --short -- smtp)" ]`: OK solo si `smtp/` no tiene cambios locales.
- **63** bucle por 2525 y 18089: si alguno ya está en escucha → mensaje y `exit 2` (el `trap` limpia).

## 1.6 Paso 2 — Maven (65–73)
- **66** `mvn -B -ntp -f smtp/pom.xml clean verify > maven-verify.txt 2>&1`: `-B` no interactivo, `-ntp` sin progreso de descargas, `-f` el POM de `smtp/`; salida completa al archivo.
- **67** `CODIGO_MVN=$?`: código de salida de Maven.
- **68** `grep -E "Pruebas ejecutadas|OMITIDA|FALLO|BUILD"`: resumen en pantalla.
- **69–73** OK si el código es 0 **y** aparece `fallos: 0, omitidas: 0` (en Linux `F2-RUT-01` debe ejecutarse).

## 1.7 Paso 3 — JAR (75–79)
- **75** `ls smtp/target/incidesec-smtp-*.jar 2>/dev/null`; **76** primero de la lista.
- **78** `sha256sum $JARS | tee jar-sha256.txt` (sin comillas para que se expanda la lista).
- **79** `grep -c .` cuenta líneas no vacías; ≠ 1 → FALLO y `exit 1`.

## 1.8 Paso 4 — Certificado de laboratorio (81–89)
- **82** `head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9'`: 24 octetos aleatorios → base64 → solo alfanuméricos (≈ 30 caracteres) como contraseña.
- **83** `export INCIDESEC_SMTP_TLS_CLAVE`: la verá el Java hijo (`Principal`).
- **84–85** `keytool -genkeypair -alias smtp -keyalg EC -groupname secp256r1 -dname "CN=smtp.lab.invalid" -ext "SAN=dns:smtp.lab.invalid" -validity 2 -keystore "$LAB/smtp-lab.p12" -storetype PKCS12 -storepass:env INCIDESEC_SMTP_TLS_CLAVE -keypass:env INCIDESEC_SMTP_TLS_CLAVE >/dev/null 2>&1`: clave EC P-256, sujeto y SAN de dominio reservado, 2 días, PKCS12. `\` al final de 84 continúa la línea. **`-storepass:env NOMBRE`** (desde `2709d22`) le dice a `keytool` que lea la contraseña de la variable de entorno `NOMBRE` **en lugar de recibirla como argumento**: así no aparece en `/proc/<pid>/cmdline` (el `export` de la línea 83 ya la dejó en el entorno).
- **86** `keytool -exportcert -rfc … -storepass:env INCIDESEC_SMTP_TLS_CLAVE -file smtp-lab.pem`: certificado en PEM para que el cliente Python lo use como CA.
- **87** `chmod 600` al almacén.
- **88** `keytool -printcert … | grep -E "Owner|Propietario|Valid|SHA256" | tee certificado.txt`: sujeto, vigencia y huella (en inglés o español según la configuración regional); **no** la contraseña.
- **89** OK si el almacén no está vacío (`-s`) y `stat -c %a` da `600`.
- **Hallazgo H-DOC-F5F7-07 (BAJA) — CORREGIDO en `2709d22`:** en `a3fcdb7` `-storepass "$INCIDESEC_SMTP_TLS_CLAVE"` ponía la contraseña en la línea de órdenes de `keytool`, visible en `/proc/<pid>/cmdline`. Ahora usa `-storepass:env`/`-keypass:env`; el mismo cambio está en `PruebasF7.almacen` (variable `ISC_PRUEBA_CLAVE` del proceso hijo). Se comprueba en Windows (JDK 21) porque `F7-*` genera el almacén así y pasa; en el JDK de Ubuntu es POR_VERIFICAR (el guion no se ha ejecutado). Contraseña aleatoria y efímera de laboratorio.

## 1.9 Función `arrancar` (91–97)
- **92–94** `java -jar "$JAR" --puerto=2525 --directorio-cola="$COLA" --buzones="$BUZONES" --tls-almacen="$LAB/smtp-lab.p12" --tls-obligatorio=true --dns-zona="$ESC/zona-laboratorio.txt" --politicas="$ESC/politica-f7.properties" --integracion-intervalo-ms=1000 > "$1" 2>&1 &`: servidor con F6 (buzones), F7 (TLS obligatorio y DNS de laboratorio) y política local; vuelta de entrega cada 1 s; registro al archivo `$1`; `&` lo deja en segundo plano.
- **95** `PID=$!`: PID del último proceso en segundo plano.
- **96** `esperar_puerto 2525`: su código es el de la función.

## 1.10 Paso 5 — Arranque (99–109)
- **100** `if arrancar …`; **101** `ss -ltnp 'sport = :2525' | tee ss-escucha.txt` (`-p` muestra el proceso).
- **102** `awk 'NR>1 {print $4}'` = dirección local de cada línea salvo la cabecera; `grep -vqE '^(127\.0\.0\.1|\[::ffff:127\.0\.0\.1\]):2525$'`: verdadero si **alguna** línea no es loopback → FALLO «escucha fuera de 127.0.0.1».
- **108** si no arrancó → FALLO y `exit 1`.

## 1.11 Paso 6 — Escenarios (111–113)
- **112** `python3 -I "$ESC/escenarios_f5_f7.py" 2525 "$LAB/smtp-lab.pem" | tee escenarios-f7.txt`: `-I` modo aislado (no importa módulos del directorio actual ni del usuario: evita un `smtplib.py` plantado).
- **113** `"${PIPESTATUS[0]}"`: código del **primer** proceso del *pipe* (Python), no el de `tee`.

## 1.12 Paso 7 — Entrega (115–129)
- **116** `sleep 3`: da tiempo a 3 vueltas de entrega.
- **117** `java -cp "$JAR" com.incidesec.smtp.entrega.VisorBuzon "$BUZONES" buzon@lab.invalid | tee visor.txt`.
- **118** primera copia de `new/` (`2>/dev/null` si no hay).
- **119–123** a `entrega.txt`: las 6 primeras líneas de la copia (traza), permisos (`stat -c '%a %n'`) de raíz, buzón, `new/` y copia, y del estado (`grep -hE`; `-h` sin nombre de archivo) `estado=`, `destinatario.<n>.entrega=` y `autenticacion.(spf|dkim|dmarc|tls)=`.
- **124–129** OK si el visor dice `1 mensaje`, la copia tiene `with ESMTPS` y `Authentication-Results: smtp.lab.invalid; spf=pass`, el estado es `ENTREGADO` y la copia es `600`.

## 1.13 Paso 8 — `kill -9` y reinicio (131–142)
- **132** `propio "$PID" && kill -9 "$PID"; wait "$PID" 2>/dev/null; PID=""`: SIGKILL (sin *shutdown hook*) **solo si `propio` confirma** que el PID está vivo y su `/proc/<pid>/cmdline` contiene `incidesec-smtp` o `backend_simulado_f5` (línea 33–34); el `;` hace que `wait` y `PID=""` se ejecuten **siempre**, aunque `propio` haya dicho que no. `wait` recoge el proceso.
- **133–141** `arrancar servidor-2.log`; `sleep 3`; cuenta copias en `new/` (`ls | wc -l`); copia la línea `cola: recuperacion` del registro; OK si hay 1 copia y aparece `recuperacion validos=1 `.
- **142** `propio "$PID" && kill -TERM "$PID"; wait "$PID"; PID=""`: parada ordenada, con la misma comprobación. La línea 171 (paso 10) es igual y conserva el código: `…; wait "$PID"; CODIGO=$?; PID=""`.
- **Hallazgo H-DOC-F5F7-06 (BAJA, discrepancia) — CORREGIDO en `08c129c`:** las líneas 132, 142 y 171 mataban con el PID de `$!` sin llamar a `propio`, aunque el doc 21 §3 dice que se comprueba `/proc/<pid>/cmdline` «antes de matarlo». Ahora lo llaman. Verificado solo con `bash -n` según el coordinador (no se ejecutó en Ubuntu).
- `kill -9` **no** equivale a un corte de energía (la caché del disco no se pierde).

## 1.14 Paso 9 — F5 con backend simulado (144–168)
- **145–147** `python3 -I backend_simulado_f5.py 18089 backend-simulado.jsonl &`; `PID_SIM=$!`; espera al puerto.
- **148–150** `INCIDESEC_SMTP_CLAVE_INGESTA="isc_LABORATORIOF5LAB0.$(printf 'a%.0s' $(seq 1 43))" java -jar … --directorio-cola="$LAB/cola-f5" --incidesec-url=http://127.0.0.1:18089/api/ingesta/correo --integracion-intervalo-ms=1000 > servidor-f5.log 2>&1 &`: la asignación delante de la orden exporta la variable **solo** a ese proceso; `printf 'a%.0s' $(seq 1 43)` imprime 43 `a` (el formato `%.0s` consume cada argumento sin mostrarlo). Clave **ficticia** con la forma válida. Sin TLS ni DNS (cola nueva).
- **153** `python3 -I -c "import smtplib; …sendmail(...)"`: envía un correo por SMTP en claro con HELO `cliente.test`.
- **154** `sleep 4`: 4 vueltas de integración.
- **155–162** Python en línea: lee las líneas JSON; toma el primer evento del primer lote; `ok` = clave presente **y** fase `FILTRADO` **y** `motivoTecnico` empieza por `motor=incidesec-smtp/` **y** ningún campo de Rspamd; imprime 5 campos; `sys.exit(0|1)`. La barra invertida al final de 159 continúa la expresión de Python dentro de la cadena.
- **163** `F5=${PIPESTATUS[0]}`.
- **164** OK si `F5=0`, el registro del servidor **no** contiene las 43 `a` de la clave (`! grep -q`) y `outbox/enviados` no está vacío.

## 1.15 Paso 10 — Parada (170–173)
- **171** `kill -TERM "$PID"; wait "$PID"; CODIGO=$?`: `wait` devuelve el código del hijo.
- **173** OK si es **143** (= 128 + 15, terminado por SIGTERM tras los *hooks*) y el puerto 2525 ya no escucha.

## 1.16 Cierre (175–178)
Imprime la carpeta de evidencias y el número de fallos; **178** `[ "$FALLOS" -eq 0 ]` es la última orden: su código (0 o 1) es el del guion. Después se ejecuta el `trap` (`limpiar`), que no cambia el código.

**Códigos de salida:** 0 todo OK; 1 algún paso con FALLO, un solo JAR no encontrado (línea 79) o el servidor no arrancó (108); 2 fuera de un clon (12–13) o puertos ocupados (63).

---

# 2. `escenarios_f5_f7.py`

- **1–7** Docstring: uso `python3 -I escenarios_f5_f7.py PUERTO CERTIFICADO_PEM`; requisitos del servidor; salida 0/1.
- **8–11** `import smtplib, socket, ssl, sys` (solo biblioteca estándar).
- **13–15** `PUERTO = int(sys.argv[1])`, `CA = sys.argv[2]`, `fallos = 0`.
- **18–21** `contexto(confiar=True)`: `ssl.create_default_context(cafile=CA o None)` (verifica la cadena; con `None`, la CA por defecto del sistema, que no conoce la de laboratorio); `check_hostname = False` porque se conecta a `127.0.0.1` y el certificado es de `smtp.lab.invalid`. **La cadena sí se verifica.**
- **24–28** `caso(nombre, esperado, real)`: OK si `str(real)` empieza por `esperado`; imprime `OK`/`FALLO`.
- **31–33** `mensaje(desde, asunto)`: cabeceras `From`, `To`, `Date`, `Message-ID`, `Subject` y cuerpo `hola`.
- **36–48** `enviar(desde, asunto)`: SMTP a 127.0.0.1 con HELO `cliente.test` y 10 s; `starttls(context=contexto())`; `ehlo` de nuevo; `sendmail`; `250` si va bien; `SMTPResponseException` → `«<código> <texto>»` (cubre también `SMTPDataError`, que es subclase, así que la rama de la línea 45 no se alcanza); `quit`.
- **51–58** Escenarios 1–3: `has_extn("starttls")` → `True`; `MAIL FROM` sin TLS → `530`; tras `starttls` y `ehlo`, `has_extn` → `False`.
- **60–62** Escenarios 4–6: `a@bueno.test` → `250` (SPF y DMARC pass); `a@ejemplo.test` → `550` (DMARC fail → regla RECHAZAR); `a@caido.test` → `451` (SPF TEMPERROR → regla DIFERIR).
- **64–70** Escenario 7: `starttls` con un contexto que no confía en la CA de laboratorio → `ssl.SSLError` (o `SSLCertVerificationError`, normalizado a `SSLError`); si no lanza, «aceptado» = FALLO.
- **72–80** Escenario 8: socket crudo; lee el saludo; `EHLO`; lee hasta la línea `250 ` final; envía `STARTTLS\r\nMAIL FROM:<inyectado@x.test>\r\n` en un solo `sendall`; espera `554`.
- **82–83** resumen y `sys.exit(1 if fallos else 0)`.

---

# 3. `backend_simulado_f5.py`

- **1–8** Docstring: **no es IncideSec**; solo loopback; responde listas vacías de políticas, órdenes y contenido; registra si llegó la clave, **nunca su valor**; termina con SIGTERM.
- **9–11** `import json, sys` y `BaseHTTPRequestHandler`, `HTTPServer`.
- **13–15** puerto, archivo de registro y `BASE = "/api/ingesta/correo"`.
- **18–25** `Manejador.responder(codigo, cuerpo)`: JSON, `Content-Type: application/json` y `Content-Length`.
- **27–33** `do_GET`: `/politicas` → `{"despliegues": []}`, `/ordenes` → `{"ordenes": []}`, `/ordenes/contenido` → `{"solicitudes": []}`; otro → 404.
- **35–45** `do_POST`: lee `Content-Length` octetos; JSON (vacío → `{}`); ruta distinta de `BASE` → 404; añade una línea JSON al registro con `clave_presente` (booleano), `idempotenciaClave` y los eventos; responde `COMPLETADA` con `REGISTRADA` por índice.
- **47–48** `log_message` vacío: sin registro por petición (no escribe cabeceras ni la clave).
- **51** `HTTPServer(("127.0.0.1", PUERTO), Manejador).serve_forever()`: un hilo, solo loopback.

Limitación: no valida la clave ni el contrato completo (no rechaza eventos); sirve para comprobar la forma del evento y la durabilidad del outbox.

---

# 4. `zona-laboratorio.txt`

- **1–3** Comentarios: solo dominios `.test` (RFC 2606/6761); no es un servidor DNS; formato `nombre TIPO valor`, `TEMPFAIL` simula un fallo.
- **6** `bueno.test TXT "v=spf1 ip4:127.0.0.1 -all"`: autoriza al cliente de laboratorio (loopback).
- **7** `_dmarc.bueno.test TXT "v=DMARC1; p=reject"`.
- **10** `ejemplo.test TXT "v=spf1 -all"`: nadie autorizado.
- **11** `_dmarc.ejemplo.test TXT "v=DMARC1; p=reject"`: sin SPF ni DKIM alineados, DMARC falla.
- **14–15** `caido.test TEMPFAIL` y `_dmarc.caido.test TEMPFAIL`.

# 5. `politica-f7.properties`

- **1** comentario: solo laboratorio; la operativa la administra IncideSec (F5).
- **2–5** `formato=incidesec-smtp-politica/1`, `version=1`, `predeterminada=ENTREGAR`, `reglas=2`.
- **6–9** regla 1 `rechazar-dmarc-fail`, prioridad 10, `RECHAZAR`, `dmarc=FAIL`.
- **10–13** regla 2 `diferir-dns-temporal`, prioridad 20, `DIFERIR`, `spf=TEMPERROR`.
- Solo se acepta con `--dns-zona` o `--dns-sistema` (`Politica.desde(p, true)`); sin autenticación, `Principal` sale con código 3 (`abrirCola` → `politicaDe` lanza `IOException`).

---

# 6. Cómo explicarlo en voz alta (≈ 1 minuto)

«El guion de Ubuntu repite en Linux lo probado en Windows y añade lo que Windows no puede: `fsync` de directorios, enlaces simbólicos y permisos reales. Guarda toda la salida con `tee`, trabaja en un directorio temporal que borra al salir con `trap`, genera un certificado de laboratorio con `keytool`, arranca el JAR con TLS obligatorio, una zona DNS de archivo y una política que rechaza los DMARC fallidos, y corre ocho escenarios en Python. Luego comprueba la copia en el buzón, mata el proceso con `kill -9`, lo reinicia y verifica que no duplica, prueba F5 contra un backend simulado sin filtrar la clave, y termina con SIGTERM esperando el código 143. Antes de cada `kill` comprueba que el PID sigue siendo el suyo, y la contraseña del almacén viaja por una variable de entorno, no por la línea de órdenes.»

# 7. Preguntas difíciles

1. **¿Por qué `python3 -I`?** Para que Python no importe módulos del directorio actual o del usuario (un `smtplib.py` plantado).
2. **¿Qué significa `${PIPESTATUS[0]}`?** El código del primer proceso de un *pipe*; `$?` daría el de `tee`.
3. **¿Por qué 143?** 128 + 15 (SIGTERM): la JVM terminó por la señal tras ejecutar sus *hooks*.
4. **¿El guion mata procesos ajenos?** No: `limpiar` y, desde `08c129c`, también los pasos 8 y 10 comprueban con `propio` (vivo y `/proc/<pid>/cmdline` con el nombre del JAR o del backend simulado) antes de enviar la señal. Quedaría el riesgo de que otro proceso del mismo usuario tenga esos nombres.
5. **¿La contraseña del almacén queda expuesta?** Ya no en la línea de órdenes: `-storepass:env` (H-DOC-F5F7-07, `2709d22`). Sigue viviendo en el entorno del guion y de sus hijos mientras corre, y nunca en archivos ni evidencias.

**Errores a evitar:** dar el guion por ejecutado en Ubuntu; tratar `kill -9` como corte de energía; llamar «IncideSec» al backend simulado.
