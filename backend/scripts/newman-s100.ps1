<#
.SYNOPSIS
  Newman aislado en DOS configuraciones compatibles (S100). Reutiliza newman-aislado.ps1 (base desechable, JAR y puerto propios; NO toca Incidesec_test, la principal ni procesos ajenos).
.DESCRIPTION
  A (sin TOTP): todas las carpetas excepto 8f (exige TOTP disponible), la obsoleta «8. Segundo factor» y 8m-Plataforma (exige SUPERADMIN, token de invitacion «a mano» y Mailpit).
     Las aserciones «MFA no disponible» de 8e/8f solo son validas SIN TOTP: por eso van en esta configuracion.
  B (sin TOTP): carpeta 1 (inicia sesion) + 8f. Newman NO puede generar codigos TOTP (variable manual codigoTotp): los flujos con codigo los cubren
     Playwright e2e/mfa-totp.spec.ts (con Vite propio: newman-aislado.ps1 -SinNewman -Playwright 'e2e/mfa-totp.spec.ts') y MfaFuncionalIT; aqui solo se validan las respuestas con MFA NO disponible.
  Uso:  . .\backend\scripts\entorno-pruebas.ps1 ; .\backend\scripts\newman-s100.ps1 [-Config A|B|AB]
#>
param([ValidateSet('A', 'B', 'AB')][string]$Config = 'AB')
$ErrorActionPreference = 'Stop'
$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$col = Get-Content -Raw -Encoding UTF8 (Join-Path $repo 'backend\postman\IncideSec.postman_collection.json') | ConvertFrom-Json
$todas = @($col.item | ForEach-Object { $_.name })
$f8f = @($todas | Where-Object { $_ -like '8f. MFA TOTP*' -or $_ -like '1. Autenticacion*' })   # 8f necesita la sesion que crea la carpeta 1
$excluidas = @($todas | Where-Object { $_ -like '8f. MFA TOTP*' -or $_ -like '8. Segundo factor*' -or $_ -like '8m. Plataforma*' })
$a = @($todas | Where-Object { $excluidas -notcontains $_ })
if ($Config -match 'A') { Write-Host "== Config A: $($a.Count) carpetas (sin 8f, sin obsoleta, sin Plataforma)"; & (Join-Path $PSScriptRoot 'newman-aislado.ps1') -IA -Carpetas $a }   # -IA: las carpetas 8k/8l necesitan el servicio IA aislado (sin el responden 503 IA_DESHABILITADA)
if ($Config -match 'B') { Write-Host "== Config B: sin TOTP, carpetas 1 + 8f"; & (Join-Path $PSScriptRoot 'newman-aislado.ps1') -Carpetas $f8f }
