# Propuesta de corrección de IA 1 con TF-IDF + LinearSVC (2026-11-27)

Estado: **PROPUESTA; nada descargado, entrenado ni sustituido; candidata `bf895da` intacta.** Solo lecturas de los artefactos locales.

## 1. MeAJOR: versión y semántica exactas (verificadas en los archivos locales)
- **Versión 2.0**, Zenodo DOI `10.5281/zenodo.18471483`, CC BY 4.0. Archivo `meajor_cleaned_preprocessed.csv` obtenido el 2026-11-11: **108 685 filas** (igual a lo publicado), SHA-256 `5bf5371897ab4e4aa7ac6d8f499869e6c32e4456ed09636731e4069947b69f4f`, MD5 `aa8f59e96787cbd696c0b650e5400dc9`. La página muestra una modificación posterior (23-nov-2026): **no se sabe si el contenido cambió**; para citar cifras se usa este hash.
- **Etiqueta `label`:** 0 = 60 650, 1 = 48 034, 1 fila vacía. La página la llama «0 benigno / 1 phishing»; **en el archivo, el contenido de la clase 1 es correo no deseado de TREC** (muestras: préstamos, loterías, imágenes embebidas) y las **únicas fuentes** son `trec5` (49 583), `trec6` (15 005) y `trec7` (44 097): la descripción pública cita 5 fuentes, esta descarga solo trae 3 (el manifiesto ya lo registra). **No es un corpus de phishing estricto ni debe usarse como tal.** Nuestro manifiesto ya lo define como «binaria deseado / no deseado (spam, fraude y phishing juntos); NO es phishing estricto»: la interpretación del proyecto es correcta; hay que evitar el nombre «phishing» al citar la etiqueta.
- **Derivado:** 104 529 importadas (4 155 duplicados exactos y 1 etiqueta vacía excluidos; sin datos personales de remitente/destinatario; URLs y correos dentro del texto redactados). El `dataset_tarea.csv` del experimento tiene **104 502**: 27 filas menos sin explicación registrada (por aclarar antes de citar).
- **Idioma y etiqueta están confundidos:** por `language`, la clase 1 incluye `en` 26 093 y `en;en` 17 261, pero **todo lo que no es inglés es clase 1** (ru 821, ja 590, de 349, zh 312, **es 310**, …) y no hay legítimos en esos idiomas. Un modelo puede aprender «no inglés ⇒ no deseado». Es la razón de fondo de la puerta de idioma y obliga a evaluar por idioma.
- **Época:** TREC 2005–2007; el test (trec7) es de otro año que train (trec5/6): precisión 0,937 frente a 0,982 en validación.

## 2. Correcciones propuestas con el mismo algoritmo (cada una con su medición; ninguna se ejecuta hoy)
1. **Semántica de la etiqueta:** documentar y rotular todo informe como «NO_DESEADO (spam TREC)», nunca «phishing». Sin cambio de código.
2. **Puerta de idioma simétrica para la etapa de phishing.** Evidencia: el modelo de phishing (español, 872 ejemplos de entrenamiento) se abstiene el 97,1 % sobre inglés y solo certifica legítimo el 1,4 % de los legítimos; por eso **ningún legítimo en inglés puede obtener LEGITIMO** (batería y guion F8). Propuesta: en inglés decidir con la etapa de spam (SPAM o «legítimo seguro») y dejar el phishing en inglés **sin cobertura** (abstención y Nexo), porque no hay datos de phishing en inglés. Se evalúa **solo con las particiones de validación** (8 408 de MeAJOR); el test no se usa para elegir la regla. Riesgo: un phishing en inglés podría salir LEGITIMO por la etapa de spam; se mide (falsos LEGITIMO sobre phishing inglés exigen un conjunto propio rotulado) y el motor sigue exigiendo que Nexo coincida.
3. **Evaluar por idioma y excluir la fuga:** línea base «solo idioma» (¿cuánto separa las clases `en` frente a no-`en`?) y métricas por idioma; no mezclar idiomas dentro de una clase sin controlar.
4. **Spam en español:** MeAJOR trae 310 filas en español, **todas spam**: no sirven para entrenar (sin legítimos y con fuga de idioma) pero sí como **prueba exploratoria de recall** de spam en español. El entrenamiento real exige un corpus autorizado en español con las tres clases (decisión del propietario: `PROPUESTA_MEJORA_SPAM_ES_Y_EVALUACION_NEXO_2026-11-26.md` §3).
5. **Umbrales con más datos:** el de phishing sale de 188 ejemplos; antes de reelegirlo hay que ampliar y usar validación cruzada con intervalos (bootstrap).
6. **Comparación cascada frente a multiclase (mismo TF-IDF + LinearSVC):** (A) cascada actual con la puerta simétrica; (B) LinearSVC uno-contra-resto con 3 clases (LEGITIMO, SPAM, PHISHING) sobre un corpus equilibrado por idioma y clase, con abstención por margen y umbral por clase elegido solo en validación. Mismas particiones sin fuga (duplicados y casi duplicados agrupados antes de dividir), semilla y hashes; se informan cobertura, abstención, precision/recall/F1 por clase e idioma, matriz de confusión, falsos LEGITIMO sobre spam/phishing y falsos positivos sobre legítimos, latencia y memoria. B solo es viable con datos en español de las tres clases.

## 3. Criterios de aceptación (los fija el propietario con su tutor ANTES de medir; no se inventan metas)
| Clase | Idioma | Precision mín. | Recall mín. | Abstención máx. | Falso LEGITIMO máx. |
|---|---|---|---|---|---|
| LEGITIMO | es / en | _por definir_ | _por definir_ | _por definir_ | — |
| SPAM | es / en | _por definir_ | _por definir_ | _por definir_ | _por definir_ |
| PHISHING | es / en | _por definir_ | _por definir_ | _por definir_ | _por definir_ |
El test se abre una sola vez; los umbrales no se ajustan con él; las etiquetas humanas (dos revisores) no se reemplazan por salidas de IA.

## 4. Comandos de lectura para reproducir las cifras (PowerShell, sin escribir nada)
Contar etiquetas, fuentes e idiomas del archivo crudo: ver el script de lectura usado el 2026-11-27 (puede repetirse con `python -I` sobre `%LOCALAPPDATA%\IncideSec\datos-ia\meajor\crudo\meajor_cleaned_preprocessed.csv`); hash: `Get-FileHash -Algorithm SHA256 <archivo>`.
