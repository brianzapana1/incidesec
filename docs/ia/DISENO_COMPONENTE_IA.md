# Diseno del componente de IA (seccion 3.4 — arquitectura)

Estado: **DISENADO**. Codigo base escrito en `ia/` y NO EJECUTADO. Sin modelo final, sin dataset aprobado, sin metricas. Origen del requisito: `REFERENCIA_ACADEMICA_INCIDESEC.md` (servicio IA en Python: clasificacion textual, busqueda por similitud, resumen; "La IA sugiere, no decide"; RF-13 asistencia mediante IA en la lista de requisitos de alto nivel). El PDF de grado no fue revisado: la redaccion exacta de RF-13 esta POR VERIFICAR.

## 1. Inspeccion del esquema real (V1__esquema_integrado_39_tablas.sql, solo lectura)
| Necesidad | Donde queda en BD | Cubierto |
|---|---|---|
| Propuesta original | `resultados_ia.salida` (JSONB), `tipo`, `referencias`, `hash_contexto`; inmutable por trigger `trg_resultado_ia_resolucion` (`fn_controlar_resolucion_ia`) | Si |
| Decision humana | `resultados_ia.decision` IN (PENDIENTE, ACEPTADA, MODIFICADA, RECHAZADA, NO_APLICA) | Si |
| Salida modificada | `salida_modificada` (obligatoria si MODIFICADA) | Si |
| Motivo | `justificacion_decision`; el CHECK la exige solo en MODIFICADA y RECHAZADA (en ACEPTADA es opcional) | Parcial |
| Usuario / fecha | `decision_por` (FK a usuarios de la misma organizacion), `decision_at` (>= `creada_at`) | Si |
| Version del modelo | indirecta: `modelo_id` -> `modelos_ia.version_modelo` (+ `sha256`, `algoritmo`, `parametros`, `dataset_id`) | Si (por FK) |
| Quien solicito / contexto | `solicitado_por`, `incidente_id`, `senal_id`, `hash_contexto` | Si |
| Confianza | `confianza` 0..1 con `metodo_confianza` obligatorio si hay confianza | Si |
| Auditoria de la decision | trigger `trg_auditar_decision_ia` inserta `DECISION_IA` en `eventos_auditoria`, pero `antes/despues` solo llevan `{decision}` (sin motivo ni salida modificada) | Parcial |
| Abstencion | **Sin columna ni valor de enumeracion**. `confianza` es anulable; `decision` NO_APLICA existe pero sin semantica definida; `tipo` no tiene valor de abstencion | **NO cubierto** |
| Etiquetas del modelo | `conjuntos_datos_ia.etiquetas` JSONB; la categoria del incidente es `incidentes.categoria_id` -> `categorias_incidente` (por organizacion) | Parcial |
| Dataset / evaluacion | `conjuntos_datos_ia` (procedencia obligatoria, licencia, sha256, particiones, anonimizado, version), `evaluaciones_ia` (semilla, baseline, metricas, matriz_confusion, commit_codigo) | Si |
| Estado del modelo | `modelos_ia.estado` BORRADOR/VALIDADO/RETIRADO; `activo` exige VALIDADO | Si |
| Conversacion | `conversaciones_ia` (usuario+organizacion, `contexto_autorizado`), `mensajes_ia` (rol, contenido, `referencias`, `resultado_ia_id`) | Si |

Discrepancias a registrar (no ocultar):
1. La abstencion no tiene representacion propia. Opcion minima sin DDL: guardarla en `salida` (`{"abstencion": true, ...}`) y `confianza` NULL; requiere decision del estudiante. Cualquier cambio de esquema exige migracion controlada con aprobacion.
2. `modelos_ia.tipo` solo admite CLASIFICACION/RECUPERACION/RESUMEN/ASISTENTE, mientras `resultados_ia.tipo` admite ademas RECOMENDACION y RESPUESTA_CHAT.
3. `categorias_incidente` es por organizacion y `V1` no inserta datos (no hay semilla): no existe catalogo global verificable. Ver `TAXONOMIA_PROPUESTA.md`.
4. El motivo no es obligatorio al aceptar; el audit trigger no copia motivo ni salida modificada (quedan solo en `resultados_ia`).
5. `REFERENCIA_ACADEMICA` habla de clasificacion, similitud y resumen; el **asistente** y la **abstencion** aparecen en este diseno pero no estan confirmados en la referencia: POR VERIFICAR contra el documento de grado.
6. Tablas: el repo tiene 39 `CREATE TABLE` en V1; `CLAUDE.md` y la referencia dicen 34 (discrepancia ya conocida del proyecto; sin accion aqui).

## 2. Limite Spring Boot / servicio Python
- **Spring Boot**: autentica, autoriza (`@PreAuthorize`), toma la organizacion de la sesion (nunca del cliente), selecciona los datos de ESA organizacion, construye el contexto, invoca a la IA, persiste `resultados_ia` (propuesta) y registra la decision humana y su auditoria.
- **Componente Python**: funcion pura sobre lo que recibe. NO consulta PostgreSQL, NO conoce usuarios/roles/organizaciones, NO decide permisos, NO guarda estado, NO ejecuta acciones.
- **Servicio FastAPI (`ia/servicio/`)**: OPCIONAL y solo si se justifica como servicio auxiliar de ese limite (aislar dependencias Python de la JVM). No se anaden otros microservicios; el despliegue es un unico proceso auxiliar en 127.0.0.1. Alternativa sin servicio: invocar los modulos por linea de comandos o proceso hijo. La decision queda al estudiante.

## 3. Contrato (propuesto)
Entrada comun: solo texto ya autorizado y limitado en tamano, sin identificadores de organizacion ni credenciales (`extra=forbid`).
- `POST /clasificar` `{texto}` -> `{etiqueta, abstencion, margen, version_modelo, estado_modelo}`.
- `POST /similares` `{consulta, documentos:[{id,texto}], k}` -> `{resultados:[{id, similitud}]}` solo sobre `documentos` enviados.
- `POST /resumen` `{campos:{...}}` -> `{frases:[{texto, campo, etiqueta}], campos_usados}`.
- Errores: 422 por validacion/limite; 503 sin modelo.
Spring mapea la respuesta a `resultados_ia` (`salida`, `referencias`, `confianza`+`metodo_confianza='margen LinearSVC'`) usando el `modelo_id` registrado en `modelos_ia`.

## 4. Por que no IA generativa para decisiones
(i) Riesgo y categoria son decisiones con consecuencias: se exige trazabilidad y reproducibilidad con semilla y versiones; (ii) un LLM no es determinista ni auditable campo a campo; (iii) el texto de correos/alertas es contenido no confiable (inyeccion de instrucciones); (iv) no hay corpus ni presupuesto para validar un modelo generativo en el plazo; (v) el requisito academico es clasificacion textual, similitud y resumen. Por eso: clasificacion supervisada clasica, recuperacion por coseno, resumen extractivo y asistente por reglas. El asistente **no** es generativo y no debe describirse asi.

## 5. Capacidades
1. **Clasificacion**: `TfidfVectorizer` + `LinearSVC`, baselines (mayoritario; palabras clave opcional). Confianza = margen top1-top2 de `decision_function` (no es probabilidad calibrada; no presentarlo como tal).
2. **Recuperacion de similares**: coseno sobre TF-IDF, top-k, solo dentro del conjunto entregado por Spring (misma organizacion).
3. **Resumen**: estructurado/extractivo; cada frase lleva `campo` real de origen y el texto es un fragmento literal. Sin generacion libre.
4. **Asistente consultivo**: lista cerrada de intenciones (RESUMIR_INCIDENTE, ESTADO_INCIDENTE, SENALES_PENDIENTES, AYUDA), plantillas, responde "no hay datos" si faltan, rechaza instrucciones y verbos de accion.

## 6. Abstencion
Si el margen < umbral, la etiqueta es `DESCONOCIDA` (`abstencion=true`) y el caso va a revision humana sin sugerencia de categoria. El umbral se elige en `val` con la curva cobertura/riesgo (no en `test`) y es una decision academica pendiente. Reflejo en BD: ver discrepancia 1.

## 7. Flujo aceptar / modificar / rechazar
1. Spring invoca la IA; inserta `resultados_ia` con `decision=PENDIENTE` (propuesta original, `modelo_id`, `confianza`).
2. La persona decide: ACEPTADA; MODIFICADA (`salida_modificada` + `justificacion_decision`); RECHAZADA (+ `justificacion_decision`).
3. Un solo `UPDATE` pasa de PENDIENTE a definitiva (`decision_por`, `decision_at`); el trigger bloquea cualquier cambio posterior y toda alteracion de la propuesta; otro trigger audita `DECISION_IA`.
4. Solo tras la decision humana (y la autorizacion normal del usuario) el backend podria aplicar el valor a `incidentes.categoria_id`. Ninguna respuesta de IA ejecuta acciones administrativas ni modifica incidentes sola. `ia/incidesec_ia/sugerencia.py` modela esta regla en memoria; la persistencia real corresponde a un modulo Java futuro (no hecho).

## 8. Amenazas y mitigaciones
| Amenaza | Mitigacion en diseno | Verificacion |
|---|---|---|
| Prompt injection en correos/alertas | El contenido es siempre dato; no hay LLM que obedezca; el asistente detecta frases de instruccion, no cambia de intencion y avisa; nunca ejecuta acciones | prueba unitaria escrita, NO EJECUTADA |
| Fuga entre organizaciones | Spring filtra por organizacion de la sesion; la IA recibe solo ese conjunto, sin estado ni cache entre llamadas; `extra=forbid` impide que el cliente envie organizacion | NO EJECUTADA; falta prueba de integracion Java |
| Datos inexistentes (alucinacion) | Sin generacion libre; resumen literal con campo de origen; "no hay datos" | prueba escrita, NO EJECUTADA |
| Manipulacion del modelo | Hash del modelo verificado antes de `joblib.load`; modelos propios; no versionar | prueba escrita, NO EJECUTADA |
| Datos personales en logs | Importador y CLI solo imprimen conteos y hashes | prueba escrita, NO EJECUTADA |
| DoS por tamano | Limites de longitud y numero de documentos | prueba escrita, NO EJECUTADA |
| Modelo no validado presentado como aprobado | `estado=BORRADOR` por defecto; `activo` requiere VALIDADO en BD | disenado |
