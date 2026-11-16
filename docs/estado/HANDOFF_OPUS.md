# HANDOFF PARA OPUS: tareas de mayor complejidad

Fecha: 2026-11-16. Rama `feat/gateway-smtp-control`. Estado del código: commits locales `fa96036`, `29a5a40`, `3138f62` y `0123aa3` (sin push; los hace el agente principal). Este documento solo recoge decisiones y verificaciones que requieren criterio de mayor complejidad. Lo que ya está resuelto no se repite (ver `docs/estado/ESTADO_ACTUAL.md` §0.S7).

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

**Archivo.** `gateway/rspamd/incidesec_politicas.lua`. La cabecera lista cuatro puntos NO DOCUMENTADOS que hay que comprobar en la VM:
1. carga automática de `/etc/rspamd/lua.local.d/`;
2. que `task:set_pre_result("quarantine", nil, "incidesec")` fije la acción desde un postfiltro;
3. que `quarantine` llegue a Postfix como HOLD (`milter-hold` y `postqueue -j` con `queue_name` `hold`);
4. la forma de `get_from("smtp")`.

**Contexto.** La retención por orden (`postsuper -h`, H-13) es un camino distinto y no depende de este Lua. Solo la acción automática de una política RETENER depende de él.

**Preguntas.**
1. Si el punto 2 o el 3 falla, ¿se retira la acción RETENER automática de las políticas, se cambia el hook, o se acepta que la política solo registre el hallazgo y la retención quede manual?
2. ¿Cómo se registra en `docs/estado/` el resultado real de la VM sin afirmar VALIDADO antes de tiempo?

**Criterio de cierre.** Resultado real de la VM (comando, salida y fecha) y decisión registrada en `DECISIONES_TECNICAS.md` con id nuevo.

**Estado.** NO EJECUTADO. No hay Rspamd ni Postfix en el equipo de desarrollo.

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

## Notas para quien retome

- Ninguna de estas tareas requiere modificar el código de este hito.
- No escribir claves, contraseñas ni tokens en los informes.
- Los plazos (SOLICITADA 24 h, APROBADA sin tomar 60 min, atascada 30 min para alerta; D-GW-08 y D-GW-09) tienen aprobación PROVISIONAL del usuario; falta la confirmación formal. Son configurables por propiedad.
- Resuelto (verificado leyendo el código, no ejecutando el barrido): `OrdenesCorreoProgramado` no se ejecuta en las pruebas de integración. `@EnableScheduling` solo se activa con `Planificador` (`incidesec.planificador.habilitado`, falso en `application-test.properties`) o con `LimpiezaSesionesJob` (`incidesec.sesion.limpieza-activa=true`, no definido en el perfil de pruebas). Las pruebas llaman a `barrer()` directamente. Sigue NO OBSERVADO en un servidor real.
