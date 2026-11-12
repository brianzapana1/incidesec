# Instrucciones exactas para las capturas (las toma el estudiante)

> **Actualización (2026-11-11, después de `e871c21`, asistente LLM+RAG):** con el código actual las suites completas dan **300** unitarias de backend, **352** de integración y **288** de Vitest. Las cifras 295 / 336 / 283 de abajo corresponden al commit `9101f21` (`RESUMEN_RESULTADOS.md`). Capture lo que salga realmente y anote el commit (`git log -1 --oneline`): ambas corridas son reales.

**Reglas:**
- Cada captura sale de una ejecución que usted hace en ese momento. No reutilice imágenes antiguas ni edite resultados.
- **Antes de guardar**, difumine o recorte: contraseñas, `accessToken`, cabecera `Authorization`, valor de cookies, `X-XSRF-TOKEN`, claves TOTP, códigos de recuperación y correos de personas reales.
- Nombre: `2026-11-12_<ID>_<descripcion>.png` en `docs/pruebas/evidencias/capturas/` (no se versiona). Anote el SHA-256: `Get-FileHash <archivo> -Algorithm SHA256`.
- Incluya en la captura la hora del sistema o el prompt, y ejecute `git log -1 --oneline` al inicio de la sesión de capturas. Debe mostrar `9101f21` o un commit posterior.

## A. Unitarias (VS Code + terminal PowerShell)
| ID | Qué abrir o ejecutar | Qué debe verse |
|---|---|---|
| CAP-U1 | VS Code: `backend/src/test/java/com/incidesec/backend/riesgos/servicio/RiesgoServiceTest.java`, línea 63 (`usaPuntuacionPxIYElNivelDeLaCeldaDelModelo`) | Código del test: preparación, llamada y aserción |
| CAP-U2 | `cd backend` → `mvn -B -ntp test "-Dtest=RiesgoServiceTest"` | `Tests run: 13, Failures: 0` y `BUILD SUCCESS` |
| CAP-U3 | VS Code: `seguridad/mfa/TotpTest.java`, línea 20 (`vectoresRfc6238Sha1`) | Vectores del RFC 6238 |
| CAP-U4 | `mvn -B -ntp test "-Dtest=TotpTest,AuthServiceTest"` | 5 + 14 pruebas OK |
| CAP-U5 | `mvn -B -ntp test` (suite completa) | Final: `Tests run: 295, Failures: 0, Errors: 0, Skipped: 0` y `BUILD SUCCESS` |
| CAP-U6 | `cd ..\frontend` → `pnpm test` | `Test Files 19 passed`, `Tests 283 passed` |
| CAP-U7 | VS Code: `frontend/src/features/mfa/mfa.test.tsx`, líneas 24–40 | Test que verifica que los códigos de recuperación se muestran una vez y no se persisten |
| CAP-U8 | `cd ..\ia` → `& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q` | `101 passed` |

## B. Integración
| ID | Qué ejecutar | Qué debe verse |
|---|---|---|
| CAP-I1 | `cd backend` → `. .\scripts\entorno-pruebas.ps1` | El mensaje con `-> Incidesec_test` (la contraseña **no** se imprime). Prueba que no se usa `incidesec_dev` |
| CAP-I2 | `mvn -B -ntp verify -Pintegracion` (unos 2 min) | Final: `Tests run: 336, Failures: 0, Errors: 0, Skipped: 0` y `BUILD SUCCESS` |
| CAP-I3 | `mvn -B -ntp verify -Pintegracion "-Dit.test=IncidentesIT,EvidenciasIT" "-Dsurefire.failIfNoSpecifiedTests=false" "-Dfailsafe.failIfNoSpecifiedTests=false"` | 16 + 14 pruebas OK |
| CAP-I4 | Igual que CAP-I3, con `"-Dit.test=IaPythonRealIT"` | 5 pruebas OK. Integración Spring ↔ Python real (modelo de **ensayo sintético**) |
| CAP-I5 | VS Code: `evidencias/EvidenciasIT.java`, línea 174 (`unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra`) | Código del test de aislamiento entre organizaciones |

### Postman (reimporte antes `backend/postman/IncideSec.postman_collection.json`)
Arranque el laboratorio con `cd backend; .\scripts\iniciar.cmd lab` y espere `DISPONIBLE`. Ejecute primero «Login correcto (por dominio)» **sin capturarlo**: su cuerpo contiene el token. Luego:

| ID | Petición | Qué capturar (pestañas Body + Test Results) |
|---|---|---|
| CAP-P1 | `1. Autenticacion › Login con clave incorrecta` | 401 `CREDENCIALES_INVALIDAS`; tests en verde |
| CAP-P2 | `8b › Crear incidente` | 201 con el código `INC-…` |
| CAP-P3 | `5 › Login organizacion B` y luego `8c › B consulta incidente de A (404)` | 404 `NO_ENCONTRADO` (aislamiento) |
| CAP-P4 | `6 › Sin permiso: listar usuarios (403)` | 403 `ACCESO_DENEGADO` |
| CAP-P5 | `9 › Logout` y después `Perfil con el token ya revocado (401)` | 204 y luego 401 |

No capture la pestaña **Headers** de la petición (muestra `Authorization`).

### Navegador (con el laboratorio en marcha y `cd frontend; pnpm dev`, en http://localhost:5173)
Use su cuenta de laboratorio (`lab-brian-a.example`), nunca `incidesec_dev`.

| ID | Pantalla | Qué debe verse |
|---|---|---|
| CAP-N1 | Login | Formulario (sin escribir la contraseña en la captura) |
| CAP-N2 | Inicio tras el login | Su nombre y su organización |
| CAP-N3 | Incidentes → un incidente | Detalle, historial y acciones |
| CAP-N4 | El mismo incidente, sección de evidencias | Archivo con «Huella SHA-256» |
| CAP-N5 | Riesgo del incidente (si hay un modelo vigente cargado) | Evaluación P×I y matriz 5×5. Si no hay modelo, capture el mensaje «modelo no configurado» |
| CAP-N6 | Panel «Asistencia de IA» | «No habilitada» o «sin modelo validado» (no inventa predicciones) |
| CAP-N7 | Auditoría | Eventos con el nombre y el correo del actor |
| CAP-N8 | DevTools (F12) → Application → Cookies | La columna **HttpOnly** marcada en la cookie de sesión. **Difumine la columna Value** |
| CAP-N9 | Sesión de la organización B, pegando la URL de un incidente de A | «No se pudo cargar el incidente» (sin datos de A) |

### E2E automatizado (con el laboratorio en marcha)
| ID | Qué ejecutar | Qué debe verse |
|---|---|---|
| CAP-E1 | `cd frontend` → `pnpm exec playwright test e2e/real.spec.ts e2e/humo.spec.ts` | `14 passed` |

## C. Regresión
| ID | Qué ejecutar | Qué debe verse |
|---|---|---|
| CAP-R1 | `git log --oneline -6` | Los commits del Hito P (`3c41393`, `079a9c7`, `1e1cd12`) y `9101f21` |
| CAP-R2 | `git show --stat 3c41393` | Los archivos cambiados (perfil staging, `BootstrapRunner`, `index.html`, Postman) |
| CAP-R3 | Reutilice CAP-U5, CAP-U6 y CAP-I2, tomadas **después** de CAP-R1 | Suites completas en verde con el código posterior al cambio |
| CAP-R4 | `git show 9101f21` | La corrección de la prueba inestable (`findAllByRole`), como hallazgo de regresión |

## D. Usabilidad (solo con personas reales)
1. Imprima o comparta `docs/despliegue/GUIA_EVALUADORES.md`, que contiene el recorrido de 10 tareas y el SUS.
2. Para cada participante, registre en `PLANTILLA_USABILIDAD.md`:
   - el perfil (rol, sin nombre si no autoriza);
   - la fecha;
   - el tiempo por tarea;
   - si la completó sin ayuda;
   - los errores observados;
   - las 10 respuestas SUS.
3. **Capturas:** solo de las pantallas del sistema que se usen en las tareas. No fotografíe a las personas sin su consentimiento.
4. Si no hay participantes antes de la entrega, se presenta el instrumento y el estado **PENDIENTE**. No se inventa nada.
