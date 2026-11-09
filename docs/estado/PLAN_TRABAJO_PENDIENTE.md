# PLAN_TRABAJO_PENDIENTE — IncideSec

Actualizado: 2026-11-08 (tras el hito "frontend: diseño, temas, i18n, login real, layout/rutas protegidas e incidentes").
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
| Temas (claro, oscuro, sistema) | Media | hecho parcial (PROBADO; sin prueba de contraste automatizada) | Herramienta de contraste (B7, B8 de la guía) | `shared/theme`, `styles/tokens.css` | `prefs.test.tsx` (7) |
| Internacionalización ES/EN | Media | hecho parcial (paridad comprobada por tipo; sin prueba en ejecución) | Pruebas de paridad en runtime | `i18n/` | `prefs.test.tsx`; `tsc -b` |
| Navegación y permisos (menú, 403, 404, error) | Alta | hecho parcial (PROBADO; sin E2E) | — | `app/`, `features/shell` | `auth.test.tsx` (menú y rutas) |
| Responsive (escritorio y cajón móvil) | Media | hecho parcial (IMPLEMENTADO; sin pruebas de viewport ni de navegadores) | Playwright o equivalente | `app/layouts/AppLayout.tsx` | — |
| Dashboard (inicio con datos reales de sesión y estado de módulos) | Media | hecho parcial (sin indicadores: dependen de reportes) | Reportes (backend) | `features/shell/pages/HomePage.tsx` | `auth.test.tsx` (inicio) |
| Administración de usuarios | Media | pendiente (backend RF-02 existe; sin pantalla) | Diseño de pantallas; listado de usuarios para asignar responsable | `features/users` (no existe) | — |
| Administración de roles y permisos | Media | pendiente (backend existe; sin pantalla) | Igual que usuarios | `features/roles` (no existe) | — |
| Incidentes: listado, registro, detalle, cambio de estado, historial y acciones | Alta | hecho parcial (IMPLEMENTADO y PROBADO con `fetch` simulado; no VALIDADO contra backend real) | Verificación con backend lab y cuenta con `INCIDENTES_*` | `features/incidents` | `incidents.test.tsx` (14) |
| Incidentes: asignación de responsable | Media | pendiente (requiere elegir un usuario) | Listado de usuarios accesible con permiso (POR VERIFICAR) | `features/incidents` | — |
| Evaluación de riesgo y matriz 5×5 en pantalla | Alta | pendiente (backend RF-07/RF-08 PROBADO automatizado; la UI no debe mostrar un modelo como aprobado) | Aprobación de umbrales (§1) y modelo cargado | `features/risks` (no existe) | `MATRIZ_TRAZABILIDAD` (RF-07, RF-08) |
| Evidencias y adjuntos | Media | pendiente (sin backend) | Backend de evidencias (§1) | — | — |
| Señales de correo (bandeja de señales) | Baja | pendiente (sin backend) | Gateway Postfix/Rspamd (§3) | — | — |
| Alertas de Wazuh | Baja | pendiente (sin backend) | Integración Wazuh (§3) | — | — |
| Reportes e indicadores | Media | pendiente (sin backend) | Reportes (§1) | — | — |
| Auditoría (consulta en pantalla) | Media | pendiente (backend `GET /api/admin/auditoria` existe) | Diseño de pantalla | `features/audit` (no existe) | `RolesAuditoriaIT` (backend) |
| Políticas e integraciones (pantallas) | Baja | pendiente (sin diseño) | Alcance | — | — |
| Asistente de IA (pantalla) | Baja | pendiente (sin servicio) | Servicio IA (§3) | — | `MATRIZ_TRAZABILIDAD` (IA) |
| Calidad: contraste automatizado, axe, E2E Playwright, paridad es/en en ejecución, CSP, code splitting (bundle 578.6 kB), limpieza de claves i18n sin uso | Media | pendiente | Herramientas de prueba | `frontend/` | `GUIA_COMPLETA_FRONTEND.md` §21 |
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
| Frontend: pruebas de componente y unitarias (`pnpm test`, 53) | Alta | hecho parcial (53 pasan en una ejecución; falta una segunda corrida registrada) | — | `frontend/` | `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` |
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
| Decisiones técnicas del frontend (D42 a D49) | Alta | hecho | — | `docs/estado/DECISIONES_TECNICAS.md` | Este hito |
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
| Evidencias para 3.6 (validación y pruebas): reportes de pruebas, Postman, usabilidad | Alta | parcial (hay informes automatizados; falta usabilidad, E2E y Postman) | Pruebas pendientes (§4) | Documento | `INFORME_CIERRE_RIESGOS.md`; `INFORME_FRONTEND_HITO1.md` |
| Costos (3.7) | Media | pendiente: no hay datos de costos en el repositorio y no se inventan | Datos del usuario | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Implementación real del prototipo (3.8): descripción, capturas y limitaciones | Alta | pendiente (capturas no existen aún) | Capturas del frontend con backend real; decisión sobre datos de demostración | Documento | `GUIA_COMPLETA_FRONTEND.md` |
| Umbrales y criterios del modelo de riesgo con fundamentación | Alta | pendiente | Ver §1 | Documento y `docs/academico/PROPUESTA_MODELO_RIESGO.md` | — |
| Identificadores RF y RNF (RF-01 aparece para autenticación y MFA) | Alta | pendiente | Documento académico | `MATRIZ_TRAZABILIDAD` §3 | — |
| Requisitos adicionales pedidos por el usuario (modo oscuro, ES/EN): decidir si se incorporan al documento | Media | pendiente | Decisión del usuario | Documento | `MATRIZ_TRAZABILIDAD` (RNF-07, RNF-08) |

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
