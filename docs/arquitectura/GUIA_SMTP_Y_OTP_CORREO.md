# Guía: SMTP saliente y OTP por correo (laboratorio y proveedor real)

> Estado (2026-11-10): **IMPLEMENTADO y PROBADO** contra Mailpit local (STARTTLS, loopback). **NO VALIDADO** con un proveedor externo ni con un buzón privado real.
> Este SMTP **saliente** (códigos de verificación) no es el gateway **entrante** Postfix/Rspamd del proyecto, que todavía no está instalado.

## 1. Qué hace el OTP por correo

1. El usuario (con sesión) inscribe el método **Correo** con su contraseña actual → el backend genera un código de 6 dígitos, guarda solo su **HMAC** (no el código) y lo envía por SMTP (`SmtpMfaMailer`).
2. Confirma con el código → el factor pasa a ACTIVO.
3. En el login, si hay un factor de correo activo, se emite un desafío y se envía un código nuevo; la sesión solo se crea tras verificarlo.
4. Reglas: vigencia 10 min, 5 intentos por desafío, 3 reenvíos con intervalo mínimo de 30 s, un solo uso, el desafío pertenece a su organización (otra organización recibe 404), el código nunca se registra en logs ni en auditoría.
5. Si el SMTP falla: `503 MFA_ENVIO_FALLIDO` genérico (sin detalles del servidor), el factor pendiente se revoca, el desafío se invalida y se audita `MFA_ENVIO_FALLIDO`.

> **Límite de seguridad:** un código por correo es **más débil que TOTP en un dispositivo separado**: quien controle el buzón controla el segundo factor, y el correo puede viajar o almacenarse sin cifrado de extremo a extremo. Úselo como alternativa o como recuperación, no como sustituto de TOTP en cuentas críticas.

## 2. Etapa A — Mailpit local (laboratorio)

Mailpit (v1.33.1, release oficial de `github.com/axllent/mailpit`) es un SMTP de captura: **nada se reenvía** (no se configura `smtp-relay`), escucha solo en `127.0.0.1` y no autentica.

```powershell
cd backend
.\scripts\mailpit-lab.ps1 Instalar     # descarga, verifica SHA-256 contra la release y genera un certificado autofirmado de localhost
.\scripts\iniciar.cmd lab -Correo      # arranca Mailpit (si no está activo) y el backend con OTP por correo habilitado
# Panel de mensajes: http://127.0.0.1:8025   ·   SMTP: 127.0.0.1:1025 (STARTTLS obligatorio)
.\scripts\mailpit-lab.ps1 Estado | Vaciar | Detener
```

- Todo queda en `%LOCALAPPDATA%\IncideSec\mailpit` (fuera del repo y de OneDrive). Los mensajes contienen códigos de laboratorio: no se versionan ni se capturan en pantallas de evidencia.
- `-Correo` fija variables **solo del proceso del backend** (`SPRING_MAIL_*`, `INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE`) y las retira al detenerlo. `application.properties` sigue con `correo-disponible=false`.
- El backend conserva **STARTTLS obligatorio**; solo se relajan la autenticación (Mailpit no la usa) y la confianza en el certificado autofirmado de `localhost`.
- **Guardia:** `GuardiaSmtpRelajado` hace **fallar el arranque** si esas relajaciones se usan con un servidor distinto de localhost/127.0.0.1/::1.

## 3. Etapa B — SMTP real (aportado por el estudiante)

No se incluye ni se pide ninguna credencial en el repositorio. Pasos:

1. Copie `backend\config\local.example.psd1` a `local.psd1` (ignorado por Git) y complete `SmtpHost`, `SmtpPuerto`, `SmtpModo`, `SmtpUsuario` (y `SmtpRemitente` si el proveedor lo exige).
2. `.\scripts\iniciar.cmd lab -SmtpReal`: la **contraseña de aplicación** se pide oculta la primera vez y se guarda cifrada con DPAPI (`%LOCALAPPDATA%\IncideSec\smtp-real.pwd`). No la pegue en el chat ni en archivos.
3. Modo:

| Modo | Puerto típico | Qué hace |
|---|---|---|
| `STARTTLS` | 587 | Conexión en claro y cifrado tras `EHLO`; **obligatorio** (si el servidor no lo ofrece, el envío falla). |
| `SSL` | 465 | TLS implícito desde el primer byte (`mail.smtp.ssl.enable=true`). |

En ambos casos siguen activos autenticación, `checkserveridentity=true` (nombre del servidor contra su certificado) y solo TLS 1.2/1.3. Con una cuenta Gmail/Outlook use una **contraseña de aplicación** (requiere verificación en dos pasos del proveedor) y el remitente igual a la cuenta.

4. **Verificación de entrega:** inscriba el método Correo con un usuario de laboratorio cuyo correo sea un **buzón privado que usted controla** y compruebe que el mensaje llega. Hasta entonces la entrega externa figura como **NO VALIDADA**.

## 4. Pruebas y evidencia (qué se ejecutó de verdad)

| Prueba | Qué prueba | Entorno |
|---|---|---|
| `MfaFuncionalIT` (existente) | Flujo completo con GreenMail en proceso (SMTP sin TLS) | Incidesec_test |
| `MailpitRealIT` (nueva, 4 casos) | SMTP real con STARTTLS hacia Mailpit; el servidor rechaza `MAIL FROM` sin STARTTLS; código leído por la API de Mailpit; un solo uso; 5 intentos incorrectos agotan el desafío; vencimiento; reenvío controlado (429 antes del intervalo); aislamiento por organización; el código no queda en auditoría | Incidesec_test + Mailpit local activo (se **omite** si Mailpit no está activo) |
| `MfaSmtpCaidoIT` | SMTP caído → 503 `MFA_ENVIO_FALLIDO` sin detalles, factor revocado, auditado | Incidesec_test |
| `GuardiaSmtpRelajadoTest`, `SmtpMfaMailerTest` | Guardia de relajaciones solo en loopback; el mailer no filtra código ni destino | unitarias |

Anti-enumeración del login: **no se verificó específicamente en esta etapa** (queda como prueba pendiente); el desafío es un UUID aleatorio ligado a usuario y organización.

## 5. Pendiente / no validado

- Entrega a un buzón externo real (Etapa B) y comportamiento ante límites de proveedor (cuotas, SPF/DKIM del remitente).
- Postfix/Rspamd entrante: fuera de este alcance.
