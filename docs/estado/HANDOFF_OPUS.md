# HANDOFF PARA OPUS: tareas de mayor complejidad

Fecha: 2026-11-16. Rama `feat/gateway-smtp-control`. Estado del código: commits locales `fa96036`, `29a5a40`, `3138f62`, `0123aa3` y `f115bd7` (sin push), más los cambios de SMTP-06A sin commit (`docs/estado/ESTADO_ACTUAL.md` §0.S9). Este documento solo recoge decisiones y verificaciones que requieren criterio de mayor complejidad. Lo que ya está resuelto no se repite (ver `docs/estado/ESTADO_ACTUAL.md` §0.S7).

## Tarea 1. Validación conceptual de la matriz 5x5 y de las normas

**Objetivo.** Comprobar que la matriz de riesgo 5x5 y las normas citadas son coherentes con los requisitos académicos. Hoy no hay validación independiente de esa parte.

**Archivos a revisar.**
- `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md` (contiene la referencia a la matriz 5x5).
- `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` (solo lectura: no se modifica sin confirmación del usuario).
- `docs/academico/MATRIZ_TRAZABILIDAD.md` (pendiente de actualización por este hito; ver el informe especial).

**Preguntas.**
1. ¿La escala de probabilidad e impacto y la matriz 5x5 son coherentes entre el código del módulo de riesgos y la guía?
2. ¿Las normas citadas corresponden a lo que el requisito académico pide, o hay una norma que debe retirarse o matizarse?

**Criterio de cierre.** Un informe con cada discrepancia registrada (sin ocultarla) y una recomendación por cada una, sin cambiar la referencia académica.

**Estado.** NO INICIADA (fase F del encargo). El encargo no indica el archivo exacto de la matriz; la ruta anterior es una búsqueda, POR VERIFICAR.

## Tarea 2. Decisión sobre Lua `quarantine` si falla en la VM

**Objetivo.** Decidir qué hacer si la retención automática de políticas no funciona en Rspamd 4.3.0 de la VM.

**Archivos.** `gateway/rspamd/incidesec_politicas.lua` (validación al cargar, `pcall` por política, línea de carga); `gateway/rspamd/test_incidesec_politicas.lua` (prueba de escritorio, **NO EJECUTADA**); `gateway/adaptador/incidesec_adaptador.py` (`comprobar_carga`, `cargadas_segun_registro`, `sincronizar`); procedimiento `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (v2, SMTP-06A) y su explicación `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md`.

**Estado de los puntos NO DOCUMENTADOS (2026-11-16, tras consultar la documentación oficial):**
1. Carga automática de `/etc/rspamd/lua.local.d/`: NO CONFIRMADO. La documentación solo lo muestra como ruta de ejemplo. Alternativa documentada en el procedimiento: `dofile` en `rspamd.local.lua`.
2. `set_pre_result` desde un postfiltro: la documentación lo describe «para prefiltros» y no lo prohíbe; el plugin oficial `force_actions.lua` lo usa desde símbolos postfilter con la forma de tabla. NO CONFIRMADO en Rspamd 4.3.0 (el cuerpo en C no se pudo leer).
3. `quarantine` como HOLD en Postfix: NO CONFIRMADO. La documentación dice «depending on the MTA, it can be done via HOLD».
4. `get_from("smtp")`: la referencia dice tabla única; los ejemplos indexan `[1]`. El módulo acepta las dos formas.

**Contexto.** La retención por orden (`postsuper -h`, H-13) es un camino distinto y no depende de este Lua. Solo la acción automática de una política RETENER depende de él.

**Preguntas.**
1. Si el punto 2 o el 3 falla en la VM, ¿se retira la acción RETENER automática de las políticas, se cambia el hook, o se acepta que la política solo registre el hallazgo y la retención quede manual?
2. Reinicio o recarga: si `systemctl reload rspamd` no vuelve a ejecutar el módulo Lua, ¿el adaptador usa `restart` (y entonces hace falta una regla de sudoers para `restart`) o se mantiene `reload` con la comprobación de carga que falla hasta resolverlo? Hoy el adaptador ejecuta `reload` y no puede saber cuál es el comportamiento real hasta SMTP-06A.
3. ¿Cómo se registra en `docs/estado/` el resultado real de la VM sin afirmar VALIDADO antes de tiempo?

**Criterio de cierre.** Resultado real de la VM (comando, salida y fecha, según `PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` §13) y decisión registrada en `DECISIONES_TECNICAS.md` (D-GW-10 o siguiente).

**Estado.** NO EJECUTADO. No hay Rspamd, Postfix ni intérprete Lua en el equipo de desarrollo. La prueba de escritorio del Lua está escrita y NO EJECUTADA. La prueba manual de la VM no se ha hecho. Preparación completa: SMTP-06A.

### Actualización SMTP-06A (2026-11-16): el HOLD funcionó

`quarantine` llegó a Postfix como HOLD real (`8CB93406F8`) una vez registrada la acción en Rspamd; el fallo anterior (`EE6694054B`) fue acción no registrada, no una limitación de Milter/Postfix. La alternativa de retención por `header_checks` NO hace falta. Quedan para decisión: (1) opción A o B de `docs/pruebas/2026-11-16/INFORME_SMTP06A_HOLD_REAL.md` §5 (fallo en caliente de RETENER: seguir o diferir); (2) cómo trasladar la opción `ACCION_SOLICITADA`/`FALLO_APLICAR` del símbolo al backend sin tablas nuevas; (3) `reload` frente a `restart` para `ORDENES_APLICAR`; (4) el Lua en Azure era anterior al del repositorio.

## Tarea 3. EN_PROCESO atascada (credencial revocada o confirmación que no llega)

**Objetivo.** Decidir si hace falta una salida para una EN_PROCESO que nunca se cierra (por ejemplo, la credencial que la tomó queda revocada, o el resultado no llega) y, en su caso, cuál.

**Comportamiento actual (verificado en código).**
- `OrdenCorreoRepositorio.expirar` solo vence SOLICITADA (24 h) y APROBADA sin tomar (60 min). Una EN_PROCESO nunca expira.
- Prueba: una EN_PROCESO con `tomada_at` de hace 25 h sigue EN_PROCESO; su resultado EJECUTADA se acepta (200); cancelarla da 409 `ORDEN_NO_CANCELABLE`.
- Desde `29a5a40`: `OrdenesCorreoProgramado` alerta cada EN_PROCESO sin confirmar a los 30 min (`CORREO_ORDEN_ATASCADA`, una sola vez), y `POST /api/correo/ordenes/{id}/reconciliar` la cierra a mano con EJECUTADA o FALLIDA (`RECONCILIADA_MANUAL`, auditoría con actor). No ejecuta nada en Postfix. Probado en `OrdenesCorreoIT` (barrido y reconciliación).
- Causa real de las atascadas: una fuente admite una sola credencial vigente por ámbito (D-GW-07); una orden la tomó una credencial que después se rota o revoca.
- El adaptador deja el resultado real en `ordenes-resueltas.json` (función `ejecutar_ordenes` en `gateway/adaptador/incidesec_adaptador.py`, línea 533). Nunca se poda.
- Riesgo residual: la base dice EN_PROCESO hasta que una persona reconcilia, aunque Postfix pudiera haber liberado o retenido el mensaje. Mientras tanto el mismo tipo queda bloqueado para ese correo (índice `ux_ordenes_correo_abierta`).

**Preguntas.**
1. ¿Es suficiente la reconciliación manual con alerta, o hace falta una vía para reabrir o reasignar la orden con nota de auditoría?
2. Un EJECUTADA tardío del gateway tras una reconciliación da 409 `ORDEN_CERRADA`. ¿Es aceptable para la auditoría, o debe registrarse como hecho observado sin cambiar el estado? Cambiar el esquema (por ejemplo, un estado nuevo) exige aprobación del usuario.
3. ¿Hace falta un procedimiento manual para leer `ordenes-resueltas.json` en la VM?

**Criterio de cierre.** Decisión registrada, y pruebas que la cubran (con el adaptador sintético y con `OrdenesCorreoIT`).

**Estado.** PARCIAL. Alerta, reconciliación por API y pruebas: PROBADO en backend (`OrdenesCorreoIT` 6/6, integración 429/429). Pendiente: decisiones 1 y 2 y la interfaz (tarea 6). NO VALIDADO en Ubuntu.

## Tarea 4. Auditoría multi-instancia

**Objetivo.** Verificar que el backend y el gateway son correctos si hay más de una instancia o más de un gateway activo a la vez.

**Puntos a revisar.**
- `OrdenCorreoRepositorio.expirar` (`UPDATE … RETURNING` con filtro de estado en el WHERE) y `OrdenCorreoRepositorio.tomar` (`SELECT … FOR UPDATE` con filtro de estado) compiten por la misma fila. Confirmar que PostgreSQL reevalúa el WHERE tras el bloqueo en ambos casos (READ COMMITTED) y que nadie entrega una APROBADA ya expirada.
- `OrdenCorreoService.cancelar` bloquea la orden con `FOR UPDATE` antes de cancelar; confirmar que una cancelación concurrente con `pendientes` no deja una orden EN_PROCESO cancelada.
- Dos gateways con la misma clave ORDENES: ALTO-2 está MITIGADO por una clave vigente por función (D-GW-07), pero no es VALIDADO. Confirmar si basta.
- `ordenes-resueltas.json` es local a cada máquina; si dos adaptadores tiran la misma fuente, cada uno tendría su registro. POR VERIFICAR si el diseño lo permite.

Probado (fase A): concurrencia de aprobar, cancelar, sondear y resultar (`OrdenesCorreoIT.concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway`). NO probado: zonas horarias distintas; cancelar o reconciliar desde otra organización (404); la guarda de 0 filas forzada. Una fuente admite una sola credencial vigente por ámbito (D-GW-07), así que dos gateways simultáneos con la misma función no son el escenario habitual.

**Preguntas.** ¿Se prevé más de una instancia del backend en la demostración o en producción? Si no, ¿se documenta como límite y no se prueba?

**Criterio de cierre.** Análisis escrito; si hay riesgo, prueba de concurrencia con dos conexiones a `Incidesec_test` (nunca `incidesec_dev`).

**Estado.** PARCIAL. Concurrencia de la API probada en `Incidesec_test`; análisis entre instancias del backend pendiente. Por diseño, el barrido usa `SKIP LOCKED` y las guardas comprueban el número de filas.

## Tarea 5. Hallazgos abiertos de la auditoría del hito

**Origen.** `auditor-incidesec` en modo solo lectura, 9 hallazgos del hito H-13 (2026-11-16). Corregidos 1, 2, 3 y 5 en `fa96036`. Estado definitivo tras `29a5a40` (tabla completa en `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md` §2):

- **4.** CORREGIDO en `29a5a40`: guardas de estado en las sentencias y comprobación `!= 1` en el servicio. Sin prueba que fuerce 0 filas.
- **6.** MITIGADO: el barrido de 60 s expira de forma independiente. El camino en línea sigue revirtiéndose si la petición acaba en 409. El barrido programado NO se ha observado en ejecución real.
- **7.** CORREGIDO para las expiraciones disparadas por una petición de usuario (actor registrado). Actor nulo por diseño en el barrido y el sondeo. Sin prueba específica del actor en el camino de usuario.
- **8.** ACEPTADO sin cambio: `cancelar` no expira antes de validar; el resultado es CANCELADA con código `CANCELADA`, no `EXPIRADA`. Casi inalcanzable con el barrido.
- **9.** MITIGADO con `SKIP LOCKED` en `expirar`. No se analizó a fondo el orden de bloqueos entre `tomar` y `decidir`, no se reprodujo y no tiene prueba específica.

**Preguntas.** ¿Se acepta el hallazgo 8 como límite documentado? ¿Qué análisis o prueba pide el 9 (orden de bloqueos entre `tomar` y `decidir`)? ¿Debe el barrido observarse en un servidor real antes de la demostración (hallazgo 6)?

**Criterio de cierre.** Cada hallazgo abierto con prueba, o aceptado por escrito con su motivo.

**Estado.** PARCIAL. 4, 7 corregidos; 6 y 9 mitigados; 8 aceptado. Sin probar: zonas horarias y cancelación o reconciliación desde otra organización.

## Tarea 6. Cómo exponer la reconciliación en la interfaz

**Objetivo.** Decidir cómo una persona reconcilia una EN_PROCESO atascada desde la interfaz, y cómo se ve la marca de atascada.

**Estado actual.** La API existe (`POST /api/correo/ordenes/{id}/reconciliar`, `CORREO_LIBERAR_APROBAR`, cuerpo `{resultado, motivo}`). `OrdenResponse.atascada` existe, pero `frontend/src/features/correo/types.ts` no lo tiene. `RetenidosPage` no muestra atascadas ni reconcilia.

**Preguntas.**
1. ¿Reconciliar desde `/correo/retenidos` con un diálogo de resultado (EJECUTADA o FALLIDA) y motivo, o solo desde la vista de detalle de la señal?
2. ¿Qué texto debe ver el usuario para explicar que EJECUTADA no significa entregado y que reconciliar no ejecuta nada en Postfix?

**Criterio de cierre.** Decisión registrada y, si procede, prueba de la interfaz. Los textos van a `src/i18n/locales` (es base, en tipado).

**Estado.** NO INICIADA (decisión pendiente).

## Tarea 7. Riesgos residuales del gateway (preparación SMTP-06A, 2026-11-16)

Ninguno de estos riesgos se ha corregido. Cada uno necesita una decisión de diseño o una prueba en la VM.

**(a) ENTREGAR anula decisiones de Rspamd.** ENTREGAR se aplica como `set_pre_result` con `no action` (`gateway/rspamd/incidesec_politicas.lua`, línea 31 y 165), y puede anular decisiones restrictivas de Rspamd. El backend exige DMARC PASS solo cuando la condición incluye `remitentes` (`PoliticaCorreoValidador.coherente`, `backend/src/main/java/com/incidesec/backend/integraciones/servicio/PoliticaCorreoValidador.java`). Una política ENTREGAR solo con `dominiosDestino` o `simbolos` puede dejar pasar todo el correo de un dominio. **Decisión de diseño pendiente; no se ha cambiado.**

**(b) La acción es por mensaje, no por destinatario.** Con varios destinatarios, si uno coincide, la acción se aplica al mensaje completo: RETENER retiene el mensaje entero y ENTREGAR lo entrega entero (`callback` de `register_symbol`, `gateway/rspamd/incidesec_politicas.lua` líneas 148 a 169). El aislamiento entre organizaciones se mantiene con **un gateway por fuente**; no se admiten dominios de varias organizaciones en un mismo gateway (D-GW-07: una clave vigente por función y fuente).

**(c) Fallo abierto por política.** Si la evaluación de una política lanza error, `pcall` lo captura, se registra con `errx` (`gateway/rspamd/incidesec_politicas.lua` líneas 156 a 158) y el correo sigue su curso normal sin esa política. Es una decisión consciente, pero deja el correo sin inspección por esa política.

**(d) Reinicio frente a recarga, sin resolver.** El adaptador ejecuta `sudo -n systemctl reload rspamd` (`ORDENES_APLICAR`, `gateway/adaptador/incidesec_adaptador.py` línea 387). Si la recarga no vuelve a ejecutar el módulo Lua, `comprobar_carga` lo detecta (`CARGA_DISTINTA`) y el adaptador no confirma. Para resolverlo hace falta saber el comportamiento real en la VM (SMTP-06A, `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` §6.4 y §7.2) y, si hace falta `restart`, una regla de sudoers acorde.

**(e) La verificación exige leer el registro de Rspamd.** `cargadas_segun_registro` (`gateway/adaptador/incidesec_adaptador.py` línea 418) lee `/var/log/rspamd/rspamd.log`. El usuario del adaptador debe tener permiso de lectura (en Ubuntu, normalmente el grupo `adm`; [VERIFICAR] en la VM). Sin esa lectura, la política queda FALLIDO (`CARGA_NO_VERIFICABLE`). Guía: `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` sección 1.

**(f) Orden de bloqueos tomar frente a decidir, sin análisis formal.** `OrdenCorreoRepositorio.tomar` (línea 115) y `decidir` (línea 103) bloquean filas en órdenes distintas de la misma organización. El estrés de 12 iteraciones con 4 tareas concurrentes (`OrdenesCorreoIT.estresDeBloqueosTomarExpirarCancelarYAprobarNoDanErrores`) no es una prueba formal de ausencia de interbloqueo. **Análisis pendiente de Opus.**

**(g) Concurrencia entre instancias del backend.** Probada solo dentro de una base y con hilos de prueba. No hay prueba con dos procesos de backend. Ver tarea 4.

**(h) Zonas horarias distintas.** No probadas. Razonado: columnas `timestamptz`, `now()` en la base e `Instant` en Java. Ver tarea 4.

**(i) Barrido programado no observado en un servidor real.** `OrdenesCorreoBarridoProgramadoIT` (`backend/src/test/java/com/incidesec/backend/integraciones/OrdenesCorreoBarridoProgramadoIT.java`) ejecuta el planificador de Spring dentro de un contexto de prueba, no un servidor en marcha. Ver `OrdenesCorreoProgramado` (`backend/src/main/java/com/incidesec/backend/integraciones/servicio/OrdenesCorreoProgramado.java`).

## Notas para quien retome

- Ninguna de estas tareas requiere modificar el código de este hito.
- No escribir claves, contraseñas ni tokens en los informes.
- Los plazos (SOLICITADA 24 h, APROBADA sin tomar 60 min, atascada 30 min para alerta; D-GW-08 y D-GW-09) tienen aprobación PROVISIONAL del usuario; falta la confirmación formal. Son configurables por propiedad.
- Resuelto (verificado leyendo el código, no ejecutando el barrido): `OrdenesCorreoProgramado` no se ejecuta en las pruebas de integración. `@EnableScheduling` solo se activa con `Planificador` (`incidesec.planificador.habilitado`, falso en `application-test.properties`) o con `LimpiezaSesionesJob` (`incidesec.sesion.limpieza-activa=true`, no definido en el perfil de pruebas). Las pruebas llaman a `barrer()` directamente. Sigue NO OBSERVADO en un servidor real.
