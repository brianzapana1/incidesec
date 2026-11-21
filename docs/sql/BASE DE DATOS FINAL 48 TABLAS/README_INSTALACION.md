# Base de datos final de IncideSec (48 tablas): instalación nueva

Fecha: 2026-11-16. Estado: **VERIFICADO en bases desechables** (detalle en §6). No es todavía la línea base académica congelada (§8).

## 1. Contenido de la carpeta

| Archivo | Qué hace | Escribe | Estado |
|---|---|---|---|
| `01_ESQUEMA_COMPLETO.sql` | Crea las 48 tablas, columnas, PK, FK, UNIQUE, CHECK, índices, secuencias implícitas, 11 funciones, 30 triggers y comentarios. Una sola transacción. Al final comprueba el catálogo `48/566/121/150/30/11` y aborta si no coincide | Sí (DDL) | VERIFICADO |
| `02_DATOS_MAESTROS.sql` | Catálogo global de 36 permisos. Repetible (`ON CONFLICT DO NOTHING`). Sin organizaciones, usuarios, roles ni contraseñas | Sí | VERIFICADO |
| `03_BOOTSTRAP_SUPERADMIN.md` | Procedimiento del primer SUPERADMIN, del alta de organizaciones y de la invitación del administrador inicial. No es SQL: la cuenta la crea la aplicación | — | Procedimiento; flujo PROBADO (§6) |
| `05_VERIFICACION_INTEGRIDAD.sql` | Solo lectura: catálogo, restricciones validadas, triggers activos, permisos, aislamiento entre organizaciones y estado del SUPERADMIN | No | PROBADO en `Incidesec_test` |
| `06_ROL_APLICACION.sql` | Rol `incidesec_app` con privilegios mínimos (misma política que `deploy/staging/preparar-bd.sh`, D-DEP-06) y trigger contra `TRUNCATE` de la auditoría | Sí | Revisado; **no ejecutado** (requiere un usuario con `CREATEROLE`) |
| `04_DATOS_DEMO_3_EMPRESAS.sql` | **PENDIENTE** (§7) | — | NO CREADO |

## 2. Origen y fidelidad
- El esquema sale de `pg_dump 18.3 --schema-only --no-owner --no-privileges -n public` sobre `Incidesec_test`, en solo lectura, el 2026-11-16. No se derivó de las entidades JPA.
- Cambios del volcado: se quitaron las líneas `\restrict`/`\unrestrict` (token aleatorio de cada volcado) y `CREATE SCHEMA public` (ya existe en una base nueva). Se agregaron la guarda inicial, `BEGIN`/`COMMIT` y la verificación final.
- Diferencias de catálogo frente a `Incidesec_test` (comparación canónica de `reconstruir-bd.ps1`): 124 líneas (62 pares). Ninguna es de lógica:
  - 60 pares son la forma en que PostgreSQL vuelve a escribir `ARRAY['A'::varchar, …]::text[]` frente a `ARRAY[('A'::varchar)::text, …]` en CHECK e índices parciales. Son equivalentes: normalizados, son iguales.
  - 2 pares son `fn_validar_credencial_saliente` y `fn_proteger_credencial_saliente`. Sus cuerpos en `Incidesec_test` llevan retornos de carro (CR) porque V7 se aplicó desde un archivo de Windows. Sin el CR, el MD5 coincide (comprobado: `f9a7b2fc…` y `e52db22c…`).
- Requisitos: PostgreSQL 18 (generado y probado en 18.3). Solo usa `plpgsql`, ya incluida, y `gen_random_uuid()`, nativo desde PostgreSQL 13. Las sentencias `SET` del volcado (`transaction_timeout`, etc.) existen desde PostgreSQL 17. En versiones anteriores, NO PROBADO.

## 3. Orden de instalación (base NUEVA)
```powershell
$psql = 'D:\Program Files\bin\psql.exe'        # en este equipo psql no está en el PATH
$dir  = 'docs\sql\BASE DE DATOS FINAL 48 TABLAS'
& $psql -h localhost -U <propietario> -d postgres -X -v ON_ERROR_STOP=1 -c "CREATE DATABASE <base_nueva>"
& $psql -h localhost -U <propietario> -d <base_nueva> -X -v ON_ERROR_STOP=1 -f "$dir\01_ESQUEMA_COMPLETO.sql"
& $psql -h localhost -U <propietario> -d <base_nueva> -X -v ON_ERROR_STOP=1 -f "$dir\02_DATOS_MAESTROS.sql"
("\set app_pwd '<generada>'", "\i '$($dir.Replace('\','/'))/06_ROL_APLICACION.sql'") | & $psql -h localhost -U <superusuario> -d <base_nueva> -X -v ON_ERROR_STOP=1   # contrasena por stdin
& $psql -h localhost -U <propietario> -d <base_nueva> -X -f "$dir\05_VERIFICACION_INTEGRIDAD.sql"
```
- Las guardas abortan si la base se llama `Incidesec_test` o `incidesec_dev`, o si `public` ya tiene tablas.
- Con 06 aplicado hay 31 triggers (trigger contra `TRUNCATE`): la fila 01 de 05 espera 31 si ese trigger existe y 30 si no.
- `06` le quita al rol `incidesec_app` cualquier atributo privilegiado (`NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS`): el rol es global al servidor. Comprobado el 2026-11-16: no existía en el PostgreSQL local.
- Límite conocido: `reconstruir-bd.ps1` imprime las diferencias de catálogo pero no falla por ellas (no hay lista de diferencias permitidas). La clasificación de §2 se hizo a mano en esta sesión.
- Para la demo en este PC, `deploy\demo-windows\preparar-bd.ps1` hace todo esto con `incidesec_staging` y guarda la contraseña de `incidesec_app` cifrada (DPAPI).
- En Docker, `deploy/staging/preparar-bd.sh` usa 01 y 02 (actualizado el 2026-11-16; **no ensayado en un servidor**).

## 4. Variables de la aplicación
`INCIDESEC_DB_URL`, `INCIDESEC_DB_USER` (`incidesec_app`), `INCIDESEC_DB_PASSWORD`. Con `ddl-auto=validate`, Hibernate solo valida el esquema y nunca lo altera. Flyway sigue APAGADO. El resto (MFA, plataforma, SMTP) está en `deploy/demo-windows/README.md`.

## 5. Errores frecuentes
| Mensaje | Causa | Solución |
|---|---|---|
| `Base Incidesec_test protegida` | Se apuntó a una base existente | Crear una base nueva |
| `El esquema public de … ya tiene tablas` | Segunda ejecución | Base nueva; el script no migra |
| `Catalogo inesperado …` | Versión de PostgreSQL distinta o archivo alterado | Revisar la versión; la transacción no deja nada |
| `unrecognized configuration parameter "transaction_timeout"` | PostgreSQL < 17 | Usar PostgreSQL 18 |
| `permission denied to create role` (06) | El usuario no tiene `CREATEROLE` | Ejecutar 06 con el superusuario |

## 6. Verificación ejecutada (2026-11-16)
| Prueba | Resultado |
|---|---|
| `backend\scripts\reconstruir-bd.ps1 -CarpetaFinal` (base `incidesec_recon_fl8ozdin`, borrada tras verificar su OID) | **RECONSTRUCCIÓN VERIFICADA**: catálogo `48/566/121/150/30/11`, 36 permisos, maestros idempotentes, `PlataformaBdTemporalIT` 6/6 (SUPERADMIN, TOTP, alta de organización, invitación, activación y aislamiento), JAR real: login HTTP 200 con cookie HttpOnly, `/api/auth/me` con 36 permisos, contraseña incorrecta 401, aislamiento entre dos organizaciones, bootstrap repetido sin duplicar |
| Arranque del JAR con perfil `staging`, TOTP autorizado y plataforma, sobre 01+02 (base `incidesec_recon_tnhymr3h`, borrada) | Proceso vivo; `/api/auth/me` 401 y `/api/plataforma/auth/yo` 401; login de plataforma sin `Origin` o con origen ajeno 403; SUPERADMIN `PENDIENTE_MFA` con cambio de contraseña obligatorio; 0 líneas `ERROR`; ningún secreto en el registro |
| `05_VERIFICACION_INTEGRIDAD.sql` sobre `Incidesec_test` (solo lectura) | 10 OK y 2 AVISO (09: 25760 organizaciones sin rol ADMIN; 12: 8748 usuarios sin rol). Los crean las pruebas de integración; en una instalación nueva deben dar 0 |
| `DatosMaestrosSqlTest` | 02 coincide con `Permisos.CATALOGO`; 01 y 02 sin cuentas ni hashes |

**NO EJECUTADO:** `06_ROL_APLICACION.sql`, la aplicación conectada como `incidesec_app`, el login TOTP del SUPERADMIN por HTTP con un teléfono, PostgreSQL distinto de 18.3, Neon.

## 7. Datos de demostración (04): PENDIENTE
No se creó `04_DATOS_DEMO_3_EMPRESAS.sql`. Motivo: un administrador por organización exige una contraseña. Un INSERT necesitaría un hash fijo en el repositorio, y eso está prohibido. Diseño acordado para el próximo hito:
1. Las tres organizaciones (Mayecy Laboratorio, AndesCloud S.R.L. y Altiplano Servicios S.R.L.) se crean desde `/plataforma` con el SUPERADMIN. Así se prueba el flujo real de invitación. Las dos ficticias usan dominios reservados `.invalid`, nunca un dominio público ajeno.
2. `04` solo agregará, por dominio de organización ya existente, categorías, activos, incidentes `[DEMO]`, fuentes `SIMULADA` y señales de ejemplo, sin usuarios ni secretos. Abortará en `Incidesec_test` e `incidesec_dev`.
3. La conexión de Wazuh y correo de AndesCloud y Altiplano será **SIMULADA** mientras no exista una topología real.

## 8. Criterios para congelar la línea base académica
1. Aprobación del usuario (§7 de `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`).
2. 01 a 06 ejecutados en una base nueva, con la aplicación conectada como `incidesec_app`.
3. 04 creado y probado.
4. Diccionario de datos regenerado desde este esquema (`docs/academico/esquema_1_0/`).
5. Ninguna diferencia de lógica frente a la base de laboratorio.

Hasta entonces, la línea base vigente sigue siendo el Esquema Académico 1.0 más la adenda V8 (D-DB-54).

## 9. Restauración
Un respaldo de una base existente se restaura con `pg_restore` en una base NUEVA, nunca encima de `Incidesec_test` ni de `incidesec_dev` (`backend/sql/README.md`, paso 2). Este esquema no sustituye a un respaldo: no contiene datos.
