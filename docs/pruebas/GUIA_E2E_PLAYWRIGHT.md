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
| `e2e/mfa-totp.spec.ts` | **Sí** (laboratorio) | Autoverificación de la función TOTP con el vector RFC 6238 (sin backend); inscripción TOTP, confirmación con código calculado en el test (HMAC-SHA1, 30 s, 6 dígitos, `crypto` de Node), códigos de recuperación mostrados una vez, logout, login con TOTP, código incorrecto y repetido rechazados, recuperación de un solo uso. |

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
.\scripts\iniciar.cmd lab -Totp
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

Ejecutado (2026-11-10, Windows 11, Chromium, Playwright 1.65.0):
- `pnpm exec playwright test`: **5 passed, 3 skipped** (4 de humo + autoverificación TOTP RFC 6238 pasan; los 3 tests MFA reales omitidos por falta de variables).
- `pnpm test` (Vitest): 16 archivos, 264 pruebas pasan (e2e excluido); `pnpm lint` y `pnpm exec tsc -b` sin errores.

**NO ejecutado:** el flujo MFA TOTP real contra el backend de laboratorio (sin credenciales ni backend en esta sesión). Está implementado pero **sin validar contra el backend**; los selectores se tomaron de `features/mfa` y `features/cuenta` y pueden requerir ajustes en la primera corrida real. Tampoco se probó el modo `test:e2e:ui`, ni otros navegadores.
