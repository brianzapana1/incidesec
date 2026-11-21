# 01_SEGURIDAD — Mapa de dependencias

Este documento reconstruye las conexiones **reales** entre clases a partir de los constructores, los imports y las llamadas leídas en el código (HEAD `2fd509b`, 2026-11-19).

El recorrido «Frontend → HTTP → Filtros → Controller → Service → Repository → PostgreSQL» sirve solo como guía. Donde el código no lo sigue, se indica. Las rutas de clase son relativas a `backend/src/main/java/com/incidesec/backend/`.

## 1. Cómo obtiene Spring cada componente (inyección de dependencias)

**Inyección de dependencias:** una clase no crea sus colaboradores con `new`; los declara como parámetros del constructor. Spring crea los objetos (**beans**) al arrancar y entrega las instancias que correspondan.

En este módulo, todas las clases anotadas (`@Component`, `@Service`, `@Repository`, `@Configuration`, `@RestController`) usan **inyección por constructor** con campos `final`. No hay `@Autowired` sobre campos. La única excepción es `SmtpMfaMailer`, que marca con `@Autowired` cuál de sus tres constructores debe usar Spring.

| Quién solicita | Qué recibe | Cómo lo proporciona Spring |
|---|---|---|
| `SecurityConfig.filtros(HttpSecurity, SesionAutenticador, SesionCookies, SeguridadProperties, ObjectProvider<PlataformaSesionFilter>)` | Parámetros de un método `@Bean` | Spring resuelve cada parámetro por tipo al crear el bean `SecurityFilterChain`. `ObjectProvider` permite que el bean de plataforma **no exista** (`getIfAvailable()` devuelve `null`). |
| `SesionCookieFilter` | `SesionAutenticador`, `SesionCookies`, `SeguridadProperties` | **No los obtiene Spring directamente.** `SecurityConfig` lo crea con `new SesionCookieFilter(autenticador, cookies, props)` (`SecurityConfig.java:79`). La Javadoc de `SesionCookieFilter.java:22` explica el motivo: si fuera un bean, Spring Boot lo registraría también como filtro de servlet y se ejecutaría dos veces. |
| `SesionAutenticador` | 3 repositorios, `SesionService`, `PoliticaAutenticacionService`, `MfaService` | Inyección por constructor (`SesionAutenticador.java:42`). |
| `AuthService` | 10 colaboradores | Inyección por constructor. Además, en su constructor calcula `hashFicticio = encoder.encode(UUID)` una sola vez. |
| `SeguridadProperties` | Valores de `incidesec.*` | Lo enlaza `@EnableConfigurationProperties(SeguridadProperties.class)` en `SecurityConfig.java:41`. |
| Controladores | `UsuarioAutenticado` (parámetro de método) | **No es un bean.** `@AuthenticationPrincipal` extrae `Authentication.getPrincipal()` del `SecurityContextHolder` que rellenó el filtro. |

**Ciclos de beans (en tiempo de ejecución):** no hay. Cadena de colaboradores:

```text
SesionAutenticador → MfaService → EmisorSesion → SesionService → SesionRepository
```

`MfaService` no depende de `SesionAutenticador`, ni `PoliticaAutenticacionService` de `MfaService`; la única mención de `MfaService` en `PoliticaAutenticacionService` es un comentario de la línea 57. Los ciclos que existen son entre **paquetes** (en compilación), descritos en §5.

## 2. Diagrama de dependencias entre clases (núcleo de autenticación)

```mermaid
flowchart LR
    SCfg[config.SecurityConfig] -->|new| SCF[seguridad.SesionCookieFilter]
    SCfg -->|parametro @Bean| SA[seguridad.SesionAutenticador]
    SCfg -->|parametro @Bean| CK[seguridad.SesionCookies]
    SCfg -.->|ObjectProvider opcional| PSF[plataforma.web.PlataformaSesionFilter]
    SCF --> CSRF[seguridad.ProteccionCsrf estatico]
    SCF --> TS[servicio.TokenService estatico]
    SCF --> CK
    SCF --> SA
    SA --> SR[repositorio.SesionRepository]
    SA --> UR[repositorio.UsuarioRepository]
    SA --> OR[repositorio.OrganizacionRepository]
    SA --> SS[servicio.SesionService]
    SA --> PAS[servicio.PoliticaAutenticacionService]
    SA --> MS[mfa.MfaService]
    SA --> TS
    PAS --> PAR[repositorio.PoliticaAutenticacionRepository]
    PAS --> COR[organizaciones.repositorio.ConfiguracionOrganizacionRepository]
    MS --> FMR[mfa.FactorMfaRepositorio]
    MS --> PAS
    SS --> SR
    SS --> TS
    CK --> CSRF
    AC[web.AuthController] --> AS[servicio.AuthService]
    AC --> CPS[servicio.CambioPasswordService]
    AC --> CK
    AS --> LL[servicio.LimitadorLogin]
    AS --> MS
    AS --> ES[servicio.EmisorSesion]
    AS --> AUD[servicio.AuditoriaService]
    AS --> SS
    ES --> UR
    ES --> SR
    ES --> AUD
    MC[web.MfaController] --> MS
    MC --> CK
    MS --> ES
    MS --> ROT[seguridad.RotadorSesion]
    CPS --> ROT
    ROT --> SS
    ROT --> CK
```

Las flechas sólidas son campos inyectados o instanciados; las punteadas, dependencias opcionales. «estatico» significa que la clase se usa por métodos `static`, sin inyección.

## 3. Conexiones importantes, una por una

Formato fijo:
1. origen (archivo, clase y método);
2. destino;
3. motivo;
4. datos;
5. retorno;
6. errores;
7. efectos;
8. controles.

### C1. `SecurityConfig.filtros` → `SesionCookieFilter` (constructor)

1. `seguridad/config/SecurityConfig.java`, `SecurityConfig.filtros`, línea 79: `.addFilterBefore(new SesionCookieFilter(autenticador, cookies, props), AuthorizationFilter.class)`.
2. `seguridad/seguridad/SesionCookieFilter.java`, constructor `SesionCookieFilter(...)`, líneas 31–36.
3. Insertar el filtro propio en la cadena, **antes** de que Spring decida la autorización.
4. El autenticador, las cookies y las propiedades. El constructor copia `bearerHabilitado` y normaliza la lista de orígenes (`trim`).
5. Una instancia del filtro, que queda en la cadena.
6. Ninguno en tiempo de ejecución. Si el bean de propiedades fuera inválido, el arranque ya habría fallado antes, en `SesionCookies.validar` o en `validarOrigenes`.
7. Desde entonces, toda petición de esta cadena pasa por el filtro.
8. Posición relativa a `AuthorizationFilter`. La cadena no tiene `securityMatcher`, así que cubre todas las rutas que no capture la cadena `@Order(1)` de `/api/ingesta/**` (`integraciones/config/ColectorSecurityConfig.java:69–71`).

### C2. `SesionCookieFilter.doFilterInternal` → `ProteccionCsrf.metodoSeguro / origenPermitido / valido`

1. `SesionCookieFilter.java:56–64`.
2. `seguridad/seguridad/ProteccionCsrf.java`, métodos estáticos (líneas 30, 49 y 43).
3. Evitar el CSRF: una página ajena no debe lograr que el navegador ejecute una operación con la cookie de la víctima.
4. Datos que recibe:
   - el método HTTP;
   - las cabeceras `Origin` y `Referer`;
   - la lista de orígenes;
   - la cabecera `X-XSRF-TOKEN`;
   - el token de sesión leído de la cookie.
5. Booleanos.
6. No lanza excepciones. Un `Referer` mal formado lo captura `origenPermitido` (`IllegalArgumentException` → `false`).
7. Si falla, el filtro escribe un 403 (`SecurityConfig.escribir`) y **corta la cadena** (`return`, sin `chain.doFilter`).
8. Comparación exacta contra la lista blanca y comparación del token en tiempo constante (`MessageDigest.isEqual`).

### C3. `SesionCookieFilter.doFilterInternal` → `SesionCookies.leer`

1. `SesionCookieFilter.java:51`.
2. `SesionCookies.leer(HttpServletRequest)`, líneas 89–96.
3. Obtener el valor de la cookie de sesión, que se llama `__Host-incidesec_sid` o `incidesec_sid` en modo local.
4. La petición.
5. `Optional<String>`: vacío si no hay cookies, si ninguna se llama igual o si el valor es vacío.
6. Ninguno.
7. Ninguno.
8. Compara el nombre exacto (`equals`), así que una cookie con otro nombre se ignora.

### C4. `SesionCookieFilter.doFilterInternal` → `SesionAutenticador.autenticar`

1. `SesionCookieFilter.java:67–74`.
2. `seguridad/seguridad/SesionAutenticador.java`, `autenticar(String token)`, líneas 52–77.
3. Convertir el token en identidad y permisos.
4. El token. Solo se llama si la ruta **no** es pública y `TokenService.formaValida(token)` es verdadero.
5. `Optional<SesionAuthentication>`. Si está presente, el filtro crea un contexto vacío, le asigna la autenticación, lo instala en `SecurityContextHolder` y marca el atributo `ATTR_VIA_COOKIE`.
6. Vacío significa petición anónima: `AuthorizationFilter` invocará el `AuthenticationEntryPoint` → 401 `NO_AUTENTICADO`.
7. Puede escribir en la base: renueva `expira_at` mediante C6.
8. Todos los de C5 a C9.

### C5. `SesionAutenticador.autenticar` → `SesionRepository.findByTokenHash` y `Sesion.estaActiva`

1. `SesionAutenticador.java:56–59`.
2. `repositorio/SesionRepository.java:19` (consulta derivada) y `entidad/Sesion.java:68`.
3. Localizar la sesión sin guardar el token en claro.
4. `TokenService.hash(token)`: SHA-256 en hexadecimal, 64 caracteres.
5. `Optional<Sesion>`.
6. Si no hay fila, devuelve vacío.
7. Un `SELECT` sobre `sesiones` por `token_hash`. La columna tiene la restricción `sesiones_token_hash_key UNIQUE` en `01_ESQUEMA_COMPLETO.sql:1916`, así que hay como mucho una fila.
8. `estaActiva` exige `revocada_at IS NULL` y `expira_at > ahora`. Además se exige que el techo `SesionService.techoAbsoluto(creada_at)` siga en el futuro.

### C6. `SesionAutenticador.autenticar` → `SesionService.renovarSiHaceFalta` → `SesionRepository.extender`

1. `SesionAutenticador.java:66`.
2. `servicio/SesionService.java:69–76` y `SesionRepository.java:30–32`.
3. Hacer **deslizante** la inactividad: si la sesión se usa, su expiración avanza.
4. La sesión, la organización, el techo y el instante actual.
5. `void`.
6. Las excepciones de la base se propagarían hasta el filtro, fuera del `GlobalExceptionHandler`. No hay `try` aquí: PENDIENTE DE VERIFICAR qué respuesta ve el cliente en ese caso.
7. `UPDATE sesiones SET expira_at = :nueva WHERE id = :id AND organizacion_id = :org AND revocada_at IS NULL AND expira_at < :nueva`. Solo ocurre cuando queda menos de la mitad de la ventana (900 s con los valores por defecto). Tiene `@Transactional` propio: la llamada atraviesa el proxy de Spring porque viene de **otro** bean.
8. La condición `revocada_at IS NULL` impide reactivar una sesión revocada; `expira_at < :nueva` impide retroceder la expiración.

### C7. `SesionAutenticador.autenticar` → `UsuarioRepository.findByIdAndOrganizacionIdAndDeletedAtIsNull` y `OrganizacionRepository.findByIdAndDeletedAtIsNull`

1. `SesionAutenticador.java:62` y `:64`.
2. `UsuarioRepository.java:22` y `OrganizacionRepository` (método derivado).
3. Que una cuenta desactivada, una cuenta borrada o una organización inactiva dejen de entrar **de inmediato**, aunque la cookie siga siendo válida.
4. El `usuarioId` y el `organizacionId` **de la fila de sesión**, nunca del cliente.
5. `Optional`, filtrado con `Usuario::estaVigente` y `Organizacion::estaVigente` (`activo && deletedAt == null`).
6. Si alguno está vacío, devuelve vacío y la respuesta es 401.
7. Dos `SELECT`.
8. Aislamiento: el usuario se busca **por id y organización**.

### C8. `SesionAutenticador.autenticar` → `PoliticaAutenticacionService.estadoPassword` → `ConfiguracionOrganizacionRepository.findById`

1. `SesionAutenticador.java:70`.
2. `servicio/PoliticaAutenticacionService.java:225–240` (`estadoPassword`, `efectiva` y `zonaDe`).
3. Decidir en **cada** petición si la contraseña venció o si el cambio es obligatorio.
4. El `Usuario` y el instante actual.
5. `EstadoPassword(cambioRequerido, venceEn)`.
6. Una zona horaria inválida (`DateTimeException`) se sustituye por `America/La_Paz`. No hay excepción hacia afuera.
7. Hasta dos `SELECT`:
   - `politicas_autenticacion`, por clave primaria (si no hay fila, se usa la política virtual);
   - `configuracion_organizacion`, solo si la rotación está habilitada.
8. Si `cambioRequerido` es verdadero, la única autoridad será `CAMBIO_PASSWORD_PENDIENTE`. **Esta llamada es el origen del ciclo `seguridad → organizaciones`** (§5).

### C9. `SesionAutenticador.autenticar` → `MfaService.inscripcionRequerida` y `UsuarioRepository.permisosDe`

1. `SesionAutenticador.java:72–74`.
2. `mfa/MfaService.java:132–143` y `UsuarioRepository.java:27–34`.
3. Calcular las autoridades: o la restricción por MFA obligatorio o los permisos efectivos.
4. El `Usuario`; la organización y el usuario.
5. Un booleano y `List<String>` de códigos. Cada código se convierte en `SimpleGrantedAuthority("PERM_" + código)`.
6. Ninguno controlado.
7. `inscripcionRequerida` sale sin consultar la base si `disp.alguno()` es falso, que es el valor por defecto. En otro caso lee la política y los factores. `permisosDe` es SQL nativo:

   ```sql
   SELECT DISTINCT p.codigo FROM usuario_roles ur
     JOIN roles r ON r.organizacion_id = ur.organizacion_id AND r.id = ur.rol_id AND r.deleted_at IS NULL
     JOIN rol_permisos rp ON rp.organizacion_id = ur.organizacion_id AND rp.rol_id = ur.rol_id
     JOIN permisos p ON p.id = rp.permiso_id
    WHERE ur.organizacion_id = :org AND ur.usuario_id = :usuario
   ```

8. Los JOIN fuerzan la misma organización y excluyen los roles borrados lógicamente.

### C10. `AuthController.login` → `AuthService.login` → `SesionCookies.responder`

1. `seguridad/web/AuthController.java:54–58`.
2. `servicio/AuthService.java:62–118` y `SesionCookies.java:114–118`.
3. Autenticar con las credenciales y, si procede, emitir las cookies.
4. Un `LoginRequest` validado con `@Valid`: dominio **u** `organizacionId`, correo y contraseña. Además, la IP (`getRemoteAddr()`) y la cabecera opcional `X-Incidesec-Token-Mode`.
5. `LoginResponse`. Con sesión: `mfaRequerido=false` y `accessToken=null`. Con MFA: `mfaRequerido=true` y `desafioId`.
6. 429 `DEMASIADOS_INTENTOS` con `Retry-After` (`ApiException` → `GlobalExceptionHandler.negocio`); 401 `CREDENCIALES_INVALIDAS`; 503 `MFA_FACTOR_NO_DISPONIBLE`. Si la validación falla, 400 `VALIDACION_FALLIDA` (solo nombres de campo).
7. Efectos:
   - contadores en memoria;
   - auditoría `LOGIN_FALLIDO`, `LOGIN_EXITOSO` o `MFA_DESAFIO_CREADO`;
   - `INSERT` en `sesiones`;
   - dos `Set-Cookie`.
8. `Origin` obligatorio, porque la ruta es pública (C2); BCrypt siempre; error uniforme. Detalle completo en `03_FLUJOS_COMPLETOS.md` §1.

### C11. `AuthService.login` → `LimitadorLogin.reservarTodos`

1. `AuthService.java:82–89`.
2. `servicio/LimitadorLogin.java:73–84`.
3. Limitar la fuerza bruta **antes** del BCrypt, que es costoso.
4. Tres `Cupo`:
   - IP + organización, con un máximo de 100;
   - cuenta + IP, con 5;
   - cuenta global, con 30.

   Las claves son hashes SHA-256 de la combinación, así que el mapa no guarda correos ni IP en claro.
5. Segundos de espera; 0 si se concede.
6. Si alguno está agotado, se **devuelven** los cupos ya reservados y se informa la espera.
7. Modifica el `ConcurrentHashMap` de esta instancia.
8. Atomicidad por clave (`compute`). Es todo o nada entre claves.

### C12. `AuthService.login` → `MfaService.iniciarLogin` o `EmisorSesion.emitir`

1. `AuthService.java:117`.
2. `MfaService.java:145–176` y `servicio/EmisorSesion.java:41–56`.
3. Decidir si hace falta un segundo factor. Si no, crear la sesión.
4. La `Organizacion` y el `Usuario` ya verificados.
5. `Optional<LoginResponse>` (desafío) o `ResultadoLogin` (sesión con token).
6. En `emitir`: si la fila del usuario ya no es vigente, o si su hash de contraseña cambió mientras tanto, 401 `CREDENCIALES_INVALIDAS`.
7. En `emitir`:
   - `SELECT … FOR UPDATE` sobre `usuarios` (`UsuarioRepository.bloquear`, `PESSIMISTIC_WRITE`);
   - `INSERT` en `sesiones`;
   - auditoría en una transacción `REQUIRES_NEW`.
8. La serialización contra `CambioPasswordService`, que bloquea la misma fila (D101).

### C13. `AuthController.logout` → `AuthService.logout` → `SesionService.revocar` → `SesionRepository.revocar`; después, `SesionCookies.borrar`

1. `AuthController.java:68–73` y `AuthService.java:140–143`.
2. `SesionService.java:78–81` y `SesionRepository.java:26–28`.
3. Invalidar la sesión en el servidor, no solo en el navegador.
4. El `sesionId` y el `organizacionId` del principal.
5. Filas afectadas (`int`), que `AuthService` ignora.
6. Si la auditoría falla, no se revierte el logout: la revocación ya se confirmó en su propia transacción.
7. `UPDATE sesiones SET revocada_at = :ahora WHERE id=:id AND organizacion_id=:org AND revocada_at IS NULL`. Después, dos `Set-Cookie` con `Max-Age=0`.
8. La ruta exige estar autenticado (`SecurityConfig.java:71`) y pasar el CSRF (C2).

### C14. `CambioPasswordService.cambiar` y `MfaService` → `RotadorSesion.rotar` → `SesionService.rotar` → `SesionRepository.rotar` → `SesionCookies.emitir`

1. `CambioPasswordService.java:76` (después de la transacción) y `MfaService.java:339` (`confirmarTotp`), `:403` (`confirmarCorreo`), `:433` (`regenerarCodigos`) y `:469` (`revocar`).
2. `seguridad/seguridad/RotadorSesion.java:27–32`; `SesionService.java:52–60`; `SesionRepository.java:21–24`.
3. Cambiar el identificador tras un evento sensible, para que un valor capturado antes deje de servir.
4. `UsuarioAutenticado`, del que se usan `sesionId` y `organizacionId`.
5. `Optional<TokenRotado>(token, maxAgeSegundos)`.
6. Vacío si la sesión ya no está activa o si otra petición rotó antes: 0 filas actualizadas, *compare-and-set*.
7. `UPDATE sesiones SET token_hash=:nuevo WHERE id=:id AND organizacion_id=:org AND revocada_at IS NULL AND token_hash=:anterior`, y cookies nuevas en la respuesta en curso (`RequestContextHolder`).
8. Solo si `ATTR_VIA_COOKIE` es verdadero: el modo Bearer de laboratorio no rota.

### C15. `MfaController.verificar` → `MfaService.verificar` → `EmisorSesion.emitir` → `SesionCookies.responder`

1. `web/MfaController.java:64–67`.
2. `MfaService.java:178–239`.
3. Completar el login cuando el usuario tiene un segundo factor.
4. El `desafioId`, el código y la IP.
5. `ResultadoLogin` con token.
6. 401 `MFA_INVALIDO`, con el mismo error para todas las causas (Javadoc de `MfaService.java:45`), y 429 si se superan los límites.
7. Intento registrado, desafío consumido, auditoría `MFA_VERIFICADO` y sesión creada.
8. Límites por IP y por usuario; anti-reuso de TOTP; invalidación si la contraseña cambió después del desafío.

### C16. Otros módulos → `UsuarioAutenticado`, `ApiException`, `AuditoriaService`

1. Por ejemplo, `incidentes/web/IncidenteController` y `incidentes/servicio/IncidenteService` (46 archivos usan `UsuarioAutenticado`).
2. `seguridad/seguridad/UsuarioAutenticado.java`; `seguridad/web/ApiException.java`; `seguridad/servicio/AuditoriaService.java`.
3. Saber quién actúa y de qué organización, sin que el cliente lo diga, y responder errores con un formato común.
4. El principal llega como parámetro del controlador (`@AuthenticationPrincipal`) y se pasa al servicio.
5. —
6. `ApiException` se convierte en JSON en `GlobalExceptionHandler.negocio`.
7. Las filas de auditoría.
8. Es el mecanismo de aislamiento: los servicios filtran por `actor.organizacionId()`.

### C17. `SecurityConfig.filtros` → `plataforma.web.PlataformaSesionFilter` (opcional)

1. `SecurityConfig.java:50, 54, 68–69, 80`.
2. `plataforma/web/PlataformaSesionFilter.java` (constante `AUTORIDAD = "PLATAFORMA_SUPERADMIN"`). El bean lo crea `plataforma/PlataformaConfig.java:84–86` y desactiva su registro como filtro de servlet en las líneas 97–101.
3. Permitir el plano de superadministración con su propia sesión, separada de la de organización.
4. —
5. Si el bean existe, se añade antes de `AuthorizationFilter` y `/api/plataforma/**` exige la autoridad `PLATAFORMA_SUPERADMIN`. Si no existe, `!conPlataforma` concede el acceso y la ruta, sin controlador, responde 404 (comentario de la línea 53).
6. —
7. —
8. `SesionCookieFilter.shouldNotFilter` excluye `/api/plataforma/` e `/api/invitaciones/`. Una sesión de organización no puede actuar en el plano de plataforma, y una sesión de plataforma (`UsernamePasswordAuthenticationToken`) no cumple `decision()` (que exige `instanceof SesionAuthentication`) en las rutas de organización.

## 4. Diagrama de secuencia: petición autenticada con escritura

```mermaid
sequenceDiagram
    autonumber
    participant F as SesionCookieFilter
    participant P as ProteccionCsrf
    participant K as SesionCookies
    participant A as SesionAutenticador
    participant SR as SesionRepository
    participant SS as SesionService
    participant UR as UsuarioRepository
    participant OR as OrganizacionRepository
    participant PA as PoliticaAutenticacionService
    participant M as MfaService
    F->>K: leer(req)
    K-->>F: Optional token
    F->>P: metodoSeguro("PATCH") = false
    F->>P: origenPermitido(Origin, Referer, origenes)
    F->>P: valido(X-XSRF-TOKEN, token)
    F->>A: autenticar(token)
    A->>SR: findByTokenHash(sha256(token))
    A->>SS: techoAbsoluto(creadaAt)
    A->>UR: findByIdAndOrganizacionIdAndDeletedAtIsNull
    A->>OR: findByIdAndDeletedAtIsNull
    A->>SS: renovarSiHaceFalta(...)
    SS->>SR: extender(...) solo si queda < 50% de la ventana
    A->>PA: estadoPassword(usuario, ahora)
    A->>M: inscripcionRequerida(usuario)
    A->>UR: permisosDe(org, usuario)
    A-->>F: SesionAuthentication
```

## 5. Dependencias circulares entre paquetes

### 5.1 `seguridad ↔ organizaciones` (ya identificado en la fase 1)

| Sentido | Clase y método de origen | Destino | Motivo observable |
|---|---|---|---|
| seguridad → organizaciones | `seguridad/servicio/PoliticaAutenticacionService.zonaDe(UUID)` (`:234–240`), llamado desde `estadoPassword` | `organizaciones/repositorio/ConfiguracionOrganizacionRepository.findById` → `ConfiguracionOrganizacion.getZonaHoraria()` | El vencimiento de contraseñas se calcula en el calendario **local** de la organización (`PoliticaVencimiento`), y la zona horaria es un dato de configuración visible que pertenece a `organizaciones`. |
| organizaciones → seguridad | `organizaciones/servicio/ConfiguracionOrganizacionService` (constructor, `:48`; `organizaciones.bloquear(org)` en `:66`) | `seguridad/repositorio/OrganizacionRepository.bloquear` | Serializa las escrituras de configuración con el mismo bloqueo de fila que usan los cambios de administradores. |
| organizaciones → seguridad | `ConfiguracionOrganizacionService`, `OrganizacionController` | `UsuarioAutenticado`, `AuditoriaService` | Principal y auditoría comunes. |
| organizaciones → seguridad | `LogoAlmacen`, `LogoSanitizador`, `LogoValidador`, `ConfiguracionOrganizacionService` | `seguridad/web/ApiException` | Formato de error común. |

**Consecuencia.** Ninguno de los dos paquetes se puede compilar, probar ni extraer por separado sin el otro. En tiempo de ejecución no causa problemas: Spring no tiene un ciclo de beans, porque `ConfiguracionOrganizacionRepository` no depende de nada de `seguridad`. No se refactorizó.

### 5.2 `seguridad ↔ plataforma` (**discrepancia**: la fase 1 no lo registró)

| Sentido | Origen | Destino | Motivo observable |
|---|---|---|---|
| seguridad → plataforma | `SecurityConfig.filtros`: tipo del parámetro `ObjectProvider<PlataformaSesionFilter>` y uso de la constante `PlataformaSesionFilter.AUTORIDAD` | `plataforma/web/PlataformaSesionFilter` | Integrar el filtro de plataforma en la misma cadena y proteger `/api/plataforma/**` con su autoridad. |
| plataforma → seguridad | `PlataformaSesionFilter` | `ProteccionCsrf.metodoSeguro` / `origenPermitido`, `SecurityConfig.escribir` | Reutiliza la verificación de `Origin` y el formato de error. |
| plataforma → seguridad | `PlataformaService`, `PlataformaConfig` | `MfaCripto`, `Totp`, `Base32`, `MfaDisponibilidad`, `LimitadorLogin`, `PoliticaPassword`, `Permisos`, `ApiException` | El superadministrador usa el mismo TOTP, el mismo limitador y la misma política mínima de contraseña. |
| plataforma → seguridad | `InvitacionService`, `PlataformaWazuhService` | `LimitadorLogin`, `PoliticaPassword`, `ApiException` | Activación de invitaciones con las mismas reglas. |

**Consecuencia.** Es un acoplamiento de compilación en ambos sentidos. En ejecución está atenuado, porque la plataforma puede no existir (`ObjectProvider`). En `../../04_ARQUITECTURA_MONOLITO_MODULAR.md` §4 deben figurar **tres** ciclos, no dos. La discrepancia se corrigió en aquel documento el 2026-11-19. Análisis y plan: `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` (H-01).

### 5.3 Ciclos dentro de `seguridad`

Entre subpaquetes hay referencias mutuas:
- `seguridad.seguridad` ↔ `seguridad.servicio`: `SesionAutenticador` usa `SesionService`, y `AuthService` usa `UsuarioAutenticado`;
- `seguridad.servicio` → `seguridad.web`: `ApiException` y `Dtos`;
- `seguridad.seguridad.SesionCookies` → `seguridad.web.dto.Dtos.LoginResponse`.

Dentro de un mismo módulo es habitual. Aun así, contradice la regla estricta «web → servicio → repositorio» de `CLAUDE.md`, porque hay servicios que dependen de tipos de `web`.

## 6. Dependencias del módulo hacia afuera y desde afuera

```mermaid
flowchart TB
    subgraph SEG[seguridad]
        UA[UsuarioAutenticado]
        AE[ApiException / GlobalExceptionHandler]
        AUD[AuditoriaService]
        PAS[PoliticaAutenticacionService]
        LL[LimitadorLogin]
        MFAX[MfaCripto / Totp / Base32]
        URX[UsuarioRepository / OrganizacionRepository]
        SCE[SecurityConfig.escribir]
    end
    INC[incidentes] --> UA
    INC --> AE
    INC --> AUD
    INC --> URX
    EVI[evidencias] --> URX
    EVI --> AE
    INT[integraciones] --> PAS
    INT --> AUD
    INT --> SCE
    AGE[agentes] --> PAS
    IA[ia] --> SCE
    IA --> UA
    NOT[notificaciones] -->|MfaMailer, SmtpMfaMailer.reservado| SEG
    PLA[plataforma] --> MFAX
    PLA --> LL
    ORG[organizaciones] --> URX
    SEG --> CONF[organizaciones.ConfiguracionOrganizacionRepository]
    SEG -.-> PSF[plataforma.PlataformaSesionFilter]
```

Usos cruzados destacables:
- `ia/web/ChatController` inyecta `SesionAutenticador` y `SesionCookies` para **revalidar** la sesión durante una respuesta en streaming (NDJSON), en `ChatController.java:105–110`.
- `integraciones:CredencialFuenteService`, `CredencialSalienteService`, `WazuhPullConfig` y `agentes:AgenteService` usan `PoliticaAutenticacionService`, probablemente para la **reautenticación** de operaciones sensibles. PENDIENTE DE VERIFICAR en el bloque 07.

## 7. Dependencias técnicas externas por clase

| Clase | API externa | Para qué |
|---|---|---|
| `SecurityConfig` | `HttpSecurity`, `SecurityFilterChain`, `AuthorizationDecision`, `BCryptPasswordEncoder`, `CorsConfiguration` | Configuración declarativa |
| `SesionCookieFilter` | `OncePerRequestFilter`, `SecurityContextHolder` | Filtro de servlet ejecutado una vez por petición |
| `SesionCookies` | `ResponseCookie`, `HttpHeaders.SET_COOKIE` | Construir los `Set-Cookie` con atributos |
| `ProteccionCsrf`, `TokenService` | `MessageDigest` (SHA-256), `Base64`, `HexFormat`, `SecureRandom` | Criptografía del JDK |
| `SesionAuthentication` | `AbstractAuthenticationToken` | Objeto de autenticación |
| Repositorios | `JpaRepository`, `@Query`, `@Modifying`, `@Lock` | Acceso a datos |
| `MfaCripto`, `Totp` | `javax.crypto.Cipher` (AES/GCM), `Mac` (HmacSHA256, HmacSHA1) | Segundo factor |
| `SmtpMfaMailer`, `VerificacionSmtp` | `JavaMailSender`, `JavaMailSenderImpl.testConnection` | SMTP saliente |
