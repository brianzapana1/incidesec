# 05_EVIDENCIAS — `EvidenciaAlmacen`

> Código: `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaAlmacen.java` (118 líneas). Verificado el 2026-11-25 en `main` (`2709d22`) y con `javap -p` (clases del 2026-11-17, fuente del 2026-11-09; último commit del paquete `f885f93`).
>
> Plantilla A–J como en `01_ENTIDAD_Y_REPOSITORIO.md`. Auxiliar compartido: `organizaciones/servicio/AlmacenPrivado.java` (lo usa también `LogoAlmacen`).

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.evidencias.servicio`.
- **Por qué esa carpeta:** `servicio` es la capa de lógica; el almacenamiento en disco es lógica de negocio con efectos laterales (no es un repositorio JPA ni un controlador). Es un `@Component`, no un `@Service`, porque no es transaccional.
- **Problema que resuelve:** guardar, leer y borrar los **bytes** de una evidencia en un directorio privado, de forma que una ruta manipulada, un nombre del cliente o un archivo de otra organización nunca lleguen a abrirse.
- **Quién lo llama:** solo `EvidenciaService` (`configurado`, `guardar`, `leer`, `borrar`) y `EvidenciaAlmacenTest` (instanciación directa).
- **A quién llama:** `AlmacenPrivado.validarFueraDeRepositorioYPublico` (al arrancar), `java.nio.file.Files`, SLF4J y `ApiException`.
- **Entradas y salidas:** UUID de organización e incidente, `byte[]` y una ruta relativa; salidas: ruta relativa, `byte[]`, `null` o `ApiException`.
- **Resultado observable:** en disco, `{base}/{org}/{incidente}/{uuid}.dat`; en HTTP, `503 ALMACENAMIENTO_NO_CONFIGURADO`, `500 ALMACENAMIENTO_FALLIDO`.
- **Controles de seguridad:**
  - el nombre del archivo **nunca** lo decide el cliente: `UUID.randomUUID() + ".dat"` (sin extensión del cliente);
  - cada acceso **re-resuelve** la ruta (§6) con una expresión regular y comprueba que cuelgue del directorio de **esa** organización e incidente;
  - el directorio base se valida al arrancar: absoluto, fuera del repositorio git y fuera de carpetas públicas (`AlmacenPrivado`);
  - los errores del sistema de archivos no filtran rutas: el log lleva solo la clase de la excepción y la organización.

### 0.2 Imports, constantes y campo (líneas 1–37)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `java.io.IOException` | Error de entrada/salida de archivos (comprobada) |
| 4 | `AtomicMoveNotSupportedException` | Se lanza si el sistema de archivos no admite un movimiento atómico |
| 5–8 | `Files`, `NoSuchFileException`, `Path`, `StandardCopyOption` | API NIO.2: operaciones, «el archivo no existe», rutas y opciones de copia/movimiento |
| 9–10 | `UUID`, `Pattern` | Identificadores y expresión regular |
| 12–13 | `Logger`, `LoggerFactory` | **SLF4J**: registro de eventos |
| 14 | `@Value` | Inyecta una propiedad de configuración |
| 15 | `HttpStatus` | Códigos HTTP de las `ApiException` |
| 16 | `@Component` | *Bean* singleton, sin transacción |
| 18–19 | `AlmacenPrivado`, `ApiException` | Validación del directorio y error de negocio con código HTTP |
| 21–26 | Javadoc | Directorio propio `INCIDESEC_EVIDENCIAS_DIR` distinto del de logotipos; «Vacío = carga deshabilitada (503)» |
| 30 | `private static final Logger log` | Registro de la clase |
| 31 | `RUTA = Pattern.compile("^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\\.dat$")` | Forma única válida de una ruta relativa: tres segmentos de 36 caracteres hexadecimales o guion (forma de un UUID) y `.dat`. No acepta `..`, `/` extra, barras invertidas ni extensiones |
| 33 | `private final Path base` | Directorio raíz; `null` si no está configurado |

### 0.3 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **Almacenamiento privado** | Una carpeta que nadie puede abrir desde la web | Directorio fuera del repositorio y de carpetas públicas; el acceso solo es posible a través de un endpoint autorizado | `INCIDESEC_EVIDENCIAS_DIR`; distinto del de logotipos |
| **Ruta relativa generada por el servidor** | El cliente no elige dónde se guarda | Ruta `{org}/{inc}/{uuid}.dat` construida con UUID; se guarda en `ruta_privada` | Evita *path traversal* y colisiones |
| **Path traversal** | Colar `../../` para salir de la carpeta | Una ruta con `..` normaliza fuera del directorio permitido | Se bloquea con la expresión regular **y** con `normalize()` + `startsWith` |
| **Movimiento atómico (`ATOMIC_MOVE`)** | El archivo aparece completo o no aparece | Renombrado en una sola operación del sistema de archivos | Se escribe a un temporal `.part` y se mueve al destino |
| **Fail-fast** | Fallar al arrancar si algo está mal | Lanzar una excepción en el constructor para impedir el arranque | Directorio relativo, dentro del repositorio o público: `IllegalStateException` |
| **Idempotente** | Repetirlo no cambia el resultado | Ejecutar varias veces equivale a una | `borrar` no falla si el archivo ya no está |

## 1. `public EvidenciaAlmacen(@Value("${incidesec.evidencias.directorio:}") String directorio)` (líneas 35–37)

- **A.** Constructor público; el parámetro lleva `@Value("${incidesec.evidencias.directorio:}")`.
- **B.** Leer la propiedad al crear el *bean* y fijar `base`.
- **C.** `directorio`: valor de `incidesec.evidencias.directorio` (`application.properties:99`, que toma `${INCIDESEC_EVIDENCIAS_DIR:}`). Por defecto, cadena vacía.
- **D.** (1) Si `directorio == null` o `isBlank()`: `base = null` (**carga deshabilitada**). (2) Si no: `validarBase(directorio.trim())`, y el resultado es `base`.
- **E.** Lo llama Spring al arrancar (y, con `-Dincidesec.evidencias.directorio=…`, `EvidenciasIT`). Llama a `validarBase`.
- **F.** `base` válida o `null`; si `validarBase` lanza `IllegalStateException`, **el contexto de Spring no arranca** (fail-fast).
- **G.** `INCIDESEC_EVIDENCIAS_DIR=C:\Users\x\AppData\Local\IncideSec\evidencias` → `base` = esa ruta normalizada. Sin variable → `base = null`.
- **H.** Separar «no configurado» (503 en tiempo de petición, el resto de la aplicación funciona) de «mal configurado» (no arranca).
- **I.** `EvidenciaAlmacenTest.rechazaDirectoriosRelativosDentroDelRepositorioOPublicos` y `sinDirectorioResponde503`.
- **J.** «¿Por qué no abortar si falta la variable?» Para que el laboratorio arranque sin evidencias; el alta responde 503 y lo demás funciona.

## 2. `static Path validarBase(String directorio)` (líneas 39–43)

- **A.** Método de paquete, estático.
- **B.** Rechazar rutas relativas y delegar el resto de comprobaciones.
- **C.** Ruta ya recortada.
- **D.** (1) `Path.of(directorio)`. (2) Si `!p.isAbsolute()` → `IllegalStateException("incidesec.evidencias.directorio debe ser una ruta absoluta")`. (3) `AlmacenPrivado.validarFueraDeRepositorioYPublico(p.normalize(), "incidesec.evidencias.directorio")`: el argumento `p.normalize()` colapsa `.` y `..`; el método devuelve esa misma ruta o lanza.
- **E.** Solo el constructor. Llama a `AlmacenPrivado`.
- **F.** `Path` válido o `IllegalStateException`.
- **G.** `"evidencias"` → excepción; `"C:\repo\ev"` (dentro del repositorio git) → excepción.
- **H.** Una ruta relativa dependería del directorio de trabajo del proceso: podría caer dentro del repositorio.
- **I.** `EvidenciaAlmacenTest.rechazaDirectoriosRelativosDentroDelRepositorioOPublicos` (tres casos).
- **J.** «¿Qué comprueba `AlmacenPrivado`?» Que no esté dentro del repositorio git donde corre la aplicación (`.git` hacia arriba), ni bajo una carpeta llamada `static`, `public`, `webapp`, `www`, `wwwroot`, `htdocs`, `html` o `resources`, y que, si existe, sea un directorio (`AlmacenPrivado.java:10-33`). **No** comprueba permisos del sistema operativo (Javadoc, líneas 17-18).

## 3. `public boolean configurado()` (líneas 45–47)

- **A.** `boolean configurado()`.
- **B.** Decir si hay directorio.
- **C.** Ninguna.
- **D.** `return base != null`.
- **E.** `EvidenciaService.registrar` (línea 70).
- **F.** `true`/`false`.
- **G.** Sin variable de entorno: `false`.
- **H.** Permite al servicio responder 503 **antes** de validar el archivo y sin tocar el disco.
- **I.** `EvidenciaAlmacenTest` (`assertFalse(new EvidenciaAlmacen("").configurado())`).
- **J.** Trivial.

## 4. `public String guardar(UUID organizacionId, UUID incidenteId, byte[] datos)` (líneas 49–75)

- **A.** Devuelve la ruta relativa guardada.
- **B.** Escribir los bytes **sin modificar** (cadena de custodia) en un archivo nuevo con nombre generado.
- **C.** Organización e incidente (de la sesión y de la URL ya comprobados) y el contenido.
- **D.**
  1. Línea 50: `relativa = organizacionId + "/" + incidenteId + "/" + UUID.randomUUID() + ".dat"`.
  2. Línea 51: `destino = resolver(...)`. Si `base == null` lanza 503; si la ruta no cumple el patrón o se sale del directorio lanza 500. (Aquí `resolver` valida lo que acaba de construir el propio método: defensa en profundidad.)
  3. Línea 54: `Files.createDirectories(destino.getParent())` crea `org/incidente` si falta.
  4. Línea 55: `Files.createTempFile(destino.getParent(), ".tmp-", ".part")` crea un archivo temporal **en la misma carpeta** (para que el movimiento sea dentro del mismo volumen).
  5. Línea 56: `Files.write(temporal, datos)`.
  6. Líneas 57–61: `Files.move(temporal, destino, ATOMIC_MOVE)`; si el sistema no lo admite (`AtomicMoveNotSupportedException`), `Files.move(temporal, destino)` sin la opción (por defecto no sobrescribe).
  7. Línea 62: `return relativa`.
  8. Líneas 63–65: cualquier `IOException` → `log.error("EVIDENCIA_ESCRITURA_FALLIDA org=… causa=<clase>")` y `ApiException(500, "ALMACENAMIENTO_FALLIDO", "No se pudo guardar la evidencia.")`.
  9. Líneas 66–74 (`finally`): si hubo temporal, `Files.deleteIfExists(temporal)` (si el movimiento tuvo éxito ya no existe; si falló, se borra). Un fallo al borrar se ignora: «queda a lo sumo un `.part` privado».
- **E.** Lo llama `EvidenciaService.registrar` (línea 76) y `EvidenciaAlmacenTest`. Llama a `resolver` y a `Files`.
- **F.** Archivo creado; ruta devuelta. Efecto lateral en disco. Si el servicio no llega a confirmar la transacción, `afterCompletion` lo borra (`04_SERVICIO.md` §13).
- **G.** `guardar(org, inc, {1,2,3})` → `"<org>/<inc>/<uuid>.dat"`.
- **H.** El temporal + movimiento atómico evita que una lectura vea un archivo a medias.
- **I.** `EvidenciaAlmacenTest.guardaLeeBorraYNoPermiteLeerFueraDeSuOrganizacionEIncidente`, `noDejaTemporalesTrasGuardar`, `sinDirectorioResponde503`.
- **J.** «¿Y si el servidor se cae entre escribir y confirmar la base?» Queda un archivo sin fila (huérfano); no hay reconciliación automática (H-EVI-08).

## 5. `public byte[] leer(UUID organizacionId, UUID incidenteId, String relativa, long maxBytes)` (líneas 77–92)

- **A.** Devuelve los bytes o `null`.
- **B.** Leer un archivo ya guardado, con un tope de memoria.
- **C.** Organización, incidente, ruta de la fila y `maxBytes` (`EvidenciaValidador.MAX_BYTES`).
- **D.**
  1. Línea 80: `p = resolver(...)` (validaciones del §6; lanza 503 o 500).
  2. Línea 81: `Files.size(p) > maxBytes` → `log.error("EVIDENCIA_TAMANO_EXCESIVO org=…")` y `ApiException(500, "ALMACENAMIENTO_FALLIDO", "La evidencia no esta disponible.")`: **nunca** se carga en memoria un archivo mayor que el tope (disco manipulado).
  3. Línea 85: `Files.readAllBytes(p)`.
  4. Líneas 86–87: `NoSuchFileException` → `return null` (el servicio decide qué significa).
  5. Líneas 88–91: otra `IOException` → `log.error("EVIDENCIA_LECTURA_FALLIDA …")` y 500 `ALMACENAMIENTO_FALLIDO`. Javadoc: «otro error de E/S es un 500 (no se disfraza de "no encontrado")».
- **E.** `EvidenciaService.descargar` (línea 106) y `EvidenciaAlmacenTest`. Llama a `resolver` y `Files`.
- **F.** `byte[]`, `null` (no existe) o `ApiException`.
- **G.** Ruta de otra organización → 500; archivo borrado del disco → `null`.
- **H.** Distinguir «falta» (null) de «roto» (500); el servicio convierte ambos en `500 EVIDENCIA_NO_DISPONIBLE`.
- **I.** `EvidenciaAlmacenTest.guardaLeeBorraYNoPermiteLeerFueraDeSuOrganizacionEIncidente` (lectura correcta, otra organización/incidente, `../../x.dat`, `../../etc/passwd`, `null`, tope de 2 bytes, `null` tras borrar); `EvidenciasIT.detectaArchivoAlteradoRutaManipuladaYArchivoFaltante`.
- **J.** «¿Por qué `readAllBytes` si puede pesar 10 MB?» El tope está comprobado antes; el servicio necesita el contenido para recalcular el SHA-256. POR_VERIFICAR el comportamiento bajo concurrencia alta (H-EVI-11).

## 6. `private Path resolver(UUID organizacionId, UUID incidenteId, String relativa)` (líneas 103–117)

- **A.** Método privado que centraliza la seguridad de las rutas.
- **B.** Convertir una ruta relativa en una ruta absoluta **solo si** pertenece a esa organización e incidente.
- **C.** Los tres valores.
- **D.**
  1. Líneas 104–107: `base == null` → `ApiException(503, "ALMACENAMIENTO_NO_CONFIGURADO", "El almacenamiento de evidencias no esta configurado.")`.
  2. Línea 108: `prefijo = organizacionId + "/" + incidenteId + "/"`.
  3. Líneas 109–111: si `relativa == null`, no cumple `RUTA` o no empieza con `prefijo` → `500 ALMACENAMIENTO_FALLIDO` «La evidencia no esta disponible.» (la ruta del cliente o de la base nunca se muestra).
  4. Línea 112: `p = base.resolve(relativa).normalize()`.
  5. Líneas 113–115: si `p` no empieza con `base/<org>/<incidente>` (normalizado) → el mismo 500.
  6. Línea 116: devuelve `p`.
- **E.** `guardar`, `leer` y `borrar` (los tres). Llama a `Pattern`, `Path`.
- **F.** `Path` o `ApiException`.
- **G.** `"<org>/<inc>/../../x.dat"` → no cumple `RUTA` → 500. `"../../etc/passwd"` → 500.
- **H.** Dos barreras independientes (patrón + prefijo; luego `normalize` + `startsWith`): si una falla por un error futuro, la otra sigue protegiendo.
- **I.** `EvidenciaAlmacenTest.guardaLee…` (cinco entradas rechazadas) y `EvidenciasIT.detectaArchivoAlteradoRutaManipulada…` (`UPDATE` de `ruta_privada` a `../../secreto.dat`: respuesta 500 sin `secreto` ni la ruta base).
- **J.** «¿Una ruta manipulada en la base permite leer cualquier archivo?» No: debe tener la forma `{org}/{inc}/{uuid}.dat` **de esa misma** organización e incidente.

## 7. `public void borrar(UUID organizacionId, UUID incidenteId, String relativa)` (líneas 94–101)

- **A.** No devuelve nada; nunca lanza excepciones.
- **B.** Eliminar un archivo, por ejemplo tras un `rollback`.
- **C.** Organización, incidente y ruta.
- **D.** (1) `base == null || relativa == null` → `return`. (2) `Files.deleteIfExists(resolver(...))`. (3) `catch (IOException | ApiException e)` → `log.warn("EVIDENCIA_BORRADO_FALLIDO org=… causa=<clase>")`; no se relanza.
- **E.** Lo llama el `afterCompletion` registrado por `EvidenciaService.registrar` (línea 78) y `EvidenciaAlmacenTest`.
- **F.** El archivo desaparece si existía; **idempotente**.
- **G.** Dos llamadas seguidas: la segunda no hace nada.
- **H.** Se ejecuta en un punto donde ya no se puede devolver un error al usuario: se registra y se sigue.
- **I.** `EvidenciaAlmacenTest.guardaLee…` (borrar y borrar de nuevo, y `leer` → `null`).
- **J.** «¿Por qué se traga la excepción?» Porque lo usa un *callback* posterior a la transacción; relanzar no cambiaría el resultado HTTP.

**Miembros sintéticos** (`javap -p`): `static {}` (inicializa `log` y `RUTA`; §0.2). No hay lambdas. **Total de métodos explícitos de este archivo: 7** (constructor, `validarBase`, `configurado`, `guardar`, `leer`, `borrar`, `resolver`).

## Cómo explicarlo en voz alta (1 minuto)

«`EvidenciaAlmacen` es la única clase que toca el disco. El servidor genera el nombre del archivo con un UUID y lo coloca en `{organización}/{incidente}/`; el nombre del cliente nunca interviene. Se escribe primero a un temporal y se mueve de forma atómica, para que nadie lea un archivo a medias. Cada vez que se lee o se borra, la ruta se vuelve a comprobar con una expresión regular y con una normalización, para que ni una fila manipulada en la base permita salir de la carpeta del incidente. Si no hay directorio configurado, el alta responde 503 y el resto de la aplicación sigue funcionando.»

## Preguntas difíciles

1. *¿Qué pasa si alguien cambia `ruta_privada` en la base a `../../secreto.dat`?* `resolver` lo rechaza (no cumple la expresión regular) y la descarga responde `500 EVIDENCIA_NO_DISPONIBLE` sin mostrar la ruta (`EvidenciasIT.detectaArchivoAlterado…`).
2. *¿Por qué `leer` devuelve `null` y no lanza si el archivo falta?* Para que el servicio decida; el servicio lo trata como pérdida de datos y responde 500, no 404.
3. *¿Valida Java que el directorio no esté en OneDrive?* No: esa regla está solo en `almacen.ps1`; Java comprueba repositorio git y carpetas públicas (`AlmacenPrivado`).
4. *¿Se cifran los archivos?* No (H-EVI-07).
5. *¿Qué pasa si el servidor se cae después de guardar el archivo y antes de confirmar la base?* Queda un archivo huérfano (H-EVI-08).

## Errores conceptuales a evitar

- Decir que la extensión del cliente forma parte del nombre en disco: siempre es `.dat`.
- Decir que `borrar` puede fallar con un error visible para el usuario: se registra y se ignora.
- Decir que `validarBase` comprueba los permisos del sistema operativo.
