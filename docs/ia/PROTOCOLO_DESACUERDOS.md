# Protocolo de acuerdo y resolucion de desacuerdos

Secciones 3.8 y 3.6. Complementa `GUIA_ETIQUETADO.md` y `TAXONOMIA_PROPUESTA.md` (regla 3). Sin esta doble anotacion **no hay validez de etiquetas** y el piloto no puede usarse para entrenar ni evaluar; se declara como limitacion.

## 1. Anotacion independiente
- Evaluadores A y B (personas distintas, con distinto nombre en `evaluador`); cada uno trabaja solo y entrega `ia/datos/anotaciones_<evaluador>.csv` con las columnas `id, evaluador, etiqueta, confianza, comentario, fecha` (plantilla `ia/datos/plantilla_anotaciones.csv`). Se juntan en un solo CSV con ambas filas por caso.
- Las etiquetas validas son las de `esquema.ETIQUETAS_PROPUESTAS` (incluida `DESCONOCIDA`). Etiquetas fuera del conjunto se descartan y se listan como invalidas.

## 2. Calculo (script)
```
python -m incidesec_ia.acuerdo --anotaciones ia/datos/anotaciones_todas.csv --desacuerdos ia/datos/desacuerdos.csv
```
Imprime solo conteos: `n`, acuerdo observado, **kappa de Cohen**, numero de desacuerdos, casos sin par e invalidos (nunca imprime textos). `desacuerdos.csv` lista `id`, las dos etiquetas y columnas vacias `etiqueta_final, evaluador_3_o_consenso, motivo` para rellenar. Kappa es `indefinido` si ambos usan una sola etiqueta. Guia de lectura (convencion, no umbral de aprobacion): < 0.40 bajo; 0.40-0.60 moderado; 0.61-0.80 sustancial; > 0.80 casi perfecto. Si kappa < 0.60, revisar la guia/taxonomia antes de resolver caso por caso.

## 3. Resolucion
1. **Tercer evaluador (C)**, independiente, etiqueta solo los desacuerdos sin ver las etiquetas de A y B. Si C coincide con una de las dos, esa es la etiqueta final.
2. Si las tres difieren, o C no existe: **consenso** entre A y B con C presente; la discusion se limita a la frase del texto que decide. Si no hay consenso, `DESCONOCIDA` (abstencion), motivo `SIN_CONSENSO`.
3. Cada resolucion se registra en `desacuerdos.csv` (`etiqueta_final`, quien resolvio y `motivo` en una frase). Se conserva el CSV original de A y B sin modificar.
4. Si la causa fue una regla ambigua de la guia, se anota en un registro de cambios de la guia; **cambiar la taxonomia crea una nueva `version_dataset`** y obliga a reetiquetar los casos afectados.

## 3. Reportar (honesto)
Reportar kappa **antes** de la resolucion (mide la dificultad/acuerdo de la tarea), numero y porcentaje de desacuerdos, pares de etiquetas mas confundidas y uso de `DESCONOCIDA` por evaluador. No reportar solo el acuerdo observado. Si solo hay un evaluador, decir "etiquetas sin doble anotacion: validez no establecida".

## 4. Congelar
Con etiquetas finales: crear la version etiquetada del dataset (columna `etiqueta` rellena), recalcular su SHA-256, rehacer la particion por grupos (`vcdb_piloto particionar`), comprobar `verificar_fuga` y `clases_ausentes`, y registrar semilla, version de taxonomia y fecha en el manifiesto. Solo entonces es admisible un experimento (`DISENO_EVALUACION_IA.md`).
