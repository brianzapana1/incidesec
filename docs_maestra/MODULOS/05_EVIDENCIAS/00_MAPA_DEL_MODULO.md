# 05_EVIDENCIAS — Mapa del módulo

> **Estado documental (2026-11-25):** bloque creado sobre el código de `main` en `2709d22`. El paquete Java no cambia desde `f885f93` (2026-11-09); las pruebas y el frontend, desde `5728ce7` (2026-11-09).
> - **Revisión documentada:** `2709d225b9ea…` (HEAD al iniciar). Al terminar, `HEAD` era `8f3c21a` (6 commits de SMTP/IA posteriores); `git diff --stat 2709d22 HEAD` sobre `evidencias/**` (backend, pruebas y frontend), `db/`, `seguridad/`, `ia/repositorio/IaRepositorio.java` y `i18n/` no mostró cambios, y las líneas de `application.properties` citadas (92–99) no se desplazaron. Las referencias a `2709d22` del bloque siguen vigentes.
> - El inventario se verificó con `javap -p` (JDK 21, `C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre `backend/target/classes`, compilado el 2026-11-17 20:48, **después** de la última modificación de las fuentes (2026-11-09). Ver `06_INDICE_METODOS_Y_COBERTURA.md` §0.
> - **Estado del código:** IMPLEMENTADO. Hay pruebas automatizadas (`ARCHIVOS/08_PRUEBAS.md`); **en esta tarea no se ejecutó ninguna**.
> - **No VALIDADO** con HTTP real, navegador ni Postman (`docs/estado/PLAN_TRABAJO_PENDIENTE.md` línea 663).
> - Para operar necesita `INCIDESEC_EVIDENCIAS_DIR`; sin ella el alta responde `503 ALMACENAMIENTO_NO_CONFIGURADO`.

## 1. Qué es el paquete `evidencias` (y qué no es)

El paquete `com.incidesec.backend.evidencias` guarda **archivos adjuntos a un incidente** (capturas, PDF, registros, capturas de red) como **evidencia con cadena de custodia**: el archivo se guarda **sin modificar** en un directorio privado, su **SHA-256** se registra y se vuelve a verificar al descargarlo, y cada alta, descarga y cambio de estado queda en la auditoría. Una evidencia **es un archivo**: las señales externas (correo, Wazuh) viven en `senales` / `incidente_senal` (Javadoc de `Evidencia`).

| Tema | Dónde vive realmente | Documentación |
|---|---|---|
| Incidentes (existencia, estado final, borrado lógico), historial (`acciones_seguimiento`) | Módulo `incidentes` | `03_INCIDENTES` (pendiente) |
| Sesión, permisos `PERM_*`, `ApiException`, `GlobalExceptionHandler`, `AuditoriaService` | `seguridad` | `../01_SEGURIDAD/` |
| `AlmacenPrivado` (validación del directorio), `LogoAlmacen` | `organizaciones` | `../02_ORGANIZACIONES/` |
| Lectura de nombre y estado de evidencias por el asistente | `ia/repositorio/IaRepositorio`, `ChatService` | `10_IA_BACKEND` (pendiente) |

**Lo que el módulo NO hace:**
- no borra evidencias (ni la fila ni el archivo), no las edita ni las reemplaza;
- no cifra los archivos en reposo (H-EVI-07);
- no hace cumplir la retención (H-EVI-06): `RETENIDA` y su fecha son metadatos;
- no analiza malware ni la estructura interna de un PDF (H-EVI-17);
- no pagina el listado ni limita la cantidad (H-EVI-01, H-EVI-14).

## 2. Arquitectura del módulo

```mermaid
flowchart LR
  FE["Frontend features/evidencias<br>(evidenciasApi, useEvidencias, EvidenciasPanel)<br>dentro de IncidentDetailPage"] -- "HTTPS + cookie de sesión<br>+ X-XSRF-TOKEN en POST/PATCH" --> C
  subgraph EVI["Paquete evidencias (7 archivos de producción)"]
    C["web/EvidenciaController<br>/api/incidentes/{id}/evidencias"]
    D["web/dto/EvidenciaDtos<br>(2 records)"]
    S["servicio/EvidenciaService<br>@Transactional"]
    V["servicio/EvidenciaValidador<br>(firmas, nombre seguro)"]
    A["servicio/EvidenciaAlmacen<br>(disco privado)"]
    R["repositorio/EvidenciaRepository<br>(Spring Data JPA)"]
    E["entidad/Evidencia"]
  end
  C --> S
  C -.usa tipos.-> D
  S --> V
  S --> A
  S --> R
  R --> E
  S -- "IncidenteRepository, AccionSeguimientoRepository,<br>UsuarioRepository, EstadoIncidente,<br>AuditoriaService.registrarAtomico, ApiException" --> EXT["incidentes / seguridad"]
  R -- "JPA" --> DB[("PostgreSQL: evidencias (V1)<br>+ acciones_seguimiento, eventos_auditoria")]
  A -- "NIO.2" --> DISCO[("Directorio privado<br>INCIDESEC_EVIDENCIAS_DIR<br>{org}/{inc}/{uuid}.dat")]
  A -. "validarBase al arrancar" .-> AP["organizaciones/AlmacenPrivado"]
  IA["ia (SQL propio)"] -.lee.-> DB
```

(Diagrama en sintaxis Mermaid; **no se comprobó** que se renderice en el visor que se use.)

## 3. Endpoints

Base: **`/api/incidentes/{incidenteId}/evidencias`**.

| Método y ruta | Autorización | Servicio | Respuesta correcta | Errores propios |
|---|---|---|---|---|
| `POST /` (`multipart`, parte `archivo`) | `PERM_EVIDENCIAS_GESTIONAR` | `registrar` | `201 EvidenciaResponse` | `413 ARCHIVO_DEMASIADO_GRANDE`, `400 ARCHIVO_INVALIDO`, `415 TIPO_NO_PERMITIDO`, `404 NO_ENCONTRADO`, `409 INCIDENTE_CERRADO`, `503 ALMACENAMIENTO_NO_CONFIGURADO`, `500 ALMACENAMIENTO_FALLIDO` |
| `GET /` | `PERM_EVIDENCIAS_LEER` | `listar` | `200 List<EvidenciaResponse>` | `404 NO_ENCONTRADO` |
| `GET /{id}` | `PERM_EVIDENCIAS_LEER` | `obtener` | `200 EvidenciaResponse` | `404 NO_ENCONTRADO` |
| `GET /{id}/archivo` | `PERM_EVIDENCIAS_LEER` | `descargar` | `200` binario | `404 NO_ENCONTRADO`, `500 EVIDENCIA_NO_DISPONIBLE` |
| `PATCH /{id}/estado` | `PERM_EVIDENCIAS_GESTIONAR` | `cambiarEstado` | `200 EvidenciaResponse` | `400 VALIDACION_FALLIDA`/`SOLICITUD_INVALIDA`, `404 NO_ENCONTRADO` |

Comunes (los pone `seguridad`): `401` sin sesión, `403 ACCESO_DENEGADO` sin el permiso, `403` por CSRF en `POST`/`PATCH` con cookie, `400 SOLICITUD_INVALIDA` si un UUID no lo es. **Ningún endpoint recibe un `organizacionId`.**

## 4. Ciclo de una evidencia

```mermaid
stateDiagram-v2
  [*] --> VIGENTE: registrar (archivo + fila + historial + auditoría)
  VIGENTE --> RETENIDA: cambiarEstado (fecha futura opcional)
  VIGENTE --> ARCHIVADA: cambiarEstado
  RETENIDA --> VIGENTE: cambiarEstado
  RETENIDA --> ARCHIVADA: cambiarEstado
  ARCHIVADA --> VIGENTE: cambiarEstado
  ARCHIVADA --> RETENIDA: cambiarEstado
  RETENIDA --> RETENIDA: cambiar la fecha
```

- No hay máquina de estados: cualquier estado puede pasar a cualquier otro (H-EVI-06). El estado no restringe la descarga ni la lectura.
- No existe estado ni endpoint de eliminación.
- Un incidente en estado final (CERRADO o FALSO_POSITIVO) **no admite altas**, pero sí consultas, descargas y cambios de estado de conservación.

## 5. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | Archivos, tipos, responsabilidades, tablas, permisos, frontend y pruebas |
| `02_MAPA_DE_DEPENDENCIAS.md` | Dependencias internas, salientes y entrantes, verificadas con `import` y `Grep` |
| `03_FLUJOS_COMPLETOS.md` | **Documento central de conexiones:** E-00 a E-08 |
| `04_HALLAZGOS.md` | H-EVI-01 a H-EVI-19, sin corregir |
| `05_PREGUNTAS_DE_DEFENSA.md` | 12 preguntas con respuestas verificadas |
| `06_INDICE_METODOS_Y_COBERTURA.md` | 11 tipos de backend (+ 1 clase anónima), 53 métodos y 17 funciones de frontend |
| `07_CONCEPTOS_CLAVE.md` | Conceptos con definición simple, técnica y aplicación |
| `ARCHIVOS/01_ENTIDAD_Y_REPOSITORIO.md` | `Evidencia` (16) y `EvidenciaRepository` (2) |
| `ARCHIVOS/02_ALMACEN.md` | `EvidenciaAlmacen` (7) |
| `ARCHIVOS/03_VALIDADOR.md` | `EvidenciaValidador` (8) |
| `ARCHIVOS/04_SERVICIO.md` | `EvidenciaService` (13) |
| `ARCHIVOS/05_CONTROLADOR_Y_DTOS.md` | `EvidenciaController` (6) y `EvidenciaDtos` (1) |
| `ARCHIVOS/06_SQL_Y_CONFIGURACION.md` | Tabla `evidencias` de V1, `application.properties`, variable de entorno y lanzadores |
| `ARCHIVOS/07_FRONTEND.md` | `features/evidencias` (17 funciones) |
| `ARCHIVOS/08_PRUEBAS.md` | 4 + 4 + 14 + 17 = 39 casos descritos y 7 peticiones de Postman |

## 6. Regla de sincronización

Cualquier cambio en `backend/src/main/java/com/incidesec/backend/evidencias/**`, en la tabla `evidencias` de V1, en `incidesec.evidencias.directorio` o en `frontend/src/features/evidencias/**` se refleja con `/doc-sync-incidesec` en la sección del método en `ARCHIVOS/`, su fila en `06_INDICE_METODOS_Y_COBERTURA.md` y el flujo afectado en `03_FLUJOS_COMPLETOS.md`. Si cambia la tabla `evidencias`, revisar también `ia/repositorio/IaRepositorio` (H-EVI-12). Si cambian los códigos de error, revisar `frontend/src/i18n/locales/{es,en}.ts` (H-EVI-02).

## 7. Cómo explicarlo en voz alta (1 minuto)

«El módulo `evidencias` guarda archivos adjuntos a un incidente como evidencia con cadena de custodia. Al subir, el servidor identifica el tipo por el contenido y no por la extensión, genera él mismo el nombre y la ruta del archivo, lo guarda sin modificar en una carpeta privada y registra su huella SHA-256. Al descargar, vuelve a calcular la huella y, si no coincide, responde error en vez de entregar el archivo. Todo se filtra por la organización de la sesión, y cada alta, descarga y cambio de estado queda en el historial y en la auditoría. La descarga siempre es un adjunto sin interpretación. Hoy está probado de forma automatizada, pero no validado con HTTP real ni en navegador.»

## 8. Preguntas difíciles

1. *¿Cómo evitas que suban un ejecutable renombrado a `.pdf`?* Se mira el contenido: un `MZ…` no es PDF, PNG, JPEG, WebP, pcap ni texto UTF-8 válido; responde `415 TIPO_NO_PERMITIDO`.
2. *¿Qué impide leer el archivo de otra organización?* La organización sale de la sesión; las consultas la incluyen; las FK compuestas lo imponen en la base; y el almacén exige que la ruta empiece por `{org}/{incidente}/`. Lo ajeno responde 404.
3. *¿Qué prueba la huella SHA-256?* Que el archivo en disco coincide con lo registrado en la base; no protege si alguien cambia ambos (H-EVI-05).
4. *¿Se pueden borrar evidencias?* No: no hay endpoint, y las FK son `RESTRICT`.
5. *¿Está validado?* Está implementado y probado de forma automatizada; no está validado con HTTP real ni navegador.

## 9. Errores conceptuales a evitar

- Decir que la extensión o el `Content-Type` del cliente deciden el tipo.
- Decir que la retención impide el borrado o la lectura (solo es un dato).
- Decir que las evidencias están cifradas.
- Confundir cobertura documental (53/53) con cobertura de pruebas (no medida).
