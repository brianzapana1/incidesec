# EXPLICACION — Índice de la documentación profunda

> **Actualización (2026-11-19).** La documentación profunda del backend se organiza ahora por módulos en [`../MODULOS/00_INDICE_MODULOS.md`](../MODULOS/00_INDICE_MODULOS.md). El primer bloque, en curso, es `MODULOS/01_SEGURIDAD/`. La tabla siguiente se conserva como plan histórico de la fase 1.

Esta carpeta contendrá la explicación **archivo por archivo** de IncideSec, por lotes. En la fase 1 (2026-11-19) solo existe este índice: **todavía no hay explicaciones de archivos**, para no inventar contenido no estudiado. Las subcarpetas se crearán al empezar cada lote.

## Estructura prevista (refleja carpetas reales)

| Subcarpeta | Alcance real | Archivos fuente (inventario 01) | Lote | Estado |
|---|---|---|---|---|
| `backend/bd/` | 48 tablas + V9, una ficha por tabla | `01_ESQUEMA_COMPLETO.sql`, `V8`, `V9` | 2 (con el SQL de reconstrucción) | Pendiente |
| `backend/seguridad/` | 70 clases: sesión, CSRF, RBAC, MFA, auditoría, bootstrap | `backend/src/main/java/.../seguridad/**` | 3 | Pendiente |
| `backend/incidentes/`, `evidencias/`, `riesgos/`, `senales/` | Núcleo de negocio | 23 clases | 4 | Pendiente |
| `backend/integraciones/` | 53 clases: fuentes, colector, Wazuh, políticas, órdenes, contenido | `integraciones/**` | 5 | Pendiente |
| `backend/agentes/`, `notificaciones/`, `organizaciones/`, `plataforma/` | Módulos de soporte | 29 clases | 6 | Pendiente |
| `backend/ia/` | `ChatService`, `ProveedorLlm`, `IaService`, `ClienteIa`, `Redactor` | 14 clases | 7 | Pendiente |
| `backend/config_y_scripts/` | `application*.properties`, `pom.xml`, `backend/scripts/*.ps1` | — | 3 | Pendiente |
| `backend/pruebas/` | 65 `*Test` y 55 `*IT` | `backend/src/test/**` | transversal | Pendiente |
| `frontend/` | `app/`, `shared/`, 17 `features/`, `i18n/`, `e2e/` | 191 + 17 archivos | 8 | Pendiente |
| `gateway/` | DNS/MX, SMTP, Postfix (colas, HOLD, `postsuper`, `postqueue`), milter, Rspamd, Lua, adaptador, systemd, Cloudflare; caso `18814410FD` | 16 archivos | 9 (atención especial, §14 del encargo) | Pendiente |
| `ia/` | TF-IDF + LinearSVC, corpus, métricas, FastAPI, Nexo y Ollama | 47 archivos | 10 | Pendiente |
| `deploy/` | Demo en Windows (Caddy, cloudflared), staging Docker | 12 archivos | 11 | Pendiente |
| `postman/` | `backend/postman/` (colección y entorno) | 2 archivos | 11 | Pendiente |
| `docs/` | Guía de cómo está organizada la documentación existente | — | 12 | Pendiente |

## Plantilla obligatoria por archivo (encargo §13)

1. Identificación: ruta, nombre, extensión, lenguaje, módulo, capa y responsabilidad.
2. Problema que resuelve.
3. Dependencias: imports, librerías, clases y servicios externos.
4. Entradas y salidas: quién lo llama, parámetros, retorno, a quién llama y efectos.
5. Contenido interno por bloques atómicos, sin «el resto es similar».
6. Seguridad.
7. Persistencia: tabla, operación SQL y transacción.
8. Pruebas: cuáles, si usan mocks, si hay integración real y sus límites.
9. Flujo en diagrama Mermaid.
10. Alternativas técnicas, distinguiendo hechos documentados de análisis.
11. Defensa: cómo explicarlo en voz alta y de 3 a 5 preguntas con respuesta.

## Prioridad de lectura

Usar la columna «Prioridad» de `../01_INVENTARIO_COMPLETO.md` (Alta primero) y el orden de lotes de la tabla anterior.
