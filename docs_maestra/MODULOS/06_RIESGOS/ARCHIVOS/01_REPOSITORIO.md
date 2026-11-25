# 06_RIESGOS — `RiesgoRepositorio`

> Código: `backend/src/main/java/com/incidesec/backend/riesgos/repositorio/RiesgoRepositorio.java` (139 líneas). Verificado el 2026-11-25 en `main` (`356406a`) y con `javap -p` sobre `backend/target/classes` (clases del 2026-11-17 20:48, más recientes que la fuente del 2026-11-08 19:05; último commit del paquete: `4a21a7e`).
>
> Plantilla por método: **A** identificación, **B** propósito, **C** entradas, **D** ejecución paso a paso, **E** dependencias (quién llama y a quién llama), **F** salida y efectos, **G** ejemplo, **H** justificación, **I** pruebas, **J** defensa. Los conceptos en negrita se explican en `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.riesgos.repositorio`.
- **Por qué esa carpeta:** la regla del proyecto (`CLAUDE.md`, «Arquitectura») pone el acceso a datos en `repositorio`. Aquí está **todo** el SQL del módulo; ni el servicio ni el controlador escriben SQL.
- **Responsabilidad:** leer el **modelo de riesgo vigente** y sus **celdas**; comprobar y bloquear el incidente; insertar evaluaciones (nunca actualizarlas); leer la evaluación vigente, el historial y los incidentes por nivel.
- **Quién lo usa:** solo `RiesgoService` (los 13 métodos públicos; `celdas` también indirectamente a través de `celda`) y, como *mock*, `RiesgoServiceTest`. Verificado con `grep -rn "RiesgoRepositorio" backend/src`: ningún otro módulo lo importa. El módulo `ia` lee la tabla `evaluaciones_riesgo` **con su propio SQL** (`ChatRepositorio` líneas 133 y 262, `IaRepositorio` línea 95), sin pasar por esta clase (H-RIE-02).
- **A quién llama:** solo a `JdbcTemplate` (métodos `query`, `queryForObject` y `queryForList`).
- **Datos que toca:** `modelos_riesgo`, `matriz_riesgo_celdas` y `evaluaciones_riesgo` (lectura y `INSERT`), e `incidentes` (solo lectura y bloqueo). Detalle de las tablas: `05_SQL_TABLAS_Y_SCRIPTS.md`.
- **Controles de seguridad del archivo:**
  - todas las sentencias **excepto `celdas`** llevan `organizacion_id = ?` como filtro (el Javadoc de la clase, línea 20, dice «Toda consulta lleva organizacion_id», y esa frase **no** se cumple en `celdas`; ver §4 y H-RIE-01);
  - todos los valores van como parámetros `?` de una **sentencia preparada**; las únicas concatenaciones (`EVAL_SELECT + " WHERE …"`, `"SELECT …" + POR_NIVEL + " ORDER BY …"`) unen **constantes del código**, nunca texto del cliente;
  - no hay `UPDATE` ni `DELETE` sobre `evaluaciones_riesgo`: el historial es **solo de inserción** (*append-only*), y además lo protege el trigger `trg_proteger_evaluaciones`.

### 0.2 Imports, anotación, record anidado, constantes y campo (líneas 1–42)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `java.sql.ResultSet` | Cursor de filas que entrega JDBC; lo reciben los `RowMapper` |
| 4 | `java.sql.SQLException` | Excepción comprobada que puede lanzar `ResultSet`; `instante` la declara |
| 5 | `java.time.Instant` | Instante UTC; tipo de las fechas en los DTO |
| 6–8 | `List`, `Optional`, `UUID` | Resultados, «puede no haber fila», identificadores |
| 10 | `org.springframework.jdbc.core.JdbcTemplate` | **JdbcTemplate** |
| 11 | `RowMapper` | **RowMapper**: convierte una fila en un objeto |
| 12 | `@Repository` | *Bean* de acceso a datos; Spring traduce las excepciones de persistencia |
| 14–16 | `RiesgoDtos.CeldaResponse`, `EvaluacionResponse`, `IncidenteRiesgoResumen` | DTO **web** que devuelve el repositorio: dependencia de la capa de datos hacia la capa web (H-04 de `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`, reverificado en H-RIE-03) |
| 18–21 | Javadoc | «Acceso JDBC … (claves compuestas y JSONB; la tabla de evaluaciones es append-only por trigger, así que solo hay INSERT). Toda consulta lleva organizacion_id» |
| 22–23 | `@Repository public class RiesgoRepositorio` | Clase concreta; no hay Spring Data |
| 25–28 | `public record ModeloFila(UUID id, String codigo, int version, String descripcion, String criteriosProbabilidad, String criteriosImpacto, Instant vigenteDesde)` | **Record** anidado (implícitamente `static`): una fila de `modelos_riesgo` con los criterios **como texto JSON**. Es el único tipo del módulo que no está en `web.dto`; el servicio lo convierte en `ModeloResponse` (§0.3) |
| 30–33 | `private static final RowMapper<EvaluacionResponse> EVAL` | Lambda `(rs, n) -> new EvaluacionResponse(...)` con 12 columnas leídas **por nombre**: `id`, `incidente_id` y `modelo_id` con `rs.getObject(col, UUID.class)`; `codigo` con `getString`; `version_modelo` con `getInt`; `evaluador_id` como UUID; `probabilidad`, `impacto` y `valor` con `getInt` (en la base son `SMALLINT`); `nivel` y `justificacion` con `getString`; `evaluada_at` con `instante(rs, …)`. `n` (número de fila) no se usa. En bytecode es `lambda$static$0` |
| 35–40 | `private static final String EVAL_SELECT` | **Bloque de texto** con el `SELECT … FROM evaluaciones_riesgo e JOIN modelos_riesgo m ON m.organizacion_id = e.organizacion_id AND m.id = e.modelo_id`. El `JOIN` por **dos columnas** trae `m.codigo` y `m.version_modelo` del modelo usado (no del vigente) y solo casa un modelo de la **misma organización** que la evaluación. No incluye `organizacion_id` en la lista de columnas: la organización nunca sale por la API |
| 42 | `private final JdbcTemplate jdbc` | Única dependencia |
| 119–124 | `private static final String POR_NIVEL` | Fragmento `FROM incidentes i JOIN LATERAL (… ORDER BY e.evaluada_at DESC, e.id LIMIT 1) v ON TRUE WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND v.nivel = ?`. Lo comparten `porNivel` y `contarPorNivel` (§14 y §15). Está declarado entre métodos, pero es una constante de clase |

### 0.3 El record `ModeloFila` (miembros implícitos)

`javap -p RiesgoRepositorio$ModeloFila.class` muestra: 7 campos `private final`, **1 constructor canónico** `(UUID, String, int, String, String, String, Instant)`, `toString`, `hashCode` y `equals` (`final`) y 7 accesores (`id()`, `codigo()`, `version()`, `descripcion()`, `criteriosProbabilidad()`, `criteriosImpacto()` y `vigenteDesde()`). **Ninguno está escrito** en el código: son **miembros implícitos** que genera el compilador y no se cuentan como métodos explícitos (`01_INVENTARIO_Y_RESPONSABILIDADES.md` §1).

- **A.** `public record ModeloFila(...)`, anidado en `RiesgoRepositorio`; 0 miembros explícitos.
- **B.** Transportar una fila de `modelos_riesgo` desde el repositorio al servicio, sin exponerla por la API.
- **C.** Siete componentes: `id` (UUID del modelo), `codigo` (`VARCHAR(60)`), `version` (columna `version_modelo`), `descripcion` (puede ser `null`; la columna `TEXT` no es `NOT NULL`), `criteriosProbabilidad` y `criteriosImpacto` (texto obtenido con `::text` del `JSONB`) y `vigenteDesde`.
- **D.** El constructor canónico solo asigna los campos; no valida nada.
- **E.** Lo crea la lambda de `modeloVigente` (`lambda$modeloVigente$1`). Lo leen `RiesgoService.modeloVigenteDe`, `matriz`, `evaluar`, `celdasCompletas` y `aModelo`. `RiesgoServiceTest.preparar` (línea 45) lo construye a mano con criterios `"{}"`.
- **F.** Objeto inmutable.
- **G.** `new ModeloFila(id, "RIESGO_5X5", 1, "PROPUESTA v1 …", "{\"1\": {…}}", "{\"1\": {…}}", instante)`.
- **H.** Separar la fila (texto JSON) de la respuesta (`JsonNode`) deja la conversión JSON en un solo sitio (`RiesgoService.aModelo`).
- **I.** Indirecta: `RiesgosIT.modeloYMatrizDevuelven25CeldasConCriteriosYVersion`.
- **J.** «¿Por qué este record no está en `web.dto` como los demás?» Porque no sale por la API: lleva los criterios como texto y el servicio los convierte.

**Métodos sintéticos de la clase** (`javap -p`), explicados dentro de su método y **no** contados:
- `lambda$static$0`: el `RowMapper` `EVAL` (§0.2);
- `lambda$modeloVigente$1`: el `RowMapper` de `ModeloFila` (§3);
- `lambda$celdas$2`: el `RowMapper` de `CeldaResponse` (§4);
- `lambda$celda$3`: el predicado `c -> c.probabilidad() == p && c.impacto() == i` (§5);
- `lambda$porNivel$4`: el `RowMapper` de `IncidenteRiesgoResumen` (§14).

**Inicializador estático (`static {}` en `javap`).** Asigna `EVAL` (y, si el compilador no las incrusta, las constantes de texto) una sola vez al cargar la clase. `EVAL_SELECT` y `POR_NIVEL` son constantes de compilación (`static final String` con un literal), así que se incrustan en cada uso. No es un método escrito.

## 1. `public RiesgoRepositorio(JdbcTemplate jdbc)` (líneas 44–46)

- **A.** Constructor público, 1 parámetro.
- **B.** **Inyección por constructor**: Spring pasa el `JdbcTemplate` autoconfigurado; con un solo constructor no hace falta `@Autowired`.
- **C.** `jdbc`: el `JdbcTemplate` del `DataSource` de la aplicación.
- **D.** Asigna el campo `final`.
- **E.** Lo llama Spring al crear el *bean*. Las pruebas unitarias no lo usan: crean un *mock* con `mock(RiesgoRepositorio.class)`.
- **F.** Instancia lista; sin efectos en la base.
- **G.** No aplica.
- **H.** Campo `final` e inmutable; facilita las pruebas.
- **I.** Indirecta: cualquier `*IT` que arranque el contexto (`RiesgosIT`).
- **J.** «¿Por qué no `@Autowired` en el campo?» Porque con constructor la dependencia es obligatoria y visible.

## 2. `private static Instant instante(ResultSet rs, String col) throws SQLException` (líneas 48–50)

- **A.** Privado, estático; devuelve `Instant`; declara `SQLException`.
- **B.** Convertir una columna `TIMESTAMPTZ` en `Instant`.
- **C.** `rs` (fila actual) y `col` (nombre de la columna).
- **D.** `rs.getObject(col, java.time.OffsetDateTime.class).toInstant()`: el *driver* de PostgreSQL entrega un `TIMESTAMPTZ` como `OffsetDateTime`; `toInstant()` lo pasa a UTC. **No** comprueba `null`: si la columna fuera `NULL`, lanzaría `NullPointerException`. No ocurre porque las tres columnas que lee (`vigente_desde`, `evaluada_at` en evaluaciones y en la proyección `LATERAL`) son `NOT NULL` en V1.
- **E.** Lo llaman las lambdas `EVAL` (`evaluada_at`), `lambda$modeloVigente$1` (`vigente_desde`) y `lambda$porNivel$4` (`evaluada_at`).
- **F.** Un `Instant`.
- **G.** `2026-11-08 15:00:00-04` → `2026-11-08T19:00:00Z`.
- **H.** Un solo punto de conversión de fechas.
- **I.** Indirecta en `RiesgosIT` (toda respuesta con fecha).
- **J.** «¿Por qué `OffsetDateTime` y no `Timestamp`?» Porque es la API moderna de `java.time` y conserva el desfase; `Instant` es lo que serializa el DTO. **POR_VERIFICAR:** la versión exacta del *driver* (no se consultó el `pom.xml` en esta tarea).

## 3. `public Optional<ModeloFila> modeloVigente(UUID org)` (líneas 52–62)

- **A.** Público; devuelve `Optional<ModeloFila>`.
- **B.** Leer el modelo marcado como vigente de la organización.
- **C.** `org`: organización de la sesión.
- **D. Paso a paso:**
  1. SQL: `SELECT id, codigo, version_modelo, descripcion, criterios_probabilidad::text AS cp, criterios_impacto::text AS ci, vigente_desde FROM modelos_riesgo WHERE organizacion_id = ? AND vigente ORDER BY vigente_desde DESC, id LIMIT 1`.
  2. `::text` convierte el `JSONB` en texto para no depender de un tipo JDBC específico de PostgreSQL.
  3. La lambda `lambda$modeloVigente$1` construye `ModeloFila` por **nombre de columna** (`cp` y `ci` son alias).
  4. `jdbc.query(...)` devuelve una lista (0 o 1 elementos por el `LIMIT 1`); `.stream().findFirst()` la convierte en `Optional`.
  5. El `ORDER BY vigente_desde DESC, id` desempata si hubiera varios vigentes; el Javadoc (línea 52) aclara que el servicio ya rechazó ese caso antes (`contarModelosVigentes`), así que el orden es una segunda red.
- **E.** Llamado por `RiesgoService.modeloVigenteDe` (línea 116). Llama a `JdbcTemplate.query(String, RowMapper, Object...)`.
- **F.** `Optional.empty()` si no hay modelo vigente.
- **G.** Organización sin modelo cargado (el caso actual del laboratorio según `docs/estado/ESTADO_ACTUAL.md`, líneas 1060 y 1085): vacío, y el servicio responde `409 MODELO_NO_CONFIGURADO`.
- **H.** `query` + `findFirst` evita la `EmptyResultDataAccessException` de `queryForObject` cuando no hay fila.
- **I.** `RiesgosIT.sinModeloVigenteDa409`, `modeloNoVigenteNoSeUsa` y `modeloYMatrizDevuelven25CeldasConCriteriosYVersion`.
- **J.** «¿Qué modelo usa si hay uno vigente y otros antiguos?» Solo el de `vigente = TRUE`; los demás conservan su historial pero no se consultan aquí.

## 4. `public List<CeldaResponse> celdas(UUID modeloId)` (líneas 64–69)

- **A.** Público; devuelve `List<CeldaResponse>`.
- **B.** Leer las celdas de la matriz de un modelo.
- **C.** `modeloId`: id del modelo. **No recibe la organización.**
- **D. Paso a paso:**
  1. SQL: `SELECT probabilidad, impacto, valor, nivel, prioridad FROM matriz_riesgo_celdas WHERE modelo_id = ? ORDER BY probabilidad, impacto`.
  2. La lambda `lambda$celdas$2` lee por **posición** (`rs.getInt(1)` a `rs.getInt(5)`, `rs.getString(4)`), a diferencia del resto del archivo, que lee por nombre. El orden coincide con el `SELECT` y con el record `CeldaResponse(probabilidad, impacto, valor, nivel, prioridad)`.
  3. Orden: probabilidad ascendente y, dentro, impacto ascendente.
- **E.** Llamado por `RiesgoService.celdasCompletas` (línea 121) y por `celda` (§5). Llama a `JdbcTemplate.query`.
- **F.** Lista (0 a 25 elementos en un modelo correcto; la clave primaria `(modelo_id, probabilidad, impacto)` y los `CHECK` 1–5 impiden más de 25).
- **G.** Un modelo completo devuelve 25 celdas, de `(1,1)` a `(5,5)`.
- **H. Aislamiento:** la tabla `matriz_riesgo_celdas` **no tiene** `organizacion_id` (V1, líneas 268–280): su FK es simple, `modelo_id → modelos_riesgo(id)`. El aislamiento depende de que el `modeloId` venga **ya filtrado por organización**. Hoy se cumple: los dos llamadores reciben el id de `RiesgoService.modeloVigenteDe(org)`, que sale de `modeloVigente(org)` con `organizacion_id = ?`. Pero el método es **público** y su firma no lo impide: un uso futuro con un id del cliente leería celdas de otra organización (H-RIE-01).
- **I.** `RiesgosIT.modeloYMatrizDevuelven25CeldasConCriteriosYVersion` (25 celdas) y `modeloIncompletoSeRechazaEnMatrizYEvaluacion` (24). En las unitarias es un *mock*.
- **J.** «¿Por qué no filtra por organización?» Porque la tabla no tiene esa columna; la organización se garantiza en el paso anterior. Es correcto hoy y frágil ante cambios: se recomienda un `JOIN modelos_riesgo m ON m.id = c.modelo_id AND m.organizacion_id = ?` (sin cambios en esta tarea).

## 5. `public Optional<CeldaResponse> celda(UUID modeloId, int p, int i)` (líneas 71–73)

- **A.** Público; devuelve `Optional<CeldaResponse>`.
- **B.** Obtener la celda `(p, i)` de un modelo.
- **C.** `modeloId`, `p` (probabilidad) e `i` (impacto).
- **D.** Llama a `celdas(modeloId)` (lee **las 25** filas) y filtra en memoria con la lambda `lambda$celda$3` (`c.probabilidad() == p && c.impacto() == i`); `findFirst()`.
- **E.** Llamado por `RiesgoService.evaluar` (línea 72). Llama a `celdas`.
- **F.** `Optional.empty()` si esa combinación no existe en el modelo.
- **G.** `celda(m, 4, 5)` → `CeldaResponse(4, 5, 20, "CRITICO", 1)` con la propuesta R01.
- **H.** Reutiliza una sola consulta. Coste: lee 25 filas para usar una; con 25 filas es despreciable. Hereda la falta de filtro de organización de `celdas` (H-RIE-01).
- **I.** `RiesgoServiceTest.celdaFaltanteDa409ModeloIncompleto` y `celdaConValorIncoherenteSeRechaza` (como *mock*); `RiesgosIT.modeloIncompletoSeRechazaEnMatrizYEvaluacion` (celda 5×5 ausente → `409`).
- **J.** «¿Por qué `evaluar` no exige las 25 celdas como `matriz`?» Porque solo pide esta celda. Con un modelo de 24 celdas se puede evaluar cualquiera de las 24 existentes aunque `GET /matriz` responda `409 MODELO_INCOMPLETO` (H-RIE-04).

## 6. `public boolean incidenteExiste(UUID org, UUID incidenteId)` (líneas 75–79)

- **A.** Público; devuelve `boolean`.
- **B.** Saber si el incidente existe, es de la organización y no está eliminado lógicamente.
- **C.** `org`, `incidenteId`.
- **D.** `SELECT EXISTS (SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)` con `queryForObject(..., Boolean.class, ...)`. `Boolean.TRUE.equals(...)` protege de un `null` (no puede darse con `EXISTS`, que siempre devuelve una fila).
- **E.** Llamado por `RiesgoService.exigirIncidente` (línea 109). Llama a `JdbcTemplate.queryForObject`.
- **F.** `true` o `false`; sin bloqueo.
- **G.** Incidente de otra organización → `false` → `404`.
- **H.** El mismo `false` para «no existe», «es ajeno» o «está eliminado»: no revela cuál (respuesta `404` uniforme).
- **I.** `RiesgoServiceTest.historialYVigenteExigenIncidenteDeLaOrganizacion` (*mock*); `RiesgosIT.incidenteInexistenteOAjenoDa404` e `incidenteEliminadoLogicamenteDa404YNoApareceEnLaConsultaPorNivel`.
- **J.** «¿Por qué un incidente eliminado da 404 si sus evaluaciones siguen en la base?» Porque la lectura respeta el borrado lógico; las evaluaciones se conservan (no hay `DELETE`), pero no se muestran.

## 7. `public boolean bloquearIncidente(UUID org, UUID incidenteId)` (líneas 81–85)

- **A.** Público; devuelve `boolean`.
- **B.** Comprobar el incidente **y** bloquear su fila hasta el fin de la transacción (Javadoc, línea 81: «serializa evaluaciones concurrentes y evaluada_at (clock_timestamp) sigue el orden de commit»).
- **C.** `org`, `incidenteId`.
- **D.** `SELECT 1 FROM incidentes WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE` con `queryForList`; devuelve `!lista.isEmpty()`.
- **E.** Llamado por `RiesgoService.evaluar` (línea 68), dentro de su `@Transactional`. Llama a `JdbcTemplate.queryForList(String, Object...)`.
- **F.** `true` y la fila del incidente bloqueada (**`SELECT … FOR UPDATE`**) hasta el `COMMIT` o `ROLLBACK`; `false` sin bloqueo si no hay fila.
- **G.** Dos usuarios evalúan el mismo incidente a la vez: el segundo espera en esta sentencia hasta que el primero confirma; después inserta con un `clock_timestamp()` posterior.
- **H.** Sin el bloqueo, dos evaluaciones concurrentes podrían tomar `clock_timestamp()` en un orden y confirmar en el contrario, y la «vigente» (la de `evaluada_at` mayor) no sería la última confirmada (D36 de `docs/estado/DECISIONES_TECNICAS.md`). Efecto lateral: durante la evaluación también esperan las demás escrituras que bloqueen esa fila del incidente (por ejemplo, un cambio de estado).
- **I.** `RiesgoServiceTest.incidenteInexistenteOAjenoDa404SinEscribir` (*mock* devuelve `false` para un id desconocido). **No hay prueba de concurrencia automatizada** del bloqueo (D40 lo reconoce para los listados; para la evaluación no se encontró ninguna con `grep -rn "Thread\|Executor\|CountDownLatch" backend/src/test/java/com/incidesec/backend/riesgos`).
- **J.** «¿Por qué no bloquear la tabla de evaluaciones?» Porque bastaría con serializar **por incidente**; bloquear la fila del incidente no detiene evaluaciones de otros incidentes.

## 8. `public long contarModelosVigentes(UUID org)` (líneas 87–89)

- **A.** Público; devuelve `long`.
- **B.** Contar cuántos modelos vigentes tiene la organización.
- **C.** `org`.
- **D.** `SELECT count(*) FROM modelos_riesgo WHERE organizacion_id = ? AND vigente` con `queryForObject(..., Long.class, org)`. El autounboxing de `Long` a `long` no falla porque `count(*)` nunca es `NULL`.
- **E.** Llamado por `RiesgoService.modeloVigenteDe` (línea 113).
- **F.** 0, 1 o más.
- **G.** Dos códigos distintos vigentes (`A_IT` y `B_IT`) → 2.
- **H.** El índice `ux_modelos_riesgo_vigente (organizacion_id, codigo) WHERE vigente` solo impide dos vigentes **del mismo código**; dos códigos distintos sí pueden estar vigentes a la vez. La regla de negocio «un solo modelo vigente» se aplica en Java (D37).
- **I.** `RiesgoServiceTest.masDeUnModeloVigenteDa409Ambiguo`; `RiesgosIT.dosModelosVigentesDan409Ambiguo`.
- **J.** «¿Por qué no un índice único por organización?» Cambiaría el esquema congelado; la decisión D37 lo resuelve en el servicio.

## 9. `public UUID insertar(UUID org, UUID incidenteId, UUID modeloId, UUID evaluador, int p, int i, int valor, String nivel, String justificacion)` (líneas 91–98)

- **A.** Público; 9 parámetros; devuelve el `UUID` generado.
- **B.** Insertar una evaluación de riesgo.
- **C.** Organización, incidente, modelo, evaluador (usuario de la sesión), probabilidad, impacto, valor, nivel (tomado de la celda) y justificación (ya recortada).
- **D. Paso a paso:**
  1. `INSERT INTO evaluaciones_riesgo (organizacion_id, incidente_id, modelo_id, evaluador_id, probabilidad, impacto, valor, nivel, justificacion, evaluada_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp()) RETURNING id`.
  2. `evaluada_at` usa `clock_timestamp()` (la hora real **en el momento de la sentencia**) en vez del `DEFAULT now()` de la columna (la hora del **inicio de la transacción**). Como el incidente está bloqueado, la evaluación que espera el bloqueo obtiene una hora posterior.
  3. `RETURNING id` devuelve el `gen_random_uuid()` del `DEFAULT`; `queryForObject(..., UUID.class, ...)` lo lee.
  4. PostgreSQL comprueba en la misma sentencia: las FK compuestas `(organizacion_id, incidente_id) → incidentes`, `(organizacion_id, modelo_id) → modelos_riesgo` y `(organizacion_id, evaluador_id) → usuarios`, la FK de **cinco columnas** `(modelo_id, probabilidad, impacto, valor, nivel) → matriz_riesgo_celdas` y el `CHECK (btrim(justificacion) <> '')`.
- **E.** Llamado por `RiesgoService.evaluar` (línea 76). Llama a `JdbcTemplate.queryForObject`.
- **F.** UUID nuevo; una fila más en `evaluaciones_riesgo`. Si una restricción falla: `DataIntegrityViolationException`, que `GlobalExceptionHandler.conflicto` convierte en `409 CONFLICTO` (no lo provoca ningún camino normal, porque el servicio ya pasa los valores de la celda).
- **G.** `insertar(org, inc, m, u, 4, 5, 20, "CRITICO", "Servidor critico expuesto")`.
- **H.** La FK de cinco columnas es la garantía más fuerte del módulo: **la base** impide guardar un nivel que no coincida con la celda del modelo usado, aunque el código Java se equivocara.
- **I.** `RiesgoServiceTest.usaPuntuacionPxIYElNivelDeLaCeldaDelModelo` y `limitesUnoYCincoSonValidos` (verifican los argumentos); `RiesgosIT.evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion` y `elNivelSaleDeLaBDNoDeJava`.
- **J.** «¿Puede el cliente elegir el nivel?» No: el DTO de entrada no tiene campo `nivel`, el servicio lo toma de la celda y la FK de cinco columnas lo exige.

## 10. `public Optional<EvaluacionResponse> porId(UUID org, UUID id)` (líneas 100–102)

- **A.** Público; devuelve `Optional<EvaluacionResponse>`.
- **B.** Releer una evaluación recién insertada, con el código y la versión de su modelo.
- **C.** `org`, `id` de la evaluación.
- **D.** `EVAL_SELECT + " WHERE e.organizacion_id = ? AND e.id = ?"` con el `RowMapper` `EVAL`; `findFirst`.
- **E.** Llamado por `RiesgoService.evaluar` (línea 79), en la misma transacción que el `INSERT` (ve la fila aunque no esté confirmada).
- **F.** La evaluación completa (12 campos).
- **G.** Respuesta `201` de `POST …/evaluaciones`.
- **H.** Releer garantiza que la respuesta es exactamente lo guardado (incluido `evaluada_at` y `modeloCodigo`).
- **I.** `RiesgosIT.evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion` (comprueba `valor`, `nivel`, `evaluadorId`, `justificacion` recortada, `modeloId` y `versionModelo`).
- **J.** «¿Por qué no construir la respuesta en Java?» Porque `evaluada_at` lo fija la base y `modeloCodigo` sale de otra tabla.

## 11. `public Optional<EvaluacionResponse> vigenteDe(UUID org, UUID incidenteId)` (líneas 104–107)

- **A.** Público; devuelve `Optional<EvaluacionResponse>`.
- **B.** Obtener la **evaluación vigente** del incidente: la más reciente.
- **C.** `org`, `incidenteId`.
- **D.** `EVAL_SELECT + " WHERE e.organizacion_id = ? AND e.incidente_id = ? ORDER BY e.evaluada_at DESC, e.id LIMIT 1"`.
  - **Desempate:** con dos filas de igual `evaluada_at`, gana la de **menor** `id` (`e.id` ascendente). El módulo `ia` desempata al revés (`e.id DESC` en `ChatRepositorio` líneas 134 y 262, e `IaRepositorio` línea 96), así que en un empate la pantalla de riesgos y el asistente podrían mostrar evaluaciones distintas (H-RIE-05). En el uso normal el empate no ocurre (bloqueo + `clock_timestamp()`, §7 y §9); solo con inserciones por SQL directo.
  - El índice `ix_evaluaciones_incidente_fecha (organizacion_id, incidente_id, evaluada_at DESC)` sirve a esta consulta.
- **E.** Llamado por `RiesgoService.vigente` (línea 85).
- **F.** `Optional.empty()` si el incidente no tiene evaluaciones.
- **G.** Evaluado `(2,2)` y luego `(5,4)` → devuelve `(5,4)`.
- **H.** No hay columna «vigente» en la tabla: la vigencia se **deriva** del orden temporal, y así no hace falta actualizar filas (el historial es solo de inserción).
- **I.** `RiesgosIT.reevaluarConservaElHistorialYLaVigenteEsLaUltima`; `RiesgoServiceTest.vigenteSinEvaluacionDa404NoEvaluado` (*mock* vacío).
- **J.** «¿Qué pasa con la evaluación anterior?» Sigue en la tabla y en el historial; solo deja de ser la vigente.

## 12. `public List<EvaluacionResponse> historial(UUID org, UUID incidenteId, int limite, long desde)` (líneas 109–112)

- **A.** Público; devuelve una página de evaluaciones.
- **B.** Listar el historial del incidente, de la más reciente a la más antigua.
- **C.** `org`, `incidenteId`, `limite` (tamaño de página) y `desde` (desplazamiento, `long`).
- **D.** `EVAL_SELECT + " WHERE e.organizacion_id = ? AND e.incidente_id = ? ORDER BY e.evaluada_at DESC, e.id LIMIT ? OFFSET ?"`. Mismo desempate que `vigenteDe`.
- **E.** Llamado por `RiesgoService.historial` (línea 94), con `limite = tam` y `desde = pag × tam`.
- **F.** Lista de 0 a `limite` elementos.
- **G.** 3 evaluaciones, `pagina=0&tamano=2` → la 3.ª y la 2.ª; `pagina=1` → la 1.ª.
- **H.** El primer elemento de la página 0 coincide con `vigenteDe` (mismo `ORDER BY`).
- **I.** `RiesgosIT.historialPaginadoConservaOrdenYTotal` y `reevaluarConservaElHistorialYLaVigenteEsLaUltima`.
- **J.** «¿Por qué `OFFSET`?» Es simple y el historial de un incidente es corto; con miles de filas convendría paginar por clave.

## 13. `public long contarHistorial(UUID org, UUID incidenteId)` (líneas 114–117)

- **A.** Público; devuelve `long`.
- **B.** Total de evaluaciones del incidente (para `PaginaResponse.total`).
- **C.** `org`, `incidenteId`.
- **D.** `SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ? AND incidente_id = ?`.
- **E.** Llamado por `RiesgoService.historial` (línea 95), en la misma transacción `REPEATABLE_READ` que `historial`.
- **F.** Un número.
- **G.** 3.
- **H.** Lista y total salen de la misma instantánea (D40).
- **I.** `RiesgosIT.historialPaginadoConservaOrdenYTotal` (`total = 3`).
- **J.** «¿El total puede no coincidir con la lista?» No dentro de una petición: las dos consultas leen la misma instantánea.

## 14. `public List<IncidenteRiesgoResumen> porNivel(UUID org, String nivel, int limite, long desde)` (líneas 126–134)

- **A.** Público; devuelve una página de resúmenes.
- **B.** Incidentes de la organización cuya evaluación **vigente** tiene el nivel pedido (Javadoc, línea 126).
- **C.** `org`, `nivel` (ya validado por el servicio contra `NIVELES`), `limite` y `desde`.
- **D. Paso a paso:**
  1. SQL: `SELECT i.id, i.codigo, i.titulo, i.estado, v.probabilidad, v.impacto, v.valor, v.nivel, v.evaluada_at` + `POR_NIVEL` + ` ORDER BY v.valor DESC, v.evaluada_at DESC, i.id LIMIT ? OFFSET ?`.
  2. **`JOIN LATERAL`**: por cada incidente `i`, la subconsulta toma **su** evaluación más reciente (`ORDER BY e.evaluada_at DESC, e.id LIMIT 1`). `ON TRUE` porque la condición ya está dentro. Un incidente sin evaluaciones no produce fila (es un `JOIN`, no un `LEFT JOIN`).
  3. Filtro: `i.organizacion_id = ? AND i.deleted_at IS NULL AND v.nivel = ?`. La comparación es **exacta**: `'alto'` no coincide con `'ALTO'` (en la práctica el servicio ya rechaza `'alto'` con `400`; ver H-RIE-08).
  4. Orden: mayor valor primero, después la más reciente, después el id del incidente.
  5. `lambda$porNivel$4` construye `IncidenteRiesgoResumen` por nombre de columna (`id` → `incidenteId`).
- **E.** Llamado por `RiesgoService.porNivel` (línea 105).
- **F.** Lista; cada incidente aparece una sola vez.
- **G.** Incidente evaluado ALTO y reevaluado BAJO → aparece solo en `nivel=BAJO`.
- **H.** Usar la vigente, no cualquier evaluación, evita que un incidente aparezca en dos niveles a la vez.
- **I.** `RiesgosIT.consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`, `incidenteSinEvaluacionNoApareceEnLaConsultaPorNivel` e `incidenteEliminadoLogicamenteDa404YNoApareceEnLaConsultaPorNivel`.
- **J.** «¿Por qué `LATERAL` y no `GROUP BY` con `max(evaluada_at)`?» Porque hay que devolver las columnas de **esa** fila (probabilidad, impacto, valor), no solo la fecha máxima; `LATERAL … LIMIT 1` lo expresa directamente.

## 15. `public long contarPorNivel(UUID org, String nivel)` (líneas 136–138)

- **A.** Público; devuelve `long`.
- **B.** Total de incidentes con ese nivel vigente.
- **C.** `org`, `nivel`.
- **D.** `"SELECT count(*)" + POR_NIVEL` con los parámetros `org` y `nivel`: el mismo `FROM … JOIN LATERAL … WHERE` que `porNivel`, así que lista y total usan la misma definición.
- **E.** Llamado por `RiesgoService.porNivel` (línea 105), en la misma transacción `REPEATABLE_READ`.
- **F.** Un número.
- **G.** `total = 1` en `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones` (nivel `ALTO`, organización A).
- **H.** Compartir `POR_NIVEL` evita que el total y la lista diverjan por un cambio en una sola de las dos consultas.
- **I.** Las mismas de §14 (`$.total`).
- **J.** «¿Cuesta mucho?» Recorre los incidentes no eliminados de la organización y, por cada uno, lee su última evaluación con el índice; para el volumen de una MYPE es aceptable (sin medición de rendimiento en esta tarea).

## 16. Cierre para la defensa

**Explicación oral (~1 minuto).** «`RiesgoRepositorio` es el único lugar con SQL del módulo. Lee el modelo vigente y sus 25 celdas, comprueba y bloquea el incidente con `FOR UPDATE`, inserta evaluaciones con `clock_timestamp()` y nunca las modifica, y obtiene la vigente ordenando por fecha. Todas las consultas filtran por organización salvo `celdas`, porque la tabla de celdas no tiene esa columna: ahí el aislamiento depende de que el id del modelo ya venga filtrado, y hoy siempre viene del modelo vigente de la sesión. La garantía de fondo está en la base: una clave foránea de cinco columnas impide guardar un nivel que no sea el de la celda.»

**Preguntas difíciles.**
1. *¿Un usuario puede leer las celdas de otra organización?* Hoy no: el único origen del `modeloId` es `modeloVigente(org)`. El método `celdas` por sí solo no lo impediría (H-RIE-01).
2. *¿Por qué `clock_timestamp()` y no `now()`?* `now()` es la hora de inicio de la transacción; tras esperar el bloqueo, la segunda evaluación tendría una hora **anterior** a la primera.
3. *¿Qué impide modificar una evaluación?* El código no tiene `UPDATE` ni `DELETE`, y el trigger `trg_proteger_evaluaciones` lanza una excepción ante cualquier `UPDATE` o `DELETE` (`RiesgosIT.elHistorialNoSePuedeModificarNiBorrar`). `TRUNCATE` no lo detiene ese trigger (R06 lo propone).
4. *¿Por qué lee las celdas por posición y el resto por nombre?* Es una inconsistencia de estilo sin efecto funcional: el `SELECT` y el record tienen el mismo orden.

**Errores conceptuales a evitar.**
- Decir que «toda consulta lleva `organizacion_id`»: `celdas` no la lleva.
- Decir que la vigencia es una columna: se deriva del orden por `evaluada_at`.
- Decir que el repositorio calcula el nivel: lo **lee** de la celda.
