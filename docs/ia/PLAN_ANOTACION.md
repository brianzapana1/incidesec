# Plan de anotación humana a escala (corpus A, VCDB ampliado)

Fecha: 2026-11-11. Estado: **herramientas IMPLEMENTADAS y PROBADAS** (pruebas de lógica) y **lote L1 preparado**. **No hay ninguna etiqueta humana**: el asistente no anota ni actúa como segundo evaluador.

## 1. Principios
- Dos evaluadores independientes, A y B, sin sugerencias automáticas. Las fichas salen vacías y no muestran la referencia VERIS.
- La calibración solo con casos de train. Los conjuntos sellados no se usan para ajustar la taxonomía.
- Cada desacuerdo se **adjudica**: una tercera persona o el consenso registrado, con nombre y motivo. Sin adjudicación completa, `consolidar` falla.
- El kappa de Cohen se informa por lote y por fase, junto con el acuerdo observado.
- Los casos difíciles (confianza BAJA) quedan marcados en la procedencia.

## 2. Lotes

| Lote | Origen | Casos | Estado |
|---|---|---|---|
| Piloto | `ia/datos/anotacion/ficha_{A,B}.csv` | 20 calibración · 152 principal · 28 **test sellado** | Fichas vacías, sin anotar |
| **L1** | `%LOCALAPPDATA%\IncideSec\datos-ia\vcdb\anotacion_lote_L1\ficha_L1_{A,B}.csv` | 300 principal (de train+val del ampliado) · 60 sellado (de `test_nuevo`) | Fichas vacías, sin anotar. Excluye los 200 del piloto |
| L2 y siguientes | `python -m incidesec_ia.anotacion lote …` con `--excluir` de los lotes ya anotados | a decidir según el soporte por clase | — |

El muestreo se estratifica por el estrato VERIS, que es un **metadato de cobertura y no una etiqueta**, con mínimo 1 por estrato. Así entran acciones raras como Social, Malware o Environmental, que con un muestreo simple podrían no aparecer.

## 3. Comandos (desde `ia/`)
```powershell
# Validar mientras se anota
python -m incidesec_ia.anotacion validar --ficha <ficha_L1_A.csv> --evaluador A --permitir-vacias
# Acuerdo y kappa
python -m incidesec_ia.anotacion acuerdo --ficha-a <ficha_L1_A.csv> --ficha-b <ficha_L1_B.csv>
# Hoja de adjudicación (solo desacuerdos, sin textos)
python -m incidesec_ia.anotacion adjudicar --ficha-a <A> --ficha-b <B> --salida <adjudicacion_L1.csv>
# Dataset v2 final (exige cada desacuerdo adjudicado con adjudicador y motivo)
python -m incidesec_ia.anotacion consolidar --ficha-a <A> --ficha-b <B> --adjudicacion <adjudicacion_L1.csv> --corpus <datos-ia>\vcdb\ampliado\vcdb_piloto.jsonl --salida <dataset_L1_v2.csv>
# Nuevo lote sin repetir casos ya anotados
python -m incidesec_ia.anotacion lote --corpus <...>\ampliado\vcdb_piloto.jsonl --particiones <...>\ampliado\particiones_ampliado.json --veris <...>\ampliado\veris_referencia.csv --salida <dir> --nombre L2 --n-principal 300 --n-sellado 60 --excluir <ficha_A_piloto> <ficha_L1_A>
```

## 4. Tamaño y equilibrio
- **Objetivo orientativo**, a decidir por el estudiante (E-04): al menos 15 casos por categoría en train+val antes de abrir un test. Con unos 1 000 casos anotados se esperaría cubrir las clases frecuentes. `EVENTO_BENIGNO` no existe en VCDB, así que su soporte vendrá del corpus E.
- **Esfuerzo** a 1–2 minutos por caso y evaluador: piloto + L1 (560 casos) ≈ 9 a 19 horas por persona.
- **Test sellado:** el del piloto (28) se mantiene. `test_nuevo` (410) es independiente y se abre una sola vez por versión de dataset.

## 5. Lo que este plan no hace
No etiqueta, no simula al evaluador B, no convierte acciones VERIS en categorías y no produce kappa ni métricas.
