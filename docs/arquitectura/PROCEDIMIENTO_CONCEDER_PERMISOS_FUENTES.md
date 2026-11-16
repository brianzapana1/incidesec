# Procedimiento preparado: conceder FUENTES_* y SENALES_* a los ADMIN de laboratorio

Estado: **PREPARADO, NO EJECUTADO** sobre `Incidesec_test`. Fecha de la ampliación: 2026-11-10. El SQL (`backend/sql/propuestas/conceder_permisos_fuentes.sql`, nombre conservado por compatibilidad) concede **6 permisos**: `FUENTES_LEER`, `FUENTES_GESTIONAR`, `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR` y `SENALES_LEER_CONTENIDO`, solo a los roles ADMIN de `lab-brian-a.example` y `lab-brian-b.example`. Se probó **solo en bases temporales `incidesec_fw_it_*`** (ya eliminadas; V1-V3 aplicadas con `psql -f`, equivalente a Flyway) y su estado se leyó contra `Incidesec_test` con **SELECT de solo lectura**.

Dependencia: el catálogo final es de **26** permisos. `SENALES_LEER_CONTENIDO` aún no existe en `permisos` de `Incidesec_test` (hoy hay 25) y su descripción en el SQL es provisional: verificar que coincida con `Permisos.java` antes de ejecutar. Si el catálogo definitivo difiere, ajustar el SQL (lista de 6 códigos y cifras 26/6).

## 1. Qué haría el bootstrap existente (lectura de `BootstrapService`, `BootstrapRunner`, `RolRepository`, `iniciar-laboratorio.ps1`)

Con `.\scripts\iniciar.cmd lab -Bootstrap` el script pide 3 contraseñas, arranca el JAR con el bootstrap encendido y por organización ejecuta una transacción: no crea organización ni usuario existentes, inserta los permisos del catálogo que falten y asigna **todos** los permisos del catálogo al ADMIN con `ON CONFLICT DO NOTHING` (sin auditar esa concesión). Además crea una sesión por el login de verificación, puede contar intentos fallidos, reconstruye el JAR y arranca la aplicación completa. Por eso se prepara el SQL acotado, que sí audita y no tiene efectos laterales. (Detalle original conservado en el historial de git de este archivo.)

## 2. Estado real comprobado (SELECT de solo lectura, Incidesec_test, 2026-11-10)

| Dato | Valor |
|---|---|
| Filas en `permisos` | **25**: 20 base + `FUENTES_LEER`, `FUENTES_GESTIONAR`, `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR`. Falta `SENALES_LEER_CONTENIDO` |
| Permisos base (no `FUENTES_*`/`SENALES_*`) | **20** |
| Organizaciones de laboratorio vigentes | `lab-brian-a.example` = `dfd55363-ff54-42da-9040-d47cea8e66a4`; `lab-brian-b.example` = `2831cbcd-f578-4108-ad6b-5fb3680ee2da` |
| ADMIN de A | `dab63133-ded5-4adc-bb89-b9b01b97cdc2`: **20** permisos (20 base, 0 `FUENTES_*`/`SENALES_*`) |
| ADMIN de B | `7e9f660c-7411-4096-b098-cdb988f60c4a`: **20** permisos (20 base, 0 `FUENTES_*`/`SENALES_*`) |
| Totales de referencia (varían por otras pruebas) | `rol_permisos` 71 582; `eventos_auditoria` 34 872; eventos `CONCESION_PERMISOS_FUENTES`: 0 |

## 3. Qué hace el SQL

Una transacción (`BEGIN`..`COMMIT`, `lock_timeout` 10 s, `statement_timeout` 60 s; con `ON_ERROR_STOP` cualquier fallo es rollback total):
1. **Guardas previas**: `current_database()` igual al parámetro obligatorio `base_esperada` (sin él, psql falla antes de escribir) y distinta de `incidesec_dev`; existen las tablas; hay exactamente **20 permisos base** (`codigo !~ '^(FUENTES|SENALES)_'`); por cada dominio, 1 organización vigente, 1 rol ADMIN vigente y 20 permisos base asignados.
2. Instantánea: huella md5 y conteo de `rol_permisos` de cualquier rol distinto de los 2 ADMIN; conteos globales de permisos, auditoría, usuarios, usuario_roles, roles y organizaciones.
3. `INSERT INTO permisos ... ON CONFLICT (codigo) DO NOTHING` de los 6 códigos (hoy inserta 1: `SENALES_LEER_CONTENIDO`).
4. `INSERT INTO rol_permisos` de los 6 permisos solo para esos 2 roles, `ON CONFLICT DO NOTHING` (hoy: **12 filas**, 6 por ADMIN).
5. **Auditoría**: un evento por rol modificado (`CONCESION_PERMISOS_FUENTES`, entidad `rol`, `actor_id` NULL, `agregados` con los códigos realmente insertados) con un único `correlacion_id`. Sin inserciones no se audita.
6. **Posteriores**: cada ADMIN con 26 permisos y 6 `FUENTES_*`/`SENALES_*`; `permisos` = 26; `rol_permisos` creció exactamente lo concedido; huella de los demás roles intacta; auditoría creció solo lo esperado; usuarios, usuario_roles, roles y organizaciones sin cambios.

## 4. Pruebas realizadas (base temporal: V1-V3, 3 organizaciones, 25 permisos de catálogo, ADMIN con 20 base, rol AN con 14, 1 usuario por organización)

| Caso | Resultado |
|---|---|
| Sin `-v base_esperada` | Error de sintaxis antes de escribir |
| `base_esperada=Incidesec_test` sobre la base temporal / `incidesec_dev` | Aborta: "Base efectiva ... distinta de la esperada"; sin cambios |
| Ejecución 1 | `permisos` 25 -> 26, `rol_permisos` 74 -> 86 (+12), auditoría 0 -> 2 con **un** `correlacion_id`, `actor_id` NULL, `agregados` con los 6 códigos; ambos ADMIN en 26; AN (14) y la organización ajena (ADMIN 20) intactos |
| Ejecución 2 | `concedidos_ahora` = 0 en ambos; 26 / 86 / 2: sin cambios ni auditoría nueva |
| ADMIN de B con 19 permisos base | Aborta ("se esperaban 20 permisos base y tiene 19"); nada cambia |

No se probó: ejecución sobre `Incidesec_test`; login real y `GET /api/integraciones/fuentes` / bandeja de señales tras la concesión; ejecución concurrente con la aplicación.

## 5. Respaldo previo (obligatorio) y comandos exactos

Detener antes el backend y las pruebas. Ejemplo (ruta fuera del repositorio y de OneDrive; herramientas en `D:\Program Files\bin`):

```powershell
$PG  = 'D:\Program Files\bin'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD         # no imprimir
$H   = @('-h','localhost','-U',$env:INCIDESEC_TEST_DB_USER)
$SQL = "<repo>\backend\sql\propuestas\conceder_permisos_fuentes.sql"
$dir = "D:\respaldos_incidesec\permisos_fuentes_$(Get-Date -Format 'yyyyMMdd_HHmmss')"; New-Item -ItemType Directory -Force $dir | Out-Null

# 5.0 Respaldo y verificacion del respaldo
& "$PG\pg_dump.exe" @H -d Incidesec_test -Fc -f "$dir\Incidesec_test.dump"
& "$PG\pg_restore.exe" --list "$dir\Incidesec_test.dump" | Select-Object -First 20     # debe listar tablas sin error
(Get-FileHash "$dir\Incidesec_test.dump" -Algorithm SHA256).Hash | Out-File "$dir\SHA256.txt"
# (flujo completo con restauracion de prueba: docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md §4-§5)

# 5.1 Estado previo (guardar)
$consulta = @"
select 'permisos', count(*) from permisos
union all select 'rol_permisos', count(*) from rol_permisos
union all select 'auditoria', count(*) from eventos_auditoria
union all select 'concesiones_previas', count(*) from eventos_auditoria where accion='CONCESION_PERMISOS_FUENTES'
union all select 'admin_'||o.dominio, count(*) from rol_permisos rp join roles r on r.id=rp.rol_id join organizaciones o on o.id=r.organizacion_id where o.dominio in ('lab-brian-a.example','lab-brian-b.example') and upper(r.codigo)='ADMIN' group by o.dominio
"@
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c $consulta -o "$dir\ANTES.txt"; Get-Content "$dir\ANTES.txt"
# esperado: permisos 25; concesiones_previas 0; admin_lab-brian-a.example 20; admin_lab-brian-b.example 20

# 5.2 Ejecucion (una sola transaccion; cualquier error = rollback total)
& "$PG\psql.exe" @H -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f $SQL
```

## 6. Resultado esperado

Tabla final: `lab-brian-a.example | dab63133-... | 26 | 6` y `lab-brian-b.example | 7e9f660c-... | 26 | 6`, y `COMMIT`. Cifras sobre §2: `permisos` 25 -> 26; `rol_permisos` +12; `eventos_auditoria` +2; ADMIN A y B: 20 -> 26. **Éxito:** `COMMIT` y código de salida 0. **Abortar:** cualquier `ERROR`/`EXCEPTION` (ya hace rollback). Segunda ejecución: `concedidos_ahora = 0`, sin cambios.

## 7. Verificación posterior (SELECT)

```powershell
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c $consulta -o "$dir\DESPUES.txt"
Compare-Object (Get-Content "$dir\ANTES.txt") (Get-Content "$dir\DESPUES.txt")      # solo: permisos +1, rol_permisos +12, auditoria +2, concesiones 0->2, admin_* 20->26
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select o.dominio, r.codigo, count(*) from roles r join organizaciones o on o.id=r.organizacion_id join rol_permisos rp on rp.rol_id=r.id join permisos p on p.id=rp.permiso_id where (p.codigo like 'FUENTES\_%' or p.codigo like 'SENALES\_%') and o.dominio like 'lab-brian-%' group by 1,2"
# esperado: SOLO 2 filas (A y B, ADMIN) con 6 cada una; el rol AN no aparece
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select organizacion_id, entidad_id, actor_id is null, despues::text, correlacion_id from eventos_auditoria where accion='CONCESION_PERMISOS_FUENTES'"
# esperado: 2 filas, actor_id nulo (t), mismo correlacion_id
```

Los permisos se leen de la base en cada petición; aun así, iniciar sesión de nuevo con `admin@lab-brian-a.example` y `admin@lab-brian-b.example` y comprobar fuentes y bandeja de señales con Postman (`backend/postman/`).

## 8. Rollback

Preciso (revierte solo lo concedido; `eventos_auditoria` es append-only, la concesión queda como historia y se registra la reversión). Ejecutar solo con autorización aparte:

```sql
BEGIN;
DELETE FROM rol_permisos rp USING roles r, organizaciones o, permisos p
 WHERE rp.rol_id = r.id AND r.organizacion_id = o.id AND p.id = rp.permiso_id
   AND o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND upper(r.codigo) = 'ADMIN'
   AND p.codigo IN ('FUENTES_LEER','FUENTES_GESTIONAR','SENALES_LEER','SENALES_REVISAR','SENALES_ASOCIAR','SENALES_LEER_CONTENIDO');  -- esperado: DELETE 12
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id)
SELECT r.organizacion_id, NULL, 'REVERSION_PERMISOS_FUENTES', 'rol', r.id,
       '{"motivo":"REVERSION_PERMISOS_FUENTES","agregados":[],"retirados":["FUENTES_GESTIONAR","FUENTES_LEER","SENALES_ASOCIAR","SENALES_LEER","SENALES_LEER_CONTENIDO","SENALES_REVISAR"]}'::jsonb, gen_random_uuid()
  FROM roles r JOIN organizaciones o ON o.id = r.organizacion_id
 WHERE o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND upper(r.codigo) = 'ADMIN';   -- esperado: INSERT 2
COMMIT;
```

La fila nueva de `permisos` (`SENALES_LEER_CONTENIDO`) no se borra (catálogo global; inofensiva sin concesiones). Este rollback **no se probó** con el SQL ampliado (el de 4 filas sí se probó en la versión anterior); probarlo en base temporal antes de depender de él. Reversión total: restaurar el respaldo (requiere autorización: recrea la base).

## 9. Lo que el usuario debe autorizar (todo pendiente)

1. Ejecutar `conceder_permisos_fuentes.sql` sobre `Incidesec_test` (1 fila en `permisos`, 12 en `rol_permisos`, 2 en `eventos_auditoria`), con backend y pruebas detenidos.
2. El respaldo previo (§5; escribe un dump fuera del repositorio).
3. Elegir esta vía en lugar del bootstrap.
4. Después: que el agente documentador anote la concesión en `ESTADO_ACTUAL.md` y el informe de pruebas.
