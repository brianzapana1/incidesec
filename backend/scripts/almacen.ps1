# Auxiliar (se carga con dot-sourcing desde iniciar.ps1 e iniciar-laboratorio.ps1; no se ejecuta solo).
# Define INCIDESEC_LOGO_DIR e INCIDESEC_EVIDENCIAS_DIR si faltan y valida ambas rutas.
function Preparar-Almacen([string]$RaizScripts, [switch]$SoloVerificar) {
    $repo = $null
    try { $repo = (& git -C $RaizScripts rev-parse --show-toplevel 2>$null | Select-Object -First 1) } catch { }
    if (-not $repo) { $repo = Split-Path (Split-Path $RaizScripts -Parent) -Parent }  # shortcut: sin git se asume repo = padre de backend
    $repo = [IO.Path]::GetFullPath($repo).TrimEnd('\')
    $base = Join-Path $env:LOCALAPPDATA 'IncideSec\almacen'
    $dirs = [ordered]@{ INCIDESEC_LOGO_DIR = (Join-Path $base 'logos'); INCIDESEC_EVIDENCIAS_DIR = (Join-Path $base 'evidencias') }
    $publicas = '\\(wwwroot|public|public_html|htdocs|www|static|inetpub)(\\|$)'
    $origenes = @{}
    foreach ($n in @($dirs.Keys)) {
        $ruta = [Environment]::GetEnvironmentVariable($n)
        $origen = 'variable ya definida'
        if (-not $ruta) { $ruta = $dirs[$n]; $origen = 'por defecto' }
        # Unidad + separador ("C:\..." o "C:/..."), sin expresion regular: "C:" a secas o "C:dir" (relativa a la unidad) se rechazan.
        $conUnidad = $ruta.Length -ge 3 -and [char]::IsLetter($ruta[0]) -and $ruta[1] -eq ':' -and ($ruta[2] -eq '\' -or $ruta[2] -eq '/')
        if (-not $conUnidad -or -not [IO.Path]::IsPathRooted($ruta)) { throw "$n debe ser una ruta absoluta con unidad (valor: '$ruta')." }
        $ruta = [IO.Path]::GetFullPath($ruta).TrimEnd('\')
        if ($ruta -ieq $repo -or $ruta.StartsWith($repo + '\', [StringComparison]::OrdinalIgnoreCase)) { throw "$n ($ruta) esta dentro del repositorio ($repo). Use una ruta fuera de el." }
        if ($ruta -imatch $publicas) { throw "$n ($ruta) parece una carpeta web publica. Use un directorio privado." }
        # Carpetas sincronizadas con la nube (OneDrive): las evidencias privadas y los logos no deben salir del equipo.
        foreach ($od in @($env:OneDrive, $env:OneDriveConsumer, $env:OneDriveCommercial) | Where-Object { $_ }) {
            $odn = [IO.Path]::GetFullPath($od).TrimEnd('\')
            if ($ruta -ieq $odn -or $ruta.StartsWith($odn + '\', [StringComparison]::OrdinalIgnoreCase)) {
                throw "$n ($ruta) esta dentro de OneDrive ($odn): se sincronizaria con la nube. Use una carpeta local (p. ej. %LOCALAPPDATA%\IncideSec\almacen)."
            }
        }
        if (Test-Path -LiteralPath $ruta -PathType Leaf) { throw "$n ($ruta) es un archivo; debe ser un directorio." }
        $dirs[$n] = $ruta
        $origenes[$n] = $origen
    }
    # Distintas ANTES de crear nada.
    if ($dirs.INCIDESEC_LOGO_DIR -ieq $dirs.INCIDESEC_EVIDENCIAS_DIR) { throw 'INCIDESEC_LOGO_DIR e INCIDESEC_EVIDENCIAS_DIR deben ser directorios distintos.' }
    if ($dirs.INCIDESEC_LOGO_DIR.StartsWith($dirs.INCIDESEC_EVIDENCIAS_DIR + '\', [StringComparison]::OrdinalIgnoreCase) -or
        $dirs.INCIDESEC_EVIDENCIAS_DIR.StartsWith($dirs.INCIDESEC_LOGO_DIR + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'INCIDESEC_LOGO_DIR e INCIDESEC_EVIDENCIAS_DIR no pueden estar anidados uno dentro del otro.'
    }
    foreach ($n in $dirs.Keys) {
        $ruta = $dirs[$n]
        if (-not (Test-Path -LiteralPath $ruta -PathType Container)) {
            if ($SoloVerificar) { Write-Host "   $n = $ruta ($($origenes[$n]); NO existe, se creara al arrancar)"; continue }
            [void][IO.Directory]::CreateDirectory($ruta)   # ruta literal (corchetes y comodines sin interpretar)
        }
        if (-not $SoloVerificar) {
            # Escritura efectiva con un archivo de prueba propio (se borra enseguida): detecta permisos insuficientes antes de arrancar.
            $sonda = Join-Path $ruta (".sonda-" + [guid]::NewGuid().ToString('N'))
            try { [IO.File]::WriteAllBytes($sonda, [byte[]]@(0)); Remove-Item -LiteralPath $sonda -Force }
            catch { throw "$n ($ruta) no permite escritura al usuario actual." }
        }
        Write-Host "   $n = $ruta ($($origenes[$n]))"
    }
    foreach ($n in $dirs.Keys) { Set-Item "Env:$n" $dirs[$n] }
}
