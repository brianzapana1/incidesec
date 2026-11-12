# Informe del hito 2026-11-12: reparación del chat, MFA real, alta de organizaciones, Wazuh PULL y preparación de producción

- **Fecha:** 2026-11-12.
- **Commits locales (sin push):** `ccc44ef`, `64c343a`, `0d75a7e`, `1430836`. Base previa: `288368e`. El hash de la documentación del hito se ve en `git log` (este informe no lo registra).
- **Alcance de este documento:** registra cifras comunicadas por el agente principal y los resultados de los agentes del hito. El documentador **no reejecutó ninguna prueba** ni modificó código. Donde una cifra no tiene ejecución citada, se dice.
- **Estados:** DISEÑADO, IMPLEMENTADO, PROBADO (ejecución automatizada citada) y VALIDADO (además, criterio académico o entorno real). Ninguna parte de este hito está VALIDADA.

## 1. Resumen por área

| Área | Commit | D | I | P | V |
|---|---|---|---|---|---|
| Chat: error «destroy is not a function» | `ccc44ef` | Sí | Sí | Sí | No |
| SUPERADMIN y alta de organizaciones por invitación (V6 PROPUESTA) | `64c343a` | Sí | Sí, detrás de `incidesec.plataforma.habilitada=false` | Sí, solo en base temporal y unitarias | No |
| Guías TOTP con teléfono y SMTP real por proveedor | `0d75a7e` | Sí | Sí (documental) | Parcial (ver §3) | No |
| Cliente PULL de Wazuh a pedido, apagado | `1430836` | Sí | Sí | Sí, contra simulador propio | No |
| Preparación de producción (`docs/despliegue/PREPARACION_PRODUCCION.md`) | Sin commit | Sí | No (nada publicado) | No | No |

## 2. Cambios por área

### 2.1 Chat (`ccc44ef`)
- `frontend/src/features/ia/components/HiloChat.tsx`: el efecto devolvía el resultado de `scrollIntoView`. Chrome puede devolver una Promise, y React la trataba como función de limpieza («destroy is not a function»). Corrección: cuerpo de bloque.
- `frontend/src/features/ia/components/AsistenteFlotante.tsx`: la tecla Escape pasa al contenedor del panel.
- Prueba de regresión en `frontend/src/features/ia/chat.test.tsx` («regresion: scrollIntoView...»): falla sin la corrección.
- Nuevo `frontend/e2e/asistente.spec.ts` (Chromium real contra `iniciar.cmd lab`).

### 2.2 SUPERADMIN y alta de organizaciones (`64c343a`)
- Backend: `backend/src/main/java/com/incidesec/backend/plataforma/` (`PlataformaConfig`, `repositorio/PlataformaRepositorio`, `servicio/{PlataformaService, InvitacionService, EnvioInvitacion, Tokens}`, `web/{PlataformaController, PlataformaSesionFilter}`).
- Frontend: `frontend/src/features/plataforma` (`pages/ActivarPage.tsx`, `pages/PlataformaPage.tsx`, `plataformaApi.ts`); rutas públicas `/activar` y `/plataforma` en `frontend/src/app/routes.tsx`; `frontend/src/shared/api/http.ts` acepta cabeceras opcionales.
- Bandera `incidesec.plataforma.habilitada=false` por defecto. Con la bandera apagada, las rutas responden 404 (`AuthIT`).
- Token de invitación en el fragmento `#t=`; se guarda solo su SHA-256; consumo de un solo uso con un `UPDATE` condicionado a `estado = 'PENDIENTE'`.
- `Referrer-Policy: no-referrer` en `backend/src/main/java/com/incidesec/backend/seguridad/config/SecurityConfig.java`.
- **V6 PROPUESTA** (`backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql`, 46 tablas, incluye `invitaciones_admin` y bloqueo advisory en el trigger del último SUPERADMIN) con rollback `backend/sql/propuestas/V6__plataforma_superadmin_ROLLBACK.sql`. Se probó **solo** en la base temporal `incidesec_plataforma_tmp`, creada y eliminada con `backend/scripts/ensayo-plataforma.ps1`. **NO aplicada** en `Incidesec_test`, `incidesec_dev` ni staging.
- Diseño y auditoría detallada: `docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md` (§8).

### 2.3 Guías MFA y SMTP (`0d75a7e`)
- `docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`: pasos 7 a 9 (código inválido, recuperación de un solo uso, persistencia tras reinicio).
- `docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` §3.1: Gmail, Google Workspace, Outlook.com, Microsoft 365 y proveedor transaccional, más el procedimiento E2E externo.

### 2.4 Cliente PULL de Wazuh (`1430836`)
- Endpoint: `POST /api/integraciones/fuentes/{id}/sondear` (`FUENTES_GESTIONAR`), en `integraciones/web/FuenteController.java`.
- Servicio: `integraciones/servicio/WazuhPullService.java`. Transporte: `integraciones/servicio/ClienteHttpsFijado.java` (IP fijada, sin DNS rebinding, verificación de nombre TLS, TLS 1.2 y 1.3, sin redirecciones, cabeceras de 16 KB, cuerpo de 2 MB, plazo total de 30 s).
- Configuración: `integraciones/config/WazuhPullConfig.java`. Bandera `incidesec.integraciones.wazuh.pull-habilitado=false` (variable `INCIDESEC_WAZUH_PULL_HABILITADO`); apagada responde 503 `WAZUH_PULL_DESHABILITADO`.
- Repositorio: `integraciones/repositorio/IngestaRepositorio.java` (`ultimoCursor`, `fijarCursor`, `insertarWazuh`).
- `integraciones/servicio/FuenteValidador.java` acepta `managerUrl` y `managerReferencia`; `verificarTls` se acepta pero no tiene efecto.
- Alertas: Indexer `_search` ordenado por `timestamp` y `id`, con `search_after`; solape de 10 minutos; ventana inicial de 24 h; máximo 10 páginas de 100; cursor en `ejecuciones_ingesta.cursor_inicio` y `cursor_final`; deduplicación por índice único. Solo agentes APROBADOS. Las alertas son señales PENDIENTES; nunca incidentes ni riesgo P×I.
- Manager: estado de conexión de los agentes APROBADOS en lotes de 100.
- Credencial: referencia `env:INCIDESEC_WAZUH_CRED_*` con JSON `{organizacion, destino, usuario, password}`, ligada a organización y `host:puerto`.
- Destinos: `INCIDESEC_SALIENTES_CONFIABLES`; puertos 443, 9200 y 55000 por defecto.
- Sin interfaz de usuario para sondear (solo API).
- Guía del módulo: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §23.

### 2.5 Preparación de producción (sin commit al redactar)
- `docs/despliegue/PREPARACION_PRODUCCION.md`: lista de comprobación del staging privado, opciones de LLM A a D (recomendación A, **no confirmada**), y bloqueantes P1 a P12. Nada está publicado.

### 2.6 Postman
- `backend/postman/IncideSec.postman_collection.json`: **284 peticiones en 26 carpetas** (antes 266 en 24). Carpeta `8m. Plataforma SUPERADMIN e invitaciones` (16) y carpeta `8n. Wazuh PULL a pedido` (2). Conteo verificado en el JSON por el documentador.
- Una colección importada antes **debe reemplazarse**. Ninguna de las dos carpetas se ha ejecutado con Postman ni con Newman.

## 3. Pruebas (cifras comunicadas el 2026-11-12)

### 3.1 Regresión del agente principal
| Comando o prueba | Resultado comunicado | Notas |
|---|---|---|
| `mvn -B -ntp test` (backend, unitarias) | **311/311** | |
| `mvn -B -ntp verify -Pintegracion` | **360/360** | `PlataformaBdTemporalIT` tuvo 0 ejecuciones en esa corrida porque la base temporal no existía. `EmpaquetadoIT` 3/3, `ChatOllamaRealIT` 3/3, `IaPythonRealIT` 5/5 |
| `PlataformaBdTemporalIT` (ejecución aparte; comando exacto NO comunicado) | **5/5** | Con la base temporal `incidesec_plataforma_tmp` |
| `.\scripts\probar-arranque.ps1 -Puerto 18080` | **ARRANQUE VERIFICADO** | Código 0; HTTP 401 en 4 endpoints; sin `APPLICATION FAILED` |
| `pnpm exec tsc -b`; `pnpm lint` | Sin errores | |
| Vitest (frontend; comando exacto NO comunicado) | **303/303** (22 archivos) | |
| `pnpm build` | Correcto | |
| Playwright Chromium contra `.\scripts\iniciar.cmd lab` (TOTP y Qwen real) | **20 passed, 8 skipped, 0 failed** | Omitidas: 3 MFA TOTP con cuenta y 5 de plataforma (ver §3.3) |

Pruebas por parte citadas en los informes de cada commit:
- Chat: `chat.test.tsx` (regresión), `asistente.spec.ts` **5/5**, `ChatOllamaRealIT` **3/3** (incluye la prueba del canario).
- Plataforma: `PlataformaBdTemporalIT` **5/5**, `PlataformaUnitariasTest` **3/3**, `AuthIT` **24/24**, `plataforma.test.tsx` **5/5**.
- Wazuh PULL (simulador HTTPS propio): `ClienteHttpsFijadoTest` **5/5**, `WazuhPullIT` **4/4**, `FuentesIT` **7/7**, `FuenteValidadorTest` **10/10**.
- MFA: `mfa-totp.spec.ts`, autoverificación RFC 6238, pasa (1 prueba).

### 3.2 No ejecutado
- `frontend/e2e/plataforma.spec.ts` (5 casos): PREPARADO. No se puede ejecutar mientras la V6 no esté aplicada en una base de pruebas autorizada.
- Prueba M7 de plataforma (HTTP con plataforma habilitada y 429 real): depende de la V6.
- Tres pruebas con cuenta de `mfa-totp.spec.ts`: faltan `INCIDESEC_E2E_DOMINIO`, `INCIDESEC_E2E_CORREO` e `INCIDESEC_E2E_PASSWORD`.
- Prueba con teléfono físico (pasos 7 a 9 de la guía).
- Entrega de correo a un buzón externo: faltan credenciales del estudiante. «ENVIADO» significa solo que el SMTP aceptó el mensaje.
- Newman y Postman de `8m` y `8n`.
- Cualquier prueba contra Wazuh real (no instalado). El PULL solo se probó contra el simulador propio.
- Cualquier prueba de staging (Docker, Caddy, TLS). Nada está publicado.
- `pytest` no se comunicó en este hito.

### 3.3 Por qué hay omisiones
- Las 3 pruebas MFA con cuenta se omiten sin variables de entorno de cuenta de prueba; no se inventaron credenciales.
- Las 5 pruebas de plataforma se omiten porque `GuardiaTotpLaboratorio` solo permite TOTP con el perfil `test`, y `PerfilTestGuard` solo admite `Incidesec_test`, donde V6 no está aplicada.

## 4. Auditoría (`auditor-incidesec`, solo lectura)
- **Plataforma:** 0 críticos. Corregidos A1 (límite por correo e IP), M1, M2 (`FOR UPDATE` sobre la organización y `activarAdmin` exige `activo=false`), M3, M5, B1, B2, B5 y B8. Pendientes: M4 (caducidad de la cuenta bootstrap), M6 (dominio sin verificación DNS; riesgo aceptado visible en la interfaz) y M7 (prueba HTTP con plataforma habilitada y 429 real; depende de V6).
- **Wazuh PULL:** 0 críticos. Corregidos A1, M1 a M5, B1 a B6 y B11. Abiertos: A2, B10, B12, B13, B15 y contrato real de Wazuh por verificar. Detalle en la guía §23.

## 5. Limitaciones y riesgos
- V6 no aplicada; el alta de organizaciones no existe en ninguna base de trabajo.
- El PULL de Wazuh está apagado; no hay pantalla de sondeo; el contrato real de la API de Wazuh es **POR VERIFICAR**.
- **A2:** una alerta de un agente aprobado que llega después de que el cursor avanzó se pierde. Las alertas anteriores a la ventana de 24 h no se recogen en la primera ejecución. Más de 1 000 alertas dentro del solape de 10 minutos pueden no recogerse (POR VERIFICAR).
- **B15:** el permiso de sondeo (`FUENTES_GESTIONAR`) está pendiente de confirmar.
- Teléfono físico, evaluación del LLM y uso con personas: sin ejecutar.
- El SUPERADMIN no está aprobado por el estudiante.

## 6. Discrepancias registradas (no corregidas)
- El rollback de V6 se llama `V6__plataforma_superadmin_ROLLBACK.sql` (sin `_PROPUESTA`).
- `D-IA-22` dice que el E2E del panel flotante no está ejecutado; desde `ccc44ef` existe `asistente.spec.ts` 5/5. La fila nueva de `DECISIONES_TECNICAS.md` lo registra.
- `CLAUDE.md` dice que las guardas y el bootstrap solo operan sobre `Incidesec_test`; el código acepta además `incidesec_staging` (discrepancia de Hito P, sigue abierta; `CLAUDE.md` no se modificó).
- `PREPARACION_PRODUCCION.md` y los cambios de documentación no están en un commit al redactar: deben incluirse en el commit de cierre.

## 7. Documentos actualizados por este hito
- `docs/estado/ESTADO_ACTUAL.md` (§0.000000, §8 Postman, siguiente paso de §0.00000 superado).
- `docs/estado/PLAN_TRABAJO_PENDIENTE.md` (§0.S).
- `docs/estado/DECISIONES_TECNICAS.md` (filas D-PLAT-02, D-PLAT-03, D-C4-07 a D-C4-09; la recomendación LLM opción A queda en `docs/despliegue/PREPARACION_PRODUCCION.md` §2, no en DECISIONES: no está confirmada).
- `docs/academico/MATRIZ_TRAZABILIDAD.md` (cabecera; filas de Alertas de Wazuh, Asistente, Administración de plataforma; §2.2 respaldo del 2026-11-12).
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` (encabezado, §1 y §23).
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (§4.17, §4.18 y recuento de reimportación).
- Este informe: `docs/pruebas/2026-11-12/INFORME_HITO_PLATAFORMA_WAZUH.md`.

## 8. Lo que NO debe afirmarse
- Que el alta de organizaciones funciona en `Incidesec_test` o en staging.
- Que la propuesta SUPERADMIN está aprobada o aplicada.
- Que el cliente PULL se conecta a un Wazuh real o sondea de forma automática.
- Que la entrega de correo a un buzón externo está validada.
- Que TOTP está validado con teléfono o con usuarios reales.
- Que staging está publicado o tiene MFA.
- Que el asistente da respuestas de calidad.
