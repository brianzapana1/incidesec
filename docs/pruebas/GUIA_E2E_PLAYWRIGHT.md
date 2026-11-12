# Guía de pruebas E2E con Playwright

Pruebas de extremo a extremo del frontend (`frontend/e2e/`). Playwright es dependencia de **desarrollo** (`@playwright/test` 1.65.0, versión exacta); Chromium es el único navegador instalado.

## Instalación (PowerShell, desde `frontend/`)

```powershell
pnpm install
pnpm exec playwright install chromium
```

## Comandos

```powershell
pnpm test:e2e          # todos los specs (levanta `pnpm dev` en :5173 o reutiliza el que ya corra)
pnpm test:e2e:ui       # modo UI interactivo (no usar con el spec MFA real: el modo UI registra acciones)
pnpm exec playwright test e2e/humo.spec.ts
pnpm test              # Vitest: NO recoge e2e/ (excluido en vite.config.ts)
```

`playwright.config.ts`: `baseURL` `http://localhost:5173` (puerto de `vite.config.ts`), un solo worker, reportero `list` únicamente, `trace`/`screenshot` solo en fallo, sin video. Salidas en `frontend/test-results/` y `frontend/playwright-report/` (ambas en `.gitignore`).

## Specs

| Spec | Backend | Qué cubre |
|---|---|---|
| `e2e/humo.spec.ts` | No (toda petición `/api/` se intercepta con 401) | Login renderiza; cambio ES/EN y claro/oscuro sin recarga; el tema se guarda como única preferencia (`incidesec.theme`); sin tokens/secretos en `localStorage`, `sessionStorage` ni `document.cookie`; sin sesión `/incidentes` redirige a `/login`. |
| `e2e/real.spec.ts` | **Sí** (laboratorio `lab`, cuentas de `SemillaE2E`; se omite si faltan) | Flujo real en Chromium: login y sesión restaurada al recargar; cookie HttpOnly invisible para JS; incidente, acción y evidencia con SHA-256; bandeja de señales vacía; panel de IA «no habilitada»; auditoría con nombre y correo del actor; aislamiento entre organizaciones (404); usuario con permisos mínimos; ruta inexistente y vista móvil de 390 px; logout que revoca la sesión. Añadido 2026-11-11 (Hito P). |
| `e2e/mfa-totp.spec.ts` | **Sí** (laboratorio) | Autoverificación de la función TOTP con el vector RFC 6238 (sin backend); inscripción TOTP, confirmación con código calculado en el test (HMAC-SHA1, 30 s, 6 dígitos, `crypto` de Node), códigos de recuperación mostrados una vez, logout, login con TOTP, código incorrecto y repetido rechazados, recuperación de un solo uso. |

## Spec real contra laboratorio (`real.spec.ts`, Hito P)

Requiere dos cosas antes de ejecutarlo:

1. **Cuentas de prueba** creadas por la semilla `SemillaE2E` (test de integración a pedido, no se ejecuta en la suite normal). Escribe en `Incidesec_test` dos organizaciones nuevas `it-*.example` (ADMIN de A, LECTOR de A con solo `INCIDENTES_LEER` y ADMIN de B). Las contraseñas aleatorias quedan solo en `%LOCALAPPDATA%\IncideSec\e2e\cuentas.json`, fuera del repositorio; nunca se imprimen.
2. **Backend `lab`** en `http://localhost:8080` (o `INCIDESEC_E2E_URL_BACKEND`).

```powershell
# 1) Semilla (desde backend/, con INCIDESEC_TEST_DB_URL, _USER y _PASSWORD de la sesión)
mvn -B -ntp -Pintegracion verify -Dit.test=SemillaE2E -Dtest=NoUnitTest -Dsurefire.failIfNoSpecifiedTests=false
# 2) Backend de laboratorio (desde backend/, en otra terminal)
.\scripts\iniciar.cmd lab
# 3) Spec real y humo (desde frontend/)
pnpm exec playwright test e2e/real.spec.ts e2e/humo.spec.ts
```

`real.spec.ts` desactiva `trace`, `screenshot` y `video` en su propio `test.use`, porque las capturas pueden mostrar datos. Si no hay cuentas o el backend no responde, sus pruebas quedan SKIPPED. La semilla escribe en la base de laboratorio: no se ejecuta contra `incidesec_dev` (las guardas lo impiden). Staging (`INCIDESEC_E2E_URL_BACKEND`) no se ha probado: queda pendiente de la publicación.

## Spec MFA real: variables y ejecución

Credenciales **solo por variables de entorno de la sesión** (nunca en archivos):

| Variable | Uso |
|---|---|
| `INCIDESEC_E2E_DOMINIO` | Dominio de la organización |
| `INCIDESEC_E2E_CORREO` | Correo del usuario |
| `INCIDESEC_E2E_PASSWORD` | Contraseña |
| `INCIDESEC_E2E_URL_BACKEND` | Opcional; por defecto `http://localhost:8080` (también se pasa como `VITE_API_PROXY` al `pnpm dev` que lance Playwright) |

Si falta alguna variable obligatoria o el backend no responde, los tests MFA quedan **SKIPPED** con mensaje.

```powershell
# 1) Backend de laboratorio con TOTP habilitado (desde backend/)
.\scripts\iniciar.cmd lab   # TOTP habilitado por defecto desde 2026-11-12; use la cuenta 'mfa' de cuentas.json (SemillaE2E), dedicada a este spec
# 2) En OTRA terminal, desde frontend/ (la cuenta NO debe tener MFA activo: el spec lo inscribe)
$env:INCIDESEC_E2E_DOMINIO  = '<dominio>'
$env:INCIDESEC_E2E_CORREO   = '<correo>'
$env:INCIDESEC_E2E_PASSWORD = Read-Host 'Contraseña' -MaskInput   # evita dejarla en el historial
pnpm exec playwright test e2e/mfa-totp.spec.ts
# 3) Limpiar
Remove-Item Env:INCIDESEC_E2E_PASSWORD, Env:INCIDESEC_E2E_CORREO, Env:INCIDESEC_E2E_DOMINIO
```

Requisitos y efectos: el factor TOTP queda **activo** en la cuenta usada (los códigos de recuperación se consumen/regeneran); usar una cuenta de `Incidesec_test`, nunca de `incidesec_dev`. El spec espera hasta 30 s entre pasos TOTP para no reutilizar un código; los intentos incorrectos cuentan para cualquier límite de intentos del servidor.

## Advertencia: no guardar evidencias con secretos

El spec MFA maneja la clave TOTP, códigos TOTP, códigos de recuperación y contraseña. Medidas aplicadas: `trace`, `screenshot` y `video` desactivados en ese spec (`test.use`); sin reportero HTML (sus pasos incluirían los argumentos); los valores sensibles se escriben con el teclado y no con `fill`; ninguna aserción incluye valores sensibles. **No** active trazas, capturas, video ni `--reporter=html` al ejecutarlo, no adjunte `test-results/` a informes y no copie la salida a documentos. Los pasos MFA tampoco captan el QR (la interfaz no lo muestra; solo clave manual y URI `otpauth`).

## Estado real

Ejecutado (2026-11-11, Windows 11, Chromium, Playwright 1.65.0; informe `docs/pruebas/2026-11-11/INFORME_HITO_P_STAGING_E2E.md` §1):
- `pnpm exec playwright test e2e/real.spec.ts e2e/humo.spec.ts`: **14 passed** (10 de `real.spec.ts` y 4 de `humo.spec.ts`) contra el backend de laboratorio (`iniciar.cmd lab`).
- El spec MFA real **no** se ejecutó en esta corrida.

Histórico (2026-11-10):
- `pnpm exec playwright test`: **5 passed, 3 skipped** (4 de humo + autoverificación TOTP RFC 6238 pasan; los 3 tests MFA reales omitidos por falta de variables).
- `pnpm test` (Vitest): 16 archivos, 264 pruebas pasan (e2e excluido); `pnpm lint` y `pnpm exec tsc -b` sin errores.

**NO ejecutado:** el flujo MFA TOTP real contra el backend de laboratorio (sin credenciales ni backend en esta sesión). Está implementado pero **sin validar contra el backend**; los selectores se tomaron de `features/mfa` y `features/cuenta` y pueden requerir ajustes en la primera corrida real. Tampoco se probó el modo `test:e2e:ui`, ni otros navegadores.
