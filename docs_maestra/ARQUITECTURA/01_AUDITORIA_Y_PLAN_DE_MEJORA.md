# Auditoría de arquitectura y plan de mejora

**Evidencia:** lectura del código el 2026-11-19 (HEAD `2fd509b`); ampliada el 2026-11-20 con el cierre de Seguridad (H-28 a H-36, §2.1). No se modificó código y no se ejecutaron pruebas. **Este documento es diagnóstico y plan: ningún cambio está aplicado.** Cada corrección requiere la autorización del usuario y pruebas antes y después.

**Restricción de diseño que se mantiene:** IncideSec es y seguirá siendo un **backend Spring Boot monolítico modular** (un JAR, módulos funcionales por paquete, capas `web` → `servicio` → `repositorio`/`entidad`). No se proponen microservicios, nuevas aplicaciones ni renombres estéticos.

Las rutas de clase son relativas a `backend/src/main/java/com/incidesec/backend/`.

**Relacionado (2026-11-19):** `02_SERVIDOR_CORREO_PROPIO_UBUNTU.md` analiza un servidor SMTP propio, en estado de **propuesta**. Sería un sistema **externo** al JAR, como hoy el gateway de Azure, y no cambia la clasificación de monolito modular. No añade hallazgos H-xx al backend. El único acoplamiento detectado (los campos `*Rspamd` del contrato de ingesta) está en su §5.

## 0. Conceptos que no deben confundirse

| Concepto | Qué es | Cómo se detecta | Consecuencia |
|---|---|---|---|
| **Dependencia entre paquetes** | Un paquete usa un tipo de otro (con `import` o con el nombre completo) | `grep` de `com.incidesec.backend.<otro>.` | Acoplamiento; normal si es en un solo sentido |
| **Ciclo de compilación (de paquetes)** | A usa B **y** B usa A | Dependencias en ambos sentidos | Ninguno se entiende, prueba ni extrae por separado. Java lo compila sin problema. |
| **Ciclo de beans (en ejecución)** | El bean X necesita a Y en su constructor e Y necesita a X | Spring falla al arrancar (`BeanCurrentlyInCreationException`) salvo con `@Lazy` o `allow-circular-references` | Fallo de arranque |

**Resultado verificado:** hay **3 ciclos de compilación** y **0 ciclos de beans**. No se encontró `@Lazy` ni `allow-circular-references` en `backend/src/main` (búsqueda del 2026-11-19), y la aplicación arranca según `ESTADO_ACTUAL.md` §0.S20.

## 1. Tabla priorizada

| ID | Hallazgo | Tipo | Severidad | ¿Defecto? | Prioridad |
|---|---|---|---|---|---|
| H-09 | IP real del cliente detrás de Cloudflare, `cloudflared` y Caddy | Seguridad (limitador) | Media, por verificar | **No determinado** | **P1: verificar antes de la demo** |
| H-14 | Excepción de la base dentro de `SesionCookieFilter` sin tratamiento | Comportamiento | Media | Posible defecto | **P1** |
| H-08 | Rutas públicas duplicadas en dos archivos | Seguridad latente (mantenimiento) | Media-baja | Riesgo de regresión, no un defecto actual | **P1** (barato) |
| H-11 | Exención de CSRF del modo laboratorio con cookie | Seguridad (solo perfil `test`) | Baja | Debilidad acotada | P2 |
| H-13 | `TokenRotado.toString()` expone el token | Seguridad latente | Baja | Riesgo latente | P2 (una línea) |
| H-10 | JSON construido a mano sin escapar en `SecurityConfig.escribir` | Robustez | Baja | Riesgo latente | P2 |
| H-17 | Auditoría `LOGIN_EXITOSO` fuera de la transacción de la sesión | Consistencia | Baja | Compromiso con un caso borde | P3 |
| H-18 | `PlataformaRepositorio` inserta auditoría con SQL directo | Diseño | Baja | Compromiso | P3 |
| H-06 | SQL sobre tablas de otros módulos (incluida la auditoría como fuente de estado) | Diseño | Media (mantenibilidad) | Compromiso | P3 |
| H-01 | Ciclo `seguridad ↔ plataforma` | Diseño (compilación) | Baja | Compromiso | P3 |
| H-02 | Ciclo `seguridad ↔ organizaciones` | Diseño (compilación) | Baja | Compromiso | P3 |
| H-03 | Ciclo `agentes ↔ integraciones` | Diseño (compilación) | Baja-media | Compromiso | P3 |
| H-04 | Repositorios (y un servicio) que dependen de DTO `web.dto` | Diseño (capas) | Baja | Desviación de la regla de capas | P3 |
| H-05 | JDBC fuera de repositorios | Diseño | Muy baja | Casi todo justificado | P4 |
| H-07 | `integraciones` heterogéneo (53 archivos) | Diseño | Baja | Compromiso | P4 |
| H-15 | Limitador en memoria | Escalabilidad | Baja (una instancia) | Compromiso documentado | P4 |
| H-12 | Comentarios y decisiones que contradicen el código | Documental | Baja | Discrepancia documental | Corregido en `docs_maestra/`; el código no se toca |
| H-16 | `SesionCookies.nombre()` sin uso | Código muerto | Muy baja | Cosmético | Sin acción |
| H-19 | `seguridad` actúa como núcleo compartido (`ApiException`, `GlobalExceptionHandler`, `Organizacion`) | Diseño | Baja | Compromiso | Sin acción ahora |
| H-20 | La protección D101 de `EmisorSesion` depende de `spring.jpa.open-in-view=false` sin una prueba que lo fije | Seguridad latente | Media-baja | Precondición implícita | P2 |
| H-21 | `ventanaMinutos`, `maxClaves` y `maxAuditoriaFallos` sin validar (`0` desactiva el limitador en silencio) | Seguridad (configuración) | Baja | Brecha de validación | P2 |
| H-22 | `LimitadorLogin`: un solo mapa compartido por login, MFA, contraseña, auditoría y plataforma; claves de plataforma con correo e IP en claro | Diseño y privacidad | Baja | Compromiso | P3 |
| H-23 | Código sin uso: `SesionRepository.buscar`, `SesionService.revocarTodas`, `Sesion.getRevocadaAt`, `SesionCookies.nombre` | Mantenibilidad | Muy baja | Cosmético | Sin acción (o limpiar con autorización) |
| H-24 | `contarInicios` sin índice adecuado en cada `GET /me`; `bloquear` sin tiempo de espera de bloqueo | Rendimiento y disponibilidad | Baja | Riesgo de crecimiento | P3 |
| H-25 | `CambioPasswordService.aplicar` ejecuta hasta 13 BCrypt con la fila del usuario bloqueada (`FOR UPDATE`) | Rendimiento y bloqueo | Baja | Diseño mejorable | P3 |
| H-26 | La política de autenticación puede quedar **sin poder editarse** si el despliegue desactiva un método MFA que la organización tiene permitido y en uso | Comportamiento | Media-baja | Posible defecto funcional | P2 |
| H-27 | `ReautenticacionRequest` duplicado en `integraciones` con un límite distinto (200) y sin `@Pattern(SIN_NUL)` | Consistencia y validación | Baja | Inconsistencia | P3 |
| H-33 | El TOTP del superadministrador de plataforma usa la clave `INCIDESEC_MFA_TOTP_KEY` **sin** huella de versión ni diagnóstico de continuidad | Seguridad y operación | Media | Riesgo operativo confirmado en el código | **P1: documentar el procedimiento antes de la demo; corregir en P2** |
| H-31 | `AuditoriaService.registrar` (`REQUIRES_NEW`) tras un `PESSIMISTIC_WRITE` depende de que el bloqueo sea `FOR NO KEY UPDATE` | Comportamiento (precondición implícita) | Media-baja | Precondición sin una prueba que la fije | P2 |
| H-28 | `GlobalExceptionHandler`: 409 `CONFLICTO` y 5xx estándar de MVC **sin log**; etiqueta `SOLICITUD_INVALIDA` en 5xx | Diagnóstico y robustez | Baja | Brecha de observabilidad | P2 |
| H-35 | El administrador del *bootstrap* no queda obligado a cambiar la contraseña; `PerfilTestGuard` y `BootstrapRunner` comprueban con el puerto ya abierto | Seguridad (configuración) | Baja | Decisión a confirmar | P2 |
| H-34 | RBAC: `ROL_RENOMBRADO` sin los nombres; `reemplazarPermisos` sin bloqueo del rol; el alta de usuario no devuelve los motivos; el techo de roles sin exención para `ADMIN` | Trazabilidad y consistencia | Baja | Mejoras menores | P3 |
| H-29 | `registrar` ocupa una segunda conexión del *pool* | Disponibilidad bajo carga | Baja | Hipótesis no medida | P3 |
| H-32 | Consulta de auditoría sin índice `(organizacion_id, creado_at)` y con `OFFSET` | Rendimiento | Baja | Riesgo de crecimiento | P3 (requiere una migración aprobada) |
| H-36 | MFA: `Retry-After` fijo en 60 s, reinicio asimétrico de `mfaconfu:`, patrón de código duplicado, `inscripcionRequerida` en cada petición, `versionActual` estático, heurística de entropía de claves | Consistencia y mantenimiento | Baja | Mejoras menores | P3 o P4 |
| H-30 | `ApiError.correlacion` no es la `correlacion_id` de la auditoría | Documental o diseño | Muy baja | Nombre engañoso | P4 (documentar) |

Prioridades: **P1** = seguridad o comportamiento, antes de la demo; **P2** = seguridad latente barata; **P3** = diseño, con autorización; **P4** = solo si hay tiempo.

---

## 2. Hallazgos de seguridad y comportamiento

### H-09. IP del cliente detrás de Cloudflare, `cloudflared` y Caddy

1. **Dependencias reales.**
   - `AuthController.login` (`seguridad/web/AuthController.java:57`) pasa `http.getRemoteAddr()` a `AuthService.login`. Esa IP alimenta las claves `i:` y `ci:` del limitador (`AuthService.java:73–74`).
   - `MfaController.verificar` y `reenviar` hacen lo mismo para los límites `mfa:<ip>`.
2. **Configuración.**
   - `application-staging.properties:7–10`:
     - `server.forward-headers-strategy=native`;
     - `server.tomcat.remoteip.internal-proxies` (127.0.0.1, ::1, 172.16/12 y 192.168/16, según el patrón);
     - `remote-ip-header=X-Forwarded-For`;
     - `protocol-header=X-Forwarded-Proto`.
   - La demo (`deploy/demo-windows/iniciar-demo.ps1:132`) arranca con `--spring.profiles.active=staging --server.address=127.0.0.1`.
   - `deploy/demo-windows/Caddyfile:7–9`: `trusted_proxies static 127.0.0.1/32 ::1/128`, con el comentario «Caddy conserva su X-Forwarded-For (IP del visitante)» de `cloudflared`.
3. **Clasificación.** Seguridad: efectividad del limitador.
4. **Causa.** La IP llega reescrita por tres saltos (borde de Cloudflare, `cloudflared` local y Caddy local) y la determina `RemoteIpValve` de Tomcat:
   - la válvula recorre `X-Forwarded-For` de derecha a izquierda;
   - salta las direcciones de proxies internos;
   - se queda con la primera que no lo es.

   Si `cloudflared` añade la IP real a la derecha de lo que envió el cliente, el resultado es la IP real aunque el cliente falsifique la cabecera. Es el comportamiento esperado; **no está verificado** en la demo.
5. **¿Defecto?** No determinado. Hay dos riesgos si la cadena no funciona como se espera:
   - **(a) todos los visitantes comparten la IP 127.0.0.1:** el cupo `i:` (100 por organización) lo agotarían entre todos;
   - **(b) la IP es falsificable:** se eludiría el cupo `ci:` por origen, aunque el cupo global `c:` (30) seguiría frenando.
6. **Severidad.** Media hasta verificarlo.
7. **Consecuencias.** Bloqueos colectivos o un límite eludible en la demo.
8. **Modificación mínima.** **Ninguna de código por ahora.** Primero, una verificación sin efectos: en la demo, registrar (temporalmente o con un *endpoint* de diagnóstico ya existente, si lo hay) el `getRemoteAddr()` de dos accesos desde redes distintas. Si fallara:
   - opción A: usar `Cf-Connecting-IP` desde Caddy (`header_up X-Forwarded-For {header.Cf-Connecting-IP}`) en `deploy/demo-windows/Caddyfile`;
   - opción B: ajustar `remoteip.trusted-proxies`.

   Además, corregir el comentario de `AuthController.java:50–53`, que no menciona el perfil `staging`.
9. **Alternativas.** Leer `Cf-Connecting-IP` en el código, aunque eso acopla el backend a Cloudflare.
10. **Pruebas necesarias.**
    - Una prueba de integración que arranque con `forward-headers-strategy=native` y envíe `X-Forwarded-For` desde una conexión «interna»: `AuthIT.cabeceraXForwardedForFalsaNoEvitaElLimite` usa MockMvc con el perfil `test` y **no** cubre staging.
    - Una verificación manual en la demo.
11. **Archivos.** `deploy/demo-windows/Caddyfile` (si hace falta), `AuthController.java` (solo el comentario) y una prueba nueva.
12. **Regresión.** Un cambio en Caddy afecta a todo el tráfico de la demo.
13. **Monolito.** No se ve afectado.

### H-14. Excepción de la base dentro de `SesionCookieFilter`

1. **Dependencias.** `SesionCookieFilter.doFilterInternal` (`seguridad/seguridad/SesionCookieFilter.java:67–74`) llama a `SesionAutenticador.autenticar`, que consulta la base y puede escribir (`renovarSiHaceFalta`). No hay `try`/`catch`.
2. **Contraste.** El colector sí lo trata: `integraciones/config/ColectorSecurityConfig.java:118–122` captura `DataAccessException` y responde `503 COLECTOR_NO_DISPONIBLE`.
3. **Clasificación.** Comportamiento ante fallos.
4. **Causa.** Los filtros se ejecutan **fuera** de `DispatcherServlet`, así que `GlobalExceptionHandler` no los alcanza.
5. **¿Defecto?** Posible. La respuesta probable es la página o el JSON de error por defecto del contenedor (`/error` de Spring Boot), sin el formato `ApiError`. En staging, `server.error.include-stacktrace=never` y `include-message=never` reducen la fuga de detalles. **No hay prueba que lo confirme.**
6. **Severidad.** Media: afecta a todas las peticiones autenticadas durante una caída de la base.
7. **Consecuencias.** Un formato de error inconsistente. El frontend podría interpretar mal el estado: no es un 401, así que no cierra la sesión, lo que en realidad es correcto. No hay fuga de datos prevista.
8. **Modificación mínima.** En `doFilterInternal`, envolver `autenticador.autenticar(token)` con `catch (DataAccessException e)` y responder `SecurityConfig.escribir(res, 503, "SERVICIO_NO_DISPONIBLE", …)`, igual que el colector.
9. **Alternativas.** Dejarlo así y documentarlo; o un filtro de excepciones previo.
10. **Pruebas.** Primero, una prueba que reproduzca el caso **antes** del cambio, en `SesionCookieFilterTest`, con un mock de `SesionAutenticador` que lance `DataAccessResourceFailureException`. Después, comprobar el 503 con el JSON uniforme.
11. **Archivos.** `SesionCookieFilter.java` y `SesionCookieFilterTest.java`.
12. **Regresión.** Baja: solo cambia el camino de error.
13. **Monolito.** No se ve afectado.

### H-08. Rutas públicas duplicadas

1. **Dependencias.**
   - `SecurityConfig.filtros` (`SecurityConfig.java:62`): `requestMatchers(POST, "/api/auth/login", "/api/auth/mfa/verificar", "/api/auth/mfa/reenviar").permitAll()`.
   - `SesionCookieFilter.doFilterInternal` (líneas 53–54): la misma lista, escrita como literales.
2. **Clasificación.** Seguridad latente y mantenibilidad.
3. **Causa.** Las dos listas cumplen funciones distintas, la autorización y la protección por origen, pero no se derivan de una fuente común.
4. **¿Defecto actual?** No: hoy coinciden.
5. **Riesgo concreto.** Supongamos que alguien añade una ruta pública nueva solo en `SecurityConfig`.
   - Sin cookie: `publica=false` y `token=null`, así que la condición `publica || token != null` es falsa y **no se verifica el `Origin`**. La ruta queda sin protección contra *login CSRF*, en silencio.
   - Con una cookie vieja: se exigiría el CSRF, con un 403 inesperado.
6. **Severidad.** Media-baja.
7. **Modificación mínima.** Una constante compartida, por ejemplo `public static final List<String> RUTAS_PUBLICAS_POST` en `SesionCookieFilter` o en `SecurityConfig`, usada por los dos archivos.
8. **Alternativas.** Una prueba que compare ambas listas, sin tocar el código productivo.
9. **Pruebas.** Las existentes (`SesionCookieFilterTest.loginPublicoExigeOriginPeroNoCsrfNiAutentica`, `AuthIT`) deben seguir pasando. Añadir una prueba que recorra la constante y verifique la exigencia de `Origin` en cada ruta.
10. **Archivos.** `SecurityConfig.java` y `SesionCookieFilter.java`.
11. **Regresión.** Baja.
12. **Monolito.** No se ve afectado.

### H-11. Exención de CSRF del modo laboratorio con cookie

1. **Código.** `SesionCookieFilter.java:50–51, 56`.
   - `laboratorio = bearer || (bearerHabilitado && "body".equalsIgnoreCase(X-Incidesec-Token-Mode))`.
   - Con `laboratorio = true`, se omiten Origin y CSRF.
   - Pero si no hay `Bearer`, el token sale de la **cookie** (`bearer = false`), y la sesión se autentica con `ATTR_VIA_COOKIE = true`.
2. **Clasificación.** Seguridad, solo en el perfil `test`.
3. **Causa.** La cabecera de modo se pensó para el **login** del laboratorio, que pide el token en el cuerpo. La condición no la restringe a esa ruta.
4. **¿Defecto?** Debilidad acotada. `SesionCookies.validar:79–81` impide `bearer-habilitado` fuera del perfil `test` (D106), y `PerfilTestGuard` exige `Incidesec_test`. **No afecta a la demo ni a producción.**
5. **Severidad.** Baja.
6. **Modificación mínima.** `laboratorio = bearer || (bearerHabilitado && publica && "body".equalsIgnoreCase(...))`: la exención con cabecera solo en las rutas públicas.
7. **Pruebas.** La existente `elLoginDeLaboratorioConCabeceraDeModoQuedaExentoSoloSiEstaHabilitado` debe seguir pasando. Añadir el caso «cookie, `body` y `POST /api/incidentes` sin Origin → 403».
   - Riesgo: algún script o prueba de laboratorio podría depender de la exención actual. Revisar `backend/scripts/` y `backend/postman/` antes de cambiar.
8. **Archivos.** `SesionCookieFilter.java` y `SesionCookieFilterTest.java`.
9. **Monolito.** No se ve afectado.

### H-13. `SesionService.TokenRotado.toString()` expone el token

- **Código.** `servicio/SesionService.java:45–46` es un record sin `toString` propio. `ResultadoLogin.java:12–15` sí lo oculta.
- **¿Defecto?** Riesgo latente: no se encontró ningún log que lo imprima.
- **Modificación mínima.** Añadir `@Override public String toString() { return "TokenRotado[token=***, maxAgeSegundos=" + maxAgeSegundos + "]"; }`.
- **Prueba.** Un caso en `FugasDeSecretosTest`.
- **Archivos.** `SesionService.java` y `FugasDeSecretosTest.java`.
- **Regresión.** Nula.

### H-10. JSON sin escapar en `SecurityConfig.escribir`

- **Código.** `SecurityConfig.java:126–132` concatena `codigo` y `mensaje` dentro de comillas.
- **Usos:**
  - `SesionCookieFilter`;
  - `ColectorSecurityConfig` (líneas 81–82, 98, 104, 109, 113, 121 y **125**, que pasa `e.getMessage()` de una `ApiException`);
  - `LimiteCuerpoIaConfig`;
  - `PlataformaSesionFilter`.
- **¿Defecto?** Latente. Los mensajes actuales son literales sin comillas: no se encontró ninguna `new ApiException(…\"…)` con comillas escapadas. El primero que añada una comilla o una barra invertida generará un JSON inválido.
- **Severidad.** Baja. No es una inyección explotable: el mensaje no viene del cliente.
- **Modificación mínima.** Escapar `\` y `"` (y los caracteres de control) en `escribir`, o serializar un `ApiError` con el `ObjectMapper` del contexto (requiere pasarlo, porque el método es estático).
- **Pruebas.** Un caso unitario en `SecurityConfigTest` con un mensaje que contenga comillas.
- **Archivos.** `SecurityConfig.java` y `SecurityConfigTest.java`.

### H-17. Auditoría `LOGIN_EXITOSO` en una transacción independiente

- **Código.** `EmisorSesion.emitir` (`@Transactional`) llama a `AuditoriaService.registrar` (`REQUIRES_NEW`, `servicio/AuditoriaService.java:22–38`).
- **Caso borde.** Si el `COMMIT` de la sesión fallara después de confirmar la auditoría, quedaría un `LOGIN_EXITOSO` sin una sesión. Además, `AuthService.perfil` usa ese recuento para `primerAcceso`.
- **¿Defecto?** Compromiso: `registrar` está diseñado así para los eventos de autenticación.
- **Alternativa.** Registrar después del commit con `TransactionSynchronization.afterCommit`, o usar `registrarAtomico` (pero entonces un fallo de la auditoría impediría el login).
- **Acción.** Ninguna sin decisión. Documentado.

### H-18. `PlataformaRepositorio` escribe `eventos_auditoria` con SQL directo

> **Reverificado el 2026-11-24:** el alcance es **mayor** que lo descrito aquí. `crearOrganizacionPendiente` y `activarAdmin` escriben con SQL directo en `organizaciones`, `permisos`, `roles`, `rol_permisos`, `usuarios`, `usuario_roles` y `eventos_auditoria`. La severidad sube a **Media** en `MODULOS/11_PLATAFORMA/04_HALLAZGOS.md` (H-18 / H-PLA-02).

- **Código.** `plataforma/repositorio/PlataformaRepositorio.java:174` y `:250` hacen `INSERT INTO eventos_auditoria (…) VALUES (?, NULL, 'ORGANIZACION_CREADA_PLATAFORMA', …)` dentro de la misma operación JDBC que crea la organización y el administrador.
- **Por qué.** Ocurre en la misma transacción que las inserciones (atómico), en un repositorio JDBC de plataforma.
- **Diferencia.** No pasa por `AuditoriaService.guardar` ni por su validación de `motivo`. Los valores son literales, así que no hay riesgo de inyección.
- **Acción.** Ninguna urgente. Si se unifica, usar `AuditoriaService.registrarAtomico`. Eso añade la dependencia `plataforma → seguridad.servicio`, que ya existe en otros puntos.

---

### H-20. La protección D101 depende de `open-in-view=false`

- **Código.** `seguridad/servicio/EmisorSesion.java:43–47` compara `actual.getPasswordHash()`, leído con `UsuarioRepository.bloquear` (`FOR UPDATE`), con `usuario.getPasswordHash()`, la entidad que cargó el llamador. `AuthService.login` no es transaccional.
- **Precondición.** `spring.jpa.open-in-view=false` (`application.properties:10`) hace que el llamador y `emitir` usen **contextos de persistencia distintos**, así que `actual` es una lectura fresca.
- **Riesgo.** Con `open-in-view=true`, ambos podrían ser **la misma instancia gestionada**. Hibernate devuelve la instancia ya cargada sin sobrescribir su estado, y la comparación vería el hash antiguo en los dos lados. La protección contra las sesiones tardías se perdería sin ningún error visible.
- **Pruebas.** `SesionConcurrenciaIT` llama a `emitir` directamente, fuera de una petición, así que no detectaría el cambio.
- **Modificación mínima (no aplicada).** Opción A: una prueba que afirme `spring.jpa.open-in-view=false` en el contexto. Opción B, más robusta: en `emitir`, comparar contra el hash releído con `entityManager.refresh(actual)`, o hacer `bloquear` con una lectura que no reutilice la instancia gestionada.
- **Archivos.** Una prueba nueva (A), o `EmisorSesion.java` (B).
- **Monolito.** No se ve afectado.

### H-21. Propiedades del limitador sin validar

- **Código.** El constructor compacto `SeguridadProperties.Login` (líneas 45–49) valida solo los tres `max-intentos`.
- **Efectos:**
  - `ventana-minutos=0` (o negativo) hace que cada intento abra una ventana nueva en `LimitadorLogin.reservar` (líneas 57–58): **no se limita nada**;
  - `max-claves ≤ 0` provoca un desalojo continuo;
  - `max-auditoria-fallos=0` quita el sentido a la cuota de auditoría.
- **Modificación mínima.** Ampliar la condición del constructor compacto y añadir los casos a `SeguridadPropertiesTest`. Detalle en `MODULOS/01_SEGURIDAD/ARCHIVOS/07_SEGURIDADPROPERTIES.md` §5.

### H-22. Mapa del limitador compartido y claves en claro

- **Código.** `LimitadorLogin` es un singleton con un único `ConcurrentHashMap` de como máximo `maxClaves` (10 000). Lo usan `AuthService`, `MfaService`, `CambioPasswordService`, `PoliticaAutenticacionService`, `PlataformaService` e `InvitacionService` (las dos últimas inyectan el mismo bean, `PlataformaConfig.java:69, 79`).
- **Efectos:**
  - una inundación en un uso llena el mapa de todos;
  - el desalojo elimina primero las claves de 1 intento, como `audres:` o un `ci:` con un fallo;
  - `PlataformaService.java:84–85` usa `"plat:ci:" + correo + "|" + ip` en claro, mientras que `AuthService` hashea sus claves.
- **Modificación mínima (opcional).** Hashear las claves de plataforma como en `AuthService`. A más largo plazo, instancias o topes separados por uso.
- **Archivos.** `PlataformaService.java`.

### H-23. Código sin uso

- `SesionRepository.buscar` (línea 17), `SesionService.revocarTodas` (línea 84; `UsuarioAdminService` llama directamente a `SesionRepository.revocarTodasDe`), `Sesion.getRevocadaAt` (línea 66) y `SesionCookies.nombre` (línea 85).
- Los cuatro sin llamadores en `main` ni en `test` (búsqueda del 2026-11-19).
- Añadidos en el lote 4: `HistorialContrasena.getPasswordHash()` (`entidad/HistorialContrasena.java:43`) no tiene ningún uso, y `PoliticaVencimiento.venceEn(Instant, Instant)` (`servicio/PoliticaVencimiento.java:47`) solo lo usa `PoliticaVencimientoTest`. El `venceEn()` de `AuthService.java:153` es el accesor del record `EstadoPassword`, no este método.
- Añadidos en el lote 5 (2026-11-20, búsqueda `grep` en `backend/src/main/java`):
  - `Organizacion.setActiva` (la suspensión la hace `PlataformaRepositorio` con SQL);
  - `Desafio.activo(Instant)`;
  - `MfaDisponibilidad.fallaSmtp()`;
  - el constructor `MfaEnvioException(String, Throwable)`;
  - `@EnableScheduling` redundante en `LimpiezaSesionesJob` (ya está en `Planificador`).

  `Base32.decodificar` solo lo usan las pruebas, pero es útil como herramienta de prueba.
- Sin impacto funcional. Se pueden eliminar o mantener; no es urgente.

### H-24. Recuento de inicios y bloqueo sin tiempo de espera

- **`UsuarioRepository.contarInicios`** (línea 85) cuenta los `LOGIN_EXITOSO` de `eventos_auditoria` en cada `GET /api/auth/me`. No existe un índice sobre `(organizacion_id, actor_id, accion)`: solo `ix_auditoria_entidad (organizacion_id, entidad, entidad_id, creado_at DESC)`. El costo crece con la auditoría, que no se purga. Mitigación posible: un índice parcial `(organizacion_id, actor_id) WHERE accion = 'LOGIN_EXITOSO'`, mediante una migración controlada, o calcular `primerAcceso` de otra forma. Requiere aprobación (el esquema está congelado).
- **`UsuarioRepository.bloquear`** (`PESSIMISTIC_WRITE`) no fija `jakarta.persistence.lock.timeout`. Una transacción larga sobre la fila haría esperar indefinidamente a los logins de ese usuario. El riesgo es bajo, porque las transacciones son cortas.

### H-25. Bloqueo de la fila del usuario durante varios BCrypt

- **Código.** `seguridad/servicio/CambioPasswordService.aplicar` (líneas 80–107) bloquea el usuario con `UsuarioRepository.bloquear` (`FOR UPDATE`, línea 82) y **después** ejecuta:
  - `coincide` de la contraseña actual (línea 84);
  - `coincide` contra la vigente (línea 94);
  - hasta `historialCantidad` (≤ 10) `coincide` contra el historial (línea 96);
  - `encoder.encode` (línea 100).

  En total, hasta 13 BCrypt con costo 12 (tiempo no medido).
- **Consecuencia.** Mientras tanto, `EmisorSesion.emitir` del mismo usuario (su login) espera. Solo afecta al propio usuario, durante segundos.
- **Modificación mínima (no aplicada).** Calcular la verificación de la contraseña actual y el `encode` de la nueva **antes** del bloqueo. Dentro del bloqueo, comprobar que el hash no cambió, como hace `EmisorSesion`, y comparar el historial.
- **Pruebas.** `CambioPasswordIT.dosCambiosSimultaneosUnoGanaYElOtroFallaDeFormaControlada` y `SesionConcurrenciaIT` deben seguir pasando.
- **Archivos.** `CambioPasswordService.java`.

### H-26. Política no editable tras desactivar un método MFA en el despliegue

- **Código.** En `PoliticaAutenticacionService.aplicar` (líneas 122–135), `validarMfa(req)` (línea 126) se evalúa **antes** de la comprobación de «método en uso» (líneas 131–135). `validarMfa` rechaza `totpPermitido = true` si `!disponibilidad.totp()` (línea 209).
- **Escenario.** Una organización con `totpPermitido = true` y factores TOTP activos. El despliegue pasa a `incidesec.seguridad.mfa.totp-disponible=false`.
  - Un `PUT` con `totpPermitido = true` responde 409 `METODO_MFA_NO_DISPONIBLE`.
  - Un `PUT` con `false` responde 409 `METODO_MFA_EN_USO`.
  - **Ningún campo de la política puede modificarse**, ni siquiera la rotación o la longitud.
- **Salidas actuales.** Volver a habilitar TOTP en el despliegue, o revocar todos los factores TOTP activos de la organización.
- **¿Defecto?** Posible defecto funcional, deducido del orden del código. **No hay prueba** del caso.
- **Modificación mínima (no aplicada).** En `validarMfa`, rechazar solo la **activación** de un método no disponible (`req.totpPermitido() && !p.isTotpPermitido() && !disponibilidad.totp()`), lo que obliga a pasar la entidad actual. O bien permitir que se mantenga un valor ya guardado.
- **Pruebas.** Un caso nuevo en `SeguridadPoliticaIT` que reproduzca el bloqueo antes del cambio; repetir `mfaObligatorioYMetodosNoDisponiblesDan409`.
- **Archivos.** `PoliticaAutenticacionService.java` y `SeguridadPoliticaIT.java`.

### H-27. `ReautenticacionRequest` duplicado e inconsistente

> **Reverificado el 2026-11-24:** vigente. Dentro de `integraciones` conviven además 128 (`CredencialesDtos`) y 200 (`FuentesDtos`). Ver `MODULOS/07_INTEGRACIONES/04_HALLAZGOS.md` H-27 / H-INT-17.

- **Código.**
  - `seguridad/web/dto/Dtos.java:110`: `@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL)`.
  - `integraciones/web/dto/FuentesDtos.java:58`: `@NotBlank @Size(max = 200)`, **sin** `SIN_NUL`. Lo usa `integraciones/web/FuenteController.java:140`.
- **Consecuencia.** La misma operación (reautenticarse) acepta entradas distintas según el módulo. Una contraseña con U+0000 en `integraciones` llega a `PoliticaAutenticacionService.reautenticar`. BCrypt la compara y falla, así que la respuesta es 403, no 400. No es un riesgo de seguridad, porque nunca coincidirá. Es una inconsistencia de contrato.
- **Modificación mínima.** Reutilizar `Dtos.ReautenticacionRequest` en `integraciones`, o alinear sus anotaciones.
- **Archivos.** `FuentesDtos.java` y `FuenteController.java`.


## 2.1 Hallazgos del cierre de Seguridad (lote 5, 2026-11-20)

Evidencia: lectura completa de los 42 archivos del lote 5 y `javap -p` de las clases compiladas (HEAD `2fd509b`). **Ninguno se reprodujo ejecutando código**; los que dependen del comportamiento de la base o del dialecto se marcan POR_VERIFICAR. Detalle con las líneas en los documentos citados de `MODULOS/01_SEGURIDAD/ARCHIVOS/`.

### H-28. `GlobalExceptionHandler` sin log en 409 y en los 5xx estándar (O-5.1 y O-5.2)

- `conflicto` (`seguridad/web/GlobalExceptionHandler.java:52–56`) convierte en 409 toda `DataIntegrityViolationException`, sin log. Un `CHECK` violado por un **defecto propio** queda invisible; por ejemplo, `max_intentos` fuera de 1–20 en `desafios_verificacion` si `incidesec.mfa.max-intentos` > 20 (una propiedad sin validar).
- `handleExceptionInternal` (80–85) etiqueta `SOLICITUD_INVALIDA` también para los 5xx estándar de MVC y no comprueba `isCommitted`.
- **Corrección mínima propuesta:**
  - un `log.warn` con el tipo y el nombre de la restricción (sin valores);
  - el código `ERROR_INTERNO` y un log para `status.is5xxServerError()`;
  - validar `Mfa.maxIntentos` (1–20) y `maxReenvios` (0–10) en `SeguridadProperties`, alineados con los `CHECK`.
- Documento: `10_ERRORES_Y_AUDITORIA.md` §3.5, §3.8 y §9.

### H-29. Segunda conexión del *pool* en `AuditoriaService.registrar` (O-5.3)

- `REQUIRES_NEW` suspende la transacción del llamador y abre otra con otra conexión.
- Con el *pool* agotado, la petición esperaría al tiempo de espera de Hikari.
- Hipótesis de carga; no medida.
- **Sin acción** salvo una prueba de carga.

### H-30. `correlacion` con dos significados (O-5.6)

`ApiError.correlacion` es un UUID aleatorio por respuesta de error (enlaza con el log de `inesperado`); `eventos_auditoria.correlacion_id` es otro UUID aleatorio por evento. Ninguno agrupa los eventos de una petición. **Documentar**; un identificador de petición real sería una mejora de diseño (no urgente).

### H-31. Precondición del dialecto en el bloqueo de la organización (O-5.4)

- `UsuarioAdminService.cambiarEstado`, `exigirCambioPassword`, `restablecerMfa` y `asignarRoles` bloquean `organizaciones` con `PESSIMISTIC_WRITE` y, si deniegan, llaman a `AuditoriaService.registrar` (`REQUIRES_NEW`).
- El `INSERT` de la auditoría comprueba la FK hacia `organizaciones` con `FOR KEY SHARE`.
- **Si** el dialecto emitiera `FOR UPDATE`, la transacción nueva esperaría a la suspendida, y viceversa: un autobloqueo que PostgreSQL no puede detectar (son dos conexiones).
- Las pruebas que recorren ese camino (`PoliticaPrivilegiosIT.gestorNoPuedeAlterarNiDesactivarAUnAdministrador`) pasaron en el último informe (2026-11-18). Eso es coherente con `FOR NO KEY UPDATE`.
- **Acción propuesta:**
  1. verificar el SQL (`spring.jpa.show-sql` en una IT);
  2. fijarlo con una prueba;
  3. o auditar la denegación **antes** de tomar el bloqueo.

### H-32. Consulta de auditoría sin índice de orden (O-5.5)

- `AuditoriaConsultaService.consultar` filtra por `organizacion_id` y ordena por `creado_at DESC` con `OFFSET`.
- Solo existe `ix_auditoria_entidad (organizacion_id, entidad, entidad_id, creado_at DESC)`.
- POR_VERIFICAR con `EXPLAIN ANALYZE` sobre volumen real.
- Corrección, si hace falta: un índice `(organizacion_id, creado_at DESC, id)` mediante una migración controlada y aprobada.

### H-33. TOTP de plataforma fuera del control de continuidad de la clave (O-5.11)

> **Reverificado el 2026-11-24:** sigue vigente. `DiagnosticoClaveTotp` solo consulta `factores_mfa`. Detalle en `MODULOS/11_PLATAFORMA/04_HALLAZGOS.md` H-33.

- `plataforma/servicio/PlataformaService.java:116–145` cifra el secreto TOTP del superadministrador con `MfaCripto.cifrar`.
- `PlataformaRepositorio.java:102–103` lo guarda en `administradores_plataforma.totp_secreto_cifrado`, en Base64, **sin** `clave_cifrado_version`.
- `DiagnosticoClaveTotp` solo revisa `factores_mfa`.
- **Consecuencia:** si cambia `INCIDESEC_MFA_TOTP_KEY` (por ejemplo, perder la copia DPAPI de laboratorio), el superadministrador no puede entrar y el arranque no lo advierte. `PlataformaConfig.java:72` exige TOTP para la plataforma.
- **Mientras no se corrija:** documentar en el procedimiento de despliegue que la clave TOTP debe conservarse (`mfa-lab.ps1 Exportar`).
- **Corrección propuesta:** guardar y comprobar la huella también para la plataforma (requiere una migración aprobada) o, sin migración, un diagnóstico que intente descifrar al arrancar (no imprime nada).

### H-34. Mejoras menores de RBAC (O-5.7 a O-5.10)

| Punto | Evidencia | Propuesta |
|---|---|---|
| `ROL_RENOMBRADO` no guarda los nombres | `RolAdminService.java:83` | `registrarDetalle` con el nombre anterior y el nuevo |
| `reemplazarPermisos` sin bloqueo del rol | `RolAdminService.java:93–96` | `SELECT ... FOR UPDATE` del rol, o aceptarlo |
| El alta de usuario no devuelve los motivos de la política | `UsuarioAdminService.java:87–89` | `conMotivos(...)`, como el cambio de contraseña |
| El techo de roles no exime a `ADMIN`: un permiso nuevo sin asignar a `ADMIN` no lo puede conceder nadie hasta el *bootstrap* | `RolAdminService.java:128–138` | Documentar el procedimiento, o eximir a `ADMIN` como en `UsuarioAdminService` |

### H-35. *Bootstrap* y guardias de arranque (O-5.20 y O-5.21)

- `BootstrapService.java:114–116` no fija `cambioPasswordObligatorio`. `UsuarioAdminService.crear` sí lo hace (M8). **Decisión del estudiante:** confirmar si el administrador inicial debe cambiar la contraseña.
- `PerfilTestGuard` y `BootstrapRunner` son `ApplicationRunner`: comprueban la base con Tomcat ya escuchando. Ventana breve. Moverlos a la construcción del *bean*, como `DiagnosticoClaveTotp.exigirContinuidad`, la cerraría.

### H-36. Mejoras menores de MFA (O-5.13 a O-5.19)

- `MfaService.demasiados()` usa `Retry-After: 60` fijo;
- `confirmarTotp` no reinicia `mfaconfu:`;
- el patrón del código está duplicado (`MfaController.VerificarRequest` y `Dtos.CODIGO_MFA`);
- `inscripcionRequerida` añade dos consultas a cada petición cuando hay MFA en el despliegue;
- `MfaCripto.versionActual` es estático y mutable;
- `claveDesdeBase64` usa una heurística de valores distintos.

Ninguno es un defecto de seguridad. Documento: `15_MFA_SERVICIO_Y_CONTROLADOR.md` §5, `13_...` §9 y `14_...` §10.

### Contraste de H-01 a H-27 con el código

HEAD sigue siendo `2fd509b` y ningún fuente de `seguridad/` cambió desde la auditoría del 2026-11-19 (las fechas de los `.class` son posteriores a las de los fuentes). Los hallazgos H-01 a H-27 siguen vigentes sin cambios. En el lote 5 solo se amplió H-23.

## 3. Hallazgos de diseño (compromisos arquitectónicos)

### H-01. Ciclo `seguridad ↔ plataforma` (compilación; no es un ciclo de beans)

> **Reverificado el 2026-11-24:** sigue vigente. `SecurityConfig` usa nombres **totalmente calificados**, sin `import`, así que no aparece al buscar `import …plataforma`. Detalle en `MODULOS/11_PLATAFORMA/04_HALLAZGOS.md` H-01.

| Sentido | Origen | Destino |
|---|---|---|
| seguridad → plataforma | `SecurityConfig.filtros`: tipo `ObjectProvider<plataforma.web.PlataformaSesionFilter>` y constante `PlataformaSesionFilter.AUTORIDAD` (`SecurityConfig.java:50, 68–69`) | `plataforma/web/PlataformaSesionFilter.java` |
| plataforma → seguridad | `PlataformaConfig` (líneas 25–29) | `SeguridadProperties`, `MfaCripto`, `MfaDisponibilidad`, `LimitadorLogin`, `PoliticaPassword` |
| plataforma → seguridad | `PlataformaService` (líneas 18–24) | `Permisos`, `Base32`, `MfaCripto`, `Totp`, `LimitadorLogin`, `PoliticaPassword`, `ApiException` |
| plataforma → seguridad | `PlataformaSesionFilter` (líneas 16–17) | `SecurityConfig.escribir`, `ProteccionCsrf` |
| plataforma → seguridad | `InvitacionService`, `PlataformaWazuhService` | `LimitadorLogin`, `PoliticaPassword`, `ApiException` |

- **En ejecución:** `ObjectProvider.getIfAvailable()`. Si la plataforma está deshabilitada, el bean no existe y nada falla.
- **Causa observable:** integrar el filtro de plataforma en la **misma** `SecurityFilterChain` y proteger `/api/plataforma/**` con su autoridad.
- **Modificación mínima (si se autoriza):** invertir la dependencia. Que `plataforma` aporte un `SecurityFilterChain` propio (`@Order`, `securityMatcher("/api/plataforma/**", "/api/invitaciones/**")`), como ya hace `integraciones` con `ColectorSecurityConfig`. Así `SecurityConfig` deja de nombrar a `PlataformaSesionFilter`.
- **Riesgo de regresión: medio.** Cambia el orden de las cadenas y las reglas de `/api/plataforma/**`, que hoy responde 404 si la plataforma está deshabilitada. Hay que repetir `PlataformaBdTemporalIT`, `AuthIT.conLaPlataformaApagadaSusRutasNoExistenNiSiquieraConSesionDeOrganizacion` y las pruebas de plataforma.
- **Archivos:** `SecurityConfig.java`, `PlataformaConfig.java` y quizá `SesionCookieFilter.shouldNotFilter`.
- **Monolito:** se mantiene y mejora el aislamiento entre módulos.
- **Alternativa:** dejarlo. El acoplamiento es pequeño y opcional en ejecución.

### H-02. Ciclo `seguridad ↔ organizaciones`

> **Reverificado el 2026-11-24** (`main` en `24fb61d`): el ciclo **sigue en el código**. `PoliticaAutenticacionService` importa `ConfiguracionOrganizacionRepository` (línea 18) y lo usa en `zonaDe` (línea 236). Detalle y alternativas: `MODULOS/02_ORGANIZACIONES/04_HALLAZGOS.md` H-ORG-01.

- **Verificación del lote 4:** `PoliticaAutenticacionService.zonaDe` es el **único** punto del paquete `seguridad` que importa `organizaciones` (un campo y una llamada a `ConfiguracionOrganizacionRepository.findById`). Detalle en `MODULOS/01_SEGURIDAD/ARCHIVOS/08_POLITICA_AUTENTICACION.md` §2.11.

- **seguridad → organizaciones:** `PoliticaAutenticacionService.zonaDe(UUID)` (líneas 234–240) llama a `ConfiguracionOrganizacionRepository.findById(…).map(getZonaHoraria)`.
- **organizaciones → seguridad:**
  - `ConfiguracionOrganizacionService` usa `OrganizacionRepository.bloquear` (línea 66), `UsuarioAutenticado` y `AuditoriaService`;
  - `OrganizacionController`, `LogoAlmacen`, `LogoSanitizador` y `LogoValidador` usan `ApiException` y `UsuarioAutenticado`.
- **Causa:** el vencimiento de contraseñas se calcula en el calendario local de la organización. Además, `seguridad` aloja la entidad `Organizacion` (ver H-19).
- **Modificación mínima (si se autoriza):** que `organizaciones` exponga una interfaz pequeña, `ZonaHorariaOrganizacion` con `ZoneId zonaDe(UUID)`, implementada en `organizaciones`, y que `seguridad` dependa de ella mediante una interfaz declarada en `seguridad`. Esto rompe el ciclo con una inversión de dependencia sin mover tablas.
- **Riesgo:** bajo. Repetir `SeguridadPoliticaIT` y `PoliticaVencimientoTest`.
- **Alternativa:** aceptarlo. Es el ciclo de menor impacto.

### H-03. Ciclo `agentes ↔ integraciones`

> **Reverificado el 2026-11-24:** sigue vigente. Detalle y líneas actuales en `MODULOS/07_INTEGRACIONES/04_HALLAZGOS.md` H-03 y `02_MAPA_DE_DEPENDENCIAS.md`.

- **agentes → integraciones:** `agentes/servicio/AgenteService.java`:
  - importa `integraciones.repositorio.FuenteRepositorio` (línea 14);
  - inyecta `integraciones.servicio.VinculacionWazuh` (líneas 38 y 41);
  - llama a los estáticos `AsignacionesWazuh.instancia(...)` (líneas 59 y 64).
- **integraciones → agentes:**
  - `integraciones/servicio/WazuhPullService.java:19–20` importa `agentes.repositorio.AgenteRepositorio` y **`agentes.web.dto.AgenteDtos.AgenteResponse`**;
  - `integraciones/config/WazuhPullConfig.java:20` importa `AgenteRepositorio`.
- **Ciclo de beans:** no. `VinculacionWazuh(FuenteRepositorio, AsignacionesWazuh)` no depende de `AgenteService`, y `WazuhPullService` inyecta `AgenteRepositorio`, no `AgenteService`.
- **Causa:** los agentes Wazuh son a la vez un recurso de negocio (aprobación y vinculación en `agentes`) y un insumo de la integración (sondeo en `integraciones`).
- **Modificación mínima:**
  1. sustituir el uso de `AgenteDtos.AgenteResponse` (un DTO **web** de otro módulo) en `WazuhPullService` por un record propio del repositorio o del servicio (ver H-04);
  2. solo si se autoriza, mover la lógica de asignación (`AsignacionesWazuh`, `VinculacionWazuh`) a un lugar coherente o definir una interfaz.

  El primer paso es barato y no rompe el ciclo, pero quita el acoplamiento con la capa web.
- **Pruebas:** `MultiempresaWazuhIT`, las pruebas de `agentes` y las de `WazuhPull*`.

### H-04. Repositorios que dependen de DTO de la capa web

| Repositorio | Imports |
|---|---|
| `agentes/repositorio/AgenteRepositorio.java:13` | `agentes.web.dto.AgenteDtos.AgenteResponse` |
| `riesgos/repositorio/RiesgoRepositorio.java:14–16` | `RiesgoDtos.CeldaResponse`, `EvaluacionResponse`, `IncidenteRiesgoResumen` |
| `senales/repositorio/SenalRepositorio.java:15–18` | `SenalDtos.AdjuntoMeta`, `Asociacion`, `EventoHistorial`, `SenalResumen` |

Además, el **servicio** de otro módulo `integraciones/servicio/WazuhPullService.java:20` usa `AgenteDtos.AgenteResponse`.

- **Causa (deducida):** los repositorios JDBC construyen directamente las proyecciones de respuesta, para evitar un mapeo intermedio.
- **¿Defecto?** Es una desviación de la regla de capas de `CLAUDE.md` («DTO separados de entidades»; capas `web` → `servicio` → `repositorio`). No es un error funcional.
- **Consecuencia:** cambiar el JSON de la API obliga a tocar SQL y repositorio.
- **Modificación mínima:** mover esas proyecciones a records en el propio paquete `repositorio` o en `servicio`, y mapearlas en el servicio. Si el JSON debe quedar idéntico, puede hacerse moviendo solo el tipo y reexportándolo.
- **Riesgo:** medio, porque el contrato JSON debe permanecer igual. Pruebas: los `*IT` de riesgos, señales y agentes, y una comparación del JSON antes y después.
- **Prioridad:** P3.

### H-05. JDBC fuera de repositorios

| Clase | Uso | Valoración |
|---|---|---|
| `integraciones/servicio/OrdenesCorreoProgramado.java:24, 32` | `SELECT current_database()` para no actuar contra `incidesec_dev` | Guarda de entorno: justificado |
| `seguridad/servicio/BootstrapRunner.java` y `PerfilTestGuard.java` | `current_database()` | Guardas: justificado |
| `seguridad/mfa/DiagnosticoClaveTotp.java` | Recuento de factores al arrancar | Diagnóstico: aceptable |
| `plataforma/PlataformaConfig.java` | JDBC en la configuración (detalle POR_VERIFICAR) | Revisar en el bloque 11 |
| `seguridad/servicio/AuditoriaConsultaService.java` | `NamedParameterJdbcTemplate` para la consulta filtrada y paginada | Servicio de consulta: aceptable; podría ser un repositorio |

**Conclusión.** No hay un defecto. Si se quiere uniformidad, mover la consulta de `AuditoriaConsultaService` a un repositorio, aunque es un cambio cosmético: **no recomendado** ahora.

### H-06. SQL sobre tablas de otros módulos

> **Reverificado el 2026-11-24 para `integraciones`:** vigente. `FuenteRepositorio.ultimoSondeo` y `wazuhProgramables` y `OrdenCorreoRepositorio.atascadasSinAlerta` leen `eventos_auditoria` como estado, y `OrdenCorreoRepositorio.fijarPolitica` **escribe** `configuracion_organizacion` (H-ORG-03 / H-INT-11). Ver `MODULOS/07_INTEGRACIONES/04_HALLAZGOS.md`.

Recuento orientativo de las tablas que aparecen tras `FROM`, `JOIN`, `INTO` o `UPDATE` en el SQL de cada módulo (búsqueda del 2026-11-19):

| Módulo | Tablas ajenas |
|---|---|
| `ia` | `senales`, `incidentes`, `categorias_incidente`, `evaluaciones_riesgo`, `incidente_senal`, `senales_wazuh`, `senales_correo`, `evidencias`, `activos`, `acciones_seguimiento`, `organizaciones` |
| `notificaciones` | `usuarios`, `usuario_roles`, `roles`, `rol_permisos`, `permisos`, `organizaciones`, `senales`, `senales_wazuh`, `configuracion_organizacion` |
| `plataforma` | **Escribe** `usuarios`, `usuario_roles` y `organizaciones`, e inserta en `eventos_auditoria` (H-18) |
| `integraciones` | `FuenteRepositorio.java:52–81` y `OrdenCorreoRepositorio.java:228` **leen `eventos_auditoria` como fuente de estado** (último sondeo e historial), además de `configuracion_organizacion` y `agentes_wazuh` |

- **Causa:** con una base compartida, es más simple y eficiente hacer una consulta con JOIN que llamar a varios servicios.
- **¿Defecto?** Es un compromiso típico de un monolito modular con una base única.
- **Consecuencias:**
  - un cambio de tabla obliga a revisar módulos ajenos;
  - usar la tabla de auditoría como **estado operativo** mezcla trazabilidad con lógica: si algún día se resumiera la auditoría, se rompería el planificador.
- **Modificación mínima:** ninguna inmediata. Documentar los «dueños» de cada tabla en el bloque 16 (base de datos). A futuro, exponer lecturas a través del repositorio del módulo dueño. El caso de `eventos_auditoria` como estado merece una decisión explícita (D-…), porque `ESTADO_ACTUAL` no la registra en esta revisión.
- **Monolito:** compatible.

### H-07. `integraciones` heterogéneo

> **Reverificado el 2026-11-24:** 53 archivos, 6991 líneas, 157 tipos y 462 métodos y constructores explícitos (`MODULOS/07_INTEGRACIONES/01_INVENTARIO_Y_RESPONSABILIDADES.md`).

- **Contenido:** 53 archivos en `config` (2), `repositorio` (7), `servicio` (29) y `web` (8 más `dto`). Abarca cinco dominios:
  - colector y claves API (`ColectorSecurityConfig`, `AutenticadorColector`, `LimitadorColector`, `ClaveApi`);
  - fuentes y credenciales (`FuenteService`, `CredencialFuenteService`, `CredencialSalienteService`, `CifradoCredenciales`);
  - Wazuh (`WazuhPullService`, `SondeoWazuhProgramado`, `WazuhNormalizador`, `VinculacionWazuh`…);
  - correo y gateway (`CorreoIngestaService`, `PoliticaCorreo*`, `OrdenCorreo*`, `ContenidoCorreoService`);
  - verificaciones (`VerificacionGatewayService`, `VerificacionWazuhService`).
- **¿Defecto?** No. La cohesión es baja, pero el límite «integración con sistemas externos» es coherente.
- **Modificación mínima (si se autoriza):** subpaquetes **internos** (`integraciones.wazuh`, `integraciones.correo`, `integraciones.colector`) sin cambiar el comportamiento. Es una mejora de legibilidad, no de seguridad. **No recomendado antes de la defensa**: mueve muchos archivos y genera diffs grandes.

### H-15. Limitador en memoria

`seguridad/servicio/LimitadorLogin.java:20–25` lo documenta. Hay una sola instancia (demo y staging). Es un compromiso aceptado; solo hay que actuar si se despliegan varias réplicas, con un almacén en la base. Sin acción.

### H-19. `seguridad` como núcleo compartido

- `seguridad` contiene `ApiException`, `ApiError` y `GlobalExceptionHandler` (usados por todo el monolito), la entidad `Organizacion` y su repositorio, `UsuarioAutenticado` y `AuditoriaService`.
- Así, 10 de 10 módulos dependen de `seguridad`. Es un núcleo de facto.
- Moverlos a un paquete `comun` sería un cambio amplio, con un beneficio principalmente conceptual. **Sin acción**: no hay una justificación técnica concreta que compense el riesgo.

---

## 4. Discrepancias documentales (H-12)

| Discrepancia | Evidencia | Acción |
|---|---|---|
| La fase 1 hablaba de «dos ciclos»; hay tres | §3 de este documento | **Corregido** en `docs_maestra/04_ARQUITECTURA_MONOLITO_MODULAR.md` (diagrama, lista, tabla de discrepancias y preguntas de defensa) y en `docs_maestra/00_MAPA_GENERAL.md` §G |
| El comentario de `PoliticaAutenticacionService.java:36` dice «12 caracteres»; el código aplica 15 (`PoliticaPassword.MINIMO_SISTEMA`) | Código | Registrado. Corregir el comentario requiere tocar Java, así que **no se hizo** |
| D95 dice «longitud 12» | `docs/estado/DECISIONES_TECNICAS.md` | Registrado. `docs/estado/` no se modifica en esta fase |
| La Javadoc de `AuthController.login` sobre `X-Forwarded-For` no menciona staging | H-09 | Registrado |
| La Javadoc de la entidad `PoliticaAutenticacion` (líneas 11–15) dice «mínimo 12». El campo vale 15 y el *getter* aplica `max(15, …)`. El `DEFAULT` de la columna en la base sigue siendo 12. | Código y esquema | Registrado (lote 4). Sin efecto funcional, porque el *getter* lo eleva. |
| El encargo cita `identificadorValido()`; el método real es `isIdentificadorUnico()` | `Dtos.java:30` | Documentado con el nombre real en `MODULOS/01_SEGURIDAD/ARCHIVOS/03_DTOS_AUTENTICACION.md` |
| `CLAUDE.md` mantiene cifras de V8 (566 columnas, 30 triggers, 11 funciones) y 10 módulos | Fase 1, `05_TRAZABILIDAD_DOCUMENTAL_ESTADO.md` | Pendiente; requiere decidir si se corrige la sección de base de datos de `CLAUDE.md` |

## 5. Plan de corrección propuesto (requiere autorización)

Cada paso:
1. prueba que reproduce el comportamiento actual;
2. cambio mínimo;
3. `mvn -B -ntp test` y el `*IT` pertinente contra `Incidesec_test`;
4. prueba de arranque si cambia el backend (`backend/scripts/probar-arranque.ps1`);
5. sincronización con `/doc-sync-incidesec`;
6. un commit por hito, según `.claude/rules/git-workflow.md`.

| Orden | Hallazgo | Tipo de cambio | Archivos | Esfuerzo |
|---|---|---|---|---|
| 1 | H-09 | Verificación manual en la demo; sin código | — | Bajo |
| 2 | H-14 | `catch DataAccessException` → 503 | `SesionCookieFilter`, `SesionCookieFilterTest` | Bajo |
| 3 | H-08 | Constante compartida de rutas públicas | `SecurityConfig`, `SesionCookieFilter`, prueba | Bajo |
| 4 | H-13 | `toString` de `TokenRotado` | `SesionService`, `FugasDeSecretosTest` | Mínimo |
| 5 | H-11 | Restringir la exención a las rutas públicas | `SesionCookieFilter`, prueba (revisar antes scripts y Postman) | Bajo |
| 6 | H-10 | Escapar en `escribir` | `SecurityConfig`, `SecurityConfigTest` | Bajo |
| 7 | H-03 (primer paso) y H-04 | Proyecciones propias en lugar de DTO web | `AgenteRepositorio`, `WazuhPullService`, `RiesgoRepositorio`, `SenalRepositorio` y sus servicios | Medio |
| 8 | H-01, H-02 | Inversión de dependencias | Ver §3 | Medio |
| 9 | H-21 | Validación de `ventanaMinutos`, `maxClaves` y `maxAuditoriaFallos` | `SeguridadProperties`, `SeguridadPropertiesTest` | Mínimo |
| 10 | H-20 | Prueba que fije `open-in-view=false`, o relectura del hash | Una prueba nueva o `EmisorSesion` | Bajo |
| 11 | H-22, H-24 | Claves de plataforma hasheadas; índice de `contarInicios` (requiere migración aprobada) | `PlataformaService`; SQL controlado | Bajo o medio |
| 12 | H-26 | `validarMfa` solo rechaza la **activación** de un método no disponible | `PoliticaAutenticacionService`, `SeguridadPoliticaIT` | Bajo |
| 13 | H-25 | BCrypt fuera del bloqueo en el cambio de contraseña | `CambioPasswordService` | Bajo |
| 14 | H-27 | Unificar `ReautenticacionRequest` | `FuentesDtos`, `FuenteController` | Mínimo |
| 15 | H-33 | Procedimiento documentado ya; después, diagnóstico o huella para el TOTP de plataforma | `PlataformaService` o `DiagnosticoClaveTotp`; quizá una migración | Bajo o medio |
| 16 | H-31 | Verificar el SQL de `PESSIMISTIC_WRITE` y fijarlo con una prueba, o auditar antes del bloqueo | Una IT nueva o `UsuarioAdminService` | Bajo |
| 17 | H-28 | Log de conflictos y de 5xx; validar `Mfa.maxIntentos` y `maxReenvios` | `GlobalExceptionHandler`, `SeguridadProperties` y sus pruebas | Bajo |
| 18 | H-35 | Decisión sobre el cambio obligatorio del administrador inicial; guardias al construir el *bean* | `BootstrapService`, `PerfilTestGuard`, `BootstrapRunner` | Bajo |
| 19 | H-34, H-36 | Mejoras menores de RBAC y MFA | Los servicios citados | Bajo |
| 20 | H-32 | Índice de auditoría (migración aprobada) | SQL controlado | Bajo |
| — | H-05, H-06, H-07, H-15, H-16, H-19, H-29, H-30 | Sin acción, o solo documentar | — | — |

### 5.1 Prioridades por tipo, para la corrección controlada (2026-11-20)

| Tipo | Hallazgos, en orden de prioridad | Criterio |
|---|---|---|
| **Problemas de seguridad** | H-09 (verificar), H-33, H-13, H-11, H-10, H-20, H-21, H-35 | Primero lo que puede dejar sin acceso o exponer un secreto; después la seguridad latente barata |
| **Errores funcionales o de comportamiento** | H-14, H-26, H-31, H-28, H-25 | Primero lo que produce respuestas incorrectas o bloqueos |
| **Consistencia y mantenimiento** | H-08, H-27, H-34, H-36, H-23 | Cambios mínimos con prueba |
| **Rendimiento** | H-24, H-32, H-29 | Solo con medición previa (`EXPLAIN`, carga) |
| **Compromisos arquitectónicos** | H-03 y H-04, H-01 y H-02, H-06, H-18, H-19, H-22, H-05, H-07, H-15 | Con autorización; el monolito modular se mantiene |
| **Documentales** | H-12, H-30 | Ya corregido o solo documentar |

Ningún paso convierte el sistema en microservicios ni crea aplicaciones nuevas. Todos mantienen el monolito modular.
