# Pruebas del validador de almacen privado (almacen.ps1). NO arranca el servidor ni toca la base.
# Usa carpetas temporales propias (se crean y se borran SOLO bajo $env:TEMP\incidesec-prueba-almacen-*).
# Uso: powershell -NoProfile -File .\scripts\probar-almacen.ps1
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'almacen.ps1')
$raiz = Join-Path $env:TEMP ("incidesec-prueba-almacen-" + [guid]::NewGuid().ToString('N').Substring(0, 8))
$fallos = 0
function Caso([string]$nombre, [string]$logo, [string]$evid, [bool]$debeFallar, [string]$fragmento = '', [switch]$SoloVerificar) {
    $logoPrev = $env:INCIDESEC_LOGO_DIR; $evidPrev = $env:INCIDESEC_EVIDENCIAS_DIR
    $env:INCIDESEC_LOGO_DIR = $logo; $env:INCIDESEC_EVIDENCIAS_DIR = $evid
    $error_ = $null
    try { Preparar-Almacen $PSScriptRoot -SoloVerificar:$SoloVerificar *> $null } catch { $error_ = $_.Exception.Message }
    $env:INCIDESEC_LOGO_DIR = $logoPrev; $env:INCIDESEC_EVIDENCIAS_DIR = $evidPrev
    $ok = if ($debeFallar) { $null -ne $error_ -and $error_ -like "*$fragmento*" } else { $null -eq $error_ }
    $estado = if ($ok) { 'OK ' } else { 'FALLA' }
    if (-not $ok) { $script:fallos++ }
    Write-Host ("{0} {1}{2}" -f $estado, $nombre, $(if (-not $ok) { "  (error: $error_)" } else { '' }))
}
try {
    $a = Join-Path $raiz 'logos'; $b = Join-Path $raiz 'evidencias'
    Caso 'rutas absolutas validas (fuera del repo, distintas)' $a $b $false
    Caso 'las carpetas se crearon' $a $b $false
    if (-not ((Test-Path $a -PathType Container) -and (Test-Path $b -PathType Container))) { Write-Host 'FALLA no se crearon las carpetas'; $fallos++ }
    Caso 'barra normal "C:/..." es valida' ($a.Replace('\', '/')) ($b.Replace('\', '/')) $false
    Caso 'ruta inexistente con -SoloVerificar no se crea' (Join-Path $raiz 'nueva1') (Join-Path $raiz 'nueva2') $false -SoloVerificar
    if (Test-Path (Join-Path $raiz 'nueva1')) { Write-Host 'FALLA -SoloVerificar creo la carpeta'; $fallos++ } else { Write-Host 'OK  -SoloVerificar no crea carpetas' }
    Caso 'relativa rechazada' 'logos' $b $true 'ruta absoluta'
    Caso 'relativa con .. rechazada' '..\logos' $b $true 'ruta absoluta'
    Caso 'unidad sin separador "C:logos" rechazada' 'C:logos' $b $true 'ruta absoluta'
    Caso 'solo unidad "C:" rechazada' 'C:' $b $true 'ruta absoluta'
    Caso 'UNC rechazada' '\\servidor\recurso\logos' $b $true 'ruta absoluta'
    $repo = (& git -C $PSScriptRoot rev-parse --show-toplevel 2>$null | Select-Object -First 1)
    Caso 'dentro del repositorio rechazada' (Join-Path $repo 'logos-privados') $b $true 'dentro del repositorio'
    Caso 'la raiz del repositorio rechazada' $repo $b $true 'dentro del repositorio'
    Caso 'carpeta publica wwwroot rechazada' (Join-Path $raiz 'wwwroot\logos') $b $true 'carpeta web publica'
    Caso 'carpeta publica public rechazada' $a (Join-Path $raiz 'public') $true 'carpeta web publica'
    Caso 'carpeta publica inetpub rechazada' 'C:\inetpub\logos' $b $true 'carpeta web publica'
    Caso 'nombre parecido a publico NO se rechaza (staticfiles)' (Join-Path $raiz 'staticfiles\l') (Join-Path $raiz 'staticfiles\e') $false
    if ($env:OneDrive) { Caso 'dentro de OneDrive rechazada (se sincronizaria con la nube)' (Join-Path $env:OneDrive 'logos-privados') $b $true 'OneDrive' }
    Caso 'carpetas anidadas rechazadas' (Join-Path $raiz 'a') (Join-Path $raiz 'a\b') $true 'anidados'
    Caso 'nombre con corchetes se trata como literal' (Join-Path $raiz 'con[corchetes]\l') (Join-Path $raiz 'con[corchetes]\e') $false
    Caso 'logos y evidencias iguales rechazadas' $a $a $true 'distintos'
    Caso 'misma ruta con distinta forma rechazada' $a ($a.ToUpper() + '\') $true 'distintos'
    # Un archivo en lugar de directorio
    $archivo = Join-Path $raiz 'archivo.txt'; Set-Content -LiteralPath $archivo -Value 'x'
    Caso 'ruta que es un archivo rechazada' $archivo $b $true 'directorio'
} finally {
    if ($raiz -like (Join-Path $env:TEMP 'incidesec-prueba-almacen-*') -and (Test-Path -LiteralPath $raiz)) { Remove-Item -LiteralPath $raiz -Recurse -Force }
}
if ($fallos -gt 0) { Write-Host "`n$fallos caso(s) con FALLA"; exit 1 }
Write-Host "`nTodos los casos pasaron"
