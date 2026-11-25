# Convenciones de Git de IncideSec

Vigentes desde el 2026-11-15. Se aplican a toda sesión de trabajo, humana o de Claude Code, con cualquier modelo. La versión operativa para Claude Code está en `.claude/rules/git-workflow.md`; si ambas difieren, manda este documento.

## 1. Regla principal

Cada hito terminado, revisado y probado se cierra con un commit local. No se acumulan cambios de varios hitos sin confirmar.

Claude Code tiene autorización permanente del usuario para crear **commits locales** de sus propios hitos cuando el cambio está revisado, es seguro y superó las pruebas que le corresponden. No necesita pedir permiso para cada commit.

Siguen exigiendo autorización expresa cualquier reescritura de historial y todo lo que salga de la máquina local, **salvo** el `git push origin main` autorizado de forma permanente el 2026-11-24 (§1.1).

### 1.1 Publicación en GitHub (autorización permanente, 2026-11-24)

Regla permanente (2026-11-24): commit **y** `git push origin main` al repositorio privado `https://github.com/brianzapana1/incidesec.git` tras cada cambio, tarea o hito autorizado y verificado, sin pedir permiso para cada uno. Flujo: `git status`; comprobar `main` frente a `origin/main` (`git fetch` y `git rev-list --left-right --count main...origin/main`); trabajo; verificación y pruebas que correspondan; documentación; revisión de lo que se versiona; commit; `git push origin main`; comprobar que `origin/main` = `HEAD`. Si hay divergencia con `origin/main` o cambios inesperados, detenerse y explicar. No autoriza nuevas funcionalidades, dependencias ni infraestructura fuera del alcance pedido. Prohibidos siempre: `--force`, reescribir historial, borrar ramas, descartar trabajo ajeno, resolver conflictos ambiguos sin consultar, cambiar la visibilidad del repositorio, y publicar código incompleto, con pruebas fallidas, secretos, credenciales, `.env`, correos reales, colas SMTP, registros sensibles, bases operativas o artefactos generados. Sin CI/CD, GitHub Actions ni despliegues automáticos sin autorización. Windows desarrolla y publica; Ubuntu solo descarga (`git pull --ff-only`), compila, ejecuta y prueba.

Detalle del flujo Windows → GitHub → Ubuntu: `docs_maestra/INFRAESTRUCTURA_GIT/03_REPOSITORIO_PRIVADO_Y_SINCRONIZACION.md` §5.

## 2. Mensajes: Conventional Commits

Formato: `tipo(alcance): descripción breve`

| Tipo | Uso |
|---|---|
| `feat` | Funcionalidad nueva |
| `fix` | Corrección de un defecto |
| `docs` | Solo documentación |
| `refactor` | Reorganización sin cambio funcional previsto |
| `test` | Solo pruebas |
| `chore` | Mantenimiento (scripts, reglas, limpieza) |
| `build` | Construcción, empaquetado y dependencias |
| `ci` | Integración y despliegue continuo |
| `perf` | Optimización de rendimiento |

- `security` **no** se adopta como tipo. Una corrección de seguridad es `fix(seguridad): ...` o `fix(<módulo>): ...`, y el cuerpo explica el riesgo sin detallar cómo explotarlo.
- Alcance: el módulo o área afectada (`ia`, `wazuh`, `notificaciones`, `senales`, `incidentes`, `riesgos`, `seguridad`, `plataforma`, `db`, `frontend`, `postman`, `despliegue`, `git`, `arquitectura`, `pruebas`).
- Descripción: en español, en minúscula, sin punto final, y dice qué cambió. No se aceptan «arreglos», «update» ni «cambios varios».
- Cuerpo (recomendado en commits de código): qué cambia y por qué, pruebas ejecutadas con cifras reales y lo que quedó **NO EJECUTADO**.
- Incompatibilidad deliberada: `tipo(alcance)!: ...` y un pie `BREAKING CHANGE: <qué deja de funcionar y cómo migrar>`.
- Atribución (regla permanente, 2026-11-25; sustituye a la regla anterior que pedía `Co-Authored-By: Claude`): los commits nuevos conservan la identidad Git legítima ya configurada del propietario (`user.name`/`user.email`, sin modificarla) y **no** añaden trailers `Co-authored-by` de Claude ni de sus subagentes, ni mensajes promocionales. Mecanismo: `.claude/settings.json` → `"attribution": { "commit": "" }` (Claude Code ≥ 2.1). Antes de publicar, `git log -1 --format=%B` y `git show -s --format=fuller HEAD` para comprobarlo. Los commits ya publicados no se reescriben. El uso de herramientas de IA se sigue declarando de forma transparente en la documentación académica y metodológica; esta regla solo afecta a los trailers automáticos.

Ejemplos:

```text
feat(notificaciones): registrar avisos internos por organización
fix(wazuh): evitar consultas de organizaciones suspendidas
test(seguridad): verificar aislamiento entre organizaciones
fix(db): corregir transacción de reconstrucción
docs(arquitectura): documentar alternativas de gateway SMTP
chore(git): incorporar convenciones de commits
```

## 3. Procedimiento de cierre de un hito

1. Delimitar un hito pequeño y coherente.
2. Implementarlo.
3. Ejecutar las pruebas pertinentes (`CLAUDE.md`, «Git y flujo de agentes»). Si una falla, el hito no se cierra ni se confirma.
4. Revisar `git status`, `git diff` y `git diff --check`, incluidos archivos nuevos y eliminados.
5. Comprobar que no hay secretos (§5).
6. Preparar solo lo del hito: `git add <rutas concretas>` o `git add -p`. Nunca `git add .` ni `git add -A`.
7. Revisar `git diff --cached` (o `--cached --stat` más las partes dudosas).
8. Crear el commit.
9. Verificar con `git show --stat --oneline HEAD`.
10. Actualizar `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` si el hito cambia el estado del proyecto, e informar hash y finalidad.

Un commit no debe dejar el proyecto sin compilar. Si un archivo mezcla dos hitos, se usa `git add -p`; si no se pueden separar sin riesgo, se confirman juntos y el cuerpo lo dice.

Cuando varios commits salen de un mismo árbol de trabajo, cada estado intermedio se compila antes de confirmarlo en una copia temporal fuera del repositorio (`git archive HEAD` más los archivos del grupo), no cambiando de rama.

## 4. Ramas

- Estado actual: una sola rama, `main`, sin remoto configurado.
- Hitos nuevos de más de un commit o con riesgo: una rama por funcionalidad o corrección, creada desde `main` **con el árbol limpio**: `feat/<tema>`, `fix/<tema>`, `chore/<tema>`, `docs/<tema>` (por ejemplo `feat/gateway-smtp`, `fix/nexo-contexto`, `chore/preparacion-produccion`).
- Integración en `main` con `git merge --no-ff` cuando el hito pasó sus pruebas. Cambios de un solo commit pueden ir directo a `main`.
- No se cambia de rama ni se crean *worktrees* con cambios sin confirmar: primero se confirma o se resuelve el árbol.
- No se reescribe historial compartido. Un commit ya creado se corrige con otro commit, no con `--amend` ni `rebase`.

## 5. Lo que nunca entra en un commit

- `.env` y variantes, claves privadas (`*.pem`, `*.key`, `*.p12`, `*.jks`), credenciales V7, `INCIDESEC_MFA_SECRET`, contraseñas y tokens.
- Respaldos o volcados de bases, datos reales de organizaciones, registros (`*.log`) y capturas con datos locales.
- Artefactos generados: `target/`, `node_modules/`, `dist/`, informes de Playwright.
- `/.postman/` y `/postman/` de la raíz (espacio de trabajo local de Postman). La colección versionada es `backend/postman/`.
- Archivos personales y documentación sin revisar.

Antes de preparar archivos nuevos se revisa su contenido. Los datos sintéticos de las pruebas (por ejemplo los que usa `Redactor`) son aceptables.

## 6. Órdenes prohibidas sin autorización expresa del usuario

`git push` fuera del flujo de §1.1, `git push --force` (siempre), `git reset --hard`, `git clean`, `git restore` o `git checkout --` sobre cambios sin confirmar, `git stash` como sustituto de un commit, `git rebase` sobre commits existentes, `git commit --amend` de commits ya informados, `git pull` con el árbol sucio y `--no-verify`.

Las guías genéricas de Git incluyen estas órdenes como ejemplo; aquí no se ejecutan de forma automática. La seguridad del repositorio prevalece.

## 7. Respaldo

El repositorio vive en una carpeta sincronizada con OneDrive y no tiene remoto. Antes de una reorganización grande:

```bash
B="$LOCALAPPDATA/IncideSec/respaldos/<fecha>_<motivo>"; mkdir -p "$B"
git bundle create "$B/historial.bundle" --all && git bundle verify "$B/historial.bundle"
git diff HEAD --binary --output="$B/cambios.patch"
git ls-files -o --exclude-standard -z | tar --force-local --null -T - -czf "$B/sin-seguimiento.tar.gz"
```

El respaldo queda fuera de OneDrive y del repositorio, y no incluye archivos ignorados (ahí están los secretos). No se prueba con una restauración destructiva: se verifica con `git bundle verify`, el número de archivos del parche y el listado del `tar`.

Pendiente de decisión del usuario: configurar un remoto privado. Hasta entonces el único respaldo del historial es el `bundle`.
