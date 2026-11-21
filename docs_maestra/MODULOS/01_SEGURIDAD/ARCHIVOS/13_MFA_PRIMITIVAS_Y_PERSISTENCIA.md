# Lote 5 (grupo C, parte 1): MFA — primitivas criptográficas y persistencia

**Alcance (8 de los 18 archivos de MFA: los 17 de `mfa/` más `web/MfaController`):**
- primitivas: `Base32`, `Totp` y `MfaCripto`;
- desafíos: `Desafio`, `DesafioRepositorio` y `JdbcDesafioRepositorio`;
- factores: `FactorMfa` y `FactorMfaRepositorio`.

Los otros 10 están en `14_MFA_DISPONIBILIDAD_Y_CORREO.md` (8) y `15_MFA_SERVICIO_Y_CONTROLADOR.md` (`MfaService` y `MfaController`).

Plantilla A–J. Código leído completo el 2026-11-20 (HEAD `2fd509b`). Esquema citado: `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql` (tablas creadas por la migración histórica V36, hoy parte de V1). **No se ejecutó ninguna prueba.**

| Archivo (bajo `backend/src/main/java/com/incidesec/backend/seguridad/mfa/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `Base32.java` | 44 | Clase final, `ALFABETO`, constructor privado, `codificar` y `decodificar` |
| `Totp.java` | 81 | Clase final, 5 constantes, constructor privado y 7 métodos |
| `MfaCripto.java` | 158 | `@Component`, 8 campos o constantes, constructor y 15 métodos |
| `Desafio.java` | 25 | Record de 14 componentes, 2 constantes, `activo` y `toString` |
| `DesafioRepositorio.java` | 42 | Interfaz con 8 métodos abstractos |
| `JdbcDesafioRepositorio.java` | 104 | `@Repository`, constructor, `ts`, `inst` y 8 implementaciones |
| `FactorMfa.java` | 24 | Record de 11 componentes, 5 constantes, `activo` y `toString` |
| `FactorMfaRepositorio.java` | 127 | `@Repository`, `COLS`, `MAPPER`, constructor y 14 métodos |

**Corrección del inventario.** El índice tenía dos filas `FactorMfaRepositorio.inst` (líneas 29 y 30) que **no** son métodos de esa clase: son **llamadas** a `JdbcDesafioRepositorio.inst`, importado estáticamente (`import static ...JdbcDesafioRepositorio.inst`), dentro de la lambda `MAPPER`. El extractor por expresiones regulares las confundió con declaraciones; `javap -p` no las muestra. Se eliminan del recuento (ver el índice §1.1).

---

# 0. Qué MFA hay realmente implementado

| Capacidad | ¿Implementada? | Dónde |
|---|---|---|
| TOTP (RFC 6238, aplicación autenticadora) | Sí | `Totp`, `MfaService.inscribirTotp`, `confirmarTotp` y `verificar` |
| OTP por correo (6 dígitos) | Sí | `MfaCripto.codigoCorreo`, `SmtpMfaMailer` y `MfaService.inscribirCorreo` |
| Códigos de recuperación (10, de un solo uso) | Sí, **solo** ligados a un factor TOTP | `MfaCripto.generarCodigosRecuperacion` y `FactorMfaRepositorio.reemplazarCodigos` |
| Reenvío del código de correo | Sí, con límite e intervalo | `MfaService.reenviar` y `JdbcDesafioRepositorio.reemplazarCodigo` |
| Límite de intentos por desafío | Sí (`max_intentos`) | `registrarIntento` |
| Anti-reutilización TOTP | Sí (`ultimo_uso_at`) | `registrarUsoTotp` |
| Cifrado del secreto TOTP en reposo | Sí, AES-256-GCM | `MfaCripto.cifrar` |
| SMS, WebAuthn o llaves FIDO | **No** | — |
| Recordar el dispositivo | **No** | — |
| Finalidades `CAMBIO_PASSWORD`, `RECUPERACION` y `VERIFICAR_CORREO` de `desafios_verificacion` | **No usadas**: el `CHECK` las admite, pero el código solo crea `MFA_LOGIN` y `MFA_ALTA` | DDL |

Disponibilidad por despliegue: apagado por defecto (`incidesec.seguridad.mfa.totp-disponible=false` y `correo-disponible=false`), ver `14_MFA_DISPONIBILIDAD_Y_CORREO.md` §1.

## 0.1 Tablas

| Tabla | Columnas clave | Restricciones relevantes |
|---|---|---|
| `factores_mfa` | `tipo` (`TOTP`/`CORREO`), `secreto_cifrado bytea`, `clave_cifrado_version varchar(80)`, `estado` (`PENDIENTE`/`ACTIVO`/`REVOCADO`), `confirmado_at`, `revocado_at`, `ultimo_uso_at`, `version` | `ck_factores_mfa_secreto`: TOTP exige secreto **y** versión; CORREO exige ambos `NULL`. `ck_factores_mfa_activo_confirmado`: `ACTIVO` exige `confirmado_at`. Índice **único parcial** `ux_factores_mfa_usuario_tipo_vigente (organizacion_id, usuario_id, tipo) WHERE estado IN ('PENDIENTE','ACTIVO')`: como mucho un factor vigente por usuario y tipo |
| `desafios_verificacion` | `finalidad`, `codigo_hash`, `expira_at`, `intentos`, `max_intentos`, `reenvios`, `max_reenvios`, `consumido_at`, `invalidado_at`, `creado_at`. **Sin `enviado_at`** | `ck_desafios_intentos (intentos <= max_intentos)`, `max_intentos` entre 1 y 20, `max_reenvios` entre 0 y 10, `expira_at > creado_at`. Índice parcial `ix_desafios_usuario_pendientes` |
| `codigos_recuperacion_mfa` | `factor_id`, `codigo_hash`, `usado_at`, `revocado_at` | `CHECK` de fechas; **sin** índice único sobre `codigo_hash` |

---

# 1. `Base32.java`

## 1.0 La clase

Javadoc: Base32 RFC 4648 (alfabeto `A–Z2–7`) **sin relleno**, el formato que esperan las aplicaciones autenticadoras. `ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"` (32 símbolos, 5 bits cada uno). Constructor privado (8–9): no instanciable.

## 1.1 `public static String codificar(byte[] datos)` (líneas 11–25)

- **B.** Convierte el secreto TOTP (20 bytes) en el texto que el usuario teclea o que va en el código QR.
- **C.** `datos`: cualquier arreglo; con `null`, `NullPointerException`.
- **D.**
  1. `sb` con capacidad `ceil(n·8/5)`.
  2. Por cada byte: `buffer = (buffer << 8) | (b & 0xff)` (el `& 0xff` evita la extensión de signo de `byte`) y `bits += 8`.
  3. Mientras haya ≥ 5 bits: toma los 5 bits más altos pendientes, `(buffer >> (bits - 5)) & 31`, añade su símbolo y resta 5.
  4. `buffer &= (1 << bits) - 1`: conserva solo los bits no emitidos (como mucho 4), para que el `int` no se desborde.
  5. Al final, si quedan bits, los rellena con ceros por la derecha y emite un último símbolo. **No** añade `=`.
- **G.** 20 bytes = 160 bits producen exactamente 32 caracteres (160/5), sin relleno.
- **E.** `MfaService.inscribirTotp` (línea 300) y `plataforma/PlataformaService` (línea 119).
- **I.** `TotpTest.base32IdaYVueltaYVectoresRfc4648`.

## 1.2 `public static byte[] decodificar(String texto)` (líneas 27–43)

- **D.**
  1. `trim`, quita los `=` y pasa a mayúsculas: acepta minúsculas y relleno.
  2. `salida` de `floor(len·5/8)` bytes.
  3. Por cada carácter: `indexOf`; si no pertenece al alfabeto (incluidos espacios intermedios), `IllegalArgumentException("Base32 no valido")`. Acumula 5 bits y emite un byte cada vez que hay ≥ 8.
  4. Los bits sobrantes del final se descartan.
- **E.** **Sin llamadores en el código de producción**; lo usan `TotpTest`, `MfaFuncionalIT` y `plataforma/PlataformaBdTemporalIT` (para calcular el código TOTP en la prueba).
- **H.** Existe para que las pruebas actúen como una aplicación autenticadora.

---

# 2. `Totp.java`

## 2.0 Constantes

| Constante | Valor | Significado |
|---|---|---|
| `DIGITOS` | 6 | Longitud del código |
| `PASO_SEGUNDOS` | 30 | Duración de un paso (*time step*) |
| `TAM_SECRETO` | 20 | Bytes del secreto (160 bits, el tamaño de salida de SHA-1, que recomienda la RFC 4226) |
| `VENTANA` | 1 | Tolerancia de reloj: pasos −1, 0 y +1 (±30 s) |
| `RNG` | `SecureRandom` | Generador criptográfico |

Javadoc: TOTP RFC 6238 (HMAC-SHA1, 6 dígitos, 30 s) sobre HOTP RFC 4226; **sin estado**: la anti-reutilización vive en la base. Constructor privado (23–24).

## 2.1 `public static byte[] nuevoSecreto()` (líneas 26–30)

20 bytes de `SecureRandom.nextBytes`. Llamadores: `MfaService.inscribirTotp` y `PlataformaService`. Prueba: `TotpTest.secretoDe20BytesAleatoriosYUriOtpauth`.

## 2.2 `public static long paso(Instant t)` (líneas 32–34)

- **D.** `Math.floorDiv(t.getEpochSecond(), 30)`. `floorDiv` redondea hacia −∞, así que también es correcto con instantes anteriores a 1970 (la división entera de Java redondea hacia 0).
- **G.** `1970-01-01T00:01:05Z` (65 s) da el paso 2.

## 2.3 `public static Instant inicioDelPaso(long paso)` (líneas 36–38)

`Instant.ofEpochSecond(paso · 30)`. Es la inversa de `paso` al inicio del intervalo. Se guarda en `factores_mfa.ultimo_uso_at`, por eso `paso(ultimoUsoAt)` recupera exactamente el último paso usado.

## 2.4 `public static String generar(byte[] secreto, long paso, int digitos)` (líneas 41–54)

- **B.** HOTP (RFC 4226 §5.3) con el contador igual al paso.
- **D.**
  1. `Mac.getInstance("HmacSHA1")` y `init(new SecretKeySpec(secreto, "HmacSHA1"))`.
  2. `h = doFinal(contador en 8 bytes big-endian)` (`ByteBuffer.putLong`; el orden por defecto de `ByteBuffer` es *big-endian*).
  3. **Truncado dinámico:** `o = h[19] & 0x0f` (los 4 bits bajos del último byte, desplazamiento de 0 a 15).
  4. `bin` = 31 bits a partir de `h[o]`: `(h[o] & 0x7f) << 24 | ...`. El `0x7f` quita el bit de signo.
  5. `mod = 10^digitos` y `String.format("%0" + digitos + "d", bin % mod)`, con ceros a la izquierda.
  6. `GeneralSecurityException` se convierte en `IllegalStateException` (no debería ocurrir: HmacSHA1 siempre existe en la JVM).
- **G.** El vector de la RFC 6238 (secreto ASCII `12345678901234567890`, T = 59 s, paso 1) da `94287082` con 8 dígitos y `287082` con 6.
- **I.** `TotpTest.vectoresRfc6238Sha1`.

## 2.5 `public static String generar(byte[] secreto, long paso)` (líneas 56–58)

Sobrecarga con 6 dígitos. La usa `verificar`.

## 2.6 `public static long verificar(byte[] secreto, String codigo, Instant ahora, long ultimoPasoUsado)` (líneas 65–74)

- **B.** Comprueba un código en la ventana ±1 sin permitir reutilizar un paso.
- **C.**
  - `codigo`: el texto del usuario. Con `null`, `NullPointerException`; los llamadores ya validaron 6 dígitos.
  - `ultimoPasoUsado`: `−1` si el factor nunca se usó.
- **D.**
  1. `dado = codigo.getBytes(UTF-8)`; `actual = paso(ahora)`; `aceptado = −1`.
  2. Para `d = −1, 0, +1`:
     - `p = actual + d`;
     - `igual = MessageDigest.isEqual(generar(secreto, p).getBytes(), dado)`: comparación en **tiempo constante** (para arreglos de la misma longitud);
     - si `igual && p > ultimoPasoUsado && p > aceptado`, entonces `aceptado = p`.
  3. Devuelve `aceptado` (el **mayor** paso coincidente no usado) o `−1`.
- **H.**
  - Evaluar siempre los tres pasos, sin salida anticipada, evita que el tiempo de respuesta revele qué paso coincidió.
  - `p > ultimoPasoUsado` es la anti-reutilización, pero solo funciona porque el llamador **registra** el paso de forma atómica en la base después (`registrarUsoTotp`). Sin ese registro, dos peticiones simultáneas pasarían las dos.
- **G.** Último paso usado 1000, ahora en el paso 1000 y el código del 1000: `−1` (ya usado). El código del 1001 (reloj del móvil adelantado): `1001`.
- **E.** `MfaService.comprobarTotpORecuperacion` y `confirmarTotp` (con `ultimoPasoUsado = −1`); `PlataformaService` (líneas 135 y 145).
- **I.** `TotpTest.laVentanaAceptaMasMenosUnPasoYNoMas` y `unPasoYaUsadoNoSeAceptaDeNuevoSoloUnoEstrictamenteMayor`; `MfaFuncionalIT.dosPeticionesConcurrentesConElMismoCodigoSoloUnaGana`.

## 2.7 `public static String uri(String correo, byte[] secreto)` (líneas 76–80)

- **D.**
  1. `etiqueta = URLEncoder.encode(correo, UTF-8).replace("+", "%20")`. `URLEncoder` codifica para formularios (el espacio pasa a `+`); en una URI el espacio debe ser `%20`.
  2. Devuelve `otpauth://totp/IncideSec:<etiqueta>?secret=<Base32>&issuer=IncideSec&digits=6&period=30`.
- **B.** El formato *Key URI* que entienden Google Authenticator y similares (el frontend lo pinta como QR).
- **F.** La URI **contiene el secreto**: solo se devuelve una vez (`InscripcionTotpResponse`, con `toString` oculto).
- **G.** `uri("ana@empresa.bo", s)` da `otpauth://totp/IncideSec:ana%40empresa.bo?secret=...`.

---

# 3. `MfaCripto.java`

## 3.0 La clase y sus constantes

`@Component`. Javadoc (líneas 19–24):
- **AES-256-GCM** para el secreto TOTP, con un *nonce* aleatorio de 12 bytes por cifrado, AAD = `factorId:usuarioId` y el formato `nonce || cifrado+tag`;
- **HMAC-SHA256** con `INCIDESEC_MFA_SECRET` para los códigos de correo y de recuperación.

**Por qué HMAC y no BCrypt** (Javadoc): los códigos son aleatorios y de alta entropía, la verificación debe ser barata, y un volcado de la tabla no permite probarlos sin la clave.

| Campo | Línea | Valor o uso |
|---|---|---|
| `VERSION_CLAVE` | 28 | `"v1"` |
| `NONCE` | 29 | 12 bytes (el tamaño recomendado para GCM) |
| `TAG_BITS` | 30 | 128 (etiqueta de autenticación completa) |
| `ALFABETO` | 31 | Base32, para los códigos de recuperación |
| `CODIGOS_RECUPERACION` | 32 | 10 |
| `RNG` | 33 | `SecureRandom` |
| `disp` | 35 | `MfaDisponibilidad`: entrega las claves |
| `versionActual` | 38 | `static volatile String`, inicialmente `"v1"` |

## 3.1 `public MfaCripto(MfaDisponibilidad disp)` (líneas 40–43)

- **D.** Guarda `disp`. Si hay clave TOTP (`disp.claveTotp() != null`), fija `versionActual = versionDe(clave)`.
- **F.** **Modifica un campo estático** desde el constructor de un *bean*. Con un solo contexto de Spring por JVM es correcto. En pruebas que levantan varios contextos con claves distintas en la misma JVM, el último constructor gana (riesgo de interferencia entre pruebas; no se observaron fallos).
- **H.** Estático para que `FactorMfaRepositorio.crearPendiente` (otra clase) lo lea sin inyectar `MfaCripto`.

## 3.2 `static String versionDe(SecretKey clave)` (líneas 45–52)

- **D.** SHA-256 de los bytes de la clave; toma los 6 primeros bytes en hexadecimal (12 caracteres) y devuelve `"v1:" + hex`.
- **B.** Una **huella no reversible** de la clave, guardada con cada factor (`clave_cifrado_version`), para detectar en un arranque posterior que la clave cambió.
- **H.** 48 bits de un hash no permiten recuperar una clave de 256 bits.
- **G.** Dos claves distintas dan versiones distintas (con probabilidad abrumadora); la misma clave, siempre la misma.
- **I.** `MfaCriptoVersionTest.esEstablePorClaveDistintaEntreClavesYNoContieneLaClave`.

## 3.3 `public static String versionActual()` (líneas 55–57)

Devuelve el campo estático. Llamadores: `FactorMfaRepositorio.crearPendiente` y `DiagnosticoClaveTotp` (dos veces).

## 3.4 `public byte[] cifrar(byte[] secreto, UUID factorId, UUID usuarioId)` (líneas 61–63)

Delega en el estático §3.6 con `disp.claveTotp()`. Con TOTP no disponible, la clave es `null` y `Cipher.init` lanza `InvalidKeyException`, convertida en `IllegalStateException`. `MfaService` comprueba antes la disponibilidad. Llamadores: `MfaService.inscribirTotp` y `PlataformaService` (línea 117).

## 3.5 `public byte[] descifrar(byte[] almacenado, UUID factorId, UUID usuarioId)` (líneas 65–67)

Delega en §3.7. Llamadores: `MfaService.comprobarTotpORecuperacion` y `confirmarTotp`; `PlataformaService` (líneas 135 y 145).

## 3.6 `static byte[] cifrar(SecretKey clave, byte[] secreto, UUID factorId, UUID usuarioId)` (líneas 69–84)

- **D.**
  1. `nonce` de 12 bytes aleatorios.
  2. `Cipher.getInstance("AES/GCM/NoPadding")` e `init(ENCRYPT_MODE, clave, GCMParameterSpec(128, nonce))`.
  3. `updateAAD(aad(factorId, usuarioId))`: datos **autenticados pero no cifrados**.
  4. `ct = doFinal(secreto)`: el cifrado (20 bytes) más la etiqueta (16 bytes).
  5. `salida = nonce || ct` (12 + 36 = 48 bytes para un secreto de 20).
- **H.**
  - Un *nonce* aleatorio por cifrado: con GCM, **repetir** un *nonce* con la misma clave rompe la confidencialidad. Con 12 bytes aleatorios, la probabilidad de colisión es despreciable para el volumen de factores de una MYPE.
  - **AAD** = identidad del factor y del usuario: un atacante con acceso de escritura a la base no puede copiar el secreto cifrado de un usuario a otro, porque el descifrado fallaría al no coincidir el AAD.
- **I.** `MfaCriptoTest.cifradoAesGcmIdaYVueltaConNonceDistintoPorCifrado`.

## 3.7 `static byte[] descifrar(SecretKey clave, byte[] almacenado, UUID factorId, UUID usuarioId)` (líneas 87–97)

- **D.**
  1. `null` o longitud ≤ 12: `IllegalStateException("Secreto TOTP ilegible.")`.
  2. `GCMParameterSpec(128, almacenado, 0, 12)`: el *nonce* son los 12 primeros bytes.
  3. `updateAAD` con el mismo AAD.
  4. `doFinal(almacenado, 12, resto)`: descifra y **verifica la etiqueta**. Si el dato, el AAD o la clave no corresponden, `AEADBadTagException` (una `GeneralSecurityException`).
  5. Toda `GeneralSecurityException` se convierte en `IllegalStateException("Secreto TOTP ilegible.")` **sin causa** (no se encadena `e`).
- **F.** El secreto en claro (20 bytes) solo vive en memoria durante la verificación.
- **I.** `MfaCriptoTest.manipulacionAadDistintoOClaveAjenaFallan`.

## 3.8 `private static byte[] aad(UUID factorId, UUID usuarioId)` (líneas 99–101)

`(factorId + ":" + usuarioId).getBytes(UTF-8)`. En `PlataformaService` se llama con el mismo id en las dos posiciones (`a.id(), a.id()`).

## 3.9 `public String hashCodigoCorreo(UUID desafioId, String codigo)` (líneas 106–108)

- **D.** `hmac("c:" + desafioId + ":" + codigo)`.
- **H.** Incluir el `desafioId` **liga** el hash al desafío: el hash de `123456` en un desafío no sirve en otro. El prefijo `c:` separa el dominio de los otros usos del HMAC (`r:` y `x:`).
- **E.** `MfaService.iniciarLogin`, `verificar` (lo calcula **siempre**, exista o no el desafío), `reenviar`, `inscribirCorreo` y `confirmarCorreo`.
- **I.** `MfaDisponibilidadTest.hmacDeCodigosEstaLigadoAlDesafioYALaClave`.

## 3.10 `public String hashRecuperacion(String codigo)` (líneas 110–112)

`hmac("r:" + normalizarRecuperacion(codigo))`. Normalizar antes del hash hace que `abcde-fghij`, `ABCDEFGHIJ` y `ABCDE FGHIJ` den el mismo hash. Prueba: `MfaFuncionalIT.codigoDeRecuperacionEsDeUnSoloUsoYSeAceptaEnMinusculasSinGuion`.

## 3.11 `public String relleno()` (líneas 115–119)

- **B.** Valor para `codigo_hash` (`NOT NULL` y `CHECK` de no vacío) en los desafíos **TOTP**, cuyo código no se guarda (se verifica contra el factor).
- **D.** `hmac("x:" + hex(32 bytes aleatorios))`: 64 caracteres hexadecimales indistinguibles de un hash real.
- **H.** Que todas las filas tengan la misma forma no revela, mirando la tabla, qué desafíos son TOTP.

## 3.12 `private String hmac(String texto)` (líneas 121–129)

`Mac.getInstance("HmacSHA256")`, `init(disp.claveHmac())` y el resultado en hexadecimal (64 caracteres). Sin clave (MFA apagado): `IllegalStateException`. Se crea un `Mac` por llamada (`Mac` no es seguro entre hilos).

## 3.13 `public static String codigoCorreo()` (líneas 133–135)

`String.format("%06d", RNG.nextInt(1_000_000))`: de `000000` a `999999`, uniforme. Prueba: `MfaCriptoTest.codigoDeCorreoDeSeisDigitos`.

## 3.14 `public static List<String> generarCodigosRecuperacion()` (líneas 138–149)

- **D.** 10 códigos; cada uno, 10 símbolos Base32 aleatorios con un guion tras el quinto: `XXXXX-XXXXX`. 10 × 5 bits = **50 bits** de entropía por código.
- **F.** Lista mutable (`ArrayList`). **No** se garantiza la unicidad dentro del lote; la probabilidad de repetición es de unos 10⁻¹⁴ (45 pares entre 2⁵⁰ valores).
- **I.** `MfaCriptoTest.codigosDeRecuperacionSonDiezUnicosConFormatoYNormalizacion`.

## 3.15 `public static String normalizarRecuperacion(String codigo)` (líneas 151–153)

Quita guiones y espacios y pasa a mayúsculas (`Locale.ROOT`).

## 3.16 `public static boolean esCodigoNumerico(String codigo)` (líneas 155–157)

- **D.** Longitud exactamente 6 **y** todos los caracteres entre `'0'` y `'9'`.
- **B.** Distingue un código TOTP o de correo de uno de recuperación.
- **H.** Se compara con los caracteres ASCII y no con `Character.isDigit`, que aceptaría dígitos de otros alfabetos (por ejemplo `٣`).

## 3.17 Defensa de `MfaCripto`

- *«Si roban la base, ¿pueden entrar?»* Los secretos TOTP están cifrados con una clave que solo existe en la variable de entorno `INCIDESEC_MFA_TOTP_KEY`. Los códigos de correo y de recuperación solo se guardan como HMAC con otra clave, `INCIDESEC_MFA_SECRET`. Sin esas claves no se descifra ni se prueban los códigos.
- *«¿Y si cambia la clave?»* Los factores antiguos dejan de verificarse. `DiagnosticoClaveTotp` lo detecta al arrancar gracias a `clave_cifrado_version` (`14_MFA_DISPONIBILIDAD_Y_CORREO.md` §4).

---

# 4. `Desafio.java`

## 4.0 El record

```java
public record Desafio(UUID id, UUID organizacionId, UUID usuarioId, UUID factorId, String finalidad, String codigoHash,
        Instant creadoAt, Instant expiraAt, int intentos, int maxIntentos, int reenvios, int maxReenvios,
        Instant consumidoAt, Instant invalidadoAt)
```

Javadoc: es la fila de `desafios_verificacion`; solo guarda el HMAC del código, nunca el código. Como V36 no tiene `enviado_at`, el último envío se deriva como `expiraAt − vigencia`.

- **Constantes:** `MFA_LOGIN` y `MFA_ALTA`, las únicas finalidades que crea el código.
- **Métodos implícitos:** constructor canónico, 14 accesores, `equals` y `hashCode`.
  - **Matiz de `equals`:** los records comparan los componentes con `equals`, y los `Instant` correctamente; ningún llamador compara desafíos.

## 4.1 `public boolean activo(Instant ahora)` (líneas 17–19)

- **D.** `consumidoAt == null && invalidadoAt == null && expiraAt.isAfter(ahora)`.
- **E.** **Sin llamadores en producción** (búsqueda `grep "\.activo(" ` en `mfa/`: solo `FactorMfa::activo`). `JdbcDesafioRepositorio` repite la misma condición en SQL, que es donde importa (de forma atómica). Es una utilidad sin uso (O-5.12).

## 4.2 `public String toString()` (líneas 21–24)

Solo `id`, `organizacionId`, `finalidad` e `intentos`. **Excluye** `codigoHash`, `usuarioId` y las fechas. Si un desafío se registrara en el log por error, no filtraría el hash.

---

# 5. `DesafioRepositorio.java` (interfaz)

Javadoc: las operaciones de estado son **atómicas** (una sentencia condicional), para que peticiones concurrentes no puedan reutilizar un código ni superar el máximo de intentos. Única implementación: `JdbcDesafioRepositorio`. La interfaz existe para poder sustituirla en las pruebas unitarias.

| Método abstracto | Contrato (Javadoc) |
|---|---|
| `void crear(Desafio d)` | Inserta |
| `Optional<Desafio> buscar(UUID id)` | Por id, **sin filtro de organización**: el llamador debe comprobarla |
| `void invalidarPendientes(UUID org, UUID usuario, String finalidad, Instant ahora)` | Un desafío nuevo anula los anteriores de la misma finalidad |
| `void invalidarTodos(UUID org, UUID usuario, Instant ahora)` | Revocación o restablecimiento |
| `void invalidar(UUID id, Instant ahora)` | Uno concreto |
| `int registrarIntento(UUID id, Instant ahora)` | Cuenta un intento **solo** si el desafío sigue vivo y quedan intentos; devuelve el total o `−1` |
| `boolean consumir(UUID id, Instant ahora)` | `true` para **una sola** llamada, aunque haya concurrencia |
| `boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, Instant enviadoAntesDe, Duration vigencia)` | Reenvío: nuevo hash y nueva caducidad si sigue vivo, quedan reenvíos y el último envío es anterior a `enviadoAntesDe`. Los intentos **no** se reinician y un desafío vencido no revive |

Sus implementaciones se explican en §6.

---

# 6. `JdbcDesafioRepositorio.java`

## 6.0 La clase

`@Repository`, sin entidad JPA (JDBC directo sobre `desafios_verificacion`). Constructor (19–21): guarda `JdbcTemplate`.

**Transacciones.** No tiene `@Transactional`. Cada sentencia se confirma sola (*autocommit*), **salvo** que el llamador esté dentro de una transacción de Spring: `MfaService` agrupa algunas con `tx.executeWithoutResult` y `UsuarioAdminService.restablecerMfa` es `@Transactional`.

## 6.1 `static Timestamp ts(Instant i)` (líneas 23–25)

`null` → `null`; si no, `Timestamp.from(i)`. Visibilidad de paquete: también lo importa `FactorMfaRepositorio`.

## 6.2 `static Instant inst(Timestamp t)` (líneas 27–29)

La conversión inversa, con la misma tolerancia a `null`. La usan los dos repositorios MFA.

**Precisión:** `TIMESTAMPTZ` guarda microsegundos y `Timestamp` admite nanosegundos. Los `Instant` del reloj de Java pueden traer más precisión de la que la columna conserva. `registrarUsoTotp` compara `ultimo_uso_at < inicioPaso` con valores **enteros en segundos** (inicios de paso), así que no le afecta.

## 6.3 `crear(Desafio d)` (líneas 31–39)

- **D.** `INSERT INTO desafios_verificacion (id, organizacion_id, usuario_id, factor_id, finalidad, codigo_hash, expira_at, intentos, max_intentos, reenvios, max_reenvios, creado_at) VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, 0, ?, ?)`.
- **F.** `intentos` y `reenvios` siempre 0, aunque el `Desafio` traiga otros valores. `consumido_at` e `invalidado_at`, `NULL`.
- **Límite.** Si `maxIntentos` (de `incidesec.mfa.max-intentos`) estuviera fuera de 1–20, o `maxReenvios` fuera de 0–10, el `CHECK` lo rechazaría y daría 409 `CONFLICTO` sin log (O-5.1). Las propiedades no se validan (H-21 cubre las del login; las de MFA tampoco tienen validación en `SeguridadProperties.Mfa`).

## 6.4 `buscar(UUID id)` (líneas 41–52)

`SELECT` de las 14 columnas `WHERE id = ?` y `RowMapper` al record. **Sin `organizacion_id`.** El id es un UUID aleatorio (122 bits) que solo conoce quien inició el desafío. Además, `MfaService.confirmarCorreo` comprueba la organización y el usuario después.

## 6.5 `invalidarPendientes(UUID organizacionId, UUID usuarioId, String finalidad, Instant ahora)` (líneas 54–60)

`UPDATE ... SET invalidado_at = ? WHERE organizacion_id = ? AND usuario_id = ? AND finalidad = ? AND consumido_at IS NULL AND invalidado_at IS NULL`. Invalida también los ya vencidos que sigan abiertos (es inofensivo).

## 6.6 `invalidarTodos(UUID organizacionId, UUID usuarioId, Instant ahora)` (líneas 62–68)

Igual que §6.5, sin el filtro de finalidad. Llamadores: `MfaService.revocar` y `UsuarioAdminService.restablecerMfa`.

## 6.7 `invalidar(UUID id, Instant ahora)` (líneas 70–74)

`UPDATE ... SET invalidado_at = ? WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL`. Idempotente: una segunda llamada no cambia nada.

## 6.8 `registrarIntento(UUID id, Instant ahora)` (líneas 76–84)

- **D.**
  ```sql
  UPDATE desafios_verificacion SET intentos = intentos + 1
   WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ? AND intentos < max_intentos
  RETURNING intentos
  ```
  Se ejecuta con `queryForList` (porque `RETURNING` devuelve filas). Lista vacía: `−1`; si no, el nuevo valor.
- **H.** La condición y el incremento van en **una** sentencia: PostgreSQL bloquea la fila durante el `UPDATE`, así que dos peticiones simultáneas no pueden pasar las dos el último intento. La condición `intentos < max_intentos` respeta también el `CHECK (intentos <= max_intentos)`.
- **G.** Con `max_intentos = 5`: los intentos 1 a 5 devuelven 1…5; el sexto devuelve `−1`.
- **I.** `MfaFuncionalIT.intentosLimitadosPorDesafio` y `repositorioDeDesafiosFuncionaSobreV36`; `MailpitRealIT.intentosIncorrectosAgotanElDesafioYDespuesNiElCodigoCorrectoSirve`.

## 6.9 `consumir(UUID id, Instant ahora)` (líneas 86–92)

`UPDATE ... SET consumido_at = ? WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ?` y `== 1`. Si dos peticiones llegan a la vez, la segunda espera el bloqueo de fila, vuelve a evaluar el `WHERE` (comportamiento de `READ COMMITTED` en un `UPDATE`), ya no lo cumple y devuelve `false`. Prueba: `MfaFuncionalIT.dosPeticionesConcurrentesConElMismoCodigoSoloUnaGana`.

## 6.10 `reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, Instant enviadoAntesDe, Duration vigencia)` (líneas 94–103)

- **D.**
  ```sql
  UPDATE desafios_verificacion SET codigo_hash = ?, expira_at = ?, reenvios = reenvios + 1
   WHERE id = ? AND consumido_at IS NULL AND invalidado_at IS NULL AND expira_at > ?
     AND reenvios < max_reenvios AND expira_at <= ?
  ```
  El último parámetro es `enviadoAntesDe + vigencia`.
- **Derivación del intervalo.** Último envío = `expira_at − vigencia`. «El último envío fue antes de `enviadoAntesDe`» equivale a `expira_at − vigencia <= enviadoAntesDe`, es decir `expira_at <= enviadoAntesDe + vigencia`. `MfaService.reenviar` pasa `enviadoAntesDe = ahora − intervaloReenvio`.
- **G.** Con una vigencia de 10 min y un intervalo de 30 s: un código enviado hace 10 s tiene `expira_at = ahora + 9 min 50 s`, mayor que `ahora − 30 s + 10 min = ahora + 9 min 30 s`, así que el reenvío se rechaza. A los 31 s, se acepta.
- **H.** Prescindir de una columna `enviado_at` evitó una migración; el coste es que la regla depende de que la vigencia no cambie entre el envío y el reenvío.
- **I.** `MailpitRealIT.codigoVencidoSeRechazaYElReenvioControladoEmiteOtroCorreo`.

---

# 7. `FactorMfa.java`

## 7.0 El record

```java
public record FactorMfa(UUID id, UUID organizacionId, UUID usuarioId, String tipo, byte[] secretoCifrado, String claveVersion,
        String estado, Instant creadoAt, Instant confirmadoAt, Instant revocadoAt, Instant ultimoUsoAt)
```

- Constantes: `TOTP`, `CORREO`, `PENDIENTE`, `ACTIVO` y `REVOCADO`.
- **Métodos implícitos:** constructor canónico, 11 accesores, `equals` y `hashCode`.
  - **Matiz:** el componente `byte[] secretoCifrado` hace que `equals` y `hashCode` comparen el **arreglo por referencia**, no por contenido. Ningún código compara factores con `equals`: sin efecto.
  - El accesor `secretoCifrado()` devuelve el **mismo** arreglo (sin copia): quien lo recibe podría modificarlo. Solo lo leen `MfaCripto.descifrar` y `PlataformaService`.

## 7.1 `public boolean activo()` (líneas 16–18)

`ACTIVO.equals(estado)`. Se usa como referencia a método (`FactorMfa::activo`) en `MfaService` (líneas 110, 151, 198, 425 y 449).

## 7.2 `public String toString()` (líneas 21–23)

`FactorMfa[id=..., tipo=..., estado=..., secreto=***]`. Prueba: `web/FugasDeSecretosTest.toStringDeLosDtoMfaOcultaSecretosCodigosYUri` (cubre los DTO; POR_VERIFICAR si también cubre este record).

---

# 8. `FactorMfaRepositorio.java`

## 8.0 La clase

`@Repository`, JDBC sobre `factores_mfa` y `codigos_recuperacion_mfa`. Javadoc: **toda** consulta lleva la organización y el usuario; un factor ajeno «simplemente no existe»; el índice único parcial garantiza un solo factor vigente por usuario y tipo.

| Elemento | Líneas | Explicación |
|---|---|---|
| `COLS` | 23–24 | Lista fija de 11 columnas |
| `MAPPER` | 26–30 | `RowMapper<FactorMfa>` en una lambda (`lambda$static$0` en `javap`). Convierte las fechas con `inst` |
| Constructor | 34–36 | Guarda `JdbcTemplate` |

## 8.1 Consultas

| Método | Líneas | SQL (resumen) | Llamadores |
|---|---|---|---|
| `Optional<FactorMfa> buscar(UUID org, UUID usuario, UUID id)` | 38–41 | `SELECT COLS FROM factores_mfa WHERE organizacion_id = ? AND usuario_id = ? AND id = ?` y `findFirst` | `MfaService.verificar`, `reenviar`, `confirmarTotp`, `confirmarCorreo` y `revocar` |
| `List<FactorMfa> vigentes(UUID org, UUID usuario)` | 44–47 | `... AND estado <> 'REVOCADO' ORDER BY creado_at` | `factorUsable`, `iniciarLogin`, `estado` y `revocar` |
| `Optional<FactorMfa> vigentePorTipo(UUID org, UUID usuario, String tipo)` | 49–52 | `... AND tipo = ? AND estado <> 'REVOCADO'` | `crearPendiente`, `regenerarCodigos` y `revocar` |
| `int contarActivosPorTipo(UUID org, String tipo)` | 119–121 | `SELECT count(*) ... WHERE organizacion_id = ? AND tipo = ? AND estado = 'ACTIVO'` | `PoliticaAutenticacionService` (líneas 131–132: no se puede retirar un método con factores activos, `08_POLITICA_AUTENTICACION.md`) |
| `int contarCodigosDisponibles(UUID org, UUID usuario)` | 123–126 | `SELECT count(*) FROM codigos_recuperacion_mfa WHERE ... AND usado_at IS NULL AND revocado_at IS NULL` | `MfaService.estado` |

## 8.2 Transiciones de estado (todas con `version = version + 1`, salvo `registrarUsoTotp`)

| Método | Líneas | Transición y condición atómica | Devuelve |
|---|---|---|---|
| `revocarPendientes(UUID org, UUID usuario, String tipo, Instant ahora)` | 55–58 | `PENDIENTE → REVOCADO` del tipo. Libera el índice único para inscribir otro | Filas |
| `crearPendiente(UUID id, UUID org, UUID usuario, String tipo, byte[] secretoCifrado, Instant ahora)` | 60–64 | `INSERT ... estado 'PENDIENTE'`; `clave_cifrado_version = versionActual()` **solo** si hay secreto (CORREO: `NULL`), tal como exige `ck_factores_mfa_secreto` | — (un duplicado vigente lanza `DuplicateKeyException`) |
| `activar(UUID org, UUID usuario, UUID id, Instant ahora)` | 67–70 | `PENDIENTE → ACTIVO` con `confirmado_at`; `WHERE estado = 'PENDIENTE'` | `true` para una sola llamada |
| `revocar(UUID org, UUID usuario, UUID id, Instant ahora)` | 72–75 | Cualquiera no revocado → `REVOCADO` | `true` si cambió |
| `revocarTodos(UUID org, UUID usuario, Instant ahora)` | 77–80 | Todos los no revocados → `REVOCADO` | Cuántos |

## 8.3 `public boolean registrarUsoTotp(UUID org, UUID usuario, UUID id, Instant inicioPaso)` (líneas 86–90)

- **D.** `UPDATE factores_mfa SET ultimo_uso_at = ? WHERE organizacion_id = ? AND usuario_id = ? AND id = ? AND estado <> 'REVOCADO' AND (ultimo_uso_at IS NULL OR ultimo_uso_at < ?)` y `== 1`.
- **B.** Es **la** anti-reutilización TOTP, atómica: de dos peticiones con el mismo código, solo la primera actualiza; la segunda ya no cumple `ultimo_uso_at < inicioPaso` y recibe `false`.
- **F.** No incrementa `version`.
- **Matiz.** Rechaza también un paso **anterior** al último usado: si el usuario usó el paso +1 (reloj adelantado), el paso 0 posterior ya no vale. Es deliberado: el contador solo avanza.
- **I.** `MfaFuncionalIT.loginConTotpNoEmiteSesionAntesYSiDespuesYElMismoCodigoNoSeReutiliza` y `dosPeticionesConcurrentesConElMismoCodigoSoloUnaGana`.

## 8.4 `public void reemplazarCodigos(UUID org, UUID usuario, UUID factorId, List<String> hashes, Instant ahora)` (líneas 98–105)

- **D.**
  1. `SELECT id FROM factores_mfa WHERE ... AND id = ? FOR UPDATE`: bloquea la fila del factor. El resultado se descarta (lambda `(rs, n) -> 1`); solo interesa el bloqueo.
  2. `revocarCodigos(org, usuario, ahora)`: revoca los vigentes.
  3. Un `INSERT INTO codigos_recuperacion_mfa` por cada hash.
- **Precondición (Javadoc):** debe llamarse **dentro de una transacción**. Sin ella, el bloqueo se liberaría al terminar la primera sentencia. Los dos llamadores (`MfaService.confirmarTotp` y `regenerarCodigos`) usan `tx.executeWithoutResult`.
- **H.** Sin el bloqueo, dos regeneraciones simultáneas podrían revocar cada una los códigos viejos y dejar **dos** juegos vigentes.
- **I.** `MfaFuncionalIT.dosRegeneracionesSimultaneasDeCodigosDejanExactamenteUnJuegoVigente`.

## 8.5 `public int revocarCodigos(UUID org, UUID usuario, Instant ahora)` (líneas 107–110)

`UPDATE codigos_recuperacion_mfa SET revocado_at = ? WHERE ... AND usado_at IS NULL AND revocado_at IS NULL`. Llamadores: `reemplazarCodigos`, `MfaService.revocar` (al revocar el TOTP) y `UsuarioAdminService.restablecerMfa`.

## 8.6 `public boolean consumirCodigo(UUID org, UUID usuario, String hash, Instant ahora)` (líneas 113–116)

- **D.** `UPDATE ... SET usado_at = ? WHERE organizacion_id = ? AND usuario_id = ? AND codigo_hash = ? AND usado_at IS NULL AND revocado_at IS NULL` y `== 1`.
- **F.** Un solo uso, atómico. Al no haber índice único sobre `codigo_hash`, dos códigos iguales del mismo usuario (probabilidad de unos 10⁻¹⁴) se consumirían juntos y la llamada devolvería `false`. Riesgo despreciable.
- **Rendimiento.** El índice `ix_recuperacion_mfa_usuario (organizacion_id, usuario_id, usado_at)` localiza los pocos códigos del usuario; el `codigo_hash` se filtra sobre ellos.

## 8.7 Defensa de la persistencia MFA

- *«¿Qué impide usar dos veces un código?»* Una sentencia `UPDATE` condicional por cada uso (`consumir`, `registrarUsoTotp`, `consumirCodigo`): PostgreSQL serializa las escrituras sobre la misma fila y solo una cumple la condición.
- *«¿Por qué JDBC y no JPA?»* Las transiciones son sentencias condicionales cuyo número de filas afectadas **es** la respuesta. Con JPA habría que leer, comparar y escribir (tres pasos con una carrera en medio) o usar bloqueos explícitos.

---

# 9. Observaciones de este documento

| Id | Observación | Evidencia | Tipo |
|---|---|---|---|
| O-5.11 | El TOTP del **administrador de plataforma** también usa `MfaCripto` (`PlataformaService.java:117, 135, 145`), pero guarda el secreto en otra tabla (`administradores_plataforma.totp_secreto_cifrado`, en Base64; `PlataformaRepositorio.java:102–103`) y **sin** huella de versión. `DiagnosticoClaveTotp` solo revisa `factores_mfa`: un cambio de `INCIDESEC_MFA_TOTP_KEY` dejaría sin acceso al superadministrador sin aviso al arrancar | Código citado | Operación y seguridad (confirmada en el código; efecto no reproducido) |
| O-5.12 | `Desafio.activo(Instant)` sin llamadores en producción | `grep` | Código sin uso (se suma a H-23) |
| O-5.13 | `MfaCripto.versionActual` es estático y mutable, fijado por el constructor del *bean* | `MfaCripto.java:38–43` | Diseño (riesgo solo en pruebas con varios contextos) |
