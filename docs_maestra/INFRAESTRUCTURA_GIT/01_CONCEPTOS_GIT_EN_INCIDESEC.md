# Git en IncideSec: conceptos con las operaciones reales

> Cada concepto se explica con lo que **realmente** se hizo en el repositorio el 2026-11-21 (ver `02_CONSOLIDACION_MAIN_2026-11-21.md`). Lo que todavía no se hizo (fetch, pull, push y remotos) se marca **NO EJECUTADO**.

## 1. Git y repositorio

**Git** es un sistema de control de versiones distribuido. Guarda **fotografías** completas del proyecto (commits) y la relación entre ellas, de modo que se puede volver a cualquier estado anterior.

Un **repositorio** es una carpeta de trabajo más su base de datos oculta `.git/`.

- En IncideSec, la raíz real del repositorio es `C:/Users/zapan/OneDrive/Desktop/Taller de grado II/InsideSec`. Se obtuvo con `git rev-parse --show-toplevel`.
- Antes de la consolidación, la base tenía 199 commits alcanzables (`git rev-list --all | wc -l`). Después tiene 204: 4 commits de consolidación y 1 merge. El documento de Git se confirma en un commit aparte, posterior.
- Tamaño de los objetos: 22.57 MiB (`git count-objects -vH`). Ningún archivo del historial supera 1 MB.

## 2. Commit

Un **commit** es una fotografía confirmada. Tiene:
- un identificador (hash SHA-1, por ejemplo `bf9571c`);
- su autor y su fecha;
- un mensaje;
- uno o más **padres** (los commits anteriores).

No se modifica: cambiar un commit crea otro distinto.

- En IncideSec los mensajes siguen *Conventional Commits* en español (`tipo(alcance): descripción`), según `docs/desarrollo/CONVENCIONES_GIT.md`.
- Ejemplo real: `bf9571c feat(smtp): receptor SMTP F1 de laboratorio en Java 21 (...)`. El cuerpo registra las pruebas ejecutadas y lo **no ejecutado**.

## 3. Rama, `main` y HEAD

Una **rama** es un nombre móvil que apunta a un commit. Cada commit nuevo en la rama mueve el nombre hacia adelante.

- **`main`** es la rama principal por convención. Es la que se publicará y la que se clonará en Ubuntu.
- **`feat/gateway-smtp-control`** es la rama de trabajo del gateway y del correo. Se **conserva**: no se eliminó.
- **HEAD** indica «dónde estoy»: normalmente apunta a una rama.
  - Al empezar: HEAD → `feat/gateway-smtp-control` → `2fd509b`.
  - Al terminar: HEAD → `main` → el commit de merge `b528228`, más el commit posterior de este documento.

## 4. Estados de un archivo: *tracked*, *untracked* e *ignored*

| Estado | Significado | Ejemplo real en IncideSec |
|---|---|---|
| *Tracked* (rastreado) | Git lo conoce porque está en algún commit | `backend/pom.xml`; desde `bf9571c`, `smtp/pom.xml` |
| *Untracked* (sin seguimiento) | Está en disco, pero Git no lo guarda | `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` y `Ubuntu/`, que quedaron fuera a propósito |
| *Ignored* (ignorado) | Un patrón de `.gitignore` le dice a Git que no lo ofrezca | `smtp/target/`, `.claude/settings.local.json`, `backend/config/local.psd1` y, desde `3baf0fb`, `deploy/demo-windows/Caddyfile.bak-20261116-230115` |

Un archivo modificado y rastreado aparece como ` M`. Un archivo sin seguimiento aparece como `??`, y uno ignorado como `!!` (con `git status --ignored`).

## 5. Staging (área de preparación) y `git add`

El **staging** es la lista de cambios que entrará en el **próximo** commit. `git add <ruta>` copia el estado actual de esa ruta al staging.

- En IncideSec se usaron **solo rutas explícitas**, nunca `git add .` ni `git add -A`. Ejemplo real: `git add smtp/pom.xml smtp/README.md smtp/src`.
- Esto evita colar archivos no revisados. En esta consolidación apareció `Ubuntu/` durante el trabajo, y no entró precisamente por esa regla.
- Después de `git add` se revisó **siempre** lo preparado:
  - `git diff --cached --stat`: qué archivos y cuántas líneas;
  - `git diff --cached --check`: espacios sobrantes y marcadores de conflicto;
  - `git diff --cached --name-only`: que no haya rutas ajenas.

## 6. `git commit`

`git commit` convierte el staging en un commit nuevo sobre HEAD y mueve la rama.

- Se usó `git commit -F -` para leer el mensaje de varias líneas desde la entrada estándar.
- Después de cada commit se comprobó el resultado con `git show --stat --oneline HEAD`.

## 7. `git merge`, *fast-forward* e historial divergente

`git merge <rama>` integra en la rama actual los commits de otra.

- **Fast-forward:** si la rama actual es antecesora directa de la otra, no hay nada que mezclar. Git puede limitarse a mover el nombre hacia adelante.
- **Historial divergente:** cada rama tiene commits que la otra no tiene. Git crea un **commit de merge** con dos padres, y pueden aparecer conflictos.
- **`--no-ff`:** obliga a crear el commit de merge aunque el *fast-forward* sea posible. Así queda registrado en el historial **qué** se integró y **cuándo**.

En IncideSec:
1. `git merge-base main feat/gateway-smtp-control` devolvió `f25016e`, que es exactamente `main`.
2. `git rev-list --left-right --count main...feat/gateway-smtp-control` devolvió `0 34`: `main` no tenía commits propios.
3. Por tanto **no había divergencia**. Era posible un *fast-forward*.
4. Se aplicó `git merge --no-ff`, como manda `CONVENCIONES_GIT.md` («Integración en `main` con `git merge --no-ff`»).
5. Resultado: el commit de merge `b528228`, sin conflictos. El árbol de `main` quedó **idéntico** al de la rama (`main^{tree}` = `feat/gateway-smtp-control^{tree}`).

## 8. Conflicto

Un **conflicto** ocurre cuando dos ramas cambian las mismas líneas de forma distinta. Git detiene el merge y marca el archivo con `<<<<<<<`, `=======` y `>>>>>>>`, y una persona decide.

- En esta consolidación **no hubo conflictos**, porque no había divergencia (§7).
- La regla del proyecto es no resolverlos descartando una versión en silencio. Si aparecen, se detiene el trabajo y se presentan las alternativas.

## 9. Remoto, `origin`, `fetch`, `pull` y `push` (NO EJECUTADOS)

- Un **remoto** es otra copia del repositorio en otro lugar, por ejemplo GitHub. Se registra con un nombre y una URL.
- **`origin`** es el nombre por defecto del remoto principal.
- **`git fetch`** descarga los commits nuevos del remoto **sin** tocar tus ramas: solo actualiza `origin/main`.
- **`git pull`** equivale a `fetch` más `merge` (o `rebase`) sobre tu rama actual. Puede crear conflictos.
- **`git push`** sube tus commits al remoto y mueve la rama remota.

Estado real: `git remote -v` no devolvió nada y `git branch -r` está vacío. **IncideSec no tiene remotos.** No se ejecutó ningún `fetch`, `pull` ni `push`, porque la publicación no está autorizada. El procedimiento previsto está en `03_REPOSITORIO_PRIVADO_Y_SINCRONIZACION.md`.

## 10. Etiquetas de recuperación

Una **etiqueta** (*tag*) es un nombre fijo para un commit. A diferencia de una rama, no se mueve.

Antes del merge se crearon dos etiquetas ligeras, que permiten volver a los puntos de partida sin reescribir nada:
- `respaldo/main-antes-consolidacion-2026-11-21` → `f25016e` (el `main` original);
- `respaldo/feat-gateway-smtp-control-2026-11-21` → `b38fa67` (la rama ya con los 4 commits de consolidación).

`git push` **no** sube etiquetas salvo que se pida (`--tags` o el nombre de la etiqueta). Quedan solo en este equipo.

## 11. Cómo se protege un repositorio privado

1. **Visibilidad privada** en el servicio (GitHub: *Private*). Solo los colaboradores invitados pueden ver o clonar.
2. **Autenticación fuerte:** cuenta con 2FA y una clave SSH por equipo, o el gestor de credenciales de Git en HTTPS. Nunca una contraseña en la URL.
3. **Pocos colaboradores** y permisos mínimos.
4. **Protección de `main`** en el servicio: sin *force push* y sin borrado de la rama.
5. **Revocación:** si se pierde un equipo, se elimina su clave SSH de la cuenta.

Privado **no** significa seguro para secretos: cualquiera con acceso ve todo el historial, y un cambio de visibilidad lo haría público.

## 12. Cómo se evita publicar secretos

1. **`.gitignore`** excluye por patrón:
   - `.env` y `.env.*` (salvo las plantillas `.env.example` y `deploy/staging/.env.ejemplo`);
   - `*.pem`, `*.key`, `*.p12`, `*.jks` y `secrets/`;
   - `backend/config/local.psd1` y `.claude/settings.local.json`;
   - desde `3baf0fb`, respaldos (`*.bak`, `*.bak-*`, `*.dump`), entornos virtuales, temporales y mensajes de correo (`*.eml`, `*.mbox`).
2. **Secretos fuera del repositorio:** IncideSec los guarda cifrados con DPAPI en `%LOCALAPPDATA%\IncideSec` y los entrega por variables de entorno (`CLAUDE.md`, «Seguridad»).
3. **Rutas explícitas** en `git add` (§5).
4. **Revisión antes de cada commit** con búsquedas de patrones: claves privadas, tokens de proveedores, JWT, credenciales en URL y asignaciones literales de contraseñas.
5. **Revisión del historial completo** antes del primer push. Un secreto borrado en un commit posterior **sigue** en los anteriores. Se hizo el 2026-11-21 sobre los 199 commits: solo hay datos de prueba sintéticos (ver `02_CONSOLIDACION_MAIN_2026-11-21.md` §3).
6. **Si un secreto real llega a un commit:** primero se **revoca** o **rota** el secreto, porque reescribir el historial no deshace una copia que otro ya bajó. Después se decide con el usuario si hace falta reescribir el historial, antes de cualquier push.
