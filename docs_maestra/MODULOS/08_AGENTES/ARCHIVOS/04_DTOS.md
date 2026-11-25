# 08_AGENTES — `AgenteDtos` y sus 6 records

> Código: `backend/src/main/java/com/incidesec/backend/agentes/web/dto/AgenteDtos.java` (41 líneas). Verificado el 2026-11-25 en `b4b71e8` y con `javap -p` (7 archivos `.class`: `AgenteDtos` y `AgenteDtos$<Record>`).
>
> Plantilla A–J como en `01_REPOSITORIO.md`. Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. El archivo

- **Ruta:** paquete `com.incidesec.backend.agentes.web.dto`.
- **Por qué esa carpeta:** los DTO separados de las entidades van en `web/dto` (`CLAUDE.md`, «Desarrollo»).
- **Responsabilidad:** definir el **contrato JSON** de entrada y salida y su validación declarativa. **Solo transporta datos**: no llama a nada.
- **Quién lo usa:** `AgenteController` (entrada y salida), `AgenteService` (`SolicitarRequest` y `AgenteResponse`), `AgenteRepositorio` (`AgenteResponse`, H-AGE-02), `WazuhPullService.aprobados` (`AgenteResponse`, H-04), Jackson (serialización), Hibernate Validator (validación).
- **Controles de seguridad** (Javadoc, línea 11): **ningún** DTO lleva la organización (sale de la sesión) ni claves de inscripción o secretos.

### 0.1 Imports y constante (líneas 3–14)

| Línea | Elemento | Explicación |
|---:|---|---|
| 3–4 | `Instant`, `UUID` | Tipos de los componentes |
| 6 | `@NotBlank` | La cadena no es `null` y tiene al menos un carácter tras `trim()` (Hibernate Validator; `trim()` solo quita caracteres `≤ U+0020`, ver H-AGE-06) |
| 7 | `@NotNull` | El valor no es `null` |
| 8 | `@Pattern(regexp)` | La cadena entera coincide con la expresión regular; **`null` es válido** (por eso `@Pattern` sola no obliga a enviar el campo) |
| 9 | `@Size(max)` | Longitud máxima en caracteres; `null` es válido |
| 14 | `private static final String TEXTO = "[^\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]*"` | Cualquier carácter **salvo los de control** C0 y `DEL`, pero permite tabulador (`\x09`), salto de línea (`\x0A`) y retorno de carro (`\x0D`). Evita bytes nulos y secuencias de control en nombres y motivos que luego se muestran o se auditan |

## 1. `public final class AgenteDtos` y `private AgenteDtos()` (líneas 12–17)

- **A.** Clase `final` con constructor privado vacío: **1** método explícito.
- **B.** Agrupar los 6 records del contrato en un solo archivo; el constructor privado impide instanciarla.
- **H.** Mismo patrón que `OrganizacionDtos` y `Dtos` de `seguridad`.
- **C a G, I y J.** Trivial.

## 2. Miembros implícitos comunes a los 6 records

Un **record** es una clase inmutable cuyo compilador genera, para cada componente, un campo `private final` y un **accesor** con el mismo nombre (`fuenteId()`, no `getFuenteId()`), además de un **constructor canónico** con todos los componentes y `equals`, `hashCode` y `toString` basados en ellos. `javap -p` los muestra todos como `public` (los tres últimos `final`). **Ninguno está escrito en el fuente**: no cuentan como métodos explícitos.

- **Jackson** crea los records de entrada con el constructor canónico (los nombres de los componentes se leen de los metadatos del record) y serializa `AgenteResponse` llamando a los accesores.
- Las **anotaciones de validación** se escriben en los componentes y se propagan a los parámetros del constructor y a los campos; Hibernate Validator las evalúa sobre el objeto ya creado.
- **Riesgo de `toString`:** el `toString` implícito de `AprobarRequest` y `RevocarRequest` **incluye la contraseña** en texto claro. El código del módulo no los registra en ningún log (`grep` sin `log` en el paquete), pero un registro futuro del objeto completo la expondría (H-AGE-12).

| Record | Componentes | Accesores implícitos | Otros implícitos |
|---|---:|---:|---|
| `SolicitarRequest` | 4 | 4 | constructor canónico, `toString`, `hashCode`, `equals` |
| `AprobarRequest` | 2 | 2 | ídem |
| `RechazarRequest` | 1 | 1 | ídem |
| `RevocarRequest` | 2 | 2 | ídem |
| `ActivoRequest` | 1 | 1 | ídem |
| `AgenteResponse` | 16 | 16 | ídem |
| **Total** | **26** | **26** | **6 constructores y 18 métodos** |

## 3. `record SolicitarRequest(...)` (líneas 19–22)

- **A.** `public record SolicitarRequest(@NotNull UUID fuenteId, @NotBlank @Size(max = 200) @Pattern(regexp = TEXTO) String nombreEquipo, @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]*") String wazuhAgentId, UUID activoId)`. 0 métodos explícitos.
- **B.** Cuerpo de `POST /`.
- **C y D. Validación:**

| Componente | Restricciones | Qué rechaza | Coincide con la base |
|---|---|---|---|
| `fuenteId` | `@NotNull` | Ausente o `null` | FK `NOT NULL` |
| `nombreEquipo` | `@NotBlank`, `@Size(max=200)`, `@Pattern(TEXTO)` | Vacío o solo espacios ASCII, > 200, caracteres de control | `VARCHAR(200) NOT NULL CHECK (btrim(nombre_equipo) <> '')` |
| `wazuhAgentId` | `@Size(max=100)`, `@Pattern("[A-Za-z0-9._-]*")` | Espacios, `;`, comillas, > 100. **Admite** `null` y `""` (Javadoc, línea 19: «puede ir vacío hasta que el agente se inscribe») | `CHECK (wazuh_agent_id IS NULL OR wazuh_agent_id ~ '^[A-Za-z0-9._-]{1,100}$')` (el servicio convierte `""` en `null`) |
| `activoId` | ninguna | — | FK compuesta a `activos` |

- **E.** Lo recibe `AgenteController.solicitar`; lo procesa `AgenteService.solicitar`.
- **F.** Si falla una restricción: `MethodArgumentNotValidException` → `400 VALIDACION_FALLIDA "Solicitud invalida. Campos: <nombres>."` (solo nombres de campo, nunca valores).
- **G.** `{"fuenteId":"…","nombreEquipo":"pc","wazuhAgentId":"a b; DROP"}` → `400` (`AgentesIT`).
- **H.** El id técnico es «el id DENTRO de la fuente (no hostname, IP ni grupo)» (Javadoc, línea 19). Mismo alfabeto que el `CHECK`, que `AsignacionesWazuh` y que `OperacionesWazuh`: se puede pasar sin escapar a la API de Wazuh (`agents_list=…` en `WazuhPullService.sincronizarAgentes`).
- **I.** `AgentesIT.rechazarUnaSolicitudPendienteYValidarEntradas`.
- **J.** «¿Por qué validar aquí y en la base?» **Defensa en profundidad**: la base protege también de escritores directos (pruebas, SQL manual, otros módulos).

## 4. `record AprobarRequest(@NotBlank @Size(max = 128) String passwordActual, @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]*") String wazuhAgentId)` (líneas 24–26)

- **B.** Cuerpo de `POST /{id}/aprobar`. `passwordActual` es la reautenticación de quien aprueba: «no se guarda ni se registra» (Javadoc, línea 24).
- **D.** `@Size(max = 128)` en la contraseña acota el coste de BCrypt (que además solo considera 72 bytes) y el tamaño del cuerpo. El id técnico es opcional: si falta, se usa el de la solicitud.
- **I.** `AgentesIT.cicloCompleto…` (aprobación sin id → `409 AGENTE_SIN_ID`, no `400`: la regla es de negocio).
- **J.** «¿Por qué no `@Pattern` en la contraseña?» Porque restringiría contraseñas válidas; solo se acota la longitud.
- **A, C, E, F, G y H.** Ver §3 y A-04.

## 5. `record RechazarRequest(@NotBlank @Size(max = 1000) @Pattern(regexp = TEXTO) String motivo)` (líneas 28–29)

- **B.** Cuerpo de `POST /{id}/rechazar`.
- **D.** Motivo obligatorio, ≤ 1000, sin caracteres de control. El límite coincide con el de `AuditoriaService.registrarDetalle` (lanza `IllegalArgumentException` por encima de 1000 caracteres).
- **I.** `AgentesIT` (`motivo: ""` → `400`).
- **A, C, E, F, G, H y J.** Ver §3 y A-05.

## 6. `record RevocarRequest(@NotBlank @Size(max = 128) String passwordActual, @NotBlank @Size(max = 1000) @Pattern(regexp = TEXTO) String motivo)` (líneas 31–32)

- **B.** Cuerpo de `POST /{id}/revocar`: contraseña y motivo obligatorios.
- **I.** `AgentesIT.cicloCompleto…`.
- **A, C, D, E, F, G, H y J.** Ver §4 y §5.

## 7. `record ActivoRequest(UUID activoId)` (líneas 34–35)

- **B.** Cuerpo de `PUT /{id}/activo`. Sin restricciones: `null` desasocia.
- **J.** «¿Un texto que no es UUID?» Jackson no puede crear el `UUID` → `HttpMessageNotReadableException` → `400 SOLICITUD_INVALIDA`.
- **A, C a I.** Ver A-07.

## 8. `record AgenteResponse(...)` (líneas 37–40)

- **A.** 16 componentes: `UUID id, UUID fuenteId, UUID activoId, String wazuhAgentId, String nombreEquipo, String estadoVinculacion, String estadoConexion, UUID solicitadoPor, Instant solicitadoAt, UUID aprobadoPor, Instant aprobadoAt, Instant ultimaConexionAt, UUID revocadoPor, Instant revocadoAt, String motivoRevocacion, int version`.
- **B.** Respuesta de todas las operaciones (dentro de `PaginaResponse` en `listar`). También es el tipo de fila de `AgenteRepositorio` y lo consume `WazuhPullService`.
- **D.** Correspondencia exacta, en orden, con las columnas de `AgenteRepositorio.SELECT`. `version` es `int` primitivo (la columna es `NOT NULL`).
- **E.** Lo construye `AgenteRepositorio.MAPA`; lo serializa Jackson.
- **F.** JSON, por ejemplo:
  ```json
  {"id":"…","fuenteId":"…","activoId":null,"wazuhAgentId":"001","nombreEquipo":"servidor-contabilidad","estadoVinculacion":"APROBADO","estadoConexion":"DESCONOCIDO","solicitadoPor":"…","solicitadoAt":"2026-11-12T10:00:00Z","aprobadoPor":"…","aprobadoAt":"2026-11-12T10:05:00Z","ultimaConexionAt":null,"revocadoPor":null,"revocadoAt":null,"motivoRevocacion":null,"version":1}
  ```
  (valores ilustrativos; el formato exacto de las fechas lo decide la configuración de Jackson: POR_VERIFICAR.)
- **H.** Expone los UUID de los usuarios que solicitaron, aprobaron o cerraron, **no** sus nombres ni correos. No expone `organizacion_id`, `created_at` ni `updated_at`.
- **I.** `AgentesIT` (lee `estadoVinculacion`, `wazuhAgentId` y `motivoRevocacion` con `jsonPath`).
- **J.** «`motivoRevocacion` en un rechazo?» Sí: el rechazo reutiliza esa columna.
- **C y G.** Sin entradas propias.

## 9. Cierre para la defensa

**Explicación oral (~1 minuto).** «Los DTO son seis records agrupados en `AgenteDtos`. Cinco son de entrada y uno de salida. Las anotaciones de Jakarta Validation se evalúan con `@Valid` antes de entrar al controlador y responden 400 con solo los nombres de los campos. Repiten, a propósito, las reglas de la base: el id técnico tiene el mismo alfabeto que el `CHECK`, y el nombre no puede estar vacío. Ninguno lleva la organización ni secretos, salvo la contraseña de reautenticación, que se usa y se descarta.»

**Preguntas difíciles.**
1. *¿Cuántos métodos explícitos tienen los records?* Cero; todo es implícito.
2. *¿`@Pattern` obliga a enviar el campo?* No: `null` es válido; para obligar hace falta `@NotNull` o `@NotBlank`.
3. *¿El `toString` de `AprobarRequest` es peligroso?* Incluye la contraseña; hoy no se registra en ningún log, pero conviene no imprimir ese objeto nunca (H-AGE-12).

**Errores conceptuales a evitar.**
- Decir que un DTO «valida» ejecutando código: declara restricciones que evalúa el validador.
- Llamar `getFuenteId()` al accesor de un record.
- Decir que `@NotBlank` usa `strip()`: usa `trim()`.
