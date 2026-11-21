# F1 — Pruebas: archivos, ejecución y evidencia

> **Estado:** las 56 pruebas se **EJECUTARON EN WINDOWS** el 2026-11-20, con 56 correctas y 0 fallos. En Ubuntu **NO se ejecutaron**. Código en `smtp/src/test/java/com/incidesec/smtp/`.

## 1. Por qué no hay JUnit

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
| `PruebasSmtp.java` | 107 | Constructor privado, `prueba`, `main`, `capturarRegistro`, `igual`, `empieza`, `verdadero` y `lanza`; la interfaz `Prueba.ejecutar`; el `Handler` anónimo (`publish`, `flush` y `close`) | Ejecutor y aserciones. Captura **todo** el registro de `com.incidesec.smtp` (y lo silencia en la consola) para `I-LOG-01`. Termina con 0 si todas pasan y con 1 si alguna falla |
| `ClientePrueba.java` | 98 | Constructor, `respuesta`, `enviar`, `bruto`, `hayDatos`, `cerradoPorServidor`, `linea` y `close` | Cliente TCP **crudo**: envía los octetos tal cual (ISO-8859-1, un carácter por octeto) para poder enviar CR y LF sueltos. `respuesta` une las líneas `250-`. `cerradoPorServidor` distingue el cierre de un simple silencio |
| `PruebasUnitarias.java` | 225 | Constructor privado, `lector`, `texto` y `registrar` | 28 pruebas sin red, con `ByteArrayInputStream` |
| `PruebasIntegracion.java` | 413 | Constructor privado, `config`, `base`, `con`, `ConServidor.ejecutar`, `Captura.aceptar`, `hastaDestinatario`, `registrar` y `direccionNoLoopback` | 28 pruebas con **TCP real** sobre 127.0.0.1 y puerto efímero. `con` arranca y cierra un servidor por prueba (`try`-con-recursos). `Captura` es el doble que dice `DURABLE`, **solo** para probar el camino del 250 |

- **A–C.** Paquete `com.incidesec.smtp` en `src/test/java`. Los nombres no terminan en `Test` ni en `IT`, así que Surefire los ignora («No tests to run»).
- **D.** `main` → `capturarRegistro` → `registrar` de las unitarias y de integración → ejecuta en orden → resumen.
- **E.** Usan las clases públicas de `main`.
- **F.** Imprime `OK` o `FALLO` por prueba y el resumen.
- **H.** Sin dependencias.
- **I.** Las propias.
- **J.** «¿Cómo sé que una prueba no pasa siempre?» Durante el desarrollo fallaron 2, y se corrigieron (§4).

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

## 4. Fallos encontrados durante el desarrollo (y corregidos)

| Prueba | Fallo | Causa | Corrección |
|---|---|---|---|
| `I-CON-02` | `SocketTimeoutException: Connect timed out` | En Windows, el cortafuegos **descarta** los intentos a la IP de la interfaz Wi-Fi en lugar de rechazarlos | La prueba admite el rechazo y el tiempo de espera, porque en los dos casos no hay conexión. El servidor no cambió |
| `I-SEQ-02` | 421 «Too many errors» antes de terminar | La prueba envía más de 10 comandos erróneos a propósito | La prueba usa `maxErrores = 50`. El servidor no cambió |

## 5. Pruebas no ejecutadas o propuestas

| Prueba | Estado |
|---|---|
| Las 56 en **Ubuntu** | **NO EJECUTADA** (procedimiento en `../10_IMPLEMENTACION_F1.md` §7) |
| `sudo ss -ltnp \| grep 2525` en Ubuntu | **NO EJECUTADA** |
| Parada con SIGTERM (*shutdown hook*) | **NO EJECUTADA** (`Stop-Process` de Windows mata el proceso sin ejecutar el *hook*) |
| Rechazo de la IP externa con `ConnectException` en Linux | **NO EJECUTADA** |
| Interoperabilidad con un cliente de terceros distinto de `smtplib` (Angus Mail, `swaks`) | **PROPUESTA**; requiere aprobación |
| Memoria estable con mensajes grandes (P-LIM-02, medición) | **PROPUESTA** |
| Prueba de carga y de *fuzzing* del lector | **PROPUESTA** (F2 o posterior) |
| Cobertura de líneas con una herramienta (JaCoCo) | **NO EJECUTADA**: sería una dependencia nueva. La cobertura que se puede comprobar se razona en `../06_INDICE_METODOS_Y_COBERTURA.md` §2 |
