# Demo para tutores desde este PC: Cloudflare Tunnel + Access (2026-11-16)

Estado: **PREPARADO**.
- **Probado en el PC, en una base TEMPORAL** (`incidesec_recon_tnhymr3h`, creada solo con 01 y 02, conectada como el usuario de pruebas y ya borrada): el perfil `staging` arranca con TOTP autorizado, plano de plataforma y bootstrap del SUPERADMIN (`backend/sql/historico/BASE DE DATOS FINAL 48 TABLAS/README_INSTALACION.md` §6).
- **NO EJECUTADO:**
  - `preparar-bd.ps1` (la base `incidesec_staging` y el rol `incidesec_app` no existen todavía);
  - `iniciar-demo.ps1`;
  - Caddy, `cloudflared`, Access, DNS y la URL pública (no están instalados ni configurados; no se tocó Cloudflare);
  - OTP por correo y SUPERADMIN con teléfono en la demo.

## 1. Por qué este camino y no un hosting cloud (evaluación del 2026-11-16)
Páginas oficiales leídas hoy:

| Opción | Lo que dice la página | Encaje con IncideSec | Veredicto |
|---|---|---|---|
| Northflank Sandbox | 2 servicios, 2 trabajos, 1 base; «Up to $20/mo of resources»; «Always on, no sleeping»; sin tarjeta. CPU y RAM del plan gratuito **no publicadas** (el plan de 0,5 vCPU / 1 GB cuesta $12/mes); disco $0,11657/GiB/mes; egress $0,06/GB; SMTP saliente no mencionado | Spring Boot necesita ~1 GB: JAR + PostgreSQL pueden pasar del tope de $20. Las evidencias necesitan disco | Posible, **sin verificar los recursos reales**. No hoy |
| Oracle Always Free | Ampere A1: 2 OCPU y 12 GB en total, 200 GB de disco, 10 TB de salida; las instancias ociosas pueden ser reclamadas; puerto 25 cerrado; capacidad no garantizada; sin PostgreSQL gestionado | El mejor en recursos, pero exige crear la VM, Docker ARM64 y administración. Requisito de tarjeta no confirmado en la página | Mejor opción a mediano plazo. **No hoy** |
| Railway | Free: $1/mes y 0,5 GB por servicio (no alcanza). Hobby: $5/mes con $5 de uso; ≈$10 por GB de RAM al mes | Un backend de 1 GB ya cuesta ≈$10/mes | Funciona pagando (≈$10–15/mes). No es gratis |
| Neon Free (base) | 1 GB por proyecto, 100 CU-h/mes, suspensión a los 5 min, sin tarjeta | Sirve para la base de una demo; 24/7 supera las 100 CU-h | Opcional; **no hace falta** si el backend corre en el PC |

Restricciones del código que mandan (`docs/despliegue/NUBE_GRATUITA_GO_NOGO.md` §1):
- La cookie `__Host-` con `SameSite=Strict` y CSRF exige frontend y `/api` en **un solo origen**. Cloudflare Pages + API en otro dominio rompe el login.
- Las evidencias van a disco privado y persistente.

Conclusión: para enviar **hoy** una URL segura, el camino más corto y sin coste es este PC con Cloudflare Tunnel (sin abrir puertos) y Access (solo los correos de los tutores). Oracle queda como migración posterior.

## 2. Arquitectura
```
Tutor (navegador) --HTTPS--> Cloudflare Access (lista de correos) --> Cloudflare Tunnel (saliente, sin puertos abiertos)
  --> cloudflared en este PC --> Caddy 127.0.0.1:8088 (SPA + /api, CSP, sin cookies en registros)
        --> Spring Boot 127.0.0.1:8080 (perfil staging, cookie __Host- Secure) --> PostgreSQL local, base NUEVA incidesec_staging
```
Nunca se publican: 8080 (backend), 5432 (PostgreSQL), 5173 (Vite), 11434 (Ollama), 8090 (IA), Wazuh, SMTP ni pgAdmin. El backend escucha solo en `127.0.0.1` (`--server.address`).

## 3. Lo que hace el estudiante (orden obligatorio)
1. **Compilar** (raíz del repositorio):
   - `mvn -B -ntp -f backend\pom.xml "-Dincidesec.build.dir=$env:LOCALAPPDATA\IncideSec\build-aislado" -DskipTests package`
   - `cd frontend; pnpm build; cd ..`
2. **Base nueva** (una vez): `.\deploy\demo-windows\preparar-bd.ps1 -UsuarioAdmin postgres`. Pide la contraseña de `postgres` oculta. Crea `incidesec_staging`; no toca `Incidesec_test` ni `incidesec_dev`.
3. **SUPERADMIN** (una vez): `.\deploy\demo-windows\iniciar-demo.ps1 -Smtp -BootstrapSuperadmin`. Cuando el registro diga `SUPERADMIN inicial creado`, detener con Ctrl+C. Detalle: `backend/sql/historico/BASE DE DATOS FINAL 48 TABLAS/03_BOOTSTRAP_SUPERADMIN.md`.
4. **Servicio:** `.\deploy\demo-windows\iniciar-demo.ps1 -Smtp` (ventana 1). Si el puerto 8088 está libre, este script arranca Caddy él mismo (con `frontend\dist`) y lo detiene al salir. Requiere `frontend\dist` (`pnpm build`) y `caddy.exe` instalado; si falta, avisa y `app.mayecy.com` dará 502. **NO EJECUTADO** en la última revisión (2026-11-17; solo sintaxis).
5. **Caddy manual** (solo si se quiere separar Caddy del script; instalar `winget install CaddyServer.Caddy` o el binario oficial; ventana 2; no ejecutar a la vez que el arranque automático):
   `$env:INCIDESEC_FRONTEND_DIST = "$PWD\frontend\dist"; caddy run --config deploy\demo-windows\Caddyfile`
   Comprobar: `curl.exe -I http://127.0.0.1:8088/` (200 con CSP) y `curl.exe http://127.0.0.1:8088/api/auth/me` (401).
6. **Cloudflare Tunnel** (instalar `winget install Cloudflare.cloudflared`; ventana 3):
   - `cloudflared tunnel login`
   - `cloudflared tunnel create incidesec-demo`
   - `cloudflared tunnel route dns incidesec-demo demo.incidesec.mayecy.com`. **Esto crea un registro DNS en Cloudflare: es un cambio de DNS que decide el estudiante.**
   - Copiar `deploy\demo-windows\cloudflared-config.yml.ejemplo` a `%USERPROFILE%\.cloudflared\config.yml`, poner el ID del túnel y ejecutar `cloudflared tunnel run incidesec-demo`.
7. **Cloudflare Access ANTES de compartir el enlace:** Zero Trust → Access → Applications → Self-hosted:
   - dominio `demo.incidesec.mayecy.com`;
   - política **Allow** con *Emails* = la lista exacta de correos de los tutores y del estudiante;
   - método: código por correo (One-time PIN).
   - Comprobar desde otra red (datos móviles): sin pasar por Access, nada carga.
8. **Organización y cuentas:** como SUPERADMIN en `/plataforma`, crear «Mayecy Laboratorio» (`incidesec.mayecy.com`) con el correo del administrador. El administrador activa la invitación y crea en Usuarios y Roles las cuentas individuales de los tutores, con roles `EVALUADOR_*` (`docs/despliegue/GUIA_STAGING_PRIVADO.md` §4). Cada contraseña temporal va por un canal distinto del enlace, con cambio obligatorio en el primer acceso.
9. **Comprobaciones antes de enviar la URL** (cada una con evidencia):
   - [ ] `https://demo.incidesec.mayecy.com` pide Access y, después, muestra el login.
   - [ ] Login de un tutor de prueba con MFA; cerrar sesión revoca la sesión (`/api/auth/me` vuelve a 401).
   - [ ] Una cuenta de otra organización recibe 404 sobre un incidente ajeno.
   - [ ] Evidencia subida y descargada.
   - [ ] `curl.exe -I https://demo.incidesec.mayecy.com` desde fuera muestra HSTS y CSP.
   - [ ] Los puertos 8080, 5432 y 8088 no responden desde otra máquina de la red local (escuchan en 127.0.0.1).

## 4. Qué funciona y qué no en esta demo
- **Implementado y probado en laboratorio o en base temporal** (no todavía en la demo): login por dominio, correo y contraseña; MFA TOTP; SUPERADMIN y alta de organizaciones por invitación; incidentes, evidencias, riesgo, auditoría, señales y fuentes (sin datos reales). OTP por correo con `-Smtp`: **NO EJECUTADO** en la demo.
- **Access es solo el perímetro:** el backend no valida el JWT de Cloudflare Access. Si se borra la aplicación de Access, queda expuesto el login de IncideSec, protegido solo por contraseña y MFA. Hay que comprobar el paso 7 antes y después de cada cambio en Cloudflare.
- **Puerto:** `Caddyfile` reenvía a `127.0.0.1:8080`. Si se usa `iniciar-demo.ps1 -Puerto` con otro valor, hay que editar el `Caddyfile` (si no, 502).
- **502 en `app.mayecy.com` (diagnóstico):** Cloudflare llega, pero Caddy no responde. Comprobar `Get-NetTCPConnection -LocalPort 8088 -State Listen` (Caddy) y `-LocalPort 8080` (backend). Caddy `validate` OK no prueba que esté en ejecución. Causa del 2026-11-17: Caddy apagado.
- **Apagado:** asistente LLM (Nexo con Qwen), clasificador de IA, sondeo Wazuh, avisos por correo.
  - El LLM podría encenderse porque Ollama está en el mismo PC (loopback), pero no se ensayó a través del túnel: decisión posterior.
- **No se demuestra:** Wazuh real, Postfix/Rspamd con IncideSec y correo entrante real.
- **El PC debe estar encendido**, con las tres ventanas abiertas, durante toda la evaluación.

## 5. Detener y retirar
- Ctrl+C en las tres ventanas.
- Para retirar el acceso: borrar la aplicación de Access y el túnel (`cloudflared tunnel delete incidesec-demo`) y su registro DNS. La base `incidesec_staging` se conserva salvo decisión expresa.
