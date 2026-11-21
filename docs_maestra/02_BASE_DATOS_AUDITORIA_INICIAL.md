# 02 — Auditoría inicial de PostgreSQL

**Alcance:** revisión **estática** de archivos SQL, scripts y código Java. **No** hubo conexión a ninguna base (`incidesec_dev`, `Incidesec_test`, `incidesec_staging`), no se ejecutó SQL y no se creó ningún `.sql`. Las cifras «físicas» provienen de los documentos de estado y se marcan como tales.

## 1. Conceptos base (para estudiar)

**Esquema de base de datos**
1. *Sencillo:* el plano de las tablas: qué tablas hay, qué columnas tiene cada una y cómo se relacionan.
2. *Profesional:* el conjunto de objetos DDL (tablas, restricciones, índices, funciones y triggers) que definen la estructura y la integridad de los datos.
3. *En IncideSec:* la «línea base académica 1.0» de 47 tablas, más V8 (48 tablas) y V9 (3 columnas).
4. *Ejemplo:* `ordenes_correo` guarda cada orden de retener o liberar un correo.
5. *Relación:* las entidades JPA y los repositorios JDBC deben coincidir con él. Con `ddl-auto=validate`, Hibernate verifica las entidades mapeadas al arrancar.
6. *Por qué así:* el esquema es la fuente de verdad. La aplicación nunca lo crea ni lo altera.
7. *Alternativas:* dejar que Hibernate genere el esquema (`ddl-auto=update`), descartado por la regla D2/D3; o usar Flyway (preparado y apagado).

**Migración**
- Un script versionado que cambia el esquema de un estado N al estado N+1. En IncideSec, V4 a V9 están en `backend/sql/propuestas/` y se aplican a mano con respaldo, ensayo con `ROLLBACK` y aprobación.
- Flyway existe en `db/migration` (V1 a V3), pero está **apagado** (`spring.flyway.enabled=false`) y no se adoptó en ninguna base.

**CHECK, FK, índice y trigger**
- *CHECK:* una regla por fila. Ejemplo: `aprobacion IN ('DOBLE','DIRECTA')`.
- *FK (clave foránea):* garantiza que una referencia apunte a una fila existente. En IncideSec las FK son **compuestas** con `organizacion_id` (por ejemplo `(organizacion_id, senal_id)`), de modo que la propia base impide mezclar datos de dos organizaciones.
- *Índice:* acelera búsquedas o impone unicidad. Ejemplo: `ux_ordenes_correo_abierta` impide dos órdenes abiertas del mismo tipo para el mismo correo.
- *Trigger:* una función que la base ejecuta automáticamente antes o después de un cambio. Ejemplo: `trg_proteger_evidencia_ordenes_correo` impide reescribir quién solicitó o decidió una orden.

## 2. Contexto histórico y cifras verificables

| Etapa | Tablas | Columnas | Fuente | Tipo de evidencia |
|---|---|---|---|---|
| SQL original | 34 | 394 (según §6 del estado) | `docs/IncideSec_Esquema_Completo_34_Tablas.sql` | Archivo en el repositorio |
| V1 consolidado (incluye V36) | 39 | 453 | `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` | Archivo |
| + V4 y V5 (2026-11-10) | 41 | 484 | `ESTADO_ACTUAL.md` §0.2 | Referencia histórica (catálogo medido por el agente) |
| + V6 y V7 (2026-11-13) = Esquema Académico 1.0 | 47 | 547 | `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`; `ESTADO_ACTUAL.md` §0.BD | Archivo + catálogo registrado |
| + V8 (2026-11-16) | 48 | 566 | `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql` | **Confirmado por SQL en esta auditoría** (conteo estático: 48 `CREATE TABLE`, 566 columnas, 121 `FOREIGN KEY`, 30 `CREATE TRIGGER`, 11 `CREATE FUNCTION`) |
| + V9 (2026-11-18) | 48 | 569 | `backend/sql/propuestas/V9__liberacion_directa.sql`; `ESTADO_ACTUAL.md` §0.S20 | Confirmado por la migración (+3 columnas, +1 función, +1 trigger, +1 permiso). Catálogo físico 569/31/12: referencia del estado, **no comprobado** en una base en esta auditoría |

La «estructura inicial de 18 tablas» que menciona el estudiante **no aparece** en los documentos revisados: no determinado.

**Bases** (no se tocaron):
- `incidesec_dev`: 34 tablas, según el estado; solo desarrollo, sin escritura.
- `Incidesec_test`: 48 tablas con V9; la única base de pruebas.
- `incidesec_staging`: según §0.S20, **sin V9**.
- Las bases desechables `incidesec_recon_[a-z0-9]{8}` se crean y se borran en cada reconstrucción.

## 3. Inventario de tablas (según `01_ESQUEMA_COMPLETO.sql`, estado V8)

Columnas contadas estáticamente sobre el volcado `pg_dump --schema-only`. «FK» es el número de restricciones `FOREIGN KEY` declaradas en esa tabla y «Trig.» el número de triggers. Los tipos, las restricciones y los índices de cada columna se documentarán tabla por tabla en `EXPLICACION/backend/bd/` (fase 2). El diccionario existente es `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md`, con la adenda V8.

| # | Tabla | Columnas | FK | Trig. |
|---|---|---|---|---|
| 1 | `acciones_seguimiento` | 9 | 3 | 1 |
| 2 | `activos` | 9 | 1 | 1 |
| 3 | `adjuntos_correo` | 11 | 1 | 0 |
| 4 | `administradores_plataforma` | 13 | 1 | 2 |
| 5 | `agentes_wazuh` | 19 | 6 | 3 |
| 6 | `categorias_incidente` | 5 | 1 | 0 |
| 7 | `codigos_recuperacion_mfa` | 8 | 3 | 0 |
| 8 | `configuracion_organizacion` | 14 (+2 con V9 = 16) | 3 | 1 |
| 9 | `conjuntos_datos_ia` | 16 | 1 | 0 |
| 10 | `conversaciones_ia` | 10 | 2 | 1 |
| 11 | `credenciales_fuente` | 13 | 4 | 0 |
| 12 | `credenciales_salientes_fuente` | 13 | 4 | 2 |
| 13 | `desafios_verificacion` | 14 | 3 | 0 |
| 14 | `despliegues_politica_correo` | 17 | 4 | 0 |
| 15 | `ejecuciones_ingesta` | 17 | 2 | 0 |
| 16 | `evaluaciones_ia` | 15 | 4 | 0 |
| 17 | `evaluaciones_riesgo` | 11 | 5 | 1 |
| 18 | `eventos_auditoria` | 10 | 2 | 1 |
| 19 | `eventos_plataforma` | 7 | 2 | 1 |
| 20 | `evidencias` | 12 | 3 | 0 |
| 21 | `factores_mfa` | 12 | 2 | 0 |
| 22 | `fuentes_integracion` | 14 | 1 | 1 |
| 23 | `historial_contrasenas` | 5 | 2 | 1 |
| 24 | `incidente_senal` | 6 | 4 | 0 |
| 25 | `incidentes` | 17 | 6 | 1 |
| 26 | `invitaciones_admin` | 11 | 3 | 0 |
| 27 | `matriz_riesgo_celdas` | 6 | 1 | 0 |
| 28 | `mensajes_ia` | 10 | 3 | 0 |
| 29 | `modelos_ia` | 15 | 2 | 0 |
| 30 | `modelos_riesgo` | 9 | 1 | 0 |
| 31 | `notificaciones` | 19 | 3 | 1 |
| 32 | `ordenes_correo` | 18 (+1 con V9 = 19) | 6 | 1 |
| 33 | `organizaciones` | 7 | 0 | 1 |
| 34 | `permisos` | 3 | 0 | 0 |
| 35 | `politicas_autenticacion` | 18 | 2 | 1 |
| 36 | `politicas_correo` | 20 | 3 | 2 |
| 37 | `politicas_retencion` | 10 | 2 | 1 |
| 38 | `resultados_ia` | 18 | 6 | 2 |
| 39 | `rol_permisos` | 3 | 3 | 0 |
| 40 | `roles` | 7 | 1 | 1 |
| 41 | `senales` | 14 | 1 | 0 |
| 42 | `senales_correo` | 22 | 2 | 1 |
| 43 | `senales_wazuh` | 16 | 2 | 1 |
| 44 | `sesiones` | 7 | 2 | 0 |
| 45 | `sesiones_plataforma` | 9 | 1 | 0 |
| 46 | `usuario_roles` | 4 | 3 | 0 |
| 47 | `usuarios` | 13 | 2 | 1 |
| 48 | `verificaciones_dominio` | 10 | 2 | 0 |
| | **Total** | **566** (569 con V9) | **121** | **30** (31 con V9) |

Totales de índices: 150, según el catálogo registrado. El volcado tiene 69 `CREATE INDEX` explícitos; el resto son índices implícitos de las PK y de las restricciones UNIQUE.

## 4. Cambios recientes (V8 y V9): trazabilidad exacta

### 4.1 V8 — `backend/sql/propuestas/V8__control_gateway_correo.sql` (aplicada en `Incidesec_test` el 2026-11-16)

| Tabla | Columna o objeto | Tipo y restricción | Significado | Código que lo usa |
|---|---|---|---|---|
| `credenciales_fuente` | `ambito` | `VARCHAR(12) NOT NULL DEFAULT 'INGESTA' CHECK (ambito IN ('INGESTA','POLITICAS','ORDENES'))` | Función de la clave técnica del gateway (D-GW-07) | `CredencialFuenteService`, `ColectorSecurityConfig`, `AutenticadorColector` |
| `credenciales_fuente` | índice `ix_credenciales_fuente_ambito` | parcial, `WHERE estado = 'ACTIVA'` | Búsqueda de la clave vigente por función | Repositorio de credenciales |
| (nueva) `ordenes_correo` | 20 columnas | PK UUID; FK compuestas a `organizaciones`, `fuentes_integracion`, `senales_correo`, `usuarios` (dos veces) y `credenciales_fuente`; `estado` con 7 valores; `smtp_queue_id ~ '^[0-9A-Za-z]{6,20}$'` | Orden de retener o liberar un correo retenido (H-13) | `OrdenCorreoRepositorio`, `OrdenCorreoService`, `GatewayOrdenesController` |
| `permisos` | 5 filas | `CORREO_POLITICAS_GESTIONAR`, `CORREO_POLITICAS_PUBLICAR`, `CORREO_RETENER`, `CORREO_LIBERAR_SOLICITAR`, `CORREO_LIBERAR_APROBAR` | Permisos de correo (D-SEC-CORREO) | `Permisos.java` |

### 4.2 V9 — `backend/sql/propuestas/V9__liberacion_directa.sql` (aplicada solo en `Incidesec_test` el 2026-11-18)

**Tres columnas nuevas, en dos tablas:**

| # | Tabla | Columna | Tipo | Restricción | Significado | Código que la usa |
|---|---|---|---|---|---|---|
| 1 | `configuracion_organizacion` | `liberacion_correo` | `VARCHAR(10)` | `NOT NULL DEFAULT 'DOBLE'`, `CHECK (liberacion_correo IN ('DOBLE','DIRECTA'))` | Política de la organización: doble aprobación o liberación directa | `OrdenCorreoRepositorio.politica` / `fijarPolitica` (SQL `INSERT … ON CONFLICT (organizacion_id) DO UPDATE`) |
| 2 | `configuracion_organizacion` | `liberacion_directa_max_puntuacion` | `NUMERIC(6,2)` | nulo permitido; `CHECK (… IS NULL OR … >= 0)` | Tope de puntaje de Rspamd para la liberación directa (nulo = sin tope, solo con `sinTope: true`, D-GW-16) | Ídem |
| 3 | `ordenes_correo` | `aprobacion` | `VARCHAR(8)` | `NOT NULL DEFAULT 'DOBLE'`, `CHECK (aprobacion IN ('DOBLE','DIRECTA'))` | Modo con que se aprobó cada orden | `OrdenCorreoRepositorio` (`insertarDirecta`, mapeo de filas) |

**Otros objetos de V9:**
- Se eliminan los **2 CHECK** de cuatro ojos de V8 (dentro de un bloque `DO`; si no encuentra exactamente 2, aborta).
- Se crean **3 CHECK** nuevos: `ck_ordenes_correo_cuatro_ojos`, `ck_ordenes_correo_liberar_decidida` y `ck_ordenes_correo_directa`.
- Se crea la función `fn_proteger_evidencia_orden_correo()` y el trigger `trg_proteger_evidencia_ordenes_correo` (BEFORE UPDATE), que impiden reescribir `aprobacion`, `solicitada_por` y `decidida_por` (D-DB-57).
- Se inserta el permiso `CORREO_LIBERAR_DIRECTO`, sin rol asignado. Su concesión es un script aparte, `conceder_liberar_directo_admin.sql`.
- Defecto propio corregido antes de aplicarse: `aprobacion` era `VARCHAR(6)` y no admitía `'DIRECTA'` (7 caracteres). Hoy es `VARCHAR(8)`, y la migración lo comprueba al final.

Reversa: `V9__liberacion_directa_ROLLBACK.sql`. Según el estado, se probó tres veces (vuelve a 566 columnas).

### 4.3 Inconsistencias detectadas

| # | Inconsistencia | Evidencia | Consecuencia |
|---|---|---|---|
| I1 | La carpeta «final» `docs/sql/BASE DE DATOS FINAL 48 TABLAS/` **no incluye V9** | `01_ESQUEMA_COMPLETO.sql`: 0 apariciones de `liberacion_correo`; 30 triggers y 11 funciones. `02_DATOS_MAESTROS.sql`: 0 apariciones de `CORREO_LIBERAR_DIRECTO` | Instalar solo 01 + 02 da un esquema **sin** V9, y el backend actual fallaría en las consultas de correo que leen esas columnas. `reconstruir-bd.ps1 -CarpetaFinal` sí aplica V9 después |
| I2 | `backend/sql/reconstruccion/01_DATOS_MAESTROS.sql` tiene 36 permisos (sin `CORREO_LIBERAR_DIRECTO`) | grep: 0 apariciones | Correcto **solo** si V9 se aplica después, que es el orden que sigue `reconstruir-bd.ps1` |
| I3 | `ddl-auto=validate` no protege V9 | `ConfiguracionOrganizacion` (JPA) no mapea las columnas de V9; `ordenes_correo` se usa por JDBC | Un backend con el código actual arrancaría contra una base sin V9 (por ejemplo staging hoy) y fallaría **en tiempo de ejecución** al usar la liberación. Por eso el estado ordena aplicar V9 antes de reiniciar la demo |
| I4 | Solo 12 entidades JPA para 48 tablas | `@Entity`: `Evidencia`, `AccionSeguimiento`, `Incidente`, `ConfiguracionOrganizacion`, `EventoAuditoria`, `HistorialContrasena`, `Organizacion`, `Permiso`, `PoliticaAutenticacion`, `Rol`, `Sesion` y `Usuario`. Hay 22 archivos con JDBC | La validación de Hibernate cubre una parte pequeña del esquema; el resto depende de las pruebas de integración contra `Incidesec_test` |
| I5 | V3 (longitud mínima 15) no está aplicada en `Incidesec_test` | `ESTADO_ACTUAL.md` §0.BD y §6 | La base de pruebas y una instalación nueva difieren en 6 líneas de catálogo |
| I6 | `categorias_incidente` sin datos iniciales | `PLAN_MAESTRO` §8 (H-07); `02_DATOS_INICIALES_PROPUESTO.sql` sin ejecutar | Una instalación nueva queda sin categorías |
| I7 | `verificaciones_dominio` sin código | `ESTADO_ACTUAL.md` §0.S11 (P-BD-12) | Tabla del modelo sin uso |
| I8 | El DER no está regenerado a 48 tablas ni a V9 | `HANDOFF_FABLE_52` §12.7 | Diagrama académico desactualizado |
| I9 | `04_DATOS_DEMO_3_EMPRESAS.sql` pendiente | `ESTADO_ACTUAL.md` §0.S12 | No hay datos de demo reproducibles sin un hash de contraseña en el repositorio |

## 5. Plan documental para la reconstrucción desde cero (fase siguiente; nada se ejecuta aquí)

Lo que ya existe y está verificado según el estado (D-DB-55): `backend/scripts/reconstruir-bd.ps1`. El script:
1. crea `incidesec_recon_<8>`;
2. aplica el esquema de 47 tablas, después V8, después los maestros y al final V9;
3. compara el catálogo con `Incidesec_test` en solo lectura;
4. ejecuta `PlataformaBdTemporalIT`, arranca el JAR y prueba el login, el aislamiento y el bootstrap;
5. borra la base solo si su OID coincide.

Un **script único de reconstrucción** (Prompt #2) necesitaría, en este orden:

| # | Elemento | Fuente actual | Estado |
|---|---|---|---|
| 1 | Guardas: abortar en `incidesec_dev`, `Incidesec_test` o en un `public` con tablas | Cabecera de `01_ESQUEMA_COMPLETO.sql` | Existe |
| 2 | Esquema de 48 tablas (V8) | `01_ESQUEMA_COMPLETO.sql` | Existe |
| 3 | V9 integrada (3 columnas, 3 CHECK, función, trigger) | `V9__liberacion_directa.sql` | Existe por separado: **falta integrarla** o encadenarla |
| 4 | Relaciones y restricciones (121 FK; 31 triggers y 12 funciones con V9) | 01 + V9 | Existe |
| 5 | Índices (150 en total) | 01 | Existe |
| 6 | Secuencias | 01: 0 `CREATE SEQUENCE` (las claves son UUID con `gen_random_uuid()`) | No aplica |
| 7 | Extensiones | Solo `plpgsql` (`PLAN_MAESTRO` §1) | Confirmar en la base nueva |
| 8 | Datos maestros: 37 permisos | `02_DATOS_MAESTROS.sql` (36) + V9 (1) | **Unificar** |
| 9 | Categorías de incidente | Sin fuente aprobada (H-07) | **Pendiente: decisión académica** |
| 10 | Modelo de riesgo 5×5 | `backend/sql/riesgos/R01–R06` (no ejecutados, umbrales no aprobados) | **Pendiente: aprobación** |
| 11 | Rol `incidesec_app` con privilegios mínimos | `06_ROL_APLICACION.sql`, `privilegios_minimos_aplicacion.sql` | Existe (contraseña por stdin) |
| 12 | Bootstrap de organización, ADMIN y SUPERADMIN | `BootstrapRunner` (variables `INCIDESEC_BOOTSTRAP_*`) y `03_BOOTSTRAP_SUPERADMIN.md` | Existe: no va en SQL (sin hashes en el repositorio) |
| 13 | Datos semilla seguros (sin contraseñas ni hashes) | `04_DATOS_DEMO_3_EMPRESAS.sql` pendiente | **Pendiente** |
| 14 | Comprobaciones posteriores | `05_VERIFICACION_INTEGRIDAD.sql` (12 comprobaciones; actualizar a 569/31/12/37) | Existe, **desactualizada** respecto de V9 (POR VERIFICAR qué cifras comprueba) |
| 15 | Reproducibilidad | Comparación de catálogo con `pg_dump --schema-only` | Existe en `reconstruir-bd.ps1` (sin lista de diferencias permitidas: hallazgo 8 de §0.S12) |

**Información que falta para el Prompt #2:**
- Autorización para leer `02_DATOS_MAESTROS.sql`, `05_VERIFICACION_INTEGRIDAD.sql` y `06_ROL_APLICACION.sql` completos.
- La decisión sobre las categorías de incidente.
- La decisión sobre si los umbrales 5×5 van como datos iniciales.
- La versión de PostgreSQL de destino (el volcado se hizo con `pg_dump` 18.3).

## 6. Estado de verificación de esta auditoría

| Afirmación | Nivel |
|---|---|
| 48 tablas, 566 columnas, 121 FK, 30 triggers y 11 funciones en `01_ESQUEMA_COMPLETO.sql` | Confirmado por SQL (conteo estático) |
| V9 añade 3 columnas, 3 CHECK, 1 función, 1 trigger y 1 permiso | Confirmado por la migración |
| El código usa las columnas de V9 | Confirmado por Java |
| 12 entidades JPA y 22 archivos con JDBC | Confirmado por Java |
| `Incidesec_test` con 569/31/12/37 | Referencia del estado (§0.S20); **no comprobado en una base física** |
| `incidesec_staging` sin V9 | Referencia del estado; no comprobado |
| 150 índices | Referencia del estado (el volcado tiene 69 explícitos más los implícitos) |
| 18 tablas iniciales | No determinado |
