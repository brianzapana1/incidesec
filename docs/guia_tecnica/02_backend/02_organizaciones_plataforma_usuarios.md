# 02_backend / 02 — Organizaciones, plataforma (SUPERADMIN), invitaciones y usuarios

Rutas base: `backend/src/main/java/com/incidesec/backend/organizaciones/` y `.../plataforma/`. La gestión de usuarios de una organización vive en el paquete `seguridad` (`UsuarioAdminService`, `AdminController`), documentada en [01_seguridad_autenticacion](01_seguridad_autenticacion.md) y resumida aquí en el aspecto organizacional. Verificado contra el código el 2026-11-16.

Relacionados: [00_INDICE](../00_INDICE.md) · [04_SEGURIDAD](../04_SEGURIDAD.md) · [05_BASE_DE_DATOS](../05_BASE_DE_DATOS.md) · [06_WAZUH](../06_WAZUH.md) · guías previas `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md` y `docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md`.

## 1. Propósito

- **organizaciones**: identidad visual y preferencias de la organización del usuario (nombre visible, colores, modo de interfaz, idioma, zona horaria, logotipo).
- **plataforma**: plano separado para el operador del sistema (SUPERADMIN): alta de organizaciones, invitación por correo del primer administrador, suspensión/reactivación y confirmación de instalaciones Wazuh dedicadas, sin acceso a datos empresariales.
- **aislamiento**: toda operación de organización se ejecuta con la organización de la sesión.

## 2. Arquitectura

```mermaid
flowchart TD
    subgraph Org["Plano de organización (cookie __Host-incidesec_sid)"]
        SCF[SesionCookieFilter] --> OC[OrganizacionController]
        OC --> COS[ConfiguracionOrganizacionService]
        COS --> LV[LogoValidador] --> LS[LogoSanitizador] --> LA[LogoAlmacen]
        COS --> CR[(configuracion_organizacion)]
    end
    subgraph Plat["Plano de plataforma (cookie __Host-incidesec_plat)"]
        PSF[PlataformaSesionFilter] --> PC[PlataformaController / PlataformaWazuhController]
        PC --> PS[PlataformaService / InvitacionService / PlataformaWazuhService]
        PS --> PR[PlataformaRepositorio JdbcTemplate]
        PR --> T[(administradores_plataforma, sesiones_plataforma, invitaciones_admin, eventos_plataforma, organizaciones, usuarios, roles, ...)]
    end
```

Los dos planos usan filtros, cookies y autoridades distintas: una sesión de organización nunca autentica en `/api/plataforma/**` y viceversa (`SesionCookieFilter.shouldNotFilter` omite esas rutas; `SecurityConfig` exige la autoridad `PLATAFORMA_SUPERADMIN` en `/api/plataforma/**`).

## 3. Estructura de carpetas

```
organizaciones/
  entidad/       ConfiguracionOrganizacion
  repositorio/   ConfiguracionOrganizacionRepository
  servicio/      ConfiguracionOrganizacionService, LogoValidador, LogoSanitizador, LogoAlmacen, AlmacenPrivado
  web/           OrganizacionController
  web/dto/       OrganizacionDtos
plataforma/
  PlataformaConfig            (config condicional)
  repositorio/   PlataformaRepositorio
  servicio/      PlataformaService, InvitacionService, PlataformaWazuhService, EnvioInvitacion, Tokens
  web/           PlataformaController, PlataformaWazuhController, PlataformaSesionFilter
```

Nota: no existe subpaquete `entidad` ni repositorio JPA en `plataforma`; usa `JdbcTemplate` directo. La entidad `Organizacion` (tabla `organizaciones`) pertenece a `seguridad.entidad`; `organizaciones.entidad` solo tiene la configuración.

## 4. Archivos relevantes (formato por clase)

### 4.1 `OrganizacionController` — `organizaciones/web/OrganizacionController.java`
- **Responsabilidad**: API de configuración de la organización del usuario. Ningún endpoint recibe `organizacionId`.
- **Métodos**: `GET /api/organizacion/configuracion` (cualquier usuario autenticado de la organización), `PUT /configuracion`, `GET /logo`, `POST /logo` (multipart `archivo`), `DELETE /logo` (los tres de escritura con `@PreAuthorize("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')")`).
- **Entradas**: `ActualizarConfiguracionRequest`, `MultipartFile`. **Salidas**: `ConfiguracionResponse` (nunca incluye `organizacionId` ni la ruta privada); el logo sale con `Content-Type` fijo, `Content-Security-Policy: default-src 'none'; sandbox`, `ETag` = SHA-256 y `Cache-Control: no-cache, private`.
- **Validaciones**: tamaño > 512 KB → 413 `ARCHIVO_DEMASIADO_GRANDE` antes de leer.
- **Dependencias**: `ConfiguracionOrganizacionService`. **Pruebas**: `OrganizacionIT`. **Estado**: implementado y probado.

### 4.2 `ConfiguracionOrganizacionService` — `organizaciones/servicio/...`
- **Responsabilidad**: lógica transaccional de la configuración. La organización sale **siempre** de `actor.organizacionId()`; la clave primaria de `configuracion_organizacion` es el id de organización, por lo que no hay forma de leer o escribir la de otra.
- **Métodos**: `obtener` (sin fila devuelve valores base con `personalizada=false`), `actualizar` (valida zona horaria contra `ZoneId`, normaliza nombre rechazando caracteres de control, formato y separadores, aplica solo diferencias), `subirLogo`, `quitarLogo`, `leerLogo`.
- **Seguridad**: `organizaciones.bloquear(org)` serializa escrituras; el archivo previo se borra solo tras `COMMIT` y el nuevo se borra si hay `ROLLBACK` (`TransactionSynchronization`); al leer se verifica tipo en lista blanca (png/jpeg/webp) y SHA-256 (si falla: 500 `LOGO_NO_DISPONIBLE` y log `LOGO_INTEGRIDAD_FALLIDA`); con almacenamiento sin configurar → 503 `ALMACENAMIENTO_NO_CONFIGURADO`.
- **Auditoría**: `registrarAtomico` con `CONFIGURACION_ORGANIZACION_ACTUALIZADA`, `LOGO_ORGANIZACION_ACTUALIZADO`, `LOGO_ORGANIZACION_RETIRADO`.
- **Persistencia**: `configuracion_organizacion` (+ `organizaciones` para el nombre y bloqueo, `eventos_auditoria`).
- **Pruebas**: `OrganizacionIT`. **Estado**: implementado y probado.

### 4.3 `LogoValidador`, `LogoSanitizador`, `LogoAlmacen`, `AlmacenPrivado`
- `LogoValidador.analizar(byte[])`: valida por **contenido** (firma PNG/JPEG/WebP, no por extensión ni cabecera del cliente), máximo 512 KB y 2048×2048 por cabecera (evita bombas de descompresión). Errores: 400 `ARCHIVO_INVALIDO`, 413, 415 `TIPO_NO_PERMITIDO`, 422 `DIMENSIONES_NO_PERMITIDAS`.
- `LogoSanitizador.sanear`: elimina metadatos (EXIF/GPS, comentarios, datos anexos, "polyglots"). PNG/JPEG se re-codifican con `ImageIO` del JDK; WebP se reconstruye conservando solo trozos de imagen y se rechazan los animados. El SHA-256 guardado es el del archivo resultante; se vuelve a analizar tras sanear.
- `LogoAlmacen`: almacenamiento privado en el sistema de archivos, directorio solo por entorno (`INCIDESEC_LOGO_DIR`; vacío = subida deshabilitada). Ruta relativa `{organizacionId}/{uuid}.{ext}` generada por el servidor; cada lectura/borrado vuelve a resolver y exige quedar dentro de `{base}/{organizacionId}` (anti path traversal).
- `AlmacenPrivado`: comprobaciones de directorios privados al arrancar (compartidas con evidencias).
- **Pruebas**: `LogoValidadorTest`, `LogoSanitizadorTest`, `LogoAlmacenTest` (con `ImagenesPrueba` como apoyo). **Estado**: implementado y probado.

### 4.4 `ConfiguracionOrganizacion` y `ConfiguracionOrganizacionRepository`
Entidad de `configuracion_organizacion` (1:1 con la organización): `nombre_visible`, `color_primario/secundario` (`char(7)`), `modo_interfaz`, `idioma`, `zona_horaria`, `logo_ruta_privada` (nunca sale por la API), `logo_mime`, `logo_sha256`, `actualizada_por`. No mapea `preferencias` (JSONB) ni `modelo_riesgo_predeterminado_id`, por lo que Hibernate nunca los toca. Repositorio: Spring Data JPA estándar (`findById`, `saveAndFlush`).

### 4.5 `OrganizacionDtos`
Records `ConfiguracionResponse` y `ActualizarConfiguracionRequest` (validaciones Bean Validation de colores, idioma, modo y zona).

### 4.6 `PlataformaConfig` — `plataforma/PlataformaConfig.java`
- **Responsabilidad**: crea beans del plano de plataforma solo si `incidesec.plataforma.habilitada=true` (por defecto `false`; variable `INCIDESEC_PLATAFORMA_HABILITADA`).
- **Validaciones de arranque**: si la base no tiene las tablas de V6, el arranque **falla** (`esquemaDisponible`); exige TOTP disponible (`disp.totp()`); `url-publica` debe ser origen `https` sin ruta/query/fragmento (o `http://localhost` en modo local); la URL nunca se deriva de la cabecera `Host` (evita Host Header Injection). Vigencia de invitación acotada a 1–168 h (por defecto 72); sesión de plataforma 5–480 min (por defecto 120).
- **Bootstrap del primer SUPERADMIN** (`plataformaBootstrap`, solo con `incidesec.plataforma.bootstrap.enabled=true`, correo y contraseña temporal por entorno): crea la cuenta en estado `PENDIENTE_MFA`; si ya existe un administrador no hace nada, salvo renovar un alta vencida con una contraseña temporal nueva.
- **Registro del filtro**: `FilterRegistrationBean` deshabilitado, para que corra solo dentro de la cadena de Spring Security.
- **Pruebas**: `PlataformaUnitariasTest`, `PlataformaBdTemporalIT`. **Estado**: implementado; la prueba de BD usa una base temporal (ver nombre del IT); no se asevera aquí que V6 esté aplicada en todo entorno (según `CLAUDE.md`, V6 está en `Incidesec_test`, no en `incidesec_dev`).

### 4.7 `PlataformaSesionFilter` — `plataforma/web/PlataformaSesionFilter.java`
- Cookie propia `__Host-incidesec_plat` (o `incidesec_plat` sin `Secure`), `HttpOnly`, `SameSite=Strict`. Solo actúa en `/api/plataforma/**` e `/api/invitaciones/**`.
- CSRF: en métodos no seguros exige Origin en lista blanca **y** la cabecera `X-Incidesec-Plataforma: 1` (un formulario de otro sitio no puede enviarla sin pasar CORS).
- Autentica con `PlataformaService.sesion(token)` y asigna la autoridad `PLATAFORMA_SUPERADMIN` con el `Admin` como principal. Nota: el CORS configurado en `SecurityConfig.cors` permite como cabeceras `Content-Type`, `X-XSRF-TOKEN` y `Authorization`; la cabecera `X-Incidesec-Plataforma` no figura en esa lista (ver Discrepancias).

### 4.8 `PlataformaService` — `plataforma/servicio/PlataformaService.java`
- **Autenticación**: `inscribir` (genera semilla TOTP cifrada con `MfaCripto`, devuelve secreto base32 y URI `otpauth` una vez), `confirmar` (valida código TOTP y política de contraseña; reemplaza la temporal), `iniciarSesion` (contraseña **y** TOTP siempre; cuenta `ACTIVO`; consume el paso TOTP de forma atómica; crea fila en `sesiones_plataforma` con SHA-256 del token), `sesion`, `cerrarSesion`.
- **Límites**: `reservarTodos` con cupos `plat:ci:<correo>|<ip>` (5), `plat:c:<correo>` (50), `plat:ip:<ip>` (50); error uniforme 401 `PLATAFORMA_CREDENCIALES_INVALIDAS` (se compara siempre un hash). Ventana de alta de 60 min desde `creado_at` (`VENTANA_ALTA`).
- **Organizaciones**: `organizaciones()` (hasta 500, solo resumen y conteos), `crearOrganizacion` (valida dominio y correo con regex, rechaza `DOMINIO_DUPLICADO`, crea en una transacción organización inactiva + catálogo de permisos + rol `ADMIN` con todos + usuario administrador inactivo con contraseña inutilizable + invitación), `reenviarInvitacion` (bloquea la organización, revoca pendientes, emite nueva; 409 si ya fue usada), `fijarEstado` (suspender/reactivar solo si la invitación está `USADA`; 409 `ORGANIZACION_PENDIENTE` si no).
- **Auditoría**: tabla separada `eventos_plataforma` con ids, dominios y estados; nunca tokens, contraseñas ni códigos.
- **Dependencias**: `PlataformaRepositorio`, `PasswordEncoder`, `MfaCripto`, `Totp`, `Base32`, `LimitadorLogin`, `EnvioInvitacion`, `PoliticaPassword` (reutilizados de `seguridad`).
- **Pruebas**: `PlataformaUnitariasTest`, `PlataformaBdTemporalIT`. **Estado**: implementado.

### 4.9 `InvitacionService` y `EnvioInvitacion` / `Tokens`
- `InvitacionService.validar` y `aceptar`: públicos pero acotados (cupo `inv:ip:<ip>` de 20). Token desconocido, usado, revocado o vencido: misma respuesta 404 `INVITACION_NO_VALIDA`. `aceptar` valida `PoliticaPassword.validar`, bloquea la organización (mismo orden que el reenvío), consume el token de forma atómica y activa al ADMIN (`activarAdmin` solo si sigue inactivo: no pisa una contraseña existente), activa la organización y registra `ADMIN_INICIAL_ACTIVADO`. **No crea sesión**: el usuario inicia sesión después con dominio, correo y contraseña (y el MFA que indique la política de su organización).
- `EnvioInvitacion.smtp`: envía por el SMTP saliente existente; el enlace lleva el token en el **fragmento** `/activar#t=<token>` (no viaja al servidor ni al `Referer`; abrir el enlace no activa nada, la página lo envía por POST, de modo que un escáner de enlaces no consume la invitación). Los errores no incluyen enlace ni destinatario; si falla, se marca `FALLIDO` y puede reenviarse.
- `Tokens`: 32 bytes aleatorios en base64url (43 caracteres), solo se guarda su SHA-256.

### 4.10 `PlataformaController` — `plataforma/web/PlataformaController.java`
Condicional a `incidesec.plataforma.habilitada=true`; sin ella las rutas devuelven 404.

| Endpoint | Método de servicio |
|---|---|
| `POST /api/plataforma/auth/inscribir` | `PlataformaService.inscribir` |
| `POST /api/plataforma/auth/confirmar` | `confirmar` |
| `POST /api/plataforma/auth/login` | `iniciarSesion` (cookie en `Set-Cookie`, cuerpo `{"estado":"ACTIVA"}`) |
| `GET /api/plataforma/auth/yo`, `POST /auth/logout` | principal `Admin`, `cerrarSesion` |
| `GET/POST /api/plataforma/organizaciones` | `organizaciones`, `crearOrganizacion` |
| `POST /api/plataforma/organizaciones/{id}/reenviar-invitacion`, `/suspender`, `/reactivar` | `reenviarInvitacion`, `fijarEstado` |
| `POST /api/invitaciones/validar`, `/aceptar` (públicos) | `InvitacionService.validar`, `aceptar` |

DTOs internos (records con `toString` enmascarado): `Credenciales`, `Confirmacion`, `NuevaOrganizacion`, `Token`, `Activacion`.

### 4.11 `PlataformaWazuhService` y `PlataformaWazuhController`
- **Responsabilidad**: el SUPERADMIN confirma que una instalación Wazuh es DEDICADA a una organización. Solo ve metadatos técnicos (organización, instancia, `cluster_uuid`, fecha de verificación): nunca incidentes, señales ni credenciales.
- **Métodos**: `dedicadas`, `confirmar(actor, fuenteId, instancia, clusterUuid)`, `retirar`, `descartarAcceso`. Reglas: se confirma exactamente la instancia y `cluster_uuid` que el SUPERADMIN vio (si la prueba cambió: 409 `PRUEBA_CAMBIADA`); si otra organización demostró acceso o tiene confirmada la misma instancia: 409 `INSTANCIA_COMPARTIDA` (sin transferencias silenciosas); `descartarAcceso` solo en fuentes inactivas (409 `FUENTE_ACTIVA`). Bloqueo de instancia (`bloquearInstancia`) y fila (`bloquearGlobal`).
- **Endpoints**: `GET /api/plataforma/wazuh/dedicadas`, `POST /api/plataforma/wazuh/fuentes/{id}/confirmar|descartar-acceso|retirar`. Validación de `instancia` (`[a-z0-9.-]{1,253}:\d{1,5}`) y `clusterUuid` (`[A-Za-z0-9_-]{1,64}`).
- **Persistencia**: configuración JSON de la fuente vía `FuenteRepositorio` (módulo `integraciones`) y `eventos_plataforma`. Detalle de integración Wazuh: [06_WAZUH](../06_WAZUH.md).
- **Pruebas**: no se encontró `*Test`/`*IT` específico con ese nombre en `src/test/.../plataforma`; la cobertura se limita a `PlataformaUnitariasTest` y `PlataformaBdTemporalIT` (no se verificó si cubren estos métodos). **Estado**: implementado; pruebas específicas sin verificar.

### 4.12 `PlataformaRepositorio`
Repositorio `JdbcTemplate` (sin Spring Data). Tablas que toca: `administradores_plataforma`, `sesiones_plataforma`, `invitaciones_admin`, `eventos_plataforma`, y para el alta de organizaciones `organizaciones`, `permisos`, `roles`, `rol_permisos`, `usuarios`, `usuario_roles` y `eventos_auditoria`. Registros `Admin` (con `toString` que oculta hash y semilla), `Invitacion`, `OrganizacionResumen`. `esquemaDisponible()` verifica las tablas de V6 al arrancar.

### 4.13 Usuarios de la organización (en `seguridad`)
`UsuarioAdminService` / `AdminController` (`/api/admin/usuarios`): crear, activar/desactivar, asignar roles, exigir cambio de contraseña y restablecer MFA. Reglas de aislamiento: toda consulta usa `usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(id, actor.organizacionId())` o `bloquear(id, org)`; un id de otra organización no se encuentra y responde 404 `NO_ENCONTRADO`. Roles solicitados deben pertenecer a la organización (`rolesDeLaOrganizacion`). Pruebas: `AdminIT`, `UsuarioAdminServiceTest`.

## 5. Responsabilidades (resumen)

| Pregunta | Quién |
|---|---|
| ¿Qué organización? | la sesión (`UsuarioAutenticado.organizacionId`) |
| ¿Quién da de alta organizaciones? | solo SUPERADMIN (`PlataformaService.crearOrganizacion`) |
| ¿Quién crea al primer ADMIN? | `crearOrganizacionPendiente`; lo activa `InvitacionService.aceptar` |
| ¿Quién valida un logotipo? | `LogoValidador` + `LogoSanitizador` en `ConfiguracionOrganizacionService` |

## 6. Flujo entre clases

### 6.1 Alta de organización e invitación

```mermaid
sequenceDiagram
    autonumber
    participant SA as SUPERADMIN (navegador)
    participant F as PlataformaSesionFilter
    participant C as PlataformaController
    participant S as PlataformaService
    participant R as PlataformaRepositorio
    participant E as EnvioInvitacion
    participant I as InvitacionService
    participant AD as ADMIN invitado
    SA->>F: POST /api/plataforma/organizaciones (Origin + X-Incidesec-Plataforma: 1)
    F->>C: autoridad PLATAFORMA_SUPERADMIN
    C->>S: crearOrganizacion(Admin, nombre, dominio, correoAdmin, nombreAdmin)
    S->>R: dominioOcupado, crearOrganizacionPendiente, crearInvitacion, evento (1 transacción)
    S->>E: enviar(correo, organizacion, enlace "/activar#t=token")
    S->>R: marcarEnvio(ENVIADO | FALLIDO), evento
    S-->>SA: 201 Creada(organizacionId, invitacionEnviada)
    AD->>C: POST /api/invitaciones/validar {token}
    C->>I: validar(token, ip)
    AD->>C: POST /api/invitaciones/aceptar {token, password}
    C->>I: aceptar(token, password, ip)
    I->>R: bloquearOrganizacion, consumir, activarAdmin, evento
    I-->>AD: Datos(organizacion, dominio, correo) sin sesión
```

Explicación: la organización nace inactiva con su rol `ADMIN` y un usuario inactivo con contraseña inutilizable; el token viaja en el fragmento del enlace y solo su hash se guarda. Tras aceptar, el ADMIN inicia sesión por el flujo normal (ver [01_seguridad_autenticacion](01_seguridad_autenticacion.md)).

**Lista exacta**: `PlataformaController` → `NuevaOrganizacion` (DTO) → `PlataformaService` → `PlataformaRepositorio` → `organizaciones`, `permisos`, `roles`, `rol_permisos`, `usuarios`, `usuario_roles`, `invitaciones_admin`, `eventos_plataforma`, `eventos_auditoria`. Activación: `PlataformaController` → `Activacion` → `InvitacionService` → `PlataformaRepositorio` → `invitaciones_admin`, `usuarios`, `organizaciones`, `eventos_auditoria`, `eventos_plataforma`.

### 6.2 Login del SUPERADMIN

```mermaid
sequenceDiagram
    participant SA as SUPERADMIN
    participant C as PlataformaController
    participant S as PlataformaService
    participant L as LimitadorLogin
    participant R as PlataformaRepositorio
    participant T as Totp / MfaCripto
    SA->>C: POST /api/plataforma/auth/login {correo, password, codigo}
    C->>S: iniciarSesion(correo, password, codigo, ip)
    S->>L: reservarTodos(plat:ci, plat:c, plat:ip)
    S->>R: adminPorCorreo
    S->>T: descifrar semilla y verificar código (paso mayor al último)
    S->>R: consumirPaso, crearSesion(hash del token)
    C-->>SA: Set-Cookie __Host-incidesec_plat (HttpOnly)
```

**Lista exacta**: `PlataformaController` → `Credenciales` → `PlataformaService` → `PlataformaRepositorio` → `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`.

### 6.3 Configuración y logotipo

```mermaid
sequenceDiagram
    participant U as Usuario con ORGANIZACION_CONFIGURAR
    participant C as OrganizacionController
    participant S as ConfiguracionOrganizacionService
    participant V as LogoValidador / LogoSanitizador
    participant A as LogoAlmacen
    participant R as ConfiguracionOrganizacionRepository
    participant AU as AuditoriaService
    U->>C: POST /api/organizacion/logo (multipart)
    C->>S: subirLogo(actor, bytes)
    S->>V: analizar, sanear, analizar
    S->>A: guardar(org, datos, ext)
    S->>R: saveAndFlush(configuracion_organizacion)
    S->>AU: registrarAtomico LOGO_ORGANIZACION_ACTUALIZADO
    C-->>U: ConfiguracionResponse
```

**Lista exacta**: `OrganizacionController` → `ConfiguracionResponse`/`ActualizarConfiguracionRequest` → `ConfiguracionOrganizacionService` → `ConfiguracionOrganizacionRepository` → `configuracion_organizacion` (además `OrganizacionRepository` → `organizaciones`, `EventoAuditoriaRepository` → `eventos_auditoria`, y el sistema de archivos privado).

## 7. Flujo de datos

Entrada: DTO validado → servicio → (JPA o `JdbcTemplate`) → tabla. Salida: records; las entidades no salen. Datos sensibles que nunca salen: `logo_ruta_privada`, hashes de contraseña/token, semilla TOTP cifrada.

## 8. Dependencias

`seguridad` (`UsuarioAutenticado`, `AuditoriaService`, `ApiException`, `PoliticaPassword`, `LimitadorLogin`, `MfaCripto`, `Totp`, `Base32`, `SecurityConfig`), `integraciones` (`FuenteRepositorio`, solo `PlataformaWazuhService`), Spring Mail, `JdbcTemplate`, `javax.imageio`. El acoplamiento `plataforma -> seguridad` es unidireccional salvo que `SecurityConfig` referencia `PlataformaSesionFilter`.

## 9. Validaciones

Dominio: regex en minúsculas (`DOMINIO`), correo (`CORREO`); contraseña: `PoliticaPassword.validar`; logo: tamaño, firma, dimensiones, sanitización; zona horaria contra `ZoneId.getAvailableZoneIds()`; tokens con forma `^[A-Za-z0-9_-]{43}$`.

## 10. Seguridad

- Aislamiento: organización solo de la sesión; recurso ajeno = 404.
- SUPERADMIN: identidad, cookie, CSRF y autoridad propios; TOTP obligatorio; no lee contenido empresarial.
- Invitaciones de un solo uso, token hasheado, respuesta única ante fallo, límite por IP.
- Logotipos: almacenamiento privado, sanitizado, servidos con CSP restrictiva.
- Auditoría: `eventos_auditoria` (por organización) y `eventos_plataforma` (global).
- Plataforma apagada por defecto; si se habilita mal, el arranque falla.

## 11. Persistencia

Tablas: `configuracion_organizacion`, `organizaciones`, `administradores_plataforma`, `sesiones_plataforma`, `invitaciones_admin`, `eventos_plataforma` (estas cuatro últimas en V6), más las de usuarios/roles. Detalle del esquema en [05_BASE_DE_DATOS](../05_BASE_DE_DATOS.md).

## 12. Pruebas

Organizaciones: `OrganizacionIT`, `LogoValidadorTest`, `LogoSanitizadorTest`, `LogoAlmacenTest`. Plataforma: `PlataformaUnitariasTest`, `PlataformaBdTemporalIT`. Usuarios/aislamiento: `AdminIT`, `UsuarioAdminServiceTest`, `RbacModulosNuevosIT`. No se ejecutó ninguna prueba al redactar este documento.

## 13. Estado real

- Implementado y con pruebas: configuración y logotipo; gestión de usuarios y aislamiento.
- Implementado: plataforma completa (login TOTP, alta, invitaciones, suspensión, Wazuh dedicadas); **apagada por defecto** y condicionada a V6 y TOTP disponible. Cobertura de prueba concreta de `PlataformaWazuhService`: sin verificar.
- Validado (académico): no se asevera aquí.
- Discrepancias: (a) `CLAUDE.md` indica que V6 está en `Incidesec_test` y `incidesec_dev` tiene 34 tablas: la plataforma no debe habilitarse sobre `incidesec_dev`. (b) Comentarios en `PlataformaConfig` aún dicen "V6 (propuesta, NO aplicada)" mientras `CLAUDE.md` registra V6 aplicada en `Incidesec_test` desde 2026-11-13: comentario desactualizado. (c) La lista CORS de `SecurityConfig` no incluye `X-Incidesec-Plataforma`; solo es un problema para peticiones entre orígenes (con proxy del mismo origen no aplica); no probado.

## 14. Limitaciones

- Un administrador de plataforma no tiene recuperación vía API (procedimiento del operador/bootstrap).
- Sin eliminación de organizaciones (solo suspender/reactivar).
- `LimitadorLogin` en memoria (ver doc 01).
- Logotipos en disco local: sin replicación ni respaldo automático.

## 15. Próximos pasos

Pruebas específicas de `PlataformaWazuhService`; actualizar comentarios obsoletos sobre V6; definir respaldo del directorio de logotipos; revisar CORS para la cabecera de plataforma si se separan orígenes.
