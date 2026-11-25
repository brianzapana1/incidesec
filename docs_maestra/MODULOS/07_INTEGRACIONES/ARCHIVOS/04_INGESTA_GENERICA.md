# 07_INTEGRACIONES — Núcleo de ingesta y contrato genérico

> Código (26 métodos y constructores explícitos):
> - `servicio/NormalizadorSenal.java` (115 líneas, 3 tipos, 6);
> - `repositorio/IngestaRepositorio.java` (122 líneas, 3 tipos, 11);
> - `servicio/IngestaService.java` (122 líneas, 3 tipos, 6);
> - `web/IngestaController.java` (47 líneas, 1 tipo, 3).
>
> Tablas `senales`, `ejecuciones_ingesta` y `senales_wazuh` (V1). Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Una señal no es un incidente.** Toda señal nace `PENDIENTE` (valor por defecto de la tabla `senales`). Convertirla en incidente o asociarla es trabajo del módulo `senales` (fuera de este bloque).

## 1. `NormalizadorSenal` (`final`, sin BD, líneas 24–115)

### 1.0 La clase

- **A.** Límites: identificador ≤ 255, título ≤ 250, descripción ≤ 8000, metadatos ≤ 16 384 bytes, profundidad ≤ 5. Fecha válida: desde `2000-01-01T00:00:00Z` hasta ahora + 24 h. `REDACTADO = "[REDACTADO]"`. Tipos internos:
  - record `Normalizada(identificadorExterno, titulo, descripcion, fechaEvento, severidadTecnica, payloadJson, hashOrigen)` (40–42);
  - clase `Rechazo extends RuntimeException` (45–56), sin traza de pila (`super(codigo, null, false, false)`): rechazo de **un** evento con un código fijo.
- **B.** Convertir un `EventoEntrada` del contrato genérico en los campos de `senales`.
- **H.** **Nunca** se devuelve ni se registra el dato recibido: el emisor solo recibe el código. Sin identificador externo estable no hay deduplicación fiable, así que el evento se rechaza.

| Elemento (líneas) | Resumen |
|---|---|
| `Rechazo(String codigo)` (48–51) | Excepción ligera sin pila ni supresión |
| `Rechazo.codigo()` (53–55) | El código (`SIN_IDENTIFICADOR`, `FECHA_INVALIDA`…) |
| `private NormalizadorSenal()` (58–59) | Impide instanciar |

### 1.1 `static Normalizada normalizar(EventoEntrada e, Clock reloj)` (líneas 61–84)

- **D.**
  1. `null` → `EVENTO_VACIO`.
  2. Identificador recortado: vacío → `SIN_IDENTIFICADOR`; largo o con control → `IDENTIFICADOR_INVALIDO`.
  3. Título obligatorio de hasta 250 caracteres, sin control → `TITULO_INVALIDO`.
  4. Descripción opcional; admite saltos de línea, pero no otros controles → `DESCRIPCION_INVALIDA`.
  5. Fecha en rango → si no, `FECHA_INVALIDA`.
  6. Severidad de 0 a 100 → si no, `SEVERIDAD_INVALIDA`.
  7. Metadatos: deben ser objeto (`METADATOS_INVALIDOS`). El tamaño se mide **antes** de redactar (la redacción copia el árbol) y otra vez después → `METADATOS_DEMASIADO_GRANDES`.
  8. `hash(id, titulo, fecha, payload)`.
- **F.** `Normalizada`, o `Rechazo`.
- **I.** `NormalizadorSenalTest` (5 pruebas); `IngestaIT.ingestaParcialConservaLosValidosYReportaMotivosFijos`.

### 1.2 `private static JsonNode redactar(JsonNode n, int nivel)` (líneas 86–103)

- **D.** Profundidad > 5 → `METADATOS_DEMASIADO_ANIDADOS`. En un objeto, cada clave con `\u0000` → `METADATOS_INVALIDOS` (jsonb no admite NUL), y su valor se sustituye por `"[REDACTADO]"` si `ClavesSecretas.parece(clave)`; si no, se recorre. Los arreglos se recorren. Un texto con NUL también se rechaza.
- **H.** El evento se **conserva** con el secreto redactado: perder la señal sería peor que perder un campo.
- **I.** `NormalizadorSenalTest.redactaValoresBajoNombresSecretosEnCualquierNivelYConservaElEvento`, `IngestaIT.metadatosConSecretosSeGuardanRedactados`, `metadatosConNulSeRechazanSinTumbarElLote`.

### 1.3 `static String hash(String id, String titulo, Instant f, String payload)` (líneas 106–114)

- **B.** Huella SHA-256 **informativa** de integridad del evento tal como se guardó. **No** es la clave de deduplicación (esa es el índice único).
- **E.** La reutilizan `CorreoNormalizador` y `WazuhNormalizador`.
- **J.** «¿Para qué sirve si no deduplica?» Para distinguir un **reenvío idéntico** (duplicado inocuo) de un evento **distinto** con la misma identidad (`CONFLICTO_IDENTIDAD` en correo y Wazuh).

## 2. `IngestaRepositorio` (`@Repository`, líneas 11–122)

### 2.0 La clase

- **A.** `JdbcTemplate`. Records `Ejecucion(id, correlacionId, estado, recibidos, registrados, duplicados, fallidos)` (14–15) y `Actividad(ultimoEvento, recientes)` (52–53).
- **B.** Acceso a `senales`, `ejecuciones_ingesta` y `senales_wazuh`. Toda consulta lleva `organizacion_id`. **La deduplicación la hace el índice único de la base**, no el código.

### 2.1 Métodos

| # | Método (líneas) | SQL | Para qué |
|---|---|---|---|
| 1 | `IngestaRepositorio(JdbcTemplate)` (19–21) | — | Trivial |
| 2 | `Optional<Ejecucion> iniciar(org, fuenteId, clave)` (27–34) | `INSERT INTO ejecuciones_ingesta … ON CONFLICT (organizacion_id, fuente_id, idempotencia_clave) WHERE idempotencia_clave IS NOT NULL DO NOTHING RETURNING id, correlacion_id` | **Idempotencia del lote.** Vacío = la clave ya existía. El conflicto **espera** al commit de una transacción concurrente con la misma clave, así que `porIdempotencia` ya ve su resultado final |
| 3 | `Optional<Ejecucion> porIdempotencia(org, fuenteId, clave)` (36–42) | `SELECT … WHERE … idempotencia_clave = ?` | Devolver el resultado guardado de un lote repetido |
| 4 | `void finalizar(org, ejecucionId, estado, recibidos, registrados, duplicados, fallidos)` (44–49) | `UPDATE … finalizada_at = now()` | Cerrar la ejecución |
| 5 | `Actividad actividad(org, fuenteId, desde)` (55–64) | `max(iniciada_at) FILTER (WHERE recibidos > 0)` y `sum(recibidos) FILTER (WHERE iniciada_at >= ?)`, con estado `COMPLETADA` o `PARCIAL` | `VerificacionGatewayService` |
| 6 | `Optional<String> ultimoCursor(org, fuenteId)` (67–72) | Último `cursor_final` no nulo | Cursor del PULL de Wazuh |
| 7 | `void fijarCursor(org, ejecucionId, inicio, fin)` (74–76) | `UPDATE … cursor_inicio, cursor_final` | Guardar el avance de una página |
| 8 | `void insertarWazuh(org, senalId, fuenteId, alertaId, reglaId, nivel, agenteId, agenteNombre, eventoWindows, canalWindows, amenaza, ipOrigen, documentoId, detalleJson)` (79–87) | `INSERT INTO senales_wazuh … ?::inet … ?::jsonb` | Extensión técnica 1:1 de una señal Wazuh, con FK compuestas |
| 9 | `List<String> identificadoresEnVentana(org, tipo, clave, desde, hasta, max)` (93–100) | `SELECT identificador_externo … fecha_evento BETWEEN ? AND ? LIMIT max + 1` | Barrido de solape del PULL: `max + 1` filas indican que la lista está incompleta |
| 10 | `Optional<String> hashExistente(org, tipo, clave, identificador)` (103–108) | `SELECT btrim(hash_origen) …` | Distinguir un duplicado idéntico de un conflicto |
| 11 | `Optional<UUID> insertarSiNueva(org, tipo, clave, identificador, titulo, descripcion, fecha, severidad, hash, payloadJson)` (111–121) | `INSERT INTO senales … ON CONFLICT (organizacion_id, fuente_tipo, fuente_clave, identificador_externo) WHERE identificador_externo IS NOT NULL DO NOTHING RETURNING id` | **Deduplicación atómica**, también entre lotes concurrentes (índice `ux_senales_externas`) |

**A–J común:** **H** `ON CONFLICT DO NOTHING` resuelve la carrera en la base: no hay ventana entre «comprobar» e «insertar». **I** `IngestaIT.lotesConcurrentesConElMismoEventoCreanUnaSolaSenal`, `lotesConcurrentesConLaMismaClaveDeIdempotenciaSeProcesanUnaVez`, `ColectorIngestaIT.peticionesConcurrentesConElMismoEventoRegistranUnaSolaSenal`. **J** «¿Y si dos gateways envían el mismo evento a la vez?» El segundo `INSERT` no inserta nada y el evento cuenta como `DUPLICADA`.

## 3. `IngestaService` (`@Service`, líneas 38–122)

### 3.0 La clase y sus tipos

- **A.**
  - record `ContextoFuente(organizacionId, fuenteId)` (42–43): identidad **ya autenticada** de la fuente;
  - interfaz funcional `Procesador<T>` (46–49) con el método abstracto `boolean procesar(T evento, Fila fuente)` (48): `true` = señal nueva, `false` = ya existía; lanza `Rechazo` si el evento no es aceptable. La implementan las lambdas de `ingerir`, `CorreoIngestaService.ingerir` y `WazuhPullService.barrer`.
- **B.** Núcleo común de la ingesta.
- **H.**
  - **Frontera de confianza:** `ContextoFuente` solo lo produce `AutenticadorColector` (o el cliente PULL para su propia fuente). Aquí **jamás** se toma una organización del payload.
  - **Una transacción por lote**, con **ingesta parcial**: cada evento se acepta o se rechaza por separado. El rechazo no depende de la base, así que no hace falta un *savepoint*.
  - Un error **inesperado** revierte **todo** el lote (incluida la ejecución), así que el emisor puede reintentar con seguridad.

| Elemento (líneas) | Resumen |
|---|---|
| `IngestaService(fuentes, repo, auditoria)` (56–59) | `@Autowired`; reloj del sistema |
| `IngestaService(…, Clock)` (61–66) | Para pruebas |
| `private static ApiException loteInvalido()` (79–81) | 400 `LOTE_INVALIDO` (entre 1 y 100 eventos) |

### 3.1 `IngestaResponse ingerir(ContextoFuente ctx, LoteRequest lote)` (líneas 69–77)

- **A.** `@Transactional`.
- **D.** Lote `null` → 400. Llama a `procesarLote(ctx, "API", clave, eventos, procesador)` con un procesador que normaliza con `NormalizadorSenal` y ejecuta `insertarSiNueva` con el tipo y la clave **de la fuente** (no del evento).
- **H.** El contrato genérico **solo** acepta fuentes de tipo `API`. Correo y Wazuh tienen contratos más estrictos.
- **I.** `IngestaIT.elContratoGenericoSoloAceptaFuentesDeTipoAPI`, `registraSenalesPendientesConProcedenciaYAudita`.

### 3.2 `<T> IngestaResponse procesarLote(ContextoFuente ctx, String tipoEsperado, String idempotenciaClave, List<T> eventos, Procesador<T> procesador)` (líneas 84–121)

- **A.** `@Transactional`, `public`. Lo llaman `ingerir`, `CorreoIngestaService` y `WazuhPullService` (a través del *proxy* de Spring, por eso cada página del PULL tiene su propia transacción).
- **C.** El contexto, el tipo de fuente esperado, una clave de idempotencia opcional, la lista de eventos y el procesador.
- **D.**
  1. `fuentes.compartir(org, fuenteId)` (`FOR SHARE`) con filtro de fuente activa y del tipo esperado. Si no → 403 `FUENTE_NO_AUTORIZADA`, **el mismo** mensaje para inexistente, ajena, inactiva o de otro tipo.
  2. Entre 1 y 100 eventos → si no, 400 `LOTE_INVALIDO`.
  3. Clave: vacía → `null`; si no, `[A-Za-z0-9_.:-]{1,180}` → si no, 400.
  4. `repo.iniciar`. Si devuelve vacío, el lote ya se procesó: devuelve el resultado guardado con `repetida=true` y sin detalle por evento.
  5. Por cada evento: `procesador.procesar` → `REGISTRADA` o `DUPLICADA`; un `Rechazo` → `RECHAZADA` con su código.
  6. Estado: `COMPLETADA` sin fallos; `PARCIAL` si hay válidos y fallidos; `FALLIDA` si todos fallan.
  7. `repo.finalizar` y auditoría atómica `INGESTA_REGISTRADA` (actor `null`: es una máquina) con `ESTADO`, `NUEVAS`, `DUPLICADAS` y `RECHAZADAS`.
- **E.** `FuenteRepositorio.compartir`, `IngestaRepositorio`, `AuditoriaService.registrarAtomico`.
- **F.** `IngestaResponse(ejecucionId, correlacionId, estado, repetida, recibidos, registrados, duplicados, fallidos, resultados)`.
- **G.**
  - Lote de 3 con 1 inválido → `PARCIAL`, 2 registradas y 1 rechazada con su código.
  - El mismo lote con la misma clave → `repetida=true`, sin reprocesar.
  - Fuente desactivada entre dos lotes → 403 en el segundo.
- **H.** `FOR SHARE` coordina con la desactivación: `FuenteService.desactivar` (`FOR UPDATE`) espera al commit del lote en curso.
- **I.** `IngestaIT` (13 pruebas), `ColectorIngestaIT.idempotenciaDeLoteYDeduplicacionPorIdentificadorExterno`, `CorreoIngestaIT.reintentoDelLoteConLaMismaClaveNoReprocesa`.
- **J.** «¿Qué devuelve un reintento si la primera vez hubo un error de red?» Si la primera transacción se confirmó, el resultado guardado; si se revirtió, se procesa de nuevo como un lote nuevo.

## 4. `IngestaController` (`@RestController`, `/api/ingesta`, `consumes = application/json`, líneas 24–47)

| Método (líneas) | HTTP | Autoridad (cadena del colector) | Servicio |
|---|---|---|---|
| `IngestaController(IngestaService, CorreoIngestaService)` (31–34) | — | — | Inyección |
| `eventos(ContextoColector, LoteRequest)` (37–40) | `POST /api/ingesta/eventos` | `COLECTOR_INGESTA` | `IngestaService.ingerir(colector.contexto(), lote)` |
| `correo(ContextoColector, LoteCorreoRequest)` (43–46) | `POST /api/ingesta/correo` | `COLECTOR_INGESTA` | `CorreoIngestaService.ingerir(colector.contexto(), lote)` |

**A–J común:** **C** el principal `ContextoColector` y el lote validado con `@Valid` (solo tamaño del lote y de la clave: los eventos se validan uno a uno en el normalizador, a propósito). **H** ningún DTO de ingesta lleva organización, dominio ni fuente. El Javadoc dice que el cliente Wazuh «aún no existe»: está **desactualizado** (existe `WazuhPullService`, H-INT-07). **I** `IngestaIT`, `CorreoIngestaIT`, `ColectorIngestaIT`. **J** «¿Por qué Wazuh no tiene endpoint de entrada?» Porque es PULL: IncideSec consulta al Indexer con una credencial de solo lectura, en lugar de abrir una entrada para él.

## 5. Preguntas de defensa del archivo

1. **«¿Cómo garantizan que un mismo evento no se registra dos veces?»** Con el índice único `ux_senales_externas (organizacion_id, fuente_tipo, fuente_clave, identificador_externo)` y `INSERT … ON CONFLICT DO NOTHING`.
2. **«¿Y si el colector reintenta un lote entero?»** La `idempotenciaClave` del lote devuelve el resultado guardado sin reprocesar.
3. **«¿Un evento malformado tumba el lote?»** No: se rechaza solo ese evento con un código fijo; el resto se conserva.
