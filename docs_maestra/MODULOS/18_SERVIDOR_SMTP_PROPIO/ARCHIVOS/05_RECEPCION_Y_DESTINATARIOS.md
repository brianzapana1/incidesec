# F1 — `recepcion/` y `destinatarios/`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Plantilla A–J como en `01_ARRANQUE.md`.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `recepcion/LectorDatos.java` | 83 | Clase final, enum `Defecto`, record `Mensaje`, `MAX_LINEA`, constructor privado, `leer` y `sha256` |
| `recepcion/Aceptacion.java` | 21 | Interfaz funcional, enum `Resultado`, `aceptar` y la constante `SIN_PERSISTENCIA_F1` |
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
- `OCTETO_8_BITS` (**nuevo el 2026-11-24**, `6a1b793`, H-F1-07): alguna línea contiene un octeto ≥ 0x80.

**`Mensaje(byte[] contenido, long octetos, String sha256, Defecto defecto)`:**
- `contenido` y `sha256` son `null` si hubo defecto;
- `octetos` cuenta sin el *dot-stuffing* y con el CR LF; en las líneas largas solo cuenta lo leído;
- `defecto` guarda el **primero** encontrado.

**`MAX_LINEA = 1000`:** la RFC 5321 §4.5.3.1.6 limita las líneas a 1000 octetos con el CR LF.

## 1.1 `public static Mensaje leer(LectorLineas lector, int maxOctetos) throws IOException` (líneas 43–78)

- **A.** Público y estático. Lo llama `SesionSmtp.data`.
- **B.** Leer el contenido de DATA hasta la **única** terminación válida, quitar el *dot-stuffing* y aplicar los límites, sin desincronizarse del cliente.
- **C.**
  - `lector`: el mismo de la sesión, que continúa justo después de la línea `DATA`;
  - `maxOctetos`: el límite configurado.
- **D.** En un bucle:
  1. `lector.leer(1000)`. Si devuelve `null` (cierre), `EOFException`.
  2. **Terminación:** la línea no tiene CR ni LF sueltos, no está excedida y su contenido es exactamente `.`.

     Como la línea anterior acabó en CR LF, esto equivale a `CRLF.CRLF`. Si es la primera línea, el CR LF es el de la orden `DATA` y el mensaje queda vacío.
  3. Registra el **primer** defecto. Prioridad dentro de una línea: fin de línea inválido, línea larga y, desde el 2026-11-24, octeto de 8 bits (`tiene8Bits`).
  4. **Dot-stuffing** (RFC 5321 §4.5.2): si la línea empieza por `.`, se quita **un** punto. El cliente lo duplicó para que una línea con un punto no se confunda con la terminación.
  5. `octetos += longitud − punto quitado + 2`. Si supera `maxOctetos` sin un defecto previo, el defecto pasa a ser `TAMANO_EXCEDIDO`.
  6. Sin defecto, copia la línea y el CR LF. Con defecto, **deja de copiar pero sigue leyendo**.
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
- **Pendiente:** implementar y anunciar 8BITMIME (y SMTPUTF8) en F4, si se aprueba.
- **Defensa:** «El servidor no anuncia lo que no implementa y no acepta lo que no anunció.»

**Atajo documentado en el código** (`// shortcut:`): el mensaje se guarda en memoria, como mucho `maxOctetosMensaje` por sesión (1 MiB × 8 conexiones = 8 MiB con los valores predeterminados; desde el 2026-11-24, `Configuracion` limita el producto a 32 MiB, ver `01_ARRANQUE.md` §1.1). F2 debe escribirlo en disco por *streaming* (`08` §9, «Agotamiento de memoria»).

## 1.2 Triviales (A–J común)

| Método (líneas) | Qué hace |
|---|---|
| `private LectorDatos()` (37–38) | Impide instanciar una clase de utilidades |
| `private static boolean tiene8Bits(byte[] linea)` (82–89), **nuevo el 2026-11-24** | Recorre la línea y devuelve `true` en el primer `byte` negativo. En Java `byte` tiene signo: negativo equivale a un octeto ≥ 0x80. Lo llama `leer`; prueba `U-DAT-09` |
| `static String sha256(byte[] datos)` (91–97) | `MessageDigest.getInstance("SHA-256")` y `HexFormat.of().formatHex`. `NoSuchAlgorithmException`, imposible porque el JDK debe ofrecer SHA-256, se convierte en `IllegalStateException` |

- **H.** La huella permite demostrar en el log qué mensaje se validó **sin** registrar su contenido. Es la base de la evidencia del 2026-11-20 (`06_PRUEBAS.md` §3).
- **I.** `U-DAT-01` compara la huella con un cálculo independiente.

---

# 2. `Aceptacion.java`

## 2.1 `Resultado aceptar(Sobre sobre, byte[] contenido) throws Exception` (línea 17)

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

---

# 3. `Sobre.java`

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
