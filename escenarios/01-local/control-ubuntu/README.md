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

---

## Explicación línea por línea (S98, para estudiar)

### `_config.cmd` (9 líneas; auxiliar, no se ejecuta solo)
- **4**: si existe `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` lo carga. Ese archivo (fuera de Git) define `INCIDESEC_UBUNTU_HOST`, `INCIDESEC_UBUNTU_USUARIO` e `INCIDESEC_UBUNTU_REPO`.
- **5**: sin host definido → `[ERROR 2]` y `exit /b 2`.
- **6**: si el usuario sigue siendo la plantilla (`su_usuario_de_ubuntu`) → error 2: obliga a editar el archivo.
- **7–8**: define `SSHU=ssh -o StrictHostKeyChecking=yes usuario@host`. `StrictHostKeyChecking=yes` **rechaza** un host cuya huella no esté ya en `known_hosts`: protege de conectarse a un impostor (no acepta a ciegas). **No** lleva `-N` ni `-T`: son sesiones breves o interactivas, no túneles.
- Los `.bat` hacen `setlocal` **antes** de `call "%~dp0_config.cmd" || exit /b 2`: así `SSHU` y las variables se heredan, y si `_config` falla el `.bat` sale con 2.

### `Consola-Ubuntu.bat` (5 líneas)
- **5**: `%SSHU% -t "cd repo && exec bash -l"`. `-t` pide un terminal interactivo; `cd` entra al repositorio; `exec bash -l` reemplaza la shell por un bash de login (queda como terminal normal). `exit` cierra **solo esta sesión**: los cinco reenvíos de `..\ssh\` no se afectan porque son otro proceso ssh. Pide la contraseña de Ubuntu (no se guarda; no hay claves SSH creadas).

### `Iniciar-Ubuntu.bat` (6 líneas)
- **5**: una sola orden remota: `pgrep -f 'incidesec-smtp.*[.]jar' >/dev/null && echo 'SMTP Java: ya activo' || bash …/iniciar.sh smtp` — `pgrep -f` busca el proceso Java del SMTP (el `[.]` evita que el propio `pgrep` se cuente a sí mismo); si ya vive, no lo duplica; si no, lo inicia con `iniciar.sh smtp`. Luego `&& bash …/demo-correo.sh iniciar` arranca el Dovecot auxiliar (IMAP 127.0.0.1:1143; si el 1143 ya escucha, no inicia otro). **No** toca Wazuh, **no** hace `git pull`, **no** compila.

### `Estado-Ubuntu.bat` (6 líneas, solo lectura)
- **5**: ejecuta `ubuntu/estado.sh` (Wazuh, SMTP, Maildir, claves y alcance del backend de Windows por el túnel inverso) y `demo-correo.sh estado`. El `;` entre ambas hace que la segunda corra aunque la primera falle.

### `Detener-Ubuntu.bat` (8 líneas)
- **5–6**: `choice /m "…" /c SN` pregunta S/N; `if errorlevel 2` (eligió N) → `exit /b 1` sin hacer nada.
- **7**: detiene el Dovecot auxiliar y luego el SMTP (`ubuntu/detener.sh`, que **sin** `--wazuh` nunca detiene Wazuh). La cola durable y el Maildir se conservan: al volver a iniciar, el SMTP recupera lo pendiente.

### Seguridad, errores y recuperación
- Sin secretos en los scripts; la contraseña la escribe la persona en el prompt de ssh.
- Si la huella cambió (`REMOTE HOST IDENTIFICATION HAS CHANGED`) **no** se fuerza: se investiga primero.
- Los `.sh` remotos son los del repositorio de Ubuntu: si ese clon no hizo `git pull --ff-only`, ejecutan la versión que tenga.
- Persistencia tras reinicio de Ubuntu: hoy manual (estos `.bat`); propuesta de unidades systemd de usuario en `..\ubuntu\systemd\` (NO instalada).
