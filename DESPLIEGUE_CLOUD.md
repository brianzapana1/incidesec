# Despliegue web de demostración (Render + Neon)

Una sola URL HTTPS que sirve el frontend React y la API Spring Boot (mismo origen: sin CORS entre dos orígenes). La base es una instalación **nueva** con el esquema congelado (49 tablas). Nexo, correo y Wazuh no se incluyen; la IA de clasificación (IA1) es un **segundo servicio opcional** (§10). La pantalla de inicio informa qué hay activo (`/api/capacidades`).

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
   **Huella estructural (solo lectura).** Compruebe que la base cloud tiene la MISMA estructura que la de referencia (Java 21 y el jar del driver PostgreSQL; ejemplo en bash):
```bash
export INCIDESEC_HUELLA_URL='jdbc:postgresql://HOST/neondb?sslmode=require' INCIDESEC_HUELLA_USER='PROPIETARIO' INCIDESEC_HUELLA_BD_NUBE=neondb
read -rs INCIDESEC_HUELLA_PASSWORD; export INCIDESEC_HUELLA_PASSWORD            # la contraseña se escribe aquí, no queda en el historial
java -cp postgresql-<version>.jar backend/tools/HuellaEsquema.java huella_cloud.txt forma
```
   La última línea `sha256=` debe ser `945f4ebb6262c9bef55986b2fd0237cd343d28cc2b256eef94158206b47f244e` (modo `forma`: el mismo SQL del repositorio da la misma estructura aunque el orden físico de columnas difiera del de `Incidesec_test`). Ejecútelo **antes** de crear el rol de aplicación y de nuevo al final: deben coincidir (el rol y sus GRANT no alteran la estructura).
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

   Opcionales: `INCIDESEC_DB_POOL` (5), `INCIDESEC_TOMCAT_THREADS` (30). Si usa el servicio de IA (§10) añada `INCIDESEC_IA_HABILITADA=true`, `INCIDESEC_IA_URL` (https) e `INCIDESEC_IA_TOKEN` (el mismo valor secreto que el servicio de IA). `render.yaml` define **dos servicios**; si no quiere el de IA todavía, elimínelo del Blueprint antes de aplicarlo.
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
- **Evaluaciones de riesgo y matriz 5×5:** `sembrar_demo.py` **no carga modelos de riesgo**. Para que los ingenieros vean la matriz, el propietario ejecuta **una vez**, como propietario de la base cloud, `deploy/cloud/neon/cargar_modelo_riesgo_demo.sql`: inserta **solo filas** (modelo `RIESGO_5X5` v1 + 25 celdas) y lo deja vigente si no hay otro. Su descripción dice «DEMOSTRACION cloud - PROPUESTA v1 NO APROBADA ni validada academicamente». Criterios P×I de 1 a 5; niveles **BAJO 1–4 · MEDIO 5–9 · ALTO 10–16 · CRITICO 17–25** (8/7/7/3 celdas), prioridades 4/3/2/1. Es idempotente y se niega en `Incidesec_test`, `incidesec_dev` e `incidesec_staging`.
```bash
psql -X -v ON_ERROR_STOP=1 -v dominio=<dominio-de-la-organización> -f deploy/cloud/neon/cargar_modelo_riesgo_demo.sql "host=HOST dbname=neondb user=PROPIETARIO sslmode=require"
```
  Probado en Windows contra una base desechable (carga, repetición sin duplicar y negativa sobre `Incidesec_test` en solo lectura). No modifica el modelo de la organización local. Ejecútelo **antes** de `sembrar_demo.py` si quiere evaluaciones de ejemplo.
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

## 10. Servicio de IA1 en la nube (FastAPI, opcional)
TF-IDF + LinearSVC como segundo servicio web de Render (`incidesec-ia`, `ia/Dockerfile`, contexto `./ia`). **Solo inferencia**: no entrena, no tiene base de datos ni datasets. Spring la llama por HTTPS con `X-Incidesec-Ia-Token`; el navegador nunca la ve ni conoce el token. Toda ruta (incluida una inexistente) responde 401 sin el token; la única sin token es `GET /salud` (`{"estado":"UP"}`, sin datos). El token debe tener 32+ caracteres o el servicio no arranca; un token inválido tarda 0,25 s en responder (frena la adivinación).

**Artefactos.** El modelo no va en la imagen ni en el repositorio. Se empaqueta en su equipo y el servicio lo descarga al arrancar:
```powershell
python deploy/cloud/ia/empaquetar_artefactos.py --correo "$env:LOCALAPPDATA\IncideSec\datos-ia\experimentos\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo" --salida paquete-ia.zip
```
Verifica el hash del manifiesto, incluye solo `manifiesto_modelo.json` y `modelo.joblib` e **imprime el SHA-256 del paquete**. Suba el `.zip` donde solo usted (y el servicio) puedan leerlo, por ejemplo un *release* de un repositorio **privado** (con un token de solo lectura de ese repositorio). El arranque (`servicio/arranque_cloud.py`) exige URL `https`, descarga con tope de 50 MB, compara el SHA-256 con el que usted fijó **en Render** (si el paquete trajera su propio hash, quien lo altere altera también el hash; `joblib` ejecuta código al cargar), acepta solo `correo/` e `incidentes/` con esos dos nombres y no reenvía el token a otro host en las redirecciones.

| Variable (servicio `incidesec-ia`) | Valor | ¿Secreta? |
|---|---|---|
| `INCIDESEC_IA_TOKEN` | cadena aleatoria de 32+ caracteres (`openssl rand -base64 36`) | **Sí** |
| `INCIDESEC_IA_ARTEFACTO_URL` | URL `https://…` del `.zip` | Sí si es privada |
| `INCIDESEC_IA_ARTEFACTO_SHA256` | el SHA-256 que imprimió el empaquetador | No |
| `INCIDESEC_IA_ARTEFACTO_TOKEN` | token de lectura del *release* privado (opcional) | **Sí** |

Estado de los modelos: **siguen en BORRADOR** también en la nube (el manifiesto lo declara). En Spring, `incidesec.correo.evaluacion.permitir-no-validado` e `incidesec.ia.clasificacion.permitir-no-validado` quedan en `false` en el perfil `cloud`: el servicio responde, pero el tratamiento automático de correo o de incidentes con un modelo no validado **no se habilita**. Sin paquete, el servicio arranca igual y `/v1/estado` informa `SIN_MODELO`.

**Medido** (Windows, Python 3.12, `requirements-cloud.txt` instalado en un entorno limpio, modelo `propio-asistido-multiclase-1`, 1 worker): carga en 1,3 s; memoria ~116 MB al arrancar y ~122 MB tras 250 solicitudes (hasta 16 simultáneas); clasificar un correo: 2–15 ms (texto de ~19 KB: 5 ms); ~560 solicitudes/s con 16 hilos. Cabe con holgura en 512 MB, por lo que **un único worker** basta. En Render el servicio duerme a los 15 min: la primera llamada tras el reposo tarda ~1 min y falla con `IA_NO_DISPONIBLE` (Spring espera 20 s en el perfil `cloud`, `INCIDESEC_IA_TIMEOUT_MS`); la siguiente funciona. Las 750 h/mes gratuitas se comparten entre los servicios del espacio de trabajo y solo cuentan mientras están despiertos; si en su cuenta ya hay otros servicios (p. ej. FITTRACK), revise el consumo antes de añadir este. **No se ejecutó `docker build`** (Docker no está instalado): la imagen se verificó instalando `requirements-cloud.txt` en un entorno limpio y arrancando el mismo código; la primera prueba real de la imagen será el build de Render. La medición en Linux/Render puede diferir.

**Spring → IA.** `INCIDESEC_IA_HABILITADA=true`, `INCIDESEC_IA_URL=https://<servicio-ia>.onrender.com`, `INCIDESEC_IA_TOKEN=<el mismo>`. La URL remota solo se acepta con `https://` y la bandera `incidesec.ia.remoto-https=true` (la activa el perfil `cloud`); en los demás perfiles se sigue exigiendo loopback.

**Medido con los candidatos de correo nuevos (2026-11-30, Windows, mismo método):** `ampliado-multiclase-3a` (modelo 11 MB, vocabulario 196.597): arranque 4,2 s, memoria 217 MB al arrancar y 224 MB tras carga concurrente, mediana 3,3 ms y p95 26 ms; `ampliado-multiclase-3b` (17 MB, vocabulario 300.000): 4,2 s, 263 → 269 MB, mediana 3,2 ms, p95 20 ms; texto de ~19 KB: 27 ms (3a) y 49 ms (3b). Ambos caben en 512 MB con margen menor que el modelo anterior (116–122 MB); la unión palabras+caracteres no se recomienda (más de 500.000 términos). Ambos son BORRADOR y su generalización entre fuentes es baja (ver informe de IA privado): **no** habilitar `permitir-no-validado` en la nube.
