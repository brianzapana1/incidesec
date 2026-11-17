# Guía de staging privado para el tribunal (Hito P, fases P2 y P3)

Estado (2026-11-11):
- **PREPARADO**: archivos en `deploy/staging/`.
- **ENSAYADO** en el portátil: la base, el perfil y las cookies.
- **NO PUBLICADO**: no hay VPS, dominio, túnel ni DNS.

**No** publique el enlace hasta cumplir la lista de comprobación del §6.

## 1. Arquitectura y por qué Docker Compose
- Arquitectura: navegador → **Caddy (HTTPS, único origen)** → `/api` → **Spring Boot** → **PostgreSQL** (sin puerto público). El **servicio de IA** escucha en 127.0.0.1 dentro de la red del backend.
- **Por qué Docker Compose:**
  - todo el entorno se reproduce en un solo archivo;
  - las versiones quedan fijadas;
  - los volúmenes y la red privada son explícitos;
  - el arranque y la parada son de un comando.
- **Alternativa:** una instalación convencional con systemd, Nginx y PostgreSQL del sistema es igual de válida, pero tiene más pasos manuales y más diferencias entre máquinas.
- Las capas son las mismas del código actual (presentación, API y datos), sin servicios nuevos.

## 2. Requisitos del VPS
- **Sistema y recursos:** Linux (Ubuntu 24.04 LTS o Debian 12), 2 vCPU, 4 GB de RAM (8 GB si se activa la IA) y 30 GB de disco.
- **Puertos:** solo 80 y 443 abiertos, o ninguno con Cloudflare Tunnel.
- **Software:** Docker Engine y el plugin Compose. Java, Node y PostgreSQL no se instalan en el sistema.

## 3. Puesta en marcha (orden obligatorio)
1. **Preparar en el portátil**:
   - `cd backend; mvn -B -ntp -DskipTests package`, con `probar-arranque.ps1` en verde;
   - `cd frontend; pnpm build`;
   - copiar el repositorio al VPS **sin** `.postman/`, `postman/` ni datos de `ia/datos`. Se recomienda `git clone` o `git archive HEAD`: `.gitattributes` fija LF en `deploy/staging/` y en los `*.sh`. Con una copia directa de carpetas desde Windows, comprobar en el VPS que `file deploy/staging/*.sh` no indique `CRLF`.
2. **Crear el `.env`**: `cd deploy/staging; cp .env.ejemplo .env; chmod 600 .env`. Generar cada secreto en el VPS (`openssl rand -base64 32`). Nunca reutilizar contraseñas de `Incidesec_test` ni claves DPAPI del portátil.
3. **Levantar la base**: `docker compose up -d db`.
4. **Crear el esquema**: `./preparar-bd.sh`. Crea la base nueva `incidesec_staging` (desde el 2026-11-16, `docs/sql/BASE DE DATOS FINAL 48 TABLAS/` 01 y 02: 48 tablas y 36 permisos; **sin ensayar en un servidor**) y el rol `incidesec_app`. Aborta si la base ya existe; el catálogo lo verifica el propio `01_ESQUEMA_COMPLETO.sql`. Opcional, para registrar credenciales salientes (V7): generar la clave maestra en el servidor como indica `.env.ejemplo`; nunca se copia la del portátil (DPAPI).
5. **Administrador (UNA vez):**
   - en `.env`, poner `INCIDESEC_BOOTSTRAP_ENABLED=true` con dominio, nombre, correo y contraseña del administrador;
   - en `.env`, descomentar `BOOTSTRAP_DB_USER` (= `PG_SUPERUSUARIO`) y `BOOTSTRAP_DB_PASSWORD` (= su contraseña): el bootstrap necesita escribir en `permisos`. El `docker-compose.yml` no se edita;
   - ejecutar `docker compose up -d backend` y esperar el estado `healthy`;
   - `docker compose stop backend`;
   - en `.env`: **borrar** `BOOTSTRAP_DB_USER`, `BOOTSTRAP_DB_PASSWORD` y la contraseña del administrador, y poner `INCIDESEC_BOOTSTRAP_ENABLED=false`. El backend vuelve a conectarse como `incidesec_app`.
6. **Servicio completo**: `docker compose up -d` (con IA: `docker compose --profile ia up -d`, pero sin modelo la clasificación queda NO DISPONIBLE).
7. **Comprobar**:
   - `https://<dominio>/api/auth/me` responde 401;
   - el login funciona;
   - las cabeceras HSTS y CSP están presentes (`curl -I`).
8. **Parar y recuperar**:
   - `docker compose down` (conserva los volúmenes);
   - recuperar: restaurar `bd_*.dump` con `pg_restore` en una base nueva y el `archivos_*.tgz` en el volumen `datos`.
9. **Respaldos**: `./respaldo.sh` diario por cron. Incluye SHA-256, verificación con `pg_restore --list` y conserva los últimos 14. Los respaldos **no** salen del VPS sin cifrar.
10. **Actualizar** (procedimiento del 2026-11-15, **sin ensayar**):
    - `./respaldo.sh` y anotar su SHA-256;
    - conservar la imagen vigente: `docker tag incidesec-staging-backend:latest incidesec-staging-backend:anterior`;
    - traer la versión nueva del repositorio con el JAR y `frontend/dist` ya construidos y verificados (paso 1);
    - si la versión cambia el esquema: detener el backend y aplicar antes el script controlado de `backend/sql/` como propietario;
    - `docker compose build backend && docker compose up -d`; repetir las comprobaciones del paso 7.
11. **Volver atrás** (sin ensayar): `docker tag incidesec-staging-backend:anterior incidesec-staging-backend:latest && docker compose up -d backend`, y restaurar `frontend/dist` de la versión anterior. Si la actualización cambió el esquema o los datos, restaurar además el respaldo del paso 10 como indica el paso 8.

### Alternativa temporal: Cloudflare Tunnel + Access (sin abrir puertos)
1. El estudiante crea el túnel y una aplicación de **Access** con una política que admita **solo la lista explícita de correos** de los evaluadores.
2. Descomentar el servicio `tunel` y poner `CLOUDFLARE_TUNNEL_TOKEN` en `.env`.
3. En Cloudflare, apuntar el túnel a `http://web:80`.
4. Usar un Caddyfile con `http://` en lugar del dominio, porque Cloudflare termina el TLS. HSTS lo pone Cloudflare.
5. El origen público sigue siendo único: `ORIGEN_PUBLICO=https://<subdominio>`.

No se creó ningún túnel ni se modificó ningún DNS.

## 4. Cuentas y datos de demostración (diseño; **no creados**)
- **Organización:** `IncideSec Demo (datos de demostración)`, dominio `demo.incidesec.invalid`, creada por el bootstrap. La gestiona el administrador, que es el estudiante.
- **Cuentas:** tres cuentas de evaluador, creadas por el estudiante en **Usuarios** con correos que los evaluadores confirmen. Aquí no se inventa ninguno.

| Cuenta | Rol (crear en Roles) | Permisos | Excluidos |
|---|---|---|---|
| Relatora | `EVALUADOR_LECTURA` | `INCIDENTES_LEER`, `RIESGOS_LEER`, `EVIDENCIAS_LEER`, `SENALES_LEER`, `AUDITORIA_LEER`, `IA_USAR` | Gestión de usuarios, roles, seguridad, fuentes y secretos; decisiones |
| Ingeniero tutor | `EVALUADOR_OPERACION` | Los anteriores + `INCIDENTES_CREAR`, `INCIDENTES_SEGUIMIENTO`, `EVIDENCIAS_GESTIONAR`, `RIESGOS_EVALUAR`, `IA_DECIDIR` | Lo mismo que la relatora |
| Panelista | `EVALUADOR_LECTURA` | Igual que la relatora | Lo mismo |

**Reglas de las cuentas:**
- Contraseñas independientes, de 15 caracteres o más, entregadas por un canal separado del enlace.
- Cambio obligatorio en el primer acceso (Usuarios → exigir cambio).
- Desactivar las cuentas al terminar la evaluación.
- Ningún rol de evaluador incluye `ROLES_GESTIONAR`, `USUARIOS_EDITAR`, `SEGURIDAD_CONFIGURAR`, `FUENTES_GESTIONAR` ni `AGENTES_APROBAR`.
- No hay endpoints de migración ni operaciones destructivas.
- Otra organización devuelve 404.

**Datos de demostración** (los carga el estudiante desde la interfaz). Todos llevan el prefijo **`[DEMO]`** en el título y la frase «Dato de demostración, no corresponde a un hecho real» en la descripción:
1. `[DEMO] Correo que suplanta al banco solicitando la clave`, con una evidencia de texto y una evaluación de riesgo.
2. `[DEMO] Intentos fallidos repetidos de acceso remoto`, con acciones de seguimiento.
3. `[DEMO] Envío por error de una planilla a clientes`, cerrado con motivo.
4. `[DEMO] Alerta de antivirus por un adjunto`, asignado a un responsable.
5. `[DEMO] Equipo con firewall desactivado (sin explotación)`.

No hay señales reales mientras no existan Wazuh y Postfix: la bandeja de señales se mostrará vacía, y eso se dice en la guía de evaluadores. No se copian registros ni contraseñas de `Incidesec_test`.

## 5. Registros y datos sensibles
- **Rotación:** `json-file` de 10 MB × 5 por contenedor.
- **Caddy:** borra `Cookie`, `Authorization`, `X-XSRF-TOKEN` y `Set-Cookie` de sus registros.
- **Backend:** no registra contraseñas, tokens ni cuerpos de la IA (verificado en hitos anteriores).

## 6. Lista de comprobación antes de enviar el enlace
- [ ] VPS o túnel elegidos; dominio y TLS funcionando; `curl -I` muestra HSTS y CSP.
- [ ] `.env` con permisos 600 y secretos únicos; bootstrap desactivado y su contraseña borrada.
- [ ] La aplicación conectada como `incidesec_app`, no como superusuario.
- [ ] Respaldo ejecutado una vez y restaurado en una base de prueba.
- [ ] Tres cuentas de evaluador con permisos mínimos, cambio de contraseña al primer acceso y fecha de baja.
- [ ] Datos `[DEMO]` cargados; ninguna señal ni correo presentado como real.
- [ ] Prueba E2E repetida contra staging (adaptar `e2e/real.spec.ts` con `INCIDESEC_E2E_URL_BACKEND`).
- [ ] Revisión de seguridad (auditor) del entorno desplegado.
