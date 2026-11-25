# 08_AGENTES — `AgenteService`

> Código: `backend/src/main/java/com/incidesec/backend/agentes/servicio/AgenteService.java` (177 líneas). Verificado el 2026-11-25 en `b4b71e8` y con `javap -p`.
>
> Plantilla A–J como en `01_REPOSITORIO.md`. Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.agentes.servicio`.
- **Por qué esa carpeta:** la lógica transaccional va en `servicio`; el controlador no decide nada.
- **Responsabilidad:** aplicar las reglas del ciclo de vida, la regla A1 (solo agentes asignados por el operador), la reautenticación, la auditoría y la respuesta `503` sin V5.
- **Quién lo llama:** `AgenteController` (los 7 métodos públicos), `AgenteServiceTest` (directo, con *mocks*), `MultiempresaWazuhIT` y `VerificacionWazuhIT` (directo, con el *bean* real, en el bloque 07).
- **Controles de seguridad:**
  - la organización sale **siempre** de `actor.organizacionId()`;
  - un recurso ajeno es `404`, nunca `403`;
  - aprobar y revocar exigen la contraseña actual;
  - el error de A1 es genérico («Ese agente no está asignado a su organización…»): no revela si el agente existe ni a quién pertenece;
  - todo cambio queda auditado con el usuario responsable.

### 0.2 Imports, anotación, constantes y campos (líneas 1–38)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `java.util.Map` | Detalle de auditoría (`Map.of(...)`) |
| 4 | `java.util.UUID` | Identificadores |
| 6 | `org.springframework.dao.DuplicateKeyException` | Excepción de Spring para una violación de **unicidad** (SQLSTATE 23505 en PostgreSQL) |
| 7 | `HttpStatus` | Estados de `ApiException` |
| 8 | `@Service` | *Bean* de servicio |
| 9 | `@Transactional` | **Transacción declarativa**: el proxy de Spring abre la transacción antes del método y confirma o revierte al salir |
| 11–13 | `AgenteRepositorio`, `AgenteResponse`, `SolicitarRequest` | Repositorio y DTO propios |
| 14 | `integraciones.repositorio.FuenteRepositorio` | Fuentes (H-03) |
| 15 | `seguridad.seguridad.UsuarioAutenticado` | Principal de la sesión |
| 16 | `seguridad.servicio.AuditoriaService` | Auditoría |
| 17 | `seguridad.servicio.PoliticaAutenticacionService` | Reautenticación |
| 18 | `seguridad.web.ApiException` | Error de negocio con estado HTTP y código |
| 19 | `seguridad.web.dto.Dtos.PaginaResponse` | Página |
| 21–27 | Javadoc | Identidad confiable `(fuente, id técnico)` con vinculación `APROBADO`; un solo administrador puede aprobar (sin doble control obligatorio); `503` sin V5; ciclo `SOLICITADO → APROBADO | RECHAZADO; APROBADO → REVOCADO`. Dice «V5, propuesta» (H-AGE-03) |
| 31 | `static final int TAMANO_MAXIMO = 100` | Visibilidad de paquete: tope de `tamano` en `listar` |
| 32 | `private static final String ENTIDAD = "agente_wazuh"` | Valor de la columna `entidad` de `eventos_auditoria` |
| 34–38 | 5 campos `final` | `repo`, `fuentes`, `auditoria`, `politicas` y `vinculacion` (este último con nombre calificado `com.incidesec.backend.integraciones.servicio.VinculacionWazuh`) |

**Métodos sintéticos** (`javap -p`), explicados dentro de su método:
- `lambda$exigirAsignado$0` (`() -> ApiException.noEncontrado("Fuente")`) y `lambda$exigirAsignado$1` (predicado `e -> inst.equals(AsignacionesWazuh.instancia(e))`), en §2;
- `lambda$obtener$2` (§5), `lambda$solicitar$3` (§6), `lambda$aprobar$4` (§7), `lambda$rechazar$5` (§8), `lambda$revocar$6` (§9) y `lambda$fijarActivo$7` (§10): cada una es un **proveedor** `() -> ApiException.noEncontrado(...)` para `Optional.orElseThrow`. La de `solicitar` es la de la fuente; el `orElseThrow()` sin argumento del final de cada método no genera lambda.

## 1. `public AgenteService(AgenteRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria, PoliticaAutenticacionService politicas, VinculacionWazuh vinculacion)` (líneas 40–47)

- **A.** Constructor público con 5 parámetros.
- **B.** Inyección por constructor. El orden de asignación (primero `vinculacion`) no tiene efecto.
- **E.** Spring, al crear el *bean*. `VinculacionWazuh` no es `@Component`: es un `@Bean` de `WazuhPullConfig.vinculacionWazuh` (línea 60). `AgenteServiceTest` lo construye a mano con `new VinculacionWazuh(fuentes, new AsignacionesWazuh(""))` (sin asignaciones).
- **H.** Facilita las pruebas unitarias: se pasan *mocks* sin contexto de Spring.
- **C, D, F, G, I y J.** Trivial.

## 2. `private void exigirAsignado(UsuarioAutenticado actor, UUID fuenteId, UUID agenteRegistro, String agenteId)` (líneas 56–71)

- **A.** Privado; sin retorno; lanza `ApiException`.
- **B.** **Regla A1** (Javadoc, líneas 49–55): solo se solicita (con id) o aprueba un agente que el **operador** asignó a esta organización en la instancia Wazuh de la fuente, o de una instancia `DEDICADA` verificada; y una misma identidad (instancia + agente) no queda vigente en dos fuentes.
- **C.** `actor`; `fuenteId`; `agenteRegistro` (`null` al solicitar, el id del registro al aprobar); `agenteId` (no nulo, ya recortado).
- **D. Paso a paso:**
  1. `org = actor.organizacionId()`.
  2. `fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"))` → `404` si la fuente no es de la organización o está borrada (`deleted_at IS NULL` en `FuenteRepositorio.porId`).
  3. `inst = AsignacionesWazuh.instancia(f.endpointPublico())`: `host:puerto` en minúsculas, sin punto final, puerto `443` por defecto; `null` si no hay endpoint o no es una URI válida.
  4. **Condicional `if (inst == null) return;`**: sin endpoint no hay instancia que comprobar; **se permite** registrar o aprobar, y el sondeo no importará nada hasta que la asignación coincida (la comprobación definitiva está en `WazuhPullService`) (H-AGE-07).
  5. `repo.bloquearIdentidad(inst, agenteId)`: *advisory lock* de la identidad.
  6. `fuentes.bloquearInstancia(inst)`: *advisory lock* de la instancia; una verificación concurrente de la misma instancia (que podría volverla `CONFLICTO`) espera o se espera (comentario «auditoría M-5»).
  7. `duplicado = repo.endpointsVigentes(org, agenteId, agenteRegistro).stream().anyMatch(e -> inst.equals(AsignacionesWazuh.instancia(e)))`: ¿hay otra vinculación vigente del mismo id en una fuente de **la misma instancia**?
  8. **Condicional `if (!vinculacion.autorizado(org, f, agenteId) || duplicado)`**:
     - `autorizado` es `true` si el operador asignó `instancia#agente` a `org` (`AsignacionesWazuh.asignado`) **o** si la instancia está en estado `DEDICADA_VERIFICADA`;
     - si falla cualquiera de los dos: `auditoria.registrar(org, usuario, "AGENTE_NO_ASIGNADO_RECHAZADO", "agente_wazuh", agenteRegistro, duplicado ? "DUPLICADO_EN_INSTANCIA" : "SIN_ASIGNACION")`, en **transacción propia** (`REQUIRES_NEW`), de modo que el evento sobrevive al `ROLLBACK`;
     - después `throw new ApiException(409, "AGENTE_NO_ASIGNADO", "…Solicite la asignacion al operador de la plataforma.")`.
- **E.** Llamado por `solicitar` (línea 107, `agenteRegistro = null`) y `aprobar` (línea 128). Llama a `FuenteRepositorio.porId` y `bloquearInstancia`, `AsignacionesWazuh.instancia` (estático), `AgenteRepositorio.bloquearIdentidad` y `endpointsVigentes`, `VinculacionWazuh.autorizado` y `AuditoriaService.registrar`.
- **F.** Sin retorno si se permite; `404` o `409` si no. Efecto: dos bloqueos consultivos tomados hasta el fin de la transacción y, si se rechaza, un evento de auditoría ya confirmado.
- **G.** Con el *bean* real y `incidesec.integraciones.wazuh.asignaciones` vacío, aprobar `001` en una fuente con endpoint da `409 AGENTE_NO_ASIGNADO` (`MultiempresaWazuhIT`, última aserción del primer caso). Al solicitar, `agenteRegistro` es `null`, así que el evento se guarda con `entidad_id = NULL` (la columna `eventos_auditoria.entidad_id UUID` admite `NULL` en V1, línea 357; la prueba que cuenta el evento usa el caso de aprobación, con id).
- **H.** Poseer una credencial de un Wazuh **compartido** permite ver todos sus agentes: la propiedad no se demuestra con acceso, la decide el operador (`VinculacionWazuh`, Javadoc líneas 25–27).
- **I.** `MultiempresaWazuhIT.cadaOrganizacionSoloIncorporaSuAgenteYNingunaSeApropiaDelAjeno`, `dosInstalacionesWazuhPuedenRepetirElIdDeAgenteSinConfundirse` y `aprobacionesSimultaneasDeLaMismaIdentidadSoloDejanUnaVigente`; `VerificacionWazuhIT` (líneas 218–274). Las unitarias de este módulo usan una fuente **sin** endpoint, así que solo cubren la rama del paso 4.
- **J.** «¿Por qué el mensaje es igual para "no asignado" y "duplicado"?» Para no revelar si el agente está registrado en otra fuente; el motivo real queda solo en la auditoría.

## 3. `private void exigirDisponible()` (líneas 73–77)

- **A.** Privado; sin retorno.
- **B.** Cortar cualquier operación si V5 no está aplicada.
- **D.** **Condicional** `if (!repo.disponible())` → `throw new ApiException(503, "AGENTES_NO_DISPONIBLE", "La gestion de agentes Wazuh no esta disponible en este despliegue.")`.
- **E.** Primera línea de los 7 métodos públicos. Llama a `AgenteRepositorio.disponible`.
- **F.** `503`. Como va **antes** de `reautenticar`, sin V5 no se gasta un intento de contraseña.
- **H.** «Nunca un éxito simulado» (Javadoc de la clase, línea 25).
- **I.** `AgenteServiceTest.sinLaTablaV5TodaOperacionDa503NuncaUnExitoSimulado`.
- **J.** «¿Por qué 503 y no 404?» El recurso no falta: falta una capacidad del despliegue; 503 comunica «no disponible aquí».
- **C y G.** Sin entradas.

## 4. `@Transactional(readOnly = true) public PaginaResponse<AgenteResponse> listar(UsuarioAutenticado actor, String estado, UUID fuenteId, Integer pagina, Integer tamano)` (líneas 79–91)

- **A.** Público, transacción de solo lectura.
- **B.** Lista paginada y filtrada.
- **C.** `estado`, `fuenteId`, `pagina`, `tamano`, todos opcionales (`Integer`, no `int`, para admitir `null`).
- **D.**
  1. `exigirDisponible()`.
  2. `est = estado == null || estado.isBlank() ? null : estado.trim().toUpperCase(Locale.ROOT)`: vacío = sin filtro; `Locale.ROOT` evita sorpresas de mayúsculas dependientes del idioma (la «i» turca).
  3. **Condicional:** si `est` no está en `Set.of("SOLICITADO", "APROBADO", "RECHAZADO", "REVOCADO")` → `400 FILTRO_INVALIDO "Estado no valido."`.
  4. `pag = pagina == null ? 0 : pagina`; `tam = tamano == null ? 20 : tamano`.
  5. **Condicional:** `pag < 0 || pag > 1000 || tam < 1 || tam > TAMANO_MAXIMO` → `400 FILTRO_INVALIDO "Pagina o tamano fuera de rango."`.
  6. `new PaginaResponse<>(repo.listar(org, est, fuenteId, pag, tam), pag, tam, repo.contar(org, est, fuenteId))`.
- **E.** `AgenteController.listar`. Llama a `disponible`, `listar` y `contar` del repositorio.
- **F.** `PaginaResponse` `{contenido, pagina, tamano, total}`.
- **G.** `?estado= aprobado ` → `APROBADO`; `?tamano=1000` → `400`.
- **H.** `readOnly = true` comunica la intención y permite a Spring y al *driver* optimizar (POR_VERIFICAR el efecto concreto con `JdbcTemplate`; con JPA desactiva el *flush*). `fuenteId` no se valida contra la organización, pero el `WHERE organizacion_id` hace que una fuente ajena dé simplemente una lista vacía.
- **I.** `AgenteServiceTest.filtrosInvalidosDan400` (`"XX"`, `-1` y `101`); `AgentesIT.rechazarUnaSolicitudPendienteYValidarEntradas` (`?estado=INVENTADO` y `?tamano=1000`).
- **J.** «¿Por qué validar el estado si el SQL usa parámetros?» No es por inyección: es para responder `400` claro en vez de una lista vacía silenciosa.

## 5. `@Transactional(readOnly = true) public AgenteResponse obtener(UsuarioAutenticado actor, UUID id)` (líneas 93–97)

- **A.** Público, solo lectura.
- **D.** `exigirDisponible()`; `repo.porId(actor.organizacionId(), id).orElseThrow(() -> ApiException.noEncontrado("Agente"))` (lambda `lambda$obtener$2`).
- **E.** `AgenteController.obtener`.
- **F.** `AgenteResponse` o `404 NO_ENCONTRADO "Agente no encontrado."`.
- **I.** `AgenteServiceTest.unAgenteTerminalNoSeModificaYLaOrganizacionSaleSiempreDeLaSesion` (prepara un agente en **otra** organización y verifica `404` y que nunca se consultó con esa organización); `AgentesIT.sinSesionDa401…` (`404` con permiso e id desconocido).
- **J.** «¿Cómo sé que no hay fuga entre organizaciones?» El único `org` que llega al repositorio es el de la sesión.
- **B, C, G y H.** Ver A-02 en `../03_FLUJOS_COMPLETOS.md`.

## 6. `@Transactional public AgenteResponse solicitar(UsuarioAutenticado actor, SolicitarRequest req)` (líneas 99–116)

- **A.** Público, transaccional (lectura y escritura).
- **B.** Registrar una solicitud de vinculación.
- **C.** `req` ya validado por `@Valid` (`fuenteId` no nulo, `nombreEquipo` no vacío ≤ 200 sin caracteres de control, `wazuhAgentId` ≤ 100 con `[A-Za-z0-9._-]*`, `activoId` opcional).
- **D.**
  1. `exigirDisponible()`.
  2. `fuente = fuentes.porId(org, req.fuenteId()).orElseThrow(() -> noEncontrado("Fuente"))` (lambda `lambda$solicitar$3`).
  3. **Condicional:** `!"WAZUH".equals(fuente.tipo())` → `400 FUENTE_NO_WAZUH`. Comparación con la constante a la izquierda: no falla si `tipo()` fuera `null`.
  4. **Condicional:** `req.activoId() != null && !repo.existeActivo(org, req.activoId())` → `404 "Activo"`.
  5. `agenteId = wazuhAgentId == null || isBlank() ? null : trim()`: un id en blanco equivale a «todavía no inscrito».
  6. **Condicional:** si `agenteId != null` → `exigirAsignado(actor, fuente.id(), null, agenteId)`.
  7. **try/catch:** `id = repo.insertar(org, fuente.id(), req.activoId(), agenteId, req.nombreEquipo().strip(), actor.usuarioId())`; si lanza `DuplicateKeyException` → `409 AGENTE_DUPLICADO`.
  8. `auditoria.registrarDetalle(org, usuario, "AGENTE_SOLICITADO", ENTIDAD, id, Map.of("fuenteId", fuente.id().toString()))`: participa en **la misma** transacción.
  9. `return repo.porId(org, id).orElseThrow()`: se relee lo escrito.
- **E.** `AgenteController.solicitar`; tests de los bloques 08 y 07.
- **F.** `AgenteResponse` en `SOLICITADO`; `201` lo pone el controlador. Errores: `404`, `400`, `409` (dos códigos), `503` y, en casos raros, `409 CONFLICTO` (H-AGE-06).
- **G.** `{"fuenteId":"…","nombreEquipo":" pc ","wazuhAgentId":"  "}` → `insertar(..., null, "pc", ...)` (`AgenteServiceTest.solicitarRegistraSolicitudPendienteSinIdTecnicoYAudita`).
- **H.** Se usa `fuente.id()` (el leído de la base) y no `req.fuenteId()`: tras el paso 2 son iguales, pero así el valor escrito siempre es uno verificado.
- **I.** `AgenteServiceTest.solicitarExigeFuenteWazuhDeLaOrganizacionYActivoPropio`, `solicitarRegistraSolicitudPendiente…`, `duplicadoVigenteDa409`; `AgentesIT.laFuenteDebeSerWazuhYUnAgenteVigenteNoSeDuplica`; `MultiempresaWazuhIT` (A1 al solicitar).
- **J.** «Si la auditoría falla, ¿queda la solicitud?» No: `registrarDetalle` participa en la transacción; su fallo revierte el `INSERT`.

## 7. `@Transactional public AgenteResponse aprobar(UsuarioAutenticado actor, UUID id, String passwordActual, String wazuhAgentId)` (líneas 118–136)

- **A.** Público, transaccional.
- **B.** Aprobar una solicitud pendiente. **Un solo administrador basta** (Javadoc, línea 118); no hay doble control obligatorio.
- **C.** `id` de la ruta, contraseña y, opcionalmente, el id técnico.
- **D.**
  1. `exigirDisponible()`.
  2. `politicas.reautenticar(actor, passwordActual, "APROBAR_AGENTE_WAZUH")`: compara con BCrypt (`encoder.matches`) la contraseña del usuario vigente; si falla audita `REAUTENTICACION_FALLIDA` en transacción propia y lanza `403 REAUTENTICACION_REQUERIDA`; si supera el límite, `429 DEMASIADOS_INTENTOS`. Va **antes** del bloqueo y de mirar el estado.
  3. `a = repo.bloquear(org, id).orElseThrow(() -> noEncontrado("Agente"))` (lambda `lambda$aprobar$4`).
  4. **Condicional:** `!"SOLICITADO".equals(a.estadoVinculacion())` → `409 ESTADO_INVALIDO "Solo se aprueba una solicitud pendiente."`.
  5. `agenteId = wazuhAgentId no vacío ? wazuhAgentId.trim() : a.wazuhAgentId()`: el id indicado ahora **prevalece** sobre el de la solicitud.
  6. **Condicional:** `agenteId == null` → `409 AGENTE_SIN_ID`.
  7. `exigirAsignado(actor, a.fuenteId(), id, agenteId)`.
  8. **try/catch** `repo.aprobar(org, id, agenteId, actor.usuarioId())`; `DuplicateKeyException` → `409 AGENTE_DUPLICADO`.
  9. `registrarDetalle(..., "AGENTE_APROBADO", ..., Map.of("fuenteId", …, "wazuhAgentId", agenteId))`.
  10. `repo.porId(org, id).orElseThrow()`.
- **E.** `AgenteController.aprobar`; `MultiempresaWazuhIT` y `VerificacionWazuhIT` (directo).
- **F.** `AgenteResponse` en `APROBADO`. La contraseña **no** se guarda ni se audita (`AgentesIT.cicloCompleto…` busca la contraseña en `eventos_auditoria.antes/despues` y espera 0 filas).
- **G.** Solicitud con `"007"` y aprobación sin id → se aprueba con `"007"` y `aprobado_por = solicitado_por` (`AgenteServiceTest.unSoloAdministradorPuedeSolicitarYAprobarSinDobleControlPeroQuedaAuditadoConResponsable`).
- **H.** La reautenticación limita el daño de una sesión robada; el `FOR UPDATE` serializa aprobaciones concurrentes.
- **I.** `AgenteServiceTest.aprobarExigeReautenticacionEstadoPendienteEIdTecnico` (4 escenarios en orden: contraseña mala sin llegar a `bloquear`, `404`, `ESTADO_INVALIDO`, `AGENTE_SIN_ID`, y `aprobar` nunca llamado); `AgentesIT.cicloCompleto…` y `aprobacionesConcurrentes…`.
- **J.** «¿No es un riesgo que una sola persona solicite y apruebe?» Es una decisión explícita: el doble control queda como política futura; a cambio, la aprobación exige contraseña y queda auditada con responsable.

## 8. `@Transactional public AgenteResponse rechazar(UsuarioAutenticado actor, UUID id, String motivo)` (líneas 138–148)

- **A.** Público, transaccional.
- **D.**
  1. `exigirDisponible()`;
  2. `a = repo.bloquear(org, id).orElseThrow(...)` (lambda `lambda$rechazar$5`);
  3. **Condicional:** `!"SOLICITADO".equals(...)` → `409 ESTADO_INVALIDO "Solo se rechaza una solicitud pendiente."`;
  4. `m = motivo.strip()` (`motivo` no es `null`: `@NotBlank` en el DTO);
  5. `repo.rechazar(org, id, usuario, m)`;
  6. `registrarDetalle(..., "AGENTE_RECHAZADO", ..., Map.of("motivo", m))`;
  7. `repo.porId(...).orElseThrow()`.
- **E.** `AgenteController.rechazar`.
- **F.** `AgenteResponse` en `RECHAZADO`. Sin reautenticación (H-AGE-05).
- **H.** El motivo va como **valor JSON** serializado por Jackson dentro de `registrarDetalle`: no hay inyección en el JSON de auditoría; `registrarDetalle` rechaza valores de más de 1000 caracteres, igual que el `@Size(max = 1000)` del DTO.
- **I.** `AgenteServiceTest.rechazarSoloUnaSolicitudPendienteYRevocarSoloUnaAprobada…` (rechazar un `APROBADO` → `409`); `AgentesIT.rechazarUnaSolicitudPendienteYValidarEntradas` (`motivo: ""` → `400`, éxito, auditoría y `409` al aprobar después).
- **J.** «¿Por qué rechazar no pide contraseña y aprobar sí?» Rechazar no concede nada: deja al agente fuera. Aprobar abre una vía de entrada de datos a la organización.
- **B, C y G.** Ver A-05.

## 9. `@Transactional public AgenteResponse revocar(UsuarioAutenticado actor, UUID id, String passwordActual, String motivo)` (líneas 150–161)

- **A.** Público, transaccional.
- **D.**
  1. `exigirDisponible()`;
  2. `politicas.reautenticar(actor, passwordActual, "REVOCAR_AGENTE_WAZUH")`;
  3. `a = repo.bloquear(...)` (lambda `lambda$revocar$6`);
  4. **Condicional:** `!"APROBADO".equals(...)` → `409 ESTADO_INVALIDO "Solo se revoca una vinculacion aprobada."`;
  5. `m = motivo.strip()`; `repo.revocar(org, id, usuario, m)`;
  6. `registrarDetalle(..., "AGENTE_REVOCADO", ..., Map.of("motivo", m))`;
  7. `repo.porId(...).orElseThrow()`.
- **E.** `AgenteController.revocar`.
- **F.** `AgenteResponse` en `REVOCADO`.
- **H.** Revocar exige contraseña aunque **quite** acceso: evita que una sesión robada corte la monitorización de un equipo legítimo (interpretación; el código no lo justifica: POR_VERIFICAR la motivación).
- **I.** `AgenteServiceTest.rechazarSoloUnaSolicitudPendienteYRevocarSoloUnaAprobadaConReautenticacion` (revocar un `SOLICITADO` → `409`; éxito con motivo recortado; `reautenticar` llamado **2** veces, porque también se ejecuta en el intento rechazado); `AgentesIT.cicloCompleto…` (contraseña mala → `403`, éxito, segunda revocación → `409`).
- **J.** «Tras revocar, ¿puedo reactivarlo?» No; se crea una solicitud nueva (el trigger impide `REVOCADO → APROBADO`).
- **B, C y G.** Ver A-06.

## 10. `@Transactional public AgenteResponse fijarActivo(UsuarioAutenticado actor, UUID id, UUID activoId)` (líneas 163–176)

- **A.** Público, transaccional.
- **B.** Asociar (o desasociar con `null`) un activo del inventario; no cambia la identidad del agente.
- **D.**
  1. `exigirDisponible()`;
  2. `a = repo.bloquear(...)` (lambda `lambda$fijarActivo$7`);
  3. **Condicional:** `RECHAZADO` o `REVOCADO` → `409 ESTADO_INVALIDO "Un agente rechazado o revocado no se modifica."` (`SOLICITADO` y `APROBADO` sí se modifican);
  4. **Condicional:** `activoId != null && !repo.existeActivo(org, activoId)` → `404 "Activo"`;
  5. `repo.fijarActivo(org, id, activoId)`;
  6. `registrarDetalle(..., "AGENTE_ACTIVO_ASOCIADO", ..., Map.of("activoId", activoId == null ? "ninguno" : activoId.toString()))`: `Map.of` no admite `null`, por eso el texto `"ninguno"`;
  7. `repo.porId(...).orElseThrow()`.
- **E.** `AgenteController.activo`.
- **F.** `AgenteResponse` con el nuevo `activoId`. Sin reautenticación; basta `AGENTES_SOLICITAR` (H-AGE-05).
- **I.** `AgenteServiceTest.unAgenteTerminalNoSeModifica…` (solo el `409`). No hay prueba automatizada del camino de éxito (ver `07_PRUEBAS.md` §6).
- **J.** «¿Por qué se bloquea la fila si no cambia el estado?» Para que no se cambie el activo de un agente que otra transacción está revocando en ese instante.
- **C, G y H.** Ver A-07.

## 11. Cierre para la defensa

**Explicación oral (~1 minuto).** «`AgenteService` es el cerebro del módulo. Cada método empieza comprobando que la tabla existe. Las escrituras siguen siempre el mismo patrón: bloquear la fila, comprobar el estado, escribir, auditar y releer. Aprobar y revocar piden la contraseña antes de nada. Aprobar y solicitar con id pasan por `exigirAsignado`, que aplica la regla A1: el agente tiene que estar asignado por el operador a la organización en esa instancia Wazuh, o la instancia tiene que ser dedicada y verificada, y la misma identidad no puede estar vigente en dos fuentes; si falla, el rechazo se audita en una transacción aparte y se responde con un mensaje genérico.»

**Preguntas difíciles.**
1. *¿Qué pasa si la auditoría del éxito falla?* `registrarDetalle` usa la transacción del método: se revierte todo y no queda un cambio sin auditar.
2. *¿Y si falla la auditoría del rechazo A1?* `AuditoriaService.registrar` captura su propia excepción y solo la escribe en el registro técnico; la operación igualmente se rechaza con `409`.
3. *¿Por qué capturar `DuplicateKeyException` si ya hay `exigirAsignado`?* Porque `exigirAsignado` no corre sin endpoint ni cuando la solicitud no trae id; el índice único es la última barrera dentro de la misma fuente.
4. *¿Qué evita que un usuario envíe el `organizacionId` de otra empresa?* Ningún DTO lo tiene; Jackson ignora el campo desconocido y la organización sale del actor (`MultiempresaWazuhIT` envía `organizacionId` en el cuerpo y obtiene `404` por la fuente ajena).

**Errores conceptuales a evitar.**
- Decir que `@Transactional(readOnly = true)` impide escribir en PostgreSQL: es una indicación, no una barrera de seguridad.
- Decir que la reautenticación cambia la sesión: solo comprueba la contraseña.
- Decir que `exigirAsignado` siempre se ejecuta: no se ejecuta en solicitudes sin id, y retorna en seguida si la fuente no tiene endpoint.
