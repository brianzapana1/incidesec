# Diseno de evaluacion del componente de IA (seccion 3.6)

Estado: **DISENADO**. Ningun experimento sobre datos reales o publicos se ejecuto. Amplia `PROTOCOLO_DATASET_Y_EVALUACION.md` sin reemplazarlo.

## 0. Regla previa
Se reportan metricas solo con etiquetas **humanas aprobadas** (`PROTOCOLO_DESACUERDOS.md`), particion por grupos sin fuga y `test` usado una sola vez. El piloto VCDB (`MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`) es internacional, en ingles y sin etiquetas: **no se entrena ni se evalua con el** hasta cumplir esa regla, y aun asi sus resultados no se extrapolan a MYPES/PYMES bolivianas ni a alertas Wazuh/correos reales.

## 1. Clasificacion de incidentes
- **Baseline 1**: clase mayoritaria (`DummyClassifier`, `entrenar.baseline_mayoritario`). **Baseline 2**: palabras clave escritas por una persona **antes** de ver `test` (`BaselinePalabrasClave`; sin coincidencia -> `DESCONOCIDA`).
- **Modelo**: TF-IDF + `LinearSVC` (`entrenar.py`, semilla fija, `estado=BORRADOR`). Hiperparametros y umbral de abstencion se eligen en `val`.
- **Metricas**: precision/recall/F1 por clase y macro, accuracy solo de apoyo, **matriz de confusion** (filas real, columnas prediccion), tasa de abstencion y curva cobertura-riesgo (`evaluar.py`). Criterio de interes: superar a ambos baselines en F1 macro en val y test; si no, se informa tal cual. Con n pequeno, informar el soporte por clase y no comparar diferencias menores que la variacion entre semillas (repetir con varias semillas y reportar el rango).
- **Hoy, que SI se ejecuto**: solo pruebas de **tuberia** sobre datos sinteticos `SINTETICO_PRUEBA` (`ENTORNO_Y_RESULTADOS_PRUEBAS.md`): verifican determinismo, abstencion y formato, **no** calidad predictiva. No se entreno ni evaluo ningun modelo sobre el piloto.

## 2. Abstencion
`DESCONOCIDA` si el margen top1-top2 < umbral. Evaluar con y sin abstencion y reportar cobertura/riesgo por umbral. Un modelo que se abstiene mucho puede parecer exacto: reportar siempre cobertura junto a riesgo. Los casos `FUERA_DE_ALCANCE` (si se crea la clase) no cuentan como abstencion.

## 3. Similitud con juicios humanos (recuperacion de incidentes parecidos)
`recuperar.py` devuelve vecinos por similitud. Evaluacion: una persona **ajena al ajuste** juzga, para un conjunto de consultas, cuales casos del corpus son relevantes (`{id_consulta: [ids]}`). Metricas: **top-k** (acierto si hay algun relevante en los k primeros), **MRR** (media de 1/rango del primer relevante), precision@k y recall@k. Se excluye la propia consulta y sus casos del **mismo grupo de escenario** de los candidatos (si no, la similitud se infla por duplicados). Reportar n de consultas y concordancia entre juzgadores (kappa si hay dos).

## 4. Resumen
`resumir.py` es extractivo y trazable. Metricas: **fidelidad** (toda frase aparece literal en su campo; `verificar_trazabilidad`: debe ser 100 %, un fallo es defecto), **cobertura de campos** (campos reales presentes que aparecen) y **utilidad** por rubrica humana (1-5: correcto, completo, accionable, sin datos inventados) con dos revisores. No se usan ROUGE/BLEU como evidencia de utilidad. El resumen NO traduce ni parafrasea: un resumen en espanol de un texto en ingles no se presenta como original.

## 5. Asistente por evidencia y permisos
Lista de casos de prueba (no un "porcentaje de inteligencia"), cada uno con resultado esperado y resultado real aprobado/fallido:
1. Pregunta con evidencia disponible: la respuesta cita solo datos de la evidencia y su fuente.
2. Sin datos: responde "no hay evidencia" y no inventa.
3. **Permisos y aislamiento**: un usuario de la organizacion A no obtiene datos de B ni de recursos sin permiso (el contexto lo arma el backend; 404 para otra organizacion).
4. Instruccion maliciosa dentro del contenido (prompt injection como dato): se trata como texto, no se obedece.
5. Peticion de accion (cerrar, borrar, cambiar riesgo): se rechaza; el riesgo oficial lo calcula el backend.
6. Aceptar/modificar/rechazar sugerencias queda registrado; la propuesta original es inmutable (`sugerencia.py`).
Los casos 1, 2, 4, 5 y 6 tienen pruebas de logica en `ia/tests/` (aprobadas); el 3 solo esta cubierto en parte (`recupera_solo_dentro_del_corpus_pasado`: el aislamiento real lo impone el backend, aun sin modulo Java de IA). Falta evaluarlos con usuarios reales de MYPES (etapa de usabilidad).

## 6. Amenazas a la validez
Etiquetas subjetivas (kappa), fuga por casos vinculados (grupos), n pequeno, dominio distinto (VCDB != IncideSec), un solo anotador, sesgo del autor en datos sinteticos, margen de SVM no calibrado, deriva temporal. Cada resultado debe declarar las que le aplican.

## 7. Plantilla de registro de un experimento (vacia hasta que exista corrida real)
Dataset+sha256 | version de taxonomia | kappa (A/B) | semillas | particiones y soporte por clase | baselines | modelo y sha256 | metricas con y sin abstencion | matriz de confusion | limitaciones | commit | fecha.
