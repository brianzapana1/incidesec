# 11_PLATAFORMA — Flujos completos

> **Único documento de flujos del módulo.** Verificado contra el código de `main` en `e5121dd` el 2026-11-24.
> - Los records solo transportan datos.
> - `@Valid` lo ejecuta Spring MVC.
> - Todas las rutas existen **solo** con `incidesec.plataforma.habilitada=true`.
>
> Estado: IMPLEMENTADO y PROBADO (automatizado, `ARCHIVOS/07_PRUEBAS.md`). No VALIDADO con HTTP real en esta tarea.

Marcas: [HTTP] navegador → backend · [JAVA] llamada interna · [SQL] PostgreSQL · [SMTP] correo saliente.

## 0. Recorrido común

```mermaid
sequenceDiagram
  participant B as Navegador (plataformaApi / invitacionApi, OP: publica + X-Incidesec-Plataforma: 1)
  participant SCF as SesionCookieFilter (seguridad)
  participant PSF as PlataformaSesionFilter
  participant AZ as AuthorizationFilter (SecurityConfig)
  participant C as Controlador
  B->>SCF: [HTTP] /api/plataforma/** o /api/invitaciones/**
  SCF->>SCF: shouldNotFilter = true (la sesión de organización no participa)
  SCF->>PSF: sigue la cadena
  alt método no seguro (POST)
    PSF->>PSF: Origin o Referer en los orígenes CORS (403 ORIGEN_NO_PERMITIDO)
    PSF->>PSF: X-Incidesec-Plataforma == "1" (403 CSRF_INVALIDO)
  end
  opt ruta /api/plataforma/
    PSF->>PSF: cookie __Host-incidesec_plat → PlataformaService.sesion(token)
    PSF->>PSF: si es válida: SecurityContext = Admin + PLATAFORMA_SUPERADMIN; atributo ATTR_TOKEN
  end
  PSF->>AZ: sigue
  AZ->>AZ: rutas permitAll (login, inscribir, confirmar, invitaciones/*) o autoridad PLATAFORMA_SUPERADMIN
  AZ->>C: handler (o 401/403)
```

## P-01. *Bootstrap* del primer SUPERADMIN (arranque del servidor, sin HTTP)

```mermaid
sequenceDiagram
  participant OP as Operador (variables de entorno)
  participant SB as Spring Boot (ApplicationRunner)
  participant R as PlataformaRepositorio
  participant DB as PostgreSQL
  OP->>SB: INCIDESEC_PLATAFORMA_HABILITADA=true, _BOOTSTRAP=true, _CORREO, _PASSWORD
  SB->>R: [JAVA] contarAdmins()
  R->>DB: [SQL] SELECT count(*) FROM administradores_plataforma
  alt no hay administradores
    SB->>SB: PoliticaPassword.validar(password, correo)
    SB->>R: crearAdmin(correo, nombre, BCrypt(password), null)
    R->>DB: [SQL] INSERT … RETURNING id (estado PENDIENTE_MFA)
    SB->>R: evento(null, SUPERADMIN_BOOTSTRAP)
  else ya existe alguno y se indicó una contraseña
    SB->>R: renovarAltaVencida(correo, hash, 60 min)
    R->>DB: [SQL] UPDATE … WHERE PENDIENTE_MFA y vencida y NOT EXISTS ACTIVO
  end
```

Antes de esto, `PlataformaConfig` ya comprobó la V6 (`esquemaDisponible`), el TOTP (`MfaDisponibilidad.totp()`) y la URL pública. Cualquier fallo **detiene el arranque**.

## P-02. Inscripción del TOTP (`POST /api/plataforma/auth/inscribir`)

```mermaid
sequenceDiagram
  participant UI as PlataformaPage
  participant C as PlataformaController.inscribir
  participant S as PlataformaService
  participant L as LimitadorLogin
  participant R as PlataformaRepositorio
  UI->>C: [HTTP] {correo, password} (Credenciales)
  C->>S: inscribir(correo, password, remoteAddr)
  S->>L: reservarTodos(plat:ci 5, plat:c 50, plat:ip 50) → 429
  S->>R: adminPorCorreo → BCrypt.matches (o hashFicticio) → 401
  S->>S: estado == PENDIENTE_MFA (si no, 409) y alta vigente < 60 min (si no, 401 y evento)
  S->>S: Totp.nuevoSecreto → MfaCripto.cifrar(secreto, id, id)
  S->>R: guardarTotpPendiente(id, base64) y evento SUPERADMIN_MFA_INSCRIPCION_INICIADA
  C-->>UI: 200 {secretoBase32, otpauthUri} (una vez)
  UI->>UI: QrOtpauth muestra el QR para la aplicación autenticadora
```

## P-03. Confirmación del TOTP y cambio de la contraseña temporal (`POST …/confirmar`)

```mermaid
sequenceDiagram
  participant UI as PlataformaPage
  participant S as PlataformaService.confirmar
  participant R as PlataformaRepositorio
  UI->>S: [HTTP] {correo, password, nuevaPassword, codigo}
  S->>S: limitar, verificarPassword, PENDIENTE_MFA con semilla, alta vigente
  S->>S: PoliticaPassword.validar(nueva) (400 PASSWORD_DEBIL); nueva ≠ temporal (400)
  S->>S: Totp.verificar(descifrar(semilla), codigo, now, ultimoPaso) → paso
  S->>R: confirmarTotp(id, paso, BCrypt(nueva))
  R->>R: [SQL] UPDATE … ACTIVO, totp_confirmado_at, paso y hash WHERE no confirmado (atómico)
  S->>R: evento SUPERADMIN_MFA_ACTIVADO
  S-->>UI: 204
```

## P-04. Inicio de sesión, petición autenticada y cierre

```mermaid
sequenceDiagram
  participant UI as PlataformaPage
  participant C as PlataformaController
  participant F as PlataformaSesionFilter
  participant S as PlataformaService
  participant R as PlataformaRepositorio
  participant DB as PostgreSQL
  UI->>C: [HTTP] POST /auth/login {correo, password, codigo}
  C->>S: iniciarSesion
  S->>S: limitar, verificarPassword, estado ACTIVO y codigo presente
  S->>S: Totp.verificar → paso
  S->>R: consumirPaso(id, paso)
  R->>DB: [SQL] UPDATE … WHERE totp_ultimo_paso < paso (anti-replay)
  S->>S: token = Tokens.nuevo() (256 bits)
  S->>R: crearSesion(id, SHA-256(token), now + 120 min, ip)
  S->>S: limitador.reiniciar(plat:c:…) y evento SESION_INICIADA
  C-->>UI: 200 {estado: ACTIVA} + Set-Cookie __Host-incidesec_plat (HttpOnly, Secure, SameSite=Strict, Max-Age)
  UI->>F: [HTTP] GET /auth/yo, /organizaciones… (cookie)
  F->>S: sesion(token): formato → adminDeSesion(hash) [JOIN, no revocada, no vencida, admin ACTIVO] → tocarSesion
  F->>C: Admin como @AuthenticationPrincipal
  UI->>C: [HTTP] POST /auth/logout
  C->>S: cerrarSesion(admin, ATTR_TOKEN) → revocarSesion(hash) y evento
  C-->>UI: 204 + cookie vacía Max-Age=0
```

## P-05. Alta de una organización (`POST /api/plataforma/organizaciones`)

```mermaid
sequenceDiagram
  participant UI as PlataformaPage (formulario nueva organización)
  participant C as PlataformaController.crear
  participant S as PlataformaService.crearOrganizacion
  participant TX as TransactionTemplate
  participant R as PlataformaRepositorio
  participant DB as PostgreSQL
  participant M as EnvioInvitacion.smtp
  UI->>C: [HTTP] {nombre, dominio, correoAdmin, nombreAdmin} (NuevaOrganizacion)
  C->>S: crearOrganizacion(admin, …)
  S->>S: dominio y correo normalizados (patrones DOMINIO y CORREO → 400)
  S->>S: token = Tokens.nuevo()
  S->>TX: execute
  TX->>R: dominioOcupado (409 DOMINIO_DUPLICADO)
  TX->>R: crearOrganizacionPendiente(…, BCrypt(aleatorio), Permisos.CATALOGO)
  R->>DB: [SQL] INSERT organizaciones(activa=false) · permisos ON CONFLICT · roles ADMIN · rol_permisos (todos) · usuarios(activo=false) · usuario_roles · eventos_auditoria
  TX->>R: crearInvitacion(org, usuario, correo, SHA-256(token), now + 72 h, admin)
  TX->>R: evento ORGANIZACION_CREADA {"dominio":…}
  Note over TX,DB: COMMIT
  S->>M: [SMTP] enviar(correo, nombre, urlPublica + "/activar#t=" + token, 72 h)
  alt envío correcto
    S->>R: marcarEnvio(ENVIADO) y evento INVITACION_ENVIADA
  else SMTP caído o sin configurar
    S->>R: marcarEnvio(FALLIDO) y evento INVITACION_ENVIO_FALLIDO
  end
  C-->>UI: 201 {organizacionId, invitacionEnviada}
```

## P-06. Reenvío de la invitación (`POST …/{id}/reenviar-invitacion`)

1. Se genera un `token` nuevo.
2. Dentro de la transacción:
   - `bloquearOrganizacion` (`SELECT … FOR UPDATE`);
   - `ultimaInvitacion`: si no hay ninguna, `404`; si es `USADA`, `409 INVITACION_YA_USADA`;
   - `revocarPendientes`: las anteriores pasan a `REVOCADA` (el índice único parcial permite una sola `PENDIENTE`);
   - `crearInvitacion` y el evento `INVITACION_REENVIADA`.
3. Después del `commit`, `enviar` (igual que en P-05).
4. Respuesta `{"invitacionEnviada": bool}`.

## P-07. Activación del ADMIN inicial (ruta del frontend `/activar#t=…`)

```mermaid
sequenceDiagram
  participant MAIL as Correo del ADMIN
  participant AP as ActivarPage
  participant C as PlataformaController
  participant IS as InvitacionService
  participant R as PlataformaRepositorio
  participant DB as PostgreSQL
  MAIL->>AP: abre urlPublica/activar#t=<43 caracteres> (el fragmento no llega al servidor)
  AP->>AP: lee window.location.hash y lo borra con history.replaceState
  AP->>C: [HTTP] POST /api/invitaciones/validar {token} (Origin + cabecera)
  C->>IS: validar: limitar(ip, 20) → vigente: formato → invitacionPorHash(SHA-256) → PENDIENTE y no vencida
  IS-->>AP: 200 {organizacion, dominio, correo} o 404 INVITACION_NO_VALIDA
  AP->>C: [HTTP] POST /api/invitaciones/aceptar {token, password}
  C->>IS: aceptar
  IS->>IS: limitar, vigente, PoliticaPassword.validar (400), BCrypt(password) fuera de la transacción
  IS->>R: tx: bloquearOrganizacion (FOR UPDATE)
  IS->>R: consumir(id)
  R->>DB: [SQL] UPDATE invitaciones_admin SET USADA WHERE PENDIENTE y expira_at > now() (un solo ganador)
  IS->>R: activarAdmin(org, usuario, hash)
  R->>DB: [SQL] UPDATE usuarios (activo=true WHERE activo=false) · UPDATE organizaciones activa=true · INSERT eventos_auditoria
  IS->>R: evento ADMIN_INICIAL_ACTIVADO
  IS-->>AP: 200 {organizacion, dominio, correo}
  Note over AP: la persona inicia sesión después en /login con dominio, correo y contraseña (flujo de Seguridad y MFA de su organización)
```

## P-08. Suspender o reactivar una organización

`POST …/{id}/suspender` o `…/reactivar`. Dentro de la transacción:
1. `ultimaInvitacion` debe ser `USADA`; si no, `409 ORGANIZACION_PENDIENTE`.
2. `fijarActiva(org, activa)` debe afectar a 1 fila; si no, `404`.
3. Evento `ORGANIZACION_SUSPENDIDA` u `ORGANIZACION_REACTIVADA`.
4. Respuesta `204`.

**Efecto en el otro plano:** en la siguiente petición de cualquier usuario de esa organización, `SesionAutenticador` comprueba `Organizacion.estaVigente()` (`activa && deleted_at IS NULL`) y rechaza la sesión. No se borra ningún dato.

## P-09. Wazuh dedicado (`/api/plataforma/wazuh/*`)

```mermaid
sequenceDiagram
  participant UI as DedicadasWazuh
  participant WS as PlataformaWazuhService
  participant FR as integraciones.FuenteRepositorio
  participant R as PlataformaRepositorio
  UI->>WS: [HTTP] GET dedicadas → FR.dedicadasVerificadas(200) (solo metadatos)
  UI->>WS: [HTTP] POST fuentes/{id}/confirmar {instancia, clusterUuid}
  WS->>FR: tx: bloquearInstancia(instancia) (advisory) → bloquearGlobal(id) (fila de cualquier organización)
  WS->>WS: tipo WAZUH, DEDICADA, verificación == lo visto, endpoint == instancia (si no, 409 PRUEBA_CAMBIADA)
  WS->>FR: organizacionesVerificadas + Confirmadas − la propia (si queda alguna, 409 INSTANCIA_COMPARTIDA)
  WS->>FR: fijarConfiguracion(org, id, cfg + confirmacion)
  WS->>R: evento WAZUH_DEDICADA_CONFIRMADA {fuenteId, instancia, clusterUuid}
  UI->>WS: [HTTP] POST …/retirar (quita la confirmación) · …/descartar-acceso (solo con la fuente inactiva; quita la verificación)
```

## 1. Respuestas del módulo

| Código | Código de error | Origen |
|---|---|---|
| 200, 201, 204 | — | Según el endpoint |
| 400 | `VALIDACION_FALLIDA`, `DOMINIO_INVALIDO`, `PASSWORD_DEBIL`, `PARAMETRO_INVALIDO` o `SOLICITUD_INVALIDA` | `@Valid`, servicios, UUID mal formado |
| 401 | `PLATAFORMA_CREDENCIALES_INVALIDAS` (o sin sesión) | `credenciales()` o la cadena de seguridad |
| 403 | `ORIGEN_NO_PERMITIDO` o `CSRF_INVALIDO` (filtro); `ACCESO_DENEGADO` | `PlataformaSesionFilter` o la autorización |
| 404 | `NO_ENCONTRADO` o `INVITACION_NO_VALIDA` | Servicios |
| 409 | `PLATAFORMA_MFA_YA_ACTIVO`, `DOMINIO_DUPLICADO`, `INVITACION_YA_USADA`, `ORGANIZACION_PENDIENTE`, `PRUEBA_CAMBIADA`, `INSTANCIA_COMPARTIDA`, `FUENTE_ACTIVA` o `CONFLICTO` | Servicios o una restricción de la BD |
| 429 | `DEMASIADOS_INTENTOS` (con `Retry-After`) | `LimitadorLogin` |
| 404 (toda la ruta) | — | Plataforma deshabilitada: las rutas no existen |
