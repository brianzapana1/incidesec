# Informe del hito 2026-11-14: Nexo contextual y notificaciones internas

Fecha: 2026-11-14 · Base de pruebas: `Incidesec_test` · Código: cambios **sin commit** sobre `0414eb5` · Estado: **PROBADO de forma automatizada; NO VALIDADO** (sin prueba manual en navegador ni evaluación humana).

Ámbito: Nexo (contexto de pantalla, ubicación, señales, riesgo), notificaciones internas (`notificaciones/`, campana y página), sondeo Wazuh (exclusión de organizaciones suspendidas) y documentación.

Guías relacionadas: `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md`, `docs/notificaciones/IMPLEMENTACION_Y_PRUEBAS.md`.

## 1. Resultados de pruebas

| Comando o prueba | Resultado | Cifras y alcance |
|---|---|---|
| `mvn -B -ntp test` (código final) | APROBADA | 367/367 (unitarias, sin PostgreSQL) |
| `mvn -B -ntp verify -Pintegracion` (código final, corrida completa) | APROBADA | **417/417**, 0 omitidas |
| — `EmpaquetadoIT` | APROBADA | 3/3 |
| — `ChatIT` | APROBADA | 39/39 (7 nuevas) |
| — `NotificacionesIT` | APROBADA | 3/3 (nueva) |
| — `WazuhPullIT` | APROBADA | 9/9 |
| — `SenalesIT` | APROBADA | 14/14 |
| — `ChatCalidadRealIT` | APROBADA | 1/1 (con modelo real) |
| — `ChatEnVivoRealIT` | APROBADA | 1/1 (con modelo real) |
| — `ChatOllamaRealIT` | APROBADA | 3/3 con Qwen real en Ollama |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO | HTTP 401 en 4 rutas; proceso vivo; sin `APPLICATION FAILED`; proceso detenido |
| Frontend `pnpm exec tsc -b`, `pnpm lint`, `pnpm test` (Vitest), `pnpm build` | APROBADA | 0 errores de tipos y de lint; Vitest 324/324 (24 archivos); build correcto |

**Nota de trazabilidad.** La primera corrida completa de integración dio **416/417**. Falló `ChatCalidadRealIT` (caso D2): con una organización sin incidentes ni señales, preguntar por una alerta dejaba de producir la frase de ausencia del servidor, porque el resumen de señales vacío contaba como dato. Se corrigió en `ChatService` (un resumen de señales vacío no cuenta como dato) y se añadió el caso a `ChatIT`. La corrida final, la de la tabla, dio 417/417.

**Trazabilidad posterior (destinatarios de avisos).** Tras la corrida completa de 417/417 y las unitarias de 367/367, se cambió una sentencia SQL (`generarSenalesRelevantes`: el destinatario debe tener `SENALES_REVISAR` y `SENALES_LEER`) y su prueba. Después se repitieron `NotificacionesIT` 3/3 y `ChatIT` 39/39 (BUILD SUCCESS), y `backend\scripts\probar-arranque.ps1 -Puerto 18080` sobre el JAR final: ARRANQUE VERIFICADO. **La corrida completa de integración y las unitarias no se repitieron tras ese cambio.** Pendiente sin prueba: avisos reales dentro del contexto de Nexo (solo se comprueba el contador 0) y revocación de permisos con notificaciones o señal en pantalla.

## 2. Auditoría (`auditor-incidesec`, 2026-11-14, solo lectura)

Resultado: **0 CRÍTICO, 0 ALTO, 2 MEDIO, 8 BAJO.** Sin hallazgos de aislamiento entre organizaciones ni de autorización.

| ID | Hallazgo | Estado |
|---|---|---|
| M1 | Un título con salto de línea podía fabricar una línea del bloque DATOS con un código real (`ChatService.u`) | Corregido |
| M2 | Avisos obsoletos tras revisar o descartar la señal | Corregido (lista blanca por `estado` de la señal) |
| B3 | El filtro por permiso fallaba abierto | Corregido (lista blanca) |
| B4 | La semántica `PENDIENTE`/`ENVIADA` comparte `ix_notificaciones_cola`; un futuro despachador debe filtrar el canal | Pendiente |
| B5 | Comprobación del enlace interno en el frontend | Corregido |
| B6 | Nombre de la organización sin redactar | Corregido |
| B7 | La línea `CONSULTADO` decía «evidencias consultadas» en general | Corregido |
| B8 | `IaService.recortar` corta por unidades UTF-16 (preexistente) | Pendiente |
| B9 | N+1 al listar fuentes Wazuh (documentado como atajo) | Pendiente |
| B10 | Falta prueba de revocación de permisos con notificaciones y señal en pantalla (parte) | Parcial |

Observación fuera de alcance: con Bearer habilitado (solo laboratorio), la cabecera `X-Incidesec-Token-Mode: body` desactiva Origin y CSRF en `SesionCookieFilter`. Conviene revisar la CORS del laboratorio.

**Hallazgo posterior a la auditoría (corregido en código).** La regla notificaba a usuarios con solo `SENALES_REVISAR`, que no podían ver esos avisos (la lista blanca exige `SENALES_LEER`). Ahora `NotificacionRepositorio.generarSenalesRelevantes` exige ambos permisos (subconsulta `count(DISTINCT p.codigo) ... = 2`), de modo que no nace una fila que su destinatario no podría ver. `NotificacionesIT` lo comprueba: el usuario con solo `SENALES_REVISAR` tiene 0 filas; una fila con un permiso que el usuario no tiene (`AUDITORIA_LEER`) o sin la clave `permiso` no se le muestra.

## 3. Trazabilidad de la regla de notificaciones

- Regla `SENAL_RELEVANTE`: determinista, sin IA; umbral `wazuh-nivel-minimo=10` (**propuesta sin aprobar**); ventana de 24 h; agrupación por regla, agente y hora; idempotente por `idempotencia_clave`; auditoría `NOTIFICACIONES_GENERADAS` por organización.
- Apagada por defecto: `incidesec.notificaciones.senales-relevantes=${INCIDESEC_NOTIFICACIONES_SENALES:false}`. La prueba `NotificacionesIT` usa nivel mínimo 15 (fijado con `@TestPropertySource`) para que la sentencia, que abarca todas las organizaciones de la base, solo alcance sus datos de prueba.

## 4. Defectos conocidos no corregidos del sondeo Wazuh

- Sin exclusión entre instancias: la bandera de sondeo está en memoria.
- Las asignaciones de instalación compartida solo se leen de `INCIDESEC_WAZUH_ASIGNACIONES`; el lanzador no la guarda.
- `AgentesPage` pide el id del agente a mano.
- Corregido en este hito: `FuenteRepositorio.wazuhProgramables` ya no incluye organizaciones suspendidas o borradas (antes seguía consultando su Wazuh). Prueba: `WazuhPullIT.sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos` suspende la organización y afirma que no se sondea.

## 5. Postman

- `backend/postman/IncideSec.postman_collection.json`: carpeta nueva `8q. Notificaciones internas` (9 peticiones), 2 peticiones nuevas en `8l` (chat con `pagina.filtros`; ubicación respondida por el servidor) y variable `notificacionId`.
- Cambio solo de texto: 462 líneas añadidas, 0 eliminadas (`git diff --stat`).
- **Recuento verificado.** **310 peticiones en 29 carpetas** (HEAD: 299 en 28). Método: `node` con `JSON.parse`, recorriendo `item` recursivamente: 310 hojas, las 310 con `request`. Un recuento de texto del marcador `"request": {` da menos (235 hoy, 224 en HEAD) porque parte de la colección está en formato compacto y ese método las omite; no es válido para citar cifras.
- **NO EJECUTADA** con Newman ni con Postman. Una colección importada antes no contiene estas peticiones: hay que reimportarla.

## 6. Sondeo Wazuh (cambio de hoy)

- `FuenteRepositorio.wazuhProgramables`: excluye organizaciones inactivas o borradas.
- `FuenteService` y `FuentesDtos.FuenteResponse`: `ultimoSondeoAt` y `ultimoSondeoOk`; la interfaz muestra «Última consulta».
- El sondeo automático (`SondeoWazuhProgramado`) pertenece a otro hito sin commit y no se documenta aquí más allá de esta exclusión.

## 7. SQL del Esquema Académico 1.0

- `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`: el `BEGIN;` estaba pegado al comentario de cabecera y el script corría sin transacción. Corregido.
- **No se volvió a ejecutar** (requiere base temporal y autorización).
- Nuevo SHA-256 del contenido con finales LF: `21c7f7f30454ef1032c3cfbc1d9e0d219e1960b4d26f9854f29c863ea7012ca4`. **No reverificado** por el documentador. El anterior (`9b1c89d2…5c25`) queda registrado en `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`.

## 8. No ejecutado

- Prueba manual en navegador (guion en `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5).
- E2E Playwright.
- Newman y Postman sobre la colección actualizada.
- Evaluación humana de las respuestas de Nexo.
- Consulta de que `NotificacionesIT` no dejó filas fuera de organizaciones `it-*` (`psql` no está en el PATH).
- Piloto Wazuh real en Azure (sigue como siguiente paso de `docs/estado/ESTADO_ACTUAL.md` §0.BD).
- Reverificación del SQL de 47 tablas en base temporal.

## 9. Lo que NO debe afirmarse

- Que Nexo es validado o que sus respuestas son correctas.
- Que las notificaciones se entregan por correo.
- Que el umbral 10 está aprobado.
- Que el SQL corregido de 47 tablas está reverificado.
- Que hay commit de este hito.
