# Plan maestro IncideSec: SMTP A/B/C, IA, Nexo, notificaciones y base de datos reproducible

Fecha: 2026-11-14. **Cierre de la Fase 0 (auditoría).** No modifica código, esquema ni datos.
Documento hermano: `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`.

Estados: DISEÑADO (sin código), IMPLEMENTADO (código en el repositorio), PROBADO (pruebas automáticas aprobadas), VALIDADO (funcionó en un entorno real documentado).

Método de la auditoría: lectura del código y de la documentación vigente, y consultas **de solo lectura** (`BEGIN TRANSACTION READ ONLY` ... `ROLLBACK`) sobre `Incidesec_test` el 2026-11-14 entre las 17:30 y las 18:05 (hora de Bolivia). No se consultó `incidesec_dev`. No se ejecutaron pruebas nuevas en esta fase.

---

## 1. Inventario de componentes existentes

| Área | Componente | Estado |
|---|---|---|
| Base de datos | `Incidesec_test`: 47 tablas, 547 columnas, 115 FK, 144 índices, 29 triggers, 11 funciones, solo esquema `public`, solo extensión `plpgsql`, sin `flyway_schema_history` | Verificado hoy |
| Wazuh | Cliente PULL, normalizador, vinculación DEDICADA/COMPARTIDA, credenciales V7, sondeo automático (cambios sin commit) | IMPLEMENTADO, PROBADO con simulador; piloto Azure VALIDADO el 2026-11-14 (891 señales) |
| Correo | Ingesta de eventos del gateway y verificación de solo lectura | IMPLEMENTADO, PROBADO; sin gateway real |
| Políticas de correo | Tablas `politicas_correo` y `despliegues_politica_correo` | Solo esquema, 0 filas, sin código |
| Notificaciones | Tabla `notificaciones` (cola persistente con idempotencia, intentos y bloqueo) | Solo esquema, 0 filas, sin código ni pantalla |
| SMTP saliente | Spring Mail para OTP e invitaciones (TLS 1.2/1.3 obligatorio, plazos acotados) | IMPLEMENTADO, PROBADO |
| Nexo | Chat con RAG estructurado, modos GENERAL, CUENTA, ORGANIZACION; contexto de pantalla | IMPLEMENTADO, PROBADO; **defectos confirmados** (§5) |
| Clasificador | Pipeline Python (`ia/incidesec_ia/`), TF-IDF + LinearSVC, servicio FastAPI | IMPLEMENTADO; **multiclase no validado** (§6) |
| Riesgos | Matriz 5×5, evaluación, historial | IMPLEMENTADO, PROBADO; sin modelo cargado en Laboratorio A |
| SUPERADMIN | Alta con ventana de 60 min, TOTP obligatorio, confirmación de instalaciones Wazuh dedicadas | IMPLEMENTADO, PROBADO; apagado (`INCIDESEC_PLATAFORMA_HABILITADA=false`), 0 administradores |

Procesos en este equipo a las 18:04: backend **detenido** (8080 sin escucha), servicio de IA **detenido** (8090), Ollama **activo** (11434).

---

## 2. Tabla A/B/C

Detalle completo en `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`.

| Opción | Rol | Estado | Pruebas SMTP |
|---|---|---|---|
| A: Postfix + Rspamd + adaptador IncideSec | Principal | Ingesta IMPLEMENTADA; adaptador, políticas y retenidos DISEÑADOS | Ninguna |
| B: Postfix + motor Java | Experimental | DISEÑADO | Ninguna |
| C: SMTP propio | Investigación | DISEÑADO | Ninguna |

Bloqueo de decisión: la opción A contradice `D-GW-01` (IncideSec no actúa sobre el gateway). Se propone `D-GW-02` (el adaptador del gateway **tira** políticas y órdenes; IncideSec nunca se conecta al gateway). Requiere aprobación.

---

## 3. Implementado frente a pendiente

| Requisito del encargo | Situación real | Falta |
|---|---|---|
| Políticas que llegan a Postfix/Rspamd antes de entregar | No existe canal | Adaptador, publicación versionada, confirmación |
| Retenidos: liberar o borrar con autorización | No existe | API, permiso `CORREO_LIBERAR` (propuesto), pantalla, ejecución en el gateway |
| Reintentos e idempotencia de eventos del gateway | La API ya es idempotente por lote | Spool y reintentos en el adaptador |
| Sondeo Wazuh automático cada hora | Código hecho, **sin commit** y sin arrancar | Cierre de hito: pruebas, auditoría, documentación, commit |
| Intervalo por fuente | Existe (`intervalo_segundos`) | La fuente real tiene **300 s**, no 3600: lo cambia el usuario desde la interfaz si quiere una hora |
| Confirmación DEDICADA persistente | Código hecho (SUPERADMIN, V6) | Habilitar plataforma y crear el primer SUPERADMIN; hoy depende de `INCIDESEC_WAZUH_ASIGNACIONES` en cada arranque y el lanzador no la guarda |
| Refresco de vistas | Señales e Incidentes (sin commit) | Riesgos, Fuentes; Notificaciones no existe |
| Notificaciones internas y por correo | Solo la tabla | Todo el módulo (§7) |
| Preincidente desde alerta importante | No existe | Diseño (§6.3) |
| Reconstrucción desde cero | **Ya existe y fue verificada el 2026-11-13** (§8) | Datos iniciales (categorías) y guía de accesos |

---

## 4. Arquitectura de laboratorio y de PYME

Ver §8 del documento de decisión: cinco escenarios, definiciones (MTA, gateway, servidor de buzones, VM, VPS, servidor físico) y tabla «Laboratorio IncideSec frente a PYME real». Azure, Tailscale, Nginx y un VPS **no** son requisitos para usar IncideSec.

---

## 5. Estado real de Nexo

### 5.1 Causa raíz del fallo «¿En qué página estoy?»

El frontend **sí** envía la pantalla actual (`frontend/src/features/ia/hooks/usePaginaActual.ts:17-27`, campo `pagina` de la petición de flujo). El backend **solo la usa si la pregunta coincide** con la expresión `DEICTICO` (`backend/.../ia/servicio/ChatService.java:127-128`, usada en `:133`, `:385` y `:412`). Si no coincide, la pantalla se descarta y la pregunta cae en los modos CUENTA o GENERAL, que describen el producto en general.

Prueba ejecutada hoy con la expresión exacta del código en Java 21.0.9:

| Pregunta | ¿Se reconoce la pantalla? |
|---|---|
| ¿En qué página estoy? | **No** |
| ¿Qué estoy viendo? | **No** |
| ¿Qué señales aparecen aquí? | **No** |
| ¿Qué hay acá? | **No** |
| Which page am I on? / What am I looking at? | **No** |
| que senales aparecen aqui? (sin tildes) | Sí |
| explica esta página | Sí |

Dos causas:
1. Faltan formas habituales («en qué página estoy», «qué estoy viendo», «which page», «looking at»).
2. `\baqu[ií]\b` y `\bac[aá]\b` fallan con tilde: en Java 21 `\b` se define con `\w` ASCII, y «í» o «á» no son caracteres de palabra, así que no hay límite de palabra entre «í» y «?».

### 5.2 Otros defectos confirmados en el código

| Id | Defecto | Ubicación |
|---|---|---|
| N-2 | En Señales, Nexo solo recibe el conteo por estado; no puede decir **qué** señales aparecen. | `ChatService.java:722-729` |
| N-3 | En el detalle de una señal (`SENAL`), la pantalla está marcada sin datos: la señal nunca se lee. | `Pantalla.java:24` (`conDatos=false`) |
| N-4 | Los filtros de Señales no viajan: `paginaDe` solo toma `estado` en Incidentes y `nivel` en Riesgos. | `usePaginaActual.ts:21-22` |
| N-5 | Todo el contexto exige `INCIDENTES_LEER`; un usuario con `SENALES_LEER` y sin ese permiso no recibe nada. | `ChatService.java:698` |
| N-6 (hipótesis) | La regla de Base64 del redactor (`[A-Za-z0-9+/]{40,}`) puede tapar rutas largas de registro o archivos de alertas Wazuh y producir `[REDACTADO]`. No verificado con datos reales. | `Redactor.java:28` |

### 5.3 Corrección propuesta (Fase 2)

1. Reemplazar la detección por una lista de patrones con `(?U)` (clases Unicode) y añadir las formas que faltan, con pruebas unitarias de las 10 preguntas del encargo en ES y EN.
2. En Señales, incluir las N señales más recientes visibles (título, fuente, severidad, estado, fecha) leídas por el backend con la organización de la sesión, respetando los filtros que la interfaz declare (estado, fuente) y validados en el servidor.
3. En `SENAL`, leer esa señal por id con la organización de la sesión (otra organización: sin fila).
4. Escenarios de prueba del encargo: Inicio, Señales, detalle de incidente, Riesgos, cambio de sesión, usuario sin permiso, otra organización, texto malicioso en alertas, cambio de filtros e información inexistente.

---

## 6. Estado del modelo de IA y métricas

### 6.1 Hechos

- `modelos_ia` en `Incidesec_test`: 56 modelos CLASIFICACION VALIDADO activos y 34 inactivos, todos en organizaciones de prueba `it-*` creadas por las pruebas de integración. **Laboratorio A no tiene ningún modelo de clasificación**; solo un registro ASISTENTE en BORRADOR (`qwen2.5:7b-instruct`).
- `docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md:7`: «Este informe no declara nada VALIDADO». El modelo MeAJOR (`meajor-exploratorio-0`) es binario, exploratorio, BORRADOR y **no valida el clasificador multiclase ni la detección de phishing** (`:73`). Su F1 macro en validación cruzada (0,9525 ± 0,018) no es una métrica del clasificador de incidentes.
- La ingesta Wazuh y de correo **no clasifica**: no se invoca el clasificador al ingerir.
- Pendientes previos a validar el multiclase: taxonomía aprobada, segundo anotador, kappa y calibración (`INFORME_HITO_IA_CALIDAD.md:129`).

### 6.2 Severidad interna 20

Origen: `WazuhNormalizador.java:88`, `severidad = round(rule.level × 100 / 15)`. Distribución real en Laboratorio A: nivel 3 → 20 (239 señales), 4 → 27 (67), 5 → 33 (221), 7 → 47 (360), 8 → 53 (4). Es una **reescala técnica de Wazuh (0-15) a 0-100**, no un riesgo empresarial ni una confianza del modelo.

### 6.3 Propuesta para alertas importantes (sin IA no validada)

Separar cinco magnitudes: severidad técnica de Wazuh; confianza del clasificador (solo con modelo VALIDADO); prioridad de revisión; riesgo 5×5; incidente confirmado por una persona.

Recomendación: la automatización llega **hasta la señal**, no hasta el incidente. Una regla determinista y configurable (por ejemplo nivel Wazuh ≥ 10, o regla en lista) marca la señal con prioridad alta, la agrupa con repeticiones (misma regla, agente y ventana) y genera una notificación. La persona autorizada abre el incidente desde la señal con el flujo de asociación existente. Ventajas: no hay incidentes masivos, no se necesita un actor del sistema en `incidentes` y no cambia la máquina de estados (`EstadoIncidente.java:13`). Si se exige un estado «Pendiente de validación», requiere cambio de esquema (CHECK de `incidentes.estado`) y aprobación formal.

---

## 7. Plan de notificaciones

Base existente: tabla `notificaciones` con `estado` (PENDIENTE, PROCESANDO, ENVIADA, FALLIDA, CANCELADA), `idempotencia_clave` única por organización, `intentos`/`max_intentos`, `proximo_intento_at`, `tomada_por`/`tomada_at` y `ultimo_error_redactado`. Sirve como outbox transaccional sin tabla nueva.

Limitaciones del esquema actual que exigen decisión:
- `tipo` admite solo ASIGNACION, RIESGO, ESTADO, RECORDATORIO, OTRA. «Señal relevante», «correo retenido» y «error de integración» irían como OTRA con subtipo en `contenido`, o requieren ampliar el CHECK.
- No hay columna de **leída/no leída** para las internas. Guardarlo en `contenido` sería frágil; lo correcto es una columna nueva (cambio de esquema con aprobación).
- No hay preferencias de recepción por usuario.

Diseño propuesto: escribir la notificación en la misma transacción que el hecho; un proceso programado toma lotes con `FOR UPDATE SKIP LOCKED`, envía por el `JavaMailSender` existente, aplica backoff y límite por destinatario y ventana, y audita. Destinatarios: misma organización, permiso requerido para ver la entidad y responsable asignado. Plantillas ES/EN con contenido mínimo y enlace a la ruta de la interfaz (sin tokens). Pruebas con transporte simulado; prueba real separada y autorizada.

---

## 8. SQL de las 47 tablas: estado y ubicación

| Pregunta | Respuesta verificada |
|---|---|
| Tablas reales en `Incidesec_test` | 47 en `public` (lista completa en el diccionario). Ninguna tabla ajena al modelo. |
| Cómo se crearon | V1 (39 tablas, consolidado) + V4 y V5 por estrategia C (2026-11-10) + V6 y V7 por `backend/scripts/aplicar-v6-v7.ps1` (2026-11-13). |
| Migraciones Flyway aplicadas | Ninguna: Flyway está apagado y no existe `flyway_schema_history`. `db/migration` tiene V1 a V3; V3 no está aplicada. |
| SQL integrado completo | `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` (1692 líneas). |
| ¿Reconstruye una base vacía? | Sí. Verificado el 2026-11-13 en base temporal: `pg_dump --schema-only` idéntico, en orden, al de la ruta 41 → V6 → V7. Se aborta con `Incidesec_test`, `incidesec_dev` o una base con tablas, y comprueba 47/547/115/144/29 al final (`docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` §3). |
| Diferencias con la base física | 6 líneas, todas de V3 (longitud mínima 12 frente a 15 y rotación 90 frente a 30) y el orden físico de 2 columnas de `usuarios`. |
| Doble camino | El SQL desde cero y Flyway V1 no deben ejecutarse sobre la misma base: ambos crean las mismas tablas y el SQL desde cero rechaza una base con tablas. |
| Datos de prueba residuales | 26 463 organizaciones, de las cuales 376 no empiezan por `it-`; 24 132 roles. Es residuo de las suites, no parte del modelo. Una base nueva no lo arrastra porque el SQL no contiene datos. |

Conclusión: **no hace falta crear un nuevo `01_ESQUEMA_COMPLETO.sql`**: duplicaría un archivo ya verificado. En la Fase 4 se propone `backend/sql/reconstruccion/00_INSTRUCCIONES.md`, que apunta al archivo existente, más `02_DATOS_INICIALES.sql` y `03_DATOS_DEMO_LABORATORIO.sql`.

Hueco encontrado: **ningún script ni el bootstrap crea `categorias_incidente`**. Una instalación nueva queda sin categorías. La taxonomía está pendiente de aprobación académica (`docs/ia/TAXONOMIA_RECOMENDADA_V2.md`), así que `02_DATOS_INICIALES.sql` necesita esa decisión.

---

## 9. Procedimiento de reconstrucción (propuesto; requiere autorización para ejecutarlo)

1. Crear una base temporal con nombre explícito, por ejemplo `incidesec_reconstruccion_20261115`.
2. `psql -X -v ON_ERROR_STOP=1 -d incidesec_reconstruccion_20261115 -f docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`.
3. Comparar el catálogo con `backend/sql/flyway/extraer_catalogo_SOLO_LECTURA.sql` y con `Incidesec_test`.
4. Cargar datos iniciales (cuando existan) y ejecutar el bootstrap de organización y administrador (`INCIDESEC_BOOTSTRAP_*`, que crea el catálogo de 31 permisos, el rol ADMIN y el primer administrador sin contraseñas por defecto).
5. Arrancar el JAR contra la base temporal y ejecutar la prueba de arranque y una prueba de humo.
6. Eliminar la base temporal por OID, como en el ensayo del 2026-11-13.

Nota: `BootstrapRunner` solo acepta `Incidesec_test` o `incidesec_staging`. Arrancar contra una base temporal exige revisar esa guarda; no se cambia sin autorización.

---

## 10. Estrategia SUPERADMIN

Ya implementada (`plataforma/servicio/PlataformaService.java`): el operador define `INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO` y una contraseña temporal solo en la sesión; la cuenta nace `PENDIENTE_MFA`; hay 60 minutos (`VENTANA_ALTA`) para inscribir TOTP y cambiar la contraseña; todo queda en `eventos_plataforma`. No hay contraseña fija en SQL ni credenciales por defecto. Estado actual: plataforma apagada y 0 administradores. Crear el primero es una acción privilegiada que requiere autorización del usuario.

---

## 11. Pruebas y evidencias de esta fase

| Evidencia | Resultado |
|---|---|
| Inventario de catálogo (solo lectura) | 47 / 547 / 115 / 144 / 29; 0 vistas; 11 funciones; solo `plpgsql`; sin Flyway |
| Consulta de Laboratorio A (solo lectura) | Ver §12, hallazgo H-01 y §6.2 |
| Expresión `DEICTICO` en Java 21.0.9 | 7 de 9 preguntas no reconocidas (§5.1) |
| Pruebas automáticas nuevas | Ninguna en esta fase |

Las consultas están en el directorio temporal de la sesión y no se versionan.

---

## 12. Hallazgos que requieren decisión del usuario

| Id | Hallazgo | Acción propuesta |
|---|---|---|
| H-01 | El agente `002` tiene **dos filas**: «Brian», RECHAZADO a las 02:22, y «BrianLaptop», **APROBADO a las 02:37:33**, con 31 señales ingeridas a las 02:37:50. Contradice que 002 esté rechazado. | Revocar «BrianLaptop» desde Integraciones > Agentes si no debe aportar señales. Las 31 señales no se borran (regla de no eliminar datos); pueden marcarse como descartadas. |
| H-02 | Laboratorio A: 0 modelos de riesgo. El módulo Riesgos no está roto; no tiene modelo. | Aprobar los umbrales de `backend/sql/riesgos/R01` y autorizar R01 y R02. |
| H-03 | La fuente Wazuh real sondea cada 300 s. | Cambiar a 3600 s desde la interfaz si se quiere una hora. |
| H-04 | Sin SUPERADMIN, la confirmación DEDICADA depende de una variable de entorno en cada arranque. | Autorizar la creación del primer SUPERADMIN. |
| H-05 | El gateway A contradice D-GW-01. | Aprobar o rechazar D-GW-02. |
| H-06 | Notificaciones: sin columna de leída y `tipo` limitado. | Aprobar o rechazar el cambio de esquema para notificaciones. |
| H-07 | Sin categorías en una instalación nueva. | Aprobar la taxonomía para los datos iniciales. |

---

## 13. Archivos modificados en esta fase

Creados: este documento y `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`. Ningún otro archivo cambió. Siguen sin commit los cambios previos de sondeo automático y refresco (Fases B y C del hito anterior) y el documento de Etapa 3.

---

## 14. Fases y orden propuesto

El orden del encargo se mantiene con un ajuste: Nexo se adelanta dentro de la Fase 2 porque su causa raíz está probada y la corrección es pequeña y aislada.

| Fase | Contenido | Depende de |
|---|---|---|
| 1 | Cerrar el hito pendiente del sondeo automático y el refresco (pruebas, auditoría, documentación, commit); resolver H-01 y H-03 | Autorización del commit |
| 2 | Nexo (§5.3); Riesgos (H-02); auditoría del clasificador sin activar decisiones | Umbrales de riesgo |
| 3 | Notificaciones (§7) | H-06 |
| 4 | `backend/sql/reconstruccion/`, guía de accesos y ensayo en base temporal | Autorización del ensayo; H-07 |
| 5 | Gateway A en VM local (escenario 1) | D-GW-02; VM Ubuntu local |
| 6 | Prototipo B y comparación A frente a B | Fase 5 |
| 7 | Prototipo C aislado | Ninguna (investigación) |

## 15. Próximos pasos manuales para el usuario

1. Revocar el agente 002 «BrianLaptop» si no debe aportar señales (H-01).
2. Autorizar el cierre y commit del hito de sondeo automático y refresco (Fase 1).
3. Aprobar los umbrales de riesgo 1–4 / 5–9 / 10–16 / 17–25 para Laboratorio A (H-02).
4. Decidir D-GW-02 (H-05) y el cambio de esquema de notificaciones (H-06).
5. Autorizar, cuando convenga, el ensayo de reconstrucción en una base temporal y la creación del primer SUPERADMIN.
6. Preparar una VM Ubuntu local para el gateway de laboratorio (Fase 5); no requiere IP pública ni cambios de DNS.
