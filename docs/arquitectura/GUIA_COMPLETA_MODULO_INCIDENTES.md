# Guía del módulo de incidentes

Fecha: 2026-11-08 · Commit de referencia: `68a389e` (HEAD). **El código del módulo aún no está commiteado** (árbol de trabajo) · Estado global: **implementado y probado** (pruebas automatizadas unitarias e integración). No está validado: falta la ejecución de la colección Postman y las llamadas HTTP reales de este módulo.

Todo lo que se afirma sale de los archivos del repositorio. Rutas relativas a `backend/src/main/java/com/incidesec/backend/incidentes/` salvo indicación. Las cifras de pruebas son las ejecutadas el 2026-11-08 (ver sección 11).

Abreviaturas: `org` = organización (empresa cliente); `PK` clave primaria; `FK` clave foránea; `DTO` objeto de transporte JSON.

---

## 1. Propósito y alcance

**Problema.** Una MYPE o PYME boliviana necesita registrar cada incidente de seguridad tecnológico (phishing, acceso no autorizado, fuga de datos), saber en qué estado está, quién lo atiende y qué se hizo, dejando rastro verificable de cada cambio.

**Incluye (implementado):**
- Registro de incidentes con código correlativo por organización (`INC-000001`, `INC-000002`, ...).
- Consulta paginada y filtrada por estado; consulta de detalle.
- Edición de título, descripción, categoría y activo principal (solo si el incidente no está cerrado).
- Máquina de estados con transiciones controladas y motivo obligatorio al cerrar.
- Asignación de responsable (un usuario de la misma organización que pueda leer incidentes).
- Historial de acciones de seguimiento, append-only, consultable.
- Auditoría de cada operación en `eventos_auditoria`.

**No incluye (pendiente o fuera de este módulo):**
- Evidencias (tabla `evidencias` existe en el esquema; sin código).
- Eliminación lógica: la entidad mapea `deleted_at` y las consultas lo filtran, pero no hay endpoint de borrado.
- Severidad y evaluación de riesgo: la tabla `incidentes` no tiene columna de severidad; pertenece al módulo de riesgo (pendiente).
- Filtros avanzados (fechas, responsable, texto), notificaciones por correo, integración con Wazuh o IA, frontend (`frontend/` es solo plantilla).

---

## 2. Correspondencia con requisitos académicos

**Aviso:** el texto de los requisitos funcionales y no funcionales **NO está verificado**. El documento académico no está en el repositorio (ver `docs/estado/ESTADO_ACTUAL.md` §10). Los identificadores RF/RNF siguientes son provisionales y deben contrastarse con el documento oficial antes de la entrega.

| Requisito (POR VERIFICAR: número y texto) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Registro de incidentes de seguridad | `IncidenteService.crear`, `POST /api/incidentes` | IMPLEMENTADO, PROBADO | `IncidentesIT.registrarIncidente...`, `IncidenteServiceTest.crearGenera...` |
| Seguimiento del incidente por estados | `EstadoIncidente`, `IncidenteService.cambiarEstado`, `PATCH /api/incidentes/{id}/estado` | IMPLEMENTADO, PROBADO | `EstadoIncidenteTest` (3), `IncidentesIT.cambiosDeEstado...` |
| Trazabilidad (historial inmutable de acciones) | `AccionSeguimiento`, `acciones_seguimiento`, `GET .../acciones` | IMPLEMENTADO, PROBADO | `IncidentesIT.elHistorialDeAccionesNoSePuedeModificarNiEliminar` |
| Asignación de responsable | `IncidenteService.asignarResponsable`, `PUT .../responsable` | IMPLEMENTADO, PROBADO | `IncidentesIT.asignarResponsableValida...` |
| Aislamiento entre organizaciones | Organización desde el principal; 404 ajeno | IMPLEMENTADO, PROBADO | `IncidentesIT.incidenteInexistenteODeOtraOrganizacion...` |
| Auditoría de operaciones | `AuditoriaService.registrarAtomico` | IMPLEMENTADO, PROBADO | `IncidenteServiceTest` (verifica llamadas) |
| Evidencias privadas | No implementado | PENDIENTE | — |
| Severidad / evaluación de riesgo | No implementado en este módulo | PENDIENTE | — |

"PROBADO" significa que hay ejecución real citada en la sección 11. "VALIDADO" exige además la colección Postman ejecutada y el criterio académico confirmado; aún no se cumple.

---

## 3. Fundamentos necesarios

Conceptos nuevos que introduce este módulo, cada uno ligado a una clase concreta.

- **Máquina de estados.** Un incidente solo puede pasar de un estado a otros definidos. La regla vive en código (`EstadoIncidente.siguientes()`), no en la base: el `CHECK` de `incidentes.estado` solo valida que el texto sea uno de los cinco estados, no qué transición es legal.
- **Estado final.** `CERRADO` y `FALSO_POSITIVO` no admiten ediciones ni cambio de responsable (`EstadoIncidente.esFinal()`). Solo se puede reabrir (pasar a `EN_REVISION`).
- **Historial append-only.** Cada cambio escribe una fila nueva en `acciones_seguimiento`. Un trigger de PostgreSQL (`trg_proteger_acciones`, definido en `docs/IncideSec_Esquema_Completo_34_Tablas.sql`) impide `UPDATE` y `DELETE`. Las entidades marcan todas las columnas de historial como `updatable = false`.
- **Bloqueo pesimista.** `OrganizacionRepository.bloquear(org)` usa `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`). Dos altas simultáneas en la misma organización no pueden leer el mismo contador de código.
- **Bloqueo optimista.** La entidad `Incidente` tiene `@Version` (columna `version`). Si dos transacciones modifican la misma fila, la segunda falla y el manejador global responde 409 `CONFLICTO`.
- **Correlativo.** Código `INC-%06d` calculado como `contarTodos(org) + 1`. Cuenta también los eliminados lógicamente, para no reutilizar un código (la BD tiene `UNIQUE (organizacion_id, codigo)`).
- **Paginación.** `Pageable` de Spring Data; el servicio limita `tamano` a 100 (`IncidenteService.TAMANO_MAXIMO`).
- **Consultas nativas sobre tablas de otros módulos.** `IncidenteRepository.contarCategoria` y `contarActivo` usan SQL directo para comprobar que la categoría o el activo existen en la misma organización y no están eliminados (`deleted_at IS NULL`). Las entidades de esas tablas no están en este paquete.
- **Autorización por operación.** Cada endpoint exige un permiso distinto (`@PreAuthorize("hasAuthority('PERM_...')")`). Ver sección 9.

---

## 4. Arquitectura

### 4.1 Paquetes y responsabilidades

| Paquete (`incidentes/`) | Responsabilidad |
|---|---|
| `web/` | `IncidenteController`: recibe HTTP, aplica permiso, delega. Sin reglas de negocio. |
| `web/dto/` | `IncidenteDtos`: peticiones y respuestas como `record`. Nunca se expone una entidad. |
| `servicio/` | `IncidenteService`: reglas, transacciones, historial y auditoría. `EstadoIncidente`: máquina de estados. |
| `repositorio/` | `IncidenteRepository` y `AccionSeguimientoRepository` (Spring Data JPA). |
| `entidad/` | `Incidente` (tabla `incidentes`) y `AccionSeguimiento` (tabla `acciones_seguimiento`). |

Paquetes reutilizados del módulo de seguridad: `Permisos` (catálogo), `UsuarioAutenticado` (principal), `AuditoriaService`, `OrganizacionRepository`, `UsuarioRepository`, `ApiException`, `PaginaResponse`.

### 4.2 Diagrama de dependencias (PlantUML, solo dependencias presentes en constructores o llamadas)

```plantuml
@startuml
skinparam componentStyle rectangle

package "incidentes.web" {
  class IncidenteController
  class IncidenteDtos
}
package "incidentes.servicio" {
  class IncidenteService
  enum EstadoIncidente
}
package "incidentes.repositorio" {
  interface IncidenteRepository
  interface AccionSeguimientoRepository
}
package "incidentes.entidad" {
  class Incidente
  class AccionSeguimiento
}
package "seguridad" {
  class Permisos
  class UsuarioAutenticado
  class AuditoriaService
  interface OrganizacionRepository
  interface UsuarioRepository
  class SesionAutenticador
}

IncidenteController --> IncidenteService : constructor
IncidenteController ..> IncidenteDtos
IncidenteController ..> UsuarioAutenticado : @AuthenticationPrincipal

IncidenteService --> IncidenteRepository : constructor
IncidenteService --> AccionSeguimientoRepository : constructor
IncidenteService --> UsuarioRepository : constructor
IncidenteService --> OrganizacionRepository : constructor
IncidenteService --> AuditoriaService : constructor
IncidenteService ..> EstadoIncidente
IncidenteService ..> Permisos : INCIDENTES_LEER
IncidenteService ..> IncidenteDtos

IncidenteRepository ..> Incidente
AccionSeguimientoRepository ..> AccionSeguimiento

SesionAutenticador --> UsuarioRepository : carga permisos PERM_*
@enduml
```

Nota: los `@PreAuthorize` usan cadenas `'PERM_INCIDENTES_...'`, no una dependencia Java hacia `Permisos`. `Permisos.INCIDENTES_LEER` sí se usa en código (asignación de responsable).

---

## 5. Inventario de archivos

| Ruta (`backend/src/...`) | Clase | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Por qué es necesario |
|---|---|---|---|---|---|---|---|
| `main/.../incidentes/entidad/Incidente.java` | `Incidente` | Mapeo de `incidentes` | constructor público; getters; `setTitulo`, `setDescripcion`, `setCategoriaId`, `setActivoPrincipalId`, `setResponsableId`, `setEstado`, `setCerradoAt` | — | `IncidenteService`, `IncidenteRepository` | `incidentes` (R/W) | Estado persistido y bloqueo optimista (`@Version`) |
| `main/.../incidentes/entidad/AccionSeguimiento.java` | `AccionSeguimiento` | Mapeo de `acciones_seguimiento` | constructor de 7 argumentos; getters | — | `IncidenteService.historial` | `acciones_seguimiento` (W, append-only) | Historial de cada cambio |
| `main/.../incidentes/repositorio/IncidenteRepository.java` | `IncidenteRepository` | Consultas de incidentes y comprobaciones de categoría y activo | `findByIdAndOrganizacionIdAndDeletedAtIsNull`, `findByOrganizacionIdAndDeletedAtIsNullOrderByAbiertoAtDesc`, `findByOrganizacionIdAndEstadoAndDeletedAtIsNullOrderByAbiertoAtDesc`, `contarTodos`, `contarCategoria` (nativa), `contarActivo` (nativa) | `Incidente` | `IncidenteService` | `incidentes` (R), `categorias_incidente` (R), `activos` (R) | Toda consulta lleva `organizacion_id` |
| `main/.../incidentes/repositorio/AccionSeguimientoRepository.java` | `AccionSeguimientoRepository` | Consulta del historial paginado | `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc` (+ `save` heredado) | `AccionSeguimiento` | `IncidenteService` | `acciones_seguimiento` (R/W) | Lectura y escritura del historial |
| `main/.../incidentes/servicio/EstadoIncidente.java` | `EstadoIncidente` (enum) | Estados, transiciones, finales y parseo estricto | `siguientes()`, `puedePasarA(destino)`, `esFinal()`, `de(String)` | — | `IncidenteService` | — | Única fuente de la máquina de estados |
| `main/.../incidentes/servicio/IncidenteService.java` | `IncidenteService` | Reglas de negocio y transacciones | `crear`, `listar`, `obtener`, `actualizar`, `cambiarEstado`, `asignarResponsable`, `registrarAccion`, `listarAcciones`; privados `buscar`, `exigirAbierto`, `exigirCategoria`, `exigirActivo`, `historial`, `pagina`, `respuesta`, `accion` | Repositorios, `AuditoriaService`, `Permisos`, `EstadoIncidente`, DTOs | `IncidenteController` | `incidentes` (R/W), `acciones_seguimiento` (W), `eventos_auditoria` (W, vía auditoría), `usuarios` y `permisos` (R, vía `UsuarioRepository`), `organizaciones` (bloqueo) | Reglas, orden de validaciones, historial y auditoría en la misma transacción |
| `main/.../incidentes/web/IncidenteController.java` | `IncidenteController` | Endpoints `/api/incidentes` | `crear`, `listar`, `obtener`, `actualizar`, `cambiarEstado`, `asignar`, `registrarAccion`, `acciones` | `IncidenteService` | Spring MVC | — | Frontera HTTP con permisos por operación |
| `main/.../incidentes/web/dto/IncidenteDtos.java` | `IncidenteDtos` | DTO y validaciones de entrada (`@NotBlank`, `@Size`, `@Pattern`) | records `CrearIncidenteRequest`, `ActualizarIncidenteRequest`, `CambiarEstadoRequest`, `AsignarResponsableRequest`, `RegistrarAccionRequest`, `IncidenteResponse`, `IncidenteResumen`, `AccionResponse` | — | Controlador, servicio | — | Separa la API del modelo; rechaza U+0000 (PostgreSQL no lo admite) |
| `main/.../seguridad/Permisos.java` (**modificado**) | `Permisos` | Catálogo de permisos | 6 constantes `INCIDENTES_*`; `CATALOGO` pasa de `Map.of` a `Map.ofEntries` (13 entradas) | — | `BootstrapService` (asigna al rol ADMIN), `IncidenteService` | `permisos` (vía bootstrap) | Declarar los permisos nuevos |
| `test/.../incidentes/IncidentesIT.java` | `IncidentesIT` | Integración con MockMvc, PostgreSQL real (`Incidesec_test`) | 16 `@Test` (ver sección 11) | `IntegracionBase`, `Permisos`, `Rol` | Failsafe (`-Pintegracion`) | Escribe en `incidentes`, `acciones_seguimiento`, `eventos_auditoria` | Prueba la API completa, permisos y aislamiento |
| `test/.../incidentes/servicio/IncidenteServiceTest.java` | `IncidenteServiceTest` | Unitaria del servicio con repositorios simulados (Mockito) | 16 `@Test` | `IncidenteService` (dependencias con `mock`) | Surefire (`mvn test`) | — (sin BD) | Reglas de negocio aisladas |
| `test/.../incidentes/servicio/EstadoIncidenteTest.java` | `EstadoIncidenteTest` | Unitaria de la máquina de estados | `transicionesPermitidas`, `transicionesProhibidasYNingunEstadoPasaASiMismo`, `soloCerradoYFalsoPositivoSonFinalesYElParseoEsEstricto` | `EstadoIncidente` | Surefire | — | Garantiza la tabla de transiciones |
| `backend/postman/IncideSec.postman_collection.json` (**modificado**) | — | Carpetas `8b` y `8c` (27 peticiones) | — | — | Postman | — | Escenarios de API para demostración (no ejecutados, ver §12) |

Por archivo de prueba, el número `16` / `3` es la cuenta de `@Test` contada en el código.

---

## 6. Modelo de datos

Referencia: `docs/IncideSec_Esquema_Completo_34_Tablas.sql` (no se copia aquí). **No hay cambios de esquema ni migraciones** en este módulo.

**`incidentes` (R/W).** Columnas mapeadas: `id`, `organizacion_id`, `codigo`, `titulo`, `descripcion`, `categoria_id`, `activo_principal_id`, `responsable_id`, `creado_por`, `estado`, `abierto_at`, `cerrado_at`, `version`, `deleted_at`. `updated_at` lo mantiene el trigger `trg_incidentes_updated` y no se mapea. `deleted_by` y `motivo_eliminacion` existen en la tabla y no se mapean (no hay borrado en la aplicación).
- `CHECK` de `estado`: `NUEVO`, `EN_REVISION`, `EN_TRATAMIENTO`, `CERRADO`, `FALSO_POSITIVO`.
- `CHECK cerrado_at >= abierto_at`.
- `UNIQUE (organizacion_id, codigo)` y `UNIQUE (organizacion_id, id)`.
- FK compuestas `(organizacion_id, categoria_id)` → `categorias_incidente`, `(organizacion_id, activo_principal_id)` → `activos`, `(organizacion_id, responsable_id)` y `(organizacion_id, creado_por)` → `usuarios`. Las impone PostgreSQL; la aplicación las comprueba antes para responder 404 en lugar de un error de BD.

**`acciones_seguimiento` (W, append-only).** Columnas: `id`, `organizacion_id`, `incidente_id`, `actor_id`, `accion` (≤ 80), `detalle`, `estado_anterior`, `estado_nuevo`, `creada_at`. Trigger `trg_proteger_acciones` impide `UPDATE` y `DELETE`. No tiene `deleted_at`.

**`categorias_incidente` y `activos` (R).** Solo se consulta si existen en la organización y no están eliminados (`deleted_at IS NULL`). No se modifican.

**`usuarios` y `permisos` (R).** Para validar el responsable (`findByIdAndOrganizacionIdAndDeletedAtIsNull`, `permisosDe`).

**`eventos_auditoria` (W).** Vía `AuditoriaService.registrarAtomico`.

**Eliminación lógica.** `incidentes.deleted_at` se filtra en todas las consultas de lectura. No existe operación de borrado en la API.

---

## 7. API

Prefijo `/api/incidentes`. Todas exigen sesión autenticada y el permiso indicado. Respuestas de error con cuerpo `{ "codigo", "mensaje", "timestamp", "correlacion" }` (`web/ApiError.java`).

| Método y ruta | Permiso (`PERM_`) | Controlador → Servicio → Repositorio | Tablas | Respuestas |
|---|---|---|---|---|
| `POST /api/incidentes` | `INCIDENTES_CREAR` | `crear` → `crear` → `IncidenteRepository.saveAndFlush`, `contarTodos`, `contarCategoria`, `contarActivo`; `OrganizacionRepository.bloquear` | `incidentes` W, `acciones_seguimiento` W, `eventos_auditoria` W | 201; 400 `VALIDACION_FALLIDA`; 404 `NO_ENCONTRADO` (categoría/activo); 403 |
| `GET /api/incidentes?estado&pagina&tamano` | `INCIDENTES_LEER` | `listar` → `listar` → `findBy...AbiertoAtDesc` | `incidentes` R | 200 (`PaginaResponse<IncidenteResumen>`); 400 `FILTRO_INVALIDO` |
| `GET /api/incidentes/{id}` | `INCIDENTES_LEER` | `obtener` → `obtener` → `findByIdAndOrganizacionIdAndDeletedAtIsNull` | `incidentes` R | 200; 400 `SOLICITUD_INVALIDA` (id no UUID); 404 `NO_ENCONTRADO` |
| `PATCH /api/incidentes/{id}` | `INCIDENTES_EDITAR` | `actualizar` → `actualizar` → `saveAndFlush` | `incidentes` W, `acciones_seguimiento` W, `eventos_auditoria` W | 200; 400 `SOLICITUD_INVALIDA`; 404; 409 `INCIDENTE_CERRADO`, `CONFLICTO` |
| `PATCH /api/incidentes/{id}/estado` | `INCIDENTES_CAMBIAR_ESTADO` | `cambiarEstado` → `cambiarEstado` → `saveAndFlush` | `incidentes` W, `acciones_seguimiento` W, `eventos_auditoria` W | 200; 400 `ESTADO_INVALIDO`, `SOLICITUD_INVALIDA` (sin motivo al cerrar); 404; 409 `TRANSICION_INVALIDA`, `CONFLICTO` |
| `PUT /api/incidentes/{id}/responsable` | `INCIDENTES_ASIGNAR` | `asignar` → `asignarResponsable` → `UsuarioRepository` | `incidentes` W, `acciones_seguimiento` W, `eventos_auditoria` W, `usuarios` R, `permisos` R | 200; 400 `VALIDACION_FALLIDA`; 404 `NO_ENCONTRADO` (incidente o usuario); 409 `INCIDENTE_CERRADO`, `RESPONSABLE_SIN_ACCESO` |
| `POST /api/incidentes/{id}/acciones` | `INCIDENTES_SEGUIMIENTO` | `registrarAccion` → `registrarAccion` → `acciones.save` | `acciones_seguimiento` W, `eventos_auditoria` W | 201; 400 `TIPO_RESERVADO`, `VALIDACION_FALLIDA`; 404 |
| `GET /api/incidentes/{id}/acciones?pagina&tamano` | `INCIDENTES_LEER` | `acciones` → `listarAcciones` → `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc` | `acciones_seguimiento` R | 200 (`PaginaResponse<AccionResponse>`); 404 |

Transversales: sin sesión → 401; sesión sin el permiso → 403 `ACCESO_DENEGADO`; `pagina` o `tamano` fuera de rango → 400 `FILTRO_INVALIDO`; conflicto de versión → 409 `CONFLICTO`.

---

## 8. Flujos extremo a extremo

### 8.1 Registrar un incidente (`POST /api/incidentes`)
1. `IncidenteController.crear` valida `@PreAuthorize('PERM_INCIDENTES_CREAR')` y el cuerpo (`CrearIncidenteRequest`: título ≤ 250, descripción ≤ 10000, sin U+0000).
2. `IncidenteService.crear` (transacción `@Transactional`): `exigirCategoria` y `exigirActivo` (consultas nativas; 404 si no existen en la organización).
3. `organizaciones.bloquear(org)`: fila de la organización bloqueada hasta el fin de la transacción.
4. Código: `contarTodos(org) + 1` → `INC-%06d`.
5. `incidentes.saveAndFlush(new Incidente(...))`: estado `NUEVO`.
6. `historial(...)`: fila `CREACION` en `acciones_seguimiento` con `estado_nuevo = NUEVO`.
7. `auditoria.registrarAtomico(..., "INCIDENTE_CREADO", ...)`.
8. `respuesta(i)` → 201 con `IncidenteResponse`.
Si cualquier paso falla, la transacción se revierte (incluidos el historial y la auditoría).

### 8.2 Listar y consultar
`listar`: `pagina(...)` valida rangos; si `estado` viene, `EstadoIncidente.de` valida (400 `FILTRO_INVALIDO` si no existe); luego consulta por organización, excluyendo eliminados, ordenada por `abierto_at` descendente. Devuelve `IncidenteResumen` (sin descripción). `obtener` devuelve `IncidenteResponse` completo.

### 8.3 Actualizar campos (`PATCH /api/incidentes/{id}`)
1. Valida que venga al menos un campo y que título y descripción no estén vacíos (400 `SOLICITUD_INVALIDA`).
2. `buscar` (404 si es ajeno o inexistente), `exigirAbierto` (409 `INCIDENTE_CERRADO`), `exigirCategoria`, `exigirActivo`.
3. Compara campo por campo; si no hay cambios reales, **no escribe** historial ni auditoría.
4. Si hay cambios: `saveAndFlush`, fila `ACTUALIZACION` con la lista de cambios en `detalle`, y `INCIDENTE_ACTUALIZADO` con motivo `CAMPOS:n`.
Estado y responsable no se editan aquí (`ActualizarIncidenteRequest` no los tiene).

### 8.4 Cambiar estado (`PATCH /api/incidentes/{id}/estado`)

```plantuml
@startuml
actor Cliente
participant "IncidenteController" as C
participant "IncidenteService" as S
participant "EstadoIncidente" as E
participant "IncidenteRepository" as IR
participant "AccionSeguimientoRepository" as AR
participant "AuditoriaService" as A
database "PostgreSQL" as BD

Cliente -> C : PATCH /api/incidentes/{id}/estado\n{estado, detalle}
C -> C : @PreAuthorize PERM_INCIDENTES_CAMBIAR_ESTADO
C -> S : cambiarEstado(actor, id, estado, detalle)
S -> IR : findByIdAndOrganizacionIdAndDeletedAtIsNull(id, org)
IR -> BD : SELECT ... WHERE id=? AND organizacion_id=? AND deleted_at IS NULL
alt incidente ajeno o inexistente
  S --> C : ApiException 404 NO_ENCONTRADO
else encontrado
  S -> E : de(estado)
  alt estado desconocido
    S --> C : 400 ESTADO_INVALIDO
  else
    S -> E : origen.puedePasarA(destino)
    alt transicion no permitida
      S --> C : 409 TRANSICION_INVALIDA
    else destino final sin motivo
      S --> C : 400 SOLICITUD_INVALIDA
    else permitido
      S -> IR : saveAndFlush(i) (fija cerrado_at o lo limpia)
      IR -> BD : UPDATE incidentes ... WHERE version=?
      S -> AR : save(AccionSeguimiento CAMBIO_ESTADO, anterior, nuevo)
      AR -> BD : INSERT acciones_seguimiento
      S -> A : registrarAtomico(org, actor, INCIDENTE_ESTADO_CAMBIADO, "DE:X,A:Y")
      A -> BD : INSERT eventos_auditoria
      S --> C : IncidenteResponse
      C --> Cliente : 200
    end
  end
end
@enduml
```

Reglas: `NUEVO → EN_REVISION | FALSO_POSITIVO`; `EN_REVISION → EN_TRATAMIENTO | FALSO_POSITIVO`; `EN_TRATAMIENTO → CERRADO | EN_REVISION`; `CERRADO` y `FALSO_POSITIVO` solo `→ EN_REVISION`. Al pasar a un estado final, `cerrado_at = now()` y el motivo es obligatorio; al reabrir, `cerrado_at` vuelve a `null`. El `detalle` (si viene) se guarda en el historial; la auditoría solo registra `DE:...,A:...` (sin texto libre).

### 8.5 Asignar responsable (`PUT /api/incidentes/{id}/responsable`)
1. `buscar` (404), `exigirAbierto` (409).
2. `usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(responsableId, org)` y `estaVigente()`; si no, 404 `NO_ENCONTRADO` ("Usuario no encontrado.").
3. `usuarios.permisosDe(org, responsableId)` debe contener `INCIDENTES_LEER`; si no, 409 `RESPONSABLE_SIN_ACCESO`. **Asignar no concede permisos.**
4. Si es el mismo responsable, responde 200 sin escribir. Si cambia: `historial` `ASIGNACION` (`responsable: anterior -> nuevo`) y `INCIDENTE_ASIGNADO`.

### 8.6 Registrar acción de seguimiento y consultar historial
1. `registrarAccion`: `buscar` (404). `tipo` por defecto `SEGUIMIENTO`. Si el tipo está en `TIPOS_RESERVADOS` (`CREACION`, `ACTUALIZACION`, `CAMBIO_ESTADO`, `ASIGNACION`, y desde el hito de evidencias `EVIDENCIA_REGISTRADA`, `EVIDENCIA_ESTADO`) → 400 `TIPO_RESERVADO`. Ver `GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §8.
2. Fila en `acciones_seguimiento` con el `detalle` (≤ 4000) y `INCIDENTE_ACCION_REGISTRADA` en auditoría. **No se comprueba si el incidente está cerrado** (ver §14).
3. `listarAcciones`: `buscar` y consulta paginada por organización e incidente, de la más reciente a la más antigua.

---

## 9. Seguridad

**Autenticación.** La sesión es opaca, va en cookie HttpOnly, y se revalida en cada petición (módulo de seguridad, `seguridad/seguridad/SesionAutenticador`). El principal `UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre)` llega al controlador con `@AuthenticationPrincipal`.

**Autorización por operación.** Seis permisos separados, cada uno en su endpoint:

| Permiso | Operación |
|---|---|
| `PERM_INCIDENTES_LEER` | listar, detalle, historial |
| `PERM_INCIDENTES_CREAR` | registrar |
| `PERM_INCIDENTES_EDITAR` | título, descripción, categoría, activo |
| `PERM_INCIDENTES_CAMBIAR_ESTADO` | cambio de estado |
| `PERM_INCIDENTES_ASIGNAR` | responsable |
| `PERM_INCIDENTES_SEGUIMIENTO` | acciones de seguimiento |

Los permisos se cargan por petición (`SesionAutenticador` llama a `usuarios.permisosDe`), así que un cambio de permisos surte efecto de inmediato (verificado por `IncidentesIT.cambiarPermisosDelRolSurteEfectoInmediatoEnIncidentes`).

**Aislamiento por organización.**
- La organización sale siempre del principal, nunca del cliente.
- Todas las consultas de `IncidenteRepository` llevan `organizacion_id`.
- Un incidente de otra organización o inexistente responde 404 `NO_ENCONTRADO`, sin revelar cuál de los dos casos es.
- Nota: el permiso se evalúa antes que el aislamiento. Un usuario sin `INCIDENTES_LEER` recibe 403 aunque el incidente sea ajeno.
- Las FK compuestas de la BD impiden mezclar organizaciones también en escritura.

**Validación de entradas.** Bean Validation en los DTO: longitudes máximas, `@Pattern` para estado (`[A-Z_]{3,30}`) y tipo de acción (`[A-Z][A-Z_]{2,39}`), y rechazo de U+0000. Errores de validación: 400 `VALIDACION_FALLIDA` con los nombres de los campos, nunca sus valores.

**DTO separados de entidades.** Las respuestas son `IncidenteResponse`, `IncidenteResumen` y `AccionResponse`.

**Auditoría.** Eventos: `INCIDENTE_CREADO`, `INCIDENTE_ACTUALIZADO`, `INCIDENTE_ESTADO_CAMBIADO`, `INCIDENTE_ASIGNADO`, `INCIDENTE_ACCION_REGISTRADA`. Se escriben con `registrarAtomico` en la misma transacción que el cambio: si la auditoría falla, el cambio se revierte. El motivo se limita a literales y números (`AuditoriaService.json` rechaza cualquier otro carácter).

**Secretos y errores.** Ningún secreto nuevo. Errores no controlados → 500 `ERROR_INTERNO` sin traza en la respuesta (`GlobalExceptionHandler`).

**Evidencias privadas.** No aplica todavía (evidencias pendientes).

---

## 10. Configuración

- No se modificó ningún `application*.properties` (verificado en `git status`).
- No hay variables de entorno nuevas.
- Permisos nuevos: aparecen en la base solo al ejecutar el bootstrap (`BootstrapService`, paso 2) y se asignan al rol ADMIN en el paso 3. Ver §13 (precondición).
- Valores por defecto de paginación: `pagina=0`, `tamano=20`; máximo `tamano=100`.

---

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `IncidenteServiceTest` | Unitaria (Mockito) | Reglas del servicio: correlativo, historial, auditoría, 404 ajeno, transiciones, cierre y reapertura, edición bloqueada, asignación, tipos reservados, paginación | 16 | 2026-11-08 | No guardado en `docs/pruebas/` (ver §14) |
| `EstadoIncidenteTest` | Unitaria | Tabla de transiciones, finales, parseo estricto | 3 | 2026-11-08 | Idem |
| `IncidentesIT` | Integración (MockMvc + PostgreSQL `Incidesec_test`) | API completa: 401, validación, correlativo por organización, aislamiento, cambios de estado, responsable, historial inmutable, permisos por operación, efecto inmediato de permisos, regresión de autenticación | 16 | 2026-11-08 | Idem |

**Totales de la ejecución del 2026-11-08:**
- `mvn -B -ntp test` → **136** ejecutadas, 0 fallos, 0 errores, 0 omitidas (antes del módulo: 117; +19 = 16 + 3).
- `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test` → **106** ejecutadas, 0 fallos, 0 errores, 0 omitidas (antes: 90; +16 de `IncidentesIT`).

**Comandos para reproducir** (desde `backend/`):
```powershell
mvn -B -ntp test                       # unitarias, sin base de datos
# integración: primero definir INCIDESEC_TEST_DB_URL/USER/PASSWORD (ver docs/pruebas/GUIA_POSTMAN_WINDOWS.md §1; ya no hay clave JWT)
mvn -B -ntp verify -Pintegracion       # solo Incidesec_test
```
Nunca contra `incidesec_dev`.

**Qué NO se probó:**
- La colección Postman de incidentes (no ejecutada).
- HTTP real (servidor arrancado) para este módulo.
- Concurrencia real del correlativo y del bloqueo optimista con varios hilos (no hay prueba de carrera).
- Evidencias, severidad y eliminación lógica (no implementados).
- Usabilidad (no hay frontend).

---

## 12. Postman

Colección `backend/postman/IncideSec.postman_collection.json`: **81 peticiones en 11 carpetas** (54 previas + 27 nuevas).

| Carpeta | Peticiones | Contenido | Token |
|---|---|---|---|
| `8b. Incidentes - flujo principal ...` | 17 | Alta, errores 400, listados, detalle, edición, cambios de estado (incluido 409 y 400), responsable, acciones, tipo reservado, cierre con y sin motivo, edición de cerrado (409), historial | `accessToken` (admin A) |
| `8c. Incidentes - permisos y aislamiento organizacional` | 10 | 403 sin permiso (listar, crear, cambiar estado); B no ve incidentes de A (listado sin datos ajenos y 5 respuestas 404 para consulta, edición, estado, responsable y acciones); incidente inexistente (404) | `accessTokenSinPermisos`, `accessTokenB`, `accessToken` |

Variables nuevas de colección (se rellenan con `pm.collectionVariables.set` en la creación): `incidenteId`, `incidenteCodigo`.

**Precondición (bloqueante).** Los administradores ya creados en `Incidesec_test` no tienen permisos `INCIDENTES_*`. Hasta repetir el bootstrap idempotente (`.\scripts\iniciar-laboratorio.ps1 -Bootstrap`, que asigna el catálogo completo al rol ADMIN), las peticiones de `8b` y `8c` que requieren permiso darán **403**. Esa operación **requiere autorización explícita** y **no se ejecutó**.

**Estado:** no ejecutada. Sin evidencias en `docs/pruebas/2026-11-08/postman/`.

---

## 13. Operación y laboratorio

1. Variables de la ventana de PowerShell (ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §1).
2. Re-bootstrap (pendiente de autorización): `.\scripts\iniciar-laboratorio.ps1 -Bootstrap`. Es idempotente: crea o reutiliza las organizaciones A y B; añade los permisos nuevos al rol ADMIN existente; no toca usuarios existentes salvo recuperar el rol si la organización quedó sin administradores activos.
3. Arranque normal: `.\scripts\iniciar-laboratorio.ps1`.
4. Probar desde Postman en orden (ver guía).
5. Datos de laboratorio: no se borran (la auditoría es append-only y las FK son `RESTRICT`).

---

## 14. Limitaciones, riesgos y pendientes

- **Acciones sobre incidentes cerrados.** `registrarAccion` no llama a `exigirAbierto`: se puede añadir seguimiento a un incidente `CERRADO`, mientras que edición y asignación sí se bloquean. Es una decisión inconsistente que debe confirmarse (POR VERIFICAR con el responsable del diseño).
- **Correlativo.** Se calcula con `count + 1` dentro de un bloqueo de organización. Es correcto mientras todas las altas pasen por ese bloqueo. Sin prueba de concurrencia.
- **Bloqueo optimista.** Un conflicto se devuelve como 409 `CONFLICTO` genérico; el cliente debe recargar y reintentar.
- **Permiso antes que aislamiento.** Un usuario sin `INCIDENTES_LEER` obtiene 403, no 404, aunque el incidente sea ajeno. Es una decisión de diseño que conviene explicar en la defensa.
- **Sin severidad, sin evidencias, sin borrado lógico.** Pendientes (ver §1).
- **Mensaje de categoría.** `ApiException.noEncontrado("Categoria")` produce "Categoria no encontrado.", con género incorrecto. Es cosmético.
- **Historial de tipos libres.** Los tipos de acción definidos por el usuario (p. ej. `CONTENCION`) no tienen catálogo; solo se bloquean los reservados.
- **Postman y HTTP real sin ejecutar.** Hasta ejecutarlos, la afirmación "validado" no aplica.
- **Re-bootstrap pendiente.** Sin él, los ADMIN existentes no pueden usar el módulo.
- **Requisitos académicos no verificados** (ver §2).

---

## 15. Defensa académica

1. **¿Por qué una máquina de estados en código y no en la BD?** El `CHECK` valida valores, no transiciones. La regla vive en `EstadoIncidente` y se prueba unitariamente (3 pruebas) y por API.
2. **¿Cómo se garantiza que el historial no se altera?** Trigger `trg_proteger_acciones` en PostgreSQL más `updatable = false` en la entidad. Dos capas independientes.
3. **¿Por qué el código es `INC-000001` y no un autoincremental?** Es legible para el cliente y correlativo por organización. Se obtiene con un bloqueo de la fila de la organización y se cuentan también los eliminados para no reutilizar códigos.
4. **¿Qué pasa si dos usuarios cambian el mismo incidente a la vez?** El `@Version` detecta la segunda escritura y responde 409 `CONFLICTO`.
5. **¿Puede un usuario ver el incidente de otra empresa?** No: la organización sale de la sesión; las consultas filtran por ella; el resultado es 404.
6. **¿Por qué seis permisos y no uno?** Para que un usuario pueda, por ejemplo, registrar seguimiento sin poder cerrar incidentes. Mínimo privilegio.
7. **¿Asignar un responsable le da acceso?** No. El responsable debe tener `INCIDENTES_LEER` por sus propios permisos; si no, 409 `RESPONSABLE_SIN_ACCESO`.
8. **¿Por qué no se puede crear una acción de tipo `CAMBIO_ESTADO`?** Esos tipos los escribe solo el sistema, para que el historial no sea falsificable (400 `TIPO_RESERVADO`).
9. **¿Qué queda en la auditoría?** Acción, actor, entidad, identificador y un motivo literal (p. ej. `DE:NUEVO,A:EN_REVISION`), sin texto libre.
10. **¿Por qué `registrar` y `registrarAtomico` en auditoría?** `registrarAtomico` participa en la transacción del cambio: si falla la auditoría, se revierte el cambio.
11. **¿Por qué los DTO y no las entidades?** Para no exponer columnas internas (`version`, `deleted_at`) ni permitir asignaciones masivas.
12. **¿Qué se probó y qué no?** Se probó con 136 pruebas unitarias y 106 de integración contra `Incidesec_test`. No se probó la colección Postman ni HTTP real del módulo; ambos quedan declarados pendientes.

---

## 16. Checklist de cierre del módulo

- [x] Guía completa en `docs/arquitectura/` (esta)
- [x] Pruebas unitarias e integración ejecutadas el 2026-11-08 (136 y 106; 0 fallos)
- [ ] Reportes de esas ejecuciones guardados en `docs/pruebas/2026-11-08/` (POR VERIFICAR)
- [ ] Colección Postman ejecutada y evidencias en `docs/pruebas/<fecha>/postman/` (pendiente; requiere re-bootstrap autorizado)
- [x] Sin secretos en archivos de este módulo
- [x] Esquema respetado (sin columnas ni relaciones inventadas; sin migraciones)
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado con decisiones nuevas (D25-D30)
- [ ] Código del módulo commiteado (pendiente)
