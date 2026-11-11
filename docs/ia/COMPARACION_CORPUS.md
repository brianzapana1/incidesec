# Comparación de corpus y tabla académica de fuentes (sección 3.8)

Fecha: 2026-11-11. Los corpus son **independientes**: cada uno tiene su tarea, sus etiquetas y sus métricas. Ninguna etiqueta original se convierte automáticamente en una categoría IncideSec, y ninguna cifra de un corpus se combina con la de otro.

## 1. Estructura

| Id | Corpus | Real o simulado | Etiquetas disponibles | Requiere etiquetado humano IncideSec | Uso previsto | No sirve para |
|---|---|---|---|---|---|---|
| **A1** | VCDB ampliado (3 548) | Real: incidentes públicos divulgados | Ninguna IncideSec (VERIS como metadato) | **Sí** (taxonomía v2, dos evaluadores) | Clasificador multiclase (procedimiento), similares | Afirmar utilidad en MYPES bolivianas (inglés, sesgo EE. UU. y divulgación) |
| **A2** | EuRepoC (3 410) | Real: incidentes de relevancia política | `incident_type` y MITRE como metadato | Sí, si se usa para clasificar | Contexto, análisis, posible antecedente | Uso comercial (CC BY-NC); incidentes de PYMES |
| **B** | SpaPhish v5 (1 395) | Real: correos anonimizados según los autores | Phishing / legítimo **de los autores** | No para la tarea binaria; sí para mapearla a IncideSec | Experimento binario de phishing en español | Clasificación multiclase de incidentes; "evento benigno" |
| **C** | MeAJOR v2.0 (104 529) | Real e histórico: TREC 2005–2007 | No deseado / deseado **agregada** | Sí, para separar phishing de spam | Tarea binaria agregada de correo no deseado; robustez | Phishing estricto; español (solo 330 correos `es`) |
| **D** | AIT-ADS (muestra de 50 245 de 2 600 263) | **Simulado** (testbeds AIT) | Ventana de ataque de los autores | Sí, si se define una tarea por alerta | Normalización de señales Wazuh, similitud y correlación, pruebas de lotes | Incidentes reales; métricas de incidentes |
| **E** | Corpus propio IncideSec | Laboratorio propio (pendiente) | — | Sí | Tarea real del sistema en español | — (no existe todavía) |

## 2. Tabla académica de fuentes (para la sección 3.8)

| Fuente | Autores (año) | DOI / identificador | Procedencia | Licencia | Tamaño publicado | Tamaño real utilizado | Justificación de inclusión |
|---|---|---|---|---|---|---|---|
| VCDB | VERIS Community / Verizon (repositorio vivo; commit de 2026-09-30) | github.com/vz-risk/VCDB @ `f6f98c00` | Incidentes públicos codificados en VERIS, con resumen narrativo | CC BY-SA 4.0 | 10 596 JSON validados | 3 548 tras filtros (200 en el piloto anotable) | Narrativas de incidentes con variedad de acciones; base para la taxonomía de dos ejes |
| SpaPhish | Bustio-Martínez et al. (2026) | 10.17632/hz2d6gz7pc.5 | Correos en español con anotación psicológica de tres anotadores | CC BY 4.0 | 1 395 | 1 395 (1 246 tras quitar casi duplicados en el experimento) | Único corpus público de phishing en español verificado |
| MeAJOR | Cardoso, Vitorino, Mendes, Maia y Praça (2026) | 10.5281/zenodo.18471483 | Fusión de corpus de correo; esta descarga contiene TREC 2005–2007 | CC BY 4.0 | 108 685 | 104 529 tras deduplicación exacta | Volumen grande para robustez de una tarea binaria agregada |
| EuRepoC Global Dataset | Zettl-Schabath, Bund, Müller et al. (2025) | 10.5281/zenodo.14965395 | Repositorio europeo de incidentes cibernéticos | CC BY-NC 4.0 | 3 416 (ficha) / 3 414 (CSV) | 3 410 | Descripciones codificadas con tipo de incidente y MITRE; contraste con VCDB |
| AIT Alert Data Set | Landauer, Skopik y Wurzenberger (2023) | 10.5281/zenodo.8263181 | Alertas de Wazuh y AMiner en 8 testbeds simulados | CC BY 4.0 | 2 655 821 alertas (2 293 628 Wazuh, ficha) | 2 600 263 líneas Wazuh leídas; muestra de 50 245 | Formato real de alertas Wazuh, que es la entrada de IncideSec, con verdad de terreno por ventana |

## 3. Límites que deben declararse
- Ningún corpus representa a MYPES o PYMES bolivianas. El único en español es SpaPhish, y es pequeño.
- **VCDB** y **EuRepoC** solo contienen incidentes divulgados. Sesgo hacia EE. UU. y Europa, el sector público y los hechos mediáticos.
- **MeAJOR**, tal como se descargó, es spam TREC de hace casi 20 años: deriva temporal y etiqueta agregada.
- **AIT-ADS** es simulado y está muy desbalanceado: el 64 % de las alertas cae en la ventana `dirb` y el 34 % fuera de toda ventana. La etiqueta es por ventana, no por alerta.
- Las cifras de volumen **no** son precisión, validez ni cobertura de la taxonomía IncideSec.
