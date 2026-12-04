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
$env:INCIDESEC_UBUNTU_REPO     = '~/incidesec'      # carpeta del clon en Ubuntu (donde está iniciar-local.sh)
```
**En Ubuntu** necesita: Java 21 y Maven (`java -version`, `mvn -v`), el clon del repositorio y su usuario normal (**no root**).

## 2. Arrancar todo (modalidad distribuida)
### En Windows (PowerShell, carpeta del repositorio) — PENDIENTE FÍSICO
1. Abrir **PowerShell** y `cd` a la carpeta del repositorio.
2. **Detener el SMTP de Windows** si está encendido: `backend\scripts\smtp-java.ps1 Detener` (cierra solo el proceso Java del SMTP de IncideSec en el puerto 2530; conserva cola y buzones de Windows).
3. **Arrancar el producto sin SMTP**: doble clic en `iniciar-local.bat distribuido` o `.\iniciar-local.bat distribuido`. Reanuda (sin recrear la base ni tocar claves): Ollama, FastAPI 18091, backend 18090, React 5173. Muestra `SMTP de Windows NO iniciado` y avisa si el SMTP de Windows sigue vivo.
4. **Abrir el túnel inverso** (ventana de `ssh` visible; escriba allí su clave de Ubuntu): `backend\scripts\smtp-java.ps1 Tunel` (usa las tres variables del §1).
5. **Primera vez, o si Ubuntu no tiene las claves de ESTA fuente**: `backend\scripts\smtp-java.ps1 EnviarClaves -Confirmo`. Pasa las tres claves (INGESTA, POLITICAS, ORDENES) que ya están en Windows (DPAPI) a Ubuntu por el canal cifrado de `ssh` hacia `credenciales-smtp.sh configurar`; no se imprimen, no quedan en argumentos ni en archivos de Windows. **No rota nada.** Si Ubuntu ya tenía claves, la anterior queda como `.prev`.
   - Las claves guardadas en Ubuntu por pruebas F8 antiguas pertenecen a **otra** fuente/base: no sirven con el escenario actual.

### En Ubuntu (terminal) — PENDIENTE FÍSICO
```bash
cd ~/incidesec                  # su clon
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

## 5. Enviar un correo de prueba y verlo en IncideSec — PENDIENTE FÍSICO
```bash
bash smtp/scripts/lab/operar-smtp.sh enviar                      # legítimo a buzon@lab.invalid
bash smtp/scripts/lab/operar-smtp.sh enviar buzon@lab.invalid phishing
bash smtp/scripts/lab/operar-smtp.sh enviar buzon@lab.invalid spam
bash smtp/scripts/lab/operar-smtp.sh enviar victima@gmail.com    # DEBE fallar con 550 (antirelay)
```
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

**Integración con IncideSec** (topología preferida, D-WZ-15; PENDIENTE FÍSICO). El SSRF de IncideSec rechaza siempre `127.0.0.1`, por eso el túnel directo usa un **destino administrado exacto**, con identidad TLS verificada:
1. Ubuntu: `sudo bash deploy/wazuh/inspeccionar-wazuh-ubuntu.sh 001` → anote del certificado del Indexer el **SAN (nombre DNS)**, y las **huellas SHA-256** de la CA del Indexer (`root-ca.pem`) y del certificado de la API (`server.crt`). Si el SAN solo tiene IP/localhost, **no hay identidad válida**: no se integra hasta reemitir el certificado (propuesta D-WZ-05).
2. Copie la CA a Windows por un canal distinto a la red del túnel (`scp` desde Ubuntu autenticado) y compare la huella.
3. Windows: `backend\scripts\wazuh-local.ps1 Tunel -Manager <ip> -Usuario <usuario>` (escucha solo `127.0.0.1:9200` y `:55000`).
4. Windows: `backend\scripts\wazuh-local.ps1 Certificados` (solo lee, no confía).
5. Windows: `backend\scripts\wazuh-local.ps1 Configurar -NombreTls <nombre-del-SAN> -CaPem <ca-indexer.pem>,<api.pem> -CaSha256 <huella1>,<huella2>` → verifica las huellas y crea el truststore.
6. Reinicie el backend (`backend\scripts\escenario-real.cmd Detener` y `iniciar-local.bat distribuido`): lo arrancará con el destino administrado y el truststore.
7. En IncideSec cree la fuente **Wazuh** con host `https://<nombre-del-SAN>:9200` y credenciales de **mínimo privilegio** (solo lectura de alertas y estado de agentes). No use el usuario administrador.
Alternativa `-Lan` (no recomendada): el túnel escucharía en la IP LAN de Windows; exige reglas de firewall explícitas y su autorización antes de activarla.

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
- **Ubuntu**: `cd ~/incidesec && bash detener.sh && git pull --ff-only origin main && mvn -B -ntp -f smtp/pom.xml clean verify && bash iniciar-local.sh smtp`. (`--ff-only`: si hay divergencia, se detiene y no mezcla.)
- **Windows**: `git pull --ff-only origin main`; para reconstruir backend y JAR del escenario use `backend\scripts\escenario-actualizar.ps1` y reinicie con `iniciar-local.bat distribuido`.
- **Nunca** reconstruya mientras hay una corrida de validación larga.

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

## 14. Qué NO está resuelto (honestidad)
- Ningún comando de Ubuntu de esta guía se ha ejecutado aún en el Ubuntu real: **PENDIENTE FÍSICO**.
- El flujo completo recepción → cola → ingesta → IA1 → política → entrega **entre los dos equipos** no se ha probado en esta sesión; sí se probaron antes (S56–S68) las piezas en un solo equipo y F8 en Ubuntu contra otro backend.
- No se probaron aquí: backend caído/IA caída con el SMTP real de Ubuntu, retención no liberable, solicitud delegada, bloqueo (existen pruebas automáticas previas; falta repetirlas en este montaje).
- Wazuh Manager → Indexer → IncideSec: la integración está **preparada**, no verificada.
