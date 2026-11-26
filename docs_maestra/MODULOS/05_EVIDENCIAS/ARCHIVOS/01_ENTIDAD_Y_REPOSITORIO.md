# 05_EVIDENCIAS — `Evidencia` y `EvidenciaRepository`

> Código: `backend/src/main/java/com/incidesec/backend/evidencias/entidad/Evidencia.java` (93 líneas) y `.../repositorio/EvidenciaRepository.java` (17 líneas). Verificado el 2026-11-25 en `main` (`2709d22`) y con `javap -p` sobre `backend/target/classes` (clases del 2026-11-17 20:48, más recientes que las fuentes del 2026-11-09; último commit del paquete: `f885f93`).
>
> Plantilla por método: **A** identificación, **B** propósito, **C** entradas, **D** ejecución paso a paso, **E** dependencias (quién llama y a quién llama), **F** salida y efectos, **G** ejemplo, **H** justificación, **I** pruebas, **J** defensa. Conceptos nuevos: tabla 0.4 y `../07_CONCEPTOS_CLAVE.md`.

## 0. Los archivos

### 0.1 Dónde viven y por qué

- **Rutas:** paquetes `com.incidesec.backend.evidencias.entidad` y `com.incidesec.backend.evidencias.repositorio`.
- **Por qué esas carpetas:** `CLAUDE.md` («Arquitectura») pone `repositorio` y `entidad` para JPA/JDBC; las entidades **nunca salen por la API** (por eso existe `EvidenciaResponse`).
- **Problema que resuelven:** guardar y leer la **fila de metadatos** de una evidencia (nombre, tipo, tamaño, SHA-256, estado, retención) sin manejar el archivo. El archivo vive en disco (`02_ALMACEN.md`).
- **Quién los llama:** solo `EvidenciaService` (`evidencias.saveAndFlush`, `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc`, `findByIdAndOrganizacionIdAndIncidenteId`). Verificado con `Grep` de `incidesec.backend.evidencias` sobre `backend/src`: ningún otro paquete importa estas clases. El módulo `ia` lee la tabla con SQL propio (`IaRepositorio.java:85-91`, H-EVI-12).
- **A quién llaman:** la entidad a nadie; el repositorio a Hibernate/Spring Data JPA (generado en tiempo de ejecución).
- **Datos que tocan:** tabla `evidencias` (`06_SQL_Y_CONFIGURACION.md`).
- **Controles de seguridad:**
  - toda consulta del repositorio lleva `organizacionId` e `incidenteId` en el **nombre del método derivado**: el aislamiento no depende de que el servicio «se acuerde» (Javadoc, línea 11);
  - `ruta_privada` tiene getter, pero **ningún DTO la copia** (`EvidenciaResponse`, `05_CONTROLADOR_Y_DTOS.md`);
  - casi todas las columnas son `updatable = false`: solo `estado` y `retencion_hasta` cambian tras el alta (Javadoc, líneas 16-21).

### 0.2 Imports y anotaciones de `Evidencia` (líneas 1–24)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3 | `java.time.Instant` | Instante UTC. Tipo de `creadaAt` y `retencionHasta` |
| 4 | `java.util.UUID` | Identificadores (`id`, organización, incidente, usuario) |
| 6 | `org.hibernate.annotations.JdbcTypeCode` | Anotación de Hibernate para fijar el tipo JDBC de una columna |
| 7 | `org.hibernate.type.SqlTypes` | Constantes de tipos SQL; se usa `SqlTypes.CHAR` (línea 51) |
| 9–14 | `Column`, `Entity`, `GeneratedValue`, `GenerationType`, `Id`, `Table` | Anotaciones **JPA** (`jakarta.persistence`) |
| 16–21 | Javadoc | «METADATOS de un archivo almacenado en disco privado… Una evidencia ES un archivo: las señales externas (correo, Wazuh) viven en `senales` / `incidente_senal`» |
| 22 | `@Entity` | Marca la clase como **entidad JPA**: Hibernate la mapea a una tabla |
| 23 | `@Table(name = "evidencias")` | Nombre exacto de la tabla (V1). Con `ddl-auto=validate` Hibernate comprueba que las columnas existan, **sin crearlas** |
| 24 | `public class Evidencia` | Clase concreta, sin herencia |

### 0.3 Campos y su correspondencia con la tabla (líneas 26–62)

| Líneas | Campo Java | Columna (`06_SQL…`) | Anotación y motivo |
|---|---|---|---|
| 26–28 | `UUID id` | `id UUID PRIMARY KEY DEFAULT gen_random_uuid()` | `@Id` + `@GeneratedValue(strategy = UUID)`: **Hibernate** genera el UUID en Java; el `DEFAULT` de la base queda sin uso |
| 30–31 | `UUID organizacionId` | `organizacion_id UUID NOT NULL` | `nullable = false, updatable = false` |
| 33–34 | `UUID incidenteId` | `incidente_id UUID NOT NULL` | ídem. La FK compuesta `(organizacion_id, incidente_id)` la impone PostgreSQL |
| 36–37 | `UUID subidaPor` | `subida_por UUID NOT NULL` | ídem. FK compuesta `(organizacion_id, subida_por)` |
| 39–40 | `String nombreOriginal` | `nombre_original VARCHAR(255) NOT NULL` | `length = 255`. El valor ya pasó por `EvidenciaValidador.nombreSeguro` |
| 42–43 | `String rutaPrivada` | `ruta_privada TEXT NOT NULL CHECK (btrim(...) <> '')` | `columnDefinition = "text"`. Ruta **relativa** `{org}/{inc}/{uuid}.dat` |
| 45–46 | `String mime` | `mime VARCHAR(120)` (nulo permitido) | `length = 120, updatable = false`. Tipo **detectado** por contenido |
| 48–49 | `long tamanoBytes` | `tamano_bytes BIGINT NOT NULL CHECK (>= 0)` | tipo primitivo `long`: nunca nulo |
| 51–53 | `String sha256` | `sha256 CHAR(64) NOT NULL CHECK (~ '^[0-9a-fA-F]{64}$')` | `@JdbcTypeCode(SqlTypes.CHAR)` + `columnDefinition = "char(64)"`: Hibernate trata el valor como `CHAR` y no como `VARCHAR` |
| 55–56 | `String estado = "VIGENTE"` | `estado VARCHAR(30) NOT NULL DEFAULT 'VIGENTE'` + `CHECK IN (VIGENTE, RETENIDA, ARCHIVADA)` | **Sí es modificable** (sin `updatable = false`) |
| 58–59 | `Instant creadaAt = Instant.now()` | `creada_at TIMESTAMPTZ NOT NULL DEFAULT now()` | La fecha la pone **Java** al construir; el `DEFAULT now()` queda sin uso |
| 61–62 | `Instant retencionHasta` | `retencion_hasta TIMESTAMPTZ` (nulo) | **Modificable**; `CHECK (retencion_hasta IS NULL OR retencion_hasta >= creada_at)` |

### 0.4 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **Entidad JPA** | Una clase Java que representa una fila de una tabla | Clase anotada `@Entity` que **Hibernate** (implementación de JPA) persiste y recarga | `Evidencia` ↔ `evidencias`. No sale por la API |
| **Metadatos** | Datos que describen un archivo, no el archivo | Fila con nombre, tipo, tamaño, huella, estado y ruta | La base guarda los metadatos; los bytes van a disco |
| **`updatable = false`** | «Este campo no se actualiza» | Hibernate omite la columna en los `UPDATE` que genera | Garantiza en la capa JPA que solo cambian `estado` y `retencionHasta` (no es un trigger: H-EVI-04) |
| **Repositorio Spring Data** | Una interfaz que se convierte sola en acceso a datos | Interfaz que extiende `JpaRepository`; Spring genera la implementación y deduce el SQL del **nombre del método** | `EvidenciaRepository` (2 consultas derivadas) |
| **Consulta derivada** | La consulta se escribe en el nombre del método | `findBy<Campo>And<Campo>OrderBy<Campo>Desc` se traduce a `WHERE … AND … ORDER BY … DESC` | Hace imposible olvidar el filtro por organización |
| **Aislamiento por organización** | Cada empresa solo ve lo suyo | Toda consulta incluye `organizacion_id` tomado de la sesión | Aquí, en el nombre del método y en las FK compuestas |

## 1. `protected Evidencia()` (líneas 64–65)

- **A.** Constructor sin argumentos, `protected`, cuerpo vacío.
- **B.** Lo exige JPA: Hibernate crea instancias por reflexión al leer filas y luego asigna los campos.
- **C.** Ninguna.
- **D.** No hace nada; los campos quedan con sus valores iniciales (`estado = "VIGENTE"`, `creadaAt = Instant.now()` hasta que Hibernate los sobrescribe con los de la fila).
- **E.** Lo llama Hibernate al cargar (`findBy…`). No lo llama código de la aplicación (es `protected`).
- **F.** Instancia vacía.
- **G.** No aplica.
- **H.** `protected` impide que el resto del código cree evidencias sin ruta, tamaño ni huella.
- **I.** Indirecta: cada lectura de `EvidenciasIT` (`listar`, `obtener`, `descargar`).
- **J.** «¿Por qué `protected`?» Porque JPA lo permite y así solo el constructor completo sirve para crear.

## 2. `public Evidencia(UUID organizacionId, UUID incidenteId, UUID subidaPor, String nombreOriginal, String rutaPrivada, String mime, long tamanoBytes, String sha256)` (líneas 67–77)

- **A.** Constructor público de 8 parámetros.
- **B.** Crear una evidencia **nueva** con todos sus datos obligatorios de una vez.
- **C.** Organización, incidente y usuario (del servidor, nunca del cliente), nombre ya saneado, ruta relativa generada por el almacén, mime detectado, tamaño real (`datos.length`) y SHA-256 calculado por el servidor.
- **D.** Asigna los ocho campos. No valida nada; `id`, `estado` y `creadaAt` quedan con su valor inicial; `retencionHasta` en `null`.
- **E.** Solo `EvidenciaService.registrar` (línea 81). No llama a nadie.
- **F.** Entidad sin `id` (lo asigna Hibernate al persistir).
- **G.** `new Evidencia(org, inc, usuario, "captura.pdf", "org/inc/uuid.dat", "application/pdf", 31, "ab12…")`.
- **H.** Sin setters de los campos de custodia: tras construir no se pueden cambiar desde Java.
- **I.** `EvidenciasIT.registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria` (comprueba columnas con SQL).
- **J.** «¿Dónde se validan los datos?» No aquí: el validador y el servicio actúan antes; la base repite las reglas con `CHECK`.

## 3. Getters y setters (líneas 79–92)

Son 14 métodos de una línea. Cada uno tiene su sección A–J mínima porque son parte del contrato de la entidad.

| # | Línea | Método | B. Propósito (D. = `return campo` salvo indicación) | E. Quién lo usa |
|--:|---:|---|---|---|
| 3.1 | 79 | `UUID getId()` | Identificador de la evidencia | `EvidenciaService.respuesta` y los mensajes de historial/auditoría de `registrar` (`e.getId()`) |
| 3.2 | 80 | `UUID getOrganizacionId()` | Organización dueña | Sin llamadores en el código de producción (`Grep`): el filtro ya está en la consulta |
| 3.3 | 81 | `UUID getIncidenteId()` | Incidente | `respuesta` |
| 3.4 | 82 | `UUID getSubidaPor()` | Usuario que subió | `respuesta` (también busca su nombre) |
| 3.5 | 83 | `String getNombreOriginal()` | Nombre saneado | `respuesta`; `descargar` (nombre del adjunto) |
| 3.6 | 84 | `String getRutaPrivada()` | Ruta relativa en el almacén | `descargar` (`almacen.leer`). **Nunca** se copia a un DTO |
| 3.7 | 85 | `String getMime()` | Tipo detectado | `respuesta` |
| 3.8 | 86 | `long getTamanoBytes()` | Tamaño registrado | `respuesta`; `descargar` (comprobación de integridad) |
| 3.9 | 87 | `String getSha256()` | Huella registrada | `respuesta`; `descargar` (comparación y cabecera) |
| 3.10 | 88 | `String getEstado()` | Estado de conservación | `cambiarEstado`; `respuesta` |
| 3.11 | 89 | `void setEstado(String)` | **Cambia** el estado. D.: `this.estado = estado`, sin validar | `cambiarEstado` (línea 134) |
| 3.12 | 90 | `Instant getCreadaAt()` | Fecha de alta | `respuesta` |
| 3.13 | 91 | `Instant getRetencionHasta()` | Fecha límite de retención | `cambiarEstado` (comparación); `respuesta` |
| 3.14 | 92 | `void setRetencionHasta(Instant)` | **Cambia** la retención. D.: `this.retencionHasta = retencionHasta` | `cambiarEstado` (línea 135) |

- **C.** Los getters no reciben parámetros; los setters reciben el valor nuevo. **F.** Valor o `void`; el cambio se persiste al terminar la transacción (`saveAndFlush`, **flush** = enviar los cambios pendientes a la base).
- **G.** `e.setEstado("ARCHIVADA")`.
- **H.** Solo hay setters de los dos campos modificables: el diseño de «solo estado y retención cambian» queda visible en la API de la clase.
- **I.** `EvidenciasIT.cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria` (setters); el resto, de forma indirecta en todas las lecturas.
- **J.** «¿Por qué `setEstado` no valida?» La validación vive en `EvidenciaService.cambiarEstado`, en el DTO (`@Pattern`) y en el `CHECK` de la base: tres capas.

## 4. `EvidenciaRepository` (interfaz, líneas 11–17)

Anotaciones e imports: `List`, `Optional`, `UUID` (líneas 3–5); `JpaRepository` (línea 7, de Spring Data JPA); `Evidencia` (línea 9). Línea 11: Javadoc «Toda consulta lleva organizacion_id e incidente_id». Línea 12: `public interface EvidenciaRepository extends JpaRepository<Evidencia, UUID>` — hereda `save`, `saveAndFlush`, `findById`, `findAll`, `delete`… (`javap` solo muestra los 2 métodos propios; los heredados no se cuentan).

### 4.1 `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(UUID organizacionId, UUID incidenteId)` (línea 14)

- **A.** `List<Evidencia> findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(UUID, UUID)`.
- **B.** Listar las evidencias de un incidente, la más reciente primero.
- **C.** Organización de la sesión e incidente de la URL.
- **D.** Spring Data lo traduce a `WHERE organizacion_id = ? AND incidente_id = ? ORDER BY creada_at DESC` (el nombre de cada parte es una propiedad de `Evidencia`). El índice `ix_evidencias_incidente (organizacion_id, incidente_id, creada_at DESC)` coincide exactamente con esta consulta.
- **E.** Lo llama `EvidenciaService.listar` (línea 93). Llama a Hibernate/JDBC.
- **F.** Lista (posible vacía); sin paginación (H-EVI-01).
- **G.** Incidente con 2 archivos: devuelve el último subido primero.
- **H.** El orden y el aislamiento van en el nombre; no hay SQL a mano.
- **I.** `EvidenciasIT.registraEvidenciaAsociadaAlIncidenteConHash…` (lista de 1), `unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` (lista vacía para otra organización).
- **J.** «¿Y si olvidan el filtro de organización?» No pueden: el método no existe sin él. `findAll` sí existe (heredado), pero el servicio no lo usa.

### 4.2 `findByIdAndOrganizacionIdAndIncidenteId(UUID id, UUID organizacionId, UUID incidenteId)` (línea 16)

- **A.** `Optional<Evidencia> findByIdAndOrganizacionIdAndIncidenteId(UUID, UUID, UUID)`.
- **B.** Buscar **una** evidencia exigiendo que sea de la organización y del incidente de la URL.
- **C.** `id` de la URL, organización de la sesión, incidente de la URL.
- **D.** `WHERE id = ? AND organizacion_id = ? AND incidente_id = ?`.
- **E.** Lo llama `EvidenciaService.evidencia` (línea 148), usado por `obtener`, `descargar` y `cambiarEstado`.
- **F.** `Optional` vacío si no coincide; el servicio lo convierte en `404 NO_ENCONTRADO` («Evidencia no encontrado.»).
- **G.** Evidencia de A pedida con el incidente B de la misma organización: vacío → 404.
- **H.** Una evidencia de otra organización **o de otro incidente** es indistinguible de una inexistente.
- **I.** `unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` (cuatro variantes de 404).
- **J.** «¿Por qué se filtra también por incidente si el `id` es único?» Para que la URL sea coherente y no se alcance una evidencia por el incidente equivocado (`EvidenciasIT` línea 191).

**Métodos explícitos de estos archivos: 18** = 16 de `Evidencia` (2 constructores + 14 getters/setters) + 2 del repositorio.

## Cómo explicarlo en voz alta (1 minuto)

«`Evidencia` es la fila de la tabla `evidencias`: guarda solo los metadatos —quién, cuándo, nombre, tipo, tamaño, huella, estado y ruta relativa—, no el archivo. Casi todos sus campos no se pueden actualizar desde Java; solo cambian el estado y la fecha de retención. El repositorio tiene dos consultas y las dos llevan organización e incidente en el nombre del método, así que es imposible olvidar el filtro de organización. La ruta privada tiene getter, pero ningún DTO la copia, por eso nunca sale por la API.»

## Preguntas difíciles

1. *¿Qué impide cambiar el hash de una evidencia?* En Java, que no hay setter y la columna es `updatable = false`; en la base **no hay trigger**, así que un `UPDATE` directo por SQL sí podría (H-EVI-04).
2. *¿Quién genera el `id` y la fecha?* Hibernate genera el UUID y Java pone `Instant.now()`; los `DEFAULT` de la tabla no se usan desde la aplicación.
3. *¿Por qué `findByIdAndOrganizacionIdAndIncidenteId` y no `findById`?* Con `findById` bastaría saber un UUID ajeno para leerlo; con los tres criterios, lo ajeno es indistinguible de lo inexistente (404).
4. *¿Hay paginación?* No: la lista devuelve todo (H-EVI-01).

## Errores conceptuales a evitar

- Decir que la entidad contiene el archivo.
- Decir que la inmutabilidad de metadatos la garantiza la base de datos.
- Decir que `findAll` se usa: existe por herencia pero el servicio no lo llama.
