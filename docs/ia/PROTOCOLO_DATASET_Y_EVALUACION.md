# Protocolo de dataset y evaluacion (secciones 3.6 / 3.8)

Estado: protocolo **DISENADO**. Ningun dataset existe y nada se ejecuto. Las tablas de resultados estan VACIAS a proposito; no completarlas sin una corrida real.

## 1. Procedencia y tipos de ejemplo
Cada fila declara `tipo_ejemplo` y `procedencia` (obligatoria; reflejo de `conjuntos_datos_ia.procedencia`, `licencia`, `anonimizado`).
- `SINTETICO`: redactado/generado por el equipo con un metodo descrito (plantillas, parafraseo manual). No es evidencia de rendimiento real; declarar sesgo del autor.
- `PUBLICO`: corpus de terceros; registrar fuente, licencia, version y fecha de descarga.
- `REAL_AUTORIZADO`: correos/alertas de una organizacion con autorizacion escrita, anonimizados (personas, dominios, IP, credenciales) antes de salir del entorno de la organizacion; sin autorizacion no se importa.
- `SINTETICO_PRUEBA`: solo para pruebas de logica; el importador, el entrenador y el servicio lo rechazan salvo `--permitir-prueba`.

## 2. Esquema del dataset
Columnas: `id_ejemplo, texto, etiqueta, fuente (CORREO|WAZUH|REPORTE_PUBLICO), tipo_ejemplo, procedencia, grupo_escenario`. Etiquetas de `TAXONOMIA_PROPUESTA.md`. Validacion: `incidesec_ia.esquema`. Manifiesto: `importar` (SHA-256, conteos, autorizante, fecha) -> alimenta `conjuntos_datos_ia` (`sha256`, `total_registros`, `etiquetas`, `particiones`).

## 3. Deduplicacion y fuga
- Normalizacion NFKC + minusculas + espacios; duplicado exacto y casi-duplicado (Jaccard de tokens >= 0.9) se conservan una vez; conflictos de etiqueta entre duplicados se reportan para revision humana.
- `grupo_escenario`: ejemplos del mismo incidente/campana/plantilla comparten grupo. Ademas `agrupar_relacionados` une grupos por similitud (Jaccard >= 0.6, umbral a justificar).
- Un grupo completo cae en una sola particion; `verificar_fuga` debe devolver vacio antes de entrenar (el CLI aborta si no).

## 4. Particiones
train/val/test = 70/15/15 por defecto, estratificadas por clase a nivel de grupo, semilla fija (42 por defecto, registrada en el manifiesto del modelo y en `evaluaciones_ia.semilla`). `val` para elegir hiperparametros y umbral de abstencion; `test` se usa **una sola vez** al final. Con pocos grupos algunas clases pueden faltar en val/test: `clases_ausentes` lo informa; si ocurre, el dataset es insuficiente.

## 5. Baselines
Obligatorio: mayoritario (`DummyClassifier`). Opcional: palabras clave definidas por una persona ANTES de ver `test`. El modelo solo es interesante si supera a ambos en F1 macro en val/test; si no, se informa tal cual.

## 6. Metricas
- Clasificacion: precision, recall y F1 macro y por clase; matriz de confusion; accuracy solo como apoyo.
- Abstencion: tasa de abstencion, cobertura y riesgo (error entre los casos cubiertos) por umbral; metricas con y sin abstencion.
- Recuperacion: top-k, MRR, precision@k y recall@k contra **juicios de relevancia humanos** en archivo aparte (`{id_consulta:[ids relevantes]}`), elaborados por una persona ajena al ajuste.
- Resumen: cobertura de campos (campos reales presentes que aparecen) y fidelidad (toda frase aparece literal en su campo; `verificar_trazabilidad`); revision humana de utilidad con rubrica.
- Asistente: casos de prueba por intencion, "no hay datos", rechazo de instrucciones y de acciones, e inyeccion en contenido; resultados como lista de casos aprobados/fallidos, no como porcentaje de "inteligencia".

## 7. Versionado y reproducibilidad
Registrar: hash del dataset, version de taxonomia, semilla, parametros, versiones de Python/scikit-learn/numpy/scipy/joblib (manifiesto), hash del modelo, `commit_codigo` (columna de `evaluaciones_ia`) y el informe `informe.json/md`. Modelo `estado=BORRADOR` hasta que una persona apruebe; `VALIDADO` solo con evaluacion real.

## 8. Limitaciones previstas
Datasets pequenos o sinteticos no generalizan; riesgo de fuga residual si los grupos estan mal declarados; etiquetas subjetivas; deriva de las alertas Wazuh; TF-IDF ignora semantica; el margen del SVM no es probabilidad calibrada; textos en espanol con jerga y mezcla ingles/espanol; idioma/estilo del autor en sinteticos.

## 9. Plantilla de resultados (VACIA — completar solo con corrida real)
Dataset: `____` sha256 `____` | Taxonomia: `____` | Semilla: `____` | Modelo: `____` sha256 `____` | commit: `____` | Fecha: `____`

| Clase | Precision | Recall | F1 | Soporte |
|---|---|---|---|---|
| (vacio) | | | | |

F1 macro modelo: `____` | baseline mayoritario: `____` | baseline palabras clave: `____` | Umbral de margen: `____` | Cobertura: `____` | Riesgo: `____`
Recuperacion: k=`__` MRR=`____` P@k=`____` R@k=`____` (n consultas juzgadas: `__`)
Resumen: cobertura de campos `____` fidelidad `____` (n=`__`) | Asistente: casos `__` aprobados `__`
Matriz de confusion: (adjuntar `informe.md`). Observaciones/limitaciones: `____`
