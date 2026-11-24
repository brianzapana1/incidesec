# 11_PLATAFORMA — `PlataformaConfig`

> Código: `plataforma/PlataformaConfig.java` (134 líneas, 8 métodos). Verificado el 2026-11-24.

## 0. La clase (líneas 31–41)

- **A.** `@Configuration` con `@ConditionalOnProperty(prefix="incidesec.plataforma", name="habilitada", havingValue="true")`. Tiene el constructor implícito (no cuenta) y un `Logger`.
- **B.** **Interruptor de todo el plano.** Si la propiedad no vale `true`, Spring no procesa la clase y no existe ningún *bean* de plataforma.
- **Por qué existe:** el plano depende de la V6, del TOTP y del SMTP. Encenderlo a medias sería peligroso, por ejemplo un SUPERADMIN sin segundo factor.
- **H.** El Javadoc (líneas 32–33) dice que la V6 es «propuesta, NO aplicada». Eso es **histórico**: la V6 está aplicada en `Incidesec_test` desde el 2026-11-13. El repositorio ya lo dice (H-PLA-06).
- **Alternativa descartada:** `@Profile`. La propiedad permite encenderlo en cualquier perfil sin crear uno nuevo.
- **J.** «¿Qué pasa si alguien olvida apagarlo?» Que el plano necesita además la V6 y el TOTP: sin ellos, el arranque falla. Una propiedad olvidada no crea un plano inseguro.

## 1. `PlataformaRepositorio plataformaRepositorio(JdbcTemplate jdbc)` (líneas 43–51)

- **A.** `@Bean`, de visibilidad de paquete.
- **B.** Crear el repositorio y **comprobar el esquema**.
- **D.** `new PlataformaRepositorio(jdbc)`. Si `!r.esquemaDisponible()`, lanza `IllegalStateException` («… no tiene las tablas de la V6 … Apague la plataforma o aplique la V6 con autorizacion y respaldo.»).
- **F.** Si fallan las tablas, el contexto de Spring **no arranca** (*fail-fast*).
- **H.** Es mejor un arranque fallido con un mensaje claro que un `500` en la primera petición.
- **I.** Implícito en `PlataformaBdTemporalIT`, que trabaja con la V6.
- **C, E, G y J.** Sin observaciones.

## 2. `static String validarUrl(String url, boolean modoLocal)` (líneas 53–65)

- **A.** Estático y de paquete, para que las pruebas lo puedan llamar.
- **B.** Fijar el **origen** desde el que se construyen los enlaces de invitación.
- **C.** La propiedad `url-publica` y `modoLocal` (`incidesec.sesion.modo-local`).
- **D.**
  1. `URI.create(trim)`. Si la sintaxis es inválida, `IllegalStateException`.
  2. `ok` exige:
     - un *host*;
     - **sin** `userinfo`, sin *query*, sin fragmento y sin ruta;
     - un esquema `https`, o `http` **solo** si `modoLocal` y el *host* es `localhost` o `127.0.0.1`.
  3. Devuelve `esquema-en-minúsculas + "://" + autoridad`.
- **F.** `IllegalStateException` con el mensaje de la regla.
- **G.**
  - `https://plataforma.mayecy.com` → válida;
  - `http://localhost:5173` → válida solo en modo local;
  - `https://a.com/ruta` → falla;
  - `https://user@a.com` → falla.
- **H.** **Defensa contra Host Header Injection:** el enlace **nunca** se deriva de la cabecera `Host` de la petición. Si lo hiciera, un atacante podría hacer que el correo de invitación apuntara a su dominio y robar el token. Se prohíbe `userinfo` (`https://plataforma@evil.com`), porque engaña al lector.
- **I.** `PlataformaUnitariasTest.laUrlPublicaEsUnOrigenHttpsConfiguradoNoLaCabeceraHost`.
- **E y J.** Sin observaciones.

## 3. `PlataformaService plataformaService(…)` (líneas 67–76)

- **A.** `@Bean`. Recibe 11 parámetros:
  - `repo`, `encoder` (BCrypt de `seguridad`), `cripto` (`MfaCripto`), `disp` (`MfaDisponibilidad`), `limitador`, `tm` (`PlatformTransactionManager`);
  - `mail` (`ObjectProvider<JavaMailSender>`) y `props`;
  - con `@Value`: `urlPublica`, `horas` (72 por defecto) y `minutos` (120 por defecto).
- **D.**
  1. Si `!disp.totp()`, `IllegalStateException` («La plataforma exige TOTP disponible…»).
  2. Construye el servicio con:
     - `new TransactionTemplate(tm)`;
     - `EnvioInvitacion.smtp(mail.getIfAvailable(), props.mfa().remitente())`: sin SMTP, el *sender* es `null`, y fallará **al enviar**, no al arrancar;
     - `validarUrl(...)`;
     - la vigencia de la invitación acotada a [1, 168] h;
     - la de la sesión, a [5, 480] min.
- **H.**
  - Se acotan los valores para que una propiedad errónea no cree sesiones de días ni invitaciones de meses.
  - El SMTP es opcional: la organización se crea igual y la invitación queda como `FALLIDO`, para reenviarla después (H-PLA-10 explica que el correo sale después del `commit`).
- **I.** `PlataformaBdTemporalIT.reenvioInvalidaElEnlaceAnterior…SmtpCaidoNoPierdeLaOrganizacion`.
- **B, C, E, F, G y J.** Sin observaciones.

## 4. `InvitacionService invitacionService(repo, encoder, limitador, tm)` (líneas 78–81)

Trivial: `new InvitacionService(repo, encoder, limitador, new TransactionTemplate(tm))`.

## 5. `PlataformaSesionFilter plataformaSesionFilter(servicio, props)` (líneas 83–86)

Trivial: `new PlataformaSesionFilter(servicio, props.cors().origins(), props.sesion().cookie().secure())`. Reutiliza los **orígenes CORS** y la bandera `secure` de la configuración de la organización, para que los dos planos sean coherentes.

## 6. `PlataformaWazuhService plataformaWazuhService(fuentes, repo, tm)` (líneas 88–94)

Trivial: `new PlataformaWazuhService(fuentes, repo, new TransactionTemplate(tm))`.
- **Nota:** el Javadoc que tiene justo encima («Desactiva el registro automatico como filtro de servlet…», línea 88) pertenece en realidad al método siguiente (H-PLA-06).

## 7. `FilterRegistrationBean<PlataformaSesionFilter> registroFiltroPlataforma(PlataformaSesionFilter f)` (líneas 96–101)

- **A.** `@Bean`.
- **B.** Impedir que Spring Boot registre el filtro **también** como filtro de servlet global.
- **D.** `new FilterRegistrationBean<>(f)` con `setEnabled(false)`.
- **H.** Spring Boot registra automáticamente todo *bean* `Filter` en el contenedor. Sin esto, el filtro se ejecutaría **dos veces**: una fuera de Spring Security y otra dentro de la cadena, donde lo añade `SecurityConfig` con `addFilterBefore`. Además, la primera ejecución no tendría el `SecurityContext` correcto.
- **J.** «¿Por qué no es un `@Component`?» Por esto mismo, y porque solo debe existir con la plataforma habilitada.
- **C, E, F, G e I.** Sin observaciones.

## 8. `ApplicationRunner plataformaBootstrap(repo, encoder, correo, nombre, password)` (líneas 103–133)

- **A.** `@Bean` con `@ConditionalOnProperty(prefix="incidesec.plataforma.bootstrap", name="enabled", havingValue="true")`.
  - Las propiedades `correo`, `nombre` (por defecto «Operador IncideSec») y `password` llegan por variables de entorno.
  - Devuelve una lambda (`ApplicationRunner`) que se ejecuta **al terminar el arranque**.
- **B.** Crear el **primer SUPERADMIN**. Es la única forma de crearlo: no existe ningún endpoint para hacerlo.
- **D.**
  1. Si el correo está vacío o no contiene `@`, `IllegalStateException`.
  2. **Si ya hay algún administrador** (`contarAdmins() > 0`):
     - si se indicó una contraseña: `PoliticaPassword.validar`; si `renovarAltaVencida(correo, hash, VENTANA_ALTA)` es `true`, registra `SUPERADMIN_BOOTSTRAP_RENOVADO` y termina;
     - si no, solo registra en el log que ya existe y termina sin cambios.
  3. **Si no hay ninguno:** `PoliticaPassword.validar`; `crearAdmin(correo en minúsculas, nombre, hash, null)`; evento `SUPERADMIN_BOOTSTRAP`; log con el `id`, **nunca** la contraseña.
- **F.**
  - La cuenta nace `PENDIENTE_MFA`: **no** puede iniciar sesión hasta inscribir el TOTP y cambiar la contraseña, dentro de una ventana de 60 minutos (`VENTANA_ALTA`).
  - Una contraseña débil lanza `IllegalArgumentException` y el arranque falla.
- **H.**
  - **Idempotente:** volver a arrancar con el *bootstrap* activo no crea más administradores.
  - **Renovación de un alta vencida (auditoría A1):** la cuenta no se puede borrar (trigger V6), así que el operador la renueva con una contraseña temporal nueva. Solo es posible si **no** hay ningún ACTIVO (SQL de `renovarAltaVencida`).
  - Los secretos no quedan en Git, SQL ni documentación (Javadoc, línea 106).
- **I.** `PlataformaBdTemporalIT.elAltaVencidaNoSeCompletaConLaTemporalYSoloLaRenuevaElBootstrap`.
- **J.** «¿Qué pasa si la contraseña temporal se filtra?» Sirve solo durante 60 minutos y solo para inscribir el TOTP. Después hace falta otro *bootstrap* del operador.
