# 06_RIESGOS — Pruebas

> Verificado el 2026-11-25 en `main` (`356406a`). **Ninguna de estas pruebas se ejecutó en esta tarea** (no se modificó código; `CLAUDE.md`: «No reejecutar toda la suite solo para documentar»). Se describe el **cuerpo real** de cada caso: preparación, acción, aserciones y defecto que detectaría. Las cifras históricas de ejecución (`RiesgoServiceTest` 13, `RiesgosIT` 19, `riesgos.test.tsx` 14) están en `docs/estado/ESTADO_ACTUAL.md` (líneas 1060 y 1085), no se reproducen aquí como resultado.

| Archivo | Líneas | Casos | Tipo | Requisitos |
|---|---:|---:|---|---|
| `backend/src/test/java/com/incidesec/backend/riesgos/servicio/RiesgoServiceTest.java` | 150 | 13 `@Test` | Unitaria, Mockito, sin Spring ni PostgreSQL | Ninguno (`mvn test`) |
| `backend/src/test/java/com/incidesec/backend/riesgos/RiesgosIT.java` | 308 | 19 `@Test` | Integración HTTP con MockMvc sobre `Incidesec_test` (hereda `seguridad.IntegracionBase`, etiqueta `integration`) | `INCIDESEC_TEST_DB_*` |
| `backend/src/test/java/com/incidesec/backend/seguridad/RbacModulosNuevosIT.java` | 164 | 5 `@Test` (3 tocan riesgos) | Integración RBAC de riesgos, evidencias y organización | `INCIDESEC_TEST_DB_*` |
| `frontend/src/features/riesgos/riesgos.test.tsx` | 232 | 11 declaraciones (14 casos) | Vitest + Testing Library con `fetch` simulado (`simularApi`) | `pnpm test` |

Las IT se autentican con la cabecera `Authorization: Bearer <token>` (modo laboratorio de `SesionCookieFilter`, línea 49), no con la cookie; por eso no envían `X-XSRF-TOKEN` (ver `../01_SEGURIDAD/ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md`). El CSRF del `POST` de evaluación **no** lo ejercita ninguna prueba de este módulo.

## 1. `RiesgoServiceTest` (13 casos)

**Preparación común** (líneas 34–56):
- *mocks* de `RiesgoRepositorio` y `AuditoriaService`; `RiesgoService` real con ellos;
- `UsuarioAutenticado` real con `org` aleatoria;
- `@BeforeEach preparar`: `modeloVigente(org)` → un `ModeloFila` con criterios `"{}"`; `incidenteExiste(org, inc)` y `bloquearIncidente(org, inc)` → `true`; 25 celdas de *fixture* con `valor = p*i`, **todas** con nivel `"CRITICO"` y prioridad 2 (comentario de la línea 48: «el nivel es un dato cualquiera de la "BD"; el servicio no debe recalcularlo»); `celdas(modeloId)` y `celda(modeloId, p, i)` devuelven esas celdas; `insertar(...)` devuelve un id; `porId(org, id)` devuelve una evaluación;
- `contarModelosVigentes` no se prepara: el *mock* devuelve `0`;
- auxiliar `http(ApiException)` → código de estado.

| # | Caso | Acción y aserciones | Defecto que detecta |
|---:|---|---|---|
| 1 | `usaPuntuacionPxIYElNivelDeLaCeldaDelModelo` | `evaluar(4, 5, "  Justificacion  ")` → `insertar(org, inc, modeloId, usuario, 4, 5, 20, "CRITICO", "Justificacion")` y `registrarAtomico(…, "RIESGO_EVALUADO", "evaluacion_riesgo", any, "NIVEL:CRITICO,P:4,I:5")` | Calcular el nivel en Java, no recortar, auditar con otro motivo |
| 2 | `limitesUnoYCincoSonValidos` | `(1,1)` y `(5,5)` → `insertar` con valores 1 y 25 | Error en los extremos |
| 3 | `incidenteInexistenteOAjenoDa404SinEscribir` | Id aleatorio (el *mock* de `bloquearIncidente` devuelve `false`) → `404`; `insertar` nunca | Escribir sin comprobar el incidente |
| 4 | `sinModeloVigenteDa409` | `modeloVigente → vacío`: `evaluar` → `409 MODELO_NO_CONFIGURADO`; `matriz` → `409` | Inventar un modelo por defecto |
| 5 | `celdaFaltanteDa409ModeloIncompleto` | `celda(3,3) → vacío` → `MODELO_INCOMPLETO` | Calcular un nivel para una celda ausente |
| 6 | `matrizConMenosDe25CeldasDa409` | `celdas → 1 celda` → `MODELO_INCOMPLETO` | Devolver matrices incompletas |
| 7 | `masDeUnModeloVigenteDa409Ambiguo` | `contarModelosVigentes → 2` → `MODELO_AMBIGUO` en `matriz` | Elegir uno al azar |
| 8 | `justificacionSoloConControlesDa400SinEscribir` | Justificación `"\u0001"` → `400`; `insertar` nunca | Perder la segunda comprobación del recorte |
| 9 | `matrizCompletaDevuelve25Celdas` | `matriz(actor).celdas().size() == 25` | Filtrar o duplicar celdas |
| 10 | `celdaConValorIncoherenteSeRechaza` | Celda `(2,3)` con valor 7 → `MODELO_INCOHERENTE` | Quitar la defensa `valor == P × I` |
| 11 | `historialYVigenteExigenIncidenteDeLaOrganizacion` | Id de otro incidente → `404` en `historial` y `vigente` | Olvidar `exigirIncidente` |
| 12 | `vigenteSinEvaluacionDa404NoEvaluado` | `vigenteDe → vacío` → `NO_EVALUADO` | Confundir «no evaluado» con «no encontrado» |
| 13 | `filtroDeNivelYPaginacionInvalidosDan400` | `porNivel("EXTREMO")`, `porNivel(null)`, `porNivel("ALTO", 0, 101)` e `historial(…, -1, 10)` → `400` | Límites o lista de niveles mal escritos |

**Lo que no cubre:** `aModelo` con criterios reales (usa `"{}"`), `porNivel` con éxito y la conversión de `null` a los valores por defecto de `pagina`.

## 2. `RiesgosIT` (19 casos)

**Preparación común** (líneas 29–78):
- record privado `Gestor(OrgPrueba, UsuarioPrueba, String token)`; `gestor(org, permisos…)` crea un rol `GESTOR` con esos permisos y un usuario; `completo()` crea una **organización nueva** con `INCIDENTES_LEER`, `INCIDENTES_CREAR`, `RIESGOS_LEER` y `RIESGOS_EVALUAR`;
- `modelo(org, celdas, vigente, nivelFijo[, codigo])` inserta por SQL un modelo (código por defecto `FIXTURE_IT`, versión 1, criterios `{"1":"p1"}` y `{"1":"i1"}`) y las primeras `celdas` celdas con el **fixture** de niveles (≤4 BAJO, ≤9 MEDIO, ≤16 ALTO, resto CRITICO) o un `nivelFijo`, prioridad 1. Javadoc (líneas 23–26): «Los umbrales del modelo son un FIXTURE de prueba (no una decisión aprobada)»;
- `incidente(g)` crea un incidente por `POST /api/incidentes`; `evaluar(g, inc, p, i, just)` envía el `POST` de evaluación.

| # | Caso | Acción y aserciones | Defecto que detecta |
|---:|---|---|---|
| 1 | `sinTokenDa401YSinPermisoDa403` | `GET /matriz` sin token → `401`; con solo `INCIDENTES_LEER` → `403` en `/matriz` y en el `POST`; con solo `RIESGOS_LEER` → `403` en el `POST` | Autorización ausente o mal escrita |
| 2 | `sinModeloVigenteDa409` | `GET /modelo` → `409 MODELO_NO_CONFIGURADO`; el `POST` → `409`; 0 evaluaciones en la base | Escribir sin modelo |
| 3 | `modeloYMatrizDevuelven25CeldasConCriteriosYVersion` | `/modelo` → `version 1`, `criteriosProbabilidad['1'] = "p1"`; `/matriz` → 25 celdas y `modelo.codigo = FIXTURE_IT` | Perder los criterios JSON o el modelo en la matriz |
| 4 | `modeloIncompletoSeRechazaEnMatrizYEvaluacion` | 24 celdas: `/matriz` → `409 MODELO_INCOMPLETO`; evaluar `(5,5)`, la celda ausente → `409` | Rellenar la celda faltante. **No** prueba evaluar una celda existente de ese modelo (H-RIE-04) |
| 5 | `consultaPorNivelExigeRiesgosLeerEIncidentesLeer` | Solo `RIESGOS_LEER` → `GET /incidentes?nivel=ALTO` → `403` | Quitar `INCIDENTES_LEER` (D35) |
| 6 | `dosModelosVigentesDan409Ambiguo` | Dos códigos vigentes (`A_IT`, `B_IT`) → `/matriz` `409 MODELO_AMBIGUO`; el `POST` → `409` | Quitar la regla D37 |
| 7 | `justificacionSoloConControlesDa400` | `"\u0001"` → `400` | Ídem unitaria 8, extremo a extremo |
| 8 | `cuerposYParametrosMalformadosDan400` | `"abc"`, `2.5`, `{no es json` y `[]` como cuerpo → `400`; `{id}` no UUID → `400`; `nivel=alto`, `tamano=101`, `pagina=-1` y `tamano=0` → `400`; 0 evaluaciones | Truncar decimales (D39); aceptar minúsculas; límites |
| 9 | `incidenteEliminadoLogicamenteDa404YNoApareceEnLaConsultaPorNivel` | Evalúa `(4,4)`; marca el incidente con `deleted_at` por SQL; evaluar, historial y vigente → `404`; `nivel=ALTO` → `total 0` | Ignorar el borrado lógico |
| 10 | `historialPaginadoConservaOrdenYTotal` | 3 evaluaciones; página 0 de 2 → `total 3`, 2 elementos, la primera «eval 3»; página 1 → 1 elemento, «eval 1» | Orden o paginación incorrectos |
| 11 | `incidenteSinEvaluacionNoApareceEnLaConsultaPorNivel` | Un incidente sin evaluar: `total 0` en los 4 niveles | Usar `LEFT JOIN` por error |
| 12 | `modeloNoVigenteNoSeUsa` | Modelo con `vigente = false` → `/matriz` `409` | Usar cualquier modelo |
| 13 | `evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion` | `(4,5)` → `valor 20`, `nivel CRITICO`, `evaluadorId` del usuario, justificación recortada, `modeloId` y `versionModelo 1`; 1 evento `RIESGO_EVALUADO` con `entidad_id` = la evaluación | Perder la auditoría o la trazabilidad del modelo |
| 14 | `elNivelSaleDeLaBDNoDeJava` | Modelo con **todas** las celdas `BAJO`; `(5,5)` → `nivel BAJO`, `valor 25` | Calcular el nivel en Java |
| 15 | `limitesValidosEInvalidos` | `(1,1)` y `(5,5)` → `201`; `(0,3)` → `400 VALIDACION_FALLIDA`; `(3,6)`, `(-1,3)`, `"   "`, 4001 caracteres, `"a\u0000b"`, sin `probabilidad` y sin `justificacion` → `400`; exactamente 2 evaluaciones guardadas | Bean Validation incompleta |
| 16 | `reevaluarConservaElHistorialYLaVigenteEsLaUltima` | Sin evaluar → `404 NO_EVALUADO`; `(2,2)` y luego `(5,4)`; vigente → `probabilidad 5`, `CRITICO`; historial → `total 2`, primero «reevaluacion», segundo el id inicial con `BAJO` | Sobrescribir la evaluación anterior |
| 17 | `elHistorialNoSePuedeModificarNiBorrar` | `UPDATE` y `DELETE` por SQL de una evaluación → `DataAccessException` | Perder el trigger `trg_proteger_evaluaciones` |
| 18 | `incidenteInexistenteOAjenoDa404` | A evalúa, lee la vigente y el historial de un incidente de B → `404`; id aleatorio → `404`; el incidente de B sigue con 1 evaluación | Fuga entre organizaciones |
| 19 | `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones` | En A: un incidente `(4,4)` (ALTO) y otro `(4,4)` reevaluado `(1,1)` (BAJO); en B: uno `(4,4)`. A con `ALTO` → `total 1`, el primero; con `BAJO` → el reevaluado; `EXTREMO` y sin `nivel` → `400` | Usar una evaluación antigua o mezclar organizaciones |

**Lo que no cubre:** concurrencia de evaluaciones (no hay hilos; D40), `TRUNCATE`, un modelo con celdas de otra organización (H-RIE-01), `MODELO_INCOHERENTE` real (la base lo impide con `CHECK`, así que solo se prueba en la unitaria), el `403` por CSRF y el caso «solo `RIESGOS_LEER`» en `vigente` e `historial` (H-RIE-06).

## 3. `RbacModulosNuevosIT` (5 casos; 3 tocan riesgos)

Usa `RIESGOS_LEER` y `RIESGOS_EVALUAR` dentro de la lista `NUEVOS` (línea 32), junto con los permisos de evidencias y organización.

| Caso | Qué comprueba de riesgos |
|---|---|
| `elCatalogoOfreceLosPermisosNuevosAQuienPuedeLeerRoles` | `GET /api/admin/permisos` contiene `RIESGOS_LEER` y `RIESGOS_EVALUAR`, y el catálogo tiene `Permisos.CATALOGO.size()` elementos |
| `nuevoPermisoSeAsignaPorRolSeReflejaEnMeYSeRevocaDeInmediatoSinNuevoLogin` | Un operador con `ORGANIZACION_CONFIGURAR` y `EVIDENCIAS_LEER` recibe `403` en `GET /api/riesgos/modelo` (línea 83): solo tiene lo asignado |
| `nadieConcedeLosPermisosNuevosQueNoPosee` | Un gestor de roles sin los permisos nuevos no puede crear un rol con `RIESGOS_LEER` ni con `RIESGOS_EVALUAR` (`403 ELEVACION_NO_PERMITIDA`), y los intentos se auditan como `ESCALADA_DENEGADA` |
| `sinPermisoLosEndpointsDeLosModulosNuevosDan403YSinTokenDan401` | Usuario sin permisos: `403` en `GET /modelo`, `GET /matriz` y `POST …/evaluaciones` con cuerpo válido; sin token, `401` en `GET /modelo` |
| `elRolAdminSigueProtegidoAunqueQuienLoIntenteTengaTodoElCatalogo` | No es específico de riesgos |

## 4. `riesgos.test.tsx` (11 declaraciones, 14 casos)

**Preparación común** (líneas 1–60): `simularApi` sustituye `fetch` por rutas simuladas con el **contrato real** de `RiesgoController` (comentario de la línea 6: «NO son pruebas contra Spring Boot»); un modelo `MOD-PRUEBA` v2 con criterios de probabilidad como **objeto** y de impacto como **lista**; 25 celdas con un nivel de prueba (`nivelDe`); `entrar(permisos, extra, ruta, titulo)` inicia sesión en la interfaz y navega; `aEnglish` cambia el idioma.

**`describe('pantalla de riesgos')`** (5):
1. *sin RIESGOS_LEER no hay enlace de menú, la ruta da 403 y no se llama a la API de riesgos*: ninguna llamada a `/api/riesgos`.
2. *con lectura muestra el modelo, la matriz 5x5 con nivel en texto y la nota oficial*: región «Modelo vigente» con `MOD-PRUEBA`, la descripción, `1: Muy baja` y `5: Catastrófico`; tabla con 6 encabezados de columna, 5 de fila y 25 celdas, una con «25 … Crítico»; la nota «lo calcula el servidor con el modelo vigente (MOD-PRUEBA, versión 2)» y «ningún modelo se presenta aquí como aprobado»; la lista se pide con `nivel=CRITICO`.
3. *MODELO_NO_CONFIGURADO muestra un estado vacío claro en español e inglés, sin error genérico*: texto del estado vacío, ningún `alert`, ninguna tabla, **ninguna** llamada a `GET /api/riesgos/incidentes`; en inglés «There is no risk model configured for this organization».
4. *filtra por nivel y pagina con el estado en la URL*: cambiar a `ALTO` pone `?nivel=ALTO`; «Siguiente» pone `?nivel=ALTO&pagina=1` y el enlace del incidente apunta a `/incidentes/i-11`.
5. *un error de la lista se explica y ofrece reintentar*: `500` con correlación `ref-5` → mensaje y referencia visibles; «Reintentar» recupera la lista.

**`describe('riesgo en el detalle del incidente')`** (6 declaraciones, 9 casos):
6. *sin RIESGOS_LEER no hay panel ni llamadas a riesgos*.
7. *solo lectura: muestra evaluación vigente e historial, sin formulario*: «Alto», «Probabilidad 3 × Impacto 3 = 9», «MOD-PRUEBA v2 … Evaluó abcdef12», la justificación; el historial con «Primera valoración» y «Medio»; sin formulario ni botón.
8. *sin evaluación (404 NO_EVALUADO) muestra "Sin evaluación todavía", no un error*.
9. *con RIESGOS_EVALUAR valida, envía solo {probabilidad, impacto, justificacion} y refresca sin recargar*: opciones con criterios (`3 — Media`, `4 — Mayor`); enviar vacío da 3 «Este campo es obligatorio.» y ningún `POST`; tras completar, el contador «8 / 4000», «Evaluación registrada.», el cuerpo exacto `{probabilidad: 4, impacto: 5, justificacion: "Escalado"}` **sin** `organizacionId`, la vigente pasa a «Crítico» y se pidió 2 veces.
10. *traduce el error %i %s al evaluar* (`it.each`, 4 casos): `409 MODELO_NO_CONFIGURADO`, `404 NO_ENCONTRADO`, `403 ACCESO_DENEGADO` y `400 VALIDACION_FALLIDA` muestran el texto traducido y **nunca** «texto del servidor».
11. *cambia de idioma sin recargar y conserva los datos*: en inglés, «Risk assessment», «High», «Probability 3 × Impact 3 = 9», la justificación del servidor sin traducir y el borrador «borrador» conservado.

(Hay 11 declaraciones, 5 + 6; el `it.each` aporta 4 casos, así que el total es 5 + 5 + 4 = 14.)

**Pruebas de otros archivos que tocan riesgos:** `features/auth/rbac.test.tsx` (línea 54, la URL manual da 403 sin llamar a la API; líneas 172–178, `descartarCacheNoAutorizada` borra la caché `['riesgos','modelo']` cuando el perfil vigente ya no tiene `RIESGOS_LEER`) y `features/auth/auth.test.tsx` (línea 252, navega a `/riesgos`). No se describen aquí.

## 5. Postman

Carpeta `8d. Riesgos - evaluacion y matriz 5x5 …` de `backend/postman/IncideSec.postman_collection.json` (línea 4157): 18 peticiones (modelo, matriz, evaluar, vigente, reevaluar, historial, por nivel, 5 casos `400`, 2 de `403`, `401` y 3 de otra organización `404`). **No ejecutada** (`ESTADO_ACTUAL.md` línea 1085). Requiere un modelo vigente en la organización, que hoy no existe.

## 6. Qué significan estas pruebas

- **Existen** y están descritas una por una. **No se ejecutaron en esta tarea.**
- No hay **medición de cobertura** de código con ninguna herramienta.
- **VALIDADO real: NO** (sin navegador real, sin modelo real cargado y sin Postman ejecutada).

## 7. Cierre para la defensa

**Explicación oral (~1 minuto).** «El módulo tiene trece pruebas unitarias del servicio con *mocks*, diecinueve de integración que recorren la API real contra `Incidesec_test` con un modelo de *fixture*, tres casos de RBAC en una prueba compartida y catorce casos de interfaz con la API simulada. La más importante es `elNivelSaleDeLaBDNoDeJava`: carga una matriz donde todo es BAJO y comprueba que 5 por 5 devuelve BAJO, así que el nivel no puede venir de un cálculo en Java. Otras comprueban el aislamiento entre organizaciones, el historial inmutable y que un decimal no se trunca. No hay pruebas de concurrencia y ninguna se ejecutó en esta tarea.»

**Preguntas difíciles.**
1. *¿Las pruebas usan los umbrales propuestos?* No: usan un *fixture* declarado como tal; los umbrales no están aprobados.
2. *¿Cómo sabes que el bloqueo `FOR UPDATE` funciona?* No hay una prueba automatizada de concurrencia; se apoya en la semántica de PostgreSQL (D36, D40).
3. *¿Las pruebas del frontend prueban el backend?* No; usan respuestas simuladas con el contrato real.
4. *¿Qué hueco de prueba es más relevante?* Evaluar una celda existente de un modelo incompleto (H-RIE-04) y leer la vigente con solo `RIESGOS_LEER` (H-RIE-06).

**Errores conceptuales a evitar.**
- Presentar los recuentos de `ESTADO_ACTUAL.md` como ejecutados en esta tarea.
- Confundir prueba existente, prueba ejecutada y validación real.
