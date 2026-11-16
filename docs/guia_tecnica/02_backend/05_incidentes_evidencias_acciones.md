# 05. Incidentes, evidencias y acciones de seguimiento

Paquetes: `backend/src/main/java/com/incidesec/backend/incidentes/` y `.../evidencias/`.
Documentos relacionados: [índice](../00_INDICE.md) · [arquitectura general](../01_ARQUITECTURA_GENERAL.md) · [seguridad](../04_SEGURIDAD.md) · [base de datos](../05_BASE_DE_DATOS.md) · [riesgos y notificaciones (backend)](06_riesgos_notificaciones_auditoria.md) · [transversal](../10_RIESGOS_INCIDENTES_NOTIFICACIONES.md) · [frontend](../03_FRONTEND.md).
Antecedente: `docs/estado/ESTADO_ACTUAL.md` (el código manda sobre este texto).

## 1. Propósito

Registrar incidentes tecnológicos de seguridad, controlar su ciclo de vida con una máquina de estados, dejar un historial inmodificable de lo que ocurre (acciones de seguimiento) y adjuntar evidencias (archivos) en almacenamiento privado con huella SHA-256 para conservar la cadena de custodia.

## 2. Arquitectura

Capas del monolito modular: `web` (controlador y DTO) → `servicio` → `repositorio` → `entidad`/tabla. Todas las operaciones toman la organización del principal autenticado (`UsuarioAutenticado.organizacionId()`), nunca del cliente. Un recurso de otra organización se informa como 404 (`ApiException.noEncontrado`).

## 3. Estructura de carpetas

```
incidentes/
  entidad/       Incidente.java, AccionSeguimiento.java
  repositorio/   IncidenteRepository.java, AccionSeguimientoRepository.java
  servicio/      EstadoIncidente.java, IncidenteService.java
  web/           IncidenteController.java
  web/dto/       IncidenteDtos.java
evidencias/
  entidad/       Evidencia.java
  repositorio/   EvidenciaRepository.java
  servicio/      EvidenciaService.java, EvidenciaAlmacen.java, EvidenciaValidador.java
  web/           EvidenciaController.java
  web/dto/       EvidenciaDtos.java
```

## 4. Archivos relevantes (ficha por clase)

### 4.1 `IncidenteController`
- **Archivo**: `incidentes/web/IncidenteController.java`
- **Responsabilidad**: exponer `/api/incidentes`; autorizar con `@PreAuthorize`; delegar en el servicio (sin lógica).
- **Métodos relevantes**: `crear` (POST, 201, `PERM_INCIDENTES_CREAR`), `listar` (GET, `INCIDENTES_LEER`), `obtener` (GET `/{id}`), `actualizar` (PATCH `/{id}`, `INCIDENTES_EDITAR`), `cambiarEstado` (PATCH `/{id}/estado`, `INCIDENTES_CAMBIAR_ESTADO`), `asignar` (PUT `/{id}/responsable`, `INCIDENTES_ASIGNAR`), `registrarAccion` (POST `/{id}/acciones`, 201, `INCIDENTES_SEGUIMIENTO`), `acciones` (GET `/{id}/acciones`, `INCIDENTES_LEER`).
- **Entradas**: `@Valid @RequestBody` de los DTO de abajo, `@PathVariable UUID id`, filtros `estado`, `pagina`, `tamano`.
- **Salidas**: `IncidenteResponse`, `IncidenteResumen`, `AccionResponse`, `PaginaResponse<T>`.
- **Validaciones**: Bean Validation de los DTO; `id` no UUID produce 400.
- **Seguridad**: `@AuthenticationPrincipal UsuarioAutenticado actor`; un permiso distinto por operación.
- **Persistencia**: ninguna directa.
- **Dependencias**: `IncidenteService`.
- **Pruebas**: `IncidentesIT` (`cadaOperacionExigeSuPermisoEspecificoYSinPermisosDa403`, `sinTokenDa401`, `identificadorNoUuidDa400`).
- **Estado**: implementado y con prueba de integración (la ejecución contra `Incidesec_test` figura en los informes de `docs/pruebas/`; no se reejecutó para este documento).

### 4.2 `IncidenteDtos`
- **Archivo**: `incidentes/web/dto/IncidenteDtos.java` (records anidados).
- **Responsabilidad**: contrato de la API; las entidades nunca salen.
- **Entradas**: `CrearIncidenteRequest(titulo ≤250, descripcion ≤10000, categoriaId, activoPrincipalId)`; `ActualizarIncidenteRequest` (todos opcionales); `CambiarEstadoRequest(estado "[A-Z_]{3,30}", detalle ≤4000)`; `AsignarResponsableRequest(responsableId @NotNull)`; `RegistrarAccionRequest(tipo "[A-Z][A-Z_]{2,39}", detalle ≤4000 @NotBlank)`.
- **Salidas**: `IncidenteResponse`, `IncidenteResumen`, `AccionResponse`.
- **Validaciones**: `@NotBlank`, `@Size`, y `@Pattern("[^\u0000]*")` porque PostgreSQL no admite U+0000.
- **Seguridad**: no expone `organizacionId`, `version` ni `deletedAt`.
- **Estado**: implementado.

### 4.3 `IncidenteService`
- **Archivo**: `incidentes/servicio/IncidenteService.java`
- **Responsabilidad**: lógica transaccional de registro y seguimiento. Cada cambio escribe una fila de historial (`acciones_seguimiento`) y un evento de auditoría (`eventos_auditoria`) en la misma transacción.
- **Métodos relevantes**:
  - `crear`: valida categoría y activo de la organización, bloquea la fila de la organización (`organizaciones.bloquear`) para serializar el correlativo, arma el código `INC-%06d` con `contarTodos(org)+1` (cuenta también eliminados: el código no se reutiliza), guarda con `saveAndFlush`, registra `CREACION` y audita `INCIDENTE_CREADO`.
  - `actualizar`: exige al menos un campo, rechaza título/descripción vacíos, rechaza incidente en estado final (`INCIDENTE_CERRADO`, 409), calcula diferencias y solo escribe historial/auditoría si hubo cambio real (`ACTUALIZACION`, `INCIDENTE_ACTUALIZADO`).
  - `cambiarEstado`: consulta `EstadoIncidente.puedePasarA`; si no, 409 `TRANSICION_INVALIDA`; para estados finales exige `detalle` (motivo); fija `cerradoAt` en estados finales y lo limpia al reabrir; historial `CAMBIO_ESTADO` con estado anterior/nuevo; audita `INCIDENTE_ESTADO_CAMBIADO`.
  - `asignarResponsable`: el usuario debe existir, estar vigente en la misma organización y tener `INCIDENTES_LEER` (409 `RESPONSABLE_SIN_ACCESO`: asignar no concede permisos); idempotente si el responsable no cambia; historial `ASIGNACION`, auditoría `INCIDENTE_ASIGNADO`.
  - `registrarAccion`: tipo por defecto `SEGUIMIENTO`; los tipos `CREACION, ACTUALIZACION, CAMBIO_ESTADO, ASIGNACION, EVIDENCIA_REGISTRADA, EVIDENCIA_ESTADO` (`TIPOS_RESERVADOS`) son solo del sistema (400 `TIPO_RESERVADO`). Se permite registrar acciones aun en incidente cerrado (no se invoca `exigirAbierto`).
  - `listar`/`obtener`/`listarAcciones`: solo lectura; tamaño máximo de página 100 (`TAMANO_MAXIMO`).
- **Entradas/Salidas**: DTO de §4.2; `UsuarioAutenticado actor`.
- **Validaciones**: filtro de estado desconocido 400 `FILTRO_INVALIDO`; página fuera de rango 400; categoría/activo ajenos 404.
- **Seguridad**: aislamiento por organización en toda consulta (`findByIdAndOrganizacionIdAndDeletedAtIsNull`).
- **Persistencia**: `incidentes`, `acciones_seguimiento`, `eventos_auditoria`; consultas nativas de conteo en `categorias_incidente` y `activos`.
- **Dependencias**: `IncidenteRepository`, `AccionSeguimientoRepository`, `UsuarioRepository`, `OrganizacionRepository`, `AuditoriaService`.
- **Pruebas**: `IncidenteServiceTest` (17 casos: correlativo, 404 ajeno, transiciones, cierre con motivo, responsable sin acceso, tipos reservados, etc.), `IncidentesIT`.
- **Estado**: implementado y probado en pruebas unitarias e integración.

### 4.4 `EstadoIncidente` (máquina de estados)
- **Archivo**: `incidentes/servicio/EstadoIncidente.java` (enum).
- **Responsabilidad**: definir estados y transiciones, alineados con el CHECK de la tabla `incidentes`.
- **Métodos**: `siguientes()`, `puedePasarA(destino)`, `esFinal()`, `de(String)` (parseo estricto, `Optional`).

```mermaid
stateDiagram-v2
    [*] --> NUEVO
    NUEVO --> EN_REVISION
    NUEVO --> FALSO_POSITIVO
    EN_REVISION --> EN_TRATAMIENTO
    EN_REVISION --> FALSO_POSITIVO
    EN_TRATAMIENTO --> CERRADO
    EN_TRATAMIENTO --> EN_REVISION
    CERRADO --> EN_REVISION
    FALSO_POSITIVO --> EN_REVISION
```

Estados finales: `CERRADO` y `FALSO_POSITIVO` (no admiten edición, nuevo responsable ni nuevas evidencias hasta reabrir a `EN_REVISION`). Ningún estado pasa a sí mismo.
- **Pruebas**: `EstadoIncidenteTest` (`transicionesPermitidas`, `transicionesProhibidasYNingunEstadoPasaASiMismo`, `soloCerradoYFalsoPositivoSonFinalesYElParseoEsEstricto`).
- **Estado**: implementado y probado.

### 4.5 Entidades y repositorios de incidentes
- `Incidente` (`incidentes/entidad/Incidente.java`): tabla `incidentes`; columnas `id`, `organizacion_id`, `codigo`, `titulo`, `descripcion`, `categoria_id`, `activo_principal_id`, `responsable_id`, `creado_por`, `estado` (por defecto `NUEVO`), `abierto_at`, `cerrado_at`, `version` (`@Version`, bloqueo optimista), `deleted_at`. `updated_at` lo mantiene un trigger (`trg_incidentes_updated`) y no se mapea. Las FK compuestas `(organizacion_id, X)` las impone PostgreSQL.
- `AccionSeguimiento` (`.../AccionSeguimiento.java`): tabla `acciones_seguimiento`; todos los campos `updatable=false`; `creada_at` usa `MarcaTiempo.siguiente()` para orden estricto. Append-only por trigger `trg_proteger_acciones` (`fn_impedir_modificacion_historial`, V1 líneas 372–386).
- `IncidenteRepository`: toda consulta lleva `organizacion_id`; `contarTodos` incluye eliminados; `contarCategoria`/`contarActivo` son nativas.
- `AccionSeguimientoRepository`: `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc`.

### 4.6 `EvidenciaController`
- **Archivo**: `evidencias/web/EvidenciaController.java`, base `/api/incidentes/{incidenteId}/evidencias`.
- **Métodos**: `registrar` (POST multipart, parte `archivo`, 201, `PERM_EVIDENCIAS_GESTIONAR`), `listar` y `obtener` (`EVIDENCIAS_LEER`), `descargar` (GET `/{id}/archivo`, `EVIDENCIAS_LEER`), `cambiarEstado` (PATCH `/{id}/estado`, `EVIDENCIAS_GESTIONAR`).
- **Validaciones**: tope de 10 MB comprobado antes de leer los bytes (413 `ARCHIVO_DEMASIADO_GRANDE`); el contenedor además limita a 11 MB por archivo y 12 MB por solicitud (`application.properties`, `spring.servlet.multipart.*`).
- **Seguridad**: la descarga responde siempre `application/octet-stream`, `Content-Disposition: attachment`, `Content-Security-Policy: default-src 'none'; sandbox`, `Cache-Control: no-store`, ETag (el comentario del controlador menciona `nosniff`, pero el método no lo fija; si existe, lo aportaría la configuración global de seguridad, no verificada aquí) y cabecera `X-Evidencia-Sha256`; nada se interpreta en el navegador.
- **Pruebas**: `EvidenciasIT` (`descargaElArchivoIntactoComoAdjuntoSinInterpretarlo`, `elNombreConCaracteresEspecialesSeEntregaCodificadoEnContentDisposition`, `lectoresNoGestionanYQuienNoTienePermisoNoVeNada`).

### 4.7 `EvidenciaService`
- **Archivo**: `evidencias/servicio/EvidenciaService.java`
- **Responsabilidad**: alta, consulta, descarga y cambio de estado de evidencias.
- **Métodos relevantes**:
  - `registrar`: incidente de la organización; rechaza si el incidente está en estado final (409 `INCIDENTE_CERRADO`) o si el almacén no está configurado (503 `ALMACENAMIENTO_NO_CONFIGURADO`); `EvidenciaValidador.nombreSeguro` y `analizar`; `EvidenciaAlmacen.guardar`; registra un callback `afterCompletion` que borra el archivo si la transacción hace rollback; calcula SHA-256 (`MessageDigest`), guarda metadatos, escribe historial `EVIDENCIA_REGISTRADA` (solo identificador y tamaño, nunca el nombre) y audita `EVIDENCIA_REGISTRADA`.
  - `descargar`: relee el archivo, compara SHA-256 y tamaño con los metadatos; si falta o difiere, 500 `EVIDENCIA_NO_DISPONIBLE` con log `EVIDENCIA_ARCHIVO_AUSENTE`/`EVIDENCIA_INTEGRIDAD_FALLIDA`; audita cada descarga (`EVIDENCIA_DESCARGADA`).
  - `cambiarEstado`: estados `VIGENTE|RETENIDA|ARCHIVADA`; `retencionHasta` solo con `RETENIDA` y futura (400); es idempotente si no hay cambio; historial `EVIDENCIA_ESTADO` y auditoría `EVIDENCIA_ESTADO_CAMBIADO`.
  - `listar`/`obtener`: verifican incidente y evidencia en la organización e incidente indicados (404 si no).
- **Persistencia**: `evidencias`, `acciones_seguimiento`, `eventos_auditoria`, disco privado.
- **Dependencias**: `EvidenciaRepository`, `IncidenteRepository`, `AccionSeguimientoRepository`, `UsuarioRepository`, `AuditoriaService`, `EvidenciaAlmacen`.
- **Pruebas**: `EvidenciasIT` (`registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria`, `detectaArchivoAlteradoRutaManipuladaYArchivoFaltante`, `cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo`, `noSeAgreganEvidenciasAUnIncidenteCerradoPeroSePuedenConsultar`, `cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria`, `unUsuarioNoPuedeFalsificarEntradasDelHistorialDeEvidencias`, `unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra`).
- **Estado**: implementado y con pruebas de integración.

### 4.8 `EvidenciaValidador`
- **Archivo**: `evidencias/servicio/EvidenciaValidador.java` (clase final con métodos estáticos).
- **Responsabilidad**: clasificar por contenido (firmas), no por `Content-Type` ni extensión del cliente.
- **Métodos**: `analizar(bytes, nombre)` devuelve `Tipo(mime)`: PDF (`%PDF-`), PNG, JPEG, WebP (`RIFF…WEBP`), pcap/pcapng (números mágicos) y texto UTF-8 válido sin NUL solo para extensiones `txt, log, csv, json, eml`. `nombreSeguro` quita rutas, caracteres de control/formato y `" < > : | ? *`, recorta a 255 puntos de código; vacío, `.` o `..` pasan a `evidencia`.
- **Errores**: 400 `ARCHIVO_INVALIDO` (vacío), 413 `ARCHIVO_DEMASIADO_GRANDE` (>`MAX_BYTES` = 10 MB), 415 `TIPO_NO_PERMITIDO` (ejecutables, scripts, SVG/HTML, comprimidos).
- **Pruebas**: `EvidenciaValidadorTest` (`clasificaPorContenido`, `rechazaEjecutablesScriptsYContenidoQueMiente`, `validaVacioYTamano`, `nombreSeguroQuitaRutasControlYCaracteresPeligrosos`), `EvidenciasIT.aceptaExactamente10MBYRechazaUnByteMasYLosExcesosDelContenedor`.
- **Estado**: implementado y probado. No hay análisis antivirus (ver Limitaciones).

### 4.9 `EvidenciaAlmacen`
- **Archivo**: `evidencias/servicio/EvidenciaAlmacen.java` (`@Component`).
- **Responsabilidad**: almacenamiento privado en el directorio `INCIDESEC_EVIDENCIAS_DIR` (propiedad `incidesec.evidencias.directorio`), distinto del de logotipos. Vacío = carga deshabilitada (503).
- **Métodos**: `validarBase` (ruta absoluta y fuera del repositorio y de rutas públicas, vía `AlmacenPrivado.validarFueraDeRepositorioYPublico`), `configurado`, `guardar` (ruta generada por el servidor `{organizacionId}/{incidenteId}/{uuid}.dat`; escribe un temporal y mueve de forma atómica), `leer` (null si no existe; rechaza archivos mayores que el tope), `borrar`, `resolver` (valida la ruta contra la expresión regular `RUTA`, exige el prefijo organización/incidente y que la ruta normalizada no escape del directorio).
- **Seguridad**: el nombre del cliente nunca forma parte de la ruta; `ruta_privada` jamás sale por la API (`EvidenciaResponse` no la incluye).
- **Pruebas**: `EvidenciaAlmacenTest` (4 casos), `EvidenciasIT.elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento`.

### 4.10 `Evidencia`, `EvidenciaRepository`, `EvidenciaDtos`
- `Evidencia`: tabla `evidencias` (V1, `CHECK estado IN ('VIGENTE','RETENIDA','ARCHIVADA')`, `sha256 CHAR(64)` con regex hexadecimal, `tamano_bytes >= 0`). Solo `estado` y `retencion_hasta` cambian tras el alta; no hay borrado físico.
- `EvidenciaRepository`: `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc`, `findByIdAndOrganizacionIdAndIncidenteId`.
- `EvidenciaDtos`: `EvidenciaResponse` (sin `ruta_privada` ni `organizacionId`) y `CambiarEstadoRequest(estado "^(VIGENTE|RETENIDA|ARCHIVADA)$", retencionHasta)`.

## 5. Responsabilidades (resumen)

| Capa | Incidentes | Evidencias |
|---|---|---|
| Web | `IncidenteController`, `IncidenteDtos` | `EvidenciaController`, `EvidenciaDtos` |
| Servicio | `IncidenteService`, `EstadoIncidente` | `EvidenciaService`, `EvidenciaValidador`, `EvidenciaAlmacen` |
| Repositorio | `IncidenteRepository`, `AccionSeguimientoRepository` | `EvidenciaRepository` |
| Entidad / tabla | `Incidente` / `incidentes`; `AccionSeguimiento` / `acciones_seguimiento` | `Evidencia` / `evidencias` |
| Transversal | `AuditoriaService` → `eventos_auditoria` | ídem |

## 6. Flujo entre clases

### 6.1 Recorrido de un incidente (formulario → tabla)

```mermaid
sequenceDiagram
    participant F as IncidentFormPage (React)
    participant API as incidentsApi (shared/api/http)
    participant C as IncidenteController
    participant S as IncidenteService
    participant R as IncidenteRepository
    participant H as AccionSeguimientoRepository
    participant A as AuditoriaService
    participant DB as PostgreSQL
    F->>API: formulario validado (incidentSchemas)
    API->>C: POST /api/incidentes (cookie + X-XSRF-TOKEN)
    C->>C: @PreAuthorize INCIDENTES_CREAR, @Valid CrearIncidenteRequest
    C->>S: crear(actor, req)
    S->>R: contarCategoria / contarActivo (org del principal)
    S->>DB: organizaciones.bloquear(org)
    S->>R: contarTodos(org) -> INC-000001
    S->>R: saveAndFlush(new Incidente)
    R->>DB: INSERT incidentes
    S->>H: save(AccionSeguimiento CREACION)
    H->>DB: INSERT acciones_seguimiento
    S->>A: registrarAtomico INCIDENTE_CREADO
    A->>DB: INSERT eventos_auditoria
    S-->>C: IncidenteResponse
    C-->>API: 201 JSON
```

Explicación: el formulario del frontend (`frontend/src/features/incidents/pages/IncidentFormPage.tsx`, validación en `schemas/incidentSchemas.ts`, HTTP solo en `api/incidentsApi.ts`) envía JSON. El controlador valida el DTO y el permiso y llama al servicio; el servicio (una sola transacción) comprueba categoría y activo, genera el código correlativo bajo bloqueo, persiste la entidad, escribe el historial y la auditoría. Si algo falla, todo se revierte. La entidad nunca sale: el servicio devuelve `IncidenteResponse`.

Cadena exacta: `IncidenteController.crear` → `CrearIncidenteRequest` (validación) → `IncidenteService.crear` → `IncidenteRepository` (`contarCategoria`, `contarActivo`, `contarTodos`, `saveAndFlush`) → tabla `incidentes`; `AccionSeguimientoRepository.save` → `acciones_seguimiento`; `AuditoriaService.registrarAtomico` → `EventoAuditoriaRepository` → `eventos_auditoria`.

### 6.2 Cambio de estado

Cadena: `IncidenteController.cambiarEstado` → `CambiarEstadoRequest` → `IncidenteService.cambiarEstado` → `EstadoIncidente.puedePasarA` → `IncidenteRepository.saveAndFlush` → `incidentes` (`estado`, `cerrado_at`); historial `CAMBIO_ESTADO` → `acciones_seguimiento`; auditoría `INCIDENTE_ESTADO_CAMBIADO` → `eventos_auditoria`.

### 6.3 Alta de evidencia

```mermaid
sequenceDiagram
    participant U as EvidenciasPanel (React)
    participant C as EvidenciaController
    participant S as EvidenciaService
    participant V as EvidenciaValidador
    participant AL as EvidenciaAlmacen
    participant R as EvidenciaRepository
    participant DB as PostgreSQL
    U->>C: POST multipart archivo
    C->>C: PERM_EVIDENCIAS_GESTIONAR, tope 10 MB
    C->>S: registrar(actor, incidenteId, bytes, nombre)
    S->>V: nombreSeguro + analizar (firmas)
    S->>AL: guardar(org, incidente, bytes)
    AL-->>S: ruta relativa .dat
    S->>S: SHA-256, afterCompletion(rollback -> borrar)
    S->>R: saveAndFlush(Evidencia)
    R->>DB: INSERT evidencias
    S->>DB: acciones_seguimiento + eventos_auditoria
    S-->>C: EvidenciaResponse
```

Cadena exacta: `EvidenciaController.registrar` → (parte `archivo`, sin DTO de entrada) → `EvidenciaService.registrar` → `EvidenciaValidador`/`EvidenciaAlmacen` → `EvidenciaRepository.saveAndFlush` → tabla `evidencias`; archivo en disco privado; `AccionSeguimientoRepository.save` → `acciones_seguimiento`; `AuditoriaService` → `eventos_auditoria`.

### 6.4 Descarga con verificación

`EvidenciaController.descargar` → `EvidenciaService.descargar` → `EvidenciaRepository.findByIdAndOrganizacionIdAndIncidenteId` → `EvidenciaAlmacen.leer` → recálculo SHA-256 → `AuditoriaService` (`EVIDENCIA_DESCARGADA`) → bytes con cabeceras de descarga forzada.

## 7. Flujo de datos

Entrada JSON o multipart → DTO/MultipartFile → servicio (normaliza con `trim`) → entidad → fila SQL (UUID, TIMESTAMPTZ) → DTO de respuesta. Los metadatos de evidencia van a PostgreSQL; el contenido, a disco. El historial (`acciones_seguimiento`) y la auditoría (`eventos_auditoria`) reciben una fila por cada cambio.

## 8. Dependencias

Spring Web/Validation, Spring Data JPA (incidentes, evidencias), `seguridad` (`UsuarioAutenticado`, `AuditoriaService`, `ApiException`, `Permisos`, `UsuarioRepository`, `OrganizacionRepository`), `organizaciones.servicio.AlmacenPrivado`. Las señales se asocian a incidentes desde el módulo `senales` (ver `docs/arquitectura/`), no aquí.

## 9. Validaciones (resumen)

Entrada: Bean Validation y regex sin NUL. Dominio: máquina de estados, motivo obligatorio al cerrar, estado final bloquea edición/asignación/evidencias, tipos de acción reservados, responsable con acceso. Base de datos: CHECK de estado, `cerrado_at >= abierto_at`, unicidad `(organizacion_id, codigo)`, FK compuestas por organización, triggers de solo-inserción.

## 10. Seguridad

Permisos: `INCIDENTES_CREAR/LEER/EDITAR/CAMBIAR_ESTADO/ASIGNAR/SEGUIMIENTO`, `EVIDENCIAS_LEER/GESTIONAR`. Organización siempre de la sesión; recurso ajeno 404. Adjuntos privados: directorio fuera del repositorio, ruta generada por el servidor y revalidada en cada acceso, clasificación por contenido, descarga forzada con CSP `sandbox`, hash revalidado al descargar, auditoría de cada descarga, historial sin nombre de archivo. Detalle general: [04_SEGURIDAD.md](../04_SEGURIDAD.md).

## 11. Persistencia

Tablas: `incidentes`, `acciones_seguimiento`, `evidencias`, `eventos_auditoria` (esquema V1, `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql`). Detalle en [05_BASE_DE_DATOS.md](../05_BASE_DE_DATOS.md). Configuración: `INCIDESEC_EVIDENCIAS_DIR`.

## 12. Pruebas

Unitarias (`*Test`, sin PostgreSQL): `EstadoIncidenteTest`, `IncidenteServiceTest`, `EvidenciaValidadorTest`, `EvidenciaAlmacenTest`. Integración (`*IT`, contra `Incidesec_test`): `IncidentesIT` (aislamiento, estados, permisos, historial inmodificable), `EvidenciasIT` (tipos, integridad, custodia, permisos). Frontend: `frontend/src/features/incidents/incidents.test.tsx`, `frontend/src/features/evidencias/evidencias.test.tsx`. Los resultados de ejecución están en `docs/pruebas/`; este documento no los reejecutó.

## 13. Estado real

| Elemento | Implementado | Probado (pruebas existentes) | Validado con usuarios |
|---|---|---|---|
| Registro y listado de incidentes | Sí | Sí (unit + IT) | No verificado |
| Máquina de estados | Sí | Sí | No verificado |
| Acciones de seguimiento append-only | Sí (trigger) | Sí (`elHistorialDeAccionesNoSePuedeModificarNiEliminar`) | No verificado |
| Evidencias con SHA-256 y almacén privado | Sí | Sí | No verificado |

## 14. Limitaciones

- No hay endpoint de borrado de incidentes ni de evidencias (por diseño); `deleted_at` existe pero no hay API que lo use en estos paquetes.
- Sin análisis antivirus ni inspección profunda de contenido: la clasificación es por firmas.
- El almacén es disco local: sin replicación ni cifrado en reposo propio de la aplicación.
- La numeración `INC-%06d` usa `count+1` bajo bloqueo de organización; es correcta por el bloqueo, pero depende de que nada elimine físicamente filas.
- `respuesta` de `EvidenciaService` consulta el nombre del usuario por evidencia (una consulta por fila en listados).

## 15. Próximos pasos

Validación con usuarios reales; evaluar cifrado en reposo y política de retención efectiva (la tabla `politicas_retencion` es declarativa); revisión del patrón N+1 en listados de evidencias si crece el volumen.
