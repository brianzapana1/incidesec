# 12. Inventario y clasificación de Markdown

> Generado el 2026-11-16 a partir de `git ls-files '*.md'` (170 archivos fuera de `docs/guia_tecnica/`, que son nuevos y canónicos). La clasificación se basó en la ruta, el título, la línea de estado de cada documento y la comprobación de referencias; **no** se descartó ningún documento por tener fecha antigua. Los informes fechados de `docs/pruebas/AAAA-MM-DD/` son evidencia académica reproducible (histórico relevante), no obsoletos.

## Categorías

| Categoría | Criterio |
|---|---|
| CANÓNICO / VIGENTE | Fuente actual de estado, decisiones, guía de módulo, procedimiento o evidencia en uso |
| VIGENTE, NECESITA ACTUALIZACIÓN | Útil, pero con cifras o estado que ya cambió |
| HISTÓRICO RELEVANTE | Evidencia, informe de hito o antecedente que conserva valor académico o de decisión |
| OBSOLETO O DUPLICADO (archivado) | Sustituido por otro documento y movido a `docs/md_desactualizados/` con trazabilidad |
| REQUIERE REVISIÓN | Duda real: se conserva en su sitio hasta que el usuario o una revisión decida |

## Resumen

| Categoría | Archivos |
|---|---|
| CANÓNICO / VIGENTE | 97 |
| VIGENTE, NECESITA ACTUALIZACIÓN | 2 |
| HISTÓRICO RELEVANTE | 61 |
| OBSOLETO O DUPLICADO (archivado) | 6 (5 documentos + su índice) |
| REQUIERE REVISIÓN | 4 |

Limitación: la clasificación de los documentos de `docs/ia/` y de los informes de `docs/pruebas/` se hizo por grupo (ruta y título), no leyendo cada uno completo. Los 4 documentos de "REQUIERE REVISIÓN" no se archivaron por tener referencias vivas (`CLAUDE.md`, agentes, ESTADO_ACTUAL) o porque su sustituto no está comprobado.

## Regla de archivado aplicada

Archivados solo documentos con sustituto verificado y propuestas ya aplicadas: se comprobó el sustituto, se actualizaron **todas** las referencias por ruta (menciones entre comillas en 19 documentos; no existían enlaces Markdown ni referencias desde código, scripts o `CLAUDE.md`), se movieron con `git mv` y se registraron en [`../md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`](../md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md). Los archivos de continuidad, decisiones, evidencias y seguridad no se movieron.

## Documentos de la guía técnica (nuevos)

Ver [00_INDICE.md](00_INDICE.md): todos son CANÓNICOS.

## Inventario por archivo

| Archivo | Categoría | Nota |
|---|---|---|
| `.claude/agents/auditor-incidesec.md` | CANÓNICO / VIGENTE | Reglas/instrucciones de agentes o Git. |
| `.claude/agents/documentador-incidesec.md` | CANÓNICO / VIGENTE | Reglas/instrucciones de agentes o Git. |
| `.claude/agents/pruebas-incidesec.md` | CANÓNICO / VIGENTE | Reglas/instrucciones de agentes o Git. |
| `.claude/rules/git-workflow.md` | CANÓNICO / VIGENTE | Reglas/instrucciones de agentes o Git. |
| `CLAUDE.md` | CANÓNICO / VIGENTE | Reglas permanentes; se amplió con la referencia a la guía técnica. |
| `backend/README.md` | CANÓNICO / VIGENTE |  |
| `backend/postman/README.md` | CANÓNICO / VIGENTE |  |
| `backend/sql/README.md` | VIGENTE, NECESITA ACTUALIZACIÓN | Mantiene cifras antiguas (34/39 tablas); vigente 47 (ver guía técnica 05). |
| `backend/sql/reconstruccion/00_INSTRUCCIONES.md` | CANÓNICO / VIGENTE |  |
| `backend/sql/riesgos/README.md` | CANÓNICO / VIGENTE |  |
| `docs/academico/MATRIZ_TRAZABILIDAD.md` | CANÓNICO / VIGENTE | Trazabilidad requisitos-código. |
| `docs/academico/PROPUESTA_MODELO_RIESGO.md` | CANÓNICO / VIGENTE | Propuesta pendiente de aprobación (no es modelo validado). |
| `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` | CANÓNICO / VIGENTE | Solo cambia por decisión académica confirmada. |
| `docs/academico/TEXTO_ENTIDADES_35_39.md` | HISTÓRICO RELEVANTE | Texto académico de entidades 35-39; el diccionario de 47 tablas lo supera. |
| `docs/academico/diccionario_entidades_40_41/LEEME.md` | HISTÓRICO RELEVANTE | Diccionario 40-41 definitivo, absorbido por el de 47 tablas. |
| `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` | CANÓNICO / VIGENTE | Diccionario técnico vigente. |
| `docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` | REQUIERE REVISIÓN | Cabecera previa al Esquema 1.0 (47 tablas); contrastar con ESQUEMA_ACADEMICO_1_0 antes de decidir. |
| `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md` | CANÓNICO / VIGENTE | Decisión del gateway. |
| `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` | CANÓNICO / VIGENTE | Línea base congelada del esquema. |
| `docs/arquitectura/ESTRATEGIA_FLYWAY.md` | CANÓNICO / VIGENTE | Flyway preparado y apagado. |
| `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` | CANÓNICO / VIGENTE | Guía. |
| `docs/arquitectura/GUIA_BASE_DATOS_RECONSTRUCCION.md` | CANÓNICO / VIGENTE | Guía de reconstrucción desde cero, datos maestros y primer acceso (2026-11-16; verificada con `reconstruir-bd.ps1`). Sustituye a `backend/sql/reconstruccion/00_INSTRUCCIONES.md`, que queda como historial. |
| `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` | CANÓNICO / VIGENTE | Validación manual del gateway en Azure y preparación de Cloudflare (2026-11-16; PREPARADA, NO EJECUTADA). |
| `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md` | CANÓNICO / VIGENTE | Guía de módulo. |
| `docs/arquitectura/GUIA_FRONTEND_AUTENTICACION.md` | CANÓNICO / VIGENTE | Guía. |
| `docs/arquitectura/GUIA_FRONTEND_SENALES_FUENTES.md` | CANÓNICO / VIGENTE | Guía. |
| `docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` | CANÓNICO / VIGENTE | Guía. |
| `docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md` | HISTÓRICO RELEVANTE | Informe de adopción V4/V5; sustituto de los procedimientos archivados. |
| `docs/arquitectura/MULTIEMPRESA_WAZUH.md` | CANÓNICO / VIGENTE | Decisiones multiempresa vigentes. |
| `docs/arquitectura/PLANTILLA_GUIA_MODULO.md` | CANÓNICO / VIGENTE | Plantilla obligatoria. |
| `docs/arquitectura/PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md` | REQUIERE REVISIÓN | Procedimiento PREPARADO NO EJECUTADO; verificar si el SQL de integraciones lo sustituye. |
| `docs/arquitectura/PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md` | REQUIERE REVISIÓN | Procedimiento PREPARADO NO EJECUTADO; verificar frente a iniciar.cmd lab (TOTP automático). |
| `docs/arquitectura/PROPUESTA_ESQUEMA_PRIVADO_INCIDESEC.md` | CANÓNICO / VIGENTE | Propuesta NO ejecutada, relevante para producción. |
| `docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md` | REQUIERE REVISIÓN | Propuesta de V6, ya aplicada en Incidesec_test; cita decisiones aún vigentes. Candidato a archivo tras revisión. |
| `docs/desarrollo/CONVENCIONES_GIT.md` | CANÓNICO / VIGENTE | Reglas/instrucciones de agentes o Git. |
| `docs/despliegue/DEMO_TUTORES_GO_NOGO.md` | HISTÓRICO RELEVANTE | GO/NO-GO de demostración 2026-11-12. |
| `docs/despliegue/DIAGNOSTICO_DESPLIEGUE.md` | HISTÓRICO RELEVANTE | Diagnóstico Hito P fase P1. |
| `docs/despliegue/GUIA_EVALUADORES.md` | CANÓNICO / VIGENTE | Despliegue. |
| `docs/despliegue/GUIA_STAGING_PRIVADO.md` | CANÓNICO / VIGENTE | Despliegue. |
| `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md` | CANÓNICO / VIGENTE | Veredicto vigente NO-GO. |
| `docs/despliegue/MFA_STAGING.md` | CANÓNICO / VIGENTE | Diseño no implementado. |
| `docs/despliegue/NUBE_GRATUITA_GO_NOGO.md` | HISTÓRICO RELEVANTE | Opciones evaluadas 2026-11-12; verificar vigencia de precios. |
| `docs/despliegue/NUBE_INCIDESEC_LLM_GO_NOGO.md` | HISTÓRICO RELEVANTE | Alternativas y costos de nube con LLM. |
| `docs/despliegue/PREPARACION_PRODUCCION.md` | CANÓNICO / VIGENTE | Despliegue. |
| `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md` | CANÓNICO / VIGENTE | Despliegue. |
| `docs/estado/CONTINUIDAD_FINAL_INCIDESEC.md` | VIGENTE, NECESITA ACTUALIZACIÓN | Su §0 describe el HITO IA-DATA (2026-11-11); ESTADO_ACTUAL §0.S3 manda. Conservar como antecedente. |
| `docs/estado/DECISIONES_TECNICAS.md` | CANÓNICO / VIGENTE | Decisiones confirmadas. |
| `docs/estado/ESTADO_ACTUAL.md` | CANÓNICO / VIGENTE | Estado vigente (§0.S3); muy extenso, conserva capas históricas. |
| `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` | CANÓNICO / VIGENTE | Relevo entre sesiones; se añadió §10 con esta guía. |
| `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` | CANÓNICO / VIGENTE | Informe del hito de órdenes de correo y de la Fase A del gateway (2026-11-16). |
| `docs/estado/HANDOFF_OPUS.md` | CANÓNICO / VIGENTE | Tareas de mayor complejidad pendientes del gateway (2026-11-16). |
| `docs/aprendizaje/00_GUIA_DE_LECTURA.md` | CANÓNICO / VIGENTE | Índice de las guías didácticas de `docs/aprendizaje/`. |
| `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md` | CANÓNICO / VIGENTE | Guía didáctica de órdenes de retención y liberación (H-13 y fase A). |
| `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md` | CANÓNICO / VIGENTE | Guía didáctica del adaptador del gateway, del módulo Lua y de la simulación. |
| `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md` | CANÓNICO / VIGENTE | Pruebas locales de la Fase A del gateway (sin Ubuntu ni VM). |
| `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` | CANÓNICO / VIGENTE | Procedimiento manual y reversible de Lua y HOLD en Ubuntu (v2, SMTP-06A; NO EJECUTADO). |
| `docs/pruebas/2026-11-16/PROCEDIMIENTO_PRUEBAS_LINUX_ADAPTADOR.md` | CANÓNICO / VIGENTE | Cómo ejecutar en Ubuntu las pruebas del adaptador, el cerrojo, `DosProcesosTest` y la prueba Lua, sin tocar Postfix (NO EJECUTADO). |
| `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md` | CANÓNICO / VIGENTE | Recorrido de un correo por Postfix, milter, Rspamd, Lua y HOLD, con lo confirmado y lo no confirmado (2026-11-16). |
| `docs/estado/PLAN_MAESTRO_INCIDESEC_SMTP_IA_BD.md` | CANÓNICO / VIGENTE | Plan maestro SMTP/IA/BD. |
| `docs/estado/PLAN_TRABAJO_PENDIENTE.md` | CANÓNICO / VIGENTE | Pendientes vigentes (§0.S3 prevalece). |
| `docs/ia/AUDITORIA_CIENTIFICA_IA.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/AUDITORIA_IA_2026-11-13.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/CHAT_LLM_RAG.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/COMPARACION_CORPUS.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/COMPARACION_VERIS_INCIDESEC.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/DISENO_COMPONENTE_IA.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/DISENO_EVALUACION_IA.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/DISENO_LLM_RAG.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/ELEMENTOS_SECCION_3_6.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/ENTORNO_Y_RESULTADOS_PRUEBAS.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/ESTADO_IA.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/EXPERIMENTO_SPAPHISH_BINARIO.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/FICHA_ANOTACION.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/FUENTES_Y_CORPUS.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/GUIA_ETIQUETADO.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/GUIA_PRIMER_EXPERIMENTO.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/INFORME_DECISION_TAXONOMIA_V2.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/INTEGRACION_SPRING_PYTHON.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/MANIFIESTOS_FUENTES.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/MATRIZ_CIENTIFICA_FUENTES.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/MATRIZ_OBSERVACION_5.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/METODOLOGIA_OBSERVACION_5.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/PLAN_ANOTACION.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/PROTOCOLO_ANOTACION_PILOTO.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/PROTOCOLO_DATASET_Y_EVALUACION.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/PROTOCOLO_DESACUERDOS.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/PROTOCOLO_EVALUACION_SIMILARES_RESUMEN.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/RUTA_CLASIFICADOR_MULTICLASE.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/TAXONOMIA_PROPUESTA.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/TAXONOMIA_RECOMENDADA_V2.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/ia/VIABILIDAD_QLORA_QWEN.md` | CANÓNICO / VIGENTE | Documento del componente IA (evidencia académica y protocolos). |
| `docs/integraciones/GUIA_LABORATORIO_WAZUH_POSTFIX.md` | CANÓNICO / VIGENTE | Procedimiento de integración. |
| `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` | CANÓNICO / VIGENTE | Procedimiento de integración. |
| `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md` | OBSOLETO O DUPLICADO (archivado) | Índice de archivados. |
| `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md` | OBSOLETO O DUPLICADO (archivado) |  |
| `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` | OBSOLETO O DUPLICADO (archivado) |  |
| `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md` | OBSOLETO O DUPLICADO (archivado) |  |
| `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` | OBSOLETO O DUPLICADO (archivado) |  |
| `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` | OBSOLETO O DUPLICADO (archivado) |  |
| `docs/notificaciones/IMPLEMENTACION_Y_PRUEBAS.md` | CANÓNICO / VIGENTE |  |
| `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-07/INFORME_CIERRE_SEGURIDAD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-07/INFORME_MODULO_SEGURIDAD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_ARRANQUE_LABORATORIO_Y_RESPALDO.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_CIERRE_BLOQUE_MFA_SESIONES.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_A_POLITICAS_PASSWORD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_M8_FLYWAY.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_EMPAQUETADO_Y_ARRANQUE.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_ORGANIZACION_Y_PULIDO_FRONTEND.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-09/INFORME_RBAC_PERMISOS_Y_RIESGOS_UI.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C5_SENALES.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_D.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_CIERRE_MFA_LAB_Y_C6.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_CIERRE_PREPARACION_C4_WAZUH.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_PRUEBAS_ESTABILIZACION_MFA_AUDITORIA.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-10/INFORME_SQL_INTEGRADO_41_TABLAS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-11/INFORME_HITO_P_STAGING_E2E.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/BATERIA_ASISTENTE_EMPRESARIAL.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/BATERIA_CALIDAD_CHAT_QWEN.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/BATERIA_CALIDAD_CHAT_QWEN_V2.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/BATERIA_NEXO.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/BORRADOR_SECCION_3_6.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INDICE_EVIDENCIAS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INFORME_HITO_CHAT_LLM_RAG.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INFORME_HITO_CORREO_CHATBOT.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INFORME_HITO_MFA_PERMISOS_LLM.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INFORME_HITO_PLATAFORMA_WAZUH.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INFORME_SQL41_ENSAYO_RESTAURACION.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/INSTRUCCIONES_CAPTURAS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/MATRIZ_CASOS_PRUEBA.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/PLANTILLA_USABILIDAD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/REGRESION_HITO_ASISTENTE_EMPRESARIAL.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/REGRESION_HITO_NEXO.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/RENDIMIENTO_QWEN.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/RESUMEN_RESULTADOS.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/meajor/informe_test.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-12/meajor/informe_validacion.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-13/INFORME_HITO_CONSOLIDACION.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-13/INFORME_HITO_MULTIEMPRESA.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-13/INFORME_HITO_PRECONGELACION.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-13/INFORME_HITO_WAZUH_REAL.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md` | HISTÓRICO RELEVANTE | Informe/evidencia fechada de pruebas; no obsoleto por antigüedad. |
| `docs/pruebas/ETAPA3_CAPITULO_PRUEBAS_Y_GUIA_EVIDENCIAS.md` | CANÓNICO / VIGENTE | Evidencia académica Etapa 3. |
| `docs/pruebas/GUIA_E2E_PLAYWRIGHT.md` | CANÓNICO / VIGENTE | Guía de pruebas. |
| `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` | CANÓNICO / VIGENTE | Guía de pruebas. |
| `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` | CANÓNICO / VIGENTE | Guía de pruebas. |
| `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` | CANÓNICO / VIGENTE | Guía de pruebas. |
| `docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md` | CANÓNICO / VIGENTE | Guía de pruebas. |
| `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` | CANÓNICO / VIGENTE | Guía de pruebas. |
| `docs/pruebas/evidencias/PLANTILLA_REGISTRO_EVIDENCIA_ACADEMICA.md` | CANÓNICO / VIGENTE | Plantilla o guía de evidencias. |
| `docs/pruebas/evidencias/README.md` | CANÓNICO / VIGENTE | Plantilla o guía de evidencias. |
| `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md` | CANÓNICO / VIGENTE | Plantilla o guía de evidencias. |
| `frontend/README.md` | CANÓNICO / VIGENTE |  |
| `gateway/README.md` | CANÓNICO / VIGENTE |  |
| `ia/README.md` | CANÓNICO / VIGENTE |  |
| `ia/datos/README.md` | CANÓNICO / VIGENTE |  |
