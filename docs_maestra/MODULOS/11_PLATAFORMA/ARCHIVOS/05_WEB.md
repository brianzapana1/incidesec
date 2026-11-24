# 11_PLATAFORMA — Capa web: `PlataformaController`, `PlataformaSesionFilter` y `PlataformaWazuhController`

> Código:
> - `web/PlataformaController.java` (154 líneas, 17 métodos: 13 de la clase y 4 `toString` de records);
> - `web/PlataformaSesionFilter.java` (87 líneas, 5);
> - `web/PlataformaWazuhController.java` (61 líneas, 5).
>
> Verificado el 2026-11-24.

# 1. `PlataformaController`

## 1.0 La clase y sus records (líneas 31–81)

- **A.** `@RestController` con `@ConditionalOnProperty(… habilitada=true)`.
  - Las rutas son absolutas en cada método (`/api/plataforma/…` y `/api/invitaciones/…`), sin `@RequestMapping` de clase.
  - Campos: `plataforma` (`PlataformaService`), `invitaciones` (`InvitacionService`) y `filtro` (`PlataformaSesionFilter`, para construir la cookie).
- **B.** Traducir HTTP a llamadas de servicio. **Nada de lo que expone lee contenido empresarial.**
- **Records del contrato** (validación con Jakarta Validation y `@Valid`):

| Record (líneas) | Componentes y restricciones | `toString` propio |
|---|---|---|
| `Credenciales` (39–45) | `correo` (`@NotBlank @Email @Size(max=320)`), `password` (`@NotBlank @Size(max=128)`) y `codigo` (`@Pattern("\\d{6}")`; puede faltar en `inscribir`) | Sí (41–44): `Credenciales[correo=…, password=***, codigo=***]` |
| `Confirmacion` (47–53) | `correo`, `password`, `nuevaPassword` (`@NotBlank @Size(max=128)`) y `codigo` (`@NotBlank @Pattern("\\d{6}")`) | Sí (49–52): oculta las dos contraseñas y el código |
| `NuevaOrganizacion` (55–57) | `nombre` (`@NotBlank @Size(max=160)`), `dominio` (`@NotBlank @Size(max=255)`), `correoAdmin` (`@NotBlank @Email @Size(max=320)`) y `nombreAdmin` (`@Size(max=160)`) | No (no contiene secretos) |
| `Token` (59–64) | `token` (`@NotBlank @Size(max=64)`) | Sí (60–63): `Token[***]` |
| `Activacion` (66–71) | `token` y `password` | Sí (67–70): `Activacion[token=***, password=***]` |

- **H. Los 4 `toString` explícitos:** el `toString` implícito de un record imprime todos los campos. Si Spring, un registro de depuración o una excepción de validación lo imprimieran, saldrían las contraseñas, los códigos o los tokens.
- **J.** «¿Por qué `codigo` es opcional en `Credenciales`?» Porque el mismo record sirve para `inscribir`, que todavía no tiene código. `iniciarSesion` lo exige: `codigo == null` da `401`.

## 1.1 Constructor (líneas 77–81)

Trivial: inyecta los 3 colaboradores.

## 1.2 Autenticación (líneas 85–111)

| Método (líneas) | Ruta | Comportamiento |
|---|---|---|
| `inscribir(@Valid Credenciales c, HttpServletRequest req)` (85–88) | `POST /api/plataforma/auth/inscribir` (público) | `plataforma.inscribir(correo, password, req.getRemoteAddr())`; devuelve `Inscripcion` (semilla y URI `otpauth`) |
| `confirmar(@Valid Confirmacion c, req)` (90–94) | `POST …/confirmar` (público) | `204`; `plataforma.confirmar(…)` |
| `login(@Valid Credenciales c, req)` (96–100) | `POST …/login` (público) | `token = plataforma.iniciarSesion(…)`; responde `200` con `{"estado":"ACTIVA"}` y `Set-Cookie: filtro.cookie(token, segundosSesion())`. **El token no va en el cuerpo** |
| `yo(@AuthenticationPrincipal Admin a)` (102–105) | `GET …/yo` (`PLATAFORMA_SUPERADMIN`) | `{correo, nombre}`. Nunca el hash ni la semilla |
| `logout(Admin a, req)` (107–111) | `POST …/logout` (`PLATAFORMA_SUPERADMIN`) | `plataforma.cerrarSesion(a, req.getAttribute(ATTR_TOKEN))`; `204` y una cookie vacía con `Max-Age=0` |

- **H.**
  - `req.getRemoteAddr()` es la IP que usan el limitador y `sesiones_plataforma.ip_origen`. Detrás de un proxy depende de `server.forward-headers-strategy` (H-PLA-05).
  - El token de `logout` lo pone el filtro como atributo de la petición, de modo que el controlador no vuelve a leer las cookies.

## 1.3 Organizaciones (líneas 115–141; todas exigen `PLATAFORMA_SUPERADMIN`)

| Método (líneas) | Ruta | Comportamiento |
|---|---|---|
| `organizaciones()` (115–118) | `GET /api/plataforma/organizaciones` | `List<OrganizacionResumen>`, como máximo 500 |
| `crear(Admin a, @Valid NuevaOrganizacion n)` (120–124) | `POST /api/plataforma/organizaciones` | `201` con `Creada(organizacionId, invitacionEnviada)` |
| `reenviar(Admin a, @PathVariable UUID id)` (126–129) | `POST …/{id}/reenviar-invitacion` | `{"invitacionEnviada": bool}` |
| `suspender(Admin a, UUID id)` (131–135) | `POST …/{id}/suspender` | `204`; `fijarEstado(a, id, false)` |
| `reactivar(Admin a, UUID id)` (137–141) | `POST …/{id}/reactivar` | `204`; `fijarEstado(a, id, true)` |

Un `UUID` mal formado en la ruta da `400 SOLICITUD_INVALIDA` (`GlobalExceptionHandler.tipoInvalido`).

## 1.4 Invitaciones, públicas (líneas 145–153)

| Método (líneas) | Ruta | Comportamiento |
|---|---|---|
| `validar(@Valid Token t, req)` (145–148) | `POST /api/invitaciones/validar` | `invitaciones.validar(token, ip)` devuelve `Datos` |
| `aceptar(@Valid Activacion t, req)` (150–153) | `POST /api/invitaciones/aceptar` | `invitaciones.aceptar(token, password, ip)` devuelve `Datos` |

- **H.** Los dos endpoints públicos usan `POST`, nunca `GET`, aunque `validar` solo lea. Así el token viaja en el cuerpo y no en la URL, y se aplica el CSRF del filtro (`Origin` más la cabecera propia).
- **I.** `PlataformaUnitariasTest.postSinOrigenOSinCabeceraPropiaSeRechazaAntesDeTocarLaSesion`.

# 2. `PlataformaSesionFilter` (`extends OncePerRequestFilter`)

## 2.0 La clase (líneas 25–45)

- **A.** No es un `@Component`. Lo crea `PlataformaConfig` y lo inserta `SecurityConfig` con `addFilterBefore(f, AuthorizationFilter.class)`. Su registro de servlet está deshabilitado.
- **Constantes:**
  - `AUTORIDAD = "PLATAFORMA_SUPERADMIN"`;
  - `CABECERA = "X-Incidesec-Plataforma"`;
  - `ATTR_TOKEN = "incidesec.plataforma.token"`.
- **Campos:** `servicio`, `origenes` (los orígenes CORS) y `secure`.
- **B.** Dos funciones: el **CSRF del plano** y la **sesión de plataforma**.
- **Constructor** (41–45): trivial.

## 2.1 `public String nombreCookie()` (líneas 47–49)

`secure ? "__Host-incidesec_plat" : "incidesec_plat"`. El prefijo `__Host-` obliga al navegador a exigir `Secure`, `Path=/` y que la cookie no tenga `Domain`: no la puede fijar un subdominio.

## 2.2 `public ResponseCookie cookie(String token, long segundos)` (líneas 51–54)

`HttpOnly`, `Secure` (según la configuración), `SameSite=Strict`, `Path=/` y `Max-Age` = los segundos (0 si el token es `null`, lo que la borra).
- **H.** `HttpOnly`: JavaScript no puede leer el token (protección ante XSS). `Strict`: el navegador no la envía en navegaciones desde otros sitios.

## 2.3 `protected boolean shouldNotFilter(HttpServletRequest req)` (líneas 56–60)

`true` (no filtrar) salvo para las URI que empiezan por `/api/plataforma/` o `/api/invitaciones/`. Simétricamente, `SesionCookieFilter.shouldNotFilter` excluye esas mismas rutas de la sesión de organización.

## 2.4 `protected void doFilterInternal(req, res, chain)` (líneas 62–86)

- **D.**
  1. **CSRF**, solo en métodos no seguros (`ProteccionCsrf.metodoSeguro`):
     - si el `Origin` o el `Referer` no están en `origenes`, `403 ORIGEN_NO_PERMITIDO` (escrito con `SecurityConfig.escribir`), y la petición termina;
     - si la cabecera `X-Incidesec-Plataforma` no vale `1`, `403 CSRF_INVALIDO`.
  2. **Sesión**, solo en `/api/plataforma/`:
     - lee la cookie `nombreCookie()`;
     - `servicio.sesion(token)`;
     - si devuelve un `Admin`: un `SecurityContext` nuevo con `UsernamePasswordAuthenticationToken(admin, null, [PLATAFORMA_SUPERADMIN])`, y el atributo `ATTR_TOKEN`.
  3. `chain.doFilter`.
- **F.** Sin una sesión válida, el contexto queda sin la autoridad, y la regla de `SecurityConfig` para `/api/plataforma/**` (sin incluir las rutas `permitAll`) la deniega.
- **H.**
  - **CSRF sin token:** un formulario de otro sitio no puede añadir una cabecera personalizada sin pasar por CORS, y CORS solo admite los orígenes configurados. Junto con `SameSite=Strict`, es una defensa en profundidad. **Alternativa:** el doble envío de `X-XSRF-TOKEN` de la organización. Se descartó para no mezclar las cookies de los dos planos.
  - **Aislamiento de los planos:**
    - la autoridad `PLATAFORMA_SUPERADMIN` no es una `SesionAuthentication`, y todos los endpoints de organización exigen una (`SecurityConfig.decision`);
    - en sentido inverso, una sesión de organización no tiene `PLATAFORMA_SUPERADMIN`.
- **I.**
  - `PlataformaUnitariasTest.postSinOrigenOSinCabeceraPropiaSeRechazaAntesDeTocarLaSesion`;
  - `cookieValidaAutenticaSoloComoPlataformaYNoAplicaFueraDeSusRutas`;
  - `AuthIT.conLaPlataformaApagadaSusRutasNoExistenNiSiquieraConSesionDeOrganizacion` (en Seguridad).
- **J.** «¿Un SUPERADMIN puede llamar a `/api/incidentes`?» No: su autenticación no es una `SesionAuthentication`. Además, `SesionCookieFilter` no reconoce su cookie.

# 3. `PlataformaWazuhController`

## 3.0 La clase y su record (líneas 24–37)

- `@RestController` con la misma condición de plataforma habilitada.
- Record `ConfirmarDedicada(instancia, clusterUuid)` (29–31), con `@NotBlank` y estos patrones:
  - `instancia`: `[a-z0-9.-]{1,253}:\d{1,5}` (*host* y puerto);
  - `clusterUuid`: `[A-Za-z0-9_-]{1,64}`.
- Constructor (35–37): trivial.

## 3.1 Endpoints (todos exigen `PLATAFORMA_SUPERADMIN`)

| Método (líneas) | Ruta | Servicio |
|---|---|---|
| `dedicadas()` (39–42) | `GET /api/plataforma/wazuh/dedicadas` | `servicio.dedicadas()`: `List<FuenteRepositorio.Dedicada>` |
| `confirmar(Admin a, UUID id, @Valid ConfirmarDedicada c)` (44–48) | `POST /api/plataforma/wazuh/fuentes/{id}/confirmar` | `204`; `servicio.confirmar(a, id, instancia, cluster)` |
| `descartarAcceso(Admin a, UUID id)` (50–54) | `POST …/{id}/descartar-acceso` | `204` |
| `retirar(Admin a, UUID id)` (56–60) | `POST …/{id}/retirar` | `204` |

Detalle de la lógica: `06_WAZUH_DEDICADAS.md`.
