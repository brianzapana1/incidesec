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
