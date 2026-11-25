# 06_RIESGOS — `RiesgoService`

> Código: `backend/src/main/java/com/incidesec/backend/riesgos/servicio/RiesgoService.java` (144 líneas). Verificado el 2026-11-25 en `main` (`356406a`) y con `javap -p`.
>
> Plantilla A–J como en `01_REPOSITORIO.md`. Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.riesgos.servicio`.
- **Por qué esa carpeta:** la lógica transaccional va en `servicio`; el controlador solo traduce HTTP.
- **Responsabilidad** (Javadoc, líneas 27–31): evaluación de riesgo (**RF-07**) y matriz 5×5 (**RF-08**). «El NIVEL nunca se calcula en Java: sale de `matriz_riesgo_celdas` del modelo vigente (versionado en PostgreSQL). Java solo calcula R = P × I y lo contrasta con la celda. La organización sale siempre del principal; un incidente ajeno es 404. Las evaluaciones solo se insertan (append-only).»
- **Quién lo llama:** `RiesgoController` (sus 6 métodos públicos, uno por endpoint) y `RiesgoServiceTest` (directo, con *mocks*). Verificado con `grep -rn "RiesgoService" backend/src`: ningún otro módulo lo usa.
- **A quién llama:** `RiesgoRepositorio` (13 métodos), `AuditoriaService.registrarAtomico` (módulo `seguridad`), `ApiException` y `JsonMapper` (Jackson 3, paquete `tools.jackson`).
- **Controles de seguridad:**
  - la organización sale **siempre** de `actor.organizacionId()`; ningún método recibe un `organizacionId` del cliente;
  - un incidente inexistente, ajeno o eliminado responde `404 NO_ENCONTRADO` (mismo mensaje en los tres casos);
  - el **nivel oficial lo calcula el backend**: lo lee de la celda del modelo vigente, nunca del cliente;
  - la evaluación y su auditoría se confirman o se revierten **juntas** (`registrarAtomico`);
  - los filtros de paginación están acotados (`tamano` 1–100, `pagina` 0–100 000).

### 0.2 Imports, anotación, constantes y campos (líneas 1–42)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3–5 | `List`, `Set`, `UUID` | Celdas, niveles permitidos, identificadores |
| 7 | `HttpStatus` | Estados de `ApiException` |
| 8 | `@Service` | *Bean* de servicio |
| 9 | `Isolation` | Nivel de aislamiento de transacción (`REPEATABLE_READ` en los listados) |
| 10 | `@Transactional` | **Transacción declarativa** |
| 12–19 | `RiesgoRepositorio`, `ModeloFila` y 6 DTO | Repositorio y tipos propios |
| 20 | `seguridad.seguridad.UsuarioAutenticado` | Principal de la sesión (organización, usuario) |
| 21 | `seguridad.servicio.AuditoriaService` | Auditoría |
| 22 | `seguridad.web.ApiException` | Error de negocio con estado HTTP y código |
| 23 | `seguridad.web.dto.Dtos.PaginaResponse` | Página genérica `(contenido, pagina, tamano, total)` (`Dtos.java` línea 236) |
| 25 | `tools.jackson.databind.json.JsonMapper` | Analizador JSON de Jackson 3 |
| 35 | `static final int TAMANO_MAXIMO = 100` | Visibilidad de paquete: tope de `tamano` |
| 36 | `static final int CELDAS_ESPERADAS = 25` | Una matriz 5×5 completa |
| 37–38 | `static final Set<String> NIVELES = Set.of("BAJO", "MEDIO", "ALTO", "CRITICO")` | Comentario: «Valores permitidos por el CHECK de la BD (no son umbrales)». Solo se usa para validar el filtro de `porNivel`; **no** decide ningún nivel. Es una copia del `CHECK` de `matriz_riesgo_celdas` (V1, línea 279): si el `CHECK` cambiara, habría que cambiar esta lista y `frontend/src/features/riesgos/types.ts` |
| 39 | `private static final JsonMapper JSON = JsonMapper.builder().build()` | Un analizador propio, no el *bean* de Spring: solo se usa para `readTree` de texto JSON de la base |
| 41–42 | `repo`, `auditoria` | Dependencias `final` |

**Métodos sintéticos** (`javap -p`), explicados dentro de su método y **no** contados:
- `lambda$evaluar$0`: proveedor `() -> modeloIncompleto()` para `orElseThrow` (§4);
- `lambda$vigente$1`: proveedor del `404 NO_EVALUADO` (§5);
- `lambda$modeloVigenteDe$2`: proveedor del `409 MODELO_NO_CONFIGURADO` (§9).
El `static {}` inicializa `NIVELES` y `JSON`. El `orElseThrow()` sin argumento de `evaluar` (línea 79) no genera lambda.

## 1. `public RiesgoService(RiesgoRepositorio repo, AuditoriaService auditoria)` (líneas 44–47)

- **A.** Constructor público, 2 parámetros.
- **B.** **Inyección por constructor**.
- **C.** El repositorio del módulo y el servicio de auditoría.
- **D.** Asigna los dos campos.
- **E.** Spring, al crear el *bean*; `RiesgoServiceTest` (línea 36) lo construye con dos *mocks*.
- **F.** Instancia lista.
- **G.** `new RiesgoService(mock(RiesgoRepositorio.class), mock(AuditoriaService.class))`.
- **H.** Permite pruebas sin contexto de Spring.
- **I.** Todas las de `RiesgoServiceTest`.
- **J.** Trivial.

## 2. `@Transactional(readOnly = true) public ModeloResponse modeloVigente(UsuarioAutenticado actor)` (líneas 49–52)

- **A.** Público; transacción de solo lectura; devuelve `ModeloResponse`.
- **B.** Devolver el modelo vigente de la organización con sus criterios.
- **C.** `actor`.
- **D.** `aModelo(modeloVigenteDe(actor.organizacionId()))`: primero comprueba la ambigüedad y la existencia (§9), después convierte los criterios (§12).
- **E.** Llamado por `RiesgoController.modelo` (`GET /api/riesgos/modelo`). Llama a `modeloVigenteDe` y `aModelo`.
- **F.** `200 ModeloResponse`; `409 MODELO_AMBIGUO` o `409 MODELO_NO_CONFIGURADO`.
- **G.** Con un modelo cargado: `{"id":…, "codigo":"FIXTURE_IT", "version":1, "criteriosProbabilidad":{"1":"p1"}, …}`.
- **H.** Este endpoint **no** comprueba que el modelo tenga 25 celdas: un modelo incompleto se devuelve aquí y se rechaza en `/matriz` (es coherente con su propósito, que es mostrar los criterios).
- **I.** `RiesgosIT.sinModeloVigenteDa409` y `modeloYMatrizDevuelven25CeldasConCriteriosYVersion`.
- **J.** «¿Devuelve un modelo "aprobado"?» Devuelve el **vigente** según la base. La aprobación académica es un hecho externo: el frontend muestra la nota «ningún modelo se presenta aquí como aprobado» (`06_FRONTEND.md` §5).

**POR_VERIFICAR:** el efecto concreto de `readOnly = true` con `JdbcTemplate` (depende del gestor de transacciones configurado; no se comprobó en esta tarea). Lo que sí es seguro: el método no escribe.

## 3. `@Transactional(readOnly = true) public MatrizResponse matriz(UsuarioAutenticado actor)` (líneas 54–59)

- **A.** Público; solo lectura; devuelve `MatrizResponse`.
- **B.** Javadoc (línea 54): «Las 25 celdas del modelo vigente; un modelo con otro número de celdas se rechaza (no se completa ni se inventa).»
- **C.** `actor`.
- **D.** 1. `m = modeloVigenteDe(org)`. 2. `new MatrizResponse(aModelo(m), celdasCompletas(m))`.
- **E.** Llamado por `RiesgoController.matriz` (`GET /api/riesgos/matriz`). Llama a `modeloVigenteDe`, `aModelo` y `celdasCompletas`.
- **F.** `200` con el modelo y las 25 celdas ordenadas; `409 MODELO_AMBIGUO`, `MODELO_NO_CONFIGURADO` o `MODELO_INCOMPLETO`.
- **G.** Modelo con 24 celdas → `409 MODELO_INCOMPLETO`.
- **H.** Nunca rellena celdas faltantes con un nivel calculado en Java: eso inventaría umbrales no aprobados.
- **I.** `RiesgoServiceTest.matrizCompletaDevuelve25Celdas`, `matrizConMenosDe25CeldasDa409`, `masDeUnModeloVigenteDa409Ambiguo` y `sinModeloVigenteDa409` (última aserción); `RiesgosIT.modeloYMatrizDevuelven25CeldasConCriteriosYVersion`, `modeloIncompletoSeRechazaEnMatrizYEvaluacion`, `dosModelosVigentesDan409Ambiguo` y `modeloNoVigenteNoSeUsa`.
- **J.** «¿Cuenta celdas distintas o filas?» Filas; la clave primaria `(modelo_id, probabilidad, impacto)` garantiza que no se repiten, así que 25 filas son las 25 combinaciones.

## 4. `@Transactional public EvaluacionResponse evaluar(UsuarioAutenticado actor, UUID incidenteId, EvaluarRequest req)` (líneas 61–80)

- **A.** Público; transacción de lectura y escritura con aislamiento por defecto (READ COMMITTED de PostgreSQL); devuelve `EvaluacionResponse`.
- **B.** Registrar una evaluación de riesgo de un incidente (RF-07).
- **C.** `actor`; `incidenteId` (de la ruta); `req` (ya validado por `@Valid`: `probabilidad` e `impacto` no nulos y en 1–5; `justificacion` no en blanco, ≤ 4000, sin carácter NUL).
- **D. Paso a paso:**
  1. `org = actor.organizacionId()`.
  2. `justificacion = req.justificacion().trim()`. **Condicional** `if (justificacion.isEmpty())` → `400 VALIDACION_FALLIDA` «La justificacion es obligatoria.». `String.trim()` quita todo carácter ≤ U+0020, incluidos los de control como `\u0001`, que `@NotBlank` **no** considera espacio; por eso hace falta esta segunda comprobación.
  3. **Condicional** `if (!repo.bloquearIncidente(org, incidenteId))` → `404 NO_ENCONTRADO` («Incidente no encontrado.»). Si existe, su fila queda bloqueada (`FOR UPDATE`) hasta el final.
  4. `m = modeloVigenteDe(org)`: `409 MODELO_AMBIGUO` o `MODELO_NO_CONFIGURADO`. Se lee **después** del bloqueo.
  5. `p = req.probabilidad()`, `i = req.impacto()` (desempaquetado de `Integer` a `int`; seguro porque `@NotNull` ya se comprobó en la petición HTTP).
  6. `celda = repo.celda(m.id(), p, i).orElseThrow(() -> modeloIncompleto())` → `409 MODELO_INCOMPLETO` si la combinación no existe. **Solo comprueba esta celda**, no las 25 (H-RIE-04).
  7. **Condicional** `if (celda.valor() != p * i)` → `409 MODELO_INCOHERENTE` «La celda del modelo no cumple valor = P x I.». El comentario lo declara defensa ante datos corruptos: la base ya lo impide con `CHECK (valor = probabilidad * impacto)`.
  8. `id = repo.insertar(org, incidenteId, m.id(), actor.usuarioId(), p, i, celda.valor(), celda.nivel(), justificacion)`: el **nivel** es el de la celda.
  9. `auditoria.registrarAtomico(org, actor.usuarioId(), "RIESGO_EVALUADO", "evaluacion_riesgo", id, "NIVEL:" + nivel + ",P:" + p + ",I:" + i)`: en la **misma** transacción (si la auditoría falla, la evaluación se revierte). El motivo cumple el patrón `[A-Za-z0-9_,:. -]{1,300}` de `AuditoriaService.json` (línea 94); no incluye la justificación libre.
  10. `return repo.porId(org, id).orElseThrow()`: relee la fila insertada.
- **E.** Llamado por `RiesgoController.evaluar` (`POST /api/riesgos/incidentes/{id}/evaluaciones`). Llama a `RiesgoRepositorio.bloquearIncidente`, `celda`, `insertar` y `porId`, a `modeloVigenteDe` y `modeloIncompleto`, y a `AuditoriaService.registrarAtomico`.
- **F.** `201 EvaluacionResponse`. Efectos: una fila en `evaluaciones_riesgo` y una en `eventos_auditoria` (`accion = 'RIESGO_EVALUADO'`, `entidad = 'evaluacion_riesgo'`, `entidad_id = id`). **No** crea una acción de seguimiento del incidente ni una notificación (verificado con `grep -rn "RIESGO_EVALUADO\|'RIESGO'"` en `backend/src/main`: la notificación de tipo `RIESGO` existe en el esquema, línea 908, pero ningún código la emite; H-RIE-10).
- **G.** `P=4, I=5, "  Servidor critico expuesto  "` con un modelo cuya celda `(4,5)` es `CRITICO` → `valor 20`, `nivel CRITICO`, justificación recortada.
- **H.** El orden de los pasos es deliberado: validar texto antes de tocar la base; bloquear antes de leer el modelo, para que dos evaluaciones del mismo incidente se serialicen; comprobar la celda antes de insertar.
- **I.** `RiesgoServiceTest`: `usaPuntuacionPxIYElNivelDeLaCeldaDelModelo`, `limitesUnoYCincoSonValidos`, `incidenteInexistenteOAjenoDa404SinEscribir`, `sinModeloVigenteDa409`, `celdaFaltanteDa409ModeloIncompleto`, `justificacionSoloConControlesDa400SinEscribir` y `celdaConValorIncoherenteSeRechaza`. `RiesgosIT`: `evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion`, `elNivelSaleDeLaBDNoDeJava`, `limitesValidosEInvalidos`, `justificacionSoloConControlesDa400`, `incidenteInexistenteOAjenoDa404`, `dosModelosVigentesDan409Ambiguo`, `modeloIncompletoSeRechazaEnMatrizYEvaluacion` y `sinModeloVigenteDa409`.
- **J.** «Si el nivel sale de la base, ¿para qué calcula Java P × I?» Para detectar una celda corrupta antes de insertar. El nivel no depende de ese cálculo: `elNivelSaleDeLaBDNoDeJava` carga una matriz con **todo** `BAJO` y `P=5, I=5` devuelve `BAJO` con `valor 25`.

**Observación:** `evaluar` no mira el **estado** del incidente: se puede evaluar un incidente `CERRADO` o `FALSO_POSITIVO` (no se encontró ninguna regla en el código ni en V1 que lo impida). Si es intencional o no: **POR_VERIFICAR** con los requisitos (H-RIE-10).

## 5. `@Transactional(readOnly = true) public EvaluacionResponse vigente(UsuarioAutenticado actor, UUID incidenteId)` (líneas 82–87)

- **A.** Público; solo lectura.
- **B.** Devolver la evaluación vigente del incidente.
- **C.** `actor`, `incidenteId`.
- **D.** 1. `exigirIncidente(actor, incidenteId)` → `404 NO_ENCONTRADO`. 2. `repo.vigenteDe(org, incidenteId).orElseThrow(() -> new ApiException(404, "NO_EVALUADO", "El incidente aun no tiene evaluacion de riesgo."))`.
- **E.** Llamado por `RiesgoController.vigente` (`GET …/evaluacion-vigente`).
- **F.** `200`; `404 NO_ENCONTRADO` (incidente) o `404 NO_EVALUADO` (sin evaluaciones).
- **G.** Incidente recién creado → `404 NO_EVALUADO`; el frontend lo muestra como «Sin evaluación todavía», no como error.
- **H.** Dos códigos distintos con el mismo `404` permiten a la interfaz distinguir «no existe» de «aún no evaluado» sin revelar nada de otra organización (el incidente ya se comprobó).
- **I.** `RiesgoServiceTest.historialYVigenteExigenIncidenteDeLaOrganizacion` y `vigenteSinEvaluacionDa404NoEvaluado`; `RiesgosIT.reevaluarConservaElHistorialYLaVigenteEsLaUltima`, `incidenteInexistenteOAjenoDa404` e `incidenteEliminadoLogicamenteDa404YNoApareceEnLaConsultaPorNivel`.
- **J.** «¿Por qué no `REPEATABLE_READ` aquí?» Son dos lecturas independientes (existencia y vigente); una evaluación concurrente entre ambas no produce un resultado incoherente.

## 6. `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) public PaginaResponse<EvaluacionResponse> historial(UsuarioAutenticado actor, UUID incidenteId, Integer pagina, Integer tamano)` (líneas 89–96)

- **A.** Público; solo lectura con aislamiento `REPEATABLE_READ` (comentario: «lista y total desde la misma instantánea»).
- **B.** Historial paginado de evaluaciones.
- **C.** `actor`, `incidenteId`, `pagina` y `tamano` (pueden ser `null`).
- **D.** 1. `exigirIncidente` → `404`. 2. `pt = pagina(pagina, tamano)` → `400 FILTRO_INVALIDO` si están fuera de rango. 3. `new PaginaResponse<>(repo.historial(org, id, pt[1], (long) pt[0] * pt[1]), pt[0], pt[1], repo.contarHistorial(org, id))`. El *cast* a `long` evita el desbordamiento del producto.
- **E.** Llamado por `RiesgoController.historial` (`GET …/evaluaciones`). Llama a `exigirIncidente`, `pagina`, `RiesgoRepositorio.historial` y `contarHistorial`.
- **F.** `200 PaginaResponse`; `404`; `400`.
- **G.** `?pagina=1&tamano=2` con 3 evaluaciones → `contenido` de 1, `total` 3.
- **H.** **Aislamiento `REPEATABLE_READ`**: en PostgreSQL toda la transacción ve una sola instantánea, así que la lista y el total no difieren aunque otra transacción inserte entre las dos consultas (D40). No hay prueba de concurrencia automatizada (D40 lo declara).
- **I.** `RiesgosIT.historialPaginadoConservaOrdenYTotal`, `cuerposYParametrosMalformadosDan400` (`tamano=0`) e `incidenteInexistenteOAjenoDa404`; `RiesgoServiceTest.filtroDeNivelYPaginacionInvalidosDan400` (última aserción) e `historialYVigenteExigenIncidenteDeLaOrganizacion`.
- **J.** «¿Por qué no basta READ COMMITTED?» Cada sentencia vería su propia instantánea; el total podría incluir una evaluación que la lista no trae.

## 7. `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) public PaginaResponse<IncidenteRiesgoResumen> porNivel(UsuarioAutenticado actor, String nivel, Integer pagina, Integer tamano)` (líneas 98–106)

- **A.** Público; solo lectura, `REPEATABLE_READ`.
- **B.** Incidentes por nivel vigente (consulta de la matriz, RF-08).
- **C.** `actor`; `nivel` (obligatorio, aunque el controlador lo declara `required = false` para responder con un error propio); `pagina`, `tamano`.
- **D.** 1. **Condicional** `if (nivel == null || !NIVELES.contains(nivel))` → `400 FILTRO_INVALIDO` «Filtro invalido: nivel (BAJO, MEDIO, ALTO o CRITICO).». `Set.contains` distingue mayúsculas: `alto` → `400` (H-RIE-08). 2. `pt = pagina(...)`. 3. `new PaginaResponse<>(repo.porNivel(org, nivel, pt[1], (long) pt[0] * pt[1]), pt[0], pt[1], repo.contarPorNivel(org, nivel))`.
- **E.** Llamado por `RiesgoController.porNivel` (`GET /api/riesgos/incidentes`), que además exige `INCIDENTES_LEER`.
- **F.** `200 PaginaResponse<IncidenteRiesgoResumen>`; `400`.
- **G.** `?nivel=ALTO` → incidentes cuya vigente es `ALTO`, de mayor valor a menor.
- **H.** Validar el nivel antes de ir a la base da un `400` claro en lugar de una lista vacía engañosa. **No** comprueba que exista un modelo vigente: sin modelo devuelve una lista vacía (el frontend no llama a este endpoint si el modelo no está configurado; `06_FRONTEND.md` §6).
- **I.** `RiesgoServiceTest.filtroDeNivelYPaginacionInvalidosDan400`; `RiesgosIT.consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`, `incidenteSinEvaluacionNoApareceEnLaConsultaPorNivel`, `cuerposYParametrosMalformadosDan400` (`nivel=alto`, `tamano=101`, `pagina=-1`) y `consultaPorNivelExigeRiesgosLeerEIncidentesLeer`.
- **J.** «¿Por qué `nivel` es obligatorio?» Porque la pantalla filtra siempre por un nivel; una lista sin filtro mezclaría niveles y exigiría otro orden.

## 8. `private void exigirIncidente(UsuarioAutenticado actor, UUID id)` (líneas 108–110)

- **A.** Privado; sin retorno.
- **B.** Cortar con `404` si el incidente no es de la organización o está eliminado.
- **C.** `actor`, `id`.
- **D.** `if (!repo.incidenteExiste(actor.organizacionId(), id)) throw ApiException.noEncontrado("Incidente")`.
- **E.** Llamado por `vigente` (línea 84) e `historial` (línea 91). `evaluar` no lo usa: usa `bloquearIncidente`, que comprueba y bloquea a la vez.
- **F.** Nada o `404 NO_ENCONTRADO`.
- **G.** Incidente de B consultado por A → `404`.
- **H.** **Aislamiento entre organizaciones**: el `404` no distingue «ajeno» de «inexistente».
- **I.** `RiesgoServiceTest.historialYVigenteExigenIncidenteDeLaOrganizacion`; `RiesgosIT.incidenteInexistenteOAjenoDa404`.
- **J.** «¿Por qué no `403`?» Un `403` confirmaría que el recurso existe en otra organización.

## 9. `private ModeloFila modeloVigenteDe(UUID org)` (líneas 112–118)

- **A.** Privado; devuelve `ModeloFila`.
- **B.** Obtener el **único** modelo vigente.
- **C.** `org`.
- **D.** 1. **Condicional** `if (repo.contarModelosVigentes(org) > 1)` → `409 MODELO_AMBIGUO` «La organizacion tiene mas de un modelo de riesgo vigente.». 2. `repo.modeloVigente(org).orElseThrow(() -> new ApiException(409, "MODELO_NO_CONFIGURADO", "La organizacion no tiene un modelo de riesgo vigente."))`.
- **E.** Llamado por `modeloVigente`, `matriz` y `evaluar`.
- **F.** `ModeloFila` o `409`.
- **G.** Dos códigos vigentes → `MODELO_AMBIGUO`; ninguno → `MODELO_NO_CONFIGURADO`.
- **H.** D37: el esquema permite un vigente por código; el negocio exige uno solo. **No** consulta `configuracion_organizacion.modelo_riesgo_predeterminado_id`: esa columna no la lee ningún código Java (`grep -rn "modelo_riesgo_predeterminado" backend/src/main/java` solo encuentra un comentario en `ConfiguracionOrganizacion.java` línea 15); solo la consulta el script `R04` (H-RIE-07).
- **I.** `RiesgoServiceTest.masDeUnModeloVigenteDa409Ambiguo` y `sinModeloVigenteDa409`; `RiesgosIT.dosModelosVigentesDan409Ambiguo`, `sinModeloVigenteDa409` y `modeloNoVigenteNoSeUsa`.
- **J.** «¿Por qué 409 y no 404?» El recurso pedido (la matriz) existe como concepto; lo que falta es una configuración coherente de la organización: es un conflicto con el estado de los datos.

## 10. `private List<CeldaResponse> celdasCompletas(ModeloFila m)` (líneas 120–124)

- **A.** Privado; devuelve la lista de celdas.
- **B.** Exigir exactamente 25 celdas.
- **C.** `m`.
- **D.** `celdas = repo.celdas(m.id())`; `if (celdas.size() != CELDAS_ESPERADAS) throw modeloIncompleto()`.
- **E.** Llamado solo por `matriz` (línea 58).
- **F.** Lista de 25 o `409 MODELO_INCOMPLETO`.
- **G.** 1 celda → `409`.
- **H.** El `modeloId` viene de `modeloVigenteDe(org)`, así que la lectura sin filtro de organización de `celdas` es segura en este camino (H-RIE-01).
- **I.** `RiesgoServiceTest.matrizConMenosDe25CeldasDa409` y `matrizCompletaDevuelve25Celdas`; `RiesgosIT.modeloIncompletoSeRechazaEnMatrizYEvaluacion`.
- **J.** «¿Valida también que el nivel crezca con P e I?» No: la **monotonía** solo la comprueba el script de lectura `R03` (consulta 5).

## 11. `private static ApiException modeloIncompleto()` (líneas 126–128)

- **A.** Privado, estático; **devuelve** (no lanza) la excepción.
- **B.** Un solo lugar para el error `409 MODELO_INCOMPLETO` «El modelo de riesgo vigente no define las 25 combinaciones.».
- **C.** Ninguna.
- **D.** `return new ApiException(HttpStatus.CONFLICT, "MODELO_INCOMPLETO", …)`.
- **E.** Llamado por `celdasCompletas` (línea 122) y por la lambda `lambda$evaluar$0` de `evaluar` (línea 72).
- **F.** Una `ApiException` nueva; quien la recibe la lanza.
- **G.** No aplica.
- **H.** Devolverla en vez de lanzarla permite usarla en `orElseThrow(() -> modeloIncompleto())` y en `throw modeloIncompleto()`.
- **I.** `RiesgoServiceTest.celdaFaltanteDa409ModeloIncompleto` y `matrizConMenosDe25CeldasDa409`.
- **J.** Trivial.

## 12. `private static ModeloResponse aModelo(ModeloFila m)` (líneas 130–133)

- **A.** Privado, estático; devuelve `ModeloResponse`.
- **B.** Convertir la fila en respuesta y los criterios de texto a `JsonNode`.
- **C.** `m`.
- **D.** `new ModeloResponse(m.id(), m.codigo(), m.version(), m.descripcion(), JSON.readTree(m.criteriosProbabilidad()), JSON.readTree(m.criteriosImpacto()), m.vigenteDesde())`. `readTree` analiza el texto; con texto inválido lanzaría una excepción no comprobada de Jackson 3, que terminaría en `500 ERROR_INTERNO`. No ocurre con datos reales porque la columna es `JSONB` (siempre JSON válido) y el `CHECK (jsonb_typeof(…) = 'object')` exige un objeto.
- **E.** Llamado por `modeloVigente` (línea 51) y `matriz` (línea 58).
- **F.** `ModeloResponse`; los criterios se serializan como JSON anidado, no como texto escapado.
- **G.** `'{"1":"p1"}'` → `criteriosProbabilidad: {"1": "p1"}`.
- **H.** El esquema de los criterios es libre (`DEFAULT '{}'`); el backend no lo interpreta, solo lo transporta. El frontend lo convierte en pares valor/texto (`criterios`, `06_FRONTEND.md` §4).
- **I.** `RiesgosIT.modeloYMatrizDevuelven25CeldasConCriteriosYVersion` (`$.criteriosProbabilidad['1'] = "p1"`).
- **J.** «¿Por qué no devolver el texto?» Porque el cliente tendría que analizar un texto dentro del JSON; con `JsonNode` llega como objeto.

## 13. `private static int[] pagina(Integer pagina, Integer tamano)` (líneas 135–143)

- **A.** Privado, estático; devuelve `int[] {pagina, tamano}`.
- **B.** Normalizar y acotar la paginación.
- **C.** `pagina` y `tamano` (pueden ser `null`).
- **D.** `pag = pagina == null ? 0 : pagina`; `tam = tamano == null ? 20 : tamano`. **Condicional** `if (pag < 0 || pag > 100_000 || tam < 1 || tam > TAMANO_MAXIMO)` → `400 FILTRO_INVALIDO` «Filtro invalido: pagina o tamano fuera de rango (tamano maximo 100).». Devuelve `{pag, tam}`.
- **E.** Llamado por `historial` (línea 92) y `porNivel` (línea 103).
- **F.** El par o `400`.
- **G.** `(null, null)` → `{0, 20}`; `(0, 101)` → `400`; `(-1, 10)` → `400`.
- **H.** El tope de 100 000 páginas limita el `OFFSET` máximo a 10 000 000 filas.
- **I.** `RiesgoServiceTest.filtroDeNivelYPaginacionInvalidosDan400`; `RiesgosIT.cuerposYParametrosMalformadosDan400`.
- **J.** «¿Por qué un array y no un record?» Es la solución más corta; un record `Pagina(int, int)` sería más legible. Sin efecto funcional.

## 14. Cierre para la defensa

**Explicación oral (~1 minuto).** «`RiesgoService` aplica las reglas del riesgo. Para evaluar, valida la justificación, bloquea el incidente, exige un único modelo vigente, busca la celda de la probabilidad y el impacto, comprueba que su valor sea P por I e inserta la evaluación con el nivel **de la celda**, junto con su auditoría en la misma transacción. Java nunca decide el nivel: si la base dice que 5 por 5 es BAJO, la respuesta es BAJO. Las lecturas exigen que el incidente sea de la organización de la sesión y los listados paginados leen lista y total de una sola instantánea.»

**Preguntas difíciles.**
1. *¿Qué pasa si la organización tiene dos modelos vigentes?* `409 MODELO_AMBIGUO` en modelo, matriz y evaluación; el listado por nivel sigue funcionando porque no consulta el modelo.
2. *¿Se puede evaluar con un modelo de 24 celdas?* Sí, cualquiera de las 24 existentes; la combinación ausente da `409 MODELO_INCOMPLETO`, pero `GET /matriz` rechaza el modelo entero (H-RIE-04).
3. *¿Por qué `registrarAtomico` y no `registrar`?* Porque una evaluación sin auditoría no debe existir: si la auditoría falla, se revierte todo. `registrar` (transacción propia) es para eventos que deben sobrevivir a un fallo, como un intento de acceso.
4. *¿Quién usa `modelo_riesgo_predeterminado_id`?* Ningún código Java; el servicio usa el modelo vigente (H-RIE-07).

**Errores conceptuales a evitar.**
- Decir que `NIVELES` son umbrales: solo validan el filtro.
- Decir que el modelo devuelto está «aprobado»: está **vigente** en la base.
- Decir que `evaluar` modifica la evaluación anterior: inserta otra.
