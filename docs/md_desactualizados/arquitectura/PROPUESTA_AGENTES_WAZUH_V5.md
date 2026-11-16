> **ARCHIVADO el 2026-11-16 (histórico).** V5 (agentes_wazuh) está aplicada; vigente: docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md y docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md. Índice: `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`.

# Propuesta V5: tabla `agentes_wazuh` (informe de impacto)

Fecha: 2026-11-10 · Estado: **APLICADA en `Incidesec_test` el 2026-11-10 (estrategia C, D-DB-41; `incidesec_dev` no se tocó). NO está en `backend/src/main/resources/db/migration`** (scripts en `backend/sql/propuestas/`). Lo que sigue es el informe de impacto previo a la aplicación; las secciones 10 a 13 se conservan como historial y su estado vigente está en `docs/estado/DECISIONES_TECNICAS.md` (D-V5-09).

Archivos:
- `backend/sql/propuestas/V5__agentes_wazuh.sql` (DDL propuesto).
- `backend/sql/propuestas/V5__agentes_wazuh_ROLLBACK.sql` (deshacer; destruye todos los registros).
- `backend/src/test/java/com/incidesec/backend/AgentesWazuhMigracionIT.java` (prueba solo en base temporal).
- Análisis previo: `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md`. Decisión asociada: D-C4-05 y D-V5-01 a D-V5-05 en `docs/estado/DECISIONES_TECNICAS.md`.

Leyenda: DISEÑADO (el SQL existe) · PROBADO (solo en base temporal) · VALIDADO (no aplica todavía) · APLICADO (no).

## 1. Qué hace

Crea un registro de agentes Wazuh por organización y por fuente de tipo `WAZUH`. Cada fila es una **solicitud de vinculación** de un agente (equipo) con un Manager Wazuh, aprobada o rechazada por un usuario de IncideSec.

Reglas que el DDL impone:
- **Identidad confiable** = `(fuente_id, wazuh_agent_id)` con estado `APROBADO`. Nombre, hostname, IP, dominio o grupo son informativos. Nunca identifican ni atribuyen una organización.
- **Sin secretos.** Ninguna columna admite claves de inscripción, contraseñas ni tokens (la prueba `noHayColumnasParaSecretosYElRollbackLaElimina` lo comprueba).
- **Conexión conocida ≠ aprobación.** `estado_conexion` describe la última señal técnica observada; un agente `CONECTADO` puede seguir `SOLICITADO`.
- **Ciclo de vida** con CHECKs de coherencia (§5) y triggers de protección (§6).
- **Historial sin borrado.** No se permite `DELETE`; `RECHAZADO` y `REVOCADO` no se reactivan.

Estados:
- `estado_vinculacion`: `SOLICITADO`, `APROBADO`, `RECHAZADO`, `REVOCADO`.
- `estado_conexion`: `DESCONOCIDO`, `NUNCA_CONECTADO`, `CONECTADO`, `DESCONECTADO`.

## 2. Tablas afectadas

| Tabla | Cambio | Observación |
|---|---|---|
| `agentes_wazuh` | **Nueva** | Una fila por solicitud de vinculación de un agente. |
| `organizaciones`, `fuentes_integracion`, `activos`, `usuarios` | Solo referenciadas (FK) | **Ninguna se modifica.** |
| `activos` (columna `wazuh_agent_id`) | **No se toca** | Ver §8. |

V5 solo contiene `CREATE TABLE`, `CREATE INDEX`, `CREATE [OR REPLACE] FUNCTION` y `CREATE TRIGGER`, todos sobre objetos nuevos. No hay `ALTER` sobre tablas existentes.

Columnas de `agentes_wazuh`: `id` (UUID, `gen_random_uuid()`), `organizacion_id`, `fuente_id`, `activo_id` (opcional), `wazuh_agent_id` (nullable, patrón `[A-Za-z0-9._-]{1,100}`), `nombre_equipo` (obligatorio, informativo), `estado_vinculacion`, `estado_conexion`, `solicitado_por`, `solicitado_at`, `aprobado_por`, `aprobado_at`, `ultima_conexion_at`, `revocado_por`, `revocado_at` (también registra el rechazo), `motivo_revocacion`, `created_at`, `updated_at`, `version`.

## 3. Claves foráneas

Todas son **compuestas** con `organizacion_id`, de modo que solo pueden apuntar a filas de la misma organización:

| Columna | Referencia | Acción al borrar |
|---|---|---|
| `organizacion_id` | `organizaciones(id)` | RESTRICT |
| `(organizacion_id, fuente_id)` | `fuentes_integracion(organizacion_id, id)` | RESTRICT |
| `(organizacion_id, activo_id)` | `activos(organizacion_id, id)` | RESTRICT |
| `(organizacion_id, solicitado_por)` | `usuarios(organizacion_id, id)` | RESTRICT |
| `(organizacion_id, aprobado_por)` | `usuarios(organizacion_id, id)` | RESTRICT |
| `(organizacion_id, revocado_por)` | `usuarios(organizacion_id, id)` | RESTRICT |

Clave única adicional: `uq_agentes_wazuh_tenant_id (organizacion_id, id)`.

Las claves referenciadas `(organizacion_id, id)` existen en `fuentes_integracion`, `activos` y `usuarios` del esquema V1. Esto lo ejecuta la prueba sobre una base temporal con V1–V3 (POR VERIFICAR en la base real; no se ha comprobado en `Incidesec_test`).

## 4. Índices

| Índice | Definición | Propósito |
|---|---|---|
| `ux_agentes_wazuh_vigente` | Único parcial `(fuente_id, wazuh_agent_id)` con `wazuh_agent_id IS NOT NULL AND estado_vinculacion IN ('SOLICITADO','APROBADO')` | Un agente vigente solo puede registrarse una vez por fuente. No impide el mismo agente en fuentes distintas ni en otras organizaciones. |
| `ix_agentes_wazuh_estado` | `(organizacion_id, estado_vinculacion, created_at DESC)` | Listado de pendientes. |
| `ix_agentes_wazuh_fuente` | `(organizacion_id, fuente_id)` | Agentes de una fuente. |
| `ix_agentes_wazuh_activo` | `(organizacion_id, activo_id)` parcial `WHERE activo_id IS NOT NULL` | Búsqueda por activo. |

## 5. CHECKs de coherencia

| Estado | Exige |
|---|---|
| `SOLICITADO` | Sin aprobador ni revocador (`aprobado_*` y `revocado_*` nulos). |
| `APROBADO` | `wazuh_agent_id` no nulo; `aprobado_por` y `aprobado_at`; sin `revocado_*`. |
| `RECHAZADO` | Sin aprobador; `revocado_por` y `revocado_at` (quien rechazó); `motivo_revocacion` no vacío. |
| `REVOCADO` | Conserva `aprobado_*`; `revocado_por`, `revocado_at` y `motivo_revocacion` no vacío. |
| Global | `revocado_at >= solicitado_at`; `aprobado_at >= solicitado_at`; `estado_conexion` `CONECTADO` o `DESCONECTADO` exige `ultima_conexion_at`. |

Además: `version >= 0`, `nombre_equipo` no vacío, `wazuh_agent_id` con patrón y los dominios de ambos estados.

**Límite de los CHECK:** comprueban la forma de cada fila, no la transición entre estados. Ver §6 y §10.

## 6. Triggers y funciones

| Trigger | Función | Efecto |
|---|---|---|
| `trg_agentes_wazuh_updated` (BEFORE UPDATE) | `fn_actualizar_updated_at()` (existente en V1) | Actualiza `updated_at`. |
| `trg_validar_agente_wazuh` (BEFORE INSERT OR UPDATE OF `organizacion_id`, `fuente_id`) | `fn_validar_agente_wazuh()` (nueva) | La fuente debe ser de tipo `WAZUH`; si no, excepción. |
| `trg_proteger_agente_wazuh` (BEFORE UPDATE OR DELETE) | `fn_proteger_agente_wazuh()` (nueva) | `DELETE` siempre falla. Un `RECHAZADO` o `REVOCADO` no cambia de estado, `wazuh_agent_id`, `fuente_id` ni organización. Un `APROBADO` no cambia `wazuh_agent_id`, `fuente_id` ni organización. |

## 7. Pruebas realizadas (solo base temporal)

Clase: `AgentesWazuhMigracionIT` (`@Tag("integration")`). Crea una base `incidesec_fw_it_*` en el mismo servidor, aplica V1–V3 con Flyway y después V5; al final la elimina (`DROP DATABASE ... WITH (FORCE)`). No toca `incidesec_dev` ni `Incidesec_test`.

| Prueba | Qué verifica |
|---|---|
| `admiteSolicitudesPendientesSinIdTecnicoYConActivoPropio` | Solicitud sin id técnico; activo propio opcional. |
| `noPermiteAsociacionesCruzadasEntreOrganizaciones` | FK compuestas rechazan referencias cruzadas. |
| `laFuenteDebeSerDeTipoWazuh` | Trigger de tipo de fuente. |
| `evitaDuplicadosVigentesPorFuenteYAgentePeroNoEntreFuentesNiOrganizaciones` | Índice único parcial. |
| `cicloDeVidaCoherenteYTrazableConAprobacionYRevocacion` | CHECKs y protección de `APROBADO` y `REVOCADO`; `DELETE` rechazado. |
| `laConexionConocidaExigeFechaYNoImplicaAprobacion` | CHECK de `estado_conexion`. |
| `noHayColumnasParaSecretosYElRollbackLaElimina` | Ausencia de columnas de secretos; el rollback elimina la tabla. |

Resultado final (2026-11-10): **8 de 8, 0 fallos**, en la regresión de 293 pruebas (`mvn -B -ntp verify -Pintegracion`, BUILD SUCCESS).

**D1 CERRADA:** el documentador detectó que un `APROBADO` podía volver a `SOLICITADO` o pasar a `RECHAZADO`. `fn_proteger_agente_wazuh` ahora valida las transiciones en la base (solo `SOLICITADO`→`APROBADO`|`RECHAZADO` y `APROBADO`→`REVOCADO`) y no deja reescribir `aprobado_por`/`aprobado_at`. Cubierto por `AgentesWazuhMigracionIT` (8 pruebas, base temporal). D3 queda parcialmente resuelta por lo mismo.

Puntos que la confirmación debe cubrir:
- Las pruebas se omiten (no fallan) si faltan las variables `INCIDESEC_TEST_DB_*` (`assumeTrue`). Confirmar que aparecen como ejecutadas y **no como omitidas** (POR VERIFICAR).
- La prueba necesita permiso para `CREATE DATABASE` y `DROP DATABASE` en el servidor de pruebas.

## 8. Compatibilidad con `activos.wazuh_agent_id`

- La columna `activos.wazuh_agent_id` (VARCHAR(100), índice `ix_activos_wazuh_agent` en V1) **no se modifica, no se borra ni se migra**. Queda como dato informativo, como indica el propio DDL.
- No hay sincronización entre `activos.wazuh_agent_id` y `agentes_wazuh`. Un activo puede tener un id de agente que no existe en `agentes_wazuh`, y viceversa. Esto es esperado en esta etapa, pero debe documentarse en la interfaz que se construya.
- La referencia canónica para decidir si un agente está vinculado es `agentes_wazuh` con `estado_vinculacion = 'APROBADO'`.
- El campo `activo_id` de `agentes_wazuh` es opcional. Si se usa, la relación entre activo y agente se hace en la nueva tabla y no en `activos`.

## 9. Reversibilidad

`V5__agentes_wazuh_ROLLBACK.sql`:
```sql
DROP TABLE IF EXISTS agentes_wazuh;
DROP FUNCTION IF EXISTS fn_validar_agente_wazuh();
DROP FUNCTION IF EXISTS fn_proteger_agente_wazuh();
```

- **Destruye todos los registros de agentes.** El propio archivo lo advierte: solo con respaldo previo verificable.
- No altera ninguna otra tabla, así que no hay efectos colaterales sobre `activos`, `fuentes_integracion` ni `usuarios`.
- Después de aplicar V5 y crear datos, el rollback no es reversible sin respaldo.
- Si se decide aplicar V5 sobre `Incidesec_test`, debe existir un respaldo verificable fuera del repositorio antes de ejecutarla (`docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md`).

## 10. Discrepancias encontradas (abiertas)

**D1 (CERRADA el 2026-11-10: `fn_proteger_agente_wazuh` ya valida las transiciones y la aprobación registrada; probado en `AgentesWazuhMigracionIT`; el texto que sigue es el hallazgo original).** **La identidad aprobada no es inmutable en el estado ni en el aprobador.** El encabezado de V5 dice «identidad aprobada inmutable». El trigger `trg_proteger_agente_wazuh` impide cambiar `wazuh_agent_id`, `fuente_id` y la organización de un `APROBADO`, pero **no impide** cambiar su `estado_vinculacion` a `SOLICITADO` o `RECHAZADO`. Esas transiciones satisfacen los CHECK porque al hacerlas basta con poner `aprobado_por` y `aprobado_at` a nulo (y, para `RECHAZADO`, rellenar `revocado_por`, `revocado_at` y `motivo_revocacion`). El resultado sería que la trazabilidad de la aprobación se borra. Según la lectura del SQL, es posible; la prueba `cicloDeVidaCoherenteYTrazableConAprobacionYRevocacion` no lo intenta. **POR VERIFICAR en base temporal**, y decidir la corrección antes de aplicar (por ejemplo, un `APROBADO` solo puede pasar a `REVOCADO`).

**D2. No se exige que el aprobador sea distinto del solicitante.** El DDL no impide que el mismo usuario solicite y apruebe. Es una decisión de gobernanza del estudiante (regla de «doble control»), no un error técnico.

**D3 (RESUELTA 2026-11-10 por `trg_validar_agente_wazuh`; hallazgo original:) Las transiciones de estado no se validan en la base de datos.** Los CHECK validan cada fila. Que `SOLICITADO` pase a `APROBADO`, o `APROBADO` a `REVOCADO`, depende de la capa de aplicación, que aún no existe. Hasta entonces, cualquier cliente con acceso directo a la base puede saltar transiciones (ver D1).

**D4. Límite del modelo: un Manager compartido.** Dos fuentes de organizaciones distintas que apunten al mismo Manager físico no se detectan. No hay tabla `instancia_wazuh` y la unicidad es por fuente. Ya está en `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md` §3 y en D-C4-05.

**D5. La propuesta no está en Flyway.** `ddl-auto=validate` no comprueba esta tabla (no hay entidad JPA). Una vez aplicada, la tabla solo la comprobarían las pruebas de integración.

## 11. Orden respecto a V4

- **V4** (`backend/sql/propuestas/V4__credenciales_fuente.sql`) crea `credenciales_fuente` (D-C2-01). Su procedimiento de aplicación tiene dos opciones pendientes de decisión (A: adoptar Flyway con baseline; C: aplicación manual con Flyway apagado). Ver `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md`.
- **V5 no depende de V4.** Solo usa `fuentes_integracion`, `activos`, `usuarios` y `organizaciones` de V1. Puede aplicarse antes o después de V4 desde el punto de vista de las claves.
- **Orden de versionado propuesto:** V4 y después V5. Así el número de versión sigue el orden de aprobación.
- **Riesgo de Flyway (POR VERIFICAR):** si se adopta Flyway y V5 se aplica antes que V4, una V4 posterior queda como migración «no aplicada con versión menor» y, por defecto, Flyway la rechaza en validación. Si se decide la opción A, hay que fijar el orden antes de aplicar nada, o usar `outOfOrder` de forma explícita. Esta decisión no está tomada.

## 12. Qué debe autorizar el usuario

1. Si la tabla `agentes_wazuh` se crea en `Incidesec_test` (no en `incidesec_dev`), y cuándo.
2. El respaldo verificable de `Incidesec_test` fuera del repositorio, previo a cualquier DDL.
3. El modelo de identidad y ciclo de vida de §1 y §5, incluida la corrección de D1 y la decisión sobre D2.
4. Si V5 se incorpora a `db/migration` (Flyway) o se aplica manualmente con Flyway apagado, junto con la decisión de V4.
5. Que `activos.wazuh_agent_id` siga siendo solo informativo (§8).
6. Que el límite D4 se acepte, o se pida una instancia Wazuh compartida explícita antes de cualquier PULL.
7. Que la capa de servicio, la API y los permisos `AGENTES_*` se construyan en un hito posterior. **Esta propuesta no crea nada de eso.**

## 13. Estado resumido

- Diseño SQL: DISEÑADO (V5 y rollback).
- Prueba en base temporal: PROBADO (7 pruebas comunicadas, 0 fallos; no reejecutadas por el documentador).
- Aplicación: APLICADA en `Incidesec_test` (2026-11-10, estrategia C); `incidesec_dev` no.
- Capa de aplicación (servicio y API en backend): IMPLEMENTADA. Permisos `AGENTES_*` en el catálogo; su concesión a los ADMIN de laboratorio NO ejecutada (`conceder_permisos_integraciones_lab.sql`). Frontend: NO EXISTE.
- Validación: NO VALIDADO.
