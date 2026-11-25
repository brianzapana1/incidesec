# 18 — Validación en Ubuntu de F2, F3 y F4 (guía para el estudiante)

> **ESTADO (2026-11-25): PENDIENTE DE VALIDACIÓN UBUNTU.** Nada de esta guía se ha ejecutado en la laptop. Claude **no** ejecuta comandos en Ubuntu: los ejecuta el estudiante y aporta las salidas. Solo entonces se registran en `../15_INFRAESTRUCTURA/LINUX_LAPTOP/04_PRUEBAS_Y_EVIDENCIAS.md` (filas UB-F2, UB-F3 y UB-F4).
>
> - **Guion:** `smtp/scripts/validar-f2-f4-ubuntu.sh` (130 líneas), con `smtp/scripts/escenarios_f2_f4.py` (100 líneas) y `smtp/scripts/politica-laboratorio.properties` (23 líneas), leídos con `git show c7b27fc:<ruta>`.
> - **Código validado:** el de `c7b27fc` (F4, `0.4.0-F4`), que incluye F2 y F3.
> - **Antes de empezar, leer §2 (riesgos detectados al revisar el guion):** dos de ellos pueden hacer fallar o bloquear el guion sin que el servidor tenga ningún defecto.

---

## 1. Orden exacto

En la laptop Ubuntu, en una terminal del usuario normal (no `root`):

```bash
cd ~/proyectos/incidesec && git pull --ff-only && git log -1 --oneline
```
- Debe mostrar **el último commit publicado**, que Claude principal informará al publicar (el de esta documentación o uno posterior que contenga `c7b27fc`). Si muestra otro, detenerse.
- `--ff-only` solo avanza si no hay divergencia: Ubuntu nunca crea commits (regla de `CLAUDE.md`).

Comprobar que el receptor F1 **no** sigue en el 2525:
```bash
ss -ltnp 'sport = :2525'
```
- Esperado: solo la línea de cabecera (`State Recv-Q Send-Q Local Address:Port …`).
- Si aparece un `LISTEN` con `java`, pararlo antes (el guion se niega a seguir: «el puerto 2525 ya esta ocupado: parar el F1 antes»).

Comprobación previa recomendada por el riesgo R1 (§2):
```bash
ls -1 smtp/target/*.jar
```
- Si aparece más de un JAR (por ejemplo `incidesec-smtp-0.1.0-F1.jar` de la validación F1), ejecutar `mvn -B -ntp -f smtp/pom.xml clean`, que solo borra `smtp/target/` (artefactos generados, ignorados por Git).

Ejecutar el guion:
```bash
bash smtp/scripts/validar-f2-f4-ubuntu.sh
```
- Tarda varios minutos (la suite de Maven incluye esperas de tiempo agotado).
- Al final imprime `Evidencias: <ruta>` y `Pasos con fallo: <n>`. Código de salida 0 solo si los 8 pasos dan OK.

---

## 2. Riesgos detectados al revisar el guion (sin corregir)

Hallazgos de esta revisión documental. **No** se cambió el guion: corregirlo es una tarea de código.

> **Corregido el 2026-11-25 en el guion (antes de su primera ejecución):** R1, el paso 2 usa ahora `mvn clean verify` y el paso 3 exige un único JAR; R2, el paso 8 envía SIGTERM (`kill -TERM`) y espera el código **143**, no SIGINT/130. Por eso UB-F4-04 se evalúa con SIGTERM y 143. Las filas siguientes y las fichas 3.13 y 3.25 describen la versión anterior del guion y se conservan como análisis.

| ID | Riesgo | Por qué ocurre | Cómo se nota | Qué hacer |
|---|---|---|---|---|
| R1 (H-UB-F4-01) | Se arranca un JAR **viejo** | El paso 3 elige `JAR=$(ls smtp/target/incidesec-smtp-*.jar \| head -1)`. `ls` ordena alfabéticamente y `mvn verify` **no** borra `target/`: si queda `incidesec-smtp-0.1.0-F1.jar`, va antes que `…-0.4.0-F4.jar` | `jar-sha256.txt` muestra el nombre `0.1.0-F1`; el paso 4 falla porque F1 no conoce `--directorio-cola` (`Configuracion invalida: clave desconocida: directorio-cola` en `servidor-1.log`) | La comprobación previa de §1 |
| R2 (H-UB-F4-02) | El paso 8 puede **quedarse esperando para siempre** | En un *script* no interactivo, Bash arranca los procesos en segundo plano (`&`) con SIGINT y SIGQUIT **ignorados** (manual de Bash, «Signals»: *asynchronous commands ignore SIGINT and SIGQUIT* sin control de trabajos). La JVM no instala su manejador de apagado para una señal que heredó ignorada, así que `kill -INT` no hace nada y `wait` no vuelve. **POR_VERIFICAR** en la laptop: es lo esperable según la documentación de Bash y el comportamiento conocido de HotSpot, pero no se ha observado | Tras `=== 8 Parada ordenada …` no aparece `codigo de salida tras SIGINT` en 10–20 s | En **otra** terminal: `ss -ltnp 'sport = :2525'` para ver el PID y `kill -TERM <PID>`. `wait` devolverá 143 (128 + 15) y el paso 8 dará FALLO por el código, aunque el *hook* se habrá ejecutado. Anotar el resultado tal cual: es evidencia del riesgo |
| R3 | `resumen.txt` puede perder las últimas líneas | `exec > >(tee …)` crea un `tee` en segundo plano; el guion puede terminar antes de que `tee` vacíe su búfer | La terminal muestra `Pasos con fallo: …` y el archivo no | Comparar la terminal con `resumen.txt`; los archivos de cada paso no dependen de esto |
| R4 | El paso 3 siempre da OK | `resultado "3-jar" OK` no comprueba el código de `sha256sum` | `jar-sha256.txt` vacío o con un error | Revisar `jar-sha256.txt` a mano |

El riesgo R2 afecta también a la comprobación propuesta en `12_APAGADO_Y_REGISTRO_F1.md` §6, que usa el mismo patrón (`java … &` y `kill -INT`) desde un guion; en una terminal interactiva, sin guion, no aplica.

---

## 3. Qué hace cada comando del guion

Cada ficha: qué es, qué hace, por qué, banderas, argumentos y rutas, qué ocurre internamente, resultado esperado, cómo detectar un fallo y qué pasaría si se omitiera.

**3.1 `set -u`** (línea 8)
- **Qué es:** opción de Bash. **Qué hace:** convierte en error usar una variable no definida. **Por qué:** un error de escritura (`$EVDI`) daría una ruta vacía. **Banderas:** `-u` = *nounset*. **Internamente:** Bash aborta la orden y, en un guion, termina con error. **Esperado:** nada visible. **Fallo:** `variable sin asignar`. **Si se omitiera:** `rm -rf "$LAB"` con `LAB` vacío no borraría nada peligroso gracias a las comillas, pero otras rutas quedarían mal. El guion **no** usa `set -e`: sigue tras un fallo para recoger todas las evidencias.

**3.2 `git rev-parse --show-toplevel` y `git rev-parse --short HEAD`** (líneas 10 y 12)
- **Qué es:** orden de Git que traduce nombres a rutas o *hashes*. **Qué hace:** la primera da la raíz del clon; la segunda, el *hash* corto del commit actual. **Por qué:** el guion funciona desde cualquier carpeta del clon y nombra la carpeta de evidencias con el commit. **Banderas:** `--show-toplevel` (raíz del árbol de trabajo), `--short` (7 caracteres o más si hay ambigüedad). **Internamente:** Git busca `.git` subiendo directorios y lee `HEAD`. **Esperado:** `/home/<usuario>/proyectos/incidesec` y, por ejemplo, `abc1234`. **Fallo:** `ejecutar dentro del clon de IncideSec` y salida 2. **Si se omitiera:** las rutas relativas (`smtp/pom.xml`) fallarían fuera de la raíz.

**3.3 `date +%Y%m%d-%H%M%S` y `date -Is`** (líneas 13 y 51)
- **Qué hace:** fecha para el nombre de la carpeta (`20261126-101500`) y fecha ISO 8601 con zona para `entorno.txt`. **Por qué:** cada ejecución tiene su carpeta y nunca pisa otra. **Si se omitiera:** dos ejecuciones mezclarían evidencias.

**3.4 `mkdir -p "$EVID" "$HOME/incidesec-lab"`** (línea 15)
- **Qué hace:** crea `~/incidesec-lab/evidencias/f2-f4/<fecha>-<commit>/` y los padres. **Bandera:** `-p` (crea los padres y no falla si ya existen). **Ruta:** distinta de `~/incidesec-lab/evidencias/f1/`, que **no se toca**. **Fallo:** `Permission denied` si `~` no es escribible. **Si se omitiera:** `tee` fallaría al abrir `resumen.txt`.

**3.5 `mktemp -d "$HOME/incidesec-lab/cola-prueba-XXXXXXXX"`** (línea 16)
- **Qué es:** crea un directorio con nombre único e impredecible. **Qué hace:** sustituye las 8 `X` por caracteres aleatorios, crea el directorio con permisos 0700 y escribe su ruta. **Por qué:** la cola de prueba no debe coincidir con ninguna cola real ni con otra ejecución. **Bandera:** `-d` (directorio en vez de archivo). **Internamente:** `mkdtemp(3)`, que falla si el nombre existe y reintenta. **Esperado:** `/home/<usuario>/incidesec-lab/cola-prueba-Ab3dE9xY`. **Si se omitiera:** se usaría una ruta fija que una ejecución anterior pudo dejar con mensajes. La cola vive en `$LAB/cola`; `ColaDurable.abrir` crea sus subdirectorios.

**3.6 `exec > >(tee "$EVID/resumen.txt") 2>&1`** (línea 22)
- **Qué es:** redirección permanente de la salida del propio guion. **Qué hace:** desde esa línea, todo lo que el guion escribe en la salida estándar y en la de errores pasa por `tee`, que lo muestra en la terminal **y** lo guarda en `resumen.txt`. **Por qué:** un único resumen con todos los `RESULTADO`. **Partes:** `exec` sin orden cambia las redirecciones del *shell* actual; `>(…)` es una sustitución de proceso (Bash crea un `tee` y le da un descriptor); `2>&1` manda los errores al mismo sitio. **Internamente:** Bash crea una tubería con nombre en `/dev/fd/N`. **Esperado:** la salida sigue viéndose en la terminal. **Fallo:** `resumen.txt` vacío. **Si se omitiera:** no habría resumen archivado. Limitación R3.

**3.7 `paso`, `resultado` y la variable `FALLOS`** (líneas 24–27)
- **Qué hacen:** `paso` imprime `=== <título> ===`; `resultado <paso> OK|FALLO <motivo>` imprime `RESULTADO <paso>: OK` o `RESULTADO <paso>: FALLO (<motivo>)` y suma 1 a `FALLOS` en caso de fallo. **Por qué:** un formato fijo que se puede buscar con `grep RESULTADO resumen.txt`. **Si se omitiera:** el veredicto dependería de leer toda la salida.

**3.8 `trap limpiar EXIT`** (líneas 28–32)
- **Qué es:** `trap` registra una orden que Bash ejecuta al recibir una señal o, con `EXIT`, al terminar el guion por cualquier motivo. **Qué hace `limpiar`:** si `PID` no está vacío y el proceso vive (`kill -0`), lo mata con `kill -9`; después borra `$LAB` con `rm -rf`. **Por qué:** que un fallo a mitad no deje un servidor escuchando ni la cola de prueba en disco. **Internamente:** `kill -0` no envía señal; solo comprueba si el proceso existe y si se tiene permiso. **Esperado:** al terminar, `ss` vacío en el 2525 y `$LAB` borrado. **Si se omitiera:** tras un `exit 1` en el paso 4, el servidor seguiría vivo. **Nota:** la cola de prueba se borra al final; lo que se conserva es `cola-listado.txt` (sin contenidos).

**3.9 `esperar_puerto` con `seq 1 75`, `ss` y `sleep 0.2`** (líneas 34–40)
- **Qué hace:** hasta 75 veces (15 s), mira si hay un `LISTEN` en el 2525 y espera 0,2 s entre intentos. **Por qué:** la JVM tarda en arrancar; probar los escenarios antes daría «conexión rechazada». **Fallo:** devuelve 1 tras 15 s. **Si se omitiera:** los escenarios fallarían por carrera, no por el servidor.

**3.10 `ss -ltn 'sport = :2525'` y `ss -ltnp 'sport = :2525'`** (líneas 36, 60, 79, 80, 104, 114, 116)
- **Qué es:** `ss` (*socket statistics*, paquete `iproute2`) lista los sockets del núcleo. **Banderas:** `-l` solo en escucha; `-t` TCP; `-n` números en vez de nombres de servicio; `-p` el proceso dueño (para los procesos del propio usuario no hace falta `sudo`). **Filtro:** `'sport = :2525'` = puerto local 2525; las comillas evitan que Bash interprete los espacios. **Internamente:** consulta el núcleo por *netlink* (`sock_diag`). **Esperado:** con el servidor, una línea `LISTEN 0 50 127.0.0.1:2525 0.0.0.0:*` o `[::ffff:127.0.0.1]:2525` (la forma IPv4 mapeada que ya se vio en UB-F1-02); sin servidor, solo la cabecera. **Fallo:** `0.0.0.0:2525` o `*:2525` (escucha en todas las interfaces). **Si se omitiera:** no habría prueba de que el servidor solo escucha en *loopback*.

**3.11 `findmnt -no FSTYPE,OPTIONS -T "$LAB"`** (línea 56)
- **Qué es:** muestra el sistema de archivos que contiene una ruta. **Banderas:** `-n` sin cabecera; `-o FSTYPE,OPTIONS` solo tipo y opciones de montaje; `-T` el sistema de archivos que **contiene** la ruta (no hace falta que sea un punto de montaje). **Esperado:** `ext4 rw,relatime` (o con `errors=remount-ro`). **Por qué:** la durabilidad de F2 depende de ext4 y de sus opciones (`13_IMPLEMENTACION_F2_COLA_DURABLE.md` §5.2). **Fallo:** `tmpfs` (la cola estaría en memoria) o vacío. **Si se omitiera:** no se sabría sobre qué disco se probó.

**3.12 `uname -a`, `java -version`, `mvn -v | head -3`, `python3 --version` y `git status --short -- smtp`** (líneas 52–57)
- **Qué hacen:** núcleo, JDK, Maven (3 primeras líneas), Python y cambios locales en `smtp/`, todo en `entorno.txt`. **Por qué:** reproducibilidad. **Criterio:** `git status --short -- smtp` debe estar vacío; si no, el paso 1 da FALLO («smtp/ tiene cambios locales»): lo probado no sería el commit. **Esperado:** OpenJDK 21.0.13.1, Maven 3.8.7, Python 3.12.3 (versiones de F0-PKG-02).

**3.13 `mvn -B -ntp -f smtp/pom.xml verify > "$EVID/maven-verify.txt" 2>&1` y `$?`** (líneas 63–64)
- **Qué es:** Maven, la herramienta de construcción. **Qué hace:** compila, ejecuta las 132 pruebas (`PruebasSmtpTest` llama a la suite propia) y empaqueta el JAR. **Banderas:** `-B` modo por lotes (sin colores ni preguntas); `-ntp` sin progreso de descargas; `-f smtp/pom.xml` el proyecto de `smtp/` (independiente del backend); `verify` recorre las fases hasta `verify`, incluida `package`. **Redirección:** salida y errores al archivo, sin `tee` (para no llenar la terminal). **`CODIGO_MVN=$?`:** `$?` es el código de salida de la última orden (0 = `BUILD SUCCESS`). **Criterio:** código 0 **y** la línea `fallos: 0, omitidas: 0`. En Linux, `F2-RUT-01` sí puede crear enlaces simbólicos, así que **no debe haber omitidas**. **Esperado:** `Pruebas ejecutadas: 132, correctas: 132, fallos: 0, omitidas: 0` y `BUILD SUCCESS`. **Fallo:** `FALLO <nombre>` o `OMITIDA F2-RUT-01` en el archivo. **Si se omitiera:** se probaría un JAR sin pruebas.

**3.14 `grep -E "Pruebas ejecutadas|OMITIDA|FALLO|BUILD" "$EVID/maven-verify.txt"`** (línea 65)
- **Qué hace:** muestra en la terminal solo las líneas clave. **Bandera:** `-E` expresión regular extendida (`|` = «o»). **Por qué:** el archivo tiene cientos de líneas.

**3.15 `ls smtp/target/incidesec-smtp-*.jar | head -1`** (línea 72)
- **Qué hace:** elige el primer JAR por orden alfabético. **Riesgo R1** (§2). **Esperado:** `smtp/target/incidesec-smtp-0.4.0-F4.jar`.

**3.16 `sha256sum "$JAR" | tee "$EVID/jar-sha256.txt"`** (línea 74)
- **Qué es:** calcula la huella SHA-256 de un archivo. **Esperado:** 64 hexadecimales y el nombre del JAR. **Importante:** **no** coincidirá con el de Windows (`27db0022…f15446`): el `pom.xml` no fija `project.build.outputTimestamp`, así que las fechas dentro del ZIP cambian en cada construcción. Lo que debe coincidir con Windows es la **huella de la política** del paso 4 (UB-F4-03), que no depende de la plataforma. **Si se omitiera:** no se podría saber qué JAR exacto se probó.

**3.17 `java -jar "$JAR" --puerto=2525 --directorio-cola="$COLA" --politicas="$POLITICA" > "$1" 2>&1 &` y `PID=$!`** (líneas 43–44)
- **Qué es:** arranca el servidor empaquetado. **Banderas del servidor:** `--puerto=2525` (puerto de laboratorio, en `127.0.0.1`); `--directorio-cola=$LAB/cola` (activa la cola durable de F2; sin ella el servidor responde `451` a todo, modo F1); `--politicas=…/politica-laboratorio.properties` (activa la política de F4; exige `--directorio-cola`). El resto de límites quedan por defecto: 8 conexiones, 4 por IP, 1000 comandos, 20 mensajes por sesión, 1 MiB por mensaje. **Redirección:** registro a `servidor-1.log` o `servidor-2.log`, **sin `tee`**, para que la señal del paso 8 solo llegue a Java (`12_APAGADO_Y_REGISTRO_F1.md` §4). **`&`:** segundo plano. **`$!`:** PID del último proceso en segundo plano. **Internamente:** `Principal.main` valida la configuración, carga la política, abre la cola (con la recuperación) y abre el puerto. **Esperado en el registro:** `politica version=1 sha256=… reglas=4 predeterminada=ENTREGAR`, `cola: recuperacion validos=0 …`, `escuchando en localhost/127.0.0.1:2525` (forma de `InetSocketAddress.toString`; **POR_VERIFICAR** el texto exacto en Ubuntu) y `cola durable activa: …`. **Fallo:** `Configuracion invalida: …` o `Politica invalida: …` (salida 2), `No se pudo abrir la cola: …` (salida 3), `No se pudo escuchar …` (salida 1). **Riesgo R2:** este `&` es el que hereda SIGINT ignorado.

**3.18 `awk 'NR>1 {print $4}'` y `grep -vqE '^(127\.0\.0\.1|\[::ffff:127\.0\.0\.1\]):2525$'`** (línea 80)
- **Qué hace `awk`:** salta la cabecera (`NR>1`, número de registro mayor que 1) e imprime la 4.ª columna de `ss` (dirección local y puerto). **Qué hace `grep`:** `-v` invierte (muestra lo que **no** coincide), `-q` no imprime y solo devuelve el código, `-E` expresión extendida; el patrón admite solo `127.0.0.1:2525` o `[::ffff:127.0.0.1]:2525`. **Lógica:** si alguna dirección **no** es *loopback*, `grep -vq` devuelve 0 y el paso 4 da FALLO. **Esperado:** `RESULTADO 4-escucha: OK`. **Si se omitiera:** una escucha en `0.0.0.0` pasaría inadvertida.

**3.19 `python3 -I smtp/scripts/escenarios_f2_f4.py 2525 | tee "$EVID/escenarios.txt"` y `${PIPESTATUS[0]}`** (líneas 90–91)
- **Qué es:** el cliente de prueba, solo con la biblioteca estándar (`smtplib`, `socket`, `base64`). **Bandera:** `-I` modo aislado: no añade el directorio actual ni el del *script* a la ruta de módulos y no lee variables `PYTHON*`, para que un archivo `smtplib.py` plantado en la carpeta no se ejecute. **Argumento:** el puerto. **`PIPESTATUS[0]`:** en una tubería, `$?` es el código del **último** proceso (`tee`, casi siempre 0); `PIPESTATUS[0]` es el del **primero** (Python). **Esperado:** 9 líneas `OK`, `Escenarios con fallo: 0` y código 0 (§4). **Fallo:** alguna línea `FALLO <nombre> -> <respuesta>`. **Si se usara `$?`:** un fallo de Python se daría por bueno.

**3.20 `stat -c '%a %n'`** (líneas 95–96)
- **Qué hace:** imprime los permisos en octal (`%a`) y el nombre (`%n`) de la cola, sus subdirectorios y `cola.lock`, y de cada archivo de `mensajes/` y `estado/`. `2>/dev/null` oculta el error si un directorio está vacío. **Esperado:** `700` en `$COLA`, `tmp`, `mensajes`, `estado`, `corruptos` y `huerfanos`; `600` en `cola.lock` y en cada `.eml` y `.properties` (UB-F2-07). **Fallo:** `755` o `644` (el `umask` habría ganado). **Si se omitiera:** los permisos de F2 seguirían sin ninguna prueba (en Windows no se aplican).

**3.21 `grep -hE '^(estado|decision\.accion|decision\.regla|analisis\.indicadores)=' "$COLA"/estado/*.properties`** (línea 97)
- **Banderas:** `-h` sin nombre de archivo delante; `-E` extendida. **Qué hace:** extrae solo el estado, la acción, la regla y los indicadores, **nunca** el remitente, los destinatarios ni el contenido. **Esperado:** 3 bloques (orden de archivo no fijado): `estado=PENDIENTE_ENTREGA` con `decision.accion=ENTREGAR`, `decision.regla=PREDETERMINADA`; `estado=RETENIDO` con `decision.accion=RETENER`, `decision.regla=retener-ejecutables`, `analisis.indicadores=ISC_ADJUNTO,ISC_ADJUNTO_EJECUTABLE,ISC_DOBLE_EXTENSION`; `estado=PENDIENTE_ENTREGA` con `decision.accion=ADVERTIR`, `decision.regla=advertir-html`, `analisis.indicadores=ISC_HTML`. `grep` lee los archivos tal como los escribe `Properties.store`, que puede escapar caracteres; los valores de estas claves no tienen caracteres especiales.

**3.22 `ls "$COLA"/estado/*.properties | wc -l` y `ls -A "$COLA/tmp"`** (líneas 99–100)
- **Qué hacen:** cuentan los estados (deben ser **3**: los dos rechazos no dejan nada) y comprueban que `tmp/` está vacío (`-A` incluye ocultos sin `.` ni `..`). **Fallo:** `aceptados=<n> (se esperaban 3) o tmp/ no vacio`.

**3.23 `kill -9 "$PID"; wait "$PID" 2>/dev/null; PID=""`** (línea 103)
- **Qué es:** `kill -9` envía **SIGKILL**: el núcleo termina el proceso sin que pueda ejecutar nada (ni *shutdown hooks* ni `finally`). **Por qué:** simula una caída del proceso para probar la recuperación de F2. **`wait`:** recoge el proceso muerto (evita un zombi) y devuelve 137 (128 + 9); `2>/dev/null` oculta el aviso `Killed`. **`PID=""`:** para que `limpiar` no intente matarlo otra vez. **Qué NO simula:** un corte de energía; la *page cache* del núcleo sobrevive (F2 §5.4).

**3.24 Rearranque y `grep -q "cola: recuperacion validos=3 temporales_borrados=0 corruptos=0 huerfanos=0" servidor-2.log`** (línea 105)
- **Qué hace:** arranca otra vez con la **misma** cola y busca la línea exacta de `ColaDurable.recuperar`. **Esperado:** los 3 mensajes aceptados siguen ahí, nada temporal, nada corrupto ni huérfano (la línea continúa con ` ignorados=0`). **Fallo:** otro recuento; `servidor-2.log` dirá qué se apartó. **Si se omitiera:** no habría prueba de durabilidad tras SIGKILL en ext4 (en Windows se probó con `TerminateProcess`, `F2-PRO-01`).

**3.25 `kill -INT "$PID"; wait "$PID"; CODIGO_PARADA=$?`** (línea 112)
- **Qué es:** SIGINT (la señal de `Ctrl+C`) **solo** al PID de Java, sin `tee` en medio. **Qué debería pasar:** la JVM ejecuta los *hooks*: `ServidorSmtp.close()` (cierra el puerto y las sesiones y escribe `servidor detenido`) y `ColaDurable.close()` (suelta el cerrojo); el proceso termina con 130 (128 + 2). **`wait` y `$?`:** `wait` espera al proceso y su código queda en `$?`. **Esperado:** `codigo de salida tras SIGINT: 130`, `ss` vacío, y la línea `servidor detenido` en `servidor-2.log`. **Riesgo R2:** la señal puede estar ignorada (§2). **Observación F1:** el guion imprime si `servidor detenido` aparece o no; como no hay `tee`, el resultado distingue las hipótesis 1 y 2 de `12_APAGADO_Y_REGISTRO_F1.md` §6 para la observación abierta de UB-F1-05.

**3.26 `[ "$FALLOS" -eq 0 ]`** (línea 130)
- **Qué hace:** la última orden decide el código de salida del guion: 0 si no hubo fallos, 1 si los hubo.

---

## 4. Escenarios que ejecuta `escenarios_f2_f4.py`

| # | Línea de salida | Qué envía | Esperado | Qué prueba |
|---|---|---|---|---|
| 1 | `F2 mensaje valido aceptado y encolado` | `smtplib`: cabeceras completas y una línea que empieza por `.` (con *dot-stuffing*) | `250 2.0.0 OK queued as ` | F2; política `PREDETERMINADA` → `PENDIENTE_ENTREGA` |
| 2 | `F2 octeto NUL rechazado` | `socket` crudo: `a\x00b` | `550 5.6.0` | F2, `LectorDatos.octetoInvalido`; nada se guarda |
| 3 | `F3 NOOP dentro del tope` | `NOOP` en la misma sesión | `250` | F3: la sesión sigue tras un rechazo |
| 4 | `F3 relay a dominio externo` | `RCPT TO:<victima@externo.test>` | `550` | Antirrelay con la cola activa |
| 5 | `F3 %-hack` | `RCPT TO:<victima%externo.test@lab.invalid>` | `550` | Antirrelay |
| 6 | `F4 adjunto ejecutable aceptado (se retiene)` | `multipart/mixed` con `factura.pdf.exe` en base64 | `250 2.0.0 OK queued as ` | Regla `retener-ejecutables` → `RETENIDO` |
| 7 | `F4 remitente de dominio vetado rechazado` | `MAIL FROM:<malo@spam.test>` | `550 5.7.1` | Regla `rechazar-spam`; nada se guarda |
| 8 | `F4 puntuacion alta diferida` | Sin `From`, `Date` ni `Message-ID` y `http://10.1.1.1/` (3 + 1 + 1 + 3 = 8) | `451 4.7.1` | Regla `diferir-puntuacion`; nada se guarda |
| 9 | `F4 html advertido (se acepta)` | `Content-Type: text/html` | `250 2.0.0 OK queued as ` | Regla `advertir-html` → `PENDIENTE_ENTREGA` |

Todas las direcciones son de dominios reservados y el contenido es sintético. No se abre ningún enlace.

---

## 5. Evidencias esperadas

Carpeta `~/incidesec-lab/evidencias/f2-f4/<fecha>-<commit>/` (nunca sobrescribe `f1/`):

| Archivo | Paso | Contenido |
|---|---|---|
| `resumen.txt` | Todos | Toda la salida del guion, con las líneas `RESULTADO` |
| `entorno.txt` | 1 | Commit completo, fecha, núcleo, Java, Maven, Python, sistema de archivos de la cola y cambios locales en `smtp/` |
| `maven-verify.txt` | 2 | Salida completa de `mvn verify` |
| `jar-sha256.txt` | 3 | Huella y nombre del JAR |
| `servidor-1.log` | 4–7 | Registro del primer arranque (política, recuperación vacía, escenarios, decisiones) |
| `ss-escucha.txt` | 4 | `ss -ltnp` con el servidor en marcha |
| `escenarios.txt` | 5 | Las 9 líneas y el total |
| `cola-listado.txt` | 6 | Permisos y las líneas de estado, decisión e indicadores (sin cuerpos ni direcciones) |
| `ss-tras-kill9.txt` | 7 | `ss` tras SIGKILL: solo la cabecera |
| `servidor-2.log` | 7–8 | Registro del segundo arranque (recuperación) y de la parada |
| `parada.txt` | 8 | Código de salida, `ss` y la línea `servidor detenido` si aparece |

Antes de pegar cualquier archivo en el chat, revisar que no contenga datos personales: no debería, porque solo hay direcciones de dominios reservados, pero `entorno.txt` incluye el nombre de la máquina (`uname -a`).

---

## 6. Criterios de aceptación

| ID | Criterio | Evidencia |
|---|---|---|
| UB-F2-01 | Commit esperado, `smtp/` sin cambios locales y la cola sobre ext4 | `entorno.txt`, `RESULTADO 1-entorno: OK` |
| UB-F2-02 | `mvn verify` con `BUILD SUCCESS` y `fallos: 0, omitidas: 0` (132 de 132: en Linux `F2-RUT-01` se ejecuta) | `maven-verify.txt`, `RESULTADO 2-maven: OK` |
| UB-F2-03 | Huella del JAR `0.4.0-F4` registrada (distinta de la de Windows, §3.16) | `jar-sha256.txt` |
| UB-F2-04 | Escucha solo en `127.0.0.1:2525` (o su forma IPv4 mapeada) | `ss-escucha.txt`, `RESULTADO 4-escucha: OK` |
| UB-F2-05 | Escenario 1 con `250 … queued as` y escenario 2 con `550 5.6.0` | `escenarios.txt` |
| UB-F2-06 | Exactamente 3 archivos de estado (2 `PENDIENTE_ENTREGA` y 1 `RETENIDO`) y `tmp/` vacío | `cola-listado.txt`, `RESULTADO 6-cola: OK` |
| UB-F2-07 | Permisos 700 en la cola y sus 5 subdirectorios; 600 en `cola.lock`, `.eml` y `.properties` | `cola-listado.txt` (comprobación visual: el guion no la automatiza) |
| UB-F2-08 | Tras `kill -9`, puerto libre y `cola: recuperacion validos=3 temporales_borrados=0 corruptos=0 huerfanos=0` | `ss-tras-kill9.txt`, `servidor-2.log`, `RESULTADO 7-recuperacion: OK` |
| UB-F3-01 | Escenarios 3, 4 y 5: `NOOP` 250, *relay* 550 y `%-hack` 550 | `escenarios.txt` |
| UB-F3-02 | Las 12 pruebas `F3-*` correctas dentro de la suite | `maven-verify.txt` (no hay líneas `FALLO F3-`) |
| UB-F4-01 | Escenarios 6 a 9: `250`, `550 5.7.1`, `451 4.7.1` y `250`; `RETENIDO` con `retener-ejecutables` y `PENDIENTE_ENTREGA` con `advertir-html` | `escenarios.txt`, `cola-listado.txt`, `RESULTADO 5-escenarios: OK` |
| UB-F4-02 | Registro de arranque `politica version=1 sha256=76bb4fff…187c79 reglas=4`, con la **misma** huella que en Windows (la forma canónica no depende de la plataforma) | `servidor-1.log` |
| UB-F4-03 | Ninguna línea de los registros del servidor contiene direcciones ni contenido de los mensajes | `servidor-1.log` y `servidor-2.log` (revisión visual; en la suite, `F3-LOG-01`) |
| UB-F4-04 | Tras SIGTERM (guion corregido el 2026-11-25): código 143 y puerto libre; se registra si aparece `servidor detenido` (resuelve o mantiene la observación de UB-F1-05) | `parada.txt`, `RESULTADO 8-parada: OK`. R2 ya no aplica al guion corregido |

Veredicto: **SUPERADA** solo con los archivos de evidencia; **DECLARADA** si el estudiante resume el resultado sin aportar los archivos (como en UB-F1).

---

## 7. Qué NO prueba esta validación

- **Un corte de energía:** `kill -9` mata el proceso, pero el núcleo sigue vivo y vuelca su *page cache*. La durabilidad frente a un apagado brusco necesitaría cortar la alimentación, que no se hace.
- **La caché de escritura del disco:** un disco que confirma escrituras que aún están en su memoria interna puede perder datos aunque se haga `fsync` (F2 §5.5). No se comprueba el modelo ni la configuración del disco.
- **Clientes SMTP reales distintos de `smtplib`** (Postfix, Thunderbird): solo `smtplib` y `socket`.
- **Varias direcciones IP:** todo llega desde `127.0.0.1`.
- **Carga:** ni rendimiento ni memoria con mensajes de 10 MiB (H-F4-05).
- **Entrega, órdenes de liberación, SPF/DKIM/DMARC:** no existen.

---

## 8. Para la defensa

### 8.1 Explicación oral de un minuto

> «Para validar F2, F3 y F4 en Ubuntu preparé un guion que hace todo en orden y deja evidencias en una carpeta con la fecha y el commit, sin tocar las de F1. Primero registra el entorno, incluido el sistema de archivos de la cola, que debe ser ext4. Después ejecuta las 132 pruebas con Maven y exige cero omitidas, porque en Linux sí se puede probar el rechazo de enlaces simbólicos. Arranca el JAR con una cola temporal y la política de laboratorio, comprueba con `ss` que solo escucha en 127.0.0.1 y lanza nueve escenarios con Python en modo aislado. Revisa que queden exactamente tres mensajes con sus estados y permisos 700 y 600, mata el servidor con `kill -9` y comprueba que al arrancar recupera los tres. Por último lo para con SIGINT. Al revisar el guion encontré dos riesgos que no son del servidor: puede elegir un JAR viejo de F1, y en un guion no interactivo el SIGINT puede llegar ignorado. Esto no prueba un corte de energía.»

### 8.2 Preguntas difíciles

1. **¿Por qué `PIPESTATUS[0]` y no `$?`?** Porque en `python3 … | tee archivo`, `$?` es el código de `tee`, que casi siempre es 0. `PIPESTATUS[0]` es el de Python, el que dice si los escenarios pasaron.
2. **¿Por qué el servidor se arranca sin `tee`?** Para que la señal de parada llegue solo a Java. Con una tubería, `Ctrl+C` llegaría también a `tee`, que moriría antes de escribir la última línea, y no se podría saber si el servidor la escribió (`12_APAGADO_Y_REGISTRO_F1.md`).
3. **¿Prueba `kill -9` que el `250` es durable?** Prueba que un mensaje confirmado sobrevive a la muerte del proceso. No prueba que sobreviva a un corte de energía, porque los datos pueden estar todavía en la memoria del núcleo, que no muere con el proceso.
4. **¿Por qué el SHA-256 del JAR no coincide con el de Windows y el de la política sí?** El JAR es un ZIP con las fechas de construcción y el `pom.xml` no fija una fecha reproducible. La huella de la política se calcula sobre su forma canónica, un texto que no depende de la máquina ni de la fecha.
5. **Si el paso 8 se queda bloqueado, ¿falla el servidor?** No necesariamente. En un guion no interactivo, un proceso en segundo plano hereda SIGINT ignorado y la JVM no lo atiende. Se comprueba enviando SIGTERM desde otra terminal: si el servidor se para y registra `servidor detenido`, el problema era del guion.

### 8.3 Errores conceptuales que evitar

- Decir que la validación prueba la durabilidad frente a un corte de energía.
- Dar el paso 3 por bueno sin mirar el nombre del JAR.
- Usar `$?` tras una tubería para juzgar el primer proceso.
- Confundir el código 143 (SIGTERM, guion corregido) con 130 (SIGINT, `Ctrl+C` en una terminal interactiva).
- Registrar como «SUPERADA» una prueba sin los archivos de evidencia: es «DECLARADA».
