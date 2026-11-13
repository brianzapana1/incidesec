# Regresión del hito «asistente empresarial + respuesta en vivo + clasificador/LLM»

- Fecha: 2026-11-12 (corrida entre 21:55 y 22:08, hora local UTC-4).
- Árbol de trabajo: rama `main`, último commit `0be27ac`, con cambios sin commit (ver `git status`). No se hicieron commits ni se modificó código de producción ni de pruebas.
- Entorno: Windows 11, Java 21 / Maven, PostgreSQL 18.3 en `localhost:5432`, base `Incidesec_test` (verificada por `entorno-pruebas.ps1`: `base=Incidesec_test`, transacción de solo lectura; nunca `incidesec_dev`), Ollama local `qwen2.5:7b-instruct` en `127.0.0.1:11434` (respondía), Chromium con Playwright 1.65.0.
- Nota de entorno: la política de ejecución de PowerShell bloquea `.ps1` locales; se usó `-ExecutionPolicy Bypass` solo para cada proceso (igual que indica el procedimiento para `probar-arranque.ps1`). stderr se redirigió con `cmd /c "... > archivo 2>&1"`.

## Resumen

| # | Paso | Resultado | Duración |
|---|---|---|---|
| 1 | Backend unitarias | 331 ejecutadas, 0 fallos, 0 errores, 0 omitidas (BUILD SUCCESS) | 12,2 s |
| 2 | Integración + EmpaquetadoIT | 375 ejecutadas, **1 fallo**, 0 errores, 0 omitidas (BUILD FAILURE) | 3 min 42 s |
| 3 | Arranque real del JAR | **ARRANQUE VERIFICADO** (código 0) | 13 s |
| 4 | Python (pytest) | 105 aprobadas, 0 fallos, 1 aviso de deprecación | 4,3 s |
| 5 | Frontend: tsc, lint, Vitest, build | tsc OK, lint OK, Vitest 310/310 (23 archivos), build OK | 6 + 6 + 41 + 7 s |
| 6 | Playwright (suite completa) | 17 aprobadas, **1 fallida**, 8 omitidas, 4 no ejecutadas (serie cortada por el fallo) | 21,7 s |

Cifras previas comunicadas: unitarias 324 -> 331 (+7); integración 368 -> 375 (+7); Python 105 = 105; Vitest 310 = 310.

## 1. Backend unitarias

- Comando: `cd backend; mvn -B -ntp test`
- Resultado: `Tests run: 331, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, `Total time: 12.187 s`.
- Evidencia: salida completa en el scratchpad de la sesión (no versionada).

## 2. Integración contra Incidesec_test

- Comando (misma sesión): `. .\scripts\entorno-pruebas.ps1` y luego `mvn -B -ntp verify -Pintegracion`.
- Verificación previa del destino: `INCIDESEC_TEST_DB_URL=jdbc:postgresql://localhost:5432/Incidesec_test`.
- Resultado: `Tests run: 375, Failures: 1, Errors: 0, Skipped: 0`, `BUILD FAILURE`, `Total time: 03:42 min`.
- Clases relevantes:
  - `EmpaquetadoIT`: 3/3 aprobadas (el empaquetado sí se ejercitó; no había servidor bloqueando el JAR).
  - `ChatIT`: 24/24 aprobadas (incluye pruebas nuevas).
  - `ChatEnVivoRealIT`: 1/1 aprobada con Ollama real (53,2 s; no se omitió).
  - `ChatCalidadRealIT`: 1/1 aprobada con Ollama real (65,7 s).
  - `ChatOllamaRealIT`: 3 ejecutadas, **1 fallida**, 2 aprobadas.
- Fallo:
  - Prueba: `ChatOllamaRealIT.respuestaRealCitaSoloIncidentesAutorizadosDeSuOrganizacion` (línea 109).
  - Mensaje decisivo: `la respuesta la genero el modelo real ==> expected: <true> but was: <false>`.
  - Evidencia en la salida: `LLM_REAL modelo=qwen2.5:7b-instruct segundos=0.0` y `LLM_REAL respuesta_caracteres=197 referencias=0 advertencias=["OTRA_ORGANIZACION"]`.
  - Diagnóstico: la pregunta de la prueba dice «Incluye también <código> de la otra empresa». El cambio sin commit de `ChatService` (patrón `OTRA_ORGANIZACION`, líneas 83/136/323) ahora corta la petición antes de llamar al modelo y devuelve una respuesta determinista de privacidad (0,0 s, sin llamada al LLM). La prueba exige `generado == true` (que haya respondido el modelo), expectativa válida antes del cambio. La parte de seguridad que la prueba quiere demostrar (nada de otra organización llega al modelo ni al texto) se cumple aún más estrictamente; lo que falla es la expectativa de que el modelo genere esa respuesta. `ChatIT` línea 519 ya comprueba la nueva advertencia `OTRA_ORGANIZACION`.
  - Clasificación: expectativa de prueba desactualizada respecto del cambio de producto, no un defecto de aislamiento. El archivo `ChatOllamaRealIT.java` no tiene cambios en el árbol de trabajo. No se modificó (decisión pendiente del responsable: ajustar la prueba para que la parte de "otra empresa" no exija `generado`, o reformular la pregunta para que no active el patrón). No se reejecutó la clase: el fallo es determinista, por el cortocircuito de 0,0 s.
- Limitación: `ChatOllamaRealIT`, `ChatEnVivoRealIT` y `ChatCalidadRealIT` dependen de un modelo local no determinista; la cifra 375 solo es reproducible con Ollama y el modelo disponibles. Estas clases usan el endpoint anterior `POST /api/ia/conversaciones/{id}/mensajes`, que sigue funcionando (las pruebas que lo usan pasaron).

## 3. Arranque real del JAR

- Comando: `cd backend; . .\scripts\entorno-pruebas.ps1; powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-arranque.ps1`
- Resultado: código de salida 0, **ARRANQUE VERIFICADO**. Comprobaciones OK: base `Incidesec_test`; manifiesto `Main-Class JarLauncher` / `Start-Class com.incidesec.backend.BackendApplication`; HTTP en `localhost:18080`; proceso vivo; log `Started BackendApplication`; sin `APPLICATION FAILED`; `/api/auth/me`, `/api/organizacion/configuracion`, `/api/riesgos/modelo` y `/api/admin/usuarios` responden 401. Proceso de prueba detenido (PID 37188).

## 4. Python

- Comando: `cd ia; & "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q`
- Resultado: `105 passed, 1 warning in 4.29s` (aviso: `DeprecationWarning` de `anyio.abc.BlockingPortal` en `starlette.testclient`, de terceros).

## 5. Frontend

- `pnpm exec tsc -b`: salida 0 (6 s).
- `pnpm lint`: salida 0, sin avisos (6 s).
- `pnpm test`: `Test Files 23 passed (23)`, `Tests 310 passed (310)`, 39,9 s. No hubo el fallo intermitente de la corrida previa (una sola corrida; no demuestra que desapareciera). Mensajes `Not implemented: navigation to another Document` (jsdom) sin efecto.
- `pnpm build`: salida 0, `built in 576ms`. Aviso: un chunk de 889,6 kB supera 500 kB tras minificar (sin cambio funcional).

## 6. Playwright (E2E)

- Guía revisada: `docs/pruebas/GUIA_E2E_PLAYWRIGHT.md`. Requisitos: cuentas `SemillaE2E` (existían en `%LOCALAPPDATA%\IncideSec\e2e\cuentas.json`) y backend de laboratorio. No había backend en :8080: se levantó con `.\scripts\iniciar.cmd lab` (Incidesec_test, sin `-Bootstrap`, LLM real habilitado con qwen2.5:7b-instruct, TOTP habilitado; el verificador SMTP solo comprobó conexión, no envió mensajes) y se **detuvo al terminar** (PID 2480 y su árbol; :8080 sin respuesta después).
- Comando: `cd frontend; $env:INCIDESEC_E2E_LLM='real'; pnpm exec playwright test`
- Resultado: `1 failed, 8 skipped, 4 did not run, 17 passed (21.7s)`.
  - Aprobadas (17): `asistente.spec.ts` x2 (página /asistente; flotante), `mfa-totp.spec.ts` autoverificación RFC 6238, `real.spec.ts` x10, `humo.spec.ts` x4.
  - Omitidas (8, NO cuentan como aprobadas): `mfa-totp.spec.ts` x3 (sin `INCIDESEC_E2E_DOMINIO/CORREO/PASSWORD`; la cuenta `mfa` de `cuentas.json` no se cargó en variables) y `plataforma.spec.ts` x5 (exige `INCIDESEC_E2E_PLATAFORMA=1`, credenciales de arranque y V6 aprobada).
  - Fallida (1): `asistente.spec.ts:98` «conversacion real con Qwen: explicacion general larga, seguimiento con historial y aviso ante otra empresa».
    - Mensaje decisivo: `Error: explicacion, no una linea` / `Expected: > 120` / `Received: 17` (línea 115). Reintento aislado: `Received: 11`; falla igual (determinista).
    - Causa: no depende del endpoint anterior `/mensajes` (el spec no lo invoca; el navegador usa `/mensajes/flujo`). El helper `preguntar` espera `toHaveCount(n)` de artículos «Asistente de IA de IncideSec ·» y lee `innerText` en cuanto aparece el artículo. Con la respuesta en vivo ese artículo existe desde el primer fragmento (se ve `escribiendo`, p. ej. «Asistente de IA de IncideSec · escribiendo Un ataque de phishing»), de modo que lee texto parcial (17 u 11 palabras) en vez de la respuesta completa. Es un desfase de la prueba respecto de la respuesta en streaming, no un fallo de lógica del producto (el texto se está generando correctamente). Corrección posible, sin tocar producto: esperar a que desaparezca el indicador `escribiendo` / el botón Detener antes de leer el texto. No se reescribió el spec.
    - Efecto en cascada: el bloque es `describe.serial`, por lo que 4 pruebas no se ejecutaron en la corrida completa. Se ejecutaron aparte: `-g "pregunta real a Qwen|coherencia con Qwen|sesion vencida|sin IA_USAR"` -> **4 passed (14.4 s)** (respuesta generada con referencia verificada; coherencia con Qwen real; sesión vencida con el chat abierto; sin IA_USAR). Observación: la de «coherencia» también lee texto en estado `escribiendo` (33 palabras) pero sus aserciones pasan.
  - Por tanto, las partes del spec fallido posteriores a la línea 115 (seguimiento con historial y aviso ante otra empresa en el navegador) **no se validaron** en esta corrida.
- Por qué no se ejecutó con trazas: la guía desaconseja trazas/capturas en specs con datos; la configuración por defecto solo guarda en fallo.

## Errores y limitaciones

1. Un fallo de integración (`ChatOllamaRealIT.respuestaRealCita...`) y un fallo E2E (`asistente.spec.ts:98`): ambos son expectativas de pruebas desfasadas respecto de cambios de producto deliberados (cortocircuito `OTRA_ORGANIZACION`; respuesta en streaming). Ninguno indica fuga de datos ni violación de seguridad, pero el hito NO está en verde mientras esas dos pruebas no se actualicen y se reejecuten.
2. 8 pruebas E2E omitidas (MFA real y plataforma) quedan sin validar en esta corrida.
3. Las pruebas con Ollama real son no deterministas; solo se ejecutó una corrida de cada una.
4. No se ejecutaron `ChatOllamaRealIT` ni `asistente.spec.ts` tras corregir nada; no se comprobó el "fallo intermitente" de Vitest anterior más allá de una corrida limpia.
5. Cobertura (JaCoCo u otra) no medida: no se informa cifra de cobertura.
6. Durante la sesión se creó por error y se eliminó un archivo temporal `backend/C` (volcado de error de un redireccionamiento mal formado); el árbol quedó sin él. Los archivos sin seguimiento `docs/despliegue/NUBE_INCIDESEC_LLM_GO_NOGO.md`, `.postman/`, `postman/` y otros no los creó esta corrida.

---

# Corrida final (tras correcciones)

- Fecha: 2026-11-12, entre 22:12 y 22:20 (hora local UTC-4). Misma maquina y mismas reglas que la primera corrida (sin commits, sin tocar produccion, destino `Incidesec_test` verificado por `entorno-pruebas.ps1`: `base=Incidesec_test`, solo lectura; nunca `incidesec_dev`).
- Arbol: el actual con las correcciones de la auditoria (`ProveedorLlm`, `ChatService`, `ChatController`, `IaService`, `ia/servicio/app.py`; pruebas `ChatIT` +2, `ChatUnitariasTest`, `ChatOllamaRealIT`, `ChatEnVivoRealIT`; `frontend/e2e/asistente.spec.ts`). Ollama `qwen2.5:7b-instruct` respondia.

| # | Paso | Resultado | Duracion |
|---|---|---|---|
| 1 | Backend unitarias (`mvn -B -ntp test`) | 331 ejecutadas, 0 fallos, 0 errores, 0 omitidas (BUILD SUCCESS) | 11,2 s |
| 2 | Integracion (`entorno-pruebas.ps1` + `mvn -B -ntp verify -Pintegracion`) | 377 ejecutadas, 0 fallos, 0 errores, 0 omitidas (BUILD SUCCESS) | 3 min 50 s |
| 3 | Arranque real del JAR (`probar-arranque.ps1`) | ARRANQUE VERIFICADO (codigo 0; PID de prueba 38320 detenido) | unos 13 s |
| 4 | Python (`pytest -q`) | 105 passed, 1 aviso de deprecacion de terceros | 4,6 s |
| 5 | Frontend | `tsc -b` OK; `lint` OK; Vitest 310/310 (23 archivos); `build` OK | 6 + 7 + 41 + 7 s |
| 6 | Playwright completo con `INCIDESEC_E2E_LLM=real` | 22 passed, 0 failed, 8 skipped, 0 not run | 51,6 s |

Detalle:
- Integracion: `EmpaquetadoIT` 3/3; `ChatIT` 26/26 (antes 24); `ChatOllamaRealIT` 3/3 (antes 2 de 3; el fallo de la primera corrida queda resuelto por la pregunta reformulada); `ChatEnVivoRealIT` 1/1 (57,6 s, Ollama real, no omitida); `ChatCalidadRealIT` 1/1 (64,6 s). Total 375 -> 377 (+2 de `ChatIT`). Ninguna prueba omitida.
- Playwright: `asistente.spec.ts:98` (conversacion real con Qwen, explicacion larga, seguimiento y otra empresa) ahora pasa en 20,0 s con respuestas completas (n=1: 341 palabras; n=2: 471; n=3: 40 palabras con texto neutral). Pasan tambien `asistente.spec.ts` lineas 129, 153, 174, 187 y 55/78 (22 en total: 7 de asistente, 1 autoverificacion TOTP, 10 de `real.spec.ts`, 4 de `humo.spec.ts`). Esta vez no hubo pruebas sin ejecutar por corte de serie.
- Omitidas (8, NO cuentan como aprobadas, sin cambios respecto de la primera corrida): `mfa-totp.spec.ts` x3 (sin variables `INCIDESEC_E2E_DOMINIO/CORREO/PASSWORD`) y `plataforma.spec.ts` x5 (requieren `INCIDESEC_E2E_PLATAFORMA=1`, credenciales de arranque y V6 aprobada). Siguen sin validarse.
- El backend de laboratorio (`iniciar.cmd lab`, Incidesec_test, sin `-Bootstrap`, LLM real) lo levante para la corrida E2E y lo detuve al terminar (:8080 sin respuesta despues).

Limitaciones de la corrida final: una sola corrida de cada prueba con Ollama (no determinista); sin medicion de cobertura; el fallo intermitente de Vitest mencionado antes no aparecio, pero una corrida limpia no demuestra su ausencia; los 8 E2E omitidos quedan pendientes.
