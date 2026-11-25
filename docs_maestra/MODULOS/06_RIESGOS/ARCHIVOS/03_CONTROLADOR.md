# 06_RIESGOS — `RiesgoController`

> Código: `backend/src/main/java/com/incidesec/backend/riesgos/web/RiesgoController.java` (79 líneas). Verificado el 2026-11-25 en `main` (`356406a`) y con `javap -p`.
>
> Plantilla A–J como en `01_REPOSITORIO.md`. Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.riesgos.web`.
- **Por qué esa carpeta:** los controladores REST van en `web` (`CLAUDE.md`, «Arquitectura»): validan la entrada y autorizan, sin lógica de negocio.
- **Responsabilidad:** exponer 6 endpoints bajo **`/api/riesgos`**, exigir el permiso de cada uno con `@PreAuthorize` y entregar al servicio el principal de la sesión.
- **Quién lo llama:** el `DispatcherServlet` de Spring MVC, a partir de las peticiones HTTP de `frontend/src/features/riesgos/api/riesgosApi.ts` (5 de los 6 endpoints desde la interfaz; `GET /modelo` también lo usa `RiesgoPanel` para los criterios), de las pruebas `RiesgosIT` y `RbacModulosNuevosIT` (MockMvc) y de la carpeta `8d` de `backend/postman/IncideSec.postman_collection.json` (18 peticiones; **no ejecutada**, según `docs/estado/ESTADO_ACTUAL.md` línea 1085).
- **A quién llama:** solo a `RiesgoService` (un método por endpoint).
- **Datos:** recibe UUID de la ruta, parámetros de consulta y un `EvaluarRequest`; devuelve DTO de `RiesgoDtos` y `PaginaResponse`.
- **Controles de seguridad:**
  - cada método tiene `@PreAuthorize` con autoridades `PERM_*` (prefijo que añade el módulo `seguridad` a los códigos de permiso);
  - el actor llega por `@AuthenticationPrincipal UsuarioAutenticado`, que construye el filtro de sesión (`../01_SEGURIDAD/ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md`); ningún endpoint recibe la organización;
  - `@Valid` sobre el único cuerpo de entrada;
  - `GET /incidentes` exige **dos** permisos (comentario de la línea 51 y D35).

### 0.2 Imports y anotaciones de clase (líneas 1–36)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `UUID` | `{id}` se convierte a `UUID`; un texto no UUID → `400 SOLICITUD_INVALIDA` (`GlobalExceptionHandler.tipoInvalido`, línea 48) |
| 5 | `HttpStatus` | `CREATED` para el `POST` |
| 6 | `@PreAuthorize` | **Autorización por método** |
| 7 | `@AuthenticationPrincipal` | Inyecta el principal de la sesión |
| 8–15 | Anotaciones de Spring MVC | `@GetMapping`, `@PathVariable`, `@PostMapping`, `@RequestBody`, `@RequestMapping`, `@RequestParam`, `@ResponseStatus` y `@RestController` |
| 17–24 | Servicio, 5 DTO, `UsuarioAutenticado` y `PaginaResponse` | Tipos de entrada y salida |
| 26 | `jakarta.validation.Valid` | Dispara **Bean Validation** sobre el cuerpo |
| 28–30 | `@RestController @RequestMapping("/api/riesgos") public class RiesgoController` | Todas las respuestas se serializan a JSON; prefijo común |
| 32 | `private final RiesgoService servicio` | Única dependencia |

### 0.3 Tabla de endpoints

| Método y ruta | Autoridad | Servicio | Éxito | Errores propios |
|---|---|---|---|---|
| `GET /api/riesgos/modelo` | `PERM_RIESGOS_LEER` | `modeloVigente` | `200 ModeloResponse` | `409 MODELO_AMBIGUO`, `409 MODELO_NO_CONFIGURADO` |
| `GET /api/riesgos/matriz` | `PERM_RIESGOS_LEER` | `matriz` | `200 MatrizResponse` | `409 MODELO_AMBIGUO`, `MODELO_NO_CONFIGURADO`, `MODELO_INCOMPLETO` |
| `GET /api/riesgos/incidentes?nivel=&pagina=&tamano=` | `PERM_RIESGOS_LEER` **y** `PERM_INCIDENTES_LEER` | `porNivel` | `200 PaginaResponse<IncidenteRiesgoResumen>` | `400 FILTRO_INVALIDO`, `400 SOLICITUD_INVALIDA` (entero mal formado) |
| `POST /api/riesgos/incidentes/{id}/evaluaciones` | `PERM_RIESGOS_EVALUAR` | `evaluar` | `201 EvaluacionResponse` | `400 VALIDACION_FALLIDA`, `400 SOLICITUD_INVALIDA` (JSON ilegible), `404 NO_ENCONTRADO`, `409 MODELO_AMBIGUO`, `MODELO_NO_CONFIGURADO`, `MODELO_INCOMPLETO`, `MODELO_INCOHERENTE` |
| `GET /api/riesgos/incidentes/{id}/evaluacion-vigente` | `PERM_RIESGOS_LEER` | `vigente` | `200 EvaluacionResponse` | `404 NO_ENCONTRADO`, `404 NO_EVALUADO` |
| `GET /api/riesgos/incidentes/{id}/evaluaciones?pagina=&tamano=` | `PERM_RIESGOS_LEER` | `historial` | `200 PaginaResponse<EvaluacionResponse>` | `400 FILTRO_INVALIDO`, `404 NO_ENCONTRADO` |

Comunes (los pone `seguridad`): `401` sin sesión, `403 ACCESO_DENEGADO` sin el permiso y `403` por CSRF en el `POST` con cookie. El `400` por JSON ilegible (`{no es json`, `[]`, `"abc"` o `2.5` en un entero) lo produce `GlobalExceptionHandler.handleExceptionInternal` (líneas 80–85) con el código `SOLICITUD_INVALIDA` y el mensaje fijo «Solicitud invalida.» (leído en el código; la prueba `cuerposYParametrosMalformadosDan400` solo comprueba el estado `400`).

**Asimetría de permisos (H-RIE-06):** solo `GET /incidentes` exige `INCIDENTES_LEER`. `vigente` e `historial` (que devuelven la justificación y el evaluador de un incidente) se conforman con `RIESGOS_LEER`, y `evaluar` con `RIESGOS_EVALUAR` (sin `RIESGOS_LEER` ni `INCIDENTES_LEER`). Requieren conocer el UUID del incidente y no devuelven su título ni su estado.

## 1. `public RiesgoController(RiesgoService servicio)` (líneas 34–36)

- **A.** Constructor público. **B.** Inyección por constructor. **C.** El servicio. **D.** Asigna el campo. **E.** Spring. **F.** Instancia lista. **G.** No aplica. **H.** Dependencia obligatoria y visible. **I.** Indirecta (`RiesgosIT`). **J.** Trivial.

## 2. `modelo(@AuthenticationPrincipal UsuarioAutenticado actor)`: `GET /modelo` (líneas 38–42)

- **A.** `@GetMapping("/modelo") @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')") public ModeloResponse modelo(...)`.
- **B.** Consultar el modelo vigente y sus criterios.
- **C.** Solo el actor.
- **D.** `return servicio.modeloVigente(actor)`.
- **E.** Lo invocan `riesgosApi.modelo` (por `useModelo`, en `RiesgosPage` y en `RiesgoPanel.FormEvaluar`), `RiesgosIT` y `RbacModulosNuevosIT`. Llama a `RiesgoService.modeloVigente`.
- **F.** `200` o los `409` del servicio.
- **G.** `GET /api/riesgos/modelo` con un usuario sin permisos → `403` (`RbacModulosNuevosIT.sinPermisoLosEndpointsDeLosModulosNuevosDan403YSinTokenDan401`); sin sesión → `401`.
- **H.** Sin lógica: el controlador no decide nada.
- **I.** `RiesgosIT.sinModeloVigenteDa409`, `modeloYMatrizDevuelven25CeldasConCriteriosYVersion`; `RbacModulosNuevosIT.nuevoPermisoSeAsignaPorRol…` (un usuario con otros permisos recibe `403`) y `sinPermisoLosEndpoints…`.
- **J.** «¿Por qué un `GET` sin parámetros?» La organización sale de la sesión; no hay nada que elegir.

## 3. `matriz(@AuthenticationPrincipal UsuarioAutenticado actor)`: `GET /matriz` (líneas 44–48)

- **A.** `@GetMapping("/matriz") @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')") public MatrizResponse matriz(...)`.
- **B.** Consultar la matriz 5×5.
- **C.** El actor.
- **D.** `return servicio.matriz(actor)`.
- **E.** `riesgosApi.matriz` (por `useMatriz` en `RiesgosPage`), `RiesgosIT`, `RbacModulosNuevosIT`. Llama a `RiesgoService.matriz`.
- **F.** `200 MatrizResponse` o `409`.
- **G.** Sin token → `401`; con solo `INCIDENTES_LEER` → `403` (`RiesgosIT.sinTokenDa401YSinPermisoDa403`).
- **H.** Sin lógica.
- **I.** `RiesgosIT.sinTokenDa401YSinPermisoDa403`, `modeloYMatriz…`, `modeloIncompleto…`, `dosModelosVigentes…` y `modeloNoVigenteNoSeUsa`.
- **J.** Trivial.

## 4. `porNivel(actor, @RequestParam(required = false) String nivel, Integer pagina, Integer tamano)`: `GET /incidentes` (líneas 50–57)

- **A.** `@GetMapping("/incidentes") @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER') and hasAuthority('PERM_INCIDENTES_LEER')") public PaginaResponse<IncidenteRiesgoResumen> porNivel(...)`.
- **B.** Listar incidentes por nivel vigente.
- **C.** `nivel`, `pagina` y `tamano`, todos opcionales para Spring; `nivel` lo exige el servicio. `pagina=abc` → `400 SOLICITUD_INVALIDA` (conversión a `Integer`).
- **D.** `return servicio.porNivel(actor, nivel, pagina, tamano)`.
- **E.** `riesgosApi.porNivel` (por `useRiesgosPorNivel` en `RiesgosPage`), `RiesgosIT`. Llama a `RiesgoService.porNivel`.
- **F.** `200` o `400`.
- **G.** Usuario con solo `RIESGOS_LEER` → `403` (`RiesgosIT.consultaPorNivelExigeRiesgosLeerEIncidentesLeer`).
- **H.** Comentario línea 51: «Devuelve codigo/titulo/estado de incidentes: exige tambien INCIDENTES_LEER para no saltarse ese permiso.» (D35).
- **I.** `RiesgosIT.consultaPorNivelExigeRiesgosLeerEIncidentesLeer`, `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`, `incidenteSinEvaluacionNoApareceEnLaConsultaPorNivel`, `incidenteEliminadoLogicamente…` y `cuerposYParametrosMalformadosDan400`.
- **J.** «¿Por qué `required = false` si es obligatorio?» Para que la falta de `nivel` dé el mismo `400 FILTRO_INVALIDO` del servicio, con su mensaje, y no el error genérico de parámetro ausente de Spring.

## 5. `evaluar(actor, @PathVariable UUID id, @Valid @RequestBody EvaluarRequest req)`: `POST /incidentes/{id}/evaluaciones` (líneas 59–65)

- **A.** `@PostMapping("/incidentes/{id}/evaluaciones") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')") public EvaluacionResponse evaluar(...)`.
- **B.** Registrar una evaluación.
- **C.** `id` (UUID del incidente) y el cuerpo `{probabilidad, impacto, justificacion}`.
- **D.** `return servicio.evaluar(actor, id, req)`; `@ResponseStatus` fija `201`.
- **E.** `riesgosApi.evaluar` (por `useEvaluar` en `RiesgoPanel.FormEvaluar`), `RiesgosIT`, `RbacModulosNuevosIT`. Llama a `RiesgoService.evaluar`.
- **F.** `201`, `400`, `404` o `409`.
- **G.** `{"probabilidad": 2.5, …}` → `400`, porque `spring.jackson.deserialization.accept-float-as-int=false` (`application.properties` línea 87; D39) impide truncar el decimal. `{"probabilidad": 6, …}` → `400 VALIDACION_FALLIDA` (solo nombres de campo en el mensaje, `GlobalExceptionHandler.handleMethodArgumentNotValid`).
- **H.** `@Valid` corta la petición antes del servicio; el servicio añade la comprobación del recorte (§4 de `02_SERVICIO.md`).
- **I.** `RiesgosIT.limitesValidosEInvalidos`, `cuerposYParametrosMalformadosDan400`, `justificacionSoloConControlesDa400`, `evaluarGuarda…`, `elNivelSaleDeLaBDNoDeJava`, `sinTokenDa401YSinPermisoDa403` (solo `RIESGOS_LEER` → `403`) e `incidenteInexistenteOAjenoDa404`; `RbacModulosNuevosIT.sinPermisoLosEndpoints…`.
- **J.** «¿El cliente puede mandar el nivel o la organización?» El record no tiene esos campos; un campo desconocido en el JSON no llega al servicio. `application.properties` no fija `fail-on-unknown-properties` (su única propiedad `spring.jackson` es la de la línea 87), así que rige el valor por defecto de Spring Boot con Jackson 3: **POR_VERIFICAR** si la propiedad desconocida se ignora o se rechaza; en ambos casos no se usa.

**POR_VERIFICAR (orden observable):** si un cuerpo inválido de un usuario sin `RIESGOS_EVALUAR` recibe `400` o `403`. `RbacModulosNuevosIT` y `RiesgosIT` envían cuerpos **válidos** al comprobar el `403`, así que no lo distinguen.

## 6. `vigente(actor, @PathVariable UUID id)`: `GET /incidentes/{id}/evaluacion-vigente` (líneas 67–71)

- **A.** `@GetMapping("/incidentes/{id}/evaluacion-vigente") @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')") public EvaluacionResponse vigente(...)`.
- **B.** Evaluación vigente del incidente.
- **C.** `id`.
- **D.** `return servicio.vigente(actor, id)`.
- **E.** `riesgosApi.vigente` (por `useEvaluacionVigente` en `RiesgoPanel`), `RiesgosIT`. Llama a `RiesgoService.vigente`.
- **F.** `200`, `404 NO_ENCONTRADO` o `404 NO_EVALUADO`.
- **G.** Incidente de otra organización → `404` (`incidenteInexistenteOAjenoDa404`).
- **H.** Solo `RIESGOS_LEER` (H-RIE-06).
- **I.** `RiesgosIT.reevaluar…`, `incidenteInexistenteOAjenoDa404` e `incidenteEliminadoLogicamente…`.
- **J.** Trivial.

## 7. `historial(actor, @PathVariable UUID id, Integer pagina, Integer tamano)`: `GET /incidentes/{id}/evaluaciones` (líneas 73–78)

- **A.** `@GetMapping("/incidentes/{id}/evaluaciones") @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')") public PaginaResponse<EvaluacionResponse> historial(...)`.
- **B.** Historial paginado.
- **C.** `id`, `pagina`, `tamano`.
- **D.** `return servicio.historial(actor, id, pagina, tamano)`.
- **E.** `riesgosApi.historial` (por `useHistorialRiesgo` en `RiesgoPanel`, tamaño 5), `RiesgosIT`. Llama a `RiesgoService.historial`.
- **F.** `200`, `400` o `404`.
- **G.** `GET …/no-es-uuid/evaluaciones` → `400` (conversión de `{id}`).
- **H.** La misma ruta que el `POST` con otro método HTTP: estilo REST (colección de evaluaciones del incidente).
- **I.** `RiesgosIT.historialPaginadoConservaOrdenYTotal`, `cuerposYParametrosMalformadosDan400` e `incidenteInexistenteOAjenoDa404`.
- **J.** Trivial.

## 8. Cierre para la defensa

**Explicación oral (~1 minuto).** «`RiesgoController` publica seis endpoints bajo `/api/riesgos`: modelo, matriz, incidentes por nivel, evaluar, evaluación vigente e historial. No tiene lógica: cada método pide un permiso con `@PreAuthorize`, toma el usuario de la sesión y llama al servicio. Leer exige `RIESGOS_LEER`; evaluar, `RIESGOS_EVALUAR`; y la lista por nivel exige además `INCIDENTES_LEER` porque muestra el título de los incidentes. El cuerpo de la evaluación se valida antes de llegar al servicio, y un decimal en un entero se rechaza en lugar de truncarse.»

**Preguntas difíciles.**
1. *¿Por qué el `POST` no exige `INCIDENTES_LEER`?* No está escrito así; la respuesta no devuelve datos del incidente, solo la evaluación. Es una asimetría documentada (H-RIE-06).
2. *¿Qué devuelve un `{id}` que no es UUID?* `400 SOLICITUD_INVALIDA`, antes de entrar al servicio.
3. *¿Cómo sabe el controlador la organización?* No la sabe: el servicio la lee de `UsuarioAutenticado`.

**Errores conceptuales a evitar.**
- Decir que el controlador valida la existencia del incidente: lo hace el servicio.
- Confundir `403` (sin permiso) con `404` (incidente ajeno).
