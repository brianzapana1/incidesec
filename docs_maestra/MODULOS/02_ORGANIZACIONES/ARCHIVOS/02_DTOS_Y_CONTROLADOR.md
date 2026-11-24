# 02_ORGANIZACIONES — DTO y controlador

> Código: `web/dto/OrganizacionDtos.java` (31 líneas) y `web/OrganizacionController.java` (89 líneas). Verificado el 2026-11-24.

# 1. `OrganizacionDtos.java`

## 1.0 La clase contenedora y su constructor `private OrganizacionDtos()` (líneas 9–12)

- **A.** `public final class OrganizacionDtos`, con constructor privado vacío. Es **1** método explícito.
- **B.** Agrupar los dos records del contrato. El constructor privado impide instanciar la clase.
- **H.** Es el mismo patrón que siguen otros módulos (`…Dtos` con records anidados): un solo archivo por contrato. **Ningún DTO contiene `organizacionId` ni la ruta privada del logotipo** (Javadoc, línea 8).
- **C a G, I y J.** Trivial.

## 1.1 `record ConfiguracionResponse(...)` (líneas 18–20)

- **A.** `public record ConfiguracionResponse(String nombreVisible, String colorPrimario, String colorSecundario, String modoInterfaz, String idioma, String zonaHoraria, boolean tieneLogo, String logoVersion, boolean personalizada)`. Solo miembros implícitos: **0** métodos explícitos.
- **B.** Respuesta JSON de `GET` y `PUT /configuracion`, y de `POST` y `DELETE /logo`. **Solo transporta datos.**
- **D. Significado de los componentes:**
  - `nombreVisible`: el nombre propio, o el de la organización si no hay uno (lo decide `respuesta`);
  - `tieneLogo`: hay un logotipo utilizable;
  - `logoVersion`: el SHA-256 del logotipo en minúsculas, o `null`. Sirve de **versión para la caché** del cliente (`useLogoOrg` vuelve a pedir el logotipo solo cuando cambia);
  - `personalizada`: `false` si **no existe** fila de configuración, y en ese caso los valores son los de la plataforma.
- **E.** Lo construye `ConfiguracionOrganizacionService.respuesta`. Lo serializa Jackson.
- **F.** JSON, por ejemplo:
  ```json
  {"nombreVisible":"Org A","colorPrimario":"#1769E0","colorSecundario":"#0FB5CE","modoInterfaz":"CLARO","idioma":"es-BO","zonaHoraria":"America/La_Paz","tieneLogo":false,"logoVersion":null,"personalizada":false}
  ```
- **H.** Como `logoVersion` es una huella, no revela la ruta ni el nombre del archivo.
- **I.** `OrganizacionIT.sinFilaDevuelveValoresDeLaPlataforma…` y `subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas`, que comprueba que la respuesta no contiene la ruta.
- **J.** «¿Por qué `personalizada`?» Para que el frontend no aplique el idioma y el tema «de la organización» cuando la organización nunca los eligió (`useIdentidad`).

## 1.2 `record ActualizarConfiguracionRequest(...)` (líneas 23–30)

- **A.** `public record ActualizarConfiguracionRequest`, con 6 componentes anotados. **0** métodos explícitos.
- **B.** Cuerpo del `PUT`: una **sustitución completa** de los campos editables.
- **C y D. Validación declarativa** (Jakarta Validation, activada por `@Valid` en el controlador):

| Componente | Restricciones | Qué rechaza |
|---|---|---|
| `nombreVisible` | `@Size(max=160)`; admite `null` o vacío (vuelve al nombre de la organización) | Más de 160 caracteres. Los caracteres de control o invisibles los rechaza **el servicio** (`normalizarNombre`) |
| `colorPrimario` y `colorSecundario` | `@NotNull`, `@Pattern("^#[0-9a-fA-F]{6}$")` | Nombres de color, `rgb()`, CSS libre y `#abc` |
| `modoInterfaz` | `@NotNull`, `@Pattern("^(CLARO\|OSCURO\|SISTEMA)$")` | Cualquier otro valor; coincide con el CHECK de la BD |
| `idioma` | `@NotBlank`, `@Size(max=15)`, `@Pattern("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?$")` | Formatos que no sean `ll` o `ll-RR`. **No** hay lista blanca: `xx-YY` pasa (H-ORG-06) |
| `zonaHoraria` | `@NotBlank`, `@Size(max=80)` | Vacía o larga. Que sea una zona válida lo comprueba **el servicio** contra `ZoneId.getAvailableZoneIds()` |

- **E.** Lo recibe `OrganizacionController.actualizar` y lo procesa `ConfiguracionOrganizacionService.actualizar`.
- **F.** Si una restricción falla, Spring lanza `MethodArgumentNotValidException` **antes** del método, y `GlobalExceptionHandler.handleMethodArgumentNotValid` responde `400 VALIDACION_FALLIDA` con **solo los nombres** de los campos, nunca sus valores.
- **G.** `{"colorPrimario":"red", …}` da `400` y «Solicitud invalida. Campos: colorPrimario.».
- **H.** Un color solo puede ser `#RRGGBB`. No existe ningún campo de CSS libre: así se descarta la inyección de CSS en el frontend, que aplica el valor como variable `--brand`.
- **I.** `OrganizacionIT.rechazaValoresInvalidosSinTocarLaConfiguracion`.
- **J.** «¿Por qué validar dos veces, en el DTO y en el CHECK de la BD?» Defensa en profundidad: la BD protege también de cualquier otro escritor de la tabla.

# 2. `OrganizacionController.java`

## 2.0 La clase (líneas 32–38)

- **A.** `@RestController` y `@RequestMapping("/api/organizacion")`. **6** métodos explícitos: el constructor y 5 *handlers*.
- **B.** Traducir HTTP a llamadas del servicio. **No** contiene lógica de negocio. Aplica la autorización (`@PreAuthorize`) y las cabeceras de la respuesta del logotipo.
- **E.** Depende de `ConfiguracionOrganizacionService`, de `LogoValidador.MAX_BYTES`, de los DTO, de `UsuarioAutenticado` y de `ApiException`.
- **H. Seguridad común a los 5 endpoints:**
  - `SecurityConfig` exige una sesión válida (regla `anyRequest`, que además rechaza la sesión con cambio de contraseña pendiente);
  - la protección CSRF exige `X-XSRF-TOKEN` en `PUT`, `POST` y `DELETE`;
  - el principal sale de la cookie de sesión opaca, nunca del cuerpo.
- **J.** «¿Dónde está la organización en la URL?» En ninguna parte, a propósito: el cliente no puede elegirla.

## 2.1 `public OrganizacionController(ConfiguracionOrganizacionService servicio)` (líneas 42–44)

Trivial: inyección por constructor (un único constructor, así que no hace falta `@Autowired`). Guarda el servicio en un campo `final`.

## 2.2 `obtener(@AuthenticationPrincipal UsuarioAutenticado actor)` → `ConfiguracionResponse` (líneas 46–49)

- **A.** `@GetMapping("/configuracion")`, sin `@PreAuthorize`.
- **B.** Que **cualquier** usuario de la organización conozca su identidad visual, aunque no tenga permisos de administración.
- **C.** `actor`, inyectado por Spring Security desde la autenticación de la sesión.
- **D.** Delega en `servicio.obtener(actor)`.
- **F.** `200` y `ConfiguracionResponse`. Sin sesión, la cadena de seguridad responde `401` antes del controlador.
- **H.** Lectura abierta: la configuración no es un secreto dentro de la organización, y la necesita la barra lateral de cada usuario.
- **I.** `OrganizacionIT.sinFilaDevuelveValoresDeLaPlataformaYElNombreDeLaOrganizacionAunSinPermisos`.
- **G y J.** Sin observaciones.

## 2.3 `actualizar(actor, @Valid @RequestBody ActualizarConfiguracionRequest req)` → `ConfiguracionResponse` (líneas 51–55)

- **A.** `@PutMapping("/configuracion")`, con `@PreAuthorize("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')")`.
- **B.** Sustituir los campos editables.
- **C.** El principal y el cuerpo JSON validado.
- **D.** Primero se evalúa `@PreAuthorize`; luego, `@Valid`; por último, delega en `servicio.actualizar`.

  En Spring MVC con seguridad por métodos, el binding y la validación del `@RequestBody` ocurren al resolver los argumentos, **antes** de invocar el método protegido por el proxy. El orden observable exacto entre el `400` y el `403` queda POR_VERIFICAR.
- **F.**
  - `200` con la configuración vigente;
  - `403 ACCESO_DENEGADO` sin el permiso;
  - `400 VALIDACION_FALLIDA` con datos inválidos;
  - `409 CONFLICTO` si salta un CHECK de la BD (no debería, por la validación previa).
- **I.** `OrganizacionIT.actualizarExigePermisoYNoLoOtorgaALosLectores` y `adminAutorizadoActualizaYQuedaAuditadoConElUsuario`.
- **J.** «¿Basta con ocultar el botón en React?» No: el frontend solo oculta los controles (`OrganizacionPage`, `edita`). La decisión la toma `@PreAuthorize` en el servidor.

## 2.4 `logo(actor)` → `ResponseEntity<byte[]>` (líneas 57–68)

- **A.** `@GetMapping("/logo")`, sin `@PreAuthorize`.
- **B.** Entregar los bytes del logotipo **con cabeceras que impiden ejecutarlo o interpretarlo como otro tipo**.
- **D.**
  1. `servicio.leerLogo(actor)` devuelve un `Logo` con los bytes, el tipo y la huella, ya verificados.
  2. Construye la respuesta:

| Cabecera | Valor | Por qué |
|---|---|---|
| `Content-Type` | `MediaType.parseMediaType(logo.mime())`: uno de los 3 tipos de la lista blanca | Nunca el tipo que envió el cliente al subir |
| `Content-Security-Policy` | `default-src 'none'; sandbox` | Si alguien abre la URL directamente, el navegador no ejecuta nada |
| `Content-Disposition` | `inline; filename="logo"` | Nombre fijo; nunca el nombre original |
| `ETag` | `"<sha256>"` | Revalidación de la caché por huella |
| `Cache-Control` | `no-cache, private` | Sin caché compartida (proxies): el logotipo pertenece a una organización |
| `X-Content-Type-Options: nosniff` | La añade Spring Security (Javadoc, línea 57) | Impide que el navegador «adivine» el tipo |

- **F.**
  - `200` con los bytes;
  - `404 NO_ENCONTRADO` («Logotipo no encontrado.») si no hay logotipo o el archivo no existe;
  - `500 LOGO_NO_DISPONIBLE` si falla la integridad;
  - `500` o `503 ALMACENAMIENTO_*` si falla el almacenamiento.
- **H.** El frontend lo pide con `fetch` y `credentials: 'include'`, y lo muestra como `blob:`. No se usa una URL pública: el logotipo es **privado**.
- **I.** `OrganizacionIT.subirReemplazarLeer…`, `unaOrganizacionNoVeNiHeredaElLogoDeOtra` y `rutaManipuladaOArchivoAlteradoNoSeSirven`.
- **J.** «¿Por qué `sandbox` en una imagen?» Defensa en profundidad: aunque un archivo pasara las validaciones siendo otra cosa, el navegador no podría ejecutar *scripts* en ese contexto.

## 2.5 `subirLogo(actor, @RequestPart("archivo") MultipartFile archivo)` → `ConfiguracionResponse` (líneas 70–82)

- **A.** `@PostMapping(path="/logo", consumes=MULTIPART_FORM_DATA_VALUE)`, con `@PreAuthorize(... ORGANIZACION_CONFIGURAR)`.
- **B.** Recibir el archivo y entregar sus bytes al servicio.
- **C.** La parte `archivo` del formulario multipart. El nombre y el `Content-Type` del cliente **se ignoran**.
- **D.**
  1. Si `archivo.getSize() > LogoValidador.MAX_BYTES` (512 KiB), lanza `413 ARCHIVO_DEMASIADO_GRANDE` sin leer los bytes.
  2. `servicio.subirLogo(actor, archivo.getBytes())`.
  3. Una `IOException` de `getBytes()` se convierte en `400 ARCHIVO_INVALIDO` («No se pudo leer el archivo.»).
- **F.**
  - `200`;
  - `413`, aquí o por el límite multipart global de 11 MB (`GlobalExceptionHandler.handleMaxUploadSizeExceededException`);
  - `400`, `415`, `422` o `503` desde el servicio.
- **H.** La comprobación del tamaño antes de `getBytes()` evita copiar a memoria un archivo de hasta 11 MB que se va a rechazar. El servicio vuelve a comprobar el tamaño de todas formas: defensa en profundidad.
- **I.** `OrganizacionIT.rechazaSvgHtmlDisfrazadosVaciosYDemasiadoGrandes`.
- **G y J.** Sin observaciones.

## 2.6 `quitarLogo(actor)` → `ConfiguracionResponse` (líneas 84–88)

- **A.** `@DeleteMapping("/logo")`, con `@PreAuthorize(... ORGANIZACION_CONFIGURAR)`.
- **D.** Delega en `servicio.quitarLogo(actor)`.
- **F.** `200` con la configuración vigente. Si no había logotipo, también `200`: la operación es **idempotente**.
- **I.** `OrganizacionIT.subirReemplazar…` y `corsPermiteDeleteParaQuitarElLogoDesdeElOrigenConfigurado`, que verifica que la configuración CORS admite `DELETE`.
- **B, C, E, G, H y J.** Sin observaciones.
