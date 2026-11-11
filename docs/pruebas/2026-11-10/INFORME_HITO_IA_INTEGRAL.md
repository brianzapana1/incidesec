# Informe de pruebas — Hito IA integral (2026-11-10)

Alcance:
- Auditoría científica del módulo de IA.
- Pipeline v2 reproducible con test sellado, similares, resumen estructurado y asistente.
- Integración operativa Spring Boot ↔ Python, panel web y permisos `IA_USAR` / `IA_DECIDIR`.

Base: commit `425ba54` (hito D). Commits del hito: `539b4d9` (Python) y el commit de integración que acompaña a este informe. Sin push.

**Tipo de datos de cada prueba.** Lógica e integración con datos **inventados o sintéticos de ensayo** (`SINTETICO_PRUEBA`) y registros de prueba en `Incidesec_test`. **No** hay etiquetas humanas, modelo académico ni métricas científicas. `incidesec_dev` no se tocó. No se aplicaron migraciones: las tablas de IA de V1 se usaron sin DDL.

## 1. Resultados

| Suite | Comando | Resultado |
|---|---|---|
| Python (lógica, contrato v1) | `& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q` desde `ia/` | **78 passed** (antes 51), 1 aviso ajeno de starlette |
| Backend, unitarias | `mvn -B -ntp test` | **294 / 0 fallos / 0 omitidas** (antes 291) |
| Backend, integración (Incidesec_test) | `mvn -B -ntp verify -Pintegracion` | **336 / 0 fallos / 0 omitidas** (antes 317). Incluye `EmpaquetadoIT` 3/3, `IaIT` 13/13, `IaPythonRealIT` 5/5 (uvicorn real) y `SesionHttpRealIT` 2/2 |
| Arranque real del JAR | `.\scripts\probar-arranque.ps1` | **ARRANQUE VERIFICADO**: HTTP 401, proceso vivo, sin errores. IA apagada por defecto |
| Frontend | `pnpm exec tsc -b`, `pnpm lint`, `pnpm exec vitest run`, `pnpm build` | tsc y lint sin errores · **Vitest 283/283** (antes 274; `ia.test.tsx` 9) · build correcto |
| Scripts de permisos de laboratorio | restauración temporal `incidesec_ensayo_permisos_ia2` (eliminada al terminar) | `conceder_permisos_ia_lab.sql`: +4 filas en `rol_permisos`, +2 eventos de auditoría, idempotente. `conceder_permisos_integraciones_lab.sql` (ajustado al catálogo de 31): +18, idempotente, en cualquier orden. Ambos rechazan otra base. **No ejecutados** en `Incidesec_test` |
| Postman | — | +14 solicitudes en la carpeta `8k` (256 en total). **No ejecutada con Newman** |

La regresión completa se corrió dos veces. La primera tuvo 3 fallos, ambos defectos de prueba y no del producto:
- `SeguridadPoliticaIT` esperaba el catálogo anterior: 27/29 en lugar de 29/31.
- `SesionHttpRealIT` falló con `53300 too_many_connections`: los dos contextos Spring nuevos retenían sus pools. Se corrigió con `@DirtiesContext(AFTER_CLASS)` y un pool de 4.

La segunda corrida quedó en verde.

## 2. Medición observacional (no es una prueba de carga)
Medido por `IaPythonRealIT` en el portátil del estudiante, con Spring y Python en el mismo equipo:
- Resumen, 20 peticiones secuenciales: p50 9–14 ms, p95 10–16 ms según la corrida.
- 16 peticiones con 8 hilos y 4 cupos: 16 × 201.

No se generaliza a un servidor.

## 3. Ensayo del pipeline científico (datos sintéticos, cifras sin validez)
Comandos de `ia/README.md`, desde el commit `539b4d9`. La salida quedó fuera del repositorio, en `%LOCALAPPDATA%\IncideSec\ia-ensayos\2026-11-10-539b4d9`.

- **Dataset:** 176 filas `SINTETICO_PRUEBA`, SHA-256 `f729810102b52824780edb18376b8ebd3119a53ce4b6b858fd33df1a883bc462`. Se quitaron 41 duplicados exactos y 3 casi duplicados, y no hubo conflictos de etiqueta.
- **Partición:** por plantilla, sin fuga.
- **Hiperparámetros:** elegidos en CV agrupada dentro de train: `C=0.1`, `class_weight=balanced`, n-gramas 1–1, `min_df=1`.
- **Abstención:** criterio declarado riesgo ≤ 0,20. No se cumple en validación, así que el umbral queda en 0, es decir, sin abstención. Se informa así.
- **Test:** se abrió una sola vez y quedó sellado. Un segundo intento y un nuevo diseño sobre el mismo dataset abortan, verificado.
- **Lo que demuestra:** que el pipeline funciona y que generaliza a plantillas no vistas sin fuga. Por eso el F1 sintético es bajo; no es ningún resultado.
- **Reproducibilidad:** repetido, da las mismas métricas. El archivo `modelo.joblib` no es idéntico byte a byte entre corridas porque pickle no es determinista; sus predicciones y métricas sí lo son.

## 4. Auditoría (auditor-incidesec, lectura estática) y correcciones

| Hallazgo | Corrección | Prueba |
|---|---|---|
| **A1 (alto)** Un lector con menos permisos veía en lo guardado lo que vio quien pidió la sugerencia (nombres de evidencias, riesgo, señales) | `salida.permisosContexto` y redacción según los permisos de quien lee, en la lista y en la decisión | `IaIT.lectorConMenosPermisosNoVeLoQueVioQuienPidio` |
| M1 La respuesta de Python se aceptaba con poca validación | Fuente de cada hecho en un conjunto cerrado y texto literal del campo; acciones y estado comprobados; referencias del asistente solo con prefijos comprobables | `IaIT` (ids ajenos y resumen "generativo" dan 502) |
| M3 El token era opcional | Obligatorio en Spring (no arranca sin él) y en Python (`TOKEN_NO_CONFIGURADO`) | `IaServiceTest`, `test_servicio.py` |
| M4 `permitir-no-validado` se aceptaba fuera del laboratorio | Solo con el perfil `test`; si no, el arranque falla | Arranque real (perfil por defecto, IA apagada) |
| M5 Bastaba `VALIDADO` | Se exige `VALIDADO` **y** `activo` | `IaIT.modeloValidadoPeroNoActivoNoSeUsa` |
| M6 JSON sin límite en `/api/ia/*` | Filtro de 64 KiB antes de leer el cuerpo (411/413) | `IaIT.cuerpoDemasiadoGrandeSeRechazaAntesDeLeerlo` |
| M7 El script de integraciones no era idempotente tras conceder IA | Los permisos `IA_` se excluyen de los conteos | Restauración temporal (§1) |
| B4 Un pickle corrupto podía impedir el arranque del servicio | Captura general: el clasificador queda NO DISPONIBLE | `test_modelo_pickle_corrupto_no_tumba_el_servicio` |

Quedan como riesgos documentados, decisión del estudiante:
- **M2:** el hash del modelo no está anclado fuera de su carpeta. Una versión con otro hash se rechaza.
- **B5:** el tiempo de espera es por lectura, no un plazo total.
- **B6:** quien pide una sugerencia puede decidirla.
- **B8:** el resumen incluye evidencias archivadas.
- **B9:** no hay retención de `resultados_ia`.
- **B1:** el ADMIN creado por bootstrap recibe los permisos de IA.

## 5. No ejecutado
- Newman con la colección.
- Playwright (E2E en navegador), porque falta la cuenta de laboratorio.
- Pruebas de rendimiento o carga formales.
- Pruebas de usabilidad.
- Anotación humana, kappa, entrenamiento y evaluación con datos reales.
- Juicios de relevancia de similares y rúbrica de resumen.
- Laboratorio Wazuh/Postfix.
