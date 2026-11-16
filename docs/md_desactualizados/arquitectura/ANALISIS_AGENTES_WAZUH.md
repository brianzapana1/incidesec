> **ARCHIVADO el 2026-11-16 (histórico).** El análisis derivó en V5 (aplicada); vigente: docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md y docs/arquitectura/MULTIEMPRESA_WAZUH.md. Índice: `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`.

# Análisis: registro de agentes Wazuh multiempresa (`agentes_wazuh`)

Estado: **ANÁLISIS / PROPUESTA. No existe la tabla, no hay migración y no se aplicó nada a ninguna base.** Fecha: 2026-11-10.
Alcance de C4 hasta ahora: contratos y normalizador (`WazuhNormalizador`), validador de destinos salientes (`DestinoSaliente`) y pruebas con documentos sintéticos. No hay conexión a ningún Wazuh.

## 1. Pregunta

¿Las tablas actuales (`activos`, `fuentes_integracion`, `senales_wazuh`) cubren el registro y el ciclo de vida de los agentes Wazuh de varias organizaciones atendidas por un Wazuh Manager centralizado (laboratorio)?

## 2. Qué existe hoy (verificado en `V1__esquema_integrado_39_tablas.sql`)

| Tabla | Lo relevante | Límite para este caso |
|---|---|---|
| `activos` | `organizacion_id`, `nombre`, `tipo`, `ip INET`, `wazuh_agent_id VARCHAR(100)` nullable; índice **parcial y no único** `(organizacion_id, wazuh_agent_id) WHERE wazuh_agent_id IS NOT NULL AND deleted_at IS NULL` | Es un inventario de equipos. El `wazuh_agent_id` es un texto libre sin referencia a ninguna instancia Wazuh: `001` no identifica nada fuera de un Manager. No hay estado de inscripción, aprobación, revocación ni última conexión. Nada impide que dos organizaciones escriban el mismo `wazuh_agent_id`. |
| `fuentes_integracion` | Una fila por fuente y organización; `tipo WAZUH`, `modo PULL`, `endpoint_publico`, `referencia_secreto`, `activa`; `UNIQUE (organizacion_id, id)` | Identifica la **fuente de una organización**, no la instancia física del Manager. Si dos organizaciones tienen cada una su fuente WAZUH apuntando al mismo Manager, el esquema no sabe que es el mismo Manager. |
| `senales_wazuh` | `wazuh_agent_id`, `wazuh_agent_name`, `fuente_id` (FK compuesta, nullable), `wazuh_alert_id`, regla, nivel, evento Windows, Defender, `ip_origen`, `indexer_documento_id` | Guarda el agente **declarado por la alerta**. No hay FK a ningún registro de agentes: nada verifica que el agente pertenezca a la organización. |
| `senales` | Dedupe por `ux_senales_externas (organizacion_id, fuente_tipo, fuente_clave, identificador_externo)` | Cubre la identidad de la **alerta** (clave de la fuente + id de la alerta). No dice nada de la identidad del **agente**. |

## 3. Dónde falla el modelo actual

1. **Atribución por consulta (PULL) a un Manager/Indexer compartido.** Si IncideSec consulta un Indexer que contiene alertas de varias organizaciones, hace falta decidir a qué organización pertenece cada alerta. Hoy la única pista es `agent.id`/`agent.name`/IP dentro de la alerta, que no es una prueba de pertenencia (el hostname, la IP y los grupos los puede declarar o cambiar el propio equipo). Con la fuente de una organización A podrían entrar alertas de equipos de B.
2. **Sin ciclo de vida.** No existe el concepto de solicitud de inscripción pendiente, aprobada, rechazada o revocada, ni quién aprobó ni cuándo, ni última conexión.
3. **Sin unicidad por instancia.** El par (instancia Wazuh, id de agente) debería ser único entre todas las organizaciones mientras el agente esté vigente. `activos` no puede garantizarlo.
4. **`activos.wazuh_agent_id` mezcla dos cosas:** el inventario (qué equipo es) y la identidad técnica del agente (qué agente Wazuh lo representa).

Conclusión: **`activos` y `fuentes_integracion` no alcanzan** para el modelo multiempresa con Manager centralizado. Sí alcanzan, sin cambios, para el caso PUSH con credencial por organización mientras un solo Manager atienda una sola organización (la organización sale de la credencial y el agente es un dato descriptivo).

## 4. Propuesta (no creada)

Tabla `agentes_wazuh` (1 fila por agente inscrito):

| Columna | Tipo / regla | Motivo |
|---|---|---|
| `id` | UUID PK | |
| `organizacion_id` | UUID NOT NULL, FK | multiempresa |
| `fuente_id` | UUID NOT NULL, FK compuesta `(organizacion_id, fuente_id)` → `fuentes_integracion` | la fuente que lo gestiona |
| `instancia_wazuh` | VARCHAR(100) NOT NULL | identificador estable del Manager físico (mismo valor en las fuentes de distintas organizaciones que usan el mismo Manager). **Sale SOLO de la configuración de la fuente fijada por el operador, nunca de la alerta** (`manager.name` de una alerta es autodeclarado y no sirve) |
| `wazuh_agent_id` | VARCHAR(100) NOT NULL | id técnico dentro de esa instancia |
| `wazuh_agent_nombre` | VARCHAR(200) | descriptivo |
| `activo_id` | UUID NULL, FK compuesta `(organizacion_id, activo_id)` → `activos` | equipo del inventario |
| `estado` | `SOLICITADO` / `APROBADO` / `RECHAZADO` / `REVOCADO` | ciclo de vida de la inscripción |
| `solicitado_por`, `solicitado_at` | FK usuario | trazabilidad |
| `aprobado_por`, `aprobado_at` | FK usuario | solo `APROBADO`; CHECK de coherencia |
| `revocado_por`, `revocado_at`, `motivo_revocacion` | | solo `REVOCADO`; CHECK de coherencia |
| `ultima_conexion_at` | TIMESTAMPTZ NULL | estado operativo |
| `created_at`, `updated_at` | | |

Restricciones clave:
- `UNIQUE (instancia_wazuh, wazuh_agent_id) WHERE estado IN ('SOLICITADO','APROBADO')`: un agente vigente solo puede pertenecer a **una** organización (índice parcial entre organizaciones, por eso `instancia_wazuh` va en la tabla).
- `UNIQUE (organizacion_id, id)` para futuras FK compuestas.
- CHECKs que exijan aprobador y fecha al aprobar y revocador y fecha al revocar.

Reutilización de ids: un id de agente `REVOCADO` puede reasignarse a otro equipo tras reinstalar o eliminar el agente en el Manager; el índice parcial único solo protege los vigentes. Por eso las filas revocadas se conservan (no se reutiliza la fila) y una nueva inscripción del mismo id crea otra fila con aprobación propia.

Reglas de uso (no son DDL):
- **Agente `000`:** es el propio Manager. El normalizador lo acepta como cualquier id (no atribuye organización); una alerta **sin objeto `agent`** se rechaza (`AGENTE_INVALIDO`). Con la tabla, el agente 000 no se inscribe como equipo de una organización: sus alertas solo se aceptan por la vía de la credencial de la fuente.
- **PUSH:** con un colector y una credencial por organización, la organización sale de la credencial y el agente es descriptivo; el agente declarado **no se valida** contra ningún registro mientras no exista esta tabla.
- La organización de una alerta PULL se resuelve **solo** con `agentes_wazuh` en estado `APROBADO` para (instancia de la fuente, `agent.id`). Una alerta de un agente no inscrito o revocado **no se registra** como señal de ninguna organización (se cuenta como rechazada: `AGENTE_NO_INSCRITO`).
- Hostname, dominio, IP, grupo y `manager.name` de la alerta no atribuyen organización.
- `senales_wazuh` podría ganar una FK opcional al agente en una etapa posterior (otra migración).
- La inscripción de equipos y la descarga del instalador oficial serán una etapa posterior; **no se implementa aquí**.

## 5. Alternativas consideradas

| Opción | Pros | Contras |
|---|---|---|
| A. Reutilizar `activos` añadiendo columnas de estado | Sin tabla nueva | Mezcla inventario con identidad técnica; un activo sin agente o con varios agentes; el índice único entre organizaciones no es natural en `activos`. |
| B. Guardar los agentes en `fuentes_integracion.configuracion_no_secreta` | Sin DDL | JSON sin integridad, sin unicidad entre organizaciones, sin auditoría por fila; la lista blanca de configuración (solo escalares) lo impide. |
| **C. Tabla `agentes_wazuh` (recomendada)** | Integridad, ciclo de vida, unicidad por instancia, FK a fuente y activo | Requiere migración aprobada, pruebas en base temporal y compatibilidad con Flyway (V5 tras V4). |

## 6. Cuándo hace falta

- **No hace falta** para el contrato y normalizador de C4 (ya implementados).
- **Hace falta antes** de cualquier ingesta PULL desde un Manager/Indexer compartido por varias organizaciones.
- **Puede esperar** si el primer despliegue es PUSH con un colector y una credencial por organización (organización por credencial), con el agente como dato descriptivo.

Decisión pendiente del estudiante: confirmar C (y el momento) antes de redactar el SQL de la migración V5. Esta propuesta no se aplica a ninguna base.

## 7. SSRF y conectividad (requisito previo a cualquier petición HTTP)

`DestinoSaliente` (implementado y probado con resolutor simulado, sin red real) fija las reglas: solo `https`; sin credenciales, consulta ni fragmento; puerto en lista permitida; todas las direcciones resueltas deben ser públicas (se rechazan loopback, privadas, ULA, link-local incluido 169.254.169.254, CGNAT, multicast, "any" e IPv4 mapeada en IPv6); respuestas DNS mixtas rechazadas; los destinos internos del laboratorio solo se admiten como **recursos confiables administrados** (par exacto `host:puerto` configurado por el operador, nunca por un usuario) y esa excepción **solo** relaja "dirección privada" (RFC1918/ULA): se siguen rechazando loopback, "any", link-local (metadatos 169.254.169.254), multicast, reservadas y formas engañosas (IPv4 no canónica como `0177.0.0.1`, 6to4, Teredo, IPv4-compatible, NAT64 local); `https` y los puertos se mantienen y una respuesta DNS mixta se rechaza también para los confiables. Los códigos de rechazo son para auditoría (al usuario, un único error genérico). La resolución DNS tiene plazo de 3 s. Debe aplicarse al conectar (dirección fijada), sin seguir redirecciones (o validando cada una) y con TLS con verificación de identidad.
Pendiente adicional: `FuenteValidador.endpoint` (guardado y activación de la fuente) acepta `http` y hosts internos; antes de implementar PULL la activación (`activa = true`) debe pasar por `DestinoSaliente`. Migración: la numeración de la tabla (V5 tras V4) depende de que V4 (credenciales) se apruebe y se mueva a `db/migration`; hoy ese directorio solo contiene V1–V3.
Pendiente antes de C4-conectividad: integrar la validación en el cliente HTTP, la configuración de recursos confiables, timeouts, límite de tamaño de respuesta y pruebas contra un servidor local simulado.
