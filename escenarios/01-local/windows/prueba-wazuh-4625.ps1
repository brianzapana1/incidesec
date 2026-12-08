<#
.SYNOPSIS
  Genera N fallos de inicio de sesion (evento 4625) CONTROLADOS en este equipo con una cuenta que NO EXISTE: no bloquea ninguna cuenta real (ni la suya).
.DESCRIPTION
  .\escenarios\01-local\windows\prueba-wazuh-4625.ps1 [-Intentos 6]
  Usa `net use \\127.0.0.1\IPC$` con el usuario inexistente «incidesec-lab-noexiste»: Windows registra 4625 (SubStatus 0xC0000064, usuario desconocido) y el agente 001 lo envia a Wazuh
  (regla 60122; 60204 si Wazuh correlaciona). IncideSec crea UN incidente automatico con >= 5 fallos del mismo agente y cuenta/origen en 10 min; con 3 o 4 solo marca la senal como relevante.
  No toca cuentas, politicas ni Defender. Verifique con: .\backend\scripts\probar-wazuh-resultado.ps1 (espere el PULL: hasta ~3 min).
#>
param([ValidateRange(1, 20)][int]$Intentos = 6)
$usuario = 'incidesec-lab-noexiste'
if (Get-LocalUser -Name $usuario -ErrorAction SilentlyContinue) { throw "Existe una cuenta local '$usuario': elija otro nombre (esta prueba exige una cuenta INEXISTENTE)." }
Write-Host ("Hora de inicio: {0:HH:mm:ss}  ({1} intentos con la cuenta inexistente '{2}')" -f (Get-Date), $Intentos, $usuario)
1..$Intentos | ForEach-Object {
    cmd /c "net use \\127.0.0.1\IPC$ /user:$usuario ClaveIncorrecta-$_ >nul 2>&1"
    Write-Host ("  intento {0}/{1} -> fallo esperado" -f $_, $Intentos)
    Start-Sleep -Seconds 4
}
cmd /c "net use \\127.0.0.1\IPC$ /delete >nul 2>&1"
Write-Host "`nListo. Espere hasta ~3 min y ejecute: .\backend\scripts\probar-wazuh-resultado.ps1 -Minutos 15"
Write-Host 'Si no hay 4625 en el Visor de eventos (Seguridad), la auditoria «Inicio de sesion: Error» esta desactivada: no la cambie sin decidirlo (auditpol /get /subcategory:"Logon").'
