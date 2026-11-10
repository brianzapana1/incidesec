# Estado del componente de IA

Fecha de corte: 2026-11-10 (commits `e74a7b8` y `e4258fc`; sin push). Python 3.12.10 (64 bits) instalado y venv en `%LOCALAPPDATA%\IncideSec\venv-ia`. **PROBADO** significa "pruebas de LOGICA ejecutadas sobre datos sinteticos/inventados, `45 passed`" (`ENTORNO_Y_RESULTADOS_PRUEBAS.md`). No es evaluacion cientifica; no existe modelo entrenado ni metricas; nada esta VALIDADO.

| Capacidad | DISENADO | IMPLEMENTADO | PROBADO (logica) | VALIDADO |
|---|---|---|---|---|
| Esquema/importacion de dataset | SI | SI (`esquema.py`, `importar.py`; `REPORTE_PUBLICO` y `permitir_sin_etiqueta` nuevos) | SI | NO |
| Limpieza, deduplicacion, grupos | SI | SI (`limpieza.py`) | SI | NO |
| Particion por grupos sin fuga | SI | SI (`particion.py`) | SI | NO |
| Clasificacion TF-IDF + LinearSVC + baselines | SI | SI (`entrenar.py`) | SI (tuberia, datos de prueba) | NO |
| Evaluacion y abstencion | SI | SI (`evaluar.py`) | SI (1 prueba corregida: defecto de la prueba) | NO |
| Recuperacion de similares (top-k, MRR) | SI | SI (`recuperar.py`) | SI | NO |
| Resumen extractivo trazable | SI | SI (`resumir.py`) | SI | NO |
| Asistente consultivo por reglas | SI | SI (`asistente.py`) | SI | NO |
| Sugerencia (propuesta inmutable + decision) | SI | SI en memoria (`sugerencia.py`) | SI | NO |
| Servicio FastAPI opcional | SI (por justificar) | SI (`ia/servicio/`) | SI (5 pruebas con `TestClient`) | NO |
| Piloto VCDB (200 casos publicos, ingles, sin etiquetas) | SI | SI (`vcdb_piloto.py`) | SI (filtros y reproducibilidad con datos en linea; construccion real reproducida: mismo SHA-256 en 2 corridas) | NO |
| Acuerdo entre evaluadores (kappa, desacuerdos) | SI | SI (`acuerdo.py`) | SI (valores conocidos) | NO |
| Etiquetado humano / doble anotacion | SI (`GUIA_ETIQUETADO.md`, `PROTOCOLO_DESACUERDOS.md`) | NO (plantilla CSV lista) | NO | NO |
| Integracion Spring Boot <-> IA | Parcial | NO | NO | NO |
| Abstencion en BD | Discrepancia registrada | NO | NO | NO |

## Piloto VCDB (hechos)
Fuente `vz-risk/VCDB` commit `f6f98c00f66ab35f5b49977a5852ce94a5bb31d1`, descargado 2026-11-10 (licencia CC BY-SA 4.0 verificada), 10 596 JSON `validated`, 3 548 pasan los filtros, piloto de **200** (semilla 42). Etiquetas IncideSec **vacias**. Particion provisional por grupos: 139/33/28 sin fuga detectada. Datos crudos y piloto **no versionados** (fuera del repo / `ia/.gitignore`). Detalle y SHA-256: `MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`; correspondencias candidatas: `COMPARACION_VERIS_INCIDESEC.md`; evaluacion: `DISENO_EVALUACION_IA.md`.

## Comando de pruebas (2026-11-10)
Desde `ia/`, en PowerShell: `& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q` → `45 passed, 1 warning` (starlette, ajeno). SHA-256 de `vcdb_piloto.jsonl` (no versionado): `f038afa23e294d857415af1cbed23f27c865ab4f76c4891e0331c61efe35cce9` (`MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`). Entorno y versiones: `ENTORNO_Y_RESULTADOS_PRUEBAS.md`.

## Que NO se hizo
No se entreno ningun modelo (ni con el piloto ni definitivo), no se calcularon metricas academicas, no se tradujo ningun texto, no se convirtieron etiquetas VERIS a IncideSec, no se toco backend/frontend, `docs/estado/*`, BD ni git (solo los commits `e74a7b8` y `e4258fc`).

## Que debe hacer el estudiante
1. Etiquetar el piloto con **dos evaluadores independientes** (`GUIA_ETIQUETADO.md`), ejecutar `python -m incidesec_ia.acuerdo` y resolver desacuerdos (`PROTOCOLO_DESACUERDOS.md`).
2. Decidir: clase `FUERA_DE_ALCANCE` o `DESCONOCIDA`+comentario; taxonomia definitiva y su mapeo con `categorias_incidente`; umbral de abstencion; representacion de la abstencion en BD; si el servicio FastAPI se justifica; seccion y RF del asistente (POR VERIFICAR en el PDF).
3. Decidir sobre la licencia CC BY-SA 4.0 si se quiere compartir el piloto o un modelo derivado (POR VERIFICAR con tutor/asesoria); por defecto no se versiona.
4. Conseguir datos representativos (sinteticos rotulados en espanol y/o `REAL_AUTORIZADO` con autorizacion escrita y anonimizacion) antes de cualquier afirmacion sobre MYPES/PYMES bolivianas.
5. Juicios de relevancia humanos para recuperacion y rubrica de resumen.
6. Modulo Java futuro (fuera de este alcance); al existir, actualizar `ESTADO_ACTUAL.md`, `MATRIZ_TRAZABILIDAD.md` y Postman (no se tocaron aqui).
