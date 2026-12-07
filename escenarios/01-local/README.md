# Escenario 1 — Local integral Windows + Ubuntu

**Windows:** React 5173, Spring Boot 18090, PostgreSQL, FastAPI/IA1 18091, Ollama (Nexo), agente Wazuh, Thunderbird (ver EML entregados).
**Ubuntu:** SMTP Java (2530, solo loopback), cola durable, Maildir, Wazuh Manager/Indexer/Dashboard/Filebeat.
**Unión:** SSH. Túnel inverso `Ubuntu 127.0.0.1:18080 → Windows 127.0.0.1:18090` (SMTP → backend) y túnel directo `Windows 127.0.0.1:9200/55000 → Ubuntu` (backend → Wazuh). No se abre ningún puerto en la red.

## Carpetas (S89: cada bloque se inicia y detiene por separado)
| Carpeta | Responsabilidad | Detalle |
|---|---|---|
| `windows/` | React, backend, FastAPI (Iniciar / Estado / Detener .bat) | `windows/README.md` |
| `ssh/` | UNA sesión permanente con 5 reenvíos (Conectar / Estado / Desconectar / Reconectar / Consolidar) | `ssh/README.md` |
| `ubuntu/` | `.sh` que corren EN Ubuntu: SMTP Java, Dovecot, Wazuh (`iniciar.sh`, `estado.sh`, `detener.sh`, `smtp.sh`, `demo-correo/`) | `bash ubuntu/smtp.sh iniciar\|estado\|logs\|enviar\|buzon\|detener` |
| `control-ubuntu/` | Controlar Ubuntu desde Windows por ssh breve (Consola / Iniciar / Estado / Detener) | `control-ubuntu/README.md` |
| `integral/` | Todo en orden (Iniciar-Todo / Estado-Todo / Detener-Todo / Logs-Todo); atajos en la raíz `*-IncideSec.bat` | `integral/README.md` |

Ruta real del clon en Ubuntu: `/home/brianzapana/proyectos/incidesec`. Windows: `C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec`.

## Reglas
- **Un solo consumidor SMTP por fuente.** En modalidad distribuida el SMTP de Windows **no** se arranca (`Iniciar.bat` lo avisa si sigue vivo). `operar-smtp.sh iniciar` se niega si ya hay otro SMTP de IncideSec.
- **Aprovisionamiento inicial** (una vez): `backend\scripts\escenario-real.cmd Iniciar` (crea la base desechable), claves y fuente. **Operación diaria:** estos accesos. **Actualización:** `git pull --ff-only origin main` y, en Windows, `backend\scripts\escenario-actualizar.ps1`; en Ubuntu `mvn -B -ntp -f smtp/pom.xml clean verify` y `iniciar.sh smtp`.
- Códigos de error de los `.bat`: 1 = no se encuentra el repositorio, 2 = falta `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` (se crea una plantilla), 3 = fallo al arrancar (ver `%LOCALAPPDATA%\IncideSec\escenario-real\*.log`).
- Todo es PENDIENTE FÍSICO hasta que se ejecute y se anote en Ubuntu: ver el estado exacto en la guía.

## Tuneles SSH (automaticos e idempotentes)
`ssh\Conectar.bat` abre, con `backend\scripts\tuneles.ps1 Iniciar`, UN solo ssh (una sola contrasena, escrita en su ventana) con `-R 127.0.0.1:18080:127.0.0.1:18090` (SMTP de Ubuntu -> backend) y `-L` 9200/55000 (Wazuh). Ejecutarlo dos veces no duplica nada:
- detecta todos los ssh.exe por proceso, argumentos y puertos y reutiliza lo sano (aunque lo haya abierto otra persona);
- recupera el PID obsoleto (proceso inexistente o PID reutilizado; ya no depende de `tunel.pid`);
- cierra solo tuneles PROPIOS defectuosos o duplicados (registro `%LOCALAPPDATA%\IncideSec\tunel-local.json` con PID y hora de creacion); un ssh ajeno nunca se cierra;
- verifica con un saludo TLS real por cada puerto -L y con la confirmacion `remote forward success` de ssh para el reverso; la prueba efectiva del reverso esta en Ubuntu (`ubuntu\estado.sh`);
- keepalive (`ServerAliveInterval=30`, `ServerAliveCountMax=3`), `ExitOnForwardFailure`, solo loopback; no guarda contrasenas ni toca SSH, firewall o claves.
`Estado.bat` solo lee; `Detener.bat` cierra los tuneles propios y el escenario (la base, credenciales, truststore, cola SMTP y Maildir se conservan). Autoprueba de la logica: `powershell -File backend\scripts\tuneles.ps1 Probar`.
