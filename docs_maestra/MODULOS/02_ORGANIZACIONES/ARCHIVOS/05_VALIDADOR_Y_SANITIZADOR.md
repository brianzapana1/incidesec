# 02_ORGANIZACIONES — Seguridad del contenido: `LogoValidador` y `LogoSanitizador`

> Código: `servicio/LogoValidador.java` (112 líneas, 15 métodos y el record `Imagen`) y `servicio/LogoSanitizador.java` (189 líneas, 10 métodos y un bloque `static`). Verificado el 2026-11-24.

# 1. `LogoValidador.java`

## 1.0 La clase, sus constantes y su constructor privado (líneas 7–22)

- **A.**
  - `public final class LogoValidador`.
  - `MAX_BYTES = 512 * 1024` (512 KiB) y `MAX_LADO = 2048` píxeles.
  - Record `Imagen(String mime, String extension, int ancho, int alto)` (líneas 18–19), sin métodos explícitos.
  - Constructor `private LogoValidador()` (líneas 21–22): trivial, impide instanciar.
- **B.** Identificar el formato **por su contenido** (firma binaria y cabecera), nunca por el nombre ni por el `Content-Type` del cliente.
  - Se admiten solo PNG, JPEG y WebP.
  - SVG, HTML, GIF y cualquier otro formato se rechazan.
  - Lee las dimensiones **de la cabecera, sin decodificar** la imagen, y evita así las bombas de descompresión.
- **H.** El Javadoc (líneas 10–11) dice «No re-codifica: el archivo se guarda tal cual». **Eso quedó desactualizado:** desde que existe `LogoSanitizador`, el archivo guardado es el **recodificado o limpio** (H-ORG-05). El validador en sí sigue sin recodificar.
- **J.** «¿Por qué no se admite SVG?» Porque un SVG es XML que puede contener *scripts* y referencias externas. Servirlo como imagen de una organización abriría una vía de XSS.

## 1.1 `public static Imagen analizar(byte[] b)` (líneas 24–38)

- **A.** Público y estático.
- **B.** El punto de entrada de la validación.
- **C.** Los bytes del archivo.
- **D.**
  1. Si `b == null` o está vacío, `400 ARCHIVO_INVALIDO` («El archivo esta vacio.»).
  2. Si `b.length > MAX_BYTES`, `413 ARCHIVO_DEMASIADO_GRANDE`.
  3. Detecta el formato: `esPng`, `esJpeg` o `esWebp`. Si no es ninguno, `415 TIPO_NO_PERMITIDO` («Formato no permitido. Use PNG, JPG o WebP.»).
  4. Lee la cabecera con `png`, `jpeg` o `webp`.
  5. Si el ancho o el alto son `< 1`, `400`. Si son `> 2048`, `422 DIMENSIONES_NO_PERMITIDAS`.
  6. Devuelve la `Imagen`.
- **E.** Lo llama `ConfiguracionOrganizacionService.subirLogo` **dos veces**: con el original y con el saneado.
- **F.** `ApiException` con 400, 413, 415 o 422. No tiene efectos.
- **G.** Un archivo `logo.png` que contiene `<svg …>` da `415`. Un PNG de 4096 × 10 da `422`.
- **H.** El orden (tamaño, firma y luego dimensiones) hace primero las comprobaciones baratas.
- **I.**
  - `LogoValidadorTest.aceptaPngJpegYWebpPorContenidoYLeeDimensiones`;
  - `rechazaSvgHtmlYOtrosFormatosAunqueDigan_ser_imagen`;
  - `rechazaVacioDemasiadoGrandeYDimensionesExcesivas`;
  - `rechazaCabecerasTruncadasOCorruptas`;
  - `extensionYContentTypeDelClienteNoInfluyen`.
- **J.** «¿Confías en la extensión?» No: la extensión que se guarda sale de `Imagen.extension()`, es decir, del contenido.

## 1.2 `private static ApiException invalido(String m)` (líneas 40–42)

Trivial: `new ApiException(400, "ARCHIVO_INVALIDO", m)`.

## 1.3 Lectores de enteros y de texto (líneas 44–53), A–J común

| Método | Qué devuelve |
|---|---|
| `u8(b, i)` (44) | El octeto sin signo: `b[i] & 0xFF` |
| `u16be(b, i)` (45) | 16 bits, *big-endian* (PNG y JPEG) |
| `u16le(b, i)` (46) | 16 bits, *little-endian* (WebP VP8) |
| `u24le(b, i)` (47) | 24 bits, *little-endian* (lienzo VP8X) |
| `ascii(b, desde, s)` (49–53) | `true` si los octetos coinciden con `s`. Comprueba antes la longitud y devuelve `false` en lugar de desbordar |

- **D.** `& 0xFF` evita el signo de `byte` en Java.
- **F.** `u8`, `u16*` y `u24le` **no** comprueban límites. Los llamadores verifican antes `b.length`. Si fallaran, saltaría una `ArrayIndexOutOfBoundsException`, que llegaría como `500 ERROR_INTERNO` (`GlobalExceptionHandler.inesperado`). No se observó ningún camino así: cada lector comprueba la longitud mínima.

## 1.4 Detectores de formato (líneas 55–65), A–J común

| Método | Firma comprobada |
|---|---|
| `esPng` (55–57) | 8 octetos: `89 50 4E 47 0D 0A 1A 0A` |
| `esJpeg` (59–61) | `FF D8 FF` (SOI seguido del inicio de un marcador) |
| `esWebp` (63–65) | `RIFF` en 0 y `WEBP` en 8 |

## 1.5 `private static Imagen png(byte[] b)` (líneas 67–71)

- **D.** Exige `b.length ≥ 24` y el trozo `IHDR` en el desplazamiento 12. El ancho y el alto son enteros de 32 bits *big-endian* en 16 y 20, construidos con dos `u16be` en un `long` y acotados con `clamp`.
- **F.** `400 PNG invalido.`
- **H.** El `long` y `clamp` evitan que un ancho ≥ 2³¹ se vuelva negativo: se trata como `Integer.MAX_VALUE` y lo rechaza el límite de 2048.

## 1.6 `private static Imagen jpeg(byte[] b)` (líneas 73–91)

- **D.** Recorre los marcadores desde el desplazamiento 2:
  - cada uno debe empezar por `FF`; si no, `400`;
  - `FF FF` es relleno: avanza 1;
  - `D9` (EOI) o `DA` (SOS) cortan la búsqueda sin haber encontrado SOF: `400`;
  - `D0` a `D7` (RST) y `01` (TEM) no tienen longitud: avanza 2;
  - en los demás lee la longitud, que debe ser `≥ 2`;
  - **SOF** son `C0` a `CF`, salvo `C4` (DHT), `C8` (JPG) y `CC` (DAC). En un SOF exige `i + 9 ≤ length` y devuelve el alto (`i+5`) y el ancho (`i+7`);
  - en otro caso, avanza `2 + len`.
- **F.** `400 JPEG invalido.` si no hay SOF o los datos están truncados.
- **H.** Solo lee la cabecera; no reserva memoria para los píxeles.

## 1.7 `private static Imagen webp(byte[] b)` (líneas 93–107)

- **D.** Exige `b.length ≥ 30`. Según el primer trozo, en el desplazamiento 12:
  - `VP8 ` (con pérdida): exige el código de inicio `9D 01 2A` en 23–25. El ancho y el alto son de 14 bits (`& 0x3FFF`), en 26 y 28;
  - `VP8L` (sin pérdida): exige la firma `0x2F` en 20. El ancho y el alto son de 14 bits más 1, empaquetados en 21–24;
  - `VP8X` (extendido): el lienzo es de 24 bits más 1, en 24 y 27.
- **F.** `400 WebP invalido.`
- **H.** Una WebP animada o con metadatos pasa **este** filtro (solo mira la cabecera). La rechaza o la limpia `LogoSanitizador.limpiarWebp`.

## 1.8 `private static int clamp(long v)` (líneas 109–111)

Trivial: acota a `Integer.MAX_VALUE`.

# 2. `LogoSanitizador.java`

## 2.0 La clase, el bloque `static` y su constructor privado (líneas 20–35)

- **A.**
  - `public final class LogoSanitizador`.
  - Bloque `static { ImageIO.setUseCache(false); }` (líneas 30–32).
  - Constructor `private LogoSanitizador()` (líneas 34–35): trivial.
- **B.** Eliminar los metadatos y los datos ajenos a la imagen antes de guardarla:
  - EXIF con GPS;
  - comentarios;
  - miniaturas;
  - datos añadidos tras el final del archivo;
  - *polyglots* (un archivo que es a la vez imagen y otro formato).
- **D.** `setUseCache(false)` hace que ImageIO trabaje en memoria, sin archivos temporales del sistema. Se ejecuta una vez, al cargar la clase.
- **H.**
  - PNG y JPEG se decodifican y se vuelven a codificar con ImageIO del JDK, sin dependencias nuevas.
  - WebP no tiene códec en el JDK: se **reconstruye el contenedor RIFF** conservando solo los trozos de imagen.
  - **Alternativa descartada:** una biblioteca de imágenes de terceros (por ejemplo, TwelveMonkeys o libvips). Sería una dependencia nueva sin aprobar.
- **J.** «¿Por qué es segura la decodificación?» Porque las dimensiones ya se limitaron a 2048 × 2048 por la cabecera, y se vuelven a comprobar con el decodificador **antes** de reservar memoria para los píxeles.

## 2.1 `public static byte[] sanear(byte[] original, LogoValidador.Imagen imagen)` (líneas 37–49)

- **A.** Público y estático.
- **D.** `switch (imagen.mime())`:
  - `image/png` → `recodificar(…, "png")`;
  - `image/jpeg` → `recodificar(…, "jpeg")`;
  - `image/webp` → `limpiarWebp`;
  - cualquier otro → `415 TIPO_NO_PERMITIDO`.

  Si la salida supera `MAX_BYTES`, `413`.
- **E.** Lo llama `ConfiguracionOrganizacionService.subirLogo`.
- **F.** Los bytes saneados, o `ApiException` con 400, 413, 415 o 422.
- **I.**
  - `LogoSanitizadorTest.jpegPierdeExifPeroConservaLaImagenYSusDimensiones`;
  - `pngPierdeDatosAnexosTrasIend`;
  - `webpPierdeExifXmpYDatosPosterioresAlRiff`.

## 2.2 `private static ApiException invalido()` (líneas 51–53)

Trivial: `400 ARCHIVO_INVALIDO` («El archivo no es una imagen valida.»).

## 2.3 `private static byte[] recodificar(byte[] original, Imagen imagen, String formato)` (líneas 55–102)

- **A.** Privado y estático.
- **B.** Decodificar y volver a codificar, de modo que solo sobrevivan los píxeles.
- **D.**
  1. `ImageIO.createImageInputStream(original)` y `ImageIO.getImageReaders`. Sin lector disponible, `400`. (La comprobación `iis == null` se hace después de usar `iis`: `getImageReaders(null)` lanzaría `IllegalArgumentException`, y el `catch` la convierte en `400`.)
  2. `lector.setInput(iis, true, true)`: solo hacia delante, **ignorando los metadatos**.
  3. `w = lector.getWidth(0)` y `h = lector.getHeight(0)`, leídos **antes** de `read`. Si superan 2048 **o difieren** de lo que leyó `LogoValidador` de la cabecera, `400`. Así se detecta una cabecera engañosa.
  4. `bi = lector.read(0)`. El `finally` ejecuta `lector.dispose()`.
  5. **PNG:** `ImageIO.write(bi, "png", out)`, que no copia ningún metadato del original.
  6. **JPEG:**
     - si el tipo no es `TYPE_INT_RGB` ni `TYPE_3BYTE_BGR`, dibuja la imagen sobre un fondo blanco en RGB, porque el JPEG no admite canal alfa;
     - escribe con `ImageWriter`, calidad 0,92 y `new IIOImage(rgb, null, null)`: **sin metadatos** (ni EXIF ni miniatura);
     - el `finally` ejecuta `w.dispose()`.
  7. Cualquier `IOException` o `RuntimeException` que no sea una `ApiException` se convierte en `400`: CMYK, archivo truncado o datos incoherentes.
- **F.** Los bytes recodificados. El archivo puede pesar más o menos que el original; `sanear` vuelve a comprobar el tamaño.
- **H.**
  - **Pérdidas conocidas:** el JPEG se recomprime (calidad 0,92) y pierde los perfiles ICC. El PNG pierde los trozos auxiliares (`gAMA`, `iCCP`, `tEXt`…), lo que puede cambiar levemente el color. Es aceptable para un logotipo de interfaz.
  - **JPEG CMYK:** ImageIO no lo decodifica y se rechaza con `400`. Es un límite documentado.
- **I.** `LogoSanitizadorTest.rechazaImagenesQueSoloTienenCabeceraValidaOCorrupta` y `jpegPierdeExif…`.
- **C, E, G y J.** Sin observaciones.

## 2.4 `private static int u32le(byte[] b, int i)` y `private static String cuatro(byte[] b, int i)` (líneas 104–110)

Triviales: el entero de 32 bits *little-endian* y los 4 caracteres ASCII de un identificador de trozo RIFF.

## 2.5 `static byte[] limpiarWebp(byte[] b)` (líneas 112–164)

- **A.** De paquete y estático, para que las pruebas lo puedan llamar.
- **B.** Reconstruir un WebP con **solo** los trozos de imagen.
- **D.**
  1. Si `b.length < 20`, `400`.
  2. `fin = min(tamaño RIFF declarado + 8, b.length)`: lo que haya **después** del RIFF declarado se descarta (datos anexos).
  3. Recorre los trozos desde el desplazamiento 12. Por cada uno lee el identificador y la longitud, y exige `pos + 8 + len ≤ fin`; si no, `400`.
     - `ANIM` o `ANMF` → `415` («No se admiten WebP animados.»).
     - `VP8 ` o `VP8L`: solo se admite **uno** (un segundo da `400`).
       - Obtiene las dimensiones con `dimensionesTrozo` y las valida (1 a 2048, o `422`).
       - Si había un VP8X, el lienzo debe coincidir con la imagen; si no, `400`.
       - Copia el trozo.
     - `VP8X`: exige `len ≥ 10`. Si la bandera de animación (`0x02`) está activa, `415`. Guarda el lienzo, **limpia** las banderas ICC (`0x20`), EXIF (`0x08`) y XMP (`0x04`), y copia el trozo modificado.
     - `ALPH` (canal alfa): se copia.
     - Cualquier otro (`EXIF`, `XMP `, `ICCP` o desconocido): **se descarta**.
     - El avance es `8 + len + relleno de paridad`.
  4. Sin trozo de imagen, `400`.
  5. Escribe `RIFF`, el tamaño nuevo (*little-endian*), `WEBP` y el cuerpo.
- **F.** Un WebP válido sin metadatos, o una `ApiException`.
- **H.**
  - Se limpian las banderas de VP8X para que el archivo no **declare** metadatos que ya no contiene: los decodificadores estrictos podrían rechazarlo.
  - **Límite:** la comprobación del lienzo solo actúa si VP8X aparece **antes** del trozo de imagen. La especificación WebP exige ese orden, así que un archivo que no lo cumpla es inválido de todos modos para los decodificadores conformes.
- **I.**
  - `LogoSanitizadorTest.webpPierdeExifXmpYDatosPosterioresAlRiff`;
  - `webpConLienzoDistintoDeLaImagenOConDimensionesExcesivasSeRechaza`;
  - `webpSinTrozoDeImagenOConTrozoTruncadoSeRechaza`;
  - `rechazaWebpAnimadoOSinImagen`.
- **C, E, G y J.** Sin observaciones.

## 2.6 `private static int[] dimensionesTrozo(byte[] b, int datos, int len, String id)` (líneas 166–176)

- **D.**
  - `VP8L`: exige `len ≥ 5` y la firma `0x2F`. Devuelve el ancho y el alto de 14 bits más 1.
  - `VP8 `: exige `len ≥ 10` y el código de inicio `9D 01 2A` en `datos+3..5`. Devuelve el ancho y el alto de 14 bits.
  - Si una cabecera es inválida, `400`.
- **H.** Se repite la lectura de dimensiones de `LogoValidador`, ahora **por trozo**. Así se detecta un VP8X que declara un lienzo distinto del de la imagen real.

## 2.7 Los dos `escribir` (líneas 178–188), A–J común

| Método | Qué hace |
|---|---|
| `escribir(ByteArrayOutputStream out, byte[] b, int pos, long len)` (178–181) | Copia el trozo original: cabecera de 8 octetos y datos. Si `len` es impar, añade un `0` de relleno, como exige RIFF |
| `escribir(ByteArrayOutputStream out, String id, byte[] datos)` (183–188) | Escribe un trozo nuevo (el VP8X modificado): identificador, longitud *little-endian*, datos y relleno |
