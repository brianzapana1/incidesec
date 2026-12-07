# control-ubuntu — administrar Ubuntu desde Windows

Sesiones `ssh` **breves o interactivas**, distintas de la sesión permanente de `../ssh/`. Cerrar cualquiera de estas **no** cierra los cinco reenvíos. Piden la contraseña de Ubuntu cada vez (no se guarda; no se crearon claves SSH).

| Archivo | Qué ejecuta en Ubuntu (`~/proyectos/incidesec`) |
|---|---|
| `_config.cmd` | Auxiliar: carga `%LOCALAPPDATA%\IncideSec\ubuntu.cmd`, define `SSHU` = `ssh -o StrictHostKeyChecking=yes usuario@host`. Código 2 si falta o es la plantilla. |
| `Consola-Ubuntu.bat` | `ssh -t … "cd repo && exec bash -l"`: terminal normal (con `-t`, sin `-N`). Salir con `exit`. |
| `Iniciar-Ubuntu.bat` | Si no corre `incidesec-smtp*.jar`: `escenarios/01-local/ubuntu/iniciar.sh smtp`; luego `demo-correo.sh iniciar` (Dovecot auxiliar 1143). No toca Wazuh, no hace `git pull`, no compila. |
| `Estado-Ubuntu.bat` | `ubuntu/estado.sh` + `demo-correo.sh estado`. Solo lectura. |
| `Detener-Ubuntu.bat` | Confirma; `demo-correo.sh detener` y `ubuntu/detener.sh` (solo SMTP; cola y Maildir se conservan; nunca `--wazuh`). |

Todos aceptan `nopause`. Los `.sh` se ejecutan tal cual existen en el repositorio de Ubuntu: si Ubuntu no hizo `git pull --ff-only`, ejecutan la versión que tenga.

Diferencia clave: **túnel** = una sesión larga con reenvíos (`ssh/`). **Control** = una orden y termina (aquí).
