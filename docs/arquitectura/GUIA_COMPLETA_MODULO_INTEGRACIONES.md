# Guía del módulo Integraciones (C1: fuentes de integración)

Fecha: 2026-11-09 · Commit de referencia: `36c9a1b` (base anterior; el commit de C1 aún no existe y se registrará al commitear) · Estado global: **implementado y probado (automatizado)**; **no validado**. C2 a C5 **no implementados**.

## 1. Propósito y alcance
- **Problema que resuelve:** una PYME necesita declarar qué orígenes de señales de seguridad autoriza (correo entrante, alertas de Wazuh, otra API) y en qué modo llegan (PUSH: el origen empuja; PULL: IncideSec consulta). Cada fuente queda registrada por organización, con su configuración no secreta y una **referencia** a un gestor de secretos, sin guardar nunca el secreto.
- **Incluye (C1):** alta, consulta (con filtros), actualización, activación y desactivación de fuentes; validación de entrada; auditoría de cada cambio; permisos `FUENTES_LEER` y `FUENTES_GESTIONAR`.
- **No incluye:**
  - **C2 a C5: no implementados.** El alcance detallado de cada sub-hito no figura en este documento; no hay código de recepción de señales, ingesta, consulta a Wazuh ni normalización.
  - Recepción de señales de correo (Postfix/Rspamd) y de alertas de Wazuh (`senales`, `senales_correo`, `senales_wazuh`: tablas existentes, sin uso en C1).
  - Peticiones salientes a `endpointPublico` (la auditoría prevé su implementación en C4 con protección SSRF).
  - Asociación de señales con incidentes (`incidente_senal`).
  - Borrado de fuentes (no hay `DELETE`), paginación y pantalla de interfaz.

## 2. Correspondencia con requisitos académicos
| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Integraciones de la sección 4 (señales de correo), sección 5 (Wazuh) y sección 6 (normalización) de `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §2 | Solo la **configuración** de fuentes (`fuentes_integracion`). La recepción y normalización no existen | D Sí · I Parcial (C1) · P Sí (automatizado) · V No | `FuentesIT` (7), `FuenteValidadorTest` (7) |
| Aislamiento por organización y auditoría (RNF-01 y RNF-04 en la matriz; IDs por confirmar) | Organización desde la sesión; 404 entre organizaciones; `FUENTE_*` en `eventos_auditoria` | D Sí · I Sí · P Sí · V No | `FuentesIT.filtraPorTipoYNoVeFuentesDeOtraOrganizacion`, `creaInactivaNoDevuelveSecretoYAudita` |

No se verificó la redacción de los requisitos contra el documento académico (el PDF no está en el repositorio). Los identificadores RF/RNF de esta tabla **no se asignan** en C1; la correspondencia queda como POR VERIFICAR en `docs/academico/MATRIZ_TRAZABILIDAD.md`.

## 3. Fundamentos necesarios
- **Fuente de integración:** un origen autorizado de señales por organización. Se identifica por `tipo` (`CORREO`, `WAZUH`, `API`) y `clave` (identificador legible, único por organización y tipo sin distinguir mayúsculas).
- **Modo PUSH / PULL:** en PUSH el origen envía los datos a IncideSec; en PULL IncideSec consulta al origen cada `intervaloSegundos`. Decisión: `CORREO` solo PUSH, `WAZUH` solo PULL, `API` ambos (`FuenteValidador.MODOS_POR_TIPO`).
- **Referencia a secreto:** el sistema guarda solo un **identificador** (p. ej. `lab/wazuh/api`) que apunta a un gestor de secretos. El valor del secreto nunca entra en la base de datos ni en la API.
- **Configuración no secreta:** objeto JSON acotado (8192 bytes UTF-8, profundidad 5) en el que se rechazan claves con apariencia de secreto y URL con credenciales.
- **Activación condicionada:** una fuente nace **inactiva**. Activarla exige `referenciaSecreto` y, si es PULL, `endpointPublico` e `intervaloSegundos`. Una fuente activa no se edita: primero se desactiva.
- **Transacciones y auditoría:** cada cambio se hace en una transacción de Spring y su evento `FUENTE_*` se registra en la misma transacción (`AuditoriaService.registrarAtomico`).

## 4. Arquitectura
- Paquete raíz: `backend/src/main/java/com/incidesec/backend/integraciones/`.
  - `web` y `web/dto`: `FuenteController` (REST, `@PreAuthorize`) y `FuentesDtos` (records; respuesta sin el valor de la referencia).
  - `servicio`: `FuenteService` (transacciones, auditoría, organización desde el principal) y `FuenteValidador` (reglas puras, sin BD).
  - `repositorio`: `FuenteRepositorio` (JDBC con `JdbcTemplate`, consultas con `organizacion_id` y `deleted_at IS NULL`).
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
| `integraciones/servicio/FuenteValidador.java` | `FuenteValidador` | Validación de tipo, clave, nombre, modo, intervalo, endpoint, referencia, configuración y requisitos para activar | `tipo`, `clave`, `nombre`, `modo`, `intervalo`, `endpoint`, `referenciaSecreto`, `configuracion`, `faltantesParaActivar` | `ApiException` | `FuenteService` | — | Reglas probables sin base de datos |
| `integraciones/repositorio/FuenteRepositorio.java` | `FuenteRepositorio` (`record Fila`) | Acceso JDBC a `fuentes_integracion` | `listar`, `porId`, `bloquear` (`FOR UPDATE`), `insertar`, `actualizar`, `fijarActiva` | `JdbcTemplate` | `FuenteService` | `fuentes_integracion` (R/W) | Consultas con aislamiento por organización |
| `src/test/.../integraciones/FuenteValidadorTest.java` | Unitaria | Reglas de validación | 7 `@Test` | `FuenteValidador` | Maven Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/FuentesIT.java` | Integración | HTTP (MockMvc) con permisos, aislamiento, auditoría y concurrencia | 7 `@Test` | `IntegracionBase` (guarda de `Incidesec_test`), JDBC para auditoría | Maven Failsafe (`-Pintegracion`) | `fuentes_integracion`, `eventos_auditoria` (lectura) | Comprobación end-to-end del backend |
| `seguridad/Permisos.java` (**modificado**) | `Permisos` | Catálogo de permisos | `FUENTES_LEER`, `FUENTES_GESTIONAR` en `CATALOGO` (20 → 22) | — | `BootstrapService`, pruebas | — | Permisos nuevos del módulo |
| `src/test/.../seguridad/PermisosCatalogoTest.java` (**modificado**) | Unitaria | Cifra del catálogo | `elCatalogoTiene22PermisosYIncluyeLosDeSeguridad` | `Permisos` | Surefire | — | Cifra actualizada |
| `src/test/.../seguridad/SeguridadPoliticaIT.java` (**modificado**) | Integración | Cifras de permisos del ADMIN de prueba | catálogo 22; ADMIN sin seguridad 18 → 20; `/api/admin/permisos` 22 | `Permisos` | Failsafe | — | Cifras actualizadas |
| `backend/postman/IncideSec.postman_collection.json` (**modificado**) | Colección | Carpeta `8h. Integraciones - fuentes` (17 peticiones) | — | Variables de colección | Postman (manual) | — | Verificación HTTP manual |

Sin cambios de esquema ni de dependencias en C1.

## 6. Modelo de datos
- **Tabla usada:** `fuentes_integracion`. Definición en `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` (líneas 412–434) y en el SQL oficial `docs/IncideSec_Esquema_Completo_34_Tablas.sql` (líneas 418–440). Columnas que usa C1: `id`, `organizacion_id`, `tipo`, `clave`, `nombre`, `modo`, `endpoint_publico`, `configuracion_no_secreta` (JSONB), `referencia_secreto`, `activa`, `intervalo_segundos`, `creada_at`, `updated_at`, `deleted_at` (solo se filtra; C1 no lo escribe).
- **Restricciones en la base de datos:** `tipo` ∈ {CORREO, WAZUH, API}; `modo` ∈ {PUSH, PULL}; `clave` y `nombre` no vacíos; `intervalo_segundos` ≥ 30 o nulo; `configuracion_no_secreta` es un objeto JSON; `endpoint_publico` no vacío si existe; índice único parcial `ux_fuentes_clave_vigente` sobre `(organizacion_id, tipo, lower(clave))` con `deleted_at IS NULL`; FK compuesta `uq_fuentes_integracion_tenant_id (organizacion_id, id)`; trigger `trg_fuentes_updated` para `updated_at`.
- **Reglas solo en la aplicación (sin CHECK en el esquema):** intervalo máximo de 86400 s; modo válido para el tipo (CORREO solo PUSH, WAZUH solo PULL); `activa` exige `referencia_secreto` y, si PULL, endpoint e intervalo; intervalo nulo en PUSH; límite de 8192 bytes y profundidad 5 de la configuración; endpoint sin userinfo, consulta ni fragmento.
- **Eliminación lógica:** la columna `deleted_at` existe y se filtra, pero C1 no ofrece borrado.
- **Tablas que referencian `fuentes_integracion`:** cuatro claves foráneas de V1 (líneas 458, 502, 567 y 601) la usan; C1 no escribe en ellas.
- **Cambios propuestos al esquema:** **ninguno.** Los CHECK que faltan (modo por tipo, activa exige referencia) requerirían una migración con aprobación; no se propone en C1.

## 7. API
Base: `/api/integraciones/fuentes`. La organización sale siempre de la sesión; ningún endpoint recibe `organizacionId`. Sin token: 401. Sin permiso: 403.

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

## 9. Seguridad
- **Autenticación y autorización:** `@PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")` en las consultas y `PERM_FUENTES_GESTIONAR` en alta, edición, activación y desactivación. Sin token: 401; sin permiso: 403.
- **Aislamiento:** la organización sale de `UsuarioAutenticado.organizacionId()`. Todas las consultas filtran por `organizacion_id`; una fuente de otra organización responde 404 (`NO_ENCONTRADO`). Cubierto por `FuentesIT`.
- **Validación de entrada:** Bean Validation en los DTO (tamaños máximos) y `FuenteValidador` (formatos, listas blancas de tipo y modo, rango de intervalo, endpoint http/https sin credenciales, consulta ni fragmento, referencia con caracteres `[A-Za-z0-9_./:-]`, configuración sin claves con apariencia de secreto a cualquier profundidad y sin URL con credenciales). Los `DTO` están separados de la entidad (no hay entidad JPA: el acceso es JDBC).
- **Secretos:** el valor del secreto nunca se guarda ni se devuelve. `referenciaSecreto` solo admite un identificador. La respuesta muestra `tieneReferenciaSecreto`. La auditoría registra `TIPO` y `CLAVE`, sin configuración ni endpoint.
- **Errores sin fugas:** `ApiException` con mensajes fijos en español; no se devuelven trazas.
- **Auditoría:** `FUENTE_CREADA`, `FUENTE_ACTUALIZADA`, `FUENTE_ACTIVADA` y `FUENTE_DESACTIVADA` en `eventos_auditoria` (`entidad = fuente_integracion`), en la misma transacción que el cambio.
- **Límites conocidos:** la auditoría no guarda valores antes y después; no hay límite de tamaño de cuerpo específico para `/api/integraciones/**`; el `endpointPublico` se acepta sin comprobar redirecciones ni direcciones internas (SSRF, ver §14). Un secreto escrito como valor de texto dentro de la configuración (no como clave) no se detecta (limitación de diseño).

## 10. Configuración
- **Propiedades nuevas:** ninguna. No hay variables de entorno nuevas. Flyway sigue apagado y `ddl-auto=validate` no revisa esta tabla (es JDBC).
- **Permisos:** `FUENTES_LEER` y `FUENTES_GESTIONAR` se conceden a los roles ADMIN **solo al ejecutar el bootstrap**. Los ADMIN ya creados en `Incidesec_test` no los tienen hasta que se autorice un re-bootstrap (`iniciar-laboratorio.ps1 -Bootstrap`) o un SQL aprobado. Sin ello, las peticiones dan 403.
- **Si falta algo:** la tabla `fuentes_integracion` debe existir en la base (esquema V1). Que el arranque falle o no sin ella no está comprobado (POR VERIFICAR, porque `ddl-auto=validate` no revisa las consultas JDBC). No hay valores por defecto que cambiar.

## 11. Pruebas
| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `FuenteValidadorTest` | Unitaria | Tipo y modo, intervalo, clave y nombre, endpoint, referencia, configuración, requisitos para activar | 7 | Dentro de `mvn test`: OK (2026-11-09). Cifra total no comunicada | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md` |
| `FuentesIT` | Integración (MockMvc, `SpringBootTest`, `Incidesec_test`) | 401/403; alta inactiva sin secreto y auditada; configuración inválida; duplicado 409 y otra organización puede usar la clave; activar exige configuración y desactivar permite editar; filtros y aislamiento; creación concurrente con la misma clave | 7 | 7/7 en `mvn verify -Pintegracion` (2026-11-09) | Ídem |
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

**Qué NO se probó:** Postman (colección preparada, **no ejecutada**); navegador y E2E (no hay interfaz de C1); SSRF y redirecciones (no hay peticiones salientes); paginación (no existe); unitarias de `FuenteService` (no existen); concurrencia de actualización y activación (solo se prueba la creación concurrente); la auditoría antes y después; el arranque de `dev`; la consulta de `/api/integraciones/fuentes` con el JAR en marcha.

## 12. Postman
- Carpeta `8h. Integraciones - fuentes (C1; ...)` en `backend/postman/IncideSec.postman_collection.json`, colocada **antes de `9. Logout`**. Contiene **17 peticiones**: crear WAZUH PULL y CORREO PUSH; CORREO con PULL (400); configuración con clave de apariencia secreta (400); sin token (401); sin `FUENTES_GESTIONAR` (403); listar (200); listar con filtros; consultar por id (200); consultar de otra organización (404); actualizar inactiva (200); clave duplicada (409); crear WAZUH sin referencia (201); activar incompleta (409 con `motivos`); activar completa (200); actualizar activa (409); desactivar (200).
- Variables nuevas, vacías: `fuenteId`, `fuenteClave`, `fuenteIncompletaId` (se rellenan durante la ejecución).
- **Precondición:** el ADMIN debe tener `FUENTES_LEER` y `FUENTES_GESTIONAR` (bootstrap o SQL aprobado), `accessTokenB` (carpeta 5) y `accessTokenSinPermisos` (carpeta 6).
- **Estado:** **preparada, NO ejecutada** en Postman ni en Newman. Validación del JSON: **POR VERIFICAR** (no se ejecutó un parser en esta sesión; el balance de llaves se revisó a mano).
- Recuento: 183 peticiones en 19 carpetas (166 en 18 antes de C1).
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
5. Sin prueba unitaria de `FuenteService`.
6. Invariantes (activa exige referencia; PUSH sin intervalo; intervalo máximo; modo por tipo) solo en la aplicación. Añadir CHECK requiere una migración aprobada.
7. Operativo: los permisos `FUENTES_*` solo llegan a los ADMIN de la base al ejecutar el bootstrap (ver §10). No se ejecutó bootstrap en ninguna base.
8. Interfaz: `frontend/src/i18n/locales/es.ts` y `en.ts` no tienen etiquetas para `FUENTES_*`. Un permiso sin traducción se muestra con su código (comportamiento ya previsto en la interfaz). C1 no cambia el frontend.
9. Postman no ejecutada; JSON sin validar con parser.
10. Pendientes de C2 a C5 (no implementados).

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

## 16. Checklist de cierre del módulo
- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias e integración ejecutadas (cifras en §11; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md`)
- [ ] Salida de consola guardada en `docs/pruebas/2026-11-09/` (POR VERIFICAR; no consta en el encargo)
- [x] Colección Postman actualizada (preparada y **no ejecutada**)
- [x] Sin secretos en archivos, logs ni capturas (las referencias son identificadores)
- [x] Esquema respetado (sin columnas ni relaciones inventadas; sin migraciones)
- [ ] Commit de C1 (pendiente; el hash se registrará al commitear)
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D116 a D121)
