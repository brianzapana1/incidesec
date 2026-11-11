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

## 2. Pasos
1. Desde `ia/`: `python -m incidesec_ia.importar` (dataset etiquetado y aprobado, SHA-256), `python -m incidesec_ia.entrenar --dataset … --salida artefactos\modelo_v0 --version v0.1-borrador --semilla 42` y `python -m incidesec_ia.evaluar --dataset … --modelo-dir artefactos\modelo_v0 --particion val --umbral-margen <valor>` (ver `ia/README.md`). Repetir con **varias semillas** y reportar el rango. Los artefactos no se versionan.
2. `test` se abre **una sola vez**, al final.
3. Reportar: precisión, recall y F1 por clase y macro, con el soporte por clase; matriz de confusión; accuracy solo de apoyo; comparación con ambos baselines.
4. Abstención: cobertura y riesgo **juntos**, por umbral; resultados con y sin abstención; contraste con `EVIDENCIA_INSUFICIENTE`.
5. Interpretar errores (pares más confundidos, casos de varias acciones) y las amenazas a la validez: tamaño, sesgo de VCDB, idioma, autor único del corpus C, etiquetado por pocas personas.

## 3. Conservar como evidencia
Procedencia y licencia de cada corpus, `version_dataset` y SHA-256, semillas, versiones de librerías (`pip freeze`), configuración, salidas crudas, y el registro de cualquier decisión tomada después de ver resultados.

## 4. Lo que no se debe afirmar
Que el modelo "funciona" para MYPES bolivianas, que la abstención es "confianza", o cualquier cifra sin su corrida registrada. Un modelo entrenado con VCDB es **piloto de procedimiento**.
