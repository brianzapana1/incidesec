# Guía del módulo Integraciones (C1: fuentes de integración; C2: núcleo de ingesta)

Fecha: 2026-11-09 · Commit de C1: `a22be65` · C2 (núcleo de ingesta): sin commit al redactar; su hash se registrará al commitear. Estado global: **C1 implementado y probado (automatizado)**; **C2 núcleo implementado y probado a nivel de servicio (automatizado)**; **no validado**. **Endpoint HTTP de ingesta y autenticación del colector: NO implementados (BLOQUEADOS hasta aprobar la migración D-C2-01).** C3 a C5 **no implementados**. Detalle de C2 en §17.

## 1. Propósito y alcance
- **Problema que resuelve:** una PYME necesita declarar qué orígenes de señales de seguridad autoriza (correo entrante, alertas de Wazuh, otra API) y en qué modo llegan (PUSH: el origen empuja; PULL: IncideSec consulta). Cada fuente queda registrada por organización, con su configuración no secreta y una **referencia** a un gestor de secretos, sin guardar nunca el secreto.
- **Incluye (C1):** alta, consulta (con filtros), actualización, activación y desactivación de fuentes; validación de entrada; auditoría de cada cambio; permisos `FUENTES_LEER` y `FUENTES_GESTIONAR`.
- **No incluye:**
  - **C2 (núcleo de ingesta): implementado a nivel de servicio, sin endpoint HTTP ni autenticación del colector** (BLOQUEADOS por la migración D-C2-01; §17).
  - **C3 a C5: no implementados.** Solo se sabe por la auditoría que C4 incluye la petición saliente a `endpointPublico` (§14.1). El alcance de C3 y C5 no figura en la documentación (POR VERIFICAR con el plan).
  - Recepción de señales de correo (Postfix/Rspamd) y de alertas de Wazuh por HTTP. Las tablas `senales_correo` y `senales_wazuh` no tienen uso. `senales` la escribe C2 solo a nivel de servicio (sin endpoint).
  - Peticiones salientes a `endpointPublico` (la auditoría prevé su implementación en C4 con protección SSRF).
  - Asociación de señales con incidentes (`incidente_senal`).
  - Borrado de fuentes (no hay `DELETE`), paginación y pantalla de interfaz.

## 2. Correspondencia con requisitos académicos
| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Integraciones de la sección 4 (señales de correo), sección 5 (Wazuh) y sección 6 (normalización) de `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §2 | Solo la **configuración** de fuentes (`fuentes_integracion`). La recepción y normalización no existen | D Sí · I Parcial (C1) · P Sí (automatizado) · V No | `FuentesIT` (7), `FuenteValidadorTest` (7) |
| Aislamiento por organización y auditoría (RNF-01 y RNF-04 en la matriz; IDs por confirmar) | Organización desde la sesión; 404 entre organizaciones; `FUENTE_*` en `eventos_auditoria` | D Sí · I Sí · P Sí · V No | `FuentesIT.filtraPorTipoYNoVeFuentesDeOtraOrganizacion`, `creaInactivaNoDevuelveSecretoYAudita` |
| Sección 6 del alcance (normalización de señales) y auditoría de ingesta (C2; IDs por confirmar) | Núcleo de ingesta a nivel de servicio: normalización, redacción de metadatos, deduplicación por identificador externo, ingesta parcial, idempotencia de lote e `INGESTA_REGISTRADA`. Sin endpoint HTTP | D Sí · I Parcial (C2 núcleo) · P Sí (automatizado, servicio) · V No | `IngestaIT` (12), `NormalizadorSenalTest` (5), `ClavesSecretasTest` (2), `FuenteServiceTest` (5) |

No se verificó la redacción de los requisitos contra el documento académico (el PDF no está en el repositorio). Los identificadores RF/RNF de esta tabla **no se asignan** en C1; la correspondencia queda como POR VERIFICAR en `docs/academico/MATRIZ_TRAZABILIDAD.md`.

## 3. Fundamentos necesarios
- **Fuente de integración:** un origen autorizado de señales por organización. Se identifica por `tipo` (`CORREO`, `WAZUH`, `API`) y `clave` (identificador legible, único por organización y tipo sin distinguir mayúsculas).
- **Modo PUSH / PULL:** en PUSH el origen envía los datos a IncideSec; en PULL IncideSec consulta al origen cada `intervaloSegundos`. Decisión: `CORREO` solo PUSH, `WAZUH` solo PULL, `API` ambos (`FuenteValidador.MODOS_POR_TIPO`).
- **Referencia a secreto:** el sistema guarda solo un **identificador** (p. ej. `lab/wazuh/api`) que apunta a un gestor de secretos. El valor del secreto nunca entra en la base de datos ni en la API.
- **Configuración no secreta:** objeto JSON acotado (8192 bytes UTF-8, profundidad 5) en el que se rechazan claves con apariencia de secreto y URL con credenciales.
- **Activación condicionada:** una fuente nace **inactiva**. Activarla exige `referenciaSecreto` y, si es PULL, `endpointPublico` e `intervaloSegundos`. Una fuente activa no se edita: primero se desactiva.
- **Transacciones y auditoría:** cada cambio se hace en una transacción de Spring y su evento `FUENTE_*` se registra en la misma transacción (`AuditoriaService.registrarAtomico`).
- **Señal (C2):** registro técnico recibido de una fuente autorizada. **No es un incidente**: nace `PENDIENTE`. Se identifica dentro de su fuente por el `identificadorExterno` que envía el origen; sin él no se acepta.
- **Lote e ingesta parcial (C2):** un lote de 1 a 100 eventos se procesa en una transacción y cada evento se acepta o se rechaza por separado. Estado de la ejecución: `COMPLETADA` (sin rechazos), `PARCIAL` (algún evento aceptado y algún rechazo) o `FALLIDA` (ninguno aceptado).

## 4. Arquitectura
- Paquete raíz: `backend/src/main/java/com/incidesec/backend/integraciones/`.
  - `web` y `web/dto`: `FuenteController` (REST, `@PreAuthorize`) y `FuentesDtos` (records; respuesta sin el valor de la referencia).
  - `servicio`: `FuenteService` (transacciones, auditoría, organización desde el principal) y `FuenteValidador` (reglas puras, sin BD).
  - `repositorio`: `FuenteRepositorio` (JDBC con `JdbcTemplate`, consultas con `organizacion_id` y `deleted_at IS NULL`).
  - C2 (núcleo de ingesta, sin controlador): `servicio/IngestaService` (record `ContextoFuente` como frontera de confianza; transacción por lote), `servicio/NormalizadorSenal` (normalización sin BD), `servicio/ClavesSecretas` (regla de nombres con apariencia de secreto; la usan también `FuenteValidador` y `NormalizadorSenal`), `repositorio/IngestaRepositorio` (JDBC sobre `ejecuciones_ingesta` y `senales`) y `web/dto/IngestaDtos` (contrato del lote y de la respuesta).
- Dependencias reales (constructores y llamadas): `FuenteController` → `FuenteService` → `FuenteRepositorio`, `AuditoriaService` (`seguridad/servicio`), `ApiException` (`seguridad/web`), `UsuarioAutenticado` (`seguridad/seguridad`). `FuenteService` llama a `FuenteValidador` (métodos estáticos).

```plantuml
@startuml
package "integraciones.web" { class FuenteController }
package "integraciones.servicio" { class FuenteService class FuenteValidador }
package "integraciones.repositorio" { class FuenteRepositorio }
package "seguridad" { class AuditoriaService class ApiException class UsuarioAutenticado }
FuenteController --> FuenteService
FuenteService --> FuenteValidador
FuenteService --> FuenteRepositorio
FuenteService --> AuditoriaService
FuenteService ..> ApiException
FuenteController ..> UsuarioAutenticado
@enduml
```

## 5. Inventario de archivos
| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Por qué es necesario |
|---|---|---|---|---|---|---|---|
| `integraciones/web/FuenteController.java` | `FuenteController` | Endpoints REST bajo `/api/integraciones/fuentes` | `listar`, `obtener`, `crear`, `actualizar`, `activar`, `desactivar` | `FuenteService`, `UsuarioAutenticado` | Spring MVC (cliente HTTP) | — | Entrada HTTP y autorización por permiso |
| `integraciones/web/dto/FuentesDtos.java` | `CrearFuenteRequest`, `ActualizarFuenteRequest`, `FuenteResponse` | Contrato de entrada y salida, separado de la base | — | Bean Validation, `JsonNode` | `FuenteController`, `FuenteService` | — | No exponer el valor de la referencia ni el esquema interno |
| `integraciones/servicio/FuenteService.java` | `FuenteService` | Reglas transaccionales y auditoría | `listar`, `obtener`, `crear`, `actualizar`, `activar`, `desactivar`, `configuracion` (privado), `aRespuesta` (privado) | `FuenteRepositorio`, `FuenteValidador`, `AuditoriaService`, `ApiException` | `FuenteController` | `fuentes_integracion` (R/W) vía repositorio; `eventos_auditoria` (W) vía auditoría | Lógica de negocio fuera del controlador |
| `integraciones/servicio/FuenteValidador.java` | `FuenteValidador` | Validación de tipo, clave, nombre, modo, intervalo, endpoint, referencia, configuración y requisitos para activar | `tipo`, `clave`, `nombre`, `modo`, `intervalo`, `endpoint`, `referenciaSecreto`, `configuracion`, `faltantesParaActivar` | `ApiException`, `ClavesSecretas` (C2) | `FuenteService` | — | Reglas probables sin base de datos |
| `integraciones/repositorio/FuenteRepositorio.java` | `FuenteRepositorio` (`record Fila`) | Acceso JDBC a `fuentes_integracion` | `listar`, `porId`, `bloquear` (`FOR UPDATE`), `compartir` (`FOR SHARE`, C2), `insertar`, `actualizar`, `fijarActiva` | `JdbcTemplate` | `FuenteService` | `fuentes_integracion` (R/W) | Consultas con aislamiento por organización |
| `src/test/.../integraciones/FuenteValidadorTest.java` | Unitaria | Reglas de validación | 7 `@Test` | `FuenteValidador` | Maven Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/FuentesIT.java` | Integración | HTTP (MockMvc) con permisos, aislamiento, auditoría y concurrencia | 7 `@Test` | `IntegracionBase` (guarda de `Incidesec_test`), JDBC para auditoría | Maven Failsafe (`-Pintegracion`) | `fuentes_integracion`, `eventos_auditoria` (lectura) | Comprobación end-to-end del backend |
| `integraciones/servicio/IngestaService.java` (C2) | `IngestaService`, `ContextoFuente` (record) | Procesa un lote de una fuente ya autenticada: relee la fuente, idempotencia, normalización, inserción y auditoría | `ingerir`, constructor con `Clock` (pruebas) | `FuenteRepositorio.compartir`, `IngestaRepositorio`, `NormalizadorSenal`, `AuditoriaService`, `ApiException` | Ningún controlador (C2 bloqueado); `IngestaIT` | `fuentes_integracion` (R, `FOR SHARE`), `ejecuciones_ingesta` (R/W), `senales` (W vía repositorio), `eventos_auditoria` (W) | Núcleo de la ingesta; frontera de confianza |
| `integraciones/servicio/NormalizadorSenal.java` (C2) | `NormalizadorSenal`, `Normalizada`, `Rechazo` | Valida y normaliza un evento sin BD; redacta metadatos; calcula la huella informativa | `normalizar`, `redactar`, `hash` | `ClavesSecretas`, Jackson | `IngestaService` | — | Reglas del evento con códigos de rechazo fijos |
| `integraciones/servicio/ClavesSecretas.java` (C2) | `ClavesSecretas` | Decide si un nombre parece secreto, comparando por palabras (camelCase, snake_case, tildes) | `parece` | — | `NormalizadorSenal`, `FuenteValidador` | — | Una sola regla para C1 y C2 (ver §14.11) |
| `integraciones/repositorio/IngestaRepositorio.java` (C2) | `IngestaRepositorio` (`record Ejecucion`) | JDBC de ejecuciones y señales; deduplicación e idempotencia por índices únicos | `iniciar`, `porIdempotencia`, `finalizar`, `insertarSiNueva` | `JdbcTemplate` | `IngestaService` | `ejecuciones_ingesta` (R/W), `senales` (W) | Inserción atómica (`ON CONFLICT DO NOTHING`) |
| `integraciones/web/dto/IngestaDtos.java` (C2) | `EventoEntrada`, `LoteRequest`, `ResultadoEvento`, `IngestaResponse`, `MAX_EVENTOS` = 100 | Contrato del lote y de la respuesta; sin organización ni fuente en el cuerpo | — | Bean Validation (solo `@NotEmpty` y `@Size` del lote) | `IngestaService` | — | Separar contrato y entidad |
| `src/test/.../integraciones/NormalizadorSenalTest.java` (C2) | Unitaria | Normalización, códigos de rechazo, límites y redacción | 5 `@Test` | `NormalizadorSenal` | Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/ClavesSecretasTest.java` (C2) | Unitaria | Regla por palabras | 2 `@Test` | `ClavesSecretas` | Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/FuenteServiceTest.java` (C2) | Unitaria | Activación, actualización, duplicados y validación sin llegar al repositorio (repositorio simulado) | 5 `@Test` | `FuenteService` | Surefire | — | Cubre el hueco de C1 (§14.5), solo parcialmente |
| `src/test/.../integraciones/IngestaIT.java` (C2) | Integración (servicio, `Incidesec_test`) | Registro, duplicados, ingesta parcial, redacción, idempotencia, fuente inactiva o ajena, NUL, lote vacío o excesivo, desactivación concurrente y lotes concurrentes | 12 `@Test` | `IntegracionBase` (guarda), `IngestaService` | Failsafe (`-Pintegracion`) | `senales`, `ejecuciones_ingesta`, `eventos_auditoria` (lectura) | Prueba del núcleo sin HTTP |
| `src/test/.../PropuestaCredencialesFuenteIT.java` (C2) | Integración (base temporal) | DDL de la propuesta V4 y su rollback | 3 `@Test` | Flyway, `backend/sql/propuestas/` | Failsafe | temporal (`incidesec_fw_it_*`) | Ver `PROPUESTA_CREDENCIALES_FUENTE.md` |
| `backend/sql/propuestas/V4__credenciales_fuente.sql` y `_ROLLBACK.sql` (C2) | SQL propuesto | Tabla `credenciales_fuente` | — | — | Solo con aprobación | — | **DISEÑADO, NO aplicado** (D-C2-01) |
| `seguridad/Permisos.java` (**modificado**) | `Permisos` | Catálogo de permisos | `FUENTES_LEER`, `FUENTES_GESTIONAR` en `CATALOGO` (20 → 22) | — | `BootstrapService`, pruebas | — | Permisos nuevos del módulo |
| `src/test/.../seguridad/PermisosCatalogoTest.java` (**modificado**) | Unitaria | Cifra del catálogo | `elCatalogoTiene22PermisosYIncluyeLosDeSeguridad` | `Permisos` | Surefire | — | Cifra actualizada |
| `src/test/.../seguridad/SeguridadPoliticaIT.java` (**modificado**) | Integración | Cifras de permisos del ADMIN de prueba | catálogo 22; ADMIN sin seguridad 18 → 20; `/api/admin/permisos` 22 | `Permisos` | Failsafe | — | Cifras actualizadas |
| `backend/postman/IncideSec.postman_collection.json` (**modificado**) | Colección | Carpeta `8h. Integraciones - fuentes` (17 peticiones) | — | Variables de colección | Postman (manual) | — | Verificación HTTP manual |

Sin cambios de esquema ni de dependencias en C1. En C2 tampoco hay cambios de esquema en ninguna base ni de dependencias; el SQL de la propuesta V4 está en `backend/sql/propuestas/`, sin aplicar.

## 6. Modelo de datos
- **Tabla usada:** `fuentes_integracion`. Definición en `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` (líneas 412–434) y en el SQL oficial `docs/IncideSec_Esquema_Completo_34_Tablas.sql` (líneas 418–440). Columnas que usa C1: `id`, `organizacion_id`, `tipo`, `clave`, `nombre`, `modo`, `endpoint_publico`, `configuracion_no_secreta` (JSONB), `referencia_secreto`, `activa`, `intervalo_segundos`, `creada_at`, `updated_at`, `deleted_at` (solo se filtra; C1 no lo escribe).
- **Restricciones en la base de datos:** `tipo` ∈ {CORREO, WAZUH, API}; `modo` ∈ {PUSH, PULL}; `clave` y `nombre` no vacíos; `intervalo_segundos` ≥ 30 o nulo; `configuracion_no_secreta` es un objeto JSON; `endpoint_publico` no vacío si existe; índice único parcial `ux_fuentes_clave_vigente` sobre `(organizacion_id, tipo, lower(clave))` con `deleted_at IS NULL`; FK compuesta `uq_fuentes_integracion_tenant_id (organizacion_id, id)`; trigger `trg_fuentes_updated` para `updated_at`.
- **Reglas solo en la aplicación (sin CHECK en el esquema):** intervalo máximo de 86400 s; modo válido para el tipo (CORREO solo PUSH, WAZUH solo PULL); `activa` exige `referencia_secreto` y, si PULL, endpoint e intervalo; intervalo nulo en PUSH; límite de 8192 bytes y profundidad 5 de la configuración; endpoint sin userinfo, consulta ni fragmento.
- **Eliminación lógica:** la columna `deleted_at` existe y se filtra, pero C1 no ofrece borrado.
- **Tablas que referencian `fuentes_integracion`:** cuatro claves foráneas de V1 (líneas 458, 502, 567 y 601) la usan; C1 no escribe en ellas.
- **Cambios propuestos al esquema:** **ninguno en C1.** Los CHECK que faltan (modo por tipo, activa exige referencia) requerirían una migración con aprobación; no se propone en C1. La propuesta de C2 es solo la tabla `credenciales_fuente` (D-C2-01, `docs/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`), no aplicada.
- **C2 usa tablas existentes de V1, sin DDL:**
  - `senales` (V1, líneas 201–228): `organizacion_id`, `fuente_tipo` (CHECK `CORREO`, `WAZUH`, `MANUAL`, `API`), `fuente_clave` (VARCHAR(100)), `identificador_externo` (VARCHAR(255)), `titulo` (VARCHAR(250), no vacío), `descripcion`, `fecha_evento`, `severidad_tecnica` (0 a 100), `estado` (por defecto `PENDIENTE`), `hash_origen` (CHAR(64) hexadecimal), `payload_original` (JSONB objeto). Índice único `ux_senales_externas` sobre `(organizacion_id, fuente_tipo, fuente_clave, identificador_externo)` con `WHERE identificador_externo IS NOT NULL`: es la clave de deduplicación.
  - `ejecuciones_ingesta` (V1, líneas 437–468): `estado` (`INICIADA`, `COMPLETADA`, `PARCIAL`, `FALLIDA`), contadores `recibidos`, `registrados`, `duplicados`, `fallidos`, `idempotencia_clave` (VARCHAR(180)), `correlacion_id`, `iniciada_at`, `finalizada_at`. Índice único `ux_ingestas_idempotencia` sobre `(organizacion_id, fuente_id, idempotencia_clave)` con `WHERE idempotencia_clave IS NOT NULL`. FK compuesta a `fuentes_integracion`.
  - Invariantes del esquema que C2 cumple: longitudes de `titulo`, `identificador` y `fuente_clave`; severidad 0 a 100; `payload_original` objeto JSON.
  - Límites conocidos: `senales` no tiene clave foránea a `fuentes_integracion` (`fuente_tipo` y `fuente_clave` solo se copian) y el índice no filtra `deleted_at` (§14.10.e).

## 7. API
Base: `/api/integraciones/fuentes`. La organización sale siempre de la sesión; ningún endpoint recibe `organizacionId`. Sin token: 401. Sin permiso: 403.

**C2 no añade endpoints.** La ingesta (`IngestaService.ingerir`) no tiene ruta HTTP. El endpoint de ingesta y la autenticación del colector (credencial de máquina) están BLOQUEADOS hasta aprobar la migración de D-C2-01. Hasta entonces, ninguna petición externa puede enviar señales.

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/integraciones/fuentes?tipo=&activa=` | `FUENTES_LEER` | `listar` → `FuenteService.listar` (valida `tipo`) → `FuenteRepositorio.listar` | `fuentes_integracion` (R) | 200; 400 `FUENTE_INVALIDA` (tipo no permitido) |
| `GET /api/integraciones/fuentes/{id}` | `FUENTES_LEER` | `obtener` → `FuenteService.obtener` → `porId` | R | 200; 404 `NO_ENCONTRADO` (inexistente u otra organización) |
| `POST /api/integraciones/fuentes` | `FUENTES_GESTIONAR` | `crear` → `FuenteService.crear` → `FuenteValidador` → `insertar` + auditoría | W `fuentes_integracion`, W `eventos_auditoria` | 201; 400 `FUENTE_INVALIDA`; 409 `FUENTE_DUPLICADA`; 400 por validación de DTO (código de `GlobalExceptionHandler`, POR VERIFICAR para este endpoint) |
| `PUT /api/integraciones/fuentes/{id}` | `FUENTES_GESTIONAR` | `actualizar` → `FuenteService.actualizar` → `bloquear` (`FOR UPDATE`) → `actualizar` + auditoría | R/W `fuentes_integracion`, W `eventos_auditoria` | 200; 400 `FUENTE_INVALIDA`; 404 `NO_ENCONTRADO`; 409 `FUENTE_ACTIVA` |
| `POST /api/integraciones/fuentes/{id}/activar` | `FUENTES_GESTIONAR` | `activar` → `FuenteService.activar` → `bloquear` → `fijarActiva(true)` + auditoría | R/W `fuentes_integracion`, W `eventos_auditoria` | 200; 404; 409 `FUENTE_INCOMPLETA` con `motivos[]` |
| `POST /api/integraciones/fuentes/{id}/desactivar` | `FUENTES_GESTIONAR` | `desactivar` → `FuenteService.desactivar` → `bloquear` → `fijarActiva(false)` + auditoría | R/W, W `eventos_auditoria` | 200; 404 |

Forma de la respuesta (`FuenteResponse`): `id`, `tipo`, `clave`, `nombre`, `modo`, `endpointPublico`, `configuracion`, `tieneReferenciaSecreto` (booleano), `activa`, `intervaloSegundos`, `creadaAt`, `updatedAt`. **No incluye `referenciaSecreto`.** Los errores usan `ApiError` (`codigo`, `mensaje`, `timestamp`, `correlacion` y `motivos` solo en `FUENTE_INCOMPLETA`).

## 8. Flujos extremo a extremo

### 8.1 Alta de una fuente
1. `FuenteController.crear` recibe `CrearFuenteRequest` (Bean Validation) y exige `PERM_FUENTES_GESTIONAR`.
2. `FuenteService.crear` valida con `FuenteValidador`: `tipo`, `clave`, `modo` (según tipo), configuración, `nombre`, `endpoint`, `referenciaSecreto` e `intervalo` (según modo). Cualquier fallo lanza `FUENTE_INVALIDA` antes de tocar la base.
3. `FuenteRepositorio.insertar` inserta con `activa = FALSE`. Una violación del índice único (`DuplicateKeyException`) se traduce a `FUENTE_DUPLICADA` (409).
4. `AuditoriaService.registrarAtomico` registra `FUENTE_CREADA` con motivo `TIPO:<tipo>,CLAVE:<clave>` (sin secretos).
5. Se relee la fila con `porId` y se devuelve `FuenteResponse` (201).

```plantuml
@startuml
actor Cliente
participant FuenteController
participant FuenteService
participant FuenteValidador
participant FuenteRepositorio
participant AuditoriaService
Cliente -> FuenteController: POST /api/integraciones/fuentes
FuenteController -> FuenteService: crear(actor, req)
FuenteService -> FuenteValidador: tipo, clave, modo, configuracion...
FuenteService -> FuenteRepositorio: insertar(...)
FuenteService -> AuditoriaService: registrarAtomico(FUENTE_CREADA)
FuenteService -> FuenteRepositorio: porId(org, id)
FuenteController --> Cliente: 201 FuenteResponse
@enduml
```

### 8.2 Actualización (solo fuentes inactivas)
1. `FuenteService.actualizar` bloquea la fila (`bloquear`, `FOR UPDATE`) dentro de la organización.
2. Si `activa` es verdadero: `FUENTE_ACTIVA` (409). No se modifica nada.
3. Valida modo, nombre, endpoint, configuración, referencia e intervalo; actualiza y audita `FUENTE_ACTUALIZADA`. El `tipo` y la `clave` no cambian.

### 8.3 Activación
1. `FuenteService.activar` bloquea la fila.
2. Si ya está activa, responde 200 sin cambios ni auditoría nueva.
3. Si no, `FuenteValidador.faltantesParaActivar` devuelve `referenciaSecreto` (siempre que falte) y, si PULL, `endpointPublico` e `intervaloSegundos`. Si la lista no está vacía: 409 `FUENTE_INCOMPLETA` con `motivos`.
4. Si está completa: `fijarActiva(true)` y auditoría `FUENTE_ACTIVADA`.

```plantuml
@startuml
actor Cliente
participant FuenteService
participant FuenteRepositorio
participant FuenteValidador
participant AuditoriaService
Cliente -> FuenteService: POST .../{id}/activar
FuenteService -> FuenteRepositorio: bloquear(org, id)
alt ya activa
  FuenteService --> Cliente: 200 sin cambios
else inactiva
  FuenteService -> FuenteValidador: faltantesParaActivar(...)
  alt faltan datos
    FuenteService --> Cliente: 409 FUENTE_INCOMPLETA + motivos
  else completa
    FuenteService -> FuenteRepositorio: fijarActiva(true)
    FuenteService -> AuditoriaService: FUENTE_ACTIVADA
    FuenteService --> Cliente: 200 activa=true
  end
end
@enduml
```

### 8.4 Desactivación
`FuenteService.desactivar` bloquea la fila; si estaba activa, `fijarActiva(false)` y auditoría `FUENTE_DESACTIVADA`. Desde esta situación la fuente puede editarse.

### 8.5 Ingesta de un lote (C2; solo servicio, sin HTTP)
1. `IngestaService.ingerir(ContextoFuente, LoteRequest)`, transaccional: **una transacción por lote**.
2. Relee la fuente con `FuenteRepositorio.compartir` (`FOR SHARE`), filtrando organización, `id` y `deleted_at IS NULL`. Si no existe, es ajena o está inactiva, lanza 403 `FUENTE_NO_AUTORIZADA` con el mismo mensaje en los tres casos. El `FOR SHARE` hace que una desactivación concurrente (`FOR UPDATE`) espere al commit de la ingesta en curso (auditoría: carrera ingesta/desactivar, corregida).
3. Valida el lote: entre 1 y 100 eventos (400 `LOTE_INVALIDO`). `idempotenciaClave` es opcional y admite de 1 a 180 caracteres de `[A-Za-z0-9_.:-]`.
4. Idempotencia: `IngestaRepositorio.iniciar` inserta la ejecución con `ON CONFLICT ... DO NOTHING`. Si la clave ya se usó con esa fuente, devuelve el resultado guardado con `repetida = true` y no reprocesa nada.
5. Por cada evento: `NormalizadorSenal.normalizar` (puede lanzar un `Rechazo` con código fijo) y después `insertarSiNueva` (`ON CONFLICT DO NOTHING` sobre `ux_senales_externas`). Resultado por evento: `REGISTRADA`, `DUPLICADA` o `RECHAZADA` (con su código).
6. Estado final: `COMPLETADA` (sin rechazos), `PARCIAL` (aceptados y rechazados) o `FALLIDA` (ninguno aceptado). `finalizar` actualiza la ejecución.
7. Auditoría `INGESTA_REGISTRADA` (entidad `ejecucion_ingesta`, actor NULL, motivo con estado y contadores), en la misma transacción.
8. Un error inesperado revierte todo el lote, incluida la ejecución. El emisor puede reintentar sin duplicar señales.

Códigos de rechazo por evento (fijos; nunca se devuelve el dato recibido): `EVENTO_VACIO`, `SIN_IDENTIFICADOR`, `IDENTIFICADOR_INVALIDO` (más de 255 caracteres o de control), `TITULO_INVALIDO` (vacío o más de 250), `DESCRIPCION_INVALIDA` (más de 8000 caracteres o caracteres de control, salvo saltos de línea, retornos de carro y tabulador; los caracteres C1 de 0x80 a 0x9F no se comprueban), `FECHA_INVALIDA` (antes de 2000-01-01 o más de 24 h en el futuro), `SEVERIDAD_INVALIDA` (fuera de 0 a 100), `METADATOS_INVALIDOS` (no es objeto o contiene NUL), `METADATOS_DEMASIADO_GRANDES` (más de 16384 bytes UTF-8 tras redactar) y `METADATOS_DEMASIADO_ANIDADOS` (profundidad mayor que 5).

## 9. Seguridad
- **Autenticación y autorización:** `@PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")` en las consultas y `PERM_FUENTES_GESTIONAR` en alta, edición, activación y desactivación. Sin token: 401; sin permiso: 403.
- **Aislamiento:** la organización sale de `UsuarioAutenticado.organizacionId()`. Todas las consultas filtran por `organizacion_id`; una fuente de otra organización responde 404 (`NO_ENCONTRADO`). Cubierto por `FuentesIT`.
- **Validación de entrada:** Bean Validation en los DTO (tamaños máximos) y `FuenteValidador` (formatos, listas blancas de tipo y modo, rango de intervalo, endpoint http/https sin credenciales, consulta ni fragmento, referencia con caracteres `[A-Za-z0-9_./:-]`, configuración sin claves con apariencia de secreto a cualquier profundidad y sin URL con credenciales). Los `DTO` están separados de la entidad (no hay entidad JPA: el acceso es JDBC).
- **Secretos:** el valor del secreto nunca se guarda ni se devuelve. `referenciaSecreto` solo admite un identificador. La respuesta muestra `tieneReferenciaSecreto`. La auditoría registra `TIPO` y `CLAVE`, sin configuración ni endpoint.
- **Errores sin fugas:** `ApiException` con mensajes fijos en español; no se devuelven trazas.
- **Auditoría:** `FUENTE_CREADA`, `FUENTE_ACTUALIZADA`, `FUENTE_ACTIVADA` y `FUENTE_DESACTIVADA` en `eventos_auditoria` (`entidad = fuente_integracion`), en la misma transacción que el cambio.
- **Ingesta (C2, núcleo):** la organización y la fuente salen solo de `ContextoFuente`, nunca del payload. Ese contexto lo producirá la futura capa de credenciales (D-C2-01; hoy no existe). Fuente ajena, inexistente o inactiva: mismo 403. Metadatos: los valores bajo nombres con apariencia de secreto se guardan como `[REDACTADO]` (se inspeccionan los nombres, no los valores). `payload_original` guarda los metadatos ya redactados. `hash_origen` (SHA-256) es informativo y **no** es la clave de deduplicación. Los rechazos devuelven códigos fijos; el dato recibido nunca se devuelve ni se registra.
- **Límites conocidos:** la auditoría no guarda valores antes y después; no hay límite de tamaño de cuerpo específico para `/api/integraciones/**`; el `endpointPublico` se acepta sin comprobar redirecciones ni direcciones internas (SSRF, ver §14). Un secreto escrito como valor de texto dentro de la configuración (no como clave) no se detecta (limitación de diseño).

## 10. Configuración
- **Propiedades nuevas:** ninguna. No hay variables de entorno nuevas. C2 tampoco añade propiedades ni variables; no hay bootstrap nuevo. Flyway sigue apagado y `ddl-auto=validate` no revisa esta tabla (es JDBC).
- **Permisos:** `FUENTES_LEER` y `FUENTES_GESTIONAR` se conceden a los roles ADMIN **solo al ejecutar el bootstrap**. Los ADMIN ya creados en `Incidesec_test` no los tienen hasta que se autorice un re-bootstrap (`iniciar-laboratorio.ps1 -Bootstrap`) o un SQL aprobado. Sin ello, las peticiones dan 403.
- **Si falta algo:** la tabla `fuentes_integracion` debe existir en la base (esquema V1). Que el arranque falle o no sin ella no está comprobado (POR VERIFICAR, porque `ddl-auto=validate` no revisa las consultas JDBC). No hay valores por defecto que cambiar.

## 11. Pruebas
| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `FuenteValidadorTest` | Unitaria | Tipo y modo, intervalo, clave y nombre, endpoint, referencia, configuración, requisitos para activar | 7 | Dentro de `mvn test`: OK (2026-11-09). Cifra total no comunicada | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md` |
| `FuentesIT` | Integración (MockMvc, `SpringBootTest`, `Incidesec_test`) | 401/403; alta inactiva sin secreto y auditada; configuración inválida; duplicado 409 y otra organización puede usar la clave; activar exige configuración y desactivar permite editar; filtros y aislamiento; creación concurrente con la misma clave | 7 | 7/7 en `mvn verify -Pintegracion` (2026-11-09) | Ídem |
| `NormalizadorSenalTest` (C2) | Unitaria | Normalización, códigos de rechazo, límites y redacción | 5 | Dentro de `mvn verify -Pintegracion` (2026-11-09; cifra por clase no comunicada) | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md` |
| `ClavesSecretasTest` (C2) | Unitaria | Regla por palabras para nombres con apariencia de secreto | 2 | Ídem | Ídem |
| `FuenteServiceTest` (C2) | Unitaria | Activación, actualización, duplicados y validación con repositorio simulado | 5 | Ídem | Ídem |
| `IngestaIT` (C2) | Integración (servicio, `Incidesec_test`) | Registro, duplicados, ingesta parcial, redacción, idempotencia, fuente inactiva o ajena, NUL en metadatos, lote vacío o excesivo, desactivación concurrente, lotes concurrentes con el mismo evento y con la misma clave | 12 | Dentro de los 263 de `mvn verify -Pintegracion` (2026-11-09), 0 fallos | Ídem |
| `PropuestaCredencialesFuenteIT` (C2) | Integración (base temporal) | DDL de la propuesta V4 y su rollback | 3 | Ídem | Ídem; `docs/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` |
| `EmpaquetadoIT` | Integración | JAR ejecutable | 3 | 3/3 (2026-11-09) | Ídem |
| `FlywayMigracionesIT` | Integración | Migraciones en base temporal (regresión) | 5 | 5/5 (2026-11-09) | Ídem |
| Suite de integración | Integración | Todo el backend contra `Incidesec_test` | 248 | 248 pruebas, 0 fallos (2026-11-09) | Ídem |
| Arranque del JAR | Operación | `probar-arranque.ps1 -Puerto 18080` | — | ARRANQUE VERIFICADO: proceso vivo, HTTP 401 en los endpoints sondeados. `/api/integraciones/fuentes` no se sondeó | Ídem |

**Comandos para reproducir** (desde `backend\`, PowerShell; requieren las variables `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER` e `INCIDESEC_TEST_DB_PASSWORD` en la sesión):
```powershell
mvn -B -ntp test
mvn -B -ntp verify -Pintegracion
.\scripts\probar-arranque.ps1 -Puerto 18080
```
Base usada: `Incidesec_test`. Nunca `incidesec_dev`.

**Qué NO se probó:** Postman (colección preparada, **no ejecutada**); navegador y E2E (no hay interfaz de C1); SSRF y redirecciones (no hay peticiones salientes); paginación (no existe); `FuenteService` solo con 5 pruebas unitarias (`FuenteServiceTest`, desde C2); en C2: ningún endpoint HTTP de ingesta, ni autenticación del colector, ni prueba de la ingesta a través de HTTP, ni concurrencia entre procesos (solo hilos en `IngestaIT`); concurrencia de actualización y activación (solo se prueba la creación concurrente); la auditoría antes y después; el arranque de `dev`; la consulta de `/api/integraciones/fuentes` con el JAR en marcha.

## 12. Postman
- Carpeta `8h. Integraciones - fuentes (C1; ...)` en `backend/postman/IncideSec.postman_collection.json`, colocada **antes de `9. Logout`**. Contiene **17 peticiones**: crear WAZUH PULL y CORREO PUSH; CORREO con PULL (400); configuración con clave de apariencia secreta (400); sin token (401); sin `FUENTES_GESTIONAR` (403); listar (200); listar con filtros; consultar por id (200); consultar de otra organización (404); actualizar inactiva (200); clave duplicada (409); crear WAZUH sin referencia (201); activar incompleta (409 con `motivos`); activar completa (200); actualizar activa (409); desactivar (200).
- Variables nuevas, vacías: `fuenteId`, `fuenteClave`, `fuenteIncompletaId` (se rellenan durante la ejecución).
- **Precondición:** el ADMIN debe tener `FUENTES_LEER` y `FUENTES_GESTIONAR` (bootstrap o SQL aprobado), `accessTokenB` (carpeta 5) y `accessTokenSinPermisos` (carpeta 6).
- **Estado:** **preparada, NO ejecutada** en Postman ni en Newman. Validación del JSON: **POR VERIFICAR** (no se ejecutó un parser en esta sesión; el balance de llaves se revisó a mano).
- Recuento: 183 peticiones en 19 carpetas (166 en 18 antes de C1). **C2 no añade ni modifica peticiones** (no hay endpoints nuevos).
- Las pruebas no borran datos (la API no tiene `DELETE`): las fuentes creadas quedan en la organización de laboratorio con sufijos de marca de tiempo.
- Una colección ya importada en Postman no contiene `8h`: debe reimportarse (reemplazar la anterior).

## 13. Operación y laboratorio
- Arranque del laboratorio: `.\scripts\iniciar.cmd lab` (sin `-Bootstrap`); la colección exige el modo laboratorio (perfil `test`, Bearer habilitado).
- Permisos nuevos: solo con autorización explícita, re-bootstrap o SQL aprobado (ver §10).
- No usar `incidesec_dev` para estas pruebas. No hay limpieza por API; cualquier limpieza requiere SQL aprobado con respaldo.

## 14. Limitaciones, riesgos y pendientes
Hallazgos del auditor (`auditor-incidesec`, lectura estática, 2026-11-09). Sin hallazgos de aislamiento, autorización, inyección SQL, secretos ni condiciones de carrera. Pendientes:
1. **SSRF por `endpointPublico` (Bajo en C1; Medio cuando C4 haga la petición).** Hoy se aceptan `localhost`, IP privadas, `169.254.169.254` y `http` sin cifrar. En C4 habrá que resolver el host al conectar, rechazar loopback, link-local y direcciones privadas, no seguir redirecciones, poner timeouts y exigir `https` fuera de pruebas.
2. Auditoría sin valores antes y después de los campos cambiados.
3. Sin límite de tamaño de cuerpo específico para `/api/integraciones/**` (el límite general de la aplicación aplica).
4. Secretos escritos como valor de cadena (no como clave ni como URL) no se detectan: limitación de diseño.
5. `FuenteService` tiene 5 pruebas unitarias (`FuenteServiceTest`, C2) con repositorio simulado; no cubren todas las ramas.
6. Invariantes (activa exige referencia; PUSH sin intervalo; intervalo máximo; modo por tipo) solo en la aplicación. Añadir CHECK requiere una migración aprobada.
7. Operativo: los permisos `FUENTES_*` solo llegan a los ADMIN de la base al ejecutar el bootstrap (ver §10). No se ejecutó bootstrap en ninguna base.
8. Interfaz: `frontend/src/i18n/locales/es.ts` y `en.ts` no tienen etiquetas para `FUENTES_*`. Un permiso sin traducción se muestra con su código (comportamiento ya previsto en la interfaz). C1 no cambia el frontend.
9. Postman no ejecutada; JSON sin validar con parser.
10. **C2 (núcleo, implementado a nivel de servicio):**
    - (a) Falta el endpoint HTTP de ingesta y la autenticación del colector. BLOQUEADOS hasta aprobar la migración D-C2-01 (`docs/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`).
    - (b) El límite del cuerpo JSON antes de parsear es requisito del futuro controlador (100 eventos de hasta 16 KB de metadatos son unos 1,6 MB).
    - (c) `ContextoFuente` es un `record` público: la frontera de confianza es solo por convención (fábrica restringida o prueba ArchUnit, pendiente).
    - (d) La redacción se hace solo por nombre, no por valor.
    - (e) `ux_senales_externas` no filtra `deleted_at`, y `senales.fuente_tipo`/`fuente_clave` no tienen clave foránea a `fuentes_integracion`.
    - (f) SSRF de `endpointPublico` sigue pendiente para C4.
    - (g) La descripción no rechaza los caracteres C1 (0x80 a 0x9F). Menor.
    - (h) Un lote totalmente rechazado queda `FALLIDA` y consume su clave de idempotencia: un reintento idéntico devuelve el mismo resultado (diseño). Un lote con error inesperado no consume la clave.
    - (i) C1: sin auditoría antes y después de los cambios, y sin límite de cuerpo específico en `/api/integraciones/**`.
11. **Regla compartida por C1 y C2 (`ClavesSecretas`):** sustituye la lista de subcadenas de D118. Con la regla nueva, `clave` o `sesion` sueltas ya **no** se rechazan como nombres de configuración (sí `llave`, `clave_secreta`, `sesionId`, `apiKey`, `contrasena`, `password` o `cookie`). Esto es más permisivo que D118 y ningún test lo cubre (POR VERIFICAR; decisión pendiente de aceptar o revertir).
12. Pendientes de C3 a C5 (no implementados; alcance POR VERIFICAR).

## 15. Defensa académica
1. **¿Qué problema resuelve C1?** Declarar, por organización, qué orígenes de señales están autorizados y cómo llegan, sin guardar secretos.
2. **¿Por qué una fuente nace inactiva?** Para que nada se active sin una configuración completa y sin revisión explícita. La activación es un paso deliberado.
3. **¿Por qué CORREO solo PUSH y WAZUH solo PULL?** Refleja cómo funciona cada origen: el colector de correo empuja los datos y Wazuh se consulta. La API admite ambos. Decisión en `docs/estado/DECISIONES_TECNICAS.md` (D116).
4. **¿Dónde se guarda el secreto?** En ningún sitio del sistema. Se guarda un identificador (`referenciaSecreto`) que apunta a un gestor de secretos externo; la API nunca lo devuelve.
5. **¿Qué impide guardar una contraseña dentro de la configuración?** Se rechazan claves con apariencia de secreto a cualquier profundidad, URL con credenciales y configuraciones grandes o demasiado anidadas. Es una barrera razonable, no una garantía absoluta (limitación §14.4).
6. **¿Cómo se protege una organización de otra?** La organización sale de la sesión, nunca del cliente. Una fuente ajena responde 404 igual que una inexistente.
7. **¿Por qué no se puede editar una fuente activa?** Para no cambiar el origen de una ingesta en curso. Primero se desactiva.
8. **¿Cómo se evitan dos fuentes iguales?** Índice único parcial en la base de datos sobre organización, tipo y clave sin distinguir mayúsculas. La aplicación responde 409 `FUENTE_DUPLICADA`.
9. **¿Qué pasa si dos peticiones activan la misma fuente a la vez?** La fila se bloquea con `FOR UPDATE` y las operaciones se serializan.
10. **¿Qué queda sin verificar?** Las peticiones salientes (SSRF), la interfaz y la colección en Postman. Están anotados como pendientes.
11. **¿Por qué no hay DELETE?** En C1 no se pidió y el esquema tiene `deleted_at` para una eliminación lógica futura. Sin borrado no se pierde auditoría.
12. **¿Qué es VALIDADO y qué no?** C1 está implementado y probado de forma automatizada. No está validado: falta ejecutar Postman y comprobarlo en navegador.
13. **¿Por qué una señal no es un incidente?** Una señal es un dato técnico que aún no se ha evaluado. Nace `PENDIENTE` y solo un analista la convierte en incidente (paso fuera de C2). Así una alerta automática no genera incidentes sin revisión.
14. **¿Cómo se evitan duplicados si el mismo evento llega dos veces?** El origen debe dar un identificador estable. El índice único `ux_senales_externas` rechaza la segunda copia de forma atómica, aunque lleguen lotes en paralelo. Un evento sin identificador se rechaza, porque una huella del contenido cambiaría con cualquier edición.
15. **¿Qué pasa si el emisor reintenta un lote entero?** Con la misma `idempotenciaClave` se devuelve el resultado guardado y no se reprocesa. Si el fallo fue inesperado, toda la transacción se revierte y el reintento es seguro.

## 16. Checklist de cierre del módulo
- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias e integración ejecutadas (cifras en §11; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md`)
- [ ] Salida de consola guardada en `docs/pruebas/2026-11-09/` (POR VERIFICAR; no consta en el encargo)
- [x] Colección Postman actualizada (preparada y **no ejecutada**)
- [x] Sin secretos en archivos, logs ni capturas (las referencias son identificadores)
- [x] Esquema respetado (sin columnas ni relaciones inventadas; sin migraciones)
- [x] Commit de C1: `a22be65`
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D116 a D121; D-C2-01 a D-C2-04 en C2)
- [x] C2 (núcleo): esta guía (§17), `docs/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`, informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md`
- [ ] C2: endpoint HTTP de ingesta y autenticación del colector (BLOQUEADOS por D-C2-01)
- [ ] C2: commit (el hash se registrará al commitear)
- [ ] C2: colección Postman sin cambios (correcto: no hay endpoints nuevos)

## 17. Hito C2: núcleo de ingesta de señales (2026-11-09)

**Estado: IMPLEMENTADO y PROBADO a nivel de servicio (automatizado); NO VALIDADO; sin endpoint HTTP; sin autenticación del colector.**

- **Qué hace:** recibe un lote de eventos de una fuente ya identificada (`ContextoFuente`), normaliza cada evento, registra señales `PENDIENTE`, descarta duplicados por identificador externo, aplica idempotencia de lote y deja auditoría `INGESTA_REGISTRADA`.
- **Qué NO hace:** no tiene ruta HTTP; no valida credenciales (no existe la capa); no crea incidentes; no consulta orígenes (PULL, C4); no asocia señales a incidentes (`incidente_senal`).
- **Archivos:** §4 y §5 (filas C2). **Flujo:** §8.5. **Modelo de datos:** §6 (tablas `senales` y `ejecuciones_ingesta`, sin DDL). **Seguridad:** §9. **Pruebas:** §11. **Pendientes:** §14, puntos 10 y 11.
- **Decisiones:** D-C2-01 (credenciales de máquina; **pendiente de migración**), D-C2-02 (frontera de confianza y lote parcial), D-C2-03 (deduplicación e idempotencia), D-C2-04 (redacción y normalización), en `docs/estado/DECISIONES_TECNICAS.md`.
- **Bloqueo:** el endpoint y la autenticación del colector esperan la aprobación de la migración V4 (tabla `credenciales_fuente`, aplicada a `Incidesec_test` con respaldo) y la implementación de la capa de credenciales. Sin ellos, `ContextoFuente` no puede producirse fuera de pruebas.
- **Cifras:** `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test`: BUILD SUCCESS, 263 pruebas de integración, 0 fallos, tras las correcciones de la auditoría (incluye la suite de C1 de 248). Antes de las correcciones: unitarias 234 con 0 fallos y 261 de integración con 0 fallos. Arranque: `probar-arranque.ps1` verificado antes de las correcciones; **no repetido después** (los cambios posteriores son de servicio, repositorio, pruebas y SQL propuesto). **Pendiente antes del cierre de C2** según `CLAUDE.md`.
- **Postman:** sin cambios. **Navegador y E2E:** no ejecutados.
