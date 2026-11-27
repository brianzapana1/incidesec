# Punto de control 2026-11-26: preparación F8 real, V3, canal privado, Wazuh y hallazgos

Base `8ae2498`. Solo lo comprobado en esta sesión; lo demás figura como pendiente. No sustituye a `ESTADO_ACTUAL.md` §0.S29.

## 1. Estado comprobado en Windows (lectura)
| Componente | Resultado (2026-11-26) |
|---|---|
| Git | `main` = `origin/main` = `8ae2498`. 10 archivos borrados en el árbol (sin stage) restaurados con `git restore --source=HEAD --worktree` autorizado; los blobs coinciden con HEAD (`git diff` vacío; `M` residual = CRLF). |
| PostgreSQL | `:5432` escuchando (servicio `postgresql-x64-18`). |
| Backend `:8080` | **No está arrancado.** |
| FastAPI `:8090` | **No está arrancado.** Artefactos presentes en `%LOCALAPPDATA%\IncideSec\datos-ia\experimentos\`: `spaphish`, `meajor`, `correo_cascada_v1`, `sellos`. Hashes y carga real: pendientes de comprobar al arrancar. |
| Ollama `:11434` | Responde; modelo `qwen2.5:7b-instruct` (4 683 087 332 bytes). |
| `Incidesec_test` (solo lectura) | 49 tablas, 596 columnas, 37 permisos, `evaluaciones_correo` existe (34 filas). V10 **no** se volvió a aplicar. |
| Windows SSH | Cliente `ssh.exe` sí; `sshd` no existe; `ssh-agent` deshabilitado. |
| Tailscale (este PC) | **offline** (`tailscale status`: `brianpc … offline`); sin ruta a `100.90.235.64` (9200 y 55000 sin respuesta TCP). |
| Agente Wazuh (este PC) | Servicio `WazuhSvc` en ejecución, versión 4.14.10 (`VERSION.json`). `ossec.conf` y el estado del manager: **no leídos** (acceso denegado sin elevación). Defender (`WinDefend`) en ejecución. |
| LAN | PC `192.168.18.11`; `192.168.18.6:22` acepta TCP (presente en `known_hosts`; **no verificado** que sea la laptop Ubuntu). |

## 2. V3 (longitud mínima 15): revisión literal
- Archivo de Flyway (no ejecutado): `backend/src/main/resources/db/migration/V3__politicas_longitud_minima_15.sql` (UPDATE <15→15; CHECK 15..128; DEFAULT longitud 15; DEFAULT rotación 30).
- Catálogo real hoy: CHECK `12..128`; DEFAULT longitud 12; DEFAULT rotación 90 (`DIAS`, `rotacion_habilitada=false`).
- Datos hoy en `Incidesec_test`: `politicas_autenticacion` = 2481 filas; **1963 con longitud < 15** (12: 1959, 14: 4); 15: 281, 16: 77, 20: 79, 30: 81. (La cifra 819 del prompt es histórica; la base creció por las pruebas.)
- Código: `PoliticaAutenticacion.getLongitudMinima()` ya devuelve `max(15, valor)`; el DTO exige `@Min(15)`; la entidad por defecto usa 15. Efecto de V3 sobre el comportamiento de la aplicación: ninguno; solo alinea BD con la regla.
- Pruebas que insertan sin longitud toman el DEFAULT: con V3 pasarían de 12 a 15. `FlywayMigracionesIT:123` inserta explícitamente 12 (revisar antes de adoptar Flyway).
- **Propuesta** (sin la línea de rotación, que se decide aparte): `backend/sql/propuestas/V3__politicas_longitud_minima_15.sql` y `..._ROLLBACK.sql` (solo estructura; los datos elevados solo vuelven desde el respaldo).
- **Decisión pendiente del estudiante:** DEFAULT de rotación 90 (actual) o 30.
- **Respaldo y ensayo ROLLBACK: NO EJECUTADOS.** El clasificador de permisos denegó la orden; no se eludió. Comandos para ejecutar tú (PowerShell, desde `backend\`):
```powershell
. .\scripts\entorno-pruebas.ps1; $ErrorActionPreference='Continue'
$d="$env:LOCALAPPDATA\IncideSec\respaldos"; $dump="$d\Incidesec_test_preV3_$(Get-Date -Format yyyyMMdd-HHmmss).dump"
$u=[uri]($env:INCIDESEC_TEST_DB_URL -replace '^jdbc:',''); $env:PGPASSWORD=$env:INCIDESEC_TEST_DB_PASSWORD
& 'D:\Program Files\bin\pg_dump.exe' -h $u.Host -p $u.Port -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -Fc -f $dump
.\scripts\aplicar-sql.ps1 -Archivo propuestas\V3__politicas_longitud_minima_15.sql -Respaldo $dump   # ENSAYO: transacción + ROLLBACK
```
  Solo con tu autorización expresa sobre ese SQL y sus efectos (1963 filas a 15, CHECK 15..128): `-Aplicar`. No se toca Flyway ni `flyway_schema_history`.

## 3. F8 real: arranque en Windows (una sola ventana PowerShell, secretos sin imprimir)
```powershell
cd <repo>\ia
$py="$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe"; $e="$env:LOCALAPPDATA\IncideSec\datos-ia\experimentos"
$env:INCIDESEC_IA_TOKEN=([guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N'))   # no imprimir
$env:INCIDESEC_IA_MODELO_PHISHING_DIR="$e\spaphish\corrida_1\modelo"
$env:INCIDESEC_IA_MODELO_SPAM_DIR="$e\meajor\corrida_1\modelo"
$env:INCIDESEC_IA_UMBRALES_CORREO="$e\correo_cascada_v1\umbrales_correo.json"
Start-Process $py -ArgumentList '-m','uvicorn','servicio.app:app','--host','127.0.0.1','--port','8090' -WindowStyle Minimized
Start-Sleep 8; Invoke-RestMethod http://127.0.0.1:8090/v1/estado -Headers @{'X-Incidesec-Ia-Token'=$env:INCIDESEC_IA_TOKEN}
# backend en la MISMA ventana (hereda el token); solo laboratorio:
$env:INCIDESEC_IA_HABILITADA='true'
$env:INCIDESEC_CORREO_EVALUACION_HABILITADA='true'
$env:INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO='true'   # modelos BORRADOR: solo lab/test, nunca producción
cd ..\backend; .\scripts\iniciar.cmd lab
```
Comprobar: `iniciar` anuncia DISPONIBLE (HTTP 401 de IncideSec); `GET /api/...` de salud de IA; el log del backend sin errores de carga de modelo. `iniciar.ps1` no define las variables de IA/correo-evaluación: si el hijo no las hereda, el flag queda `false` (verificar en el log). `INCIDESEC_IA_PERMITIR_NO_VALIDADO` es del clasificador de incidentes, no de correo; no se activa aquí.
Después, en React (organización de laboratorio): Fuentes → fuente CORREO con `evaluacionObligatoria=true` y las **tres** claves (INGESTA, POLITICAS, ORDENES) según doc 23; política RETENER publicada para el caso de §6 regla 9; responsable activo designado. No pegar claves en el chat ni en Git.

## 4. Canal privado Ubuntu ← Windows (túnel inverso con el SSH existente)
Viable en LAN (`192.168.18.6:22` abierto). Desde **Windows** (PowerShell, el `ssh.exe` ya instalado; pide contraseña o usa tu clave; el `<usuario>` es el de la laptop Ubuntu):
```powershell
ssh -N -o ExitOnForwardFailure=yes -o ServerAliveInterval=30 -R 127.0.0.1:18080:127.0.0.1:8080 <usuario>@192.168.18.6
```
Deja esa ventana abierta. En **Ubuntu**: `ss -ltn 'sport = :18080'` (debe ver `127.0.0.1:18080`, nunca `0.0.0.0`) y `curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:18080/api/auth/me` → esperado `401` (con backend arriba; `000` = sin canal). El backend sigue solo en loopback; no se abre firewall ni puerto público. Si `192.168.18.6` no es la laptop o la IP cambió: alternativa Cloudflare Access (doc 23 §3 B), a verificar.

## 5. F8 real: ejecución (Ubuntu, después de §3 y §4)
```bash
cd <clon-incidesec> && git status --short && git fetch origin
git switch --detach 8ae2498        # o el HEAD final que publique esta sesión (ver commit posterior)
read -rs INCIDESEC_SMTP_CLAVE_INGESTA   && export INCIDESEC_SMTP_CLAVE_INGESTA
read -rs INCIDESEC_SMTP_CLAVE_POLITICAS && export INCIDESEC_SMTP_CLAVE_POLITICAS
read -rs INCIDESEC_SMTP_CLAVE_ORDENES   && export INCIDESEC_SMTP_CLAVE_ORDENES
export INCIDESEC_F8_URL=http://127.0.0.1:18080/api/ingesta/correo
bash smtp/scripts/validar-f8-real.sh; echo "salida=$?"
```
Salida: `~/incidesec-lab/evidencias/f8/<fecha>-<commit>/` (`resumen.txt`, `ids.tsv`). Copiar `ids.tsv` a Windows y, desde `backend\`: `. .\scripts\entorno-pruebas.ps1; .\scripts\verificar-f8.ps1 -Ids <ruta\ids.tsv>` (solo lectura; exige `Incidesec_test`). Para incluir el arreglo H-F8-02, usar el commit que publique esta sesión en lugar de `8ae2498`. Esto **no** es F9 ni producción.

## 6. Wazuh real: bloqueos y siguiente paso
- Bloqueo 1: Tailscale está offline en este PC. Acción tuya: conectar Tailscale (icono de bandeja) y confirmar `& 'C:\Program Files\Tailscale\tailscale.exe' status` y `Test-NetConnection 100.90.235.64 -Port 9200` / `55000`. No sé si la VM está encendida (costo): no se enciende sin tu orden.
- Bloqueo 2: leer `ossec.conf`/`ossec.log` del agente exige PowerShell elevado: `Get-Content 'C:\Program Files (x86)\ossec-agent\ossec.log' -Tail 30`.
- Siguiente (sin instalar nada nuevo): seguir `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md` (identidad TLS/SAN, `INCIDESEC_SALIENTES_CONFIABLES`, credenciales V7/DPAPI de mínimo privilegio, fuente PULL, agentes 001/002 sin reasignarlos arbitrariamente). Revisión SSRF/TLS/DLS y H-08 (sospechas) en código: **no iniciada**.

## 7. Matriz de pendientes (priorizados; solo lo recuperado)
| ID | Fuente | Impacto | Estado | Evidencia / acción |
|---|---|---|---|---|
| H-F8-01 | `ARCHIVOS/16_EVALUACION_F8_Y_PERFIL_F9.md` §6 | MEDIA: `PENDIENTE_EVALUACION` sin caducidad/alarma; backend caído llena la cola (452) | PENDIENTE | Solución propuesta, no implementada (cambia semántica): alerta por antigüedad (registro `SEVERE` + conteo en `verificar`), y reevaluación autorizada = nuevo permiso/orden → decisión del estudiante. Contrato doc 22: 6 intentos y luego INCIERTA. |
| H-F8-02 | ídem | BAJA, pero puede bloquear pruebas (20 ids sin entrada acaparan la ventana) | **CORREGIDO** (`Integracion.evaluacion`: el tope cuenta envíos) | `mvn -f smtp/pom.xml clean verify`: 189 correctas, 0 fallos, 1 omitida. Sin prueba específica nueva. |
| H-F8-03 | ídem | F9 | DESCARTADO por el estudiante (RFC 3207 §4: MX público no exige STARTTLS) | `exigirPerfilPublico` exige almacén TLS (capacidad), no obligatoriedad; laboratorio la mantiene obligatoria. |
| H-F8-04 / 05 | ídem | BAJA | PENDIENTE | Reintento cada vuelta / veredicto que corta el canal; registrar solución y prueba. |
| H-F8-06 | ídem | BAJA/INF | PENDIENTE (a: POR_VERIFICAR) | `Configuracion.literal`. |
| H-F8-07 | ídem | INF (defensa en profundidad) | PENDIENTE | SMTP no reconcilia ENTREGAR+LEGITIMO con acción RETENER; la regla vive en el backend; cubrir con prueba real de F8 (política RETENER). |
| H-F8-08 / 09 | ídem | INF | PENDIENTE | `adjuntos[].sha256` no enviado; el texto (≤20 000) sale hacia el backend por diseño. |
| H-F8-10 / 11 | ídem | guion | CORREGIDOS (reportado; no reverificado aquí) | commit `8ae2498`. |
| NUEVO-10…15, H-F3-*, H-F4-05/06/08/09/10, H-DOC-F5F7-09/11/13, H-INT-*, H-PLA-*, H-EVI-01…19, H-01…H-14, P-BD, Q/R/P/V | `PLAN_TRABAJO_PENDIENTE.md`, docs 17/ARCHIVOS | varios | **NO REVISADOS EN ESTA SESIÓN** | Detalle por recuperar con búsqueda focalizada; ninguno se da por cerrado ni descartado. |

## 8. No ejecutado / pendiente en esta sesión
Ubuntu (F5–F7 sobre `2709d22`: lo ejecuta el estudiante); F8 real; backup + ensayo V3; revisión IA 1 / Nexo con subagente (no lanzado para ahorrar cuota); Wazuh real; actualización de `ESTADO_ACTUAL`/`DECISIONES`/`PLAN` (contradicciones listadas en el prompt: siguen vigentes); Postman sin cambios (no se tocaron endpoints).

## 9. Actualización (misma fecha, tarde): arranque con script y túnel
- **Sustituye al bloque de §3:** desde `backend\`, en una consola propia (queda en primer plano; Ctrl+C detiene backend y su FastAPI):
  `.\scripts\f8-arrancar-real.ps1` (`-SoloVerificar` solo comprueba). Probado el 2026-11-26: ver ESTADO_ACTUAL §0.S30. Si ya hay un backend en `:8080` el script se niega a arrancar.
- **Túnel (§4):** el SSH no interactivo a `brianzapana@192.168.18.6` fue rechazado (`Permission denied (publickey,password)`), es decir, pide contraseña: ejecuta tú en PowerShell de Windows
  `ssh -N -o ExitOnForwardFailure=yes -o ServerAliveInterval=30 -R 127.0.0.1:18080:127.0.0.1:8080 brianzapana@192.168.18.6`
  y deja la ventana abierta. Una clave SSH sin contraseña evitaría escribirla cada vez, pero es un cambio de acceso: no se hace sin tu orden.
- **V3:** DEFAULT de rotación 90 conservado (D-DB-57). Semántica verificada en código: `rotacion_intervalo_unidad='DIAS'`, `rotacion_habilitada=false` por defecto, el servicio acepta 7..1095 días y exige confirmación bajo 30.

## 10. F8 real: pasos en pantalla y criterios por escenario (2026-11-26, tarde)
**Hallazgo corregido:** el formulario React de la fuente CORREO NO tenía `evaluacionObligatoria` ni `incidentesAutomaticos` (el doc 23 §2.5 los daba por editables). Se añadieron en `frontend/src/features/fuentes/types.ts` (+ textos es/en); `tsc`, `eslint` y las pruebas de `features/fuentes` (31/31, una nueva) en verde.

**Frontend local** (otra consola): `cd frontend; pnpm dev` → `http://localhost:5173` (proxy `/api` → `localhost:8080`). El backend ya arrancado no necesita reinicio para esto; **sí** para ver la línea nueva `Evaluacion de correo HABILITADA (programador activo…)` (prueba de que el programador existe): reiniciar con `f8-arrancar-real.ps1` cuando convenga.

**Pantallas** (usuario ADMIN de laboratorio con `FUENTES_GESTIONAR`, `CORREO_POLITICAS_PUBLICAR` y el permiso de aprobar liberaciones; inicia sesión con contraseña + TOTP):
1. **Integraciones → Fuentes** (`/integraciones/fuentes`) → **Nueva fuente**: Tipo `CORREO` (modo PUSH, único); Clave `smtp-propio`; Nombre `SMTP propio`; Gateway `smtp-ubuntu`; marcar **«Exigir el veredicto de las dos IA antes de entregar o liberar»**; **Crear fuente** (mensaje «Fuente creada (inactiva).»); luego **Activar**. Para el incidente automático (opcional): marcar «Crear incidente automático…» y rellenar el UUID del responsable activo y los UUID de categorías (dónde ver esos UUID en la interfaz: NO verificado; alternativa: Postman → listar usuarios y categorías).
2. En esa fila, acción **«Claves del gateway»** → diálogo con tres filas: *Colector* = INGESTA, *Políticas* = POLITICAS, *Órdenes* = ORDENES → **Generar** en cada una (pide su contraseña actual; vigencia a elegir; la clave se muestra UNA vez). Cópiela directo al `read -rs` de Ubuntu. **Ojo:** la pantalla nombra `INCIDESEC_CLAVE_COLECTOR/POLITICAS/ORDENES`; el guion F8 espera `INCIDESEC_SMTP_CLAVE_INGESTA/POLITICAS/ORDENES` (Colector→INGESTA).
3. **Correo → Políticas** (`/correo/politicas`) → **Crear política**: asistente (Atrás/Siguiente) con acción **RETENER** y condición de remitente `ana@bueno.test`; **Guardar y publicar** → **Confirmar y publicar**. Queda APLICADA solo cuando el SMTP la descarga (clave POLITICAS) y la confirma.
4. **Correo → Retenidos** (`/correo/retenidos`) para solicitar/aprobar liberaciones; **Señales** para ver cada correo evaluado.

**Riesgo de orden (no resuelto):** `validar-f8-real.sh` arranca un SMTP con cola nueva y envía los 6 mensajes en cuanto escucha; la política remota (RETENER) puede no estar cargada todavía. Por eso la prueba RETENER va como **escenario manual** con un SMTP de larga duración (doc 23 §5), no como criterio del guion.

**Criterios por escenario** (lo que decide la IA real se registra; no se fija a una etiqueta):
| Escenario | Cómo | Pasa si |
|---|---|---|
| Guion completo | `validar-f8-real.sh` | salida 0 **y** `6-veredictos-reales: OK` (≥1 veredicto y ≥1 copia entregada). Todo pendiente/INCIERTA → **FALLO** (nuevo; antes aprobaba). |
| RETENER respetado | política RETENER publicada + mensaje que ambas IA ven LEGITIMO | estado `RETENIDO` (backend: `RETENER_LIBERABLE`/motivo `POLITICA_RETENER`; SMTP lo refuerza: ENTREGAR sobre RETENER → RETENIDO, prueba `F8-EVA-07`). Ninguna copia en el buzón. |
| Bloqueado no liberable | `POST /api/correo/senales/{senalId}/liberar` con `{"motivo": "..."}` sobre una señal BLOQUEADA, y orden LIBERAR por la cola | HTTP 409 `NO_LIBERABLE`; en SMTP `NO_LIBERABLE`; sin copia. |
| Sin veredicto no se entrega | detener FastAPI u Ollama y enviar un mensaje | queda `PENDIENTE_EVALUACION`; tras 60 min, registro `SEVERE` «sin veredicto desde hace más de 60 min» (`F8-EVA-08`); nada en el buzón. |
| Backend caído / túnel cortado | cortar el `ssh -R` | el SMTP acepta y espera; al volver, envía; sin rebote ni entrega. |
| Dos organizaciones | clave de la org. B contra la fuente de A | 404/403. |

## 11. H-F8-01/04–09: estado tras esta sesión
- **H-F8-01** parcial: alerta a 60 min implementada (`Integracion.evaluacion`, `Evaluaciones.sinVeredictoDesde`, prueba `F8-EVA-08`; solo registro, no cambia estado). 452 por capacidad ya existe en F2 (`maxMensajesCola` → `SinEspacio` → `452 4.3.1`): se conserva, sin duplicar. **Reevaluación autorizada: pendiente** (ver impacto en D-CORREO-IA-03).
- **H-F8-02** corregido con prueba específica `F8-EVA-06`. **H-F8-05** corregido (`Integracion.veredictos`: un veredicto no aplicable ya no frena a los demás; sin prueba específica: requiere inyectar `IOException`). **H-F8-07** corregido (`Evaluaciones.resolver`; `F8-EVA-07`). **H-F8-04, 06, 08, 09** siguen registrados.
- SMTP `mvn clean verify`: **192 correctas, 0 fallos, 1 omitida** (antes 189 + 3 nuevas).

## 12. Windows preparado para la candidata `bf895da` (2026-11-26, noche)
**Hecho (Windows):** se detuvo el backend anterior (PID `37244`, JAR `backend-2cafe1b8ae96c063.jar`, perfil `test`, 8080) por PID exacto tras comprobar su línea de órdenes; su FastAPI (`python … uvicorn servicio.app:app … --port 8090`) terminó con el script que lo lanzó. Se arrancó la versión nueva con `f8-arrancar-real.ps1` (el JAR obsoleto se reconstruyó solo: `backend-d9da13ef726a9a10.jar`). Comprobado en el registro (`%TEMP%\incidesec-lab-servidor.out.log`): `Evaluacion de correo HABILITADA (programador activo; modelos no validados permitidos=true; espera de senal 30 s, maximo 60 min; arrendamiento 600 s)` y `Started BackendApplication`. FastAPI: `/v1/clasificar-correo` responde (`correo-cascada-v1`, dos modelos `BORRADOR`); Ollama con `qwen2.5:7b-instruct`. Instancias actuales (cambian en cada arranque): backend `29740` (lanzador `21464`), FastAPI `41920` (lanzador `11384`); 8080 y 8090 en escucha.

**Detener solo esas instancias** (no toca PostgreSQL, Ollama ni otros java/python): `cd backend; .\scripts\f8-detener-real.ps1 -Simular` (muestra los PID) y luego `.\scripts\f8-detener-real.ps1`. El script busca quién ESCUCHA en 8080/8090 y solo detiene si la línea de órdenes coincide (`backend-<hash>.jar … --spring.profiles.active=test` y `uvicorn servicio.app:app … --port 8090`). Si el backend corre en una consola propia, basta Ctrl+C (el `finally` de `f8-arrancar-real.ps1` detiene su FastAPI). **Arrancar:** `.\scripts\f8-arrancar-real.ps1` (se niega si 8080/8090 están ocupados).

**Frontend local:** `cd frontend; pnpm dev` → `http://localhost:5173` (puerto estricto, proxy `/api` → backend). `node_modules` presentes; 5173 libre.

**Responsable y categorías sin conocer UUID a mano:** no existe pantalla ni API que liste categorías; la lista de usuarios está en `GET /api/admin/usuarios` (cada usuario trae `id`) pero la pantalla Usuarios no muestra el UUID. Solución sin código nuevo: `backend\scripts\f8-uuids.ps1` (nuevo, **solo lectura**, exige `Incidesec_test`):
`cd backend; . .\scripts\entorno-pruebas.ps1; .\scripts\f8-uuids.ps1 -Dominio lab-brian-a.example` → imprime `tipo | uuid | nombre` de usuarios activos y de categorías vigentes de esa organización (sin secretos). Hoy: 4 usuarios activos y **0 categorías** en `lab-brian-a.example`: el incidente automático quedaría omitido con `SIN_CATEGORIA_VALIDA` (registrado, auditado, no es error). Para demostrarlo hace falta decidir cómo crear categorías de laboratorio (plan: F8-CAT). **No** bloquea la evaluación, el veredicto, la retención ni la entrega: déjese `incidentesAutomaticos` sin marcar en la primera pasada.

**Pasos de React** (§10 sigue vigente). Orden recomendado: (1) iniciar sesión (contraseña + TOTP físico) como `admin@lab-brian-a.example`; (2) Fuentes → Nueva fuente → CORREO → marcar «Exigir el veredicto…» → Crear → Activar; (3) «Claves del gateway» → Generar las tres (contraseña actual); (4) Correo → Políticas → política RETENER (solo para el escenario manual); (5) dejar `incidentesAutomaticos` desmarcado hasta resolver F8-CAT.

**Estado de revisión:** HEAD publicado contiene solo scripts y documentación nuevos sobre `bf895da`; el código de `smtp/` y `backend/` de la candidata no cambia. En Ubuntu usar `git switch --detach bf895da`.

## 13. Valores de la fuente CORREO `smtp_propio_lab` para la candidata `bf895da` (2026-11-26, noche)
Comprobado en `FuenteValidador` y `VerificacionGatewayService`: `dominio` y `gatewayHost` (nombres DNS en minúsculas con ≥ 2 etiquetas) **solo** alimentan el panel de verificación de DNS del gateway (lectura de los MX públicos); **no** intervienen en la ingesta, la evaluación, las políticas ni las órdenes. Por tanto son **opcionales** para F8:
- `Gateway`: texto libre (p. ej. `smtp-ubuntu`); `Etiqueta`: texto libre (p. ej. `laboratorio F8`).
- `dominio` = `lab.invalid` y `gatewayHost` = `smtp.lab.invalid` **son válidos** para el validador; el panel de DNS mostrará «no válido» (esos nombres no existen en DNS): es esperado y no afecta a F8. Dejarlos vacíos también es válido (el panel dirá «no configurada»). No tocar DNS.
- Obligatorio para F8: marcar «Exigir el veredicto de las dos IA…» (`evaluacionObligatoria`); **sin** incidentes automáticos y **sin** UUID en la primera corrida.
- «Correo (Postfix/Rspamd)» en el selector de tipo es **una etiqueta histórica** de `sources.types.CORREO` en `es.ts`/`en.ts`; el valor del enum sigue siendo `CORREO`. Cambiarla a «Correo (SMTP)» es solo texto de interfaz, compatible con las fuentes existentes: se hará **después** de la candidata (D-F8-CAND-01).
- Estado comprobado hoy: backend y FastAPI siguen vivos desde el arranque de la candidata; no se reinició nada.
## 14. Dependencias de `validar-f8-real.sh` y `curl` (2026-11-27)
Revisado el guion: usa `git`, `mvn`, `java`, `python3`, `ss` (iproute2), `sha256sum`, `awk`, `sed`, `sort`, `uniq`, `xargs`, `tee`, `column` (solo para mostrar la tabla) y **`curl`, que es imprescindible**: el paso 1 lo usa para `GET /ordenes`, `/ordenes/veredictos` y `/politicas`, y sin él el guion falla en las precondiciones (`1-backend-real-f8`, salida 1) antes de arrancar nada. No hace falta instalar nada: `smtp/scripts/curl_shim.py` (nuevo, solo biblioteca estándar de Python 3; implementa únicamente las opciones que usa el guion, sin seguir redirecciones, con TLS verificado y sin imprimir cabeceras) hace de `curl`. Probado en Windows contra el backend real: `401 CLAVE_API_INVALIDA` con una clave falsa, `000` sin conexión, opción no admitida rechazada. **No altera la candidata** (Ubuntu sigue en `bf895da`; el archivo se toma de `origin/main` sin cambiar de revisión). En Ubuntu:
```bash
cd <clon-incidesec> && git fetch origin
mkdir -p ~/lab-bin && git show origin/main:smtp/scripts/curl_shim.py > ~/lab-bin/curl_shim.py
printf '#!/bin/sh\nexec python3 -I "$HOME/lab-bin/curl_shim.py" "$@"\n' > ~/lab-bin/curl && chmod +x ~/lab-bin/curl
PATH="$HOME/lab-bin:$PATH" curl --version                  # curl-shim 1.0 ...
PATH="$HOME/lab-bin:$PATH" bash smtp/scripts/validar-f8-real.sh; echo "salida=$?"   # las 3 claves ya exportadas con read -rs
```
Los archivos del shim quedan **fuera del repositorio** (`~/lab-bin`), así que `git status --short -- smtp` sigue limpio (el guion lo exige). `INCIDESEC_F8_URL=http://127.0.0.1:18080/api/ingesta/correo` (el patrón del guion también admite este formulario). Si `column` faltara, solo se pierde el formato de la tabla.

- **CORRECCIÓN IMPORTANTE (misma noche):** para **Activar** una fuente (incluida CORREO PUSH) el backend exige además `referenciaSecreto` (`FuenteValidador.faltantesParaActivar`): `smtp_propio_lab` la tiene nula. Modificar la fuente y poner un identificador (p. ej. `smtp-propio-lab`; no es un secreto) antes de Activar. Pasos y permisos: `PROCEDIMIENTO_PERMISOS_CORREO_F8_2026-11-26.md`.

## 15. Permisos del ADMIN de Laboratorio A: completar el catálogo (2026-11-27)
Estado físico (SELECT, solo lectura): los 4 permisos ya están concedidos (ADMIN = 35 de 37); **faltan `CORREO_LIBERAR_DIRECTO` y `CORREO_RETENER`**. Decisión D-F8-PERM-03: el ADMIN debe tener todo el catálogo. Script: `backend/sql/propuestas/completar_permisos_admin_lab.sql` (identidad de base `Incidesec_test`, aborta si el catálogo contuviera permisos de plataforma, instantánea y huella de los demás roles, +2 filas y +2 auditorías esperadas, `-v ensayo=1` = ROLLBACK). Desde `backend\` con las variables ya cargadas (`. .\scripts\entorno-pruebas.ps1`, `$u`, `$env:PGPASSWORD` como en `PROCEDIMIENTO_PERMISOS_CORREO_F8_2026-11-26.md` §5):
```powershell
# ENSAYO (ROLLBACK): esperado «ANTES» con CORREO_LIBERAR_DIRECTO y CORREO_RETENER; concedidos_ahora=2; permisos_del_admin=37; catalogo=37
& 'D:\Program Files\bin\psql.exe' -h $u.Host -p $u.Port -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -X -v ON_ERROR_STOP=1 `
  -v base_esperada=Incidesec_test -v dominio=lab-brian-a.example -v ensayo=1 -f .\sql\propuestas\completar_permisos_admin_lab.sql
# Solo tras un ensayo correcto y con respaldo vigente: el mismo comando con -v ensayo=0 (COMMIT). Después cerrar sesión y volver a entrar.
```
Reversión: se retiran las dos filas (datos) con respaldo; no hay script automático porque la decisión es mantenerlas. No ejecutar en paralelo con F8 (la ingesta no toca `rol_permisos`, pero evita sesiones concurrentes de prueba). **curl_shim.py endurecido** (commit siguiente): `--proto` aplicado de verdad, proxies heredados ignorados, HTTP solo a loopback (otro destino exige HTTPS), TLS verificado, sin redirecciones, URL con usuario rechazada; probado con `HTTP_PROXY`/`ALL_PROXY` apuntando a un puerto muerto (aun así `401`), HTTP remoto rechazado y `--proto =https` con `http://` rechazado. Mismos comandos de extracción de §14 (con `git fetch origin` y `git show origin/main:smtp/scripts/curl_shim.py`).
