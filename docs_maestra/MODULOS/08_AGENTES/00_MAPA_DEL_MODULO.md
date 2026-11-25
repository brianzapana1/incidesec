# 08_AGENTES — Mapa del módulo

> **Estado documental (2026-11-25):** bloque creado sobre el código de `main` en `b4b71e8`. El paquete no cambia desde `d38d8f0` (2026-11-13).
> - El inventario se verificó con `javap -p` (JDK 21, `C:\Program Files\Java\jdk-21\bin\javap.exe`) sobre `backend/target/classes`, compilado el 2026-11-17 20:48, **después** de la última modificación de las fuentes (2026-11-13 15:32). Ver `06_INDICE_METODOS_Y_COBERTURA.md` §0.
> - **Estado del código:** IMPLEMENTADO. Hay pruebas automatizadas (`ARCHIVOS/07_PRUEBAS.md`); **en esta tarea no se ejecutó ninguna** (no se modificó código).
> - **Tabla `agentes_wazuh` (V5):** aplicada en `Incidesec_test` por la estrategia C el 2026-11-10 (`CLAUDE.md`, sección «Base de datos»); `incidesec_dev` sigue en 34 tablas, sin V5. Incluida en el SQL de instalación nueva de 47 tablas.
> - **No VALIDADO** con HTTP real, navegador ni Postman en esta tarea.

## 1. Qué es el paquete `agentes` (y qué no es)

El paquete `com.incidesec.backend.agentes` lleva el **registro administrativo** de los agentes Wazuh de cada organización. Un **agente Wazuh** es el programa que se instala en un equipo (un servidor, una PC) y envía eventos de seguridad a un servidor Wazuh. IncideSec no instala agentes ni habla con ellos: solo decide **cuáles acepta** como fuente de alertas de cada organización.

El módulo responde a una sola pregunta de negocio: **«¿esta organización autorizó a este agente, de esta fuente Wazuh, a producir señales suyas?»**. Para ello administra un ciclo de vida con cuatro estados (`SOLICITADO`, `APROBADO`, `RECHAZADO` y `REVOCADO`, ver §4).

| Tema | Dónde vive realmente | Documentación |
|---|---|---|
| Fuentes de integración (`fuentes_integracion`, tipo `WAZUH`, `endpoint_publico`) | `integraciones/repositorio/FuenteRepositorio` | `../07_INTEGRACIONES/ARCHIVOS/03_FUENTES.md` |
| Quién puede incorporar un agente (instancia compartida o dedicada, asignaciones del operador) | `integraciones/servicio/VinculacionWazuh` y `AsignacionesWazuh` | `../07_INTEGRACIONES/ARCHIVOS/09_WAZUH_VINCULACION_Y_VERIFICACION.md` |
| Descarga de alertas de los agentes aprobados y su estado de conexión | `integraciones/servicio/WazuhPullService` (`aprobados`, `registrarEstados`) | `../07_INTEGRACIONES/ARCHIVOS/08_WAZUH_PULL.md` |
| Reautenticación por contraseña | `seguridad/servicio/PoliticaAutenticacionService.reautenticar` | `../01_SEGURIDAD/ARCHIVOS/08_POLITICA_AUTENTICACION.md` |
| Auditoría (`eventos_auditoria`) | `seguridad/servicio/AuditoriaService` | `../01_SEGURIDAD/ARCHIVOS/10_ERRORES_Y_AUDITORIA.md` (también `ApiException` y `GlobalExceptionHandler`) |
| Inventario de activos (`activos`) | Tabla de V1; el módulo `agentes` solo la **consulta** (`existeActivo`) | `16_BASE_DATOS` (pendiente) |

Este bloque documenta **solo** lo que existe en el paquete, su tabla, sus pruebas y su pantalla. Lo de la tabla anterior se cita y **no** se repite.

**Lo que el módulo NO hace:**
- no se conecta a Wazuh (eso es `WazuhPullService`);
- no guarda claves de inscripción, contraseñas ni tokens (la tabla no tiene columnas para ello; lo comprueba `AgentesWazuhMigracionIT.noHayColumnasParaSecretosYElRollbackLaElimina`);
- no identifica un agente por su nombre, IP, *hostname* o grupo: la identidad confiable es el par **(fuente, id técnico del agente)** con vinculación `APROBADO`.

## 2. Arquitectura del módulo

```mermaid
flowchart LR
  FE["Frontend<br>features/agentes<br>(agentesApi, useAgentes, useAccionAgente, AgentesPage)"] -- "HTTPS + cookie de sesión<br>+ X-XSRF-TOKEN" --> C
  subgraph AG["Paquete agentes (4 archivos)"]
    C["web/AgenteController<br>/api/integraciones/agentes-wazuh"]
    D["web/dto/AgenteDtos<br>(6 records: solo datos)"]
    S["servicio/AgenteService<br>@Transactional"]
    R["repositorio/AgenteRepositorio<br>(JdbcTemplate, SQL a mano)"]
  end
  C --> S
  C -.usa tipos.-> D
  S --> R
  R -.devuelve.-> D
  S -- "FuenteRepositorio.porId / bloquearInstancia" --> INT["integraciones"]
  S -- "AsignacionesWazuh.instancia (estático)<br>VinculacionWazuh.autorizado" --> INT
  INT -- "WazuhPullService: AgenteRepositorio.listar / registrarConexion" --> R
  S -- "PoliticaAutenticacionService.reautenticar<br>AuditoriaService.registrar / registrarDetalle" --> SEG["seguridad"]
  R -- "JDBC" --> DB[("PostgreSQL<br>agentes_wazuh (V5)<br>+ lectura de fuentes_integracion y activos")]
```

La flecha `INT → R` cierra el **ciclo de compilación** `agentes ↔ integraciones` (H-03, reverificado en `04_HALLAZGOS.md` H-AGE-01).

## 3. Endpoints

Base: **`/api/integraciones/agentes-wazuh`** (la ruta vive bajo `integraciones` aunque el código está en el paquete `agentes`).

| Método y ruta | Autorización | Servicio | Respuesta correcta | Errores propios |
|---|---|---|---|---|
| `GET /` (`estado`, `fuenteId`, `pagina`, `tamano` opcionales) | `PERM_AGENTES_LEER` | `listar` | `200` `PaginaResponse<AgenteResponse>` | `400 FILTRO_INVALIDO`, `503 AGENTES_NO_DISPONIBLE` |
| `GET /{id}` | `PERM_AGENTES_LEER` | `obtener` | `200` `AgenteResponse` | `404 NO_ENCONTRADO`, `503` |
| `POST /` (`SolicitarRequest`) | `PERM_AGENTES_SOLICITAR` | `solicitar` | `201` `AgenteResponse` en `SOLICITADO` | `400 VALIDACION_FALLIDA`, `400 FUENTE_NO_WAZUH`, `404` (fuente o activo), `409 AGENTE_NO_ASIGNADO`, `409 AGENTE_DUPLICADO`, `503` |
| `PUT /{id}/activo` (`ActivoRequest`) | `PERM_AGENTES_SOLICITAR` | `fijarActivo` | `200` | `404` (agente o activo), `409 ESTADO_INVALIDO`, `503` |
| `POST /{id}/aprobar` (`AprobarRequest`) | `PERM_AGENTES_APROBAR` + reautenticación | `aprobar` | `200` en `APROBADO` | `403 REAUTENTICACION_REQUERIDA`, `429 DEMASIADOS_INTENTOS`, `404`, `409 ESTADO_INVALIDO`, `409 AGENTE_SIN_ID`, `409 AGENTE_NO_ASIGNADO`, `409 AGENTE_DUPLICADO`, `503` |
| `POST /{id}/rechazar` (`RechazarRequest`) | `PERM_AGENTES_APROBAR` (sin reautenticación) | `rechazar` | `200` en `RECHAZADO` | `400`, `404`, `409 ESTADO_INVALIDO`, `503` |
| `POST /{id}/revocar` (`RevocarRequest`) | `PERM_AGENTES_APROBAR` + reautenticación | `revocar` | `200` en `REVOCADO` | `403`, `429`, `404`, `409 ESTADO_INVALIDO`, `503` |

Comunes a todos (los pone `seguridad`): `401` sin sesión, `403 ACCESO_DENEGADO` sin el permiso, `403` por CSRF en los métodos no seguros.

**Ningún endpoint recibe un `organizacionId`:** la organización sale siempre de `UsuarioAutenticado.organizacionId()`. Un agente de otra organización responde `404`, nunca `403` (no revela que existe).

## 4. Ciclo de vida de una vinculación

```mermaid
stateDiagram-v2
  [*] --> SOLICITADO: AgenteService.solicitar<br>(INSERT, default de la columna)
  SOLICITADO --> APROBADO: AgenteService.aprobar<br>(reautenticación + id técnico + A1)
  SOLICITADO --> RECHAZADO: AgenteService.rechazar<br>(motivo)
  APROBADO --> REVOCADO: AgenteService.revocar<br>(reautenticación + motivo)
  RECHAZADO --> [*]
  REVOCADO --> [*]
```

- La regla está **dos veces**: en Java (`AgenteService`, que comprueba el estado bajo `SELECT … FOR UPDATE`) y en PostgreSQL (trigger `fn_proteger_agente_wazuh` y los `CHECK` de la tabla). La de Java da errores claros (`409 ESTADO_INVALIDO`); la de la base protege de cualquier otro escritor.
- `RECHAZADO` y `REVOCADO` son **terminales**: para volver a usar el agente se crea **una solicitud nueva** (el índice único parcial `ux_agentes_wazuh_vigente` solo cuenta las filas `SOLICITADO` y `APROBADO`, así que el hueco queda libre y el historial se conserva).
- `estado_conexion` (`DESCONOCIDO`, `NUNCA_CONECTADO`, `CONECTADO` y `DESCONECTADO`) es **otro eje**: lo escribe `WazuhPullService` y no implica aprobación (un agente puede estar `SOLICITADO/CONECTADO`).

## 5. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | Archivos, tipos, responsabilidades, tabla, permisos, frontend y pruebas |
| `02_MAPA_DE_DEPENDENCIAS.md` | Dependencias internas y entre módulos, verificadas con `import`, `grep` y SQL |
| `03_FLUJOS_COMPLETOS.md` | **Documento central de conexiones:** recorrido común y flujos A-01 a A-09 |
| `04_HALLAZGOS.md` | H-03 reverificado (H-AGE-01) y H-AGE-02 a H-AGE-12, sin corregir |
| `05_PREGUNTAS_DE_DEFENSA.md` | Preguntas del panel con respuestas verificadas |
| `06_INDICE_METODOS_Y_COBERTURA.md` | Los 10 tipos y los 36 métodos y constructores explícitos, con su estado y documento |
| `07_CONCEPTOS_CLAVE.md` | Cada concepto técnico nuevo con definición, analogía, problema, alternativas y defensa |
| `ARCHIVOS/01_REPOSITORIO.md` | `AgenteRepositorio` (17 métodos y constructores, 2 lambdas, bloque `static`) |
| `ARCHIVOS/02_SERVICIO.md` | `AgenteService` (10 métodos y constructores, 8 lambdas) |
| `ARCHIVOS/03_CONTROLADOR.md` | `AgenteController` (8) |
| `ARCHIVOS/04_DTOS.md` | `AgenteDtos` y sus 6 records |
| `ARCHIVOS/05_SQL_V5_AGENTES_WAZUH.md` | `V5__agentes_wazuh.sql` (tabla, índices, 3 triggers, 2 funciones) y su rollback |
| `ARCHIVOS/06_FRONTEND.md` | `agentesApi.ts`, `useAgentes.ts`, `AgentesPage.tsx` y la ruta |
| `ARCHIVOS/07_PRUEBAS.md` | `AgenteServiceTest` (9), `AgentesIT` (6), `AgentesWazuhMigracionIT` (8), `agentes.test.tsx` (4) y las pruebas de `integraciones` que usan el módulo |

## 6. Regla de sincronización

Cualquier cambio en `backend/src/main/java/com/incidesec/backend/agentes/**`, en `backend/sql/propuestas/V5__agentes_wazuh*.sql` o en `frontend/src/features/agentes/**` se refleja con `/doc-sync-incidesec` en:
- la sección del método en `ARCHIVOS/`;
- su fila en `06_INDICE_METODOS_Y_COBERTURA.md`;
- el flujo afectado en `03_FLUJOS_COMPLETOS.md`, si cambia una conexión.

Si cambian `AgenteRepositorio.listar` o `registrarConexion`, también se revisa `../07_INTEGRACIONES/ARCHIVOS/08_WAZUH_PULL.md`, que los consume.

## 7. Cierre para la defensa

**Explicación oral (~1 minuto).** «El módulo `agentes` es el registro de autorizaciones de los agentes Wazuh de cada organización. No habla con Wazuh: decide qué agentes acepta IncideSec. Un usuario con `AGENTES_SOLICITAR` registra el equipo y su fuente Wazuh; un usuario con `AGENTES_APROBAR` lo aprueba confirmando su contraseña, y solo si el operador asignó ese agente a su organización en esa instancia. El ciclo es SOLICITADO, luego APROBADO o RECHAZADO, y de APROBADO a REVOCADO; los estados finales no se reabren. La regla está en Java y, además, en un trigger de PostgreSQL. La organización siempre sale de la sesión, así que un agente ajeno da 404. Si la tabla V5 no existe, todo responde 503 y nunca se simula un éxito.»

**Preguntas difíciles.**
1. *¿Por qué la ruta es `/api/integraciones/agentes-wazuh` si el paquete se llama `agentes`?* Porque funcionalmente pertenece a la pantalla de integraciones (`/integraciones/agentes` en el frontend); el paquete separa el código, la URL agrupa la experiencia. Es una decisión de nombres, no de seguridad.
2. *¿Un agente `APROBADO` ya envía alertas?* No necesariamente. Además debe estar autorizado por `VinculacionWazuh` en el momento del sondeo, la fuente debe tener endpoint, estar activa y en modo `PULL`, y `incidesec.integraciones.wazuh.pull-habilitado` debe ser `true` (por defecto `false`).
3. *¿Qué identifica a un agente?* El par `(fuente_id, wazuh_agent_id)` con `estado_vinculacion = 'APROBADO'`; `nombre_equipo` es informativo.
4. *¿Qué pasa si V5 no está aplicada?* `AgenteRepositorio.disponible()` devuelve `false` y `exigirDisponible()` lanza `503 AGENTES_NO_DISPONIBLE` en todas las operaciones.

**Errores conceptuales a evitar.**
- Decir que el módulo «instala» o «conecta» agentes: solo los autoriza.
- Confundir `estado_vinculacion` (decisión humana) con `estado_conexion` (dato técnico que informa Wazuh).
- Decir que `RECHAZADO` o `REVOCADO` se pueden reactivar: se crea una solicitud nueva.
- Decir que el `nombre_equipo` o la IP atribuyen alertas a una organización.
