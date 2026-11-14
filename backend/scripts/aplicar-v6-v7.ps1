<#
  APLICACION CONTROLADA de V6 + V7 en Incidesec_test (hito de cierre de la base de datos, 2026-11-13). Autorizada expresamente por el
  estudiante SOLO para Incidesec_test. Nunca toca incidesec_dev ni otra base permanente; no usa Flyway; no borra ni modifica filas existentes.
    .\scripts\aplicar-v6-v7.ps1 Respaldar  pg_dump -Fc FUERA del repositorio + SHA-256 + restauracion de prueba en una base TEMPORAL
                                           incidesec_restaura_<8> (catalogo y huella de datos identicos: filas y md5 por tabla); la temporal se
                                           elimina despues, solo si su OID es el registrado
    .\scripts\aplicar-v6-v7.ps1 Ensayar    ejecuta V6+V7 completas en UNA transaccion sobre Incidesec_test y la REVIERTE (ROLLBACK)
    .\scripts\aplicar-v6-v7.ps1 Aplicar    lo mismo con COMMIT
  Ensayar y Aplicar exigen: respaldo verificado por Respaldar (<= 120 min, mismo SHA-256, fuera del repositorio) y datos SIN cambios desde el
  respaldo (misma huella), ninguna otra sesion en la base, estado previo exacto 41/484/102/127/24 y ningun objeto de V6/V7 (si V6+V7 ya estan
  aplicadas no se repiten). Dentro de la transaccion: bloqueo consultivo de migracion, pre y postcondiciones (47/547/115/144/29, tablas nuevas
  vacias, filas de las 41 tablas sin cambios, restricciones validadas e indices validos). Los SQL se ejecutan tal cual, sin su BEGIN/COMMIT
  propio (la transaccion es la del procedimiento); se registra el SHA-256 de cada archivo.
  Recuperacion: si algo falla, la transaccion no se confirma (no hay nada que revertir). Despues de un COMMIT NO se usan los ROLLBACK
  destructivos sobre datos persistentes: se restaura el respaldo (docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md, seccion 5).
  Limitacion conocida (auditoria M7): la igualdad md5 de las filas se comprueba tras el COMMIT; dentro de la transaccion solo conteos. Por
  eso se exige que no haya otras sesiones (Destino). Evidencia: %TEMP%\incidesec-v6v7-test\. Credenciales: las de entorno-pruebas.ps1 (DPAPI), nunca impresas.
#>
param([Parameter(Mandatory, Position = 0)][ValidateSet('Respaldar', 'Ensayar', 'Aplicar')][string]$Accion, [string]$PgBin = 'D:\Program Files\bin')
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
. (Join-Path $PSScriptRoot 'entorno-pruebas.ps1') *> $null
$ErrorActionPreference = 'Continue'   # los NOTICE de psql llegan por stderr; cada paso comprueba $LASTEXITCODE
if ($env:INCIDESEC_TEST_DB_URL -cnotmatch '^jdbc:postgresql://(localhost|127\.0\.0\.1):5432/Incidesec_test$') { throw 'ABORTADO: servidor o base inesperados' }
$DB = 'Incidesec_test'
$ev = Join-Path $env:TEMP 'incidesec-v6v7-test'
New-Item -ItemType Directory -Force $ev | Out-Null
$registro = Join-Path $ev 'respaldo.txt'   # ruta|sha256|fecha ISO
$dirResp = Join-Path $env:LOCALAPPDATA 'IncideSec\respaldos'
$psql = Join-Path $PgBin 'psql.exe'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$u = $env:INCIDESEC_TEST_DB_USER
$NUEVAS = @('administradores_plataforma', 'sesiones_plataforma', 'eventos_plataforma', 'verificaciones_dominio', 'invitaciones_admin', 'credenciales_salientes_fuente')
$PREVIO = 'tablas=41 columnas=484 fk=102 unicas=30 checks=188 indices=127 triggers=24 funciones=8'
$FINAL = 'tablas=47 columnas=547 fk=115 unicas=32 checks=215 indices=144 triggers=29 funciones=11'
$v6 = Join-Path $repo 'backend\sql\propuestas\V6__plataforma_superadmin_PROPUESTA.sql'
$v7 = Join-Path $repo 'backend\sql\propuestas\V7__credenciales_salientes_fuente_PROPUESTA.sql'

function Q([string]$db, [string]$q) { $r = & $psql -h localhost -p 5432 -U $u -d $db -X -A -t -v ON_ERROR_STOP=1 -c $q; if ($LASTEXITCODE -ne 0) { throw "psql fallo en $db" }; ($r | Out-String).Trim() }
function Archivo([string]$db, [string]$archivo) {
    $o = & $psql -h localhost -p 5432 -U $u -d $db -X -q -v ON_ERROR_STOP=1 -f $archivo 2>&1 | ForEach-Object { "$_" }
    if ($LASTEXITCODE -ne 0) { $o | Select-Object -Last 8 | ForEach-Object { "   $_" }; throw "fallo al ejecutar $(Split-Path $archivo -Leaf) en $db (la transaccion NO se confirmo)" }
    $o
}
function Sha([string]$ruta) { (Get-FileHash -LiteralPath $ruta -Algorithm SHA256).Hash.ToLowerInvariant() }
function Destino() {
    if ((Q $DB 'SELECT current_database()') -cne $DB) { throw 'ABORTADO: current_database() no es Incidesec_test' }
    if ((Q $DB 'SELECT pg_is_in_recovery()') -ne 'f') { throw 'ABORTADO: el servidor esta en recuperacion' }
    $otras = Q $DB 'SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND pid <> pg_backend_pid()'
    if ($otras -ne '0') { throw "ABORTADO: hay $otras sesiones mas en Incidesec_test (detenga el backend y las pruebas)" }
}
function Catalogo([string]$db, [string]$etiqueta) {
    $q = @"
SELECT 'tablas=' || (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p'))
 || ' columnas=' || (SELECT count(*) FROM information_schema.columns c JOIN information_schema.tables t USING (table_schema, table_name) WHERE c.table_schema='public' AND t.table_type='BASE TABLE')
 || ' fk=' || (SELECT count(*) FROM pg_constraint k JOIN pg_namespace n ON n.oid=k.connamespace WHERE n.nspname='public' AND contype='f')
 || ' unicas=' || (SELECT count(*) FROM pg_constraint k JOIN pg_namespace n ON n.oid=k.connamespace WHERE n.nspname='public' AND contype='u')
 || ' checks=' || (SELECT count(*) FROM pg_constraint k JOIN pg_namespace n ON n.oid=k.connamespace WHERE n.nspname='public' AND contype='c')
 || ' indices=' || (SELECT count(*) FROM pg_indexes WHERE schemaname='public')
 || ' triggers=' || (SELECT count(*) FROM pg_trigger t JOIN pg_class r ON r.oid=t.tgrelid WHERE r.relnamespace='public'::regnamespace AND NOT t.tgisinternal)
 || ' funciones=' || (SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace)
"@
    $linea = Q $db $q
    $tablas = Q $db "SELECT string_agg(relname, ',' ORDER BY relname) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p')"
    Set-Content (Join-Path $ev "catalogo-$etiqueta.txt") "$linea`n$tablas" -Encoding utf8
    Write-Host "catalogo ${etiqueta}: $linea"
    $linea
}
# Huella de datos: por tabla, filas y md5 de los md5 ordenados de cada fila (texto canonico con TIME ZONE UTC). No contiene datos.
function Huella([string]$db, [string]$nombre) {
    $sql = Join-Path $ev 'huella.sql'
    Set-Content $sql -Encoding ascii -Value @'
SET TIME ZONE 'UTC';
SELECT format('SELECT %L || ''|'' || count(*) || ''|'' || coalesce(md5(string_agg(md5(x::text), '''' ORDER BY md5(x::text))), ''-'') FROM public.%I x', relname, relname)
  FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' ORDER BY relname \gexec
'@
    $o = & $psql -h localhost -p 5432 -U $u -d $db -X -A -t -q -v ON_ERROR_STOP=1 -f $sql
    if ($LASTEXITCODE -ne 0) { throw "no se pudo calcular la huella de $db" }
    $lineas = @($o | Where-Object { $_ -match '^[a-z_0-9]+\|\d+\|' })
    Set-Content (Join-Path $ev "huella-$nombre.txt") $lineas -Encoding ascii
    $lineas
}
function Iguales($a, $b) { ($a -join "`n") -ceq ($b -join "`n") }

try {
    switch ($Accion) {
        'Respaldar' {
            Remove-Item $registro -ErrorAction SilentlyContinue   # un Respaldar fallido no deja vigente un registro anterior (auditoria M6)
            Destino
            $cat = Catalogo $DB 'previo'
            if ($cat -cne $PREVIO) { throw "ABORTADO: estado previo inesperado ($cat); esperado $PREVIO" }
            $h1 = Huella $DB 'antes-respaldo'
            New-Item -ItemType Directory -Force $dirResp | Out-Null
            $archivo = Join-Path $dirResp ("Incidesec_test_{0}_antes_V6V7.dump" -f (Get-Date -Format 'yyyyMMdd_HHmmss'))
            if (Test-Path -LiteralPath $archivo) { throw "ABORTADO: $archivo ya existe (no se sobrescriben respaldos)" }
            & (Join-Path $PgBin 'pg_dump.exe') -h localhost -p 5432 -U $u -d $DB -Fc -Z 6 --no-password -f $archivo
            if ($LASTEXITCODE -ne 0) { throw 'pg_dump fallo' }
            if (-not (Iguales $h1 (Huella $DB 'despues-respaldo'))) { throw 'ABORTADO: los datos cambiaron durante el respaldo' }
            $sha = Sha $archivo
            Set-Content "$archivo.sha256" "$sha  $(Split-Path $archivo -Leaf)" -Encoding ascii
            $lista = & (Join-Path $PgBin 'pg_restore.exe') --list $archivo
            if ($LASTEXITCODE -ne 0) { throw 'pg_restore --list no pudo leer el respaldo' }
            $datos = @($lista | Where-Object { $_ -match ' TABLE DATA public ' }).Count
            if ($datos -ne 41) { throw "el respaldo tiene $datos bloques TABLE DATA (se esperaban 41)" }
            $len = (Get-Item -LiteralPath $archivo).Length
            Write-Host "respaldo: $archivo ($len bytes, sha256 $sha, $(@($lista | Where-Object { $_ -and $_ -notmatch '^;' }).Count) entradas, $datos TABLE DATA)"
            # Restauracion de prueba en una base TEMPORAL (Incidesec_test no se toca)
            $tmp = 'incidesec_restaura_' + (-join ((1..8) | ForEach-Object { 'abcdefghijklmnopqrstuvwxyz0123456789'[(Get-Random -Maximum 36)] }))
            if ($tmp -cnotmatch '^incidesec_restaura_[a-z0-9]{8}$') { throw 'nombre temporal invalido' }
            if ((Q 'postgres' "SELECT count(*) FROM pg_database WHERE datname = '$tmp'") -ne '0') { throw "ABORTADO: $tmp ya existe" }
            Q 'postgres' "CREATE DATABASE $tmp" | Out-Null
            $oid = Q 'postgres' "SELECT oid FROM pg_database WHERE datname = '$tmp'"
            try {
                & (Join-Path $PgBin 'pg_restore.exe') -h localhost -p 5432 -U $u -d $tmp --exit-on-error --single-transaction --no-password $archivo
                if ($LASTEXITCODE -ne 0) { throw 'la restauracion de prueba fallo' }
                if ((Q $tmp 'SELECT current_database()') -cne $tmp) { throw 'ABORTADO: current_database() inesperada' }
                $catR = Catalogo $tmp 'restaurada'
                if ($catR -cne $cat) { throw "catalogo restaurado distinto: $catR" }
                if (-not (Iguales $h1 (Huella $tmp 'restaurada'))) { throw 'la huella de datos restaurada no coincide' }
                Write-Host "restauracion VERIFICADA en $tmp (oid $oid): catalogo y huella de las 41 tablas identicos"
            } finally {
                if ((Q 'postgres' "SELECT coalesce((SELECT oid::text FROM pg_database WHERE datname = '$tmp'), 'ninguna')") -eq $oid) {
                    Q 'postgres' "DROP DATABASE $tmp" | Out-Null; Write-Host "eliminada la base temporal $tmp"
                }
            }
            Set-Content $registro "$archivo|$sha|$((Get-Date).ToString('o'))|$(Sha (Join-Path $ev 'huella-antes-respaldo.txt'))" -Encoding utf8
            Set-Content (Join-Path $ev 'respaldo-evidencia.txt') -Encoding utf8 -Value @(
                "archivo=$(Split-Path $archivo -Leaf)", "ubicacion=%LOCALAPPDATA%\IncideSec\respaldos (fuera del repositorio)", "bytes=$len", "sha256=$sha",
                "formato=custom (-Fc, -Z 6)", "servidor=PostgreSQL $(Q $DB 'SHOW server_version')", "herramienta=$((& (Join-Path $PgBin 'pg_dump.exe') --version))",
                "fecha=$((Get-Date).ToString('o'))", "table_data=$datos", "catalogo=$cat", "restauracion=VERIFICADA (catalogo y huella identicos; base temporal eliminada)")
        }
        { $_ -in 'Ensayar', 'Aplicar' } {
            Destino
            $cat = Catalogo $DB "antes-$($Accion.ToLower())"
            if ($cat -ceq $FINAL) {
                $hay = Q $DB "SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind='r' AND relname IN ('$($NUEVAS -join "','")')"
                if ($hay -eq '6') { Write-Host 'V6 y V7 YA ESTAN APLICADAS: no se repiten.'; return }
            }
            if ($cat -cne $PREVIO) { throw "ABORTADO: estado inesperado ($cat): posible aplicacion parcial; analice antes de continuar" }
            if (-not (Test-Path $registro)) { throw 'ABORTADO: no hay respaldo verificado (ejecute Respaldar)' }
            $r, $shaR, $fecha, $shaH = (Get-Content $registro -Raw).Trim().Split('|')
            if ((Sha (Join-Path $ev 'huella-antes-respaldo.txt')) -ne $shaH) { throw 'ABORTADO: la huella del respaldo no corresponde al registro' }
            if (-not (Test-Path -LiteralPath $r)) { throw "ABORTADO: no existe el respaldo $r" }
            if ($r.StartsWith($repo, [StringComparison]::OrdinalIgnoreCase)) { throw 'ABORTADO: el respaldo esta dentro del repositorio' }
            if ((Sha $r) -ne $shaR) { throw 'ABORTADO: el SHA-256 del respaldo cambio' }
            if ([datetime]::Parse($fecha) -lt (Get-Date).AddMinutes(-120)) { throw 'ABORTADO: respaldo de mas de 120 minutos; ejecute Respaldar otra vez' }
            $hAntes = Huella $DB "antes-$($Accion.ToLower())"
            if (-not (Iguales $hAntes (Get-Content (Join-Path $ev 'huella-antes-respaldo.txt')))) { throw 'ABORTADO: los datos cambiaron desde el respaldo; ejecute Respaldar otra vez' }
            function Cuerpo([string]$ruta) {
                $t = Get-Content -Raw -LiteralPath $ruta
                $b = [regex]::Matches($t, '(?m)^BEGIN;\r?$'); $c = [regex]::Matches($t, '(?m)^COMMIT;\r?$')
                if ($b.Count -ne 1 -or $c.Count -ne 1) { throw "$(Split-Path $ruta -Leaf): se esperaba un unico BEGIN; y un unico COMMIT;" }
                $t.Remove($c[0].Index, $c[0].Length).Remove($b[0].Index, $b[0].Length)
            }
            $lista = "'" + ($NUEVAS -join "','") + "','ux_administradores_plataforma_correo','ix_sesiones_plataforma_admin','ix_eventos_plataforma_fecha'," +
                "'ix_eventos_plataforma_org','ux_verificaciones_dominio_vigente','ix_verificaciones_dominio_org','ux_invitaciones_admin_pendiente'," +
                "'ux_credenciales_salientes_activa','ix_credenciales_salientes_org'"
            $sqlNuevas = "'" + ($NUEVAS -join "','") + "'"  # nombre distinto: PowerShell no distingue mayusculas ($nuevas pisaba $NUEVAS)
            $pre = @"
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '300s';
DO `$pre`$
DECLARE nt int; c int; f int; i int; g int;
BEGIN
  IF current_database() <> 'Incidesec_test' THEN RAISE EXCEPTION 'base inesperada: %', current_database(); END IF;
  IF NOT pg_try_advisory_xact_lock(hashtextextended('incidesec_migracion_esquema', 0)) THEN RAISE EXCEPTION 'otra migracion en curso'; END IF;
  IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN RAISE EXCEPTION 'existe flyway_schema_history: la estrategia exige Flyway sin adoptar'; END IF;
  IF EXISTS (SELECT 1 FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relname IN ($lista)) THEN
    RAISE EXCEPTION 'ya existen tablas o indices de V6/V7 (aplicacion previa o parcial)'; END IF;
  IF EXISTS (SELECT 1 FROM pg_proc WHERE pronamespace = 'public'::regnamespace AND proname IN ('fn_proteger_ultimo_superadmin', 'fn_proteger_credencial_saliente', 'fn_validar_credencial_saliente')) THEN
    RAISE EXCEPTION 'ya existen funciones de V6/V7 (CREATE OR REPLACE las sustituiria)'; END IF;
  IF to_regprocedure('public.fn_actualizar_updated_at()') IS NULL OR to_regprocedure('public.fn_impedir_modificacion_historial()') IS NULL THEN
    RAISE EXCEPTION 'faltan funciones de V1 que usan los triggers nuevos'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE connamespace = 'public'::regnamespace AND conname IN ('uq_usuarios_organizacion_id', 'uq_fuentes_integracion_tenant_id')) <> 2 THEN
    RAISE EXCEPTION 'faltan las UNIQUE (organizacion_id, id) que usan las FK compuestas'; END IF;
  SELECT count(*) INTO nt FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  SELECT count(*) INTO c FROM pg_attribute a JOIN pg_class k ON k.oid = a.attrelid WHERE k.relnamespace = 'public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum > 0 AND NOT a.attisdropped;
  SELECT count(*) INTO f FROM pg_constraint WHERE connamespace = 'public'::regnamespace AND contype = 'f';
  SELECT count(*) INTO i FROM pg_index x JOIN pg_class k ON k.oid = x.indrelid WHERE k.relnamespace = 'public'::regnamespace;
  SELECT count(*) INTO g FROM pg_trigger x JOIN pg_class k ON k.oid = x.tgrelid WHERE k.relnamespace = 'public'::regnamespace AND NOT x.tgisinternal;
  IF (nt, c, f, i, g) <> (41, 484, 102, 127, 24) THEN
    RAISE EXCEPTION 'estado previo tablas/cols/fk/idx/trg = %/%/%/%/% (se esperaba 41/484/102/127/24)', nt, c, f, i, g; END IF;
END
`$pre`$;
CREATE TEMP TABLE _filas_antes (t text PRIMARY KEY, n bigint NOT NULL) ON COMMIT DROP;
DO `$f`$
DECLARE r record; v bigint;
BEGIN
  FOR r IN SELECT relname FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' LOOP
    EXECUTE format('SELECT count(*) FROM public.%I', r.relname) INTO v;
    INSERT INTO _filas_antes VALUES (r.relname, v);
  END LOOP;
END
`$f`$;
-- ===== V6 (backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql, sin su BEGIN/COMMIT) =====
"@
            $post = @"
-- ===== postcondiciones =====
DO `$post`$
DECLARE nt int; c int; f int; i int; g int; r record; v bigint;
BEGIN
  SELECT count(*) INTO nt FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  SELECT count(*) INTO c FROM pg_attribute a JOIN pg_class k ON k.oid = a.attrelid WHERE k.relnamespace = 'public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum > 0 AND NOT a.attisdropped;
  SELECT count(*) INTO f FROM pg_constraint WHERE connamespace = 'public'::regnamespace AND contype = 'f';
  SELECT count(*) INTO i FROM pg_index x JOIN pg_class k ON k.oid = x.indrelid WHERE k.relnamespace = 'public'::regnamespace;
  SELECT count(*) INTO g FROM pg_trigger x JOIN pg_class k ON k.oid = x.tgrelid WHERE k.relnamespace = 'public'::regnamespace AND NOT x.tgisinternal;
  IF (nt, c, f, i, g) <> (47, 547, 115, 144, 29) THEN
    RAISE EXCEPTION 'resultado tablas/cols/fk/idx/trg = %/%/%/%/% (se esperaba 47/547/115/144/29)', nt, c, f, i, g; END IF;
  FOR r IN SELECT relname FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' LOOP
    EXECUTE format('SELECT count(*) FROM public.%I', r.relname) INTO v;
    IF r.relname IN ($sqlNuevas) THEN
      IF v <> 0 THEN RAISE EXCEPTION 'la tabla nueva % no nacio vacia', r.relname; END IF;
    ELSIF v IS DISTINCT FROM (SELECT n FROM _filas_antes WHERE t = r.relname) THEN
      RAISE EXCEPTION 'cambio inesperado de filas en %', r.relname;
    END IF;
  END LOOP;
  IF EXISTS (SELECT 1 FROM pg_constraint WHERE connamespace = 'public'::regnamespace AND NOT convalidated) THEN RAISE EXCEPTION 'hay restricciones sin validar'; END IF;
  IF EXISTS (SELECT 1 FROM pg_index x JOIN pg_class k ON k.oid = x.indrelid WHERE k.relnamespace = 'public'::regnamespace AND NOT x.indisvalid) THEN RAISE EXCEPTION 'hay indices invalidos'; END IF;
END
`$post`$;
$(if ($Accion -eq 'Aplicar') { 'COMMIT;' } else { 'ROLLBACK;' })
"@
            $combinado = Join-Path $ev "v6v7-$($Accion.ToLower()).sql"
            Set-Content $combinado -Encoding utf8 -Value ($pre + "`n" + (Cuerpo $v6) + "`n-- ===== V7 (backend/sql/propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql, sin su BEGIN/COMMIT) =====`n" + (Cuerpo $v7) + "`n" + $post)
            Write-Host "V6 sha256 $(Sha $v6)`nV7 sha256 $(Sha $v7)"
            Archivo $DB $combinado | Where-Object { $_ -match 'ERROR|WARNING' } | ForEach-Object { "   $_" }
            $catD = Catalogo $DB "despues-$($Accion.ToLower())"
            $hD = Huella $DB "despues-$($Accion.ToLower())"
            if ($Accion -eq 'Ensayar') {
                if ($catD -cne $PREVIO -or -not (Iguales $hAntes $hD)) { throw 'el ensayo dejo cambios' }
                Write-Host 'ENSAYO CORRECTO: V6+V7 aplican limpias sobre Incidesec_test y la transaccion se revirtio sin dejar cambios.'
            } else {
                if ($catD -cne $FINAL) { throw "catalogo final inesperado: $catD" }
                $perdidas = @($hAntes | Where-Object { $hD -cnotcontains $_ })
                $agregadas = @($hD | Where-Object { $hAntes -cnotcontains $_ })
                if ($perdidas.Count -ne 0) { throw "cambiaron datos de tablas existentes: $($perdidas -join ', ')" }
                if ($agregadas.Count -ne 6 -or @($agregadas | Where-Object { $_ -cnotmatch "^($($NUEVAS -join '|'))\|0\|-$" }).Count -ne 0) { throw "tablas nuevas inesperadas: $($agregadas -join ', ')" }
                Set-Content (Join-Path $ev 'aplicacion-evidencia.txt') -Encoding utf8 -Value @("fecha=$((Get-Date).ToString('o'))", "base=Incidesec_test",
                    "respaldo_previo=$(Split-Path $r -Leaf) sha256=$shaR", "V6=$(Split-Path $v6 -Leaf) sha256=$(Sha $v6)", "V7=$(Split-Path $v7 -Leaf) sha256=$(Sha $v7)",
                    "procedimiento=backend/scripts/aplicar-v6-v7.ps1 sha256=$(Sha $PSCommandPath)", "catalogo_previo=$cat", "catalogo_final=$catD",
                    'datos=las 41 tablas existentes conservan filas y md5; las 6 tablas nuevas nacen vacias')
                Write-Host 'V6 y V7 APLICADAS en Incidesec_test (una transaccion, COMMIT). Datos preexistentes intactos (huella identica).'
            }
        }
    }
} finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
