# Consolidación del repositorio en `main` (2026-11-21)

> **Evidencia real.** Todos los comandos se ejecutaron en Windows 11, en Git Bash y PowerShell, desde la raíz del repositorio. Los resultados se copian de la salida obtenida.
>
> No se hizo push, no se creó ningún remoto, no se eliminó ninguna rama y no se reescribió el historial.

## 1. Estado inicial

| Elemento | Valor | Comando |
|---|---|---|
| Raíz | `C:/Users/zapan/OneDrive/Desktop/Taller de grado II/InsideSec` | `git rev-parse --show-toplevel` |
| Rama actual | `feat/gateway-smtp-control` | `git branch --show-current` |
| HEAD | `2fd509b` | `git rev-parse HEAD` |
| Ramas locales | `main` (`f25016e`) y `feat/gateway-smtp-control` (`2fd509b`) | `git branch -vv` |
| Ramas remotas | Ninguna | `git branch -r` |
| Remotos | Ninguno | `git remote -v` |
| Base común | `f25016e`, igual a `main` | `git merge-base main feat/gateway-smtp-control` |
| Commits solo en `main` / solo en la rama | `0` / `34` | `git rev-list --left-right --count main...feat/gateway-smtp-control` |
| Commits alcanzables | 199 | `git rev-list --all \| wc -l` |
| Modificados | `CLAUDE.md` (+7 líneas) | `git diff --stat` |
| Sin seguimiento | `.claude/agents/documentador-incremental-incidesec.md`, `.claude/skills/`, `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`, `deploy/demo-windows/Caddyfile.bak-20261116-230115`, `docs_maestra/` y `smtp/` (88 archivos en total) | `git status --short` y `git ls-files --others --exclude-standard` |

**Conclusión:** `main` era **antecesora directa** de la rama. No había divergencia, así que el merge no podía tener conflictos.

## 2. Inventario y clasificación

| Ruta | Clase | Motivo |
|---|---|---|
| `backend/`, `frontend/`, `gateway/`, `ia/`, `deploy/`, `docs/` y `.claude/rules/` | VERSIONAR (ya rastreados) | Código y documentación del proyecto. Esta tarea no los modificó |
| `smtp/pom.xml`, `smtp/README.md` y `smtp/src/` | VERSIONAR | Receptor SMTP F1, implementado y probado el 2026-11-20 en una tarea autorizada |
| `docs_maestra/` (64 Markdown) | VERSIONAR | Documentación maestra pedida por el usuario |
| `.claude/skills/doc-sync-incidesec/` y `.claude/agents/documentador-incremental-incidesec.md` | VERSIONAR | Configuración compartible: sin rutas absolutas ni secretos |
| `CLAUDE.md` (+7 líneas) | VERSIONAR | Regla permanente de documentación maestra |
| `.claude/settings.local.json` | IGNORAR (ya ignorado) | Permisos locales de Claude Code en este equipo |
| `backend/config/local.psd1` | SENSIBLE — NO PUBLICAR (ya ignorado) | Configuración local del equipo |
| `.postman/` y `postman/` | IGNORAR (ya ignorados) | Espacio local de Postman. La colección versionada está en `backend/postman/` |
| `backend/target/`, `smtp/target/`, `frontend/dist/`, `frontend/node_modules/`, `frontend/test-results/`, `__pycache__/` e `ia/.pytest_cache/` | GENERADO — NO VERSIONAR (ya ignorados) | Artefactos de compilación y cachés |
| `docs/pruebas/2026-11-12/raw/` | IGNORAR (ya ignorado) | Evidencia cruda con datos locales |
| `ia/datos/anotacion/*.csv` y `ia/datos/vcdb_piloto/*` | IGNORAR (ya ignorados en `ia/.gitignore`) | Datos derivados de VCDB (CC BY-SA 4.0) y anotaciones |
| `deploy/demo-windows/Caddyfile.bak-20261116-230115` | GENERADO — NO VERSIONAR (ignorado desde `3baf0fb`) | Copia manual **idéntica** al `Caddyfile` del commit `5ff6d0d`: no aporta nada que no esté ya en el historial. Sin secretos |
| `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` | HISTÓRICO — REVISAR MANUALMENTE (sin seguimiento) | Propuesta del 2026-11-09 (SQL «SOLO_REVISAR» y un `.docx`) basada en el esquema de 34 tablas. La sustituyó el V1 consolidado de 39 tablas. Sin secretos detectados |
| `Ubuntu/INCIDESEC_PLAN_MAESTRO_SMTP_PROPIO_UBUNTU_F0_F9_2026-11-20.md` | DESCONOCIDO — NO INCORPORAR HASTA ACLARAR (sin seguimiento) | Apareció **durante** esta tarea (fecha del archivo: 2026-11-21 01:04). No figuraba en el estado inicial ni en la petición |

## 3. Auditoría de seguridad

Se usaron solo herramientas ya instaladas (`git`, `grep` y Python). No se instaló ningún escáner. **No se imprimió ningún valor.**

### 3.1 Archivos que se iban a incorporar

Patrones buscados:
- bloques `BEGIN ... PRIVATE KEY`;
- tokens de AWS, GitHub, Slack y Google;
- JWT;
- `usuario:contraseña@` en URL;
- asignaciones literales a `password`, `secret`, `token` o `api_key`;
- `AccountKey=` y `client_secret` de Azure y Cloudflare;
- Machine ID y Boot ID.

| Hallazgo | Ruta | Severidad | Conclusión |
|---|---|---|---|
| Hex de 64 caracteres | `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/ARCHIVOS/06_PRUEBAS.md:100` | Ninguna | Es la huella SHA-256 del mensaje de prueba de `smtplib`, no un secreto |
| Direcciones `@gmail.com` | `smtp/src/test/...`, `18/ARCHIVOS/01_ARRANQUE.md` y `05_RECEPCION_Y_DESTINATARIOS.md` | Ninguna | Ficticias (`alguien@`, `yo@`): prueban que se rechaza un dominio ajeno |
| IP `100.90.235.64` | `docs_maestra/03_ESTADO_Y_DECISIONES_VIGENTES.md` | Baja | IP de Tailscale (rango CGNAT, no enrutable en Internet). Ya estaba en 3 commits anteriores |
| Rutas absolutas del usuario | — | — | Ninguna |
| Enlaces Markdown relativos rotos | — | — | 0 de 5 |

### 3.2 Historial completo (199 commits, todas las ramas)

Comando: `git log --all -p` filtrado con los mismos patrones. Solo se registraron el tipo, la ruta y el commit. Cada hallazgo se revisó con los valores enmascarados.

| Ruta (commit) | Tipo aparente | Conclusión |
|---|---|---|
| `backend/.../ia/servicio/ChatUnitariasTest.java` (`e871c21`) | Clave privada, token AWS, JWT y credencial en URL | Entrada **sintética** de la prueba del `Redactor` (por ejemplo `-----BEGIN ... PRIVATE KEY-----\nMIIE` y `http://usuario:clave@...`) |
| `backend/.../seguridad/SesionCookieIT.java` (`71b3363`) | JWT | Token falso que se usa para probar que un JWT se **rechaza** (401) |
| `PlataformaSesionFilter.java`, `ClienteIa.java` e `ia/servicio/app.py` | Asignación a `*_TOKEN` | Nombres de atributo o de cabecera, no valores |
| `PlataformaUnitariasTest.java`, `SesionJwtConverterTest.java`, `auth.test.tsx`, `plataforma.test.tsx` y `helpers.tsx` | Contraseña o token literal | Datos de prueba |
| `frontend/src/i18n/locales/es.ts` y `en.ts` | `password:` | Textos de interfaz («Contraseña») |
| `deploy/staging/.env.ejemplo` (todas sus versiones) | Variables de secretos | Solo marcadores `CAMBIAR-...` o valores vacíos |
| `backend/postman/IncideSec_local.postman_environment.json` (todas sus versiones) | `password*` | Valores vacíos |
| Archivos `.env`, `.pem`, `.key`, `.p12`, `.jks`, `id_rsa`, `.dump` o `.kdbx` | — | **Nunca** se confirmaron |

**Resultado: no hay credenciales reales en el historial.** La preparación del push puede seguir.

### 3.3 Datos de infraestructura identificables (no son secretos)

- `57.156.57.102`, probablemente la IP pública de la VM de Azure, aparece en 8 archivos rastreados: 2 de `docs/integraciones/` y 6 de `docs/pruebas/`.
- `docs/despliegue/NUBE_GRATUITA_GO_NOGO.md` menciona `trycloudflare.com` (Cloudflare Quick Tunnel).

Severidad **media si el repositorio fuera público**: facilitan localizar el servidor. En un repositorio **privado** son aceptables. Si alguna vez se hace público, hay que revisarlos antes.

## 4. Cambios en `.gitignore` (`3baf0fb`)

| Patrón | Motivo |
|---|---|
| `*.bak`, `*.bak-*` | Copias manuales, como el `Caddyfile.bak-20261116-230115` |
| `*.dump` | Volcados de `pg_dump -Fc`. El procedimiento de `INCIDESEC_.../LEEME` los guarda fuera del repositorio, pero así quedan protegidos si alguien los crea dentro |
| `.venv/`, `venv/` | Entornos virtuales de Python en cualquier carpeta. `ia/.gitignore` solo cubría `ia/.venv/` |
| `*.tmp`, `*.swp`, `*~` | Temporales de editores |
| `*.eml`, `*.mbox` | Mensajes de correo guardados por el futuro servidor SMTP propio (F2) o por pruebas. Hoy no hay ningún `.eml` versionado; un *fixture* futuro necesitaría una excepción `!` |

Antes del commit se comprobó que `git ls-files -ci --exclude-standard` estaba vacío: ningún archivo ya rastreado queda ignorado. Ya estaban cubiertos: `.env*`, claves, `secrets/`, `target/`, `node_modules/`, `__pycache__/`, `dist/`, `build/`, `*.log`, `.idea/`, `.vscode/`, `.postman/` y la configuración local de Claude Code.

## 5. Pruebas antes del commit de código

`smtp/` era el único código nuevo. Se probó sin bases de datos ni servicios externos:

```powershell
mvn -B -ntp -o -q test-compile          # rc=0
java -cp "target/classes;target/test-classes" com.incidesec.smtp.PruebasSmtp
# Pruebas ejecutadas: 56, correctas: 56, fallos: 0   (rc=0)
```

Se usó `test-compile` y no `clean package`. El `clean` falló porque el JAR `smtp/target/incidesec-smtp-0.1.0-F1.jar` está abierto por un servidor F1 que sigue en ejecución: proceso `java -jar` 41652, escuchando en `127.0.0.1:2525`. **No se detuvo ese proceso.**

No se ejecutaron las pruebas del backend ni del frontend: esta tarea no cambió su código.

## 6. Commits creados (en `feat/gateway-smtp-control`)

| Hash | Mensaje | Contenido |
|---|---|---|
| `3baf0fb` | `chore(git): ignorar respaldos, volcados, entornos virtuales, temporales y mensajes de correo` | `.gitignore` (+18 líneas) |
| `bf9571c` | `feat(smtp): receptor SMTP F1 de laboratorio en Java 21 (...)` | `smtp/`: 18 archivos, 1889 líneas |
| `4f4e506` | `docs(claude): regla de documentación maestra, skill doc-sync-incidesec y agente documentador incremental` | `CLAUDE.md`, la skill y el agente: 3 archivos, 159 líneas |
| `b38fa67` | `docs(maestra): documentación maestra de IncideSec (...)` | `docs_maestra/`: 64 archivos, 17 438 líneas |

Antes de cada commit se revisaron `git diff --cached --stat`, `--check` y `--name-only`. `--check` encontró espacios en tres líneas en blanco de `18_SERVIDOR_SMTP_PROPIO`, y se quitaron (solo formato).

Los avisos `LF will be replaced by CRLF` se deben a `core.autocrlf=true`. El repositorio guarda LF, y Windows muestra CRLF en la copia de trabajo.

## 7. Integración en `main`

```bash
git tag respaldo/main-antes-consolidacion-2026-11-21 f25016e
git tag respaldo/feat-gateway-smtp-control-2026-11-21 b38fa67
git switch main
git merge --no-ff feat/gateway-smtp-control -m "merge: integrar feat/gateway-smtp-control en main (...)"
```

- **`git tag <nombre> <commit>`** crea una referencia fija al commit. Es la referencia de recuperación: no mueve ni borra nada.
- **`git switch main`** cambia HEAD a `main` y pone en disco la versión de `main`. Los archivos sin seguimiento (`INCIDESEC_.../` y `Ubuntu/`) y los ignorados (`smtp/target/`) **no se tocan**.
- **`git merge --no-ff`** crea el commit de merge aunque el *fast-forward* fuera posible, según `docs/desarrollo/CONVENCIONES_GIT.md`.

Resultado:
- commit de merge `b528228`, sin conflictos;
- `git rev-parse main^{tree}` es igual a `git rev-parse feat/gateway-smtp-control^{tree}`: el contenido es **idéntico**;
- la rama `feat/gateway-smtp-control` sigue en `b38fa67`, **no eliminada**;
- `Caddyfile.bak-20261116-230115`, `INCIDESEC_.../` y `Ubuntu/` siguen en disco.

El documento que estás leyendo y su índice se confirmaron después, directamente en `main`. La convención permite que un cambio de un solo commit vaya directo a `main`. El hash final está en el informe de cierre.

## 8. Lo que no se hizo

- `git push`, crear remotos o repositorios, `fetch` y `pull`.
- Eliminar ramas, reescribir el historial, `reset --hard`, `clean` o `stash`.
- Modificar código productivo: el backend, el frontend, el gateway y la IA no cambiaron.
- Actualizar `docs/estado/ESTADO_ACTUAL.md`: queda fuera del alcance autorizado («documentación dentro de `docs_maestra/`»).
