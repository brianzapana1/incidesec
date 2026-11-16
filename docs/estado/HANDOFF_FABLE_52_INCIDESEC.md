# HANDOFF — sesiones Fable 5.2 (esfuerzo HIGH) — IncideSec

Documento único de relevo entre conversaciones. Última actualización: 2026-11-16 (sesión del gateway, §11). **§12 manda sobre §11 y §9 en retención y liberación (H-13), credenciales por función (H-14), permisos de correo, build aislado, reconstrucción de la BD, pruebas y siguiente paso (detalle en `ESTADO_ACTUAL.md` §0.S6). §11 manda sobre §9 en gateway, políticas de correo, pruebas y siguiente paso, salvo lo que supera §12. §9 manda sobre §5, §6.0, §6.1 y §6.4**, que quedan como historial. La sesión 1 (2026-11-14) queda resumida en §8.

Estados: IMPLEMENTADO (código en el repositorio), PROBADO (pruebas automáticas ejecutadas con cifras), VALIDADO (entorno real). **Nada de las dos sesiones está VALIDADO**: no hubo prueba manual en navegador. **Desde la sesión 3 todo el trabajo está en commits locales** (§9.1), en la rama `feat/gateway-smtp-control` desde la sesión del gateway (antes `main`), sin remoto y sin push.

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

## 5. Estado de Git y commits propuestos [HISTÓRICO: ejecutado en la sesión 3, ver §9.1]

Sin commits nuevos, sin push. Orden propuesto, que evita `git add -p` (cada commit incluye lo que necesitan los siguientes). No se compiló cada commit intermedio por separado.

1. `feat(frontend): refresco manual de vistas`: `shared/ui/Actualizar.tsx`, `features/incidents/`, `features/senales/`, `i18n/locales/es.ts` y `en.ts` completos.
2. `feat(wazuh): sondeo automatico por intervalo y planificador de tareas`: `Planificador.java`, `PlanificadorTest.java`, `SondeoWazuhProgramado.java`, `WazuhPullService.java`, `FuenteRepositorio.java`, `FuenteService.java`, `FuentesDtos.java`, `WazuhPullIT.java`, `FuentesIT.java`, `application.properties`, `application-test.properties`, `frontend/src/features/fuentes/`.
3. `feat(notificaciones): avisos internos y aviso urgente por correo`: `notificaciones/` (código y pruebas), `SmtpMfaMailer.java`, `frontend/src/features/notificaciones/`, `AppLayout.tsx`, `routes.tsx`.
4. `feat(ia): Nexo con contexto de pantalla`: `ia/` (`ChatService`, `Pantalla`, `Redactor`, `ChatRepositorio`, `ChatDtos`), `SenalService.java`, `ChatIT.java`, `ChatUnitariasTest.java`, `frontend/src/features/ia/`.
5. `fix(db): BEGIN del SQL de 47 tablas y procedimiento de reconstruccion`: `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`, `backend/sql/reconstruccion/`.
6. `docs: estado, decisiones, guias, informes y Postman`: `docs/`, `backend/postman/`, `CLAUDE.md`.

No añadir `.postman/`, `postman/` ni `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`. Sin revisar en estas sesiones: `backend/sql/limpieza_credenciales_salientes_it.sql`, `docs/pruebas/ETAPA3_CAPITULO_PRUEBAS_Y_GUIA_EVIDENCIAS.md` y `docs/pruebas/evidencias/`.

## 6. Próximas tareas

### 6.0 Punto de cierre de la sesión 2 (2026-11-15) [HISTÓRICO: el estado de Git vigente está en §9.1]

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

### 6.1 Tarea 1 — Commits del trabajo acumulado [HECHA en la sesión 3, §9.1]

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

### 6.4 Instrucción para continuar en una conversación nueva [HISTÓRICA: usar §9.8]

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

## 9. Sesión 3 (2026-11-15): Git permanente, preparación de producción y gateway SMTP

Manda sobre §5, §6.0, §6.1 y §6.4. Nada de esta sesión está VALIDADO en un entorno real: no hubo navegador, servidor, Docker, Postfix, Rspamd ni correo.

### 9.1 Git

- **Regla permanente (decisión del usuario):** cada hito terminado, revisado y probado se cierra con un commit local, sin pedir permiso para cada uno. Reglas: `docs/desarrollo/CONVENCIONES_GIT.md` y `.claude/rules/git-workflow.md` (referidas desde `CLAUDE.md`). Push, reescritura de historial y órdenes destructivas siguen exigiendo autorización.
- Estado al cerrar: rama `main`, **sin remoto**, sin push, árbol limpio salvo `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` (propuesta del 2026-11-09, sin seguimiento: decidir si se archiva, se versiona o se borra). `/.postman/` y `/postman/` de la raíz quedaron en `.gitignore`.
- Respaldo previo a los commits, fuera de OneDrive y del repositorio: `%LOCALAPPDATA%\IncideSec\respaldos\2026-11-15_pre-commits\` (`historial-0414eb5.bundle` verificado, `cambios-sobre-0414eb5.patch` con 45 archivos, `sin-seguimiento.tar.gz` con 131). No incluye archivos ignorados. Puede borrarse cuando exista un remoto o una copia del repositorio.
- Antes de confirmar el trabajo heredado se compiló cada estado intermedio (backend `test-compile`, frontend `tsc -b`) en una copia temporal: los cuatro commits de código compilan por separado.

| Commit | Finalidad |
|---|---|
| `ee3b3b8` | `feat(frontend)`: refresco manual de vistas de incidentes y señales |
| `d0e23c3` | `feat(wazuh)`: sondeo automático por intervalo y planificador de tareas |
| `1cb4e33` | `feat(notificaciones)`: avisos internos y aviso urgente por correo |
| `dc496b9` | `feat(ia)`: Nexo con contexto de pantalla, señales y avisos propios |
| `d9c5949` | `fix(db)`: `BEGIN` real del SQL de 47 tablas y procedimiento de reconstrucción |
| `00bf92a` | `chore(db)`: script preparado de limpieza de credenciales salientes de pruebas (no ejecutado) |
| `7ec6ad9` | `docs(pruebas)`: capítulo de pruebas de Etapa 3 y estructura de evidencias |
| `5dd4a71` | `docs(postman)`: colección de 311 peticiones |
| `2baaaa4` | `docs(arquitectura)`: alternativas de gateway SMTP y plan maestro |
| `c1cf506` | `docs`: estado, decisiones, guías e informes del 14 y 15 de noviembre |
| `8654c81` | `chore(git)`: convenciones permanentes de commits |
| `84e6d5d` | `fix(despliegue)`: staging con el esquema de 47 tablas y clave V7 por archivo |
| `1152f58` | `ci`: flujo de GitHub Actions (sin ejecutar) |
| `f0265f4` | `feat(gateway)`: adaptador de eventos de correo (opción A, parte 1) |
| `584e299` | `docs(integraciones)`: procedimiento del gateway SMTP de laboratorio en Azure |
| `7be0c33` | `chore(git)`: LF para `gateway/` |
| `52263ba` | `docs(despliegue)`: matriz GO/NO-GO y preparación de producción |
| `b2f90e8` | `fix(gateway)`: correcciones de la auditoría del adaptador |
| `d830ee4` | `fix(despliegue)`: correcciones de la auditoría del despliegue |

Los commits posteriores (este handoff y la documentación de estado) se ven con `git log --oneline 0414eb5..HEAD`.

### 9.2 Preparación para producción

- **Veredicto: NO-GO**, 6 bloqueantes: `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md` (25 áreas). Detalle de secretos, clave V7, PostgreSQL, alojamiento y operación: `docs/despliegue/PREPARACION_PRODUCCION.md` §4.
- Defectos corregidos en `deploy/staging/` (**ninguno ejecutado**: no hay Docker en el portátil ni servidor):
  - `preparar-bd.sh` creaba la base con el SQL de 41 tablas, anterior a V6 y V7. Ahora usa el de 47.
  - El rol `incidesec_app` no tenía `INSERT` en `permisos` y el alta de organizaciones de la plataforma lo necesita.
  - `.env.ejemplo` tenía un valor sin comillas que impedía a `bash` cargarlo: `preparar-bd.sh` y `respaldo.sh` abortaban.
  - El compose no pasaba la clave maestra V7 ni las variables de avisos, sondeo y URL pública. El SMTP va en `.env.smtp` opcional porque definir `SPRING_MAIL_HOST`, aunque sea vacío, crea el emisor de correo.
- `.github/workflows/ci.yml` y `.gitleaks.toml`: preparados, sin ejecutar (no hay remoto). Tres clases `*Test` citan rutas o herramientas de Windows y pueden requerir ajuste en Linux.
- Pendientes de despliegue anotados en la matriz: si `BOOTSTRAP_DB_USER` queda en `.env`, el backend corre como propietario; contraseñas en argumentos de `docker` y `psql`; `recifrarPendientes()` (rotación de la clave V7) sin endpoint; base de producción con otro nombre exige cambiar la guarda de `BootstrapRunner`.

### 9.3 Gateway SMTP (opción A)

- `gateway/adaptador/incidesec_adaptador.py` (Python, solo biblioteca estándar): parte 1 del adaptador. Informa a `POST /api/ingesta/correo` lo que el gateway ya hizo. Compatible con D-GW-01: no ejecuta órdenes ni decide. **PROBADO con 21 pruebas sintéticas; NO VALIDADO** con Postfix ni Rspamd reales.
- `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`: VM, NSG, Postfix, Rspamd, Dovecot de laboratorio, systemd, 10 pruebas y tabla laboratorio frente a MYPE/PYME. **PREPARADO, NO EJECUTADO.** Los puntos `[VERIFICAR]` dependen de la versión instalada.
- **[HISTÓRICO: resuelto el 2026-11-16, §11.2.]** **Límite abierto (ALTO, sin confirmar en laboratorio):** la propuesta de Rspamd y la acción efectiva de Postfix son dos eventos FILTRADO del mismo mensaje; si caen en el mismo segundo, IncideSec rechaza el segundo con `CONFLICTO_IDENTIDAD` y la retención o el rechazo efectivo no queda registrado. Opciones en `gateway/README.md`. Hay que decidirlo antes de validar la integración.
- Sin hacer, depende de D-GW-02: parte 2 del adaptador (tirar políticas y órdenes), API y pantalla de retenidos, permiso `CORREO_LIBERAR`.

### 9.4 Nexo, notificaciones, IA y preincidentes

Sin cambios de código en esta sesión.

- **Nexo:** los 12 escenarios de navegador de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5 siguen NO EJECUTADOS. `ChatIT` 41/41 en la regresión de hoy.
- **Notificaciones:** sin cambios. Pendientes que requieren decisión: umbral (D-NOT-02), avisos por asignación de incidente, por riesgo y por error de fuente, preferencias por usuario (el esquema no tiene dónde guardarlas) y prueba con Mailpit.
- **Clasificador IA:** bloqueado por lo mismo que en §2.7: no hay conjunto multiclase etiquetado ni taxonomía aprobada (H-07). No se entrenó nada ni se inventaron métricas.
- **Preincidentes: no implementado; falta una decisión.** El encargo de esta sesión pide creación *automática* de casos de investigación; el diseño de §6.3 es confirmación *humana*. Hechos del esquema que condicionan la versión automática:
  - `incidentes.creado_por` es obligatorio y referencia a `usuarios`: un caso creado por el sistema necesita una cuenta de sistema por organización (cuenta privilegiada nueva) o un cambio de esquema.
  - El `CHECK` de `incidentes.estado` no admite un estado de preincidente: el caso nacería como `NUEVO`.
  - La idempotencia sí cabe sin tocar el esquema: `codigo` es único por organización y puede derivarse de regla, agente y ventana.
  - Recomendación: implementar primero §6.3 (confirmación humana de una señal o de un grupo, una transacción, sin cambio de esquema); la creación automática se apoya después en el mismo servicio. Es la decisión **H-08**.

### 9.5 Pruebas de la sesión 3 (2026-11-15, sobre el código confirmado)

| Prueba | Resultado |
|---|---|
| `mvn -B -ntp test` | 368/368 |
| `mvn -B -ntp verify -Pintegracion` (`Incidesec_test`, Mailpit inactivo) | 416/416, 0 fallos |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO |
| Frontend `tsc -b`, `lint`, `vitest` | 0 errores; 324/324 |
| `gateway/adaptador`: `python -m unittest test_adaptador` | 21/21 |
| `bash -n deploy/staging/preparar-bd.sh`; carga de `.env.ejemplo` en `bash` | Correctos |

La regresión de integración y el arranque se ejecutaron sobre `584e299`; los commits posteriores no tocan `backend/` ni `frontend/`.

**NO EJECUTADO:** navegador, Playwright, Newman, `pnpm build` (sí en la sesión 2), `ia/` `pytest` (sin cambios en `ia/`), Docker Compose, validación del YAML con un analizador, CI, SQL de 47 tablas, correo real, `MailpitRealIT`, cualquier cosa en Azure, DNS o Cloudflare.

### 9.6 Auditoría de la sesión 3

`auditor-incidesec`, solo lectura, sobre el adaptador y `deploy/staging/`.

- Adaptador: 7 ALTO, 8 MEDIO, 2 BAJO. Corregidos en `b2f90e8` salvo: colisión de identidad (§9.3, abierto), receptor local sin autenticación, cola sin tope de tamaño ni depuración, y bloqueo entre instancias (se confía en systemd). Todos en `gateway/README.md`.
- Despliegue: 3 ALTO, 4 MEDIO, 2 BAJO. Corregidos en `d830ee4`: `INSERT` en `permisos`, comillas de `.env.ejemplo`, guarda de marcadores y `REVOKE DELETE` en tres tablas de plataforma. Sin corregir: backend como propietario si no se limpia `.env`, contraseñas de bootstrap visibles en la configuración del contenedor, contraseñas en argumentos, `GRANT` que no cubre tablas futuras, proxies de confianza amplios.
- Las correcciones no pasaron una segunda auditoría.

### 9.7 Decisiones pendientes nuevas

| Id | Decisión |
|---|---|
| H-08 | Preincidentes: confirmación humana (§6.3) o creación automática (exige cuenta de sistema o cambio de esquema) |
| H-09 | Remoto Git privado (hoy el único respaldo del historial es el `bundle`) |
| H-10 | `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`: archivar, versionar o borrar |
| H-11 | Servidor, dominio y nombre de la base de producción |
| H-12 | [RESUELTO el 2026-11-16 en `CorreoNormalizador` y `CorreoRepositorio`, D-GW-04; §11.2] Gateway: colisión de identidad |
| H-05 | D-GW-02 sigue pendiente; condiciona la liberación de retenidos |

Siguen abiertas las de §4.

### 9.8 Próximo paso

En orden; cada uno es independiente de los demás salvo donde se indica:

1. **Usuario, navegador:** `backend\scripts\iniciar.cmd lab` y `pnpm dev`; ejecutar el guion de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5 y observar el primer sondeo automático de Wazuh (§6.2).
2. **Usuario, Azure:** crear la VM del gateway con `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` §4 y §5 y ejecutar las pruebas 1 a 8 (sin abrir el puerto 25). Anotar resultados reales y los `[VERIFICAR]`.
3. **Claude, con H-08 decidida:** implementar §6.3 en una rama `feat/preincidentes`.
4. **[HISTÓRICO: H-12 resuelta el 2026-11-16; ver §11.6.]** **Claude, con H-12 decidida:** resolver la colisión de identidad del gateway.

Instrucción para una conversación nueva:

```text
Continúa IncideSec desde el handoff. No reanudes conversaciones anteriores ni repitas auditorías.

1. Lee docs/estado/HANDOFF_FABLE_52_INCIDESEC.md §9 (manda sobre §5 y §6.0, §6.1, §6.4) y .claude/rules/git-workflow.md.
2. Ejecuta: git status --short, git log --oneline -5, git diff --check. El árbol debe estar limpio salvo INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/.
3. No repitas la regresión: unitarias 368/368, integración 416/416, arranque verificado, frontend 324/324 y adaptador 21/21 son del código confirmado.
4. Sigue con §9.8 según lo que yo indique. Cada hito probado se cierra con un commit local (Conventional Commits). Sin push.

Responde en español. Requieren mi autorización: push, crear bases, SQL que escriba, SUPERADMIN, agentes Wazuh reales, correo real, Azure, DNS.
```

## 10. Guía técnica del código y reorganización de Markdown (2026-11-16, sesión documental)

- **Hecho (solo documentación; sin cambios de código, BD ni pruebas ejecutadas):** guía en `docs/guia_tecnica/` con índice `00_INDICE.md` (arquitectura, backend en `02_backend/01–06`, frontend, seguridad, base de datos, Wazuh, gateway SMTP A/B/C, IA clasificadora, Nexo, riesgos/incidentes/notificaciones, despliegue, inventario de Markdown y cobertura). Registro de discrepancias código↔documentos: `docs/guia_tecnica/13_COBERTURA_Y_ACTUALIZACION.md` §2.
- **Archivado:** 5 documentos de V4/V5 ya aplicados pasaron a `docs/md_desactualizados/arquitectura/` (índice en `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`); 4 documentos quedan «REQUIERE REVISIÓN» (ver `12_INVENTARIO_MARKDOWN.md`).
- **Confirmado en el código:** la colisión de identidad del gateway (H-12) sigue abierta; el clasificador multiclase no está entrenado; Nexo usa `qwen2.5:7b-instruct` por Ollama con RAG por SQL fijo y está apagado por defecto.
- **Mantenimiento:** al cerrar un módulo, actualizar solo el documento afectado de la guía (tabla en `13_COBERTURA_Y_ACTUALIZACION.md` §3). No sustituye `ESTADO_ACTUAL.md`.
- **No verificado en esta sesión:** ejecución de pruebas, BD y servicios reales; la guía cita las cifras registradas en documentos.

## 11. Sesión del gateway (2026-11-16): H-12, políticas de correo y validación manual en Azure

Rama local `feat/gateway-smtp-control` (sin push ni merge a `main`). Commits sobre `f25016e`: `7dadfd9`, `bf1e167` y `254659d`. Verificar con `git log --oneline f25016e..HEAD`. Este documento se commitea aparte; su hash no figura aquí.

### 11.1 Commits

| Commit | Finalidad |
|---|---|
| `7dadfd9` | `fix(gateway)`: H-12 resuelto en el servidor (D-GW-04). |
| `bf1e167` | `feat(correo)`: políticas de correo administradas desde IncideSec y tiradas por el gateway (D-GW-05). |
| `254659d` | `docs(smtp)`: guía de validación manual del gateway y preparación de Cloudflare. |

### 11.2 H-12, colisión de identidad (IMPLEMENTADO, PROBADO con datos sintéticos; NO VALIDADO)

- `CorreoNormalizador` añade `|P` a la identidad de un FILTRADO sin acción efectiva (la propuesta de Rspamd). La acción efectiva de Postfix conserva la identidad original.
- `CorreoRepositorio.accionesFiltrado` contrasta una ENTREGA solo con el último FILTRADO de la misma cola y destinatario, con ventana de 5 minutos, para que una cola reutilizada por Postfix no herede un rechazo antiguo.
- Dos acciones efectivas distintas con la misma identidad siguen dando `CONFLICTO_IDENTIDAD`.
- Pruebas: `CorreoNormalizadorTest`; `CorreoIngestaIT.laPropuestaDeRspamdYLaAccionEfectivaDelMismoSegundoSonDosEventosEnCualquierOrden` y `unaColaReutilizadaNoHeredaElRechazoDeUnMensajeAntiguo`.
- El adaptador no cambió. Falta probarlo con Postfix y Rspamd reales.

### 11.3 Políticas de correo desde IncideSec (D-GW-05; IMPLEMENTADO, PROBADO en backend y con adaptador sintético; Lua NO PROBADO; NO VALIDADO)

- Backend: `PoliticaCorreoValidador`, `PoliticaCorreoService`, `PoliticaCorreoRepositorio`, `PoliticaCorreoController` y `GatewayPoliticasController`. Endpoints en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.24.
- Sin cambio de esquema: `politicas_correo` y `despliegues_politica_correo` (V1).
- Adaptador: orden `politicas` con órdenes fijas (`rspamadm configtest` y `sudo -n systemctl reload rspamd`). Nada de la API se ejecuta.
- Frontend: `PoliticasCorreoDialog` en Integraciones > Fuentes.
- Auditoría (`auditor-incidesec`, solo lectura): 0 CRÍTICO, 5 ALTO, 8 MEDIO, 5 BAJO. Corregidos con prueba los ALTO-3, ALTO-4 y ALTO-5, junto con otros del listado en `ESTADO_ACTUAL.md` §0.S5. Abiertos: ALTO-1 (H-14), ALTO-2, MEDIO-6, MEDIO-7, MEDIO-13 y BAJO-17 (`gateway/README.md`).
- La parte de retenidos y liberación no entra en D-GW-05 (H-13).

### 11.4 Validación manual del gateway sin IncideSec (EVIDENCIA MANUAL REPORTADA POR EL ESTUDIANTE)

Azure, `vm-incidesec-smtp`, Ubuntu 24.04.5, Postfix 3.8.6, Rspamd 4.3.0, Postfix solo en loopback. Resultados aprobados por el estudiante:

| Prueba | Resultado |
|---|---|
| SMTP-01 | Recepción local, cola `25EF6405E0`. |
| SMTP-02 | Postfix y Rspamd por milter `127.0.0.1:11332`, 2.88/15 y 2.73/15, colas `4481140AE6` y `A850840AE6`. SPF, DKIM y DMARC no validados (localhost). |
| SMTP-03 | GTUBE: `554 5.7.1 Gtube pattern` por milter-reject, cola `805A540AE1`. |
| SMTP-04 | HOLD por `header_checks` temporal, cola `497B4405AE`; Rspamd `no action` 2.05/15. |
| SMTP-05 | Liberación individual con `postsuper -H 497B4405AE` y entrega. |

El adaptador NO estaba instalado en la VM. Esta evidencia valida el gateway sin IncideSec (parcialmente). La integración con IncideSec sigue NO VALIDADA. La guía `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` (GW-01 a GW-13) está PREPARADA y NO EJECUTADA.

### 11.5 Pruebas (2026-11-16)

Cifras del agente principal. Las de Maven están comprobadas en `backend/target/surefire-reports` y `failsafe-reports` (marcas 03:38 a 03:44).

| Prueba | Resultado |
|---|---|
| `mvn -B -ntp test` | 372/372. |
| `mvn -B -ntp verify -Pintegracion -Dspring-boot.repackage.skip=true` | 419 de 421. 2 fallos en `EmpaquetadoIT`, causados por el JAR en uso (§11.7). `CorreoIngestaIT` 12/12, `ColectorIngestaIT` 11/11, `VerificacionGatewayIT` 2/2, `PoliticasCorreoIT` 3/3. |
| `backend\scripts\probar-arranque.ps1` | NO EJECUTADO. |
| Frontend `tsc -b`, `lint`, `build` | Correctos. |
| Frontend `vitest` | 326/326. |
| Adaptador `python -m unittest test_adaptador` | **28/28**, repetido con `-v` sobre el código confirmado. Un fallo aislado de una ejecución anterior coincidió con una edición en curso de las pruebas. |

NO EJECUTADO: navegador, Newman, Postman `8r`, Lua, arranque real, adaptador instalado en la VM, GW-01 a GW-13, Cloudflare, DNS y MX.

### 11.6 Decisiones pendientes

| Id | Decisión |
|---|---|
| H-13 | [HISTÓRICO: APROBADA y RESUELTA el 2026-11-16, §12; D-GW-06] HOLD y liberación desde la interfaz. Requiere una tabla de órdenes del gateway, que es un cambio del Esquema Académico 1.0 (D-DB-53). Hasta entonces la liberación es manual (`postsuper -H`). |
| H-14 | [HISTÓRICO: APROBADA y RESUELTA el 2026-11-16, §12; D-GW-07] Credencial propia para confirmar políticas (ALTO-1). Hoy la clave del colector también confirma. |
| H-12 | RESUELTA (D-GW-04). |
| H-05 | D-GW-02 sigue pendiente en retenidos. En políticas, D-GW-05 la sustituye. |
| H-09 | Remoto Git privado; el único respaldo del historial es el `bundle`. Sin cambio. |

Además, sin decidir: merge de `feat/gateway-smtp-control` a `main` (`merge --no-ff` tras aprobación); permiso propio para publicar políticas (MEDIO-13).

### 11.7 Riesgo operativo

`backend/target/backend-0.0.1-SNAPSHOT.jar` se reconstruyó como JAR no ejecutable mientras dos backends locales (PID 32320 y 14900) lo tenían abierto. Antes de demostrar, detener esos procesos y reconstruir con `backend\scripts\iniciar.cmd lab` o `mvn -B -ntp -DskipTests package`, y después `backend\scripts\probar-arranque.ps1 -Puerto 18080`.

### 11.8 Siguiente paso [HISTÓRICO: ver §12.8]

1. Claude: repetir `python -m unittest -v test_adaptador` en `gateway/adaptador`, identificar el fallo y corregirlo o justificarlo.
2. Usuario: detener los backends locales, reconstruir el JAR y ejecutar `probar-arranque.ps1`.
3. Usuario: reimportar la colección Postman (317 peticiones en 30 carpetas) y ejecutar `8r` y `8q`.
4. Usuario: revisar la pantalla de políticas en el navegador.
5. Decidir H-13 y H-14 (H-13 exige autorización para un cambio de esquema).
6. Usuario: instalar el adaptador en la VM y ejecutar GW-01 a GW-13 de la guía de validación manual.

Instrucción para una conversación nueva [HISTÓRICA: usar la de §12.9]:

```text
Continúa IncideSec desde el handoff. Rama feat/gateway-smtp-control (local, sin push ni merge).

1. Lee docs/estado/HANDOFF_FABLE_52_INCIDESEC.md §11 (manda sobre §9) y docs/estado/PLAN_TRABAJO_PENDIENTE.md §0.S4.
2. Ejecuta: git status --short, git log --oneline -6, git diff --check. El árbol debe estar limpio salvo INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/.
3. El adaptador ya está en 28/28 (§11.5); no hace falta repetirlo salvo cambios.
4. Cada hito probado se cierra con un commit local (Conventional Commits). Sin push.

Responde en español. Requieren mi autorización: push, merge a main, crear bases, SQL que escriba (incluida la tabla de órdenes de H-13), SUPERADMIN, correo real, Azure, DNS.
```

## 12. Segunda parte de la sesión del 2026-11-16: H-13, H-14, permisos de correo, build aislado y reconstrucción de la BD

Detalle técnico y cifras completas: `docs/estado/ESTADO_ACTUAL.md` §0.S6. Esta sección es el relevo.

### 12.1 Commits (rama `feat/gateway-smtp-control`, solo local; sin push ni merge)

| Hash | Finalidad |
|---|---|
| `6c26355` | build(backend): build aislado (`-Dincidesec.build.dir`) y servidores desde una copia del JAR fuera de `target\` (D-BUILD-01) |
| `c883b06` | feat(correo): V8, retención y liberación (H-13), credenciales por función (H-14) y permisos propios (D-GW-06, D-GW-07, D-SEC-CORREO, D-DB-54) |
| `fc7e63f` | feat(frontend): `/correo/retenidos`, retención desde el detalle de señal y permisos de políticas separados |
| `e4a3e79` | test(db): reconstrucción desde una base vacía (`reconstruir-bd.ps1`, datos maestros, patrón de `BootstrapRunner`; D-DB-55) |
| `b4d23ed` | docs(db): guía de reconstrucción, Lua contrastado con la documentación de Rspamd, Postman 8r y 8s |

### 12.2 Decisiones aprobadas hoy por el usuario

- H-13: retención y liberación desde la interfaz (D-GW-06).
- H-14: credenciales técnicas del gateway separadas por función (D-GW-07).
- Permiso `CORREO_POLITICAS_PUBLICAR` separado de `FUENTES_GESTIONAR` (D-SEC-CORREO).
- Condición: reconstrucción completa y reproducible de la BD desde cero (D-DB-55).
- Cambio de esquema que las hace posibles: V8 (D-DB-54), que enmienda D-DB-53 (48 tablas en `Incidesec_test`).

### 12.3 Qué cambió para el relevo

- `Incidesec_test` tiene 48 tablas tras V8 (respaldo verificado previo). Flyway sigue APAGADO.
- Gateway: las órdenes de retención y liberación las toma el gateway por pull; cada fuente CORREO tiene hasta tres claves, una por función (INGESTA, POLITICAS, ORDENES).
- Build: los servidores deben arrancar desde la copia de ejecución `%LOCALAPPDATA%\IncideSec\ejecucion\`. Los backends PID 32320 y 14900 siguen desde `target\` y hay que reiniciarlos.
- Base: `reconstruir-bd.ps1` verificada en `incidesec_recon_kmazeurr` (borrada tras verificar). Frente a `Incidesec_test`: 26 líneas de catálogo, ninguna de lógica.

### 12.4 Pruebas reales (cifras del agente principal; no reejecutadas por el documentador)

`mvn test` 376/376. `verify -Pintegracion`: 424 de 425, con un fallo (recuento fijo 29 en `SeguridadPoliticaIT`, corregido a 34). Tras la corrección se repitió la corrida completa: **425/425** (build aislado). `OrdenesCorreoIT` 3/3; `PoliticasCorreoIT` 4/4. ARRANQUE VERIFICADO con el JAR del build aislado. Frontend: `tsc -b` y `lint` limpios, Vitest 331/331, build correcto. Adaptador 33/33. Envoltorio probado con `sh`. Reconstrucción VERIFICADA.

### 12.5 NO EJECUTADO

Lua y órdenes en Rspamd y Postfix reales (sin Lua ni Rspamd en el equipo; `quarantine` a HOLD sin verificar); cualquier prueba en la VM; navegador (`/correo/retenidos`, `PoliticasCorreoDialog`); Newman y Postman 8r y 8s; MFA por HTTP en la base de reconstrucción; corrida completa de integración tras la corrección.

### 12.6 Riesgos y decisiones pendientes

- MEDIO-6 (despliegue de política atascado sin cancelación), MEDIO-7 (`hashConfiguracion` es la huella deseada), BAJO-17 (confirmación de política sin credencial ni usuario en la auditoría) siguen abiertos.
- Órdenes APROBADAS sin expiración ni cancelación: decisión pendiente.
- ALTO-2 mitigado por la clave única por función; si basta para la auditoría: POR VERIFICAR.
- H-08, H-09 (remoto privado), H-10 (`INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`: inspeccionada, 3 archivos del 2026-11-09, NO incorporada ni modificada; sigue abierta), H-11.
- Merge a `main`: solo con aprobación (`merge --no-ff`). Flyway: requiere autorización y respaldo.

### 12.7 Discrepancias documentales y de Postman

- La descripción de `8r` en `backend/postman/IncideSec.postman_collection.json` cita `FUENTES_GESTIONAR` y la de `8s` no menciona `CORREO_RETENER`; la guía §4.24 ya está corregida, pero el JSON sigue desfasado (pendiente en el JSON).
- `gateway/README.md` decía 28 pruebas del adaptador; son 33 (28 + 5 de órdenes).
- `docs/academico/esquema_1_0/der/` no está regenerado a 48 tablas.
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` no se ha actualizado para H-13 y H-14 (POR VERIFICAR si el cierre de módulo lo exige).
- `docs/guia_tecnica/12_INVENTARIO_MARKDOWN.md` no lista aún `docs/arquitectura/GUIA_BASE_DATOS_RECONSTRUCCION.md`.
- `backend/scripts/reconstruir-bd.ps1` usa por defecto `PgBin = 'D:\Program Files\bin'` (ruta fija; parametrizable con `-PgBin`).

### 12.8 Siguiente paso

1. Usuario: detener los backends PID 32320 y 14900 y arrancar con `backend\scripts\iniciar.cmd lab`.
2. Claude: corrida completa de `mvn -B -ntp verify -Pintegracion` tras la corrección de `SeguridadPoliticaIT`.
3. Claude: corregir las descripciones de `8r` y `8s` en la colección JSON.
4. Usuario: reimportar la colección (323 peticiones en 31 carpetas) y ejecutar `8r` y `8s`.
5. Usuario: revisar en navegador `/correo/retenidos`, el detalle de señal y el diálogo de políticas.
6. Gateway: instalar el adaptador y el envoltorio en la VM; GW-01 a GW-13 y la prueba de `quarantine` a HOLD en Rspamd real.
7. Decidir MEDIO-6, BAJO-17 y la expiración de órdenes.
8. Merge a `main` solo con aprobación. Sin push.

### 12.9 Instrucción para una conversación nueva

```text
Continúa IncideSec desde el handoff. Rama feat/gateway-smtp-control (local, sin push ni merge).

1. Lee docs/estado/HANDOFF_FABLE_52_INCIDESEC.md §12 (manda sobre §11 y §9) y docs/estado/PLAN_TRABAJO_PENDIENTE.md §0.S5.
2. Ejecuta: git status --short, git log --oneline -8, git diff --check. El árbol debe estar limpio salvo INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/.
3. No repitas la suite completa solo para documentar. La corrida completa de integración tras la corrección de SeguridadPoliticaIT sigue pendiente (§12.8).
4. Cada hito probado se cierra con un commit local (Conventional Commits). Sin push ni merge.

Responde en español. Requieren mi autorización: push, merge a main, crear bases, SQL que escriba, SUPERADMIN, correo real, Azure, DNS, Flyway.
```
