# PLAN_TRABAJO_PENDIENTE — IncideSec

Actualizado: 2026-11-09 (pulido de UI de Roles y layout, sin commit). Antes: 2026-11-08 (tras el hito "frontend: diseño, temas, i18n, login real, layout/rutas protegidas e incidentes", y el hito de administración, selector de idioma y tema por menú, y botón Volver; cambios sin commit).
Entrega prioritaria: Etapa 3, jueves 2026-11-12 (pruebas unitarias, integración, regresión y usabilidad). Revisión académica: 2026-11-09.

**Leyenda de estado:** `pendiente` (no iniciado) · `en curso` · `hecho parcial` (existe código o documentación, con límites) · `hecho` (con evidencia citada).
**Prioridad:** Alta (bloquea la entrega del 12-11 o una decisión académica), Media (necesario para el alcance del Taller II), Baja (alcance futuro o dependiente de infraestructura externa).
**Porcentajes:** no se dan. Se usa solo el estado por actividad, con evidencia, para no inventar cifras de avance.

Regla de lectura: "VALIDADO" solo cuando hay ejecución real citada y criterio académico confirmado. Lo que aquí figura como `hecho` tiene su evidencia en la columna correspondiente.

---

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
| Carga segura del modelo 5×5 en laboratorio (`backend/sql/riesgos/` R01–R06) | Alta | preparado, no ejecutado (no probado contra PostgreSQL: `psql` no instalado) | Aprobación de umbrales; respaldo verificable; aprobación explícita | `riesgos` | `backend/sql/riesgos/README.md`; `ESTADO_ACTUAL` §6 |
| Decidir si evaluar incidentes `CERRADO` o `FALSO_POSITIVO` es válido | Media | pendiente de decisión de producto | — | `riesgos` (`RiesgoRepositorio.bloquearIncidente`) | `MATRIZ_TRAZABILIDAD` §3 |
| Asignación de permisos `RIESGOS_LEER` y `RIESGOS_EVALUAR` a las organizaciones reales | Alta | pendiente (procedimiento documentado sin ejecutar) | Re-bootstrap (fila anterior) | `seguridad` (`BootstrapService`) | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §2 (procedimiento de bootstrap; sin ejecutar para riesgos) |
| Evidencias de incidentes y almacenamiento seguro (archivos privados, sha256) | Media | pendiente (sin código; tabla `evidencias` en el esquema) | Revisar SQL definitivo antes de implementar | `incidentes` | `docs/IncideSec_Esquema_Completo_34_Tablas.sql`; `MATRIZ_TRAZABILIDAD` (fila Evidencias) |
| MFA por correo: validación integral | Alta | hecho parcial (código y pruebas unitarias; apagado por defecto; V35 no aplicada; SQL JDBC sin probar contra PostgreSQL; sin entrega a buzón real) | Aprobar y aplicar `backend/sql/V35__desafios_verificacion.sql` en `Incidesec_test` con respaldo; `INCIDESEC_MFA_SECRET` y SMTP | `seguridad/mfa` | `ESTADO_ACTUAL` §7; `MfaServiceTest` (22), `SmtpMfaMailerTest` (2), `MfaDisponibilidadIT` (4) |
| Privilegios mínimos PostgreSQL y bloqueo de `TRUNCATE` sobre auditoría e historiales | Media | pendiente de aprobación (SQL preparado, no aplicado) | Aprobación con respaldo | `backend/sql/privilegios_minimos_aplicacion.sql` | `MATRIZ_TRAZABILIDAD` §3 (hallazgo #5) |
| Límite de intentos de login compartido entre instancias | Baja | pendiente (limitador en memoria, una instancia) | Infraestructura compartida | `seguridad` (`LimitadorLogin`) | `DECISIONES_TECNICAS` D16 |
| Respaldos y despliegue (VPS) | Media | pendiente | Decisión de infraestructura | — | `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` (sección VPS) — POR VERIFICAR su contenido actual |
| Pruebas de rendimiento del backend | Baja | pendiente (no hay pruebas de carga) | Entorno de laboratorio estable | — | — |
| Pruebas de concurrencia de evaluación de riesgo | Media | pendiente (sin prueba real de concurrencia) | — | `riesgos` | `INFORME_CIERRE_RIESGOS.md` |
| Reportes e indicadores (endpoints) | Media | pendiente | Modelos de datos aprobados para indicadores | — | `MATRIZ_TRAZABILIDAD` (Reportes: D No) |
| Automatizaciones y recordatorios (p. ej., vencimiento de incidentes) | Baja | pendiente (sin diseño) | Reglas de negocio aprobadas | — | — |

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
| Administración de usuarios (listado, alta, activar o desactivar, roles) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin paginación ni filtros en API; sin edición de nombre, correo ni contraseña en API; sin validación con backend real) | Verificación con backend lab y cuenta con `USUARIOS_*` y `ROLES_*` | `features/admin` | `admin.test.tsx` (25 contando `it.each`, recuento estático del 2026-11-09) |
| Administración de roles y permisos (crear, renombrar, permisos) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin validación con backend real) | Igual que usuarios | `features/admin` | `admin.test.tsx` |
| Personalización por organización (nombre visible, colores, modo, idioma, logo) | Media | pendiente (contrato propuesto en `GUIA_COMPLETA_FRONTEND.md` §17.6, no aprobado; sin API, entidad ni permiso `ORGANIZACION_CONFIGURAR`, que no existe) | Contrato backend aprobado; decisión del usuario; sin migración (tabla existente) | backend `seguridad` o nuevo módulo (decidir) y `features/settings` (no existe) | `configuracion_organizacion` en el esquema; la usa el MFA |
| Incidentes: listado, registro, detalle, cambio de estado, historial y acciones | Alta | hecho parcial (IMPLEMENTADO y PROBADO con `fetch` simulado; no VALIDADO contra backend real) | Verificación con backend lab y cuenta con `INCIDENTES_*` | `features/incidents` | `incidents.test.tsx` (14) |
| Incidentes: asignación de responsable | Media | pendiente (requiere elegir un usuario) | Listado de usuarios accesible con permiso (POR VERIFICAR) | `features/incidents` | — |
| Evaluación de riesgo y matriz 5×5 en pantalla | Alta | pendiente (backend RF-07/RF-08 PROBADO automatizado; la UI no debe mostrar un modelo como aprobado) | Aprobación de umbrales (§1) y modelo cargado | `features/risks` (no existe) | `MATRIZ_TRAZABILIDAD` (RF-07, RF-08) |
| Evidencias y adjuntos | Media | pendiente (sin backend) | Backend de evidencias (§1) | — | — |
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
| Unitarias backend (`mvn -B -ntp test`) | Alta | hecho (151 ejecutadas, 0 fallos, 2026-11-08) | — | backend | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/unit-mvn-test.txt` |
| Integración backend (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (125 ejecutadas, 0 fallos, 2026-11-08) | — | backend | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/integracion-completa.txt` |
| Regresión completa tras los cambios del frontend | Alta | pendiente (los cambios son solo de frontend; reejecutar la suite backend si cambia código Java) | — | backend | — |
| Frontend: pruebas de componente y unitarias (`pnpm test`) | Alta | hecho parcial (87 pasan en una ejecución del agente principal, hito de 2026-11-09, comunicado; falta segunda corrida y recuento exacto por archivo, POR VERIFICAR) | — | `frontend/` | Sin informe del hito de administración; el informe `INFORME_FRONTEND_HITO1.md` cita 53 (hito anterior) |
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
| Decisiones técnicas del frontend (D42 a D56) | Alta | hecho | — | `docs/estado/DECISIONES_TECNICAS.md` | Hitos de frontend (D50 a D56 añadidas; D56 pendiente de decisión sobre `CLAUDE.md`) |
| Guía del frontend con diagramas (selectores, administración, contrato propuesto de personalización) | Alta | hecho | — | `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` | Este hito |
| Informe de pruebas del hito de administración y controles en `docs/pruebas/2026-11-08/` | Alta | pendiente (no creado; el principal decide) | Recuento exacto de `pnpm test` | `docs/pruebas/2026-11-08/` | — |
| Guía completa del frontend y guía de autenticación | Alta | hecho | — | `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`, `GUIA_FRONTEND_AUTENTICACION.md` | Este hito |
| `frontend/README.md` con instrucciones reales | Media | hecho | — | `frontend/` | Este hito |
| Matriz de trazabilidad con RNF-07 y RNF-08 (IDs propuestos) y cobertura del frontend | Alta | hecho parcial (IDs por confirmar en el documento académico) | Revisión académica (§6) | `docs/academico/MATRIZ_TRAZABILIDAD.md` | Este hito |
| Guía de módulo de correo (gateway) con la plantilla | Baja | pendiente | Módulo implementado | — | `docs/arquitectura/PLANTILLA_GUIA_MODULO.md` |
| Guías de Wazuh, IA, reportes, evidencias con la plantilla | Baja | pendiente | Módulos implementados | — | `PLANTILLA_GUIA_MODULO.md` |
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
| Evidencias para 3.6 (validación y pruebas): reportes de pruebas, Postman, usabilidad | Alta | parcial. Evidencia disponible: unitarias 151 y de integración 125 (`mvn`, 2026-11-08, `Incidesec_test`); HTTP real 23/23 de seguridad (2026-11-07); frontend con `fetch` simulado (87 según el agente principal, hito de 2026-11-09, POR VERIFICAR). Límites: sin usabilidad con usuarios, sin E2E, sin Postman ejecutada, sin HTTP real del frontend ni de incidentes y riesgos | Pruebas pendientes (§4) | Documento | `INFORME_CIERRE_RIESGOS.md`; `INFORME_CIERRE_FINAL_SEGURIDAD.md`; `INFORME_FRONTEND_HITO1.md` |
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
| Interfaz de incidentes (listado, registro, detalle, estado e historial) | Sí, con pruebas de componente | `incidents.test.tsx` (14) con `fetch` simulado |
| Idioma ES/EN y modo oscuro | Sí, con pruebas de componente | `prefs.test.tsx` (7) |
| Login exitoso y navegación con datos reales en una demostración | **No comprobado** | Requiere credenciales de laboratorio que el agente no verificó; hacerlo antes del 9-11 o describirlo como pendiente |
| Pruebas de usabilidad con usuarios de PYMES | **No** | No existen; sin usuarios ni resultados |
| Evaluación de riesgo en la interfaz | **No** | No hay pantalla |
| Matriz de riesgo con umbrales aprobados | **No** | Pendiente de fundamentación y aprobación |
| MFA por correo en funcionamiento | **No** | Apagado; V35 sin aplicar; sin entrega a buzón real |
| Correo entrante (Postfix/Rspamd), Wazuh, IA, reportes, evidencias | **No** | Sin código |
| Costos del proyecto (3.7) | **No** | Sin datos en el repositorio |
| Capturas de pantalla del prototipo | **No** | No se han generado |
| Colección Postman ejecutada | **No** | Pendiente de reimportar y ejecutar |

Decisiones que el usuario debe tomar antes del 9-11 (las que bloquean la demostración):
1. Autorizar el re-bootstrap en `Incidesec_test` (`.\scripts\iniciar.cmd lab -Bootstrap`) para que los ADMIN tengan `INCIDENTES_*` y `RIESGOS_*`.
2. Confirmar la base permitida del bootstrap (hallazgo H1).
3. Decidir si V35 (MFA) se aplica antes de la entrega o se presenta como implementado y no activado.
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
| 1 | Coherencia de alcance e implementación | Crítica | **Parcial.** Implementado en backend: identidad, usuarios, roles y auditoría (validado según informe 2026-11-07); incidentes y riesgos (probados, no validados). Implementado en frontend: login, incidentes, administración (probado con `fetch` simulado). **No implementado:** correo entrante, Wazuh, IA, reportes, evidencias, personalización por organización | `docs/academico/MATRIZ_TRAZABILIDAD.md`; `ESTADO_ACTUAL` §4 | Ajustar el texto del documento a lo implementado o marcar explícitamente lo diseñado |
| 2 | Contextualización documental de MYPES y PYMES | Alta | **Pendiente.** El documento de grado no está en el repositorio; el contexto solo consta en `REFERENCIA_ACADEMICA_INCIDESEC.md` §1 | `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §1, §9 | Aportar el texto del capítulo de contexto y contrastarlo con el repositorio |
| 3 | Integración de correo y Wazuh | Crítica | **Pendiente.** Sin código del gateway (Postfix y Rspamd) ni de Wazuh. Tablas `senales`, `senales_correo`, `senales_wazuh` solo en el esquema. El SMTP del código es saliente y solo para MFA (probado con GreenMail; sin entrega a buzón real) | `ESTADO_ACTUAL` §4; `MATRIZ_TRAZABILIDAD` (señales, Wazuh) | Decidir si se implementa en el plazo o se presenta como diseño; preparar infraestructura de laboratorio |
| 4 | Metodología y evidencia de validación | Alta | **Parcial.** Hay pruebas automatizadas (backend: 151 unitarias y 125 de integración el 2026-11-08; frontend: 87 con `fetch` simulado, comunicado el 2026-11-09, POR VERIFICAR). Faltan: usabilidad con usuarios, E2E, HTTP real de incidentes y riesgos, ejecución de Postman, validación de umbrales | §4 y §5 de este plan; `ESTADO_ACTUAL` §5 | Ejecutar y registrar la usabilidad (Etapa 3), Postman `8b`, `8c`, `8d`, y pruebas HTTP reales |
| 5 | Fundamentación y evaluación de IA | Crítica | **Pendiente.** El servicio de IA no existe en el repositorio (sin Python, FastAPI, dataset ni métricas). La metodología menciona "evaluación específica de IA" sin evidencia | `REFERENCIA_ACADEMICA_INCIDESEC.md` §3, §5 | Definir alcance mínimo, dataset y métricas antes de implementar; no declarar resultados |
| 6 | Evaluación y priorización de riesgos | Alta | **Parcial.** RF-07 y RF-08 implementados y probados en backend (`RiesgoServiceTest` 13, `RiesgosIT` 19), sin modelo aprobado cargado ni pantalla. Pendiente: fundamentación de la matriz con referencia a ISO 31000:2018 e IEC 31010:2019 (como marco de principios y técnicas; las normas no fijan umbrales); umbrales 1–4, 5–9, 10–16 y 17–25 sin aprobar; examen de combinaciones de impacto severo; diferencia entre riesgo inherente y residual (el código no implementa dos evaluaciones); escenarios (E07) | `REFERENCIA_ACADEMICA_INCIDESEC.md` §7; `MATRIZ_TRAZABILIDAD` §1 | Aprobar criterios y umbrales con fundamentación; decidir el tratamiento de inherente frente a residual |
| 7 | Seguridad y tratamiento de evidencias | Crítica | **Parcial.** Seguridad de identidad validada según informe 2026-11-07 (JWT con revalidación en BD, sesión revocable, aislamiento por organización, auditoría append-only, límite de intentos en memoria). MFA apagado y sin validar en BD (V35 sin aplicar). **Evidencias: sin código** (la tabla `evidencias` existe, sin almacenamiento privado ni verificación de SHA-256 en código). Detalle de auditoría: el único escritor admite motivos literales (`AuditoriaService.json`), no verificado sobre filas reales. Límites: `TRUNCATE` sin cubrir y limitador de una instancia | `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`; `GUIA_COMPLETA_MODULO_SEGURIDAD.md` §K | Diseñar evidencias con almacenamiento privado (SQL revisado antes); aprobar V35 y privilegios mínimos con respaldo |

### 9.1 Apartados académicos a completar

| Apartado | Estado según evidencia | Evidencia disponible |
|---|---|---|
| 3.4.4 | Pendiente: contenido no consta en el repositorio (POR VERIFICAR) | — |
| 3.6 Validación y pruebas | Parcial, con límites (ver fila de §6) | Unitarias 151 y de integración 125 (`mvn`, 2026-11-08); HTTP real 23/23 de seguridad (2026-11-07); frontend 87 con `fetch` simulado (comunicado 2026-11-09; POR VERIFICAR) |
| 3.7 Costos | Pendiente; no hay datos de costos en el repositorio y no se inventan | — |
| 3.8 Desarrollo del prototipo | Descripción de implementación disponible; capturas pendientes | `GUIA_COMPLETA_FRONTEND.md`; guías de módulos de seguridad, incidentes y riesgos |
| Conclusiones | Pendiente; depende de 3.6, 3.7 y de las observaciones 1, 5 y 7 | — |
