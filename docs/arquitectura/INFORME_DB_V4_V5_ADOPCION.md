# Informe: adopción de V4 (credenciales_fuente) y V5 (agentes_wazuh) en Incidesec_test

> **Nota de estado (2026-11-10, HITO D): V4 y V5 APLICADAS en `Incidesec_test` por estrategia C** (script `backend/sql/propuestas/aplicar_v4_v5_estrategia_c.psql`; resultado 41 / 484 / 102 / 127 / 24; **V3 NO aplicada**; Flyway sigue apagado y sin `flyway_schema_history`). Informe de la aplicación: `docs/pruebas/2026-11-10/INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md`. Todo lo que sigue es el análisis previo a la aplicación (cifras de 39 tablas, «nada aplicado»), conservado como historial. La opción A no se ejecutó.

Fecha de las pruebas: 2026-11-10 (03:04 a 03:12, hora local -04). Estado: **PLAN PROBADO EN BASES TEMPORALES. NADA APLICADO** en `Incidesec_test` ni `incidesec_dev`. Solo se hicieron SELECT sobre `Incidesec_test` y un `pg_dump` (lectura). No se ejecutó DDL, DML, baseline, migrate, repair, clean ni bootstrap sobre ninguna base permanente. No se tocó código Java/TS ni git.

Decisiones del estudiante conocidas: V5 (agentes_wazuh) es prioridad y no exige doble control; V4 sigue sin decidirse entre las opciones A y C.

## 0. Resumen para decisión (revisión del 2026-11-10, sin cambios de estado de BD)

| Pregunta | Respuesta (con su sección) |
|---|---|
| ¿Qué se aplicó? | **Nada.** Sin DDL, baseline, migrate ni bootstrap en `Incidesec_test`; `incidesec_dev` intacta (§9). |
| A frente a C | A: historial Flyway veraz (`1 BASELINE, 2…5`) pero aplica V3 (sube a 15 la longitud mínima de ~679 filas de `politicas_autenticacion`) y exige tocar 3 pruebas y el JAR. C: alcance mínimo y sin código, pero sin historial y, si Flyway se adopta después, `baseline 1` falla (`42P07`) y `baseline 5` deja V3 sin aplicar (§1, §4). |
| Efecto de V3 en políticas | Solo `UPDATE` de filas con `longitud_minima < 15` (12 o 14 → 15), CHECK `15..128` y defaults 15/30; **no deshacible sin respaldo** (§3, §6.5). Las pruebas no deben alterar esas políticas como efecto lateral. |
| Historial Flyway hoy | No existe `flyway_schema_history`; `spring.flyway.enabled=false`; V1–V3 en `db/migration`, V4/V5 solo propuestas (§4). |
| Respaldo y restauración | Respaldo de ensayo `20261110_030507` verificado (SHA-256, `pg_restore --list`, restauración en base temporal). **Debe repetirse justo antes de ejecutar**, con backend y pruebas detenidos (§5). |
| Dependencias | V5 no depende de V4 (probado); V4 tampoco depende de V5. Ningún código Java actual usa `credenciales_fuente`: **V4 no bloquea ningún módulo implementado**. Si V4 se difiere, se renombra V6 (§2, §4). |
| Permisos de laboratorio | El rol `incidesec_app` **no existe**; la aplicación conecta como `postgres`, así que V5 no requiere GRANT hoy; el SQL de privilegios mínimos sigue sin ejecutarse (§6.6). |
| Módulo de agentes | Backend, permisos (`AGENTES_LEER/SOLICITAR/APROBAR`) y pruebas existen; **sin V5 toda operación responde 503 `AGENTES_NO_DISPONIBLE`** (nunca un éxito simulado). Con V5 aplicada, las pruebas de integración de agentes pasan a ejercer la tabla real. |
| Ingesta | No depende de V4 ni V5 en el estado actual del código. |
| Qué puede hacerse sin SQL | Ya hecho: módulo, permisos, 503 controlado, scripts, guía y pruebas con la tabla ausente. Pendiente solo lo que exige la tabla real. |
| Autorizaciones faltantes | Las 8 de §8; recomendación: **A** si se acepta V3 (decisión 1) o **C solo para V5** si no. |

## 1. Qué significan las opciones A y C de V4

| | A. Adoptar Flyway (baseline 1 + migrate) | C. Aplicación manual con `psql`, Flyway sin adoptar |
|---|---|---|
| Qué hace | Se copia V4 (y V5) a `backend/src/main/resources/db/migration`; una sola ejecución de Flyway registra V1 como `BASELINE` (sin ejecutarla) y aplica V2, V3, V4, V5 | Se ejecuta el SQL de V4/V5 a mano en una transacción; `spring.flyway.enabled=false` sigue igual; no existe `flyway_schema_history` |
| Ventajas | Historial veraz y reproducible (`BASELINE 1, 2, 3, 4, 5`); las instalaciones nuevas usan los mismos archivos; `validate` detecta deriva | No toca datos de `politicas_autenticacion`; alcance mínimo; sin cambios en JAR, pruebas ni configuración |
| Riesgos | Aplica además **V3** (UPDATE de las filas con `longitud_minima < 15` y cambio de CHECK/defaults); exige mover archivos y ajustar 3 pruebas (§7); cada migración es su propia transacción (si V5 falla tras V3, V3 queda aplicada) | Sin trazabilidad: repositorio y base pueden divergir; V4/V5 no figuran en un historial; adoptar Flyway después es más incómodo (ver §4, estrategia C) |

La opción B del documento V4 (V4 manual + baseline en 4) sigue descartada: Flyway marcaría V1-V3 como `BELOW_BASELINE` y V3 no se aplicaría nunca.

## 2. Qué crean y modifican V4 y V5 (SQL real, verificado)

Hashes SHA-256: V4 `acfd496826239f93520140e70c2b68606ba4e435104b48e3564660919a47dca2`, V5 `16f7b177b0fceffba99af1fa8b1b86fd560d75c04d9e82da4dd64a2f5561a79f` (calculado sobre `backend/sql/propuestas/V5__agentes_wazuh.sql`; la copia usada en las pruebas es byte a byte idéntica).

**V4** crea solo `credenciales_fuente` y **no modifica nada existente**: 12 columnas, 4 FK (organizaciones; compuestas a `fuentes_integracion`, `usuarios` x2), 3 índices (PK, `uq_credenciales_fuente_publico`, parcial `ix_credenciales_fuente_activas`), CHECK de formato/estado/coherencia; **0 triggers, 0 funciones**. Conteo medido: 39/453/92/118/21 pasa a 40/465/96/121/21.

**V5** crea solo `agentes_wazuh` y **no modifica nada existente**: 19 columnas, 6 FK (organizaciones; compuestas a `fuentes_integracion`, `activos`, `usuarios` x3), 6 índices (PK, `uq_agentes_wazuh_tenant_id`, único parcial `ux_agentes_wazuh_vigente`, `ix_agentes_wazuh_estado`, `_fuente`, `_activo` parcial), 3 triggers (`trg_agentes_wazuh_updated`, que reutiliza la función existente `fn_actualizar_updated_at`; `trg_validar_agente_wazuh`; `trg_proteger_agente_wazuh`) y **2 funciones nuevas** (`fn_validar_agente_wazuh`, `fn_proteger_agente_wazuh`), con 11 CHECK. Conteo medido: 39/453/92/118/21 pasa a 40/472/98/124/24.

**Orden y dependencia:** V5 no depende de V4 (solo usa `organizaciones`, `fuentes_integracion`, `activos`, `usuarios` y `fn_actualizar_updated_at`, que ya existen). Probado: V5 sin V4 se aplica sin error (§4, A5). Con ambas: 41/484/102/127/24 (24 = 21 + 3; 6 funciones + 2 = 8).

## 3. Estado real de Incidesec_test (SELECT, 2026-11-10 03:04-03:10)

- PostgreSQL 18.3; usuario de conexión `postgres` (superusuario); **no existe el rol `incidesec_app`** (único rol no `pg_*`: `postgres`). Bases: `incidesec_dev`, `Incidesec_test` (y `postgres`). Ninguna `incidesec_fw_it_*` al inicio ni al final.
- **No existen** `flyway_schema_history`, `credenciales_fuente` ni `agentes_wazuh` (`to_regclass` nulo, comprobado antes y después de todas las pruebas).
- Conteos de catálogo: **39 tablas / 453 columnas / 92 FK / 118 índices / 21 triggers** (los de la estrategia), tamaño 71 571 135 bytes (~68 MB).
- **La base sigue recibiendo escrituras** (otras pruebas/backend: 10 conexiones JDBC inactivas y 1 activa de ese tipo, más pgAdmin). Cifras entre 03:05 y 03:10: `politicas_autenticacion` 841 a 869, `usuarios` 15 798 a 16 150, `organizaciones` 12 659 a 12 960, `eventos_auditoria` 39 497 a 40 432, `rol_permisos` 81 297 a 83 269, `sesiones` 14 012 a 14 337, `fuentes_integracion` 722 a 764, `permisos` 26, `activos` 0. **Antes de ejecutar hay que detener backend y pruebas.**
- **Comparación de catálogo real contra V1+V2+V3** (V1-V3 aplicadas con Flyway a una base vacía, extracción con `extraer_catalogo_SOLO_LECTURA.sql`, 1230 líneas reales frente a 1251 con la tabla de historial): las **únicas** diferencias son (a) las 10 columnas, 9 restricciones y 2 índices de `flyway_schema_history` (esperado); (b) `politicas_autenticacion`: CHECK real `12..128` frente a `15..128`, default `longitud_minima` 12 frente a 15 y `rotacion_intervalo_valor` 90 frente a 30; (c) orden físico de columnas de `usuarios` (las 2 columnas de V36 al final). Triggers (21) y funciones **idénticos**: **V2 ya está efectivamente aplicado** (no-op).
- **V3 NO está aplicado.** Filas con `longitud_minima < 15`: **657** a las 03:04 (653 con 12, 4 con 14) y **679** a las 03:10; crecen porque las pruebas siguen creando organizaciones. El UPDATE de V3 las llevaría a 15 (y dispararía `trg_politicas_autenticacion_updated`).

## 4. Flyway en el repositorio y comparación de estrategias

Repo: `db/migration` solo contiene V1, V2, V3; `spring.flyway.enabled=false`, `baseline-on-migrate=false`, `clean-disabled=true`, `validate-on-migrate=true`. Flyway 12.4.0.

Método: cada estrategia se probó sobre una **restauración del respaldo real de hoy** en una base temporal (no sobre una emulación: el estado es el real, con sus ~16 000 usuarios y 657 filas con longitud menor que 15). Flyway se invocó con su API desde un programa de apoyo fuera del repositorio. Cada base temporal se eliminó.

| Estrategia | Resultado medido | Veredicto |
|---|---|---|
| **A. baseline 1 + migrate** con V1-V5 | `BASELINE 1`, V2 `SUCCESS` (no-op), V3 `SUCCESS`, V4 `SUCCESS`, V5 `SUCCESS`; 4 migraciones ejecutadas; conteos 41/484/102/127/24; filas `<15`: 657 a **0**; CHECK pasa a 15..128; `validate` OK. Diferencia de catálogo antes/después: solo objetos de V4, V5, V3 e historial | **Recomendada** |
| **A5. V5 sin V4** (baseline 1, carpeta V1,V2,V3,V5) | 3 migraciones (V2, V3, V5), historial `1,2,3,5`; 40/472/98/124/24. **Si V4 aparece después en la carpeta**: `validate` falla ("Detected resolved migration not applied to database: 4") y `migrate` también; con `outOfOrder=true` se aplica y queda `OUT_OF_ORDER` (conteos 41/484/102/127/24) pero el historial deja de ser reproducible. **Si credenciales_fuente entra como V6**: `migrate` aplica solo V6, sin error | Válida; exige la regla de numeración de abajo |
| **C. V5 y V4 manuales** (`psql -1`), Flyway sin adoptar | V5+V4 en una transacción: 41/484/102/127/24; sin historial; 657 filas `<15` intactas, CHECK sigue 12..128. Adoptar Flyway luego: `baseline 5` marca V1-V4 como `BELOW_BASELINE` (**V3 no se aplica nunca**, CHECK sigue 12..128); `baseline 1` con V4/V5 en la carpeta **falla** (`42P07`, la relación ya existe) tras haber aplicado V3 | Aceptable solo si se rechaza aplicar V3 ahora |
| **D1. baseline 3 sin aplicar V3** | V1 y V2 `BELOW_BASELINE`, V3 `BASELINE`, V4 y V5 aplicadas; **657 filas siguen `<15`, CHECK sigue 12..128, defaults 12/90**, y el historial afirma "versión 3" | **Rechazada**: historial falso |
| **D2. V3 manual (psql, 1 transacción) y luego baseline 3** | Mismo resultado final que A (41/484/102/127/24, 0 filas `<15`, CHECK 15..128); historial `BASELINE 3, 4, 5`, V1-V2 `BELOW_BASELINE` | Equivale a A con más pasos y un historial menos legible; sin ventaja |
| E. baseline 2 | V1 `BELOW_BASELINE`, V2 `BASELINE`, V3, V4, V5 `SUCCESS`; mismo estado final | Equivalente a A; sin ventaja |

### Recomendación: A (baseline 1 + migrate)

Es la única que deja historial veraz (V1 y V2 ya estaban, V3-V5 se aplican de verdad), **no ejecuta V1** (probado: `BASELINE_IGNORED`) y converge el esquema con las migraciones versionadas. Su costo es aceptar V3 (ya aprobado como convergencia en `ESTRATEGIA_FLYWAY.md` §6.3): el UPDATE solo eleva 12 o 14 a 15 y la aplicación ya impone 15. Si el estudiante **no** acepta V3 ahora, la alternativa honesta es C **solo para V5** (script de §6.2) con Flyway apagado; no D1.

**V5 sin V4:** posible (A5). **Numeración:** V4 nunca se aplicó. Regla propuesta: V5 conserva su número (documentos y `AgentesWazuhMigracionIT` ya lo citan); la migración de credenciales, cuando se decida, se renombra **V6** (`V6__credenciales_fuente.sql`; su contenido no cambia, solo cambia su checksum de archivo si se edita, no por el nombre) y queda detrás de V5 sin fuera de orden. El hueco en V4 es válido en Flyway. Si el estudiante decide V4 **antes** de la ejecución única, se incluyen ambas en orden V4, V5 y no hace falta renombrar. Si se elige V4 después de aplicar V5 y se mantiene el nombre V4, hará falta `outOfOrder=true` (no recomendado).

## 5. Respaldo creado

- Ruta: `C:\Users\zapan\AppData\Local\IncideSec\respaldos\20261110_030507\Incidesec_test_completo.dump` (fuera del repositorio y fuera de OneDrive). Contiene **hashes de contraseña** y datos de usuarios: no copiar a OneDrive ni al repositorio; también están `completo.toc`, `filas_ANTES.txt`, `filas_DESPUES_DUMP.txt` y `SHA256.txt`. Existen además 4 dumps previos del 2026-11-09 en `respaldos\` (no tocados).
- Instante: 2026-11-10 03:05:07 (-04), `pg_dump -Fc` (formato custom, PostgreSQL 18.3), duración ~1,1 s, código 0.
- Tamaño: **11 252 511 bytes (10,7 MB)**. SHA-256: `c640a8861489edc53624e4e880aab9414f5399b467bead818e89f86460a96720` (recalculado al final: coincide).
- `pg_restore --list`: código 0, 334 líneas, 39 entradas `TABLE DATA`; las 4 tablas de control (`rol_permisos`, `permisos`, `eventos_auditoria`, `usuarios`) presentes.
- Restauración de ensayo en base temporal `incidesec_fw_it_*` (`pg_restore --exit-on-error --no-owner`): código 0; conteos **39/453/92/118/21**; filas iguales al instante del dump (`permisos` 26, `rol_permisos` 81 297, `eventos_auditoria` 39 497, `usuarios` 15 798, `organizaciones` 12 659, `politicas_autenticacion` 841 de las cuales 657 `<15`, `sesiones` 14 012, `fuentes_integracion` 722); catálogo con las mismas 1230 líneas; únicas diferencias: ~40 CHECK/índices con distinto **texto** de `ANY (ARRAY[...])` (forma de deparse de PostgreSQL tras restaurar; semánticamente idéntico). Para comparar antes/después se debe usar siempre la misma fuente (la base real antes y después), no un restaurado.
- El dump es una instantánea de las 03:05:07: lo escrito después no está en él (la base cambia, §3). **Hay que repetir el respaldo inmediatamente antes de ejecutar**, con el backend y las pruebas detenidos.

**Comando exacto de respaldo (PowerShell):**

```powershell
$PG='D:\Program Files\bin'; $env:PGPASSWORD=$env:INCIDESEC_TEST_DB_PASSWORD   # no imprimir
$d="$env:LOCALAPPDATA\IncideSec\respaldos\$(Get-Date -Format yyyyMMdd_HHmmss)"; New-Item -ItemType Directory -Force $d | Out-Null
& "$PG\pg_dump.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -Fc -f "$d\Incidesec_test_completo.dump"; if($LASTEXITCODE){throw 'pg_dump fallo'}
& "$PG\pg_restore.exe" --list "$d\Incidesec_test_completo.dump" | Out-Null; if($LASTEXITCODE){throw 'list fallo'}
(Get-FileHash -Algorithm SHA256 "$d\Incidesec_test_completo.dump").Hash | Set-Content "$d\SHA256.txt"
```

**Comando exacto para recuperar (destructivo: requiere autorización expresa; backend y pruebas detenidos).** Se probó la restauración sobre una base temporal vacía; el `DROP/CREATE` de `Incidesec_test` no se probó (por ser destructivo):

```powershell
$PG='D:\Program Files\bin'; $env:PGPASSWORD=$env:INCIDESEC_TEST_DB_PASSWORD
$dump='C:\Users\zapan\AppData\Local\IncideSec\respaldos\20261110_030507\Incidesec_test_completo.dump'   # o el respaldo hecho inmediatamente antes de la ejecución
& "$PG\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d postgres -X -c 'DROP DATABASE "Incidesec_test" WITH (FORCE)'
& "$PG\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d postgres -X -c 'CREATE DATABASE "Incidesec_test"'
& "$PG\pg_restore.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test --exit-on-error --no-owner $dump
```
Variante no destructiva: restaurar en otra base (`CREATE DATABASE incidesec_recuperada` y el mismo `pg_restore`) y comparar.

## 6. Procedimiento propuesto (NO EJECUTAR sin las autorizaciones de §8)

### 6.1 Preparación común
1. Detener backend, pruebas y pgAdmin con sesiones abiertas (`select count(*) from pg_stat_activity where datname='Incidesec_test' and pid<>pg_backend_pid()` debe dar 0).
2. Nuevo respaldo (§5), conteos y catálogo ANTES con `backend\sql\flyway\extraer_catalogo_SOLO_LECTURA.sql` (`catalogo_ANTES.txt`), y `filas_ANTES`. Esperado: 39/453/92/118/21; `to_regclass('agentes_wazuh')` nulo.

### 6.2 Estrategia C solo para V5 (script probado; también es la base de la verificación de A)
Archivo `aplicar_v5.psql` (probado en restauración temporal: ejecución 1 OK, ejecución 2 aborta por guarda sin cambios, base equivocada aborta):

```sql
-- psql -h localhost -U <usuario> -d Incidesec_test -X -v base=Incidesec_test -v v5=backend/sql/propuestas/V5__agentes_wazuh.sql -f aplicar_v5.psql
\set ON_ERROR_STOP on
SELECT current_database() = :'base' AS ok_base \gset
\if :ok_base
\else
  \echo 'ABORTA: la base conectada no es la esperada'
  \quit
\endif
BEGIN;
SET LOCAL lock_timeout = '10s';
DO $g$
BEGIN
  IF to_regclass('public.agentes_wazuh') IS NOT NULL THEN RAISE EXCEPTION 'agentes_wazuh ya existe: V5 ya aplicada'; END IF;
  IF EXISTS (SELECT 1 FROM pg_proc WHERE pronamespace = 'public'::regnamespace AND proname IN ('fn_validar_agente_wazuh', 'fn_proteger_agente_wazuh')) THEN
    RAISE EXCEPTION 'ya existen funciones de V5'; END IF;
  IF to_regclass('public.organizaciones') IS NULL OR to_regclass('public.fuentes_integracion') IS NULL
     OR to_regclass('public.activos') IS NULL OR to_regclass('public.usuarios') IS NULL THEN
    RAISE EXCEPTION 'faltan tablas destino de las FK'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE conname IN ('uq_fuentes_integracion_tenant_id', 'uq_usuarios_organizacion_id', 'uq_activos_organizacion_id')) <> 3 THEN
    RAISE EXCEPTION 'faltan las UNIQUE (organizacion_id, id) que usan las FK compuestas'; END IF;
  IF to_regprocedure('public.fn_actualizar_updated_at()') IS NULL THEN RAISE EXCEPTION 'falta fn_actualizar_updated_at()'; END IF;
  IF (SELECT count(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p') AND relname <> 'flyway_schema_history') <> 39 THEN
    RAISE EXCEPTION 'se esperaban 39 tablas antes de V5'; END IF;
END
$g$;
\i :v5
DO $v$
DECLARE c int; f int; i int; t int;
BEGIN
  SELECT count(*) INTO c FROM pg_attribute WHERE attrelid = 'public.agentes_wazuh'::regclass AND attnum > 0 AND NOT attisdropped;
  SELECT count(*) INTO f FROM pg_constraint WHERE conrelid = 'public.agentes_wazuh'::regclass AND contype = 'f';
  SELECT count(*) INTO i FROM pg_index WHERE indrelid = 'public.agentes_wazuh'::regclass;
  SELECT count(*) INTO t FROM pg_trigger WHERE tgrelid = 'public.agentes_wazuh'::regclass AND NOT tgisinternal;
  IF (c, f, i, t) <> (19, 6, 6, 3) THEN RAISE EXCEPTION 'resultado inesperado cols/fk/idx/trg = %/%/%/%', c, f, i, t; END IF;
  IF (SELECT count(*) FROM agentes_wazuh) <> 0 THEN RAISE EXCEPTION 'la tabla debe nacer vacia'; END IF;
END
$v$;
COMMIT;
\echo 'V5 aplicada'
```
Si el estudiante también decide V4 (opción C): el mismo patrón con `V4__credenciales_fuente.sql` (guarda `to_regclass('public.credenciales_fuente') IS NULL`; esperado 3 índices, 4 FK, 12 columnas). Se probó V5+V4 juntas en una sola transacción: 41/484/102/127/24.

Resultado esperado de C con solo V5: **40/472/98/124/24**; ningún cambio de filas ni de las demás tablas; no existe `flyway_schema_history`.

### 6.3 Estrategia A (recomendada)
Prerrequisitos (código, otra autorización): copiar `V5__agentes_wazuh.sql` (y V4 si se decide, o `V6__credenciales_fuente.sql` más adelante) a `backend/src/main/resources/db/migration` con SHA-256 idéntico; ajustar pruebas (§7); `mvn -B -ntp -DskipTests package` y `EmpaquetadoIT` en verde. Luego, con el JAR y Flyway activado solo para esa ejecución (`scripts\jar.ps1`/`iniciar.ps1` rechazan `SPRING_FLYWAY_*` a propósito, por eso se usa `java -jar` directo; la forma exacta está en `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md` §6, con `SPRING_FLYWAY_ENABLED=true`, `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`, `SPRING_FLYWAY_BASELINE_VERSION=1`, `INCIDESEC_BOOTSTRAP_ENABLED=false`, perfil `test`, puerto 18081). **Probé el equivalente con la API de Flyway (baseline 1 explícito, migrate); no probé el arranque del JAR con esas variables.** Resultado esperado en el log: "Successfully baselined schema with version: 1", migraciones 2, 3, 5 (y 4), "now at version v5". Con V5 sin V4: historial `1 BASELINE, 2, 3, 5`, conteos 40/472/98/124/24. Con V4 y V5: `1,2,3,4,5` y 41/484/102/127/24. En ambos casos las filas `<15` pasan a 0.

### 6.4 Verificaciones posteriores (SELECT)
```sql
select installed_rank, version, type, success from flyway_schema_history order by 1;      -- solo en A
-- conteos (conteos.sql): 40|472|98|124|24 (solo V5) o 41|484|102|127|24 (V4+V5)
select count(*) from agentes_wazuh;                                                        -- 0
select count(*) from pg_constraint where conrelid='agentes_wazuh'::regclass and contype='f'; -- 6
select indexname from pg_indexes where tablename='agentes_wazuh' order by 1;                 -- 6 filas
select tgname from pg_trigger where tgrelid='agentes_wazuh'::regclass and not tgisinternal order by 1; -- 3 filas
select proname from pg_proc where proname in ('fn_validar_agente_wazuh','fn_proteger_agente_wazuh');  -- 2 filas
select count(*) from politicas_autenticacion where longitud_minima<15;                       -- 0 (solo A, por V3)
```
Comparación de catálogo: repetir `extraer_catalogo_SOLO_LECTURA.sql` sobre la misma base y `Compare-Object catalogo_ANTES.txt catalogo_DESPUES.txt`: en C solo líneas `COL|CON|IDX|TRG|FUN` de `agentes_wazuh` y sus 2 funciones; en A además la tabla de historial y, de V3, el CHECK y los 2 defaults de `politicas_autenticacion`. Cualquier otra línea: abortar. Medido en la restauración: exactamente eso (más V4 si se incluyó). Después, `.\scripts\probar-arranque.ps1` con Flyway apagado (HTTP 401) para confirmar `ddl-auto=validate`.

Smoke funcional de V5 en la restauración temporal (transacción con ROLLBACK, resultados medidos): alta `SOLICITADO` aceptada; fuente de tipo `CORREO` rechazada ("requiere una fuente de tipo WAZUH"); aprobar sin `wazuh_agent_id`/`aprobado_por` rechazado (CHECK `agentes_wazuh_check1`); aprobar con datos completos aceptado; `APROBADO -> SOLICITADO` rechazado ("Transicion no permitida"); `DELETE` rechazado ("no se permite DELETE"). Nota: `version` no se incrementa por trigger (queda 0 tras el UPDATE; lo manejará JPA `@Version`).

### 6.5 Rollback
- **Solo V5 (C o A, sin otros cambios):** `backend/sql/propuestas/V5__agentes_wazuh_ROLLBACK.sql` (`DROP TABLE agentes_wazuh` y 2 funciones). Probado en restauración temporal: tras él, conteos 39/453/92/118/21, 0 funciones de V5, **catálogo idéntico al de la restauración limpia (0 diferencias)**. En A, además `DELETE FROM flyway_schema_history WHERE version='5'` (no probado en esta ocasión; el equivalente para V4 sí está en el procedimiento previo). Solo es válido mientras no haya registros de agentes que conservar.
- **V3 (modifica datos):** el rollback de V5 no lo deshace; para volver a 12/14 se necesita el respaldo (el UPDATE no guarda los valores previos).
- **Reversión completa:** comando de recuperación de §5 (autorización expresa por el `DROP DATABASE`). No usar `repair` ni `clean`.

### 6.6 Privilegios de la aplicación
`backend/sql/privilegios_minimos_aplicacion.sql` sigue **no ejecutado** y el rol **`incidesec_app` no existe**; la aplicación conecta como `postgres`, así que V5 no requiere GRANT hoy. Cuando se cree el rol (con `ALTER DEFAULT PRIVILEGES ... REVOKE ALL`), añadir al archivo, sin ejecutarlo: `GRANT SELECT, INSERT, UPDATE ON agentes_wazuh TO incidesec_app;` (sin DELETE ni TRUNCATE; el trigger ya bloquea el DELETE por fila, y TRUNCATE no lo cubre el trigger por lo que no debe concederse) y, si se aplica V4, `GRANT SELECT, INSERT, UPDATE ON credenciales_fuente TO incidesec_app;`.

## 7. Efectos sobre el código si se elige A (no se tocó nada; lo hará otro agente con autorización)

- `FlywayMigracionesIT`: espera `migrationsExecuted == 3`, versión máxima 3 y 39/453/92/118/21; con V5 en `db/migration` serían 4 ejecutadas, versión 5 y 40/472/98/124/24 (con V4 también: 5, 5 y 41/484/102/127/24); el caso de adopción aplicaría V2, V3, V5 (y V4) en lugar de 2.
- `AgentesWazuhMigracionIT` (y `PropuestaCredencialesFuenteIT`) hacen `Flyway.migrate()` sobre `classpath:db/migration` y luego ejecutan el SQL de `sql/propuestas/V5...`: con V5 ya en `db/migration` **fallarían** (relación existente); deben dejar de ejecutar el archivo aparte o leer la carpeta `db/migration`.
- `FlywayConfiguracionTest` solo fija el hash de V1: no cambia. Actualizar `ESTRATEGIA_FLYWAY.md`, `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md`, `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md`, `ESTADO_ACTUAL.md`, `DECISIONES_TECNICAS.md` y la matriz de trazabilidad.
- Con la estrategia C no cambia ningún archivo de código.

## 8. Autorizaciones que faltan (todas pendientes)

1. Decisión de estrategia: A (incluye V3: UPDATE de las ~679 filas con longitud menor que 15, hoy) o C solo para V5.
2. Aplicar V5 sobre `Incidesec_test` (y no sobre `incidesec_dev`, que tiene 34 tablas y no coincide con V1).
3. Decisión sobre V4: incluirla en la misma ejecución (V4, V5), diferirla (renombrada V6) o aplicarla con C.
4. Un respaldo nuevo inmediatamente antes de ejecutar (este se hizo para el ensayo; la base cambia).
5. Detener backend y pruebas durante la ventana de ejecución.
6. Solo A: copiar V5 (y V4/V6) a `db/migration` con hash idéntico, ajustar `FlywayMigracionesIT`, `AgentesWazuhMigracionIT` y `PropuestaCredencialesFuenteIT`, reconstruir el JAR (`EmpaquetadoIT`) y habilitar Flyway una sola vez; baseline en 1.
7. Crear el rol `incidesec_app` y sus GRANT para las tablas nuevas (hoy no existe; opcional, fuera de este hito).
8. Recuperación (`DROP/CREATE DATABASE Incidesec_test`) solo si falla la ejecución.

## 9. Qué NO se ejecutó
Baseline, migrate, repair o clean contra una base permanente; DDL/DML en `Incidesec_test` o `incidesec_dev`; el arranque del JAR con Flyway habilitado; `probar-arranque.ps1`; el `DROP/CREATE` de recuperación sobre `Incidesec_test`; el `DELETE FROM flyway_schema_history WHERE version='5'`; pruebas Maven; privilegios. Programas de apoyo y scripts de ensayo quedaron fuera del repositorio (carpeta temporal de la sesión).
