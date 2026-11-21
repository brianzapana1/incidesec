# Repositorio privado y sincronización Windows ↔ Ubuntu

> **PROPUESTO — NO EJECUTADO.** Al 2026-11-21 no existe ningún remoto (`git remote -v` vacío), no se creó ningún repositorio y no se hizo push. Cada paso requiere la autorización explícita del usuario.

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

## 2. Dos SSH distintos

| | SSH con GitHub | SSH entre Windows y Ubuntu |
|---|---|---|
| Para qué | Que `git push` y `git clone` se autentiquen ante GitHub | Abrir una terminal remota o copiar archivos (`scp`) de la PC a la laptop |
| Servidor | GitHub (`github.com:22`) | Un servidor OpenSSH en la laptop (`openssh-server`). La bitácora de `LINUX_LAPTOP` no registra su instalación: **NO REGISTRADO** |
| Clave | Una clave **por equipo**, con su parte pública registrada en GitHub, en *Settings → SSH and GPG keys* | Una clave de la PC registrada en `~/.ssh/authorized_keys` de la laptop |
| ¿Hace falta para sincronizar? | **Sí**, o en su lugar HTTPS con gestor de credenciales | **No**: cada equipo habla directamente con GitHub |

**Recomendación:** SSH con GitHub, con una clave ed25519 distinta por equipo y protegida con frase de paso. Así, si se pierde uno de los equipos, se revoca solo su clave.

La alternativa en Windows es HTTPS con *Git Credential Manager*, que viene con Git for Windows. Nunca una contraseña o un token dentro de la URL del remoto.

## 3. Primer push desde Windows (pendiente de autorización)

1. En GitHub, crea el repositorio `incidesec`:
   - *Private*;
   - **sin** README, sin `.gitignore` y sin licencia, para que el primer push no choque con un commit que no existe en local.
2. Genera la clave en Windows, si no existe. Usa una frase de paso:
   ```powershell
   ssh-keygen -t ed25519 -C "incidesec-pc-windows"
   ```
3. Copia el contenido de `$env:USERPROFILE\.ssh\id_ed25519.pub` en GitHub, en *Settings → SSH and GPG keys*. Nunca copies el archivo sin `.pub`.
4. Comprueba la autenticación. Debe responder «Hi <usuario>! You've successfully authenticated»:
   ```powershell
   ssh -T git@github.com
   ```
5. Revisa el repositorio justo antes de publicar:
   ```powershell
   git status --short
   git log --oneline -3
   git ls-files | Select-String -Pattern '\.env$|\.pem$|\.key$|local\.psd1|settings\.local'
   ```
   El tercer comando no debe devolver nada.
6. Registra el remoto y publica solo `main`:
   ```powershell
   git remote add origin git@github.com:<usuario>/incidesec.git
   git push -u origin main
   ```
   `-u` hace que `main` siga a `origin/main`, y así los siguientes `git push` y `git pull` no necesitan argumentos.
7. En GitHub, protege `main` en *Settings → Branches*: sin *force push* y sin borrado.

## 4. Clonar en Ubuntu (pendiente)

1. Genera la clave de la laptop y regístrala en GitHub, igual que en §3, pasos 2 a 4:
   ```bash
   ssh-keygen -t ed25519 -C "incidesec-laptop-ubuntu"
   cat ~/.ssh/id_ed25519.pub
   ssh -T git@github.com
   ```
2. Configura Git para que no convierta finales de línea en Linux:
   ```bash
   git config --global core.autocrlf input
   ```
3. Clona fuera de cualquier carpeta sincronizada:
   ```bash
   git clone git@github.com:<usuario>/incidesec.git ~/proyectos/incidesec
   ```
4. Compila y prueba `smtp/` siguiendo `MODULOS/18_SERVIDOR_SMTP_PROPIO/10_IMPLEMENTACION_F1.md` §7. Con el clon, ya no hace falta el ZIP. Registra el resultado como OP-004.
5. Los secretos **no** viajan con el repositorio. Cada equipo los configura por su cuenta: en Windows con DPAPI (`iniciar.ps1`); en Ubuntu, un mecanismo equivalente que todavía no está diseñado.

## 5. Sincronización diaria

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
| Pérdida o robo de un equipo | Revocar su clave en GitHub. La copia en GitHub conserva el trabajo |
| El repositorio de Windows está dentro de OneDrive | OneDrive puede sincronizar `.git/` a medias o bloquear archivos. GitHub pasa a ser la copia de referencia. Conviene clonar en una ruta fuera de OneDrive (decisión del usuario) |
| Finales de línea distintos | `.gitattributes` ya fuerza LF en `*.sh`, `deploy/staging/**` y `gateway/**`. En Ubuntu, `core.autocrlf input` |
| Divergencia entre equipos | `git pull --ff-only` antes de trabajar y push al cerrar cada hito |
| Archivos sin seguimiento que solo existen en Windows | `INCIDESEC_.../` y `Ubuntu/` **no** llegarán a la laptop hasta que se decida versionarlos |
