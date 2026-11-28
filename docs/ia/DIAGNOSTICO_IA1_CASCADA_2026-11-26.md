# Diagnóstico de la IA 1 de correo (`correo-cascada-v1`) — 2026-11-26

> **Nota 2026-11-28 (D-IA-ARQ-01):** este documento describe el motor `motor-correo-v1`, donde IA 1 y Nexo debian coincidir. Desde `motor-correo-v2` IA 1 es la ÚNICA clasificación que decide y Nexo solo explica después; la abstención de IA 1 deja INCIERTA y Nexo no puede vetar ni provocar INCIERTA. Se conserva como historia de v1.

Solo lectura de artefactos y del informe de calibración (`%LOCALAPPDATA%\IncideSec\datos-ia\experimentos\correo_cascada_v1\informe_calibracion.md`) más una ejecución en proceso de la batería exploratoria. **No se modificó ningún modelo, umbral ni dato; no se descargó nada; la candidata `bf895da` y sus artefactos quedan intactos.** Estado de ambos modelos: BORRADOR. Etiquetas: las de la fuente, no de personas.

## 1. Artefactos recuperados
| | Modelo phishing | Modelo spam |
|---|---|---|
| Versión / estado | `spaphish-exploratorio-0` / BORRADOR | `meajor-exploratorio-0` / BORRADOR |
| Algoritmo | `TfidfVectorizer` + `LinearSVC` (unigramas, `min_df=2`, `sublinear_tf`, `C=10`, `class_weight=balanced`) | `TfidfVectorizer` + `LinearSVC` (unigramas y bigramas, `min_df=2`, `sublinear_tf`, `C=1`, `balanced`) |
| SHA-256 del modelo | `f6f76c84…72eed64adb5` | `c50341e5…d9be17a7` |
| SHA-256 del dataset | `02eced13…6566996887` | `2612975a…f4649db` |
| Fuente / licencia | SpaPhish, Mendeley Data, DOI `10.17632/hz2d6gz7pc.5`, **CC BY 4.0** | MeAJOR, Zenodo, DOI `10.5281/zenodo.18471483`, **CC BY 4.0** |
| Datos | 1395 filas: 731 PHISHING y 664 LEGITIMO (según la fuente); español | 104 502 filas: 46 602 NO_DESEADO y 57 900 DESEADO (según la fuente); inglés |
| Particiones | train 872 / val 188 / test 186 | train 47 640 / val 8 408 / test 40 495 |
| Semilla | 42 | 42 |
Hashes completos y código en `manifiesto_modelo.json` de cada `corrida_1/modelo` y en el informe de calibración. Umbrales (margen de `decision_function`, elegidos **solo en validación**): `phishing 0,196`, `spam 0,00066`, `legitimo_phishing 0,665` y `legitimo_spam 0,0062` Regla exacta (`ia/incidesec_ia/correo.py`, `decidir`): PHISHING si `sp ≥ 0,196`; si la etapa de spam no aplica (español), LEGITIMO solo si `−sp ≥ 0,665` (es decir `sp ≤ −0,665`); si aplica, SPAM si `ss ≥ 0,00066`, y LEGITIMO si además `sp ≤ −0,665` y `ss ≤ −0,0062`; en otro caso, abstención.

## 2. Cómo decide (explicación)
- **TF-IDF:** convierte cada texto en un vector de pesos por palabra (más peso a las palabras frecuentes en el mensaje y raras en el corpus). Solo mira palabras, no el significado ni el remitente.
- **LinearSVC:** busca un hiperplano que separa las dos clases; el **margen firmado** es la distancia al hiperplano. No es una probabilidad ni está calibrado.
- **Umbrales y abstención:** si el margen supera el umbral positivo, decide la clase positiva; si queda por debajo del umbral de «seguro legítimo», decide legítimo; entre ambos **se abstiene**. Los umbrales buscan precisión ≥ 0,98 en la validación del propio modelo.
- **Cascada:** primero phishing (español); luego spam (inglés). Solo es LEGITIMO si ambas etapas lo ven claramente legítimo; si no, se abstiene.
- **Puerta de idioma:** si el texto no se detecta como inglés, la etapa de spam no se aplica (`NO_APLICABLE_IDIOMA`). Se añadió porque, sin ella, el modelo de spam marcaba como spam **95 de 97** legítimos en español del test de SpaPhish.
- **Motor determinista:** exige que IA 1 y Nexo coincidan; la abstención de cualquiera deja el mensaje en INCIERTA (no se entrega).

## 3. Por qué falla donde falla (evidencia del informe y de la batería de hoy)
1. **Spam en español no se detecta:** el modelo de spam solo vio inglés y la puerta lo apaga en español; el de phishing se entrenó con phishing frente a legítimo y **nunca vio spam como clase**. En la batería: 0/6 spam en español como SPAM (4 abstenciones, 2 PHISHING).
2. **Los legítimos en inglés se abstienen siempre:** para certificar legítimo hace falta que el modelo de **phishing (español)** lo vea claramente legítimo; sobre texto en inglés está fuera de distribución (en el test de MeAJOR se abstiene el 97,1 %). En la batería: 0/3 legítimos en inglés; los márgenes de phishing eran ≈ −0,15 frente a un umbral de −0,665.
3. **El phishing en inglés se confunde con spam:** no hay datos de phishing en inglés; el modelo de spam lo etiqueta SPAM (2/2).
4. **Legítimos cortos o genéricos se abstienen:** con 872 ejemplos de entrenamiento y un umbral de «seguro legítimo» de −0,665, solo el 77,6 % de los legítimos de la validación (22 % se abstiene). Un legítimo en español de la batería quedó en −0,40 (abstención) y otros en ≈ −0,7 (LEGITIMO).
5. **Falso positivo en texto mínimo:** `re:` / `ok` salió PHISHING con margen 0,213, apenas sobre el umbral 0,196: un umbral fijado con solo 188 ejemplos de validación es grueso.
6. **Validación y test minúsculos para phishing:** 188 y 186 ejemplos; con 64 decididos como PHISHING el intervalo de confianza de la precisión (0,984) es amplio (no calculado hoy). El test de spam (40 495) es de otro año: la precisión cae de 0,982 (validación) a 0,937 y los legítimos mal marcados suben a 13,7 % entre los «seguros».
7. **Etiquetas de la fuente, no de personas;** el test de ambos ya se había abierto antes; no hay correo boliviano ni validación humana.

## 4. Plan reproducible de mejora (PROPUESTA; nada ejecutado)
Complementa `PROPUESTA_MEJORA_SPAM_ES_Y_EVALUACION_NEXO_*.md`. Mismo algoritmo, sin descargar ni entrenar hoy.
1. **Criterios de aceptación a fijar ANTES de medir** (decide el propietario con su tutor; no se inventan metas aquí): precisión y recall mínimos por clase e idioma, tasa máxima de abstención, tasa máxima de **falso LEGITIMO sobre spam/phishing** (el error más peligroso) y de falsos positivos sobre legítimos.
2. **Datos autorizados, rotulados y con procedencia:** español de Bolivia (legítimo, boletines/comercial consentido, spam, phishing con suplantación sintética inocua); mensajes cortos y largos; variantes de escritura; inglés solo si ya está soportado. Sin documentos privados.
3. **Etiquetado humano:** dos revisores independientes y registro de desacuerdos; las etiquetas de una IA no cuentan como humanas.
4. **Partición sin fuga:** quitar duplicados y casi duplicados; agrupar por campaña/remitente/familia; train/validación/test independientes; umbrales solo con validación; el test se abre una vez.
5. **Medidas:** matriz de confusión, precision/recall/F1 por clase e idioma, cobertura, abstención, falsos LEGITIMO peligrosos, falsos positivos sobre legítimos, latencia, memoria y reproducibilidad (semilla, hashes, versiones). Comparar contra la línea base actual (esta cascada).
6. **Ejecución cuando haya datos autorizados:** `python -m incidesec_ia.correo calibrar --spaphish … --meajor … --salida …` (ya documentado en `CLASIFICADOR_CORREO_CASCADA.md` §9); el entrenamiento sigue `docs/ia/GUIA_PRIMER_EXPERIMENTO.md` (no reverificado hoy). Scripts, informes y hashes se guardan en el repositorio o en carpetas fuera de él con manifiesto; ninguno depende de un scratchpad.
7. **No promover BORRADOR por conveniencia;** F8 con borradores solo en laboratorio.

## 5. Riesgo para la primera corrida de F8
Con los modelos actuales, los dos mensajes legítimos del guion (`legitimo-es`, `legitimo-en`) se abstienen en IA 1; es probable que `6-veredictos-reales` falle por falta de entrega real. Se conserva el guion original y se reporta tal cual; después, los tres legítimos suplementarios de funcionalidad (D-F8-SUPL-01).

## 6. Actualización (misma noche): 1395 frente a 1246, fuentes y licencias
- **Por qué 1395 y 1246:** `dataset_tarea.csv` (SHA-256 `02eced13…6566996887`, igual al del manifiesto y de la configuración congelada) tiene 1395 filas con 1395 ids únicos y 0 textos duplicados exactos. Las particiones del modelo (`corrida_1/modelo/particiones.json`, «calculada por grupos, semilla 42») suman 872 + 188 + 186 = **1246**, sin id repetido entre particiones. Faltan **149 filas (135 PHISHING y 14 LEGITIMO), todas de procedencia SpaPhish v5**. `informe_validacion.json` registra `deduplicacion: {casi_duplicados: 149, exactos: 0, conflictos_etiqueta: 0}` y `fuga` sin grupos ni textos entre particiones: **el número de casi duplicados coincide exactamente con las 149 filas fuera de partición** (1395 − 149 = 1246). No se comprobó fila por fila que sean las mismas; el entrenamiento aborta si un caso del dataset no tiene partición (`experimento.py`), de modo que lo excluido se descartó por casi-duplicidad antes de particionar. Efecto: el 10,7 % del corpus no entra en train/val/test.
- **SpaPhish (verificado en la página, 2026-11-26):** «SpaPhish: A Spanish Dataset for Phishing and Psychological Pattern Detection», Mendeley Data, versión 5, DOI `10.17632/hz2d6gz7pc.5`, licencia **CC BY 4.0**; 1 395 correos (664 legítimos y 731 phishing; 47 variables), español. La página no declara restricciones propias, pero el pie de Mendeley/Elsevier afirma que se reservan derechos de minería de texto y **entrenamiento de IA**, añadiendo que para el contenido de acceso abierto rigen los términos Creative Commons: CC BY 4.0 permite el uso con atribución; **conviene que el propietario y su tutor lo registren como nota de licencia** (no es asesoría legal).
- **MeAJOR (verificado en la página, 2026-11-26):** «MeAJOR: Merged email Assets from Joint Open-source Repositories», Zenodo, versión 2.0, DOI `10.5281/zenodo.18471483`, **CC BY 4.0**, inglés, 108 685 muestras; autores Cardoso, Vitorino, Mendes, Maia, Praça. **Discrepancias por resolver:** la página describe las etiquetas como 0 = benigno y 1 = phishing, mientras que nuestros artefactos las tratan como DESEADO/NO_DESEADO (spam/fraude); no se verificó qué versión del CSV se descargó (la página muestra modificación el 23-nov-2026); el dataset derivado local tiene 104 502 filas frente a 108 685. Antes de citar cifras hay que **recontar con el archivo exacto y revisar qué significa la etiqueta**.
- Ambos exigen **atribución** al publicar resultados; no se redistribuyen con el repositorio.
