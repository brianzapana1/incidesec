<#
.SYNOPSIS
  Claves de MFA (TOTP) del LABORATORIO: genera una sola vez, guarda cifradas con DPAPI y las carga solo en el proceso del backend.

.DESCRIPTION
  .\scripts\mfa-lab.ps1 Cargar            Crea las claves si NO existen (nunca las regenera) y las deja en variables de ESTE proceso.
                                          Lo invoca iniciar.ps1 lab -Totp; no hace falta ejecutarlo a mano.
  .\scripts\mfa-lab.ps1 Estado            Dice si existen y muestra una huella corta (no el valor).
  .\scripts\mfa-lab.ps1 Exportar -Ruta X  Copia de respaldo cifrada con una frase de paso (fuera del repo y de OneDrive).
  .\scripts\mfa-lab.ps1 Importar -Ruta X  Restaura una copia (si ya existen claves exige -Confirmo).
  .\scripts\mfa-lab.ps1 Olvidar -Confirmo Borra las claves. Los factores TOTP ya inscritos dejan de poder verificarse.

  Archivos: %LOCALAPPDATA%\IncideSec\mfa-secret.key y mfa-totp.key (DPAPI: solo los descifra TU usuario en ESTE equipo).
  Jamas se imprime, registra ni versiona un valor. INCIDESEC_MFA_SECRET (HMAC de codigos) e INCIDESEC_MFA_TOTP_KEY (AES-256 de las
  semillas TOTP) son Base64 de 32 bytes aleatorios y distintos entre si. Esto NO activa mfaObligatorio (politica por organizacion).
#>
param(
    [Parameter(Mandatory, Position = 0)][ValidateSet('Cargar', 'Estado', 'Exportar', 'Importar', 'Olvidar')][string]$Accion,
    [string]$Ruta,
    [switch]$Confirmo,
    [securestring]$Frase   # solo para pruebas automatizadas; en uso normal la frase se pide oculta
)
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:LOCALAPPDATA 'IncideSec'
$archSecret = Join-Path $dir 'mfa-secret.key'
$archTotp = Join-Path $dir 'mfa-totp.key'
$backend = Split-Path $PSScriptRoot -Parent

function A-Texto([securestring]$s) {
    $p = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($p) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($p) }
}
function Nueva-Clave {
    $b = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($b) } finally { $rng.Dispose() }
    [Convert]::ToBase64String($b)
}
function Huella([string]$valor) {
    $h = [Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($valor))
    (($h | Select-Object -First 6 | ForEach-Object { $_.ToString('x2') }) -join '')
}
function Valida([string]$valor, [string]$nombre) {
    try { $b = [Convert]::FromBase64String($valor) } catch { throw "$nombre no es Base64 valido." }
    if ($b.Length -ne 32) { throw "$nombre debe decodificar a exactamente 32 bytes." }
}
function Guardar([string]$archivo, [string]$valor) {
    New-Item -ItemType Directory -Force $dir | Out-Null
    ConvertTo-SecureString $valor -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -Path $archivo -Encoding ASCII
}
function Leer([string]$archivo) {
    try { A-Texto ((Get-Content $archivo -Raw).Trim() | ConvertTo-SecureString) }
    catch { throw "No se pudo descifrar $archivo (otro usuario o equipo de Windows). Use Importar con una copia o Olvidar -Confirmo." }
}
# Una ruta de copia no puede estar en el repositorio ni en una carpeta sincronizada con la nube.
function Ruta-Segura([string]$ruta) {
    if (-not $ruta) { throw 'Indique -Ruta (archivo fuera del repositorio y de OneDrive).' }
    $conUnidad = $ruta.Length -ge 3 -and [char]::IsLetter($ruta[0]) -and $ruta[1] -eq ':' -and ($ruta[2] -eq '\' -or $ruta[2] -eq '/')
    if (-not $conUnidad) { throw "La ruta debe ser absoluta con unidad (valor: '$ruta')." }
    $r = [IO.Path]::GetFullPath($ruta)
    $repo = $null
    try { $repo = (& git -C $PSScriptRoot rev-parse --show-toplevel 2>$null | Select-Object -First 1) } catch { }
    if (-not $repo) { $repo = Split-Path $backend -Parent }
    $repo = [IO.Path]::GetFullPath($repo).TrimEnd('\')
    if ($r.StartsWith($repo + '\', [StringComparison]::OrdinalIgnoreCase)) { throw "La ruta esta dentro del repositorio ($repo)." }
    foreach ($od in @($env:OneDrive, $env:OneDriveConsumer, $env:OneDriveCommercial) | Where-Object { $_ }) {
        $odn = [IO.Path]::GetFullPath($od).TrimEnd('\')
        if ($r.StartsWith($odn + '\', [StringComparison]::OrdinalIgnoreCase)) { throw "La ruta esta dentro de OneDrive ($odn): se sincronizaria con la nube." }
    }
    return $r
}
# 64 bytes derivados de la frase: los 32 primeros cifran (AES), los 32 ultimos autentican (HMAC-SHA256). PBKDF2-HMAC-SHA256, 600000 iteraciones.
function Claves-Desde-Frase([securestring]$frase, [byte[]]$sal) {
    $kdf = [Security.Cryptography.Rfc2898DeriveBytes]::new((A-Texto $frase), $sal, 600000, [Security.Cryptography.HashAlgorithmName]::SHA256)
    try { $kdf.GetBytes(64) } finally { $kdf.Dispose() }
}
function Mac-De([byte[]]$claveMac, [string]$sal64, [string]$cifrado) {
    $h = [Security.Cryptography.HMACSHA256]::new($claveMac)
    try { [Convert]::ToBase64String($h.ComputeHash([Text.Encoding]::UTF8.GetBytes($sal64 + "`n" + $cifrado))) } finally { $h.Dispose() }
}
function Iguales-Constante([string]$a, [string]$b) {
    $x = [Text.Encoding]::UTF8.GetBytes($a); $y = [Text.Encoding]::UTF8.GetBytes($b)
    $d = $x.Length -bxor $y.Length
    for ($i = 0; $i -lt [Math]::Min($x.Length, $y.Length); $i++) { $d = $d -bor ($x[$i] -bxor $y[$i]) }
    return ($d -eq 0)
}
# La frase se pide oculta; -Frase (SecureString) existe solo para pruebas automatizadas.
function Frase-De([string]$mensaje, [switch]$Repetir) {
    if ($Frase) { return $Frase }
    $f1 = Read-Host $mensaje -AsSecureString
    if ($Repetir) {
        $f2 = Read-Host 'Repita la frase de paso' -AsSecureString
        if ((A-Texto $f1) -cne (A-Texto $f2)) { throw 'Las frases no coinciden.' }
    }
    return $f1
}

switch ($Accion) {
    'Cargar' {
        $haySecret = Test-Path $archSecret; $hayTotp = Test-Path $archTotp
        if ($haySecret -xor $hayTotp) {
            throw "Solo existe una de las dos claves en $dir. NO se regeneran (se perderian factores inscritos). Restaure con 'Importar' o borre ambas con 'Olvidar -Confirmo'."
        }
        if (-not $haySecret) {
            # Exclusion mutua: dos ejecuciones simultaneas no pueden dejar un par mezclado. Se vuelve a comprobar dentro del cerrojo.
            $mx = [Threading.Mutex]::new($false, 'Local\IncideSecMfaLab')
            [void]$mx.WaitOne()
            try {
                if (-not ((Test-Path $archSecret) -or (Test-Path $archTotp))) {
                    do { $s = Nueva-Clave; $t = Nueva-Clave } while ($s -ceq $t)
                    Guardar $archSecret $s
                    Guardar $archTotp $t
                    Write-Host "   MFA lab: claves generadas una sola vez y guardadas cifradas (DPAPI) en $dir"
                    Write-Host '   IMPORTANTE: haga una copia de respaldo: .\scripts\mfa-lab.ps1 Exportar -Ruta <archivo fuera de OneDrive>'
                }
            } finally { $mx.ReleaseMutex(); $mx.Dispose() }
        } else { Write-Host '   MFA lab: claves existentes (no se regeneran)' }
        $s = Leer $archSecret; $t = Leer $archTotp
        Valida $s 'INCIDESEC_MFA_SECRET'; Valida $t 'INCIDESEC_MFA_TOTP_KEY'
        if ($s -ceq $t) { throw 'Las dos claves son iguales: restaure una copia valida o borre ambas con Olvidar -Confirmo.' }
        $env:INCIDESEC_MFA_SECRET = $s
        $env:INCIDESEC_MFA_TOTP_KEY = $t
        Write-Host '   claves MFA cargadas SOLO en este proceso; nada se imprime'
    }
    'Estado' {
        foreach ($par in @(@('INCIDESEC_MFA_SECRET', $archSecret), @('INCIDESEC_MFA_TOTP_KEY', $archTotp))) {
            if (Test-Path $par[1]) {
                $f = Huella (Leer $par[1])
                Write-Host ("{0,-24} existe   huella={1}   modificada={2:yyyy-MM-dd HH:mm}" -f $par[0], $f, (Get-Item $par[1]).LastWriteTime)
            } else { Write-Host ("{0,-24} NO existe" -f $par[0]) }
        }
    }
    'Exportar' {
        $r = Ruta-Segura $Ruta
        if (-not ((Test-Path $archSecret) -and (Test-Path $archTotp))) { throw 'No hay claves que exportar.' }
        if (Test-Path $r) { throw "$r ya existe: no se sobrescribe." }
        $f1 = Frase-De 'Frase de paso para la copia (14+ caracteres)' -Repetir
        if ((A-Texto $f1).Length -lt 14) { throw 'La frase debe tener al menos 14 caracteres.' }
        $sal = New-Object byte[] 16
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create(); try { $rng.GetBytes($sal) } finally { $rng.Dispose() }
        $k = Claves-Desde-Frase $f1 $sal
        $carga = ConvertTo-SecureString ((Leer $archSecret) + '|' + (Leer $archTotp)) -AsPlainText -Force
        $cif = $carga | ConvertFrom-SecureString -Key ([byte[]]$k[0..31])
        $sal64 = [Convert]::ToBase64String($sal)
        $mac = Mac-De ([byte[]]$k[32..63]) $sal64 $cif   # cifrar-y-autenticar: una copia alterada se rechaza antes de descifrar
        New-Item -ItemType Directory -Force (Split-Path $r -Parent) | Out-Null
        Set-Content -Path $r -Value @('INCIDESEC-MFA-BACKUP-V2', $sal64, $cif, $mac) -Encoding ASCII
        Write-Host "   copia cifrada y autenticada escrita en $r (sin la frase de paso no se puede recuperar; guardela aparte)"
    }
    'Importar' {
        $r = Ruta-Segura $Ruta
        if (-not (Test-Path $r)) { throw "No existe $r." }
        if (((Test-Path $archSecret) -or (Test-Path $archTotp)) -and -not $Confirmo) {
            throw 'Ya existen claves: importar las reemplaza. Repita con -Confirmo solo si es lo que quiere (los factores inscritos con las claves actuales dejaran de verificarse).'
        }
        $l = Get-Content $r
        if ($l.Count -lt 4 -or $l[0] -cne 'INCIDESEC-MFA-BACKUP-V2') { throw 'Formato de copia no reconocido (se espera INCIDESEC-MFA-BACKUP-V2).' }
        $f1 = Frase-De 'Frase de paso de la copia'
        try { $k = Claves-Desde-Frase $f1 ([Convert]::FromBase64String($l[1])) } catch { throw 'Copia danada.' }
        # Primero se verifica la autenticidad: frase incorrecta o copia alterada fallan igual, sin descifrar nada.
        if (-not (Iguales-Constante (Mac-De ([byte[]]$k[32..63]) $l[1] $l[2]) $l[3])) { throw 'Frase de paso incorrecta o copia alterada.' }
        try { $texto = A-Texto ($l[2] | ConvertTo-SecureString -Key ([byte[]]$k[0..31])) } catch { throw 'Copia danada.' }
        $p = $texto.Split('|')
        if ($p.Count -ne 2) { throw 'Copia danada.' }
        Valida $p[0] 'INCIDESEC_MFA_SECRET'; Valida $p[1] 'INCIDESEC_MFA_TOTP_KEY'
        if ($p[0] -ceq $p[1]) { throw 'Copia invalida (claves iguales).' }
        Guardar $archSecret $p[0]; Guardar $archTotp $p[1]
        Write-Host '   claves restauradas y cifradas con DPAPI para este usuario'
    }
    'Olvidar' {
        if (-not $Confirmo) { throw 'Borrar las claves deja inservibles los factores TOTP ya inscritos (hay que restablecerlos desde Administracion). Repita con -Confirmo.' }
        Remove-Item $archSecret, $archTotp -ErrorAction SilentlyContinue
        Write-Host '   claves MFA borradas. Si habia factores TOTP inscritos, restablezcalos (administrador) o restaure una copia con Importar.'
    }
}
