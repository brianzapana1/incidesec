# Procedimiento de respaldo y concesión de permisos de laboratorio

Fecha de preparación: 2026-11-09. Estado: **PREPARADO, NO EJECUTADO**. Ninguna base fue modificada al redactar este documento.

## 1. Herramientas PostgreSQL

| Herramienta | Resultado de la búsqueda (2026-11-09) |
|---|---|
| `psql.exe`, `pg_dump.exe`, `pg_restore.exe` | **NO ENCONTRADAS** en `C:\Program Files\PostgreSQL`, `C:\Program Files (x86)\PostgreSQL`, `%LOCALAPPDATA%\Programs` ni en el `PATH`. |
| Respaldos existentes (`.dump`, `.backup`, `.bak`) | **Ninguno** en `Desktop\Taller de grado II`, `Documents` ni `%LOCALAPPDATA%\IncideSec`. Solo hay scripts `.sql` de esquema en `Taller de grado II\BASE DE DATOS\...` (no son respaldos de datos). |

El servidor PostgreSQL 18.3 responde por JDBC (`iniciar.cmd lab -SoloVerificar`), así que está instalado, pero sus clientes de línea de comandos no están en las rutas buscadas. Opciones: localizar el `bin` de la instalación (servicio `postgresql-x64-18` en `services.msc`), instalar solo "Command Line Tools" con el instalador de EDB, o usar los binarios de pgAdmin si existen. Con la ruta, defínala una vez por sesión:

```powershell
$PGBIN = 'C:\Program Files\PostgreSQL\18\bin'   # AJUSTAR a la ruta real; no se encontró ninguna
& "$PGBIN\psql.exe" --version; & "$PGBIN\pg_dump.exe" --version; & "$PGBIN\pg_restore.exe" --version
```

## 2. ACCIONES QUE REQUIEREN AUTORIZACIÓN EXPRESA DEL USUARIO

1. Respaldo con credenciales (`pg_dump` usa la contraseña de la sesión).
2. Ejecución de `O01` y de `O02` (escriben datos en `Incidesec_test`).
3. Restauración de prueba (crea y elimina una base temporal).
4. Reinicio del servidor de laboratorio.

Nunca sobre `incidesec_dev`. Nunca escribir contraseñas en archivos ni en este documento.

## 3. Alcance exacto de O02 (`backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql`)

- Base: aborta si `current_database() <> 'Incidesec_test'`. Todo en una transacción.
- `permisos`: inserta (si faltan) `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR` con las descripciones de `Permisos.java`.
- `rol_permisos`: asigna esos 3 permisos **solo** al rol `ADMIN` vigente de las organizaciones con dominio `lab-brian-a.example` y `lab-brian-b.example` (no `lab-a.example` ni `lab-b.example`, ni otros roles). `ON CONFLICT DO NOTHING`.
- `eventos_auditoria`: un evento `PERMISOS_CONCEDIDOS_SQL` por rol, solo si se concedió algo nuevo.
- No cambia el esquema, no toca usuarios, sesiones ni otras tablas. `EVIDENCIAS_*` queda comentado hasta que exista el módulo.
- Reversión: `DELETE` puntual de esas filas de `rol_permisos` (bloque comentado al final del script). La auditoría es append-only (trigger `trg_proteger_auditoria`) y no se borra.

### Conclusión API vs SQL (leído en el código)

`PUT /api/admin/roles/{id}/permisos` (`AdminController` → `RolAdminService.reemplazarPermisos`) responde `409 ROL_PROTEGIDO` para el rol ADMIN ("El rol ADMIN no puede modificarse por la API"). La alternativa `BootstrapService` concede **todo** el catálogo al ADMIN de la organización del bootstrap (sobreprivilegio, y exige el bootstrap encendido). Vía más segura para conceder solo lo necesario: **SQL controlado O02** (mínimo privilegio, acotado a dos dominios, auditado, idempotente), previo respaldo verificado. Tras la concesión, cerrar sesión y volver a entrar en el navegador por si la interfaz conserva los permisos de la sesión anterior.

## 4. Resultado de consultas SELECT de solo lectura

**NO CONSULTADO.** Motivo: no hay `psql.exe` disponible. Las variables `INCIDESEC_TEST_DB_*` sí están definidas en la sesión, pero no se usó otro cliente. Se desconoce, por tanto, si existen las organizaciones `lab-brian-a/b`, su rol ADMIN y sus permisos actuales; la verificación previa (6.2) lo mostrará.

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

### 6.5 Restauración de prueba (solo en base temporal distinta)

```powershell
$tmp = 'incidesec_restore_tmp'                           # nunca Incidesec_test ni incidesec_dev
& "$PGBIN\psql.exe" -h $host_ -U $usr -d postgres -c "CREATE DATABASE $tmp"
& "$PGBIN\pg_restore.exe" -h $host_ -U $usr -d $tmp --no-owner $dump
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $tmp -At -c "SELECT count(*) FROM information_schema.tables WHERE table_schema='public'"   # esperado: >= 34
# Limpieza (solo la base temporal):
& "$PGBIN\psql.exe" -h $host_ -U $usr -d postgres -c "DROP DATABASE $tmp"
```

### 6.6 Ejecutar O02 (con autorización expresa)

```powershell
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $bd -v ON_ERROR_STOP=1 -f 'C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend\sql\organizacion\O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql'
```

### 6.7 SELECT posteriores y cierre

Repetir 6.2: ambos ADMIN deben listar `ORGANIZACION_CONFIGURAR, RIESGOS_EVALUAR, RIESGOS_LEER`. Comprobar la auditoría:

```powershell
& "$PGBIN\psql.exe" -h $host_ -U $usr -d $bd -c "SELECT organizacion_id, accion, despues, creado_at FROM eventos_auditoria WHERE accion='PERMISOS_CONCEDIDOS_SQL' ORDER BY creado_at DESC LIMIT 5"
Remove-Item Env:PGPASSWORD
```

Luego cerrar sesión y volver a entrar en el navegador. Reinicio del servidor solo si hace falta (requiere autorización).

## 7. Por verificar

- Ubicación real de los clientes PostgreSQL (hasta entonces nada de esto se ha ejecutado).
- Existencia de `lab-brian-a.example` y `lab-brian-b.example` y de su rol ADMIN en `Incidesec_test`.
- Si `O01` ya se aplicó (O02 lo cubre de forma idempotente).
- Códigos y descripciones de `EVIDENCIAS_*` cuando exista el módulo.
