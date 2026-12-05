# Escenario 1 — Local integral Windows + Ubuntu

**Windows:** React 5173, Spring Boot 18090, PostgreSQL, FastAPI/IA1 18091, Ollama (Nexo), agente Wazuh, Thunderbird (ver EML entregados).
**Ubuntu:** SMTP Java (2530, solo loopback), cola durable, Maildir, Wazuh Manager/Indexer/Dashboard/Filebeat.
**Unión:** SSH. Túnel inverso `Ubuntu 127.0.0.1:18080 → Windows 127.0.0.1:18090` (SMTP → backend) y túnel directo `Windows 127.0.0.1:9200/55000 → Ubuntu` (backend → Wazuh). No se abre ningún puerto en la red.

## Accesos
| Acción | Windows (doble clic) | Ubuntu |
|---|---|---|
| Iniciar | `windows\Iniciar.bat` (distribuido) · `Iniciar.bat solo-windows` | `bash ubuntu/iniciar.sh` · `bash ubuntu/iniciar.sh smtp` |
| Estado | `windows\Estado.bat` | `bash ubuntu/estado.sh` · `estado.sh logs -f` |
| Detener | `windows\Detener.bat` | `bash ubuntu/detener.sh` · `--wazuh` |
| SMTP | – | `bash ubuntu/smtp.sh iniciar\|estado\|logs\|enviar\|buzon\|detener\|descubrir\|config` |

Ruta real del clon en Ubuntu: `/home/brianzapana/proyectos/incidesec`. Windows: `C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec`.

## Reglas
- **Un solo consumidor SMTP por fuente.** En modalidad distribuida el SMTP de Windows **no** se arranca (`Iniciar.bat` lo avisa si sigue vivo). `operar-smtp.sh iniciar` se niega si ya hay otro SMTP de IncideSec.
- **Aprovisionamiento inicial** (una vez): `backend\scripts\escenario-real.cmd Iniciar` (crea la base desechable), claves y fuente. **Operación diaria:** estos accesos. **Actualización:** `git pull --ff-only origin main` y, en Windows, `backend\scripts\escenario-actualizar.ps1`; en Ubuntu `mvn -B -ntp -f smtp/pom.xml clean verify` y `iniciar.sh smtp`.
- Códigos de error de los `.bat`: 1 = no se encuentra el repositorio, 2 = falta `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` (se crea una plantilla), 3 = fallo al arrancar (ver `%LOCALAPPDATA%\IncideSec\escenario-real\*.log`).
- Todo es PENDIENTE FÍSICO hasta que se ejecute y se anote en Ubuntu: ver el estado exacto en la guía.
