# Matriz Go/No-Go de preparación para producción (2026-11-13)

**Veredicto: NO-GO.** IncideSec **no** está listo para producción. Faltan:
- La integración Wazuh real validada.
- Una restauración de respaldo probada en el servidor de destino.
- El monitoreo.
- El SMTP real.
- La evaluación humana de la IA.
- El aislamiento multiempresa demostrado en Wazuh (en IncideSec sí está probado).

No hay vulnerabilidades críticas abiertas conocidas. Esta matriz complementa `PREPARACION_PRODUCCION.md`, `DIAGNOSTICO_DESPLIEGUE.md`, `NUBE_GRATUITA_GO_NOGO.md` y `NUBE_INCIDESEC_LLM_GO_NOGO.md`, sin repetirlos.

Estados: **OK** (implementado y probado con evidencia), **PARCIAL**, **NO** (falta), **N/V** (no verificado).

## Seguridad

| Punto | Estado | Evidencia | Riesgo | Acción correctiva | Responsable | Criterio de aceptación |
|---|---|---|---|---|---|---|
| Autenticación y sesiones opacas | OK | Cookie `__Host-` HttpOnly, SameSite=Strict, sesión validada en BD en cada petición (`SesionAutenticador`); `AuthIT` 24/24 en 5 corridas seguidas | Bajo | — | — | Regresión limpia |
| Expiración de sesión | OK | Causa de la intermitencia de `AuthIT`: reloj de ~15 ms de la JVM en Windows. Margen de aceptación tras vencer < 15 ms; no explotable (commit `39ff396`) | Bajo | Para varias réplicas, reloj sincronizado (NTP) | Operación | Sin fallos en 10 corridas |
| Orden de la auditoría | OK | `MarcaTiempo` estrictamente creciente (`MarcaTiempoTest`); antes, eventos del mismo tick podían quedar desordenados | Bajo con una sola instancia | Con varias réplicas, secuencia en BD (requiere DDL) | Desarrollo | Historial siempre en orden |
| MFA | PARCIAL | TOTP probado en laboratorio; en staging está apagado por `GuardiaTotpLaboratorio`; OTP por correo bloqueado sin SMTP | Medio | Decidir TOTP fuera del laboratorio y configurar SMTP | Estudiante | Login con TOTP en staging |
| RBAC y permisos por recurso | OK | `@PreAuthorize` y pruebas `RbacModulosNuevosIT`, `AdminIT` | Bajo | — | — | — |
| Aislamiento multiempresa en IncideSec | OK (simulador) | 404 en recursos ajenos (`IncidentesIT`, `EvidenciasIT`, `ChatIT`, `AgentesIT`); A1 corregido con `MultiempresaWazuhIT` 5/5 | Medio hasta validarlo con Wazuh real | E2E real A y B (§16 del hito) | Estudiante y desarrollo | Prueba E2E real en ambos sentidos |
| Aislamiento en Wazuh compartido | NO | DLS por organización diseñada (`docs/arquitectura/MULTIEMPRESA_WAZUH.md` §2.A), no aplicada | Alto si se comparte Indexer | Usuarios con DLS y prueba de `_count` por usuario | Estudiante (autorización) | El usuario de A ve 0 documentos de 002 |
| CSRF, CORS y Origin | OK | Doble envío, verificación de `Origin`, `INCIDESEC_CORS_ORIGINS` | Bajo | — | — | — |
| Límites de frecuencia | PARCIAL | Login (5 por cuenta, 100 por IP), MFA (5), colector (120 por minuto), LLM (2 concurrentes, 20 cada 10 min). En memoria y por instancia | Medio con varias réplicas | Límite distribuido si se escala | Desarrollo | — |
| SSRF y destinos salientes | OK (simulador) | `DestinoSaliente` con IP fijada, `DestinoSalienteTest` 12 | Bajo | — | — | — |
| TLS hacia Wazuh | NO | Certificados actuales sin SAN del nombre de conexión | Alto (no conecta) | Procedimiento B1 / proxy (§3 de `MULTIEMPRESA_WAZUH.md`) | Estudiante (autorización) | Handshake verificado sin `-k` |
| Secretos | PARCIAL | Variables de sesión; DPAPI para BD y MFA. Las credenciales de Wazuh todavía no están en DPAPI | Medio | Extender `iniciar.ps1` a `INCIDESEC_WAZUH_CRED_*` | Desarrollo | Ningún secreto en archivos ni historial |
| Registros sin datos sensibles | OK | `FugasDeSecretosTest`; auditoría con códigos cerrados | Bajo | — | — | — |
| Chatbot y RAG | PARCIAL | Contexto autorizado, delimitado y redactado; IA-01 corregido; batería de inyección NO EJECUTADA | Medio | 30 casos de inyección con Qwen real | Estudiante | 0 instrucciones obedecidas |
| APIs internas (Python, Ollama) | PARCIAL | Ollama solo en loopback (`ProveedorLlm`); servicio Python en red interna del compose | Medio | Comprobar con `ss` en el servidor | Operación | Sin puertos internos accesibles desde fuera |

## Infraestructura

| Punto | Estado | Evidencia | Riesgo | Acción correctiva | Responsable | Criterio de aceptación |
|---|---|---|---|---|---|---|
| Proxy inverso HTTPS (Caddy) | PARCIAL | `deploy/staging/Caddyfile` (cabeceras, `flush_interval -1`); **no ensayado** | Medio | Ensayo en un VPS o VM privada | Estudiante | Calificación A en una prueba TLS; NDJSON sin búfer |
| Backend, frontend y Python en contenedores | PARCIAL | `deploy/staging/docker-compose.yml`; arranque real del JAR verificado | Medio | `docker compose up` en el servidor | Estudiante | Salud de todos los servicios |
| PostgreSQL de producción | NO | Solo `incidesec_staging` preparado (`preparar-bd.sh`); nunca `Incidesec_test` | Alto | Base nueva con rol mínimo `incidesec_app` | Estudiante | Esquema de 41 tablas, sin datos de prueba |
| Ollama y Qwen | PARCIAL | Medido en el portátil: primer fragmento en 70–90 ms y respuesta completa en 6–8 s (`BATERIA_NEXO.md`) | Medio (costo de GPU) | Decidir la opción A, B o C de `PREPARACION_PRODUCCION.md` §2 | Estudiante | — |
| Wazuh | NO | VM apagada; Indexer solo en loopback; NSG sin verificar | Alto | Procedimiento de Azure + proxy | Estudiante | R1–R11 del informe Wazuh |
| Cortafuegos y puertos | N/V | UFW inactivo en la VM de Wazuh; NSG desconocido | Alto | Leer el NSG; UFW o proxy limitado a Tailscale | Estudiante | Solo 22 (restringido) y lo necesario |
| DNS y certificados | NO | Dominio `mayecy.com` previsto para el gateway de correo; subdominio sin decidir | Medio | Decidir subdominios | Estudiante | — |
| Almacenamiento persistente | PARCIAL | Volumen `datos` en el compose para evidencias | Medio | Respaldo del volumen | Operación | Restauración probada |

## Operación

| Punto | Estado | Evidencia | Riesgo | Acción correctiva | Responsable | Criterio de aceptación |
|---|---|---|---|---|---|---|
| Respaldos | PARCIAL | `deploy/staging/respaldo.sh`. Respaldo de `Incidesec_test` verificado con `pg_restore --list` (362 entradas, SHA-256 registrado) | Alto | Restaurar en el servidor en una base nueva y comparar conteos | Estudiante | Restauración completa medida |
| Migraciones controladas | OK | Flyway apagado; scripts en `backend/sql/` con ensayo, respaldo y rollback (V4, V5 y ensayo de V6) | Bajo | — | — | — |
| Rotación de credenciales | PARCIAL | Claves de colector con solapamiento; Wazuh por procedimiento | Medio | Calendario de rotación | Operación | — |
| Observabilidad y alertas | NO | Solo registros | Alto | Comprobación de salud + alerta de caída y de disco | Estudiante | Alerta recibida en una prueba |
| Recuperación de servicios | PARCIAL | `restart: unless-stopped` en el compose (por verificar en el servidor) | Medio | Prueba de caída controlada | Operación | Vuelve solo en menos de 1 min |
| Actualización de dependencias | PARCIAL | Versiones fijadas (Spring Boot 4.1.2, scikit-learn 1.5.2, etc.) | Medio | Revisión mensual de CVE | Desarrollo | — |
| Retención de registros | PARCIAL | Limpieza diaria de sesiones (`LimpiezaSesionesJob`); auditoría sin retención definida | Medio | Política de retención | Estudiante | — |

## Rendimiento

| Punto | Estado | Evidencia | Riesgo | Acción correctiva |
|---|---|---|---|---|
| Concurrencia general del backend | N/V | `deploy/staging/` y `backend/scripts/prueba-carga.py` existen; la carga del Hito P fue acotada (`ESTADO_ACTUAL.md` §0.00) | Medio | Carga con 20 usuarios en staging |
| Sondeo de Wazuh | PARCIAL (simulador) | Presupuesto de 120 s, 100 alertas por página, exclusión de ids de hasta 10 000 | Medio | Medir con Wazuh real: alertas por minuto con 2 agentes |
| 10, 20 o más equipos | N/V | Laboratorio: unas 1 000 alertas por día con 2 agentes (vistas del Dashboard) | Medio | Proyección tras medir; no se inventa capacidad |
| Qwen (CPU, RAM, GPU) | PARCIAL | VRAM y latencia por `num_ctx` (`RENDIMIENTO_QWEN.md`) | Medio | Medir con 5 usuarios simultáneos |
| Revalidación cada 250 ms | N/V | MEDIO-2 abierto | Bajo–medio | Medir el número de consultas por respuesta |

## Entornos

| Entorno | Base | Uso |
|---|---|---|
| Desarrollo | `incidesec_dev` | Solo arranque y lectura; nunca pruebas |
| Pruebas | `Incidesec_test` | Pruebas automatizadas y laboratorio; **nunca producción** |
| Staging | `incidesec_staging` (nueva) | Tribunal y evaluadores, solo datos ficticios |
| Producción | Base nueva por definir | Datos reales con respaldo, monitoreo y TLS |

Instalación, actualización y rollback: `GUIA_STAGING_PRIVADO.md`. Para producción se reutiliza ese procedimiento con base, secretos y dominio propios. Rollback: imagen anterior + restauración del respaldo previo a la actualización.

## Criterio para pasar a GO

Todas las filas de Seguridad e Infraestructura en OK, más:
- Restauración probada.
- Monitoreo con alerta probada.
- E2E real de Wazuh en ambos sentidos.
- Evaluación humana mínima de Nexo.
