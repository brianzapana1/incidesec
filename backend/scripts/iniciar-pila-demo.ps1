<#
.SYNOPSIS
  Relanza la pila principal (FastAPI 8090 + Spring 8080 contra Incidesec_test) para la demostracion con los origenes EXACTOS del navegador permitidos y cookie Secure.

.DESCRIPTION
  Desde backend\:  .\scripts\iniciar-pila-demo.ps1 [-ModeloCorreo cascada|multiclase|multiclase-3b]      (por defecto multiclase)
  Envuelve f8-arrancar-real.ps1 (no duplica su logica; esa a su vez usa iniciar.ps1 lab con secretos DPAPI) y fija solo variables NO secretas:
    INCIDESEC_CORS_ORIGINS        = http://localhost:5174,https://app.mayecy.com   (lista blanca exacta, sin comodines)
    INCIDESEC_SESION_COOKIE_SECURE = true, INCIDESEC_SESION_MODO_LOCAL = false      (la cookie viaja solo por canal seguro; http://localhost cuenta como seguro en los navegadores)
  Siguen vigentes CSRF, comprobacion de origen en cookie, MFA TOTP y todas las protecciones. No arranca Caddy ni cloudflared (ya corren) ni incidesec_staging.
  Debe ejecutarse con 8080 y 8090 libres. Pensado para lanzarse desacoplado:  Start-Process powershell -WindowStyle Hidden -ArgumentList '-NoProfile','-File','.\scripts\iniciar-pila-demo.ps1'
#>
param([ValidateSet('cascada', 'multiclase', 'multiclase-3b')][string]$ModeloCorreo = 'multiclase')
$ErrorActionPreference = 'Stop'
$env:INCIDESEC_CORS_ORIGINS = 'http://localhost:5174,https://app.mayecy.com'
$env:INCIDESEC_SESION_COOKIE_SECURE = 'true'
$env:INCIDESEC_SESION_MODO_LOCAL = 'false'
try { & (Join-Path $PSScriptRoot 'f8-arrancar-real.ps1') -ModeloCorreo $ModeloCorreo }
finally { Remove-Item Env:INCIDESEC_CORS_ORIGINS, Env:INCIDESEC_SESION_COOKIE_SECURE, Env:INCIDESEC_SESION_MODO_LOCAL -ErrorAction SilentlyContinue }
