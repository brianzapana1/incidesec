# Guía para ejecutar el primer experimento (SOLO después de aprobar las etiquetas)

Fecha: 2026-11-10. Estado: **DISEÑADA**. No se ejecutó ningún experimento ni se produjo ninguna métrica. Esta guía lista pasos y criterios; las tablas de resultados de `DISENO_EVALUACION_IA.md` siguen **vacías**.

## 0. Puertas de entrada (todas obligatorias)
1. Taxonomía v2 aprobada por el estudiante/tutor (`INFORME_DECISION_TAXONOMIA_V2.md`, decisiones 1 y 2).
2. Doble anotación real completada, desacuerdos resueltos y etiquetas finales aprobadas (`PROTOCOLO_ANOTACION_PILOTO.md`). Sin segundo evaluador humano **no hay validez de etiquetas**.
3. Licencias de las fuentes usadas confirmadas (`FUENTES_Y_CORPUS.md`) y decisión sobre compartir el dataset (CC BY-SA 4.0 en VCDB).
4. `version_dataset` congelada con SHA-256 y partición por grupos recalculada con las etiquetas (sin fuga).

## 1. Qué se entrena y contra qué se compara
- Baselines, definidos **antes** de ver *test*: clase mayoritaria y palabras clave definidas por el estudiante.
- Modelo: TF-IDF + LinearSVC (`ia/incidesec_ia/entrenar.py`), hiperparámetros y **umbral de abstención elegidos solo en validación**. El margen de LinearSVC es distancia al hiperplano, **no una probabilidad calibrada**: no se muestra como "% de confianza".
- Un corpus por tarea: VCDB (incidentes en inglés), SpaPhish (phishing/legítimo en español) y corpus C (laboratorio) **no se mezclan** salvo decisión registrada, porque sus etiquetas no son equivalentes.
- Casos `FUERA_DE_ALCANCE` fuera del entrenamiento del clasificador; `EVIDENCIA_INSUFICIENTE` se usa solo para evaluar la abstención.

## 2. Pasos (actualizado el 2026-11-10: `experimento.py` sustituye a los CLI `entrenar`/`evaluar`)
1. Convertir las fichas aprobadas a un dataset v2 (`id_ejemplo, texto, etiqueta, estado, fuente, tipo_ejemplo, corpus, procedencia, grupo_escenario`) y calcular su SHA-256.
2. Escribir la configuración **antes** de correr: `dataset`, `sha256_dataset`, `particiones` (recomendado: los ids congelados del piloto, decisión E-02), `semillas` (p. ej. `[42, 7, 1234]`), `rejilla`, `criterio_abstencion` (`{"riesgo_max": …}` o `{"cobertura_min": …}`, decisión E-05) y, si se desea, `palabras_clave`. Versionar la configuración (no los datos).
3. `python -m incidesec_ia.experimento ejecutar --config <cfg> --salida <corrida>`. Elige los hiperparámetros por validación cruzada agrupada dentro de train, entrena, elige el umbral en validación y escribe el informe de validación con SVG. Las corridas no se versionan.
4. Revisar e interpretar validación. Si se cambia algo (clases, rasgos, criterio), se usa una **nueva versión de dataset o configuración**, nunca mirando test.
5. `python -m incidesec_ia.experimento abrir-test --corrida <corrida>`: **una sola vez** por versión de dataset (deja un sello; un segundo intento aborta).
6. Ensayo del procedimiento sin datos reales: `ia/README.md` (dataset sintético de ensayo; sus cifras no son resultados).
3. Reportar: precisión, recall y F1 por clase y macro, con el soporte por clase; matriz de confusión; accuracy solo de apoyo; comparación con ambos baselines.
4. Abstención: cobertura y riesgo **juntos**, por umbral; resultados con y sin abstención; contraste con `EVIDENCIA_INSUFICIENTE`.
5. Interpretar errores (pares más confundidos, casos de varias acciones) y las amenazas a la validez: tamaño, sesgo de VCDB, idioma, autor único del corpus C, etiquetado por pocas personas.

## 3. Conservar como evidencia
Procedencia y licencia de cada corpus, `version_dataset` y SHA-256, semillas, versiones de librerías (`pip freeze`), configuración, salidas crudas, y el registro de cualquier decisión tomada después de ver resultados.

## 4. Lo que no se debe afirmar
Que el modelo "funciona" para MYPES bolivianas, que la abstención es "confianza", o cualquier cifra sin su corrida registrada. Un modelo entrenado con VCDB es **piloto de procedimiento**.
