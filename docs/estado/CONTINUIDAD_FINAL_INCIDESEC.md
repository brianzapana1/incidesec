# Continuidad final de IncideSec (autónomo)

Fecha de corte: 2026-11-10. Este documento permite retomar el trabajo sin leer el historial. Los hechos se citan con su fuente. Cualquier cifra no ejecutada en esta fecha figura como **NO EJECUTADA** o **POR VERIFICAR**. Lo que no está en la lista de verificados no debe darse por funcionando.

Leyenda: **D** = diseñado · **I** = implementado · **P** = probado con ejecución citada · **V** = validado (además, criterio académico o entorno real).

---

## 1. Último commit y cambios pendientes

**Último commit (`git log -1`):** `5b24833` (2026-11-10; bloque de estabilización, lista abajo). Anterior de la ronda: `e4258fc` (2026-11-10 03:13 -0400) `docs(ia,db): piloto VCDB auditable ... informe de adopción V4/V5 con respaldo verificado`.

Commits de la ronda, del más reciente al más antiguo:
- Bloque de estabilización (2026-11-10, sin push): `5b24833` (corrección de `AgenteServiceTest`), `70e5137` (guía QR con teléfono y prueba Postman de identidad), `5be998d` (resumen de decisión V4/V5), `6e3ae92` (docs IA: taxonomía v2), `930e197` (OTP por correo con Mailpit y SMTP configurable), `cb0d249` (bienvenida en el primer acceso), `7d48928` (identidad legible del actor en auditoría), `acdd358` (logout voluntario lleva a `/`), `54c0e2a` (QR TOTP local), `d0b3c4b` (`METODO_MFA_EN_USO` traducido), `3acaee5` (`entorno-pruebas.ps1`). Informe: `docs/pruebas/2026-11-10/INFORME_PRUEBAS_ESTABILIZACION_MFA_AUDITORIA.md`.
- `e4258fc` piloto VCDB auditable (manifiesto, guías, kappa, partición por grupos) y `INFORME_DB_V4_V5_ADOPCION.md`.
- `6930215` correcciones MFA/C5/UI (error `MFA_FACTOR_ILEGIBLE`, diagnóstico de clave, permiso de asociación) y agentes Wazuh backend sin V5.
- `e74a7b8` base reproducible de IA (diseño, taxonomía, protocolo y paquete Python).
- `07fefaa` MFA TOTP de laboratorio, ajustes de C5 y frontend C6.
- `372bab0` bandeja de señales C5 y propuesta V5.
- `46c7838` preparación de C4 (Wazuh).

**Cambios sin commit** (`git status`, 2026-11-10):
- `frontend/package.json` (`@playwright/test` 1.65.0 en devDependencies y scripts `test:e2e`, `test:e2e:ui`), `frontend/pnpm-lock.yaml`.
- `frontend/playwright.config.ts`, `frontend/e2e/` (`humo.spec.ts`, `mfa-totp.spec.ts`): sin seguimiento.
- `frontend/vite.config.ts`, `frontend/eslint.config.js`: modificados; su diff no está descrito en el encargo: **revisar antes de commitear**.
- `.gitignore`: entradas de Playwright (`test-results/`, `playwright-report/`).
- `backend/postman/IncideSec.postman_collection.json`: carpeta de agentes y permisos de `8i`.
- `docs/` y `CLAUDE.md`: documentación de esta ronda.
- `docs/pruebas/GUIA_E2E_PLAYWRIGHT.md`: sin seguimiento.
- Sin seguimiento a propósito: `.postman/`, `postman/` (raíz), `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`. No commitear.

**Antes de commitear:** `git status`, `git diff`, `git diff --check`, `git diff --staged`; añadir solo los archivos del hito por nombre (no `git add .`); verificar que no entran secretos ni `.postman/`. Sin `git push`. Hash de la documentación: se registra después del commit, no antes.

---

## 2. Bases de datos y migraciones

### 2.1 Estado de las bases (SELECT de solo lectura, 2026-11-10, `docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md` §3)
| Objeto | Estado |
|---|---|
| `Incidesec_test` (única base de pruebas y laboratorio) | 39 tablas / 453 columnas / 92 FK / 118 índices / 21 triggers. **Recibe escrituras** (pruebas y backend). |
| `incidesec_dev` | **No tocada en esta ronda**. 34 tablas. No coincide con V1. No escribir en ella; no usar para pruebas ni bootstrap. |
| `flyway_schema_history` | **No existe** en ninguna base. |
| `credenciales_fuente` (V4) | **No existe**. |
| `agentes_wazuh` (V5) | **No existe**. |
| Rol `incidesec_app` | **No existe**. La aplicación conecta como `postgres`. |

### 2.2 Migraciones
| Migración | Ubicación | Estado |
|---|---|---|
| V1 `esquema_integrado_39_tablas` | `backend/src/main/resources/db/migration/` | Estado de referencia (39 tablas). No se ejecuta; en estrategia A se registra como BASELINE. |
| V2 `triggers_historial_y_politicas` | `db/migration/` | **Ya aplicado** de hecho en `Incidesec_test` (comparación de catálogo: no-op). |
| V3 `politicas_longitud_minima_15` | `db/migration/` | **NO aplicado.** Modifica filas: 657 con `longitud_minima < 15` a las 03:04 y 679 a las 03:10. Cambia un CHECK y dos defaults. |
| V4 `credenciales_fuente` | `backend/sql/propuestas/` | **Propuesta, NO aplicada.** Crea solo una tabla (12 columnas, 4 FK, 3 índices, sin triggers). |
| V5 `agentes_wazuh` | `backend/sql/propuestas/` | **Propuesta, NO aplicada.** Crea una tabla (19 columnas, 6 FK, 6 índices, 3 triggers, 2 funciones). Probada solo en base temporal (`AgentesWazuhMigracionIT`). No depende de V4. |
| Rollbacks | `backend/sql/propuestas/*_ROLLBACK.sql` | Sin ejecutar en bases permanentes. |

**Flyway:** preparado y **apagado** (`spring.flyway.enabled=false`, `clean-disabled=true`, `validate-on-migrate=true`, Flyway 12.4.0). Probado solo en bases temporales (`FlywayMigracionesIT` 5, `FlywayConfiguracionTest` 2). No adoptado.

**Estrategias para V4/V5** (medido en restauración temporal; `INFORME_DB_V4_V5_ADOPCION.md` §4):
- **A (recomendada por el informe):** baseline 1 y migrate de V2 a V5. Aplica V3. Resultado medido: 41/484/102/127/24, filas `<15` a 0, `validate` OK. Exige mover V4/V5 a `db/migration` y ajustar `FlywayMigracionesIT`, `AgentesWazuhMigracionIT` y `PropuestaCredencialesFuenteIT`.
- **C:** V5 (y V4 si se decide) manual con `psql` en transacción, Flyway apagado. Resultado solo V5: 40/472/98/124/24. No aplica V3.
- Numeración: si V4 se decide después de V5, renombrarla **V6**. **Ninguna estrategia está decidida ni autorizada.**

### 2.3 Respaldo
- **Ruta:** `C:\Users\zapan\AppData\Local\IncideSec\respaldos\20261110_030507\Incidesec_test_completo.dump` (fuera del repositorio y de OneDrive).
- **Fecha:** 2026-11-10 03:05:07 (-04). `pg_dump -Fc`, PostgreSQL 18.3.
- **Tamaño:** 11 252 511 bytes.
- **SHA-256:** `c640a8861489edc53624e4e880aab9414f5399b467bead818e89f86460a96720`.
- **Verificación:** `pg_restore --list` código 0, 39 entradas `TABLE DATA`; restauración de ensayo en base temporal con conteos 39/453/92/118/21.
- **Contenido sensible:** incluye hashes de contraseña y datos de usuarios. No copiar a OneDrive ni al repositorio.
- Hay además cuatro respaldos previos del 2026-11-09 en `...\IncideSec\respaldos\`. No se tocaron.
- **Cómo recuperarlo** (destructivo; requiere autorización expresa; backend y pruebas detenidos; el `DROP/CREATE` no se probó):
```powershell
$PG='D:\Program Files\bin'; $env:PGPASSWORD=$env:INCIDESEC_TEST_DB_PASSWORD   # no imprimir
$dump='C:\Users\zapan\AppData\Local\IncideSec\respaldos\20261110_030507\Incidesec_test_completo.dump'
& "$PG\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d postgres -X -c 'DROP DATABASE "Incidesec_test" WITH (FORCE)'
& "$PG\psql.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d postgres -X -c 'CREATE DATABASE "Incidesec_test"'
& "$PG\pg_restore.exe" -h localhost -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test --exit-on-error --no-owner $dump
```
- Variante no destructiva: restaurar en `incidesec_recuperada` y comparar. Antes de cualquier ejecución: un respaldo nuevo, justo antes (el dump de hoy es una instantánea de las 03:05).
- Comprobar el hash antes de restaurar: `(Get-FileHash -Algorithm SHA256 $dump).Hash`.

---

## 3. Módulos: terminados y faltantes (D / I / P / V)

| Módulo | D | I | P | V | Nota |
|---|---|---|---|---|---|
| Seguridad, sesiones por cookie, CSRF, RBAC | Sí | Sí | Sí (automatizado) | Parcial | Sin navegador. La V de 2026-11-07 era del JWT retirado. |
| Políticas de contraseña, cambio y alta administrativa | Sí | Sí | Sí | No | Límites M8 A4 abiertos. |
| Identidad del actor en auditoría y bienvenida de primer acceso (2026-11-10) | Sí | Sí | Sí (regresión de integración 306/0; Vitest 274/274 con API simulada) | No | Sin navegador. Instantánea del actor (D-AUD-02): propuesta NO aplicada. Prueba específica de `primerAcceso`: POR VERIFICAR. |
| MFA TOTP de laboratorio (3.6 y 3.8) | Sí | Sí | Sí (`MfaFuncionalIT` 19, en regresión 295/0 comunicada) | **No** | Prueba manual NO EJECUTADA. |
| MFA por correo (OTP) | Sí | Sí | Sí (GreenMail; Mailpit local con `MailpitRealIT` 4/4, 2026-11-10) | No | Apagado. SMTP real del estudiante y buzón externo: NO verificados. |
| Incidentes | Sí | Sí | Sí | No | Postman no ejecutada. |
| Evidencias | Sí | Sí | Sí | No | Sin procedencia en el esquema. |
| Riesgos 5×5 | Sí | Sí | Sí | No | Modelo R01–R06 **no cargado**; umbrales no aprobados. |
| Organización y logotipo | Sí | Sí | Sí | No | Requiere `INCIDESEC_LOGO_DIR`. |
| Integraciones: fuentes (C1) | Sí | Sí | Sí | No | Postman `8h` no ejecutada. |
| Ingesta núcleo (C2) | Sí | Sí (servicio) | Sí (servicio, sintético) | No | **Sin endpoint** (bloqueado por V4). |
| Correo (C3) | Sí | Sí (servicio) | Sí (sintético) | No | Sin Postfix/Rspamd reales. |
| Wazuh preparación (C4) | Sí | Parcial (normalizador y validador) | Unitario (sintético) | No | Sin cliente HTTP ni conexión. `DestinoSaliente` sin uso en producción. |
| Señales (C5) | Sí | Sí | Sí (`SenalesIT` 14) | No | Postman `8i` no ejecutada. |
| Frontend señales y fuentes (C6) | Sí | Sí | Sí (API simulada, `senales.test.tsx` 10, `fuentes.test.tsx` 5) | No | Sin navegador. |
| **Agentes Wazuh (backend)** | Sí | Sí | Parcial (`AgenteServiceTest` 9, `AgentesIT`) | No | **Sin V5: todo responde 503.** Sin UI. Sin conexión. Ver `docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md`. |
| Agentes Wazuh, esquema V5 | Sí | No aplicada | Base temporal (`AgentesWazuhMigracionIT` 8) | No | Pendiente de autorización. |
| IA (Python) | Sí | Sí | Lógica (`pytest` 45 passed) | No | Sin modelo ni métricas. Sin integración con Spring Boot. |
| Frontend (general) | Sí | Sí | Vitest 264/264 (API simulada) | No | Sin validación visual. |
| E2E Playwright | Sí | Sí (config y 2 specs) | **Humo** (5 passed, 3 skipped) | No | MFA real NO EJECUTADO. Sin commit. |
| Procedimientos de IA sobre datos reales | No | No | No | No | Requieren etiquetado humano y autorización. |
| Reportes e indicadores | No | No | No | No | Pendiente. |
| Eliminación lógica y filtros avanzados de incidentes | Parcial | No | No | No | Pendiente. |
| Procedencia de evidencias | No | No | No | No | Brecha de esquema; sin propuesta aprobada. |

---

## 4. MFA y procedimiento de activación

**Estado:** el TOTP de laboratorio está implementado y probado de forma automatizada (`MfaFuncionalIT` 19 `@Test`, `ConfiguracionMfaSeguraTest` 3, `GuardiaTotpLaboratorioTest` 2, `MfaCriptoVersionTest`). **Nunca lo ha probado una persona en navegador**: prioridad 1 del proyecto. El OTP por correo sigue apagado. `mfaObligatorio` no está activado en ninguna organización y no debe activarse sin la validación manual.

**Continuidad de clave:** factores nuevos guardan `v1:` + huella (12 hex SHA-256, no reversible). `DiagnosticoClaveTotp` avisa en el log si hay factores vigentes con otra clave (WARN; no bloquea). `MFA_FACTOR_ILEGIBLE` (409) reemplaza al 500 en secretos pendientes ilegibles. Decisiones D-MFA-LAB-12 y D-MFA-LAB-13.

**Procedimiento exacto** (desde PowerShell; no imprimir valores; no pegar secretos en el chat). Estado 2026-11-10: los pasos 2 (`mvn verify -Pintegracion` 306/0 con `EmpaquetadoIT`) y `probar-arranque.ps1` (ARRANQUE VERIFICADO) se ejecutaron en la estabilización; la prueba manual de los pasos 5 a 8 sigue NO EJECUTADA:
```powershell
# 1) Detener el servidor de laboratorio del puerto 8080 (Ctrl+C en su terminal). Comprobar que está libre:
Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue

# 2) Pruebas finales (desde backend\). Incluye EmpaquetadoIT (el JAR debe estar libre):
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
mvn -B -ntp verify -Pintegracion
.\scripts\probar-arranque.ps1 -Puerto 18080

# 3) Arrancar laboratorio con TOTP (solo esta ejecución):
.\scripts\iniciar.cmd lab -Totp

# 4) Claves de laboratorio y copia de respaldo (fuera de OneDrive y del repositorio; frase de paso de 14 caracteres o más):
.\scripts\mfa-lab.ps1 Estado
.\scripts\mfa-lab.ps1 Exportar -Ruta "<carpeta fuera de OneDrive>\mfa-lab-backup-v2.bin"
```
Pasos 5 a 8 (manuales, en navegador):
5. Como ADMIN de `lab-brian-a.example`, en `/seguridad` marcar **TOTP permitido** sin `mfaObligatorio` (`docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` §4.1). El SQL `habilitar_totp_laboratorio.sql` no se ejecuta salvo autorización.
6. Inscribir TOTP, confirmar, guardar códigos de recuperación; cerrar sesión e iniciar; rechazar código incorrecto y repetido; probar un código de recuperación de un uso (guía §6.1–6.4).
7. Revocar y regenerar con reautenticación; comprobar aislamiento con un usuario de otra organización; revisar cookies `HttpOnly` y cabecera `X-XSRF-TOKEN` en DevTools (guía §6.5–6.8).
8. Registrar resultados en `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md` sin códigos, contraseñas ni claves.

**Advertencias:** perder `mfa-totp.key` (o la clave de `mfa-lab`) deja inservibles los factores TOTP inscritos; no regenerar claves si solo existe una de las dos. `mfa-lab.ps1 Olvidar -Confirmo` borra las claves.

**Alternativa E2E (automatizada, no sustituye la prueba manual):** ver §6.

---

## 5. Python, IA y dataset

- **Python:** 3.12.10 (64 bits) en `C:\Users\zapan\AppData\Local\Programs\Python\Python312\python.exe` (instalado con winget `--scope user`; no usar el alias de la Tienda `WindowsApps\python.exe`).
- **Entorno virtual (fuera de OneDrive):** `%LOCALAPPDATA%\IncideSec\venv-ia`.
- **Comando de pruebas** (desde `ia\`):
```powershell
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q
```
Resultado del 2026-11-10: **45 passed, 1 warning** (starlette, ajeno). Es prueba de lógica con datos sintéticos inventados, no evaluación científica.
- **Piloto VCDB:** fuente `vz-risk/VCDB`, commit `f6f98c00f66ab35f5b49977a5852ce94a5bb31d1`, CC BY-SA 4.0, obtenido 2026-11-10 (07:06:33 UTC). Piloto de 200 casos (semilla 42, de 3 548 candidatos). SHA-256 de `vcdb_piloto.jsonl`: `f038afa23e294d857415af1cbed23f27c865ab4f76c4891e0331c61efe35cce9`. **No versionado** (solo manifiesto, scripts y docs). **Sin etiquetas**: la anotación humana está pendiente. Partición provisional 139/33/28 por grupos. Documentación: `docs/ia/MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`.
- **Modelo entrenado:** ninguno. **Métricas:** ninguna. **Dataset representativo de MYPES/PYMES bolivianas:** no existe. Los datos VCDB son en inglés, de EE. UU. en su mayoría (143 de 200), y no representan el contexto boliviano.
- **Lo que falta:** dos evaluadores independientes (`docs/ia/GUIA_ETIQUETADO.md`), `python -m incidesec_ia.acuerdo` y resolución de desacuerdos; decisiones académicas (clase `FUERA_DE_ALCANCE` o `DESCONOCIDA`, taxonomía, umbral de abstención, representación de la abstención en BD sin DDL aprobado, mapeo a `categorias_incidente`, justificación de FastAPI).
- **Licencia:** CC BY-SA 4.0. Compartir el piloto o un derivado requiere decisión con el tutor (POR VERIFICAR). Por defecto no se versiona (D-IA-09).

---

## 6. Pruebas y evidencias

Ejecutado el 2026-11-10 por el agente principal (comunicado; el documentador no reejecutó nada):

| Prueba | Comando | Resultado | Estado |
|---|---|---|---|
| Backend regresión | `mvn test-compile surefire:test failsafe:integration-test failsafe:verify -Pintegracion -Dit.test='!EmpaquetadoIT'` (desde `backend\`, contra `Incidesec_test`) | **295 pruebas, 0 fallos** | PROBADO |
| Frontend tipos | `pnpm exec tsc -b` | OK | PROBADO |
| Frontend lint | `pnpm lint` | OK | PROBADO |
| Frontend unitarias | `pnpm test` (Vitest, API simulada, `e2e/` excluido) | **264/264** | PROBADO |
| Frontend build | `pnpm build` | OK | PROBADO |
| E2E humo | `pnpm exec playwright test` (Chromium, Playwright 1.65.0) | **5 passed, 3 skipped** (4 de humo sin backend y la autoverificación TOTP RFC 6238; los 3 tests MFA reales omitidos por falta de variables `INCIDESEC_E2E_*`) | PROBADO (humo) |
| E2E MFA real | `pnpm exec playwright test e2e/mfa-totp.spec.ts` con backend `lab -Totp` | No ejecutado | **NO EJECUTADO** (selectores sin validar; deja TOTP activo en la cuenta usada) |
| Python | `pytest -q` en `ia\` con el venv | **45 passed, 1 warning** | PROBADO (lógica, sintético) |
| Postman | JSON de la colección | Balance de `{}` 4304/4304 y `[]` 1375/1375 revisado a mano; 21 carpetas y 222 peticiones por búsqueda de texto | **POR VERIFICAR** (`JSON.parse` no ejecutado; no hay node en el flujo del documentador) |

**NO EJECUTADO:**
- `EmpaquetadoIT` y `.\scripts\probar-arranque.ps1` tras los últimos cambios (el JAR estaba bloqueado por el servidor del 8080). **Sin arranque verificado de esta versión.**
- Prueba manual de MFA en navegador.
- Recorrido manual en navegador de los módulos (`docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md`).
- Postman y Newman: ninguna carpeta de la colección consta como ejecutada (`8b`/`8c` tienen un uso manual del 2026-11-08 sin evidencia en el repositorio). Pendientes: `8e`, `8f`, `8g`, `8h`, `8i` y la carpeta de agentes.
- Arranque de `dev`.
- Entrega SMTP real del OTP (SMTP no autorizado; STARTTLS configurado por defecto, no verificado en entrega).
- Conexión a cualquier Wazuh.

**Evidencias y dónde están:**
- Regresión y frontend: informes de `docs/pruebas/2026-11-10/`, incluido `INFORME_CIERRE_MFA_LAB_Y_C6.md` (cifras anteriores a esta ronda).
- E2E: `docs/pruebas/GUIA_E2E_PLAYWRIGHT.md` (sección «Estado real»); `frontend/test-results/.last-run.json` con `status: passed` (sin fecha ni salida: no citar como evidencia por sí solo).
- IA: `docs/ia/ENTORNO_Y_RESULTADOS_PRUEBAS.md`.
- DB: `docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md`.
- Pruebas de arranque previas: `docs/pruebas/2026-11-09/INFORME_EMPAQUETADO_Y_ARRANQUE.md` (anterior a la ronda).

---

## 7. Comandos para retomar

```powershell
# Git (solo lectura para revisar)
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec"
git status ; git log --oneline -6 ; git diff --stat

# Backend (desde backend\)
mvn -B -ntp test                                  # unitarias (*Test), sin PostgreSQL
mvn -B -ntp verify -Pintegracion                  # integración (*IT) contra Incidesec_test; incluye EmpaquetadoIT
mvn -B -ntp -DskipTests package                   # JAR (detener antes el servidor que lo bloquea)
.\scripts\probar-arranque.ps1 -Puerto 18080       # arranque real del JAR (código 0 = verificado)
.\scripts\iniciar.cmd lab [-Totp]                 # laboratorio; -Bootstrap solo con autorización
.\scripts\iniciar.cmd dev -SoloVerificar          # verificación de dev, sin escribir
.\scripts\mfa-lab.ps1 Estado

# Frontend (desde frontend\)
pnpm install
pnpm exec tsc -b ; pnpm lint ; pnpm test ; pnpm build
pnpm exec playwright test e2e/humo.spec.ts        # humo, sin backend
pnpm exec playwright test                         # todos (MFA real requiere variables de sesión)

# IA (desde ia\)
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q
```

Variables para pruebas de integración y laboratorio: `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD` (ver `backend/README.md` §3). Nunca apuntar a `incidesec_dev`. Las contraseñas y claves solo por variables de sesión.

Comandos de respaldo (verificar antes de cualquier migración): ver §2.3. Postman: reimportar `backend/postman/IncideSec.postman_collection.json` reemplazando la anterior.

---

## 8. Bloqueos de autorización (nada de esto se ejecutó)

1. Aplicar V5 en `Incidesec_test` (y decidir V4): requiere respaldo justo antes, detener backend y pruebas, y la elección A o C.
2. Estrategia A: copiar V5 (y V4 o V6) a `db/migration` con hash idéntico, ajustar tres pruebas de Flyway, reconstruir el JAR y habilitar Flyway una sola vez (baseline 1). **Incluye V3** (UPDATE de unas 679 filas).
3. Estrategia C: aplicar solo V5 con `psql` y guardas (`INFORME_DB_V4_V5_ADOPCION.md` §6.2). No aplica V3.
4. Crear el rol `incidesec_app` y sus GRANT (opcional; fuera de este hito).
5. Concesiones de permisos en bases existentes: `SENALES_*`, `FUENTES_*` y `AGENTES_*` a los ADMIN de laboratorio A y B. `conceder_permisos_fuentes.sql` ya incluye `FUENTES_*` y `SENALES_*` (no ejecutado); **falta añadir `AGENTES_*`** (tarea pendiente). `habilitar_totp_laboratorio.sql` ya no es necesario: los ADMIN de A y B tienen `SEGURIDAD_CONFIGURAR` (SELECT) y el TOTP se habilita desde `/seguridad`.
6. Bootstrap (`iniciar.cmd lab -Bootstrap`): requiere autorización explícita.
7. Activar el OTP por correo: SMTP de prueba autorizado, STARTTLS verificado en la práctica, buzón controlado y decisión expresa.
8. Activar `mfaObligatorio` en cualquier organización: no autorizado (requiere validación manual y procedimiento de recuperación de cuentas).
9. Cargar el modelo de riesgo R01–R06: requiere aprobación académica de umbrales y respaldo.
10. Versionar el piloto VCDB o un derivado: decisión con el tutor (licencia CC BY-SA 4.0).
11. Commit de la ronda: lo hace el coordinador con autorización del estudiante, tras verificar Markdown y regresión (CLAUDE.md).
12. Cualquier escritura en `incidesec_dev`: no autorizada.

---

## 9. Orden de trabajos priorizado

1. **MFA en navegador** (manual, §4). Es el pendiente más importante para la entrega del 12 de noviembre.
2. **Cierre de versión:** detener el servidor del 8080; `mvn verify -Pintegracion` completo; `probar-arranque.ps1`. Sin esto no hay arranque verificado.
3. **Commit de la ronda** (código de MFA, agentes backend, IA, E2E y documentación), tras verificar Markdown y regresión. Registrar el hash en el documento que corresponda, no antes.
4. **Decisión y ejecución de la base** (V4/V5): elegir A o C, respaldo justo antes, parar backend y pruebas. Antes de V5, resolver la causa de la discrepancia D1.
5. **Postman:** validar el JSON (`JSON.parse`), reimportar, ejecutar `8e` a `8i` y la carpeta de agentes cuando exista V5; resumen sin tokens.
6. **E2E MFA real** (`e2e/mfa-totp.spec.ts`) con cuenta de `Incidesec_test`; ajustar selectores si hace falta.
7. **Permisos en bases:** ampliar `conceder_permisos_fuentes.sql` a `AGENTES_*` (ya incluye `FUENTES_*` y `SENALES_*`), con autorización y respaldo.
8. **Interfaz de agentes** (no existe) y pruebas con la tabla real.
9. **Pruebas faltantes de señales y fuentes:** desasociar y edición de fuente; `FUENTE_INCOMPLETA` con motivos.
10. **IA:** etiquetado humano del piloto y decisiones académicas; no entrenar antes.
11. **Limpieza de documentación:** restos de JWT en `CLAUDE.md` (`seguridad`, `config`, `INCIDESEC_JWT_SECRET`) y avisos «sin commit» antiguos en las guías; POR VERIFICAR su alcance.

---

## 10. Riesgos y lo que NO debe asumirse

- **`Incidesec_test` cambia constantemente.** Un dump de hoy no sirve para una ejecución de mañana: repetir el respaldo.
- **D1 de V5** (`PROPUESTA_AGENTES_WAZUH_V5.md` §10): el informe registra que `APROBADO → SOLICITADO` fue rechazado en el ensayo («Transicion no permitida»), pero la propuesta dice que no hay trigger que lo impida. **Discrepancia: POR VERIFICAR la causa** antes de aplicar V5.
- **V3 modifica datos** y no tiene rollback con los valores previos.
- **Agentes Wazuh:** el módulo responde 503 por diseño. No asumir que funciona con datos reales.
- **Permisos sin concesión:** `SENALES_*`, `FUENTES_*` y `AGENTES_*` no están en los ADMIN de ninguna base hasta concederlos. Sin ellos, 403.
- **Postman:** no ejecutada en ningún módulo reciente. Una colección importada antes debe reemplazarse.
- **E2E:** humo PROBADO; el flujo MFA real no se ha ejecutado; con el test real el TOTP queda activo en la cuenta (usar una cuenta de prueba de `Incidesec_test`).
- **`frontend/vite.config.ts` y `eslint.config.js`:** cambios sin commit no descritos en el encargo.
- **Secretos:** no escribir contraseñas, códigos TOTP, de recuperación ni claves en documentos, capturas o chat. No existe archivo `.env`.
- **OneDrive:** no guardar respaldos, copias de claves ni el venv dentro de OneDrive o del repositorio.
- **Contradicciones de cifras:** el número de `AgentesWazuhMigracionIT` era 7 en documentos previos y 8 en el recuento actual. Usar el recuento de la última ejecución citada.
- **Mismatch del esquema:** `CLAUDE.md` y D2 dicen 34 tablas; la base y V1 tienen 39. Corregido en `CLAUDE.md` y D-DB-02; D2 queda como registro histórico.

---

## 11. No afirmar

Lo siguiente **no** debe presentarse como validado, funcionando o aprobado:
- Que el MFA funciona para una persona en navegador. Solo hay pruebas automatizadas y un humo de E2E.
- Que el flujo MFA real de Playwright pasa. Está **NO EJECUTADO**.
- Que el backend arranca con la versión actual. `EmpaquetadoIT` y `probar-arranque.ps1` **NO EJECUTADOS** tras los últimos cambios.
- Que los agentes Wazuh funcionan, ni que se conectan a Wazuh. Responden 503 y no hay conexión.
- Que V4 o V5 están aplicadas. Ninguna base las tiene.
- Que Flyway está adoptado. Está apagado.
- Que la IA clasifica bien, ni que hay métricas, modelo o dataset representativo de MYPES/PYMES bolivianas.
- Que el piloto VCDB está etiquetado. No lo está.
- Que la colección Postman funciona. No se ha ejecutado en Postman ni Newman, y `JSON.parse` no se ha verificado.
- Que las pruebas de navegador o de usabilidad con usuarios se han hecho. No.
- Que el OTP por correo entrega mensajes. Está apagado y sin entrega verificada.
- Que los requisitos RF/RNF y sus identificadores son los del documento académico. El PDF no está en el repositorio: POR VERIFICAR.
- Que `incidesec_dev` está sin cambios desde siempre. Solo se verificó en esta ronda que no se tocó.
- Cualquier cifra de este documento que no tenga comando, fecha y fuente citados.
