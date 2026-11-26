# 05_EVIDENCIAS — Tabla `evidencias` (V1) y configuración

> Código: `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` líneas 327–348 y `backend/src/main/resources/application.properties` líneas 92–99. Verificado el 2026-11-25 en `main` (`2709d22`). Solo lectura de archivos: **no se ejecutó SQL ni se consultó la base**.
>
> `CLAUDE.md`: Esquema Académico 1.0 congelado; no se inventan columnas. Esta tabla es de V1; ninguna migración posterior (`V2*`–`V9*`, `backend/sql/propuestas/`) la menciona (`Grep` de `evidencias` en `db/migration/V[2-9]*.sql`: sin resultados).

## 0. Dónde vive y por qué

- **Ruta:** `db/migration/V1__esquema_integrado_39_tablas.sql` es la definición vigente (Flyway está preparado y apagado: `spring.flyway.enabled=false`; las migraciones nunca las ejecuta la aplicación). `ddl-auto=validate` hace que Hibernate **compruebe** que `Evidencia` coincide con la tabla, sin crearla.
- **Problema que resuelve:** guardar los **metadatos** de cada archivo (el archivo va a disco) con integridad referencial por organización.
- **Quién lo usa:** `Evidencia` (JPA), `EvidenciaRepository`, y `IaRepositorio.evidencias` (SQL propio de `ia`, líneas 85–91: `SELECT id, nombre_original, estado, creada_at … WHERE organizacion_id = ? AND incidente_id = ? ORDER BY creada_at DESC, id DESC LIMIT ?`).

## 1. La tabla (V1, líneas 327–348)

```sql
CREATE TABLE evidencias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    incidente_id UUID NOT NULL,
    subida_por UUID NOT NULL,
    nombre_original VARCHAR(255) NOT NULL,
    ruta_privada TEXT NOT NULL CHECK (btrim(ruta_privada) <> ''),
    mime VARCHAR(120),
    tamano_bytes BIGINT NOT NULL CHECK (tamano_bytes >= 0),
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-fA-F]{64}$'),
    estado VARCHAR(30) NOT NULL DEFAULT 'VIGENTE',
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    retencion_hasta TIMESTAMPTZ,
    FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, subida_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (estado IN ('VIGENTE', 'RETENIDA', 'ARCHIVADA')),
    CHECK (retencion_hasta IS NULL OR retencion_hasta >= creada_at)
);
CREATE INDEX ix_evidencias_incidente ON evidencias (organizacion_id, incidente_id, creada_at DESC);
```

(Transcripción de las líneas 328–348; el formato en pantalla se compactó, el contenido no.)

### 1.1 Columnas

| Columna | Tipo y restricción | Qué guarda | Quién la escribe |
|---|---|---|---|
| `id` | `UUID` PK, `DEFAULT gen_random_uuid()` | Identificador | Hibernate (`GenerationType.UUID`); el `DEFAULT` no se usa desde Java |
| `organizacion_id` | `UUID NOT NULL`, FK a `organizaciones(id)` `ON DELETE RESTRICT` | Dueña | `EvidenciaService.registrar` (de la sesión) |
| `incidente_id` | `UUID NOT NULL` | Incidente | URL, comprobado contra `incidentes` |
| `subida_por` | `UUID NOT NULL` | Usuario | Sesión |
| `nombre_original` | `VARCHAR(255) NOT NULL` | Nombre saneado | `EvidenciaValidador.nombreSeguro` |
| `ruta_privada` | `TEXT NOT NULL`, `btrim(...) <> ''` | `{org}/{inc}/{uuid}.dat` | `EvidenciaAlmacen.guardar` |
| `mime` | `VARCHAR(120)` (nulo permitido) | Tipo detectado | `EvidenciaValidador.analizar` |
| `tamano_bytes` | `BIGINT NOT NULL`, `>= 0` | Bytes | `datos.length` |
| `sha256` | `CHAR(64) NOT NULL`, expresión regular hexadecimal (admite mayúsculas) | Huella | `EvidenciaService.sha256` (minúsculas) |
| `estado` | `VARCHAR(30) NOT NULL DEFAULT 'VIGENTE'` + `CHECK IN (...)` | Estado | alta (`VIGENTE`) y `cambiarEstado` |
| `creada_at` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | Fecha de alta | Java (`Instant.now()`), no el `DEFAULT` |
| `retencion_hasta` | `TIMESTAMPTZ` | Fecha límite de retención | `cambiarEstado` |

### 1.2 Restricciones e índice

| Elemento | Qué impone | Por qué importa |
|---|---|---|
| FK `(organizacion_id, incidente_id)` → `incidentes(organizacion_id, id)` | El incidente debe ser **de la misma organización** (exige `uq_incidentes_organizacion_id UNIQUE (organizacion_id, id)`, V1 línea 178) | La base rechaza una evidencia con incidente de otra organización aunque el código fallara |
| FK `(organizacion_id, subida_por)` → `usuarios(organizacion_id, id)` | Igual para el usuario (`uq_usuarios_organizacion_id`, línea 63) | Un usuario ajeno no puede figurar como autor |
| `ON DELETE RESTRICT` (3 FK) | No se puede borrar el incidente, el usuario ni la organización mientras haya evidencias | «Nunca se elimina físicamente» (Javadoc de `Evidencia`); no existe endpoint de borrado |
| `CHECK (estado IN (...))` | Solo `VIGENTE`, `RETENIDA`, `ARCHIVADA` | Tercera capa tras el DTO y el servicio |
| `CHECK (retencion_hasta IS NULL OR retencion_hasta >= creada_at)` | La retención no puede ser anterior al alta | El servicio exige además «futura» |
| `CHECK (sha256 ~ '^[0-9a-fA-F]{64}$')`, `CHECK (tamano_bytes >= 0)`, `CHECK (btrim(ruta_privada) <> '')` | Formato mínimo | La **forma** de la ruta no se valida en la base: solo en `EvidenciaAlmacen` |
| `ix_evidencias_incidente (organizacion_id, incidente_id, creada_at DESC)` | Cubre `listar` y la consulta de `ia` | Coincide con el `ORDER BY` |
| **Sin triggers** sobre `evidencias` | `Grep` de `evidencias` en V1 devuelve solo la tabla (línea 328) y el índice (348) | Nada impide por SQL un `UPDATE` de `ruta_privada` o `sha256`: H-EVI-04 (las pruebas lo usan a propósito) |
| `ON DELETE` de `incidentes` con borrado lógico | El borrado lógico (`deleted_at`) no toca las evidencias | Las evidencias de un incidente eliminado lógicamente quedan, pero inaccesibles por la API (`incidente` del servicio filtra `deleted_at IS NULL`) |

### 1.3 Consultas que ejecuta el código

| Origen | SQL equivalente | Parámetros |
|---|---|---|
| `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc` | `… WHERE organizacion_id = ? AND incidente_id = ? ORDER BY creada_at DESC` | org, incidente |
| `findByIdAndOrganizacionIdAndIncidenteId` | `… WHERE id = ? AND organizacion_id = ? AND incidente_id = ?` | id, org, incidente |
| `saveAndFlush` (alta) | `INSERT INTO evidencias (…)` | los 11 campos |
| `saveAndFlush` (estado) | `UPDATE evidencias SET estado = ?, retencion_hasta = ? WHERE id = ?` (Hibernate omite las columnas `updatable = false`; POR_VERIFICAR el texto exacto, no se capturó el SQL) | estado, retención, id |
| `IaRepositorio.evidencias` | ver §0 | org, incidente, límite |

## 2. Configuración

### 2.1 Propiedades (`application.properties`)

| Línea | Propiedad | Valor | Efecto |
|---:|---|---|---|
| 92 | `spring.servlet.multipart.max-file-size` | `11MB` | Tope del contenedor por archivo (más que el funcional, para que el controlador responda con su mensaje claro entre 10 y 11 MB) |
| 93 | `spring.servlet.multipart.max-request-size` | `12MB` | Tope de la petición completa |
| 95 | `spring.servlet.multipart.file-size-threshold` | `12MB` | Umbral **mayor** que el máximo: las subidas se validan **en memoria** y no se escriben en el directorio temporal del sistema (comentario de la línea 94: «contenido sin validar y sin cifrar») |
| 99 | `incidesec.evidencias.directorio` | `${INCIDESEC_EVIDENCIAS_DIR:}` | Directorio privado; vacío = el alta responde `503 ALMACENAMIENTO_NO_CONFIGURADO` |
| (línea 87) | `spring.jackson.deserialization.accept-float-as-int` | `false` | Aplica a todos los cuerpos JSON; no afecta a `CambiarEstadoRequest` (no tiene enteros) |

El `MAX_BYTES` de 10 MB **no es una propiedad**: está en código (`EvidenciaValidador.MAX_BYTES`).

### 2.2 Variable de entorno y lanzadores

| Elemento | Contenido |
|---|---|
| `INCIDESEC_EVIDENCIAS_DIR` | Ruta **absoluta y privada**, distinta de `INCIDESEC_LOGO_DIR` (`backend/README.md` línea 28) |
| `backend/scripts/almacen.ps1` (`Preparar-Almacen`, líneas 3–54) | Lo cargan `iniciar.ps1` e `iniciar-laboratorio.ps1`. Por defecto usa `%LOCALAPPDATA%\IncideSec\almacen\{logos,evidencias}`. Rechaza: ruta sin unidad (líneas 17–18), dentro del repositorio (20), carpeta web pública (21: `wwwroot`, `public`, `public_html`, `htdocs`, `www`, `static`, `inetpub`), **dentro de OneDrive** (23–28), archivo en vez de directorio (29), logos = evidencias o anidados (34–38). Escribe y borra un archivo `.sonda-…` para probar permisos (47–49) |
| `backend/scripts/probar-almacen.ps1` | Prueba de esos casos; **no se ejecutó** en esta tarea |
| `deploy/demo-windows/iniciar-demo.ps1:61` y `deploy/staging/docker-compose.yml:43` | Otros dos sitios donde se define la variable (`/datos/evidencias` en el contenedor de staging). No se revisaron más allá de esa línea |

**Diferencia a tener presente:** la validación **Java** (`AlmacenPrivado`) no comprueba OneDrive ni los nombres `inetpub`/`public_html`; esas reglas están solo en el script PowerShell (un lanzador de Windows: en Linux o Docker no se aplican; POR_VERIFICAR cómo se valida allí). Java comprueba: absoluta, fuera del repositorio git, ninguna parte del camino en `{static, public, webapp, www, wwwroot, htdocs, html, resources}`, y que sea directorio si existe.

### 2.3 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **FK compuesta** | Una referencia que usa dos columnas | `FOREIGN KEY (a, b) REFERENCES t(a, b)` con `UNIQUE (a, b)` en el destino | Obliga a que incidente y usuario sean de la misma organización |
| **`ON DELETE RESTRICT`** | No se puede borrar lo que está en uso | La base rechaza el `DELETE` si hay filas que lo referencian | Protege la evidencia |
| **`CHECK`** | Una regla que la base obliga a cumplir | Restricción de fila evaluada en `INSERT`/`UPDATE` | Estado, huella, tamaño y fecha de retención |
| **`ddl-auto=validate`** | Hibernate solo comprueba, no crea | Verifica el mapeo contra el esquema real al arrancar | Detecta desajustes entre `Evidencia` y la tabla |
| **Umbral de archivo temporal** | Cuántos bytes se guardan en disco antes de procesar | `file-size-threshold`: por encima, Spring escribe el multipart en un archivo temporal | Se fija mayor que el máximo para no dejar copias sin validar |

**Pendiente (POR_VERIFICAR):** que la tabla real de `Incidesec_test` coincida con V1 (según `CLAUDE.md` tiene 48 tablas; no se consultó la base en esta tarea).

## Cómo explicarlo en voz alta (1 minuto)

«La tabla `evidencias` guarda los metadatos; el archivo va a disco. Sus claves foráneas compuestas obligan a que el incidente y el usuario sean de la misma organización, y son `RESTRICT`, así que nada se borra mientras haya evidencias. La base comprueba el estado, el formato de la huella y que la retención no sea anterior al alta, pero no tiene triggers: no impide por SQL cambiar la huella o la ruta. La configuración es una sola variable, `INCIDESEC_EVIDENCIAS_DIR`; vacía, el alta responde 503. Los límites de subida son 10 MB en el código y 11 y 12 MB en el contenedor.»

## Preguntas difíciles

1. *¿Qué impone la base y qué no?* Impone aislamiento por FK compuestas, estado, formato del hash, tamaño no negativo y fecha de retención; no impide modificar `ruta_privada` ni `sha256` (H-EVI-04).
2. *¿Por qué el umbral de archivo temporal es 12 MB?* Mayor que el máximo, para validar en memoria y no dejar contenido sin validar y sin cifrar en el directorio temporal del sistema.
3. *¿Qué pasa si no defino la variable?* La aplicación arranca; el alta responde `503 ALMACENAMIENTO_NO_CONFIGURADO`.
4. *¿Se pueden borrar incidentes con evidencias?* No: la FK es `RESTRICT`; el borrado lógico (`deleted_at`) sí es posible y deja las evidencias inaccesibles por la API.

## Errores conceptuales a evitar

- Decir que la base garantiza la inmutabilidad de la huella.
- Decir que los 10 MB son una propiedad configurable: está en el código.
- Decir que se consultó la base real: solo se leyó el SQL de V1.
