# Informe de pruebas: hito Wazuh real (Azure ↔ Spring Boot ↔ PostgreSQL ↔ frontend)

Fecha: 2026-11-13. Base: `dda270a`; código en `358a13c` y pruebas en `0daa50c`. Equipo: BRIANPC (Windows 11 Pro), que también es el agente Wazuh `001`.

**Estado global: IMPLEMENTADO y PROBADO con simulador. Conectividad real VERIFICADA solo a nivel TCP/TLS (sin credenciales). Integración extremo a extremo con el Wazuh real: NO EJECUTADA** (falta autorización de infraestructura y de datos; ver §5). No se afirma que la integración real esté validada.

## 1. Alcance

- Reutiliza el cliente PULL existente (`POST /api/integraciones/fuentes/{id}/sondear`); no se creó otro conector.
- Sin migraciones, sin DDL, sin V6, sin tocar `incidesec_dev`, sin sondeos reales que escriban señales.
- Cambios de código: `DestinoSaliente` (destino administrado con IP fijada), `WazuhPullService` (barridos de solape y avance, filtro por agentes aprobados, recuperación acotada, presupuesto), `ClienteHttpsFijado` (códigos de diagnóstico), `IngestaRepositorio.identificadoresEnVentana`, `WazuhPullConfig`, `FuenteController` (`GET /capacidades`, `recuperarHoras`), DTO, y el frontend de Fuentes (consulta manual).

## 2. Contratos de Wazuh confirmados

| Contrato | Fuente | Estado |
|---|---|---|
| `wazuh-alerts-4.x-*`: `timestamp` es `date` con `format: date_optional_time\|\|epoch_millis`; `id` raíz `keyword`; `agent.id`, `agent.name`, `rule.id`, `rule.groups`, `data.srcip` `keyword`; `rule.level` `long` | `wazuh/wazuh` tag `v4.14.0`, `extensions/elasticsearch/7.x/wazuh-template.json` (leído el 2026-11-13) | CONFIRMADO en la plantilla oficial. **No** comprobado contra el índice real (Indexer inaccesible, §4) |
| Tipo de `data.win.system.eventID` / `channel` / `providerName` | misma plantilla | NO ENCONTRADO en la parte leída (por plantilla dinámica `string_as_keyword`, serían `keyword`): POR VERIFICAR con `_mapping` (procedimiento A.3) |
| Campo de tiempo de ingesta (`event.ingested`) | misma plantilla | NO ENCONTRADO: no hay forma de filtrar por momento de indexación; por eso existe el barrido de solape |
| Manager API: `POST /security/user/authenticate` → `data.token`; token de 900 s por defecto | documentación oficial (página «current», resumen parcial) | PARCIAL: forma de respuesta confirmada por el ejemplo oficial; duración por confirmar |
| Manager API: `GET /agents` → `data.affected_items[]`, `lastKeepAlive` ISO con desfase (`2025-08-18T18:40:48+00:00`) | documentación oficial (listado de agentes) | CONFIRMADO el formato; `agents_list`, `select` y los valores de `status` **no** se encontraron en el texto leído (referencia ReDoc no legible): POR VERIFICAR |
| `search_after` con valor de `sort` de un campo `date` = epoch ms entero | comportamiento estándar de OpenSearch | NO confirmado en la documentación leída; el código falla cerrado (`RESPUESTA_INVALIDA`) si no se cumple. Procedimiento A.3 |

## 3. Pruebas automatizadas (sin Azure)

### 3.1 Ejecutadas por Claude principal durante el hito

| Prueba | Objetivo | Resultado |
|---|---|---|
| `mvn -B -ntp test` (unitarias) | Regresión unitaria con los cambios y las correcciones del auditor | **342/342, 0 fallos** (suma de `target/surefire-reports`) |
| `DestinoSalienteTest` (12; +3) | IP fijada sin DNS; CGNAT solo para la dirección y el puerto exactos; otra IP de Tailscale rechazada; nombre confiable sin fijar que resuelve a CGNAT rechazado; fijada a loopback, metadatos, `0.0.0.0`, multicast, `192.0.2.10` o `::1` rechazada; configuración estricta (`=nombre`, octal, vacío, duplicados) | APROBADA |
| `ClienteHttpsFijadoTest` (6; +1) | Códigos de diagnóstico: `TLS_NOMBRE_NO_COINCIDE`, `TLS_CA_NO_CONFIABLE`, `TLS_CERTIFICADO_VENCIDO` (hoja firmada por CA propia, como Wazuh), `CONEXION_RECHAZADA`; una hoja válida firmada por la CA de confianza conecta | APROBADA |
| `WazuhNormalizadorTest` (16; +2) | B13: alertas con la **estructura** de las reglas 62107, 62130, 62154 y 60110 (sintéticas, no capturas) no guardan `message`, usuarios, SID, MITRE, `agent.ip` ni `eventdata`; fecha `+0000`, `+00:00`, `Z`, `-0400`, `-04:00` = mismo instante UTC | APROBADA |
| `WazuhPullIT` (8; +4) contra `Incidesec_test` y simulador HTTPS | Paginación, incremental, deduplicación, solape con exclusión de ids vistos (2º sondeo descarga 0), alerta tardía recuperada (`recuperadas=1`), consulta filtrada por agentes aprobados, Indexer que ignora el filtro (defensa en profundidad: 2 rechazadas), agente aprobado después recuperado por el solape y por `recuperarHoras=3` (sin duplicar; 0 y 73 → `PARAMETRO_INVALIDO`), 1 050 alertas pendientes (1 000 + `hayMas`, luego 50; cursor sin estancarse), sin agentes aprobados no se consulta el Indexer, aislamiento (404), credencial ligada, destinos rechazados con actor auditado, concurrencia (409), 502 auditado, 503 por HTTP, `GET /capacidades` (200 `false` con `FUENTES_LEER`, 403 sin él) | **8/8** |
| `FuentesIT`, `AgentesIT` | Regresión de fuentes y agentes | **7/7**, **6/6** |
| Frontend `tsc -b`, `lint` | Tipos y estilo | OK, 0 problemas |
| Vitest `src/features/fuentes` (10; +5) | Botón solo en WAZUH PULL; deshabilitado con bandera apagada o fuente inactiva; aviso visible también para un lector; una sola petición mientras corre; conteos traducidos; aviso de `hayMas`; `recuperarHoras=24`; error 502 traducido sin éxito falso | **10/10** |
| Vitest completo y `pnpm build` (antes de las correcciones del auditor) | Regresión del frontend | 314/314; build OK |

### 3.2 Regresión de cierre (`pruebas-incidesec`)

Ejecutada el 2026-11-13 (05:00–05:30, hora de Bolivia) contra `Incidesec_test`, después de las correcciones del auditor.

| Comando | Resultado | Cifras |
|---|---|---|
| `mvn -B -ntp test` | APROBADA | 342 ejecutadas, 0 fallos, 0 errores, 0 omitidas |
| `mvn -B -ntp verify -Pintegracion` | **FALLIDA (3 fallos ajenos al hito)** | 387 ejecutadas, 384 aprobadas, 3 fallos, 0 errores, 0 omitidas. `WazuhPullIT` 8/8, `FuentesIT` 7/7, `AgentesIT` 6/6, `EmpaquetadoIT` 3/3 |
| Repetición aislada `-Dit.test=AuthIT,SenalesIT` (2 corridas) | Intermitente | 1.ª: `AuthIT` 24/24 y `SenalesIT` 14/14. 2.ª: `AuthIT` 23/24 (`auditoriaRegistraLoginLogoutYFalloSinSecretos`) y `SenalesIT` 14/14 |
| `.\scripts\probar-arranque.ps1 -Puerto 18080` | **ARRANQUE VERIFICADO** | Código 0; sin `APPLICATION FAILED`; 401 en `/api/auth/me`, `/api/organizacion/configuracion`, `/api/riesgos/modelo` y `/api/admin/usuarios`; proceso de prueba detenido; 0 procesos `backend-0.0.1-SNAPSHOT.jar` al terminar |
| Frontend `tsc -b`, `lint`, `test`, `build` | APROBADA | 0 errores; 0 problemas; **315/315** (23 archivos); build OK |

Fallos de la integración completa (ninguno toca archivos de este hito: `git status` sin cambios en `seguridad/` ni `senales/`):
1. `AuthIT.sesionExpiradaEnBdEsRechazadaAunqueElTokenSigaVigente` (`Status expected:<401> but was:<200>`; la prueba pone `expira_at = creada_at + 1 ms`).
2. `AuthIT.auditoriaRegistraLoginLogoutYFalloSinSecretos` (orden `[LOGIN_EXITOSO, LOGIN_FALLIDO, LOGOUT]` en vez de `[LOGIN_FALLIDO, LOGIN_EXITOSO, LOGOUT]`).
3. `SenalesIT.transicionesDeEstadoConMotivoYHistorialAuditado` (`historial[1].accion` `SENAL_REVISADA` en vez de `SENAL_DESCARTADA`).

Los tres dependen del orden de marcas de tiempo casi iguales o de una expiración de 1 ms, y pasaron al repetirlos. Se clasifican como **pruebas intermitentes preexistentes, no corregidas** (fuera del alcance de este hito). El caso 1 merece revisión: un 200 con la sesión vencida no debería ocurrir nunca, aunque sea por una carrera de reloj. Pendiente para un hito de seguridad.

## 4. Pruebas con el Wazuh real (Azure)

Entorno: `vm-incidesec-wazuh` (Wazuh 4.14.10), IP Tailscale `100.90.235.64`; BRIANPC en `100.105.247.111`.

| # | Prueba | Objetivo | Precondiciones | Procedimiento | Esperado | Obtenido | Evidencia | Estado |
|---|---|---|---|---|---|---|---|---|
| R1 | Alcance TCP | El backend llega a los servicios por la red privada | Tailscale activo | `TcpClient` a 9200, 55000, 443 | 9200 y 55000 abiertos | 55000 y 443 abiertos; **9200 rechazado** | Salida de consola, 2026-11-13 | FALLIDA (9200) |
| R2 | TLS Manager | Certificado verificable para el nombre del laboratorio | R1 | Handshake sin confiar, lectura del certificado | Certificado de la CA de Wazuh con SAN del nombre | Autofirmado `CN=wazuh.com`, SAN `localhost` | Procedimiento §Entorno | FALLIDA |
| R3 | TLS Indexer | Ídem para 9200 | R1 | — | — | No ejecutable (puerto cerrado) | — | NO EJECUTADA |
| R4 | Consulta Indexer de solo lectura | Contrato real de `_search`, `sort`, `search_after` | R1, R3, usuario de lectura | Procedimiento A.3 | `sort = [long, string]` | — | — | NO EJECUTADA |
| R5 | Consulta Manager de solo lectura | `GET /agents` con usuario `agent:read` | R2, usuario B3 | `curl --cacert` | 001 y 002 `active` | — | — | NO EJECUTADA |
| R6 | Agentes 001 y 002 | Estado real | Acceso SSH | `agent_control -l`, `agent_groups -S` | Activos y sincronizados | Informado por el estudiante (activos, sincronizados); no reverificado por Claude | — | NO EJECUTADA por Claude |
| R7 | Alertas de Defender tras limpiar `ossec.conf` | Siguen llegando alertas nuevas | Acceso SSH | Procedimiento A.2 (`jq` de 30 min) | Alertas recientes de 001 y 002 | — | — | NO EJECUTADA |
| R8 | Sondeo controlado desde IncideSec | Ingesta real | B1–B5 autorizados | Fuentes › Consultar ahora | `registradas > 0` | — | — | NO EJECUTADA (requiere autorización para persistir) |
| R9 | Segundo sondeo | Deduplicación real | R8 | Repetir | `registradas = 0` | — | — | NO EJECUTADA |
| R10 | Señales en el frontend | Revisión humana | R8 | Señales | PENDIENTES de 001/002 | — | — | NO EJECUTADA |
| R11 | Rechazo entre organizaciones | Aislamiento | R8 | ADMIN de Laboratorio B | 404 / `CREDENCIAL_NO_DISPONIBLE` | — | — | NO EJECUTADA |

Consulta de solo lectura a `Incidesec_test` (2026-11-13, conexión `readOnly` y transacción `READ ONLY`): 41 tablas; los ADMIN de «Laboratorio A» (`lab-brian-a.example`) y «Laboratorio B» (`lab-brian-b.example`) **ya tienen** `FUENTES_LEER/GESTIONAR`, `AGENTES_LEER/SOLICITAR/APROBAR`, `SENALES_*` e `IA_*`. **Discrepancia:** `ESTADO_ACTUAL.md` dice que `conceder_permisos_integraciones_lab.sql` no se ejecutó; la base muestra los permisos concedidos (origen no determinado).

## 5. Bloqueos reales y autorizaciones necesarias

1. Indexer: escuchar fuera de loopback y limitar 9200 a `tailscale0` (procedimiento B2).
2. Certificado con identidad verificable para Indexer HTTP y Manager API, firmado por la CA de Wazuh existente (B1).
3. Usuarios de servicio de solo lectura en Indexer y Manager (B3).
4. Truststore y credenciales en variables de la sesión de BRIANPC (B4).
5. Crear la fuente y aprobar los agentes 001 y 002 en Laboratorio A de `Incidesec_test`, y ejecutar sondeos que escriben señales (B5).

## 6. Hallazgos del auditor (`auditor-incidesec`, solo lectura)

0 críticos. Corregidos en este hito y cubiertos por pruebas: M2 (documento sin `id` o `timestamp` bloqueaba la fuente: ahora la consulta exige `exists`), M3 (presupuesto de 120 s por sondeo; sin consulta a BD por alerta), M4 (rechazos de destino y credencial con actor), M5 (prueba de `+00:00`; ya lo aceptaba `Instant.parse`), M6 (aviso visible para lectores), B5 (punto final del host), M1 (comentario corregido; límite documentado).

Abiertos, con decisión o riesgo documentado:
- **A1 (ALTO, condicionado):** si dos organizaciones usan el mismo Wazuh con credenciales propias, el ADMIN de una podría aprobar el `agent.id` de la otra. En el laboratorio solo Laboratorio A tiene credencial. Mitigación propuesta: un usuario de Indexer por organización con seguridad a nivel de documento (DLS) por `agent.id`, o unicidad del agente por instancia Wazuh entre organizaciones. Decisión del estudiante.
- **A2 (ALTO según el auditor):** alertas indexadas con más de 10 min de retraso. Matiz técnico: el `timestamp` de la alerta lo pone el Manager al analizar el evento, así que el buffer de un agente que se reconecta llega con hora actual; el retraso solo aparece si Filebeat o el Indexer estuvieron caídos. **POR VERIFICAR** comparando `timestamp` con `data.win.system.systemTime` en alertas reales. Recuperación manual: `recuperarHoras` (máx. 72) o «Recuperar 24 h».
- **M7 / B15:** el sondeo exige solo `FUENTES_GESTIONAR`. Separar un permiso de operación requiere un permiso nuevo y concesiones: decisión del estudiante.
- B1 (resolutor DNS en el pool común), B2 (rechazos releídos en el solape), B3 (dos fuentes hacia el mismo Wazuh duplican señales), B6 (códigos TLS dependen de textos del JDK 21), B7 (`hayMas` falso positivo si la última página llena coincide con el final), B8 (`/capacidades` revela la bandera a `FUENTES_LEER`; aceptado).
