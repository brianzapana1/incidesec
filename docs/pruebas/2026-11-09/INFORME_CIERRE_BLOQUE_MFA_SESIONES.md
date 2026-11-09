# Informe de cierre técnico: bloque MFA, sesiones por cookie, M2–M4 y O03

**Fecha:** 2026-11-09. **Repositorio:** `main`, commits locales **sin push**.
**Redactado por:** documentador-incidesec a partir del resumen del agente principal y de las comprobaciones de Claude. **El documentador no reejecutó ninguna prueba** ni tocó PostgreSQL.

Este informe distingue cuatro niveles, como exige `CLAUDE.md`:

- **DISEÑADO**: decidido en documentos o en el plan.
- **IMPLEMENTADO**: existe código (clase y endpoint citados).
- **PROBADO AUTOMATIZADO**: hay una ejecución real citada (`mvn`, Vitest o arranque del JAR).
- **VALIDADO MANUALMENTE**: hay prueba en navegador o con usuarios y criterio académico confirmado.

Ningún elemento de este bloque está en **VALIDADO MANUALMENTE**.

---

## 1. Commits del bloque (locales, sin push)

| Commit | Finalidad |
|---|---|
| `5be3095` | M2 (carrera login/cambio), M3 (límites de política), M4 (`exigir-cambio-password`) y O03 ejecutado |
| `1bfb89b` | Frontend de M3 y M4 |
| `12db6ee` | Segundo factor TOTP, correo y recuperación sobre V36 |
| `71b3363` | Sesiones opacas, cookie HttpOnly y CSRF (retira el JWT) |
| `20310b4` | Correcciones de la auditoría |
| `5728ce7` | Frontend con cookies, CSRF y verificación en dos pasos |
| `bfd823d` | Regla permanente de `CLAUDE.md` (sesión por cookie HttpOnly en el frontend) |

Anteriores del Hito A: `a0487d0`, `5a1606e`, `8fb0315`, `158d0bf`, `3d799ae`, `2f19806`.
Sin commit: la documentación de este cierre y `backend/postman/IncideSec.postman_collection.json`. El hash de la documentación queda pendiente de registrar al commitear.

---

## 2. O03: permisos del ADMIN de laboratorio (EJECUTADO)

- Script: `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` (nombre con «PROPUESTO»; su encabezado dice EJECUTADO).
- Autorización: del usuario. Base: solo `Incidesec_test`.
- Respaldo verificado: `Incidesec_test_20261109_153212.dump`, SHA-256 `904CD169B84EBA9E825A60598E1F05B73C2B2C569851406865E6E827BB14AD4E`, 319 entradas, 3 936 361 bytes. Fuera de Git.
- Ensayo previo con `ROLLBACK`.
- Efecto real:
  - `rol_permisos`: 30 485 a 30 489 (+4).
  - `eventos_auditoria`: 14 197 a 14 199 (+2).
  - `usuarios`, `roles`, `permisos` y `organizaciones`: sin cambio.
  - ADMIN de `lab-brian-a.example` y `lab-brian-b.example`: de 18 a **20** permisos (incluye `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR`).
  - Ningún otro rol ni organización afectado.
- Esquema físico (solo lectura, hoy): 39 tablas, 453 columnas, 92 FK, 118 índices. `incidesec_dev` sin modificar (34 tablas).
- Estado: EJECUTADO en laboratorio. **Las sesiones abiertas pueden necesitar cerrarse para releer permisos** (la relectura por petición de D81 aplica en el siguiente acceso).

---

## 3. M2: carrera entre login o MFA y cambio de contraseña (IMPLEMENTADO, PROBADO AUTOMATIZADO)

- `EmisorSesion.emitir` (transacción corta, sin llamadas de red) bloquea la fila del usuario con `UsuarioRepository.bloquear` (`PESSIMISTIC_WRITE`). Si el hash validado ya no es el vigente, rechaza con 401 `CREDENCIALES_INVALIDAS`.
- `CambioPasswordService` usa el mismo bloqueo, así que ambas operaciones se serializan.
- El desafío MFA se invalida si `usuarios.password_cambiada_at` es posterior a `desafio.creado_at`.
- Pruebas: `SesionConcurrenciaIT` (latches y espera real de bloqueo vía `pg_stat_activity`, sin sleeps fijos) y `CambioPasswordIT` (cambios simultáneos).
- Decisión: D101.

---

## 4. M3: límites de la política de contraseñas (IMPLEMENTADO, PROBADO AUTOMATIZADO)

- **Mínimo del sistema: 15 caracteres** (`PoliticaPassword.MINIMO_SISTEMA`). Las filas antiguas con 12 se elevan a 15 al leerse. **La BD (V36) admite 12 a 128; la app exige 15.** Es una decisión documentada (D105), no una discrepancia silenciosa.
- **Rotación activa:** DIAS 7 a 1095, MESES 1 a 36, ANIOS 1 a 3. Fuera de límites: 400 `ROTACION_FUERA_DE_LIMITES`. Los CHECK de V36 admiten MESES hasta 3650; el límite de 36 lo impone la aplicación.
- **Menos de 30 días** exige `confirmarRotacionCorta=true`; si no, 409 `CONFIRMACION_REQUERIDA`.
- **Lista local acotada de claves comunes.** NO es una base de claves comprometidas y no hay consulta externa.
- El espacio no cuenta como símbolo. Historial de 3.
- **No se afirma conocer claves anteriores al historial.**
- **Sobre NIST:** SP 800-63B-4 recomienda al menos 15 caracteres cuando la contraseña es el único factor. NO recomienda rotación periódica ni reglas de composición. La rotación y la composición son opciones de la organización y no se atribuyen a NIST.
- Quitar de la política un método MFA con factores `ACTIVO` responde 409 `METODO_MFA_EN_USO`.
- Pruebas: `PoliticaPasswordTest`, `PoliticaVencimientoTest`, `SeguridadPoliticaIT`.
- Decisión: D105.

---

## 5. M4: exigir cambio de contraseña y restablecer MFA (IMPLEMENTADO, PROBADO AUTOMATIZADO)

- `POST /api/admin/usuarios/{id}/exigir-cambio-password` (body `{passwordActual}`): **204**.
  - Permisos: `USUARIOS_EDITAR` y `SEGURIDAD_CONFIGURAR`.
  - Reautenticación con la contraseña actual; si falla, 403 `REAUTENTICACION_REQUERIDA`.
  - 409 `AUTO_OPERACION` si es la propia cuenta.
  - 403 `ELEVACION_NO_PERMITIDA` si el objetivo es administrador o supera el techo de permisos.
  - 404 si el usuario es de otra organización.
  - Efectos: marca `cambio_password_obligatorio`, revoca sesiones y audita `CAMBIO_PASSWORD_EXIGIDO`.
  - **No fija ni revela contraseñas.**
- `POST /api/admin/usuarios/{id}/restablecer-mfa`: mismas reglas. Revoca factores, códigos de recuperación, desafíos y sesiones del objetivo. No se aplica a uno mismo ni a administradores.
- Frontend: acción «Exigir cambio de contraseña» / «Require password change».
- **Limitaciones:**
  - El **olvido de contraseña por correo NO está implementado** (requiere SMTP operativo y diseño).
  - Los **administradores protegidos** requieren un procedimiento de mayor garantía **fuera de la API**, aún no implementado.
- Pruebas: `ExigirCambioPasswordIT`, `MfaFuncionalIT`. No hay unitaria propia de `UsuarioAdminService` para estas operaciones (POR VERIFICAR).
- Decisión: D104.

---

## 6. Compatibilidad MFA con V36 (RESUELTA)

- `JdbcDesafioRepositorio` ya escribe y lee la forma de V36: `finalidad` y `max_reenvios`. Ya no usa `enviado_at`; el último envío se deduce de `expira_at` menos la vigencia.
- `incidesec.mfa.enabled` e `INCIDESEC_MFA_ENABLED` **ya no existen**. Los beans MFA se cargan siempre, y cada método se activa con `incidesec.seguridad.mfa.totp-disponible` o `correo-disponible` (ambos `false` por defecto).
- La consulta de `preferencias->>'mfa_correo'` se eliminó.
- No se añadió DDL: V36 cubre todo el bloque.
- Probado contra `Incidesec_test` en `MfaFuncionalIT`.

---

## 7. TOTP (IMPLEMENTADO, PROBADO AUTOMATIZADO)

- RFC 6238: HMAC-SHA1, 6 dígitos, paso de 30 s, ventana ±1 (`Totp`, `TotpTest`).
- Secreto cifrado con AES-256-GCM (`MfaCripto`, `MfaCriptoTest`): nonce de 12 bytes; AAD `factorId:usuarioId`; `clave_cifrado_version='v1'`; clave `INCIDESEC_MFA_TOTP_KEY` (Base64 de 32 bytes, solo variable de entorno, fuera de Git y de BD).
- Anti-reutilización atómica con `factores_mfa.ultimo_uso_at`.
- Códigos de recuperación: 10, de un solo uso, HMAC-SHA256 con `INCIDESEC_MFA_SECRET`. Regenerar invalida los anteriores (serializado con `FOR UPDATE`).
- Límites: 5 intentos por desafío, 10 por usuario, 100 por IP.
- Regenerar y revocar exigen contraseña y segundo factor (`REAUTENTICACION_REQUERIDA`).
- Sesión restringida `MFA_INSCRIPCION_PENDIENTE` cuando la política exige MFA y el usuario no tiene un factor usable. No se restringe si ningún método es inscribible.
- Endpoints: `GET /api/auth/mfa/factores`, `POST /totp/inscribir`, `POST /totp/confirmar`, `POST /codigos-recuperacion/regenerar`, `POST /factores/{id}/revocar`, `POST /verificar` (acepta código de 6 dígitos o de recuperación).
- Con `totp-disponible=false` (configuración versionada), las operaciones responden 409 `MFA_NO_DISPONIBLE`.
- **Estado:** IMPLEMENTADO y PROBADO AUTOMATIZADO. **No VALIDADO manualmente.** Apagado por defecto.

---

## 8. Correo OTP (IMPLEMENTADO, PROBADO SOLO CON GREENMAIL; BLOQUEADO PARA PRODUCCIÓN)

- Código de 6 dígitos con `SecureRandom`. En BD solo HMAC. Caducidad `ttl-minutos`; `max_intentos` y `max_reenvios` acotados.
- Envío con `SmtpMfaMailer` (`JavaMailSender`). Verificado **solo** con GreenMail en proceso (`SmtpMfaMailerTest`).
- **Es el factor más débil**: su seguridad es la del buzón.
- Apagado por defecto (`correo-disponible=false`).
- **Bloqueado para producción:** falta verificar un SMTP real y forzar STARTTLS (M7).
- Separado del gateway entrante Postfix/Rspamd, que no está implementado.
- Decisión: D103.

---

## 9. Sesiones por cookie HttpOnly y CSRF (IMPLEMENTADO, PROBADO AUTOMATIZADO; NO EN NAVEGADOR)

- **JWT eliminado:** `JwtConfig` y la dependencia `oauth2-resource-server` ya no existen; `INCIDESEC_JWT_SECRET` ya no se usa. Un JWT antiguo (con puntos) se rechaza por forma.
- **Token opaco:** 32 bytes de `SecureRandom` en base64url (43 caracteres, sin puntos). En BD solo su SHA-256 (`sesiones.token_hash`). Tabla `sesiones` sin cambios.
- **Techo absoluto:** `creada_at + incidesec.sesion.ttl-minutos` (480). Inactividad existente. Cada petición revalida la fila, el usuario y la organización, y recarga los permisos.
- **Cookie de sesión:** `__Host-incidesec_sid` (HttpOnly, Secure, SameSite=Strict, Path=/, sin Domain).
- **Cookie CSRF:** `XSRF-TOKEN` (no HttpOnly) = base64url(SHA-256(`incidesec-csrf|` + token de sesión)). Cabecera `X-XSRF-TOKEN` obligatoria en POST, PUT, PATCH y DELETE autenticados por cookie (403 `CSRF_INVALIDO`).
- **Origin o Referer** exactos en `incidesec.cors.origins` (403 `ORIGEN_NO_PERMITIDO`). Login y MFA públicos exigen también Origin.
- **Rotación del identificador** (compare-and-set) tras cambiar la contraseña y tras operaciones MFA sensibles.
- **Logout** revoca la sesión y borra las cookies. `GET /api/auth/me` restaura la sesión.
- **Login con MFA pendiente:** `mfaRequerido`, `desafioId` y `metodoMfa`, sin cookie ni token.
- **Variables:** `INCIDESEC_SESION_COOKIE_SECURE` (por defecto `true`); `INCIDESEC_SESION_COOKIE_NOMBRE` (con `secure=true` debe empezar por `__Host-`); `INCIDESEC_SESION_MODO_LOCAL` (por defecto `false`); `INCIDESEC_SESION_BEARER_HABILITADO` (por defecto `false`; solo con perfil `test`, el arranque falla si no); `incidesec.sesion.ttl-minutos`.
- **Modo local** (`iniciar.ps1 dev|lab`): cookie sin Secure y nombre `incidesec_sid`, solo con `modo-local` y orígenes localhost.
- **Modo laboratorio para Postman:** login con cabecera `X-Incidesec-Token-Mode: body` y después `Authorization: Bearer <token>`. Solo con perfil `test` y `bearer-habilitado`. Exento de Origin y CSRF. No rota el identificador. Decisión D106.
- **SameSite=Strict** exige el mismo sitio entre frontend y API (proxy de Vite en desarrollo; mismo dominio en producción).
- **Pendiente de despliegue:** no hay HSTS ni redirección HTTPS en el repositorio. Los limitadores son en memoria, por instancia.
- Pruebas automatizadas citadas: `SesionCookieIT`, `SesionCookieFilterTest`, `SesionCookiesTest`, `ProteccionCsrfTest`, `SesionAutenticadorTest`, `SesionLaboratorioIT`, `SesionesIT`, `EmisorSesionTest`, `TokenServiceTest`.
- Arranque real del JAR (`probar-arranque.ps1`), sin `INCIDESEC_JWT_SECRET`: ver §11.
- **Frontend:** `features/auth` usa cookie y CSRF. Restaura la sesión con `/api/auth/me` al recargar. Probado con `fetch` simulado.
- **Estado:** IMPLEMENTADO y PROBADO AUTOMATIZADO. **No VALIDADO** en navegador real. La validación de 2026-11-07 corresponde al JWT anterior y **no se traslada**.
- Decisiones: D99, D100, D106.

---

## 10. Pruebas ejecutadas (cifras citadas)

| Suite | Resultado | Fuente |
|---|---|---|
| Backend unitarias (`mvn clean test`) | **213**, 0 fallos | Reporte del agente principal (comunicado; el documentador no lo reejecutó) |
| Backend integración (`mvn verify -Pintegracion`, `Incidesec_test`) | **233**, 0 fallos. `EmpaquetadoIT` 3/3 | Verificado por Claude |
| Arranque del JAR (`backend\scripts\probar-arranque.ps1 -Puerto 18080`) | ARRANQUE VERIFICADO: proceso vivo; HTTP 401 de IncideSec en 4 rutas; sin `INCIDESEC_JWT_SECRET` | Verificado por Claude |
| Frontend (`pnpm exec tsc -b`) | Exit 0 | Verificado por Claude |
| Frontend (`pnpm lint`) | Exit 0 | Verificado por Claude |
| Frontend (`pnpm test`, Vitest, `fetch` simulado) | **249/249** en **14** archivos | Verificado por Claude |
| Frontend (`pnpm build`) | Correcto; aviso de bundle mayor de 500 kB | Verificado por Claude |

**Pérdida de cobertura unitaria anotada:** `MfaServiceTest` (22 casos con repositorio en memoria) se eliminó. Su cobertura la asumen `MfaFuncionalIT` (18), `TotpTest`, `MfaCriptoTest` y otras. No hay unitarias de `MfaService` con mocks del servicio.

**No ejecutado en este bloque:** navegador, E2E, recorrido manual con administradores, Postman y Newman, arranque de `dev`, entrega a un SMTP de producción.

---

## 11. Arranque real

- `probar-arranque.ps1 -Puerto 18080`: ARRANQUE VERIFICADO sin `INCIDESEC_JWT_SECRET`.
- Esta prueba cubre el arranque HTTP con cookie segura por defecto. No prueba un login en navegador.
- No se probó `iniciar.cmd dev` ni el login real contra el servidor arrancado.

---

## 12. Hallazgos del auditor (`auditor-incidesec`, lectura estática)

- **Sin hallazgos CRÍTICOS.**
- **ALTO A1** (limitadores por IP compartida): **CORREGIDO**. Tope por IP de 100; los topes por cuenta se mantienen. `forward-headers-strategy` documentado, no activado.
- **Corregidos:** M1 parcial (cookie `__Host-` con `secure`); M3 (método MFA en uso); M6 (guarda constante `Incidesec_test` en `BootstrapRunner`; propiedad `bd-permitida` eliminada); B1 (regeneración serializada); B2 (rotación compare-and-set); B10 (validación de propiedades).
- **Pendientes documentados:**
  - M1: modo local aceptado en cualquier perfil (solo con orígenes localhost).
  - M4: DoS de cuenta por el tope global de 30 fallos (compromiso aceptado).
  - M5: revocar el último factor CORREO solo con contraseña.
  - M7: SMTP sin STARTTLS forzado.
  - **M8:** alta de usuario con contraseña elegida por el operador sin cambio obligatorio. **Decisión pendiente del usuario.**
  - B3 a B9 y B11 a B16: limitador en memoria; auditoría sin IP; auditoría no fail-closed; validación heurística de entropía de claves; versión de clave no usada al descifrar; exención CSRF de laboratorio sin prueba aislada; incoherencia entre CHECK SQL y app; `iniciar.ps1 dev` puede escribir en `incidesec_dev` (advertido en el script); `probar-arranque` usa perfil test; sin guarda contra `SPRING_PROFILES_ACTIVE=test` en producción.

---

## 13. Discrepancias código ↔ documentos detectadas

1. **Límite de longitud:** la BD (V36) admite 12 a 128; la app exige 15. Documentado en D105. No es un error, pero debe citarse así en el documento académico.
2. **Encabezado de O03:** dice EJECUTADO; el nombre de archivo conserva «PROPUESTO». Documentado; no se renombra.
3. **Encabezado de O02:** dice EJECUTADO. Antes figuraba como PREPARADO en `ESTADO_ACTUAL` (R8 del plan). Verificado en el archivo.
4. **Documentos con JWT:** `GUIA_COMPLETA_MODULO_SEGURIDAD`, `GUIA_COMPLETA_FRONTEND`, `GUIA_ARRANQUE_LOCAL`, `backend/README.md`, `backend/sql/README.md` y `GUIA_POSTMAN_WINDOWS` citaban JWT, `INCIDESEC_JWT_SECRET` o `incidesec.mfa.enabled`. Corregidos en este bloque. Quedan sin corregir otras guías (ver §14).
5. **Scripts PowerShell:** `iniciar.ps1` elimina `jwt.key` y `INCIDESEC_JWT_SECRET` (limpieza de restos, correcto). `iniciar-laboratorio.ps1` y `probar-arranque.ps1` solo mencionan JWT en comentarios. No se modificaron (fuera del alcance de documentación).
6. **Colección Postman:** el login sin cabecera `X-Incidesec-Token-Mode: body` no devuelve `accessToken`. Ahora está indicado en la colección, pero una colección importada antes **debe reimportarse**.
7. **Login sin `Origin` permitido:** responde 403 `ORIGEN_NO_PERMITIDO`. Postman debe enviar `Origin: http://localhost:5173` en el login sin cabecera de modo.
8. **Limitación de `8f`:** los 200 solo se ejecutan con `totpDisponible=true`. Con la configuración versionada, solo corre el 409 `MFA_NO_DISPONIBLE`.

---

## 14. Documentos pendientes de corrección

**Corregidos en este bloque:** `GUIA_COMPLETA_MODULO_SEGURIDAD` (JWT, `Optional<MfaService>`, `incidesec.mfa.enabled`, `bd-permitida` y límite IP; nuevas secciones R, S y T), `GUIA_COMPLETA_FRONTEND` (cookie y CSRF, restauración con `/me`, `features/mfa`, administración, límites de política; nuevo §17.8), `GUIA_ARRANQUE_LOCAL` (variables nuevas, §2.1), `backend/sql/README.md` (O03 ejecutado; sin `INCIDESEC_MFA_ENABLED`), `backend/README.md`, `backend/postman/README.md`, `GUIA_POSTMAN_WINDOWS` (§4.8, §4.9, reimportación) y `TEXTO_ENTIDADES_35_39` (nota de estado).

**Pendientes (no corregidos en este bloque; contienen JWT, `SesionJwtConverter` o «token en memoria»):** `GUIA_FRONTEND_AUTENTICACION.md` (líneas 5, 9 y 64), `GUIA_COMPLETA_RBAC_PERMISOS.md` (66, 68, 241, 265 y 351), `GUIA_COMPLETA_MODULO_INCIDENTES.md` (109, 128, 182, 284, 297 y 342) y `GUIA_COMPLETA_MODULO_RIESGOS.md` (241, 338 y 378). Son menciones de la arquitectura de sesión anterior; no cambian el código. Los informes de fechas anteriores (2026-11-07, 2026-11-08 y los del 2026-11-09 previos a este bloque) se conservan como «estado de entonces». Los scripts `iniciar-laboratorio.ps1` y `probar-arranque.ps1` solo citan JWT en comentarios.

---

## 15. Funciones listas para prueba manual en navegador (NO EJECUTADO)

**Requisitos:**
- Arrancar con `.\scripts\iniciar.cmd lab` desde `backend/`.
- Definir `INCIDESEC_MFA_SECRET` e `INCIDESEC_MFA_TOTP_KEY` en la sesión de PowerShell (32 bytes en Base64 para la clave TOTP). No escribirlas en archivos.
- Activar `totp-disponible=true` **solo para la prueba** (configuración temporal, no versionada).
- **NO activar `mfaObligatorio`.**
- Usar cuentas de laboratorio ADMIN de A y B. No registrar contraseñas ni códigos.

**RECORRIDO propuesto (NO EJECUTADO; no registrar resultados sin ejecutarlo):**

| # | Paso | Resultado esperado | Resultado real |
|---|---|---|---|
| 1 | Login por cookie (sin token en pantalla ni en `localStorage`) | Entra; la cookie es HttpOnly | NO EJECUTADO |
| 2 | Recargar la página | La sesión se restaura con `/api/auth/me` | NO EJECUTADO |
| 3 | Cambio voluntario de contraseña | Cierra las demás sesiones y conserva la actual | NO EJECUTADO |
| 4 | Política de contraseñas (`/seguridad`) | Muestra límites: mínimo 15; rotación con confirmación bajo 30 días | NO EJECUTADO |
| 5 | Exigir cambio de contraseña a un usuario de prueba | 204; el usuario debe cambiarla al entrar | NO EJECUTADO |
| 6 | Inscripción TOTP (`/cuenta/seguridad`) | Muestra secreto una vez; confirma con código de la app | NO EJECUTADO |
| 7 | Códigos de recuperación | 10 códigos mostrados una vez; regenerar invalida los anteriores | NO EJECUTADO |
| 8 | Login con TOTP | Paso 2 de verificación; entra con código válido | NO EJECUTADO |
| 9 | Restablecer MFA de un usuario de prueba | 204; ese usuario debe inscribirse de nuevo | NO EJECUTADO |
| 10 | Cierre de sesión | Revoca la sesión y borra la cookie | NO EJECUTADO |

**Al terminar:** desactivar `totp-disponible` y volver a la configuración versionada. Revisar los logs de `%TEMP%`, que pueden contener el correo del administrador.

---

## 16. Funciones bloqueadas o pendientes

- **Bloqueadas para producción:** MFA por correo (SMTP real y STARTTLS, M7).
- **Pendientes de decisión:** M5 (revocar el último factor de correo solo con contraseña); M8 (alta de usuario con contraseña elegida por el operador).
- **Pendientes de diseño y procedimiento:**
  - Olvido de contraseña por correo (no implementado).
  - Recuperación de MFA para quien pierde el dispositivo y los códigos (solo existe el restablecimiento por administrador, no de administradores protegidos).
  - Procedimiento de mayor garantía fuera de la API para administradores protegidos.
- **Pendientes de despliegue:** HSTS, redirección HTTPS, proxy inverso con `forward-headers-strategy` y límites compartidos entre instancias.
- **Pendientes de prueba:** validación manual en navegador (§15); Postman y Newman (`8e`, `8f`, `8g`, «Sesión por cookie»); prueba aislada de la exención CSRF de laboratorio.
- **MFA obligatorio:** NO activado (D108). Ninguna organización lo tiene.
- **Gateway Postfix/Rspamd, Wazuh, IA, reportes:** sin cambios en este bloque (sin código).
