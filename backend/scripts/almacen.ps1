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
    foreach ($n in @($dirs.Keys)) {
        $ruta = [Environment]::GetEnvironmentVariable($n)
        $origen = 'variable ya definida'
        if (-not $ruta) { $ruta = $dirs[$n]; $origen = 'por defecto' }
        if (-not [IO.Path]::IsPathRooted($ruta) -or $ruta -notmatch '^[A-Za-z]:\') { throw "$n debe ser una ruta absoluta con unidad (valor: '$ruta')." }
        $ruta = [IO.Path]::GetFullPath($ruta).TrimEnd('\')
        if ($ruta -ieq $repo -or $ruta.StartsWith($repo + '\', [StringComparison]::OrdinalIgnoreCase)) { throw "$n ($ruta) esta dentro del repositorio ($repo). Use una ruta fuera de el." }
        if ($ruta -imatch $publicas) { throw "$n ($ruta) parece una carpeta web publica. Use un directorio privado." }
        $dirs[$n] = $ruta
        if (-not (Test-Path -LiteralPath $ruta -PathType Container)) {
            if ($SoloVerificar) { Write-Host "   $n = $ruta ($origen; NO existe, se creara al arrancar)" ; continue }
            New-Item -ItemType Directory -Force $ruta | Out-Null
        }
        Write-Host "   $n = $ruta ($origen)"
    }
    if ($dirs.INCIDESEC_LOGO_DIR -ieq $dirs.INCIDESEC_EVIDENCIAS_DIR) { throw 'INCIDESEC_LOGO_DIR e INCIDESEC_EVIDENCIAS_DIR deben ser directorios distintos.' }
    foreach ($n in $dirs.Keys) { Set-Item "Env:$n" $dirs[$n] }
}
