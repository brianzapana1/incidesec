# 02_ORGANIZACIONES — Pruebas del módulo

> **Estado:** las pruebas EXISTEN y figuran como ejecutadas con éxito en las cifras históricas de `docs/estado/ESTADO_ACTUAL.md`:
> - `OrganizacionIT` 15, dentro de una corrida de integración de 154 contra `Incidesec_test`;
> - las unitarias, dentro de las corridas de `mvn -B -ntp test`.
>
> **En esta tarea (2026-11-24) NO se ejecutaron**, porque no se cambió código. Esta página describe qué prueba cada caso; no certifica una ejecución nueva.

Código: `backend/src/test/java/com/incidesec/backend/organizaciones/`.

## 1. Unitarias (14 pruebas, sin PostgreSQL)

### `LogoValidadorTest` (111 líneas, 5 pruebas)

| Prueba | Qué demuestra | Método cubierto |
|---|---|---|
| `aceptaPngJpegYWebpPorContenidoYLeeDimensiones` | Los tres formatos se reconocen por su firma y sus dimensiones se leen de la cabecera | `analizar`, `png`, `jpeg` y `webp` |
| `rechazaSvgHtmlYOtrosFormatosAunqueDigan_ser_imagen` | SVG, HTML y otros dan `415`, aunque el nombre o el tipo digan «imagen» | `analizar` y los detectores |
| `rechazaVacioDemasiadoGrandeYDimensionesExcesivas` | Vacío `400`, más de 512 KiB `413`, más de 2048 px `422` | `analizar` |
| `rechazaCabecerasTruncadasOCorruptas` | Las cabeceras truncadas dan `400`, nunca `500` | `png`, `jpeg` y `webp` |
| `extensionYContentTypeDelClienteNoInfluyen` | El resultado depende solo de los bytes | `analizar` |

### `LogoSanitizadorTest` (105 líneas, 7 pruebas)

| Prueba | Qué demuestra |
|---|---|
| `jpegPierdeExifPeroConservaLaImagenYSusDimensiones` | El JPEG recodificado no contiene EXIF y mantiene el ancho y el alto |
| `pngPierdeDatosAnexosTrasIend` | Lo que sigue al trozo `IEND` desaparece |
| `webpPierdeExifXmpYDatosPosterioresAlRiff` | Se descartan los trozos EXIF y XMP y los datos posteriores al RIFF declarado |
| `rechazaImagenesQueSoloTienenCabeceraValidaOCorrupta` | Una cabecera válida con un cuerpo corrupto da `400` al decodificar |
| `webpConLienzoDistintoDeLaImagenOConDimensionesExcesivasSeRechaza` | El lienzo VP8X debe coincidir con la imagen; más de 2048 px se rechaza |
| `webpSinTrozoDeImagenOConTrozoTruncadoSeRechaza` | Sin VP8 o VP8L, o con un trozo truncado, `400` |
| `rechazaWebpAnimadoOSinImagen` | `ANIM`, `ANMF` o la bandera de animación dan `415` |

### `LogoAlmacenTest` (26 líneas, 2 pruebas)

| Prueba | Qué demuestra |
|---|---|
| `rechazaDirectorioRelativoPeroNoElVacio` | Vacío: almacenamiento deshabilitado (sin error). Relativo: `IllegalStateException` |
| `rechazaDirectoriosDentroDelRepositorioOBajoCarpetasPublicas` | `AlmacenPrivado` rechaza el repositorio y las carpetas `static`, `public`, `www`… |

### `ImagenesPrueba` (103 líneas, 0 pruebas)

Utilidad que genera imágenes sintéticas para las pruebas: PNG, JPEG y WebP mínimos, con metadatos o datos anexos. No es una prueba.

## 2. Integración: `OrganizacionIT` (329 líneas, 15 pruebas, extiende `IntegracionBase`)

**Preparación:**
- crea un directorio temporal (`Files.createTempDirectory("incidesec-logos-it-")`) y lo inyecta con `@DynamicPropertySource` en `incidesec.organizacion.logo-directorio`;
- usa la base `Incidesec_test` (guardas `GuardiaBdPruebas` y `PerfilTestGuard`);
- cuenta los eventos en `eventos_auditoria` con `JdbcTemplate`.

| # | Prueba | Qué demuestra | Flujo (`../03_FLUJOS_COMPLETOS.md`) |
|---:|---|---|---|
| 1 | `sinTokenDa401` | Sin sesión, `401` | Todos |
| 2 | `sinFilaDevuelveValoresDeLaPlataformaYElNombreDeLaOrganizacionAunSinPermisos` | Valores por defecto, `personalizada=false`, nombre real; lectura sin permisos | F-01 |
| 3 | `actualizarExigePermisoYNoLoOtorgaALosLectores` | `PUT` sin `ORGANIZACION_CONFIGURAR` da `403` | F-02 |
| 4 | `adminAutorizadoActualizaYQuedaAuditadoConElUsuario` | Escritura, `actualizada_por` y evento `CONFIGURACION_ORGANIZACION_ACTUALIZADA` | F-02 |
| 5 | `nombreVisibleVacioVuelveAlNombreDeLaOrganizacion` | Nombre vacío devuelve `null` y se muestra el nombre real | F-02 |
| 6 | `conservaPreferenciasExistentesComoElMfa` | El `PUT` no borra `preferencias`, que no está mapeada | F-02 |
| 7 | `rechazaValoresInvalidosSinTocarLaConfiguracion` | Colores, modo, idioma, zona y nombre inválidos dan `400` y la fila no cambia | F-02 |
| 8 | `elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra` | Un `organizacionId` en el cuerpo se ignora; aislamiento entre dos organizaciones | F-02 |
| 9 | `corsPermiteDeleteParaQuitarElLogoDesdeElOrigenConfigurado` | El *preflight* CORS admite `DELETE` | F-05 |
| 10 | `filaConRutaSinHashNoRompeLaLecturaYNoSeSirve` | Datos incompletos dan `tieneLogo=false` y `404` | F-04 |
| 11 | `subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas` | Ciclo completo; el reemplazo borra el anterior; auditoría; la respuesta no contiene la ruta | F-03, F-04 y F-05 |
| 12 | `elLogoGuardadoNoConservaExifNiDatosAnexos` | Lo que se sirve está saneado | F-03 |
| 13 | `rechazaSvgHtmlDisfrazadosVaciosYDemasiadoGrandes` | `415`, `400` y `413` en la subida | F-03 |
| 14 | `unaOrganizacionNoVeNiHeredaElLogoDeOtra` | Aislamiento del logotipo | F-04 |
| 15 | `rutaManipuladaOArchivoAlteradoNoSeSirven` | Una ruta alterada en la BD o un archivo modificado en el disco dan `500` | F-04 |

## 3. Cobertura de pruebas frente a cobertura documental

- **Cobertura documental:** 78 de 78 métodos explicados (`../06_INDICE_METODOS_Y_COBERTURA.md`).
- **Cobertura de pruebas:** no se mide con una herramienta (no hay JaCoCo aprobado). Por revisión:
  - **sin prueba directa:** `alTerminarTransaccion` con `STATUS_UNKNOWN`; el fallo de `Files.move` con `ATOMIC_MOVE`; el `log.warn` de `borrar`; y el 404 transitorio de una lectura concurrente con un reemplazo (H-ORG-09);
  - **sin prueba de carga:** muchas subidas concurrentes de imágenes de 2048 × 2048 (H-ORG-10).
- **Exactitud técnica:** cada afirmación de `ARCHIVOS/` se contrastó con el código el 2026-11-24. Lo que no se pudo comprobar está marcado como POR_VERIFICAR.

## 4. Cómo ejecutarlas (no ejecutado en esta tarea)

Desde `backend/`:

```powershell
mvn -B -ntp test "-Dtest=LogoValidadorTest,LogoSanitizadorTest,LogoAlmacenTest"
```
Unitarias: no necesitan PostgreSQL.

```powershell
mvn -B -ntp verify -Pintegracion "-Dit.test=OrganizacionIT"
```
Integración: exige `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER` y `INCIDESEC_TEST_DB_PASSWORD`, y `Incidesec_test`.

- El nombre de la propiedad de Failsafe para filtrar (`it.test`) es el estándar del complemento. Queda POR_VERIFICAR contra el perfil `integracion` del `pom` del backend.
- **Nunca** apuntar las pruebas a `incidesec_dev` (`CLAUDE.md`).
