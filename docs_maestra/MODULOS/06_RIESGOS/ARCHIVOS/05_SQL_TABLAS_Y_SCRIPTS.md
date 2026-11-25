# 06_RIESGOS — Tablas de V1 y scripts `backend/sql/riesgos/` (R01 a R06)

> Verificado el 2026-11-25 en `main` (`356406a`) leyendo `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` y los 7 archivos de `backend/sql/riesgos/` (último commit de la carpeta: `8cca4cc`, 2026-11-08). **Ningún script se ejecutó en esta tarea.** Según `backend/sql/riesgos/README.md` (línea 3) y `docs/estado/ESTADO_ACTUAL.md` (línea 1282), R01 a R06 están **preparados, no ejecutados y no probados contra PostgreSQL**; la propuesta de criterios y umbrales (`docs/academico/PROPUESTA_MODELO_RIESGO.md`, línea 3) **no está aprobada**.
>
> Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. Qué hay y por qué

- **Dónde viven:** las tres tablas están en la migración consolidada V1 (secciones 13, 14 y 15); los scripts de carga, en `backend/sql/riesgos/`, fuera de `db/migration`, para que **ni la aplicación ni Flyway** (apagado) los ejecuten.
- **Por qué así:** D41 de `docs/estado/DECISIONES_TECNICAS.md`: «La carga del modelo de riesgo se hace con scripts SQL versionados … transaccionales, abortan si `current_database()` no es `Incidesec_test` y se ejecutan a mano, con aprobación. La aplicación no los ejecuta ni siembra modelos.» D34: el módulo no siembra modelos ni matrices.
- **Quién los usa:** el backend lee y escribe las tablas por `RiesgoRepositorio`; el módulo `ia` lee `evaluaciones_riesgo` con su propio SQL (H-RIE-02); los scripts los ejecuta a mano un operador con `psql` (README §A).
- **Consecuencia operativa hoy:** sin R01 y R02 ejecutados no hay modelo vigente, y `GET /api/riesgos/modelo`, `/matriz` y toda evaluación responden `409 MODELO_NO_CONFIGURADO` (`ESTADO_ACTUAL.md` línea 1085). Las pruebas `RiesgosIT` insertan su propio modelo de *fixture* en cada organización de prueba.

## 1. `modelos_riesgo` (V1, líneas 248–265)

| Columna o restricción | Definición | Uso en el código |
|---|---|---|
| `id` | `UUID PRIMARY KEY DEFAULT gen_random_uuid()` | `ModeloFila.id`, `EvaluacionResponse.modeloId` |
| `organizacion_id` | `UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT` | Filtro de `modeloVigente` y `contarModelosVigentes`; parte del `JOIN` de `EVAL_SELECT` |
| `codigo` | `VARCHAR(60) NOT NULL` | `ModeloResponse.codigo`, `EvaluacionResponse.modeloCodigo` |
| `version_modelo` | `INTEGER NOT NULL CHECK (version_modelo > 0)` | `ModeloResponse.version`, `EvaluacionResponse.versionModelo` |
| `descripcion` | `TEXT` (admite `NULL`) | `ModeloResponse.descripcion` |
| `criterios_probabilidad`, `criterios_impacto` | `JSONB NOT NULL DEFAULT '{}'` | Leídos como `::text` y convertidos a `JsonNode` |
| `vigente` | `BOOLEAN NOT NULL DEFAULT FALSE` | Filtro `AND vigente` |
| `vigente_desde` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | Orden de `modeloVigente`; `ModeloResponse.vigenteDesde` |
| `uq_modelos_riesgo_organizacion_id` | `UNIQUE (organizacion_id, id)` | Destino de las **FK compuestas** de `evaluaciones_riesgo` y `configuracion_organizacion` |
| `uq_modelos_riesgo_version` | `UNIQUE (organizacion_id, codigo, version_modelo)` | Una versión no se repite: un cambio de criterios es una versión nueva |
| 2 `CHECK` | `jsonb_typeof(…) = 'object'` en los dos criterios | Garantiza que `aModelo` reciba un objeto |
| `ux_modelos_riesgo_vigente` | **Índice único parcial** `(organizacion_id, codigo) WHERE vigente` | Un solo vigente **por código**; dos códigos distintos sí pueden estar vigentes, y por eso existe `409 MODELO_AMBIGUO` (D37) |

**Sin trigger de protección.** Ni `UPDATE` ni `DELETE` están bloqueados por trigger en esta tabla. El `DELETE` de un modelo con evaluaciones lo impide la FK `ON DELETE RESTRICT`; pero `descripcion`, los criterios, `vigente` y `vigente_desde` de un modelo **ya usado** se pueden modificar con SQL directo (H-RIE-09).

## 2. `matriz_riesgo_celdas` (V1, líneas 267–280)

| Columna o restricción | Definición | Uso |
|---|---|---|
| `modelo_id` | `UUID NOT NULL REFERENCES modelos_riesgo(id) ON DELETE RESTRICT` | **FK simple**: la tabla **no tiene `organizacion_id`** |
| `probabilidad`, `impacto` | `SMALLINT NOT NULL CHECK (… BETWEEN 1 AND 5)` | Ejes de la matriz |
| `valor` | `SMALLINT NOT NULL`, con `CHECK (valor = probabilidad * impacto)` | `RiesgoService.evaluar` lo vuelve a comprobar (`MODELO_INCOHERENTE`) |
| `nivel` | `VARCHAR(12) NOT NULL`, con `CHECK (nivel IN ('BAJO','MEDIO','ALTO','CRITICO'))` | Nivel oficial que se copia a la evaluación |
| `prioridad` | `SMALLINT NOT NULL CHECK (prioridad BETWEEN 1 AND 4)` | Transportada, sin consumidor (`04_DTOS.md` §4) |
| Clave primaria | `(modelo_id, probabilidad, impacto)` | Máximo 25 filas por modelo; ninguna combinación repetida |
| `uq_matriz_riesgo_resultado` | `UNIQUE (modelo_id, probabilidad, impacto, valor, nivel)` | Destino de la FK de cinco columnas de las evaluaciones |

**Lo que el esquema NO garantiza:** que existan las 25 celdas (puede haber de 0 a 25) ni la **monotonía** de los niveles. Lo primero lo exigen R01 y R02 al cargar y `RiesgoService.celdasCompletas` al leer la matriz (no al evaluar; H-RIE-04); lo segundo solo lo consulta R03.

**Modificación de celdas de un modelo usado (deducción a partir del SQL, sin ejecutar; PLAUSIBLE).** La FK de las evaluaciones apunta a `(modelo_id, probabilidad, impacto, valor, nivel)` con la acción de actualización por defecto (`NO ACTION`), así que PostgreSQL rechazaría cambiar el `nivel` de una celda **referenciada** por alguna evaluación; `valor` no puede cambiar por su `CHECK`. En cambio, sí podría cambiar `prioridad` de cualquier celda y el `nivel` de las celdas **todavía no usadas**. Esto matiza la frase de `PROPUESTA_MODELO_RIESGO.md` (línea 114) «la BD no impide un UPDATE de las celdas de un modelo ya usado» (H-RIE-09).

## 3. `evaluaciones_riesgo` (V1, líneas 282–306)

| Columna o restricción | Definición | Uso |
|---|---|---|
| `id` | `UUID PRIMARY KEY DEFAULT gen_random_uuid()` | `RETURNING id` en `insertar` |
| `organizacion_id` | `UUID NOT NULL REFERENCES organizaciones(id)` | Primer filtro de todas las lecturas |
| `incidente_id`, `modelo_id`, `evaluador_id` | `UUID NOT NULL` | Referencias compuestas (abajo) |
| `probabilidad`, `impacto`, `valor` | `SMALLINT NOT NULL` | Sin `CHECK` propio: los acota la FK a la celda |
| `nivel` | `VARCHAR(12) NOT NULL` | Igual |
| `justificacion` | `TEXT NOT NULL CHECK (btrim(justificacion) <> '')` | Tercera capa de la validación del texto |
| `evaluada_at` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | El código la fija con `clock_timestamp()` |
| FK `(organizacion_id, incidente_id) → incidentes(organizacion_id, id)` | `ON DELETE RESTRICT` | El incidente es de la misma organización |
| FK `(organizacion_id, modelo_id) → modelos_riesgo(organizacion_id, id)` | `ON DELETE RESTRICT` | El modelo es de la misma organización |
| FK `(organizacion_id, evaluador_id) → usuarios(organizacion_id, id)` | `ON DELETE RESTRICT` | El evaluador es de la misma organización |
| FK `(modelo_id, probabilidad, impacto, valor, nivel) → matriz_riesgo_celdas(…)` | `ON DELETE RESTRICT` | **El nivel guardado es exactamente el de la celda del modelo usado** |
| `ix_evaluaciones_incidente_fecha` (líneas 305–306) | `(organizacion_id, incidente_id, evaluada_at DESC)` | Sirve a `vigenteDe`, `historial` y al `LATERAL` de `porNivel` |

**Protección del historial** (V1, líneas 372–383): la función `fn_impedir_modificacion_historial()` (PL/pgSQL) ejecuta `RAISE EXCEPTION 'La tabla % conserva registros historicos: no se permite %'`; el **trigger** `trg_proteger_evaluaciones BEFORE UPDATE OR DELETE ON evaluaciones_riesgo FOR EACH ROW` la invoca. La misma función protege `eventos_auditoria` y `acciones_seguimiento`. Es un trigger **por fila**: **no** se dispara con `TRUNCATE` (lo dice R06, línea 3).

## 4. `configuracion_organizacion.modelo_riesgo_predeterminado_id` (V1, líneas 968 y 983–984)

Columna `UUID` con FK compuesta `(organizacion_id, modelo_riesgo_predeterminado_id) → modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT`. **Ningún código Java ni TypeScript la lee ni la escribe** (`grep -rn "modelo_riesgo_predeterminado\|modeloRiesgoPredeterminado" backend/src frontend/src` solo devuelve el comentario de `ConfiguracionOrganizacion.java` línea 15 y el SQL de V1). La única lectura está en `R04` (línea 29), que se niega a retirar una versión marcada como predeterminada. `RiesgoService` usa el modelo **vigente**, no el predeterminado (H-RIE-07; también en `../02_ORGANIZACIONES/01_INVENTARIO_Y_RESPONSABILIDADES.md`, fila de la columna).

## 5. Scripts R01 a R06 (preparados, no ejecutados)

Todos usan `\set ON_ERROR_STOP on`; los que escriben comprueban `SELECT current_database() = 'Incidesec_test' AS bd_ok \gset` y abortan con `\quit` si no; escriben en **una transacción** (`BEGIN … COMMIT`). Para usar variables de `psql` dentro de bloques `DO $$ … $$` (donde `psql` no interpola), las copian a parámetros de sesión locales a la transacción con `set_config('riesgos.org_id', :'org_id', true)` y las leen con `current_setting(...)`.

### 5.1 `R01_cargar_modelo_riesgo_v1_PROPUESTO.sql` (81 líneas)

- **Qué hace:** inserta el modelo `RIESGO_5X5` versión 1 con `vigente = FALSE` y sus 25 celdas.
- **Paso a paso:**
  1. Exige `-v org_id=<UUID>` (líneas 12–16) y la base `Incidesec_test` (18–23).
  2. `BEGIN`; comprueba en un bloque `DO` que la organización existe y no está eliminada (31–36).
  3. `INSERT INTO modelos_riesgo` (38–56) con la descripción «PROPUESTA v1 (pendiente de aprobacion): matriz 5x5, R = P x I, BAJO 1-4, MEDIO 5-9, ALTO 10-16, CRITICO 17-25.» y los criterios de probabilidad (Muy baja … Muy alta) e impacto (Insignificante … Severo) como objetos JSON con `nombre` y `descripcion`.
  4. `INSERT INTO matriz_riesgo_celdas … SELECT … CROSS JOIN generate_series(1,5) AS p CROSS JOIN generate_series(1,5) AS i` (59–66): `valor = p*i`; nivel por `CASE` (≤4 BAJO, ≤9 MEDIO, ≤16 ALTO, resto CRITICO); prioridad 4, 3, 2 y 1.
  5. Verificación dentro de la transacción (69–78): exactamente 25 celdas y el modelo **no** activo; si no, `RAISE EXCEPTION` y todo se revierte.
- **Distribución resultante** (comentario de R03 y README línea 24): BAJO 8, MEDIO 7, ALTO 7, CRITICO 3.
- **Por qué sin activar:** la activación (R02) es un paso aparte que exige revisar R03 y la aprobación.
- **Si faltara:** no habría modelo en la base y la pantalla seguiría en el estado «no configurado» (que es el estado actual).

### 5.2 `R02_activar_modelo_riesgo.sql` (51 líneas)

- **Qué hace:** activa una versión de `RIESGO_5X5` y desactiva las demás versiones **del mismo código**.
- **Paso a paso:** exige `org_id` y `version` (12–21) y la base de pruebas; comprueba en `DO` que la versión existe con 25 celdas (35–42); `UPDATE … SET vigente = FALSE` de las otras versiones vigentes del código (44–45); `UPDATE … SET vigente = TRUE, vigente_desde = now()` de la versión pedida si no estaba vigente (47–48).
- **Orden:** primero desactiva y después activa, para no violar el índice único parcial a mitad de camino.
- **Límite:** no desactiva modelos de **otro código**; si existieran, el servicio respondería `409 MODELO_AMBIGUO`. Las evaluaciones anteriores siguen apuntando a su versión.

### 5.3 `R03_verificar_modelo_riesgo_SOLO_LECTURA.sql` (38 líneas)

Siete consultas de solo lectura, cada una con su resultado esperado: (1) versiones de la organización; (2) celdas por versión, esperado 25 y 25 combinaciones; (3) celdas con `valor <> P × I`, esperado 0 filas; (4) distribución de niveles por versión (8/7/7/3 para la propuesta); (5) **monotonía**: pares de celdas donde una con P e I mayores o iguales tiene un nivel **menor**, esperado 0 filas; (6) evaluaciones por versión; (7) organizaciones con más de un modelo vigente, esperado ninguna. No comprueba la base activa más que mostrándola (línea 5).

### 5.4 `R04_retirar_modelo_no_usado.sql` (35 líneas)

- **Qué hace:** borra una versión cargada por error y sus celdas, **solo** si no está vigente, no es el modelo predeterminado de la organización y no tiene evaluaciones (bloque `DO`, líneas 21–33). Destructivo y acotado; requiere aprobación y respaldo (línea 2).
- **Diferencia con R01 y R02:** no tiene el bloque `\if :{?org_id}` que exige las variables. Si faltan, `psql` deja el texto `:'org_id'` sin sustituir, la sentencia falla y `ON_ERROR_STOP` aborta la transacción sin borrar nada (deducción; no ejecutado). Es menos explícito, no inseguro (H-RIE-11).

### 5.5 `R05_verificar_permisos_riesgos_SOLO_LECTURA.sql` (25 líneas)

Tres consultas de solo lectura: (1) los códigos `RIESGOS_%` del catálogo, esperado `RIESGOS_EVALUAR` y `RIESGOS_LEER`; (2) por organización, cuántos de esos permisos tiene el rol `ADMIN`, esperado 2; (3) organizaciones cuyo `ADMIN` no tiene alguno de los dos. Según `ESTADO_ACTUAL.md` (línea 1085), los permisos `RIESGOS_*` ya se concedieron a los ADMIN de las organizaciones A y B de laboratorio (procedimiento O02, 2026-11-09); este script no se ejecutó en esta tarea.

### 5.6 `R06_proteger_evaluaciones_truncate_PROPUESTA.sql` (26 líneas)

- **Qué hace:** crea `trg_proteger_evaluaciones_truncate BEFORE TRUNCATE ON evaluaciones_riesgo FOR EACH STATEMENT` reutilizando `fn_impedir_modificacion_historial()`. Incluye el *rollback* en un comentario (línea 10).
- **Estado:** PROPUESTA. `grep -rln "trg_proteger_evaluaciones_truncate"` solo lo encuentra en este archivo: no está en V1 ni en el SQL de instalación nueva.
- **Límite declarado (líneas 6–7):** un superusuario podría deshabilitar el trigger; la defensa completa es un rol de aplicación sin `TRUNCATE` (`backend/sql/privilegios_minimos_aplicacion.sql`, que hace lo mismo para `eventos_auditoria`).

### 5.7 `README.md` (45 líneas)

Tabla de los seis scripts (efecto y si escriben); procedimiento A de carga del modelo tras la aprobación (respaldo, R01 y R03 por organización, R02 solo si R03 es correcto, comprobar `GET /api/riesgos/matriz`, una v2 nunca edita la v1 con evaluaciones, registrar en `ESTADO_ACTUAL.md`); garantías que ya impone el esquema; procedimiento B de permisos con el *bootstrap* idempotente (solo en `Incidesec_test`). La afirmación «Todos los que escriben abortan si `current_database()` no es exactamente `Incidesec_test`» (línea 14) se cumple en R01, R02, R04 y R06.

## 6. Diagrama de relaciones

```mermaid
erDiagram
  organizaciones ||--o{ modelos_riesgo : "organizacion_id"
  modelos_riesgo ||--o{ matriz_riesgo_celdas : "modelo_id (FK simple)"
  organizaciones ||--o{ evaluaciones_riesgo : "organizacion_id"
  incidentes ||--o{ evaluaciones_riesgo : "(organizacion_id, incidente_id)"
  usuarios ||--o{ evaluaciones_riesgo : "(organizacion_id, evaluador_id)"
  modelos_riesgo ||--o{ evaluaciones_riesgo : "(organizacion_id, modelo_id)"
  matriz_riesgo_celdas ||--o{ evaluaciones_riesgo : "(modelo_id, probabilidad, impacto, valor, nivel)"
  modelos_riesgo |o--o{ configuracion_organizacion : "(organizacion_id, modelo_riesgo_predeterminado_id), sin uso"
```

## 7. Cierre para la defensa

**Explicación oral (~1 minuto).** «El riesgo vive en tres tablas. `modelos_riesgo` guarda cada versión de un modelo con sus criterios en JSON; solo una puede estar vigente por código. `matriz_riesgo_celdas` guarda, por modelo, las 25 combinaciones de probabilidad e impacto con su valor, que la base obliga a ser P por I, y su nivel. `evaluaciones_riesgo` es un historial solo de inserción: un trigger impide modificarlo o borrarlo, y una clave foránea de cinco columnas obliga a que el nivel guardado sea el de la celda del modelo usado. Los datos del modelo no los siembra la aplicación: hay scripts preparados, R01 a R06, que se ejecutan a mano tras la aprobación de los umbrales, y que todavía no se ejecutaron.»

**Preguntas difíciles.**
1. *¿Por qué la tabla de celdas no tiene `organizacion_id`?* Porque pertenece a un modelo, y el modelo sí la tiene; el aislamiento se hereda por `modelo_id`. El coste es que una consulta por `modelo_id` no filtra sola por organización (H-RIE-01).
2. *¿Qué impide borrar un modelo usado?* `ON DELETE RESTRICT` de las FK de las evaluaciones; R04 además lo comprueba antes.
3. *¿El trigger protege de `TRUNCATE`?* No; por eso existe la propuesta R06, no aplicada.
4. *¿Están cargados los umbrales?* No: R01 y R02 están preparados y no ejecutados; la propuesta no está aprobada.

**Errores conceptuales a evitar.**
- Decir que el modelo 5×5 está aprobado o cargado.
- Decir que la base garantiza 25 celdas: solo garantiza que no haya más de 25 ni repetidas.
- Confundir «vigente» (dato de la base) con «aprobado» (decisión académica).
