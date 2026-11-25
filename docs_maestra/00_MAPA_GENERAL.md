# 00 — Mapa general de IncideSec

Auditoría documental del 2026-11-19. Rama `feat/gateway-smtp-control`, HEAD `2fd509b`. Solo lectura: no se modificó código, bases de datos ni servicios.

Documentos de esta carpeta:

| Archivo | Contenido |
|---|---|
| `00_MAPA_GENERAL.md` | Este mapa |
| `01_INVENTARIO_COMPLETO.md` | 675 archivos fuente y de configuración, uno por fila |
| `02_BASE_DATOS_AUDITORIA_INICIAL.md` | 48 tablas, V8 y V9, inconsistencias y plan de reconstrucción |
| `03_ESTADO_Y_DECISIONES_VIGENTES.md` | Estado vigente, decisiones e implicaciones académicas |
| `04_ARQUITECTURA_MONOLITO_MODULAR.md` | Módulos, capas, dependencias y defensa |
| `05_TRAZABILIDAD_DOCUMENTAL_ESTADO.md` | Inventario y cobertura de lectura de `docs/estado/`, contradicciones |
| `EXPLICACION/00_INDICE.md` | Plan de la documentación profunda por archivo (fase 1; sustituido para el backend por `MODULOS/`) |
| `MODULOS/00_INDICE_MODULOS.md` | Documentación por módulos (fase 2). Seguridad (70/70 archivos) y Organizaciones (9/9 archivos, 78/78 métodos), Plataforma (10/10 archivos, 99/99 métodos) e Integraciones (53/53 archivos, 462/462 métodos), los tres del 2026-11-24, documentados; el resto, pendiente. |
| `ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` | Hallazgos de arquitectura priorizados y plan de corrección (sin aplicar) |
| `ARQUITECTURA/INCIDESEC_PLAN_MAESTRO_SMTP_PROPIO_UBUNTU_F0_F9_2026-11-21_v2.md` | Plan maestro pedagógico F0–F9 del servidor SMTP propio, **versión 2.0 vigente**, redactado por ChatGPT; incorporado sin cambios el 2026-11-24 (SHA-256 `ac331a50…2fded`). La versión 1 (2026-11-20) se conserva sin versionar en `Ubuntu/`. Claude documenta el código real en `MODULOS/18_SERVIDOR_SMTP_PROPIO/` |
| `INFRAESTRUCTURA_GIT/00_INDICE.md` | Conceptos de Git, consolidación en `main` del 2026-11-21 y plan del repositorio privado (push no ejecutado) |

## A. Introducción

- **Propósito:** sistema web para registrar, evaluar el riesgo y seguir de forma trazable los incidentes tecnológicos de seguridad de MYPES y PYMES bolivianas.
- **Problema:** las pequeñas organizaciones reciben alertas dispersas (correo sospechoso, alertas del antivirus o de Wazuh) sin un registro común, sin priorización y sin historial auditable.
- **Fuentes de datos:**
  1. el gateway de correo entrante (Postfix + Rspamd, con el adaptador de IncideSec);
  2. las alertas de Wazuh, consultadas en solo lectura;
  3. el registro manual de personas autorizadas.
- **Idea central:** lo que llega se convierte en una **señal** (pendiente de revisión), nunca en un incidente automático. Una persona decide asociarla a un incidente.
- **Funciones:** organizaciones aisladas, usuarios, roles y 37 permisos, MFA, señales, incidentes, matriz de riesgo 5×5, evidencias privadas con SHA-256, auditoría append-only, notificaciones, políticas de correo, retención y liberación de correos, clasificador IA (experimental) y el asistente Nexo.

## B. Árbol del repositorio (compacto, real)

```text
InsideSec/
├── CLAUDE.md                  reglas permanentes del repositorio
├── .gitattributes .gitignore .gitleaks.toml
├── .claude/                   agents/ (auditor, documentador, pruebas), rules/git-workflow.md
├── .github/workflows/ci.yml   CI preparada; no corre (sin remoto)
├── backend/                   Spring Boot 4.1.2, Java 21, Maven (397 archivos)
│   ├── pom.xml
│   ├── src/main/java/com/incidesec/backend/
│   │   ├── BackendApplication.java   Planificador.java
│   │   └── agentes/ evidencias/ ia/ incidentes/ integraciones/ notificaciones/
│   │       organizaciones/ plataforma/ riesgos/ seguridad/ senales/
│   ├── src/main/resources/    application{,-test,-staging}.properties, db/migration (V1-V3, Flyway apagado), ia/
│   ├── src/test/java/         65 *Test + 55 *IT
│   ├── sql/                   V35/V36, propuestas/ (V4-V9), reconstruccion/, riesgos/, organizacion/
│   ├── scripts/               iniciar.cmd|ps1, probar-arranque.ps1, reconstruir-bd.ps1, mfa-lab.ps1, ...
│   ├── config/                local.example.psd1 (local.psd1 ignorado por Git)
│   └── postman/               colección y entorno sin secretos
├── frontend/                  React 19 + TypeScript 6 + Vite 8 + Tailwind 4, pnpm (210 archivos)
│   ├── src/{app,features/<17>,shared,i18n,styles,test}   main.tsx
│   └── e2e/                   Playwright (humo, real, mfa-totp, asistente, plataforma)
├── gateway/                   Se ejecuta en Ubuntu, no en el backend (16 archivos)
│   ├── adaptador/             incidesec_adaptador.py (+ test_adaptador.py)
│   ├── rspamd/                incidesec_politicas.lua, local.d/{actions.conf,metadata_exporter.conf}
│   ├── scripts/               incidesec-postsuper, incidesec-postcat, instalar-*.sh, activar-ordenes.sh
│   └── simulacion/            ciclo_simulado.py
├── ia/                        Python 3.12, scikit-learn 1.5.2, FastAPI 0.115.5 (59 archivos)
│   ├── incidesec_ia/          entrenar, evaluar, experimento, corpus/, anotacion, recuperar, resumir
│   ├── servicio/app.py        servicio auxiliar 127.0.0.1:8090
│   └── tests/
├── deploy/
│   ├── demo-windows/          iniciar-demo.ps1, preparar-bd.ps1, aplicar-v9-staging.ps1, Caddyfile, cloudflared
│   └── staging/               docker-compose.yml, Dockerfiles, Caddyfile, preparar-bd.sh, respaldo.sh
├── docs/                      352 archivos (estado/, arquitectura/, guia_tecnica/, pruebas/, sql/, ia/, academico/, ...)
├── docs_maestra/              (esta auditoría)
├── INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/   sin versionar (H-10 pendiente)
├── postman/  .postman/        sin versionar (los crea la app Postman)
```

## C. Carpetas principales

| Carpeta | Propósito | Tecnología | Entrada | Salida | Relación | Archivos clave |
|---|---|---|---|---|---|---|
| `backend/` | Núcleo: API REST, reglas, seguridad y persistencia | Java 21, Spring Boot 4.1.2 (webmvc, security, data-jpa, validation, mail, flyway), PostgreSQL | HTTP de React, del gateway y de Postman; respuestas de Wazuh, Ollama y FastAPI | JSON, filas en PostgreSQL, correos salientes | Lo consumen `frontend/` y `gateway/`; usa `ia/` | `BackendApplication.java`, `seguridad/config/SecurityConfig.java`, `application.properties` |
| `frontend/` | Interfaz web | React 19, TS 6, Vite 8, TanStack Query, react-hook-form + zod, i18next, Tailwind 4 | Acciones del usuario | Peticiones a `/api` | Depende del contrato REST del backend | `src/main.tsx`, `src/app/routes.tsx`, `src/shared/api/http.ts` |
| `gateway/` | Código que IncideSec instala **en el servidor de correo** | Python 3 (solo biblioteca estándar), Lua (Rspamd), sh/bash, systemd | Registro de Postfix y JSON de Rspamd | Eventos, confirmaciones y resultados hacia `/api/ingesta/*` | Habla con el backend; actúa sobre Postfix y Rspamd | `adaptador/incidesec_adaptador.py`, `rspamd/incidesec_politicas.lua` |
| `ia/` | Clasificador de texto (TF-IDF + LinearSVC), similares, resumen y experimentos | Python 3.12, scikit-learn, FastAPI | Texto de incidentes (desde el backend) | Propuesta de clase o abstención | Lo llama `backend/.../ia/servicio/ClienteIa.java` | `incidesec_ia/entrenar.py`, `servicio/app.py` |
| `deploy/` | Arranque de la demo en Windows y staging con Docker | PowerShell, Caddy, cloudflared, Docker Compose | JAR, `frontend/dist` | Servicio publicado detrás de Cloudflare | Usa `backend/` y `frontend/` | `demo-windows/iniciar-demo.ps1`, `demo-windows/Caddyfile` |
| `docs/` | Documentación viva y académica | Markdown, SQL, PlantUML | — | — | La referencia `CLAUDE.md` | `docs/estado/*`, `docs/guia_tecnica/00_INDICE.md` |

Las 15 preguntas por carpeta de la sección 12 del encargo (qué es, qué riesgos tiene, qué pasaría si faltara, cómo explicarla…) se responderán en `EXPLICACION/<carpeta>/README.md` (fase 2).

## D. Arquitectura general

```mermaid
flowchart LR
  U[Usuario<br/>navegador] -->|HTTPS| CF[Cloudflare Access + Tunnel<br/>app.mayecy.com]
  CF --> CA[Caddy 127.0.0.1:8088<br/>estático + proxy /api]
  CA --> BE[Backend Spring Boot<br/>monolito modular :8080]
  BE --> PG[(PostgreSQL<br/>incidesec_staging / Incidesec_test)]
  BE -->|loopback :8090| PY[FastAPI clasificador<br/>TF-IDF + LinearSVC]
  BE -->|loopback :11434| OL[Ollama<br/>qwen2.5:7b-instruct]
  BE -->|HTTPS, IP fijada| WZ[Wazuh Indexer :9200 / Manager :55000<br/>VM Azure vía Tailscale]
  GW[Gateway Ubuntu<br/>Postfix + Rspamd + adaptador] -->|HTTPS + X-Incidesec-Api-Key<br/>gateway-api.mayecy.com| CF
  BE -->|SMTP saliente| SM[Proveedor SMTP<br/>OTP y avisos]
```

Las URL y los puertos salen de `ESTADO_ACTUAL.md` §0.S15, §0.WZ y §0.S20 y de `application.properties`. Que la demo esté publicada **no consta como validado**.

## E. Puntos de entrada

| Componente | Punto de entrada |
|---|---|
| Backend | `backend/src/main/java/com/incidesec/backend/BackendApplication.java` (`@SpringBootApplication`) |
| Tareas programadas | `backend/src/main/java/com/incidesec/backend/Planificador.java` (`incidesec.planificador.habilitado`) |
| Seguridad | `backend/.../seguridad/config/SecurityConfig.java`; `integraciones/config/ColectorSecurityConfig` (colector) |
| Configuración | `backend/src/main/resources/application.properties`, `application-test.properties`, `application-staging.properties` |
| Frontend | `frontend/src/main.tsx` → `src/app/providers.tsx` → `src/app/routes.tsx` (23 rutas) |
| Cliente HTTP | `frontend/src/shared/api/http.ts` |
| Gateway | `gateway/adaptador/incidesec_adaptador.py`, subcomandos `postfix`, `escuchar`, `enviar`, `politicas` y `ordenes`; unidades systemd `incidesec-ingesta-{postfix,rspamd,enviar}`, `incidesec-politicas` e `incidesec-ordenes` (`.service`/`.timer`) |
| Rspamd | `gateway/rspamd/incidesec_politicas.lua` |
| IA (servicio) | `ia/servicio/app.py` (`uvicorn servicio.app:app --host 127.0.0.1 --port 8090`) |
| IA (entrenamiento) | `ia/incidesec_ia/entrenar.py`, `experimento.py`, `evaluar.py` |
| Nexo | `backend/.../ia/servicio/ChatService.java`, `ProveedorLlm` (Ollama) |
| Wazuh | `backend/.../integraciones/servicio/WazuhPullService.java`, `SondeoWazuhProgramado.java` |
| Scripts | `backend/scripts/iniciar.cmd dev\|lab`, `probar-arranque.ps1`, `reconstruir-bd.ps1`; `deploy/demo-windows/iniciar-demo.ps1` |

## F. Estado de implementación (resumen)

La matriz completa está en `03_ESTADO_Y_DECISIONES_VIGENTES.md` §3. En una línea:
- Casi todo está **implementado y probado automáticamente** (387 unitarias, 445 de integración y 371 de Vitest según el estado del 2026-11-18).
- Se apoyó en infraestructura real en estos casos: el HOLD de Postfix en Azure (evidencia manual), Qwen real en pruebas de integración y, posiblemente, el piloto de Wazuh (contradicción C5).
- **No validados:** el flujo completo de liberación hasta el buzón, el clasificador multiclase, la calidad de Nexo, la matriz 5×5 con umbrales, la usabilidad, staging y producción (NO-GO).

## G. Riesgos para mantener, comprender o justificar

1. `integraciones` (53 clases) mezcla Wazuh y correo (`04` §4).
2. Tres ciclos entre módulos (`agentes ↔ integraciones`, `seguridad ↔ organizaciones` y `seguridad ↔ plataforma`; corregido el 2026-11-19) y acceso SQL a tablas ajenas.
3. Solo 12 entidades JPA: la validación del esquema al arrancar cubre poco; si falta V9, el fallo aparece en tiempo de ejecución.
4. La documentación de estado es muy extensa y tiene cabeceras desactualizadas (`05` §5).
5. El gateway depende de detalles de Postfix y Rspamd no confirmados en la documentación oficial (`HANDOFF_OPUS.md` tarea 2).
6. Las cifras de IA son fáciles de citar mal: el 0,924 es exploratorio y binario.
7. Muchos pasos necesitan acciones manuales en la VM y en Cloudflare, sin registro automático.

## H. Caso real del correo `18814410FD` (análisis preliminar)

Lo que dice el código:
- Al liberar, el adaptador (`ordenes`) comprueba la cola con `postqueue -j` y ejecuta `sudo -n /usr/local/sbin/incidesec-postsuper liberar <cola>`.
- Ese envoltorio ejecuta **solo** `/usr/sbin/postsuper -H <cola>` (`gateway/scripts/incidesec-postsuper`).
- **No ejecuta `postqueue -i`** ni ninguna orden para forzar el reintento.

**Hipótesis (por verificar con los logs y con la página de manual `postsuper(1)` de la versión instalada, Postfix 3.8.6):**
- `postsuper -H` saca el mensaje de la cola *hold*, y en ese momento Postfix registra «released from hold».
- Según la documentación de Postfix, el mensaje no se entrega en ese instante: queda en una cola que el gestor `qmgr` revisa periódicamente (los reintentos se rigen por parámetros como `queue_run_delay`).
- `postqueue -i <cola>` pide un intento inmediato de ese mensaje, y eso coincide con que llegara al ejecutarlo.

En la fase del gateway se distinguirá retención → liberación del HOLD → espera en cola → reintento → entrega LMTP/local → `status=sent` → visualización IMAP. **Sin los logs no se afirma la causa.** El caso no figura en ningún documento del repositorio (contradicción C10).

## I. Ruta de aprendizaje recomendada

1. **Conceptos:** monolito modular y capas (`04` §1); HTTP/REST, cookies y CSRF.
2. **Seguir una petición de punta a punta:** el login. React `features/auth/api` → `AuthController` → `AuthService` → `EmisorSesion` → `sesiones` → `SesionCookieFilter` en la siguiente petición.
3. **Datos:** leer `02_BASE_DATOS_AUDITORIA_INICIAL.md` y el diccionario `docs/academico/esquema_1_0/`.
4. **Núcleo de negocio:** señales → incidentes → riesgos → evidencias.
5. **Integraciones:** primero Wazuh (más simple, solo lectura); después el correo: ingesta → políticas → órdenes → contenido.
6. **IA:** separar el entrenamiento (`ia/incidesec_ia`) de la inferencia (`ia/servicio`) y del LLM (Nexo).
7. **Operación:** `backend/scripts/iniciar.ps1`, `deploy/demo-windows/iniciar-demo.ps1` y los respaldos.
8. **Defensa:** las preguntas de `04` §9 y las implicaciones de `03` §8.
