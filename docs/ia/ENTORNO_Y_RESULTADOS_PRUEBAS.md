# Entorno de Python y resultados de pruebas del componente de IA

Fecha de la corrida: 2026-11-10. Estas son pruebas de **logica** sobre datos **sinteticos rotulados** (`SINTETICO_PRUEBA` e inventados en linea). **No son evaluacion cientifica** y no producen metricas del modelo (secciones 3.6 / 3.8). Las corridas del hito IA integral (2026-11-10, commits `539b4d9` y `1a3c593`) estan en §4.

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
No hay modelo entrenado sobre datos reales, ni metricas, ni validacion de etiquetas. La integracion con Spring Boot SI esta probada desde el hito IA integral (§4). La corrida de 45 pruebas de esta seccion queda como historial. "45 passed" significa que la logica de esquema, limpieza, particion, entrenamiento reproducible, abstencion, recuperacion, resumen, asistente, sugerencia, servicio, filtros del piloto y kappa se comporta como las pruebas la describen.

## 4. Hito IA integral (2026-11-10; commits `539b4d9` y `1a3c593`)

Resultados comunicados por el agente principal en `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md` (§1). Este documento los cita; el documentador no los reejecuto.

| Suite | Comando | Resultado |
|---|---|---|
| Python (logica y contrato v1) | `& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q` desde `ia/` | **78 passed** (antes 51 en HITO D; aviso de starlette, ajeno) |
| Backend, unitarias | `mvn -B -ntp test` | 294 / 0 fallos / 0 omitidas (antes 291) |
| Backend, integracion (`Incidesec_test`) | `mvn -B -ntp verify -Pintegracion` | 336 / 0 fallos / 0 omitidas (antes 317). Incluye `IaIT` 13/13, `IaPythonRealIT` 5/5 (uvicorn real), `SesionHttpRealIT` 2/2 y `EmpaquetadoIT` 3/3 |
| Arranque real del JAR | `.\scripts\probar-arranque.ps1` | ARRANQUE VERIFICADO: HTTP 401, proceso vivo, sin errores; IA apagada por defecto |
| Frontend | `pnpm exec tsc -b`, `pnpm lint`, `pnpm exec vitest run`, `pnpm build` | tsc y lint sin errores; Vitest 283/283 (antes 274; `ia.test.tsx` 9); build correcto |
| Scripts de permisos de laboratorio | restauracion temporal (eliminada al terminar) | `conceder_permisos_ia_lab.sql` y `conceder_permisos_integraciones_lab.sql`: probados e idempotentes; **NO ejecutados** en `Incidesec_test` |
| Postman | — | 256 solicitudes (+14 en la carpeta `8k`). **NO ejecutada con Newman** |
| Playwright | — | **NO EJECUTADO** (falta cuenta de laboratorio) |

Notas de interpretacion:
- `IaPythonRealIT` usa `Assumptions`: si no existe el venv de Python, la prueba se **omite** y no cuenta como aprobada. La cifra 5/5 con 0 omitidas es la comunicada.
- Medicion observacional en un solo equipo (Spring y Python en el mismo portatil): resumen vía Spring, 20 peticiones secuenciales, p50 9–14 ms y p95 10–16 ms según la corrida; 16 peticiones con 8 hilos y 4 cupos: 16 × 201. **No es una prueba de carga** ni se generaliza a un servidor.

### Ensayo del pipeline (datos sinteticos; cifras sin validez)
- Dataset: 176 filas `SINTETICO_PRUEBA`, SHA-256 `f729810102b52824780edb18376b8ebd3119a53ce4b6b858fd33df1a883bc462`. Se quitaron 41 duplicados exactos y 3 casi duplicados; sin conflictos de etiqueta.
- Particion por plantilla, sin fuga. Hiperparametros elegidos en CV agrupada dentro de train: `C=0.1`, `class_weight=balanced`, n-gramas 1–1, `min_df=1`.
- Abstencion: criterio declarado riesgo ≤ 0,20; no se cumple en validacion, asi que el umbral queda en 0 (sin abstencion).
- Test abierto una sola vez y sellado; un segundo intento y un nuevo diseño sobre el mismo dataset abortan (verificado).
- Lo que demuestra: que el pipeline funciona y generaliza a plantillas no vistas sin fuga. **No es un resultado científico.** `modelo.joblib` no es identico byte a byte entre corridas (pickle no es determinista); predicciones y metricas si.

### Auditoria del hito
Auditoria estatica (`auditor-incidesec`) y correcciones A1, M1, M3 a M7 y B4, con sus pruebas (detalle en el informe, §4). Riesgos aceptados y no corregidos: M2, B5, B6, B8, B9 y B1, pendientes de decision del estudiante.
