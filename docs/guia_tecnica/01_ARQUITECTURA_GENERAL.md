# 01. Arquitectura general de IncideSec

> Alcance: visión de conjunto verificada contra el árbol real del repositorio (2026-11-16). El detalle de cada módulo está en los documentos enlazados; aquí no se repite.
> Regla de lectura: el **código y las pruebas** determinan qué está implementado; los documentos de `docs/estado/` registran decisiones y antecedentes.

## 1. Propósito

IncideSec es un sistema web de registro, evaluación de riesgo y seguimiento trazable de incidentes tecnológicos de seguridad para MYPES y PYMES bolivianas. Recibe señales (alertas de Wazuh y eventos de un gateway de correo), permite convertirlas en incidentes, evaluarlos con un modelo de riesgo calculado por el backend, adjuntar evidencias privadas y dar seguimiento auditable. Incluye un asistente de IA (Nexo) y un clasificador supervisado en desarrollo.

## 2. Arquitectura lógica

Monolito modular en capas con API REST *stateless* respecto a la lógica de negocio (la sesión es una cookie opaca validada en base de datos en cada petición).

```mermaid
flowchart TD
    U[Usuario en navegador] --> FE[Frontend React + TypeScript + Vite<br/>frontend/src]
    FE -->|HTTPS, cookie HttpOnly + X-XSRF-TOKEN<br/>/api/**| BE[Backend Spring Boot 4.1.2 / Java 21<br/>backend/src/main/java/com/incidesec/backend]
    BE -->|JPA / JDBC| PG[(PostgreSQL)]
    BE -->|HTTP local| IA[Servicio IA FastAPI opcional<br/>ia/servicio/app.py]
    BE -->|HTTP| LLM[Proveedor LLM de Nexo<br/>ia/ProveedorLlm]
    BE -->|API REST, sondeo programado| WZ[Wazuh Manager / Indexer]
    GW[Gateway SMTP: Postfix + Rspamd + adaptador<br/>gateway/adaptador/incidesec_adaptador.py] -->|POST /api/ingesta/correo| BE
    BE -->|SMTP saliente OTP y avisos| SMTP[Servidor SMTP]
```

Dentro del backend cada módulo repite la misma estructura de capas:

```mermaid
flowchart TD
    C["web (Controller + web/dto records)<br/>valida entrada, @PreAuthorize"] --> S["servicio<br/>lógica transaccional, organización efectiva de la sesión"]
    S --> R["repositorio (JPA/JDBC)"]
    R --> E["entidad"]
    E --> T[(Tabla PostgreSQL)]
    SEG["seguridad<br/>cookie de sesión → autenticación"] -.-> C
```

Las entidades nunca salen por la API; los DTO son `record`. La organización efectiva sale siempre de la sesión, nunca del cliente; un recurso de otra organización responde 404.

## 3. Árbol comentado del repositorio

Se omiten `node_modules`, `target`, `dist` y directorios generados.

```text
InsideSec/
├─ CLAUDE.md                     Reglas permanentes del repositorio (para Claude Code y colaboradores)
├─ .claude/                      agents/ (auditor, documentador, pruebas) y rules/git-workflow.md
├─ .github/workflows/ci.yml      CI preparado (backend test+package, frontend tsc/lint/test/build, gateway); sin remoto, no ejecutado
├─ .gitleaks.toml                Reglas de detección de secretos
├─ backend/                      Spring Boot 4.1.2, Java 21, Maven (pom.xml, mvnw)
│  ├─ src/main/java/com/incidesec/backend/
│  │  ├─ BackendApplication.java, Planificador.java
│  │  ├─ seguridad/              Autenticación, sesiones, RBAC, MFA (seguridad/mfa), config, auditoría de acceso (70 archivos)
│  │  ├─ organizaciones/         Configuración de organización, logo
│  │  ├─ plataforma/             SUPERADMIN, invitaciones, inscripción, plataforma Wazuh
│  │  ├─ incidentes/             Incidentes, estados, seguimiento
│  │  ├─ riesgos/                Evaluación de riesgo
│  │  ├─ evidencias/             Evidencias y adjuntos privados
│  │  ├─ integraciones/          Fuentes, credenciales cifradas, ingesta, Wazuh pull, correo (37 archivos)
│  │  ├─ senales/                Bandeja, revisión y asociación a incidentes
│  │  ├─ agentes/                Registro de agentes Wazuh
│  │  ├─ notificaciones/         Notificaciones internas y avisos por correo
│  │  └─ ia/                     Asistencia IA y chat Nexo (backend)
│  ├─ src/main/resources/        application*.properties, db/migration (V1–V3), ia/*.json
│  ├─ src/test/                  Pruebas *Test (unitarias) y *IT (integración, etiqueta integration)
│  ├─ sql/                       Scripts controlados (propuestas V4–V7, riesgos, organización, reconstrucción); nunca los ejecuta la app
│  ├─ scripts/                   iniciar.cmd/.ps1, probar-arranque.ps1, aplicar-v6-v7.ps1, mfa-lab.ps1, jar.ps1, etc.
│  ├─ postman/                   Colección y entorno Postman
│  └─ tools/VerificarEsquema.java
├─ frontend/                     React 19, TypeScript ~6.0, Vite 8, pnpm, TanStack Query, zod, Vitest, Playwright
│  ├─ src/app/                   routes.tsx, providers.tsx, guards.tsx, queryClient.ts, layouts/
│  ├─ src/features/<x>/          api, components, hooks, pages, schemas (admin, agentes, auth, cuenta, evidencias,
│  │                             fuentes, ia, incidents, mfa, notificaciones, organizacion, plataforma, riesgos,
│  │                             seguridad, senales, shell)
│  ├─ src/shared/                api (http.ts), components, lib, theme, ui
│  ├─ src/i18n/ · src/styles/    Textos es/en y tokens de color
│  └─ e2e/                       Pruebas Playwright
├─ gateway/                      Adaptador Python (stdlib) Postfix/Rspamd → IncideSec, con pruebas sintéticas
├─ ia/                           Componente IA en Python (incidesec_ia/, servicio/ FastAPI, tests/, datos/ manifiestos)
├─ deploy/staging/               docker-compose, Caddyfile, Dockerfiles, preparar-bd.sh, respaldo.sh (staging privado preparado)
├─ docs/                         estado/, arquitectura/, academico/, ia/, integraciones/, despliegue/, notificaciones/,
│                                pruebas/, sql/, desarrollo/ y esta guía en guia_tecnica/
└─ INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/   Carpeta sin versionar ajena a esta guía (no se toca)
```

Dependencias principales (de `backend/pom.xml` y `frontend/package.json`): backend con `spring-boot-starter-{webmvc,security,data-jpa,validation,mail,flyway}`; frontend con `react`, `@tanstack/react-query`, `zod`, `vite`, `vitest`.

## 4. Módulos y estado

El estado detallado y vigente está en `docs/estado/ESTADO_ACTUAL.md` y, para esta guía, en cada documento enlazado. Esta tabla solo orienta.

| Dominio | Paquete / carpeta | Documento |
|---|---|---|
| Autenticación, sesiones, RBAC, MFA | `seguridad` | [02_backend/01](02_backend/01_seguridad_autenticacion.md), [04_SEGURIDAD](04_SEGURIDAD.md) |
| Organizaciones, SUPERADMIN, invitaciones | `organizaciones`, `plataforma` | [02_backend/02](02_backend/02_organizaciones_plataforma_usuarios.md) |
| Fuentes y credenciales | `integraciones` | [02_backend/03](02_backend/03_integraciones_fuentes_credenciales.md) |
| Wazuh, agentes, ingesta, señales | `integraciones`, `agentes`, `senales` | [02_backend/04](02_backend/04_wazuh_agentes_ingesta_senales.md), [06_WAZUH](06_WAZUH.md) |
| Incidentes y evidencias | `incidentes`, `evidencias` | [02_backend/05](02_backend/05_incidentes_evidencias_acciones.md) |
| Riesgos, notificaciones, auditoría | `riesgos`, `notificaciones` | [02_backend/06](02_backend/06_riesgos_notificaciones_auditoria.md), [10](10_RIESGOS_INCIDENTES_NOTIFICACIONES.md) |
| Gateway SMTP | `gateway/` + `integraciones` | [07_GATEWAY_SMTP](07_GATEWAY_SMTP.md) |
| IA clasificadora | `ia/` (Python) | [08_IA_CLASIFICADORA](08_IA_CLASIFICADORA.md) |
| Nexo | `backend/.../ia`, `frontend/.../ia` | [09_NEXO](09_NEXO.md) |
| Base de datos | `db/migration`, `backend/sql` | [05_BASE_DE_DATOS](05_BASE_DE_DATOS.md) |
| Frontend | `frontend/` | [03_FRONTEND](03_FRONTEND.md) |
| Despliegue y operación | `deploy/`, `backend/scripts` | [11_DESPLIEGUE_Y_OPERACION](11_DESPLIEGUE_Y_OPERACION.md) |

## 5. Flujo de datos extremo a extremo (resumen)

1. Wazuh o el gateway entregan eventos a IncideSec (sondeo `SondeoWazuhProgramado` o `POST /api/ingesta/correo`).
2. La ingesta normaliza, deduplica y guarda **señales** por organización.
3. Un usuario con permisos revisa la bandeja y asocia señales a un **incidente**.
4. El backend calcula el **riesgo** (el frontend solo lo muestra) y registra evidencias y acciones.
5. Cada operación relevante se **audita** y puede generar **notificaciones**.
6. Nexo y el clasificador ofrecen **sugerencias** que un usuario con `IA_DECIDIR` acepta, modifica o rechaza.

## 6. Convenciones transversales

- Seguridad por capas: autenticación y autorización siempre en backend (`@PreAuthorize`); los permisos en la interfaz son solo comodidad.
- Secretos solo por variables de entorno de la sesión; no existe archivo `.env` en desarrollo.
- Bases: `incidesec_dev` (sin escrituras de prueba) e `Incidesec_test` (única base de pruebas); guardas `GuardiaBdPruebas` y `PerfilTestGuard`.
- Pruebas: unitarias `mvn -B -ntp test`; integración `mvn -B -ntp verify -Pintegracion`; frontend `pnpm test`; arranque real `backend\scripts\probar-arranque.ps1`.

## 7. Estado real, limitaciones y próximos pasos

- Estado real: ver `docs/estado/ESTADO_ACTUAL.md` (§0.S3 al 2026-11-15). Distinguir siempre diseñado / implementado / probado / validado.
- Limitaciones: el CI está preparado pero no ejecutado (no hay remoto); el staging está preparado pero no publicado; Wazuh real y gateway real no están validados de extremo a extremo (ver [06](06_WAZUH.md) y [07](07_GATEWAY_SMTP.md)).
- Próximos pasos: seguir [00_INDICE](00_INDICE.md) y la guía de actualización en [13_COBERTURA_Y_ACTUALIZACION](13_COBERTURA_Y_ACTUALIZACION.md).
