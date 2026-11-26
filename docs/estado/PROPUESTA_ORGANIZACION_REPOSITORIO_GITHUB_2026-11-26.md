# Mapa del repositorio y propuesta de organización de GitHub (2026-11-26)

Estado: **PROPUESTA. No se ejecutó nada** (ni `git rm`, ni `git clean`, ni `reset --hard`, ni borrados, ni force push, ni cambios de historial). F8 sigue en curso: no se retira ninguna carpeta mientras tanto. Todo lo de abajo sale de archivos reales (`git ls-files`, lectura de los archivos y búsquedas de referencias), con la fecha indicada.

**Verificación pedida:** entre `bf895da` (candidata F8) y el HEAD actual solo cambian 7 archivos: `backend/scripts/f8-detener-real.ps1`, `backend/scripts/f8-uuids.ps1` y cinco Markdown de `docs/`. **0 archivos en `smtp/` y 0 en `backend/src`** (`git diff --name-only bf895da HEAD -- smtp backend/src`).

## 1. Qué hay en la raíz (1346 archivos versionados)
| Carpeta o archivo | Archivos | Tipo |
|---|---|---|
| `backend/` | 425 | producto |
| `docs/` | 357 (≈5,3 MB) | documentación (con 10 archivos SQL funcionales) |
| `frontend/` | 212 | producto |
| `docs_maestra/` | 186 (≈4,1 MB) | documentación |
| `smtp/` | 64 | producto |
| `ia/` | 61 | producto |
| `gateway/` | 16 | histórico (correo vía Postfix/Rspamd) |
| `deploy/` | 13 | despliegue |
| `.claude/` | 7 | herramienta de trabajo (Claude Code) |
| `.github/` | 1 | CI |
| `CLAUDE.md`, `.gitignore`, `.gitattributes`, `.gitleaks.toml` | 4 | configuración del repositorio |
`docs/` + `docs_maestra/` son 543 de 1346 archivos (40 %). **No hay `README.md` en la raíz.** Solo existen en tu disco, sin versionar: `.postman/` y `postman/` (ignorados), `Ubuntu/` e `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` (sin rastrear, sin ignorar).

## 2. Elemento por elemento
Leyenda: **Local** = imprescindible para ejecutar IncideSec en tu PC. **Ubu** = lo usa la laptop Ubuntu. **CI** = lo usa `.github/workflows/ci.yml`.

| Elemento | Qué es y qué contiene | Quién lo usa | Local | Ubu | CI / CF / despliegue | Si se retira de GitHub | ¿Solo Windows? | Recomendación |
|---|---|---|---|---|---|---|---|---|
| `.claude/` | Configuración de Claude Code: 4 agentes (`auditor-incidesec`, `documentador-incidesec`, `documentador-incremental-incidesec`, `pruebas-incidesec`), `rules/git-workflow.md`, `skills/doc-sync-incidesec/SKILL.md` y `settings.json` (solo `attribution.commit = ""`). | Claude Code en tu PC; `CLAUDE.md` lo cita | No | No | No | La aplicación no cambia. Otro clon pierde esas reglas (Ubuntu no usa Claude). | **Sí** | Dejar de versionarlo y conservarlo local. Cuidado: `settings.json` es lo que evita la coautoría automática; la copia local se conserva. |
| `.github/workflows/ci.yml` | Integración continua: `backend` (`mvn test` + `package`), `frontend` (tsc, lint, test, build, `pnpm audit` informativo), `gateway` (`unittest` de `gateway/adaptador`), `secretos` (gitleaks con historial completo). Su cabecera dice «PREPARADO, NO EJECUTADO: aún no tiene remoto» (desactualizada: ya hay remoto). No cubre `smtp/` ni `ia/`. | GitHub Actions al hacer push o PR | No | No | **Sí** | Sin él no hay CI. Con él, cada push puede disparar Actions (si están habilitadas en el repositorio: **verificar en la pestaña Actions**). La regla del proyecto prohíbe CI sin autorización. | No | **Decisión del propietario:** deshabilitar Actions o mantener y actualizar. Si `gateway/` o `docs/sql` salen, hay que ajustarlo. |
| `backend/` | Spring Boot 4.1.2 / Java 21: `src` (344), `sql` (48: propuestas V4–V10, BD FINAL, reconstrucción, riesgos, mantenimiento), `scripts` (21: arranque, F8, respaldo/ensayo), `postman` (3), `tools`, `config`, `pom.xml`, `mvnw`. | Todo | **Sí** | No | CI backend; Postman por regla | La aplicación deja de existir | No | Versionar. |
| `frontend/` | React + TypeScript + Vite: `src` (193), `e2e` (6), `public`, configuración TS/Vite. | Navegador (vía Vite o Caddy `dist`) | **Sí** | No | CI frontend; Caddy sirve `dist` | Sin interfaz | No | Versionar. |
| `ia/` | FastAPI + scikit-learn: `incidesec_ia` (30), `servicio` (app FastAPI), `tests` (12), `datos` (11: `README`, 7 manifiestos JSON de fuentes y anotación, una plantilla y un CSV sintético de ejemplo; los corpus están fuera del repo, en `%LOCALAPPDATA%\IncideSec\datos-ia`), `requirements*`. TF-IDF + LinearSVC y similitud coseno. | Backend la llama en `:8090` | **Sí** (clasificador, F8) | No | `deploy/staging/ia.Dockerfile` copia `ia/` | Sin clasificador de correo ni de incidentes | No | Versionar. |
| `smtp/` | Servidor SMTP Java 21 sin dependencias (`incidesec-smtp`): `src/main` (40), `src/test` (12), `scripts` (10: guiones de Ubuntu F2–F4, F5–F7 y F8, escenarios Python, políticas y zona DNS de laboratorio). | Ubuntu; envía al backend | No (el backend funciona sin él) | **Sí** | No | Se pierde el servidor de correo propio y los guiones de validación | No | Versionar. |
| `deploy/` | Ver §3. | Demo por Cloudflare Tunnel y futuro VPS | No | No | Caddy y Docker | No afecta al uso local; se pierde la receta de demo y de staging | Parcialmente | Mantener `deploy/demo-windows/`; `deploy/staging/` es opcional (nunca se ejecutó). |
| `gateway/` | Ver §4. | Una IT del backend y el CI | No | No | CI `gateway` | Falla `GatewayAdaptadorSimulacionIT` (ejecuta `gateway/simulacion/ciclo_simulado.py`) y el job `gateway` | Sí, tras ajustar | Mantener por ahora; ver §6. |
| `docs/` | Informes de pruebas (207), IA (35), arquitectura (31), guía técnica (19), académico (18), **sql (10, funcionales)**, estado (10), despliegue (10), integraciones, aprendizaje, desarrollo, md_desactualizados. Más `docs/IncideSec_Esquema_Completo_34_Tablas.sql` suelto. | Personas; algunos scripts y una prueba unitaria (ver §5) | No, salvo `docs/sql` | No | CI (`mvn test` lee `docs/sql`) | Se rompe lo de §5 | **Sí** (la parte documental) | Dejar de versionar lo estrictamente documental tras mover lo funcional. |
| `docs_maestra/` | Explicación por módulo (171 en `MODULOS`; incluye el servidor SMTP con fichas A–J), `INFRAESTRUCTURA_GIT`, `ARQUITECTURA`, índices y referencias. | Personas, el skill `doc-sync-incidesec` y comentarios de código | No | No | No | No rompe nada ejecutable (solo comentarios). | **Sí** | Dejar de versionar; conservar local. |
| `CLAUDE.md` | 15,9 KB de reglas del repositorio para Claude Code (objetivo, git, BD, seguridad, comandos). | Claude Code al abrir la carpeta | No | No | No | Otro clon no tiene las reglas | **Sí** | Conservar local. |
| `.gitignore` | Qué no se versiona: secretos (`.env`, `*.pem`, `*.key`, `*.p12`), `backend/config/local.psd1`, `/.postman/`, `target/`, `node_modules/`, `*.log`, `*.dump`, `*.eml`, `docs/pruebas/**/raw/`, etc. | Git en cada clon | Sí | Sí | Sí | Sin él, cualquier clon podría subir secretos, volcados o `node_modules` | No | **Debe quedarse en GitHub** (ver §7). |
| `.gitattributes` | Fuerza LF en `*.sh`, `deploy/staging/**` y `gateway/**` (Linux). | Git | Sí | **Sí** | — | Los `.sh` podrían llegar con CRLF y fallar en Ubuntu | No | Mantener. |
| `.gitleaks.toml` | Reglas por defecto de gitleaks y lista de excepciones para datos sintéticos de pruebas. | Job `secretos` del CI | No | No | CI | Sin él, el CI marcaría falsos positivos | No | Mantener mientras exista el CI. |

## 3. `deploy/` y Caddy
**Proxy inverso, en palabras simples.** Es un servidor que recibe las peticiones del navegador en nombre de otros servidores y las reenvía. El navegador habla con un solo origen (un solo host y puerto); detrás, el proxy decide quién responde cada ruta. Sirve aquí porque la cookie `__Host-` con `SameSite=Strict` y el CSRF exigen frontend y `/api` en **un solo origen** (lo dice `deploy/demo-windows/README.md` §1).

**Nuestro `deploy/demo-windows/Caddyfile` (real):**
- Escucha en `http://127.0.0.1:8088` (solo loopback), `auto_https off`, `admin off`; confía en `127.0.0.1` como proxy (`trusted_proxies`) para conservar `X-Forwarded-Proto=https` que pone `cloudflared`.
- `handle /api/*`: máximo 12 MB de cuerpo y `reverse_proxy 127.0.0.1:8080` (backend) con `flush_interval -1` (el streaming del asistente llega al instante).
- Todo lo demás: archivos estáticos de `frontend/dist` (`INCIDESEC_FRONTEND_DIST`) con respaldo a `/index.html` (SPA).
- Cabeceras: HSTS, `nosniff`, `X-Frame-Options DENY`, `Referrer-Policy no-referrer`, Permissions-Policy y una CSP estricta; compresión zstd/gzip solo para tipos conocidos; el registro borra `Cookie`, `Authorization`, `X-Xsrf-Token` y `Set-Cookie`.
- `deploy/staging/Caddyfile` es el mismo diseño para un VPS: dominio público con certificado automático y red interna de Docker.

**Relación con Cloudflare:** el ejemplo `cloudflared-config.yml.ejemplo` define un túnel con un solo `ingress`: `demo.incidesec.mayecy.com → http://127.0.0.1:8088` (y `http_status:404` para lo demás). Cadena: navegador → **Cloudflare Access** (quién puede entrar) → **Cloudflare Tunnel** (conexión saliente, sin puertos abiertos) → `cloudflared` en el PC → **Caddy 8088** → Spring Boot 8080 → PostgreSQL. Nunca se publican 8080, 5432, 5173, 11434, 8090, Wazuh ni SMTP. El estado documentado de esa demo es «PREPARADO, no ejecutado».

**¿Sigue siendo necesario para `app.mayecy.com` solo SUPERADMIN?** Sí, como pieza, y es el lugar natural para la capa de enrutado de D-ACCESO-01: sigue haciendo falta un único origen para la cookie y el CSRF, servir el SPA y poner la CSP. Cambiaría su contenido: en el host de plataforma solo se reenviaría `/api/plataforma/**` (el frontend ya tiene la ruta `/plataforma`) y se devolvería 404 al resto de `/api/*`. **No se modifica hoy** (decisión vigente). Para ello el `handle /api/*` actual (que reenvía todo `/api`) no sirve tal cual.

Contenido completo de `deploy/` (13): `demo-windows/` = `Caddyfile`, `README.md`, `iniciar-demo.ps1`, `preparar-bd.ps1`, `aplicar-v9-staging.ps1`, `cloudflared-config.yml.ejemplo`; `staging/` = `docker-compose.yml`, `backend.Dockerfile` (copia `backend/target/...jar`), `ia.Dockerfile` (copia `ia/`), `Caddyfile`, `.env.ejemplo`, `preparar-bd.sh`, `respaldo.sh`. Imprescindible para uso local: **no**.

## 4. `gateway/` (histórico) frente al SMTP Java
`gateway/` (16 archivos) era el gateway **Postfix + Rspamd + Lua + adaptador Python** probado en Azure: `adaptador/incidesec_adaptador.py` (+ `test_adaptador.py`), `rspamd/incidesec_politicas.lua` (+ `test_...lua`) y `local.d/*.conf`, `scripts/` (instalación de ingesta, políticas y órdenes; `incidesec-postcat`/`postsuper`), `simulacion/ciclo_simulado.py`.

| Función histórica | Quién la hacía | Quién la hace ahora |
|---|---|---|
| Recibir y encolar correo, retener (HOLD), relay | Postfix | `smtp/` (F1–F4: recepción, cola durable, antiabuso, estados) |
| Puntuación, SPF/DKIM/DMARC, símbolos | Rspamd | `smtp/` (F4 análisis `ISC_*`; F7 SPF/DKIM/DMARC y `Authentication-Results`) |
| Aplicar política (ENTREGAR/ADVERTIR/RETENER/RECHAZAR/DIFERIR) | Lua `incidesec_politicas.lua` | `smtp/politicas` (`ClasificadorPoliticas`) |
| Informar eventos a IncideSec; descargar políticas; recibir órdenes LIBERAR/RETENER | adaptador Python + `postcat`/`postsuper` | `smtp/integracion` (`Integracion`, `Outbox`, `PoliticasRemotas`, `Ordenes`, `Evaluaciones`) |
| Decidir con las dos IA antes de entregar | no existía | F8 (`Evaluaciones` + backend + FastAPI + Ollama) |

**Dependencias que conserva** (verificadas): (1) `backend/src/test/.../GatewayAdaptadorSimulacionIT` ejecuta `gateway/simulacion/ciclo_simulado.py`; (2) el job `gateway` del CI; (3) comentarios de paridad en `PoliticaCorreoSimulador.java` y `backend/src/test/resources/politicas/casos-paridad.json` (citan el Lua); (4) la API `/api/ingesta/correo/*` del backend, que el adaptador y el SMTP Java comparten. El gateway de Azure sigue siendo evidencia histórica; no es la vía de entrega definitiva.

## 5. Matriz de dependencias funcionales de `docs/` y `docs_maestra/`
Solo lo **ejecutable** (comentarios y enlaces de Markdown no rompen nada).

| Recurso | Consumidor ejecutable | Consecuencia si sale del HEAD | Destino propuesto |
|---|---|---|---|
| `docs/sql/BASE DE DATOS FINAL 48 TABLAS/` (6 archivos) | `backend/src/test/.../DatosMaestrosSqlTest.java` (línea 50: `../docs/sql/BASE DE DATOS FINAL 48 TABLAS`, corre en `mvn test` y en el CI); `backend/scripts/reconstruir-bd.ps1` (`-CarpetaFinal`); `backend/src/main/resources/application-staging.properties` (comentario) | **Se rompe una prueba unitaria y el CI** y `reconstruir-bd.ps1 -CarpetaFinal` | `backend/sql/esquema/` (`git mv`) y actualizar los 3 consumidores |
| `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` | `backend/scripts/reconstruir-bd.ps1` (ruta por defecto, línea 87); `backend/sql/reconstruccion/00_INSTRUCCIONES.md` | Falla la reconstrucción por defecto | `backend/sql/esquema/` |
| `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql` | `ensayo-sql41.ps1`, `ensayo-v6-v7.ps1`, `ensayo-plataforma.ps1` | Fallan los tres ensayos | `backend/sql/esquema/` |
| `docs/sql/verificacion/*.sql` (2) | ninguno detectado (búsqueda de referencias en scripts, código, CI y deploy) | Ninguno ejecutable | `backend/sql/verificacion/` (junto a los otros SQL) |
| `docs/IncideSec_Esquema_Completo_34_Tablas.sql` | Solo la regla de `CLAUDE.md` («revisar el SQL definitivo»); no ejecutable | Ninguno ejecutable | `backend/sql/esquema/` o archivo histórico local |
| `docs/` y `docs_maestra/` (resto) | Comentarios de `ia/`, `backend/` (propiedades y Java), `smtp/` y de los README; el skill `doc-sync-incidesec` (local) | Enlaces rotos en comentarios | Ninguno; conservar local |
| `backend/postman/` (colección y entorno) | Regla de Postman | — | **No** es de `docs/`; ya está en `backend/` |

## 6. Propuesta
**Se mantiene versionado:** `backend/`, `frontend/`, `ia/`, `smtp/`, `.gitignore`, `.gitattributes`, `.gitleaks.toml`, `.github/` (según la decisión sobre Actions) y `deploy/demo-windows/`. **`deploy/staging/`:** opcional (47 KB entre los dos; nunca ejecutado). **`gateway/`:** mantener mientras `GatewayAdaptadorSimulacionIT` y el job `gateway` existan; archivarlo exigiría retirar esa IT y ese job (cambio de código, requiere aprobación): su peso es de solo 197 KB, el ahorro es pequeño.
**Se deja de versionar** (queda en tu disco): `.claude/`, `CLAUDE.md`, `docs/` y `docs_maestra/` (después de mover a `backend/sql/` los 10 SQL de §5).

**Procedimiento (no ejecutado), con respaldo independiente de Windows y Ubuntu:**
1. **Congelar:** terminar F8 y la validación de Ubuntu; árbol de trabajo limpio; `git fetch` y `0 0` frente a `origin/main`.
2. **Respaldo 1 (Windows, fuera de OneDrive y del repositorio):** `git bundle create <ruta>\incidesec-completo.bundle --all`, y `git bundle verify`; copia del árbol de trabajo de `docs/`, `docs_maestra/`, `.claude/`, `CLAUDE.md`, `Ubuntu/` e `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` en un `.zip`. **Manifiesto SHA-256** de cada archivo con `Get-FileHash -Algorithm SHA256` guardado en un CSV aparte.
3. **Respaldo 2 (Ubuntu):** copiar el bundle y el zip con `scp` a la laptop, repetir `sha256sum -c` contra el manifiesto, y `git clone` desde el bundle en una carpeta temporal para probar que abre. Así existen dos copias en máquinas distintas.
4. **Comprobar dependencias:** en un clon temporal desde el bundle, aplicar el movimiento de los 10 SQL y los cambios de ruta (en una rama o carpeta temporal, no en `main`) y ejecutar `mvn -B -ntp test` (incluye `DatosMaestrosSqlTest`), `reconstruir-bd.ps1 -CarpetaFinal` con base desechable, los tres ensayos (en base temporal) y `pnpm test`/`tsc`/`lint`.
5. **Simular:** `git rm -r --cached --dry-run docs docs_maestra .claude CLAUDE.md` (muestra qué dejaría de rastrear, sin hacerlo).
6. **Ejecutar (solo con tu orden):** `git mv` de los SQL; `git rm -r --cached ...`; añadir esas rutas a `.gitignore`; `git diff --cached --check`; un commit; `git push origin main` (sin `--force`).
7. **Verificar:** `origin/main` = HEAD; en Windows los archivos siguen en disco; en Ubuntu `git pull --ff-only` y compilar.
8. **Rollback:** `git revert <commit>` (nuevo commit que devuelve los archivos al HEAD; no reescribe historial) y/o restaurar desde el bundle o el zip; los archivos locales nunca se tocaron.

## 7. Cómo funciona Git aquí
- **Rastreado vs. no rastreado:** un archivo está *rastreado* si está en el índice/HEAD. Los no rastreados (como `Ubuntu/`) no se suben salvo que los añadas.
- **`.gitignore` solo afecta a archivos NO rastreados.** Si una ruta ya está rastreada, añadirla a `.gitignore` no hace nada; hay que dejar de rastrearla.
- **`git rm --cached <ruta>`:** quita la ruta del índice (el próximo commit la elimina del HEAD) pero **deja el archivo en tu disco**. Después el `.gitignore` evita que vuelva a añadirse por error. Sin `--cached`, borra también el archivo físico (no se propone).
- **`.git/info/exclude`:** igual que `.gitignore`, pero local a tu clon y no versionado; sirve para ocultar cosas personales (por ejemplo, `Ubuntu/`) sin tocar el archivo compartido. Los patrones compartidos del proyecto deben ir en `.gitignore`.
- **Por qué `.gitignore` debe seguir en GitHub:** protege a todos los clones (Ubuntu, otra persona, un clon futuro) contra subir secretos (`*.pem`, `*.key`, `.env`), volcados (`*.dump`), correos (`*.eml`) y `node_modules`/`target`. Si solo existiera en tu PC, cada clon quedaría sin esa protección.
- **Qué pasa en otros clones al recibir el commit que retira archivos:** `git pull --ff-only` **borra esos archivos de su árbol de trabajo** (si no tienen cambios locales; si los tienen, Git se niega y hay que resolverlo). Ubuntu perdería `docs/` y `docs_maestra/` de su carpeta; no los necesita para compilar ni ejecutar `smtp/scripts` (solo aparecen en comentarios).
- **Retirar del HEAD ≠ borrar del historial.** Tras el commit, los archivos siguen en todos los commits anteriores y cualquiera con acceso al repositorio puede verlos (`git show <commit>:ruta`). Quitarlos del historial exigiría reescribirlo (`filter-repo` + `--force`), que está **prohibido** salvo autorización expresa y que invalida los clones. Como el repositorio es privado y ya publicó esos archivos, el beneficio real de esta propuesta es de **orden y tamaño futuro**, no de confidencialidad retroactiva.

## 8. Decisiones pendientes del propietario
1. ¿Dejar de versionar `docs/` y `docs_maestra/` (con los SQL movidos) y `.claude/` y `CLAUDE.md`, o conservar `docs/estado` y los informes que ChatGPT recibe como fuente?
2. ¿Dónde viven los 10 SQL (`backend/sql/esquema/` y `backend/sql/verificacion/`)?
3. ¿Mantener, actualizar o deshabilitar GitHub Actions (y entonces `.gitleaks.toml` y el job `secretos`)?
4. ¿Mantener `gateway/` mientras exista su IT, o aprobar retirar esa IT y el job `gateway`?
5. ¿Mantener `deploy/staging/` (nunca ejecutado)?
6. Aprobar el procedimiento de respaldo (fuera de OneDrive y copia a Ubuntu) antes de empezar; no antes de cerrar F8.
