# 04. Arquitectura de seguridad

> Documento transversal. Los hechos de clases y métodos provienen de [02_backend/01](02_backend/01_seguridad_autenticacion.md), [02_backend/03](02_backend/03_integraciones_fuentes_credenciales.md) y [02_backend/02](02_backend/02_organizaciones_plataforma_usuarios.md), que citan el código real; aquí se integran y se distingue **implementado/probado** de **por validar en producción**. No se reproducen secretos ni valores de claves.
> Antecedente ampliado: [`GUIA_COMPLETA_MODULO_SEGURIDAD.md`](../arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md) y [`GUIA_COMPLETA_RBAC_PERMISOS.md`](../arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md).

## 1. Propósito

Describir de punta a punta cómo IncideSec autentica, autoriza, aísla organizaciones, protege secretos y audita, y qué falta validar fuera del laboratorio.

## 2. Mapa de controles

```mermaid
flowchart TD
    N[Navegador] -->|"cookie __Host-incidesec_sid (HttpOnly, SameSite=Strict)<br/>X-XSRF-TOKEN en métodos no seguros"| F["SesionCookieFilter<br/>Origin + CSRF + cookie → autenticación"]
    F --> A["SesionAutenticador.autenticar<br/>valida sesión en BD en cada petición"]
    A --> SC["SecurityConfig<br/>reglas por ruta, @EnableMethodSecurity"]
    SC --> C["Controller @PreAuthorize('hasAuthority(PERM_…)')"]
    C --> S["Service: organización efectiva = la de la sesión"]
    S --> R["Repositorio con organizacion_id explícito"]
    S --> AU["AuditoriaService → eventos_auditoria"]
    COL["Colector (gateway / Wazuh push)"] -->|"X-Incidesec-Api-Key"| CF["ColectorSecurityConfig + AutenticadorColector<br/>cadena /api/ingesta/** independiente"]
    CF --> S
```

Tres cadenas de autenticación independientes: sesión de usuario (`SesionCookieFilter`), sesión de plataforma/SUPERADMIN (`PlataformaSesionFilter`, rutas `/api/plataforma/**` e `/api/invitaciones/**`, cookie propia) y colector máquina-a-máquina (`/api/ingesta/**`, autoridad única `COLECTOR_INGESTA`).

## 3. Autenticación por dominio y contraseñas

- **Login**: `POST /api/auth/login` → `AuthService.login`. El usuario se identifica dentro de una organización (dominio); la organización efectiva de ahí en adelante sale de la sesión.
- **Contraseñas**: BCrypt (fuerza 12; menor solo con perfil `test`), `SecurityConfig.passwordEncoder`. `PoliticaPassword`: mínimo del sistema 15 caracteres, máximo 72 bytes UTF-8 (se rechaza en vez de truncar), reglas por organización, historial en `historial_contrasenas`, rotación por `PoliticaVencimiento`. Un usuario nuevo nace con cambio obligatorio.
- **Anti enumeración y tiempos**: un único error público para organización/usuario inexistente, clave incorrecta o usuario inactivo; BCrypt se ejecuta siempre (hash ficticio).
- **Límites** (`LimitadorLogin`, memoria de una instancia): 5 intentos por cuenta+IP, 30 por cuenta global, 100 por IP+org, ventana 15 min → 429 `DEMASIADOS_INTENTOS`.

```mermaid
sequenceDiagram
    participant B as Navegador
    participant AC as AuthController
    participant AS as AuthService
    participant L as LimitadorLogin
    participant M as MfaService
    participant E as EmisorSesion
    participant DB as PostgreSQL
    B->>AC: POST /api/auth/login (LoginRequest)
    AC->>AS: login(request, ip)
    AS->>L: reservarTodos (3 cupos)
    AS->>DB: organizaciones, usuarios
    AS->>AS: BCrypt (siempre)
    alt MFA exigida y factor activo
        AS->>M: iniciarLogin
        M->>DB: desafios_verificacion
        AS-->>B: desafío MFA
        B->>AC: POST /api/auth/mfa/verificar
        AC->>M: verificar
    end
    AS->>E: emitir(org, usuario)
    E->>DB: sesiones (solo SHA-256 del token) + eventos_auditoria LOGIN_EXITOSO
    E-->>B: Set-Cookie sesión + XSRF-TOKEN
```

(El controlador exacto y sus nombres están verificados en [02_backend/01 §4–§6](02_backend/01_seguridad_autenticacion.md).)

## 4. Sesiones, cookies, CSRF y CORS

- **Sesión opaca**: token de 32 bytes aleatorios en base64url (`TokenService`); en BD solo su SHA-256. `SesionAutenticador.autenticar` valida hash, revocación, inactividad (1800 s) y techo absoluto (480 min) **en cada petición**. Ver [`SeguridadProperties`](02_backend/01_seguridad_autenticacion.md).
- **Cookie**: `__Host-incidesec_sid`, `HttpOnly`, `SameSite=Strict`, `Path=/`, sin `Domain`, `Secure` salvo modo local (`SesionCookies.validar` lo comprueba al arrancar). El frontend nunca ve el token.
- **CSRF**: token = `base64url(SHA-256("incidesec-csrf|" + tokenDeSesion))`, comparado en tiempo constante; más verificación de `Origin`/`Referer` en lista blanca (`ProteccionCsrf`). El CSRF de Spring está deshabilitado a propósito porque lo sustituye `SesionCookieFilter`.
- **CORS**: solo orígenes `https://dominio` o `http://localhost|127.0.0.1`, sin comodines. Hallazgo registrado: las cabeceras permitidas no incluyen `X-Incidesec-Plataforma` (solo afectaría a peticiones entre orígenes; no probado). En staging el origen es único (Caddy), por lo que no aplica.
- **Rotación y revocación**: `RotadorSesion` tras cambio de contraseña; `SesionService.revocar*`.

## 5. MFA (TOTP y OTP por correo)

`MfaService` + `Totp` (RFC 6238) + `MfaCripto` (AES-256-GCM del secreto TOTP con AAD `factorId:usuarioId`; HMAC-SHA256 con `INCIDESEC_MFA_SECRET` para códigos de correo y recuperación; 10 códigos de recuperación de un solo uso). Anti-reutilización TOTP, límites por IP y por usuario, desafío invalidado si cambia la contraseña. `MfaDisponibilidad` es la única fuente de qué métodos existen; **ambos apagados por defecto**. `GuardiaTotpLaboratorio` limita TOTP al perfil `test`; `VerificacionSmtp` valida el SMTP real al arrancar. **Estado**: implementado y probado en laboratorio; **no habilitado ni decidido para producción** (bloqueante 6 de la matriz Go/No-Go, ver [11](11_DESPLIEGUE_Y_OPERACION.md)).

## 6. RBAC e identificación de organización (tenant)

- Permisos como constantes en `Permisos` y autoridades `PERM_<codigo>`; los controladores usan `@PreAuthorize("hasAuthority('PERM_…')")`. Una contraseña vencida deja solo `CAMBIO_PASSWORD_PENDIENTE`; MFA obligatoria sin factor deja solo `MFA_INSCRIPCION_PENDIENTE` (todo `@PreAuthorize` responde 403).
- **Tenant**: `UsuarioAutenticado(usuarioId, organizacionId, …)` se construye desde la sesión validada; ningún DTO de entrada aporta `organizacionId`. Las consultas incluyen `organizacion_id` explícito; un recurso ajeno responde 404 (`ApiException.noEncontrado`), no 403, para no revelar existencia.
- **Evidencia de aislamiento (nombres de pruebas)**: `IncidentesIT`, `EvidenciasIT`, `AgentesIT`, `RiesgosIT`, `SenalesIT`, `FuentesIT`, `ChatIT`, `NotificacionesIT`, `MultiempresaWazuhIT`, según la matriz Go/No-Go; no se re-ejecutaron en esta tarea.
- **SUPERADMIN**: cadena y cookie propias, MFA en cada sesión; ver [02_backend/02](02_backend/02_organizaciones_plataforma_usuarios.md).
- Reglas anti-escalada en administración (`exigirPuedeAsignar`, `exigirOtroAdminActivo`, reautenticación para restablecer MFA).

## 7. Credenciales técnicas, cifrado y secretos

- **Clave de API del colector** (entrada): `isc_<id>.<secreto 43 chars>`; en BD solo SHA-256 del secreto (`credenciales_fuente`); comparación en tiempo constante; el secreto completo se muestra una sola vez; máximo 2 vigentes; crear/rotar/revocar exigen reautenticación.
- **Credenciales salientes** (usuario/secreto con los que IncideSec consulta Wazuh): `CifradoCredenciales` AES-256-GCM, nonce de 12 bytes, etiqueta de 128 bits, **AAD = `organizacion|fuente|propósito|instancia|versión`** (copiar el dato cifrado a otro contexto lo vuelve ilegible). Clave maestra V7 de 32 bytes por `INCIDESEC_CREDENCIALES_CLAVE` o `…_CLAVE_ARCHIVO`; anteriores en `…_CLAVES_ANTERIORES` solo para descifrar. Sin clave: 503, no se cae a texto claro. Una credencial revocada o ilegible no cae a la referencia del operador.
- **SMTP**: se configura por variables de entorno de la sesión; los relajamientos TLS solo contra loopback (`GuardiaSmtpRelajado`).
- **Reglas**: secretos solo por variables de entorno de sesión (DPAPI en el portátil), nunca versionados ni en logs; `FugasDeSecretosTest` y `ClavesSecretas` (redacta campos con nombre de secreto en señales); `.gitleaks.toml` en CI preparado.
- **Anti-SSRF** en conexiones salientes: `DestinoSaliente` (solo https, puertos en lista, todas las IP resueltas públicas, sin redirecciones) y `ClienteHttpsFijado` (IP fijada contra DNS rebinding, verificación de certificado, TLS 1.2/1.3, límites de tamaño y tiempo); `OperacionesWazuh` limita a una lista cerrada de operaciones de lectura.

## 8. Límites de frecuencia

Login (arriba), MFA (5 intentos, 3 reenvíos, 30 s entre reenvíos), colector (120 peticiones/minuto por credencial, 20 fallos/minuto por IP), LLM (según la matriz: 2 concurrentes, 20 cada 10 minutos). **Todos en memoria y por instancia**: con varias réplicas se multiplican y se pierden al reiniciar (limitación declarada en el código y en la matriz, fila 10).

## 9. Auditoría

`AuditoriaService.registrar` (transacción `REQUIRES_NEW`: un rollback del llamador no borra el evento) y `registrarAtomico` (participa en la transacción del llamador); detalle estructurado en JSONB con validación de caracteres; `AuditoriaConsultaService` filtra por organización del actor (`GET /api/admin/auditoria`, `AUDITORIA_LEER`). La tabla `eventos_auditoria` es inmutable por trigger según la matriz Go/No-Go (fila 11; verificar en [05_BASE_DE_DATOS](05_BASE_DE_DATOS.md)). Sin política de retención definida.

## 10. Seguridad de Nexo, adjuntos y gateway

- **Nexo**: contexto autorizado, delimitado y redactado (`Redactor`); ver [09_NEXO](09_NEXO.md) para prompt injection y límites.
- **Adjuntos**: almacén privado con validación de tipo y tamaño y descarga autorizada (`EvidenciaValidador`, `EvidenciaAlmacen`); ver [02_backend/05](02_backend/05_incidentes_evidencias_acciones.md). El comentario de `EvidenciaController` menciona `nosniff` pero el método no fija esa cabecera (registrado por el agente de incidentes, sin cerrar).
- **Gateway/colector**: `ColectorSecurityConfig` rechaza `OPTIONS`, exige `Content-Length` (411), tope de 2 MiB (413); la organización y la fuente salen de la credencial, nunca del cuerpo. Detalle y riesgos en [07_GATEWAY_SMTP](07_GATEWAY_SMTP.md).
- **Errores**: `GlobalExceptionHandler` con `{codigo, mensaje, timestamp, correlacion}`, sin trazas ni SQL.

## 11. Implementado/probado frente a pendiente de validar en producción

| Control | Estado en código | Por validar fuera del laboratorio |
|---|---|---|
| Sesión opaca, cookie, CSRF, Origin | Implementado y probado (`SesionCookieIT`, `SesionesIT`) | Cookie `__Host-` bajo HTTPS real (Caddy nunca ejecutado) |
| RBAC y aislamiento | Implementado y probado (varias `*IT`) | Auditoría independiente con datos de dos organizaciones reales |
| MFA | Implementado, apagado por defecto. TOTP solo en `test`, o en `staging` con `totp-autorizado-staging=true`, cookie `Secure` y sin modo local (`GuardiaTotpLaboratorio`, 3/3 unitarias; arranque del JAR con TOTP autorizado en base temporal, 2026-11-16) | Decisión y habilitación en producción; SMTP real; TOTP del SUPERADMIN con teléfono real NO EJECUTADO; demo publicada NO EJECUTADA (D-SEC-MFA-STAGING) |
| Cifrado de credenciales V7 | Implementado y probado | Respaldo de la clave; disparador de `recifrarPendientes()` (hoy solo en una prueba) |
| Límites de frecuencia | Implementado en memoria | Límite compartido para varias réplicas |
| Auditoría | Implementado | Retención, secuencia con varias réplicas |
| Cabeceras de seguridad (Caddy) | Definidas en `Caddyfile` | `curl -I` en un servidor real |

## 12. Pruebas, limitaciones y próximos pasos

Pruebas: ver las clases citadas en cada sección y el informe de [`docs/pruebas/`](../pruebas/). Limitaciones: hallazgo CORS de plataforma, comentarios obsoletos en `PlataformaConfig` (V6 figura como "propuesta, NO aplicada" aunque `CLAUDE.md` la registra aplicada en `Incidesec_test` desde 2026-11-13), `recifrarPendientes` sin disparador. Próximos pasos: cerrar los bloqueantes de [11](11_DESPLIEGUE_Y_OPERACION.md) y actualizar esta página cuando cambie el flujo de autenticación.
