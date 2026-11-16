# Informe de cierre del hito C5: bandeja y gestión de señales

Fecha: 2026-11-10 · Commit base: `46c7838` · Hito C5 **sin commit al redactar** (hash pendiente de registrar al commitear) · Responsable de la documentación: `documentador-incidesec`.

Estado del hito:
- **IMPLEMENTADO**: backend de la bandeja (`senales`), permisos `SENALES_*`, auditoría con detalle JSON.
- **PROBADO**: pruebas de integración `SenalesIT` (11) contra `Incidesec_test`, mediante MockMvc (pila Spring MVC completa, sin socket TCP). Resultado comunicado por el agente principal; **no reejecutado por el documentador**.
- **NO VALIDADO**: sin frontend, sin navegador, sin datos reales, sin Postman ejecutada.

Este informe no declara como ejecutado nada que no conste en la comunicación del agente principal. Cada resultado indica su origen.

## 1. Alcance entregado

Paquete `backend/src/main/java/com/incidesec/backend/senales/`:
- `web/SenalController.java`: 9 endpoints (ver §3).
- `web/dto/SenalDtos.java`: contratos de entrada y salida.
- `servicio/SenalService.java`: validación, estados, asociación, auditoría.
- `repositorio/SenalRepositorio.java`: SQL parametrizado, bloqueos.

Cambios en código existente:
- `seguridad/Permisos.java`: `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR` (catálogo de 22 a 25).
- `seguridad/servicio/AuditoriaService.java`: método nuevo `registrarDetalle` (JSON serializado, `saveAndFlush`). La constante `CODIGO` se reubicó tras el método nuevo; el diff muestra además un espacio eliminado en esa línea (sin cambio de patrón; POR VERIFICAR).

Sin migración de base de datos. Sin cambios de esquema.

## 2. Hallazgos de la auditoría estática y su estado

| Hallazgo | Estado en este hito |
|---|---|
| A1: las mutaciones devolvían el contenido de la señal | **Corregido**: devuelven solo `SenalResumen`. Cubierto por `SenalesIT.lasMutacionesNoDevuelvenContenido...` |
| M1: sin `INCIDENTES_LEER`, el detalle mostraba código, título y estado del incidente | **Corregido**: se omiten. Cubierto por el mismo test |
| M4 (parcial): `pagina` sin tope | **Corregido** parcialmente: `pagina` ≤ 1000. Falta medir `ILIKE` y `count` (índice `pg_trgm` no existe) |
| B1: incidentes eliminados en conteos y asociaciones | Corregido (`deleted_at IS NULL`) |
| B2, B4 | Corregidos según el agente principal; detalle exacto POR VERIFICAR |
| **M2**: `SENALES_LEER` expone remitente, destinatario, asunto y `payloadOriginal` | **Pendiente de decisión del estudiante**. Propuesta: permiso `SENALES_LEER_CONTENIDO` y proyección explícita |
| **M3**: `ASOCIADA` no tiene salida | **Pendiente de decisión**. Propuesta: `DELETE` de la asociación con motivo y evento `SENAL_DESASOCIADA` |
| **M4** (resto): `ILIKE` y `count` sin índice `pg_trgm` | **Pendiente**: requiere migración aprobada; medir con `EXPLAIN` |
| Transacciones de lectura sin `REPEATABLE READ`; orden del historial por `creado_at`; pruebas que faltan (incidente en `FALSO_POSITIVO`, señal con `deleted_at`, concurrencia asociar frente a estado del incidente, unitarias de `escaparLike`) | **Pendiente** |
| Operativo: los permisos `SENALES_*` y `FUENTES_*` solo llegan al ADMIN de bases existentes con bootstrap o SQL de concesión | **Pendiente**. Ampliar `backend/sql/propuestas/conceder_permisos_fuentes.sql` a `SENALES_*`; no ejecutado |

## 3. Endpoints

| Método y ruta | Permiso | Respuesta de éxito |
|---|---|---|
| `GET /api/senales` | `SENALES_LEER` | 200 `PaginaResponse` |
| `GET /api/senales/{id}` | `SENALES_LEER` | 200 `SenalDetalle` |
| `GET /api/senales/{id}/asociaciones` | `SENALES_LEER` | 200 lista |
| `POST /api/senales/{id}/revisar` | `SENALES_REVISAR` | 200 `SenalResumen` |
| `POST /api/senales/{id}/descartar` | `SENALES_REVISAR` | 200 `SenalResumen` |
| `POST /api/senales/{id}/falso-positivo` | `SENALES_REVISAR` | 200 `SenalResumen` |
| `POST /api/senales/{id}/reabrir` | `SENALES_REVISAR` | 200 `SenalResumen` |
| `POST /api/senales/{id}/asociaciones` | `SENALES_ASOCIAR` + `INCIDENTES_LEER` | 201 `SenalResumen` |
| `GET /api/incidentes/{incidenteId}/senales` | `SENALES_LEER` + `INCIDENTES_LEER` | 200 `PaginaResponse<SenalDeIncidente>` |

Códigos de error: `FILTRO_INVALIDO` (400), `VALIDACION_FALLIDA` (400), `ACCESO_DENEGADO` (403), `NO_ENCONTRADO` (404), `ESTADO_INVALIDO` (409), `SENAL_ASOCIADA` (409), `SENAL_YA_ASOCIADA` (409), `INCIDENTE_FINAL` (409). Sin token: 401.

Detalle completo: `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md` §7.

## 4. Pruebas

### 4.1 Resultados comunicados (no reejecutados por el documentador)

| Ejecución | Comando | Resultado comunicado | Fecha | Origen |
|---|---|---|---|---|
| Integración completa | `mvn -B -ntp verify -Pintegracion` (desde `backend/`, base `Incidesec_test`) | **292 pruebas, 0 fallos, BUILD SUCCESS** | POR VERIFICAR (la comunicación indica 2026-11-10) | Agente principal |
| Integración de C5 | Incluida en la anterior: `SenalesIT` | **11 pruebas, 0 fallos** | POR VERIFICAR | Agente principal |
| Integración de la propuesta V5 | Incluida en la anterior: `AgentesWazuhMigracionIT` | **7 pruebas, 0 fallos**; base temporal `incidesec_fw_it_*` | POR VERIFICAR | Agente principal |
| Permisos | Incluidas en la anterior: `PermisosCatalogoTest` (unitaria) y `SeguridadPoliticaIT` (integración) | Actualizadas al catálogo de 25 permisos; cifra individual **no comunicada** | POR VERIFICAR | Agente principal |
| Arranque real | `backend\scripts\probar-arranque.ps1` | **No comunicado: POR VERIFICAR** | — | — |

Control de consistencia (aritmético, no es una prueba): 274 pruebas de integración antes de C5 (cifra de C4-preparación y C3), más 11 de `SenalesIT` y 7 de `AgentesWazuhMigracionIT` dan 292. Coincide con lo comunicado.

Advertencia sobre `AgentesWazuhMigracionIT`: si faltan las variables `INCIDESEC_TEST_DB_*`, la prueba se omite (`assumeTrue`), no falla. Confirmar que se ejecutó y no se omitió (POR VERIFICAR).

### 4.2 Caso de pruebas repetible: `SenalesIT`

Precondiciones comunes:
- PostgreSQL con la base `Incidesec_test` accesible. Variables de sesión `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD` y `INCIDESEC_JWT_SECRET`. Sin valores en el informe.
- Nunca `incidesec_dev`.
- Fixtures: las señales se insertan por JDBC en cada prueba (`senal(...)`). No son detecciones reales.
- Roles y usuarios creados por la prueba (`op`, `completo`).

Comando de reproducción (desde `backend/`, PowerShell): `mvn -B -ntp verify -Pintegracion` (ejecuta `SenalesIT` como `*IT`). Para ejecutar solo esa clase: POR VERIFICAR el filtro exacto de Failsafe en este proyecto.

Columna «Resultado obtenido»: solo se marca **PASA** cuando lo comunicó el agente principal (ver §4.1). El documentador no ha visto la salida por prueba.

| ID | Método de `SenalesIT` | Objetivo | Precondiciones | Resultado esperado | Resultado obtenido |
|---|---|---|---|---|---|
| CP-C5-01 | `sinTokenDa401YCadaAccionExigeSuPermiso` | Autorización por permiso | Usuarios con 0, 1 y 2 permisos; señal `PENDIENTE` | Sin token 401. Sin permiso 403 en cada acción. Con solo `SENALES_LEER`: 200 en lectura y 403 en revisar, descartar, falso positivo, reabrir y asociar. `SENALES_REVISAR` sin `SENALES_LEER`: 403 en listar. Asociar sin `INCIDENTES_LEER`: 403 | 401 y 403 según la tabla | **PASA** (comunicado) |
| CP-C5-02 | `lasMutacionesNoDevuelvenContenidoYSinIncidentesLeerNoSeVeElTituloDelIncidente` | Las mutaciones no filtran contenido; el título del incidente depende de `INCIDENTES_LEER` | Señal con correo `lab.invalid`; incidente con título; usuarios con y sin `INCIDENTES_LEER` | Revisar 200, `estado = REVISADA`, la respuesta no contiene `lab.invalid`, `payloadOriginal` ni `historial`. Asociar 201 sin contenido. Sin `INCIDENTES_LEER`, `incidenteTitulo` y `incidenteCodigo` no aparecen. Con `ADMIN`, sí | Como se indica | **PASA** (comunicado) |
| CP-C5-03 | `busquedaConBarraInvertidaYLimitesDeMotivoYPagina` | Búsqueda con `\`; límites de motivo y de paginación | Señal con título que contiene `C:\temp`; motivo de 1000 caracteres | `q` con `\` se busca literal (total 1). `pagina=1000&tamano=100` 200. `pagina=1001` 400. Motivo de 1000 aceptado (200) | Como se indica | **PASA** (comunicado) |
| CP-C5-04 | `listaConFiltrosPaginacionYBusquedaLiteral` | Filtros, orden, paginación y búsqueda literal | Tres señales con la misma etiqueta: WAZUH (severidad 80, PENDIENTE, 2026-11-05), CORREO (severidad 20, REVISADA, 2026-11-03) y API (severidad 50, DESCARTADA, 2026-11-01) | Con `q` total 3; primera fila WAZUH (fecha más reciente); `fuenteTipo=correo` total 1; `estado=DESCARTADA` total 1; `severidadMin=50` total 2; `severidadMin=30&severidadMax=60` total 1; rango de fechas 2026-11-02 a 2026-11-04 total 1 (la de CORREO); `tamano=2&pagina=1` devuelve 1 fila y total 3; `%` busca solo el título con `%` (total 1) y `100%_real` total 1; `' OR '1'='1` total 0 | Como se indica | **PASA** (comunicado) |
| CP-C5-05 | `filtrosInvalidosDan400` | Validación de filtros | Ninguna | 400 para cada filtro inválido de la lista (tipo, estado, severidad, fechas, clave, texto) | 400 | **PASA** (comunicado) |
| CP-C5-06 | `aislamientoEntreOrganizaciones` | Aislamiento y 404 entre organizaciones | Dos organizaciones A y B, cada una con señal e incidente | A no ve la señal de B (404 en detalle, asociaciones, revisar, descartar, asociar y listado de incidente). A no asocia su señal a un incidente de B. Ningún cambio en B (sigue `PENDIENTE`; sin filas en `incidente_senal`). Un campo `organizacionId` en el cuerpo se ignora | 404 y estados sin cambio | **PASA** (comunicado) |
| CP-C5-07 | `detalleIncluyeExtensionTecnicaProcedenciaYNoMuestraOrganizacion` | Detalle con extensión técnica y sin organización | Señal de correo con extensión y adjunto; señal Wazuh | Detalle de correo con `accion_smtp` y `accion_rspamd`, sin `organizacion_id` ni `senal_id` en la extensión. Adjunto `x.exe`. `payloadOriginal.k = v`. Señal Wazuh con `wazuh.wazuh_agent_id = 001` y sin `correo` | Como se indica | **PASA** (comunicado) |
| CP-C5-08 | `transicionesDeEstadoConMotivoYHistorialAuditado` | Transiciones, motivo y auditoría | Señal `PENDIENTE`; usuario con `SENALES_REVISAR` | Revisar 200 (REVISADA); revisar otra vez 409 `ESTADO_INVALIDO`; motivo en blanco 400; motivo con salto de línea 200 (DESCARTADA) sin `payloadOriginal`; historial de 2 eventos con actor y motivo; falso positivo desde DESCARTADA 409; reabrir 200 (PENDIENTE); reabrir otra vez 409; falso positivo 200 (FALSO_POSITIVO). Motivo con NUL 400 y de 1001 caracteres 400; señal sigue `PENDIENTE` y no se crea ningún incidente | Como se indica | **PASA** (comunicado) |
| CP-C5-09 | `asociarConMotivoMultiplesIncidentesYSinDuplicados` | Asociación con motivo, varios incidentes y duplicados | Señal `PENDIENTE`; dos incidentes en `NUEVO` | Motivo en blanco 400. Primera asociación 201 (`ASOCIADA`, total 1, sin correo). Detalle con motivo, `vinculadaPor` y `incidenteEstado = NUEVO`. Repetir la pareja 409 `SENAL_YA_ASOCIADA`. Segundo incidente 201 (total 2). Listado desde el incidente 1 con la señal y el motivo. Descartar 409 `SENAL_ASOCIADA`. Dos eventos `SENAL_ASOCIADA` en la señal y uno en el incidente 1 | Como se indica | **PASA** (comunicado) |
| CP-C5-10 | `noSeAsociaAIncidenteFinalNiSenalDescartadaYElIncidenteNoCambia` | Estados finales y no alteración del incidente | Incidente en estado final; incidente `NUEVO`; señal `PENDIENTE` | Asociar a incidente final 409 `INCIDENTE_FINAL`. Señal descartada: asociar a incidente vivo 409 `ESTADO_INVALIDO`. La señal sigue `DESCARTADA`. El incidente sigue `NUEVO`. Sin filas en `incidente_senal` | Como se indica | **PASA** (comunicado) |
| CP-C5-11 | `asociacionesConcurrentesDeLaMismaParejaCreanUnaSolaYTransicionesConcurrentesGanaUna` | Concurrencia (6 hilos) | Señal `PENDIENTE`; incidente vivo | Con 6 hilos asociando la misma pareja: una 201 y el resto 409; una sola fila en `incidente_senal` y estado `ASOCIADA`. Con transiciones concurrentes (descartar y falso positivo): respuestas 200 y 409 mezcladas; un único evento de auditoría de descarte o falso positivo | Como se indica | **PASA** (comunicado) |

Nota: la descripción de los resultados esperados se redactó a partir de las aserciones del código de `SenalesIT` (lectura del 2026-11-10). Si el código cambia, esta tabla debe revisarse.

### 4.3 Casos manuales y de Postman (NO ejecutados)

Estas pruebas **no se han ejecutado**. No cuentan como pruebas realizadas.

| ID | Qué | Precondiciones | Resultado esperado | Resultado obtenido |
|---|---|---|---|---|
| CP-C5-PM-01 | Carpeta `8i. Bandeja de senales (C5; ...)` de `backend/postman/IncideSec.postman_collection.json` (24 peticiones) | Bootstrap o SQL de `SENALES_*` en el ADMIN; al menos una señal `CORREO` `PENDIENTE`; `incidenteId` no final; colección reimportada | Según los `pm.test` de cada petición (401, 403, 200, 201, 400, 404, 409) | **NO EJECUTADA** |
| CP-C5-PM-02 | Mismo, subconjunto de transiciones (revisar, descartar, reabrir, falso positivo) | Como CP-C5-PM-01 | Transiciones válidas 200; inválidas 409 | **NO EJECUTADA** |
| CP-C5-PM-03 | Mismo, asociaciones (201, 409 repetido, 409 `SENAL_ASOCIADA`, 404 incidente inexistente, 403 sin `SENALES_ASOCIAR`) | Como CP-C5-PM-01 | Según cada petición | **NO EJECUTADA** |
| CP-C5-MAN-01 | Recorrido manual en navegador de la bandeja | No existe pantalla de bandeja | — | **NO APLICABLE**: sin frontend |
| CP-C5-ARR-01 | `backend\scripts\probar-arranque.ps1` tras el cambio | JAR construido; base `Incidesec_test` | Código 0, proceso vivo, HTTP 401 en los endpoints sondeados | **POR VERIFICAR**: el agente principal no lo comunicó |

## 5. Qué NO se ha probado

- Navegador y frontend (no hay pantalla de bandeja).
- Postman (carpeta `8i`) y Newman: preparada, no ejecutada.
- Datos reales de Postfix, Rspamd ni Wazuh. Los fixtures son sintéticos.
- Rendimiento de la búsqueda `ILIKE` con volumen real.
- Permisos reales de un ADMIN de laboratorio (las pruebas usan roles creados por la prueba).
- Arranque real del JAR con este cambio (POR VERIFICAR).
- Pruebas unitarias propias de C5: no existen. `escaparLike` solo se prueba por integración.

## 6. Archivos tocados en este hito

Código (aportado por el agente principal; no modificado por el documentador):
- `backend/src/main/java/com/incidesec/backend/senales/` (4 archivos).
- `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java`.
- `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaService.java`.
- `backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java`.
- `backend/src/test/java/com/incidesec/backend/seguridad/PermisosCatalogoTest.java` y `SeguridadPoliticaIT.java`.

Propuesta V5 (no aplicada; sin cambios de código):
- `backend/sql/propuestas/V5__agentes_wazuh.sql` y `V5__agentes_wazuh_ROLLBACK.sql`.
- `backend/src/test/java/com/incidesec/backend/AgentesWazuhMigracionIT.java`.

Documentación (modificada por el documentador):
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md` (nueva).
- `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` (nueva).
- `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C5_SENALES.md` (este informe, nuevo).
- `backend/postman/IncideSec.postman_collection.json` (carpeta `8i` y variable `senalId`).
- `backend/postman/README.md`, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`.
- `docs/estado/ESTADO_ACTUAL.md`, `docs/estado/PLAN_TRABAJO_PENDIENTE.md`, `docs/estado/DECISIONES_TECNICAS.md`.
- `docs/academico/MATRIZ_TRAZABILIDAD.md`.
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md`, `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md`, `PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md`.

No se modificó `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`, ningún documento Word ni diagramas.

## 7. Criterios de cierre

| Criterio | Estado |
|---|---|
| Compilación y unitarias | POR VERIFICAR (no comunicado por separado) |
| Integración (`verify -Pintegracion`) | Comunicado: 292, 0 fallos |
| Auditoría estática | Realizada; hallazgos corregidos o pendientes según §2 |
| Arranque real (`probar-arranque.ps1`) | POR VERIFICAR |
| Documentación | Actualizada en este hito |
| Colección Postman | Actualizada; **no ejecutada** |
| Commit | Pendiente; lo decide el agente principal tras verificar |

El hito se declara **IMPLEMENTADO y PROBADO por HTTP simulado**. **No se declara VALIDADO.** No está aprobado como versión lista para demostración hasta cerrar el arranque real (`probar-arranque.ps1`) y decidir M2 y M3.

## 8. Discrepancias código ↔ documentos

1. «IT por HTTP» (petición del hito) significa MockMvc con `@SpringBootTest` y `@AutoConfigureMockMvc`: la pila MVC completa sin servidor escuchando. Así está escrito en la guía y en ESTADO_ACTUAL.
2. La cifra de unitarias de `PermisosCatalogoTest` no se comunicó; no se inventa.
3. `docs/estado/ESTADO_ACTUAL.md` decía que la preparación de C4 no tenía commit; `git log` muestra `46c7838`. Corregido.
4. La propuesta V5 tiene una discrepancia propia (identidad aprobada no inmutable en estado ni en aprobador): ver `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` §10 (D1).
