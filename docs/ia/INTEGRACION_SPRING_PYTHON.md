# Integración operativa Spring Boot ↔ Python (fase IA-8)

Fecha: 2026-11-10. Estado: **IMPLEMENTADO y PROBADO**. Las pruebas de integración usan `Incidesec_test` y dos variantes del servicio: un doble (`IaIT`) y el **servicio Python real** (`IaPythonRealIT`). **No VALIDADO**: no hay un modelo de clasificación entrenado con etiquetas humanas y nadie lo aprobó. La decisión E-08 (aprobar el servicio auxiliar) sigue en manos del estudiante.

## 1. Decisión: servicio auxiliar FastAPI en 127.0.0.1

| Alternativa | Ventaja | Inconveniente | Veredicto |
|---|---|---|---|
| **A. FastAPI auxiliar en loopback** (elegida) | Reutiliza el código Python ya probado: TF-IDF, LinearSVC, resumen y asistente. El modelo se carga una vez y cada respuesta tarda ~15 ms. Contrato HTTP versionado y fácil de probar. | Un proceso más que arrancar y vigilar. Exige Python en el servidor. | Elegida: es la menor complejidad que **no** duplica la lógica científica. |
| B. Proceso hijo por petición (CLI) | Sin servidor | Importar scikit-learn tarda ~1 s por petición. No hay control de concurrencia y el modelo se recarga cada vez. | Descartada |
| C. Portar la inferencia a Java | Sin Python en producción | Duplica el tokenizador y el TF-IDF de scikit-learn, y cualquier diferencia invalida la evaluación científica. Recuperación, resumen y asistente se reescribirían. | Descartada. Podría reconsiderarse solo con pruebas de paridad bit a bit. |
| D. LLM o servicio externo | Lenguaje natural | Coste, datos sensibles fuera de la máquina y sin evaluación posible en el plazo | Fuera de alcance (ver `DISENO_LLM_RAG.md`) |

## 2. Reparto de responsabilidades

- **Spring Boot**:
  - autentica (cookie + CSRF, sin cambios);
  - toma la organización de la sesión;
  - autoriza con RBAC;
  - lee PostgreSQL y elige qué registros enviar según los permisos del usuario;
  - valida la respuesta;
  - guarda la propuesta inmutable;
  - registra la decisión humana y audita.
- **Python**: calcula sobre lo recibido. No tiene acceso a PostgreSQL, ni credenciales de BD, ni noción de organización o usuario. No guarda estado entre llamadas y no ejecuta acciones.

## 3. Contrato v1 (`ia/servicio/app.py`)

| Ruta | Entrada | Salida | Errores |
|---|---|---|---|
| `GET /v1/estado` | — | `clasificador` (disponible, motivo, versión, SHA-256, estado, datos de ensayo, taxonomía, umbral) y `mecanismos` (versiones) | 401 sin token |
| `POST /v1/clasificar` | `{texto}` (≤ 20 000) | `categoria` o null, `abstencion`, `margen`, `umbral`, `modelo` | 503 `MODELO_NO_DISPONIBLE` (`SIN_MODELO`, `MODELO_INVALIDO`, `MODELO_ENSAYO_NO_PERMITIDO`, `MANIFIESTO_INCOMPLETO`) |
| `POST /v1/similares` | `{consulta:{campos}, documentos:[{id, campos}] ≤ 200, k ≤ 20}` | `resultados` [id, similitud], `umbral`, `umbral_validado: false`, `sin_antecedentes` | 422 |
| `POST /v1/resumen` | `{contexto}` | resumen estructurado (`hechos`, `evidencias_consultadas`, `acciones_registradas`, `incertidumbres`, `datos_desconocidos`, `advertencias`, `generativo: false`) | 422 |
| `POST /v1/asistente` | `{consulta ≤ 2000, contexto}` | `intencion`, `texto`, `referencias`, `advertencias`, `rechazada`, `ejecuta_acciones: false` | 422 |

Límites del servicio:
- `extra=forbid`: un `organizacion_id` enviado por un cliente da 422.
- Cuerpo de 5 MiB como máximo, con `Content-Length` obligatorio (411/413).
- Un 422 no repite la entrada, que podría contener texto de un incidente.
- Un 500 es genérico.
- Token compartido **obligatorio** (`X-Incidesec-Ia-Token`), comparado en tiempo constante. Si no está configurado, todo responde 401 `TOKEN_NO_CONFIGURADO`.
- Un modelo entrenado con datos de ensayo solo se carga con `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1`.
- El umbral de abstención sale del manifiesto congelado en validación; no se configura a mano.

## 4. Límites del lado de Spring (`ClienteIa`, `IaService`)

- `incidesec.ia.url` debe ser de loopback. Si no lo es, la aplicación no arranca: el texto de los incidentes no sale de la máquina.
- Con la IA habilitada, `incidesec.ia.token` es obligatorio; si falta, el arranque falla.
- `incidesec.ia.clasificacion.permitir-no-validado=true` solo se admite con el perfil `test` (laboratorio); en otro perfil, el arranque falla.
- El cuerpo de `/api/ia/*` admite 64 KiB como máximo y se rechaza antes de leerlo: 413, o 411 si llega por trozos.
- **Lo guardado se sirve según los permisos de quien lee** (hallazgo A1 de la auditoría). Cada propuesta guarda en `salida.permisosContexto` los permisos que necesitó su contexto:
  - sin `EVIDENCIAS_LEER`, el lector no ve evidencias;
  - sin `RIESGOS_LEER`, no ve el riesgo;
  - sin `SENALES_LEER`, no ve las señales;
  - si su contexto le falta, una respuesta del asistente se oculta entera;
  - la respuesta indica `seccionesOcultas`.
- Resumen: cada hecho debe tener una fuente de un conjunto cerrado y ser literal del campo enviado. Además, cada evidencia y acción debe existir y el estado debe coincidir. Asistente: referencias solo con prefijos comprobables.
- Tiempo de conexión y de respuesta (`timeout-ms`, 5 s). Respuesta de 2 MiB como máximo.
- Semáforo de 4 llamadas simultáneas. Si en 2 s no hay cupo, responde 503 `IA_OCUPADA` con `Retry-After`.
- Las llamadas a Python ocurren **fuera** de transacciones, para no retener conexiones de la BD.
- Toda respuesta se valida antes de guardarse. Se rechaza con 502 `IA_RESPUESTA_INVALIDA`, sin guardar nada, si:
  - un id de similares no estaba entre los enviados;
  - una evidencia o señal no se envió;
  - el resumen dice ser "generativo";
  - el asistente dice ejecutar acciones;
  - la categoría está fuera de la taxonomía v2.
- Servicio caído, lento o con JSON malformado: 503 `IA_NO_DISPONIBLE`. El resto de IncideSec funciona igual.
- Sin `INCIDESEC_IA_HABILITADA=true`, `GET /api/ia/estado` responde 200 con `habilitada=false` y el motivo `IA_DESHABILITADA`. Las operaciones (clasificación, similares, resumen y asistente) responden 503 `IA_DESHABILITADA`. La interfaz lo muestra así.

## 5. Persistencia sin DDL (tablas V1 existentes)

| Necesidad | Tabla y columna | Regla |
|---|---|---|
| Versión del modelo o mecanismo | `modelos_ia` por organización (`codigo`, `version_modelo`, `sha256`, `estado`) | Se registra como `BORRADOR` y **nunca** se marca VALIDADO desde el código. Si el SHA-256 difiere en la misma versión, responde 503 `MODELO_INCONSISTENTE`. |
| Uso del clasificador | `modelos_ia.estado` y `activo` | Exige `VALIDADO` **y** `activo`, que es una decisión humana (una versión validada pero sustituida no se usa). Si no, responde 503 `MODELO_NO_VALIDADO`, salvo con la propiedad de laboratorio `incidesec.ia.clasificacion.permitir-no-validado`. |
| Propuesta original | `resultados_ia.salida`, `referencias`, `hash_contexto` (SHA-256 de lo enviado) | Inmutable por el trigger `fn_controlar_resolucion_ia` (probado: UPDATE y DELETE fallan). |
| Abstención | `salida.abstencion = true`, `categoriaCanonica = null`, `decision = NO_APLICA` | Sin DDL (decisión E-12). El margen va en `salida.margen` y **no** en `confianza`, porque no es una probabilidad. |
| Decisión humana | `decision`, `decision_por`, `decision_at`, `justificacion_decision`, `salida_modificada` | Solo PENDIENTE → ACEPTADA, MODIFICADA o RECHAZADA, con `FOR UPDATE`. Modificar y rechazar exigen motivo. Una clasificación modificada solo acepta una categoría v2 o un estado humano. |
| Auditoría | Trigger `DECISION_IA`, más `IA_SUGERENCIA_SOLICITADA` / `IA_SUGERENCIA_DECIDIDA` | Solo códigos, versión del modelo y número de caracteres del motivo. **Nunca** textos, motivos ni consultas (probado). |

Aceptar **no** cambia el incidente: aplicar la categoría sigue siendo una edición normal que exige `INCIDENTES_EDITAR`. Las conversaciones (`conversaciones_ia`, `mensajes_ia`) no se usan todavía. Cada consulta al asistente queda como un `resultados_ia` de tipo `RESPUESTA_CHAT` con decisión `NO_APLICA`.

## 6. Endpoints de IncideSec (`IaController`)

| Método y ruta | Permisos | Resultado |
|---|---|---|
| `GET /api/ia/estado` | `IA_USAR` | disponibilidad real (sin inventar) |
| `POST /api/incidentes/{id}/ia/clasificacion` | `IA_USAR` + `INCIDENTES_LEER` | 201 propuesta / 503 sin modelo o sin validar |
| `POST /api/incidentes/{id}/ia/similares` | `IA_USAR` + `INCIDENTES_LEER` | 201: solo incidentes de la misma organización (hasta 200 recientes) |
| `POST /api/incidentes/{id}/ia/resumen` | `IA_USAR` + `INCIDENTES_LEER` | 201. Evidencias, riesgo y señales solo si el usuario tiene `EVIDENCIAS_LEER`, `RIESGOS_LEER` o `SENALES_LEER` |
| `GET /api/incidentes/{id}/ia/sugerencias` | `IA_USAR` + `INCIDENTES_LEER` | propuesta original y decisión |
| `POST /api/ia/sugerencias/{id}/decision` | `IA_DECIDIR` + `INCIDENTES_LEER` | 200 / 400 `DECISION_INVALIDA` / 409 `SUGERENCIA_YA_RESUELTA` / 404 si es de otra organización |
| `POST /api/ia/asistente` | `IA_USAR` (y `INCIDENTES_LEER` / `SENALES_LEER` para el contexto) | Respuesta por reglas, con referencias validadas |

Un incidente de otra organización devuelve 404, y no se envía nada a Python (probado).

## 7. Operación en el laboratorio

```powershell
# 1) Servicio Python (otra consola; el token es un secreto de sesión, nunca va a archivos versionados)
$env:INCIDESEC_IA_TOKEN = "<aleatorio>"
$env:INCIDESEC_IA_MODELO_DIR = "<corrida>\modelo"            # opcional; sin él la clasificación queda NO DISPONIBLE
$env:INCIDESEC_IA_PERMITIR_MODELO_ENSAYO = "1"              # SOLO para demostrar con el modelo de ensayo sintético
cd ia; & "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090
# 2) Backend de laboratorio con la IA habilitada (misma consola que iniciar.cmd lab)
$env:INCIDESEC_IA_HABILITADA = "true"; $env:INCIDESEC_IA_TOKEN = "<el mismo>"
$env:INCIDESEC_IA_PERMITIR_NO_VALIDADO = "true"             # SOLO laboratorio, para ver el modelo de ensayo
```

Para el usuario de laboratorio faltan además los permisos `IA_USAR` e `IA_DECIDIR`: `backend/sql/propuestas/conceder_permisos_ia_lab.sql` está probado en una restauración temporal (+4 filas en `rol_permisos`, idempotente, rechaza otra base) y **no se ejecutó** en `Incidesec_test`.

## 8. Evidencia

| Prueba | Resultado (2026-11-10) |
|---|---|
| `IaIT` (doble de Python, Incidesec_test): RBAC por función, aislamiento, permisos que limitan el contexto, modelo no validado, abstención, servicio caído, lento, malformado, con error 500 o con ids ajenos, inmutabilidad, decisiones, 4 decisiones concurrentes (1 gana), auditoría sin textos, asistente. Tras la auditoría, además: lector con menos permisos (redacción), similares sin antecedentes, cuerpo grande (413), modelo validado pero no activo | 13/13 |
| `IaPythonRealIT` (uvicorn real, token, modelo de ensayo entrenado en la prueba): flujo completo, asistente frente a instrucciones, caída del proceso y medición | 5/5, 0 omitidas |
| Medición en este portátil (`IaPythonRealIT`, observacional, no es una prueba de carga) | Resumen vía Spring + Python: p50 14 ms, p95 16 ms (n = 20). 16 peticiones con 8 hilos: 16 × 201 |
| `IaServiceTest` | 3/3 (incluye: sin token no arranca) |
| Python (`pytest`) | 78 pruebas, contrato v1 incluido (sin token, 401; pickle corrupto, NO DISPONIBLE) |

Riesgos aceptados y documentados (auditoría, sin corregir):
- **M2**: el hash del modelo se compara con el manifiesto de su propia carpeta. El SHA-256 que se registra la primera vez en `modelos_ia` queda como referencia, y una versión con hash distinto se rechaza.
- **B5**: el tiempo de espera es por lectura, no un plazo total.
- **B6**: quien pide una sugerencia también puede decidirla si tiene `IA_DECIDIR`.
- **B8**: el resumen incluye evidencias archivadas.
- **B9**: no hay política de retención de `resultados_ia`.
- **B1**: el ADMIN creado por bootstrap recibe `IA_USAR` e `IA_DECIDIR`, porque recibe todo el catálogo.

Las seis son decisiones pendientes del estudiante.
