# 05_EVIDENCIAS — `EvidenciaController` y `EvidenciaDtos`

> Código: `backend/src/main/java/com/incidesec/backend/evidencias/web/EvidenciaController.java` (98 líneas) y `.../web/dto/EvidenciaDtos.java` (22 líneas). Verificado el 2026-11-25 en `main` (`2709d22`) y con `javap -p` (clases del 2026-11-17, fuentes del 2026-11-09).
>
> Plantilla A–J como en `01_ENTIDAD_Y_REPOSITORIO.md`.

## 0. Los archivos

### 0.1 Dónde viven y por qué

- **Rutas:** `com.incidesec.backend.evidencias.web` (controlador) y `com.incidesec.backend.evidencias.web.dto` (DTO). `CLAUDE.md` («Arquitectura»): `web` y `web/dto` contienen controladores REST y DTO (*records*), validan la entrada y autorizan (`@PreAuthorize`).
- **Problema que resuelven:** exponer 5 endpoints REST bajo `/api/incidentes/{incidenteId}/evidencias`, exigir el permiso de cada uno, rechazar archivos excesivos antes de leerlos y devolver respuestas que **nunca** contienen la ruta privada ni la organización.
- **Quién los llama:** el `DispatcherServlet` de Spring MVC, desde `frontend/src/features/evidencias/api/evidenciasApi.ts` (los 5 endpoints), `EvidenciasIT` (MockMvc) y la carpeta «Evidencias» de `backend/postman/IncideSec.postman_collection.json` (7 peticiones; **no ejecutadas**; solo se vio el texto).
- **A quién llaman:** el controlador solo a `EvidenciaService` y a `EvidenciaValidador.MAX_BYTES`; los DTO a nadie.
- **Controles de seguridad:** `@PreAuthorize` con autoridades `PERM_EVIDENCIAS_LEER` / `PERM_EVIDENCIAS_GESTIONAR` (prefijo `PERM_` que añade el módulo `seguridad`); el actor llega por `@AuthenticationPrincipal UsuarioAutenticado`, que construye el filtro de sesión (`../../01_SEGURIDAD/`); **ningún endpoint recibe una organización**; `@Valid` sobre el único cuerpo JSON; la descarga fuerza cabeceras defensivas.
- **Permisos (`Permisos.java:32-33` y `93-94`):** `EVIDENCIAS_LEER` «Consultar y descargar evidencias de los incidentes»; `EVIDENCIAS_GESTIONAR` «Registrar evidencias y cambiar su estado de conservación».

### 0.2 Imports y anotaciones de clase del controlador (líneas 1–46)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3–6 | `IOException`, `StandardCharsets`, `List`, `UUID` | Error de lectura del archivo subido; UTF-8 para el nombre del adjunto; tipos de entrada y salida |
| 8–13 | `CacheControl`, `ContentDisposition`, `HttpHeaders`, `HttpStatus`, `MediaType`, `ResponseEntity` | Construcción de la respuesta de descarga |
| 14 | `@PreAuthorize` | **Autorización por método** (se evalúa antes de ejecutar el método) |
| 15 | `@AuthenticationPrincipal` | Inyecta el principal de la sesión |
| 16–24 | `GetMapping`, `PatchMapping`, `PathVariable`, `PostMapping`, `RequestBody`, `RequestMapping`, `RequestPart`, `ResponseStatus`, `RestController` | Anotaciones de Spring MVC |
| 25 | `MultipartFile` | Archivo recibido en una petición `multipart/form-data` |
| 27–31 | Servicio, `Archivo`, `EvidenciaValidador`, `CambiarEstadoRequest`, `EvidenciaResponse` | Colaboradores y tipos |
| 32–33 | `UsuarioAutenticado`, `ApiException` | Del módulo `seguridad` |
| 35 | `jakarta.validation.Valid` | Dispara **Bean Validation** |
| 37 | Javadoc | «Lectura: EVIDENCIAS_LEER. Alta y cambio de estado: EVIDENCIAS_GESTIONAR» |
| 38–40 | `@RestController @RequestMapping("/api/incidentes/{incidenteId}/evidencias") public class EvidenciaController` | Respuestas en JSON (excepto la descarga); prefijo común con el UUID del incidente |
| 42 | `private final EvidenciaService servicio` | Única dependencia |

### 0.3 Tabla de endpoints

| Método y ruta | Autoridad | Servicio | Éxito | Errores propios |
|---|---|---|---|---|
| `POST /api/incidentes/{incidenteId}/evidencias` (`multipart`, parte `archivo`) | `PERM_EVIDENCIAS_GESTIONAR` | `registrar` | `201 EvidenciaResponse` | `413 ARCHIVO_DEMASIADO_GRANDE`, `400 ARCHIVO_INVALIDO`, `415 TIPO_NO_PERMITIDO`, `404 NO_ENCONTRADO`, `409 INCIDENTE_CERRADO`, `503 ALMACENAMIENTO_NO_CONFIGURADO`, `500 ALMACENAMIENTO_FALLIDO` |
| `GET …/evidencias` | `PERM_EVIDENCIAS_LEER` | `listar` | `200 List<EvidenciaResponse>` | `404 NO_ENCONTRADO` |
| `GET …/evidencias/{id}` | `PERM_EVIDENCIAS_LEER` | `obtener` | `200 EvidenciaResponse` | `404 NO_ENCONTRADO` |
| `GET …/evidencias/{id}/archivo` | `PERM_EVIDENCIAS_LEER` | `descargar` | `200` binario (`application/octet-stream`) | `404 NO_ENCONTRADO`, `500 EVIDENCIA_NO_DISPONIBLE` |
| `PATCH …/evidencias/{id}/estado` (JSON) | `PERM_EVIDENCIAS_GESTIONAR` | `cambiarEstado` | `200 EvidenciaResponse` | `400 VALIDACION_FALLIDA` / `SOLICITUD_INVALIDA`, `404 NO_ENCONTRADO` |

Comunes (los pone `seguridad`): `401` sin sesión, `403 ACCESO_DENEGADO` sin el permiso, `403` por CSRF en `POST` y `PATCH` con cookie, `400 SOLICITUD_INVALIDA` si un UUID de la ruta no lo es. `413 ARCHIVO_DEMASIADO_GRANDE` también lo produce `GlobalExceptionHandler.handleMaxUploadSizeExceededException` (`GlobalExceptionHandler.java:33-39`) cuando el archivo supera el límite del contenedor (`spring.servlet.multipart.max-file-size=11MB`, `max-request-size=12MB`; `application.properties:92-93`).

**Asimetría de permisos (H-EVI-15):** ningún endpoint exige `INCIDENTES_LEER`. Con `EVIDENCIAS_LEER` y el UUID de un incidente de su organización se pueden listar y descargar sus evidencias sin ver el incidente. `EvidenciasIT.lectoresNoGestionanYQuienNoTienePermisoNoVeNada` solo prueba el sentido inverso (con `INCIDENTES_LEER` y sin `EVIDENCIAS_LEER` → 403).

### 0.4 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **DTO** | Un «paquete de datos» para la API | *Record* inmutable distinto de la entidad | `EvidenciaResponse`, `CambiarEstadoRequest`: la entidad `Evidencia` nunca sale |
| **`multipart/form-data`** | La forma en que el navegador envía archivos | Cuerpo HTTP dividido en partes con nombre | La parte se llama `archivo` |
| **`@PreAuthorize`** | Permiso exigido antes de entrar al método | Expresión SpEL sobre las autoridades del principal | `hasAuthority('PERM_EVIDENCIAS_LEER')` |
| **`Content-Disposition: attachment`** | «Descarga esto, no lo abras» | Cabecera que obliga al navegador a guardar el archivo | Evita que un archivo se interprete en el navegador |
| **`X-Content-Type-Options: nosniff`** | El navegador no «adivina» el tipo | Cabecera que impide el *MIME sniffing* | La añade Spring Security por defecto (H-EVI-19) |
| **CSP `sandbox`** | Aísla el documento descargado | `Content-Security-Policy: default-src 'none'; sandbox` | Defensa en profundidad si algo se abriera en el navegador |
| **ETag** | Etiqueta del contenido | Cabecera `ETag` con la huella | Se envía con el SHA-256 entre comillas |
| **`Cache-Control: no-store`** | «No guardes esto en caché» | Prohíbe almacenar la respuesta | Las evidencias no quedan en cachés compartidas |
| **Bean Validation** | Reglas declarativas sobre el cuerpo | Anotaciones `@NotNull`, `@Pattern` evaluadas por `@Valid` | Valida `estado` |

## 1. `public EvidenciaController(EvidenciaService servicio)` (líneas 44–46)

- **A.** Constructor público.
- **B.** Inyección por constructor.
- **C.** El servicio. **D.** Asigna el campo. **E.** Spring. **F.** Instancia lista. **G.** No aplica.
- **H.** Dependencia única y obligatoria. **I.** Indirecta (`EvidenciasIT`). **J.** Trivial.

## 2. `registrar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId, @RequestPart("archivo") MultipartFile archivo)`: `POST` (líneas 48–62)

- **A.** `@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_GESTIONAR')") public EvidenciaResponse registrar(...)`.
- **B.** Recibir el archivo y delegar el alta.
- **C.** `actor` (sesión), `incidenteId` (ruta, UUID), parte `archivo` (obligatoria; si falta, error de Spring MVC con `400`: POR_VERIFICAR el código exacto, no probado).
- **D.**
  1. `@PreAuthorize`: sin el permiso → `403 ACCESO_DENEGADO`.
  2. Líneas 53–56: `archivo.getSize() > EvidenciaValidador.MAX_BYTES` → `413 ARCHIVO_DEMASIADO_GRANDE` «La evidencia supera el tamano maximo permitido (10 MB).» **Antes** de leer el contenido. Este tamaño es el **declarado** por la parte multipart.
  3. Líneas 57–58: `servicio.registrar(actor, incidenteId, archivo.getBytes(), archivo.getOriginalFilename())` (todo el archivo se carga en memoria, ≤ 10 MB).
  4. Líneas 59–61: `IOException` al leer → `400 ARCHIVO_INVALIDO` «No se pudo leer el archivo.».
- **E.** `evidenciasApi.subir` (por `useSubirEvidencia`, en `EvidenciasPanel.elegir`), `EvidenciasIT`, Postman. Llama a `EvidenciaService.registrar`.
- **F.** `201 EvidenciaResponse` o error. `@ResponseStatus` fija 201.
- **G.** Archivo de 10 MB + 1 byte → 413 en el controlador; de 12 MB → 413 en `GlobalExceptionHandler` (contenedor), mismo código `ARCHIVO_DEMASIADO_GRANDE`.
- **H.** El controlador valida el tamaño por **conveniencia** y rapidez; el servicio vuelve a validar sobre los bytes reales (`EvidenciaValidador.analizar`).
- **I.** `EvidenciasIT.registraEvidenciaAsociadaAlIncidenteConHash…`, `lectoresNoGestionan…` (403), `rechazaTiposNoPermitidos…` (413 con 11 MB − 1), `aceptaExactamente10MBYRechazaUnByteMasYLosExcesosDelContenedor` (límites 10 MB, 10 MB + 1 y 12 MB), `sinTokenDa401`.
- **J.** «¿Quién decide la organización?» La sesión; ni la ruta ni el cuerpo llevan un `organizacionId`.

## 3. `listar(actor, @PathVariable UUID incidenteId)`: `GET` (líneas 64–68)

- **A.** `@GetMapping @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')") public List<EvidenciaResponse> listar(...)`.
- **B.** Listar las evidencias del incidente. **C.** `actor`, `incidenteId`.
- **D.** `return servicio.listar(actor, incidenteId)`.
- **E.** `evidenciasApi.listar` (por `useEvidencias`, solo con `EVIDENCIAS_LEER`), `EvidenciasIT`, Postman. Llama a `EvidenciaService.listar`.
- **F.** `200` (lista, quizá `[]`) o `404`.
- **G.** Sin permiso → 403; incidente ajeno → 404.
- **H.** Sin lógica. **I.** `registraEvidencia…`, `lectoresNoGestionan…`, `unaOrganizacionNoAccede…`.
- **J.** «¿Hay paginación?» No (H-EVI-01).

## 4. `obtener(actor, @PathVariable UUID incidenteId, @PathVariable UUID id)`: `GET /{id}` (líneas 70–74)

- **A.** `@GetMapping("/{id}") @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')") public EvidenciaResponse obtener(...)`.
- **B.** Consultar los metadatos de una evidencia. **C.** `actor`, `incidenteId`, `id`.
- **D.** `return servicio.obtener(actor, incidenteId, id)`.
- **E.** **No hay llamador en el frontend** (`evidenciasApi` no define `obtener`; `Grep`); lo usan `EvidenciasIT` y Postman. Llama a `EvidenciaService.obtener`.
- **F.** `200` o `404`. **G.** Evidencia de otro incidente → 404.
- **H.** Sin lógica. **I.** `registraEvidencia…`, `unaOrganizacionNoAccede…`.
- **J.** «¿Para qué existe si la interfaz no lo usa?» Es parte del contrato REST (Postman y pruebas); la lista ya trae todos los campos.

## 5. `descargar(actor, @PathVariable UUID incidenteId, @PathVariable UUID id)`: `GET /{id}/archivo` (líneas 76–90)

- **A.** `@GetMapping("/{id}/archivo") @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')") public ResponseEntity<byte[]> descargar(...)`.
- **B.** Entregar el archivo **como descarga**, sin que nada se interprete ni ejecute en el navegador.
- **C.** `actor`, `incidenteId`, `id`.
- **D.**
  1. Línea 81: `Archivo a = servicio.descargar(actor, incidenteId, id)` (verifica el SHA-256 y audita).
  2. Línea 83: `contentType(MediaType.APPLICATION_OCTET_STREAM)`: nunca el tipo detectado.
  3. Línea 84: `Content-Security-Policy: default-src 'none'; sandbox`.
  4. Línea 85: `Content-Disposition: attachment; filename*=UTF-8''<nombre codificado>` (`ContentDisposition.attachment().filename(a.nombre(), UTF_8)`: codifica con RFC 5987 los caracteres no ASCII, comillas y saltos de línea).
  5. Línea 86: `X-Evidencia-Sha256: <huella>` (minúsculas).
  6. Línea 87: `eTag("\"" + a.sha256() + "\"")`.
  7. Línea 88: `cacheControl(CacheControl.noStore())`.
  8. Línea 89: `body(a.bytes())`.
- **E.** `evidenciasApi.descargar` (por `EvidenciasPanel.Tarjeta.descargar`), `EvidenciasIT`, Postman. Llama a `EvidenciaService.descargar`.
- **F.** `200` con binario; cada descarga queda auditada. `X-Content-Type-Options: nosniff` **no** lo añade este método: lo añade Spring Security (`SecurityConfig.java:58` solo personaliza `referrerPolicy`; POR_VERIFICAR que no haya otra configuración; `EvidenciasIT` línea 150 comprueba que llega, con un único valor).
- **G.** Archivo alterado → `500 EVIDENCIA_NO_DISPONIBLE` (cuerpo JSON de `ApiError`, sin ruta).
- **H.** Cuatro defensas redundantes (octet-stream, `attachment`, `nosniff`, CSP `sandbox`) para que un PDF o un `.html` renombrado nunca se ejecute en el origen de IncideSec. El nombre original viaja codificado: no permite inyectar cabeceras.
- **I.** `EvidenciasIT.descargaElArchivoIntactoComoAdjuntoSinInterpretarlo` (4 cabeceras, SHA y bytes idénticos), `elNombreConCaracteresEspecialesSeEntregaCodificadoEnContentDisposition`, `detectaArchivoAlteradoRutaManipuladaYArchivoFaltante`, `cadaDescargaQuedaAuditada…`.
- **J.** «¿Por qué el hash va también en una cabecera?» Para que el cliente verifique la integridad **sin otra petición** (el panel lo recalcula en el navegador, `07_FRONTEND.md`). La cabecera no es una prueba contra un atacante que controle la respuesta.

## 6. `cambiarEstado(actor, @PathVariable UUID incidenteId, @PathVariable UUID id, @Valid @RequestBody CambiarEstadoRequest req)`: `PATCH /{id}/estado` (líneas 92–97)

- **A.** `@PatchMapping("/{id}/estado") @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_GESTIONAR')") public EvidenciaResponse cambiarEstado(...)`.
- **B.** Cambiar el estado de conservación.
- **C.** `incidenteId`, `id` y el cuerpo `{estado, retencionHasta?}`.
- **D.** `return servicio.cambiarEstado(actor, incidenteId, id, req.estado(), req.retencionHasta())`.
- **E.** `evidenciasApi.cambiarEstado` (por `useEstadoEvidencia`, en `Tarjeta.aplicar`), `EvidenciasIT`, Postman. Llama a `EvidenciaService.cambiarEstado`.
- **F.** `200 EvidenciaResponse`, `400` o `404`.
- **G.** `{"estado":"BORRADA"}` → `400 VALIDACION_FALLIDA` (`@Pattern`); `{"estado":"ARCHIVADA","retencionHasta":"…"}` → `400 SOLICITUD_INVALIDA` (servicio).
- **H.** `@Valid` corta la petición antes del servicio; la regla de la fecha vive en el servicio.
- **I.** `cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria`, `lectoresNoGestionan…` (403).
- **J.** «¿Se puede borrar una evidencia?» No existe ningún endpoint de borrado; el estado más restrictivo es `ARCHIVADA`.

## 7. `EvidenciaDtos` (líneas 9–22)

- **Líneas 3–7:** `Instant`, `UUID`, `@NotNull`, `@Pattern` (Jakarta Validation). **Línea 9:** Javadoc «Nunca incluyen ruta_privada ni organizacionId». **Línea 10:** `public final class EvidenciaDtos`, contenedor de los dos *records*.
- **A.** `private EvidenciaDtos()` (líneas 12–13): constructor privado vacío. **B.** Impedir la instanciación. **C–D.** Ninguna / vacío. **E.** Nadie. **F.** Nada. **G.** No aplica. **H.** Agrupa DTO sin crear instancias. **I.** Ninguna. **J.** Trivial. **(1 método explícito.)**

### 7.1 `public record EvidenciaResponse(...)` (líneas 15–17)

| Componente | Tipo | Origen (`Evidencia`) | Nota |
|---|---|---|---|
| `id` | `UUID` | `getId()` | |
| `incidenteId` | `UUID` | `getIncidenteId()` | |
| `nombreOriginal` | `String` | `getNombreOriginal()` | ya saneado |
| `mime` | `String` | `getMime()` | tipo detectado; puede ser nulo en teoría |
| `tamanoBytes` | `long` | `getTamanoBytes()` | |
| `sha256` | `String` | `getSha256().toLowerCase()` | 64 caracteres |
| `estado` | `String` | `getEstado()` | `VIGENTE`, `RETENIDA` o `ARCHIVADA` |
| `subidaPor` | `UUID` | `getSubidaPor()` | |
| `subidaPorNombre` | `String` | `usuarios.findById(...)` | `null` si no disponible |
| `creadaAt` | `Instant` | `getCreadaAt()` | |
| `retencionHasta` | `Instant` | `getRetencionHasta()` | puede ser `null` |

**Sin** `rutaPrivada` ni `organizacionId` (verificado con `javap`: 11 campos). Miembros implícitos: constructor canónico, `toString`, `hashCode`, `equals`, 11 accesores. **Sin validación** (es salida). Probado: `EvidenciasIT.registraEvidencia…` (`jsonPath("$.rutaPrivada").doesNotExist()`, `organizacionId`).

### 7.2 `public record CambiarEstadoRequest(@NotNull @Pattern(regexp = "^(VIGENTE|RETENIDA|ARCHIVADA)$") String estado, Instant retencionHasta)` (líneas 19–21)

- **Campos:** `estado` obligatorio y con valor de la lista; `retencionHasta` opcional (JSON ISO-8601 como `Instant`).
- **Reglas:** `@NotNull` (falta → 400 `VALIDACION_FALLIDA`); `@Pattern` (otro valor, **incluido minúsculas** → 400). La regla «solo con RETENIDA y futura» está en el servicio (Javadoc de la línea 19).
- **Límite:** un `retencionHasta` mal formado (`"mañana"`) lo rechaza Jackson → `400 SOLICITUD_INVALIDA` (`GlobalExceptionHandler`; POR_VERIFICAR no probado).
- Miembros implícitos: constructor canónico, `toString`, `hashCode`, `equals`, `estado()`, `retencionHasta()`.
- **J.** «¿Puede el cliente enviar `organizacionId`?» El *record* no lo tiene; si lo envía, la propiedad desconocida no llega al servicio (si Jackson la ignora o la rechaza: POR_VERIFICAR; en ambos casos no se usa).

**Métodos explícitos de este archivo: 6** (constructor + 5 endpoints) en el controlador y **1** en `EvidenciaDtos` (constructor privado); los dos *records* tienen 0 explícitos.

## Cómo explicarlo en voz alta (1 minuto)

«El controlador expone cinco endpoints bajo `/api/incidentes/{id}/evidencias`: subir, listar, consultar, descargar y cambiar el estado. Cada uno exige su permiso con `@PreAuthorize` y ninguno recibe la organización, que sale de la sesión. La subida corta rápido si el archivo declara más de 10 MB. La descarga es siempre un adjunto binario con cuatro cabeceras defensivas, el hash en una cabecera y sin caché. Los DTO no incluyen nunca la ruta privada ni la organización; el único cuerpo JSON, el cambio de estado, se valida con una lista cerrada de tres valores.»

## Preguntas difíciles

1. *¿Por qué un PDF no se muestra en el navegador al descargarlo?* Porque la respuesta es `application/octet-stream` con `attachment`, `nosniff` y CSP `sandbox`; nada se interpreta en el origen de IncideSec.
2. *¿Quién añade `nosniff`?* Spring Security por defecto, no el controlador (H-EVI-19); `EvidenciasIT` comprueba que llega.
3. *¿Qué pasa si envío `organizacionId` en el JSON de estado?* El *record* no lo tiene; no llega al servicio (si Jackson lo ignora o lo rechaza: POR_VERIFICAR).
4. *¿Cuántos códigos puede dar la subida por tamaño?* Siempre `413 ARCHIVO_DEMASIADO_GRANDE`, desde tres sitios: el controlador, el validador y el contenedor.
5. *¿Por qué `listar` y `descargar` no exigen `INCIDENTES_LEER`?* El diseño actual solo pide `EVIDENCIAS_LEER` (H-EVI-15).

## Errores conceptuales a evitar

- Decir que el cliente puede elegir el tipo de la descarga.
- Decir que el controlador calcula o valida la huella: lo hace el servicio.
- Decir que `obtener` lo usa la interfaz: no tiene llamador en el frontend.
