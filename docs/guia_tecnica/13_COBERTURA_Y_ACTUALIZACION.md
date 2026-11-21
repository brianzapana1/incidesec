# 13. Cobertura de la documentación y guía de actualización

> Elaborado el 2026-11-16. Documenta qué cubre la guía, cómo se verificó, qué no se pudo verificar y cómo mantenerla sin reescribirla.

## 1. Cobertura

| Área pedida | Documento | Cobertura | Límite conocido |
|---|---|---|---|
| Arquitectura, árbol | [01](01_ARQUITECTURA_GENERAL.md) | Completa a nivel de carpeta | No lista cada archivo de `docs/pruebas/` |
| Backend | [02_backend/01–06](02_backend/01_seguridad_autenticacion.md) | Paquetes `seguridad`, `organizaciones`, `plataforma`, `integraciones`, `agentes`, `senales`, `incidentes`, `evidencias`, `riesgos`, `notificaciones` | `PoliticaAutenticacionService`, `RolAdminService`, repositorios y `Dtos` solo a nivel de firma; el paquete `ia` está en [09](09_NEXO.md) |
| Frontend | [03](03_FRONTEND.md) | Todas las features, 7 flujos | Páginas de admin/seguridad/organización/agentes/plataforma y hooks de admin no leídos en detalle; componentes de Nexo por búsqueda |
| Seguridad | [04](04_SEGURIDAD.md) | Integra los controles verificados en 02_backend | No sustituye una auditoría independiente |
| Base de datos | [05](05_BASE_DE_DATOS.md) | 48 tablas tras V8 y V9 (2026-11-18: 569 columnas, 31 triggers, 12 funciones, 37 permisos; 2026-11-16: 566 columnas, 30 triggers), migraciones, conteos reproducibles | 547 columnas y 144 índices no reproducibles por texto (solo se contaron 65 `CREATE INDEX` explícitos); sin consulta a ninguna base |
| Wazuh | [06](06_WAZUH.md) | Desde cero + clases reales | Sin validación con Wazuh real |
| Gateway A/B/C | [07](07_GATEWAY_SMTP.md) | Adaptador (partes 1 a 3), políticas, órdenes de retención o liberación (H-13), liberación directa y activación de ÓRDENES (V9, §19, 2026-11-18) y claves por función (H-14) | Postfix/Rspamd no versionados; Lua `incidesec_politicas.lua` NO PROBADO; la VM de Azure solo tiene evidencia manual |
| IA clasificadora | [08](08_IA_CLASIFICADORA.md) | Ciclo completo; datos y cifras citados a archivo | `corpus/*.py`, `anotacion.py`, `acuerdo.py`, `vcdb_piloto.py` no leídos en detalle; la elección de LinearSVC no tiene comparación empírica en los documentos |
| Nexo | [09](09_NEXO.md) | Arquitectura, RAG por SQL fijo, seguridad | Repositorios y componentes React no leídos completos |
| Riesgos, incidentes, notificaciones | [10](10_RIESGOS_INCIDENTES_NOTIFICACIONES.md) | Recorrido punta a punta | — |
| Despliegue | [11](11_DESPLIEGUE_Y_OPERACION.md) | Staging, CI, Go/No-Go | Nada de esto se ejecutó en un servidor |
| Markdown | [12](12_INVENTARIO_MARKDOWN.md) | 170 archivos clasificados por grupo | Clasificación por ruta, título y estado, no lectura íntegra de cada uno |

Método: cada documento lo redactó un agente de lectura de código con instrucciones de verificar rutas, clases y tablas con búsquedas; el coordinador contrastó por muestreo los hallazgos críticos (colisión del gateway: `CorreoNormalizador.java:30` e `incidesec_adaptador.py:274,334`; cifras de IA contra `MATRIZ_TRAZABILIDAD.md` y `ESTADO_ACTUAL.md`; notificaciones solo `'OTRA'`: `NotificacionRepositorio.java:85`). **No se ejecutó ninguna prueba, entrenamiento, script ni consulta a base de datos**; las cifras de ejecución son las registradas en documentos y se citan como tales.

## 2. Registro de discrepancias código ↔ documentos (no se ocultan)

1. **Gateway** [RESUELTO en el servidor el 2026-11-16, D-GW-04; pendiente validar con Postfix y Rspamd reales]: el commit `b2f90e8` no cerró la colisión de identidad entre el evento FILTRADO de Rspamd y el de Postfix en el mismo segundo (`CONFLICTO_IDENTIDAD` aparta el segundo). Sin prueba de ese escenario.
2. **Riesgos**: el backend no tiene bandera de «modelo aprobado» (`modelos_riesgo.vigente` no se usa en `RiesgoService`); la regla «no presentar como aprobado» vive en el frontend (`officialNote` en `es.ts`).
3. **Notificaciones**: el CHECK de tipo admite `ASIGNACION`, `RIESGO`, `ESTADO`, `RECORDATORIO`; el código solo inserta `'OTRA'`. Sin prueba unitaria `*Test` de `NotificacionService`.
4. **Evidencias**: el comentario de `EvidenciaController` menciona `nosniff`, pero el método no fija la cabecera (sin cerrar).
5. **Plataforma**: comentarios de `PlataformaConfig` dicen V6 «propuesta, NO aplicada»; `CLAUDE.md` la registra aplicada en `Incidesec_test`. CORS no permite `X-Incidesec-Plataforma` (solo afectaría entre orígenes).
6. **Credenciales V7**: `CredencialSalienteService.recifrarPendientes()` solo se invoca desde una prueba.
7. **Capas**: `integraciones`, `agentes` y `senales` usan `JdbcTemplate` y `record`, sin carpeta `entidad` (CLAUDE.md la describe como común). Varios servicios de `integraciones` se crean como beans en `WazuhPullConfig`, sin `@Service`.
8. **Pruebas sin `*Test` dedicada**: `SenalService` (solo `SenalesIT`), `SondeoWazuhProgramado` (cobertura indirecta en `WazuhPullIT`), `PlataformaWazuhService`.
9. **Migraciones**: V4–V7 viven en `backend/sql/propuestas/` (V6 y V7 ya aplicadas); `backend/sql/README.md` conserva cifras antiguas (34/39 tablas). `politicas_correo` y `despliegues_politica_correo` existen en el esquema sin uso en Java.
10. **IA**: `ia/README.md` y `ESTADO_IA.md` dicen «sin modelo entrenado», pero existen dos modelos binarios exploratorios en BORRADOR (SpaPhish, MeAJOR); `IaPythonRealIT` tiene 6 `@Test` frente a 5/5 informado; `ChatOllamaRealIT` 3 frente a 2/2. `CHAT_LLM_RAG.md` difiere del código en la llamada al modelo con `ORGANIZACION_SIN_DATOS` y en el historial (últimos 6 mensajes). `GUIA_ETIQUETADO.md` usa taxonomía v1.
11. **Frontend**: endpoints existentes sin consumir en la UI (p. ej. `PATCH /api/incidentes/{id}`, `PUT /{id}/responsable`, `CredencialFuenteController`, `GET /evidencias/{id}`); los límites de validación del frontend no se contrastaron con los DTO.
12. **Gateway/docs**: `DECISION_GATEWAY_SMTP_A_B_C.md` §2 cita «915 filas» en `senales_correo`, no verificado.
13. **Postman, 8r y 8s (2026-11-16)**: la descripción de `8r` en el JSON cita `FUENTES_GESTIONAR` y `POLITICA_INVALIDA` (hoy `CORREO_POLITICAS_GESTIONAR`/`CORREO_POLITICAS_PUBLICAR` y `POLITICA_CORREO_INVALIDA`); la de `8s` no menciona `CORREO_RETENER`. `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.24 y §4.25 ya lo reflejan. **RESUELTO en el JSON el 2026-11-17** (búsqueda: `8r` y `8s` ya no citan `FUENTES_GESTIONAR` ni `POLITICA_INVALIDA`, y `8s` cita `CORREO_RETENER`).
14. **Diccionario y DER (2026-11-16)**: `DICCIONARIO_DATOS_47_TABLAS.md` y `der/` siguen en 47 tablas. La adenda V8 del diccionario es manual (leída del DDL), no generada del catálogo; el DER no está regenerado.
15. **Órdenes de correo (2026-11-16)**: `EJECUTADA` significa que Postfix aceptó `postsuper`, no entrega; las órdenes APROBADAS no tienen expiración ni cancelación (decisión pendiente). [RESUELTO por D-GW-08, 2026-11-16: expiran a los 60 min y se pueden cancelar; la línea se conserva como registro.]
16. **Liberación directa (2026-11-18)**: que `sinTope: true` en modo DOBLE conserve el tope anterior solo se deduce de `OrdenCorreoService.fijarPolitica`; ninguna prueba ni documento lo fija. POR VERIFICAR.
17. **Datos maestros y V9 (2026-11-18)**: `backend/sql/reconstruccion/01_DATOS_MAESTROS.sql` sigue con 36 permisos; el 37.º (`CORREO_LIBERAR_DIRECTO`) lo añade V9. `backend/scripts/reconstruir-bd.ps1` y `deploy/demo-windows/preparar-bd.ps1` aplican V9. No consta que `deploy/staging/preparar-bd.sh` la aplique (POR VERIFICAR), y `docs/despliegue/GUIA_STAGING_PRIVADO.md` y `docs/guia_tecnica/11_DESPLIEGUE_Y_OPERACION.md` siguen diciendo 48 tablas y 36 permisos. No se editaron en este hito.
18. **Cifras antiguas fuera de este hito (2026-11-18)**: `CLAUDE.md` cita 566 columnas, 30 triggers y 11 funciones de `Incidesec_test` tras V8 y no menciona V9 (decide el usuario); `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` no tiene V8 ni V9; `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` conserva cifras de conteo anteriores, marcadas HISTÓRICAS.
16. **`reconstruir-bd.ps1`**: `PgBin` tiene por defecto `D:\Program Files\bin` (ruta de un equipo concreto); se puede cambiar con `-PgBin`.
17. **Carpeta SQL final de 48 tablas (2026-11-16)**: la reconstrucción con `-CarpetaFinal` no falla ante diferencias de catálogo frente a `Incidesec_test` (124 líneas = 62 pares: 60 reescrituras `ARRAY[...]` de `pg_dump`, equivalentes; 2 funciones de V7 con CR en el origen, md5 coincidente sin CR). Sin lista de diferencias permitidas (hallazgo 8 de la auditoría). Detalle: `docs/pruebas/2026-11-16/INFORME_DEMO_TUTORES_Y_SQL_FINAL.md`.

## 3. Guía de actualización futura

Regla: cuando un módulo cambie, se actualiza **solo** su documento y las filas afectadas; no se regenera la guía.

| Si cambia… | Actualizar |
|---|---|
| Autenticación, sesión, MFA, permisos | 02_backend/01, 04 y, si cambia el flujo de pantalla, 03 |
| Organizaciones, SUPERADMIN, invitaciones | 02_backend/02 |
| Fuentes, credenciales, cifrado | 02_backend/03 y 04 |
| Wazuh, ingesta, señales, agentes | 02_backend/04 y 06 |
| Gateway/adaptador | 07 y 02_backend/04 (`CorreoNormalizador`) |
| Incidentes, evidencias | 02_backend/05 y 10 |
| Riesgos, notificaciones, auditoría | 02_backend/06 y 10 |
| Migraciones o esquema | 05 y `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` |
| Clasificador o datos de IA | 08 |
| Nexo | 09 |
| Scripts, staging, CI | 11 |
| Cualquier `.md` nuevo, movido o archivado | 12 e `INDICE_ARCHIVOS_ARCHIVADOS.md` |

Procedimiento al cerrar un módulo: (1) leer el código tocado y sus pruebas; (2) editar la sección «Estado real» del documento afectado indicando implementado/probado/validado con evidencia; (3) retirar de la sección 2 de este archivo la discrepancia resuelta; (4) actualizar el estado resumido de [00_INDICE](00_INDICE.md) si cambia; (5) registrar en `ESTADO_ACTUAL.md` y, si procede, en el handoff. No actualizar la guía por cambios triviales (nombres de variables, formato, pruebas añadidas sin cambio de comportamiento). Las referencias `archivo:línea` envejecen: ante la duda, citar clase y método.

Criterios de cierre de las secciones hoy parciales: gateway validado (prueba del escenario de colisión y Postfix/Rspamd reales), Wazuh real (E2E con sondeo observado), clasificador validado (etiquetas humanas, acuerdo entre evaluadores, evaluación con prueba sellada), Nexo validado (evaluación humana, batería de inyección, guion en navegador), notificaciones completas (tipos distintos de `OTRA`).
