# Entorno de Python y resultados de pruebas del componente de IA

Fecha de la corrida: 2026-11-10. Estas son pruebas de **logica** sobre datos **sinteticos rotulados** (`SINTETICO_PRUEBA` e inventados en linea). **No son evaluacion cientifica** y no producen metricas del modelo (secciones 3.6 / 3.8).

## Entorno verificado
| Elemento | Valor real |
|---|---|
| Instalacion | `winget install --id Python.Python.3.12 -e --source winget --scope user` (instalador oficial `https://www.python.org/ftp/python/3.12.10/python-3.12.10-amd64.exe`, winget informo "hash del instalador verificado") |
| Version | `Python 3.12.10`, 64 bits (`struct.calcsize('P')*8 == 64`) |
| Ejecutable real (`sys.executable`) | `C:\Users\zapan\AppData\Local\Programs\Python\Python312\python.exe` (NO el alias de la Tienda; el alias `WindowsApps\python.exe` solo mostraba el aviso de la Tienda) |
| Entorno virtual (fuera de OneDrive) | `%LOCALAPPDATA%\IncideSec\venv-ia` |
| Instalacion | `pip install -r ia/requirements-dev.txt` y `-r ia/requirements-servicio.txt` (opcional, para `test_servicio.py`) |

Las versiones exactas de `requirements*.txt` existen y son compatibles con Python 3.12: **no se cambio ninguna**.

### `pip freeze` (resumido)
Direct: `scikit-learn==1.5.2`, `numpy==2.1.3`, `scipy==1.14.1`, `joblib==1.4.2`, `pytest==8.3.4`, `fastapi==0.115.5`, `uvicorn==0.32.1`, `httpx==0.27.2`.
Transitivas resueltas por pip (no fijadas en el repo): `threadpoolctl==3.8.0`, `iniconfig==2.3.1`, `packaging==26.3`, `pluggy==1.7.0`, `colorama==0.4.6`, `starlette==0.41.3`, `pydantic==2.14.3`, `pydantic_core==2.50.4`, `anyio==4.16.0`, `h11==0.16.0`, `httpcore==1.0.9`, `certifi==2026.10.23`, `click==8.5.1`, `idna==3.20`, `sniffio==1.3.1`, `annotated-types==0.8.0`, `typing_extensions==4.16.0`, `typing-inspection==0.4.5`.

## Comando y resultado
Comando (desde `ia/`): `%LOCALAPPDATA%\IncideSec\venv-ia\Scripts\python.exe -m pytest -q`

| Corrida | Resultado exacto |
|---|---|
| 1 (solo `requirements-dev.txt`) | `1 failed, 35 passed, 1 skipped` (el skip es `test_servicio.py`: `fastapi` no instalado) |
| 2 (+ `requirements-servicio.txt`, tras corregir la prueba fallida) | `41 passed, 1 warning` |
| 3 (+ pruebas nuevas del piloto y del acuerdo) | **`45 passed, 1 warning`** (1.26 s) |

La advertencia es un `DeprecationWarning` de `starlette.testclient` (alias de `anyio`), ajena al codigo del proyecto.

## Defecto encontrado y corregido
`tests/test_modelo.py::test_abstencion_por_umbral_y_cobertura` fallo con `assert 0.25 == 0.0`. Causa comprobada: el dataset sintetico trae 6 de 24 filas con la clase `DESCONOCIDA`, de modo que el modelo la predice por si mismo; la prueba suponia que con umbral negativo la tasa de abstencion es 0. Es un **defecto de la prueba**, no de `evaluar.py` (la abstencion por margen funciona: con umbral `1e9` la tasa fue 1.0). Correccion: la prueba ahora exige que, con umbral negativo, la tasa sea exactamente la fraccion de predicciones directas `DESCONOCIDA`. No se relajo ninguna otra asercion.

## Cambios de codigo en `ia/` hechos en esta sesion (pruebas incluidas)
- `esquema.py`: `FUENTES` admite `REPORTE_PUBLICO`; `validar_filas(..., permitir_sin_etiqueta=False)` acepta etiqueta vacia solo cuando se pide explicitamente (datasets pendientes de anotacion). Por defecto la validacion es igual de estricta que antes.
- Nuevos: `vcdb_piloto.py`, `acuerdo.py`, `tests/test_vcdb_acuerdo.py` (4 pruebas de logica con datos inventados en linea).

## Lo que esto NO demuestra
No hay modelo entrenado sobre datos reales, ni metricas, ni validacion de etiquetas, ni prueba de integracion con Spring Boot. "45 passed" significa que la logica de esquema, limpieza, particion, entrenamiento reproducible, abstencion, recuperacion, resumen, asistente, sugerencia, servicio, filtros del piloto y kappa se comporta como las pruebas la describen.
