# 02_ORGANIZACIONES — Preguntas de defensa

> Respuestas verificadas contra el código el 2026-11-24. Las referencias apuntan a `ARCHIVOS/` y a `03_FLUJOS_COMPLETOS.md`.

**P1. ¿Qué hace exactamente el módulo `organizaciones`?**
Administra la identidad visual y regional de la organización: nombre visible, colores, modo de interfaz, idioma, zona horaria y logotipo privado. La entidad `Organizacion`, el alta, los dominios, los usuarios y los roles están en `seguridad` y en `plataforma` (`00_MAPA_DEL_MODULO.md` §1).

**P2. ¿Cómo garantizas que una organización no lea ni modifique la configuración de otra?**
- Ningún endpoint recibe un `organizacionId`. La organización sale de `UsuarioAutenticado`, construido por `SesionAutenticador` a partir de la sesión en la BD.
- La clave primaria de la tabla **es** la organización, así que `findById(org)` no puede devolver otra fila.
- El logotipo se guarda en `{base}/{org}/` y `LogoAlmacen.resolver` exige el prefijo de la organización de la sesión.
- Pruebas: `elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra` y `unaOrganizacionNoVeNiHeredaElLogoDeOtra`.

**P3. ¿Quién puede cambiar la configuración?**
Solo quien tiene `ORGANIZACION_CONFIGURAR`, comprobado en el servidor con `@PreAuthorize`. La lectura está abierta a cualquier sesión de la organización. El frontend solo oculta los controles.

**P4. ¿Por qué el logotipo no se sirve como archivo estático?**
Porque es privado de cada organización:
- se entrega por un endpoint autenticado;
- con un `Content-Type` de la lista blanca, CSP `default-src 'none'; sandbox`, `nosniff` y `Cache-Control: no-cache, private`;
- el navegador lo muestra como `blob:`.

**P5. ¿Cómo evitas que suban un SVG con un script o un HTML disfrazado de imagen?**
- `LogoValidador` identifica el formato por la **firma binaria**: solo PNG, JPEG y WebP.
- Ignora el nombre y el `Content-Type` del cliente.
- El SVG y el HTML dan `415`.
- Prueba: `rechazaSvgHtmlYOtrosFormatosAunqueDigan_ser_imagen`.

**P6. ¿Qué pasa con los metadatos EXIF y la ubicación GPS de una foto?**
`LogoSanitizador` recodifica el PNG y el JPEG con ImageIO, sin metadatos, y reconstruye el WebP dejando solo los trozos de imagen. Lo que se guarda y se sirve es el archivo saneado, y su SHA-256 es el de ese archivo (`elLogoGuardadoNoConservaExifNiDatosAnexos`).

**P7. ¿Una imagen enorme puede agotar la memoria (bomba de descompresión)?**
Se limitan el tamaño (512 KiB) y las dimensiones (2048 × 2048):
- primero se leen de la **cabecera**, sin decodificar;
- después se comparan con las que declara el decodificador, **antes** de reservar memoria para los píxeles.

Queda la carga por muchas subidas concurrentes de un usuario autorizado (H-ORG-10).

**P8. ¿Qué pasa si falla la BD después de escribir el archivo nuevo?**
La transacción se revierte, y `afterCompletion(ROLLED_BACK)` borra el archivo nuevo. El anterior sigue referenciado. Con un `commit` correcto, se borra el anterior. Ante una caída del proceso puede quedar un archivo huérfano **privado**, nunca una fila que apunte a un archivo inexistente por esta operación (`ARCHIVOS/03_SERVICIO_CONFIGURACION.md` §3).

**P9. ¿Cómo detectas que alguien alteró el archivo en el disco?**
En cada lectura se recalcula el SHA-256 y se compara con `logo_sha256`. Si no coincide, se responde `500 LOGO_NO_DISPONIBLE` y se registra `LOGO_INTEGRIDAD_FALLIDA` (`rutaManipuladaOArchivoAlteradoNoSeSirven`).

**P10. ¿Por qué un *path traversal* (`../`) no funciona?**
- La ruta la genera el servidor.
- `resolver` exige el patrón `uuid/uuid.ext` y el prefijo de la organización.
- Además, la ruta normalizada debe quedar dentro de `{base}/{org}`.

Son tres controles independientes.

**P11. ¿Cómo se evitan las carreras entre dos administradores que guardan a la vez?**
Con `OrganizacionRepository.bloquear(org)`, un bloqueo pesimista de la fila de la organización, el mismo cerrojo que usa `seguridad`. Se bloquea la organización porque la fila de configuración puede no existir todavía.

**P12. ¿Qué se audita y qué no?**
- Se audita cada cambio efectivo:
  - `CONFIGURACION_ORGANIZACION_ACTUALIZADA`, con los **nombres** de los campos;
  - `LOGO_ORGANIZACION_ACTUALIZADO`, con el tipo y el tamaño;
  - `LOGO_ORGANIZACION_RETIRADO`.
- La auditoría va en la **misma** transacción (`registrarAtomico`): si se revierte la operación, no queda evento.
- **No** se registran los valores, ni la ruta, ni el contenido.

**P13. ¿Por qué no hay JUnit para el controlador y sí pruebas de integración?**
Porque la autorización, la validación y la serialización solo se prueban de verdad con la cadena real de Spring Security y de MVC. `OrganizacionIT` las ejercita contra `Incidesec_test` con un directorio temporal de logotipos.

**P14. ¿Hay algún problema de arquitectura conocido?**
Sí, y está documentado:
- el ciclo `seguridad ↔ organizaciones` (H-ORG-01, con la corrección propuesta);
- la tabla compartida con `integraciones` (H-ORG-03);
- la utilidad `AlmacenPrivado` usada por `evidencias` (H-ORG-02).

Ninguno afecta a la seguridad ni a la corrección actuales (`04_HALLAZGOS.md`).

**P15. ¿Está validado en producción?**
No. Está IMPLEMENTADO y PROBADO con pruebas automatizadas, con cifras históricas. No está VALIDADO con HTTP real y Postman. En esta tarea no se ejecutaron pruebas.
