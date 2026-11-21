# F1 — `protocolo/`: `LectorLineas`, `Comando` y `RutaSmtp`

> **Estado: IMPLEMENTADO y PROBADO EN WINDOWS (2026-11-20). NO VALIDADO EN UBUNTU.** Código en `smtp/src/main/java/com/incidesec/smtp/protocolo/`. Plantilla A–J como en `01_ARRANQUE.md`.

| Archivo | Líneas | Contenido |
|---|---:|---|
| `LectorLineas.java` | 109 | Clase final, record `Linea`, 5 campos, constructor y 4 métodos |
| `Comando.java` | 30 | Record `(verbo, argumento)` y `analizar` |
| `RutaSmtp.java` | 71 | Record `(direccion, parametros)`, 5 constantes, `analizar` y `buzonValido` |

**Ubicación:** `LectorLineas` está en `protocolo/`, como propone `08` §3, y no en `red/`. Así las dependencias van en un solo sentido, `red → sesion → protocolo`, y no hay ciclo entre paquetes.

---

# 1. `LectorLineas.java`

## 1.0 La clase y el record `Linea`

`Linea(byte[] contenido, boolean excedida, boolean finInvalido)`:
- **`contenido`:** los octetos de la línea sin el CR LF final, como máximo el límite menos 2.
- **`excedida`:** la línea superó el límite; el resto se leyó y se descartó hasta el CR LF.
- **`finInvalido`:** la línea contenía un CR o un LF suelto.

Campos: `entrada` (el flujo del socket), `limiteNanos` (plazo absoluto), `buffer` (8 KiB) y los índices `pos` y `fin`.

**Regla central:** **solo** la secuencia CR LF termina una línea (RFC 5321 §2.3.8). Un LF o un CR sueltos **no** la terminan: se guardan dentro del contenido y la línea se marca. Esa es la base contra el *SMTP smuggling*. Si este servidor cortara en el LF y otro solo en el CR LF, los dos verían mensajes distintos en los mismos octetos (`04_PROTOCOLOS_Y_SEGURIDAD.md` §2.3).

## 1.1 `public LectorLineas(InputStream entrada, long limiteNanos)` (líneas 34–37)

Trivial: guarda los dos parámetros. `limiteNanos` es un instante de `System.nanoTime()`, no una duración.
- **E.** Lo crean `SesionSmtp.atender` y las pruebas `U-LIN` y `U-DAT`.
- **H.** `nanoTime` es monótono: un cambio de la hora del sistema (por ejemplo, una corrección NTP) no alarga ni acorta las sesiones.
- **A–D, F, G, I y J.** Sin observaciones.

## 1.2 `public Linea leer(int maxOctetos) throws IOException` (líneas 47–81)

- **A.** Público. Lo llaman `SesionSmtp.atender` (límite 512) y `LectorDatos.leer` (límite 1000).
- **B.** Devolver una línea SMTP bien delimitada, sin consumir **nunca** más memoria que el límite.
- **C.** `maxOctetos`, con el CR LF incluido: 512 en comandos (RFC 5321 §4.5.3.1.4) y 1000 en líneas de texto (§4.5.3.1.6).
- **D.**
  1. `maxContenido = maxOctetos − 2`.
  2. Lee octeto a octeto con `siguiente()`, que va al socket solo cuando el búfer se vacía.
  3. Fin de flujo **antes** del primer octeto: devuelve `null`, el cierre limpio entre comandos. Fin de flujo **después** de algún octeto: `EOFException`.
  4. Si el octeto es CR, mira el siguiente con `espiar()`, sin consumirlo:
     - si es LF, lo consume y **devuelve la línea**;
     - si es fin de flujo, `EOFException`;
     - si es otro, marca `finInvalido` y trata el CR como contenido.
  5. Un LF que no viene detrás de un CR marca `finInvalido`.
  6. Si queda espacio (`contenido.size() < maxContenido`), guarda el octeto; si no, marca `excedida` y lo descarta **sin dejar de leer**.
- **E.** Usa `siguiente`, `espiar` y `llenar`.
- **F.** Devuelve `Linea` o `null`. Puede lanzar `EOFException` o `SocketTimeoutException`, esta última por el tiempo de lectura del socket o por el plazo de la sesión.
- **G.**

| Octetos recibidos | Resultado |
|---|---|
| `QUIT\r\n` | `("QUIT", false, false)` |
| `NOOP\nNOOP\r\n` | `("NOOP\nNOOP", false, true)`: **una sola** línea |
| `A\r\r\n` | `("A\r", false, true)` |
| 511 `x` + `\r\n` con límite 512 | 510 octetos y `excedida = true` |
| `MAIL FROM` y cierre | `EOFException` |

- **H.**
  - Descartar el exceso en lugar de cortar la conexión permite responder `500 5.5.6` y seguir, como pide `08` §5.
  - No cortar en el LF suelto mantiene la sincronización con un emisor estricto.
  - El coste: un cliente que solo envía LF nunca termina su línea y la sesión acaba por tiempo de espera (421), lo que es aceptable.
- **I.**
  - `U-LIN-01` a `U-LIN-06`.
  - Para el *smuggling*, `U-DAT-04` (4 variantes) e `I-DAT-03`.
- **J.** «¿Por qué no `BufferedReader.readLine()`?» Porque acepta `\n`, `\r` y `\r\n` como fin de línea: es exactamente la ambigüedad que permite el *smuggling*.

## 1.3 `private boolean llenar() throws IOException` (líneas 97–108)

- **A.** Privado; lo llaman `siguiente` y `espiar` cuando `pos == fin`.
- **B.** Rellenar el búfer desde el socket **solo** si la sesión sigue dentro de su plazo.
- **D.**
  1. Si `System.nanoTime() − limiteNanos > 0`, lanza `SocketTimeoutException("duracion maxima de sesion superada")`. La resta evita el desbordamiento de `nanoTime`.
  2. `read(buffer)` bloquea hasta que hay datos, el cliente cierra o vence `SO_TIMEOUT`.
  3. Con `n ≤ 0` devuelve `false` (fin de flujo). Si no, `pos = 0` y `fin = n`.
- **F.** `SocketTimeoutException` por el plazo de la sesión o por el tiempo de lectura (la lanza `read`).
- **H.** Hay **dos** relojes:
  - el tiempo de lectura corta a un cliente callado;
  - el plazo de la sesión corta a uno lento, que envía un octeto cada pocos segundos para no superar nunca el tiempo de lectura (*slowloris*).
- **I.** `U-LIN-07` (plazo vencido), `I-TMP-01` (lectura) e `I-TMP-02` (cliente lento: un octeto cada 150 ms con un plazo de 600 ms, que recibe `421 4.4.2`).
- **J.** «¿Por qué se comprueba solo al rellenar?» Porque es el único punto en que el lector espera al cliente. Mientras hay datos en el búfer, el proceso es inmediato.
- **C, E y G.** Sin observaciones.

## 1.4 `siguiente()` y `espiar()` (líneas 83–95), A–J común

| Método | Devuelve | Avanza `pos` |
|---|---|---|
| `private int siguiente()` | El octeto como 0–255, o −1 en fin de flujo | Sí |
| `private int espiar()` | El octeto siguiente, o −1 | No |

El `& 0xFF` convierte el `byte` con signo de Java en un valor entre 0 y 255, para que el octeto 0xFF no se confunda con el −1 del fin de flujo. `espiar` existe para decidir si el CR termina la línea **sin** consumir el octeto siguiente cuando no es LF. Lo prueban `U-LIN-03` y `U-LIN-04`.

---

# 2. `Comando.java`

## 2.1 `public static Comando analizar(byte[] linea)` (líneas 18–29)

- **A.** Fábrica estática del record `Comando(verbo, argumento)`. La llama `SesionSmtp.procesar`.
- **B.** Separar el verbo del argumento y rechazar los octetos no imprimibles.
- **C.** `linea`: el contenido sin CR LF, ya sin `excedida` ni `finInvalido`.
- **D.**
  1. Si algún octeto queda fuera de 0x20–0x7E, devuelve `null`. Como `byte` tiene signo, los octetos de 8 bits son negativos y caen en `b < 0x20`.
  2. Decodifica en US-ASCII.
  3. El verbo es el texto hasta el **primer** espacio, en mayúsculas con `Locale.ROOT`. El argumento es el resto tras ese espacio, o `""`.
- **F.** `Comando` o `null`.
- **G.** `mail FROM:<a@b.test> SIZE=1` da `("MAIL", "FROM:<a@b.test> SIZE=1")`. La línea vacía da `("", "")`, que la sesión responde con 500.
- **H.**
  - `Locale.ROOT` evita el error de la «i» turca (`"mail".toUpperCase()` en el *locale* tr da `MAİL`).
  - Rechazar el tabulador y el NUL impide comandos con caracteres de control invisibles en el log o en las respuestas.
- **I.** `U-CMD-01`, `U-CMD-02` e `I-SEQ-02` (`NO\tOP`).
- **J.** «¿Admite UTF-8 (SMTPUTF8)?» No, y no lo anuncia (RFC 6531 queda fuera de F1).
- **E.** Sin observaciones.

---

# 3. `RutaSmtp.java`

Record `(direccion, parametros)`. Constantes:
- `ATOMO`: caracteres *atext* de la RFC 5322 §3.2.3;
- `ETIQUETA`: etiqueta DNS de 1 a 63 caracteres, sin guion al principio ni al final;
- `MAX_RUTA = 256`, `MAX_LOCAL = 64` y `MAX_DOMINIO = 255` (RFC 5321 §4.5.3.1).

## 3.1 `public static RutaSmtp analizar(String argumento, String prefijo)` (líneas 25–48)

- **A.** Fábrica estática. La llaman `SesionSmtp.mail` (`"FROM:"`) y `SesionSmtp.rcpt` (`"TO:"`).
- **B.** Extraer la ruta `<...>` y los parámetros con la gramática más estricta que aún admiten los clientes reales.
- **C.** `argumento`, por ejemplo `FROM:<a@b.test> SIZE=10`, y `prefijo`.
- **D.**
  1. `regionMatches(true, …)` compara el prefijo sin distinguir mayúsculas. Si no coincide, `null`: `MAIL FRM:` da 501.
  2. Quita los espacios entre `:` y `<`. Es una **tolerancia** documentada: la RFC no los permite, pero clientes como algunos MUA los envían.
  3. Exige `<` al principio y busca el **primer** `>`. Si no lo hay, o la ruta mide más de 256 octetos con los corchetes, `null`.
  4. Tras el `>` solo puede venir el fin o un espacio (con `<a@b.test>X`, `null`).
  5. Si la dirección no está vacía, debe pasar `buzonValido`.
  6. Devuelve `(direccion, resto sin espacios)`.
- **F.** `RutaSmtp` o `null`.
- **G.** `FROM:<>` da `("", "")`, la ruta nula, válida en MAIL. Es la sesión la que la rechaza en RCPT.
- **H.** Al devolver solo `null`, todos los errores de sintaxis de ruta dan la misma respuesta. La sesión elige el código: 501 5.1.7 para el remitente y 501 5.1.3 para el destinatario.
- **I.** `U-RUT-01`, `U-RUT-02` (13 formas inválidas) y `U-RUT-03` (longitudes justas y excedidas).
- **J.** «¿Admite rutas de origen como `<@a,@b:c@d>`?» No: la RFC 5321 §4.1.1.3 las declara obsoletas, y son un viejo vector de relay.
- **E.** Sin observaciones.

## 3.2 `public static boolean buzonValido(String buzon)` (líneas 50–70)

- **A.** Público y estático. Lo llaman `analizar` y el constructor de `Configuracion`.
- **B.** Validar `local@dominio`.
- **D.**
  1. Usa la **última** `@`.
  2. La parte local debe medir entre 1 y 64 octetos, y el dominio como máximo 255.
  3. La parte local se divide por puntos (`split("\\.", -1)` conserva los vacíos, así que `a..b`, `.a` y `a.` fallan). Cada átomo debe cumplir `ATOMO`.
  4. El dominio debe tener **al menos dos** etiquetas, y cada una cumplir `ETIQUETA`.
- **F.** Devuelve un `boolean`.
- **G.**
  - `x.y+z@lab.invalid` es válido.
  - `"a b"@b.test` no (comillas).
  - `a@[127.0.0.1]` no (literal de dirección).
  - `a@b` no (una sola etiqueta).
- **H.** Quedan fuera las comillas y los literales de IP porque F1 no los necesita, y cada forma admitida es superficie de ataque (P-RELAY-02).
- **I.** `U-RUT-02` y `U-RUT-03` (local de 64 válido y de 65 inválido).
- **J.** «Un usuario real con comillas, ¿no podría recibir?» En F1 no. Es la limitación L-04 de `../10_IMPLEMENTACION_F1.md`.
- **C y E.** Sin observaciones.
