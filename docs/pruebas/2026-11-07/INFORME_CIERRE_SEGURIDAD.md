# Informe de cierre de seguridad — módulo de autenticación y autorización

Complementa a `INFORME_MODULO_SEGURIDAD.md` (que queda como referencia de la primera iteración; su pendiente 4, "escalada por asignación de roles", **ya está corregido**). Fecha: 2026-11-07.

## 1. Vulnerabilidades encontradas y corregidas

| # | Hallazgo | Gravedad | Corrección | Prueba |
|---|---|---|---|---|
| V1 | Quien tuviera `ROLES_ASIGNAR` podía asignarse (o asignar a otro) el rol ADMIN | **Alta** | Solo un ADMIN activo de la misma organización puede asignar/quitar ADMIN o modificar a un administrador (`UsuarioAdminService.exigirPuedeAsignar`) | `PoliticaPrivilegiosIT` (6 casos), `UsuarioAdminServiceTest` |
| V2 | Un no-admin podía conceder permisos que él mismo no tiene, o cambiar sus propios roles | **Alta** | Un no-admin no modifica sus roles y solo concede/retira roles cuyos permisos sean subconjunto de los suyos | idem |
| V3 | Era posible dejar la organización sin administrador activo (desactivar/degradar al último; carrera entre dos admins) | **Alta** | Rechazo `409 ULTIMO_ADMIN` + bloqueo pesimista de la fila de la organización en las operaciones que cambian admins | `PoliticaPrivilegiosIT` (incl. 3 rondas concurrentes), `UsuarioAdminServiceTest` |
| V4 | Un no-admin con `USUARIOS_EDITAR` podía desactivar a un administrador | Media | Solo un admin puede cambiar el estado de un admin | `PoliticaPrivilegiosIT`, unitaria |
| V5 | El limitador de login se podía superar con peticiones concurrentes (se comprobaba antes de BCrypt y se contaba después) | Media | `LimitadorLogin.reservar()` atómico antes de BCrypt; el login correcto libera el cupo | `AuthIT.loginsConcurrentes…` (40 peticiones → exactamente 5 comprobadas, 35 con 429), `LimitadorLoginTest` |
| V6 | El bootstrap devolvía el rol ADMIN a un administrador degradado en cada arranque con la variable encendida | Baja | Solo asigna ADMIN si el usuario se crea o si la organización no tiene ningún admin activo | `AuditoriaBootstrapIT` (2 casos) |
| V7 | Posible fuga de contraseña/secreto por `toString()` o por el log de excepciones | Baja | `toString` enmascarado en `LoginRequest`, `CrearUsuarioRequest`, `LoginResponse`, `Jwt`, `Bootstrap`; el log de errores no vuelca mensaje ni traza | `FugasDeSecretosTest` |
| V8 | Un bootstrap podía ejecutarse contra cualquier base | Media | `BootstrapRunner` comprueba `current_database()` y solo corre si es exactamente `Incidesec_test` (propiedad `incidesec.bootstrap.bd-permitida`) | `BootstrapRunnerTest` |

Sin cambio (ya correcto, verificado por el auditor y por pruebas): aislamiento por organización (404 entre organizaciones), roles de otra organización (404), revocación de sesión y permisos revalidados en cada petición, JWT HS256 sin `alg=none`, errores uniformes, consultas parametrizadas.

**Comprobación de que las pruebas detectan el fallo:** al desactivar temporalmente `exigirPuedeAsignar`, 6 de las 12 pruebas de `PoliticaPrivilegiosIT` fallaron; se revirtió.

## 2. Auditoría con el subagente `auditor-incidesec` (solo lectura)

Resultado: **0 críticos, 0 altos** confirmados en el código final. Lo corregido está arriba (V5, V6, V7). **No corregido** (decisión consciente, ver §5): bloqueo de cuenta por terceros, bloqueo por IP tras proxy, crecimiento de auditoría por fallos sin autenticar, enumeración de organizaciones por temporización, evicción del limitador, entropía del secreto JWT, perfil `test` con controles débiles si se activara en otro entorno, auditoría de login no bloqueante, logout no atómico, CORS sin validación de comodín.

## 3. Resultados reales de las pruebas (dos pasadas completas)

| Suite | Comando | Pasada 1 | Pasada 2 (regresión) |
|---|---|---|---|
| Unitarias | `mvn clean test` / `mvn test` | **59 ejecutadas, 0 fallos, 0 errores, 0 omitidas** | **59 / 0 / 0 / 0** |
| Integración (`Incidesec_test`) | `mvn verify -Pintegracion` | **58 ejecutadas, 0 fallos, 0 errores, 0 omitidas** | **58 / 0 / 0 / 0** |

Integración: `BackendApplicationIT` 1, `AdminIT` 16, `AuditoriaBootstrapIT` 9, `AuthIT` 20, `PoliticaPrivilegiosIT` 12. Reportes auténticos de Surefire y Failsafe: `reportes/` (16 archivos `.txt`).

Prueba del script de laboratorio (`backend/scripts/iniciar-laboratorio.ps1 -Bootstrap`, puerto 18090, `Incidesec_test`): verificación JDBC OK, bootstrap de dos organizaciones y usuario sin permisos creados, servidor arrancado con bootstrap apagado y 9 comprobaciones HTTP correctas: login A/B/sin permisos 200; listar usuarios A y B 200; sin permisos 403; A sobre usuario de B 404; logout 204; perfil tras logout 401. El script aborta si la URL no es exactamente `Incidesec_test`.

PostgreSQL: `incidesec_dev` con 0 filas en `organizaciones`, `usuarios`, `sesiones` y `eventos_auditoria`; esquema de ambas bases sin cambios (34 tablas, 394 columnas, 80 FK). No se ejecutó DDL ni migración.

## 4. Estado

| Capacidad | Estado |
|---|---|
| Política de privilegios (V1–V4), último admin, bootstrap con guardia de base | IMPLEMENTADO y VALIDADO (pruebas unitarias e integración en `Incidesec_test`) |
| Limitador atómico de login | IMPLEMENTADO y VALIDADO (en memoria, una instancia) |
| Servidor + script de laboratorio | IMPLEMENTADO y VALIDADO por HTTP real (PowerShell) |
| Colección Postman | IMPLEMENTADA, **PENDIENTE de ejecución en Postman** (los mismos escenarios se comprobaron por HTTP desde PowerShell, no con la colección). `npx newman` fue bloqueado por el clasificador de permisos y no se rodeó |
| MFA, frontend, IA, Wazuh | NO implementados (fuera de alcance) |

## 5. Limitaciones pendientes

| Limitación | Gravedad | Nota |
|---|---|---|
| Bloqueo de cuenta por terceros: 5 fallos con el correo ajeno bloquean a la víctima 15 min | Media | Compromiso de diseño contra fuerza bruta distribuida. Mitigación futura: clave cuenta+IP o retardo progresivo |
| Límite por IP con reverse proxy: todas las peticiones comparten la IP del proxy | Media (solo si hay proxy) | `X-Forwarded-For` se ignora a propósito. Configurar `server.forward-headers-strategy` con proxy de confianza antes de desplegar tras uno |
| `eventos_auditoria` crece con cada fallo de login sin autenticar y no puede purgarse (trigger append-only) | Media | Agregar fallos por ventana en el futuro |
| El usuario de BD de la aplicación podría hacer `TRUNCATE` de `eventos_auditoria` (el trigger no lo cubre) | Media | Usar un rol de BD sin `TRUNCATE`/`ALTER` para la aplicación |
| Limitador en memoria (se pierde al reiniciar; no compartido entre instancias; con >10 000 claves descarta la ventana más antigua) | Media | Migrar a BD/Redis si hay varias instancias |
| Sin expiración por inactividad ni purga de sesiones vencidas | Baja | Requiere columna `ultimo_uso` (cambio de esquema: necesita aprobación) |
| Dos contadores por cuenta (por dominio y por UUID de organización) | Baja | |
| Temporización distingue organizaciones existentes (escribe auditoría) | Baja | |
| Auditoría de login no bloqueante (si falla solo se registra en el log); logout no atómico | Baja | |
| Perfil `test` baja BCrypt a 4 y el límite por IP a 1000; no debe usarse fuera de laboratorio | Baja | Documentado en la guía |
| Entropía del `INCIDESEC_JWT_SECRET` no verificable por código (solo se rechazan claves cortas/repetidas) | Baja | Generar con el comando de la guía |
| No hay endpoints para crear/editar roles ni consultar auditoría (`AUDITORIA_LEER`) | Baja | |
| MFA por correo | Pendiente | Requiere la tabla `desafios_verificacion` (SQL en el informe anterior, §6); necesita aprobación |

## 6. Archivos modificados o nuevos en esta iteración

Modificados: `UsuarioAdminService`, `AuthService`, `LimitadorLogin`, `BootstrapService`, `BootstrapRunner`, `OrganizacionRepository`, `UsuarioRepository`, `Dtos`, `SeguridadProperties`, `GlobalExceptionHandler`; pruebas `UsuarioAdminServiceTest`, `AuthServiceTest`, `LimitadorLoginTest`, `AuthIT`, `AuditoriaBootstrapIT`, `IntegracionBase`; `backend/postman/README.md`.
Nuevos: `PoliticaPrivilegiosIT`, `FugasDeSecretosTest`, `BootstrapRunnerTest`, `backend/scripts/iniciar-laboratorio.ps1`, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`, este informe; reportes actualizados en `reportes/`.
Sin commit (solo se autorizó el commit inicial `fb45bb3`).
