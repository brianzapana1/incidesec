# Índice de evidencias — Etapa 3 (sección 3.6)

| # | Evidencia | Ubicación | Qué demuestra | Versionada |
|---|---|---|---|---|
| E1 | Reportes Surefire: 49 clases, 295 pruebas (XML + TXT por clase) | `docs/pruebas/2026-11-12/raw/surefire/` | Unitarias del backend | No (local; `raw/` en `.gitignore`) |
| E2 | Registro de la corrida unitaria | `raw/unit.log` | Comando y `BUILD SUCCESS` | No |
| E3 | Reportes Failsafe: 37 clases, 336 pruebas | `raw/failsafe/` | Integración Spring Boot + PostgreSQL + HTTP + Python | No |
| E4 | Registro de la corrida de integración (`base: Incidesec_test`) | `raw/verify-integracion.log` | Base de pruebas efectiva y resultado | No |
| E5 | JUnit de Vitest (283) y su registro | `raw/vitest-junit.xml`, `raw/vitest.log` | Unitarias del frontend | No |
| E6 | JUnit de pytest (101) | `raw/pytest-junit.xml` | Unitarias del módulo IA | No |
| E7 | Informe E2E / Newman / carga / arranque | `docs/pruebas/2026-11-11/INFORME_HITO_P_STAGING_E2E.md` | Navegador real 14/14, API, carga, JAR | Sí |
| E8 | Matriz de casos | `MATRIZ_CASOS_PRUEBA.md` | Qué se prueba y dónde | Sí |
| E9 | Resumen de resultados y limitaciones | `RESUMEN_RESULTADOS.md` | Cifras con fecha, hora y commit | Sí |
| E10 | Instrucciones de captura | `INSTRUCCIONES_CAPTURAS.md` | Cómo reproducir cada captura | Sí |
| E11 | Instrumento de usabilidad | `docs/despliegue/GUIA_EVALUADORES.md`, `PLANTILLA_USABILIDAD.md` | Guion y SUS (**sin datos todavía**) | Sí |
| E12 | Capturas del estudiante | `docs/pruebas/evidencias/capturas/2026-11-12_*.png` (+ SHA-256) | Evidencia visual | No (decisión del estudiante) |
| E13 | Commits del código probado | `git log`: `3c41393`, `079a9c7`, `1e1cd12`, `9101f21` | Trazabilidad versión ↔ prueba | Sí |
| E14 | Informes de hitos anteriores | `docs/pruebas/2026-11-07` … `2026-11-10` | Historial de pruebas por módulo | Sí |

Los archivos de `raw/` no contienen secretos: se buscó `password=`, claves PEM, `accessToken` y `INCIDESEC_TEST_DB_PASSWORD=`, con 0 coincidencias. Si se adjuntan al informe académico, conviene comprimirlos en un ZIP y anotar su SHA-256.
