# Instalación local de IncideSec (modo demostración)

Guía para ejecutar IncideSec desde un clon limpio en **Windows 11** o **Ubuntu 24.04**, sin dominios, credenciales ni archivos privados del autor. Todo corre en `localhost`.
El despliegue público (Caddy, Cloudflare, correo entrante por TCP 25, Wazuh) es opcional y se describe en `deploy/` y en `smtp/README.md`; no hace falta para esta guía.

> Los modelos de IA son experimentales y no están validados. El esquema de la base de datos está congelado: no se modifica, solo se instala.

> Despliegue web de demostración en la nube (Render + Neon): ver `DESPLIEGUE_CLOUD.md`.

## 1. Requisitos

| Componente | Versión verificada | Notas |
|---|---|---|
| JDK | 21 | `java -version` |
| Maven | 3.9 (probado 3.9.14) | `mvn -v` |
| Node.js + pnpm | Node 24 (probado 24.18); pnpm 11 | `node -v`, `pnpm -v` |
| Python | 3.12 | solo para el servicio de IA |
| PostgreSQL | 18 | probado en 18.3; requiere un usuario con `CREATEDB` |
| Ollama (opcional) | modelo `qwen2.5:7b-instruct` | solo para el asistente Nexo; el resto funciona sin él |

## 2. Clonar

```bash
git clone https://github.com/brianzapana1/incidesec.git
cd incidesec
```

## 3. Base de datos (esquema congelado: 49 tablas)

Cree una base **nueva y vacía** (no reutilice una base con datos). El nombre no puede ser `Incidesec_test` ni `incidesec_dev`.

```bash
createdb -U postgres incidesec_local
psql -U postgres -d incidesec_local -v ON_ERROR_STOP=1 -f "backend/sql/propuestas/BD FINAL/01_ESQUEMA_COMPLETO.sql"
psql -U postgres -d incidesec_local -v ON_ERROR_STOP=1 -f "backend/sql/propuestas/BD FINAL/02_DATOS_INICIALES.sql"
```

El primer script termina con `esquema OFICIAL validado: 49 tablas, 596 columnas, 49 PK, 126 FK, 157 indices, 33 triggers, 13 funciones`; el segundo carga 37 permisos y no crea cuentas. Si alguna cifra difiere, el script aborta.

Comprobación estructural completa (solo lectura): `java -cp <postgresql.jar> backend/tools/HuellaEsquema.java salida.txt forma` con `INCIDESEC_HUELLA_URL`, `INCIDESEC_TEST_DB_USER` e `INCIDESEC_TEST_DB_PASSWORD` apuntando a una base creada con estos scripts cuyo nombre sea `incidesec_recon_` + 8 caracteres (la herramienta solo acepta ese patrón o `Incidesec_test`). El SHA-256 de la huella en modo `forma` de una base reconstruida desde `01_ESQUEMA_COMPLETO.sql` es `945f4ebb6262c9bef55986b2fd0237cd343d28cc2b256eef94158206b47f244e`, igual al de la base de referencia del autor.

## 4. Variables de entorno

Los secretos viajan solo por variables de la sesión; no existe archivo `.env`. Plantillas sin secretos: `deploy/entorno-local.ps1.ejemplo` (PowerShell) y `deploy/entorno-local.sh.ejemplo` (bash). Cópielas **fuera del repositorio**, complete los valores y cárguelas en la terminal donde arrancará el backend.

| Variable | Para qué | Ejemplo |
|---|---|---|
| `INCIDESEC_DB_URL` / `_USER` / `_PASSWORD` | conexión a PostgreSQL | `jdbc:postgresql://localhost:5432/incidesec_local` |
| `INCIDESEC_CORS_ORIGINS` | origen del frontend | `http://localhost:5173` |
| `INCIDESEC_SESION_COOKIE_SECURE` | `false` solo en `http://localhost` | `false` |
| `INCIDESEC_SESION_MODO_LOCAL` | cookie sin prefijo `__Host-` en localhost | `true` |
| `INCIDESEC_LOGO_DIR`, `INCIDESEC_EVIDENCIAS_DIR` | carpetas privadas **absolutas y distintas**, fuera del repositorio | `/var/lib/incidesec/logos` |
| `INCIDESEC_PLATAFORMA_HABILITADA`, `INCIDESEC_PLATAFORMA_BOOTSTRAP`, `INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO`, `INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD` | crear el SUPERADMIN la primera vez (después apagar `..._BOOTSTRAP`) | `true` / `true` / su correo / una contraseña larga propia |
| `INCIDESEC_MFA_TOTP_KEY` | clave de cifrado del segundo factor (Base64 de 32 bytes aleatorios) | ver las plantillas |
| `INCIDESEC_IA_HABILITADA`, `INCIDESEC_IA_URL`, `INCIDESEC_IA_TOKEN` | servicio de IA (loopback obligatorio; token aleatorio compartido) | `true`, `http://127.0.0.1:8090` |
| `INCIDESEC_IA_PERMITIR_NO_VALIDADO` | permitir modelos BORRADOR (solo laboratorio) | `true` |

Nunca publique contraseñas, el token de IA ni claves TOTP. Lista completa y semántica: `backend/README.md` §3.

## 5. Backend

```bash
cd backend
mvn -B -ntp -DskipTests package                 # JAR ejecutable en target/backend-0.0.1-SNAPSHOT.jar
java -jar target/backend-0.0.1-SNAPSHOT.jar     # http://localhost:8080 (HTTP 401 sin sesión = arrancó bien)
```

En Windows, `backend\scripts\iniciar.cmd lab` hace lo mismo con comprobaciones (guarda la contraseña de PostgreSQL cifrada con DPAPI) y `backend\scripts\probar-arranque.ps1` verifica el arranque del JAR.

## 6. Frontend

```bash
cd frontend
pnpm install --frozen-lockfile
pnpm dev                    # http://localhost:5173 (proxy /api -> localhost:8080)
```

## 7. Servicio de IA (FastAPI)

```bash
cd ia
python3.12 -m venv .venv && . .venv/bin/activate        # Windows: py -3.12 -m venv .venv ; .venv\Scripts\Activate.ps1
pip install -r requirements-servicio.txt
python -m pytest -q                                     # 193 pruebas (2026-11-30)
export INCIDESEC_IA_TOKEN=<el mismo token que en el backend>
python -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090
```

Sin modelos entrenados, `/v1/estado` responde `SIN_MODELO` y el sistema sigue funcionando sin clasificación automática. **Los modelos no se publican** (datos privados o con licencia propia); se generan con el procedimiento de `ia/datos/propio/README.md`:

1. Descargar las fuentes públicas autorizadas (licencias CC BY / MIT en `ia/datos/manifiestos/`): SpaPhish, MeAJOR, SpearPhishMX, Phishing Email Curated Datasets (Zenodo 8339691), AIT Alert Data Set (Zenodo 8263181) y OTRF Security-Datasets. Verifique los SHA-256 publicados.
2. Construir el corpus: `python ia/datos/propio/preparar_corpus_ampliado.py --salida <carpeta> --datos <datos-ia>`; tareas de incidentes: `preparar_tareas_incidentes.py <datos-ia>`.
3. Entrenar: `python -m incidesec_ia.experimento ejecutar --config <carpeta>/config.json --salida <carpeta>/corrida_1`.
4. Apuntar el servicio al artefacto: `INCIDESEC_IA_MODELO_DIR` (incidentes) o `INCIDESEC_IA_CORREO_MODO=multiclase` con `INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR` (correo). Todo modelo nace en estado `BORRADOR`.

## 8. Servidor SMTP propio (opcional)

```bash
cd smtp
mvn -B -ntp clean verify                                  # compila y ejecuta la suite
java -jar target/incidesec-smtp-0.8.0-F8.jar --puerto=2525 --destinatarios=buzon@lab.invalid
```

Solo escucha en loopback por defecto. El tratamiento real de correo y las claves de la fuente se describen en `smtp/README.md`.

## 9. Pruebas

```bash
cd backend  && mvn -B -ntp test                    # unitarias (sin PostgreSQL)
cd frontend && pnpm exec tsc -b && pnpm lint && pnpm test
cd ia       && python -m pytest -q
```

Las pruebas de integración (`mvn -B -ntp verify -Pintegracion`) escriben datos: exigen una base llamada exactamente `Incidesec_test` creada con el mismo esquema; no las ejecute contra una base con datos propios.

## 10. Detener y recuperar

Detenga cada proceso con `Ctrl+C`. Para volver a empezar, elimine la base de demostración (`dropdb incidesec_local`) y repita el paso 3: el esquema se instala desde cero y no existen cuentas por defecto.

## 11. Verificación de esta guía (2026-11-30, clon limpio, sin las carpetas privadas del autor)

Ejecutado desde un clon temporal del repositorio: `mvn package` del backend (JAR ejecutable) y `mvn test` (447/447); `mvn clean verify` del SMTP (suite propia); `pnpm install --frozen-lockfile`, `tsc -b`, `pnpm test` (379/379) y `pnpm build`; entorno virtual Python 3.12, `pip install -r requirements-servicio.txt` y `pytest` (168/168); y `reconstruir-bd.ps1 -BdFinal` con el JAR del clon sobre una base desechable: esquema 49/596/126/157/33/13, 37 permisos, bootstrap, inicio de sesión con cookie HttpOnly, aislamiento entre organizaciones, repetición del bootstrap sin duplicados y eliminación de la base. **No verificado:** Ubuntu como sistema de compilación de esta guía, los pasos de IA 7.1 a 7.4 de extremo a extremo desde cero, `pnpm test:e2e` y el SMTP con tráfico real.

## 12. Problemas frecuentes

| Síntoma | Causa y arreglo |
|---|---|
| `no main manifest attribute` | usó el JAR ordinario; use el generado por `mvn package` (ejecutable) |
| El backend aborta al arrancar | falta una variable obligatoria (`INCIDESEC_DB_*`, `INCIDESEC_LOGO_DIR`/`INCIDESEC_EVIDENCIAS_DIR` iguales o relativos) |
| `/api/ia/*` responde 503 `IA_DESHABILITADA` | `INCIDESEC_IA_HABILITADA` no es `true` |
| `/v1/estado` informa `SIN_MODELO` | normal sin modelos entrenados (paso 7) |
| El esquema aborta con «ya tiene tablas» | la base no estaba vacía; cree otra |
