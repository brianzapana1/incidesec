# Estrategia de migraciones con Flyway

Estado: **preparado y probado solo contra bases temporales. Apagado (`spring.flyway.enabled=false`). No se ejecutó baseline, migrate, repair ni nada sobre `incidesec_dev` ni `Incidesec_test`.** La adopción sobre esas bases requiere autorización explícita (ver §6).

## 1. Dependencias (Spring Boot 4.1.2)

`spring-boot-starter-flyway` y `org.flywaydb:flyway-database-postgresql`, ambas **sin versión en el `pom.xml`**: las administra el BOM de Spring Boot. Resueltas el 2026-11-09: `spring-boot-flyway 4.1.2`, `flyway-core` y `flyway-database-postgresql` **12.4.0**. PostgreSQL probado: 18.3.

## 2. Qué se comparó y qué se encontró

Se instaló `DB definitivo.sql` (SHA-256 `35c9512108d3ad9786995e1a3a9363f025ef59f9a92e224745611b9569efc14b`) en una base temporal vacía (`incidesec_flyway_tmp`, ya eliminada): resultó **39 tablas, 453 columnas, 92 FK, 118 índices, 19 triggers**. Se extrajo el catálogo (columnas, restricciones, índices, triggers, funciones por hash, extensiones) de esa base y de `Incidesec_test` (sesión de solo lectura) y se compararon (script `backend/sql/flyway/extraer_catalogo_SOLO_LECTURA.sql`, salida en `docs/pruebas/2026-11-09/FLYWAY_comparacion_catalogo.txt`; el consolidado original vive fuera del repositorio, V1 es su derivado versionado). Esta comparación no es una prueba automática. Diferencias reales:

| # | Real (`Incidesec_test`, V36) | Consolidado | Efecto |
|---|---|---|---|
| 1 | CHECK `longitud_minima` **12..128**, default 12 | CHECK **15..128**, default 15 | La aplicación ya impone 15; no hay conflicto de ejecución |
| 2 | `rotacion_intervalo_valor` default **90** | default **30** | Solo afecta inserciones que omitan la columna (Hibernate las incluye) |
| 3 | Trigger `trg_proteger_historial_contrasenas` (historial append-only) | **No existe** | Una instalación nueva dejaría el historial de contraseñas modificable |
| 4 | Trigger `trg_politicas_autenticacion_updated` | **No existe** | Sin `updated_at` automático en las políticas |
| 5 | `usuarios`: las 2 columnas nuevas al final (orden 12–13) | En medio (orden 6–7) | Solo orden físico; sin efecto |

Mismas tablas, columnas (tipos, nulabilidad, defaults salvo #2), FK, índices y funciones en todo lo demás. Triggers: 21 en lo real frente a 19 en el consolidado (conteo del consolidado según su propia validación; el real por diferencia de catálogo). El consolidado **no es idéntico a lo aplicado**: usarlo tal cual como baseline sería afirmar algo falso.

## 3. Migraciones (`backend/src/main/resources/db/migration`)

| Versión | Archivo | Contenido |
|---|---|---|
| 1 | `V1__esquema_integrado_39_tablas.sql` | El consolidado, adaptado a Flyway sin tocar el DDL: sin `BEGIN/COMMIT` propios y con guardas que ignoran `flyway_schema_history`. Su SHA-256 (con LF) está fijado en `FlywayConfiguracionTest`: no se edita, se añade una migración |
| 2 | `V2__triggers_historial_y_politicas.sql` | Crea los triggers #3 y #4 si faltan (idempotente) |
| 3 | `V3__politicas_longitud_minima_15.sql` | Converge #1 y #2: eleva filas <15 a 15, reemplaza el CHECK por 15..128 y fija los defaults 15 y 30 |

Numeración Flyway (1, 2, 3) distinta de los scripts históricos `backend/sql/V35` y `V36`, que **se conservan intactos** como historial técnico verdadero (V35 obsoleta, V36 aplicada a mano el 2026-11-09). V1 incluye la forma final de V36; V35 (obsoleta, nunca aplicada) no está incluida. No se duplica ninguna migración: V35/V36 no están en `db/migration` y Flyway no las ve.

## 4. Estrategias

- **Instalación nueva y vacía** (BD temporal, CI, otro equipo): habilitar Flyway y `migrate`. Ejecuta V1, V2 y V3 (verificado: 39/453/92/118/21).
- **Instalación existente** (`Incidesec_test`): **baseline explícito en la versión 1**, que registra V1 como ya aplicada sin ejecutarla, y luego `migrate` aplica V2 y V3. Probado en una base temporal donde la propia prueba construye un estado equivalente al real descrito en §2 (no es una copia de `Incidesec_test`): V2 es no-op (ya tiene los triggers), V3 eleva la fila de 12 a 15, el historial queda `BASELINE 1`, `V2`, `V3`.
- **`incidesec_dev`** (34 tablas, sin V36): **no es candidata a baseline en 1**; su esquema no coincide con V1. Requiere primero aplicar V36 (autorización aparte) o recrearla. No se propone nada automático.

Salvaguardas: `scripts/jar.ps1` rechaza arrancar con cualquier `SPRING_FLYWAY_*` en el entorno; `clean-on-validation-error=false`; los valores de `application.properties` los comprueba `FlywayConfiguracionTest` (lee el archivo, no el entorno). Verificadas por prueba contra BD temporal: `baseline-on-migrate=false` (un esquema no vacío sin historial se rechaza y no se modifica), `clean-disabled=true` (`clean()` lanza excepción), `validate-on-migrate=true`, y `spring.flyway.enabled=false` en `application.properties` (`FlywayConfiguracionTest`). Con Flyway apagado el arranque no ejecuta ni valida nada.

## 5. Pruebas (todas sobre bases temporales `incidesec_fw_it_*`, creadas y destruidas por la prueba)

`FlywayMigracionesIT` (5): instalación nueva, idempotencia, adopción con baseline, `clean` deshabilitado, rechazo de esquema no vacío sin baseline. `FlywayConfiguracionTest` (2): propiedades endurecidas y hash de V1. No tocan `incidesec_dev` ni `Incidesec_test`; solo `CREATE/DROP DATABASE` de su propia base (requiere un rol con `CREATEDB`; si faltan las variables `INCIDESEC_TEST_DB_*`, se omiten).

## 6. Operaciones que requieren autorización (no ejecutadas)

1. Respaldo verificado de `Incidesec_test` (`pg_dump -Fc` + `pg_restore --list`, menos de 60 min).
2. Comparación de catálogo de solo lectura inmediatamente antes (debe repetir las 5 diferencias de §2 y ninguna otra).
3. Una sola ejecución controlada con Flyway habilitado **solo para esa ejecución** (`SPRING_FLYWAY_ENABLED=true`, `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`, `SPRING_FLYWAY_BASELINE_VERSION=1`, base `Incidesec_test`), y volver a dejarlo apagado. V3 modifica filas y una restricción de `politicas_autenticacion`.
4. Para `incidesec_dev`: decisión previa sobre V36 (no cubierta aquí).

Hasta entonces la tabla `flyway_schema_history` no existe en ninguna de las dos bases.

## 7. Límites

Un baseline no comprueba que el esquema real coincida con V1: esa verificación es la comparación de catálogo de §2, que se hizo una vez (2026-11-09) y debe repetirse antes de adoptar. Flyway Community no incluye rollback automático: no hay migraciones `U`; la reversión es por respaldo.
