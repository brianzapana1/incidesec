# IncideSec — Reglas del repositorio

## Objetivo
Desarrollar un sistema web de registro,
evaluación de riesgo y seguimiento
trazable de incidentes tecnológicos de
seguridad para MYPES y PYMES bolivianas.

## Continuidad (leer primero)
- Estado vigente: `docs/estado/ESTADO_ACTUAL.md`.
- Decisiones confirmadas: `docs/estado/DECISIONES_TECNICAS.md`.
- Guía del módulo de seguridad: `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`.
- Plantilla de guías de módulo: `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`.
- Último informe de pruebas: `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md`.
- Relevo entre sesiones: `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md`.
- Guía técnica del código (índice `docs/guia_tecnica/00_INDICE.md`): al terminar un módulo, actualizar SOLO el documento afectado de `docs/guia_tecnica/` (ver tabla en `13_COBERTURA_Y_ACTUALIZACION.md`); no regenerarla ni reescribirla por cambios triviales. Documentos archivados: `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`; inventario de Markdown: `docs/guia_tecnica/12_INVENTARIO_MARKDOWN.md`.
- Al terminar cada hito o módulo importante, actualizar ESTADO_ACTUAL.md con hechos comprobados, último commit, pruebas, pendientes y siguiente paso. Actualizar DECISIONES_TECNICAS.md únicamente cuando exista una decisión nueva. Modificar CLAUDE.md solo cuando cambien reglas permanentes. No reescribir estos archivos desde cero ni duplicar información.

- Después de implementar y verificar cada hito funcional o cambio significativo, Claude principal debe invocar explícitamente al subagente documentador-incidesec, entregándole los archivos modificados, el resumen de cambios y los resultados reales de pruebas. La documentación es parte de los criterios de finalización del hito. No presentar el hito como cerrado hasta verificar que los Markdown afectados estén actualizados.

- Cada vez que se implemente o modifique un módulo con endpoints REST, actualizar la colección backend/postman/IncideSec.postman_collection.json, sus ejemplos, scripts de prueba y la documentación de Postman. Mantener las solicitudes anteriores y no incorporar secretos. Informar al usuario que una colección importada previamente en Postman requiere actualización o sincronización explícita.

## Documentación maestra (`docs_maestra/`)
- Después de una tarea autorizada que modifique código o contratos técnicos, y antes de darla por terminada, revisar el diff y sincronizar las secciones afectadas de `docs_maestra/` con la skill `/doc-sync-incidesec`. Para diffs grandes, usar el subagente `documentador-incremental-incidesec`.
- Actualizar solo el contenido realmente afectado y comunicar las rutas modificadas.
- Si no existe documentación para el elemento cambiado, añadir su sección o registrar la cobertura pendiente en el `06_INDICE_METODOS_Y_COBERTURA.md` del módulo.
- No alterar documentación ajena al cambio.
- Índice: `docs_maestra/MODULOS/00_INDICE_MODULOS.md`.

## Git y flujo de agentes
- Regla permanente (2026-11-15): cada hito terminado, revisado y probado se cierra con un commit local, sin pedir permiso para cada uno y sin acumular hitos sin confirmar. Reglas completas: `docs/desarrollo/CONVENCIONES_GIT.md` y `.claude/rules/git-workflow.md`.
- Regla permanente (2026-11-25): los commits nuevos conservan la identidad Git legítima del propietario y no añaden trailers `Co-authored-by` de Claude o sus subagentes ni mensajes promocionales (`.claude/settings.json` → `attribution.commit = ""`); verificar el mensaje y autor (`git show -s --format=fuller HEAD`) antes del push. No reescribir el historial publicado.
- Conventional Commits: `tipo(alcance): descripción` (`feat`, `fix`, `test`, `docs`, `refactor`, `chore`, `build`, `ci`, `perf`). Commit local al cerrar un hito aprobado (código, pruebas, auditoría y documentación verificados), nunca por archivo suelto ni con errores bloqueantes.
- Antes: `git status`, `git diff`, `git diff --check`, `git diff --staged`. Agregar solo archivos del hito (no `git add .`); nunca secretos ni `.postman/`/`postman/`. Sin reescribir commits, sin `reset --hard` ni `clean -fd`. Informar hash y finalidad.
- Regla permanente (2026-11-24): commit **y** `git push origin main` al repositorio privado `https://github.com/brianzapana1/incidesec.git` tras cada cambio, tarea o hito autorizado y verificado, sin pedir permiso para cada uno. Flujo: `git status`; comprobar `main` frente a `origin/main` (`git fetch` y `git rev-list --left-right --count main...origin/main`); trabajo; verificación y pruebas que correspondan; documentación; revisión de lo que se versiona; commit; `git push origin main`; comprobar que `origin/main` = `HEAD`. Si hay divergencia con `origin/main` o cambios inesperados, detenerse y explicar. No autoriza nuevas funcionalidades, dependencias ni infraestructura fuera del alcance pedido. Prohibidos siempre: `--force`, reescribir historial, borrar ramas, descartar trabajo ajeno, resolver conflictos ambiguos sin consultar, cambiar la visibilidad del repositorio, y publicar código incompleto, con pruebas fallidas, secretos, credenciales, `.env`, correos reales, colas SMTP, registros sensibles, bases operativas o artefactos generados. Sin CI/CD, GitHub Actions ni despliegues automáticos sin autorización. Windows desarrolla y publica; Ubuntu solo descarga (`git pull --ff-only`), compila, ejecuta y prueba.
- Hito funcional: Claude principal implementa → `pruebas-incidesec` → `auditor-incidesec` → `documentador-incidesec` (guía, Postman, ESTADO_ACTUAL, DECISIONES, `docs/academico/MATRIZ_TRAZABILIDAD.md`). Claude verifica a los agentes; no declarar aprobado lo que no se ejecutó.
- Cierre de hito que afecte backend, dependencias, configuración, scripts o empaquetado: `pruebas-incidesec` comprueba compilación, unitarias, integración pertinente, JAR ejecutable (`EmpaquetadoIT`) y ARRANQUE REAL con `backend\scripts\probar-arranque.ps1` (HTTP 401 de IncideSec, proceso vivo, sin errores al iniciar). Si el entorno impide la prueba de arranque se informa "NO EJECUTADA", nunca como aprobada; `BUILD SUCCESS` o la existencia del JAR no prueban que el backend arranque. Obligatoria antes de declarar una versión lista para demostración; no por cambios solo de documentación.
- `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` solo cambia por un cambio académico confirmado por el usuario; las discrepancias código/documento se registran, no se ocultan.

## Frontend (`frontend/`)
- Comandos: `pnpm dev` (proxy `/api` -> `localhost:8080`), `pnpm exec tsc -b`, `pnpm lint`, `pnpm test`, `pnpm build`. TypeScript se mantiene en 6.0 (typescript-eslint no soporta 7).
- Arquitectura por funcionalidad (`src/app`, `features/<x>/{api,components,hooks,pages,schemas}`, `shared`, `i18n`, `styles`). HTTP solo en `api/` y `shared/api/http.ts`; sin `fetch` en componentes; no inventar endpoints; el riesgo oficial lo calcula el backend.
- La sesión viaja en una cookie HttpOnly (sesión opaca; el frontend nunca ve el token) con `credentials: 'include'` y la cabecera `X-XSRF-TOKEN` en peticiones no seguras; en `localStorage`/`sessionStorage` solo preferencias NO sensibles de interfaz (idioma, tema claro/oscuro, barra lateral expandida/contraída); prohibido guardar tokens, contraseñas, secretos, códigos MFA o datos privados.
- Ningún texto visible fuera de `src/i18n/locales` (`es.ts` base, `en.ts` tipado por él); cambiar de idioma o tema nunca recarga. Colores solo por tokens (`styles/tokens.css`).
- Los modelos de riesgo no aprobados no se presentan como aprobados en la interfaz.

## Tecnologías
- Backend: Java 21 y Spring Boot (4.1.2).
- Frontend: React, TypeScript, Vite, pnpm.
- Persistencia: PostgreSQL.
- IA: Python, FastAPI, scikit-learn.
- Integraciones: Postfix, Rspamd y Wazuh.

## Arquitectura (resumen)
Monolito modular en capas, API REST stateless. Paquete raíz
`backend/src/main/java/com/incidesec/backend/<modulo>/`; los módulos son `seguridad`, `incidentes`, `riesgos`, `evidencias`, `organizaciones`, `integraciones`, `senales`, `agentes`, `notificaciones` e `ia`:
- `web` y `web/dto`: controladores REST, DTO (records), manejo de errores. Valida entrada y autoriza (`@PreAuthorize`).
- `servicio`: lógica transaccional. Nada de lógica en controladores.
- `repositorio` y `entidad`: JPA/JDBC; las entidades nunca salen por la API.
- `seguridad`: convierte la cookie de sesión opaca en autenticación (valida sesión en BD en cada petición).
- `config`: propiedades, Spring Security, CORS.
- `mfa`: segundo factor por correo (apagado).
Un módulo nuevo repite esta estructura dentro de su propio paquete.

## Base de datos
- **Esquema Académico 1.0 (47 tablas; vigente 48 desde V8, aprobada por el usuario el 2026-11-16)**, línea base congelada el 2026-11-13 (`docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`; adenda V8 en su §9): V1 consolidado (39 tablas, incluye la forma final de V36; `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql`), V4 `credenciales_fuente` y V5 `agentes_wazuh` (2026-11-10, estrategia C), y V6 plataforma (5 tablas) + V7 `credenciales_salientes_fuente` (2026-11-13, una transacción con `backend/scripts/aplicar-v6-v7.ps1`), y V8 `ordenes_correo` más `credenciales_fuente.ambito` (2026-11-16, aplicada en `Incidesec_test` con `backend/scripts/aplicar-sql.ps1`). `Incidesec_test` tiene 48 tablas / 566 columnas / 121 FK / 150 índices / 30 triggers / 11 funciones (tras V8, 2026-11-16; hasta el 2026-11-13 eran 47 / 547 / 115 / 144 / 29); `incidesec_dev` sigue en 34 (ver D-DB-02 y D-DB-41). SQL de instalación nueva: `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` (47 tablas; después V8 para 48). Reconstrucción completa desde cero: `backend/scripts/reconstruir-bd.ps1` y `docs/arquitectura/GUIA_BASE_DATOS_RECONSTRUCCION.md` (D-DB-55). Diccionario y DER: `docs/academico/esquema_1_0/`. Cambios al esquema solo por vulnerabilidad crítica, defecto de integridad, error de diseño comprobado o requisito académico aprobado (§7 de la línea base).
- No recrear ni eliminar el esquema.
- No inventar columnas ni relaciones.
- Revisar el SQL definitivo (`docs/IncideSec_Esquema_Completo_34_Tablas.sql`, versión original de 34 tablas; el estado actual es el de V1) antes de implementar entidades JPA.
- Migraciones únicamente controladas: scripts en `backend/sql/`, nunca ejecutados por la aplicación, con aprobación explícita y respaldo verificable. `ddl-auto=validate`.
- `incidesec_dev`: base de desarrollo. NO escribir en ella; sin pruebas, bootstrap ni datos de prueba.
- `Incidesec_test` (mayúscula inicial, el nombre se compara con `equals`): única base de pruebas, laboratorio y bootstrap.
- Pruebas destructivas o que escriben datos: prohibidas sobre `incidesec_dev`. Las guardas `GuardiaBdPruebas` y `PerfilTestGuard` abortan si la base efectiva no es `Incidesec_test`; `BootstrapRunner` acepta solo `Incidesec_test`, `incidesec_staging` (base NUEVA del staging privado, perfil `staging`, nunca para pruebas; Hito P, D-DEP-01) o una base desechable de reconstrucción `incidesec_recon_[a-z0-9]{8}` (D-DB-55).
- Flyway: PREPARADO y APAGADO (`spring.flyway.enabled=false`). V1 a V3 en `db/migration`, sin adoptar en ninguna base (no hay `flyway_schema_history`). V4 y V5 están aplicadas en `Incidesec_test` por estrategia C (2026-11-10; scripts en `backend/sql/propuestas/`, no en `db/migration`); V3 NO aplicada. La adopción de Flyway requiere autorización y respaldo verificable (`docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md`).

## Comandos (desde `backend/`, PowerShell)
```powershell
mvn -B -ntp test                          # unitarias (*Test), sin PostgreSQL
mvn -B -ntp verify -Pintegracion          # integración (*IT) contra Incidesec_test
mvn -B -ntp -DskipTests package           # jar en target\backend-0.0.1-SNAPSHOT.jar
.\scripts\iniciar.cmd dev|lab [-SoloVerificar] [-Bootstrap solo lab] [-Correo solo lab] [-SinTotp] [-SinLlm]   # arranque cotidiano; lab habilita TOTP siempre y el LLM si Ollama local tiene el modelo (ver docs/arquitectura/GUIA_ARRANQUE_LOCAL.md); lab valida/reconstruye el JAR ejecutable y solo anuncia "DISPONIBLE" tras confirmar HTTP
.\scripts\probar-arranque.ps1 [-Puerto 18080]                          # prueba de arranque del JAR (código 0 = verificado)
.\scripts\reconstruir-bd.ps1 [-Puerto 18082] [-Conservar] [-SinJar]    # reconstrucción desde cero en una base nueva incidesec_recon_xxxxxxxx (requiere CREATEDB; la borra al final salvo -Conservar; no toca Incidesec_test ni incidesec_dev)
.\scripts\iniciar-laboratorio.ps1 [-Bootstrap] [-Reconstruir] [-Puerto 8080]   # servidor de laboratorio (lo usa iniciar.ps1)
.\scripts\mfa-lab.ps1 Cargar|Estado|Exportar|Importar|Olvidar   # claves MFA de laboratorio (DPAPI en %LOCALAPPDATA%\IncideSec; nunca imprime valores; Exportar -Ruta fuera de OneDrive)
```
`iniciar.ps1` guarda los secretos cifrados con DPAPI fuera del repo (`%LOCALAPPDATA%\IncideSec`), apunta `dev` a `incidesec_dev` (solo arranque/lectura; no usarlo para pruebas que escriban) y `lab` a `Incidesec_test`, y nunca ejecuta bootstrap sin `-Bootstrap` explícito (autorizado por el usuario).
Pruebas de integración y laboratorio exigen `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD`. Lista completa: `backend/README.md` §3. No reejecutar toda la suite solo para documentar.

## Seguridad
- Aislamiento entre organizaciones.
- Autenticación y autorización backend.
- Permisos por recurso. Permisos de señales (`SENALES_LEER`, `SENALES_LEER_CONTENIDO`, `SENALES_REVISAR`, `SENALES_ASOCIAR`), fuentes (`FUENTES_LEER`, `FUENTES_GESTIONAR`) y agentes (`AGENTES_LEER`, `AGENTES_SOLICITAR`, `AGENTES_APROBAR`). Asociar o desasociar señales exige además `INCIDENTES_LEER` e `INCIDENTES_SEGUIMIENTO`. Asistencia de IA: `IA_USAR` (solicitar sugerencias y usar el asistente) e `IA_DECIDIR` (aceptar, modificar o rechazar), con `INCIDENTES_LEER` para datos de incidentes.
- Validación de entradas.
- Auditoría de operaciones.
- Evidencias privadas.
- No exponer secretos.
- Secretos (contraseñas de BD, `INCIDESEC_MFA_SECRET`, SMTP, tokens) solo por variables de entorno de la sesión; nunca en archivos versionados, logs, capturas ni mensajes. No existe ni se usa archivo `.env`.
- La organización efectiva sale siempre de la sesión, nunca del cliente. Recurso de otra organización: 404.

## Desarrollo
- Arquitectura modular en capas.
- DTO separados de entidades.
- Servicios transaccionales.
- Código funcional, no esqueletos vacíos.
- Implementación progresiva.
- Pruebas unitarias y de integración.
- Evitar complejidad innecesaria.
- Cada módulo nuevo debe incluir una guía didáctica que describa los archivos, clases, métodos, dependencias, flujo extremo a extremo, tablas, configuración, seguridad, pruebas, Postman y correspondencia con requisitos académicos (usar `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`).
- Por módulo: pruebas unitarias (`*Test`) e integración (`*IT`, etiqueta `integration`), colección Postman actualizada en `backend/postman/`, informe en `docs/pruebas/<fecha>/` y guía en `docs/arquitectura/`.

## Reglas académicas
- Distinguir diseñado, implementado
  y validado.
- No inventar pruebas ni métricas.
- Conservar evidencias reproducibles.
- Respetar los requerimientos existentes.

## Entrega prioritaria
Etapa 3: jueves 12 de noviembre de 2026.
Pruebas unitarias, integración, regresión
y usabilidad.

## Restricciones
- No eliminar datos existentes.
- No ejecutar operaciones destructivas
  sin aprobación explícita.
- No cambiar la arquitectura.
- No inventar funcionalidades.
- Solicitar el SQL si es indispensable.
