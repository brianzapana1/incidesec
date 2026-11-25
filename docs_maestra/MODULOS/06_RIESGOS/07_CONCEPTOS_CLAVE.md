# 06_RIESGOS — Conceptos clave (para un estudiante que parte de cero)

> Cada concepto que aparece en negrita en `ARCHIVOS/` se explica aquí con diez puntos: **1** definición sencilla, **2** definición técnica, **3** analogía, **4** problema que resuelve, **5** aplicación en IncideSec, **6** por qué se eligió, **7** funcionamiento interno, **8** alternativas, **9** qué pasaría si faltara y **10** cómo defenderlo. Verificado contra el código el 2026-11-25 (`356406a`). **No se consultaron fuentes externas** en esta tarea: las definiciones técnicas describen el comportamiento estándar de Java, Spring, PostgreSQL y React tal como lo usa el código; lo no comprobado se marca POR_VERIFICAR. Algunos conceptos generales (C-04 a C-08, C-14 a C-21) también están en `../08_AGENTES/07_CONCEPTOS_CLAVE.md`; aquí se repiten aplicados a este módulo para que el documento se lea solo.

## C-01. Riesgo, probabilidad, impacto y matriz 5×5

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El riesgo de un incidente combina cuán probable es que cause daño y cuánto daño causaría |
| 2 | Técnica | Puntuación ordinal R = P × I con P e I en una escala 1–5; cada una de las 25 combinaciones se asigna a un nivel (BAJO, MEDIO, ALTO, CRITICO) y a una prioridad |
| 3 | Analogía | Un semáforo de urgencias médicas: gravedad por probabilidad de empeorar |
| 4 | Problema | Comparar y priorizar incidentes con un criterio común, no por intuición |
| 5 | En IncideSec | RF-07 (evaluación) y RF-08 (matriz), `RiesgoService.evaluar` y `matriz`; tabla `matriz_riesgo_celdas` |
| 6 | Por qué | Es simple de explicar a una MYPE y se puede ajustar por versión |
| 7 | Interno | Java calcula P × I solo para comprobar la celda; el **nivel** lo da la fila de la celda |
| 8 | Alternativas | Escalas 3×3 o 4×4; fórmulas ponderadas; métodos cuantitativos (pérdida esperada) |
| 9 | Si faltara | Cada evaluador usaría su propio criterio; no habría lista por nivel |
| 10 | Defensa | «La fórmula es fija, los umbrales no: viven en la base, versionados, y todavía no están aprobados» |

## C-02. Modelo de riesgo versionado y vigente

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Un «reglamento» de cómo se clasifica el riesgo, con número de versión, del que solo uno está en uso |
| 2 | Técnica | Fila de `modelos_riesgo` identificada por `(organizacion_id, codigo, version_modelo)` con `vigente BOOLEAN`; un índice único parcial impide dos vigentes del mismo código |
| 3 | Analogía | Ediciones de un reglamento: la nueva rige desde una fecha; las sanciones antiguas citan la edición con que se dictaron |
| 4 | Problema | Cambiar umbrales sin alterar evaluaciones pasadas |
| 5 | En IncideSec | `RiesgoService.modeloVigenteDe`; `EvaluacionResponse.versionModelo`; R01 carga y R02 activa |
| 6 | Por qué | Trazabilidad académica: cada evaluación dice con qué versión se hizo |
| 7 | Interno | R02 pone `vigente = FALSE` a las demás versiones del código y `TRUE` a la pedida, en una transacción |
| 8 | Alternativas | Umbrales en `application.properties` (no versionados); umbrales en código (exigen recompilar, D33) |
| 9 | Si faltara | Un cambio de umbrales reinterpretaría el historial |
| 10 | Defensa | «"Vigente" es un dato de la base; "aprobado" es una decisión académica que aún no existe» |

## C-03. Historial solo de inserción (*append-only*) y vigencia derivada

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Nunca se corrige una evaluación: se añade otra |
| 2 | Técnica | La tabla solo recibe `INSERT`; la fila «vigente» es la de mayor `evaluada_at` |
| 3 | Analogía | Un libro de actas: no se borra, se escribe una nueva acta |
| 4 | Problema | Que alguien reescriba la historia de un incidente |
| 5 | En IncideSec | `RiesgoRepositorio.insertar`, `vigenteDe` (`ORDER BY evaluada_at DESC, id LIMIT 1`), trigger `trg_proteger_evaluaciones` |
| 6 | Por qué | Auditoría y trazabilidad (Javadoc de `RiesgoService`) |
| 7 | Interno | Sin columna «vigente»: no hay que actualizar la anterior al insertar la nueva |
| 8 | Alternativas | Columna `es_vigente` actualizada (exige `UPDATE`); tabla de versiones con `valido_hasta` |
| 9 | Si faltara | Reevaluar borraría el criterio anterior |
| 10 | Defensa | «`reevaluarConservaElHistorialYLaVigenteEsLaUltima` lo prueba» |

## C-04. `JdbcTemplate`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Herramienta de Spring para ejecutar SQL escrito a mano sin código repetitivo |
| 2 | Técnica | Clase de `spring-jdbc` que obtiene la conexión (la de la transacción en curso), prepara la sentencia, enlaza parámetros, recorre el `ResultSet`, cierra recursos y traduce `SQLException` a `DataAccessException` |
| 3 | Analogía | Un camarero que se encarga de la cocina: tú pides el plato |
| 4 | Problema | El JDBC puro exige abrir y cerrar recursos en cada consulta |
| 5 | En IncideSec | `RiesgoRepositorio`: `query`, `queryForObject`, `queryForList` |
| 6 | Por qué | D32: JSONB, `LATERAL`, `FOR UPDATE` y claves compuestas; sin entidades JPA |
| 7 | Interno | Dentro de un método `@Transactional` todas las sentencias usan la misma conexión |
| 8 | Alternativas | JPA/Hibernate, Spring Data JDBC, jOOQ, MyBatis |
| 9 | Si faltara | JDBC puro o entidades JPA |
| 10 | Defensa | «El coste, reconocido en D32, es que `ddl-auto=validate` no revisa estas tablas» |

## C-05. `RowMapper`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Receta para convertir una fila de la base en un objeto |
| 2 | Técnica | Interfaz funcional `T mapRow(ResultSet rs, int rowNum)` |
| 3 | Analogía | Un molde de fichas |
| 4 | Problema | Repetir la lectura columna a columna |
| 5 | En IncideSec | `EVAL` (12 columnas) y tres lambdas más (`ModeloFila`, `CeldaResponse`, `IncidenteRiesgoResumen`) |
| 6 | Por qué | `EVAL` lo comparten `porId`, `vigenteDe` e `historial` |
| 7 | Interno | Cada lambda se compila como un método sintético (`lambda$static$0`, `lambda$modeloVigente$1`…) |
| 8 | Alternativas | `DataClassRowMapper` por nombre |
| 9 | Si faltara | Lecturas repetidas |
| 10 | Defensa | «Las celdas se leen por posición; el resto, por nombre: misma corrección, distinto estilo» |

## C-06. Sentencia preparada y parámetros `?`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El SQL y los datos viajan por separado |
| 2 | Técnica | `PreparedStatement` con marcadores `?` enlazados por posición |
| 3 | Analogía | Un formulario con casillas |
| 4 | Problema | **Inyección SQL** |
| 5 | En IncideSec | Todas las sentencias; `nivel` va como `?`, nunca concatenado |
| 6 | Por qué | Defensa estándar |
| 7 | Interno | `JdbcTemplate` llama a `setObject` por argumento |
| 8 | Alternativas | Escapar a mano (frágil) |
| 9 | Si faltara | `nivel=ALTO' OR '1'='1` podría alterar la consulta |
| 10 | Defensa | «Solo se concatenan constantes (`EVAL_SELECT`, `POR_NIVEL`)» |

## C-07. Bloque de texto (*text block*)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una cadena de varias líneas entre `"""` |
| 2 | Técnica | Literal de Java 15+ que conserva saltos de línea y elimina la sangría común |
| 3 | Analogía | Pegar un párrafo tal cual |
| 4 | Problema | SQL largo ilegible con `+` |
| 5 | En IncideSec | `EVAL_SELECT`, `POR_NIVEL` y las consultas de `modeloVigente`, `celdas` e `insertar` |
| 6 | Por qué | Legibilidad |
| 7 | Interno | El compilador lo convierte en una constante `String` |
| 8 | Alternativas | Concatenación; archivos `.sql` |
| 9 | Si faltara | Errores de espacios entre fragmentos |
| 10 | Defensa | «No cambia la seguridad» |

## C-08. `SELECT … FOR UPDATE`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Leer una fila y reservarla hasta terminar |
| 2 | Técnica | Bloqueo de fila exclusivo hasta `COMMIT` o `ROLLBACK`; quien pida el mismo bloqueo espera |
| 3 | Analogía | Sacar un expediente del archivo |
| 4 | Problema | Dos evaluaciones del mismo incidente que confirman en orden distinto al de su hora |
| 5 | En IncideSec | `RiesgoRepositorio.bloquearIncidente` (D36) |
| 6 | Por qué | Serializar por incidente, no por tabla |
| 7 | Interno | La segunda transacción espera y luego continúa con una hora posterior (C-09) |
| 8 | Alternativas | `pg_advisory_xact_lock` por incidente; `SERIALIZABLE` |
| 9 | Si faltara | La «vigente» podría no ser la última confirmada |
| 10 | Defensa | «Sin prueba de concurrencia automatizada; se apoya en la semántica de PostgreSQL» |

## C-09. `clock_timestamp()` frente a `now()`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Dos relojes: la hora real y la hora en que empezó la transacción |
| 2 | Técnica | En PostgreSQL, `now()` es el instante de inicio de la transacción; `clock_timestamp()` cambia en cada llamada |
| 3 | Analogía | La hora en que entraste a la cola frente a la hora en que te atendieron |
| 4 | Problema | Tras esperar un bloqueo, `now()` daría una hora anterior a la de quien terminó antes |
| 5 | En IncideSec | `RiesgoRepositorio.insertar` |
| 6 | Por qué | Que `evaluada_at` siga el orden de confirmación (D36) |
| 7 | Interno | Se evalúa al ejecutar el `INSERT`, después de obtener el bloqueo |
| 8 | Alternativas | Una secuencia numérica para ordenar |
| 9 | Si faltara | Vigente incorrecta en evaluaciones concurrentes |
| 10 | Defensa | «El `DEFAULT now()` de la columna no se usa: el `INSERT` lo sustituye» |

## C-10. Aislamiento `REPEATABLE_READ` (instantánea)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Todas las lecturas de la transacción ven la base «congelada» en el mismo momento |
| 2 | Técnica | Nivel de aislamiento en el que PostgreSQL toma una instantánea en la primera sentencia y la usa hasta el final |
| 3 | Analogía | Fotografiar la pizarra y contar sobre la foto |
| 4 | Problema | Que el `total` y la lista de una página no coincidan |
| 5 | En IncideSec | `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` en `historial` y `porNivel` (D40) |
| 6 | Por qué | Coherencia barata en lecturas |
| 7 | Interno | Con READ COMMITTED (por defecto) cada sentencia toma su propia instantánea |
| 8 | Alternativas | Una sola consulta con `count(*) OVER ()` |
| 9 | Si faltara | Totales que no cuadran con la página |
| 10 | Defensa | «Solo lectura: no hay riesgo de errores de serialización al escribir» |

## C-11. `JOIN LATERAL`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Por cada fila de una tabla, ejecutar una subconsulta que puede mirar esa fila |
| 2 | Técnica | Subconsulta en el `FROM` que referencia columnas de las tablas anteriores; con `LIMIT 1` obtiene «la última de cada grupo» |
| 3 | Analogía | Por cada alumno, buscar su último examen |
| 4 | Problema | Filtrar por el nivel de la **última** evaluación de cada incidente |
| 5 | En IncideSec | `POR_NIVEL` en `porNivel` y `contarPorNivel` |
| 6 | Por qué | Devuelve todas las columnas de esa fila, no solo la fecha máxima |
| 7 | Interno | PostgreSQL evalúa la subconsulta por incidente usando `ix_evaluaciones_incidente_fecha` |
| 8 | Alternativas | `DISTINCT ON`; `row_number() OVER (PARTITION BY …)` |
| 9 | Si faltara | Un incidente reevaluado aparecería en dos niveles |
| 10 | Defensa | «`consultaPorNivelUsaLaEvaluacionVigente…` lo prueba» |

## C-12. `JSONB` y `JsonNode`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Guardar un documento JSON en una columna y devolverlo como objeto |
| 2 | Técnica | `JSONB` es JSON binario validado por PostgreSQL; `JsonNode` es el árbol JSON genérico de Jackson (3, paquete `tools.jackson`) |
| 3 | Analogía | Una carpeta con fichas de formato libre |
| 4 | Problema | Criterios de probabilidad e impacto sin una estructura fija |
| 5 | En IncideSec | `criterios_*`; `::text` en `modeloVigente` y `JSON.readTree` en `aModelo` |
| 6 | Por qué | La propuesta de criterios no está aprobada; su forma puede cambiar |
| 7 | Interno | `CHECK (jsonb_typeof(…) = 'object')`; el frontend lo aplana con `criterios` |
| 8 | Alternativas | Tablas de criterios con columnas fijas |
| 9 | Si faltara | Habría que migrar el esquema para cambiar un texto |
| 10 | Defensa | «El backend transporta el JSON sin interpretarlo; React lo muestra como texto escapado» |

## C-13. Clave foránea compuesta y FK de cinco columnas

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una referencia que exige que ambos registros coincidan en varias columnas |
| 2 | Técnica | `FOREIGN KEY (a, b, …) REFERENCES t(a, b, …)` sobre un `UNIQUE` del destino |
| 3 | Analogía | Una factura que debe citar cliente **y** sucursal |
| 4 | Problema | Mezclar organizaciones; guardar un nivel que no es el de la celda |
| 5 | En IncideSec | `(organizacion_id, incidente_id | modelo_id | evaluador_id)` y `(modelo_id, probabilidad, impacto, valor, nivel) → matriz_riesgo_celdas` |
| 6 | Por qué | **Defensa en profundidad**: la base protege aunque Java falle |
| 7 | Interno | PostgreSQL busca la tupla en el índice único del destino al insertar |
| 8 | Alternativas | FK simples y comprobación en Java |
| 9 | Si faltara | Un error de código podría guardar un nivel inventado |
| 10 | Defensa | «El nivel lo exige la base, no un `if`» |

## C-14. Restricción `CHECK`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una regla que cada fila debe cumplir |
| 2 | Técnica | Expresión booleana evaluada en cada `INSERT`/`UPDATE` de la fila |
| 3 | Analogía | Un control de calidad en la línea de montaje |
| 4 | Problema | Datos imposibles (valor ≠ P × I, nivel desconocido, P = 7) |
| 5 | En IncideSec | `valor = probabilidad * impacto`, `nivel IN (…)`, `BETWEEN 1 AND 5`, `btrim(justificacion) <> ''` |
| 6 | Por qué | Barato y declarativo |
| 7 | Interno | Solo ve la fila nueva; no compara con otras filas |
| 8 | Alternativas | Triggers |
| 9 | Si faltara | `MODELO_INCOHERENTE` sería alcanzable con datos reales |
| 10 | Defensa | «Java repite la comprobación de P × I como segunda red» |

## C-15. Índice único parcial

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | «No repetir», pero solo entre algunas filas |
| 2 | Técnica | `CREATE UNIQUE INDEX … WHERE <condición>` |
| 3 | Analogía | Una sola matrícula activa por alumno |
| 4 | Problema | Dos versiones vigentes del mismo modelo |
| 5 | En IncideSec | `ux_modelos_riesgo_vigente (organizacion_id, codigo) WHERE vigente` |
| 6 | Por qué | Las versiones antiguas siguen existiendo |
| 7 | Interno | Solo indexa las filas con `vigente = TRUE` |
| 8 | Alternativas | Índice por organización (impediría dos códigos vigentes) |
| 9 | Si faltara | R02 podría dejar dos versiones vigentes |
| 10 | Defensa | «No impide dos códigos distintos: eso lo resuelve `MODELO_AMBIGUO` (D37)» |

## C-16. Trigger PL/pgSQL y `TRUNCATE`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Código que la base ejecuta sola ante un cambio |
| 2 | Técnica | `CREATE TRIGGER … BEFORE UPDATE OR DELETE … FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()`; la función hace `RAISE EXCEPTION` |
| 3 | Analogía | Una alarma que impide abrir una vitrina |
| 4 | Problema | Modificar o borrar evaluaciones por SQL |
| 5 | En IncideSec | `trg_proteger_evaluaciones` (V1); R06 propone uno por sentencia para `TRUNCATE` |
| 6 | Por qué | Cubre a cualquier escritor, no solo a la aplicación |
| 7 | Interno | Un trigger por fila no se dispara con `TRUNCATE`, que no recorre filas |
| 8 | Alternativas | Permisos (`REVOKE UPDATE, DELETE, TRUNCATE`) al rol de la aplicación |
| 9 | Si faltara | El historial no sería inmutable |
| 10 | Defensa | «Un superusuario puede desactivarlo; la defensa completa incluye privilegios mínimos» |

## C-17. Transacción declarativa (`@Transactional`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Todo o nada |
| 2 | Técnica | El *proxy* de Spring abre la transacción antes del método y confirma o revierte al salir (revierte con excepciones no comprobadas) |
| 3 | Analogía | Una transferencia bancaria |
| 4 | Problema | Evaluación guardada sin su auditoría |
| 5 | En IncideSec | `evaluar` (lectura y escritura), los demás `readOnly = true` |
| 6 | Por qué | Coherencia entre `evaluaciones_riesgo` y `eventos_auditoria` |
| 7 | Interno | Los métodos privados se ejecutan dentro de la transacción del público que los llama |
| 8 | Alternativas | `TransactionTemplate` programático |
| 9 | Si faltara | Datos a medias tras un error |
| 10 | Defensa | «`readOnly` documenta la intención; su efecto con JDBC está POR_VERIFICAR» |

## C-18. Autorización por método (`@PreAuthorize`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Antes de ejecutar, comprobar si el usuario tiene el permiso |
| 2 | Técnica | Expresión SpEL (`hasAuthority('PERM_RIESGOS_LEER') and …`) evaluada por el *proxy* de seguridad de métodos |
| 3 | Analogía | Un guardia en cada puerta |
| 4 | Problema | Acceso a datos sin permiso |
| 5 | En IncideSec | Los 6 métodos de `RiesgoController`; `porNivel` exige dos |
| 6 | Por qué | **Mínimo privilegio** (D34, D35) |
| 7 | Interno | `SesionAutenticador` (línea 74) carga los permisos de la base en cada petición con prefijo `PERM_` |
| 8 | Alternativas | Reglas por URL en `SecurityConfig` |
| 9 | Si faltara | Cualquier usuario autenticado evaluaría riesgos |
| 10 | Defensa | «Se revoca al instante: `RbacModulosNuevosIT` lo prueba sin nuevo inicio de sesión» |

## C-19. Bean Validation y escape Unicode `\u0000`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Reglas de forma declaradas sobre los campos |
| 2 | Técnica | Anotaciones `jakarta.validation` evaluadas por Spring MVC con `@Valid`; un fallo produce `MethodArgumentNotValidException` → `400 VALIDACION_FALLIDA` |
| 3 | Analogía | Un formulario que no se acepta incompleto |
| 4 | Problema | Probabilidad 7, justificación vacía, NUL en el texto |
| 5 | En IncideSec | `EvaluarRequest`: `@NotNull @Min(1) @Max(5)`, `@NotBlank @Size(max = 4000) @Pattern(regexp = "[^\u0000]*")` |
| 6 | Por qué | Rechazar pronto, sin tocar la base |
| 7 | Interno | `\u0000` es un **escape Unicode** que el compilador de Java sustituye por el carácter NUL antes de analizar el código; `@NotBlank` usa `Character.isWhitespace`, que no trata `\u0001` como espacio (por eso el servicio vuelve a recortar) |
| 8 | Alternativas | Validar a mano en el servicio |
| 9 | Si faltara | Errores de la base (`500` o `409`) en vez de `400` claros |
| 10 | Defensa | «Tres capas: DTO, servicio y `CHECK`» |

## C-20. Record de Java y miembros implícitos

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una clase solo de datos que el compilador completa |
| 2 | Técnica | `record` genera campos `final`, constructor canónico, accesores, `equals`, `hashCode` y `toString` |
| 3 | Analogía | Un formulario impreso: solo casillas |
| 4 | Problema | Código repetitivo de los DTO |
| 5 | En IncideSec | 6 records de `RiesgoDtos` y `RiesgoRepositorio.ModeloFila` |
| 6 | Por qué | `CLAUDE.md`: «DTO (records)» |
| 7 | Interno | `javap -p` muestra los miembros generados; no se cuentan como métodos escritos |
| 8 | Alternativas | Clases con Lombok |
| 9 | Si faltara | Getters y constructores a mano |
| 10 | Defensa | «45 accesores generados, ninguno escrito» |

## C-21. Inyección por constructor

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Recibir las herramientas al nacer |
| 2 | Técnica | Spring crea el *bean* pasando sus dependencias al único constructor |
| 3 | Analogía | Un técnico que llega con su caja de herramientas |
| 4 | Problema | Dependencias ocultas o nulas |
| 5 | En IncideSec | Los constructores de repositorio, servicio y controlador |
| 6 | Por qué | Campos `final`; pruebas con *mocks* sin Spring |
| 7 | Interno | Con un solo constructor no hace falta `@Autowired` |
| 8 | Alternativas | Inyección en campo |
| 9 | Si faltara | `RiesgoServiceTest` necesitaría el contexto de Spring |
| 10 | Defensa | «`new RiesgoService(mock, mock)`» |

## C-22. Auditoría atómica (`registrarAtomico` frente a `registrar`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El registro de «quién hizo qué» se guarda junto con la acción, o no se guarda ninguno |
| 2 | Técnica | `AuditoriaService.registrarAtomico` participa en la transacción del llamador; `registrar` usa `REQUIRES_NEW` y sobrevive a un `ROLLBACK` |
| 3 | Analogía | Firmar el acta en el mismo acto que se decide |
| 4 | Problema | Evaluaciones sin rastro o rastros de evaluaciones que no existen |
| 5 | En IncideSec | `RiesgoService.evaluar`: `"RIESGO_EVALUADO"`, motivo `NIVEL:…,P:…,I:…` |
| 6 | Por qué | Una operación administrativa exitosa siempre queda auditada |
| 7 | Interno | El motivo se valida con `[A-Za-z0-9_,:. -]{1,300}`; la justificación libre no entra |
| 8 | Alternativas | Auditoría por trigger en la base |
| 9 | Si faltara | Sin trazabilidad de quién evaluó |
| 10 | Defensa | «`evaluarGuarda…` cuenta exactamente un evento con el id de la evaluación» |

## C-23. Respuesta `404` uniforme

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Decir «no existe» aunque exista en otra empresa |
| 2 | Técnica | Mismo código y mensaje para inexistente, ajeno y eliminado lógicamente |
| 3 | Analogía | El conserje que no confirma si un vecino vive en el edificio |
| 4 | Problema | Enumerar recursos de otra organización |
| 5 | En IncideSec | `exigirIncidente`, `bloquearIncidente` → `ApiException.noEncontrado("Incidente")` |
| 6 | Por qué | Regla de `CLAUDE.md`: «Recurso de otra organización: 404» |
| 7 | Interno | La consulta filtra por la organización de la sesión |
| 8 | Alternativas | `403` (revela existencia) |
| 9 | Si faltara | Fuga de información |
| 10 | Defensa | «`NO_EVALUADO` también es 404, pero solo tras comprobar que el incidente es propio» |

## C-24. Paginación `LIMIT … OFFSET`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Pedir los resultados por páginas |
| 2 | Técnica | `LIMIT tamano OFFSET pagina × tamano`, con total aparte |
| 3 | Analogía | Páginas de un libro |
| 4 | Problema | Respuestas enormes |
| 5 | En IncideSec | `historial` y `porNivel`; `tamano` 1–100, `pagina` 0–100 000 |
| 6 | Por qué | Simple y suficiente para el volumen esperado |
| 7 | Interno | PostgreSQL lee y descarta las filas del `OFFSET` |
| 8 | Alternativas | Paginación por clave (*keyset*) |
| 9 | Si faltara | Riesgo de agotar memoria |
| 10 | Defensa | «El tope evita `OFFSET` gigantes» |

## C-25. Script `psql` con guardas (`\gset`, `\if`, `set_config`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Un script que se niega a ejecutarse en la base equivocada |
| 2 | Técnica | `SELECT current_database() = 'Incidesec_test' AS bd_ok \gset` guarda el resultado en una variable de `psql`; `\if :bd_ok … \else \quit \endif` aborta; `set_config('riesgos.org_id', :'org_id', true)` copia la variable a un parámetro local de la transacción, legible en `DO $$` con `current_setting` |
| 3 | Analogía | Una llave que solo abre una puerta |
| 4 | Problema | Cargar datos de prueba en `incidesec_dev` por error |
| 5 | En IncideSec | R01, R02, R04 y R06 |
| 6 | Por qué | D41 y la regla «`incidesec_dev`: NO escribir» |
| 7 | Interno | `psql` no interpola variables dentro de `$…$`; de ahí `set_config` |
| 8 | Alternativas | Guardas en un *wrapper* PowerShell |
| 9 | Si faltara | Riesgo de escribir en la base de desarrollo |
| 10 | Defensa | «Los scripts están preparados y no ejecutados» |

## C-26. Caché de consultas e invalidación (TanStack Query)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El navegador recuerda respuestas y las pide de nuevo cuando cambian |
| 2 | Técnica | `useQuery` con una clave; `useMutation` + `invalidateQueries` marca claves como obsoletas y las relee |
| 3 | Analogía | Una pizarra que se borra cuando llega un aviso |
| 4 | Problema | Ver datos viejos tras evaluar |
| 5 | En IncideSec | `useEvaluar` invalida `['riesgos']` y `['incidentes','acciones',id]`; `retry` no repite 4xx |
| 6 | Por qué | Refrescar sin recargar la página |
| 7 | Interno | `keepPreviousData` muestra la página anterior mientras llega la siguiente |
| 8 | Alternativas | Estado manual con `useEffect` |
| 9 | Si faltara | Había que recargar para ver la evaluación |
| 10 | Defensa | «La prueba cuenta 2 lecturas de la vigente: antes y después de evaluar» |

## C-27. Validación en el cliente con Zod

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Avisar del error antes de enviar |
| 2 | Técnica | Esquema `z.object` integrado con `react-hook-form` mediante `zodResolver` |
| 3 | Analogía | Revisar el formulario antes de entregarlo |
| 4 | Problema | Viajes inútiles al servidor |
| 5 | En IncideSec | `evaluacionSchema` |
| 6 | Por qué | Usabilidad |
| 7 | Interno | Los mensajes son claves de i18n |
| 8 | Alternativas | Validación HTML nativa (`noValidate` la desactiva aquí) |
| 9 | Si faltara | Errores solo tras el `400` |
| 10 | Defensa | «No es seguridad: la seguridad está en el servidor» |

## C-28. Texto e icono, no solo color (accesibilidad) e i18n

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El nivel se lee, no solo se ve por su color |
| 2 | Técnica | `NivelBadge` combina icono `aria-hidden` y texto traducido; la matriz es una `<table>` con `<caption>` y encabezados `scope` |
| 3 | Analogía | Un semáforo con la palabra «PARE» |
| 4 | Problema | Personas daltónicas o lectores de pantalla |
| 5 | En IncideSec | `NivelBadge`, `MatrizRiesgo`; textos en `es.ts`/`en.ts` (clave `risk`) |
| 6 | Por qué | Regla del proyecto: ningún texto fuera de `src/i18n/locales` |
| 7 | Interno | `t('risk.levels.' + nivel, { defaultValue: nivel })` |
| 8 | Alternativas | Solo color |
| 9 | Si faltara | Información inaccesible |
| 10 | Defensa | «La prueba busca la celda por el texto "25 … Crítico"» |

## C-29. `Optional`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una caja que puede estar vacía |
| 2 | Técnica | `java.util.Optional<T>`; `orElseThrow(proveedor)` lanza si está vacía |
| 3 | Analogía | Un casillero que puede no tener carta |
| 4 | Problema | `NullPointerException` por «no hay fila» |
| 5 | En IncideSec | `modeloVigente`, `celda`, `porId`, `vigenteDe` |
| 6 | Por qué | Obliga al llamador a decidir qué hacer si falta |
| 7 | Interno | `jdbc.query(...).stream().findFirst()` lo construye sin excepciones |
| 8 | Alternativas | Devolver `null`; `queryForObject` (lanza si no hay fila) |
| 9 | Si faltara | Errores 500 en vez de 404/409 |
| 10 | Defensa | «Cada vacío tiene su código: `MODELO_NO_CONFIGURADO`, `MODELO_INCOMPLETO`, `NO_EVALUADO`» |

## Cierre

**Explicación oral (~1 minuto).** «El módulo de riesgos se apoya en pocas ideas. El riesgo es probabilidad por impacto en una matriz de 25 celdas, y cada celda trae su nivel desde un modelo versionado en la base. Las evaluaciones forman un historial que solo crece, y la vigente es simplemente la más reciente. Para que eso sea cierto con varios usuarios a la vez se bloquea la fila del incidente y se usa la hora real del reloj. La base hace cumplir las reglas importantes con claves foráneas compuestas, `CHECK` y un trigger, y la aplicación añade permisos por método, validación y auditoría en la misma transacción. En la interfaz, el nivel se muestra con texto e icono, y siempre con la advertencia de que ningún modelo está aprobado.»

**Preguntas difíciles.**
1. *¿Qué diferencia hay entre vigente y aprobado?* Vigente es `vigente = TRUE` en la base; aprobado es una decisión académica que aún no existe.
2. *¿Por qué `clock_timestamp()` y no `now()`?* Porque `now()` es la hora de inicio de la transacción y no refleja la espera del bloqueo.
3. *¿El trigger impide `TRUNCATE`?* No; es por fila. R06 lo propone.
4. *¿`REPEATABLE_READ` protege de escrituras concurrentes?* En estas lecturas solo garantiza coherencia entre lista y total; la escritura se protege con `FOR UPDATE`.

**Errores conceptuales a evitar.**
- Confundir validación (forma del dato) con autorización (quién puede).
- Decir que la matriz «calcula» el nivel: lo **almacena**.
- Creer que la validación con Zod sustituye a la del servidor.
