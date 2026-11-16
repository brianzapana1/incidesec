# Órdenes de retención y liberación de correo (H-13): guía didáctica

**Estado: IMPLEMENTADO y PROBADO con pruebas de backend (`OrdenesCorreoIT`), adaptador sintético y envoltorio probado con `sh`. NO VALIDADO con Postfix ni Rspamd reales, ni en Ubuntu.** Decisiones: D-GW-06 (órdenes), D-GW-07 (claves por función), D-GW-08 (expiración y cancelación). Fecha de la última redacción: 2026-11-16.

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
| `servicio/CredencialFuenteService.java` | `exigirPermisoDeAmbito`: crear o rotar la clave ORDENES exige `CORREO_LIBERAR_APROBAR`. |
| `config/ColectorSecurityConfig.java` | Asocia la clave ORDENES a la autoridad `COLECTOR_ORDENES` y protege las rutas del gateway. |

### Gateway (`gateway/`, código en `gateway/` del repositorio; se instala en la máquina del gateway, no en el servidor de IncideSec)

| Archivo | Responsabilidad |
|---|---|
| `adaptador/incidesec_adaptador.py` | Subcomando `ordenes`: tira las órdenes, comprueba la cola y confirma el resultado. |
| `scripts/incidesec-postsuper` | Envoltorio de root. Único comando privilegiado que el adaptador puede ejecutar. |
| `adaptador/test_adaptador.py` | Pruebas unitarias del adaptador con muestras sintéticas. |

### Otros

- `backend/sql/propuestas/V8__control_gateway_correo.sql`: tabla `ordenes_correo`, índices, CHECK y trigger de protección contra borrado. Aplicada en `Incidesec_test`.
- `backend/src/test/java/com/incidesec/backend/integraciones/OrdenesCorreoIT.java`: 4 pruebas de integración por HTTP.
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
8. **Vencimiento → CANCELADA con EXPIRADA.** `OrdenCorreoService.expirar` (privado) llama a `repo.expirar`. Aplica a SOLICITADA después de 24 h y a APROBADA sin tomar después de 60 min desde su decisión. EN_PROCESO nunca expira: si el gateway no cierra la orden, queda así (sección 12).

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
| `respuesta(org, orden)` | privado | Construye el DTO y calcula `entregaConfirmada`. | — |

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
| `expirar` | `UPDATE … RETURNING` a CANCELADA con EXPIRADA: SOLICITADA tras 24 h y APROBADA sin tomar tras 60 min. EN_PROCESO no se toca. Filtros opcionales por fuente y señal. |
| `cancelar` | `UPDATE` a CANCELADA con `resultado_codigo = 'CANCELADA'`. No toca `decidida_por` (cuatro ojos) ni `motivo_decision`. |
| `retenidos` | Lista los mensajes cuya última acción es RETENER, con la última orden y si hay entrega posterior. Solo muestra remitente, destinatario y asunto si la sesión tiene `SENALES_LEER_CONTENIDO`. |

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
| 409 `ORDEN_CERRADA` | La orden ya tiene un resultado distinto. |

Códigos del adaptador (lo que se confirma a IncideSec como `codigo`): `LIBERADA`, `RETENIDA`, `ORDEN_INVALIDA`, `POSTQUEUE_NO_DISPONIBLE`, `NO_EN_COLA`, `MENSAJE_DISTINTO`, `NO_EN_HOLD`, `YA_EN_HOLD`, `POSTSUPER_NO_EJECUTABLE`, `FALLO_POSTSUPER`. Además el adaptador puede dejar `ARCHIVO_LOCAL_ILEGIBLE` o `HTTP_<código>` en su propia salida, sin confirmar nada.

## 9. Seguridad

- **Cuatro ojos:** la aprobación exige otra persona, en el servicio y en la base (CHECK).
- **Aislamiento:** la organización sale de la sesión o de la clave, nunca del cliente. Otra organización recibe 404.
- **Clave por función:** la de ORDENES no sirve para eventos ni para políticas (`ColectorSecurityConfig`, `COLECTOR_ORDENES`). Rotarla o crearla exige `CORREO_LIBERAR_APROBAR`.
- **Una sola orden privilegiada:** `incidesec-postsuper`, con sudoers para ese archivo únicamente. Valida la cola y nunca admite `ALL`, `-` ni comodines.
- **Cola no es identidad:** Postfix reutiliza identificadores. Por eso el adaptador exige que el destinatario coincida y que el estado sea el esperado.
- **Sin secretos en el código:** las claves llegan por variables de entorno del gateway (`INCIDESEC_CLAVE_ORDENES`). No se guardan en el repositorio ni en la documentación.
- **Auditoría:** cada paso queda en `eventos_auditoria`. Expiración y confirmación del gateway van sin actor (`null`).

## 10. Pruebas

| Prueba | Qué cubre | Resultado registrado |
|---|---|---|
| `OrdenesCorreoIT.liberacionConCuatroOjosGatewayResultadoYEntregaConfirmada` | Solicitud, aprobación ajena, toma por el gateway, resultado, entrega posterior, auditoría, y que la base rechaza modificar `decidida_por` y borrar la orden aunque se salte el servicio. | PROBADO |
| `OrdenesCorreoIT.rechazoRetencionYReglasDelMensaje` | Rechazo con motivo, nueva solicitud tras rechazo, reglas del mensaje, retención directa y entrega previa. | PROBADO |
| `OrdenesCorreoIT.ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar` | Expiración de SOLICITADA a 25 h; cancelación manual; permisos; 409; expiración de APROBADA a 2 h; EN_PROCESO de 25 h que no expira (su EJECUTADA se acepta con 200 y su cancelación da 409 `ORDEN_NO_CANCELABLE`); 403 por tipo de orden; 409 `YA_ENTREGADO` al aprobar. | PROBADO (añadida y corregida 2026-11-16) |
| `OrdenesCorreoIT.permisosAislamientoYOtroGateway` | Permisos, aislamiento entre organizaciones, rotación de la clave y código con caracteres de shell. | PROBADO |
| `test_adaptador.py` | Adaptador con muestras sintéticas (`python -m unittest test_adaptador`). | 33/33 según `ESTADO_ACTUAL.md` §0.S6; no se reejecutó en esta sesión |
| `incidesec-postsuper` | Validación de argumentos y cola. | Probado con `sh`; sin detalle de casos en el relevo |

Cifras de la sesión del 2026-11-16 (reportadas por el agente principal, no reejecutadas por el documentador): `OrdenesCorreoIT` 4/4; `mvn -B -ntp test` 376/376; arranque verificado con build aislado (HTTP 401 en 4 rutas). La suite completa de integración no se ejecutó en esa sesión.

NO EJECUTADO: Postfix real, Rspamd real, Ubuntu, la VM del gateway, el navegador (no hay botón de cancelar), y la petición nueva de Postman.

## 11. Estado real

- **Backend:** IMPLEMENTADO y PROBADO (pruebas de integración contra `Incidesec_test`).
- **Adaptador y envoltorio:** IMPLEMENTADO y PROBADO con datos sintéticos.
- **Frontend:** parcial. `/correo/retenidos` muestra los retenidos. No hay botón de cancelar (NO IMPLEMENTADO).
- **Gateway real:** NO VALIDADO. Pendiente de prueba en Ubuntu.

## 12. Pendientes y límites

1. **Expiración perezosa.** Las órdenes vencidas se cancelan cuando alguien toca la señal o el gateway consulta. Los listados pueden mostrar un estado vencido hasta entonces. La protección contra aprobaciones viejas no depende de esto: la expiración ocurre antes de que el gateway tome la orden.
2. **EN_PROCESO atascada.** No expira. Si la credencial que la tomó queda revocada o el resultado no llega, la orden queda EN_PROCESO sin salida automática. Ver `docs/estado/HANDOFF_OPUS.md`, tarea 3.
3. **Multi-instancia.** No consta que la concurrencia entre instancias del backend se haya probado. Ver `docs/estado/HANDOFF_OPUS.md`.
4. **`ordenes-resueltas.json` nunca se poda** en el gateway. Crece con cada orden.
5. **Lua `quarantine`.** La retención automática de políticas (`gateway/rspamd/incidesec_politicas.lua`) sigue NO VALIDADA. Es un camino distinto de la retención por orden (que usa `postsuper -h`).
6. **Frontend sin botón de cancelar.**
7. **Confirmación de los plazos (SOLICITADA 24 h; APROBADA sin tomar 60 min)** por el usuario: POR VERIFICAR.
8. **Hallazgos de auditoría abiertos** (4, 6, 7, 8 y 9): ver `docs/estado/HANDOFF_OPUS.md`, tarea 5. Sin probar: concurrencia y cancelar desde otra organización (404).

## 13. Enlaces

- `docs/estado/DECISIONES_TECNICAS.md`: D-GW-06, D-GW-07 y D-GW-08.
- `docs/estado/ESTADO_ACTUAL.md` §0.S6 y §0.S7.
- `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16.
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.25.
- `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md`.
- `docs/aprendizaje/00_GUIA_DE_LECTURA.md`.
