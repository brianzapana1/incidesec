# 11_PLATAFORMA — `PlataformaService`, `Tokens` y `EnvioInvitacion`

> Código:
> - `servicio/PlataformaService.java` (230 líneas, 16 métodos y 2 records);
> - `servicio/Tokens.java` (33 líneas, 3 métodos);
> - `servicio/EnvioInvitacion.java` (31 líneas, 2 métodos).
>
> Verificado el 2026-11-24.

# 1. `PlataformaService`

## 1.0 La clase, sus constantes y sus records (líneas 26–58)

- **A.** `public class PlataformaService`. No es un *bean* anotado: lo crea `PlataformaConfig`. **No usa `@Transactional`.** Las operaciones de varias sentencias usan `TransactionTemplate`, y el resto se ejecuta en modo *autocommit* de `JdbcTemplate`.
- **Constantes:**
  - `DOMINIO`: un nombre DNS en minúsculas con al menos dos etiquetas de 1 a 63 caracteres;
  - `CORREO`: `^[^@\s]{1,64}@[^@\s]{1,255}$`;
  - `MAX_INTENTOS = 5`;
  - `VENTANA_ALTA = 60 min` (pública: la usa el *bootstrap*).
- **Campos:** `repo`, `encoder`, `cripto`, `limitador`, `tx`, `envio`, `urlPublica`, `vigenciaInvitacion`, `vigenciaSesion` y `hashFicticio`.
- **Records (0 métodos explícitos):**
  - `Inscripcion(String secretoBase32, String otpauthUri)`: la respuesta de `inscribir`, que se muestra **una sola vez**;
  - `Creada(UUID organizacionId, boolean invitacionEnviada)`: la respuesta del alta.
- **B. Reglas del Javadoc (líneas 26–34):**
  - la identidad está separada de los usuarios de organización;
  - contraseña **y** TOTP, siempre;
  - el alta deja la organización PENDIENTE y crea una invitación de un solo uso;
  - la auditoría global solo guarda ids, dominios y estados.
- **J.** «¿Por qué `TransactionTemplate` y no `@Transactional`?» `@Transactional` también funcionaría: los objetos creados con `@Bean` también reciben el proxy de Spring. Se eligió `TransactionTemplate` para delimitar en el código **exactamente** qué bloque es atómico. Sobre todo, permite enviar el correo **fuera** de la transacción, dentro del mismo método.

## 1.1 `public PlataformaService(repo, encoder, cripto, limitador, tx, envio, urlPublica, vigenciaInvitacion, vigenciaSesion)` (líneas 60–72)

- **D.** Asigna los 9 campos y calcula `hashFicticio = encoder.encode(Tokens.nuevo())`.
- **H.** `hashFicticio` permite comparar **siempre** un hash BCrypt, aunque el correo no exista. Así el tiempo de respuesta no revela si la cuenta existe (enumeración de usuarios por tiempo).
- **E.** Lo llama `PlataformaConfig.plataformaService`.

## 1.2 `public long segundosSesion()` (líneas 74–76)

Trivial: `vigenciaSesion.toSeconds()`. Lo usa `PlataformaController.login` para el `Max-Age` de la cookie.

## 1.3 `private void limitar(String correo, String ip)` (líneas 80–87)

- **B.** Frenar la fuerza bruta contra el SUPERADMIN, sin que un tercero pueda bloquearlo.
- **D.** `limitador.reservarTodos` con tres cupos en la ventana de `LimitadorLogin` (15 min por defecto, `SeguridadProperties.login.ventanaMinutos`):
  - `plat:ci:<correo>|<ip>`: máximo 5 (estricto por correo e IP);
  - `plat:c:<correo>`: máximo 50 (global por correo);
  - `plat:ip:<ip>`: máximo 50 (global por IP).

  Si alguno está lleno, se devuelven los reservados y se lanza `429 DEMASIADOS_INTENTOS`, con `Retry-After`.
- **H.** El cupo estricto es por correo **e** IP (auditoría A1): quien conoce el correo y prueba desde su IP no bloquea al SUPERADMIN legítimo, que entra desde otra.
- **Riesgo (H-PLA-04):** cada llamada **reserva** cupo y, tras un éxito, solo se reinicia `plat:c:`. Tras 5 operaciones **correctas** desde la misma IP en la ventana, el SUPERADMIN recibiría `429`.
- **I.** No hay prueba directa: en `PlataformaBdTemporalIT` el limitador es un doble.
- **E.** Lo llaman `inscribir`, `confirmar` e `iniciarSesion`.

## 1.4 `private static ApiException credenciales()` (líneas 89–91)

Trivial: `401 PLATAFORMA_CREDENCIALES_INVALIDAS` («Credenciales o codigo no validos.»). La **misma** respuesta sirve para un correo inexistente, una contraseña incorrecta, una cuenta suspendida, un código incorrecto, un código reutilizado y un alta vencida: no revela cuál de los factores falló.

## 1.5 `private Admin verificarPassword(String correo, String password)` (líneas 93–99)

- **D.**
  1. `a = repo.adminPorCorreo(correo)`.
  2. `ok = encoder.matches(password, a.map(passwordHash).orElse(hashFicticio)) && a.isPresent()`. BCrypt se ejecuta **antes** del `&&`, así que siempre se hace.
  3. Si `!ok` o el estado es `SUSPENDIDO`, `credenciales()`.
  4. Devuelve `a.get()`.
- **H.** Por el orden de evaluación, el tiempo es el mismo exista o no la cuenta. Por el cortocircuito del `||`, `a.get()` no se ejecuta cuando la cuenta no existe.

## 1.6 `private void exigirAltaVigente(Admin a)` (líneas 101–107)

- **D.** Si `creadoAt` es nulo o `creadoAt + 60 min` ya pasó:
  - registra el evento `SUPERADMIN_ALTA_VENCIDA`;
  - lanza `credenciales()`.
- **H.** Una contraseña temporal filtrada no basta pasada la ventana. Hace falta otro *bootstrap* del operador.
- **I.** `PlataformaBdTemporalIT.elAltaVencidaNoSeCompletaConLaTemporalYSoloLaRenuevaElBootstrap`.

## 1.7 `public Inscripcion inscribir(String correo, String password, String ip)` (líneas 109–120)

- **A.** Público; lo llama `POST /api/plataforma/auth/inscribir`.
- **B.** El primer paso de la activación del SUPERADMIN: generar y mostrar la semilla TOTP.
- **D.**
  1. `limitar` y `verificarPassword`.
  2. Si el estado no es `PENDIENTE_MFA`, `409 PLATAFORMA_MFA_YA_ACTIVO`.
  3. `exigirAltaVigente`.
  4. `secreto = Totp.nuevoSecreto()`.
  5. `repo.guardarTotpPendiente(id, Base64(cripto.cifrar(secreto, id, id)))`: AES con la clave `INCIDESEC_MFA_TOTP_KEY`, con el `id` como contexto (H-33).
  6. Evento `SUPERADMIN_MFA_INSCRIPCION_INICIADA`.
  7. Devuelve `Inscripcion(Base32(secreto), Totp.uri(correo, secreto))`.
- **F.** La semilla se devuelve **una sola vez**, en la respuesta. El frontend la muestra como QR. Repetir `inscribir` dentro de la ventana genera **otra** semilla y descarta la anterior.
- **H.** La semilla nunca se guarda en claro.
  - El `409` revela que la cuenta ya tiene un TOTP activo, pero solo a quien **ya** conoce la contraseña.
  - `guardarTotpPendiente` y `evento` se ejecutan en *autocommit* por separado: si falla el evento, la semilla queda guardada sin evento. El riesgo es menor.

## 1.8 `public void confirmar(correo, password, nuevaPassword, codigo, ip)` (líneas 122–138)

- **D.**
  1. `limitar` y `verificarPassword`.
  2. Si el estado no es `PENDIENTE_MFA` o no hay semilla, `credenciales()`.
  3. `exigirAltaVigente`.
  4. `PoliticaPassword.validar(nuevaPassword, correo)`. Si falla, `400 PASSWORD_DEBIL`.
  5. Si `encoder.matches(nuevaPassword, hash temporal)`, `400 PASSWORD_DEBIL` («debe ser distinta de la temporal»).
  6. `paso = Totp.verificar(descifrar(semilla), codigo, now, ultimoPaso)`.
  7. Si `paso < 0` o `!repo.confirmarTotp(id, paso, encoder.encode(nuevaPassword))`, `credenciales()`.
  8. Evento `SUPERADMIN_MFA_ACTIVADO`.
- **F.** `204`. La cuenta queda `ACTIVO`, con la contraseña nueva, y la temporal deja de servir.
- **H.** La activación exige **posesión** del TOTP (el código) **y** cambiar la contraseña, en una sola sentencia SQL atómica.
- **I.** `PlataformaBdTemporalIT.superadminExigeTotpNoReutilizaCodigosYLaTemporalDejaDeServir`.

## 1.9 `public String iniciarSesion(correo, password, codigo, ip)` (líneas 140–152)

- **D.**
  1. `limitar` y `verificarPassword`.
  2. Si el estado no es `ACTIVO`, no hay semilla o `codigo == null`, `credenciales()`.
  3. `paso = Totp.verificar(…)`. Si `paso < 0` o `!repo.consumirPaso(id, paso)`, `credenciales()`: un código ya usado no sirve dos veces.
  4. `token = Tokens.nuevo()`.
  5. `repo.crearSesion(id, Tokens.hash(token), now + vigenciaSesion, ip)`.
  6. `limitador.reiniciar("plat:c:" + correo)`.
  7. Evento `SUPERADMIN_SESION_INICIADA`.
  8. Devuelve `token`.
- **F.** El token **solo** viaja en la cookie HttpOnly, que fija el controlador. En la BD queda solo su SHA-256.
- **H.**
  - El código se pide **en la misma petición** que la contraseña, no en un segundo paso: no existe ningún estado intermedio de «sesión a medio autenticar».
  - **Límite:** sin `TransactionTemplate`, si `crearSesion` falla después de `consumirPaso`, el código queda consumido y hay que esperar al siguiente (30 s). Es un riesgo menor.
- **J.** «¿Cómo impides el *replay* de un código TOTP?» Con `consumirPaso`, que es atómico: el paso debe ser **estrictamente mayor** que el último aceptado.

## 1.10 `public Optional<Admin> sesion(String token)` (líneas 154–159)

- **D.**
  - Si el token es `null` o no cumple `Tokens.FORMATO` (43 caracteres base64url), devuelve vacío **sin consultar la BD**.
  - Si no, `repo.adminDeSesion(hash)` y, si existe, `repo.tocarSesion(hash)`.
- **E.** Lo llama `PlataformaSesionFilter.doFilterInternal` en **cada** petición a `/api/plataforma/**`.
- **H.** Validar el formato primero evita consultas con basura y filtra cookies manipuladas. Cada petición válida hace un `SELECT` y un `UPDATE` (H-PLA-08).

## 1.11 `public void cerrarSesion(Admin actor, String token)` (líneas 161–164)

Trivial: `repo.revocarSesion(Tokens.hash(token))` y el evento `SUPERADMIN_SESION_CERRADA`. El token llega del atributo de la petición que fijó el filtro.

## 1.12 `public List<OrganizacionResumen> organizaciones()` (líneas 168–170)

Trivial: `repo.organizaciones(500)`. Son solo metadatos.

## 1.13 `public Creada crearOrganizacion(Admin actor, nombre, dominioCrudo, correoAdmin, nombreAdmin)` (líneas 172–188)

- **A.** Público; lo llama `POST /api/plataforma/organizaciones`.
- **B.** El **alta de una organización** con su ADMIN inicial e invitación.
- **D.**
  1. Normaliza el dominio y el correo (`trim` y minúsculas con `Locale.ROOT`).
     - Si el dominio no cumple `DOMINIO`, `400 DOMINIO_INVALIDO`.
     - Si el correo no cumple `CORREO`, `400 VALIDACION_FALLIDA`.
  2. `token = Tokens.nuevo()`, **fuera** de la transacción.
  3. `tx.execute`:
     - si `repo.dominioOcupado(dominio)`, `409 DOMINIO_DUPLICADO`;
     - `repo.crearOrganizacionPendiente(nombre, dominio, correo, nombreAdmin o "Administrador", encoder.encode(Tokens.nuevo()), Permisos.CATALOGO)`;
     - `repo.crearInvitacion(org, usuario, correo, Tokens.hash(token), now + vigencia, actor.id())`;
     - evento `ORGANIZACION_CREADA` con `{"dominio":"…"}`.
  4. **Después del `commit`**: `enviar(actor, org, inv, correo, nombre, token)`.
  5. Devuelve `Creada(org, enviada)`.
- **F.** `201` con el id y si se envió el correo. La organización queda **inactiva** y el ADMIN inactivo, sin una contraseña utilizable.
- **H.**
  - El correo **no** se envía dentro de la transacción. Si el SMTP tarda o falla, no se mantiene abierta una transacción ni se pierde el alta: queda `FALLIDO`, y el SUPERADMIN puede reenviar.
  - El JSON del evento se arma concatenando el dominio. Es seguro solo porque el dominio ya pasó el patrón `DOMINIO`, que no admite `"` ni `\`.
  - **Verificación del dominio:** **no** se comprueba que la empresa sea dueña del dominio. La tabla `verificaciones_dominio` existe en la V6 pero no se usa (H-PLA-07). Se confía en el SUPERADMIN.
- **I.** `PlataformaBdTemporalIT.altaDeOrganizacionInvitacionYActivacionDeUnSoloUso`.
- **J.** «¿El SUPERADMIN conoce la contraseña del ADMIN?» No. El ADMIN la elige al activar, y la del alta es un hash de 256 bits aleatorios que nadie conoce.

## 1.14 `public boolean reenviarInvitacion(Admin actor, UUID org)` (líneas 190–203)

- **D.**
  1. `token = Tokens.nuevo()`.
  2. `tx.execute`:
     - `repo.bloquearOrganizacion(org)` (`FOR UPDATE`: se serializa con `aceptar`);
     - `ultima = repo.ultimaInvitacion(org)`, o `404` si no hay ninguna;
     - si es `USADA`, `409 INVITACION_YA_USADA`;
     - `revocarPendientes(org)`;
     - `crearInvitacion(…)` con un token nuevo y una vigencia nueva;
     - evento `INVITACION_REENVIADA`.
  3. Fuera de la transacción: `enviar(…)`.
- **H.** Sin el bloqueo, una aceptación concurrente podría dejar **una invitación nueva vigente** para una organización ya activada (comentario de la línea 194).
- **I.** `PlataformaBdTemporalIT.reenvioInvalidaElEnlaceAnteriorVencidoNoSirveYSmtpCaidoNoPierdeLaOrganizacion`.

## 1.15 `private boolean enviar(Admin actor, UUID org, UUID invitacion, String correo, String organizacion, String token)` (líneas 205–217)

- **D.**
  1. `enlace = urlPublica + "/activar#t=" + token`.
  2. `envio.enviar(…)`. Si funciona: `marcarEnvio(ENVIADO)`, evento `INVITACION_ENVIADA` y `true`.
  3. Con una `RuntimeException`: `marcarEnvio(FALLIDO)`, evento `INVITACION_ENVIO_FALLIDO` y `false`. **No** se guarda el detalle técnico.
- **H.** El token va en el **fragmento** (`#`): el navegador no lo envía al servidor al abrir el enlace, no queda en los registros de acceso ni en `Referer`, y un escáner de enlaces del proveedor de correo no lo consume.

## 1.16 `public void fijarEstado(Admin actor, UUID org, boolean activa)` (líneas 219–229)

- **D.** Dentro de `tx.executeWithoutResult`:
  1. `ultima = ultimaInvitacion`, o `404`.
  2. Si no es `USADA`, `409 ORGANIZACION_PENDIENTE`: solo se suspenden organizaciones ya activadas.
  3. Si `fijarActiva(org, activa) != 1`, `404`.
  4. Evento `ORGANIZACION_SUSPENDIDA` o `ORGANIZACION_REACTIVADA`.
- **F.** `204`. Una organización suspendida bloquea a **todos** sus usuarios en la siguiente petición: `SesionAutenticador` exige una organización vigente (`activa && deleted_at IS NULL`).
- **H.** **No toca el contenido** de la organización: no borra nada. Sin bloqueo, dos SUPERADMIN que cambian el estado a la vez se resuelven por «el último gana»; el riesgo es menor.
- **J.** «¿Puede el SUPERADMIN leer los incidentes de una organización suspendida?» No: ninguna ruta del plano lee contenido.

# 2. `Tokens` (`final class`, de visibilidad de paquete)

| Elemento (líneas) | Qué hace |
|---|---|
| `FORMATO = ^[A-Za-z0-9_-]{43}$` (14) | Formato exacto de un token |
| `SecureRandom RNG` (15) | Generador criptográfico compartido (seguro entre hilos) |
| `private Tokens()` (17–18) | Impide instanciar la clase (trivial) |
| `static String nuevo()` (20–24) | 32 bytes aleatorios (256 bits) en base64url **sin relleno**: 43 caracteres |
| `static String hash(String token)` (26–32) | SHA-256 en hexadecimal (64 caracteres), lo que guarda la BD. `NoSuchAlgorithmException` se convierte en `IllegalStateException` |

- **H.**
  - 256 bits no se pueden adivinar ni recorrer por fuerza bruta.
  - Basta SHA-256 **sin sal**: el token es aleatorio y de alta entropía, así que no hay diccionario posible.
  - BCrypt aquí sería innecesario y lento: el token se busca por igualdad de su hash.
- **J.** «¿Por qué no un JWT?» Porque el token es **opaco** y revocable en la BD. Un JWT no se puede revocar sin una lista negra, y expone sus datos.

# 3. `EnvioInvitacion` (interfaz funcional)

## 3.1 `void enviar(String correo, String organizacion, String enlace, Duration vigencia)` (línea 11)

El método abstracto. Permite inyectar un doble en las pruebas (`PlataformaBdTemporalIT` simula un SMTP caído).

## 3.2 `static EnvioInvitacion smtp(JavaMailSender sender, String remitente)` (líneas 13–30)

- **D.** Devuelve una lambda que:
  1. lanza `IllegalStateException` si `sender == null` (no hay SMTP configurado);
  2. compone un `SimpleMailMessage` con:
     - `From` = el remitente del MFA;
     - `To` = el ADMIN;
     - el asunto con el nombre de la organización;
     - el texto con el enlace, la vigencia en horas y la advertencia «IncideSec nunca le enviara una contrasena»;
  3. `sender.send(m)`. Una `RuntimeException` se reemplaza por `IllegalStateException("… (" + clase + ")")`, **sin** el enlace ni el destinatario.
- **H.**
  - Reutiliza el SMTP saliente de la organización (`spring.mail.*`): no añade dependencias.
  - El mensaje se envía en texto plano. El nombre de la organización lo escribe el SUPERADMIN: es texto, y en un correo de texto plano no se interpreta como HTML.
