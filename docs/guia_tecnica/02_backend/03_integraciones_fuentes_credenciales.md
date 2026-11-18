# 03. Integraciones: fuentes, credenciales técnicas y verificación

Documento de la serie `docs/guia_tecnica/`. Verificado contra el código el 2026-11-16. El código manda sobre las guías antecedentes ([`GUIA_COMPLETA_MODULO_INTEGRACIONES.md`](../../arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md)). Continúa en [04_wazuh_agentes_ingesta_senales.md](04_wazuh_agentes_ingesta_senales.md). Contexto general: [../01_ARQUITECTURA_GENERAL.md](../01_ARQUITECTURA_GENERAL.md), [../04_SEGURIDAD.md](../04_SEGURIDAD.md), [../05_BASE_DE_DATOS.md](../05_BASE_DE_DATOS.md), [../06_WAZUH.md](../06_WAZUH.md), [../07_GATEWAY_SMTP.md](../07_GATEWAY_SMTP.md).

Ruta raíz de código: `backend/src/main/java/com/incidesec/backend/integraciones/` (en adelante `integraciones/`). Pruebas: `backend/src/test/java/com/incidesec/backend/integraciones/`.

## 1. Propósito

El paquete `integraciones` conecta IncideSec con sistemas externos que producen **señales técnicas** (correo vía gateway Postfix/Rspamd, alertas de Wazuh, eventos de una API genérica). Este documento cubre la parte de **configuración y confianza**:

1. Registro y ciclo de vida de las **fuentes** (`fuentes_integracion`).
2. **Credenciales de entrada**: claves de API del colector (IncideSec es el servidor; se guarda solo una huella SHA-256).
3. **Credenciales de salida**: usuario y secreto con los que IncideSec consulta Wazuh (se guardan cifradas con AES-GCM).
4. Controles de **conexión saliente**: validación de destino (anti-SSRF), cliente HTTPS fijado, lista cerrada de operaciones.
5. **Asistentes de verificación** de Wazuh y del gateway de correo.

La ingesta y el sondeo están en el documento 04.

## 2. Arquitectura

Capas del módulo (según `CLAUDE.md`): `web` y `web/dto` (REST), `servicio` (lógica), `repositorio` (JDBC `JdbcTemplate`, sin entidades JPA), `config` (beans y cadena de seguridad). Cuatro particularidades reales:

- Los repositorios usan **SQL directo con `JdbcTemplate`**; no hay carpeta `entidad` en `integraciones`. Los `record` internos (`Fila`, `Vigente`, `Metadatos`) son proyecciones, no entidades JPA.
- Hay **dos cadenas de Spring Security**: la de sesión (usuarios, cookie opaca) y la del colector para `/api/ingesta/**` con clave de API (`ColectorSecurityConfig`, `@Order(1)`).
- Los beans de salida (`DestinoSaliente`, `CifradoCredenciales`, `WazuhPullService`, …) se crean en `WazuhPullConfig`, no por `@Service`.
- Las migraciones V4 (`credenciales_fuente`) y V7 (`credenciales_salientes_fuente`) están en `backend/sql/propuestas/`, no en `db/migration` (ver [05_BASE_DE_DATOS.md](../05_BASE_DE_DATOS.md)).

```mermaid
flowchart TD
    UI[Frontend ADMIN] -->|cookie + CSRF| FC[FuenteController]
    UI --> CFC[CredencialFuenteController]
    FC --> FS[FuenteService]
    FC --> CSS[CredencialSalienteService]
    FC --> VWS[VerificacionWazuhService]
    FC --> VGS[VerificacionGatewayService]
    FC --> WPS[WazuhPullService.sondear]
    CFC --> CFS[CredencialFuenteService]
    FS --> FR[FuenteRepositorio]
    CFS --> CR[CredencialFuenteRepositorio]
    CSS --> CSR[CredencialSalienteRepositorio]
    CSS --> CC[CifradoCredenciales]
    FR --> T1[(fuentes_integracion)]
    CR --> T2[(credenciales_fuente)]
    CSR --> T3[(credenciales_salientes_fuente)]
    COL[Colector Postfix o API] -->|X-Incidesec-Api-Key| CSC[ColectorSecurityConfig.ColectorFilter]
    CSC --> AC[AutenticadorColector]
    AC --> LC[LimitadorColector]
    AC --> CR
```

## 3. Estructura de carpetas

```
integraciones/
  config/      ColectorSecurityConfig.java  WazuhPullConfig.java
  repositorio/ FuenteRepositorio  CredencialFuenteRepositorio  CredencialSalienteRepositorio
               IngestaRepositorio  CorreoRepositorio            (los dos últimos: documento 04)
  servicio/    FuenteService  FuenteValidador  ClavesSecretas
               CredencialFuenteService  CredencialSalienteService  CifradoCredenciales
               ClaveApi  AutenticadorColector  LimitadorColector
               DestinoSaliente  ClienteHttpsFijado  OperacionesWazuh
               VerificacionWazuhService  VerificacionGatewayService
               (WazuhPullService, SondeoWazuhProgramado, Wazuh*, Ingesta*, Correo*, Normalizador*: documento 04)
  web/         FuenteController  CredencialFuenteController  IngestaController
  web/dto/     FuentesDtos  CredencialesDtos  IngestaDtos  CorreoDtos
```

## 4. Archivos relevantes (clase por clase)

### 4.1 `FuenteController`
- **Archivo**: `integraciones/web/FuenteController.java`, base `/api/integraciones/fuentes`.
- **Responsabilidad**: exponer CRUD de fuentes, activación, sondeo manual, verificaciones y credenciales salientes. No contiene lógica.
- **Métodos / endpoints**: `GET /` (listar, filtros `tipo`, `activa`); `GET /capacidades`; `GET /{id}`; `POST /` (201); `PUT /{id}`; `POST /{id}/activar`; `POST /{id}/desactivar`; `POST /{id}/sondear?recuperarHoras=`; `POST /{id}/wazuh/verificar`; `GET|POST /{id}/credenciales-salientes`; `POST /{id}/credenciales-salientes/{proposito}/revocar`; `POST /{id}/correo/verificar`.
- **Entradas**: `CrearFuenteRequest`, `ActualizarFuenteRequest`, `CredencialSalienteRequest`, `ReautenticacionRequest` (todos `@Valid`).
- **Salidas**: `FuenteResponse`, `SondeoResponse`, `CapacidadesResponse`, `List<Metadatos>`, `VerificacionWazuhService.Resultado`, `VerificacionGatewayService.Resultado`.
- **Validaciones**: Bean Validation en DTO; reglas de negocio en `FuenteValidador`.
- **Seguridad**: lectura `PERM_FUENTES_LEER`; todo lo que cambia estado o consulta al exterior `PERM_FUENTES_GESTIONAR` (`@PreAuthorize`). La organización sale de `@AuthenticationPrincipal UsuarioAutenticado`.
- **Persistencia**: ninguna directa.
- **Dependencias**: `FuenteService`, `WazuhPullService`, `VerificacionWazuhService`, `VerificacionGatewayService`, `CredencialSalienteService`.
- **Pruebas**: `FuentesIT`, `WazuhPullIT`, `VerificacionWazuhIT`, `VerificacionGatewayIT`, `CredencialesSalientesIT`.
- **Estado**: implementado y probado (integración contra `Incidesec_test`).

### 4.2 `FuenteService` y `FuenteValidador`
- **Archivo**: `integraciones/servicio/FuenteService.java`, `FuenteValidador.java`.
- **Responsabilidad**: `FuenteService` orquesta crear/actualizar/activar/desactivar con transacción y auditoría; `FuenteValidador` (clase `final` estática) concentra las reglas.
- **Métodos relevantes**: `listar`, `obtener`, `crear`, `actualizar`, `activar`, `desactivar`, `aRespuesta` (privado: oculta `confirmadaPor`, añade último sondeo si es WAZUH).
- **Validaciones** (`FuenteValidador`): tipo `CORREO|WAZUH|API`; modos permitidos por tipo (`MODOS_POR_TIPO`: CORREO solo PUSH, WAZUH solo PULL, API ambos); clave `[A-Za-z0-9][A-Za-z0-9_.-]{0,99}`; endpoint solo `http(s)` sin userinfo, consulta ni fragmento; `referenciaSecreto` es un identificador, nunca el secreto; intervalo PULL 30..86400 s (PUSH no lleva intervalo; si falta en PULL se asigna 3600); configuración JSON de ≤ 8192 bytes con **lista blanca de campos por tipo** (`indice`, `verificarTls`, `managerUrl`, `managerReferencia`, `modalidad` para WAZUH; `gateway`, `dominio`, `gatewayHost` para CORREO; `version` para API; `etiqueta` común). Un campo con apariencia de secreto (`ClavesSecretas.parece`) produce el mensaje "no puede contener secretos"; valores con credenciales embebidas, `Bearer/Basic`, pares `clave=valor` secretos o `?x=` se rechazan. `FuenteService.configuracion` elimina del JSON del cliente las claves `verificacion` y `confirmacion`: solo las escribe el servidor.
- **Reglas de negocio**: no se modifica una fuente activa (409 `FUENTE_ACTIVA`); activar exige `referenciaSecreto` (salvo WAZUH con credencial V7 `INDEXER` activa) y, en PULL, endpoint e intervalo (409 `FUENTE_INCOMPLETA` con lista de motivos); clave duplicada 409 `FUENTE_DUPLICADA` (índice único `ux_fuentes_clave_vigente`).
- **Seguridad**: toda consulta lleva `organizacion_id` de la sesión; fuente ajena o inexistente: 404. Auditoría con `auditoria.registrarAtomico` (`FUENTE_CREADA`, `FUENTE_ACTUALIZADA`, `FUENTE_ACTIVADA`, `FUENTE_DESACTIVADA`).
- **Persistencia**: `FuenteRepositorio` (`insertar`, `actualizar`, `bloquear` con `FOR UPDATE`, `compartir` con `FOR SHARE`, `fijarActiva`, `ultimoSondeo`, `wazuhProgramables`, `dedicadasVerificadas`, `organizacionesVerificadas`, `bloquearInstancia`, …) sobre `fuentes_integracion`.
- **Pruebas**: `FuenteValidadorTest` (10), `FuenteServiceTest` (5), `FuentesIT` (7), `ClavesSecretasTest` (2).
- **Estado**: implementado y probado.

### 4.3 `ClavesSecretas`
- **Archivo**: `integraciones/servicio/ClavesSecretas.java`.
- **Responsabilidad**: detector de nombres de campo que "parecen" secretos (`passw`, `token`, `apikey`, `bearer`, `cookie`, …), con normalización Unicode (NFKC/NFD), detección de letras no ASCII, camelCase y pares (`api`+`key`, `session`+`id`). Se usa en `FuenteValidador` (rechazar) y en `NormalizadorSenal` (redactar a `[REDACTADO]`).
- **Método**: `parece(String nombre)`. Un nombre mayor de 100 caracteres devuelve `true` (falla cerrada).
- **Limitación**: es heurístico por nombre; no analiza valores.
- **Pruebas**: `ClavesSecretasTest`, `NormalizadorSenalTest`. **Estado**: implementado y probado.

### 4.4 `CredencialFuenteController` y `CredencialFuenteService` (clave de API de entrada)
- **Archivo**: `integraciones/web/CredencialFuenteController.java` (`/api/integraciones/fuentes/{fuenteId}/credenciales`), `servicio/CredencialFuenteService.java`.
- **Responsabilidad**: emitir, listar, rotar y revocar claves de API para el colector. Solo fuentes en modo **PUSH** (409 `FUENTE_NO_PUSH`). Máximo 2 vigentes por fuente (`MAX_VIGENTES`, 409 `LIMITE_CREDENCIALES`).
- **Endpoints**: `GET /`, `POST /` (201), `POST /{id}/rotar` (201), `POST /{id}/revocar`. Lectura `PERM_FUENTES_LEER`; el resto `PERM_FUENTES_GESTIONAR`.
- **DTO**: `CrearCredencialRequest(passwordActual, expiraEnDias 1..365, ambito)`, `RotarCredencialRequest(passwordActual, solapamientoHoras 0..168, expiraEnDias)`, `RevocarCredencialRequest(passwordActual)`; respuestas `CredencialCreada` (única vez que aparece la clave completa, con `aviso`) y `CredencialResponse` (sin secreto, con `vigente`). `ambito` (H-14, D-GW-07; columna de V8): `INGESTA` (por defecto), `POLITICAS` u `ORDENES`; estos dos últimos solo en fuentes CORREO. Detalle: doc. 07 §16.
- **Reglas**: crear, rotar y revocar **reautentican** al actor (`PoliticaAutenticacionService.reautenticar`). Rotar: emite la nueva y acota la expiración de la anterior a `ahora + solapamientoHoras` (24 h por defecto; 0 la revoca de inmediato). Auditoría con `registrarDetalle` (`CREDENCIAL_FUENTE_CREADA/ROTADA/REVOCADA`), sin el secreto.
- **Persistencia**: `CredencialFuenteRepositorio` → tabla `credenciales_fuente` (`identificador_publico`, `secreto_hash`, `estado`, `expira_at`, `ultimo_uso_at`, …). Se guarda **solo la huella SHA-256 del secreto**; el secreto no se puede reconstruir.
- **Pruebas**: `ColectorIngestaIT` (12), `ClaveApiTest` (3). **Estado**: implementado y probado.

### 4.5 `ClaveApi`
- **Archivo**: `integraciones/servicio/ClaveApi.java` (utilitaria `final`).
- **Formato**: `isc_<identificador 24 alfanuméricos>.<secreto 43 chars base64url (32 bytes)>`, cabecera `X-Incidesec-Api-Key`. `analizar` aplica la expresión `^isc_([A-Za-z0-9]{16,32})\.([A-Za-z0-9_-]{43})$` y limita la cabecera a 128 caracteres.
- **Métodos**: `generar()` (usa `SecureRandom`), `analizar(cabecera)`, `huella(secreto)` (SHA-256 hexadecimal), `coincide(huellaEsperada, secretoPresentado)` (comparación en tiempo constante con `MessageDigest.isEqual`).
- **Seguridad**: `toString()` de `Generada` y `Presentada` oculta el secreto.
- **Estado**: implementado y probado (`ClaveApiTest`).

### 4.6 `AutenticadorColector`, `LimitadorColector`, `ColectorSecurityConfig`
- **Archivos**: `servicio/AutenticadorColector.java`, `servicio/LimitadorColector.java`, `config/ColectorSecurityConfig.java`.
- **Responsabilidad**: autenticar la petición máquina-a-máquina de `/api/ingesta/**` y fijar el contexto (`ContextoColector(ContextoFuente, credencialId)`), de modo que **la organización y la fuente salen de la credencial, nunca del cuerpo**.
- **Flujo de `autenticar(cabecera, ip)`**: analizar formato → buscar credencial vigente por identificador público (`buscarVigente`) → comparar huellas (con huella ficticia si no existe, para igualar el tiempo de respuesta) → `LimitadorColector.reservarCredencial` (por defecto 120 peticiones/minuto por credencial, `incidesec.colector.max-peticiones-minuto`) → `marcarUso` (a lo sumo una vez por minuto). Un fallo cuenta contra la IP (`registrarFalloIp`, 20/min por defecto, `incidesec.colector.max-fallos-ip-minuto`) y responde 401 `CLAVE_API_INVALIDA` o 429 `DEMASIADOS_INTENTOS`; exceder el cupo responde 429 `DEMASIADAS_PETICIONES` con `Retry-After`. El fallo se audita como `COLECTOR_AUTENTICACION_FALLIDA` como máximo una vez por minuto y credencial.
- **`LimitadorColector`**: ventana fija de 1 minuto en memoria (`ConcurrentHashMap`), tope de 20 000 claves; si se llena falla cerrado (429) para credenciales y auditoría.
- **`ColectorSecurityConfig`**: cadena `@Order(1)` con `securityMatcher("/api/ingesta/**")`, sin CSRF ni CORS, sin sesión, autoridad única `COLECTOR_INGESTA`. `ColectorFilter` rechaza `OPTIONS` (403), exige `Content-Length` en POST (411 si falta o hay `Transfer-Encoding`), tope de cuerpo 2 MiB (413) y traduce `DataAccessException` a 503.
- **Limitación**: el limitador es por instancia (memoria); con varias réplicas el cupo se multiplica.
- **Pruebas**: `ColectorIngestaIT` (autenticación, rotación, límites). **Estado**: implementado y probado.

### 4.7 `CifradoCredenciales`, `CredencialSalienteService`, `CredencialSalienteRepositorio` (clave V7)
- **Archivos**: `servicio/CifradoCredenciales.java`, `servicio/CredencialSalienteService.java`, `repositorio/CredencialSalienteRepositorio.java`; beans en `WazuhPullConfig`.
- **Responsabilidad**: guardar el usuario y el secreto con los que IncideSec consulta Wazuh (propósito `INDEXER` o `MANAGER`), de forma que el secreto **nunca se almacene ni se devuelva en claro**.
- **Cifrado**: AES-256-GCM (JCA), nonce aleatorio de 12 bytes, etiqueta de 128 bits. El dato guardado es `nonce || cifrado+etiqueta`. Los **datos asociados autenticados (AAD)** son `organizacion|fuente|propósito|instancia|versión`: copiar el cifrado a otra organización, fuente, propósito o cambiar el destino lo vuelve indescifrable (`Ilegible`). La `versión` de clave es `v1:` + 6 bytes (12 hex) de SHA-256 de la clave. La clave maestra de 32 bytes (base64) viene de `incidesec.integraciones.credenciales.clave` o de un archivo (`clave-archivo`); las anteriores (`claves-anteriores`) solo sirven para descifrar durante una rotación. **No se documentan valores**: las variables de entorno correspondientes son `INCIDESEC_CREDENCIALES_CLAVE`, `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO` e `INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES`, y nunca deben estar en archivos versionados. Si no hay clave, `disponible()` es falso y el servicio responde 503 `CREDENCIALES_SALIENTES_NO_DISPONIBLE`; una clave con formato inválido aborta el arranque.
- **Métodos de `CredencialSalienteService`**: `listar`, `registrar` (reautentica; valida propósito, usuario `[A-Za-z0-9._@-]{1,128}`, secreto 1..1024 sin caracteres de control; bloquea la fuente `FOR UPDATE`; revoca la activa y crea la nueva; borra el arreglo `char[]` y el `byte[]` en memoria), `revocar`, `buscar` (implementa `WazuhPullService.AlmacenCredenciales`; descifra solo en memoria, marca uso), `gestiona`, `recifrarPendientes` (re-cifra por lotes de 500 con la clave actual).
- **Endpoints** (en `FuenteController`): `GET|POST /api/integraciones/fuentes/{id}/credenciales-salientes`, `POST …/{proposito}/revocar`. Respuesta: `Metadatos(id, propósito, usuario, estado, creadaAt, ultimoUsoAt, revocadaAt)`; **sin secreto**.
- **Persistencia**: tabla `credenciales_salientes_fuente` (V7, propuesta; `secreto_cifrado BYTEA`, `clave_version`, `estado ACTIVA|REVOCADA`). `disponible()` del repositorio consulta `to_regclass`, de modo que sin V7 el servicio responde 503 en lugar de fallar.
- **Seguridad**: una credencial revocada o ilegible **no cae a la referencia del operador** (auditoría A5, probado en `PrecongelacionBdTemporalIT`).
- **Pruebas**: `CifradoCredencialesTest` (5), `CredencialesSalientesIT` (5), `PrecongelacionBdTemporalIT` (2).
- **Estado**: implementado y probado en base temporal y en `Incidesec_test` (47 tablas). **Pendiente**: `recifrarPendientes` solo se invoca desde una prueba; no hay disparador automático ni endpoint (verificado con búsqueda en el código).

### 4.8 `DestinoSaliente` (anti-SSRF)
- **Archivo**: `servicio/DestinoSaliente.java`; bean en `WazuhPullConfig`.
- **Responsabilidad**: validar toda URL de conexión saliente. Solo `https`; sin credenciales, consulta ni fragmento; puerto en lista (`incidesec.integraciones.salientes.puertos`, por defecto 443, 9200, 55000); el nombre se resuelve y **todas** las direcciones deben ser públicas (se rechazan loopback, RFC1918/ULA, link-local incluido metadatos 169.254.169.254, CGNAT, multicast, reservadas, IPv4 mapeada en IPv6 y formas numéricas no canónicas).
- **Recursos confiables administrados** (`incidesec.integraciones.salientes.confiables`, `host:puerto[=ip]`, definidos por el operador): relajan solo "dirección privada"; una IP fijada puede ser CGNAT (laboratorio Tailscale). Nunca loopback, link-local ni multicast.
- **Métodos**: `validar(url)` → `Validado(uri, direccion, puerto, confiableAdministrado)`; `validarRedireccion`. Error: `Rechazado` con código para auditoría (hacia el usuario siempre un error genérico, para no ser oráculo de DNS).
- **Pruebas**: `DestinoSalienteTest` (12). **Estado**: implementado y probado.

### 4.9 `ClienteHttpsFijado` y `OperacionesWazuh`
- **Archivos**: `servicio/ClienteHttpsFijado.java`, `servicio/OperacionesWazuh.java`.
- **`ClienteHttpsFijado.enviar(destino, método, ruta, cabeceras, cuerpo)`**: conecta a la **dirección fijada** (sin re-resolver: evita DNS rebinding), verifica certificado contra el nombre original (SNI + identificación de endpoint HTTPS, nunca trust-all), solo TLS 1.2/1.3, no sigue redirecciones, limita cabeceras (16 KiB), cuerpo (2 MiB en la configuración real) y tiempo (conexión 5 s, lectura 15 s, total 30 s). Fallos: `Fallo` con códigos `SOLICITUD_INVALIDA`, `RESPUESTA_INVALIDA`, `RESPUESTA_DEMASIADO_GRANDE`, `TIEMPO_AGOTADO`, `REDIRECCION_NO_PERMITIDA`, y TLS.
- **`OperacionesWazuh`**: lista cerrada de operaciones permitidas (solo lectura): `POST /security/user/authenticate`, `GET /`, `GET /agents?select=…&limit=…[&agents_list=…]`, `POST /wazuh-alerts-…/_search`. Cualquier otra combinación método+ruta lanza `OPERACION_NO_PERMITIDA` antes de salir del servidor.
- **Pruebas**: `ClienteHttpsFijadoTest` (6), `WazuhPullIT` (con `SimuladorWazuh`). **Estado**: implementado y probado.

### 4.10 `VerificacionWazuhService`
- **Archivo**: `servicio/VerificacionWazuhService.java`, endpoint `POST /api/integraciones/fuentes/{id}/wazuh/verificar` (`FUENTES_GESTIONAR`).
- **Responsabilidad**: asistente de vinculación. Llama a `WazuhPullService.inspeccionar` (red, **fuera de transacción**) con pasos `INDEXER_DESTINO`, `INDEXER_CREDENCIAL`, `INDEXER_AUTENTICACION`, `INDEXER_LECTURA`, y `MANAGER_*` si hay `managerUrl`. Si el Indexer autenticó y devolvió `cluster_uuid`, **el servidor** escribe `configuracion.verificacion` bajo bloqueo por instancia y calcula el estado con `VinculacionWazuh` (detalle en doc. 04). Resultado: pasos con códigos cerrados, versiones, modalidad, vinculación y agentes visibles (`incorporable`).
- **Pruebas**: `VerificacionWazuhIT` (7), `MultiempresaWazuhIT` (5). **Estado**: implementado y probado contra simulador.

### 4.11 `VerificacionGatewayService`
- **Archivo**: `servicio/VerificacionGatewayService.java`, endpoint `POST …/{id}/correo/verificar`.
- **Responsabilidad**: comprobar, en **solo lectura**, una fuente CORREO: configuración (`dominio` y `gatewayHost` válidos), DNS MX del dominio (consulta JNDI/DNS con timeout 2 s; no modifica nada), credencial del colector vigente, fuente activa y eventos en las últimas 24 h (`IngestaRepositorio.actividad`). El estado se **deriva en cada consulta** (no se guarda): `PENDIENTE_CONFIGURACION`, `DNS_NO_VALIDO`, `ESPERANDO_EVENTOS`, `OPERATIVO`, `DEGRADADO`. Audita `GATEWAY_VERIFICACION`.
- **Limitación declarada en el código**: sin latido del colector, un dominio con poco correo aparecerá DEGRADADO.
- **Pruebas**: `VerificacionGatewayServiceTest` (3), `VerificacionGatewayIT` (2). **Estado**: implementado y probado.

### 4.12 `WazuhPullConfig`
- **Archivo**: `integraciones/config/WazuhPullConfig.java`. Crea los beans `DestinoSaliente`, `AsignacionesWazuh`, `VinculacionWazuh`, `CifradoCredenciales`, `CredencialSalienteService` y `WazuhPullService`. El cliente HTTPS solo se construye si `incidesec.integraciones.wazuh.pull-habilitado=true` (por defecto `false`). `fabricaTls` usa un truststore PKCS12 opcional (`…wazuh.truststore`) o el del JDK.
- **Estado**: implementado y probado.

## 5. Responsabilidades (resumen)

| Clase | Hace | No hace |
|---|---|---|
| `FuenteController` | Rutas, permisos, DTO | Lógica |
| `FuenteService` | Reglas, transacción, auditoría | Red |
| `FuenteValidador` | Formato y lista blanca | Persistir |
| `CredencialFuenteService` | Ciclo de vida de claves de entrada | Autenticar peticiones |
| `AutenticadorColector` | Autenticar colector y limitar | Ingerir |
| `CredencialSalienteService` | Guardar/usar secretos cifrados | Llamar a Wazuh |
| `DestinoSaliente` + `ClienteHttpsFijado` + `OperacionesWazuh` | Tres defensas independientes de la conexión saliente | Decidir qué consultar |

## 6. Flujo entre clases

### 6.1 Crear y activar una fuente
```mermaid
sequenceDiagram
    participant U as ADMIN
    participant C as FuenteController
    participant S as FuenteService
    participant V as FuenteValidador
    participant R as FuenteRepositorio
    participant A as AuditoriaService
    U->>C: POST /api/integraciones/fuentes (CrearFuenteRequest)
    C->>S: crear(actor, req)
    S->>V: tipo, clave, modo, configuracion, endpoint, intervalo
    S->>R: insertar(org, ...)
    R-->>S: id (tabla fuentes_integracion)
    S->>A: registrarAtomico FUENTE_CREADA
    S-->>C: FuenteResponse
    U->>C: POST /{id}/activar
    C->>S: activar(actor, id)
    S->>R: bloquear (FOR UPDATE) y fijarActiva
```
Lista exacta: `FuenteController` → `CrearFuenteRequest`/`FuenteResponse` → `FuenteService` (+`FuenteValidador`) → `FuenteRepositorio` → `fuentes_integracion` (+ `eventos_auditoria`).

### 6.2 Emitir una clave de API para el colector
```mermaid
sequenceDiagram
    participant U as ADMIN
    participant C as CredencialFuenteController
    participant S as CredencialFuenteService
    participant P as PoliticaAutenticacionService
    participant K as ClaveApi
    participant R as CredencialFuenteRepositorio
    U->>C: POST /fuentes/{id}/credenciales (passwordActual)
    C->>S: crear(actor, fuenteId, password, dias)
    S->>P: reautenticar
    S->>K: generar() (secreto + huella)
    S->>R: insertar(identificador, huella)
    S-->>C: CredencialCreada (clave completa una sola vez)
```
Lista: `CredencialFuenteController` → `CrearCredencialRequest`/`CredencialCreada` → `CredencialFuenteService` (+`ClaveApi`) → `CredencialFuenteRepositorio` → `credenciales_fuente`.

### 6.3 Autenticación del colector (cada petición)
```mermaid
flowchart TD
    P[POST /api/ingesta/...] --> F[ColectorFilter]
    F -->|Content-Length, tamano| AC[AutenticadorColector.autenticar]
    AC --> CA[ClaveApi.analizar y coincide]
    AC --> RP[CredencialFuenteRepositorio.buscarVigente]
    AC --> LM[LimitadorColector]
    AC --> CTX[ContextoColector en SecurityContext]
    CTX --> IC[IngestaController]
```
`IngestaController` recibe `@AuthenticationPrincipal ContextoColector` (ver doc. 04).

### 6.4 Registrar una credencial saliente y usarla
```mermaid
sequenceDiagram
    participant U as ADMIN
    participant C as FuenteController
    participant S as CredencialSalienteService
    participant E as CifradoCredenciales
    participant R as CredencialSalienteRepositorio
    participant W as WazuhPullService
    U->>C: POST /fuentes/{id}/credenciales-salientes
    C->>S: registrar(actor, id, proposito, usuario, char[], password)
    S->>E: cifrar(org, fuente, proposito, instancia, bytes)
    S->>R: revocarActiva + insertar
    Note over W,S: Más tarde, en un sondeo
    W->>S: buscar(org, fuente, proposito)
    S->>E: descifrar (AAD debe coincidir)
    S-->>W: Credencial en memoria
```
Lista: `FuenteController` → `CredencialSalienteRequest` → `CredencialSalienteService` (+`CifradoCredenciales`) → `CredencialSalienteRepositorio` → `credenciales_salientes_fuente`.

## 7. Flujo de datos

- **Entrada de configuración**: JSON del ADMIN → `FuenteValidador` (lista blanca) → `fuentes_integracion.configuracion_no_secreta` (JSONB, "no secreta" por contrato).
- **Secreto de entrada**: generado en servidor → se muestra una vez → se guarda solo SHA-256.
- **Secreto de salida**: `char[]` en la petición → cifrado AES-GCM → `BYTEA`; se descifra solo en memoria durante un sondeo y se sobrescribe.
- **Auditoría**: eventos en `eventos_auditoria` con códigos cerrados, nunca con secretos ni con el dato recibido.

## 8. Dependencias

Internas: `seguridad.servicio.AuditoriaService`, `seguridad.servicio.PoliticaAutenticacionService` (reautenticación), `seguridad.web.ApiException`, `seguridad.config.SecurityConfig.escribir`, `seguridad.seguridad.UsuarioAutenticado`, `agentes.repositorio.AgenteRepositorio` (usado por `WazuhPullService`). Externas: Spring Web/Security/JDBC, JCA (`AES/GCM/NoPadding`), JNDI DNS, Jackson (`tools.jackson`).

## 9. Validaciones (resumen)

| Capa | Qué valida |
|---|---|
| DTO (Bean Validation) | Tamaños, `@NotBlank`, rangos (`expiraEnDias`, `solapamientoHoras`) |
| `FuenteValidador` | Tipo, modo, clave, endpoint, intervalo, configuración por lista blanca |
| `CredencialSalienteService` | Propósito, usuario, secreto (1..1024, sin control) |
| `ClaveApi` | Formato de clave (regex, 128 caracteres) |
| `ColectorFilter` | `Content-Length`, 2 MiB, método |
| `DestinoSaliente` | Esquema, puerto, direcciones públicas |
| `OperacionesWazuh` | Método+ruta permitidos |

## 10. Seguridad

- Permisos: `FUENTES_LEER`, `FUENTES_GESTIONAR` (por recurso, en `@PreAuthorize`).
- Aislamiento por organización: la organización viene de la sesión o de la credencial; fuente ajena = 404; `FuenteRepositorio` filtra por `organizacion_id` y `deleted_at IS NULL`.
- Reautenticación con contraseña para crear/rotar/revocar credenciales y registrar secretos salientes.
- Secretos: sin valores en logs, respuestas ni configuración; `toString()` ofuscados (`Credencial[***]`, `Generada`, `Cifrado[version]`).
- Defensa en profundidad de salida: `DestinoSaliente` → IP fijada en `ClienteHttpsFijado` → `OperacionesWazuh`.

## 11. Persistencia

| Tabla | Origen | Uso |
|---|---|---|
| `fuentes_integracion` | V1 | Fuentes por organización; índice único `ux_fuentes_clave_vigente` |
| `credenciales_fuente` | V4 (`backend/sql/propuestas/V4__credenciales_fuente.sql`) | Huella de claves de entrada |
| `credenciales_salientes_fuente` | V7 (`…/V7__credenciales_salientes_fuente_PROPUESTA.sql`) | Secretos cifrados de salida |
| `eventos_auditoria` | V1 | Auditoría (también historial de sondeos) |

Esquema Académico 1.0 (47 tablas), aplicado en `Incidesec_test`; `incidesec_dev` sigue con 34 (ver [05_BASE_DE_DATOS.md](../05_BASE_DE_DATOS.md)).

## 12. Pruebas

Unitarias (`*Test`, sin PostgreSQL): `ClaveApiTest`, `ClavesSecretasTest`, `FuenteValidadorTest`, `FuenteServiceTest`, `DestinoSalienteTest`, `CifradoCredencialesTest`, `ClienteHttpsFijadoTest`, `VerificacionGatewayServiceTest`, `ConsolidacionIntegracionesTest`.
Integración (`*IT`, contra `Incidesec_test`): `FuentesIT`, `ColectorIngestaIT`, `CredencialesSalientesIT`, `VerificacionWazuhIT`, `VerificacionGatewayIT`, `MultiempresaWazuhIT`, `PrecongelacionBdTemporalIT`, `WazuhPullIT`.
Este documento **no re-ejecutó** pruebas; la existencia de pruebas no equivale a resultado. Los resultados reales están en `docs/pruebas/` y `docs/estado/ESTADO_ACTUAL.md`.

## 13. Estado real

| Elemento | Implementado | Probado | Validado en entorno real |
|---|---|---|---|
| Fuentes CRUD/activación | Sí | Sí (IT) | Laboratorio |
| Claves de API del colector | Sí | Sí | Laboratorio |
| Credenciales salientes cifradas | Sí | Sí (BD temporal y `Incidesec_test`) | Laboratorio |
| Verificación Wazuh | Sí | Sí (simulador) | Ver doc. 06 |
| Verificación gateway | Sí | Sí | Ver doc. 07 |
| Re-cifrado automático por rotación | Método sí, disparador no | Solo en IT | No |

## 14. Limitaciones

- Limitador y bloqueo de sondeo en memoria de una sola instancia.
- Heurística de secretos solo por nombre de campo.
- V4/V7 no están en `db/migration` (Flyway apagado).
- `recifrarPendientes` sin disparador operativo.
- Clave maestra única; la rotación exige conservar la anterior en `claves-anteriores`.

## 15. Próximos pasos

Disparador/endpoint de re-cifrado; latido del colector para el estado del gateway; cupos compartidos (Redis o BD) si se usan réplicas; adoptar Flyway con respaldo verificable.
