# PLAN_TRABAJO_PENDIENTE — IncideSec

Actualizado: 2026-11-09 (hito C1 fuentes de integración: implementado y probado, sin commit; filas C1 en §0 y §3; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md`). Antes: 2026-11-09 (hito M8 y Flyway preparado y apagado; commits `c8f47cd`, `7bcdeff` y `36c9a1b`; filas M8, F1 a F5 y P5 en §0; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_M8_FLYWAY.md`). Antes: 2026-11-09 (cierre técnico del bloque MFA y sesiones: O03 ejecutado, M2, M3, M4, MFA TOTP y correo, sesiones por cookie HttpOnly y CSRF; commits locales `5be3095`, `1bfb89b`, `12db6ee`, `71b3363`, `20310b4`, `5728ce7`, `bfd823d`; estado de las filas A1 a A9 y P1 a P10 en §0; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_BLOQUE_MFA_SESIONES.md`). Antes: 2026-11-09 (cierre del Hito A, políticas de autenticación y cambio de contraseña: commits locales `13990af`, `a0487d0`, `5a1606e` y `8fb0315`; pendientes en §0, filas A1 a A9). Antes: 2026-11-09 (hito de JAR ejecutable y arranque verificado; commits locales `0a522fc` y `e95dea6`; pendientes de la auditoría de scripts en §1 y R11 de §0). Antes: 2026-11-09 (hito RBAC, permisos efectivos, habilitación de módulos y riesgos UI; commits locales `27750e9`, `f65ffb1`, `d3a5244`, `b91139b`; O02 ejecutado; §0 reordenado). Antes: 2026-11-09 (hito de evidencias de incidentes, saneado de logotipos, almacén privado y laboratorio; commits locales desde `b5e6436` hasta `f885f93`). Antes: 2026-11-09 (hito de configuración de organización y pulido de calidad). Antes: 2026-11-09 (pulido de UI de Roles y layout, sin commit) y 2026-11-08 (tras el hito "frontend: diseño, temas, i18n, login real, layout/rutas protegidas e incidentes", y el hito de administración, selector de idioma y tema por menú, y botón Volver; cambios sin commit).
Entrega prioritaria: Etapa 3, jueves 2026-11-12 (pruebas unitarias, integración, regresión y usabilidad). Revisión académica: 2026-11-09.

**Leyenda de estado:** `pendiente` (no iniciado) · `en curso` · `hecho parcial` (existe código o documentación, con límites) · `hecho` (con evidencia citada).
**Prioridad:** Alta (bloquea la entrega del 12-11 o una decisión académica), Media (necesario para el alcance del Taller II), Baja (alcance futuro o dependiente de infraestructura externa).
**Porcentajes:** no se dan. Se usa solo el estado por actividad, con evidencia, para no inventar cifras de avance.

Regla de lectura: "VALIDADO" solo cuando hay ejecución real citada y criterio académico confirmado. Lo que aquí figura como `hecho` tiene su evidencia en la columna correspondiente.

---

## 0. Orden de prioridades tras el hito de organización (2026-11-09)

Estado de referencia: commits locales desde `b5e6436` hasta `f885f93` (sin push); pruebas de 2026-11-09 verificadas en `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` (0 fallos en las tres suites). Orden por lo que bloquea la validación y la entrega del 12-11. Las actividades se separan por categoría.

| Orden | Categoría | Actividad | Prioridad | Estado |
|---|---|---|---|---|
| A1 | Backend / BD (decisión y operación) | Conceder `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` al ADMIN de laboratorio mediante `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` (**ejecutado el 2026-11-09** en `Incidesec_test`, con respaldo verificado y ensayo con `ROLLBACK`; efecto: ADMIN de A y B de 18 a 20 permisos). En bases reales hará falta una migración controlada | Alta | hecho (2026-11-09) |
| A2 | Backend (concurrencia) | M2: carrera entre login/MFA y cambio de contraseña. El login lee el hash sin bloqueo y puede emitir sesión tras la revocación. Corregir y añadir prueba de carrera | Alta | hecho (`5be3095`, D101; `SesionConcurrenciaIT`, `CambioPasswordIT`; PROBADO automatizado) |
| A3 | Decisión (diseño) | M3: `SEGURIDAD_CONFIGURAR` sin techo (puede activar rotación de 1 día o bajar requisitos sin confirmación del ADMIN). Decidir techo o confirmación reforzada | Alta (decisión) | hecho (`5be3095`, D105: límites de la app y confirmación para rotación menor de 30 días) |
| A4 | Alcance | M4: no hay vía de API para forzar el cambio obligatorio. Decidir si se añade (con permiso y auditoría) o se documenta como límite | Media (decisión) | hecho (`5be3095`, D104: `exigir-cambio-password` con permiso, reautenticación y auditoría; el olvido de contraseña por correo sigue pendiente, ver P2) |
| A5 | Backend (hallazgos bajos) | B1 (400 frente a 403 para la contraseña actual), B2 (cupo de cambio consumido antes de validar la política), B3 (política leída sin bloqueo), B4 y B11 (limitador en memoria y expulsión de contadores), B5 (historial sin retención; D98), B6 (espacio como símbolo y lista de contraseñas obvias corta), B8 (BCrypt dentro de la transacción), B9 (dos consultas extra por petición), B10 (`incidesec_dev` sin V36) | Media | pendiente |
| A6 | Pruebas faltantes | 429 de reautenticación, carrera de login, techo de `SEGURIDAD_CONFIGURAR`, y unitarias de `CambioPasswordService` y `PoliticaAutenticacionService` | Alta | parcial: la carrera de login está cubierta (`SesionConcurrenciaIT`); pendientes 429 de reautenticación, techo de `SEGURIDAD_CONFIGURAR` y unitarias de ambos servicios |
| A7 | Pruebas manuales (navegador) | Recorrido en navegador con admins de laboratorio: política (requiere A1), cambio voluntario, cambio obligatorio y cierre de sesión. **No ejecutado**; no registrar resultados sin ejecutarlo | Alta | pendiente (ejecución por la persona) |
| A8 | Postman | Pendiente en `8e`: `accessTokenNuevoAnterior` es manual (capturar el token del usuario de prueba antes del cambio; sin él, el 401 no prueba la revocación). Verificar por ejecución la carpeta completa, incluido que `accessTokenNuevo` sea un token vigente tras la carpeta `2`. Después reimportar (166 peticiones; `8e` con 20 y 4 de rotación; `8f`, `8g` y «Sesión por cookie» nuevas) y ejecutar con resumen sin tokens. Revisar la carpeta `8` (cita V35) | Alta | pendiente (no ejecutada) |
| A9 | MFA y cookies (Hito B) | `JdbcDesafioRepositorio` corregido para V36; TOTP, códigos de recuperación y correo con pruebas contra `Incidesec_test`; sesión migrada a cookie HttpOnly con CSRF. **Implementado y probado automáticamente (2026-11-09); no validado en navegador; MFA obligatorio no activado** | Alta | hecho parcial (automatizado; falta validación manual, ver P1 a P4) |
| C1 | Integraciones (backend) | Fuentes de integración (configuración de CORREO, WAZUH y API; activación controlada; permisos `FUENTES_*`). Pendientes: protección SSRF antes de C4; auditoría con valores antes y después; prueba unitaria de `FuenteService`; ejecutar la carpeta `8h` de Postman tras autorizar el bootstrap; registrar el commit | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09; no VALIDADO; sin commit) |
| C2 a C5 | Integraciones (siguientes sub-hitos) | No implementados. Su alcance no figura en el encargo ni en este documento: confirmarlo antes de iniciar C2 | Por confirmar | pendiente |
| R1 | Pruebas manuales (A/B) | Recorrido manual en navegador con `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` §«Recorrido RBAC y riesgos» (R1–R10): login A, permisos efectivos en Roles, Organización, Evidencias con SHA-256, Riesgos sin modelo, login B (aislamiento), permisos limitados (ANALISTA), cierre de sesión. Antes: reiniciar `lab` para cargar `d3a5244` y cerrar sesión para releer permisos | Alta | pendiente (ejecución por la persona; sin resultados registrados) |
| R2 | Decisión (RBAC) | Decidir M1: aplicar el techo de delegación también al ADMIN en roles, o documentar la exención (D86) | Alta (decisión) | pendiente de decisión del usuario |
| R3 | Backend / operación | Reiniciar el servidor de laboratorio (`.\scripts\iniciar.cmd lab`, sin `-Bootstrap`) para cargar `d3a5244` (auditoría con detalle) y `e95dea6` (scripts endurecidos; el lanzador valida el JAR) | Alta | pendiente (el proceso en ejecución usa el código anterior) |
| R4 | Caso sin permisos | Crear, solo con autorización, un usuario de prueba sin roles por la API administrativa (contraseña escrita por la persona) para probar el 403 de cero permisos. Hoy `sinpermisos@` es ANALISTA | Media | pendiente de autorización |
| R5 | Riesgos 5×5 | Aprobación académica de criterios y umbrales antes de cargar R01–R06 (la pantalla ya existe y muestra «sin modelo») | Alta (decisión académica) | pendiente |
| R6 | Frontend (brechas) | Decidir si se añaden pantallas para «Editar incidente» (`PATCH /api/incidentes/{id}`) y «Asignar responsable» (`PUT /api/incidentes/{id}/responsable`); los endpoints existen y el backend exige `INCIDENTES_EDITAR` e `INCIDENTES_ASIGNAR` | Media | pendiente de decisión |
| R7 | Pruebas E2E | Playwright u otra herramienta para el recorrido de permisos y la relectura (no disponible hoy) | Media | pendiente |
| R8 | Documentación | Encabezado de `backend/sql/organizacion/O02_…PROPUESTO.sql`: ya dice EJECUTADO (verificado 2026-11-09). Sin pendiente | Baja | hecho |
| R10 | Operación (arranque) | Probar el arranque en `dev` (`.\scripts\iniciar.cmd dev`, `mvn spring-boot:run`) solo para arranque y GET sin datos; no escribir en `incidesec_dev` | Media | pendiente (no ejecutado) |
| R11 | Auditoría de scripts (2026-11-09) | Decidir sobre DPAPI frente a «solo variables de entorno de la sesión» (CLAUDE.md) y corregir el mensaje «para esta sesión» de `iniciar-laboratorio.ps1` (D31) | Alta (decisión) | pendiente de decisión del usuario |
| R9 | Pruebas (informe) | Informe `docs/pruebas/2026-11-09/INFORME_RBAC_PERMISOS_Y_RIESGOS_UI.md` escrito por `pruebas-incidesec`; confirmar cifras (173 unitarias, 159 integración, 166 frontend) | Alta | pendiente |
| 1 | Backend / operación | **Respaldo hecho** (2026-11-09, `pg_dump -Fc` de `Incidesec_test`, fuera del repositorio; SHA-256 y datos en `docs/pruebas/2026-11-09/INFORME_ARRANQUE_LABORATORIO_Y_RESPALDO.md`). **O02 ejecutado el 2026-11-09** (con respaldo previo de 2026-11-09 `…030822.dump`; procedimiento en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §8). Antes, pendiente: `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` (permisos del ADMIN de laboratorio: `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR`). O01 no se ejecutará (lo cubre O02). Procedimiento en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` | Alta | respaldo hecho; O02 pendiente de autorización final (`EXPLAIN` sin ejecutar: plan correcto) |
| 2 | Pruebas | Pruebas manuales en navegador con `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` (evidencias, logotipo, organización, barra lateral, cajón): registrar resultados reales en `docs/pruebas/evidencias/` | Alta | pendiente (casos PENDIENTE; sin resultados) |
| 3 | Backend / operación | Definir `INCIDESEC_LOGO_DIR` e `INCIDESEC_EVIDENCIAS_DIR` (absolutas, fuera del repositorio, distintas). `scripts/almacen.ps1` las define por defecto; `probar-almacen.ps1` 19/19 y arranque real de `lab` ejecutados (2026-11-09). Falta fijar las rutas en cada entorno de despliegue | Alta | hecho parcial (probado en laboratorio, no validado) |
| 4 | Pruebas (Postman) | Reimportar la colección en Postman (117 peticiones; las carpetas `Organizacion` (11) y `Evidencias` (7) ya están en el repositorio) y ejecutar esas carpetas; guardar resumen sin tokens | Alta | pendiente (no ejecutada; reimportar) |
| 5 | Evidencias (esquema) | Decidir si se requiere procedencia u origen de la evidencia. Si sí, proponer un cambio de esquema y aprobarlo antes de tocar código o SQL (no creado) | Alta (decisión) | pendiente de decisión |
| 6 | Académico | Contrastar con el documento académico la redacción de RF-10, RF-15, E08, E09, RNF-03 y RNF-05 (IDs confirmados por el usuario el 2026-11-09) y confirmar el mapeo fila–ID propuesto en `MATRIZ_TRAZABILIDAD` (POR VERIFICAR con el usuario) | Alta | parcial (IDs registrados; redacción sin contrastar) |
| 7 | Riesgos (backend y datos) | Aprobar criterios y umbrales con fundamentación; aprobar y ejecutar el SQL de carga R01–R06 con respaldo | Alta | pendiente |
| 8 | Frontend | Revisión visual en navegador de barra lateral, cajón, pantalla de organización, panel de evidencias y contraste (B2, B13); pruebas E2E con Playwright o equivalente | Alta | pendiente |
| 9 | Correo y Wazuh | Decidir si el gateway Postfix/Rspamd y la integración Wazuh se implementan en plazo o se presentan como diseño (observación 3, crítica) | Crítica (decisión) | pendiente de decisión |
| 10 | IA | Definir alcance mínimo, dataset y métricas antes de implementar; no declarar resultados (observación 5, crítica) | Crítica (decisión) | pendiente |
| 11 | Backend (seguridad de archivos) | Logotipos: lista blanca de idioma y pruebas de concurrencia (M5/M6 cerrados en `7cc94c5`). Evidencias: cuota por organización, paginación, `fsync` antes del movimiento, `toRealPath` (symlinks); `%TEMP%` cubierto por D79 (comportamiento no probado en ejecución) | Media | pendiente |
| 12 | Pruebas de usabilidad | Usabilidad con usuarios reales de PYMES (Etapa 3): guion, usuarios y registro de resultados | Alta | pendiente |
| 13 | Documento académico | Apartados 3.4.4, 3.6, 3.7, 3.8 y conclusiones (§9.1); observaciones de la relatora 1, 2, 4 y 7 (§9) | Alta | parcial |
| 14 | Documentación | Registrar el hash del commit de esta documentación al commitear; reejecutar la suite si cambia código | Alta | pendiente |
| P1 | Pruebas manuales (navegador) | Recorrido propuesto en `INFORME_CIERRE_BLOQUE_MFA_SESIONES.md`: login por cookie, restauración al recargar, cambio de contraseña, política, exigir cambio, inscripción TOTP, códigos de recuperación, login con TOTP, restablecimiento de MFA y cierre de sesión. **No ejecutado**; no registrar resultados sin ejecutarlos | Alta | pendiente (ejecución por la persona) |
| P2 | Recuperación de cuentas | Restablecimiento de contraseña por correo (olvido) y recuperación de MFA para quien pierde el dispositivo y los códigos. Requiere SMTP operativo y diseño | Alta (decisión) | pendiente |
| P3 | Administradores protegidos | Procedimiento de mayor garantía FUERA de la API para restablecer contraseña o MFA de administradores (la API no lo permite, D104) | Alta (decisión) | pendiente |
| P4 | Correo en producción | SMTP real verificado y STARTTLS forzado (M7). Decidir si el OTP por correo se ofrece en producción (es el factor más débil, D103) | Alta | pendiente (bloquea el uso en producción) |
| P5 | Decisiones M5 y M8 | M5: revocar el último factor CORREO solo con contraseña. M8: el alta ya exige cambio (D110); quedan decidir primer acceso, caducidad de la clave temporal y exposición del flag | Media (decisión del usuario) | M8 parcial (ver fila M8); M5 pendiente de decisión |
| P6 | Hallazgos bajos del auditor | B3 a B9 y B11 a B16 (lista en `ESTADO_ACTUAL` §10): limitador en memoria, auditoría sin IP, auditoría no fail-closed, entropía heurística de claves, versión de clave no usada al descifrar, CHECK SQL frente a la app, `iniciar.ps1 dev` puede escribir en `incidesec_dev` (advertido), `probar-arranque` con perfil test, sin guarda contra `SPRING_PROFILES_ACTIVE=test` | Media | pendiente |
| P7 | Despliegue | HSTS, redirección HTTPS, proxy inverso con `forward-headers-strategy` y límites compartidos entre instancias (no están en el repositorio) | Media | pendiente (despliegue) |
| P8 | Postman | Reimportar la colección (183 peticiones tras C1) y ejecutar `8e`, `8f`, `8g` y «Sesión por cookie» con resumen sin tokens. El documentador no validó el JSON con un parser (POR VERIFICAR) | Alta | pendiente |
| P9 | Pruebas del bloque | Prueba aislada de la exención CSRF de laboratorio (B-auditoría); revalidar la sesión por cookie en navegador (la validación de 2026-11-07 era del JWT anterior) | Media | pendiente |
| M8 | Seguridad (decisión y pruebas) | Alta administrativa con cambio de contraseña obligatorio: implementada y probada (`AdminIT` 17; D110). Pendiente: decidir primer acceso y caducidad de la clave temporal; exponer o no el flag en `UsuarioResponse`; registrar la exigencia en `USUARIO_CREADO`; marcar el administrador de `BootstrapService`; prueba unitaria de éxito de `crear`; IT del flujo MFA con sesión pendiente | Alta (decisión) | parcial (auditor ALTO A4) |
| F1 | Migraciones (Flyway) | Flyway preparado y **apagado**; probado solo en bases temporales (`FlywayMigracionesIT` 5, `FlywayConfiguracionTest` 2). No adoptado en ninguna base (D111 a D115) | Alta | hecho parcial (preparado y probado en temporal; no adoptado) |
| F2 | Migraciones (operación) | Adoptar en `Incidesec_test`: respaldo verificado, comparación de catálogo de solo lectura, una ejecución controlada con baseline 1 y después V2 y V3 (V3 modifica filas). `ESTRATEGIA_FLYWAY.md` §6 | Alta (decisión) | pendiente de autorización explícita |
| F3 | Migraciones (decisión) | `incidesec_dev` (34 tablas, sin V36) no es candidata a baseline en 1: decidir si se aplica V36 allí (autorización aparte) o se recrea | Media (decisión) | pendiente |
| F4 | Gobernanza | Alinear `CLAUDE.md` (dice 34 tablas y no menciona Flyway), D2 y la documentación con Flyway preparado. Cambiar `CLAUDE.md` solo con decisión del usuario (regla permanente) | Alta (decisión) | pendiente (auditor A2) |
| F5 | Postman | Reimportar la colección. Comprobar con ejecución que la carpeta `2`, `8e` y las peticiones con `accessTokenNuevo` siguen pasando con el flag de M8 activo (solo `/me`, `/password`, logout y MFA permitidos). POR VERIFICAR | Alta | pendiente (no ejecutada) |
| P10 | Cobertura unitaria | `MfaServiceTest` (22) se eliminó: añadir unitarias de `MfaService` con mocks si el tribunal o la auditoría lo piden | Baja | pendiente (decisión) |

## 1. Backend e infraestructura

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Autenticación, sesiones revocables, inactividad 30 min y techo 8 h | Alta | hecho (VALIDADO con reserva: `InactividadRealIT` sensible a máquinas lentas) | — | `seguridad` | `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`; `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md` |
| Usuarios, roles y permisos (RF-02) | Alta | hecho (VALIDADO según informe 2026-11-07) | — | `seguridad` (`AdminController`) | `AdminIT`, `RolesAuditoriaIT`, `PoliticaPrivilegiosIT` |
| Auditoría append-only y consulta | Alta | hecho (VALIDADO según informe) | Privilegios mínimos para `TRUNCATE` (ver §1, última fila de esta tabla) | `seguridad` | `RolesAuditoriaIT`, `AuditoriaBootstrapIT` |
| Incidentes: registro, estados, historial, responsable | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado; no VALIDADO: sin HTTP real ni Postman ejecutada) | Re-bootstrap para permisos `INCIDENTES_*` (ver fila siguiente) | `incidentes` | `IncidentesIT` (16), `IncidenteServiceTest` (16), `EstadoIncidenteTest` (3); `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md` |
| Re-bootstrap en `Incidesec_test` para asignar `INCIDENTES_*` y `RIESGOS_*` a los ADMIN existentes | Alta | pendiente (requiere autorización explícita) | Autorización del usuario (`iniciar-laboratorio.ps1 -Bootstrap`) | `seguridad` (`BootstrapService`, `BootstrapRunner`) | `ESTADO_ACTUAL` §11; `MATRIZ_TRAZABILIDAD` §3 |
| Hallazgo H1: base permitida del bootstrap configurable (`incidesec.bootstrap.bd-permitida`) | Alta | pendiente de decisión (constante o configurable) | — | `seguridad` (`BootstrapRunner`) | `ESTADO_ACTUAL` §10; `MATRIZ_TRAZABILIDAD` §3 |
| Fundamentación y aprobación académica del modelo de riesgo (umbrales y criterios P e I) | Alta | pendiente | Revisión académica (ver §6) | `riesgos` (datos) | `docs/academico/PROPUESTA_MODELO_RIESGO.md` (pendiente de aprobación); `REFERENCIA_ACADEMICA_INCIDESEC.md` §7 |
| Carga segura del modelo 5×5 en laboratorio (`backend/sql/riesgos/` R01–R06) | Alta | preparado, no ejecutado (no probado contra PostgreSQL; `psql` está en `D:\Program Files\bin` desde 2026-11-09) | Aprobación de umbrales; respaldo verificable; aprobación explícita | `riesgos` | `backend/sql/riesgos/README.md`; `ESTADO_ACTUAL` §6 |
| Decidir si evaluar incidentes `CERRADO` o `FALSO_POSITIVO` es válido | Media | pendiente de decisión de producto | — | `riesgos` (`RiesgoRepositorio.bloquearIncidente`) | `MATRIZ_TRAZABILIDAD` §3 |
| Asignación de permisos `RIESGOS_LEER` y `RIESGOS_EVALUAR` a las organizaciones reales | Alta | hecho parcial: concedidos al ADMIN de A y B por O02 (2026-11-09, verificado en solo lectura); otras organizaciones pendientes de procedimiento aprobado | Re-bootstrap (fila anterior) | `seguridad` (`BootstrapService`) | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §2 (procedimiento de bootstrap; sin ejecutar para riesgos) |
| Evidencias de incidentes y almacenamiento seguro (archivos privados, SHA-256, descarga verificada, estado de conservación) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09; no VALIDADO: sin HTTP real, Postman ni navegador). Brecha: procedencia/origen no existe en el esquema | Prueba manual (§0, orden 2); colección Postman (§0, orden 4); propuesta de esquema solo si se aprueba (§0, orden 5) | `evidencias` | `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md`; `EvidenciasIT` (14), `EvidenciaValidadorTest` (4), `EvidenciaAlmacenTest` (4) |
| Señales de correo y alertas Wazuh como fuente de evidencias | Baja | pendiente (sin código; tablas `senales`, `senales_correo`, `senales_wazuh` en el esquema) | Gateway y Wazuh (§3) | — | `MATRIZ_TRAZABILIDAD` (señales y Wazuh) |
| Política de autenticación y cambio de contraseña (Hito A) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado; no VALIDADO: sin navegador ni HTTP real del módulo; V36 aplicada solo en `Incidesec_test`) | A1 (O03) para usar la política como ADMIN de laboratorio; A2 a A6 | `seguridad` (`PoliticaAutenticacionService`, `CambioPasswordService`) | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_A_POLITICAS_PASSWORD.md`; `CambioPasswordIT` 17, `SeguridadPoliticaIT` 11 |
| MFA por correo: validación integral | Alta | hecho parcial (código y pruebas unitarias; apagado por defecto; la forma de `desafios_verificacion` cambió con V36 y `JdbcDesafioRepositorio` ya es compatible con V36 (2026-11-09); bloqueado para producción: faltan SMTP real y STARTTLS). V35 obsoleta (sustituida por V36, aplicada en `Incidesec_test`) | Corregir `JdbcDesafioRepositorio` (A9); `INCIDESEC_MFA_SECRET` y SMTP | `seguridad/mfa` |
| MFA TOTP, códigos de recuperación y sesiones por cookie | Alta | implementado y probado automáticamente (2026-11-09); no validado en navegador; `totp-disponible=false` | A9 | `seguridad/mfa`, `seguridad/seguridad` | `docs/estado/ESTADO_ACTUAL.md` §4 y §7 | `ESTADO_ACTUAL` §7; `MfaFuncionalIT` (18), `TotpTest`, `MfaCriptoTest`, `SmtpMfaMailerTest` (2), `MfaDisponibilidadIT` (4), `SesionCookieIT` |
| Privilegios mínimos PostgreSQL y bloqueo de `TRUNCATE` sobre auditoría e historiales | Media | pendiente de aprobación (SQL preparado, no aplicado) | Aprobación con respaldo | `backend/sql/privilegios_minimos_aplicacion.sql` | `MATRIZ_TRAZABILIDAD` §3 (hallazgo #5) |
| Migraciones con Flyway (preparado y apagado; probado en bases temporales; no adoptado) | Media | hecho parcial (F1 a F3 en §0) | Autorización para la adopción (F2) | `backend/src/main/resources/db/migration`, `application.properties`, `scripts/jar.ps1` | `docs/arquitectura/ESTRATEGIA_FLYWAY.md`; `FlywayMigracionesIT` (5), `FlywayConfiguracionTest` (2); `docs/pruebas/2026-11-09/FLYWAY_comparacion_catalogo.txt` |
| Límite de intentos de login compartido entre instancias | Baja | pendiente (limitador en memoria, una instancia) | Infraestructura compartida | `seguridad` (`LimitadorLogin`) | `DECISIONES_TECNICAS` D16 |
| Respaldos y despliegue (VPS) | Media | pendiente | Decisión de infraestructura | — | `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` (sección VPS) — POR VERIFICAR su contenido actual |
| Pruebas de rendimiento del backend | Baja | pendiente (no hay pruebas de carga) | Entorno de laboratorio estable | — | — |
| Pruebas de concurrencia de evaluación de riesgo | Media | pendiente (sin prueba real de concurrencia) | — | `riesgos` | `INFORME_CIERRE_RIESGOS.md` |
| Reportes e indicadores (endpoints) | Media | pendiente | Modelos de datos aprobados para indicadores | — | `MATRIZ_TRAZABILIDAD` (Reportes: D No) |
| Automatizaciones y recordatorios (p. ej., vencimiento de incidentes) | Baja | pendiente (sin diseño) | Reglas de negocio aprobadas | — | — |
| Arranque en `dev` (`mvn spring-boot:run` contra `incidesec_dev`; solo arranque y GET sin datos) | Media | pendiente (no ejecutado) | Decisión de no escribir en `incidesec_dev` | `backend/scripts/iniciar.ps1` | `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §4 |
| Auditoría de scripts de arranque (2026-11-09): validación estructural del JAR (sin hash ni tamaño mínimo), TOCTOU, fecha de modificación con OneDrive, orden del driver en `~/.m2`, `-Reconstruir` en `dev`, `-SoloVerificar` con secretos, Ctrl+C en `dev`, rotación de logs en `%TEMP%`, claves de laboratorio sin validar por variable de entorno y limpieza del bootstrap en `finally` | Media | pendiente | — | `backend/scripts/jar.ps1`, `iniciar.ps1`, `iniciar-laboratorio.ps1` | `docs/estado/ESTADO_ACTUAL.md` §10 |

## 2. Frontend

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Login y sesiones (token en memoria, 401, logout, destino seguro) | Alta | hecho parcial (PROBADO con `fetch` simulado; login exitoso contra backend real no comprobado) | Credenciales de laboratorio y verificación manual (ver `GUIA_FRONTEND_AUTENTICACION.md` §7) | `features/auth`, `shared/api/http.ts` | `auth.test.tsx` (27) |
| Sesión tras recargar la página | Media | pendiente de decisión (requiere cookies HttpOnly o refresh token en backend) | Decisión de arquitectura del backend | `shared/api/http.ts` | `DECISIONES_TECNICAS` D42 |
| Temas (claro y oscuro; «Sistema» retirado de la interfaz) | Media | hecho parcial (PROBADO con jsdom; un valor guardado `system` se resuelve una vez; sin prueba de contraste automatizada) | Herramienta de contraste (B7, B8 de la guía) | `shared/theme`, `styles/tokens.css` | `prefs.test.tsx` (11) |
| Selector de idioma y tema por menú, encabezado de ancho fijo, botón Volver | Media | hecho parcial (PROBADO con jsdom; sin medición de píxeles ni navegador real) | Playwright o equivalente para verificar maquetación | `shared/components/MenuSelector.tsx`, `shared/ui/BackButton.tsx` | `prefs.test.tsx`, `BackButton.test.tsx` (3) |
| Internacionalización ES/EN | Media | hecho parcial (paridad comprobada por tipo; sin prueba en ejecución) | Pruebas de paridad en runtime | `i18n/` | `prefs.test.tsx`; `tsc -b` |
| Navegación y permisos (menú, 403, 404, error) | Alta | hecho parcial (PROBADO; sin E2E) | — | `app/`, `features/shell` | `auth.test.tsx` (menú y rutas) |
| Responsive (escritorio y cajón móvil) | Media | hecho parcial (IMPLEMENTADO: barra lateral colapsable y cajón como diálogo modal, 2026-11-09; sin pruebas de viewport ni de navegadores) | Playwright o equivalente | `app/layouts/AppLayout.tsx` | — |
| Foco del cajón móvil (auditor M5): atrapar el foco con Tab dentro del diálogo | Media | pendiente (hecho parcial: `role="dialog"`, `aria-modal`, foco al cerrar y Escape) | Prueba de teclado | `app/layouts/AppLayout.tsx` | `GUIA_COMPLETA_FRONTEND.md` §21.1 |
| Dashboard (inicio con datos reales de sesión y estado de módulos) | Media | hecho parcial (sin indicadores: dependen de reportes) | Reportes (backend) | `features/shell/pages/HomePage.tsx` | `auth.test.tsx` (inicio) |
| Administración de usuarios (listado, alta, activar o desactivar, roles) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin paginación ni filtros en API; sin edición de nombre, correo ni contraseña en API; sin validación con backend real) | Verificación con backend lab y cuenta con `USUARIOS_*` y `ROLES_*` | `features/admin` | `admin.test.tsx` (28 contando los casos de `it.each`: 25 `it(` más 3; recuento estático del 2026-11-09) |
| Administración de roles y permisos (crear, renombrar, permisos) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin validación con backend real) | Igual que usuarios | `features/admin` | `admin.test.tsx` |
| Personalización por organización (nombre visible, colores, modo, idioma, logo) | Media | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09; no VALIDADO: sin HTTP real ni Postman; permiso sin conceder al ADMIN de laboratorio hasta O02) | O02 (§0, orden 1); `INCIDESEC_LOGO_DIR` (§0, orden 3) | `organizaciones` (backend) y `features/organizacion` (frontend) | `OrganizacionIT` (15), `organizacion.test.tsx` (28); `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md` |
| Postman: carpeta `Organizacion` (11 peticiones) | Alta | pendiente (en la colección, no ejecutada; reimportar) | Reimportación (§0, orden 4) | `backend/postman/` | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.5 |
| Incidentes: listado, registro, detalle, cambio de estado, historial y acciones | Alta | hecho parcial (IMPLEMENTADO y PROBADO con `fetch` simulado; no VALIDADO contra backend real) | Verificación con backend lab y cuenta con `INCIDENTES_*` | `features/incidents` | `incidents.test.tsx` (16) |
| Incidentes: asignación de responsable | Media | pendiente (requiere elegir un usuario) | Listado de usuarios accesible con permiso (POR VERIFICAR) | `features/incidents` | — |
| Evaluación de riesgo y matriz 5×5 en pantalla | Alta | hecho parcial (2026-11-09: pantalla `/riesgos` y panel en el incidente, PROBADOS con `fetch` simulado; sin modelo cargado; no validada en navegador; la UI no presenta ningún modelo como aprobado) | Aprobación de umbrales (§1) y modelo cargado | `features/risks` (no existe) | `MATRIZ_TRAZABILIDAD` (RF-07, RF-08) |
| Evidencias y adjuntos (panel en el detalle del incidente) | Alta | hecho parcial (IMPLEMENTADO y PROBADO con `fetch` simulado, 2026-11-09; 17 casos; no VALIDADO en navegador ni contra backend real). Alta oculta sin `EVIDENCIAS_GESTIONAR` o con incidente cerrado | Prueba manual (§0, orden 2) | `features/evidencias`, `features/incidents` | `evidencias.test.tsx` (17); `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §5 |
| Señales de correo (bandeja de señales) | Baja | pendiente (sin backend) | Gateway Postfix/Rspamd (§3) | — | — |
| Alertas de Wazuh | Baja | pendiente (sin backend) | Integración Wazuh (§3) | — | — |
| Reportes e indicadores | Media | pendiente (sin backend) | Reportes (§1) | — | — |
| Auditoría (consulta en pantalla con filtros de acción, entidad y fechas) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin filtros de actor ni de entidad en pantalla; detalle mostrado sin redacción adicional) | Verificación con backend lab | `features/admin/pages/AuditPage.tsx` | `admin.test.tsx`; `RolesAuditoriaIT` (backend) |
| Políticas e integraciones (pantallas) | Baja | pendiente (sin diseño) | Alcance | — | — |
| Asistente de IA (pantalla) | Baja | pendiente (sin servicio) | Servicio IA (§3) | — | `MATRIZ_TRAZABILIDAD` (IA) |
| Calidad: contraste automatizado, axe, E2E Playwright, paridad es/en en ejecución, CSP, code splitting (bundle 615.20 kB, comunicado 2026-11-09), limpieza de claves i18n sin uso | Media | pendiente | Herramientas de prueba | `frontend/` | `GUIA_COMPLETA_FRONTEND.md` §21 |
| Pruebas de usabilidad con usuarios reales de PYMES | Alta | pendiente (Etapa 3) | Usuarios y guion de tareas (ver §6) | — | — |

## 3. Integraciones

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Fuentes de integración: configuración (C1) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09: alta, consulta, edición, activación y desactivación de fuentes CORREO, WAZUH y API; no recibe ni consulta señales) | Decisión de SSRF antes de C4 (commit de C1 hecho: `a22be65`) | `integraciones` | `FuentesIT` (7), `FuenteValidadorTest` (7); `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` |
| Ingesta de señales: núcleo de servicio (C2) | Alta | hecho parcial (IMPLEMENTADO y PROBADO a nivel de servicio, 2026-11-09: normalización, deduplicación, ingesta parcial e idempotencia de lote; **sin HTTP**; commit pendiente de registrar) | Credenciales de máquina (fila siguiente) para el endpoint | `integraciones` | `IngestaIT` (12), `NormalizadorSenalTest` (5), `ClavesSecretasTest` (2), `FuenteServiceTest` (5); `GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §17; D-C2-02 a D-C2-04 |
| Credenciales de máquina por fuente (D-C2-01, opción C) | Alta | DISEÑADO y **pendiente de decisión de migración**: SQL en `backend/sql/propuestas/` sin aplicar; probado solo en base temporal (`PropuestaCredencialesFuenteIT`, 3) | Aprobación expresa; respaldo verificable; aplicar a `Incidesec_test` (no a `incidesec_dev`); actualizar `privilegios_minimos_aplicacion.sql` (sin DELETE); decidir Flyway según `ESTRATEGIA_FLYWAY.md` | `integraciones` | `PropuestaCredencialesFuenteIT` | `docs/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`; D-C2-01 |
| Endpoint HTTP de ingesta y autenticación del colector (C2) | Alta | **BLOQUEADO**: no se implementa hasta aprobar la migración de credenciales y la capa de verificación | Fila anterior | — | — | — |
| Colección Postman y prueba en navegador de la ingesta | Media | pendiente (sin endpoint; no hay nada que probar por HTTP) | Endpoint de ingesta | — | — | — |
| Ingesta C3 a C5 (alcance no definido en la documentación; C4 incluye la petición saliente a `endpointPublico` con protección SSRF) | Media | pendiente (sin código). Alcance POR VERIFICAR | C2 y decisión de SSRF | — | — | — |
| Gateway SMTP entrante (Postfix y Rspamd Milter) | Media | pendiente (sin código; tablas `senales`, `senales_correo` en el esquema) | Infraestructura de correo, DNS/MX | — | `REFERENCIA_ACADEMICA_INCIDESEC.md` §3 |
| DNS y registros MX para el correo corporativo | Media | pendiente | Dominio y servidor | — | — |
| Correo saliente (SMTP) para el MFA | Media | hecho parcial (GreenMail local; sin entrega a buzón real) | Activar MFA (§1) | `seguridad/mfa` | `SmtpMfaMailerTest` (2) |
| Normalización y asociación de señales con incidentes (`incidente_senal`) | Baja | pendiente (sin código) | Gateway (fila anterior) | — | `MATRIZ_TRAZABILIDAD` |
| Integración Wazuh (alertas de equipos Windows, incluye Defender) | Baja | pendiente (sin código) | Instalación de Wazuh en laboratorio | — | `MATRIZ_TRAZABILIDAD` (alertas de Wazuh) |
| Servicio de IA en Python/FastAPI: clasificación textual, similitud y resumen | Baja | pendiente (sin código) | Dataset reproducible y aprobación académica | — | `MATRIZ_TRAZABILIDAD` (IA) |
| Dataset reproducible para el servicio de IA | Baja | pendiente | Decisión académica sobre el corpus | — | — |
| Políticas de correo (reglas de entrada) | Baja | pendiente | Gateway | — | — |

## 4. Pruebas

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Integración de fuentes (`FuentesIT`, 7) y suite completa (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (248 ejecutadas, 0 fallos, 2026-11-09; incluye `FuentesIT` 7/7, `EmpaquetadoIT` 3/3 y `FlywayMigracionesIT` 5/5) | — | backend | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md` |
| Unitarias backend (`mvn -B -ntp test`) | Alta | hecho (173 ejecutadas tras `7cc94c5`, 0 fallos, 2026-11-09; 171 antes de ese commit; 157 en el hito de organización y 151 el 2026-11-08) | — | backend | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.1 |
| Integración de evidencias (`EvidenciasIT`, 14) y de organización (`OrganizacionIT`, 15) y suite de integración (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (154 ejecutadas, 0 fallos, 2026-11-09; 139 en el hito de organización y 125 el 2026-11-08) | — | backend | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.2 |
| Unitarias backend antiguas (`mvn -B -ntp test`, 2026-11-08) | Alta | hecho (151 ejecutadas, 0 fallos, 2026-11-08) | — | backend | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/unit-mvn-test.txt` |
| Integración backend (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (125 ejecutadas, 0 fallos, 2026-11-08) | — | backend | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/integracion-completa.txt` |
| Empaquetado y arranque del JAR (`EmpaquetadoIT` 3 pruebas; `probar-arranque.ps1`; arranque de `lab`) | Alta | hecho (2026-11-09: ARRANQUE VERIFICADO; `EmpaquetadoIT` 2/2 en el informe previo a `e95dea6` y 3 en la versión final comunicada). Pendiente: arranque de `dev` y login real contra el servidor | — | `backend/scripts/`, `EmpaquetadoIT.java` | `docs/pruebas/2026-11-09/INFORME_EMPAQUETADO_Y_ARRANQUE.md`; `ESTADO_ACTUAL` §5 |
| Regresión completa tras los cambios del frontend | Alta | pendiente (los cambios son solo de frontend; reejecutar la suite backend si cambia código Java) | — | backend | — |
| Frontend: pruebas de componente y unitarias (`pnpm test`) | Alta | hecho (166 pruebas en 10 archivos, todas pasan, 2026-11-09, hito RBAC y riesgos UI; comunicado por el agente principal, informe POR VERIFICAR. Antes: 135 pruebas en 8 archivos, todas pasan, 2026-11-09; incluye `evidencias.test.tsx` 17; `tsc -b`, `lint` y `build` sin errores). Antes: 118 en 7 archivos | — | `frontend/` | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.3 |
| Evidencias: pruebas de extremo a extremo HTTP (alta, descarga, estado) y manual en navegador | Alta | pendiente (solo automatizadas; sin HTTP real ni Postman) | Backend `lab` con `INCIDESEC_EVIDENCIAS_DIR`; O02 | `backend/`, `frontend/` | `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` |
| Frontend: análisis de tipos, lint y build (`tsc -b`, `eslint .`, `pnpm build`) | Alta | hecho (sin errores; bundle 578.6 kB) | — | `frontend/` | `INFORME_FRONTEND_HITO1.md` |
| Pruebas de integración de la interfaz con backend real (login exitoso, incidentes) | Alta | pendiente | Credenciales de laboratorio; cuenta con permisos | `frontend/` + backend lab | — |
| HTTP real del módulo de incidentes | Alta | pendiente | Re-bootstrap | `incidentes` | `ESTADO_ACTUAL` §11 |
| Colección Postman: `8b` (incidentes), `8c` (acciones), `8d` (riesgos) | Alta | pendiente (no ejecutada) | Reimportar colección; re-bootstrap; modelo vigente para `8d` | `backend/postman/` | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §5.1 |
| E2E (Playwright) del flujo login → incidentes → estado | Media | pendiente (no instalado) | Decisión de herramienta | `frontend/` | — |
| Usabilidad con usuarios reales (Etapa 3) | Alta | pendiente | Usuarios, guion y registro de resultados | — | — |
| Accesibilidad automatizada (axe) y contraste (WCAG AA) | Media | pendiente (contraste calculado a mano por el auditor) | Herramienta | `frontend/`, `styles/tokens.css` | `GUIA_COMPLETA_FRONTEND.md` §21 |
| Seguridad: pruebas HTTP de aislamiento en incidentes y riesgos | Alta | pendiente | Re-bootstrap; dos organizaciones de laboratorio | `incidentes`, `riesgos` | `MATRIZ_TRAZABILIDAD` (RNF-01) |
| Rendimiento y carga | Baja | pendiente | Entorno de laboratorio | — | — |
| Concurrencia (evaluación de riesgo, altas simultáneas) | Media | pendiente | — | `riesgos`, `incidentes` | `DECISIONES_TECNICAS` D28, D36 |

## 5. Documentación

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Estado vigente (`ESTADO_ACTUAL.md`) con el hito de frontend | Alta | hecho | — | `docs/estado/` | Este hito |
| Decisiones técnicas del frontend (D42 a D56), de organización (D57 a D66) y de evidencias y saneado (D67 a D75) | Alta | hecho | — | `docs/estado/DECISIONES_TECNICAS.md` | D56 resuelta por D65 (`CLAUDE.md` actualizado en `b5e6436`); D54 y D59 marcadas como superadas (D57–D61; D73); D67 a D75 añadidas en el hito de evidencias |
| Guía del módulo de evidencias (`GUIA_COMPLETA_MODULO_EVIDENCIAS.md`) con la plantilla | Alta | hecho (2026-11-09; estado real: implementado y probado, no validado) | Revisión académica (§6) | `docs/arquitectura/` | Este hito |
| Guía del módulo de organización (`GUIA_COMPLETA_MODULO_ORGANIZACION.md`) y corrección de la guía del frontend (§17.6 sustituido por el estado real) | Alta | hecho | — | `docs/arquitectura/` | Este hito (diagramas PlantUML de componentes, PUT, subida de logotipo y carga de identidad) |
| Guía del frontend con diagramas (selectores, administración, contrato propuesto de personalización) | Alta | hecho | — | `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` | Este hito |
| Informe de pruebas del hito de administración y controles en `docs/pruebas/2026-11-08/` | Alta | pendiente (no creado; el principal decide) | Recuento exacto de `pnpm test` | `docs/pruebas/2026-11-08/` | — |
| Guía completa del frontend y guía de autenticación | Alta | hecho | — | `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`, `GUIA_FRONTEND_AUTENTICACION.md` | Este hito |
| `frontend/README.md` con instrucciones reales | Media | hecho | — | `frontend/` | Este hito |
| Matriz de trazabilidad con RNF-07 y RNF-08 (IDs propuestos) y cobertura del frontend | Alta | hecho parcial (IDs por confirmar en el documento académico) | Revisión académica (§6) | `docs/academico/MATRIZ_TRAZABILIDAD.md` | Este hito |
| Guía de módulo de correo (gateway) con la plantilla | Baja | pendiente | Módulo implementado | — | `docs/arquitectura/PLANTILLA_GUIA_MODULO.md` |
| Guías de Wazuh, IA y reportes con la plantilla | Baja | pendiente | Módulos implementados | — | `PLANTILLA_GUIA_MODULO.md` |
| Colección Postman sincronizada con el backend (reimportar en Postman) | Alta | pendiente | Ejecución de `8b`/`8c`/`8d` | `backend/postman/` | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` |
| Nota sobre dominios de laboratorio en la guía de Postman (`lab-a` frente a `lab-brian-a`) | Media | hecho parcial (nota añadida; valores no cambiados: POR VERIFICAR) | Confirmación del usuario | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` | Este hito |
| Diagramas UML/C4 con estructuras antiguas | Alta | pendiente | Revisión académica (§6) | Documento de grado (ubicación de los diagramas: POR VERIFICAR; no están en el repositorio) | — |
| Confirmar que el agente `documentador-incidesec` se invoca por nombre en una sesión nueva | Baja | pendiente | Nueva sesión | `.claude/agents/` | `ESTADO_ACTUAL` §9 |
| Registrar el hash del commit del hito de frontend | Alta | pendiente | Commit aprobado por el usuario | Git | `ESTADO_ACTUAL` §9 |

## 6. Documento académico

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Contrastar la redacción de RF-01 a RF-13 y de los RNF con las implementaciones | Alta | pendiente (el documento de 418 páginas no está en el repositorio) | Acceso al PDF por el usuario | `docs/academico/` | `REFERENCIA_ACADEMICA_INCIDESEC.md` §9 |
| Revisar diagramas UML/C4 con estructuras antiguas (capítulo 3.4) | Alta | pendiente | Revisión académica del 9-11 | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Evidencias para 3.6 (validación y pruebas): reportes de pruebas, Postman, usabilidad | Alta | parcial. Evidencia disponible: unitarias 173 (tras `7cc94c5`; 171 antes) y de integración 154 (`mvn`, 2026-11-09, `Incidesec_test`, 0 fallos según `INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md`; antes 157/139 y 151/125); HTTP real 23/23 de seguridad (2026-11-07); frontend con `fetch` simulado: 135 en 8 archivos (2026-11-09, todas pasan). Límites: sin usabilidad con usuarios, sin E2E, sin Postman ejecutada, sin HTTP real del frontend ni de incidentes, riesgos y evidencias | Pruebas pendientes (§4) | Documento | `INFORME_CIERRE_RIESGOS.md`; `INFORME_CIERRE_FINAL_SEGURIDAD.md`; `INFORME_FRONTEND_HITO1.md` |
| Costos (3.7) | Media | pendiente: no hay datos de costos en el repositorio y no se inventan | Datos del usuario | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Implementación real del prototipo (3.8): descripción, capturas y limitaciones | Alta | parcial: **descripción de implementación disponible** (login, layout, incidentes, administración, selectores, botón Volver; módulos de seguridad, incidentes y riesgos en backend). Capturas no existen. Limitaciones en `GUIA_COMPLETA_FRONTEND.md` §21 y `ESTADO_ACTUAL` §10 | Capturas del frontend con backend real; decisión sobre datos de demostración | Documento | `GUIA_COMPLETA_FRONTEND.md`; `GUIA_COMPLETA_MODULO_*.md` |
| Umbrales y criterios del modelo de riesgo con fundamentación | Alta | pendiente | Ver §1 | Documento y `docs/academico/PROPUESTA_MODELO_RIESGO.md` | — |
| Identificadores RF y RNF (RF-01 aparece para autenticación y MFA) | Alta | pendiente | Documento académico | `MATRIZ_TRAZABILIDAD` §3 | — |
| Requisitos adicionales pedidos por el usuario (modo oscuro, ES/EN): decidir si se incorporan al documento | Media | pendiente | Decisión del usuario | Documento | `MATRIZ_TRAZABILIDAD` (RNF-07, RNF-08) |
| Apartado 3.4.4 | Alta | pendiente: el contenido del apartado no consta en el repositorio (POR VERIFICAR qué debe cubrir) | Documento de grado | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Conclusiones | Alta | pendiente: depende de 3.6, 3.7 y de las observaciones 1, 5 y 7 de §9 | Documento de grado | Documento | — |

---

## 7. Revisión académica del 9 de noviembre de 2026

Qué se puede demostrar hoy con evidencia citada y qué no.

| Afirmación | ¿Demostrable hoy? | Evidencia o motivo |
|---|---|---|
| Autenticación con JWT, sesión revocable y aislamiento por organización (backend) | Sí | Informe 2026-11-07 (HTTP real 23/23); `SesionesIT`, `AdminIT` |
| Usuarios, roles y permisos con privilegios por operación | Sí | `AdminIT`, `PoliticaPrivilegiosIT` |
| Auditoría de acciones de seguridad (append-only) | Sí | `RolesAuditoriaIT`, `AuditoriaBootstrapIT` |
| Registro, estados e historial de incidentes en el backend | Sí, con pruebas automatizadas | `IncidentesIT` (16/16), `IncidenteServiceTest` (16) |
| Evaluación de riesgo y matriz 5×5 en el backend | Sí, con pruebas automatizadas; no con modelo aprobado | `RiesgosIT` (19/19), `RiesgoServiceTest` (13); umbrales sin aprobar |
| Interfaz de login con gestión segura del token y mensajes traducidos | Sí, con pruebas de componente | `auth.test.tsx` (27) con `fetch` simulado |
| Interfaz de incidentes (listado, registro, detalle, estado e historial) | Sí, con pruebas de componente | `incidents.test.tsx` (16) con `fetch` simulado |
| Evidencias de incidentes: subida, descarga con verificación de SHA-256, estado de conservación (backend y panel) | Sí, con pruebas automatizadas (`EvidenciasIT` 14, unitarias 8, `evidencias.test.tsx` 17); **no con HTTP real ni en navegador** | `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` |
| Configuración de organización y logotipo privado (backend) | Sí, con pruebas de integración; sin HTTP real ni validación | `OrganizacionIT` (15), `LogoValidadorTest` (5), `LogoSanitizadorTest` (5), `LogoAlmacenTest` (2); `GUIA_COMPLETA_MODULO_ORGANIZACION.md` |
| Identidad visual por organización (frontend: colores con contraste AA, idioma y tema predeterminados) | Sí, con pruebas de componente | `organizacion.test.tsx` (28) con `fetch` simulado |
| Idioma ES/EN y modo oscuro | Sí, con pruebas de componente | `prefs.test.tsx` (11) |
| Login exitoso y navegación con datos reales en una demostración | **No comprobado** | Requiere credenciales de laboratorio que el agente no verificó; hacerlo antes del 9-11 o describirlo como pendiente |
| Pruebas de usabilidad con usuarios de PYMES | **No** | No existen; sin usuarios ni resultados |
| Evaluación de riesgo en la interfaz | **Sí, sin validar** (2026-11-09: pantalla `/riesgos`, PROBADA con `fetch` simulado) | Modelo 5×5 no cargado; sin navegador; no presenta ningún modelo como aprobado |
| Matriz de riesgo con umbrales aprobados | **No** | Pendiente de fundamentación y aprobación |
| MFA (TOTP y correo) en funcionamiento | **No demostrable en navegador ni en producción** | Implementado y probado automáticamente (2026-11-09); apagado (`totp-disponible=false`); correo bloqueado para producción; MFA obligatorio no activado (D108) |
| Correo entrante (Postfix/Rspamd), Wazuh, IA, reportes, procedencia de evidencias | **No** | Sin código (procedencia: no existe en el esquema) |
| Migraciones versionadas con Flyway (sobre el esquema de BD) | **No** (preparadas y probadas solo en bases temporales; no adoptadas en `Incidesec_test` ni en `incidesec_dev`) | `docs/arquitectura/ESTRATEGIA_FLYWAY.md` |
| Costos del proyecto (3.7) | **No** | Sin datos en el repositorio |
| Capturas de pantalla del prototipo | **No** | No se han generado |
| Colección Postman ejecutada | **No** | Pendiente de reimportar y ejecutar |

Decisiones que el usuario debe tomar antes del 9-11 (las que bloquean la demostración):
1. Autorizar el re-bootstrap en `Incidesec_test` (`.\scripts\iniciar.cmd lab -Bootstrap`) para que los ADMIN tengan `INCIDENTES_*` y `RIESGOS_*`.
2. Confirmar la base permitida del bootstrap (hallazgo H1).
3. Decidir si el MFA se activa tras la validación manual (A9 implementado y probado automáticamente; MFA obligatorio NO activado; correo bloqueado para producción). La migración V36 ya está aplicada en `Incidesec_test`; V35 es obsoleta.
4. Decidir si se muestran o no los módulos "en desarrollo" en la demostración.
5. Aportar el documento académico o confirmar la redacción de RF-01 a RF-13 y de los RNF.

## 8. Mantenimiento de este plan

- Se actualiza al cerrar cada hito, junto con `ESTADO_ACTUAL.md`.
- Una actividad solo pasa a `hecho` con evidencia citada (informe con fecha, fichero o ejecución real).
- No se añaden porcentajes de avance sin definir antes el criterio.

---

## 9. Observaciones de la relatora (7)

Estado según evidencia del repositorio, no según documentos escritos. Los textos de las observaciones no constan en el repositorio: solo se registran título y prioridad indicados por el usuario.

| # | Observación | Prioridad | Estado según evidencia | Evidencia | Acción pendiente |
|---|---|---|---|---|---|
| 1 | Coherencia de alcance e implementación | Crítica | **Parcial.** Implementado en backend: identidad, usuarios, roles y auditoría (validado según informe 2026-11-07); incidentes y riesgos (probados, no validados). Implementado en frontend: login, incidentes, administración (probado con `fetch` simulado). **No implementado:** correo entrante, Wazuh, IA, reportes. Evidencias de incidentes: implementadas y probadas (2026-11-09), sin validar. La personalización por organización está implementada y probada (2026-11-09), sin validar | `docs/academico/MATRIZ_TRAZABILIDAD.md`; `ESTADO_ACTUAL` §4 | Ajustar el texto del documento a lo implementado o marcar explícitamente lo diseñado |
| 2 | Contextualización documental de MYPES y PYMES | Alta | **Pendiente.** El documento de grado no está en el repositorio; el contexto solo consta en `REFERENCIA_ACADEMICA_INCIDESEC.md` §1 | `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §1, §9 | Aportar el texto del capítulo de contexto y contrastarlo con el repositorio |
| 3 | Integración de correo y Wazuh | Crítica | **Pendiente.** Sin código del gateway (Postfix y Rspamd) ni de Wazuh. Tablas `senales`, `senales_correo`, `senales_wazuh` solo en el esquema. El SMTP del código es saliente y solo para MFA (probado con GreenMail; sin entrega a buzón real) | `ESTADO_ACTUAL` §4; `MATRIZ_TRAZABILIDAD` (señales, Wazuh) | Decidir si se implementa en el plazo o se presenta como diseño; preparar infraestructura de laboratorio |
| 4 | Metodología y evidencia de validación | Alta | **Parcial.** Hay pruebas automatizadas (backend: 173 unitarias (tras `7cc94c5`) y 159 de integración (154 más `RbacModulosNuevosIT` 5), 0 fallos el 2026-11-09 (comunicado; informe POR VERIFICAR); frontend: 166 pruebas con `fetch` simulado (10 archivos), todas pasan, 2026-11-09). Faltan: usabilidad con usuarios, E2E, HTTP real de incidentes y riesgos, ejecución de Postman, validación de umbrales | §4 y §5 de este plan; `ESTADO_ACTUAL` §5 | Ejecutar y registrar la usabilidad (Etapa 3), Postman `8b`, `8c`, `8d`, y pruebas HTTP reales |
| 5 | Fundamentación y evaluación de IA | Crítica | **Pendiente.** El servicio de IA no existe en el repositorio (sin Python, FastAPI, dataset ni métricas). La metodología menciona "evaluación específica de IA" sin evidencia | `REFERENCIA_ACADEMICA_INCIDESEC.md` §3, §5 | Definir alcance mínimo, dataset y métricas antes de implementar; no declarar resultados |
| 6 | Evaluación y priorización de riesgos | Alta | **Parcial.** RF-07 y RF-08 implementados y probados en backend (`RiesgoServiceTest` 13, `RiesgosIT` 19), sin modelo aprobado cargado ni pantalla. Pendiente: fundamentación de la matriz con referencia a ISO 31000:2018 e IEC 31010:2019 (como marco de principios y técnicas; las normas no fijan umbrales); umbrales 1–4, 5–9, 10–16 y 17–25 sin aprobar; examen de combinaciones de impacto severo; diferencia entre riesgo inherente y residual (el código no implementa dos evaluaciones); escenarios (E07) | `REFERENCIA_ACADEMICA_INCIDESEC.md` §7; `MATRIZ_TRAZABILIDAD` §1 | Aprobar criterios y umbrales con fundamentación; decidir el tratamiento de inherente frente a residual |
| 7 | Seguridad y tratamiento de evidencias | Crítica | **Parcial.** Seguridad de identidad validada según informe 2026-11-07 (sesión opaca en cookie HttpOnly con revalidación en BD, sesión revocable, aislamiento por organización, auditoría append-only, límite de intentos en memoria; el informe de 2026-11-07 valida el JWT anterior, ya retirado). MFA (TOTP y correo) implementado y probado automáticamente el 2026-11-09, apagado y sin validación manual (V36 aplicada solo en `Incidesec_test`). **Evidencias: implementadas y probadas automáticamente (2026-11-09), NO validadas** (almacenamiento privado fuera de BD, SHA-256 verificado al descargar, descargas auditadas; sin HTTP real ni navegador). Brecha: la procedencia u origen no existe en el esquema. Detalle de auditoría: el único escritor admite motivos literales (`AuditoriaService.json`), no verificado sobre filas reales. Límites: `TRUNCATE` sin cubrir y limitador de una instancia | `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`; `GUIA_COMPLETA_MODULO_SEGURIDAD.md` §K | Prueba manual y HTTP real de evidencias; decidir procedencia u origen (propuesta de esquema solo con aprobación); añadir la carpeta Postman; corregir el MFA (A9) y aprobar privilegios mínimos con respaldo |

### 9.1 Apartados académicos a completar

| Apartado | Estado según evidencia | Evidencia disponible |
|---|---|---|
| 3.4.4 | Pendiente: contenido no consta en el repositorio (POR VERIFICAR) | — |
| 3.6 Validación y pruebas | Parcial, con límites (ver fila de §6) | Unitarias 173 y de integración 159 (154 más `RbacModulosNuevosIT` 5; comunicado, 0 fallos; 173 tras `7cc94c5`); HTTP real 23/23 de seguridad (2026-11-07); frontend 135 con `fetch` simulado (2026-11-09, todas pasan) |
| 3.7 Costos | Pendiente; no hay datos de costos en el repositorio y no se inventan | — |
| 3.8 Desarrollo del prototipo | Descripción de implementación disponible; capturas pendientes | `GUIA_COMPLETA_FRONTEND.md`; guías de módulos de seguridad, incidentes y riesgos |
| Conclusiones | Pendiente; depende de 3.6, 3.7 y de las observaciones 1, 5 y 7 | — |
