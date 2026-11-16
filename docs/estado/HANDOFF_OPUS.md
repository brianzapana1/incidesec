# HANDOFF PARA OPUS: tareas de mayor complejidad

Fecha: 2026-11-16. Rama `feat/gateway-smtp-control`. Estado del código: cambios de expiración y cancelación de órdenes sin commit al redactar. Este documento solo recoge decisiones y verificaciones que requieren criterio de mayor complejidad. Lo que ya está resuelto no se repite (ver `docs/estado/ESTADO_ACTUAL.md` §0.S7).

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
- `OrdenCorreoRepositorio.expirar` (líneas 134 a 149) solo vence SOLICITADA (24 h) y APROBADA sin tomar (60 min). Una EN_PROCESO nunca expira.
- Prueba: una EN_PROCESO con `tomada_at` de hace 25 h sigue EN_PROCESO; su resultado EJECUTADA se acepta (200); cancelarla da 409 `ORDEN_NO_CANCELABLE`.
- Sin salida automática: si la credencial que la tomó queda revocada, la orden queda atascada y ningún proceso la cierra.
- El adaptador deja el resultado real en `ordenes-resueltas.json` (función `ejecutar_ordenes` en `gateway/adaptador/incidesec_adaptador.py`, línea 533). Nunca se poda.
- Riesgo: la base puede decir EN_PROCESO para siempre aunque Postfix haya liberado o retenido el mensaje, y la orden bloquea el mismo tipo para ese correo (índice `ux_ordenes_correo_abierta`).

**Preguntas.**
1. ¿Basta documentar el límite, o hace falta un mecanismo que cierre una EN_PROCESO atascada (por ejemplo, un rol que la reasigne o la cierre con nota de auditoría, o una reconciliación con `postqueue -j`)?
2. Si se añade un cierre manual, ¿cómo evita que un resultado EJECUTADA tardío del gateway choque con ese cierre? Cambiar el esquema (por ejemplo, un estado nuevo) exige aprobación del usuario.
3. ¿Hace falta un procedimiento manual para leer `ordenes-resueltas.json` en la VM?

**Criterio de cierre.** Decisión registrada, y pruebas que la cubran (con el adaptador sintético y con `OrdenesCorreoIT`).

**Estado.** NO INICIADA. Límite conocido y documentado en `ESTADO_ACTUAL.md` §0.S7 y en `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16.

## Tarea 4. Auditoría multi-instancia

**Objetivo.** Verificar que el backend y el gateway son correctos si hay más de una instancia o más de un gateway activo a la vez.

**Puntos a revisar.**
- `OrdenCorreoRepositorio.expirar` (`UPDATE … RETURNING` con filtro de estado en el WHERE) y `OrdenCorreoRepositorio.tomar` (`SELECT … FOR UPDATE` con filtro de estado) compiten por la misma fila. Confirmar que PostgreSQL reevalúa el WHERE tras el bloqueo en ambos casos (READ COMMITTED) y que nadie entrega una APROBADA ya expirada.
- `OrdenCorreoService.cancelar` bloquea la orden con `FOR UPDATE` antes de cancelar; confirmar que una cancelación concurrente con `pendientes` no deja una orden EN_PROCESO cancelada.
- Dos gateways con la misma clave ORDENES: ALTO-2 está MITIGADO por una clave vigente por función (D-GW-07), pero no es VALIDADO. Confirmar si basta.
- `ordenes-resueltas.json` es local a cada máquina; si dos adaptadores tiran la misma fuente, cada uno tendría su registro. POR VERIFICAR si el diseño lo permite.

Sin probar hasta hoy: concurrencia (esta tarea) y cancelar una orden desde otra organización (debe dar 404).

**Preguntas.** ¿Se prevé más de una instancia del backend en la demostración o en producción? Si no, ¿se documenta como límite y no se prueba?

**Criterio de cierre.** Análisis escrito; si hay riesgo, prueba de concurrencia con dos conexiones a `Incidesec_test` (nunca `incidesec_dev`).

**Estado.** NO INICIADA. No hay pruebas de concurrencia de este hito.

## Tarea 5. Hallazgos abiertos de la auditoría del hito

**Origen.** `auditor-incidesec` en modo solo lectura, 9 hallazgos del hito H-13 (2026-11-16). Corregidos 1, 2, 3 y 5 (con pruebas nuevas en `OrdenesCorreoIT`). Abiertos:

- **4.** Los `UPDATE` de cancelar y de expirar no tienen guarda de estado en la sentencia ni comprueban el número de filas.
- **6.** La expiración se revierte si la transacción falla con 409 (la respuesta de la misma petición). Los listados (`GET /api/correo/ordenes`, `GET /api/correo/retenidos`) muestran el estado vencido hasta la siguiente escritura sobre la señal.
- **7.** La auditoría `CORREO_ORDEN_EXPIRADA` se registra con actor nulo aunque la dispare la petición de un usuario (solicitar, retener, decidir).
- **8.** `cancelar` no expira las órdenes vencidas antes de validar su estado.
- **9.** Orden de bloqueo no determinista entre `expirar` (varias filas) y `tomar`: riesgo teórico de deadlock (SQLSTATE 40P01).

**Preguntas.** ¿Qué se corrige antes de la demostración y qué se documenta? Para 6 y 7, ¿la auditoría debe registrar el actor real de la petición?

**Criterio de cierre.** Cada hallazgo corregido con prueba, o aceptado por escrito con su motivo.

**Estado.** NO INICIADA. Concurrencia y cancelación desde otra organización: sin probar.

## Notas para quien retome

- Ninguna de estas tareas requiere modificar el código de este hito.
- No escribir claves, contraseñas ni tokens en los informes.
- Los plazos (SOLICITADA 24 h y APROBADA sin tomar 60 min; D-GW-08) siguen pendientes de confirmación del usuario.
