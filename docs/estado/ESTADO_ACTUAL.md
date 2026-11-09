# ESTADO_ACTUAL — IncideSec

Actualizado: 2026-11-09 (hito de configuración de organización en backend y frontend, más cierre de pendientes de calidad; commits locales `b5e6436`, `bb6a221`, `4422a9a`; ver §4, §5 y §9). Base: reconstruido el 2026-11-08 leyendo el repositorio. Commit de esta documentación: pendiente de registrar al commitear.
Entrega prioritaria: Etapa 3, jueves 2026-11-12 (pruebas unitarias, integración, regresión y usabilidad).

Regla de lectura: "VALIDADO" solo aparece donde hay un informe con una ejecución real citada. "PROBADO" significa pruebas automatizadas ejecutadas con cifras citadas. Los números de seguridad son los del informe del 2026-11-07; los de incidentes se ejecutaron el 2026-11-08 (§5).

## 1. Objetivo
Sistema web de registro, evaluación de riesgo y seguimiento trazable de incidentes tecnológicos de seguridad para MYPES y PYMES bolivianas (proyecto de grado, Ingeniería de Sistemas).

## 2. Arquitectura real (lo que existe en el repositorio)
- Backend: Java 21, Spring Boot 4.1.2, Spring Security + OAuth2 Resource Server (JWT HS256), JPA/Hibernate, PostgreSQL (driver JDBC), Bean Validation, spring-boot-starter-mail. Monolito modular en capas, paquete raíz `com.incidesec.backend.seguridad`.
- Frontend: `frontend/` (React 19 + TypeScript + Vite 8 + pnpm + Tailwind 4). Login real, sesión con token solo en memoria, layout con rutas protegidas, temas claro/oscuro, ES/EN, incidentes (listado, registro, detalle, estado, acciones) y administración de usuarios, roles y consulta de auditoría sobre `/api/admin` (pantallas sobre endpoints existentes). Probado con `fetch` simulado; no hay E2E, ni pantallas de riesgos o evidencias. Incluye la pantalla de configuración de organización y la identidad visual (ver §4). Detalle: `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`.
- Organizaciones (configuración y logotipo, `bb6a221` backend y `4422a9a` frontend): `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md`.
- IA (Python/FastAPI), Postfix/Rspamd/Wazuh: **no existen en el repositorio** (solo planificados en `CLAUDE.md`).
- Base de datos: esquema integrado de 34 tablas (`docs/IncideSec_Esquema_Completo_34_Tablas.sql`).

## 3. Estructura principal
```
CLAUDE.md                         reglas permanentes (breve)
backend/pom.xml                   dependencias, Surefire (unitarias) y perfil -Pintegracion (Failsafe)
backend/src/main/java/.../seguridad/{config,entidad,repositorio,seguridad,servicio,mfa,web,web/dto}
backend/src/main/resources/       application.properties y application-test.properties
backend/src/main/java/.../incidentes/{entidad,repositorio,servicio,web,web/dto}   módulo de incidentes
backend/src/main/java/.../organizaciones/{entidad,repositorio,servicio,web,web/dto}   configuración de organización y logotipo privado (`bb6a221`)
backend/src/test/java/            35 archivos `*Test`/`*IT` (23 `*Test`, de ellos `PropsTest` es auxiliar; 12 `*IT`) + auxiliares `GuardiaBdPruebas` e `IntegracionBase`; incluye 3 de incidentes y 2 de riesgos (`RiesgoServiceTest`, `RiesgosIT`)
backend/scripts/iniciar.cmd|ps1           arranque cotidiano `dev|lab` (dev -> incidesec_dev, lab -> Incidesec_test; secretos DPAPI; sin bootstrap por defecto)
backend/scripts/iniciar-laboratorio.ps1   arranque de laboratorio contra Incidesec_test (lo reutiliza iniciar.ps1)
backend/config/local.example.psd1         plantilla de configuración no sensible (local.psd1 está ignorado por Git)
backend/sql/                      V35 (MFA), rollback y privilegios mínimos: PREPARADOS, no aplicados
backend/tools/VerificarEsquema.java        verificación JDBC de solo lectura
backend/postman/                  colección (110 peticiones en 13 carpetas, incluida `Organizacion`) y entorno sin secretos
docs/{estado,arquitectura,pruebas}/        documentación viva
frontend/                         aplicación React (login, layout, incidentes, administración; ver `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`)
```

## 4. Módulos y estado
Leyenda: DISEÑADO · IMPLEMENTADO · PROBADO · VALIDADO · PENDIENTE.

| Módulo | Estado | Evidencia |
|---|---|---|
| Autenticación (login, perfil, logout) | VALIDADO | informe final §7, 23/23 llamadas HTTP reales |
| Sesiones revocables, inactividad 30 min, techo 8 h | VALIDADO (con reserva) | `SesionesIT`, `InactividadRealIT`; el fallo del 2026-11-08 se corrigió (causa: instante de emisión truncado a segundos, D38) con regresión `EmisorSesionTest`; suite completa 125/0 tras la corrección; `InactividadRealIT` sigue dependiendo del tiempo real |
| Usuarios, roles, permisos (RF-02) | VALIDADO | `AdminIT`, `RolesAuditoriaIT`, `PoliticaPrivilegiosIT` |
| Aislamiento por organización | VALIDADO | `AdminIT`, `PoliticaPrivilegiosIT`, HTTP real |
| Auditoría append-only + consulta | VALIDADO | `RolesAuditoriaIT`, `AuditoriaBootstrapIT` |
| Bootstrap controlado (solo `Incidesec_test`) | VALIDADO | `BootstrapRunnerTest`, `AuditoriaBootstrapIT`, script |
| Protección contra fuerza bruta (una instancia) | VALIDADO | `FuerzaBrutaIT`, `LimitadorLoginTest` |
| MFA por correo | IMPLEMENTADO, no validado en BD | ver §7 |
| Privilegios mínimos PostgreSQL / anti-TRUNCATE | DISEÑADO (SQL preparado) | `backend/sql/privilegios_minimos_aplicacion.sql` |
| Colección Postman | IMPLEMENTADA, no ejecutada | ver §8 |
| Incidentes (registro, estados, responsable, historial) | IMPLEMENTADO y PROBADO (no VALIDADO: sin Postman ni HTTP real del módulo) | `IncidentesIT` (16), `IncidenteServiceTest` (16), `EstadoIncidenteTest` (3); guía `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md` |
| Evidencias de incidentes, eliminación lógica, filtros avanzados | PENDIENTE | tablas `evidencias` y `activos` existen en el esquema; sin código |
| Evaluación de riesgo y matriz 5x5 (RF-07, RF-08): modelo, evaluación, vigente, historial, incidentes por nivel | IMPLEMENTADO y PROBADO (automatizado). **No VALIDADO**: Postman `8d` no ejecutada; sin modelo real cargado (SQL preparado, no ejecutado); umbrales no aprobados; permisos `RIESGOS_*` pendientes de bootstrap; sin HTTP real del módulo | `RiesgoServiceTest` (13), `RiesgosIT` (19), cierre 2026-11-08 (`docs/pruebas/2026-11-08/reportes/cierre-riesgos/`); guía `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`; informe `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md` |
| Frontend: login, sesión en memoria, layout, rutas protegidas, temas claro/oscuro, ES/EN | IMPLEMENTADO y PROBADO (fetch simulado). **No VALIDADO**: login exitoso contra backend real no comprobado; sin E2E ni usabilidad. La opción «Sistema» se retiró de la interfaz (valor guardado `system` se resuelve una vez) | `frontend/src/features/auth/*`, `frontend/src/shared/api/http.ts`, `frontend/src/shared/theme/*`; `auth.test.tsx` (27), `prefs.test.tsx` (11); `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` |
| Frontend: incidentes (listado, registro, detalle, estado, historial, acciones) | IMPLEMENTADO y PROBADO (fetch simulado). **No VALIDADO** | `incidents.test.tsx` (16); `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` (cita 53 pruebas del hito anterior) |
| Frontend: administración de usuarios, roles y consulta de auditoría | IMPLEMENTADO y PROBADO (fetch simulado). **No VALIDADO**: sin backend real ni E2E. Limitaciones de API: usuarios sin paginación ni filtros (filtros en cliente), sin edición de nombre o correo, sin cambio de contraseña | `frontend/src/features/admin/*`; `admin.test.tsx` (25 contando `it.each`, recuento estático del 2026-11-09); `GUIA_COMPLETA_FRONTEND.md` §17.5 |
| Frontend: etiquetas de permisos en Roles (16 permisos de `Permisos.java`, ES y EN, incluido `ORGANIZACION_CONFIGURAR`) y ayudas y placeholders de rol | IMPLEMENTADO y PROBADO (jsdom). **No VALIDADO**: sin backend real ni revisión visual. Permiso sin traducción cae al código de la API | `frontend/src/features/admin/permisosEtiquetas.ts`, `i18n/locales/{es,en}.ts` (`admin.perm`); `admin.test.tsx` ("etiquetas de permisos" y la validación del código de rol) |
| Frontend: barra lateral colapsable en escritorio y cajón móvil como diálogo modal | IMPLEMENTADO y PROBADO (jsdom). **No VALIDADO** visualmente: sin navegador ni medición de viewport. Cajón como `<dialog>` modal con trampa de Tab, Escape y retorno de foco (commit `b5e6436`; verificado solo en jsdom). Decisión D56; la excepción de storage quedó resuelta en D65 (`CLAUDE.md` actualizado en `b5e6436`) | `app/layouts/AppLayout.tsx`, `shared/components/Logo.tsx` (`Marca reducida`); `admin.test.tsx` ("barra lateral", "el menu movil es un dialogo modal") |
| Frontend: selector de idioma y tema en menú, encabezado de ancho fijo, botón Volver | IMPLEMENTADO y PROBADO (jsdom). **No VALIDADO visualmente**: sin medición de píxeles ni navegador real | `shared/components/MenuSelector.tsx`, `shared/ui/BackButton.tsx`; `prefs.test.tsx`, `BackButton.test.tsx` (3) |
| Configuración de organización (backend): nombre visible, colores, modo, idioma, zona horaria; lectura para autenticados y escritura con `ORGANIZACION_CONFIGURAR` | IMPLEMENTADO y PROBADO (automatizado). **No VALIDADO**: sin HTTP real ni Postman ejecutada; el permiso no está concedido a ningún rol real hasta ejecutar `backend/sql/organizacion/O01_…PROPUESTO.sql` (no ejecutado). Preferencias JSONB y modelo de riesgo predeterminado no se mapean | `OrganizacionIT` (14), `LogoValidadorTest` (5), `LogoAlmacenTest` (1); guía `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md`; decisiones D57–D63, D66 |
| Logotipo privado de organización (subir, leer, reemplazar, retirar) | IMPLEMENTADO y PROBADO (automatizado). **No VALIDADO**: requiere `INCIDESEC_LOGO_DIR` en el servidor (sin ella, 503); el logotipo se guarda sin re-codificar (D59) | `OrganizacionIT` (subida, lectura, retirada, rechazos de SVG/HTML y tamaño), `LogoValidadorTest`; Postman con 11 peticiones no ejecutada |
| Identidad visual por organización en el frontend (pantalla `/organizacion`, colores con contraste AA, idioma y tema predeterminados sin persistir, logotipo en cabecera) | IMPLEMENTADO y PROBADO (jsdom, `fetch` simulado). **No VALIDADO** visualmente: sin navegador ni medición de contraste en pantalla real. Colores solo `--brand`, `--brand-fg`, `--accent` (D61); riesgo y estados no se tematizan | `features/organizacion/*`, `organizacion.test.tsx` (28); decisiones D58, D60, D61, D64; guía `GUIA_COMPLETA_MODULO_ORGANIZACION.md` |
| Frontend: asignación de responsable, evaluación de riesgo, evidencias, señales, Wazuh, reportes, IA | PENDIENTE (sin pantalla o sin backend) | `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §2 |
| Correo (Postfix/Rspamd), Wazuh, IA, reportes | PENDIENTE | — |

## 5. Pruebas
Cifras vigentes del hito de organización (2026-11-09; informe `docs/pruebas/2026-11-09/INFORME_ORGANIZACION_Y_PULIDO_FRONTEND.md`, con nota final de cifras). Ejecutadas por `pruebas-incidesec` y por el agente principal sobre `Incidesec_test`:
- Unitarias (`mvn -B -ntp test`): **157** ejecutadas, 0 fallos, 0 errores, 0 omitidas (151 de la cifra del 2026-11-08 más 6 nuevas: `LogoValidadorTest` 5, `LogoAlmacenTest` 1).
- Integración (`mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`): **139** ejecutadas, 0 fallos, 0 errores, 0 omitidas (125 más `OrganizacionIT` 14).
- Frontend (`pnpm test`, Vitest, `fetch` simulado): **118** pruebas en **7** archivos, todas pasan (`organizacion.test.tsx` 28, `admin.test.tsx` 28, `auth.test.tsx` 27, `incidents.test.tsx` 16, `prefs.test.tsx` 11, `errores.test.ts` 5, `BackButton.test.tsx` 3). Cifras comunicadas por el agente principal; el informe del 2026-11-09 cita 110 (antes de las últimas correcciones, commit `bb6a221`).
- `pnpm exec tsc -b` y `pnpm lint` sin errores; `pnpm build` correcto con bundle JS de ~637 kB (aviso de más de 500 kB, sin *code splitting*).
- No verificado en este hito: HTTP real del módulo, Postman, navegador, concurrencia real de subidas y cambios.
- POR VERIFICAR: el documentador no reejecutó ninguna de estas cifras.

Cifras anteriores (2026-11-08, cierre del módulo de riesgos, tras las correcciones; detalle en `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md`; superadas por las anteriores):
- Unitarias (`mvn -B -ntp test`): **151** ejecutadas, 0 fallos, 0 errores, 0 omitidas.
- Integración (`mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`): **125** ejecutadas, 0 fallos, 0 errores, 0 omitidas.

Historial de la misma fecha, anterior al cierre (superado por lo anterior):
- Unitarias (`mvn -B -ntp test`): **136** ejecutadas, 0 fallos, 0 errores, 0 omitidas (antes 117; +19: `IncidenteServiceTest` 16, `EstadoIncidenteTest` 3).
- Integración (`mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`): **106** ejecutadas, 0 fallos, 0 errores, 0 omitidas (antes 90; +16 de `IncidentesIT`).
- Incidentes: sin HTTP real ni Postman todavía; no hay informe guardado en `docs/pruebas/2026-11-08/` al redactar esta línea.
- Riesgos (cierre 2026-11-08): `RiesgosIT` **19/19** dentro de la suite completa; `RiesgoServiceTest` 13/13; `EmisorSesionTest` 1/1 (regresión de la expiración de sesión). Ejecución anterior a las correcciones: unitarias 149 y `RiesgosIT` 15/15 (`reportes/riesgos/`).
- Suite completa de integración **antes** de las correcciones: 118 ejecutadas, 1 fallo (`InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva`, 401 en lugar de 200 a 1,3 s con ventana de 2 s). Cifra superada por la de 125.
- Causa de `InactividadRealIT`: `TokenService` truncaba el instante de emisión a segundos y `EmisorSesion` calculaba la expiración inicial desde ese valor, así que la ventana de inactividad perdía hasta 1 s según la fracción del segundo del login. Corregido en `EmisorSesion.emitir` con `Instant.now()`; el techo absoluto (`exp`) sigue vigente (D38). Regresión determinista `EmisorSesionTest` (falla sin la corrección, verificado con `git stash`). Tras la corrección: `InactividadRealIT` 3/3 en ejecuciones aisladas y 1/1 en la suite completa. La IT conserva sensibilidad residual en máquinas muy lentas (retraso > 0,7 s).
- Reportes: `docs/pruebas/2026-11-08/reportes/cierre-riesgos/` (consola, surefire y failsafe) y `reportes/riesgos/` (ejecución anterior a las correcciones). Detalle: `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md`.

Seguridad (informe `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`, commit `49b4ed8`, sin cambios):
- Unitarias 117, integración 90, 0 fallos. Dos pasadas completas seguidas (regresión). HTTP real: 23/23 (`docs/pruebas/2026-11-07/evidencias/http_real.txt`).
- Reportes: `docs/pruebas/2026-11-07/reportes/` (seguridad) y `docs/pruebas/2026-11-08/reportes/` (136 unitarias + 106 integración, incluye incidentes).
- Pendiente: pruebas de usabilidad con usuarios (la interfaz existe, pero no hay pruebas con usuarios) y reejecución antes del 2026-11-12 si cambia código.

Frontend (hito de 2026-11-09, pulido de UI de Roles y layout; cifra superada por la de 118 de este mismo día, ver arriba; Vitest con `fetch` simulado):
- `pnpm test`: **87 pruebas en 6 archivos**, comunicadas por el agente principal (84 del hito anterior más 3 `it` nuevos en `admin.test.tsx`: barra lateral, diálogo móvil y completitud de etiquetas ES/EN; el placeholder de rol es una aserción añadida a una prueba existente). Recuento por archivo **POR VERIFICAR**.
- `pnpm exec tsc -b`, `pnpm lint` y `pnpm build` sin errores según el agente principal. Bundle JS **615.20 kB** (**188.65 kB** gzip) con aviso de más de 500 kB. Cifras comunicadas, no reejecutadas por el documentador.
- No verificado: navegador real, píxeles y responsive, accesibilidad automatizada, E2E y backend real.

Frontend (hito de 2026-11-08, sin commit; Vitest + Testing Library con `fetch` simulado, sin backend real):
- `pnpm test` (hito de administración y controles, 2026-11-08): **84 pruebas** en 6 archivos según el agente principal (`admin.test.tsx` 22 contando los casos de `it.each`; `auth.test.tsx` 27; `incidents.test.tsx` 16; `shared/prefs.test.tsx` 11; `shared/ui/BackButton.test.tsx` 3; `shared/lib/errores.test.ts` 5). **POR VERIFICAR:** un recuento estático de las llamadas `it(` da 25 en `auth.test.tsx` (no 27) y 82 en total; reejecutar `pnpm test` y citar el recuento exacto por archivo. Cifras de Vitest, no sumables a las de `mvn`.
- `pnpm exec tsc -b`, `pnpm exec eslint .` y `pnpm build` sin errores según el agente principal (hito de administración). Tamaño del bundle del hito anterior: 578.6 kB (179.9 kB gzip); **no re-medido en este hito (POR VERIFICAR)**.
- Sin cobertura medida, sin E2E, sin capturas. Detalle y comandos del hito anterior: `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` (no hay informe del hito de administración todavía).

## 6. PostgreSQL y migraciones
- `incidesec_dev`: desarrollo, **solo lectura para pruebas**. El informe declara 0 filas de identidad/auditoría escritas. `Incidesec_test` (mayúscula inicial): única base donde se escribe (pruebas, laboratorio, bootstrap).
- Esquema vigente según el informe: 34 tablas / 394 columnas / 80 FK. **No verificado de nuevo hoy** (verificarlo exige conectarse a PostgreSQL).
- Migraciones: ninguna aplicada. `backend/sql/V35__desafios_verificacion.sql` (tabla `desafios_verificacion`, 35 tablas / 406 columnas) está preparada y **no aplicada** según el informe; necesita aprobación y respaldo verificable.
- El código usa `spring.jpa.hibernate.ddl-auto=validate`: nunca crea ni altera tablas.
- `configuracion_organizacion` (1:1 con `organizaciones`) existe en el esquema y **ya la usa el módulo de organización** (`ConfiguracionOrganizacion`, columnas propias, sin migración). Sigue leyéndola el MFA (`JdbcDesafioRepositorio`: `preferencias->>'mfa_correo'`). La entidad no mapea `preferencias` ni `modelo_riesgo_predeterminado_id`, así que no las modifica.
- Scripts de carga del modelo de riesgo en `backend/sql/riesgos/` (R01 a R06): **preparados, no ejecutados y no probados contra PostgreSQL** (`psql` no instalado). Requieren aprobación de umbrales y respaldo previo.

## 7. MFA
- Código desarrollado: `seguridad/mfa/*` + `MfaController`. Apagado por defecto (`incidesec.mfa.enabled=false`, variable `INCIDESEC_MFA_ENABLED`).
- Probado: lógica con repositorio en memoria (`MfaServiceTest` 22), SMTP con GreenMail local (`SmtpMfaMailerTest` 2), disponibilidad y "falla cerrado" (`MfaDisponibilidadIT` 4).
- NO probado: SQL de `JdbcDesafioRepositorio` contra PostgreSQL (falta la tabla), entrega a un buzón real.
- Para activarlo: aprobar V35 en `Incidesec_test`, definir `INCIDESEC_MFA_SECRET` y SMTP, escribir y ejecutar los IT contra la tabla real.

## 8. Postman
- Colección `backend/postman/IncideSec.postman_collection.json`: **110 peticiones en 13 carpetas** (99 anteriores: 54 de seguridad + 27 de incidentes `8b` y `8c` + 18 de riesgos `8d`; más **11 nuevas** en la carpeta `Organizacion (configuracion y logotipo; ...)`, colocada antes de `9. Logout`). Entorno `IncideSec_local.postman_environment.json` sin secretos. Las cifras de 110 y 11 son recuentos de las peticiones añadidas en el JSON; la validación `JSON.parse` **POR VERIFICAR** (no ejecutada por el documentador).
- **Una colección ya importada en Postman no contiene el módulo de organización y debe reimportarse** (reemplazar la anterior; Postman no se sincroniza solo).
- Precondición de `8b` y `8c`: los ADMIN ya creados no tienen permisos `INCIDENTES_*` hasta repetir el bootstrap (`iniciar-laboratorio.ps1 -Bootstrap`). Sin eso, esas peticiones dan 403. **Pendiente de autorización; no ejecutado.** La carpeta `8d` (riesgos) exige además `RIESGOS_LEER` y `RIESGOS_EVALUAR` asignados por el mismo bootstrap y un modelo vigente de 25 celdas cargado por SQL aprobado (sin él, 409 `MODELO_NO_CONFIGURADO`). **No ejecutada.** Hay que reimportar la colección en Postman.
- Estado: **no ejecutada** en Postman/Newman (también las 11 peticiones de `Organizacion`). `postman/` y `.postman/` en la raíz del repositorio son carpetas creadas por la app Postman (solo workspace y globals vacíos), sin seguimiento de Git; no contienen la colección.
- Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (actualizada el 2026-11-08; §5.1 registra pruebas por origen de evidencia).
- Pruebas manuales: el usuario informó (2026-11-08) haber probado el módulo de incidentes con Postman, **sin aportar resultados ni capturas**. No hay evidencia en el repositorio, por lo que no se declara aprobado; el apartado §5.1 de la guía queda preparado para registrarlas. El estado sigue siendo PROBADO (automatizado), no VALIDADO.
- Los JSON de ejemplo de `8b`/`8c` se contrastaron con `IncidenteDtos` (coinciden). El BOM inicial de los dos JSON de `backend/postman/` se eliminó. Una colección ya importada en Postman debe reimportarse para ver los cambios.
- Arranque: `.\scripts\iniciar.cmd dev|lab` (ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`). Verificado con `-SoloVerificar` en solo lectura: `lab` -> `base=Incidesec_test`, `dev` -> `base=incidesec_dev` (corregido tras detectar que `dev` apuntaba antes a `Incidesec_test`). `dev` arranca sin escribir, pero login/POST escriben en `incidesec_dev`: usar `lab` para pruebas. El arranque completo no se ejecutó.

## 9. Git
- Rama `main`. **Commits locales del hito de 2026-11-09 (sin push):** `b5e6436` (fix frontend: cajón móvil `<dialog>`, tokens de color, `CLAUDE.md` sobre storage, RNF-08), `bb6a221` (feat backend: módulo `organizaciones`, permiso `ORGANIZACION_CONFIGURAR`, logotipo privado, corrección CORS), `4422a9a` (feat frontend: identidad visual y pantalla de configuración). Commit previo del mismo bloque de frontend: `fd4f22c` (etiquetas de permisos y barra lateral colapsable). Commit de esta documentación: pendiente de registrar al commitear. Commits anteriores: `7dfb4be` (docs del módulo de riesgos), `57b96b0` (módulo de riesgos), `34c9c48` (arranque: `dev`/`lab`), `45285c3` (arranque), `d1d7fa3` (incidentes, agente documentador y guía), `68a389e` (docs de continuidad), `49b4ed8` (módulo de seguridad), `fb45bb3` (base). Sin push registrado. Discrepancia a verificar con `git log`: el estado de git al inicio de este hito muestra HEAD `c5cddb0` y los commits `ec94f59` (diseño, temas, i18n, cliente HTTP), `1b2f34f` (login, layout, incidentes) y `c5cddb0` (docs del frontend), que este documento no recogía. Los cambios de administración, selector por menú, botón Volver y correcciones del auditor están **sin commit** (`frontend/src/` con archivos nuevos; la plantilla de Vite `App.tsx`, `App.css`, `index.css` y assets figura como eliminada). Las correcciones del cierre de riesgos y de la expiración de sesión (2026-11-08) están **sin commit** (árbol de trabajo); su hash se registrará al commitear. El pulido de UI de Roles y layout (2026-11-09: `permisosEtiquetas.ts`, `AppLayout.tsx`, `Logo.tsx`, `RolesPage.tsx`, `PermisosPicker.tsx`, `AuditPage.tsx`, `es.ts`/`en.ts`, `admin.test.tsx`) quedó incluido en `b5e6436` y `4422a9a`.
- Sin seguimiento a propósito: `.postman/` y `postman/` (carpetas creadas por la app Postman).
- Agente `.claude/agents/documentador-incidesec.md`: frontmatter válido (`name`, `description`, `model: haiku`, `effort: medium`, `tools`), listado como disponible por Claude Code tras reiniciar la sesión. Su invocación por nombre se comprueba al abrir una sesión nueva; en esta sesión la documentación la actualizó directamente Claude principal.

## 10. Limitaciones y bloqueos
- Limitador de intentos en memoria (una instancia); detrás de proxy hay que configurar `X-Forwarded-For` de confianza.
- `TRUNCATE` sobre auditoría no cubierto hasta aplicar el SQL de privilegios mínimos.
- Inactividad con precisión de media ventana (no existe `ultimo_uso`). `InactividadRealIT` usa tiempo real (ventana 2 s, esperas de 1,3 s): sensible a máquinas muy lentas (retraso > 0,7 s); no se usó reloj inyectable.
- Incidentes: `registrarAccion` permite seguimiento sobre incidentes cerrados (edición y asignación sí se bloquean); decisión pendiente de confirmar.
- Incidentes: re-bootstrap pendiente de autorización explícita; sin él, los ADMIN existentes no tienen permisos `INCIDENTES_*`.
- El documento académico (textos de RF-01, RF-02, RNF-01, RNF-02, RNF-04) **no está en el repositorio**: la correspondencia con requisitos sigue el plan, verificar redacción antes de entregar.
- Riesgos (RF-07/RF-08): los umbrales de nivel **no están aprobados** (los tests usan un fixture de prueba); no hay alta de modelos en la API (carga por SQL aprobado, pendiente); evaluar incidentes `CERRADO`/`FALSO_POSITIVO` se permite (decisión pendiente); la evaluación no es idempotente; `ddl-auto=validate` no comprueba las tablas de riesgos (JDBC). Sin prueba de concurrencia real. Scripts de carga en `backend/sql/riesgos/` preparados y no ejecutados.
- Bootstrap (hallazgo H1 del auditor, ALTO, pendiente de decisión): `BootstrapRunner` compara con `incidesec.bootstrap.bd-permitida` (configurable con `INCIDESEC_BOOTSTRAP_BD_PERMITIDA`); `iniciar-laboratorio.ps1` no la define. Una configuración errónea permitiría escribir en otra base.
- Riesgos residuales completos: informe final §10.
- Frontend: el token vive solo en memoria, así que al recargar la página se pierde la sesión (decisión D42). Sin aviso previo de vencimiento. Sin E2E, sin pruebas de contraste ni de usabilidad. El login exitoso contra el backend real no está comprobado. El MFA del frontend espera un backend con MFA activo (hoy apagado). Sin CSP. Sin *code splitting*. Lista completa: `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` §21.
- Administración (frontend): usuarios sin paginación ni filtros en la API (búsqueda y estado en cliente); sin endpoint para editar nombre o correo ni para cambiar contraseña; auditoría sin campo de resultado y sin filtros de actor o entidad en pantalla. Hallazgos de la auditoría pendientes en `GUIA_COMPLETA_FRONTEND.md` §21.1. El detalle de auditoría (`despues`) se muestra tal cual: en backend el único escritor admite solo motivos literales (`AuditoriaService.json`), pero no se ha verificado sobre filas reales de BD.
- Organización (2026-11-09): el permiso `ORGANIZACION_CONFIGURAR` no está concedido a ningún rol real; las organizaciones existentes necesitan el script `backend/sql/organizacion/O01_…PROPUESTO.sql` (aprobación y respaldo, no ejecutado) o un bootstrap autorizado (D66). `INCIDESEC_LOGO_DIR` debe definirse en cada entorno (sin ella, subida 503). El logotipo se guarda sin re-codificar (D59). Concurrencia de subidas y cambios no probada con hilos. El auditor de backend dejó pendientes: EXIF o carga útil oculta, validación de la ubicación del directorio, lista blanca de idioma, pruebas de concurrencia. Detalle en `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md` §14.
- Organización (frontend): el color de marca puede parecerse a un color semántico (B13); botones con `hover:brightness-110` pueden bajar el contraste (B2); el idioma y el tema de la organización no se aplican hasta la próxima carga (D60). Sin navegador real.
- Frontend (2026-11-09): el cajón móvil es un `<dialog>` modal con trampa de Tab (commit `b5e6436`; verificado solo en jsdom; sin navegador, auditor M5 pendiente de verificación real). La barra lateral colapsable no se ha medido en navegador. La clave `incidesec.sidebar` queda permitida por `CLAUDE.md` tras el commit `b5e6436` (D65; D56 cerrada en este punto).

## 11. Próximo objetivo concreto
0. Nueva sesión: comprobar que `documentador-incidesec` se invoca por nombre; si no, revisar `/agents`.
0b. Frontend: comprobar un login exitoso con una cuenta de laboratorio (procedimiento en `docs/arquitectura/GUIA_FRONTEND_AUTENTICACION.md` §7; sin guardar contraseñas en el repositorio) y registrar el commit del hito. Las tareas detalladas están en `docs/estado/PLAN_TRABAJO_PENDIENTE.md`.
1. Autorizar el re-bootstrap en Incidesec_test (`.\scripts\iniciar.cmd lab -Bootstrap`) si los ADMIN no tienen `INCIDENTES_*` ni `RIESGOS_*`; decidir si seguimiento y evaluación de riesgo se permiten en incidentes cerrados.
2. Reimportar la colección en Postman, ejecutar `8b`/`8c` y guardar resumen y capturas en `docs/pruebas/2026-11-08/postman/` (sin tokens); rellenar la tabla de `GUIA_POSTMAN_WINDOWS.md` §5.1. Esto convierte el módulo de incidentes en VALIDADO.
3. Antes del 2026-11-12: decidir si se aprueba V35 en `Incidesec_test` (cierra la validación del MFA).
4. Siguiente módulo: evidencias de incidentes (tabla `evidencias`, revisar SQL definitivo antes), con guía según `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`.
5. Riesgos: aprobar criterios y umbrales con fundamentación y calibración (sin esto no hay VALIDADO); aprobar y ejecutar el SQL de carga (`backend/sql/riesgos/`, con respaldo); reimportar la colección y ejecutar `8d` en Postman (precondiciones: bootstrap y modelo vigente); decidir `CERRADO`/`FALSO_POSITIVO`, idempotencia y el hallazgo H1 del bootstrap; registrar el hash del commit del cierre.
6. Frontend: la personalización por organización ya tiene backend y pantalla (ver §4). Pendiente: cerrar los hallazgos de §21.1 de `GUIA_COMPLETA_FRONTEND.md`; reejecutar `pnpm test` y registrar el hash del commit de esta documentación; pedir revisión visual en navegador de la barra lateral, del cajón y de la pantalla de organización.
0c. Organización (orden recomendado): (a) aprobar y, con respaldo verificable en `Incidesec_test`, ejecutar `backend/sql/organizacion/O01_…PROPUESTO.sql` (o autorizar bootstrap), sin tocar `incidesec_dev`; (b) definir `INCIDESEC_LOGO_DIR` fuera del repositorio; (c) reimportar la colección Postman y ejecutar la carpeta `Organizacion` después de `1.` y antes de `9.`; (d) HTTP real de `GET/PUT /api/organizacion/configuracion` y de la subida de logotipo; (e) decidir sobre EXIF o re-codificación (D59) y sobre la lista blanca de idioma.

## 12. Documentos de referencia
- `CLAUDE.md`, `docs/estado/DECISIONES_TECNICAS.md`, `docs/estado/PLAN_TRABAJO_PENDIENTE.md`
- `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md`, `docs/arquitectura/GUIA_FRONTEND_AUTENTICACION.md`, `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md`, `docs/pruebas/2026-11-09/INFORME_ORGANIZACION_Y_PULIDO_FRONTEND.md`
- `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` (arranque, Maven/Spring, secretos, VPS)
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`, `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`
- `docs/academico/MATRIZ_TRAZABILIDAD.md` (requisitos, estado por ID y pendientes)
- `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md` (cierre vigente); `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` (estado previo a las correcciones)
- `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md` (vigente); `INFORME_CIERRE_SEGURIDAD.md` e `INFORME_MODULO_SEGURIDAD.md` (historial)
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`
- `backend/README.md` (variables, API, estructura), `backend/sql/README.md`, `backend/postman/README.md`
- `docs/IncideSec_Esquema_Completo_34_Tablas.sql`
