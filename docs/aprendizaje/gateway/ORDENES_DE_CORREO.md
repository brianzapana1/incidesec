# Órdenes de retención y liberación de correo (H-13): guía didáctica

**Estado (fase A, 2026-11-16; commits `fa96036`, `29a5a40`, `3138f62` y `0123aa3`): IMPLEMENTADO y PROBADO en backend (`OrdenesCorreoIT` 6/6, integración completa 429/429), con simulación adaptador-backend (`GatewayAdaptadorSimulacionIT` 1/1) y con el botón de cancelar en el frontend. NO VALIDADO con Postfix, Rspamd ni Ubuntu. La reconciliación no tiene interfaz.** Decisiones: D-GW-06 (órdenes), D-GW-07 (claves por función), D-GW-08 (plazos y cancelación) y D-GW-09 (barrido y reconciliación de EN_PROCESO atascadas). Detalle de pruebas: `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md`.

## 1. Objetivo

Permitir que una persona de la organización retenga un correo en la cola del gateway, o pida y apruebe su liberación, sin que IncideSec tenga acceso de escritura al gateway. IncideSec autoriza y registra; el gateway ejecuta.

## 2. Problema que resuelve

Un correo sospechoso puede estar en la cola de Postfix del gateway. Hacer algo con él exige una orden que cumpla cuatro condiciones:

- Quien la pide y quien la aprueba son personas distintas (cuatro ojos).
- El gateway ejecuta solo sobre UN mensaje concreto, comprobando antes que el mensaje sigue siendo el mismo.
- Ninguna orden queda abierta para siempre ni se ejecuta mucho tiempo después de aprobarse.
- Cada paso queda auditado en la señal.

IncideSec no abre conexiones hacia el gateway. Es el gateway quien consulta (pull) las órdenes con su propia clave.

## 3. Idea general en una frase

La orden vive en la base de datos de IncideSec (`ordenes_correo`), el gateway la toma con una clave de su ámbito ORDENES, comprueba el estado real de la cola con `postqueue -j`, ejecuta un único comando privilegiado sobre esa cola y confirma el resultado a IncideSec.

## 4. Archivos y clases reales

### Backend (`backend/src/main/java/com/incidesec/backend/integraciones/`)

| Archivo | Responsabilidad |
|---|---|
| `web/OrdenCorreoController.java` | Endpoints de la sesión web bajo `/api/correo`. Permisos con `@PreAuthorize`. |
| `web/GatewayOrdenesController.java` | Endpoints del gateway bajo `/api/ingesta/correo/ordenes`. Lo protege `ColectorSecurityConfig` con la autoridad `COLECTOR_ORDENES`. |
| `web/dto/OrdenesCorreoDtos.java` | DTO: `MotivoOrdenRequest`, `DecisionRequest`, `ResultadoOrdenRequest`, `OrdenResponse`, `OrdenGateway`, `PendientesOrdenes`, `RetenidoResponse`. |
| `servicio/OrdenCorreoService.java` | Reglas de negocio: crear, aprobar, rechazar, cancelar, expirar y entregar órdenes al gateway. |
| `repositorio/OrdenCorreoRepositorio.java` | Acceso JDBC (`JdbcTemplate`) a `ordenes_correo` y a `senales_correo`. Toda consulta filtra por `organizacion_id`. |
| `servicio/OrdenesCorreoProgramado.java` | Barrido cada 60 s (`@Scheduled`): llama a `OrdenCorreoService.barrer()`. Apagable con `incidesec.correo.ordenes.barrido=false`. Ver §5.5. |
| `servicio/CredencialFuenteService.java` | `exigirPermisoDeAmbito`: crear o rotar la clave ORDENES exige `CORREO_LIBERAR_APROBAR`. |
| `config/ColectorSecurityConfig.java` | Asocia la clave ORDENES a la autoridad `COLECTOR_ORDENES` y protege las rutas del gateway. |

### Gateway (`gateway/`, código en `gateway/` del repositorio; se instala en la máquina del gateway, no en el servidor de IncideSec)

| Archivo | Responsabilidad |
|---|---|
| `adaptador/incidesec_adaptador.py` | Subcomando `ordenes`: tira las órdenes, comprueba la cola y confirma el resultado. |
| `scripts/incidesec-postsuper` | Envoltorio de root. Único comando privilegiado que el adaptador puede ejecutar. |
| `adaptador/test_adaptador.py` | Pruebas unitarias del adaptador con muestras sintéticas. |
| `adaptador/incidesec_adaptador.py` → `tomar_cerrojo` | Cerrojo `flock` sobre `spool/ordenes.lock`: una sola vuelta de `ordenes` a la vez (POSIX; en Windows no hay cerrojo). |
| `simulacion/ciclo_simulado.py` | Ciclo simulado que importa el adaptador real; Postfix y Rspamd simulados. No se instala en el gateway. |

### Otros

- `backend/sql/propuestas/V8__control_gateway_correo.sql`: tabla `ordenes_correo`, índices, CHECK y trigger de protección contra borrado. Aplicada en `Incidesec_test`.
- `backend/src/test/java/com/incidesec/backend/integraciones/OrdenesCorreoIT.java`: 6 pruebas de integración por HTTP (fase A).
- `backend/src/test/java/com/incidesec/backend/integraciones/GatewayAdaptadorSimulacionIT.java`: ciclo simulado adaptador-backend.
- `backend/postman/IncideSec.postman_collection.json`: carpeta `8s`.

## 5. Flujo extremo a extremo

### 5.1 Vista de estados de una orden

```
                 crear (retener)                  crear (liberar)
                       |                                |
                       v                                v
                  +---------+   aprobar (otra persona) +----------+
                  | APROBADA| <------------------------ | SOLICITADA|
                  +---------+                           +----------+
                       |                                |    |     \
          pendientes   |                       rechazar |    |      \ cancelar
     (gateway la toma) |                                v    |       v
                       v                          +-----------+   +-----------+
                  +-----------+                   | RECHAZADA |   | CANCELADA |
                  | EN_PROCESO|                   +-----------+   +-----------+
                  +-----------+                                      ^
                    |        \                                        |
       resultado    |         \ resultado                              |
       EJECUTADA    v          v FALLIDA                               |
                +-----------+ +---------+                              |
                | EJECUTADA | | FALLIDA |                              |
                +-----------+ +---------+                              |
                                                                       |
   APROBADA sin tomar > 60 min, SOLICITADA > 24 h --------+  (expirar: EXPIRADA; EN_PROCESO no expira)
```

**Explicación de cada flecha:**

1. **crear (retener) → APROBADA.** `OrdenCorreoService.retener` inserta la orden directamente como APROBADA. Retener nunca entrega nada, así que no necesita aprobación.
2. **crear (liberar) → SOLICITADA.** `OrdenCorreoService.solicitarLiberacion` inserta la orden como SOLICITADA. Liberar necesita aprobación.
3. **SOLICITADA → APROBADA.** `OrdenCorreoService.decidir(…, aprobar=true)`. Solo una persona distinta de quien pidió (`MISMO_SOLICITANTE`). El repositorio hace `UPDATE` con `decidida_por` y `decidida_at`.
4. **SOLICITADA → RECHAZADA.** `decidir(…, aprobar=false)`. Exige motivo (`MOTIVO_REQUERIDO`, 400). Fija `finalizada_at`.
5. **APROBADA → EN_PROCESO.** `OrdenCorreoService.pendientes` llama a `OrdenCorreoRepositorio.tomar`, que cambia la orden y guarda `tomada_por_credencial` y `tomada_at`. Solo la credencial que la toma puede cerrarla.
6. **EN_PROCESO → EJECUTADA o FALLIDA.** `OrdenCorreoService.resultado` llama a `repo.finalizar`. Solo lo acepta la credencial que tomó la orden (si no, 409 `GATEWAY_DISTINTO`).
7. **SOLICITADA o APROBADA → CANCELADA.** `OrdenCorreoService.cancelar(actor, permisos, ordenId, motivo)`, por petición del usuario. Separación de funciones: una orden RETENER solo la cancela quien tiene `CORREO_RETENER`; una LIBERAR, quien tiene `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_APROBAR`; si no, 403 `ACCESO_DENEGADO`. Fija `resultado_codigo = 'CANCELADA'` y no sobrescribe `motivo_decision`: el motivo queda solo en la auditoría (`CORREO_ORDEN_CANCELADA`). Una EN_PROCESO no se cancela (409 `ORDEN_NO_CANCELABLE`).
8. **Vencimiento → CANCELADA con EXPIRADA.** `OrdenCorreoService.expirar` (privado) llama a `repo.expirar`. Aplica a SOLICITADA después de 24 h y a APROBADA sin tomar después de 60 min desde su decisión. EN_PROCESO nunca expira: si el gateway no cierra la orden, queda así (sección 12). El barrido programado (sección 5.5) aplica la misma regla de forma independiente.

### 5.2 Secuencia de una liberación completa

```
Solicitante ──POST /api/correo/senales/{id}/liberar──> OrdenCorreoController.liberar
     OrdenCorreoController.liberar ──solicitarLiberacion──> OrdenCorreoService
     OrdenCorreoService ──mensaje (FOR UPDATE)──> OrdenCorreoRepositorio.mensaje  [tabla senales_correo + senales]
     OrdenCorreoService ──expirar──> OrdenCorreoRepositorio.expirar               [tabla ordenes_correo]
     OrdenCorreoService ──entregado / liberacionEjecutada──> OrdenCorreoRepositorio  [comprobaciones]
     OrdenCorreoService ──insertar (SOLICITADA)──> OrdenCorreoRepositorio          [ux_ordenes_correo_abierta]
     OrdenCorreoService ──registrarDetalle──> AuditoriaService                     [eventos_auditoria]

Aprobador ──POST /api/correo/ordenes/{id}/aprobar──> OrdenCorreoController.aprobar
     OrdenCorreoController.aprobar ──decidir──> OrdenCorreoService
     OrdenCorreoService ──bloquear / decidir──> OrdenCorreoRepositorio             [APROBADA, decidida_por]
     OrdenCorreoService ──registrarDetalle──> AuditoriaService                     [CORREO_LIBERACION_APROBADA]

Adaptador del gateway ──GET /api/ingesta/correo/ordenes (clave ORDENES)──> GatewayOrdenesController.pendientes
     GatewayOrdenesController.pendientes ──pendientes──> OrdenCorreoService
     OrdenCorreoService ──fuenteGateway (FuenteRepositorio.compartir)──> comprueba fuente CORREO activa
     OrdenCorreoService ──expirar (solo esta fuente)──> OrdenCorreoRepositorio
     OrdenCorreoService ──tomar──> OrdenCorreoRepositorio                          [APROBADA -> EN_PROCESO]

Adaptador ──postqueue -j──> Postfix                                               [estado real de la cola]
Adaptador ──sudo -n incidesec-postsuper liberar|retener <cola>──> gateway/scripts/incidesec-postsuper
     incidesec-postsuper ──exec postsuper -H|-h <cola>──> Postfix                 [única acción privilegiada]
Adaptador guarda el resultado en ordenes-resueltas.json ANTES de confirmar.

Adaptador ──POST /api/ingesta/correo/ordenes/{id}/resultado (clave ORDENES)──> GatewayOrdenesController.resultado
     GatewayOrdenesController.resultado ──resultado──> OrdenCorreoService
     OrdenCorreoService ──deFuente / finalizar──> OrdenCorreoRepositorio           [EJECUTADA o FALLIDA]
     OrdenCorreoService ──registrarDetalle──> AuditoriaService                     [CORREO_ORDEN_EJECUTADA / FALLIDA]
```

**Explicación de cada flecha:**

- **Solicitante → liberar.** Pide la liberación con `CORREO_LIBERAR_SOLICITAR`. El cuerpo es `{motivo}` obligatorio.
- **liberar → solicitarLiberacion.** El controlador no tiene lógica: pasa la petición al servicio.
- **solicitarLiberacion → mensaje (FOR UPDATE).** Lee la extensión de correo de la señal con bloqueo, para que dos órdenes concurrentes sobre el mismo mensaje se serialicen. Si el mensaje no tiene cola válida, 409 `MENSAJE_SIN_COLA`.
- **solicitarLiberacion → expirar.** Antes de comprobar nada, vence las órdenes viejas de esa señal. Así una SOLICITADA de hace 25 h no bloquea la nueva solicitud.
- **solicitarLiberacion → entregado / liberacionEjecutada.** Impide liberar algo ya liberado (`YA_LIBERADO`) o ya entregado (`YA_ENTREGADO`).
- **solicitarLiberacion → insertar.** El índice único parcial `ux_ordenes_correo_abierta` impide dos órdenes abiertas del mismo tipo para la misma señal. Si choca, 409 `ORDEN_EN_CURSO`.
- **Aprobador → aprobar.** Otra persona con `CORREO_LIBERAR_APROBAR`. El servicio rechaza si es quien pidió (`MISMO_SOLICITANTE`). La base de datos lo impone también con dos CHECK: `decidida_por` no nulo para LIBERAR fuera de SOLICITADA o CANCELADA, y `decidida_por` distinto de `solicitada_por`. Al aprobar, el servicio revalida la entrega: si el gateway ya informó ENTREGA, 409 `YA_ENTREGADO`.
- **Adaptador → GET ordenes.** Pull periódico. Sin orden, la respuesta trae una lista vacía. El gateway usa la clave del ámbito ORDENES, no la de eventos (`INCIDESEC_CLAVE_ORDENES`).
- **pendientes → expirar antes de tomar.** Dentro de la misma transacción, una APROBADA vencida se cancela antes de que el gateway pueda tomarla. Es la protección contra aprobaciones viejas.
- **pendientes → tomar.** Pasa a EN_PROCESO las APROBADA y devuelve también las EN_PROCESO que ya tomó esa misma credencial (reintento tras una confirmación perdida). Las tomadas por otra credencial no se entregan.
- **Adaptador → postqueue -j.** Antes de actuar, comprueba el estado real. LIBERAR exige `queue_name = hold`; RETENER exige que no esté en hold. Si IncideSec informó el destinatario, debe figurar en el mensaje. Si la cola ya no existe, `NO_EN_COLA`. Una cola reutilizada por Postfix es otro mensaje: `MENSAJE_DISTINTO`.
- **Adaptador → incidesec-postsuper.** Se llama con `sudo -n`. sudoers autoriza solo ese archivo, no `postsuper` directamente (que admitiría `ALL`).
- **incidesec-postsuper → postsuper.** El envoltorio vuelve a validar: exactamente 2 argumentos, acción `liberar` o `retener`, cola de 6 a 20 letras o dígitos. Ejecuta `postsuper -H` (liberar) o `postsuper -h` (retener) sobre UNA cola.
- **Guarda antes de confirmar.** El resultado se escribe en `ordenes-resueltas.json` antes del `POST`. Si la confirmación se pierde, la siguiente vuelta solo reconfirma y no repite `postsuper`.
- **Adaptador → resultado.** Envía `{estado, codigo}`, con `estado` EJECUTADA o FALLIDA. `codigo` sigue el patrón `[A-Za-z0-9_.:/ -]+` (60 caracteres).
- **resultado → finalizar.** Si la orden ya tiene el mismo resultado, es idempotente (200). Si tiene otro resultado distinto, 409 `ORDEN_CERRADA`.

### 5.3 Secuencia de la entrega (la prueba real)

```
Postfix (registro) ──adaptador postfix──> eventos locales ──adaptador enviar──> POST /api/ingesta/correo
     POST /api/ingesta/correo ──IngestaController──> CorreoIngestaService.ingerir ──> senales_correo (ENTREGAR, ENTREGADO)
     GET /api/correo/ordenes ──OrdenCorreoService.respuesta──> OrdenCorreoRepositorio.entregado
          entregaConfirmada = true solo si hay ENTREGADO de esa cola y destinatario desde finalizada_at - 120 s
```

- **Postfix → adaptador postfix → enviar.** Es el camino normal de los eventos (D-GW-03). No cambia con H-13.
- **CorreoIngestaService.ingerir.** Normaliza el evento y lo guarda como señal. Es lo que permite que `entregado` encuentre la entrega posterior.
- **respuesta → entregado.** La entrega no la confirma la respuesta de EJECUTADA. Solo un evento ENTREGA posterior la confirma (`entregaConfirmada`). EJECUTADA significa que Postfix aceptó `postsuper`.

### 5.4 Flujo real de punta a punta (frontend, backend, gateway y Postfix)

```
RetenidosPage (botón Cancelar + MotivoDialog) ──correoApi.cancelar(id, motivo)──> POST /api/correo/ordenes/{id}/cancelar
     OrdenCorreoController.cancelar ──autoridades + motivo──> OrdenCorreoService.cancelar
     OrdenCorreoService.cancelar ──bloquear (FOR UPDATE)──> OrdenCorreoRepositorio.bloquear ──> PostgreSQL: ordenes_correo
     OrdenCorreoService.cancelar ──cancelar (WHERE estado IN SOLICITADA, APROBADA)──> OrdenCorreoRepositorio.cancelar ──> ordenes_correo
     OrdenCorreoService.cancelar ──registrarDetalle──> AuditoriaService ──> eventos_auditoria (CORREO_ORDEN_CANCELADA)

incidesec_adaptador.py ordenes ──GET /api/ingesta/correo/ordenes (clave ORDENES)──> GatewayOrdenesController.pendientes
     GatewayOrdenesController.pendientes ──pendientes(ContextoColector)──> OrdenCorreoService.pendientes
     OrdenCorreoService.pendientes ──expirar y tomar (misma transacción)──> OrdenCorreoRepositorio ──> ordenes_correo (APROBADA -> EN_PROCESO)
incidesec_adaptador.py ejecutar_ordenes ──tomar_cerrojo──> spool/ordenes.lock (una vuelta a la vez)
incidesec_adaptador.py ejecutar_ordenes ──_resolver_orden ──> estado_cola ──postqueue -j──> Postfix (estado real de la cola)
incidesec_adaptador.py _resolver_orden ──sudo -n incidesec-postsuper liberar|retener <cola>──> gateway/scripts/incidesec-postsuper ──exec postsuper -H|-h──> Postfix
incidesec_adaptador.py ejecutar_ordenes ──guarda ordenes-resueltas.json antes de confirmar──> disco local del gateway
incidesec_adaptador.py ejecutar_ordenes ──POST /api/ingesta/correo/ordenes/{id}/resultado──> GatewayOrdenesController.resultado
     GatewayOrdenesController.resultado ──resultado (credencial que tomó la orden)──> OrdenCorreoService.resultado
     OrdenCorreoService.resultado ──finalizar (WHERE estado = EN_PROCESO)──> OrdenCorreoRepositorio ──> ordenes_correo (EJECUTADA o FALLIDA)
Postfix (registro) ──incidesec_adaptador postfix / enviar──> POST /api/ingesta/correo ──> CorreoIngestaService ──> senales_correo (ENTREGADO)
     la respuesta de GET /api/correo/ordenes calcula entregaConfirmada solo con esa entrega posterior
```

**Explicación de cada flecha:**

1. **RetenidosPage → correoApi.cancelar.** El botón aparece solo si la orden está SOLICITADA o APROBADA y la sesión tiene el permiso del tipo (RETENER: `CORREO_RETENER`; LIBERAR: `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_APROBAR`). El motivo es obligatorio y el diálogo no permite doble envío. La interfaz solo oculta el botón: la regla está en el backend.
2. **Controlador → servicio.** El controlador pasa el usuario y el conjunto de autoridades (`PERM_…`) al servicio. No decide nada.
3. **Servicio → bloquear.** `SELECT … FOR UPDATE` filtrado por organización. Una orden de otra organización devuelve 404.
4. **Servicio → cancelar (repositorio).** Sentencia con guarda de estado: solo cambia si la orden sigue SOLICITADA o APROBADA. Devuelve el número de filas; el servicio exige 1 o lanza 409 `ORDEN_NO_CANCELABLE`. No toca `motivo_decision`.
5. **Servicio → auditoría.** El motivo va a `eventos_auditoria`, no a la orden.
6. **Adaptador → GET ordenes.** Pull periódico con la clave ORDENES de la fuente. Sin clave válida, 403.
7. **pendientes → expirar y tomar.** En una sola transacción: primero vence las SOLICITADA y APROBADA vencidas, después toma las APROBADA. Una APROBADA vencida nunca llega al gateway.
8. **ejecutar_ordenes → tomar_cerrojo.** Si otra vuelta tiene el cerrojo, la vuelta actual termina sin ejecutar nada (`omitida: YA_EN_EJECUCION`). En Windows no hay cerrojo.
9. **_resolver_orden → estado_cola.** Pregunta a Postfix el estado real del mensaje antes de actuar. Si la cola ya no existe o el destinatario no coincide, no ejecuta nada.
10. **_resolver_orden → incidesec-postsuper.** La única orden privilegiada. El envoltorio vuelve a validar la cola (6 a 20 alfanuméricos) y ejecuta una sola acción.
11. **Guarda antes de confirmar.** El resultado se escribe en `ordenes-resueltas.json` antes de confirmarlo. Si la confirmación se pierde, la siguiente vuelta solo reconfirma (no repite `postsuper`).
12. **Adaptador → resultado.** Confirma `EJECUTADA` o `FALLIDA`. Un 409 significa que IncideSec ya registró otro resultado o que la orden no es de esa credencial.
13. **resultado → finalizar.** `UPDATE` con `WHERE estado = 'EN_PROCESO'`: si la orden ya no está en proceso, el servicio responde 409 `ORDEN_CERRADA` (o reconfirma si el resultado coincide).
14. **Postfix → ENTREGA → entregaConfirmada.** Lo que demuestra la entrega es el evento `status=sent` posterior. `EJECUTADA` solo dice que `postsuper` se aceptó.

### 5.5 Barrido programado y reconciliación de EN_PROCESO atascadas (D-GW-09)

```
OrdenesCorreoProgramado.barrer (@Scheduled cada 60 s) ──barrer()──> OrdenCorreoService.barrer (@Transactional)
     OrdenCorreoService.barrer ──expirar(sin filtros, actor null)──> OrdenCorreoRepositorio.expirar ──> CANCELADA/EXPIRADA (FOR UPDATE SKIP LOCKED)
     OrdenCorreoService.barrer ──atascadasSinAlerta(30 min)──> OrdenCorreoRepositorio ──> EN_PROCESO sin alerta previa
     OrdenCorreoService.barrer ──registrarDetalle(CORREO_ORDEN_ATASCADA)──> eventos_auditoria (una alerta por orden)

Persona con CORREO_LIBERAR_APROBAR ──POST /api/correo/ordenes/{id}/reconciliar {resultado, motivo}──> OrdenCorreoController.reconciliar
     OrdenCorreoController.reconciliar ──reconciliar(actor, id, resultado, motivo)──> OrdenCorreoService.reconciliar (@Transactional)
     OrdenCorreoService.reconciliar ──bloquear y comprobar atascada (> 30 min)──> OrdenCorreoRepositorio.bloquear
     OrdenCorreoService.reconciliar ──reconciliar (WHERE estado = EN_PROCESO)──> OrdenCorreoRepositorio ──> EJECUTADA o FALLIDA, RECONCILIADA_MANUAL
     OrdenCorreoService.reconciliar ──registrarDetalle(CORREO_ORDEN_RECONCILIADA, con actor)──> eventos_auditoria
```

**Explicación de cada flecha:**

1. **Barrido → barrer.** Cada 60 s, con `fixedDelay` (no se solapa consigo mismo). Si la base es `incidesec_dev`, no barre (la consulta `SELECT current_database()` solo lee).
2. **barrer → expirar.** Expira las vencidas de TODAS las organizaciones con actor nulo. `FOR UPDATE SKIP LOCKED`: si otra transacción tiene una fila, la salta y la verá en el siguiente barrido (sin esperar, sin interbloqueo).
3. **barrer → atascadasSinAlerta.** Busca EN_PROCESO con más de 30 minutos desde `tomada_at` y sin alerta previa (dedupe por `eventos_auditoria.despues->>'orden'`).
4. **barrer → alerta.** Escribe una sola `CORREO_ORDEN_ATASCADA`. La orden atascada NO se cancela ni se vuelve a ejecutar.
5. **Reconciliar.** Solo una persona con `CORREO_LIBERAR_APROBAR`, con el resultado que observó en el gateway (`EJECUTADA` o `FALLIDA`) y un motivo. La orden debe estar EN_PROCESO y llevar más de 30 minutos sin confirmar (409 `ORDEN_NO_ATASCADA` si no). La reconciliación **no ejecuta nada en Postfix**.
6. **reconciliar → UPDATE guardado.** `WHERE estado = 'EN_PROCESO'`: si cambia de estado mientras tanto, 409 `ORDEN_NO_ATASCADA`. Resultado `RECONCILIADA_MANUAL`.
7. **Auditoría con actor.** La reconciliación registra quién la hizo, el resultado y el motivo.
8. **Resultado tardío del gateway.** Si después llega el `POST …/resultado`, la orden ya no está EN_PROCESO: 409 (`ORDEN_CERRADA`), tal como se probó.

## 6. Clases, métodos y validaciones

### `OrdenCorreoService` (servicio)

| Método | Visibilidad | Qué hace | Errores |
|---|---|---|---|
| `mensaje(org, senalId)` | privado | Carga la señal y comprueba que la cola es válida y que hay fuente. | 404 `Senal`; 409 `MENSAJE_SIN_COLA` |
| `expirar(org, fuenteId, senalId)` | privado | Vence las órdenes viejas y audita cada una (`CORREO_ORDEN_EXPIRADA`, actor null). | — |
| `cancelar(actor, permisos, ordenId, motivo)` | público, `@Transactional` | Cancela SOLICITADA o APROBADA, con separación de funciones por tipo (el controlador pasa las autoridades). Audita `CORREO_ORDEN_CANCELADA` con el motivo. | 404 `Orden`; 403 `ACCESO_DENEGADO`; 409 `ORDEN_NO_CANCELABLE` |
| `solicitarLiberacion(actor, senalId, motivo)` | público | Crea una SOLICITADA. | 409 `MENSAJE_NO_RETENIDO`, `YA_LIBERADO`, `YA_ENTREGADO`, `ORDEN_EN_CURSO` |
| `retener(actor, senalId, motivo)` | público | Crea una APROBADA de tipo RETENER. | 409 `MENSAJE_NO_RETENIBLE`, `YA_ENTREGADO`, `ORDEN_EN_CURSO` |
| `crear(…)` | privado | Inserta la orden y audita. Comprueba que la fuente es CORREO. | 404 `Fuente`; 409 `ORDEN_EN_CURSO` |
| `decidir(actor, ordenId, aprobar, motivo)` | público | Aprueba o rechaza una liberación SOLICITADA. | 409 `ORDEN_NO_PENDIENTE`, `MISMO_SOLICITANTE`, `YA_ENTREGADO` (al aprobar); 400 `MOTIVO_REQUERIDO` |
| `deSenal` / `listar` / `retenidos` | públicos, solo lectura | Listados. `listar` valida el filtro de estado. | 400 `FILTRO_INVALIDO` (estado no válido) |
| `pendientes(contexto)` | público, `@Transactional` | Expira y toma las órdenes del gateway. | 403 `FUENTE_NO_AUTORIZADA` |
| `resultado(contexto, ordenId, req)` | público, `@Transactional` | Registra EJECUTADA o FALLIDA de la credencial que tomó la orden. | 409 `GATEWAY_DISTINTO`, `ORDEN_CERRADA`; 404 `Orden` |
| `barrer()` | público, `@Transactional`, lo llama `OrdenesCorreoProgramado` | Expira las vencidas de todas las organizaciones (actor nulo) y alerta una vez cada EN_PROCESO atascada. Devuelve `[vencidas, atascadas]`. | — |
| `reconciliar(actor, ordenId, resultado, motivo)` | público, `@Transactional` | Cierra a mano una EN_PROCESO atascada (más de 30 min) con EJECUTADA o FALLIDA, con actor y motivo. No ejecuta nada en Postfix. | 404 `Orden`; 409 `ORDEN_NO_ATASCADA`; 400 si el resultado no es EJECUTADA o FALLIDA (DTO `ReconciliarRequest`) |
| `atascada(o)` | privado | `true` si la orden es EN_PROCESO y `tomada_at` supera `minutos-atascada`. | — |
| `respuesta(org, orden)` | privado | Construye el DTO, calcula `entregaConfirmada` y `atascada`. | — |

**Plazos configurables** (`OrdenCorreoService`, constructor con `@Value`): `incidesec.correo.ordenes.horas-solicitada` (24), `minutos-aprobada` (60) y `minutos-atascada` (30). Si alguno es menor que 1, la aplicación no arranca.

**Validaciones de entrada:** `MotivoOrdenRequest.motivo` es obligatorio (`@NotBlank`, máximo 1000 caracteres, patrón `SenalDtos.TEXTO`). `ResultadoOrdenRequest.estado` solo admite `EJECUTADA` o `FALLIDA`. `ResultadoOrdenRequest.codigo` admite `[A-Za-z0-9_.:/ -]+` hasta 60 caracteres, así que un código con `;` se rechaza con 400 (la prueba `permisosAislamientoYOtroGateway` lo comprueba).

### `OrdenCorreoRepositorio` (JDBC)

| Método | Qué hace |
|---|---|
| `mensaje` | `SELECT … FOR UPDATE OF s` sobre `senales_correo` y `senales`. Serializa órdenes concurrentes sobre el mismo mensaje. |
| `entregado` | `EXISTS` de un evento `estado_relay = 'ENTREGADO'` de la misma cola y destinatario, posterior al hecho. |
| `insertar` | `INSERT … RETURNING id`. |
| `bloquear` / `deFuente` | `SELECT … FOR UPDATE` por organización (y fuente). |
| `decidir` | `UPDATE` de estado, `decidida_por`, `decidida_at`, `motivo_decision`. Fija `finalizada_at` si rechaza. |
| `tomar` | Devuelve APROBADA y EN_PROCESO de esa credencial (máximo 50). Pasa APROBADA a EN_PROCESO. |
| `finalizar` | Fija estado y `resultado_codigo`, y `finalizada_at`. |
| `expirar` | `UPDATE … RETURNING` a CANCELADA con EXPIRADA sobre una subconsulta con `FOR UPDATE SKIP LOCKED`: SOLICITADA tras 24 h y APROBADA sin tomar tras 60 min. EN_PROCESO no se toca. Filtros opcionales por organización, fuente y señal (null = todas). Devuelve la organización de cada fila para auditarla. |
| `atascadasSinAlerta(minutos)` | EN_PROCESO con `tomada_at` anterior a `minutos` y sin `CORREO_ORDEN_ATASCADA` previa (`eventos_auditoria.despues->>'orden'`). Máximo 100. |
| `reconciliar(org, id, estado)` | `UPDATE` a EJECUTADA o FALLIDA con `resultado_codigo = 'RECONCILIADA_MANUAL'` solo si sigue EN_PROCESO. Devuelve filas. |
| `cancelar` | `UPDATE` a CANCELADA con `resultado_codigo = 'CANCELADA'`. No toca `decidida_por` (cuatro ojos) ni `motivo_decision`. |
| `retenidos` | Lista los mensajes cuya última acción es RETENER, con la última orden y si hay entrega posterior. Solo muestra remitente, destinatario y asunto si la sesión tiene `SENALES_LEER_CONTENIDO`. |

**Guardas de estado (fase A, hallazgo 4 de la auditoría).** `decidir`, `finalizar`, `cancelar`, `reconciliar` y `tomar` filtran el estado en la propia sentencia (`WHERE estado = …`). `decidir`, `finalizar`, `cancelar` y `reconciliar` devuelven el número de filas: el servicio lanza 409 si no es 1. Así, un cambio concurrente no se pisa en silencio. No hay prueba que fuerce 0 filas.

### `incidesec_adaptador.py` (gateway)

| Función | Qué hace |
|---|---|
| `ejecutar_ordenes(spool, url, clave, …)` | Bucle principal: pide las órdenes, resuelve las nuevas, guarda el resultado y lo confirma. |
| `estado_cola(cola, ejecutar)` | Ejecuta `postqueue -j` y busca el mensaje por `queue_id`. Devuelve `None` si no está. |
| `_resolver_orden(o, ejecutar)` | Valida tipo y cola, compara estado y destinatario, ejecuta el envoltorio y devuelve `[estado, codigo]`. |
| `ORDEN_POSTSUPER` | `["sudo", "-n", "/usr/local/sbin/incidesec-postsuper"]`. |
| `_COLA_ORDEN`, `_ID_ORDEN` | Expresiones regulares estrictas para cola (6 a 20) e identificador UUID. |

## 7. Tablas

### `ordenes_correo` (V8, aplicada en `Incidesec_test`)

Columnas que usa el repositorio: `id`, `organizacion_id`, `fuente_id`, `senal_id`, `tipo` (LIBERAR o RETENER), `smtp_queue_id`, `destinatario`, `estado`, `motivo`, `solicitada_por`, `solicitada_at`, `decidida_por`, `decidida_at`, `motivo_decision`, `tomada_por_credencial`, `tomada_at`, `resultado_codigo`, `finalizada_at`.

Restricciones relevantes:

- `estado` admite SOLICITADA, APROBADA, EN_PROCESO, EJECUTADA, FALLIDA, RECHAZADA, CANCELADA.
- Cuatro ojos en la base: un CHECK exige `decidida_por` distinto de nulo para LIBERAR fuera de SOLICITADA o CANCELADA, y otro CHECK impide `decidida_por = solicitada_por` (`V8__control_gateway_correo.sql`, líneas 57 y 58).
- Estados finales (EJECUTADA, FALLIDA, RECHAZADA, CANCELADA) exigen `finalizada_at`.
- `resultado_codigo` sigue el mismo patrón que la API.
- `ux_ordenes_correo_abierta`: índice único parcial sobre `(organizacion_id, senal_id, tipo)` WHERE estado IN (SOLICITADA, APROBADA, EN_PROCESO). Impide una segunda orden abierta.
- Un trigger `BEFORE DELETE` (`trg_proteger_ordenes_correo`, función `fn_impedir_modificacion_historial`) impide borrar filas.

Sin cambio de esquema por D-GW-08: V8 ya admitía CANCELADA y EXPIRADA como código.

### Otras tablas que se leen o escriben

- `senales` y `senales_correo`: el hecho de retención o entrega del mensaje (`accion_smtp`, `estado_relay`, `smtp_queue_id`, `destinatario`).
- `credenciales_fuente`: la clave ORDENES tiene `ambito = 'ORDENES'`. Las credenciales se separan por función (D-GW-07).
- `eventos_auditoria`: cada paso queda registrado en la entidad `senal`.

## 8. Errores (códigos HTTP)

| Código | Cuándo |
|---|---|
| 400 `MOTIVO_REQUERIDO` | Rechazar sin motivo. |
| 400 `FILTRO_INVALIDO` | Estado de filtro no válido. |
| 400 | Motivo vacío o código con caracteres no permitidos. |
| 403 | Sin permiso de correo; cancelar sin el permiso del tipo de orden (`ACCESO_DENEGADO`); clave de otro ámbito (`ColectorSecurityConfig`), o en el gateway fuente no activa o no CORREO (`FUENTE_NO_AUTORIZADA`). Crear una orden sobre una fuente que no es CORREO da 404 `Fuente`. |
| 404 | Señal, orden o fuente de otra organización. Nunca se distingue de "no existe". |
| 409 `ORDEN_EN_CURSO` | Ya hay una orden abierta del mismo tipo. |
| 409 `ORDEN_NO_CANCELABLE` | Cancelar una orden que ya es EN_PROCESO o está cerrada. |
| 409 `ORDEN_NO_PENDIENTE` | Aprobar o rechazar una orden que no está SOLICITADA. |
| 409 `MISMO_SOLICITANTE` | La misma persona pide y aprueba. |
| 409 `YA_LIBERADO`, `YA_ENTREGADO`, `MENSAJE_NO_RETENIDO`, `MENSAJE_NO_RETENIBLE`, `MENSAJE_SIN_COLA` | Reglas del mensaje. |
| 409 `GATEWAY_DISTINTO` | Otra credencial intenta cerrar la orden. |
| 409 `ORDEN_NO_ATASCADA` | Reconciliar una orden que no está EN_PROCESO, que no lleva más de 30 min sin confirmar, o que cambió de estado mientras se reconciliaba. |
| 400 (resultado de reconciliar) | `resultado` distinto de EJECUTADA o FALLIDA (validación del DTO `ReconciliarRequest`). |
| 409 `ORDEN_CERRADA` | La orden ya tiene un resultado distinto. |

Códigos del adaptador (lo que se confirma a IncideSec como `codigo`): `LIBERADA`, `RETENIDA`, `ORDEN_INVALIDA`, `POSTQUEUE_NO_DISPONIBLE`, `NO_EN_COLA`, `MENSAJE_DISTINTO`, `NO_EN_HOLD`, `YA_EN_HOLD`, `POSTSUPER_NO_EJECUTABLE`, `FALLO_POSTSUPER`. Además el adaptador puede dejar `ARCHIVO_LOCAL_ILEGIBLE` o `HTTP_<código>` en su propia salida, sin confirmar nada.

## 9. Seguridad

- **Cuatro ojos:** la aprobación exige otra persona, en el servicio y en la base (CHECK).
- **Aislamiento:** la organización sale de la sesión o de la clave, nunca del cliente. Otra organización recibe 404.
- **Clave por función:** la de ORDENES no sirve para eventos ni para políticas (`ColectorSecurityConfig`, `COLECTOR_ORDENES`). Rotarla o crearla exige `CORREO_LIBERAR_APROBAR`.
- **Una sola orden privilegiada:** `incidesec-postsuper`, con sudoers para ese archivo únicamente. Valida la cola y nunca admite `ALL`, `-` ni comodines.
- **Cola no es identidad:** Postfix reutiliza identificadores. Por eso el adaptador exige que el destinatario coincida y que el estado sea el esperado.
- **Sin secretos en el código:** las claves llegan por variables de entorno del gateway (`INCIDESEC_CLAVE_ORDENES`). No se guardan en el repositorio ni en la documentación.
- **Auditoría:** cada paso queda en `eventos_auditoria`. La expiración disparada por una petición de usuario registra su actor; el barrido programado y la confirmación del gateway van sin actor (`null`). La reconciliación registra el actor y no ejecuta nada en Postfix.
- **Reconciliar exige** `CORREO_LIBERAR_APROBAR` (no `CORREO_LIBERAR_SOLICITAR`) y un motivo.

## 10. Pruebas

| Prueba | Qué cubre | Resultado registrado |
|---|---|---|
| `OrdenesCorreoIT.liberacionConCuatroOjosGatewayResultadoYEntregaConfirmada` | Solicitud, aprobación ajena, toma por el gateway, resultado, entrega posterior, auditoría, y que la base rechaza modificar `decidida_por` y borrar la orden aunque se salte el servicio. | PROBADO |
| `OrdenesCorreoIT.rechazoRetencionYReglasDelMensaje` | Rechazo con motivo, nueva solicitud tras rechazo, reglas del mensaje, retención directa y entrega previa. | PROBADO |
| `OrdenesCorreoIT.ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar` | Expiración de SOLICITADA a 25 h; cancelación manual; permisos; 409; expiración de APROBADA a 2 h; EN_PROCESO de 25 h que no expira (su EJECUTADA se acepta con 200 y su cancelación da 409 `ORDEN_NO_CANCELABLE`); 403 por tipo de orden; 409 `YA_ENTREGADO` al aprobar. | PROBADO (añadida y corregida 2026-11-16) |
| `OrdenesCorreoIT.permisosAislamientoYOtroGateway` | Permisos, aislamiento entre organizaciones, rotación de la clave y código con caracteres de shell. | PROBADO |
| `OrdenesCorreoIT.concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway` | Dos aprobadores a la vez: `[200, 409]` y una sola auditoría de aprobación. Cancelar contra aprobar: sin 5xx y estado final coherente. Dos sondeos del gateway: ambos 200 y EN_PROCESO una sola vez. EJECUTADA y FALLIDA simultáneas: uno 200 y otro 409. | PROBADO (fase A) |
| `OrdenesCorreoIT.barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar` | Barrido: vencida cancelada como EXPIRADA con actor nulo; atascada nunca cancelada; una sola alerta tras dos barridos. Reconciliar: 403 sin permiso, 400 con resultado inválido, 409 si no está atascada o ya se reconcilió; el resultado tardío del gateway da 409. | PROBADO (fase A). 404 de otra organización: no probado para reconciliar |
| `GatewayAdaptadorSimulacionIT` | Ciclo simulado completo adaptador-backend (8 escenarios) con Postfix y Rspamd simulados. | PROBADO (fase A); NO VALIDADO |
| `test_adaptador.py` | Adaptador con muestras sintéticas (`python -m unittest test_adaptador`). 34 pruebas; 1 omitida (cerrojo con `fcntl`, no corre en Windows). | 34 pruebas, 1 omitida (fase A, cifra del agente principal) |
| `incidesec-postsuper` | Validación de argumentos y cola. | Probado con `sh`; sin detalle de casos en el relevo |

Cifras de la fase A (2026-11-16, reportadas por el agente principal; el documentador no las reejecutó): backend unitarias 376/376; integración completa 429/429; `OrdenesCorreoIT` 6/6; `GatewayAdaptadorSimulacionIT` 1/1; arranque verificado con build aislado; frontend `tsc` 0 errores, `lint` 0, `vitest` 339/339, `build` correcto; adaptador 34 pruebas con 1 omitida. Detalle y comandos en `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md`.

NO EJECUTADO o NO VALIDADO: Postfix real, Rspamd real, la VM del gateway, Ubuntu (el cerrojo `fcntl` y el módulo Lua), el barrido programado observado en un servidor real, zonas horarias distintas, cancelar o reconciliar desde otra organización (404), la guarda de 0 filas forzada, la petición de reconciliar en Postman y la reconciliación en la interfaz (no existe).

## 11. Estado real

- **Backend:** IMPLEMENTADO y PROBADO (pruebas de integración contra `Incidesec_test`).
- **Adaptador y envoltorio:** IMPLEMENTADO y PROBADO con datos sintéticos.
- **Frontend:** `/correo/retenidos` muestra los retenidos y tiene el botón «Cancelar orden» (`0123aa3`; IMPLEMENTADO y con 8 pruebas en vitest). NO IMPLEMENTADO: reconciliar desde la interfaz, y mostrar la marca de atascada (`OrdenResponse.atascada` existe en la API, `types.ts` no la tiene).
- **Gateway real:** NO VALIDADO. Pendiente de prueba en Ubuntu.

## 12. Pendientes y límites

1. **Expiración perezosa.** Las órdenes vencidas se cancelan cuando alguien toca la señal o el gateway consulta. Los listados pueden mostrar un estado vencido hasta entonces. La protección contra aprobaciones viejas no depende de esto: la expiración ocurre antes de que el gateway tome la orden.
2. **EN_PROCESO atascada.** No expira ni se reintenta sola. El barrido la alerta a los 30 min (`CORREO_ORDEN_ATASCADA`, una vez) y una persona con `CORREO_LIBERAR_APROBAR` la reconcilia con el resultado observado en el gateway. Sin interfaz para reconciliar. Ver `docs/estado/HANDOFF_OPUS.md`, tarea 3.
3. **Multi-instancia.** No consta que la concurrencia entre instancias del backend se haya probado. Ver `docs/estado/HANDOFF_OPUS.md`.
4. **`ordenes-resueltas.json` nunca se poda** en el gateway. Crece con cada orden.
5. **Lua `quarantine`.** La retención automática de políticas (`gateway/rspamd/incidesec_politicas.lua`) sigue NO VALIDADA. Es un camino distinto de la retención por orden (que usa `postsuper -h`).
6. **Frontend: botón de cancelar implementado; reconciliar sin interfaz.**
7. **Barrido en las pruebas de integración: resuelto.** Verificado en el código: `@EnableScheduling` solo se activa con `Planificador` o `LimpiezaSesionesJob`, y ninguna de sus condiciones se cumple en el perfil `test`. Por eso `OrdenesCorreoProgramado` no se ejecuta en las pruebas, que llaman a `barrer()` directamente. El barrido programado sigue NO OBSERVADO en un servidor real.
8. **Confirmación de los plazos (SOLICITADA 24 h; APROBADA sin tomar 60 min; atascada 30 min)** por el usuario: POR VERIFICAR.
9. **Hallazgos de auditoría** (4, 6, 7, 8 y 9): estado definitivo en `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md` §2; los pendientes están en `docs/estado/HANDOFF_OPUS.md`, tarea 5.

## 13. Enlaces

- `docs/estado/DECISIONES_TECNICAS.md`: D-GW-06, D-GW-07 y D-GW-08.
- `docs/estado/ESTADO_ACTUAL.md` §0.S6 y §0.S7.
- `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16.
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.25.
- `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md`.
- `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md` (el adaptador y el módulo Lua).
- `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md` (pruebas de la fase A).
- `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (procedimiento Lua y HOLD en Ubuntu).
- `docs/aprendizaje/00_GUIA_DE_LECTURA.md`.
