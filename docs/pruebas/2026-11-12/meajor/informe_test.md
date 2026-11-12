# Informe de test (apertura unica)

> Generado automaticamente a partir de la corrida; requiere interpretacion humana. El margen de LinearSVC no es una probabilidad.

- Particion: `test` · version de modelo `meajor-exploratorio-0` · taxonomia `binaria-no-deseado-en-meajor-v2-trec-ETIQUETAS-DE-LA-FUENTE`
- SHA-256 dataset `2612975adb9f2196d9c732d1aca4ee879c6bd66d2cb41cef1be8e9c48f4649db` · SHA-256 modelo `c50341e507dd7dd4c5ea9ecf0cbebbc6c25cfc60acbb51d1bd095838d9be17a7` · commit `8405ad0b1caddcb5c236ad1a29b0fddfcd3e81df`
- Umbral de abstencion (elegido en validacion, criterio `riesgo_max=0.02`): 0.000000
- Casos: 40495 (CATEGORIA_CONOCIDA: 40495)

## Resumen

| sistema | F1 macro | F1 weighted | accuracy |
|---|---|---|---|
| TF-IDF + LinearSVC (sin abstencion) | 0.8997 | 0.9003 | 0.9001 |
| baseline mayoritario | 0.3109 | 0.2804 | 0.4511 |
| baseline estratificado_azar | 0.4761 | 0.4705 | 0.4823 |
| baseline tfidf_complement_nb | 0.7195 | 0.7148 | 0.7277 |

IC bootstrap 95 % (1000 remuestreos, semilla 42): F1 macro [0.8966, 0.9026] · accuracy [0.8971, 0.9030]

Clasificacion selectiva: cobertura 1.0000 (40495/40495), riesgo 0.0999

## Abstencion frente a los juicios humanos

| estado humano | n | tasa de abstencion del modelo |
|---|---|---|
| CATEGORIA_CONOCIDA | 40495 | 0.0000 |
| EVIDENCIA_INSUFICIENTE | 0 | n/a |
| FUERA_DE_ALCANCE | 0 | n/a |

## Distribucion de clases por particion

```
{
 "test": {
  "DESEADO_SEGUN_FUENTE": 18266,
  "NO_DESEADO_SEGUN_FUENTE": 22229
 }
}
```

### Modelo sin abstencion

n = 40495 · accuracy = 0.9001 · F1 macro = 0.8997 · F1 weighted = 0.9003

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.8615 | 0.9276 | 0.8933 | 18266 |
| NO_DESEADO_SEGUN_FUENTE | 0.9365 | 0.8774 | 0.9060 | 22229 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
16944 1322
2725 19504
```

### Modelo con abstencion (solo casos cubiertos)

n = 40495 · accuracy = 0.9001 · F1 macro = 0.8997 · F1 weighted = 0.9003

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.8615 | 0.9276 | 0.8933 | 18266 |
| NO_DESEADO_SEGUN_FUENTE | 0.9365 | 0.8774 | 0.9060 | 22229 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
16944 1322
2725 19504
```

### Baseline mayoritario

n = 40495 · accuracy = 0.4511 · F1 macro = 0.3109 · F1 weighted = 0.2804

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.4511 | 1.0000 | 0.6217 | 18266 |
| NO_DESEADO_SEGUN_FUENTE | 0.0000 | 0.0000 | 0.0000 | 22229 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
18266    0
22229    0
```

### Baseline estratificado_azar

n = 40495 · accuracy = 0.4823 · F1 macro = 0.4761 · F1 weighted = 0.4705

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.4493 | 0.6551 | 0.5330 | 18266 |
| NO_DESEADO_SEGUN_FUENTE | 0.5456 | 0.3402 | 0.4191 | 22229 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
11966 6300
14666 7563
```

### Baseline tfidf_complement_nb

n = 40495 · accuracy = 0.7277 · F1 macro = 0.7195 · F1 weighted = 0.7148

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.6241 | 0.9963 | 0.7675 | 18266 |
| NO_DESEADO_SEGUN_FUENTE | 0.9941 | 0.5069 | 0.6714 | 22229 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
18199   67
10961 11268
```

### Corpus C

n = 40495 · accuracy = 0.9001 · F1 macro = 0.8997 · F1 weighted = 0.9003

| clase | precision | recall | F1 | soporte |
|---|---|---|---|---|
| DESEADO_SEGUN_FUENTE | 0.8615 | 0.9276 | 0.8933 | 18266 |
| NO_DESEADO_SEGUN_FUENTE | 0.9365 | 0.8774 | 0.9060 | 22229 |

Matriz de confusion (filas = real, columnas = prediccion; orden: DESEADO_SEGUN_FUENTE, NO_DESEADO_SEGUN_FUENTE)

```
16944 1322
2725 19504
```

## Analisis de errores

Total de errores (sin abstencion): 4047

| real | predicha | n |
|---|---|---|
| NO_DESEADO_SEGUN_FUENTE | DESEADO_SEGUN_FUENTE | 2725 |
| DESEADO_SEGUN_FUENTE | NO_DESEADO_SEGUN_FUENTE | 1322 |

Errores con mayor margen (los mas 'seguros' y equivocados; revisar a mano por id):

- `MEA-086979` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 3.162975)
- `MEA-088389` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 3.1249)
- `MEA-065364` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 3.11961)
- `MEA-088519` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 3.067612)
- `MEA-085211` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 3.059484)
- `MEA-107383` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.937443)
- `MEA-084559` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.905298)
- `MEA-073476` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.885939)
- `MEA-092239` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.850808)
- `MEA-080086` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.837448)
- `MEA-064945` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.81945)
- `MEA-064903` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.813739)
- `MEA-094933` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.749572)
- `MEA-073537` real NO_DESEADO_SEGUN_FUENTE -> DESEADO_SEGUN_FUENTE (margen 2.735114)
- `MEA-107377` real DESEADO_SEGUN_FUENTE -> NO_DESEADO_SEGUN_FUENTE (margen 2.727692)

## Limitaciones

- Una sola anotacion final por caso; el acuerdo entre evaluadores se informa aparte (anotacion.py acuerdo).

## Graficas

- `test_matriz_normalizada.svg` SHA-256 `0dd7fd863309f81903e3619024865fd940bf82b45f6374dedd70d6a990e53f5b`
- `test_cobertura_riesgo.svg` SHA-256 `7af391f7f315035b22ca037f77ee2031a5f0871f9bcd8d6c5cb1369f746a3c13`
