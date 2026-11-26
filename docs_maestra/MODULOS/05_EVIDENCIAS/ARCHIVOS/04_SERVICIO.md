# 05_EVIDENCIAS — `EvidenciaService`

> Código: `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaService.java` (178 líneas). Verificado el 2026-11-25 en `main` (`2709d22`) y con `javap -p` (clases del 2026-11-17, fuente del 2026-11-09; último commit del paquete `f885f93`).
>
> Plantilla A–J como en `01_ENTIDAD_Y_REPOSITORIO.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.evidencias.servicio`.
- **Por qué esa carpeta:** `CLAUDE.md` («Arquitectura») pone aquí la lógica transaccional; el controlador no tiene lógica.
- **Problema que resuelve:** orquestar el ciclo de vida de una evidencia: comprobar que el incidente es de la organización de la sesión, validar el archivo, guardarlo en disco, registrar metadatos, historial y auditoría **en la misma transacción**, verificar su integridad al descargarlo y cambiar su estado de conservación.
- **Quién lo llama:** `EvidenciaController` (los 5 métodos públicos de negocio). Ningún otro paquete lo importa (`Grep`).
- **A quién llama:**
  - `EvidenciaRepository` (metadatos), `IncidenteRepository.findByIdAndOrganizacionIdAndDeletedAtIsNull`, `AccionSeguimientoRepository` (historial del incidente), `UsuarioRepository.findById` (nombre de quien subió);
  - `AuditoriaService.registrarAtomico`;
  - `EvidenciaAlmacen` (disco) y `EvidenciaValidador`;
  - `EstadoIncidente` (¿incidente final?), `TransactionSynchronizationManager` (confirmación o `rollback`).
- **Entradas y salidas:** `UsuarioAutenticado` (organización y usuario **de la sesión**), UUID del incidente y de la evidencia, bytes, nombre, estado y fecha; salidas: `EvidenciaResponse`, lista, `Archivo`.
- **Resultado observable:** filas en `evidencias`, `acciones_seguimiento` y `eventos_auditoria`; archivo en disco; respuestas 201/200 y los errores del §0.4.
- **Controles de seguridad:**
  - la organización **siempre** sale del principal (`actor.organizacionId()`), nunca del cliente;
  - incidente o evidencia ajenos, de otro incidente o con `deleted_at`: `404 NO_ENCONTRADO` (no se revela su existencia);
  - SHA-256 calculado por el servidor y **reverificado** en cada descarga; fallo → `500 EVIDENCIA_NO_DISPONIBLE`;
  - cada alta, cada cambio de estado y **cada descarga** deja un evento de auditoría; alta y cambio de estado dejan además una acción en el historial del incidente, **sin nombre de archivo ni huella**.

### 0.2 Imports y anotaciones de clase (líneas 1–61)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3–4 | `MessageDigest`, `NoSuchAlgorithmException` | **SHA-256** de la biblioteca estándar y su excepción comprobada |
| 5–9 | `Instant`, `HexFormat`, `List`, `Objects`, `UUID` | Fechas, hexadecimal, lista, `Objects.equals` (compara con `null`) |
| 11–12 | `Logger`, `LoggerFactory` | Registro de eventos de integridad |
| 13 | `HttpStatus` | Códigos de las `ApiException` |
| 14–15 | `@Service`, `@Transactional` | *Bean* de servicio y **transacción declarativa** |
| 16–17 | `TransactionSynchronization`, `TransactionSynchronizationManager` | **Sincronización de transacción**: ejecutar código cuando la transacción termina |
| 19–30 | Entidad, repositorios, DTO, `AccionSeguimiento`, `Incidente`, `EstadoIncidente`, `UsuarioAutenticado`, `AuditoriaService`, `ApiException` | Colaboradores; los de `incidentes` y `seguridad` son de **otros módulos** |
| 32–37 | Javadoc | Resumen del contrato: organización del principal, 404 uniforme, cadena de custodia, SHA-256 reverificado, historial y auditoría en la misma transacción |
| 38–39 | `@Service public class EvidenciaService` | *Bean* singleton |
| 41 | `private static final Logger log` | Solo se usa en `descargar` |
| 43–44 | `public record Archivo(byte[] bytes, String nombre, String sha256)` | Resultado interno de `descargar` hacia el controlador: no es un DTO de la API |
| 46–51 | Seis campos `private final` | Colaboradores inyectados por constructor |

### 0.3 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **Cadena de custodia** | Poder demostrar que la evidencia no cambió | Registro de quién, cuándo y con qué huella se almacenó y accedió | Archivo sin modificar + SHA-256 + auditoría de alta y de cada descarga |
| **SHA-256** | Una «huella digital» de 64 caracteres | Función hash criptográfica: mismo contenido → misma huella; un bit distinto → otra | Se calcula al subir y se vuelve a calcular al descargar |
| **Transacción (`@Transactional`)** | Todo se guarda, o no se guarda nada | Unidad atómica de la base de datos; Spring la abre y confirma/revierte alrededor del método | `registrar`, `descargar` y `cambiarEstado` |
| **`readOnly = true`** | Solo lectura | Indicación al gestor de transacciones (optimización) | `listar` y `obtener` |
| **`afterCompletion`** | Código que corre cuando la transacción acabó | Método de `TransactionSynchronization` con estado `STATUS_COMMITTED` (0), `STATUS_ROLLED_BACK` (1) o `STATUS_UNKNOWN` (2) | Borra el archivo si hubo *rollback* |
| **Auditoría atómica** | Registrar el hecho dentro de la misma operación | `registrarAtomico` participa en la transacción del llamador; si falla, se revierte todo | `EVIDENCIA_REGISTRADA`, `EVIDENCIA_DESCARGADA`, `EVIDENCIA_ESTADO_CAMBIADO` |
| **Historial del incidente** | La bitácora visible de un incidente | Tabla `acciones_seguimiento` | Acciones `EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` |
| **404 uniforme** | «No existe» para lo ajeno y lo inexistente | No distinguir ambos casos para no revelar datos | `ApiException.noEncontrado("Incidente"/"Evidencia")` |
| **Principal** | El usuario autenticado de la petición | `UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre)` | Fuente de la organización |
| **Flush** | Enviar los cambios a la base ya | `saveAndFlush` ejecuta el `INSERT`/`UPDATE` sin esperar al final de la transacción | Hace aflorar los errores de las FK/`CHECK` antes de escribir historial y auditoría |

### 0.4 Errores que produce el servicio

| HTTP | Código | Dónde | Mensaje |
|---:|---|---|---|
| 404 | `NO_ENCONTRADO` | `incidente`, `evidencia` | «Incidente no encontrado.» / «Evidencia no encontrado.» |
| 409 | `INCIDENTE_CERRADO` | `registrar` | «El incidente esta cerrado: reabralo para agregar evidencias.» |
| 503 | `ALMACENAMIENTO_NO_CONFIGURADO` | `registrar` (y `EvidenciaAlmacen`) | «El almacenamiento de evidencias no esta configurado.» |
| 400 / 413 / 415 | `ARCHIVO_INVALIDO` / `ARCHIVO_DEMASIADO_GRANDE` / `TIPO_NO_PERMITIDO` | `registrar` (vía `EvidenciaValidador`) | ver `03_VALIDADOR.md` |
| 500 | `ALMACENAMIENTO_FALLIDO` | `EvidenciaAlmacen.guardar/leer/resolver` | «No se pudo guardar la evidencia.» / «La evidencia no esta disponible.» |
| 500 | `EVIDENCIA_NO_DISPONIBLE` | `descargar` | «La evidencia no esta disponible.» (archivo ausente, alterado o de tamaño distinto) |
| 400 | `SOLICITUD_INVALIDA` | `cambiarEstado` | «La fecha de retencion solo aplica al estado RETENIDA.» / «La fecha de retencion debe ser futura.» |

## 1. `public EvidenciaService(EvidenciaRepository, IncidenteRepository, AccionSeguimientoRepository, UsuarioRepository, AuditoriaService, EvidenciaAlmacen)` (líneas 53–61)

- **A.** Constructor público de 6 parámetros.
- **B.** **Inyección por constructor** de los seis colaboradores.
- **C.** Los *beans* de Spring.
- **D.** Asigna los seis campos `final`.
- **E.** Spring al crear el *bean*; las pruebas de integración lo usan a través de MockMvc.
- **F.** Instancia lista; sin efectos.
- **G.** No aplica.
- **H.** Dependencias explícitas e inmutables. Obsérvese que el servicio usa **cuatro repositorios/servicios de otros módulos** (`incidentes`, `seguridad`): acoplamiento deliberado (el incidente y el historial son del módulo `incidentes`).
- **I.** Indirecta (`EvidenciasIT`). **No hay prueba unitaria del servicio con *mocks*** (H-EVI-13).
- **J.** Trivial.

## 2. `public EvidenciaResponse registrar(UsuarioAutenticado actor, UUID incidenteId, byte[] datos, String nombreCliente)` (líneas 63–87; `@Transactional` en la 63)

- **A.** `@Transactional`; devuelve `EvidenciaResponse`.
- **B.** Dar de alta una evidencia.
- **C.** `actor` (sesión), `incidenteId` (URL), `datos` (contenido), `nombreCliente` (`getOriginalFilename()`, no confiable).
- **D.**
  1. Línea 65: `org = actor.organizacionId()`.
  2. Línea 66: `inc = incidente(org, incidenteId)` → 404 si no es de la organización o tiene `deleted_at`.
  3. Líneas 67–69: si `EstadoIncidente.de(inc.getEstado()).map(EstadoIncidente::esFinal).orElse(false)` (CERRADO o FALSO_POSITIVO; un estado desconocido **no** bloquea) → `409 INCIDENTE_CERRADO`.
  4. Líneas 70–73: `!almacen.configurado()` → `503 ALMACENAMIENTO_NO_CONFIGURADO`.
  5. Línea 74: `nombre = EvidenciaValidador.nombreSeguro(nombreCliente)`.
  6. Línea 75: `tipo = EvidenciaValidador.analizar(datos, nombre)` → 400/413/415.
  7. Línea 76: `ruta = almacen.guardar(org, incidenteId, datos)` (el archivo ya está en disco).
  8. Líneas 77–79: `alTerminar(fin -> { if (fin == STATUS_ROLLED_BACK) almacen.borrar(org, incidenteId, ruta); })`: si la transacción se revierte, el archivo se elimina.
  9. Línea 80: `sha = sha256(datos)`.
  10. Línea 81: `evidencias.saveAndFlush(new Evidencia(org, incidenteId, actor.usuarioId(), nombre, ruta, tipo.mime(), datos.length, sha))`.
  11. Líneas 82–83: `historial(actor, incidenteId, "EVIDENCIA_REGISTRADA", "evidencia " + e.getId() + " (" + datos.length + " bytes)")`: **solo el identificador y el tamaño**, nunca el nombre del archivo (quien solo tiene `INCIDENTES_LEER` lee el historial).
  12. Líneas 84–85: `auditoria.registrarAtomico(org, actor.usuarioId(), "EVIDENCIA_REGISTRADA", "evidencia", e.getId(), "incidente:" + incidenteId + ",bytes:" + datos.length)`.
  13. Línea 86: `respuesta(e, actor)`.
- **E.** `EvidenciaController.registrar`. Llama a `incidente`, `EstadoIncidente`, `EvidenciaAlmacen`, `EvidenciaValidador`, `alTerminar`, `sha256`, `EvidenciaRepository`, `historial`, `AuditoriaService` y `respuesta`.
- **F.** `EvidenciaResponse` (HTTP 201). Efectos: un archivo, una fila en `evidencias`, una en `acciones_seguimiento`, una en `eventos_auditoria`. Si algo falla desde el paso 7, la transacción se revierte y el archivo se borra.
- **G.** PDF de 31 bytes a un incidente `NUEVO`: 201 con `sha256` calculada; subir al mismo incidente tras `FALSO_POSITIVO` → 409.
- **H.** El orden «incidente → estado → almacén configurado → contenido» da el error más barato y más informativo primero; guardar el archivo antes de insertar permite que el `rollback` lo limpie. La validación de contenido ocurre **después** de comprobar el incidente (un archivo inválido contra un incidente ajeno da 404).
- **I.** `EvidenciasIT.registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria`, `noSeAgreganEvidenciasAUnIncidenteCerradoPeroSePuedenConsultar`, `rechazaTiposNoPermitidos…`, `elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento`, `unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra`. La limpieza por `rollback` (paso 8) **no tiene prueba directa** (H-EVI-13).
- **J.** «¿Qué pasa si falla la inserción en la base?» La excepción revierte la transacción, `afterCompletion(STATUS_ROLLED_BACK)` borra el archivo; no queda huérfano (salvo caída del proceso, H-EVI-08).

## 3. `public List<EvidenciaResponse> listar(UsuarioAutenticado actor, UUID incidenteId)` (líneas 89–94; `@Transactional(readOnly = true)`)

- **A.** Devuelve la lista de respuestas.
- **B.** Listar las evidencias de un incidente.
- **C.** `actor`, `incidenteId`.
- **D.** (1) `incidente(org, incidenteId)` (404 si no es suyo; el resultado se ignora: solo valida). (2) `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(org, incidenteId)`. (3) `.stream().map(e -> respuesta(e, actor)).toList()`.
- **E.** `EvidenciaController.listar`. Llama a `incidente`, repositorio y `respuesta` (una vez por fila).
- **F.** Lista inmutable (posiblemente vacía). Sin escritura.
- **G.** Un incidente de otra organización → 404, **no** lista vacía. Un incidente propio sin evidencias → `[]`.
- **H.** Se distingue «incidente inexistente» de «sin evidencias». Sin paginación.
- **I.** `registraEvidencia…` (lista de 1), `unaOrganizacionNoAccedeANiModifica…` (404 y `[]`), `lectoresNoGestionan…`.
- **J.** «¿Escala a miles de evidencias?» No: sin paginación y con una consulta de usuario por fila (H-EVI-01).

## 4. `public EvidenciaResponse obtener(UsuarioAutenticado actor, UUID incidenteId, UUID id)` (líneas 96–99; `@Transactional(readOnly = true)`)

- **A.** Devuelve una respuesta.
- **B.** Consultar los metadatos de una evidencia.
- **C.** `actor`, incidente, evidencia.
- **D.** `return respuesta(evidencia(actor.organizacionId(), incidenteId, id), actor)`.
- **E.** `EvidenciaController.obtener`. Llama a `evidencia` y `respuesta`.
- **F.** `EvidenciaResponse` o 404.
- **G.** Evidencia de otro incidente de la misma organización → 404.
- **H.** Una sola vía de búsqueda para los tres métodos que reciben `id`.
- **I.** `registraEvidencia…` (`GET /{id}`), `unaOrganizacionNoAccede…`.
- **J.** Trivial.

## 5. `public Archivo descargar(UsuarioAutenticado actor, UUID incidenteId, UUID id)` (líneas 101–118; `@Transactional`)

- **A.** `@Transactional` (no `readOnly`: escribe auditoría); devuelve `Archivo`.
- **B.** Entregar el contenido verificado y dejar constancia de la descarga.
- **C.** `actor`, incidente, evidencia.
- **D.**
  1. Línea 105: `e = evidencia(org, incidenteId, id)` (404).
  2. Línea 106: `datos = almacen.leer(org, incidenteId, e.getRutaPrivada(), EvidenciaValidador.MAX_BYTES)`.
  3. Líneas 108–111: `datos == null` → `log.error("EVIDENCIA_ARCHIVO_AUSENTE org=… evidencia=…")` y `500 EVIDENCIA_NO_DISPONIBLE`.
  4. Líneas 112–115: si `!sha256(datos).equalsIgnoreCase(e.getSha256())` **o** `datos.length != e.getTamanoBytes()` → `log.error("EVIDENCIA_INTEGRIDAD_FALLIDA …")` y el mismo 500.
  5. Línea 116: `auditoria.registrarAtomico(org, actor.usuarioId(), "EVIDENCIA_DESCARGADA", "evidencia", id, "incidente:" + incidenteId)` (sin nombre ni ruta).
  6. Línea 117: `new Archivo(datos, e.getNombreOriginal(), e.getSha256().toLowerCase())`.
- **E.** `EvidenciaController.descargar`. Llama a `evidencia`, `EvidenciaAlmacen.leer`, `sha256`, `AuditoriaService`.
- **F.** `Archivo`; efecto: **un evento de auditoría por descarga** (la auditoría se escribe después de verificar: una descarga fallida no se audita como entregada).
- **G.** Archivo alterado en disco → 500 `EVIDENCIA_NO_DISPONIBLE`; `ruta_privada` manipulada → 500 (el almacén lo rechaza); archivo borrado → 500.
- **H.** Ausente o alterado es **pérdida de datos o manipulación**, no «no encontrado» (comentario de la línea 107). Se comprueba también el tamaño (redundante con el hash, defensa adicional). La comparación del hash **no** es en tiempo constante (`equalsIgnoreCase`): no es una comparación de secretos.
- **I.** `descargaElArchivoIntactoComoAdjuntoSinInterpretarlo`, `detectaArchivoAlteradoRutaManipuladaYArchivoFaltante`, `cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo`, `aceptaExactamente10MB…`.
- **J.** «¿Qué demuestra el SHA-256 al descargar?» Que el archivo en disco coincide con lo registrado en la base; **no** protege si alguien modifica ambos (H-EVI-05).

## 6. `public EvidenciaResponse cambiarEstado(UsuarioAutenticado actor, UUID incidenteId, UUID id, String estado, Instant retencionHasta)` (líneas 120–140; `@Transactional`)

- **A.** Devuelve la evidencia actualizada.
- **B.** Cambiar el estado de conservación (VIGENTE, RETENIDA, ARCHIVADA) y, para RETENIDA, la fecha de retención.
- **C.** `estado` ya validado por el DTO (`@NotNull @Pattern`), `retencionHasta` opcional.
- **D.**
  1. Línea 123: `e = evidencia(org, incidenteId, id)` (404).
  2. Líneas 124–126: `retencionHasta != null && !estado.equals("RETENIDA")` → `400 SOLICITUD_INVALIDA` «La fecha de retencion solo aplica al estado RETENIDA.».
  3. Líneas 127–129: `retencionHasta != null && !retencionHasta.isAfter(Instant.now())` → `400` «La fecha de retencion debe ser futura.».
  4. Línea 131: `nueva = (estado == RETENIDA && retencionHasta != null) ? retencionHasta.truncatedTo(MICROS) : null` (PostgreSQL guarda microsegundos).
  5. Línea 132: si `e.getEstado().equals(estado) && Objects.equals(e.getRetencionHasta(), nueva)` → devuelve la respuesta **sin escribir** historial ni auditoría (idempotente).
  6. Líneas 133–136: guarda `anterior`, `setEstado`, `setRetencionHasta(nueva)`, `saveAndFlush(e)`.
  7. Línea 137: `historial(..., "EVIDENCIA_ESTADO", "evidencia " + id + ": " + anterior + " -> " + estado)`.
  8. Líneas 138–139: `auditoria.registrarAtomico(..., "EVIDENCIA_ESTADO_CAMBIADO", "evidencia", id, "DE:" + anterior + ",A:" + estado)` y `respuesta`.
- **E.** `EvidenciaController.cambiarEstado`. Llama a `evidencia`, repositorio, `historial`, `AuditoriaService`, `respuesta`.
- **F.** `EvidenciaResponse` (200). Efectos: `UPDATE` de `estado` y `retencion_hasta`, una acción de historial y un evento de auditoría (salvo la rama idempotente).
- **G.** `RETENIDA` + fecha futura → ok; `ARCHIVADA` + fecha → 400; `RETENIDA` + fecha pasada → 400; `RETENIDA` sin fecha tras tener una → la fecha se **borra** (`nueva = null`). Se puede cambiar el estado de una evidencia de un incidente **cerrado**.
- **H.** Conservar evidencias tras el cierre es legítimo (`EvidenciasIT`, línea 230). La retención es solo un **metadato**: nada la hace cumplir (H-EVI-06). No hay máquina de estados: cualquier estado puede pasar a cualquier otro.
- **I.** `cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria` (200, 400 ×3, dos filas de historial y dos de auditoría), `noSeAgreganEvidenciasAUnIncidenteCerrado…` (ARCHIVADA tras cierre). La rama idempotente (paso 5) **no tiene prueba**.
- **J.** «¿Dos usuarios cambian el estado a la vez?» No hay `@Version` ni bloqueo: gana el último y ambos quedan en el historial (H-EVI-09).

## 7. `private Incidente incidente(UUID org, UUID id)` (líneas 142–144)

- **A.** Privado.
- **B.** Cargar el incidente de la organización o fallar.
- **C.** Organización e incidente.
- **D.** `incidentes.findByIdAndOrganizacionIdAndDeletedAtIsNull(id, org).orElseThrow(() -> ApiException.noEncontrado("Incidente"))` (la lambda es `lambda$incidente$2`).
- **E.** `registrar`, `listar`, `evidencia`.
- **F.** `Incidente` o `404 NO_ENCONTRADO` «Incidente no encontrado.».
- **G.** Incidente con borrado lógico → 404.
- **H.** Un único punto de aislamiento por organización.
- **I.** `unaOrganizacionNoAccede…`.
- **J.** «¿Por qué `DeletedAtIsNull`?» Un incidente eliminado lógicamente no debe aceptar ni mostrar evidencias.

## 8. `private Evidencia evidencia(UUID org, UUID incidenteId, UUID id)` (líneas 146–149)

- **A.** Privado.
- **B.** Cargar la evidencia exigiendo organización e incidente.
- **C.** Los tres UUID.
- **D.** (1) `incidente(org, incidenteId)`. (2) `evidencias.findByIdAndOrganizacionIdAndIncidenteId(id, org, incidenteId).orElseThrow(() -> ApiException.noEncontrado("Evidencia"))` (`lambda$evidencia$3`).
- **E.** `obtener`, `descargar`, `cambiarEstado`.
- **F.** `Evidencia` o 404 («Incidente no encontrado.» / «Evidencia no encontrado.»).
- **G.** `id` de otra organización → 404.
- **H.** Comprueba primero el incidente: así incluso las evidencias de un incidente borrado lógicamente dejan de ser accesibles.
- **I.** `unaOrganizacionNoAccede…` (cuatro rutas + evidencia de otro incidente).
- **J.** Trivial.

## 9. `private void historial(UsuarioAutenticado actor, UUID incidenteId, String accion, String detalle)` (líneas 151–153)

- **A.** Privado.
- **B.** Añadir una acción al historial del incidente.
- **C.** `accion` es `EVIDENCIA_REGISTRADA` o `EVIDENCIA_ESTADO`; `detalle`, sin datos sensibles.
- **D.** `acciones.save(new AccionSeguimiento(actor.organizacionId(), incidenteId, actor.usuarioId(), accion, detalle, null, null))` (estado anterior y nuevo: `null`).
- **E.** `registrar`, `cambiarEstado`. Llama a `AccionSeguimientoRepository`.
- **F.** Fila en `acciones_seguimiento` dentro de la transacción.
- **G.** `"evidencia <uuid> (31 bytes)"`.
- **H.** El historial lo lee quien tiene `INCIDENTES_LEER` aunque no tenga `EVIDENCIAS_LEER`; por eso solo lleva el identificador. Un usuario **no puede falsificar** estas dos acciones: `IncidenteService.TIPOS_RESERVADOS` las rechaza con `400 TIPO_RESERVADO`.
- **I.** `cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo`, `unUsuarioNoPuedeFalsificarEntradasDelHistorialDeEvidencias`.
- **J.** «¿Por qué dos registros (historial y auditoría)?» El historial es lo que ve el equipo del incidente; la auditoría es el registro de seguridad de la organización (`eventos_auditoria`).

## 10. `private EvidenciaResponse respuesta(Evidencia e, UsuarioAutenticado actor)` (líneas 155–160)

- **A.** Privado.
- **B.** Convertir la entidad en DTO, sin ruta ni organización.
- **C.** Entidad y actor.
- **D.** (1) `usuarios.findById(e.getSubidaPor()).filter(u -> u.getOrganizacionId().equals(actor.organizacionId())).map(u -> u.getNombre()).orElse(null)` (las lambdas son `lambda$respuesta$4` y `lambda$respuesta$5`). (2) `new EvidenciaResponse(id, incidenteId, nombreOriginal, mime, tamanoBytes, sha256.toLowerCase(), estado, subidaPor, nombre, creadaAt, retencionHasta)`.
- **E.** `registrar`, `listar`, `obtener`, `cambiarEstado`. Llama a `UsuarioRepository.findById`.
- **F.** `EvidenciaResponse`. `subidaPorNombre` es `null` si el usuario no existe o es de otra organización.
- **G.** Usuario ya dado de baja: nombre `null` (la interfaz muestra «usuario no disponible»).
- **H.** El filtro de organización evita revelar el nombre de un usuario ajeno aunque el dato de la fila fuera inconsistente. El hash se devuelve en minúsculas.
- **I.** `registraEvidencia…` (`subidaPorNombre` = «Usuario IT», sin `rutaPrivada` ni `organizacionId`). El caso de usuario no disponible solo lo cubre el test de frontend (con datos simulados).
- **J.** «¿Una consulta por fila?» Sí (N+1): `findById` puede resolverse desde la caché de primer nivel de Hibernate, pero no se verificó (POR_VERIFICAR; H-EVI-01).

## 11. `static String sha256(byte[] datos)` (líneas 162–168)

- **A.** Método de paquete, estático.
- **B.** Calcular el SHA-256 en hexadecimal minúsculo.
- **C.** Contenido.
- **D.** `HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos))`; `NoSuchAlgorithmException` → `IllegalStateException` (no ocurre: SHA-256 es obligatorio en toda JVM).
- **E.** `registrar` (línea 80) y `descargar` (línea 112).
- **F.** Cadena de 64 caracteres.
- **G.** `sha256("abc".getBytes())` → `ba7816bf…`.
- **H.** Misma función para el alta y la verificación: no hay dos algoritmos que puedan divergir.
- **I.** Indirecta: `registraEvidencia…` compara con el SHA-256 calculado en la prueba con la misma API.
- **J.** «¿Por qué no MD5/SHA-1?» Colisiones conocidas; SHA-256 es el estándar actual para integridad.

## 12. `private static void alTerminar(java.util.function.IntConsumer accion)` (líneas 170–177)

- **A.** Privado, estático.
- **B.** Registrar una acción que se ejecuta cuando la transacción actual termina.
- **C.** `accion`: recibe el estado final (`int`).
- **D.** `TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { afterCompletion(int estado) { accion.accept(estado); } })`.
- **E.** `registrar` (línea 77). La clase anónima es `EvidenciaService$1` (javap: `afterCompletion(int)`).
- **F.** Sin valor; el *callback* se ejecuta una vez al confirmarse o revertirse la transacción.
- **G.** `STATUS_ROLLED_BACK` (1) → se borra el archivo. `STATUS_COMMITTED` (0) y `STATUS_UNKNOWN` (2) → no se hace nada.
- **H.** Spring exige una transacción activa para `registerSynchronization` (lo garantiza `@Transactional` de `registrar`). Con `STATUS_UNKNOWN` se prefiere conservar el archivo antes que perderlo.
- **I.** Sin prueba directa (H-EVI-13).
- **J.** «¿Por qué no un `try/catch` en `registrar`?» Porque la transacción puede revertirse **después** (al salir del método), por ejemplo por un fallo en el `COMMIT`; el *callback* cubre ese caso.

## 13. `afterCompletion(int estado)` de `EvidenciaService$1` (línea 173; clase anónima)

- **A.** `public void afterCompletion(int estado)`, `@Override` de `TransactionSynchronization`.
- **B.** Reenviar el estado final de la transacción a `accion`.
- **C.** `estado`: constante de `TransactionSynchronization`.
- **D.** `accion.accept(estado)`.
- **E.** Lo invoca el gestor de transacciones de Spring. Llama a la lambda de `registrar` (`lambda$registrar$0(UUID, UUID, String, int)`).
- **F.** Sin valor.
- **G.** Ver §12.
- **H.** Separa el «cuándo» (Spring) del «qué» (la lambda).
- **I.** Sin prueba directa.
- **J.** Trivial.

**Miembros sintéticos** (`javap -p`), explicados dentro de su método y no contados: `lambda$registrar$0` (§2 y §12), `lambda$listar$1` (§3), `lambda$incidente$2` (§7), `lambda$evidencia$3` (§8), `lambda$respuesta$4` y `$5` (§10) y `static {}` (inicializa `log`). El record `Archivo` solo tiene miembros implícitos (constructor canónico, `toString`, `hashCode`, `equals`, `bytes()`, `nombre()`, `sha256()`).

**Métodos explícitos de este archivo: 13** = constructor (§1) + `registrar` (§2) + `listar` (§3) + `obtener` (§4) + `descargar` (§5) + `cambiarEstado` (§6) + `incidente` (§7) + `evidencia` (§8) + `historial` (§9) + `respuesta` (§10) + `sha256` (§11) + `alTerminar` (§12) + `afterCompletion` de la clase anónima (§13).

## Cómo explicarlo en voz alta (1 minuto)

«`EvidenciaService` es el director de orquesta, y todo ocurre dentro de una transacción. Para subir: comprueba que el incidente es de la organización de la sesión y que no está cerrado, valida el contenido, guarda el archivo, inserta la fila con su huella y escribe una acción de historial y un evento de auditoría. Si algo falla, la transacción se revierte y el archivo se borra. Para descargar: vuelve a leer el archivo, recalcula la huella y compara tamaño y hash; si no coinciden responde error de servidor, no “no encontrado”, y solo si todo es correcto audita la descarga. Para cambiar el estado, valida la fecha de retención y registra el cambio en el historial y la auditoría.»

## Preguntas difíciles

1. *¿Por qué el archivo se guarda antes de insertar la fila?* Para que el `INSERT` tenga la ruta real; si falla la transacción, `afterCompletion(STATUS_ROLLED_BACK)` borra el archivo.
2. *¿Qué pasa con una caída del proceso en medio?* Queda un archivo huérfano; no hay conciliación (H-EVI-08).
3. *¿Por qué una evidencia ausente es un 500 y no un 404?* Porque la fila existe: que falte el archivo es pérdida de datos o manipulación (`EvidenciaService.java:107`).
4. *¿Por qué el historial no lleva el nombre del archivo?* Lo lee quien solo tiene `INCIDENTES_LEER`, que puede no tener `EVIDENCIAS_LEER` (`EvidenciaService.java:82`; `EvidenciasIT.cadaDescargaQuedaAuditada…`).
5. *¿Dos usuarios cambiando el estado a la vez?* No hay bloqueo optimista: gana el último (H-EVI-09).

## Errores conceptuales a evitar

- Decir que el disco participa en la transacción de la base: se compensa con el borrado en `rollback`.
- Decir que una descarga con hash distinto queda auditada como entregada.
- Decir que `listar` filtra por permiso de incidente: el permiso lo pone el controlador (solo `EVIDENCIAS_LEER`).
