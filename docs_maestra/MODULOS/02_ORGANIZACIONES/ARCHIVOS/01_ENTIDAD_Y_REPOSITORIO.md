# 02_ORGANIZACIONES — Entidad y repositorio

> Código: `backend/src/main/java/com/incidesec/backend/organizaciones/entidad/ConfiguracionOrganizacion.java` (101 líneas) y `repositorio/ConfiguracionOrganizacionRepository.java` (11 líneas). Verificado con `javap -p` el 2026-11-24.

# 1. `ConfiguracionOrganizacion.java`

## 1.0 La clase (líneas 13–101)

- **A. Identificación.**
  - `public class ConfiguracionOrganizacion`, paquete `organizaciones.entidad`.
  - Anotaciones de clase: `@Entity` y `@Table(name = "configuracion_organizacion")`.
  - **23** métodos y constructores explícitos: 2 constructores, 18 accesores y 3 métodos del logotipo.
- **B. Propósito.** Representar en Java **una fila** de `configuracion_organizacion`, que tiene una relación 1:1 con `organizaciones`. Contiene solo las columnas que administra este módulo y los valores por defecto de la plataforma.
- **C. Entradas.** El constructor público recibe el `UUID` de la organización. Los setters reciben cada valor ya validado por el servicio.
- **D. Funcionamiento interno (campos y anotaciones).**

| Campo | Anotaciones | Columna | Valor inicial en Java |
|---|---|---|---|
| `organizacionId` (`UUID`) | `@Id`, `@Column(name="organizacion_id", nullable=false, updatable=false)` | PK y FK a `organizaciones` | — |
| `nombreVisible` | `@Column(length=160)` | `nombre_visible` | `null` |
| `colorPrimario` | `@JdbcTypeCode(SqlTypes.CHAR)`, `@Column(nullable=false, columnDefinition="char(7)", length=7)` | `color_primario` | `COLOR_PRIMARIO_BASE` = `#1769E0` |
| `colorSecundario` | ídem | `color_secundario` | `COLOR_SECUNDARIO_BASE` = `#0FB5CE` |
| `modoInterfaz` | `@Column(nullable=false, length=8)` | `modo_interfaz` | `"CLARO"` |
| `logoRutaPrivada` | `@Column(columnDefinition="text")` | `logo_ruta_privada` | `null` |
| `logoMime` | `@Column(length=120)` | `logo_mime` | `null` |
| `logoSha256` | `@JdbcTypeCode(SqlTypes.CHAR)`, `char(64)` | `logo_sha256` | `null` |
| `idioma` | `@Column(nullable=false, length=15)` | `idioma` | `"es-BO"` |
| `zonaHoraria` | `@Column(nullable=false, length=80)` | `zona_horaria` | `"America/La_Paz"` |
| `actualizadaPor` (`UUID`) | `@Column` | `actualizada_por` | `null` |

  - `@JdbcTypeCode(SqlTypes.CHAR)` hace que Hibernate trate la columna como `CHAR(n)` y no como `VARCHAR`. Sin él, `ddl-auto=validate` fallaría al comparar el tipo de la columna.
  - **No mapeadas a propósito:** `preferencias` (JSONB), `modelo_riesgo_predeterminado_id`, `updated_at` (la mantiene el trigger) y las columnas de V9 `liberacion_correo` y `liberacion_directa_max_puntuacion`.
- **E. Dependencias.**
  - La usan `ConfiguracionOrganizacionService` (crea, lee y modifica) y `ConfiguracionOrganizacionRepository`.
  - `seguridad.PoliticaAutenticacionService.zonaDe` lee `getZonaHoraria()`.
- **F. Salidas y efectos.** Hibernate la convierte en `INSERT` o `UPDATE` al hacer `saveAndFlush`. Al no estar mapeadas, las columnas anteriores no aparecen en esas sentencias.
- **G. Ejemplo.** `new ConfiguracionOrganizacion(org)` y `saveAndFlush` producen una fila con `#1769E0`, `#0FB5CE`, `CLARO`, `es-BO` y `America/La_Paz`. Son los mismos valores que el `DEFAULT` de la columna en SQL, y los mismos que devuelve `respuesta` cuando no hay fila.
- **H. Justificación y alternativas.**
  - Los valores por defecto están **duplicados** en Java, en el SQL y en `ConfiguracionOrganizacionService.respuesta` (literales `"CLARO"`, `"es-BO"`, `"America/La_Paz"`). Es un riesgo de divergencia si alguno cambia (hallazgo H-ORG-07).
  - **Alternativa:** `@DynamicInsert` para dejar que la BD aplique sus `DEFAULT`. No se usa: con los valores en Java, el objeto es coherente antes de guardarse, y la respuesta del primer `PUT` no necesita volver a leer la fila.
  - **No hay `@Version`** (bloqueo optimista). La concurrencia se resuelve con el bloqueo pesimista de la fila de la organización (`OrganizacionRepository.bloquear`) en el servicio.
- **I. Pruebas.** `OrganizacionIT.sinFilaDevuelveValoresDeLaPlataforma…`, `adminAutorizadoActualizaYQuedaAuditadoConElUsuario` y `conservaPreferenciasExistentesComoElMfa`. Esta última comprueba que un `PUT` no borra `preferencias`, que no está mapeada.
- **J. Defensa.** «¿Por qué no se mapea `preferencias`?» Porque este módulo no la administra. Si estuviera mapeada, un `UPDATE` de Hibernate podría escribirla con un valor obsoleto y borrar datos de otro uso.

## 1.1 Constantes `COLOR_PRIMARIO_BASE` y `COLOR_SECUNDARIO_BASE` (líneas 22–23)

`public static final String`, con los valores `#1769E0` y `#0FB5CE`. Las usan el inicializador de los campos y `ConfiguracionOrganizacionService.respuesta`.

## 1.2 `protected ConfiguracionOrganizacion()` (líneas 62–63)

- **A.** Constructor sin argumentos, `protected`.
- **B.** Lo exige JPA: Hibernate instancia la entidad por reflexión al leer una fila.
- **H.** Es `protected` y no `public` para que el código de la aplicación no cree una configuración sin organización.
- **C a G, I y J.** Trivial: no tiene cuerpo.

## 1.3 `public ConfiguracionOrganizacion(UUID organizacionId)` (líneas 65–67)

- **A.** Constructor público.
- **B.** Crear la configuración de una organización concreta. La clave primaria es la organización, así que no hay ningún identificador generado.
- **C.** `organizacionId`, que el servicio toma siempre de `UsuarioAutenticado.organizacionId()`.
- **D.** Asigna el campo. Los demás quedan con sus valores iniciales.
- **E.** Lo llaman `ConfiguracionOrganizacionService.actualizar` (si no había fila) y `subirLogo` (`orElseGet`, lambda `lambda$subirLogo$0`).
- **F.** Un objeto *transient*. Pasa a *managed* con `saveAndFlush`.
- **H.** Como `organizacion_id` tiene `updatable=false`, un error de programación no puede cambiar la organización de una fila ya guardada.
- **I.** `OrganizacionIT.adminAutorizadoActualizaYQuedaAuditadoConElUsuario` (primera escritura: `campos:…,creada`).
- **G y J.** Sin observaciones.

## 1.4 Accesores: 11 getters y 7 setters (líneas 69–86), A–J común

| # | Método | Línea |
|---:|---|---:|
| 1 | `public UUID getOrganizacionId()` | 69 |
| 2 | `public String getNombreVisible()` | 70 |
| 3 | `public void setNombreVisible(String)` | 71 |
| 4 | `public String getColorPrimario()` | 72 |
| 5 | `public void setColorPrimario(String)` | 73 |
| 6 | `public String getColorSecundario()` | 74 |
| 7 | `public void setColorSecundario(String)` | 75 |
| 8 | `public String getModoInterfaz()` | 76 |
| 9 | `public void setModoInterfaz(String)` | 77 |
| 10 | `public String getLogoRutaPrivada()` | 78 |
| 11 | `public String getLogoMime()` | 79 |
| 12 | `public String getLogoSha256()` | 80 |
| 13 | `public String getIdioma()` | 81 |
| 14 | `public void setIdioma(String)` | 82 |
| 15 | `public String getZonaHoraria()` | 83 |
| 16 | `public void setZonaHoraria(String)` | 84 |
| 17 | `public UUID getActualizadaPor()` | 85 |
| 18 | `public void setActualizadaPor(UUID)` | 86 |

- **A.** Públicos, de una línea.
- **B.** Leer o asignar un campo.
- **C.** El setter recibe el valor ya validado.
- **D.** `return campo;` o `this.campo = valor;`. Los setters **no** validan: la validación está en el DTO (`@Pattern` y otras) y en el servicio (zona horaria y nombre).
- **E.** Los usa `ConfiguracionOrganizacionService`. `getZonaHoraria` lo usa además `seguridad.PoliticaAutenticacionService.zonaDe`.
- **F.** Los setters marcan la entidad como modificada: Hibernate genera el `UPDATE` en el *flush*.
- **G.** `c.setColorPrimario("#ABCDEF")` dentro de `actualizar`.
- **H.**
  - **No existen setters del logotipo** (`logoRutaPrivada`, `logoMime` y `logoSha256`). Solo se cambian juntos, con `asignarLogo` y `quitarLogo`, para que nunca quede una ruta sin huella o una huella sin tipo.
  - Tampoco hay setter de `organizacionId`.
- **I.** Cubiertos de forma indirecta por las 15 pruebas de `OrganizacionIT`.
- **J.** «¿Por qué no hay setter de la ruta?» Porque la ruta solo la genera `LogoAlmacen`, y se asigna junto a su tipo y su huella.

## 1.5 `public boolean tieneLogo()` (líneas 88–90)

- **A.** Público.
- **B.** Decidir si la fila tiene un logotipo **utilizable**.
- **D.** `logoRutaPrivada != null && logoSha256 != null && logoMime != null`: exige los **tres** campos.
- **E.** Lo llaman `quitarLogo`, `leerLogo` y `respuesta` del servicio.
- **F.** `true` solo con los tres campos.
- **G.** Una fila con ruta pero sin huella (dato manipulado o de una versión anterior) da `false`: el logotipo no se sirve y `tieneLogo=false` en la respuesta.
- **H.** Falla cerrado: ante datos incompletos, no hay logotipo, en vez de servir bytes sin verificar.
- **I.** `OrganizacionIT.filaConRutaSinHashNoRompeLaLecturaYNoSeSirve`.
- **C y J.** Sin observaciones.

## 1.6 `public void asignarLogo(String rutaRelativa, String mime, String sha256)` (líneas 92–96)

- **A.** Público.
- **B.** Asignar los tres datos del logotipo **a la vez**.
- **C.**
  - `rutaRelativa`: `"{org}/{uuid}.{ext}"`, generada por `LogoAlmacen.guardar`;
  - `mime`: `image/png`, `image/jpeg` o `image/webp`, salido de `LogoValidador`;
  - `sha256`: la huella hexadecimal del archivo **saneado**.
- **D.** Tres asignaciones.
- **E.** Lo llaman `ConfiguracionOrganizacionService.subirLogo` y `quitarLogo` (este último con `null`).
- **F.** Modifica la entidad. El `UPDATE` se emite en el `saveAndFlush`.
- **H.** Es una operación atómica a nivel de objeto, que evita estados mixtos.
- **I.** `OrganizacionIT.subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas`.
- **G y J.** Sin observaciones.

## 1.7 `public void quitarLogo()` (líneas 98–100)

Trivial: `asignarLogo(null, null, null)`. Lo llama `ConfiguracionOrganizacionService.quitarLogo`. Los CHECK de la tabla admiten los tres a `NULL`. Prueba: la misma de §1.6.

# 2. `ConfiguracionOrganizacionRepository.java`

## 2.0 La interfaz (líneas 9–11)

- **A.** `public interface ConfiguracionOrganizacionRepository extends JpaRepository<ConfiguracionOrganizacion, UUID>`. No declara métodos propios.
- **B.** Acceso JPA a la tabla. Spring Data genera la implementación en el arranque.
- **C.** El `UUID` de la organización como clave.
- **D.** Métodos heredados que **sí** se usan:
  - `findById(UUID)`: `SELECT … WHERE organizacion_id = ?`;
  - `saveAndFlush(entidad)`: `persist` o `merge` y `flush` inmediato, para que el `INSERT` o el `UPDATE` ocurran **antes** de la auditoría y los errores de restricción salgan dentro del método.
- **E.** Lo usan `ConfiguracionOrganizacionService` (en todos sus métodos públicos) y `seguridad.PoliticaAutenticacionService.zonaDe` (H-ORG-01).
- **F.** `Optional<ConfiguracionOrganizacion>` y la entidad gestionada. Una violación de un CHECK o de una FK lanza `DataIntegrityViolationException`, que `GlobalExceptionHandler` traduce a `409 CONFLICTO`.
- **G.** `repo.findById(actor.organizacionId())`.
- **H.**
  - **Aislamiento por diseño:** la clave primaria **es** la organización. Si la organización siempre sale de la sesión, no existe ninguna consulta que pueda leer la fila de otra.
  - **Alternativa descartada:** una clave propia más una columna `organizacion_id` con un índice único. Añadiría la posibilidad de buscar por otro identificador y, con ella, el riesgo de una lectura cruzada.
- **I.** `OrganizacionIT.elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra`.
- **J.** «¿Dónde está el filtro por organización?» En la propia clave: `findById(org)`, con `org` siempre tomado del principal.
