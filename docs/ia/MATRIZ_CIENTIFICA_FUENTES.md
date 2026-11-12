# Matriz científica de fuentes y corpus (observación académica 5)

Fecha: 2026-11-12. Complementa `FUENTES_Y_CORPUS.md` (procedencia y licencias) y `MANIFIESTOS_FUENTES.md` (hashes y conteos de la descarga IA-DATA del 2026-11-11) sin repetirlos. Todo lo marcado como «verificado 2026-11-12» se comprobó en esta sesión contra la API oficial o contra el archivo descargado. Ninguna fuente tiene etiquetas de la taxonomía IncideSec.

## 1. Matriz

| Fuente | Licencia | Datos | Etiquetas | Uso propuesto | Limitaciones | Estado de validación |
|---|---|---|---|---|---|---|
| **VCDB** (`vz-risk/VCDB`, commit `f6f98c00…`) | CC BY-SA 4.0 (LICENSE.txt, hash en el manifiesto) | 3 548 narrativas de incidentes filtradas; piloto de 200 | VERIS (acción, activo, atributo): **no** son la taxonomía IncideSec | Corpus A: textos para anotación humana con la taxonomía v2 | Inglés; sesgo de divulgación (EE. UU., sector público y salud); el resumen lo escribe el recopilador | Importado. **0 etiquetas humanas** (fichas A/B y L1 vacías, verificado 2026-11-12). Versión más reciente no reverificada en esta sesión |
| **EuRepoC 1.3.2** | CC BY-NC 4.0 (no comercial) | 3 410 incidentes de relevancia política | Tipo de incidente y metadatos estructurados | Contexto y análisis; no se usa para entrenar | Geopolítico; campos, no texto libre de PYMES | Importado. Uso no comercial pendiente de confirmar (V26) |
| **SpaPhish v5** (Mendeley 10.17632/hz2d6gz7pc.5) | CC BY 4.0 (verificado 2026-11-12 en la ficha oficial) | 1 395 correos en español (731 phishing, 664 legítimos) | Phishing o legítimo, de los autores | Corpus B: tarea binaria de phishing en español | Pequeño; anonimizado; no es correo boliviano | Experimento binario ejecutado; test abierto **una vez** y sellado (F1 macro 0,924). **v5 es la versión vigente** (ficha, 2026-11-12) |
| **MeAJOR 2.0** (Zenodo 10.5281/zenodo.18471483; concept 10.5281/zenodo.18471482) | CC BY 4.0 (API Zenodo, 2026-11-12) | CSV oficial: 108 685 filas (sha256 `5bf53718…`, coincide). 104 529 tras quitar duplicados exactos | Binaria de los autores (0/1). **En los datos descargados la clase 1 es spam TREC**, no phishing estricto (§2) | Corpus C: binaria agregada de correo no deseado; experimento con test fuera de distribución (§3) | Correo histórico de 2005 a 2007 (deriva temporal); inglés mayoritario; la ficha declara fuentes que no están en el CSV | Importado. Discrepancia documentada (§2). `is_last: true` en la API: **no hay versión más nueva**. La lista de versiones devolvió HTTP 410 dos veces |
| **AIT-ADS v1** (Zenodo 10.5281/zenodo.8263181; concept 10.5281/zenodo.8263180) | CC BY 4.0 (API, 2026-11-12) | Alertas Wazuh y AMiner de 8 testbeds **simulados**; muestra de 50 245 | Ventana de ataque (por ventana, no por alerta) | Corpus D: normalización de alertas Wazuh | Simulado; muy desbalanceado | Importado. **v1 es la vigente** (`is_last: true`, 2026-11-12). Sin tarea de clasificación definida |
| **Phishing-Email-Detection-Dataset** (Alhuzali, Alloqmani, Aljabri y Alharbi, 2025; Zenodo 10.5281/zenodo.17314806; concept 10.5281/zenodo.17314704) | CC BY 4.0 en Zenodo; el GitHub no muestra licencia | `Merged_Dataset.csv` (391 009 420 B, md5 `a692ca69…`) y `Balanced_Dataset.csv` (358 769 548 B, md5 `c1812765…`). Número de correos: **no indicado** (el artículo de MDPI respondió 403) | «0 = Safe, 1 = Phishing», pero el README dice «All spam, scam, and phishing emails were grouped under the phishing label» | Ninguno por ahora | Une **nueve corpus**: Ling, Enron, SpamAssassin, TREC 2005-2007, CEAS, Nazario_5 y Nigerian_5 (1998-2008). **Se solapa con MeAJOR** (TREC, Nazario, Nigerian). Etiqueta agregada igual que MeAJOR. Unos 750 MB | **NO ACEPTADO** (evaluación documental; no descargado: supera el límite de cientos de MB y aporta sobre todo duplicados de corpus ya presentes) |
| **CIC-Trap4Phish 2025** (Nejati et al., arXiv:2602.09015; UNB/CIC) | **No indicada** en la página oficial | Por formato (Word, Excel, PDF, HTML): 10 000 benignos y 10 000 maliciosos. 1 000 000 de códigos QR. 1 048 576 URL | Malicioso o benigno por archivo | Ninguno | Son **archivos maliciosos reales** («macro-enabled, embedded payloads») e imágenes QR, no texto de incidentes. La descarga se ofrece por `http://` sin TLS | **DESCARTADO** por riesgo (archivos maliciosos, ejecución prohibida), por estar fuera de la tarea (no es clasificación de texto de incidentes) y por licencia no declarada |
| **MITRE ATT&CK** | Términos de MITRE (atribución) | Base de técnicas | No es un corpus etiquetado | Vocabulario | — | Sin cambios |
| **CIC-IDS y otros de red** | Uso académico con cita | Flujos de red | Ataque o benigno | No aplica al texto | Otra modalidad | Sin cambios |

No se suman registros de tareas incompatibles para inflar el tamaño declarado: cada corpus conserva su tarea, sus etiquetas y sus métricas.

## 2. Discrepancia MeAJOR: lo que declara la ficha frente a lo que contiene el CSV

**Verificado el 2026-11-12** con un script de solo lectura sobre el CSV oficial. No se imprimieron textos de correos.

| Aspecto | Ficha oficial (API de Zenodo) | CSV descargado `meajor_cleaned_preprocessed.csv` |
|---|---|---|
| Fuentes | «TREC-05, TREC-06, TREC-07, Nazario Phishing Corpus, Nigerian Fraud» | Columna `source`: `trec5` 49 583, `trec7` 44 096, `trec6` 15 005 y **1 fila vacía**. **No hay filas de Nazario ni de Nigerian Fraud** |
| Total | 108 685 | 108 685 filas (coincide) |
| Etiqueta | «0 = benign; 1 = phishing» | `0.0` 60 650 · `1.0` 48 034 · vacía 1. Por fuente: trec5 29 929/19 654, trec6 11 208/3 797, trec7 19 513/24 583 |
| Anonimización | Tokens de entidad como `[EMAIL_ADDRESS]` y `[URL]` | Incluye las columnas `sender`, `receiver` y `urls`. El importador **no las copia** y sustituye las URL y los correos del cuerpo |
| Archivos | CSV y Parquet (`meajor_cleaned_preprocessed.parquet.gzip`, 86 278 230 B, md5 `78e397ad…`) | Solo se descargó el CSV. La afirmación anterior («el Parquet tiene el mismo contenido») **no estaba verificada** y queda retirada |

**Importador:** `ia/incidesec_ia/corpus/meajor.py` lee el CSV completo, no filtra por fuente y solo excluye 4 155 duplicados exactos y 1 etiqueta vacía. La ausencia de Nazario y Nigerian Fraud **no la causa el importador**: ya viene así en el archivo publicado.

**Causa:** no se puede afirmar con la evidencia disponible. Hipótesis por verificar:

1. El CSV publicado no incluye esas fuentes.
2. Están solo en el Parquet.
3. La descripción corresponde a otra versión.

Para resolverla hay que inspeccionar el Parquet (requiere `pyarrow`, 86 MB) o consultar a los autores.

**Consecuencia:** con el contenido real, la clase 1 de este corpus es **spam de TREC**, no phishing. Por eso se mantiene la etiqueta `NO_DESEADO_SEGUN_FUENTE` y nunca se presenta como detector de phishing.

## 3. Experimentos con etiquetas originales (detalle en `docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md`)

- **SpaPhish:** se comparó palabra con carácter **solo dentro de train** (validación cruzada agrupada, 5 pliegues por 3 semillas; test sellado no abierto). `docs/pruebas/2026-11-12/raw/spaphish-cv-*.json`.
- **MeAJOR:** test fuera de distribución (trec7 completo), con train y validación tomados de trec5 y trec6 por grupos.

## 4. Riesgos de privacidad, sesgo y encaje con MYPES y PYMES bolivianas

- Ninguna fuente procede de organizaciones bolivianas. Los resultados describen el corpus, no a las MYPES.
- Hay correo real histórico (TREC): solo se trabaja con derivados privados fuera del repositorio, sin remitentes, destinatarios ni URL.
- Sesgo temporal: 1998-2008 en los corpus de correo en inglés.
- Sesgo de idioma: solo SpaPhish está en español.
- Datos de empresas de IncideSec: **no se usan** para entrenar sin autorización escrita y sin anonimización (`FUENTES_Y_CORPUS.md` §4).
