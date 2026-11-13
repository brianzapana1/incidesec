# Ruta reproducible hacia el clasificador multiclase de IncideSec

Fecha: 2026-11-11.

**Estado real:**
- **No hay** etiquetas humanas, kappa, modelo multiclase ni métricas multiclase. Verificado 2026-11-12: las fichas A y B de `ia/datos/anotacion/` tienen 200 filas cada una, todas sin etiqueta (el manifiesto declara 20 de calibración, 152 principales y 28 sellados).
- **Aclarado (2026-11-12):** el lote L1 existe FUERA del repositorio (`%LOCALAPPDATA%\IncideSec\datos-ia\vcdb\anotacion_lote_L1\`, texto VCDB CC BY-SA no versionado): su manifiesto declara 300 PRINCIPAL + 60 SELLADO_TEST = 360 casos; `ficha_L1_A.csv` y `ficha_L1_B.csv` tienen 360 filas y **0 etiquetas** (verificado 2026-11-12). En el repositorio solo esta el piloto de 200 (20 + 152 + 28), tambien con 0 etiquetas.
- La taxonomía v2 está **propuesta, no aprobada**.
- El experimento SpaPhish (F1 macro 0,924) es **binario, exploratorio y con etiquetas de sus autores**. No valida esta ruta. Desde 2026-11-12 hay una validación cruzada solo en train (palabra, F1 macro 0,9525±0,018) y un MeAJOR binario agregado (test fuera de distribución, F1 macro 0,8997). Ninguno es multiclase ni valida esta ruta.
- El asistente conversacional (LLM) es otra función y **no** sustituye al clasificador TF-IDF + LinearSVC.
- **Desde 2026-11-12 (noche tardía):** la predicción muestra términos que explican el resultado (sin pesos) y la línea de clasificación del detalle del incidente. Es explicación de un modelo no validado: no cambia estos pasos ni los criterios de salida.
- **Falta para entrenar un multiclase:** (a) anotación humana con dos evaluadores independientes (pasos 2 a 4); (b) aprobación de la taxonomía v2 (paso 1); (c) kappa y adjudicación de desacuerdos (pasos 5 y 6); (d) división agrupada sin fuga de grupos (paso 7); (e) validación cruzada agrupada solo en entrenamiento y validación (paso 8); (f) abrir el test sellado una sola vez (paso 9). Hoy ninguno de los seis está cumplido.

Este documento ordena los pasos y remite a los protocolos que ya existen; no los duplica. Cada paso tiene un criterio de salida: no se avanza al siguiente sin cumplirlo.

| # | Paso | Quién | Herramienta o documento | Criterio de salida (evidencia) |
|---|---|---|---|---|
| 1 | **Aprobar la taxonomía** (6 categorías + 2 estados humanos) | Estudiante y tutor | `TAXONOMIA_RECOMENDADA_V2.md`, `INFORME_DECISION_TAXONOMIA_V2.md` | Acta con fecha y versión «v2-APROBADA» (o los cambios). Hasta entonces el código la rotula `v2-PROPUESTA-no-aprobada` |
| 2 | **Designar evaluadores** | Estudiante | `PLAN_ANOTACION.md` | A = estudiante. B = persona **real e independiente** (no el asistente ni un modelo), con formación básica en seguridad. C (desempate) opcional. Registrar nombres y fechas fuera del repositorio |
| 3 | **Calibración** (20 casos del piloto, fase CALIBRACION) | A y B por separado | `ia/datos/anotacion/ficha_{A,B}.csv`, `GUIA_ETIQUETADO.md`, `FICHA_ANOTACION.md` | Ambas fichas de calibración completas y validadas. Se discuten los criterios sin cambiar lo anotado |
| 4 | **Anotación principal** (piloto 152 + lote L1 300) | A y B sin verse | Fichas A/B. Validar cada una: `python -m incidesec_ia.anotacion validar --ficha <ficha> --evaluador A` | Fichas válidas, sin vacías en los casos asignados |
| 5 | **Acuerdo antes de resolver** | Estudiante | `python -m incidesec_ia.anotacion acuerdo --ficha-a <A> --ficha-b <B>` | Kappa de Cohen y acuerdo observado **reportados tal como salen**. Si el kappa es menor que 0,60 (umbral propuesto, a justificar), revisar la guía y recalibrar antes de seguir |
| 6 | **Desacuerdos** | C o consenso con C presente | `python -m incidesec_ia.anotacion adjudicar --ficha-a <A> --ficha-b <B> --salida <adjudicacion.csv>`; `PROTOCOLO_DESACUERDOS.md` | Cada desacuerdo resuelto con motivo; sin consenso, `EVIDENCIA_INSUFICIENTE`. Las fichas A y B no se editan |
| 7 | **Consolidar sin fuga** | Estudiante | `python -m incidesec_ia.anotacion consolidar …` (`PLAN_ANOTACION.md`, línea de L1) | El dataset consolidado conserva el **test sellado** separado. Hay manifiesto con SHA-256 |
| 8 | **Entrenar y elegir** | Estudiante | `python -m incidesec_ia.experimento ejecutar --config <cfg> --salida <corrida>` (`GUIA_PRIMER_EXPERIMENTO.md`) | Los hiperparámetros y el umbral de abstención se eligen **solo** con train/validación (validación cruzada agrupada). Se reportan baselines |
| 9 | **Abrir el test sellado una sola vez** | Estudiante | `python -m incidesec_ia.experimento abrir-test --corrida <corrida>` | Precisión, recall y F1 por clase, F1 macro con IC 95 %, matriz de confusión, tasa de abstención. Un segundo intento aborta por diseño |
| 10 | **Decisión de publicación** | Estudiante y tutor | `modelos_ia` (estado `VALIDADO`, `activo`) | Solo si las métricas cumplen el criterio fijado **antes** del paso 9. Se registra quién validó y cuándo. Sin validación, el sistema sigue mostrando «NO DISPONIBLE» |

## Reglas que no cambian
- El test sellado no se usa para elegir hiperparámetros ni umbrales. Si se abre por error, esa versión del dataset queda descartada para evaluar.
- No se mezclan tareas distintas: spam (MeAJOR), phishing (SpaPhish), incidentes (VCDB/EuRepoC) y alertas de endpoint (AIT-ADS, que son **simuladas**). El clasificador multiclase se entrena con textos de incidentes etiquetados por personas con la taxonomía aprobada.
- Los corpus públicos son material experimental. **Nunca** se cargan como incidentes de una organización ni como antecedentes del asistente (RAG).
- Una etiqueta automática (VERIS, la fuente o un modelo) no es una etiqueta humana. Si se usa como referencia, se informa por separado.

## Para empezar hoy (estudiante)
1. Lea `GUIA_ETIQUETADO.md` y `FICHA_ANOTACION.md` (unos 20 minutos).
2. Copie `ia/datos/anotacion/ficha_A.csv` (fuera de OneDrive si contiene sus notas) y anote **solo** los 20 casos de la fase `CALIBRACION`. No mire la ficha B ni la referencia VERIS.
3. Valide: `cd ia; & "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m incidesec_ia.anotacion validar --ficha <su copia> --evaluador A --permitir-vacias`.
4. Entregue a B la ficha B **vacía** y la guía. Acuerden una fecha para comparar (paso 5).
5. Registre en el acta de la taxonomía (paso 1) cualquier caso que no encaje: es la evidencia para ajustar la v2 antes de la anotación principal.
