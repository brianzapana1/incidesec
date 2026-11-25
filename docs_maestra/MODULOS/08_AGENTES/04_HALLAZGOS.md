# 08_AGENTES — Hallazgos de arquitectura y seguridad

> **Sin corregir:** esta tarea no modifica código. Cada hallazgo se verificó contra el código de `main` en `b4b71e8` el 2026-11-25.
>
> Escala de severidad, la misma que `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`:
> - **Alta:** riesgo de seguridad o de pérdida de datos explotable;
> - **Media:** riesgo real acotado, o deuda que bloquea la evolución;
> - **Baja:** mejora o coherencia;
> - **Información:** observación sin riesgo.
>
> **Verificación:** CONFIRMADO (visto en el código) o PLAUSIBLE (deducido sin ejecución).

**No se encontró ningún hallazgo de severidad Alta.** Los controles de aislamiento (organización de la sesión, FK compuestas), de autorización (`@PreAuthorize` en los 7 endpoints), de concurrencia (`FOR UPDATE` y *advisory locks*), de integridad (CHECK y triggers) y de reautenticación están presentes y tienen pruebas.

| Id | Severidad | Verificación | Hallazgo |
|---|---|---|---|
| H-AGE-01 (= H-03) | Baja-media (arquitectura) | CONFIRMADO, **vigente** | Ciclo de paquetes `agentes ↔ integraciones` |
| H-AGE-02 (relacionado con H-04) | Baja (capas) | CONFIRMADO | `AgenteRepositorio` devuelve un DTO de `web.dto`, que además consume `WazuhPullService` |
| H-AGE-03 | Baja (documentación en código) | CONFIRMADO | Comentarios que dicen que V5 no está aplicada o que el cliente PULL no existe |
| H-AGE-04 | Baja (código sin uso) | CONFIRMADO | `AgenteRepositorio.agenteAprobado` no se usa en producción |
| H-AGE-05 | Baja (diseño de controles) | CONFIRMADO | Rechazar y asociar activo no exigen reautenticación; asociar activo basta con `AGENTES_SOLICITAR` |
| H-AGE-06 | Baja (validación) | PLAUSIBLE | Un nombre o motivo formado solo por espacios Unicode pasa `@NotBlank` y termina en `409 CONFLICTO` genérico |
| H-AGE-07 | Baja (regla A1 diferida) | CONFIRMADO | Sin endpoint en la fuente, `exigirAsignado` no comprueba la asignación ni la identidad por instancia |
| H-AGE-08 | Baja (mantenibilidad) | CONFIRMADO | Los 4 estados están escritos en 4 lugares y las cláusulas de filtro dos veces |
| H-AGE-09 | Información (frontend) | CONFIRMADO | La interfaz no usa `GET /{id}` ni `PUT /{id}/activo` y no pagina más allá de 100 |
| H-AGE-10 | Información (concurrencia) | CONFIRMADO | `version` se incrementa pero no se usa como control optimista |
| H-AGE-11 | Información | PLAUSIBLE / POR_VERIFICAR | Un `RAISE EXCEPTION` de los triggers terminaría probablemente en `500 ERROR_INTERNO` |
| H-AGE-12 | Baja (exposición potencial) | CONFIRMADO | El `toString` implícito de `AprobarRequest` y `RevocarRequest` incluye la contraseña |

## H-AGE-01. Ciclo `agentes ↔ integraciones` (reverificación de H-03)

- **Evidencia (2026-11-25):**
  - `agentes/servicio/AgenteService.java`: `import …integraciones.repositorio.FuenteRepositorio` (línea 14), campo `fuentes` (35), usos en 58, 62 y 103; `VinculacionWazuh` por nombre calificado (38 y 41) y su uso (65); `AsignacionesWazuh.instancia` (59 y 64);
  - `integraciones/servicio/WazuhPullService.java`: `import …agentes.repositorio.AgenteRepositorio` (19), campo (101), constructor (110), `agentes.listar` (447) y `agentes.registrarConexion` (535); usa `AgenteResponse` en `aprobados`;
  - `integraciones/config/WazuhPullConfig.java`: `import` (20) y parámetro del *bean* (84).
- **Coincide** con `../07_INTEGRACIONES/04_HALLAZGOS.md` H-03 y `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` H-03: mismas líneas; no hay ciclo de *beans*.
- **Consecuencia:** un cambio en la firma de `AgenteRepositorio.listar` o de `AgenteResponse` rompe la compilación de `integraciones`, y uno en `FuenteRepositorio.Fila`, `VinculacionWazuh` o `AsignacionesWazuh.instancia`, la de `agentes`.
- **Recomendación:** la de `ARQUITECTURA/01` H-03 (un tipo propio del repositorio en lugar del DTO web; valorar mover la consulta de aprobados a una interfaz pequeña). Sin cambios en esta tarea.

## H-AGE-02. El repositorio devuelve un DTO web

- **Evidencia:** `AgenteRepositorio.java`, línea 13 (`import …agentes.web.dto.AgenteDtos.AgenteResponse`), `MAPA` (28–32) y los tipos de retorno de `porId`, `bloquear` y `listar`. `WazuhPullService.aprobados` (447) recibe ese mismo DTO.
- **Consecuencia:** la capa de datos depende de la capa web; cambiar el contrato JSON (por ejemplo, ocultar `solicitadoPor`) obliga a tocar el repositorio y el sondeo Wazuh.
- **Recomendación:** un record de fila en `repositorio` y la conversión en el servicio. Es el mismo patrón que H-04.

## H-AGE-03. Comentarios desactualizados

| Ubicación | Texto | Realidad |
|---|---|---|
| `backend/sql/propuestas/V5__agentes_wazuh.sql`, línea 1 | «PROPUESTA (NO APLICADA, NO esta en db/migration)» | Aplicada en `Incidesec_test` el 2026-11-10 (estrategia C) e incluida en el SQL de 47 tablas. Sigue fuera de `db/migration` (correcto) |
| `AgenteRepositorio.java`, línea 16 | «migracion V5, propuesta: puede NO existir en la base» | Puede no existir (`incidesec_dev`); «propuesta» ya no describe el estado de `Incidesec_test` |
| `AgenteRepositorio.java`, línea 69 | `agenteAprobado`: «Lo usara el cliente PULL de Wazuh (aun no existe)» | `WazuhPullService` existe y no lo usa (H-AGE-04) |
| `AgenteRepositorio.java`, línea 138 | `registrarConexion`: «lo informara el conector cuando exista» | Lo informa `WazuhPullService.registrarEstados` |
| `AgenteService.java`, línea 22 | «Agentes Wazuh por organizacion (V5, propuesta)» | Ídem a la línea 16 |
| `AgenteServiceTest.java`, línea 35 | «la tabla agentes_wazuh depende de la migracion V5, aun no aplicada» | Ídem |
| `frontend/src/features/agentes/pages/AgentesPage.tsx`, líneas 17–18 | «la conexion real con Wazuh (cliente PULL) aun no existe» | Existe, apagado por defecto. El texto **visible** (`agents.notConnected`) sí es correcto |

- **Consecuencia:** un lector (o un tribunal) puede deducir que la funcionalidad no está implementada.
- **Recomendación:** actualizar los comentarios con autorización (cambio solo de comentarios). La cabecera SQL puede conservar «no está en `db/migration`».

## H-AGE-04. `agenteAprobado` sin uso en producción

- **Evidencia:** `grep -rn "agenteAprobado" backend/src` solo encuentra la declaración (línea 71) y `ColectorIngestaIT` (líneas 433–441).
- **Consecuencia:** dos formas de responder «¿está aprobado?» (`agenteAprobado` y `listar(..., "APROBADO", ...)` + `Set`): si una cambia, la prueba sigue validando la que no se usa.
- **Recomendación:** usarlo en `WazuhPullService.guardar` o retirarlo con su prueba (decisión del estudiante).

## H-AGE-05. Asimetría en los controles de las transiciones

- **Evidencia:** `aprobar` (línea 122) y `revocar` (153) llaman a `politicas.reautenticar`; `rechazar` (139–148) y `fijarActivo` (164–176) no. `AgenteController.activo` (62) exige `PERM_AGENTES_SOLICITAR`, no `AGENTES_APROBAR`, y `fijarActivo` admite agentes `APROBADO`.
- **Valoración:** coherente con el riesgo (rechazar no concede acceso; el activo es un dato informativo que no cambia la identidad), pero **no está documentado como decisión** en el código, salvo el Javadoc de la clase del controlador.
- **Consecuencia:** un usuario que solo puede solicitar puede cambiar el activo asociado a un agente **ya aprobado** por otra persona. Queda auditado (`AGENTE_ACTIVO_ASOCIADO`).
- **Recomendación:** registrar la decisión en `docs/estado/DECISIONES_TECNICAS.md` (lo hace el documentador principal) o restringir `fijarActivo` sobre `APROBADO` a `AGENTES_APROBAR`.

## H-AGE-06. Espacios Unicode y `409 CONFLICTO` genérico

- **Evidencia:**
  - `@NotBlank` de Hibernate Validator comprueba `trim().length() > 0`; `String.trim()` solo quita caracteres `≤ U+0020`;
  - `TEXTO` admite cualquier carácter que no sea de control C0 o `DEL`, por ejemplo `U+2003` (espacio largo) o `U+3000`;
  - el servicio aplica `strip()` (`nombreEquipo().strip()`, línea 110; `motivo.strip()`, 144 y 157), que **sí** quita los espacios Unicode;
  - el resultado `""` viola `CHECK (btrim(nombre_equipo) <> '')` o el `CHECK` del motivo (`btrim(coalesce(motivo_revocacion, '')) <> ''`);
  - la violación de `CHECK` (SQLSTATE 23514) llega como `DataIntegrityViolationException`, que **no** es `DuplicateKeyException`, así que el `catch` del servicio no la captura y `GlobalExceptionHandler.conflicto` responde `409 CONFLICTO`.
- **Consecuencia:** un error de entrada (debería ser `400`) se informa como conflicto genérico. No hay riesgo de integridad: la base rechaza el dato.
- **Verificación:** PLAUSIBLE; no hay prueba que lo ejercite y no se ejecutó.
- **Recomendación:** validar con `strip().isEmpty()` en el servicio o con un `@Pattern` que exija un carácter visible.

## H-AGE-07. A1 diferido cuando la fuente no tiene endpoint

- **Evidencia:** `AgenteService.exigirAsignado`, línea 60: `if (inst == null) return;`. El Javadoc (52–54) lo declara: «Sin endpoint no hay instancia: se permite registrar, pero el sondeo no importara nada hasta que la asignacion coincida (la comprobacion definitiva esta en WazuhPullService)».
- **Consecuencias:**
  1. un agente puede quedar `APROBADO` sin ninguna comprobación de asignación del operador;
  2. si después se configura el endpoint, puede haber **dos** vinculaciones vigentes del mismo id en dos fuentes de la misma instancia (el índice único es por fuente y `endpointsVigentes` solo se consulta al aprobar);
  3. en la interfaz, «Aprobado» no implica «importable».
- **Mitigación existente:** `WazuhPullService` filtra con `vinculacion.autorizados` en cada sondeo (líneas 328–333) y `FuenteRepositorio.wazuhProgramables` exige `endpoint_publico IS NOT NULL`; ninguna alerta se importa sin asignación válida.
- **Recomendación:** al fijar el endpoint de una fuente con agentes vigentes, revalidar su A1 (por ejemplo en `FuenteService`), o mostrar en la interfaz un estado «aprobado, sin asignación verificada».

## H-AGE-08. Lista de estados y filtros duplicados

- **Evidencia:** los 4 estados aparecen en el `CHECK` de V5 (línea 16), en `AgenteService.listar` (`Set.of`, 83), en `agentesApi.ts` (`EstadoVinculacion` y `ESTADOS_VINCULACION`, 4–5) y en `es.ts`/`en.ts` (`agents.states`); las cláusulas `AND estado_vinculacion = ?` y `AND fuente_id = ?` se repiten en `listar` y `contar` (97–98 y 108–109). Las cadenas `"SOLICITADO"`, `"APROBADO"`, `"RECHAZADO"` y `"REVOCADO"` se repiten como literales en el servicio y el repositorio; no hay `enum`.
- **Consecuencia:** añadir un estado exige tocar 5 lugares; un error tipográfico en un literal no lo detecta el compilador.
- **Recomendación:** constantes o un `enum` en el servicio; un método privado que construya el `WHERE` común.

## H-AGE-09. Cobertura de la interfaz

- **Evidencia:** `agentesApi.ts` no tiene funciones para `GET /{id}` ni `PUT /{id}/activo`; `listar` siempre pide `tamano=100` sin `pagina`.
- **Consecuencia:** la asociación de activos solo es usable por API (Postman); con más de 100 agentes en un filtro, la pantalla no muestra los más antiguos.
- **Recomendación:** si se necesita, añadir la paginación y la asociación de activos (requiere autorización: es una funcionalidad nueva de la interfaz).

## H-AGE-10. `version` sin control optimista

- **Evidencia:** `aprobar`, `rechazar`, `revocar` y `fijarActivo` hacen `version = version + 1`; ningún `WHERE` compara la versión y ningún DTO de entrada la recibe. `registrarConexion` no la incrementa.
- **Consecuencia:** ninguna (la concurrencia la resuelve `FOR UPDATE`). La columna podría hacer creer que hay control optimista.
- **Recomendación:** documentarlo como contador; no cambiar.

## H-AGE-11. Mensaje de error de los triggers

- **Evidencia:** `fn_validar_agente_wazuh` y `fn_proteger_agente_wazuh` usan `RAISE EXCEPTION` sin `ERRCODE`, que en PostgreSQL produce SQLSTATE `P0001` (`raise_exception`). `GlobalExceptionHandler` solo trata como `409` `DataIntegrityViolationException` y `ObjectOptimisticLockingFailureException`.
- **Hipótesis:** el traductor de excepciones de Spring no clasifica `P0001` como violación de integridad, así que llegaría como otra `DataAccessException` y `inesperado` respondería `500 ERROR_INTERNO`. **POR_VERIFICAR:** no se comprobó la tabla de códigos de Spring ni se ejecutó.
- **Alcance práctico:** el servicio comprueba el tipo de fuente y el estado **antes** de escribir y bajo bloqueo, así que la vía HTTP no debería llegar al trigger. Solo afectaría a un defecto futuro del servicio.
- **Recomendación:** ninguna ahora; si se quisiera, declarar `ERRCODE = 'check_violation'` en los `RAISE`.

## H-AGE-12. Contraseña en el `toString` de dos records

- **Evidencia:** `AprobarRequest(String passwordActual, …)` y `RevocarRequest(String passwordActual, …)` no redefinen `toString`; el implícito de un record incluye todos los componentes.
- **Consecuencia actual:** ninguna; el paquete no tiene registros (`grep` de `log` sin resultados) y `GlobalExceptionHandler.handleMethodArgumentNotValid` solo usa nombres de campo. **Riesgo futuro:** un `log.debug("{}", req)` expondría la contraseña en los registros.
- **Recomendación:** redefinir `toString` para ocultar el campo, o recordarlo en la guía de desarrollo. Comprobar si el mismo patrón se repite en otros DTO con contraseña (fuera del alcance de este bloque).

## Discrepancias con `docs/estado/DECISIONES_TECNICAS.md` (solo se registran; ese archivo no se modifica en esta tarea)

| Decisión | Texto | Código actual |
|---|---|---|
| D-V5-01 | `AgentesWazuhMigracionIT` «(base temporal, 7 pruebas)» y «propuesta de DDL, no aplicada» | 8 `@Test` en el archivo; V5 aplicada en `Incidesec_test` (D-DB-41) |
| D-V5-04 | «Pendiente D1 del informe V5: un `APROBADO` puede retroceder y perder su aprobador» | `fn_proteger_agente_wazuh` ya impide `APROBADO → SOLICITADO` (comprobación de transiciones) y reescribir `aprobado_por`/`aprobado_at`; `AgentesWazuhMigracionIT.cicloDeVidaCoherente…` lo prueba (líneas 141–143). El pendiente parece resuelto: POR_VERIFICAR con el estudiante |
| D-V5-08 | «Sin conexión a Wazuh ni endpoint de estado de conexión» | Ya marcada «SUPERADA en su premisa»; `WazuhPullService` sí escribe el estado de conexión (no hay endpoint público, correcto) |
| D-C4-05 | «`agentes_wazuh` solo como propuesta (sin DDL)… sin crear» | Superada por D-V5-01 y D-DB-41 |

## Prioridad sugerida (sin aplicar)

1. **H-AGE-07** (comunicar en la interfaz que «aprobado» puede no ser importable) y **H-AGE-06** (respuesta `400` correcta): antes de una demostración con usuarios.
2. **H-AGE-03**: cambio solo de comentarios, barato y útil para la defensa.
3. **H-AGE-01, H-AGE-02 y H-AGE-08**: arquitectura, después de la defensa.
4. **H-AGE-04, H-AGE-05, H-AGE-09 a H-AGE-12**: decisión del estudiante.

## Cierre para la defensa

**Explicación oral (~1 minuto).** «No hay hallazgos graves en `agentes`. El más importante para la arquitectura es el ciclo con `integraciones`, ya conocido como H-03. Para el comportamiento, dos detalles: si una fuente no tiene endpoint, la aprobación no comprueba la asignación del operador, aunque el sondeo sí lo hace y nunca importa alertas de un agente no asignado; y un texto formado solo por espacios Unicode termina en un 409 genérico en vez de un 400. El resto son comentarios desactualizados, duplicaciones y un método sin uso.»

**Preguntas difíciles.**
1. *¿Por qué H-AGE-07 no es Alta?* Porque la frontera de confianza está en el sondeo: `WazuhPullService` vuelve a aplicar A1 y descarta las alertas de agentes no autorizados.
2. *¿H-AGE-06 permite guardar un nombre vacío?* No; la base lo rechaza. El problema es solo el código de respuesta.
3. *¿Por qué H-AGE-11 es POR_VERIFICAR?* Porque depende de cómo Spring traduce el SQLSTATE `P0001`, que no se comprobó ni se ejecutó.

**Errores conceptuales a evitar.**
- Presentar un hallazgo PLAUSIBLE como comprobado.
- Decir que H-03 impide arrancar la aplicación.
- Decir que estos hallazgos se corrigieron.
