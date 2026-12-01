<div align="center">

# IncideSec

**Registro, evaluación de riesgo y seguimiento trazable de incidentes tecnológicos de seguridad para MYPES y PYMES bolivianas.**

![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React-TypeScript-61DAFB?style=flat-square&logo=react&logoColor=black)
![Vite](https://img.shields.io/badge/Vite-pnpm-646CFF?style=flat-square&logo=vite&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![Python](https://img.shields.io/badge/Python-3.12-3776AB?style=flat-square&logo=python&logoColor=white)
![FastAPI](https://img.shields.io/badge/FastAPI-009688?style=flat-square&logo=fastapi&logoColor=white)
![scikit-learn](https://img.shields.io/badge/scikit--learn-F7931E?style=flat-square&logo=scikitlearn&logoColor=white)
![Ollama](https://img.shields.io/badge/Ollama-Qwen-000000?style=flat-square&logo=ollama&logoColor=white)
![Wazuh](https://img.shields.io/badge/Wazuh-005571?style=flat-square&logo=wazuh&logoColor=white)
![Cloudflare](https://img.shields.io/badge/Cloudflare-F38020?style=flat-square&logo=cloudflare&logoColor=white)
![Caddy](https://img.shields.io/badge/Caddy-1F88C0?style=flat-square&logo=caddy&logoColor=white)

</div>

> Proyecto de grado en desarrollo. Los componentes de inteligencia artificial son **experimentales**: sus modelos aún no están validados y así se indica en la propia interfaz.

## Propósito

Muchas micro, pequeñas y medianas empresas bolivianas no cuentan con un equipo de seguridad ni con una herramienta que les permita registrar, priorizar y dar seguimiento a lo que ocurre: un correo de phishing, una alerta del antivirus, un equipo comprometido. IncideSec reúne esas señales en un solo lugar, ayuda a evaluar su riesgo con criterios consistentes y conserva un historial trazable de lo que se decidió, quién lo decidió y con qué evidencia.

## Características principales

| Capacidad | Descripción |
|---|---|
| **Correo electrónico** | Servidor SMTP propio que recibe el correo, lo somete a una evaluación previa a la entrega y aplica la política de cada organización (entregar, retener, bloquear). |
| **Wazuh y Microsoft Defender** | Recolección de alertas desde Wazuh, incluidos los eventos de Microsoft Defender que Wazuh reenvía, normalizadas como señales. |
| **Gestión de incidentes** | Ciclo de vida del incidente, asociación de señales, seguimiento y notificaciones. |
| **Evaluación de riesgo** | Matriz de riesgo por incidente calculada por el backend con reglas explícitas. |
| **Trazabilidad y evidencias** | Auditoría de las operaciones y evidencias privadas, con validación de los archivos recibidos. |
| **Multiempresa** | Cada organización ve únicamente su información; administración de usuarios, roles y permisos por organización. |
| **Asistencia con IA** | Clasificación, incidentes similares, resúmenes y un asistente conversacional (Nexo). |

## Inteligencia artificial

| Componente | Técnica | Uso |
|---|---|---|
| Clasificador de correo | TF-IDF + LinearSVC (scikit-learn) | Clasifica cada mensaje como legítimo, spam o phishing, o se abstiene cuando no hay certeza. |
| Clasificador de incidentes | TF-IDF + LinearSVC | Sugiere una categoría para un incidente o señal. |
| Incidentes similares | TF-IDF y similitud del coseno | Recupera antecedentes parecidos para apoyar el análisis. |
| **Nexo** | LLM local con Ollama y Qwen | Explica decisiones, resume y responde consultas con el contexto del propio sistema. |

**Quién decide qué**

- **Correo (medidas automáticas).** La clasificación estadística alimenta un motor determinista que aplica reglas técnicas y políticas de la organización. Ante una abstención, un fallo o un modelo no validado, el mensaje **no se entrega**. Nexo solo *explica* la decisión después; no puede cambiarla.
- **Incidentes (confirmación humana).** La IA únicamente *sugiere*. Una persona acepta, modifica o rechaza cada sugerencia, y queda registrada.

## Arquitectura

Monolito modular en capas con API REST, acompañado de componentes especializados que se ejecutan por separado.

```mermaid
flowchart LR
    U([Personal de la organización]) --> CF[Cloudflare]
    CF --> CD[Caddy]
    CD --> FE[Frontend<br/>React + TypeScript]
    CD --> BE

    subgraph NUCLEO[" "]
        BE[Backend<br/>Spring Boot · monolito modular]
        DB[(PostgreSQL)]
        BE <--> DB
    end

    MAIL([Correo entrante]) --> SMTP[Servidor SMTP propio]
    SMTP <-->|evaluación previa a la entrega| BE
    WZ[Wazuh<br/>incluye Microsoft Defender] -->|alertas| BE
    BE <--> IA[FastAPI<br/>TF-IDF + LinearSVC]
    BE <--> NX[Nexo<br/>Ollama + Qwen]
```

Módulos del backend: `seguridad`, `organizaciones`, `incidentes`, `senales`, `riesgos`, `evidencias`, `integraciones`, `agentes`, `notificaciones` e `ia`. Cada uno separa controladores, servicios, repositorios y DTO; las entidades nunca salen por la API.

## Tecnologías

| Capa | Tecnologías |
|---|---|
| Backend | Java 21, Spring Boot, Spring Security, JDBC/JPA |
| Frontend | React, TypeScript, Vite, pnpm |
| Datos | PostgreSQL |
| IA | Python, FastAPI, scikit-learn, Ollama, Qwen |
| Integraciones | Servidor SMTP propio (Java), Wazuh, Rspamd y Postfix (gateway opcional) |
| Despliegue | Caddy, Cloudflare |

## Estructura del repositorio

```text
backend/    API REST (Spring Boot), migraciones SQL controladas, pruebas y colección Postman
frontend/   Interfaz web (React + TypeScript)
ia/         Servicio FastAPI, entrenamiento y evaluación de modelos
smtp/       Servidor SMTP propio y sus guiones de validación
gateway/    Adaptador para Postfix y Rspamd
deploy/     Configuración de despliegue (Caddy)
.github/    Integración continua
```

## Seguridad

- **Control de acceso** por roles y permisos finos, verificados en el backend en cada petición.
- **Aislamiento organizacional:** la organización efectiva sale siempre de la sesión, nunca del cliente; un recurso ajeno responde como inexistente.
- **Autenticación multifactor** con TOTP, sesión opaca en cookie `HttpOnly` y protección CSRF.
- **Auditoría** de las operaciones relevantes.
- **Evidencias privadas** con validación de tipo y contenido, sin exposición pública.
- **Secretos** solo por variables de entorno; claves de API almacenadas como huella.

## Requisitos

**Obligatorios para la aplicación web** (versiones con las que se probó; otras no están verificadas):

| Componente | Versión | Comprobar |
|---|---|---|
| JDK | 21 (21.0.9) | `java -version` |
| Maven | 3.9 (3.9.14) | `mvn -v` |
| PostgreSQL | 18 (18.3), usuario con `CREATEDB` | `psql --version` |
| Node.js y pnpm | Node 24 (24.18.0), pnpm 11 (11.3.0) | `node -v`, `pnpm -v` |

**Opcionales** (cada uno habilita un modo; sin ellos el resto funciona):

| Componente | Versión | Para qué |
|---|---|---|
| Python | 3.12 (3.12.10) | servicio de IA (FastAPI + scikit-learn) |
| Ollama + modelo `qwen2.5:7b-instruct` | Ollama 0.40.16 | asistente Nexo y explicaciones; el modelo ocupa varios GB de VRAM o RAM |
| Servidor SMTP propio | JDK 21 y Maven (carpeta `smtp/`) | recepción de correo |
| Wazuh 4.14 | Ubuntu 24.04 | alertas y eventos de Microsoft Defender |

Los modelos de IA **no se publican** (datos privados o con licencia propia): sin ellos `GET /v1/estado` responde `SIN_MODELO` y no hay clasificación automática. Cómo generarlos: `INSTALACION.md` §7.

## Inicio rápido (aplicación web básica, sin IA, SMTP ni Wazuh)

Desde la raíz del clon. La lista completa de variables está en `INSTALACION.md` §4.

```bash
# 1. Clonar
git clone https://github.com/brianzapana1/incidesec.git && cd incidesec

# 2. Base nueva y vacía (no uses una con datos). Windows: psql.exe y createdb.exe en el PATH.
createdb -U postgres incidesec_local
psql -U postgres -d incidesec_local -v ON_ERROR_STOP=1 -f "backend/sql/propuestas/BD FINAL/01_ESQUEMA_COMPLETO.sql"   # 49 tablas
psql -U postgres -d incidesec_local -v ON_ERROR_STOP=1 -f "backend/sql/propuestas/BD FINAL/02_DATOS_INICIALES.sql"     # 37 permisos, sin cuentas
```

```bash
# 3. Variables: copia la plantilla FUERA del repositorio, complétala y cárgala en la terminal del backend
cp deploy/entorno-local.sh.ejemplo ~/entorno-local.sh && nano ~/entorno-local.sh && . ~/entorno-local.sh
```

```powershell
# 3 (Windows, PowerShell)
Copy-Item deploy\entorno-local.ps1.ejemplo $HOME\entorno-local.ps1 ; notepad $HOME\entorno-local.ps1 ; . $HOME\entorno-local.ps1
```

La plantilla crea el administrador inicial (SUPERADMIN) con `INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO` y `_PASSWORD`, que eliges tú: no existen cuentas por defecto. Tras el primer arranque pon `INCIDESEC_PLATAFORMA_BOOTSTRAP=false`.

```bash
# 4. Backend (desde backend/, con las variables cargadas)
cd backend && mvn -B -ntp -DskipTests package && java -jar target/backend-0.0.1-SNAPSHOT.jar     # http://localhost:8080
```

```bash
# 5. Frontend (otra terminal, desde la raíz del clon)
cd frontend && pnpm install --frozen-lockfile && pnpm dev                                       # http://localhost:5173
```

Abre `http://localhost:5173` e inicia sesión con el correo y la contraseña del paso 3. El SUPERADMIN crea las organizaciones y sus administradores por invitación.

### Servicio de IA y Nexo (opcional)

```bash
# FastAPI, desde la raíz del clon (Windows: py -3.12 -m venv .venv ; .venv\Scripts\Activate.ps1)
cd ia && python3.12 -m venv .venv && . .venv/bin/activate && pip install -r requirements-servicio.txt
export INCIDESEC_IA_TOKEN="$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')"     # el mismo valor en el backend
python -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090

# Nexo: Ollama local con el modelo
ollama pull qwen2.5:7b-instruct
```

Antes de arrancar el backend: `INCIDESEC_IA_HABILITADA=true`, `INCIDESEC_IA_URL=http://127.0.0.1:8090`, `INCIDESEC_IA_TOKEN` (igual que arriba) y, para Nexo, `INCIDESEC_LLM_HABILITADO=true` e `INCIDESEC_LLM_MODELO=qwen2.5:7b-instruct` (URL por defecto `http://127.0.0.1:11434/v1`; Ollama no debe exponerse a Internet). Los modelos BORRADOR exigen además `INCIDESEC_IA_PERMITIR_NO_VALIDADO=true` y solo son para laboratorio.

## Modos de ejecución

| Modo | Necesita | Funciona sin |
|---|---|---|
| Aplicación web básica (incidentes, riesgo, evidencias, usuarios, organizaciones) | PostgreSQL, backend, frontend | IA, Ollama, SMTP, Wazuh |
| IA1 (clasificar correo, incidentes similares, resúmenes) | lo anterior + FastAPI y, para clasificar, un modelo entrenado | Ollama, SMTP, Wazuh |
| Nexo (asistente y explicación de decisiones) | lo anterior + Ollama con `qwen2.5:7b-instruct` | SMTP, Wazuh |
| Correo entrante (evaluación previa a la entrega) | backend + `smtp/` + fuente de correo configurada; IA1 para clasificar | Wazuh |
| Wazuh y Defender | Wazuh en Ubuntu y una fuente WAZUH PULL | SMTP |
| Laboratorio completo (Windows) | todo lo anterior; `backend\scripts\f8-arrancar-real.ps1` | — |
| Nube de demostración | Render y Neon; ver `DESPLIEGUE_CLOUD.md` | Ollama, SMTP y Wazuh locales |

Una decisión de correo nunca depende de Nexo: IA1 clasifica, el motor determinista decide y Nexo solo explica.

## Comprobaciones

| Servicio | Puerto | Cómo saber que arrancó |
|---|---|---|
| PostgreSQL | 5432 | `psql -U postgres -d incidesec_local -c "select count(*) from permisos"` devuelve 37 |
| Backend | 8080 | `curl -i http://localhost:8080/api/auth/me` devuelve `401` (sin sesión) |
| Frontend | 5173 | abrir `http://localhost:5173` |
| FastAPI | 8090 | `curl http://127.0.0.1:8090/salud` devuelve `200`; `/v1/estado` exige la cabecera `X-Incidesec-Ia-Token` |
| Ollama | 11434 | `curl http://127.0.0.1:11434/api/tags` lista `qwen2.5:7b-instruct` |
| SMTP propio | 2525 | ver `smtp/README.md` |

Detener: `Ctrl+C` en cada terminal. Reinicio limpio: `dropdb incidesec_local` y repetir el paso 2.

## Pruebas

| Qué | Comando (carpeta) | Requiere |
|---|---|---|
| Backend, unitarias | `mvn -B -ntp test` (`backend/`) | solo Java |
| Backend, integración | `mvn -B -ntp verify -Pintegracion` (`backend/`) | base desechable con el esquema; **escribe datos**: nunca contra una base operativa |
| Frontend | `pnpm exec tsc -b && pnpm lint && pnpm test` (`frontend/`) | solo Node |
| IA | `python -m pytest -q` (`ia/`) | venv con `requirements-servicio.txt` |
| SMTP | `mvn -B -ntp clean verify` (`smtp/`) | solo Java |
| Playwright (extremo a extremo) | `pnpm test:e2e` (`frontend/`) | backend en marcha con cuentas de prueba; en Windows, `backend\scripts\newman-aislado.ps1 -Totp -Playwright` crea un backend aislado; ver `frontend/README.md` |
| Newman (API) | `backend\scripts\newman-aislado.ps1` (Windows, desde `backend/`) | PostgreSQL con `CREATEDB`; crea y borra una base desechable; colección en `backend/postman/` |

Las guardas de las pruebas de integración solo aceptan una base llamada `Incidesec_test` o `incidesec_recon_` + 8 caracteres; rechazan cualquier otra.

## Solución de problemas

| Síntoma | Causa y arreglo |
|---|---|
| `Port 8080 was already in use` | otro proceso lo usa: `netstat -ano \| findstr :8080` (Windows) o `ss -ltnp \| grep 8080` (Linux); ciérralo o cambia `SERVER_PORT` |
| El backend aborta al arrancar | falta una variable obligatoria (`INCIDESEC_DB_*`; `INCIDESEC_LOGO_DIR` y `INCIDESEC_EVIDENCIAS_DIR` absolutas y distintas) |
| Base inaccesible o `password authentication failed` | `INCIDESEC_DB_URL/_USER/_PASSWORD` incorrectos o PostgreSQL apagado; prueba con `psql` |
| El esquema aborta con «ya tiene tablas» | la base no estaba vacía: crea otra |
| Inicio de sesión rechazado en `localhost` | faltan `INCIDESEC_SESION_COOKIE_SECURE=false` e `INCIDESEC_SESION_MODO_LOCAL=true` (solo en `http://localhost`) |
| `/api/ia/*` responde 503 `IA_DESHABILITADA` | `INCIDESEC_IA_HABILITADA` no es `true` |
| `/v1/estado` informa `SIN_MODELO` | normal sin modelos entrenados |
| Nexo no responde | Ollama apagado (`ollama serve`), modelo sin descargar (`ollama pull qwen2.5:7b-instruct`) o `INCIDESEC_LLM_HABILITADO` distinto de `true` |
| `ModuleNotFoundError` en Python | venv sin activar o sin `pip install -r requirements-servicio.txt` |
| `no main manifest attribute` | usaste el JAR ordinario; usa el que genera `mvn package` |
| `OutOfMemoryError` o procesos terminados | Qwen, Spring y PostgreSQL a la vez necesitan RAM: arranca solo los modos que uses y no ejecutes varias suites a la vez |
| Error de compilación | confirma JDK 21 (`java -version`) y Maven 3.9 |

## Documentación complementaria

- [`INSTALACION.md`](INSTALACION.md): instalación local completa, variables y entrenamiento de IA.
- [`DESPLIEGUE_CLOUD.md`](DESPLIEGUE_CLOUD.md): demostración en Render y Neon.
- [`backend/README.md`](backend/README.md) y [`backend/postman/README.md`](backend/postman/README.md): backend, variables y colección Postman.
- [`frontend/README.md`](frontend/README.md): interfaz y pruebas de extremo a extremo.
- [`ia/README.md`](ia/README.md) y [`ia/datos/propio/README.md`](ia/datos/propio/README.md): servicio y entrenamiento de IA.
- [`smtp/README.md`](smtp/README.md) y [`gateway/README.md`](gateway/README.md): servidor SMTP propio y adaptador Postfix/Rspamd.
- [`deploy/wazuh/README.md`](deploy/wazuh/README.md): Wazuh en Ubuntu y conexión con IncideSec.
- [`deploy/entorno-local.sh.ejemplo`](deploy/entorno-local.sh.ejemplo) y [`deploy/entorno-local.ps1.ejemplo`](deploy/entorno-local.ps1.ejemplo): variables de ejemplo sin secretos.

## Autor y contexto académico

**Brian Zapana** · Ingeniería de Sistemas · Universidad Católica Boliviana «San Pablo», La Paz, Bolivia.

