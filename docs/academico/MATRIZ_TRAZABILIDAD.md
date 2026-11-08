# Matriz de trazabilidad — IncideSec

Fecha de corte: 2026-11-08 · Commit de referencia: `34c9c48` (HEAD). El módulo de riesgos y los documentos de hoy no están commiteados.

**Aviso sobre los identificadores.** El documento académico (PDF de 418 páginas) **no está en el repositorio** y no se ha contrastado su redacción. Solo se usan como identificador los que constan en `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` (RF-07 y RF-08, confirmados por el usuario en forma resumida) y en los informes del repositorio (RF-01, RF-02, RNF-01, RNF-02, RNF-04). Todo lo demás lleva **"ID por confirmar con documento académico"**. No se inventan números.

**Leyenda de estado.** D = diseñado; I = implementado; P = probado con ejecución automatizada citada; V = validado (además, ejecución de HTTP real o Postman y criterio académico confirmado). "No" significa que no se cumple o que no hay evidencia.

**Pruebas automatizadas frente a manuales.** Las cifras de pruebas son las ejecutadas por `mvn` y se citan con su fecha. La colección Postman **no se ha ejecutado** en ningún módulo. El usuario informó (2026-11-08) haber probado incidentes con Postman, sin aportar resultados ni capturas: no se cuenta como evidencia.

---

## 1. Matriz

| ID | Descripción | Módulo | Estado (D / I / P / V) | Archivos | Endpoint | Pruebas | Evidencia | Sección académica | Pendientes |
|---|---|---|---|---|---|---|---|---|---|
| RF-01 | Autenticación: login, sesión, logout, perfil | Seguridad | D Sí · I Sí · P Sí · V Sí (informe 2026-11-07, con reserva) | `seguridad/servicio/AuthService`, `seguridad/servicio/SesionService`, `seguridad/seguridad/SesionJwtConverter`, `seguridad/web/*` | `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout` | `AuthIT`, `AuthServiceTest`, `SesionesIT`, `SesionJwtConverterTest`; HTTP real 23/23 | `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md` §7 y §8; `http_real.txt` | Pendiente de confirmar (ID por confirmar: el texto del RF-01 no está verificado) | **Reserva:** `InactividadRealIT` falló en la suite completa del 2026-11-08 (401 en lugar de 200; causa no determinada). Ver `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` §5 |
| RF-01 (segundo uso del mismo ID) | Segundo factor por correo (MFA) | Seguridad (`mfa/*`) | D Sí · I Sí (apagado por defecto) · P parcial · V No | `seguridad/mfa/*`, `MfaController`, `backend/sql/V35__desafios_verificacion.sql` (no aplicado) | `POST /api/auth/mfa/verificar`, `POST /api/auth/mfa/reenviar` (solo con MFA habilitado) | `MfaServiceTest` (22, repositorio en memoria), `SmtpMfaMailerTest` (2, GreenMail), `MfaDisponibilidadIT` (4) | `docs/estado/ESTADO_ACTUAL.md` §7; informe 2026-11-07 §7 | **POR VERIFICAR:** el repositorio asigna `RF-01` a autenticación y a MFA (informe 2026-11-07 §4). Confirmar cuál es el ID académico del MFA | SQL de `JdbcDesafioRepositorio` sin probar contra PostgreSQL; falta aprobar y aplicar V35; falta entrega a buzón real |
| RF-02 | Usuarios, roles y permisos | Seguridad | D Sí · I Sí · P Sí · V Sí (informe 2026-11-07) | `UsuarioAdminService`, `RolAdminService`, `AdminController`, `Permisos` | `/api/admin/usuarios`, `/api/admin/usuarios/{id}/estado`, `/api/admin/usuarios/{id}/roles`, `/api/admin/roles`, `/api/admin/permisos` | `AdminIT`, `RolesAuditoriaIT`, `PoliticaPrivilegiosIT`, `UsuarioAdminServiceTest`, `RolAdminServiceTest` | Informe 2026-11-07 §4 y §8 | RF-02 (texto no verificado) | Sin edición de datos personales ni borrado de usuarios y roles (informe 2026-11-07 §8) |
| RNF-01 | Control de acceso y aislamiento por organización | Transversal | D Sí · I Sí · P Sí · V Sí (informe) | `@PreAuthorize`, `UsuarioAutenticado`, filtros por `organizacion_id` en todos los módulos | Todos los endpoints bajo `/api` | `AdminIT`, `PoliticaPrivilegiosIT`, `IncidentesIT` (aislamiento), `RiesgosIT` (aislamiento) | Informe 2026-11-07 §4; `docs/pruebas/2026-11-07/evidencias/http_real.txt` | RNF-01 (ID y texto por confirmar) | Riesgos e incidentes: validación de aislamiento con HTTP real pendiente |
| RNF-02 | Sesiones seguras y revocables (hash del token, revocación, inactividad, techo de 8 h) | Seguridad | D Sí · I Sí · P Sí · V Sí (informe), con reserva | `SesionService`, `SesionJwtConverter`, `TokenService` | Autenticación (ver RF-01) | `SesionesIT`, `InactividadRealIT`, `SesionServiceTest` | Informe 2026-11-07 §8 | RNF-02 (ID y texto por confirmar) | **Reserva:** `InactividadRealIT` falló el 2026-11-08 (causa no determinada); inactividad con precisión de media ventana (sin `ultimo_uso`) |
| RNF-04 | Auditoría trazable (append-only y consulta) | Seguridad | D Sí · I Sí · P Sí · V Sí (informe) | `AuditoriaService`, `AuditoriaConsultaService`, trigger `trg_proteger_auditoria` | `GET /api/admin/auditoria` | `RolesAuditoriaIT`, `AuditoriaBootstrapIT`, `AuditoriaServiceTest` | Informe 2026-11-07 §8 | RNF-04 (ID y texto por confirmar) | `TRUNCATE` no cubierto hasta aplicar privilegios mínimos (sin aplicar); intentos con organización inexistente solo al log |
| Protección contra fuerza bruta | Límite de intentos de login (IP+organización, cuenta+IP, cuenta global) | Seguridad | D Sí · I Sí · P Sí · V Sí (`ESTADO_ACTUAL` §4) | `LimitadorLogin` | `POST /api/auth/login` (429 con `Retry-After`) | `FuerzaBrutaIT`, `LimitadorLoginTest` | `docs/estado/ESTADO_ACTUAL.md` §4 | Sin ID confirmado (ID por confirmar) | Limitador en memoria, una sola instancia |
| Registro de incidentes de seguridad | Alta manual de incidentes con código correlativo `INC-%06d` | Incidentes | D Sí · I Sí · P Sí · V No | `incidentes/servicio/IncidenteService`, `incidentes/web/IncidenteController`, `incidentes/entidad/Incidente`, `incidentes/repositorio/IncidenteRepository` | `POST /api/incidentes` | `IncidentesIT` (16 en la clase), `IncidenteServiceTest` (16) | `docs/pruebas/2026-11-08/reportes/com.incidesec.backend.incidentes.IncidentesIT.txt` (16/16); `IncidenteServiceTest` sin fichero guardado | Sección 3 del alcance (REFERENCIA §2); ID por confirmar | Postman `8b` no ejecutada; HTTP real del módulo pendiente |
| Seguimiento del incidente por estados | Máquina de estados (`NUEVO`, `EN_REVISION`, `EN_TRATAMIENTO`, `CERRADO`, `FALSO_POSITIVO`) | Incidentes | D Sí · I Sí · P Sí · V No | `incidentes/servicio/EstadoIncidente`, `IncidenteService.cambiarEstado` | `PATCH /api/incidentes/{id}/estado` | `EstadoIncidenteTest` (3), `IncidentesIT` (cambios de estado) | Guía de incidentes §8.4 | Sección 10 del alcance (REFERENCIA §2); ID por confirmar | Seguimiento permitido sobre incidentes cerrados (decisión pendiente, D25 y `ESTADO` §10) |
| Trazabilidad e historial de acciones | Historial append-only de cada cambio (`acciones_seguimiento`) | Incidentes | D Sí · I Sí · P Sí · V No | `incidentes/entidad/AccionSeguimiento`, `IncidenteService.historial`, `registrarAccion` | `POST /api/incidentes/{id}/acciones`, `GET /api/incidentes/{id}/acciones` | `IncidentesIT.elHistorialDeAccionesNoSePuedeModificarNiEliminar` | Guía de incidentes §6 | Sección 10 del alcance; ID por confirmar | Sin Postman; tipos reservados verificados por integración |
| Asignación de responsable | Asignar un responsable que tenga `INCIDENTES_LEER` por sus propios permisos | Incidentes | D Sí · I Sí · P Sí · V No | `IncidenteService.asignarResponsable` | `PUT /api/incidentes/{id}/responsable` | `IncidentesIT` (asignación válida y casos de error) | Guía de incidentes §8.5 | Sección 9 del alcance (REFERENCIA §2); ID por confirmar | Sin Postman; no hay notificación al responsable |
| RF-07 | Evaluación de riesgo por probabilidad e impacto: valorar, clasificar, justificar, registrar evaluador y fecha, conservar reevaluaciones | Riesgos | D Sí · I Sí · P Sí · V No | `riesgos/servicio/RiesgoService`, `riesgos/repositorio/RiesgoRepositorio`, `riesgos/web/RiesgoController`, `riesgos/web/dto/RiesgoDtos` | `POST /api/riesgos/incidentes/{id}/evaluaciones`, `GET /api/riesgos/incidentes/{id}/evaluacion-vigente`, `GET /api/riesgos/incidentes/{id}/evaluaciones` | `RiesgoServiceTest` (13), `RiesgosIT` (15), ejecutadas 2026-11-08 | `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` (sin reportes guardados) | REFERENCIA §7 (texto resumido, confirmado por el usuario; redacción no verificada en el PDF) | Postman `8d` no ejecutada; HTTP real pendiente; criterio de los umbrales no aprobado |
| RF-08 | Generación de matriz de riesgo 5×5: 25 combinaciones, niveles, consulta, versión del modelo usada | Riesgos | D Sí · I Sí · P Sí · V No | `riesgos/servicio/RiesgoService.matriz`, `modeloVigente`; `riesgos/web/RiesgoController` | `GET /api/riesgos/modelo`, `GET /api/riesgos/matriz`, `GET /api/riesgos/incidentes?nivel=` | `RiesgoServiceTest`, `RiesgosIT` (`modeloYMatrizDevuelven25CeldasConCriteriosYVersion`, `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`) | Igual que RF-07 | REFERENCIA §7 (texto resumido, no verificado en el PDF) | Umbrales no aprobados; no hay alta de modelos; modelo real sin cargar |
| Criterios de nivel del modelo (BAJO, MEDIO, ALTO, CRÍTICO) | Umbrales por celda P×I y criterios descriptivos de probabilidad e impacto | Riesgos (dato de BD) | D Sí (estructura) · I No (sin datos aprobados) · P No (solo fixture de prueba) · V No | `matriz_riesgo_celdas.nivel` (esquema §14) | — | El fixture de tests (`≤4 BAJO, ≤9 MEDIO, ≤16 ALTO, resto CRITICO`) **no es decisión aprobada** | — | REFERENCIA §7 y §9: "requieren fundamentación y validación" | **Decisión pendiente** (ver §3) |
| Evidencias de incidentes | Asociar archivos privados (metadatos y sha256) a un incidente | Incidentes | D Sí (esquema, tabla `evidencias`) · I No · P No · V No | — | — | — | — | Sección 11 del alcance (REFERENCIA §2) | Sin código; revisar SQL definitivo antes de implementar |
| Eliminación lógica y filtros avanzados de incidentes | Borrado lógico y filtros por fecha, responsable o texto | Incidentes | D Sí (columnas `deleted_at`, `motivo_eliminacion`) · I No (solo filtro de estado) · P No · V No | `IncidenteRepository` (filtra `deleted_at`) | — | — | — | Sin ID confirmado | Sin endpoint de borrado ni filtros adicionales |
| Señales de correo (gateway SMTP entrante) | Recibir y normalizar señales de Postfix/Rspamd | Integraciones | D Sí (esquema, tablas `senales`, `senales_correo`) · I No · P No · V No | — | — | — | — | Sección 4 del alcance (REFERENCIA §2) | Sin código; el gateway no existe en el repositorio |
| Alertas de Wazuh | Recibir alertas técnicas de Wazuh | Integraciones | D Sí (esquema, `senales_wazuh`, `fuentes_integracion`) · I No · P No · V No | — | — | — | — | Sección 5 del alcance (REFERENCIA §2) | Sin código |
| Normalización y asociación de señales | Vincular señales con incidentes (`incidente_senal`) | Integraciones | D Sí (esquema) · I No · P No · V No | — | — | — | — | Sección 6 del alcance (REFERENCIA §2) | Sin código |
| Reportes e indicadores | Informes agregados | Reportes | D No · I No · P No · V No | — | — | — | — | Sección 12 del alcance (REFERENCIA §2) | Sin diseño de endpoints |
| Asistencia por IA | Clasificación textual, similitud y resumen (la IA sugiere, no decide) | IA | D Parcial (tablas `modelos_ia`, `resultados_ia` en el esquema) · I No · P No · V No | — | — | — | — | Sección 13 del alcance (REFERENCIA §2) | Servicio Python/FastAPI no existe en el repositorio |
| Frontend y usabilidad | Interfaz funcional y pruebas de usabilidad (Etapa 3) | Frontend | D Parcial · I No (solo plantilla Vite) · P No · V No | `frontend/` (plantilla inicial) | — | — | — | Pruebas de usabilidad de la entrega prioritaria (CLAUDE.md, 12-11-2026) | Sin pantallas de IncideSec |

---

## 2. Entrega prioritaria (Etapa 3, 12-11-2026)

CLAUDE.md exige pruebas unitarias, de integración, de regresión y de usabilidad. Estado a 2026-11-08:

| Tipo | Estado | Evidencia |
|---|---|---|
| Unitarias | Ejecutadas: 149, 0 fallos (2026-11-08) | Cifra comunicada; `RiesgoServiceTest` sin fichero guardado |
| Integración | Dirigidas: `RiesgosIT` 15/15, `IncidentesIT` 16/16. Suite completa: 118 con 1 fallo preexistente, **antes** de correcciones y sin reejecutar | `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` §5 |
| Regresión | Parcial: seguridad 2026-11-07 (dos pasadas), no reejecutada tras los cambios del 2026-11-08 | `docs/pruebas/2026-11-07/` |
| Usabilidad | Pendiente (no hay frontend funcional) | — |

---

## 3. Decisiones pendientes

| Tema | Por qué importa | Qué hace falta |
|---|---|---|
| **Umbrales y criterios del modelo** (fundamentación y validación) | Sin ellos RF-07 y RF-08 no pueden pasar a VALIDADO. La REFERENCIA §7 dice que los umbrales "requieren fundamentación y validación: no están aprobados" | Escala y matriz de referencia con fundamentación metodológica; validación con el responsable del proyecto; redacción de los criterios descriptivos de P e I |
| **Carga del modelo** | No hay alta de modelos en la API ni seed. Sin modelo, RF-07 y RF-08 dan 409 | SQL aprobado con respaldo. Decidir si el modelo es común o por organización (REFERENCIA §9; el esquema permite ambas) |
| **¿Evaluar incidentes `CERRADO` o `FALSO_POSITIVO`?** | Hoy se permite (auditor, hallazgo #12) | Decisión de producto. Si se prohíbe, cambia `RiesgoRepositorio.bloquearIncidente` |
| **Bootstrap** | Los ADMIN creados antes no tienen `INCIDENTES_*` ni `RIESGOS_*` (auditor, hallazgo #4) | Autorización explícita de `iniciar-laboratorio.ps1 -Bootstrap` |
| **Privilegios mínimos y `TRUNCATE`** | `TRUNCATE` sobre historiales y auditoría no está cubierto por triggers (hallazgo #5) | Aprobar `backend/sql/privilegios_minimos_aplicacion.sql` con respaldo verificable |
| **Identificadores RF** | RF-01 aparece para autenticación y para MFA; el texto de RF-01…RF-13 no está verificado | Contrastar con el documento académico y corregir esta matriz |

---

## 4. Mantenimiento

- Esta matriz se actualiza al cerrar cada módulo, junto con `docs/estado/ESTADO_ACTUAL.md`.
- No se cambia un estado a VALIDADO sin ejecución real citada (informe con fecha, fichero o HTTP real) y el criterio académico confirmado.
- No añadir identificadores RF/RNF que no consten en la REFERENCIA o en un informe; usar "ID por confirmar con documento académico".
