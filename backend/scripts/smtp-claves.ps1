<#
  Biblioteca (dot-sourcing): guarda y lee las tres claves del gateway SMTP Java (INGESTA, POLITICAS, ORDENES) cifradas con DPAPI de Windows.
  - Archivo: %LOCALAPPDATA%\IncideSec\escenario-real\smtp-claves.dpapi (fuera del repositorio; solo lo descifra ESTE usuario en ESTE equipo). INCIDESEC_SMTP_CLAVES_ARCHIVO lo sustituye (pruebas).
  - Nunca imprime una clave. Valida el formato antes de guardar. Las claves viajan al proceso SMTP solo como variables de entorno de ese proceso.
  - Contrato con smtp/: INCIDESEC_SMTP_CLAVE_INGESTA, INCIDESEC_SMTP_CLAVE_POLITICAS, INCIDESEC_SMTP_CLAVE_ORDENES (ver escenario-real.ps1).
#>
$script:AMBITOS_SMTP = 'INGESTA', 'POLITICAS', 'ORDENES'
function Ruta-ClavesSmtp {
    if ($env:INCIDESEC_SMTP_CLAVES_ARCHIVO) { return $env:INCIDESEC_SMTP_CLAVES_ARCHIVO }
    Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real\smtp-claves.dpapi'
}
function Guardar-ClavesSmtp([hashtable]$claves) {
    foreach ($a in $script:AMBITOS_SMTP) {
        if (-not $claves[$a] -or [string]$claves[$a] -cnotmatch '^[A-Za-z0-9._~+-]{16,200}$') { throw "clave $a ausente o con formato inesperado: no se guarda nada." }
    }
    $ruta = Ruta-ClavesSmtp; New-Item -ItemType Directory -Force (Split-Path $ruta) | Out-Null
    $json = @{ INGESTA = [string]$claves.INGESTA; POLITICAS = [string]$claves.POLITICAS; ORDENES = [string]$claves.ORDENES } | ConvertTo-Json -Compress
    ConvertTo-SecureString $json -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $ruta -Encoding ASCII
    & icacls.exe $ruta /inheritance:r /grant:r "$($env:USERNAME):(R,W)" *> $null
}
function Existen-ClavesSmtp { Test-Path (Ruta-ClavesSmtp) }
function Leer-ClavesSmtp {
    $ruta = Ruta-ClavesSmtp
    if (-not (Test-Path $ruta)) { throw "No hay claves SMTP guardadas ($ruta). Emitalas con .\scripts\smtp-java.ps1 Emitir -Confirmo." }
    try { $s = (Get-Content $ruta -Raw).Trim() | ConvertTo-SecureString; $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s) }
    catch { throw "No se pudo descifrar $ruta (otro usuario o equipo): emita claves nuevas." }
    try { $j = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) | ConvertFrom-Json } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
    $r = @{}; foreach ($a in $script:AMBITOS_SMTP) { $r[$a] = [string]$j.$a }; $r
}
