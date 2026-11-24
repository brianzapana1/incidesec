# 02_ORGANIZACIONES — Almacenamiento privado: `LogoAlmacen` y `AlmacenPrivado`

> Código: `servicio/LogoAlmacen.java` (130 líneas, 9 métodos) y `servicio/AlmacenPrivado.java` (42 líneas, 3 métodos). Verificado el 2026-11-24.

# 1. `LogoAlmacen.java`

## 1.0 La clase (líneas 20–32)

- **A.** `@Component public class LogoAlmacen`.
  - Constante `RUTA = ^[0-9a-f-]{36}/[0-9a-f-]{36}\.(png|jpg|webp)$`.
  - Campo `final Path base`, que es `null` si el almacenamiento no está configurado.
- **B.** Guardar, leer y borrar logotipos en el **sistema de archivos**, en un directorio privado. La ruta que se guarda en la BD es **relativa** y la genera el servidor: `"{organizacionId}/{uuid}.{ext}"`.
- **H. Controles (Javadoc, líneas 20–25):**
  - el directorio base solo se configura por el entorno (`INCIDESEC_LOGO_DIR`);
  - el cliente **nunca** aporta nombres ni rutas;
  - cada lectura y cada borrado vuelven a resolver la ruta y exigen que quede dentro de `{base}/{organizacionId}` (contra el *path traversal*).

## 1.1 `public LogoAlmacen(@Value("${incidesec.organizacion.logo-directorio:}") String directorio)` (líneas 34–36)

- **A.** Constructor del *bean*. Spring inyecta la propiedad, que vale vacío por defecto.
- **D.** Si es `null` o está en blanco, `base = null` (la subida queda deshabilitada). Si no, `base = validarBase(directorio.trim())`.
- **F.** Una ruta inválida lanza `IllegalStateException`: **el backend no arranca** (*fail-fast*).
- **I.** `LogoAlmacenTest.rechazaDirectorioRelativoPeroNoElVacio`.
- **B, C, E, G, H y J.** Sin observaciones.

## 1.2 `static Path validarBase(String directorio)` (líneas 43–49)

- **A.** De paquete y estático, para que las pruebas lo puedan llamar.
- **B.** Rechazar las configuraciones ambiguas o peligrosas.
- **D.**
  1. `Path.of(directorio)`.
  2. Si no es absoluta, `IllegalStateException("… debe ser una ruta absoluta")`.
  3. `AlmacenPrivado.validarFueraDeRepositorioYPublico(p.normalize(), "incidesec.organizacion.logo-directorio")`.
- **H.** Una ruta relativa dependería del directorio de trabajo del proceso, y podría acabar dentro del repositorio o de los recursos públicos.
- **I.** `LogoAlmacenTest` (sus dos pruebas).
- **C, E, F, G y J.** Sin observaciones.

## 1.3 `public boolean configurado()` (líneas 51–53)

Trivial: `base != null`. Lo llama `ConfiguracionOrganizacionService.subirLogo` para responder `503` antes de procesar la imagen.

## 1.4 `public String guardar(UUID organizacionId, byte[] datos, String extension)` (líneas 55–83)

- **A.** Público.
- **B.** Escribir el archivo **de forma atómica** y devolver su ruta relativa.
- **C.**
  - `organizacionId`, de la sesión;
  - `datos`, ya saneados;
  - `extension`: `png`, `jpg` o `webp`, salida de `LogoValidador`.
- **D.**
  1. `dir = directorioDe(org)`, que exige la configuración.
  2. `relativa = org + "/" + UUID.randomUUID() + "." + extension`: un nombre **impredecible** generado por el servidor.
  3. `destino = resolver(org, relativa)`: valida el patrón y la contención.
  4. `Files.createDirectories(dir)`.
  5. `temporal = Files.createTempFile(dir, ".tmp-", ".part")`, en el **mismo** directorio, para que el movimiento no cruce sistemas de archivos.
  6. `Files.write(temporal, datos)`.
  7. `Files.move(temporal, destino, ATOMIC_MOVE)`. Si el sistema no lo admite (`AtomicMoveNotSupportedException`), hace un `move` normal.
  8. Devuelve `relativa`.
  9. El `finally` borra el temporal si quedó; tras un `move` correcto ya no existe.
- **F.**
  - Una `IOException` se registra como `log.error("LOGO_ESCRITURA_FALLIDA org=… causa=<clase>")`, sin la ruta, y se lanza `500 ALMACENAMIENTO_FALLIDO`.
  - Si falla el borrado del temporal, queda un `.part` privado sin referencias.
- **H.**
  - El movimiento atómico garantiza que el archivo de destino aparece **completo o no aparece**: un lector nunca ve un archivo a medio escribir.
  - **No se hace `fsync`**: tras una caída del sistema operativo, el archivo podría no estar en el disco aunque el `move` hubiera terminado. Para un logotipo, el riesgo es aceptable: se puede volver a subir.
  - **Permisos:** los fija el sistema operativo, según el usuario del servicio y su `umask`. Es responsabilidad del despliegue (Javadoc de `AlmacenPrivado`).
- **I.** `OrganizacionIT.subirReemplazarLeerYRetirarLogo…`.
- **J.** «¿Por qué `UUID.randomUUID()` en el nombre?» Para que el nombre no se pueda adivinar ni dependa de ningún dato del cliente, y para que dos subidas no colisionen.
- **E y G.** Sin observaciones.

## 1.5 `public byte[] leer(UUID organizacionId, String relativa)` (líneas 85–95)

- **A.** Público.
- **D.** `Files.readAllBytes(resolver(org, relativa))`.
- **F.**
  - `NoSuchFileException` devuelve `null`; el servicio lo convierte en `404`.
  - Otra `IOException` da `log.error("LOGO_LECTURA_FALLIDA …")` y `500 ALMACENAMIENTO_FALLIDO`.
  - Una ruta inválida da `500`, desde `resolver`.
  - **Nunca** expone la ruta en el error.
- **H.** `readAllBytes` es razonable porque el tamaño está acotado a 512 KiB por la validación en la subida. Un archivo mayor sustituido en el disco se leería entero, y luego fallaría la huella.
- **I.** `OrganizacionIT.rutaManipuladaOArchivoAlteradoNoSeSirven`.
- **B, C, E, G y J.** Sin observaciones.

## 1.6 `public void borrar(UUID organizacionId, String relativa)` (líneas 97–105)

- **A.** Público.
- **B.** Borrado **de mejor esfuerzo**.
- **D.**
  1. Si `base == null` o `relativa == null`, no hace nada.
  2. Si no, `Files.deleteIfExists(resolver(…))`.
  3. Atrapa `IOException` y `ApiException`, y registra `log.warn("LOGO_BORRADO_FALLIDO …")`.
- **F.** **Nunca lanza.** Se ejecuta en `afterCompletion`, fuera de la transacción.
- **H.** Javadoc: «una huérfana privada es preferible a perder el estado consistente en BD».
- **C, E, G, I y J.** Sin observaciones.

## 1.7 `private Path directorioDe(UUID organizacionId)` (líneas 107–110)

Trivial: `exigirConfigurado()` y `base.resolve(org.toString()).normalize()`. Cada organización tiene su propio subdirectorio.

## 1.8 `private Path resolver(UUID organizacionId, String relativa)` (líneas 112–122)

- **A.** Privado. Es el **control central contra el *path traversal***.
- **D.**
  1. `exigirConfigurado()`.
  2. Rechaza la ruta si es `null`, si no cumple `RUTA` o si **no** empieza por `org + "/"`.
  3. `p = base.resolve(relativa).normalize()`.
  4. Exige `p.startsWith(directorioDe(org))`.
  5. Si algo falla, lanza `500 ALMACENAMIENTO_FALLIDO` («El logotipo no esta disponible.»).
- **G.**
  - `../otra-org/x.png` no cumple el patrón: `500`.
  - `"{orgB}/{uuid}.png"`, leído con la sesión de `orgA`, no empieza por `orgA/`: `500`.
- **H.** Tres controles independientes: patrón estricto, prefijo de la organización y contención tras normalizar.
  - El patrón ya impide `..` y `/` adicionales.
  - La contención protege aunque el patrón cambiara.
  - La respuesta es `500` y no `404`, porque una ruta inválida en la BD es un **error de integridad**, no un recurso inexistente.
- **I.** `OrganizacionIT.rutaManipuladaOArchivoAlteradoNoSeSirven` y `unaOrganizacionNoVeNiHeredaElLogoDeOtra`.
- **J.** «¿Puede una organización leer el logotipo de otra si alguien modifica la BD?» No: la ruta debe empezar por la organización **de la sesión**.
- **B, C, E y F.** Sin observaciones.

## 1.9 `private void exigirConfigurado()` (líneas 124–129)

Trivial: si `base == null`, lanza `503 ALMACENAMIENTO_NO_CONFIGURADO`. Lo usan `directorioDe` y `resolver`.

# 2. `AlmacenPrivado.java`

## 2.0 La clase (líneas 7–13)

- **A.** `public final class AlmacenPrivado`, de utilidades.
  - Constante `CARPETAS_PUBLICAS = {static, public, webapp, www, wwwroot, htdocs, html, resources}`.
  - Constructor privado (`private AlmacenPrivado()`, líneas 12–13): trivial, impide instanciar.
- **B.** Comprobaciones **de arranque** comunes a los directorios privados. La usan el logotipo (`LogoAlmacen`) **y** las evidencias (`evidencias.servicio.EvidenciaAlmacen`, H-ORG-02).

## 2.1 `public static Path validarFueraDeRepositorioYPublico(Path base, String propiedad)` (líneas 20–34)

- **A.** Público y estático.
- **B.** *Fail-fast*: impedir que un directorio privado quede dentro del repositorio Git o bajo una carpeta típica de contenido público.
- **C.**
  - `base`: absoluta y normalizada;
  - `propiedad`: el nombre de la propiedad, para el mensaje de error.
- **D.**
  1. `raiz = raizGit(directorio de trabajo absoluto)`. Si existe y `base.startsWith(raiz)`, `IllegalStateException("… no puede estar dentro del repositorio")`.
  2. Si algún componente de la ruta, en minúsculas, está en `CARPETAS_PUBLICAS`, `IllegalStateException`.
  3. Si la ruta existe y **no** es un directorio, `IllegalStateException`.
  4. Devuelve `base`.
- **F.** Excepción en el arranque. No hay E/S de datos.
- **H.**
  - **Límite:** la comprobación del repositorio parte del **directorio de trabajo**. Si el JAR se ejecuta desde fuera del repositorio, `raizGit` devuelve `null` y la comprobación no se aplica. Es razonable: entonces el repositorio no es el entorno de ejecución.
  - La protección por permisos del sistema operativo **no** la hace este método.
- **I.** `LogoAlmacenTest.rechazaDirectoriosDentroDelRepositorioOBajoCarpetasPublicas`.
- **E, G y J.** Sin observaciones.

## 2.2 `private static Path raizGit(Path desde)` (líneas 36–41)

Trivial: sube por los padres hasta encontrar una entrada `.git`. Devuelve ese directorio, o `null` si no la encuentra.
