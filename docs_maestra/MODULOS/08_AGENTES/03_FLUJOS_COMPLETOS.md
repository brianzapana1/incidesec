# 08_AGENTES — Flujos completos

> **Único documento de flujos del módulo.** Todas las llamadas se verificaron contra el código de `main` en `b4b71e8` el 2026-11-25.
> - Los DTO aparecen como **datos transportados**, nunca como ejecutores.
> - La validación `@Valid` la ejecuta Spring MVC; la autorización `@PreAuthorize`, el proxy de seguridad por métodos de Spring.
> - Las transacciones las abre el proxy de `@Transactional` alrededor de cada método público de `AgenteService`.
>
> Estado: **IMPLEMENTADO**, con pruebas automatizadas existentes (`ARCHIVOS/07_PRUEBAS.md`), **no ejecutadas en esta tarea**. **No VALIDADO** con HTTP real.

## 0. Tipos de comunicación

| Marca | Significado |
|---|---|
| [HTTP] | Petición REST del navegador (`peticion` de `frontend/src/shared/api/http.ts`) con la cookie de sesión HttpOnly y, en `POST` y `PUT`, la cabecera `X-XSRF-TOKEN` |
| [JAVA] | Llamada a un método dentro del monolito |
| [SQL] | Sentencia contra PostgreSQL por `JdbcTemplate` |
| [TRIGGER] | Función PL/pgSQL que PostgreSQL ejecuta sola en la misma sentencia |

## 1. Recorrido común de una petición (antes del controlador)

```mermaid
sequenceDiagram
  participant B as Navegador (agentesApi via shared/api/http.ts)
  participant F as Cadena de filtros (SesionCookieFilter)
  participant MVC as DispatcherServlet
  participant P as Proxy de @PreAuthorize
  participant C as AgenteController
  participant T as Proxy de @Transactional
  participant S as AgenteService
  B->>F: [HTTP] cookie de sesión + X-XSRF-TOKEN (si no es GET)
  F->>F: CSRF y sesión opaca validada en la BD (401 sin sesión)
  F->>MVC: petición autenticada con UsuarioAutenticado y autoridades PERM_*
  MVC->>MVC: convierte {id} y los @RequestParam a UUID/Integer (400 SOLICITUD_INVALIDA si no se puede)
  MVC->>MVC: deserializa el JSON y ejecuta @Valid (400 VALIDACION_FALLIDA, solo nombres de campo)
  MVC->>P: invoca el handler
  P->>P: hasAuthority('PERM_AGENTES_…') (403 ACCESO_DENEGADO)
  P->>C: método del controlador con @AuthenticationPrincipal actor
  C->>T: [JAVA] servicio.<operación>(actor, …)
  T->>S: abre la transacción (readOnly en listar/obtener)
  S->>S: exigirDisponible(): 503 AGENTES_NO_DISPONIBLE si to_regclass es NULL
```

Detalle de la cadena en `../01_SEGURIDAD/03_FLUJOS_COMPLETOS.md`. **POR_VERIFICAR:** el orden exacto entre la validación `@Valid` (`400`) y `@PreAuthorize` (`403`). La prueba `AgentesIT.sinSesionDa401YCadaOperacionExigeSuPermiso` envía cuerpos **válidos** (o `{"passwordActual":"x"}`) y espera `403`, así que no lo distingue; el nombre de una petición Postman afirma «la comprobacion de permiso precede a la reautenticacion», que es otra cosa (la reautenticación ocurre dentro del servicio).

## A-01. Listar agentes (`GET /api/integraciones/agentes-wazuh`)

```mermaid
sequenceDiagram
  participant UI as AgentesPage → useAgentes(estado) → agentesApi.listar
  participant C as AgenteController.listar
  participant S as AgenteService.listar
  participant R as AgenteRepositorio
  participant DB as PostgreSQL
  UI->>C: [HTTP] GET ?estado=APROBADO&tamano=100
  C->>S: [JAVA] listar(actor, "APROBADO", null, null, 100)
  S->>R: [JAVA] disponible()
  R->>DB: [SQL] SELECT to_regclass('public.agentes_wazuh') IS NOT NULL
  S->>S: normaliza estado (trim, mayúsculas); valida contra Set.of(4 estados); pag 0..1000; tam 1..100
  alt filtro inválido
    S-->>C: ApiException 400 FILTRO_INVALIDO
  end
  S->>R: [JAVA] listar(org, est, fuenteId, pag, tam)
  R->>DB: [SQL] SELECT … FROM agentes_wazuh WHERE organizacion_id = ? [AND estado_vinculacion = ?] [AND fuente_id = ?] ORDER BY created_at DESC, id LIMIT ? OFFSET ?
  S->>R: [JAVA] contar(org, est, fuenteId)
  R->>DB: [SQL] SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ? [...]
  S-->>C: PaginaResponse(contenido, pag, tam, total)
  C-->>UI: 200 JSON
```

| Paso | Origen → destino | Datos | Motivo | Respuesta | Después | Errores |
|---|---|---|---|---|---|---|
| 1 | `agentesApi.listar(estado?)` → `AgenteController.listar` | `estado`, `tamano=100` | Mostrar la lista | — | — | `401`, `403` |
| 2 | `AgenteService.listar` → `AgenteRepositorio.disponible` | — | Saber si V5 existe | `boolean` | Si `false`, `503` | `503 AGENTES_NO_DISPONIBLE` |
| 3 | Validación en el servicio | `estado`, `pagina`, `tamano` | Rechazar valores fuera de rango antes de tocar SQL | — | — | `400 FILTRO_INVALIDO` |
| 4 | `listar` y `contar` del repositorio | `org` de la sesión y filtros | Página y total | `List<AgenteResponse>`, `long` | Se arma `PaginaResponse` | — |

**Resultado final:** `200` con solo agentes de la organización de la sesión. Prueba: `AgentesIT.aislamientoEntreOrganizaciones…` (B ve `contenido` vacío).

## A-02. Consultar un agente (`GET /api/integraciones/agentes-wazuh/{id}`)

```mermaid
sequenceDiagram
  participant C as AgenteController.obtener
  participant S as AgenteService.obtener
  participant R as AgenteRepositorio.porId
  participant DB as PostgreSQL
  C->>S: [JAVA] obtener(actor, id)
  S->>S: exigirDisponible()
  S->>R: [JAVA] porId(actor.organizacionId(), id)
  R->>DB: [SQL] SELECT … WHERE organizacion_id = ? AND id = ?
  alt sin fila (no existe o es de otra organización)
    S-->>C: ApiException.noEncontrado("Agente") → 404 NO_ENCONTRADO
  else
    S-->>C: AgenteResponse → 200
  end
```

Sin consumidor en el frontend (H-AGE-09); sí en Postman («Consultar agente por id (200)»).

## A-03. Solicitar la vinculación (`POST /api/integraciones/agentes-wazuh`)

```mermaid
sequenceDiagram
  participant UI as AgentesPage.enviarSolicitud → agentesApi.solicitar
  participant C as AgenteController.solicitar
  participant S as AgenteService.solicitar
  participant FR as FuenteRepositorio (integraciones)
  participant R as AgenteRepositorio
  participant A as AuditoriaService (seguridad)
  participant DB as PostgreSQL
  UI->>C: [HTTP] POST {fuenteId, nombreEquipo, wazuhAgentId?}
  C->>C: @Valid SolicitarRequest (400 VALIDACION_FALLIDA)
  C->>S: [JAVA] solicitar(actor, req)
  S->>S: exigirDisponible()
  S->>FR: [JAVA] porId(org, fuenteId)
  alt sin fuente de la organización
    S-->>C: 404 NO_ENCONTRADO ("Fuente")
  end
  S->>S: fuente.tipo() == "WAZUH"? si no 400 FUENTE_NO_WAZUH
  opt activoId != null
    S->>R: [JAVA] existeActivo(org, activoId) (404 "Activo" si false)
  end
  S->>S: agenteId = wazuhAgentId en blanco ? null : trim()
  opt agenteId != null
    S->>S: exigirAsignado(actor, fuente.id(), null, agenteId) (ver A-04 bis)
  end
  S->>R: [JAVA] insertar(org, fuenteId, activoId, agenteId, nombreEquipo.strip(), usuarioId)
  R->>DB: [SQL] INSERT INTO agentes_wazuh (...) VALUES (...) RETURNING id
  DB->>DB: [TRIGGER] trg_validar_agente_wazuh: la fuente debe ser WAZUH
  alt índice único ux_agentes_wazuh_vigente
    R-->>S: DuplicateKeyException → 409 AGENTE_DUPLICADO
  end
  S->>A: [JAVA] registrarDetalle(org, usuario, "AGENTE_SOLICITADO", "agente_wazuh", id, {fuenteId})
  S->>R: [JAVA] porId(org, id)
  S-->>C: AgenteResponse (SOLICITADO, DESCONOCIDO)
  C-->>UI: 201 Created
  UI->>UI: useAccionAgente.onSuccess → invalidateQueries(['agentes']) → se relee la lista
```

**Resultado final:** una fila `SOLICITADO` con `estado_conexion = 'DESCONOCIDO'` (valores por defecto de la tabla) y un evento `AGENTE_SOLICITADO`. Si el `INSERT` falla, la transacción se revierte y **no** queda evento de éxito (`AgenteServiceTest.duplicadoVigenteDa409`).

## A-04. Aprobar (`POST /api/integraciones/agentes-wazuh/{id}/aprobar`)

```mermaid
sequenceDiagram
  participant UI as AgentesPage.confirmar → agentesApi.aprobar
  participant C as AgenteController.aprobar
  participant S as AgenteService.aprobar
  participant PA as PoliticaAutenticacionService (seguridad)
  participant R as AgenteRepositorio
  participant A as AuditoriaService
  participant DB as PostgreSQL
  UI->>C: [HTTP] POST {passwordActual, wazuhAgentId?}
  C->>C: @Valid AprobarRequest
  C->>S: [JAVA] aprobar(actor, id, passwordActual, wazuhAgentId)
  S->>S: exigirDisponible()
  S->>PA: [JAVA] reautenticar(actor, passwordActual, "APROBAR_AGENTE_WAZUH")
  alt contraseña incorrecta
    PA-->>S: 403 REAUTENTICACION_REQUERIDA (auditado REAUTENTICACION_FALLIDA en transacción propia)
  else demasiados intentos
    PA-->>S: 429 DEMASIADOS_INTENTOS + Retry-After
  end
  S->>R: [JAVA] bloquear(org, id)
  R->>DB: [SQL] SELECT … WHERE organizacion_id = ? AND id = ? FOR UPDATE
  S->>S: estado == SOLICITADO? si no 409 ESTADO_INVALIDO
  S->>S: agenteId = wazuhAgentId no vacío ? trim() : el de la solicitud; null → 409 AGENTE_SIN_ID
  S->>S: exigirAsignado(actor, fuenteId, id, agenteId)
  S->>R: [JAVA] aprobar(org, id, agenteId, usuarioId)
  R->>DB: [SQL] UPDATE agentes_wazuh SET estado_vinculacion='APROBADO', wazuh_agent_id=?, aprobado_por=?, aprobado_at=now(), version=version+1 WHERE organizacion_id=? AND id=?
  DB->>DB: [TRIGGER] trg_proteger_agente_wazuh (transición SOLICITADO→APROBADO válida), CHECK de APROBADO, trg_agentes_wazuh_updated
  alt índice único (otro vigente con ese id en la fuente)
    R-->>S: DuplicateKeyException → 409 AGENTE_DUPLICADO
  end
  S->>A: [JAVA] registrarDetalle(..., "AGENTE_APROBADO", ..., {fuenteId, wazuhAgentId})
  S->>R: [JAVA] porId(org, id)
  S-->>C: AgenteResponse (APROBADO) → 200
```

### A-04 bis. `exigirAsignado` (A1: el agente debe estar asignado a la organización)

```mermaid
sequenceDiagram
  participant S as AgenteService.exigirAsignado
  participant FR as FuenteRepositorio
  participant AW as AsignacionesWazuh (estático)
  participant R as AgenteRepositorio
  participant VW as VinculacionWazuh
  participant A as AuditoriaService
  participant DB as PostgreSQL
  S->>FR: [JAVA] porId(org, fuenteId) (404 "Fuente")
  S->>AW: [JAVA] instancia(f.endpointPublico()) → "host:puerto" o null
  alt sin endpoint (null)
    S-->>S: return (se permite; el sondeo no importará nada, H-AGE-07)
  end
  S->>R: [JAVA] bloquearIdentidad(inst, agenteId)
  R->>DB: [SQL] SELECT pg_advisory_xact_lock(hashtextextended('agente-wazuh:inst#agente', 0))
  S->>FR: [JAVA] bloquearInstancia(inst)
  FR->>DB: [SQL] SELECT pg_advisory_xact_lock(hashtextextended('instancia-wazuh:inst', 0))
  S->>R: [JAVA] endpointsVigentes(org, agenteId, agenteRegistro)
  R->>DB: [SQL] SELECT f.endpoint_publico FROM agentes_wazuh a JOIN fuentes_integracion f … estado IN (SOLICITADO, APROBADO) AND a.id <> ?
  S->>S: duplicado = algún endpoint normaliza a la misma instancia
  S->>VW: [JAVA] autorizado(org, f, agenteId)
  alt no autorizado o duplicado
    S->>A: [JAVA] registrar(org, usuario, "AGENTE_NO_ASIGNADO_RECHAZADO", "agente_wazuh", agenteRegistro, "DUPLICADO_EN_INSTANCIA" | "SIN_ASIGNACION") (REQUIRES_NEW)
    S-->>S: throw 409 AGENTE_NO_ASIGNADO (mensaje genérico)
  end
```

- Los dos *advisory locks* son **de transacción** (`pg_advisory_xact_lock`): se liberan solos con el `COMMIT` o el `ROLLBACK`.
- El orden de toma es siempre identidad → instancia. Los otros dos usuarios de `bloquearInstancia` (`VerificacionWazuhService`, línea 78, y `PlataformaWazuhService`, línea 53) **no** toman el bloqueo de identidad, y `AgenteService` no bloquea la fila de `fuentes_integracion` (usa `porId`, sin `FOR UPDATE`). Con `grep` no se encontró, por tanto, un orden inverso entre estos bloqueos. Un *deadlock* entre otros recursos no se analizó (PostgreSQL lo detectaría y abortaría una de las transacciones).
- Prueba: `MultiempresaWazuhIT.aprobacionesSimultaneasDeLaMismaIdentidadSoloDejanUnaVigente` (bloque 07): dos aprobaciones a la vez en dos fuentes de la misma instancia → una `APROBADO`, otra `AGENTE_NO_ASIGNADO`.

## A-05. Rechazar (`POST /api/integraciones/agentes-wazuh/{id}/rechazar`)

```mermaid
sequenceDiagram
  participant C as AgenteController.rechazar
  participant S as AgenteService.rechazar
  participant R as AgenteRepositorio
  participant A as AuditoriaService
  participant DB as PostgreSQL
  C->>C: @Valid RechazarRequest (motivo @NotBlank, ≤ 1000, sin controles)
  C->>S: [JAVA] rechazar(actor, id, motivo)
  S->>S: exigirDisponible()
  S->>R: [JAVA] bloquear(org, id) (FOR UPDATE; 404 si no)
  S->>S: estado == SOLICITADO? si no 409 ESTADO_INVALIDO
  S->>R: [JAVA] rechazar(org, id, usuarioId, motivo.strip())
  R->>DB: [SQL] UPDATE … SET estado_vinculacion='RECHAZADO', revocado_por=?, revocado_at=now(), motivo_revocacion=?, version=version+1
  S->>A: [JAVA] registrarDetalle(..., "AGENTE_RECHAZADO", ..., {motivo})
  S-->>C: AgenteResponse (RECHAZADO) → 200
```

**Sin reautenticación** (H-AGE-05). El rechazo reutiliza las columnas `revocado_*` (comentario de V5, línea 24).

## A-06. Revocar (`POST /api/integraciones/agentes-wazuh/{id}/revocar`)

```mermaid
sequenceDiagram
  participant C as AgenteController.revocar
  participant S as AgenteService.revocar
  participant PA as PoliticaAutenticacionService
  participant R as AgenteRepositorio
  participant A as AuditoriaService
  participant DB as PostgreSQL
  C->>S: [JAVA] revocar(actor, id, passwordActual, motivo)
  S->>S: exigirDisponible()
  S->>PA: [JAVA] reautenticar(actor, passwordActual, "REVOCAR_AGENTE_WAZUH") (403 / 429)
  S->>R: [JAVA] bloquear(org, id) (404)
  S->>S: estado == APROBADO? si no 409 ESTADO_INVALIDO
  S->>R: [JAVA] revocar(org, id, usuarioId, motivo.strip())
  R->>DB: [SQL] UPDATE … SET estado_vinculacion='REVOCADO', revocado_por=?, revocado_at=now(), motivo_revocacion=?, version=version+1
  DB->>DB: [TRIGGER] APROBADO→REVOCADO válida; aprobado_por y aprobado_at no cambian
  S->>A: [JAVA] registrarDetalle(..., "AGENTE_REVOCADO", ..., {motivo})
  S-->>C: AgenteResponse (REVOCADO) → 200
```

**Después:** el siguiente sondeo de `WazuhPullService` ya no incluye el agente en `aprobados` (la lista se lee al empezar cada sondeo, así que una revocación concurrente rige desde el sondeo siguiente; comentario de `WazuhPullService.guardar`, líneas 426–429). Prueba: `MultiempresaWazuhIT.unAgenteRevocadoDejaDeImportarse…` (bloque 07).

## A-07. Asociar o desasociar un activo (`PUT /api/integraciones/agentes-wazuh/{id}/activo`)

```mermaid
sequenceDiagram
  participant C as AgenteController.activo
  participant S as AgenteService.fijarActivo
  participant R as AgenteRepositorio
  participant A as AuditoriaService
  participant DB as PostgreSQL
  C->>S: [JAVA] fijarActivo(actor, id, req.activoId())  (sin @Valid: el record no tiene restricciones)
  S->>S: exigirDisponible()
  S->>R: [JAVA] bloquear(org, id) (404)
  S->>S: RECHAZADO o REVOCADO → 409 ESTADO_INVALIDO
  opt activoId != null
    S->>R: [JAVA] existeActivo(org, activoId) (404 "Activo")
  end
  S->>R: [JAVA] fijarActivo(org, id, activoId)
  R->>DB: [SQL] UPDATE agentes_wazuh SET activo_id = ?, version = version + 1 WHERE organizacion_id = ? AND id = ?
  DB->>DB: FK (organizacion_id, activo_id) → activos
  S->>A: [JAVA] registrarDetalle(..., "AGENTE_ACTIVO_ASOCIADO", ..., {activoId | "ninguno"})
  S-->>C: AgenteResponse → 200
```

`activoId = null` desasocia. Sin consumidor en el frontend (H-AGE-09).

## A-08. Consumo por el sondeo Wazuh (`integraciones`, sin HTTP del usuario)

```mermaid
sequenceDiagram
  participant WP as WazuhPullService (integraciones)
  participant R as AgenteRepositorio
  participant VW as VinculacionWazuh
  participant WM as Wazuh Manager API
  participant DB as PostgreSQL
  WP->>R: [JAVA] listar(org, "APROBADO", f.id(), pag, 500) en bucle (aprobados)
  R->>DB: [SQL] SELECT … WHERE organizacion_id=? AND estado_vinculacion=? AND fuente_id=? … LIMIT 500 OFFSET ?
  WP->>VW: [JAVA] autorizados(org, f, ids) → retainAll (A1 en el sondeo)
  WP->>WM: [HTTPS] GET /agents?select=id,status,lastKeepAlive&agents_list=…
  loop por agente devuelto y aprobado
    WP->>R: [JAVA] registrarConexion(org, id, estado, visto o null)
    R->>DB: [SQL] UPDATE agentes_wazuh SET estado_conexion = ?, ultima_conexion_at = ? WHERE organizacion_id = ? AND id = ?
  end
```

Detalle del sondeo en `../07_INTEGRACIONES/03_FLUJOS_COMPLETOS.md` y `ARCHIVOS/08_WAZUH_PULL.md`. `registrarConexion` **no** incrementa `version` ni cambia `estado_vinculacion`.

## A-09. Despliegue sin V5 (cualquier endpoint)

```mermaid
sequenceDiagram
  participant C as AgenteController
  participant S as AgenteService
  participant R as AgenteRepositorio.disponible
  participant DB as PostgreSQL
  C->>S: [JAVA] cualquier operación
  S->>R: [JAVA] disponible()
  R->>DB: [SQL] SELECT to_regclass('public.agentes_wazuh') IS NOT NULL → false
  S-->>C: ApiException 503 AGENTES_NO_DISPONIBLE (antes de reautenticar o tocar la tabla)
```

Prueba: `AgenteServiceTest.sinLaTablaV5TodaOperacionDa503NuncaUnExitoSimulado` (verifica que no se llama a `insertar` ni a `reautenticar`).

## Tabla de respuestas del módulo

| Código | HTTP | Lo lanza | Cuándo |
|---|---:|---|---|
| `AGENTES_NO_DISPONIBLE` | 503 | `AgenteService.exigirDisponible` | Tabla ausente |
| `FILTRO_INVALIDO` | 400 | `AgenteService.listar` | Estado desconocido, página fuera de 0..1000 o tamaño fuera de 1..100 |
| `FUENTE_NO_WAZUH` | 400 | `AgenteService.solicitar` | Fuente de otro tipo |
| `NO_ENCONTRADO` | 404 | `ApiException.noEncontrado` en el servicio | Fuente, activo o agente inexistente o de otra organización |
| `AGENTE_NO_ASIGNADO` | 409 | `AgenteService.exigirAsignado` | Sin asignación del operador o identidad vigente en otra fuente de la misma instancia |
| `AGENTE_DUPLICADO` | 409 | `solicitar` y `aprobar` al capturar `DuplicateKeyException` | Índice único parcial |
| `ESTADO_INVALIDO` | 409 | `aprobar`, `rechazar`, `revocar` y `fijarActivo` | Transición no permitida |
| `AGENTE_SIN_ID` | 409 | `aprobar` | Ni la solicitud ni la aprobación traen id técnico |
| `REAUTENTICACION_REQUERIDA` | 403 | `PoliticaAutenticacionService.reautenticar` | Contraseña incorrecta |
| `DEMASIADOS_INTENTOS` | 429 | Ídem | Límite de reautenticación superado |
| `VALIDACION_FALLIDA` | 400 | `GlobalExceptionHandler.handleMethodArgumentNotValid` | `@Valid` |
| `CONFLICTO` | 409 | `GlobalExceptionHandler.conflicto` | Otra `DataIntegrityViolationException` (por ejemplo un `CHECK`; H-AGE-06) |
| `ERROR_INTERNO` | 500 | `GlobalExceptionHandler.inesperado` | Excepción no prevista (POR_VERIFICAR para un `RAISE EXCEPTION` de trigger: H-AGE-11) |

## Cierre para la defensa

**Explicación oral (~1 minuto).** «Todos los flujos empiezan igual: Spring Security valida la sesión y el permiso, Spring MVC valida el cuerpo, y el servicio abre una transacción y comprueba que la tabla exista. Para cambiar el estado, el servicio bloquea la fila con `SELECT … FOR UPDATE`, comprueba el estado, escribe con un `UPDATE` que siempre filtra por organización y audita. Aprobar y revocar piden la contraseña; aprobar además pasa por A1, que toma dos bloqueos consultivos de PostgreSQL para que dos aprobaciones simultáneas de la misma identidad no ganen ambas. El sondeo de Wazuh, en otro módulo, lee los aprobados y escribe el estado de conexión.»

**Preguntas difíciles.**
1. *¿Qué evita que dos administradores aprueben la misma solicitud a la vez?* `bloquear` (`FOR UPDATE`): el segundo espera, después ve `APROBADO` y recibe `409 ESTADO_INVALIDO`. Prueba: `AgentesIT.aprobacionesConcurrentesDelMismoAgenteSoloUnaTieneExito` (1 éxito y 3 conflictos con 4 hilos).
2. *¿Y si aprueban el mismo agente en dos fuentes distintas de la misma instancia?* Son filas distintas, así que `FOR UPDATE` no basta; lo serializa `bloquearIdentidad` y lo detecta `endpointsVigentes` → `AGENTE_NO_ASIGNADO` con motivo `DUPLICADO_EN_INSTANCIA`.
3. *¿Por qué el rechazo de A1 se audita aunque la operación falle?* Porque usa `AuditoriaService.registrar`, que abre una transacción nueva (`REQUIRES_NEW`): el `ROLLBACK` de la operación no borra el evento.
4. *¿Por qué se reautentica antes de mirar el estado?* Así está el código (líneas 122 y 153, antes de `bloquear`); lo fija `AgenteServiceTest.rechazarSoloUnaSolicitudPendiente…` (2 llamadas a `reautenticar`). Efecto: un intento sobre un estado inválido también consume un intento del limitador, y la contraseña se comprueba antes de revelar el estado.

**Errores conceptuales a evitar.**
- Decir que el `@Version` de JPA protege la concurrencia: aquí no hay JPA; protege `FOR UPDATE` y los *advisory locks*.
- Decir que el `INSERT` lo valida solo Java: también el trigger `trg_validar_agente_wazuh` y las FK compuestas.
- Decir que la revocación corta la importación en curso: rige desde el sondeo siguiente.
