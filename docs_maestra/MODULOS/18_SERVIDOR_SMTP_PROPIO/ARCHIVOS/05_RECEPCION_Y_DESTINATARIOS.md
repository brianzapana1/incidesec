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
- `LINEA_DEMASIADO_LARGA`.

**`Mensaje(byte[] contenido, long octetos, String sha256, Defecto defecto)`:**
- `contenido` y `sha256` son `null` si hubo defecto;
- `octetos` cuenta sin el *dot-stuffing* y con el CR LF; en las líneas largas solo cuenta lo leído;
- `defecto` guarda el **primero** encontrado.

**`MAX_LINEA = 1000`:** la RFC 5321 §4.5.3.1.6 limita las líneas a 1000 octetos con el CR LF.

## 1.1 `public static Mensaje leer(LectorLineas lector, int maxOctetos) throws IOException` (líneas 39–74)

- **A.** Público y estático. Lo llama `SesionSmtp.data`.
- **B.** Leer el contenido de DATA hasta la **única** terminación válida, quitar el *dot-stuffing* y aplicar los límites, sin desincronizarse del cliente.
- **C.**
  - `lector`: el mismo de la sesión, que continúa justo después de la línea `DATA`;
  - `maxOctetos`: el límite configurado.
- **D.** En un bucle:
  1. `lector.leer(1000)`. Si devuelve `null` (cierre), `EOFException`.
  2. **Terminación:** la línea no tiene CR ni LF sueltos, no está excedida y su contenido es exactamente `.`.

     Como la línea anterior acabó en CR LF, esto equivale a `CRLF.CRLF`. Si es la primera línea, el CR LF es el de la orden `DATA` y el mensaje queda vacío.
  3. Registra el **primer** defecto: el fin de línea inválido tiene prioridad sobre la línea larga.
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

- **H.**
  - **Prevención de *smuggling* (CVE-2023-51764 en Postfix, CVE-2024-27305 en aiosmtpd):** solo `CRLF.CRLF` termina, y un mensaje con un CR o un LF suelto se rechaza entero (`550 5.6.0`). Así ningún servidor anterior o posterior puede ver dos mensajes donde este ve uno.
  - Seguir leyendo tras un defecto es la única forma de saber dónde acaba el mensaje sin interpretar el resto como comandos.
- **I.**
  - `U-DAT-01` a `U-DAT-08`.
  - `U-DAT-04` es P-SMUG-01, con 4 variantes: `\n.\n`, `\r.\r`, `\r\n.\n` y `\n.\r\n`.
  - Integración: `I-DAT-01`, `I-DAT-03` e `I-LIM-02`.
- **J.** «¿Por qué un mensaje con un LF suelto se rechaza en lugar de corregirse?» Porque corregirlo (convertir LF en CRLF) es justamente interpretarlo distinto de otro servidor. Postfix hizo lo mismo tras el aviso de diciembre de 2023 (`smtpd_forbid_bare_newline`, según `postfix.org/smtp-smuggling.html`; la versión concreta, **POR VERIFICAR**).

**Atajo documentado en el código** (`// shortcut:`): el mensaje se guarda en memoria, como mucho `maxOctetosMensaje` por sesión (1 MiB × 8 conexiones = 8 MiB en el peor caso). F2 debe escribirlo en disco por *streaming* (`08` §9, «Agotamiento de memoria»).

## 1.2 Triviales (A–J común)

| Método (líneas) | Qué hace |
|---|---|
| `private LectorDatos()` (33–34) | Impide instanciar una clase de utilidades |
| `static String sha256(byte[] datos)` (76–82) | `MessageDigest.getInstance("SHA-256")` y `HexFormat.of().formatHex`. `NoSuchAlgorithmException`, imposible porque el JDK debe ofrecer SHA-256, se convierte en `IllegalStateException` |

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

## 4.1 `public PoliticaDestinatarios(Set<String> permitidos)` (líneas 20–27)

- **A.** Constructor público. Lo llama `ServidorSmtp` una sola vez.
- **D.**
  1. Pasa los buzones a minúsculas (`Locale.ROOT`) en un conjunto inmutable.
  2. Deduce los **dominios protegidos**: el texto tras la última `@` de cada buzón.
- **H.** No se configuran dominios aparte: si un dominio está protegido es porque tiene al menos un buzón, y así nunca puede haber un dominio aceptado sin buzones conocidos.
- **I.** `U-POL-01`.
- **B, C, E, F, G y J.** Sin observaciones.

## 4.2 `public Decision evaluar(String buzon)` (líneas 30–36)

- **A.** Público. Lo llama `SesionSmtp.rcpt` con una sintaxis ya validada.
- **D.**
  1. Si el buzón, en minúsculas, está en la lista: `PERMITIDO`.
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

## 4.3 `private static String dominio(String buzon)` (líneas 38–40)

Trivial: `substring(lastIndexOf('@') + 1)`. Lo usan el constructor y `evaluar`.
