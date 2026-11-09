# Guía del módulo Evidencias de incidentes

Fecha: 2026-11-09 · Commits de referencia: backend `e90f0de` (registro, consulta y descarga), frontend `6444a41` (panel en el detalle del incidente), endurecimiento tras auditoría `f885f93` (descargas auditadas, historial sin nombres, almacén privado) · Estado global: **IMPLEMENTADO y PROBADO de forma automatizada. NO VALIDADO**: sin HTTP real del módulo, sin ejecución de Postman, sin prueba manual en navegador, sin criterio académico confirmado.

Leyenda: **DISEÑADO** (previsto en documentos o esquema), **IMPLEMENTADO** (existe código), **PROBADO** (hay ejecución automatizada citada), **VALIDADO** (además, ejecución contra el sistema real y criterio académico confirmado). Lo que no se pudo comprobar se marca **POR VERIFICAR**.

---

## 1. Propósito y alcance

Permite adjuntar a un incidente de seguridad **archivos** (capturas, informes en PDF, registros de texto, capturas de red) que sirvan como prueba, consultarlos, descargarlos con verificación de integridad y cambiar su estado de conservación. Está pensado para MYPES y PYMES bolivianas que necesitan conservar pruebas de un incidente sin depender de herramientas externas.

**Incluye:**
- Alta de una evidencia como archivo subido por multipart, validado por contenido y guardado en un directorio privado.
- Listado y detalle de las evidencias de un incidente.
- Descarga siempre como adjunto (`application/octet-stream`), con verificación de SHA-256 y tamaño antes de entregar.
- Cambio de estado de conservación (`VIGENTE`, `RETENIDA`, `ARCHIVADA`) con fecha de retención opcional.
- Historial del incidente (`acciones_seguimiento`) y auditoría de cada alta, cambio de estado y descarga.
- Panel en el detalle del incidente (frontend).

**No incluye (y no se debe presentar como implementado):**
- Señales externas de correo (Postfix/Rspamd) ni de Wazuh. Esas señales viven en otras tablas (`senales`, `incidente_senal`) y no tienen código.
- Procedencia u origen de la evidencia (fuente, sistema de captura). El esquema no tiene columnas para ello (ver §6 y §14).
- Eliminación física de evidencias, paginación del listado, cuota por organización, edición del nombre o del contenido.
- Cifrado en reposo del archivo (lo cubre el despliegue; ver §9).

---

## 2. Correspondencia con requisitos académicos

| Requisito | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Sección 11 del alcance: «Asociación y protección de evidencias» (`docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §2, ítem 11) | `EvidenciaController`, `EvidenciaService`, `EvidenciaAlmacen`, `EvidenciaValidador`; endpoints bajo `/api/incidentes/{incidenteId}/evidencias` | IMPLEMENTADO y PROBADO (automatizado). **No VALIDADO** | `EvidenciasIT` (14), `EvidenciaValidadorTest` (4), `EvidenciaAlmacenTest` (4), `evidencias.test.tsx` (17) |
| ID académico (RF/RNF/E) | — | RF-10 (seguimiento de acciones y evidencias), E09 (protección de evidencias digitales) y RNF-05 (integridad). **ID confirmado por el usuario (mensaje del 2026-11-09); redacción del documento sin contrastar** (el PDF de 418 páginas no está en el repositorio) | `docs/academico/MATRIZ_TRAZABILIDAD.md` (fila «Evidencias de incidentes») |

**Observación 7 de la relatora (seguridad y tratamiento de evidencias, prioridad crítica):** el estado real es **implementado y probado automáticamente; NO validado**. Lo que sí se puede afirmar: las evidencias se guardan fuera de la base de datos, en un directorio privado con nombre generado por el servidor, con SHA-256 verificado al leer y descargas auditadas. Lo que no se puede afirmar: que el módulo esté validado en un entorno real, que la procedencia esté registrada (no existe en el esquema) ni que cumpla un criterio académico confirmado.

---

## 3. Fundamentos necesarios

- **Evidencia como archivo.** Una fila de `evidencias` describe un archivo ya guardado: nombre original (solo para mostrar), tipo detectado, tamaño, SHA-256 y ruta relativa privada. No hay "evidencias lógicas" sin archivo. Las señales externas son otra cosa (ver §1).
- **Cadena de custodia.** El archivo se guarda **tal cual llegó**, sin recodificar ni eliminar metadatos. Su SHA-256 se calcula al recibirlo y se vuelve a comprobar en cada descarga: si el archivo cambió en disco, el servidor responde error y no lo entrega. Clase: `EvidenciaService.descargar`.
- **Clasificación por contenido.** El tipo se decide por la firma del archivo (magic bytes), no por la extensión ni por el `Content-Type` del cliente. Para texto, la extensión solo elige el subtipo y el contenido debe ser UTF-8 válido sin bytes NUL. Clase: `EvidenciaValidador.analizar`.
- **Escritura atómica.** El archivo se escribe en un temporal del mismo directorio y se mueve con `ATOMIC_MOVE` (con fallback). Así un lector nunca ve un archivo a medias. Clase: `EvidenciaAlmacen.guardar`.
- **Transacción y efectos laterales.** Si la transacción de base de datos falla después de escribir el archivo, un callback de `TransactionSynchronization` borra el archivo huérfano (`STATUS_ROLLED_BACK`). Clase: `EvidenciaService.registrar`.

---

## 4. Arquitectura

- Paquete: `backend/src/main/java/com/incidesec/backend/evidencias/` con subpaquetes `entidad`, `repositorio`, `servicio`, `web`, `web/dto`, según el patrón de `CLAUDE.md`.
- Dependencias del módulo: `incidentes` (`Incidente`, `IncidenteRepository`, `AccionSeguimiento`, `AccionSeguimientoRepository`, `EstadoIncidente`), `seguridad` (`UsuarioAutenticado`, `UsuarioRepository`, `AuditoriaService`, `ApiException`) y `organizaciones.servicio.AlmacenPrivado` (validación del directorio al arrancar).
- Frontend: `frontend/src/features/evidencias/` (ver §10).

### 4.1 Componentes (PlantUML)

```plantuml
@startuml
skinparam componentStyle rectangle
package "evidencias" {
  [EvidenciaController] as CTRL
  [EvidenciaService] as SRV
  [EvidenciaValidador] as VAL
  [EvidenciaAlmacen] as ALM
  [EvidenciaRepository] as REP
  [Evidencia (entidad)] as ENT
}
package "incidentes" {
  [IncidenteRepository] as INC
  [AccionSeguimientoRepository] as ACC
  [EstadoIncidente] as EST
}
package "seguridad" {
  [AuditoriaService] as AUD
  [UsuarioRepository] as USR
}
package "organizaciones" {
  [AlmacenPrivado] as AP
}
database "PostgreSQL\nevidencias / incidentes / acciones_seguimiento / eventos_auditoria" as DB
folder "Disco privado\n(INCIDESEC_EVIDENCIAS_DIR)" as DISCO
CTRL --> SRV
SRV --> VAL
SRV --> ALM
SRV --> REP
SRV --> INC
SRV --> ACC
SRV --> USR
SRV --> AUD
SRV --> EST
ALM --> AP
REP --> ENT
REP --> DB
ALM --> DISCO
@enduml
```

---

## 5. Inventario de archivos

| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|
| `evidencias/web/EvidenciaController.java` | `EvidenciaController` (`@RestController`) | Recibe las peticiones, aplica `@PreAuthorize` y la respuesta HTTP (cabeceras de descarga) | `registrar`, `listar`, `obtener`, `descargar`, `cambiarEstado` | `EvidenciaService`, `EvidenciaValidador.MAX_BYTES` | Spring MVC | — | — | Única puerta HTTP del módulo |
| `evidencias/web/dto/EvidenciaDtos.java` | `EvidenciaDtos` (records `EvidenciaResponse`, `CambiarEstadoRequest`) | Forma de la respuesta y de la solicitud de estado. Nunca incluye `ruta_privada` ni `organizacionId` | — | Bean Validation (`@NotNull`, `@Pattern`) | Controlador y servicio | — | — | DTO separados de la entidad (D19) |
| `evidencias/entidad/Evidencia.java` | `Evidencia` (`@Entity`, tabla `evidencias`) | Metadatos de un archivo. Solo `estado` y `retencionHasta` cambian después del alta | getters; `setEstado`, `setRetencionHasta` | — | `EvidenciaService`, `EvidenciaRepository` | `evidencias` (R/W) | INSERT; UPDATE de estado y retención | Modelo persistente del esquema oficial |
| `evidencias/repositorio/EvidenciaRepository.java` | `EvidenciaRepository` (`JpaRepository`) | Consultas con `organizacion_id` e `incidente_id` siempre | `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc`, `findByIdAndOrganizacionIdAndIncidenteId` | JPA | `EvidenciaService` | `evidencias` (R) | SELECT | El aislamiento queda en la consulta, no solo en el servicio |
| `evidencias/servicio/EvidenciaService.java` | `EvidenciaService` (`@Service`, `@Transactional`) | Reglas de negocio: alta, listado, detalle, descarga con verificación, cambio de estado, historial y auditoría | `registrar`, `listar`, `obtener`, `descargar`, `cambiarEstado`, `incidente`, `evidencia`, `historial`, `respuesta`, `sha256` | Repositorios, `EvidenciaAlmacen`, `EvidenciaValidador`, `AuditoriaService` | `EvidenciaController` | `incidentes` (R), `evidencias` (R/W), `acciones_seguimiento` (W), `usuarios` (R), `eventos_auditoria` (W) | Alta, lectura, cambio de estado, descarga | Concentra la lógica transaccional (CLAUDE.md: nada de lógica en controladores) |
| `evidencias/servicio/EvidenciaValidador.java` | `EvidenciaValidador` (utilidad estática) | Clasifica por firma, valida tamaño y vacío, sanea el nombre para mostrar | `analizar`, `nombreSeguro`, `extension`, `esPcap`, `esTextoUtf8`; constante `MAX_BYTES` (10 MB) | `ApiException` | `EvidenciaService`, `EvidenciaController` | — | — | Validación en el límite de confianza |
| `evidencias/servicio/EvidenciaAlmacen.java` | `EvidenciaAlmacen` (`@Component`) | Almacenamiento privado: escritura atómica, lectura con tope, borrado, resolución de rutas con comprobación de prefijo | `configurado`, `guardar`, `leer`, `borrar`, `resolver`, `validarBase` | `AlmacenPrivado`, propiedad `incidesec.evidencias.directorio` | `EvidenciaService` | — (sistema de archivos) | Escritura, lectura, borrado | Mantiene los bytes fuera de la BD y del repositorio |
| `organizaciones/servicio/AlmacenPrivado.java` | `AlmacenPrivado` (compartido con logotipos) | Fail-fast al arrancar: ruta fuera del repositorio git y sin carpetas públicas | `validarFueraDeRepositorioYPublico` | — | `EvidenciaAlmacen.validarBase`, `LogoAlmacen` | — | — | Evita que un archivo privado quede publicado |
| `evidencias/EvidenciasIT.java` | `EvidenciasIT` (14 pruebas, `@Tag integration`) | Integración HTTP sobre `Incidesec_test` | — | `IntegracionBase` | Failsafe | `evidencias`, `incidentes`, `acciones_seguimiento`, `eventos_auditoria` (W de prueba) | Escritura de datos de prueba | Verifica el contrato HTTP completo |
| `evidencias/EvidenciaValidadorTest.java` | Unitaria (4 métodos `@Test`) | Firmas, texto UTF-8, extensión, vacío, tamaño, nombre seguro | — | — | Surefire | — | — | Sin BD |
| `evidencias/EvidenciaAlmacenTest.java` | Unitaria (4 métodos `@Test`) | Directorio relativo rechazado, ruta manipulada, escritura y lectura en directorio temporal | — | — | Surefire | — | — | Sin BD |
| `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` | Script SQL (ejecutado el 2026-11-09 en `Incidesec_test`; encabezado del archivo obsoleto) | Concede `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR` (junto con otros permisos) al ADMIN de dos organizaciones de laboratorio | — | — | Nadie (no ejecutado) | `permisos`, `rol_permisos` (W) | Transacción con salvaguarda `Incidesec_test` | Sin este permiso, el ADMIN de laboratorio no ve ni gestiona evidencias (ver §8 y §13) |
| `frontend/src/features/evidencias/api/evidenciasApi.ts` | `evidenciasApi` | Único punto HTTP del módulo en el frontend | `listar`, `subir`, `descargar`, `cambiarEstado` | `peticion` de `shared/api/http.ts` | `useEvidencias.ts` | — | — | HTTP solo en `api/` (CLAUDE.md) |
| `frontend/src/features/evidencias/hooks/useEvidencias.ts` | Hooks de React Query | Listado, subida y cambio de estado con invalidación de caché | `useEvidencias`, `useSubirEvidencia`, cambio de estado | `evidenciasApi` | `EvidenciasPanel` | — | — | Estado de servidor sin copiarlo a estado local |
| `frontend/src/features/evidencias/components/EvidenciasPanel.tsx` | `EvidenciasPanel` | Lista, alta, descarga con verificación local de SHA-256 y cambio de estado | `huella` (SHA-256 con `crypto.subtle`), manejadores de descarga y de estado | hooks, `evidenciasApi`, permisos | `IncidentDetailPage.tsx` | — | — | Pantalla del módulo |
| `frontend/src/features/evidencias/types.ts` | Tipos | `Evidencia`, `EstadoEvidencia` | — | — | API, hooks, panel | — | — | Contrato tipado |
| `frontend/src/features/evidencias/evidencias.test.tsx` | Componente (Vitest, `fetch` simulado) | Pantalla, permisos, errores traducidos, descarga, integridad, estado, idioma | — | Testing Library | `pnpm test` | — | — | Ver §11 |
| `frontend/src/features/incidents/pages/IncidentDetailPage.tsx` | Página existente | Integra `EvidenciasPanel` (con `cerrado={esFinal(estado)}`) | — | `EvidenciasPanel` | Rutas | — | — | Punto de integración |
| `frontend/src/shared/api/http.ts` | Cliente HTTP (existente, modificado) | Opción `blob` para descargas (`Accept: */*`) y envío de `FormData` | `peticion` | — | Todos los módulos | — | — | Descarga con Bearer en memoria |

---

## 6. Modelo de datos

**Tabla `evidencias`** (definida en `docs/IncideSec_Esquema_Completo_34_Tablas.sql`, bloque 17, líneas ~304–324; **no se modificó el esquema**):

| Columna | Tipo y restricción | Uso en el módulo |
|---|---|---|
| `id` | `UUID` PK, `gen_random_uuid()` | Identificador de la evidencia |
| `organizacion_id` | `UUID NOT NULL`, FK a `organizaciones` (RESTRICT) | Siempre viene de la sesión |
| `incidente_id` | `UUID NOT NULL` | Con `organizacion_id`, FK compuesta a `incidentes(organizacion_id, id)` |
| `subida_por` | `UUID NOT NULL` | Con `organizacion_id`, FK compuesta a `usuarios(organizacion_id, id)` |
| `nombre_original` | `VARCHAR(255) NOT NULL` | Nombre saneado, solo para mostrar |
| `ruta_privada` | `TEXT NOT NULL`, `CHECK (btrim <> '')` | Ruta relativa `{org}/{incidente}/{uuid}.dat`; nunca sale por la API |
| `mime` | `VARCHAR(120)` | Tipo detectado por firma |
| `tamano_bytes` | `BIGINT NOT NULL`, `>= 0` | Verificado al descargar |
| `sha256` | `CHAR(64) NOT NULL`, regex hexadecimal | Verificado al descargar |
| `estado` | `VARCHAR(30) NOT NULL DEFAULT 'VIGENTE'`, `CHECK IN ('VIGENTE','RETENIDA','ARCHIVADA')` | Estado de conservación |
| `creada_at` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | Orden del listado |
| `retencion_hasta` | `TIMESTAMPTZ`, `CHECK (NULL OR >= creada_at)` | Fecha de retención (solo con `RETENIDA`) |

- Índice `ix_evidencias_incidente (organizacion_id, incidente_id, creada_at DESC)`.
- **Relaciones:** FK compuestas impuestas por PostgreSQL (la entidad JPA mapea `organizacion_id` como columna simple; D11). No hay eliminación física: la FK y el historial lo impiden.
- **Campos que la entidad no tiene porque el esquema no los define:** procedencia, origen, fuente o sistema de captura. Si se requieren, hace falta una **propuesta de cambio de esquema con aprobación** (no creada; ver §14).
- **Historial del incidente:** las acciones `EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` se escriben en `acciones_seguimiento` (tabla existente, append-only por trigger).
- **Cambios propuestos al esquema:** ninguno. Migraciones: ninguna para este módulo.

---

## 7. API

Prefijo: `/api/incidentes/{incidenteId}/evidencias`. Todas las rutas requieren `Authorization: Bearer`. La organización sale de la sesión.

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `POST /` (multipart, parte `archivo`) | `EVIDENCIAS_GESTIONAR` | `registrar` → `EvidenciaService.registrar` → `EvidenciaRepository.saveAndFlush` | `incidentes` R, `evidencias` W, `acciones_seguimiento` W, `eventos_auditoria` W | **201** `EvidenciaResponse`; 400 `ARCHIVO_INVALIDO` (vacío o no legible); 401; 403 `ACCESO_DENEGADO`; 404 `NO_ENCONTRADO` (incidente ajeno o inexistente); 409 `INCIDENTE_CERRADO`; 413 `ARCHIVO_DEMASIADO_GRANDE`; 415 `TIPO_NO_PERMITIDO`; 503 `ALMACENAMIENTO_NO_CONFIGURADO`; 500 `ALMACENAMIENTO_FALLIDO` |
| `GET /` | `EVIDENCIAS_LEER` | `listar` → `EvidenciaService.listar` → `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc` | `incidentes` R, `evidencias` R, `usuarios` R | **200** lista (sin paginación); 401; 403; 404 |
| `GET /{id}` | `EVIDENCIAS_LEER` | `obtener` → `EvidenciaService.obtener` → `findByIdAndOrganizacionIdAndIncidenteId` | `evidencias` R | **200** `EvidenciaResponse`; 401; 403; 404 |
| `GET /{id}/archivo` | `EVIDENCIAS_LEER` | `descargar` → `EvidenciaService.descargar` → `EvidenciaAlmacen.leer` | `evidencias` R, `eventos_auditoria` W | **200** bytes; 401; 403; 404; 500 `EVIDENCIA_NO_DISPONIBLE` (archivo ausente o alterado) |
| `PATCH /{id}/estado` | `EVIDENCIAS_GESTIONAR` | `cambiarEstado` → `EvidenciaService.cambiarEstado` | `evidencias` W, `acciones_seguimiento` W, `eventos_auditoria` W | **200** `EvidenciaResponse`; 400 `VALIDACION_FALLIDA` (estado fuera de lista) o `SOLICITUD_INVALIDA` (fecha de retención con estado distinto de `RETENIDA`, o fecha no futura); 401; 403; 404 |

**Cabeceras de la descarga:** `Content-Type: application/octet-stream`; `Content-Disposition: attachment` con `filename*=UTF-8''…`; `X-Evidencia-Sha256`; `ETag` con el SHA-256; `Cache-Control: no-store`; `Content-Security-Policy: default-src 'none'; sandbox`. `X-Content-Type-Options: nosniff` lo comprueba `EvidenciasIT.descargaElArchivoIntactoComoAdjuntoSinInterpretarlo` (MockMvc; el controlador no lo fija explícitamente).

**Cuerpos:**
- `EvidenciaResponse`: `id`, `incidenteId`, `nombreOriginal`, `mime`, `tamanoBytes`, `sha256`, `estado`, `subidaPor`, `subidaPorNombre`, `creadaAt`, `retencionHasta`. Nunca `ruta_privada` ni `organizacionId`.
- `CambiarEstadoRequest`: `estado` (`VIGENTE`|`RETENIDA`|`ARCHIVADA`), `retencionHasta` (opcional; solo con `RETENIDA` y futura).

**Límites:** `spring.servlet.multipart.max-file-size=11MB` y `max-request-size=12MB` (`application.properties`). Por encima del límite de Spring, `GlobalExceptionHandler` responde 413 `ARCHIVO_DEMASIADO_GRANDE`. El tope funcional es 10 MB (`EvidenciaValidador.MAX_BYTES`), validado en el controlador y en el validador.

---

## 8. Flujos extremo a extremo

### 8.1 Alta de una evidencia

1. El frontend (`EvidenciasPanel`) envía `FormData` con `archivo` a `evidenciasApi.subir`. Antes valida en cliente que no esté vacío y no supere 10 MB (sin llamar al servidor).
2. `EvidenciaController.registrar` comprueba `archivo.getSize() > MAX_BYTES` (413) y llama a `servicio.registrar(actor, incidenteId, bytes, nombre)`.
3. `EvidenciaService.registrar` (transaccional):
   1. `incidente(org, id)`: `IncidenteRepository.findByIdAndOrganizacionIdAndDeletedAtIsNull`. Si no existe o es de otra organización → 404.
   2. Si el estado del incidente es final (`CERRADO`, `FALSO_POSITIVO`) → 409 `INCIDENTE_CERRADO`.
   3. Si `EvidenciaAlmacen.configurado()` es falso → 503.
   4. `EvidenciaValidador.nombreSeguro` y `EvidenciaValidador.analizar` (firma, tamaño, vacío, texto UTF-8).
   5. `EvidenciaAlmacen.guardar(org, incidente, bytes)`: escribe `{org}/{incidente}/{uuid}.dat` en un temporal y mueve atómicamente.
   6. Registra un callback: si la transacción termina en rollback, `almacen.borrar` elimina el archivo.
   7. Calcula SHA-256 y hace `saveAndFlush` de `Evidencia`.
   8. `historial`: inserta en `acciones_seguimiento` la acción `EVIDENCIA_REGISTRADA` con detalle `evidencia {id} ({bytes} bytes)`. **Sin nombre de archivo** (quien lee el historial tiene `INCIDENTES_LEER` y no necesariamente `EVIDENCIAS_LEER`).
   9. `AuditoriaService.registrarAtomico(..., "EVIDENCIA_REGISTRADA", ...)`.
4. Responde 201 con `EvidenciaResponse`.

```plantuml
@startuml
actor "Usuario" as U
participant "EvidenciasPanel" as P
participant "EvidenciaController" as C
participant "EvidenciaService" as S
participant "EvidenciaAlmacen" as A
database "PostgreSQL" as DB
folder "Disco privado" as D
U -> P : selecciona archivo
P -> C : POST /evidencias (multipart archivo)
C -> S : registrar(actor, incidenteId, bytes, nombre)
S -> DB : incidente de la organizacion (404 si no)
S -> S : estado final? (409)
S -> A : guardar(org, incidente, bytes)
A -> D : temporal + move atomico
S -> DB : INSERT evidencias (saveAndFlush)
S -> DB : INSERT acciones_seguimiento EVIDENCIA_REGISTRADA
S -> DB : INSERT eventos_auditoria EVIDENCIA_REGISTRADA
C --> P : 201 EvidenciaResponse
@enduml
```

### 8.2 Descarga con verificación

1. `GET /{id}/archivo` → `EvidenciaService.descargar` (transaccional).
2. `evidencia(org, incidente, id)`: incidente y evidencia de la organización; si no coinciden → 404.
3. `EvidenciaAlmacen.leer(org, incidente, ruta, MAX_BYTES)`: re-resuelve la ruta (regex y prefijo `{org}/{incidente}/`), comprueba que el tamaño no supere el tope y lee el archivo.
   - Archivo ausente → `null` → 500 `EVIDENCIA_NO_DISPONIBLE` (se registra en log).
4. Verifica SHA-256 y `tamano_bytes`. Si no coinciden → 500 `EVIDENCIA_NO_DISPONIBLE` (`EVIDENCIA_INTEGRIDAD_FALLIDA` en log).
5. `AuditoriaService.registrarAtomico(..., "EVIDENCIA_DESCARGADA", ...)` en la misma transacción. Sin nombre ni ruta en el motivo.
6. El controlador responde con los bytes y las cabeceras de §7.
7. En el frontend, `evidenciasApi.descargar` pide un `Blob` con el Bearer, calcula SHA-256 local con `crypto.subtle` y compara con `X-Evidencia-Sha256`. Si no coincide, o no se puede calcular, muestra un aviso.

```plantuml
@startuml
participant "EvidenciasPanel" as P
participant "EvidenciaController" as C
participant "EvidenciaService" as S
participant "EvidenciaAlmacen" as A
database "PostgreSQL" as DB
P -> C : GET /evidencias/{id}/archivo (Bearer)
C -> S : descargar(actor, incidenteId, id)
S -> DB : evidencia de la organizacion e incidente
S -> A : leer(org, incidente, ruta, 10 MB)
A --> S : bytes o null
S -> S : SHA-256 y tamano == registrados?
S -> DB : INSERT eventos_auditoria EVIDENCIA_DESCARGADA
C --> P : 200 octet-stream + X-Evidencia-Sha256
P -> P : SHA-256 local (crypto.subtle) vs cabecera
@enduml
```

### 8.3 Cambio de estado de conservación

1. `PATCH /{id}/estado` → `EvidenciaService.cambiarEstado`.
2. Si hay `retencionHasta` y el estado no es `RETENIDA` → 400 `SOLICITUD_INVALIDA`. Si la fecha no es futura → 400.
3. La fecha se trunca a microsegundos (PostgreSQL). Si nada cambia, responde sin escribir.
4. Actualiza `estado` y `retencion_hasta`, escribe `EVIDENCIA_ESTADO` en el historial (`evidencia {id}: {anterior} -> {nuevo}`) y `EVIDENCIA_ESTADO_CAMBIADO` en auditoría.

**Decisión:** el cambio de estado de conservación sigue permitido en incidentes cerrados (D72).

---

## 9. Seguridad

- **Autenticación y autorización:** `@PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')")` en lectura y descarga; `PERM_EVIDENCIAS_GESTIONAR` en alta y cambio de estado. Permisos definidos en `seguridad/Permisos.java` (catálogo de 18 entradas).
- **Aislamiento por organización:** la organización sale de `UsuarioAutenticado.organizacionId()`. Incidente o evidencia de otra organización, o evidencia de otro incidente, responde **404** (D10). Las consultas llevan `organizacion_id` e `incidente_id` (`EvidenciaRepository`).
- **Validación de entradas:** por contenido (firmas), tamaño (10 MB), vacío, UTF-8 sin NUL para texto, nombre saneado (sin ruta, sin caracteres de control, de formato, bidi, `<>:"|?*`; máximo 255 puntos de código). El nombre del cliente **nunca define la ruta** del archivo (`elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento`).
- **Entrega segura:** siempre como adjunto `application/octet-stream`, con `nosniff` y CSP `default-src 'none'; sandbox`. Así el navegador no interpreta ni ejecuta un HTML o SVG subido.
- **Almacenamiento privado:** directorio propio `INCIDESEC_EVIDENCIAS_DIR` (propiedad `incidesec.evidencias.directorio`), distinto de `INCIDESEC_LOGO_DIR`. Debe ser ruta absoluta, fuera del repositorio git y sin carpetas públicas (`AlmacenPrivado`, fail-fast al arrancar). Si está vacío, la carga responde 503 y la descarga también.
- **Historial sin datos sensibles:** `EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` solo contienen el identificador de la evidencia. Las acciones `EVIDENCIA_*` están en `TIPOS_RESERVADOS` (`IncidenteService`), así que `POST /api/incidentes/{id}/acciones` no puede falsificarlas (400 `TIPO_RESERVADO`).
- **Auditoría:** `EVIDENCIA_REGISTRADA`, `EVIDENCIA_ESTADO_CAMBIADO`, `EVIDENCIA_DESCARGADA`, atómicas con la operación. Los motivos no incluyen nombres ni rutas.
- **Errores sin fuga:** los errores de disco se registran en log con organización y tipo de excepción, no con rutas. La respuesta usa textos genéricos.
- **Secretos:** el módulo no maneja secretos. `INCIDESEC_EVIDENCIAS_DIR` es una ruta.
- **Cifrado en reposo:** no lo hace la aplicación. Depende del despliegue (sistema de archivos o disco cifrado). POR VERIFICAR en cada entorno.

---

## 10. Configuración

| Propiedad / variable | Valor por defecto | Efecto si falta |
|---|---|---|
| `incidesec.evidencias.directorio` = `${INCIDESEC_EVIDENCIAS_DIR:}` (`application.properties`) | vacío | Alta y descarga responden **503 `ALMACENAMIENTO_NO_CONFIGURADO`**; listado y detalle funcionan |
| Ruta de `INCIDESEC_EVIDENCIAS_DIR` | — | Debe ser absoluta (si no, el arranque falla con `IllegalStateException`). Debe estar fuera del repositorio git y de carpetas públicas (si no, el arranque falla). Que sea distinta de la de logotipos lo valida el script `almacen.ps1`; **el backend no lo comprueba** (POR VERIFICAR) |
| `spring.servlet.multipart.max-file-size` / `max-request-size` | `11MB` / `12MB` | Peticiones mayores: 413 `ARCHIVO_DEMASIADO_GRANDE` |
| `spring.servlet.multipart.file-size-threshold` | `12MB` | Subidas de hasta 12 MB se mantienen en memoria y no se escriben en `%TEMP%` (D79; comportamiento en ejecución POR VERIFICAR) |
| `scripts/almacen.ps1` (lanzadores `iniciar.ps1` e `iniciar-laboratorio.ps1`) | `%LOCALAPPDATA%\IncideSec\almacen\evidencias` | Si el lanzador no define la variable, el servidor queda sin almacenamiento de evidencias (503) |

Ejemplo (solo sesión, ruta de ejemplo):
```powershell
$env:INCIDESEC_EVIDENCIAS_DIR = 'C:\IncideSec\almacen-privado\evidencias'   # absoluta, fuera del repositorio
```

Nota: la distinción entre directorios de logotipos y evidencias y su validación en código están documentadas en `backend/README.md` §3 y en `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`.

---

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `EvidenciaValidadorTest` | Unitaria | Clasificación por firma (PDF, PNG, JPEG, WebP, pcap, texto); rechazo de ejecutables, scripts y contenido que miente sobre su tipo; vacío y tamaño; nombre seguro (sin rutas, control ni caracteres peligrosos) | 4 métodos `@Test` (recuento estático) 0 fallos, 0 errores, 0 omitidas (informe `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.1 y §4.2; ejecución del 2026-11-09) | Ídem |
| `EvidenciaAlmacenTest` | Unitaria | Rechaza directorios relativos, dentro del repositorio o públicos; guarda, lee y borra; no lee fuera de la organización e incidente indicados; sin directorio responde 503; no deja temporales tras guardar | 4 métodos `@Test` (recuento estático) | Ídem | Ídem |
| `EvidenciasIT` | Integración (`integration`, `Incidesec_test`) | Sin token 401; registro con hash, historial y auditoría; descarga íntegra como adjunto; lectores sin gestión; aislamiento entre organizaciones; tipos no permitidos, vacíos y grandes sin dejar archivos; nombre del cliente sin efecto en la ruta; incidente cerrado (alta 409, consulta permitida); cambio de estado con historial y auditoría; historial no falsificable; archivo alterado, ruta manipulada y archivo ausente (500); cada descarga auditada y sin nombre en el historial; límite exacto de 10 MB y 413 del contenedor; nombre con caracteres especiales en `Content-Disposition` | 14 (recuento estático de `@Test`) 0 fallos, 0 errores, 0 omitidas (informe §3.2 y §4.1) | Ídem |
| `evidencias.test.tsx` | Componente (Vitest, `fetch` simulado) | Sin permiso no se consulta; lista real; estado vacío y error con reintento; alta multipart y relectura; validación en cliente; incidente cerrado; descarga con Bearer y verificación SHA-256; aviso de huella distinta; 500 `EVIDENCIA_NO_DISPONIBLE`; cambio de estado con retención; cambio de idioma sin recarga | 17 (11 `it` + 6 casos de `it.each`; recuento estático) 135 pruebas del frontend pasan (informe §3.3); este archivo: 17 pasan (informe §4.4) | Ídem |

**Comandos (desde `backend/`, PowerShell):**
```powershell
mvn -B -ntp test                          # unitarias (incluye EvidenciaValidadorTest y EvidenciaAlmacenTest)
mvn -B -ntp verify -Pintegracion          # integración contra Incidesec_test (EvidenciasIT)
```
**Frontend (desde `frontend/`):** `pnpm exec tsc -b`, `pnpm lint`, `pnpm test`, `pnpm build`.

**Qué NO se probó:**
- HTTP real del módulo en el laboratorio (ningún `curl` ni Postman sobre `/evidencias` citado).
- Ejecución de la colección Postman: la carpeta `Evidencias` (7 peticiones) **sí está** en `backend/postman/IncideSec.postman_collection.json` (117 peticiones en total), pero **no se ha ejecutado** en Postman ni en Newman.
- Prueba manual en navegador (subida real, descarga y verificación visual). Ver `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md`.
- Concurrencia real (dos altas, dos cambios de estado simultáneos).
- Archivos de gran tamaño en disco real; comportamiento con 10 MB exactos en navegador.
- Permiso `EVIDENCIAS_*` concedido al ADMIN de laboratorio A y B (O02 ejecutado el 2026-11-09; verificado en solo lectura). Sin HTTP real ni navegador todavía; la relectura de permisos de la interfaz puede requerir reiniciar sesión (`docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md` §7.3). Los roles de `Incidesec_test` no se comprobaron: las pruebas crean roles temporales (informe §5, punto 8).
- Inicio de sesión con `lab-brian-a` y `lab-brian-b`: no usado (informe §5, punto 7).
- Cuota por organización: no existe prueba ni se verificó si la funcionalidad existe (informe §5, punto 9).
- Fuente de verdad del informe: `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §5 (lista completa de lo no probado).

---

## 12. Postman

La carpeta `Evidencias` ya está en la colección (`backend/postman/IncideSec.postman_collection.json`, 117 peticiones en total; 7 en la carpeta). **No ejecutada.** Resumen de las peticiones principales (la carpeta añade dos negativas, 403 y 404):

| # | Petición | Token | Estado esperado |
|---|---|---|---|
| 1 | Subir evidencia (multipart, parte `archivo` sin ruta local fija) | `{{accessToken}}` (ADMIN con `EVIDENCIAS_GESTIONAR`) | 201 |
| 2 | Listar evidencias | `{{accessToken}}` | 200 |
| 3 | Detalle de evidencia | `{{accessToken}}` | 200 |
| 4 | Descargar archivo | `{{accessToken}}` | 200; `X-Evidencia-Sha256` |
| 5 | Cambiar estado a `RETENIDA` con fecha futura | `{{accessToken}}` | 200 |

**Estado:** no ejecutada. La colección del repositorio ya contiene la carpeta; hay que **reimportarla** en Postman (Postman no se sincroniza solo). Ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`.

---

## 13. Operación y laboratorio

1. Definir `INCIDESEC_EVIDENCIAS_DIR` (absoluta, fuera del repositorio). Los lanzadores `scripts\iniciar.cmd lab` e `iniciar-laboratorio.ps1` la definen por defecto en `%LOCALAPPDATA%\IncideSec\almacen\evidencias` (`backend/scripts/almacen.ps1`).
2. Permiso del ADMIN de laboratorio: `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR`. Opciones:
   - **SQL O02** `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql`: **EJECUTADO el 2026-11-09** en `Incidesec_test` (respaldo previo; aserciones; el ADMIN de A y B tiene `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR`, verificado en solo lectura). Solo `Incidesec_test`; transacción; auditoría `PERMISOS_CONCEDIDOS_SQL`; rollback documentado.
   - **Bootstrap** (`iniciar-laboratorio.ps1 -Bootstrap`): concede el catálogo completo, pero solo al ADMIN que crea. **Requiere autorización explícita.**
   - La API `PUT /api/admin/roles/{id}/permisos` **no sirve** para el rol ADMIN (`ROL_PROTEGIDO`).
3. Sin el permiso, el ADMIN de laboratorio recibe 403 en evidencias.
4. Procedimiento de respaldo y permisos: `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md`. Las herramientas PostgreSQL están en `D:\Program Files\bin` (2026-11-09). El respaldo de `Incidesec_test` se realizó el 2026-11-09 y las consultas de solo lectura confirmaron que el ADMIN de laboratorio aún no tiene los permisos `EVIDENCIAS_*`; O02 **no** se ha ejecutado.
5. Limpieza: los archivos quedan en `INCIDESEC_EVIDENCIAS_DIR/{orgId}/{incidenteId}/`. No hay limpieza automática; las evidencias no se borran desde la API.

---

## 14. Limitaciones, riesgos y pendientes

**Procedencia y origen (brecha de esquema):** la tabla no tiene columnas de procedencia, origen ni fuente. Lo registrado hoy es `subida_por`, `creada_at`, `nombre_original` y el historial de auditoría. Si el requisito académico exige origen, hace falta una **propuesta de cambio de esquema con aprobación explícita**. No se creó ni se propuso SQL.

**Señales externas:** correo (Postfix/Rspamd) y Wazuh **no están implementados**. Sus tablas (`senales`, `senales_correo`, `senales_wazuh`, `incidente_senal`) existen en el esquema sin código. Una evidencia no es una señal.

**Limitaciones de implementación (hallazgos del auditor, no corregidos en esta fecha):**
- Multipart y `%TEMP%`: el commit `7cc94c5` fija `spring.servlet.multipart.file-size-threshold=12MB` (D79), de modo que las subidas de hasta 12 MB no se escriben en el directorio temporal del sistema. El comportamiento en ejecución **no se ha probado** (POR VERIFICAR), y por encima de ese umbral el contenedor podría usar el disco antes de rechazar (POR VERIFICAR). El coste es hasta 12 MB de memoria por subida concurrente.
- Las pruebas de integración (`EvidenciasIT`, `OrganizacionIT`) crean directorios temporales con `Files.createTempDirectory` y no se observó limpieza posterior: el informe contó 19 entradas con prefijo `incidesec` en el temporal del usuario, acumuladas de varias ejecuciones.
- Las pruebas de 10 MB, 10 MB + 1 byte y 12 MB usan MockMvc en memoria: el rechazo del contenedor **no** se midió con una subida HTTP real (informe §5, punto 2).
- Sin cuota por organización: un usuario con `EVIDENCIAS_GESTIONAR` puede llenar el disco hasta el límite del sistema.
- Sin paginación del listado; el listado carga todas las evidencias del incidente.
- El archivo completo se carga en memoria (tope de 10 MB por archivo).
- El listado hace una consulta a `usuarios` por evidencia (N+1).
- Sin `fsync` antes del `move` atómico: un corte de energía puede dejar el archivo sin sincronizar.
- Los enlaces simbólicos del directorio no se resuelven (`toRealPath`); la comprobación se basa en prefijos normalizados.
- La decodificación UTF-8 se hace sobre el archivo completo.
- `cambiarEstado` no tiene bloqueo de concurrencia y se permite en incidentes cerrados (decisión D72; sin prueba concurrente).

**Pendientes:**
- Decidir la procedencia/origen y, si se requiere, proponer el cambio de esquema con aprobación.
- Cuota, paginación, cifrado en reposo (o su delegación documentada al despliegue).
- Prueba manual en navegador y HTTP real; ejecutar O02 con respaldo; añadir la carpeta Postman y reimportar.
- Limitaciones de logotipos compartidas con este módulo (ver `GUIA_COMPLETA_MODULO_ORGANIZACION.md` §14).

---

## 15. Defensa académica

1. **¿Qué es una evidencia en IncideSec?** Un archivo guardado en almacenamiento privado y asociado a un incidente. Sus metadatos están en `evidencias`. Una señal de correo o de Wazuh no es una evidencia; no está implementada.
2. **¿Cómo se garantiza que el archivo no cambió?** Se guarda el SHA-256 al recibirlo y se vuelve a calcular en cada descarga. Si no coincide, el servidor responde error y no entrega el archivo (`EvidenciaService.descargar`).
3. **¿Por qué no se convierte el archivo a PDF o a PNG?** Porque la cadena de custodia exige el archivo original sin modificar. Recodificar cambiaría su huella.
4. **¿Cómo se decide el tipo de archivo?** Por la firma del contenido. La extensión y el `Content-Type` del cliente no bastan.
5. **¿Por qué se descarga siempre como adjunto?** Para que el navegador no interprete un HTML o un SVG subido. Se añaden `nosniff` y CSP `sandbox`.
6. **¿El nombre del cliente define la ruta del archivo?** No. La ruta la genera el servidor con UUID. El nombre solo se muestra, saneado.
7. **¿Por qué el historial no muestra el nombre del archivo?** Porque quien lee el historial tiene `INCIDENTES_LEER`, pero no necesariamente `EVIDENCIAS_LEER`. El historial guarda solo el identificador.
8. **¿Qué pasa si falla la base de datos después de guardar el archivo?** Un callback de transacción borra el archivo en el rollback.
9. **¿Por qué los directorios de logotipos y evidencias son distintos?** Para separar datos con distintos riesgos y permisos de operación. Ambos se validan al arrancar: absolutos, fuera del repositorio y sin carpetas públicas.
10. **¿Puede una organización ver evidencias de otra?** No. La organización sale de la sesión; un recurso ajeno responde 404.
11. **¿Se pueden modificar las evidencias después de subirlas?** No el archivo ni los metadatos básicos. Solo cambian el estado de conservación y la fecha de retención.
12. **¿Se puede subir una evidencia a un incidente cerrado?** No (409). Sí se pueden consultar, descargar y cambiar su estado de conservación.
13. **¿Qué significa VALIDADO aquí?** Nada todavía. Hay pruebas automatizadas citadas, pero no HTTP real, Postman ni prueba en navegador.
14. **¿Está la procedencia de las evidencias registrada?** No. El esquema no tiene esas columnas. Es una brecha documentada.
15. **¿Por qué no se usa un almacenamiento externo (bucket)?** Para no añadir dependencias en un hito de pocos archivos. Es la misma decisión que para logotipos (D63), con directorios privados separados (D71).

---

## 16. Checklist de cierre del módulo

- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias, integración y de componente ejecutadas con cifras citadas: informe `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` (0 fallos)
- [ ] Colección Postman actualizada y ejecutada (actualizada: **no**; ejecutada: **no**)
- [x] Sin secretos en archivos, logs ni capturas (verificado en la documentación del módulo)
- [x] Esquema respetado (sin columnas ni relaciones inventadas)
- [x] Permiso `EVIDENCIAS_*` concedido al ADMIN de laboratorio A y B (O02 ejecutado el 2026-11-09; verificado en solo lectura)
- [ ] Prueba manual en navegador y HTTP real
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D67 a D75)

---

## 17. Diagramas de estado

Los diagramas de componentes, alta y descarga están en §4.1, §8.1 y §8.2.
