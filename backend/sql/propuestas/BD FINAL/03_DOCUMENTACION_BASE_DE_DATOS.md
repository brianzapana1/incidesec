# IncideSec: documentación de la base de datos OFICIAL (49 tablas)

Fecha de redacción: 2026-11-25. Motor: PostgreSQL 18.3.

> **Estado (2026-11-26): estructura oficial VERIFICADA, lista para congelar.** `reconstruir-bd.ps1 -BdFinal` dio salida 0 sobre una base nueva y desechable. Resultados: catálogo 49/596/126/157/33/13 y 37 permisos; PlataformaBdTemporalIT 6/6; JAR real con bootstrap, login, `/api/auth/me` 37 y aislamiento entre dos organizaciones. `pruebas_triggers_SOLO_BASE_TEMPORAL.sql` 29/29 y `05_VERIFICACION_INTEGRIDAD.sql` sin FALLA. La **congelación formal** queda pendiente de dos cosas: la decisión sobre V3 (§ Limitaciones) y el cierre de F8 real, F9 y las IA (requisito del propietario).
> - La reconstrucción real con `backend\scripts\reconstruir-bd.ps1 -BdFinal` está **NO EJECUTADA** al redactar este documento. Cuando se ejecute y pase, el coordinador actualiza esta línea.
> - Los diagramas Mermaid de este archivo **no se verificaron con un renderizador**. La sintaxis se escribió con cuidado, pero hay que abrirlos una vez en un visor de Markdown con Mermaid.

Este archivo es la guía **única** de la base de datos oficial. Reúne en un solo lugar lo que antes estaba repartido en `README_INSTALACION.md` y `03_BOOTSTRAP_SUPERADMIN.md` (carpeta histórica `docs/sql/BASE DE DATOS FINAL 48 TABLAS/`), actualizado a 49 tablas y a V10.

## 1. Qué es y de dónde sale

La carpeta `backend/sql/propuestas/BD FINAL/` tiene **solo tres archivos**:

| Archivo | Qué hace | Escribe |
|---|---|---|
| `01_ESQUEMA_COMPLETO.sql` | Crea las 49 tablas, restricciones, índices, 13 funciones y 33 triggers en una base NUEVA. Una sola transacción. Al final verifica el catálogo y aborta si no coincide | DDL |
| `02_DATOS_INICIALES.sql` | Carga el catálogo global de 37 permisos. Repetible (`ON CONFLICT (codigo) DO NOTHING`). No crea cuentas | Datos |
| `03_DOCUMENTACION_BASE_DE_DATOS.md` | Este documento | Nada |

- **Origen del esquema:** `pg_dump 18.3 --schema-only --no-owner --no-privileges -n public` de `Incidesec_test` tras aplicar V10 (2026-11-25, solo lectura). **No** se derivó de las entidades JPA. Sustituye a aplicar V1 a V10 por separado.
- **Guardas del 01:** aborta si la base se llama `Incidesec_test` o `incidesec_dev`, y en cualquier base cuyo esquema `public` ya tenga tablas (por ejemplo, un `incidesec_staging` ya existente). `incidesec_staging` **nueva y vacía** sí se puede instalar. No migra: solo instala en una base vacía.
- **Requisitos:** PostgreSQL 18 (generado y probado en 18.3). Solo usa la extensión `plpgsql` (ya incluida) y `gen_random_uuid()` nativo (sin `pgcrypto`). El volcado usa `SET transaction_timeout`, que existe desde PostgreSQL 17; en versiones anteriores **no se probó**.
- **No crea roles ni `GRANT`.** El rol de la aplicación con privilegios mínimos se crea en el paso 4 del §8.

## 2. Conteos verificados

Verificados en el catálogo físico de `Incidesec_test` (PostgreSQL 18.3, 2026-11-25). La última columna indica si coincide con el SQL.

| Objeto | Cantidad | Nota |
|---|---:|---|
| Tablas | 49 | `CREATE TABLE` del SQL: 49 |
| Columnas | 596 | Suma por tabla derivada del SQL: 596 |
| Claves primarias | 49 | Una por tabla |
| Claves foráneas | 126 | `FOREIGN KEY` del SQL: 126 |
| Restricciones UNIQUE | 36 | Derivado del SQL: 36 |
| Restricciones CHECK | 253 | Derivado del SQL: 253 |
| Índices | 157 | Derivado del SQL: 72 `CREATE INDEX` más 85 que respaldan PK y UNIQUE (49 + 36) |
| Triggers | 33 | Derivado del SQL: 33 |
| Funciones | 13 | Todas `plpgsql`, devuelven `trigger` |
| Permisos del catálogo | 37 | `02_DATOS_INICIALES.sql`; coincide con `Permisos.CATALOGO` (lo comprueba `DatosMaestrosSqlTest`) |
| Extensiones | `plpgsql` | Solo la que trae PostgreSQL |

Cifras derivadas por mí del SQL (no vienen del catálogo): los 22 índices únicos parciales o por expresión (`CREATE UNIQUE INDEX`, por ejemplo `ux_usuarios_correo_vigente`) y los 41 tablas que tienen una FK directa y simple a `organizaciones` (las demás llevan `organizacion_id` dentro de una FK compuesta, o no pertenecen a una organización).

## 3. Cómo está organizada: el aislamiento por organización

Casi todas las tablas llevan `organizacion_id`. Para que una fila nunca apunte a datos de **otra** organización, las FK entre tablas de negocio son **compuestas**: `(organizacion_id, otra_id) → tabla(organizacion_id, id)`. Cada tabla padre tiene un `UNIQUE (organizacion_id, id)` para eso. Es el mecanismo de aislamiento de la base; la aplicación lo refuerza con la organización efectiva de la sesión.

Las FK usan `ON DELETE RESTRICT`: no hay borrado en cascada. Lo "eliminado" se marca con `deleted_at` (borrado lógico) y los historiales no se borran (triggers del §5).

Tablas que **no** pertenecen a una organización: `permisos` (catálogo global), `matriz_riesgo_celdas` (cuelga de un modelo, que sí es de una organización), `administradores_plataforma` y `sesiones_plataforma` (el plano de plataforma no pertenece a ninguna organización).

### 3.1 Diagrama ER general (relaciones principales)

Para que se pueda leer, este diagrama muestra solo el hilo central. **Omite** las FK a `organizaciones` (casi todas las tablas) y las FK de actor hacia `usuarios` (creado_por, decidida_por, etc.: están en los diagramas por módulo). Todas las relaciones listadas existen como FK reales en `01_ESQUEMA_COMPLETO.sql`.

```mermaid
erDiagram
    organizaciones ||--|| configuracion_organizacion : "organizacion_id"
    organizaciones ||--|| politicas_autenticacion : "organizacion_id"
    organizaciones ||--o{ usuarios : "organizacion_id"
    usuarios ||--o{ usuario_roles : "usuario"
    roles ||--o{ usuario_roles : "rol"
    roles ||--o{ rol_permisos : "rol"
    permisos ||--o{ rol_permisos : "permiso"
    usuarios ||--o{ sesiones : "usuario"
    usuarios ||--o{ factores_mfa : "usuario"
    activos ||--o{ incidentes : "activo_principal"
    categorias_incidente ||--o{ incidentes : "categoria"
    incidentes ||--o{ acciones_seguimiento : "incidente"
    incidentes ||--o{ evidencias : "incidente"
    incidentes ||--o{ evaluaciones_riesgo : "incidente"
    modelos_riesgo ||--o{ matriz_riesgo_celdas : "modelo"
    matriz_riesgo_celdas ||--o{ evaluaciones_riesgo : "celda (modelo,prob,impacto,valor,nivel)"
    fuentes_integracion ||--o{ credenciales_fuente : "fuente"
    fuentes_integracion ||--o{ ejecuciones_ingesta : "fuente"
    fuentes_integracion ||--o{ senales_correo : "fuente"
    fuentes_integracion ||--o{ senales_wazuh : "fuente"
    senales ||--o{ senales_correo : "senal"
    senales ||--o{ senales_wazuh : "senal"
    senales_correo ||--o{ adjuntos_correo : "senal"
    senales ||--o{ incidente_senal : "senal"
    incidentes ||--o{ incidente_senal : "incidente"
    senales_correo ||--o{ ordenes_correo : "senal"
    fuentes_integracion ||--o{ evaluaciones_correo : "fuente"
    senales ||--o{ evaluaciones_correo : "senal"
    incidentes ||--o{ evaluaciones_correo : "incidente"
    fuentes_integracion ||--o{ politicas_correo : "fuente"
    politicas_correo ||--o{ despliegues_politica_correo : "politica"
    fuentes_integracion ||--o{ agentes_wazuh : "fuente"
    activos ||--o{ agentes_wazuh : "activo"
    fuentes_integracion ||--o{ credenciales_salientes_fuente : "fuente"
    conjuntos_datos_ia ||--o{ modelos_ia : "dataset"
    modelos_ia ||--o{ resultados_ia : "modelo"
    senales ||--o{ resultados_ia : "senal"
    incidentes ||--o{ resultados_ia : "incidente"
    conversaciones_ia ||--o{ mensajes_ia : "conversacion"
    incidentes ||--o{ notificaciones : "incidente"
    administradores_plataforma ||--o{ invitaciones_admin : "creada_por"
    organizaciones ||--o{ invitaciones_admin : "organizacion_id"
```

## 4. Las 49 tablas por módulo

Módulos (siguen los paquetes del backend; el reparto en "correo" y "wazuh" separa lo que `integraciones` comparte):

| Módulo | Tablas | N.º |
|---|---|---:|
| Seguridad | usuarios, roles, permisos, usuario_roles, rol_permisos, sesiones, politicas_autenticacion, historial_contrasenas, factores_mfa, desafios_verificacion, codigos_recuperacion_mfa | 11 |
| Organizaciones | organizaciones, configuracion_organizacion | 2 |
| Plataforma | administradores_plataforma, sesiones_plataforma, eventos_plataforma, verificaciones_dominio, invitaciones_admin | 5 |
| Incidentes | activos, categorias_incidente, incidentes, acciones_seguimiento | 4 |
| Riesgos | modelos_riesgo, matriz_riesgo_celdas, evaluaciones_riesgo | 3 |
| Evidencias | evidencias | 1 |
| Señales | senales, incidente_senal, senales_correo, adjuntos_correo, senales_wazuh | 5 |
| Integraciones (fuentes) | fuentes_integracion, ejecuciones_ingesta, credenciales_fuente | 3 |
| Correo (gateway y evaluación) | politicas_correo, despliegues_politica_correo, ordenes_correo, evaluaciones_correo | 4 |
| Wazuh y agentes | agentes_wazuh, credenciales_salientes_fuente | 2 |
| IA | conjuntos_datos_ia, modelos_ia, evaluaciones_ia, resultados_ia, conversaciones_ia, mensajes_ia | 6 |
| Transversal (auditoría, avisos, retención) | eventos_auditoria, notificaciones, politicas_retencion | 3 |
| **Total** | | **49** |

Notas de lectura:
- Los ejemplos usan datos ficticios (organización "Mayecy", dominios `.example` o `.invalid`).
- "Columnas principales" no es la lista completa: el detalle de las 47 primeras tablas está en `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` (generado del catálogo; ver §11 sobre su antigüedad). Para `ordenes_correo` y `evaluaciones_correo` el SQL es la fuente.
- Los valores de los estados (`estado`, `tipo`, `veredicto`...) son **CHECK del esquema**, no filas de una tabla de catálogo.

### 4.1 Seguridad (11 tablas)

Identidad de las personas de una organización: cuentas, roles, permisos, sesiones y segundo factor.

```mermaid
erDiagram
    usuarios ||--o{ usuarios : "deleted_by"
    usuarios ||--o{ usuario_roles : "usuario"
    roles ||--o{ usuario_roles : "rol"
    roles ||--o{ rol_permisos : "rol"
    permisos ||--o{ rol_permisos : "permiso"
    usuarios ||--o{ sesiones : "usuario"
    usuarios ||--o{ politicas_autenticacion : "actualizada_por"
    usuarios ||--o{ historial_contrasenas : "usuario"
    usuarios ||--o{ factores_mfa : "usuario"
    usuarios ||--o{ desafios_verificacion : "usuario"
    factores_mfa ||--o{ desafios_verificacion : "factor"
    usuarios ||--o{ codigos_recuperacion_mfa : "usuario"
    factores_mfa ||--o{ codigos_recuperacion_mfa : "factor"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `usuarios` | Cuentas de las personas de una organización. Nunca guarda la contraseña, solo su hash | `id`, `organizacion_id`, `correo`, `nombre`, `password_hash`, `activo`, `password_cambiada_at`, `cambio_password_obligatorio`, `version`, `deleted_at`, `deleted_by` | → `organizaciones`; `deleted_by` → `usuarios`. Único: correo (sin distinguir mayúsculas) por organización entre los no borrados | `ana@mayecy.example`, analista de Mayecy |
| `roles` | Roles que define cada organización (conjuntos de permisos) | `id`, `organizacion_id`, `codigo`, `nombre`, `deleted_at` | → `organizaciones`. Código único (sin mayúsculas) por organización | Rol `ADMIN` de Mayecy |
| `permisos` | Catálogo GLOBAL de permisos (37). Es lo único global que el backend necesita para arrancar | `id`, `codigo` (único), `descripcion` | Sin `organizacion_id`. Lo referencia `rol_permisos` | `INCIDENTES_CREAR`: "Registrar incidentes" |
| `usuario_roles` | Qué roles tiene cada usuario (N:M) | `organizacion_id`, `usuario_id`, `rol_id`, `asignado_at` | → `usuarios` y → `roles` (FK compuestas por organización) | Ana tiene el rol `ANALISTA` |
| `rol_permisos` | Qué permisos tiene cada rol (N:M) | `organizacion_id`, `rol_id`, `permiso_id` | → `roles` (compuesta), → `permisos` | El rol `ANALISTA` tiene `INCIDENTES_LEER` |
| `sesiones` | Sesión opaca de una persona. Guarda solo el HASH del token; el token real viaja en una cookie HttpOnly | `id`, `organizacion_id`, `usuario_id`, `token_hash` (único), `creada_at`, `expira_at`, `revocada_at` | → `usuarios` | Sesión de Ana que vence en pocas horas |
| `politicas_autenticacion` | Política de acceso de la organización (1 fila por organización; la PK es `organizacion_id`): longitud mínima, complejidad, rotación, historial, MFA | `organizacion_id`, `longitud_minima`, `exigir_*`, `rotacion_*`, `bloquear_reutilizacion`, `historial_cantidad`, `mfa_obligatorio`, `totp_permitido`, `correo_otp_permitido` | 1:1 con `organizaciones`; `actualizada_por` → `usuarios`. CHECK: MFA obligatorio exige permitir al menos TOTP o correo | Mayecy exige TOTP a todos |
| `historial_contrasenas` | Hashes de contraseñas reemplazadas, para impedir la reutilización. Solo se agrega (trigger) | `id`, `organizacion_id`, `usuario_id`, `password_hash`, `reemplazada_at` | → `usuarios` | Los últimos 3 hashes de Ana |
| `factores_mfa` | Segundo factor inscrito: `TOTP` (secreto cifrado) o `CORREO` (sin secreto) | `id`, `usuario_id`, `tipo`, `secreto_cifrado`, `clave_cifrado_version`, `estado` (`PENDIENTE`, `ACTIVO`, `REVOCADO`), `confirmado_at` | → `usuarios`. Un factor vigente por usuario y tipo | El TOTP de Ana en el autenticador del teléfono |
| `desafios_verificacion` | Códigos de un solo uso con caducidad e intentos limitados (login con MFA, alta, cambio de contraseña, recuperación, verificar correo) | `id`, `usuario_id`, `factor_id`, `finalidad`, `codigo_hash`, `expira_at`, `intentos`/`max_intentos`, `reenvios`/`max_reenvios`, `consumido_at`, `invalidado_at` | → `usuarios`, → `factores_mfa` | Código de 6 dígitos enviado por correo en el login |
| `codigos_recuperacion_mfa` | Códigos de recuperación del MFA: hash por código y uso único | `id`, `usuario_id`, `factor_id`, `codigo_hash`, `usado_at`, `revocado_at` | → `usuarios`, → `factores_mfa` | Uno de los 10 códigos de reserva de Ana (el número exacto lo define la aplicación) |

### 4.2 Organizaciones (2 tablas)

```mermaid
erDiagram
    organizaciones ||--|| configuracion_organizacion : "organizacion_id"
    usuarios ||--o{ configuracion_organizacion : "actualizada_por"
    modelos_riesgo ||--o{ configuracion_organizacion : "modelo_riesgo_predeterminado"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `organizaciones` | La empresa cliente (el "tenant"). Todo lo demás cuelga de ella | `id`, `nombre`, `dominio`, `activa`, `deleted_at`. Dominio único (sin mayúsculas) entre las no borradas | Es la raíz: las demás tablas la referencian | Mayecy Laboratorio, dominio `incidesec.mayecy.com` |
| `configuracion_organizacion` | Identidad visual y preferencias de una organización (1 fila por organización) | `organizacion_id`, `nombre_visible`, `color_primario/secundario`, `modo_interfaz`, `logo_ruta_privada`, `idioma`, `zona_horaria`, `preferencias`, `modelo_riesgo_predeterminado_id`, `liberacion_correo` (`DOBLE` o `DIRECTA`), `liberacion_directa_max_puntuacion` | 1:1 con `organizaciones`; → `modelos_riesgo`; `actualizada_por` → `usuarios` | Logo y colores de Mayecy; liberación de correo `DOBLE` |

### 4.3 Plataforma (5 tablas)

El plano del SUPERADMIN. **No pertenece a ninguna organización** y no ve incidentes ni datos internos.

```mermaid
erDiagram
    administradores_plataforma ||--o{ administradores_plataforma : "creado_por"
    administradores_plataforma ||--o{ sesiones_plataforma : "administrador"
    administradores_plataforma ||--o{ eventos_plataforma : "administrador"
    administradores_plataforma ||--o{ verificaciones_dominio : "solicitado_por"
    administradores_plataforma ||--o{ invitaciones_admin : "creada_por"
    organizaciones ||--o{ invitaciones_admin : "organizacion_id"
    organizaciones ||--o{ verificaciones_dominio : "organizacion_id"
    organizaciones ||--o{ eventos_plataforma : "organizacion_id"
    usuarios ||--o{ invitaciones_admin : "usuario"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `administradores_plataforma` | Cuentas SUPERADMIN. Estado `PENDIENTE_MFA`, `ACTIVO` o `SUSPENDIDO`; TOTP obligatorio | `id`, `correo`, `password_hash`, `totp_secreto_cifrado`, `totp_confirmado_at`, `totp_ultimo_paso`, `estado`, `cambio_password_requerido`, `creado_por` | `creado_por` → ella misma. Correo único (sin mayúsculas). Trigger: no se borra y no se suspende al último activo | El correo del estudiante creado por el bootstrap |
| `sesiones_plataforma` | Sesiones opacas del SUPERADMIN (solo hash), separadas de las de las organizaciones | `id`, `administrador_id`, `token_hash`, `mfa_verificado_at`, `ultimo_uso_at`, `expira_at`, `revocada_at`, `ip_origen` | → `administradores_plataforma` | Sesión abierta en `/plataforma` |
| `eventos_plataforma` | Auditoría global de operaciones de plataforma. Solo se agrega (trigger); sin contenido empresarial | `id`, `administrador_id`, `accion`, `organizacion_id`, `detalle`, `creado_at`, `correlacion_id` | → `administradores_plataforma`, → `organizaciones` | "SUPERADMIN creó la organización Mayecy" |
| `verificaciones_dominio` | Verificación de control del dominio de una organización con un registro DNS TXT (se guarda el hash del token) | `id`, `organizacion_id`, `dominio`, `token_hash`, `estado` (`PENDIENTE`, `VERIFICADO`, `VENCIDO`, `REVOCADO`), `expira_at`, `verificado_at` | → `organizaciones`, → `administradores_plataforma` | TXT en `mayecy.com` pendiente de comprobar |
| `invitaciones_admin` | Invitación de un solo uso para el administrador inicial de una organización. Verifica el correo, no el dominio. El token viaja en el fragmento `#` del enlace y aquí solo se guarda su SHA-256 | `id`, `organizacion_id`, `usuario_id`, `correo`, `token_hash` (único), `estado` (`PENDIENTE`, `USADA`, `REVOCADA`), `envio_estado` (`PENDIENTE`, `ENVIADO`, `FALLIDO`), `creada_por`, `expira_at`, `usada_at` | → `organizaciones`, → `usuarios`, → `administradores_plataforma`. Una pendiente por organización | Invitación a `admin@mayecy.example`, vence a las 72 h |

### 4.4 Incidentes (4 tablas)

```mermaid
erDiagram
    activos ||--o{ incidentes : "activo_principal"
    categorias_incidente ||--o{ incidentes : "categoria"
    usuarios ||--o{ incidentes : "responsable / creado_por / deleted_by"
    incidentes ||--o{ acciones_seguimiento : "incidente"
    usuarios ||--o{ acciones_seguimiento : "actor"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `activos` | Activos tecnológicos de la organización (equipos, servidores, servicios) | `id`, `organizacion_id`, `nombre`, `tipo`, `ip`, `wazuh_agent_id`, `deleted_at` | → `organizaciones` | Servidor `srv-contabilidad`, 192.0.2.10 |
| `categorias_incidente` | Categorías de incidente. Las define **cada organización** (no hay catálogo global) | `id`, `organizacion_id`, `codigo`, `nombre`, `deleted_at` | → `organizaciones`. Código único (sin mayúsculas) por organización | `PHISHING` de Mayecy |
| `incidentes` | El caso a tratar: título, descripción, categoría, activo, responsable, estado | `id`, `codigo` (único por organización), `titulo`, `descripcion`, `categoria_id`, `activo_principal_id`, `responsable_id`, `creado_por`, `estado` (`NUEVO`, `EN_REVISION`, `EN_TRATAMIENTO`, `CERRADO`, `FALSO_POSITIVO`), `abierto_at`, `cerrado_at`, `version`, `deleted_at`, `motivo_eliminacion` | → `activos`, `categorias_incidente`, `usuarios` (responsable, creador, quien borra) | "Correo de phishing a Contabilidad" en estado `NUEVO` |
| `acciones_seguimiento` | Historial de actividades de un incidente. Solo se agrega (trigger) | `id`, `incidente_id`, `actor_id`, `accion`, `detalle`, `estado_anterior`, `estado_nuevo`, `creada_at` | → `incidentes`, → `usuarios` | "Se cambió de NUEVO a EN_REVISION" |

### 4.5 Riesgos (3 tablas)

El riesgo oficial lo calcula **el backend** a partir de la matriz; en IncideSec lo **evalúa una persona** (probabilidad × impacto, matriz 5×5).

```mermaid
erDiagram
    modelos_riesgo ||--o{ matriz_riesgo_celdas : "modelo"
    modelos_riesgo ||--o{ evaluaciones_riesgo : "modelo"
    matriz_riesgo_celdas ||--o{ evaluaciones_riesgo : "celda (modelo,prob,impacto,valor,nivel)"
    incidentes ||--o{ evaluaciones_riesgo : "incidente"
    usuarios ||--o{ evaluaciones_riesgo : "evaluador"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `modelos_riesgo` | Modelos de riesgo versionados con criterios configurables. Uno vigente por organización y código | `id`, `organizacion_id`, `codigo`, `version_modelo`, `criterios_probabilidad`, `criterios_impacto`, `vigente`, `vigente_desde` | → `organizaciones` | Modelo `RIESGO_5X5` versión 1 de Mayecy |
| `matriz_riesgo_celdas` | Las celdas de la matriz de un modelo. CHECK: probabilidad y impacto entre 1 y 5, `valor = probabilidad × impacto` | `modelo_id`, `probabilidad`, `impacto`, `valor`, `nivel`, `prioridad` | → `modelos_riesgo`. Único `(modelo, prob, impacto, valor, nivel)` para que lo referencie la evaluación | Probabilidad 4 × impacto 5 = 20, nivel alto |
| `evaluaciones_riesgo` | Historial de evaluaciones de un incidente. No se sobrescribe ni se borra (trigger). La FK compuesta a la celda impide un valor o nivel que no esté en la matriz | `id`, `incidente_id`, `modelo_id`, `evaluador_id`, `probabilidad`, `impacto`, `valor`, `nivel`, `justificacion`, `evaluada_at` | → `incidentes`, `modelos_riesgo`, `usuarios`, `matriz_riesgo_celdas` | El analista evalúa el phishing con 4 × 5 |

### 4.6 Evidencias (1 tabla)

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `evidencias` | Metadatos de un archivo de evidencia de un incidente. El archivo va a almacenamiento privado, **no** a la base | `id`, `incidente_id`, `subida_por`, `nombre_original`, `ruta_privada`, `mime`, `tamano_bytes`, `sha256`, `estado` (`VIGENTE`, `RETENIDA`, `ARCHIVADA`), `creada_at`, `retencion_hasta` | → `incidentes`, → `usuarios` | `captura-phishing.png` con su SHA-256 |

### 4.7 Señales (5 tablas)

Una señal es un hecho técnico normalizado (un correo, una alerta de Wazuh). `senales` es la tabla común; las otras la extienden o la enlazan.

```mermaid
erDiagram
    senales ||--o{ senales_correo : "senal"
    senales ||--o{ senales_wazuh : "senal"
    fuentes_integracion ||--o{ senales_correo : "fuente"
    fuentes_integracion ||--o{ senales_wazuh : "fuente"
    senales_correo ||--o{ adjuntos_correo : "senal"
    senales ||--o{ incidente_senal : "senal"
    incidentes ||--o{ incidente_senal : "incidente"
    usuarios ||--o{ incidente_senal : "vinculada_por"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `senales` | Señal normalizada de cualquier origen | `id`, `organizacion_id`, `fuente_tipo` (`CORREO`, `WAZUH`, `MANUAL`, `API`), `fuente_clave`, `identificador_externo`, `titulo`, `descripcion`, `severidad_tecnica` (0 a 100), `estado` (`PENDIENTE`, `REVISADA`, `DESCARTADA`, `FALSO_POSITIVO`, `ASOCIADA`), `hash_origen`, `payload_original`, `fecha_evento`, `recibida_at` | → `organizaciones`. Único `(organización, tipo, clave, id externo)` cuando hay id externo (evita duplicados) | Señal "Correo sospechoso recibido" en `PENDIENTE` |
| `incidente_senal` | Vincula señales con incidentes (N:M) y quién lo hizo | `organizacion_id`, `incidente_id`, `senal_id`, `vinculada_por`, `vinculada_at`, `motivo` | → `incidentes`, `senales`, `usuarios` | La señal del phishing asociada al incidente |
| `senales_correo` | Detalle 1:1 de una señal de origen correo: resultado SPF, DKIM, DMARC, puntuación de Rspamd, acción SMTP, estado del relay. No implementa filtrado | `organizacion_id`, `senal_id`, `fuente_id`, `smtp_queue_id`, `remitente`, `destinatario`, `asunto`, `resultado_spf/dkim/dmarc`, `puntuacion_rspamd`, `accion_smtp`, `estado_relay` | → `senales`, → `fuentes_integracion`. Trigger: la señal y la fuente deben ser de tipo `CORREO` | SPF `PASS`, DKIM `NONE`, DMARC `FAIL` |
| `adjuntos_correo` | Metadatos de los adjuntos de un correo (nombre, tipo, tamaño, SHA-256). No guarda el contenido | `id`, `senal_id`, `nombre_original`, `mime`, `tamano_bytes`, `sha256`, `ruta_privada`, `analisis` | → `senales_correo` | `factura.pdf.exe` con su hash |
| `senales_wazuh` | Detalle 1:1 de una señal de origen Wazuh: regla, nivel, agente, evento de Windows, IP origen | `organizacion_id`, `senal_id`, `fuente_id`, `wazuh_alert_id`, `wazuh_rule_id`, `wazuh_rule_level`, `wazuh_agent_id`, `windows_event_id`, `ip_origen`, `detalle_tecnico` | → `senales`, → `fuentes_integracion`. Trigger: la señal y la fuente deben ser de tipo `WAZUH` | Regla de varios inicios de sesión fallidos |

### 4.8 Integraciones: fuentes (3 tablas)

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `fuentes_integracion` | Fuentes técnicas autorizadas por organización: de dónde llegan las señales. Su `configuracion_no_secreta` también lleva la configuración del evaluador de correo (F8) | `id`, `organizacion_id`, `tipo` (`CORREO`, `WAZUH`, `API`), `clave`, `nombre`, `modo` (`PUSH`, `PULL`), `endpoint_publico`, `configuracion_no_secreta`, `referencia_secreto`, `activa`, `intervalo_segundos`, `deleted_at` | → `organizaciones`. Única `(organización, tipo, clave)` entre las no borradas | Fuente `smtp-mayecy`, tipo `CORREO` |
| `ejecuciones_ingesta` | Registro de cada ingesta: cursores, reintentos, contadores y fallos | `id`, `fuente_id`, `estado` (`INICIADA`, `COMPLETADA`, `PARCIAL`, `FALLIDA`), `cursor_inicio/final`, `idempotencia_clave`, `intento`, `recibidos`, `registrados`, `duplicados`, `fallidos`, `proximo_reintento_at` | → `fuentes_integracion`. La clave de idempotencia evita repetir una ingesta | Lote de 50 alertas: 48 registradas, 2 duplicadas |
| `credenciales_fuente` | Credenciales de máquina que usa un sistema externo para hablar con IncideSec. Solo guarda la huella SHA-256 del secreto; el secreto se muestra una vez al crearlo. Ámbitos `INGESTA`, `POLITICAS`, `ORDENES` | `id`, `fuente_id`, `identificador_publico` (único), `secreto_hash`, `ambito`, `estado` (`ACTIVA`, `REVOCADA`), `creada_por`, `expira_at`, `revocada_at`, `ultimo_uso_at` | → `fuentes_integracion`, → `usuarios` | La clave `ORDENES` del servidor SMTP |

### 4.9 Correo: gateway y evaluación (4 tablas)

```mermaid
erDiagram
    fuentes_integracion ||--o{ politicas_correo : "fuente"
    usuarios ||--o{ politicas_correo : "creada_por"
    politicas_correo ||--o{ despliegues_politica_correo : "politica"
    despliegues_politica_correo ||--o{ despliegues_politica_correo : "reversa_de"
    usuarios ||--o{ despliegues_politica_correo : "solicitado_por"
    fuentes_integracion ||--o{ ordenes_correo : "fuente"
    senales_correo ||--o{ ordenes_correo : "senal"
    credenciales_fuente ||--o{ ordenes_correo : "tomada_por_credencial"
    usuarios ||--o{ ordenes_correo : "solicitada_por / decidida_por"
    fuentes_integracion ||--o{ evaluaciones_correo : "fuente"
    senales ||--o{ evaluaciones_correo : "senal"
    incidentes ||--o{ evaluaciones_correo : "incidente"
    credenciales_fuente ||--o{ evaluaciones_correo : "tomada_por_credencial"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `politicas_correo` | Políticas de correo propuestas o gestionadas. Guardar una política **no** equivale a aplicarla en el SMTP | `id`, `fuente_id`, `codigo`, `nombre`, `prioridad`, `condiciones`, `accion_deseada` (`ENTREGAR`, `ADVERTIR`, `RETENER`, `RECHAZAR`, `DIFERIR`), `estado_aplicacion` (`BORRADOR`, `PENDIENTE`, `APLICADA`, `ERROR`, `INACTIVA`), `version_politica`, `hash_configuracion`, `creada_por` | → `fuentes_integracion`, `usuarios`. Trigger: la fuente debe ser `CORREO` | "Retener correos con adjunto `.exe`" en `BORRADOR` |
| `despliegues_politica_correo` | Intentos de probar, publicar, desactivar o revertir una política, con la confirmación del gateway | `id`, `politica_id`, `tipo` (`PROBAR`, `PUBLICAR`, `DESACTIVAR`, `REVERTIR`), `ambiente` (`LABORATORIO`, `PRODUCCION`), `estado`, `idempotencia_clave`, `hash_config_anterior/nueva`, `reversa_de_id`, `error_redactado` | → `politicas_correo`, `usuarios`; `reversa_de_id` → ella misma | Publicación confirmada por el gateway |
| `ordenes_correo` | Orden de tratamiento de UN mensaje: `RETENER` o `LIBERAR`. IncideSec la autoriza; el gateway la toma con su credencial `ORDENES` y ejecuta solo esa acción. No se borra (trigger) | `id`, `fuente_id`, `senal_id`, `tipo`, `smtp_queue_id`, `estado` (`SOLICITADA`, `APROBADA`, `EN_PROCESO`, `EJECUTADA`, `FALLIDA`, `RECHAZADA`, `CANCELADA`), `solicitada_por`, `decidida_por`, `aprobacion` (`DOBLE`, `DIRECTA`), `tomada_por_credencial`, `resultado_codigo` | → `fuentes_integracion`, `senales_correo`, `usuarios`, `credenciales_fuente`. CHECK "cuatro ojos": con `DOBLE`, quien decide no es quien solicita. Una orden abierta por señal y tipo | Liberar un correo retenido, aprobado por otra persona |
| `evaluaciones_correo` | Evaluación preentrega de un correo con las **dos IA** (F8, D-CORREO-IA-01): entrada mínima, resultado de cada IA, categoría y veredicto del motor determinista, y estado de entrega del veredicto al gateway. Nunca se borra (trigger) | `id`, `fuente_id`, `smtp_queue_id`, `sha256`, `senal_id`, `entrada` (JSON), `estado` (`PENDIENTE`, `EN_PROCESO`, `DECIDIDA`, `INCIERTA`), `resultado_clasificador`, `resultado_llm`, `categoria` (`LEGITIMO`, `SPAM`, `PHISHING`, `MALWARE_INDICIO`, `INCIERTO`), `veredicto` (`ENTREGAR`, `RETENER_LIBERABLE`, `RETENER_NO_LIBERABLE`, `BLOQUEAR`), `motivos`, `version_motor`, `modelo_validado`, `incidente_id`, `gateway_estado` (`NO_APLICA`, `PENDIENTE`, `EN_PROCESO`, `APLICADO`, `FALLIDO`) | → `fuentes_integracion`, `senales`, `incidentes`, `credenciales_fuente`. Única por `(organización, fuente, smtp_queue_id)`; un incidente automático como máximo por evaluación | Un correo de phishing decidido `BLOQUEAR` |

Reglas de `evaluaciones_correo` que impone el esquema (los CHECK están en el SQL):
- Solo una evaluación `DECIDIDA` tiene veredicto, categoría, versión del motor y fecha; una `INCIERTA` nunca tiene veredicto.
- Sin bypass: `ENTREGAR` y `RETENER_LIBERABLE` solo con categoría `LEGITIMO`; `RETENER_NO_LIBERABLE` solo con `SPAM`; `BLOQUEAR` solo con `PHISHING` o `MALWARE_INDICIO`.
- Solo `BLOQUEAR` puede tener `incidente_id`.
- Privacidad: el texto y las URL del correo viven en `entrada` solo mientras está pendiente; al decidir se eliminan y quedan el hash y los metadatos (lo hace el backend; el contrato está en `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md`).
- Sin permiso nuevo: ver una evaluación exige `SENALES_LEER`; el gateway usa las credenciales `INGESTA` y `ORDENES` de su fuente.

### 4.10 Wazuh y agentes (2 tablas)

```mermaid
erDiagram
    fuentes_integracion ||--o{ agentes_wazuh : "fuente"
    activos ||--o{ agentes_wazuh : "activo"
    usuarios ||--o{ agentes_wazuh : "solicitado_por / aprobado_por / revocado_por"
    fuentes_integracion ||--o{ credenciales_salientes_fuente : "fuente"
    usuarios ||--o{ credenciales_salientes_fuente : "creada_por / revocada_por"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `agentes_wazuh` | Agentes Wazuh por organización y fuente `WAZUH`, con su vinculación aprobada por una persona | `id`, `fuente_id`, `activo_id`, `wazuh_agent_id`, `nombre_equipo`, `estado_vinculacion` (`SOLICITADO`, `APROBADO`, `RECHAZADO`, `REVOCADO`), `estado_conexion`, `solicitado_por`, `aprobado_por`, `revocado_por`, `motivo_revocacion` | → `fuentes_integracion`, `activos`, `usuarios`. Triggers: la fuente debe ser `WAZUH`, transiciones válidas, no se borra | El equipo `PC-Contabilidad-01` en `SOLICITADO` |
| `credenciales_salientes_fuente` | Identidades de servicio con las que IncideSec CONSULTA un sistema externo (Wazuh Indexer o Manager API). Secreto cifrado (AES-256-GCM, con versión de clave). No se borra (trigger) | `id`, `fuente_id`, `proposito` (`INDEXER`, `MANAGER`), `usuario`, `secreto_cifrado`, `clave_version`, `estado` (`ACTIVA`, `REVOCADA`), `creada_por`, `revocada_por` | → `fuentes_integracion`, `usuarios`. Una activa por fuente y propósito. Trigger: fuente `WAZUH` | Usuario de solo lectura del Indexer de Mayecy |

### 4.11 IA (6 tablas)

```mermaid
erDiagram
    conjuntos_datos_ia ||--o{ modelos_ia : "dataset"
    conjuntos_datos_ia ||--o{ evaluaciones_ia : "dataset"
    modelos_ia ||--o{ evaluaciones_ia : "modelo"
    usuarios ||--o{ evaluaciones_ia : "evaluador"
    modelos_ia ||--o{ resultados_ia : "modelo"
    incidentes ||--o{ resultados_ia : "incidente"
    senales ||--o{ resultados_ia : "senal"
    usuarios ||--o{ resultados_ia : "solicitado_por / decision_por"
    usuarios ||--o{ conversaciones_ia : "usuario"
    conversaciones_ia ||--o{ mensajes_ia : "conversacion"
    resultados_ia ||--o{ mensajes_ia : "resultado_ia"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `conjuntos_datos_ia` | Datasets versionados para entrenar y evaluar de forma reproducible | `id`, `codigo`, `version_dataset`, `proposito`, `procedencia`, `licencia`, `metodo_etiquetado`, `particiones`, `total_registros`, `anonimizado`, `sha256` | → `organizaciones`. Único `(organización, código, versión)` | Dataset de correos etiquetados, versión 1 |
| `modelos_ia` | Inventario de modelos o mecanismos de asistencia realmente versionados. Estados `BORRADOR`, `VALIDADO`, `RETIRADO`; uno activo por organización y tipo | `id`, `dataset_id`, `codigo`, `version_modelo`, `tipo`, `algoritmo`, `parametros`, `sha256`, `estado`, `activo`, `validado_at` | → `conjuntos_datos_ia` | Clasificador de correo en `BORRADOR` |
| `evaluaciones_ia` | Evaluaciones experimentales reproducibles de un modelo: métricas, matriz de confusión, semilla, commit del código | `id`, `modelo_id`, `dataset_id`, `evaluador_id`, `tipo`, `particion_evaluada`, `semilla`, `baseline`, `metricas`, `matriz_confusion`, `commit_codigo` | → `modelos_ia`, `conjuntos_datos_ia`, `usuarios` | Evaluación del clasificador sobre la partición de prueba |
| `resultados_ia` | Salida de una sugerencia de IA sobre un incidente o señal, y la ÚNICA decisión humana sobre ella. La salida original es inmutable (trigger) y cada decisión se audita | `id`, `modelo_id`, `incidente_id`, `senal_id`, `solicitado_por`, `tipo`, `salida`, `confianza`, `decision` (`PENDIENTE`, `ACEPTADA`, `MODIFICADA`, `RECHAZADA`, `NO_APLICA`), `decision_por`, `justificacion_decision` | → `modelos_ia`, `incidentes`, `senales`, `usuarios`. CHECK: modificar o rechazar exige justificación | La IA sugiere categoría `PHISHING`; Ana la acepta |
| `conversaciones_ia` | Conversación del asistente, siempre ligada a un usuario y una organización | `id`, `usuario_id`, `titulo`, `estado` (`ACTIVA`, `CERRADA`, `ARCHIVADA`), `contexto_autorizado`, `deleted_at` | → `usuarios` | Chat de Ana sobre el incidente de phishing |
| `mensajes_ia` | Mensajes de una conversación, con referencias a su procedencia (sin copiar archivos completos) | `id`, `conversacion_id`, `resultado_ia_id`, `rol` (`USUARIO`, `ASISTENTE`, `HERRAMIENTA`), `contenido`, `referencias`, `tokens_estimados`, `oculta_at` | → `conversaciones_ia`, `resultados_ia` | "¿Qué activos afecta este incidente?" |

Nota: `evaluaciones_correo` (correo) **no** usa `resultados_ia` ni `modelos_ia`. Registra el resultado de sus dos IA en sus propias columnas JSON y su veredicto lo decide un motor determinista, no un modelo.

### 4.12 Transversal: auditoría, avisos y retención (3 tablas)

```mermaid
erDiagram
    usuarios ||--o{ eventos_auditoria : "actor"
    incidentes ||--o{ notificaciones : "incidente"
    usuarios ||--o{ notificaciones : "usuario_destino"
    usuarios ||--o{ politicas_retencion : "creada_por"
```

| Tabla | Qué guarda / para qué sirve | Columnas principales | Relaciones | Ejemplo |
|---|---|---|---|---|
| `eventos_auditoria` | Auditoría de las operaciones de una organización. Solo se agrega: el trigger impide UPDATE y DELETE | `id`, `organizacion_id`, `actor_id`, `accion`, `entidad`, `entidad_id`, `antes`, `despues`, `creado_at`, `correlacion_id` | → `organizaciones`, → `usuarios` | `DECISION_IA` sobre un `resultados_ia` |
| `notificaciones` | Cola de salida persistente de avisos y recordatorios, sin perder eventos | `id`, `incidente_id`, `usuario_destino_id`, `tipo` (`ASIGNACION`, `RIESGO`, `ESTADO`, `RECORDATORIO`, `OTRA`), `canal` (`IN_APP`, `EMAIL`, `WEBHOOK`), `estado` (`PENDIENTE`, `PROCESANDO`, `ENVIADA`, `FALLIDA`, `CANCELADA`), `idempotencia_clave`, `intentos`, `proximo_intento_at` | → `incidentes`, `usuarios`. La clave de idempotencia evita avisos duplicados | Aviso "Se te asignó un incidente" |
| `politicas_retencion` | Políticas declarativas de retención; las aplica un proceso aparte | `id`, `recurso` (`INCIDENTES`, `SENALES`, `EVIDENCIAS`, `INGESTAS`, `RESULTADOS_IA`, `CONVERSACIONES_IA`, `AUDITORIA`), `dias_retencion`, `accion` (`ARCHIVAR`, `ANONIMIZAR`, `PURGAR`), `activa`, `creada_por` | → `usuarios`. Una activa por organización y recurso | Archivar señales a los 365 días |

## 5. Funciones y triggers

13 funciones, 33 triggers. Todos son `plpgsql`. Los triggers son la **última línea de defensa**: aunque la aplicación falle o alguien use SQL directo, la regla se cumple.

| Función | Triggers (tabla) | Qué problema resuelve |
|---|---|---|
| `fn_actualizar_updated_at` | `trg_*_updated` en 14 tablas: activos, administradores_plataforma, agentes_wazuh, configuracion_organizacion, conversaciones_ia, fuentes_integracion, incidentes, notificaciones, organizaciones, politicas_autenticacion, politicas_correo, politicas_retencion, roles, usuarios | Mantiene `updated_at = now()` en cada UPDATE sin depender de que la aplicación lo escriba |
| `fn_impedir_modificacion_historial` | `trg_proteger_*` en 7 tablas: acciones_seguimiento, eventos_auditoria, evaluaciones_riesgo, eventos_plataforma, historial_contrasenas (UPDATE y DELETE); evaluaciones_correo y ordenes_correo (solo DELETE) | Los historiales y la auditoría son append-only: lanza una excepción si alguien edita o borra. En `evaluaciones_correo` y `ordenes_correo` se permite el UPDATE porque cambian de estado, pero no se borran |
| `fn_proteger_agente_wazuh` | `trg_proteger_agente_wazuh` (agentes_wazuh) | No se borra. Solo las transiciones `SOLICITADO` → `APROBADO` o `RECHAZADO` y `APROBADO` → `REVOCADO`. Quién aprobó y cuándo no se reescribe. La identidad de un agente aprobado no cambia: se revoca y se solicita de nuevo |
| `fn_validar_agente_wazuh` | `trg_validar_agente_wazuh` (agentes_wazuh) | Un agente solo puede colgar de una fuente de tipo `WAZUH` |
| `fn_proteger_credencial_saliente` | `trg_proteger_credencial_saliente` (credenciales_salientes_fuente) | No se borra; una revocada no se modifica; la identidad no cambia (se revoca y se crea otra); el secreto solo se recifra al rotar la clave maestra |
| `fn_validar_credencial_saliente` | `trg_validar_credencial_saliente` (credenciales_salientes_fuente) | Una credencial saliente solo cuelga de una fuente `WAZUH` no borrada |
| `fn_proteger_evidencia_orden_correo` | `trg_proteger_evidencia_ordenes_correo` (ordenes_correo) | Quién solicitó, quién decidió y el tipo de aprobación no se pueden reescribir después: protege la regla de los cuatro ojos |
| `fn_proteger_ultimo_superadmin` | `trg_proteger_ultimo_superadmin` (administradores_plataforma) | No se borra un SUPERADMIN ni se suspende al último activo. Usa un bloqueo consultivo para que dos suspensiones simultáneas no pasen a la vez |
| `fn_proteger_veredicto_correo` | `trg_proteger_veredicto_correo` (evaluaciones_correo) | Un veredicto ya decidido no se reescribe (evita convertir un `BLOQUEAR` en `ENTREGAR`) y la identidad del mensaje (sha256, cola, fuente, organización) no cambia |
| `fn_controlar_resolucion_ia` | `trg_resultado_ia_resolucion` (resultados_ia) | No se borra; una sugerencia ya resuelta no se modifica; la salida original es inmutable; solo se pasa de `PENDIENTE` a una decisión definitiva |
| `fn_auditar_decision_ia` | `trg_auditar_decision_ia` (resultados_ia, AFTER UPDATE) | Cuando una sugerencia pasa de `PENDIENTE` a aceptada, modificada o rechazada, escribe un evento `DECISION_IA` en `eventos_auditoria` |
| `fn_validar_extension_senal` | `trg_validar_correo_senal` (senales_correo) y `trg_validar_wazuh_senal` (senales_wazuh) | El detalle debe corresponder a una señal del mismo tipo y a una fuente del mismo tipo (no se ata un detalle de Wazuh a una señal de correo) |
| `fn_validar_fuente_politica` | `trg_validar_fuente_politica` (politicas_correo) | Una política de correo solo cuelga de una fuente `CORREO` |

Suma: 14 + 7 + 1 + 1 + 1 + 1 + 1 + 1 + 1 + 1 + 1 + 2 + 1 = 33 triggers.

Un trigger adicional, `trg_proteger_auditoria_truncate` (contra `TRUNCATE` de la auditoría), **no** está en el 01: lo agrega el paso de privilegios mínimos (§8, paso 4). Con él, la base tiene 34 triggers.

## 6. Qué carga el SQL y qué genera el backend (datos iniciales)

| Dato | Quién lo crea | Dónde está |
|---|---|---|
| Catálogo global de permisos (37) | SQL: `02_DATOS_INICIALES.sql` | Tabla `permisos`. Es lo único global que el backend necesita para arrancar |
| Estados, tipos de fuente, acciones SMTP, resultados SPF/DKIM/DMARC, categorías y veredictos de `evaluaciones_correo` | El propio esquema | Son CHECK de `01_ESQUEMA_COMPLETO.sql`, no filas |
| SUPERADMIN | Backend (bootstrap de plataforma) | Ver §7. Nunca un INSERT |
| Organización, rol `ADMIN` con todo el catálogo y su primer administrador | El SUPERADMIN desde `/plataforma` (invitación de un solo uso, 72 h) o el bootstrap de organización de laboratorio | Ver §7. Nunca un INSERT con contraseña fija |
| Categorías de incidente | Cada organización | Llevan `organizacion_id`; **no** se cargan en una instalación nueva |
| Modelo de riesgo 5×5 | Cada organización | Llevan `organizacion_id`; plantillas en `backend/sql/riesgos/` (umbrales pendientes de aprobación académica). **No** se cargan |
| Modelos de IA | Cada organización, al validarlos | No hay fila global obligatoria |

`02_DATOS_INICIALES.sql` no contiene contraseñas, hashes, TOTP ni tokens. `DatosMaestrosSqlTest` lo comprueba: los 37 permisos deben coincidir exactamente con `Permisos.CATALOGO`, y ni el 01 ni el 02 pueden contener `insert into usuarios`, `insert into roles`, `insert into administradores_plataforma`, `insert into factores_mfa`, hashes `$2a$`/`$2b$`, `drop table` ni `drop database`.

## 7. Creación de cuentas: SUPERADMIN y administrador de organización

**El SQL nunca crea cuentas.** No hay contraseña fija en el repositorio: las cuentas las crea la aplicación al arrancar o por invitación.

Estado (heredado del procedimiento de la carpeta histórica): **IMPLEMENTADO** en el código (`PlataformaConfig`, `PlataformaService`, `InvitacionService`), **PROBADO** con `PlataformaBdTemporalIT` (6/6) y con el arranque `staging` sobre la base de 48 tablas (2026-11-16). **NO VALIDADO** con un teléfono real sobre la URL pública. Sobre la base de 49 tablas, la reconstrucción real con `-BdFinal` está pendiente (ver cabecera).

### 7.1 Qué datos usa cada login

| Pantalla | Dominio | Correo | Contraseña | Segundo factor |
|---|---|---|---|---|
| `/plataforma` (SUPERADMIN) | No se usa: la plataforma no pertenece a ninguna organización | El que el estudiante escribe en el bootstrap | Temporal en el primer acceso; después, la que elija | TOTP obligatorio (aplicación de autenticación) |
| `/login` (administrador de una organización) | El dominio de la organización creada, por ejemplo `incidesec.mayecy.com` | El indicado al crear la organización | La que el administrador elige al abrir la invitación | Según la política de la organización |

### 7.2 Flujo del SUPERADMIN

```mermaid
sequenceDiagram
    participant E as Estudiante
    participant B as Backend (arranque con bootstrap)
    participant DB as PostgreSQL
    E->>B: arranca con bootstrap, escribe correo y contraseña TEMPORAL (>= 15 caracteres) en pantalla
    B->>DB: INSERT administradores_plataforma (PENDIENTE_MFA, cambio_password_requerido)
    Note over B: la contraseña solo vive en ese proceso: no va a disco, Git ni registros
    E->>B: detiene y arranca SIN bootstrap
    E->>B: abre /plataforma, correo + contraseña temporal (ventana de 60 minutos)
    B->>E: muestra el QR del TOTP
    E->>B: confirma con un código y elige la contraseña definitiva
    B->>DB: estado ACTIVO, totp_confirmado_at
```

- **Bootstrap del backend:** se activa con las variables `INCIDESEC_PLATAFORMA_BOOTSTRAP=true`, `INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO` y `INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD`, y la plataforma con `INCIDESEC_PLATAFORMA_HABILITADA=true`. En la demo de Windows las pide `iniciar-demo.ps1 -Smtp -BootstrapSuperadmin`, que oculta la contraseña al escribirla (la contraseña temporal exige 15 caracteres o más).
- **Contraseña temporal escrita en tiempo de ejecución:** no se guarda en disco, Git ni registros. La cuenta queda `PENDIENTE_MFA` con cambio de contraseña obligatorio. Si ya existe un SUPERADMIN, el bootstrap no hace nada (o renueva un alta vencida).
- **Ventana de alta de 60 minutos** desde el bootstrap (`PlataformaService.VENTANA_ALTA`). Si vence, se repite el bootstrap con una contraseña temporal nueva (renovación).
- **Después del alta:** se detiene el proceso y se arranca **sin** bootstrap. No debe quedar encendido.
- **TOTP obligatorio:** se escanea el QR con Google o Microsoft Authenticator y se confirma con un código; luego se elige la contraseña definitiva.
- **Gestión:** el SUPERADMIN lista, suspende y reactiva organizaciones y reenvía invitaciones. No ve incidentes ni datos internos.

### 7.3 Flujo del administrador de organización

```mermaid
sequenceDiagram
    participant S as SUPERADMIN (/plataforma)
    participant B as Backend
    participant M as SMTP real
    participant A as Administrador de la organización
    S->>B: nombre, dominio y correo del administrador inicial
    B->>B: crea organizacion, rol ADMIN con el catalogo y la invitacion (token hash)
    B->>M: envia el enlace (token en el fragmento #, vence en 72 h)
    M->>A: correo con el enlace
    A->>B: abre /activar, elige su contraseña
    B->>B: invitacion USADA, usuario activo con rol ADMIN
    A->>B: entra por /login con dominio, correo y contraseña
```

- La invitación vence a las **72 horas** (`incidesec.plataforma.invitacion-horas=72`) y es de un solo uso: `invitaciones_admin.estado` pasa de `PENDIENTE` a `USADA`. Solo puede haber una pendiente por organización.
- Sin SMTP la invitación queda con `envio_estado = FALLIDO` y se reenvía después.
- El administrador configura luego su MFA desde su perfil o desde la política de la organización.
- Si el SUPERADMIN pierde la clave `totp.key` de la demo (DPAPI), se invalidan todos los TOTP inscritos: hay que respaldarla cifrada fuera de OneDrive. No hay script de exportación para la demo (PENDIENTE; `mfa-lab.ps1 Exportar` solo cubre el laboratorio).

## 8. Instalación de la base (orden exacto)

### 8.1 Diagrama de la creación inicial

```mermaid
flowchart TD
    A["1. CREATE DATABASE base nueva y vacia"] --> B["2. psql ... -f 01_ESQUEMA_COMPLETO.sql"]
    B --> B1{"guardas: base no protegida y public vacio"}
    B1 -- falla --> X["ROLLBACK: no queda nada"]
    B1 -- ok --> B2["49 tablas, 13 funciones, 33 triggers"]
    B2 --> B3{"catalogo 49/596/49/126/157/33/13"}
    B3 -- distinto --> X
    B3 -- igual --> C["3. psql ... -f 02_DATOS_INICIALES.sql"]
    C --> C1["37 permisos (repetible)"]
    C1 --> D["4. Rol de la aplicacion con privilegios minimos"]
    D --> E["5. Arrancar el backend con bootstrap del SUPERADMIN"]
    E --> F["6. SUPERADMIN crea organizaciones y envia invitaciones"]
```

### 8.2 Pasos

Reglas generales: ejecutar contra una base **nueva y vacía**. Nunca sobre `Incidesec_test` ni `incidesec_dev` (la guarda del 01 lo impide), ni sobre una base que ya tenga tablas. La contraseña de PostgreSQL se pide al conectar o va en la variable de la sesión `PGPASSWORD`; no se escribe en el repositorio.

**Paso 1. Crear la base nueva y vacía.**

```powershell
$psql = 'D:\Program Files\bin\psql.exe'     # en este equipo psql no está en el PATH
& $psql -h localhost -U <propietario> -d postgres -X -v ON_ERROR_STOP=1 -c "CREATE DATABASE <base_nueva>"
```
Equivale a `createdb -h localhost -U <propietario> <base_nueva>`. `<propietario>` necesita el privilegio `CREATEDB`.

**Paso 2. Aplicar el esquema.**

```powershell
& $psql -h localhost -U <propietario> -d <base_nueva> -X -v ON_ERROR_STOP=1 -f "backend\sql\propuestas\BD FINAL\01_ESQUEMA_COMPLETO.sql"
```

**Paso 3. Cargar los datos iniciales (permisos).**

```powershell
& $psql -h localhost -U <propietario> -d <base_nueva> -X -v ON_ERROR_STOP=1 -f "backend\sql\propuestas\BD FINAL\02_DATOS_INICIALES.sql"
```

Qué significa cada argumento de `psql`:

| Argumento | Qué hace |
|---|---|
| `-X` | No lee `~/.psqlrc`. La instalación no depende de la configuración personal de quien la ejecuta |
| `-v ON_ERROR_STOP=1` | Asigna la variable `ON_ERROR_STOP`: ante el primer error, `psql` se detiene con código distinto de 0. Sin ella seguiría ejecutando el resto y dejaría una base a medias. Los dos archivos también la fijan con `\set ON_ERROR_STOP on` |
| `-d <base_nueva>` | Base a la que se conecta. En el paso 1 es `postgres` (para poder crear); en los demás, la base nueva |
| `-f <archivo>` | Ejecuta el archivo SQL y sale |
| `-h localhost`, `-U <propietario>` | Servidor y usuario que será propietario de las tablas |
| `-c "..."` | Ejecuta una sola orden (solo en el paso 1) |

Cada script corre dentro de `BEGIN ... COMMIT`: si algo falla, `ROLLBACK` y no queda nada. El 01 ya verifica el catálogo al final y aborta si no da `49/596/49/126/157/33/13`.

**Paso 4. Rol de la aplicación con privilegios mínimos.**

La aplicación **no** debe conectarse como propietario ni como superusuario. El script de mantenimiento `backend/sql/mantenimiento/06_ROL_APLICACION.sql` (copia actualizada a 49 tablas; la versión anterior de 48 tablas queda en la carpeta histórica `docs/sql/BASE DE DATOS FINAL 48 TABLAS/`) aplica los controles de abajo. **No** forma parte de `BD FINAL`: es un script de mantenimiento aparte. Es el mismo que usan `deploy\demo-windows\preparar-bd.ps1` y, con el mismo contenido, `deploy/staging/preparar-bd.sh`.

> **ADVERTENCIA: los roles son GLOBALES en PostgreSQL.** Un rol pertenece al servidor (clúster), no a una base. Si `incidesec_app` (u otro rol) ya lo usa **otra base existente**, cambiarle la contraseña con `ALTER ROLE ... PASSWORD` dejaría **sin acceso** a esa otra base. **No cambie contraseñas de roles globales usados por otras bases.** El `06` actualizado ya lo respeta: la contraseña se fija **solo al crear** el rol; si `incidesec_app` ya existe, se conserva su contraseña y solo se conceden privilegios en esta base. Aun así, el script le aplica `ALTER ROLE ... NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS NOREPLICATION` (quita atributos privilegiados): es lo deseado para un rol de aplicación, pero hay que saberlo si el rol ya sirve a otra base.

4.1. Comprobar si el rol ya existe (lo hace el propio script con `\if`; aquí se muestra para entenderlo):
```sql
SELECT rolname, rolsuper, rolcreatedb, rolcreaterole FROM pg_roles WHERE rolname = 'incidesec_app';
```
- **No existe:** el script lo crea `LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE` con la contraseña recibida.
- **Existe y lo usa otra base:** el script no toca su contraseña. Si prefiere aislar esta base, cree antes un rol con **otro nombre** y adapte el script (el nombre `incidesec_app` está fijo en él).

4.2. Ejecutar el script como superusuario o con `CREATEROLE`, conectado a la base nueva. La contraseña entra por STDIN (los argumentos se ven en la lista de procesos):
```powershell
("\set app_pwd '<contraseña generada>'", "\i 'backend/sql/mantenimiento/06_ROL_APLICACION.sql'") | & $psql -h localhost -U <superusuario> -d <base_nueva> -X -v ON_ERROR_STOP=1
```

4.3. Controles que aplica (todos dentro de `BEGIN ... COMMIT`; el script aborta en `Incidesec_test` e `incidesec_dev`):

| Control | Efecto |
|---|---|
| `GRANT CONNECT ON DATABASE` y `USAGE ON SCHEMA public` | El rol solo entra a esta base y al esquema `public` |
| `GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES` y `REVOKE TRUNCATE, REFERENCES, TRIGGER` | Lee y escribe datos; no vacía tablas ni altera restricciones |
| `eventos_auditoria`: solo `SELECT` e `INSERT` | La auditoría solo se lee y se agrega |
| `REVOKE DELETE ON credenciales_fuente, agentes_wazuh, resultados_ia, evaluaciones_correo` | Sin borrado en historiales y credenciales (defensa en profundidad; en varias los triggers ya lo impiden) |
| `REVOKE UPDATE, DELETE ON permisos` | El catálogo no se edita; el `INSERT` se conserva porque el alta de organizaciones lo completa con `ON CONFLICT DO NOTHING` |
| `REVOKE UPDATE, DELETE ON eventos_plataforma` y `REVOKE DELETE ON credenciales_salientes_fuente, administradores_plataforma, sesiones_plataforma, invitaciones_admin` | Historiales y plano de plataforma protegidos |
| `CREATE TRIGGER trg_proteger_auditoria_truncate BEFORE TRUNCATE ON eventos_auditoria` | El trigger por fila no cubre `TRUNCATE`; este sí. Con él la base queda con **34 triggers** |

`ordenes_correo` no tiene `REVOKE DELETE` en el script, pero su trigger `trg_proteger_ordenes_correo` ya impide el borrado.

4.4. La aplicación se conecta con `INCIDESEC_DB_URL`, `INCIDESEC_DB_USER` (`incidesec_app`) e `INCIDESEC_DB_PASSWORD`, solo por variables de la sesión. Con `ddl-auto=validate` Hibernate solo valida el esquema y nunca lo altera; Flyway sigue apagado.

Ejecución del paso 4 (2026-11-26): `backend/sql/mantenimiento/06_ROL_APLICACION.sql` se ejecutó sobre una base temporal propia de 49 tablas. Como `incidesec_app` ya existía, conservó su contraseña (el hash de `pg_authid` quedó idéntico) y solo concedió privilegios en esa base; después `05` dio 34 triggers sin FALLA. **NO EJECUTADO:** la aplicación completa conectada como `incidesec_app` sobre esta base. Las secuencias de `preparar-bd.ps1` y `preparar-bd.sh` ya lo incluyen, pero su ejecución real no consta aquí.

**Paso 5. Arrancar el backend con el bootstrap del SUPERADMIN.** Ver §7.2. Detener y volver a arrancar sin bootstrap. En la demo de Windows: `.\deploy\demo-windows\iniciar-demo.ps1 -Smtp -BootstrapSuperadmin` (primer arranque) y luego `.\deploy\demo-windows\iniciar-demo.ps1 -Smtp`.

### 8.3 Errores frecuentes

| Mensaje | Causa | Solución |
|---|---|---|
| `Base ... protegida: este script solo se aplica a una base nueva.` | Se apuntó a `Incidesec_test` o `incidesec_dev` | Crear una base nueva con otro nombre |
| `El esquema public de ... ya tiene tablas` | Segunda ejecución | Base nueva; el script no migra |
| `Catalogo inesperado ...` | Versión de PostgreSQL distinta o archivo alterado | Revisar la versión; la transacción no deja nada |
| `unrecognized configuration parameter "transaction_timeout"` | PostgreSQL anterior a 17 | Usar PostgreSQL 18 |
| `Datos iniciales: falta el esquema oficial` | Se ejecutó el 02 antes que el 01 | Ejecutar el 01 primero |
| `permission denied to create role` | El usuario no tiene `CREATEROLE` | Ejecutar el paso 4 con un superusuario |

### 8.4 Restauración

Un respaldo de una base existente se restaura con `pg_restore` en una base **nueva**, nunca encima de `Incidesec_test` ni de `incidesec_dev` (`backend/sql/README.md`, paso 2). Este esquema no sustituye a un respaldo: no contiene datos.

## 9. Verificación de una instalación correcta

1. **Verificación propia del 01.** Al terminar muestra `IncideSec esquema OFICIAL validado: 49 tablas, 596 columnas, 49 PK, 126 FK, 157 indices, 33 triggers, 13 funciones`. Si el catálogo difiere, lanza la excepción `Catalogo inesperado` y hace `ROLLBACK`. Cuenta tablas, columnas, PK, FK, índices, triggers y funciones del esquema `public`.
2. **Verificación propia del 02.** Comprueba que existan `permisos` y `evaluaciones_correo`, y al terminar que haya exactamente 37 permisos (`Datos iniciales cargados: 37 permisos`).
3. **Reconstrucción completa automatizada:** `backend\scripts\reconstruir-bd.ps1 -BdFinal` (desde `backend\`, con `INCIDESEC_TEST_DB_USER` e `INCIDESEC_TEST_DB_PASSWORD` cargados y un usuario con `CREATEDB`). Crea una base desechable `incidesec_recon_xxxxxxxx`, aplica el 01 y el 02 (dos veces el 02, para comprobar que es repetible), y comprueba:
   - catálogo `49/596/126/157/33/13` (tablas/columnas/FK/índices/triggers/funciones);
   - 37 permisos y la ausencia de usuarios antes del bootstrap;
   - la comparación del catálogo con `Incidesec_test` (solo lectura): se espera **cero diferencias**;
   - `PlataformaBdTemporalIT` (SUPERADMIN, TOTP, alta de organización, invitación, activación, aislamiento);
   - el arranque del JAR real, el login por HTTP con la cookie HttpOnly, el aislamiento entre dos organizaciones y que repetir el bootstrap no duplica nada;
   - la base se borra al final solo si su OID es el anotado (salvo `-Conservar`). No toca `Incidesec_test` ni `incidesec_dev`.
   **Estado: EJECUTADO con `-BdFinal` (2026-11-26), salida 0.** Las diferencias de catálogo con `Incidesec_test` son de forma: `attnum` por columnas borradas en `Incidesec_test`, CHECK e índices que PostgreSQL vuelve a escribir al restaurar un volcado, y CR de fin de línea en 2 funciones (el md5 sin CR es idéntico).
   **Discrepancia a revisar antes de ejecutarlo:** en `reconstruir-bd.ps1` (paso del JAR real, comprobación de `/api/auth/me`) el valor esperado sigue siendo 36 permisos (`@($me.permisos).Count -eq 36`), mientras que el catálogo y la propia comprobación `permisos: 37` del script son 37. Con 37 permisos esa línea fallaría. **POR_VERIFICAR** (lo corrige el coordinador, no esta documentación).
4. **Verificación manual de integridad:** `backend/sql/mantenimiento/05_VERIFICACION_INTEGRIDAD.sql` (solo lectura; copia actualizada a 49 tablas). Con `psql -X -d <base> -f ...` muestra una fila por comprobación con `OK`, `AVISO` o `FALLA`. Espera el catálogo `49/596/126/157/33/13` (o 34 triggers si ya se aplicó el `06`), 37 permisos, 6 permisos `CORREO_*`, los 2 triggers de `evaluaciones_correo`, veredictos coherentes, aislamiento entre organizaciones, un SUPERADMIN activo con TOTP confirmado y, en una instalación nueva, 0 organizaciones sin rol `ADMIN` y 0 usuarios sin rol (en `Incidesec_test` esas dos dan `AVISO` por los datos de las pruebas). **No se ejecutó** sobre una base reconstruida al redactar este documento.
5. **Prueba de código:** `DatosMaestrosSqlTest` comprueba que el 02 coincide con `Permisos.CATALOGO` y que 01 y 02 no contienen cuentas ni hashes.

## 10. Flujo de datos: correo, las dos IA, señal, incidente, riesgo y evidencia

```mermaid
flowchart TD
    A["Cliente SMTP envia un correo"] --> B["Servidor SMTP propio: acepta (250) y lo deja PENDIENTE_EVALUACION"]
    B --> C["POST /api/ingesta/correo: crea senales + senales_correo"]
    B --> D["POST /api/ingesta/correo/evaluaciones: crea evaluaciones_correo (PENDIENTE)"]
    D --> E["Proceso programado del backend"]
    E --> F["IA 1: clasificador TF-IDF + LinearSVC"]
    E --> G["IA 2: Nexo (Qwen local)"]
    F --> H["motor-correo-v1 (codigo determinista)"]
    G --> H
    H --> I{"veredicto"}
    I -- "ENTREGAR / RETENER_LIBERABLE / RETENER_NO_LIBERABLE" --> J["evaluaciones_correo DECIDIDA; el gateway aplica el veredicto"]
    I -- "BLOQUEAR (phishing o indicio de malware)" --> K["incidente automatico + incidente_senal; la senal pasa a ASOCIADA"]
    I -- "sin acuerdo o fallo" --> L["INCIERTA: sin veredicto, no se entrega"]
    K --> M["Una PERSONA evalua el riesgo: evaluaciones_riesgo (probabilidad x impacto)"]
    M --> N["Una persona sube evidencias del incidente: evidencias"]
    J --> O["ordenes_correo: liberar un RETENIDO exige aprobacion segun la politica"]
```

Lo que escribe cada paso en la base:

| Paso | Tablas | Quién |
|---|---|---|
| Llega el correo | `senales` (tipo `CORREO`) y `senales_correo`; opcionalmente `adjuntos_correo` | Backend, con la credencial `INGESTA` del servidor SMTP |
| Se solicita la evaluación | `evaluaciones_correo` en `PENDIENTE` (con `entrada`) | Backend, credencial `INGESTA` |
| Se evalúa | `evaluaciones_correo`: `resultado_clasificador`, `resultado_llm`, `categoria`, `veredicto`, `motivos`, `version_motor` | Backend (proceso programado) y motor determinista; **nunca decide solo un modelo** |
| Se entrega el veredicto | `gateway_estado` pasa a `PENDIENTE`, `EN_PROCESO`, `APLICADO` o `FALLIDO` | Servidor SMTP con la credencial `ORDENES` |
| Incidente automático | `incidentes`, `incidente_senal`, `evaluaciones_correo.incidente_id`; `senales.estado = ASOCIADA` | Backend, solo con `BLOQUEAR` y si la fuente tiene `incidentesAutomaticos`; `creado_por` es la persona designada en la configuración de la fuente |
| Riesgo | `evaluaciones_riesgo` | **Persona** (`RIESGOS_EVALUAR`). El spam no crea incidente y el riesgo P × I no es automático |
| Evidencia | `evidencias` | **Persona** (`EVIDENCIAS_GESTIONAR`) |
| Liberar un retenido | `ordenes_correo` | Personas con `CORREO_LIBERAR_SOLICITAR` y `CORREO_LIBERAR_APROBAR` (o `CORREO_LIBERAR_DIRECTO` si la política lo permite). Spam, phishing y malware no se liberan por ninguna vía ordinaria |

Contrato completo (momento de aceptación, estados del SMTP, motor, invariantes): `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md`. Estado de F8: ese documento lo marca "PROPUESTO, en implementación" (2026-11-25); esta guía describe el esquema, no declara F8 como validado.

## 11. Limitaciones conocidas

- **Flyway sigue apagado** (`spring.flyway.enabled=false`). Esta carpeta **no** es una migración de Flyway. Las migraciones `V1` a `V3` de `backend/src/main/resources/db/migration/` son la línea anterior (39 tablas) y no coinciden con esta base. Adoptar Flyway requiere autorización y respaldo verificable.
- **Situación de V3 (`longitud_minima`): confirmada con el SQL.** El 01 tiene `politicas_autenticacion.longitud_minima` con `DEFAULT 12` y CHECK entre 12 y 128, y `rotacion_intervalo_valor` con `DEFAULT 90`. La migración V3 (15, 15 a 128 y 30) **no se aplicó** en `Incidesec_test`, de donde sale el volcado. La aplicación impone 15 caracteres en el código (según el comentario de V3) y trata las filas de 12 como 15. **POR_VERIFICAR** si conviene incorporar V3 a la estructura oficial antes de congelarla.
- **Categorías de incidente y modelo de riesgo 5×5 por organización: no se cargan.** Cada organización los define; `matriz_riesgo_celdas` y `modelos_riesgo` empiezan vacías. Las plantillas de `backend/sql/riesgos/` esperan aprobación académica de los umbrales.
- **Modelos de IA en `BORRADOR`.** No hay modelo global validado en la instalación. Un modelo no validado no se presenta como aprobado en la interfaz, y el motor de correo marca `INCIERTA` con `MODELO_NO_VALIDADO` salvo en perfiles `lab` o `test`.
- **Despliegue.** `deploy\demo-windows\preparar-bd.ps1` y `deploy/staging/preparar-bd.sh` usan ahora `BD FINAL` 01 y 02 más `backend/sql/mantenimiento/05` y `06` (49 tablas y 37 permisos). **No se ejecutaron** sobre una base nueva al redactar este documento.
- **Rol de aplicación:** el paso 4 del §8 está sin ejecutar sobre 49 tablas. El `06` conserva la contraseña de un `incidesec_app` ya existente (rol global), pero sí le quita atributos privilegiados.
- **Sin datos de demostración.** `04_DATOS_DEMO_3_EMPRESAS.sql` (tres empresas ficticias) no existe: un administrador por organización exige contraseña y un INSERT necesitaría un hash fijo en el repositorio, que está prohibido. Diseño acordado: crear las organizaciones desde `/plataforma` con el SUPERADMIN.
- **Diccionario de datos:** `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` describe 47 tablas (547 columnas). Faltan `ordenes_correo`, `evaluaciones_correo` y las columnas de V8/V9. No se regeneró.
- **Reconstrucción real `-BdFinal` no ejecutada**; solo PostgreSQL 18.3 probado; la extensión no se necesita pero `transaction_timeout` exige PostgreSQL 17 o superior.
- **Diferencia cosmética de catálogo** (heredada de la comparación de la carpeta de 48 tablas): PostgreSQL reescribe `ARRAY['A'::varchar,...]::text[]` de forma equivalente en CHECK e índices parciales; normalizados, son iguales.

## 12. Preguntas de defensa

1. **¿Por qué una base nueva en vez de ejecutar V1 a V10?**
   Porque el esquema oficial sale del catálogo real de `Incidesec_test` ya probado (49 tablas). Una sola transacción, con verificación al final, evita instalar versiones intermedias o en mal orden.

2. **¿Cómo se garantiza que una organización no vea datos de otra?**
   Las FK entre tablas de negocio son compuestas `(organizacion_id, id)`: la base rechaza que una fila apunte a otra organización. Además la organización efectiva sale siempre de la sesión, nunca del cliente, y un recurso ajeno responde 404.

3. **¿Quién crea la primera cuenta y por qué no hay un INSERT?**
   El backend, en el bootstrap, con una contraseña temporal escrita en pantalla. Un INSERT necesitaría un hash fijo en el repositorio. La cuenta nace `PENDIENTE_MFA`, exige TOTP y la ventana de alta dura 60 minutos.

4. **¿Por qué hay triggers si la aplicación ya valida?**
   La aplicación puede fallar o alguien puede usar SQL directo. Los triggers impiden editar o borrar historiales y auditoría, reescribir un veredicto decidido, saltarse las transiciones de un agente y suspender al último SUPERADMIN.

5. **¿Decide una IA si un correo se entrega?**
   No sola. Un motor determinista exige que las dos IA coincidan (o una regla técnica de adjunto peligroso). Si discrepan o fallan, la evaluación queda `INCIERTA` y el correo no se entrega ni se borra. El esquema impide además combinaciones inválidas (por ejemplo `ENTREGAR` con categoría `SPAM`).

6. **¿Quién evalúa el riesgo?**
   Una persona, con probabilidad por impacto en una matriz 5×5; el valor y el nivel salen de la matriz del backend. La FK compuesta a `matriz_riesgo_celdas` impide guardar un valor o nivel que no esté en la matriz. La IA no calcula el riesgo oficial.

7. **¿Qué privilegios tiene la aplicación en PostgreSQL?**
   Un rol sin superusuario ni `CREATEDB`: lectura y escritura de datos, sin `TRUNCATE`, sin borrar historiales y solo lectura y agregado en la auditoría. Los roles son globales del clúster, por eso no se cambian contraseñas de roles que usen otras bases.

8. **¿Está la base congelada?**
   Está verificada y lista: la reconstrucción real, los triggers, la verificación y el rol se comprobaron el 2026-11-26. La congelación formal espera la decisión sobre V3 y el cierre de F8, F9 y las IA, como pidió el propietario.

## 13. Cómo explicarlo en voz alta

"La base de IncideSec tiene 49 tablas en PostgreSQL y se instala desde cero con dos archivos. El primero crea toda la estructura en una sola transacción y comprueba al final que el catálogo sea exactamente el esperado: 49 tablas, 126 claves foráneas, 33 triggers. El segundo carga lo único global que necesita el sistema: el catálogo de 37 permisos. Después creamos un rol de aplicación con privilegios mínimos.

Las tablas se agrupan por módulos: seguridad, organizaciones, plataforma, incidentes, riesgos, evidencias, señales, integraciones, correo, Wazuh, IA y auditoría. Cada organización está aislada porque las claves foráneas incluyen su identificador. Los historiales no se pueden editar ni borrar porque lo impiden triggers de la propia base.

Ninguna cuenta se crea con SQL. El primer administrador de plataforma lo crea el backend al arrancar, con una contraseña temporal que escribimos en pantalla, y exige segundo factor. Ese administrador crea las organizaciones y envía una invitación de 72 horas a cada administrador.

Para el correo, cada mensaje pasa por dos IA y un motor determinista decide: solo hay veredicto si coinciden. Si es phishing se abre un incidente automático, pero el riesgo y las evidencias los registra siempre una persona."

## 14. Archivos relacionados y fuentes

| Qué | Dónde |
|---|---|
| Esquema oficial | `backend/sql/propuestas/BD FINAL/01_ESQUEMA_COMPLETO.sql` |
| Datos iniciales | `backend/sql/propuestas/BD FINAL/02_DATOS_INICIALES.sql` |
| Contrato de la evaluación de correo (F8) | `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md` |
| Origen de `evaluaciones_correo` (comentarios del porqué) | `backend/sql/propuestas/V10__evaluaciones_correo.sql` y su `_ROLLBACK.sql` |
| Reconstrucción automatizada | `backend/scripts/reconstruir-bd.ps1` (interruptor `-BdFinal`) |
| Script de rol de aplicación (mantenimiento, 49 tablas) | `backend/sql/mantenimiento/06_ROL_APLICACION.sql` (versión de 48 tablas, histórica: `docs/sql/BASE DE DATOS FINAL 48 TABLAS/06_ROL_APLICACION.sql`) |
| Verificación de integridad (mantenimiento, 49 tablas) | `backend/sql/mantenimiento/05_VERIFICACION_INTEGRIDAD.sql` (versión de 48 tablas, histórica, en la carpeta `docs/sql/BASE DE DATOS FINAL 48 TABLAS/`) |
| Diccionario de datos (47 tablas, desactualizado) | `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` |
| Decisión de la estructura oficial | `docs/estado/DECISIONES_TECNICAS.md`, D-DB-56 |
| Inventario y depuración de todo el SQL | `docs/estado/INVENTARIO_DEPURACION_SQL.md` |
