# 04 — Arquitectura de monolito modular de IncideSec

Documento verificado contra el código el 2026-11-19 (HEAD `2fd509b`). **No se modificó la arquitectura ni el código.** Donde algo no se pudo comprobar, se indica.

## 1. Fundamentos

### Monolito
1. *Sencillo:* una sola aplicación que se compila, se despliega y se ejecuta como un único programa.
2. *Profesional:* una unidad de despliegue que contiene todas las capacidades del sistema. Comparte un proceso y una base de datos, y sus partes se comunican por llamadas en memoria.
3. *En IncideSec:* el backend es un único JAR de Spring Boot (`backend/target/backend-0.0.1-SNAPSHOT.jar`) con una sola clase de arranque, `com.incidesec.backend.BackendApplication`.
4. *Ejemplo:* cuando Nexo responde, `ChatService` llama en memoria a `SenalService` y a `NotificacionService`. No hay ninguna petición HTTP entre ellos.
5. *Relación:* el frontend, el gateway, Wazuh, Ollama y el servicio Python son procesos **externos** que hablan con el monolito por HTTP.
6. *Por qué:* D1 lo justifica por el alcance de un proyecto de grado y la menor complejidad operativa.
7. *Alternativas:* microservicios (un servicio por módulo, con su propia base y comunicación en red) o una aplicación distribuida.

### Monolito modular
- Es un monolito cuyo código está dividido en **módulos funcionales** con fronteras explícitas: cada módulo agrupa su controlador, su servicio y sus repositorios. Los módulos se comunican por clases públicas de servicio, no metiéndose en las tripas de otro.
- En IncideSec son 11 paquetes bajo `com.incidesec.backend` (§2).

### Arquitectura por capas
- Cada módulo separa responsabilidades verticales: **web** (HTTP) → **servicio** (reglas y transacciones) → **repositorio/entidad** (persistencia).
- Una capa solo llama a la de abajo.
- **Coexistencia:** el monolito modular corta el sistema «a lo ancho» (por función de negocio) y las capas lo cortan «a lo alto» (por responsabilidad técnica). IncideSec usa los dos cortes.

### Diferencias con microservicios

| Aspecto | Monolito modular (IncideSec) | Microservicios |
|---|---|---|
| Despliegue | 1 JAR | N servicios independientes |
| Comunicación interna | Llamadas Java en memoria | HTTP o mensajería por la red |
| Base de datos | 1 PostgreSQL compartida | Una por servicio (habitualmente) |
| Transacciones | ACID locales con `@Transactional` | Distribuidas (sagas, consistencia eventual) |
| Operación | Simple (un proceso) | Orquestación, descubrimiento de servicios, observabilidad distribuida |
| Riesgo | Acoplamiento si no se vigilan las fronteras | Complejidad de red y de datos |

**Que existan componentes externos** (gateway SMTP, Wazuh, Ollama, FastAPI) **no convierte el núcleo en microservicios.** Son sistemas de terceros o procesos auxiliares integrados por contratos HTTP. El núcleo de reglas de negocio sigue siendo un solo proceso.

## 2. Arquitectura observada: módulos reales

```mermaid
flowchart TB
  subgraph JAR["backend (1 JAR Spring Boot 4.1.2, Java 21)"]
    SEG[seguridad<br/>70 clases]
    ORG[organizaciones<br/>9]
    INC[incidentes<br/>8]
    EVI[evidencias<br/>7]
    RIE[riesgos<br/>4]
    SEN[senales<br/>4]
    INT[integraciones<br/>53]
    AGE[agentes<br/>4]
    NOT[notificaciones<br/>6]
    IA[ia<br/>14]
    PLA[plataforma<br/>10]
  end
  DB[(PostgreSQL<br/>48 tablas)]
  JAR --> DB
```

| Módulo | Clases | Controladores (ruta base; número de endpoints) | Persistencia | Tablas principales (referenciadas en SQL o JPA) |
|---|---|---|---|---|
| `seguridad` | 70 | `AuthController` (`/api/auth`; 4), `MfaController` (`/api/auth/mfa`; 9), `AdminController` (`/api/admin`; 13), `SeguridadController` (`/api/seguridad`; 2), más `GlobalExceptionHandler` | JPA (8 entidades) + JDBC (MFA, auditoría, bootstrap) | `usuarios`, `roles`, `permisos`, `rol_permisos`, `usuario_roles`, `sesiones`, `eventos_auditoria`, `politicas_autenticacion`, `historial_contrasenas`, `factores_mfa`, `desafios_verificacion`, `codigos_recuperacion_mfa`, `organizaciones` |
| `organizaciones` | 9 | `OrganizacionController` (`/api/organizacion`; 5) | JPA (`ConfiguracionOrganizacion`) | `configuracion_organizacion` |
| `incidentes` | 8 | `IncidenteController` (`/api/incidentes`; 8) | JPA (`Incidente`, `AccionSeguimiento`) | `incidentes`, `acciones_seguimiento` |
| `evidencias` | 7 | `EvidenciaController` (`/api/incidentes/{id}/evidencias`; 5) | JPA (`Evidencia`) + almacén privado en disco | `evidencias` |
| `riesgos` | 4 | `RiesgoController` (`/api/riesgos`; 6) | JDBC | `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo` |
| `senales` | 4 | `SenalController` (`/api`; 10) | JDBC | `senales`, `senales_correo`, `senales_wazuh`, `adjuntos_correo`, `incidente_senal` |
| `integraciones` | 53 | `FuenteController` (13), `CredencialFuenteController` (4), `IngestaController` (2), `PoliticaCorreoController` (8), `GatewayPoliticasController` (2), `OrdenCorreoController` (`/api/correo`; 10), `GatewayOrdenesController` (2), `ContenidoCorreoController` (4) | JDBC | `fuentes_integracion`, `credenciales_fuente`, `credenciales_salientes_fuente`, `ejecuciones_ingesta`, `politicas_correo`, `despliegues_politica_correo`, `ordenes_correo` |
| `agentes` | 4 | `AgenteController` (`/api/integraciones/agentes-wazuh`; 7) | JDBC | `agentes_wazuh`, `activos` |
| `notificaciones` | 6 | `NotificacionController` (`/api/notificaciones`; 4) | JDBC | `notificaciones` |
| `ia` | 14 | `IaController` (`/api`; 7), `ChatController` (`/api/ia`; 7) | JDBC | `conversaciones_ia`, `mensajes_ia`, `modelos_ia`, `resultados_ia` |
| `plataforma` | 10 | `PlataformaController` (12), `PlataformaWazuhController` (4) | JDBC | `administradores_plataforma`, `sesiones_plataforma`, `invitaciones_admin`, `eventos_plataforma` |

Totales verificados:
- 23 controladores REST con 148 anotaciones de mapeo (`@Get/@Post/@Put/@Patch/@DeleteMapping`);
- 116 `@Transactional`;
- 106 `@PreAuthorize`;
- 12 entidades JPA y 22 archivos con JDBC;
- 5 tareas `@Scheduled`: `OrdenesCorreoProgramado`, `SondeoWazuhProgramado`, `CorreoAvisos`, `GeneradorNotificaciones` y `LimpiezaSesionesJob`, habilitadas por `Planificador.java` o por `LimpiezaSesionesJob`.

Los endpoints, las validaciones y las pruebas de cada módulo se detallarán en `EXPLICACION/backend/<modulo>/` (fase 2).

## 3. Capas observadas

```mermaid
flowchart LR
  C[Cliente React / Gateway / Postman] -->|HTTP JSON + cookie o X-Incidesec-Api-Key| F[Filtros de seguridad<br/>SesionCookieFilter · ColectorSecurityConfig]
  F --> W["web: @RestController<br/>valida DTO (records) y @PreAuthorize"]
  W --> S["servicio: reglas + @Transactional<br/>AuditoriaService"]
  S --> R["repositorio: JpaRepository o JdbcTemplate/JdbcClient"]
  R --> E["entidad JPA (12)"]
  R --> DB[(PostgreSQL)]
  S --> X["clientes externos:<br/>ClienteIa · ProveedorLlm · ClienteHttpsFijado (Wazuh) · JavaMailSender"]
```

| Capa | Paquete | Qué hace | Qué no debe hacer | Observación real |
|---|---|---|---|---|
| Controller | `*/web` | Recibe HTTP, valida el DTO, autoriza con `@PreAuthorize` y llama al servicio | Contener lógica de negocio | Cumplido en general (por verificar archivo por archivo en la fase 2) |
| DTO | `*/web/dto` | Contrato JSON (records Java) | Exponer entidades | Las entidades no salen por la API (regla de `CLAUDE.md`). **Desviación:** 3 repositorios importan DTO de `web/dto` (por ejemplo `senales/repositorio/SenalRepositorio` usa `SenalDtos.SenalResumen`): la capa de datos depende de la capa web |
| Service | `*/servicio` | Reglas, transacciones, auditoría | Hablar HTTP con el cliente | **Desviación:** `integraciones/servicio/OrdenesCorreoProgramado` usa JDBC directamente; `seguridad/servicio/AuditoriaConsultaService` también |
| Repository | `*/repositorio` | Acceso a datos (JPA o SQL explícito) | Reglas de negocio | Predomina JDBC con SQL escrito a mano |
| Entity | `*/entidad` | Mapeo JPA de una tabla | Salir por la API | Solo 12 tablas de 48 |
| Config | `*/config`, `plataforma/PlataformaConfig` | Beans, propiedades, Spring Security | — | `PlataformaConfig` usa JDBC |
| Seguridad transversal | `seguridad/seguridad` | Convierte la cookie opaca en `UsuarioAutenticado` y revalida la sesión en la BD en cada petición | — | `UsuarioAutenticado` se importa en 43 archivos |

## 4. Dependencias entre módulos (imports Java reales)

```mermaid
flowchart LR
  agentes --> integraciones
  integraciones --> agentes
  integraciones --> senales
  plataforma --> integraciones
  evidencias --> incidentes
  evidencias --> organizaciones
  senales --> incidentes
  ia --> senales
  ia --> notificaciones
  seguridad --> organizaciones
  organizaciones --> seguridad
  seguridad -.-> plataforma
  agentes & evidencias & ia & incidentes & integraciones & notificaciones & organizaciones & plataforma & riesgos & senales --> seguridad
```

Conteo de imports (`import com.incidesec.backend.<otro>`): integraciones → seguridad (45), plataforma → seguridad (18), ia → seguridad (17), notificaciones → seguridad (11), y así sucesivamente. **`seguridad` es el núcleo compartido:** `ApiException` (45 imports), `UsuarioAutenticado` (43), DTO comunes (63), `AuditoriaService` (23).

**Ciclos detectados (sin corregir):**
1. `agentes ↔ integraciones`. `AgenteService` importa `integraciones.repositorio.FuenteRepositorio`; `WazuhPullService` y `WazuhPullConfig` importan `agentes.repositorio.AgenteRepositorio` y `AgenteDtos.AgenteResponse`.
2. `seguridad ↔ organizaciones`. `PoliticaAutenticacionService` importa `organizaciones.repositorio.ConfiguracionOrganizacionRepository`.
3. `seguridad ↔ plataforma` (añadido el 2026-11-19, verificado en el código). `SecurityConfig.filtros` referencia el tipo `plataforma.web.PlataformaSesionFilter` y su constante `AUTORIDAD`; `plataforma` importa `MfaCripto`, `Totp`, `LimitadorLogin`, `PoliticaPassword`, `ProteccionCsrf` y otras clases. En ejecución es opcional (`ObjectProvider`). Detalle en `ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`.

**Acoplamiento por base de datos compartida.** Además de los imports, varios módulos consultan **tablas de otros módulos** con SQL directo:
- `ia` lee `incidentes`, `evidencias`, `senales*`, `evaluaciones_riesgo` y `acciones_seguimiento`;
- `notificaciones` lee `usuarios`, `roles`, `permisos` y `senales`;
- `plataforma` escribe `usuarios`, `roles` y `organizaciones`.

La frontera modular existe en los paquetes Java, pero **no en los datos**. En un monolito con una sola base es aceptable, siempre que el aislamiento por `organizacion_id` se cumpla en cada consulta. Esa es la razón de las FK compuestas.

**Cohesión:** alta en `riesgos`, `senales`, `incidentes` y `evidencias`. `integraciones` (53 clases) concentra Wazuh, el colector, las políticas de correo, las órdenes y el contenido de correo: es el módulo menos cohesivo y el candidato natural a dividirse (análisis, no cambio).

## 5. Integraciones: tipo de comunicación

| Desde | Hacia | Mecanismo | Autenticación | Evidencia en el código |
|---|---|---|---|---|
| Módulo Java | Módulo Java | Llamada en memoria | — | imports (§4) |
| Backend | PostgreSQL | JDBC (driver `postgresql`) y JPA | Usuario de BD por variable de entorno | `application.properties` |
| React | Backend | REST JSON, `/api` (proxy de Vite en desarrollo; Caddy en la demo) | Cookie HttpOnly `__Host-incidesec_sid` + `X-XSRF-TOKEN` | `frontend/src/shared/api/http.ts` |
| Adaptador del gateway (Python) | Backend | HTTPS **pull/push** a `/api/ingesta/*` | `X-Incidesec-Api-Key` por función; Service Token de Cloudflare opcional | `gateway/adaptador/incidesec_adaptador.py`, `ColectorSecurityConfig` |
| Adaptador | Postfix | Comandos locales: `postqueue -j`, `sudo -n incidesec-postsuper` (`postsuper -H/-h`), `incidesec-postcat` | sudoers limitado a los envoltorios | `gateway/scripts/` |
| Adaptador | Rspamd | Escribe `politicas.json`, ejecuta `rspamadm configtest` y `systemctl reload rspamd`, y lee `rspamd.log` | Usuario `incidesec-adaptador`, grupo `_rspamd` | `instalar-politicas.sh` |
| Postfix | Rspamd | Protocolo **milter** en `127.0.0.1:11332` | Local | `ESTADO_ACTUAL.md` §0.S5 |
| Backend | Wazuh Indexer y Manager | HTTPS saliente (`wazuh-alerts-*/_search`, `/security/user/authenticate`, `/agents`) con IP fijada | Credenciales de servicio cifradas (V7, AES-256-GCM) | `WazuhPullService`, `ClienteHttpsFijado`, `OperacionesWazuh` |
| Backend | Servicio de IA (FastAPI) | HTTP a `127.0.0.1:8090` (`/v1/clasificar`, `/v1/similares`, `/v1/resumen`, `/v1/estado`) | `X-Incidesec-Ia-Token` | `ClienteIa`, `ia/servicio/app.py` |
| Backend | Ollama | HTTP a `127.0.0.1:11434/api/chat` (nativo; `num_ctx` 8192) | Solo loopback | `ProveedorLlm`, `iniciar.ps1` |
| Backend | SMTP saliente | `JavaMailSender` (STARTTLS obligatorio) | Contraseña de aplicación por variable de entorno | `SmtpMfaMailer`, `CorreoAvisos` |

## 6. Persistencia y transacciones

- Las transacciones las declaran los servicios con `@Transactional` (116 anotaciones).
- Se usan bloqueos explícitos donde hay carrera:
  - `PESSIMISTIC_WRITE` en el login frente al cambio de contraseña;
  - `FOR UPDATE` en órdenes y en la organización;
  - `FOR UPDATE SKIP LOCKED` en la expiración de órdenes;
  - `pg_advisory_xact_lock` en la aprobación de agentes Wazuh.
- La integridad la impone la base, no solo Java: CHECK de estados, FK compuestas por organización, índices únicos parciales (`ux_ordenes_correo_abierta`, `ux_agentes_wazuh_vigente`, `ux_senales_externas`) y triggers de protección de la evidencia y del historial.
- La idempotencia de la ingesta se logra con `ON CONFLICT … DO NOTHING` sobre `(organizacion_id, fuente_tipo, fuente_clave, identificador_externo)`.

## 7. Seguridad transversal

| Mecanismo | Dónde | Estado |
|---|---|---|
| Autenticación con sesión opaca (32 bytes; la BD guarda solo el SHA-256) en una cookie `__Host-` HttpOnly, Secure y SameSite=Strict | `SesionCookieFilter`, `SesionAutenticador`, `EmisorSesion` | Implementado y probado |
| CSRF propio (`X-XSRF-TOKEN`) y comprobación de `Origin` (el CSRF de Spring está desactivado porque no aplica a este diseño) | `SecurityConfig` (línea 55), `SesionCookieFilter` | Implementado y probado |
| `SessionCreationPolicy.STATELESS`: no hay `HttpSession`; el estado vive en la tabla `sesiones` | `SecurityConfig` | Implementado |
| Autorización RBAC con 37 permisos y `@PreAuthorize` (106) | `Permisos.java` | Implementado y probado |
| Aislamiento por organización: la organización sale de la sesión; un recurso de otra organización da 404 | Servicios y repositorios con `organizacion_id`; FK compuestas | Probado (`MultiempresaWazuhIT`, `AdminIT`) |
| MFA: TOTP (RFC 6238, secreto AES-256-GCM) y OTP por correo | `seguridad/mfa` | Probado; sin validación con teléfono |
| Credenciales de máquina por fuente y función | `ColectorSecurityConfig`, `credenciales_fuente.ambito` | Probado |
| Auditoría append-only | `AuditoriaService`, `eventos_auditoria` | Probado |
| Limitadores de intentos (en memoria, una sola instancia) | `LimitadorLogin`, `LimitadorColector` | Probado; no sirve con varias instancias |

## 8. Arquitectura prevista frente a observada

| Aspecto | Previsto (`CLAUDE.md`, D1) | Encontrado | Evidencia | Desviación | Consecuencia | Estado |
|---|---|---|---|---|---|---|
| Unidad de despliegue | Monolito modular | 1 JAR, 1 `@SpringBootApplication` | `BackendApplication.java` | Ninguna | — | Conforme |
| Lista de módulos | 10 módulos | 11 (más `plataforma`) | `ls backend/.../backend` | `CLAUDE.md` incompleto | Documentación | Por corregir en la documentación |
| Capas web → servicio → repositorio | Estrictas | Mayormente; 3 repositorios dependen de `web/dto`; JDBC en `OrdenesCorreoProgramado`, `AuditoriaConsultaService` y `PlataformaConfig` | grep de imports | Leve | Acoplamiento de capas | Observación |
| Dependencias entre módulos | Sin ciclos (implícito) | 3 ciclos (corregido el 2026-11-19) | §4 | Moderada | Dificulta extraer módulos | Observación |
| Persistencia | JPA y JDBC | 12 entidades JPA; el resto por SQL | §2 | Decisión de facto | `ddl-auto=validate` cubre poco del esquema | Observación |
| Seguridad | Cookie opaca, sin JWT | Conforme | `SecurityConfig` | — | — | Conforme |
| Integraciones | Gateway administrado fuera, en solo lectura (D-GW-01) | Políticas y órdenes por pull (D-GW-05 y D-GW-06) | `GatewayOrdenesController` | Cambio aprobado | Hay que explicarlo como una evolución | Conforme con la decisión vigente |
| IA | Python y FastAPI | Servicio auxiliar en loopback; Nexo en Ollama | §5 | — | — | Conforme |

## 9. Defensa

### Explicación de un minuto
«IncideSec es un **monolito modular**: un único backend Spring Boot, dividido en 11 módulos funcionales (seguridad, incidentes, riesgos, evidencias, señales, integraciones, etc.), cada uno con capas de controlador, servicio y repositorio sobre una sola base PostgreSQL. Lo elegimos porque para una MYPE o PYME, y para un proyecto de grado, la operación de microservicios no se justifica: necesitamos transacciones ACID simples y un solo despliegue. Los sistemas externos (el gateway de correo con Postfix y Rspamd, Wazuh, Ollama y el clasificador en Python) se integran por contratos HTTP autenticados. No forman parte del núcleo, y por eso no lo convierten en microservicios.»

### Explicación de cinco minutos (guion)
1. **El problema:** registrar, evaluar y dar seguimiento a incidentes que llegan por correo, por Wazuh o por registro manual, para varias organizaciones aisladas entre sí.
2. **El núcleo:** un JAR con 11 paquetes. El módulo `seguridad` es transversal: autentica con una cookie opaca, revalida la sesión en la BD en cada petición y autoriza con 37 permisos.
3. **Las capas:** el controlador valida y autoriza; el servicio aplica las reglas en una transacción y audita; el repositorio ejecuta SQL o JPA.
4. **Los datos:** 48 tablas. El aislamiento entre organizaciones lo garantizan las FK compuestas `(organizacion_id, id)`, no solo el código.
5. **Las integraciones:**
   - el gateway informa eventos y tira órdenes con claves separadas por función;
   - IncideSec consulta Wazuh en solo lectura;
   - la IA corre en loopback.
6. **Los límites honestos:** tres ciclos entre módulos (de compilación, no de beans), acceso SQL a tablas de otros módulos y el módulo `integraciones` demasiado grande. Son deudas conocidas y no impiden el funcionamiento.

### Diez preguntas difíciles, con respuestas basadas en el código

1. **¿Por qué no microservicios?** Por D1: alcance y operación. Un solo proceso permite usar `@Transactional` local (116 usos) sin sagas. Los procesos externos se integran por HTTP sin compartir código.
2. **¿Dónde están las fronteras de los módulos?** En los paquetes `com.incidesec.backend.<modulo>`. No hay un control automático tipo Spring Modulith o ArchUnit (no encontrado en `pom.xml`). Las fronteras se mantienen por convención.
3. **¿Hay dependencias circulares?** Sí, tres, todos de compilación y ninguno de beans: `agentes ↔ integraciones` (`AgenteService` ↔ `WazuhPullService`), `seguridad ↔ organizaciones` (`PoliticaAutenticacionService`) y `seguridad ↔ plataforma` (`SecurityConfig` ↔ `PlataformaSesionFilter`/`PlataformaService`).
4. **¿Cómo se evita que una empresa vea datos de otra?** La organización sale de la sesión (`UsuarioAutenticado`), nunca del cliente; cada consulta filtra por `organizacion_id`; las FK compuestas lo imponen en la base; un recurso ajeno responde 404. Probado en `MultiempresaWazuhIT`.
5. **¿Por qué no JWT?** Se eliminó (D99, commit `71b3363`) a favor de una sesión opaca revocable al instante, porque la BD guarda solo su hash.
6. **¿Por qué tanto JDBC y tan poco JPA?** Gran parte del esquema son tablas con restricciones complejas, consultas con `ON CONFLICT`, `FOR UPDATE SKIP LOCKED` o `LATERAL`, donde el SQL explícito es más claro. Coste: `ddl-auto=validate` solo cubre 12 tablas.
7. **¿Qué pasa si se cae Ollama o el servicio Python?** Están apagados por defecto (`incidesec.llm.habilitado=false`, `incidesec.ia.habilitada=false`). El chat responde con un código de error controlado (por ejemplo `LLM_DESHABILITADO`, `LLM_TIEMPO_AGOTADO`) y el resto del sistema sigue funcionando.
8. **¿El gateway es parte de IncideSec?** No. Es infraestructura externa (Postfix y Rspamd en Ubuntu). IncideSec aporta el adaptador Python, el módulo Lua y los envoltorios de `gateway/`, que se ejecutan allí y tiran órdenes por HTTPS. IncideSec nunca se conecta al gateway (D-GW-02 y D-GW-05).
9. **¿Cómo escala?** Verticalmente sin problema. En horizontal hay límites documentados: limitadores en memoria, la bandera del sondeo Wazuh en memoria y `MarcaTiempo` monótona solo dentro de una JVM (§0.MO).
10. **¿Cuál es la mayor deuda arquitectónica?** El módulo `integraciones` (53 clases) mezcla Wazuh y correo, y varios módulos leen tablas ajenas por SQL. Dividirlo (por ejemplo en `correo` y `wazuh`) sería el siguiente paso, sin cambiar el despliegue.
