# Despliegue web de demostración (Render + Neon)

Una sola URL HTTPS que sirve el frontend React y la API Spring Boot (mismo origen: sin CORS entre dos orígenes). La base es una instalación **nueva** con el esquema congelado (49 tablas). No incluye IA, Nexo, correo ni Wazuh: la pantalla de inicio lo informa (`/api/capacidades`).

> Estado de esta guía (2026-11-30): el código, el JAR y el perfil `cloud` se **ejecutaron en Windows** contra una base PostgreSQL desechable. **No se ejecutó `docker build`** (Docker no está instalado en el equipo de desarrollo) y **no se ha desplegado** nada en Render ni en Neon: las cuentas y sus credenciales las crea el propietario.

## 1. Qué se desplegará

| Pieza | Dónde | Plan |
|---|---|---|
| Aplicación (React + API) | Render, servicio web con `Dockerfile` | Free |
| PostgreSQL 17 o 18 | Neon, proyecto nuevo e independiente | Free |
| Código | GitHub (`render.yaml`, `Dockerfile`) | — |

Límites vigentes consultados en la documentación oficial el 2026-11-30 (pueden cambiar; verifique antes de depender de ellos):
- **Render Free:** el servicio se **duerme tras 15 minutos sin tráfico** y tarda cerca de **1 minuto** en despertar; 750 horas de instancia al mes; **sin disco persistente** (los archivos locales se pierden al reiniciar o redesplegar); **bloquea el tráfico saliente a los puertos 25, 465 y 587** (SMTP).
- **Neon Free:** 1 GB de almacenamiento por proyecto, 100 CU-horas de cómputo al mes, el cómputo se suspende a los 5 minutos de inactividad (la primera consulta tarda en despertarlo) y 5 GB de transferencia.

No se contrata ni activa ningún plan de pago. Si se agotan los límites, el servicio se suspende; no hay cobro automático mientras no se agregue un método de pago.

## 2. Consecuencias que conviene conocer
- **OTP/avisos por correo y recuperación por correo no funcionan** en Render Free (SMTP saliente bloqueado). El segundo factor **TOTP sí funciona** (no usa correo). Si una cuenta exige código por correo, el bloqueo es visible; no hay mecanismo de evasión.
- **Evidencias y logotipos son temporales** (`ALMACEN_EVIDENCIAS = EFIMERO`): se pierden al reiniciar. La pantalla de inicio lo muestra.
- **Primera visita lenta:** servicio dormido (~1 min) y base suspendida (unos segundos). La sonda `/api/salud` no toca la base, para no despertarla en cada comprobación.
- Los datos de demostración deben ser sintéticos o sanitizados (ver §7).

## 3. Neon (PostgreSQL)
1. Cree una cuenta en neon.com e inicie sesión (usted, no yo).
2. **New project** → nombre `incidesec-demo` → **PostgreSQL 17 o 18** → región cercana a la de Render. Base por defecto `neondb`.
3. Copie desde **Connect** (no la pegue en chats ni en Git):
   - Host **directo** (sin `-pooler`) → será `HOST`.
   - Usuario del propietario y su contraseña → `PROPIETARIO` y `CLAVE_PROPIETARIO`.
4. Desde una terminal con `psql` instalado, en la raíz del repositorio clonado, instale el esquema congelado:
```bash
export PGSSLMODE=require
psql "host=HOST dbname=neondb user=PROPIETARIO password=CLAVE_PROPIETARIO" -v ON_ERROR_STOP=1 -f "backend/sql/propuestas/BD FINAL/01_ESQUEMA_COMPLETO.sql"
psql "host=HOST dbname=neondb user=PROPIETARIO password=CLAVE_PROPIETARIO" -v ON_ERROR_STOP=1 -f "backend/sql/propuestas/BD FINAL/02_DATOS_INICIALES.sql"
```
   Salida esperada: `esquema OFICIAL validado: 49 tablas, 596 columnas, 49 PK, 126 FK, 157 indices, 33 triggers, 13 funciones` y `Datos iniciales cargados: 37 permisos`. Si la base ya tiene tablas, el primer script aborta (no sobrescribe).
5. Cree el rol de aplicación con privilegios mínimos **sin añadir triggers** (no use `backend/sql/mantenimiento/06_ROL_APLICACION.sql` aquí: crea un trigger y la estructura dejaría de ser la congelada):
```bash
( echo "\\set app_pwd 'CLAVE_APP_LARGA_Y_ALEATORIA'"; echo "\\i deploy/cloud/neon/rol_aplicacion_sin_triggers.sql" ) | psql -X -v ON_ERROR_STOP=1 "host=HOST dbname=neondb user=PROPIETARIO password=CLAVE_PROPIETARIO sslmode=require"
```
   Salida esperada: `neondb | 49 | 37 | 33`.
6. Para la aplicación use el rol `incidesec_app` con la **conexión directa** y TLS: `jdbc:postgresql://HOST/neondb?sslmode=require`.
   - Conexión directa y no `-pooler`: la aplicación usa bloqueos de transacción y sentencias preparadas del driver; el pooler en modo transacción es una alternativa **no probada** aquí.
   - El pool JDBC del perfil `cloud` es de 5 conexiones máximo (`INCIDESEC_DB_POOL`).

## 4. Render
1. Cree una cuenta en render.com (GitHub como método de inicio de sesión está bien) y autorice el repositorio.
2. **New → Blueprint** → elija este repositorio: Render lee `render.yaml` (servicio `incidesec-demo`, plan `free`, `healthCheckPath: /api/salud`).
3. Render pedirá los valores marcados `sync: false`. Introdúzcalos en el panel (nunca en Git):

| Variable | Valor | ¿Secreta? |
|---|---|---|
| `INCIDESEC_DB_URL` | `jdbc:postgresql://HOST/neondb?sslmode=require` | No |
| `INCIDESEC_DB_USER` | `incidesec_app` | No |
| `INCIDESEC_DB_PASSWORD` | `CLAVE_APP_LARGA_Y_ALEATORIA` | **Sí** |
| `INCIDESEC_CORS_ORIGINS` | `https://<su-servicio>.onrender.com` (la URL exacta que Render asigne; se puede corregir tras el primer despliegue) | No |
| `INCIDESEC_PLATAFORMA_URL_PUBLICA` | la misma URL `https://…` | No |
| `INCIDESEC_MFA_TOTP_KEY` | Base64 de 32 bytes aleatorios (`openssl rand -base64 32`) | **Sí** |

   Opcionales: `INCIDESEC_DB_POOL` (5), `INCIDESEC_TOMCAT_THREADS` (30).
4. **Primer arranque con administrador inicial** (una sola vez): agregue temporalmente `INCIDESEC_BOOTSTRAP_ENABLED=true`, `INCIDESEC_BOOTSTRAP_ORG_NOMBRE`, `INCIDESEC_BOOTSTRAP_ORG_DOMINIO`, `INCIDESEC_BOOTSTRAP_ADMIN_CORREO` e `INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD` (contraseña larga propia). Tras comprobar el acceso, **elimine** `INCIDESEC_BOOTSTRAP_ENABLED` y la contraseña del panel. Repetir el bootstrap no cambia la contraseña ni duplica al administrador.
5. Cuentas para evaluadores: créelas desde la interfaz (administración de usuarios) con el rol de menor alcance que sirva a la evaluación; **no comparta** la cuenta administradora ni el SUPERADMIN, y entregue las contraseñas por un canal privado.

## 5. Comprobaciones de éxito
```bash
URL=https://<su-servicio>.onrender.com
curl -s $URL/api/salud                                  # {"estado":"UP"}
curl -sI $URL/ | grep -i -E "HTTP/|content-security|strict-transport"   # 200, CSP y HSTS
curl -s -o /dev/null -w "%{http_code}\n" $URL/riesgos/perfil           # 200 (recarga directa de una ruta de la SPA)
curl -s $URL/api/auth/me                                # 401 JSON NO_AUTENTICADO (nunca HTML)
```
Luego inicie sesión en el navegador: debe verse el panel «Capacidades de este despliegue» con IA, Nexo, correo y Wazuh como «No incluido».

## 6. Medido en Windows con el perfil `cloud` (JAR real, base PostgreSQL desechable con el esquema congelado)
- JAR 57,7 MB (incluye 12 archivos estáticos, 1,3 MB). Arranque de Spring: ~7,3 s.
- Con `-Xmx256m -XX:MaxMetaspaceSize=128m -XX:+UseSerialGC`: memoria residente ~272 MB en reposo y ~276 MB tras iniciar sesión y 80 solicitudes; latencia media de `/api/auth/me` 2 ms en local. Cabe en una instancia de 512 MB (dato del proveedor no verificado en esta consulta).
- Con el rol mínimo `incidesec_app`: inicio de sesión (200) y alta de un incidente (201) con auditoría escrita; sin permiso `TRUNCATE` sobre la auditoría.
- Rutas SPA devuelven `index.html`; archivos con extensión inexistentes y `/api/**` inexistente **no** caen en la SPA; los recursos `/assets/*` salen con caché inmutable.

## 7. Datos de demostración (sintéticos)
Con el administrador ya creado (paso 4) y la aplicación en marcha, `deploy/cloud/sembrar_demo.py` crea por la API pública (sin tocar la base ni su estructura): dos roles de menor alcance (`EVALUADOR_LECTURA` solo `*_LEER`; `EVALUADOR_OPERATIVO` lectura + registrar/seguir incidentes + evaluar riesgo), N cuentas de evaluador con contraseña aleatoria y 8 incidentes «[DEMO]» en distintos estados con seguimientos. Es idempotente y tiene `--simular`.
```bash
export INCIDESEC_DEMO_ADMIN_PASSWORD='<contraseña del administrador>'     # por variable, no por argumento
python deploy/cloud/sembrar_demo.py --url https://<su-servicio>.onrender.com --dominio <dominio-de-la-organización> --correo-admin <correo-del-administrador> --evaluadores 2 --salida ~/credenciales-incidesec
```
Las contraseñas de los evaluadores quedan en `credenciales-demo.txt` (modo 600) **fuera del repositorio** (el script se niega a escribir dentro de él) y no se imprimen. En su primer inicio de sesión la aplicación exige cambiarla (la sesión no tiene permisos hasta entonces): entregue las credenciales por un canal privado. Verificado en Windows contra una base desechable: roles, 2 usuarios, 8 incidentes y repetición sin duplicados; un evaluador no puede crear roles (403).
- **Evaluaciones de riesgo y matriz 5×5:** el script **no carga ni inventa modelos de riesgo** (los criterios y umbrales de `backend/sql/riesgos/R01_...PROPUESTO.sql` son una propuesta sin aprobar). Sin modelo vigente, Riesgos muestra «sin modelo». Si el propietario aprueba cargar R01 en la base cloud, es un `INSERT` de datos (sin cambio de estructura) y el script crea entonces las evaluaciones de ejemplo.
- No exporte ni copie sesiones, contraseñas, secretos TOTP, credenciales de fuentes, claves SMTP ni credenciales de Wazuh de ninguna otra base.

## 8. Actualizar, revertir y detener
- **Actualizar:** `git push` y, en Render, *Manual Deploy → Deploy latest commit* (`autoDeploy: false`).
- **Revertir:** en Render, *Rollback* a un despliegue anterior. El esquema no cambia con la aplicación.
- **Detener:** en Render, *Suspend Service*. Para borrar datos, elimine el proyecto Neon.

## 9. Solución de problemas
| Síntoma | Causa y arreglo |
|---|---|
| El servicio no arranca: «origen no permitido» | `INCIDESEC_CORS_ORIGINS` debe ser `https://dominio` exacto, sin ruta ni `*` |
| Inicio de sesión rechazado desde el navegador | la URL pública y `INCIDESEC_CORS_ORIGINS` no coinciden (la API valida el origen) |
| Error de conexión a la base | URL con `?sslmode=require`; usuario `incidesec_app`; base despertando (reintente) |
| `esquema ... ya tiene tablas` | la base no estaba vacía: cree otra |
| Primera página tarda ~1 min | servicio dormido (plan gratuito) |
| No llegan códigos por correo | SMTP saliente bloqueado en Render Free (§2) |
