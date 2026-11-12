# Auditoría científica del componente de IA (Hito IA, fase IA-1)

Fecha: 2026-11-10. Base auditada: commit `425ba54` (módulo `ia/`, documentos `docs/ia/`, esquema V1 de las tablas `conjuntos_datos_ia`, `modelos_ia`, `evaluaciones_ia`, `resultados_ia`, `conversaciones_ia`, `mensajes_ia`). Auditoría de lectura de código y documentos; **no** se ejecutó ningún experimento con datos reales, **no** existen etiquetas humanas y **no** hay métricas científicas.

Clasificación de cada punto:
- **CONFIRMADO**: defecto o carencia verificada en el código o en los datos del repositorio, con archivo y línea.
- **RIESGO**: puede invalidar resultados si no se controla, pero no es un error del código.
- **DECISIÓN**: no puede resolverse técnicamente; la toma el estudiante (o el tutor). Se resume en §16.

## 1. Objetivo exacto de cada tarea

| Tarea | Entrada | Salida | Unidad de evaluación | Observación |
|---|---|---|---|---|
| Clasificación | texto de un incidente o señal (título + descripción, o resumen VCDB) | categoría del eje A **o** abstención | un caso | El modelo NO asigna el eje B: `EVIDENCIA_INSUFICIENTE` y `FUERA_DE_ALCANCE` son juicios humanos (taxonomía v2). |
| Recuperación de similares | un incidente de la organización | lista ordenada (top-k) de incidentes **de la misma organización** | una consulta con juicios humanos de relevancia | "Similar" significa útil como antecedente, no "mismas palabras". |
| Resumen | campos registrados del incidente | resumen estructurado y extractivo con la fuente de cada frase | un incidente | Determinista; no es generación de lenguaje. |
| Asistente | consulta escrita por un usuario autenticado + contexto autorizado por Spring | respuesta por intención cerrada con referencias | un caso de prueba (lista cerrada) | No es un LLM. |

CONFIRMADO (C-01): el código de clasificación todavía implementa la **taxonomía v1** (`ia/incidesec_ia/esquema.py:6-14`): `DESCONOCIDA` está en `ETIQUETAS_PROPUESTAS` y se entrena como una clase más. La prueba `ia/tests/test_modelo.py:44-47` lo da por bueno ("el modelo puede predecirla sin umbral"). En v2 la abstención la produce solo el modelo y nunca es una etiqueta de entrenamiento: el pipeline debe pasar a v2 (corregido en este hito, §17).

## 2. Calidad y compatibilidad de los datos

- Corpus A (VCDB, 200 casos): resúmenes en **inglés** redactados por recopiladores a partir de noticias o avisos públicos. CONFIRMADO por el manifiesto (`texto_traducido=NO`, `idioma=en`).
- IncideSec registra incidentes y señales en **español**, escritos por personal de MYPES o generados por Postfix/Rspamd/Wazuh.
- RIESGO (R-01) **cambio de dominio y de idioma**: un modelo TF-IDF entrenado con vocabulario inglés no comparte rasgos con texto en español. Aplicado a IncideSec, se abstendría o acertaría por azar. **Un modelo entrenado con VCDB no debe desplegarse como clasificador de IncideSec.** VCDB sirve como piloto de procedimiento (anotación, acuerdo, partición sin fuga, evaluación), no como modelo de producción.
- RIESGO (R-02) **sesgo de divulgación y geográfico**: el 72 % de los casos del piloto son de EE. UU. VCDB solo contiene incidentes divulgados, sesgados a salud y sector público. Casi no hay eventos benignos.
- RIESGO (R-03) **tarea distinta**: un resumen VCDB describe un incidente ya analizado (método, actor, efecto). Una señal de IncideSec es evidencia inicial e incompleta. El rendimiento en A no predice el rendimiento en B/C.
- CONFIRMADO (C-02): no hay corpus B ni C descargados o generados. SpaPhish (B) tiene licencia y versión por confirmar. El corpus C necesita el laboratorio Wazuh/Postfix. [ACTUALIZACIÓN IA-DATA, 2026-11-11, `746d18f`: los corpus B (SpaPhish v5) y C (MeAJOR 2.0) están descargados e importados con hash verificado; el laboratorio pasa a llamarse corpus E (antes «C»). Sigue abierto el corpus E.]

## 3. Taxonomía v2 y criterios

Criterios operativos claros, con contraejemplos (`INFORME_DECISION_TAXONOMIA_V2.md` §1). Riesgos:

- RIESGO (R-04) **frontera entre clases**:
  - `ACCESO_NO_AUTORIZADO` frente a `USO_INDEBIDO_DE_DATOS`: ¿el empleado excedió su permiso o lo tenía?
  - `PHISHING` frente a `MALWARE`: adjunto que instala código.
  - `VULNERABILIDAD_CONFIGURACION` frente a `USO_INDEBIDO_DE_DATOS`: base de datos expuesta por error de configuración. En VCDB "Error / Misconfiguration" es muy frecuente y la regla actual lo asigna a `VULNERABILIDAD_CONFIGURACION` solo si no hubo explotación. Cuando hay exposición de datos sin atacante, la guía no fija la clase. **Es una frontera que la calibración debe resolver por escrito antes de la fase PRINCIPAL.**
- RIESGO (R-05) **clase sin soporte**: `EVENTO_BENIGNO` no existe en VCDB. En el corpus A la tarea es de 5 clases como máximo.

## 4. Separación del tipo de incidente y del estado de revisión

Correcta en el diseño v2 y en `anotacion.py` (validación `estado`/`etiqueta`, `anotacion.py:111-121`). CONFIRMADO (C-03): el resto del pipeline (`esquema.py`, `entrenar.py`, `evaluar.py`, `acuerdo.py`) no conoce la columna `estado`, así que un dataset v2 anotado **no podía entrenarse sin pérdida de información**. Corregido en este hito: `esquema.py` añade el formato v2, y el entrenamiento usa solo `CATEGORIA_CONOCIDA` (§17).

## 5. Casos con múltiples técnicas

Regla actual: una etiqueta por caso, la del vector de entrada, con la otra plausible en `comentario` y registro de ambiguo. RIESGO (R-06): en el piloto hay 24/200 casos con varias acciones VERIS (estrato `Multiple`). La regla del vector de entrada depende de qué "enfatiza" el texto. Es subjetiva y será la principal fuente de desacuerdo. Medida en este hito: `acuerdo` reporta el acuerdo separado por fase y el informe de experimento separa los casos marcados ambiguos (`ambiguo=SI`). **DECISIÓN E-06**: mantener la etiqueta única (recomendado para esta entrega) o pasar a multietiqueta en otra versión del dataset, con otra métrica (F1 por etiqueta o Hamming).

## 6. Evidencia insuficiente y fuera de alcance

- `FUERA_DE_ALCANCE`: se excluye del entrenamiento (correcto). RIESGO (R-07): en producción el modelo **siempre** elegirá una categoría para un texto fuera de alcance, salvo que se abstenga. No hay detector de fuera de distribución: solo el margen. El informe del experimento mide ahora la tasa de abstención en esos casos, como análisis secundario.
- `EVIDENCIA_INSUFICIENTE`: es la referencia humana para evaluar si el modelo se abstiene cuando debe. CONFIRMADO (C-04): `evaluar.py` no la usaba. Corregido: el informe calcula la tasa de abstención en casos `EVIDENCIA_INSUFICIENTE` frente a casos `CATEGORIA_CONOCIDA`.

## 7. Abstención operacional

- CONFIRMADO (C-05): el umbral `--umbral-margen` se pasaba a mano y `evaluar.main` aceptaba `--particion test` para elegirlo. Nada impedía ajustarlo mirando test. Corregido: el umbral se elige **solo en validación** (`experimento.py`), con un criterio declarado antes de la corrida (riesgo máximo o cobertura mínima en la configuración). Se congela en el manifiesto y test lo usa sin modificarlo.
- CONFIRMADO (C-06): con abstención, `metricas()` metía `DESCONOCIDA` como una clase más del promedio macro (`evaluar.py:17`, etiquetas = unión de reales y predichas). Esto mezcla dos fenómenos y baja el F1 macro sin significado. Corregido: el rendimiento con abstención se reporta como **clasificación selectiva** (cobertura + métricas sobre los casos cubiertos), y el promedio macro usa siempre el conjunto fijo de clases aprobadas.
- El margen top1−top2 de `decision_function` es una distancia en el espacio del hiperplano. **No es una probabilidad**, y no es comparable entre modelos entrenados con datos distintos. En la base de datos no se guarda en `resultados_ia.confianza` (que exige 0..1), sino dentro de `salida.margen`, con `metodo_confianza` vacío (§17, integración).

## 8. Fuga de datos entre particiones

- Correcto: partición por grupos con `verificar_fuga`, y aborto si hay fuga (`entrenar.py:116-118`).
- RIESGO (R-08): la partición provisional del piloto se estratificó con el **estrato VERIS** como sustituto, porque no había etiquetas. Los 28 casos de test se eligieron **sin conocer** las etiquetas IncideSec, lo que es bueno para la independencia. A cambio, no hay garantía de que cada clase aprobada tenga casos en test. **DECISIÓN E-02** (recomendación: congelar ya los 28 ids de test y no rehacer la partición después de etiquetar; si una clase queda con menos de 3 casos en test, declararla "no evaluable en test" en lugar de rebarajar).
- CONFIRMADO (C-07): `particion.dividir` estratifica a nivel de grupo con asignación voraz. Funciona, pero el CLI `entrenar` volvía a particionar el dataset completo, así que un dataset etiquetado ignoraba la partición sellada del piloto. Corregido: `experimento.py` acepta una partición fija (`--particiones`) y verifica que los ids de test no cambian.

## 9. Duplicados y escenarios relacionados

- Correcto: duplicados exactos (texto normalizado) y casi duplicados (Jaccard ≥ 0,9). Los grupos se unen por `victim_id` declarado y por Jaccard ≥ 0,6.
- RIESGO (R-09): los umbrales 0,9 y 0,6 no están justificados con datos. Es mitigable: el informe ya publica cuántos pares se unieron.
- CONFIRMADO (C-08): `deduplicar` detecta **conflictos de etiqueta** (mismo texto con etiquetas distintas) y `entrenar.main` los ignoraba. Corregido: el experimento aborta si hay conflictos sin resolver.

## 10. LinearSVC, TF-IDF y margen

- Configuración razonable para corpus pequeños: n-gramas 1–2, `sublinear_tf`, `strip_accents=unicode`, `C=1`.
- CONFIRMADO (C-09): no había **ninguna** selección de hiperparámetros; `PARAMETROS_POR_DEFECTO` era fijo. Corregido: búsqueda en rejilla pequeña (C, n-gramas, `min_df`) con validación cruzada **agrupada y estratificada** (`StratifiedGroupKFold`) dentro de train. Se reporta media y desviación por combinación y se elige por F1 macro. No se usa validación ni test para elegir.
- `class_weight`: con clases desbalanceadas se incluye `balanced` en la rejilla, en lugar de imponerlo sin evidencia.
- LinearSVC multiclase usa uno-contra-resto. El margen top1−top2 es el criterio habitual de abstención para SVM sin calibrar. Una calibración (Platt / isotónica) necesitaría un conjunto separado que hoy no existe.

## 11. Comparación con baseline

CONFIRMADO (C-10): solo había el mayoritario y palabras clave. Además, el baseline de palabras clave devolvía `DESCONOCIDA` (v1) y solo se guardaba su F1 macro. Corregido:
- `DummyClassifier(most_frequent)`: suelo trivial. Su F1 macro es degenerado; se reporta por regla.
- `DummyClassifier(stratified, semilla)`: nivel de azar respetando la distribución de clases.
- **TF-IDF + ComplementNB**: baseline adicional justificado. Es el clasificador lineal de texto estándar para corpus pequeños y desbalanceados (Rennie et al., 2003), más simple que una SVM. Si la SVM no lo supera, no hay razón para preferirla.
- Palabras clave (opcional): solo si el estudiante declara las reglas **antes** de abrir test. Sin coincidencia, devuelve abstención y no una etiqueta.

Todas las líneas base reportan las mismas métricas completas sobre la misma partición.

## 12. Métricas y reproducibilidad

- CONFIRMADO (C-11): faltaban F1 ponderado, matriz normalizada, conteo por clase y partición, análisis de errores, resultados por corpus y una medida de incertidumbre. Corregido. Con 28 casos de test, una diferencia de F1 sin intervalo no es interpretable, así que se añade un **intervalo bootstrap del 95 %** (1 000 remuestreos, semilla fija) para F1 macro y exactitud.
- CONFIRMADO (C-12): el manifiesto del modelo no registraba:
  - versión de taxonomía;
  - commit del código;
  - `pip freeze`;
  - hash de la configuración;
  - si los datos son de ensayo sintético.

  Tampoco existía un **sello de test**: nada impedía evaluar test muchas veces. Corregido: `experimento.py` escribe todo eso y `test_abierto.json` tras la única apertura. Un segundo intento aborta.
- Las gráficas se generan como SVG con la biblioteca estándar, sin añadir dependencias. Salen solo de la corrida real y llevan su hash.

## 13. Seguridad multiempresa

Correcto en el diseño: Python es una función pura sin acceso a PostgreSQL ni noción de organización, y `extra=forbid` rechaza campos no declarados como `organizacion_id`. CONFIRMADO (C-13): no existía la integración con Spring, así que el aislamiento no estaba probado de punta a punta. Además:
- el servicio FastAPI no tenía versión de contrato;
- no tenía autenticación entre procesos;
- no tenía límite de cuerpo antes de leerlo;
- el modelo se cargaba al importar el módulo.

Corregido en este hito: contrato `/v1`, token compartido opcional, límite de cuerpo, módulo `ia` de Spring con organización desde la sesión y pruebas de aislamiento (§17).

## 14. Licencias, procedencia y protección de datos

- VCDB, CC BY-SA 4.0: atribución y compartir igual. RIESGO (R-10): no está claro si un modelo entrenado es una "obra derivada". **DECISIÓN E-11**: no publicar el modelo ni el dataset derivado sin consultar al tutor (recomendado). Los datos no se versionan (ya aplicado en `ia/.gitignore`).
- SpaPhish: licencia y versión sin confirmar en la ficha oficial. Se mantiene POR VERIFICAR y no se descargó.
- Datos personales: el filtro de PII del piloto es heurístico y no detecta nombres sin tratamiento ("Dr.", "Mr."). En el piloto el riesgo es bajo (texto ya público). En `REAL_AUTORIZADO` hace falta revisión humana.
- Los registros, informes y CLI solo emiten identificadores, conteos y hashes, nunca textos de casos (se verifica con pruebas).

## 15. Recuperación, resumen y asistente

- CONFIRMADO (C-14): `Recuperador.consultar` devolvía cualquier documento con similitud > 0, es decir, que comparte una sola palabra. No existía el caso "sin antecedentes relevantes". Corregido: umbral mínimo configurable. El valor por defecto queda **PROVISIONAL (0,10), sin ajustar**: se ajusta con juicios humanos usando la función `elegir_umbral_relevancia`.
- CONFIRMADO (C-15): `evaluar_recuperacion` excluía solo la propia consulta, no su **grupo** (contradice `METODOLOGIA_OBSERVACION_5.md`). Un duplicado del mismo incidente inflaba P@k y MRR. Corregido.
- CONFIRMADO (C-16): `resumir` producía una lista plana de campos. No separaba hechos, evidencias, acciones, incertidumbres ni datos desconocidos. Corregido (`resumir_incidente`).
- Asistente: la mitigación de inyección es **arquitectónica**: no hay modelo que obedezca instrucciones, el contenido es dato y no hay herramientas de escritura. La expresión regular de detección es una ayuda heurística y no debe presentarse como una defensa completa.

## 16. Decisiones que requieren al estudiante (sin ellas no hay resultado científico)

| Id | Decisión | Recomendación | Bloquea |
|---|---|---|---|
| E-01 | Aprobar la taxonomía v2 (6 categorías del eje A + 3 estados humanos del eje B) | Aprobar como `v2` | Anotación PRINCIPAL y entrenamiento |
| E-02 | Congelar ya los 28 ids de test de la partición provisional | Congelar; clase con < 3 casos en test = "no evaluable en test" | Apertura de test |
| E-03 | Papel del corpus A (VCDB, inglés) | Solo piloto de procedimiento; **no** desplegar en IncideSec | Integración del clasificador |
| E-04 | Tamaño de muestra | Anotar los 200; si una clase tiene < 15 casos en train+val, fusionarla o ampliar el piloto (otros 200–400 de los 3 548 candidatos) **antes** de abrir test | Experimento final |
| E-05 | Criterio de abstención | Declarar antes de correr: riesgo máximo en validación (p. ej. ≤ 0,20) o cobertura mínima | Umbral |
| E-06 | Varias técnicas: etiqueta única con vector de entrada | Mantener en esta versión | Acuerdo |
| E-07 | Segundo evaluador humano independiente (B) | Persona distinta del estudiante; **el asistente no lo sustituye** | Validez de etiquetas |
| E-08 | Servicio FastAPI auxiliar | Aprobar (justificación en `INTEGRACION_SPRING_PYTHON.md`) | Despliegue |
| E-09 | Permisos nuevos `IA_USAR` e `IA_DECIDIR` en el catálogo | Aprobar (el catálogo pasa de 29 a 31) | RBAC de IA |
| E-10 | Umbral de relevancia de similares | Provisional 0,10 hasta tener juicios humanos | Evaluación de similares |
| E-11 | Publicar modelo o dataset derivado de CC BY-SA | No publicar sin consultar | Difusión |
| E-12 | Abstención en BD sin DDL (dentro de `resultados_ia.salida`) | Aceptar para esta entrega | Ninguno (ya implementado) |
| E-13 | Corpus de producción en español (B: SpaPhish; E: laboratorio, antes «C»; o `REAL_AUTORIZADO`) | Corpus E en cuanto exista el laboratorio | Clasificador desplegable |

## 17. Qué se corrigió en este hito y qué no

Se corrigieron los puntos C-01, C-03 a C-16 en código y pruebas (detalle y comandos en `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md`). C-02 (corpus B/C inexistentes) y todos los RIESGOS dependen de datos o de decisiones humanas y siguen abiertos. **No se cambió la taxonomía**: v2 sigue como propuesta y el código la identifica como `v2-PROPUESTA-no-aprobada`.

## 18. Estado de los puntos anteriores al 2026-11-12 (actualización, sin auditoría científica nueva)

No consta en el repositorio una auditoría científica independiente de este estado (POR VERIFICAR). Lo siguiente actualiza las secciones anteriores según `docs/ia/MATRIZ_CIENTIFICA_FUENTES.md` e `docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md`:

- **C-02 (corpus B y C):** resuelto en parte. SpaPhish v5 (corpus B) y MeAJOR 2.0 (corpus C) están importados con hash verificado. El corpus E (laboratorio propio) **no existe**.
- **R-01 a R-03 (dominio, idioma y tarea):** siguen vigentes. Los experimentos de 2026-11-12 describen correo en inglés (TREC, MeAJOR) y correo en español (SpaPhish). No describen el clasificador de incidentes de IncideSec ni a las MYPES bolivianas.
- **C-08 (conflictos de etiqueta):** en MeAJOR se excluyen 27 correos con etiquetas opuestas (regla declarada en `corpus/tarea.py`; no se elige etiqueta). El experimento aborta si queda un conflicto sin resolver.
- **C-09 y C-10 (hiperparámetros y baselines):** SpaPhish compara palabra y carácter solo con validación cruzada en train (5 pliegues por 3 semillas; test sellado sin abrir). MeAJOR usa una rejilla declarada antes de la corrida, con baselines mayoritario, estratificado y ComplementNB.
- **E-01, E-07 y E-13:** siguen abiertos. La taxonomía v2 no está aprobada, no hay etiquetas humanas en las fichas y no hay corpus de producción en español.
- **Pendientes del corpus MeAJOR:** inspección del Parquet (la causa de la ausencia de Nazario y Nigerian Fraud NO está demostrada); evaluación por idioma (≈95 % de inglés). El modelo MeAJOR es BORRADOR, exploratorio y no activado.
- **QLoRA:** no justificado y no ejecutado (`docs/ia/VIABILIDAD_QLORA_QWEN.md`).
