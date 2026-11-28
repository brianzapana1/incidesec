# 07_INTEGRACIONES — Retención, liberación y contenido bajo demanda del correo

> Código (79 métodos y constructores explícitos):
> - `repositorio/OrdenCorreoRepositorio.java` (284 líneas, 6 tipos, 24);
> - `servicio/OrdenCorreoService.java` (311 líneas, 1 tipo, 23);
> - `servicio/OrdenesCorreoProgramado.java` (39 líneas, 1 tipo, 2);
> - `web/OrdenCorreoController.java` (116 líneas, 1 tipo, 12);
> - `web/GatewayOrdenesController.java` (42 líneas, 1 tipo, 3);
> - `servicio/ContenidoCorreoService.java` (191 líneas, 2 tipos, 10);
> - `web/ContenidoCorreoController.java` (60 líneas, 1 tipo, 5).
>
> Tablas `ordenes_correo` (V8, aplicada en `Incidesec_test` con `aplicar-sql.ps1`), `configuracion_organizacion.liberacion_correo` y `liberacion_directa_max_puntuacion` (V9), `ordenes_correo.aprobacion` (V9, aplicada en `Incidesec_test`), `senales_correo` y `eventos_auditoria`. Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**Principio: IncideSec autoriza; el gateway ejecuta.** IncideSec **nunca** abre una conexión hacia el gateway ni le envía órdenes de *shell*. El adaptador del gateway **tira** las órdenes con su clave `ORDENES`, comprueba la cola real, ejecuta `postsuper` (lado Postfix, fuera de este código) e informa el resultado.

## 0. Máquina de estados de `ordenes_correo`

```mermaid
stateDiagram-v2
  [*] --> SOLICITADA: LIBERAR (modo DOBLE)
  [*] --> APROBADA: RETENER, o LIBERAR DIRECTA (V9)
  SOLICITADA --> APROBADA: decidir(aprobar) por OTRA persona
  SOLICITADA --> RECHAZADA: decidir(rechazar) con motivo
  SOLICITADA --> CANCELADA: cancelar / expirar (24 h, EXPIRADA)
  APROBADA --> EN_PROCESO: tomar (el gateway, con su credencial)
  APROBADA --> CANCELADA: cancelar / expirar (60 min sin tomar)
  EN_PROCESO --> EJECUTADA: resultado del gateway
  EN_PROCESO --> FALLIDA: resultado del gateway
  EN_PROCESO --> EJECUTADA: reconciliar (manual, atascada > 30 min)
  EN_PROCESO --> FALLIDA: reconciliar (manual)
```

**Garantías en la base (V8 y V9):**
- `smtp_queue_id ~ '^[0-9A-Za-z]{6,20}$'` (forma de cola de Postfix);
- **cuatro ojos:** `decidida_por <> solicitada_por`, salvo `aprobacion = 'DIRECTA'` (`ck_ordenes_correo_cuatro_ojos` y `ck_ordenes_correo_directa`);
- un `LIBERAR` fuera de `SOLICITADA`/`CANCELADA` exige `decidida_por`;
- `EN_PROCESO`, `EJECUTADA` y `FALLIDA` exigen `tomada_at` y `tomada_por_credencial`;
- índice único `ux_ordenes_correo_abierta (organizacion_id, senal_id, tipo) WHERE estado IN ('SOLICITADA','APROBADA','EN_PROCESO')`: **una** orden abierta por mensaje y tipo;
- *triggers*: sin `DELETE` (`trg_proteger_ordenes_correo`, V8), y la aprobación, quién la pidió y quién la decidió (una vez fijado) no se reescriben por `UPDATE` (`trg_proteger_evidencia_ordenes_correo`, que ejecuta la función `fn_proteger_evidencia_orden_correo`, V9).

**Estado de V9:** aplicada en `Incidesec_test`; **no** en `incidesec_staging` según `docs/estado/ESTADO_ACTUAL.md` §0.S20 (pendiente con autorización). Este código lee `liberacion_correo` y `aprobacion`, así que sin V9 esas consultas fallan (H-INT-16).

**Vencida = `CANCELADA` con `resultado_codigo = 'EXPIRADA'`:** no existe un estado `EXPIRADA`. **`EJECUTADA` no significa «entregado»**: solo dice que Postfix aceptó `postsuper`. La entrega se demuestra con un evento `ENTREGA` posterior (`entregaConfirmada`).

## 1. `OrdenCorreoRepositorio` (`@Repository`, líneas 14–284)

### 1.0 Records

| Record (líneas) | Componentes | Uso |
|---|---|---|
| `Orden` (17–20) | `id`, `fuenteId`, `senalId`, `tipo`, `smtpQueueId`, `destinatario`, `estado`, `motivo`, `solicitadaPor`, `solicitadaAt`, `decididaPor`, `decididaAt`, `motivoDecision`, `tomadaPorCredencial`, `tomadaAt`, `resultadoCodigo`, `finalizadaAt` y `aprobacion` | Fila completa de `ordenes_correo` |
| `Politica` (23–24) | `modo` (`DOBLE` o `DIRECTA`) y `maxPuntuacion` | Política de liberación de la organización (V9) |
| `Mensaje` (27–28) | `senalId`, `fuenteId`, `smtpQueueId`, `destinatario`, `accionSmtp`, `fase` y `fechaEvento` | Mensaje registrado por el gateway |
| `Retenido` (31–34) | Datos del mensaje retenido, de la propuesta de Rspamd y de su orden más reciente | Lista «Correo retenido» |
| `Expirada` (195–196) | `organizacionId`, `id`, `senalId` y `tipo` | Resultado del barrido |

### 1.1 Lectura del mensaje y de la entrega

| # | Método (líneas) | SQL clave | Uso |
|---|---|---|---|
| 1 | `OrdenCorreoRepositorio(JdbcTemplate)` (50–52) | — | Trivial |
| 2 | `private static Instant t(ResultSet, String)` (54–57) | `OffsetDateTime` → `Instant` o `null` | `MAPA` y los demás *mappers* |
| 3 | `Optional<Mensaje> mensaje(org, senalId)` (60–67) | `senales_correo JOIN senales` (no borrada), `payload_original->>'fase'`, **`FOR UPDATE OF s`** | Serializa órdenes concurrentes sobre el mismo mensaje |
| 4 | `boolean existeMensaje(org, senalId)` (70–75) | `EXISTS` sin bloqueo | Transacciones de solo lectura (`deSenal`) |
| 5 | `boolean entregado(org, fuenteId, cola, destinatario, desde)` (78–84) | `EXISTS` de un `estado_relay = 'ENTREGADO'` de esa cola y ese destinatario (`IS NOT DISTINCT FROM`) con fecha ≥ `desde` | `YA_ENTREGADO` |
| 6 | `String entregaDespues(org, fuenteId, cola, destinatario, desde)` (90–98) | Último `ENTREGADO`, `PENDIENTE` o `FALLIDO`, traducido a `ENTREGADO`, `DIFERIDO` o `FALLIDO`; `null` si no hay | `OrdenResponse.entrega` |
| 7 | `boolean liberacionEjecutada(org, senalId)` (100–104) | `EXISTS` de un `LIBERAR` `EJECUTADA` | `YA_LIBERADO`: no se repite una liberación |
| 8 | `BigDecimal puntuacion(org, senalId)` (142–154) | `COALESCE` de la propia puntuación o de la del evento de Rspamd de la misma cola y destinatario **dentro de ±1 h** | Tope de la liberación directa. `null` = desconocida → el tope **falla cerrado**. Usa una lista y no `findFirst`, porque el valor puede ser `null` (`findFirst` lanzaría `NullPointerException`) |

### 1.2 Escritura de órdenes

| # | Método (líneas) | SQL | Guarda en el `WHERE` |
|---|---|---|---|
| 9 | `UUID insertar(org, fuenteId, senalId, tipo, cola, destinatario, estado, motivo, usuario)` (106–111) | `INSERT … RETURNING id` | El índice `ux_ordenes_correo_abierta` lanza `DuplicateKeyException` |
| 10 | `UUID insertarDirecta(org, fuenteId, senalId, cola, destinatario, motivo, usuario)` (114–120) | `INSERT` con `tipo='LIBERAR'`, `estado='APROBADA'`, `decidida_por = solicitada_por`, `decidida_at = now()` y `aprobacion='DIRECTA'` | La base solo la admite con `DIRECTA` |
| 11 | `Optional<Orden> bloquear(org, id)` (156–158) | `… FOR UPDATE` | — |
| 12 | `Optional<Orden> deFuente(org, fuenteId, id)` (160–162) | `… AND fuente_id = ? FOR UPDATE` | Solo órdenes de la fuente de la clave |
| 13 | `int decidir(org, id, estado, usuario, motivo)` (165–171) | `UPDATE … decidida_por, decidida_at, motivo_decision; finalizada_at = now()` si `RECHAZADA` | `estado = 'SOLICITADA'` (0 = otro actor se adelantó) |
| 14 | `List<Orden> tomar(org, fuenteId, credencial)` (177–187) | Selecciona `APROBADA` y las `EN_PROCESO` **de esa misma credencial**, como máximo 50, `FOR UPDATE`; cada `APROBADA` pasa a `EN_PROCESO` con `tomada_por_credencial` y `tomada_at` | Las tomadas por otra credencial no se entregan |
| 15 | `int finalizar(org, id, estado, codigo)` (190–193) | `UPDATE … resultado_codigo, finalizada_at` | `estado = 'EN_PROCESO'` |
| 16 | `List<Expirada> expirar(org, fuenteId, senalId, horas, minutosAprobada)` (206–218) | `UPDATE … SET estado='CANCELADA', resultado_codigo='EXPIRADA' WHERE id IN (… SOLICITADA más antigua que N horas o APROBADA sin tomar más antigua que M minutos … FOR UPDATE SKIP LOCKED) RETURNING …`. Filtros opcionales (`null` = todas las organizaciones) | `SKIP LOCKED`: nunca espera una fila que otro está tomando, cancelando o aprobando (sin interbloqueo) |
| 17 | `List<Expirada> atascadasSinAlerta(int minutos)` (224–232) | `EN_PROCESO` tomadas hace más de N min **sin** un evento `CORREO_ORDEN_ATASCADA` previo para esa orden (`despues->>'orden'`), como máximo 100 | Una sola alerta por orden; usa la auditoría como estado (H-06) |
| 18 | `int reconciliar(org, id, estado)` (235–238) | `… resultado_codigo='RECONCILIADA_MANUAL'` | `estado = 'EN_PROCESO'` |
| 19 | `int cancelar(org, id)` (241–244) | `… estado='CANCELADA', resultado_codigo='CANCELADA'`; no toca `decidida_por` (cuatro ojos) | `estado IN ('SOLICITADA','APROBADA')` |

### 1.3 Listados y política

| # | Método (líneas) | SQL | Uso |
|---|---|---|---|
| 20 | `List<Orden> deSenal(org, senalId)` (246–248) | Hasta 50, de la más reciente a la más antigua | Historial de la señal |
| 21 | `List<Orden> listar(org, estado, limite)` (250–253) | `(?::text IS NULL OR estado = ?)` | Lista general |
| 22 | `List<Retenido> retenidos(org, contenido, limite)` (256–283) | Ver abajo | Página «Correo retenido» |
| 23 | `Politica politica(org)` (123–126) | `SELECT liberacion_correo, liberacion_directa_max_puntuacion FROM configuracion_organizacion`; **sin fila = `DOBLE`** | Nunca se asume la liberación directa |
| 24 | `void fijarPolitica(org, modo, max, usuario)` (129–136) | `INSERT INTO configuracion_organizacion (…) ON CONFLICT (organizacion_id) DO UPDATE SET liberacion_correo, liberacion_directa_max_puntuacion, actualizada_por` | **Escritura directa en una tabla del módulo `organizaciones`** (H-ORG-03, reverificado: H-INT-11) |

**`retenidos` en detalle.** Selecciona los `senales_correo` con `accion_smtp = 'RETENER'` y cola no nula, de señales vigentes, ordenados por fecha:
- une **sin mezclar** la propuesta de Rspamd (`LATERAL`: otro evento de la misma cola y destinatario con `accion_rspamd` dentro de ±1 h) para la puntuación, la acción, el asunto y la política aplicada (`motivo_tecnico LIKE 'POLITICA %'`);
- une la orden más reciente (`LATERAL`);
- `EXISTS` de una entrega confirmada posterior;
- remitente, destinatario y asunto solo si `contenido = true` (`CASE WHEN ? THEN …`).
- **H.** «Nada se inventa»: si la propuesta no llegó, sus campos quedan nulos.
- **I.** `OrdenesCorreoIT.retenidoUneLaPropuestaDeRspamdYLaRetencionRealDePostfixSinMezclarlasNiInventarDatos`.

**A–J común del repositorio:**
- **H.** Cada transición repite su guarda de estado en el `WHERE` (defensa en profundidad), aunque el servicio ya bloqueó la fila: si el `UPDATE` devuelve 0, otro actor cambió el estado.
- **I.** `OrdenesCorreoIT.lasGuardasDeEstadoDevuelvenCeroFilasCuandoLaOrdenYaCambio`, `estresDeBloqueosTomarExpirarCancelarYAprobarNoDanErrores`, `concurrenciaDosAprobadores…`.
- **J.** «¿Por qué `SKIP LOCKED` en el barrido y no en la aprobación?» Porque el barrido puede posponer una fila al siguiente ciclo, y la aprobación no puede «saltarse» la orden que le pidieron.

## 2. `OrdenCorreoService` (`@Service`, líneas 40–311)

### 2.0 La clase

- **A.** `ENTIDAD = "senal"` (todo queda en el historial de la señal); `COLA = [0-9A-Za-z]{6,20}`. Plazos configurables (D-GW-08):
  - `incidesec.correo.ordenes.horas-solicitada` (24);
  - `.minutos-aprobada` (60);
  - `.minutos-atascada` (30).
- **B.** Retención y liberación de **un** correo (H-13, V8 y V9).

| Elemento (líneas) | Resumen |
|---|---|
| `OrdenCorreoService(repo, fuentes, auditoria, horas, minutosAprobada, minutosAtascada)` (54–65) | Un plazo < 1 → `IllegalArgumentException`: **el arranque falla** |
| `private static ApiException conflicto(String, String)` (67–69) | 409 con código |
| `private Mensaje mensaje(org, senalId)` (71–77) | `repo.mensaje` (404 `Senal`, bloqueada); cola nula o con otra forma, o sin fuente → 409 `MENSAJE_SIN_COLA` |
| `private int expirar(org, fuenteId, senalId, actorId)` (80–86) | `repo.expirar` y auditoría `CORREO_ORDEN_EXPIRADA` por orden (actor `null` = el sistema) |
| `private boolean atascada(Orden)` (118–120) | `EN_PROCESO` tomada hace más de `minutosAtascada`, con el reloj de la **aplicación** (`Instant.now()`; H-INT-12) |
| `private static boolean directa(Politica, Set<String> permisos, BigDecimal puntuacion)` (162–165) | `DIRECTA` **y** `PERM_CORREO_LIBERAR_DIRECTO` **y** (sin tope, o puntuación conocida ≤ tope). Sin puntuación y con tope → `false` (falla cerrado). Es la **única** rama que omite a la segunda persona |
| `private void fuenteGateway(ContextoColector)` (267–270) | `compartir` (`FOR SHARE`): fuente activa y `CORREO`; si no → 403 `FUENTE_NO_AUTORIZADA` |
| `private static boolean gatewayRetrasado(Orden)` (300–303) | `APROBADA` sin tomar desde hace más de 60 s (reloj de la aplicación): **no** se liberó nada |
| `private OrdenResponse respuesta(UUID org, Orden)` (305–310) | Calcula `entrega` (`entregaDespues` desde la finalización − 120 s) solo para un `LIBERAR` `EJECUTADA`, y también `entregaConfirmada`, `atascada` y `gatewayRetrasado` |

### 2.1 `OrdenResponse solicitarLiberacion(actor, permisos, senalId, motivo)` (líneas 140–156)

- **A.** `@Transactional`.
- **B.** Pedir que el gateway libere **un** correo retenido.
- **C.** El actor, sus autoridades (para decidir DIRECTA), la señal y un motivo obligatorio (≤ 1000, patrón de texto de `SenalDtos.TEXTO`).
- **D.**
  1. `mensaje` bloquea la señal.
  2. Expira las órdenes vencidas de esa señal.
  3. Exige `accion_smtp = 'RETENER'` → si no, 409 `MENSAJE_NO_RETENIDO`.
  4. Una liberación ya ejecutada → 409 `YA_LIBERADO`; una entrega ya informada → 409 `YA_ENTREGADO`.
  5. Lee la política y la puntuación.
  6. Si `directa(…)`: `crear(… "APROBADA", "CORREO_LIBERACION_DIRECTA", directa=true …)` con la política, el tope, la puntuación usada y la cola en la auditoría.
  7. Si no: `crear(… "SOLICITADA", "CORREO_LIBERACION_SOLICITADA" …)`.
- **F.** 201 con la orden.
- **G.** Política `DOBLE` → `SOLICITADA`. Política `DIRECTA` con tope 5, puntuación 3 y el permiso → `APROBADA` con `aprobacion = DIRECTA`.
- **H.** La auditoría de la liberación directa guarda la **evidencia** de cómo se autorizó (política, tope y puntuación), y el *trigger* de V9 impide reescribirla.
- **I.** `OrdenesCorreoIT.liberacionConCuatroOjosGatewayResultadoYEntregaConfirmada`, `LiberacionDirectaIT` (8 pruebas).
- **J.** «¿Un operador puede liberar solo un correo peligroso?» Solo si la organización eligió `DIRECTA`, él tiene `CORREO_LIBERAR_DIRECTO` y la puntuación conocida no supera el tope.

### 2.2 `OrdenResponse retener(actor, senalId, motivo)` (líneas 189–199)

- **D.** Bloquea el mensaje y expira lo vencido. Un correo `RECHAZAR`, `DESCARTAR` o ya `RETENER` → 409 `MENSAJE_NO_RETENIBLE`; ya entregado → 409 `YA_ENTREGADO`. Crea una orden `RETENER` en `APROBADA` (retener nunca entrega nada, así que no necesita cuatro ojos) y audita `CORREO_RETENCION_ORDENADA`.
- **I.** `OrdenesCorreoIT.rechazoRetencionYReglasDelMensaje`.

### 2.3 `private OrdenResponse crear(actor, Mensaje, tipo, estado, motivo, accion, directa, extra)` (líneas 201–216)

- **D.** Exige la fuente de la organización y de tipo `CORREO` (404); `insertarDirecta` o `insertar`; `DuplicateKeyException` → 409 `ORDEN_EN_CURSO`; auditoría `registrarDetalle` con la orden, el tipo, el motivo, la aprobación y los extras; devuelve la orden bloqueada.

### 2.4 `OrdenResponse decidir(actor, ordenId, aprobar, motivo)` (líneas 219–238)

- **D.**
  1. Bloquea la orden (404), expira lo vencido y la vuelve a leer.
  2. Debe ser `LIBERAR` en `SOLICITADA` → si no, 409 `ORDEN_NO_PENDIENTE`.
  3. La misma persona que la pidió → 409 `MISMO_SOLICITANTE` (la base también lo impone).
  4. Si se aprueba y ya hubo una entrega desde la solicitud − 120 s → 409 `YA_ENTREGADO`.
  5. Rechazar sin motivo → 400 `MOTIVO_REQUERIDO`.
  6. `repo.decidir` ≠ 1 → 409 `ORDEN_NO_PENDIENTE`.
  7. Audita `CORREO_LIBERACION_APROBADA` o `CORREO_LIBERACION_RECHAZADA`.
- **I.** `OrdenesCorreoIT.concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway`.
- **J.** «¿Qué pasa si dos aprobadores pulsan a la vez?» El segundo espera el bloqueo, ve `APROBADA` y recibe `ORDEN_NO_PENDIENTE`.

### 2.5 `OrdenResponse cancelar(actor, permisos, ordenId, motivo)` (líneas 123–137)

- **D.** Bloquea. **Separación de funciones:** una orden `RETENER` solo la cancela quien tiene `CORREO_RETENER`; una `LIBERAR`, quien tiene `CORREO_LIBERAR_SOLICITAR`, `_APROBAR` o `_DIRECTO` (403 en otro caso). Solo en `SOLICITADA` o `APROBADA` (409 `ORDEN_NO_CANCELABLE`): una `EN_PROCESO` puede estar ejecutándose. Audita `CORREO_ORDEN_CANCELADA` con el motivo.
- **I.** `OrdenesCorreoIT.ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar`.

### 2.6 `int[] barrer()` (líneas 92–101) y `OrdenResponse reconciliar(actor, ordenId, resultado, motivo)` (líneas 107–116)

- **`barrer`:** `@Transactional`. Expira las vencidas de **todas** las organizaciones y registra **una** alerta `CORREO_ORDEN_ATASCADA` (con los minutos) por cada `EN_PROCESO` sin confirmar. Devuelve `[vencidas, atascadas]`. Una atascada **nunca** se cancela ni se vuelve a ejecutar.
- **`reconciliar`:** exige que la orden esté atascada (409 `ORDEN_NO_ATASCADA`) y registra lo que **la persona comprobó** en el gateway (`postqueue -j`): `EJECUTADA` o `FALLIDA`, con el código `RECONCILIADA_MANUAL`. **No** ejecuta ni reintenta nada en Postfix. Audita `CORREO_ORDEN_RECONCILIADA` con el motivo.
- **H.** Cancelar sola una orden `EN_PROCESO` sería peligroso: el gateway puede haber ejecutado `postsuper` y su resultado se perdería.
- **I.** `OrdenesCorreoIT.barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar`, `OrdenesCorreoBarridoProgramadoIT.elPlanificadorEjecutaElBarridoSolo`.
- **Frontend:** **no** expone `reconciliar` (solo API y Postman).

### 2.7 Política de liberación

| Método (líneas) | Resumen |
|---|---|
| `PoliticaLiberacionResponse politicaLiberacion(actor)` (167–171) | `readOnly`; modo y tope actuales |
| `PoliticaLiberacionResponse fijarPolitica(actor, modo, max, sinTope)` (174–187) | `sinTope` con `max` → 400; `DIRECTA` sin decidir el tope (ni `max` ni `sinTope`) → 400; en `DOBLE` un tope ausente **conserva** el anterior. `repo.fijarPolitica` (escritura en `configuracion_organizacion`) y auditoría `CORREO_LIBERACION_POLITICA_CAMBIADA` con el antes y el después |

- **H.** Un campo ausente **nunca** se interpreta como «sin tope».
- **I.** `LiberacionDirectaIT.elTopeNoSeBorraEnSilencioYElPutValidaSusLimites`.

### 2.8 Lecturas

| Método (líneas) | Resumen |
|---|---|
| `List<OrdenResponse> deSenal(actor, senalId)` (240–245) | `readOnly`; 404 si la señal no existe en la organización |
| `List<OrdenResponse> listar(actor, estado)` (247–254) | `readOnly`; filtro validado (400 `FILTRO_INVALIDO`); hasta 100 |
| `List<RetenidoResponse> retenidos(actor, permisos)` (256–263) | `readOnly`; las direcciones y el asunto solo con `PERM_SENALES_LEER_CONTENIDO`; calcula `liberacionDirecta` **para esa persona** con `directa(…)` |

### 2.9 Canal del gateway (clave `ORDENES`)

#### `PendientesOrdenes pendientes(ContextoColector c)` (líneas 272–278)

- **D.** `fuenteGateway`, expira lo vencido de esa fuente y `repo.tomar(org, fuente, credencial)`. Devuelve `OrdenGateway(id, tipo, smtpQueueId, destinatario)`: **solo** el tipo, la cola y el destinatario esperado.
- **H.** El adaptador comprueba que la cola real contiene ese destinatario antes de ejecutar (una cola reutilizada es **otro** mensaje). `GET` con efecto: las `APROBADA` pasan a `EN_PROCESO` (H-INT-15).

#### `OrdenResponse resultado(ContextoColector c, UUID ordenId, ResultadoOrdenRequest req)` (líneas 281–297)

- **D.**
  1. `fuenteGateway` y `deFuente` (404).
  2. `tomada_por_credencial` debe ser **esta** credencial → si no, 409 `GATEWAY_DISTINTO`.
  3. Ya cerrada con el mismo estado y código → devuelve la orden (**idempotente**); con otro → 409 `ORDEN_CERRADA`.
  4. `finalizar` ≠ 1 → 409.
  5. Audita `CORREO_ORDEN_EJECUTADA` o `CORREO_ORDEN_FALLIDA` con el código y la credencial.
- **I.** `OrdenesCorreoIT.permisosAislamientoYOtroGateway`, `GatewayAdaptadorSimulacionIT.cicloCompletoDelAdaptadorContraElBackendConPostfixSimulado`.

## 3. `OrdenesCorreoProgramado` (`@Component`, paquete privado, líneas 15–39)

| Elemento (líneas) | Resumen |
|---|---|
| `OrdenesCorreoProgramado(OrdenCorreoService, JdbcTemplate)` (24–27) | Inyección |
| `void barrer()` (29–38) | `@Scheduled` con `initialDelay` y `fixedDelay` = `incidesec.correo.ordenes.barrido-ms` (60 000). **No actúa** si `current_database()` es `incidesec_dev`. Llama a `OrdenCorreoService.barrer` y registra un aviso con los conteos si hubo algo. Un fallo se registra solo con el **nombre** de la excepción (su mensaje puede traer datos) |

- **A.** `@ConditionalOnProperty(incidesec.correo.ordenes.barrido=true, matchIfMissing=true)`: activo por defecto.
- **H.** `fixedDelay` no se solapa consigo mismo. Con varias instancias, `SKIP LOCKED` evita la doble expiración y la alerta se deduplica en la auditoría. La guarda de `incidesec_dev` es la regla del repositorio: no escribir en la base de desarrollo (H-05: justificado).
- **I.** `OrdenesCorreoBarridoProgramadoIT`.

## 4. `OrdenCorreoController` (`@RestController`, `/api/correo`, líneas 37–116)

| Método (líneas) | HTTP | Permiso (`@PreAuthorize`) | Servicio |
|---|---|---|---|
| `OrdenCorreoController(OrdenCorreoService)` (43–45) | — | — | Inyección |
| `retenidos(actor, auth)` (47–51) | `GET /retenidos` | `SENALES_LEER` | `retenidos(actor, permisos(auth))` |
| `ordenes(actor, senalId, estado)` (53–58) | `GET /ordenes` | `SENALES_LEER` | `deSenal` con `senalId`; si no, `listar` |
| `liberar(actor, auth, senalId, MotivoOrdenRequest)` (60–66) | `POST /senales/{senalId}/liberar`, 201 | `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_DIRECTO` | `solicitarLiberacion` |
| `politica(actor)` (68–72) | `GET /liberacion/politica` | `SENALES_LEER` | `politicaLiberacion` |
| `fijarPolitica(actor, PoliticaLiberacionRequest)` (75–79) | `PUT /liberacion/politica` | `CORREO_POLITICAS_PUBLICAR` | `fijarPolitica` (`sinTope` ausente = `false`) |
| `private static Set<String> permisos(Authentication)` (81–83) | — | — | Autoridades → `Set` |
| `retener(actor, senalId, MotivoOrdenRequest)` (85–90) | `POST /senales/{senalId}/retener`, 201 | `CORREO_RETENER` | `retener` |
| `aprobar(actor, id, DecisionRequest?)` (92–96) | `POST /ordenes/{id}/aprobar` | `CORREO_LIBERAR_APROBAR` | `decidir(…, true, motivo opcional)` |
| `cancelar(actor, auth, id, MotivoOrdenRequest)` (98–103) | `POST /ordenes/{id}/cancelar` | Cualquiera de los cuatro permisos de correo | `cancelar` (el servicio decide según el tipo) |
| `reconciliar(actor, id, ReconciliarRequest)` (105–109) | `POST /ordenes/{id}/reconciliar` | `CORREO_LIBERAR_APROBAR` | `reconciliar` |
| `rechazar(actor, id, DecisionRequest)` (111–115) | `POST /ordenes/{id}/rechazar` | `CORREO_LIBERAR_APROBAR` | `decidir(…, false, motivo)` |

**A–J común:** **H** `FUENTES_GESTIONAR` **no** concede ninguna de estas operaciones: administrar la integración no da poder sobre el correo de las personas. **I** `OrdenesCorreoIT.permisosAislamientoYOtroGateway`. Frontend: `features/correo/api/correoApi.ts` (`RetenidosPage`, `PoliticaLiberacionPanel` y `SenalDetailPage`). **J** «¿Quién decide la política DIRECTA?» Quien tiene `CORREO_POLITICAS_PUBLICAR`, y queda auditado.

## 5. `GatewayOrdenesController` (`@RestController`, `/api/ingesta/correo/ordenes`, líneas 23–42)

| Método (líneas) | HTTP | Servicio |
|---|---|---|
| `GatewayOrdenesController(OrdenCorreoService)` (29–31) | — | Inyección (**desde F8 recibe también `EvaluacionCorreoService`**, líneas 35–38 del código actual) |
| `pendientes(ContextoColector)` (33–36) | `GET` | `OrdenCorreoService.pendientes` |
| `resultado(ContextoColector, id, ResultadoOrdenRequest)` (38–41) | `POST /{id}/resultado` (JSON) | `OrdenCorreoService.resultado` |
| `veredictos`, `resultadoVeredicto` (**F8**) y `estados` (**F8, D-IA-ARQ-01, sin confirmar**: `GET /evaluaciones/estado?cola=`) | `GET /veredictos`, `POST /veredictos/{id}/resultado`, `GET /evaluaciones/estado` | `EvaluacionCorreoService.pendientes`, `.resultado`, `.estados`. Contrato en `MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md` §5.2, §5.3 y §5.6; sin A–J propia (cobertura pendiente en `06_INDICE_METODOS_Y_COBERTURA.md` §4) |

**H:** solo una clave de ámbito `ORDENES` (`ColectorSecurityConfig`). La organización y la fuente salen de la clave. `ResultadoOrdenRequest.codigo` solo admite `[A-Za-z0-9_.:/ -]+` (≤ 60): un código de motivo, nunca texto libre.

## 6. `ContenidoCorreoService` (`@Service`, líneas 40–191)

### 6.0 La clase

- **A.** `COLA = [0-9A-Za-z]{6,20}`; la vigencia de una solicitud pendiente o en proceso es de **90 s**, y la de una lista, de **5 min**; `MAX_ABIERTAS = 200`. Clase interna `Solicitud` (49–62; constructor implícito) con id, organización, fuente, señal, solicitante, cola, destinatario, estado (`PENDIENTE` → `EN_PROCESO` → `LISTO` o `ERROR`), código, contenido, expiración y si ya se consultó. Mapa `LinkedHashMap` protegido con `synchronized`.
- **B.** Ver el contenido de **un** correo bajo demanda con mínimo privilegio. **Nada** se copia a PostgreSQL ni se lee de los registros.
- **H.**
  - El contenido es **no confiable** y solo vive **en memoria**.
  - Solo la persona que lo pidió lo lee: otra persona, aunque tenga el permiso, recibe 404.
  - Límite documentado: memoria de **una** instancia; tras un reinicio la solicitud se pierde y se vuelve a pedir.

| Elemento (líneas) | Resumen |
|---|---|
| `ContenidoCorreoService(repo, fuentes, auditoria)` (70–73) | `@Autowired`; reloj del sistema |
| `ContenidoCorreoService(…, Clock)` (75–80) | Para pruebas |
| `private static ApiException conflicto(String, String)` (82–84) | 409 |
| `private void purgar()` (87–90) | Elimina las solicitudes vencidas. Su Javadoc dice que «devuelve la solicitud»: es `void` (H-INT-07) |
| `private SolicitudContenidoResponse vista(Solicitud)` (140–142) | El contenido solo si el estado es `LISTO` |
| `private void fuenteGateway(ContextoColector)` (146–149) | Fuente activa y `CORREO` (403) |

### 6.1 `SolicitudContenidoResponse solicitar(actor, senalId)` (líneas 94–121)

- **D.**
  1. `repo.mensaje` (404 `Senal`); cola válida y fuente presente (409 `MENSAJE_SIN_COLA`).
  2. Fuente activa `CORREO` (404).
  3. Con el candado: purga; si ya hay una solicitud viva de esa persona para ese mensaje (que no sea `ERROR`), la devuelve (pulsar dos veces no duplica la lectura).
  4. Más de 200 abiertas → 429 `DEMASIADAS_SOLICITUDES`.
  5. Crea la solicitud `PENDIENTE` (90 s) y audita `CORREO_CONTENIDO_SOLICITADO` con la solicitud y la cola.
- **H.**
  - **No exige** que el mensaje esté retenido (`accion_smtp = 'RETENER'`), aunque la documentación del módulo habla de «correo retenido». Lo que el gateway pueda leer depende del adaptador (H-INT-02).
  - La auditoría se escribe **dentro** del `synchronized` (H-INT-03).
- **I.** `ContenidoCorreoIT.cicloCompletoPedirTirarResponderConsultarConAuditoriaSinContenidoYSinPersistirlo`, `permisosAislamientoPorOrganizacionYPersona`.

### 6.2 `SolicitudContenidoResponse consultar(actor, id)` (líneas 124–138)

- **D.** Purga; la solicitud debe existir y ser de **esa** organización y **esa** persona (si no → 404 `SOLICITUD_NO_ENCONTRADA`). La primera lectura de un `LISTO` audita `CORREO_CONTENIDO_CONSULTADO` (la **lectura** es el hecho sensible).

### 6.3 `PendientesContenido pendientes(ContextoColector c)` (líneas 152–166)

- **D.** `fuenteGateway`; con el candado, cada `PENDIENTE` de su organización y su fuente pasa a `EN_PROCESO` y se entrega **una sola vez** como `PendienteContenido(id, cola, destinatario)`.

### 6.4 `void resultado(ContextoColector c, UUID id, ResultadoContenidoRequest req)` (líneas 169–190)

- **D.**
  1. `LISTO` sin contenido → 400 `CONTENIDO_REQUERIDO`.
  2. Con el candado: solicitud de esa organización y fuente (404); debe estar `EN_PROCESO` (409 `SOLICITUD_CERRADA`).
  3. `LISTO` guarda el contenido (5 min); `ERROR` guarda el código (90 s).
  4. Audita `CORREO_CONTENIDO_ENTREGADO` o `CORREO_CONTENIDO_FALLIDO` **sin** el contenido.
- **H.** Tamaños acotados en el DTO (frontera de confianza): hasta 40 cabeceras elegidas por el adaptador; texto ≤ 200 000 y HTML ≤ 400 000 caracteres; 200 URL (solo texto, jamás se navegan); 50 adjuntos (solo metadatos).
- **I.** `ContenidoCorreoIT.resultadoInvalidoOExcesivoSeRechazaYUnErrorDelGatewayLlegaALaPersona`.
- **J.** «¿Por qué no guardar el contenido?» Minimización: un correo puede traer datos personales o *malware*. Se muestra unos minutos a quien lo pidió y desaparece.

## 7. `ContenidoCorreoController` (`@RestController`, líneas 29–60)

| Método (líneas) | HTTP | Autorización | Servicio |
|---|---|---|---|
| `ContenidoCorreoController(ContenidoCorreoService)` (34–36) | — | — | Inyección |
| `solicitar(actor, senalId)` (38–43) | `POST /api/correo/senales/{senalId}/contenido`, 202 | `SENALES_LEER_CONTENIDO` | `solicitar` |
| `consultar(actor, id)` (45–49) | `GET /api/correo/contenido/{id}` | `SENALES_LEER_CONTENIDO` | `consultar` |
| `pendientes(colector)` (51–54) | `GET /api/ingesta/correo/ordenes/contenido` | Clave `ORDENES` | `pendientes` |
| `resultado(colector, id, ResultadoContenidoRequest)` (56–59) | `POST /api/ingesta/correo/ordenes/contenido/{id}` | Clave `ORDENES` | `resultado` |

**H:** el mismo controlador sirve a la sesión web y al gateway; cada ruta cae en su propia cadena de seguridad por su prefijo. Frontend: `VisorCorreoDialog.tsx` (`correoApi.solicitarContenido` y `contenido`).

## 8. Preguntas de defensa del archivo

1. **«¿Qué impide que una sola persona libere un *phishing*?»** En modo `DOBLE`, la base rechaza `decidida_por = solicitada_por`. En `DIRECTA` hacen falta la política, el permiso específico y el tope, y todo queda auditado sin poder reescribirse.
2. **«¿Qué pasa si el gateway se cae después de ejecutar `postsuper`?»** La orden queda `EN_PROCESO`; a los 30 min se alerta una vez y una persona la reconcilia con lo que observó. Nada se reejecuta solo.
3. **«¿Un gateway de otra organización puede tomar mis órdenes?»** No: `tomar` filtra por la organización y la fuente de **su** clave, y `resultado` exige la misma credencial que la tomó.
