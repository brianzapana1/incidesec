# Metodología de la observación 5 (relatora): diseño, implementación y evaluación del componente de IA

Estado (2026-11-10): **DISEÑADO** en lo que respecta a protocolos; **IMPLEMENTADA** la tubería de código en `ia/` (pruebas de lógica `78 passed`, 2026-11-10); **integración Spring Boot <-> Python IMPLEMENTADA y PROBADA** (`INTEGRACION_SPRING_PYTHON.md`); las pruebas usan datos sintéticos e incidentes de prueba; **sin evaluación científica**: no hay etiquetas humanas, modelo entrenado ni métricas. No se modificó el documento Word. Este archivo separa qué va en cada sección (los números de sección provienen de la estructura vigente del documento: **POR VERIFICAR** contra el PDF/Word antes de citar).

## Qué va en cada sección

| Sección | Contenido | Fuente en el repo | Estado |
|---|---|---|---|
| **3.4 Diseño** | Taxonomía de dos ejes, correspondencia con `categorias_incidente`, esquema del dataset, procedencia, particiones, baselines, métricas elegidas, criterios del asistente, integración con Spring Boot (§ abajo). | `TAXONOMIA_RECOMENDADA_V2.md`, `PROTOCOLO_DATASET_Y_EVALUACION.md`, `DISENO_COMPONENTE_IA.md`, `FUENTES_Y_CORPUS.md` | DISEÑADO |
| **3.8 Implementación y entrenamiento** | Módulos Python (`esquema`, `limpieza`, `particion`, `entrenar`, `evaluar`, `recuperar`, `resumir`, `asistente`, `sugerencia`, `acuerdo`, `vcdb_piloto`, `experimento`), integración Spring Boot (`backend/.../ia`) y servicio FastAPI (`ia/servicio/app.py`), entorno reproducible (Python 3.12.10, versiones fijadas), construcción del piloto con SHA-256. **El entrenamiento definitivo se describe como pendiente.** | `ia/`, `ENTORNO_Y_RESULTADOS_PRUEBAS.md`, `MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md` | IMPLEMENTADO (código); entrenamiento NO ejecutado |
| **3.6 Pruebas, resultados y análisis** | Pruebas de lógica ya ejecutadas (declaradas como tales); resultados **solo** de corridas reales con etiquetas aprobadas; amenazas a la validez. Las tablas del protocolo siguen **vacías**. | `DISENO_EVALUACION_IA.md` §0–§7, `ESTADO_IA.md` | DISEÑADO; resultados: ninguno |

Redacción segura para el documento: "se diseñó e implementó la tubería; las pruebas ejecutadas verifican la lógica con datos sintéticos de prueba; la evaluación del modelo queda sujeta a etiquetas humanas aprobadas".

## Particiones por grupo de escenario (sin fuga)

1. Cada ejemplo trae `grupo_escenario` (mismo incidente, campaña, plantilla o escenario de laboratorio). Un grupo completo cae en **una sola** partición (train/val/test = 70/15/15 por defecto, estratificado por clase **a nivel de grupo**, semilla fija 42).
2. Normalización NFKC + minúsculas; duplicado exacto y casi-duplicado (Jaccard ≥ 0.9) se conservan una vez; `agrupar_relacionados` une grupos con Jaccard ≥ 0.6 (umbral a justificar).
3. `verificar_fuga` debe devolver vacío antes de entrenar (`experimento ejecutar` aborta si no; sustituye a los CLI `entrenar`/`evaluar`); `clases_ausentes` informa si una clase falta en val/test.
4. `test` se usa **una sola vez** al final; hiperparámetros y umbral de abstención se eligen en `val`. Repetir con varias semillas y reportar el rango.
5. Corpus E (laboratorio; antes «C»): el grupo es el **escenario de laboratorio completo** (todas las alertas de una misma corrida), no la alerta individual.

## Métricas

- **Clasificación:** precisión, recall y F1 por clase y macro; matriz de confusión; accuracy solo de apoyo; comparación obligatoria con baseline mayoritario y de palabras clave definidas **antes** de ver test. Se reporta el soporte por clase.
- **Abstención:** cobertura y riesgo por umbral, siempre juntos; resultados con y sin abstención; se contrasta con `EVIDENCIA_INSUFICIENTE` humana.
- **Margen de LinearSVC:** es la distancia al hiperplano, **no una probabilidad calibrada**. Se usa solo para ordenar y umbralizar; no se muestra como "% de confianza". Si algún día se requiere probabilidad, se calibra (p. ej. con un conjunto separado) y se evalúa la calibración.
- **Recuperación:** top-k, MRR, precisión@k y recall@k contra juicios de relevancia humanos de una persona ajena al ajuste (excluyendo la consulta y su grupo).
- **Resumen:** fidelidad (100 % trazable, `verificar_trazabilidad`), cobertura de campos y utilidad con rúbrica 1–5 de dos revisores; sin ROUGE/BLEU como evidencia de utilidad.
- **Asistente:** lista de casos (con evidencia, sin datos, permisos y aislamiento, inyección como dato, petición de acción, trazabilidad de decisiones) con resultado esperado y real; no un "porcentaje".

## Integración con Spring Boot (IMPLEMENTADA y PROBADA, 2026-11-10)

Principios: la IA **sugiere**, el backend **decide y persiste**.

El contrato, los límites y la evidencia están en `INTEGRACION_SPRING_PYTHON.md`. Lo que sigue es el diseño original; el código lo cumple con las salvedades indicadas en cada punto.

1. El servicio de IA (FastAPI, opcional, solo en loopback o red interna) **no conoce la base de datos ni las sesiones**. Spring Boot es el único cliente.
2. Flujo: usuario con permiso (`IA_USAR` e `INCIDENTES_LEER`; `IA_DECIDIR` para decidir) → Spring valida sesión/CSRF, resuelve la **organización desde la sesión**, lee el incidente de esa organización (404 si es de otra) y envía **solo el texto necesario** (sin identificadores de usuario ni de otras organizaciones) al servicio.
3. La respuesta (`categoria_canonica` o abstención, margen, versión del modelo) se valida contra el esquema, se mapea a `categorias_incidente` **de la misma organización** (ver `TAXONOMIA_RECOMENDADA_V2.md` §3) y se guarda como **sugerencia inmutable** con estado propuesta.
4. **Ninguna escritura automática de negocio:** la categoría, el riesgo oficial y el estado solo cambian cuando una persona con permiso acepta/modifica/rechaza; esa decisión queda auditada con el actor. El riesgo oficial lo calcula el backend, nunca la IA.
5. Límites: tamaño máximo de texto, tiempo de espera, si el servicio no responde, el sistema funciona sin IA (implementado con timeout, semáforo de 4 cupos y 503 `IA_NO_DISPONIBLE`; no hay circuit breaker), registro sin contenido sensible (solo hash y longitud).
6. Modelos `BORRADOR` no se presentan como aprobados en la interfaz (regla vigente del frontend).

## Propuesta futura: asistente generativo (LLM + RAG) — solo diseño

- **Hoy:** el asistente (`asistente.py`) es de **intenciones cerradas por reglas**, sin modelo generativo; responde con campos reales del contexto que Spring le entrega o dice "no hay evidencia".
- **Futuro posible:** LLM local (sin enviar datos sensibles a terceros) con recuperación de contexto (RAG). Condiciones: (1) Spring Boot autentica, autoriza y **filtra por organización y permisos antes** de armar el contexto; (2) el modelo **no accede a PostgreSQL** ni ejecuta SQL libre; (3) cada afirmación enlaza a registros autorizados (ids visibles para el usuario); (4) sin herramientas de escritura; (5) el contenido de incidentes/correos se trata como **dato no confiable** (inyección de instrucciones); (6) evaluación con la lista de casos del §Asistente y revisión humana; (7) coste y hardware evaluados antes (sin dependencia externa costosa). Hasta tener esa evaluación se rotula como **propuesta**, no como funcionalidad.

## Decisiones que el estudiante debe tomar

Aprobar la taxonomía v2 y la correspondencia con las categorías; confirmar licencias POR VERIFICAR; decidir tamaño de muestra doble-anotada; elegir segundo evaluador; decidir si el servicio FastAPI se justifica frente a una librería embebida; fecha de congelamiento de `version_dataset`.
