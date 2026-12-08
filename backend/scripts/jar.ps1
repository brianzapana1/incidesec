# Funciones compartidas (dot-sourcing desde iniciar-laboratorio.ps1 y probar-arranque.ps1; no se ejecuta solo):
# validar que el JAR sea un JAR EJECUTABLE de Spring Boot, reconstruirlo con Maven si hace falta y confirmar que el servidor
# arranco DE VERDAD (proceso vivo + respuesta HTTP de IncideSec), sin anunciar exito antes de tiempo.

$script:MainClassBoot = 'org.springframework.boot.loader.launch.JarLauncher'
$script:StartClass = 'com.incidesec.backend.BackendApplication'

<# Devuelve $null si el JAR es ejecutable, o el MOTIVO por el que no lo es. Un JAR ordinario (maven-jar-plugin) no tiene Main-Class,
   BOOT-INF/classes ni BOOT-INF/lib: eso es lo que deja un `mvn package` interrumpido antes de spring-boot:repackage. #>
function Test-JarEjecutable([string]$Jar) {
    if (-not (Test-Path -LiteralPath $Jar -PathType Leaf)) { return "no existe: $Jar" }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = $null
    try {
        try { $zip = [IO.Compression.ZipFile]::OpenRead($Jar) } catch { return 'no es un archivo JAR/ZIP valido (¿escritura interrumpida?)' }
        $entrada = $zip.GetEntry('META-INF/MANIFEST.MF')
        if (-not $entrada) { return 'sin META-INF/MANIFEST.MF' }
        $lector = New-Object IO.StreamReader($entrada.Open())
        try { $manifiesto = $lector.ReadToEnd() } finally { $lector.Dispose() }
        $main = [regex]::Match($manifiesto, '(?m)^Main-Class:\s*(\S+)').Groups[1].Value
        $inicio = [regex]::Match($manifiesto, '(?m)^Start-Class:\s*(\S+)').Groups[1].Value
        if (-not $main) { return 'el manifiesto no tiene Main-Class: es un JAR ordinario (falta spring-boot:repackage)' }
        if ($main -ne $script:MainClassBoot) { return "Main-Class inesperada ($main); se esperaba $script:MainClassBoot" }
        if ($inicio -ne $script:StartClass) { return "Start-Class inesperada ('$inicio'); se esperaba $script:StartClass" }
        $nombres = $zip.Entries | ForEach-Object { $_.FullName }
        if ($nombres -notcontains ('BOOT-INF/classes/' + $script:StartClass.Replace('.', '/') + '.class')) { return 'falta BOOT-INF/classes con la clase principal' }
        if (-not ($nombres | Where-Object { $_ -like 'BOOT-INF/lib/*.jar' } | Select-Object -First 1)) { return 'falta BOOT-INF/lib (dependencias)' }
        # S107.8: una clase generada por el compilador de un IDE (JDT) con un error de sintaxis/tipos compila y EMPAQUETA, y falla al ejecutarse con «Unresolved compilation problem»:
        # un JAR asi NO es apto (el contexto Spring no arranca o falla en una ruta concreta). javac nunca las genera; se rechaza el artefacto completo.
        $marca = [Text.Encoding]::ASCII.GetBytes('Unresolved compilation problem')
        foreach ($e in ($zip.Entries | Where-Object { $_.FullName -like 'BOOT-INF/classes/*.class' })) {
            $ms = New-Object IO.MemoryStream
            try { $f = $e.Open(); try { $f.CopyTo($ms) } finally { $f.Dispose() }; $b = $ms.ToArray() } finally { $ms.Dispose() }
            for ($i = 0; $i -le $b.Length - $marca.Length; $i++) {
                if ($b[$i] -ne $marca[0]) { continue }
                $ok = $true; for ($k = 1; $k -lt $marca.Length; $k++) { if ($b[$i + $k] -ne $marca[$k]) { $ok = $false; break } }
                if ($ok) { return "la clase $($e.FullName) contiene «Unresolved compilation problem» (compilada por un IDE con errores): compile con Maven desde una copia limpia" }
            }
        }
        return $null
    } finally { if ($zip) { $zip.Dispose() } }
}

<# Devuelve $null si el JAR es mas reciente que pom.xml y src/main; si no, el motivo. #>
function Test-JarVigente([string]$Backend, [string]$Jar) {
    $fuentes = @(Get-Item (Join-Path $Backend 'pom.xml')) + @(Get-ChildItem (Join-Path $Backend 'src\main') -Recurse -File -ErrorAction SilentlyContinue)
    $ultima = ($fuentes | Measure-Object LastWriteTime -Maximum).Maximum
    if ((Get-Item $Jar).LastWriteTime -lt $ultima) { return "esta obsoleto (hay fuentes posteriores: $ultima)" }
    return $null
}

<# Garantiza un JAR ejecutable y vigente. Si falta, es ordinario, esta danado u obsoleto (o con -Reconstruir) lo reconstruye con el
   procedimiento documentado (mvn -DskipTests package: compila, empaqueta y spring-boot:repackage) y lo vuelve a validar. #>
function Asegurar-Jar([string]$Backend, [string]$Jar, [switch]$Reconstruir) {
    $motivo = $null
    if ($Reconstruir) { $motivo = 'reconstruccion solicitada (-Reconstruir)' }
    else {
        $motivo = Test-JarEjecutable $Jar
        if (-not $motivo) { $motivo = Test-JarVigente $Backend $Jar }
    }
    if ($motivo) {
        Write-Host "   JAR no utilizable: $motivo"
        Write-Host '   Reconstruyendo (mvn -B -ntp -DskipTests package)...'
        Push-Location $Backend
        try { & mvn -B -ntp -q -DskipTests package } finally { Pop-Location }
        if ($LASTEXITCODE -ne 0) {
            throw 'Fallo "mvn package". Si hay un servidor IncideSec en ejecucion, su JAR esta bloqueado por Windows: detengalo y reintente.'
        }
        $despues = Test-JarEjecutable $Jar
        if ($despues) { throw "El JAR generado no es ejecutable: $despues. Revise la configuracion de spring-boot-maven-plugin en pom.xml." }
    }
    Write-Host "   JAR ejecutable verificado (Main-Class $script:MainClassBoot, Start-Class $script:StartClass)"
}

<# Copia de EJECUCION del JAR, fuera de target\ (%LOCALAPPDATA%\IncideSec\ejecucion\backend-<huella>.jar). Un servidor nunca corre desde
   target\: asi `mvn package/verify` puede reconstruir el JAR aunque haya servidores en marcha (incidente del 2026-11-16: Maven reescribio
   el JAR abierto por dos backends y EmpaquetadoIT fallo). La huella (SHA-256) evita reutilizar una copia de otra version. #>
function Copiar-JarDeEjecucion([string]$Jar) {
    $dir = Join-Path $env:LOCALAPPDATA 'IncideSec\ejecucion'
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $huella = (Get-FileHash -LiteralPath $Jar -Algorithm SHA256).Hash.Substring(0, 16).ToLowerInvariant()
    $copia = Join-Path $dir "backend-$huella.jar"
    if (-not (Test-Path -LiteralPath $copia)) {
        $tmp = "$copia.tmp"
        Copy-Item -LiteralPath $Jar -Destination $tmp -Force
        Move-Item -LiteralPath $tmp -Destination $copia -Force
    }
    $motivo = Test-JarEjecutable $copia
    if ($motivo) { throw "La copia de ejecucion no es ejecutable: $motivo" }
    return $copia
}

<# En Windows el java del PATH suele ser un lanzador (Common Files\Oracle\Java\javapath) que crea el proceso Java real como HIJO: matar solo el PID del
   lanzador deja el servidor huerfano escuchando el puerto. Se prefiere JAVA_HOME y se detiene siempre el ARBOL de procesos. #>
function Obtener-Java {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { return (Join-Path $env:JAVA_HOME 'bin\java.exe') }
    return (Get-Command java -ErrorAction Stop).Source
}

function Detener-Proceso($Proceso) {
    if ($Proceso -and -not $Proceso.HasExited) { & taskkill.exe /PID $Proceso.Id /T /F *> $null }
}

function Ultimas-Lineas([string[]]$Archivos, [int]$N = 15) {
    foreach ($a in $Archivos) {
        # Enmascara password/secret/token en formatos clave=valor, clave: valor y JSON "clave":"valor"
        if (Test-Path $a) { Get-Content $a -Tail $N | ForEach-Object { $_ -replace '(?i)"?(password|secret|token)"?\s*[=:]\s*("[^"]*"|[^\s,}]+)', '$1=***' } }
    }
}

<# Variables de Spring que PREVALECEN sobre las INCIDESEC_* y harian que la aplicacion se conecte a otra base distinta de la que verifican
   los scripts: se rechazan en lugar de ignorarlas en silencio. #>
function Exigir-Entorno-Spring-Limpio {
    foreach ($n in 'SPRING_DATASOURCE_URL', 'SPRING_DATASOURCE_USERNAME', 'SPRING_DATASOURCE_PASSWORD', 'SPRING_PROFILES_ACTIVE') {
        if ([Environment]::GetEnvironmentVariable($n)) {
            throw "La variable $n esta definida y prevalece sobre INCIDESEC_*: la aplicacion podria conectarse a una base distinta de la verificada. Eliminela (Remove-Item Env:$n) y reintente."
        }
    }
    # Flyway esta apagado a proposito: ninguna migracion automatica al arrancar (ver docs/arquitectura/ESTRATEGIA_FLYWAY.md).
    $fw = Get-ChildItem Env: | Where-Object { $_.Name -like 'SPRING_FLYWAY_*' } | Select-Object -First 1
    if ($fw) { throw "La variable $($fw.Name) activa o altera Flyway: no se permite arrancar con SPRING_FLYWAY_*. Eliminela (Remove-Item Env:$($fw.Name)). La adopcion de Flyway es un procedimiento aparte con autorizacion." }
}

<# PIDs de un proceso y todos sus descendientes. #>
function Arbol-De-Procesos([int]$RaizPid) {
    $todos = Get-CimInstance Win32_Process | Select-Object ProcessId, ParentProcessId
    $ids = New-Object System.Collections.Generic.HashSet[int]; [void]$ids.Add($RaizPid)
    do { $antes = $ids.Count; foreach ($p in $todos) { if ($ids.Contains([int]$p.ParentProcessId)) { [void]$ids.Add([int]$p.ProcessId) } } } while ($ids.Count -gt $antes)
    return $ids
}

<# GET sin token con curl.exe (incluido en Windows 10+): tiempo maximo acotado y sin las particularidades de WebException de PowerShell 5.1.
   Devuelve @{ Codigo = <HTTP o 0 si no hubo respuesta>; Cuerpo = <texto> }. #>
function Http-Estado([string]$Url, [int]$Segundos = 8) {
    $salida = & curl.exe -s -m $Segundos -w "`n%{http_code}" $Url 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $salida) { return @{ Codigo = 0; Cuerpo = '' } }
    $lineas = @($salida)
    $codigo = 0; [void][int]::TryParse($lineas[-1], [ref]$codigo)
    return @{ Codigo = $codigo; Cuerpo = (($lineas | Select-Object -SkipLast 1) -join "`n") }
}

<# Espera la disponibilidad REAL: el proceso sigue vivo y responde HTTP con el formato de error de IncideSec (401 JSON con "codigo").
   Falla de inmediato si Java termina; no espera indefinidamente. #>
function Esperar-Servidor($Proceso, [int]$Puerto, [string]$Out, [string]$Err, [int]$Segundos = 120) {
    $limite = (Get-Date).AddSeconds($Segundos)
    while ((Get-Date) -lt $limite) {
        if ($Proceso.HasExited) {
            $codigo = $Proceso.ExitCode
            $causa = Ultimas-Lineas @($Err, $Out) 12 | Out-String
            throw "Java termino con codigo $codigo antes de estar disponible. Ultimas lineas:`n$causa`nLogs: $Out / $Err"
        }
        $r = Http-Estado "http://localhost:$Puerto/api/auth/me"
        if ($r.Codigo -eq 401 -and $r.Cuerpo -match '"codigo"') {
            # El que escucha en el puerto debe ser NUESTRO proceso (o un descendiente), no otro servicio con una respuesta parecida.
            $dueno = Get-NetTCPConnection -LocalPort $Puerto -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty OwningProcess
            if (-not $dueno -or -not (Arbol-De-Procesos $Proceso.Id).Contains([int]$dueno)) {
                throw "El puerto $Puerto lo atiende otro proceso (PID $dueno), no el que se inicio: no se da por arrancado."
            }
            # La respuesta HTTP llega ANTES de los ApplicationRunner (PerfilTestGuard, bootstrap): se confirma que Java sigue vivo tras ellos.
            Start-Sleep -Seconds 3
            if ($Proceso.HasExited) {
                throw "Java termino (codigo $($Proceso.ExitCode)) justo despues de responder HTTP (fallo en un ApplicationRunner). Ultimas lineas:`n$(Ultimas-Lineas @($Err, $Out) 12 | Out-String)"
            }
            return
        }
        if ($r.Codigo -ne 0) { throw "El puerto $Puerto responde HTTP $($r.Codigo) sin el formato de IncideSec: puede ser otro servicio." }
        # Codigo 0 = sin respuesta (el servidor aun no escucha): se reintenta
        Start-Sleep -Milliseconds 700
    }
    throw "Sin respuesta HTTP en $Segundos s. Revise los logs: $Out / $Err"
}
