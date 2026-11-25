# 08_AGENTES — Mapa de dependencias

> Verificado el 2026-11-25 en `main` (`b4b71e8`):
> - con los `import` y los nombres completamente calificados de cada archivo del paquete (`AgenteService` usa `com.incidesec.backend.integraciones.servicio.…` sin `import`, líneas 38, 41, 59 y 64);
> - con `grep -rn "AgenteRepositorio\|AgenteService\|AgenteController\|AgenteDtos\|agentes_wazuh\|agentes-wazuh"` sobre `backend/src`, `frontend/src`, `backend/sql`, `docs/sql` y `backend/postman`.
>
> No se dibujan llamadas que no existan en el código.

## 1. Dependencias internas

```mermaid
flowchart TD
  AC[AgenteController] -->|"listar, obtener, solicitar, fijarActivo, aprobar, rechazar, revocar"| AS[AgenteService]
  AC -.->|"tipos de parámetro y retorno"| DTO["AgenteDtos.SolicitarRequest, AprobarRequest,<br>RechazarRequest, RevocarRequest, ActivoRequest,<br>AgenteResponse"]
  AS -->|"disponible, listar, contar, porId, bloquear, insertar,<br>aprobar, rechazar, revocar, fijarActivo, existeActivo,<br>bloquearIdentidad, endpointsVigentes"| AR[AgenteRepositorio]
  AS -.->|"lee SolicitarRequest; devuelve AgenteResponse"| DTO
  AR -.->|"construye AgenteResponse en el RowMapper MAPA"| DTO
```

- Los DTO son **records de datos**: no ejecutan lógica. La validación declarativa (`@NotNull`, `@NotBlank`, `@Size`, `@Pattern`) la evalúa Spring MVC por `@Valid`, antes de entrar en el método del controlador.
- `AgenteRepositorio` **no** llama a ningún otro componente de la aplicación: solo a `JdbcTemplate`.
- Métodos del repositorio que el servicio **no** usa: `agenteAprobado` (solo `ColectorIngestaIT`, H-AGE-04) y `registrarConexion` (solo `WazuhPullService`).

## 2. Dependencias salientes (de `agentes` hacia otros módulos)

| Módulo destino | Elemento | Usado en | Para qué |
|---|---|---|---|
| `integraciones` | `repositorio.FuenteRepositorio.porId(UUID, UUID)` y su record `Fila` | `AgenteService.exigirAsignado` (línea 58) y `solicitar` (103) | Cargar la fuente **de la organización de la sesión**; `404` si no existe o es ajena |
| `integraciones` | `FuenteRepositorio.bloquearInstancia(String)` | `exigirAsignado` (62) | *Advisory lock* `"instancia-wazuh:" + instancia`: espera a una verificación concurrente de la misma instancia |
| `integraciones` | `servicio.AsignacionesWazuh.instancia(String)` (estático) | `exigirAsignado` (59 y 64) | Normalizar el endpoint a `host:puerto` (minúsculas, sin punto final, `443` por defecto) |
| `integraciones` | `servicio.VinculacionWazuh.autorizado(UUID, Fila, String)` | `exigirAsignado` (65); campo (38) y constructor (41) | A1: ¿el operador asignó este agente a esta organización, o la instancia es `DEDICADA_VERIFICADA`? |
| `seguridad` | `seguridad.UsuarioAutenticado` (`organizacionId()`, `usuarioId()`) | Servicio y controlador | Organización y usuario **de la sesión** |
| `seguridad` | `servicio.AuditoriaService.registrar` (transacción propia) | `exigirAsignado` (67) | Auditar `AGENTE_NO_ASIGNADO_RECHAZADO` aunque la operación se revierta |
| `seguridad` | `AuditoriaService.registrarDetalle` (transacción del llamador) | `solicitar`, `aprobar`, `rechazar`, `revocar`, `fijarActivo` | Auditar el éxito con detalle JSON |
| `seguridad` | `servicio.PoliticaAutenticacionService.reautenticar(actor, password, contexto)` | `aprobar` (122) y `revocar` (153) | Confirmar la contraseña actual (`403`, `429`) |
| `seguridad` | `web.ApiException` (constructor y `noEncontrado`) | Servicio | Errores con estado HTTP y código estable |
| `seguridad` | `web.dto.Dtos.PaginaResponse<T>` | Servicio y controlador | Envoltorio de página `{contenido, pagina, tamano, total}` |
| Spring | `JdbcTemplate`, `RowMapper`, `DuplicateKeyException`, `@Transactional`, `@PreAuthorize`, `@AuthenticationPrincipal`, anotaciones MVC | Todo el paquete | Infraestructura |
| Jakarta Validation | `@NotNull`, `@NotBlank`, `@Size`, `@Pattern`, `@Valid` | DTO y controlador | Validación declarativa |

## 3. Dependencias entrantes (de otros módulos hacia `agentes`)

| Módulo origen | Archivo y línea | Elemento de `agentes` | Para qué |
|---|---|---|---|
| `integraciones` | `config/WazuhPullConfig.java` (`import` línea 20; parámetro del *bean* `wazuhPullService`, línea 84) | `AgenteRepositorio` | Inyectarlo en `WazuhPullService` |
| `integraciones` | `servicio/WazuhPullService.java` (`import` línea 19; campo línea 101; constructor línea 110) | `AgenteRepositorio` | — |
| `integraciones` | `WazuhPullService.aprobados` (línea 447) | `AgenteRepositorio.listar(org, "APROBADO", f.id(), pag, 500)` y `AgenteDtos.AgenteResponse` | Mapa `wazuh_agent_id → id` de los agentes aprobados de la fuente, en páginas de 500 |
| `integraciones` | `WazuhPullService.registrarEstados` (línea 535) | `AgenteRepositorio.registrarConexion(org, id, estado, visto)` | Guardar el estado de conexión leído del Wazuh Manager |
| `integraciones` | `repositorio/FuenteRepositorio.wazuhProgramables` (líneas 86–87) | Tabla `agentes_wazuh` (SQL directo, `EXISTS … estado_vinculacion = 'APROBADO'`) | Solo se programa el sondeo de una fuente con al menos un agente aprobado |
| `integraciones` | `AsignacionesWazuh.java` (línea 24) y `OperacionesWazuh.java` (línea 19) | Alfabeto `[A-Za-z0-9._-]{1,100}` | Comentario: «mismo alfabeto que el CHECK de `agentes_wazuh.wazuh_agent_id`». Acoplamiento por convención, no por código |
| `ia` | `servicio/Pantalla.java` (línea 28) | Permiso `AGENTES_LEER` | Pantalla `AGENTES` del asistente |
| Frontend | `features/agentes/api/agentesApi.ts` | Los endpoints `GET /`, `POST /`, `/aprobar`, `/rechazar` y `/revocar` | Interfaz |

## 4. Ciclos

```mermaid
flowchart LR
  subgraph agentes
    AS[AgenteService]
    AR[AgenteRepositorio]
    DTO[AgenteDtos.AgenteResponse]
  end
  subgraph integraciones
    FR[FuenteRepositorio]
    VW[VinculacionWazuh]
    AW[AsignacionesWazuh]
    WP[WazuhPullService]
    WC[WazuhPullConfig]
  end
  AS --> FR
  AS --> VW
  AS --> AW
  WP --> AR
  WP --> DTO
  WC --> AR
```

- **Ciclo de paquetes `agentes ↔ integraciones` (H-03):** vigente; reverificado en `04_HALLAZGOS.md` H-AGE-01.
- **Ciclo de *beans*:** no existe. `VinculacionWazuh(FuenteRepositorio, AsignacionesWazuh)` no depende de `AgenteService`, y `WazuhPullService` inyecta `AgenteRepositorio`, que solo depende de `JdbcTemplate`. Spring puede crear todo en orden: `JdbcTemplate` → `AgenteRepositorio` y `FuenteRepositorio` → `AsignacionesWazuh` → `VinculacionWazuh` → `AgenteService` y `WazuhPullService`.
- **Capas:** `AgenteRepositorio` (capa repositorio) importa `web.dto.AgenteDtos.AgenteResponse` (línea 13) y `WazuhPullService` usa ese mismo DTO web (H-AGE-02, relacionado con H-04).

## 5. Dependencias de datos

| Tabla | Operaciones del módulo | Otros escritores |
|---|---|---|
| `agentes_wazuh` | `SELECT`, `INSERT`, `UPDATE` (nunca `DELETE`: lo impiden el trigger y el `REVOKE`) | `WazuhPullService` (a través de `AgenteRepositorio.registrarConexion`); las pruebas `WazuhPullIT` también escriben por SQL directo |
| `fuentes_integracion` | `SELECT f.endpoint_publico` en `endpointsVigentes` (JOIN) | `integraciones` (dueño) |
| `activos` | `SELECT EXISTS` en `existeActivo` | Ninguno en el backend de producción (POR_VERIFICAR: `grep` no encontró un servicio que escriba `activos` en `backend/src/main`; sí lo hacen las pruebas) |
| `eventos_auditoria` | `INSERT` a través de `AuditoriaService` | Todos los módulos |

## 6. Cierre para la defensa

**Explicación oral (~1 minuto).** «`agentes` depende de `seguridad` para la sesión, la auditoría, los errores y la reautenticación, y de `integraciones` para saber si la fuente es de la organización y si el agente le fue asignado. A su vez, `integraciones` usa el repositorio de `agentes` para saber qué agentes están aprobados y para guardar su estado de conexión. Eso forma un ciclo de paquetes, no de *beans*: Spring arranca bien, pero un cambio en uno puede romper la compilación del otro. Está registrado como H-03.»

**Preguntas difíciles.**
1. *¿Por qué no hay ciclo de beans si hay ciclo de paquetes?* Porque las flechas de un sentido llegan a `AgenteService` y las del otro salen hacia `AgenteRepositorio`; ningún constructor necesita al otro extremo del ciclo.
2. *¿Quién más escribe en `agentes_wazuh`?* Solo `WazuhPullService`, y lo hace a través de `AgenteRepositorio.registrarConexion`, que solo toca `estado_conexion` y `ultima_conexion_at`.
3. *¿Por qué `AgenteService` no usa `import` para `VinculacionWazuh`?* Usa el nombre completamente calificado; el efecto en compilación es idéntico. Es estilo, no arquitectura.

**Errores conceptuales a evitar.**
- Dibujar a `AgenteDtos` llamando a servicios.
- Decir que `WazuhPullService` usa `AgenteService`: usa el repositorio.
- Confundir el ciclo de paquetes con un ciclo de inyección que impediría arrancar.
