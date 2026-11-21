# Informe de pruebas: Fase A del gateway de correo, cierre local (2026-11-16)

**Alcance.** Órdenes de retención y liberación (H-13) después de la auditoría: guardas de estado, barrido programado, reconciliación manual de EN_PROCESO atascadas, cerrojo del adaptador, simulación adaptador-backend, procedimiento Lua/HOLD y botón de cancelar en el frontend.

**Commits locales (rama `feat/gateway-smtp-control`; los hace el agente principal; no hay push):**

| Commit | Contenido |
|---|---|
| `fa96036` | Expirar y cancelar órdenes abiertas (base de la auditoría). |
| `29a5a40` | Backend: guardas de estado, barrido, reconciliación, plazos configurables, `SKIP LOCKED`. |
| `3138f62` | Simulación adaptador-backend, cerrojo de `ordenes`, Lua con la forma de tabla de `set_pre_result`, procedimiento Lua/HOLD. |
| `0123aa3` | Frontend: botón «Cancelar orden» en `RetenidosPage`. |

**Estado de este informe.** PROBADO en local con `Incidesec_test` y con Python real contra un backend real y Postfix/Rspamd simulados. NO VALIDADO con Postfix, Rspamd, la VM de Azure ni Ubuntu.

---

## 1. Cifras de prueba (reportadas por el agente principal, build aislado con `-Dincidesec.build.dir`)

| Comando o prueba | Resultado | Notas |
|---|---|---|
| Backend, pruebas unitarias | 376/376 | `mvn -B -ntp test`. Cifra reportada por el agente principal en esta ronda. |
| Backend, integración completa | 429/429 | Incluye `EmpaquetadoIT` 3/3, `OrdenesCorreoIT` 6/6 y `GatewayAdaptadorSimulacionIT` 1/1. |
| Arranque real del JAR | ARRANQUE VERIFICADO | Perfil `test`. El planificador general está apagado en ese perfil, y el barrido de órdenes no se ejecuta en pruebas de integración (ver §6, resuelto por código). No se observó el barrido ejecutándose en un servidor real. |
| Frontend `pnpm exec tsc -b` | 0 errores | |
| Frontend `pnpm lint` | 0 errores | |
| Frontend `pnpm test` (vitest) | 339/339 | +8 pruebas nuevas de cancelar. |
| Frontend `pnpm build` | Correcto | |
| Adaptador `python -m unittest test_adaptador` | 34 pruebas, 1 omitida | La omitida es el cerrojo con `fcntl`: no corre en Windows. NO PROBADO. |

**Incidencia durante la integración.** La primera corrida completa falló 2 pruebas de `SesionHttpRealIT` con `53300 too_many_connections`: un contexto Spring más agotaba el pool. Se limitó `spring.datasource.hikari.maximum-pool-size=4` en `backend/src/main/resources/application-test.properties`. La segunda corrida pasó. La causa exacta (cuántos contextos abre la suite) no se investigó a fondo; es un límite del entorno de pruebas, no una corrección de la lógica de órdenes.

---

## 2. Hallazgos de la auditoría (`auditor-incidesec`, hito `fa96036`) y estado definitivo

| # | Severidad | Causa | Archivo o método | Riesgo | Solución | Prueba | Resultado |
|---|---|---|---|---|---|---|---|
| 1 | — | Ver `fa96036` | — | — | Corregido en `fa96036` | `OrdenesCorreoIT` | CORREGIDO |
| 2 | — | Ver `fa96036` | — | — | Corregido en `fa96036` | `OrdenesCorreoIT` | CORREGIDO |
| 3 | — | Ver `fa96036` | — | — | Corregido en `fa96036` | `OrdenesCorreoIT` | CORREGIDO |
| 4 | MEDIO-BAJO | `UPDATE` de `decidir`, `finalizar`, `cancelar`, `tomar` y `expirar` sin guarda de estado ni comprobación del número de filas. | `OrdenCorreoRepositorio` (`decidir`, `finalizar`, `cancelar`, `reconciliar`: filtran `estado = ...` y devuelven `int`); `OrdenCorreoService` lanza 409 si el resultado no es 1. | Un `UPDATE` sin guarda podía pisar un cambio concurrente. | Guarda de estado en la sentencia y comprobación `!= 1` en el servicio. | Indirecta: `concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway`. | CORREGIDO. **No hay prueba que fuerce 0 filas** (límite). |
| 5 | — | Ver `fa96036` | — | — | Corregido en `fa96036` | `OrdenesCorreoIT` | CORREGIDO |
| 6 | BAJO | La expiración se hacía dentro de la transacción de una petición; si la petición acababa en 409, la expiración se revertía. Los listados mostraban el estado vencido hasta la siguiente escritura. | `OrdenCorreoService.expirar` en `solicitarLiberacion`, `retener`, `decidir`. | Una orden vencida sigue viva hasta que alguien toca la señal. | MITIGADO: `OrdenCorreoService.barrer()` expira de forma independiente cada 60 s (`OrdenesCorreoProgramado`). El camino en línea sigue revirtiéndose. | `barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar` (barrido invocado en la prueba). | MITIGADO. El barrido programado **no se observó en ejecución real**. |
| 7 | BAJO | `CORREO_ORDEN_EXPIRADA` se auditaba con actor nulo aunque la disparara una persona. | `OrdenCorreoService.expirar(…, actorId)`. | Trazabilidad incompleta. | CORREGIDO para las expiraciones disparadas por una petición de usuario (se registra el actor). Actor nulo POR DISEÑO en el barrido y en el sondeo del gateway. | Sin prueba específica del actor en el camino de usuario. | CORREGIDO, sin prueba específica. |
| 8 | BAJO | `cancelar` no expira las vencidas antes de validar el estado. | `OrdenCorreoService.cancelar`. | Una orden vencida que se cancela manualmente queda como CANCELADA con código `CANCELADA`, no `EXPIRADA`. | ACEPTADO sin cambio. Casi inalcanzable con el barrido de 60 s. | No aplica. | ACEPTADO. |
| 9 | BAJO | Orden de bloqueo no determinista entre `expirar` (varias filas) y `tomar`: riesgo teórico de interbloqueo (SQLSTATE 40P01). | `OrdenCorreoRepositorio.expirar` (subconsulta con `FOR UPDATE SKIP LOCKED`). | Interbloqueo entre el barrido y el sondeo del gateway. | MITIGADO con `SKIP LOCKED` en `expirar`: nunca espera una fila que otra transacción tiene. | Sin prueba específica. El orden de bloqueos entre `tomar` y `decidir` no se analizó a fondo ni se reprodujo. | MITIGADO. Análisis incompleto. |

**Hallazgos que quedan en `docs/estado/HANDOFF_OPUS.md`:** 6 (barrido sin ejecución real observada), 9 (análisis completo de orden de bloqueos), y la prueba de la guarda de 0 filas (4).

---

## 3. Concurrencia, reconciliación y barrido (`OrdenesCorreoIT`, 6/6)

Pruebas nuevas o corregidas en esta fase:

- `concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway`:
  - Dos aprobadores a la vez: resultado `[200, 409]` y una sola auditoría de aprobación.
  - Cancelar contra aprobar a la vez: sin errores 5xx; estado final coherente.
  - Dos sondeos del gateway a la vez: ambos 200; la EN_PROCESO se toma una sola vez.
  - Resultados EJECUTADA y FALLIDA simultáneos: uno 200 y el otro 409.
- `barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar`:
  - Vencida cancelada como EXPIRADA con actor nulo.
  - Una EN_PROCESO atascada nunca se cancela.
  - Una sola alerta (`CORREO_ORDEN_ATASCADA`) tras dos barridos.
  - Reconciliar: 403 sin permiso; 404 de otra organización (probado en el IT de permisos, pero no para reconciliar); 400 con resultado inválido; 409 si la orden no está atascada o ya se reconcilió.
  - El resultado tardío del gateway sobre una orden reconciliada da 409.
- Autoaprobación prohibida: probada (CHECK en la base y comprobación en el servicio).

**No probado:**

- Zonas horarias distintas: razonado (columnas `timestamptz`, `now()` en la base, `Instant` en Java), no probado.
- Cancelar una orden de otra organización (404): no probado para cancelar.
- La guarda que devuelve 0 filas de forma forzada: no probada.

---

## 4. Simulación adaptador-backend (`GatewayAdaptadorSimulacionIT`, 1/1)

`gateway/simulacion/ciclo_simulado.py` importa el adaptador real (`incidesec_adaptador.py`). El backend corre en un servidor HTTP local con `Incidesec_test`. **Postfix y Rspamd están SIMULADOS** con un archivo JSON de estado: `postqueue -j`, `sudo incidesec-postsuper` y `rspamadm`/`systemctl reload` se responden desde ese archivo.

Escenarios de la prueba (8):

1. Ingesta Rspamd y Postfix correlacionada por cola.
2. Claves INGESTA, POLITICAS y ORDENES separadas: con la clave equivocada, 403 y el evento queda en la cola en disco.
3. Política publicada, huella verificada, confirmada: APLICADA.
4. Liberación con cuatro ojos: `postsuper` simulado una sola vez; el reintento no lo repite.
5. EJECUTADA no equivale a entregada: la entrega la demuestra el evento `status=sent`.
6. Backend caído (error HTTP, evento en cola) y reintento.
7. Orden cancelada antes de tomar: 0 ejecutadas.
8. Aprobación vencida (más de 60 min): no se ejecuta. Cola reutilizada con otro destinatario: `FALLIDA` con `MENSAJE_DISTINTO`, sin ejecutar.

**Esto NO integra ni valida el gateway de Azure.** Solo demuestra que el código del adaptador y el backend cooperan con los contratos esperados.

---

## 5. Cerrojo del adaptador

`tomar_cerrojo(archivo)` (`gateway/adaptador/incidesec_adaptador.py`) toma un `flock` exclusivo no bloqueante sobre `spool/ordenes.lock`. Si otra vuelta de `ordenes` lo tiene, `main()` termina con `omitida: YA_EN_EJECUCION` y no ejecuta nada en paralelo.

- En Ubuntu (POSIX) usa `fcntl`. **NO PROBADO** en la práctica: la prueba de la función está omitida en Windows.
- En Windows no hay cerrojo: la función devuelve `True` (laboratorio).

---

## 6. Barrido programado y pruebas de integración (RESUELTO)

`OrdenesCorreoProgramado` (`@Scheduled`, cada 60 s, `fixedDelay`) llama a `OrdenCorreoService.barrer()`. Activo por defecto mediante `@ConditionalOnProperty(incidesec.correo.ordenes.barrido, matchIfMissing=true)`.

**Resuelto (verificado leyendo el código, no ejecutando el barrido programado).** `@Scheduled` solo se ejecuta si hay `@EnableScheduling`. En el repositorio, `@EnableScheduling` aparece solo en dos clases `@Configuration` condicionadas: `Planificador` (requiere `incidesec.planificador.habilitado=true`, que está en `false` en `application-test.properties`) y `LimpiezaSesionesJob` (requiere `incidesec.sesion.limpieza-activa=true`, que no está definido en ningún perfil de prueba; `application.properties` la fija a `false` salvo que la variable de entorno `INCIDESEC_LIMPIEZA_SESIONES` diga otra cosa). Como ninguna condición se cumple en `test`, `OrdenesCorreoProgramado` no se ejecuta en las pruebas de integración aunque su propia bandera (`incidesec.correo.ordenes.barrido`, activa por defecto) no figure en el perfil. Las pruebas llaman a `OrdenCorreoService.barrer()` directamente. No hay decisión pendiente sobre apagarlo en pruebas. El barrido programado sigue **NO OBSERVADO en un servidor real**.

Además, `OrdenesCorreoProgramado.barrer()` ejecuta una consulta `SELECT current_database()` en cada vuelta y no barre si la base es `incidesec_dev`. La consulta conecta a la base de desarrollo, aunque solo lee.

---

## 7. Procedimiento Lua/HOLD y módulo Lua

- `gateway/rspamd/incidesec_politicas.lua` (línea 129): `task:set_pre_result({ action = ACCION[p.accion], message = mensaje, module = "incidesec" })`. Se pasó a la forma de tabla.
- Evidencia web del 2026-11-16 (`docs.rspamd.com`): `set_pre_result` se describe «para prefiltros» y no lo prohíbe en postfiltros; `quarantine` puede hacerse «via HOLD» y el parámetro `message` debe ser nil. El plugin oficial `force_actions.lua` llama a `set_pre_result` con la forma de tabla desde símbolos `postfilter`.
- **No se pudo leer el cuerpo en C de `lua_task_set_pre_result`.** La validación real sigue pendiente (SMTP-06).
- Procedimiento manual y reversible: `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md`. No se ha ejecutado.

**NO EJECUTADO:** Rspamd real, Postfix real, `quarantine` llegando como HOLD, carga de `lua.local.d`.

---

## 8. Frontend (`0123aa3`)

- Botón «Cancelar orden» en `frontend/src/features/correo/pages/RetenidosPage.tsx`. Se muestra según `puedeCancelar`: solo SOLICITADA o APROBADA; RETENER exige `CORREO_RETENER`; LIBERAR exige `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_APROBAR`.
- `correoApi.cancelar(id, motivo)` (`frontend/src/features/correo/api/correoApi.ts`) hace `POST /api/correo/ordenes/{id}/cancelar`.
- `MotivoDialog` reutilizado: motivo obligatorio, sin doble envío. Textos en `es` y `en`.
- 8 pruebas nuevas en `correo.test.tsx`.

**NO IMPLEMENTADO en frontend:**

- Reconciliar una EN_PROCESO atascada (`POST /api/correo/ordenes/{id}/reconciliar`). No hay interfaz.
- Mostrar la marca de atascada. `OrdenResponse.atascada` existe en la API, pero `frontend/src/features/correo/types.ts` no lo tiene.

---

## 9. Qué NO se ha probado

- Postfix real, Rspamd real, la VM de Azure, Ubuntu.
- Lua: `set_pre_result` en la VM, carga automática de `lua.local.d`, `quarantine` como HOLD.
- El cerrojo de `fcntl` en Ubuntu.
- El barrido programado en un servidor real: no se observó ejecutándose.
- Zonas horarias distintas.
- Cancelar una orden de otra organización (404).
- La guarda que devuelve 0 filas de forma forzada.
- Reconciliación desde la interfaz (no existe).
- La petición de reconciliar de Postman (no ejecutada con Postman ni Newman).
- La suite completa de integración en un entorno limpio: la cifra 429/429 es de la corrida con el pool limitado.

---

## 10. Qué debe hacer el usuario

1. Revisar y confirmar los plazos (SOLICITADA 24 h; APROBADA sin tomar 60 min; atascada a los 30 min para alerta). Ver `docs/estado/DECISIONES_TECNICAS.md` D-GW-08 y D-GW-09.
2. Decidir cómo se expone la reconciliación en la interfaz (HANDOFF_OPUS tarea 3).
3. Reimportar la colección de Postman: incluye las peticiones de cancelar (`ordenCorreoCancelarId`) y de reconciliar (`ordenCorreoReconciliarId`). Una colección importada antes no las tiene.
4. Nada que decidir sobre el barrido en pruebas: resuelto por código (§6).
5. En la VM de Ubuntu, cuando toque: seguir `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md`.

---

## 11. Instalación y reversión (resumen; el procedimiento completo está en el enlace)

**Archivos que van a Ubuntu:** `gateway/rspamd/incidesec_politicas.lua`, `gateway/adaptador/incidesec_adaptador.py`, `gateway/scripts/incidesec-postsuper`. **No se instalan** los archivos de `gateway/simulacion/` ni `gateway/adaptador/test_adaptador.py`.

**Reversión:** restaurar las copias de seguridad previas del módulo Lua y del adaptador; desactivar la política de prueba; quitar el módulo Lua si no se va a usar. El procedimiento detallado, con sus comandos, está en `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` §9. No duplicar aquí.

---

## 12. Discrepancias encontradas en esta fase

1. Planificador y barrido: ver §6.
2. `gateway/README.md` y `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16 afirmaban «sin expiración» y «no hay tarea programada». Corregidos en esta misma pasada.
3. `OrdenResponse.atascada` existe en la API, pero no en el tipo del frontend (§8).
4. La cifra de unitarias 376/376 es la reportada en esta ronda por el agente principal; el documentador no la reejecutó.
5. El ajuste `maximum-pool-size=4` del perfil de pruebas no estaba documentado antes de esta fase; queda documentado aquí.

---

## Anexo: preparación de SMTP-06A (2026-11-16, sin commit)

Después de la fase A se preparó la prueba manual de Lua y HOLD en la VM, sin ejecutarla, y se cerraron en código dos puntos que no dependían de la VM.

- **Carga verificada.** El adaptador confirma una política solo si el registro de Rspamd prueba la carga exacta (D-GW-10). Pruebas Python en Windows: 41 OK y 3 omitidas (`CerrojoTest` y dos de `DosProcesosTest`, que necesitan `fcntl` y `fork`). Cifra del agente principal.
- **Lua.** Validación al cargar, `pcall` por política y línea de carga. Prueba de escritorio `gateway/rspamd/test_incidesec_politicas.lua`: **NO EJECUTADA** (no hay intérprete Lua).
- **Backend (solo pruebas).** `OrdenesCorreoIT` pasa de 6 a 8 pruebas (guardas con 0 filas, estrés de bloqueos, actor y 404 de otra organización). `OrdenesCorreoBarridoProgramadoIT` 1/1: el planificador de Spring ejecuta el barrido dentro de un contexto de prueba. Cifras de la suite completa: pendientes (no inventadas).
- **Procedimientos.** `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (v2) y `docs/pruebas/2026-11-16/PROCEDIMIENTO_PRUEBAS_LINUX_ADAPTADOR.md`. Ninguno ejecutado.
- **Riesgos y decisiones.** `docs/estado/HANDOFF_OPUS.md` tareas 2 y 7; `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` §17.
- **NO EJECUTADO / NO VALIDADO:** prueba Lua, cerrojo y `DosProcesosTest` en Linux, la VM, Rspamd, Postfix, `quarantine` como HOLD, reinicio frente a recarga.
