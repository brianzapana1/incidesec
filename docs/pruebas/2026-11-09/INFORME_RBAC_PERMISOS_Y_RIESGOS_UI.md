# Informe de pruebas: RBAC, permisos efectivos y pantalla de riesgos (UI)

Fecha de ejecucion: 2026-11-09. Responsable: ingeniero de pruebas (agente `pruebas-incidesec`).
Todas las cifras de este informe provienen de la ejecucion real descrita abajo; no se copiaron valores de referencia.

## 1. Alcance

Hito evaluado (HEAD `b91139b`, rama `main`):

- Backend: catalogo de permisos (18), asignacion por rol, revocacion inmediata, techo de delegacion, denegacion por defecto (403/401), proteccion del rol ADMIN, auditoria del detalle de cambios y de intentos de escalada.
- Frontend: navegacion y acciones segun permisos efectivos, relectura de permisos, manejo de 403/401, cache, y pantalla/panel de riesgos.

Esta ejecucion no modifico codigo, pruebas, SQL ni configuracion. No se ejecuto bootstrap, migraciones ni scripts de `backend/sql/`. No se detuvo el servidor de laboratorio del usuario.

## 2. Entorno

| Elemento | Valor |
|---|---|
| SO | Windows 11 Pro 10.0.26200 |
| Java / Maven | Java 21.0.9 LTS / Maven 3.9.14 |
| Node / pnpm | v24.18.0 / 11.3.0 |
| Commit | `b91139b` (`git status`: solo `.postman/` y `postman/` sin seguimiento; ningun archivo versionado modificado antes ni despues) |
| BD de integracion | `INCIDESEC_TEST_DB_URL=jdbc:postgresql://localhost:5432/Incidesec_test`, usuario `postgres`, contrasena definida en el entorno (no se imprime). Destino verificado ANTES de ejecutar. No se uso `incidesec_dev`. |
| Guardas | `GuardiaBdPruebasTest` (5 pruebas unitarias) paso; las IT heredan `IntegracionBase` y abortan si la base efectiva no es `Incidesec_test`. |

Nota: las IT escriben datos de prueba propios (organizaciones y usuarios generados por cada prueba) en `Incidesec_test`, que es la base de pruebas autorizada. No se hizo limpieza ni se eliminaron datos.

## 3. Comandos ejecutados y resultado real

| # | Directorio | Comando | Resultado |
|---|---|---|---|
| 1 | `backend/` | `mvn -B -ntp test` | BUILD SUCCESS. Tests run: 173, Failures: 0, Errors: 0, Skipped: 0 (5.775 s) |
| 2 | `backend/` | `mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify` | exit 0, BUILD SUCCESS. Tests run: 159, Failures: 0, Errors: 0, Skipped: 0 |
| 3 | `frontend/` | `pnpm exec tsc -b` | exit 0, sin salida de error |
| 4 | `frontend/` | `pnpm lint` (`eslint .`) | exit 0, sin advertencias ni errores |
| 5 | `frontend/` | `pnpm exec vitest run --reporter=json --outputFile=<scratchpad>/vt.json` | exit 0. 10 archivos, 41 suites, 166 pruebas: 166 pasadas, 0 falladas, 0 omitidas |
| 6 | `frontend/` | `pnpm build` | exit 0, "built in 551ms", 2304 modulos |

El comando 2 evita `verify`/`package` para no regenerar el jar de `target` mientras puede haber un servidor de laboratorio en ejecucion. Por eso no se ejecuto la fase `package` en esta corrida.

### Suites (conteos reales)

| Suite | Pruebas | Fallos/Errores/Omitidas |
|---|---|---|
| Backend unitarias (`*Test`, 27 clases) | 173 | 0/0/0 |
| Backend integracion (`*IT`, 15 clases, `Incidesec_test`) | 159 | 0/0/0 |
| Frontend Vitest (10 archivos) | 166 | 0/0/0 |
| Total | 498 | 0 |

### Backend unitarias por clase (surefire)

EvidenciaAlmacenTest 4; EvidenciaValidadorTest 4; GuardiaBdPruebasTest 5; EstadoIncidenteTest 3; IncidenteServiceTest 16; LogoAlmacenTest 2; LogoSanitizadorTest 7; LogoValidadorTest 5; RiesgoServiceTest 13; JwtConfigTest 6; SecurityConfigTest 5; MfaServiceTest 22; SmtpMfaMailerTest 2; PermisosCatalogoTest 1; SesionJwtConverterTest 7; AuditoriaServiceTest 2; AuthServiceTest 13; BootstrapRunnerTest 3; EmisorSesionTest 1; LimitadorLoginTest 9; PerfilTestGuardTest 2; PoliticaPasswordTest 4; RolAdminServiceTest 8; SesionServiceTest 6; UsuarioAdminServiceTest 18; FugasDeSecretosTest 3; LoginRequestValidationTest 2. Suma: 173.

### Backend integracion por clase (failsafe)

BackendApplicationIT 1; EvidenciasIT 14; IncidentesIT 16; OrganizacionIT 15; RiesgosIT 19; AdminIT 16; AuditoriaBootstrapIT 9; AuthIT 22; FuerzaBrutaIT 6; InactividadRealIT 1; MfaDisponibilidadIT 4; PoliticaPrivilegiosIT 13; RbacModulosNuevosIT 5; RolesAuditoriaIT 12; SesionesIT 6. Suma: 159.

### Frontend por archivo (vitest JSON)

| Archivo | Pruebas | Pasadas |
|---|---|---|
| `src/features/auth/rbac.test.tsx` (nuevo) | 17 | 17 |
| `src/features/riesgos/riesgos.test.tsx` (nuevo) | 14 | 14 |
| `src/features/admin/admin.test.tsx` | 28 | 28 |
| `src/features/organizacion/organizacion.test.tsx` | 28 | 28 |
| `src/features/auth/auth.test.tsx` | 27 | 27 |
| `src/features/evidencias/evidencias.test.tsx` | 17 | 17 |
| `src/features/incidents/incidents.test.tsx` | 16 | 16 |
| `src/shared/prefs.test.tsx` | 11 | 11 |
| `src/shared/lib/errores.test.ts` | 5 | 5 |
| `src/shared/ui/BackButton.test.tsx` | 3 | 3 |
| Total | 166 | 166 |

## 4. Cobertura por prueba

Ubicacion de las IT: `backend/src/test/java/com/incidesec/backend/seguridad/`. Todas pasaron.

### 4.1 RbacModulosNuevosIT (5 pruebas, lectura directa del codigo)

| Prueba | Requisito evaluado | Que verifica (segun el codigo) |
|---|---|---|
| `elCatalogoOfreceLosPermisosNuevosAQuienPuedeLeerRoles` | Catalogo de permisos | `GET /api/admin/permisos` con ROLES_LEER devuelve los 5 permisos nuevos (RIESGOS_LEER, RIESGOS_EVALUAR, EVIDENCIAS_LEER, EVIDENCIAS_GESTIONAR, ORGANIZACION_CONFIGURAR) y la cantidad devuelta es igual a `Permisos.CATALOGO.size()`. `Permisos.java` declara 18 entradas en el catalogo (conteo por `grep` de `entry(`: 18). |
| `nuevoPermisoSeAsignaPorRolSeReflejaEnMeYSeRevocaDeInmediatoSinNuevoLogin` | Asignacion por rol, revocacion inmediata, auditoria con detalle | Usuario sin roles: `/me` sin permisos y `PUT /api/organizacion/configuracion` da 403. Gestor crea rol con ORGANIZACION_CONFIGURAR y EVIDENCIAS_LEER y lo asigna. Con el MISMO token: `/me` muestra ambos permisos, el PUT da 200 y `/api/riesgos/modelo` da 403. Se reemplazan los permisos del rol: `/me` queda solo con EVIDENCIAS_LEER y el PUT da 403. Se retira el rol: `/me` vacio. Auditoria en `eventos_auditoria`: `ROL_CREADO` con `ref` y `agregados`; `ROL_PERMISOS_ACTUALIZADOS` con `retirados`=[ORGANIZACION_CONFIGURAR] y `agregados` vacio; dos eventos `ROLES_ASIGNADOS` (agregado y retirado). |
| `nadieConcedeLosPermisosNuevosQueNoPosee` | Techo de delegacion RIESGOS/EVIDENCIAS/ORGANIZACION | Gestor sin los 5 permisos nuevos: cada intento de crear un rol con uno de ellos da 403 `ELEVACION_NO_PERMITIDA`. Se verifica en BD que hay al menos 5 eventos `ESCALADA_DENEGADA` del actor. Con solo EVIDENCIAS_LEER puede delegar ese (201) y no EVIDENCIAS_GESTIONAR (403). |
| `sinPermisoLosEndpointsDeLosModulosNuevosDan403YSinTokenDan401` | Denegacion por defecto | Sin permisos: 403 en `GET /api/riesgos/modelo`, `GET /api/riesgos/matriz`, `POST /api/riesgos/incidentes/{id}/evaluaciones`, `GET` y subida multipart de `/api/incidentes/{id}/evidencias`, `PUT /api/organizacion/configuracion`. `GET /api/organizacion/configuracion` da 200 (lectura abierta a autenticados, diseno vigente). Sin token: 401 en riesgos, evidencias y organizacion. |
| `elRolAdminSigueProtegidoAunqueQuienLoIntenteTengaTodoElCatalogo` | ADMIN protegido | Usuario con ADMIN y todo el catalogo intenta reemplazar permisos del rol ADMIN: 409 `ROL_PROTEGIDO` y los permisos no cambian. |

### 4.2 Regresion backend: AdminIT, RolesAuditoriaIT, PoliticaPrivilegiosIT

Descripcion derivada de los nombres de los metodos (no se releyo el cuerpo de cada uno para este informe). Todas pasaron.

AdminIT (16): endpointsAdminExigenAutenticacion; permisoFaltanteDa403YPermisoPresenteDa200; usuarioSinRolesNoTienePermisosAdministrativos; dosUsuariosDeLaMismaOrganizacionConPermisosDistintos; listadoDeUsuariosSoloMuestraLaPropiaOrganizacion; crearUsuarioFuncionaYElNuevoPuedeIniciarSesion; crearUsuarioValidaEntradas; elMismoCorreoPuedeExistirEnOtraOrganizacion; nadiePuedeTocarUsuariosNiRolesDeOtraOrganizacion; desactivarUsuarioRevocaSusSesionesYBloqueaNuevosLogins; nadiePuedeDesactivarSuPropiaCuenta; cambiarRolesSurteEfectoInmediatoEnLosPermisos; listarRolesIncluyeSusPermisos; unaOrganizacionDeshabilitadaPierdeLaAdministracion; identificadorNoUuidEnLaRutaDa400; operacionesAdministrativasQuedanAuditadas.

RolesAuditoriaIT (12): adminCreaConsultaYEditaUnRolDeSuOrganizacion; validaCodigoFormatoDuplicadoReservadoYPermisoDesconocido; elRolAdminEsInmutableParaLaApi; unOperadorNoPuedeDarAUnRolPermisosQueNoPosee; sinPermisoRolesGestionarNadiePuedeCrearNiEditar; nadiePuedeVerNiEditarRolesDeOtraOrganizacion; cambiarLosPermisosDeUnRolSurteEfectoInmediatoEnSusUsuarios; elCatalogoDePermisosEsDeSoloLecturaPorLaApi; auditoriaExigeElPermisoAuditoriaLeer; auditoriaSoloMuestraEventosDeLaPropiaOrganizacionConPaginacionYFiltros; auditoriaRechazaFiltrosInvalidosEInyeccion; auditoriaAceptaRangoDeFechasValido.

PoliticaPrivilegiosIT (13): gestorConPermisosParcialesNoPuedeAsignarseElRolAdmin; gestorNoPuedeHacerAdminAOtroUsuario; gestorNoPuedeCrearUnUsuarioConRolAdmin; gestorNoPuedeModificarSusPropiosRoles; gestorNoPuedeConcederPermisosQueNoPosee; gestorNoPuedeAlterarNiDesactivarAUnAdministrador; gestorNoPuedeReactivarNiDesactivarACuentasConMasPermisosQueEl; soloUnAdministradorActivoPuedeAsignarElRolAdmin; unAdminDeOtraOrganizacionNoPuedeUsarNuestroRolAdmin; elUnicoAdministradorNoPuedeQuitarseElRolAdmin; conDosAdminsUnoPuedeDesactivarAlOtroPeroElQuedaNoPuedeDegradarse; degradarAUnAdminPierdeLosPermisosDeInmediatoSinNuevoLogin; dosAdminsQueSeDesactivanALaVezNuncaDejanLaOrganizacionSinAdmin.

### 4.3 Frontend: rbac.test.tsx (17 pruebas, todas pasaron)

Navegacion segun permisos efectivos:
1. muestra solo los modulos autorizados (y Organizacion para todos).
2. sin RIESGOS_LEER no hay enlace de Riesgos y la URL manual da 403 sin llamar a la API de riesgos.
3. la URL manual `/usuarios` sin permiso da 403 y no consulta datos.
4. la URL manual `/roles` sin permiso da 403 y no consulta datos.
5. la URL manual `/auditoria` sin permiso da 403 y no consulta datos.

Acciones segun permisos:
6. solo lectura: ni crear incidente, ni cambiar estado, ni seguimiento, ni evidencias, ni evaluar.
7. con gestion: aparecen las acciones de escritura.
8. Organizacion: solo lectura sin ORGANIZACION_CONFIGURAR y editable con el.

Permisos efectivos durante la sesion:
9. un perfil incompleto o un fallo de `/api/auth/me` NO abren sesion ni conceden permisos.
10. permisos que no son una lista de textos se rechazan (perfil invalido).
11. tras cambiar los permisos de un rol se releen los permisos: el menu se actualiza sin recargar.
12. un 403 del servidor relee los permisos y retira lo que ya no esta autorizado.
13. si la relectura falla se conservan los permisos actuales.
14. una relectura con OTRA identidad se ignora (no se mezclan sesiones).
15. al cerrar sesion no queda navegacion ni datos protegidos.

Cache y token:
16. descarta de la cache solo lo que el perfil vigente ya no autoriza.
17. un 401 de una peticion hecha con un token anterior NO cierra la sesion nueva.

### 4.4 Frontend: riesgos.test.tsx (14 pruebas, todas pasaron)

Pantalla de riesgos:
1. sin RIESGOS_LEER no hay enlace, la ruta da 403 y no se llama a la API.
2. con lectura muestra modelo, matriz 5x5 con nivel en texto y nota oficial.
3. MODELO_NO_CONFIGURADO muestra estado vacio claro en espanol e ingles, sin error generico.
4. filtra por nivel y pagina con el estado en la URL.
5. un error de la lista se explica y ofrece reintentar.

Riesgo en el detalle del incidente (evaluacion e historial):
6. sin RIESGOS_LEER no hay panel ni llamadas a riesgos.
7. solo lectura: evaluacion vigente e historial, sin formulario.
8. sin evaluacion (404 NO_EVALUADO) muestra "Sin evaluación todavía", no un error.
9. con RIESGOS_EVALUAR valida, envia solo `{probabilidad, impacto, justificacion}` y refresca sin recargar.
10. traduce el error 409 MODELO_NO_CONFIGURADO al evaluar.
11. traduce el error 404 NO_ENCONTRADO al evaluar.
12. traduce el error 403 ACCESO_DENEGADO al evaluar.
13. traduce el error 400 VALIDACION_FALLIDA al evaluar.
14. cambia de idioma sin recargar y conserva los datos.

## 5. Evidencia disponible

- Backend unitarias: `backend/target/surefire-reports/*.txt|xml` (regenerados por esta corrida; `target/` no se versiona).
- Backend integracion: `backend/target/failsafe-reports/TEST-*.xml` (idem).
- Frontend: reporte JSON de Vitest en el scratchpad de la sesion (`...\scratchpad\vt.json`), de donde salen los conteos por archivo; no se versiono. Salida de `pnpm build` en `frontend/dist/` (no versionado).
- Registro de la ejecucion de integracion en el scratchpad de la sesion (`...\scratchpad\it.log`), no versionado.
- No se tomaron capturas de pantalla ni se midio cobertura de codigo (JaCoCo/c8 no se ejecutaron): este informe NO declara porcentaje de cobertura.

## 6. Observaciones de la ejecucion (no son fallos)

- `pnpm build`: aviso de Vite/rolldown de que un chunk supera 500 kB tras minificar (`index-oeOuOjPp.js` 673.89 kB, gzip 204.10 kB). Aviso de rendimiento, sin impacto funcional; no se trato.
- Vitest/jsdom imprime "Not implemented: navigation to another Document" durante las pruebas. Es ruido de jsdom; las pruebas pasan.
- La ejecucion de integracion usa `failsafe:integration-test` directo; no ejercita el empaquetado del jar.
- Hay un solo hallazgo funcional abierto ya conocido (M1, ver seccion 7).

## 7. LO QUE NO SE PROBO

- Navegador real: no hubo ejecucion en Chrome/Firefox/Edge; las pruebas del frontend corren en jsdom.
- E2E / Playwright: no esta disponible en el proyecto; no hay pruebas extremo a extremo UI + backend.
- Responsive en pixeles: no se verifico ningun ancho de pantalla ni diseno adaptable real.
- Login real con `lab-brian-a` / `lab-brian-b` tras el procedimiento O02: no se ejecuto; las IT crean sus propios usuarios.
- Concurrencia: no hay pruebas de peticiones simultaneas (por ejemplo cambios de rol en paralelo con peticiones en curso). Existe una IT de dos administradores desactivandose a la vez, pero no se analizo aqui su alcance como prueba de concurrencia real.
- Relectura periodica de permisos cada 120 s y por `visibilitychange`: no probadas (se probo la relectura tras cambio de permisos, tras 403 y su fallo).
- M1: asimetria del techo de delegacion para ADMIN, pendiente de decision. No se pudo declarar correcta ni incorrecta; no hay prueba que la cubra.
- Throttle de 5 s del 403 en la relectura: no probado.
- Carga (subida) sin permiso en multipart desde la UI: no probada en frontend. En backend solo se probo el 403 del endpoint multipart sin permiso (`sinPermisoLosEndpointsDeLosModulosNuevos...`).
- Rendimiento, carga, accesibilidad automatizada y seguridad dinamica (pentest): fuera de alcance de esta corrida.
- Cobertura de codigo: no medida.
- Usabilidad con personas usuarias (parte de la Etapa 3): no cubierta por este informe.

## 8. Errores y limitaciones

- Ninguna prueba fallo ni fue omitida en las seis ejecuciones. No hubo reintentos.
- Los resultados corresponden al estado del arbol de trabajo en `b91139b` sin modificaciones versionadas; los resultados no se extienden a commits posteriores.
- Las IT dependen de PostgreSQL local con `Incidesec_test` y de las variables `INCIDESEC_TEST_DB_*`; sin ellas no se reproducen.
- Los conteos de AdminIT, RolesAuditoriaIT y PoliticaPrivilegiosIT aparecen con sus nombres de metodo; la descripcion funcional de esas tres clases se infiere de los nombres.

## 9. Reproduccion

```powershell
# backend/
mvn -B -ntp test
mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify   # exige INCIDESEC_TEST_DB_URL (Incidesec_test), _USER, _PASSWORD
# frontend/
pnpm exec tsc -b; pnpm lint; pnpm test; pnpm build
```
