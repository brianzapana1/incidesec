# Consolidación final: arquitectura de integraciones, roles y esquema de datos

Fecha: 2026-11-13.

> **Nota (2026-11-13):** la precongelación del modelo (V6, V7 y ensayo) está en `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md`. V7 y la confirmación del SUPERADMIN están IMPLEMENTADAS y ensayadas, pero NO aplicadas; el esquema no está congelado.
>
> **Nota de actualización (2026-11-13, cierre de BD):** V6 y V7 están **APLICADAS en `Incidesec_test`** (47 tablas). Las menciones «no aplicada» de este documento son históricas. Vigente: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`.

Alcance: hito «Consolidación final de arquitectura, integraciones y base de datos». Cubre las Fases A, B, C, D y F, y prepara la E.

**Estado:** hay código **implementado y probado con un Wazuh simulado y un DNS simulado**. La integración real **no está validada**: la VM de Azure está apagada y no se tocó. El esquema final está **propuesto**: no se aplicó ninguna migración.

## 0. Resumen ejecutivo

| Tema | Decisión | Estado |
|---|---|---|
| Fuentes admitidas | Gateway SMTP **obligatorio**; Wazuh **opcional**; registro manual dentro de incidentes | Decisión de producto |
| Integraciones externas | Solo lectura o recepción. Nunca se modifican, borran ni sobrescriben datos de origen | Lista cerrada de operaciones Wazuh: implementada y probada |
| Wazuh por empresa | Dos modalidades: **DEDICADA** (la declara el ADMIN, la verifica el servidor y la **confirma el operador**) y **COMPARTIDA** (asignación por agente, A1) | Implementada con simulador |
| Asistente Wazuh | `POST /api/integraciones/fuentes/{id}/wazuh/verificar`: verificación de solo lectura en 9 pasos (si no hay `managerUrl`, el Manager figura como `OMITIDO`) | Implementado con simulador |
| Asistente del gateway | `POST /api/integraciones/fuentes/{id}/correo/verificar`: MX, credencial, fuente activa y eventos. El estado se deriva | Implementado con DNS simulado |
| Credenciales de Wazuh desde la interfaz | Requieren **una tabla nueva** (secreto cifrado y recuperable) | **Propuesta V7**, no aplicada |
| SUPERADMIN | V6 (5 tablas), código listo y apagado | Propuesta V6, no aplicada |
| Esquema final | **47 tablas** = 41 + V6 (5) + V7 (1) | Propuesto; requiere aprobación |
| Nexo | Guías aprobadas con enlaces oficiales verificados; solo deja salir enlaces aprobados | Implementado |
| Producción | **NO-GO** (`docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`) | Sin cambio |

## 1. Estado recuperado

- Commits del hito anterior verificados con `git log`: `39ff396`, `9120e93`, `7791907`, `7083a4e` y `2caebd1`. No había trabajo posterior. Las cadenas Postman «Solicitar → Aprobar» siguen respondiendo 409 `AGENTE_NO_ASIGNADO` (documentado; ver §11).
- Inventario físico de `Incidesec_test`, leído el 2026-11-13 con una conexión de solo lectura (`transaction_read_only=on`):

| Medida | Valor |
|---|---|
| Tablas | **41** |
| Columnas | 484 |
| FK | 102 |
| Índices | 127 |
| Triggers | 24 |
| Tablas de V6 (`administradores_plataforma`, `invitaciones_admin`) | Ausentes |
| `flyway_schema_history` | Ausente |
| Permisos del catálogo | 31 |

- `incidesec_dev`: no se consultó (sigue documentada con 34 tablas, D-DB-02).

## 2. Decisiones consolidadas

| Id | Decisión |
|---|---|
| D-PROD-01 | IncideSec no es un SIEM, SOC, antispam, servicio de buzones ni instalador de agentes. Integra señales, evalúa riesgo, gestiona incidentes y evidencias, asigna responsables y conserva la trazabilidad |
| D-PROD-02 | Gateway de correo obligatorio para la **habilitación operativa** de una organización. Wazuh es opcional. Registro manual autorizado |
| D-WZ-10 | Lista cerrada de operaciones Wazuh (`OperacionesWazuh`). Solo se permiten 4: `POST /security/user/authenticate` (emite un JWT), `GET /`, `GET /agents?…` y `POST /{índice}/_search`. Cualquier otra se rechaza antes de salir del servidor |
| D-WZ-11 | Modalidades DEDICADA y COMPARTIDA (`VinculacionWazuh`, §4.2) |
| D-GW-01 | El gateway se instala y administra fuera de IncideSec. IncideSec lo comprueba en solo lectura y deriva su estado. No hay acciones remotas (liberar, borrar, retener, cambiar políticas o DNS) |
| D-IA-42 | Nexo usa guías aprobadas (`ia/guias-integraciones.json`). Su salida solo conserva enlaces de esas guías |
| D-DB-50 | Esquema final propuesto de 47 tablas (V6 + V7 en una sola ventana de cambio); §8 |

## 3. Roles y permisos

Se reutiliza el RBAC actual. No se crean permisos nuevos: hacerlo exigiría insertar filas en `permisos`, que es un cambio persistente.

| Necesidad del producto | Permiso que la cubre | Comentario |
|---|---|---|
| Leer la configuración y el estado de integraciones | `FUENTES_LEER` | Lista de fuentes y su verificación guardada |
| Gestionar conexiones, probar la conexión, sondear, verificar el gateway | `FUENTES_GESTIONAR` | Los endpoints nuevos lo exigen (403 sin él; `VerificacionGatewayIT`) |
| Registrar o rotar credenciales | `FUENTES_GESTIONAR` + reautenticación | Ya se usa así para las credenciales del colector. Hará lo mismo para V7 |
| Solicitar y autorizar agentes | `AGENTES_SOLICITAR`, `AGENTES_APROBAR` | Sin cambio. La aprobación exige reautenticación |
| SUPERADMIN | Identidad global separada (V6) | Sin sesión organizacional: no lee incidentes, evidencias, correos, señales ni conversaciones. Nunca conoce contraseñas de clientes ni ve secretos en claro |

Separar «probar» de «gestionar» se clasifica como **conveniente pero prescindible**.

La autorización está en el servidor (`@PreAuthorize`). La organización sale siempre de la sesión. Un recurso ajeno responde 404.

## 4. Wazuh opcional y autogestionado

### 4.1 Flujo del asistente (Integraciones → Fuentes → Verificar conexión)

1. **Preparación** (fuera de IncideSec). La página Fuentes muestra una guía con enlaces oficiales verificados el 2026-11-13: instalación, agentes Windows, variables de despliegue (GPO, Intune, RMM), `agent.conf`, Microsoft Defender, RBAC de la API y certificados.
2. **Conectividad.** Fuente WAZUH con la URL del Indexer (`endpointPublico`), la del Manager API (`managerUrl`) y `modalidad`. El destino pasa por `DestinoSaliente`: https, puertos permitidos, IP fijada, sin redirecciones y sin direcciones internas, salvo los recursos que el operador administra.
3. **Credenciales.** Hoy son una referencia `env:INCIDESEC_WAZUH_CRED_*` del operador, ligada a la organización y al destino. Con V7 se cargarán desde la interfaz (§8.2).
4. **Verificación de solo lectura** (`WazuhPullService.inspeccionar`). Pasos: `INDEXER_DESTINO`, `INDEXER_CREDENCIAL`, `INDEXER_AUTENTICACION` (TLS verificado; devuelve `cluster_uuid` y la versión), `INDEXER_LECTURA` (`_search` con `size:0`), `MANAGER_DESTINO`, `MANAGER_CREDENCIAL`, `MANAGER_AUTENTICACION`, `MANAGER_INFO` y `MANAGER_AGENTES` (hasta 500, sin el `000`).
   - Cada paso falla por separado con un código cerrado. El texto remoto se limpia de caracteres de control y de formato.
5. **Prueba de acceso.** Si el Indexer autenticó, `INDEXER_LECTURA` salió OK y devolvió `cluster_uuid` (y la instancia coincide con el endpoint actual), el servidor guarda `configuracion.verificacion` (instancia, `cluster_uuid`, versiones, modalidad, fecha y quién verificó), bajo un bloqueo por instancia (`pg_advisory_xact_lock`).
   - El cliente nunca puede escribir esa clave: `FuenteService` la descarta. Editar la fuente borra la prueba.
6. **Agentes.** La respuesta marca qué agentes visibles son incorporables. La solicitud y la aprobación siguen en la pantalla Agentes, con reautenticación.
7. **Habilitación.** Se activa la fuente y se sondea a pedido. Las alertas entran como señales PENDIENTES.

El JSON de metadatos **no** es un formato nativo de Wazuh ni prueba la titularidad. No se implementó la importación: es prescindible.

### 4.2 Dedicada frente a compartida (A1 ampliado; `VinculacionWazuh`)

| Estado | Condición | Agentes incorporables |
|---|---|---|
| `COMPARTIDA` (por defecto) | Modalidad no dedicada | Solo los asignados por el operador (`INCIDESEC_WAZUH_ASIGNACIONES`), como en A1 |
| `DEDICADA_SIN_VERIFICAR` | Dedicada sin prueba vigente (credencial válida, **permiso de lectura** y `cluster_uuid`), o con una prueba de otra instancia (se cambió el endpoint) | Solo los asignados por el operador |
| `CONFLICTO` (interno; al cliente se informa `DEDICADA_SIN_CONFIRMAR`) | Otra organización demostró acceso a la **misma** instancia (mismo host:puerto o mismo `cluster_uuid`), o el operador asignó o confirmó la instancia para otra | Solo los asignados por el operador. **Falla cerrada** para ambas |
| `DEDICADA_SIN_CONFIRMAR` | Prueba vigente, sin conflicto, pero el operador **no confirmó** la instancia como dedicada a la organización | Solo los asignados por el operador |
| `DEDICADA_VERIFICADA` | Prueba vigente, sin conflicto y **confirmada por el operador** (`INCIDESEC_WAZUH_ASIGNACIONES` con `uuid-org@host:puerto=*`; con V6, decisión auditable del SUPERADMIN) | Todos los de esa instancia, sin asignación por agente |

**Por qué hace falta la confirmación del operador (auditoría del 2026-11-13, A-1 y A-3).** Poseer una credencial válida prueba el **acceso**, no la **propiedad**:
- La credencial de un Wazuh compartido ve todos sus agentes.
- Un proxy propio puede reescribir el host y el `cluster_uuid`.

La versión inicial de este hito autorizaba con la sola verificación; se corrigió antes del commit. La configuración del operador es coherente o el arranque falla: una instancia no puede ser dedicada a dos organizaciones, ni dedicada a una y tener agentes asignados a otra.

Qué sigue siendo autogestionado: la declaración, la conexión, la verificación, la solicitud y la aprobación de agentes. El operador solo decide la propiedad de la instancia, una vez por instalación y no por agente.

La respuesta solo lista los agentes que la organización puede incorporar; del resto, solo el número (A-2).

La regla se aplica en tres puntos:
- Al solicitar y al aprobar (`AgenteService.exigirAsignado`).
- En cada sondeo (`WazuhPullService`, `retainAll`).
- Sigue vigente el bloqueo por identidad (instancia + agente).

El host, la IP o el nombre de máquina nunca bastan como prueba de propiedad.

**Límites conocidos:**
- Un servidor propio que responda con el `cluster_uuid` ajeno puede dejar en `CONFLICTO` la instancia de otra organización. Es una denegación, no una apropiación, y requiere conocer ese identificador.
- Si el operador confirma por error una instancia ajena, la organización la verá completa: la confirmación es una decisión de confianza.
- Revelar `CONFLICTO` sería un oráculo de que otra organización usa la instancia; por eso se oculta al cliente y queda en la auditoría.

### 4.3 Solo lectura

- `OperacionesWazuh` es una lista cerrada; además, el cliente HTTP solo admite GET y POST.
- `/agents` solo admite `select`, `limit` y hasta 100 ids, y el índice solo puede ser `wazuh-alerts-*` (validado también al guardar la fuente).
- Una operación fuera de la lista falla con el código cerrado `OPERACION_NO_PERMITIDA`, no con un 500.
- La prueba verifica cada petición recibida por el simulador. Fuera de la lista se rechazan, entre otras, estas operaciones:
  - DELETE de agentes.
  - PUT de grupos o de Active Response.
  - `_delete_by_query`, `_bulk`, `_doc` y `_settings`.
  - `/manager/configuration`.
  - Rutas con `..`.
- La búsqueda de la verificación usa `size:0`: no descarga documentos.

### 4.4 Piloto compartido frente a dedicado

- **Piloto 1** (Azure como instalación dedicada de una organización de prueba): demuestra el recorrido autogestionado. El operador interviene en dos puntos: confirma la instancia (`=*`) y, hasta que se apruebe V7, carga la credencial.
- **Piloto 2** (Laboratorio A = `001`, B = `002`): instalación compartida con asignación del operador.
  - Las dos fuentes demostrarán acceso a la misma instancia, así que cualquier dedicada sobre ella queda en `CONFLICTO`. Es lo correcto.
  - **Sin DLS verificado en el Indexer no hay aislamiento completo en el origen.** El aislamiento en IncideSec sí está probado.
  - No se presenta como dos instalaciones independientes.

## 5. Gateway SMTP obligatorio

### 5.1 Asistente (Integraciones → Fuentes → fuente Correo → Verificar conexión)

- **Configuración** (`configuracion_no_secreta`): `dominio` y `gatewayHost`, validados como nombres DNS en minúsculas. Se conserva `gateway` (etiqueta).
- **Pasos:** `CONFIGURACION`, `DNS_MX` (consulta MX pública por JNDI DNS; nunca modifica DNS), `CREDENCIAL_COLECTOR` (credencial vigente en `credenciales_fuente`), `FUENTE_ACTIVA` y `EVENTOS` (ejecuciones del colector autenticado).
- **Estado derivado en cada consulta** (no se guarda):

| Estado | Condición |
|---|---|
| `PENDIENTE_CONFIGURACION` | Falta el dominio, el gateway o una credencial vigente, o la fuente está inactiva |
| `DNS_NO_VALIDO` | El MX no apunta al gateway, o el DNS no respondió |
| `ESPERANDO_EVENTOS` | Configurado, pero sin ningún evento recibido |
| `OPERATIVO` | Hay eventos en las últimas 24 h |
| `DEGRADADO` | Hubo eventos antes, pero ninguno en las últimas 24 h |

- **Límite:** sin latido del colector, un dominio con poco correo se verá DEGRADADO. Está anotado como `shortcut`.
- IncideSec no instala Postfix ni Rspamd, no cambia Cloudflare ni ningún DNS, y no libera, borra ni retiene mensajes.

### 5.2 Resultados del gateway que se distinguen

Entregado, con advertencia, rechazado, diferido, retenido, liberado por un operador y error de entrega. Se registran como señales **solo si el colector los envía con evidencia**.
- Un rechazado no se atribuye a un buzón.
- HOLD no se declara operativo sin una cola real configurada y probada (hito de correo real).

### 5.3 Colector

**Recomendación:** entrega HTTPS al adaptador existente (`/api/ingesta/correo`, credencial de máquina, idempotencia por lote), con un búfer local persistente en el gateway (cola en disco con reintento exponencial).
- Así, la caída de IncideSec o de Nexo nunca bloquea el SMTP: el milter acepta según la política propia de Rspamd, y la notificación a IncideSec es asíncrona.
- La idempotencia del adaptador absorbe los reenvíos.
- **Diseñado, no implementado**: es parte del gateway, en el hito de correo.

### 5.4 Política de activación y degradación (diseño; NO activada)

| Momento | Regla |
|---|---|
| Antes de activar | La organización entra, gestiona administradores y configura el gateway |
| Habilitación operativa | Requiere al menos una fuente CORREO en `OPERATIVO`. Se registra como evento de auditoría (y en `eventos_plataforma` con V6) |
| Caída posterior | Pasa a `DEGRADADO` y genera una alerta administrativa: se reutiliza `notificaciones` con `tipo='OTRA'`, sin DDL. **Nunca** se bloquean evidencias, respuestas ni incidentes existentes |

El bloqueo de la habilitación no se activa hasta validar el gateway real (hito siguiente).

## 6. Nexo

- `ia/guias-integraciones.json`: 10 guías (Wazuh; asistente; agentes y GPO; grupos y Defender; credenciales de servicio; TLS y red; errores del módulo; gateway; DNS/MX/SPF/DKIM/DMARC; señal frente a incidente).
  - Cada guía tiene texto en español e inglés y enlaces oficiales. El cargador rechaza cualquier sitio fuera de `documentation.wazuh.com`, `docs.rspamd.com` y `www.rfc-editor.org`.
  - `postfix.org` respondió 402 a la verificación automática y quedó fuera.
- Entran como bloque **confiable** del sistema, solo si la pregunta trata el tema (máximo 3) o si la pantalla es Fuentes. No son datos de ninguna organización.
- `ChatService.enlaces`: en vivo y al final, toda URL que no sea de las guías se sustituye por «(enlace no verificado)».
- Las guías dicen que IncideSec y Nexo no instalan ni cambian Wazuh, el gateway ni el DNS, y que Nexo nunca pide secretos.
- Siguen vigentes las defensas contra la inyección, la redacción de secretos e IA-01. Nexo no tiene ninguna herramienta de escritura.

## 7. Auditoría de las 41 tablas (qué cubre el nuevo alcance)

| Grupo | Tablas | ¿Cubre el alcance consolidado? |
|---|---|---|
| Identidad y acceso | `organizaciones`, `usuarios`, `roles`, `permisos`, `usuario_roles`, `rol_permisos`, `sesiones` | Sí. `organizaciones.activa` sirve para pendiente y suspendida. La habilitación operativa se deriva (§5.4) |
| Seguridad de cuenta | `politicas_autenticacion`, `historial_contrasenas`, `factores_mfa`, `desafios_verificacion`, `codigos_recuperacion_mfa` | Sí |
| Incidentes | `activos`, `categorias_incidente`, `incidentes`, `acciones_seguimiento`, `evidencias`, `incidente_senal` | Sí. El panel de actividad contextual reutiliza `incidente_senal` |
| Riesgo | `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo` | Sí |
| Señales e ingesta | `senales`, `senales_correo`, `adjuntos_correo`, `senales_wazuh`, `ejecuciones_ingesta` | Sí. La actividad informativa frente a la señal se puede derivar de `senales_wazuh.nivel` o `rule.id` (umbral configurable); un estado nuevo exigiría cambiar un CHECK (prescindible) |
| Fuentes | `fuentes_integracion` (+ JSONB no secreto), `credenciales_fuente` (huellas de claves entrantes), `agentes_wazuh` | Sí, salvo los **secretos salientes recuperables** (§8.2) |
| Correo y política | `politicas_correo`, `despliegues_politica_correo` | Sin uso en este hito. Se conservan (diseño previo; acciones remotas fuera de alcance) |
| IA | `conjuntos_datos_ia`, `modelos_ia`, `evaluaciones_ia`, `resultados_ia`, `conversaciones_ia`, `mensajes_ia` | Sí. Las guías son un recurso, no tablas |
| Operación | `eventos_auditoria`, `notificaciones`, `politicas_retencion`, `configuracion_organizacion` | Sí. `notificaciones` admite `tipo='OTRA'` para la degradación |

**Hallazgos:**
- **H-DB-1 (necesario, seguridad).** No hay dónde guardar un secreto saliente recuperable y cifrado: hoy dependen de variables del operador. Tampoco se pueden configurar desde la interfaz.
- **H-DB-2 (necesario, producto).** SUPERADMIN, invitaciones, sesiones y eventos de plataforma, y la verificación de dominio: V6.
- **H-DB-3 (conveniente).** La búsqueda entre organizaciones por `verificacion.instancia` y `cluster_uuid` recorre el JSONB. Un índice parcial de expresión lo aceleraría. Con el volumen de laboratorio no hace falta.
- **H-DB-4 (conveniente, prescindible para la versión académica).** Una tabla de asignaciones y confirmaciones del operador gestionable por SUPERADMIN, en lugar de la variable `INCIDESEC_WAZUH_ASIGNACIONES` (agentes y `=*`). Sin ella, cada instalación dedicada nueva exige editar una variable del operador, una vez por instalación. Es candidata a la primera excepción justificada tras la congelación si el piloto lo exige.
- **H-DB-5 (prescindible).** Un estado `INFORMATIVA` en `senales.estado`.
- **H-DB-6 (futuro).** Una secuencia en la BD para el orden fino con varias réplicas (límite de `MarcaTiempo`).

## 8. Propuesta única de esquema final

### 8.1 Clasificación de cambios

| Cambio | Clasificación | Incluido |
|---|---|---|
| V6: `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`, `verificaciones_dominio`, `invitaciones_admin` | Necesario para el producto (SUPERADMIN, alta de organizaciones) | **Sí** |
| V7: `credenciales_salientes_fuente` | Necesario para la seguridad (secretos cifrados por organización y fuente; sin credenciales globales) y para el producto (configurar desde la interfaz) | **Sí** |
| Índice de expresión sobre `verificacion` | Conveniente | No |
| Tabla de asignaciones del operador | Conveniente pero prescindible | No |
| Estado `INFORMATIVA` en `senales` | Conveniente pero prescindible | No |
| Secuencia de auditoría con varias réplicas | Futura | No |
| Permisos nuevos (probar, sondear, credenciales) | Prescindible (se reutiliza `FUENTES_GESTIONAR`) | No |

**Resultado: 41 + 5 + 1 = 47 tablas.**

### 8.2 V7 `credenciales_salientes_fuente` (por qué no alcanza lo existente)

Archivos: `backend/sql/propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql` y su `_ROLLBACK.sql`.

Por qué no se puede reutilizar ninguna estructura existente:
- `credenciales_fuente` guarda la **huella** de claves entrantes: no se puede volver al secreto, y una conexión saliente lo necesita.
- `configuracion_no_secreta` es, por contrato y por validación, no secreta.
- `referencia_secreto` es un identificador.

| Columna | Tipo | Regla |
|---|---|---|
| `id` | UUID PK | `gen_random_uuid()` |
| `organizacion_id`, `fuente_id` | UUID | FK compuesta a `fuentes_integracion` (misma organización); trigger: la fuente debe ser WAZUH |
| `proposito` | VARCHAR(10) | `INDEXER` o `MANAGER` (identidades separadas) |
| `usuario` | VARCHAR(128) | `^[A-Za-z0-9._@-]{1,128}$` (sin `:`) |
| `secreto_cifrado` | BYTEA | Nonce (12) + cifrado + etiqueta (16); entre 29 y 2048 bytes |
| `clave_version` | VARCHAR(40) | `v<n>:<12 hex>` (rotación de la clave maestra) |
| `estado` | VARCHAR(10) | `ACTIVA` o `REVOCADA`, coherente con `revocada_*` |
| `creada_por`, `revocada_por` | UUID | FK compuesta a `usuarios` |
| `creada_at`, `ultimo_uso_at`, `revocada_at` | TIMESTAMPTZ | — |

Índices y triggers:
- Índice único parcial: una sola credencial ACTIVA por `(fuente, propósito)`. Índice `(organizacion_id, fuente_id)`.
- Trigger: sin DELETE, una REVOCADA no cambia, la identidad es inmutable, y el secreto solo se vuelve a cifrar con otra `clave_version`.
- Trigger: la fuente debe ser de tipo WAZUH.

Cifrado (código pendiente de la aprobación):
- **AES-256-GCM de la JCA**: no es un cifrado casero.
- Datos asociados: `organizacion|fuente|propósito|versión`. Copiar el cifrado a otra fila u otra empresa no lo descifra.
- La clave maestra está fuera de la BD:
  - Linux: systemd credentials o Docker secrets.
  - Laboratorio Windows: DPAPI del lanzador. Así se elimina la dependencia exclusiva de DPAPI.
- La API nunca devuelve el secreto: solo `usuario`, `estado` y las fechas.
- Registrar o rotar exige `FUENTES_GESTIONAR` y reautenticación, y queda auditado.

### 8.3 Antes y después

| | Hoy (`Incidesec_test`) | Tras V6 | Tras V6 + V7 |
|---|---|---|---|
| Tablas | 41 | 46 | **47** |
| Triggers propios añadidos | — | +2 (último SUPERADMIN, `updated_at`) + 1 (eventos de plataforma inmutables) | +2 (proteger, validar) |

Cifras de columnas, FK e índices tras la migración: **por medir en el ensayo**. No se estiman.

### 8.4 DER de las tablas nuevas

```mermaid
erDiagram
    organizaciones ||--o{ fuentes_integracion : tiene
    fuentes_integracion ||--o{ credenciales_salientes_fuente : "consulta con (V7)"
    usuarios ||--o{ credenciales_salientes_fuente : "crea / revoca"
    administradores_plataforma ||--o{ sesiones_plataforma : abre
    administradores_plataforma ||--o{ eventos_plataforma : registra
    organizaciones ||--o{ eventos_plataforma : "afecta (opcional)"
    organizaciones ||--o{ verificaciones_dominio : verifica
    organizaciones ||--o{ invitaciones_admin : invita
    usuarios ||--o| invitaciones_admin : "ADMIN inicial"
```

### 8.5 Estrategia de migración, respaldo y rollback

1. **Respaldo verificable** de `Incidesec_test`: `pg_dump -Fc` + `pg_restore --list` + SHA-256. Ya existe uno previo a V6 del 2026-11-12; hay que repetirlo justo antes.
2. **Ensayo en una base temporal** (patrón `backend/scripts/ensayo-plataforma.ps1`), en este orden:
   1. Esquema de 41 tablas.
   2. V6 (46) y luego V7 (47).
   3. Pruebas de integración temporales: `PlataformaBdTemporalIT` y una nueva para V7.
   4. ROLLBACK V7 y luego V6 (vuelve a 41).
   5. Volver a aplicar V6 y V7 (47).
   6. Eliminar la base temporal.
3. **Solo con aprobación expresa:** aplicar V6 y V7 en `Incidesec_test` con estrategia C (`aplicar-sql.ps1`), como V4 y V5.
4. **Validar:** conteos del catálogo; regresión completa (unitarias, integración, `EmpaquetadoIT`, `probar-arranque.ps1`, frontend); plataforma habilitada en el laboratorio (E2E `plataforma.spec.ts`).
5. **Rollback:** scripts `_ROLLBACK` (V7 y luego V6) o restauración del respaldo.

`incidesec_dev` no se toca. Flyway sigue apagado; adoptarlo es una decisión aparte.

### 8.6 Impacto en el código (IMPLEMENTADO el 2026-11-13, commit `5eced53`; ensayado, NO aplicado)

Estado de cada punto tras la implementación. Detalle en `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md`.

- **Nuevos:** `CredencialSalienteRepositorio`, `CifradoCredenciales` (AES-GCM con datos asociados) y endpoints `GET` y `POST /api/integraciones/fuentes/{id}/credenciales-salientes` y `POST .../credenciales-salientes/{proposito}/revocar`, con reautenticación. No hay `DELETE`: revocar marca la credencial como REVOCADA.
- **`WazuhPullService`:** prefiere la credencial V7. Si la fuente tiene una del propósito (en cualquier estado), no vuelve a la referencia `env:` del laboratorio (A5).
- **Pruebas:** temporal V7, cifrado (datos asociados cruzados = fallo) y fuga de secretos en registros y respuestas.
- **Frontend:** un formulario de identidad de servicio que nunca vuelve a mostrar el secreto.

- **Estado (2026-11-13):** IMPLEMENTADO y ENSAYADO en base temporal; V7 NO aplicada en `Incidesec_test`. Frontend: `CredencialesDialog` en Fuentes (no vuelve a mostrar el secreto).

### 8.7 Diccionario de datos

- Tablas existentes: `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql` (comentarios por columna).
- V6: comentarios en `V6__plataforma_superadmin_PROPUESTA.sql`.
- V7: §8.2.
- El diccionario académico completo se genera **después** de aplicar y validar (Fase G), desde el catálogo real, para no documentar cifras estimadas.

## 9. Trazabilidad requisito → persistencia

| Requisito consolidado | Persistencia | Estado |
|---|---|---|
| Alta de organizaciones e invitación del ADMIN | `organizaciones`, `usuarios`, `invitaciones_admin` (V6) | Código listo y apagado; V6 sin aplicar |
| Identidad SUPERADMIN separada | `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma` (V6) | Ídem |
| Verificación del dominio corporativo | `verificaciones_dominio` (V6) | Solo diseñada |
| Gateway obligatorio: configuración | `fuentes_integracion` CORREO + JSONB (`dominio`, `gatewayHost`) | Implementado |
| Gateway: estado y salud | Derivado de `ejecuciones_ingesta` + `credenciales_fuente` | Implementado |
| Gateway: alerta de degradación | `notificaciones` (`OTRA`) | Diseñado |
| Wazuh: conexión y modalidad | `fuentes_integracion` WAZUH + JSONB (`modalidad`, `verificacion`) | Implementado |
| Wazuh: credenciales de servicio cifradas | `credenciales_salientes_fuente` (V7) | Propuesto |
| Wazuh: agentes autorizados | `agentes_wazuh` (+ asignación del operador en modo compartido) | Implementado |
| Alertas y actividad | `senales` + `senales_wazuh` / `senales_correo` | Implementado |
| Auditoría de verificaciones | `eventos_auditoria` (`WAZUH_VERIFICACION`, `GATEWAY_VERIFICACION`) | Implementado |
| Guías de Nexo | Recurso versionado (no tabla) | Implementado |

## 10. GO/NO-GO para congelar el modelo de datos

**Veredicto: NO-GO todavía.** La propuesta está lista para que el estudiante la revise.

Criterios para declarar congelado el modelo:
1. Aprobación expresa del estudiante de V6 + V7 (47 tablas) o de una alternativa.
2. Ensayo en una base temporal con ida, vuelta e ida, y pruebas temporales aprobadas.
3. Respaldo verificable inmediatamente anterior.
4. Aplicación en `Incidesec_test` y conteos del catálogo registrados (tablas, columnas, FK, índices, triggers).
5. Regresión completa y arranque real verificados tras la aplicación.
6. Código de V7 implementado y probado, y plataforma probada con HTTP real (E2E).
7. A partir de ahí, todo cambio de esquema es una **excepción justificada** con su propio registro en DECISIONES_TECNICAS.

## 11. Pendientes y riesgos

- **Auditoría del 2026-11-13** (`auditor-incidesec`): 0 críticos, 3 altos, 6 medios y 8 bajos.
  - Corregidos antes del commit: A-1, A-2 y A-3 (confirmación del operador y lista filtrada), M-1 (prueba exige permiso de lectura), M-2 (`CONFLICTO` no se revela), M-5 (bloqueo de instancia al aprobar), M-6 (índice restringido), B-1 y B-2 (parámetros de `/agents` y código cerrado), B-3 parcial (filtro de enlaces sin distinción de mayúsculas y para `//host`), B-6 (textos i18n) y B-7 (V7).
  - Aceptados y registrados:
    - M-3: una fuente desactivada sigue contando como acceso demostrado (falla cerrada).
    - M-4: aprobar sin endpoint no exige asignación; el sondeo es la barrera definitiva, decisión de A1.
    - B-3 resto: un dominio sin esquema no se filtra, pero la interfaz nunca lo convierte en enlace.
    - B-4: el título remoto como texto, ya delimitado.
    - B-5: `verificacion` visible a quien tiene `FUENTES_LEER` (identificadores internos, no secretos).
    - B-8: el resultado de la consulta MX distingue «sin MX» de «DNS no disponible».

- **Wazuh real:** contrato de búsqueda, `cluster_uuid` real, DLS por organización, E2E A↔B y Piloto 1. Todo NO EJECUTADO (VM apagada).
- **Credenciales desde la interfaz:** dependen de V7.
- **Gateway real:** VPS, Postfix, Rspamd, TLS, MX, HOLD y colector con búfer (hito de correo). Nada se presenta como ejecutado.
- **Postman:** las cadenas «Solicitar → Aprobar» de la carpeta de agentes responden 409 por A1. Ahora existe una alternativa legítima: una fuente DEDICADA verificada. Sin Wazuh real no se puede ejecutar en Postman.
- **Prueba de acceso de la modalidad dedicada:** es la posesión de una credencial válida (límite en §4.2).
