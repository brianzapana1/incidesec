# 01_SEGURIDAD — Índice de métodos y cobertura

Este índice registra **cada tipo, constructor y método declarado** en los 70 archivos de `backend/src/main/java/com/incidesec/backend/seguridad/` y su estado de documentación. Sirve para detectar omisiones: un archivo solo es `EXPLICADO_COMPLETO` si **todos** sus elementos lo son.

Última actualización: 2026-11-20, HEAD `2fd509b` (lote 5, cierre del módulo). La skill `/doc-sync-incidesec` lo actualiza **solo** en las filas afectadas por un cambio (ver `.claude/skills/doc-sync-incidesec/SKILL.md`).

## 0. Método, estados y límites del inventario

**Cómo se generó.** Se ejecutó un extractor en Python sobre el código fuente, sin compilar:
1. un escáner elimina los comentarios, las cadenas y los caracteres literales;
2. se cuentan las llaves;
3. se detectan las declaraciones `class`, `record`, `interface` y `enum`, y los constructores, constructores compactos y métodos **del nivel directo** de cada tipo.

El script está en el directorio temporal de la sesión y no se versiona.

**Verificación con el compilador (2026-11-20, lote 5).** Se ejecutó `javap -p` (JDK 21) sobre las 111 clases compiladas de `backend/target/classes/com/incidesec/backend/seguridad/`. Ningún fuente de `seguridad/` era más reciente que su `.class`. Se compararon, archivo por archivo, los nombres de los constructores y métodos de `javap` con las filas de este índice:
- **2 filas falsas eliminadas:** `FactorMfaRepositorio.inst` (líneas 29 y 30). Eran **llamadas** a `JdbcDesafioRepositorio.inst`, importado estáticamente, dentro de la lambda `MAPPER`, no declaraciones;
- **diferencias esperadas, no contadas como elementos explícitos:** los constructores por defecto implícitos (`SecurityConfig`, `GlobalExceptionHandler` y otros sin constructor en el fuente), el método puente `Sesion.getId()` (por `Persistable<UUID>`), los 95 métodos sintéticos `lambda$...`, los bloques `static {}` y los miembros implícitos de los 47 records (constructor canónico, accesores, `equals`, `hashCode` y `toString` no redefinido);
- **ningún método explícito** de `javap` falta en el índice.

Resultado: **111 tipos** (54 clases, 47 records y 10 interfaces; 0 enums) y **464** constructores y métodos explícitos.

**Lo que el inventario NO lista como filas**, aunque la documentación sí los explique cuando son relevantes:

| Elemento no listado | Motivo |
|---|---|
| Componentes de record | Aparecen en la firma del tipo |
| Métodos **implícitos** de los records (accesores, `equals`, `hashCode`, `toString` generado) | No están escritos en el fuente; se documentan en una sección «métodos implícitos» del tipo |
| Lambdas | Se documentan dentro del método que las contiene |
| Atributos y constantes | Se documentan en la sección de la clase |
| Métodos de clases anónimas o internas de un método | No se detectan; no se localizó ninguno en `seguridad`, pero no se verificó exhaustivamente |

**Fiabilidad.** El extractor es un análisis por expresiones regulares; desde el lote 5 su resultado está **contrastado con `javap -p`** (párrafo anterior), que es la fuente de verdad para el recuento.

**Estados:**

| Estado | Significado |
|---|---|
| `INVENTARIADO` | Existe la fila; no hay explicación propia (solo la responsabilidad del archivo en `01_INVENTARIO_Y_RESPONSABILIDADES.md`) |
| `EXPLICACION_PARCIAL` | Archivo leído completo y explicado a nivel de flujo (`03_FLUJOS_COMPLETOS.md`, `02_MAPA_DE_DEPENDENCIAS.md`), **sin** la plantilla A–J por método, o con alguna parte sin cubrir |
| `EXPLICADO_COMPLETO` | Sección localizable con la plantilla por método (identificación, propósito, entradas, ejecución, dependencias, salida, ejemplo, justificación, pruebas y defensa). En los métodos triviales (*getters*, *setters*, delegaciones de una línea, fábricas de error), los apartados se condensan en una fila de tabla con un A–J común del bloque, sin omitir ninguna expresión ni ningún método. |
| `POR_VERIFICAR` | Explicado, pero con una afirmación pendiente de comprobar (va en «Observaciones») |

**Plantilla por método** (aplica a todos los módulos futuros):
- **A.** Identificación (firma, contenedor, ruta, líneas, modificadores, retorno, anotaciones).
- **B.** Propósito.
- **C.** Entradas.
- **D.** Ejecución paso a paso.
- **E.** Dependencias.
- **F.** Salida y efectos.
- **G.** Ejemplo o escenarios.
- **H.** Justificación.
- **I.** Pruebas.
- **J.** Defensa, al final de cada archivo.

## 1. Totales (2026-11-20, tras el lote 5)

**Criterio de cálculo.**
- Un **elemento** es un tipo (clase, record o interfaz, incluidos los anidados) o un constructor o método **explícito** del fuente. El recuento está verificado con `javap -p` (§0).
- Un **método completo** es uno con el estado `EXPLICADO_COMPLETO`. Un `EXPLICACION_PARCIAL` **no** cuenta como completo.
- **% métodos** = métodos completos / métodos totales × 100.
- Un **archivo completo** es uno con **todas** sus filas (tipos y métodos) en `EXPLICADO_COMPLETO`.
- **% archivos** = archivos completos / 70 × 100.
- Los miembros implícitos de los records y las lambdas **no** son filas: se explican dentro de su contenedor (§0).

| Medida | Antes del lote 5 (2026-11-19) | Después (2026-11-20) | Porcentaje |
|---|---:|---:|---:|
| Archivos Java | 70 | 70 | — |
| Tipos | 111 | 111 | — |
| Constructores y métodos | 466 (2 filas falsas) | **464** | — |
| Archivos completos | 28 | **70** | **100,0 %** |
| Archivos parciales | 4 | 0 | 0,0 % |
| Archivos solo inventariados | 38 | 0 | 0,0 % |
| Métodos completos | 177 | **464** | **100,0 %** (464/464) |
| Métodos parciales | 19 | 0 | 0,0 % |
| Métodos solo inventariados | 270 | 0 | 0,0 % |

Porcentajes de partida recalculados sobre el recuento correcto: archivos, 28/70 = 40,0 %; métodos, 177/464 = 38,1 % (el informe anterior daba 38,0 % sobre 466).

**Archivos completados en el lote 5 (42):**
- **Grupo A (`ARCHIVOS/10`):** `ApiException`, `ApiError`, `GlobalExceptionHandler`, `AuditoriaService`, `AuditoriaConsultaService`, `EventoAuditoria`, `EventoAuditoriaRepository` y `MarcaTiempo`.
- **Grupo B (`ARCHIVOS/11` y `12`):** `Permisos`, `Permiso`, `Rol`, `Usuario`, `Organizacion`, `PermisoRepository`, `RolRepository`, `OrganizacionRepository`, `RolAdminService`, `UsuarioAdminService` y `AdminController`.
- **Grupo C (`ARCHIVOS/13`, `14` y `15`), 18 archivos: los 17 de `mfa/` y `web/MfaController`:** `Base32`, `Totp`, `MfaCripto`, `Desafio`, `DesafioRepositorio`, `JdbcDesafioRepositorio`, `FactorMfa`, `FactorMfaRepositorio`, `MfaDisponibilidad`, `GuardiaSmtpRelajado`, `GuardiaTotpLaboratorio`, `DiagnosticoClaveTotp`, `VerificacionSmtp`, `MfaMailer`, `SmtpMfaMailer`, `MfaEnvioException`, `MfaService` y `MfaController`.
- **Grupo D (`ARCHIVOS/16`):** `BootstrapRunner`, `BootstrapService`, `PerfilTestGuard` y `LimpiezaSesionesJob`.
- **Grupo E (`ARCHIVOS/17`):** `Dtos` (los 20 records restantes y sus 7 `toString`).

Recuento: 8 + 11 + 18 + 4 + 1 (`Dtos`) = **42** archivos (los 38 solo inventariados y los 4 parciales). Total del módulo: 28 + 42 = **70**.

**Pendientes `POR_VERIFICAR`** (afirmaciones concretas, no elementos sin documentar; no bajan la cobertura):
- `SesionAuthentication.getName()`, heredado;
- el texto exacto del 400 de `isIdentificadorUnico`;
- el comportamiento de Jackson con las propiedades desconocidas;
- cómo se resuelve `Authentication` en `AuthController.me`;
- el uso real de los índices (`buscarPorCorreo`, `contarInicios` y la consulta de auditoría), sin `EXPLAIN`;
- la cláusula SQL que genera `PESSIMISTIC_WRITE` en PostgreSQL (H-31);
- si existe un disparador de `updated_at` en `roles`;
- la prueba del 413 `ARCHIVO_DEMASIADO_GRANDE` en otros módulos.

## 1.1 Verificación del inventario automático

| Lote | Archivos contrastados a mano | Resultado |
|---|---|---|
| 1 y 2 | 13 | Coincide; el extractor se corrigió dos veces antes (cabeceras de record en varias líneas y la cadena `"/**"` confundida con un comentario) |
| 3 | 8: `EmisorSesion`, `ResultadoLogin`, `RotadorSesion`, `LimitadorLogin` (con `Cupo` y `Ventana`), `Sesion`, `SesionRepository`, `UsuarioRepository` y `SeguridadProperties` (7 records y el constructor compacto `Login`) | Coincide: ningún tipo, constructor ni método omitido |
| 4 | 9: los archivos del lote 4 (`PoliticaAutenticacion`, con 36 elementos: 2 constructores, `porDefecto` y 32 *getters* y *setters*) | Coincide |
| 5 | Los 70 archivos, con `javap -p` sobre `target/classes` | 2 filas falsas eliminadas (`FactorMfaRepositorio.inst`); el resto coincide |

El extractor **no** lista los componentes, los métodos implícitos de los records ni las lambdas. Esos elementos se documentan dentro de su contenedor (ver §0).

## 1.2 Registro de cambios del índice

| Fecha | Cambio |
|---|---|
| 2026-11-19 | Creación (lotes 1 y 2) |
| 2026-11-19 | Lote 3: 8 archivos pasan a `EXPLICADO_COMPLETO` (`ARCHIVOS/05`, `06` y `07`); observaciones H-20 a H-24 |
| 2026-11-19 | Lote 4: 9 archivos y 4 records de `Dtos` pasan a `EXPLICADO_COMPLETO` (`ARCHIVOS/08` y `09`); observaciones H-25 a H-27 |
| 2026-11-20 | Lote 5 (cierre): verificación con `javap`; 2 filas falsas eliminadas; 42 archivos pasan a `EXPLICADO_COMPLETO` (`ARCHIVOS/10` a `17`); observaciones O-5.1 a O-5.22, consolidadas como H-28 a H-36 |

## 2. Resumen por archivo

| Archivo | Elementos inventariados | Explicados completos | Estado del archivo |
|---|---|---|---|
| `Permisos.java` | 2 | 2 | EXPLICADO_COMPLETO |
| `config/SecurityConfig.java` | 7 | 7 | EXPLICADO_COMPLETO |
| `config/SeguridadProperties.java` | 10 | 10 | EXPLICADO_COMPLETO |
| `entidad/EventoAuditoria.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `entidad/HistorialContrasena.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `entidad/MarcaTiempo.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `entidad/Organizacion.java` | 10 | 10 | EXPLICADO_COMPLETO |
| `entidad/Permiso.java` | 6 | 6 | EXPLICADO_COMPLETO |
| `entidad/PoliticaAutenticacion.java` | 36 | 36 | EXPLICADO_COMPLETO |
| `entidad/Rol.java` | 8 | 8 | EXPLICADO_COMPLETO |
| `entidad/Sesion.java` | 13 | 13 | EXPLICADO_COMPLETO |
| `entidad/Usuario.java` | 18 | 18 | EXPLICADO_COMPLETO |
| `mfa/Base32.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `mfa/Desafio.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `mfa/DesafioRepositorio.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `mfa/DiagnosticoClaveTotp.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `mfa/FactorMfa.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `mfa/FactorMfaRepositorio.java` | 16 | 16 | EXPLICADO_COMPLETO |
| `mfa/GuardiaSmtpRelajado.java` | 5 | 5 | EXPLICADO_COMPLETO |
| `mfa/GuardiaTotpLaboratorio.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `mfa/JdbcDesafioRepositorio.java` | 12 | 12 | EXPLICADO_COMPLETO |
| `mfa/MfaCripto.java` | 17 | 17 | EXPLICADO_COMPLETO |
| `mfa/MfaDisponibilidad.java` | 11 | 11 | EXPLICADO_COMPLETO |
| `mfa/MfaEnvioException.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `mfa/MfaMailer.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `mfa/MfaService.java` | 29 | 29 | EXPLICADO_COMPLETO |
| `mfa/SmtpMfaMailer.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `mfa/Totp.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `mfa/VerificacionSmtp.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `repositorio/EventoAuditoriaRepository.java` | 1 | 1 | EXPLICADO_COMPLETO |
| `repositorio/HistorialContrasenaRepository.java` | 2 | 2 | EXPLICADO_COMPLETO |
| `repositorio/OrganizacionRepository.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `repositorio/PermisoRepository.java` | 2 | 2 | EXPLICADO_COMPLETO |
| `repositorio/PoliticaAutenticacionRepository.java` | 1 | 1 | EXPLICADO_COMPLETO |
| `repositorio/RolRepository.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `repositorio/SesionRepository.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `repositorio/UsuarioRepository.java` | 14 | 14 | EXPLICADO_COMPLETO |
| `seguridad/ProteccionCsrf.java` | 6 | 6 | EXPLICADO_COMPLETO |
| `seguridad/RotadorSesion.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `seguridad/SesionAutenticador.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `seguridad/SesionAuthentication.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `seguridad/SesionCookieFilter.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `seguridad/SesionCookies.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `seguridad/UsuarioAutenticado.java` | 1 | 1 | EXPLICADO_COMPLETO |
| `servicio/AuditoriaConsultaService.java` | 6 | 6 | EXPLICADO_COMPLETO |
| `servicio/AuditoriaService.java` | 11 | 11 | EXPLICADO_COMPLETO |
| `servicio/AuthService.java` | 6 | 6 | EXPLICADO_COMPLETO |
| `servicio/BootstrapRunner.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `servicio/BootstrapService.java` | 5 | 5 | EXPLICADO_COMPLETO |
| `servicio/CambioPasswordService.java` | 5 | 5 | EXPLICADO_COMPLETO |
| `servicio/EmisorSesion.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `servicio/LimitadorLogin.java` | 10 | 10 | EXPLICADO_COMPLETO |
| `servicio/LimpiezaSesionesJob.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `servicio/PerfilTestGuard.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `servicio/PoliticaAutenticacionService.java` | 14 | 14 | EXPLICADO_COMPLETO |
| `servicio/PoliticaPassword.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `servicio/PoliticaVencimiento.java` | 6 | 6 | EXPLICADO_COMPLETO |
| `servicio/ResultadoLogin.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `servicio/RolAdminService.java` | 13 | 13 | EXPLICADO_COMPLETO |
| `servicio/SesionService.java` | 12 | 12 | EXPLICADO_COMPLETO |
| `servicio/TokenService.java` | 5 | 5 | EXPLICADO_COMPLETO |
| `servicio/UsuarioAdminService.java` | 17 | 17 | EXPLICADO_COMPLETO |
| `web/AdminController.java` | 15 | 15 | EXPLICADO_COMPLETO |
| `web/ApiError.java` | 3 | 3 | EXPLICADO_COMPLETO |
| `web/ApiException.java` | 10 | 10 | EXPLICADO_COMPLETO |
| `web/AuthController.java` | 6 | 6 | EXPLICADO_COMPLETO |
| `web/GlobalExceptionHandler.java` | 9 | 9 | EXPLICADO_COMPLETO |
| `web/MfaController.java` | 14 | 14 | EXPLICADO_COMPLETO |
| `web/SeguridadController.java` | 4 | 4 | EXPLICADO_COMPLETO |
| `web/dto/Dtos.java` | 47 | 47 | EXPLICADO_COMPLETO |

## 3. Inventario por elemento

Columnas: archivo (relativo a `backend/src/main/java/com/incidesec/backend/seguridad/`), línea, clase de elemento, nombre, firma (sin anotaciones), estado, documento y observaciones.

| Archivo | Línea | Elemento | Nombre | Firma | Estado | Documento | Observaciones |
|---|---|---|---|---|---|---|---|
| `Permisos.java` | 6 | TIPO | `class Permisos` | `public final class Permisos` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `Permisos.java` | 108 | CONSTRUCTOR | `Permisos.Permisos` | `private Permisos()` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `config/SecurityConfig.java` | 42 | TIPO | `class SecurityConfig` | `public class SecurityConfig` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SecurityConfig.java` | 49 | METODO | `SecurityConfig.filtros` | `SecurityFilterChain filtros(HttpSecurity http, SesionAutenticador autenticador, SesionCookies cookies, SeguridadProperties props, org.springframework.beans.factory.ObjectProvider<com.incidesec.backend.plataforma.web.PlataformaSesi` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SecurityConfig.java` | 85 | METODO | `SecurityConfig.decision` | `private static AuthorizationDecision decision(org.springframework.security.core.Authentication auth, String... restringidas)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SecurityConfig.java` | 92 | METODO | `SecurityConfig.passwordEncoder` | `PasswordEncoder passwordEncoder(SeguridadProperties props, Environment env)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SecurityConfig.java` | 101 | METODO | `SecurityConfig.cors` | `CorsConfigurationSource cors(SeguridadProperties props)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SecurityConfig.java` | 115 | METODO | `SecurityConfig.validarOrigenes` | `static void validarOrigenes(List<String> origenes)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SecurityConfig.java` | 126 | METODO | `SecurityConfig.escribir` | `public static void escribir(HttpServletResponse res, int estado, String codigo, String mensaje) throws IOException` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `config/SeguridadProperties.java` | 9 | TIPO | `record SeguridadProperties` | `public record SeguridadProperties( Sesion sesion, Cors cors, Login login, Mfa mfa, Bootstrap bootstrap, int bcryptStrength)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 23 | TIPO | `record Sesion` | `public record Sesion(long inactividadSegundos, boolean limpiezaActiva, long retencionDias, long ttlMinutos, boolean bearerHabilitado, boolean modoLocal, Cookie cookie)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 30 | TIPO | `record Cookie` | `public record Cookie(boolean secure, String nombre)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 33 | TIPO | `record Cors` | `public record Cors(List<String> origins)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 41 | TIPO | `record Login` | `public record Login(int maxIntentosCuenta, int maxIntentosIp, long ventanaMinutos, int maxClaves, int maxIntentosCuentaGlobal, int maxAuditoriaFallos)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 45 | CONSTRUCTOR_COMPACTO | `Login.Login` | `public Login {` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md | No valida ventanaMinutos, maxClaves ni maxAuditoriaFallos (H-21) |
| `config/SeguridadProperties.java` | 57 | TIPO | `record Mfa` | `public record Mfa(String secret, String totpKey, long ttlMinutos, int maxIntentos, int maxReenvios, long intervaloReenvioSegundos, String remitente, int maxVerificacionesIp)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 62 | METODO | `Mfa.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 68 | TIPO | `record Bootstrap` | `public record Bootstrap(boolean enabled, String orgDominio, String orgId, String orgNombre, String adminCorreo, String adminNombre, String adminPassword)` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `config/SeguridadProperties.java` | 71 | METODO | `Bootstrap.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/07_SEGURIDADPROPERTIES.md |  |
| `entidad/EventoAuditoria.java` | 19 | TIPO | `class EventoAuditoria` | `public class EventoAuditoria` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/EventoAuditoria.java` | 51 | CONSTRUCTOR | `EventoAuditoria.EventoAuditoria` | `protected EventoAuditoria()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/EventoAuditoria.java` | 54 | CONSTRUCTOR | `EventoAuditoria.EventoAuditoria` | `public EventoAuditoria(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String despues, UUID correlacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/EventoAuditoria.java` | 65 | METODO | `EventoAuditoria.getId` | `public UUID getId() { return id; } }` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/HistorialContrasena.java` | 16 | TIPO | `class HistorialContrasena` | `public class HistorialContrasena` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `entidad/HistorialContrasena.java` | 34 | CONSTRUCTOR | `HistorialContrasena.HistorialContrasena` | `protected HistorialContrasena()` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `entidad/HistorialContrasena.java` | 37 | CONSTRUCTOR | `HistorialContrasena.HistorialContrasena` | `public HistorialContrasena(UUID organizacionId, UUID usuarioId, String passwordHash)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `entidad/HistorialContrasena.java` | 43 | METODO | `HistorialContrasena.getPasswordHash` | `public String getPasswordHash() { return passwordHash; } }` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md | Sin uso en main ni test (H-23) |
| `entidad/MarcaTiempo.java` | 13 | TIPO | `class MarcaTiempo` | `public final class MarcaTiempo` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/MarcaTiempo.java` | 17 | CONSTRUCTOR | `MarcaTiempo.MarcaTiempo` | `private MarcaTiempo()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/MarcaTiempo.java` | 21 | METODO | `MarcaTiempo.siguiente` | `public static Instant siguiente()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `entidad/Organizacion.java` | 15 | TIPO | `class Organizacion` | `public class Organizacion` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 33 | CONSTRUCTOR | `Organizacion.Organizacion` | `protected Organizacion()` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 36 | CONSTRUCTOR | `Organizacion.Organizacion` | `public Organizacion(String nombre, String dominio)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 41 | METODO | `Organizacion.getId` | `public UUID getId() { return id; } public String getNombre() { return nombre; } public String getDominio() { return dominio; } public boolean isActiva() { return activa; } public void setActiva(boolean activa) { this.activa = acti` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 42 | METODO | `Organizacion.getNombre` | `public String getNombre() { return nombre; } public String getDominio() { return dominio; } public boolean isActiva() { return activa; } public void setActiva(boolean activa) { this.activa = activa; } public Instant getDeletedAt()` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 43 | METODO | `Organizacion.getDominio` | `public String getDominio() { return dominio; } public boolean isActiva() { return activa; } public void setActiva(boolean activa) { this.activa = activa; } public Instant getDeletedAt() { return deletedAt; } public boolean estaVig` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 44 | METODO | `Organizacion.isActiva` | `public boolean isActiva() { return activa; } public void setActiva(boolean activa) { this.activa = activa; } public Instant getDeletedAt() { return deletedAt; } public boolean estaVigente() { return activa && deletedAt == null; } ` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 45 | METODO | `Organizacion.setActiva` | `public void setActiva(boolean activa) { this.activa = activa; } public Instant getDeletedAt() { return deletedAt; } public boolean estaVigente() { return activa && deletedAt == null; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md | Sin llamadores (PlataformaRepositorio usa SQL); H-23 |
| `entidad/Organizacion.java` | 46 | METODO | `Organizacion.getDeletedAt` | `public Instant getDeletedAt() { return deletedAt; } public boolean estaVigente() { return activa && deletedAt == null; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Organizacion.java` | 49 | METODO | `Organizacion.estaVigente` | `public boolean estaVigente() { return activa && deletedAt == null; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Permiso.java` | 15 | TIPO | `class Permiso` | `public class Permiso` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Permiso.java` | 27 | CONSTRUCTOR | `Permiso.Permiso` | `protected Permiso()` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Permiso.java` | 30 | CONSTRUCTOR | `Permiso.Permiso` | `public Permiso(String codigo, String descripcion)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Permiso.java` | 35 | METODO | `Permiso.getId` | `public UUID getId() { return id; } public String getCodigo() { return codigo; } public String getDescripcion() { return descripcion; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Permiso.java` | 36 | METODO | `Permiso.getCodigo` | `public String getCodigo() { return codigo; } public String getDescripcion() { return descripcion; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Permiso.java` | 37 | METODO | `Permiso.getDescripcion` | `public String getDescripcion() { return descripcion; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/PoliticaAutenticacion.java` | 18 | TIPO | `class PoliticaAutenticacion` | `public class PoliticaAutenticacion` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 76 | CONSTRUCTOR | `PoliticaAutenticacion.PoliticaAutenticacion` | `protected PoliticaAutenticacion()` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 79 | CONSTRUCTOR | `PoliticaAutenticacion.PoliticaAutenticacion` | `public PoliticaAutenticacion(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 84 | METODO | `PoliticaAutenticacion.porDefecto` | `public static PoliticaAutenticacion porDefecto(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 88 | METODO | `PoliticaAutenticacion.getOrganizacionId` | `public UUID getOrganizacionId() { return organizacionId; } public boolean isRotacionHabilitada() { return rotacionHabilitada; } public void setRotacionHabilitada(boolean v) { this.rotacionHabilitada = v; } public int getRotacionIn` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 89 | METODO | `PoliticaAutenticacion.isRotacionHabilitada` | `public boolean isRotacionHabilitada() { return rotacionHabilitada; } public void setRotacionHabilitada(boolean v) { this.rotacionHabilitada = v; } public int getRotacionIntervaloValor() { return rotacionIntervaloValor; } public vo` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 90 | METODO | `PoliticaAutenticacion.setRotacionHabilitada` | `public void setRotacionHabilitada(boolean v) { this.rotacionHabilitada = v; } public int getRotacionIntervaloValor() { return rotacionIntervaloValor; } public void setRotacionIntervaloValor(int v) { this.rotacionIntervaloValor = (` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 91 | METODO | `PoliticaAutenticacion.getRotacionIntervaloValor` | `public int getRotacionIntervaloValor() { return rotacionIntervaloValor; } public void setRotacionIntervaloValor(int v) { this.rotacionIntervaloValor = (short) v; } public String getRotacionIntervaloUnidad() { return rotacionInterv` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 92 | METODO | `PoliticaAutenticacion.setRotacionIntervaloValor` | `public void setRotacionIntervaloValor(int v) { this.rotacionIntervaloValor = (short) v; } public String getRotacionIntervaloUnidad() { return rotacionIntervaloUnidad; } public void setRotacionIntervaloUnidad(String v) { this.rotac` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 93 | METODO | `PoliticaAutenticacion.getRotacionIntervaloUnidad` | `public String getRotacionIntervaloUnidad() { return rotacionIntervaloUnidad; } public void setRotacionIntervaloUnidad(String v) { this.rotacionIntervaloUnidad = v; } public Instant getRotacionActivadaAt() { return rotacionActivada` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 94 | METODO | `PoliticaAutenticacion.setRotacionIntervaloUnidad` | `public void setRotacionIntervaloUnidad(String v) { this.rotacionIntervaloUnidad = v; } public Instant getRotacionActivadaAt() { return rotacionActivadaAt; } public void setRotacionActivadaAt(Instant v) { this.rotacionActivadaAt = ` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 95 | METODO | `PoliticaAutenticacion.getRotacionActivadaAt` | `public Instant getRotacionActivadaAt() { return rotacionActivadaAt; } public void setRotacionActivadaAt(Instant v) { this.rotacionActivadaAt = v; } public int getLongitudMinima() { return Math.max(15, longitudMinima); } public voi` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 96 | METODO | `PoliticaAutenticacion.setRotacionActivadaAt` | `public void setRotacionActivadaAt(Instant v) { this.rotacionActivadaAt = v; } public int getLongitudMinima() { return Math.max(15, longitudMinima); } public void setLongitudMinima(int v) { this.longitudMinima = (short) v; } public` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 98 | METODO | `PoliticaAutenticacion.getLongitudMinima` | `public int getLongitudMinima() { return Math.max(15, longitudMinima); } public void setLongitudMinima(int v) { this.longitudMinima = (short) v; } public boolean isExigirMayusculas() { return exigirMayusculas; } public void setExig` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 99 | METODO | `PoliticaAutenticacion.setLongitudMinima` | `public void setLongitudMinima(int v) { this.longitudMinima = (short) v; } public boolean isExigirMayusculas() { return exigirMayusculas; } public void setExigirMayusculas(boolean v) { this.exigirMayusculas = v; } public boolean is` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 100 | METODO | `PoliticaAutenticacion.isExigirMayusculas` | `public boolean isExigirMayusculas() { return exigirMayusculas; } public void setExigirMayusculas(boolean v) { this.exigirMayusculas = v; } public boolean isExigirMinusculas() { return exigirMinusculas; } public void setExigirMinus` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 101 | METODO | `PoliticaAutenticacion.setExigirMayusculas` | `public void setExigirMayusculas(boolean v) { this.exigirMayusculas = v; } public boolean isExigirMinusculas() { return exigirMinusculas; } public void setExigirMinusculas(boolean v) { this.exigirMinusculas = v; } public boolean is` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 102 | METODO | `PoliticaAutenticacion.isExigirMinusculas` | `public boolean isExigirMinusculas() { return exigirMinusculas; } public void setExigirMinusculas(boolean v) { this.exigirMinusculas = v; } public boolean isExigirNumeros() { return exigirNumeros; } public void setExigirNumeros(boo` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 103 | METODO | `PoliticaAutenticacion.setExigirMinusculas` | `public void setExigirMinusculas(boolean v) { this.exigirMinusculas = v; } public boolean isExigirNumeros() { return exigirNumeros; } public void setExigirNumeros(boolean v) { this.exigirNumeros = v; } public boolean isExigirSimbol` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 104 | METODO | `PoliticaAutenticacion.isExigirNumeros` | `public boolean isExigirNumeros() { return exigirNumeros; } public void setExigirNumeros(boolean v) { this.exigirNumeros = v; } public boolean isExigirSimbolos() { return exigirSimbolos; } public void setExigirSimbolos(boolean v) {` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 105 | METODO | `PoliticaAutenticacion.setExigirNumeros` | `public void setExigirNumeros(boolean v) { this.exigirNumeros = v; } public boolean isExigirSimbolos() { return exigirSimbolos; } public void setExigirSimbolos(boolean v) { this.exigirSimbolos = v; } public boolean isBloquearReutil` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 106 | METODO | `PoliticaAutenticacion.isExigirSimbolos` | `public boolean isExigirSimbolos() { return exigirSimbolos; } public void setExigirSimbolos(boolean v) { this.exigirSimbolos = v; } public boolean isBloquearReutilizacion() { return bloquearReutilizacion; } public void setBloquearR` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 107 | METODO | `PoliticaAutenticacion.setExigirSimbolos` | `public void setExigirSimbolos(boolean v) { this.exigirSimbolos = v; } public boolean isBloquearReutilizacion() { return bloquearReutilizacion; } public void setBloquearReutilizacion(boolean v) { this.bloquearReutilizacion = v; } p` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 108 | METODO | `PoliticaAutenticacion.isBloquearReutilizacion` | `public boolean isBloquearReutilizacion() { return bloquearReutilizacion; } public void setBloquearReutilizacion(boolean v) { this.bloquearReutilizacion = v; } public int getHistorialCantidad() { return historialCantidad; } public ` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 109 | METODO | `PoliticaAutenticacion.setBloquearReutilizacion` | `public void setBloquearReutilizacion(boolean v) { this.bloquearReutilizacion = v; } public int getHistorialCantidad() { return historialCantidad; } public void setHistorialCantidad(int v) { this.historialCantidad = (short) v; } pu` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 110 | METODO | `PoliticaAutenticacion.getHistorialCantidad` | `public int getHistorialCantidad() { return historialCantidad; } public void setHistorialCantidad(int v) { this.historialCantidad = (short) v; } public boolean isMfaObligatorio() { return mfaObligatorio; } public void setMfaObligat` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 111 | METODO | `PoliticaAutenticacion.setHistorialCantidad` | `public void setHistorialCantidad(int v) { this.historialCantidad = (short) v; } public boolean isMfaObligatorio() { return mfaObligatorio; } public void setMfaObligatorio(boolean v) { this.mfaObligatorio = v; } public boolean isTo` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 112 | METODO | `PoliticaAutenticacion.isMfaObligatorio` | `public boolean isMfaObligatorio() { return mfaObligatorio; } public void setMfaObligatorio(boolean v) { this.mfaObligatorio = v; } public boolean isTotpPermitido() { return totpPermitido; } public void setTotpPermitido(boolean v) ` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 113 | METODO | `PoliticaAutenticacion.setMfaObligatorio` | `public void setMfaObligatorio(boolean v) { this.mfaObligatorio = v; } public boolean isTotpPermitido() { return totpPermitido; } public void setTotpPermitido(boolean v) { this.totpPermitido = v; } public boolean isCorreoOtpPermiti` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 114 | METODO | `PoliticaAutenticacion.isTotpPermitido` | `public boolean isTotpPermitido() { return totpPermitido; } public void setTotpPermitido(boolean v) { this.totpPermitido = v; } public boolean isCorreoOtpPermitido() { return correoOtpPermitido; } public void setCorreoOtpPermitido(` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 115 | METODO | `PoliticaAutenticacion.setTotpPermitido` | `public void setTotpPermitido(boolean v) { this.totpPermitido = v; } public boolean isCorreoOtpPermitido() { return correoOtpPermitido; } public void setCorreoOtpPermitido(boolean v) { this.correoOtpPermitido = v; } public Instant ` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 116 | METODO | `PoliticaAutenticacion.isCorreoOtpPermitido` | `public boolean isCorreoOtpPermitido() { return correoOtpPermitido; } public void setCorreoOtpPermitido(boolean v) { this.correoOtpPermitido = v; } public Instant getUpdatedAt() { return updatedAt; } public void setUpdatedAt(Instan` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 117 | METODO | `PoliticaAutenticacion.setCorreoOtpPermitido` | `public void setCorreoOtpPermitido(boolean v) { this.correoOtpPermitido = v; } public Instant getUpdatedAt() { return updatedAt; } public void setUpdatedAt(Instant v) { this.updatedAt = v; } public void setActualizadaPor(UUID v) { ` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 118 | METODO | `PoliticaAutenticacion.getUpdatedAt` | `public Instant getUpdatedAt() { return updatedAt; } public void setUpdatedAt(Instant v) { this.updatedAt = v; } public void setActualizadaPor(UUID v) { this.actualizadaPor = v; } }` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 119 | METODO | `PoliticaAutenticacion.setUpdatedAt` | `public void setUpdatedAt(Instant v) { this.updatedAt = v; } public void setActualizadaPor(UUID v) { this.actualizadaPor = v; } }` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/PoliticaAutenticacion.java` | 120 | METODO | `PoliticaAutenticacion.setActualizadaPor` | `public void setActualizadaPor(UUID v) { this.actualizadaPor = v; } }` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `entidad/Rol.java` | 15 | TIPO | `class Rol` | `public class Rol` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 33 | CONSTRUCTOR | `Rol.Rol` | `protected Rol()` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 36 | CONSTRUCTOR | `Rol.Rol` | `public Rol(UUID organizacionId, String codigo, String nombre)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 42 | METODO | `Rol.getId` | `public UUID getId() { return id; } public UUID getOrganizacionId() { return organizacionId; } public String getCodigo() { return codigo; } public String getNombre() { return nombre; } public void setNombre(String nombre) { this.no` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 43 | METODO | `Rol.getOrganizacionId` | `public UUID getOrganizacionId() { return organizacionId; } public String getCodigo() { return codigo; } public String getNombre() { return nombre; } public void setNombre(String nombre) { this.nombre = nombre; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 44 | METODO | `Rol.getCodigo` | `public String getCodigo() { return codigo; } public String getNombre() { return nombre; } public void setNombre(String nombre) { this.nombre = nombre; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 45 | METODO | `Rol.getNombre` | `public String getNombre() { return nombre; } public void setNombre(String nombre) { this.nombre = nombre; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Rol.java` | 46 | METODO | `Rol.setNombre` | `public void setNombre(String nombre) { this.nombre = nombre; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Sesion.java` | 19 | TIPO | `class Sesion` | `public class Sesion implements Persistable<UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 45 | CONSTRUCTOR | `Sesion.Sesion` | `protected Sesion()` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 48 | CONSTRUCTOR | `Sesion.Sesion` | `public Sesion(UUID id, UUID organizacionId, UUID usuarioId, String tokenHash, Instant creadaAt, Instant expiraAt)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 57 | METODO | `Sesion.getId` | `public UUID getId() { return id; } public boolean isNew() { return nueva; } void marcarPersistida() { nueva = false; } public UUID getOrganizacionId() { return organizacionId; } public UUID getUsuarioId() { return usuarioId; } pub` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 58 | METODO | `Sesion.isNew` | `public boolean isNew() { return nueva; } void marcarPersistida() { nueva = false; } public UUID getOrganizacionId() { return organizacionId; } public UUID getUsuarioId() { return usuarioId; } public Instant getCreadaAt() { return ` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 59 | METODO | `Sesion.marcarPersistida` | `void marcarPersistida() { nueva = false; } public UUID getOrganizacionId() { return organizacionId; } public UUID getUsuarioId() { return usuarioId; } public Instant getCreadaAt() { return creadaAt; } public String getTokenHash() ` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 61 | METODO | `Sesion.getOrganizacionId` | `public UUID getOrganizacionId() { return organizacionId; } public UUID getUsuarioId() { return usuarioId; } public Instant getCreadaAt() { return creadaAt; } public String getTokenHash() { return tokenHash; } public Instant getExp` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 62 | METODO | `Sesion.getUsuarioId` | `public UUID getUsuarioId() { return usuarioId; } public Instant getCreadaAt() { return creadaAt; } public String getTokenHash() { return tokenHash; } public Instant getExpiraAt() { return expiraAt; } public Instant getRevocadaAt()` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 63 | METODO | `Sesion.getCreadaAt` | `public Instant getCreadaAt() { return creadaAt; } public String getTokenHash() { return tokenHash; } public Instant getExpiraAt() { return expiraAt; } public Instant getRevocadaAt() { return revocadaAt; } public boolean estaActiva` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 64 | METODO | `Sesion.getTokenHash` | `public String getTokenHash() { return tokenHash; } public Instant getExpiraAt() { return expiraAt; } public Instant getRevocadaAt() { return revocadaAt; } public boolean estaActiva(Instant ahora) { return revocadaAt == null && exp` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 65 | METODO | `Sesion.getExpiraAt` | `public Instant getExpiraAt() { return expiraAt; } public Instant getRevocadaAt() { return revocadaAt; } public boolean estaActiva(Instant ahora) { return revocadaAt == null && expiraAt.isAfter(ahora); } }` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Sesion.java` | 66 | METODO | `Sesion.getRevocadaAt` | `public Instant getRevocadaAt() { return revocadaAt; } public boolean estaActiva(Instant ahora) { return revocadaAt == null && expiraAt.isAfter(ahora); } }` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md | Sin uso en main ni test |
| `entidad/Sesion.java` | 68 | METODO | `Sesion.estaActiva` | `public boolean estaActiva(Instant ahora) { return revocadaAt == null && expiraAt.isAfter(ahora); } }` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `entidad/Usuario.java` | 17 | TIPO | `class Usuario` | `public class Usuario` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 54 | CONSTRUCTOR | `Usuario.Usuario` | `protected Usuario()` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 57 | CONSTRUCTOR | `Usuario.Usuario` | `public Usuario(UUID organizacionId, String correo, String nombre, String passwordHash)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 64 | METODO | `Usuario.getId` | `public UUID getId() { return id; } public UUID getOrganizacionId() { return organizacionId; } public String getCorreo() { return correo; } public String getNombre() { return nombre; } public String getPasswordHash() { return passw` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 65 | METODO | `Usuario.getOrganizacionId` | `public UUID getOrganizacionId() { return organizacionId; } public String getCorreo() { return correo; } public String getNombre() { return nombre; } public String getPasswordHash() { return passwordHash; } public void setPasswordH` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 66 | METODO | `Usuario.getCorreo` | `public String getCorreo() { return correo; } public String getNombre() { return nombre; } public String getPasswordHash() { return passwordHash; } public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 67 | METODO | `Usuario.getNombre` | `public String getNombre() { return nombre; } public String getPasswordHash() { return passwordHash; } public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; } public Instant getPasswordCambiadaAt() { ` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 68 | METODO | `Usuario.getPasswordHash` | `public String getPasswordHash() { return passwordHash; } public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; } public Instant getPasswordCambiadaAt() { return passwordCambiadaAt; } public void setP` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 69 | METODO | `Usuario.setPasswordHash` | `public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; } public Instant getPasswordCambiadaAt() { return passwordCambiadaAt; } public void setPasswordCambiadaAt(Instant v) { this.passwordCambiadaAt = ` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 70 | METODO | `Usuario.getPasswordCambiadaAt` | `public Instant getPasswordCambiadaAt() { return passwordCambiadaAt; } public void setPasswordCambiadaAt(Instant v) { this.passwordCambiadaAt = v; } public boolean isCambioPasswordObligatorio() { return cambioPasswordObligatorio; }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 71 | METODO | `Usuario.setPasswordCambiadaAt` | `public void setPasswordCambiadaAt(Instant v) { this.passwordCambiadaAt = v; } public boolean isCambioPasswordObligatorio() { return cambioPasswordObligatorio; } public void setCambioPasswordObligatorio(boolean v) { this.cambioPass` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 72 | METODO | `Usuario.isCambioPasswordObligatorio` | `public boolean isCambioPasswordObligatorio() { return cambioPasswordObligatorio; } public void setCambioPasswordObligatorio(boolean v) { this.cambioPasswordObligatorio = v; } public boolean isActivo() { return activo; } public voi` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 73 | METODO | `Usuario.setCambioPasswordObligatorio` | `public void setCambioPasswordObligatorio(boolean v) { this.cambioPasswordObligatorio = v; } public boolean isActivo() { return activo; } public void setActivo(boolean activo) { this.activo = activo; } public Integer getVersion() {` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 74 | METODO | `Usuario.isActivo` | `public boolean isActivo() { return activo; } public void setActivo(boolean activo) { this.activo = activo; } public Integer getVersion() { return version; } public Instant getDeletedAt() { return deletedAt; } public boolean estaVi` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 75 | METODO | `Usuario.setActivo` | `public void setActivo(boolean activo) { this.activo = activo; } public Integer getVersion() { return version; } public Instant getDeletedAt() { return deletedAt; } public boolean estaVigente() { return activo && deletedAt == null;` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 76 | METODO | `Usuario.getVersion` | `public Integer getVersion() { return version; } public Instant getDeletedAt() { return deletedAt; } public boolean estaVigente() { return activo && deletedAt == null; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 77 | METODO | `Usuario.getDeletedAt` | `public Instant getDeletedAt() { return deletedAt; } public boolean estaVigente() { return activo && deletedAt == null; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `entidad/Usuario.java` | 79 | METODO | `Usuario.estaVigente` | `public boolean estaVigente() { return activo && deletedAt == null; } }` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `mfa/Base32.java` | 4 | TIPO | `class Base32` | `public final class Base32` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Base32.java` | 8 | CONSTRUCTOR | `Base32.Base32` | `private Base32()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Base32.java` | 11 | METODO | `Base32.codificar` | `public static String codificar(byte[] datos)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Base32.java` | 27 | METODO | `Base32.decodificar` | `public static byte[] decodificar(String texto)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Desafio.java` | 10 | TIPO | `record Desafio` | `public record Desafio(UUID id, UUID organizacionId, UUID usuarioId, UUID factorId, String finalidad, String codigoHash, Instant creadoAt, Instant expiraAt, int intentos, int maxIntentos, int reenvios, int maxReenvios, Instant consumidoAt, Instant invalidadoAt)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Desafio.java` | 17 | METODO | `Desafio.activo` | `public boolean activo(Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md | Sin llamadores en producción; H-23 |
| `mfa/Desafio.java` | 22 | METODO | `Desafio.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 12 | TIPO | `interface DesafioRepositorio` | `public interface DesafioRepositorio` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 14 | METODO | `DesafioRepositorio.crear` | `void crear(Desafio d)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 16 | METODO | `DesafioRepositorio.buscar` | `Optional<Desafio> buscar(UUID id)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 19 | METODO | `DesafioRepositorio.invalidarPendientes` | `void invalidarPendientes(UUID organizacionId, UUID usuarioId, String finalidad, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 22 | METODO | `DesafioRepositorio.invalidarTodos` | `void invalidarTodos(UUID organizacionId, UUID usuarioId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 24 | METODO | `DesafioRepositorio.invalidar` | `void invalidar(UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 30 | METODO | `DesafioRepositorio.registrarIntento` | `int registrarIntento(UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 33 | METODO | `DesafioRepositorio.consumir` | `boolean consumir(UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DesafioRepositorio.java` | 40 | METODO | `DesafioRepositorio.reemplazarCodigo` | `boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, Instant enviadoAntesDe, Duration vigencia)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/DiagnosticoClaveTotp.java` | 22 | TIPO | `class DiagnosticoClaveTotp` | `public class DiagnosticoClaveTotp implements ApplicationRunner` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/DiagnosticoClaveTotp.java` | 32 | CONSTRUCTOR | `DiagnosticoClaveTotp.DiagnosticoClaveTotp` | `public DiagnosticoClaveTotp(MfaDisponibilidad disp, JdbcTemplate jdbc, MfaCripto cripto, List<String> dominiosContinuidad)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/DiagnosticoClaveTotp.java` | 42 | METODO | `DiagnosticoClaveTotp.run` | `public void run(ApplicationArguments args)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/DiagnosticoClaveTotp.java` | 63 | METODO | `DiagnosticoClaveTotp.exigirContinuidad` | `void exigirContinuidad()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/FactorMfa.java` | 7 | TIPO | `record FactorMfa` | `public record FactorMfa(UUID id, UUID organizacionId, UUID usuarioId, String tipo, byte[] secretoCifrado, String claveVersion, String estado, Instant creadoAt, Instant confirmadoAt, Instant revocadoAt, Instant ultimoUsoAt)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfa.java` | 16 | METODO | `FactorMfa.activo` | `public boolean activo()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfa.java` | 21 | METODO | `FactorMfa.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 21 | TIPO | `class FactorMfaRepositorio` | `public class FactorMfaRepositorio` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 34 | CONSTRUCTOR | `FactorMfaRepositorio.FactorMfaRepositorio` | `public FactorMfaRepositorio(JdbcTemplate jdbc)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 38 | METODO | `FactorMfaRepositorio.buscar` | `public Optional<FactorMfa> buscar(UUID org, UUID usuario, UUID id)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 44 | METODO | `FactorMfaRepositorio.vigentes` | `public List<FactorMfa> vigentes(UUID org, UUID usuario)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 49 | METODO | `FactorMfaRepositorio.vigentePorTipo` | `public Optional<FactorMfa> vigentePorTipo(UUID org, UUID usuario, String tipo)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 55 | METODO | `FactorMfaRepositorio.revocarPendientes` | `public int revocarPendientes(UUID org, UUID usuario, String tipo, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 60 | METODO | `FactorMfaRepositorio.crearPendiente` | `public void crearPendiente(UUID id, UUID org, UUID usuario, String tipo, byte[] secretoCifrado, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 67 | METODO | `FactorMfaRepositorio.activar` | `public boolean activar(UUID org, UUID usuario, UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 72 | METODO | `FactorMfaRepositorio.revocar` | `public boolean revocar(UUID org, UUID usuario, UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 77 | METODO | `FactorMfaRepositorio.revocarTodos` | `public int revocarTodos(UUID org, UUID usuario, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 86 | METODO | `FactorMfaRepositorio.registrarUsoTotp` | `public boolean registrarUsoTotp(UUID org, UUID usuario, UUID id, Instant inicioPaso)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 98 | METODO | `FactorMfaRepositorio.reemplazarCodigos` | `public void reemplazarCodigos(UUID org, UUID usuario, UUID factorId, List<String> hashes, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 107 | METODO | `FactorMfaRepositorio.revocarCodigos` | `public int revocarCodigos(UUID org, UUID usuario, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 113 | METODO | `FactorMfaRepositorio.consumirCodigo` | `public boolean consumirCodigo(UUID org, UUID usuario, String hash, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 119 | METODO | `FactorMfaRepositorio.contarActivosPorTipo` | `public int contarActivosPorTipo(UUID org, String tipo)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/FactorMfaRepositorio.java` | 123 | METODO | `FactorMfaRepositorio.contarCodigosDisponibles` | `public int contarCodigosDisponibles(UUID org, UUID usuario)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/GuardiaSmtpRelajado.java` | 16 | TIPO | `class GuardiaSmtpRelajado` | `public class GuardiaSmtpRelajado` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaSmtpRelajado.java` | 18 | CONSTRUCTOR | `GuardiaSmtpRelajado.GuardiaSmtpRelajado` | `public GuardiaSmtpRelajado(Environment env)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaSmtpRelajado.java` | 28 | METODO | `GuardiaSmtpRelajado.verificarIdentidad` | `static void verificarIdentidad(String host, String checkServerIdentity)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaSmtpRelajado.java` | 35 | METODO | `GuardiaSmtpRelajado.verificar` | `static void verificar(String host, String trust, String auth, String starttlsRequerido, String tlsImplicito)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaSmtpRelajado.java` | 44 | METODO | `GuardiaSmtpRelajado.esLoopback` | `private static boolean esLoopback(String host)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaTotpLaboratorio.java` | 15 | TIPO | `class GuardiaTotpLaboratorio` | `public class GuardiaTotpLaboratorio` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaTotpLaboratorio.java` | 17 | CONSTRUCTOR | `GuardiaTotpLaboratorio.GuardiaTotpLaboratorio` | `public GuardiaTotpLaboratorio(Environment env, boolean totp)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaTotpLaboratorio.java` | 28 | METODO | `GuardiaTotpLaboratorio.verificar` | `static void verificar(boolean totpDisponible, boolean perfilLaboratorio)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/GuardiaTotpLaboratorio.java` | 32 | METODO | `GuardiaTotpLaboratorio.verificar` | `static void verificar(boolean totpDisponible, boolean perfilLaboratorio, boolean stagingAutorizado)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 15 | TIPO | `class JdbcDesafioRepositorio` | `public class JdbcDesafioRepositorio implements DesafioRepositorio` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 19 | CONSTRUCTOR | `JdbcDesafioRepositorio.JdbcDesafioRepositorio` | `public JdbcDesafioRepositorio(JdbcTemplate jdbc)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 23 | METODO | `JdbcDesafioRepositorio.ts` | `static Timestamp ts(Instant i)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 27 | METODO | `JdbcDesafioRepositorio.inst` | `static Instant inst(Timestamp t)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 32 | METODO | `JdbcDesafioRepositorio.crear` | `public void crear(Desafio d)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 42 | METODO | `JdbcDesafioRepositorio.buscar` | `public Optional<Desafio> buscar(UUID id)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 55 | METODO | `JdbcDesafioRepositorio.invalidarPendientes` | `public void invalidarPendientes(UUID organizacionId, UUID usuarioId, String finalidad, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 63 | METODO | `JdbcDesafioRepositorio.invalidarTodos` | `public void invalidarTodos(UUID organizacionId, UUID usuarioId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 71 | METODO | `JdbcDesafioRepositorio.invalidar` | `public void invalidar(UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 77 | METODO | `JdbcDesafioRepositorio.registrarIntento` | `public int registrarIntento(UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 87 | METODO | `JdbcDesafioRepositorio.consumir` | `public boolean consumir(UUID id, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/JdbcDesafioRepositorio.java` | 95 | METODO | `JdbcDesafioRepositorio.reemplazarCodigo` | `public boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, Instant enviadoAntesDe, Duration vigencia)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 26 | TIPO | `class MfaCripto` | `public class MfaCripto` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 40 | CONSTRUCTOR | `MfaCripto.MfaCripto` | `public MfaCripto(MfaDisponibilidad disp)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 45 | METODO | `MfaCripto.versionDe` | `static String versionDe(SecretKey clave)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 55 | METODO | `MfaCripto.versionActual` | `public static String versionActual()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 61 | METODO | `MfaCripto.cifrar` | `public byte[] cifrar(byte[] secreto, UUID factorId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 65 | METODO | `MfaCripto.descifrar` | `public byte[] descifrar(byte[] almacenado, UUID factorId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 69 | METODO | `MfaCripto.cifrar` | `static byte[] cifrar(SecretKey clave, byte[] secreto, UUID factorId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 87 | METODO | `MfaCripto.descifrar` | `static byte[] descifrar(SecretKey clave, byte[] almacenado, UUID factorId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 99 | METODO | `MfaCripto.aad` | `private static byte[] aad(UUID factorId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 106 | METODO | `MfaCripto.hashCodigoCorreo` | `public String hashCodigoCorreo(UUID desafioId, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 110 | METODO | `MfaCripto.hashRecuperacion` | `public String hashRecuperacion(String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 115 | METODO | `MfaCripto.relleno` | `public String relleno()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 121 | METODO | `MfaCripto.hmac` | `private String hmac(String texto)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 133 | METODO | `MfaCripto.codigoCorreo` | `public static String codigoCorreo()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 138 | METODO | `MfaCripto.generarCodigosRecuperacion` | `public static List<String> generarCodigosRecuperacion()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 151 | METODO | `MfaCripto.normalizarRecuperacion` | `public static String normalizarRecuperacion(String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaCripto.java` | 155 | METODO | `MfaCripto.esCodigoNumerico` | `public static boolean esCodigoNumerico(String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/MfaDisponibilidad.java` | 23 | TIPO | `class MfaDisponibilidad` | `public class MfaDisponibilidad` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 30 | CONSTRUCTOR | `MfaDisponibilidad.MfaDisponibilidad` | `public MfaDisponibilidad(SeguridadProperties props, ObjectProvider<JavaMailSender> mail, boolean totp, boolean correo)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 60 | METODO | `MfaDisponibilidad.claveDesdeBase64` | `public static SecretKey claveDesdeBase64(String base64, String nombre)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 87 | METODO | `MfaDisponibilidad.totp` | `public boolean totp()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 91 | METODO | `MfaDisponibilidad.correo` | `public boolean correo()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 95 | METODO | `MfaDisponibilidad.alguno` | `public boolean alguno()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 107 | METODO | `MfaDisponibilidad.smtpNoVerificado` | `void smtpNoVerificado(String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 112 | METODO | `MfaDisponibilidad.correoInscribible` | `public boolean correoInscribible()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 116 | METODO | `MfaDisponibilidad.fallaSmtp` | `public String fallaSmtp()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md | Sin llamadores; H-23 |
| `mfa/MfaDisponibilidad.java` | 121 | METODO | `MfaDisponibilidad.claveHmac` | `SecretKey claveHmac()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaDisponibilidad.java` | 126 | METODO | `MfaDisponibilidad.claveTotp` | `SecretKey claveTotp()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaEnvioException.java` | 4 | TIPO | `class MfaEnvioException` | `public class MfaEnvioException extends RuntimeException` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaEnvioException.java` | 7 | CONSTRUCTOR | `MfaEnvioException.MfaEnvioException` | `public MfaEnvioException(String mensaje, Throwable causa)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaEnvioException.java` | 12 | CONSTRUCTOR | `MfaEnvioException.MfaEnvioException` | `public MfaEnvioException(String codigo, String mensaje, Throwable causa)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaEnvioException.java` | 17 | METODO | `MfaEnvioException.codigo` | `public String codigo()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaMailer.java` | 6 | TIPO | `interface MfaMailer` | `public interface MfaMailer` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaMailer.java` | 7 | METODO | `MfaMailer.enviar` | `void enviar(String correoDestino, String codigo, Duration vigencia) throws MfaEnvioException` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaMailer.java` | 10 | METODO | `MfaMailer.capturaLocal` | `default boolean capturaLocal()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/MfaService.java` | 50 | TIPO | `class MfaService` | `public class MfaService` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 78 | CONSTRUCTOR | `MfaService.MfaService` | `public MfaService(DesafioRepositorio desafios, FactorMfaRepositorio factores, MfaMailer mailer, MfaCripto cripto, MfaDisponibilidad disp, EmisorSesion emisor, OrganizacionRepository organizaciones, UsuarioRepository usuarios, Audi` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 104 | METODO | `MfaService.usable` | `private boolean usable(String tipo, PoliticaAutenticacion p)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 109 | METODO | `MfaService.factorUsable` | `private Optional<FactorMfa> factorUsable(UUID org, UUID usuario, PoliticaAutenticacion p)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 114 | METODO | `MfaService.noDisponible` | `private static ApiException noDisponible()` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 119 | METODO | `MfaService.exigirMetodo` | `private void exigirMetodo(UUID org, String tipo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 132 | METODO | `MfaService.inscripcionRequerida` | `public boolean inscripcionRequerida(Usuario u)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 145 | METODO | `MfaService.iniciarLogin` | `public Optional<LoginResponse> iniciarLogin(Organizacion org, Usuario u)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 178 | METODO | `MfaService.verificar` | `public ResultadoLogin verificar(UUID desafioId, String codigo, String ip)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 245 | METODO | `MfaService.comprobarTotpORecuperacion` | `private String comprobarTotpORecuperacion(FactorMfa f, String codigo, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 262 | METODO | `MfaService.reenviar` | `public void reenviar(UUID desafioId, String ip)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 288 | METODO | `MfaService.inscribirTotp` | `public InscripcionTotpResponse inscribirTotp(UsuarioAutenticado actor, String passwordActual)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 303 | METODO | `MfaService.confirmarTotp` | `public CodigosRecuperacionResponse confirmarTotp(UsuarioAutenticado actor, UUID factorId, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 345 | METODO | `MfaService.inscribirCorreo` | `public InscripcionCorreoResponse inscribirCorreo(UsuarioAutenticado actor, String passwordActual)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 375 | METODO | `MfaService.confirmarCorreo` | `public FactorMfaResponse confirmarCorreo(UsuarioAutenticado actor, UUID desafioId, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 409 | METODO | `MfaService.estado` | `public MfaEstadoResponse estado(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 421 | METODO | `MfaService.regenerarCodigos` | `public CodigosRecuperacionResponse regenerarCodigos(UsuarioAutenticado actor, String passwordActual, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 443 | METODO | `MfaService.revocar` | `public void revocar(UsuarioAutenticado actor, UUID factorId, String passwordActual, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 473 | METODO | `MfaService.exigirSegundoFactor` | `private void exigirSegundoFactor(UsuarioAutenticado actor, FactorMfa totp, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 490 | METODO | `MfaService.usuario` | `private Usuario usuario(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 495 | METODO | `MfaService.limitarInscripciones` | `private void limitarInscripciones(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 502 | METODO | `MfaService.crearPendiente` | `private void crearPendiente(UUID org, UUID usuario, String tipo, UUID factorId, byte[] cifrado, Runnable extra, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 517 | METODO | `MfaService.respuesta` | `private static FactorMfaResponse respuesta(FactorMfa f)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 521 | METODO | `MfaService.enviarOInvalidar` | `private void enviarOInvalidar(UUID id, UUID orgId, Usuario u, String codigo, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 534 | METODO | `MfaService.auditarFalloAcotado` | `private void auditarFalloAcotado(UUID orgId, UUID usuarioId, String entidad, UUID entidadId, String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 542 | METODO | `MfaService.falloDesafio` | `private ApiException falloDesafio(Desafio d, String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 547 | METODO | `MfaService.demasiados` | `private static ApiException demasiados()` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 551 | METODO | `MfaService.invalido` | `private static ApiException invalido()` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/MfaService.java` | 556 | METODO | `MfaService.codigoIncorrecto` | `private static ApiException codigoIncorrecto()` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `mfa/SmtpMfaMailer.java` | 25 | TIPO | `class SmtpMfaMailer` | `public class SmtpMfaMailer implements MfaMailer` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 35 | CONSTRUCTOR | `SmtpMfaMailer.SmtpMfaMailer` | `public SmtpMfaMailer(ObjectProvider<JavaMailSender> sender, SeguridadProperties props, boolean capturaDeclarada)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 42 | CONSTRUCTOR | `SmtpMfaMailer.SmtpMfaMailer` | `public SmtpMfaMailer(JavaMailSender sender, String remitente)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 46 | CONSTRUCTOR | `SmtpMfaMailer.SmtpMfaMailer` | `public SmtpMfaMailer(JavaMailSender sender, String remitente, boolean capturaDeclarada)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 52 | METODO | `SmtpMfaMailer.host` | `private String host()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 57 | METODO | `SmtpMfaMailer.capturaLocal` | `public boolean capturaLocal()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 63 | METODO | `SmtpMfaMailer.enviar` | `public void enviar(String correoDestino, String codigo, Duration vigencia)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 94 | METODO | `SmtpMfaMailer.reservado` | `public static boolean reservado(String dominio)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/SmtpMfaMailer.java` | 100 | METODO | `SmtpMfaMailer.clasificar` | `public static String clasificar(Throwable e)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/Totp.java` | 14 | TIPO | `class Totp` | `public final class Totp` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 23 | CONSTRUCTOR | `Totp.Totp` | `private Totp()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 26 | METODO | `Totp.nuevoSecreto` | `public static byte[] nuevoSecreto()` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 32 | METODO | `Totp.paso` | `public static long paso(Instant t)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 36 | METODO | `Totp.inicioDelPaso` | `public static Instant inicioDelPaso(long paso)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 41 | METODO | `Totp.generar` | `public static String generar(byte[] secreto, long paso, int digitos)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 56 | METODO | `Totp.generar` | `public static String generar(byte[] secreto, long paso)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 65 | METODO | `Totp.verificar` | `public static long verificar(byte[] secreto, String codigo, Instant ahora, long ultimoPasoUsado)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/Totp.java` | 76 | METODO | `Totp.uri` | `public static String uri(String correo, byte[] secreto)` | EXPLICADO_COMPLETO | ARCHIVOS/13_MFA_PRIMITIVAS_Y_PERSISTENCIA.md |  |
| `mfa/VerificacionSmtp.java` | 18 | TIPO | `class VerificacionSmtp` | `public class VerificacionSmtp implements SmartInitializingSingleton` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/VerificacionSmtp.java` | 26 | CONSTRUCTOR | `VerificacionSmtp.VerificacionSmtp` | `public VerificacionSmtp(ObjectProvider<JavaMailSender> sender, MfaMailer mailer, MfaDisponibilidad disp)` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `mfa/VerificacionSmtp.java` | 34 | METODO | `VerificacionSmtp.afterSingletonsInstantiated` | `public void afterSingletonsInstantiated()` | EXPLICADO_COMPLETO | ARCHIVOS/14_MFA_DISPONIBILIDAD_Y_CORREO.md |  |
| `repositorio/EventoAuditoriaRepository.java` | 9 | TIPO | `interface EventoAuditoriaRepository` | `public interface EventoAuditoriaRepository extends JpaRepository<EventoAuditoria, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `repositorio/HistorialContrasenaRepository.java` | 13 | TIPO | `interface HistorialContrasenaRepository` | `public interface HistorialContrasenaRepository extends JpaRepository<HistorialContrasena, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `repositorio/HistorialContrasenaRepository.java` | 17 | METODO | `HistorialContrasenaRepository.ultimos` | `List<String> ultimos(UUID organizacionId, UUID usuarioId, Pageable limite)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `repositorio/OrganizacionRepository.java` | 15 | TIPO | `interface OrganizacionRepository` | `public interface OrganizacionRepository extends JpaRepository<Organizacion, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/OrganizacionRepository.java` | 17 | METODO | `OrganizacionRepository.findByIdAndDeletedAtIsNull` | `Optional<Organizacion> findByIdAndDeletedAtIsNull(UUID id)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/OrganizacionRepository.java` | 22 | METODO | `OrganizacionRepository.bloquear` | `Optional<Organizacion> bloquear(UUID id)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md | Cláusula SQL de bloqueo POR_VERIFICAR (H-31) |
| `repositorio/OrganizacionRepository.java` | 25 | METODO | `OrganizacionRepository.buscarPorDominio` | `Optional<Organizacion> buscarPorDominio(String dominioMinusculas)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/PermisoRepository.java` | 9 | TIPO | `interface PermisoRepository` | `public interface PermisoRepository extends JpaRepository<Permiso, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/PermisoRepository.java` | 11 | METODO | `PermisoRepository.findByCodigoIn` | `java.util.List<Permiso> findByCodigoIn(java.util.Collection<String> codigos)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/PoliticaAutenticacionRepository.java` | 10 | TIPO | `interface PoliticaAutenticacionRepository` | `public interface PoliticaAutenticacionRepository extends JpaRepository<PoliticaAutenticacion, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `repositorio/RolRepository.java` | 14 | TIPO | `interface RolRepository` | `public interface RolRepository extends JpaRepository<Rol, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 16 | METODO | `RolRepository.findByOrganizacionIdAndDeletedAtIsNullOrderByCodigo` | `List<Rol> findByOrganizacionIdAndDeletedAtIsNullOrderByCodigo(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 18 | METODO | `RolRepository.findByOrganizacionIdAndIdInAndDeletedAtIsNull` | `List<Rol> findByOrganizacionIdAndIdInAndDeletedAtIsNull(UUID organizacionId, java.util.Collection<UUID> ids)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 21 | METODO | `RolRepository.buscarPorCodigo` | `Optional<Rol> buscarPorCodigo(UUID organizacionId, String codigoMinusculas)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 28 | METODO | `RolRepository.permisosDeOrganizacion` | `List<Object[]> permisosDeOrganizacion(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 30 | METODO | `RolRepository.findByIdAndOrganizacionIdAndDeletedAtIsNull` | `Optional<Rol> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 36 | METODO | `RolRepository.permisosDeRol` | `List<String> permisosDeRol(UUID organizacionId, UUID rolId)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 40 | METODO | `RolRepository.quitarPermisos` | `void quitarPermisos(UUID organizacionId, UUID rolId)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/RolRepository.java` | 47 | METODO | `RolRepository.asignarPermiso` | `void asignarPermiso(UUID organizacionId, UUID rolId, UUID permisoId)` | EXPLICADO_COMPLETO | ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md |  |
| `repositorio/SesionRepository.java` | 14 | TIPO | `interface SesionRepository` | `public interface SesionRepository extends JpaRepository<Sesion, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 17 | METODO | `SesionRepository.buscar` | `Optional<Sesion> buscar(UUID id, UUID organizacionId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md | Sin llamadores (H-23) |
| `repositorio/SesionRepository.java` | 19 | METODO | `SesionRepository.findByTokenHash` | `Optional<Sesion> findByTokenHash(String tokenHash)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 24 | METODO | `SesionRepository.rotar` | `int rotar(UUID id, UUID organizacionId, String hashAnterior, String nuevoHash)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 28 | METODO | `SesionRepository.revocar` | `int revocar(UUID id, UUID organizacionId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 32 | METODO | `SesionRepository.extender` | `int extender(UUID id, UUID organizacionId, Instant nueva)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 37 | METODO | `SesionRepository.revocarOtrasDe` | `int revocarOtrasDe(UUID usuarioId, UUID organizacionId, UUID sesionId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 42 | METODO | `SesionRepository.eliminarVencidasAntesDe` | `int eliminarVencidasAntesDe(Instant corte)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/SesionRepository.java` | 46 | METODO | `SesionRepository.revocarTodasDe` | `int revocarTodasDe(UUID usuarioId, UUID organizacionId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md | UsuarioAdminService lo llama directamente; SesionService.revocarTodas sin uso (H-23) |
| `repositorio/UsuarioRepository.java` | 17 | TIPO | `interface UsuarioRepository` | `public interface UsuarioRepository extends JpaRepository<Usuario, UUID>` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 20 | METODO | `UsuarioRepository.buscarPorCorreo` | `Optional<Usuario> buscarPorCorreo(UUID organizacionId, String correoMinusculas)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 22 | METODO | `UsuarioRepository.findByIdAndOrganizacionIdAndDeletedAtIsNull` | `Optional<Usuario> findByIdAndOrganizacionIdAndDeletedAtIsNull(UUID id, UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 24 | METODO | `UsuarioRepository.findByOrganizacionIdAndDeletedAtIsNullOrderByCorreo` | `List<Usuario> findByOrganizacionIdAndDeletedAtIsNullOrderByCorreo(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 34 | METODO | `UsuarioRepository.permisosDe` | `List<String> permisosDe(UUID organizacionId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 41 | METODO | `UsuarioRepository.rolesDe` | `List<String> rolesDe(UUID organizacionId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 49 | METODO | `UsuarioRepository.rolesDeOrganizacion` | `List<Object[]> rolesDeOrganizacion(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 59 | METODO | `UsuarioRepository.contarAdminsActivos` | `long contarAdminsActivos(UUID organizacionId, UUID excluirUsuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 64 | METODO | `UsuarioRepository.bloquear` | `Optional<Usuario> bloquear(UUID id, UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md | Sin lock timeout configurado (H-24) |
| `repositorio/UsuarioRepository.java` | 67 | METODO | `UsuarioRepository.contarActivos` | `long contarActivos(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 70 | METODO | `UsuarioRepository.contarActivosSinFechaDeCambio` | `long contarActivosSinFechaDeCambio(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 74 | METODO | `UsuarioRepository.quitarRoles` | `void quitarRoles(UUID organizacionId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 81 | METODO | `UsuarioRepository.asignarRol` | `void asignarRol(UUID organizacionId, UUID usuarioId, UUID rolId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md |  |
| `repositorio/UsuarioRepository.java` | 85 | METODO | `UsuarioRepository.contarInicios` | `long contarInicios(UUID organizacionId, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/06_PERSISTENCIA_SESION_Y_USUARIO.md | Sin indice adecuado; cada GET /me (H-24) |
| `seguridad/ProteccionCsrf.java` | 23 | TIPO | `class ProteccionCsrf` | `public final class ProteccionCsrf` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/ProteccionCsrf.java` | 27 | CONSTRUCTOR | `ProteccionCsrf.ProteccionCsrf` | `private ProteccionCsrf()` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/ProteccionCsrf.java` | 30 | METODO | `ProteccionCsrf.metodoSeguro` | `public static boolean metodoSeguro(String metodo)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/ProteccionCsrf.java` | 34 | METODO | `ProteccionCsrf.token` | `public static String token(String tokenSesion)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/ProteccionCsrf.java` | 43 | METODO | `ProteccionCsrf.valido` | `public static boolean valido(String cabecera, String tokenSesion)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/ProteccionCsrf.java` | 49 | METODO | `ProteccionCsrf.origenPermitido` | `public static boolean origenPermitido(String origin, String referer, Collection<String> permitidos)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/RotadorSesion.java` | 17 | TIPO | `class RotadorSesion` | `public class RotadorSesion` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `seguridad/RotadorSesion.java` | 22 | CONSTRUCTOR | `RotadorSesion.RotadorSesion` | `public RotadorSesion(SesionService sesiones, SesionCookies cookies)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `seguridad/RotadorSesion.java` | 27 | METODO | `RotadorSesion.rotar` | `public void rotar(UsuarioAutenticado p)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `seguridad/SesionAutenticador.java` | 27 | TIPO | `class SesionAutenticador` | `public class SesionAutenticador` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `seguridad/SesionAutenticador.java` | 42 | CONSTRUCTOR | `SesionAutenticador.SesionAutenticador` | `public SesionAutenticador(SesionRepository sesiones, UsuarioRepository usuarios, OrganizacionRepository organizaciones, SesionService sesionService, PoliticaAutenticacionService politicas, MfaService mfa)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `seguridad/SesionAutenticador.java` | 52 | METODO | `SesionAutenticador.autenticar` | `public Optional<SesionAuthentication> autenticar(String token)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `seguridad/SesionAuthentication.java` | 8 | TIPO | `class SesionAuthentication` | `public class SesionAuthentication extends AbstractAuthenticationToken` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `seguridad/SesionAuthentication.java` | 12 | CONSTRUCTOR | `SesionAuthentication.SesionAuthentication` | `public SesionAuthentication(UsuarioAutenticado principal, Collection<? extends GrantedAuthority> authorities)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `seguridad/SesionAuthentication.java` | 19 | METODO | `SesionAuthentication.getPrincipal` | `public Object getPrincipal()` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md | getName() heredado: POR_VERIFICAR (adenda A2) |
| `seguridad/SesionAuthentication.java` | 24 | METODO | `SesionAuthentication.getCredentials` | `public Object getCredentials()` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `seguridad/SesionCookieFilter.java` | 24 | TIPO | `class SesionCookieFilter` | `public class SesionCookieFilter extends OncePerRequestFilter` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookieFilter.java` | 31 | CONSTRUCTOR | `SesionCookieFilter.SesionCookieFilter` | `public SesionCookieFilter(SesionAutenticador autenticador, SesionCookies cookies, SeguridadProperties props)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookieFilter.java` | 40 | METODO | `SesionCookieFilter.shouldNotFilter` | `protected boolean shouldNotFilter(HttpServletRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookieFilter.java` | 46 | METODO | `SesionCookieFilter.doFilterInternal` | `protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 27 | TIPO | `class SesionCookies` | `public class SesionCookies` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 44 | CONSTRUCTOR | `SesionCookies.SesionCookies` | `public SesionCookies(SeguridadProperties props, Environment env)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 51 | METODO | `SesionCookies.validar` | `public static String validar(SeguridadProperties props, boolean perfilTest)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 85 | METODO | `SesionCookies.nombre` | `public String nombre()` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md | Sin llamadores en main ni test (adenda A1) |
| `seguridad/SesionCookies.java` | 89 | METODO | `SesionCookies.leer` | `public Optional<String> leer(HttpServletRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 99 | METODO | `SesionCookies.emitir` | `public void emitir(HttpServletResponse res, String token, long maxAgeSegundos)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 105 | METODO | `SesionCookies.borrar` | `public void borrar(HttpServletResponse res)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 114 | METODO | `SesionCookies.responder` | `public LoginResponse responder(HttpServletResponse res, ResultadoLogin r, String modo)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/SesionCookies.java` | 120 | METODO | `SesionCookies.construir` | `private String construir(String n, String valor, boolean httpOnly, long maxAge)` | EXPLICADO_COMPLETO | ARCHIVOS/01_SECURITYCONFIG_FILTRO_Y_CSRF.md |  |
| `seguridad/UsuarioAutenticado.java` | 6 | TIPO | `record UsuarioAutenticado` | `public record UsuarioAutenticado(UUID usuarioId, UUID organizacionId, UUID sesionId, String correo, String nombre)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/AuditoriaConsultaService.java` | 26 | TIPO | `class AuditoriaConsultaService` | `public class AuditoriaConsultaService` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaConsultaService.java` | 34 | CONSTRUCTOR | `AuditoriaConsultaService.AuditoriaConsultaService` | `public AuditoriaConsultaService(NamedParameterJdbcTemplate jdbc)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaConsultaService.java` | 39 | METODO | `AuditoriaConsultaService.consultar` | `public PaginaResponse<AuditoriaResponse> consultar(UsuarioAutenticado actor, Integer pagina, Integer tamano, String accion, String entidad, UUID actorId, UUID entidadId, String desde, String hasta)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Sin índice (org, creado_at): H-32, POR_VERIFICAR con EXPLAIN |
| `servicio/AuditoriaConsultaService.java` | 74 | METODO | `AuditoriaConsultaService.fila` | `private static AuditoriaResponse fila(java.sql.ResultSet rs) throws java.sql.SQLException` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaConsultaService.java` | 96 | METODO | `AuditoriaConsultaService.instante` | `private static Instant instante(String valor, String campo)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaConsultaService.java` | 105 | METODO | `AuditoriaConsultaService.invalido` | `private static ApiException invalido(String detalle)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 16 | TIPO | `class AuditoriaService` | `public class AuditoriaService` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 23 | CONSTRUCTOR | `AuditoriaService.AuditoriaService` | `public AuditoriaService(EventoAuditoriaRepository repo, PlatformTransactionManager tm)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 33 | METODO | `AuditoriaService.registrar` | `public void registrar(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | REQUIRES_NEW tras PESSIMISTIC_WRITE: H-31 |
| `servicio/AuditoriaService.java` | 42 | METODO | `AuditoriaService.registrarAtomico` | `public void registrarAtomico(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 50 | METODO | `AuditoriaService.registrarDetalle` | `public void registrarDetalle(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, java.util.Map<String, String> campos)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 66 | METODO | `AuditoriaService.registrarCambio` | `public void registrarCambio(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String referencia, java.util.Collection<String> agregados, java.util.Collection<String> retirados)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 72 | METODO | `AuditoriaService.seguro` | `private static String seguro(String v)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 77 | METODO | `AuditoriaService.lista` | `private static String lista(java.util.Collection<String> valores)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 82 | METODO | `AuditoriaService.registrarFalloEnLog` | `private static void registrarFalloEnLog(UUID org, UUID actor, String accion, UUID entidadId, RuntimeException e)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 87 | METODO | `AuditoriaService.guardar` | `private void guardar(UUID organizacionId, UUID actorId, String accion, String entidad, UUID entidadId, String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuditoriaService.java` | 92 | METODO | `AuditoriaService.json` | `static String json(String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md |  |
| `servicio/AuthService.java` | 28 | TIPO | `class AuthService` | `public class AuthService` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `servicio/AuthService.java` | 45 | CONSTRUCTOR | `AuthService.AuthService` | `public AuthService(OrganizacionRepository organizaciones, UsuarioRepository usuarios, SesionService sesiones, PasswordEncoder encoder, EmisorSesion emisor, AuditoriaService auditoria, LimitadorLogin limitador, MfaService mfa, Segu` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `servicio/AuthService.java` | 62 | METODO | `AuthService.login` | `public ResultadoLogin login(LoginRequest req, String ip)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `servicio/AuthService.java` | 125 | METODO | `AuthService.auditarFallo` | `private void auditarFallo(Organizacion org, Usuario usuario, String motivo)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `servicio/AuthService.java` | 140 | METODO | `AuthService.logout` | `public void logout(UsuarioAutenticado p)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `servicio/AuthService.java` | 146 | METODO | `AuthService.perfil` | `public PerfilResponse perfil(UsuarioAutenticado p, List<String> permisos)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `servicio/BootstrapRunner.java` | 19 | TIPO | `class BootstrapRunner` | `public class BootstrapRunner implements ApplicationRunner` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapRunner.java` | 33 | CONSTRUCTOR | `BootstrapRunner.BootstrapRunner` | `public BootstrapRunner(BootstrapService servicio, SeguridadProperties props, JdbcTemplate jdbc)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapRunner.java` | 40 | METODO | `BootstrapRunner.run` | `public void run(ApplicationArguments args)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapService.java` | 30 | TIPO | `class BootstrapService` | `public class BootstrapService` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapService.java` | 34 | TIPO | `record Resultado` | `public record Resultado(UUID organizacionId, UUID adminId, boolean organizacionCreada, boolean adminCreado)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapService.java` | 44 | CONSTRUCTOR | `BootstrapService.BootstrapService` | `public BootstrapService(OrganizacionRepository organizaciones, PermisoRepository permisos, RolRepository roles, UsuarioRepository usuarios, PasswordEncoder encoder, AuditoriaService auditoria)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapService.java` | 55 | METODO | `BootstrapService.ejecutar` | `public Resultado ejecutar(Bootstrap p)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/BootstrapService.java` | 130 | METODO | `BootstrapService.hay` | `private static boolean hay(String s)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/CambioPasswordService.java` | 32 | TIPO | `class CambioPasswordService` | `public class CambioPasswordService` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/CambioPasswordService.java` | 45 | CONSTRUCTOR | `CambioPasswordService.CambioPasswordService` | `public CambioPasswordService(UsuarioRepository usuarios, HistorialContrasenaRepository historial, PoliticaAutenticacionService politicas, PasswordEncoder encoder, SesionService sesiones, AuditoriaService auditoria, LimitadorLogin ` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/CambioPasswordService.java` | 60 | METODO | `CambioPasswordService.cambiar` | `public void cambiar(UsuarioAutenticado actor, CambioPasswordRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/CambioPasswordService.java` | 80 | METODO | `CambioPasswordService.aplicar` | `private void aplicar(UsuarioAutenticado actor, CambioPasswordRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md | Hasta 13 BCrypt con la fila bloqueada (H-25) |
| `servicio/CambioPasswordService.java` | 109 | METODO | `CambioPasswordService.coincide` | `private boolean coincide(String claro, String hash)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/EmisorSesion.java` | 19 | TIPO | `class EmisorSesion` | `public class EmisorSesion` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/EmisorSesion.java` | 27 | CONSTRUCTOR | `EmisorSesion.EmisorSesion` | `public EmisorSesion(SesionRepository sesiones, SesionService sesionService, AuditoriaService auditoria, UsuarioRepository usuarios)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/EmisorSesion.java` | 42 | METODO | `EmisorSesion.emitir` | `public ResultadoLogin emitir(Organizacion org, Usuario usuario)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md | Depende de open-in-view=false (H-20); auditoria fuera de la tx (H-17) |
| `servicio/LimitadorLogin.java` | 28 | TIPO | `class LimitadorLogin` | `public class LimitadorLogin` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 31 | TIPO | `record Cupo` | `public record Cupo(String clave, int maximo)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 34 | TIPO | `record Ventana` | `private record Ventana(int intentos, Instant inicio)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 41 | CONSTRUCTOR | `LimitadorLogin.LimitadorLogin` | `public LimitadorLogin(SeguridadProperties props)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 50 | METODO | `LimitadorLogin.reservar` | `public long reservar(String clave, int maximo)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md | maximo<=0 concede el primer intento; comprobacion de tamano no atomica |
| `servicio/LimitadorLogin.java` | 73 | METODO | `LimitadorLogin.reservarTodos` | `public long reservarTodos(List<Cupo> cupos)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 87 | METODO | `LimitadorLogin.liberar` | `public void liberar(String clave)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 91 | METODO | `LimitadorLogin.reiniciar` | `public void reiniciar(String clave)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/LimitadorLogin.java` | 95 | METODO | `LimitadorLogin.tamano` | `int tamano()` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md | Solo usado por LimitadorLoginTest |
| `servicio/LimitadorLogin.java` | 99 | METODO | `LimitadorLogin.hacerHueco` | `private void hacerHueco(Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md | O(n) con el mapa lleno; mapa compartido (H-22) |
| `servicio/LimpiezaSesionesJob.java` | 16 | TIPO | `class LimpiezaSesionesJob` | `public class LimpiezaSesionesJob` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/LimpiezaSesionesJob.java` | 22 | CONSTRUCTOR | `LimpiezaSesionesJob.LimpiezaSesionesJob` | `public LimpiezaSesionesJob(SesionService sesiones)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/LimpiezaSesionesJob.java` | 27 | METODO | `LimpiezaSesionesJob.limpiar` | `void limpiar()` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/PerfilTestGuard.java` | 15 | TIPO | `class PerfilTestGuard` | `public class PerfilTestGuard implements ApplicationRunner` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/PerfilTestGuard.java` | 21 | CONSTRUCTOR | `PerfilTestGuard.PerfilTestGuard` | `public PerfilTestGuard(JdbcTemplate jdbc)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/PerfilTestGuard.java` | 26 | METODO | `PerfilTestGuard.run` | `public void run(ApplicationArguments args)` | EXPLICADO_COMPLETO | ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md |  |
| `servicio/PoliticaAutenticacionService.java` | 40 | TIPO | `class PoliticaAutenticacionService` | `public class PoliticaAutenticacionService` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 45 | TIPO | `record EstadoPassword` | `public record EstadoPassword(boolean cambioRequerido, Instant venceEn)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 61 | CONSTRUCTOR | `PoliticaAutenticacionService.PoliticaAutenticacionService` | `public PoliticaAutenticacionService(PoliticaAutenticacionRepository politicas, ConfiguracionOrganizacionRepository configuraciones, UsuarioRepository usuarios, OrganizacionRepository organizaciones, PasswordEncoder encoder, Audito` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 79 | METODO | `PoliticaAutenticacionService.efectiva` | `public PoliticaAutenticacion efectiva(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 84 | METODO | `PoliticaAutenticacionService.obtener` | `public PoliticaAutenticacionResponse obtener(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 94 | METODO | `PoliticaAutenticacionService.actualizar` | `public PoliticaAutenticacionResponse actualizar(UsuarioAutenticado actor, ActualizarPoliticaRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 100 | METODO | `PoliticaAutenticacionService.reautenticar` | `public void reautenticar(UsuarioAutenticado actor, String password, String contexto)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md | Reautenticacion comun: 14 llamadores en 3 modulos |
| `servicio/PoliticaAutenticacionService.java` | 122 | METODO | `PoliticaAutenticacionService.aplicar` | `private PoliticaAutenticacionResponse aplicar(UsuarioAutenticado actor, ActualizarPoliticaRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 189 | METODO | `PoliticaAutenticacionService.validarLimites` | `private void validarLimites(ActualizarPoliticaRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 205 | METODO | `PoliticaAutenticacionService.validarMfa` | `private void validarMfa(ActualizarPoliticaRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md | Orden de validacion puede bloquear la edicion (H-26) |
| `servicio/PoliticaAutenticacionService.java` | 217 | METODO | `PoliticaAutenticacionService.diff` | `private static void diff(String campo, Object antes, Object despues, List<String> agregados, List<String> retirados)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 225 | METODO | `PoliticaAutenticacionService.estadoPassword` | `public EstadoPassword estadoPassword(Usuario u, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaAutenticacionService.java` | 234 | METODO | `PoliticaAutenticacionService.zonaDe` | `ZoneId zonaDe(UUID organizacionId)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md | Unico import de organizaciones en seguridad (ciclo H-02) |
| `servicio/PoliticaAutenticacionService.java` | 242 | METODO | `PoliticaAutenticacionService.respuesta` | `private PoliticaAutenticacionResponse respuesta(UUID org, PoliticaAutenticacion p, boolean personalizada)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `servicio/PoliticaPassword.java` | 12 | TIPO | `class PoliticaPassword` | `public final class PoliticaPassword` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaPassword.java` | 25 | CONSTRUCTOR | `PoliticaPassword.PoliticaPassword` | `private PoliticaPassword()` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaPassword.java` | 38 | METODO | `PoliticaPassword.motivos` | `public static List<String> motivos(String password, String correo, PoliticaAutenticacion politica)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaPassword.java` | 56 | METODO | `PoliticaPassword.validar` | `public static void validar(String password, String correo)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md | Correo vacio rechazaria todo; los 6 llamadores lo evitan |
| `servicio/PoliticaVencimiento.java` | 15 | TIPO | `class PoliticaVencimiento` | `public final class PoliticaVencimiento` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaVencimiento.java` | 17 | CONSTRUCTOR | `PoliticaVencimiento.PoliticaVencimiento` | `private PoliticaVencimiento()` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaVencimiento.java` | 20 | METODO | `PoliticaVencimiento.fechaVencimiento` | `public static Instant fechaVencimiento(Instant base, int valor, String unidad, ZoneId zona)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaVencimiento.java` | 35 | METODO | `PoliticaVencimiento.vencimiento` | `public static Optional<Instant> vencimiento(PoliticaAutenticacion p, Instant passwordCambiadaAt, ZoneId zona)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaVencimiento.java` | 42 | METODO | `PoliticaVencimiento.vencida` | `public static boolean vencida(Instant vencimiento, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md |  |
| `servicio/PoliticaVencimiento.java` | 47 | METODO | `PoliticaVencimiento.venceEn` | `public static Duration venceEn(Instant vencimiento, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/09_CAMBIO_PASSWORD_E_HISTORIAL.md | Solo usado en PoliticaVencimientoTest (H-23) |
| `servicio/ResultadoLogin.java` | 6 | TIPO | `record ResultadoLogin` | `public record ResultadoLogin(LoginResponse respuesta, String token, long maxAgeSegundos)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/ResultadoLogin.java` | 8 | METODO | `ResultadoLogin.sinSesion` | `public static ResultadoLogin sinSesion(LoginResponse respuesta)` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md |  |
| `servicio/ResultadoLogin.java` | 13 | METODO | `ResultadoLogin.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md | Sin prueba localizada |
| `servicio/RolAdminService.java` | 33 | TIPO | `class RolAdminService` | `public class RolAdminService` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 40 | CONSTRUCTOR | `RolAdminService.RolAdminService` | `public RolAdminService(RolRepository roles, PermisoRepository permisos, UsuarioRepository usuarios, AuditoriaService auditoria)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 48 | METODO | `RolAdminService.catalogo` | `public List<PermisoResponse> catalogo()` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 54 | METODO | `RolAdminService.obtener` | `public RolResponse obtener(UsuarioAutenticado actor, UUID rolId)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 60 | METODO | `RolAdminService.crear` | `public RolResponse crear(UsuarioAutenticado actor, CrearRolRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 78 | METODO | `RolAdminService.renombrar` | `public RolResponse renombrar(UsuarioAutenticado actor, UUID rolId, String nombre)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 88 | METODO | `RolAdminService.reemplazarPermisos` | `public RolResponse reemplazarPermisos(UsuarioAutenticado actor, UUID rolId, List<String> codigos)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 106 | METODO | `RolAdminService.rolDe` | `private Rol rolDe(UsuarioAutenticado actor, UUID rolId)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 111 | METODO | `RolAdminService.exigirNoProtegido` | `private static void exigirNoProtegido(Rol r)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 118 | METODO | `RolAdminService.permisosExistentes` | `private List<Permiso> permisosExistentes(List<String> codigos)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 128 | METODO | `RolAdminService.exigirTecho` | `private void exigirTecho(UsuarioAutenticado actor, Set<String> nuevos, Set<String> actuales)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 140 | METODO | `RolAdminService.codigosDe` | `private static Set<String> codigosDe(List<Permiso> ps)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/RolAdminService.java` | 144 | METODO | `RolAdminService.respuesta` | `private static RolResponse respuesta(Rol r, List<String> permisosDelRol)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/SesionService.java` | 21 | TIPO | `class SesionService` | `public class SesionService` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 28 | CONSTRUCTOR | `SesionService.SesionService` | `public SesionService(SesionRepository sesiones, SeguridadProperties props)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 36 | METODO | `SesionService.techoAbsoluto` | `public Instant techoAbsoluto(Instant creada)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 40 | METODO | `SesionService.ttlSegundos` | `public long ttlSegundos()` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 45 | TIPO | `record TokenRotado` | `public record TokenRotado(String token, long maxAgeSegundos)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md | toString implicito expone el token (adenda A2, H-13) |
| `servicio/SesionService.java` | 53 | METODO | `SesionService.rotar` | `public java.util.Optional<TokenRotado> rotar(UUID sesionId, UUID organizacionId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 63 | METODO | `SesionService.expiracionInicial` | `public Instant expiracionInicial(Instant ahora, Instant techoAbsoluto)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 70 | METODO | `SesionService.renovarSiHaceFalta` | `public void renovarSiHaceFalta(Sesion s, UUID organizacionId, Instant techoAbsoluto, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 79 | METODO | `SesionService.revocar` | `public int revocar(UUID sesionId, UUID organizacionId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 84 | METODO | `SesionService.revocarTodas` | `public int revocarTodas(UUID usuarioId, UUID organizacionId, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md | Sin llamadores (H-23) |
| `servicio/SesionService.java` | 89 | METODO | `SesionService.revocarOtras` | `public int revocarOtras(UUID usuarioId, UUID organizacionId, UUID sesionActual, Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/SesionService.java` | 98 | METODO | `SesionService.limpiarVencidas` | `public int limpiarVencidas(Instant ahora)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/TokenService.java` | 15 | TIPO | `class TokenService` | `public final class TokenService` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/TokenService.java` | 20 | CONSTRUCTOR | `TokenService.TokenService` | `private TokenService()` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/TokenService.java` | 23 | METODO | `TokenService.generar` | `public static String generar()` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/TokenService.java` | 29 | METODO | `TokenService.formaValida` | `public static boolean formaValida(String token)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/TokenService.java` | 34 | METODO | `TokenService.hash` | `public static String hash(String token)` | EXPLICADO_COMPLETO | ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md |  |
| `servicio/UsuarioAdminService.java` | 42 | TIPO | `class UsuarioAdminService` | `public class UsuarioAdminService` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 56 | CONSTRUCTOR | `UsuarioAdminService.UsuarioAdminService` | `public UsuarioAdminService(UsuarioRepository usuarios, RolRepository roles, SesionRepository sesiones, OrganizacionRepository organizaciones, PasswordEncoder encoder, AuditoriaService auditoria, PoliticaAutenticacionService politi` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 71 | METODO | `UsuarioAdminService.listar` | `public List<UsuarioResponse> listar(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 79 | METODO | `UsuarioAdminService.crear` | `public UsuarioResponse crear(UsuarioAutenticado actor, CrearUsuarioRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 106 | METODO | `UsuarioAdminService.cambiarEstado` | `public UsuarioResponse cambiarEstado(UsuarioAutenticado actor, UUID usuarioId, boolean activo)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 134 | METODO | `UsuarioAdminService.exigirCambioPassword` | `public void exigirCambioPassword(UsuarioAutenticado actor, UUID usuarioId, String passwordActual)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 159 | METODO | `UsuarioAdminService.restablecerMfa` | `public void restablecerMfa(UsuarioAutenticado actor, UUID usuarioId, String passwordActual)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 181 | METODO | `UsuarioAdminService.asignarRoles` | `public UsuarioResponse asignarRoles(UsuarioAutenticado actor, UUID usuarioId, List<UUID> rolIds)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 204 | METODO | `UsuarioAdminService.listarRoles` | `public List<RolResponse> listarRoles(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 215 | METODO | `UsuarioAdminService.exigirPuedeAsignar` | `private void exigirPuedeAsignar(UsuarioAutenticado actor, UUID objetivoId, List<Rol> nuevos)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 231 | METODO | `UsuarioAdminService.esAdmin` | `private boolean esAdmin(UUID org, UUID usuarioId)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 235 | METODO | `UsuarioAdminService.esRolAdmin` | `private static boolean esRolAdmin(Rol r)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 239 | METODO | `UsuarioAdminService.exigirOtroAdminActivo` | `private void exigirOtroAdminActivo(UUID org, UUID excluir)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 246 | METODO | `UsuarioAdminService.prohibido` | `private ApiException prohibido(UsuarioAutenticado actor, String mensaje)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 252 | METODO | `UsuarioAdminService.permisosPorRol` | `private Map<UUID, List<String>> permisosPorRol(UUID org)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 258 | METODO | `UsuarioAdminService.rolesDeLaOrganizacion` | `private List<Rol> rolesDeLaOrganizacion(UUID organizacionId, List<UUID> ids)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `servicio/UsuarioAdminService.java` | 268 | METODO | `UsuarioAdminService.respuesta` | `private static UsuarioResponse respuesta(Usuario u, List<String> codigosRol)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 41 | TIPO | `class AdminController` | `public class AdminController` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 47 | CONSTRUCTOR | `AdminController.AdminController` | `public AdminController(UsuarioAdminService servicio, RolAdminService rolesServicio, AuditoriaConsultaService auditoria)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 55 | METODO | `AdminController.listar` | `public List<UsuarioResponse> listar(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 62 | METODO | `AdminController.crear` | `public UsuarioResponse crear(UsuarioAutenticado actor, CrearUsuarioRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 68 | METODO | `AdminController.estado` | `public UsuarioResponse estado(UsuarioAutenticado actor, UUID id, EstadoRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 77 | METODO | `AdminController.exigirCambioPassword` | `public void exigirCambioPassword(UsuarioAutenticado actor, UUID id, ReautenticacionRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 86 | METODO | `AdminController.restablecerMfa` | `public void restablecerMfa(UsuarioAutenticado actor, UUID id, ReautenticacionRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 93 | METODO | `AdminController.roles` | `public UsuarioResponse roles(UsuarioAutenticado actor, UUID id, AsignarRolesRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 100 | METODO | `AdminController.roles` | `public List<RolResponse> roles(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 106 | METODO | `AdminController.rol` | `public RolResponse rol(UsuarioAutenticado actor, UUID id)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 113 | METODO | `AdminController.crearRol` | `public RolResponse crearRol(UsuarioAutenticado actor, CrearRolRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 119 | METODO | `AdminController.renombrarRol` | `public RolResponse renombrarRol(UsuarioAutenticado actor, UUID id, ActualizarRolRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 126 | METODO | `AdminController.permisosDelRol` | `public RolResponse permisosDelRol(UsuarioAutenticado actor, UUID id, PermisosRolRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 134 | METODO | `AdminController.permisos` | `public List<PermisoResponse> permisos()` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/AdminController.java` | 140 | METODO | `AdminController.auditoria` | `public PaginaResponse<AuditoriaResponse> auditoria(UsuarioAutenticado actor, Integer pagina, Integer tamano, String accion, String entidad, UUID actorId, UUID entidadId, String desde, String hasta)` | EXPLICADO_COMPLETO | ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md |  |
| `web/ApiError.java` | 10 | TIPO | `record ApiError` | `public record ApiError(String codigo, String mensaje, Instant timestamp, UUID correlacion, List<String> motivos)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiError.java` | 13 | METODO | `ApiError.de` | `public static ApiError de(String codigo, String mensaje)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiError.java` | 17 | METODO | `ApiError.de` | `public static ApiError de(String codigo, String mensaje, List<String> motivos)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 6 | TIPO | `class ApiException` | `public class ApiException extends RuntimeException` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 12 | CONSTRUCTOR | `ApiException.ApiException` | `public ApiException(HttpStatus estado, String codigo, String mensaje)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 16 | CONSTRUCTOR | `ApiException.ApiException` | `public ApiException(HttpStatus estado, String codigo, String mensaje, Long reintentarEnSegundos)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 25 | METODO | `ApiException.conMotivos` | `public ApiException conMotivos(java.util.List<String> motivos)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 30 | METODO | `ApiException.getMotivos` | `public java.util.List<String> getMotivos() { return motivos; } public HttpStatus getEstado() { return estado; } public String getCodigo() { return codigo; } public Long getReintentarEnSegundos() { return reintentarEnSegundos; } pu` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 32 | METODO | `ApiException.getEstado` | `public HttpStatus getEstado() { return estado; } public String getCodigo() { return codigo; } public Long getReintentarEnSegundos() { return reintentarEnSegundos; } public static ApiException credencialesInvalidas()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 33 | METODO | `ApiException.getCodigo` | `public String getCodigo() { return codigo; } public Long getReintentarEnSegundos() { return reintentarEnSegundos; } public static ApiException credencialesInvalidas()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 34 | METODO | `ApiException.getReintentarEnSegundos` | `public Long getReintentarEnSegundos() { return reintentarEnSegundos; } public static ApiException credencialesInvalidas()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 36 | METODO | `ApiException.credencialesInvalidas` | `public static ApiException credencialesInvalidas()` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/ApiException.java` | 40 | METODO | `ApiException.noEncontrado` | `public static ApiException noEncontrado(String que)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/AuthController.java` | 30 | TIPO | `class AuthController` | `public class AuthController` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `web/AuthController.java` | 37 | CONSTRUCTOR | `AuthController.AuthController` | `public AuthController(AuthService auth, CambioPasswordService cambioPassword, SesionCookies cookies)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `web/AuthController.java` | 46 | METODO | `AuthController.cambiarPassword` | `public void cambiarPassword(UsuarioAutenticado p, CambioPasswordRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `web/AuthController.java` | 55 | METODO | `AuthController.login` | `public LoginResponse login(LoginRequest req, HttpServletRequest http, HttpServletResponse res, String modo)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `web/AuthController.java` | 61 | METODO | `AuthController.me` | `public PerfilResponse me(UsuarioAutenticado p, Authentication autenticacion)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `web/AuthController.java` | 70 | METODO | `AuthController.logout` | `public void logout(UsuarioAutenticado p, HttpServletResponse res)` | EXPLICADO_COMPLETO | ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md |  |
| `web/GlobalExceptionHandler.java` | 22 | TIPO | `class GlobalExceptionHandler` | `public class GlobalExceptionHandler extends ResponseEntityExceptionHandler` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 27 | METODO | `GlobalExceptionHandler.negocio` | `ResponseEntity<ApiError> negocio(ApiException e)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 35 | METODO | `GlobalExceptionHandler.handleMaxUploadSizeExceededException` | `protected ResponseEntity<Object> handleMaxUploadSizeExceededException(org.springframework.web.multipart.MaxUploadSizeExceededException e, HttpHeaders headers, HttpStatusCode status, WebRequest request)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 42 | METODO | `GlobalExceptionHandler.denegado` | `ResponseEntity<ApiError> denegado(AccessDeniedException e)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 48 | METODO | `GlobalExceptionHandler.tipoInvalido` | `ResponseEntity<ApiError> tipoInvalido(MethodArgumentTypeMismatchException e)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 53 | METODO | `GlobalExceptionHandler.conflicto` | `ResponseEntity<ApiError> conflicto(Exception e)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 59 | METODO | `GlobalExceptionHandler.inesperado` | `ResponseEntity<ApiError> inesperado(Exception e)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 69 | METODO | `GlobalExceptionHandler.handleMethodArgumentNotValid` | `protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/GlobalExceptionHandler.java` | 80 | METODO | `GlobalExceptionHandler.handleExceptionInternal` | `protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request)` | EXPLICADO_COMPLETO | ARCHIVOS/10_ERRORES_Y_AUDITORIA.md | Leido completo; falta la plantilla A-J por metodo |
| `web/MfaController.java` | 42 | TIPO | `class MfaController` | `public class MfaController` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 45 | TIPO | `record VerificarRequest` | `public record VerificarRequest(UUID desafioId, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 47 | METODO | `VerificarRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 52 | TIPO | `record ReenviarRequest` | `public record ReenviarRequest(UUID desafioId)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 58 | CONSTRUCTOR | `MfaController.MfaController` | `public MfaController(MfaService mfa, SesionCookies cookies)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 65 | METODO | `MfaController.verificar` | `public LoginResponse verificar(VerificarRequest req, HttpServletRequest http, HttpServletResponse res, String modo)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 72 | METODO | `MfaController.reenviar` | `public void reenviar(ReenviarRequest req, HttpServletRequest http)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 77 | METODO | `MfaController.factores` | `public MfaEstadoResponse factores(UsuarioAutenticado p)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 82 | METODO | `MfaController.inscribirTotp` | `public InscripcionTotpResponse inscribirTotp(UsuarioAutenticado p, ReautenticacionRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 87 | METODO | `MfaController.confirmarTotp` | `public CodigosRecuperacionResponse confirmarTotp(UsuarioAutenticado p, ConfirmarTotpRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 92 | METODO | `MfaController.inscribirCorreo` | `public InscripcionCorreoResponse inscribirCorreo(UsuarioAutenticado p, ReautenticacionRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 97 | METODO | `MfaController.confirmarCorreo` | `public FactorMfaResponse confirmarCorreo(UsuarioAutenticado p, ConfirmarCorreoRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 102 | METODO | `MfaController.regenerar` | `public CodigosRecuperacionResponse regenerar(UsuarioAutenticado p, OperacionMfaRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/MfaController.java` | 108 | METODO | `MfaController.revocar` | `public void revocar(UsuarioAutenticado p, UUID id, RevocarFactorRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/15_MFA_SERVICIO_Y_CONTROLADOR.md |  |
| `web/SeguridadController.java` | 21 | TIPO | `class SeguridadController` | `public class SeguridadController` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `web/SeguridadController.java` | 25 | CONSTRUCTOR | `SeguridadController.SeguridadController` | `public SeguridadController(PoliticaAutenticacionService politicas)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `web/SeguridadController.java` | 31 | METODO | `SeguridadController.obtener` | `public PoliticaAutenticacionResponse obtener(UsuarioAutenticado actor)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `web/SeguridadController.java` | 37 | METODO | `SeguridadController.actualizar` | `public PoliticaAutenticacionResponse actualizar(UsuarioAutenticado actor, ActualizarPoliticaRequest req)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 14 | TIPO | `class Dtos` | `public final class Dtos` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 19 | CONSTRUCTOR | `Dtos.Dtos` | `private Dtos()` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 23 | TIPO | `record LoginRequest` | `public record LoginRequest( String dominio, UUID organizacionId, String correo, String password)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 30 | METODO | `LoginRequest.isIdentificadorUnico` | `public boolean isIdentificadorUnico()` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md | El encargo lo llama identificadorValido(): no existe. Texto exacto del 400: POR_VERIFICAR |
| `web/dto/Dtos.java` | 36 | METODO | `LoginRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 43 | TIPO | `record LoginResponse` | `public record LoginResponse(String accessToken, String tokenType, long expiresIn, boolean mfaRequerido, UUID desafioId, String metodoMfa, boolean correoLocal)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 46 | METODO | `LoginResponse.completo` | `public static LoginResponse completo(String token, long expiresIn)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 50 | METODO | `LoginResponse.conToken` | `public LoginResponse conToken(String token)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 54 | METODO | `LoginResponse.requiereMfa` | `public static LoginResponse requiereMfa(UUID desafioId, String metodo)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md | La sobrecarga de 2 parametros solo se usa en pruebas |
| `web/dto/Dtos.java` | 58 | METODO | `LoginResponse.requiereMfa` | `public static LoginResponse requiereMfa(UUID desafioId, String metodo, boolean correoLocal)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md | La sobrecarga de 2 parametros solo se usa en pruebas |
| `web/dto/Dtos.java` | 63 | METODO | `LoginResponse.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md | Sin prueba localizada |
| `web/dto/Dtos.java` | 69 | TIPO | `record PerfilResponse` | `public record PerfilResponse(UUID usuarioId, UUID organizacionId, String organizacion, String correo, String nombre, List<String> roles, List<String> permisos, boolean cambioPasswordRequerido, java.time.Instant passwordVenceEn, boolean mfaInscripcionRequerida, boolean primerAcceso)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 74 | TIPO | `record CambioPasswordRequest` | `public record CambioPasswordRequest( String passwordActual, String passwordNueva)` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md |  |
| `web/dto/Dtos.java` | 79 | METODO | `CambioPasswordRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/03_DTOS_AUTENTICACION.md | Sin prueba localizada |
| `web/dto/Dtos.java` | 85 | TIPO | `record ActualizarPoliticaRequest` | `public record ActualizarPoliticaRequest( Boolean rotacionHabilitada, Integer rotacionIntervaloValor, String rotacionIntervaloUnidad, Integer longitudMinima, Boolean exigirMayusculas, Boolean exigirMinusculas, Boolean exigirNumeros, Boolean exigirSimbolos, Boolean bloquearReutilizacion, Integer historialCantidad, Boolean mfaObligatorio, Boolean totpPermitido, Boolean correoOtpPermitido, String passwordActual, Boolean confirmarRotacionCorta)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md §5 |  |
| `web/dto/Dtos.java` | 104 | METODO | `ActualizarPoliticaRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md §5 |  |
| `web/dto/Dtos.java` | 110 | TIPO | `record ReautenticacionRequest` | `public record ReautenticacionRequest(String passwordActual)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md §5 | Duplicado en integraciones.FuentesDtos sin SIN_NUL (H-27) |
| `web/dto/Dtos.java` | 113 | METODO | `ReautenticacionRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md §5 |  |
| `web/dto/Dtos.java` | 118 | TIPO | `record MetodosMfaDisponibles` | `public record MetodosMfaDisponibles(boolean totp, boolean correo)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md §5 |  |
| `web/dto/Dtos.java` | 125 | TIPO | `record InscripcionTotpResponse` | `public record InscripcionTotpResponse(UUID factorId, String secreto, String otpauthUri)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 127 | METODO | `InscripcionTotpResponse.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 132 | TIPO | `record ConfirmarTotpRequest` | `public record ConfirmarTotpRequest(UUID factorId, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 134 | METODO | `ConfirmarTotpRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 140 | TIPO | `record CodigosRecuperacionResponse` | `public record CodigosRecuperacionResponse(List<String> codigosRecuperacion)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 142 | METODO | `CodigosRecuperacionResponse.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 147 | TIPO | `record InscripcionCorreoResponse` | `public record InscripcionCorreoResponse(UUID factorId, UUID desafioId, boolean correoLocal)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 150 | TIPO | `record ConfirmarCorreoRequest` | `public record ConfirmarCorreoRequest(UUID desafioId, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 152 | METODO | `ConfirmarCorreoRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 158 | TIPO | `record OperacionMfaRequest` | `public record OperacionMfaRequest(String passwordActual, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 161 | METODO | `OperacionMfaRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 167 | TIPO | `record RevocarFactorRequest` | `public record RevocarFactorRequest(String passwordActual, String codigo)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 170 | METODO | `RevocarFactorRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 175 | TIPO | `record FactorMfaResponse` | `public record FactorMfaResponse(UUID id, String tipo, String estado, java.time.Instant creadoAt, java.time.Instant confirmadoAt, java.time.Instant ultimoUsoAt)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 180 | TIPO | `record MfaEstadoResponse` | `public record MfaEstadoResponse(boolean mfaObligatorio, MetodosMfaDisponibles disponibles, MetodosMfaDisponibles permitidos, List<FactorMfaResponse> factores, int codigosRecuperacionDisponibles)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 184 | TIPO | `record PoliticaAutenticacionResponse` | `public record PoliticaAutenticacionResponse(boolean rotacionHabilitada, int rotacionIntervaloValor, String rotacionIntervaloUnidad, java.time.Instant rotacionActivadaAt, int longitudMinima, boolean exigirMayusculas, boolean exigirMinusculas, boolean exigirNumeros, boolean exigirSimbolos, boolean bloquearReutilizacion, int historialCantidad, boolean mfaObligatorio, boolean totpPermitido, boolean correoOtpPermitido, boolean personalizada, MetodosMfaDisponibles metodosDisponibles, long usuariosActivos, long usuariosSinFechaDeCambio, java.time.Instant actualizadaAt)` | EXPLICADO_COMPLETO | ARCHIVOS/08_POLITICA_AUTENTICACION.md §5 |  |
| `web/dto/Dtos.java` | 192 | TIPO | `record UsuarioResponse` | `public record UsuarioResponse(UUID id, String correo, String nombre, boolean activo, List<String> roles)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 195 | TIPO | `record CrearUsuarioRequest` | `public record CrearUsuarioRequest( String correo, String nombre, String password, List<UUID> rolIds)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 202 | METODO | `CrearUsuarioRequest.toString` | `public String toString()` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 207 | TIPO | `record EstadoRequest` | `public record EstadoRequest(Boolean activo)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 210 | TIPO | `record AsignarRolesRequest` | `public record AsignarRolesRequest(List<UUID> rolIds)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 213 | TIPO | `record RolResponse` | `public record RolResponse(UUID id, String codigo, String nombre, List<String> permisos)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 216 | TIPO | `record CrearRolRequest` | `public record CrearRolRequest( String codigo, String nombre, List<String> permisos)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 222 | TIPO | `record ActualizarRolRequest` | `public record ActualizarRolRequest(String nombre)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 225 | TIPO | `record PermisosRolRequest` | `public record PermisosRolRequest(List<String> permisos)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 228 | TIPO | `record PermisoResponse` | `public record PermisoResponse(String codigo, String descripcion)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 231 | TIPO | `record AuditoriaResponse` | `public record AuditoriaResponse(UUID id, UUID actorId, String accion, String entidad, UUID entidadId, String detalle, java.time.Instant creadoAt, UUID correlacionId, String actorTipo, String actorNombre, String actorCorreo, String actorEstado)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
| `web/dto/Dtos.java` | 236 | TIPO | `record PaginaResponse` | `public record PaginaResponse<T>(List<T> contenido, int pagina, int tamano, long total)` | EXPLICADO_COMPLETO | ARCHIVOS/17_DTOS_ADMIN_MFA_AUDITORIA.md |  |
