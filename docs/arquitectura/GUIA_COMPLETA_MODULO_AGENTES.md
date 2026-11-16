# Guía del módulo de agentes Wazuh

Fecha: 2026-11-10 · Commits: `6930215` (backend de agentes), `4314345` (V5 aplicada en `Incidesec_test` y `AgentesIT` contra la tabla real) y `329c67d` (`AgenteRepositorio.agenteAprobado`, sin llamadas en producción). Estado global: **IMPLEMENTADO (backend) y PROBADO (`AgentesIT` 6/6 contra la tabla real, `AgentesWazuhMigracionIT` 8/8 y `AgenteServiceTest` en unitarias; informe HITO D); NO VALIDADO. La tabla `agentes_wazuh` (V5) está APLICADA en `Incidesec_test` desde el 2026-11-10 (estrategia C, D-DB-41). El 503 `AGENTES_NO_DISPONIBLE` solo aparece si la tabla no existe.**

## 1. Propósito y alcance
- Registrar, por organización y por fuente de tipo `WAZUH`, qué agentes Wazuh pertenecen a la organización y a qué activo del inventario están asociados.
- La identidad confiable de un agente es el par (fuente, id técnico del agente dentro de la fuente), con vinculación `APROBADA` por un usuario de la organización. Nombre, hostname, IP o grupo son solo informativos.
- **Incluye:** solicitar, aprobar, rechazar, revocar y asociar activo; listado y consulta; permisos `AGENTES_*`; auditoría; reautenticación para aprobar y revocar.
- **No incluye:** conexión real a Wazuh, cliente HTTP, endpoint de estado de conexión, ingesta de alertas (eso es C4, `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §19), pantalla de usuario (no existe) ni doble control obligatorio (política opcional futura, D-V5-06).

## 2. Correspondencia con requisitos académicos
| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Integración con Wazuh (sección 5 del alcance, `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §2) | `AgenteController` y `/api/integraciones/agentes-wazuh` | DISEÑADO e IMPLEMENTADO (sin tabla real) | Ver §11 |

El ID del requisito **no está confirmado** con el documento académico (PDF no versionado): POR VERIFICAR.

## 3. Fundamentos necesarios
- **Ciclo de vinculación:** `SOLICITADO` → `APROBADO` (aprobar) o `RECHAZADO` (rechazar); `APROBADO` → `REVOCADO` (revocar). `RECHAZADO` y `REVOCADO` son terminales: no se reabren ni se borran (no hay `DELETE`).
- **Reautenticación:** aprobar y revocar exigen la contraseña actual de quien actúa (`passwordActual`), que no se guarda ni se registra. Se valida con `PoliticaAutenticacionService.reautenticar`.
- **Sin doble control:** un solo administrador puede solicitar y aprobar. El responsable y las fechas quedan registrados y auditados (D-V5-07).
- **Estado de conexión:** es técnico y separado de la vinculación. El repositorio tiene `registrarConexion`, pero solo como método interno: no hay endpoint ni conector que lo llame.
- **503 en lugar de éxito simulado:** `AgenteService.exigirDisponible` consulta `to_regclass('public.agentes_wazuh')`; si la tabla no existe, responde 503 `AGENTES_NO_DISPONIBLE` (D-V5-08). Con V5 aplicada en `Incidesec_test` (2026-11-10) ya no ocurre allí; la salvaguarda sigue para otras bases (D-DB-41).

## 4. Arquitectura
Paquete `com.incidesec.backend.agentes`:
- `web`: `AgenteController` (REST, `@PreAuthorize` por operación); `web/dto`: `AgenteDtos` (records `SolicitarRequest`, `AprobarRequest`, `RechazarRequest`, `RevocarRequest`, `ActivoRequest`, `AgenteResponse`). Ningún DTO lleva organización: sale de la sesión.
- `servicio`: `AgenteService` (transaccional; ramas de negocio, auditoría y reautenticación).
- `repositorio`: `AgenteRepositorio` (JDBC con `JdbcTemplate`, sin entidad JPA).

Dependencias reales (constructores):
- `AgenteController` → `AgenteService`.
- `AgenteService` → `AgenteRepositorio`, `FuenteRepositorio` (paquete `integraciones`, para validar que la fuente es `WAZUH` de la organización), `AuditoriaService`, `PoliticaAutenticacionService`.

```plantuml
@startuml
class AgenteController
class AgenteService
class AgenteRepositorio
class FuenteRepositorio
class AuditoriaService
class PoliticaAutenticacionService
AgenteController --> AgenteService
AgenteService --> AgenteRepositorio
AgenteService --> FuenteRepositorio
AgenteService --> AuditoriaService
AgenteService --> PoliticaAutenticacionService
@enduml
```

## 5. Inventario de archivos
| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|
| `backend/src/main/java/com/incidesec/backend/agentes/web/AgenteController.java` | `AgenteController` | Endpoints REST y permisos | `listar`, `obtener`, `solicitar`, `activo`, `aprobar`, `rechazar`, `revocar` | `AgenteService` | Cliente HTTP | — | — | Entrada de la API |
| `.../agentes/servicio/AgenteService.java` | `AgenteService` | Reglas de estado, auditoría y reautenticación | `solicitar`, `aprobar`, `rechazar`, `revocar`, `fijarActivo`, `exigirDisponible` | `AgenteRepositorio`, `FuenteRepositorio`, `AuditoriaService`, `PoliticaAutenticacionService` | `AgenteController` | `agentes_wazuh` (R/W), `fuentes_integracion` (R), `activos` (R) | lectura y escritura | Lógica transaccional |
| `.../agentes/repositorio/AgenteRepositorio.java` | `AgenteRepositorio` | SQL de `agentes_wazuh` | `disponible`, `insertar`, `porId`, `bloquear`, `listar`, `contar`, `aprobar`, `rechazar`, `revocar`, `fijarActivo`, `existeActivo`, `registrarConexion` | `JdbcTemplate` | `AgenteService` | `agentes_wazuh` (R/W), `activos` (R) | SQL con `organizacion_id` en cada consulta | Persistencia sin JPA |
| `.../agentes/web/dto/AgenteDtos.java` | `AgenteDtos` | DTO de entrada y salida | records | — | Controlador y servicio | — | — | Las entidades no salen por la API |
| `backend/src/test/java/com/incidesec/backend/agentes/AgenteServiceTest.java` | prueba unitaria | Reglas con repositorio simulado | 9 `@Test` (recuento estático) | `AgenteService` | Maven surefire | — | — | Cubre ramas sin base de datos |
| `backend/src/test/java/com/incidesec/backend/agentes/AgentesIT.java` | prueba de integración | Contra la tabla real: 401/403 por permiso, ciclo solicitar→aprobar→revocar con reautenticación y auditoría, rechazo, validaciones, fuente no WAZUH, duplicado, aislamiento (404 y FK compuesta) y 4 aprobaciones concurrentes con un único éxito | 6 `@Test` | Spring Boot, `Incidesec_test` | Failsafe | — | — | Reescrita en HITO D (`4314345`); informe `INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md` §5 |
| `backend/src/test/java/com/incidesec/backend/AgentesWazuhMigracionIT.java` | prueba de esquema | V5 en base temporal `incidesec_fw_it_*` | 8 `@Test` (recuento estático) | `backend/sql/propuestas/V5__agentes_wazuh.sql` | Failsafe | base temporal | DDL en base temporal | Demuestra que V5 es aplicable; hoy aplicada en `Incidesec_test` por estrategia C |
| `backend/sql/propuestas/V5__agentes_wazuh.sql` y `_ROLLBACK.sql` | propuesta de DDL | Crea `agentes_wazuh` y 2 funciones | — | — | Manual, con autorización | — | DDL | Aplicada en `Incidesec_test` (2026-11-10, estrategia C) |
| `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java` | constantes | `AGENTES_LEER`, `AGENTES_SOLICITAR`, `AGENTES_APROBAR` | — | — | `@PreAuthorize` | — | — | Catálogo de permisos |

## 6. Modelo de datos
- Tabla **`agentes_wazuh`** (V5, aplicada en `Incidesec_test` el 2026-11-10): 19 columnas, 6 FK (`organizaciones`; compuestas a `fuentes_integracion`, `activos` y `usuarios` ×3), 6 índices (incluidos `uq_agentes_wazuh_tenant_id` y el único parcial `ux_agentes_wazuh_vigente`), 3 triggers (`trg_agentes_wazuh_updated`, `trg_validar_agente_wazuh`, `trg_proteger_agente_wazuh`), 2 funciones nuevas y 11 CHECK. No hay `DELETE` (lo impide el trigger de protección).
- Estado en las bases: **existe en `Incidesec_test`** (catálogo de 41 tablas tras la aplicación; 0 filas al aplicar; después hay filas de las pruebas de laboratorio). **No existe en `incidesec_dev`** (34 tablas, sin tocar). No está en `backend/src/main/resources/db/migration`. Ver `docs/pruebas/2026-11-10/INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md`.
- `activos.wazuh_agent_id` queda informativo (D-V5-05); no se migra.
- El SQL de referencia `docs/IncideSec_Esquema_Completo_34_Tablas.sql` no se modifica.

## 7. API
Base: `/api/integraciones/agentes-wazuh`. Todas exigen sesión; sin token, 401.

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /` (query `estado`, `fuenteId`, `pagina`, `tamano` ≤ 100) | `AGENTES_LEER` | `listar` → `listar` → `disponible`, `listar`, `contar` | `agentes_wazuh` | 200 paginado; 400 `FILTRO_INVALIDO`; 403 `ACCESO_DENEGADO`; 503 `AGENTES_NO_DISPONIBLE` |
| `GET /{id}` | `AGENTES_LEER` | `obtener` → `porId` | `agentes_wazuh` | 200; 404 `NO_ENCONTRADO` (también si es de otra organización); 503 |
| `POST /` (`fuenteId`, `nombreEquipo`, `wazuhAgentId` opcional, `activoId` opcional) | `AGENTES_SOLICITAR` | `solicitar` → `solicitar` → `insertar`, `existeActivo` | `fuentes_integracion`, `activos`, `agentes_wazuh` | 201; 400 `VALIDACION_FALLIDA`; 400 `FUENTE_NO_WAZUH`; 404 `NO_ENCONTRADO` (fuente o activo); 409 `AGENTE_DUPLICADO`; 503 |
| `PUT /{id}/activo` (`activoId` o null) | `AGENTES_SOLICITAR` | `activo` → `fijarActivo` → `bloquear`, `existeActivo`, `fijarActivo` | `agentes_wazuh` | 200; 409 `ESTADO_INVALIDO` (rechazado o revocado); 404; 503 |
| `POST /{id}/aprobar` (`passwordActual`, `wazuhAgentId` opcional) | `AGENTES_APROBAR` | `aprobar` → `aprobar` → `reautenticar`, `bloquear`, `aprobar` | `agentes_wazuh` | 200; 409 `ESTADO_INVALIDO`, `AGENTE_SIN_ID`, `AGENTE_DUPLICADO`; 429 `DEMASIADOS_INTENTOS`; error de contraseña según `PoliticaAutenticacionService.reautenticar` (POR VERIFICAR el código exacto); 503 |
| `POST /{id}/rechazar` (`motivo`) | `AGENTES_APROBAR` | `rechazar` → `rechazar` → `bloquear`, `rechazar` | `agentes_wazuh` | 200; 409 `ESTADO_INVALIDO`; 503 |
| `POST /{id}/revocar` (`passwordActual`, `motivo`) | `AGENTES_APROBAR` | `revocar` → `revocar` → `reautenticar`, `bloquear`, `revocar` | `agentes_wazuh` | 200; 409 `ESTADO_INVALIDO`; 429; reautenticación como en `aprobar`; 503 |

Las respuestas 403 llegan desde `@PreAuthorize` antes de la lógica del servicio. Los errores de validación de cuerpo (`@Valid`) responden 400 `VALIDACION_FALLIDA` antes que el permiso.

## 8. Flujos extremo a extremo
**Solicitud y aprobación (V5 aplicada en `Incidesec_test`; requiere `AGENTES_*` concedidos al ADMIN, script no ejecutado):**
1. `POST /` → `AgenteController.solicitar` (`AGENTES_SOLICITAR`).
2. `AgenteService.solicitar`: `exigirDisponible` → busca la fuente de la organización (`FuenteRepositorio.porId`); si no es `WAZUH`, 400 `FUENTE_NO_WAZUH`; si hay activo, comprueba que existe en la organización; `AgenteRepositorio.insertar` (un índice único parcial impide duplicados vigentes → 409 `AGENTE_DUPLICADO`); auditoría `AGENTE_SOLICITADO`.
3. `POST /{id}/aprobar` (`AGENTES_APROBAR`): `reautenticar` con `passwordActual` (`contexto` `APROBAR_AGENTE_WAZUH`); `bloquear` la fila (`FOR UPDATE`); debe estar `SOLICITADO`; exige id técnico del agente (el de la solicitud o el enviado ahora); `aprobar` guarda `aprobado_por` y `aprobado_at`; auditoría `AGENTE_APROBADO` con `fuenteId` y `wazuhAgentId`.
4. `rechazar` (solo desde `SOLICITADO`) guarda `motivo` y audita `AGENTE_RECHAZADO`. `revocar` (solo desde `APROBADO`, con reautenticación) audita `AGENTE_REVOCADO`.
5. `fijarActivo` no cambia la identidad; no aplica a `RECHAZADO` ni `REVOCADO`; audita `AGENTE_ACTIVO_ASOCIADO`.

Sin la tabla, en cualquier paso `exigirDisponible` respondería 503 `AGENTES_NO_DISPONIBLE`. En `Incidesec_test` ya no ocurre.

## 9. Seguridad
- **Autorización:** `PERM_AGENTES_LEER`, `PERM_AGENTES_SOLICITAR`, `PERM_AGENTES_APROBAR` en `@PreAuthorize`. Un administrador sin estos permisos recibe 403.
- **Aislamiento:** la organización sale siempre de `UsuarioAutenticado.organizacionId()`. Todas las consultas SQL filtran por `organizacion_id`; un agente ajeno responde 404.
- **Reautenticación:** aprobar y revocar exigen `passwordActual`. No se guarda, no se registra en auditoría y no aparece en la respuesta.
- **Entrada:** DTO con validación (`@NotBlank`, `@Size`, `@Pattern` para el id técnico `[A-Za-z0-9._-]`, sin caracteres de control en textos).
- **Auditoría:** `AGENTE_SOLICITADO`, `AGENTE_APROBADO`, `AGENTE_RECHAZADO`, `AGENTE_REVOCADO`, `AGENTE_ACTIVO_ASOCIADO` (entidad `agente_wazuh`), con el responsable y el motivo cuando aplica.
- **Secretos:** ninguno. No hay claves de inscripción ni credenciales de fuente en este módulo (las claves de la fuente van en `credenciales_fuente`, D-C2-01 y D-DB-41, fuera de este módulo).

## 10. Configuración
- No hay propiedades nuevas en `application*.properties`.
- Depende solo de la existencia de la tabla `agentes_wazuh`. Sin ella, 503 en todo el módulo.
- Los permisos `AGENTES_*` existen en el catálogo del código; **no están concedidos en ninguna base** (el bootstrap y los scripts de concesión no los incluyen todavía).

## 11. Pruebas
| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `AgenteServiceTest` | unitaria | Ramas de estado, duplicados, reautenticación, auditoría con repositorio simulado | 9 `@Test` (recuento estático) | Incluida en la regresión de 295 pruebas, 0 fallos, comunicada el 2026-11-10 (ejecutada por el agente principal; el documentador no la reejecutó) | Sin informe propio |
| `AgentesIT` | integración (MockMvc, tabla real) | 401/403 por permiso; ciclo con reautenticación; rechazo; aislamiento; concurrencia | 6 `@Test` | Ejecutada 2026-11-10: 6/6, 0 fallos (informe HITO D) | `docs/pruebas/2026-11-10/INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md` §5 |
| `AgentesWazuhMigracionIT` | integración sobre base temporal | Que V5 se aplica y su comportamiento (alta, transiciones, DELETE rechazado) | 8 `@Test` (recuento estático) | Ejecutada 2026-11-10 (8/8, base temporal `incidesec_fw_it_*`; informe HITO D) | `docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md` §6.4 |

Comando de reproducción (desde `backend/`, PowerShell; requiere variables de `Incidesec_test` en la sesión):
```powershell
mvn -B -ntp test-compile surefire:test failsafe:integration-test failsafe:verify -Pintegracion -Dit.test='AgentesIT,AgentesWazuhMigracionIT'
mvn -B -ntp test -Dtest=AgenteServiceTest
```

**No probado:** el flujo completo por HTTP real del servidor; la reautenticación con una contraseña real de un administrador de laboratorio; cualquier prueba de navegador; Postman (la carpeta no se ha ejecutado).

## 12. Postman
Carpeta `Agentes Wazuh (V5 APLICADA en Incidesec_test el 2026-11-10: ...)` en `backend/postman/IncideSec.postman_collection.json`, colocada antes de `9. Logout`. **10 peticiones** (reescritas en HITO D para V5 aplicada): 401 sin token; listado; solicitud (guarda `agenteId`); solicitud sin `AGENTES_SOLICITAR` (403); consulta, activo, aprobar, rechazar y revocar; aprobar sin `AGENTES_APROBAR` (403). Los 503 de la versión anterior ya no son el resultado esperado.
- Variables nuevas: `agenteId` y `agenteIdRechazo` (vacías; se rellenan en ejecución). POR VERIFICAR que ninguna ruta use todavía un UUID de ceros.
- Precondiciones: `AGENTES_*` en el ADMIN, `fuenteId` de la carpeta `8h`, `passwordActual` a mano.
- Estado: **NO EJECUTADA** con Postman ni Newman. El recuento de peticiones de la colección se hizo por búsqueda de texto; `JSON.parse` POR VERIFICAR.
- Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.12.

## 13. Operación y laboratorio
- Hoy (2026-11-10): con V5 aplicada en `Incidesec_test`, cada operación responde según permisos y estado. Para usarla en laboratorio hace falta conceder `AGENTES_*` al ADMIN con `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` (no ejecutado; D-DB-43).
- Ya aplicada: no repetir V5. `backend/sql/propuestas/aplicar_v4_v5_estrategia_c.psql` aborta si la tabla existe. Para cualquier otra base, usar el mismo procedimiento con respaldo previo y autorización.
- Rollback de V5 (solo sin registros que conservar): `backend/sql/propuestas/V5__agentes_wazuh_ROLLBACK.sql`.
- No hay conexión con ningún Wazuh real.

## 14. Limitaciones, riesgos y pendientes
- **V5 aplicada en `Incidesec_test`** (2026-11-10): las pruebas usan datos de laboratorio. No hay datos reales, navegador ni Postman ejecutado.
- **D1 (`docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` §10):** un `APROBADO` podría volver a `SOLICITADO` o `RECHAZADO` según la lectura del SQL. El ensayo del 2026-11-10 registró el rechazo de `APROBADO → SOLICITADO` con el mensaje «Transicion no permitida». **RESUELTA (2026-11-10):** la causa es el trigger `trg_proteger_agente_wazuh` (función `fn_proteger_agente_wazuh`), que impide esa transición (D-V5-09).
- D2: sin doble control (decisión del estudiante, D-V5-06). D3: transiciones validadas también en la base, no solo en Java. D4: un Manager compartido entre dos organizaciones no se detecta. D5: V5 fuera de `db/migration`.
- `ActivoRequest` no tiene `@Valid` (no hay restricciones que aplicar, pero conviene revisarlo si se añaden campos).
- `fijarActivo` no comprueba el estado en SQL; lo hace el servicio.
- Sin pantalla: la interfaz de agentes no existe.
- Sin conexión, sin estado de conexión y sin endpoint para registrarla.
- `AgenteRepositorio.agenteAprobado(org, fuenteId, wazuhAgentId)` existe (mapeo de agentes aprobados para la ingesta), pero **no tiene llamadas en el código de producción** (grep del 2026-11-10). POR VERIFICAR su uso en C4 antes de declarar que la ingesta de Wazuh atribuye organización por agente.
- Permisos `AGENTES_*` sin concesión en ninguna base.

## 15. Defensa académica
1. ¿Qué es un agente Wazuh y por qué se registra? Es el componente instalado en un equipo que envía eventos al servidor Wazuh; se registra para saber qué equipos pertenecen a la organización.
2. ¿Por qué la identidad es el id técnico y no el nombre? El nombre o el hostname se pueden repetir o cambiar; el id técnico dentro de la fuente es estable.
3. ¿Quién puede aprobar? Un usuario con `AGENTES_APROBAR` de la misma organización, con su contraseña.
4. ¿Por qué pedir contraseña para aprobar? Aprobar confiere confianza a un equipo; la reautenticación evita que una sesión abierta y desatendida lo haga.
5. ¿Por qué no hay doble aprobación? El estudiante lo decidió: en organizaciones pequeñas bloquearía el trabajo. Queda como política opcional futura.
6. ¿Qué pasa si la tabla no existe? El sistema responde 503 y nunca simula una vinculación. En `Incidesec_test` la tabla existe desde el 2026-11-10.
7. ¿Se borran agentes? No: el historial queda y las transiciones terminales son permanentes.
8. ¿El sistema habla con Wazuh? No. Eso es trabajo futuro (C4) y no está implementado.
9. ¿Qué datos se guardan de una contraseña? Ninguno: se valida y se descarta.
10. ¿Cómo se sabe que una organización no ve agentes de otra? Todas las consultas filtran por la organización de la sesión; un id ajeno responde 404.

## 16. Checklist de cierre del módulo
- [x] Guía en `docs/arquitectura/` con la plantilla
- [x] Pruebas con la tabla real (`AgentesIT` 6/6, HITO D)
- [ ] Colección Postman ejecutada (pendiente; carpeta preparada)
- [x] Sin secretos en archivos ni logs
- [x] Esquema respetado: V5 aplicada con autorización y respaldo (2026-11-10, D-DB-41)
- [x] `ESTADO_ACTUAL.md` y `MATRIZ_TRAZABILIDAD.md` actualizados
- [x] `DECISIONES_TECNICAS.md`: D-V5-07 y D-V5-08
