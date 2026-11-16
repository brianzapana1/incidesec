# Guía técnica de IncideSec — índice general

Guía para abrir una clase de IncideSec, seguir sus dependencias y entender qué ocurre con los datos desde la interfaz hasta PostgreSQL y de regreso. Creada el 2026-11-16. Reglas: el **código y las pruebas** mandan; esta guía distingue *implementado*, *probado* y *validado*; las discrepancias entre código y documentos se registran en [13_COBERTURA_Y_ACTUALIZACION](13_COBERTURA_Y_ACTUALIZACION.md).

## Cómo leerla

1. Empezar por [01_ARQUITECTURA_GENERAL](01_ARQUITECTURA_GENERAL.md) (árbol comentado y capas).
2. Para seguir un caso de uso: el documento del dominio → su diagrama → las clases citadas con ruta y método.
3. Para seguridad transversal: [04_SEGURIDAD](04_SEGURIDAD.md).

## Documentos

| N.º | Documento | Contenido |
|---|---|---|
| 01 | [Arquitectura general](01_ARQUITECTURA_GENERAL.md) | Capas, árbol del repositorio, módulos, flujo extremo a extremo |
| 02 | [Backend 01 · Seguridad y autenticación](02_backend/01_seguridad_autenticacion.md) | Login, sesiones, CSRF, RBAC, MFA, auditoría, bootstrap |
| 02 | [Backend 02 · Organizaciones, plataforma, usuarios](02_backend/02_organizaciones_plataforma_usuarios.md) | SUPERADMIN, invitaciones, configuración de organización |
| 02 | [Backend 03 · Fuentes y credenciales](02_backend/03_integraciones_fuentes_credenciales.md) | Fuentes, clave de API, cifrado AES-GCM (V7), anti-SSRF |
| 02 | [Backend 04 · Wazuh, agentes, ingesta, señales](02_backend/04_wazuh_agentes_ingesta_senales.md) | Sondeo, normalización, deduplicación, bandeja |
| 02 | [Backend 05 · Incidentes y evidencias](02_backend/05_incidentes_evidencias_acciones.md) | Máquina de estados, historial, adjuntos privados |
| 02 | [Backend 06 · Riesgos, notificaciones, auditoría](02_backend/06_riesgos_notificaciones_auditoria.md) | Cálculo del riesgo, avisos, auditoría |
| 03 | [Frontend](03_FRONTEND.md) | React/TS/Vite, features, flujos de pantalla |
| 04 | [Seguridad](04_SEGURIDAD.md) | Mapa de controles, implementado vs pendiente |
| 05 | [Base de datos](05_BASE_DE_DATOS.md) | Esquema 47 tablas, migraciones, entidades, triggers |
| 06 | [Wazuh](06_WAZUH.md) | Explicación desde cero e integración |
| 07 | [Gateway SMTP A/B/C](07_GATEWAY_SMTP.md) | Postfix+Rspamd+adaptador; **pendiente crítico abierto** |
| 08 | [IA clasificadora](08_IA_CLASIFICADORA.md) | Ciclo supervisado de principio a fin |
| 09 | [Nexo](09_NEXO.md) | Asistente conversacional contextual |
| 10 | [Riesgos, incidentes y notificaciones](10_RIESGOS_INCIDENTES_NOTIFICACIONES.md) | Recorrido punta a punta |
| 11 | [Despliegue y operación](11_DESPLIEGUE_Y_OPERACION.md) | Arranque, staging, CI, Go/No-Go |
| 12 | [Inventario de Markdown](12_INVENTARIO_MARKDOWN.md) | Clasificación de todos los `.md` |
| 13 | [Cobertura y guía de actualización](13_COBERTURA_Y_ACTUALIZACION.md) | Qué cubre, discrepancias, cómo mantener |

## Documentos de continuidad (no se duplican aquí)

`docs/estado/ESTADO_ACTUAL.md`, `DECISIONES_TECNICAS.md`, `HANDOFF_FABLE_52_INCIDESEC.md`, `PLAN_TRABAJO_PENDIENTE.md`, `PLAN_MAESTRO_INCIDESEC_SMTP_IA_BD.md`; guías de módulo previas en `docs/arquitectura/GUIA_COMPLETA_*.md`; documentos archivados en [`../md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`](../md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md).

## Estado resumido (a 2026-11-16)

| Dominio | Estado según código y evidencias registradas |
|---|---|
| Autenticación, sesiones, RBAC, auditoría | Implementado y probado (laboratorio) |
| MFA TOTP / OTP por correo | Implementado y probado en laboratorio; apagado por defecto; sin decisión para producción |
| Fuentes, credenciales cifradas, ingesta | Implementado y probado con simuladores |
| Wazuh real | **No validado** de extremo a extremo (sondeo real nunca observado según el handoff) |
| Gateway SMTP | Ingesta probada; Postfix/Rspamd no instalados; **colisión de identidad propuesta/acción efectiva abierta** |
| Incidentes, evidencias, riesgos | Implementado y probado; riesgo sin modelo aprobado en ninguna organización |
| Notificaciones | Parcial: solo avisos de tipo `OTRA` por señales |
| Clasificador IA | Sin modelo validado (ver 08) |
| Nexo | Implementado y probado con simulación y Qwen local; sin validación humana en navegador (ver 09) |
| Producción | NO-GO (6 bloqueantes, ver 11) |
