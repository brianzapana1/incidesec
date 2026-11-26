# 05_EVIDENCIAS — `EvidenciaValidador`

> Código: `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaValidador.java` (97 líneas). Verificado el 2026-11-25 en `main` (`2709d22`) y con `javap -p` (clases del 2026-11-17, fuente del 2026-11-09).
>
> Plantilla A–J como en `01_ENTIDAD_Y_REPOSITORIO.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.evidencias.servicio`.
- **Por qué esa carpeta:** son reglas de negocio puras (sin Spring, sin base, sin disco): una clase `final` de métodos estáticos, fácil de probar sin contexto.
- **Problema que resuelve:** decidir si un archivo subido es una evidencia aceptable **mirando su contenido**, no el `Content-Type` ni la extensión que declara el cliente (ambos falsificables), y producir un nombre seguro para mostrar y para el adjunto.
- **Quién lo llama:** `EvidenciaService.registrar` (`nombreSeguro` línea 74, `analizar` línea 75), `EvidenciaService.descargar` (`MAX_BYTES`, línea 106), `EvidenciaController.registrar` (`MAX_BYTES`, líneas 53 y 55), y `EvidenciaValidadorTest`.
- **A quién llama:** solo a `ApiException`, `HttpStatus` y a la biblioteca estándar de Java.
- **Entradas y salidas:** `byte[]` y nombre → `Tipo(mime)` o `ApiException` (400, 413 o 415); nombre → nombre saneado.
- **Resultado observable:** `400 ARCHIVO_INVALIDO` (vacío), `413 ARCHIVO_DEMASIADO_GRANDE`, `415 TIPO_NO_PERMITIDO`.
- **Controles de seguridad:** lista **blanca** de formatos (PDF, PNG, JPEG, WebP, pcap/pcapng y texto UTF-8 de extensión conocida); rechaza ejecutables, scripts, SVG/HTML, comprimidos y cualquier otro; el texto debe ser UTF-8 válido sin NUL. **No** modifica el archivo.

### 0.2 Imports, constantes y miembros (líneas 1–32)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `java.nio.ByteBuffer` | Envoltorio de un `byte[]` que acepta el decodificador de texto |
| 4–5 | `CharacterCodingException`, `CodingErrorAction` | Error de codificación y la orden «informar» (no reemplazar) |
| 6 | `StandardCharsets` | `UTF_8` |
| 7–8 | `Locale`, `Map` | `Locale.ROOT` para minúsculas independientes de idioma; mapa de extensiones |
| 10, 12 | `HttpStatus`, `ApiException` | Errores de negocio con código HTTP |
| 14–20 | Javadoc | Clasifica «por su CONTENIDO (firmas)»; la extensión solo decide el subtipo de texto; «el tipo detectado es informativo» (se entrega siempre como `application/octet-stream`) |
| 21 | `public final class EvidenciaValidador` | `final`: no se hereda |
| 23 | `public static final long MAX_BYTES = 10L * 1024 * 1024` | Tope funcional: **10 485 760 bytes**. `10L` evita el desbordamiento de `int` |
| 25–26 | `public record Tipo(String mime)` | Resultado de `analizar`: solo el tipo MIME detectado |
| 28–29 | `Map<String,String> TEXTO = Map.of(...)` | `txt`→`text/plain`, `log`→`text/plain`, `csv`→`text/csv`, `json`→`application/json`, `eml`→`message/rfc822` |
| 31–32 | `private EvidenciaValidador()` | Constructor privado: clase de utilidades, no se instancia |

### 0.3 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **Firma de archivo (*magic bytes*)** | Los primeros bytes que delatan qué es un archivo | Secuencia fija al inicio: `%PDF-`, `89 50 4E 47 0D 0A 1A 0A` (PNG), `FF D8 FF` (JPEG), `RIFF…WEBP`, cabecera pcap | Se compara con el contenido real, no con el nombre |
| **Lista blanca** | Solo se acepta lo que se permite expresamente | Todo lo no reconocido se rechaza | Siete familias de formato; el resto → 415 |
| **UTF-8 válido** | Texto bien codificado | Secuencias de bytes que forman caracteres Unicode legales | Un decodificador estricto (`CodingErrorAction.REPORT`) |
| **pcap / pcapng** | Captura de tráfico de red | Formatos de `tcpdump`/Wireshark; el primer entero (*magic number*) identifica el orden de bytes y la resolución | `A1B2C3D4`, `D4C3B2A1`, `A1B23C4D`, `4D3CB2A1` (pcap) y `0A0D0D0A` (pcapng) |
| **Punto de código Unicode** | Un carácter real, tal como lo ve una persona | Entero Unicode; un emoji ocupa dos `char` (par sustituto) en Java | `nombreSeguro` recorta por puntos de código |
| **Caracteres de control / formato** | Caracteres invisibles que cambian lo que se ve | Categorías Unicode `Cc`, `Cf` (p. ej. U+202E, inversión de texto), separadores de línea y párrafo | Se eliminan del nombre |

## 1. `private EvidenciaValidador()` (líneas 31–32)

- **A.** Constructor privado, vacío.
- **B.** Impedir `new EvidenciaValidador()`.
- **C.** Ninguna. **D.** Vacío. **E.** Nadie. **F.** Nada.
- **G.** No aplica. **H.** Clase solo de funciones estáticas. **I.** Ninguna (trivial).
- **J.** Trivial.

## 2. `public static Tipo analizar(byte[] b, String nombre)` (líneas 34–49)

- **A.** Devuelve `Tipo` o lanza `ApiException`.
- **B.** Clasificar y validar el archivo.
- **C.** `b`: bytes completos (ya cargados en memoria); `nombre`: nombre original del cliente (solo para texto).
- **D.** Se evalúa en este orden (el primero que coincide decide):
  1. Línea 35: `b == null || b.length == 0` → `400 ARCHIVO_INVALIDO` «El archivo esta vacio.».
  2. Líneas 36–37: `b.length > MAX_BYTES` → `413 ARCHIVO_DEMASIADO_GRANDE` «La evidencia supera el tamano maximo permitido (10 MB).» (`MAX_BYTES / (1024 * 1024)` = 10). Exactamente 10 MB es válido.
  3. Línea 38: empieza con `%PDF-` → `application/pdf`.
  4. Líneas 39–41: `b.length >= 8`, `b[0] & 0xFF == 0x89`, `empieza(b, 1, "PNG")`, y `b[4..7] = 0D 0A 1A 0A` → `image/png`. (`& 0xFF` convierte el `byte` con signo a un valor 0–255.)
  5. Línea 42: `b.length >= 3` y `FF D8 FF` → `image/jpeg`.
  6. Línea 43: `b.length >= 12`, `empieza(b, "RIFF")` y `empieza(b, 8, "WEBP")` → `image/webp`.
  7. Línea 44: `esPcap(b)` → `application/vnd.tcpdump.pcap` (también para pcapng).
  8. Líneas 45–46: `mimeTexto = TEXTO.get(extension(nombre))`; si no es `null` **y** `esTextoUtf8(b)` → ese MIME.
  9. Líneas 47–48: cualquier otro caso → `415 TIPO_NO_PERMITIDO` «Formato no permitido. Use PDF, PNG, JPG, WebP, pcap o texto (txt, log, csv, json, eml).».
- **E.** Lo llama `EvidenciaService.registrar` y `EvidenciaValidadorTest`. Llama a `empieza`, `esPcap`, `extension` y `esTextoUtf8`.
- **F.** `Tipo` (el servicio guarda `tipo.mime()` en `evidencias.mime`) o excepción. No escribe nada.
- **G.** `b = "%PDF-1.7 …"`, nombre `x.bin` → `application/pdf`. `b = MZ…`, nombre `malware.exe` → 415. `b = {'a',0,'b'}`, `binario.txt` → 415 (NUL).
- **H.** El contenido manda: renombrar `.exe` a `.pdf` no engaña; un SVG como `logo.png` se rechaza porque no es PNG ni tiene extensión de texto.
- **I.** `EvidenciaValidadorTest.clasificaPorContenido`, `rechazaEjecutablesScriptsYContenidoQueMiente`, `validaVacioYTamano`; `EvidenciasIT.rechazaTiposNoPermitidosVaciosYDemasiadoGrandesSinDejarArchivos` y `aceptaExactamente10MBYRechazaUnByteMasYLosExcesosDelContenedor`.
- **J.** «¿Esto detecta malware?» No: solo la forma del contenedor. Un PDF malicioso es un PDF aceptado; por eso la descarga es siempre `application/octet-stream` con CSP `sandbox` (`05_CONTROLADOR_Y_DTOS.md` §5) y el nombre no se alinea con el tipo (H-EVI-03).

## 3. `public static String nombreSeguro(String original)` (líneas 51–63)

- **A.** Devuelve un nombre apto para mostrar y para `Content-Disposition`.
- **B.** Quitar rutas, caracteres de control/formato y caracteres problemáticos; acotar a 255 puntos de código.
- **C.** Nombre del cliente (`MultipartFile.getOriginalFilename()`), posiblemente `null`.
- **D.**
  1. Línea 53: `null` → `""`.
  2. Línea 54: se queda con lo que sigue a la **última** `/` o `\` (`substring(max(lastIndexOf('/'), lastIndexOf('\\')) + 1)`); si no hay, `-1 + 1 = 0` (todo el texto).
  3. Líneas 55–58: recorre los **puntos de código** y descarta: control ISO (`isISOControl`), tipo `FORMAT`, `LINE_SEPARATOR`, `PARAGRAPH_SEPARATOR` y los caracteres `" < > : | ? *`.
  4. Línea 59: `trim()` del resultado.
  5. Línea 60: si queda vacío, `.` o `..` → `"evidencia"`.
  6. Línea 62: si tiene más de 255 puntos de código, `substring(0, offsetByCodePoints(0, 255))`; si no, lo devuelve.
- **E.** `EvidenciaService.registrar` (línea 74), `extension` (línea 66) y `EvidenciaValidadorTest`. Llama a la API de `String`/`Character`.
- **F.** Nunca `null`; nunca vacío; ≤ 255 puntos de código.
- **G.** `"../../etc/passwd.pdf"` → `passwd.pdf`; `"C:\Users\a\x.pdf"` → `x.pdf`; `"Acme\u202Eevil.txt"` → `Acmeevil.txt`; `null` → `evidencia`.
- **H.** Cortar por puntos de código (no por `char`) evita partir un par sustituto: texto inválido para PostgreSQL (comentario de la línea 61). El nombre **no** define la ruta de almacenamiento (`EvidenciaAlmacen` usa un UUID).
- **I.** `EvidenciaValidadorTest.nombreSeguroQuitaRutasControlYCaracteresPeligrosos` (7 aserciones; incluye `"x".repeat(400)` y un recorte con emoji); `EvidenciasIT.elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento` y `elNombreConCaracteresEspecialesSeEntregaCodificadoEnContentDisposition`.
- **J.** «¿Se quita la extensión peligrosa?» No: el nombre conserva su extensión (`.bat`, `.exe`). Solo se limpia el texto (H-EVI-03). Tampoco se normalizan nombres reservados de Windows (`CON`, `NUL`): POR_VERIFICAR su efecto al guardar el adjunto en el cliente.

## 4. `static String extension(String nombre)` (líneas 65–69)

- **A.** Método de paquete.
- **B.** Obtener la extensión en minúsculas.
- **C.** Nombre del cliente.
- **D.** `n = nombreSeguro(nombre)`; `i = n.lastIndexOf('.')`; si `i < 0` → `""`; si no, `n.substring(i + 1).toLowerCase(Locale.ROOT)`.
- **E.** Solo `analizar` (línea 45).
- **F.** Extensión sin punto o `""`.
- **G.** `"auth.LOG"` → `log`. `"archivo"` → `""` (no está en `TEXTO`).
- **H.** `Locale.ROOT` evita el problema de la «i» turca; pasa por `nombreSeguro` para no depender de una ruta.
- **I.** Indirecta: `EvidenciaValidadorTest.clasificaPorContenido` (`auth.LOG`, `t.csv`, `m.eml`).
- **J.** «¿Qué pasa con `.tar.gz`?» La extensión es `gz`; no está en la lista blanca; y su contenido no es texto.

## 5. `private static boolean empieza(byte[] b, String s)` (líneas 71–73)

- **A.** Atajo.
- **B.** Comprobar un prefijo desde la posición 0.
- **C.** Bytes y texto ASCII.
- **D.** `return empieza(b, 0, s)`.
- **E.** `analizar` (PDF, RIFF). Llama a la sobrecarga §6.
- **F.** `boolean`. **G.** `empieza(b, "%PDF-")`. **H.** Evita repetir el `0`. **I.** Indirecta (`clasificaPorContenido`). **J.** Trivial.

## 6. `private static boolean empieza(byte[] b, int desde, String s)` (líneas 75–79)

- **A.** Sobrecarga con posición.
- **B.** Comprobar que `b` contiene `s` a partir de `desde`.
- **C.** `desde` es un desplazamiento en bytes; `s` se compara carácter a carácter como `(byte) s.charAt(k)`.
- **D.** (1) Si `b.length < desde + s.length()` → `false` (evita salirse del arreglo). (2) Para `k` de 0 a `s.length()-1`: si `b[desde + k] != (byte) s.charAt(k)` → `false`. (3) `true`.
- **E.** `analizar` (PNG con `desde=1`, WebP con `desde=8`) y la sobrecarga §5.
- **F.** `boolean`.
- **G.** `empieza(b, 8, "WEBP")`.
- **H.** Solo sirve para ASCII (conversión `(byte)`); suficiente para las firmas usadas.
- **I.** Indirecta: PNG en `clasificaPorContenido`; WebP **no** tiene prueba positiva (H-EVI-13).
- **J.** «¿Por qué se comprueba la longitud primero?» Para no lanzar `ArrayIndexOutOfBoundsException` con archivos cortos.

## 7. `private static boolean esPcap(byte[] b)` (líneas 81–85)

- **A.** `boolean`.
- **B.** Reconocer capturas pcap y pcapng.
- **C.** Bytes.
- **D.** (1) `b.length < 24` → `false` (cabecera global pcap = 24 bytes). (2) `m` = primeros 4 bytes como entero big-endian. (3) `true` si `m` es `0xA1B2C3D4`, `0xD4C3B2A1`, `0xA1B23C4D`, `0x4D3CB2A1` o `0x0A0D0D0A`.
- **E.** `analizar` (línea 44).
- **F.** `boolean`.
- **G.** Cabecera de 24 bytes que comienza con `D4 C3 B2 A1` → `true`.
- **H.** Los cinco números mágicos cubren pcap (microsegundos y nanosegundos, ambos órdenes de bytes) y pcapng (bloque de sección). Un pcapng de menos de 24 bytes no se acepta.
- **I.** `EvidenciaValidadorTest.clasificaPorContenido` (solo `D4C3B2A1`). Los otros cuatro números **no** tienen prueba (H-EVI-13).
- **J.** «¿Por qué 24?» Es el tamaño de la cabecera global de pcap; menos de eso no puede ser una captura.

## 8. `private static boolean esTextoUtf8(byte[] b)` (líneas 87–96)

- **A.** `boolean`.
- **B.** Confirmar que es texto UTF-8 válido sin NUL.
- **C.** Bytes.
- **D.** (1) Si algún byte es 0 → `false`. (2) Decodifica con `UTF_8.newDecoder().onMalformedInput(REPORT).onUnmappableCharacter(REPORT).decode(ByteBuffer.wrap(b))`. (3) Sin excepción → `true`; `CharacterCodingException` → `false`.
- **E.** `analizar` (línea 46).
- **F.** `boolean`.
- **G.** `{0xC3, 0x28}` (secuencia UTF-8 inválida) → `false`; `"linea de log\n"` → `true`.
- **H.** Un texto con bytes NUL o inválidos es casi seguro un binario disfrazado.
- **I.** `rechazaEjecutablesScriptsYContenidoQueMiente` (NUL y UTF-8 inválido), `EvidenciasIT.rechazaTipos…` (`binario.txt`).
- **J.** «¿Un script `.txt` es texto?» Sí: `#!/bin/sh` con extensión `.txt` es válido; con extensión `.sh` no está en la lista (415). El contenido es inocuo hasta que alguien lo ejecute fuera de IncideSec.

**Miembros sintéticos** (`javap -p`): `lambda$nombreSeguro$0(int)` (el filtro de los puntos de código; §3) y `static {}` (inicializa `TEXTO`). El record `Tipo` solo tiene miembros implícitos (constructor canónico, `toString`, `hashCode`, `equals`, `mime()`); no se cuentan. **Métodos explícitos: 8** (constructor privado, `analizar`, `nombreSeguro`, `extension`, dos `empieza`, `esPcap`, `esTextoUtf8`).

## Cómo explicarlo en voz alta (1 minuto)

«El validador decide qué es un archivo mirando su contenido, no lo que dice el cliente. Reconoce PDF, PNG, JPEG, WebP y capturas de red por sus primeros bytes, y acepta texto —txt, log, csv, json o eml— solo si es UTF-8 válido y sin bytes nulos. Todo lo demás, incluidos ejecutables, scripts, SVG y comprimidos, responde 415. También limpia el nombre: quita rutas, caracteres invisibles y símbolos problemáticos, y recorta a 255 caracteres sin partir un emoji. No modifica el archivo ni detecta malware: solo valida la forma.»

## Preguntas difíciles

1. *¿Qué pasa con un PDF falso?* Si empieza con `%PDF-` se acepta aunque el resto sea basura; solo se mira la cabecera (H-EVI-17).
2. *¿Y un `.bat` con cabecera `%PDF-`?* Se acepta como PDF y se descarga con el nombre `.bat`; mitigado por la entrega como adjunto, pero es el hallazgo H-EVI-03.
3. *¿Por qué exactamente 10 MB es válido y 10 MB + 1 no?* La condición es `b.length > MAX_BYTES`; `EvidenciasIT.aceptaExactamente10MB…` lo describe.
4. *¿Por qué recortar por puntos de código?* Para no partir un par sustituto de UTF-16, que PostgreSQL rechazaría.

## Errores conceptuales a evitar

- Decir que el `Content-Type` o la extensión deciden el tipo (la extensión solo decide el subtipo de texto).
- Decir que el validador detecta virus.
- Decir que el tipo detectado se usa para servir el archivo: la descarga es siempre `octet-stream`.
