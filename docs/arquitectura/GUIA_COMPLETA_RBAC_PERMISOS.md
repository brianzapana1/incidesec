# Guía completa: RBAC, permisos efectivos y habilitación de módulos

Fecha: 2026-11-09 · Commits locales (sin push): `27750e9` (test RBAC), `f65ffb1` (frontend: segregación de permisos y pantalla de riesgos), `d3a5244` (auditoría con detalle y escalada), `b91139b` (frontend: relectura de permisos y 401 con token anterior). Anteriores del mismo bloque: `31cf347`, `7cc94c5`, `7f0796b`.

Estado global de este documento: **DISEÑADO e IMPLEMENTADO**; **PROBADO** de forma automatizada (ver §9); **no VALIDADO** en navegador ni con criterio académico. Ver §11 para lo pendiente.

Relación con otras guías: el modelo de autenticación, sesiones y usuarios está en `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`; la interfaz en `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`. Esta guía explica cómo se decide qué puede hacer cada persona.

---

## 1. Propósito y alcance

Explica el control de acceso por permisos (RBAC) de IncideSec:

- qué permisos existen (catálogo de 22 hoy; 18 en el hito RBAC) y cómo se agrupan en roles;
- cómo un usuario obtiene **permisos efectivos** en cada petición;
- qué protege cada endpoint y qué oculta la interfaz;
- qué reglas impiden que un administrador se eleve o que bloquee la organización;
- cómo se audita el cambio de roles y los intentos de escalada;
- cómo se habilitó el ADMIN de laboratorio para los módulos nuevos (O02).

No cubre: recuperación de contraseña, MFA (apagado), ni el diseño académico de los roles (no existe documento académico de roles en el repositorio; ver §10).

## 2. Correspondencia con requisitos académicos

| Requisito | Relación | Estado |
|---|---|---|
| RF-02 Usuarios, roles y permisos | Núcleo: usuarios, roles, permisos y menú según permisos | D Sí · I Sí · P Sí · V Sí (informe 2026-11-07, con reserva) |
| RNF-04 Auditoría trazable | Cambios de roles con detalle (`agregados`/`retirados`) e intentos de escalada | D Sí · I Sí · P Sí · V Sí (informe) para la auditoría base; el detalle nuevo P Sí, V No |
| RNF-02 Sesiones seguras (aislamiento) | El permiso se relee de BD en cada petición (revocación inmediata) | P Sí · V Sí con reserva (`SesionesIT`) |
| RF-07 / RF-08 (riesgos) | Permisos `RIESGOS_LEER` y `RIESGOS_EVALUAR` protegen la pantalla y la evaluación | D Sí · I Sí · P Sí (automatizado) · V No (modelo no cargado) |
| E09 / RF-10 / RNF-05 (evidencias, fila de la matriz) | Permisos `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR` | I Sí · P Sí · V No. E08 no tiene fila en `MATRIZ_TRAZABILIDAD.md` (POR VERIFICAR) |
| Organización | Permiso `ORGANIZACION_CONFIGURAR` para escribir la configuración (sin identificador de requisito confirmado; POR VERIFICAR) | I Sí · P Sí · V No |

Los identificadores E08, E09, RF-10 y RNF-05 se citan como confirmados por el usuario el 2026-11-09 (ver `docs/academico/MATRIZ_TRAZABILIDAD.md`); su redacción no está contrastada.

## 3. Fundamentos: cuatro conceptos distintos

| Concepto | Dónde vive | Qué significa |
|---|---|---|
| **Permiso en el catálogo** | tabla `permisos` (y `seguridad/Permisos.java`, `CATALOGO`) | Código existente en el sistema (22 entradas hoy; 18 en el hito RBAC). Un permiso del catálogo no está concedido a nadie por el hecho de existir |
| **Permiso asignado a un rol** | tabla `rol_permisos` | El rol contiene ese permiso |
| **Rol asignado a un usuario** | tabla `usuario_roles` | El usuario tiene ese rol vigente |
| **Permiso efectivo** | calculado en cada petición | Unión de permisos de los roles vigentes del usuario, con rol y permisos de la misma organización |

Un permiso de catálogo que ningún rol contiene **no se puede otorgar desde la API** a un usuario (ver §6, techo de delegación). Esto explica el caso de laboratorio de §8.

## 4. Catálogo de permisos (22)

Fuente: `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java`.

| Grupo | Permisos | Protegen |
|---|---|---|
| Usuarios | `USUARIOS_LEER`, `USUARIOS_CREAR`, `USUARIOS_EDITAR` | `GET/POST /api/admin/usuarios`, `PATCH /api/admin/usuarios/{id}/estado` |
| Roles | `ROLES_LEER`, `ROLES_ASIGNAR`, `ROLES_GESTIONAR` | `GET /api/admin/roles*`, `GET /api/admin/permisos`, `PUT /api/admin/usuarios/{id}/roles` (ASIGNAR), `POST/PUT /api/admin/roles*` (GESTIONAR) |
| Auditoría | `AUDITORIA_LEER` | `GET /api/admin/auditoria` |
| Incidentes | `INCIDENTES_LEER`, `INCIDENTES_CREAR`, `INCIDENTES_EDITAR`, `INCIDENTES_CAMBIAR_ESTADO`, `INCIDENTES_ASIGNAR`, `INCIDENTES_SEGUIMIENTO` | `IncidenteController` (ver §7) |
| Riesgos | `RIESGOS_LEER`, `RIESGOS_EVALUAR` | `RiesgoController` (ver §7) |
| Organización | `ORGANIZACION_CONFIGURAR` | `PUT`, `POST` y `DELETE` de `/api/organizacion/*` |
| Evidencias | `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR` | `EvidenciaController` |
| Seguridad | `SEGURIDAD_LEER`, `SEGURIDAD_CONFIGURAR` | `SeguridadController` (`GET` y `PUT /api/seguridad/politica`) |
| Integraciones (C1) | `FUENTES_LEER`, `FUENTES_GESTIONAR` | `FuenteController` (`/api/integraciones/fuentes`; `FUENTES_GESTIONAR` para alta, edición, activación y desactivación) |
| Señales (C5) | `SENALES_LEER`, `SENALES_LEER_CONTENIDO`, `SENALES_REVISAR`, `SENALES_ASOCIAR` | `SenalController` (`/api/senales/**`); asociar y desasociar exigen además `INCIDENTES_LEER` e `INCIDENTES_SEGUIMIENTO` (D-C5-14); sin `SENALES_LEER_CONTENIDO` se ocultan remitente, asunto y contenido |
| Agentes Wazuh (V5 pendiente) | `AGENTES_LEER`, `AGENTES_SOLICITAR`, `AGENTES_APROBAR` | `AgenteController` (`/api/integraciones/agentes-wazuh`); aprobar y revocar exigen reautenticación (D-V5-07); sin la tabla V5 responden 503 (D-V5-08) |

Nota: D57 citaba 16 permisos; D75 los fija en 18 (`docs/estado/DECISIONES_TECNICAS.md`). Después se añadieron `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` (20) y, en C1, `FUENTES_LEER` y `FUENTES_GESTIONAR` (22, `Permisos.CATALOGO`). Las cifras de 18 de otros apartados de esta guía corresponden al hito RBAC.

## 5. Permisos efectivos: cómo se calculan

Archivo clave: `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticador.java` (sustituye al antiguo `SesionJwtConverter`, eliminado con el JWT).

1. La sesión llega en la cookie `__Host-incidesec_sid` (`SesionCookieFilter`). En laboratorio (perfil `test`) también puede llegar en `Authorization: Bearer`. `SesionAutenticador` la resuelve.
2. Se valida la sesión en BD (`sesiones`): mismo token (hash), activa, misma organización y usuario.
3. Se comprueba que el usuario y la organización estén vigentes (`deleted_at` nulo, usuario activo).
4. **En cada petición** se ejecuta `UsuarioRepository.permisosDe(org, usuario)`: una consulta sobre `usuario_roles` → `roles` (vigentes) → `rol_permisos` → `permisos`, con `DISTINCT`.
5. Cada código se convierte en autoridad `PERM_<codigo>` (por ejemplo `PERM_RIESGOS_LEER`).
6. `GET /api/auth/me` (`AuthController.me`) devuelve esas autoridades **sin el prefijo** (`permisos`, ordenadas).

Consecuencia: **no hace falta un nuevo login** para que un cambio de permisos en BD surta efecto en el backend. La revocación es inmediata (pruebas de §9). La interfaz, en cambio, conoce los permisos por `/api/auth/me`, por lo que necesita releer ese perfil (§7.3).

## 6. Reglas de roles, delegación y protección

Archivos: `seguridad/servicio/RolAdminService.java`, `seguridad/servicio/UsuarioAdminService.java`.

| Regla | Dónde | Efecto |
|---|---|---|
| **Rol ADMIN protegido** | `RolAdminService.exigirNoProtegido`; código `ROL_PROTEGIDO` (409) | La API no crea un rol con código `ADMIN` ni modifica el rol ADMIN (nombre o permisos) |
| **Techo de delegación (roles)** | `RolAdminService.exigirTecho` | Crear o modificar un rol exige poseer todos los permisos que se conceden o retiran. Si no, 403 `ELEVACION_NO_PERMITIDA` |
| **Techo de delegación (usuarios)** | `UsuarioAdminService.exigirPuedeAsignar` | Asignar o quitar roles exige poseer los permisos de esos roles y del usuario objetivo |
| **Solo ADMIN asigna ADMIN** | `UsuarioAdminService.exigirPuedeAsignar` | Un no ADMIN no asigna ni quita el rol ADMIN (403) |
| **Sin auto-asignación** | `UsuarioAdminService.exigirPuedeAsignar` | Nadie modifica sus propios roles salvo un ADMIN (ver M1 abajo) |
| **Último administrador** | `UsuarioAdminService.exigirOtroAdminActivo` (`ULTIMO_ADMIN`, 409) | No se puede dejar la organización sin un ADMIN activo |
| **Aislamiento** | repositorios filtrados por `organizacion_id` | Un recurso de otra organización responde 404 |
| **Escalada auditada** | `RolAdminService.exigirTecho`, `UsuarioAdminService` (`prohibido`) | Se registra `ESCALADA_DENEGADA` (motivo `ELEVACION_NO_PERMITIDA`) con `AuditoriaService.registrar` (transacción propia: sobrevive al rollback) |

**Hallazgo M1 (asimetría, pendiente de decisión del usuario):** el ADMIN queda exento del techo al asignar roles a usuarios (`exigirPuedeAsignar` retorna si el actor es ADMIN), pero no al crear o editar roles (`exigirTecho` no tiene esa exención). Como el ADMIN de laboratorio posee los 18 permisos, en la práctica no se nota hoy; sí se notaría con un rol ADMIN que tenga menos permisos. Opciones: aplicar el techo también al ADMIN o documentar la exención. No se ha cambiado.

## 7. Flujos extremo a extremo

### 7.1 Protección por endpoint (backend)

Cada endpoint declara `@PreAuthorize("hasAuthority('PERM_...')")`. `SecurityConfig` deja el resto en `anyRequest().authenticated()`: sin token responde 401; con token sin permiso responde 403.

| Endpoint | Permiso |
|---|---|
| `GET /api/riesgos/modelo`, `GET /api/riesgos/matriz`, `GET /api/riesgos/incidentes/{id}/evaluacion-vigente`, `GET /api/riesgos/incidentes/{id}/evaluaciones` | `RIESGOS_LEER` |
| `GET /api/riesgos/incidentes` (lista por nivel) | `RIESGOS_LEER` **y** `INCIDENTES_LEER` |
| `POST /api/riesgos/incidentes/{id}/evaluaciones` | `RIESGOS_EVALUAR` |
| `GET /api/incidentes`, `GET /api/incidentes/{id}`, `GET /api/incidentes/{id}/acciones` | `INCIDENTES_LEER` |
| `POST /api/incidentes`, `PATCH /api/incidentes/{id}`, `PATCH /api/incidentes/{id}/estado`, `PUT /api/incidentes/{id}/responsable`, `POST /api/incidentes/{id}/acciones` | `INCIDENTES_CREAR`, `INCIDENTES_EDITAR`, `INCIDENTES_CAMBIAR_ESTADO`, `INCIDENTES_ASIGNAR`, `INCIDENTES_SEGUIMIENTO` (respectivamente) |
| `GET /api/incidentes/{id}/evidencias`, `GET .../{id}`, `GET .../{id}/archivo` | `EVIDENCIAS_LEER` |
| `POST /api/incidentes/{id}/evidencias`, `PATCH .../{id}/estado` | `EVIDENCIAS_GESTIONAR` |
| `GET /api/organizacion/configuracion`, `GET /api/organizacion/logo` | **Sin permiso** (cualquier autenticado de la organización; D58) |
| `PUT /api/organizacion/configuracion`, `POST` y `DELETE /api/organizacion/logo` | `ORGANIZACION_CONFIGURAR` |
| `GET /api/admin/usuarios` | `USUARIOS_LEER` |
| `POST /api/admin/usuarios` | `USUARIOS_CREAR` |
| `PATCH /api/admin/usuarios/{id}/estado` | `USUARIOS_EDITAR` |
| `PUT /api/admin/usuarios/{id}/roles` | `ROLES_ASIGNAR` |
| `GET /api/admin/roles`, `GET /api/admin/roles/{id}`, `GET /api/admin/permisos` | `ROLES_LEER` |
| `POST /api/admin/roles`, `PUT /api/admin/roles/{id}`, `PUT /api/admin/roles/{id}/permisos` | `ROLES_GESTIONAR` |
| `GET /api/admin/auditoria` | `AUDITORIA_LEER` |

Nota sobre la lista de incidentes de riesgos: el endpoint exige ambos permisos; por eso la pantalla de riesgos necesita `INCIDENTES_LEER` además de `RIESGOS_LEER`.

**Dato no verificado:** L2 del auditor indica que el límite de tamaño multipart se resuelve antes de `@PreAuthorize`; un usuario sin permiso podría enviar hasta 11 MB antes del 403. Es una inferencia no probada (POR VERIFICAR).

### 7.2 Ocultamiento en la interfaz (frontend)

Archivos: `frontend/src/features/auth/permisos.ts` (constantes `PERM` con los 18 códigos exactos, `CACHE_POR_PERMISO`, `descartarCacheNoAutorizada`, `validarPerfil`), `frontend/src/app/guards.tsx` (`RequireAuth`, `RequirePermission`), `frontend/src/app/routes.tsx`.

- **Menú:** Incidentes (`INCIDENTES_LEER`), Riesgos (`RIESGOS_LEER`), Usuarios (`USUARIOS_LEER`), Roles (`ROLES_LEER`), Auditoría (`AUDITORIA_LEER`). Organización es visible a todos los autenticados; su edición exige `ORGANIZACION_CONFIGURAR`.
- **Rutas:** `RequirePermission` muestra 403 sin cambiar la URL y **sin llamar a la API**.
- **Acciones:** crear incidente (`INCIDENTES_CREAR`), cambiar estado (`INCIDENTES_CAMBIAR_ESTADO`), seguimiento (`INCIDENTES_SEGUIMIENTO`), evidencias (`EVIDENCIAS_LEER` ver; `EVIDENCIAS_GESTIONAR` subir y cambiar estado), riesgos (`RIESGOS_LEER` ver; `RIESGOS_EVALUAR` evaluar), organización (`ORGANIZACION_CONFIGURAR`).
- **Brecha de interfaz:** no existen botones «Editar incidente» ni «Asignar responsable». Los endpoints `PATCH /api/incidentes/{id}` y `PUT /api/incidentes/{id}/responsable` existen en el backend sin pantalla. La página de detalle solo muestra el responsable.

Ocultar en la interfaz **no es control de acceso**: el servidor decide siempre.

### 7.3 Relectura de permisos en el frontend

Archivo: `frontend/src/features/auth/state/AuthProvider.tsx`.

- `validarPerfil`: un `/api/auth/me` incompleto, o con `permisos` que no sean una lista de textos, **no abre sesión y no concede nada**.
- `refrescarPerfil` relee `/api/auth/me` en estos casos: tras mutaciones de administración (`features/admin/hooks/useAdmin.ts`); tras un 403, con límite de 5 s (`shared/api/http.ts`, `registrarAlDenegar`); al volver a la pestaña tras más de 30 s; y cada 120 s con la pestaña visible.
- Si una relectura se pide mientras otra está en curso, se repite al terminar. Un fallo de red o un perfil inválido **conserva** el estado anterior. Una identidad distinta se ignora.
- Lo que el perfil nuevo ya no autoriza se **descarta de la caché por módulo** (`descartarCacheNoAutorizada`: admin/usuarios, roles, permisos, auditoría, incidentes, riesgos, evidencias).
- `shared/api/http.ts`: un 401 de una petición hecha con un token anterior **no cierra** la sesión nueva.

Límite: la relectura es periódica, no instantánea. Entre dos relecturas la interfaz puede mostrar un permiso ya revocado; el servidor lo rechaza igualmente (revocación inmediata en backend, §5).

### 7.4 Pantalla de Roles (permisos asignables)

Archivos: `frontend/src/features/admin/pages/RolesPage.tsx`, `frontend/src/features/admin/components/PermisosPicker.tsx`, `frontend/src/features/admin/permisosEtiquetas.ts`.

- Los permisos se agrupan por módulo en este orden: Usuarios, Roles, Incidentes, Riesgos, Evidencias, Organización, Auditoría.
- Un permiso que el actor no posee aparece deshabilitado con el texto «no puede delegarlo»; si ya está asignado al rol, «asignado; no puede retirarlo».
- Los códigos que ya no están en el catálogo aparecen en la sección «ya no están en el catálogo».
- `RolesPage` explica que el rol ADMIN está protegido.
- Etiquetas amigables en ES y EN (`i18n/locales`).
- Límite (L5 del auditor): `UsersPage` permite desmarcar un rol que el actor no puede otorgar; el servidor responde 403.

### 7.5 Ejemplo de uso: asignar un permiso de riesgos a un rol

1. El ADMIN abre Roles. `PermisosPicker` muestra `RIESGOS_EVALUAR` habilitado solo si el ADMIN lo posee.
2. Envía `PUT /api/admin/roles/{id}/permisos` (si el rol no es ADMIN).
3. `RolAdminService.reemplazarPermisos` valida `exigirNoProtegido` y `exigirTecho`. Si falla, responde 409 o 403 y registra `ESCALADA_DENEGADA` cuando es escalada.
4. Si procede, reemplaza `rol_permisos` y registra `ROL_PERMISOS_ACTUALIZADOS` con `agregados` y `retirados` (§8).
5. Los usuarios con ese rol ven el efecto en la siguiente petición del backend; la interfaz lo ve al releer `/api/auth/me` (§7.3).

## 8. Auditoría con detalle (commit `d3a5244`)

Escritor: `seguridad/servicio/AuditoriaService.java`, método `registrarCambio`; los eventos se guardan en `eventos_auditoria.despues` (JSONB) con esta forma:

```json
{"ref": "<codigo del rol o usuario>", "agregados": ["CODIGO_PERMISO"], "retirados": ["CODIGO_PERMISO"]}
```

| Acción | Cuándo | Detalle |
|---|---|---|
| `ROL_CREADO` | alta de rol | `ref` y permisos iniciales en `agregados` |
| `ROL_RENOMBRADO` | cambio de nombre | `ref` |
| `ROL_PERMISOS_ACTUALIZADOS` | reemplazo de permisos | `agregados` y `retirados` |
| `USUARIO_CREADO` | alta de usuario | `ref` (`alta`) y roles iniciales |
| `ROLES_ASIGNADOS` | asignación de roles | `agregados` y `retirados` (rol) |
| `ESCALADA_DENEGADA` | intento de conceder o retirar permisos no poseídos | motivo `ELEVACION_NO_PERMITIDA`; `AuditoriaService.registrar`, transacción propia |

Antes de `d3a5244` estas acciones solo guardaban contadores. La tabla es append-only (trigger `trg_proteger_auditoria`). Las pruebas que lo cubren están en `RbacModulosNuevosIT` (§9). Los eventos del procedimiento O02 (`PERMISOS_CONCEDIDOS_SQL`, §10) se escriben por SQL, no por la aplicación.

## 9. Pruebas

| Prueba | Qué cubre | Estado |
|---|---|---|
| `seguridad/servicio/RolAdminServiceTest`, `UsuarioAdminServiceTest` | Reglas de roles y techo en unitarias | PROBADO (automatizado) |
| `RbacModulosNuevosIT` (5) | Catálogo de 18; asignación por rol reflejada en `/me` con el mismo token; revocación inmediata al reemplazar permisos del rol y al retirar el rol; techo de delegación para los 5 permisos nuevos (`ELEVACION_NO_PERMITIDA`) y delegación parcial; 403 por defecto y 401 sin token en riesgos, evidencias y organización; ADMIN protegido aunque tenga todo el catálogo; auditoría con detalle y `ESCALADA_DENEGADA` | PROBADO (automatizado, `Incidesec_test`; ver §9.1) |
| `RolesAuditoriaIT`, `PoliticaPrivilegiosIT`, `AdminIT` | Reglas previas de roles y aislamiento | PROBADO; VALIDADO por el informe 2026-11-07 |
| Frontend `features/auth/rbac.test.tsx` (17) | Segregación por permisos, relectura, descarte de caché, 401 con token anterior, perfil inválido | PROBADO (Vitest, `fetch` simulado) |
| Frontend `features/riesgos/riesgos.test.tsx` (14) | Pantalla de riesgos: estados, `MODELO_NO_CONFIGURADO`, matriz | PROBADO (Vitest, `fetch` simulado) |
| Playwright / E2E | No existe en el repositorio | PENDIENTE |
| Navegador manual | `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` (ver §10) | PENDIENTE: nada de lo nuevo está validado a mano |

### 9.1 Cifras (comunicadas, no reejecutadas por el documentador)

- Unitarias backend: 173 tras `7cc94c5`, sin cambios por RBAC (pruebas comunicadas por el agente principal).
- Integración backend: 159 (154 + `RbacModulosNuevosIT` 5), 0 fallos. Ejecutadas con `mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify` porque el servidor de laboratorio bloqueaba `mvn verify`.
- Frontend: 166 pruebas en 10 archivos, todas pasan; `tsc -b`, `lint` y `build` sin errores; bundle ~674 kB (204 kB gzip) con aviso de más de 500 kB.
- Informe oficial de cifras: `docs/pruebas/2026-11-09/INFORME_RBAC_PERMISOS_Y_RIESGOS_UI.md` (lo escribe `pruebas-incidesec`). **POR VERIFICAR** hasta que exista.

## 10. Procedimiento de laboratorio: permisos del ADMIN (O02)

Causa del problema (diagnóstico confirmado): no había defecto de backend. Los 5 permisos nuevos (`RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR`) existían en el catálogo `permisos` de `Incidesec_test` (sembrados por las pruebas de integración), pero no estaban asignados al rol ADMIN de `lab-brian-a.example` y `lab-brian-b.example`. Ese rol se creó en un bootstrap anterior a esos módulos. `BootstrapService` solo concede el catálogo en el momento del bootstrap, y la API no modifica ADMIN (`ROL_PROTEGIDO`). Por eso la pantalla de Roles deshabilitaba esos permisos (techo de delegación) y Organización quedaba en solo lectura.

Estado de las cuatro capas en el laboratorio tras O02:

| Capa | Antes de O02 | Después de O02 |
|---|---|---|
| Permiso en catálogo | 18 | 18 |
| Asignado al rol ADMIN | 13 por organización | 18 por organización |
| Rol asignado al usuario | `admin@` de A y B con ADMIN | sin cambio |
| Permiso efectivo en backend | 13 | 18 en la siguiente petición (se relee de BD) |
| Permiso efectivo en interfaz (`/me`) | 13 | 18 tras releer el perfil (§7.3) o recargar la sesión |

Procedimiento ejecutado el 2026-11-09 (autorización acotada del usuario): `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql`, envuelto en una transacción con aserciones. El resultado completo y los respaldos están en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` (§6.6 y §8).

Evidencia sanitizada:
- Relaciones faltantes previas: 10 (2 roles × 5); roles afectados: 2.
- `rol_permisos` aumentó en 10; `eventos_auditoria` aumentó en 2 (`PERMISOS_CONCEDIDOS_SQL`, actor nulo, motivo `O02 laboratorio`).
- Verificación posterior en solo lectura: el ADMIN de A y el de B tienen 18 permisos; `admin@lab-brian-a.example` y `admin@lab-brian-b.example` tienen 18 permisos efectivos.

**Nota sobre `sinpermisos@lab-brian-a.example`:** no está sin permisos. Tiene el rol ANALISTA con 10 permisos (`INCIDENTES_ASIGNAR`, `INCIDENTES_CAMBIAR_ESTADO`, `INCIDENTES_CREAR`, `INCIDENTES_EDITAR`, `INCIDENTES_LEER`, `INCIDENTES_SEGUIMIENTO`, `ROLES_ASIGNAR`, `ROLES_LEER`, `USUARIOS_CREAR`, `USUARIOS_LEER`). Sirve para probar segregación (sin `RIESGOS_*`, `EVIDENCIAS_*`, `ORGANIZACION_CONFIGURAR`, `AUDITORIA_LEER`, `ROLES_GESTIONAR` ni `USUARIOS_EDITAR`), pero **no** como usuario sin permisos. Para ese caso hace falta un usuario adicional creado por la API administrativa, cuya contraseña escribe la persona. No se ha creado ninguno.

Efecto en otros datos: no se crearon organizaciones, usuarios ni roles; no se tocaron contraseñas ni `incidesec_dev`; no se ejecutó bootstrap ni los scripts R01–R06 de riesgos. O01 queda superado por O02 y no se ejecutó. Otras 32 organizaciones de pruebas automáticas con `ORGANIZACION_CONFIGURAR` no se modificaron (garantizado por las aserciones).

Respaldo previo: `pg_dump -Fc` de `Incidesec_test` en `%LOCALAPPDATA%\IncideSec\respaldos` (fuera de Git), 2 475 196 bytes, 285 entradas en `pg_restore --list`, 34 tablas con datos; SHA-256 registrado en el procedimiento. Restauración de prueba **no realizada**.

**Encabezado del SQL:** el archivo `O02_…PROPUESTO.sql` aún dice «PREPARADO, NO EJECUTADO». Está obsoleto; no se editó porque el documentador no modifica SQL. Pendiente para el agente principal.

**Sesiones abiertas:** los permisos de BD se leen en cada petición, pero la interfaz recupera los permisos con `/api/auth/me`. Puede hacer falta recargar la sesión o esperar la relectura.

## 11. Brechas y pendientes

| Id | Pendiente | Tipo |
|---|---|---|
| M1 | Asimetría del techo: ADMIN exento al asignar roles a usuarios, no al editar roles | Decisión del usuario (aplicar o documentar) |
| L1 | `RolAdminService` no bloquea la organización: posible carrera en el techo | Auditor, pendiente |
| L2 | Límite multipart antes de `@PreAuthorize` (hasta 11 MB sin permiso) | POR VERIFICAR (inferido) |
| L3 | (Superado) Hallazgo de la versión con JWT: `JwtConfig` sin `iss` ni `aud`. `JwtConfig` se eliminó en `71b3363` | Auditor, cerrado por eliminación |
| L5 | `UsersPage` permite desmarcar un rol no otorgable (el servidor responde 403) | Auditor, pendiente |
| L7 | `RESPONSABLE_SIN_ACCESO` revela un dato menor | Auditor, pendiente |
| L8 | `BootstrapService` concede permisos nuevos solo al ejecutar bootstrap; organizaciones fuera de laboratorio necesitan SQL aprobado | Procedimiento |
| UI | Sin pantalla para «Editar incidente» ni «Asignar responsable» | Brecha de interfaz |
| UI | Sin prueba en navegador ni E2E de la relectura | PENDIENTE |
| Caso | Usuario sin ningún permiso para la prueba de 403 | Crear con la API administrativa (con autorización) |
| SQL | Encabezado de O02 obsoleto (no editado) | Agente principal |
| Restauración | Restauración de prueba del respaldo de 2026-11-09 no realizada | POR VERIFICAR |

## 12. Diagramas (PlantUML)

### 12.1 Componentes

```plantuml
@startuml
package "Frontend" {
  [AuthProvider\n(relectura de perfil)] as AP
  [RequirePermission / menú] as RP
  [RolesPage + PermisosPicker] as RPage
  [http.ts (401 / 403)] as HTTP
}
package "Backend" {
  [AuthController /api/auth/me] as ME
  [SesionAutenticador] as CONV
  [PreAuthorize en controladores] as PA
  [RolAdminService / UsuarioAdminService] as ADM
  [AuditoriaService] as AUD
}
database "PostgreSQL" {
  [usuario_roles] as UR
  [rol_permisos] as RPM
  [permisos] as PM
  [eventos_auditoria] as EA
}
AP --> ME
HTTP --> PA
RPage --> ADM
CONV --> UR
UR --> RPM
RPM --> PM
ADM --> AUD
AUD --> EA
PA --> CONV
@enduml
```

### 12.2 Secuencia: login, `/me` y permisos

```plantuml
@startuml
actor Usuario
participant "Frontend" as FE
participant "Backend" as BE
database "BD" as DB
Usuario -> FE: credenciales
FE -> BE: POST /api/auth/login
BE -> DB: crea sesion
BE --> FE: cookie HttpOnly __Host-incidesec_sid (JavaScript no la lee)
FE -> BE: GET /api/auth/me (con la cookie)
BE -> DB: sesion, usuario, permisosDe(org, usuario)
BE --> FE: permisos sin prefijo PERM_
FE -> FE: validarPerfil y mostrar menu segun permisos
@enduml
```

### 12.3 Secuencia: revocación con relectura

```plantuml
@startuml
actor Admin
actor Usuario
participant "Backend" as BE
participant "Frontend de Usuario" as FE
database "BD" as DB
Admin -> BE: PUT /api/admin/roles/{id}/permisos
BE -> DB: reemplaza rol_permisos y registra ROL_PERMISOS_ACTUALIZADOS
Usuario -> BE: GET /api/incidentes (mismo token)
BE -> DB: permisosDe(org, usuario) en esta peticion
BE --> Usuario: 403 (sin PERM_INCIDENTES_LEER)
FE -> BE: refrescarPerfil (403, 30 s, 120 s o tras mutacion)
BE --> FE: GET /api/auth/me sin el permiso revocado
FE -> FE: descartarCacheNoAutorizada
@enduml
```

### 12.4 Secuencia: delegación con techo

```plantuml
@startuml
actor "ADMIN de rol limitado" as Actor
participant "Backend" as BE
database "BD" as DB
Actor -> BE: PUT /api/admin/roles/{id}/permisos (incluye RIESGOS_EVALUAR)
BE -> DB: permisosDe(org, actor)
alt el actor no posee todos los permisos
  BE -> DB: INSERT eventos_auditoria ESCALADA_DENEGADA (transaccion propia)
  BE --> Actor: 403 ELEVACION_NO_PERMITIDA
else el actor posee todos los permisos
  BE -> DB: reemplaza rol_permisos y registra detalle agregados/retirados
  BE --> Actor: 200
end
@enduml
```

## 13. Inventario de archivos

| Archivo | Función |
|---|---|
| `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java` | Catálogo de 22 códigos (2026-11-09) |
| `backend/src/main/java/com/incidesec/backend/seguridad/seguridad/SesionAutenticador.java` | Permisos efectivos en cada petición |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/UsuarioRepository.java`, `RolRepository.java` | Consultas `permisosDe`, `permisosDeRol` |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/RolAdminService.java` | ROL_PROTEGIDO, techo de roles, auditoría de roles y escalada |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/UsuarioAdminService.java` | Techo de asignación, ADMIN, último administrador, auditoría de usuarios |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuditoriaService.java` | `registrar`, `registrarCambio` (detalle JSONB) |
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/BootstrapService.java` | Concede el catálogo solo al ADMIN que crea |
| `backend/src/test/java/com/incidesec/backend/seguridad/RbacModulosNuevosIT.java` | Pruebas de integración RBAC |
| `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` | Concesión de permisos al ADMIN de laboratorio (ejecutado 2026-11-09; encabezado obsoleto) |
| `frontend/src/features/auth/permisos.ts` | Constantes `PERM`, caché por permiso, validación de perfil |
| `frontend/src/features/auth/state/AuthProvider.tsx` | Relectura de `/api/auth/me` |
| `frontend/src/shared/api/http.ts` | 401 y 403 con token anterior y `registrarAlDenegar` |
| `frontend/src/app/guards.tsx`, `frontend/src/app/routes.tsx` | `RequirePermission` y rutas |
| `frontend/src/features/admin/pages/RolesPage.tsx`, `components/PermisosPicker.tsx` | Permisos asignables y etiquetas |
| `frontend/src/features/auth/rbac.test.tsx`, `frontend/src/features/riesgos/riesgos.test.tsx` | Pruebas frontend del hito |

## 14. Operación

- Arranque: `.\scripts\iniciar.cmd lab` (sin `-Bootstrap`). **El servidor de laboratorio en ejecución usa el código anterior a `d3a5244`**: debe reiniciarse para tener la auditoría con detalle.
- Base de pruebas: `Incidesec_test` únicamente. Nunca `incidesec_dev`.
- Cambios de permisos por la API: sin reinicio ni nuevo login para el backend.
- No usar `-Bootstrap` para conceder permisos a organizaciones existentes (L8).

## 15. Checklist de cierre

- [x] Catálogo de 18 verificado en `Permisos.java` (lectura)
- [x] Protección por endpoint verificada con `@PreAuthorize` (lectura)
- [x] Relectura de permisos en frontend verificada en `AuthProvider.tsx` (lectura)
- [x] Pruebas automatizadas citadas (cifras comunicadas, §9.1)
- [ ] Informe oficial `docs/pruebas/2026-11-09/INFORME_RBAC_PERMISOS_Y_RIESGOS_UI.md` (POR VERIFICAR)
- [ ] Validación manual en navegador (PENDIENTE)
- [ ] Decisión M1 (PENDIENTE)
- [ ] Reinicio del servidor de laboratorio (PENDIENTE)
