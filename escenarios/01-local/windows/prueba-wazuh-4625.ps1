<#
.SYNOPSIS
  Genera N fallos de inicio de sesion (evento 4625) CONTROLADOS en este equipo con una cuenta que NO EXISTE: no bloquea ninguna cuenta real (ni la suya).
.DESCRIPTION
  .\escenarios\01-local\windows\prueba-wazuh-4625.ps1 [-Intentos 6]
  Usa `net use \\127.0.0.1\IPC$` con el usuario inexistente 'incidesec-lab-noexiste': Windows registra 4625 (SubStatus 0xC0000064, usuario desconocido) y el agente 001 lo envia a Wazuh
  (regla 60122; 60204 si Wazuh correlaciona). IncideSec crea UN incidente automatico con >= 5 fallos del mismo agente y cuenta/origen en 10 min; con 3 o 4 solo marca la senal como relevante.
  Distingue INTENTOS EJECUTADOS de EVENTOS 4625 REALES: cada intento informa si Windows rechazo las credenciales (error 1326, el que se registra como 4625) u otro resultado que NO genera 4625,
  y al final cuenta los 4625 del registro de Seguridad si el usuario puede leerlo. El incidente NO aparece al instante: el PULL de Wazuh (~30-60 s) importa las senales y el ciclo automatico
  (cada 60 s) las evalua; las primeras senales pueden figurar 'OMITIDA' hasta completar 5 y quedan agrupadas despues en el mismo incidente.
  Verifique con: .\backend\scripts\probar-wazuh-resultado.ps1 -Minutos 15 (espere hasta ~3 min).
#>
param([ValidateRange(1, 20)][int]$Intentos = 6)
$usuario = 'incidesec-lab-noexiste'
if (Get-LocalUser -Name $usuario -ErrorAction SilentlyContinue) { throw "Existe una cuenta local '$usuario': elija otro nombre (esta prueba exige una cuenta INEXISTENTE)." }
$inicio = Get-Date
Write-Host ("Hora de inicio: {0:HH:mm:ss}  ({1} intentos con la cuenta inexistente '{2}')" -f $inicio, $Intentos, $usuario)
$ejecutados = 0; $conRechazo = 0
1..$Intentos | ForEach-Object {
    $salida = (cmd /c "net use \\127.0.0.1\IPC$ /user:$usuario ClaveIncorrecta-$_ 2>&1") -join ' '
    $ejecutados++
    # 1326 = usuario o contrasena incorrectos (queda como 4625). Otro codigo (p. ej. 53 'no se encontro la ruta de red') NO genera 4625.
    $rechazo = $salida -match '1326'
    if ($rechazo) { $conRechazo++ }
    Write-Host ("  intento {0}/{1} -> {2}" -f $_, $Intentos, $(if ($rechazo) { 'rechazo de credenciales (error 1326: debe quedar como 4625)' } else { 'OTRO resultado: ' + $salida.Trim() }))
    Start-Sleep -Seconds 4
}
cmd /c "net use \\127.0.0.1\IPC$ /delete >nul 2>&1"
Write-Host ("`nIntentos ejecutados: {0}; con rechazo de credenciales (1326): {1}" -f $ejecutados, $conRechazo)
# Eventos 4625 REALMENTE registrados por Windows (hace falta poder leer el registro de Seguridad: administrador o 'Lectores del registro de eventos').
try {
    $ev = @(Get-WinEvent -FilterHashtable @{ LogName = 'Security'; Id = 4625; StartTime = $inicio } -ErrorAction Stop | Where-Object { $_.Message -match [regex]::Escape($usuario) })
    Write-Host ("Eventos 4625 de '{0}' en el registro de Seguridad desde {1:HH:mm:ss}: {2}  (esperados: {3}; para un incidente automatico hacen falta >= 5)" -f $usuario, $inicio, $ev.Count, $conRechazo)
} catch {
    Write-Host 'No se pudo leer el registro de Seguridad con este usuario (normal sin permisos): compruebe los 4625 en el Visor de eventos o con probar-wazuh-resultado.ps1.' -ForegroundColor Yellow
}
Write-Host "`nListo. Espere hasta ~3 min y ejecute: .\backend\scripts\probar-wazuh-resultado.ps1 -Minutos 15"
Write-Host 'Si no hay 4625 en el Visor de eventos (Seguridad), la auditoria ''Inicio de sesion: Error'' esta desactivada: no la cambie sin decidirlo (auditpol /get /subcategory:"Logon").'
