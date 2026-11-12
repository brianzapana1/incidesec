# Informe de validacion

> Generado automaticamente a partir de la corrida; requiere interpretacion humana. El margen de LinearSVC no es una probabilidad.

- Particion: `val` · version de modelo `meajor-exploratorio-0` · taxonomia `binaria-no-deseado-en-meajor-v2-trec-ETIQUETAS-DE-LA-FUENTE`
- SHA-256 dataset `2612975adb9f2196d9c732d1aca4ee879c6bd66d2cb41cef1be8e9c48f4649db` · SHA-256 modelo `c50341e507dd7dd4c5ea9ecf0cbebbc6c25cfc60acbb51d1bd095838d9be17a7` · commit `8405ad0b1caddcb5c236ad1a29b0fddfcd3e81df`
- Umbral de abstencion (elegido en validacion, criterio `riesgo_max=0.02`): 0.000000
- Casos: 8408 (CATEGORIA_CONOCIDA: 8408)

## Resumen

| sistema | F1 macro | F1 weighted | accuracy |
|---|---|---|---|
| TF-IDF + LinearSVC (sin abstencion) | 0.9854 | 0.9858 | 0.9858 |
| baseline mayoritario | 0.3690 | 0.4316 | 0.5848 |
| baseline estratificado_azar | 0.4993 | 0.5204 | 0.5303 |
| baseline tfidf_complement_nb | 0.9385 | 0.9408 | 0.9416 |

IC bootstrap 95 % (1000 remuestreos, semilla 42): F1 macro [0.9830, 0.9881] · accuracy [0.9835, 0.9883]

Clasificacion selectiva: cobertura 1.0000 (8408/8408), riesgo 0.0142

## Abstencion frente a los juicios humanos

| estado humano | n | tasa de abstencion del modelo |
|---|---|---|
| CATEGORIA_CONOCIDA | 8408 | 0.0000 |
| EVIDENCIA_INSUFICIENTE | 0 | n/a |
| FUERA_DE_ALCANCE | 0 | n/a |

## Distribucion de clases por particion

```
{
 "train": {
  "DESEADO_SEGUN_FUENTE": 31259,
  "NO_DESEADO_SEGUN_FUENTE": 16381
 },
 "val": {
  "DESEADO_SEGUN_FUENTE": 4917,
  "NO_DESEADO_SEGUN_FUENTE": 3491
 },
 "test": {
  "DESEADO_SEGUN_FUENTE": 18266,
  "NO_DESEADO_SEGUN_FUENTE": 22229
 }
}
```

### Modelo sin abstencion

n = 8408 · accuracy = 0.9858 · F1 macro = 0.9854 · F1 weighted = 0.9858

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.9886 | 0.9872 | 0.9879 | 4917 |
| NO_DESEADO_SEGUN_FUENTE | 0.9820 | 0.9840 | 0.9830 | 3491 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
4854   63
  56 3435
```

### Modelo con abstencion (solo casos cubiertos)

n = 8408 · accuracy = 0.9858 · F1 macro = 0.9854 · F1 weighted = 0.9858

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.9886 | 0.9872 | 0.9879 | 4917 |
| NO_DESEADO_SEGUN_FUENTE | 0.9820 | 0.9840 | 0.9830 | 3491 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
4854   63
  56 3435
```

### Baseline mayoritario

n = 8408 · accuracy = 0.5848 · F1 macro = 0.3690 · F1 weighted = 0.4316

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.5848 | 1.0000 | 0.7380 | 4917 |
| NO_DESEADO_SEGUN_FUENTE | 0.0000 | 0.0000 | 0.0000 | 3491 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
4917    0
3491    0
```

### Baseline estratificado_azar

n = 8408 · accuracy = 0.5303 · F1 macro = 0.4993 · F1 weighted = 0.5204

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.5867 | 0.6663 | 0.6239 | 4917 |
| NO_DESEADO_SEGUN_FUENTE | 0.4189 | 0.3389 | 0.3747 | 3491 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
3276 1641
2308 1183
```

### Baseline tfidf_complement_nb

n = 8408 · accuracy = 0.9416 · F1 macro = 0.9385 · F1 weighted = 0.9408

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.9113 | 0.9972 | 0.9523 | 4917 |
| NO_DESEADO_SEGUN_FUENTE | 0.9954 | 0.8634 | 0.9247 | 3491 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
4903   14
 477 3014
```

### Corpus C

n = 8408 · accuracy = 0.9858 · F1 macro = 0.9854 · F1 weighted = 0.9858

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.9886 | 0.9872 | 0.9879 | 4917 |
| NO_DESEADO_SEGUN_FUENTE | 0.9820 | 0.9840 | 0.9830 | 3491 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
4854   63
  56 3435
```

## Analisis de errores

Total de errores (sin abstencion): 119

| real | predicha | n |
|---|---|---|
| DESEADO_SEGUN_FUENTE | NO_DESEADO_SEGUN_FUENTE | 63 |
| NO_DESEADO_SEGUN_FUENTE | DESEADO_SEGUN_FUENTE | 56 |

Errores con mayor margen (los mas 'seguros' y equivocados; revisar a mano por id):

- `MEA-031948` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 5.561292)
- `MEA-056812` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 3.216196)
- `MEA-061793` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.832121)
- `MEA-049211` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.633337)
- `MEA-009856` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.379651)
- `MEA-023615` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.157866)
- `MEA-010847` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.086072)
- `MEA-063837` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.044903)
- `MEA-051771` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 1.954755)
- `MEA-002361` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 1.936067)
- `MEA-027122` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 1.833326)
- `MEA-027205` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 1.775373)
- `MEA-024670` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 1.703968)
- `MEA-058333` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 1.527301)
- `MEA-059900` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 1.468476)

## Limitaciones

- Una sola anotacion final por caso; el acuerdo entre evaluadores se informa aparte (anotacion.py acuerdo).

## Graficas

- `val_matriz_normalizada.svg` SHA-256 `ba1eb184aef09306795bb93468f5df9400e8535867fdbdec4eed45bcf0e9b3ae`
- `val_cobertura_riesgo.svg` SHA-256 `c7c9fcd95eda183932633cdfbba69467980a39bbe36c38745b2bec792f848f8c`
