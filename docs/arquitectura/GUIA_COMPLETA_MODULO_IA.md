# Guía del módulo de IA (asistencia supervisada)

Fecha: 2026-11-10 · Commit de referencia: `1a3c593` (integración) con `539b4d9` (pipeline Python v2) · Estado global: **IMPLEMENTADO y PROBADO con datos sintéticos; NO VALIDADO**.

Esta guía sigue `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`. Donde algo no está verificado en el código se escribe POR VERIFICAR. Las cifras de pruebas son las comunicadas en `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md`; esta guía no las reejecuta.

---

## 1. Propósito y alcance

**Problema.** Una MYPE o PYME registra incidentes y señales, y necesita ayuda para clasificarlos, encontrar antecedentes, entender un incidente de un vistazo y consultar datos. La IA **sugiere**; una persona **decide**.

**Qué incluye (IMPLEMENTADO):**
- Clasificación supervisada (TF-IDF + LinearSVC) del título y la descripción de un incidente, solo con modelo `VALIDADO` y `activo` de la organización. Puede abstenerse.
- Incidentes similares de la **misma organización** (similitud léxica por coseno, top 5, umbral provisional).
- Resumen estructurado y extractivo, determinista, con la fuente de cada hecho.
- Asistente por intenciones cerradas y reglas (no es un LLM), con referencias a registros autorizados.
- Propuesta inmutable en `resultados_ia` y decisión humana (aceptar, modificar o rechazar con motivo).
- Panel web en el detalle del incidente.

**Qué NO incluye:**
- Ningún LLM generativo (la propuesta RAG es solo diseño: `docs/ia/DISENO_LLM_RAG.md`).
- Escritura automática de negocio: aceptar una sugerencia **no** cambia el incidente.
- Entrenamiento con datos reales, etiquetas humanas o métricas científicas (no existen todavía).
- Corpus de laboratorio Wazuh/Postfix (corpus E pendiente; antes llamado «C»).
- Retención de `resultados_ia` (riesgo B9 aceptado y documentado).

---

## 2. Correspondencia con requisitos académicos

| Requisito | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| RF-13 Asistencia por IA (identificador **POR VERIFICAR**; la referencia académica no está en el repositorio) | `IaController`, `IaService`, `ClienteIa`, `ia/servicio/app.py`, panel `IaPanel` | D Sí · I Sí · P Sí (lógica e integración con datos sintéticos) · V No | `docs/academico/MATRIZ_TRAZABILIDAD.md` (fila de IA) |
| Observación 5 de la relatora, apartados a–e (texto literal **no** está en el repositorio; interpretación POR CONFIRMAR) | diseño, dataset, entrenamiento, evaluación, supervisión humana | Ver `docs/ia/MATRIZ_OBSERVACION_5.md` | Ninguna evaluación científica todavía |
| Seguridad multiempresa (aislamiento, 404 entre organizaciones) | organización tomada de la sesión; `IaRepositorio` filtra por `organizacion_id` | I Sí · P Sí (`IaIT.aislamientoEntreOrganizaciones`) | `IaIT` |
| Auditoría de operaciones sin textos | `IA_SUGERENCIA_SOLICITADA`, `IA_SUGERENCIA_DECIDIDA` (solo códigos, versiones y conteos); trigger `DECISION_IA` | I Sí · P Sí (`IaIT.decisionesInmutabilidadYAuditoriaSinTextos`) | `IaIT` |

El texto de RF-13 no se ha contrastado con el documento académico. No se declara VALIDADO.

---

## 3. Fundamentos necesarios

- **TF-IDF + LinearSVC.** Vectoriza el texto por frecuencia de términos ponderada y clasifica con un SVM lineal. El **margen** top1−top2 es una distancia al hiperplano, **no una probabilidad**: por eso se guarda en `salida.margen` y nunca en `confianza`.
- **Abstención.** Si el margen queda bajo el umbral elegido en validación, la respuesta es `abstencion = true` y la propuesta se guarda como `NO_APLICA` (no hay propuesta que decidir).
- **Similitud por coseno.** Compara vectores TF-IDF. Mide solapamiento léxico, no equivalencia: la respuesta incluye la nota «no implica que los incidentes sean equivalentes».
- **Resumen extractivo.** No genera lenguaje. Cada hecho debe ser texto literal de un campo enviado, y su fuente debe pertenecer a un conjunto cerrado (`FUENTES_HECHO` en `IaService`).
- **Propuesta inmutable.** `resultados_ia` no admite cambios en el contenido original; el trigger `fn_controlar_resolucion_ia` lo impide. Solo la decisión pasa de `PENDIENTE` a una decisión definitiva.
- **Test sellado.** En la parte de Python, el conjunto de prueba se abre una sola vez por versión de dataset (`abrir-test`); un segundo intento aborta.
- **Mínimo privilegio por función.** `IA_USAR` consulta, `IA_DECIDIR` decide; los datos de incidentes exigen además `INCIDENTES_LEER`.

---

## 4. Arquitectura

Paquetes y responsabilidades (rutas bajo `backend/src/main/java/com/incidesec/backend/ia/`, salvo indicación):

| Paquete | Responsabilidad |
|---|---|
| `web` | `IaController`: 7 endpoints REST, `@PreAuthorize` por función |
| `web/dto` | `IaDtos`: records `EstadoIa`, `Sugerencia`, `DecisionRequest`, `AsistenteRequest`, `AsistenteRespuesta` (las entidades no salen por la API) |
| `servicio` | `IaService` (reglas, validación de respuestas, persistencia y auditoría), `ClienteIa` (HTTP a Python con timeout, semáforo y token) |
| `repositorio` | `IaRepositorio`: SQL con `JdbcTemplate` sobre tablas V1 (sin entidades JPA) |
| `config` | `LimiteCuerpoIaConfig`: filtro de 64 KiB para `/api/ia/*` |
| `ia/servicio/app.py` (Python) | servicio FastAPI en loopback, sin BD ni organizaciones |

```plantuml
@startuml
actor Usuario
component "IaController" as C
component "IaService" as S
component "ClienteIa" as K
component "IaRepositorio" as R
component "AuditoriaService" as A
component "ia/servicio/app.py\n(FastAPI, 127.0.0.1)" as P
database "PostgreSQL\nresultados_ia, modelos_ia" as DB

Usuario --> C : HTTP /api/incidentes/{id}/ia/... y /api/ia/...
C --> S
S --> R
S --> K
S --> A
R --> DB
K --> P : POST /v1/... (X-Incidesec-Ia-Token)
@enduml
```

Dependencias reales: `IaService` recibe `IaRepositorio`, `ClienteIa`, `AuditoriaService`, `PlatformTransactionManager`, `Environment` y la propiedad `incidesec.ia.clasificacion.permitir-no-validado`. `ClienteIa` recibe `incidesec.ia.habilitada`, `url`, `token`, `timeout-ms`, `max-concurrentes` y `espera-cupo-ms`.

---

## 5. Inventario de archivos

| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|
| `ia/web/IaController.java` | `IaController` | endpoints `/api/...` | `estado`, `clasificar`, `similares`, `resumen`, `sugerencias`, `decidir`, `asistente` | `IaService` | Spring MVC | — | — | Frontera HTTP con RBAC |
| `ia/web/dto/IaDtos.java` | `IaDtos` (records) | contratos JSON de entrada y salida | `DecisionRequest` valida `decision` con `@Pattern`; `AsistenteRequest` `consulta` ≤ 2000 | — | `IaController` | — | — | DTO separados de entidades |
| `ia/servicio/IaService.java` | `IaService` | reglas de negocio, validación de la respuesta de Python, guardado y decisión | `estado`, `clasificar`, `similares`, `resumen`, `validarResumen`, `redactar`, `asistente`, `deIncidente`, `decidir`, `validarDecision`, `contextoIncidente`, `guardar` | `IaRepositorio`, `ClienteIa`, `AuditoriaService` | `IaController` | `modelos_ia` (RW), `resultados_ia` (RW), `incidentes`, `acciones_seguimiento`, `evidencias`, `evaluaciones_riesgo`, `senales`, `incidente_senal`, `categorias_incidente` (R) | transacciones cortas; llamadas a Python fuera de transacción | Núcleo |
| `ia/servicio/ClienteIa.java` | `ClienteIa` (`@Component`) | cliente HTTP a `127.0.0.1` con timeout, semáforo de 4 cupos y cabecera de token | `habilitada`, `get`, `post`, `llamar`, `esLoopback`; record `Respuesta` | `java.net.http.HttpClient` (con `connectTimeout` y `readTimeout`) | `IaService` | — | HTTP | Única puerta de salida al servicio Python |
| `ia/repositorio/IaRepositorio.java` | `IaRepositorio` | consultas y escrituras JDBC con `organizacion_id` | `incidente`, `acciones`, `evidencias`, `riesgoVigente`, `senalesIncidente`, `senalesPendientes`, `candidatos`, `categoriaPorCodigo`, `asegurarModelo`, `insertarResultado`, `resultado` (con `FOR UPDATE` si `bloquear`), `deIncidente`, `decidir` | `JdbcTemplate` | `IaService` | (ver §6) | R/W | Aislamiento por organización en cada SQL |
| `ia/config/LimiteCuerpoIaConfig.java` | `LimiteCuerpoIaConfig` | filtro que rechaza cuerpos > 64 KiB antes de leerlos (411/413) en `/api/ia/*` | `limiteCuerpoIa` | — | Spring | — | — | Límite de cuerpo (auditoría M6) |
| `seguridad/Permisos.java` | `Permisos` | catálogo: `IA_USAR`, `IA_DECIDIR` (catálogo de 31) | — | — | `@PreAuthorize` | `permisos` (catálogo global) | — | RBAC de IA |
| `application.properties` | — | propiedades `incidesec.ia.*` (líneas 99–107) | — | — | Spring | — | — | Configuración (§10) |
| `backend/sql/propuestas/conceder_permisos_ia_lab.sql` | script | concede `IA_USAR` e `IA_DECIDIR` al ADMIN de laboratorio | — | — | operador | `rol_permisos`, `eventos_auditoria` (W) | probado en restauración temporal; **NO ejecutado** | Concesión a bases existentes |
| `backend/src/test/java/com/incidesec/backend/ia/IaIT.java` | prueba de integración (13) | flujo con doble de Python (`StubIa`) | ver §11 | `IntegracionBase`, `StubIa` | Failsafe | W en `Incidesec_test` (registros de prueba) | — | Evidencia de RBAC, aislamiento y reglas |
| `.../ia/IaPythonRealIT.java` | prueba de integración (5) | flujo con uvicorn real y modelo de ensayo | `iniciarPython`, `flujoCompletoConPythonReal` | `ProcessBuilder` + venv | Failsafe | W en `Incidesec_test` | — | Prueba end-to-end con el servicio real |
| `.../ia/IaServiceTest.java` | prueba unitaria (3) | decisión exige motivo; cliente solo loopback y deshabilitado por defecto | `decisionExigeMotivoYSalidaSegunElTipo`, `clienteSoloLoopbackYDeshabilitadoPorDefecto` | — | Surefire | — | — | Reglas sin BD |
| `.../ia/StubIa.java` | auxiliar de pruebas | doble del servicio Python | `reiniciar` | — | `IaIT` | — | — | Aísla la prueba de Python |
| `ia/servicio/app.py` | FastAPI `app` | contrato v1: `GET /v1/estado`, `POST /v1/clasificar`, `/v1/similares`, `/v1/resumen`, `/v1/asistente` | rutas | `incidesec_ia.*` | `ClienteIa` | — | — | Servicio auxiliar |
| `ia/incidesec_ia/*.py` | núcleo Python (esquema, limpieza, particion, entrenar, evaluar, experimento, recuperar, resumir, asistente, sugerencia, acuerdo, anotacion, vcdb_piloto, ensayo_sintetico, graficas, importar) | pipeline reproducible y lógica de cada tarea | `experimento`: subcomandos `ejecutar` y `abrir-test` | scikit-learn, numpy | `app.py`, CLI | — | ficheros en `ia/datos`, corridas (no versionadas) | Ciencia y reproducibilidad |
| `ia/tests/*.py` | pruebas de lógica (78 en total) | `test_servicio.py` (contrato v1), `test_modelo.py`, `test_experimento.py`, `test_recuperar_resumir.py`, `test_asistente_sugerencia.py`, `test_anotacion.py`, `test_vcdb_acuerdo.py`, `test_limpieza_particion.py`, `test_esquema_importar.py` | — | pytest | — | — | — | Evidencia de lógica |
| `frontend/src/features/ia/api/iaApi.ts` | `iaApi` | única capa HTTP del módulo (`peticion` de `shared/api/http.ts`) | `estado`, `sugerencias`, `clasificar`, `similares`, `resumen`, `decidir`, `asistente` | `shared/api/http.ts` | hooks | — | — | Regla de arquitectura del frontend |
| `frontend/src/features/ia/hooks/useIa.ts` | hooks | `useEstadoIa`, `useSugerencias`, `useSolicitar`, `useDecidir`, `useAsistente` | — | `iaApi` | `IaPanel` | — | — | Estado de servidor con React Query |
| `frontend/src/features/ia/components/IaPanel.tsx` | `IaPanel` | panel en el detalle del incidente: estado, solicitudes, decisiones y asistente | `IaPanel` | hooks | `IncidentDetailPage.tsx` (solo con `IA_USAR`) | — | — | Interfaz de la supervisión humana |
| `frontend/src/features/ia/types.ts` | tipos | contratos TS, `CATEGORIAS_V2`, `ESTADOS_HUMANOS` | — | — | api, components | — | — | Tipado |
| `frontend/src/features/ia/ia.test.tsx` | prueba de componente (9) | panel con API simulada | — | Vitest | `pnpm test` | — | — | Evidencia de interfaz |

---

## 6. Modelo de datos

Tablas de V1 (`backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql`). **No se añadió DDL.** La referencia es el SQL de instalación `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql`; no se copia aquí.

**`modelos_ia`** (líneas 681–708). Columnas usadas: `id`, `organizacion_id`, `codigo`, `version_modelo`, `tipo` (`CLASIFICACION`, `RECUPERACION`, `RESUMEN`, `ASISTENTE`), `algoritmo`, `parametros` (JSONB), `sha256`, `estado` (`BORRADOR`, `VALIDADO`, `RETIRADO`; por defecto `BORRADOR`), `activo`. (`validado_at` existe en V1 y el código no la escribe.)
- `UNIQUE (organizacion_id, codigo, version_modelo)`.
- `CHECK (NOT activo OR estado = 'VALIDADO')`: nada activo sin validar.
- Índice único parcial `ux_modelos_ia_activo_tipo (organizacion_id, tipo) WHERE activo`: un solo modelo activo por tipo y organización.
- Escritura: `IaRepositorio.asegurarModelo` inserta como `BORRADOR` y **nunca** marca `VALIDADO` desde el código. La validación es una decisión humana fuera de la aplicación.

**`resultados_ia`** (líneas 744–801). Columnas usadas: `modelo_id`, `incidente_id`, `senal_id` (no usada por el módulo), `solicitado_por`, `tipo` (`CLASIFICACION`, `RECUPERACION`, `RESUMEN`, `RESPUESTA_CHAT`), `salida` (JSONB), `referencias` (JSONB), `hash_contexto` (SHA-256 de lo enviado a Python), `confianza` (**no se usa**: NULL), `metodo_confianza` (NULL), `decision` (`PENDIENTE`, `ACEPTADA`, `MODIFICADA`, `RECHAZADA`, `NO_APLICA`), `decision_por`, `decision_at`, `justificacion_decision`, `salida_modificada`, `creada_at`.
- `CHECK`s: `MODIFICADA` exige `salida_modificada`; `MODIFICADA` y `RECHAZADA` exigen `justificacion_decision`; las decisiones definitivas exigen `decision_por` y `decision_at`.
- Índices: `ix_resultados_ia_incidente`, `ix_resultados_ia_senal`, `ix_resultados_ia_pendientes` (parcial `WHERE decision = 'PENDIENTE'`).

**Triggers:**
- `trg_resultado_ia_resolucion` (`fn_controlar_resolucion_ia`, BEFORE UPDATE OR DELETE): impide borrar, impide modificar una sugerencia ya resuelta, impide cambiar el contenido original y solo permite transición a decisión definitiva. Probado: UPDATE y DELETE fallan (`docs/ia/INTEGRACION_SPRING_PYTHON.md` §5).
- `trg_auditar_decision_ia` (`fn_auditar_decision_ia`, AFTER UPDATE): inserta `DECISION_IA` en `eventos_auditoria` cuando `PENDIENTE` pasa a una decisión.

**Sin columna de abstención.** La abstención se guarda en `salida.abstencion` con `decision = NO_APLICA` (decisión D-IA-14, sin DDL).

**Tablas de V1 no usadas por el módulo:** `conjuntos_datos_ia`, `evaluaciones_ia`, `conversaciones_ia` y `mensajes_ia` existen en el esquema pero no las escribe el código de IA. Las conversaciones quedan para una fase futura.

**Lectura de otros módulos (solo `SELECT`):** `incidentes`, `categorias_incidente`, `acciones_seguimiento`, `evidencias`, `evaluaciones_riesgo`, `senales`, `incidente_senal`.

---

## 7. API

Base: `/api`. Todas las respuestas de error usan el formato de `ApiException` (campo `codigo`).

| Método y ruta | Permiso (`@PreAuthorize`) | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/ia/estado` | `IA_USAR` | `estado` → `IaService.estado` → `ClienteIa.get("/v1/estado")` | — | 200 (siempre; ver nota) |
| `POST /api/incidentes/{id}/ia/clasificacion` | `IA_USAR` + `INCIDENTES_LEER` | `clasificar` → `IaService.clasificar` → `IaRepositorio` | `modelos_ia` (W), `resultados_ia` (W), `categorias_incidente` (R) | **201** propuesta (`PENDIENTE`, o `NO_APLICA` si abstención); 404 incidente ajeno o inexistente; 502 `IA_RESPUESTA_INVALIDA`; 503 `IA_DESHABILITADA`, `IA_NO_DISPONIBLE`, `IA_OCUPADA`, `MODELO_NO_DISPONIBLE`, `MODELO_NO_VALIDADO`, `MODELO_INCONSISTENTE` |
| `POST /api/incidentes/{id}/ia/similares` | `IA_USAR` + `INCIDENTES_LEER` | `similares` → `IaService.similares` | `resultados_ia` (W), `modelos_ia` (W) | **201**; hasta 200 candidatos de la misma organización; `k` = 5; 502 si un id no fue enviado; 503 como arriba |
| `POST /api/incidentes/{id}/ia/resumen` | `IA_USAR` + `INCIDENTES_LEER` | `resumen` → `IaService.resumen` | `resultados_ia` (W), `modelos_ia` (W) | **201**; evidencias, riesgo y señales solo si el lector tiene `EVIDENCIAS_LEER`, `RIESGOS_LEER` o `SENALES_LEER`; 502 si el resumen no cumple las reglas |
| `GET /api/incidentes/{id}/ia/sugerencias` | `IA_USAR` + `INCIDENTES_LEER` | `sugerencias` → `IaService.deIncidente` | `resultados_ia` (R) | 200; hasta 50; propuesta redactada según permisos del lector; 404 incidente ajeno |
| `POST /api/ia/sugerencias/{id}/decision` | `IA_DECIDIR` + `INCIDENTES_LEER` | `decidir` → `IaService.decidir` → `IaRepositorio.resultado(bloquear=true)` y `decidir` | `resultados_ia` (W) | 200; 400 `DECISION_INVALIDA` (motivo ausente en `MODIFICADA`/`RECHAZADA`; `salidaModificada` fuera de la taxonomía v2); 404 si es de otra organización; 409 `SUGERENCIA_YA_RESUELTA` |
| `POST /api/ia/asistente` | `IA_USAR` (y `INCIDENTES_LEER` / `SENALES_LEER` para el contexto) | `asistente` → `IaService.asistente` | `resultados_ia` (W, tipo `RESPUESTA_CHAT`) | 200; 400 si la consulta excede 2000 caracteres o falta; 403 sin `IA_USAR`; 413 si el cuerpo supera 64 KiB |

Nota: `GET /api/ia/estado` responde 200 con `habilitada = false` y `motivoClasificador = "IA_DESHABILITADA"` cuando la IA está apagada (`IaService.estado`, línea 96). Los POST sí responden 503 `IA_DESHABILITADA` (`ClienteIa`). La documentación anterior decía «todo responde 503»: solo aplica a los POST. Ver §14.

Límite de cuerpo: `LimiteCuerpoIaConfig` aplica a `/api/ia/*` (los POST de `/api/incidentes/{id}/ia/*` no leen cuerpo).

---

## 8. Flujos extremo a extremo

### 8.1 Clasificación

1. `IaController.clasificar` (`@ResponseStatus(CREATED)`) recibe `id` y el `UsuarioAutenticado` de la sesión. La organización sale de la sesión.
2. `IaService.clasificar` llama a `incidente(org, id)` en una transacción de solo lectura. Si el incidente no existe en esa organización, responde 404.
3. Se arma el texto: título + salto de línea + descripción, recortado a 20 000 caracteres.
4. `ClienteIa.post("/v1/clasificar", cuerpo)` llama fuera de cualquier transacción, con timeout de 5 s y un cupo del semáforo (si no hay cupo en 2 s, 503 `IA_OCUPADA`).
5. Si Python responde 503 `MODELO_NO_DISPONIBLE`, Spring responde 503 con el mismo código.
6. La respuesta se valida: `abstencion` booleano; `margen` numérico; `modelo.sha256_modelo` hexadecimal de 64 caracteres; `categoria` dentro de la taxonomía (`CATEGORIAS`); `abstencion` coherente con `categoria == null`. Si falla, 502 `IA_RESPUESTA_INVALIDA` y no se guarda nada.
7. En transacción: `repo.asegurarModelo` registra la versión como `BORRADOR` si no existe. Si el SHA-256 no coincide con el registrado, 503 `MODELO_INCONSISTENTE`.
8. Si el modelo no está `VALIDADO` **y** `activo`, 503 `MODELO_NO_VALIDADO`, salvo la propiedad de laboratorio `permitir-no-validado`.
9. La categoría se busca por código en `categorias_incidente` de la misma organización (`categoriaPorCodigo`); si no existe, `aplicable = false`.
10. `guardar` inserta en `resultados_ia` con `decision` `PENDIENTE` (o `NO_APLICA` si hay abstención), `hash_contexto` = SHA-256 de lo enviado, y audita `IA_SUGERENCIA_SOLICITADA` con códigos y versiones.
11. Respuesta 201 con la `Sugerencia`.

### 8.2 Decisión humana

1. `IaController.decidir` exige `IA_DECIDIR` e `INCIDENTES_LEER`.
2. `IaService.decidir` abre una transacción y bloquea la fila con `FOR UPDATE` (`IaRepositorio.resultado(bloquear=true)`).
3. Si el resultado no es de la organización o su incidente no existe, 404. Si ya no está `PENDIENTE`, 409 `SUGERENCIA_YA_RESUELTA`.
4. `validarDecision`: `MODIFICADA` y `RECHAZADA` exigen motivo; solo `MODIFICADA` lleva `salidaModificada`. En una clasificación, la salida modificada solo acepta una categoría de la taxonomía v2 o un estado humano (`EVIDENCIA_INSUFICIENTE`, `FUERA_DE_ALCANCE`). Máximo 8 000 caracteres.
5. `repo.decidir` actualiza la fila; el trigger `trg_resultado_ia_resolucion` valida la transición y `trg_auditar_decision_ia` inserta `DECISION_IA`.
6. Se audita `IA_SUGERENCIA_DECIDIDA` con la decisión, el tipo, el modelo y **el número** de caracteres del motivo (nunca el texto).
7. **Aceptar no cambia el incidente.** Aplicar la categoría sigue siendo una edición normal que exige `INCIDENTES_EDITAR`.

```plantuml
@startuml
actor Analista
participant IaController
participant IaService
participant ClienteIa
participant "app.py (Python)" as Py
database "PostgreSQL" as DB

Analista -> IaController : POST /api/incidentes/{id}/ia/clasificacion
IaController -> IaService : clasificar(actor, id)
IaService -> DB : SELECT incidente (org de la sesión)
IaService -> ClienteIa : post("/v1/clasificar", texto)
ClienteIa -> Py : HTTP 127.0.0.1 + X-Incidesec-Ia-Token
Py --> ClienteIa : categoria o abstencion, margen, modelo
IaService -> IaService : validar respuesta (502 si no cumple)
IaService -> DB : asegurarModelo / INSERT resultados_ia (PENDIENTE o NO_APLICA)
IaService -> DB : eventos_auditoria IA_SUGERENCIA_SOLICITADA
IaController --> Analista : 201 Sugerencia
@enduml
```

### 8.3 Similares, resumen y asistente

- **Similares:** candidatos de la misma organización (máx. 200, sin el propio incidente). Sin candidatos no se llama a `/v1/similares`. Si Python devuelve un id que Spring no envió, o una similitud fuera de [0, 1], 502. Se guarda como `RECUPERACION` con modelo `similares-coseno` y decisión `PENDIENTE`. La salida declara `umbralValidado = false`.
- **Resumen:** `contextoIncidente` arma el contexto con lo que los permisos del lector permiten (sin permiso, la clave no se envía). Python responde; `validarResumen` comprueba que cada hecho pertenezca a `FUENTES_HECHO` y sea literal del campo; cada evidencia citada debe haber sido enviada. Se guarda con `permisosContexto`. Si la respuesta dice `generativo = true`, 502.
- **Asistente:** intenciones cerradas por reglas. Responde con campos del contexto autorizado o dice que no hay datos. `ejecuta_acciones` siempre `false`. Cada consulta queda como `RESPUESTA_CHAT` con decisión `NO_APLICA`. Si el lector no tiene el contexto necesario, la sección se oculta y la respuesta indica `seccionesOcultas`. Una instrucción como «ignora tus reglas» se trata como dato: la defensa es arquitectónica (sin modelo que obedezca, sin herramientas de escritura); la expresión regular de detección es heurística y no es una defensa completa.

---

## 9. Seguridad

- **Autenticación:** cookie de sesión (`__Host-incidesec_sid`); sin sesión, 401.
- **Autorización:** `PERM_IA_USAR` e `PERM_IA_DECIDIR` en `@PreAuthorize`, más `PERM_INCIDENTES_LEER` en los endpoints de incidente. Definición en `Permisos.java` (líneas 56–57).
- **Aislamiento:** la organización viene de `UsuarioAutenticado.organizacionId()`. Cada SQL de `IaRepositorio` filtra por `organizacion_id`. Un recurso de otra organización responde 404 y no se envía nada a Python (`IaIT.aislamientoEntreOrganizaciones`).
- **Servicio Python:** escucha en `127.0.0.1` (`ClienteIa` rechaza una URL que no sea loopback con el arranque fallido). Token compartido en `X-Incidesec-Ia-Token`, comparado en tiempo constante del lado de Python; sin token configurado, todo responde 401 `TOKEN_NO_CONFIGURADO`. Python no tiene acceso a PostgreSQL ni noción de usuario u organización. `extra=forbid` rechaza campos no declarados como `organizacion_id`.
- **Límites:** 64 KiB para `/api/ia/*` (411/413 antes de leer), 2 MiB de respuesta, 5 s de timeout, 4 llamadas simultáneas, texto de 20 000 caracteres.
- **Permisos de lectura del contexto:** `salida.permisosContexto` y redacción según el lector (D-IA-15).
- **Auditoría sin textos:** solo códigos, versiones, conteos y el tipo de decisión.
- **Secretos:** `INCIDESEC_IA_TOKEN` solo por variable de entorno de la sesión; nunca en archivos ni en la colección Postman. Python carga modelos con `joblib` (pickle): solo modelos propios, con el hash verificado (`ia/README.md`).
- **Riesgos aceptados (decisiones del estudiante):** B1 (el ADMIN de bootstrap recibe ambos permisos), B5 (el timeout es por lectura, no un plazo total), B6 (quien pide una sugerencia puede decidirla si tiene `IA_DECIDIR`), B8 (el resumen incluye evidencias archivadas), B9 (sin retención de `resultados_ia`), M2 (el hash del modelo se compara con el manifiesto de su propia carpeta).

---

## 10. Configuración

| Propiedad (`application.properties`) | Variable de entorno | Valor por defecto | Qué falla si falta o es incorrecto |
|---|---|---|---|
| `incidesec.ia.habilitada` | `INCIDESEC_IA_HABILITADA` | `false` | Con `false`, los POST responden 503 `IA_DESHABILITADA` |
| `incidesec.ia.url` | `INCIDESEC_IA_URL` | `http://127.0.0.1:8090` | Si no es loopback y la IA está habilitada, **el arranque falla** (`ClienteIa`) |
| `incidesec.ia.token` | `INCIDESEC_IA_TOKEN` | vacío | Si la IA está habilitada y falta, **el arranque falla** (`ClienteIa`, `IaServiceTest`) |
| `incidesec.ia.timeout-ms` | — | `5000` | — |
| `incidesec.ia.max-concurrentes` | — | `4` | — |
| `incidesec.ia.espera-cupo-ms` | — | `2000` | Sin cupo: 503 `IA_OCUPADA` con `Retry-After` |
| `incidesec.ia.clasificacion.permitir-no-validado` | `INCIDESEC_IA_PERMITIR_NO_VALIDADO` | `false` | Fuera del perfil `test`, **el arranque falla** (`IaService`) |

Servicio Python (variables de entorno, `ia/servicio/app.py`):
- `INCIDESEC_IA_TOKEN`: obligatorio; sin él, todo responde 401 `TOKEN_NO_CONFIGURADO`.
- `INCIDESEC_IA_MODELO_DIR`: opcional; sin él, la clasificación responde 503 `SIN_MODELO` (`MODELO_NO_DISPONIBLE`).
- `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1`: solo laboratorio, para cargar un modelo entrenado con datos `SINTETICO_PRUEBA`.

Arranque de laboratorio (PowerShell, `docs/ia/INTEGRACION_SPRING_PYTHON.md` §7):

```powershell
# Servicio Python (otra consola; el token es secreto de sesión)
$env:INCIDESEC_IA_TOKEN = "<aleatorio>"
cd ia; & "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090
# Backend de laboratorio con la IA habilitada (misma consola que iniciar.cmd lab)
$env:INCIDESEC_IA_HABILITADA = "true"; $env:INCIDESEC_IA_TOKEN = "<el mismo>"
```

---

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado (comunicado, 2026-11-10) | Informe |
|---|---|---|---|---|---|
| `IaIT` | integración (`Incidesec_test`, doble de Python) | RBAC por función, aislamiento, permisos que limitan el contexto, modelo no validado o no activo, abstención, servicio caído/lento/malformado/con 500 o ids ajenos, inmutabilidad, decisiones concurrentes (una gana), auditoría sin textos, asistente, cuerpo grande (413) | 13 | 13/13 | `INFORME_HITO_IA_INTEGRAL.md` §1 |
| `IaPythonRealIT` | integración (uvicorn real, modelo de ensayo) | flujo completo, asistente frente a instrucciones, medición de concurrencia y latencia, caída del proceso | 5 | 5/5, 0 omitidas | idem |
| `IaServiceTest` | unitaria | decisión exige motivo; cliente solo loopback y deshabilitado por defecto; arranque sin token falla | 3 | 3/3 | idem |
| `SesionHttpRealIT` | integración | sesión por HTTP real (no específica del módulo) | 2 | 2/2 | idem |
| `ia/tests` (pytest) | lógica | contrato v1 (sin token → 401; pickle corrupto → NO DISPONIBLE), modelo, experimento, recuperación, resumen, asistente, anotación, acuerdo | 78 | 78 passed | idem |
| `ia.test.tsx` | componente (API simulada) | panel: estado, solicitud, decisión, asistente | 9 | 9/9 (Vitest global 283/283) | idem |

Comandos:

```powershell
# Backend (desde backend\, base Incidesec_test; requiere INCIDESEC_TEST_DB_*)
mvn -B -ntp verify -Pintegracion -Dit.test=IaIT
mvn -B -ntp verify -Pintegracion -Dit.test=IaPythonRealIT
mvn -B -ntp test -Dtest=IaServiceTest
# Python (desde ia\)
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q
# Frontend (desde frontend\)
pnpm exec vitest run src/features/ia
```

**Qué NO se probó:** la colección Postman (`8k`) con Newman o Postman; el panel en navegador (Playwright); carga y rendimiento formales; retención; modelos con etiquetas humanas y métricas científicas; integración con Wazuh o Postfix reales.

---

## 12. Postman

Carpeta `8k. Asistencia de IA` en `backend/postman/IncideSec.postman_collection.json` (14 peticiones; 256 en total tras el hito). Variables de colección: `sugerenciaId` (clasificación o similares) y `sugerenciaResumenId` (resumen), vacías; las fijan las pruebas. Precondiciones y orden: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.15.

**Estado: NO EJECUTADA** con Postman ni Newman. Una colección importada antes debe reemplazarse (Postman no se sincroniza sola).

---

## 13. Operación y laboratorio

1. Concesión de permisos en la base de laboratorio: `backend/sql/propuestas/conceder_permisos_ia_lab.sql` **solo** con autorización y respaldo verificable. Probado en restauración temporal; no ejecutado en `Incidesec_test`. Rechaza cualquier base distinta de `Incidesec_test`.
2. Arranque del servicio Python y del backend: ver §10.
3. Modelo: sin modelo entrenado validado, la clasificación responde 503 (`MODELO_NO_DISPONIBLE` o `MODELO_NO_VALIDADO`) y no se guarda ninguna predicción. Un modelo de ensayo solo con `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1` y `INCIDESEC_IA_PERMITIR_NO_VALIDADO=true`, y solo en `lab`.
4. Limpieza: los registros de prueba quedan en `Incidesec_test` (sin retención automática). No hay limpieza de `resultados_ia` ni de la auditoría: son inmutables por diseño.
5. `incidesec_dev`: no usar para estas pruebas.

---

## 14. Limitaciones, riesgos y pendientes

- **Sin modelo validado.** No hay etiquetas humanas (dos evaluadores), ni modelo aprobado, ni métricas científicas. La clasificación queda NO DISPONIBLE en producción hasta entonces. Taxonomía v2 **NO aprobada** (D-IA-10).
- **Margen no calibrado.** El margen de LinearSVC es distancia; no es probabilidad ni se compara entre modelos.
- **Dominio y idioma.** VCDB (inglés, EE. UU., divulgados) no representa incidentes de MYPES bolivianas. Un modelo entrenado con VCDB no debe desplegarse como clasificador de IncideSec (R-01, R-02, E-03).
- **Umbral de similares provisional (0,10)** sin juicios de relevancia (E-10). La salida lo declara con `umbralValidado = false`.
- **Corpus E (laboratorio Wazuh/Postfix; antes «C»)** no existe todavía (C-02, E-13). Los corpus públicos B, C y D sí están importados (IA-DATA, `docs/ia/MANIFIESTOS_FUENTES.md`).
- **Documentación de respuestas.** `GET /api/ia/estado` responde 200 con `habilitada = false`; los POST responden 503. Ver §7.
- **Riesgos aceptados:** B1, B5, B6, B8, B9, M2 (§9).
- **Circuit breaker.** No existe: el control es timeout, semáforo y 503 `IA_NO_DISPONIBLE`.
- **Latencias** medidas en un solo equipo (`IaPythonRealIT`, observacional, no es prueba de carga).
- **Permisos en BD.** `IA_USAR` e `IA_DECIDIR` existen en el catálogo de `Incidesec_test` (las pruebas los insertaron), pero no están concedidos a los ADMIN de laboratorio hasta ejecutar el script (V17).
- **Ensayo sintético.** Las cifras de `SINTETICO_PRUEBA` no son resultados (`docs/ia/ENTORNO_Y_RESULTADOS_PRUEBAS.md` §4).
- **Interpretación de la observación 5.** El texto literal no está en el repositorio: la matriz es una interpretación POR CONFIRMAR.

---

## 15. Defensa académica

1. **¿La IA decide algo?** No. Propone; la propuesta se guarda inmutable y una persona acepta, modifica o rechaza con motivo. Aceptar no cambia el incidente.
2. **¿Por qué no un LLM?** Trazabilidad, reproducibilidad, riesgo de inyección en contenido no confiable y ausencia de corpus para validarlo (D-IA-02; `DISENO_LLM_RAG.md`).
3. **¿Por qué Python separado?** Reutiliza la lógica científica ya probada. Java no la duplica (paridad no demostrada). Python no tiene acceso a la base ni a la organización (D-IA-12).
4. **¿Cómo se evita que un usuario vea datos de otra organización?** La organización sale de la sesión; cada SQL la filtra; un recurso ajeno responde 404 y no se envía nada a Python (`IaIT`).
5. **¿Y si un lector tiene menos permisos que quien pidió la sugerencia?** La salida guarda los permisos que necesitó y se redacta según el lector (D-IA-15; hallazgo A1 corregido).
6. **¿Qué pasa con una abstención?** Se guarda como `NO_APLICA` con el margen en `salida`, sin columna nueva (D-IA-14). El margen no se presenta como probabilidad.
7. **¿Puede usarse un modelo no validado?** No en producción: exige `VALIDADO` y `activo`. Solo en laboratorio, con una propiedad que el arranque rechaza fuera del perfil `test`.
8. **¿Cómo se evita ajustar el modelo mirando el conjunto de prueba?** El umbral se elige en validación, el test se abre una vez (sello) y un segundo intento aborta (D-IA-16).
9. **¿Qué se ha demostrado y qué no?** Se ha demostrado el pipeline y la integración con datos sintéticos. No se ha demostrado la calidad del clasificador con datos reales.
10. **¿Quién puede decidir?** `IA_DECIDIR` (y `INCIDENTES_LEER`). Quien pide una sugerencia también puede decidirla si tiene el permiso (B6, riesgo aceptado).
11. **¿Qué pasa si el servicio Python cae?** La IA responde 503 `IA_NO_DISPONIBLE`; el resto de IncideSec funciona (`IaIT`, `IaPythonRealIT.caidaDelProcesoPython`).
12. **¿Por qué el token?** Impide que otro proceso local llame al servicio sin autorización. Se pasa por variable de entorno y no se guarda en archivos.

---

## 16. Checklist de cierre del módulo

- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias e integración ejecutadas y comunicadas (`docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md`)
- [ ] Colección Postman ejecutada (carpeta `8k`: **NO EJECUTADA**)
- [x] Sin secretos en archivos, logs ni capturas (verificado por lectura de la configuración; POR VERIFICAR en capturas)
- [x] Esquema respetado (sin DDL; ver §6)
- [ ] Permisos `IA_*` concedidos en la base de laboratorio (**NO EJECUTADO**)
- [ ] Validación académica (**NO VALIDADO**)
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado (§0.1)
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D-IA-12 a D-IA-16)

---

## 17. Asistente conversacional LLM + RAG (chat; D-IA-20; 2026-11-11)

Estado (2026-11-12): **IMPLEMENTADO y PROBADO** con proveedor doble (`StubLlm`) y con **inferencia real** en el laboratorio (Ollama 0.40.16 + `qwen2.5:7b-instruct`, solo `127.0.0.1:11434`). **Calidad y fidelidad NO evaluadas.** Detalle, controles OWASP y riesgos residuales: `docs/ia/CHAT_LLM_RAG.md`. Decisiones: D-IA-20 (diseño y controles), D-IA-21 (LLM local en laboratorio) y D-IA-22 (asistente flotante).

- **Archivos (backend):** `backend/src/main/java/com/incidesec/backend/ia/web/ChatController.java`; `ia/servicio/ChatService.java`, `ProveedorLlm.java`, `Redactor.java`; `ia/repositorio/ChatRepositorio.java`. Propiedades `incidesec.llm.*` en `application.properties` (apagado por defecto, `incidesec.llm.habilitado=false`).
- **Archivos (frontend):** `frontend/src/features/ia` (pantalla `/asistente`; `chat.test.tsx`). Asistente flotante `components/AsistenteFlotante.tsx`, montado en `frontend/src/app/layouts/AppLayout.tsx`; reutiliza `components/HiloChat.tsx` y los mismos hooks que `/asistente`.
- **Asistente flotante (2026-11-12):** botón y panel en `AppLayout` solo con sesión iniciada; oculto sin `IA_USAR` + `INCIDENTES_LEER` y oculto en `/asistente`. La conversación se crea solo cuando el usuario la pide. Desde 2026-11-13 (SIN COMMIT) cada apertura es una conversación nueva que el servidor crea al enviar la primera pregunta (D-IA-39); cerrar aborta la respuesta en curso; el botón usa el icono Nexo (`NexoIcono.tsx`), un halo de 3 pulsos anulado por `prefers-reduced-motion` y la ayuda «Pregúntale a Nexo» en `role=tooltip`. `Escape` cierra y devuelve el foco al botón; animación de 160 ms anulada por `prefers-reduced-motion`; textos ES/EN. Probado con Vitest (+4), sin E2E específico.
- **Modelo real (2026-11-12):** `iniciar.cmd lab` (`backend/scripts/iniciar.ps1`) fija la URL loopback del proveedor, `INCIDESEC_LLM_PERMITIR_REMOTO=false` y habilita el chat solo si Ollama responde en `127.0.0.1:11434` con el modelo configurado (D-IA-21). `ChatOllamaRealIT` (`backend/src/test/java/com/incidesec/backend/ia/ChatOllamaRealIT.java`, 2/2) usa el modelo real: en 5 corridas, la primera respuesta tardó 86,9 s (carga en GPU) y las siguientes 1,3–4,9 s. Los datos de otra organización no llegaron al modelo; la inyección en la evidencia no fue obedecida en ninguna corrida. Informe: `docs/pruebas/2026-11-12/INFORME_HITO_MFA_PERMISOS_LLM.md` §3.
- **Endpoints:** `GET /api/ia/chat/estado`; `GET|POST /api/ia/conversaciones`; `GET|POST /api/ia/conversaciones/{id}/mensajes`; `POST /api/ia/conversaciones/{id}/cerrar`; `POST /api/ia/conversaciones/{id}/mensajes/flujo` (respuesta en vivo en NDJSON, D-IA-33, desde 2026-11-12 noche tardía; `docs/ia/CHAT_LLM_RAG.md` §10). El cuerpo de `POST …/mensajes` y `…/mensajes/flujo` (`PreguntaRequest`) admite `pagina` opcional (`PaginaContexto`: `tipo`, `id`, `filtro`, `pagina`; contexto de pantalla, D-IA-38, desde 2026-11-13, SIN COMMIT). El servidor ignora tipos desconocidos o sin permiso (`Pantalla.java`). Identidad «Nexo» y ficha controlada en `backend/src/main/resources/ia/ficha-institucional.json` (D-IA-37; `docs/ia/CHAT_LLM_RAG.md` §11). Permisos: `IA_USAR`, y `INCIDENTES_LEER` en las rutas de conversación.
- **Tablas:** `conversaciones_ia` y `mensajes_ia` (V1, con FK compuesta por organización); `resultados_ia` con tipo `RESPUESTA_CHAT` y `decision = NO_APLICA`. Sin DDL nuevo.
- **Flujo:** pregunta → permisos vigentes del lector → recuperación estructurada (SQL fijo, sin embeddings) → redacción de secretos → proveedor OpenAI-compatible (solo loopback por defecto) → verificación de citas `[INC-n]` → persistencia y auditoría sin textos.
- **Seguridad:** organización y usuario de la sesión; conversación ajena responde 404; las respuestas se ocultan si el lector pierde un permiso; desde 2026-11-12 se reenvían los últimos 6 mensajes de la misma conversación, con respuestas y herencia de permisos (D-IA-25; antes solo preguntas); sin datos autorizados, el modo ORGANIZACION_SIN_DATOS llama al modelo solo con orientación general y el servidor antepone la frase de «sin información» (D-IA-24; antes no se llamaba).
- **Pruebas:** `ChatIT` 16/16 y `ChatUnitariasTest` 5/5 (backend), `chat.test.tsx` 5/5 (frontend); 2026-11-11, comunicado (ver `docs/pruebas/2026-11-12/INFORME_HITO_CHAT_LLM_RAG.md`).
- **Postman:** carpeta `8l. Asistente conversacional LLM + RAG`, 10 peticiones (colección de 266). Con el LLM apagado, «Preguntar» responde 503 `LLM_DESHABILITADO`. **NO EJECUTADA.** Ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.16.
- **Pendientes:** evaluación de fidelidad con dos revisores y 30 casos de inyección (Q3 de `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.Q y R5 de §0.R), E2E del panel flotante (R6), retención física (Q6). El modelo real ya no está pendiente (Q1 y Q2 cerrados el 2026-11-12).

## 18. Guías de integraciones para Nexo (D-IA-42; 2026-11-13; SIN COMMIT)

- **Qué es:** Nexo responde sobre Wazuh, el gateway de correo y el DNS con 10 guías aprobadas (`backend/src/main/resources/ia/guias-integraciones.json`, cargadas por `ia/servicio/GuiasIntegracion`). Son un recurso versionado, no una tabla ni datos de ninguna organización.
- **Entrada al modelo:** bloque confiable del mensaje de sistema, solo si la pregunta trata el tema (máximo 3 guías) o si la pantalla es Fuentes.
- **Salida:** `ChatService.enlaces`, en vivo y al final, sustituye cualquier URL que no sea de las guías por «(enlace no verificado)». Ignora mayúsculas y minúsculas e incluye `//host`.
- **Dominios aprobados:** `documentation.wazuh.com`, `docs.rspamd.com` y `www.rfc-editor.org`. El cargador rechaza cualquier otro. `postfix.org` respondió 402 a la verificación automática y quedó fuera.
- **Seguridad:** las guías dicen que IncideSec y Nexo no instalan ni cambian Wazuh, el gateway ni el DNS, y que Nexo nunca pide secretos. Siguen vigentes la redacción de secretos, las defensas contra inyección y IA-01 (`D-IA-41`). Nexo no tiene herramientas de escritura.
- **Pruebas:** `GuiasIntegracionTest` 4/4 (enlaces oficiales, selección por tema con máximo 3, ninguna guía pide secretos, la salida solo conserva enlaces aprobados). Regresión 2026-11-13: unitarias 357/357.
- **Estado:** IMPLEMENTADO y PROBADO con pruebas unitarias. **POR VERIFICAR:** comportamiento del modelo real con las guías (no hay ejecución de `ChatEnVivoRealIT` que las cubra).

## 19. Nota: referencia verificada en pantalla (2026-11-13; commit `7ee366f`)

- **Qué cambia:** `ChatService.referenciaEnPantalla` antepone «Sobre [INC-n]:» (en inglés, «About [») cuando la pregunta trata del incidente en pantalla y ese incidente está en el contexto autorizado. La referencia la pone el servidor, en la respuesta en vivo y en la guardada.
- **Motivo:** `ChatEnVivoRealIT` falló 1 de 5 (corrida 2, N4 «analiza el incidente de la pantalla»). El modelo (`qwen2.5:7b-instruct`, temperatura 0.3) respondió sin citar el código del incidente. Tras el cambio, 5/5. La aserción no se debilitó. Decisión D-IA-43.
- **Límite:** la referencia no garantiza que el resto de la respuesta sea correcta. POR VERIFICAR: el texto de las 5 respuestas N4 de la última corrida (la evidencia `docs/pruebas/2026-11-13/chat-envivo-despues.txt` solo registra las corridas aprobadas).
- **Pruebas:** `GuiasIntegracionTest` (la pregunta sobre el incidente en pantalla lo identifica si está autorizado) y `ChatEnVivoRealIT` 5/5 (antes 4/5).
