# 06_RIESGOS — Hallazgos de arquitectura y seguridad

> **Sin corregir:** esta tarea no modifica código. Cada hallazgo se verificó contra el código de `main` en `356406a` el 2026-11-25.
>
> Escala de severidad, la misma que `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`:
> - **Alta:** riesgo de seguridad o de pérdida de datos explotable;
> - **Media:** riesgo real acotado, o deuda que bloquea la evolución;
> - **Baja:** mejora o coherencia;
> - **Información:** observación sin riesgo.
>
> **Verificación:** CONFIRMADO (visto en el código) o PLAUSIBLE (deducido sin ejecución).

**No se encontró ningún hallazgo de severidad Alta ni Media.** Los controles de aislamiento (organización de la sesión, `404` uniforme, FK compuestas), de autorización (`@PreAuthorize` en los 6 endpoints), de integridad (FK de cinco columnas a la celda, `CHECK`, trigger del historial), de concurrencia (`FOR UPDATE` y `clock_timestamp()`) y de auditoría atómica están presentes y tienen pruebas (salvo la concurrencia, H-RIE-13).

**Estado operativo (no es un hallazgo de código):** el modelo 5×5 **no está cargado** (R01–R06 preparados y no ejecutados) y la propuesta de umbrales **no está aprobada** (`docs/academico/PROPUESTA_MODELO_RIESGO.md` línea 3; `docs/estado/ESTADO_ACTUAL.md` líneas 1060, 1085 y 1282). En el laboratorio, el módulo responde `409 MODELO_NO_CONFIGURADO`. Por eso el módulo está IMPLEMENTADO y PROBADO (automatizado, con *fixture*), **no VALIDADO**.

| Id | Severidad | Verificación | Hallazgo |
|---|---|---|---|
| H-RIE-01 | Baja (aislamiento frágil) | CONFIRMADO | `RiesgoRepositorio.celdas(modeloId)` y `celda` no filtran por organización; la tabla no tiene esa columna |
| H-RIE-02 | Baja (acoplamiento) | CONFIRMADO | El módulo `ia` lee `evaluaciones_riesgo` con SQL propio en 3 lugares |
| H-RIE-03 (= H-04) | Baja (capas) | CONFIRMADO, **vigente** | El repositorio construye DTO de `web.dto` |
| H-RIE-04 | Baja (coherencia de reglas) | CONFIRMADO | `evaluar` comprueba solo la celda pedida; `matriz` exige 25 |
| H-RIE-05 | Baja (consistencia) | CONFIRMADO | Desempate de la evaluación vigente: `e.id` ascendente en riesgos, `id DESC` en `ia` |
| H-RIE-06 | Baja (autorización) | CONFIRMADO | `vigente` e `historial` no exigen `INCIDENTES_LEER`; `evaluar` solo `RIESGOS_EVALUAR` |
| H-RIE-07 | Información | CONFIRMADO | `configuracion_organizacion.modelo_riesgo_predeterminado_id` sin uso en Java |
| H-RIE-08 | Información | CONFIRMADO | El filtro `nivel` distingue mayúsculas (`alto` → `400`) |
| H-RIE-09 | Baja (integridad histórica) | PLAUSIBLE | Un modelo ya usado puede editarse en parte por SQL; `TRUNCATE` sin proteger |
| H-RIE-10 | Información (reglas de negocio) | CONFIRMADO / POR_VERIFICAR | `evaluar` no mira el estado del incidente, no crea acción de seguimiento ni notificación |
| H-RIE-11 | Información (scripts) | CONFIRMADO | R04 no exige las variables de forma explícita; R01–R06 no probados contra PostgreSQL |
| H-RIE-12 | Información (mantenibilidad) | CONFIRMADO | La lista de niveles está copiada en varios lugares |
| H-RIE-13 | Información (pruebas) | CONFIRMADO | Sin prueba de concurrencia ni de CSRF del `POST`; sin prueba de una celda existente de un modelo incompleto |

## H-RIE-01. `celdas` sin filtro de organización

- **Evidencia:** `RiesgoRepositorio.java` líneas 64–69: `WHERE modelo_id = ?`; V1 líneas 268–280: `matriz_riesgo_celdas` no tiene `organizacion_id` y su FK es simple (`REFERENCES modelos_riesgo(id)`). El Javadoc de la clase (línea 20) dice «Toda consulta lleva organizacion_id».
- **Por qué hoy es seguro:** los dos llamadores (`RiesgoService.celdasCompletas`, línea 121, y `evaluar` vía `celda`, línea 72) reciben el `modeloId` de `modeloVigenteDe(org)`, que filtra por la organización de la sesión. Ningún endpoint recibe un `modeloId`.
- **Riesgo:** un cambio futuro (por ejemplo, `GET /modelos/{id}/celdas`) que pase un id del cliente leería celdas de otra organización. El Javadoc induce a pensar lo contrario.
- **Recomendación:** `JOIN modelos_riesgo m ON m.id = c.modelo_id AND m.organizacion_id = ?` y firma `celdas(UUID org, UUID modeloId)`; o corregir el Javadoc. Sin cambios en esta tarea.

## H-RIE-02. Lecturas de `evaluaciones_riesgo` fuera del módulo

- **Evidencia:** `ia/repositorio/ChatRepositorio.java` líneas 133–134 (subconsulta del nivel en `BREVE`) y 258–264 (`riesgo`); `ia/repositorio/IaRepositorio.java` líneas 93–97 (`riesgoVigente`).
- **Consecuencia:** la definición de «evaluación vigente» está escrita **cuatro** veces (riesgos y tres en `ia`), con un desempate distinto (H-RIE-05). Un cambio en la tabla obliga a revisar `ia`.
- **Recomendación:** que `ia` use un método de lectura de `riesgos` o una vista SQL común. Sin cambios.

## H-RIE-03. El repositorio devuelve DTO web (reverificación de H-04)

- **Evidencia (2026-11-25):** `RiesgoRepositorio.java` líneas 14–16 importan `RiesgoDtos.CeldaResponse`, `EvaluacionResponse` e `IncidenteRiesgoResumen`. Coincide con `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` H-04 (misma tabla de líneas). Ningún otro módulo usa estos DTO (a diferencia de `agentes`).
- **Recomendación:** la de H-04 (records propios del repositorio y mapeo en el servicio). Sin cambios.

## H-RIE-04. Reglas distintas de completitud del modelo

- **Evidencia:** `RiesgoService.matriz` → `celdasCompletas` exige `celdas.size() == 25` (líneas 120–124); `evaluar` solo busca la celda `(p, i)` (línea 72).
- **Consecuencia:** con un modelo vigente de 24 celdas, `GET /matriz` responde `409 MODELO_INCOMPLETO` y la pantalla muestra un error, pero se pueden registrar evaluaciones en las 24 celdas existentes. `RiesgosIT.modeloIncompletoSeRechazaEnMatrizYEvaluacion` solo prueba la celda ausente.
- **Mitigación:** R01 y R02 exigen 25 celdas antes de cargar y activar; el caso requiere un modelo cargado fuera del procedimiento.
- **Recomendación:** llamar a `celdasCompletas(m)` en `evaluar` y buscar la celda en esa lista (una consulta, misma regla). Sin cambios.

## H-RIE-05. Desempate de la evaluación vigente

- **Evidencia:** `RiesgoRepositorio` `vigenteDe` (línea 105), `historial` (110) y `POR_NIVEL` (122): `ORDER BY e.evaluada_at DESC, e.id`; `ChatRepositorio` (134 y 262) e `IaRepositorio` (96): `… DESC, id DESC`.
- **Consecuencia:** solo con dos evaluaciones del mismo incidente y **el mismo** `evaluada_at`, la pantalla de riesgos y el asistente elegirían filas distintas. En el flujo de la API no ocurre (bloqueo de fila + `clock_timestamp()`); sí con inserciones por SQL directo. Además, con UUID aleatorios, ningún desempate por `id` refleja el orden real.
- **Recomendación:** unificar el desempate (y, si se quiere un orden real, añadir una columna secuencial en una migración aprobada). Sin cambios.

## H-RIE-06. Asimetría de permisos

- **Evidencia:** `RiesgoController` líneas 68 y 74 (`vigente`, `historial`): solo `PERM_RIESGOS_LEER`; línea 61 (`evaluar`): solo `PERM_RIESGOS_EVALUAR`; línea 52 (`porNivel`): `RIESGOS_LEER` **y** `INCIDENTES_LEER` (D35).
- **Consecuencia:** un usuario con `RIESGOS_LEER` y sin `INCIDENTES_LEER` puede leer la justificación, el nivel y el evaluador de las evaluaciones de un incidente **de su organización** si conoce su UUID; uno con solo `RIESGOS_EVALUAR` puede evaluar. No obtiene el título ni el estado. En la interfaz, el panel exige `RIESGOS_LEER` y está dentro del detalle del incidente (que exige `INCIDENTES_LEER`), así que la combinación solo es alcanzable por la API.
- **Recomendación:** decidir si `vigente`, `historial` y `evaluar` deben exigir `INCIDENTES_LEER` (coherencia con D35) y si `evaluar` debe exigir `RIESGOS_LEER`. Es una decisión de permisos, no un defecto evidente. Sin cambios.

## H-RIE-07. `modelo_riesgo_predeterminado_id` sin uso

- **Evidencia:** V1 líneas 968 y 983–984; `grep -rn "modelo_riesgo_predeterminado\|modeloRiesgoPredeterminado" backend/src frontend/src` solo encuentra el SQL de V1 y el comentario de `ConfiguracionOrganizacion.java` línea 15 («NO se mapean»). La única lectura es `backend/sql/riesgos/R04_retirar_modelo_no_usado.sql` línea 29.
- **Consecuencia:** dos conceptos para «el modelo de la organización»: el **vigente** (el que usa el código) y el **predeterminado** (columna sin efecto). Coincide con `../02_ORGANIZACIONES/01_INVENTARIO_Y_RESPONSABILIDADES.md` (fila de la columna).
- **Recomendación:** documentar que no tiene efecto o retirarla en una migración aprobada. Sin cambios.

## H-RIE-08. Filtro `nivel` sensible a mayúsculas

- **Evidencia:** `RiesgoService.porNivel` línea 100: `NIVELES.contains(nivel)` con `Set.of("BAJO", …)`; `RiesgosIT.cuerposYParametrosMalformadosDan400` línea 153 exige `400` para `nivel=alto`.
- **Valoración:** contrato **estricto y probado**, no un defecto. El frontend siempre envía mayúsculas (`NIVELES` de `types.ts`). A diferencia de `agentes`, que normaliza con `trim` y mayúsculas, aquí no se normaliza.

## H-RIE-09. Edición parcial de un modelo usado y `TRUNCATE`

- **Evidencia:** V1 no tiene trigger de protección sobre `modelos_riesgo` ni sobre `matriz_riesgo_celdas` (`grep -n "ON modelos_riesgo\|ON matriz_riesgo_celdas"` solo encuentra el índice parcial). La FK de cinco columnas de `evaluaciones_riesgo` usa la acción de actualización por defecto.
- **Deducción (sin ejecutar):** por SQL directo se podrían cambiar la descripción y los criterios de un modelo con evaluaciones, `vigente` y `vigente_desde`, la `prioridad` de cualquier celda y el `nivel` de celdas aún no referenciadas. Cambiar el `nivel` de una celda **referenciada** lo rechazaría la FK. El trigger del historial no cubre `TRUNCATE` (R06, propuesta).
- **Discrepancia documental:** `PROPUESTA_MODELO_RIESGO.md` línea 114 dice «la BD no impide un UPDATE de las celdas de un modelo ya usado»; es cierto para `prioridad` y para las celdas no usadas, no para el `nivel` de las usadas. No se modifica ese documento (fuera del alcance).
- **Recomendación:** trigger que impida modificar modelos y celdas con evaluaciones, y R06, ambos con aprobación. Sin cambios.

## H-RIE-10. Lo que `evaluar` no hace

- **Evidencia:** `RiesgoService.evaluar` (líneas 61–80) no consulta `incidentes.estado`; no inserta en `acciones_seguimiento`; no emite notificaciones (`grep -rn "RIESGO_EVALUADO\|'RIESGO'" backend/src/main` solo encuentra la auditoría y el `CHECK` de tipos de notificación de V1, línea 908). `useEvaluar` invalida `['incidentes','acciones',id]` (comentario «y el seguimiento del incidente»).
- **Consecuencia:** se puede evaluar un incidente `CERRADO` o `FALSO_POSITIVO`; la evaluación no aparece en el seguimiento del incidente (solo en el panel de riesgo y en la auditoría); la invalidación del frontend no tiene efecto visible. `ESTADO_ACTUAL.md` línea 491 registra «avisos de riesgo» como NO implementado.
- **POR_VERIFICAR:** si evaluar incidentes cerrados es aceptable según los requisitos.

## H-RIE-11. Scripts R01–R06

- **Evidencia:** R01 y R02 exigen `-v org_id` (y `version`) con `\if :{?…}`; R04 no. README línea 3: «Los scripts no se probaron contra PostgreSQL».
- **Valoración:** sin las variables, R04 fallaría en la sentencia con `ON_ERROR_STOP` y no borraría nada (deducción). Riesgo bajo; menos claro que en R01 y R02. La sintaxis de los seis no está verificada contra PostgreSQL.

## H-RIE-12. Lista de niveles duplicada

- **Evidencia:** `CHECK` de V1 (línea 279), `RiesgoService.NIVELES` (línea 38), `frontend/src/features/riesgos/types.ts` (líneas 2–3), `NivelBadge.ESTILO` (líneas 5–10), `es.ts` y `en.ts` (`risk.levels`) y el `CASE` de R01.
- **Consecuencia:** añadir un nivel exige tocar seis lugares; el frontend tolera niveles desconocidos (insignia neutra), el backend no los aceptaría en el filtro.

## H-RIE-13. Huecos de prueba

- Sin prueba de concurrencia de `evaluar` (bloqueo de fila) ni de los listados `REPEATABLE_READ` (D40 lo declara).
- Las IT usan Bearer de laboratorio: el `403` por CSRF del `POST` con cookie no se prueba en este módulo.
- Sin prueba de evaluar una celda existente de un modelo incompleto (H-RIE-04) ni de `vigente`/`historial` con solo `RIESGOS_LEER` (H-RIE-06).
- Sin medición de cobertura con herramienta.

## Cierre para la defensa

**Explicación oral (~1 minuto).** «No encontramos problemas graves en riesgos. Lo más relevante es de coherencia: la consulta de celdas no filtra por organización porque la tabla no tiene esa columna, y hoy es seguro solo porque el id del modelo siempre sale del modelo vigente de la sesión; la matriz exige 25 celdas pero evaluar solo mira la celda pedida; el asistente de IA define la evaluación vigente con su propio SQL y otro desempate; y la lista por nivel exige permiso de incidentes, pero el historial no. Además, el modelo real no está cargado ni aprobado, así que nada del módulo está validado con datos reales.»

**Preguntas difíciles.**
1. *¿H-RIE-01 es una vulnerabilidad?* No hoy: ningún camino recibe un `modeloId` del cliente. Es una fragilidad ante cambios.
2. *¿Por qué no lo corrigieron?* Esta tarea es documental; las correcciones requieren autorización.
3. *¿Qué hallazgo afecta a la defensa académica?* El estado operativo: sin modelo aprobado ni cargado, no se puede afirmar validación.
4. *¿Se puede alterar el historial?* No por la API ni por `UPDATE`/`DELETE`; sí por `TRUNCATE` o por un superusuario (H-RIE-09).

**Errores conceptuales a evitar.**
- Presentar H-RIE-01 como una fuga real.
- Afirmar que el modelo 5×5 está aprobado o en uso.
- Decir que la auditoría y el seguimiento del incidente son lo mismo.
