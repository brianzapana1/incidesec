# Guía del módulo Señales (C5: bandeja, revisión y asociación con incidentes)

Fecha: 2026-11-10 · Commit base: `46c7838` (C4 preparación) · Hito C5 **sin commit al redactar** (su hash se registrará al commitear) · Estado global: **implementado y probado por HTTP simulado (MockMvc) contra `Incidesec_test`; NO validado** (sin navegador, sin frontend, sin datos reales).

Leyenda de estado: DISEÑADO · IMPLEMENTADO · PROBADO · VALIDADO · PENDIENTE.

**Actualización 2026-11-10 (ajustes posteriores a `372bab0`, sin commit al redactar):** permiso nuevo `SENALES_LEER_CONTENIDO` (catálogo de 26 permisos; sin él se ocultan también `descripcion` e `identificadorExterno`, y `q` busca solo en el título); proyección explícita con claves camelCase en `GET /api/senales/{id}`; desasociación con motivo `POST /api/senales/{id}/asociaciones/{incidenteId}/desasociar` que deja la señal en `PENDIENTE` si no quedan asociaciones. Cierra M2 y M3 de la auditoría de C5 (decisiones del estudiante). Frontend de la bandeja implementado en C6 (`docs/arquitectura/GUIA_FRONTEND_SENALES_FUENTES.md`). Las cifras de §11 son las comunicadas por el agente principal; `SenalesIT` pasa de 11 a **13** pruebas.

## 1. Propósito y alcance

**Problema.** Las fuentes de integración (CORREO, WAZUH, API) registran **señales**: hechos técnicos recibidos de un origen (un correo rechazado por el gateway, una alerta de Wazuh). Una señal no es un incidente. Hace falta una bandeja donde una persona de la organización la revise, la descarte o la marque como falso positivo, y la vincule, si procede, a un incidente existente, dejando trazabilidad de quién hizo cada cambio y por qué.

**Qué incluye C5:**
- Listado paginado y filtrado de las señales de la organización de la sesión.
- Detalle técnico: cabecera, `payloadOriginal`, extensión de correo o de Wazuh (como JSON de sus columnas), metadatos de adjuntos, asociaciones e historial.
- Transiciones de revisión con motivo: revisar, descartar, marcar falso positivo y reabrir.
- Asociación de una señal a uno o varios incidentes, con motivo, y su consulta desde el lado del incidente.

**Qué NO incluye C5:**
- No crea incidentes ni cambia ningún incidente. Una señal nunca se convierte en incidente de forma automática.
- La desasociación sí borra físicamente la fila de `incidente_senal` (`DELETE`); el historial queda en `eventos_auditoria`, que es append-only (ver §8.6).
- No hay ingesta por HTTP: las señales llegan por el núcleo de ingesta de C2 (solo servicio) o por los fixtures de prueba. C5 no añade ningún endpoint de recepción.
- El frontend de la bandeja existe desde C6 (ver `docs/arquitectura/GUIA_FRONTEND_SENALES_FUENTES.md`); no se valida en navegador.
- No hay migración: C5 usa las tablas de V1 (`senales`, `incidente_senal`, `senales_correo`, `senales_wazuh`, `adjuntos_correo`, `eventos_auditoria`). El SQL de la propuesta V5 de `agentes_wazuh` es un asunto distinto y no forma parte de C5 (ver `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md`).
- No hay cliente de Wazuh ni conexión a ninguna instancia.

## 2. Correspondencia con requisitos académicos

| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Sección 6 del alcance (REFERENCIA §2): normalización y asociación de señales con incidentes | `SenalService.asociar`, `SenalRepositorio.asociar`, `GET /api/senales/{id}/asociaciones`, `GET /api/incidentes/{id}/senales` | IMPLEMENTADO y PROBADO (MockMvc) · NO VALIDADO | `SenalesIT`; fila «Bandeja y asociación de señales» de `docs/academico/MATRIZ_TRAZABILIDAD.md` |
| Trazabilidad de decisiones (quién, cuándo y por qué) | `AuditoriaService.registrarDetalle`; historial en `GET /api/senales/{id}` | IMPLEMENTADO y PROBADO | `SenalesIT.transicionesDeEstadoConMotivoYHistorialAuditado`, `asociarConMotivoMultiplesIncidentesYSinDuplicados` |
| Aislamiento entre organizaciones | Organización desde la sesión; 404 para recurso ajeno | IMPLEMENTADO y PROBADO | `SenalesIT.aislamientoEntreOrganizaciones` |

El ID académico de esta fila **no está confirmado**: queda «ID por confirmar» en la matriz. El texto de la sección 6 se contrasta con `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` antes de la entrega; no se modificó ese documento.

## 3. Fundamentos necesarios

- **Señal frente a incidente.** Una señal es un registro técnico inmutable en su contenido (`payload_original`), con un estado de revisión propio. Un incidente es un caso que gestiona una persona. La asociación las une sin mezclarlas: la señal conserva su contenido y el incidente no cambia.
- **Estados.** `PENDIENTE` es el estado inicial. Las transiciones están en `SenalService` (ver §8). `ASOCIADA` lo fija la asociación; no se alcanza ni se abandona por las rutas de revisión.
- **Bloqueo pesimista (`FOR UPDATE` / `FOR SHARE`).** Dos cambios concurrentes sobre la misma señal se serializan con `SELECT ... FOR UPDATE`. La asociación toma además `FOR SHARE` sobre el incidente: en PostgreSQL, `FOR SHARE` conflicta con cualquier `UPDATE` de esa fila, así que un cambio de estado concurrente (el de `IncidenteService` usa bloqueo optimista con `@Version`) espera al commit del vínculo. **Esta protección no está probada por concurrencia** (pendiente de la auditoría: asociar frente a cambio de estado del incidente).
- **Eliminación lógica.** Todas las consultas filtran `deleted_at IS NULL` en `senales` e `incidentes`.
- **Auditoría append-only.** `eventos_auditoria` guarda cada cambio con actor, fecha y, en `despues` (JSONB), el estado y el motivo.
- **Escape de LIKE.** La búsqueda por texto escapa `\`, `%` y `_` para que se comparen literalmente (`SenalService.escaparLike`, cláusula `ESCAPE '\'`).

## 4. Arquitectura

Paquete raíz: `backend/src/main/java/com/incidesec/backend/senales/`, con la estructura de capas del proyecto (`web`, `web/dto`, `servicio`, `repositorio`). No tiene `entidad`: el acceso es JDBC (`JdbcTemplate`) y las entidades JPA no se usan en este paquete. Las entidades no salen por la API.

Dependencias reales (constructores y llamadas):
- `SenalController` → `SenalService`.
- `SenalService` → `SenalRepositorio`, `AuditoriaService` (paquete `seguridad.servicio`), `EstadoIncidente` (paquete `incidentes.servicio`, solo para `esFinal` y `de`), `ApiException` y `PaginaResponse` (paquete `seguridad.web`).
- `SenalRepositorio` → `JdbcTemplate`.
- `Permisos` (paquete `seguridad`): constantes `SENALES_LEER`, `SENALES_LEER_CONTENIDO`, `SENALES_REVISAR`, `SENALES_ASOCIAR`. Desde 2026-11-10, asociar y desasociar exigen además `INCIDENTES_LEER` e `INCIDENTES_SEGUIMIENTO` (D-C5-14).

```plantuml
@startuml
package "senales" {
  [SenalController] --> [SenalService]
  [SenalService] --> [SenalRepositorio]
}
[SenalService] --> [AuditoriaService] : registrarDetalle
[SenalService] --> [EstadoIncidente] : esFinal / de
[SenalRepositorio] --> [JdbcTemplate]
@enduml
```

## 5. Inventario de archivos

| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|
| `backend/src/main/java/com/incidesec/backend/senales/web/SenalController.java` | `SenalController` | Endpoints `/api/senales/**` y `/api/incidentes/{id}/senales`; `@PreAuthorize` | `listar`, `detalle`, `asociaciones`, `revisar`, `descartar`, `falsoPositivo`, `reabrir`, `asociar`, `deIncidente`, `puedeVerIncidentes` | `SenalService`, `UsuarioAutenticado` | Spring MVC (HTTP) | — | HTTP | Único punto de entrada REST; decide si mostrar datos del incidente según `INCIDENTES_LEER` |
| `backend/src/main/java/com/incidesec/backend/senales/web/dto/SenalDtos.java` | `SenalDtos` (records) | Contratos de entrada y salida; validaciones `@NotBlank`, `@Size`, `@Pattern` | `MotivoRequest`, `RevisarRequest`, `AsociarRequest`, `SenalResumen`, `SenalDetalle`, `Asociacion`, `SenalDeIncidente`, `AdjuntoMeta`, `EventoHistorial` | Jakarta Validation, Jackson `JsonNode` | `SenalController`, `SenalService`, `SenalRepositorio` | — | — | DTO separados de entidades; el texto libre admite solo caracteres imprimibles y saltos de línea |
| `backend/src/main/java/com/incidesec/backend/senales/servicio/SenalService.java` | `SenalService` | Validación de filtros, reglas de estado, asociación, auditoría | `listar`, `detalle`, `asociaciones`, `deIncidente`, `revisar`, `descartar`, `marcarFalsoPositivo`, `reabrir`, `transicion` (privado), `asociar`, `escaparLike`, `pagina`, `limitar` | `SenalRepositorio`, `AuditoriaService`, `EstadoIncidente` | `SenalController` | Vía repositorio | Transaccional | Toda la lógica de negocio de C5 (ninguna en el controlador) |
| `backend/src/main/java/com/incidesec/backend/senales/repositorio/SenalRepositorio.java` | `SenalRepositorio` | SQL parametrizado de la bandeja, bloqueos, asociación | `buscar`, `contar`, `resumen`, `bloquear`, `cambiarEstado`, `cabecera`, `extensionCorreo`, `extensionWazuh`, `adjuntos`, `asociaciones`, `historial`, `existeIncidente`, `incidente`, `asociar`, `contarDeIncidente`, `deIncidente` | `JdbcTemplate` | `SenalService` | R: `senales`, `senales_correo`, `senales_wazuh`, `adjuntos_correo`, `incidente_senal`, `incidentes`, `eventos_auditoria`; W: `senales` (estado), `incidente_senal` (insert) | Consultas y `UPDATE`/`INSERT` | Los valores del cliente van como parámetros; el texto de búsqueda llega ya escapado |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaService.java` (modificado) | `AuditoriaService.registrarDetalle` | Escribe un evento con detalle JSON (`despues`) y `saveAndFlush` | `registrarDetalle` (nuevo) | `EventoAuditoria`, Jackson `JsonMapper` | `SenalService` | W: `eventos_auditoria` | INSERT | Motivo libre de usuario sin concatenar SQL ni JSON; el flush permite leer el historial en la misma transacción |
| `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java` (modificado) | `Permisos` | Catálogo de permisos (22 → 25) | constantes `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR` | — | `@PreAuthorize`, bootstrap | — | — | Permisos nuevos por separado: leer no implica revisar ni asociar |
| `backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java` | `SenalesIT` (11 pruebas) | Prueba por HTTP simulado (MockMvc) de todo C5 contra `Incidesec_test` | ver §11 | `IntegracionBase`, `Permisos`, `Rol` | Failsafe (`-Pintegracion`) | W (fixtures): `senales`, `senales_correo`, `senales_wazuh`, `adjuntos_correo`, `incidentes` | INSERT de fixtures | Evidencia automatizada del módulo |
| `backend/src/test/java/com/incidesec/backend/seguridad/PermisosCatalogoTest.java` (modificado) | `PermisosCatalogoTest` | Comprueba el catálogo de permisos | — | `Permisos` | Surefire | — | — | Actualizado para 25 permisos |
| `backend/src/test/java/com/incidesec/backend/seguridad/SeguridadPoliticaIT.java` (modificado) | `SeguridadPoliticaIT` | Regresión de permisos de seguridad | — | — | Failsafe | — | — | Actualizado por el catálogo (23 sin `SEGURIDAD_*`) |

## 6. Modelo de datos

Ninguna tabla nueva ni migración. Tablas del esquema de referencia `docs/IncideSec_Esquema_Completo_34_Tablas.sql` y de V1 (`backend/src/main/resources/db/migration/`) que usa C5 (POR VERIFICAR que ambos coinciden en estas tablas; la discrepancia de 34 frente a 39 tablas está en `ESTADO_ACTUAL.md` §10):

- `senales`: cabecera de la señal (`organizacion_id`, `fuente_tipo`, `fuente_clave`, `identificador_externo`, `titulo`, `descripcion`, `fecha_evento`, `recibida_at`, `severidad_tecnica`, `estado` con CHECK `PENDIENTE|REVISADA|DESCARTADA|FALSO_POSITIVO|ASOCIADA`, `payload_original`, `hash_origen`, `deleted_at`).
- `incidente_senal`: vínculo. Clave única `(organizacion_id, incidente_id, senal_id)` (la que usa `ON CONFLICT ... DO NOTHING`); columnas `vinculada_por`, `vinculada_at`, `motivo`.
- `senales_correo`, `adjuntos_correo`, `senales_wazuh`: extensión técnica y adjuntos de la señal. Solo lectura. Se exponen sin `organizacion_id` ni `senal_id`.
- `incidentes`: solo lectura (existencia, estado y, con `INCIDENTES_LEER`, código y título). Con `FOR SHARE` durante la asociación.
- `eventos_auditoria`: escritura append-only; lectura del historial por `entidad = 'senal'` y `entidad_id`.

Las columnas usadas por las consultas de C5 existen en el esquema (las ejecuta `SenalesIT`). Cambios de esquema: **ninguno**.

## 7. API

Todas las rutas van bajo `/api` y sacan la organización de la sesión (no aceptan `organizacionId`).

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/senales` | `SENALES_LEER` | `listar` → `listar` → `contar`, `buscar` | `senales` | 200 `PaginaResponse`; 400 `FILTRO_INVALIDO`; 401; 403 `ACCESO_DENEGADO` |
| `GET /api/senales/{id}` | `SENALES_LEER` (contenido: además `SENALES_LEER_CONTENIDO`) | `detalle` → `detalle` → `cabecera`, `extensionCorreo`, `extensionWazuh`, `adjuntos`, `asociaciones`, `historial` | `senales`, `senales_correo`, `senales_wazuh`, `adjuntos_correo`, `incidente_senal`, `incidentes`, `eventos_auditoria` | 200 `SenalDetalle` (claves camelCase); 404 `NO_ENCONTRADO`; 401; 403 |
| `POST /api/senales/{id}/asociaciones/{incidenteId}/desasociar` | `SENALES_ASOCIAR` **y** `INCIDENTES_LEER` | `desasociar` → `desasociar` → `bloquear`, `incidente`, `desasociar`, `contarAsociaciones`, `cambiarEstado`, `resumen` | `senales`, `incidentes`, `incidente_senal`, `eventos_auditoria` | 200 `SenalResumen`; 400 `VALIDACION_FALLIDA` (motivo ausente o > 1000); 404 `NO_ENCONTRADO` (señal, incidente o asociación inexistente); 409 `INCIDENTE_FINAL`; 403 |
| `GET /api/senales/{id}/asociaciones` | `SENALES_LEER` | `asociaciones` → `asociaciones` → `asociaciones` | `incidente_senal`, `incidentes` | 200 lista `Asociacion`; 404 |
| `POST /api/senales/{id}/revisar` | `SENALES_REVISAR` | `revisar` → `revisar` → `transicion` | `senales`, `eventos_auditoria` | 200 `SenalResumen`; 404; 409 `ESTADO_INVALIDO` o `SENAL_ASOCIADA`; 400 `VALIDACION_FALLIDA` |
| `POST /api/senales/{id}/descartar` | `SENALES_REVISAR` | `descartar` → `descartar` → `transicion` | igual | 200; 400 `VALIDACION_FALLIDA` (motivo ausente o > 1000); 404; 409 |
| `POST /api/senales/{id}/falso-positivo` | `SENALES_REVISAR` | `falsoPositivo` → `marcarFalsoPositivo` → `transicion` | igual | 200; 400; 404; 409 |
| `POST /api/senales/{id}/reabrir` | `SENALES_REVISAR` | `reabrir` → `reabrir` → `transicion` | igual | 200; 400; 404; 409 |
| `POST /api/senales/{id}/asociaciones` | `SENALES_ASOCIAR` **y** `INCIDENTES_LEER` | `asociar` → `asociar` → `bloquear`, `incidente`, `asociar`, `cambiarEstado`, `resumen` | `senales`, `incidentes`, `incidente_senal`, `eventos_auditoria` | 201 `SenalResumen`; 400; 404 `NO_ENCONTRADO` (señal o incidente); 409 `ESTADO_INVALIDO`, `INCIDENTE_FINAL`, `SENAL_YA_ASOCIADA`; 403 |
| `GET /api/incidentes/{incidenteId}/senales` | `SENALES_LEER` **y** `INCIDENTES_LEER` | `deIncidente` → `deIncidente` → `existeIncidente`, `contarDeIncidente`, `deIncidente` | `incidente_senal`, `senales`, `incidentes` | 200 `PaginaResponse<SenalDeIncidente>`; 400 `FILTRO_INVALIDO`; 404 `NO_ENCONTRADO`; 403 |

Cuerpos (JSON):
- `revisar`: `{"nota": "texto opcional, máx. 1000"}`; el cuerpo puede omitirse.
- `descartar`, `falso-positivo`, `reabrir`: `{"motivo": "obligatorio, máx. 1000"}`.
- `asociaciones`: `{"incidenteId": "UUID", "motivo": "obligatorio, máx. 1000"}`.

Filtros de `GET /api/senales`: `fuenteTipo` (`CORREO|WAZUH|MANUAL|API`, sin distinguir mayúsculas), `fuenteClave` (máx. 100), `estado` (los cinco valores), `desde` y `hasta` (instante ISO 8601 con zona), `severidadMin` y `severidadMax` (0–100, rango coherente), `q` (máx. 100 caracteres, sin caracteres de control; busca en el título; con `SENALES_LEER_CONTENIDO` también en la descripción), `pagina` (0–1000), `tamano` (1–100, por defecto 20). Orden: `fecha_evento DESC, id`.

## 8. Flujos extremo a extremo

### 8.1 Listar con filtros
1. `SenalController.listar` recibe los parámetros y el principal (`UsuarioAutenticado`).
2. `SenalService.listar` valida: tipo, estado, clave, rango de fechas, severidad, texto y paginación. Cualquier fallo lanza `FILTRO_INVALIDO` (400).
3. `escaparLike` escapa `\`, `%` y `_` del texto.
4. `SenalRepositorio.contar` y `buscar` ejecutan SQL con `organizacion_id = ?` y `deleted_at IS NULL`. Transacción de solo lectura.

### 8.2 Detalle
1. `SenalService.detalle` obtiene la cabecera. Desde el ajuste de 2026-11-10 la proyección es **explícita** (lista de columnas en `SenalRepositorio`), no `to_jsonb` de la fila completa, para no exponer columnas internas ni cambiar de forma sin aviso.
2. La extensión de correo o de Wazuh se construye con `jsonb_build_object` en claves **camelCase**. Antes salían en snake_case desde `to_jsonb`; el cambio es visible para cualquier cliente que lea el JSON (la colección Postman y el frontend ya usan camelCase).
3. Sin `SENALES_LEER_CONTENIDO` (`tiene(auth, "PERM_SENALES_LEER_CONTENIDO")` en el controlador):
   - Correo: solo `smtpQueueId`, `accionSmtp`, `accionRspamd`, `codigoRespuestaSmtp`, `estadoRelay`, `resultadoSpf`, `resultadoDkim`, `resultadoDmarc`, `puntuacionRspamd`, `simbolosRspamd`, `procesadaAt` y `registradaAt`.
   - Wazuh: solo `wazuhAlertId`, `reglaId`, `reglaNivel`, `agenteId`, `agenteNombre`, `eventoWindowsId`, `canalWindows`, `amenazaDefender`, `indexadaAt` y `registradaAt`.
   - `payloadOriginal` = `null`. Adjuntos sin nombres (solo `mime`, `tamano` y `sha256`).
   - Cabecera: `descripcion` e `identificadorExterno` = `null` (ajuste posterior, D-C5-13). La búsqueda `q` no mira la descripción sin el permiso, para que no sirva de oráculo del contenido.
4. Con `SENALES_LEER_CONTENIDO` se añaden `smtpSesionId`, `messageId`, `remitente`, `destinatario`, `asunto`, `motivoTecnico` y `referenciaLog` (correo), o `ipOrigen`, `indexerDocumentoId` y `detalleTecnico` (Wazuh); además `payloadOriginal` y los nombres de adjuntos.
5. Añade adjuntos (metadatos), asociaciones e historial.
6. `limitar`: sin `INCIDENTES_LEER` (`puedeVerIncidentes` del controlador), cada asociación conserva solo `incidenteId`, `vinculadaPor`, `vinculadaAt` y `motivo`; se omiten código, título y estado del incidente.

### 8.3 Transiciones de revisión (revisar, descartar, falso-positivo, reabrir)
1. `transicion` abre la transacción de escritura y hace `repo.bloquear` (`SELECT ... FOR UPDATE`).
2. Si la señal está `ASOCIADA` → 409 `SENAL_ASOCIADA`. Esta vía no la cambia.
3. Si el estado actual no está en el conjunto de origen permitido → 409 `ESTADO_INVALIDO`.
4. `cambiarEstado` actualiza `senales.estado`.
5. `AuditoriaService.registrarDetalle` escribe `SENAL_REVISADA`, `SENAL_DESCARTADA`, `SENAL_FALSO_POSITIVO` o `SENAL_REABIERTA` con `{"estado": destino, "motivo": ...}` (el motivo solo si se envió).
6. Devuelve `SenalResumen` leído de nuevo. **No devuelve contenido** (ni `payloadOriginal` ni historial).

Transiciones permitidas: PENDIENTE → REVISADA | DESCARTADA | FALSO_POSITIVO; REVISADA → DESCARTADA | FALSO_POSITIVO; DESCARTADA o FALSO_POSITIVO → PENDIENTE (solo `reabrir`, con motivo).

### 8.4 Asociación
1. `asociar` bloquea la señal (`FOR UPDATE`).
2. `repo.incidente` lee el incidente con `FOR SHARE`. Si no existe o es de otra organización → 404 `NO_ENCONTRADO`.
3. Señal `DESCARTADA` o `FALSO_POSITIVO` → 409 `ESTADO_INVALIDO` (hay que reabrirla antes).
4. Incidente con estado final (`CERRADO` o `FALSO_POSITIVO`, según `EstadoIncidente.esFinal`) → 409 `INCIDENTE_FINAL`.
5. `repo.asociar` hace `INSERT ... ON CONFLICT DO NOTHING`. Si no inserta fila → 409 `SENAL_YA_ASOCIADA`.
6. `cambiarEstado(ASOCIADA)`. Dos auditorías: `SENAL_ASOCIADA` sobre la señal y sobre el incidente (`entidad = 'incidente'`), con `incidenteId` o `senalId` en `despues`.
7. Devuelve `SenalResumen` (201). **Una señal puede asociarse a varios incidentes**; la señal ya `ASOCIADA` sigue admitiendo nuevas asociaciones.

Diagrama de secuencia:
```plantuml
@startuml
actor Usuario
participant SenalController
participant SenalService
participant SenalRepositorio
participant AuditoriaService
database PostgreSQL
Usuario -> SenalController : POST /api/senales/{id}/asociaciones
SenalController -> SenalService : asociar(actor, id, incidenteId, motivo)
SenalService -> SenalRepositorio : bloquear(org, id)
SenalRepositorio -> PostgreSQL : SELECT ... FOR UPDATE (senales)
SenalService -> SenalRepositorio : incidente(org, incidenteId)
SenalRepositorio -> PostgreSQL : SELECT ... FOR SHARE (incidentes)
SenalService -> SenalRepositorio : asociar(...)
SenalRepositorio -> PostgreSQL : INSERT incidente_senal ON CONFLICT DO NOTHING
SenalService -> SenalRepositorio : cambiarEstado(ASOCIADA)
SenalService -> AuditoriaService : registrarDetalle (senal e incidente)
SenalController --> Usuario : 201 SenalResumen
@enduml
```

### 8.5 Senales de un incidente
`deIncidente` comprueba la existencia del incidente (sin bloqueo; la transacción es de lectura), cuenta y pagina `incidente_senal` unido a `senales` (sin señales con `deleted_at`).

### 8.6 Desasociación (2026-11-10)
1. `desasociar` bloquea la señal (`FOR UPDATE`) y lee el incidente. Si no existe o es de otra organización → 404 `NO_ENCONTRADO`.
2. Incidente en estado final (`EstadoIncidente.esFinal`: `CERRADO` o `FALSO_POSITIVO`) → 409 `INCIDENTE_FINAL` («reábralo antes de modificar sus señales»).
3. `repo.desasociar` ejecuta `DELETE FROM incidente_senal` por organización, incidente y señal. Si no borra exactamente una fila → 404 `NO_ENCONTRADO` (asociación).
4. Si la señal ya no tiene asociaciones (`contarAsociaciones` = 0), pasa a `PENDIENTE` (requiere una nueva revisión humana; ajuste posterior a la primera redacción de este apartado, que decía `REVISADA`). Si le quedan otras, sigue `ASOCIADA`.
5. Auditoría `SENAL_DESASOCIADA` en la señal (`{incidenteId, motivo, estado}`, donde `estado` es el estado resultante: `PENDIENTE` o `ASOCIADA`) y en el incidente (`entidad = 'incidente'`, `{senalId, motivo}`). El historial de la señal conserva el evento.
6. Devuelve `SenalResumen`. La señal puede volver a asociarse después (la asociación es nueva; el historial anterior se conserva).

Decisiones que la rigen: D-C5-11 y D-C5-12 (estado resultante `PENDIENTE`) en `docs/estado/DECISIONES_TECNICAS.md`.

## 9. Seguridad

- **Autenticación.** La de la infraestructura de seguridad existente (en las pruebas y en la colección, Bearer). Sin token → 401 (`SenalesIT.sinTokenDa401YCadaAccionExigeSuPermiso`).
- **Autorización por permiso.** `@PreAuthorize("hasAuthority('PERM_SENALES_LEER')")` en lectura; `PERM_SENALES_REVISAR` en las cuatro transiciones; `PERM_SENALES_ASOCIAR` y `PERM_INCIDENTES_LEER` en la asociación. `SENALES_REVISAR` no implica `SENALES_LEER`.
- **Aislamiento.** La organización sale de `UsuarioAutenticado.organizacionId()`. Cada consulta lleva `organizacion_id`. Una señal o un incidente ajeno responde 404 (mismo código que inexistente), y no se escribe nada (`aislamientoEntreOrganizaciones` comprueba que no hay filas en `incidente_senal`).
- **Validación.** DTO con Jakarta Validation. Texto libre sin caracteres de control (regex `TEXTO`). Límite de 1000 para motivos y notas; de 100 para `q`; de 100 para `tamano`.
- **Inyección.** Todos los valores van como parámetros (`?`). El texto de búsqueda se escapa para LIKE (`escaparLike`). `SenalesIT` busca `' OR '1'='1` y obtiene 0 resultados.
- **Auditoría.** Cada transición y cada asociación escribe en `eventos_auditoria` con actor, fecha y motivo.
- **Datos sensibles (M2, cerrado 2026-11-10).** El contenido (remitente, destinatario, asunto, `messageId`, `payloadOriginal`, detalle técnico y nombres de adjuntos) requiere el permiso separado `SENALES_LEER_CONTENIDO` (D-C5-10). Sin él, el detalle entrega solo los hechos técnicos de §8.2. `SenalesIT` lo comprueba en la lectura general sin contenido. Pendiente operativo: concederlo al ADMIN de laboratorio con el SQL de §10 (no ejecutado).
- **Desasociación con motivo (M3, cerrado 2026-11-10).** `SENALES_ASOCIAR` + `INCIDENTES_LEER` (§8.6, D-C5-11) y, desde el mismo día, también `INCIDENTES_SEGUIMIENTO` (D-C5-14).
- **Mutaciones sin contenido.** Las respuestas de revisar, descartar, falso-positivo, reabrir y asociar devuelven solo cabecera (`SenalResumen`). Así un usuario con permiso de revisión, sin `SENALES_LEER`, no recibe el contenido (`lasMutacionesNoDevuelvenContenido...`).
- **Secretos.** Ninguno en el código, en las pruebas ni en la colección Postman.

## 10. Configuración

No se añadió ninguna propiedad de `application*.properties` ni variable de entorno (revisión del diff de C5: solo Java de `senales`, `Permisos` y `AuditoriaService`).

Requisito operativo: los permisos `SENALES_*` no llegan solos a los ADMIN de bases existentes. Llegan con el bootstrap (`iniciar-laboratorio.ps1 -Bootstrap`, que requiere autorización) o con un SQL de concesión. El SQL `backend/sql/propuestas/conceder_permisos_fuentes.sql` (nombre conservado por compatibilidad) concede desde 2026-11-10 seis permisos: `FUENTES_LEER`, `FUENTES_GESTIONAR`, `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR` y `SENALES_LEER_CONTENIDO`. **Preparado, NO ejecutado** sobre `Incidesec_test`; procedimiento en `docs/arquitectura/PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md`. Requiere autorización y respaldo. Aviso: el procedimiento indica que `SENALES_LEER_CONTENIDO` no existe aún en la base (25 permisos hoy, 26 con el catálogo nuevo); verificar antes de ejecutar.

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `SenalesIT` | Integración (`@SpringBootTest` + `@AutoConfigureMockMvc`, base `Incidesec_test`) | Permisos y 401/403; mutaciones sin contenido; búsqueda literal; filtros y paginación; 400 en filtros; aislamiento y 404; detalle con extensión; transiciones con motivo e historial; asociaciones y multiplicidad; estados finales; concurrencia (6 hilos); **lectura general sin `SENALES_LEER_CONTENIDO` sin contenido sensible**; **desasociar** (motivo, vuelta a `PENDIENTE` (D-C5-12; POR VERIFICAR que la aserción de `SenalesIT` use este estado), auditoría, 404 y 409 `INCIDENTE_FINAL`) | **13** (11 de C5 + 2 de los ajustes) | Comunicado por el agente principal: `SenalesIT` 13 de 13 y regresión de integración de **292 pruebas, 0 fallos**, sin `EmpaquetadoIT` (ver informe). Fecha: 2026-11-10. **No reejecutado por el documentador.** | `docs/pruebas/2026-11-10/INFORME_CIERRE_MFA_LAB_Y_C6.md` (ajustes) y `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C5_SENALES.md` (hito original) |
| `PermisosCatalogoTest` (modificado) | Unitaria | Catálogo de permisos (26 permisos; 24 sin `SEGURIDAD_*`) | — | Comunicado como modificado; cifra individual POR VERIFICAR | mismo informe |
| `SeguridadPoliticaIT` (modificado) | Integración | Regresión de permisos (26; 24 sin `SEGURIDAD_*`) | — | Incluida en la regresión de 292 (POR VERIFICAR su cifra individual) | mismo informe |
| `AgentesWazuhMigracionIT` (propuesta V5, no de C5) | Integración sobre base temporal | Propuesta V5 de `agentes_wazuh` | 7 | Comunicado: 7 de 7, 0 fallos, base temporal. Incluida en la regresión de 292. | `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` |

Comandos (desde `backend/`, PowerShell; requieren `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER` y `INCIDESEC_TEST_DB_PASSWORD` en la sesión; base `Incidesec_test`, nunca `incidesec_dev`):
```powershell
mvn -B -ntp test
mvn -B -ntp verify -Pintegracion
.\scripts\probar-arranque.ps1 -Puerto 18080
```
`SenalesIT` puede ejecutarse aislada con el filtro de Failsafe o Surefire habitual del proyecto (POR VERIFICAR el comando exacto que se usará en el informe).

**Qué NO se probó:**
- Navegador. La bandeja de C6 tiene pruebas de interfaz con API simulada (`senales.test.tsx`, 10 casos), no con el backend real.
- Datos reales de Postfix, Rspamd ni Wazuh. Los fixtures son sintéticos (`identificador_externo = 'ext-' + UUID`).
- Postman: la carpeta `8i` está preparada, **no ejecutada**.
- Rendimiento de la búsqueda `ILIKE` con volumen real (sin índice `pg_trgm`; ver §14).
- El comportamiento del ADMIN de laboratorio con sus permisos reales (con y sin `INCIDENTES_LEER`) no se ha comprobado en la base de laboratorio; `SenalesIT` usa roles creados en la prueba.

## 12. Postman

Carpeta **`8i. Bandeja de senales (C5; ...)`** en `backend/postman/IncideSec.postman_collection.json`, colocada después de `8h` y antes de `9. Logout y sesion revocable`. **29 peticiones** (24 de C5 y 5 de los ajustes de 2026-11-10: detalle sin `SENALES_LEER_CONTENIDO`, y cuatro de desasociar: 400, 200, 404 y 403). **Estado: preparada, NO ejecutada.** Variables de colección: `senalId` (la rellena el listado) e `incidenteId` (carpeta `8b`); nueva `accessTokenSinContenido` (vacía; token a mano de un usuario con `SENALES_LEER` y sin `SENALES_LEER_CONTENIDO`). Las claves de la respuesta del detalle se comprueban en camelCase (`accionSmtp`, `wazuhAlertId`) y se verifica que no aparezcan las formas snake_case.

Precondiciones:
- El ADMIN necesita `SENALES_LEER`, `SENALES_REVISAR` y `SENALES_ASOCIAR` (y `INCIDENTES_LEER` e `INCIDENTES_SEGUIMIENTO` para asociar y desasociar). Sin ellos las peticiones dan 403.
- Debe existir al menos una señal `CORREO` en `PENDIENTE` en la organización de laboratorio. **No hay endpoint para crearla**: la colección no puede generarla. Se necesita un dato previo (núcleo de ingesta por servicio o SQL de laboratorio aprobado). POR VERIFICAR cómo se preparará.
- `{{incidenteId}}` debe ser un incidente no final (NUEVO, EN_REVISION o EN_TRATAMIENTO). Si la carpeta `8b` lo dejó en CERRADO o FALSO_POSITIVO, la asociación dará 409 `INCIDENTE_FINAL`.
- `accessTokenB` (organización B) y `accessTokenSinPermisos` (sin permisos), de las carpetas 5 y 6.

Orden interno: listar (guarda `senalId`) → detalle → transiciones (revisar, descartar, reabrir, falso positivo, reabrir) → asociar → repeticiones y conflictos → listado desde el incidente. La secuencia de estados está pensada para la señal de partida en `PENDIENTE`.

Resultados esperados: 200/201 en las transiciones válidas; 400 `FILTRO_INVALIDO` y `VALIDACION_FALLIDA`; 409 `ESTADO_INVALIDO`, `SENAL_YA_ASOCIADA` y `SENAL_ASOCIADA`; 404 `NO_ENCONTRADO`; 403 y 401 en los casos de permiso y token.

Una colección importada antes de C5 **no contiene la carpeta `8i`**: hay que reimportar o sincronizar la colección en Postman. Postman no se sincroniza solo. Evidencias: `docs/pruebas/2026-11-10/postman/` (no existen todavía).

## 13. Operación y laboratorio

1. Definir `INCIDESEC_TEST_DB_*` en la sesión (sin archivos `.env`). `INCIDESEC_JWT_SECRET` ya no existe desde 2026-11-09.
2. Arrancar en modo laboratorio: `.\scripts\iniciar.cmd lab`. El bootstrap no se ejecuta sin `-Bootstrap`.
3. Conceder `SENALES_*` al ADMIN de laboratorio solo con autorización y respaldo (procedimiento pendiente; ver §10).
4. Crear señales de prueba solo en `Incidesec_test`, mediante el procedimiento aprobado. No usar `incidesec_dev` para escribir.
5. Limpieza: la API no tiene `DELETE` de señales ni de asociaciones. Las filas de prueba quedan en `Incidesec_test` con sufijos de marca de tiempo.

## 14. Limitaciones, riesgos y pendientes

Hallazgos de la auditoría estática de `auditor-incidesec` sobre C5 (2026-11-10):

- **Corregidos** en este hito: A1 (las mutaciones devolvían contenido: ahora solo `SenalResumen`), M1 (con `INCIDENTES_LEER` ausente, las asociaciones del detalle exponían código, título y estado del incidente: ahora se omiten), M4 parcial (`pagina` ≤ 1000), B1 (incidentes eliminados: excluidos de los conteos y de la lectura de asociaciones), B2 y B4 (detalle de estos dos en el informe de auditoría; POR VERIFICAR su texto exacto).
- **M2 (cerrado 2026-11-10, decisión del estudiante).** Permiso `SENALES_LEER_CONTENIDO` y proyección explícita con camelCase (§8.2, D-C5-10). Hallazgo previo: `to_jsonb` exponía snake_case y todo el contenido a `SENALES_LEER`.
- **M3 (cerrado 2026-11-10, decisión del estudiante).** Desasociación con motivo `POST .../desasociar` (§8.6, D-C5-11). La señal vuelve a `PENDIENTE` solo si ya no tiene asociaciones (D-C5-12).
- **M4 (pendiente).** La búsqueda `ILIKE` y el `count(*)` no tienen índice `pg_trgm`. Se necesitaría una migración aprobada. Medir con `EXPLAIN` antes de decidir.
- **Pendientes de revisión:** transacciones de lectura sin `REPEATABLE READ`; orden del historial por `creado_at` (no por secuencia); pruebas que faltan (incidente en `FALSO_POSITIVO`, señal con `deleted_at`, concurrencia entre asociar y cambiar el estado del incidente, pruebas unitarias de `escaparLike`).
- **Operativo.** Los permisos `SENALES_*` no llegan a los ADMIN de bases existentes sin bootstrap o un SQL de concesión. Ampliar `conceder_permisos_fuentes.sql` es tarea pendiente.
- **Sin navegador, sin Postman ejecutada, sin datos reales.** El estado es IMPLEMENTADO y PROBADO, **NO VALIDADO**. El frontend (C6) se prueba con API simulada.
- **Hallazgos de la auditoría de los ajustes, ABIERTOS (2026-11-10):** (a) CERRADO 2026-11-10: vincular y desvincular exige también `INCIDENTES_SEGUIMIENTO` (decisión del estudiante, D-C5-14; la UI ya lo exige en `SenalDetailPage.tsx`). (b) El hash del destinatario ya no se expone sin contenido: cambio de comportamiento registrado como abierto, sin decisión. (c) La interfaz no tiene pruebas de desasociar ni de edición de fuente (C6, ver `GUIA_FRONTEND_SENALES_FUENTES.md` §13).
- **Pendientes de los ajustes (2026-11-10):** `SENALES_LEER_CONTENIDO` aún no concedido a ninguna base; la desasociación no requiere segunda aprobación (decisión de diseño, D-C5-11; queda registrada con motivo y auditoría); el selector del frontend solo muestra 100 incidentes.
- **Discrepancia de terminología.** «IT por HTTP» significa MockMvc (pila Spring MVC completa, sin socket TCP). No es un servidor HTTP escuchando.
- **Relación con C4.** Las señales Wazuh se leen con su extensión (`senales_wazuh`), pero el origen de las señales Wazuh sigue sin cliente ni conexión. Sin consecuencias para C5.

## 15. Defensa académica

1. **¿Por qué una señal no es un incidente?** Porque una señal es un hecho técnico que puede ser ruido. Convertirla en incidente sin revisión humana generaría casos falsos y mezclaría datos técnicos con la gestión. Por eso C5 nunca crea ni cambia un incidente.
2. **¿Qué pasa si alguien descarta una señal que luego resulta real?** Puede reabrirse con motivo (`DESCARTADA` → `PENDIENTE`). El historial conserva ambos cambios con actor y motivo.
3. **¿Por qué no se puede asociar una señal descartada?** Para que una decisión de descarte no se contradiga con una asociación sin reabrirla antes. Es una regla de coherencia.
4. **¿Por qué una señal puede estar en varios incidentes?** Un mismo hecho técnico puede afectar a varios casos. La clave única impide repetir el mismo par.
5. **¿Cómo se evitan dos transiciones simultáneas?** `SELECT ... FOR UPDATE` sobre la señal. La prueba de concurrencia lanza 6 hilos y comprueba que solo una asociación se crea.
6. **¿Qué impide que el incidente cambie mientras se asocia?** `FOR SHARE` sobre el incidente: un `UPDATE` concurrente de esa fila espera al commit de la asociación. No hay prueba de concurrencia de ese caso; está en la lista de pendientes.
7. **¿Cómo se protege la organización?** Sale de la sesión; las consultas la filtran; lo ajeno responde 404.
8. **¿Qué ve alguien que solo puede revisar?** La respuesta de la mutación (solo cabecera), no el contenido. Pero el riesgo M2 sigue abierto para quien tiene `SENALES_LEER`.
9. **¿Qué significa `FILTRO_INVALIDO`?** Es el código con el que el cliente distingue un filtro o paginación fuera de rango. El estado HTTP es 400.
10. **¿Cómo se escapa la búsqueda?** `escaparLike` escapa `\`, `%` y `_` y la consulta usa `ESCAPE '\'`. La prueba busca `%` y `100%_real` y comprueba que solo coincide lo literal.
11. **¿Qué auditoría se escribe?** `SENAL_REVISADA`, `SENAL_DESCARTADA`, `SENAL_FALSO_POSITIVO`, `SENAL_REABIERTA`, `SENAL_ASOCIADA` (en la señal y en el incidente), con actor, fecha y motivo.
12. **¿Está validado?** No. Está implementado y probado por HTTP simulado contra la base de pruebas. No se ha probado en navegador ni con datos reales.
13. **¿Por qué no hay desasociación?** Es un pendiente (M3) que requiere una decisión sobre la trazabilidad de la asociación retirada.
14. **¿Qué diferencia hay entre `SenalesIT` y la colección Postman?** La prueba automatizada se ejecutó. La carpeta `8i` está preparada, no ejecutada.

## 16. Checklist de cierre del módulo

- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas de integración de C5 comunicadas (`SenalesIT` 11, regresión 292 con 0 fallos). Pruebas unitarias de C5: ninguna propia (POR VERIFICAR la cifra de `PermisosCatalogoTest`)
- [ ] Informe de cierre en `docs/pruebas/2026-11-10/` (creado; `probar-arranque.ps1` POR VERIFICAR)
- [x] Colección Postman actualizada (carpeta `8i`, 24 peticiones, **no ejecutada**)
- [x] Sin secretos en archivos, logs ni capturas
- [x] Esquema respetado (sin migración; sin columnas nuevas)
- [ ] Auditoría de M2, M3 y M4 resuelta (pendiente de decisión del estudiante)
- [ ] Frontend de la bandeja (no existe)
- [ ] Validación en navegador y con datos reales (no existe)
- [ ] `docs/estado/ESTADO_ACTUAL.md` actualizado (hecho en este hito)
- [ ] Commit del hito (pendiente; lo decide el agente principal tras verificar)
