# 08_AGENTES — Conceptos clave (para un estudiante que parte de cero)

> Cada concepto que aparece en negrita en `ARCHIVOS/` se explica aquí con diez puntos: **1** definición sencilla, **2** definición técnica, **3** analogía, **4** problema que resuelve, **5** aplicación en IncideSec, **6** por qué se eligió, **7** funcionamiento interno, **8** alternativas, **9** qué pasaría si faltara y **10** cómo defenderlo. Verificado contra el código el 2026-11-25 (`b4b71e8`). No se consultaron fuentes externas en esta tarea: las definiciones técnicas describen el comportamiento estándar de Java, Spring y PostgreSQL tal como lo usa el código; lo no comprobado se marca POR_VERIFICAR.

## C-01. Agente Wazuh, instancia y regla A1

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Un agente es un programa en un equipo que avisa a un servidor Wazuh de lo que pasa en ese equipo |
| 2 | Técnica | Wazuh tiene un *Manager* (recibe eventos de los agentes, cada uno con un id técnico) y un *Indexer* (guarda las alertas). Una **instancia** es una instalación concreta, identificada en IncideSec por `host:puerto` (`AsignacionesWazuh.instancia`) |
| 3 | Analogía | Las cámaras de seguridad de un edificio compartido: varias empresas pueden ver las mismas cámaras, pero el conserje decide cuál es de cada empresa |
| 4 | Problema | Si un Wazuh es compartido, cualquiera con credencial ve todos los agentes; hay que impedir que una organización «adopte» un agente ajeno |
| 5 | En IncideSec | `AgenteService.exigirAsignado` exige que el operador haya asignado `instancia#agente` a la organización, o que la instancia sea `DEDICADA_VERIFICADA` |
| 6 | Por qué | El acceso no prueba la propiedad (`VinculacionWazuh`, Javadoc) |
| 7 | Interno | `AsignacionesWazuh` lee `incidesec.integraciones.wazuh.asignaciones`; `VinculacionWazuh.autorizado` combina asignación y estado de la instancia |
| 8 | Alternativas | Confiar en el nombre o la IP del equipo (falsificable); exigir una instancia por organización (caro para una MYPE) |
| 9 | Si faltara | Una organización podría recibir alertas de equipos de otra |
| 10 | Defensa | «La identidad es fuente + id técnico aprobado por una persona, y el operador decide la propiedad en instalaciones compartidas» |

## C-02. `JdbcTemplate`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una herramienta de Spring para ejecutar SQL escrito a mano sin código repetitivo |
| 2 | Técnica | Clase de `spring-jdbc` que obtiene la conexión del `DataSource` (la de la transacción en curso, si la hay), prepara la sentencia, enlaza parámetros, recorre el `ResultSet`, cierra recursos y traduce `SQLException` a la jerarquía `DataAccessException` |
| 3 | Analogía | Un camarero: tú dices el plato (SQL) y él se encarga de la cocina, los platos y la limpieza |
| 4 | Problema | El JDBC puro exige abrir y cerrar conexiones, sentencias y resultados en cada consulta, con riesgo de fugas |
| 5 | En IncideSec | `AgenteRepositorio` usa `query`, `queryForObject` y `update` |
| 6 | Por qué | Control total del SQL (`FOR UPDATE`, `pg_advisory_xact_lock`, `to_regclass`, `RETURNING`) y sin entidad JPA sobre una tabla que puede no existir |
| 7 | Interno | Participa en la transacción de Spring a través de `DataSourceUtils`: dentro de un método `@Transactional` todas las sentencias usan la misma conexión |
| 8 | Alternativas | JPA/Hibernate (entidades), Spring Data JDBC, jOOQ, MyBatis |
| 9 | Si faltara | Habría que escribir JDBC puro o crear entidades JPA que validarían el esquema al arrancar |
| 10 | Defensa | «Elegimos SQL explícito porque necesitamos funciones propias de PostgreSQL y bloqueos precisos» |

## C-03. `RowMapper`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una receta para convertir una fila de la base en un objeto Java |
| 2 | Técnica | Interfaz funcional `T mapRow(ResultSet rs, int rowNum)`; `JdbcTemplate.query` la llama por cada fila |
| 3 | Analogía | Un molde que convierte cada fila de una planilla en una ficha |
| 4 | Problema | Evitar repetir la lectura columna a columna en cada consulta |
| 5 | En IncideSec | `AgenteRepositorio.MAPA` construye `AgenteResponse` (16 columnas) |
| 6 | Por qué | Una sola definición para `porId`, `bloquear` y `listar` |
| 7 | Interno | Es una lambda compilada como `lambda$static$0`; se crea una vez en el bloque `static` |
| 8 | Alternativas | `BeanPropertyRowMapper` o `DataClassRowMapper` (por nombre de columna, más «mágicos») |
| 9 | Si faltara | Cada método repetiría 16 lecturas |
| 10 | Defensa | «El orden del `SELECT` y del record coincide y se lee por nombre de columna, no por posición» |

## C-04. Sentencia preparada y parámetros `?`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El SQL y los datos viajan por separado, así un dato nunca se convierte en una orden |
| 2 | Técnica | `PreparedStatement` con marcadores `?` enlazados por posición; el servidor recibe el texto y los valores aparte |
| 3 | Analogía | Un formulario con casillas: lo que escribes en «nombre» no puede cambiar el formulario |
| 4 | Problema | **Inyección SQL** |
| 5 | En IncideSec | Todas las sentencias del repositorio; incluso la clave del *advisory lock* va como `?` |
| 6 | Por qué | Es la defensa estándar y no depende de escapar texto |
| 7 | Interno | `JdbcTemplate` crea el `PreparedStatement` y llama a `setObject` por cada argumento |
| 8 | Alternativas | Escapar a mano (frágil); procedimientos almacenados |
| 9 | Si faltara | Un id técnico como `x'; DROP TABLE …` podría ejecutarse |
| 10 | Defensa | «En `listar` el SQL es dinámico, pero solo se concatenan constantes del código; los valores van siempre como parámetros» |

## C-05. `SELECT … FOR UPDATE` (bloqueo pesimista de fila)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Leer una fila y «reservarla» para que nadie más la cambie hasta terminar |
| 2 | Técnica | Bloqueo de fila exclusivo para actualización, retenido hasta el `COMMIT` o `ROLLBACK`; otra transacción que pida el mismo bloqueo espera |
| 3 | Analogía | Sacar un expediente del archivo: mientras lo tienes, nadie más lo modifica |
| 4 | Problema | Dos aprobaciones simultáneas que leen `SOLICITADO` y aprueban ambas (condición de carrera) |
| 5 | En IncideSec | `AgenteRepositorio.bloquear`, usado por `aprobar`, `rechazar`, `revocar` y `fijarActivo` |
| 6 | Por qué | La regla de transición depende del valor actual; el bloqueo garantiza que no cambie entre la lectura y la escritura |
| 7 | Interno | PostgreSQL marca la tupla como bloqueada; la segunda transacción espera y, al liberarse, relee la versión confirmada (en READ COMMITTED) |
| 8 | Alternativas | Concurrencia optimista (`WHERE version = ?`); un `UPDATE … WHERE estado = 'SOLICITADO'` condicional y comprobar filas afectadas |
| 9 | Si faltara | Varias aprobaciones podrían ganar, con auditoría duplicada (lo detectaría `AgentesIT.aprobacionesConcurrentes…`) |
| 10 | Defensa | «Cuatro hilos, un solo éxito y un solo evento: lo prueba una IT» |

## C-06. Bloqueo consultivo (*advisory lock*) de transacción

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Un candado con nombre que no protege ninguna fila: sirve para que dos procesos se pongan de acuerdo |
| 2 | Técnica | `pg_advisory_xact_lock(bigint)` toma un bloqueo exclusivo sobre un número elegido por la aplicación, liberado al terminar la transacción |
| 3 | Analogía | Un turno con número para una ventanilla que no existe físicamente |
| 4 | Problema | Dos filas **distintas** (dos fuentes) para la misma identidad: `FOR UPDATE` no las relaciona |
| 5 | En IncideSec | `bloquearIdentidad` (`"agente-wazuh:" + instancia + "#" + agente`) y `FuenteRepositorio.bloquearInstancia` (`"instancia-wazuh:" + instancia`) |
| 6 | Por qué | Sin DDL: no hace falta una tabla de identidades |
| 7 | Interno | `hashtextextended(texto, 0)` convierte la clave en `bigint`; colisiones posibles, pero solo causan esperas de más |
| 8 | Alternativas | Una tabla `identidades_wazuh` con clave única; un bloqueo a nivel de aplicación (no sirve con varias instancias del backend) |
| 9 | Si faltara | Dos aprobaciones simultáneas en dos fuentes de la misma instancia podrían quedar vigentes |
| 10 | Defensa | «El índice único protege una fuente; el bloqueo consultivo, la instancia» |

## C-07. Índice único parcial

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una regla «no repetir» que solo se aplica a algunas filas |
| 2 | Técnica | `CREATE UNIQUE INDEX … WHERE <condición>`: la unicidad se exige solo entre las filas que cumplen la condición |
| 3 | Analogía | «Una sola matrícula activa por alumno»; las anuladas no cuentan |
| 4 | Problema | Impedir duplicados vigentes sin perder el historial de rechazos y revocaciones |
| 5 | En IncideSec | `ux_agentes_wazuh_vigente (fuente_id, wazuh_agent_id) WHERE wazuh_agent_id IS NOT NULL AND estado IN ('SOLICITADO','APROBADO')` |
| 6 | Por qué | Permite volver a solicitar tras un cierre y varias solicitudes sin id |
| 7 | Interno | Solo las filas que cumplen el `WHERE` entran en el índice; una inserción que choque lanza SQLSTATE 23505 → `DuplicateKeyException` |
| 8 | Alternativas | Unicidad completa (impediría el historial); comprobar en Java (condición de carrera) |
| 9 | Si faltara | Dos solicitudes concurrentes del mismo agente sin endpoint quedarían vigentes |
| 10 | Defensa | «`AGENTE_DUPLICADO` lo produce la base, no un `if`» |

## C-08. Clave foránea compuesta multiorganización

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una referencia que exige que ambos registros sean de la misma empresa |
| 2 | Técnica | `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id)`, apoyada en un `UNIQUE (organizacion_id, id)` en la tabla destino |
| 3 | Analogía | Una factura que solo puede citar clientes de la misma sucursal |
| 4 | Problema | Que un error de código asocie datos de dos organizaciones |
| 5 | En IncideSec | 5 FK compuestas en `agentes_wazuh` (fuente, activo y tres usuarios) |
| 6 | Por qué | **Defensa en profundidad**: el aislamiento no depende solo de Java |
| 7 | Interno | PostgreSQL busca la pareja en el índice único del destino al insertar o actualizar |
| 8 | Alternativas | FK simple a `id` (no impide cruces); seguridad a nivel de fila (RLS) |
| 9 | Si faltara | Un `INSERT` erróneo podría mezclar organizaciones (lo prueban `AgentesIT` y `AgentesWazuhMigracionIT`) |
| 10 | Defensa | «Ni por SQL directo se asocia una fuente de otra organización» |

## C-09. Restricción `CHECK`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una condición que toda fila debe cumplir siempre |
| 2 | Técnica | Expresión booleana evaluada en cada `INSERT` y `UPDATE`; si es falsa, SQLSTATE 23514 |
| 3 | Analogía | Un formulario que no se acepta sin firma |
| 4 | Problema | Estados incoherentes (aprobado sin aprobador, conectado sin fecha) |
| 5 | En IncideSec | 7 `CHECK` de tabla y varios de columna en V5 |
| 6 | Por qué | Las reglas valen para cualquier escritor, no solo para el backend |
| 7 | Interno | `estado <> 'X' OR (…)` expresa «si X, entonces …» |
| 8 | Alternativas | Solo validar en Java; triggers |
| 9 | Si faltara | Un `UPDATE` manual podría dejar datos que el servicio no espera |
| 10 | Defensa | «Cada estado tiene sus columnas obligatorias, y la base lo garantiza» |

## C-10. Trigger PL/pgSQL

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Código que la base ejecuta sola cuando alguien cambia una tabla |
| 2 | Técnica | `CREATE TRIGGER … BEFORE UPDATE OR DELETE … FOR EACH ROW EXECUTE FUNCTION f()`, con `OLD` y `NEW` disponibles y `RAISE EXCEPTION` para abortar |
| 3 | Analogía | Un guardia en la puerta del archivo que revisa cada cambio |
| 4 | Problema | Reglas que comparan el antes y el después (transiciones), imposibles con un `CHECK` |
| 5 | En IncideSec | `fn_validar_agente_wazuh` (fuente `WAZUH`) y `fn_proteger_agente_wazuh` (sin `DELETE`, transiciones, inmutabilidad) |
| 6 | Por qué | La máquina de estados se cumple aunque alguien escriba por SQL |
| 7 | Interno | `BEFORE`: se ejecuta antes de escribir; si lanza excepción, la sentencia falla y la transacción queda abortada |
| 8 | Alternativas | Solo Java; reglas en vistas o permisos |
| 9 | Si faltara | Un `UPDATE` manual podría reactivar un `REVOCADO` |
| 10 | Defensa | «Java da el mensaje claro; el trigger es la red de seguridad» |

## C-11. Máquina de estados

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una lista cerrada de situaciones y de pasos permitidos entre ellas |
| 2 | Técnica | Conjunto de estados y transiciones válidas; las demás se rechazan |
| 3 | Analogía | Un trámite: presentado → aprobado o rechazado; aprobado → anulado |
| 4 | Problema | Evitar saltos imposibles (revocar algo nunca aprobado) |
| 5 | En IncideSec | `SOLICITADO → APROBADO | RECHAZADO`; `APROBADO → REVOCADO` (`00_MAPA_DEL_MODULO.md` §4) |
| 6 | Por qué | Trazabilidad: cada cambio tiene responsable, fecha y motivo |
| 7 | Interno | Comprobación en Java bajo `FOR UPDATE` y en el trigger |
| 8 | Alternativas | Un campo libre de estado (sin reglas) |
| 9 | Si faltara | Estados contradictorios y auditoría sin sentido |
| 10 | Defensa | «Cada transición es un endpoint con su permiso» |

## C-12. Transacción declarativa (`@Transactional`) y `REQUIRES_NEW`

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Todo o nada: o se guardan todos los cambios de una operación o ninguno |
| 2 | Técnica | El proxy de Spring abre la transacción antes del método y hace `COMMIT` al salir o `ROLLBACK` ante una `RuntimeException`; `REQUIRES_NEW` suspende la actual y abre otra independiente |
| 3 | Analogía | Una transferencia bancaria: no se descuenta sin acreditar |
| 4 | Problema | Que quede un agente aprobado sin auditoría, o una auditoría sin cambio |
| 5 | En IncideSec | Los 7 métodos públicos de `AgenteService`; `AuditoriaService.registrar` usa `REQUIRES_NEW` para que el rechazo A1 sobreviva al `ROLLBACK` |
| 6 | Por qué | Coherencia entre `agentes_wazuh` y `eventos_auditoria` |
| 7 | Interno | Solo funciona en llamadas a través del proxy (desde otro *bean*); `exigirAsignado` es privado y corre dentro de la transacción del llamador |
| 8 | Alternativas | Transacciones programáticas (`TransactionTemplate`, que usa `AuditoriaService`) |
| 9 | Si faltara | Escrituras parciales; los bloqueos `FOR UPDATE` y consultivos durarían una sola sentencia |
| 10 | Defensa | «Si la auditoría del éxito falla, se revierte el cambio; si se rechaza por A1, el rechazo queda auditado igual» |

## C-13. Autorización por método (`@PreAuthorize`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una etiqueta que dice qué permiso hace falta para usar un método |
| 2 | Técnica | Anotación de Spring Security evaluada por un interceptor AOP antes de invocar el método; `hasAuthority('PERM_X')` compara con las autoridades del principal |
| 3 | Analogía | El cartel «solo personal autorizado» de cada sala |
| 4 | Problema | Que cualquier usuario autenticado apruebe agentes |
| 5 | En IncideSec | Los 7 *handlers* de `AgenteController`, con `AGENTES_LEER`, `AGENTES_SOLICITAR` o `AGENTES_APROBAR` |
| 6 | Por qué | Permisos por recurso (`CLAUDE.md`, «Seguridad») |
| 7 | Interno | Si falla, `AccessDeniedException` → `GlobalExceptionHandler.denegado` → `403 ACCESO_DENEGADO` |
| 8 | Alternativas | Reglas por URL en `SecurityConfig`; comprobación manual en el servicio |
| 9 | Si faltara | Bastaría una sesión para aprobar |
| 10 | Defensa | «Solicitar no es aprobar: lo prueba `AgentesIT`» |

## C-14. Bean Validation (`@Valid`, `@NotBlank`, `@Size`, `@Pattern`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Reglas escritas sobre los campos que se revisan solas antes de procesar la petición |
| 2 | Técnica | Especificación Jakarta Validation (implementación Hibernate Validator); `@Valid` en un `@RequestBody` hace que Spring MVC valide y lance `MethodArgumentNotValidException` |
| 3 | Analogía | El control de equipaje antes de embarcar |
| 4 | Problema | Datos mal formados que llegan al servicio o a la base |
| 5 | En IncideSec | `SolicitarRequest`, `AprobarRequest`, `RechazarRequest` y `RevocarRequest` |
| 6 | Por qué | Declarativo, uniforme y con `400` sin revelar valores |
| 7 | Interno | `@NotBlank` usa `trim()`; `@Pattern` y `@Size` aceptan `null` (H-AGE-06) |
| 8 | Alternativas | Validación manual en el servicio |
| 9 | Si faltara | La base rechazaría con `409` genérico o `500` |
| 10 | Defensa | «Validamos en el DTO y otra vez en la base» |

## C-15. Record de Java

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una clase corta para transportar datos que no cambian |
| 2 | Técnica | Clase `final` implícita con campos `private final`, constructor canónico, accesores, `equals`, `hashCode` y `toString` generados (Java 16+) |
| 3 | Analogía | Un formulario impreso: se rellena una vez y no se corrige |
| 4 | Problema | Escribir a mano *getters*, `equals` y `toString` |
| 5 | En IncideSec | Los 6 DTO de `AgenteDtos` |
| 6 | Por qué | Regla del proyecto: DTO como records |
| 7 | Interno | Los miembros se ven con `javap -p`; no están en el fuente |
| 8 | Alternativas | Clases con Lombok; clases manuales |
| 9 | Si faltara | Más código y riesgo de errores en `equals` |
| 10 | Defensa | «Cero métodos explícitos; su `toString` incluye todos los campos, por eso no se registran (H-AGE-12)» |

## C-16. Reautenticación

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Volver a pedir la contraseña antes de una acción delicada |
| 2 | Técnica | `PoliticaAutenticacionService.reautenticar` compara con BCrypt, limita intentos por usuario y responde `403`/`429` |
| 3 | Analogía | El cajero que pide el PIN otra vez para una transferencia grande |
| 4 | Problema | Una sesión robada o un equipo desatendido |
| 5 | En IncideSec | `aprobar` (`APROBAR_AGENTE_WAZUH`) y `revocar` (`REVOCAR_AGENTE_WAZUH`) |
| 6 | Por qué | Decisión D-V5-07 |
| 7 | Interno | Clave del limitador `reauth:<usuarioId>`; un fallo se audita en transacción propia |
| 8 | Alternativas | Doble control (D-V5-06, futuro); segundo factor |
| 9 | Si faltara | Con una sesión robada se podría aprobar un agente ajeno |
| 10 | Defensa | «`403` y no `401`, para no cerrar la sesión por una contraseña mal escrita» |

## C-17. Detección de capacidad y degradación explícita (`503`)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Preguntar si algo existe antes de usarlo y decir con claridad que no está disponible |
| 2 | Técnica | `SELECT to_regclass('public.agentes_wazuh') IS NOT NULL`; si es falso, `503 AGENTES_NO_DISPONIBLE` |
| 3 | Analogía | Un ascensor con el cartel «fuera de servicio» en vez de abrir la puerta al vacío |
| 4 | Problema | El mismo JAR en bases con y sin V5 |
| 5 | En IncideSec | `AgenteRepositorio.disponible` y `AgenteService.exigirDisponible` |
| 6 | Por qué | «Nunca un éxito simulado» (D-V5-08) |
| 7 | Interno | Una consulta de catálogo por petición |
| 8 | Alternativas | Bandera de configuración; fallar al arrancar |
| 9 | Si faltara | `500` con «relation does not exist» |
| 10 | Defensa | «Probado con un *mock* que devuelve `false`» |

## C-18. Inyección por constructor

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El objeto recibe lo que necesita al nacer |
| 2 | Técnica | Spring llama al único constructor y resuelve cada parámetro con un *bean* |
| 3 | Analogía | Un técnico que llega con sus herramientas en vez de buscarlas |
| 4 | Problema | Dependencias ocultas y difíciles de simular |
| 5 | En IncideSec | Las 3 clases del paquete |
| 6 | Por qué | Campos `final` y pruebas con `new` (`AgenteServiceTest`) |
| 7 | Interno | Con un solo constructor no hace falta `@Autowired` |
| 8 | Alternativas | `@Autowired` en campos |
| 9 | Si faltara | Pruebas unitarias más difíciles |
| 10 | Defensa | «El test construye el servicio con *mocks*, sin Spring» |

## C-19. Caché de consultas e invalidación (TanStack Query)

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | El navegador recuerda la última lista y la vuelve a pedir cuando algo cambia |
| 2 | Técnica | `useQuery` guarda datos por clave (`['agentes', estado]`); `invalidateQueries(['agentes'])` marca obsoletas todas las claves con ese prefijo y las vuelve a pedir |
| 3 | Analogía | Una pizarra que se borra cuando llega una noticia nueva |
| 4 | Problema | Mostrar un estado viejo tras aprobar o revocar |
| 5 | En IncideSec | `useAgentes` y `useAccionAgente` |
| 6 | Por qué | Mostrar siempre el estado real del servidor |
| 7 | Interno | La relectura ocurre tras `onSuccess` de la mutación |
| 8 | Alternativas | Actualización optimista; recargar la página |
| 9 | Si faltara | La tabla diría «Solicitado» tras aprobar |
| 10 | Defensa | «La prueba de frontend comprueba que tras aprobar aparece "Aprobado"» |

## C-20. Bloque de texto (*text block*) de Java

| # | Punto | Contenido |
|---:|---|---|
| 1 | Sencilla | Una forma de escribir cadenas de varias líneas en Java |
| 2 | Técnica | Literal delimitado por `"""` (Java 15+), con indentación común eliminada |
| 3 | Analogía | Pegar un párrafo sin poner comillas en cada línea |
| 4 | Problema | SQL largo ilegible con concatenaciones |
| 5 | En IncideSec | `SELECT`, `endpointsVigentes`, `agenteAprobado` e `insertar` |
| 6 | Por qué | Legibilidad |
| 7 | Interno | El compilador lo convierte en una constante `String` normal |
| 8 | Alternativas | Concatenación; archivos `.sql` externos |
| 9 | Si faltara | Más errores de espacios entre fragmentos |
| 10 | Defensa | «No cambia la seguridad: los valores siguen siendo parámetros» |

## Cierre

**Explicación oral (~1 minuto).** «El módulo combina conceptos de tres capas. En la base: claves foráneas compuestas, `CHECK`, un índice único parcial y triggers que hacen cumplir la máquina de estados. En el backend: `JdbcTemplate` con sentencias preparadas, transacciones, bloqueos de fila y bloqueos consultivos, autorización por método, validación declarativa y reautenticación. En el frontend: una caché que se invalida tras cada acción. Cada concepto responde a un riesgo concreto: inyección, carreras, fuga entre organizaciones o un estado falso en pantalla.»

**Preguntas difíciles.**
1. *¿Qué diferencia hay entre `FOR UPDATE` y un *advisory lock*?* El primero bloquea filas leídas; el segundo, un número acordado por la aplicación, sin fila asociada.
2. *¿Por qué no basta un `CHECK` para las transiciones?* Un `CHECK` solo ve la fila nueva; una transición compara la vieja con la nueva, y eso exige un trigger.
3. *¿`@Transactional` funciona en `exigirAsignado`?* No tiene anotación ni la necesita: es privado y se ejecuta dentro de la transacción de `solicitar` o `aprobar`.

**Errores conceptuales a evitar.**
- Confundir validación (forma del dato) con autorización (quién puede).
- Creer que los bloqueos duran más allá de la transacción.
- Decir que el frontend «guarda» el estado oficial.
