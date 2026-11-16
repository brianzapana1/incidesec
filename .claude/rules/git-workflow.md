# Flujo de Git (regla permanente)

Aplica a toda sesión de Claude Code en este repositorio, con cualquier modelo. Detalle y justificación: `docs/desarrollo/CONVENCIONES_GIT.md`.

- **Cada hito terminado, revisado y probado se cierra con un commit local.** No acumular hitos sin confirmar. Hay autorización permanente del usuario para commits locales de hitos propios, revisados, seguros y con sus pruebas aprobadas; no pedir permiso para cada uno.
- Si una prueba falla, el hito no se cierra ni se confirma. Lo bloqueado queda sin commit y se informa; los commits independientes y seguros no esperan.
- Mensaje: `tipo(alcance): descripción breve` en español. Tipos: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `build`, `ci`, `perf`. `security` no es un tipo: usar `fix(seguridad)` o `fix(<módulo>)`. Cuerpo con pruebas reales y lo NO EJECUTADO. Incompatibilidad: `!` y pie `BREAKING CHANGE:`.
- Antes del commit: `git status`, `git diff`, `git diff --check`; preparar con `git add <rutas>` o `git add -p` (nunca `git add .` ni `-A`); revisar `git diff --cached`; después `git show --stat --oneline HEAD`. Informar hash y finalidad y actualizar el handoff si cambia el estado.
- Ningún commit deja el proyecto sin compilar. Varios commits desde un mismo árbol: compilar cada estado intermedio en una copia temporal fuera del repositorio.
- Nunca confirmar: secretos, `.env`, claves, credenciales V7, volcados de bases, registros, artefactos generados, `/.postman/`, `/postman/`, archivos personales.
- Prohibido sin autorización expresa: `git push`, `reset --hard`, `clean`, `restore`/`checkout --` sobre cambios sin confirmar, `stash` en lugar de commit, `rebase` o `--amend` de commits existentes, `pull` con árbol sucio, `--no-verify`.
- Ramas: `feat/<tema>`, `fix/<tema>`, `chore/<tema>`, `docs/<tema>` desde `main` con el árbol limpio para hitos de más de un commit; `merge --no-ff` al aprobar. No cambiar de rama ni crear worktrees con cambios sin confirmar.
