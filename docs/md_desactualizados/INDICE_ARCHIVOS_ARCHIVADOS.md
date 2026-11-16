# Índice de documentos archivados

Fecha del archivado: 2026-11-16. Commit: ver tabla (columna «Commit»). Criterio y clasificación completa: [`docs/guia_tecnica/12_INVENTARIO_MARKDOWN.md`](../guia_tecnica/12_INVENTARIO_MARKDOWN.md).

Regla: se archiva solo lo que (a) tiene un sustituto vigente comprobado, (b) describe una propuesta ya aplicada o un procedimiento reemplazado y (c) no está referenciado por código, scripts, `CLAUDE.md` ni instrucciones de agentes (comprobado con `git grep`). Se movió con `git mv` y se agregó un aviso al inicio del archivo; el resto del contenido está íntegro. No se borró nada.

| Ruta original | Ruta nueva | Motivo | Sustituto canónico | Información rescatada | Referencias actualizadas | Commit |
|---|---|---|---|---|---|---|
| `docs/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` | `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` | Propuesta aplicada en `Incidesec_test` (estrategia C, D-DB-41) e implementada | `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md`, `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`, `docs/guia_tecnica/02_backend/03_integraciones_fuentes_credenciales.md` | El archivo se conserva íntegro; la guía técnica 02_backend/03 documenta el diseño final. No se migró texto adicional. | Rutas actualizadas en ESTADO_ACTUAL, DECISIONES_TECNICAS, PLAN_TRABAJO_PENDIENTE y guías de módulo | ver nota |
| `docs/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` | `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` | V5 (`agentes_wazuh`) aplicada | `docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md`, `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` | Conservado íntegro | Idem, más MATRIZ_TRAZABILIDAD e INFORME_DB_V4_V5_ADOPCION | ver nota |
| `docs/arquitectura/ANALISIS_AGENTES_WAZUH.md` | `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md` | Análisis previo que derivó en V5 | `docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md`, `docs/arquitectura/MULTIEMPRESA_WAZUH.md` | Conservado íntegro | Idem, más informes de hitos C2–C5 y D | ver nota |
| `docs/arquitectura/PRECONGELACION_MODELO_DATOS.md` | `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` | Sustituido por la línea base congelada del Esquema Académico 1.0 | `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` | Conservado íntegro | Idem, más CONSOLIDACION_FINAL, PROPUESTA_SUPERADMIN e INFORME_HITO_PRECONGELACION | ver nota |
| `docs/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md` | `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md` | Se adoptó la estrategia C en lugar de este procedimiento (estaba «PREPARADO, NO EJECUTADO») | `docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md`, `docs/pruebas/2026-11-10/INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md` | Conservado íntegro | Idem, más PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES | ver nota |

**Nota sobre «Commit»:** el commit del archivado es el de mensaje `docs(organizacion): archivar propuestas y procedimientos de V4/V5 ya aplicados`; búsquese con `git log --oneline --grep "archivar propuestas"`.

## Pendientes de revisión (conservados, no archivados)

`docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md`, `PROPUESTA_SUPERADMIN_PLATAFORMA.md`, `PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md` y `PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md`: ver [12_INVENTARIO_MARKDOWN](../guia_tecnica/12_INVENTARIO_MARKDOWN.md).
