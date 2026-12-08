# ubuntu — scripts del escenario en Ubuntu

Cuatro envoltorios de **3 líneas** (sin lógica propia) que delegan en los scripts de la raíz del repositorio de Ubuntu (`iniciar-local.sh`, `detener.sh`, `estado.sh`, `smtp/scripts/lab/operar-smtp.sh`), más la demostración de correo (`demo-correo/`) y la propuesta de persistencia (`systemd/`). Se ejecutan **en Ubuntu** (o por ssh desde `../control-ubuntu/`). Ubuntu solo descarga, compila, ejecuta y prueba: no se publica desde allí.

| Archivo | Para qué | Cambia algo |
|---|---|---|
| `iniciar.sh [smtp]` | Sin argumento: Wazuh (si está parado; **pide sudo**) + SMTP Java. Con `smtp`: solo el SMTP (sin sudo). | sí (arranca procesos) |
| `detener.sh [--wazuh]` | Detiene **solo** el SMTP; la cola y el Maildir se conservan. `--wazuh` también Wazuh. | sí |
| `estado.sh [logs [N\|-f]]` | **Solo lectura**: Wazuh, SMTP, Maildir, claves, firewall y backend de Windows (por el túnel). `logs` = registro del SMTP. Código 0 = todo lo esperado activo. | no |
| `smtp.sh <orden>` | Operación del SMTP: `iniciar`, `estado`, `logs -f`, `detener`, `buzon`, `descubrir`, `config`, `enviar …`. | según la orden |

## Explicación línea por línea (S98, para estudiar)
Los cuatro archivos tienen la misma forma:
| Línea | Texto | Qué hace |
|---|---|---|
| 1 | `#!/usr/bin/env bash` | Indica qué intérprete usa el sistema si se ejecuta directo (`env` busca `bash` en el PATH: portable). |
| 2–3 | comentarios | Contrato: qué hace, qué **no** hace (p. ej. `detener.sh` nunca toca Wazuh sin `--wazuh`). |
| 4 (en `iniciar`, `estado`, `smtp`) / 3 (`detener`) | `RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) \|\| { echo "[ERROR 1] …" >&2; exit 1; }` | `${BASH_SOURCE[0]}` es la ruta de **este** archivo (aunque se llame desde otra carpeta); `dirname` saca su carpeta; `cd …/../../..` sube tres niveles (`ubuntu → 01-local → escenarios → raíz`) y `pwd` devuelve la ruta absoluta. Si falla (`\|\|`), escribe el error por stderr (`>&2`) y termina con código 1. Por eso funcionan desde cualquier directorio. |
| última | `exec bash "$RAIZ/<script>" "$@"` | `exec` **reemplaza** este proceso por el script real (no queda un bash intermedio); `"$@"` reenvía todos los argumentos tal cual (con comillas, sin romper espacios). El código de salida es el del script real. |

### Qué hace cada destino (resumen verificable en el código de la raíz)
- `iniciar-local.sh smtp`: ejecuta `operar-smtp.sh iniciar` y luego `estado` (sin sudo, sin tocar Wazuh): arranca el SMTP Java con sus claves (permisos restringidos), cola durable y Maildir en `~/incidesec-lab/smtp`; no duplica si ya vive o el puerto ya escucha. Sin argumento: además inicia Wazuh por `systemctl` (pide sudo) y, si hubiera una unidad systemd **de sistema** del SMTP instalada, la usa en lugar del lanzador de usuario.
- `detener.sh`: si hay un SMTP lanzado por `operar-smtp.sh`, lo detiene con `operar-smtp.sh detener`; si el proceso `incidesec-smtp*.jar` no fue lanzado así, **no lo mata a ciegas** y lo informa. La cola durable se recupera al volver a iniciar.
- `estado.sh`: comprueba puertos de Wazuh (1514, 9200, 55000 y 443 del Dashboard), el proceso y el puerto del SMTP (2530), el saludo IMAP `* OK` de Dovecot auxiliar (1143, informativo), el estado de `ufw` (solo lectura de `/etc/ufw/ufw.conf`), y que el backend de Windows responda por el túnel inverso (`http://127.0.0.1:18080/api/auth/me` → 401 de IncideSec = vivo).
- `smtp.sh enviar --de … --para … --asunto … --texto … [--tipo legitimo|phishing|spam]`: envía un correo de prueba **por el SMTP real** (sirve para la matriz de pruebas).

## Seguridad y errores
- Sin secretos en estos archivos. Sin `sudo` salvo Wazuh en `iniciar.sh` sin argumento.
- Errores típicos: `[ERROR 1]` (se ejecutó fuera del repositorio clonado); puerto 2530 ocupado (otro SMTP: no se inicia un segundo); backend sin respuesta (túnel caído: `../ssh/Estado.bat`).
- Recuperación: `estado.sh` → `iniciar.sh smtp` → `smtp.sh logs -f`.

## Subcarpetas
- `demo-correo/` — Dovecot **auxiliar** (IMAP de lectura 127.0.0.1:1143) para ver los Maildir en Thunderbird. Ver `demo-correo/README.md` (línea por línea) y `demo-correo/DEMO_CORREO.md`.
- `systemd/` — propuesta de unidades de usuario y de `linger` (**NO instalada**; solicitud agrupada en su README).
