# 05. Base de datos (modelo SQL integrado y migraciones)

Actualizado el 2026-11-18: V9 (liberación directa de correo) aplicada en `Incidesec_test` (48 tablas, 569 columnas, 31 triggers, 12 funciones, 37 permisos); `incidesec_staging` sin V9. Actualizado el 2026-11-16 (segunda parte): V8 (`ordenes_correo` y `credenciales_fuente.ambito`) aplicada en `Incidesec_test`; el catálogo vigente es de 48 tablas. Las cifras de V8 vienen del informe de aplicación y de la reconstrucción (`reconstruir-bd.ps1`), no se han reverificado aquí contra una base viva. Verificado el 2026-11-16 (HEAD `e1ba3a9`) leyendo y contando en los archivos SQL; **no se abrió ninguna conexión a PostgreSQL** ni se ejecutó ningún script. Lo que depende de una base viva (por ejemplo "`Incidesec_test` tiene 47 tablas") se cita de la documentación y se marca como no reverificado aquí.

## 1. Propósito

Describir cómo está definido el esquema de IncideSec, cómo se construyó por migraciones, cómo lo usa el backend (JPA y JDBC), qué garantías da la propia base (restricciones, triggers, aislamiento por organización) y cómo se reconstruye o se puebla.

## 2. Arquitectura

PostgreSQL es la única persistencia. El backend (Spring Boot) accede por dos vías:

- **JPA** (Spring Data) para las 12 tablas del núcleo con entidad: `ddl-auto=validate` (Hibernate solo comprueba, nunca crea ni altera).
- **JDBC** (`JdbcTemplate`) en repositorios escritos a mano (19 archivos de `backend/src/main/java` lo usan) para señales, integraciones, riesgos, IA, notificaciones, plataforma, agentes, etc.

```mermaid
flowchart TB
  UI[Frontend React] --> C[Controlador REST]
  C --> S[Servicio transaccional]
  S --> J[Repositorio JPA: 12 tablas con entidad]
  S --> D[Repositorio JDBC: resto de tablas]
  J --> PG[(PostgreSQL)]
  D --> PG
  PG --> T[Triggers y CHECK: auditoría inmutable, updated_at, validaciones]
```

## 3. Estructura de carpetas

```
backend/src/main/resources/db/migration/   V1 consolidado, V2, V3 (Flyway preparado y APAGADO)
backend/sql/propuestas/                    V4, V5, V6, V7 (+ ROLLBACK), aplicar_v4_v5_estrategia_c.psql, concesiones de permisos de laboratorio
backend/sql/reconstruccion/                00_INSTRUCCIONES.md, 02_DATOS_INICIALES_PROPUESTO.sql
backend/sql/riesgos/                       R01-R06 (modelo de riesgo 5x5, verificaciones)
backend/sql/organizacion/                  O01-O03 (permisos del laboratorio)
backend/sql/flyway/                        extraer_catalogo_SOLO_LECTURA.sql
backend/sql/V35, V36 (+ROLLBACK)           V35 obsoleta nunca aplicada; V36 (MFA y políticas) ya absorbida en V1
backend/scripts/aplicar-v6-v7.ps1, aplicar-sql.ps1, ensayo-*.ps1
docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql   instalación nueva (47 tablas)
docs/sql/BASE DE DATOS FINAL 48 TABLAS/                              carpeta final (2026-11-16): 01 esquema, 02 datos maestros, 03 bootstrap, 05 verificación, 06 rol de aplicación, README (04 pendiente)
docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql       versión previa (41)
docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md y der/*.puml   diccionario y DER
```

## 4. Qué representan 47 / 547 / 115 / 144 / 29

Cifras declaradas en `CLAUDE.md`, `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` (línea base congelada el 2026-11-13) y en el aviso final del script desde cero ("validado: 47 tablas, 547 columnas, 115 FK, 144 indices, 29 triggers").

| Magnitud | Qué cuenta | Verificación hecha aquí en los SQL |
|---|---|---|
| 47 tablas | Todas las tablas de `public` | `CREATE TABLE` en el script desde cero: **47**. Suma por migración: V1 39 + V4 1 + V5 1 + V6 5 + V7 1 = **47** ✔ |
| 29 triggers | Triggers de usuario | `CREATE TRIGGER` : V1 19 + V2 2 + V5 3 + V6 3 + V7 2 = **29**; el script desde cero también **29** ✔ |
| 115 FK | Claves foráneas (la mayoría compuestas `(organizacion_id, id)`) | Ocurrencias de `REFERENCES` en el script desde cero: **115** ✔ (V1 92 + V4 4 + V5 6 + V6 9 + V7 4 = 115) |
| 144 índices | Todo índice del catálogo, incluyendo los que respaldan PK y UNIQUE | Solo se pueden contar los `CREATE INDEX` explícitos (65 en el script). **No reproducible por conteo de texto**: 144 es la cuenta de `pg_index` y depende de PK/UNIQUE implícitos. Se toma de la documentación y de la verificación de catálogo del 2026-11-13 |
| 547 columnas | Columnas de todas las tablas | **No contadas aquí** (exigiría un analizador SQL). Cifra tomada del aviso del script y de `aplicar-v6-v7.ps1` (`FINAL = tablas=47 columnas=547 fk=115 ... indices=144 triggers=29`); el diccionario de 47 tablas es el detalle |

Conclusión: tablas, triggers y FK **coinciden por conteo** con lo declarado; índices y columnas se consideran vigentes por la documentación (no reverificado: ver sección 15). Discrepancias de texto: `backend/sql/README.md` conserva en párrafos antiguos "34 tablas / 39 tablas / 453 columnas" como historia; el estado vigente que aparece allí y en `CLAUDE.md` es 47/547/115/144/29. `CLAUDE.md` indica además que `incidesec_dev` sigue en 34 tablas (no verificado, no se consultó).

## 5. Migraciones reales

| Migración | Ubicación | Qué hace | Estado según la documentación |
|---|---|---|---|
| V1 `esquema_integrado_39_tablas` | `db/migration` | 39 tablas: núcleo, señales, correo, Wazuh, IA, notificaciones, retención, MFA y políticas (la forma final de V36). Incluye 19 triggers | Sin adoptar por Flyway en ninguna base; es la base del script desde cero |
| V2 `triggers_historial_y_politicas` | `db/migration` | Añade `trg_proteger_historial_contrasenas` y `trg_politicas_autenticacion_updated` si faltan (idempotente) | Idem |
| V3 `politicas_longitud_minima_15` | `db/migration` | `UPDATE` y restricción: `longitud_minima` 15..128, defaults 15 y 30. **Modifica datos en bases existentes** | **NO aplicada** en `Incidesec_test` (pendiente P-BD-13) |
| V4 `credenciales_fuente` | `backend/sql/propuestas` | Huella SHA-256 de claves de API entrantes (colector) | Aplicada en `Incidesec_test` (2026-11-10, estrategia C) |
| V5 `agentes_wazuh` | idem | Vinculación de agentes Wazuh por organización; 3 triggers | Idem |
| V6 `plataforma_superadmin` | idem | 5 tablas del plano de plataforma: `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`, `verificaciones_dominio`, `invitaciones_admin` | Aplicada en `Incidesec_test` el 2026-11-13 (con V7, una sola transacción) |
| V7 `credenciales_salientes_fuente` | idem | Secretos salientes cifrados (AES-256-GCM) por fuente | Idem |
| V8 `control_gateway_correo` | idem | Columna `credenciales_fuente.ambito` (INGESTA, POLITICAS, ORDENES) y tabla `ordenes_correo` (retención o liberación de UN correo; cuatro ojos; historial sin borrado); 5 permisos de correo. Aditiva, una transacción | Aplicada en `Incidesec_test` el 2026-11-16 con `backend/scripts/aplicar-sql.ps1`, tras ensayo con ROLLBACK y respaldo verificado. Decisión D-DB-54; adenda en `ESQUEMA_ACADEMICO_1_0.md` §9 |
| V9 `liberacion_directa` | idem | `configuracion_organizacion.liberacion_correo` y `liberacion_directa_max_puntuacion`; `ordenes_correo.aprobacion`; 3 CHECK en lugar de 2; trigger `trg_proteger_evidencia_ordenes_correo`; permiso `CORREO_LIBERAR_DIRECTO` sin rol asignado. Aditiva, una transacción (+3 columnas, +1 trigger, +1 función, +1 permiso) | Aplicada en `Incidesec_test` el 2026-11-18 (respaldo verificado, ensayo, reversa y reaplicación); NO aplicada en `incidesec_staging` |
| V35 / V36 | `backend/sql` | V35 obsoleta (nunca aplicada); V36 aplicada el 2026-11-09 vía `aplicar-sql.ps1` y absorbida en V1 | Referencia histórica |

Cada V4-V9 tiene su `_ROLLBACK`. Después de un COMMIT en datos persistentes **no** se usan los ROLLBACK destructivos: se restaura el respaldo.

`backend/scripts/aplicar-v6-v7.ps1` (acciones `Respaldar`, `Ensayar`, `Aplicar`): solo contra `Incidesec_test` en localhost (rechaza otra URL); exige respaldo `pg_dump -Fc` fuera del repositorio con SHA-256 y restauración de prueba en una base temporal, estado previo exacto `41/484/102/…`, ninguna otra sesión conectada, una sola transacción con bloqueo consultivo, pre y postcondiciones (`47/547/115/144/29`, tablas nuevas vacías, filas de las 41 tablas sin cambios). `Ensayar` revierte; `Aplicar` confirma. Limitación conocida (auditoría M7): la igualdad md5 de filas se comprueba después del COMMIT.

### Flyway

`spring.flyway.enabled=false` (`application.properties`), con `clean-disabled=true`. Ninguna base tiene `flyway_schema_history`. Preparado, no usado (ver `docs/arquitectura/ESTRATEGIA_FLYWAY.md`, `FlywayMigracionesIT` prueba en bases temporales). Adoptarlo exige autorización y respaldo verificable. La aplicación **nunca** ejecuta migraciones; con `ddl-auto=validate` arranca fallando si una entidad no coincide con la tabla.

## 6. Módulos y tablas (48 desde V8; 47 hasta el 2026-11-16)

| Dominio | Tablas |
|---|---|
| Identidad y acceso | `organizaciones`, `usuarios`, `roles`, `permisos`, `usuario_roles`, `rol_permisos`, `sesiones` |
| Núcleo de incidentes | `activos`, `categorias_incidente`, `incidentes`, `acciones_seguimiento`, `evidencias`, `incidente_senal` |
| Riesgo | `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo` |
| Señales e integraciones | `senales`, `fuentes_integracion`, `ejecuciones_ingesta`, `senales_correo`, `adjuntos_correo`, `senales_wazuh`, `politicas_correo`, `despliegues_politica_correo`, `credenciales_fuente`, `agentes_wazuh`, `credenciales_salientes_fuente`, `ordenes_correo` (V8) |
| IA (Nexo) | `conjuntos_datos_ia`, `modelos_ia`, `evaluaciones_ia`, `resultados_ia`, `conversaciones_ia`, `mensajes_ia` |
| Transversal | `eventos_auditoria`, `notificaciones`, `politicas_retencion`, `configuracion_organizacion` |
| Autenticación y MFA | `politicas_autenticacion`, `historial_contrasenas`, `factores_mfa`, `desafios_verificacion`, `codigos_recuperacion_mfa` |
| Plataforma (SUPERADMIN) | `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`, `verificaciones_dominio`, `invitaciones_admin` |

Columnas, tipos, restricciones y propósito de cada una: `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` (no se repiten aquí). DER por dominio en `docs/academico/esquema_1_0/der/` (PlantUML).

## 7. Diagrama ER de las tablas principales

```mermaid
erDiagram
  organizaciones ||--o{ usuarios : tiene
  organizaciones ||--o{ incidentes : posee
  organizaciones ||--o{ senales : posee
  usuarios ||--o{ usuario_roles : asigna
  roles ||--o{ usuario_roles : "se asigna"
  roles ||--o{ rol_permisos : otorga
  permisos ||--o{ rol_permisos : "se otorga"
  categorias_incidente ||--o{ incidentes : clasifica
  activos ||--o{ incidentes : "activo principal"
  usuarios ||--o{ incidentes : "creado_por / responsable"
  incidentes ||--o{ acciones_seguimiento : historial
  incidentes ||--o{ evidencias : adjunta
  incidentes ||--o{ evaluaciones_riesgo : evalua
  modelos_riesgo ||--o{ evaluaciones_riesgo : usa
  modelos_riesgo ||--o{ matriz_riesgo_celdas : define
  incidentes ||--o{ incidente_senal : relaciona
  senales ||--o{ incidente_senal : relaciona
  fuentes_integracion ||--o{ senales : origina
  senales ||--o| senales_correo : "extension"
  senales ||--o| senales_wazuh : "extension"
  senales_correo ||--o{ adjuntos_correo : metadatos
  fuentes_integracion ||--o{ agentes_wazuh : vincula
  fuentes_integracion ||--o{ credenciales_fuente : "clave entrante"
  fuentes_integracion ||--o{ credenciales_salientes_fuente : "clave saliente"
  usuarios ||--o{ sesiones : abre
  organizaciones ||--o{ eventos_auditoria : audita
```

Las cardinalidades se leen de las FK declaradas (`FOREIGN KEY (organizacion_id, X) REFERENCES ...`); `incidente_senal` es la tabla N:M, con FK a ambos lados. Los nombres exactos de columnas están en el diccionario.

## 8. Restricciones, índices, triggers y auditoría

- **Aislamiento organizacional en la base:** casi todas las tablas llevan `organizacion_id`, y las FK entre tablas son **compuestas** `(organizacion_id, id)` apoyadas en `UNIQUE (organizacion_id, id)` (ejemplo `incidentes`: `uq_incidentes_organizacion_id`). Una fila no puede referenciar a otra de otra organización aunque el código falle. A nivel de aplicación, la organización sale siempre de la sesión y un recurso ajeno responde 404.
- **CHECK de dominio:** estados (`incidentes.estado IN ('NUEVO','EN_REVISION','EN_TRATAMIENTO','CERRADO','FALSO_POSITIVO')`), textos no vacíos (`btrim(...) <> ''`), fechas coherentes, rangos (nivel Wazuh 0..15; severidad 0..100), coherencia de acciones SMTP y códigos, ciclo de vida de agentes.
- **Índices:** únicos para identidad e idempotencia (`ux_senales_externas` sobre `(organizacion_id, fuente_tipo, fuente_clave, identificador_externo)` parcial; `uq_incidentes_codigo` `(organizacion_id, codigo)`; `ux_agentes_wazuh_vigente` parcial) y de consulta (`ix_incidentes_estado_fecha`, `ix_wazuh_agente_fecha`, `ix_correo_queue`...).
- **Triggers (29):** `fn_impedir_modificacion_historial` protege contra UPDATE/DELETE `eventos_auditoria` (`trg_proteger_auditoria`), `evaluaciones_riesgo` (`trg_proteger_evaluaciones`), `acciones_seguimiento` (`trg_proteger_acciones`) e `historial_contrasenas` (V2); `fn_actualizar_updated_at` mantiene `updated_at` en muchas tablas; `fn_validar_extension_senal` valida que las extensiones correo/Wazuh correspondan al tipo de señal; `fn_validar_fuente_politica`; `fn_controlar_resolucion_ia` y `fn_auditar_decision_ia` para las decisiones de IA; triggers de inmutabilidad en V5, V6 y V7. Un trigger anti-`TRUNCATE` de la auditoría está **propuesto y no aplicado** (`backend/sql/privilegios_minimos_aplicacion.sql`, `riesgos/R06`).
- **Auditoría:** `eventos_auditoria` es append-only; la escribe `AuditoriaService` (`registrar` en transacción propia, `registrarAtomico`, `registrarDetalle`). El historial de cada incidente va en `acciones_seguimiento`.
- **Borrado:** los incidentes no se eliminan físicamente (`deleted_at`, `motivo_eliminacion`); FK `ON DELETE RESTRICT`.

## 9. Entidades JPA y repositorios

`ddl-auto=validate`. Entidades JPA reales (12), cada una con su `JpaRepository`:

| Tabla | Entidad | Repositorio JPA | Servicio principal |
|---|---|---|---|
| `organizaciones` | `seguridad/entidad/Organizacion` | `OrganizacionRepository` | `BootstrapService`, módulo organizaciones |
| `usuarios` | `Usuario` | `UsuarioRepository` | `AuthService`, `UsuarioAdminService` |
| `roles` | `Rol` | `RolRepository` | `RolAdminService` |
| `permisos` | `Permiso` | `PermisoRepository` | `RolAdminService`, `BootstrapService` |
| `sesiones` | `Sesion` | `SesionRepository` | `SesionService`, `EmisorSesion` |
| `politicas_autenticacion` | `PoliticaAutenticacion` | `PoliticaAutenticacionRepository` | `PoliticaAutenticacionService` |
| `historial_contrasenas` | `HistorialContrasena` | `HistorialContrasenaRepository` | `CambioPasswordService` |
| `eventos_auditoria` | `EventoAuditoria` | `EventoAuditoriaRepository` | `AuditoriaService`, `AuditoriaConsultaService` |
| `incidentes` | `incidentes/entidad/Incidente` | `IncidenteRepository` | `IncidenteService` |
| `acciones_seguimiento` | `AccionSeguimiento` | `AccionSeguimientoRepository` | `IncidenteService` |
| `evidencias` | `evidencias/entidad/Evidencia` | `EvidenciaRepository` | `EvidenciaService` |
| `configuracion_organizacion` | `organizaciones/entidad/ConfiguracionOrganizacion` | `ConfiguracionOrganizacionRepository` | módulo organizaciones |

Entidad auxiliar `MarcaTiempo` (clase base). Las demás tablas **no tienen entidad**: se acceden por JDBC desde repositorios como `RiesgoRepositorio` (riesgos), `IngestaRepositorio`, `CorreoRepositorio`, `FuenteRepositorio`, `AgenteRepositorio`, `CredencialFuenteRepositorio`, `CredencialSalienteRepositorio` (integraciones y agentes), `SenalRepositorio` (señales) y los de IA, notificaciones y plataforma. Las entidades nunca salen por la API: se usan DTO (`records`). Nota: la entidad `Incidente` no mapea `updated_at` (lo mantiene el trigger).

## 10. Recorrido de un incidente (formulario → tabla)

1. **Formulario** (`frontend/src/features/incidents/pages/IncidentFormPage.tsx`): validado con Zod (`schemas/incidentSchemas.ts`); llama `incidentsApi.ts` a `POST /api/incidentes` (HTTP solo en `api/`; cookie de sesión HttpOnly y cabecera `X-XSRF-TOKEN`).
2. **Controlador** `IncidenteController.crear` (`@PreAuthorize("hasAuthority('PERM_INCIDENTES_CREAR')")`) recibe `CrearIncidenteRequest` (`titulo` ≤ 250, `descripcion` ≤ 10 000, ambos `@NotBlank` y sin NUL; `categoriaId`, `activoPrincipalId` opcionales). La organización **no** viene en el DTO.
3. **Servicio** `IncidenteService.crear` (`@Transactional`): toma `actor.organizacionId()` de la sesión, `exigirCategoria` y `exigirActivo` (deben pertenecer a esa organización), bloquea la organización para generar el código correlativo `INC-%06d`, crea la entidad `Incidente` (estado inicial `NUEVO`) y `saveAndFlush`.
4. **Entidad → tabla** `incidentes` (`@Table(name="incidentes")`): `@Version` para concurrencia optimista; las FK compuestas y CHECK las impone PostgreSQL.
5. **Historial y auditoría:** fila `CREACION` en `acciones_seguimiento` (append-only) y `INCIDENTE_CREADO` en `eventos_auditoria` (`registrarAtomico`).
6. **Respuesta** `IncidenteResponse` (DTO). Después: evaluación de riesgo (`RiesgoService`, JDBC, `evaluaciones_riesgo` inmutable), evidencias (`EvidenciaService`, archivos privados), señales asociadas (`incidente_senal`). El estado cambia por `PATCH /{id}/estado` con permiso propio.

```mermaid
flowchart TB
  F[IncidentFormPage + Zod] --> A[incidentsApi POST /api/incidentes]
  A --> C[IncidenteController.crear]
  C --> S[IncidenteService.crear]
  S --> E[Incidente entidad JPA]
  E --> T[(incidentes)]
  S --> H[(acciones_seguimiento)]
  S --> U[(eventos_auditoria)]
```

## 11. Datos maestros, reconstrucción, demo y bootstrap

`backend/sql/reconstruccion/00_INSTRUCCIONES.md` separa cuatro capas (estado **PREPARADO, NO EJECUTADO**):

| Capa | Contenido | Dónde | Estado |
|---|---|---|---|
| 1 Esquema | 47 tablas sin datos (más V8: 48) | `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`; desde el 2026-11-16, carpeta final `docs/sql/BASE DE DATOS FINAL 48 TABLAS/` (`01_ESQUEMA_COMPLETO.sql`, volcado `pg_dump` de `Incidesec_test` en solo lectura) | Carpeta final: reconstrucción verificada el 2026-11-16 en base desechable (catálogo 48/566/121/150/30/11); 124 líneas de diferencia con `Incidesec_test` (62 pares) documentadas. Verificación posterior en `05_VERIFICACION_INTEGRIDAD.sql`: 10 OK y 2 AVISO en `Incidesec_test`. El script de 47 tablas: verificado el 2026-11-13; su `BEGIN;` corregido **no se reejecutó**. Ambos se niegan a correr en `Incidesec_test`, `incidesec_dev` o una base con tablas en `public` |
| 2 Configuración inicial | Organización, catálogo de permisos, rol ADMIN, primer administrador | Bootstrap de la aplicación | Implementado y probado; sin contraseñas por defecto |
| 3 Datos maestros | `categorias_incidente` por organización | `02_DATOS_INICIALES_PROPUESTO.sql` | Preparado; taxonomía pendiente de aprobación (H-07). Un `INSERT` idempotente, rechaza `incidesec_dev`, requiere `-v org_id` |
| 4 Datos DEMO | Incidentes y señales ficticios (3 empresas) | `04_DATOS_DEMO_3_EMPRESAS.sql` NO existe | PENDIENTE (2026-11-16): los administradores de demo exigirían hash de contraseña en el repositorio; diseño en `docs/sql/BASE DE DATOS FINAL 48 TABLAS/README_INSTALACION.md` §7. Las organizaciones `it-*` de pruebas y la del laboratorio viven solo en `Incidesec_test` |

Procedimiento: ensayo en base temporal con comparación de catálogo (`backend/sql/flyway/extraer_catalogo_SOLO_LECTURA.sql`; diferencia esperada: las 6 líneas de V3), eliminación solo si el OID coincide; instalación nueva en una base llamada **`incidesec_staging`**, bootstrap con `INCIDESEC_BOOTSTRAP_*`, datos maestros, modelo de riesgo (`riesgos/R01`, `R02`, que solo aceptan `Incidesec_test`, pendientes de revisión para staging), arranque del JAR y `probar-arranque.ps1`. El procedimiento **no restaura datos** (para eso `pg_dump -Fc`) ni adopta Flyway.

### Bootstrap y guardas

- `BootstrapRunner` (`seguridad/servicio`, `@ConditionalOnProperty incidesec.bootstrap.enabled=true`, apagado por defecto): comprueba `current_database()` con `equals` contra `BD_PERMITIDAS = {"Incidesec_test", "incidesec_staging"}`; si no, aborta sin escribir. Delegando en `BootstrapService`. Nunca llega a `incidesec_dev`. El SUPERADMIN de plataforma solo nace con `incidesec.plataforma.habilitada=true`, bootstrap explícito, TOTP disponible y sin otro administrador de plataforma.
- `PerfilTestGuard` (`@Profile("test")`, `ApplicationRunner`): el perfil `test` (BCrypt y límites relajados) solo arranca si `current_database()` es exactamente `Incidesec_test`.
- `GuardiaBdPruebas` (`src/test`, `ApplicationContextInitializer`): antes de crear el contexto de las pruebas de integración exige perfil `test` y que la URL efectiva apunte a `Incidesec_test` (solo lee); pruebas unitarias en `GuardiaBdPruebasTest`, `PerfilTestGuardTest`, `BootstrapRunnerTest`.
- Variables: pruebas `INCIDESEC_TEST_DB_URL/USER/PASSWORD`; ejecución `INCIDESEC_DB_URL/USER/PASSWORD`. Los secretos solo viven en la sesión (los scripts usan DPAPI fuera del repositorio).
- Regla: `incidesec_dev` no recibe pruebas, bootstrap ni datos; `Incidesec_test` (mayúscula inicial) es la única base de pruebas y laboratorio.

## 12. Validaciones y seguridad

Defensa en capas: DTO (`@Valid`), servicio (pertenencia a la organización), CHECK y FK compuestas en la base, triggers de inmutabilidad. Privilegios mínimos de la cuenta de aplicación: **propuesto**, no aplicado. Secretos entrantes como huella SHA-256 (`credenciales_fuente`), salientes cifrados AES-256-GCM (`credenciales_salientes_fuente`); contraseñas de usuarios con BCrypt (e historial inmutable).

## 13. Pruebas

Unitarias (`*Test`, sin PostgreSQL) e integración (`*IT`, perfil `integracion`, contra `Incidesec_test`). Relacionadas con la base: `FlywayMigracionesIT` y `PrecongelacionBdTemporalIT`/`PlataformaBdTemporalIT` (bases temporales), `BackendApplicationIT`, `EmpaquetadoIT`. Cifras del último ciclo declarado en el handoff de la sesión 3: integración 416/416 (no ejecutadas por esta tarea).

## 14. Estado real

| Elemento | Implementado | Probado | Validado |
|---|---|---|---|
| Esquema 47 tablas más V8 (48) | Sí (SQL desde cero y V1-V8; V8 aplicada en `Incidesec_test` el 2026-11-16 y reconstrucción verificada en base desechable; carpeta final de 48 tablas desde catálogo físico, D-DB-56) | Aplicado en base temporal y en `Incidesec_test`; regresión declarada 2026-11-13 | Línea base congelada por decisión académica; conteos de tablas/triggers/FK reverificados por texto |
| Flyway | Preparado | Solo en bases temporales | Apagado; sin adopción |
| V3 (longitud mínima 15) | Sí | En base temporal | **No aplicada** en `Incidesec_test` |
| Reconstrucción desde cero | Documentada | Esquema sí (2026-11-13); carpeta final de 48 tablas con 01 y 02 verificada el 2026-11-16 en base desechable (`reconstruir-bd.ps1 -CarpetaFinal`); capas 2-4 parcial | Datos DEMO pendientes; `06_ROL_APLICACION.sql` NO ejecutado; `reconstruir-bd.ps1` no detecta diferencias de catálogo (sin lista permitida) |
| Privilegios mínimos, anti-TRUNCATE | Propuestos | No | No |

## 15. Limitaciones y próximos pasos

- No reverificado aquí: 547 columnas, 144 índices, filas y estado vivo de `Incidesec_test` / `incidesec_dev`; el aviso final del script tras la corrección del `BEGIN;`.
- `incidesec_dev` en 34 tablas: sin reconciliar (D-DB-02, D-DB-41).
- Pendientes: aplicar V3 con respaldo; datos maestros tras aprobar la taxonomía (H-07); script DEMO separado; privilegios mínimos y protección contra `TRUNCATE`; decidir adopción de Flyway; riesgo P-BD-7 (colisión de `cluster_uuid` entre organizaciones); revisar guardas de `R01/R02` para staging.
- Cambios al esquema solo por vulnerabilidad crítica, defecto de integridad, error de diseño comprobado o requisito académico aprobado.

Enlaces: `06_WAZUH.md`, `07_GATEWAY_SMTP.md`, `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`, `docs/arquitectura/ESTRATEGIA_FLYWAY.md`.
