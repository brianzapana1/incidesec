# 08_AGENTES — Inventario y responsabilidades

> Verificado el 2026-11-25 con el código fuente de `main` (`b4b71e8`) y con `javap -p` sobre `backend/target/classes` (clases del 2026-11-17 20:48, más recientes que las fuentes del 2026-11-13). Líneas contadas con `wc -l` y `cat -n`.

## 1. Archivos de producción (4 archivos, 447 líneas)

| # | Archivo (`backend/src/main/java/com/incidesec/backend/agentes/`) | Líneas | Tipos | Métodos y constructores explícitos | Capa | Responsabilidad | Documento |
|---|---|---:|---|---:|---|---|---|
| 1 | `repositorio/AgenteRepositorio.java` | 145 | clase `@Repository` | 17 | repositorio | SQL a mano con `JdbcTemplate` sobre `agentes_wazuh`; lectura auxiliar de `fuentes_integracion` y `activos`; bloqueos (`FOR UPDATE` y *advisory lock*); detección de V5 | `ARCHIVOS/01_REPOSITORIO.md` |
| 2 | `servicio/AgenteService.java` | 177 | clase `@Service` | 10 | servicio | Reglas del ciclo de vida, A1 (agente asignado por el operador), reautenticación, auditoría, `503` sin V5 | `ARCHIVOS/02_SERVICIO.md` |
| 3 | `web/AgenteController.java` | 84 | clase `@RestController` | 8 | web | 7 endpoints `/api/integraciones/agentes-wazuh`, `@PreAuthorize` y `@Valid` | `ARCHIVOS/03_CONTROLADOR.md` |
| 4 | `web/dto/AgenteDtos.java` | 41 | clase contenedora `final` y 6 records | 1 | web/dto | Contrato JSON con Bean Validation | `ARCHIVOS/04_DTOS.md` |
| | **Total** | **447** | **10 tipos** | **36** | | | |

**Criterio de recuento** (el mismo que `../02_ORGANIZACIONES/01_INVENTARIO_Y_RESPONSABILIDADES.md` y `../01_SEGURIDAD/06_INDICE_METODOS_Y_COBERTURA.md`):
- **cuentan** los constructores y métodos escritos en el código (públicos y privados, estáticos o no);
- **no cuentan**, pero se explican dentro del método o tipo que los contiene:
  - los **miembros implícitos** de los 6 records: 6 constructores canónicos, 26 accesores y 18 métodos `toString`, `hashCode` y `equals` (los genera el compilador; `javap` los muestra);
  - las **10 lambdas sintéticas** (`lambda$static$0` y `lambda$endpointsVigentes$1` en el repositorio; `lambda$exigirAsignado$0/$1`, `lambda$obtener$2`, `lambda$solicitar$3`, `lambda$aprobar$4`, `lambda$rechazar$5`, `lambda$revocar$6` y `lambda$fijarActivo$7` en el servicio);
  - el **inicializador estático** `static {}` de `AgenteRepositorio`, que asigna `SELECT` y `MAPA` (se documenta como elemento propio en `ARCHIVOS/01` §0.2, pero no es un método escrito).

**10 tipos:**
1. `AgenteRepositorio`;
2. `AgenteService`;
3. `AgenteController`;
4. `AgenteDtos`;
5. `AgenteDtos.SolicitarRequest`;
6. `AgenteDtos.AprobarRequest`;
7. `AgenteDtos.RechazarRequest`;
8. `AgenteDtos.RevocarRequest`;
9. `AgenteDtos.ActivoRequest`;
10. `AgenteDtos.AgenteResponse`.

No hay entidades JPA, interfaces, enums ni clases anónimas en el paquete. Los estados son **cadenas** (`"SOLICITADO"`…), no un `enum` de Java: la lista cerrada la imponen el `CHECK` de la base y `Set.of(...)` en `AgenteService.listar` (H-AGE-08).

## 2. Por qué cada archivo está en su carpeta

| Carpeta | Regla del proyecto (`CLAUDE.md`, «Arquitectura») | Consecuencia en este módulo |
|---|---|---|
| `repositorio/` | Acceso a datos JPA o JDBC | Todo el SQL está aquí, salvo el que lanzan los triggers de la base |
| `servicio/` | Lógica transaccional; nada de lógica en controladores | `AgenteService` es el único con `@Transactional` y el único que decide errores de negocio |
| `web/` | Controladores REST; valida entrada y autoriza | `AgenteController` solo traduce HTTP y aplica `@PreAuthorize` |
| `web/dto/` | DTO (records); las entidades nunca salen por la API | No hay entidad: `AgenteResponse` sale directamente del `RowMapper` (H-AGE-02) |

## 3. Tabla y objetos de base de datos

| Objeto | Definición | Quién lo usa |
|---|---|---|
| Tabla `agentes_wazuh` (19 columnas) | `backend/sql/propuestas/V5__agentes_wazuh.sql` (también en `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`, «PARTE 4», y en `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`) | `AgenteRepositorio` (lectura y escritura); `FuenteRepositorio.wazuhProgramables` (lectura, `EXISTS`) |
| Índice único parcial `ux_agentes_wazuh_vigente (fuente_id, wazuh_agent_id)` | Solo filas con id técnico y estado `SOLICITADO` o `APROBADO` | Lo dispara `insertar` y `aprobar` → `DuplicateKeyException` → `409 AGENTE_DUPLICADO` |
| Índices `ix_agentes_wazuh_estado`, `ix_agentes_wazuh_fuente` y `ix_agentes_wazuh_activo` | Acceso por organización y estado, fuente o activo | `listar`, `contar`, `endpointsVigentes` (POR_VERIFICAR: el plan real no se midió) |
| Trigger `trg_agentes_wazuh_updated` | `fn_actualizar_updated_at()` (de V1) | Cada `UPDATE` |
| Trigger `trg_validar_agente_wazuh` → `fn_validar_agente_wazuh()` | La fuente debe ser de tipo `WAZUH` | `INSERT` y `UPDATE OF organizacion_id, fuente_id` |
| Trigger `trg_proteger_agente_wazuh` → `fn_proteger_agente_wazuh()` | Sin `DELETE`; transiciones válidas; estados terminales y aprobación inmutables | `UPDATE` y `DELETE` |
| Rollback `V5__agentes_wazuh_ROLLBACK.sql` | `DROP TABLE` y las 2 funciones | Solo `AgentesWazuhMigracionIT`, en una base temporal |
| Privilegios | `REVOKE DELETE ON … agentes_wazuh FROM incidesec_app` | `backend/sql/privilegios_minimos_aplicacion.sql` (línea 34) y `docs/sql/BASE DE DATOS FINAL 48 TABLAS/06_ROL_APLICACION.sql` (línea 29) |

Tablas **ajenas** que el módulo lee por SQL: `fuentes_integracion` (`endpointsVigentes`) y `activos` (`existeActivo`). Detalle en `ARCHIVOS/05_SQL_V5_AGENTES_WAZUH.md`.

## 4. Permisos

| Permiso (`seguridad/Permisos.java`, líneas 50–53) | Autoridad Spring | Endpoints | Alta en el catálogo |
|---|---|---|---|
| `AGENTES_LEER` | `PERM_AGENTES_LEER` | `GET /` y `GET /{id}`; también la ruta del frontend y la pantalla `AGENTES` de la IA (`ia/servicio/Pantalla.java`, línea 28) | `backend/sql/reconstruccion/01_DATOS_MAESTROS.sql` (línea 48); `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` |
| `AGENTES_SOLICITAR` | `PERM_AGENTES_SOLICITAR` | `POST /` y `PUT /{id}/activo` | Ídem (línea 49) |
| `AGENTES_APROBAR` | `PERM_AGENTES_APROBAR` | `POST /{id}/aprobar`, `/rechazar` y `/revocar` | Ídem (línea 50) |

## 5. Configuración

El paquete **no lee ninguna propiedad**. Sus dependencias sí:
- `incidesec.integraciones.wazuh.asignaciones` (vacío por defecto) construye `AsignacionesWazuh` en `WazuhPullConfig.asignacionesWazuh` (línea 55): sin asignaciones, **ningún** agente de una fuente con endpoint se puede solicitar con id ni aprobar, salvo instancia `DEDICADA_VERIFICADA` (`MultiempresaWazuhIT`, comentario «Con el bean real (sin asignaciones del operador) ningun ADMIN puede aprobar…»);
- el límite de reautenticación (`maxIntentosReautenticacion`) de `PoliticaAutenticacionService`.

## 6. Frontend que consume el módulo

| Archivo (`frontend/src/`) | Líneas | Papel | Documento |
|---|---:|---|---|
| `features/agentes/api/agentesApi.ts` | 32 | Tipos `Agente`, `PaginaAgentes`, `EstadoVinculacion`; 5 llamadas HTTP (`listar`, `solicitar`, `aprobar`, `rechazar`, `revocar`) | `ARCHIVOS/06_FRONTEND.md` §1 |
| `features/agentes/hooks/useAgentes.ts` | 10 | `useAgentes` (consulta) y `useAccionAgente` (mutación que invalida `['agentes']`) | `ARCHIVOS/06` §2 |
| `features/agentes/pages/AgentesPage.tsx` | 170 | Formulario de solicitud, lista filtrable y formulario de confirmación | `ARCHIVOS/06` §3 |
| `app/routes.tsx` (línea 52) | — | Ruta `integraciones/agentes` con `RequirePermission permiso="AGENTES_LEER"` | `ARCHIVOS/06` §4 |
| `features/shell/navigation.ts` (línea 27) | — | Entrada de menú `agents`, sección `administracion` | `ARCHIVOS/06` §4 |

El frontend **no** usa `GET /{id}` ni `PUT /{id}/activo` (H-AGE-09).

## 7. Pruebas existentes (no ejecutadas en esta tarea)

| Archivo | Tipo | Casos | Documento |
|---|---|---:|---|
| `backend/src/test/java/com/incidesec/backend/agentes/AgenteServiceTest.java` | Unitaria (`*Test`, Mockito, sin PostgreSQL) | 9 | `ARCHIVOS/07_PRUEBAS.md` §1 |
| `backend/src/test/java/com/incidesec/backend/agentes/AgentesIT.java` | Integración HTTP (MockMvc contra `Incidesec_test`; se omite si no hay V5) | 6 | `ARCHIVOS/07` §2 |
| `backend/src/test/java/com/incidesec/backend/AgentesWazuhMigracionIT.java` | Integración de la migración en una base **temporal** `incidesec_fw_it_*` | 8 | `ARCHIVOS/07` §3 |
| `frontend/src/features/agentes/agentes.test.tsx` | Vitest + Testing Library con `fetch` simulado | 4 | `ARCHIVOS/07` §4 |
| `integraciones/ColectorIngestaIT`, `servicio/MultiempresaWazuhIT`, `servicio/VerificacionWazuhIT` y `servicio/WazuhPullIT` | Integración del bloque 07 que ejercitan `AgenteService` o `AgenteRepositorio` | (citadas) | `ARCHIVOS/07` §5 y `../07_INTEGRACIONES/ARCHIVOS/12_PRUEBAS.md` |

Postman: carpeta «Agentes Wazuh» de `backend/postman/IncideSec.postman_collection.json` (líneas ~6900–7480), declarada en su nombre como «preparada, NO ejecutada con Newman».

## 8. Cierre para la defensa

**Explicación oral (~1 minuto).** «El módulo tiene cuatro archivos y respeta las capas: el controlador recibe HTTP y autoriza, el servicio decide y es transaccional, el repositorio escribe SQL con `JdbcTemplate` y los DTO son records. No hay entidad JPA porque la tabla V5 se aplicó con una estrategia controlada y puede no existir; por eso el repositorio pregunta a PostgreSQL si la tabla existe. Hay 10 tipos y 36 métodos y constructores escritos, verificados con `javap`. Tres permisos separan leer, solicitar y aprobar, y la pantalla del frontend los respeta, aunque quien decide es el backend.»

**Preguntas difíciles.**
1. *¿Por qué no hay una entidad `AgenteWazuh` con JPA?* Con `ddl-auto=validate`, una entidad sobre una tabla ausente impediría arrancar en una base sin V5 (como `incidesec_dev`). Con `JdbcTemplate` el arranque no depende de la tabla, y `disponible()` lo resuelve en tiempo de ejecución con `503`. **POR_VERIFICAR:** que esa fuera la razón explícita; el código solo dice «puede NO existir en la base» (Javadoc del repositorio, línea 16).
2. *¿Cuántos métodos tiene `AgenteResponse`?* Ninguno explícito; 16 accesores, 1 constructor canónico y `toString`, `hashCode` y `equals` implícitos.
3. *¿Quién da de alta los permisos `AGENTES_*`?* Los scripts SQL de datos maestros y de laboratorio; el código solo los declara como constantes.

**Errores conceptuales a evitar.**
- Contar los accesores de los records como métodos escritos.
- Decir que el estado es un `enum` Java.
- Afirmar que las pruebas se ejecutaron en esta tarea.
