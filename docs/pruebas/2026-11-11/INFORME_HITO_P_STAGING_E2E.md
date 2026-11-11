# Informe de pruebas — Hito P (staging privado, E2E real, Newman, carga)

- **Fecha:** 2026-11-11.
- **Base:** commit `93ea95b` más los cambios de este hito.
- **Entorno:**
  - Windows 11 Pro, Intel i7-10700F, 31,9 GB de RAM;
  - Java 21.0.9, Node 24.18.0, Python 3.12.10;
  - Playwright 1.65.0 (Chromium), Newman 6.2.3;
  - PostgreSQL local, base `Incidesec_test` (perfil `test`).

No se publicó nada y no se tocó `incidesec_dev`.

## 1. Resultados ejecutados

| Prueba | Comando | Resultado |
|---|---|---|
| Unitarias backend | `mvn -B -ntp test` | **295/295** (294 + `staging_seAceptaSoloConSuNombreExacto`) |
| Vitest | `pnpm test` | **283/283** (19 archivos) |
| TypeScript / ESLint / build | `pnpm exec tsc -b`, `pnpm lint`, `pnpm build` | Sin errores; `dist/index.html` sin `<script>` en línea |
| Empaquetado | `mvn -B -ntp -DskipTests package` + `verify -Pintegracion -Dit.test=EmpaquetadoIT` | **3/3** |
| Arranque real | `.\scripts\probar-arranque.ps1 -Puerto 18080` | **ARRANQUE VERIFICADO** (401 en 4 endpoints, proceso vivo, sin `APPLICATION FAILED`) |
| **E2E real en navegador** | `pnpm exec playwright test e2e/real.spec.ts e2e/humo.spec.ts` | **14/14** en Chromium contra el backend de laboratorio (`iniciar.cmd lab`) |
| Newman (subconjunto prioritario), 1.ª corrida | 1, 4, 5, 6, 8b, 8c, Evidencias, 9 | 61 peticiones; 96 aserciones, 20 fallidas (análisis en §2) |
| Newman, tras corregir la colección | 1 y 9 | 10 peticiones; **17/17** aserciones |
| Carga acotada de solo lectura | `python -I backend/scripts/prueba-carga.py` | 3.200 GET autenticados, **0 errores** (§3) |

### Cobertura del E2E real (`frontend/e2e/real.spec.ts`)
Cuentas de PRUEBA creadas por `SemillaE2E` en organizaciones nuevas `it-*.example`. Las credenciales se guardan solo en `%LOCALAPPDATA%\IncideSec\e2e\cuentas.json`. Los casos cubiertos son:
- login y sesión restaurada al recargar;
- cookie HttpOnly invisible para JavaScript;
- registro de un incidente y de una acción;
- evidencia con huella SHA-256;
- bandeja de señales vacía;
- panel de IA "no habilitada" (no inventa predicciones);
- auditoría con el nombre y el correo del actor;
- otra organización no ve el incidente;
- usuario con permisos mínimos: sin menú de administración y con acceso denegado;
- ruta inexistente y vista móvil de 390 px sin desplazamiento horizontal;
- logout que revoca la sesión (`/api/auth/me` → 401).

El spec se ejecuta sin trazas, capturas ni video.

## 2. Análisis de Newman (primera ejecución real de la colección)
Comando, desde la raíz del repositorio. Newman 6.2.3 está en `%LOCALAPPDATA%\IncideSec\tools\newman`. El entorno `newman-env.json` está fuera del repo y contiene las cuentas de `SemillaE2E`. El reporte JSON se guarda fuera del repo y solo se extrae el resumen:
```powershell
& "$env:LOCALAPPDATA\IncideSec\tools\newman\node_modules\.bin\newman.cmd" run backend\postman\IncideSec.postman_collection.json `
  -e "$env:LOCALAPPDATA\IncideSec\e2e\newman-env.json" --reporters json --reporter-json-export <ruta-fuera-del-repo>\newman.json `
  --folder '1. Autenticacion' --folder '9. Logout y sesion revocable'   # 1.ª corrida: además 4, 5, 6, 8b, 8c y Evidencias
```

Todas las respuestas del backend coinciden con el diseño. Las 20 aserciones fallidas tienen estas causas:

| Casos | Respuesta real | Causa | Acción |
|---|---|---|---|
| 4 logins negativos | 403 `ORIGEN_NO_PERMITIDO` | Faltaba la cabecera `X-Incidesec-Token-Mode: body` (sin ella el login exige `Origin`: defensa CSRF esperada) | **Colección corregida**; repetido: 401/400 esperados |
| Perfil (me) | 200 | El script leía `collectionVariables` (el entorno usa variables de environment) y rechazaba la subcadena `password`, que aparece en los nombres de campo `cambioPasswordRequerido`/`passwordVenceEn` | **Colección corregida**: `pm.variables` y comprobación de claves exactas |
| B lee/edita un rol de A | 400 | `rolPostmanId` vacío: depende de la carpeta 2, omitida para no crear roles | Ninguna (artefacto del subconjunto) |
| Sin permisos: listar incidentes | 200 | La cuenta `lectorA` de la semilla tiene `INCIDENTES_LEER` por diseño. Las demás peticiones sin permiso dieron 403 | Ninguna; requiere una cuenta sin permisos (no creada) |
| Evidencias | 409 `INCIDENTE_CERRADO`, 404 y 401 | La carpeta 8b cierra el incidente antes; Newman no adjunta archivo (`src` vacío). El 401 aparece con `evidenciaId` vacío (ruta `//`) | Ninguna. La subida de evidencia se validó en navegador (E2E) |

Defectos del backend confirmados: **ninguno**.

## 3. Carga acotada (laboratorio, no staging)
400 peticiones por escenario; un solo login y después solo GET. Hay que tener en cuenta dos límites:
- la organización tiene pocos datos;
- los valores miden el portátil y no la capacidad de un VPS.

| Ruta | Concurrencia | OK | Error | rps | p50 ms | p95 ms | p99 ms | máx ms |
|---|---|---|---|---|---|---|---|---|
| `/api/auth/me` | 1 | 400 | 0 | 107 | 5,0 | 26,8 | 33,8 | 43,1 |
| `/api/auth/me` | 5 | 400 | 0 | 862 | 5,6 | 6,4 | 10,5 | 17,0 |
| `/api/auth/me` | 10 | 400 | 0 | 1105 | 8,5 | 12,5 | 24,9 | 30,2 |
| `/api/auth/me` | 20 | 400 | 0 | 1238 | 13,1 | 31,1 | 36,4 | 42,4 |
| `/api/incidentes?size=20` | 1 | 400 | 0 | 153 | 3,7 | 24,4 | 28,1 | 33,5 |
| `/api/incidentes?size=20` | 5 | 400 | 0 | 1217 | 4,0 | 4,7 | 7,5 | 15,1 |
| `/api/incidentes?size=20` | 10 | 400 | 0 | 1762 | 5,5 | 7,2 | 9,1 | 11,2 |
| `/api/incidentes?size=20` | 20 | 400 | 0 | 1928 | 8,5 | 18,0 | 29,3 | 34,7 |

## 4. Staging (registrado por la sesión anterior; no repetido)
`DIAGNOSTICO_DESPLIEGUE.md` §3 registra el ensayo con una base temporal `incidesec_staging`, el rol `incidesec_app` y el perfil `staging`. Resultados:
- 401 sin sesión;
- login sin `Origin` → 403;
- cookie `__Host-incidesec_sid` `Secure; HttpOnly; SameSite=Strict`;
- `/me` → 200 con `curl.exe`;
- logout sin CSRF → 403;
- Bearer → 401;
- limpieza completa.

El 401 inicial se debió al cliente: PowerShell 5.1 `Invoke-WebRequest` no reenviaba la cabecera Cookie manual. No es un defecto del backend. En esta sesión no quedaban procesos Java del ensayo.

## 5. NO ejecutado
- Docker Compose, Caddy, el certificado TLS y el proxy real. Por tanto, tampoco se validaron `X-Forwarded-*`, HSTS ni CSP servidas por HTTPS. Una petición HTTP local no sustituye esa prueba.
- La colección Newman completa: se omitieron las carpetas que crean usuarios o roles (2, 3), la de fuerza bruta (7, bloquea la cuenta) y las de MFA, riesgos, integraciones e IA.
- El E2E MFA TOTP real.
- La usabilidad con personas: hay cuestionario SUS en `GUIA_EVALUADORES.md`, pero **sin respuestas**.
- El cliente PULL de Wazuh y el gateway Postfix/Rspamd reales.
- El asistente LLM+RAG: solo diseño (`docs/ia/DISENO_LLM_RAG.md` §6).
