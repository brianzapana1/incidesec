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

## Compilar y probar

```bash
cd backend  && mvn -B -ntp test              # pruebas unitarias
cd frontend && pnpm install && pnpm test     # pruebas de la interfaz
cd ia       && python -m pytest tests        # pruebas del servicio de IA
```

La ejecución completa requiere PostgreSQL y las variables de entorno descritas en `backend/README.md`.

## Autor y contexto académico

**Brian Zapana** · Ingeniería de Sistemas · Universidad Católica Boliviana «San Pablo», La Paz, Bolivia.

Proyecto de grado. El sistema es un prototipo académico: no se declaran resultados de validación de los modelos de IA y su uso en producción requiere una validación previa.
