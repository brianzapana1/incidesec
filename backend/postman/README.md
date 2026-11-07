# Colección Postman — IncideSec (seguridad)

**Estado:** IMPLEMENTADA, **NO EJECUTADA en Postman** (no hay Postman ni Newman instalados en la máquina de desarrollo y no se instaló ninguno). Validación realizada: estructura (JSON válido, 54 peticiones en 9 carpetas, todas con `pm.test`, 0 tokens/credenciales/hashes). Los mismos escenarios de API se comprobaron con las pruebas de integración (MockMvc, 90) y con 23 llamadas HTTP reales desde PowerShell contra el servidor arrancado con `scripts/iniciar-laboratorio.ps1` (evidencia en `docs/pruebas/2026-11-07/evidencias/http_real.txt`). Ejecútela en Postman y registre el resultado antes de declararla VALIDADA.

Instrucciones paso a paso (variables de entorno, bootstrap, arranque, importación, evidencias): **`docs/pruebas/GUIA_POSTMAN_WINDOWS.md`**.

## Archivos
- `IncideSec.postman_collection.json`: 54 peticiones en 9 carpetas (autenticación, roles y permisos, usuarios y sesiones, auditoría, aislamiento, permisos, fuerza bruta, segundo factor opcional, logout).
- `IncideSec_local.postman_environment.json`: variables vacías (sin credenciales). **No exporte el entorno con valores reales** ni lo suba a Git.

## Resumen
1. Defina `INCIDESEC_TEST_DB_URL` (`…/Incidesec_test`), `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD`.
2. `.\scripts\iniciar-laboratorio.ps1 -Bootstrap` (primera vez) o sin `-Bootstrap` (después).
3. Importe ambos JSON, elija el entorno y complete `dominio`, `correo`, `password`, `dominioB`, `correoB`, `passwordB`, `correoSinPermisos`, `passwordSinPermisos`.
4. *Run collection* **en orden**. La carpeta 7 bloquea una cuenta ficticia 15 min; la 9 (logout) va al final.

`accessToken*` son variables de colección que se rellenan en ejecución. El token se devuelve **solo** en `POST /api/auth/login` (o en la verificación MFA). Los resultados exportados del Runner contienen tokens: guárdelos solo en `docs/pruebas/<fecha>/raw/` (ignorado por Git).
