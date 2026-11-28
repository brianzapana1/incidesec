# Dataset propio de correo (LEGITIMO / SPAM / PHISHING) y entrenamiento reproducible

Estado (2026-11-27): **pipeline funcional probado con una semilla SINTETICA**; no hay todavia etiquetas humanas ni correo real autorizado. Nada de aqui sustituye a los modelos activos (`correo-cascada-v1`) ni se valida por haberse entrenado.

| Archivo | Para qué |
|---|---|
| `generar_semilla_sintetica.py` | 90 mensajes inventados (es: 20/clase, en: 10/clase), `tipo_ejemplo=SINTETICO`, etiqueta **del autor** (no humana independiente), grupos únicos, TLD `.invalid`. Demuestra el pipeline. |
| `unir_etiquetas_humanas.py` | Une el etiquetado de **dos personas**: calcula kappa de Cohen (aborta bajo 0,6 por defecto), exige arbitraje en los desacuerdos, excluye lo sin etiqueta final y escribe `dataset_propio_humano.csv` + `informe_etiquetado.json`. Los textos reales viven **fuera del repositorio**. |
| `config_ejemplo.json` | Configuración del experimento (semillas, validación cruzada, criterio de abstención; el SHA-256 del dataset se completa). |

## Comandos (desde `ia/`, con el Python de `%LOCALAPPDATA%\IncideSec\venv-ia`)
```powershell
$py = "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe"; $d = "$env:LOCALAPPDATA\IncideSec\datos-ia\experimentos\propio_sintetico_v1"
& $py datos\propio\generar_semilla_sintetica.py $d                                   # dataset + manifiesto con SHA-256
# copiar el SHA-256 al campo sha256_dataset de $d\config.json (ver config_ejemplo.json) y:
& $py -m incidesec_ia.experimento ejecutar --config "$d\config.json" --salida "$d\corrida_1" --sellos "$d\sellos"
# Con datos humanos:  & $py datos\propio\unir_etiquetas_humanas.py entrada.csv <carpeta_fuera_del_repo>  y la misma orden con el dataset humano.
# El test se abre UNA vez, al final:  & $py -m incidesec_ia.experimento abrir-test --corrida "$d\corrida_1" --sellos "$d\sellos"
```
El experimento deduplica (exactos y casi duplicados), agrupa por escenario, particiona sin fuga, elige hiperparámetros **solo** con validación cruzada agrupada dentro de train, elige el umbral **solo** en validación y compara con líneas base. Guarda modelo, manifiesto (hashes, semillas, configuración TF-IDF y LinearSVC), informe de validación, matriz de confusión y gráficas; los informes no contienen textos.

## Resultado de la corrida sintética (2026-11-27; FUNCIONAL, no representativo)
Semilla 42; train 63 / val 15 / test 12 (**test sin abrir**); TF-IDF + LinearSVC multiclase de 3 clases; F1 macro en validación 0,67 (IC bootstrap 95 % 0,38–0,87), frente a 0,17 del baseline mayoritario y 0,60 de ComplementNB. Con 15 mensajes de validación no permite concluir nada sobre eficacia. Artefactos en `%LOCALAPPDATA%\IncideSec\datos-ia\experimentos\propio_sintetico_v1\` (SHA-256 del dataset `eb59f8fc…d575f`).

## Tarea concreta de etiquetado (propietario)
Reunir y etiquetar, con **dos personas independientes** y una guía escrita antes de empezar (`docs/ia/GUIA_ETIQUETADO_CORREO.md`; `GUIA_ETIQUETADO.md` es la del piloto VCDB de incidentes), correo autorizado y anonimizado: legítimo empresarial (facturas, pedidos, cotizaciones, administrativos, mensajes cortos), publicidad/spam y phishing, en español, inglés y mixto, de contexto MYPE/PYME boliviano. Mínimo orientativo: varios cientos por clase e idioma. Plantilla CSV de entrada: `id_ejemplo,texto,procedencia,tipo_ejemplo,idioma,revisor1,revisor2,arbitraje`.
