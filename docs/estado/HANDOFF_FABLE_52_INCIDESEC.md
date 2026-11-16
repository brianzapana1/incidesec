# HANDOFF — sesiones Fable 5.2 (esfuerzo HIGH) — IncideSec

Documento único de relevo entre conversaciones. Última actualización: 2026-11-15 (sesión 2). La sesión 1 (2026-11-14) queda resumida en §8.

Estados: IMPLEMENTADO (código en el repositorio), PROBADO (pruebas automáticas ejecutadas con cifras), VALIDADO (entorno real). **Nada de las dos sesiones está VALIDADO**: no hubo prueba manual en navegador. **Nada está commiteado ni enviado**: último commit `0414eb5`, rama `main`.

Detalle: `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md`, `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md` y el bloque vigente de `docs/estado/ESTADO_ACTUAL.md`.

## 1. Estado al iniciar la sesión 2

- Contexto recuperado de este documento, `PLAN_TRABAJO_PENDIENTE.md` §0.NX y §0.BD, el informe del 2026-11-14, `NEXO_CONTEXTO_VALIDACION_REAL.md`, `CLAUDE.md` y la memoria de Claude Code. No se reanudó el historial anterior. `CLAUDE.local.md`, `.claude/rules/` y `AGENTS.md` no existen.
- Git: 40 archivos modificados y los nuevos de la sesión 1, sin commit. `git diff --check` limpio. Nada preparado (`staged`).
- Línea base medida antes de tocar código: integración **413/413**, unitarias **367/367**, frontend **324/324**.
- **La cifra 417 de la sesión 1 no era reproducible tal cual.** 417 = 413 + 4 pruebas de `MailpitRealIT`, que solo corren con Mailpit activo. Sin Mailpit esa clase informa 0 pruebas (no las cuenta como omitidas). `PlataformaBdTemporalIT` (6) y `PrecongelacionBdTemporalIT` (2) informan 0 sin su base temporal.

## 2. Cambios de la sesión 2

### 2.1 Defecto corregido: ninguna tarea programada corría (IMPLEMENTADO, PROBADO)

- `@EnableScheduling` solo existía dentro de `LimpiezaSesionesJob`, que está apagado por defecto. Fuera del perfil `staging` no se ejecutaba ningún `@Scheduled`: ni el sondeo automático de Wazuh (sesión anterior), ni la regla de notificaciones.
- Las pruebas no lo detectaban porque llaman a `sondearProgramadas()` y a `generarSenalesRelevantes()` directamente.
- Corrección: `backend/src/main/java/com/incidesec/backend/Planificador.java` (`incidesec.planificador.habilitado`, encendido por defecto). Las pruebas de integración lo apagan en `application-test.properties`. Prueba: `PlanificadorTest`.
- **Consecuencia operativa:** en el próximo arranque de `lab` con `INCIDESEC_WAZUH_PULL_HABILITADO=true`, el sondeo automático empezará a ejecutarse de verdad (cada fuente según su intervalo; la del laboratorio, 300 s). No se ha observado en ejecución real: la prueba de arranque usa el perfil `test`, que lo apaga.

### 2.2 Nexo: cierre de huecos (IMPLEMENTADO, PROBADO)

- `/notificaciones` no informaba pantalla. Ahora sí: `Pantalla.CATALOGO` (`NOTIFICACIONES`), `usePaginaActual.ts`, `chatApi.ts`. En esa pantalla los avisos propios se consultan aunque la pregunta no los nombre.
- `ChatIT` 39 → 41. Pruebas nuevas:
  - `losPendientesPonenPrimeroLosAsignadosOmitenLosFinalesYElDetalleTraeSoloLasAccionesRecientes`: incidentes pendientes, acciones recientes y contexto obsoleto (incidente eliminado).
  - `losAvisosPropiosLleganANexoYRevocarSenalesLosRetiraJuntoConLaSenalEnPantalla`: avisos reales dentro de Nexo, pantalla de notificaciones y revocación de `SENALES_LEER` con señal y avisos en pantalla (cierra B10 de la auditoría del 2026-11-14).
- Los 10 casos del encargo tienen prueba automática. Los 6 escenarios de navegador siguen **NO EJECUTADOS**: guion en `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5.

### 2.3 Aviso urgente por correo (IMPLEMENTADO, PROBADO; APAGADO)

- `notificaciones/servicio/CorreoAvisos.java` y cuatro consultas nuevas en `NotificacionRepositorio`. Sin cambio de esquema: las filas `canal = 'EMAIL'` de la tabla `notificaciones` son la cola de salida y usan las columnas que ya existían (`intentos`, `max_intentos`, `proximo_intento_at`, `tomada_por`, `tomada_at`, `ultimo_error_redactado`).
- Una fila EMAIL por aviso interno `SENAL_RELEVANTE` sin leer cuya prioridad esté en `correo-prioridades` (por defecto `CRITICA`). Idempotente. Reintentos con espera doble (tope 60 min) hasta `max_intentos` (5). Dos instancias no toman la misma fila (`FOR UPDATE SKIP LOCKED`). Entrega «al menos una vez».
- Al enviar se comprueba de nuevo: usuario y organización activos, `SENALES_LEER` y `SENALES_REVISAR` vigentes, señal aún PENDIENTE. Si no, la fila queda CANCELADA.
- El mensaje no lleva título, equipo ni contenido de la alerta: prioridad y enlace a `/senales/{id}` (exige iniciar sesión). Texto en español o inglés según el idioma de la organización. El enlace usa `incidesec.plataforma.url-publica`; sin ella el correo no lleva enlace.
- No envía a dominios reservados (`.example`, `.test`) salvo captura local (Mailpit). No arranca sin SMTP, con remitente de ejemplo, ni contra `incidesec_dev` (esta última guarda se añadió también a `GeneradorNotificaciones`).
- Encendido: `INCIDESEC_NOTIFICACIONES_CORREO=true`. **No se envió ningún correo real**: la prueba usa un doble del SMTP.
- Límites: sin preferencias por usuario (el esquema no tiene dónde guardarlas; el idioma es el de la organización); `ix_notificaciones_cola` no incluye `canal`.
- Auditoría del cambio (`auditor-incidesec`): 1 CRÍTICO (el de §2.1), 2 ALTO, 2 MEDIO, 3 BAJO. Corregidos todos menos el BAJO del índice.

### 2.4 Wazuh

- Una fuente PULL creada sin intervalo nace con 3600 s (`FuenteService.crear`). Al actualizar no se aplica: el valor explícito se conserva. La fuente del laboratorio sigue en 300 s; no se tocó. Prueba en `FuentesIT`.
- Auditoría de solo lectura del sondeo, sin corregir:
  - MEDIO: la exclusión de sondeos simultáneos es solo en memoria. Con dos instancias no hay protección; la deduplicación evita señales duplicadas.
  - MEDIO: nada en la base impide que el mismo agente quede aprobado en dos organizaciones si la misma instalación Wazuh se registra con dos nombres o IP distintos.
  - BAJO: un error `FUENTE_NO_SONDEABLE` no entra en la espera creciente; una credencial revocada produce fallos con espera en vez de excluir la fuente.
- Agente 002 (consulta de solo lectura): «Brian» RECHAZADO y «BrianLaptop» APROBADO están en la **misma** organización y la misma fuente. No hay asociación con otra organización. Es el comportamiento previsto por `ux_agentes_wazuh_vigente`. No se modificó nada (H-01 sigue siendo decisión del usuario).

### 2.5 Base de datos y reconstrucción

- Catálogo de `Incidesec_test` contado el 2026-11-15: **47 tablas, 547 columnas, 115 FK, 144 índices, 29 triggers**.
- SQL de 47 tablas: revisión estática correcta (`BEGIN;`/`COMMIT;` reales, sin FK hacia tablas posteriores, funciones antes de sus triggers, sin extensiones). **Sigue sin ejecutarse** tras la corrección del `BEGIN`: requiere una base temporal y autorización.
- `backend/sql/reconstruccion/00_INSTRUCCIONES.md` reescrito con órdenes ejecutables: ensayo del esquema (ruta A) e instalación completa (ruta B, base `incidesec_staging`, la única base nueva que acepta el bootstrap). Corregido un dato falso: el bootstrap **no** marca cambio obligatorio de contraseña al primer administrador.
- SUPERADMIN: el bootstrap seguro existe y está apagado; no hay cuenta real. Riesgo documentado: si las variables de bootstrap quedan definidas y la cuenta no está activa, cada reinicio reabre la ventana de 60 minutos y reemplaza la contraseña pendiente.

### 2.6 Notificaciones: umbral y semántica de «leída»

- Niveles Wazuh de la organización del laboratorio (consulta de solo lectura, 891 señales): nivel 3: 239; 4: 67; 5: 221; 7: 360; 8: 4. Máximo 8. Con el umbral 10 la regla no produce ningún aviso.
- Avisos que produciría cada umbral sobre las señales pendientes (grupos regla + agente + hora, sin la ventana de 24 h): umbral 8: 2; 7: 4; 5: 16; 4: 19; 3: 40.
- El umbral ya es configurable sin tocar código (`INCIDESEC_NOTIFICACIONES_WAZUH_NIVEL`, 1 a 15) y cada aviso guarda la regla que lo generó. No se activó nada.
- «Leída» sobre `estado`/`enviada_at`: es correcto por usuario, porque cada fila tiene un solo destinatario. La condición es que toda consulta filtre el canal, y ahora lo hacen todas (campana: `IN_APP`; cola: `EMAIL`). No hace falta migración. `NotificacionesIT` no dejó avisos fuera de organizaciones `it-*` (comprobado por consulta).

### 2.7 IA y riesgos (sin cambios de código)

- `ia/`: 105 pruebas `pytest` aprobadas. El flujo de entrenamiento es reproducible (semilla, partición por grupos sin fuga, líneas base, test sellado, manifiesto con hashes).
- No existe modelo multiclase ni conjunto multiclase etiquetado: los 200 casos del piloto VCDB y las fichas A y B tienen 0 etiquetas. Solo hay dos modelos binarios exploratorios en estado BORRADOR. Las señales no se clasifican al ingerirse.
- Riesgos: el nivel sale de `matriz_riesgo_celdas`, nunca de Java. Los umbrales 1–4, 5–9, 10–16 y 17–25 coinciden en `R01`, `R02` y las pruebas, sin huecos ni solapes (8, 7, 7 y 3 celdas). `R01` y `R02` no están aplicados: la organización del laboratorio tiene 0 modelos.
- Preincidentes: **no implementado**. Diseño propuesto sin cambio de esquema en §6.

## 3. Pruebas de la sesión 2 (código final, `Incidesec_test`, 2026-11-15)

| Prueba | Resultado |
|---|---|
| `mvn -B -ntp test` | 368/368 |
| `mvn -B -ntp verify -Pintegracion` | 416/416, 0 fallos (Mailpit inactivo; `ChatIT` 41, `NotificacionesIT` 4, `FuentesIT` 7, `WazuhPullIT` 9, `EmpaquetadoIT` 3, baterías con Qwen real 1 + 1 + 3) |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO (HTTP 401 en 4 rutas, proceso vivo, sin `APPLICATION FAILED`) |
| Frontend `tsc -b`, `lint`, `vitest`, `build` | 0 errores; 324/324; build correcto |
| `ia/` `pytest` | 105 aprobadas |

**NO EJECUTADO:** prueba manual en navegador, E2E Playwright, Newman, envío real de correo, sondeo automático observado en ejecución, ejecución del SQL de 47 tablas, `MailpitRealIT`.

## 4. Decisiones pendientes del usuario

| Id | Decisión |
|---|---|
| H-01 | Agente 002 «BrianLaptop»: conservar o revocar |
| H-02 | Aprobar los umbrales de riesgo y autorizar `R01` y `R02` en `Incidesec_test` |
| H-04 | Crear el primer SUPERADMIN |
| H-05 | D-GW-02 (gateway SMTP); sin cambios de infraestructura en estas sesiones |
| H-06 | Columna `leida_at`: ya no es necesaria (§2.6); cerrar o mantener |
| H-07 | Taxonomía de categorías |
| D-NOT-02 | Umbral de avisos: 10 para producción; para ver avisos en el laboratorio, 7 u 8 |
| D-IA-45 | Redacción relajada solo en la salida del modelo |
| Nueva | Autorizar el ensayo del SQL en una base temporal (ruta A de `00_INSTRUCCIONES.md`) |
| Nueva | Exigir cambio de contraseña al primer administrador del bootstrap |
| Nueva | Preferencias de correo por usuario (requiere columna nueva) |
| Nueva | Autorizar una prueba de correo con Mailpit (captura local) |

## 5. Estado de Git y commits propuestos

Sin commits nuevos, sin push. Orden propuesto, que evita `git add -p` (cada commit incluye lo que necesitan los siguientes). No se compiló cada commit intermedio por separado.

1. `feat(frontend): refresco manual de vistas`: `shared/ui/Actualizar.tsx`, `features/incidents/`, `features/senales/`, `i18n/locales/es.ts` y `en.ts` completos.
2. `feat(wazuh): sondeo automatico por intervalo y planificador de tareas`: `Planificador.java`, `PlanificadorTest.java`, `SondeoWazuhProgramado.java`, `WazuhPullService.java`, `FuenteRepositorio.java`, `FuenteService.java`, `FuentesDtos.java`, `WazuhPullIT.java`, `FuentesIT.java`, `application.properties`, `application-test.properties`, `frontend/src/features/fuentes/`.
3. `feat(notificaciones): avisos internos y aviso urgente por correo`: `notificaciones/` (código y pruebas), `SmtpMfaMailer.java`, `frontend/src/features/notificaciones/`, `AppLayout.tsx`, `routes.tsx`.
4. `feat(ia): Nexo con contexto de pantalla`: `ia/` (`ChatService`, `Pantalla`, `Redactor`, `ChatRepositorio`, `ChatDtos`), `SenalService.java`, `ChatIT.java`, `ChatUnitariasTest.java`, `frontend/src/features/ia/`.
5. `fix(db): BEGIN del SQL de 47 tablas y procedimiento de reconstruccion`: `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`, `backend/sql/reconstruccion/`.
6. `docs: estado, decisiones, guias, informes y Postman`: `docs/`, `backend/postman/`, `CLAUDE.md`.

No añadir `.postman/`, `postman/` ni `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`. Sin revisar en estas sesiones: `backend/sql/limpieza_credenciales_salientes_it.sql`, `docs/pruebas/ETAPA3_CAPITULO_PRUEBAS_Y_GUIA_EVIDENCIAS.md` y `docs/pruebas/evidencias/`.

## 6. Próximas tareas

### 6.0 Punto de cierre de la sesión 2 (2026-11-15)

- La sesión se cerró por proximidad al límite de uso. **No hay ninguna tarea a medias**: el último hito (planificador, correo de avisos, cierre de Nexo, intervalo de Wazuh, reconstrucción y documentación) quedó implementado, probado y documentado.
- Estado de Git al cerrar: 70 entradas en `git status --short`, nada preparado (`staged`), ningún `stash`, `git diff --check` limpio, último commit `0414eb5`. **Todo el trabajo vive solo en el árbol de trabajo**: no ejecutar `git checkout --`, `git restore`, `git stash`, `git reset` ni `git clean`.
- No hay reanudación automática configurada. La continuación la inicia el usuario con la instrucción de §6.4.
- Decisiones registradas hoy en `DECISIONES_TECNICAS.md`: D-PLAN-01 (planificador), D-WZ-13 (3600 s al crear), D-NOT-04 (correo de avisos, pendiente de confirmación), D-NOT-05 («leída» sin migración, pendiente de confirmación), D-IA-48 (pantalla de notificaciones).
- Errores encontrados en la sesión y su estado:
  - Ninguna tarea `@Scheduled` corría fuera de `staging`: corregido (§2.1).
  - Cuatro defectos de la cola de correo detectados por la auditoría antes de cerrar (fila atascada, lote abortado por una fila, sin guarda de `incidesec_dev`, remitente de ejemplo): corregidos (§2.3).
  - Ninguna prueba falló en las corridas finales.
- Marcado POR VERIFICAR en la documentación: qué variables fija `iniciar.cmd lab -Correo` para el aviso por correo; la opción «Replace» al reimportar en Postman (`GUIA_POSTMAN_WINDOWS.md` §4.23); el texto de Nexo cuando no hay modelo.
- Discrepancias registradas sin corregir: `GUIA_ETIQUETADO.md` usa `DESCONOCIDA` y la taxonomía v2 usa `EVIDENCIA_INSUFICIENTE`; D-NOT-02 cita las líneas 161 a 165 de `application.properties` (hoy 161 a 174); comentario «V6 NO aplicada» en `PlataformaConfig`.

### 6.1 Tarea 1 — Commits del trabajo acumulado

- **Depende de:** aprobación del usuario. Nada técnico la bloquea.
- **Qué hacer:** los seis commits de §5, en ese orden, añadiendo archivos por nombre (sin `git add .`). Antes: `git status`, `git diff --check`, `git diff --staged`.
- **Criterios de aceptación:**
  - `git status --short` solo muestra lo excluido a propósito (`.postman/`, `postman/`, `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` y los tres elementos sin revisar de §5).
  - `mvn -B -ntp -f backend/pom.xml test` da 368/368 sobre el último commit.
  - Sin push. Hash y finalidad de cada commit informados al usuario.
- **No repetir:** la regresión de integración (416/416) ni las auditorías. Son del mismo código que se commitea.

### 6.2 Tarea 2 — Validación en navegador y sondeo automático real

- **Depende de:** el usuario (laboratorio con `backend\scripts\iniciar.cmd lab` y `pnpm dev`). Conviene hacerla después de la tarea 1.
- **Qué hacer:** los 12 escenarios de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5 y la campana. Observar en el registro del backend que `SondeoWazuhProgramado` se ejecuta (primera vez que corre de verdad).
- **Criterios de aceptación:**
  - Cada escenario tiene su «Resultado real» anotado (correcto o incorrecto) con captura, sin contraseñas.
  - El registro muestra al menos un sondeo automático de la fuente del laboratorio y `ultimoSondeoAt` cambia en `/integraciones/fuentes` sin pulsar «Consultar ahora».
  - Los fallos encontrados quedan anotados aquí como defectos, con el escenario que los reproduce.
- **Si el sondeo automático da problemas:** se apaga con `INCIDESEC_WAZUH_SONDEO_AUTOMATICO=false`, sin tocar código.

### 6.3 Tarea 3 — Preincidentes: confirmar o descartar señales (sin cambio de esquema)

- **Depende de:** aprobación del diseño por el usuario. No depende de la IA ni de la taxonomía.
- **Diseño propuesto (no implementado):** una persona confirma una señal pendiente o un grupo (misma regla y agente) y el servidor crea el incidente en estado NUEVO y asocia las señales en una transacción; descartar deja las señales DESCARTADAS con motivo. El grupo se calcula al consultar, no se guarda. El historial queda en auditoría y en `incidente_senal`. Nada se crea de forma automática.
- **Puntos de partida en el código:** `SenalService` (asociar y descartar ya existen), `IncidenteService` (creación), `SenalController`, `frontend/src/features/senales/`. Permisos: `SENALES_ASOCIAR`, `INCIDENTES_LEER`, `INCIDENTES_SEGUIMIENTO` y el de crear incidentes.
- **Criterios de aceptación:**
  - Un endpoint crea el incidente y asocia las señales en una sola transacción; si algo falla no queda ni incidente ni asociación.
  - Señal de otra organización: 404. Sin los permisos: 403. Señal ya asociada, descartada o borrada: 409 sin efectos.
  - Confirmar un grupo de N señales crea un solo incidente, no N.
  - Auditoría con quién confirmó o descartó y por qué.
  - Pruebas `*IT` de lo anterior, botón en el detalle de señal con textos en `es.ts` y `en.ts`, petición en Postman, guía actualizada.
  - Regresión completa, arranque real y frontend sin fallos.

### 6.4 Instrucción para continuar en una conversación nueva

```text
Continúa IncideSec desde el handoff. No reanudes conversaciones anteriores ni repitas auditorías.

1. Lee docs/estado/HANDOFF_FABLE_52_INCIDESEC.md completo (empieza por §6.0). Es la fuente de continuidad.
2. Ejecuta solo: git status --short, git log --oneline -1, git diff --check. Debe haber unas 70 entradas sin commit sobre 0414eb5. No reviertas, no hagas stash, reset ni clean: todo el trabajo está sin commit.
3. No ejecutes la suite completa ni subagentes hasta que yo lo pida: el código final ya está probado (unitarias 368/368, integración 416/416, arranque verificado, frontend 324/324).
4. Empieza por la tarea 6.1 (commits): muéstrame los comandos de los seis commits de §5 y espera mi aprobación antes de crear ninguno. Sin push.
5. Después sigue con 6.2 y 6.3 según lo que yo autorice.

Responde en español. Requieren mi autorización: commits, crear bases, ejecutar SQL que escriba, crear el SUPERADMIN, tocar agentes Wazuh reales, enviar correo real.
```

### 6.5 Después de las tres tareas

- Con autorización: ensayo del SQL en base temporal (ruta A de `backend/sql/reconstruccion/00_INSTRUCCIONES.md`); `R01` y `R02`; prueba de correo con Mailpit.
- Reimportar la colección Postman (311 peticiones).
- Clasificador multiclase: bloqueado por la taxonomía (H-07), el segundo evaluador y la anotación con kappa. Las herramientas ya existen.

## 7. Cómo ejecutar las pruebas desde una sesión de Claude Code

```powershell
. .\backend\scripts\entorno-pruebas.ps1 | Out-Null; $ErrorActionPreference = 'Continue'
mvn -B -ntp -f backend/pom.xml verify -Pintegracion "-Dit.test=ChatIT,NotificacionesIT" *> "$env:TEMP\it.log"
```

- El script deja `$ErrorActionPreference = 'Stop'`: sin volver a `Continue`, la salida de error de Maven aborta la orden.
- `-Pintegracion` no ejecuta las unitarias: van aparte con `mvn -B -ntp -f backend/pom.xml test`.
- La suite completa tarda unos 6 minutos. `psql` está en `D:\Program Files\bin\psql.exe` (no en el PATH).

## 8. Sesión 1 (2026-11-14), resumen

- **Nexo contextual.** La pantalla informada por la interfaz se consulta en toda pregunta organizacional. «¿En qué página estoy?» la responde el servidor sin modelo. Bandeja de señales con los filtros de la URL validados en servidor, detalle de señal, riesgo con factores y justificación. `Redactor.redactarSalida` solo para la salida del modelo (causa de los `[REDACTADO]` reproducida en prueba unitaria, no confirmada con datos reales). Cada campo de usuario o de fuente externa ocupa una sola línea del bloque de datos.
- **Notificaciones internas.** Paquete `notificaciones/`, 4 endpoints bajo `/api/notificaciones`, campana y página `/notificaciones`. Regla determinista `SENAL_RELEVANTE` apagada por defecto (`INCIDESEC_NOTIFICACIONES_SENALES=true`). Destinatarios con `SENALES_REVISAR` y `SENALES_LEER`. Guía: `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md`.
- **Wazuh y base de datos.** El sondeo excluye organizaciones suspendidas; `FuenteResponse` expone la última consulta. Corregido el `BEGIN;` del SQL de 47 tablas. Creado `backend/sql/reconstruccion/`.
- **Pruebas de entonces:** unitarias 367/367, integración 417/417 (con Mailpit activo), frontend 324/324, arranque verificado. Postman 299 → 310 peticiones.
- **Auditoría de entonces:** 0 CRÍTICO, 0 ALTO, 2 MEDIO, 8 BAJO. Siguen pendientes B8 (`IaService.recortar` corta por unidades UTF-16) y B9 (N+1 al listar fuentes Wazuh). B4 y B10 se cerraron en la sesión 2.
- **Decisiones adoptadas entonces, pendientes de confirmar:** D-IA-45, D-NOT-01, D-NOT-02 (`docs/estado/DECISIONES_TECNICAS.md`).
