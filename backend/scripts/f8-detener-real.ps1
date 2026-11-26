<#
.SYNOPSIS
  Detiene SOLO el backend de laboratorio (8080) y el FastAPI de F8 (8090) que arranco f8-arrancar-real.ps1. Nunca por nombre de proceso:
  busca el proceso que ESCUCHA en cada puerto y lo detiene solo si su linea de ordenes es la esperada; si no coincide, no toca nada.
  No toca PostgreSQL, Ollama, ni otros java/python.
  Uso:  .\scripts\f8-detener-real.ps1 [-Simular]   (-Simular solo muestra que detendria)
#>
param([switch]$Simular)
$ErrorActionPreference = 'Stop'
$objetivos = @(
    @{ Puerto = 8080; Patron = 'backend-[0-9a-f]+\.jar.*--spring\.profiles\.active=test'; Nombre = 'backend lab' },
    @{ Puerto = 8090; Patron = 'uvicorn\s+servicio\.app:app.*--port\s+8090'; Nombre = 'FastAPI F8' }
)
foreach ($o in $objetivos) {
    $c = Get-NetTCPConnection -State Listen -LocalPort $o.Puerto -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $c) { Write-Host "$($o.Nombre): puerto $($o.Puerto) libre"; continue }
    $p = Get-CimInstance Win32_Process -Filter "ProcessId=$($c.OwningProcess)"
    if ($p.CommandLine -notmatch $o.Patron) { Write-Host "$($o.Nombre): el PID $($p.ProcessId) que escucha en $($o.Puerto) NO coincide con lo esperado; no se toca ($($p.Name))" -ForegroundColor Yellow; continue }
    # Solo el proceso que escucha y, si su padre es un lanzador de este mismo arranque (java del mismo JAR / python uvicorn), tambien el padre.
    $ids = @($p.ProcessId)
    $pad = Get-CimInstance Win32_Process -Filter "ProcessId=$($p.ParentProcessId)" -ErrorAction SilentlyContinue
    if ($pad -and $pad.CommandLine -match $o.Patron) { $ids += $pad.ProcessId }
    foreach ($id in $ids) {
        if ($Simular) { Write-Host "$($o.Nombre): detendria el PID $id" } else { Stop-Process -Id $id; Write-Host "$($o.Nombre): PID $id detenido" }
    }
}
