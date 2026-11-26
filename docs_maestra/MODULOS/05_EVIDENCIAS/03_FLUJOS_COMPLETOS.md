# 05_EVIDENCIAS — Flujos completos

> Documento central de conexiones del bloque (`doc-sync-incidesec`: las conexiones entre componentes se actualizan **aquí**, no en archivos nuevos). Verificado el 2026-11-25 en `main` (`2709d22`) leyendo el código; ningún flujo se ejecutó. Los diagramas están en sintaxis Mermaid; **no se comprobó** que se rendericen.
>
> Los números de línea son del código fuente a esa fecha; la referencia estable es el nombre del método.

| Flujo | Qué recorre |
|---|---|
| E-00 | Comunes a todos los endpoints (sesión, CSRF, permiso, organización) |
| E-01 | Subir una evidencia |
| E-02 | Listar y consultar |
| E-03 | Descargar y verificar la huella |
| E-04 | Cambiar el estado de conservación |
| E-05 | Arranque y configuración del almacén |
| E-06 | Falla y `rollback`: qué queda en disco y en la base |
| E-07 | Lo que ve quien solo tiene `INCIDENTES_LEER` (historial) y lo que lee la IA |
| E-08 | Aislamiento entre organizaciones: los cuatro cierres |

## E-00. Comunes

1. El navegador envía la cookie de sesión HttpOnly (`credentials: 'include'`) y, en `POST`/`PATCH`, la cabecera `X-XSRF-TOKEN` (`shared/api/http.ts:98-101`).
2. `seguridad` convierte la cookie en un `UsuarioAutenticado(usuarioId, organizacionId, sesionId, correo, nombre)` (valida la sesión en la base en cada petición) o responde `401`.
3. `@PreAuthorize("hasAuthority('PERM_EVIDENCIAS_…')")` del método; sin la autoridad → `403 ACCESO_DENEGADO`.
4. Un UUID de la ruta con mal formato → `400 SOLICITUD_INVALIDA` (`GlobalExceptionHandler`).
5. **La organización nunca viaja en la petición:** `actor.organizacionId()`.
6. (Las pruebas `EvidenciasIT` usan `Authorization: Bearer`, no la cookie; la cookie y el CSRF no tienen prueba en este módulo: H-EVI-13.)

## E-01. Subir una evidencia

```mermaid
sequenceDiagram
  actor U as Persona (EVIDENCIAS_GESTIONAR)
  participant FE as EvidenciasPanel.elegir
  participant API as evidenciasApi.subir
  participant C as EvidenciaController.registrar
  participant S as EvidenciaService.registrar
  participant V as EvidenciaValidador
  participant A as EvidenciaAlmacen
  participant DB as PostgreSQL
  U->>FE: elige un archivo
  FE->>FE: vacío? > 10 MB? (aviso sin llamar al servidor)
  FE->>API: FormData{archivo}
  API->>C: POST multipart + cookie + X-XSRF-TOKEN
  C->>C: @PreAuthorize; size > 10 MB → 413
  C->>S: registrar(actor, incidenteId, bytes, nombre)
  S->>DB: incidente de la organización (deleted_at IS NULL) → 404
  S->>S: incidente final → 409; almacén no configurado → 503
  S->>V: nombreSeguro + analizar (firmas) → 400/413/415
  S->>A: guardar → {org}/{inc}/{uuid}.dat (temporal + move atómico)
  S->>S: alTerminar(rollback → borrar archivo)
  S->>DB: INSERT evidencias (saveAndFlush)
  S->>DB: INSERT acciones_seguimiento EVIDENCIA_REGISTRADA
  S->>DB: INSERT eventos_auditoria EVIDENCIA_REGISTRADA
  S-->>C: EvidenciaResponse
  C-->>API: 201 JSON
  API-->>FE: Evidencia
  FE->>FE: invalida ['evidencias', id] y ['incidentes','acciones', id]
```

| Paso | Dónde | Resultado |
|---:|---|---|
| 1 | `EvidenciasPanel.elegir` (`:49-63`) | Limpia el `<input>`; `size === 0` → aviso «El archivo está vacío.»; `size > 10 MB` → «El archivo supera los 10 MB.». Sin llamada |
| 2 | `evidenciasApi.subir` (`:9-13`) | `FormData` con la parte `archivo`; sin `Content-Type` manual |
| 3 | `EvidenciaController.registrar` (`:48-62`) | `@PreAuthorize`; `getSize() > MAX_BYTES` → 413; `getBytes()` |
| 4 | `EvidenciaService.registrar` (`:64-87`) | Orden de errores: **404** (incidente) → **409** (incidente final) → **503** (sin almacén) → nombre seguro → **400/413/415** (contenido) |
| 5 | `EvidenciaAlmacen.guardar` | Archivo nuevo con nombre UUID; si falla → `500 ALMACENAMIENTO_FALLIDO` |
| 6 | `saveAndFlush` | `INSERT` con tamaño real y SHA-256 calculados por el servidor |
| 7 | `historial` y `auditoria.registrarAtomico` | Una fila en cada tabla, **en la misma transacción** |
| 8 | Respuesta | `201` con `EvidenciaResponse` (sin ruta ni organización) |
| 9 | `useMut.onSuccess` | Relee la lista y el historial del incidente; aviso «Evidencia registrada.» |

| Respuesta | Cuándo |
|---|---|
| 201 | Alta correcta |
| 400 `ARCHIVO_INVALIDO` | Vacío (o lectura imposible) |
| 401 / 403 | Sin sesión / sin `EVIDENCIAS_GESTIONAR` / CSRF |
| 404 | Incidente inexistente, ajeno o con borrado lógico |
| 409 `INCIDENTE_CERRADO` | Incidente CERRADO o FALSO_POSITIVO |
| 413 `ARCHIVO_DEMASIADO_GRANDE` | > 10 MB (controlador o contenedor) |
| 415 `TIPO_NO_PERMITIDO` | Contenido no admitido |
| 503 `ALMACENAMIENTO_NO_CONFIGURADO` | Sin `INCIDESEC_EVIDENCIAS_DIR` |
| 500 `ALMACENAMIENTO_FALLIDO` | Error de disco o ruta no válida |

**Nota (H-EVI-02):** en la interfaz, los textos de 415, 413, 400 y 500 de este flujo son los de logotipos.

## E-02. Listar y consultar

1. `useEvidencias(incidenteId, lee)` solo consulta si el usuario tiene `EVIDENCIAS_LEER` (`EvidenciasPanel.tsx:43`); sin permiso, el panel ni se muestra.
2. `GET /api/incidentes/{id}/evidencias` → `EvidenciaService.listar`: valida el incidente (404 si no es suyo) y llama a `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc`.
3. Por cada fila, `respuesta` busca el nombre de quien subió con `usuarios.findById` filtrando por la organización (H-EVI-01).
4. La interfaz pinta una `Tarjeta` por evidencia: nombre, estado, retención, tamaño, tipo, fecha, autor y SHA-256.
5. `GET /{id}` (`obtener`) existe en el backend, sin llamador en el frontend.

Respuestas: 200 (lista, posiblemente `[]`), 401, 403, 404.

## E-03. Descargar y verificar la huella

```mermaid
sequenceDiagram
  participant T as Tarjeta.descargar
  participant C as EvidenciaController.descargar
  participant S as EvidenciaService.descargar
  participant A as EvidenciaAlmacen.leer
  participant DB as PostgreSQL
  T->>C: GET /{id}/archivo (cookie)
  C->>S: descargar(actor, incidenteId, id)
  S->>DB: evidencia de la organización e incidente → 404
  S->>A: leer(org, inc, ruta, 10 MB)
  A-->>S: bytes | null | ApiException
  S->>S: null → 500; SHA-256 o tamaño distintos → 500
  S->>DB: INSERT eventos_auditoria EVIDENCIA_DESCARGADA
  S-->>C: Archivo(bytes, nombre, sha256)
  C-->>T: 200 octet-stream + attachment + nosniff + CSP sandbox + X-Evidencia-Sha256 + ETag + no-store
  T->>T: SHA-256 local (crypto.subtle) y comparación
  T->>T: enlace blob: temporal → descarga del archivo
```

| Paso | Dónde | Resultado |
|---:|---|---|
| 1 | `evidenciasApi.descargar` | `GET` con `blob: true` (cookie, sin `Authorization`) |
| 2 | `EvidenciaService.descargar` (`:103-118`) | `evidencia(...)`; `almacen.leer(..., MAX_BYTES)` |
| 3 | Comprobaciones | `datos == null` → log `EVIDENCIA_ARCHIVO_AUSENTE`; hash o tamaño distintos → log `EVIDENCIA_INTEGRIDAD_FALLIDA`; ambos → `500 EVIDENCIA_NO_DISPONIBLE` |
| 4 | Auditoría | Solo si se verificó: `EVIDENCIA_DESCARGADA` con `incidente:<uuid>` (sin nombre ni ruta) |
| 5 | Controlador | Cabeceras defensivas (ver `ARCHIVOS/05` §5) |
| 6 | Navegador (`Tarjeta.descargar`, `:111-134`) | Calcula el SHA-256, crea un `Blob` URL, dispara la descarga con el nombre original y avisa: coincide / **no** coincide / no se pudo calcular |

| Respuesta | Cuándo |
|---|---|
| 200 | Archivo íntegro |
| 401 / 403 | Sin sesión / sin `EVIDENCIAS_LEER` |
| 404 | Evidencia o incidente ajeno o inexistente |
| 500 `EVIDENCIA_NO_DISPONIBLE` | Archivo ausente, alterado, de otro tamaño o de ruta manipulada |

## E-04. Cambiar el estado de conservación

1. `Tarjeta.aplicar` envía `{ estado, retencionHasta? }` (`retencionHasta` = fin del día elegido en hora local, en UTC, solo con RETENIDA).
2. `PATCH …/estado`: `@Valid` rechaza un `estado` ausente o fuera de la lista (400 `VALIDACION_FALLIDA`).
3. `EvidenciaService.cambiarEstado`: 404 si no es suyo; **400** si hay fecha con un estado distinto de RETENIDA o la fecha no es futura; si estado y retención no cambian, responde sin escribir nada (idempotente); si cambian: `UPDATE`, acción `EVIDENCIA_ESTADO` e evento `EVIDENCIA_ESTADO_CAMBIADO` (`DE:…,A:…`).
4. El panel muestra «Estado actualizado.» y relee lista e historial.

Respuestas: 200, 400, 401, 403, 404. Se permite sobre incidentes cerrados.

## E-05. Arranque y configuración del almacén

1. `backend/scripts/almacen.ps1` (lanzadores de Windows) define `INCIDESEC_EVIDENCIAS_DIR` si falta, la valida (absoluta, fuera del repositorio y de OneDrive, no pública, distinta de la de logotipos), la crea y prueba la escritura.
2. Spring lee `incidesec.evidencias.directorio=${INCIDESEC_EVIDENCIAS_DIR:}` y construye `EvidenciaAlmacen`.
3. Vacía → `base = null`: el alta responde 503, el resto funciona. Con valor → `validarBase`: relativa, dentro del repositorio git o bajo carpeta pública → `IllegalStateException` y **la aplicación no arranca**.
4. Cada petición posterior re-valida la ruta de cada archivo (`resolver`).

## E-06. Falla y `rollback`

| Dónde falla `registrar` | Estado del disco | Estado de la base |
|---|---|---|
| Antes de `guardar` (incidente, estado, almacén, validación) | Nada | Nada |
| Durante `guardar` | Temporal `.part` borrado en `finally` | Nada |
| Después de `guardar`, antes del `COMMIT` (p. ej. `saveAndFlush` falla) | `afterCompletion(STATUS_ROLLED_BACK)` borra el archivo | `rollback`: ni evidencia, ni historial, ni auditoría |
| El proceso se cae entre `guardar` y `COMMIT` | **Archivo huérfano** (H-EVI-08) | Nada |
| Tras el `COMMIT` | Archivo conservado | Los tres registros |

`STATUS_UNKNOWN` no borra (se prefiere conservar). Esta rama no tiene prueba directa (H-EVI-13).

## E-07. Historial visible y lectura de la IA

- **Historial:** `acciones_seguimiento` lo lee quien tiene `INCIDENTES_LEER` (`GET /api/incidentes/{id}/acciones`). Las acciones `EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` solo llevan el identificador de la evidencia y el tamaño o el cambio de estado, **nunca el nombre ni la huella**, porque esa persona puede no tener `EVIDENCIAS_LEER` (`EvidenciasIT.cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo`). Un usuario no puede crear esas acciones a mano (`TIPO_RESERVADO`).
- **Auditoría:** `eventos_auditoria` guarda alta, **cada descarga** y cada cambio de estado, con el actor.
- **IA:** el asistente lee `nombre_original`, `estado` y `creada_at` con SQL propio (`IaRepositorio.evidencias`) solo si quien pregunta tiene `EVIDENCIAS_LEER` (`ChatService.java:811`). No lee ni el contenido ni la ruta.

## E-08. Aislamiento entre organizaciones

| Cierre | Dónde |
|---|---|
| 1. La organización sale del principal | `EvidenciaService` (`actor.organizacionId()`) |
| 2. Toda consulta la lleva | `EvidenciaRepository` (nombres derivados) y `IncidenteRepository` |
| 3. La base lo impone | FK compuestas `(organizacion_id, incidente_id)` y `(organizacion_id, subida_por)` |
| 4. El disco lo impone | `EvidenciaAlmacen.resolver`: ruta `{org}/{inc}/…` y `startsWith` |
| Respuesta uniforme | `404 NO_ENCONTRADO` para lo ajeno y lo inexistente |

Probado por lectura de `EvidenciasIT.unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` y `EvidenciaAlmacenTest.guardaLee…`; no ejecutado en esta tarea.

## Cómo explicarlo en voz alta (1 minuto)

«Al subir, el navegador envía el archivo; el controlador comprueba el permiso y el tamaño; el servicio comprueba que el incidente es de la organización de la sesión y está abierto, identifica el tipo por el contenido, guarda el archivo con un nombre que genera el servidor y, en la misma transacción, inserta la fila con su huella, el historial y la auditoría. Si algo falla, la transacción se revierte y el archivo se borra. Al descargar, el servidor relee el archivo, recalcula la huella y solo entrega si coincide; la entrega es siempre un adjunto, y cada descarga queda auditada. El navegador además recalcula la huella y avisa.»

## Preguntas difíciles

1. *¿Qué pasa si falla el `INSERT` después de guardar el archivo?* Rollback de la transacción y `afterCompletion(STATUS_ROLLED_BACK)` borra el archivo; si el proceso muere antes, queda huérfano (H-EVI-08).
2. *¿Se audita una descarga que falla por integridad?* No: la auditoría se escribe después de verificar; el fallo solo deja un log `EVIDENCIA_INTEGRIDAD_FALLIDA`.
3. *¿Por qué `409` y no `404` en un incidente cerrado?* El incidente existe; lo que no se permite es agregar evidencias hasta reabrirlo.
4. *¿Quién puede ver el nombre del archivo?* Quien tiene `EVIDENCIAS_LEER` (lista y detalle); el historial y la auditoría no lo incluyen.
5. *¿La verificación de huella del navegador protege algo?* Es informativa: compara con el hash que informa la misma API. La verificación fuerte es la del servidor.

## Errores conceptuales a evitar

- Decir que el archivo se guarda dentro de la transacción de la base: el disco no es transaccional; se compensa con el borrado en `rollback`.
- Decir que una descarga fallida queda auditada como entregada.
- Decir que las pruebas de esta tarea comprobaron estos flujos: solo se leyó el código.
