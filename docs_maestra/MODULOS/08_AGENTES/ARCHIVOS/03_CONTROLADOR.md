# 08_AGENTES — `AgenteController`

> Código: `backend/src/main/java/com/incidesec/backend/agentes/web/AgenteController.java` (84 líneas). Verificado el 2026-11-25 en `b4b71e8` y con `javap -p`.
>
> Plantilla A–J como en `01_REPOSITORIO.md`. Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.agentes.web`.
- **Por qué esa carpeta:** los controladores REST van en `web`; validan la entrada y autorizan, sin lógica de negocio.
- **Responsabilidad:** traducir 7 operaciones HTTP a llamadas de `AgenteService`.
- **Quién lo llama:** el `DispatcherServlet` de Spring MVC, a partir de las peticiones de `frontend/src/features/agentes/api/agentesApi.ts`, de Postman y de las pruebas MockMvc (`AgentesIT`, `MultiempresaWazuhIT`).
- **A quién llama:** solo a `AgenteService`.
- **Controles de seguridad:**
  - `@PreAuthorize` en **cada** método, con la autoridad `PERM_<permiso>`;
  - el principal sale de la sesión (`@AuthenticationPrincipal`), nunca del cuerpo;
  - `@Valid` en los cuatro cuerpos con restricciones;
  - por fuera del controlador, `SecurityConfig` exige sesión (`401`) y CSRF en `POST` y `PUT`.

### 0.2 Imports y anotaciones de clase (líneas 1–33)

| Línea | Elemento | Explicación |
|---:|---|---|
| 5 | `HttpStatus` | Para `@ResponseStatus(HttpStatus.CREATED)` |
| 6 | `@PreAuthorize` | **Autorización por método**: un proxy de Spring Security evalúa la expresión SpEL antes de entrar; si es falsa lanza `AccessDeniedException` → `GlobalExceptionHandler.denegado` → `403 ACCESO_DENEGADO` |
| 7 | `@AuthenticationPrincipal` | Inyecta el principal de la autenticación actual (aquí, `UsuarioAutenticado`, creado por la cadena de seguridad a partir de la sesión) |
| 8–16 | `@GetMapping`, `@PathVariable`, `@PostMapping`, `@PutMapping`, `@RequestBody`, `@RequestMapping`, `@RequestParam`, `@ResponseStatus`, `@RestController` | Anotaciones de **Spring MVC** que asocian métodos a rutas y verbos y convierten parámetros |
| 18–24 | `AgenteService` y los 6 records de `AgenteDtos` | — |
| 25–26 | `UsuarioAutenticado`, `PaginaResponse` | De `seguridad` |
| 28 | `jakarta.validation.Valid` | Activa la **Bean Validation** del cuerpo |
| 30 | Javadoc | Resume la matriz: lectura `AGENTES_LEER`; solicitar y asociar activo `AGENTES_SOLICITAR`; aprobar, rechazar y revocar `AGENTES_APROBAR` |
| 31 | `@RestController` | `@Controller` + `@ResponseBody`: el valor devuelto se serializa a JSON |
| 32 | `@RequestMapping("/api/integraciones/agentes-wazuh")` | Prefijo común de las 7 rutas |
| 35 | `private final AgenteService servicio` | Única dependencia |

## 1. `public AgenteController(AgenteService servicio)` (líneas 37–39)

Trivial: inyección por constructor; guarda el servicio en un campo `final`. A–J común: lo crea Spring; no tiene ramas ni pruebas propias.

## 2. `listar(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestParam(required = false) String estado, @RequestParam(required = false) UUID fuenteId, @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano)` → `PaginaResponse<AgenteResponse>` (líneas 41–46)

- **A.** `@GetMapping` (ruta base), `@PreAuthorize("hasAuthority('PERM_AGENTES_LEER')")`.
- **B.** Listar.
- **C.** Cuatro parámetros de consulta opcionales. Spring convierte `fuenteId` a `UUID` y `pagina`/`tamano` a `Integer`; si la conversión falla → `MethodArgumentTypeMismatchException` → `400 SOLICITUD_INVALIDA "Parametro invalido: <nombre>"`.
- **D.** Delega en `servicio.listar(actor, estado, fuenteId, pagina, tamano)`.
- **E.** Lo llama `agentesApi.listar` (`GET ?tamano=100` o `?estado=…&tamano=100`) y `WazuhPullService` **no** (usa el repositorio).
- **F.** `200` con `PaginaResponse`.
- **G.** `GET /api/integraciones/agentes-wazuh?estado=SOLICITADO`.
- **H.** `required = false` + tipos envoltorio (`Integer`): el valor por defecto lo decide el servicio, en un solo lugar.
- **I.** `AgentesIT.sinSesionDa401YCadaOperacionExigeSuPermiso` (`401` sin sesión, `403` sin permiso, `200` con contenido vacío).
- **J.** «¿Dónde está la organización?» En `actor`; no hay parámetro para ella.

## 3. `obtener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id)` → `AgenteResponse` (líneas 48–52)

- **A.** `@GetMapping("/{id}")`, `PERM_AGENTES_LEER`.
- **C.** `id` de la ruta; un texto que no es UUID → `400 SOLICITUD_INVALIDA`.
- **D.** `servicio.obtener(actor, id)`.
- **F.** `200` o `404`.
- **I.** `AgentesIT.sinSesionDa401…` y `aislamientoEntreOrganizaciones…`.
- **B, E, G, H y J.** Ver A-02; sin consumidor en el frontend.

## 4. `solicitar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody SolicitarRequest req)` → `AgenteResponse` (líneas 54–59)

- **A.** `@PostMapping`, `@ResponseStatus(HttpStatus.CREATED)`, `PERM_AGENTES_SOLICITAR`.
- **C.** JSON `SolicitarRequest` validado.
- **D.** `servicio.solicitar(actor, req)`.
- **F.** `201 Created` con el cuerpo. **No** se envía cabecera `Location` (`@ResponseStatus` solo cambia el estado).
- **E.** `agentesApi.solicitar`.
- **I.** `AgentesIT.solicitar(...)` (método auxiliar que espera `201` y `SOLICITADO`); `rechazarUnaSolicitudPendienteYValidarEntradas` (id técnico `"a b; DROP"` → `400`, nombre `"  "` → `400`, fuente inexistente → `404`).
- **J.** «¿Por qué 201 y no 200?» Porque crea un recurso nuevo (semántica HTTP).
- **B, G y H.** Ver A-03.

## 5. `activo(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @RequestBody ActivoRequest req)` → `AgenteResponse` (líneas 61–65)

- **A.** `@PutMapping("/{id}/activo")`, `PERM_AGENTES_SOLICITAR`. **Sin `@Valid`**: `ActivoRequest` no tiene restricciones, así que no cambiaría nada.
- **C.** `{"activoId": "<uuid>"}` o `{"activoId": null}` o `{}` (ambos desasocian). Sin cuerpo → `HttpMessageNotReadableException` → `400 SOLICITUD_INVALIDA` (vía `handleExceptionInternal`).
- **D.** `servicio.fijarActivo(actor, id, req.activoId())`. El nombre del *handler* (`activo`) difiere del del servicio (`fijarActivo`).
- **F.** `200`.
- **I.** Ninguna prueba Java llama a este endpoint; Postman tiene «Fijar activo del agente…», no ejecutada.
- **J.** «¿Por qué `PUT`?» Porque reemplaza el valor de un atributo del recurso de forma **idempotente**: repetirlo deja el mismo estado (la auditoría sí se repite).
- **B, E, G y H.** Ver A-07.

## 6. `aprobar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody AprobarRequest req)` → `AgenteResponse` (líneas 67–71)

- **A.** `@PostMapping("/{id}/aprobar")`, `PERM_AGENTES_APROBAR`.
- **D.** `servicio.aprobar(actor, id, req.passwordActual(), req.wazuhAgentId())`: el controlador **desarma** el record y pasa valores sueltos.
- **F.** `200`.
- **E.** `agentesApi.aprobar`.
- **I.** `AgentesIT.cicloCompleto…`, `aprobacionesConcurrentes…`; `sinSesionDa401…` (un usuario con `AGENTES_SOLICITAR` pero sin `AGENTES_APROBAR` → `403`: «solicitar no es aprobar»).
- **J.** «¿Por qué `POST /{id}/aprobar` y no `PATCH {estado: APROBADO}`?» Cada transición tiene reglas, permisos y cuerpo distintos; una acción explícita por transición impide «saltar» estados con un `PATCH` genérico.
- **B, C, G y H.** Ver A-04.

## 7. `rechazar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody RechazarRequest req)` → `AgenteResponse` (líneas 73–77)

- **A.** `@PostMapping("/{id}/rechazar")`, `PERM_AGENTES_APROBAR`.
- **D.** `servicio.rechazar(actor, id, req.motivo())`.
- **F.** `200`.
- **I.** `AgentesIT.rechazarUnaSolicitudPendienteYValidarEntradas`; `aislamiento…` (B rechaza un agente de A → `404`).
- **B, C, E, G, H y J.** Ver A-05.

## 8. `revocar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody RevocarRequest req)` → `AgenteResponse` (líneas 79–83)

- **A.** `@PostMapping("/{id}/revocar")`, `PERM_AGENTES_APROBAR`.
- **D.** `servicio.revocar(actor, id, req.passwordActual(), req.motivo())`.
- **F.** `200`.
- **I.** `AgentesIT.cicloCompleto…`, `sinSesionDa401…` (`403` sin `AGENTES_APROBAR`), `aislamiento…` (`404`).
- **B, C, E, G, H y J.** Ver A-06.

## 9. Cierre para la defensa

**Explicación oral (~1 minuto).** «El controlador es delgado: siete métodos de una línea que llaman al servicio. Lo que aporta son las anotaciones: la ruta y el verbo, `@PreAuthorize` con el permiso de cada operación, `@Valid` para validar el cuerpo antes de entrar y `@AuthenticationPrincipal` para obtener al usuario de la sesión. No recibe nunca la organización. Cada transición del ciclo de vida tiene su propio endpoint, con su permiso y su cuerpo.»

**Preguntas difíciles.**
1. *Si quito `@PreAuthorize`, ¿queda abierto?* Queda abierto a **cualquier sesión** de la organización (la regla `anyRequest` de `SecurityConfig` sigue exigiendo autenticación), pero sin control de permisos.
2. *¿Por qué `activo` no tiene `@Valid`?* Porque `ActivoRequest` no declara restricciones; la comprobación del activo es de negocio (existe, es de la organización y no está borrado) y la hace el servicio.
3. *¿Qué devuelve un `GET` con `fuenteId=abc`?* `400 SOLICITUD_INVALIDA "Parametro invalido: fuenteId"`, antes del servicio.

**Errores conceptuales a evitar.**
- Decir que el controlador comprueba el estado del agente: lo hace el servicio.
- Decir que `@AuthenticationPrincipal` lee un parámetro de la petición: lee el contexto de seguridad.
- Confundir `@ResponseStatus(CREATED)` con añadir una cabecera `Location`.
