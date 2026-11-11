# Experimento exploratorio: detección binaria de phishing en español (SpaPhish v5)

Fecha: 2026-11-11. Estado: **EJECUTADO, exploratorio**. Usa las etiquetas **de los autores de SpaPhish** (phishing / legítimo). **No valida** el clasificador multiclase de incidentes de IncideSec, no usa la taxonomía v2 y no dice nada de correos bolivianos.

## 1. Diseño (declarado antes de correr en `config.json`)

**Datos:**
- Dataset: `dataset_tarea.csv`, 1 395 filas, SHA-256 `02eced132fac90d4e99cc022ebf29471b2b0f63e8c41b7ea1892fc7566996887`.
- Texto: asunto + cuerpo.
- Categorías declaradas: `LEGITIMO_SEGUN_FUENTE`, `PHISHING_SEGUN_FUENTE`.

**Limpieza y partición:**
- Se quitaron **149 casi duplicados** (Jaccard ≥ 0,9); no hubo duplicados exactos ni conflictos de etiqueta.
- Los casos relacionados se agruparon con Jaccard ≥ 0,6.
- Partición por grupos con semilla 42: train 872 · val 188 · test 186. Sin fuga.

**Modelo:**
- TF-IDF + LinearSVC.
- Rejilla de 24 combinaciones con `StratifiedGroupKFold` de 5 pliegues y 3 semillas, solo dentro de train.
- Elegido: `C=10`, unigramas, `min_df=2`, `class_weight=balanced`, con F1 macro en validación cruzada de 0,953 ± 0,018.

**Abstención:** ninguna, criterio declarado. La curva de cobertura y riesgo se informa igual.

**Baselines:** clase mayoritaria, estratificado al azar y TF-IDF + ComplementNB.

## 2. Resultados (corrida real; validación primero, test abierto **una vez** y sellado)

| Sistema | Validación F1 macro | Test F1 macro | Test accuracy |
|---|---|---|---|
| TF-IDF + LinearSVC | 0,887 (IC 95 % 0,840–0,929) | **0,924** (IC 95 % 0,887–0,957) | 0,925 (IC 95 % 0,887–0,957) |
| TF-IDF + ComplementNB | 0,858 | 0,875 | — |
| Estratificado al azar | 0,481 | 0,491 | — |
| Mayoritario | 0,343 | 0,343 | — |

Test por clase (LinearSVC):

| Clase | Precisión | Recall | F1 | Soporte |
|---|---|---|---|---|
| Legítimo | 0,888 | 0,979 | 0,931 | 97 |
| Phishing | 0,975 | 0,865 | 0,917 | 89 |

Matriz de confusión del test (filas = real; columnas = predicción): legítimo 95 / 2 · phishing **12** / 77.

## 3. Interpretación
- El error dominante es el **phishing no detectado**: 12 de 89 casos se predicen como legítimos. Para un filtro de seguridad es el error más costoso. Los IC son amplios porque el test tiene 186 casos.
- La validación cruzada dentro de train (0,95) es más optimista que validación (0,89) y test (0,92). La diferencia es coherente con el tamaño pequeño y con grupos de correos parecidos.
- El modelo podría apoyarse en rasgos superficiales (dominios, formato, idioma de plantillas). No se hizo un análisis de rasgos: está pendiente.
- **No se puede afirmar** que detecte phishing en correos de MYPES bolivianas, que generalice a otros periodos o fuentes, ni que valide la categoría `PHISHING` de la taxonomía IncideSec.

## 4. Reproducibilidad
- **Comandos:**
  - `python -m incidesec_ia.corpus.descarga spaphish`
  - `python -m incidesec_ia.corpus.spaphish`
  - `python -m incidesec_ia.corpus.tarea spaphish`
  - `python -m incidesec_ia.experimento ejecutar --config <datos-ia>\experimentos\spaphish\config.json --salida <...>\corrida_1 --sellos <...>\experimentos\sellos`
  - después, `abrir-test`.
- **Modelo:** SHA-256 `f6f76c84372d07a88bf5763a86c82ca9873d1d3a3033d954d233c72eed64adb5`, en estado BORRADOR.
- **Sello:** `<datos-ia>\experimentos\sellos\02eced13….json`. Un nuevo diseño sobre este dataset aborta.
- **Código:** la corrida registró `commit_codigo = 4102d78` con cambios sin confirmar (los importadores y la generalización de `experimento.py` de este hito). Ese código quedó confirmado en el commit `746d18f` (hito IA-DATA, 2026-11-11).
- **Informes y gráficas:** `informe_validacion.*`, `informe_test.*` y los SVG, en `corrida_1/`, fuera del repositorio.
