# Informe de la sesión 2 (2026-11-15): planificador, aviso por correo y Nexo con avisos

Fecha: 2026-11-15 · Base de pruebas: `Incidesec_test` · Código: cambios **sin commit** sobre `0414eb5` · Estado: **PROBADO de forma automatizada; NO VALIDADO** (sin prueba manual en navegador, sin envío real de correo, sin observar las tareas programadas en ejecución real).

Continúa el hito del 2026-11-14 (`docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md`). Cifras y decisiones vigentes: `docs/estado/ESTADO_ACTUAL.md` §0.S2 y `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md`.

Ámbito: planificador de tareas programadas (`Planificador.java`), aviso urgente por correo (`notificaciones/servicio/CorreoAvisos.java` y cola sobre `notificaciones`), Nexo con la pantalla `NOTIFICACIONES`, creación de fuentes PULL con intervalo por defecto, colección Postman y documentación.

## 1. Resultados de pruebas

| Comando o prueba | Resultado | Cifras y alcance |
|---|---|---|
| Línea base antes de cambiar código (2026-11-15) | medida | integración 413/413; unitarias 367/367; frontend 324/324 |
| `mvn -B -ntp test` (código final) | APROBADA | **368/368** (incluye `PlanificadorTest`, 1 prueba nueva) |
| `mvn -B -ntp verify -Pintegracion` (código final, corrida completa) | APROBADA | **416/416**, 0 fallos, BUILD SUCCESS, 04:58 min; Mailpit inactivo |
| — `ChatIT` | APROBADA | 41/41 (2 nuevas) |
| — `NotificacionesIT` | APROBADA | 4/4 (1 nueva: aviso por correo) |
| — `FuentesIT` | APROBADA | 7/7 (incluye `creaInactivaNoDevuelveSecretoYAudita`) |
| — `WazuhPullIT` | APROBADA | 9/9 |
| — `EmpaquetadoIT` | APROBADA | 3/3 |
| — `RiesgosIT` | APROBADA | 19/19 |
| — `SenalesIT` | APROBADA | 14/14 |
| — `AgentesIT` | APROBADA | 6/6 |
| — `ChatCalidadRealIT` / `ChatEnVivoRealIT` | APROBADA | 1/1 y 1/1 con Qwen real |
| — `ChatOllamaRealIT` | APROBADA | 3/3 con Qwen real en Ollama |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO | HTTP 401 en `/api/auth/me`, `/api/organizacion/configuracion`, `/api/riesgos/modelo` y `/api/admin/usuarios`; proceso vivo; `Started BackendApplication`; sin `APPLICATION FAILED`; proceso detenido |
| Frontend `pnpm exec tsc -b`, `pnpm lint`, `pnpm build` | APROBADA | código de salida 0 |
| Frontend `pnpm test` (Vitest) | APROBADA | 324/324 (24 archivos) |
| `ia/` `pytest` | APROBADA | 105 aprobadas |

**Nota de trazabilidad (413, 416 y 417).**
- La cifra de 417 del 2026-11-14 incluía las 4 pruebas de `MailpitRealIT`, que solo corren con Mailpit activo. Sin Mailpit la clase informa 0 pruebas (no «omitidas»).
- `PlataformaBdTemporalIT` (6) y `PrecongelacionBdTemporalIT` (2) informan 0 sin su base temporal.
- Por eso la línea base de hoy es 413 = 417 − 4.
- La corrida final es 416 = 413 + 2 (`ChatIT`) + 1 (`NotificacionesIT`).

## 2. Cambios de la sesión

### 2.1 Planificador de tareas (IMPLEMENTADO, PROBADO)

- Defecto: `@EnableScheduling` solo estaba en `LimpiezaSesionesJob`, apagado por defecto. Fuera del perfil `staging` ninguna tarea `@Scheduled` se ejecutaba: ni el sondeo automático de Wazuh ni la regla de notificaciones ni el correo de avisos.
- Las pruebas no lo detectaban, porque llaman a los métodos de las tareas directamente.
- Corrección: `backend/src/main/java/com/incidesec/backend/Planificador.java`, activado por `incidesec.planificador.habilitado` (por defecto `true` en `application.properties`; `false` en `application-test.properties`). Prueba: `backend/src/test/java/com/incidesec/backend/PlanificadorTest.java` (`elPlanificadorEstaEncendidoPorDefectoYSeApagaSoloDeFormaExplicita`).
- Consecuencia operativa: en el próximo `lab` con `INCIDESEC_WAZUH_PULL_HABILITADO=true`, el sondeo automático correrá de verdad. **No observado en ejecución real**: la prueba de arranque usa el perfil `test`, que lo apaga.

### 2.2 Nexo: pantalla de notificaciones y avisos propios (IMPLEMENTADO, PROBADO)

- Pantalla `NOTIFICACIONES` en `ia/servicio/Pantalla.java`, `ChatService.java`, `frontend/src/features/ia/hooks/usePaginaActual.ts` y `frontend/src/features/ia/api/chatApi.ts`. En esa pantalla los avisos propios se consultan aunque la pregunta no los nombre.
- Pruebas nuevas en `ChatIT`:
  - `losPendientesPonenPrimeroLosAsignadosOmitenLosFinalesYElDetalleTraeSoloLasAccionesRecientes`: incidentes pendientes, acciones recientes y contexto obsoleto (incidente eliminado).
  - `losAvisosPropiosLleganANexoYRevocarSenalesLosRetiraJuntoConLaSenalEnPantalla`: avisos reales dentro de Nexo, pantalla de notificaciones y revocación de `SENALES_LEER` con señal y avisos en pantalla. Cierra B10 de la auditoría del 2026-11-14.
- Los casos de texto del encargo de Nexo tienen prueba automática. Los escenarios de navegador siguen **NO EJECUTADOS** (guion en `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5).

### 2.3 Aviso urgente por correo (IMPLEMENTADO, PROBADO con doble de SMTP; APAGADO por defecto; NO VALIDADO)

- Código: `backend/src/main/java/com/incidesec/backend/notificaciones/servicio/CorreoAvisos.java` (nuevo); consultas nuevas en `notificaciones/repositorio/NotificacionRepositorio.java` (`encolarCorreos`, `tomarCorreos`, `destinatario`, `cerrarCorreo`, `prohibirBaseDeDesarrollo`); `GeneradorNotificaciones.java`; `seguridad/mfa/SmtpMfaMailer.java` (`reservado` y `clasificar` pasan a `public`).
- Sin cambio de esquema: las filas `canal = 'EMAIL'` de la tabla `notificaciones` son la cola de salida.
- Una fila EMAIL por cada aviso interno `SENAL_RELEVANTE` sin leer cuya prioridad esté en `incidesec.notificaciones.correo-prioridades` (por defecto `CRITICA`). Idempotente.
- Reintentos con espera doble (tope 60 min) hasta `max_intentos` (5). Dos instancias no toman la misma fila (`FOR UPDATE SKIP LOCKED`). Entrega «al menos una vez».
- Al enviar se vuelve a comprobar: usuario y organización activos, `SENALES_LEER` y `SENALES_REVISAR` vigentes, señal aún `PENDIENTE`. Si no, la fila queda `CANCELADA`.
- El mensaje no lleva título, equipo ni contenido de la alerta. Lleva la prioridad y un enlace a `/senales/{id}` (exige iniciar sesión), si `incidesec.plataforma.url-publica` está configurada. Texto en español o inglés según el idioma de la organización.
- No envía a dominios reservados (`.example`, `.test`) salvo captura local (Mailpit). No arranca sin SMTP, con remitente de ejemplo, con URL pública mal formada, ni contra `incidesec_dev`.
- Prueba: `NotificacionesIT.elCorreoUrgenteSeEncolaUnaVezReintentaRevalidaAlEnviarYNoLlevaContenidoDeLaAlerta`, con doble del SMTP.
- **No se envió ningún correo real.**
- Límites: sin preferencias por usuario (el esquema no tiene dónde guardarlas); `ix_notificaciones_cola` no incluye `canal` (BAJO pendiente).
- Verificación de datos: la consulta por SQL de que `NotificacionesIT` no dejó avisos fuera de organizaciones `it-*` se hizo en la sesión (ver HANDOFF §2.6); no es una prueba automatizada.

### 2.4 Wazuh: intervalo por defecto (IMPLEMENTADO, PROBADO)

- Una fuente PULL creada sin `intervaloSegundos` nace con 3600 s (`FuenteService.crear`; antes 400 `FUENTE_INVALIDA`). Al actualizar no se aplica. Las fuentes PUSH no tienen intervalo.
- Prueba: `FuentesIT.creaInactivaNoDevuelveSecretoYAudita`.
- La fuente del laboratorio sigue con 300 s; no se modificó.

### 2.5 Postman (IMPLEMENTADO; NO EJECUTADA)

- Una petición nueva en la carpeta de fuentes: `Crear WAZUH en modo PULL sin intervalo (201, nace con 3600 s)`. Comprueba 201 y `intervaloSegundos = 3600`.
- Recuento verificado con `node` (`JSON.parse`, recorrido recursivo de `item`): **311 peticiones en 29 carpetas** (antes 310 en 29). Las 311 hojas tienen `request`. `git diff --stat`: 463 inserciones, 0 eliminaciones.
- Una colección importada antes **no contiene** esta petición ni la carpeta `8q`: hay que reimportarla (Postman no se sincroniza sola).

### 2.6 Correcciones documentales de la sesión

- `backend/sql/reconstruccion/00_INSTRUCCIONES.md` reescrito por el agente principal. Dato corregido: el bootstrap **no** marca cambio obligatorio de contraseña al primer administrador.
- Discrepancia NO corregida: `docs/ia/GUIA_ETIQUETADO.md` usa `DESCONOCIDA` (taxonomía v1), mientras `docs/ia/TAXONOMIA_RECOMENDADA_V2.md` usa `EVIDENCIA_INSUFICIENTE`. Se registra aquí y en `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.S2. No se altera la taxonomía sin decisión.

## 3. Auditorías (`auditor-incidesec`, solo lectura, 2026-11-15)

### 3.1 Correo y planificador

| ID | Hallazgo | Severidad | Estado |
|---|---|---|---|
| P1 | Ninguna tarea `@Scheduled` corría fuera de `staging` | CRÍTICO | Corregido (`Planificador.java`) |
| C1 | Una fila atascada en `PROCESANDO` en su último intento | ALTO | Corregido (`tomarCorreos` la cierra como `FALLIDA`, `SIN_CIERRE`) |
| C2 | Un fallo en una fila abortaba el lote | ALTO | Corregido (`despachar` aísla cada fila) |
| C3 | Sin guarda contra `incidesec_dev` | MEDIO | Corregido (`prohibirBaseDeDesarrollo`, también en `GeneradorNotificaciones`) |
| C4 | Remitente de ejemplo sin validar contra un SMTP real | MEDIO | Corregido (`CorreoAvisos`) |
| C5 | Revalidación sin `SENALES_REVISAR` | BAJO | Corregido |
| C6 | `cerrarCorreo` sin comprobar `tomada_por` | BAJO | Corregido |
| C7 | `ix_notificaciones_cola` no incluye `canal` | BAJO | Pendiente (rendimiento; sin cambio de esquema) |

### 3.2 Wazuh, agentes, SQL y SUPERADMIN (hallazgos sin corregir)

| ID | Hallazgo | Severidad | Estado |
|---|---|---|---|
| W1 | Exclusión de sondeos simultáneos solo en memoria; con dos instancias no hay protección (la deduplicación evita señales duplicadas) | MEDIO | Pendiente |
| W2 | Nada en la base impide que un mismo agente quede aprobado en dos organizaciones si la instalación se registra con dos nombres o IP | MEDIO | Pendiente; decisión H-01 |
| W3 | `FUENTE_NO_SONDEABLE` no entra en la espera creciente; una credencial revocada produce fallos con espera | BAJO | Pendiente |
| S1 | El bootstrap de organización no marca cambio obligatorio de contraseña (`BootstrapService`) | MEDIO | Pendiente; decisión nueva |
| S2 | Reinicio con variables de bootstrap de SUPERADMIN aún definidas reabre la ventana de 60 min y reemplaza la contraseña pendiente | MEDIO | Pendiente |
| S3 | Comentario desfasado en `PlataformaConfig` («V6 NO aplicada») | INFO | Pendiente |

No convertir estos resultados en una afirmación de seguridad absoluta. La auditoría es de lectura y no cubre todo el código.

## 4. Lo NO ejecutado

- Prueba manual en navegador (Nexo, campana, página `/notificaciones`).
- E2E Playwright.
- Newman y Postman sobre la colección actualizada (311 peticiones).
- Envío real de correo. La prueba usa un doble del SMTP.
- `MailpitRealIT` (requiere Mailpit activo).
- Observación en ejecución real del sondeo automático y de la regla (`@Scheduled`).
- Ejecución del SQL de 47 tablas (`docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`). Requiere base temporal y autorización. Su SHA-256 no está reverificado.

## 5. Lo que NO debe afirmarse

- Que el correo de avisos está validado o que se entrega a un buzón real.
- Que el planificador se ha visto funcionar en el laboratorio.
- Que Nexo responde con calidad, ni que los escenarios de navegador están ejecutados.
- Que el umbral 10 de `wazuh-nivel-minimo` está aprobado (propuesta, D-NOT-02).
- Que el SQL de 47 tablas corregido está reverificado.
- Que hay commit de este trabajo. Todo está sin commit; el commit lo decide el usuario.
- Que la colección Postman ha sido ejecutada.

## 6. Referencias

- Estado: `docs/estado/ESTADO_ACTUAL.md` §0.S2.
- Relevo: `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md`.
- Decisiones: `docs/estado/DECISIONES_TECNICAS.md` (D-PLAN-01, D-WZ-13, D-NOT-04, D-NOT-05, D-IA-48).
- Guía del módulo: `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md`.
- Guion de Nexo: `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5.
- Informe anterior: `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md`.
