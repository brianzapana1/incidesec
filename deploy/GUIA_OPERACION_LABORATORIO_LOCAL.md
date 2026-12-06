# Guía de operación del laboratorio local Windows + Ubuntu (2026-12-04)

Para quien empieza desde cero. Dos equipos en la misma red:
- **Windows** (el portátil): PostgreSQL, Spring Boot (backend), React (pantalla), FastAPI (IA 1), Ollama/Qwen (IA 2, Nexo), agente Wazuh.
- **Ubuntu**: el **servidor SMTP Java** de IncideSec (recibe el correo), Wazuh (Manager, Indexer, Dashboard, Filebeat).

Se conectan por **SSH**. Esta guía usa dos túneles; ninguno abre puertos nuevos en la red:

| Túnel | Quién lo abre | Para qué |
|---|---|---|
| **Inverso** `-R 127.0.0.1:18080:127.0.0.1:18090` | Windows | El SMTP de Ubuntu llama al backend de Windows como si fuera `127.0.0.1:18080` |
| **Directo** `-L 127.0.0.1:9200` y `:55000` | Windows | El backend de Windows lee el Indexer y la API de Wazuh de Ubuntu |

## Leyenda de estado de cada comando
- **PROBADO**: se ejecutó de verdad (dónde se indica).
- **PENDIENTE FÍSICO**: está escrito y revisado, pero nadie lo ha ejecutado todavía en Ubuntu/contra el equipo real. Hasta que usted lo corra y lo anote, no se considera funcionando.

> Se probó en **Windows (Git Bash)**, con el JAR real, un puerto temporal, claves ficticias y sin backend: el JAR acepta exactamente los argumentos de esta guía, escucha, responde `250` y guarda en cola durable, rechaza un destinatario ajeno con `550 5.7.1 Relaying denied` (antirelay), y tras detenerlo y volver a iniciarlo **recupera la cola** (`recuperacion validos=1`). Los scripts de Windows se probaron solo en sintaxis y en sus validaciones de parámetros. **Nada de esto se ha ejecutado todavía en el Ubuntu real.**

## Accesos directos por escenario (reutilizan los scripts de abajo; sin logica propia)
| | Windows | Ubuntu |
|---|---|---|
| **Escenario 1 – local Windows+Ubuntu** | `escenarios\01-local\windows\Iniciar.bat` · `Estado.bat` · `Detener.bat` | `bash escenarios/01-local/ubuntu/iniciar.sh` · `estado.sh` · `detener.sh` · `smtp.sh <orden>` |
| Escenario 2 – Azure (EN PAUSA) | `escenarios\02-azure\windows\*.bat` | `escenarios/02-azure/servidor/*.sh` |
| Escenario 3 – demo académica | `escenarios/03-demo-academica/` (solo documentación) | – |

`Iniciar.bat` crea la primera vez `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` (host, usuario y ruta de su Ubuntu; **fuera de Git**). Los `.sh` funcionan desde cualquier directorio. Los accesos históricos (`iniciar-local.bat`, `estado.bat`, `detener.bat`, `iniciar-azure.bat`, `iniciar-local.sh`...) siguen existiendo.

---
## 0. Dos modalidades (no se mezclan)
| | **Todo en Windows** | **Distribuida (Windows + Ubuntu)** |
|---|---|---|
| SMTP | Windows, puerto 2530 | **Ubuntu**, puerto 2530 |
| Arranque Windows | `iniciar-local.bat` | `iniciar-local.bat distribuido` |
| Regla de oro | – | **Nunca los dos SMTP a la vez**: competirían por las mismas órdenes y claves |

Hoy el SMTP de Windows **está encendido** (pid visto el 2026-12-04). Para pasar a la modalidad distribuida hay que detenerlo (§2, paso 2).

---
## 1. Antes de empezar (una sola vez)
**En Windows** necesita: PostgreSQL en marcha, Java 21, Ollama con `qwen2.5:7b-instruct`, el escenario ya creado (`backend\scripts\escenario-real.cmd Iniciar` la primera vez). Variables para hablar con Ubuntu (en la ventana de PowerShell donde las use):
```powershell
$env:INCIDESEC_UBUNTU_HOST     = '192.168.18.6'     # IP de su Ubuntu (cámbiela si su red cambia)
$env:INCIDESEC_UBUNTU_USUARIO  = 'brianzapana'      # su usuario de Ubuntu
$env:INCIDESEC_UBUNTU_REPO     = '~/proyectos/incidesec'      # carpeta del clon en Ubuntu (donde está iniciar-local.sh)
```
**En Ubuntu** necesita: Java 21 y Maven (`java -version`, `mvn -v`), el clon del repositorio y su usuario normal (**no root**).

## 2. Arrancar todo (modalidad distribuida)
### En Windows (PowerShell, carpeta del repositorio) — PENDIENTE FÍSICO
1. Abrir **PowerShell** y `cd` a la carpeta del repositorio.
2. **Detener el SMTP de Windows** si está encendido: `backend\scripts\smtp-java.ps1 Detener` (cierra el proceso Java del SMTP de IncideSec que escucha en 2530 y su árbol —en Windows hay un `java.exe` de acceso directo y el JVM real—, **a la fuerza**, no con apagado ordenado; la cola durable lo tolera). Hecho el 2026-12-05: el puerto 2530 dejó de escuchar, 0 procesos `incidesec-smtp`, cola de Windows 389 archivos y Maildir 39 mensajes conservados, y siguieron vivos 18090, 18091, 5173, 11434, 5432, 8080 y 8081.
3. **Arrancar el producto sin SMTP**: doble clic en `iniciar-local.bat distribuido` o `.\iniciar-local.bat distribuido`. Reanuda (sin recrear la base ni tocar claves): Ollama, FastAPI 18091, backend 18090, React 5173. Muestra `SMTP de Windows NO iniciado` y avisa si el SMTP de Windows sigue vivo.
4. **Abrir el túnel inverso** (ventana de `ssh` visible; escriba allí su clave de Ubuntu): `backend\scripts\smtp-java.ps1 Tunel` (usa las tres variables del §1).
5. **Claves (decidir con evidencia, no por costumbre).** Ejecutado el 2026-12-05 en Windows (solo lectura): el backend 18090 usa la base `incidesec_recon_43r5oi3t`, organización **Laboratorio A** (`laboratorio-a.test`), fuente CORREO «Correo de laboratorio (SMTP Java)». Sus credenciales ACTIVAS son INGESTA `VKTkAY…` (expira 2027-01-02), POLITICAS `CLXwDS…` y ORDENES `61DXjz…` (el identificador público es la parte tras `isc_`; no es secreto). Las claves DPAPI de Windows coinciden con ellas y `smtp-java.ps1 VerificarClaves` dio **HTTP 200** en POLITICAS y ORDENES. Las claves de Ubuntu declaran vigencia hasta 2027-02-25, fecha que **no** coincide con ninguna credencial de esta base (la más lejana expira 2027-01-02): casi seguro pertenecen a otro backend. Compruébelo sin sustituir nada:
   - Ubuntu: `for a in ingesta politicas ordenes; do echo "$a: $(cut -c5-10 ~/.config/incidesec/smtp/$a.key)…"; done` → compare con los tres identificadores de arriba.
   - Con el túnel abierto: `bash smtp/scripts/lab/credenciales-smtp.sh probar` → 200/200 = ya sirven (no hace falta nada más); 401 = son de otra fuente.
   - **Solo si no sirven:** `backend\scripts\smtp-java.ps1 EnviarClaves -Confirmo`. Antes del cambio hace en Ubuntu un respaldo con fecha de `~/.config/incidesec/smtp` (`smtp-respaldo-AAAAMMDD-HHMMSS`, permisos conservados) y **aborta sin tocar nada si no puede respaldar**; cada clave se sustituye de forma atómica y la anterior queda como `.prev`; si falla a medias se vuelve con `cp -a ~/.config/incidesec/smtp-respaldo-<fecha>/. ~/.config/incidesec/smtp/`. Termina mostrando `estado` (permisos 600/700). No imprime valores, no rota, no emite. No mezcle claves de Mayecy ni de Laboratorio A (8081).

### En Ubuntu (terminal) — PENDIENTE FÍSICO
```bash
cd ~/proyectos/incidesec        # su clon (ruta real: /home/brianzapana/proyectos/incidesec)
git pull --ff-only origin main  # solo si hay cambios nuevos (§8)
bash smtp/scripts/lab/credenciales-smtp.sh estado   # 3 claves presentes, permisos 600/700
bash smtp/scripts/lab/credenciales-smtp.sh probar   # con el túnel abierto: POLITICAS y ORDENES deben dar HTTP 200
bash iniciar-local.sh smtp      # inicia SOLO el SMTP (sin sudo, sin tocar Wazuh)
```
- `probar` 200 = las claves pertenecen a la fuente CORREO activa del backend que tiene al otro lado del túnel. **401** = clave de otra fuente/revocada; **000** = el túnel no está abierto. INGESTA no tiene consulta segura: se comprueba con el primer correo.
- `bash iniciar-local.sh` (sin argumento) además inicia Wazuh si estuviera parado (pide `sudo` solo para eso).

## 3. Solo el SMTP (Ubuntu) — todos con `bash smtp/scripts/lab/operar-smtp.sh <orden>` — PENDIENTE FÍSICO
| Orden | Qué hace |
|---|---|
| `iniciar` | Lanza el JAR en segundo plano (`nohup`), guarda el pid, espera a que abra el puerto. Si ya vive o el puerto está ocupado por otro proceso, **no** duplica ni mata nada ajeno |
| `estado` | Proceso, puerto y dirección de escucha, tamaño de cola, Maildir, claves y alcance del backend. Código 0 = vivo y escuchando |
| `logs` / `logs 100` / `logs -f` | Últimas 40/100 líneas / seguir en vivo (Ctrl+C sale). Atajo: `bash estado.sh logs` |
| `enviar [destino] [legitimo\|phishing\|spam]` | Un correo sintético inocuo (sin enlaces ni adjuntos) al SMTP local |
| `buzon` | Lista el Maildir con el visor del propio JAR |
| `config` | Configuración efectiva, ruta y SHA-256 del JAR y el comando `java` real (sin claves) |
| `descubrir` | Solo lectura: busca colas/buzones anteriores y cuenta mensajes |
| `detener` | `SIGTERM` (apagado ordenado). No usa `kill -9`. Atajo: `bash detener.sh` |

Sin argumentos muestra la ayuda. Variables opcionales (todas no secretas): `INCIDESEC_SMTP_JAR`, `INCIDESEC_LAB_DIR`, `INCIDESEC_COLA`, `INCIDESEC_BUZONES`, `INCIDESEC_SMTP_PUERTO`, `INCIDESEC_F8_URL`, `INCIDESEC_CRED_DIR`, `INCIDESEC_SMTP_DESTINATARIOS`.

### 3.1 El ejecutable real
- **Compilar** (Ubuntu): `mvn -B -ntp -f smtp/pom.xml clean verify` — compila y corre la suite del SMTP (debe decir `Pruebas ejecutadas: N, correctas: N, fallos: 0`). No use `-DskipTests` para validar.
- **JAR**: `smtp/target/incidesec-smtp-0.8.0-F8.jar` (nombre real verificado en Windows; el sufijo `-F8` es la versión del código, no «el script F8»). El JAR de Windows del 2026-12-04 tiene SHA-256 `b8038750eddc337cff6aec2a6211021d724efe6ec86f1e2e501ea46fcc7ca41d`; **el JAR de Ubuntu se compila allí y su SHA-256 será distinto**: `bash smtp/scripts/lab/operar-smtp.sh config` lo imprime y `sha256sum smtp/target/*.jar` lo comprueba. El JAR histórico de la corrida F8 (`39eb98cd…`) está en Ubuntu y no es el actual.
- **Comando real** (lo arma `operar-smtp.sh iniciar`; `config` lo imprime con sus rutas):
```bash
java -jar smtp/target/incidesec-smtp-0.8.0-F8.jar \
  --puerto=2530 --directorio-cola=$HOME/incidesec-lab/smtp/cola --buzones=$HOME/incidesec-lab/smtp/buzones \
  --dns-zona=smtp/scripts/zona-laboratorio.txt --destinatarios=buzon@lab.invalid,postmaster@lab.invalid \
  --incidesec-url=http://127.0.0.1:18080/api/ingesta/correo --evaluacion-obligatoria=true --integracion-intervalo-ms=2000
```
| Argumento | Significado |
|---|---|
| `--puerto=2530` | Puerto TCP (≥1024: no necesita root). Sin `--escucha` solo atiende en `127.0.0.1` |
| `--directorio-cola` | **Cola durable**: todo mensaje aceptado (250) se escribe a disco aquí antes de responder; sobrevive a reinicios |
| `--buzones` | **Maildir** local: solo aquí aparece un mensaje **entregado** (`<buzón>/new/`) |
| `--dns-zona` | Zona DNS de laboratorio para SPF/DKIM/DMARC de remitentes `.example/.test` (sin DNS real) |
| `--destinatarios` | Lista cerrada de destinatarios aceptados; cualquier otro recibe `550 Relaying denied` (**antirelay**) |
| `--incidesec-url` | Backend de IncideSec **visto desde Ubuntu** (el túnel inverso). El SMTP le envía cada correo (ingesta) y le pide políticas y órdenes |
| `--evaluacion-obligatoria=true` | Nada se entrega/retiene/bloquea hasta que IncideSec dé veredicto de las dos IA; sin veredicto queda `PENDIENTE_EVALUACION` |
| `--integracion-intervalo-ms=2000` | Cada cuánto consulta al backend (2 s) |
- **Claves**: `INCIDESEC_SMTP_CLAVE_INGESTA/POLITICAS/ORDENES` se cargan **solo en el entorno del proceso** desde `~/.config/incidesec/smtp/*.key` (600). Nunca van en argumentos (`ps` no las muestra), logs ni Git. El proceso **no** corre como root. Un servicio systemd permanente (con `LoadCredential`) está descrito en `smtp/scripts/lab/incidesec-smtp.service.ejemplo`: es opcional y requiere su autorización para instalarlo.
- **Dónde queda cada cosa** (Ubuntu): cola `~/incidesec-lab/smtp/cola`, Maildir `~/incidesec-lab/smtp/buzones`, registro `~/incidesec-lab/smtp/logs/smtp.log`, pid `~/incidesec-lab/smtp/smtp.pid`.

## 4. Comprobar que escucha — PENDIENTE FÍSICO
```bash
bash estado.sh                          # tabla completa Wazuh + SMTP + firewall + backend
ss -ltnp 'sport = :2530'                # -l escuchando, -t TCP, -n sin resolver nombres, -p proceso. Debe verse 127.0.0.1:2530 y "java"
```
Esperado: `127.0.0.1:2530` (no `0.0.0.0`). Si ve `0.0.0.0` algo está mal configurado.

## 5. Enviar un correo de prueba y verlo en IncideSec — PENDIENTE FÍSICO (las opciones se probaron en Windows contra el JAR real: 250 y 550)
```bash
bash smtp/scripts/lab/operar-smtp.sh enviar                                  # legítimo a buzon@lab.invalid
bash smtp/scripts/lab/operar-smtp.sh enviar --de zapanabrian2017@gmail.com --para buzon@lab.invalid --asunto "Mi prueba" --texto "Contenido que yo elijo"
bash smtp/scripts/lab/operar-smtp.sh enviar --tipo phishing                  # texto sintético de phishing (sin enlaces)
bash smtp/scripts/lab/operar-smtp.sh enviar --para victima@gmail.com         # DEBE fallar: RECHAZADO por antirelay (550)
```
- Opciones: `--de` (remitente del sobre y de la cabecera `From`: **simulado**, el correo no sale a Internet), `--para` (uno o varios separados por coma), `--asunto`, `--texto`, `--tipo`. Remitente, destinatario, asunto y contenido son elegibles; no hace falta instalar nada más.
- Un destinatario solo se acepta si está en `INCIDESEC_SMTP_DESTINATARIOS` (por defecto `buzon@lab.invalid,postmaster@lab.invalid`). Para probar otro, p. ej. `brian@laboratorio-a.test` (dominio reservado `.test`): `export INCIDESEC_SMTP_DESTINATARIOS=buzon@lab.invalid,brian@laboratorio-a.test`, y `bash smtp/scripts/lab/operar-smtp.sh detener && bash smtp/scripts/lab/operar-smtp.sh iniciar`.
- **Política por remitente:** en IncideSec, **Políticas del correo**, cree una regla RETENER para el remitente exacto (p. ej. `zapanabrian2017@gmail.com`) y envíe con `--de` ese remitente: se retiene aunque el contenido sea legítimo. Simular el remitente no es «enviar desde Gmail»: con él se prueban SMTP, cola, backend, IA, políticas, órdenes, entrega y auditoría **reales**; lo único simulado es el origen externo.
- **`250` ≠ entregado.** Solo significa «aceptado y escrito en la cola durable». La entrega ocurre después, cuando IncideSec decide.
- En Windows abra **http://localhost:5173**, entre con su cuenta de laboratorio y vaya a **Correo retenido** (menú). Ahí aparecen los correos con su estado: entregado, retenido, bloqueado, pendiente de evaluación. **Inicio** muestra los indicadores (recibidos, retenciones, liberados…).
- El resultado (entregar/retener/bloquear) depende de las **políticas del correo** y del modelo en **BORRADOR**: las tres plantillas solo cambian el texto, no garantizan un resultado.

## 6. Retener y liberar — PENDIENTE FÍSICO
1. Cuando un correo aparece **retenido** y **liberable**, en **Correo retenido** abra su detalle.
2. Con permiso `CORREO_LIBERAR_DIRECTO` la liberación es directa. Sin él: la persona **solicita** la liberación y otra con permiso **aprueba** (solicitud delegada).
3. Un correo **no liberable** o **bloqueado** no puede liberarse (el botón no aparece o el servidor responde 409).
4. Tras la orden, el SMTP (que consulta cada 2 s) entrega el mensaje al Maildir; la pantalla pasa a «entregado».
5. Compruebe la entrega física en Ubuntu (§7).

## 7. Maildir y Thunderbird — PENDIENTE FÍSICO
```bash
bash smtp/scripts/lab/operar-smtp.sh buzon                   # visor del JAR
find ~/incidesec-lab/smtp/buzones -path '*/new/*' -type f    # cada archivo = un mensaje entregado
```
Para verlo en **Thunderbird (Windows)** copie los mensajes entregados y ábralos como archivos (Maildir no usa extensión):
```powershell
New-Item -ItemType Directory -Force "$HOME\IncideSec-EML-ubuntu" | Out-Null
scp -r "${env:INCIDESEC_UBUNTU_USUARIO}@${env:INCIDESEC_UBUNTU_HOST}:~/incidesec-lab/smtp/buzones/buzon@lab.invalid/new/*" "$HOME\IncideSec-EML-ubuntu\"
Get-ChildItem "$HOME\IncideSec-EML-ubuntu" -File | Where-Object Extension -eq '' | Rename-Item -NewName { $_.Name + '.eml' }
thunderbird -file "$HOME\IncideSec-EML-ubuntu\<archivo>.eml"     # o Thunderbird > Archivo > Abrir > Mensaje guardado
```
(`backend\scripts\exportar-eml.ps1` hace lo mismo para el Maildir **de Windows** del modo «todo en Windows».) Es una copia: no es IMAP; un mensaje retenido o bloqueado **no** aparece hasta que se entrega.

## 8. Wazuh — comprobar
**Ubuntu** — PENDIENTE FÍSICO (solo lectura):
```bash
bash estado.sh                                              # 4 servicios y puertos 1514, 9200, 55000, 443
sudo bash deploy/wazuh/inspeccionar-wazuh-ubuntu.sh 001     # puertos, certificados (SAN/CA), huellas y alertas del agente 001 (lectura tolerante a codificación)
```
**Evidencia ya comunicada por usted (no ejecutada por Claude):** agente 001 `windows-escritorio` Active; en `alerts.json` 301 registros examinados (11 con Latin-1, 0 JSON inválidos), 143 del agente 001: Security 12 (4624×4, 4634×4, 4738×2, 4672×2), Defender 10 (1150×7, 1000, 1002, 5007). Esto prueba la **recolección y generación de alertas en el Manager**. **No** prueba aún que estén en el Indexer ni que IncideSec las recupere; y no son incidentes maliciosos (son eventos de sesión y estado de Defender).

**Integración con IncideSec — topología preferida (D-WZ-15), PENDIENTE FÍSICO.** Evidencia física que usted comunicó (Ubuntu): el **Indexer** escucha en 9200 solo en loopback, CN `wazuh-indexer`, **SAN IP 127.0.0.1**; la **API** escucha en 55000, **SAN DNS `localhost`**, certificado aparentemente autofirmado. Huellas SHA-256 que usted obtuvo:
- CA raíz del Indexer (`/etc/wazuh-indexer/certs/root-ca.pem`): `D8:02:65:46:30:6A:FA:84:93:2F:2F:E8:B7:97:0A:4C:48:6B:20:17:31:15:35:BD:47:EA:F5:5B:F3:E7:DF:3E`
- Certificado de la API: `C7:F0:3A:09:E3:DC:1E:0D:AE:24:3E:6F:A2:A4:CA:2F:04:6F:52:C9:69:D0:DE:F7:AA:4A:F7:FA:2C:03:CA:7D`

El SSRF de IncideSec rechaza siempre `127.0.0.1`; por eso el backend solo lo admite en **dos pares exactos** que declara el operador (`INCIDESEC_SALIENTES_LOOPBACK=127.0.0.1:9200,localhost:55000`): cada par solo con su puerto, y ninguna otra URL (otro puerto, `127.0.0.2`, `::1`, otro nombre, una redirección) se admite. La identidad TLS que se verifica es la del SAN real: `127.0.0.1` para el Indexer y `localhost` para la API.
1. **Repita la huella antes de importar nada** (no se confía en lo que llegue por el túnel). Ubuntu: `openssl x509 -in /etc/wazuh-indexer/certs/root-ca.pem -noout -fingerprint -sha256` y `openssl x509 -in /var/ossec/api/configuration/ssl/server.crt -noout -fingerprint -sha256` (o `sudo bash deploy/wazuh/inspeccionar-wazuh-ubuntu.sh 001`). Deben ser **idénticas, carácter por carácter**, a las de arriba; si difieren, deténgase y avise.
2. **Copie solo certificados PÚBLICOS** (nunca `*.key`): en Ubuntu `mkdir -p ~/wazuh-certs && sudo install -m 0644 /etc/wazuh-indexer/certs/root-ca.pem ~/wazuh-certs/ && sudo install -m 0644 /var/ossec/api/configuration/ssl/server.crt ~/wazuh-certs/api-server.crt`; en Windows `scp usuario@ip:~/wazuh-certs/* $HOME\wazuh-certs\`.
3. Windows: `backend\scripts\wazuh-local.ps1 Tunel -Manager <ip> -Usuario <usuario>` (escucha solo `127.0.0.1:9200` y `:55000`; se niega si esos puertos ya están ocupados) y `backend\scripts\wazuh-local.ps1 Certificados` (solo lee y muestra SAN/huella de lo que presenta cada puerto; compárelas con las de arriba: es una comprobación adicional, no la que da la confianza).
4. Windows: `backend\scripts\wazuh-local.ps1 Configurar -CaPem $HOME\wazuh-certs\root-ca.pem,$HOME\wazuh-certs\api-server.crt -CaSha256 D8:02:65:46:30:6A:FA:84:93:2F:2F:E8:B7:97:0A:4C:48:6B:20:17:31:15:35:BD:47:EA:F5:5B:F3:E7:DF:3E,C7:F0:3A:09:E3:DC:1E:0D:AE:24:3E:6F:A2:A4:CA:2F:04:6F:52:C9:69:D0:DE:F7:AA:4A:F7:FA:2C:03:CA:7D` — **rechaza** cualquier PEM cuya huella no coincida y solo entonces crea el truststore PKCS12 (clave aleatoria guardada con DPAPI). Predeterminados `-NombreIndexer 127.0.0.1 -NombreApi localhost`.
5. Reinicie el backend (`escenarios\01-local\windows\Detener.bat` e `Iniciar.bat`): lo arranca con el destino administrado y el truststore.
6. En IncideSec cree la fuente **Wazuh**: URL del Indexer `https://127.0.0.1:9200`, `managerUrl` `https://localhost:55000`, verificación TLS activada y credenciales de **mínimo privilegio** (solo lectura de alertas y estado de agentes; no el administrador). Pruebe con el diagnóstico de la fuente.
Alternativa `-Lan` (no se usa mientras loopback sea viable): el túnel escucharía en la IP LAN de Windows y exigiría reglas de firewall explícitas y su autorización.
**Pruebas automáticas del SSRF** (`DestinoSalienteTest`, 14 pruebas, sin red): puertos no autorizados, nombres no autorizados, formas alternativas del loopback (`127.0.0.2`, `127.1`, entero decimal, `::1`, IPv4 mapeada, `0.0.0.0`), nombres que resuelven a loopback, credenciales/consulta en la URL, redirecciones a pares no declarados y configuraciones malformadas: todo rechazado. **No** probado aún: el handshake TLS real contra el Wazuh con SAN IP (pendiente físico).

## 9. Logs
| Qué | Dónde |
|---|---|
| SMTP (Ubuntu) | `bash estado.sh logs` · `bash smtp/scripts/lab/operar-smtp.sh logs -f` |
| Wazuh (Ubuntu) | `sudo journalctl -u wazuh-manager -n 50` (idem `wazuh-indexer`, `filebeat`) |
| Backend, FastAPI, React, SMTP de Windows | `%LOCALAPPDATA%\IncideSec\escenario-real\*.log` |
| Auditoría funcional | pantalla **Auditoría** de IncideSec |
Los registros no contienen claves.

## 10. Detener y reanudar sin perder datos
**Ubuntu**: `bash detener.sh` (solo SMTP; cola y Maildir se conservan) · `bash detener.sh --wazuh` (también Wazuh).
**Windows**: `backend\scripts\wazuh-local.ps1 Parar` · `backend\scripts\smtp-java.ps1 PararTunel` · `backend\scripts\escenario-real.cmd Detener` (conserva la base; **no** borra nada sin `-EliminarBase`).
**Reanudar**: el mismo §2 (`iniciar-local.bat distribuido`, `smtp-java.ps1 Tunel`, `bash iniciar-local.sh smtp`). No hace falta reenviar claves. Al iniciar, el SMTP **recupera la cola** (en el log: `cola: recuperacion validos=N`); lo ya entregado no se repite (PROBADO en Windows con el JAR; pendiente en Ubuntu).

## 11. Actualizar el código y el JAR
- **Ubuntu**: `cd ~/proyectos/incidesec && bash detener.sh && git pull --ff-only origin main && mvn -B -ntp -f smtp/pom.xml clean verify && bash iniciar-local.sh smtp`. (`--ff-only`: si hay divergencia, se detiene y no mezcla.)
- **Windows**: `git pull --ff-only origin main`; para reconstruir backend y JAR del escenario use `backend\scripts\escenario-actualizar.ps1` y reinicie con `iniciar-local.bat distribuido`.
- **Nunca** reconstruya mientras hay una corrida de validación larga.

## 11b. Aplicar el código nuevo al escenario en marcha (UNA sola aplicación en http://localhost:5173) — PENDIENTE FÍSICO
Desde 2026-12-05 el backend del escenario se arranca con **un único entorno** (`backend/scripts/escenario-entorno.ps1`, usado por `Reanudar` y por `escenario-actualizar.ps1`). Además de IA, Nexo y evaluación de correo, activa **si existen sus precondiciones privadas**: Wazuh local (`wazuh-local.ps1 Configurar`), **TOTP** (claves DPAPI de `mfa-lab.ps1 Cargar`), **OTP y avisos por correo** con el SMTP saliente que ya configuró (`backend\config\local.psd1` + `smtp-real.pwd`; se comprueba al arrancar: «SMTP VERIFICADO») y las notificaciones internas. No activa MFA obligatorio. Lo que falte lo dice en amarillo y sigue sin ello.
```
cd <repositorio>\backend
.\scripts\escenario-actualizar.ps1        # respalda la base, construye el JAR y reinicia SOLO el backend 18090 (~1 min; React, FastAPI, SMTP y datos no se tocan)
```
Avise antes: durante ese minuto el SMTP de Ubuntu reintenta solo (cola durable). Las cuentas `@laboratorio-a.test` no reciben correo real: para probar OTP y avisos cree un usuario con **su dirección real** (Gmail) desde Roles/Usuarios. Un correo «aceptado por el SMTP» no es «entregado»: compruebe el buzón real.

## 11c. Qué cambió en el comportamiento (2026-12-05)
- **Correo INCIERTO** (p. ej. mensajes muy cortos: IA 1 se abstiene, y debe): aparece en **Correo retenido** como «Incierta: requiere revisión». Una persona con permiso lo libera por la cadena de siempre (solicitud + aprobación de otra persona, o liberación directa). No se entrega solo ni se trata como ataque. Para pruebas de «legítimo entregado» use un texto con contenido (`operar-smtp.sh enviar --tipo legitimo`).
- **Señales relevantes:** la bandeja ya no lista cada correo entregado con normalidad ni cada alerta rutinaria. Quien tiene «Ver contenido» puede marcar «Incluir tráfico rutinario». Los contadores del Inicio por origen/estado siguen exactos.
- **Gateway nuevo:** al arrancar con la cola vacía el SMTP **difiere (451)** hasta que IncideSec le reenvíe las políticas ya confirmadas (`resincronizar`); si Ubuntu lo anuncia en el log («sincronización inicial con IncideSec completada») ya aplica sus políticas de retención por remitente/dominio.
- **Incidentes automáticos de Wazuh por evidencia técnica:** ≥5 fallos de inicio de sesión (4625) del mismo agente en 10 minutos, o una detección de Defender con nombre de amenaza. Nacen NUEVOS, sin responsable y pendientes de confirmación humana. Un inicio de sesión exitoso, un escaneo o un cambio de registro aislado no crean nada.

## 12. Errores comunes
| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| `estado.sh`: backend `000` | El túnel inverso no está abierto, o el backend 18090 está apagado | Windows: `smtp-java.ps1 Tunel`; verifique `iniciar-local.bat distribuido`. En Ubuntu: `curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18080/api/auth/me` debe dar `401` |
| `estado.sh`: «Maildir no encontrado» | **Es normal antes del primer inicio**: el Maildir se crea en `~/incidesec-lab/smtp/buzones`. `/var/lib/incidesec/buzones` solo existe si se instaló el servicio systemd de ejemplo, y F8 usaba carpetas temporales (`mktemp`) que borra al terminar bien | `bash smtp/scripts/lab/operar-smtp.sh descubrir` (busca cualquier cola/buzón anterior). No asuma que se perdió algo |
| Correo aceptado (250) pero no se entrega | Evaluación pendiente (backend/IA caídos) o política retiene/bloquea | Mire **Correo retenido**; `operar-smtp.sh estado`; `logs`. Sin backend el correo queda `PENDIENTE_EVALUACION` y **no se entrega** (diseño) |
| `probar`: 401 | Las claves son de otra fuente o fueron rotadas | Windows: `smtp-java.ps1 EnviarClaves -Confirmo` (no rota; copia las vigentes) |
| `iniciar`: «puerto 2530 ya en uso por OTRO proceso» | Otro proceso de Ubuntu usa ese puerto (por ejemplo, un SMTP lanzado a mano antes) | `ss -ltnp 'sport = :2530'` y decida; el script no mata procesos ajenos |
| `iniciar`: faltan claves | Aún no hay claves en Ubuntu | §2 paso 5 |
| `Tunel` falla con «forward failure» | Puerto 18080 ya ocupado en Ubuntu (túnel anterior colgado) | En Ubuntu `ss -ltnp 'sport = :18080'`; cierre el `sshd` huérfano de su sesión o espere el `ServerAliveInterval` |
| Dos SMTP activos | Se olvidó detener el de Windows | `smtp-java.ps1 Detener` (Windows) y verifique `Estado` |
| `ssh` pide contraseña dentro de `EnviarClaves` | Normal sin llaves ssh | Escríbala en la consola; para evitarlo configure una llave **suya** (no la comparta con nadie) |

## 13. Puerto 25 y firewall (diagnóstico por etapas; NO ejecute cambios sin autorización)
El laboratorio local usa **2530** y **no** necesita el puerto 25 público. Esto es solo para Azure/recepción pública (F9, NO-GO vigente). La hipótesis de que «es el firewall de Linux» es **una de varias**: hay que separarlas con pruebas, de la más cercana a la más lejana.
| Etapa | Pregunta | Comando (solo lectura) | Resultado esperado / qué significa |
|---|---|---|---|
| 1 | ¿Hay proceso? | `pgrep -af incidesec-smtp` | Si no hay, no hay nada que recibir: es el proceso apagado |
| 2 | ¿Hay socket y en qué dirección? | `ss -ltnp 'sport = :2530'` | `127.0.0.1` = solo local (loopback); `IP-LAN`/`0.0.0.0` = visible en la red. Un bind a loopback explica que «no llega nada de fuera» sin culpar al firewall |
| 3 | ¿Puerto privilegiado? | `id -u` y qué puerto usa | El 25 requiere root o redirección; por eso se propone **2525 + redirección 25→2525** (`smtp/scripts/f9/reglas-nft-puerto25.nft.ejemplo`), sin correr Java como root |
| 4 | ¿UFW/nftables dejan pasar? | `sudo ufw status verbose` · `sudo nft list ruleset` | Con UFW activo y política de entrada «deny», 2525 (post-redirección) necesita una regla de IncideSec. No se desactiva UFW |
| 5 | ¿Llega desde otra máquina de la misma red? | desde Windows: `Test-NetConnection <ip-ubuntu> -Port <puerto>` | Si falla aquí con el servicio escuchando en la LAN, es firewall local (etapa 4) |
| 6 | ¿NAT del router? | panel del router: reenvío del puerto | Sin reenvío no entra tráfico externo |
| 7 | ¿CGNAT/doble NAT? | `bash smtp/scripts/f9/diagnostico-f9.sh --wan <IP-WAN-del-router>` | `CGNAT` = la IP no es pública: **no hay arreglo local** |
| 8 | ¿Restricción del proveedor? | probar `nc -vz <IP-pública> 25` **desde otra red** | Algunos proveedores bloquean 25 entrante/saliente |
| 9 | Azure | NSG de la VM: regla de **entrada** TCP 25 · `nc` externo | **El bloqueo de Azure es del 25 SALIENTE** (enviar). La recepción entrante depende del NSG y del firewall de la VM |
| 10 | DNS/MX y TLS | `dig MX <dominio>` · `openssl s_client -starttls smtp -connect <host>:25` | MX apuntando al host, certificado válido; **no se modifica el MX raíz** |
No toque reglas ajenas a IncideSec, DNS, MX, router ni NSG sin autorización expresa. Documento F9: `smtp/scripts/f9/README.md` (NO-GO vigente).

### 13.1 Hallazgos reales (consultas DNS de solo lectura desde Windows, 2026-12-05)
- `mayecy.com`: **MX `mx1.mayecy.com`** (prioridad 10, TTL 300); NS de Cloudflare. **No se modifica.**
- `mx1.mayecy.com`: **A `57.156.57.102`** (TTL 300), **sin AAAA**. Es el gateway de Azure histórico (hoy apagado): mientras siga apagado, un correo a `@mayecy.com` no tiene dónde ser aceptado.
- `incidesec.mayecy.com`: **no existe** (NXDOMAIN). Habría que crearlo (A del host MX + MX del subdominio) con su autorización.
- IP pública de salida de esta red: `166.114.138.241` (no está en 100.64/10, pero **la IP de salida no prueba que el router tenga IP pública**: para distinguir NAT simple, doble NAT y CGNAT use `bash smtp/scripts/f9/diagnostico-f9.sh --wan <IP-WAN-que-muestra-el-router>`). Este Windows tiene IPv6 global (`2800:cd0:…`); Ubuntu: `ip -6 addr show scope global`. Sin AAAA en el MX, Gmail solo entregaría por IPv4.
- **El ejemplo `brian.zapana@mayecy.com` exigiría cambiar el MX raíz** (prohibido por ahora). Con el subdominio sería `brian.zapana@incidesec.mayecy.com`, y solo si se aprueba el MX de ese subdominio y el perfil público (TLS, cola durable, evaluación obligatoria, `--dominios-piloto=incidesec.mayecy.com`; F9, NO-GO vigente).
- Condición previa: **validar primero el 2530 local de extremo a extremo** (este documento). Recepción pública de Gmail: no viable de comprobar hasta tener, como mínimo, IPv4 pública alcanzable en 25 desde otra red, reenvío en el router y TLS; UFW (deny entrantes) necesitará una regla específica de IncideSec **con su autorización**.

## 14. Qué NO está resuelto (honestidad)
- Ningún comando de Ubuntu de esta guía se ha ejecutado aún en el Ubuntu real: **PENDIENTE FÍSICO**.
- El flujo completo recepción → cola → ingesta → IA1 → política → entrega **entre los dos equipos** no se ha probado en esta sesión; sí se probaron antes (S56–S68) las piezas en un solo equipo y F8 en Ubuntu contra otro backend.
- No se probaron aquí: backend caído/IA caída con el SMTP real de Ubuntu, retención no liberable, solicitud delegada, bloqueo (existen pruebas automáticas previas; falta repetirlas en este montaje).
- Wazuh Manager → Indexer → IncideSec: la integración está **preparada**, no verificada.
