# 08_AGENTES — SQL de la tabla `agentes_wazuh` (V5) y su rollback

> Código: `backend/sql/propuestas/V5__agentes_wazuh.sql` (107 líneas) y `backend/sql/propuestas/V5__agentes_wazuh_ROLLBACK.sql` (4 líneas). Verificado el 2026-11-25 en `b4b71e8`. La misma definición está en `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` («PARTE 4: V5 agentes_wazuh», desde la línea 1335) y, como volcado, en `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql` (líneas 140–443 y siguientes). **No** se comparó carácter a carácter con esos dos archivos: POR_VERIFICAR que no haya diferencias.
>
> **Estado:** aplicada en `Incidesec_test` por la estrategia C el 2026-11-10 (`CLAUDE.md`); **no** está en `db/migration` (Flyway apagado); no aplicada en `incidesec_dev`. La cabecera del archivo todavía dice «PROPUESTA (NO APLICADA…)» (H-AGE-03). Esta tarea no ejecutó SQL.

## 0. Dónde vive y por qué

- `backend/sql/propuestas/`: la regla del proyecto dice que las migraciones son scripts controlados, **nunca ejecutados por la aplicación**, con aprobación explícita y respaldo (`CLAUDE.md`, «Base de datos»). V4 y V5 se aplicaron a mano desde esta carpeta.
- La aplicación **no depende** de que exista: `AgenteRepositorio.disponible()` lo comprueba en cada petición.
- Comentarios de cabecera (líneas 1–6): identidad confiable `(fuente_id, wazuh_agent_id)` con vinculación `APROBADO`; nombre, *hostname*, IP, dominio o grupo son informativos; la tabla **no** guarda claves de inscripción, contraseñas ni tokens.

## 1. `CREATE TABLE agentes_wazuh` (líneas 8–48)

### 1.1 Columnas (19)

| Columna | Tipo y restricción | Significado | Lo escribe |
|---|---|---|---|
| `id` | `UUID PRIMARY KEY DEFAULT gen_random_uuid()` | Identificador interno | La base |
| `organizacion_id` | `UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT` | Organización dueña | `insertar` |
| `fuente_id` | `UUID NOT NULL` + FK compuesta | Fuente `WAZUH` | `insertar` |
| `activo_id` | `UUID` + FK compuesta | Activo del inventario | `insertar`, `fijarActivo` |
| `wazuh_agent_id` | `VARCHAR(100)`, `CHECK (NULL o ~ '^[A-Za-z0-9._-]{1,100}$')` | Id técnico dentro de la fuente; `NULL` hasta la inscripción | `insertar`, `aprobar` |
| `nombre_equipo` | `VARCHAR(200) NOT NULL CHECK (btrim(nombre_equipo) <> '')` | Informativo | `insertar` |
| `estado_vinculacion` | `VARCHAR(12) NOT NULL DEFAULT 'SOLICITADO' CHECK (IN 4 valores)` | Decisión administrativa | `aprobar`, `rechazar`, `revocar` |
| `estado_conexion` | `VARCHAR(15) NOT NULL DEFAULT 'DESCONOCIDO' CHECK (IN 'DESCONOCIDO','NUNCA_CONECTADO','CONECTADO','DESCONECTADO')` | Último estado técnico **conocido**; no implica aprobación | `registrarConexion` |
| `solicitado_por` | `UUID NOT NULL` + FK compuesta a `usuarios` | Solicitante | `insertar` |
| `solicitado_at` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | — | La base |
| `aprobado_por`, `aprobado_at` | `UUID` + FK compuesta; `TIMESTAMPTZ` | Aprobación | `aprobar` |
| `ultima_conexion_at` | `TIMESTAMPTZ` | — | `registrarConexion` |
| `revocado_por`, `revocado_at` | `UUID` + FK compuesta; `TIMESTAMPTZ` | **También** quien rechazó (comentario, línea 24) | `rechazar`, `revocar` |
| `motivo_revocacion` | `TEXT` | Motivo de rechazo o revocación | `rechazar`, `revocar` |
| `created_at`, `updated_at` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | `updated_at` lo mantiene el trigger | La base |
| `version` | `INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0)` | Contador de cambios | `aprobar`, `rechazar`, `revocar`, `fijarActivo` (`+1`) |

### 1.2 Restricciones de tabla

| Líneas | Restricción | Qué garantiza |
|---:|---|---|
| 30 | `CONSTRAINT uq_agentes_wazuh_tenant_id UNIQUE (organizacion_id, id)` | Permite que **otras** tablas referencien `(organizacion_id, id)` con una FK compuesta (patrón multiorganización del esquema) |
| 31 | `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT` | **FK compuesta**: la fuente es de la **misma** organización. Probado: `AgentesIT.aislamiento…` (un `INSERT` directo con fuente de A y organización B falla) |
| 32 | `(organizacion_id, activo_id) → activos` | Activo de la misma organización (`NULL` no se comprueba) |
| 33–35 | `(organizacion_id, solicitado_por | aprobado_por | revocado_por) → usuarios` | Ningún usuario de otra organización solicita, aprueba ni cierra |
| 37 | `CHECK` de `SOLICITADO` | Sin `aprobado_*` ni `revocado_*` |
| 38–39 | `CHECK` de `APROBADO` | Con `wazuh_agent_id`, `aprobado_por` y `aprobado_at`; sin `revocado_*` |
| 40–41 | `CHECK` de `RECHAZADO` | Sin `aprobado_*`; con `revocado_por`, `revocado_at` y motivo no vacío (`btrim(coalesce(motivo_revocacion, '')) <> ''`) |
| 42–43 | `CHECK` de `REVOCADO` | Con `aprobado_*` **y** `revocado_*` y motivo no vacío |
| 44–45 | `revocado_at >= solicitado_at`, `aprobado_at >= solicitado_at` | Coherencia temporal |
| 47 | `CHECK (estado_conexion NOT IN ('CONECTADO','DESCONECTADO') OR ultima_conexion_at IS NOT NULL)` | «Una conexión conocida exige su fecha; nunca se inventa» |

**Patrón de los `CHECK` por estado:** `estado <> 'X' OR (condiciones)` se lee «si el estado es X, entonces deben cumplirse las condiciones» (implicación lógica escrita como disyunción).

## 2. Índices (líneas 50–55)

| Índice | Definición | Para qué |
|---|---|---|
| `ux_agentes_wazuh_vigente` | `UNIQUE (fuente_id, wazuh_agent_id) WHERE wazuh_agent_id IS NOT NULL AND estado_vinculacion IN ('SOLICITADO','APROBADO')` | **Índice único parcial**: un agente vigente una sola vez por fuente; las filas terminales no cuentan, así que el historial se conserva y se puede volver a solicitar. Varios pendientes sin id no chocan |
| `ix_agentes_wazuh_estado` | `(organizacion_id, estado_vinculacion, created_at DESC)` | Listado por estado, más reciente primero (`listar`) |
| `ix_agentes_wazuh_fuente` | `(organizacion_id, fuente_id)` | Filtro por fuente y `JOIN` de `endpointsVigentes` |
| `ix_agentes_wazuh_activo` | `(organizacion_id, activo_id) WHERE activo_id IS NOT NULL` | Búsquedas por activo (POR_VERIFICAR: ningún SQL del backend filtra hoy por `activo_id`) |

El índice único es **por fuente y no por organización ni por instancia**: el mismo `001` en dos fuentes es válido (`AgentesIT.laFuenteDebeSerWazuh…`, `AgentesWazuhMigracionIT.evitaDuplicadosVigentes…`). La unicidad por **instancia** la impone el servicio (`exigirAsignado`), no la base.

## 3. Triggers y funciones (líneas 57–107)

### 3.1 `trg_agentes_wazuh_updated` (líneas 57–58)

`BEFORE UPDATE … FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`: la función de V1 (`V1__esquema_integrado_39_tablas.sql`, líneas 389–395) hace `NEW.updated_at := now(); RETURN NEW;` en cada `UPDATE`.

### 3.2 `fn_validar_agente_wazuh()` y `trg_validar_agente_wazuh` (líneas 60–74)

- **A.** Función PL/pgSQL `RETURNS trigger`; trigger `BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id`.
- **B.** La fuente debe ser de tipo `WAZUH` (la FK compuesta ya garantiza la organización).
- **D.** `SELECT tipo INTO v_tipo FROM fuentes_integracion WHERE organizacion_id = NEW.organizacion_id AND id = NEW.fuente_id`; si `v_tipo IS DISTINCT FROM 'WAZUH'` → `RAISE EXCEPTION 'Un agente Wazuh requiere una fuente de tipo WAZUH (fuente % es %)'`. `IS DISTINCT FROM` trata `NULL` como un valor: si la fuente no existiera, `v_tipo` sería `NULL` y también fallaría.
- **F.** `RETURN NEW` (fila sin cambios).
- **I.** `AgentesWazuhMigracionIT.laFuenteDebeSerDeTipoWazuh` (fuente `CORREO` → error).
- **J.** «¿Por qué `UPDATE OF organizacion_id, fuente_id`?» Para no ejecutar la consulta en cada `UPDATE`, solo cuando cambia la fuente.

### 3.3 `fn_proteger_agente_wazuh()` y `trg_proteger_agente_wazuh` (líneas 76–107)

- **A.** Función PL/pgSQL; trigger `BEFORE UPDATE OR DELETE FOR EACH ROW`.
- **B.** Historial inmutable y máquina de estados en la base.
- **D. Cinco comprobaciones en orden (el `DELETE` y cuatro sobre el `UPDATE`):**
  1. `TG_OP = 'DELETE'` → `RAISE EXCEPTION 'agentes_wazuh conserva el historial: no se permite DELETE'`;
  2. si `OLD.estado_vinculacion` es `RECHAZADO` o `REVOCADO` y cambia el estado, el id técnico, la fuente o la organización → `'Un agente % no puede modificarse: cree una nueva solicitud'` (sí permite cambiar `nombre_equipo`, `activo_id` y `estado_conexion`);
  3. si cambia el estado y la transición no es `SOLICITADO → APROBADO | RECHAZADO` ni `APROBADO → REVOCADO` → `'Transicion no permitida: % -> %'`;
  4. si `OLD.aprobado_por` no es `NULL` y cambia `aprobado_por` o `aprobado_at` → `'La aprobacion registrada no puede modificarse'`;
  5. si `OLD` es `APROBADO` y cambia el id técnico, la fuente o la organización → `'La identidad de un agente aprobado no puede cambiar: revoque y solicite de nuevo'`.
- **F.** `RETURN NEW` si todo es válido; en un `DELETE` nunca se llega a devolver (siempre lanza).
- **I.** `AgentesWazuhMigracionIT.cicloDeVidaCoherenteYTrazableConAprobacionYRevocacion` (10 operaciones rechazadas y 4 aceptadas), `unaSolicitudNoSeRevocaSinAprobarseSoloSeRechaza`; `AgentesIT.cicloCompleto…` (`UPDATE … 'APROBADO'` sobre un `REVOCADO` y `DELETE` fallan).
- **J.** «Si la base ya lo impide, ¿por qué el servicio lo comprueba?» Para responder `409 ESTADO_INVALIDO` claro; el trigger es la red de seguridad (Javadoc de `AgenteRepositorio`, línea 17).


## 4. Rollback (`V5__agentes_wazuh_ROLLBACK.sql`, 4 líneas)

```sql
DROP TABLE IF EXISTS agentes_wazuh;
DROP FUNCTION IF EXISTS fn_validar_agente_wazuh();
DROP FUNCTION IF EXISTS fn_proteger_agente_wazuh();
```

- Comentario: «solo con respaldo previo; descarta TODOS los registros de agentes Wazuh».
- Borrar la tabla elimina también sus triggers e índices. No toca `fn_actualizar_updated_at` (es de V1).
- **I.** `AgentesWazuhMigracionIT.noHayColumnasParaSecretosYElRollbackLaElimina` (la tabla desaparece y `fuentes_integracion` sigue intacta), en una base temporal.
- **Operación destructiva:** este proyecto prohíbe ejecutarla sin aprobación explícita (`CLAUDE.md`, «Restricciones»).

## 5. SQL de otros archivos que toca la tabla

| Archivo | Línea | Sentencia |
|---|---:|---|
| `backend/sql/privilegios_minimos_aplicacion.sql` | 34 | `REVOKE DELETE ON credenciales_fuente, agentes_wazuh FROM incidesec_app;` (propuesta; el comentario de la línea 33 recuerda que el trigger ya lo impide) |
| `docs/sql/BASE DE DATOS FINAL 48 TABLAS/06_ROL_APLICACION.sql` | 29 | `REVOKE DELETE ON credenciales_fuente, agentes_wazuh, resultados_ia FROM incid…` |
| `integraciones/repositorio/FuenteRepositorio.java` (`wazuhProgramables`) | 86–87 | `EXISTS (SELECT 1 FROM agentes_wazuh g WHERE g.organizacion_id = f.organizacion_id AND g.fuente_id = f.id AND g.estado_vinculacion = 'APROBADO')` |
| `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` (tabla `activos`) | — | `activos.wazuh_agent_id` existe desde V1 y queda **informativa**; la referencia canónica es `agentes_wazuh` (`docs/estado/DECISIONES_TECNICAS.md` D-V5-05). El módulo no la lee |
| `docs/sql/verificacion/pruebas_triggers_SOLO_BASE_TEMPORAL.sql` | — | Pruebas de triggers en base temporal (no leído en esta tarea) |

## 6. Cierre para la defensa

**Explicación oral (~1 minuto).** «La tabla `agentes_wazuh` guarda cada vinculación con su historial completo. Las FK compuestas con `organizacion_id` impiden mezclar fuentes, activos o usuarios de otra organización. Los `CHECK` por estado obligan a que cada estado tenga sus columnas: un aprobado tiene aprobador, un rechazado tiene motivo. Un índice único parcial impide dos vinculaciones vigentes del mismo agente en la misma fuente, sin impedir volver a solicitar tras un rechazo. Dos triggers completan la protección: uno exige que la fuente sea Wazuh y otro impide borrar, reabrir estados finales o cambiar una aprobación.»

**Preguntas difíciles.**
1. *¿Por qué no se usa `ON DELETE CASCADE`?* Porque el historial de agentes es evidencia de auditoría; `RESTRICT` obliga a decidir antes de borrar una organización, una fuente o un usuario.
2. *¿Qué pasa si alguien hace `DELETE` directo con el usuario de la aplicación?* El trigger lo impide; con el `REVOKE` propuesto, ni siquiera tendría el privilegio.
3. *¿El índice parcial permite dos solicitudes sin id en la misma fuente?* Sí: la condición `wazuh_agent_id IS NOT NULL` las excluye (`AgentesWazuhMigracionIT.admiteSolicitudesPendientesSinIdTecnico…`).

**Errores conceptuales a evitar.**
- Decir que la migración la ejecuta la aplicación o Flyway: se aplicó a mano.
- Decir que la unicidad por instancia la impone la base: solo es por fuente.
- Confundir `revocado_por` con «solo revocaciones».
