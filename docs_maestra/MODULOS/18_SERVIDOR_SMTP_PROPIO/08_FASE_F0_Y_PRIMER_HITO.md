# 18 — Fase F0 (preparación) y primer hito ejecutable (F1)

> **Actualización del 2026-11-20:** F1 está **implementado** con estas diferencias respecto a este plan, documentadas en `10_IMPLEMENTACION_F1.md` y `ARCHIVOS/04_SESION.md` §2.1:
> 1. DATA válido devuelve **451**, no `250 queued as <id>`, y no se escribe `tmp/`, por orden de la autorización (sin cola aprobada).
> 2. Sin JUnit: hay un ejecutor propio, con JUnit pendiente de aprobación.
> 3. Sin `8BITMIME`.
> 4. Sin límite por IP.
> 5. `LimitesConexion`, `Parser`, `MaquinaEstados` y `Respuesta` no son clases separadas.
>
> Criterios de §10: el 1, el 2 (equivalente con el ejecutor propio) y el 4 se cumplen **en Windows**. El 3 es parcial (451). El 5 se probó en Windows; en Ubuntu está pendiente. El 6 (revisión) y el 8 (commit) están pendientes. El 7 se cumple.
>
> **ESTADO ANTERIOR: PLAN — NO EJECUTADO.** No existe el proyecto ejecutable ni se creó ningún directorio de código. Se supone la recomendación de `07` (Java 21, protocolo híbrido, cola en archivos, `127.0.0.1:2525`). Si el estudiante aprueba otra opción, este plan se ajusta. Todo comando se registra con su salida real en `../15_INFRAESTRUCTURA/LINUX_LAPTOP/01_BITACORA_INSTALACION.md`, y cada comando nuevo tiene su ficha en `02_COMANDOS_EXPLICADOS.md`.

## 1. Verificación del sistema Linux (F0, solo lectura)

| # | Comando | Qué demuestra | Esperado |
|---|---|---|---|
| 1 | `lsb_release -a` | La versión de Ubuntu | `Ubuntu 24.04.x LTS` |
| 2 | `uname -r` | La versión del núcleo | La que traiga 24.04 (se registra la real) |
| 3 | `lscpu \| head -20`, `free -h`, `lsblk -o NAME,MODEL,SIZE,FSTYPE,MOUNTPOINT` | El hardware y el sistema de archivos de la cola | i7 12.ª gen., unos 16 GB, KIOXIA y `ext4` en `/` |
| 4 | `timedatectl` | Hora y NTP sincronizados (necesarios para la identidad de los eventos y para TLS) | `System clock synchronized: yes` |
| 5 | `apt policy openjdk-21-jdk-headless python3 openssl netcat-openbsd` | Qué está instalado y qué versión se instalaría, **sin instalar** | Se registra la salida |
| 6 | `java -version` (si existe) | El JDK presente | 21.x o ausente |
| 7 | `python3 --version` | Python presente | 3.12.x |
| 8 | `id`, `groups` | El usuario de trabajo **no** es root | — |

**Instalaciones necesarias para F1, sujetas a aprobación:** solo el JDK 21 (`openjdk-21-jdk-headless`) y Maven (paquete `maven`, o el *wrapper* de Maven del proyecto: **por decidir**). Se presentan con la ficha de `LINUX_LAPTOP/03` §3 antes de instalarlas.

## 2. Verificación de red y puertos (F0, solo lectura)

| # | Comando | Qué demuestra |
|---|---|---|
| 1 | `ip -br address` | Interfaces y direcciones (no se publican las IP públicas) |
| 2 | `sudo ss -ltnp` | Qué escucha y en qué puerto. **Antes de F1, nada debe escuchar en 2525 ni en 25.** |
| 3 | `sudo ufw status verbose` | Estado del cortafuegos (se espera inactivo o con *deny incoming*) |
| 4 | `getent hosts localhost` | Que `localhost` resuelve a `127.0.0.1` y a `::1` |

En F0 **no se abre ningún puerto** ni se cambia el cortafuegos. La prueba de alcance externo del puerto 25 se hace solo en F9, con autorización.

## 3. Estructura modular candidata (no creada)

Ubicación propuesta, **por decidir**: `smtp/` en la raíz del repositorio, al lado de `gateway/` y sin tocarlo. Es un proyecto Maven independiente: **no** es un módulo del backend ni comparte su JAR.

```text
smtp/
  pom.xml                          Java 21; dependencias mínimas (JUnit en F1; Angus, jSPF, jDKIM y dnsjava en fases posteriores)
  src/main/java/com/incidesec/smtp/
    arranque/   Principal, Configuracion          lectura de la configuración y arranque y parada ordenados
    red/        Escucha, LimitesConexion           ServerSocket, aceptación y límites global y por IP
    protocolo/  LectorLineas, Comando, Parser,     líneas CRLF estrictas, gramática de RFC 5321 §4.1
                Respuesta
    sesion/     Sesion, Estado, MaquinaEstados     estado por conexión y transiciones válidas
    recepcion/  LectorData, Recepcion              dot-stuffing, tamaño, CRLF.CRLF, temporal y SHA-256
    destinatarios/ Validador                       dominios y buzones aceptados (antirrelay)
    cola/       Cola, EstadoMensaje, Recuperacion  disposición de 07 §3, compromiso atómico y recuperación al arrancar
    (F4) politicas/ CachePoliticas, Motor          formato de DespliegueGateway.config
    (F4) analisis/  Mime, AutenticacionRemitente
    (F5) integracion/ ClienteIncidesec, Outbox, Ordenes, Contenido
    (F6) entrega/   EntregaMaildir (o LMTP)
  src/test/java/com/incidesec/smtp/...
```

**F1 solo crea** `arranque`, `red`, `protocolo`, `sesion` y una `recepcion` mínima, que guarda en `tmp/` sin cola. Los demás paquetes **no** se crean en F1.

## 4. Responsabilidades (F1)

| Componente | Responsabilidad | No hace |
|---|---|---|
| `Principal` | Lee la configuración (puerto, nombre del host, límites, dominios), arranca `Escucha` y para limpiamente con SIGTERM (*shutdown hook*) | Nada de protocolo |
| `Escucha` | `ServerSocket` en `127.0.0.1:2525`; acepta y crea un hilo virtual por conexión; aplica `LimitesConexion` | Leer comandos |
| `LimitesConexion` | Máximo global y por IP; si se supera, responde `421` y cierra | — |
| `LectorLineas` | Lee bytes hasta CRLF. Rechaza líneas de más de 512 octetos (comando) o 1000 octetos (datos), así como un CR o un LF sueltos. Aplica el tiempo de espera de lectura. | Interpretar comandos |
| `Parser` | Convierte una línea en `Comando` (verbo, argumento, parámetros) según RFC 5321 §4.1; error de sintaxis con 501 | Decidir el orden |
| `MaquinaEstados` | Tabla (estado, comando) → (respuesta, estado siguiente) de §5 | E/S |
| `Sesion` | Une el lector, el parser, la máquina y la recepción; escribe las respuestas | Persistir |
| `LectorData` | Fin de datos `CRLF.CRLF`; quita el punto inicial; cuenta el tamaño; calcula SHA-256 en *streaming* | Analizar MIME |
| `Recepcion` (F1) | Escribe `tmp/<id>.eml` con `fsync` y devuelve `<id>` (20 alfanuméricos, `07` §5) | Cola, políticas y entrega (desde F2) |
| `Validador` (F1, mínimo) | Lista fija de dominios; si no coincide, `550 5.7.1` | Buzones (F3) |

## 5. Máquina de estados SMTP (tabla de F1)

Estados: `SALUDO`, `LISTO`, `TRANSACCION`, `CON_DESTINATARIOS` y `DATOS`. «Cualquiera» excluye `DATOS`: dentro de DATA las líneas no son comandos.

| Estado | Comando | Condición | Respuesta | Siguiente |
|---|---|---|---|---|
| (conexión) | — | Hay capacidad | `220 <host> ESMTP IncideSec-SMTP` | SALUDO |
| (conexión) | — | Límite superado | `421 4.7.0 Too many connections` y cierre | — |
| SALUDO, LISTO | `EHLO d` | `d` presente | `250-<host>` / `250-SIZE <máx>` / `250-8BITMIME` / `250 ENHANCEDSTATUSCODES` (en F1 **sin** PIPELINING ni STARTTLS) | LISTO (se reinicia la transacción) |
| SALUDO, LISTO | `HELO d` | `d` presente | `250 <host>` | LISTO |
| Cualquiera | `EHLO` o `HELO` sin argumento | — | `501 5.5.4 Syntax error` | Igual |
| LISTO | `MAIL FROM:<r> [SIZE=n]` | Sintaxis válida; n ≤ máximo | `250 2.1.0 OK` | TRANSACCION |
| LISTO | `MAIL FROM:…` | `SIZE` mayor que el máximo | `552 5.3.4 Message size exceeds limit` | LISTO |
| SALUDO | `MAIL`, `RCPT` o `DATA` | — | `503 5.5.1 Bad sequence of commands` | SALUDO |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Dominio aceptado y menos de 100 destinatarios | `250 2.1.5 OK` | CON_DESTINATARIOS |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Dominio ajeno | `550 5.7.1 Relaying denied` | Igual |
| CON_DESTINATARIOS | `RCPT TO:…` | Ya hay 100 | `452 4.5.3 Too many recipients` | Igual |
| LISTO | `RCPT` | — | `503 5.5.1` | LISTO |
| TRANSACCION | `DATA` | Sin destinatarios aceptados | `554 5.5.1 No valid recipients` | TRANSACCION |
| CON_DESTINATARIOS | `DATA` | — | `354 End data with <CR><LF>.<CR><LF>` | DATOS |
| DATOS | (líneas) … `.` | Termina en `CRLF.CRLF`, tamaño correcto y guardado | `250 2.0.0 OK queued as <id>` | LISTO |
| DATOS | (líneas) | Tamaño superado (se lee hasta el final sin guardar) | `552 5.3.4` | LISTO |
| DATOS | (líneas) | CR o LF suelto detectado | `550 5.6.0 Bare CR or LF not allowed` (**POR VERIFICAR** el código ampliado más adecuado) | LISTO |
| DATOS | — | Tiempo de espera vencido | `421 4.4.2 Timeout` y cierre; se borra el temporal | — |
| Cualquiera | `RSET` | — | `250 2.0.0 OK` | LISTO, o SALUDO si no hubo EHLO |
| Cualquiera | `NOOP` | — | `250 2.0.0 OK` | Igual |
| Cualquiera | `VRFY x` | — | `252 2.5.0 Cannot VRFY user` | Igual |
| Cualquiera | `QUIT` | — | `221 2.0.0 Bye` y cierre | — |
| Cualquiera | Comando desconocido | — | `500 5.5.2 Command not recognized` | Igual |
| Cualquiera | Línea de más de 512 octetos | — | `500 5.5.6 Line too long` | Igual |
| Cualquiera | N errores seguidos (por ejemplo, 10) | — | `421 4.7.0 Too many errors` y cierre | — |
| Cualquiera | Datos enviados antes del `220` | — | Se registra; política por decidir (cerrar o ignorar) | — |

## 6. Primer intercambio SMTP local (transcripción esperada en F1)

Cliente de prueba (Python estándar, sin instalar nada):

```bash
python3 - <<'EOF'
import smtplib
s = smtplib.SMTP("127.0.0.1", 2525, local_hostname="cliente.test")
s.set_debuglevel(1)                      # imprime cada comando y respuesta
s.sendmail("remitente@origen.test", ["ana@empresa.test"],
           b"From: remitente@origen.test\r\nTo: ana@empresa.test\r\nSubject: F1\r\n\r\nHola\r\n.linea con punto\r\n")
s.quit()
EOF
```

Respuestas esperadas del servidor:
1. `220 … ESMTP IncideSec-SMTP`
2. `250-…` (EHLO)
3. `250 2.1.0`
4. `250 2.1.5`
5. `354`
6. `250 2.0.0 OK queued as <20 alfanuméricos>`
7. `221`

Además, el archivo `tmp/<id>.eml` debe contener `.linea con punto`: el cliente la envía como `..linea` (*dot-stuffing*) y el servidor la devuelve a su forma original. Un `RCPT TO:<x@ajeno.test>` debe dar `550 5.7.1`.

## 7. Pruebas de F1

| Tipo | Prueba | Qué comprueba |
|---|---|---|
| Unitaria | `ParserTest` | `MAIL FROM:<a@b>`, `<>`, `SIZE=n`, mayúsculas y minúsculas, espacios, rutas de más de 256 octetos, `MAIL FRM`, falta de `<>`, rutas de origen `@a:b@c` |
| Unitaria | `MaquinaEstadosTest` | Cada fila de §5 (tabla parametrizada) |
| Unitaria | `LectorLineasTest` | CRLF, LF suelto, CR suelto, línea de 512 y de 513 octetos, EOF a mitad de línea |
| Unitaria | `LectorDataTest` | *Dot-stuffing*, `CRLF.CRLF` como único final, `\n.\n`, `\r.\r` y `\r\n.\n` (P-SMUG-01), tamaño justo en el límite y sobrepasado, SHA-256 correcto |
| Integración | `SesionSocketIT` | Servidor en `127.0.0.1` y puerto efímero; cliente con sockets crudos: P-SMTP-01 a 04 y P-SEQ-01 a 05 |
| Integración | `RelayIT` | P-RELAY-01 y 03 (en F1, solo por dominio) |
| Integración | `LimitesIT` | P-LIM-01, 02 y 03; tiempo de espera de lectura (P-LIM-04 con un tiempo corto de prueba) |
| Integración | `ClienteTercerosIT` (si se aprueba Angus como dependencia de prueba) | Interoperabilidad con un cliente SMTP de terceros |
| Manual | §6 | Transcripción guardada como evidencia |

Las pruebas **no** usan PostgreSQL ni IncideSec en F1.

## 8. Evidencia de funcionamiento (F1)

1. La salida de `mvn -B -ntp verify`, con el recuento de pruebas y 0 fallos, guardada en `docs/pruebas/<fecha>/`.
2. La transcripción de §6 (`set_debuglevel(1)`).
3. `sudo ss -ltnp | grep 2525`, que muestra que solo escucha en `127.0.0.1`.
4. `ls -l tmp/` y `sha256sum tmp/<id>.eml`, que coincide con la huella del registro del servidor.
5. Las líneas del registro del servidor, **sin el cuerpo**.
6. La entrada OP-NNN en la bitácora con todo lo anterior.

## 9. Riesgos de seguridad en F1

| Riesgo | Mitigación en F1 |
|---|---|
| Escuchar fuera de loopback por error | Dirección de escucha fija `127.0.0.1` por defecto; prueba de §8.3 |
| *Smuggling* | `LectorLineas` y `LectorData` estrictos; `LectorDataTest` |
| Agotamiento de memoria con DATA | *Streaming* a disco; sin `byte[]` del mensaje completo |
| Hilos ilimitados | Límite global antes de crear el hilo |
| Escritura de rutas desde la entrada | `<id>` lo genera el servidor; ningún dato del cliente forma una ruta |
| Registro de datos personales | El registro guarda el `<id>`, la IP, el estado y el tamaño; sin asunto ni cuerpo |
| Ejecutar como root | Se ejecuta con el usuario normal en F1, porque 2525 no es privilegiado |

## 10. Criterios de aceptación

**F0, preparación:**
- Ubuntu verificado (§1), red verificada (§2) y bitácora OP-001 y siguientes con las salidas reales;
- DP-SMTP-01 a 04 y 09 aprobadas por escrito;
- JDK y Maven aprobados e instalados.

**F1, primer hito ejecutable:**
1. todas las filas de §5 cubiertas por pruebas;
2. `mvn verify` con 0 fallos;
3. la transcripción de §6 coincide con lo esperado;
4. P-SMUG-01 superada;
5. solo escucha en loopback;
6. revisión de código (`auditor-incidesec` en solo lectura o humana) sin hallazgos altos;
7. documentación sincronizada con `/doc-sync-incidesec`: se crean `06_INDICE_METODOS_Y_COBERTURA.md` y `ARCHIVOS/` del bloque 18 con la plantilla A–J;
8. commit local según `.claude/rules/git-workflow.md`, **cuando el estudiante autorice el hito**.

**F1 no incluye:** cola definitiva, políticas, IncideSec, entrega, TLS ni SPF, DKIM o DMARC.
