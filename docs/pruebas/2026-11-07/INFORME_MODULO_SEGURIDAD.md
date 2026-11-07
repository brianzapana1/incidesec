# Informe — Módulo de autenticación, autorización, sesiones y auditoría

Fecha de ejecución: 2026-11-07. Etapa 3 vence el 2026-11-12. Los resultados de abajo son salidas reales; los reportes crudos de Surefire/Failsafe están en `reportes/`.

## 1. Estado por capacidad

| Capacidad | Estado | Evidencia |
|---|---|---|
| Persistencia JPA sobre el esquema de 34 tablas (`ddl-auto=validate`) | **VALIDADA** | `BackendApplicationIT` (arranca contexto contra `Incidesec_test`); servidor real arrancó con perfil `test` |
| Login por dominio o UUID de organización, BCrypt, JWT HS256 (Spring Security), sesión persistida (solo hash SHA-256) | **VALIDADA** | `AuthIT` (19), `AuthServiceTest` (8), `JwtConfigTest` (4), prueba HTTP real (§4) |
| Perfil (`/me`), logout con revocación real | **VALIDADA** | `AuthIT`, prueba HTTP real |
| Errores indistinguibles (credenciales / org / usuario inactivo) | **VALIDADA** | `AuthIT.erroresDeCredencialesSonIndistinguibles`, `AuthServiceTest` |
| Límite de intentos (5/cuenta, 20/IP, ventana 15 min) → 429 + `Retry-After` | **VALIDADA, en memoria** | `AuthIT`, `LimitadorLoginTest` (incl. concurrencia y tope de memoria) |
| Autorización por permiso (`PERM_*`) y aislamiento por organización (404 entre orgs) | **VALIDADA** | `AdminIT` (16), `UsuarioAdminServiceTest` (7), `SesionJwtConverterTest` (7) |
| Administración básica: listar/crear usuarios, activar/desactivar (revoca sesiones), asignar roles, listar roles | **VALIDADA** | `AdminIT` |
| Auditoría append-only (login ok/fallido, logout, operaciones admin) | **VALIDADA** | `AuthIT.auditoriaRegistra…`, `AuditoriaBootstrapIT` (el trigger rechaza UPDATE/DELETE) |
| Bootstrap seguro (apagado por defecto, idempotente, transaccional) | **IMPLEMENTADO y VALIDADO en `Incidesec_test`** | `AuditoriaBootstrapIT` (7); servidor real con bootstrap sobre `Incidesec_test`. **No ejecutado en `incidesec_dev`.** |
| Colección Postman | **IMPLEMENTADA, NO EJECUTADA** | JSON válido, 28 peticiones con `pm.test`, 0 secretos. Intenté ejecutarla con `newman` vía `npx`; el clasificador de permisos de Claude Code bloqueó la descarga y no se ejecutó. Pendiente: correrla en Postman. |
| Expiración por inactividad | **PENDIENTE** | No hay columna `ultimo_uso` en `sesiones` |
| MFA por correo | **DISEÑADO / PENDIENTE** | Ver §6 |

## 2. Resultados reales

| Suite | Comando | Resultado |
|---|---|---|
| Unitarias (JUnit 5 + Mockito, sin PostgreSQL) | `mvn test` | **44 ejecutadas, 0 fallos, 0 errores** — BUILD SUCCESS |
| Integración (Spring Boot Test + MockMvc, PostgreSQL `Incidesec_test`) | `mvn verify -Pintegracion` | **43 ejecutadas, 0 fallos, 0 errores** — BUILD SUCCESS |

Desglose unitarias: `GuardiaBdPruebasTest` 5, `JwtConfigTest` 4, `SesionJwtConverterTest` 7, `AuditoriaServiceTest` 2, `AuthServiceTest` 8, `LimitadorLoginTest` 5, `PoliticaPasswordTest` 4, `UsuarioAdminServiceTest` 7, `LoginRequestValidationTest` 2.
Desglose integración: `BackendApplicationIT` 1, `AdminIT` 16, `AuditoriaBootstrapIT` 7, `AuthIT` 19.

Fallos durante el desarrollo (corregidos): error de compilación por variable `org` que ocultaba el paquete `org.springframework` (2 veces, solo en pruebas); `JwtConfigTest` fallaba porque el encoder no admite `exp` anterior a `iat` (se construyó el token vencido con claims explícitos). Ninguna prueba de comportamiento falló en la primera ejecución real.

## 3. Verificación PostgreSQL (solo lectura, con `backend/tools/VerificarEsquema.java`)

- `incidesec_dev` e `Incidesec_test`: 34 tablas, 394 columnas, 80 FK, 19 triggers; columnas, FK, CHECK e índices `ix_/ux_` idénticos al SQL de `docs/` (comparación programática).
- `incidesec_dev` tras todo el trabajo: las 8 tablas de identidad/auditoría siguen con **0 filas** (nada se escribió en dev).
- `Incidesec_test` tras las pruebas: esquema sin cambios; solo se acumularon datos ficticios (p. ej. 102 organizaciones, 214 eventos de auditoría). No se borran: la auditoría es append-only y las FK son `RESTRICT`.
- No se ejecutó DDL, DROP, TRUNCATE ni migraciones.

## 4. Prueba HTTP real (servidor Spring Boot arrancado, `Incidesec_test`)

Servidor: `java -jar` con perfil `test`, puerto 18089, `INCIDESEC_JWT_SECRET` aleatorio de la sesión, bootstrap por variables de entorno. Resultado: `Started BackendApplication in 5.48 s`, `Bootstrap completado`.

| Petición | HTTP |
|---|---|
| GET `/api/auth/me` sin token | 401 |
| POST `/api/auth/login` clave mala | 401 |
| POST `/api/auth/login` correcto | 200 |
| GET `/api/auth/me` con token | 200 (rol ADMIN, 6 permisos) |
| GET `/api/admin/usuarios` | 200 |
| GET `/api/admin/roles` | 200 |
| POST `/api/auth/logout` | 204 |
| GET `/api/auth/me` tras logout | 401 |

El servidor se detuvo al terminar (puerto liberado).

## 5. Pendientes y riesgos conocidos

1. **Postman sin ejecutar** (ver tabla 1).
2. **`INCIDESEC_JWT_SECRET` no está definida** en el entorno del usuario; sin ella el servidor no arranca (mensaje claro). Generar: `openssl rand -base64 32` o el comando PowerShell de `backend/postman/README.md`. Las pruebas generan su propia clave.
3. **Límite de intentos en memoria**: se pierde al reiniciar y no se comparte entre instancias (`shortcut:` documentado en `LimitadorLogin`).
4. **Escalada por asignación de roles**: quien tenga `ROLES_ASIGNAR` puede asignarse el rol ADMIN. Falta una regla "no asignar roles con más permisos que los propios".
5. **Roles**: no hay endpoints para crear/editar roles ni permisos; solo listar y asignar.
6. **Sesiones vencidas** no se purgan (sin tarea de limpieza).
7. **Intentos con organización inexistente** solo van a log técnico (`eventos_auditoria.organizacion_id` es NOT NULL).
8. **`AUDITORIA_LEER`** existe en el catálogo pero no hay endpoint de consulta de auditoría.
9. **Bootstrap en `incidesec_dev`**: no ejecutado; requiere autorización específica.
10. Aviso de Mockito (auto-attach del agente) en JDK 21: advertencia, no afecta resultados.
11. **Cambios sin commit** tras el commit inicial `fb45bb3` (solo se autorizó el inicial).

## 6. Migración necesaria para MFA por correo (NO aplicada)

Las 34 tablas no pueden respaldar un desafío de un solo uso con caducidad, intentos y reenvíos de forma segura. Se propone **una tabla nueva**, sin tocar las existentes. Requiere aprobación explícita antes de ejecutarse.

```sql
CREATE TABLE desafios_verificacion (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    usuario_id UUID NOT NULL,
    codigo_hash VARCHAR(128) NOT NULL,
    creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expira_at TIMESTAMPTZ NOT NULL,
    intentos INTEGER NOT NULL DEFAULT 0 CHECK (intentos >= 0),
    max_intentos INTEGER NOT NULL DEFAULT 5 CHECK (max_intentos > 0),
    reenvios INTEGER NOT NULL DEFAULT 0 CHECK (reenvios >= 0),
    consumido_at TIMESTAMPTZ,
    invalidado_at TIMESTAMPTZ,
    FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (expira_at > creado_at)
);
CREATE INDEX ix_desafios_usuario ON desafios_verificacion (organizacion_id, usuario_id, creado_at DESC);
```

- **Respaldo previo:** `pg_dump` de la base antes de aplicar.
- **Reversión:** `DROP TABLE desafios_verificacion;` (solo si no hay datos que conservar; no afecta a las otras 34 tablas).
- **Impacto:** esta tabla pasa el esquema a 35 tablas; hay que actualizar `docs/`, `VerificarEsquema` y el requisito "34 tablas".
- **Aún faltaría:** envío SMTP (`spring-boot-starter-mail`), flujo `login → desafío → verificación`, límites y pruebas. No se declara implementado.

## 7. Archivos

Modificados: `backend/src/main/resources/application.properties`, `application-test.properties`, `backend/src/test/java/com/incidesec/backend/BackendApplicationIT.java`.
Nuevos: 33 clases en `backend/src/main/java/com/incidesec/backend/seguridad/` (`config`, `entidad`, `repositorio`, `seguridad`, `servicio`, `web`, `web/dto`, `Permisos`); 12 clases de prueba en `backend/src/test/java/com/incidesec/backend/seguridad/`; `backend/postman/` (colección, entorno, README); `docs/pruebas/2026-11-07/`.
