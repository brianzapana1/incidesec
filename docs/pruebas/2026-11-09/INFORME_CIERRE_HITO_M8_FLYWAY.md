# Informe de cierre del hito M8 y Flyway (2026-11-09)

Estado del hito: **sin commit**. El hash de la documentación se registrará al commitear; no figura aquí.

Origen de las cifras: las ejecuciones fueron realizadas por `pruebas-incidesec` y por el agente principal el 2026-11-09. El documentador **no reejecutó ninguna prueba**; las cifras se citan tal como se comunicaron.

Qué significan los niveles: **DISEÑADO** (diseño revisado), **IMPLEMENTADO** (código en el repositorio), **PROBADO** (ejecución automatizada citada), **VALIDADO** (además, HTTP real o navegador y criterio académico confirmado). Ningún elemento de este hito está VALIDADO.

## 1. Alcance

Dos bloques independientes:

- **M8:** alta administrativa de usuarios con cambio de contraseña obligatorio.
- **Flyway:** mecanismo de migraciones versionadas preparado y **apagado**. No se ha adoptado en ninguna base de datos.

## 2. Implementado

### 2.1 M8 (alta con cambio obligatorio)

- `UsuarioAdminService.crear` marca `cambio_password_obligatorio=true` en cada usuario creado por la API (`backend/src/main/java/com/incidesec/backend/seguridad/servicio/UsuarioAdminService.java`).
- Las cuentas existentes **no se modifican**.
- Con el flag activo, la sesión es `CAMBIO_PASSWORD_PENDIENTE`. `SecurityConfig` solo deja pasar `/api/auth/password`, `/api/auth/me`, `/api/auth/logout` y la inscripción de MFA (`/api/auth/mfa/totp/**`, `/api/auth/mfa/correo/**`, `/api/auth/mfa/factores`). El resto responde 403.
- `CambioPasswordService` baja el flag al cambiar la contraseña.
- Decisión: D110 en `docs/estado/DECISIONES_TECNICAS.md`.

### 2.2 Flyway (preparado y apagado)

- Dependencias `spring-boot-starter-flyway` y `flyway-database-postgresql`, sin versión en el `pom.xml`. La versión la fija el BOM de Spring Boot 4.1.2; `flyway-core` resuelve a 12.4.0.
- `backend/src/main/resources/application.properties`: `spring.flyway.enabled=false`, `baseline-on-migrate=false`, `clean-disabled=true`, `clean-on-validation-error=false`, `validate-on-migrate=true`.
- `backend/scripts/jar.ps1` rechaza arrancar si hay variables `SPRING_FLYWAY_*` en el entorno.
- Migraciones en `backend/src/main/resources/db/migration/`:
  - `V1__esquema_integrado_39_tablas.sql`: esquema consolidado adaptado a Flyway sin cambiar su DDL. Su SHA-256 está fijado en `FlywayConfiguracionTest`.
  - `V2__triggers_historial_y_politicas.sql`: crea los 2 triggers que faltan. Es idempotente.
  - `V3__politicas_longitud_minima_15.sql`: converge longitud mínima 15 y defaults 15 y 30. **Modifica filas** de `politicas_autenticacion`.
- Comparación de catálogo de solo lectura: `backend/sql/flyway/extraer_catalogo_SOLO_LECTURA.sql`; salida en `docs/pruebas/2026-11-09/FLYWAY_comparacion_catalogo.txt`. Hay 5 diferencias entre `Incidesec_test` y el consolidado (longitud 12 frente a 15, default de rotación 90 frente a 30, dos triggers ausentes, orden físico de columnas).
- Documento de estrategia: `docs/arquitectura/ESTRATEGIA_FLYWAY.md`.
- Decisiones: D111 a D115 en `docs/estado/DECISIONES_TECNICAS.md`. D93 queda matizada.

## 3. Probado (ejecución real citada, comunicada)

| Prueba | Resultado | Notas |
|---|---|---|
| `mvn clean test` (en `backend/`) | 215 pruebas, 0 fallos | Unitarias. |
| `mvn verify -Pintegracion` (en `backend/`, contra `Incidesec_test`) | 241 pruebas, 0 fallos, 0 omitidas | Incluye `FlywayMigracionesIT` 5, `SesionHttpRealIT` 2, `EmpaquetadoIT` 3 y `AdminIT` 17 (con el nuevo `usuarioNuevoQuedaPendienteDeCambioYSoloUsaLaApiTrasCambiarla`). |
| Reejecución tras los últimos ajustes (guardas) | `FlywayMigracionesIT`, `SesionHttpRealIT` y `FlywayConfiguracionTest` en verde | **No se reejecutó la suite completa después de esos ajustes.** |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO | Proceso vivo y HTTP 401 de IncideSec, según el protocolo de `CLAUDE.md`. |
| Comparación de catálogo (solo lectura) | 5 diferencias documentadas | Salida en `FLYWAY_comparacion_catalogo.txt`. |

Límites de estas pruebas:

- Las pruebas de Flyway operan sobre bases temporales `incidesec_fw_it_*` que la prueba crea y destruye. No tocan `incidesec_dev` ni `Incidesec_test`.
- `SesionHttpRealIT` valida por HTTP real (Tomcat, loopback sin TLS) las cabeceras `Set-Cookie`, CSRF, `Origin`, CORS y logout. **No es prueba de navegador ni E2E.**
- Frontend: sin cambios en este hito; no reejecutado.

## 4. Validado: no

- No hay recorrido manual en navegador del alta con cambio obligatorio.
- No hay ejecución de Postman ni de Newman sobre la colección.
- No se ha probado el flujo MFA con sesión `CAMBIO_PASSWORD_PENDIENTE` de extremo a extremo.

## 5. Pendiente

### 5.1 M8 (decisión y pruebas)

- Límites residuales del auditor (ALTO A4; decisión de producto pendiente):
  - El operador conoce la clave inicial y puede entrar antes que la persona.
  - No hay evento de primer acceso ni caducidad de la clave temporal.
  - `BootstrapService` crea el administrador sin el flag.
  - `UsuarioResponse` no expone el flag, así que el administrador no lista los usuarios pendientes.
  - `USUARIO_CREADO` no registra que se exige el cambio.
- Falta la prueba unitaria de éxito de `crear`.
- Falta el IT del flujo MFA con sesión pendiente.

### 5.2 Flyway

- Decidir si se autoriza la adopción en `Incidesec_test` (ver §6).
- Decidir `incidesec_dev`: no es candidata a baseline en 1; primero hay que decidir sobre V36 o recrearla.
- Repetir la comparación de catálogo justo antes de cualquier adopción.

### 5.3 Gobernanza

- `CLAUDE.md` dice que el esquema tiene 34 tablas y no menciona Flyway. D2 dice que 34 tablas es la fuente de verdad. No se han modificado porque son reglas permanentes y requieren decisión del usuario.

### 5.4 Otros pendientes ya registrados

Recuperación administrativa segura, STARTTLS (M7), HSTS, M5, M4 (DoS por cuenta), validación manual en navegador. Ver `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.

## 6. Operaciones que requieren autorización explícita (NO ejecutadas)

1. Respaldo verificado de `Incidesec_test` (`pg_dump -Fc` y `pg_restore --list`, menos de 60 minutos antes de la operación).
2. Comparación de catálogo de solo lectura inmediatamente antes. Deben repetirse las 5 diferencias y ninguna otra.
3. Una sola ejecución con Flyway habilitado solo para ella: `SPRING_FLYWAY_ENABLED=true`, `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`, `SPRING_FLYWAY_BASELINE_VERSION=1`, base `Incidesec_test`. Después, dejarlo apagado. **V3 modifica filas y una restricción de `politicas_autenticacion`.**
4. Para `incidesec_dev`: decisión previa sobre V36 o recreación. Fuera de este hito.

Hasta que se ejecute una operación de adopción, `flyway_schema_history` no existe en ninguna base (verificado en solo lectura).

## 7. Discrepancias código y documentos

- **Sesión pendiente (M8):** la descripción inicial decía que solo se permitían `/api/auth/password`, `/me` y `/logout`. El código (`SecurityConfig`) permite además la inscripción de MFA. Los documentos siguen al código.
- **Nombre de clase:** `SesionJwtConverter` ya no existe; la clase es `SesionAutenticador`. Las guías de RBAC, incidentes y riesgos se han corregido. **D81 y otras filas históricas de `DECISIONES_TECNICAS.md` siguen citando el nombre antiguo**; no se han reescrito.
- **Gobernanza:** `CLAUDE.md` y D2 dicen 34 tablas y no mencionan Flyway (ver §5.3).
- **Guías con referencias residuales a JWT o Bearer**, no revisadas en este hito: `GUIA_ARRANQUE_LOCAL.md`, `GUIA_COMPLETA_MODULO_EVIDENCIAS.md`, `GUIA_COMPLETA_MODULO_ORGANIZACION.md`, `GUIA_PRUEBA_MANUAL_NAVEGADOR.md`, `docs/pruebas/evidencias/README.md`. **POR VERIFICAR.**
- **Código de respuesta de la sesión pendiente:** el 403 viene del manejador de acceso denegado. No se ha confirmado el código exacto de la respuesta (POR VERIFICAR).
- **Postman:** la carpeta `2` usa `accessTokenNuevo` en `/api/auth/me` y en la reactivación del usuario. Con el flag activo, `/me` sigue permitido. **POR VERIFICAR** que ninguna petición de `8e` o de la carpeta `2` llame a otro endpoint con ese token.

## 8. Archivos tocados en este hito (documentación)

Documentos:

- `docs/estado/DECISIONES_TECNICAS.md` (D93 matizada; D110 a D115 añadidas)
- `docs/estado/ESTADO_ACTUAL.md`
- `docs/estado/PLAN_TRABAJO_PENDIENTE.md`
- `docs/academico/MATRIZ_TRAZABILIDAD.md`
- `docs/arquitectura/GUIA_FRONTEND_AUTENTICACION.md`
- `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md`
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md`
- `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`
- `backend/sql/README.md`
- `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_M8_FLYWAY.md` (este informe)

Colección Postman:

- `backend/postman/IncideSec.postman_collection.json`: se añadió una descripción al elemento `Crear usuario`. No se cambió ningún endpoint ni ninguna solicitud. Validado con `JSON.parse` (166 solicitudes). No contiene secretos.

No se han tocado: `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`, el Word, `CLAUDE.md`, código Java, SQL ni la base de datos.

## 9. Commit

Sin commit. Hash pendiente de registrar al commitear. Los archivos del hito que deben commitearse son los del código, de las pruebas y de la documentación anteriores. No se incluyen `.postman/`, `postman/` ni `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`.
