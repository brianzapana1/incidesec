# F1 — `sesion/`: `EstadoSesion` y `SesionSmtp`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Código en `smtp/src/main/java/com/incidesec/smtp/sesion/`. Plantilla A–J como en `01_ARRANQUE.md`.
>
> **Actualizado el 2026-11-25 (F2, commit local `730c414`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Cambian el banner (§2.3), `data` (§2.8) y `confiar` (§2.9); se añaden `TEMPORAL` y `rechazo` (§2.9a). Las líneas de esas secciones son las de `730c414`.
>
> **Actualizado el 2026-11-25 (F3, commit local `2081c45`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** `SesionSmtp.java` pasa a 326 líneas: campos `comandos` y `transacciones` (§2.0), tope de comandos y `catch (RuntimeException)` en `atender` (§2.3), tope de mensajes en `mail` (§2.6) y `transacciones++` en `data` (§2.8). Filas nuevas en la tabla §2.1. F4 (`c7b27fc`) no cambia este archivo, pero sí lo que devuelve `confirmar` (`550 5.7.1` y `451 4.7.1` de la política, §2.1). Las líneas de las notas F3 son las de `2081c45`, iguales en `c7b27fc`.
>
> **Actualizado el 2026-11-25 (F7, `a3fcdb7`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** `SesionSmtp.java` pasa a 401 líneas: `socket` deja de ser `final`; campos `tls`, `tlsObligatorio`, `tlsInfo` y `limiteNanos`; **nuevo** constructor de 7 argumentos (el de 5 delega); **nuevo** `starttls`; cambian `atender`, `procesar`, `saludar`, `mail` y `data`. Detalle A–J: `13_TLS_Y_SESION_F7.md` §3. Filas de STARTTLS en la tabla §2.1 (nota F7). `EstadoSesion` no cambia.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `EstadoSesion.java` | 17 | Enum con 6 valores |
| `SesionSmtp.java` | 271 (302 desde `730c414`) | Clase final, 3 constantes (4 desde F2, con `TEMPORAL`), 12 campos, constructor, 11 métodos (12 desde F2, con `rechazo`) y la interfaz privada `Accion` |

---

# 1. `EstadoSesion.java`

| Estado | Significado | Se entra con |
|---|---|---|
| `SALUDO` | Banner enviado; falta HELO o EHLO | La conexión; RSET sin saludo previo |
| `LISTO` | Cliente identificado, sin transacción | HELO o EHLO válidos; RSET; el final de DATA |
| `TRANSACCION` | MAIL aceptado, sin destinatarios | `MAIL FROM` válido |
| `CON_DESTINATARIOS` | Al menos un RCPT aceptado | `RCPT TO` permitido |
| `DATOS` | Leyendo el contenido: las líneas **no** son comandos | `DATA` → 354 |
| `CERRADA` | Fin de la sesión | QUIT o demasiados errores (421) |

Son los 5 estados de `08` §5 más `CERRADA`, que se añadió para que el bucle de `atender` tenga una condición de salida explícita.

---

# 2. `SesionSmtp.java`

## 2.0 La clase

Una instancia por conexión, usada por **un solo** hilo virtual: no necesita sincronización.

Constantes:
- `MAX_LINEA_COMANDO = 512`;
- `SIZE`, la expresión `(?i)SIZE=([0-9]{1,10})`;
- `SECUENCIA`, el texto `503 5.5.1 Bad sequence of commands`.

Campos:
- inyectados: `socket`, `config`, `politica`, `aceptacion` e `id`;
- de E/S: `salida` y `lector`;
- de estado: `estado`, `helo`, `remitente`, `destinatarios` y `errores`;
- **F3 (`2081c45`, líneas 48–51):** `int comandos` (líneas de comando leídas, tope `maxComandosSesion`) e `int transacciones` (transacciones que llegaron al `354`, tope `maxMensajesSesion`). No se reinician con `RSET` ni con `HELO`/`EHLO`: cuentan toda la conexión.

**Regla de registro:** solo se registran el verbo, el estado, los octetos, la huella SHA-256 y el código de respuesta. **Nunca** se registran los argumentos (direcciones) ni el contenido. Lo comprueba `I-LOG-01`.

Desde F2 (`730c414`), la línea de DATA añade el identificador de cola si hubo aceptación: `c<n> DATA octetos=<n> defecto=<D> sha256=<h> respuesta=<3 dígitos> cola=<id>`. Los avisos nuevos son «`c<n>` DATA sin espacio en la cola: `<motivo fijo>`» y «`c<n>` fallo al preparar la aceptacion: `<clase>`».

## 2.1 Tabla completa de comandos, respuestas y transiciones (implementada)

`*` significa cualquier estado salvo `DATOS` y `CERRADA`. «Igual» significa que el estado no cambia.

| Estado | Entrada | Condición | Respuesta | Siguiente | Método |
|---|---|---|---|---|---|
| (conexión) | — | Hay cupo | `220 smtp.lab.invalid ESMTP IncideSec-SMTP F1 laboratorio` | SALUDO | `atender` |
| (conexión) | — | Sin cupo | `421 4.7.0 Too many connections, try again later` y cierre | — | `ServidorSmtp.rechazar` |
| (conexión) | — | F3: hay cupo global, pero la IP ya tiene `maxConexionesPorIp` | `421 4.7.0 Too many connections from your address, try again later` y cierre | — | `ServidorSmtp.rechazar` |
| * | Cualquier línea | F3: es la línea número `maxComandosSesion + 1` (se comprueba antes de procesarla) | `421 4.7.0 Too many commands, closing connection` y cierre | CERRADA | `atender` |
| LISTO | `MAIL` | F3: `transacciones ≥ maxMensajesSesion` (se comprueba antes de la sintaxis) | `421 4.7.0 Too many messages in this session, closing connection` y cierre | CERRADA | `mail` |
| * | Línea de más de 512 octetos | — | `500 5.5.6 Line too long` | Igual | `procesar` |
| * | Línea con un CR o un LF suelto | — | `500 5.5.2 Bare CR or LF not allowed` | Igual | `procesar` |
| * | Octeto fuera de 0x20–0x7E | — | `500 5.5.2 Syntax error: invalid characters` | Igual | `procesar` |
| * | `HELO d` | `d` sin espacios | `250 smtp.lab.invalid` | LISTO (reinicia la transacción) | `saludar` |
| * | `EHLO d` | `d` sin espacios | `250-smtp.lab.invalid` / `250-SIZE <máx>` / `250 ENHANCEDSTATUSCODES` | LISTO (reinicia la transacción) | `saludar` |
| * | `HELO` o `EHLO` sin argumento o con espacios | — | `501 5.5.4 Syntax: HELO domain` (o `EHLO`) | Igual | `saludar` |
| SALUDO | `MAIL` | — | `503 5.5.1 Bad sequence of commands` | Igual | `mail` |
| TRANSACCION, CON_DEST. | `MAIL` | — | `503 5.5.1 Nested MAIL command` | Igual | `mail` |
| LISTO | `MAIL FROM:<r>` | Sintaxis inválida | `501 5.1.7 Syntax error in sender address` | Igual | `mail` |
| LISTO | `MAIL FROM:<r> X=…` | Un parámetro distinto de `SIZE=n` | `555 5.5.4 Unsupported MAIL parameters` | Igual | `mail` |
| LISTO | `MAIL FROM:<r> SIZE=n` | n mayor que el máximo | `552 5.3.4 Message size exceeds fixed limit` | Igual | `mail` |
| LISTO | `MAIL FROM:<r>` o `<>` | Válido | `250 2.1.0 OK` | TRANSACCION | `mail` |
| SALUDO, LISTO | `RCPT` | — | `503 5.5.1 Bad sequence of commands` | Igual | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Sintaxis inválida o `<>` | `501 5.1.3 Syntax error in recipient address` | Igual | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d> X=…` | Con parámetros | `555 5.5.4 Unsupported RCPT parameters` | Igual | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Dominio no protegido | `550 5.7.1 Relaying denied` | Igual | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Dominio protegido, buzón fuera de la lista | `550 5.1.1 Mailbox unavailable` | Igual | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Buzón permitido y nuevo, ya hay `maxDestinatarios` | `452 4.5.3 Too many recipients` | Igual | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Buzón permitido y nuevo, con cupo | `250 2.1.5 OK`; se añade su identidad canónica | CON_DESTINATARIOS | `rcpt` |
| TRANSACCION, CON_DEST. | `RCPT TO:<d>` | Buzón permitido ya aceptado (misma identidad canónica, con cualquier mayúscula) | `250 2.1.5 OK`; no se añade otra entrada ni consume cupo | CON_DESTINATARIOS | `rcpt` |
| * | `DATA x` | Con argumento | `501 5.5.4 Syntax: DATA` | Igual | `data` |
| SALUDO, LISTO | `DATA` | — | `503 5.5.1 Bad sequence of commands` | Igual | `data` |
| TRANSACCION | `DATA` | Sin destinatarios | `554 5.5.1 No valid recipients` | Igual | `data` |
| CON_DESTINATARIOS | `DATA` | F2: la aceptación no tiene sitio (`SinEspacio`) | `452 4.3.1 Insufficient system storage` | LISTO (se reinicia la transacción) | `data` |
| CON_DESTINATARIOS | `DATA` | F2: falla la apertura del borrador | `451 4.3.0 Temporary failure accepting message, try again later` | LISTO (se reinicia la transacción) | `data` |
| CON_DESTINATARIOS | `DATA` | Borrador abierto | `354 End data with <CR><LF>.<CR><LF>` | DATOS | `data` |
| DATOS | … `CRLF.CRLF` | Tamaño superado | `552 5.3.4 Message size exceeds fixed limit` | LISTO | `data` |
| DATOS | … `CRLF.CRLF` | Un CR o un LF suelto en el contenido | `550 5.6.0 Bare CR or LF not allowed in message` | LISTO | `data` |
| DATOS | … `CRLF.CRLF` | Una línea de más de 1000 octetos | `550 5.6.0 Message line too long` | LISTO | `data` |
| DATOS | … `CRLF.CRLF` | Un octeto ≥ 0x80 (no se anuncia 8BITMIME) | `550 5.6.0 8-bit data not allowed: 8BITMIME not offered` | LISTO | `data` |
| DATOS | … `CRLF.CRLF` | F2: un octeto NUL (0x00) | `550 5.6.0 NUL octet not allowed in message` | LISTO | `data` |
| DATOS | … `CRLF.CRLF` | F2: el destino falló al escribir (`FALLO_DESTINO`) | `451 4.3.0 Temporary failure accepting message, try again later` | LISTO | `data` |
| DATOS | … `CRLF.CRLF` | Válido; aceptación **no** durable (F1, sin `--directorio-cola`) | `451 4.3.0 Message validated but not stored: no durable queue in F1, try again later` (`Aceptacion.RESPUESTA_F1`) | LISTO | `confiar` |
| DATOS | … `CRLF.CRLF` | Válido; `confirmar` lanza una excepción, o devuelve un `250` sin identificador de cola | `451 4.3.0 Temporary failure accepting message, try again later` | LISTO | `confiar` |
| DATOS | … `CRLF.CRLF` | Válido; `confirmar` devuelve otra respuesta (por ejemplo, un `4xx`) | Esa respuesta, tal cual (`F2-REG-02`) | LISTO | `confiar` |
| DATOS | … `CRLF.CRLF` | Válido; compromiso completo en la cola (F2) | `250 2.0.0 OK queued as <id>` | LISTO | `confiar` |
| DATOS | … `CRLF.CRLF` | F4: válido y la política decide RECHAZAR (`confirmar` devuelve el rechazo) | `550 5.7.1 Message rejected by policy`; nada queda en la cola | LISTO | `confiar` |
| DATOS | … `CRLF.CRLF` | F4: válido y la política decide DIFERIR | `451 4.7.1 Message deferred by policy, try again later`; nada queda en la cola | LISTO | `confiar` |
| * (también DATOS) | — | F3: una `RuntimeException` inesperada en cualquier punto de la sesión | `421 4.3.0 Internal error, closing connection` (si se puede escribir) | — | `atender` |
| * | `RSET` | Sin argumento | `250 2.0.0 OK` | LISTO, o SALUDO si no hubo saludo | `procesar` |
| * | `RSET x` o `QUIT x` | Con argumento | `501 5.5.4 Syntax: <VERBO> takes no arguments` | Igual | `sinArgumento` |
| * | `NOOP [x]` | — | `250 2.0.0 OK` | Igual | `procesar` |
| * | `VRFY x` | — | `252 2.5.0 Cannot VRFY user` | Igual | `procesar` |
| * | `QUIT` | — | `221 2.0.0 Bye` y cierre | CERRADA | `cerrar` |
| * | `EXPN`, `HELP`, `STARTTLS`, `AUTH`, `BDAT`, `ETRN` o `TURN` | — | `502 5.5.1 Command not implemented` | Igual | `procesar` |
| * | Otro verbo o línea vacía | — | `500 5.5.2 Command not recognized` | Igual | `procesar` |
| * | Respuesta 5xx número `maxErrores` | — | `421 4.7.0 Too many errors, closing connection` y cierre | CERRADA | `atender` |
| * (también DATOS) | Silencio de más de `timeoutLecturaMs`, o sesión de más de `duracionMaxSesionMs` | — | `421 4.4.2 Timeout, closing connection` y cierre | — | `atender` |
| * (también DATOS) | El cliente cierra | — | Ninguna; la transacción se descarta | — | `atender` |

**Qué significa cada código** (RFC 5321 §4.2 y códigos ampliados de la RFC 3463):

| Código | Clase | Significado aquí |
|---|---|---|
| 220 | 2xx, éxito | Servicio listo |
| 221 | 2xx | Cierre ordenado |
| 250 | 2xx | Comando aceptado |
| 252 | 2xx | VRFY no confirma buzones, para no facilitar la enumeración |
| 354 | 3xx, intermedia | Enviar el contenido |
| 421 | 4xx, transitoria | El servicio cierra la conexión. El cliente puede reintentar |
| 451 | 4xx | Error local: el remitente **conserva** el mensaje y reintenta. Por eso F1 lo usa en lugar del 250 |
| 452 | 4xx | Demasiados destinatarios en esta transacción; desde F2, también `4.3.1` (cola llena o sin espacio, antes del 354) |
| 500, 501 | 5xx, permanente | Comando o argumento incorrectos |
| 502 | 5xx | Comando no implementado |
| 503 | 5xx | Secuencia incorrecta |
| 550 | 5xx | Rechazo por política (relay o buzón) o contenido malformado |
| 552 | 5xx | Tamaño superado |
| 554 | 5xx | Transacción fallida (sin destinatarios válidos) |
| 555 | 5xx | Parámetros de MAIL o RCPT no reconocidos |

**Diferencias con `08` §5** (diseño frente a implementación):
1. **DATA válido: 451, no 250.** Lo exige la autorización de F1: sin cola durable no se confirma la aceptación. **Desde F2 (`730c414`)**, con `--directorio-cola` el DATA válido recibe `250 2.0.0 OK queued as <id>` tras el compromiso en disco; sin esa opción sigue el 451.
2. HELO y EHLO se admiten en **cualquier** estado y reinician la transacción, como dice la RFC 5321 §4.1.4. La tabla de `08` solo los listaba en SALUDO y LISTO.
3. El CR o LF suelto en DATA da `550 5.6.0` y vuelve a LISTO, como en `08`. En los comandos da `500 5.5.2`, que `08` no especificaba.
4. Los errores se cuentan en **total** (cada respuesta 5xx), no seguidos.
5. EHLO **no** anuncia `8BITMIME`, que `08` sí incluía, porque no hay tratamiento de `BODY=`. `MAIL … BODY=8BITMIME` da 555.
6. La política para datos enviados antes del 220 sigue **por decidir**; F1 no la detecta.

> **F7 (`a3fcdb7`): filas que cambian o se añaden.** La fila de `502` para `STARTTLS` (arriba) solo vale **sin** `--tls-almacen`. Con TLS configurado:
>
> | Estado | Entrada | Condición | Respuesta | Siguiente | Método |
> |---|---|---|---|---|---|
> | `SALUDO`/`LISTO` | `EHLO` | sesión aún en claro | lista con `250-STARTTLS` | `LISTO` | `saludar` |
> | `LISTO` | `MAIL FROM` | `--tls-obligatorio` y sin TLS | `530 5.7.0 Must issue a STARTTLS command first` | Igual | `mail` |
> | * | `STARTTLS x` | con argumento | `501 5.5.4 Syntax: STARTTLS` | Igual | `starttls` |
> | * (en TLS) | `STARTTLS` | ya cifrada | `503 5.5.1 TLS already active` | Igual | `starttls` |
> | `TRANSACCION`/`CON_DESTINATARIOS` | `STARTTLS` | en mitad de una transacción | `503 5.5.1 Bad sequence of commands` | Igual | `starttls` |
> | `SALUDO`/`LISTO` | `STARTTLS` | texto en claro ya recibido detrás | `554 5.5.1 Error: data after STARTTLS` y cierre | `CERRADA` | `starttls` |
> | `SALUDO`/`LISTO` | `STARTTLS` | normal | `220 2.0.0 Ready to start TLS` y *handshake* | `SALUDO` (con `helo = null`) si va bien; `CERRADA` **sin respuesta** si falla | `starttls` |
> | `SALUDO` (en TLS) | `MAIL FROM` | falta repetir EHLO | `503 5.5.1 Bad sequence of commands` | Igual | `mail` |

## 2.2 Constructor (líneas 49–56)

> **F7 (`a3fcdb7`):** el de 5 argumentos (líneas 61–64) delega en el **nuevo** de 7 argumentos (67–76), que añade `SSLSocketFactory tls` y `boolean tlsObligatorio` (`13_TLS_Y_SESION_F7.md` §3.2–§3.3).

Trivial: guarda `socket`, `config`, `politica`, `aceptacion` e `id`. Lo llama `ServidorSmtp.atender`.
- **H.** Recibe la `politica` ya construida porque es inmutable y la comparten todas las sesiones.
- **A–G, I y J.** Sin observaciones.

## 2.3 `public void atender()` (líneas 59–88)

> **F7 (`a3fcdb7`, líneas 79–122):** guarda el plazo absoluto en el campo `limiteNanos` (para reutilizarlo tras STARTTLS) y la `Espera` del lector usa el campo `socket`, que tras STARTTLS es el `SSLSocket` (`13_TLS_Y_SESION_F7.md` §3.4).

> **Modificado el 2026-11-24 (`6a1b793`, H-F1-05).**
> - **Qué cambió:** ya no fija `setSoTimeout(timeoutLecturaMs)` una sola vez. Crea el lector con una `Espera` que, antes de cada lectura, fija `min(restante de la sesión, timeoutLecturaMs)`.
> - **Riesgo que corrige:** una lectura iniciada justo antes del plazo bloqueaba hasta `timeoutLecturaMs` de más.
> - **Prueba:** `I-TMP-03`.
>
> **Modificado el 2026-11-25 (F3, `2081c45`; ahora líneas 63–106).**
> - **Tope de comandos (líneas 77–82):** tras leer cada línea (y antes de `procesar`), `if (++comandos > config.maxComandosSesion())` registra «`c<n>` demasiados comandos en la sesion», llama a `cerrar("421 4.7.0 Too many commands, closing connection")` y termina. Cuenta **todas** las líneas de comando, válidas o no; las líneas del contenido de DATA no pasan por aquí (las lee `LectorDatos`).
> - **Error interno (líneas 97–105):** `catch (RuntimeException e)` registra «`c<n>` error interno en estado `<E>`: `<Clase>`» (solo el nombre de la clase, nunca el mensaje) e intenta `responder("421 4.3.0 Internal error, closing connection")`; si esa escritura falla con `IOException` o `RuntimeException`, lo registra en FINE. Después `atender` termina y `ServidorSmtp.atender` cierra el socket.
> - **Por qué:** un `NOOP` en bucle no suma errores y retenía la sesión hasta `duracionMaxSesionMs`; una excepción no comprobada salía del hilo con una traza que podía llevar datos del cliente.
> - **No captura `Error`** (H-F3-01 de `../14_IMPLEMENTACION_F3_ABUSO.md`).
> - **Pruebas:** `F3-CMD-01` y `F3-EXC-01`.

- **A.** Público. Lo llama `ServidorSmtp.atender` en el hilo virtual.
- **B.** El ciclo de vida de la conexión: banner, bucle de comandos y salida. **No** cierra el socket (lo hace el llamador con `try (socket)`).
- **D.**
  1. Crea `LectorLineas` con el plazo `nanoTime() + duracionMaxSesionMs × 10⁶` y la `Espera` `restanteMs -> socket.setSoTimeout(Math.min(restanteMs, timeoutLecturaMs))` (`03_PROTOCOLO.md` §1.1a).
  2. Las dos reglas quedan juntas: el tiempo de lectura corta al cliente callado y el plazo corta al lento, sin que uno alargue al otro.
  3. Envuelve la salida en `BufferedOutputStream` y envía el banner 220. **Desde el 2026-11-25 (F2, `730c414`, línea 66)** el banner es `220 <nombreServidor> ESMTP IncideSec-SMTP laboratorio`, sin «F1», porque el mismo programa funciona en modo F1 o con cola. Prueba: `I-CON-01`.
  4. Mientras el estado no sea `CERRADA`:
     - `lector.leer(512)`. Si devuelve `null`, el cliente cerró sin QUIT: lo registra en el log y termina;
     - `procesar(linea)`;
     - si `errores ≥ maxErrores`, `cerrar("421 4.7.0 Too many errors…")`.
  5. Ante `SocketTimeoutException`, lo registra con el estado e **intenta** responder `421 4.4.2`; si esa escritura falla, lo registra en el nivel FINE.
  6. Ante cualquier otra `IOException` (cierre a mitad de línea o durante DATA, socket cerrado por `close()`), lo registra con el tipo de excepción y termina.
- **F.** No lanza excepciones comprobadas.
- **H.** Al convertir **cualquier** fallo de E/S en el fin de la sesión, un error de un cliente nunca afecta a otro.
- **I.** `I-CON-01`, `I-SEQ-03`, `I-TMP-01`, `I-TMP-02`, `I-TMP-03`, `I-DES-01` e `I-PAR-01`.
- **J.** «¿Qué pasa con un mensaje a medias si el cliente se corta?» Se descarta: nunca se llamó a `Aceptacion` (`I-DES-01`, 0 llamadas) y el cliente no recibió ningún 250, así que reintentará.
  - Desde F2, sí se llamó a `Aceptacion.abrir` (antes del 354), pero no a `confirmar`: la `EOFException` sale del `try (borrador)` de `data` y `close` borra `tmp/<id>.eml` (`F2-ACE-02`). `I-DES-01` sigue en 0 porque `Captura.llamadas` cuenta confirmaciones, no aperturas.
- **C, E y G.** Sin observaciones.

## 2.4 `private void procesar(LectorLineas.Linea linea)` (líneas 90–122)

> **F7 (`a3fcdb7`, líneas 124–163):** `STARTTLS` tiene su propio caso: sin TLS configurado, `502` como antes; con TLS, `starttls(c)` (`13_TLS_Y_SESION_F7.md` §3.5 y §3.8).

- **A.** Privado; lo llama `atender`.
- **B.** Despachar una línea de comando.
- **D.**
  1. Si la línea viene `excedida`, `500 5.5.6`. Si trae `finInvalido`, `500 5.5.2`.
  2. `Comando.analizar`; si devuelve `null`, `500 5.5.2 … invalid characters`.
  3. Registra en el log el verbo y el estado, en el nivel FINE: no sale con la configuración predeterminada.
  4. Un `switch` por verbo, con los métodos y respuestas de la tabla 2.1.
- **H.**
  - La longitud y el fin de línea se comprueban **antes** de interpretar el verbo: una línea malformada nunca llega a la máquina de estados.
  - Los verbos no implementados conocidos dan 502, no 500: el cliente distingue «no existe» de «no está disponible».
- **I.** `I-SEQ-02`, `I-SMTP-05`, `I-DAT-02` e `I-LIM-03`.
- **C, E, F, G y J.** Sin observaciones.

## 2.5 `private void saludar(String argumento, boolean extendido)` (líneas 124–138)

> **F7 (`a3fcdb7`, líneas 165–180):** EHLO anuncia `250-STARTTLS` si hay TLS configurado y la sesión aún no es TLS (RFC 3207 §4.2). La frase de abajo «no se anuncia `STARTTLS`» sigue siendo cierta **solo sin** `--tls-almacen` (`13_TLS_Y_SESION_F7.md` §3.6).

- **A.** Privado; atiende HELO (`false`) y EHLO (`true`).
- **D.**
  1. Si el argumento está vacío o tiene espacios, 501.
  2. Guarda `helo` y llama a `reiniciarTransaccion()`, que deja el estado en LISTO.
  3. HELO responde `250 <nombre>`. EHLO responde 3 líneas: `250-<nombre>`, `250-SIZE <maxOctetosMensaje>` y `250 ENHANCEDSTATUSCODES`.
- **H.** **Solo** se anuncia lo implementado:
  - `SIZE`: `mail` lo interpreta y lo hace cumplir;
  - `ENHANCEDSTATUSCODES`: todas las respuestas llevan el código ampliado;
  - **no** se anuncian `PIPELINING`, `STARTTLS`, `AUTH`, `8BITMIME`, `SMTPUTF8` ni `CHUNKING`.
- **I.** `I-SMTP-01` comprueba la respuesta exacta y la ausencia de esas 6 extensiones. `I-SMTP-02` cubre HELO.
- **J.** «Si no anuncias PIPELINING, ¿qué pasa si el cliente encadena comandos?» Se responden en orden (`I-SEQ-04`, P-SEQ-06), porque el lector conserva el búfer. No se rechaza ni se ejecuta nada fuera de orden.
- **B, C, E, F y G.** Sin observaciones.

## 2.6 `private void mail(String argumento)` (líneas 140–164; **158–187 desde F3**)

> **F7 (`a3fcdb7`, líneas 182–215):** tras la comprobación de estado y antes del tope de transacciones, con `tlsObligatorio` y sin TLS responde `530 5.7.0 Must issue a STARTTLS command first` (`13_TLS_Y_SESION_F7.md` §3.6).

> **Modificado el 2026-11-25 (F3, `2081c45`, líneas 163–167):** tras la comprobación de estado y **antes** de analizar la ruta, `if (transacciones >= config.maxMensajesSesion())` registra «`c<n>` demasiados mensajes en la sesion» y `cerrar("421 4.7.0 Too many messages in this session, closing connection")`. Se comprueba en `MAIL` (y no en `DATA`) para cortar al empezar la transacción siguiente, sin dejar al cliente enviar `RCPT` en balde. Prueba: `F3-MSG-01` (tope 2: el tercer `MAIL` recibe `421`).

- **A.** Privado.
- **D.**
  1. Estado distinto de LISTO: SALUDO da 503 (`SECUENCIA`); con una transacción abierta, `503 Nested MAIL command`. (F3: aquí va el tope de mensajes de la nota.)
  2. `RutaSmtp.analizar(argumento, "FROM:")`; si devuelve `null`, `501 5.1.7`.
  3. Si hay parámetros, deben ser exactamente `SIZE=n` (sin distinguir mayúsculas, hasta 10 dígitos). Otro parámetro da `555 5.5.4`; un n mayor que el máximo, `552 5.3.4`.
  4. Guarda `remitente`, el estado pasa a TRANSACCION y responde `250 2.1.0 OK`.
- **H.** Rechazar con un `SIZE` declarado evita recibir un mensaje que luego se descartaría (P-LIM-01). No se verifica el remitente (SPF), que es F7.
- **I.** `I-LIM-01`, `I-SEQ-01`, `I-SEQ-02` e `I-SMTP-04` (`MAIL FROM:<>`).
- **J.** «¿Por qué se acepta `<>`?» Porque es la ruta nula de los avisos de no entrega (RFC 5321 §4.5.5). Rechazarla rompería los rebotes.
- **B, C, E, F y G.** Sin observaciones.

## 2.7 `private void rcpt(String argumento)` (líneas 166–197)

> **Modificado el 2026-11-24 (`6a1b793`, H-F1-01).**
> - **Qué cambió:** el `Sobre` guarda la **identidad canónica** que devuelve `PoliticaDestinatarios.buzonCanonico`, no el texto que escribió el cliente. La comprobación de duplicado se hace sobre esa identidad. El límite de destinatarios se aplica solo a los buzones **nuevos**.
> - **Antes:** `RCPT TO:<buzon@lab.invalid>` y `RCPT TO:<BUZON@lab.invalid>` añadían dos entradas para el mismo buzón (comprobado con `smtplib` el 2026-11-24). Con la cola de F2, eso habría sido una entrega duplicada.
> - **Alternativa descartada:** pasar la dirección a minúsculas en la sesión. Duplicaría la regla de equivalencia fuera de la política y alteraría la escritura que viaja en el sobre.
> - **Pruebas:** `I-RCP-01` (repetido exacto), `I-RCP-02` (tres variantes de mayúsculas, una entrada), `I-RCP-03` (dos buzones distintos), `I-RCP-04` (no autorizados fuera del sobre) e `I-RCP-05` (un repetido en el límite da 250, uno nuevo 452).

- **A.** Privado.
- **D.**
  1. Fuera de TRANSACCION y CON_DESTINATARIOS, 503.
  2. Analiza la ruta con `"TO:"`. Una sintaxis inválida o la ruta nula dan `501 5.1.3`.
  3. Con parámetros, `555 5.5.4`: F1 no admite DSN (`NOTIFY=`).
  4. `politica.evaluar(direccion)`:
     - `RELAY_DENEGADO` da `550 5.7.1`;
     - `BUZON_DESCONOCIDO` da `550 5.1.1`;
     - `PERMITIDO`: obtiene `buzon = politica.buzonCanonico(direccion)`.
       - Si ya estaba en `destinatarios`, no añade nada.
       - Si es nuevo y ya hay `maxDestinatarios`, responde `452 4.5.3` y termina.
       - Si es nuevo y hay cupo, lo añade.
       - En los dos primeros casos sin 452: pasa a CON_DESTINATARIOS y responde `250 2.1.5`.
- **H.**
  - Repetir un destinatario es legal en SMTP; responder 250 sin duplicar la entrada es lo que hacen los MTA habituales.
  - Desde el 2026-11-24 el límite se comprueba **después** de la política. Un intento de relay más allá del límite recibe `550 5.7.1` en lugar de `452`. Esto revela lo mismo que antes del límite: si un dominio está protegido, no qué buzones existen fuera de la lista.
  - 452 es transitorio: el cliente envía el resto en otra transacción (RFC 5321 §4.5.3.1.10).
- **I.** `I-REL-01` (relay, buzón desconocido, `%` como truco de relay, mayúsculas), `I-LIM-04` e `I-RCP-01` a `I-RCP-05`.
- **J.** «¿Esto es un relay abierto?» No: **solo** se acepta un buzón de la lista explícita. Cualquier otro dominio da `550 5.7.1`, incluso `buzon@lab.invalid.evil.test`.
- **B, C, E, F y G.** Sin observaciones.

## 2.8 `private void data(String argumento)` (líneas 199–226)

> **F7 (`a3fcdb7`, líneas 250–302):** el `Sobre` se crea con el cuarto componente `tlsInfo` (`new Sobre(helo, remitente, destinatarios, tlsInfo)`, línea 266), que la cola guarda como `autenticacion.tls` (`13_TLS_Y_SESION_F7.md` §3.7). La IP pasada a `abrir` sigue siendo `socket.getInetAddress().getHostAddress()`; desde F7 la usa además `Autenticador` para SPF.

> **Modificado el 2026-11-24 (`6a1b793`, H-F1-07):** nueva rama `OCTETO_8_BITS` → `550 5.6.0 8-bit data not allowed: 8BITMIME not offered`. El mensaje válido de 7 bits sigue recibiendo `451 4.3.0` (sin cola durable). Prueba: `I-DAT-04`.
>
> **Modificado el 2026-11-25 (F2, `730c414`; ahora líneas 199–248).** El paso 2 de «D» de abajo ya no es directo: entre las comprobaciones de secuencia y el `354` se abre el borrador. Ejecución actual:
> 1. Con argumento, 501. En TRANSACCION, `554 5.5.1`. En cualquier estado que no sea CON_DESTINATARIOS, 503.
> 2. **Reserva antes del 354:** `aceptacion.abrir(new Sobre(helo, remitente, destinatarios), id, socket.getInetAddress().getHostAddress())`.
>    - `Aceptacion.SinEspacio`: registra «DATA sin espacio en la cola: `<motivo>`», `reiniciarTransaccion()` y responde `452 4.3.1 Insufficient system storage`.
>    - Cualquier otra `Exception`: registra «fallo al preparar la aceptacion: `<clase>`», `reiniciarTransaccion()` y responde `TEMPORAL` (`451 4.3.0`).
>    - En los dos casos el cliente **no** recibe `354` y no envía el contenido.
> 3. `try (borrador)`: estado `DATOS` y `354`.
> 4. `LectorDatos.leer(lector, maxOctetosMensaje, borrador.salida())`: el contenido va por *streaming* al borrador.
> 5. `switch` sobre el defecto, que da una `Aceptacion.Respuesta`:
>    - `TAMANO_EXCEDIDO`, `FIN_DE_LINEA_INVALIDO`, `LINEA_DEMASIADO_LARGA`, `OCTETO_8_BITS` y `OCTETO_NUL` → `rechazo(<552 o 550 5.6.0>)`;
>    - `FALLO_DESTINO` → `rechazo(TEMPORAL)`;
>    - `NINGUNO` → `confiar(borrador, mensaje)`.
> 6. Registra octetos, defecto, huella, los 3 dígitos y, si hay, `cola=<id>`.
> 7. `reiniciarTransaccion()` y responde. Si esa escritura falla, el mensaje ya es durable: el cliente reintentará y habrá un duplicado, no una pérdida (comentario del código).
> 8. Al salir del `try`, `borrador.close()`: si no se confirmó, descarta el contenido parcial; también si la conexión se corta (la `IOException` se propaga a `atender`).
>
> - **H (F2).** Reservar antes del `354` evita que el cliente transfiera un mensaje que no se puede guardar. El *try-with-resources* garantiza que ningún camino deja un borrador ni una reserva.
> - **I (F2).** `F2-ACE-01`, `F2-ACE-02`, `F2-LIM-01` a `03`, `F2-FAL-01` y `09`, `I-ACE-01` (451 al DATA) e `I-ACE-03`.
> - **J (F2).** «¿Por qué 452 al DATA y no tras el contenido?» Porque así el cliente no envía hasta 1 MiB en balde. Matiz normativo: la secuencia de RFC 5321 §4.3.2 solo enumera `503` y `554` como respuestas de error directas a DATA (los `451` y `452` aparecen tras el contenido). Un cliente debe decidir solo por el código y tratar todo `4yz` como transitorio (§4.2.1), así que debería reintentar. La interoperabilidad con clientes reales: **POR_VERIFICAR** (solo se probó con el cliente propio de las pruebas).
>
> **Modificado el 2026-11-25 (F3, `2081c45`; ahora líneas 222–272).** En el paso 3, al entrar en el `try (borrador)` y antes del `354`, `transacciones++` (línea 253). Cuenta toda transacción que llega al `354`, también las que luego se rechazan por defecto de contenido o, desde F4, por la política (H-F3-03). Prueba: `F3-MSG-01`.
>
> **F4 (`c7b27fc`) no cambia `data`**, pero `confiar` puede recibir ahora de `confirmar` una respuesta de rechazo de la política: `550 5.7.1 Message rejected by policy` o `451 4.7.1 Message deferred by policy, try again later`, sin identificador de cola. `confiar` la devuelve tal cual (la rama «otra respuesta» de F2) y `data` la registra y responde. Pruebas: `F4-INT-02`.
>
> Los pasos 2 a 4 del «D» original (debajo) describen F1 y se conservan como historia.

- **A.** Privado.
- **D.**
  1. Con argumento, 501. En TRANSACCION, `554 5.5.1`. En cualquier estado que no sea CON_DESTINATARIOS, 503.
  2. Pasa el estado a `DATOS` y responde 354.
  3. `LectorDatos.leer(lector, maxOctetosMensaje)`.
  4. Elige la respuesta según el defecto (tabla 2.1). Sin defecto, `confiar(mensaje)`.
  5. Registra en el log los octetos, el defecto, la huella SHA-256 y los 3 dígitos de la respuesta, **sin contenido**.
  6. `reiniciarTransaccion()` y responde.
- **F.** Una `IOException` de la lectura (EOF o tiempo de espera) se propaga a `atender`.
- **H.** Se responde **después** de leer hasta el `CRLF.CRLF` válido, aunque haya defecto, para que la sesión siga sincronizada. Lo escondido tras un `\n.\n` nunca se interpreta como comandos.
- **I.** `I-SMTP-03`, `I-DAT-01`, `I-DAT-03`, `I-DAT-04`, `I-LIM-02` e `I-ACE-01` y `02`.
- **J.** «¿Dónde se evita el *smuggling*?» En dos sitios:
  - `LectorLineas`, que no corta en el LF suelto;
  - `LectorDatos`, que solo termina en una línea `.` limpia y rechaza el mensaje con cualquier CR o LF suelto.
- **B, C, E y G.** Sin observaciones.

## 2.9 `private String confiar(LectorDatos.Mensaje mensaje)` (líneas 229–241)

> **Modificado el 2026-11-25 (F2, `730c414`).** Ahora es `private Aceptacion.Respuesta confiar(Aceptacion.Borrador borrador, LectorDatos.Mensaje mensaje)` (líneas 257–268). Antes: `private String confiar(LectorDatos.Mensaje mensaje)`.
> - **D (F2).**
>   1. `r = borrador.confirmar(mensaje.octetos(), mensaje.sha256())`.
>   2. Si `r.linea()` empieza por `250` y `r.idCola()` es `null`, lanza `IllegalStateException("250 sin identificador de cola")`: un `250` sin custodia demostrable no se acepta.
>   3. Si no, devuelve `r` tal cual: un `250 … queued as <id>`, el `RESPUESTA_F1` del modo F1 o la respuesta que decida la aceptación (por ejemplo, un `4xx`).
>   4. Ante cualquier `Exception`, registra «fallo al aceptar el mensaje: `<clase>`» y devuelve `rechazo(TEMPORAL)`.
> - **I (F2).** `F2-ACE-01`, `F2-FAL-02` a `08`, `I-ACE-03`, `I-ACE-04`, `F2-REG-01` y `F2-REG-02`.
> - **J (F2).** «¿Qué pasa si `confirmar` devuelve 250 sin id?» La sesión responde 451 (`I-ACE-04`). Con `ColaDurable` no ocurre, pero la sesión no confía en eso.
>
> El texto de abajo describe la versión F1 y se conserva como historia; la regla «nunca 250 sin aceptación durable» sigue igual.

- **A.** Privado; lo llama `data` cuando no hay defecto.
- **B.** Aplicar la regla de F1: **nunca 250 sin aceptación durable**.
- **D.**
  1. `aceptacion.aceptar(new Sobre(helo, remitente, destinatarios), contenido)`. `Sobre` copia la lista.
  2. Si devuelve `DURABLE`, `250 2.0.0 OK`.
  3. Cualquier otro valor (`NO_DURABLE` o `null`) da el 451 «no durable queue in F1».
  4. Si lanza una excepción, la registra en el log **solo con el nombre de la clase** y devuelve 451 «Temporary failure».
- **H.**
  - El 451 transfiere la responsabilidad al remitente, que conserva el mensaje y reintenta.
  - Un 250 sin persistencia haría que, si el proceso cae, el mensaje se pierda y nadie lo sepa.
- **I.**
  - `I-SMTP-03` e `I-ACE-02`: F1 da 451.
  - `I-ACE-01`: una excepción da 451 y la sesión sigue.
  - `I-DAT-01` e `I-MUL-01`: el doble de prueba `DURABLE` da 250.
- **J.** «Entonces F1 no recibe correo.» Correcto: lo **valida** de extremo a extremo, pero no lo acepta. La aceptación durable es F2.
- **C, E, F y G.** Sin observaciones.

## 2.10 `private void reiniciarTransaccion()` (líneas 244–248)

- **A.** Privado. Lo llaman `saludar`, RSET y `data`.
- **D.** Pone `remitente` a `null`, vacía `destinatarios` y deja el estado en LISTO, o en SALUDO si `helo == null`.
- **H.** Un RSET antes del saludo no permite saltarse el HELO: el estado sigue en SALUDO.
- **I.** `I-SMTP-04` y el `503` tras DATA de `I-SMTP-03`.
- **B, C, E, F, G y J.** Sin observaciones.

## 2.9a `TEMPORAL` y `private static Aceptacion.Respuesta rechazo(String linea)` (líneas 250–254) — **nuevos el 2026-11-25 (F2)**

- **A.** `private static final String TEMPORAL = "451 4.3.0 Temporary failure accepting message, try again later"` y un método privado y estático.
- **B.** Un único texto para todo fallo temporal de la aceptación, y una forma breve de construir una respuesta sin identificador de cola.
- **C.** `linea`: la respuesta SMTP.
- **D.** `rechazo` devuelve `new Aceptacion.Respuesta(linea, null)`.
- **E.** Los usan `data` (defectos, `FALLO_DESTINO` y fallo al abrir) y `confiar` (excepciones).
- **F.** No lanza excepciones.
- **G.** `rechazo("552 5.3.4 Message size exceeds fixed limit")`.
- **H.** Con `idCola == null` ninguna de estas respuestas puede registrarse como aceptación (`cola=` no aparece).
- **I.** Todas las ramas de defecto (`I-DAT-*`, `F2-DAT-*`, `F2-ACE-02`) y las de fallo (`F2-FAL-*`, `I-ACE-*`).
- **J.** Sin observaciones.

## 2.11 Métodos auxiliares (A–J común)

Desde `730c414` las líneas son: `Accion` 277–279, `sinArgumento` 281–287, `cerrar` 289–292 y `responder` 295–301 (y `reiniciarTransaccion`, §2.10, 271–275). Su cuerpo no cambió.

| Método (líneas) | Qué hace |
|---|---|
| `interface Accion { void ejecutar() throws IOException; }` (246–248) | Una acción que puede escribir en el socket. `Runnable` no admite la `IOException` |
| `private void sinArgumento(Comando c, Accion accion)` (250–256) | Si hay argumento, `501 5.5.4 Syntax: <VERBO> takes no arguments`. Si no, ejecuta la acción. La usan RSET y QUIT |
| `private void cerrar(String respuesta)` (258–261) | `responder(respuesta)` y estado `CERRADA` |
| `private void responder(String respuesta)` (264–270) | Si empieza por `5`, `errores++`. Escribe la respuesta más CR LF en US-ASCII y hace `flush()` |

- **H.** El contador de errores está en `responder` para que **ninguna** respuesta 5xx se escape del recuento. Las respuestas multilínea de EHLO llevan el CR LF intermedio en el propio texto.
- **I.** `I-SMTP-04` (`RSET x`) e `I-SEQ-03`.
- **A–G y J.** Lo de la tabla.
