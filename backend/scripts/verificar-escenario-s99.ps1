<#
.SYNOPSIS
  SOLO LECTURA. Resume el estado REAL del escenario local: commit, backend (PID, puerto, JAR, hash, trazabilidad al commit), BASE QUE USA el backend, catalogo de la principal
  (V13/V14), React, FastAPI, Ollama, tunel/Wazuh, SMTP e IMAP. No cambia nada, no imprime secretos.
.DESCRIPTION
  Uso (raiz del repositorio):  . .\backend\scripts\entorno-pruebas.ps1 ; .\backend\scripts\verificar-escenario-s99.ps1 [-Principal incidesec_recon_43r5oi3t]
  Codigo de salida 0 = todo lo comprobado coincide con lo esperado; 1 = alguna comprobacion fallo (la lista queda impresa).
  La base se identifica por pg_stat_activity (el cliente TCP del backend), no por lo que diga su configuracion.
#>
param([string]$Principal = 'incidesec_recon_43r5oi3t', [string]$PgBin = 'D:\Program Files\bin')
$ErrorActionPreference = 'Continue'
$repo = (& git -C $PSScriptRoot rev-parse --show-toplevel).Trim()
$fallos = New-Object System.Collections.Generic.List[string]
function Ok($t) { Write-Host "OK     $t" -ForegroundColor Green }
function Info($t) { Write-Host "INFO   $t" }
function Falla($t) { Write-Host "FALLA  $t" -ForegroundColor Red; $script:fallos.Add($t) }
foreach ($n in 'INCIDESEC_TEST_DB_USER', 'INCIDESEC_TEST_DB_PASSWORD') { if (-not [Environment]::GetEnvironmentVariable($n)) { throw "Falta $n (cargue entorno-pruebas.ps1)." } }
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD
$psql = Join-Path $PgBin 'psql.exe'
function Q($db, $q) { (& $psql -h localhost -p 5432 -U $env:INCIDESEC_TEST_DB_USER -d $db -X -A -t -c $q 2>$null) -join "`n" }
function Escucha($p) { Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue | Select-Object -First 1 }
function Saludo($p, $enviar) { try { $c = New-Object Net.Sockets.TcpClient; $c.ReceiveTimeout = 4000; $c.Connect('127.0.0.1', $p); $r = New-Object IO.StreamReader($c.GetStream()); $l = $r.ReadLine(); $c.Close(); $l } catch { $null } }

Write-Host "== Repositorio"
$head = (& git -C $repo rev-parse --short HEAD).Trim(); $cnt = (& git -C $repo rev-list --left-right --count main...origin/main) -replace '\s+', '/'
Info "HEAD $head  (adelante/atras de origin/main: $cnt)"

Write-Host "`n== Backend del escenario (puerto 18090)"
$l = Escucha 18090
if (-not $l) { Falla 'nada escucha en 18090' } else {
    $pidB = $l.OwningProcess; $pr = Get-CimInstance Win32_Process -Filter "ProcessId=$pidB"
    $padre = Get-CimInstance Win32_Process -Filter "ProcessId=$($pr.ParentProcessId)"
    $cmd = if ($pr.CommandLine) { $pr.CommandLine } else { $padre.CommandLine }
    $jar = [regex]::Match([string]$cmd, '[A-Za-z]:\\[^"]*backend-[0-9a-f]{16}\.jar').Value
    Info "PID $pidB (padre $($pr.ParentProcessId)), inicio $($pr.CreationDate), perfil/puerto: $([regex]::Match([string]$cmd, '--spring.profiles.active=\S+ --server.port=\d+').Value)"
    if (-not $jar) { # CommandLine ilegible (proceso lanzado por otra sesion): se INFIERE el JAR de ejecucion mas reciente anterior al inicio del proceso (se dice en la salida)
        $cand = Get-ChildItem (Join-Path $env:LOCALAPPDATA 'IncideSec\ejecucion\backend-*.jar') | Where-Object { $_.LastWriteTime -le $pr.CreationDate.AddMinutes(1) } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($cand) { $jar = $cand.FullName; Info 'JAR INFERIDO (linea de comandos ilegible): el mas reciente anterior al inicio del proceso' }
    }
    if ($jar -and (Test-Path $jar)) {
        $h = (Get-FileHash $jar -Algorithm SHA256).Hash; Info "JAR $(Split-Path $jar -Leaf)  SHA-256 $h  ($((Get-Item $jar).LastWriteTime))"
        $ct = "$jar.commit.txt"; if (Test-Path $ct) { Info ("trazabilidad: " + ((Get-Content $ct) -join ' | ')); if ((Get-Content $ct | Select-String 'commit=(\w+)').Matches.Groups[1].Value.StartsWith((& git -C $repo rev-parse HEAD).Trim().Substring(0, 7))) { Ok 'el JAR en ejecucion fue compilado desde el HEAD actual' } else { Falla 'el JAR en ejecucion NO corresponde al HEAD actual (ejecute escenario-actualizar.ps1)' } } else { Info 'sin trazabilidad al commit (JAR anterior a S99): ejecute escenario-actualizar.ps1' ; Falla 'JAR sin trazabilidad al commit' }
    } else { Falla 'no se pudo identificar el JAR del backend' }
    # base que usa el backend: sus conexiones TCP a 5432 -> pg_stat_activity
    $puertos = @(Get-NetTCPConnection -OwningProcess $pidB -RemotePort 5432 -State Established -ErrorAction SilentlyContinue | ForEach-Object { $_.LocalPort })
    if ($puertos.Count -eq 0) { Falla 'el backend no tiene conexiones a PostgreSQL' } else {
        $bases = Q 'postgres' ("select string_agg(distinct datname, ',') from pg_stat_activity where client_port in (" + ($puertos -join ',') + ")")
        Info "el backend esta conectado a: $bases"
        if ($bases -ceq $Principal) { Ok "el backend usa EXCLUSIVAMENTE $Principal" } else { Falla "el backend usa '$bases' (esperado solo $Principal)" }
    }
    $r = try { (Invoke-WebRequest 'http://127.0.0.1:18090/api/auth/me' -UseBasicParsing -TimeoutSec 5 -ErrorAction Stop).StatusCode } catch { $_.Exception.Response.StatusCode.value__ }
    if ($r -eq 401) { Ok 'HTTP 401 de IncideSec en /api/auth/me (backend vivo)' } else { Falla "HTTP $r en /api/auth/me" }
}

Write-Host "`n== Base principal $Principal"
if ((Q $Principal 'select current_database()') -ceq $Principal) {
    $cat = Q $Principal "select (select count(*) from information_schema.tables where table_schema='public' and table_type='BASE TABLE') || '/' || (select count(*) from information_schema.columns where table_schema='public') || '/' || (select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public' and c.contype='f') || '/' || (select count(*) from pg_indexes where schemaname='public') || '/' || (select count(*) from pg_trigger t join pg_class c on c.oid=t.tgrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and not t.tgisinternal) || '/' || (select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public')"
    Info "catalogo tablas/columnas/FK/indices/triggers/funciones = $cat"
    $v12 = Q $Principal "select to_regclass('public.perfiles_riesgo') is not null"; $v13 = Q $Principal "select to_regclass('public.riesgos_registro') is not null"
    $v14 = Q $Principal "select pg_get_constraintdef(oid) like '%POLITICA_RETENER%' from pg_constraint where conname='evaluaciones_correo_check3'"
    # V15 (S107): check3 admite IA1_PHISHING_PILOTO / IA1_SPAM_PILOTO (retencion preventiva del piloto de IA 1). No cambia el catalogo.
    $v15 = Q $Principal "select pg_get_constraintdef(oid) like '%IA1_PHISHING_PILOTO%' from pg_constraint where conname='evaluaciones_correo_check3'"
    Info "V12=$v12  V13=$v13  V14=$v14  V15=$v15"
    if ($v15 -eq 't') { Ok 'V15 aplicada (check3 admite IA1_PHISHING_PILOTO / IA1_SPAM_PILOTO)' } else { Info 'V15 NO aplicada (aplicar-v15-principal.ps1): la retencion preventiva del piloto queda INCIERTA sin veredicto' }
    if ($cat -eq '53/669/149/176/34/14' -and $v13 -eq 't' -and $v14 -eq 't') { Ok 'V13+V14 aplicadas (catalogo 53/669/149/176/34/14)' } elseif ($cat -eq '50/613/131/162/33/13') { Info 'V13+V14 PENDIENTES (catalogo base 50/613/131/162/33/13)' } else { Falla "catalogo inesperado: $cat" }
} else { Falla "no se pudo consultar $Principal" }

Write-Host "`n== Otros servicios"
if (Escucha 5173) { Ok 'React 5173 escucha' } else { Falla 'React 5173 no escucha' }
$fa = try { (Invoke-RestMethod 'http://127.0.0.1:18091/health' -TimeoutSec 4 | ConvertTo-Json -Compress) } catch { $null }; if ($fa) { Ok "FastAPI 18091: $fa" } elseif (Escucha 18091) { Info 'FastAPI 18091 escucha (sin /health)' } else { Falla 'FastAPI 18091 no escucha' }
$ol = try { (Invoke-RestMethod 'http://127.0.0.1:11434/api/tags' -TimeoutSec 4).models.name -join ', ' } catch { $null }; if ($ol) { Ok "Ollama: $ol" } else { Falla 'Ollama no responde' }
foreach ($p in 9200, 55000, 2530, 1143) { if (Escucha $p) { Ok "reenvio -L $p escucha (tunel ssh)" } else { Falla "reenvio -L $p NO escucha (tunel ssh caido)" } }
$s = Saludo 2530; if ($s -match '^220') { Ok "SMTP Java por el tunel: $s" } else { Falla 'SMTP 2530 no saluda con 220' }
$i = Saludo 1143; if ($i -match '^\* OK') { Ok 'IMAP auxiliar por el tunel: * OK' } else { Falla 'IMAP 1143 no saluda con * OK' }
Info 'el reverso -R 18080 (Ubuntu -> backend) se comprueba en Ubuntu: bash escenarios/01-local/ubuntu/estado.sh'

if ($fallos.Count -gt 0) { Write-Host "`n$($fallos.Count) comprobacion(es) fallaron." -ForegroundColor Red; exit 1 }
Write-Host "`nTODO LO COMPROBADO COINCIDE." -ForegroundColor Green; exit 0
