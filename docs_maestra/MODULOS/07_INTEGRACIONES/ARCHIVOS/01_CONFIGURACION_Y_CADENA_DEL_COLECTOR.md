# 07_INTEGRACIONES — Configuración y cadena de seguridad del colector

> Código: `integraciones/config/ColectorSecurityConfig.java` (138 líneas, 3 tipos, **6** métodos y constructores explícitos) y `integraciones/config/WazuhPullConfig.java` (103 líneas, 1 tipo, **7**). Verificado el 2026-11-24 sobre `main` en `198693f` con el código fuente y `javap -p`.
>
> Plantilla A–J: **A** identificación · **B** propósito · **C** entradas · **D** ejecución · **E** dependencias · **F** salida, efectos y errores · **G** escenarios · **H** justificación, seguridad y alternativas · **I** pruebas · **J** defensa.

## 1. `ColectorSecurityConfig` (`@Configuration`, líneas 37–138)

### 1.0 La clase

- **A.** `public class ColectorSecurityConfig`. Constantes públicas:
  - `AUTORIDAD = "COLECTOR_INGESTA"`, `AUTORIDAD_POLITICAS = "COLECTOR_POLITICAS"` y `AUTORIDAD_ORDENES = "COLECTOR_ORDENES"`;
  - `MAX_CUERPO_BYTES = 2 MiB` (100 eventos con metadatos de hasta 16 KiB caben con holgura).
  - Constructor implícito (no cuenta en el inventario).
- **B.** Crear una **segunda cadena de Spring Security**, separada de la de la aplicación web, solo para `/api/ingesta/**`: las rutas máquina a máquina del colector de correo (gateway Postfix/Rspamd) y de los colectores genéricos.
- **H.**
  - **Por qué existe:** un colector no tiene cookie de sesión ni token CSRF. Si estas rutas pasaran por la cadena web, habría que abrir excepciones de CSRF y aceptar dos formas de autenticación en la misma ruta.
  - **Aislamiento en las dos direcciones:** una sesión de navegador **no** sirve en `/api/ingesta/**` (esta cadena no lee la cookie) y una clave de API **no** sirve en el resto de la API (la cadena web no conoce `X-Incidesec-Api-Key`).
  - **Alternativa descartada:** un único `SecurityFilterChain` con un filtro condicional. Mezcla dos modelos de confianza y es más fácil equivocarse con el orden de los filtros.
  - El hallazgo H-01 propone este mismo patrón para `plataforma` (`../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`).
- **J.** «¿Por qué `@Order(1)`?» Spring evalúa las cadenas por orden y usa la primera cuyo `securityMatcher` coincide. Esta debe ganar a la cadena general para `/api/ingesta/**`.

### 1.1 Clase interna `ColectorAuthentication` (líneas 48–66)

| Elemento (líneas) | A–J resumido |
|---|---|
| `ColectorAuthentication(ContextoColector principal)` (51–55) | **B/D:** crea un `AbstractAuthenticationToken` con **una sola** autoridad, `"COLECTOR_" + principal.ambito()` (`COLECTOR_INGESTA`, `COLECTOR_POLITICAS` o `COLECTOR_ORDENES`), guarda el principal y lo marca autenticado. **H:** el ámbito de la clave (H-14, V8) se convierte en la autoridad: la cadena decide por ruta qué ámbito se exige. **I:** `PoliticasCorreoIT.cadaClaveSirveSoloParaSuFuncion…`, `ColectorIngestaIT.laClaveDeUnTipoNoSirveParaOtroContrato` |
| `getCredentials()` (57–60) | Devuelve `null`. **H:** la clave **nunca** queda en el `SecurityContext`, así que ningún registro de depuración puede imprimirla |
| `getPrincipal()` (62–65) | Devuelve el `ContextoColector` (organización, fuente, id de la credencial y ámbito). Los controladores lo reciben con `@AuthenticationPrincipal ContextoColector` |

- **J.** «¿Dónde está la clave después de autenticar?» En ninguna parte: el principal solo lleva identificadores.

### 1.2 `SecurityFilterChain cadenaColector(HttpSecurity, AutenticadorColector)` (líneas 70–85)

- **A.** `@Bean @Order(1)`, paquete privado, `throws Exception`.
- **B.** Configurar la cadena del colector.
- **C.** `HttpSecurity` (Spring) y `AutenticadorColector` (bean de `servicio`).
- **D.**
  1. `securityMatcher("/api/ingesta/**")`.
  2. Desactiva CSRF, CORS y la caché de peticiones; sesión `STATELESS`.
  3. Autorización por ruta:
     - `/api/ingesta/correo/politicas` y `/**` → `COLECTOR_POLITICAS`;
     - `/api/ingesta/correo/ordenes` y `/**` (incluye `/ordenes/contenido`) → `COLECTOR_ORDENES`;
     - cualquier otra (`/eventos`, `/correo`) → `COLECTOR_INGESTA`.
  4. `authenticationEntryPoint` → 401 `CLAVE_API_INVALIDA`; `accessDeniedHandler` → 403 `ACCESO_DENEGADO`, ambos con `SecurityConfig.escribir` (módulo `seguridad`).
  5. Añade `ColectorFilter` **antes** de `AuthorizationFilter`.
- **E.** `seguridad.config.SecurityConfig.escribir` (dependencia `integraciones → seguridad`).
- **F.** La cadena construida. Las 5 lambdas de configuración son sintéticas y no cuentan en el inventario: se explican aquí.
- **G.**
  - Clave `ORDENES` contra `POST /api/ingesta/correo` → 403.
  - Clave `INGESTA` contra `GET /api/ingesta/correo/politicas` → 403.
  - Sin cabecera → 401 (lo emite `ColectorFilter`, no el *entry point*).
- **H.** CORS desactivado porque ningún navegador debe llamar a estas rutas. `requestCache` desactivado: no hay redirección a un login.
- **I.** `PoliticasCorreoIT.cadaClaveSirveSoloParaSuFuncionYLaFuenteDeCorreoAdmiteUnSoloGateway`, `ColectorIngestaIT.limitesDeTamanoDeCuerpoYDeFrecuencia`.
- **J.** «¿Una clave POLITICAS puede publicar eventos falsos?» No: `/eventos` y `/correo` exigen `COLECTOR_INGESTA`.

### 1.3 Clase interna `ColectorFilter` (`OncePerRequestFilter`, líneas 88–137)

| Elemento (líneas) | Resumen |
|---|---|
| `ColectorFilter(AutenticadorColector)` (91–93) | Guarda el autenticador (trivial) |

#### `doFilterInternal(HttpServletRequest, HttpServletResponse, FilterChain)` (líneas 95–136)

- **A.** `@Override protected void`, `throws ServletException, IOException`.
- **B.** Rechazar barato lo que no debe procesarse, autenticar la clave y dejar el contexto de seguridad **solo** durante esta petición.
- **C.** La petición: método, `Transfer-Encoding`, `Content-Length`, la cabecera `X-Incidesec-Api-Key` (`ClaveApi.CABECERA`) y `getRemoteAddr()`.
- **D.**
  1. `OPTIONS` → 403 `ACCESO_DENEGADO` (no hay *preflight* CORS válido para máquinas).
  2. Si es `POST`:
     - con `Transfer-Encoding` → 411 `LONGITUD_REQUERIDA`;
     - sin `Content-Length` (`< 0`) → 411;
     - con más de 2 MiB → 413 `CUERPO_DEMASIADO_GRANDE`.
  3. `autenticador.autenticar(cabecera, ip)`:
     - `DataAccessException` (la base no responde) → 503 `COLECTOR_NO_DISPONIBLE`;
     - `ApiException` → su estado y código, con `Retry-After` si la excepción trae segundos (429).
  4. Crea un `SecurityContext` vacío con `ColectorAuthentication` y continúa la cadena.
  5. En `finally`, `SecurityContextHolder.clearContext()`.
- **E.** `AutenticadorColector.autenticar`, `ClaveApi.CABECERA`, `SecurityConfig.escribir`, `MAX_CUERPO_BYTES`.
- **F.** Respuestas 401, 403, 411, 413, 429 o 503 escritas **antes** de leer el cuerpo; o la petición sigue autenticada.
- **G.** Un gateway que envía `chunked` recibe 411 y debe mandar `Content-Length`. El adaptador Python (`gateway/adaptador/incidesec_adaptador.py`) lo hace.
- **H.**
  - **Acotar antes de leer:** con `Content-Length` obligatorio, el servidor rechaza un cuerpo enorme sin consumir memoria. Con `chunked` no se sabe el tamaño hasta leerlo.
  - **Fallo cerrado ante la base caída:** 503, nunca «autenticado por defecto».
  - **`clearContext` en `finally`:** el hilo del *pool* de Tomcat no conserva la identidad del colector para la siguiente petición.
  - **Límite:** la IP es la del socket. Detrás de un proxy todos los colectores comparten la IP del proxy en el cupo de fallos (H-09 de `ARQUITECTURA/01`; ver `04_HALLAZGOS.md` H-INT-10).
- **I.** `ColectorIngestaIT.limitesDeTamanoDeCuerpoYDeFrecuencia`, `credencialesInvalidasRevocadasVencidasOConFuenteInactivaRecibenElMismo401`.
- **J.** «¿Por qué 411 y no aceptar `chunked` con un contador?» Porque el contador exigiría envolver el `InputStream` y aun así leer hasta el límite. Exigir la longitud es más simple y el colector la conoce.

## 2. `WazuhPullConfig` (`@Configuration`, líneas 40–103)

### 2.0 La clase

- **A.** `public class WazuhPullConfig`. Constructor implícito. Sin campos.
- **B.** Fabricar los *beans* de las **conexiones salientes**: el validador de destinos, las asignaciones y la vinculación de Wazuh, el cifrado de credenciales V7, el servicio de credenciales salientes y el cliente PULL.
- **H.**
  - **Por qué no `@Service`:** estas clases son `final`, reciben configuración del **operador** (`@Value`) y algunas fallan en el arranque si la configuración es incoherente. Concentrarlas aquí deja en un solo sitio las decisiones de confianza.
  - **Apagado por defecto:** `incidesec.integraciones.wazuh.pull-habilitado=false`. Sin el cliente habilitado no se crea `ClienteHttpsFijado` ni se lee el almacén TLS.
  - **Nunca *trust-all*:** la confianza TLS es la del JDK o un PKCS12 del operador.
- **J.** «¿Un ADMIN de una organización puede cambiar los puertos salientes?» No: son propiedades del servidor, no datos de una fuente.

### 2.1 Métodos

| # | Método (líneas) | Propiedades leídas | Qué crea y por qué |
|---|---|---|---|
| 1 | `DestinoSaliente destinoSaliente(List<Integer> puertos, List<String> confiables)` (43–51) | `incidesec.integraciones.salientes.puertos` (por defecto `443,9200,55000`) y `.confiables` (vacío) | Convierte cada `host:puerto[=ip]` con `Confiable.de` e inyecta `DestinoSaliente::resolutorSistema`. Una entrada mal formada aborta el arranque (`IllegalStateException`) |
| 2 | `AsignacionesWazuh asignacionesWazuh(String config)` (54–57) | `incidesec.integraciones.wazuh.asignaciones` (`INCIDESEC_WAZUH_ASIGNACIONES`) | Un agente asignado a dos organizaciones, o una instancia dedicada a dos, **aborta el arranque** |
| 3 | `VinculacionWazuh vinculacionWazuh(FuenteRepositorio, AsignacionesWazuh)` (59–62) | — | Lo usan `WazuhPullService`, `VerificacionWazuhService` y `agentes.AgenteService` (H-03) |
| 4 | `CifradoCredenciales cifradoCredenciales(String clave, String archivo, String anteriores)` (65–72) | `incidesec.integraciones.credenciales.clave`, `.clave-archivo` y `.claves-anteriores` | Si la clave directa está vacía y hay archivo, lee el archivo (`Files.readString(...).strip()`). **Sin clave:** el cifrado queda «no disponible» y el registro de credenciales responde 503. **Clave inválida:** falla el arranque. El valor nunca se registra |
| 5 | `CredencialSalienteService credencialSalienteService(…)` (74–78) | — | Es el `AlmacenCredenciales` que consulta el cliente PULL (V7) |
| 6 | `WazuhPullService wazuhPullService(boolean habilitado, String almacen, String claveAlmacen, …)` (80–89) | `incidesec.integraciones.wazuh.pull-habilitado`, `.truststore` y `.truststore-password` | Con el cliente habilitado: `fabricaTls` y `new ClienteHttpsFijado(tls, 2 MiB, 5000 ms, 15000 ms, 30000 ms)`. Inyecta `System::getenv` (referencias `env:INCIDESEC_WAZUH_CRED_*`) y `Clock.systemUTC()` |
| 7 | `static SSLSocketFactory fabricaTls(String almacen, String clave)` (91–102) | — | Sin almacén: `SSLContext.getDefault()`. Con almacén: carga un **PKCS12**, inicializa un `TrustManagerFactory` y crea un contexto `TLS` sin gestor de claves (no hay certificado de cliente) |

**A–J común de la tabla:**
- **A.** Métodos `@Bean` de paquete; `fabricaTls` es estático y `throws Exception`.
- **C/F.** Reciben propiedades y *beans*; devuelven el *bean*. Los errores de configuración **impiden arrancar** (fallo temprano y visible).
- **E.** Spring (`@Value`), `java.nio.file.Files`, JCA (`KeyStore`, `TrustManagerFactory`, `SSLContext`).
- **G.** Laboratorio: `INCIDESEC_WAZUH_TRUSTSTORE` con la CA del Wazuh de pruebas y `INCIDESEC_INTEGRACIONES_SALIENTES_CONFIABLES=wazuh.lab:9200=100.x.y.z` (Tailscale).
- **H.** La política de confianza es del operador y se fija al arrancar: ni un usuario ni una fuente pueden relajarla.
- **I.** Indirectas: `WazuhPullIT`, `CifradoCredencialesTest.sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque`, `AsignacionesWazuhTest.unaConfiguracionContradictoriaOMalFormadaAbortaElArranque`, `DestinoSalienteTest.laConfiguracionDeDestinosFijadosEsEstricta`.
- **J.** «¿Por qué el cliente PULL existe aunque esté apagado?» El *bean* `WazuhPullService` siempre se crea (con `http = null`). Así `FuenteController.capacidades` puede informar `wazuhPullHabilitado=false` y los endpoints responden 503 `WAZUH_PULL_DESHABILITADO` en lugar de 404.

## 3. Preguntas de defensa del archivo

1. **«¿Qué pasa si alguien manda 50 MB al endpoint de ingesta?»** `ColectorFilter` responde 413 con solo mirar `Content-Length`, sin leer el cuerpo.
2. **«¿Puede un usuario del navegador llamar a `/api/ingesta/eventos` con su sesión?»** No. La cadena del colector no lee la cookie y exige una clave `isc_…` válida.
3. **«¿Dónde se configura la CA de Wazuh?»** En `incidesec.integraciones.wazuh.truststore` (PKCS12). Sin ella se usa la confianza del JDK; nunca se desactiva la verificación.
