# Resumen de resultados realmente ejecutados (Etapa 3)

## Entorno
- **Máquina:** Windows 11 Pro, Intel i7-10700F, 31,9 GB de RAM.
- **Herramientas:** Java 21.0.9, Maven, Node 24.18.0, pnpm, Python 3.12.10, pytest 8.3.4.
- **Base:** PostgreSQL local, base **`Incidesec_test`**. Los registros muestran `base: Incidesec_test`. `incidesec_dev` no se usó.
- **Código:** commit `9101f21`. El backend es idéntico a `1e1cd12`/`3c41393`; `9101f21` solo agrega la estabilización de una prueba del frontend.

## 1. Corridas del 2026-11-11 (posteriores a los cambios del Hito P)
| # | Tipo | Comando | Inicio | Resultado | Reporte |
|---|---|---|---|---|---|
| 1 | Unitarias backend | `mvn -B -ntp test` | 17:40:23 | **295/295**, 0 fallos, 0 omitidas, 49 clases, BUILD SUCCESS | `raw/surefire/`, `raw/unit.log` |
| 2 | Integración backend + PostgreSQL | `mvn -B -ntp verify -Pintegracion` | 17:38:17 (fin 17:39:53) | **336/336**, 0 fallos, 0 omitidas, 37 clases, BUILD SUCCESS | `raw/failsafe/`, `raw/verify-integracion.log` |
| 3 | Unitarias frontend | `pnpm exec vitest run` | 17:40:31 | **283/283**, 19 archivos | `raw/vitest-junit.xml`, `raw/vitest.log` |
| 4 | Unitarias IA (Python) | `python -m pytest -q` (en `ia/`, venv de laboratorio) | 17:36:38 | **101/101** | `raw/pytest-junit.xml` |
| 5 | E2E en navegador real | `pnpm exec playwright test e2e/real.spec.ts e2e/humo.spec.ts` | 2026-11-11 tarde | **14/14** (Chromium) | `../2026-11-11/INFORME_HITO_P_STAGING_E2E.md` |
| 6 | JAR y arranque | `EmpaquetadoIT` + `probar-arranque.ps1` | 2026-11-11 | 3/3 y ARRANQUE VERIFICADO | ídem |
| 7 | API por colección | Newman, carpetas 1 y 9 | 2026-11-11 | 17/17 aserciones | ídem |
| 8 | Carga acotada | `backend/scripts/prueba-carga.py` | 15:37 | 3.200 GET, 0 errores | ídem |

**Desglose de las unitarias backend (295):**
- seguridad 164;
- integraciones 58;
- incidentes 19;
- organizaciones 14;
- riesgos 13;
- agentes 9;
- evidencias 8;
- configuración y guardas 7;
- IA 3.

**Desglose de integración (336):**
- seguridad 173;
- integraciones 41;
- configuración, empaquetado y migraciones 20;
- riesgos 19;
- IA 18, de las cuales 5 son con el proceso Python real (`IaPythonRealIT`);
- incidentes 16;
- organizaciones 15;
- evidencias 14;
- señales 14;
- agentes 6.

`MailpitRealIT` registró 0 pruebas: se omite si Mailpit no está en ejecución, y no lo estaba.

## 2. Hallazgo de regresión (real)
- **Qué pasó:** la primera corrida de Vitest de esta tanda dio **282/283**. Falló `mfa.test.tsx › asistente de inscripcion TOTP`.
- **Por qué:** se ejecutó a la vez que Maven, con la CPU cargada. La prueba buscaba el botón «Activar» sin esperar a que terminaran de cargar los factores.
- **Diagnóstico:**
  - el archivo aislado pasó 20/20 en 5 corridas, 2 de ellas con Maven en paralelo;
  - la causa es una carrera de la prueba, no del producto.
- **Corrección:** `9101f21` cambia `getAllByRole` por `findAllByRole`, la variante que espera.
- **Resultado:** la suite repetida dio **283/283**.

Es una evidencia genuina de que la regresión detecta inestabilidades y de cómo se analizan.

## 3. Limitaciones y pendientes
- **Usabilidad con personas: NO EJECUTADA.** Existe el guion de 10 tareas y el SUS (`docs/despliegue/GUIA_EVALUADORES.md`), pero no hay participantes, tiempos ni respuestas. No se reporta puntaje SUS.
- **Integración con sistemas externos reales: NO EJECUTADA.** Postfix/Rspamd y Wazuh no están instalados. El colector y los normalizadores se probaron solo con cargas **sintéticas**.
- **IA:** `IaPythonRealIT` usa un proceso Python real pero un modelo de **ensayo sintético**. No hay modelo multiclase aprobado. El experimento SpaPhish (F1 macro 0,924) es exploratorio y binario, y **no** forma parte de estas suites.
- **Newman:** solo un subconjunto. La colección completa (256 peticiones) no se ejecutó.
- **MFA:** el E2E TOTP en navegador contra el backend no se ejecutó. MFA se valida por las integraciones `MfaFuncionalIT` (20) y las unitarias `TotpTest`.
- **Staging HTTPS:** no publicado; HSTS, CSP y proxy sin validar por HTTPS.
- **Carga:** mide el portátil con pocos datos, no la capacidad de un servidor.
