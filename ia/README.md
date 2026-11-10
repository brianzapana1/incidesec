# ia/ — Base reproducible del componente de IA (sin modelo final)

Estado: codigo escrito y **NO EJECUTADO** (la maquina de desarrollo no tenia Python real). Ninguna prueba ni comando de este README se ha corrido. Ver `docs/ia/ESTADO_IA.md`.
No hay modelo entrenado, ni dataset aprobado, ni metricas. La IA sugiere; una persona decide.

## Instalacion (PowerShell, Python 3.12+)
```powershell
cd ia
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r requirements-dev.txt          # nucleo + pytest
python -m pip install -r requirements-servicio.txt     # OPCIONAL: FastAPI
```
Las versiones de `requirements*.txt` son las propuestas y no se verificaron con pip: si alguna no resuelve, ajustarla y registrarlo.

## Pruebas (verifican LOGICA, no son evaluacion cientifica)
```powershell
python -m pytest -q                       # todas (las del servicio se omiten si falta fastapi)
python -m pytest -q -m "not servicio"
```

## Flujo con un dataset AUTORIZADO (no el de ejemplo)
```powershell
python -m incidesec_ia.importar --origen datos\reales\ds.csv --destino salidas\ds_v1 --autorizado-por "Nombre Apellido"
python -m incidesec_ia.entrenar --dataset salidas\ds_v1\dataset.jsonl --salida artefactos\modelo_v0 --version v0.1-borrador --semilla 42
python -m incidesec_ia.evaluar  --dataset salidas\ds_v1\dataset.jsonl --modelo-dir artefactos\modelo_v0 --particion val --umbral-margen 0.0 --salida salidas\eval_val
```
`SINTETICO_PRUEBA` se rechaza salvo `--permitir-prueba` (solo para probar la logica; sus resultados no son citables). Use `test` una sola vez, al final.

## Servicio opcional
```powershell
$env:INCIDESEC_IA_MODELO_DIR = "artefactos\modelo_v0"
python -m uvicorn servicio.app:app --host 127.0.0.1 --port 8001
```
Sin BD, sin credenciales, sin organizacion; Spring Boot es el unico cliente previsto.

## Modulos
`esquema` (formato/etiquetas) · `importar` (manifiesto SHA-256) · `limpieza` (dedup, grupos) · `particion` (sin fuga) · `entrenar` (TF-IDF+LinearSVC, baselines) · `evaluar` (metricas, abstencion) · `recuperar` (coseno, MRR) · `resumir` (extractivo trazable) · `asistente` (reglas, intenciones cerradas) · `sugerencia` (propuesta inmutable + decision).

Seguridad: `joblib` usa pickle; cargar solo modelos propios (el hash del manifiesto se verifica antes de cargar). No versionar datos ni modelos (`.gitignore`).
