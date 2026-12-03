<#
.SYNOPSIS
  Copia a archivos .eml, para abrirlos en Thunderbird, SOLO los mensajes ENTREGADOS al buzon (Maildir new\ y cur\) del escenario real.

.DESCRIPTION
  Desde backend\:   .\scripts\exportar-eml.ps1 [-Buzon buzon@lab.invalid] [-Destino <carpeta>] [-Abrir]
  - Es una COPIA de archivos: NO es sincronizacion IMAP ni un servidor de correo. Para ver mensajes nuevos hay que volver a ejecutarlo (es idempotente).
  - Solo lee buzones\<buzon>\{new,cur}: la cuarentena y la cola privada del SMTP (cola\) nunca se tocan, asi que un mensaje retenido no aparece hasta que se libera y se
    entrega, y uno bloqueado no aparece nunca.
  - Los originales no se modifican (Copy-Item y SHA-256 de cada copia contra su original; si difiere, se borra la copia y se avisa).
  - La carpeta de destino por defecto es <Documentos>\IncideSec-EML\<buzon>; no puede estar dentro del escenario (buzones\ ni cola\).
  - -Abrir: abre la carpeta en el Explorador y, si Thunderbird esta instalado en una ruta habitual, abre el mensaje mas reciente con `thunderbird -file`.
    En Thunderbird tambien sirve Archivo > Abrir > Mensaje guardado... o arrastrar los .eml a una carpeta local.
#>
param([string]$Buzon = 'buzon@lab.invalid', [string]$Destino, [switch]$Abrir)
$ErrorActionPreference = 'Stop'
if ($Buzon -cnotmatch '^[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+$') { throw 'Buzon invalido (se espera usuario@dominio, sin rutas).' }
$escenario = Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real'
$buzones = Join-Path $escenario 'buzones'
$origen = Join-Path $buzones $Buzon
if (-not (Test-Path $origen)) { throw "No existe el buzon $Buzon en $buzones (¿esta levantado el escenario?)." }
if (-not $Destino) { $Destino = Join-Path ([Environment]::GetFolderPath('MyDocuments')) "IncideSec-EML\$Buzon" }
$destFull = [IO.Path]::GetFullPath($Destino)
foreach ($vedado in $escenario, $env:LOCALAPPDATA) { if ($destFull.StartsWith([IO.Path]::GetFullPath($vedado), [StringComparison]::OrdinalIgnoreCase)) { throw "El destino no puede estar dentro de $vedado (use una carpeta de Documentos)." } }
New-Item -ItemType Directory -Force $destFull | Out-Null

$copiados = 0; $yaEstaban = 0; $fallidos = 0
foreach ($sub in 'new', 'cur') {
    $dir = Join-Path $origen $sub
    if (-not (Test-Path $dir)) { continue }
    foreach ($f in Get-ChildItem $dir -File | Sort-Object LastWriteTime) {
        $nombre = ($f.Name -replace '[^A-Za-z0-9._-]', '_') -replace '\.incidesec$', ''
        $dest = Join-Path $destFull ($nombre + '.eml')
        if (Test-Path $dest) { $yaEstaban++; continue }
        Copy-Item -LiteralPath $f.FullName -Destination $dest
        if ((Get-FileHash $f.FullName -Algorithm SHA256).Hash -ne (Get-FileHash $dest -Algorithm SHA256).Hash) { Remove-Item $dest; $fallidos++; Write-Warning "copia distinta del original, descartada: $($f.Name)"; continue }
        (Get-Item $dest).LastWriteTime = $f.LastWriteTime
        $copiados++
    }
}
Write-Host "Buzon $Buzon -> $destFull : $copiados copiados, $yaEstaban ya estaban, $fallidos fallidos (copias verificadas por SHA-256; originales intactos)."
if ($Abrir) {
    Start-Process explorer.exe $destFull
    $tb = @("$env:ProgramFiles\Mozilla Thunderbird\thunderbird.exe", "${env:ProgramFiles(x86)}\Mozilla Thunderbird\thunderbird.exe", "$env:LOCALAPPDATA\Programs\Thunderbird\thunderbird.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
    $ultimo = Get-ChildItem $destFull -Filter *.eml | Sort-Object LastWriteTime | Select-Object -Last 1
    if ($tb -and $ultimo) { Start-Process $tb -ArgumentList '-file', "`"$($ultimo.FullName)`"" } else { Write-Host 'Thunderbird no se encontro en las rutas habituales: abra los .eml desde el Explorador o desde Thunderbird (Archivo > Abrir > Mensaje guardado).' }
}
