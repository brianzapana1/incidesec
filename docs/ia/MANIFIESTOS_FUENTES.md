# Manifiestos de las fuentes públicas (hito IA-DATA, 2026-11-11)

Todo lo de esta tabla sale de **ejecuciones reales**: descarga oficial con hash verificado e importación. El detalle de cada fuente está en `ia/datos/manifiestos/<fuente>.json`, que solo contiene conteos, hashes y procedencia, sin textos.

- **Datos crudos y derivados:** se guardan en `%LOCALAPPDATA%\IncideSec\datos-ia\<fuente>\{crudo,derivado}\`, fuera de Git y de OneDrive.
- **Descarga:** `python -m incidesec_ia.corpus.descarga <fuente>` (desde `ia/`).
- **Importación:** `python -m incidesec_ia.corpus.<fuente>`.

| | VCDB ampliado | SpaPhish | MeAJOR | EuRepoC | AIT-ADS |
|---|---|---|---|---|---|
| Autor / institución | VERIS Community (vz-risk, Verizon) | Bustio-Martínez, L.; Fuentes-Fuentes, V.; … van den Berg, J. (11 autores) | Cardoso, F.; Vitorino, J.; Mendes, P.; Maia, E.; Praça, I. | Zettl-Schabath, K.; Bund, J.; Müller, M.; Borrett, C.; Hemmelskamp, J.; Alibegovic, A.; et al. | Landauer, M.; Skopik, F.; Wurzenberger, M. (AIT) |
| Versión | commit `f6f98c00f66a…` (2026-09-30) | v5 (2026-05-12) | 2.0 (2026-02) | 1.3.2 (extraído el 2025-03-04) | 1 (2023-08-18) |
| DOI / URL | github.com/vz-risk/VCDB | 10.17632/hz2d6gz7pc.5 | 10.5281/zenodo.18471483 | 10.5281/zenodo.14965395 | 10.5281/zenodo.8263181 |
| Licencia (verificada en la ficha o el repositorio) | CC BY-SA 4.0 | CC BY 4.0 | CC BY 4.0 | **CC BY-NC 4.0 (no comercial)** | CC BY 4.0 |
| Obtención | 2026-11-10 (clon existente) | 2026-11-11 | 2026-11-11 | 2026-11-11 | 2026-11-11 |
| Archivo principal (SHA-256) | 10 596 JSON `validated` | `Spaphish dataset - DiB.csv` (`656b2245…995e`) | `meajor_cleaned_preprocessed.csv` (`5bf53718…f4f`) | `eurepoc_global_dataset_1_3.csv` (`a88ae18a…c7ce`) | `ait_ads.zip` (`9f0595c4…eeb9`) + `labels.csv` |
| Conteo en la fuente | 10 596 | 1 395 | 108 685 | 3 414 | 2 600 263 alertas Wazuh |
| Importados | **3 548** | **1 395** | **104 529** | **3 410** | muestra de **50 245** |
| Excluidos (motivo) | longitud 6 000 · sin summary 520 · no inglés 274 · PII 173 · duplicado 71 · codificado por IA 10 | 0 | duplicado exacto 4 155 · fila sin etiqueta ni texto 1 | duplicado exacto 4 | 0 líneas malformadas (fuera de la muestra: 2 550 018) |
| Idioma | en | es | en 78 712 · en;en 20 770 · ru 802 · ja 598 · de 382 · es 330 · otros | en | en (registros técnicos) |
| Etiquetas originales | ninguna IncideSec; acciones VERIS como metadato | phishing 731 / legítimo 664 (autores) | no deseado 46 615 / deseado 57 914 (agregada) | `incident_type` (37 combinaciones) como metadato | ventana de ataque: dirb, wpscan, dnsteal, cracking, … o `SIN_VENTANA_DE_ATAQUE` |
| Naturaleza | incidentes públicos divulgados | correos reales anonimizados según los autores | correos históricos TREC (spam) | incidentes de relevancia política | **SIMULACIÓN de testbed** |

## Discrepancias detectadas (verificadas contra lo publicado)
1. **SpaPhish**: el README dice CSV separado por `;`, pero el archivo publicado usa `,`. Los totales sí coinciden: 1 395 = 731 + 664, igual que el artículo.
2. **MeAJOR**:
   - la columna `source` de esta descarga solo contiene `trec5`, `trec6` y `trec7` (TREC 2005–2007), no las cinco fuentes de la descripción;
   - la etiqueta positiva agrupa spam, fraude y phishing, así que **no** es phishing estricto;
   - hay 1 fila sin etiqueta ni texto.
3. **EuRepoC**: la ficha cita 3 416 incidentes y el CSV principal tiene **3 414** filas, con 3 414 `incident_id` únicos. Los archivos de receptores, atribuciones y diadas no se cuentan como incidentes.
4. **AIT-ADS**: la ficha cita 2 293 628 alertas Wazuh, pero los 8 archivos `*_wazuh.json` contienen **2 600 263** líneas válidas, sin líneas malformadas. La diferencia no está explicada en la ficha. Se informa y no se corrige.
5. **VCDB**: los conteos recalculados coinciden con el piloto: 10 596 validados y 3 548 candidatos.

## Separación, particiones y piloto
- **VCDB ampliado:**
  - contiene el piloto intacto: los 200 casos, con sus SHA-256 verificados uno a uno;
  - partición: los grupos del piloto heredan su partición; los 28 del **test sellado** no cambian;
  - 4 casos nuevos ligados por grupo a ese test quedan **excluidos**, porque nunca se agregan al test antiguo;
  - grupos nuevos: train 2 648 · val 458 · `test_nuevo` 410 (incluye los del piloto en train y val), sin conflictos ni fuga.
- **AIT-ADS:** la muestra está estratificada por escenario, ventana y `rule.id` (585 estratos, mínimo 1 por estrato, semilla 42). El grupo es el **escenario completo**, de modo que los 8 testbeds no se mezclan entre particiones.
- **Minimización:**
  - MeAJOR no copia remitentes, destinatarios, dominios ni URLs.
  - SpaPhish no copia URLs ni nombres de adjuntos, solo conteos.
  - No se descargó `SpaPhish_html_report.zip`, que contiene los HTML de los correos y sus enlaces.
  - No se abrió ningún enlace ni adjunto.

## Cruces entre corpus (`python -m incidesec_ia.corpus.cruce`; `ia/datos/manifiestos/cruces.json`)
- **VCDB ↔ EuRepoC:**
  - 0 textos idénticos;
  - **6 pares** con coseno TF-IDF ≥ 0,6, que pueden describir el mismo hecho público;
  - el detalle está en el archivo privado `cruces_detalle.json` y se revisa a mano antes de excluir nada.
- **SpaPhish ↔ MeAJOR:** 0 coincidencias exactas, también por los primeros 300 caracteres. No se detectó reutilización de TREC en SpaPhish.
