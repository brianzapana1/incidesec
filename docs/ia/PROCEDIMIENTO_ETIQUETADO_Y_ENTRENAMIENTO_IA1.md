# Procedimiento ejecutable: etiquetado humano y entrenamiento de IA 1 (TF-IDF + LinearSVC)

Fecha: 2026-11-28. Estado: **procedimiento listo; no hay etiquetas humanas ni métricas propias todavía**. Nada de lo que sigue se ha ejecutado con datos reales; las únicas pruebas hechas usan filas inventadas (`SINTETICO`) y solo demuestran que las herramientas funcionan.

Contexto: desde `motor-correo-v2` IA 1 es la **única** clasificación que decide (docs/estado/DECISIONES_TECNICAS.md, D-IA-ARQ-01). Los modelos activos (`correo-cascada-v1`: SpaPhish ES + MeAJOR/TREC EN) son BORRADOR y se abstienen ante correo legítimo en español; mejorar IA 1 requiere datos propios etiquetados por personas.

## Quién hace qué
| Rol | Tarea |
|---|---|
| Propietario | Reúne correo **autorizado y anonimizado** (o sintético declarado como tal), lo guarda FUERA del repositorio y OneDrive compartido, y etiqueta como revisor 1. |
| Segunda persona | Etiqueta como revisor 2, **sin ver** la hoja del primero. |
| Tercera persona o consenso documentado | Arbitra solo los desacuerdos. |
| Claude / pipeline | Divide, une, entrena y mide. No etiqueta, no inventa filas ni resultados. |

## Antes de etiquetar (se acuerda por escrito antes de empezar)
1. Guía: `docs/ia/GUIA_ETIQUETADO.md` (clases LEGITIMO / SPAM / PHISHING; `docs/ia/FICHA_ANOTACION.md` para dudosos).
2. Umbral de acuerdo: kappa de Cohen ≥ 0,6 (el script aborta por debajo).
3. Criterios de aceptación por clase e idioma, **fijados antes de medir** (`PROPUESTA_CORRECCION_IA1_TFIDF_LINEARSVC_2026-11-27.md` §3).
4. Cobertura mínima sugerida: legítimo empresarial en español (facturas, pedidos, cotizaciones, administración, soporte) y en inglés; spam comercial ES/EN; phishing ES/EN (banco, entrega, credenciales, factura falsa). Equilibrar por idioma y clase para no repetir la fuga idioma→clase de MeAJOR.

## Pasos (PowerShell, desde `ia/`; carpeta de trabajo FUERA del repositorio)
```powershell
$py = "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe"
$d  = "$env:LOCALAPPDATA\IncideSec\datos-ia\experimentos\propio_humano_v1"; New-Item -ItemType Directory -Force $d | Out-Null
# 1) corpus.csv en $d (columnas: id_ejemplo,texto,procedencia,tipo_ejemplo[REAL_AUTORIZADO|SINTETICO],idioma[,grupo_escenario])
# 2) hojas para los dos revisores (sin etiquetas, orden distinto)
& $py -I datos\propio\hojas_revisores.py dividir "$d\corpus.csv" "$d\hojas"
#    entregar hoja_revisor1.csv al propietario y hoja_revisor2.csv a la segunda persona; cada una rellena la columna `etiqueta` (y `dudoso`/`notas`)
# 3) unir (los desacuerdos van a un CSV id_ejemplo,etiqueta con el arbitraje)
& $py -I datos\propio\hojas_revisores.py combinar "$d\hojas\hoja_revisor1.csv" "$d\hojas\hoja_revisor2.csv" "$d\corpus.csv" "$d\union.csv" [--arbitraje "$d\arbitraje.csv"]
& $py datos\propio\unir_etiquetas_humanas.py "$d\union.csv" "$d\dataset" --kappa-min 0.6    # informe: kappa, desacuerdos, excluidos, SHA-256
# 4) copiar datos\propio\config_ejemplo.json a $d\config.json, completar sha256_dataset (del informe) y criterios; entrenar:
& $py -m incidesec_ia.experimento ejecutar --config "$d\config.json" --salida "$d\corrida_1" --sellos "$d\sellos"
# 5) el test se abre UNA vez, al final, con los criterios ya fijados:
& $py -m incidesec_ia.experimento abrir-test --corrida "$d\corrida_1" --sellos "$d\sellos"
```
El experimento deduplica, agrupa por escenario, particiona sin fuga, elige hiperparámetros solo con validación cruzada dentro de train y el umbral de abstención solo en validación.

## Hojas ya preparadas (2026-11-28)
`ia/datos/propio/preparar_corpus_etiquetado.py` arma `corpus.csv` (90 sintéticos propios + 60 SpaPhish es + 60 MeAJOR en, ids opacos M001…, sin la etiqueta de la fuente) y `mapa_origen.csv` (PRIVADO, no se entrega) y `hojas_revisores.py dividir` genera `hoja_revisor1.csv` / `hoja_revisor2.csv`. Están en `%LOCALAPPDATA%\IncideSec\datos-ia\experimentos\propio_humano_v1\hojas` (fuera del repo). Para rehacerlas: `python -I datos\propio\preparar_corpus_etiquetado.py <carpeta> --semilla-sintetica <csv> --spaphish <jsonl> --meajor <jsonl>`. Las etiquetas de SpaPhish/MeAJOR son de sus autores: el acuerdo humano se compara después con `mapa_origen.csv`, nunca se copia de él. Un corpus de correo empresarial real autorizado (facturas, pedidos…) sigue pendiente de reunirse.

## Comparación cascada frente a multiclase
- **Comando reproducible** (misma partición, mismas métricas, abstención = no entrega, bootstrap pareado): `python -m incidesec_ia.comparar_cascada_multiclase --corrida <corrida> --dir-phishing <modelo> --dir-spam <modelo> --umbrales <json> --salida <informe.json> [--particion val|test --permitir-test]`. `val` por defecto; `test` es una segunda mirada y se hace una sola vez junto con `abrir-test`. Probado solo con datos sintéticos de vocabulario inventado.
- **Multiclase propia** (3 clases): el paso 4 anterior (`multiclase-correo-propio-v1`).
- **Cascada actual** (`correo-cascada-v1`): se evalúa sobre el **mismo conjunto de test** pasando cada mensaje por `POST /v1/clasificar-correo` del FastAPI local con los modelos activos, y comparando categoría/abstención con la etiqueta humana. El barrido lo hace `comparar_cascada_multiclase.py`; hasta que existan etiquetas humanas reales **no se afirma ninguna comparación**.
- Métricas que se reportan siempre por clase **e idioma**: precisión, exhaustividad, F1, tasa de abstención y errores peligrosos (PHISHING/SPAM entregados como LEGITIMO), con intervalo bootstrap. Las abstenciones **no se ocultan**: cuentan como no entregado.
- Un modelo propio solo pasa a `VALIDADO` por decisión humana tras cumplir los criterios fijados antes de medir y sin abrir el test dos veces.

## Qué NO hace este procedimiento
No inventa etiquetas, mensajes ni cifras; no versiona textos reales; no sustituye `correo-cascada-v1` ni cambia la puerta de idioma (que no se aprueba); no ejecuta Ollama ni depende de Nexo.

## Clasificador de incidentes (`/v1/estado.clasificador` = SIN_MODELO, 503)
Es **otro** clasificador (categorías de incidentes, `INCIDESEC_IA_MODELO_DIR`); correcto mientras no haya un modelo de incidentes aprobado: las sugerencias de IA para incidentes responden 503 `SIN_MODELO` y la interfaz lo muestra como no disponible. El correo usa `clasificador_correo` (`INCIDESEC_IA_MODELO_PHISHING_DIR/_SPAM_DIR/UMBRALES_CORREO`) y no depende de él. Sin cambio de código; no se entrena un modelo de incidentes sin datos etiquetados reales.
