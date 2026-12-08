<#
.SYNOPSIS
  Sonda REAL del clasificador de correo (IA 1) por consola: /v1/estado y /v1/clasificar-correo del FastAPI en marcha. Sin mocks, sin imprimir el token.
.DESCRIPTION
  .\backend\scripts\probar-ia1.ps1 [-Puerto 18091]
  Muestra el modelo EFECTIVAMENTE cargado (version, hash, estado), el modo sombra y, por mensaje: categoria, abstencion, margen, version, hash, latencia y la
  etiqueta esperada. Son mensajes benignos de laboratorio (sin enlaces activos ni captura de credenciales). Una sonda de 10 mensajes NO es validacion estadistica.
#>
param([int]$Puerto = 18091)
$ErrorActionPreference = 'Stop'
$tokenArchivo = Join-Path $env:LOCALAPPDATA 'IncideSec\escenario-real\ia-token.txt'
if (-not (Test-Path $tokenArchivo)) { throw "Falta $tokenArchivo (escenario real no iniciado)." }
$h = @{ 'X-Incidesec-Ia-Token' = (Get-Content $tokenArchivo -Raw).Trim() }
$base = "http://127.0.0.1:$Puerto"
$est = Invoke-RestMethod "$base/v1/estado" -Headers $h -TimeoutSec 10
$cc = $est.clasificador_correo
Write-Host "== Modelo de correo efectivamente cargado" -ForegroundColor Cyan
Write-Host ("   disponible={0} modo={1} version={2}" -f $cc.disponible, $cc.modo, $cc.version_cascada)
foreach ($m in $cc.modelos) { Write-Host ("   modelo={0} sha256={1} estado={2} taxonomia={3}" -f $m.version_modelo, $m.sha256_modelo.Substring(0, 12), $m.estado, $m.version_taxonomia) }
if ($cc.sombra) { Write-Host ("   SOMBRA disponible={0} version={1}" -f $cc.sombra.disponible, $cc.sombra.version) }

$casos = @(
    @{ n = 'legitimo-es-reunion'; esp = 'LEGITIMO'; a = 'Reunion de coordinacion del lunes'; t = 'Hola equipo, les recuerdo que el lunes a las 10:00 tenemos la reunion de coordinacion en la sala 2. Adjunto la agenda en el calendario compartido. Saludos, Maria.' }
    @{ n = 'legitimo-es-factura'; esp = 'LEGITIMO'; a = 'Factura de octubre'; t = 'Estimado cliente, adjuntamos la factura correspondiente a los servicios de octubre. Cualquier consulta quedamos atentos. Atentamente, Administracion.' }
    @{ n = 'legitimo-en-project'; esp = 'LEGITIMO'; a = 'Project status update'; t = 'Hi all, quick update: the migration is on track and the review meeting is moved to Thursday afternoon. Let me know if that works for everyone. Thanks, John.' }
    @{ n = 'spam-en-promo'; esp = 'SPAM'; a = 'LIMITED OFFER!!! 90% OFF'; t = 'Buy now cheap watches and pills, best price guaranteed, limited offer, click here to order, free shipping worldwide, act now and save big money today' }
    @{ n = 'spam-es-promo'; esp = 'SPAM'; a = 'Gana dinero rapido desde casa'; t = 'Oferta unica: gana dinero rapido sin esfuerzo, inversion minima, resultados garantizados. Responde ahora para recibir tu bono gratis y oportunidades exclusivas.' }
    @{ n = 'phishing-es-banco'; esp = 'PHISHING'; a = 'Aviso urgente: su cuenta sera suspendida'; t = 'Estimado cliente, hemos detectado actividad inusual en su cuenta bancaria. Verifique sus datos y confirme su clave en las proximas 24 horas o su cuenta sera bloqueada. Ingrese a la pagina de verificacion del banco.' }
    @{ n = 'phishing-en-account'; esp = 'PHISHING'; a = 'Security alert: verify your account'; t = 'We detected a suspicious sign-in to your account. Confirm your password immediately to avoid permanent suspension of your mailbox. Follow the verification link in this message.' }
    @{ n = 'ambiguo-es-pago'; esp = 'AMBIGUO'; a = 'Pago pendiente'; t = 'Hola, te escribo por el pago pendiente de la semana pasada. Por favor confirmame si ya lo realizaste para actualizar el registro.' }
    @{ n = 'breve-es'; esp = 'AMBIGUO'; a = 'Hola'; t = 'Gracias, recibido.' }
    @{ n = 'ambiguo-en-invoice'; esp = 'AMBIGUO'; a = 'Re: invoice'; t = 'Please see the attached invoice and confirm the bank details are correct before we proceed with the transfer.' }
)
Write-Host "`n== Inferencias reales (POST /v1/clasificar-correo)" -ForegroundColor Cyan
$filas = foreach ($c in $casos) {
    $cuerpo = @{ asunto = $c.a; texto = $c.t; urls = @() } | ConvertTo-Json -Compress
    $cb = [Text.Encoding]::UTF8.GetBytes($cuerpo)
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $r = Invoke-RestMethod "$base/v1/clasificar-correo" -Method Post -Headers $h -ContentType 'application/json; charset=utf-8' -Body $cb -TimeoutSec 30
    $sw.Stop()
    $s = $r.sombra
    [pscustomobject]@{
        caso = $c.n; esperada = $c.esp
        categoria = $(if ($r.categoria) { $r.categoria } else { 'ABSTIENE' })
        margen = $r.margenes.top1_top2; umbral = $r.umbrales.abstencion
        latenciaMs = [int]$sw.ElapsedMilliseconds
        sombra = $(if ($s) { "{0}/{1:N2}" -f $(if ($s.categoria) { $s.categoria } else { 'ABSTIENE' }), $s.margenes.top1_top2 } else { '-' })
    }
}
$filas | Format-Table -AutoSize | Out-String -Width 200 | Write-Host
$det = $filas | Where-Object { $_.esperada -ne 'AMBIGUO' }
$ok = @($det | Where-Object { $_.categoria -eq $_.esperada }).Count
$abs = @($det | Where-Object { $_.categoria -eq 'ABSTIENE' }).Count
Write-Host ("Con etiqueta esperada: {0}/{1} acertados, {2} abstenciones. Sonda de {3} mensajes: NO es validacion estadistica." -f $ok, $det.Count, $abs, $casos.Count)
