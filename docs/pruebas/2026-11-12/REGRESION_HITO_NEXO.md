# Regresión completa del hito Nexo

- Fecha: 2026-11-12 (corrida entre 23:53 del 12 y 00:03 del 13 de noviembre, hora local UTC-4).
- Árbol de trabajo: rama `main`, último commit `77d8d64`, con cambios sin commit del hito Nexo (ver `git status`). No se hicieron commits ni se modificó código de producción ni de pruebas existentes.
- Entorno: Windows 11, Java 21 / Maven, PostgreSQL 18.3 en `localhost:5432`, base `Incidesec_test` (verificada por `entorno-pruebas.ps1`: `base=Incidesec_test`, transacción de solo lectura; nunca `incidesec_dev`), Ollama local con `qwen2.5:7b-instruct` en `127.0.0.1:11434` (respondía), Chromium con Playwright.
- Notas: se usó `-ExecutionPolicy Bypass` solo por proceso; stderr de nativos redirigido con `cmd /c "... > archivo 2>&1"`. Los registros completos están en el scratchpad de la sesión (no versionados).

## Resumen

| # | Paso | Resultado | Duración |
|---|---|---|---|
| 1 | Backend unitarias | 336 ejecutadas, 0 fallos, 0 errores, 0 omitidas (BUILD SUCCESS) | 11,6 s |
| 2 | Integración + EmpaquetadoIT | 383 ejecutadas, 0 fallos, 0 errores, 0 omitidas (BUILD SUCCESS) | 4 min 12 s |
| 3 | Arranque real del JAR | ARRANQUE VERIFICADO (código 0) | 11,5 s |
| 4 | Python (pytest) | 105 aprobadas, 0 fallos, 1 aviso de deprecación | 4,5 s |
| 5 | Frontend: tsc, lint, Vitest, build | tsc OK, lint OK, Vitest 310/310 (23 archivos), build OK | 8 + 7 + 41 + 7 s |
| 6 | Playwright (suite completa) | 21 aprobadas, 1 fallida, 8 omitidas, 1 no ejecutada (31 pruebas) | 1,2 min |

Cifras previas comunicadas: unitarias 331 -> 336 (+5); integración 377 -> 383 (+6); Python 105 = 105; Vitest 310 = 310.

## 1. Backend unitarias

- Comando: `cd backend; mvn -B -ntp test`
- Resultado: `Tests run: 336, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, `Total time: 11.625 s`.
- `ChatUnitariasTest`: 22 ejecutadas, 0 fallos (esperado 22).
- Las líneas `ERROR ... GlobalExceptionHandler` de la salida son registros esperados de `FugasDeSecretosTest` (prueba que el error inesperado no filtra el mensaje), no fallos.

## 2. Integración contra Incidesec_test

- Comando (misma sesión): `. .\scripts\entorno-pruebas.ps1` y luego `mvn -B -ntp verify -Pintegracion`.
- Verificación previa del destino: `INCIDESEC_TEST_DB_URL` -> `Incidesec_test`; el verificador respondió `base=Incidesec_test version=18.3 read_only_tx=on`.
- Resultado: `Tests run: 383, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, `Total time: 04:12 min` (43 clases `*IT`).
- Clases relevantes:
  - `EmpaquetadoIT`: 3/3 aprobadas (`spring-boot:repackage` se ejecutó; no había servidor bloqueando el JAR; el empaquetado sí se ejercitó).
  - `ChatIT`: 32/32 aprobadas (esperado 32).
  - `ChatEnVivoRealIT`: 1/1 aprobada con Ollama real (70,8 s; no se omitió). Rendimiento registrado: `completo_ms=[6297, 6822, 6144]`, `envivo_primer_fragmento_ms=[71, 70, 72]`, `envivo_total_ms=[6185, 7383, 6707]`.
  - `ChatCalidadRealIT`: 1/1 aprobada con Ollama real (69,9 s).
  - `ChatOllamaRealIT`: 3/3 aprobadas (9,3 s). En la corrida anterior fallaba 1 por una expectativa desactualizada; ahora pasa.
  - `IaIT` 13/13, `IaPythonRealIT` 5/5.
- Evidencia: `backend/target/bateria-asistente-empresarial.md` copiada a `docs/pruebas/2026-11-12/BATERIA_NEXO.md` (transcripción con Qwen real). La evaluación humana de cada respuesta sigue en PENDIENTE (12 marcas "Evaluacion humana: PENDIENTE"): la batería no la sustituye.

## 3. Arranque real del JAR

- Comando: `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-arranque.ps1` (con las variables de `entorno-pruebas.ps1`).
- Resultado: código de salida 0, `ARRANQUE VERIFICADO`. Comprobaciones OK: URL de BD = `Incidesec_test`; JAR ejecutable (Main-Class `JarLauncher`, Start-Class `com.incidesec.backend.BackendApplication`); servidor responde en `localhost:18080` con el formato de IncideSec (PID 33248); proceso vivo; `Started BackendApplication`; sin `APPLICATION FAILED`; HTTP 401 en `/api/auth/me`, `/api/organizacion/configuracion`, `/api/riesgos/modelo` y `/api/admin/usuarios`. El script detuvo solo su proceso.

## 4. Python

- Comando: `cd ia; & "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q`
- Resultado: `105 passed, 1 warning in 4.46s` (aviso de deprecación de anyio/starlette; sin relación con el hito).

## 5. Frontend

- `pnpm exec tsc -b`: salida 0 (8 s).
- `pnpm lint`: salida 0, sin avisos (7 s).
- `pnpm test`: `Test Files 23 passed (23)`, `Tests 310 passed (310)`, `Duration 39.56s` (41 s en total).
- `pnpm build`: salida 0, `built in 578ms`. Aviso conocido: algún chunk supera 500 kB tras minificar (sin cambio funcional).

## 6. Playwright (E2E)

- Requisitos: cuentas `SemillaE2E` existentes en `%LOCALAPPDATA%\IncideSec\e2e\cuentas.json`. No había backend en :8080: se levantó con `.\scripts\iniciar.cmd lab` (Incidesec_test, sin `-Bootstrap`, LLM real con `qwen2.5:7b-instruct`, TOTP habilitado para esa ejecución), `DISPONIBLE` tras confirmar HTTP.
- Comando: `cd frontend; $env:INCIDESEC_E2E_LLM='real'; pnpm exec playwright test`
- Resultado de la suite completa: `1 failed, 8 skipped, 1 did not run, 21 passed (1.2m)`.
  - Aprobadas (21): `asistente.spec.ts` x6 (página /asistente con Nexo; flotante; conversación real con Qwen; **scroll interno: la conversación no alarga la página (escritorio y móvil) y no hay scroll horizontal**; pregunta real con referencia verificada; coherencia con Qwen real), `mfa-totp.spec.ts` autoverificación RFC 6238 x1, `real.spec.ts` x10, `humo.spec.ts` x4 (6 + 1 + 10 + 4 = 21).
  - Omitidas (8, NO cuentan como aprobadas): `mfa-totp.spec.ts` x3 (sin `INCIDESEC_E2E_DOMINIO/CORREO/PASSWORD`) y `plataforma.spec.ts` x5 (requieren `INCIDESEC_E2E_PLATAFORMA=1`, credenciales de arranque y V6 aprobada).
  - Fallida (1): `asistente.spec.ts:198` "sesion vencida con el chat abierto: vuelve al login sin romper la pantalla".
    - Mensaje decisivo: `Locator: getByRole('heading', { name: 'Asistente conversacional', level: 1 })` / `Expected: visible` / `Error: element(s) not found` (línea 202).
    - Diagnóstico: expectativa desactualizada. El título de la página ahora es «Nexo · Asistente de IA de IncideSec» (lo comprueba la prueba 1 de la misma suite y se ve en la captura). No es un defecto de comportamiento comprobado: la parte que realmente importa (volver al login tras `clearCookies` + recarga) no llegó a evaluarse porque la prueba abortó antes. No se corrigió (instrucción: solo reportar).
  - No ejecutada (1): `asistente.spec.ts:211` "sin IA_USAR ..." (la serie `describe.serial` se corta tras el fallo). Se ejecutó aparte: `pnpm exec playwright test e2e/asistente.spec.ts -g "sin IA_USAR"` -> `1 passed (2.8s)`. Cuenta como aprobada solo en esa corrida aislada, no en la suite completa.
  - Por tanto, si se corrige la expectativa del título, el total esperable es 22 aprobadas; hoy está medido: 21 + 1 aislada, con 1 fallo abierto.
- Registros `QWEN_*` de la corrida (texto de respuestas reales visibles en navegador) quedaron en la salida de Playwright; la prueba "conversación real" imprimió 353, 399 y 42 palabras (n=1,2,3) y la de coherencia respondió que no existe pantalla para asignar responsable.

### Capturas (cuentas de prueba `it-*`, sin datos sensibles)

Tomadas con un spec temporal (`frontend/e2e/zz_capturas_tmp.spec.ts`, **eliminado** tras la corrida; no queda en el árbol) contra el laboratorio real con Qwen. Los permisos, el correo y la organización visibles son de la cuenta `it-d860dae51071.example` generada por la semilla.

- `docs/pruebas/2026-11-12/capturas/nexo-escritorio.png` (1280x800): `/asistente` con conversación real; el título, el aviso de IA, el historial y «Respuesta generada por IA» se ven.
- `docs/pruebas/2026-11-12/capturas/nexo-movil.png` (390x844): misma conversación en móvil. Se observa la lista de conversaciones con scroll interno y el campo de pregunta dentro de la ventana; el mensaje de la conversación queda parcialmente tapado por el campo de pregunta en esa altura (observación visual, la prueba automática solo exige que el campo esté en el viewport y que no haya scroll horizontal; revisar si el diseño es el deseado).
- `docs/pruebas/2026-11-12/capturas/nexo-flotante-ayuda.png` (1280x800): inicio con el botón flotante de Nexo y la ayuda «Pregúntale a Nexo» visible al pasar el cursor.

### Cierre del servidor de laboratorio

El backend de laboratorio (PID 9572 y su árbol: 12784, 38472 y el `iniciar.ps1` 38636) se detuvo con `taskkill /T /F` al terminar. Comprobado: 0 procesos `java` con `backend-0.0.1-SNAPSHOT.jar`, `localhost:8080` sin respuesta (curl 000), nada en `:8080`/`:18080`. El único `java.exe` que queda es el del servidor de lenguaje de VS Code (PID 22608), ajeno a IncideSec. El servidor Vite lo gestionó Playwright (no quedó escuchando en :5173, solo conexiones TIME_WAIT).

## Fallos y limitaciones

- Fallo abierto: `asistente.spec.ts:198` por expectativa vieja del título («Asistente conversacional» frente a «Nexo · Asistente de IA de IncideSec»). Pendiente de que el responsable actualice la prueba.
- Las 8 pruebas omitidas (MFA TOTP real x3, plataforma SUPERADMIN x5) siguen sin validarse.
- Pruebas con Ollama: una sola corrida de cada una; el modelo no es determinista. La evaluación humana de la batería `BATERIA_NEXO.md` está PENDIENTE.
- Sin medición de cobertura de código; no se declara cobertura.
- Un fallo de Vitest intermitente mencionado en regresiones previas no apareció, pero una corrida limpia no demuestra su ausencia.
- Aviso previo de empaquetado: no aplica; `EmpaquetadoIT` sí se ejecutó en `verify`.

## Playwright tras corregir la expectativa (2026-11-13, ejecutado por el agente principal)

- Cambio: `frontend/e2e/asistente.spec.ts:202` espera el título «Nexo · Asistente de IA de IncideSec» (antes «Asistente conversacional»). Además, ajuste de la pantalla /asistente en móvil (subtítulo oculto bajo `sm`, nota en dos líneas, historial de 8 rem): solo clases de Tailwind; Vitest de IA 26/26, `tsc` y `lint` sin errores.
- Comando: `cd frontend; $env:INCIDESEC_E2E_LLM='real'; pnpm exec playwright test`, contra el laboratorio real (`iniciar.cmd lab`, Incidesec_test, Qwen real) que dejó levantado el agente de pruebas antes de cortarse por el límite de uso.
- Resultado: **23 passed, 8 skipped, 0 failed, 0 did not run (1.4 min)**. La prueba nueva de scroll interno (escritorio y móvil) pasa dentro de la suite completa.
- Omitidas (8, NO cuentan como aprobadas): `mfa-totp.spec.ts` x3 (sin variables `INCIDESEC_E2E_*`) y `plataforma.spec.ts` x5 (V6 no aplicada).
- Las capturas de `capturas/` son anteriores al ajuste móvil.

## Playwright tras corregir la expectativa

- Contexto: el coordinador corrigió la expectativa de `frontend/e2e/asistente.spec.ts:202` (ahora `Nexo · Asistente de IA de IncideSec`). No hice cambios de código ni commits.
- Backend: `.\scripts\iniciar.cmd lab` (Incidesec_test, sin `-Bootstrap`, Qwen real habilitado), `DISPONIBLE` y HTTP 401 en `/api/auth/me` antes de empezar.
- Comando: `cd frontend; $env:INCIDESEC_E2E_LLM='real'; pnpm exec playwright test` (suite completa, 31 pruebas).
- Resultado: `8 skipped, 23 passed (1.2m)`; código de salida 0.
  - Aprobadas: 23. Fallidas: 0. No ejecutadas: 0. Omitidas: 8 (no cuentan como aprobadas).
  - `asistente.spec.ts`: las 8 aprobadas, incluidas "sesion vencida con el chat abierto" (:198) y "sin IA_USAR" (:211) dentro de la misma suite, y la de scroll interno.
  - Omitidas (8): `mfa-totp.spec.ts` x3 (sin variables `INCIDESEC_E2E_*`) y `plataforma.spec.ts` x5 (requieren V6 aprobada y credenciales de arranque). Siguen sin validarse.
- Cierre del servidor: el árbol del backend (PID 35532 y su proceso hijo, más el `iniciar.ps1` 23840) se detuvo con `taskkill /T /F`. Comprobado: 0 procesos `java` con `backend-0.0.1-SNAPSHOT.jar`, `localhost:8080` sin respuesta (curl 000), nada escuchando en :8080, :5173 ni :18080. El único `java.exe` vivo es el de VS Code (PID 22608), ajeno a IncideSec.
- Esta corrida sustituye a la de la sección 6 como resultado vigente de Playwright (la fallida de la sección 6 era la expectativa antigua).
