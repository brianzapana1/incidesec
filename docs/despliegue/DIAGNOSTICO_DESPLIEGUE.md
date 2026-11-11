# Diagnóstico de preparación para despliegue (Hito P, fase P1)

Fecha: 2026-11-11. Base: commit `93ea95b` más los cambios de este hito. **Nada se publicó.** No hay VPS, dominio ni credenciales elegidas.

## 1. Entornos
| Entorno | Base | Perfil Spring | Sesión | Para qué |
|---|---|---|---|---|
| Laboratorio (portátil) | `Incidesec_test` | `test` | Cookie sin Secure (modo local), Bearer y token en el cuerpo para Postman | Pruebas, Postman, E2E |
| **Staging privado (tribunal)** | **`incidesec_staging`**, base NUEVA (SQL integrado de 41 tablas) | **`staging`** | Cookie `__Host-` Secure + CSRF, sin Bearer | Demostración con enlace HTTPS privado |
| Producción futura | Por definir | Por definir | Igual que staging + revisión externa | Fuera de alcance |

`Incidesec_test` no se usa como base pública. `incidesec_dev` no se toca. V3 no se ejecuta y Flyway sigue apagado.

## 2. Matriz de bloqueantes

| # | Hallazgo (verificado en el código o en un ensayo) | Severidad | Solución en este hito | Prueba de aceptación |
|---|---|---|---|---|
| B1 | El bootstrap solo escribía en `Incidesec_test`: no había forma de crear el administrador de staging | **Bloqueante** | `BootstrapRunner` acepta también **exactamente** `incidesec_staging`; `incidesec_dev` y cualquier otra base siguen rechazadas | `BootstrapRunnerTest` 4/4; ensayo: 1 organización, 1 administrador y 31 permisos |
| B2 | Las propiedades de laboratorio (Bearer, token en el cuerpo, cookie sin Secure, BCrypt barato) dependen del perfil `test` | Alta | Nuevo perfil **`staging`**: Bearer apagado, cookie Secure `__Host-`, cabeceras de proxy y errores sin traza | Ensayo: token en el cuerpo NO devuelto; Bearer → 401; cookie `Secure; HttpOnly; SameSite=Strict` |
| B3 | **MFA TOTP** restringido al perfil `test` (`GuardiaTotpLaboratorio`): en staging el arranque falla si se activa | Media | **No se cambió**: habilitar TOTP fuera del laboratorio es una decisión del estudiante. En staging queda apagado | Arranque de staging con TOTP apagado sin errores |
| B4 | Secretos de laboratorio protegidos con **DPAPI** (solo Windows, ligados al usuario) | Alta | En Linux: archivo `.env` con permisos 600, fuera del repo; secretos nuevos generados en el servidor y nunca copiados del portátil | `.env.ejemplo` sin valores reales |
| B5 | El laboratorio usa el **superusuario** de PostgreSQL | Alta | La aplicación usa el rol `incidesec_app` con privilegios mínimos (`preparar-bd.sh`). El propietario solo se usa una vez para el bootstrap | Ensayo: `incidesec_app` no puede hacer DELETE ni TRUNCATE de la auditoría |
| B6 | Detrás de un proxy, la IP real y `https` llegan por `X-Forwarded-*`; sin configurar, los límites por IP y la cookie Secure se basan en datos falsificables | Alta | Perfil staging: `forward-headers-strategy=native` con proxies de confianza solo de la red interna | Por verificar en el VPS (requiere el proxy real) |
| B7 | La sesión exige el **mismo origen** (cookie `SameSite=Strict` + verificación de `Origin`) | Alta | Caddy sirve React y `/api` en un único origen HTTPS. `INCIDESEC_CORS_ORIGINS` = origen público | Ensayo: login sin `Origin` → 403; logout sin `X-XSRF-TOKEN` → 403 |
| B8 | El **OTP por correo** solo está probado con Mailpit. El SMTP relajado solo se permite contra localhost (`GuardiaSmtpRelajado`) | Media | Staging sin OTP por correo hasta configurar un proveedor real (STARTTLS obligatorio) | No ejecutado (no hay proveedor) |
| B9 | El cliente de IA solo acepta URLs de loopback, y en Docker cada contenedor tiene su propia red | Media | El contenedor `ia` comparte la red del backend (`network_mode: service:backend`) y escucha en 127.0.0.1. Token obligatorio. Sin modelo, la clasificación queda NO DISPONIBLE | No ejecutado (no hay Docker en el portátil) |
| B10 | Esquema: el SQL integrado de 41 tablas no incluye V3 (V1 ya trae su forma final). No hay `flyway_schema_history` | Media | Staging se crea con el SQL integrado. Una futura adopción de Flyway exige baseline en V5 (decisión pendiente) | Ensayo: catálogo 41 / 484 / 102 / 127 / 24 |
| B11 | Evidencias y logotipos necesitan rutas privadas persistentes | Media | Volumen `datos` (`/datos/evidencias`, `/datos/logos`) incluido en el respaldo | `respaldo.sh` (no ejecutado en un servidor) |
| B14 | `frontend/index.html` tenía un `<script>` en línea (tema e idioma antes del render). La CSP de Caddy (`script-src 'self'`) lo bloquearía en staging | Media | Se movió a `frontend/public/preferencias-iniciales.js`, cargado como archivo del mismo origen | `pnpm build`: `dist/index.html` sin scripts en línea; Playwright `humo` (tema/idioma) 4/4 |
| B15 | La guía cambiaba el usuario de BD para el bootstrap, pero el compose seguía enviando la contraseña de `incidesec_app` | Media | El compose toma `BOOTSTRAP_DB_USER`/`BOOTSTRAP_DB_PASSWORD` de `.env` (solo en ese arranque) y, sin ellas, usa `incidesec_app` | Revisión del compose (no ejecutado: no hay Docker) |
| B12 | Faltan VPS, dominio, certificado y la lista de correos de los evaluadores | **Bloqueante** | Decisión y gestión del estudiante | — |
| B13 | Las cuentas de evaluador no existen | **Bloqueante** | Diseño en `GUIA_STAGING_PRIVADO.md` §4; se crean desde la interfaz tras el bootstrap | — |

## 3. Resultado del ensayo de staging en el portátil (2026-11-11)
- **Instalación:** base temporal `incidesec_staging` en PostgreSQL 18.3 local, creada con el SQL integrado: 41 tablas validadas.
- **Rol:** `incidesec_app` con los permisos de `preparar-bd.sh`.
- **Bootstrap:** una sola vez con el rol propietario.
- **Arranque como `incidesec_app` con el perfil `staging`:**
  - HTTP 401 sin sesión;
  - login sin `Origin` → 403; con el origen permitido → 200;
  - cookie `__Host-incidesec_sid` con `Secure; HttpOnly; SameSite=Strict`;
  - `/api/auth/me` con la cookie → 200; logout sin `X-XSRF-TOKEN` → 403; Bearer → 401.
  - Sin errores en el registro.
- **Limpieza:** la base y el rol se eliminaron al terminar (0 restantes).
- **No ensayado:** Docker Compose, Caddy, certificados y proxy real.
