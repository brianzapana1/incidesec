# Estado del componente de IA

Fecha de corte: 2026-11-10. Maquina de desarrollo sin Python real: **todo el codigo Python esta NO EJECUTADO**. IMPLEMENTADO significa "codigo escrito", no funcionando comprobado.

| Capacidad | DISENADO | IMPLEMENTADO (codigo escrito) | PROBADO | VALIDADO |
|---|---|---|---|---|
| Esquema/importacion de dataset | SI | SI (`esquema.py`, `importar.py`) | NO | NO |
| Limpieza, deduplicacion, grupos | SI | SI (`limpieza.py`) | NO | NO |
| Particion sin fuga | SI | SI (`particion.py`) | NO | NO |
| Clasificacion TF-IDF + LinearSVC + baselines | SI | SI (`entrenar.py`; sin modelo entrenado) | NO | NO |
| Evaluacion y abstencion | SI | SI (`evaluar.py`) | NO | NO |
| Recuperacion de similares | SI | SI (`recuperar.py`) | NO | NO |
| Resumen extractivo trazable | SI | SI (`resumir.py`) | NO | NO |
| Asistente consultivo por reglas | SI | SI (`asistente.py`) | NO | NO |
| Sugerencia (propuesta inmutable + decision) | SI | SI en memoria (`sugerencia.py`); sin persistencia Java | NO | NO |
| Servicio FastAPI opcional | SI (opcional, por justificar) | SI (`ia/servicio/`) | NO | NO |
| Integracion Spring Boot <-> IA | Parcial (contrato propuesto) | NO | NO | NO |
| Abstencion en BD | Discrepancia registrada | NO | NO | NO |

Pruebas escritas (`ia/tests/`, ~40 casos de logica) pendientes de correr: `cd ia; python -m pytest -q`. No hay metricas de modelo.

## Que debe aportar/decidir el estudiante
1. Instalar Python 3.12+ y correr `pip install -r requirements-dev.txt` y `pytest`; corregir lo que falle (el codigo no se ejecuto nunca) y registrar versiones reales.
2. Dataset aprobado: fuentes, tipo de ejemplo, autorizacion escrita para `REAL_AUTORIZADO`, anonimizacion, doble etiquetado.
3. Decisiones academicas: taxonomia definitiva y su mapeo con `categorias_incidente`; umbral de abstencion; representacion de la abstencion en BD (hoy sin columna; requiere migracion aprobada o convencion en `salida`); si el servicio FastAPI se justifica; seccion y numero de RF del asistente (POR VERIFICAR en el PDF).
4. Juicios de relevancia humanos para recuperacion y rubrica de resumen.
5. Modulo Java futuro (fuera de este alcance) que persista `resultados_ia`/decisiones y registre el modelo en `modelos_ia`; actualizar `ESTADO_ACTUAL.md`, `MATRIZ_TRAZABILIDAD.md` y Postman cuando exista (no se tocaron aqui).
