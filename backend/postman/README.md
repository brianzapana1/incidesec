# Colección Postman — IncideSec (seguridad)

**Estado:** IMPLEMENTADA, **NO EJECUTADA en Postman** (no hay Postman ni Newman instalados en la máquina de desarrollo y no se instaló ninguno). Validación realizada: estructura (JSON válido, 99 peticiones en 12 carpetas contadas el 2026-11-08, todas con `pm.test`). La carpeta `8d` (riesgos, 18 peticiones) **no está ejecutada**; sus pruebas automatizadas están en `RiesgosIT` (19) y `RiesgoServiceTest` (13), cierre del 2026-11-08. Los escenarios de seguridad (carpetas 1 a 9, 54 peticiones) se comprobaron con las pruebas de integración y con 23 llamadas HTTP reales desde PowerShell contra el servidor arrancado con `scripts/iniciar-laboratorio.ps1` (evidencia del 2026-11-07 en `docs/pruebas/2026-11-07/evidencias/http_real.txt`). Los escenarios de incidentes (carpetas `8b` y `8c`, 27 peticiones) están cubiertos por las pruebas de integración de `IncidentesIT` (125 en la suite completa de integración del cierre, 2026-11-08), pero **no tienen HTTP real ni ejecución en Postman**. Ejecútela en Postman y registre el resultado antes de declararla VALIDADA.

Instrucciones paso a paso (variables de entorno, bootstrap, arranque, importación, evidencias): **`docs/pruebas/GUIA_POSTMAN_WINDOWS.md`**.

## Archivos
- `IncideSec.postman_collection.json`: 99 peticiones en 12 carpetas. Seguridad (54 peticiones en 9 carpetas): autenticación, roles y permisos, usuarios y sesiones, auditoría, aislamiento, permisos, fuerza bruta, segundo factor opcional, logout. Incidentes (27 peticiones): `8b. Incidentes - flujo principal` (17) y `8c. Incidentes - permisos y aislamiento organizacional` (10). Riesgos (18 peticiones): `8d. Riesgos - evaluacion y matriz 5x5`, que pide `RIESGOS_LEER` y `RIESGOS_EVALUAR` y, para el listado por nivel, también `INCIDENTES_LEER`.
- `IncideSec_local.postman_environment.json`: variables vacías (sin credenciales). **No exporte el entorno con valores reales** ni lo suba a Git.

## Resumen
1. Defina `INCIDESEC_TEST_DB_URL` (`…/Incidesec_test`), `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD`.
2. `.\scripts\iniciar-laboratorio.ps1 -Bootstrap` (primera vez) o sin `-Bootstrap` (después).
3. Importe ambos JSON (si ya importó una versión anterior, reemplácela: Postman no se sincroniza solo), elija el entorno y complete `dominio`, `correo`, `password`, `dominioB`, `correoB`, `passwordB`, `correoSinPermisos`, `passwordSinPermisos`.
4. *Run collection* **en orden**. La carpeta 7 bloquea una cuenta ficticia 15 min; la 9 (logout) va al final.
5. Precondición de `8b` y `8c`: los administradores creados antes del módulo de incidentes no tienen permisos `INCIDENTES_*`. Repetir `.\scripts\iniciar-laboratorio.ps1 -Bootstrap` (requiere autorización explícita) antes de ejecutar esas carpetas; sin ello darán 403. Detalle en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.4.
6. Precondición de `8d`: el mismo bootstrap debe asignar `RIESGOS_*` al ADMIN, y la organización A necesita un modelo de riesgo vigente de 25 celdas cargado por SQL aprobado (pendiente). Sin modelo, `8d` da 409 `MODELO_NO_CONFIGURADO`. Ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4 y `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md` §12.

`accessToken*` son variables de colección que se rellenan en ejecución. El token se devuelve **solo** en `POST /api/auth/login` (o en la verificación MFA). Los resultados exportados del Runner contienen tokens: guárdelos solo en `docs/pruebas/<fecha>/raw/` (ignorado por Git).
