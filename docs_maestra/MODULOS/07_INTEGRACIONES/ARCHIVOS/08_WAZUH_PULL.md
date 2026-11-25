# 07_INTEGRACIONES — Cliente PULL de Wazuh

> Código (43 métodos y constructores explícitos):
> - `servicio/OperacionesWazuh.java` (40 líneas, 2 tipos, 3);
> - `servicio/WazuhNormalizador.java` (171 líneas, 2 tipos, 8);
> - `servicio/WazuhPullService.java` (622 líneas, 9 tipos, 30);
> - `servicio/SondeoWazuhProgramado.java` (28 líneas, 1 tipo, 2).
>
> Tablas `senales`, `senales_wazuh`, `ejecuciones_ingesta` (cursor), `agentes_wazuh` (lectura y estado de conexión, a través de `agentes.AgenteRepositorio`) y `eventos_auditoria`. Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Apagado por defecto:** `incidesec.integraciones.wazuh.pull-habilitado=false`. Con la bandera apagada, `sondear` e `inspeccionar` responden 503 `WAZUH_PULL_DESHABILITADO` y el sondeo automático no hace nada.

**Una alerta es una señal `PENDIENTE`:** no crea incidentes, y su nivel Wazuh (0–15, escalado a 0–100) **no** es el riesgo P × I de IncideSec.

## 1. `OperacionesWazuh` (`final`, líneas 12–40)

- **A.** Record de paquete `Operacion(metodo, ruta)` (14–15). `INDICE = "wazuh-alerts-[a-z0-9*_.-]{0,80}"`. Lista `PERMITIDAS`:
  - `POST /security/user/authenticate` (Manager: obtener el JWT);
  - `GET /` (Manager e Indexer: identificación);
  - `GET /agents?select=…&limit=…(&agents_list=…)` (Manager: solo con los parámetros que usa IncideSec y hasta 100 ids);
  - `POST /<INDICE>/_search` (Indexer: buscar alertas).
- **B.** Lista **cerrada** de operaciones de **solo lectura** (D-WZ-10).
- **H.** Cualquier otra combinación de método y ruta (borrar agentes, cambiar grupos o reglas, Active Response, reinicios, escribir o borrar índices) se rechaza **antes de salir** del servidor, aunque la credencial tuviera privilegios. El comodín `*` del índice no amplía la consulta a otros índices (auditoría M-6).

| Elemento (líneas) | Resumen |
|---|---|
| `private OperacionesWazuh()` (28–29) | Impide instanciar |
| `static boolean permitida(String metodo, String ruta)` (31–34) | `true` si algún par coincide **entero** (`matches`) |
| `static void exigir(String metodo, String ruta)` (37–39) | Si no está permitida → `ClienteHttpsFijado.Fallo("OPERACION_NO_PERMITIDA")` (un error remoto controlado, no un 500) |

- **I.** `ConsolidacionIntegracionesTest.soloSePermitenLasOperacionesDeLectura`.
- **J.** «¿Y si alguien configura una credencial de administrador de Wazuh?» IncideSec igualmente solo puede leer: la lista se aplica en `WazuhPullService.enviar`, por donde pasa **toda** llamada.

## 2. `WazuhNormalizador` (`final`, sin red ni BD, líneas 28–171)

### 2.0 La clase

- **A.** `FECHA_WAZUH = yyyy-MM-dd'T'HH:mm:ss[.SSS][.SS][.S]xx`; `CONTROL` (incluye sustitutos sueltos, uso privado y no asignados); `IPV4` sin ceros a la izquierda (`010` sería octal en otros analizadores); `IPV6`; `MAX_GRUPOS = 20`. Record `Alerta` (39–42) con los campos de `senales` y `senales_wazuh`.
- **B.** Normalizar **una** alerta del Indexer (campo `_source`).
- **H.**
  - La organización **no** sale de la alerta (ni de `agent.name`, `agent.ip`, los grupos o el manager): la fijan la fuente autenticada y el registro aprobado de agentes.
  - Identidad = clave de la fuente + `id` de la alerta.
  - Solo se conserva un subconjunto técnico: **nunca** `full_log` ni el documento completo.

| Elemento (líneas) | Resumen |
|---|---|
| `private WazuhNormalizador()` (44–45) | Impide instanciar |
| `private static Rechazo no(String)` (47–49) | Atajo |
| `private static String detalle(JsonNode a, String severidadDefender)` (102–123) | JSON acotado: hasta 20 grupos (64 caracteres cada uno), `decoder`, `location`, `manager` y la severidad de Defender |
| `static String recortar(String, int max)` (126–128) | Recorta por **puntos de código** (no parte un par sustituto) para respetar `VARCHAR(max)` |
| `private static String texto(JsonNode, int max, String codigo)` (130–138) | **Solo texto**: un número perdería ceros a la izquierda (`"001"` → 1) o precisión y fusionaría ids distintos. Vacío → `null`; largo o con control → `Rechazo` |
| `private static String ip(JsonNode)` (141–154) | Solo literales IPv4 o IPv6 (con `:` no hay consulta DNS); un `srcip` inválido **se descarta** sin tumbar la alerta |
| `private static Instant fecha(JsonNode, Clock)` (156–170) | Formato Wazuh o ISO-8601, dentro del rango de `NormalizadorSenal`; si no → `FECHA_INVALIDA` |

### 2.1 `static Alerta normalizar(JsonNode a, String indexerDocumentoId, Clock reloj)` (líneas 52–99)

- **D.**
  1. Objeto (`ALERTA_INVALIDA`); `id` obligatorio (`SIN_IDENTIFICADOR`).
  2. `rule.id` obligatorio (`REGLA_INVALIDA`).
  3. `rule.level`: entero exacto de 0 a 15, o un texto de 1–2 dígitos (`NIVEL_INVALIDO`): `12.9` o `4294967305` no valen.
  4. `rule.description`.
  5. `agent.id` obligatorio (`AGENTE_INVALIDO`); `agent.name`.
  6. `data.win.system.eventID`, `channel` y `providerName`; la amenaza y la severidad **solo** si el proveedor es Windows Defender (no se inventa una amenaza).
  7. `ip`, `fecha` y el id del documento (≤ 512).
  8. Severidad = `round(nivel × 100 / 15)`.
  9. Título `Wazuh regla <id>: <descripción>` recortado a 250 caracteres; descripción con la regla, el agente, la amenaza y el evento de Windows.
  10. Huella con `NormalizadorSenal.hash`.
- **I.** `WazuhNormalizadorTest` (15 pruebas).
- **J.** «¿Por qué se rechaza un `agent.id` numérico?» Porque `001` y `1` son agentes distintos para Wazuh; convertirlo a número los fusionaría.

## 3. `WazuhPullService` (líneas 56–622; *bean* creado en `WazuhPullConfig`)

### 3.0 La clase y sus tipos

- **A.** Constantes:
  - `TAMANO_PAGINA = 100` y `MAX_PAGINAS = 10`;
  - `VENTANA_INICIAL_HORAS = 24` y `SOLAPE_SEGUNDOS = 600`;
  - `LOTE_AGENTES = 100`;
  - `MAX_HORAS_RECUPERACION = 72` y `MAX_PAGINAS_RECUPERACION = 50`;
  - `MAX_EXCLUIDOS = 10 000` (`index.max_terms_count` de OpenSearch es 65 536);
  - `PRESUPUESTO_MS = 120 000`;
  - `MAX_AGENTES_VISIBLES = 500`.

  `enCurso` es un conjunto en memoria con las fuentes que se están sondeando.
- **Tipos internos:**

| Tipo (líneas) | Componentes | Nota |
|---|---|---|
| record `Resultado` (58–60) | `paginas`, `recibidas`, `registradas`, `duplicadas`, `rechazadas`, `hayMas`, `agentes`, `agentesActualizados` y `recuperadas` | Respuesta del sondeo |
| interfaz `AlmacenCredenciales` (63–72) | `buscar(org, Fila, proposito)` (abstracto, línea 66) y `default gestiona(…)` (69–71, devuelve `false`); constante `NINGUNO` (una lambda que no cuenta) | La implementa `CredencialSalienteService` (V7) |
| record `Credencial(usuario, password)` (74–79) | `toString()` (76–78) devuelve `Credencial[***]` | Nunca se registra |
| record `Paso(paso, estado, codigo)` (178–179) | `OK`, `FALLO` u `OMITIDO`, con un código cerrado | Asistente |
| record `AgenteVisible(id, nombre, sistemaOperativo, estado)` (182–183) | Datos informativos de Wazuh | — |
| record `Inspeccion(pasos, instancia, clusterUuid, versionIndexer, versionManager, agentes)` (185–187) | — | Resultado de `inspeccionar` |
| clase `Conteo` (312–315) | Contadores mutables y el límite de tiempo; constructor implícito | — |
| record `Hit(documentoId, fuente, cursor)` (422–423) | Una alerta y su cursor `timestamp|id` | — |

- **B.** Consultar Wazuh a pedido (botón «Consultar ahora») y de forma automática según el intervalo de la fuente:
  - **alertas:** Wazuh Indexer, `POST {endpoint}/{indice}/_search` filtrado por los `agent.id` **aprobados** de la fuente, ordenado por `(timestamp, id)` con `search_after`, de forma incremental desde el cursor guardado, más un barrido aparte que relee el solape;
  - **agentes:** Wazuh Manager API (opcional, `managerUrl`). Solo actualiza el estado de conexión de agentes **ya aprobados**.
- **H.**
  - **Credenciales:** primero la V7 registrada desde la interfaz; si no hay, la referencia del operador `env:INCIDESEC_WAZUH_CRED_*`, cuyo JSON `{organizacion, destino, usuario, password}` solo vale si coinciden la organización y el destino `host:puerto`. Un ADMIN no puede mandarla a otro servidor ni usar la de otra empresa.
  - **Idempotente:** la identidad de la señal tiene un índice único. El cursor se guarda **después** de cada página: si algo falla entre los dos pasos, la página se vuelve a leer y la deduplicación la absorbe.
  - **Una instancia del backend:** la exclusión de sondeos es en memoria (atajo anotado en el código; con réplicas haría falta `pg_advisory_lock` por fuente).

| Elemento (líneas) | Resumen |
|---|---|
| `WazuhPullService(habilitado, fuentes, repo, ingesta, agentes, auditoria, destinos, http, entorno, reloj, vinculacion, almacen)` (110–125) | 12 dependencias inyectadas por `WazuhPullConfig` |
| `Resultado sondear(actor, fuenteId)` (127–129) | Delega con `recuperarHoras = null` |
| `boolean habilitado()` (307–309) | La bandera (para `FuenteController.capacidades`) |
| `static boolean vencida(Programable, Instant)` (171–175) | Sin intentos previos → `true`. Espera = `min(intervalo × 2^min(fallos, 6), max(intervalo, 86 400 s))`: **retroceso exponencial** con un tope de 24 h (o el intervalo, si es mayor) |
| `private static <T> T paso(List<Paso>, String, Supplier<T>)` (278–289) | Ejecuta un paso: `OK` con su valor, o `FALLO` con el código de `Fallo` o de `ApiException` |
| `private static <T> T omitir(List<Paso>, String)` (291–294) | Añade `OMITIDO` y devuelve `null` |
| `private static String token(String, String patron)` (296–298) | El valor si cumple el patrón; si no, `null` |
| `private static String texto(JsonNode)` (301–305) | Texto remoto sin controles, recortado a 200 |
| `private ApiException fallido(org, actor, Fila, motivo)` (417–420) | Audita `WAZUH_SONDEO_FALLIDO` con el motivo y devuelve 502 `WAZUH_NO_DISPONIBLE` con un mensaje genérico |
| `private static Instant fecha(String)` (541–548) | `lastKeepAlive` ISO o `null` |
| `private static String basic(Credencial)` (596–598) | Cabecera `Basic base64(usuario:password)` |
| `private static String base(Validado)` (600–603) | Ruta base del endpoint sin barra final |
| `private static JsonNode leer(String)` (605–613) | Configuración de la fuente; si no es un objeto válido → 409 `FUENTE_NO_SONDEABLE` |
| `private static JsonNode leerRemoto(Respuesta)` (615–621) | JSON remoto; si no se puede leer → `Fallo("RESPUESTA_INVALIDA")` |

### 3.1 `Resultado sondear(actor, fuenteId, Integer recuperarHoras)` (líneas 131–144)

- **D.** Bandera apagada → 503. `recuperarHoras` fuera de 1..72 → 400 `PARAMETRO_INVALIDO`. Si la fuente ya está en `enCurso` → 409 `SONDEO_EN_CURSO`. `sondearUnico` y, en `finally`, la saca de `enCurso`.
- **I.** `WazuhPullIT.dosSondeosSimultaneosDeLaMismaFuenteNoSeSolapan`.

### 3.2 `int sondearProgramadas()` (líneas 151–169)

- **D.** Bandera apagada → 0. Para cada `Programable` vencida:
  1. lee la fuente;
  2. si no tiene agentes **autorizados** (aprobados y vinculados), la salta **sin red ni auditoría**;
  3. sondea con un actor de sistema `UsuarioAutenticado(null, org, null, null, "SONDEO_PROGRAMADO")` (`actor_id` nulo en la auditoría);
  4. un fallo se registra (solo el código o el nombre de la excepción) y **no** detiene las demás fuentes.
- **F.** Cuántas se sondearon con éxito.
- **I.** `WazuhPullIT.sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos`.

### 3.3 `Inspeccion inspeccionar(actor, fuenteId)` (líneas 193–276)

- **B.** Verificación de **solo lectura** (asistente «Conectar servidor»). No descarga alertas ni escribe en Wazuh.
- **D.** Fuente de la organización, `WAZUH` y con endpoint (409 `FUENTE_NO_VERIFICABLE`). Pasos independientes:
  1. `INDEXER_DESTINO` (`destino`);
  2. `INDEXER_CREDENCIAL` (`credencial`, propósito `INDEXER`);
  3. `INDEXER_AUTENTICACION`: `GET /` con `Basic`, 200 y `cluster_uuid` válido (sin él, `FALLO RESPUESTA_INVALIDA`: sin identidad no hay verificación);
  4. `INDEXER_LECTURA`: `POST /<indice>/_search` con `{"size":0,"track_total_hits":false}`; un 403 → `SIN_PERMISO_LECTURA`;
  5. sin `managerUrl` → `MANAGER OMITIDO NO_CONFIGURADO`;
  6. si no: `MANAGER_DESTINO`, `MANAGER_CREDENCIAL` (`managerReferencia`), `MANAGER_AUTENTICACION` (JWT con forma `[A-Za-z0-9._-]{10,4096}`), `MANAGER_INFO` (`api_version`) y `MANAGER_AGENTES` (hasta 500, sin el `000` del propio Manager).
- **F.** `Inspeccion` con los pasos, la instancia (`host:puerto` del endpoint), `cluster_uuid`, las versiones y los agentes visibles.
- **H.** Cada paso falla con un **código cerrado**: nunca el texto remoto, la URL ni la IP. El JWT del Manager vive solo en memoria durante la llamada.
- **I.** `VerificacionWazuhIT`.

### 3.4 `private Resultado sondearUnico(actor, fuenteId, recuperarHoras)` (líneas 317–389)

- **D.**
  1. Fuente `WAZUH`, `PULL`, activa y con endpoint (409 `FUENTE_NO_SONDEABLE`); índice válido.
  2. `destino` y `credencial(INDEXER)`.
  3. `aprobados(org, f)` y su intersección con `vinculacion.autorizados` (A1): `SIN_ASIGNAR` cuenta los aprobados no autorizados.
  4. Cursor guardado; uno ilegible se descarta (vuelve a la ventana inicial).
  5. **Sin aprobados no se descarga ninguna alerta** (minimización).
  6. Con cursor: **barrido de solape** sobre `[cursor − max(10 min, recuperarHoras), cursor]` (+999 999 ns, porque el *sort* del Indexer trunca a milisegundos), excluyendo los ids ya vistos (`identificadoresEnVentana`; con más de 10 000 no excluye nada). No mueve el cursor.
  7. **Avance** con `search_after` desde el cursor (o desde ahora − 24 h, o − `recuperarHoras`). El cursor solo avanza.
  8. `Fallo` → `fallido("INDEXER:<código>,PAGINAS:n")`; otra `RuntimeException` (base de datos) → `fallido("INDEXER:PROCESADO_ERROR,…")`: el lote se revirtió y el cursor quedó en la última página correcta.
  9. Con `managerUrl`: `sincronizarAgentes`. Un fallo se audita como `WAZUH_SONDEO_FALLIDO MANAGER:…` y el estado queda `FALLIDO`, sin abortar el sondeo de alertas.
  10. Audita `WAZUH_SONDEO` con las páginas, nuevas, recuperadas, duplicadas, rechazadas, aprobados, sin asignar, `HAY_MAS`, `RECUPERAR_HORAS` y `AGENTES`.
- **E.** `FuenteRepositorio`, `IngestaRepositorio`, `IngestaService.procesarLote` (una transacción por página), `AgenteRepositorio` (módulo `agentes`, H-03), `VinculacionWazuh`, `DestinoSaliente`, `ClienteHttpsFijado`, `AlmacenCredenciales` y `AuditoriaService.registrar` (transacción propia).
- **F.** `Resultado`, o 409, 502 o 503.
- **H.**
  - **Sin transacción** en el método: cada página se confirma en su propia transacción. Un sondeo largo no retiene una conexión de base de datos mientras espera a la red.
  - `PRESUPUESTO_MS` corta entre páginas y responde `hayMas = true`.
- **I.** `WazuhPullIT.sondeoPaginadoIncrementalDeduplicadoSoloDeAgentesAprobadosYSinIncidentes`, `masDeMilAlertasPendientesAvanzanSinEstancarseNiPerderNada`, `unAgenteAprobadoDespuesRecuperaSusAlertasConElSolapeORecuperarHoras`, `sinAgentesAprobadosNoSeDescargaNingunaAlerta`, `wazuhCaidoDa502AuditadoYApagadoDa503PorHttp`.
- **J.** «¿Qué pasa con una alerta que el Indexer guardó tarde?» El barrido de solape relee los 10 minutos previos al cursor y solo trae los ids que faltan.

### 3.5 `private boolean barrer(org, f, indexer, indice, cred, agentesIds, excluir, gte, lte, despues, maxPaginas, avanza, Conteo k)` (líneas 396–415)

- **D.** Hasta `maxPaginas`: corta si se agotó el presupuesto (`true`); `buscar`; sin resultados → `false`; procesa la página con `ingesta.procesarLote(ContextoFuente(org, fuente), "WAZUH", null, hits, guardar)`; si `avanza`, `fijarCursor(ejecución, inicio, fin)`; acumula los conteos (y las recuperadas, si no avanza); una página incompleta → `false`. Al agotar las páginas con la última llena → `true` (puede quedar algo).

### 3.6 `private boolean guardar(org, Fila fuente, Hit h, List<String> aprobados)` (líneas 425–441)

- **D.** `WazuhNormalizador.normalizar`. **Mapeo autorizado:** el `agent.id` debe estar en la lista de aprobados leída al iniciar el sondeo; si no → `Rechazo("AGENTE_NO_APROBADO")`. Se comprueba **aunque** la consulta ya filtre: el filtro del Indexer no es una frontera de confianza. `insertarSiNueva`; si ya existía con otra huella → `CONFLICTO_IDENTIDAD`. Si es nueva → `insertarWazuh`.
- **I.** `WazuhPullIT.unIndexerQueIgnoraElFiltroNoColaAlertasDeAgentesNoAprobados`, `MultiempresaWazuhIT.elSondeoDeCadaOrganizacionSoloImportaSuAgente…`.
- **J.** «¿Qué pasa si el Indexer está comprometido y devuelve alertas de otra empresa?» Se rechazan: solo cuenta un `agent.id` aprobado **para esta fuente**.

### 3.7 Otros privados con lógica

| Método (líneas) | Resumen |
|---|---|
| `private Map<String, UUID> aprobados(org, Fila)` (444–451) | Pagina `AgenteRepositorio.listar(org, "APROBADO", fuente, pág, 500)` y devuelve `wazuh_agent_id → id` |
| `private List<Hit> buscar(indexer, indice, cred, agentesIds, excluir, gte, lte, despues)` (458–502) | Construye la consulta: `size 100`, sin `full_log`, *sort* `timestamp` e `id` ascendentes, filtros `exists(id)`, `exists(timestamp)` y `terms(agent.id)`, rango en `epoch_millis`, `must_not terms(id)` y `search_after`. Valida la respuesta: `hits.hits` ≤ 100 y cada `sort` exactamente `[entero, texto]`, con cursor ≤ 512 y sin control → si no, `RESPUESTA_INVALIDA` |
| `private int sincronizarAgentes(m, cred, org, aprobados)` (505–521) | Sin aprobados → −1. JWT y `GET /agents?select=id,status,lastKeepAlive&limit=100&agents_list=…` en lotes de 100 |
| `private int registrarEstados(org, aprobados, Respuesta)` (523–539) | Solo agentes aprobados: `active` → `CONECTADO`, `disconnected` → `DESCONECTADO`, `never_connected` → `NUNCA_CONECTADO`; si no → `DESCONOCIDO`. `AgenteRepositorio.registrarConexion` |
| `private Validado destino(org, actor, Fila, url)` (550–557) | `DestinoSaliente.validar`; un rechazo audita `WAZUH_DESTINO_RECHAZADO CODIGO:…` y responde 409 `DESTINO_NO_PERMITIDO` **genérico** (no es un oráculo de DNS ni de puertos internos) |
| `Credencial credencial(org, actor, Fila, proposito, referencia, Validado)` (564–588) | Ver §3.8 |
| `private Respuesta enviar(Validado, metodo, ruta, cabeceras, cuerpo)` (591–594) | `OperacionesWazuh.exigir` y `http.enviar(destino, metodo, base + ruta, …)` |

### 3.8 `Credencial credencial(org, actor, f, proposito, referencia, destino)` (líneas 564–588)

- **D.**
  1. `almacen.buscar` (V7): si hay una credencial activa descifrable, se usa.
  2. Si V7 **gestiona** ese propósito (hay o hubo filas) pero no es utilizable → audita `WAZUH_CREDENCIAL_RECHAZADA CREDENCIAL_SALIENTE_NO_VIGENTE` y responde 409 `CREDENCIAL_NO_DISPONIBLE`. **No** cae a la referencia del operador: revocar debe cortar el acceso (auditoría A5).
  3. Referencia del operador: solo `env:INCIDESEC_WAZUH_CRED_[A-Z0-9_]{1,60}`. Lee la variable y su JSON; exige `organizacion` igual a la de la sesión, `destino` igual a `host:puerto` validado, usuario y contraseña no vacíos y un usuario sin `:`. Si algo falla → audita `REFERENCIA_NO_LIGADA` y 409 con el **mismo** mensaje.
- **H.** Una credencial del operador queda **ligada** a una organización y a un destino: un ADMIN que cambie el endpoint de su fuente no puede enviarla a su propio servidor.
- **I.** `WazuhPullIT.aislamientoCredencialLigadaYDestinosNoPermitidos`, `CifradoCredencialesTest.unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador`.

## 4. `SondeoWazuhProgramado` (`@Component`, paquete privado, líneas 13–28)

| Elemento (líneas) | Resumen |
|---|---|
| `SondeoWazuhProgramado(WazuhPullService)` (19–21) | Inyección |
| `void revisar()` (23–27) | `@Scheduled`, `initialDelay` y `fixedDelay` = `incidesec.integraciones.wazuh.sondeo-automatico-revision-ms` (120 000): llama a `pull.sondearProgramadas()` |

- **A.** `@ConditionalOnProperty(incidesec.integraciones.wazuh.sondeo-automatico=true, matchIfMissing=true)`: se apaga con `INCIDESEC_WAZUH_SONDEO_AUTOMATICO=false`.
- **H.** `fixedDelay` nunca se solapa consigo mismo; un sondeo manual en curso de la misma fuente hace que esa fuente se omita (`SONDEO_EN_CURSO`). Atajo anotado en el código: supone una sola instancia del backend.
- **I.** `WazuhPullIT.sondeoAutomaticoRespetaIntervalo…`.

## 5. Preguntas de defensa del archivo

1. **«¿IncideSec puede modificar Wazuh?»** No. `OperacionesWazuh` solo admite cuatro operaciones de lectura, comprobadas antes de cada envío.
2. **«¿Cómo se evita mezclar alertas de dos empresas que comparten un Wazuh?»** Solo se piden y se aceptan alertas de agentes aprobados **y** asignados a esa organización (o de una instancia dedicada confirmada), y se vuelve a comprobar cada alerta al guardarla.
3. **«¿Qué pasa si Wazuh está caído?»** 502 genérico, el fallo queda auditado y el sondeo automático espera cada vez más (hasta 24 h).
