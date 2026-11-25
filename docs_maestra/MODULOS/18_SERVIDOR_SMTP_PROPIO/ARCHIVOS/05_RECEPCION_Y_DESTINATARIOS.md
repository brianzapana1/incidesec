# F1 — `recepcion/` y `destinatarios/`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Plantilla A–J como en `01_ARRANQUE.md`.
>
> **Actualizado el 2026-11-25 (F2, commit local `730c414`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** `Aceptacion` se reescribió para el *streaming* (§2) y `LectorDatos` escribe en un destino y calcula la huella a la vez (§1). Las líneas de `LectorDatos` y `Aceptacion` citadas en las secciones marcadas «F2» son las de `730c414`. Diseño de la cola: `../13_IMPLEMENTACION_F2_COLA_DURABLE.md`.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `recepcion/LectorDatos.java` | 130 (desde `730c414`; antes 83) | Clase final, enum `Defecto` (7 valores), record `Mensaje`, `MAX_LINEA`, `CRLF`, constructor privado, dos `leer`, `octetoInvalido`, `sha256` y `digest` |
| `recepcion/Aceptacion.java` | 81 (desde `730c414`; antes 21) | Interfaz funcional con `abrir`; record `Respuesta`; excepción `SinEspacio`; interfaz `Borrador` (`salida`, `confirmar` y `close`); constantes `RESPUESTA_F1` y `SIN_PERSISTENCIA_F1` (con una clase anónima). Ya no existen `Resultado` ni `aceptar` |
| `recepcion/Sobre.java` | 17 | Record `(helo, remitente, destinatarios)` con un constructor compacto |
| `destinatarios/PoliticaDestinatarios.java` | 41 | Clase final, enum `Decision`, 2 campos, constructor, `evaluar` y `dominio` |

---

# 1. `LectorDatos.java`

## 1.0 Tipos

**`Defecto`:**
- `NINGUNO`;
- `TAMANO_EXCEDIDO`;
- `FIN_DE_LINEA_INVALIDO`;
- `LINEA_DEMASIADO_LARGA`;
- `OCTETO_8_BITS` (**nuevo el 2026-11-24**, `6a1b793`, H-F1-07): alguna línea contiene un octeto ≥ 0x80;
- `OCTETO_NUL` (**nuevo el 2026-11-25**, F2, `730c414`): alguna línea contiene el octeto 0x00. RFC 5322 §3.5 y §4.1 no lo permiten en un mensaje, y muchos programas cortan las cadenas en NUL. Se rechaza **antes** de que exista aceptación durable: `550 5.6.0 NUL octet not allowed in message`;
- `FALLO_DESTINO` (**nuevo el 2026-11-25**, F2): el destino falló al escribir (por ejemplo, disco lleno). No es culpa del cliente: la sesión responde `451 4.3.0`.

**`Mensaje(byte[] contenido, long octetos, String sha256, Defecto defecto)`:**
- desde F2, `contenido` solo se rellena si se leyó en memoria con `leer(LectorLineas, int)`; con `leer(…, OutputStream)` es siempre `null` (el contenido está en el destino);
- `contenido` y `sha256` son `null` si hubo defecto;
- `octetos` cuenta sin el *dot-stuffing* y con el CR LF; en las líneas largas solo cuenta lo leído;
- `defecto` guarda el **primero** encontrado.

**`MAX_LINEA = 1000`:** la RFC 5321 §4.5.3.1.6 limita las líneas a 1000 octetos con el CR LF.

## 1.1 `public static Mensaje leer(LectorLineas lector, int maxOctetos) throws IOException` (líneas 43–78)

> **Modificado el 2026-11-25 (F2, `730c414`; ahora líneas 50–54).** El algoritmo de «D» se trasladó a `leer(LectorLineas, int, OutputStream)` (§1.1a). Este método solo crea un `ByteArrayOutputStream`, llama a la versión de tres parámetros y, si no hubo defecto, devuelve un `Mensaje` con `contenido = toByteArray()`; con defecto devuelve el `Mensaje` tal cual.
> - **Llamadores desde F2:** solo las pruebas (`U-DAT-*`, `F2-DAT-01`). `SesionSmtp.data` usa la versión de tres parámetros.
> - El texto de «A» a «J» de abajo describe el algoritmo común, que no cambió salvo en el paso 3 (`octetoInvalido`) y en el paso 6 (la huella).

- **A.** Público y estático. Hasta F1 lo llamaba `SesionSmtp.data`; desde F2, solo las pruebas.
- **B.** Leer el contenido de DATA hasta la **única** terminación válida, quitar el *dot-stuffing* y aplicar los límites, sin desincronizarse del cliente.
- **C.**
  - `lector`: el mismo de la sesión, que continúa justo después de la línea `DATA`;
  - `maxOctetos`: el límite configurado.
- **D.** En un bucle:
  1. `lector.leer(1000)`. Si devuelve `null` (cierre), `EOFException`.
  2. **Terminación:** la línea no tiene CR ni LF sueltos, no está excedida y su contenido es exactamente `.`.

     Como la línea anterior acabó en CR LF, esto equivale a `CRLF.CRLF`. Si es la primera línea, el CR LF es el de la orden `DATA` y el mensaje queda vacío.
  3. Registra el **primer** defecto. Prioridad dentro de una línea: fin de línea inválido, línea larga y, desde el 2026-11-24, octeto de 8 bits (`tiene8Bits`). Desde el 2026-11-25 (F2) la última comprobación es `octetoInvalido`, que devuelve `OCTETO_8_BITS` u `OCTETO_NUL` según cuál aparezca primero en la línea.
  4. **Dot-stuffing** (RFC 5321 §4.5.2): si la línea empieza por `.`, se quita **un** punto. El cliente lo duplicó para que una línea con un punto no se confunda con la terminación.
  5. `octetos += longitud − punto quitado + 2`. Si supera `maxOctetos` sin un defecto previo, el defecto pasa a ser `TAMANO_EXCEDIDO`.
  6. Sin defecto, copia la línea y el CR LF. Con defecto, **deja de copiar pero sigue leyendo**. Desde F2, «copiar» es actualizar la huella y escribir en el destino (§1.1a).
  7. Al terminar, devuelve `Mensaje(null, octetos, null, defecto)` si hubo defecto; si no, el contenido y su SHA-256.
- **E.** Usa `LectorLineas.leer` y `sha256`.
- **F.** `Mensaje`. Puede lanzar `EOFException` o `SocketTimeoutException`, que sube desde `LectorLineas`.
- **G.**

| Octetos tras el 354 | Resultado |
|---|---|
| `Subject: x\r\n\r\n..linea\r\n.\r\n` | `NINGUNO`; contenido `Subject: x\r\n\r\n.linea\r\n` |
| `.\r\n` | `NINGUNO`; contenido vacío |
| `Hola\n.\nMAIL FROM:…\r\n.\r\n` | `FIN_DE_LINEA_INVALIDO`: el `\n.\n` **no** termina, y lo que sigue no se ejecuta |
| `Hola\r\n.\nMAIL…\r\n.\r\n` | `FIN_DE_LINEA_INVALIDO` |
| `123456789\r\n.\r\n` con un máximo de 10 | `TAMANO_EXCEDIDO` (11 > 10) |
| 999 `a` y `\r\n.\r\n` | `LINEA_DEMASIADO_LARGA` |
| `Subject: caf\xE9\r\n.\r\n` (octeto 0xE9) | `OCTETO_8_BITS`; la sesión responde `550 5.6.0 8-bit data not allowed: 8BITMIME not offered` |
| `Subject: a\tb\r\n.\r\n` | `NINGUNO`: el TAB y los demás controles de 7 bits se admiten |

- **H.**
  - **Prevención de *smuggling* (CVE-2023-51764 en Postfix, CVE-2024-27305 en aiosmtpd):** solo `CRLF.CRLF` termina, y un mensaje con un CR o un LF suelto se rechaza entero (`550 5.6.0`). Así ningún servidor anterior o posterior puede ver dos mensajes donde este ve uno.
  - Seguir leyendo tras un defecto es la única forma de saber dónde acaba el mensaje sin interpretar el resto como comandos.
- **I.**
  - `U-DAT-01` a `U-DAT-09`.
  - `U-DAT-04` es P-SMUG-01, con 4 variantes: `\n.\n`, `\r.\r`, `\r\n.\n` y `\n.\r\n`.
  - Integración: `I-DAT-01`, `I-DAT-03`, `I-DAT-04` (8 bits) e `I-LIM-02`.
- **J.** «¿Por qué un mensaje con un LF suelto se rechaza en lugar de corregirse?» Porque corregirlo (convertir LF en CRLF) es justamente interpretarlo distinto de otro servidor. Postfix hizo lo mismo tras el aviso de diciembre de 2023 (`smtpd_forbid_bare_newline`, según `postfix.org/smtp-smuggling.html`; la versión concreta, **POR VERIFICAR**).

**Decisión sobre los 8 bits (H-F1-07, 2026-11-24):**
- **Antes:** se aceptaba cualquier octeto en DATA, aunque el servidor no anuncia 8BITMIME.
- **Norma:** sin 8BITMIME (RFC 6152), el cliente solo debe enviar 7 bits (RFC 5321 §2.4 y §3.6.3). Un MTA conforme que tenga un mensaje de 8 bits y vea que no se ofrece 8BITMIME lo convierte (por ejemplo, a *quoted-printable*) o lo devuelve. Un octeto ≥ 0x80 solo llega desde un cliente no conforme.
- **Ahora:** el mensaje entero se rechaza con `550 5.6.0`, como los demás defectos de contenido, y la sesión sigue sincronizada.
- **Alternativa descartada:** aceptarlo y marcarlo. Haría que F1 procesara contenido que no dijo admitir, y en F4 el intérprete MIME tendría que adivinar la codificación.
- **Qué se admite:** octetos 0x00–0x7F, incluidos el TAB y los demás controles. El NUL (0x00) se admite **por ahora**, aunque RFC 5322 no lo permite en un mensaje: queda pendiente para F4.
  - **Actualizado el 2026-11-25 (F2, `730c414`):** el NUL ya **no** se admite. Se adelantó de F4 a F2 porque desde F2 el mensaje se guarda: un NUL no debe llegar nunca a la cola. Se admiten 0x01–0x7F. Pruebas: `F2-DAT-01` (NUL rechazado, TAB aceptado) y `F2-ACE-02`.
- **Pendiente:** implementar y anunciar 8BITMIME (y SMTPUTF8) en F4, si se aprueba.
- **Defensa:** «El servidor no anuncia lo que no implementa y no acepta lo que no anunció.»

**Atajo documentado en el código** (`// shortcut:`): el mensaje se guarda en memoria, como mucho `maxOctetosMensaje` por sesión (1 MiB × 8 conexiones = 8 MiB con los valores predeterminados; desde el 2026-11-24, `Configuracion` limita el producto a 32 MiB, ver `01_ARRANQUE.md` §1.1). F2 debe escribirlo en disco por *streaming* (`08` §9, «Agotamiento de memoria»).

> **Obsoleto desde el 2026-11-25 (`730c414`, F2).** El atajo se eliminó del código: `SesionSmtp.data` usa `leer(…, OutputStream)` y el contenido va por *streaming* al borrador de la cola (§1.1a). Solo `leer(LectorLineas, int)`, que ya no usa la sesión, sigue guardando en memoria.

## 1.1a `public static Mensaje leer(LectorLineas lector, int maxOctetos, OutputStream destino) throws IOException` (líneas 62–102) — **nuevo el 2026-11-25 (F2)**

- **A.** Público y estático. Lo llama `SesionSmtp.data` con `borrador.salida()`, y `leer(LectorLineas, int)` con un `ByteArrayOutputStream`.
- **B.** Leer DATA y escribir el contenido válido en `destino` a medida que llega, calculando la SHA-256 a la vez (*streaming*).
- **C.**
  - `lector` y `maxOctetos`, como en §1.1;
  - `destino`: el `OutputStream` del borrador (en producción, el `BufferedOutputStream` de `tmp/<id>.eml`; en modo F1, `OutputStream.nullOutputStream()`).
- **D.**
  1. `huella = digest()`; `octetos = 0`; `defecto = NINGUNO`.
  2. Bucle `while (true)`, con los pasos 1 a 5 de §1.1 (lectura, terminación, primer defecto con `octetoInvalido`, *dot-stuffing* y tamaño).
  3. Si sigue sin defecto:
     - `huella.update(b, desde, b.length - desde)` y `huella.update(CRLF)`;
     - en un `try`, `destino.write(b, desde, b.length - desde)` y `destino.write(CRLF)`;
     - si la escritura lanza `IOException`, `defecto = FALLO_DESTINO` y **sigue leyendo** hasta el punto final, sin escribir más.
  4. Con defecto, devuelve `Mensaje(null, octetos, null, defecto)`.
  5. Sin defecto, `Mensaje(null, octetos, HexFormat.of().formatHex(huella.digest()), NINGUNO)`.
- **E.** Usa `LectorLineas.leer`, `octetoInvalido` y `digest`. Escribe en el `Borrador` de `Aceptacion`.
- **F.**
  - `EOFException("conexion cerrada durante DATA")` si la conexión se cierra antes de la terminación; `SocketTimeoutException` desde `LectorLineas`;
  - un fallo del destino **no** se propaga: es el defecto `FALLO_DESTINO`;
  - tras un defecto, el destino puede contener una parte del mensaje: quien lo abrió debe descartarla (lo hace `BorradorDurable.close`).
- **G.** `Subject: F2\r\n\r\nhola\r\n..linea con punto\r\n.\r\n` → el destino recibe `Subject: F2\r\n\r\nhola\r\n.linea con punto\r\n` (39 octetos) y la huella es la de esos 39 octetos (`F2-DAT-03`).
- **H.**
  - La huella se calcula sobre lo **escrito** (sin *dot-stuffing*), para que la recuperación pueda recalcularla sobre el archivo (`../13_IMPLEMENTACION_F2_COLA_DURABLE.md` §3.10).
  - Seguir leyendo tras `FALLO_DESTINO` mantiene la sesión sincronizada: el cliente recibe 451 y puede enviar el siguiente comando.
  - Alternativa descartada: propagar la `IOException`, que cortaría la sesión sin respuesta.
- **I.** `F2-DAT-02` (destino que falla y la siguiente línea es `NOOP`), `F2-DAT-03`, `F2-FAL-09` y `F2-ACE-01`.
- **J.** «¿Cuánta memoria usa ahora un mensaje de 1 MiB?» La línea en curso (como mucho 1000 octetos) y el búfer de 64 KiB del borrador; no el mensaje entero.

## 1.2 Triviales (A–J común)

| Método (líneas) | Qué hace |
|---|---|
| `private LectorDatos()` (37–38) | Impide instanciar una clase de utilidades |
| `private static boolean tiene8Bits(byte[] linea)` (82–89), **nuevo el 2026-11-24** | Recorre la línea y devuelve `true` en el primer `byte` negativo. En Java `byte` tiene signo: negativo equivale a un octeto ≥ 0x80. Lo llama `leer`; prueba `U-DAT-09`. **Eliminado el 2026-11-25 (730c414)**: lo sustituye `octetoInvalido` |
| `private static Defecto octetoInvalido(byte[] linea)` (107–117), **nuevo el 2026-11-25 (F2)** | Recorre la línea: en el primer `byte` negativo devuelve `OCTETO_8_BITS`; en el primer `0`, `OCTETO_NUL`; si no hay ninguno, `NINGUNO`. Gana el que aparece antes en la línea. Lo llama `leer(…, OutputStream)`; pruebas `U-DAT-09` y `F2-DAT-01` |
| `private static final byte[] CRLF` (104), **nuevo el 2026-11-25** | `{'\r', '\n'}`, para la huella y el destino |
| `static String sha256(byte[] datos)` (91–97; desde F2, 119–121) | `MessageDigest.getInstance("SHA-256")` y `HexFormat.of().formatHex`. `NoSuchAlgorithmException`, imposible porque el JDK debe ofrecer SHA-256, se convierte en `IllegalStateException`. **Desde el 2026-11-25** delega en `digest()`. Observación: en `730c414` **no tiene llamadores** (los dos `leer` calculan la huella con `digest()` y `update`) |
| `private static MessageDigest digest()` (123–129), **nuevo el 2026-11-25** | Devuelve `MessageDigest.getInstance("SHA-256")`; convierte `NoSuchAlgorithmException` en `IllegalStateException("el JDK no ofrece SHA-256")`. Lo llaman `leer(…, OutputStream)` y `sha256` |

- **H.** La huella permite demostrar en el log qué mensaje se validó **sin** registrar su contenido. Es la base de la evidencia del 2026-11-20 (`06_PRUEBAS.md` §3).
- **I.** `U-DAT-01` compara la huella con un cálculo independiente.

---

# 2. `Aceptacion.java`

> **Reescrita el 2026-11-25 (F2, `730c414`).** El contrato pasa de «entregar un `byte[]` ya leído» a «abrir un borrador antes del `354`, escribir en él por *streaming* y confirmarlo». La regla no cambia: **solo una respuesta que empieza por `250` indica aceptación**. Imports nuevos: `java.io.IOException` y `java.io.OutputStream`. Sigue siendo `@FunctionalInterface` (un solo método abstracto: `abrir`).

## 2.1 `Resultado aceptar(Sobre sobre, byte[] contenido) throws Exception` (línea 17)

> **Eliminado el 2026-11-25 (730c414)**, junto con el enum `Resultado` (`DURABLE`, `NO_DURABLE`). Lo sustituyen `abrir` (§2.5), `Borrador` (§2.4) y `Respuesta` (§2.2). Se conserva el texto como historia de F1. La pregunta de «J» la responde F2: el contrato y las pruebas `F2-FAL-*` e `I-ACE-04` impiden un `250` antes del compromiso.

- **A.** El único método abstracto de la interfaz funcional. `Resultado` puede ser `DURABLE` o `NO_DURABLE`.
- **B.** Separar la **validación** del protocolo (hecha) de la **custodia** del mensaje (F2).
- **C.** El sobre y el contenido ya sin *dot-stuffing*.
- **D.** La constante `SIN_PERSISTENCIA_F1 = (sobre, contenido) -> Resultado.NO_DURABLE` no guarda nada.
- **E.**
  - La llama `SesionSmtp.confiar`.
  - Implementaciones: `SIN_PERSISTENCIA_F1` (producción), `PruebasIntegracion.Captura` y una lambda que lanza una excepción (`I-ACE-01`).
- **F.** Cualquier excepción da 451.
- **H.** ¿Justifica una interfaz con una sola implementación real? Sí, por dos usos presentes:
  1. probar el comportamiento cuando falla la aceptación, que la autorización pide expresamente;
  2. fijar el contrato que F2 debe cumplir: devolver `DURABLE` **solo** después de un `fsync` (`07` §3).

  No añade capas: es un método.
- **I.** `I-ACE-01`, `I-ACE-02`, `I-DAT-01` e `I-MUL-01`.
- **J.** «¿Quién garantiza que F2 no devuelva `DURABLE` antes de tiempo?» El contrato y las pruebas de F2, que **no existen todavía**.
- **G.** Sin observaciones.

## 2.2 `record Respuesta(String linea, String idCola)` (líneas 19–20) — **nuevo el 2026-11-25 (F2)**

- **A.** Record público anidado (implícitamente `static`), sin cuerpo.
- **B.** Respuesta SMTP final de DATA y, si hubo aceptación, el identificador de cola.
- **C.**
  - `linea`: la respuesta completa, sin CR LF;
  - `idCola`: el identificador del mensaje aceptado; `null` si no se aceptó.
- **D.** No aplica.
- **E.** La crean `BorradorDurable.confirmar`, la clase anónima de `SIN_PERSISTENCIA_F1`, `SesionSmtp.rechazo` y los dobles de prueba. La leen `SesionSmtp.data` y `confiar`.
- **F.** No aplica.
- **G.** `new Respuesta("250 2.0.0 OK queued as K3Q9Z0AB7M2X5C1D8E4F", "K3Q9Z0AB7M2X5C1D8E4F")`; `new Respuesta(RESPUESTA_F1, null)`.
- **H.** Llevar el identificador aparte permite a la sesión comprobar que todo `250` tiene uno (`SesionSmtp.confiar`) y registrarlo (`cola=<id>`) sin analizar el texto.
- **I.** `F2-ACE-01`, `I-ACE-04` y `F2-REG-02`.
- **J.** «¿Por qué no devolver solo un booleano?» Porque una aceptación futura (F4) podrá diferir o rechazar con su propio código, y la sesión debe responder exactamente eso (`F2-REG-02`).

## 2.3 `final class SinEspacio extends IOException` y su constructor `public SinEspacio(String motivo)` (líneas 23–29) — **nuevo el 2026-11-25 (F2)**

- **A.** Clase anidada pública (implícitamente `static`) con `serialVersionUID = 1L`; constructor público.
- **B.** Señalar que no hay sitio para un mensaje más (cuota de la cola o espacio libre mínimo).
- **C.** `motivo`: texto fijo, sin datos del mensaje.
- **D.** El constructor llama a `super(motivo)`.
- **E.** La lanza `ColaDurable.abrir(Sobre, …)`; la captura `SesionSmtp.data`.
- **F.** `SesionSmtp.data` responde `452 4.3.1 Insufficient system storage` y registra el motivo.
- **G.** `new SinEspacio("maximo de mensajes en cola")`.
- **H.** Hereda de `IOException` para que el contrato de `abrir` declare una sola excepción, pero la sesión la distingue con un `catch` previo: 452 (sin sitio) frente a 451 (fallo).
- **I.** `F2-LIM-01`, `02` y `03`.
- **J.** «¿Por qué 452 y no 451?» Porque RFC 3463 asigna `4.3.1` a «sistema de correo lleno»: el remitente sabe que es falta de sitio, no una avería.

## 2.4 `interface Borrador extends AutoCloseable` (líneas 32–49) — **nuevo el 2026-11-25 (F2)**

Un mensaje en recepción. Cerrarlo sin confirmarlo, o tras un fallo, lo descarta por completo.

**`OutputStream salida()` (línea 35)**
- **A.** Método abstracto.
- **B.** Destino del contenido ya sin *dot-stuffing*, con CR LF en cada línea.
- **C.** Ninguno.
- **D.** Contrato: siempre el mismo flujo.
- **E.** Lo llama `SesionSmtp.data`. Implementaciones: `BorradorDurable.salida`, la clase anónima de `SIN_PERSISTENCIA_F1` y los dobles de `PruebasIntegracion` y `PruebasCola`.
- **F.** Sus escrituras pueden lanzar `IOException` (`FALLO_DESTINO`).
- **G.** `LectorDatos.leer(lector, max, borrador.salida())`.
- **H.** Desacopla `LectorDatos` del almacenamiento.
- **I.** `F2-DAT-03`, `F2-FAL-09` y `F2-ACE-01`.
- **J.** Sin observaciones.

**`Respuesta confirmar(long octetos, String sha256) throws IOException` (línea 44)**
- **A.** Método abstracto.
- **B.** Hacer durable el mensaje y devolver la respuesta final. Solo se llama si el contenido no tuvo defectos.
- **C.** `octetos`: el tamaño escrito; `sha256`: la huella calculada mientras se escribía.
- **D.** Contrato: devolver un `250` **solo** tras garantizar la durabilidad.
- **E.** Lo llama `SesionSmtp.confiar`. Implementación de producción: `BorradorDurable.confirmar` (`07_COLA.md` §6.3).
- **F.** `IOException` si no se pudo garantizar la durabilidad; la sesión responde `451`.
- **G.** `borrador.confirmar(39, "…")` → `250 2.0.0 OK queued as <id>`.
- **H.** Separar escribir y confirmar permite rechazar un contenido defectuoso sin haber publicado nada.
- **I.** `F2-ACE-01`, `F2-FAL-02` a `08`, `I-ACE-03` e `I-ACE-04`.
- **J.** Sin observaciones.

**`void close()` (línea 48)**
- **A.** Método abstracto con `@Override` (redefine `AutoCloseable.close` **sin** `throws Exception`).
- **B.** Descartar lo no confirmado. No lanza excepciones y se puede llamar varias veces.
- **C.** Ninguno.
- **D.** Contrato descrito en B.
- **E.** Lo llama el `try (borrador)` de `SesionSmtp.data`. Implementación: `BorradorDurable.close` (`07_COLA.md` §6.8).
- **F.** No lanza.
- **G.** Desconexión durante DATA → `close` borra `tmp/<id>.eml`.
- **H.** Quitar `throws Exception` permite usarlo en un *try-with-resources* sin `catch` adicional.
- **I.** `F2-ACE-02`.
- **J.** Sin observaciones.

## 2.5 `Borrador abrir(Sobre sobre, String sesion, String ipCliente) throws IOException` (línea 60) — **nuevo el 2026-11-25 (F2)**

- **A.** El único método abstracto de la interfaz funcional.
- **B.** Reservar espacio y abrir un borrador para una transacción, **antes** del `354`.
- **C.**
  - `sobre`: remitente y destinatarios aceptados;
  - `sesion`: el identificador interno de la conexión (`c<n>`);
  - `ipCliente`: la dirección del cliente.
- **D.** Contrato descrito en B.
- **E.** Lo llama `SesionSmtp.data`. Implementaciones: `ColaDurable.abrir` (`07_COLA.md` §5.14), `SIN_PERSISTENCIA_F1`, `PruebasIntegracion.Captura`, `PruebasIntegracion.confirmaCon` y las lambdas de `I-ACE-01` y `F2-FAL-09`.
- **F.** `SinEspacio` si la cola está llena (452); cualquier otra `IOException`, 451.
- **G.** `aceptacion.abrir(new Sobre(helo, remitente, destinatarios), "c3", "127.0.0.1")`.
- **H.** Pedir el borrador antes del `354` evita que el cliente envíe el contenido cuando ya se sabe que no hay sitio. Sigue siendo una interfaz funcional, así que un doble de prueba cabe en una lambda.
- **I.** `F2-LIM-*`, `F2-FAL-01` e `I-ACE-01`.
- **J.** «¿Por qué la sesión no conoce `ColaDurable`?» Porque `recepcion` no depende de `cola`: lo une `Principal`. Así el modo F1 y los dobles de prueba usan el mismo contrato.

## 2.6 `String RESPUESTA_F1` (línea 63) — **nuevo el 2026-11-25 (F2)**

- **A.** Constante de la interfaz (implícitamente `public static final`).
- **B.** El texto exacto del 451 del modo F1: `451 4.3.0 Message validated but not stored: no durable queue in F1, try again later`.
- **C–D.** No aplica.
- **E.** La usan `SIN_PERSISTENCIA_F1` y `F2-REG-01`.
- **F.** No aplica.
- **G.** Ver B.
- **H.** Antes el texto estaba en `SesionSmtp.confiar`; ahora lo decide la aceptación, porque es ella quien sabe que no guarda.
- **I.** `F2-REG-01` e `I-ACE-02`.
- **J.** Sin observaciones.

## 2.7 `Aceptacion SIN_PERSISTENCIA_F1` (líneas 66–80) — **modificada el 2026-11-25 (F2)**

Antes: `(sobre, contenido) -> Resultado.NO_DURABLE`. Ahora: `(sobre, sesion, ip) -> new Borrador() { … }`, una lambda que devuelve una **clase anónima** con tres métodos:

| Método de la clase anónima | Qué hace |
|---|---|
| `public OutputStream salida()` (68–70) | Devuelve `OutputStream.nullOutputStream()`: descarta todo lo escrito |
| `public Respuesta confirmar(long octetos, String sha256)` (73–75) | Devuelve `new Respuesta(RESPUESTA_F1, null)`: nunca 250 |
| `public void close()` (78–79) | No hace nada |

- **A.** Constante de la interfaz.
- **B.** Conservar el comportamiento F1 cuando no se configura `--directorio-cola`.
- **C.** Los tres parámetros de `abrir` se ignoran.
- **D.** Lo de la tabla.
- **E.** La usan `Principal.main` (sin `--directorio-cola`) y las pruebas `I-*`.
- **F.** No lanza excepciones.
- **G.** Un DATA válido recibe `RESPUESTA_F1`.
- **H.** El modo F1 recorre el mismo camino que la cola (abrir, escribir y confirmar), así que las pruebas de protocolo de F1 siguen siendo válidas.
- **I.** `F2-REG-01`, `I-ACE-02` e `I-SMTP-03`.
- **J.** «¿Sin cola, el servidor guarda algo?» No: el contenido va a `nullOutputStream()`.

---

# 3. `Sobre.java`

> **F7 (`a3fcdb7`, 25 líneas):** el record pasa a `Sobre(String helo, String remitente, List<String> destinatarios, String tls)`. El compacto (líneas 16–19) además convierte `tls == null` en `""`, y hay un **nuevo** constructor de 3 argumentos (22–24) que delega con `tls = ""` (compatibilidad con F1–F6). A–J en `13_TLS_Y_SESION_F7.md` §5.

## 3.1 Constructor compacto `public Sobre { … }` (líneas 14–16)

- **A–D.** `destinatarios = List.copyOf(destinatarios)`.
- **H.** Hace la copia para que `SesionSmtp.reiniciarTransaccion()`, que vacía su lista justo después, no vacíe el sobre que recibió la aceptación.
- **I.** `U-SOB-01`.
- **E–G y J.** Sin observaciones.

---

# 4. `PoliticaDestinatarios.java`

## 4.1 `public PoliticaDestinatarios(Set<String> permitidos)` (líneas 29–36)

> **Modificado el 2026-11-24 (`6a1b793`, H-F1-01):** guarda un mapa en lugar de un conjunto.
> - **Qué cambió:** guarda la clave de equivalencia (`clave`, en minúsculas) junto a la **identidad canónica**, que es la dirección tal como figura en la configuración.
> - **Por qué:** `SesionSmtp.rcpt` necesita saber a qué buzón resuelve cada escritura, no solo si está permitida.

- **A.** Constructor público. Lo llama `ServidorSmtp` una sola vez.
- **D.**
  1. Construye un mapa inmutable `clave(buzón) → buzón configurado` con `Collectors.toUnmodifiableMap`. Si dos direcciones tienen la misma clave, lanza `IllegalStateException`. `Configuracion` ya las rechaza antes con un mensaje claro (`01_ARRANQUE.md` §1.1): esto es defensa en profundidad.
  2. Deduce los **dominios protegidos**: el texto tras la última `@` de cada clave.
- **H.** No se configuran dominios aparte: si un dominio está protegido es porque tiene al menos un buzón, y así nunca puede haber un dominio aceptado sin buzones conocidos.
- **F.** `IllegalStateException` con equivalentes repetidos.
- **I.** `U-POL-01` y `U-POL-02`.
- **B, C, E, G y J.** Sin observaciones.

## 4.2 `public Decision evaluar(String buzon)` (líneas 38–44)

- **A.** Público. Lo llama `SesionSmtp.rcpt` con una sintaxis ya validada.
- **D.**
  1. Si `clave(buzon)` está en el mapa: `PERMITIDO`.
  2. Si no, y su dominio está protegido: `BUZON_DESCONOCIDO`.
  3. En otro caso: `RELAY_DENEGADO`.
- **G.**

| Buzón | Decisión |
|---|---|
| `BUZON@Lab.Invalid` | `PERMITIDO` |
| `a%b@lab.invalid` | `BUZON_DESCONOCIDO` (el `%` no se interpreta como ruta) |
| `buzon@sub.lab.invalid` | `RELAY_DENEGADO` (los subdominios no se heredan) |
| `alguien@gmail.com` | `RELAY_DENEGADO` |

- **H.** No distinguir mayúsculas es una **simplificación de laboratorio**: la RFC 5321 §2.4 permite que la parte local las distinga.
- **I.** `U-POL-01` e `I-REL-01`.
- **J.** «¿Revelas qué buzones existen con 5.1.1 frente a 5.7.1?» Sí, distingue el dominio protegido del ajeno. Con buzones de laboratorio no hay riesgo; en N3 se valorará responder igual (pendiente).
- **B, C, E y F.** Sin observaciones.

## 4.2a `public String buzonCanonico(String buzon)` (líneas 47–49)

> **Nuevo el 2026-11-24 (`6a1b793`, H-F1-01).**

- **A.** Público. Lo llama `SesionSmtp.rcpt` solo después de que `evaluar` devolvió `PERMITIDO`.
- **B.** Resolver una dirección a la identidad única del buzón administrado, para que dos escrituras del mismo buzón produzcan **una sola** entrega.
- **C.** `buzon`: una dirección con sintaxis válida.
- **D.** `buzones.get(clave(buzon))`.
- **E.** Usa `clave`.
- **F.** Devuelve la identidad canónica, o `null` si la dirección no está permitida.
- **G.** Con la configuración `Buzon@Lab.invalid`:
  - `BUZON@lab.INVALID` → `Buzon@Lab.invalid`;
  - `nadie@lab.invalid` → `null`.
- **H.** **Distinción de RFC 5321 §2.4:**
  - el **dominio** nunca distingue mayúsculas;
  - la **parte local** puede distinguirlas, y solo decide el servidor del buzón;
  - aquí ese servidor somos nosotros, y el **catálogo de laboratorio** decide que no las distingue (L-09).

  **No** se pasa a minúsculas el destinatario para todo lo demás: en el `Sobre` viaja la escritura configurada. Si en F3 el catálogo cambiara de política (por ejemplo, para distinguir mayúsculas), bastaría con cambiar `clave`, y la deduplicación seguiría siendo correcta porque usa la misma función.
- **I.** `U-POL-02`; integración `I-RCP-01` a `I-RCP-05`.
- **J.** «¿Por qué no deduplicar comparando en minúsculas en la sesión?» Porque la regla de equivalencia quedaría duplicada en dos clases, que podrían divergir. La política es la única que sabe qué direcciones son el mismo buzón.

## 4.2b `public static String clave(String buzon)` (líneas 52–54)

> **Nuevo el 2026-11-24 (`6a1b793`).**

Trivial: `toLowerCase(Locale.ROOT)`. Es la **única** definición de la equivalencia de laboratorio. La usan el constructor, `evaluar`, `buzonCanonico` y `Configuracion`.
- **H.** `Locale.ROOT` evita que la configuración regional cambie el resultado: en turco, la `I` en minúscula no es `i`.

## 4.3 `private static String dominio(String buzon)` (líneas 56–58)

Trivial: `substring(lastIndexOf('@') + 1)`. Lo usan el constructor y `evaluar`.
