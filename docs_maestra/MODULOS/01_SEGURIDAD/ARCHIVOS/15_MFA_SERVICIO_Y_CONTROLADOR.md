# Lote 5 (grupo C, parte 3): MFA — `MfaService` y `MfaController`

**Alcance:** los 2 archivos restantes de MFA; con `13_` y `14_` suman 18 (los 17 de `mfa/` y `web/MfaController`).

Plantilla A–J. Código leído completo el 2026-11-20 (HEAD `2fd509b`). **No se ejecutó ninguna prueba.**

| Archivo (bajo `.../seguridad/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `mfa/MfaService.java` | 559 | `@Service`, 4 constantes, 19 campos, constructor y 27 métodos |
| `web/MfaController.java` | 111 | Clase, records anidados `VerificarRequest` (con `toString`) y `ReenviarRequest`, 2 campos, constructor y 9 *endpoints* |

Dependencias citadas y ya documentadas:
- `LimitadorLogin` (`reservar`, `liberar` y `reiniciar`): `05_EMISION_ROTACION_Y_LIMITADOR.md`;
- `EmisorSesion.emitir` y `RotadorSesion.rotar`: el mismo documento;
- `PoliticaAutenticacionService` (`efectiva` y `reautenticar`): `08_POLITICA_AUTENTICACION.md`;
- `SesionCookies.responder`: `01_SECURITYCONFIG_FILTRO_Y_CSRF.md`;
- `AuthService.login` (llama a `iniciarLogin`): `04_AUTHCONTROLLER_Y_AUTHSERVICE.md`.

---

# 0. Mapa de `MfaService`

## 0.1 Constantes y campos

| Constante | Valor | Uso |
|---|---|---|
| `MAX_DESAFIOS_POR_VENTANA` | 5 | Desafíos de login por usuario y ventana (`mfaini:`) |
| `MAX_VERIFICACIONES_POR_USUARIO` | 10 | Verificaciones por usuario (`mfa:u:`, `mfaconfu:` y `mfaop:`) |
| `MAX_INSCRIPCIONES_POR_VENTANA` | 10 | Inscripciones por usuario (`mfains:`) |
| `MAX_AUDITORIA_FALLOS_POR_ORG` | 100 | Eventos `MFA_FALLIDO` por organización y ventana (`audmfa:`) |

Campos inyectados: `desafios`, `factores`, `mailer`, `cripto`, `disp`, `emisor`, `rotador`, `organizaciones`, `usuarios`, `auditoria`, `limitador` y `politicas`.

Campos derivados de `incidesec.mfa.*` (`SeguridadProperties.Mfa`):

| Campo | Propiedad | Valor por defecto |
|---|---|---|
| `vigencia` | `ttl-minutos` | 10 min |
| `maxIntentos` | `max-intentos` | 5 |
| `maxVerificacionesIp` | `max-verificaciones-ip` | 100 |
| `maxReenvios` | `max-reenvios` | 3 |
| `intervaloReenvio` | `intervalo-reenvio-segundos` | 30 s |

`tx` es un `TransactionTemplate` con la propagación por defecto (`REQUIRED`).

**Claves del limitador** (todas en el mapa compartido de `LimitadorLogin`; H-22):

| Prefijo | Alcance | Tope |
|---|---|---|
| `mfa:<ip>` | Verificaciones y reenvíos por IP | `maxVerificacionesIp` |
| `mfa:u:<usuario>` | Verificaciones de login por usuario | 10 |
| `mfaini:<usuario>` | Desafíos creados por usuario | 5 |
| `mfaconf:<factor>` | Confirmaciones de un TOTP pendiente | `maxIntentos` |
| `mfaconfu:<usuario>` | Confirmaciones por usuario | 10 |
| `mfaop:<usuario>` | Segundo factor en operaciones sensibles | 10 |
| `mfains:<usuario>` | Inscripciones | 10 |
| `audmfa:<org>` y `audmfares:<org>` | Eventos de fallo auditados | 100, más 1 resumen |

**Transacciones.** La clase **no** usa `@Transactional`. Cada llamada a un repositorio JDBC se confirma sola, salvo los bloques `tx.executeWithoutResult`, que agrupan lo que debe ser atómico:
- activar y fijar los códigos;
- revocar el factor, sus códigos y sus desafíos;
- crear el pendiente y su desafío.

La auditoría usa `registrar` (transacción propia).

**Regla de respuesta** (Javadoc 41–48):
- todo fallo de verificación de **login** da el mismo `401 MFA_INVALIDO`;
- en las operaciones **con sesión**, un código incorrecto da `400 MFA_CODIGO_INCORRECTO` o `403 SEGUNDO_FACTOR_INVALIDO`, nunca 401, para que el cliente no cierre la sesión;
- nunca se registran códigos, secretos, la URI `otpauth` ni hashes.

## 0.2 Flujo de login con segundo factor

```mermaid
sequenceDiagram
  participant F as Frontend
  participant AC as AuthController
  participant AS as AuthService
  participant M as MfaService
  participant DR as JdbcDesafioRepositorio
  participant ML as SmtpMfaMailer
  participant MC as MfaController
  participant E as EmisorSesion
  F->>AC: POST /api/auth/login
  AC->>AS: login(req, ip)
  AS->>M: iniciarLogin(org, usuario)
  M->>DR: invalidarPendientes y crear(desafio)
  M->>ML: enviar(correo, codigo) solo si es CORREO
  M-->>AS: LoginResponse.requiereMfa(desafioId, metodo)
  AS-->>F: 200 mfaRequerido, sin cookie
  F->>MC: POST /api/auth/mfa/verificar (desafioId, codigo)
  MC->>M: verificar(desafioId, codigo, ip)
  M->>DR: registrarIntento y consumir
  M->>E: emitir(org, usuario)
  E-->>MC: ResultadoLogin con token
  MC-->>F: 200 y Set-Cookie de sesion
```

---

# 1. Métodos de `MfaService`

## 1.1 Constructor (líneas 78–100)

- **A.** `public MfaService(DesafioRepositorio, FactorMfaRepositorio, MfaMailer, MfaCripto, MfaDisponibilidad, EmisorSesion, OrganizacionRepository, UsuarioRepository, AuditoriaService, LimitadorLogin, PoliticaAutenticacionService, SeguridadProperties, PlatformTransactionManager, RotadorSesion)`: 14 parámetros.
- **D.** Asigna los 12 colaboradores, crea `tx = new TransactionTemplate(tm)` y lee las 5 propiedades.
- **H.** 14 dependencias es mucho para una clase; refleja que `MfaService` concentra el login, la inscripción y la gestión. Dividirla sería una refactorización (no aplicada).

## 1.2 `private boolean usable(String tipo, PoliticaAutenticacion p)` (líneas 104–106)

- **B.** ¿Puede **usarse ahora** un factor de ese tipo?
- **D.** TOTP: `disp.totp() && p.isTotpPermitido()`. Cualquier otro tipo (CORREO): `disp.correo() && p.isCorreoOtpPermitido()`.
- **Matiz.** Usa `correo()`, **no** `correoInscribible()`: un factor de correo existente sigue siendo usable (y se exige) aunque el SMTP haya fallado al arrancar (`14_MFA_DISPONIBILIDAD_Y_CORREO.md` §1.3).

## 1.3 `private Optional<FactorMfa> factorUsable(UUID org, UUID usuario, PoliticaAutenticacion p)` (líneas 109–112)

- **D.** `vigentes` → filtra los `ACTIVO` y los `usable` → devuelve el primer TOTP si lo hay; si no, el primero de los restantes. Un `PENDIENTE` nunca cuenta.
- **H.** Se prefiere TOTP porque no depende del SMTP.

## 1.4 `private static ApiException noDisponible()` (114–116) y `private void exigirMetodo(UUID org, String tipo)` (119–126)

- `noDisponible`: `409 MFA_NO_DISPONIBLE` («El segundo factor no está disponible en este despliegue.»).
- `exigirMetodo`, para inscribir y confirmar:
  1. disponibilidad del despliegue: `disp.totp()` o `disp.correoInscribible()`; si no, `noDisponible()`;
  2. política de la organización: si no permite el método, `409 METODO_MFA_NO_PERMITIDO`.
- **I.** `MfaDisponibilidadIT.lasOperacionesMfaRespondenConflictoMfaNoDisponible` y `MfaFuncionalIT.laPoliticaDecideQueMetodosSePermiten`.

## 1.5 `public boolean inscripcionRequerida(Usuario u)` (líneas 132–140)

- **A.** Público. Llamadores: `SesionAutenticador` (línea 72, en **cada petición**) y `AuthService` (línea 151, estado de `/me`).
- **B.** ¿Debe la sesión quedar **restringida** a inscribir un factor?
- **D.**
  1. Sin ningún método en el despliegue: `false`.
  2. Política sin `mfaObligatorio`: `false`.
  3. `correoInscribible = disp.correoInscribible() && p.isCorreoOtpPermitido()`.
  4. Si ni TOTP es usable ni el correo es inscribible: `false`. Nadie podría cumplir la exigencia y la cuenta quedaría bloqueada sin salida (auditoría A2).
  5. Devuelve `factorUsable(...).isEmpty()`: requerida si no hay ningún factor usable.
- **F.** Si devuelve `true`, `SesionAutenticador` concede **solo** la autoridad `MFA_INSCRIPCION_PENDIENTE`, sin `PERM_*`. Toda la API protegida responde 403, salvo `/me`, `/logout`, `/password`, `/api/auth/mfa/totp/**`, `/api/auth/mfa/correo/**` y `/api/auth/mfa/factores` (`SecurityConfig.java:72–77`).
- **Coste.** Se ejecuta en cada petición autenticada: lee la política (`efectiva`) y los factores vigentes. Son dos consultas por petición cuando hay MFA en el despliegue.
- **I.** `MfaFuncionalIT.mfaObligatorioSinFactorEmiteSesionRestringidaQueSoloPermiteInscribir`.

## 1.6 `public Optional<LoginResponse> iniciarLogin(Organizacion org, Usuario u)` (líneas 145–176)

- **A.** Público. Llamador único: `AuthService.login` (línea 117), con las credenciales **ya verificadas**:
  `mfa.iniciarLogin(org, usuario).map(ResultadoLogin::sinSesion).orElseGet(() -> emisor.emitir(org, usuario))`.
- **B.** Decide si el login necesita un segundo factor y, si es así, crea el desafío **sin emitir sesión**.
- **D.**
  1. `p = politicas.efectiva(org)`; `factor = disp.alguno() ? factorUsable(...) : vacío`.
  2. **Sin factor usable:**
     - si el usuario tiene algún factor `ACTIVO` (de un método hoy no permitido o no disponible), registra `MFA_FACTOR_NO_DISPONIBLE` y responde **503** `MFA_FACTOR_NO_DISPONIBLE`. Es el «fallo cerrado» (auditoría C1): no entra solo con la contraseña;
     - si no tiene ninguno, `Optional.empty()`, y `AuthService` emite la sesión normal.
  3. `limitador.reservar("mfaini:" + usuario, 5) > 0`: 429. Quien conozca la contraseña no puede usar el login para inundar de correos al titular.
  4. `invalidarPendientes(MFA_LOGIN)`: un desafío nuevo anula los anteriores.
  5. `id` aleatorio. Con CORREO: un `codigo` de 6 dígitos y `hash = hashCodigoCorreo(id, codigo)`. Con TOTP: `hash = relleno()`.
  6. `desafios.crear(Desafio(id, org, u, f.id(), MFA_LOGIN, hash, ahora, ahora + vigencia, 0, maxIntentos, 0, maxReenvios, null, null))`.
  7. Con CORREO, `enviarOInvalidar` (§1.22); si falla, 503 y el desafío queda invalidado.
  8. `registrar("MFA_DESAFIO_CREADO", "desafio", id, f.tipo())`.
  9. `Optional.of(LoginResponse.requiereMfa(id, tipo, correo && mailer.capturaLocal()))`.
- **F.** Una fila en `desafios_verificacion`, quizá un correo y un evento. **Ninguna** *cookie*: `ResultadoLogin.sinSesion`.
- **G.**

| Situación | Respuesta del login |
|---|---|
| Sin MFA | 200 con la sesión |
| TOTP activo | 200 `{mfaRequerido: true, desafioId, metodo: "TOTP"}` sin *cookie* |
| CORREO activo y SMTP correcto | 200 con `metodo: "CORREO"`; el correo se envía |
| CORREO activo y SMTP caído | 503 `MFA_ENVIO_FALLIDO` |
| TOTP activo, pero el despliegue apagó TOTP | 503 `MFA_FACTOR_NO_DISPONIBLE` |

- **I.** `MfaFuncionalIT.loginConTotpNoEmiteSesionAntesYSiDespuesYElMismoCodigoNoSeReutiliza`; `MfaDisponibilidadIT.conUnFactorActivoYElMetodoApagado_elLoginFallaCerrado_noEntraSoloConContrasena`; `MfaSmtpCaidoIT`.

## 1.7 `public ResultadoLogin verificar(UUID desafioId, String codigo, String ip)` (líneas 178–239)

- **A.** Público. Llamador: `MfaController.verificar` (`POST /api/auth/mfa/verificar`, **pública**).
- **B.** Completa el login: es el **único** punto, además del login sin MFA, que emite una sesión completa.
- **C.**
  - `desafioId`: UUID, validado por `@NotNull`;
  - `codigo`: `\d{6}` o `[A-Za-z2-7]{5}-?[A-Za-z2-7]{5}` (validado en el DTO);
  - `ip`: `HttpServletRequest.getRemoteAddr()` (detrás de un *proxy*, ver H-09).
- **D.**

| Líneas | Paso | Fallo |
|---|---|---|
| 179 | Algún método disponible | 409 `MFA_NO_DISPONIBLE` |
| 180–182 | Límite por IP (`mfa:<ip>`) | 429 `DEMASIADOS_INTENTOS`, `Retry-After: 60` |
| 184 | `buscar(desafioId)` | — |
| 186 | **Siempre** calcula `hashCodigoCorreo(desafioId, codigo)`, para no distinguir por tiempo «no existe» de «código incorrecto» | — |
| 187–189 | Desafío inexistente o con otra finalidad | 401 `MFA_INVALIDO`, **sin** auditoría (no hay organización a la que atribuirla) |
| 190–192 | Límite por usuario (`mfa:u:`) | 429 |
| 193–196 | `registrarIntento`: `−1` si está consumido, invalidado, vencido o agotado | 401, auditado como `DESAFIO_NO_ACTIVO` |
| 197–203 | Factor del desafío: debe existir, estar `ACTIVO` y ser `usable` hoy | Invalida el desafío y 401 `FACTOR_NO_DISPONIBLE` |
| 204–209 | Organización vigente y usuario vigente | 401 `CUENTA_NO_DISPONIBLE` |
| 211–214 | Contraseña cambiada **después** de crear el desafío: lo invalida (variante MFA de la carrera entre el login y el cambio de contraseña) | 401 `PASSWORD_CAMBIADA` |
| 216–222 | Comprobación del código: CORREO con 6 dígitos y la comparación en tiempo constante de `calculado` con `codigoHash`; TOTP con `comprobarTotpORecuperacion` | — |
| 223–228 | Código incorrecto; si `intento >= maxIntentos`, invalida | 401 `CODIGO_INCORRECTO` |
| 229–231 | `consumir`: un solo ganador entre peticiones concurrentes | 401 `CODIGO_YA_USADO` |
| 232–233 | `liberar("mfa:" + ip)` y `reiniciar("mfa:u:" + usuario)` | — |
| 234–237 | Auditoría `MFA_VERIFICADO` (`TOTP`/`CORREO`/`RECUPERACION`) y, si se usó un código de recuperación, `MFA_RECUPERACION_USADA` | — |
| 238 | `emisor.emitir(org, u)`: la sesión completa (con la protección D101 de `EmisorSesion`) | — |

- **F.** Todos los fallos producen **el mismo** `401 MFA_INVALIDO` («Código inválido o vencido.»). El motivo real solo queda en la auditoría acotada (`falloDesafio`, §1.24).
- **H.**
  - El 401 único evita enumerar desafíos o saber por qué falló.
  - El orden «contar el intento → comprobar» hace que un código correcto también consuma un intento, de modo que no se pueden hacer más pruebas que `max_intentos`.
- **G.** Cinco códigos erróneos (`max_intentos = 5`): los cinco dan 401 y el quinto invalida el desafío. El sexto, aunque sea correcto, da 401 (`DESAFIO_NO_ACTIVO`).
- **I.**
  - `MfaFuncionalIT`: `intentosLimitadosPorDesafio`, `desafioVencidoSeRechazaAunConCodigoCorrecto`, `contrasenaCambiadaTrasCrearElDesafioLoInvalida`, `dosPeticionesConcurrentesConElMismoCodigoSoloUnaGana`;
  - `MailpitRealIT.elDesafioDeUnaOrganizacionNoSirveAOtraYElCodigoNoQuedaEnAuditoria`.

## 1.8 `private String comprobarTotpORecuperacion(FactorMfa f, String codigo, Instant ahora)` (líneas 245–259)

- **D.**
  1. Código **numérico** de 6 dígitos (TOTP):
     - `descifrar` el secreto; si es ilegible, `log.error("MFA: secreto TOTP ilegible factor=...")` y `null`;
     - `ultimo = paso(ultimoUsoAt)` o `−1`;
     - `paso = Totp.verificar(...)`;
     - si `paso >= 0` **y** `registrarUsoTotp(...)` (atómico), `"TOTP"`; si no, `null`.
  2. **Otro formato:** `consumirCodigo(hashRecuperacion(codigo))` da `"RECUPERACION"` o `null`.
- **H.** Un código de recuperación nunca es de 6 dígitos (son 10 símbolos Base32), así que el formato decide la rama sin ambigüedad. Los códigos de recuperación **solo** se aceptan con un factor TOTP: con un factor CORREO, `verificar` no llama a este método.
- **E.** `verificar` y `exigirSegundoFactor`.
- **I.** `MfaFuncionalIT.codigoDeRecuperacionEsDeUnSoloUsoYSeAceptaEnMinusculasSinGuion`.

## 1.9 `public void reenviar(UUID desafioId, String ip)` (líneas 262–284)

- **A.** `POST /api/auth/mfa/reenviar` (pública), respuesta 202.
- **B.** Un código de correo nuevo para el **mismo** desafío.
- **D.**
  1. Sin correo en el despliegue: 409. Límite por IP: 429.
  2. Busca el desafío y el usuario vigente.
  3. `factorCorreo`: el desafío debe ser `MFA_LOGIN`, con un factor `ACTIVO`, de tipo `CORREO` y usable.
  4. Genera un `codigo` nuevo **siempre**, también cuando el desafío no existe (coste uniforme).
  5. `ok = u != null && factorCorreo && reemplazarCodigo(...)`, con la condición atómica de intervalo y número de reenvíos (`13_...` §6.10).
  6. `!ok`: `429 REENVIO_NO_PERMITIDO` con `Retry-After = intervalo + 1`. Es la **misma** respuesta exista o no el desafío (anti-enumeración, Javadoc 261).
  7. `enviarOInvalidar` y `registrar("MFA_REENVIADO")`.
- **F.** El hash anterior queda sustituido: el código viejo deja de valer. Los intentos **no** se reinician.
- **I.** `MailpitRealIT.codigoVencidoSeRechazaYElReenvioControladoEmiteOtroCorreo`.

## 1.10 `public InscripcionTotpResponse inscribirTotp(UsuarioAutenticado actor, String passwordActual)` (líneas 288–301)

- **A.** `POST /api/auth/mfa/totp/inscribir` con `ReautenticacionRequest`.
- **D.**
  1. `exigirMetodo(TOTP)`.
  2. `reautenticar(actor, passwordActual, "MFA_INSCRIPCION")`: la contraseña actual con su límite propio.
  3. `limitarInscripciones` y `usuario(actor)` (vigente).
  4. `factorId` y `secreto` (20 bytes) nuevos y `cifrado = cripto.cifrar(secreto, factorId, usuarioId)`.
  5. `crearPendiente(org, u, TOTP, factorId, cifrado, null, ahora)`: revoca el pendiente anterior y rechaza con 409 `FACTOR_YA_ACTIVO` si ya hay un TOTP activo.
  6. `registrar("MFA_FACTOR_INSCRITO", "factor_mfa", factorId, "TOTP")`.
  7. Devuelve `InscripcionTotpResponse(factorId, Base32(secreto), uri)`.
- **F.** El secreto en claro **solo** sale en esta respuesta; en la base queda cifrado. El factor está `PENDIENTE` hasta confirmarlo.
- **I.** `MfaFuncionalIT.inscripcionYConfirmacionTotpCompletaConSecretoCifradoYCodigosDeRecuperacion` e `inscribirDeNuevoReemplazaElPendienteYConUnFactorActivoNoSePermite`.

## 1.11 `public CodigosRecuperacionResponse confirmarTotp(UsuarioAutenticado actor, UUID factorId, String codigo)` (líneas 303–341)

- **A.** `POST /api/auth/mfa/totp/confirmar` con `ConfirmarTotpRequest` (`codigo` de 6 dígitos).
- **D.**
  1. `exigirMetodo(TOTP)` y los límites `mfaconf:<factor>` (`maxIntentos`) y `mfaconfu:<usuario>` (10).
  2. `buscar(org, actor, factorId)` filtrado a `TOTP` y `PENDIENTE`; si no, 404 `Factor`.
  3. `descifrar`; si es ilegible, `log.error` y `409 MFA_FACTOR_ILEGIBLE` («Vuelva a iniciar la inscripción.»), sin un 500.
  4. `paso = verificar(secreto, codigo, ahora, −1)`; `paso < 0` produce `auditarFalloAcotado(..., "CONFIRMACION_TOTP")` y `400 MFA_CODIGO_INCORRECTO`.
  5. Genera los 10 códigos de recuperación.
  6. En **una transacción**: `activar` (si otra petición ya lo activó, 404 y *rollback*), `registrarUsoTotp(inicioDelPaso(paso))` (el código que activa tampoco sirve después para iniciar sesión) y `reemplazarCodigos(hashes)`.
  7. `reiniciar("mfaconf:" + factorId)`, `registrar("MFA_FACTOR_CONFIRMADO")` y `rotador.rotar(actor)`.
  8. Devuelve los códigos en claro, **una sola vez**.
- **H.** La **rotación** de la sesión tras un cambio de seguridad invalida un token anterior que pudiera haberse filtrado (`RotadorSesion`, lote 3).
- **I.** `MfaFuncionalIT.confirmarConUnSecretoPendienteIlegibleDaUnErrorControladoSinDetalles`.

## 1.12 `public InscripcionCorreoResponse inscribirCorreo(UsuarioAutenticado actor, String passwordActual)` (líneas 345–373)

- **D.**
  1. `exigirMetodo(CORREO)` (con `correoInscribible`), `reautenticar`, `limitarInscripciones` y `usuario`.
  2. `factorId`, `desafioId` y `codigo`.
  3. `crearPendiente` con el bloque `extra`: `invalidarPendientes(MFA_ALTA)` y `crear(Desafio(..., MFA_ALTA, hash, ...))`. El factor y el desafío se crean en **una** transacción.
  4. `mailer.enviar(correo del usuario, codigo, vigencia)`. Si falla: en una transacción, invalida el desafío **y revoca el factor pendiente**; audita `MFA_ENVIO_FALLIDO` con el código SMTP; `log.error`; y `503 MFA_ENVIO_FALLIDO`.
  5. `registrar("MFA_FACTOR_INSCRITO", ..., "CORREO")`.
  6. Devuelve `InscripcionCorreoResponse(factorId, desafioId, mailer.capturaLocal())`.
- **H.** Revocar el pendiente cuando el envío falla evita dejar un factor que nunca podrá confirmarse.
- **I.** `MfaSmtpCaidoIT.siElSmtpNoResponde_respondeControladoRevocaElFactorYAudita` y `MfaFuncionalIT.otpPorCorreoSeInscribeLlegaAlBuzonYSirveParaElLogin`.

## 1.13 `public FactorMfaResponse confirmarCorreo(UsuarioAutenticado actor, UUID desafioId, String codigo)` (líneas 375–405)

- **D.**
  1. `exigirMetodo(CORREO)` y el límite `mfaconfu:`.
  2. `calculado = hashCodigoCorreo(desafioId, codigo)`.
  3. El desafío debe ser `MFA_ALTA`, de **esta** organización y **este** usuario, con `factorId`; si no, 404 `Desafio`.
  4. `registrarIntento`; con `−1`, `400 MFA_CODIGO_INCORRECTO`.
  5. Comparación en tiempo constante. Si falla: invalida al llegar a `maxIntentos`, audita de forma acotada y responde 400.
  6. Transacción: `consumir` **y** `activar`; si cualquiera falla, 400 y *rollback*.
  7. `reiniciar("mfaconfu:")`, `registrar("MFA_FACTOR_CONFIRMADO")` y `rotar`.
  8. Devuelve el factor (`FactorMfaResponse`).
- **Diferencia con TOTP:** no genera códigos de recuperación, porque solo se emiten con TOTP.

## 1.14 `public MfaEstadoResponse estado(UsuarioAutenticado actor)` (líneas 409–418)

- **A.** `GET /api/auth/mfa/factores`.
- **D.**
  - `codigos`: el número de códigos disponibles **solo** si hay un TOTP activo (si no, 0);
  - respuesta con `mfaObligatorio`;
  - `disponibles` del despliegue: `totp()` y `correoInscribible()`;
  - `permitidos` por la política;
  - los factores vigentes y `codigos`.
- **F.** Sin secretos ni hashes. Accesible también con la sesión restringida.

## 1.15 `public CodigosRecuperacionResponse regenerarCodigos(UsuarioAutenticado actor, String passwordActual, String codigo)` (líneas 421–435)

- **A.** `POST /api/auth/mfa/codigos-recuperacion/regenerar` con `OperacionMfaRequest`.
- **D.** Sin TOTP: 409. `reautenticar(..., "MFA_REGENERAR_CODIGOS")`. TOTP activo, o 404. `exigirSegundoFactor` (un TOTP **o** un código de recuperación vigente). En una transacción, `reemplazarCodigos`. `registrar("MFA_RECUPERACION_REGENERADA")`, `rotar` y los códigos nuevos.
- **H.** Exigir **dos** factores impide que quien robe una sesión abierta genere códigos para sí.
- **I.** `MfaFuncionalIT.regenerarCodigosYRevocarExigenReautenticacionYSegundoFactor` y `dosRegeneracionesSimultaneasDeCodigosDejanExactamenteUnJuegoVigente`.

## 1.16 `public void revocar(UsuarioAutenticado actor, UUID factorId, String passwordActual, String codigo)` (líneas 443–470)

- **A.** `POST /api/auth/mfa/factores/{id}/revocar` con `RevocarFactorRequest`; 204.
- **D.**
  1. `reautenticar(..., "MFA_REVOCAR")`.
  2. El factor propio no revocado, o 404.
  3. Si está `ACTIVO`:
     - si el usuario tiene un TOTP activo, se exige `disp.totp()` (si no, 409) y `exigirSegundoFactor` con el `codigo` (que puede ser `null`, y entonces da 403);
     - con `mfaObligatorio` y sin **otro** factor usable: `409 ULTIMO_FACTOR_OBLIGATORIO`.
  4. Un `PENDIENTE` se descarta sin segundo factor.
  5. Transacción: `revocar`; si era TOTP, `revocarCodigos`; y `invalidarTodos` los desafíos.
  6. `registrar("MFA_FACTOR_REVOCADO", ..., tipo)` y `rotar`.
- **Limitación documentada (Javadoc 440–441):** si el único factor activo es CORREO, solo se exige la contraseña, porque no hay un código que verificar sin enviar uno nuevo. El restablecimiento por un administrador cubre la recuperación.
- **I.** `MfaFuncionalIT.regenerarCodigosYRevocarExigenReautenticacionYSegundoFactor` y `unUsuarioSoloVeYOperaSusFactoresYOtraOrganizacionDa404`.

## 1.17 `private void exigirSegundoFactor(UsuarioAutenticado actor, FactorMfa totp, String codigo)` (líneas 473–486)

- **D.**
  1. Límite `mfaop:` (10): 429.
  2. `metodo = codigo == null ? null : comprobarTotpORecuperacion(...)`.
  3. `null`: `auditarFalloAcotado(..., "SEGUNDO_FACTOR_OPERACION")` y **`403 SEGUNDO_FACTOR_INVALIDO`**. Javadoc: nunca 401, que cerraría la sesión.
  4. Éxito: `reiniciar("mfaop:")`; si se usó un código de recuperación, `registrar("MFA_RECUPERACION_USADA")`.
- **F.** Consume un paso TOTP o un código de recuperación: el mismo código no vale para la siguiente operación.

## 1.18 `private Usuario usuario(UsuarioAutenticado actor)` (líneas 490–493)

El usuario vigente del actor, o 404 `Usuario`.

## 1.19 `private void limitarInscripciones(UsuarioAutenticado actor)` (líneas 495–499)

`reservar("mfains:" + usuario, 10) > 0` produce 429.

## 1.20 `private void crearPendiente(UUID org, UUID usuario, String tipo, UUID factorId, byte[] cifrado, Runnable extra, Instant ahora)` (líneas 502–515)

- **D.** En una transacción:
  1. `revocarPendientes(tipo)`;
  2. si queda un vigente de ese tipo (es decir, `ACTIVO`), `409 FACTOR_YA_ACTIVO`;
  3. `crearPendiente`;
  4. `extra.run()` si existe.

  Fuera de ella, un `DuplicateKeyException` (dos inscripciones simultáneas que chocan en `ux_factores_mfa_usuario_tipo_vigente`) se convierte en el mismo 409.
- **H.** El índice único es la garantía; la comprobación previa da el mensaje.
- **I.** `MfaFuncionalIT.elIndiceUnicoParcialImpideDosFactoresVigentesDelMismoTipoPeroPermiteUnoPorTipo`.

## 1.21 `private static FactorMfaResponse respuesta(FactorMfa f)` (líneas 517–519)

`FactorMfaResponse(id, tipo, estado, creadoAt, confirmadoAt, ultimoUsoAt)`. **Nunca** incluye `secretoCifrado` ni `claveVersion`.

## 1.22 `private void enviarOInvalidar(UUID id, UUID orgId, Usuario u, String codigo, Instant ahora)` (líneas 521–531)

`mailer.enviar`. Ante `MfaEnvioException`: `invalidar(id)`, `registrar("MFA_ENVIO_FALLIDO", ..., e.codigo())`, `log.error` sin datos personales y `503 MFA_ENVIO_FALLIDO`. Lo usan `iniciarLogin` y `reenviar`.

## 1.23 `private void auditarFalloAcotado(UUID orgId, UUID usuarioId, String entidad, UUID entidadId, String motivo)` (líneas 534–540)

- **B.** Javadoc: la tabla es solo de inserción; sin límite, un ataque llenaría la auditoría.
- **D.**
  - Si `audmfa:<org>` está dentro de 100, registra `MFA_FALLIDO` con el motivo.
  - Si no, solo **una vez** por ventana (`audmfares:<org>` con tope 1), `MFA_FALLIDO_LIMITADO` con `actorId = null` y el motivo `LIMITE_AUDITORIA_ALCANZADO`.
  - Después, nada.
- **Límite.** Pasado el tope se pierde el detalle de los fallos siguientes en esa ventana (compromiso consciente).

## 1.24 `private ApiException falloDesafio(Desafio d, String motivo)` (líneas 542–545)

`auditarFalloAcotado(d.organizacionId(), d.usuarioId(), "desafio", d.id(), motivo)` y devuelve `invalido()`.

## 1.25 Fábricas de errores (líneas 547–558)

| Método | Respuesta |
|---|---|
| `demasiados()` | `429 DEMASIADOS_INTENTOS`, `Retry-After: 60` |
| `invalido()` | `401 MFA_INVALIDO` «Código inválido o vencido.» |
| `codigoIncorrecto()` | `400 MFA_CODIGO_INCORRECTO` (Javadoc: en operaciones con sesión, un 401 cerraría la sesión) |

**Matiz de `demasiados()`:** `Retry-After` es siempre 60 s, aunque el limitador sepa cuánto falta. `PoliticaAutenticacionService.reautenticar` sí usa la espera real.

---

# 2. `MfaController.java`

## 2.0 La clase y sus records

`@RestController @RequestMapping("/api/auth/mfa")`. Javadoc: siempre cargado; `/verificar` y `/reenviar` son públicos (se autentican con el desafío y el código); el resto exige sesión; **sin lógica**.

**Sin `@PreAuthorize`.** La autorización la hacen las reglas de ruta de `SecurityConfig`:

| Ruta | Regla (`SecurityConfig.java`) |
|---|---|
| `POST /verificar` y `POST /reenviar` | `permitAll()` (línea 62) |
| `/totp/**`, `/correo/**` y `/factores` (exacto) | `decision(auth, CAMBIO_PASSWORD_PENDIENTE)` (líneas 74–75): admite la sesión restringida `MFA_INSCRIPCION_PENDIENTE`, pero **no** la de contraseña pendiente |
| `/codigos-recuperacion/regenerar` y `/factores/{id}/revocar` | `anyRequest()` (líneas 76–77): sesión **normal**, rechaza tanto `CAMBIO_PASSWORD_PENDIENTE` como `MFA_INSCRIPCION_PENDIENTE`. El comentario de las líneas 72–73 lo dice expresamente; `/factores` es una coincidencia exacta y no cubre `/factores/{id}/revocar` |

**Records anidados:**

| Record | Componentes y validación | `toString` |
|---|---|---|
| `VerificarRequest` (línea 45) | `@NotNull UUID desafioId`; `@NotNull @Pattern(regexp = "\\d{6}\|[A-Za-z2-7]{5}-?[A-Za-z2-7]{5}") String codigo` | **Propio** (46–49): `VerificarRequest[desafioId=..., codigo=***]` |
| `ReenviarRequest` (línea 52) | `@NotNull UUID desafioId` | Implícito (no hay secretos) |

El patrón de `VerificarRequest` repite `Dtos.CODIGO_MFA`, que tiene visibilidad de paquete en `web.dto` y no es accesible desde `web`: está duplicado (O-5.16).

Métodos implícitos: constructor canónico, accesores, `equals` y `hashCode`. Jackson deserializa los records por su constructor canónico.

## 2.1 Constructor (líneas 58–61)

Recibe `MfaService` y `SesionCookies`.

## 2.2 *Endpoints*

| Método | Líneas | HTTP y ruta | Entrada | Delegación | Respuesta |
|---|---|---|---|---|---|
| `verificar` | 64–68 | `POST /verificar` | `@Valid VerificarRequest`, `HttpServletRequest`, `HttpServletResponse` y la cabecera opcional `SesionCookies.CABECERA_MODO` | `cookies.responder(res, mfa.verificar(desafioId, codigo, http.getRemoteAddr()), modo)` | 200 `LoginResponse`. Fija la *cookie* de sesión (o devuelve el token en el modo de laboratorio, ver `SesionCookies`) |
| `reenviar` | 70–74 | `POST /reenviar` | `@Valid ReenviarRequest` y la IP | `mfa.reenviar` | **202** sin cuerpo |
| `factores` | 76–79 | `GET /factores` | El principal | `mfa.estado` | 200 `MfaEstadoResponse` |
| `inscribirTotp` | 81–84 | `POST /totp/inscribir` | `@Valid ReautenticacionRequest` | `inscribirTotp(p, passwordActual)` | 200 `InscripcionTotpResponse` |
| `confirmarTotp` | 86–89 | `POST /totp/confirmar` | `@Valid ConfirmarTotpRequest` | `confirmarTotp(p, factorId, codigo)` | 200 `CodigosRecuperacionResponse` |
| `inscribirCorreo` | 91–94 | `POST /correo/inscribir` | `@Valid ReautenticacionRequest` | `inscribirCorreo` | 200 `InscripcionCorreoResponse` |
| `confirmarCorreo` | 96–99 | `POST /correo/confirmar` | `@Valid ConfirmarCorreoRequest` | `confirmarCorreo` | 200 `FactorMfaResponse` |
| `regenerar` | 101–104 | `POST /codigos-recuperacion/regenerar` | `@Valid OperacionMfaRequest` | `regenerarCodigos` | 200 `CodigosRecuperacionResponse` |
| `revocar` | 106–110 | `POST /factores/{id}/revocar` | `@PathVariable UUID id`, `@Valid RevocarFactorRequest` | `revocar` | **204** |

**A–J común:**
- **D.** Una línea de delegación por método.
- **E.** `MfaService` y `SesionCookies` (solo en `verificar`).
- **F.** Solo los efectos del servicio.
- **H.** Javadoc 63: hasta `/verificar` no existe ninguna *cookie* de sesión; se emite **solo** tras superar el segundo factor.
- **CSRF.** Las rutas públicas reciben peticiones sin sesión; según `ProteccionCsrf`, la exigencia de CSRF depende de si hay *cookie* de sesión (`01_SECURITYCONFIG_FILTRO_Y_CSRF.md`).
- **I.**
  - `MfaFuncionalIT` (20 pruebas) y `MfaDisponibilidadIT.validaLaEntradaYExigeSesionEnLasOperacionesAutenticadas`;
  - `web/FugasDeSecretosTest.toStringDeLosDtoMfaOcultaSecretosCodigosYUri`.
- **Frontend.** `authApi.ts` (verificar y reenviar) y `features/mfa/api/mfaApi.ts` (los 7 restantes).

---

# 3. Pruebas MFA existentes (inventario; no ejecutadas en este lote)

| Archivo | `@Test` | Tipo |
|---|---|---|
| `MfaFuncionalIT` | 20 | Integración contra `Incidesec_test` |
| `MfaDisponibilidadIT` | 5 | Integración |
| `MfaSmtpCaidoIT` | 1 | Integración |
| `MailpitRealIT` | 4 | Integración; requiere Mailpit activo |
| `mfa/TotpTest` | 5 | Unitaria |
| `mfa/MfaCriptoTest` y `MfaCriptoVersionTest` | 4 + 1 | Unitaria |
| `mfa/MfaDisponibilidadTest` | 5 | Unitaria |
| `mfa/SmtpMfaMailerTest` | 4 | Unitaria |
| `mfa/VerificacionSmtpTest` | 6 | Unitaria |
| `mfa/GuardiaSmtpRelajadoTest`, `GuardiaTotpLaboratorioTest` y `DiagnosticoClaveTotpTest` | 3 + 3 + 2 | Unitaria |
| `ConfiguracionMfaSeguraTest` | 3 | Unitaria (configuración) |

Recuento de anotaciones `@Test` en los archivos. **No** es un resultado de ejecución: el último informe de la suite completa es del 2026-11-18 (445/0 en integración, según `ESTADO_ACTUAL.md` §0.S20).

# 4. Defensa de MFA

- *«¿Qué pasa si roban la contraseña?»* Con un factor activo, el login solo devuelve un `desafioId`, sin *cookie*. Hace falta el código; cada desafío admite como mucho `max_intentos`; hay límites por IP y por usuario; y todo fallo devuelve el mismo 401.
- *«¿Y si interceptan un código TOTP ya usado?»* No vale: `registrarUsoTotp` solo acepta un paso estrictamente posterior, de forma atómica.
- *«¿El MFA se puede apagar desde la política y dejar cuentas sin protección?»* Si el despliegue o la política dejan inusable un factor activo, el login **falla cerrado** con 503; no degrada a solo la contraseña.
- *«¿Qué no está implementado?»* SMS, WebAuthn, recordar el dispositivo y las finalidades `CAMBIO_PASSWORD`, `RECUPERACION` y `VERIFICAR_CORREO` que el esquema admite.

# 5. Observaciones de este documento

| Id | Observación | Evidencia | Tipo |
|---|---|---|---|
| O-5.16 | El patrón del código MFA está duplicado en `MfaController.VerificarRequest` y en `Dtos.CODIGO_MFA` | `MfaController.java:45`; `Dtos.java:122` | Mantenimiento |
| O-5.17 | `inscripcionRequerida` añade dos consultas a **cada** petición autenticada cuando hay MFA en el despliegue | `SesionAutenticador.java:72`; `MfaService.java:132–140` | Rendimiento (bajo; no medido) |
| O-5.18 | `demasiados()` fija `Retry-After: 60` en lugar de la espera real del limitador | `MfaService.java:547–549` | Precisión de la API (menor) |
| O-5.19 | `confirmarTotp` solo reinicia `mfaconf:<factor>` y no `mfaconfu:<usuario>` tras el éxito (`confirmarCorreo` sí reinicia el de usuario) | `MfaService.java:337` y `401` | Consistencia (menor) |
