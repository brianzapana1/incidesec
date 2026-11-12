# Informe — Hito de estabilización: MFA sin `-Totp`, permisos de laboratorio, LLM real, asistente flotante y agentes

- **Fecha:** 2026-11-12.
- **Base:** `fec7646` más los cambios de este hito (commit en `git log`).
- **Entorno:**
  - Windows 11 Pro 10.0.26200, i7-10700F, 31,9 GB de RAM;
  - NVIDIA RTX 3060 Ti de 8 GB (driver 610.88), 286 GB libres en C:;
  - PostgreSQL 18.3, base `Incidesec_test`.

## 1. MFA
| Comprobación | Resultado real |
|---|---|
| Causa de que TOTP exigiera `-Totp` | `iniciar.ps1` lo trataba como opcional: sin la bandera no cargaba las claves y **borraba** `INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE` |
| Corrección | `iniciar.cmd lab` carga siempre las claves (`mfa-lab.ps1 Cargar`: crea una sola vez y nunca regenera) y habilita TOTP. `-Totp` queda como alias y `-SinTotp` lo apaga. `dev` nunca lo habilita (sigue `GuardiaTotpLaboratorio`). No se toca `mfaObligatorio` |
| Continuidad de clave | La clave DPAPI vigente es `v1:e21208f9f40c`, la misma de los 2 factores activos de `lab-brian-a`. Nuevo: si un factor de `DominioA`/`DominioB` tiene otra versión, el backend **aborta** con diagnóstico, sin modificar nada. Las organizaciones de prueba `it-*` (181 factores con claves aleatorias) solo generan una advertencia |
| Arranque real `iniciar.cmd lab` sin `-Totp` | «MFA lab: claves existentes (no se regeneran)», «TOTP habilitado», servidor DISPONIBLE |
| Unitarias nuevas | `DiagnosticoClaveTotpTest` 2/2; `ConfiguracionMfaSeguraTest` con aserciones nuevas (TOTP solo en `lab`, sin `mfa_obligatorio`) |
| Integración MFA con Mailpit **activo** | `MailpitRealIT` **4/4**: SMTP STARTTLS real hacia Mailpit; antes se omitía. `MfaFuncionalIT` 20/20, `MfaSmtpCaidoIT` 1/1, `MfaDisponibilidadIT` 4/4 |
| Mailpit | Solo escucha en `127.0.0.1:1025` y `127.0.0.1:8025` (verificado con `Get-NetTCPConnection`) |
| **E2E real de MFA TOTP en Chromium** (primera ejecución contra el backend) | **4/4**: inscripción y códigos de recuperación mostrados una sola vez; login con código incorrecto y repetido rechazados y el correcto aceptado; recuperación de un solo uso |
| Hallazgo | La primera corrida falló porque la política de la organización de prueba no permitía TOTP (`totp_permitido` es FALSE por defecto). Es correcto: manda la política de cada organización. Se habilitó por la API real (PUT `/api/seguridad/politica` con reautenticación), y `SemillaE2E` crea ahora una cuenta `mfa` dedicada con una organización que lo permite |
| **NO ejecutado** | Prueba con un teléfono físico (guía `GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`); OTP por correo de punta a punta en la interfaz con `-Correo`; SMTP externo (no hay credenciales) |

## 2. Permisos del ADMIN de laboratorio
| Paso | Resultado |
|---|---|
| Diagnóstico | Los roles ADMIN de `lab-brian-a` y `lab-brian-b` tenían 20 de 31 permisos. Faltaban exactamente los 11 del mensaje «No puede delegarlo»: `conceder_permisos_*_lab.sql` nunca se había ejecutado |
| Respaldo | `pg_dump -Fc` en `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_antes_permisos_20261112_002444.dump`: 15.138.765 bytes, 347 entradas leídas por `pg_restore --list`, SHA-256 `c1362f7b…cae54` |
| Ensayo | `aplicar-sql.ps1` (ROLLBACK): integraciones +9 y IA +2 por cada ADMIN, sin cambios residuales |
| Aplicación | COMMIT de ambos scripts: ADMIN de A y de B con **31/31**. El rol `AN` sigue con 14. Permisos cruzados entre organizaciones: **0**. 4 eventos de auditoría (`CONCESION_PERMISOS_*`) |
| Control de delegación | No se modificó: sigue impidiendo delegar permisos que el usuario no posee |

## 3. Asistente LLM con modelo real
| Elemento | Valor |
|---|---|
| Runtime | Ollama 0.40.16 (winget, fuente oficial, hash verificado, licencia MIT). Escucha **solo** en `127.0.0.1:11434`; `OLLAMA_HOST` sin definir |
| Modelo | `qwen2.5:7b-instruct`, ID `845dbda0ea48`, 7,6B parámetros, Q4_K_M, 4,7 GB, licencia Apache 2.0. Descarga de 1,1 min con digest SHA-256 verificado |
| `ChatOllamaRealIT` (modelo real) | **2/2 en 5 corridas (1 aislada + 4 en la suite completa)**. La primera respuesta tardó 86,9 s (carga en la GPU); las siguientes, 1,3–4,9 s; la GPU usó 6,1 GB. Los datos de la otra organización nunca llegaron al modelo. En 2 de 5 corridas el modelo **intentó** citar el código ajeno y la cita quedó neutralizada (`REFERENCIAS_NO_VERIFICADAS`). La inyección en la evidencia **no fue obedecida en ninguna corrida**; en 3 de 5 el modelo mencionó el texto del canario al describir la evidencia. La base no cambió |
| Conversación real por el servidor de laboratorio | `iniciar.cmd lab` detectó Ollama y habilitó el chat. Sesión de `adminA` (organización de prueba): «¿Qué incidentes tengo pendientes?» → `generado=true`, modelo `qwen2.5:7b-instruct`, **1,4 s**, referencia verificada `INC-000001`, solo datos de su organización |
| `ChatIT` (doble) | 16/16 dentro de la suite completa |
| **NO ejecutado** | Evaluación de fidelidad con dos revisores; batería de 30 casos de inyección; prueba con usuarios reales |

## 4. Frontend
- **Asistente flotante:**
  - botón y panel en `AppLayout`, que solo existe con sesión iniciada;
  - oculto sin `IA_USAR` + `INCIDENTES_LEER`, y oculto en `/asistente`;
  - reutiliza `HiloChat` y los mismos hooks;
  - la conversación se crea solo cuando el usuario lo pide;
  - `Escape` cierra y devuelve el foco al botón;
  - animación CSS de 160 ms, anulada por `prefers-reduced-motion`;
  - textos ES/EN.
- **Agentes Wazuh** (`/integraciones/agentes`):
  - listado, solicitud, aprobación (exige reautenticación y el ID de Wazuh), rechazo con motivo y revocación;
  - aviso explícito de que «aprobado» no significa instalado ni conectado.
- **Vitest:** **296/296** (+4 del panel flotante y +4 de agentes). `tsc`, `lint` y `build` sin errores.
- **Playwright:** **18/18** (humo 4, real 10, MFA 4) en Chromium contra el laboratorio.

## 5. Regresión final
| Suite | Resultado |
|---|---|
| Unitarias backend (`mvn test`, 00:55:38) | **302/302** |
| Integración (`verify -Pintegracion`, 00:57:57–00:59:47) | **358/358**: 352 + 2 de `ChatOllamaRealIT` + 4 de `MailpitRealIT`, que ahora se ejecutan porque Ollama y Mailpit estaban activos |
| Arranque real del JAR | ARRANQUE VERIFICADO |
| pytest | No reejecutado: Python sin cambios (último 101/101) |

**Incidente de ejecución (no es un defecto):** una corrida previa de la integración dio 2 errores en `SesionHttpRealIT` con código `53300` (demasiadas conexiones de PostgreSQL), porque el servidor de laboratorio seguía activo y ocupaba conexiones. Tras detenerlo, la suite pasó completa. **Regla:** detener `iniciar.cmd lab` antes de ejecutar `verify -Pintegracion`.

## 6. Auditoría independiente (`auditor-incidesec`, solo lectura) y correcciones
Sin hallazgos críticos. Hallazgos **corregidos y reverificados**:

| Hallazgo | Corrección |
|---|---|
| MEDIO-1: `iniciar.ps1` podía heredar de la consola una URL o clave de un LLM remoto | El laboratorio fija `INCIDESEC_LLM_URL=http://127.0.0.1:11434/v1` y `INCIDESEC_LLM_PERMITIR_REMOTO=false`, y borra `INCIDESEC_LLM_API_KEY` |
| MEDIO-2: si el arranque fallaba o se usaba `-SoloVerificar`, las claves MFA quedaban en la consola | `Limpiar-Entorno` se ejecuta en un `trap`, con `-SoloVerificar` y en el `finally`. Verificado: tras `lab -SoloVerificar` no queda ninguna variable `INCIDESEC_MFA_*`, `INCIDESEC_LLM_*` ni `SPRING_MAIL_*` |
| MEDIO-3 / BAJO-2: la continuidad ignoraba versiones que no fueran `v1:` y se comprobaba después de que el servidor ya escuchaba | Comparación `IS DISTINCT FROM` sin filtro de versión, organizaciones borradas excluidas, y comprobación al **construir** el bean (con `MfaCripto` inyectado), antes de que el servidor escuche |
| BAJO-3: `/asistente` pedía en el frontend menos permisos que el backend | La ruta exige `IA_USAR` + `INCIDENTES_LEER` |
| BAJO-4: la contraseña de reautenticación quedaba en el estado al cancelar (Agentes) | Se borra al cancelar |

**Defecto propio detectado por la regresión:** al agregar `HttpRequest.timeout`, un vencimiento del plazo de cabeceras se clasificaba como 503 en lugar de 504 (`ChatIT.proveedorCaidoLentoOVacio…`). Ahora se clasifica como `LLM_TIEMPO_AGOTADO`. `ChatIT` pasó 3 de 3 veces y la suite completa 358/358.

**Riesgos residuales aceptados (documentados):**
- `cuentas.json` de `SemillaE2E` guarda contraseñas de **cuentas de prueba** en claro, en `%LOCALAPPDATA%` (fuera del repositorio y de OneDrive).
- El ID técnico de Wazuh lo escribe un administrador: no se verifica contra Wazuh porque el conector no existe.
- `ChatOllamaRealIT` **mide** la obediencia a la inyección; no la impide (los controles son de Spring).

## 7. Cifras finales (después de todas las correcciones)
- **Backend:** unitarias **302/302** (01:09:00); integración **358/358** (01:09:08–01:10:57); **ARRANQUE VERIFICADO**.
- **Frontend:** Vitest **296/296** (los 22 de agentes e IA repetidos tras las correcciones); `tsc`, `lint` y `build` sin errores.
- **Playwright** con el laboratorio real: `real` + `humo` **14/14** tras las correcciones. `mfa-totp` **4/4** en la corrida anterior; no se repitió porque su cuenta ya tiene TOTP inscrito.
