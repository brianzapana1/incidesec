# 02_ORGANIZACIONES — `ConfiguracionOrganizacionService`

> Código: `servicio/ConfiguracionOrganizacionService.java` (199 líneas). **11** métodos explícitos: el constructor, 5 públicos, 4 privados o de paquete y el `afterCompletion` de la clase anónima. Tiene además un record anidado y 6 lambdas sintéticas. Verificado con `javap -p` el 2026-11-24.

## 0. La clase (líneas 30–54)

- **A.** `@Service public class ConfiguracionOrganizacionService`.
  - Campos `final`:
    - `repo` (`ConfiguracionOrganizacionRepository`);
    - `organizaciones` (`seguridad.repositorio.OrganizacionRepository`);
    - `auditoria` (`seguridad.servicio.AuditoriaService`);
    - `almacen` (`LogoAlmacen`).
  - Un `Logger` de SLF4J.
- **B.** Toda la lógica transaccional del módulo.
- **H. Reglas comunes (Javadoc, líneas 30–34):**
  1. La organización **siempre** sale de `actor.organizacionId()`.
  2. Sin fila de configuración, se devuelven los valores de la plataforma con `personalizada=false`.
  3. Cada cambio guarda `actualizada_por` y escribe un evento de auditoría **atómico**: en la misma transacción, así que si la operación se revierte, tampoco queda el evento.

## 0.1 `public record Logo(byte[] bytes, String mime, String sha256)` (líneas 40–41)

- Record anidado, sin métodos explícitos: **0** en el recuento.
- Lo devuelve `leerLogo` y lo usa `OrganizacionController.logo`.
- No es un DTO de la API: no se serializa a JSON. El controlador lo descompone en el cuerpo y las cabeceras.
- **Nota técnica:** los `equals` y `hashCode` implícitos de un record con un `byte[]` comparan **referencias**, no contenido. Aquí no importa, porque nunca se comparan.

## 0.2 `public ConfiguracionOrganizacionService(repo, organizaciones, auditoria, almacen)` (líneas 48–54)

Trivial: inyección por constructor de los 4 colaboradores. Todos son *beans* de Spring. **E.** Spring lo crea una vez (*singleton*).

## 1. `@Transactional(readOnly = true) public ConfiguracionResponse obtener(UsuarioAutenticado actor)` (líneas 56–60)

- **A.** Público, en una transacción de solo lectura.
- **B.** Devolver la configuración vigente de la organización del actor.
- **C.** `actor`, el principal de la sesión.
- **D.**
  1. `org = actor.organizacionId()`.
  2. `repo.findById(org).orElse(null)`.
  3. `respuesta(org, fila)`.
- **E.** Lo llama `OrganizacionController.obtener`. Usa `respuesta`, que puede consultar `OrganizacionRepository.findByIdAndDeletedAtIsNull`.
- **F.** No modifica nada. `readOnly=true` permite a Hibernate omitir el *dirty checking* y al controlador JDBC marcar la conexión como de solo lectura.
- **G.** Una organización recién creada devuelve `personalizada=false` y su nombre real.
- **H.** **Alternativa descartada:** crear la fila al leer. Escribiría en una operación de lectura y generaría filas para organizaciones que nunca la personalizaron.
- **I.** `OrganizacionIT.sinFilaDevuelveValoresDeLaPlataformaYElNombreDeLaOrganizacionAunSinPermisos`.
- **J.** «¿Puede un usuario leer la configuración de otra organización?» No: el único parámetro es el principal, y `findById` usa su organización.

## 2. `@Transactional public ConfiguracionResponse actualizar(UsuarioAutenticado actor, ActualizarConfiguracionRequest req)` (líneas 62–97)

- **A.** Público, en una transacción de lectura y escritura (propagación `REQUIRED`).
- **B.** Aplicar una sustitución completa de los campos editables, registrar **qué** cambió y auditarlo.
- **C.** `actor` y `req`, ya validado por `@Valid` (§1.2 de `02_DTOS_Y_CONTROLADOR.md`).
- **D.** Paso a paso:
  1. `org = actor.organizacionId()`.
  2. `nombre = normalizarNombre(req.nombreVisible())` (§7). Puede lanzar `400` **antes** de tomar el bloqueo.
  3. `organizaciones.bloquear(org)`: bloqueo pesimista de la fila de `organizaciones`. Serializa las escrituras concurrentes de la misma organización: el primer `PUT`, el reemplazo del logotipo y el cálculo de diferencias para la auditoría. El valor devuelto se ignora.
  4. `zona = req.zonaHoraria().trim()`. Si `!ZoneId.getAvailableZoneIds().contains(zona)`, lanza `400 VALIDACION_FALLIDA` («Campos: zonaHoraria.»).
     - El `ZoneId.of(zona)` siguiente, dentro de un `try` y un `catch (DateTimeException)`, es **redundante**: toda zona de la lista se puede construir (H-ORG-08).
     - Se exige un identificador de la lista (por ejemplo, `America/La_Paz`). Se rechazan desplazamientos como `+04:00`, que `ZoneId.of` sí aceptaría.
  5. `c = repo.findById(org).orElse(null)`; `nueva = (c == null)`; si es nueva, `c = new ConfiguracionOrganizacion(org)`.
  6. Los colores se pasan a mayúsculas con `toUpperCase()`.
     - La comparación con el valor actual es `equalsIgnoreCase`, así que pasar de `#abcdef` a `#ABCDEF` **no** cuenta como cambio.
     - `toUpperCase()` sin `Locale` es seguro aquí: el patrón solo admite `#` y dígitos hexadecimales ASCII.
  7. Por cada campo (nombre, primario, secundario, modo, idioma y zona) compara con `Objects.equals`, `equalsIgnoreCase` o `equals`. Si difiere, asigna el valor y añade el nombre del campo a la lista `cambios`.
  8. Si la fila es nueva **o** hay cambios:
     - `c.setActualizadaPor(actor.usuarioId())`;
     - `c = repo.saveAndFlush(c)`;
     - `auditoria.registrarAtomico(org, usuario, "CONFIGURACION_ORGANIZACION_ACTUALIZADA", "configuracion_organizacion", org, "campos:" + lista + (nueva ? ",creada" : ""))`. Con una fila nueva sin cambios respecto a los valores por defecto, el motivo es `"campos:ninguno,creada"`.
  9. `return respuesta(org, c)`.
- **E.**
  - Lo llama `OrganizacionController.actualizar`.
  - Llama a `normalizarNombre`, `OrganizacionRepository.bloquear`, `ConfiguracionOrganizacionRepository.findById` y `saveAndFlush`, `AuditoriaService.registrarAtomico` y `respuesta`.
- **F.**
  - **Sin cambios:** no escribe ni audita; devuelve el estado actual.
  - **Con cambios:** `UPDATE` (o `INSERT`) más `INSERT` en `eventos_auditoria`, en la misma transacción.
  - El trigger actualiza `updated_at`.
  - **Errores:**
    - `400`: nombre con caracteres de control o zona inválida;
    - `409`: violación de un CHECK o de una FK, por ejemplo si `actualizada_por` no pertenece a la organización (imposible con un principal válido);
    - cualquier excepción revierte la transacción, la auditoría incluida.
- **G.** `PUT {"nombreVisible":"  Acme  ", "colorPrimario":"#abcdef", …}` guarda `"Acme"` y `#ABCDEF`, y audita `campos:nombreVisible,colorPrimario`.
- **H.**
  - **Bloqueo pesimista frente a `@Version`:** el bloqueo de la organización es el mismo cerrojo que usan las operaciones de administración de `seguridad`. Evita que dos primeros `PUT` simultáneos intenten **dos** `INSERT` con la misma PK: el segundo esperaría y luego vería la fila.
  - **Alternativa:** `INSERT … ON CONFLICT`. No encaja con JPA y perdería el cálculo de diferencias.
  - **Diferencias en la auditoría:** solo los **nombres** de los campos, nunca los valores. Así, el registro no repite el contenido.
- **I.**
  - `OrganizacionIT.adminAutorizadoActualizaYQuedaAuditadoConElUsuario`;
  - `nombreVisibleVacioVuelveAlNombreDeLaOrganizacion`;
  - `rechazaValoresInvalidosSinTocarLaConfiguracion`;
  - `conservaPreferenciasExistentesComoElMfa`;
  - `elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra`.
- **J.** «¿Por qué se bloquea la fila de `organizaciones` y no la de `configuracion_organizacion`?» Porque la fila de configuración puede **no existir** todavía, y no se puede bloquear lo que no existe. La organización siempre existe.

## 3. `@Transactional public ConfiguracionResponse subirLogo(UsuarioAutenticado actor, byte[] datos)` (líneas 99–125)

- **A.** Público y transaccional. Javadoc: «Valida por contenido, guarda en almacenamiento privado y actualiza la fila; el archivo previo se borra tras confirmar».
- **B.** Reemplazar el logotipo con un archivo **validado y saneado**, sin dejar archivos huérfanos ni una BD inconsistente.
- **C.** `datos`: los bytes recibidos. Su nombre y su tipo no se conocen ni importan.
- **D.**
  1. Si `!almacen.configurado()`, `503 ALMACENAMIENTO_NO_CONFIGURADO`.
  2. `original = LogoValidador.analizar(datos)`: identifica el formato por su firma y valida el tamaño y las dimensiones. Puede dar `400`, `413`, `415` o `422`.
  3. `datos = LogoSanitizador.sanear(datos, original)`: recodifica (PNG y JPEG) o reconstruye (WebP) sin metadatos.
  4. `imagen = LogoValidador.analizar(datos)`: **vuelve a validar el resultado**. El archivo que se guarda es el saneado, y su tamaño y su tipo deben seguir dentro de los límites.
  5. `organizaciones.bloquear(org)`.
  6. `c = repo.findById(org).orElseGet(() -> new ConfiguracionOrganizacion(org))` (lambda `lambda$subirLogo$0`).
  7. `anterior = c.getLogoRutaPrivada()`.
  8. `ruta = almacen.guardar(org, datos, imagen.extension())`. Escribe el archivo **dentro** de la transacción, antes del `UPDATE`.
  9. `alTerminarTransaccion(fin -> …)` (lambda `lambda$subirLogo$1`):
     - con `STATUS_COMMITTED`, `almacen.borrar(org, anterior)` (el archivo viejo);
     - con `STATUS_ROLLED_BACK`, `almacen.borrar(org, ruta)` (el nuevo, para no dejarlo huérfano).
  10. `c.asignarLogo(ruta, imagen.mime(), sha256(datos))` y `c.setActualizadaPor(usuario)`.
  11. `c = repo.saveAndFlush(c)`.
  12. `auditoria.registrarAtomico(…, "LOGO_ORGANIZACION_ACTUALIZADO", …, "tipo:" + extensión + ",bytes:" + tamaño)`.
  13. `return respuesta(org, c)`.
- **E.** Lo llama `OrganizacionController.subirLogo`. Llama a `LogoAlmacen` (`configurado`, `guardar` y `borrar`), `LogoValidador.analizar` (dos veces), `LogoSanitizador.sanear`, `sha256`, `alTerminarTransaccion`, `OrganizacionRepository.bloquear`, el repositorio, la auditoría y `respuesta`.
- **F.**
  - **Efectos:**
    - un archivo nuevo en `{base}/{org}/{uuid}.{ext}`;
    - la fila actualizada (o creada);
    - un evento de auditoría;
    - **tras el `commit`**, se borra el archivo anterior.
  - **Fallos y su consecuencia:**

| Momento del fallo | Resultado |
|---|---|
| Validación o saneamiento | Error 4xx. No se escribió nada |
| `guardar` | `500 ALMACENAMIENTO_FALLIDO`. Todavía no se había registrado la sincronización, así que no hay archivo que limpiar (el temporal lo borra `guardar`) |
| `saveAndFlush` o auditoría | La transacción se revierte. `afterCompletion(ROLLED_BACK)` borra el archivo **nuevo**; el anterior sigue intacto y referenciado |
| Borrado del anterior tras el `commit` | Solo un `WARN` en el registro (`LOGO_BORRADO_FALLIDO`). Queda un archivo privado huérfano, sin referencias |

- **G.** Un JPEG con EXIF y GPS se guarda sin esos metadatos. El SHA-256 guardado es el del JPEG **recodificado**.
- **H.**
  - **¿Por qué se escribe el archivo antes del `commit`?** Porque la fila debe referenciar un archivo que **ya** existe. Si se escribiera después, un fallo dejaría la BD apuntando a la nada.
  - Con la limpieza en `afterCompletion`, se mantiene el invariante: la BD nunca apunta a un archivo inexistente por culpa de esta operación.
  - **Alternativa:** guardar los bytes en PostgreSQL (`bytea`). Descartada por la decisión de almacenamiento privado en el sistema de archivos, la misma que usan las evidencias.
  - **Doble validación:** ImageIO podría producir un archivo mayor que el original (por ejemplo, PNG recomprimido). Validar la salida garantiza que lo almacenado cumple los límites.
- **I.**
  - `OrganizacionIT.subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas`;
  - `elLogoGuardadoNoConservaExifNiDatosAnexos`;
  - `rechazaSvgHtmlDisfrazadosVaciosYDemasiadoGrandes`;
  - `unaOrganizacionNoVeNiHeredaElLogoDeOtra`.
- **J.** «¿Qué pasa si el servidor se cae entre escribir el archivo y el `commit`?» La transacción no se confirma y `afterCompletion` no llega a ejecutarse. Queda un archivo huérfano **privado**, sin referencias en la BD. Es el mismo compromiso que documenta `LogoAlmacen.borrar`: un huérfano privado es preferible a un estado inconsistente en la BD.

## 4. `@Transactional public ConfiguracionResponse quitarLogo(UsuarioAutenticado actor)` (líneas 127–142)

- **A.** Público y transaccional.
- **B.** Retirar el logotipo de forma idempotente.
- **D.**
  1. `organizaciones.bloquear(org)`.
  2. `c = repo.findById(org).orElse(null)`. Si `c == null` o `!c.tieneLogo()`, devuelve `respuesta(org, c)` **sin auditar**.
  3. `anterior = c.getLogoRutaPrivada()`; `c.quitarLogo()`; `c.setActualizadaPor(usuario)`; `saveAndFlush`.
  4. `alTerminarTransaccion` (lambda `lambda$quitarLogo$2`): solo con `COMMITTED`, `almacen.borrar(org, anterior)`.
  5. `auditoria.registrarAtomico(…, "LOGO_ORGANIZACION_RETIRADO", …, null)`.
  6. `respuesta(org, c)`.
- **F.**
  - Con logotipo: `UPDATE` de las tres columnas a `NULL`, auditoría y, tras el `commit`, borrado del archivo.
  - Sin logotipo: no cambia nada.
  - Con un *rollback*, el archivo **no** se borra, porque la fila revertida lo sigue referenciando.
- **H.** El archivo se borra **después** del `commit`, nunca antes. Así, un *rollback* no deja la fila apuntando a un archivo borrado.
- **I.** `OrganizacionIT.subirReemplazarLeerYRetirarLogo…`.
- **C, E, G y J.** Sin observaciones.

## 5. `@Transactional(readOnly = true) public Logo leerLogo(UsuarioAutenticado actor)` (líneas 144–158)

- **A.** Público, de solo lectura.
- **B.** Devolver los bytes del logotipo **verificando** su integridad y su tipo.
- **D.**
  1. `c = repo.findById(org)`. Sin fila o sin logotipo, `404 NO_ENCONTRADO` («Logotipo no encontrado.»).
  2. `datos = almacen.leer(org, ruta)`. Si el archivo no existe (`null`), también `404`.
  3. Si `mime` no está en `[image/png, image/jpeg, image/webp]` **o** `sha256(datos)` no coincide con `logo_sha256`:
     - registra `log.error("LOGO_INTEGRIDAD_FALLIDA org={}")`, sin ruta ni contenido;
     - lanza `500 LOGO_NO_DISPONIBLE`.
  4. Devuelve `new Logo(datos, mime, sha256 en minúsculas)`.
- **F.** Un error de lectura de disco da `500 ALMACENAMIENTO_FALLIDO` (desde `LogoAlmacen`). Una ruta manipulada en la BD da el mismo `500`, porque `resolver` la rechaza.
- **H.**
  - La comprobación de la huella en **cada** lectura detecta un archivo alterado en el disco, aunque se lo haya sustituido por uno del mismo nombre.
  - La lista blanca del tipo protege frente a una fila manipulada en la BD, por ejemplo con `logo_mime='text/html'`.
  - **Límite:** no se bloquea. Un reemplazo concurrente puede borrar el archivo entre el `findById` y el `leer`, y la lectura daría un `404` transitorio (H-ORG-09).
- **I.** `OrganizacionIT.rutaManipuladaOArchivoAlteradoNoSeSirven` y `filaConRutaSinHashNoRompeLaLecturaYNoSeSirve`.
- **C, E, G y J.** Sin observaciones.

## 6. `private ConfiguracionResponse respuesta(UUID org, ConfiguracionOrganizacion c)` (líneas 160–170)

- **A.** Privado.
- **B.** Construir el DTO de salida a partir de la fila o de los valores de la plataforma.
- **D.**
  - **Con `c == null`:** el nombre es `organizaciones.findByIdAndDeletedAtIsNull(org).map(o -> o.getNombre()).orElse("")` (lambda `$3`). Los colores, `CLARO`, `es-BO`, `America/La_Paz`, `tieneLogo=false`, `logoVersion=null` y `personalizada=false`.
  - **Con fila:** el nombre es `c.getNombreVisible()` o, si es `null`, el de la organización (lambda `$4`). Los valores de la fila, `logoVersion` = la huella en minúsculas si `tieneLogo()`, y `personalizada=true`.
- **E.** Lo llaman los 4 métodos de escritura y lectura de configuración. Consulta `OrganizacionRepository` (módulo `seguridad`).
- **F.** Si la organización está borrada lógicamente, el nombre queda en `""` (no ocurre con una sesión válida: `SesionAutenticador` exige una organización vigente).
- **H.** Los valores por defecto están en literales, duplicados respecto de la entidad y del SQL (H-ORG-07).
- **I.** `OrganizacionIT.sinFilaDevuelveValoresDeLaPlataforma…` y `nombreVisibleVacioVuelveAlNombreDeLaOrganizacion`.
- **C, G y J.** Sin observaciones.

## 7. `private static String normalizarNombre(String n)` (líneas 172–181)

- **A.** Privado y estático.
- **B.** Aceptar solo un nombre visible **imprimible** y sin trucos de presentación.
- **D.**
  1. `null` o en blanco devuelven `null`: se vuelve al nombre de la organización.
  2. Recorre `n.chars()` (lambda `lambda$normalizarNombre$5`) **antes** de recortar. Rechaza:
     - los caracteres de control ISO (`Character.isISOControl`);
     - los de tipo `FORMAT`: invisibles y bidireccionales, como U+200B y U+202E;
     - `LINE_SEPARATOR` y `PARAGRAPH_SEPARATOR`.

     Si encuentra alguno, lanza `400 VALIDACION_FALLIDA` («Campos: nombreVisible.»).
  3. Devuelve `n.trim()`.
- **H.** Se revisa el texto **antes** del `trim()`, porque `trim()` quita los caracteres de control de los extremos y los ocultaría. Bloquear U+202E (override de derecha a izquierda) evita nombres que se muestran distinto de como se escriben (suplantación visual).
- **I.** `OrganizacionIT.rechazaValoresInvalidosSinTocarLaConfiguracion`.
- **C, E, F, G y J.** Sin observaciones.

## 8. `static String sha256(byte[] datos)` (líneas 183–189)

Trivial y de visibilidad de paquete: `HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos))`, en minúsculas. `NoSuchAlgorithmException`, imposible porque el JDK está obligado a ofrecer SHA-256, se convierte en `IllegalStateException`. Lo usan `subirLogo` y `leerLogo`.

## 9. `private static void alTerminarTransaccion(IntConsumer accion)` (líneas 191–198) y `ConfiguracionOrganizacionService$1.afterCompletion(int estado)` (líneas 192–197)

- **A.**
  - El método es privado y estático.
  - La clase anónima `$1` implementa `TransactionSynchronization` y sobrescribe `afterCompletion(int)`: **2** métodos en el recuento.
- **B.** Ejecutar una acción **cuando termina** la transacción actual, sabiendo si se confirmó o se revirtió.
- **C.** Una función que recibe el estado: `STATUS_COMMITTED` (0), `STATUS_ROLLED_BACK` (1) o `STATUS_UNKNOWN` (2).
- **D.** `TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { afterCompletion(estado) → accion.accept(estado) })`.
- **E.** Lo llaman `subirLogo` y `quitarLogo`. Requiere una transacción activa con sincronización: dentro de un método `@Transactional` lo está. Sin ella, `registerSynchronization` lanzaría `IllegalStateException`.
- **F.** La acción se ejecuta después del `commit` o del `rollback`, **fuera** de la transacción. Una excepción dentro de ella no revierte nada; Spring solo la registra. `LogoAlmacen.borrar` ya no lanza excepciones.
- **H.**
  - **Alternativa:** `@TransactionalEventListener(phase = AFTER_COMMIT)`. Exige definir un evento y un *listener*. La sincronización directa es más corta y mantiene la lógica junto a la operación.
  - Con `STATUS_UNKNOWN` no se hace nada: no se borra un archivo si no se sabe el resultado.
- **I.** Cubierto de forma indirecta por las pruebas del logotipo de `OrganizacionIT`.
- **G y J.** Sin observaciones.
