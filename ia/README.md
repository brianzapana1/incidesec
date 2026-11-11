# ia/ — Componente de IA de IncideSec (pipeline reproducible, sin modelo académico final)

Estado (2026-11-10): código ejecutado y probado **solo con lógica y datos sintéticos de ensayo**. No hay etiquetas humanas, ni modelo académico, ni métricas científicas. La IA sugiere; una persona decide. Estado completo: `docs/ia/ESTADO_IA.md`; auditoría: `docs/ia/AUDITORIA_CIENTIFICA_IA.md`.

## Instalación (PowerShell, Python 3.12)
El entorno del proyecto vive fuera de OneDrive: `%LOCALAPPDATA%\IncideSec\venv-ia`.
```powershell
py -3.12 -m venv "$env:LOCALAPPDATA\IncideSec\venv-ia"
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pip install -r requirements-servicio.txt   # núcleo + pytest + FastAPI
```

## Pruebas (verifican lógica; no son evaluación científica)
```powershell
cd ia
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q
```

## Experimento de clasificación (taxonomía v2)
Requiere un dataset v2 (`id_ejemplo, texto, etiqueta, estado, fuente, tipo_ejemplo, corpus, procedencia, grupo_escenario`) y una configuración JSON con su SHA-256, las semillas, la rejilla y el criterio de abstención declarado **antes** de correr (`docs/ia/GUIA_PRIMER_EXPERIMENTO.md`).
```powershell
python -m incidesec_ia.experimento ejecutar   --config <cfg.json> --salida <corrida>     # train + validación (elige hiperparámetros y umbral)
python -m incidesec_ia.experimento abrir-test --corrida <corrida>                         # UNA sola vez por versión de dataset (sello)
```
Demostración del pipeline con datos **sintéticos de ensayo** (sus cifras no son resultados):
```powershell
python -m incidesec_ia.ensayo_sintetico --salida "$env:LOCALAPPDATA\IncideSec\ia-ensayos\datos"
python -m incidesec_ia.experimento ejecutar --config "$env:LOCALAPPDATA\IncideSec\ia-ensayos\datos\config_ensayo.json" --salida "$env:LOCALAPPDATA\IncideSec\ia-ensayos\corrida" --permitir-prueba --sellos "$env:LOCALAPPDATA\IncideSec\ia-ensayos\sellos"
```

## Anotación humana del piloto VCDB
```powershell
python -m incidesec_ia.anotacion validar --ficha datos\anotacion\ficha_A.csv --evaluador A --permitir-vacias
python -m incidesec_ia.anotacion acuerdo --ficha-a datos\anotacion\ficha_A.csv --ficha-b datos\anotacion\ficha_B.csv
```

## Servicio auxiliar (contrato v1, solo 127.0.0.1)
```powershell
$env:INCIDESEC_IA_MODELO_DIR = "<corrida>\modelo"          # opcional; sin modelo la clasificación responde NO DISPONIBLE
$env:INCIDESEC_IA_TOKEN = "<secreto de sesión>"             # opcional; Spring lo envía en X-Incidesec-Ia-Token
python -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090
```
`GET /v1/estado`, `POST /v1/clasificar`, `/v1/similares`, `/v1/resumen`, `/v1/asistente`. Sin BD, sin credenciales, sin organización: Spring Boot es el único cliente. Un modelo de ensayo sintético solo se carga con `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1` (laboratorio).

## Módulos
`esquema` (v1 y v2) · `importar` · `limpieza` · `particion` · `entrenar` (TF-IDF+LinearSVC, baselines) · `evaluar` (métricas, clasificación selectiva, bootstrap, errores) · `experimento` (orquestación y test sellado) · `graficas` (SVG) · `ensayo_sintetico` · `recuperar` (coseno, P@k, MRR, umbral) · `resumir` (estructurado y trazable) · `asistente` (reglas) · `sugerencia` · `acuerdo` · `anotacion` · `vcdb_piloto`.

Seguridad: `joblib` usa pickle; cargar solo modelos propios (el hash del manifiesto se verifica antes). No versionar datos, modelos ni corridas (`.gitignore`).
