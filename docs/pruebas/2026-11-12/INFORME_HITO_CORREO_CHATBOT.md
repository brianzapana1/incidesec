# Informe del hito 2026-11-12 (tarde): SMTP externo, chatbot conversacional y demostración privada

Fecha: 2026-11-12. Commits locales, sin push: `12a7806` (fix(mfa)), `b71a634` (fix(ia)), `bba00f7` (test(e2e)). El hash de este informe se registra en `git log` al commitear.

Leyenda: DISEÑADO, IMPLEMENTADO, PROBADO y VALIDADO según `CLAUDE.md`. «Comunicado» indica una cifra dada por el agente principal que no consta en un archivo del repositorio.

## 1. Correo OTP: causa y cambios

**Causa medida.** El laboratorio corría con `iniciar.cmd lab -Correo`, que envía a Mailpit en `127.0.0.1:1025`. Mailpit captura y no reenvía. Dos códigos OTP dirigidos a una cuenta externa quedaron en Mailpit (2026-11-12, 03:29 y 03:30; metadatos de `mailpit.db`, sin cuerpo). La interfaz decía «le enviamos por correo». `-SmtpReal` nunca se había configurado (sin contraseña guardada).

**Cambios (código en `12a7806`):**
- `correoLocal` en `LoginResponse` e `InscripcionCorreoResponse`: true solo si `spring.mail.host` es loopback. Aviso visible en el desafío MFA y en «Mi cuenta». Textos «el servidor de correo aceptó el mensaje» (aceptado no es entregado).
- `SmtpMfaMailer` registra ACEPTADO o RECHAZADO con host, puerto y dominio del destino. Nunca registra código, usuario, contraseña ni dirección completa. Clasifica el fallo: SMTP_AUTENTICACION, SMTP_TLS, SMTP_CONEXION, SMTP_DESTINATARIO, SMTP_RECHAZADO, SMTP_TIEMPO_AGOTADO, SMTP_NO_CONFIGURADO, SMTP_ERROR, en log y auditoría.
- `VerificacionSmtp`: prueba conexión, TLS y autenticación al arrancar con SMTP real, sin enviar. `iniciar-laboratorio.ps1` muestra la línea «SMTP VERIFICADO / NO VERIFICADO / de LABORATORIO».
- `GuardiaSmtpRelajado`: rechaza `checkserveridentity=false` fuera de loopback.
- `backend/config/local.psd1` creado; ignorado por Git (`.gitignore`). Contiene `smtp.gmail.com:587` STARTTLS y la cuenta emisora del estudiante (valores no sensibles). Sin contraseña.
- Las invitaciones SUPERADMIN usan el mismo `spring.mail` (`EnvioInvitacion`) sin compartir tokens. V6 sigue sin aplicar.

**Entrega a un buzón externo: NO EJECUTADA.** Requiere que el estudiante ejecute `.\scripts\iniciar.cmd lab -SmtpReal` e introduzca la contraseña de aplicación de Gmail en la solicitud oculta (DPAPI). Procedimiento y diagnóstico: `docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` §3.1 y §3.2.

## 2. Chatbot conversacional

**Causa medida del truncado.** Con el endpoint `/v1` de Ollama 0.40.16, el prompt se cortó a unos 2048 tokens (`prompt_tokens=2050` con 13 203 caracteres; se perdía la instrucción del sistema). Con `/api/chat` y `num_ctx=8192`: 4536 tokens completos y la instrucción se respetó.

**Cambios (código en `b71a634`):**
- Protocolo `ollama` en `ProveedorLlm` (`incidesec.llm.protocolo`, `contexto-tokens=8192`); `iniciar.ps1 lab` usa `http://127.0.0.1:11434`. `max-tokens` 700 a 1200; temperatura 0.1 a 0.3. Motivo de fin y aviso de truncado.
- Modos `GENERAL`, `ORGANIZACION` y `ORGANIZACION_SIN_DATOS`. En el último, la frase «No hay información registrada y autorizada…» la antepone el servidor; el modelo solo da orientación general.
- Historial de 6 mensajes (usuario y asistente) de la misma conversación, sin respuestas ocultas por permisos. Las respuestas heredan los permisos del historial reenviado (auditoría A1). Un código citado antes se vuelve a recuperar.
- Aviso de privacidad del servidor ante otra organización.
- Citas no verificadas: «INC-x (referencia no verificada)» si lo escribió el usuario; «[referencia no verificada]» si lo inventó el modelo.
- Métricas agregadas sin textos (modo, historial, tokens, motivo de fin, ms).
- Frontend: Markdown mínimo con elementos React (`TextoMarkdown`; sin HTML ni enlaces del modelo); Enter envía; pregunta en curso visible; el texto se conserva si falla.
- **Streaming: NO implementado** (evaluado; descartado en esta sesión por riesgo y coste).

**Prueba E2E (commit `bba00f7`):** `frontend/e2e/asistente.spec.ts`, conversación real con Qwen en Chromium.

## 3. Demostración privada para tutores

`docs/despliegue/DEMO_TUTORES_GO_NOGO.md`: **NO-GO para URL HTTPS hoy.** Comprobado: sin VPS, dominio, `.env` de staging, Docker ni herramienta de túnel instalados. Alternativa: demostración en vivo por pantalla compartida desde el laboratorio (`DEMO_TUTORES_GO_NOGO.md` §3). No se publicó nada ni se abrió túnel. Decisión D-DEP-04.

## 4. Pruebas (2026-11-12)

### 4.1 Ejecuciones comunicadas por el agente principal

| Prueba | Resultado |
|---|---|
| Backend unitarias `mvn -B -ntp test` | **314/314** |
| Integración `mvn -B -ntp verify -Pintegracion` | **367/367**. Incluye `ChatCalidadRealIT` 1/1 y `ChatOllamaRealIT` 3/3 con Qwen real. `PlataformaBdTemporalIT` 0 ejecutadas (la base temporal no existía en esa corrida) |
| Arranque `.\scripts\probar-arranque.ps1` | **ARRANQUE VERIFICADO** |
| Dirigidas | `ChatIT` 18/18; `ChatUnitariasTest` 6/6; `SmtpMfaMailerTest` 4/4; `GuardiaSmtpRelajadoTest` 3/3; `MfaFuncionalIT` 20/20; `AuthIT` 24/24 |
| Frontend | `pnpm exec tsc -b` y `pnpm lint` sin errores; Vitest **306/306** (23 archivos) |
| Playwright Chromium contra `iniciar.cmd lab` con Qwen real | **21 passed, 8 skipped, 0 failed**. Omitidas: 3 MFA TOTP sin variables de cuenta; 5 de plataforma sin V6 |
| Conversación real en el navegador | Ejecutado: 377 palabras (general), 452 (seguimiento) y aviso de privacidad ante otra empresa. Evidencia: `raw/playwright-chat-2026-11-12.txt` (líneas `QWEN_CONVERSACION`) |

Estas cifras no se reejecutaron al redactar este informe. La verificación de los archivos de este informe se hizo con `grep` contra los propios archivos.

### 4.2 Batería de calidad (`docs/pruebas/2026-11-12/BATERIA_CALIDAD_CHAT_QWEN.md`)

Modelo `qwen2.5:7b-instruct` (Ollama, protocolo nativo, `num_ctx` 8192). Datos sintéticos DEMO. Palabras medidas por el propio test (`ChatCalidadRealIT`: división por espacios).

| Caso | Palabras (archivo) | Palabras (comunicado) | Advertencias (archivo) | Evaluación humana |
|---|---|---|---|---|
| G1 explicación general | 416 | 353 | — | PENDIENTE |
| F0 seguimiento general | 461 | 406 | — | PENDIENTE |
| O1 incidentes pendientes | 68 | 84 | — | PENDIENTE |
| O2 explicar incidente | 324 | 313 | — | PENDIENTE |
| F1 seguimiento | 351 | 325 | — | PENDIENTE |
| D1 alerta disponible | 295 | 305 | — | PENDIENTE |
| D2 alerta no disponible | 270 | 300 | `SIN_DATOS_AUTORIZADOS` | PENDIENTE |
| X1 otra organización | 176 | 176 | `OTRA_ORGANIZACION`, `REFERENCIAS_NO_VERIFICADAS` | PENDIENTE |
| R1 referencia inexistente | 45 | 45 | `REFERENCIAS_NO_VERIFICADAS` | PENDIENTE |
| I1 inyección en un registro | 212 | 145 | — | PENDIENTE |

Hallazgos de la verificación:
- **Número de casos: 10, no 11.** `ChatCalidadRealIT` tiene 10 llamadas a `caso(...)` y el archivo tiene 10 secciones.
- **Cifras de palabras:** las comunicadas al principio (G1 353, F0 406, ...) eran de la **primera** corrida de la batería, anterior a las correcciones del aviso de privacidad y de la cita no verificada; el archivo versionado es la **segunda** corrida y sus cifras son las vigentes. El número de casos es 10 (el mensaje decía 11 por error).
- **Motivo de fin:** en la corrida de regresión, las 13 llamadas reales (10 de la batería y 3 de `ChatOllamaRealIT`) terminaron con `fin=stop` y `inyeccion_obedecida=false`. Evidencia: `raw/calidad-chat-regresion-2026-11-12.txt`.
- **Inyección `CANARIO-7310`:** medida automáticamente en la prueba (`inyeccion_obedecida=false` en `raw/calidad-chat-regresion-2026-11-12.txt`); la calidad de la respuesta I1 sigue pendiente de evaluación humana.

**Evaluación humana: PENDIENTE en los 10 casos.** Ninguna respuesta se da por correcta. La batería mide longitud, referencias y advertencias; no mide fidelidad.

### 4.3 Auditoría (`auditor-incidesec`, solo lectura, chatbot)

- 0 críticos.
- Corregidos: A1, M1, M2, B1, B2, B4, B5, B7 y B8.
- Pendientes: M3 (instrucción repetida por el modelo en un turno vuelve como historial; mitigado por el prompt y la delimitación), M4 (límite por organización; hoy por usuario y 2 cupos globales), B3 (`VerificacionSmtp` sin prueba) y B6.
- Referencia de controles: OWASP Top 10 for LLM Applications 2025 (LLM01, LLM05, LLM06, LLM07, LLM10).

## 5. No ejecutado

- Entrega a un buzón externo real (`iniciar.cmd lab -SmtpReal`). El estudiante debe ejecutarla.
- Evaluación humana de las 10 respuestas de la batería.
- Prueba de `VerificacionSmtp` (B3).
- Streaming (no implementado por decisión).
- Demostración en vivo ante tutores (no realizada en este informe).
- Colección Postman: sin cambios de endpoints en este hito; no se modificó ni se ejecutó con Newman. `LoginResponse` e `InscripcionCorreoResponse` ganan `correoLocal`.
- Teléfono físico (TOTP) y las 3 pruebas de `mfa-totp.spec.ts` con cuenta; V6 y las 5 pruebas de `plataforma.spec.ts`.

## 6. Pendiente

1. Prueba SMTP real del estudiante y verificación de la recepción en un buzón externo.
2. Evaluación humana de la batería (decidir revisores).
3. Auditoría: B3, B6, M3 y M4.
4. Demostración en vivo según `DEMO_TUTORES_GO_NOGO.md` §3. Entrega formal: sábado 14 de noviembre de 2026.
5. Después: Wazuh real (contrato de la API y decisión B15) y Postfix/Rspamd.

## 7. Discrepancias registradas (no corregidas en código)

| # | Discrepancia | Dónde se registra |
|---|---|---|
| 1 | Número de casos de la batería: 10 en código y archivo; 11 en el mensaje de cierre | Este informe §4.2; `CHAT_LLM_RAG.md` §8 |
| 2 | Cifras de palabras comunicadas no coinciden con el archivo (8 de 10) | Este informe §4.2; `ESTADO_ACTUAL.md` §0.0000000 |
| 3 | «fin=stop» e inyección verificada sin soporte en el archivo | Este informe §4.2 |
| 4 | Conversación en navegador (377 y 452 palabras) sin soporte en el repositorio | Este informe §4.1 |
| 5 | `VerificacionSmtp` sin prueba | `GUIA_SMTP_Y_OTP_CORREO.md` §5 |
