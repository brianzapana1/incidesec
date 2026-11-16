# Matriz Go/No-Go de preparación para producción

Última revisión: 2026-11-15 (anterior: 2026-11-13). Base: commit `584e299` más los cambios de documentación de este hito.

**Veredicto: NO-GO.** IncideSec **no** está listo para producción. Hay 6 requisitos BLOQUEANTES (filas 2b, 5, 6, 13, 14 y 16): base de producción sin crear ni decidir, HTTPS y servidor sin ensayar, segundo factor apagado fuera del laboratorio (y sin SMTP saliente real para el OTP por correo), restauración de respaldo sin probar en el destino, monitoreo inexistente y Wazuh real sin validar.

No hay vulnerabilidades críticas abiertas conocidas en el código. Que las pruebas automáticas pasen no cambia el veredicto: ninguna fila de infraestructura se ejecutó en un servidor.

Complementa, sin repetirlos: `PREPARACION_PRODUCCION.md` (§4: secretos, clave V7, PostgreSQL, alojamiento y operación), `DIAGNOSTICO_DESPLIEGUE.md`, `GUIA_STAGING_PRIVADO.md`, `NUBE_GRATUITA_GO_NOGO.md` y `NUBE_INCIDESEC_LLM_GO_NOGO.md`.

## Estados

| Estado | Significado |
|---|---|
| LISTO | Implementado y probado, con evidencia citada |
| PARCIAL | Existe y funciona en parte, o está probado solo en laboratorio o con simulador |
| PENDIENTE | No existe o no se ejecutó; no impide por sí solo una puesta en marcha acotada |
| BLOQUEANTE | Sin esto no se pasa a producción |

Responsables: **Estudiante** (decisiones, gestiones y autorizaciones), **Desarrollo** (código y pruebas), **Operación** (quien administre el servidor; hoy, el estudiante).

## Evidencia automática vigente (2026-11-15)

| Prueba | Resultado |
|---|---|
| Unitarias del backend (`mvn -B -ntp test`) | 368/368 |
| Integración (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | 416/416, 0 fallos, sobre el código confirmado (Mailpit inactivo: `MailpitRealIT` no cuenta) |
| Arranque real del JAR (`probar-arranque.ps1 -Puerto 18080`) | ARRANQUE VERIFICADO (HTTP 401, proceso vivo) |
| Frontend (`tsc -b`, `lint`, `vitest`) | 0 errores; 324/324 |
| Adaptador del gateway (`unittest`) | 21/21, sintéticas |
| **NO EJECUTADO** | Navegador manual, Playwright, Newman, Docker Compose, CI, correo real, SQL de 47 tablas tras la corrección del `BEGIN`, cualquier prueba en un servidor |

## Matriz

| N.º | Requisito | Estado | Evidencia | Riesgo | Impacto | Acción pendiente | Responsable técnico | Criterio de aceptación |
|---|---|---|---|---|---|---|---|---|
| 1 | Arquitectura backend y frontend | LISTO | Monolito modular en capas; un solo origen (Caddy sirve el frontend y reenvía `/api`); JAR con arranque real verificado | Bajo | — | — | Desarrollo | Regresión y arranque en verde |
| 2a | PostgreSQL: esquema y migraciones | PARCIAL | Esquema Académico 1.0 (47 tablas) aplicado en `Incidesec_test`; Flyway apagado; scripts controlados con respaldo y ensayo. El SQL de instalación nueva **no se ejecutó** tras corregir su `BEGIN` | Medio | Una instalación nueva podría fallar a medias | Ensayo en una base temporal (ruta A de `backend/sql/reconstruccion/00_INSTRUCCIONES.md`) | Estudiante (autoriza), Desarrollo | Catálogo 47/547/115/144/29 en una base nueva |
| 2b | PostgreSQL de producción | **BLOQUEANTE** | No existe. `BootstrapRunner` solo acepta `Incidesec_test` e `incidesec_staging` (D-DEP-01). `preparar-bd.sh` actualizado a 47 tablas, sin ensayar | Alto | Sin base no hay sistema; usar la de pruebas mezclaría datos | Decidir el nombre y la guarda; crear la base con rol `incidesec_app` | Estudiante, Desarrollo | Base nueva de 47 tablas, sin datos de prueba, aplicación conectada con el rol mínimo |
| 2c | Roles y mínimo privilegio en PostgreSQL | PARCIAL | `incidesec_app`: sin superusuario ni DDL, auditoría solo `SELECT`/`INSERT`, historiales sin `DELETE`. Ensayado el 2026-11-11 con 41 tablas; no con 47. Auditoría del 2026-11-15: si `BOOTSTRAP_DB_USER` queda en `.env` tras el bootstrap, el backend sigue conectado como propietario y los `REVOKE` no aplican; las contraseñas viajan en los argumentos de `docker` y `psql` dentro de los scripts | Medio | Un fallo de la aplicación tendría más alcance del necesario | Ensayar `preparar-bd.sh` con 47 tablas; rechazar en el arranque de staging un rol propietario; pasar las contraseñas por entorno | Operación, Desarrollo | Bootstrap y regresión manual con el rol mínimo |
| 2d | Retención y crecimiento de datos | PENDIENTE | Limpieza diaria de sesiones; sin política para auditoría, señales ni notificaciones. Laboratorio: unas 1 000 alertas por día con 2 agentes | Medio | Crecimiento sin límite; posible incumplimiento de plazos de conservación | Definir plazos por tabla | Estudiante | Política escrita y tarea de depuración probada |
| 3 | Variables de entorno | PARCIAL | Lista en `backend/README.md` §3; plantilla `deploy/staging/.env.ejemplo` sin valores reales; el compose ya pasa clave V7, URL pública y funciones opcionales apagadas | Medio | Una función mal configurada queda apagada o no arranca | Validar el compose con Docker (`docker compose config`) | Operación | Arranque `healthy` con el `.env` del servidor |
| 4 | Gestión de secretos y clave maestra V7 | PARCIAL | Variables de sesión y DPAPI en el portátil; clave V7 por archivo de solo lectura en el compose. Sin lugar de respaldo de la clave; `recifrarPendientes()` sin endpoint ni tarea (`PREPARACION_PRODUCCION.md` §4.2) | Alto | Perder la clave obliga a registrar de nuevo las credenciales de Wazuh; no se puede rotar | Decidir el respaldo de la clave; exponer la rotación | Estudiante, Desarrollo | Rotación ensayada sin perder credenciales; ningún secreto en archivos ni historial |
| 5 | TLS y HTTPS | **BLOQUEANTE** | `deploy/staging/Caddyfile` (HSTS, CSP, sin búfer para NDJSON). **Nunca ejecutado**: no hay servidor ni dominio | Alto | Sin HTTPS la cookie `__Host-` no funciona y las credenciales viajan en claro | Ensayo en un VPS o VM con dominio | Estudiante | Calificación A en una prueba TLS; cookie `Secure` operativa |
| 6 | Autenticación y MFA | **BLOQUEANTE** | Autenticación: `AuthIT`, `FuerzaBrutaIT`, política de contraseñas. MFA: TOTP solo con el perfil `test` (`GuardiaTotpLaboratorio`); OTP por correo sin SMTP real | Alto | Cuentas de administración sin segundo factor en un producto de seguridad | Decidir TOTP fuera del laboratorio (con su prueba) o configurar SMTP | Estudiante, Desarrollo | Inicio de sesión con segundo factor en staging |
| 7 | Sesiones y cookies | LISTO | Sesión opaca validada en base en cada petición; cookie `__Host-` HttpOnly, `SameSite=Strict`; `SesionCookieIT`, `SesionesIT`, `SesionConcurrenciaIT`, `InactividadRealIT` | Bajo (con varias réplicas, sincronizar relojes) | — | — | Desarrollo | Regresión en verde |
| 8 | CSRF, CORS y cabeceras | LISTO en código; PARCIAL en despliegue | Doble envío, verificación de `Origin`, `INCIDESEC_CORS_ORIGINS`; cabeceras en Caddy sin comprobar en un servidor | Bajo | — | `curl -I` en el servidor | Operación | HSTS y CSP presentes en la respuesta real |
| 9 | RBAC y aislamiento entre organizaciones | LISTO en IncideSec | `@PreAuthorize`; 404 en recursos ajenos: `IncidentesIT`, `EvidenciasIT`, `AgentesIT`, `RiesgosIT`, `SenalesIT`, `FuentesIT`, `ChatIT`, `NotificacionesIT`, `MultiempresaWazuhIT`, `CredencialesSalientesIT`, `RbacModulosNuevosIT`. La organización sale de la sesión | Medio hasta validarlo con dos organizaciones reales | Fuga de datos entre empresas | E2E con dos organizaciones en ambos sentidos | Estudiante, Desarrollo | Ningún dato de A visible para B en la prueba real |
| 10 | Límites de frecuencia | PARCIAL | Login (5 por cuenta, 100 por IP), MFA (5), colector (120 por minuto), LLM (2 concurrentes, 20 cada 10 min). En memoria y por instancia | Medio con varias réplicas | Los límites se multiplican por réplica | Límite distribuido solo si se escala | Desarrollo | — |
| 11 | Auditoría | LISTO | `eventos_auditoria` inmutable por trigger; orden estricto (`MarcaTiempoTest`); `RolesAuditoriaIT`, `AuditoriaBootstrapIT`. Sin retención definida (2d) | Bajo con una instancia | — | Con varias réplicas, secuencia en base (requiere DDL) | Desarrollo | Historial siempre en orden |
| 12 | Manejo de errores | LISTO | `GlobalExceptionHandler` con correlación y códigos cerrados; `FugasDeSecretosTest`; en staging sin traza ni mensaje interno | Bajo | — | — | Desarrollo | Ninguna respuesta con datos internos |
| 13 | Respaldo y restauración | **BLOQUEANTE** | `deploy/staging/respaldo.sh` (volcado, SHA-256, `pg_restore --list`, 14 copias). Verificado solo el listado de un respaldo de `Incidesec_test`. Sin copia fuera del servidor ni cifrado | Alto | Una pérdida del servidor es pérdida total de datos | Restaurar en una base nueva del servidor y comparar conteos; copia cifrada externa | Estudiante, Operación | Restauración completa medida, con tiempo anotado |
| 14 | Registros y observabilidad | **BLOQUEANTE** | Solo registros: texto del backend y JSON de Caddy sin cabeceras sensibles, con rotación. Sin Actuator, métricas ni alertas | Alto | Una caída o un disco lleno pasan inadvertidos | Comprobación externa de salud con alerta de caída y de disco | Estudiante, Operación | Alerta recibida en una caída provocada |
| 15 | Uso de recursos y rendimiento | PENDIENTE | Carga acotada del Hito P; Qwen medido en el portátil (primer fragmento 70 a 90 ms, respuesta 6 a 8 s). Sin prueba con 20 usuarios ni medición de la revalidación cada 250 ms | Medio | Capacidad desconocida; no se promete ninguna cifra | Carga con 20 usuarios en staging | Desarrollo | Tiempos medidos y anotados |
| 16 | Integración Wazuh | **BLOQUEANTE** (para ofrecer esa integración) | Cliente PULL, sondeo automático y multiempresa probados con simulador (`WazuhPullIT`, `MultiempresaWazuhIT`). Hay señales Wazuh en la organización del laboratorio, pero el E2E real y el aislamiento en un Indexer compartido (DLS) no están documentados como validados; TLS con SAN pendiente | Alto si se comparte Indexer | Una empresa podría ver alertas de otra en Wazuh | `PROCEDIMIENTO_WAZUH_REAL_AZURE.md`; usuarios con DLS | Estudiante (autoriza), Desarrollo | Handshake sin `-k`; el usuario de A ve 0 documentos de B |
| 17 | Gateway SMTP (opción A) | PENDIENTE | Ingesta de eventos probada (`CorreoIngestaIT`); parte 1 del adaptador probada con muestras sintéticas (`gateway/`); procedimiento de laboratorio preparado. Postfix y Rspamd **no instalados**; liberación de retenidos pendiente de D-GW-02; límite abierto de colisión de identidad entre la propuesta de Rspamd y la acción efectiva (`gateway/README.md`) | Medio | La integración de correo no puede ofrecerse todavía | `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`, pruebas 1 a 10 | Estudiante (VM y DNS), Desarrollo | Las 10 pruebas con resultado real anotado |
| 18 | IA: Nexo y clasificador | PARCIAL | Nexo: contexto autorizado, delimitado y redactado; `ChatIT` 41; sin evaluación humana ni batería de inyección de 30 casos; guion de navegador sin ejecutar. Clasificador: sin modelo ni datos etiquetados; queda NO DISPONIBLE | Medio | Respuestas incorrectas presentadas como ciertas; sin clasificación automática | Evaluación humana mínima; taxonomía (H-07) y anotación con dos evaluadores | Estudiante | 0 instrucciones inyectadas obedecidas; métricas reales del clasificador |
| 19 | Notificaciones | PARCIAL | Avisos internos y cola de correo probados (`NotificacionesIT`); regla y correo apagados por defecto; sin preferencias por usuario; ningún correo real enviado | Medio | Avisos urgentes que no llegan | Decidir el umbral (D-NOT-02); prueba con Mailpit; SMTP real | Estudiante | Aviso recibido en una prueba controlada |
| 20 | Riesgos | PARCIAL | El nivel sale de `matriz_riesgo_celdas`, nunca del código; `RiesgosIT`. Ninguna organización tiene un modelo aprobado (`R01` y `R02` sin aplicar) | Medio | Sin modelo aprobado no hay nivel oficial | Aprobar umbrales (H-02) | Estudiante | Modelo aprobado y evaluación de un incidente real |
| 21 | Archivos y evidencias | LISTO en código; PARCIAL en despliegue | Almacén privado con validación de tipo y tamaño, descarga autorizada (`EvidenciasIT`, `EvidenciaValidadorTest`). El volumen `datos` entra en el respaldo, sin restauración probada | Medio | Pérdida de evidencias | Incluir el volumen en la prueba de restauración | Operación | Evidencia descargable tras restaurar |
| 22 | Dependencias y actualizaciones | PARCIAL | Versiones fijadas (Spring Boot 4.1.2, `pnpm-lock.yaml`). CI con `pnpm audit` informativo, sin ejecutar; sin análisis de CVE del backend | Medio | Vulnerabilidades conocidas sin detectar | Revisión mensual; análisis de dependencias del backend | Desarrollo | Informe sin vulnerabilidades altas abiertas |
| 23 | Contenedores y despliegue reproducible | PARCIAL | `deploy/staging/` (compose, Dockerfile, Caddy, base, respaldo); usuario sin privilegios; red interna; reinicio automático. **Nunca ejecutado con Docker** tras los cambios de hoy | Medio | El primer despliegue puede fallar | `docker compose config` y `up` en el servidor | Operación | Todos los servicios `healthy` |
| 24a | Integración continua | PENDIENTE | `.github/workflows/ci.yml` (backend, frontend, gateway, gitleaks). Sin ejecutar: no hay remoto | Bajo | Sin verificación automática al integrar | Decidir el remoto privado | Estudiante | Flujo en verde en el primer envío |
| 24b | Pruebas E2E y de regresión | PARCIAL | Regresión automática completa. Playwright: `humo` y `real` ejecutados en el Hito P; `plataforma`, `asistente` y `mfa-totp` no. Newman no instalado. Guion de navegador sin ejecutar | Medio | Defectos de interfaz no detectados | Ejecutar el guion de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5 | Estudiante | Cada escenario con resultado real y captura |
| 25 | Procedimientos de incidentes y recuperación | PENDIENTE | Parada, recuperación, actualización y vuelta atrás escritas en `GUIA_STAGING_PRIVADO.md` §3 (pasos 8, 10 y 11), sin ensayar. Sin procedimiento ante compromiso de credenciales ni contactos | Medio | Respuesta improvisada ante una caída o una intrusión | Escribir y ensayar el procedimiento | Estudiante | Simulacro de caída y de restauración completado |

## Entornos

| Entorno | Base | Uso |
|---|---|---|
| Desarrollo | `incidesec_dev` | Solo arranque y lectura; nunca pruebas |
| Pruebas | `Incidesec_test` | Pruebas automatizadas y laboratorio; **nunca producción** |
| Staging | `incidesec_staging` (nueva) | Tribunal y evaluadores, solo datos ficticios |
| Producción | Base nueva por definir | Datos reales con respaldo, monitoreo y TLS |

## Orden recomendado para levantar los bloqueos

1. Decidir servidor y dominio; ensayar `deploy/staging/` completo (filas 2b, 2c, 5 y 23).
2. Probar la restauración en ese servidor (13) y montar la alerta de caída y de disco (14).
3. Decidir el segundo factor fuera del laboratorio y el SMTP saliente (6 y 19).
4. Validar Wazuh real con dos organizaciones (9 y 16).
5. Evaluación humana de Nexo y guion de navegador (18 y 24b).

## Criterio para pasar a GO

Ninguna fila BLOQUEANTE, las filas 2a, 4, 9 y 23 en LISTO y, además: restauración probada, alerta probada, E2E real de dos organizaciones y evaluación humana mínima de Nexo. Las integraciones de Wazuh y de correo pueden quedar fuera de una primera puesta en marcha si se declaran no disponibles.
