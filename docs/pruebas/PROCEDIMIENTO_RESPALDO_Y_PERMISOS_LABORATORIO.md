# Procedimiento de respaldo y concesión de permisos de laboratorio

Fecha de preparación: 2026-11-09; actualizado el mismo día. Estado (actualizado el 2026-11-09, tras el encargo de O02): **respaldos de `Incidesec_test` EJECUTADOS** (dos, §6.3; sin restauración de prueba); **O02 EJECUTADO el 2026-11-09** en una única transacción con aserciones (§8). El encabezado del archivo SQL sigue diciendo «PREPARADO, NO EJECUTADO»: está obsoleto y queda pendiente de actualizar (no se editó el SQL). Esta guía se conserva como procedimiento; §2 y §6.6 describen la autorización y el orden, no un estado pendiente.

## 1. Herramientas PostgreSQL

| Herramienta | Resultado de la búsqueda (2026-11-09) |
|---|---|
| `psql.exe`, `pg_dump.exe`, `pg_restore.exe`, `pg_ctl.exe` (PostgreSQL 18.3) | **ENCONTRADAS** en `D:\Program Files\bin` (servicio `postgresql-x64-18`, en ejecución). No están en el `PATH`. La búsqueda previa en `C:\Program Files\PostgreSQL` no las halló: la ruta correcta es la de `D:`. pgAdmin 4 en `D:\Program Files\pgAdmin 4`. |
| Respaldos de `Incidesec_test` | **Creados el 2026-11-09**: `C:\Users\zapan\AppData\Local\IncideSec\respaldos\Incidesec_test_20261109_022051.dump` y `Incidesec_test_20261109_030822.dump` (ambos fuera del repositorio). Ver §6.3 y §6.4. |

Ruta verificada el 2026-11-09: `D:\Program Files\bin` (PostgreSQL 18.3, servicio `postgresql-x64-18`). Defínala una vez por sesión:

```powershell
$PGBIN = 'D:\Program Files\bin'
& "$PGBIN\psql.exe" --version; & "$PGBIN\pg_dump.exe" --version; & "$PGBIN\pg_restore.exe" --version
```

## 2. ACCIONES QUE REQUIEREN AUTORIZACIÓN EXPRESA DEL USUARIO

| Acción | Estado (2026-11-09) |
|---|---|
| Respaldo con credenciales (`pg_dump`; la contraseña solo vive en la sesión) | **Hecho** (autorizado en el encargo del 2026-11-09) |
| Ejecución de `O02` (escribe en `Incidesec_test`) | **EJECUTADO el 2026-11-09** con autorización acotada del usuario (§8). `O01` no se ejecutó: lo cubre O02 |
| Restauración de prueba (base temporal distinta) | **No realizada**; requiere autorización |
| Arranque o reinicio del servidor `lab` | Arranque real sin `-Bootstrap` ejecutado el 2026-11-09 y detenido después. `-Bootstrap` requiere autorización explícita |

Nunca sobre `incidesec_dev`. Nunca escribir contraseñas en archivos ni en este documento.

## 3. Alcance exacto de O02 (`backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql`)

- Base: aborta si `current_database() <> 'Incidesec_test'`. Todo en una transacción.
- `permisos`: inserta (si faltan) los 5 códigos `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR`, con descripciones alineadas con `Permisos.java`.
- `rol_permisos`: asigna esos 5 permisos **solo** al rol `ADMIN` vigente de las organizaciones con dominio `lab-brian-a.example` y `lab-brian-b.example` (no `lab-a.example` ni `lab-b.example`, ni otros roles). `ON CONFLICT DO NOTHING`.
- `eventos_auditoria`: un evento `PERMISOS_CONCEDIDOS_SQL` por rol, solo si se concedió algo nuevo.
- No cambia el esquema, no toca usuarios, sesiones ni otras tablas. Efecto esperado: 10 filas nuevas en `rol_permisos` (2 roles × 5) y 2 eventos de auditoría. Tras la ejecución, cada ADMIN debe tener 18 permisos (13 actuales más 5).
- Reversión: `DELETE` puntual de esas filas de `rol_permisos` (bloque comentado al final del script). La auditoría es append-only (trigger `trg_proteger_auditoria`) y no se borra.

### Conclusión API vs SQL (leído en el código)

`PUT /api/admin/roles/{id}/permisos` (`AdminController` → `RolAdminService.reemplazarPermisos`) responde `409 ROL_PROTEGIDO` para el rol ADMIN ("El rol ADMIN no puede modificarse por la API"). La alternativa `BootstrapService` concede **todo** el catálogo al ADMIN de la organización del bootstrap (sobreprivilegio, y exige el bootstrap encendido). Vía más segura para conceder solo lo necesario: **SQL controlado O02** (mínimo privilegio, acotado a dos dominios, auditado, idempotente), previo respaldo verificado. Tras la concesión, cerrar sesión y volver a entrar en el navegador por si la interfaz conserva los permisos de la sesión anterior.

## 4. Resultado de consultas SELECT de solo lectura

**CONSULTADO (2026-11-09), solo lectura** (sesión con `default_transaction_read_only=on`, confirmada).
- Organizaciones `lab-brian-a.example` (2 usuarios, 2 roles) y `lab-brian-b.example` (1 usuario, 1 rol): existen, vigentes y activas; no tienen fila en `configuracion_organizacion`.
- Usuarios activos: `admin@lab-brian-a.example`, `sinpermisos@lab-brian-a.example` y `admin@lab-brian-b.example`.
- El rol ADMIN de cada organización tiene **13** permisos: `AUDITORIA_LEER`, `INCIDENTES_ASIGNAR`, `INCIDENTES_CAMBIAR_ESTADO`, `INCIDENTES_CREAR`, `INCIDENTES_EDITAR`, `INCIDENTES_LEER`, `INCIDENTES_SEGUIMIENTO`, `ROLES_ASIGNAR`, `ROLES_GESTIONAR`, `ROLES_LEER`, `USUARIOS_CREAR`, `USUARIOS_EDITAR`, `USUARIOS_LEER`.
- **Faltan 5:** `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR`. Sus filas ya existen en el catálogo `permisos` (sembradas por las pruebas de integración).
- Otros datos de contexto: hay 2 719 organizaciones en total, 2 623 con dominio `it-*` (residuo de pruebas de integración) y organizaciones `lab-a-*`/`lab-b-*` generadas por pruebas. **No se ha limpiado nada**; O02 no las toca.

## 5. Variables de la sesión

```powershell
# INCIDESEC_TEST_DB_URL debe terminar exactamente en /Incidesec_test (no se imprime la contraseña).
$env:INCIDESEC_TEST_DB_URL -replace '\?.*$',''
$bd = 'Incidesec_test'; $host_ = 'localhost'; $usr = $env:INCIDESEC_TEST_DB_USER
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD     # solo en esta sesión; se borra al final
```

## 6. Orden recomendado

### 6.1 Verificar entorno y base

```powershell
cd 'C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend'
.\scripts\iniciar.cmd lab -SoloVerificar
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $bd -At -c "SELECT current_database()"   # debe imprimir exactamente: Incidesec_test
```

### 6.2 SELECT previos (solo lectura)

```powershell
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $bd -c "SELECT o.dominio, r.codigo AS rol, (SELECT count(*) FROM usuarios u WHERE u.organizacion_id=o.id AND u.deleted_at IS NULL) AS usuarios, coalesce((SELECT string_agg(p.codigo, ', ' ORDER BY p.codigo) FROM rol_permisos rp JOIN permisos p ON p.id=rp.permiso_id WHERE rp.organizacion_id=o.id AND rp.rol_id=r.id),'(ninguno)') AS permisos FROM organizaciones o LEFT JOIN roles r ON r.organizacion_id=o.id AND upper(r.codigo)='ADMIN' AND r.deleted_at IS NULL WHERE lower(o.dominio) IN ('lab-brian-a.example','lab-brian-b.example')"
```

Si no aparecen las dos organizaciones o el rol ADMIN es nulo: **detenerse** (no ejecutar O02).

### 6.3 Respaldo (fuera del repositorio)

```powershell
$dirResp = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'
New-Item -ItemType Directory -Force $dirResp | Out-Null
$dump = Join-Path $dirResp ("Incidesec_test_{0:yyyyMMdd_HHmmss}.dump" -f (Get-Date))
& "$PGBIN\pg_dump.exe" -h $host_ -U $usr -d $bd -Fc -f $dump
if ($LASTEXITCODE -ne 0) { throw 'pg_dump fallo; no continuar.' }
```

### 6.4 Verificar el respaldo

```powershell
(Get-Item $dump).Length                                  # debe ser > 0
& "$PGBIN\pg_restore.exe" --list $dump | Select-String 'TABLE DATA' | Measure-Object   # entradas con datos
Get-FileHash $dump -Algorithm SHA256 | Select-Object Hash, Path   # anotar el hash en el informe
# No debe estar en el repositorio ni versionarse:
$repo = git -C 'C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec' rev-parse --show-toplevel
if ((Resolve-Path $dump).Path.StartsWith((Resolve-Path $repo).Path, 'OrdinalIgnoreCase')) { throw 'El respaldo esta dentro del repositorio.' }
git -C $repo check-ignore -v $dump; git -C $repo status --short   # el dump no debe aparecer
```

El `.gitignore` actual no menciona `*.dump`; al estar fuera del repositorio no hace falta, pero no lo copie dentro.

**Resultado del respaldo del 2026-11-09 (primero, `…_022051.dump`):** 2 331 817 bytes; `pg_restore --list` legible con 285 entradas, de ellas 34 `TABLE DATA` (incluye `configuracion_organizacion`, `eventos_auditoria`, `evidencias`, `permisos` y `rol_permisos`); SHA-256 `912DFD9D4463952D947A7EECBCE920BCF87934FF4123238A2354E021C188EDC0`. El archivo no está en Git. La contraseña no se imprimió (`PGPASSWORD` solo en el proceso).

**Segundo respaldo del 2026-11-09 (previo a O02, `…_030822.dump`):** 2 475 196 bytes; `pg_restore --list` con 285 entradas y 34 tablas con datos; SHA-256 `31434D1446C994EA05B5872F005AAE598EA97498939F3124F19F0192639BAD3D`. Está fuera de Git. El primero sigue en la misma carpeta. **Restauración de prueba no realizada** para ninguno de los dos.

### 6.5 Restauración de prueba (solo en base temporal distinta; **no ejecutada**)

```powershell
$tmp = 'incidesec_restore_tmp'                           # nunca Incidesec_test ni incidesec_dev
& "$PGBIN\psql.exe" -h $host_ -U $usr -d postgres -c "CREATE DATABASE $tmp"
& "$PGBIN\pg_restore.exe" -h $host_ -U $usr -d $tmp --no-owner $dump
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $tmp -At -c "SELECT count(*) FROM information_schema.tables WHERE table_schema='public'"   # esperado: >= 34
# Limpieza (solo la base temporal):
& "$PGBIN\psql.exe" -h $host_ -U $usr -d postgres -c "DROP DATABASE $tmp"
```

### 6.6 Ejecutar O02 (**ejecutado el 2026-11-09**; ver §8)

```powershell
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $bd -v ON_ERROR_STOP=1 -f 'C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend\sql\organizacion\O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql'
```

### 6.7 SELECT posteriores y cierre

Repetir 6.2: cada ADMIN debe listar 18 permisos (los 13 actuales más `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR`). Comprobar la auditoría (se esperan 2 filas nuevas):

```powershell
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $bd -c "SELECT organizacion_id, accion, despues, creado_at FROM eventos_auditoria WHERE accion='PERMISOS_CONCEDIDOS_SQL' ORDER BY creado_at DESC LIMIT 5"
Remove-Item Env:PGPASSWORD
```

Luego cerrar sesión y volver a entrar en el navegador (el perfil de la sesión lleva los permisos). Reiniciar el servidor solo si hace falta; `-Bootstrap` no es necesario para esto.

## 7. Estado y por verificar

- Ubicación de los clientes PostgreSQL: resuelta (`D:\Program Files\bin`, 2026-11-09).
- Existencia de `lab-brian-a.example` y `lab-brian-b.example` y de su rol ADMIN: verificada en solo lectura (2026-11-09).
- Si `O01` se aplicó alguna vez: **POR VERIFICAR** (no se ha consultado su rastro). O02 lo cubre de forma idempotente.
- Restauración de prueba de los respaldos: **no realizada** (POR VERIFICAR hasta ejecutarla en una base temporal distinta).
- Códigos `EVIDENCIAS_*`: existen en `Permisos.java` y en O02; el módulo de evidencias ya está implementado.
- Encabezado de `O02_…PROPUESTO.sql` («PREPARADO, NO EJECUTADO»): **obsoleto**; pendiente de actualizar por el agente principal.
- Reinicio del servidor `lab` para cargar el código de `d3a5244`: **pendiente** (el servidor en ejecución usa el código anterior).

## 8. Ejecución de O02 (2026-11-09)

Autorización: encargo del usuario del 2026-11-09, acotado a O02 con respaldo previo.

Precondiciones comprobadas en solo lectura: base `Incidesec_test`; organizaciones `lab-brian-a.example` y `lab-brian-b.example` vigentes; roles ADMIN vigentes; los 5 permisos ya existían en el catálogo; relaciones faltantes 10 (2 roles × 5); cada ADMIN con 13 permisos.

Ejecución: el contenido de `O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` se envolvió en una copia temporal fuera del repositorio con aserciones. Antes del `COMMIT` se exige: `rol_permisos` aumenta exactamente en el número de faltantes (10); `eventos_auditoria` aumenta en el número de roles afectados (2); `organizaciones`, `usuarios`, `roles`, `permisos` y `usuario_roles` sin cambio; ninguna escritura en `rol_permisos` ni `eventos_auditoria` de otras organizaciones; cada relación prevista existe. Cualquier fallo revierte todo.

Incidencia: el primer intento no llegó a ejecutar. Los `NOTICE` de `psql` por stderr abortaron el script de PowerShell antes del `COMMIT`; la transacción quedó revertida y se comprobó en solo lectura que nada había cambiado. Se repitió con el manejo de salida corregido.

Resultado del segundo intento: `NOTICE` «relaciones faltantes previas: 10, roles afectados: 2»; aserciones correctas; `COMMIT`.

Verificación posterior (solo lectura):
- El ADMIN de `lab-brian-a.example` y el de `lab-brian-b.example` tienen 18 permisos cada uno (13 previos más 5).
- 2 eventos `PERMISOS_CONCEDIDOS_SQL` (actor nulo, motivo `O02 laboratorio`, los 5 códigos).
- `admin@lab-brian-a.example` y `admin@lab-brian-b.example`: 18 permisos efectivos.
- `sinpermisos@lab-brian-a.example`: sin cambios. **No está sin permisos**: tiene el rol ANALISTA con 10 permisos (lista en `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md` §10). Para un caso de cero permisos hace falta un usuario adicional creado por la API administrativa; **no se creó ninguno**.

Otros datos: no se crearon organizaciones, usuarios ni roles; no se tocaron contraseñas ni `incidesec_dev`; no se ejecutó bootstrap ni R01–R06 ni O01. Otras 32 organizaciones de pruebas automáticas (`lab-a-*`, `lab-b-*`, `it-*`) con `ORGANIZACION_CONFIGURAR` no se modificaron (garantizado por las aserciones).

Reversión (si fuera necesaria): `DELETE` puntual de las 10 filas de `rol_permisos` añadidas (bloque comentado al final del script). La auditoría no se borra.

Pendiente tras O02: cerrar sesión y entrar de nuevo, o esperar la relectura de permisos de la interfaz (§6.7); reiniciar el servidor `lab` para cargar `d3a5244`.
