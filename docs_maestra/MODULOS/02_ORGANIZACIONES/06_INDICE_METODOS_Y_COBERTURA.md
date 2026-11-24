# 02_ORGANIZACIONES — Índice de métodos y cobertura documental

> Creado el 2026-11-24 sobre `main` en `24fb61d`. El inventario se verificó con `javap -p` sobre `backend/target/classes` (compilado el 2026-11-17; las fuentes del paquete no cambian desde `12db6ee`, 2026-11-09) y contra el código fuente.
>
> **Criterio:** `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales comparten una sección y un A–J común, y cada uno tiene su fila. Criterio de recuento: `01_INVENTARIO_Y_RESPONSABILIDADES.md` §1.

## 1. Totales

| Medida | Total | Explicado completo | Cobertura documental |
|---|---:|---:|---:|
| Archivos de producción | 9 | 9 | 100 % |
| Tipos (clases, interfaces, records, anidados y anónima) | 14 | 14 | 100 % |
| Métodos y constructores explícitos | 78 | 78 | 100 % |
| Archivos de prueba | 5 | 5 (A–J común por archivo) | 100 % |
| Pruebas `@Test` | 29 | 29 (descritas una por una) | 100 % |
| Flujos de punta a punta | 7 (F-01 a F-07) | 7 | 100 % |

**Fórmula:** cobertura = elementos completamente documentados / elementos totales × 100 = 78 / 78 × 100 = **100 %** de métodos y constructores. No hay elementos parciales.

**Lo que esta cifra NO significa:**
- **No** es cobertura de pruebas: no se midió con ninguna herramienta (`ARCHIVOS/06_PRUEBAS.md` §3).
- **No** certifica una ejecución nueva: las pruebas no se ejecutaron en esta tarea.
- **Exactitud técnica:** cada afirmación se contrastó con el código. Los puntos no comprobables están marcados como POR_VERIFICAR:
  - la cláusula SQL exacta de `bloquear`;
  - el orden observable entre `400` y `403` en el `PUT`;
  - la propiedad de Failsafe para filtrar.

## 2. Tipos (14)

| # | Tipo | Archivo | Línea | Estado | Documento |
|---:|---|---|---:|---|---|
| 1 | `class ConfiguracionOrganizacion` (`@Entity`) | `entidad/ConfiguracionOrganizacion.java` | 20 | EXPLICADO_COMPLETO | `ARCHIVOS/01_ENTIDAD_Y_REPOSITORIO.md` §1.0 |
| 2 | `interface ConfiguracionOrganizacionRepository` | `repositorio/…Repository.java` | 10 | EXPLICADO_COMPLETO | `ARCHIVOS/01` §2.0 |
| 3 | `final class OrganizacionDtos` | `web/dto/OrganizacionDtos.java` | 9 | EXPLICADO_COMPLETO | `ARCHIVOS/02_DTOS_Y_CONTROLADOR.md` §1.0 |
| 4 | `record ConfiguracionResponse` | ídem | 18 | EXPLICADO_COMPLETO | `ARCHIVOS/02` §1.1 |
| 5 | `record ActualizarConfiguracionRequest` | ídem | 23 | EXPLICADO_COMPLETO | `ARCHIVOS/02` §1.2 |
| 6 | `class OrganizacionController` (`@RestController`) | `web/OrganizacionController.java` | 38 | EXPLICADO_COMPLETO | `ARCHIVOS/02` §2.0 |
| 7 | `class ConfiguracionOrganizacionService` (`@Service`) | `servicio/ConfiguracionOrganizacionService.java` | 36 | EXPLICADO_COMPLETO | `ARCHIVOS/03_SERVICIO_CONFIGURACION.md` §0 |
| 8 | `record ConfiguracionOrganizacionService.Logo` | ídem | 40 | EXPLICADO_COMPLETO | `ARCHIVOS/03` §0.1 |
| 9 | `ConfiguracionOrganizacionService$1` (anónima, `TransactionSynchronization`) | ídem | 192 | EXPLICADO_COMPLETO | `ARCHIVOS/03` §9 |
| 10 | `class LogoAlmacen` (`@Component`) | `servicio/LogoAlmacen.java` | 27 | EXPLICADO_COMPLETO | `ARCHIVOS/04_ALMACENAMIENTO.md` §1.0 |
| 11 | `final class AlmacenPrivado` | `servicio/AlmacenPrivado.java` | 8 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §2.0 |
| 12 | `final class LogoValidador` | `servicio/LogoValidador.java` | 13 | EXPLICADO_COMPLETO | `ARCHIVOS/05_VALIDADOR_Y_SANITIZADOR.md` §1.0 |
| 13 | `record LogoValidador.Imagen` | ídem | 18 | EXPLICADO_COMPLETO | `ARCHIVOS/05` §1.0 |
| 14 | `final class LogoSanitizador` (con bloque `static`, líneas 30–32) | `servicio/LogoSanitizador.java` | 28 | EXPLICADO_COMPLETO | `ARCHIVOS/05` §2.0 |

## 3. Métodos y constructores (78)

### 3.1 `ConfiguracionOrganizacion` (23)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 1 | 62 | CONSTRUCTOR | `protected ConfiguracionOrganizacion()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/01` §1.2 |
| 2 | 65 | CONSTRUCTOR | `public ConfiguracionOrganizacion(UUID)` | EXPLICADO_COMPLETO | §1.3 |
| 3 | 69 | METODO | `getOrganizacionId()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 4 | 70 | METODO | `getNombreVisible()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 5 | 71 | METODO | `setNombreVisible(String)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 6 | 72 | METODO | `getColorPrimario()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 7 | 73 | METODO | `setColorPrimario(String)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 8 | 74 | METODO | `getColorSecundario()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 9 | 75 | METODO | `setColorSecundario(String)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 10 | 76 | METODO | `getModoInterfaz()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 11 | 77 | METODO | `setModoInterfaz(String)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 12 | 78 | METODO | `getLogoRutaPrivada()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 13 | 79 | METODO | `getLogoMime()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 14 | 80 | METODO | `getLogoSha256()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 15 | 81 | METODO | `getIdioma()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 16 | 82 | METODO | `setIdioma(String)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 17 | 83 | METODO | `getZonaHoraria()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 18 | 84 | METODO | `setZonaHoraria(String)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 19 | 85 | METODO | `getActualizadaPor()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 20 | 86 | METODO | `setActualizadaPor(UUID)` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 21 | 88 | METODO | `tieneLogo()` | EXPLICADO_COMPLETO | §1.5 |
| 22 | 92 | METODO | `asignarLogo(String, String, String)` | EXPLICADO_COMPLETO | §1.6 |
| 23 | 98 | METODO | `quitarLogo()` | EXPLICADO_COMPLETO (trivial) | §1.7 |

### 3.2 `ConfiguracionOrganizacionRepository` (0 declarados)

Los métodos heredados que se usan (`findById` y `saveAndFlush`) se explican en `ARCHIVOS/01` §2.0. No cuentan.

### 3.3 `OrganizacionDtos` (1)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 24 | 11 | CONSTRUCTOR | `private OrganizacionDtos()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/02` §1.0 |

### 3.4 `OrganizacionController` (6)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 25 | 42 | CONSTRUCTOR | `OrganizacionController(ConfiguracionOrganizacionService)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/02` §2.1 |
| 26 | 47 | METODO | `obtener(UsuarioAutenticado)`: `GET /configuracion` | EXPLICADO_COMPLETO | §2.2 |
| 27 | 53 | METODO | `actualizar(UsuarioAutenticado, ActualizarConfiguracionRequest)`: `PUT /configuracion` | EXPLICADO_COMPLETO | §2.3 |
| 28 | 59 | METODO | `logo(UsuarioAutenticado)`: `GET /logo` | EXPLICADO_COMPLETO | §2.4 |
| 29 | 72 | METODO | `subirLogo(UsuarioAutenticado, MultipartFile)`: `POST /logo` | EXPLICADO_COMPLETO | §2.5 |
| 30 | 86 | METODO | `quitarLogo(UsuarioAutenticado)`: `DELETE /logo` | EXPLICADO_COMPLETO | §2.6 |

### 3.5 `ConfiguracionOrganizacionService` y su clase anónima (11)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 31 | 48 | CONSTRUCTOR | `ConfiguracionOrganizacionService(repo, organizaciones, auditoria, almacen)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/03` §0.2 |
| 32 | 57 | METODO | `obtener(UsuarioAutenticado)` | EXPLICADO_COMPLETO | §1 |
| 33 | 63 | METODO | `actualizar(UsuarioAutenticado, ActualizarConfiguracionRequest)` | EXPLICADO_COMPLETO | §2 |
| 34 | 101 | METODO | `subirLogo(UsuarioAutenticado, byte[])` | EXPLICADO_COMPLETO | §3 |
| 35 | 128 | METODO | `quitarLogo(UsuarioAutenticado)` | EXPLICADO_COMPLETO | §4 |
| 36 | 146 | METODO | `leerLogo(UsuarioAutenticado)` | EXPLICADO_COMPLETO | §5 |
| 37 | 160 | METODO | `respuesta(UUID, ConfiguracionOrganizacion)` | EXPLICADO_COMPLETO | §6 |
| 38 | 172 | METODO | `normalizarNombre(String)` | EXPLICADO_COMPLETO | §7 |
| 39 | 183 | METODO | `sha256(byte[])` | EXPLICADO_COMPLETO (trivial) | §8 |
| 40 | 191 | METODO | `alTerminarTransaccion(IntConsumer)` | EXPLICADO_COMPLETO | §9 |
| 41 | 194 | METODO | `$1.afterCompletion(int)` | EXPLICADO_COMPLETO | §9 |

Las 6 lambdas sintéticas (`lambda$subirLogo$0/$1`, `lambda$quitarLogo$2`, `lambda$respuesta$3/$4` y `lambda$normalizarNombre$5`) se explican en §3, §4, §6 y §7. No cuentan.

### 3.6 `LogoAlmacen` (9)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 42 | 34 | CONSTRUCTOR | `LogoAlmacen(String directorio)` | EXPLICADO_COMPLETO | `ARCHIVOS/04` §1.1 |
| 43 | 43 | METODO | `validarBase(String)` | EXPLICADO_COMPLETO | §1.2 |
| 44 | 51 | METODO | `configurado()` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| 45 | 56 | METODO | `guardar(UUID, byte[], String)` | EXPLICADO_COMPLETO | §1.4 |
| 46 | 86 | METODO | `leer(UUID, String)` | EXPLICADO_COMPLETO | §1.5 |
| 47 | 98 | METODO | `borrar(UUID, String)` | EXPLICADO_COMPLETO | §1.6 |
| 48 | 107 | METODO | `directorioDe(UUID)` | EXPLICADO_COMPLETO (trivial) | §1.7 |
| 49 | 112 | METODO | `resolver(UUID, String)` | EXPLICADO_COMPLETO | §1.8 |
| 50 | 124 | METODO | `exigirConfigurado()` | EXPLICADO_COMPLETO (trivial) | §1.9 |

### 3.7 `AlmacenPrivado` (3)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 51 | 12 | CONSTRUCTOR | `private AlmacenPrivado()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/04` §2.0 |
| 52 | 20 | METODO | `validarFueraDeRepositorioYPublico(Path, String)` | EXPLICADO_COMPLETO | §2.1 |
| 53 | 36 | METODO | `raizGit(Path)` | EXPLICADO_COMPLETO (trivial) | §2.2 |

### 3.8 `LogoValidador` (15)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 54 | 21 | CONSTRUCTOR | `private LogoValidador()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/05` §1.0 |
| 55 | 24 | METODO | `analizar(byte[])` | EXPLICADO_COMPLETO | §1.1 |
| 56 | 40 | METODO | `invalido(String)` | EXPLICADO_COMPLETO (trivial) | §1.2 |
| 57 | 44 | METODO | `u8(byte[], int)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| 58 | 45 | METODO | `u16be(byte[], int)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| 59 | 46 | METODO | `u16le(byte[], int)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| 60 | 47 | METODO | `u24le(byte[], int)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| 61 | 49 | METODO | `ascii(byte[], int, String)` | EXPLICADO_COMPLETO (trivial) | §1.3 |
| 62 | 55 | METODO | `esPng(byte[])` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 63 | 59 | METODO | `esJpeg(byte[])` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 64 | 63 | METODO | `esWebp(byte[])` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 65 | 67 | METODO | `png(byte[])` | EXPLICADO_COMPLETO | §1.5 |
| 66 | 73 | METODO | `jpeg(byte[])` | EXPLICADO_COMPLETO | §1.6 |
| 67 | 93 | METODO | `webp(byte[])` | EXPLICADO_COMPLETO | §1.7 |
| 68 | 109 | METODO | `clamp(long)` | EXPLICADO_COMPLETO (trivial) | §1.8 |

### 3.9 `LogoSanitizador` (10)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 69 | 34 | CONSTRUCTOR | `private LogoSanitizador()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/05` §2.0 |
| 70 | 37 | METODO | `sanear(byte[], Imagen)` | EXPLICADO_COMPLETO | §2.1 |
| 71 | 51 | METODO | `invalido()` | EXPLICADO_COMPLETO (trivial) | §2.2 |
| 72 | 55 | METODO | `recodificar(byte[], Imagen, String)` | EXPLICADO_COMPLETO | §2.3 |
| 73 | 104 | METODO | `u32le(byte[], int)` | EXPLICADO_COMPLETO (trivial) | §2.4 |
| 74 | 108 | METODO | `cuatro(byte[], int)` | EXPLICADO_COMPLETO (trivial) | §2.4 |
| 75 | 112 | METODO | `limpiarWebp(byte[])` | EXPLICADO_COMPLETO | §2.5 |
| 76 | 167 | METODO | `dimensionesTrozo(byte[], int, int, String)` | EXPLICADO_COMPLETO | §2.6 |
| 77 | 178 | METODO | `escribir(ByteArrayOutputStream, byte[], int, long)` | EXPLICADO_COMPLETO (trivial) | §2.7 |
| 78 | 183 | METODO | `escribir(ByteArrayOutputStream, String, byte[])` | EXPLICADO_COMPLETO (trivial) | §2.7 |

**Recuento:** 23 + 0 + 1 + 6 + 11 + 9 + 3 + 15 + 10 = **78**. Coincide con `javap -p`, una vez quitados los miembros implícitos de los records y las lambdas sintéticas.

## 4. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-24 | Creación del bloque completo: 9 archivos, 14 tipos y 78 métodos `EXPLICADO_COMPLETO`; 29 pruebas descritas; 7 flujos; 11 hallazgos (H-ORG-01 a 11) sin corregir. Sin cambios de código |
