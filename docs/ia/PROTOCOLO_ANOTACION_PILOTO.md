# Protocolo de anotación del piloto VCDB (fichas A/B)

Fecha: 2026-11-10. Estado: herramienta **IMPLEMENTADA y probada con datos sintéticos** (`ia/incidesec_ia/anotacion.py`, `ia/tests/test_anotacion.py`: 6 pruebas); fichas **generadas, vacías**; **ninguna anotación humana realizada**. Complementa `FICHA_ANOTACION.md` (columnas y reglas), `GUIA_ETIQUETADO.md` y `PROTOCOLO_DESACUERDOS.md` (resolución).

## 1. Verificación del piloto (2026-11-10)
| Elemento | Resultado |
|---|---|
| `vcdb_piloto.jsonl` / `.csv` / `veris_referencia.csv` | SHA-256 recalculado = el del manifiesto (`f038afa2…cce9`, `f54e5771…d848`, `2c0771db…8ad1`) |
| `LICENSE.txt` del clon (CC BY-SA 4.0) | SHA-256 real `5f29667f…37d3d` = `manifiesto_vcdb_piloto.json` y `obtencion.json`. **El Markdown del manifiesto tenía un carácter distinto (`d3da` en lugar de `d3db`): era un error de transcripción; se corrigió** |
| Textos originales | No se alteraron (solo lectura); las fichas copian `texto` tal cual |
| Particiones provisionales | Sin fuga (`fuga_detectada=false`); train 139 / val 33 / test 28; estratificadas por un proxy VERIS, **deben rehacerse con las etiquetas aprobadas** |

## 2. Qué genera la herramienta
`python -m incidesec_ia.anotacion preparar --piloto ia/datos/vcdb_piloto --salida ia/datos/anotacion --n-calibracion 20` (semilla fija 42; reproducible: mismas fichas, mismos SHA-256):
- `ficha_A.csv` y `ficha_B.csv`: 200 filas cada una, columnas `orden, fase, id, texto, evaluador, etiqueta, estado, confianza, comentario, fecha`; **etiquetas vacías, sin etiqueta predicha por IA y sin la referencia VERIS** (para no anclar). Cada evaluador recibe **su propio orden** dentro de cada fase.
- Fases: **CALIBRACION** (20 casos, solo de la partición *train*), **PRINCIPAL** (152: resto de train y val) y **SELLADO_TEST** (28: la partición *test*).
- `registro_ambiguos_plantilla.csv` y `manifiesto_anotacion.json` (hashes y conteos, sin textos; este sí se versiona). Los CSV contienen texto de VCDB (CC BY-SA 4.0) y anotaciones: **no se versionan** (`ia/.gitignore`).
- Los ejemplos de capacitación son los C1–C9 de `TAXONOMIA_RECOMENDADA_V2.md`: inventados, **ajenos al piloto**, para calibrar a los evaluadores; no se usan para entrenar ni evaluar.

## 3. Procedimiento
1. **Capacitación:** A y B leen la guía y etiquetan por separado C1–C9; comparan y anotan los ajustes de criterio.
2. **Calibración** (fase CALIBRACION, 20 casos): cada uno anota solo; se calcula el acuerdo (`acuerdo`) y se discuten los desacuerdos. **Solo aquí** se puede ajustar la guía o la taxonomía; el cambio se registra (nueva `version_dataset` y reetiquetado de lo afectado).
3. **Principal** (fase PRINCIPAL): anotación independiente con la guía ya fija.
4. **Sellado** (fase SELLADO_TEST): se anota igual, pero **sus resultados no se usan para ajustar taxonomía, criterios ni umbrales**. Si un caso de esta fase revela un defecto de la guía, se registra como limitación, no se corrige retroactivamente.
5. **Ambiguos:** todo caso con varias acciones, texto insuficiente, fuera de alcance dudoso o categoría frontera se anota también en `registro_ambiguos` (motivo, frase que decide, otra etiqueta plausible).
6. **Validar:** `python -m incidesec_ia.anotacion validar --ficha ia/datos/anotacion/ficha_A.csv --evaluador A` (reglas: etiqueta solo con `CATEGORIA_CONOCIDA`; `ABSTENCION` no se anota; comentario obligatorio con confianza BAJA o estado distinto; sin id repetido). Los mensajes no incluyen textos.
7. **Acuerdo:** `python -m incidesec_ia.anotacion acuerdo --ficha-a … --ficha-b …` (kappa de Cohen sobre la etiqueta combinada: categoría o estado; acuerdo por fase; uso de `EVIDENCIA_INSUFICIENTE` por evaluador; número de desacuerdos, sin textos). Se reporta **antes** de resolver.
8. **Desacuerdos:** según `PROTOCOLO_DESACUERDOS.md` (tercer evaluador independiente C, o consenso con C presente; sin consenso → `EVIDENCIA_INSUFICIENTE` con motivo `SIN_CONSENSO`). Las anotaciones originales de A y B no se editan.
9. **Congelar:** etiquetas finales aprobadas → nueva `version_dataset`, SHA-256, rehacer la partición **por grupos** con las etiquetas y comprobar fuga (`verificar_fuga`, `clases_ausentes`).

## 4. Lo que NO se hizo ni se afirma
Ninguna persona anotó; no se simuló un segundo evaluador; no hay kappa real, etiquetas finales, modelo ni métricas. Los resultados de `test_anotacion.py` son de **lógica** con textos inventados.

## 5. Escala y lotes (IA-DATA, 2026-11-11)
- Procedimiento a escala: `docs/ia/PLAN_ANOTACION.md` (lotes, adjudicación y consolidación; la consolidación conserva el test sellado). Lote **L1** preparado: 300 casos principales de train+val y 60 sellados de `test_nuevo`, con fichas A/B vacías. Sin etiquetas humanas ni kappa.
- Las letras A y B de este protocolo son **evaluadores**, no corpus. En `FUENTES_Y_CORPUS.md`, A es VCDB/EuRepoC y B es SpaPhish. El tercer evaluador de `PROTOCOLO_DESACUERDOS.md` se llama C por la misma razón: no es el corpus C (MeAJOR).
- El código no puede comprobar que el adjudicador sea distinto de A y B (la ficha solo indica A o B). Registrar el nombre y el motivo de cada adjudicación.
- Los datos del piloto y las fichas A/B con texto de VCDB están dentro de OneDrive (`ia/datos/vcdb_piloto/`, `ia/datos/anotacion/ficha_*.csv`), aunque Git los ignora. Pendiente de decisión del estudiante: moverlos a `%LOCALAPPDATA%\IncideSec\datos-ia` (V25).
