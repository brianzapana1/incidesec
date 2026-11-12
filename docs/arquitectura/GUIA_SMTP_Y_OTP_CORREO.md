# Guía: SMTP saliente y OTP por correo (laboratorio y proveedor real)

> Estado (2026-11-12, noche; D-MFA-LAB-19 a D-MFA-LAB-21): **IMPLEMENTADO**: SMTP real automático en `iniciar.cmd lab` con verificación previa. **PROBADO**: contra Mailpit local (STARTTLS, loopback), `VerificacionSmtpTest` (6 `@Test`) y `MfaDisponibilidadIT` 5/5. **NO VALIDADO** con un proveedor externo ni con un buzón privado real: la entrega externa está NO EJECUTADA.
> Este SMTP **saliente** (códigos de verificación) no es el gateway **entrante** Postfix/Rspamd del proyecto, que todavía no está instalado.

## 1. Qué hace el OTP por correo

1. El usuario (con sesión) inscribe el método **Correo** con su contraseña actual → el backend genera un código de 6 dígitos, guarda solo su **HMAC** (no el código) y lo envía por SMTP (`SmtpMfaMailer`).
2. Confirma con el código → el factor pasa a ACTIVO.
3. En el login, si hay un factor de correo activo, se emite un desafío y se envía un código nuevo; la sesión solo se crea tras verificarlo.
4. Reglas: vigencia 10 min, 5 intentos por desafío, 3 reenvíos con intervalo mínimo de 30 s, un solo uso, el desafío pertenece a su organización (otra organización recibe 404), el código nunca se registra en logs ni en auditoría.
5. Si el SMTP falla: `503 MFA_ENVIO_FALLIDO` genérico (sin detalles del servidor), el factor pendiente se revoca, el desafío se invalida y se audita `MFA_ENVIO_FALLIDO`. Si un factor de correo ya activo no es usable porque el correo no está configurado en el despliegue, el login responde `503 MFA_FACTOR_NO_DISPONIBLE` y no entra solo con contraseña (D-MFA-LAB-21). Si el SMTP está configurado pero no verificó, el factor sigue usable: el envío se intenta y, si falla, aplica `MFA_ENVIO_FALLIDO`.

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
- `-Correo` fija variables **solo del proceso del backend** (`SPRING_MAIL_*`, `INCIDESEC_SEGURIDAD_MFA_CORREO_DISPONIBLE`, `INCIDESEC_MFA_CAPTURA_LOCAL=true`) y las retira al detenerlo. Es el único modo que declara captura local; un relay real en localhost no se trata como Mailpit (D-MFA-LAB-20). `application.properties` sigue con `correo-disponible=false`.
- El backend conserva **STARTTLS obligatorio**; solo se relajan la autenticación (Mailpit no la usa) y la confianza en el certificado autofirmado de `localhost`.
- **Guardia:** `GuardiaSmtpRelajado` hace **fallar el arranque** si esas relajaciones se usan con un servidor distinto de localhost/127.0.0.1/::1.

## 3. Etapa B — SMTP real (aportado por el estudiante)

No se incluye ni se pide ninguna credencial en el repositorio. Pasos:

1. Copie `backend\config\local.example.psd1` a `local.psd1` (ignorado por Git) y complete `SmtpHost`, `SmtpPuerto`, `SmtpModo`, `SmtpUsuario` (y `SmtpRemitente` si el proveedor lo exige).
2. Sin opciones, `.\scripts\iniciar.cmd lab` usa el SMTP real si `local.psd1` tiene `SmtpHost`, `SmtpPuerto` y `SmtpUsuario` y existe `%LOCALAPPDATA%\IncideSec\smtp-real.pwd`. Si falta la contraseña, `.\scripts\iniciar.cmd lab -SmtpReal` la pide oculta y la guarda cifrada con DPAPI en ese mismo archivo. `-ConfigurarSmtp` pide una contraseña nueva y **reemplaza** la guardada (rotación). No la pegue en el chat ni en archivos.
3. Modo:

| Modo | Puerto típico | Qué hace |
|---|---|---|
| `STARTTLS` | 587 | Conexión en claro y cifrado tras `EHLO`; **obligatorio** (si el servidor no lo ofrece, el envío falla). |
| `SSL` | 465 | TLS implícito desde el primer byte (`mail.smtp.ssl.enable=true`). |

En ambos casos siguen activos autenticación, `checkserveridentity=true` (nombre del servidor contra su certificado) y solo TLS 1.2/1.3. Con una cuenta Gmail/Outlook use una **contraseña de aplicación** (requiere verificación en dos pasos del proveedor) y el remitente igual a la cuenta.

4. **Verificación de entrega:** inscriba el método Correo con un usuario de laboratorio cuyo correo sea un **buzón privado que usted controla** y compruebe que el mensaje llega. Hasta entonces la entrega externa figura como **NO VALIDADA**.

### 3.1 Gmail y otros proveedores (actualizado 2026-11-12; verifique las condiciones vigentes de su cuenta)

| Proveedor | `SmtpHost` | Puerto y modo | Condiciones que debe comprobar usted |
|---|---|---|---|
| Gmail personal | `smtp.gmail.com` | 587 `STARTTLS` (o 465 `SSL`) | Contraseña de aplicación de 16 caracteres. Exige verificación en dos pasos activa, y no está disponible si la cuenta usa solo llaves de seguridad, Protección Avanzada o si un administrador de Google Workspace la desactivó. `SmtpUsuario` = la cuenta; `SmtpRemitente` = la cuenta o un alias verificado («Enviar como»). Cuota diaria limitada |
| Google Workspace (dominio propio) | `smtp.gmail.com` | 587 `STARTTLS` | Igual que el anterior. Además, el administrador debe permitir contraseñas de aplicación o el acceso SMTP |
| Outlook.com / Hotmail personal | `smtp-mail.outlook.com` | 587 `STARTTLS` | Microsoft está retirando la autenticación básica (usuario y contraseña) en favor de OAuth 2.0, que IncideSec **no implementa**. Pruébelo antes; si lo rechaza, use otro proveedor |
| Microsoft 365 empresarial | `smtp.office365.com` | 587 `STARTTLS` | El administrador debe habilitar «SMTP AUTH» en ese buzón (suele venir desactivado) |
| Proveedor transaccional (Brevo, Mailjet, Amazon SES, etc.) | El indicado por el proveedor | 587 `STARTTLS` o 465 `SSL` | **Recomendado para staging:** remitente del dominio de IncideSec con SPF, DKIM y DMARC configurados en el DNS; usuario y clave SMTP propios del proveedor |

**Prueba de punta a punta (cuando tenga un buzón emisor y uno receptor que usted controle):**
1. En `backend\config\local.psd1`, configure `SmtpHost`, `SmtpPuerto`, `SmtpModo`, `SmtpUsuario` y `SmtpRemitente` (no son secretos).
2. `cd backend; .\scripts\iniciar.cmd lab -SmtpReal`. Escriba la contraseña de aplicación cuando se le pida: no se muestra y se guarda cifrada con DPAPI. Para cambiarla, use `.\scripts\iniciar.cmd lab -ConfigurarSmtp` (reemplaza el archivo guardado).
3. Como ADMIN, en **Seguridad → Política**, permita «Código por correo».
4. En **Usuarios**, cree un usuario de laboratorio cuyo correo sea el **buzón receptor externo**. El código siempre se envía al correo de la cuenta.
5. Inicie sesión con ese usuario → **Mi cuenta y seguridad** → Activar «Código por correo» → confirme la contraseña.
6. **Compruebe la recepción en la bandeja del buzón externo**, incluida la carpeta de spam. Que el servidor acepte el envío (que no haya error) **no** demuestra la entrega.
7. Escriba el código recibido y confirme. Cierre sesión y vuelva a entrar: debe pedir un código nuevo.
8. Compruebe que un código incorrecto 5 veces agota el desafío, que reenviar antes de 30 s se rechaza, que el código vence a los 10 minutos y que un código usado no sirve otra vez.
9. En **Auditoría**, los eventos MFA no contienen el código.
10. Registre solo «sí/no», la fecha y el proveedor. **No capture el código ni la contraseña.**

**Por diseño:**
- Si el SMTP falla, el factor de correo queda revocado y el usuario recibe 503 `MFA_ENVIO_FALLIDO`, sin detalles (`MfaSmtpCaidoIT`).
- No hay reintento automático: el usuario reenvía dentro del límite de 3 reenvíos.
- Para operaciones administrativas de plataforma (SUPERADMIN) se exige TOTP: el correo no es un factor suficientemente resistente.
- Si el SMTP no se verificó, el correo no se ofrece para nuevas inscripciones (`correoInscribible=false`). Un factor de correo ya activo se sigue exigiendo. Si el correo no está configurado en el despliegue, el login falla cerrado con `503 MFA_FACTOR_NO_DISPONIBLE` (`MfaDisponibilidadIT`).
- `SmtpMfaMailer` no envía por SMTP real a dominios reservados (`.example`, `.test`, `.invalid`, `.localhost`, `example.com`, `example.net`, `example.org`): responde `SMTP_DESTINO_RESERVADO`. El destinatario del código es siempre el correo de la cuenta en BD.
- Este SMTP **saliente** de autenticación es independiente del futuro gateway **entrante** Postfix/Rspamd.

### 3.2 Diagnóstico 2026-11-12: Mailpit no entrega

**Causa.** El laboratorio corría con `iniciar.cmd lab -Correo`, que envía a Mailpit (`127.0.0.1:1025`). Mailpit es un SMTP de captura: guarda el mensaje y no lo reenvía. Dos códigos OTP dirigidos a una cuenta externa quedaron solo en Mailpit (2026-11-12, 03:29 y 03:30; datos leídos de `mailpit.db`, sin cuerpo). La interfaz decía «le enviamos por correo». `-SmtpReal` no se había configurado.

**Cómo distinguirlo desde ahora:**
- **Aviso visible:** si el código queda en la captura local, el desafío MFA y «Mi cuenta» muestran «el código quedó en el buzón local de pruebas (Mailpit) y NO llegará a su correo externo». Es la señal `correoLocal=true` de la respuesta (D-MFA-LAB-17).
- **Al arrancar:** `iniciar-laboratorio.ps1` muestra una de estas líneas:
  - `SMTP de LABORATORIO (captura local en host:puerto)`: Mailpit; los códigos no llegan a buzones externos.
  - `SMTP VERIFICADO`: conexión, TLS y autenticación aceptadas; no se envió ningún mensaje (`VerificacionSmtp`).
  - `SMTP NO VERIFICADO codigo=...`: revise la configuración antes de usar el OTP por correo. La comprobación se hace antes de abrir HTTP, sin enviar mensajes. Si falla, no se ofrece el correo para nuevas inscripciones; nunca se cambia a Mailpit.
- **Al enviar:** el log registra `Correo MFA: ACEPTADO por SMTP ...` o `RECHAZADO` con el código de fallo. «ACEPTADO» significa que el servidor aceptó el mensaje; **no** que llegó al buzón.

**Para la entrega real:** `backend\config\local.psd1` (ignorado por Git) tiene `smtp.gmail.com:587` con STARTTLS, pero la cuenta emisora que contiene es la anterior y debe sustituirse por la del estudiante. La contraseña de aplicación anterior no estaba guardada en el equipo; la nueva se escribe en la solicitud oculta de `iniciar.cmd lab -ConfigurarSmtp`. **Esa prueba NO se ha ejecutado.** Siga los pasos de §3.1.

## 4. Pruebas y evidencia (qué se ejecutó de verdad)

| Prueba | Qué prueba | Entorno |
|---|---|---|
| `MfaFuncionalIT` (existente) | Flujo completo con GreenMail en proceso (SMTP sin TLS) | Incidesec_test |
| `MailpitRealIT` (nueva, 4 casos) | SMTP real con STARTTLS hacia Mailpit; el servidor rechaza `MAIL FROM` sin STARTTLS; código leído por la API de Mailpit; un solo uso; 5 intentos incorrectos agotan el desafío; vencimiento; reenvío controlado (429 antes del intervalo); aislamiento por organización; el código no queda en auditoría | Incidesec_test + Mailpit local activo (se **omite** si Mailpit no está activo) |
| `MfaSmtpCaidoIT` | SMTP caído → 503 `MFA_ENVIO_FALLIDO` sin detalles, factor revocado, auditado | Incidesec_test |
| `VerificacionSmtpTest` (6 `@Test`, 2026-11-12) | Verificación de conexión, TLS y autenticación al arrancar, sin envío; «SMTP VERIFICADO» o «NO VERIFICADO codigo=…»; `correoInscribible` según el resultado; destino reservado (`SMTP_DESTINO_RESERVADO`) | unitarias |
| `MfaDisponibilidadIT` (5, 2026-11-12) | Login con un factor activo cuyo método no está disponible en el despliegue: 503 `MFA_FACTOR_NO_DISPONIBLE`, auditado (fail-closed) | Incidesec_test |
| `GuardiaSmtpRelajadoTest`, `SmtpMfaMailerTest` | Guardia de relajaciones solo en loopback; el mailer no filtra código ni destino | unitarias |

Anti-enumeración del login: **no se verificó específicamente en esta etapa** (queda como prueba pendiente); el desafío es un UUID aleatorio ligado a usuario y organización.

## 5. Pendiente / no validado

- Entrega a un buzón externo real (Etapa B) y comportamiento ante límites de proveedor (cuotas, SPF/DKIM del remitente).
- Arranque real con un SMTP real: NO EJECUTADO. Cobertura de cada código de fallo POR VERIFICAR (`VerificacionSmtpTest` cubre la verificación; no se ha comprobado que cubra todos los códigos).
- Postfix/Rspamd entrante: fuera de este alcance.
