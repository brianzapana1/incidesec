# 02_ORGANIZACIONES — Flujos completos

> **Único documento de flujos del módulo.** Todas las llamadas se verificaron contra el código de `main` en `24fb61d` el 2026-11-24.
> - Los DTO aparecen como **datos transportados**, nunca como ejecutores.
> - La validación `@Valid` la ejecuta Spring MVC.
> - La autorización `@PreAuthorize` la ejecuta el proxy de seguridad por métodos de Spring.
>
> Estado: **IMPLEMENTADO y PROBADO** (automatizado: `ARCHIVOS/06_PRUEBAS.md`). **No VALIDADO** con HTTP real en esta tarea.

## 0. Tipos de comunicación

| Marca | Significado |
|---|---|
| [HTTP] | Petición REST del navegador al backend, con la cookie de sesión HttpOnly (`credentials: 'include'`) y, en `PUT`, `POST` y `DELETE`, la cabecera `X-XSRF-TOKEN` (doble envío) |
| [JAVA] | Llamada a un método dentro del monolito |
| [SQL] | Sentencia contra PostgreSQL (JPA o `JdbcTemplate`) |
| [FS] | Operación sobre el sistema de archivos (`java.nio.file`) |

## 1. Recorrido común de una petición (antes del controlador)

```mermaid
sequenceDiagram
  participant B as Navegador (organizacionApi via shared/api/http.ts)
  participant F as Cadena de filtros de Spring Security
  participant SA as SesionAutenticador (seguridad)
  participant MVC as DispatcherServlet
  participant P as Proxy de @PreAuthorize
  participant C as OrganizacionController
  B->>F: [HTTP] cookie de sesión + X-XSRF-TOKEN (si no es GET)
  F->>F: CSRF: compara el token de la cookie con la cabecera (403 si falla)
  F->>SA: valida la sesión opaca en la BD
  SA-->>F: UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre) y sus autoridades PERM_*
  F->>F: SecurityConfig anyRequest: sesión normal (401 sin sesión; bloqueada si hay cambio de contraseña pendiente)
  F->>MVC: petición autenticada
  MVC->>MVC: deserializa el JSON y ejecuta @Valid (400 VALIDACION_FALLIDA)
  MVC->>P: invoca el handler
  P->>P: hasAuthority('PERM_ORGANIZACION_CONFIGURAR') en PUT, POST y DELETE (403 ACCESO_DENEGADO)
  P->>C: método del controlador con @AuthenticationPrincipal actor
```

Este recorrido lo documenta en detalle `../01_SEGURIDAD/03_FLUJOS_COMPLETOS.md`. Aquí solo importa que **`actor.organizacionId()` lo decide el servidor**: es el origen de todo el aislamiento del módulo.

## F-01. Leer la configuración (`GET /api/organizacion/configuracion`)

```mermaid
sequenceDiagram
  participant UI as AppLayout → useIdentidad → useConfiguracionOrg
  participant C as OrganizacionController.obtener
  participant S as ConfiguracionOrganizacionService.obtener
  participant R as ConfiguracionOrganizacionRepository
  participant OR as OrganizacionRepository (seguridad)
  participant DB as PostgreSQL
  UI->>C: [HTTP] GET /api/organizacion/configuracion
  C->>S: [JAVA] obtener(actor)
  S->>R: [JAVA] findById(actor.organizacionId())
  R->>DB: [SQL] SELECT … FROM configuracion_organizacion WHERE organizacion_id = ?
  alt sin fila
    S->>OR: [JAVA] findByIdAndDeletedAtIsNull(org)
    OR->>DB: [SQL] SELECT … FROM organizaciones WHERE id = ? AND deleted_at IS NULL
    S-->>C: ConfiguracionResponse(nombre real, valores de la plataforma, personalizada=false)
  else con fila y nombre_visible NULL
    S->>OR: [JAVA] findByIdAndDeletedAtIsNull(org)
    S-->>C: ConfiguracionResponse(nombre real, valores de la fila, personalizada=true)
  else con fila y nombre propio
    S-->>C: ConfiguracionResponse(valores de la fila, logoVersion=sha256, personalizada=true)
  end
  C-->>UI: 200 JSON
  UI->>UI: useIdentidad: aplica --brand, --brand-fg y --accent solo con contraste AA, y el idioma y el tema una vez por sesión si el usuario no eligió los suyos
```

**Paso a paso:**
1. `AppLayout` monta `useIdentidad`, que activa `useConfiguracionOrg` cuando existe `perfil`: React Query, `staleTime` de 5 min y `retry: false`.
2. El backend lee la fila por clave primaria (= la organización de la sesión), en una transacción de solo lectura.
3. `respuesta` decide el nombre y si la configuración es «personalizada».
4. **Datos devueltos:** los 9 campos de `ConfiguracionResponse`. **Nunca** la ruta del logotipo ni el `organizacionId`.
5. **Errores:** `401` sin sesión. Si la consulta falla, el frontend usa la apariencia estándar (comentario de `useConfiguracionOrg`).

## F-02. Actualizar la configuración (`PUT /api/organizacion/configuracion`)

```mermaid
sequenceDiagram
  participant UI as OrganizacionPage (formulario Zod) → useGuardarConfiguracion
  participant C as OrganizacionController.actualizar
  participant S as ConfiguracionOrganizacionService.actualizar
  participant OR as OrganizacionRepository (seguridad)
  participant R as ConfiguracionOrganizacionRepository
  participant AU as AuditoriaService (seguridad)
  participant DB as PostgreSQL
  UI->>C: [HTTP] PUT JSON ActualizarConfiguracionRequest (datos)
  Note over C: Antes: @Valid (400) y @PreAuthorize ORGANIZACION_CONFIGURAR (403)
  C->>S: [JAVA] actualizar(actor, req)
  S->>S: normalizarNombre (400 si hay caracteres de control, formato o separadores)
  S->>OR: [JAVA] bloquear(org)
  OR->>DB: [SQL] SELECT … FROM organizaciones WHERE id = ? con bloqueo de escritura
  S->>S: zona en ZoneId.getAvailableZoneIds() (400 si no)
  S->>R: [JAVA] findById(org)
  R->>DB: [SQL] SELECT configuracion_organizacion
  S->>S: compara campo a campo y arma la lista "cambios"
  alt fila nueva o hay cambios
    S->>R: [JAVA] saveAndFlush(c) con actualizada_por = actor.usuarioId()
    R->>DB: [SQL] INSERT o UPDATE configuracion_organizacion (el trigger fija updated_at; FK compuesta de actualizada_por)
    S->>AU: [JAVA] registrarAtomico(org, usuario, CONFIGURACION_ORGANIZACION_ACTUALIZADA, configuracion_organizacion, org, "campos:…")
    AU->>DB: [SQL] INSERT eventos_auditoria (misma transacción)
  end
  S-->>C: ConfiguracionResponse
  Note over S,DB: COMMIT al salir del método @Transactional (libera el bloqueo)
  C-->>UI: 200 JSON
  UI->>UI: setQueryData de la clave configuración (sin recargar ni cerrar la sesión)
```

**Datos transportados:**
- **entrada:** `nombreVisible`, `colorPrimario`, `colorSecundario`, `modoInterfaz`, `idioma` y `zonaHoraria`;
- **salida:** `ConfiguracionResponse`;
- **auditoría:** solo los **nombres** de los campos cambiados.

**Persistencia y transacción:**
- una sola transacción (`@Transactional`, nivel de aislamiento por defecto de PostgreSQL, `READ COMMITTED`);
- el bloqueo de la organización se mantiene hasta el `commit`;
- un fallo en la auditoría revierte también la configuración.

**Errores:**

| Código | Causa |
|---|---|
| `400 VALIDACION_FALLIDA` | DTO, nombre o zona inválidos |
| `403 ACCESO_DENEGADO` | Falta el permiso |
| `409 CONFLICTO` | Violación de un CHECK o de una FK (`DataIntegrityViolationException`) |
| `401` | Sin sesión |

## F-03. Subir o reemplazar el logotipo (`POST /api/organizacion/logo`, multipart)

```mermaid
sequenceDiagram
  participant UI as OrganizacionPage → useSubirLogo (FormData con la parte "archivo")
  participant C as OrganizacionController.subirLogo
  participant S as ConfiguracionOrganizacionService.subirLogo
  participant V as LogoValidador
  participant Z as LogoSanitizador
  participant A as LogoAlmacen
  participant OR as OrganizacionRepository
  participant R as ConfiguracionOrganizacionRepository
  participant AU as AuditoriaService
  participant TX as TransactionSynchronizationManager
  participant FS as Disco (INCIDESEC_LOGO_DIR)
  participant DB as PostgreSQL
  UI->>C: [HTTP] POST multipart (más de 11 MB: 413 del contenedor)
  Note over C: @PreAuthorize ORGANIZACION_CONFIGURAR (403)
  C->>C: getSize() > 512 KiB → 413 sin leer los bytes
  C->>S: [JAVA] subirLogo(actor, archivo.getBytes())
  S->>A: [JAVA] configurado() (503 si no)
  S->>V: [JAVA] analizar(original): firma, tamaño y dimensiones (400, 413, 415, 422)
  S->>Z: [JAVA] sanear(original, imagen): recodifica PNG/JPEG o limpia WebP (400, 413, 415, 422)
  S->>V: [JAVA] analizar(saneado)
  S->>OR: [JAVA] bloquear(org)
  S->>R: [JAVA] findById(org) u objeto nuevo
  S->>A: [JAVA] guardar(org, datos, ext)
  A->>FS: [FS] createDirectories, createTempFile .part, write, move ATOMIC_MOVE a {org}/{uuid}.{ext}
  S->>TX: [JAVA] registerSynchronization(afterCompletion)
  S->>R: [JAVA] saveAndFlush(c con asignarLogo(ruta, mime, sha256))
  R->>DB: [SQL] INSERT o UPDATE configuracion_organizacion
  S->>AU: [JAVA] registrarAtomico(LOGO_ORGANIZACION_ACTUALIZADO, "tipo:…,bytes:…")
  AU->>DB: [SQL] INSERT eventos_auditoria
  S-->>C: ConfiguracionResponse(tieneLogo=true, logoVersion=sha256 nuevo)
  alt COMMIT
    TX->>A: [JAVA] afterCompletion(COMMITTED) → borrar(org, anterior)
    A->>FS: [FS] deleteIfExists(archivo anterior)
  else ROLLBACK
    TX->>A: [JAVA] afterCompletion(ROLLED_BACK) → borrar(org, nueva ruta)
    A->>FS: [FS] deleteIfExists(archivo nuevo)
  end
  C-->>UI: 200 JSON
  UI->>UI: setQueryData; el cambio de logoVersion dispara useLogoOrg (F-04)
```

**Seguridad aplicada, en orden:**
1. Autorización.
2. Tamaño antes de leer.
3. Formato por **contenido**.
4. Saneamiento de metadatos y datos anexos.
5. Validación de la **salida**.
6. Nombre de archivo generado por el servidor.
7. Directorio por organización.
8. Escritura atómica.
9. Huella de lo almacenado.
10. Limpieza transaccional.

## F-04. Leer el logotipo (`GET /api/organizacion/logo`)

```mermaid
sequenceDiagram
  participant UI as LogoOrg → useLogoOrg(logoVersion)
  participant C as OrganizacionController.logo
  participant S as ConfiguracionOrganizacionService.leerLogo
  participant R as ConfiguracionOrganizacionRepository
  participant A as LogoAlmacen
  participant FS as Disco
  UI->>C: [HTTP] GET /api/organizacion/logo (fetch con blob: true)
  C->>S: [JAVA] leerLogo(actor)
  S->>R: [JAVA] findById(org) (404 si no hay fila o tieneLogo() es false)
  S->>A: [JAVA] leer(org, ruta)
  A->>A: resolver: patrón, prefijo de la organización y contención (500 si falla)
  A->>FS: [FS] readAllBytes (null si no existe → 404)
  S->>S: mime en la lista blanca y sha256(bytes) = logo_sha256 (si no, 500 LOGO_NO_DISPONIBLE y log.error)
  S-->>C: Logo(bytes, mime, sha256)
  C-->>UI: 200 bytes · Content-Type de la lista blanca · CSP default-src 'none'; sandbox · ETag · no-cache, private · nosniff
  UI->>UI: URL.createObjectURL → blob:; se revoca al salir de la caché
```

## F-05. Retirar el logotipo (`DELETE /api/organizacion/logo`)

```mermaid
sequenceDiagram
  participant UI as OrganizacionPage → useQuitarLogo
  participant C as OrganizacionController.quitarLogo
  participant S as ConfiguracionOrganizacionService.quitarLogo
  participant OR as OrganizacionRepository
  participant R as ConfiguracionOrganizacionRepository
  participant AU as AuditoriaService
  participant A as LogoAlmacen
  UI->>C: [HTTP] DELETE (CORS: preflight que admite DELETE)
  Note over C: @PreAuthorize ORGANIZACION_CONFIGURAR (403)
  C->>S: [JAVA] quitarLogo(actor)
  S->>OR: [JAVA] bloquear(org)
  S->>R: [JAVA] findById(org)
  alt sin fila o sin logotipo
    S-->>C: respuesta actual (idempotente; sin auditoría)
  else con logotipo
    S->>R: [JAVA] saveAndFlush(c.quitarLogo())
    S->>AU: [JAVA] registrarAtomico(LOGO_ORGANIZACION_RETIRADO, null)
    Note over S,A: tras el COMMIT, afterCompletion → LogoAlmacen.borrar(org, anterior)
  end
  C-->>UI: 200 JSON (tieneLogo=false)
```

## F-06. Usos de la tabla desde otros módulos

```mermaid
flowchart LR
  subgraph SEG[seguridad]
    PAS["PoliticaAutenticacionService.zonaDe(org)"]
  end
  subgraph NOT[notificaciones]
    NR["NotificacionRepositorio.destinatario"]
  end
  subgraph INT[integraciones]
    OCR["OrdenCorreoRepositorio.politica / fijarPolitica"]
  end
  COR["ConfiguracionOrganizacionRepository.findById"]
  T[("configuracion_organizacion")]
  PAS -- "[JAVA] (ciclo H-ORG-01)" --> COR --> T
  NR -- "[SQL] LEFT JOIN … idioma" --> T
  OCR -- "[SQL] SELECT liberacion_* / INSERT … ON CONFLICT DO UPDATE" --> T
```

1. **Zona horaria del vencimiento de contraseñas.** `PoliticaAutenticacionService.zonaDe` lee `zona_horaria`, o usa `ZONA_POR_DEFECTO` si no hay fila. Con eso calcula la fecha de vencimiento en la hora local de la organización.
2. **Idioma de los avisos por correo.** `NotificacionRepositorio.destinatario` usa `coalesce(c.idioma, 'es')`.
3. **Política de liberación del correo retenido (V9).** `OrdenCorreoRepositorio.fijarPolitica` hace un `INSERT … ON CONFLICT (organizacion_id) DO UPDATE` solo de `liberacion_correo`, `liberacion_directa_max_puntuacion` y `actualizada_por`.
   - Si no había fila, **la crea** con los demás valores por defecto.
   - Desde ese momento, F-01 devuelve `personalizada=true`, aunque la organización nunca tocó su identidad visual (H-ORG-04).

## F-07. Alta de una organización (fuera de este módulo)

`PlataformaService` (superadministración) y `BootstrapService` (laboratorio) crean la fila de `organizaciones`. **No** crean `configuracion_organizacion`. La organización nueva queda en el caso «sin fila» de F-01 hasta su primera personalización. No hay ninguna llamada Java entre estos servicios y `organizaciones`.

## 2. Resumen de respuestas del módulo

| Código | Código de error | Origen |
|---|---|---|
| 200 | — | Todos los endpoints |
| 400 | `VALIDACION_FALLIDA` | `@Valid`, `normalizarNombre` o la zona horaria |
| 400 | `ARCHIVO_INVALIDO` | `LogoValidador`, `LogoSanitizador` o `getBytes()` |
| 401 | — | Cadena de seguridad, sin sesión |
| 403 | `ACCESO_DENEGADO` | `@PreAuthorize` |
| 404 | `NO_ENCONTRADO` | `leerLogo` |
| 409 | `CONFLICTO` | CHECK o FK de la BD |
| 413 | `ARCHIVO_DEMASIADO_GRANDE` | Controlador, validador, sanitizador o límite multipart |
| 415 | `TIPO_NO_PERMITIDO` | Formato o WebP animado |
| 422 | `DIMENSIONES_NO_PERMITIDAS` | Más de 2048 px |
| 500 | `ALMACENAMIENTO_FALLIDO` o `LOGO_NO_DISPONIBLE` | E/S, ruta inválida o integridad |
| 503 | `ALMACENAMIENTO_NO_CONFIGURADO` | Sin `INCIDESEC_LOGO_DIR` |
