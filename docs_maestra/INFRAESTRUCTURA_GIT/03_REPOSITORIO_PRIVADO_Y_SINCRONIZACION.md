# Repositorio privado y sincronización Windows ↔ Ubuntu

> **Estado (2026-11-24):** el repositorio privado `https://github.com/brianzapana1/incidesec.git` **existe y está vacío** (lo creó el estudiante). Autenticación en Windows: **HTTPS con Git Credential Manager** (decisión del estudiante). El remoto **no** está configurado y **no** se hizo push: los ejecuta el estudiante (§3). Historial: al 2026-11-21 no existía ningún remoto ni repositorio.

## 1. Propuesta

| Aspecto | Propuesta |
|---|---|
| Nombre del repositorio | `incidesec` (alternativa: `incidesec-tesis`) |
| Servicio | GitHub, con visibilidad **Private** |
| Rama principal | `main`, que contiene la consolidación del 2026-11-21 (`b528228` más el commit de este documento) |
| Qué contiene | `backend/`, `frontend/`, `gateway/`, `ia/`, `smtp/`, `deploy/`, `docs/`, `docs_maestra/`, `CLAUDE.md`, `.claude/agents/`, `.claude/rules/`, `.claude/skills/`, `.gitignore` y `.gitattributes` |
| Qué excluye (`.gitignore`) | Secretos (`.env*`, claves y `secrets/`), `backend/config/local.psd1`, `.claude/settings.local.json`, `.postman/` y `postman/`, artefactos (`target/`, `node_modules/` y `dist/`), cachés, registros, respaldos, temporales, mensajes de correo y los datos VCDB de `ia/` |
| Qué queda fuera sin estar ignorado | `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` y `Ubuntu/`, hasta que el usuario decida |
| Etiquetas `respaldo/*` | Solo locales. `git push` no las sube si no se piden |
| Rama `feat/gateway-smtp-control` | Opcional: ya está contenida en `main` |

## 2. Conexiones distintas: SSH y HTTPS

> Tabla original del 2026-11-21. Desde el 2026-11-24, la columna «SSH con GitHub» **no** se usa en Windows (HTTPS con GCM, abajo). En Ubuntu sigue siendo la opción B de §4.

| | SSH con GitHub | SSH entre Windows y Ubuntu |
|---|---|---|
| Para qué | Que `git push` y `git clone` se autentiquen ante GitHub | Abrir una terminal remota o copiar archivos (`scp`) de la PC a la laptop |
| Servidor | GitHub (`github.com:22`) | Un servidor OpenSSH en la laptop (`openssh-server`). El 2026-11-24 el estudiante declaró `sshd` en escucha en el 22 y una conexión desde Windows (F0-SSH-01, sin salida archivada); autenticación por clave y endurecimiento **no verificados** |
| Clave | Una clave **por equipo**, con su parte pública registrada en GitHub, en *Settings → SSH and GPG keys* | Una clave de la PC registrada en `~/.ssh/authorized_keys` de la laptop |
| ¿Hace falta para sincronizar? | **Sí**, o en su lugar HTTPS con gestor de credenciales | **No**: cada equipo habla directamente con GitHub |

**Decisión del estudiante (2026-11-24): en Windows se usa HTTPS con Git Credential Manager (GCM). No se generan claves SSH para GitHub.**

- La conexión SSH **Windows → Ubuntu** se mantiene, solo para administrar la laptop (F0-SSH-01).
- La autenticación **Ubuntu → GitHub** se decide aparte (§4), sin instalar nada sin aprobación.
- Son tres conexiones distintas y no se mezclan:

| Conexión | Protocolo | Para qué | Credencial |
|---|---|---|---|
| Windows → GitHub | HTTPS (TLS al puerto 443 de `github.com`) | `git push` y `git fetch` del repositorio | Autorización por navegador guardada por GCM en el Administrador de credenciales de Windows |
| Windows → Ubuntu | SSH (puerto 22 de `192.168.18.6`) | Terminal remota, `scp` y túnel `-L` para probar F1 | Usuario de la laptop (y su clave, si se configura) |
| Ubuntu → GitHub | Por decidir (§4) | `git clone` y `git pull` | Por decidir; nunca la misma credencial copiada de Windows |

### 2.1 Conceptos

**Estado verificado por el estudiante el 2026-11-24:**
- `git version 2.53.0.windows.2`;
- `git config --show-origin --get credential.helper` → `file:C:/Program Files/Git/etc/gitconfig manager`. El ayudante de credenciales es GCM, configurado en el nivel de sistema por el instalador de Git for Windows.

**HTTPS frente a SSH:**
- **HTTPS** autentica a la **persona** ante GitHub con un token OAuth que GCM obtiene tras iniciar sesión en el navegador.
- **SSH** autentica a un **equipo** con un par de claves: la pública se registra en GitHub y la privada queda en el disco.
- Los dos cifran el transporte. Para un solo equipo Windows con GCM ya instalado, HTTPS no exige crear, proteger ni revocar claves. Por eso **no es obligatorio** generar claves SSH.

**TLS:** HTTPS es HTTP dentro de TLS.
- Git comprueba el certificado de `github.com` contra las autoridades de confianza de Windows.
- Así el cliente sabe que habla con GitHub, y nadie en la red puede leer ni alterar lo que viaja.
- **No** se desactiva nunca la verificación (`http.sslVerify=false`).

**Autorización por navegador:**
1. La primera vez que Git necesita credenciales, GCM abre una ventana para elegir *Sign in with your browser*.
2. GitHub pide iniciar sesión (y el segundo factor, si está activo) y autorizar a «Git Credential Manager».
3. GCM recibe un token y lo guarda **cifrado** en el Administrador de credenciales de Windows, con el nombre `git:https://github.com`.
4. La contraseña de GitHub nunca pasa por Git.

**Gestión de las credenciales:**
- **Ver:** Panel de control → Administrador de credenciales → Credenciales de Windows.
- **Revocar** si se pierde el equipo: en GitHub, *Settings → Applications → Authorized OAuth Apps → Git Credential Manager → Revoke*. Después, borrar la entrada local.
- **No exponerlas:**
  - nunca un token o una contraseña en la URL (`https://usuario:token@github.com/...` queda en `.git/config`, en el historial de PowerShell y en los registros);
  - no pegar tokens en el chat ni en documentos;
  - no ejecutar `git config credential.helper store`, que guarda el token **en claro** en `~/.git-credentials`;
  - `git remote -v` debe mostrar la URL limpia.

**`origin`:** es el nombre convencional del remoto principal, un alias local de la URL `https://github.com/brianzapana1/incidesec.git`. Se guarda en `.git/config` y no viaja al repositorio.

**Rama de seguimiento (*upstream*):** relaciona la rama local `main` con `origin/main`, que es la copia local de la última posición conocida de `main` en GitHub. Con ella, `git status` dice «ahead 3» o «behind 1», y `git push` o `git pull` no necesitan argumentos.

**`git push -u origin main`:**
- envía a `origin` los commits de `main` que GitHub no tiene;
- crea allí la rama `main` si no existe;
- con `-u` (`--set-upstream`), registra `origin/main` como rama de seguimiento de `main`.
- Solo publica **esa** rama: no sube `feat/gateway-smtp-control` ni las etiquetas `respaldo/*`.

**`clone`, `pull` y `push`:**

| Orden | Dirección | Qué hace |
|---|---|---|
| `git clone <url>` | GitHub → equipo nuevo | Copia el repositorio completo, crea `origin` y deja `main` siguiendo a `origin/main`. Se usa **una vez** por equipo |
| `git pull --ff-only` | GitHub → equipo | `fetch` más un avance rápido de la rama local. Falla, en lugar de mezclar, si los dos lados divergieron |
| `git push` | Equipo → GitHub | Publica los commits locales. GitHub lo rechaza si la rama remota tiene commits que el equipo no tiene |

## 3. Primer push desde Windows (lo ejecuta el estudiante)

El repositorio privado ya existe y está **vacío**: `https://github.com/brianzapana1/incidesec.git` (creado por el estudiante el 2026-11-24). El remoto **no** está configurado todavía, y Claude no lo configura.

1. Revisa el estado antes de publicar:
   ```powershell
   git status --short
   git branch --show-current          # debe decir main
   git log --oneline -8
   git remote -v                      # vacío
   git ls-files | Select-String -Pattern '\.env$|\.pem$|\.key$|\.p12$|\.pfx$|\.eml$|local\.psd1|settings\.local|id_ed25519|id_rsa'
   ```
   El último comando no debe devolver nada.
2. Registra el remoto, con la URL limpia:
   ```powershell
   git remote add origin https://github.com/brianzapana1/incidesec.git
   git remote -v
   ```
3. Publica solo `main`:
   ```powershell
   git push -u origin main
   ```
   La primera vez, GCM abre la autorización por navegador. Acepta solo si la página es `github.com` y la aplicación es «Git Credential Manager».
4. Comprueba:
   ```powershell
   git status                         # "Your branch is up to date with 'origin/main'"
   git log --oneline -1 origin/main   # el mismo hash que main
   ```
5. En GitHub:
   - comprueba que el repositorio sigue siendo **Private**;
   - protege `main` en *Settings → Branches* (sin *force push* y sin borrado).

## 4. Clonar en Ubuntu (pendiente; método de autenticación por decidir)

Un repositorio privado exige autenticarse también para clonar. Con lo ya instalado en Ubuntu (Git 2.43.0 y el cliente OpenSSH que trae el sistema) hay dos caminos. Ninguno requiere instalar paquetes:

| Opción | Cómo | Ventajas | Riesgos |
|---|---|---|---|
| A. HTTPS con un *fine-grained personal access token* | Crear en GitHub un token limitado a `brianzapana1/incidesec`, con permiso *Contents: Read and write* y una caducidad corta. Pegarlo cuando `git clone` pida la contraseña. Para no repetirlo: `git config --global credential.helper 'cache --timeout=3600'` (en memoria, una hora) | La misma URL HTTPS que en Windows | El token es un secreto: nunca en la URL, ni en archivos, ni en el chat. **No** usar `credential.helper store` |
| B. SSH con una clave **solo de la laptop** | `ssh-keygen -t ed25519 -C "incidesec-laptop-ubuntu"` (con frase de paso); registrar la `.pub` en GitHub; `git clone git@github.com:brianzapana1/incidesec.git` | Sin tokens que caduquen; se revoca solo esa clave | Es una clave más que proteger. Esta decisión no afecta a Windows, que sigue con HTTPS |

Cuando el estudiante elija una opción:
```bash
git config --global core.autocrlf input
git clone https://github.com/brianzapana1/incidesec.git ~/proyectos/incidesec     # opción A
cd ~/proyectos/incidesec
git log -1 --format='%H %s'      # debe coincidir con el hash publicado desde Windows
```
Después: compilar y validar `smtp/` según `MODULOS/18_SERVIDOR_SMTP_PROPIO/10_IMPLEMENTACION_F1.md` §7, y registrar el resultado como OP-004.

Los secretos **no** viajan con el repositorio. Cada equipo los configura por su cuenta: en Windows, con DPAPI (`iniciar.ps1`); en Ubuntu, con un mecanismo equivalente que todavía no está diseñado.

## 5. Sincronización diaria

> **Estado (2026-11-24):** `main` está publicado en `origin` y clonado en Ubuntu (`~/proyectos/incidesec`, `git log -1` = `24fb61d`, declarado por el estudiante). En Ubuntu, la autenticación con GitHub se resolvió con el inicio de sesión de GitHub CLI.
>
> **Autorización permanente (2026-11-24):** Claude hace commit **y** `git push origin main` tras cada trabajo autorizado y verificado (`docs/desarrollo/CONVENCIONES_GIT.md` §1.1).

| Equipo | Papel | Órdenes |
|---|---|---|
| Windows | Desarrollo, correcciones, pruebas, documentación, commits y push | `git fetch`, comparar con `origin/main`, `git push origin main` |
| GitHub (privado) | Repositorio central: historial y versiones verificables | — |
| Ubuntu | Descarga, compilación, ejecución, pruebas y evidencias. **No** desarrolla ni publica en `main` | `git pull --ff-only` |

Un push **no** despliega nada en Ubuntu: el estudiante actualiza la copia y ejecuta lo que corresponda. No hay CI/CD ni GitHub Actions.

Regla: **un solo equipo trabaja a la vez sobre `main`**. Antes de empezar se baja lo último, y al terminar un hito se sube.

```bash
# Al empezar, en cualquier equipo
git status --short        # debe estar limpio
git pull --ff-only        # falla en lugar de crear un merge si hay divergencia

# Al cerrar un hito (commit local según CONVENCIONES_GIT.md)
git push
```

- `--ff-only` evita merges accidentales. Si falla, los dos equipos hicieron commits distintos: se revisa con `git fetch` y `git log --oneline --graph main origin/main`, y se integra a mano.
- No uses `git push --force` sobre `main`.

## 6. Riesgos y medidas

| Riesgo | Medida |
|---|---|
| Publicar un secreto | `.gitignore`, rutas explícitas en `git add` y la revisión de §3, paso 5. Si ocurre, **revoca** el secreto primero |
| El repositorio pasa a público por error | Mantenerlo *Private*. Antes de cualquier cambio de visibilidad, revisar `57.156.57.102` y los dominios (`02_CONSOLIDACION_MAIN_2026-11-21.md` §3.3) |
| Pérdida o robo de un equipo | Revocar su credencial en GitHub: la autorización OAuth de GCM (Windows) o la clave o el token de la laptop. La copia en GitHub conserva el trabajo |
| El repositorio de Windows está dentro de OneDrive | OneDrive puede sincronizar `.git/` a medias o bloquear archivos. GitHub pasa a ser la copia de referencia. Conviene clonar en una ruta fuera de OneDrive (decisión del usuario) |
| Finales de línea distintos | `.gitattributes` ya fuerza LF en `*.sh`, `deploy/staging/**` y `gateway/**`. En Ubuntu, `core.autocrlf input` |
| Divergencia entre equipos | `git pull --ff-only` antes de trabajar y push al cerrar cada hito |
| Archivos sin seguimiento que solo existen en Windows | `INCIDESEC_.../` y `Ubuntu/` **no** llegarán a la laptop hasta que se decida versionarlos |
