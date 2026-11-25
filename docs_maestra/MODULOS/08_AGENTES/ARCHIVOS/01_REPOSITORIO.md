# 08_AGENTES — `AgenteRepositorio`

> Código: `backend/src/main/java/com/incidesec/backend/agentes/repositorio/AgenteRepositorio.java` (145 líneas). Verificado el 2026-11-25 en `b4b71e8` y con `javap -p`.
>
> Plantilla por método: **A** identificación, **B** propósito, **C** entradas, **D** ejecución paso a paso, **E** dependencias (quién llama y a quién llama), **F** salida y efectos, **G** ejemplo, **H** justificación, **I** pruebas, **J** defensa. Los conceptos en negrita se explican en `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

### 0.1 Dónde vive y por qué

- **Ruta:** paquete `com.incidesec.backend.agentes.repositorio`.
- **Por qué esa carpeta:** la regla del proyecto (`CLAUDE.md`, «Arquitectura») pone el acceso a datos en `repositorio`. Aquí está **todo** el SQL del módulo.
- **Responsabilidad:** leer y escribir `agentes_wazuh` con SQL explícito; tomar bloqueos; consultar dos tablas ajenas (`fuentes_integracion` y `activos`) en la forma mínima que necesita el servicio.
- **Quién lo usa:** `AgenteService` (13 de sus 15 métodos públicos), `WazuhPullService` (`listar` y `registrarConexion`), `WazuhPullConfig` (lo inyecta) y las pruebas `ColectorIngestaIT` (`disponible`, `insertar`, `aprobar`, `agenteAprobado`).
- **Controles de seguridad del archivo:**
  - **toda** sentencia sobre `agentes_wazuh` lleva `organizacion_id = ?` como primer filtro (el único SQL sin ella es `bloquearIdentidad`, que no lee ninguna tabla, y `disponible`, que solo consulta el catálogo);
  - **todos** los valores van como parámetros `?` de una **sentencia preparada**; ninguna cadena del cliente se concatena al SQL (en `listar` y `contar` solo se concatenan fragmentos **fijos** del código).

### 0.2 Imports, anotación y campos (líneas 1–38)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `java.time.OffsetDateTime` | Tipo con el que el *driver* de PostgreSQL entrega un `TIMESTAMPTZ` en `rs.getObject(col, OffsetDateTime.class)` |
| 4–7 | `ArrayList`, `List`, `Optional`, `UUID` | Lista de parámetros variable, resultados, «puede no haber fila», identificadores |
| 9 | `org.springframework.jdbc.core.JdbcTemplate` | **JdbcTemplate**: ejecuta SQL, abre y cierra los recursos JDBC y traduce `SQLException` a `DataAccessException` |
| 10 | `RowMapper` | **RowMapper**: función que convierte una fila del `ResultSet` en un objeto |
| 11 | `@Repository` | Marca el *bean* de acceso a datos: Spring lo crea y activa la traducción de excepciones de persistencia |
| 13 | `AgenteDtos.AgenteResponse` | El DTO **web** que devuelven las lecturas (H-AGE-02) |
| 15–18 | Javadoc | «Toda consulta lleva organizacion_id» y «las reglas de transición también las impone la base (trigger `fn_proteger_agente_wazuh`); aquí se aplican antes para dar errores claros». Dice además «migración V5, propuesta: puede NO existir», ya parcialmente desactualizado (H-AGE-03) |
| 19–20 | `@Repository public class AgenteRepositorio` | Clase concreta, no interfaz: no hay Spring Data aquí |
| 22–26 | `private static final String SELECT` | **Bloque de texto** (*text block*, `"""`): las 16 columnas que forman `AgenteResponse`, en el mismo orden que el record. **No** incluye `organizacion_id`, `created_at` ni `updated_at`: la organización nunca sale por la API |
| 28–32 | `private static final RowMapper<AgenteResponse> MAPA` | Lambda `(rs, n) -> new AgenteResponse(...)`. Para cada columna: `rs.getObject(col, UUID.class)` en los UUID (devuelve `null` si la columna es `NULL`), `rs.getString` en los textos, `inst(rs, col)` en las fechas y `rs.getInt("version")` en la versión. `n` (número de fila) no se usa. En bytecode es `lambda$static$0` |
| 34 | `private final JdbcTemplate jdbc` | Única dependencia |

**Inicializador estático (`static {}` en `javap`).** El compilador junta las asignaciones de `SELECT` y `MAPA` en el bloque `static {}`, que la JVM ejecuta **una sola vez** al cargar la clase. `SELECT` es una constante de compilación y en la práctica se incrusta en cada uso; `MAPA` sí se crea en ese bloque. No es un método escrito y no se cuenta (`01_INVENTARIO_Y_RESPONSABILIDADES.md` §1).

## 1. `public AgenteRepositorio(JdbcTemplate jdbc)` (líneas 36–38)

- **A.** Constructor público. Trivial.
- **B.** **Inyección por constructor**: Spring pasa el `JdbcTemplate` autoconfigurado (un solo constructor, no hace falta `@Autowired`).
- **E.** Lo invoca el contenedor de Spring al crear el *bean*. Las pruebas unitarias no lo usan: simulan la clase entera con `mock(AgenteRepositorio.class)`.
- **H.** Campo `final`: el repositorio no cambia de conexión durante su vida.
- **C, D, F, G, I.** Trivial.

## 2. `private static Instant inst(ResultSet rs, String col) throws SQLException` (líneas 40–43)

- **A.** Privado, estático, `throws java.sql.SQLException`. Usa los nombres completamente calificados `java.time.Instant`, `java.sql.ResultSet` y `java.sql.SQLException` (no están en los `import`).
- **B.** Convertir una columna `TIMESTAMPTZ` en `Instant` sin fallar con `NULL`.
- **C.** La fila actual y el nombre de la columna.
- **D.** 1) `rs.getObject(col, OffsetDateTime.class)`; 2) **condicional ternario**: si es `null` devuelve `null`; si no, `o.toInstant()` (el mismo instante en UTC, sin desfase).
- **E.** Lo llama solo la lambda `MAPA`, **4** veces, una por columna de fecha: `solicitado_at` (`NOT NULL` en la tabla) y `aprobado_at`, `ultima_conexion_at` y `revocado_at` (pueden ser `NULL`). Llama a `ResultSet.getObject` y `OffsetDateTime.toInstant`.
- **F.** `Instant` o `null`. Una `SQLException` sube a `JdbcTemplate`, que la traduce a `DataAccessException`.
- **G.** `aprobado_at = NULL` en una solicitud pendiente → `aprobadoAt: null` en el JSON.
- **H.** `Instant` es el tipo de los DTO (`AgenteResponse`); Jackson lo serializa como ISO-8601 en UTC.
- **I.** Indirecta: todas las pruebas que leen un agente por HTTP (por ejemplo `AgentesIT.cicloCompletoSolicitarAprobarRevocarConAuditoriaYReautenticacion`).
- **J.** «¿Por qué no `rs.getTimestamp`?» `java.sql.Timestamp` no conserva el desfase; `OffsetDateTime` sí y es un tipo que JDBC 4.2 admite en `getObject(col, Class)`. POR_VERIFICAR: la versión exacta del driver de PostgreSQL no se consultó en esta tarea.

## 3. `public void bloquearIdentidad(String instancia, String agenteId)` (líneas 49–51)

- **A.** Público, sin retorno.
- **B.** **Serializar**, hasta el final de la transacción, toda alta o aprobación de la **misma identidad** (instancia Wazuh + id de agente), aunque esté en filas distintas. Sin crear tablas ni índices (sin DDL).
- **C.** `instancia` (`host:puerto` normalizado por `AsignacionesWazuh.instancia`) y `agenteId`.
- **D.**
  1. Construye la clave `"agente-wazuh:" + instancia + "#" + agenteId`. La concatenación es de Java, pero el resultado va como **parámetro** `?`, no como SQL.
  2. `SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text`:
     - `hashtextextended(texto, semilla)` convierte la cadena en un entero de 64 bits;
     - `pg_advisory_xact_lock(bigint)` toma un **bloqueo consultivo de transacción** (*advisory lock*) sobre ese número: si otra transacción lo tiene, **espera**;
     - `::text` convierte el resultado (`void`) a texto, porque `queryForObject(..., String.class)` necesita una columna que leer.
  3. El valor devuelto se descarta.
- **E.** Lo llama `AgenteService.exigirAsignado` (línea 61). Llama a `JdbcTemplate.queryForObject`.
- **F.** Efecto: el bloqueo queda tomado hasta el `COMMIT` o el `ROLLBACK`. **Debe** ejecutarse dentro de una transacción (lo está: `solicitar` y `aprobar` son `@Transactional`); fuera de ella se liberaría al terminar la sentencia (POR_VERIFICAR: sin transacción, `JdbcTemplate` usa *autocommit* y el bloqueo duraría solo esa sentencia).
- **G.** Dos aprobaciones de `"001"` en `wazuh-sim.lab:9200` desde dos fuentes: la segunda espera en esta línea; cuando la primera confirma, la segunda ve en `endpointsVigentes` el registro aprobado y falla con `AGENTE_NO_ASIGNADO`.
- **H.** El índice único `ux_agentes_wazuh_vigente` es **por fuente**: no impide la misma identidad en dos fuentes que apuntan a la misma instancia. El bloqueo consultivo resuelve la condición de carrera sin cambiar el esquema.
- **I.** `MultiempresaWazuhIT.aprobacionesSimultaneasDeLaMismaIdentidadSoloDejanUnaVigente` (bloque 07).
- **J.** «¿Y si dos claves distintas dan el mismo *hash*?» Se serializarían dos operaciones sin relación: más espera, nunca menos seguridad.

## 4. `public List<String> endpointsVigentes(UUID org, String agenteId, UUID excluirAgente)` (líneas 54–60)

- **A.** Público; devuelve `List<String>`.
- **B.** Endpoints de las **fuentes de la organización** que ya tienen una vinculación **vigente** (`SOLICITADO` o `APROBADO`) de ese id de agente, salvo el registro que se está aprobando.
- **C.** `org` (de la sesión), `agenteId`, `excluirAgente` (el id del registro en aprobación, o `null` en una solicitud nueva).
- **D. SQL:**
  ```sql
  SELECT f.endpoint_publico
    FROM agentes_wazuh a
    JOIN fuentes_integracion f ON f.organizacion_id = a.organizacion_id AND f.id = a.fuente_id
   WHERE a.organizacion_id = ? AND a.wazuh_agent_id = ?
     AND a.estado_vinculacion IN ('SOLICITADO', 'APROBADO') AND a.id <> ?
     AND f.endpoint_publico IS NOT NULL
  ```
  - el `JOIN` usa la **clave compuesta** `(organizacion_id, id)`: nunca une con una fuente de otra organización;
  - `a.id <> ?` con `excluirAgente == null ? new UUID(0, 0) : excluirAgente`: el **UUID nulo** `00000000-…` sirve de valor centinela, porque `a.id <> NULL` daría `NULL` (desconocido) y la consulta no devolvería **ninguna** fila;
  - la lambda `(rs, n) -> rs.getString(1)` (en bytecode `lambda$endpointsVigentes$1`) toma la primera columna.
- **E.** Lo llama `AgenteService.exigirAsignado` (línea 63), que normaliza cada endpoint con `AsignacionesWazuh.instancia` y compara con la instancia actual.
- **F.** Lista (posiblemente vacía) de URL sin normalizar.
- **G.** A tiene la fuente F1 (`https://wazuh-sim.lab:9200`) con `001` aprobado y crea F2 (`https://WAZUH-SIM.lab.:9200/otra`). Al solicitar `001` en F2, la consulta devuelve la URL de F1; normalizadas, ambas son `wazuh-sim.lab:9200` → duplicado.
- **H.** Se compara en Java, no en SQL, porque la normalización (minúsculas, punto final, puerto por defecto) la define `AsignacionesWazuh.instancia` y no existe en la base.
- **I.** `MultiempresaWazuhIT` (bloque 07).
- **J.** «¿Por qué no se filtra por instancia en SQL?» Porque `endpoint_publico` se guarda como lo escribió el usuario; normalizar en dos lugares crearía dos verdades.

## 5. `public boolean disponible()` (líneas 63–65)

- **A.** Público; `boolean`.
- **B.** Saber si la tabla existe (V5 aplicada).
- **D.** `SELECT to_regclass('public.agentes_wazuh') IS NOT NULL`. `to_regclass` busca el nombre en el catálogo y devuelve `NULL` si no existe, **sin lanzar error** (a diferencia de `'…'::regclass`). `Boolean.TRUE.equals(...)` evita un `NullPointerException` si el resultado fuera `null`.
- **E.** Lo llama `AgenteService.exigirDisponible` (línea 74) en **cada** operación; también `ColectorIngestaIT` (línea 426).
- **F.** `true` o `false`; una consulta al catálogo por petición.
- **H.** Permite desplegar el mismo JAR con y sin V5: **degradación explícita** (`503`) en lugar de un `500` por «relation does not exist» o un éxito simulado.
- **I.** `AgenteServiceTest.sinLaTablaV5TodaOperacionDa503…` (con el *mock* devolviendo `false`).
- **J.** «¿No es caro?» Es una consulta de catálogo, muy barata, pero se repite en cada petición (POR_VERIFICAR: no hay medición de rendimiento).
- **C y G.** Sin entradas.

## 6. `public boolean agenteAprobado(UUID org, UUID fuenteId, String wazuhAgentId)` (líneas 71–76)

- **A.** Público; `boolean`.
- **B.** El **mapeo autorizado**: solo cuenta una vinculación `APROBADO` de **ese** id técnico en **esa** fuente y organización. *Hostname*, IP, grupo o nombre no atribuyen nada (Javadoc, líneas 67–70).
- **D.** `SELECT EXISTS (SELECT 1 FROM agentes_wazuh WHERE organizacion_id = ? AND fuente_id = ? AND wazuh_agent_id = ? AND estado_vinculacion = 'APROBADO')`. `EXISTS` se detiene en la primera fila.
- **E.** **Ningún código de producción lo llama** (`grep` en `backend/src/main`). Solo `ColectorIngestaIT.elMapeoDeAgentesWazuhSoloLoDaUnaVinculacionAprobadaDeEsaFuenteYOrganizacion`. `WazuhPullService` resuelve lo mismo con `listar(..., "APROBADO", ...)` y un `Set` en memoria (H-AGE-04).
- **F.** `true` solo con las cuatro condiciones.
- **G.** `agenteAprobado(A, F, "007")` es `false` mientras está `SOLICITADO` y `true` tras `aprobar`; con `"pc-contabilidad"` (el nombre del equipo) es `false`.
- **H.** Documenta en una sola consulta la regla de atribución.
- **I.** `ColectorIngestaIT` (líneas 424–442), 7 aserciones.
- **J.** «¿Es código muerto?» En producción, sí; su Javadoc dice que lo usará «el cliente PULL de Wazuh (aún no existe)», pero el cliente ya existe y no lo usa (H-AGE-03 y H-AGE-04).
- **C.** `org`, `fuenteId`, `wazuhAgentId`.

## 7. `public UUID insertar(UUID org, UUID fuenteId, UUID activoId, String agenteId, String nombre, UUID solicitadoPor)` (líneas 78–83)

- **A.** Público; devuelve el `UUID` generado.
- **B.** Crear una solicitud.
- **C.** Organización, fuente, activo opcional (`null`), id técnico opcional (`null`), nombre ya recortado por el servicio y usuario solicitante.
- **D.** `INSERT INTO agentes_wazuh (organizacion_id, fuente_id, activo_id, wazuh_agent_id, nombre_equipo, solicitado_por) VALUES (?, ?, ?, ?, ?, ?) RETURNING id`. Las demás columnas toman su `DEFAULT`: `id = gen_random_uuid()`, `estado_vinculacion = 'SOLICITADO'`, `estado_conexion = 'DESCONOCIDO'`, `solicitado_at = now()`, `version = 0`. `RETURNING id` devuelve el id en la misma sentencia; `queryForObject(..., UUID.class, ...)` lo lee.
- **E.** Lo llama `AgenteService.solicitar` (línea 110) y `ColectorIngestaIT`. Dispara en la base `trg_validar_agente_wazuh`, los `CHECK` y las FK compuestas.
- **F.** El id nuevo. Errores posibles (traducidos por Spring):
  - `DuplicateKeyException` (índice `ux_agentes_wazuh_vigente`): el servicio lo convierte en `409 AGENTE_DUPLICADO`;
  - otra `DataIntegrityViolationException` (FK o `CHECK`): llega a `GlobalExceptionHandler.conflicto` → `409 CONFLICTO`;
  - el `RAISE EXCEPTION` de `fn_validar_agente_wazuh` (tipo no `WAZUH`): en la práctica no se alcanza, porque el servicio ya comprobó el tipo (H-AGE-11).
- **G.** Ver A-03 en `../03_FLUJOS_COMPLETOS.md`.
- **H.** Los valores por defecto viven en la base: el código no puede «olvidar» poner `SOLICITADO`.
- **I.** `AgenteServiceTest.solicitarRegistraSolicitudPendiente…` (simulado); `AgentesIT` (real).
- **J.** «¿Puede un cliente crear un agente ya aprobado?» No: el `INSERT` no incluye `estado_vinculacion`, y un `INSERT` manual con `APROBADO` exige `aprobado_por` de la misma organización (FK compuesta; `AgentesWazuhMigracionIT.noPermiteAsociacionesCruzadas…`).

## 8. `public Optional<AgenteResponse> porId(UUID org, UUID id)` (líneas 85–87)

- **A.** Público; `Optional<AgenteResponse>`.
- **B.** Leer un agente de la organización.
- **D.** `SELECT + " WHERE organizacion_id = ? AND id = ?"`, mapeado con `MAPA`; `jdbc.query(...)` devuelve una lista y `.stream().findFirst()` la convierte en `Optional` (vacío si no hay fila).
- **E.** `AgenteService.obtener` y, al final de `solicitar`, `aprobar`, `rechazar`, `revocar` y `fijarActivo`, para devolver el estado **ya escrito**.
- **F.** `Optional.empty()` si no existe **o** es de otra organización: el servicio no distingue ambos casos (→ `404`).
- **H.** `query` + `findFirst` en vez de `queryForObject`: este último lanzaría `EmptyResultDataAccessException` si no hay fila.
- **I.** `AgenteServiceTest.unAgenteTerminalNoSeModifica…` (verifica que nunca se consulta con otra organización); `AgentesIT.aislamiento…`.
- **J.** «¿Por qué releer tras escribir?» Para devolver `aprobado_at`, `version` y demás valores que calcula la base (`now()`, `version + 1`).
- **C y G.** `org` e `id`.

## 9. `public Optional<AgenteResponse> bloquear(UUID org, UUID id)` (líneas 90–92)

- **A.** Público; `Optional<AgenteResponse>`.
- **B.** Leer **y bloquear** la fila: serializa aprobaciones, rechazos, revocaciones y cambios de activo concurrentes sobre el mismo agente.
- **D.** Igual que `porId`, con ` FOR UPDATE` al final. **SELECT … FOR UPDATE** toma un bloqueo de fila hasta el fin de la transacción; otra transacción que pida `FOR UPDATE` sobre la misma fila espera.
- **E.** `AgenteService.aprobar` (124), `rechazar` (142), `revocar` (155) y `fijarActivo` (168).
- **F.** Igual que `porId`, más el bloqueo.
- **G.** 4 hilos aprueban a la vez: uno obtiene el bloqueo y aprueba; los otros 3 esperan, leen `APROBADO` y reciben `409`.
- **H.** **Bloqueo pesimista** en lugar de concurrencia optimista: la regla de transición se evalúa sobre el valor actual y nadie puede cambiarlo entre la lectura y la escritura.
- **I.** `AgentesIT.aprobacionesConcurrentesDelMismoAgenteSoloUnaTieneExito` (1 × 200 y 3 × 409; 1 evento `AGENTE_APROBADO`).
- **J.** «¿Por qué no basta el trigger?» Bastaría para la integridad, pero el segundo `UPDATE` fallaría con un error de la base (500 o 409 genérico); con el bloqueo el servicio responde `ESTADO_INVALIDO` con un mensaje claro.
- **C.** `org` e `id`.

## 10. `public List<AgenteResponse> listar(UUID org, String estado, UUID fuenteId, int pagina, int tamano)` (líneas 94–103)

- **A.** Público; `List<AgenteResponse>`.
- **B.** Página filtrada de agentes de la organización.
- **C.** `estado` (`null` = todos; ya validado y en mayúsculas), `fuenteId` (`null` = todas), `pagina` (desde 0) y `tamano`.
- **D.**
  1. `StringBuilder sql = new StringBuilder(SELECT).append(" WHERE organizacion_id = ?")` y `List<Object> p = new ArrayList<>(List.of(org))`;
  2. **condicional:** si `estado != null`, añade ` AND estado_vinculacion = ?` y el valor a `p`;
  3. **condicional:** si `fuenteId != null`, añade ` AND fuente_id = ?` y el valor;
  4. añade ` ORDER BY created_at DESC, id LIMIT ? OFFSET ?` y los parámetros `tamano` y `(long) pagina * tamano` (el *cast* a `long` evita el desbordamiento de `int`);
  5. `jdbc.query(sql, MAPA, p.toArray())`.
- **E.** `AgenteService.listar` (línea 90) y `WazuhPullService.aprobados` (línea 447, con `"APROBADO"`, la fuente y tamaño 500).
- **F.** Lista ordenada de la más reciente a la más antigua; `id` desempata para que la paginación sea estable.
- **G.** `listar(A, "APROBADO", F, 0, 20)` → `… WHERE organizacion_id = ? AND estado_vinculacion = ? AND fuente_id = ? ORDER BY … LIMIT 20 OFFSET 0`.
- **H.** **SQL dinámico seguro**: solo se concatenan fragmentos constantes; los valores siempre van en `p`. No hay riesgo de inyección aunque el SQL se construya en tiempo de ejecución.
- **I.** `AgentesIT` (lista vacía para otra organización); `WazuhPullIT` (bloque 07).
- **J.** «¿`OFFSET` grande es lento?» Sí en general; el servicio limita `pagina` a 1000 y `tamano` a 100 (como mucho `OFFSET 100000`). `WazuhPullService` no pasa por ese límite (usa 500 por página sin tope de páginas; POR_VERIFICAR el impacto con muchos agentes).

## 11. `public long contar(UUID org, String estado, UUID fuenteId)` (líneas 105–111)

- **A.** Público; `long`.
- **B.** Total para la paginación, con **los mismos filtros** que `listar`.
- **D.** `SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ?` y los mismos dos condicionales; `queryForObject(..., Long.class, ...)`.
- **E.** `AgenteService.listar` (línea 90).
- **F.** Número total. `listar` y `contar` son dos sentencias: con el aislamiento por defecto (READ COMMITTED) el total puede no coincidir con la página si otra transacción confirma entre ambas (efecto menor, solo visual).
- **H.** Repetir los condicionales en lugar de compartir un método: más simple, con riesgo de que diverjan en el futuro (H-AGE-08).
- **I.** Indirecta, por `AgentesIT` (`total` no se afirma explícitamente: POR_VERIFICAR).
- **C, G y J.** Análogos a `listar`.

## 12. `public void aprobar(UUID org, UUID id, String agenteId, UUID aprobador)` (líneas 113–116)

- **A.** Público; sin retorno.
- **B.** Escribir la aprobación.
- **D.** `UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', wazuh_agent_id = ?, aprobado_por = ?, aprobado_at = now(), version = version + 1 WHERE organizacion_id = ? AND id = ?`. Fija también `wazuh_agent_id`, porque la aprobación puede aportar el id técnico que faltaba en la solicitud.
- **E.** `AgenteService.aprobar` (línea 130) y `ColectorIngestaIT`. En la base: `trg_proteger_agente_wazuh`, el `CHECK` de `APROBADO` (exige id, aprobador y fecha, y `revocado_*` nulos), el `CHECK aprobado_at >= solicitado_at`, el índice único y `trg_agentes_wazuh_updated`.
- **F.** Sin valor de retorno; el número de filas afectadas (`jdbc.update` lo devuelve) **se ignora**. El servicio garantiza que la fila existe porque la bloqueó antes.
- **H.** El `WHERE` repite la organización como **defensa en profundidad**, aunque el servicio ya la comprobó.
- **I.** `AgentesIT.cicloCompleto…`.
- **J.** «¿Por qué `version = version + 1` si nadie la compara?» Deja un contador de cambios visible en la respuesta; no es control optimista (H-AGE-10).
- **C y G.** `org`, `id`, id técnico y aprobador.

## 13. `public void rechazar(UUID org, UUID id, UUID usuario, String motivo)` (líneas 119–122)

- **A.** Público; sin retorno.
- **B.** Cerrar una solicitud pendiente como `RECHAZADO`.
- **D.** `UPDATE … SET estado_vinculacion = 'RECHAZADO', revocado_por = ?, revocado_at = now(), motivo_revocacion = ?, version = version + 1 WHERE organizacion_id = ? AND id = ?`. **Reutiliza las columnas `revocado_*`** para el rechazo (Javadoc, línea 118, y comentario de V5, línea 24).
- **E.** `AgenteService.rechazar` (línea 145). En la base, el `CHECK` de `RECHAZADO` exige `revocado_por`, `revocado_at` y un motivo con contenido.
- **F.** Igual que `aprobar`.
- **H.** Evita columnas `rechazado_*` que serían casi siempre `NULL`; el estado distingue el significado.
- **I.** `AgentesIT.rechazarUnaSolicitudPendienteYValidarEntradas`.
- **J.** «¿Cómo sé si `revocado_por` rechazó o revocó?» Por `estado_vinculacion`: `RECHAZADO` nunca tiene `aprobado_*`; `REVOCADO` siempre.
- **C y G.** `org`, `id`, usuario y motivo.

## 14. `public void revocar(UUID org, UUID id, UUID usuario, String motivo)` (líneas 124–127)

- **A, B, D.** Igual que `rechazar`, con `estado_vinculacion = 'REVOCADO'`.
- **E.** `AgenteService.revocar` (línea 158). En la base, el `CHECK` de `REVOCADO` exige **además** `aprobado_por` y `aprobado_at` (conservados), y el trigger impide reescribir la aprobación.
- **I.** `AgentesIT.cicloCompleto…`; `AgenteServiceTest.rechazarSoloUnaSolicitudPendienteYRevocarSoloUnaAprobada…` (verifica `revocar(org, id, usuario, "equipo dado de baja")` con el motivo recortado).
- **J.** «¿Se pierde quién aprobó?» No: `REVOCADO` conserva `aprobado_por` y `aprobado_at`.
- **C, F, G y H.** Análogos a `rechazar`.

## 15. `public void fijarActivo(UUID org, UUID id, UUID activoId)` (líneas 129–131)

- **A.** Público; sin retorno.
- **B.** Asociar o desasociar (`null`) un activo del inventario.
- **D.** `UPDATE agentes_wazuh SET activo_id = ?, version = version + 1 WHERE organizacion_id = ? AND id = ?`.
- **E.** `AgenteService.fijarActivo` (línea 173). En la base, la FK `(organizacion_id, activo_id) → activos` impide un activo de otra organización.
- **H.** No toca la identidad (`fuente_id`, `wazuh_agent_id`), así que el trigger lo permite incluso en `APROBADO`.
- **I.** No hay prueba Java que llame a `fijarActivo` con éxito: `AgenteServiceTest.unAgenteTerminalNoSeModifica…` solo cubre el `409`. Postman tiene «Fijar activo del agente (200; activoId null desasocia)», no ejecutada con Newman.
- **J.** «¿Puede apuntar a un activo borrado?» El servicio exige `deleted_at IS NULL` (`existeActivo`); la FK no lo exige.
- **C, F y G.** `org`, `id`, `activoId`.

## 16. `public boolean existeActivo(UUID org, UUID activoId)` (líneas 133–135)

- **A.** Público; `boolean`.
- **B.** Comprobar que el activo existe, es de la organización y no está borrado lógicamente.
- **D.** `SELECT EXISTS (SELECT 1 FROM activos WHERE organizacion_id = ? AND id = ? AND deleted_at IS NULL)`.
- **E.** `AgenteService.solicitar` (105) y `fijarActivo` (172). Es SQL sobre una **tabla ajena** al módulo.
- **F.** `true` o `false` → el servicio responde `404 "Activo"`.
- **I.** `AgenteServiceTest.solicitarExigeFuenteWazuhDeLaOrganizacionYActivoPropio` (simulado).
- **J.** «¿Por qué no basta la FK?» La FK no mira `deleted_at` y daría un `409 CONFLICTO` genérico en lugar de un `404` claro.
- **C, G y H.** `org` y `activoId`.

## 17. `public void registrarConexion(UUID org, UUID id, String estado, Instant at)` (líneas 141–144)

- **A.** Público; sin retorno. Usa `java.time.Instant` y `java.sql.Timestamp` calificados.
- **B.** Guardar el último estado de conexión **conocido**.
- **C.** `estado` (`DESCONOCIDO`, `NUNCA_CONECTADO`, `CONECTADO` o `DESCONECTADO`) y la fecha de la última conexión (o `null`).
- **D.** `UPDATE agentes_wazuh SET estado_conexion = ?, ultima_conexion_at = ? WHERE organizacion_id = ? AND id = ?`, con `at == null ? null : Timestamp.from(at)`.
- **E.** **Solo** `WazuhPullService.registrarEstados` (línea 535), que calcula el estado a partir de `status` y `lastKeepAlive` del Wazuh Manager. El servicio de `agentes` no lo usa y **no hay endpoint público** que lo exponga.
- **F.** No toca `version` ni `estado_vinculacion`. El `CHECK` de la tabla rechaza `CONECTADO` o `DESCONECTADO` sin fecha («nunca se inventa»).
- **G.** `registrarConexion(A, id, "CONECTADO", 2026-11-20T10:00Z)`.
- **H.** La conexión es un hecho técnico; la vinculación, una decisión humana. Separarlas evita que «conectado» se lea como «aprobado».
- **I.** `WazuhPullIT` (bloque 07): `CONECTADO` para el `001` aprobado y `DESCONOCIDO` para el `002` no aprobado.
- **J.** «¿El Javadoc es correcto?» Dice «lo informará el conector cuando exista»; el conector ya existe (H-AGE-03).

## 18. Cierre para la defensa

**Explicación oral (~1 minuto).** «`AgenteRepositorio` es el único lugar con SQL del módulo. Usa `JdbcTemplate` con sentencias preparadas y un `RowMapper` que convierte cada fila en el record `AgenteResponse`. Todas las consultas filtran por la organización de la sesión. Para la concurrencia tiene dos herramientas: `bloquear`, que hace `SELECT … FOR UPDATE` sobre la fila, y `bloquearIdentidad`, un bloqueo consultivo de PostgreSQL por instancia y agente, que cubre el caso de dos filas distintas para la misma identidad. `disponible` pregunta al catálogo si la tabla existe, para responder 503 en vez de fallar.»

**Preguntas difíciles.**
1. *¿Hay inyección SQL en `listar`, que concatena texto?* No: solo concatena constantes del código; `estado` y `fuenteId` van como parámetros `?`.
2. *¿Por qué `new UUID(0, 0)` en `endpointsVigentes`?* Porque `a.id <> NULL` es `NULL` en SQL y anularía todo el resultado; el UUID cero nunca coincide con un id real generado por `gen_random_uuid()`.
3. *¿Qué pasa si `aprobar` no encuentra la fila?* Actualiza 0 filas sin error; por eso el servicio llama antes a `bloquear` y responde 404 si no existe.
4. *¿Por qué `pg_advisory_xact_lock` y no `pg_advisory_lock`?* La variante `_xact_` se libera sola al terminar la transacción, incluso con excepción; la otra exige liberarla a mano.

**Errores conceptuales a evitar.**
- Decir que `@Repository` genera las consultas (eso es Spring Data con interfaces; aquí la clase es concreta).
- Decir que `FOR UPDATE` bloquea la tabla: bloquea solo las filas leídas.
- Confundir `registrarConexion` con una aprobación.
