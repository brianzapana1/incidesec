# Bloqueo de permisos de F8: causa, orden exacto y SQL acotado (2026-11-26)

Estado: **diagnóstico hecho (solo lectura sobre `Incidesec_test`); SQL PROPUESTO, NO APLICADO.** No se eliminó ningún control, no hay permisos globales, no se tocaron otras organizaciones, no se añadieron tablas ni permisos. F8 no ejecutada; candidata `bf895da` intacta.

## 1. Causa (comprobada en código y en la base)
1. **Activar no necesita la clave INGESTA, pero sí `referenciaSecreto`.** `FuenteValidador.faltantesParaActivar` añade `referenciaSecreto` a lo que falta **para cualquier fuente** (PUSH incluida); `FuenteService.activar` responde `409 FUENTE_INCOMPLETA` con ese motivo. En la base: `smtp_propio_lab` (CORREO, PUSH, INACTIVA) tiene `referencia_secreto` **nula** y **0 credenciales**. La «referencia» es solo un identificador (patrón `[A-Za-z0-9][A-Za-z0-9_./:-]{0,249}`), no un secreto.
2. **Los códigos del panel (`SIN_MX`, `SIN_CREDENCIAL_VIGENTE`, `FUENTE_INACTIVA`, `SIN_EVENTOS`) vienen de `VerificacionGatewayService` y son solo de lectura.** No bloquean la activación ni la ingesta. **`SIN_MX` no bloquea F8:** `dominio`/`gatewayHost` solo se usan para comprobar el MX público. `SIN_CREDENCIAL_VIGENTE` desaparece al generar la clave INGESTA; `FUENTE_INACTIVA`, al activar; `SIN_EVENTOS`, tras el primer evento.
3. **Una clave solo autentica si la fuente está ACTIVA** (consulta de autenticación: credencial activa, no vencida, `f.activa`, no borrada). Crear la clave sí se puede con la fuente inactiva.
4. **Cada clave exige el permiso de lo que confirma** (`CredencialFuenteService.exigirPermisoDeAmbito`): INGESTA → solo `FUENTES_GESTIONAR`; **POLITICAS → `CORREO_POLITICAS_PUBLICAR`**; **ORDENES → `CORREO_LIBERAR_APROBAR`** (no `CORREO_LIBERAR_DIRECTO`).
5. **Permisos reales del ADMIN de `lab-brian-a.example`: 31 de 37.** Faltan exactamente 6: `CORREO_LIBERAR_APROBAR`, `CORREO_LIBERAR_DIRECTO`, `CORREO_LIBERAR_SOLICITAR`, `CORREO_POLITICAS_GESTIONAR`, `CORREO_POLITICAS_PUBLICAR`, `CORREO_RETENER` (el ADMIN se creó antes de V8/V9). Los usuarios del laboratorio tienen los roles `ADMIN` y `AN` (ambos con 31).
6. **Por qué no se pueden conceder desde React:** `RolAdminService` impone (a) **techo de privilegios** (un operador solo da a un rol permisos que él mismo posee) y (b) el rol **ADMIN es inmutable por la API**. Como nadie en la organización tiene esos 6, ninguna pantalla puede darlos; es el mismo caso de D-GW-17. Quitar esos controles **no** se propone.
7. **D-GW-17 y scripts:** `conceder_liberar_directo_admin.sql` (solo DIRECTO, a una organización) y `conceder_permisos_integraciones_lab.sql` (9 permisos de integraciones) fijan el patrón: una transacción, verificaciones previas, idempotente, auditoría con actor nulo. El bootstrap sí da **todo el catálogo** al ADMIN, pero solo cuando crea la organización.

## 2. Qué permisos hacen falta para F8 y cuáles NO se conceden
| Permiso | ¿Se concede? | Para qué |
|---|---|---|
| `CORREO_POLITICAS_PUBLICAR` | sí | generar la clave POLITICAS; publicar la política (p. ej. RETENER) |
| `CORREO_LIBERAR_APROBAR` | sí | generar la clave ORDENES; aprobar liberaciones |
| `CORREO_POLITICAS_GESTIONAR` | sí | crear y editar borradores de política |
| `CORREO_LIBERAR_SOLICITAR` | sí | solicitar liberaciones (el ADMIN podrá delegarlo a `AN` desde React: ya lo posee) |
| `CORREO_LIBERAR_DIRECTO` | **no** | liberación sin segunda persona: requiere script aparte y orden expresa (D-GW-17) |
| `CORREO_RETENER` | no (no hace falta en la primera corrida) | retener a mano |

## 3. Orden exacto para el propietario
1. **Referencia y activación** (ya, sin SQL). Integraciones → Fuentes → fila `smtp_propio_lab` → **Modificar** → «Referencia de secreto» = `smtp-propio-lab` (un identificador; no escribir contraseñas ni tokens) → **Guardar cambios**. Comprobar que «Exigir el veredicto…» sigue marcado. Luego **Activar** («Fuente activada.»).
2. **Clave INGESTA:** «Claves del gateway» → **Colector (INGESTA)** → Generar (pide su contraseña actual) → copiar al `read -rs` de Ubuntu (`INCIDESEC_SMTP_CLAVE_INGESTA`). El panel pasa a OK en credencial y fuente activa.
3. **Permisos (requiere su autorización expresa del SQL de §4):** respaldo → ensayo ROLLBACK → aplicar → verificar.
4. **Reautenticación:** cerrar sesión y volver a entrar (contraseña + TOTP) para que la interfaz recargue los permisos (el backend ya los revalida en cada petición, pero la pantalla los lee al iniciar).
5. **Claves POLITICAS y ORDENES:** «Claves del gateway» → **Políticas** → Generar → `INCIDESEC_SMTP_CLAVE_POLITICAS`; **Órdenes** → Generar → `INCIDESEC_SMTP_CLAVE_ORDENES`. Cada una se muestra una sola vez.
6. **Delegación** (opcional, para la liberación «doble» con otra persona): Roles → `AN` → añadir `CORREO_LIBERAR_SOLICITAR` (permitido por el techo, porque el ADMIN ya lo tendrá).
7. Seguir con el túnel y `validar-f8-real.sh`.
**Alternativa sin SQL para esta primera corrida:** la corrida mínima solo necesita INGESTA activa; pero `validar-f8-real.sh` paso 1 exige las tres claves, así que el SQL es necesario para el guion tal como está.

## 4. SQL propuesto (archivos en `backend/sql/propuestas/`)
- `conceder_permisos_correo_f8_admin.sql`: lista **fija** de los 4 permisos; verifica base `Incidesec_test` (nunca otra), 4 permisos en el catálogo, 1 organización y 1 rol ADMIN; instantánea previa (conteos globales y **huella md5 de todas las demás filas de `rol_permisos`**); `INSERT … ON CONFLICT DO NOTHING` solo del ADMIN de **esa** organización; un evento de auditoría por permiso (`CONCESION_PERMISO_CORREO_F8`, actor nulo); comprobaciones posteriores (rol_permisos sube exactamente lo concedido; otros roles y organizaciones idénticos por huella; `CORREO_LIBERAR_DIRECTO` sin cambio; catálogo, roles, usuarios y organizaciones sin cambio; auditoría +N); imprime la tabla **antes y después**; `-v ensayo=1` termina con **ROLLBACK**, `-v ensayo=0` con COMMIT. Idempotente (segunda ejecución: 0 filas, 0 auditoría).
- `conceder_permisos_correo_f8_admin_REVERSION.sql`: retira solo los permisos que **esa concesión** auditó para ese rol (no los dados por otra vía), deja `REVERSION_PERMISO_CORREO_F8` y también admite ensayo. Es **datos**, no estructura.
- **Efecto esperado (hoy):** +4 filas en `rol_permisos` (31 → 35 para el ADMIN de Laboratorio A), 0 filas en `permisos` (37), +4 eventos de auditoría. Los dos usuarios con rol `ADMIN` en esa organización (`admin@…` y `zapanabrian2017@gmail.com`) heredan los 4; ningún usuario `AN` cambia.
- **No probado contra PostgreSQL** (el entorno impidió el respaldo y el ensayo en esta sesión): el primer ROLLBACK es la prueba de sintaxis.

## 5. Comandos (PowerShell, desde `backend\`; los ejecuta el propietario; nada imprime contraseñas)
```powershell
. .\scripts\entorno-pruebas.ps1                      # carga INCIDESEC_TEST_DB_* (solo Incidesec_test)
$u = [uri]($env:INCIDESEC_TEST_DB_URL -replace '^jdbc:','')
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$d = "$env:LOCALAPPDATA\IncideSec\respaldos"; New-Item -ItemType Directory -Force $d | Out-Null
$dump = "$d\Incidesec_test_prePermisosF8_$(Get-Date -Format yyyyMMdd-HHmmss).dump"
& 'D:\Program Files\bin\pg_dump.exe' -h $u.Host -p $u.Port -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -Fc -f $dump
& 'D:\Program Files\bin\pg_restore.exe' --list $dump | Select-Object -First 3      # el respaldo se lee
(Get-Item $dump).Length                                                            # no vacío
# ENSAYO (ROLLBACK):
& 'D:\Program Files\bin\psql.exe' -h $u.Host -p $u.Port -U $env:INCIDESEC_TEST_DB_USER -d Incidesec_test -X -v ON_ERROR_STOP=1 `
  -v base_esperada=Incidesec_test -v dominio=lab-brian-a.example -v ensayo=1 -f .\sql\propuestas\conceder_permisos_correo_f8_admin.sql
# Solo con autorización expresa: el mismo comando con -v ensayo=0 (COMMIT). Reversión: el archivo _REVERSION.sql con los mismos parámetros.
```
Esperado en el ensayo: «ANTES» con 4 `lo_tiene = f`; «DESPUÉS» con 4 `t` y `CORREO_LIBERAR_DIRECTO` y `CORREO_RETENER` en `f`; `concedidos_ahora = 4`; `permisos_del_admin = 35`; «ENSAYO: ROLLBACK». Tras el COMMIT, repetir el ensayo debe dar `concedidos_ahora = 0`.

## 6. Hallazgo para decidir (no se cambió nada)
`PlataformaService.crearOrganizacion` crea el ADMIN de **cada organización nueva** con **todo `Permisos.CATALOGO`** (37), incluido `CORREO_LIBERAR_DIRECTO`. Es coherente con «el ADMIN puede todo lo de su organización» pero tensiona D-GW-17 (el permiso DIRECTO se concedía por script y orden expresa). Ver `docs/arquitectura/DISENO_ALTA_ORGANIZACIONES_Y_CAPACIDADES.md`.
