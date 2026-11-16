> **ARCHIVADO el 2026-11-16 (histórico).** La propuesta fue aplicada en Incidesec_test (estrategia C, D-DB-41) e implementada; vigente: docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md y docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md. Índice: `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`.

# Propuesta de credenciales de máquina por fuente de integración (D-C2-01)

Fecha: 2026-11-09 · Hito: C2 (núcleo de ingesta) · Guía del módulo: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md`

**Estado: APLICADA en `Incidesec_test` el 2026-11-10 (estrategia C, D-DB-41) e IMPLEMENTADA (D-C2-05, commit `329c67d`).** La tabla `credenciales_fuente` se creó vacía; las pruebas de integración escriben filas de laboratorio. El SQL vive en `backend/sql/propuestas/` (fuera de `db/migration`). `incidesec_dev` no se tocó. Lo que sigue es el diseño original (secciones 1 a 8), conservado como historial: donde contradiga D-C2-05 manda D-C2-05. Pruebas: `ClaveApiTest` 3/3, `ColectorIngestaIT` 11/11 (MockMvc, no HTTP real de Tomcat).

## 1. Problema
Un colector externo (gateway de correo, agente o API de Wazuh, otro sistema) debe identificarse ante IncideSec para enviar señales. La fuente ya identifica el origen dentro de una organización (C1, `fuentes_integracion`), pero **no autentica a la máquina**. Sin credencial no existe forma segura de obtener el `ContextoFuente` (organización y fuente) que exige `IngestaService`.

Restricciones:
- El secreto nunca se guarda en claro ni se devuelve en una lectura posterior.
- La organización sale de la credencial validada, nunca del cuerpo de la petición.
- Una credencial de una fuente no debe servir para otra fuente ni otra organización.

## 2. Estado del código (verificado 2026-11-09)
- `IngestaService.ContextoFuente(UUID organizacionId, UUID fuenteId)` es un `record` público. Su comentario indica que solo lo produce la capa que valida la credencial. **Esa capa no existe**: no hay controlador de ingesta ni verificador de credenciales.
- `fuentes_integracion.referencia_secreto` (C1) guarda solo un identificador hacia un gestor de secretos. **No es una credencial de entrada**: no sirve para autenticar a un colector que llama a IncideSec.
- No existe la tabla `credenciales_fuente` en `V1__esquema_integrado_39_tablas.sql` ni en ninguna base. `db/migration` contiene V1 a V3 y ninguna V4.

## 3. Opciones

| Opción | Descripción | Ventajas | Inconvenientes | Cambio de esquema |
|---|---|---|---|---|
| A. Gestor externo de secretos | El colector o la fuente guardan el secreto en un gestor; IncideSec solo guarda la referencia (`referencia_secreto`). | Sin DDL. Coherente con C1. | No hay gestor de secretos en el proyecto. Verificar una clave entrante exige comparar con el valor guardado en el gestor, es decir, **recuperar el secreto en claro** en cada petición. Sin rotación con solapamiento ni historial propios. Depende de infraestructura que no existe. | Ninguno |
| B. Columnas en `fuentes_integracion` | Añadir `secreto_hash` y metadatos de la credencial a la fila de la fuente. | Una sola tabla. Poco código. | Una credencial por fuente: la rotación sin corte exige dos credenciales vigentes a la vez y aquí no cabe. Sin historial ni revocación individual. Altera una tabla con datos y referenciada por cuatro claves foráneas (`ejecuciones_ingesta`, `senales`, etc.). | ALTER sobre tabla existente |
| **C. Tabla `credenciales_fuente` (RECOMENDADA)** | Tabla propia, una o varias credenciales por fuente, guardando solo la huella SHA-256 del secreto. | Un volcado de la base no revela credenciales utilizables. Rotación con solapamiento (nueva credencial antes de revocar la anterior). Historial y revocación individual con auditoría. Verificación sin recuperar el secreto. No altera `fuentes_integracion`. | Tabla nueva que requiere migración aprobada. Hay que implementar la capa de verificación, la consulta de autenticación y el mostrado único del secreto. | `CREATE TABLE` e índice (ver §4) |

Elección: **opción C**. Justificación: es la única que permite rotar sin cortar al colector, revocar una credencial concreta y dejar rastro sin guardar secretos. La opción A depende de un gestor inexistente y obliga a leer secretos en claro; la B no admite dos credenciales vigentes a la vez.

## 4. Diseño de la opción C

### 4.1 Formato y ciclo de vida
- **Formato público propuesto:** `isc_<identificador>.<secreto>`.
  - `<identificador>`: identificador público alfanumérico de 16 a 32 caracteres (`identificador_publico`, único). Permite localizar la fila sin comparar todas.
  - `<secreto>`: 32 bytes aleatorios (256 bits) generados con `SecureRandom`, codificados en texto.
- **Transporte propuesto:** cabecera HTTP dedicada (nombre por definir en la fase del endpoint: **POR DEFINIR**). Nunca en la URL, porque las URL quedan en registros de acceso y de proxy.
- **Almacenamiento:** solo `secreto_hash` = SHA-256 hexadecimal (64 caracteres) del secreto. La huella del secreto no se usa como clave de deduplicación.
- **Verificación:** se calcula la huella del secreto recibido y se compara con `MessageDigest.isEqual` (comparación de tiempo constante). Se busca la fila por `identificador_publico` con filtros de vigencia (ver §4.3).
- **Mostrar una vez:** el secreto en claro se devuelve solo en la respuesta de creación. Ninguna lectura posterior lo muestra.
- **Por qué SHA-256 y no BCrypt:** el secreto tiene 256 bits de entropía aleatoria, así que no es adivinable por fuerza bruta. Una función lenta como BCrypt añadiría coste en cada señal sin ganancia. Es una decisión de diseño que el estudiante debe defender; no ha sido revisada por un experto externo.
- **Rotación:** se crea una credencial nueva con su propio secreto. La anterior recibe `expira_at` (solapamiento controlado) o se revoca (`estado = 'REVOCADA'`, `revocada_at`, `revocada_por`).
- **Revocación:** cambia `estado` a `REVOCADA` y exige `revocada_at` y `revocada_por` (restricción de la propia tabla).

### 4.2 DDL propuesto (no aplicado)
Fuente: `backend/sql/propuestas/V4__credenciales_fuente.sql`.

```sql
CREATE TABLE credenciales_fuente (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_id UUID NOT NULL,
    identificador_publico VARCHAR(32) NOT NULL CHECK (identificador_publico ~ '^[A-Za-z0-9]{16,32}$'),
    secreto_hash CHAR(64) NOT NULL CHECK (secreto_hash ~ '^[0-9a-f]{64}$'),
    estado VARCHAR(10) NOT NULL DEFAULT 'ACTIVA' CHECK (estado IN ('ACTIVA', 'REVOCADA')),
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    creada_por UUID NOT NULL,
    expira_at TIMESTAMPTZ,
    revocada_at TIMESTAMPTZ,
    revocada_por UUID,
    ultimo_uso_at TIMESTAMPTZ,
    CONSTRAINT uq_credenciales_fuente_publico UNIQUE (identificador_publico),
    FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, revocada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (estado <> 'REVOCADA' OR (revocada_at IS NOT NULL AND revocada_por IS NOT NULL)),
    CHECK (estado = 'REVOCADA' OR (revocada_at IS NULL AND revocada_por IS NULL)),
    CHECK (expira_at IS NULL OR expira_at > creada_at)
);
CREATE INDEX ix_credenciales_fuente_activas ON credenciales_fuente (organizacion_id, fuente_id) WHERE estado = 'ACTIVA';
```

Notas de diseño:
- Las claves foráneas compuestas `(organizacion_id, ...)` impiden vincular una credencial a una fuente o a un usuario de otra organización.
- `expira_at` **no cambia `estado`**. La consulta de autenticación debe filtrar `expira_at > now()`, fuente activa y `deleted_at IS NULL`. Esto es pendiente (§7).
- `ultimo_uso_at` se actualiza al autenticar; no es una auditoría completa.
- No hay columna `reemplazada_por`: la relación entre una credencial y su sucesora no queda registrada (pendiente, §7).

### 4.3 Consulta de autenticación (diseño, no implementada)
Búsqueda por `identificador_publico` con: `estado = 'ACTIVA'`, `(expira_at IS NULL OR expira_at > now())`, fuente `activa = TRUE` y `deleted_at IS NULL`, y comparación de huellas con `MessageDigest.isEqual`. Si algo falla, la respuesta debe ser la misma que para una credencial inexistente. El `ContextoFuente` resultante lo produce esta capa.

## 5. Migración (procedimiento; NO ejecutado)
1. **Aprobación expresa** del usuario para aplicar V4 a `Incidesec_test`. Sin ella no se hace nada.
2. **Respaldo verificable** de `Incidesec_test` según `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` (`pg_dump -Fc` y `pg_restore --list`), fuera del repositorio.
3. **Comparación de catálogo de solo lectura** justo antes, según `docs/arquitectura/ESTRATEGIA_FLYWAY.md` §2.
4. **Aplicación controlada** con `backend\scripts\aplicar-sql.ps1`: primero ensayo con `ROLLBACK`, después `-Aplicar` con respaldo. Nunca desde la aplicación (`ddl-auto=validate`).
5. **Privilegios mínimos:** actualizar `backend/sql/privilegios_minimos_aplicacion.sql` para conceder `SELECT`, `INSERT` y `UPDATE` sobre `credenciales_fuente` a la cuenta de la aplicación, **sin `DELETE`** (ni `TRUNCATE`). Ese archivo está DISEÑADO y no aplicado.
6. **Flyway:** hoy está apagado y sin adoptar (D111 a D115). Si se adopta, V4 se incorporaría a `db/migration` solo después de la adopción autorizada, según `ESTRATEGIA_FLYWAY.md`. Hasta entonces el SQL no se copia a `db/migration`.
7. **`incidesec_dev`:** no se escribe en ella ni se usa para verificar V4.
8. **Actualizar** `docs/estado/ESTADO_ACTUAL.md` y la guía del módulo tras la aplicación, con el resultado real.

## 6. Pruebas

| Prueba | Tipo | Qué verifica | Base | Resultado |
|---|---|---|---|---|
| `PropuestaCredencialesFuenteIT.aceptaUnaCredencialValidaYRechazaLasInvalidas` | Integración | Acepta una credencial válida y rechaza: identificador duplicado o corto, huella no hexadecimal o en mayúsculas, `REVOCADA` sin `revocada_at`/`revocada_por`, y fecha de revocación sin estado `REVOCADA` | Temporal (`incidesec_fw_it_*`, creada y eliminada por la prueba) | Dentro de `mvn verify -Pintegracion` (2026-11-09) |
| `PropuestaCredencialesFuenteIT.noPermiteVincularUnaFuenteDeOtraOrganizacion` | Integración | La clave compuesta impide vincular una fuente ajena | Temporal | Ídem |
| `PropuestaCredencialesFuenteIT.elRollbackEliminaLaTablaSinAfectarElResto` | Integración | El rollback elimina solo `credenciales_fuente` | Temporal | Ídem |

- La prueba aplica V1 a V3 con Flyway, luego V4, sobre una base temporal creada en el mismo servidor que `Incidesec_test`. **No escribe en `Incidesec_test`.** La prueba necesita permiso para crear y eliminar bases (`CREATEDB`): POR VERIFICAR en otros entornos.
- Pruebas que faltan antes de aplicar: rotación con solapamiento, revocación con auditoría, expiración por `expira_at`, `ultimo_uso_at`, concurrencia de revocación y verificación, y el flujo HTTP completo (no existe el endpoint).
- Resultado global: la suite `mvn -B -ntp verify -Pintegracion` (263 pruebas de integración, 0 fallos, contra `Incidesec_test`, 2026-11-09) incluye estas 3 pruebas. Sus cifras por clase no se comunicaron por separado.

## 7. Pendientes y riesgos (hallazgos del auditor, 2026-11-09)
- (b) `ContextoFuente` es un `record` público: la frontera de confianza es solo una convención. Considerar una fábrica restringida o una prueba de arquitectura (ArchUnit).
- (c) `expira_at` no cambia el estado; la rotación no tiene `reemplazada_por` ni límite de credenciales activas por fuente. Hay que probar la consulta de autenticación con los tres filtros de §4.3.
- (e) `ux_senales_externas` no filtra `deleted_at`, y `fuente_tipo`/`fuente_clave` de `senales` no tienen clave foránea a `fuentes_integracion`.
- (h) El rollback (`V4__credenciales_fuente_ROLLBACK.sql`) hace `DROP TABLE IF EXISTS credenciales_fuente` sin guarda: **destruye todas las credenciales y su historial**. Usarlo solo con respaldo verificado y tras confirmar que no hay credenciales vigentes que conservar.
- Formato público y nombre de la cabecera: **POR DEFINIR** antes de implementar.
- Límite del cuerpo JSON y limitación de intentos fallidos de autenticación: pendientes para la fase del endpoint.

## 8. Qué no hace esta propuesta
- No implementa el endpoint de ingesta ni la autenticación del colector (ambos BLOQUEADOS hasta aprobar la migración).
- No guarda ningún secreto real: los ejemplos son formatos, no valores.
- No modifica `fuentes_integracion`, `senales` ni `ejecuciones_ingesta`.
