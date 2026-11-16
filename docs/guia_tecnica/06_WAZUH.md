# 06. Wazuh en IncideSec

Verificado contra el código el 2026-11-16 (HEAD `e1ba3a9`). El código manda; `docs/` es antecedente.

## 1. Propósito

Explicar desde cero qué es Wazuh, cómo IncideSec lo consulta y cómo convierte sus alertas en **señales** (no en incidentes ni en riesgo), con aislamiento entre organizaciones.

### Qué es Wazuh (desde cero)

Wazuh es una plataforma libre de monitoreo de seguridad de equipos (detección de intrusiones, integridad de archivos, eventos del sistema). Tres piezas:

| Pieza | Función | Relación con IncideSec |
|---|---|---|
| Agente (p. ej. en un equipo Windows) | Recoge eventos locales (registro de eventos de Windows, Windows Defender) y los envía al Manager | No habla con IncideSec |
| Manager (+ API en el puerto 55000) | Recibe los eventos, aplica reglas y genera alertas con un nivel de 0 a 15; su API lista agentes y estado | IncideSec lo consulta, opcionalmente, solo para actualizar el estado de conexión de agentes ya aprobados y para el asistente de verificación |
| Indexer (OpenSearch, puerto 9200) y Dashboard | El Indexer almacena las alertas (índice `wazuh-alerts-*`); el Dashboard es la interfaz web de Wazuh | IncideSec consulta el Indexer con `POST {endpoint}/{índice}/_search`. No usa el Dashboard |

Modelo **PULL**: IncideSec consulta; Wazuh no tiene endpoint de entrada en IncideSec (`IngestaController`: "Wazuh no tiene endpoint de entrada: es PULL"). Contrasta con el correo (ver `07_GATEWAY_SMTP.md`), donde el gateway empuja eventos.

## 2. Arquitectura

```mermaid
flowchart TB
  AG[Agente Windows] -->|eventos| MG[Wazuh Manager]
  MG -->|alertas| IX[(Wazuh Indexer)]
  UI[Interfaz IncideSec] -->|Consultar ahora| FC[FuenteController /sondear]
  PL[SondeoWazuhProgramado cada 120 s] --> PS[WazuhPullService]
  FC --> PS
  PS -->|HTTPS, IP fijada, TLS verificado| IX
  PS -.->|opcional, estado de agentes| MG
  PS --> WN[WazuhNormalizador]
  PS --> IG[IngestaService.procesarLote]
  IG --> DB[(senales + senales_wazuh + ejecuciones_ingesta)]
  DB --> SS[SenalService: revisar, descartar, asociar a incidente]
```

## 3. Estructura de carpetas y archivos relevantes

Rutas bajo `backend/src/main/java/com/incidesec/backend/`.

| Paquete | Archivos | Responsabilidad |
|---|---|---|
| `integraciones/web` | `FuenteController` (`/api/integraciones/fuentes`), `CredencialFuenteController` (`.../{fuenteId}/credenciales`), `IngestaController` | Alta y gestión de fuentes, sondeo manual, verificación, credenciales |
| `integraciones/servicio` | `WazuhPullService` (cliente PULL, sondeo e inspección), `SondeoWazuhProgramado`, `WazuhNormalizador`, `VinculacionWazuh`, `AsignacionesWazuh`, `CredencialSalienteService`, `CifradoCredenciales`, `DestinoSaliente`, `ClienteHttpsFijado`, `FuenteService`, `FuenteValidador`, `IngestaService`, `NormalizadorSenal`, `OperacionesWazuh`, `VerificacionWazuhService` | Lógica |
| `integraciones/repositorio` | `FuenteRepositorio`, `IngestaRepositorio`, `CredencialSalienteRepositorio`, `CredencialFuenteRepositorio` | JDBC |
| `integraciones/config` | `WazuhPullConfig` (beans y propiedades), `PlataformaConfig`, `ColectorSecurityConfig` | Configuración |
| `agentes/{web,servicio,repositorio,dto}` | `AgenteController` (`/api/integraciones/agentes-wazuh`), `AgenteService`, `AgenteRepositorio` | Ciclo de vida de agentes por organización |
| `senales/{web,servicio,repositorio}` | `SenalController` (`/api`), `SenalService`, `SenalRepositorio` | Revisión de señales y asociación a incidentes |
| `plataforma` | Confirmación de instancias dedicadas por el SUPERADMIN (V6) | Ver sección 8 |

Pruebas en `backend/src/test/java/com/incidesec/backend/`: `agentes/AgenteServiceTest`, `AgentesIT`, `AsignacionesWazuhTest`, `WazuhNormalizadorTest`, y en `integraciones/`: `WazuhPullIT` (9 pruebas según el handoff), `FuentesIT`.

Detalle de clases del backend: ver `02_backend/03` y `02_backend/04` (escritos por otro agente); aquí solo se resume lo específico de Wazuh.

## 4. Registro de un agente y pertenencia a la organización

Un agente Windows se inscribe en el Manager de Wazuh (fuera de IncideSec) y recibe un `id` técnico (`001`, `002`...). En IncideSec, el agente debe **vincularse** a una organización:

1. `POST /api/integraciones/agentes-wazuh` (`PERM_AGENTES_SOLICITAR`): crea una solicitud `SOLICITADO` con `fuenteId` (fuente tipo WAZUH), `nombreEquipo` (informativo) y, opcional, `wazuhAgentId` y `activoId`.
2. `POST .../{id}/aprobar` (`PERM_AGENTES_APROBAR`): exige reautenticación (`politicas.reautenticar`, contraseña actual) y un id técnico; pasa a `APROBADO`. `POST .../{id}/rechazar` (motivo) → `RECHAZADO`. `POST .../{id}/revocar` (contraseña y motivo) → `REVOCADO`. `PUT .../{id}/activo` asocia un activo del inventario. `GET` lista y consulta (`PERM_AGENTES_LEER`).
3. Todo queda auditado (`AGENTE_SOLICITADO`, `AGENTE_APROBADO`, `AGENTE_RECHAZADO`, `AGENTE_REVOCADO`, `AGENTE_ACTIVO_ASOCIADO`, `AGENTE_NO_ASIGNADO_RECHAZADO`).

**Cómo se identifica la organización:** nunca por lo que diga la alerta (nombre, IP, grupo). La identidad confiable es **(fuente, id técnico del agente)** con vinculación APROBADA, y la organización sale de la sesión (alta/aprobación) o de la fuente autenticada (sondeo). Un agente ajeno o duplicado produce `409 AGENTE_NO_ASIGNADO` con mensaje genérico, sin revelar a quién pertenece.

### Autorización por instancia (A1, D-WZ-11): `VinculacionWazuh` y `AsignacionesWazuh`

Instancia = `host:puerto` del Indexer de la fuente. Dos modalidades (`configuracion.modalidad` de la fuente):

- **COMPARTIDA** (por defecto): una instalación para varias organizaciones; cada agente debe estar asignado por el **operador de la plataforma** mediante la variable `INCIDESEC_WAZUH_ASIGNACIONES` (`uuid-org@host:puerto=001|002`). Un mismo agente de una instancia no puede asignarse a dos organizaciones: si se contradice, el arranque falla.
- **DEDICADA**: instalación propia de la organización; sus agentes se incorporan sin asignación por agente solo si se cumplen tres condiciones (declarada DEDICADA; verificación de solo lectura superada con `cluster_uuid` registrado; confirmación del operador, ya sea SUPERADMIN con V6 o `uuid-org@host:puerto=*`) y ninguna otra organización demostró acceso a la misma instancia o `cluster_uuid`. Estados de `VinculacionWazuh.estado`: `SIN_ENDPOINT`, `COMPARTIDA`, `DEDICADA_SIN_VERIFICAR`, `CONFLICTO`, `DEDICADA_SIN_CONFIRMAR`, `DEDICADA_VERIFICADA`. Falla cerrada ante conflicto. Motivo: poseer una credencial válida no prueba propiedad (un Wazuh compartido muestra todos sus agentes; un proxy puede falsificar host y `cluster_uuid`).

## 5. Consulta a las APIs, sondeo y normalización

### Sondeo (`WazuhPullService`)

- Apagado por defecto: `incidesec.integraciones.wazuh.pull-habilitado=false` → `503 WAZUH_PULL_DESHABILITADO`.
- **Manual:** `POST /api/integraciones/fuentes/{id}/sondear` (`PERM_FUENTES_GESTIONAR`; parámetro opcional `recuperarHoras` 1..72). **Automático:** `SondeoWazuhProgramado.revisar()` con `@Scheduled` cada 120 000 ms (`sondeo-automatico-revision-ms`), activo salvo `INCIDESEC_WAZUH_SONDEO_AUTOMATICO=false`; llama a `sondearProgramadas()`: por cada fuente vencida (intervalo propio, mínimo 30 s en la tabla; las creadas sin intervalo nacen con 3600 s; espera duplicada tras fallos, tope 24 h o el intervalo), con actor "sistema" (`actor_id` NULL). Se omiten fuentes sin agentes autorizados (sin red ni auditoría) y organizaciones suspendidas.
- Exclusión de sondeos simultáneos de una fuente: **solo en memoria** (`enCurso`; `409 SONDEO_EN_CURSO`). Con varias réplicas no protege (comentario `shortcut` en el código; la deduplicación evita duplicados).
- **Consulta**: al Indexer, filtrada por los `agent.id` **aprobados y autorizados** de la fuente, orden `(timestamp, id)` y `search_after`. Páginas de 100 (`TAMANO_PAGINA = IngestaDtos.MAX_EVENTOS`), hasta 10 por sondeo (50 en recuperación), con presupuesto de tiempo. **Cursor** guardado en `ejecuciones_ingesta` (formato `epochMs|id`); cursor ilegible se descarta. **Solape** de 10 min (`SOLAPE_SEGUNDOS = 600`) relee alertas indexadas tarde sin mover el cursor. Ventana inicial acotada si no hay cursor. El cursor avanza tras cada página; si algo falla entre ambos pasos, la página se relee y la deduplicación la absorbe.
- **Manager (opcional, `managerUrl` en la configuración):** autentica con JWT (`/security/user/authenticate`) y solo actualiza `estado_conexion` de agentes ya aprobados.
- **Verificación de solo lectura** (`inspeccionar`, `POST .../{id}/wazuh/verificar`): pasos `INDEXER_DESTINO`, `INDEXER_CREDENCIAL`, `INDEXER_AUTENTICACION`, `INDEXER_LECTURA`, `MANAGER_*`; cada uno `OK|FALLO|OMITIDO` con código cerrado (nunca texto remoto); obtiene `cluster_uuid`, versiones y hasta 500 agentes visibles (excluye el `000`, el propio Manager). No descarga alertas ni escribe en Wazuh.
- Auditoría: `WAZUH_SONDEO` (páginas, nuevas, recuperadas, duplicadas, rechazadas, aprobados, sin asignar, hay más, estado de agentes) y `WAZUH_SONDEO_FALLIDO`.

### Normalización (`WazuhNormalizador`)

Entrada: `_source` de una alerta del Indexer. Sin red ni BD. Reglas: `id` obligatorio (sin él no hay deduplicación fiable → `SIN_IDENTIFICADOR`), `rule.id` obligatorio, `rule.level` entero 0..15 (`NIVEL_INVALIDO`), `agent.id` obligatorio (`AGENTE_INVALIDO`), campos de texto sin caracteres de control/formato y con tope; extrae evento y canal de Windows, amenaza de Windows Defender (solo si el proveedor es Defender) e IP origen válida. `severidadTecnica = round(nivel·100/15)`: **no es el riesgo de IncideSec**. Título `Wazuh regla <id>: <descripción>`. Se conserva un subconjunto técnico acotado (nunca `full_log` ni el documento completo). La organización **no** sale de la alerta.

### Deduplicación y almacenamiento

`IngestaService.procesarLote` (tipo `WAZUH`): una transacción por lote, ingesta parcial, `INSERT ... ON CONFLICT DO NOTHING` sobre el índice único `ux_senales_externas (organizacion_id, fuente_tipo, fuente_clave, identificador_externo)`; la identidad es (instancia/clave de la fuente, id de alerta). Repetir un sondeo no duplica. Una señal nace `PENDIENTE`.

Tablas (V1): `senales` (común), `senales_wazuh` (PK `(organizacion_id, senal_id)`; `wazuh_alert_id`, `wazuh_rule_id`, `wazuh_rule_level` 0..15, `wazuh_agent_id/name`, `windows_event_id`, `windows_channel`, `defender_amenaza`, `ip_origen INET`, `indexer_documento_id`, `detalle_tecnico JSONB` objeto), `fuentes_integracion` (con `intervalo_segundos`), `ejecuciones_ingesta` (cursor y resultado por ejecución), `agentes_wazuh` (V5), `credenciales_salientes_fuente` (V7), `eventos_auditoria`. Columnas completas: ver `05_BASE_DE_DATOS.md` y el diccionario.

`agentes_wazuh` (V5): estados de vinculación `SOLICITADO|APROBADO|RECHAZADO|REVOCADO`, de conexión `DESCONOCIDO|NUNCA_CONECTADO|CONECTADO|DESCONECTADO`; CHECK de coherencia del ciclo de vida (un APROBADO exige agente, aprobador y fecha); índice único parcial `ux_agentes_wazuh_vigente (fuente_id, wazuh_agent_id)` para estados vigentes; FK compuestas con `organizacion_id`.

## 6. Relación con incidentes

Una alerta **no crea incidentes**. `SenalController` (`/api/senales`) permite revisar, descartar, marcar falso positivo, reabrir (`PERM_SENALES_REVISAR`) y asociar/desasociar a un incidente (`PERM_SENALES_ASOCIAR` + `PERM_INCIDENTES_LEER` + `PERM_INCIDENTES_SEGUIMIENTO`); `GET /api/incidentes/{id}/senales` lista las asociadas. El riesgo oficial lo calcula el backend (módulo riesgos), no el nivel Wazuh. Ver `02_backend/03` y `04`.

## 7. Flujo entre clases

```mermaid
flowchart TB
  A[FuenteController.sondear o SondeoWazuhProgramado] --> B[WazuhPullService.sondear]
  B --> C[VinculacionWazuh.autorizados y AgenteRepositorio aprobados]
  B --> D[DestinoSaliente + ClienteHttpsFijado]
  B --> E[CredencialSalienteService o env INCIDESEC_WAZUH_CRED_*]
  B --> F[WazuhNormalizador.normalizar]
  F --> G[IngestaService.procesarLote]
  G --> H[IngestaRepositorio.insertarSiNueva]
  H --> I[senales_wazuh]
  G --> J[AuditoriaService]
```

## 8. Seguridad y protección de credenciales

- **Destinos (`DestinoSaliente`)**: solo `https`, puertos permitidos (`incidesec.integraciones.salientes.puertos`, por defecto 443, 9200, 55000), sin IP interna salvo recurso confiable administrado (`salientes.confiables`); conexión a la IP ya resuelta y fijada (`ClienteHttpsFijado`), TLS verificado con truststore configurable.
- **Credenciales salientes** (IncideSec → Wazuh), dos orígenes: (a) referencia `env:INCIDESEC_WAZUH_CRED_*` a una variable del operador con JSON `{organizacion, destino, usuario, password}`, válida solo si coincide organización y destino (un ADMIN no puede mandarla a otro servidor ni usar la de otra empresa); (b) V7 `credenciales_salientes_fuente` administradas desde la interfaz (`/credenciales-salientes`, `PERM_FUENTES_GESTIONAR` para crear/revocar, `PERM_FUENTES_LEER` para listar), cifradas con **AES-256-GCM** (JCA), nonce aleatorio de 96 bits, datos asociados organización|fuente|propósito|instancia|versión de clave (copiar el cifrado a otra fila, organización o destino lo vuelve indescifrable), clave maestra fuera de la base (`INCIDESEC_CREDENCIALES_CLAVE` o archivo; rotación con `..._CLAVES_ANTERIORES`). Cuando la fuente tiene credenciales V7, la referencia del operador no se usa. Nunca se registran ni se devuelven.
- **Credenciales entrantes** (colector → IncideSec): `credenciales_fuente` (V4) guarda solo la huella SHA-256 de la clave de API; se usa para correo y eventos genéricos, no para Wazuh (PULL).
- Permisos técnicos: `FUENTES_LEER`, `FUENTES_GESTIONAR`, `AGENTES_LEER`, `AGENTES_SOLICITAR`, `AGENTES_APROBAR`, `SENALES_*`. Recurso de otra organización: 404.
- Usuario de servicio en Wazuh: debería tener solo permisos mínimos (lectura del índice `wazuh-alerts-*` y lectura de agentes en la Manager API); el procedimiento de Azure lo propone (sección B3) y **no está ejecutado**.

## 9. Laboratorio Azure frente a despliegue empresarial

| Aspecto | Laboratorio | Empresa real |
|---|---|---|
| Wazuh | VM de Azure aparte, 1 Indexer/Manager, agentes Windows de prueba (001, 002) | Propio de la empresa (DEDICADA), compartido por un operador (COMPARTIDA) o ninguno |
| Conectividad | Backend en el portátil hacia el Indexer; el procedimiento propone exponerlo solo por red privada y con CA verificable (B1-B2, no ejecutado) | Red privada o VPN; TLS con CA de la empresa en el truststore |
| Credenciales | Variables de sesión (`env:`) o V7 | V7 con clave maestra en secreto del servidor |
| Multiempresa | Una organización de laboratorio | Una instalación por organización (recomendada) o compartida con asignación del operador (`MULTIEMPRESA_WAZUH.md`) |
| Sondeo | Fuente de laboratorio con intervalo 300 s | Intervalo por fuente (por defecto 3600 s) |

## 10. Dependencias y validaciones

Spring Boot, JDBC, Jackson (`tools.jackson`), `HttpClient` fijado, JCA AES-GCM. Validaciones en cada capa: DTO (`@Valid`), `FuenteValidador`, `WazuhNormalizador` (códigos fijos), CHECK en BD.

## 11. Estado real

| Parte | Implementado | Probado | Validado |
|---|---|---|---|
| Normalizador, vinculación, asignaciones, agentes (V5), credenciales V7 | Sí | Sí (unitarias e IT; `WazuhPullIT` 9, `AgentesIT`) contra servidor Wazuh simulado y `Incidesec_test` | No en una instalación empresarial |
| Sondeo manual y automático | Sí | Sí con simulación (`WazuhPullIT`) | El automático **no se observó ejecutándose en real** (`@EnableScheduling` se corrigió en la sesión 3; el handoff pide observarlo por primera vez) |
| Conexión al Wazuh real de Azure | Procedimiento preparado | Diagnóstico de solo lectura descrito | Cambios B1-B5 **no ejecutados**; no declarar validado |

Las cifras de pruebas provienen del handoff (`mvn verify -Pintegracion` 416/416 en la sesión 3); no se ejecutaron en esta redacción.

## 12. Limitaciones y riesgos pendientes

- Exclusión de sondeos solo en memoria (MEDIO).
- Nada en la base impide que el mismo agente quede aprobado en dos organizaciones si una misma instalación se registra con dos nombres o IP distintos (MEDIO; mitigado por `VinculacionWazuh`/`cluster_uuid`; riesgo P-BD-7 de colisión de `cluster_uuid` entre organizaciones, con fallo cerrado).
- `FUENTE_NO_SONDEABLE` no entra en la espera creciente; una credencial revocada produce fallos con espera (BAJO).
- N+1 al listar fuentes Wazuh (B9).
- La alerta pasa por un subconjunto técnico; un `agent.id` aprobado en otra instancia con mismo número no se confunde porque la identidad incluye la instancia.
- Aprobar exige un solo administrador (sin doble control).

## 13. Próximos pasos

Ejecutar con autorización el procedimiento de Azure (TLS verificable, red privada, usuarios de servicio mínimos), observar el sondeo automático real, decidir H-01 (agentes de una misma organización) y cerrar los riesgos MEDIO anteriores antes de producción. Ver `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`.

Enlaces: `02_backend/03`, `02_backend/04`, `05_BASE_DE_DATOS.md`, `07_GATEWAY_SMTP.md`.
