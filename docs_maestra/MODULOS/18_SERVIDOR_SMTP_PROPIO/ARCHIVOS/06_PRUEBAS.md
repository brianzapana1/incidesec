# F1 — Pruebas: archivos, ejecución y evidencia

> **Estado (2026-11-24):** **68 pruebas**, todas **EJECUTADAS EN WINDOWS** el 2026-11-24 con 68 correctas y 0 fallos, con `mvn -B -ntp clean verify` y con el ejecutor directo (§3b). Hasta el 2026-11-20 eran 56. En Ubuntu **NO se ejecutaron**. Código en `smtp/src/test/java/com/incidesec/smtp/`.
>
> **Estado (2026-11-25, F2, commit local `730c414`):** **99 pruebas registradas** (68 de F1, 29 de `PruebasCola` y 2 nuevas de integración). `mvn -B -ntp verify` en Windows: `BUILD SUCCESS` y `Pruebas ejecutadas: 98, correctas: 98, fallos: 0, omitidas: 1`. La omitida es `F2-RUT-01` (Windows no permite crear enlaces simbólicos sin privilegio). **PENDIENTE DE VALIDACIÓN UBUNTU.** Detalle por prueba: `../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §14 y §3c de este documento.
>
> **Estado (2026-11-25, F3 `2081c45` y F4 `c7b27fc`):** F3 añade `PruebasAbuso` (12 pruebas): **111 registradas**, 110 correctas y 1 OMITIDA en Windows. F4 añade `PruebasPoliticas` (21 pruebas): **132 registradas**; `mvn -B -ntp verify` en Windows (JDK 21.0.9) dio 131 correctas, 0 fallos y 1 OMITIDA (`F2-RUT-01`). **PENDIENTE DE VALIDACIÓN UBUNTU** (`../16_VALIDACION_UBUNTU_F2_F4.md`). Detalle por prueba: `../14_IMPLEMENTACION_F3_ABUSO.md` §5 y `../15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` §10; ejecución en §3d.
>
> **Estado (2026-11-25, revisión `356406a`, F5 `fc258fb`, F6 `7baa204` y F7 `a3fcdb7`):** `PruebasPoliticas.registrarRevision` (7 `REV-*`), `PruebasF5` (16), `PruebasF6` (9) y `PruebasF7` (14): **178 registradas**. Según el coordinador, `mvn -B -ntp verify` en Windows dio 177 correctas, 0 fallos y 1 OMITIDA (`F2-RUT-01`); este documento no lo reejecutó. **PENDIENTE DE VALIDACIÓN UBUNTU.** Archivos, ayudantes y cuerpo de cada prueba: `14_PRUEBAS_F5_F7.md`.

## 1. Por qué no hay JUnit

> **Actualizado el 2026-11-24 (`6a1b793`, H-F1-03).** `mvn test`, `mvn package` y `mvn verify` **ejecutan la suite completa** y fallan si una prueba falla, todavía sin JUnit:
> - **Cómo:** `PruebasSmtpTest` es una clase pública con el método `testSuiteCompletaF1()`. Surefire la detecta por el sufijo `Test` y, al no haber JUnit ni TestNG en el *classpath*, la ejecuta como **prueba POJO** con su proveedor `surefire-junit3`, informado en el registro como `Using auto detected provider org.apache.maven.surefire.junit.JUnit3Provider`. Una excepción en un método `test*` es un fallo.
> - **El método:** llama a `PruebasSmtp.ejecutar()`, que ejecuta las 68 pruebas y devuelve el número de fallos. Si no es 0, lanza `AssertionError`.
> - **Dependencia:** ninguna nueva en el `pom.xml` y ningún complemento nuevo. El proveedor `org.apache.maven.surefire:surefire-junit3:3.5.6` (23,5 KiB, Apache-2.0, misma versión que el complemento ya fijado) lo resuelve el propio `maven-surefire-plugin` 3.5.6, igual que su `surefire-booter`. Se descargó de Maven Central una vez el 2026-11-24. En Ubuntu se descargará en la primera compilación.
> - **Limitación:** Surefire informa `Tests run: 1`, porque ve **una** prueba (la suite). El detalle de las 68 está en la salida estándar (`OK` o `FALLO` por prueba, y el resumen `Pruebas ejecutadas: 68, correctas: 68, fallos: 0`).
> - **Comprobación de que un fallo rompe la compilación:** en una **copia temporal** fuera del repositorio se cambió una expectativa de `I-CON-01`. El resultado fue `Pruebas ejecutadas: 68, correctas: 66, fallos: 2`, `Tests run: 1, Failures: 1` y código 1. El repositorio no se modificó.
> - **Alternativa descartada:** `exec-maven-plugin` para ejecutar `PruebasSmtp.main` en la fase `verify`. Sería un complemento nuevo.
> - **`-DskipTests`** sigue saltando las pruebas: no se usa para validar.

La autorización de F1 exige proponer **antes** cualquier dependencia de prueba. Mientras no se apruebe, las pruebas usan un ejecutor propio de unas 100 líneas, que solo depende del JDK.

**Propuesta pendiente de aprobación** (DP-SMTP-08):

| Campo | Valor |
|---|---|
| Nombre | `org.junit.jupiter:junit-jupiter` (JUnit 5), con `maven-surefire-plugin` |
| Versión | La misma rama que usa el backend con Spring Boot 4.1.2; **POR VERIFICAR** el número exacto con `mvn dependency:tree` en `backend/` |
| Licencia | EPL-2.0 |
| Función | Anotaciones `@Test`, pruebas parametrizadas, informes de Surefire y `mvn verify` con recuento automático |
| Coste | Ninguno; se descarga de Maven Central al compilar |
| Alternativa sin dependencia | La actual: `PruebasSmtp` con `java -cp …` |

Si se aprueba, la migración es directa: cada `prueba("…", () -> …)` pasa a ser un método `@Test`.

## 2. Archivos de prueba (A–J común por archivo)

| Archivo | Líneas | Métodos | Responsabilidad |
|---|---:|---|---|
| `PruebasSmtp.java` | 118 | Constructor privado, `prueba`, `main`, `ejecutar` (desde el 2026-11-24), `capturarRegistro`, `igual`, `empieza`, `verdadero` y `lanza`; la interfaz `Prueba.ejecutar`; el `Handler` anónimo (`publish`, `flush` y `close`) | Ejecutor y aserciones. Captura **todo** el registro de `com.incidesec.smtp` (y lo silencia en la consola) para `I-LOG-01`. `ejecutar()` corre la suite una sola vez por JVM (una segunda llamada lanza `IllegalStateException`) y devuelve los fallos. `main` termina con 0 si todas pasan y con 1 si alguna falla |
| `PruebasSmtpTest.java` (**nuevo el 2026-11-24**) | 16 | `testSuiteCompletaF1()` | Puente POJO con Surefire (§1). Lanza `AssertionError` si `ejecutar()` devuelve fallos |
| `ClientePrueba.java` | 98 | Constructor, `respuesta`, `enviar`, `bruto`, `hayDatos`, `cerradoPorServidor`, `linea` y `close` | Cliente TCP **crudo**: envía los octetos tal cual (ISO-8859-1, un carácter por octeto) para poder enviar CR y LF sueltos. `respuesta` une las líneas `250-`. `cerradoPorServidor` distingue el cierre de un simple silencio |
| `PruebasUnitarias.java` | 268 | Constructor privado, `lector`, `texto` y `registrar` | 33 pruebas sin red, con `ByteArrayInputStream` (28 hasta el 2026-11-20; nuevas `U-POL-02`, `U-CFG-04`, `U-CFG-05`, `U-LIN-08` y `U-DAT-09`) |
| `PruebasIntegracion.java` | 483 | Constructor privado, `config`, `base`, `con`, `ConServidor.ejecutar`, `Captura.aceptar` (desde el 2026-11-24 también guarda el `Sobre`), `hastaDestinatario`, `destinatariosDelSobre` (nuevo), `registrar` y `direccionNoLoopback` | 35 pruebas con **TCP real** (28 hasta el 2026-11-20; nuevas `I-RCP-01` a `05`, `I-TMP-03` e `I-DAT-04`) sobre 127.0.0.1 y puerto efímero. `con` arranca y cierra un servidor por prueba (`try`-con-recursos). `Captura` es el doble que dice `DURABLE`, **solo** para probar el camino del 250 |
| `PruebasIntegracion.java` **desde el 2026-11-25 (F2, `730c414`)** | 543 | `Captura.aceptar` **eliminado**; nuevos `Captura.abrir` (con una clase anónima `Borrador`: `salida`, `confirmar` y `close`), la interfaz `Confirmacion` (`confirmar`) y `confirmaCon` (con otra clase anónima `Borrador`: `salida`, `confirmar` y `close`). 18 métodos | 37 pruebas: nuevas `I-ACE-03` e `I-ACE-04`; `I-ACE-01` cambia (451 al DATA, antes del 354) e `I-CON-01` espera el banner sin «F1». `Captura` guarda lo escrito en un búfer y responde `250 2.0.0 OK` con el id `CAPTURA`; su contador `llamadas` cuenta **confirmaciones**, no aperturas. `confirmaCon(f)` crea una aceptación que descarta el contenido y responde lo que diga `f`, para simular fallos y respuestas de la confirmación |
| `PruebasSmtp.java` **desde el 2026-11-25 (F2)** | 132 | Nueva clase `Omitida extends RuntimeException` con su constructor. 14 métodos | `ejecutar` registra también `PruebasCola`. Una prueba que lanza `Omitida` se imprime `OMITIDA` con su motivo y **no** cuenta como correcta ni como fallo. Resumen: `Pruebas ejecutadas: <total − omitidas>, correctas: <total − fallos − omitidas>, fallos: <n>, omitidas: <n>` |
| `PruebasCola.java` (**nuevo el 2026-11-25, F2**) | 626 | Constructor privado; interfaz `ConDirectorio.ejecutar`; ayudantes `enTemporal`, `enviarMensaje`, `idDe`, `nombres`, `sha256`, `sinRastro`, `ejemplo`, `falloEnCompromiso`, `registrar`, `hastaDestinatario2`, `lanzarServidor` y `puertoDe`; clase `Falla` (constructor, `quizas`, `crear`, `forzar`, `mover`, `sincronizarDirectorio`, `espacioUtil` y `sincronizaDirectorios`); en `registrar`, 3 clases anónimas (un `OutputStream` con 2 `write` en `F2-DAT-02`; un `Borrador` con `salida`, `confirmar` y `close` y, dentro, un `OutputStream` con 1 `write` en `F2-FAL-09`). 28 métodos | 29 pruebas de la cola (`F2-*`), en directorios temporales propios con datos ficticios |
| `PruebasAbuso.java` (**nuevo el 2026-11-25, F3, `2081c45`**) | 262 | Constructor privado; `esperar(BooleanSupplier)` (hasta 150 × 20 ms = 3 s); `registrar` (11 pruebas); `registrarRevisionDelRegistro` (`F3-LOG-01`); en `F3-EXC-01`, una clase anónima `Borrador` (`salida`, `confirmar` y `close`) con, dentro, un `OutputStream` anónimo (`write`, que lanza `IllegalStateException`). 8 métodos | 12 pruebas de abuso (`F3-*`). Reutiliza `PruebasIntegracion.config`, `base`, `con`, `hastaDestinatario` y `Captura`, y `PruebasCola.enTemporal`, `enviarMensaje`, `hastaDestinatario2`, `idDe`, `nombres` y `sinRastro`. `F3-LOG-01` lee `PruebasSmtp.REGISTRO` bajo su monitor |
| `PruebasPoliticas.java` (**nuevo el 2026-11-25, F4, `c7b27fc`**) | 404 | Constructor privado y 10 ayudantes estáticos: `correo` (texto a octetos US-ASCII), `analizar`, `ind` (solo los indicadores), `sha256`, `multipart(boundary, partes…)`, `adjunto(nombre, datos)` (base64 con `Base64.getMimeEncoder`), `politica(texto)` (`Properties` + `Politica.desde`), `enviar(cola, remitente, texto)` (sesión completa con *dot-stuffing*; devuelve la respuesta a DATA), `estado(dir, id)` (`Metadatos.leer` del archivo de estado) y `registrar`. Constantes `SOBRE`, `CABECERAS_OK`, `LIMITES` y `POLITICA` (la misma política que `smtp/scripts/politica-laboratorio.properties`, con `version=3`). 11 métodos | 21 pruebas `F4-*` con correos **sintéticos**: analizador, esquema y semántica de la política, integración con la cola real y regresión de F2 |
| `PruebasSmtp.java` **desde F3/F4** | 134 (F3) y 135 (F4) | Sin métodos nuevos (14) | F3: `ejecutar` registra `PruebasAbuso.registrar()` y, **siempre la última**, `PruebasAbuso.registrarRevisionDelRegistro()`. F4: registra `PruebasPoliticas.registrar()` entre las dos |
| `PruebasCola.java` **desde F4** | 626 | Sin métodos nuevos (28) | `ejemplo(id)` pasa `Map.of()` como `atributos` de `Metadatos` (componente nuevo). `PruebasAbuso` y `PruebasPoliticas` reutilizan sus ayudantes |

- **A–C.** Paquete `com.incidesec.smtp` en `src/test/java`. Solo `PruebasSmtpTest` termina en `Test`; las demás clases no las ejecuta Surefire directamente, sino a través de ella.
- **`destinatariosDelSobre(conf, esperados, pares…)`:** abre una transacción, envía cada `RCPT` y compara su respuesta, termina DATA contra `Captura` (doble durable) y compara la lista de destinatarios que llegó al `Sobre`. Es la única forma de observar la deduplicación, porque con la aceptación real de F1 el mensaje nunca se entrega.
- **D.** `main` o `PruebasSmtpTest` → `ejecutar` → `capturarRegistro` → `registrar` de las unitarias y de integración → ejecuta en orden → resumen.
- **E.** Usan las clases públicas de `main`.
- **F.** Imprime `OK` o `FALLO` por prueba y el resumen.
- **H.** Sin dependencias.
- **I.** Las propias.
- **J.** «¿Cómo sé que una prueba no pasa siempre?» Durante el desarrollo fallaron 2, y se corrigieron (§4).

**Ayudantes de `PruebasCola` (F2, 2026-11-25):**
- **`enTemporal(cuerpo)`:** crea `isc-cola-*` en el directorio temporal del sistema, ejecuta la prueba y lo borra entero (`Files.walk` en orden inverso), también si la prueba falla.
- **`enviarMensaje(c)`:** `hastaDestinatario`, `DATA` (exige el `354`) y el contenido con una línea `..linea con punto`; devuelve la respuesta final.
- **`idDe(respuesta)`:** exige `250 2.0.0 OK queued as <20 [0-9A-Z]>` y devuelve el id.
- **`nombres(dir)`:** nombres del directorio, ordenados.
- **`sha256(byte[])`:** huella independiente de la del servidor.
- **`Falla(operacion, n)`:** un `SistemaArchivos` que delega en `REAL` y lanza `IOException("falla simulada en <op>")` en la n-ésima llamada de `operacion` (`crear`, `forzar`, `mover` o `sincronizar`). `quizas` cuenta las llamadas bajo `synchronized`. Su campo `volatile long espacio` fija lo que devuelve `espacioUtil` (por defecto `Long.MAX_VALUE`).
- **`sinRastro(dir)`:** `tmp/`, `mensajes/` y `estado/` vacíos.
- **`ejemplo(id)`:** unos `Metadatos` ficticios con 2 destinatarios.
- **`falloEnCompromiso(op, n)`:** abre una cola con `Falla(op, n)`, envía un mensaje, exige `451`, un `NOOP` 250, 0 aceptados, 0 en curso y `sinRastro`. La recuperación al abrir hace 5 llamadas a `sincronizar`, por eso `F2-FAL-06` y `08` usan la 6 y la 7.
- **`hastaDestinatario2(c)`:** `MAIL` y `RCPT` para una segunda transacción en la misma sesión.
- **`lanzarServidor(dir)`:** arranca `com.incidesec.smtp.arranque.Principal` en **otra JVM** (`java.home/bin/java -cp <clases>`), con `--puerto=0`, `--max-octetos-mensaje=2048`, `--min-libre-octetos=0` y `--directorio-cola=<dir>`, la entrada desde `NUL` o `/dev/null` y la salida de error unida a la estándar. Usa las clases compiladas, **no** el JAR.
- **`puertoDe(p)`:** lee la salida del proceso hasta la línea «escuchando en …:<puerto>» (15 s como máximo) y deja un hilo *daemon* vaciándola para que el proceso no se bloquee.

## 3. Ejecución real del 2026-11-20 (Windows 11, JDK 21.0.9 de Oracle, Maven 3.9.14)

```powershell
cd smtp
mvn -B -ntp -o clean package
java -cp "target/classes;target/test-classes" com.incidesec.smtp.PruebasSmtp
```

**Compilación:**
- `Compiling 12 source files … [debug release 21]`;
- `Compiling 4 source files` (pruebas);
- `Building jar: …\smtp\target\incidesec-smtp-0.1.0-F1.jar`;
- `BUILD SUCCESS`, sin avisos de `-Xlint:all`;
- `-o` (sin conexión): los complementos de Maven ya estaban en la caché local.

**Pruebas:** `Pruebas ejecutadas: 56, correctas: 56, fallos: 0` (código de salida 0).

| Grupo | Pruebas | Qué cubre |
|---|---:|---|
| `U-LIN` | 7 | CRLF, LF y CR sueltos, CR CR LF, 512 frente a 513 octetos, EOF a mitad de línea, plazo de sesión |
| `U-DAT` | 11 | *Dot-stuffing*, terminación, mensaje vacío, punto dentro de una línea, P-SMUG-01 (4 variantes), tamaño en el límite y superado, línea de 1000 frente a 1001 octetos, EOF en DATA |
| `U-CMD` | 2 | Verbo y argumento; caracteres de control y de 8 bits |
| `U-RUT` | 3 | Rutas válidas, 13 inválidas, longitudes |
| `U-POL` | 1 | Permitido, desconocido y relay |
| `U-CFG` | 3 | Valores predeterminados, argumentos, 10 configuraciones inválidas |
| `U-SOB` | 1 | Copia defensiva |
| `I-CON` | 2 | Banner, QUIT y cierre; escucha solo en 127.0.0.1 |
| `I-SMTP` | 5 | EHLO exacto, HELO, transacción F1 con 451, RSET, NOOP, VRFY, 502 |
| `I-SEQ` | 4 | Fuera de orden, sintaxis, demasiados errores, comandos encadenados |
| `I-DAT` | 3 | *Dot-stuffing* de extremo a extremo, LF suelto en un comando, *smuggling* |
| `I-LIM` | 5 | SIZE declarado, tamaño sin declarar, línea de 600 octetos, destinatarios, conexiones |
| `I-REL` | 1 | Relay y buzón desconocido |
| `I-TMP` | 2 | Tiempo de lectura; plazo frente a un cliente lento |
| `I-DES` | 1 | Desconexión a mitad de DATA |
| `I-MUL` | 1 | 4 sesiones simultáneas |
| `I-ACE` | 2 | Fallo de la aceptación; F1 nunca da 250 |
| `I-PAR` | 1 | `close()` cierra las sesiones activas |
| `I-LOG` | 1 | El registro no contiene cuerpos ni direcciones |

**Prueba manual con un cliente de terceros:** Python con `smtplib`, de la biblioteca estándar, contra el JAR en ejecución:

```text
Get-NetTCPConnection -LocalPort 2525 -State Listen  →  127.0.0.1  2525  Listen
send: 'ehlo cliente.test'                             reply: 250-smtp.lab.invalid / 250-SIZE 1048576 / 250 ENHANCEDSTATUSCODES
send: 'mail FROM:<remitente@origen.test> size=39'     reply: 250 2.1.0 OK
send: 'rcpt TO:<buzon@lab.invalid>'                   reply: 250 2.1.5 OK
send: 'data'                                          reply: 354 End data with <CR><LF>.<CR><LF>
send: b'Subject: F1\r\n\r\nHola\r\n..linea con punto\r\n.\r\n'
                                                      reply: 451 4.3.0 Message validated but not stored: no durable queue in F1, try again later
send: 'rset'                                          reply: 250 2.0.0 OK
send: 'mail FROM:<remitente@origen.test> size=1'      reply: 250 2.1.0 OK
send: 'rcpt TO:<x@ajeno.test>'                        reply: 550 5.7.1 Relaying denied
send: 'quit'                                          reply: 221 2.0.0 Bye
```

Registro del servidor (sin cuerpo ni direcciones):

```text
INFO ServidorSmtp - escuchando en localhost/127.0.0.1:2525
INFO Principal - F1 de laboratorio: sin cola durable; todo DATA valido recibe 451 (no se acepta correo)
INFO ServidorSmtp - c1 conexion abierta desde /127.0.0.1:56598
INFO SesionSmtp - c1 DATA octetos=39 defecto=NINGUNO sha256=6d8ca44bb7e794d6fbe7b456653be2f7ae1066f9d4a9b81dbe6b6f76202201e2 respuesta=451
INFO ServidorSmtp - c1 conexion cerrada
```

Se comprueba:
1. `smtplib` envió `..linea` con *dot-stuffing*.
2. El servidor contó 39 octetos, sin el punto duplicado ni la terminación: `Subject: F1\r\n` (13) + `\r\n` (2) + `Hola\r\n` (6) + `.linea con punto\r\n` (18) = 39. Es el mismo tamaño que declaró `smtplib` en `size=39`.
3. `smtplib` usó `SIZE=`, que solo envía si el servidor anuncia `SIZE`.

## 3b. Ejecución real del 2026-11-24 (Windows 11, JDK 21.0.9 de Oracle, Maven 3.9.14, código de `6a1b793`)

| Ejecución | Resultado literal | Código |
|---|---|---|
| `mvn -B -ntp clean verify` | `Using auto detected provider org.apache.maven.surefire.junit.JUnit3Provider`; `Pruebas ejecutadas: 68, correctas: 68, fallos: 0`; `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS` | 0 |
| Copia temporal con una expectativa rota | `Pruebas ejecutadas: 68, correctas: 66, fallos: 2`; `Tests run: 1, Failures: 1`; `AssertionError: 2 prueba(s) de la suite F1 fallaron` | 1 |
| `java -cp "target/classes;target/test-classes" com.incidesec.smtp.PruebasSmtp` | `Pruebas ejecutadas: 68, correctas: 68, fallos: 0` | 0 |

**Prueba manual con el JAR** (`java -jar target\incidesec-smtp-0.1.0-F1.jar --puerto=2525`, escuchando en `127.0.0.1:2525`), con los scripts de `../10_IMPLEMENTACION_F1.md` §7.6 y §7.7 y un tercero por socket:

| Caso | Respuesta observada |
|---|---|
| EHLO | `250 smtp.lab.invalid / SIZE 1048576 / ENHANCEDSTATUSCODES` |
| RCPT a `alguien@ejemplo.com` | `550 5.7.1 Relaying denied` |
| RCPT a `nadie@lab.invalid` | `550 5.1.1 Mailbox unavailable` |
| DATA de 7 bits válido | `451 4.3.0 Message validated but not stored: no durable queue in F1, try again later` |
| `parte1\n.\nMAIL FROM:…` (*smuggling*) | `550 5.6.0 Bare CR or LF not allowed in message` |
| `buzon@` y `BUZON@LAB.INVALID` | 250 y 250 (la entrada única se comprueba en `I-RCP-02`, porque con F1 no hay entrega observable) |
| Contenido con 0xE9 | `550 5.6.0 8-bit data not allowed: 8BITMIME not offered` |

Registro del servidor: `defecto=NINGUNO … respuesta=451`, `defecto=FIN_DE_LINEA_INVALIDO … respuesta=550` y `defecto=OCTETO_8_BITS … respuesta=550`, sin contenido ni direcciones.

**Parada:** se detuvieron el lanzador `javapath` y su proceso hijo de JDK 21 con `Stop-Process`, tras comprobar su línea de órdenes. Después: `Get-NetTCPConnection -LocalPort 2525` sin escucha, ningún `java.exe` con `incidesec-smtp` y el JAR abierto en exclusiva sin error. `Stop-Process` no ejecuta el *shutdown hook*, así que «servidor detenido» no aparece: esa prueba queda para Ubuntu (Ctrl+C).

## 3c. Ejecución del 2026-11-25 (Windows, código de `730c414`, F2)

Datos aportados por quien ejecutó la prueba; este documento no la repitió.

| Ejecución | Resultado literal | Código |
|---|---|---|
| `mvn -B -ntp verify` | `BUILD SUCCESS`; `Pruebas ejecutadas: 98, correctas: 98, fallos: 0, omitidas: 1` | 0 (por `BUILD SUCCESS`) |
| SHA-256 de `target/incidesec-smtp-0.2.0-F2.jar` | `c74e13231ae0a3cc6f1ed54d73a1d896f638e0f8fcfd3c89b34246f5e6a04bf4` | — |

- La omitida es `F2-RUT-01`: Windows no permite crear enlaces simbólicos sin privilegio.
- La versión de Windows, del JDK y de Maven de esta ejecución: **NO REGISTRADO** en la evidencia aportada.
- No se registró una prueba manual del JAR con `--directorio-cola` (`smtplib` o similar): **NO EJECUTADA** según la evidencia aportada. `F2-PRO-01` arranca `Principal` real desde las clases compiladas.

## 3d. Ejecuciones del 2026-11-25 (Windows 11, JDK 21.0.9, F3 y F4)

Datos aportados por Claude principal; este documento no repitió ninguna ejecución.

| Ejecución | Código | Resultado |
|---|---|---|
| `mvn -B -ntp verify` | `2081c45` (F3) | 110 correctas, 0 fallos, 1 OMITIDA |
| `mvn -B -ntp verify` | `c7b27fc` (F4) | 131 correctas, 0 fallos, 1 OMITIDA |
| SHA-256 de `incidesec-smtp-0.4.0-F4.jar` | `c7b27fc` | `27db00221899666958d38bbdf1404355033ef3e72009dbf2962d6d49e4f15446` |
| JAR con `--puerto=2526 --directorio-cola=<temporal> --politicas=smtp/scripts/politica-laboratorio.properties` y `python -I smtp/scripts/escenarios_f2_f4.py 2526` | `c7b27fc` | **9/9 OK**, salida 0; registro `politica version=1 sha256=76bb4fff…187c79 reglas=4`; adjunto `factura.pdf.exe` → `RETENIDO` con `retener-ejecutables`; HTML → `PENDIENTE_ENTREGA` con `advertir-html` |

- La omitida es siempre `F2-RUT-01` (enlaces simbólicos en Windows).
- La versión de Maven de estas ejecuciones: **NO REGISTRADO** en la evidencia aportada.
- La parada del JAR de la prueba manual: **NO REGISTRADO**.

## 4. Fallos encontrados durante el desarrollo (y corregidos)

| Prueba | Fallo | Causa | Corrección |
|---|---|---|---|
| `I-CON-02` | `SocketTimeoutException: Connect timed out` | En Windows, el cortafuegos **descarta** los intentos a la IP de la interfaz Wi-Fi en lugar de rechazarlos | La prueba admite el rechazo y el tiempo de espera, porque en los dos casos no hay conexión. El servidor no cambió |
| `I-SEQ-02` | 421 «Too many errors» antes de terminar | La prueba envía más de 10 comandos erróneos a propósito | La prueba usa `maxErrores = 50`. El servidor no cambió |

## 5. Pruebas no ejecutadas o propuestas

| Prueba | Estado |
|---|---|
| Las 68 en **Ubuntu** | **NO EJECUTADA** (procedimiento en `../10_IMPLEMENTACION_F1.md` §7) |
| `sudo ss -ltnp \| grep 2525` en Ubuntu | **NO EJECUTADA** |
| Parada con SIGTERM (*shutdown hook*) | **NO EJECUTADA** (`Stop-Process` de Windows mata el proceso sin ejecutar el *hook*) |
| Rechazo de la IP externa con `ConnectException` en Linux | **NO EJECUTADA** |
| Interoperabilidad con un cliente de terceros distinto de `smtplib` (Angus Mail, `swaks`) | **PROPUESTA**; requiere aprobación |
| Memoria estable con mensajes grandes (P-LIM-02, medición) | **PROPUESTA** |
| Prueba de carga y de *fuzzing* del lector | **PROPUESTA** (F2 o posterior) |
| Cobertura de líneas con una herramienta (JaCoCo) | **NO EJECUTADA**: sería una dependencia nueva. La cobertura que se puede comprobar se razona en `../06_INDICE_METODOS_Y_COBERTURA.md` §2 |
| F2: las 99 pruebas en Ubuntu sobre ext4, con `F2-RUT-01` ejecutada | **PENDIENTE DE VALIDACIÓN UBUNTU** |
| F2: comprobar en Ubuntu que el registro **no** muestra «esta plataforma no permite sincronizar directorios» | **PENDIENTE DE VALIDACIÓN UBUNTU** |
| F2: permisos 0700 y 0600 de la cola (`ls -l`) | **PENDIENTE DE VALIDACIÓN UBUNTU** |
| F2: `F2-PRO-01` con SIGKILL real en Linux | **PENDIENTE DE VALIDACIÓN UBUNTU** |
| F2: corte de energía durante el compromiso | **NO EJECUTADA** (no se reinicia el equipo) |
| F2: claves `--max-mensajes-cola` y `--max-octetos-cola`, sus rangos y los errores de `--directorio-cola` y `--min-libre-octetos` (los valores válidos de estas dos los usa `F2-PRO-01`) | Sin prueba automática |
| F2: código de salida 3 de `Principal` | Sin prueba automática |
| F2-F4: las 132 pruebas en Ubuntu (sin omitidas), los 9 escenarios con el JAR, permisos, `kill -9` y SIGINT | **PENDIENTE DE VALIDACIÓN UBUNTU** (`../16_VALIDACION_UBUNTU_F2_F4.md`) |
| F3: dos o más direcciones IP distintas, y límite de tasa por tiempo | **NO EJECUTADA** (solo hay *loopback*) / **NO IMPLEMENTADO** |
| F4: código de salida 2 por política inválida en `Principal` | Sin prueba automática (`F4-CFG-01` prueba la excepción) |
| F4: tiempo y memoria del análisis con mensajes de 10 MiB | **NO EJECUTADA** (H-F4-05) |
| F4: evasiones conocidas (RFC 2047, continuaciones RFC 2231, punto final, `message/rfc822`) | Sin prueba; registradas como hallazgos H-F4-01 a 04 |
