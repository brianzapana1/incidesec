# Procedimiento preparado: conceder FUENTES_LEER y FUENTES_GESTIONAR a los ADMIN de laboratorio

Estado: **PREPARADO, NO EJECUTADO** sobre `Incidesec_test`. Fecha: 2026-11-09. El SQL (`backend/sql/propuestas/conceder_permisos_fuentes.sql`) se probó **solo en bases temporales `incidesec_fw_it_*`** (ya eliminadas) y sus verificaciones previas se comprobaron contra `Incidesec_test` en una transacción de **solo lectura** (pasaron; el primer intento de escritura falló como se esperaba, sin cambiar nada).

**Pendiente (2026-11-10):** este SQL concede solo `FUENTES_LEER` y `FUENTES_GESTIONAR`. Los permisos `SENALES_LEER`, `SENALES_REVISAR` y `SENALES_ASOCIAR` (hito C5) no están incluidos. Sin esa concesión, la bandeja de señales responde 403 a los ADMIN de bases existentes. Ampliar el SQL es tarea pendiente; no se ha hecho ni ejecutado.

## 1. Qué haría el bootstrap existente (lectura de `BootstrapService`, `BootstrapRunner`, `RolRepository`, `iniciar-laboratorio.ps1`)

Con `.\scripts\iniciar.cmd lab -Bootstrap` (o `iniciar-laboratorio.ps1 -Bootstrap`) el script pide 3 contraseñas, arranca el JAR dos veces con el bootstrap encendido (B y luego A) y por cada organización ejecuta una transacción:

| Paso | Efecto sobre el estado real (organizaciones y usuarios ya existen) |
|---|---|
| 1. Organización | La busca por `dominio`; existe, **no crea ni audita nada** |
| 2. Catálogo de permisos | Inserta solo los faltantes de `Permisos.CATALOGO` (22). Ya existen los 22: **0 inserciones** |
| 3. Rol ADMIN | Lo busca (`buscarPorCodigo(org,'admin')`); existe, no lo crea. **Luego asigna TODOS los permisos del catálogo con `INSERT ... ON CONFLICT DO NOTHING`**: inserta exactamente los 2 `FUENTES_*` que le faltan a cada ADMIN = **4 filas** en `rol_permisos`. **No escribe auditoría de esa concesión** (solo audita cuando crea organización, rol o usuario) |
| 4. Usuario administrador | Existe: **no se modifica** (ni contraseña ni estado). La contraseña se valida contra la política pero no se guarda. Solo reasigna el rol si la organización se quedó sin otros administradores activos: `ON CONFLICT DO NOTHING` sobre una fila que ya existe, o sea sin cambios |

Pero **el script modifica más que esas 4 filas**:
- Tras el bootstrap de A hace `POST /api/auth/login` con la contraseña real del admin A: crea una **sesión** (fila en `sesiones`), y si la contraseña fuese incorrecta cuenta como intento fallido (auditoría `LOGIN_FALLIDO` y bloqueo del limitador). Luego hace `POST /api/admin/usuarios` para `sinpermisos@lab-brian-a.example`: ya existe, responde 409 (sin crear).
- Puede reconstruir el JAR (`Asegurar-Jar`) y arranca la aplicación completa (con tareas programadas, p. ej. limpieza de sesiones vencidas a las 03:30).
- Exige conocer y teclear las 3 contraseñas de laboratorio.
- La concesión queda **sin rastro de auditoría**.

Conclusión: el bootstrap lograría las 2 concesiones, pero con efectos laterales (sesión, intentos de login, arranque de la app) y sin auditoría. Por eso se prepara el SQL acotado, que sí audita.

## 2. Estado real comprobado (SELECT de solo lectura, Incidesec_test, 2026-11-09)

| Dato | Valor |
|---|---|
| `Permisos.CATALOGO` (código) | 22 (20 base + `FUENTES_LEER` + `FUENTES_GESTIONAR`) |
| Filas en `permisos` | **22**, incluidos ambos `FUENTES_*` (`FUENTES_LEER` = `fe83a9ff-...`, `FUENTES_GESTIONAR` = `c089cb13-...`): ya existen |
| Organizaciones de laboratorio | `lab-brian-a.example` = `dfd55363-ff54-42da-9040-d47cea8e66a4` (Laboratorio A); `lab-brian-b.example` = `2831cbcd-f578-4108-ad6b-5fb3680ee2da` (Laboratorio B); 2 vigentes de ~8 800 organizaciones (el resto son de pruebas) |
| ADMIN de A | `dab63133-ded5-4adc-bb89-b9b01b97cdc2`, código `ADMIN`, **20 permisos** |
| ADMIN de B | `7e9f660c-7411-4096-b098-cdb988f60c4a`, código `ADMIN`, **20 permisos** |
| Permisos que les faltan | exactamente `FUENTES_GESTIONAR` y `FUENTES_LEER` en cada uno (4 combinaciones faltantes) |
| Otros roles de laboratorio | A tiene además `AN` (ANALISTA, id `cf414b9f-...`, 14 permisos): **no se toca**. Usuarios: `admin@lab-brian-a.example` (ADMIN), `sinpermisos@lab-brian-a.example` (AN), `zapanabrian2017@gmail.com` (ADMIN y AN), `admin@lab-brian-b.example` (ADMIN): **no se tocan** |
| Totales de referencia (varían: otras pruebas escriben en esa base) | `rol_permisos` ~57 500–59 100; `eventos_auditoria` ~27 700–28 600; sin eventos `CONCESION_PERMISOS_FUENTES` |
| `eventos_auditoria` | `actor_id` y `correlacion_id` admiten NULL; solo CHECK de `accion`/`entidad` no vacías; trigger `trg_proteger_auditoria` impide UPDATE/DELETE (INSERT permitido) |

## 3. Qué hace el SQL (`backend/sql/propuestas/conceder_permisos_fuentes.sql`)

Una transacción (`BEGIN`..`COMMIT`, `lock_timeout` 10 s, `statement_timeout` 60 s; con `ON_ERROR_STOP` cualquier fallo es rollback total):
1. **Guardas previas** (`RAISE EXCEPTION` si no se cumplen): `current_database()` igual al parámetro obligatorio `base_esperada` (sin él, psql falla antes de escribir) y distinta de `incidesec_dev`; existen las tablas; hay exactamente 20 permisos base; por cada dominio: 1 organización vigente, 1 rol ADMIN vigente y 20 permisos base asignados.
2. Instantánea de todo lo que no debe cambiar: huella md5 y conteo de `rol_permisos` de **cualquier rol que no sea esos 2 ADMIN**, y conteos globales de permisos, auditoría, usuarios, usuario_roles, roles y organizaciones.
3. `INSERT INTO permisos ... ON CONFLICT (codigo) DO NOTHING` (hoy: 0 filas).
4. `INSERT INTO rol_permisos` para los 2 permisos y **solo** esos 2 roles ADMIN, `ON CONFLICT DO NOTHING` (hoy: 4 filas).
5. **Auditoría**: un evento por rol realmente modificado (`accion='CONCESION_PERMISOS_FUENTES'`, `entidad='rol'`, `entidad_id`=rol, `actor_id` NULL, `despues={"motivo":..., "agregados":["FUENTES_GESTIONAR","FUENTES_LEER"], "retirados":[]}`) con el **mismo `correlacion_id`** para ambos. Si no se insertó nada no se audita.
6. **Verificaciones posteriores** (abortan con rollback): cada ADMIN tiene 22 permisos y 2 `FUENTES_*`; `permisos`=22; `rol_permisos` creció exactamente en lo concedido; la huella de los demás roles no cambió; la auditoría creció solo en los eventos esperados; usuarios, usuario_roles, roles y organizaciones no cambiaron.

No toca usuarios, contraseñas, sesiones, claves, organizaciones ni otros roles.

## 4. Pruebas realizadas (base temporal clonada del estado emulado: V1-V3, 3 organizaciones, ADMIN con 20 permisos, rol AN con 14, 20 permisos en el catálogo)

| Caso | Resultado |
|---|---|
| Sin `-v base_esperada` | Falla con error de sintaxis antes de escribir |
| `base_esperada=Incidesec_test` ejecutado sobre la base temporal | Aborta: "Base efectiva ... distinta de la esperada" |
| Ejecución 1 | `permisos` 20 -> 22, `rol_permisos` 74 -> 78 (4 filas), auditoría 0 -> 2 eventos con **un solo** `correlacion_id`, `actor_id` NULL; ambos ADMIN en 22 permisos; huella de los otros roles (incluido AN y la otra organización) **idéntica** |
| Ejecución 2 (idempotencia) | `concedidos_ahora` = 0 en ambos, mismas cifras (22 / 78 / 2): sin cambios, sin auditoría nueva |
| Variante con `FUENTES_*` ya presentes en `permisos` (como en la base real) | Inserta solo las 4 filas de `rol_permisos` y los 2 eventos; `permisos` sigue en 22 |
| ADMIN de B con 19 permisos base | Aborta ("se esperaban 20 permisos base y tiene 19"); nada cambia |
| Rol ADMIN duplicado / organización duplicada | La base lo impide por índices únicos (`ux_roles_codigo_vigente`, `ux_organizaciones_dominio_vigente`); la guarda es una defensa adicional |
| Guardas contra `Incidesec_test` real en transacción de solo lectura | Pasaron; falló después en el primer `CREATE TEMP TABLE` por ser solo lectura (esperado); sin cambios |

No se probó: ejecución sobre `Incidesec_test`; el acceso real con el usuario después (login y `GET /api/integraciones/fuentes`); ejecución concurrente con tráfico de la aplicación.

## 5. Respaldo previo (obligatorio) y comandos exactos

Detener antes el backend y las pruebas. Herramientas en `D:\Program Files\bin`. El flujo de respaldo (dump completo y de esquema, `pg_restore --list`, restauración de prueba en base temporal, SHA-256) está **detallado y probado en §4-§5 de `PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md`**; si ese respaldo se hizo hace poco y nadie escribió desde entonces, sirve; si no, repetirlo. Es suficiente un respaldo completo, pero el rollback preciso de §8 no depende de él.

```powershell
$PG  = 'D:\Program Files\bin'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD         # no imprimir
$H   = @('-h','localhost','-U',$env:INCIDESEC_TEST_DB_USER)
$SQL = "<repo>\backend\sql\propuestas\conceder_permisos_fuentes.sql"
$dir = "D:\respaldos_incidesec\permisos_fuentes_$(Get-Date -Format 'yyyyMMdd_HHmmss')"; New-Item -ItemType Directory -Force $dir | Out-Null

# 5.1 Estado previo (guardar)
$consulta = @"
select 'permisos', count(*) from permisos
union all select 'rol_permisos', count(*) from rol_permisos
union all select 'auditoria', count(*) from eventos_auditoria
union all select 'concesiones_previas', count(*) from eventos_auditoria where accion='CONCESION_PERMISOS_FUENTES'
union all select 'admin_'||o.dominio, count(*) from rol_permisos rp join roles r on r.id=rp.rol_id join organizaciones o on o.id=r.organizacion_id where o.dominio in ('lab-brian-a.example','lab-brian-b.example') and upper(r.codigo)='ADMIN' group by o.dominio
"@
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c $consulta -o "$dir\ANTES.txt"; Get-Content "$dir\ANTES.txt"
# esperado: permisos 22; concesiones_previas 0; admin_lab-brian-a.example 20; admin_lab-brian-b.example 20
# (rol_permisos y auditoria: anotar los valores; por la actividad de pruebas varian)

# 5.2 Ejecucion (una sola transaccion; cualquier error = rollback total)
& "$PG\psql.exe" @H -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f $SQL
```

## 6. Resultado esperado

Salida final de la tabla: `lab-brian-a.example | dab63133-... | 22 | 2` y `lab-brian-b.example | 7e9f660c-... | 22 | 2`, y `COMMIT`. Cifras sobre el estado de §2: `permisos` 22 -> 22; `rol_permisos` +4; `eventos_auditoria` +2; ADMIN A y B: 20 -> 22. **Éxito:** `COMMIT` y códigos de salida 0. **Abortar:** cualquier `ERROR`/`EXCEPTION` (ya hace rollback); no reintentar sin revisar el mensaje. Una segunda ejecución debe dar `concedidos_ahora = 0` y ningún cambio.

## 7. Verificación posterior (SELECT)

```powershell
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c $consulta -o "$dir\DESPUES.txt"
Compare-Object (Get-Content "$dir\ANTES.txt") (Get-Content "$dir\DESPUES.txt")      # solo: rol_permisos +4, auditoria +2, concesiones 0->2, admin_* 20->22
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select o.dominio, r.codigo, string_agg(p.codigo, ',' order by p.codigo) filter (where p.codigo like 'FUENTES\_%') from roles r join organizaciones o on o.id=r.organizacion_id join rol_permisos rp on rp.rol_id=r.id join permisos p on p.id=rp.permiso_id where p.codigo like 'FUENTES\_%' and o.dominio like 'lab-brian-%' group by 1,2"
# esperado: SOLO 2 filas (A y B, ADMIN) con FUENTES_GESTIONAR,FUENTES_LEER; ningun otro rol ni organizacion de laboratorio (AN no aparece)
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select organizacion_id, entidad_id, actor_id is null, despues::text, correlacion_id from eventos_auditoria where accion='CONCESION_PERMISOS_FUENTES'"
# esperado: 2 filas, actor_id nulo (t), mismo correlacion_id
```

Efecto en la aplicación: los permisos se leen de la base en cada petición (no hay caché de permisos en el código); aun así, volver a iniciar sesión con `admin@lab-brian-a.example` y `admin@lab-brian-b.example` y comprobar `GET` y `POST` de fuentes con Postman (ver colección en `backend/postman/`).

## 8. Rollback

Preciso (revierte **solo** lo concedido, con las mismas guardas; no hay DELETE sobre `eventos_auditoria`, que es append-only: el evento de concesión permanece como historia, y se registra la reversión con otro evento). Ejecutar solo con autorización aparte:

```sql
BEGIN;
DELETE FROM rol_permisos rp USING roles r, organizaciones o, permisos p
 WHERE rp.rol_id = r.id AND r.organizacion_id = o.id AND p.id = rp.permiso_id
   AND o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND upper(r.codigo) = 'ADMIN'
   AND p.codigo IN ('FUENTES_LEER','FUENTES_GESTIONAR');            -- esperado: DELETE 4
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id)
SELECT r.organizacion_id, NULL, 'REVERSION_PERMISOS_FUENTES', 'rol', r.id,
       '{"motivo":"REVERSION_PERMISOS_FUENTES","agregados":[],"retirados":["FUENTES_GESTIONAR","FUENTES_LEER"]}'::jsonb, gen_random_uuid()
  FROM roles r JOIN organizaciones o ON o.id = r.organizacion_id
 WHERE o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND upper(r.codigo) = 'ADMIN';   -- esperado: INSERT 2
COMMIT;
```

El catálogo `permisos` no se revierte (ya tenía los 22 antes). Reversión total: restaurar el respaldo (con autorización, porque implica recrear la base). Este rollback se probó solo en la base temporal (DELETE 4, INSERT 2, ADMIN de vuelta a 20 permisos), no en `Incidesec_test`.

## 9. Lo que el usuario debe autorizar (todo pendiente)

1. Ejecutar `conceder_permisos_fuentes.sql` sobre `Incidesec_test` (escribe 4 filas en `rol_permisos` y 2 en `eventos_auditoria`), con el backend y las pruebas detenidos.
2. El respaldo previo (§5; escribe un dump fuera del repositorio).
3. Elegir esta vía en lugar del bootstrap (`-Bootstrap` también concedería las 4 filas pero con sesión, intentos de login, arranque de la aplicación y sin auditoría). El bootstrap **no** se ejecutó.
4. Después: que el agente documentador anote la concesión y la verificación en `ESTADO_ACTUAL.md` y en el informe de pruebas.
