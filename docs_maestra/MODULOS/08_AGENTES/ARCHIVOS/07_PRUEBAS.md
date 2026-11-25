# 08_AGENTES — Pruebas

> Verificado el 2026-11-25 en `b4b71e8`. **Ninguna de estas pruebas se ejecutó en esta tarea** (no se modificó código; `CLAUDE.md`: «No reejecutar toda la suite solo para documentar»). Se describe el **cuerpo real** de cada caso: preparación, acción, aserciones y defecto que detectaría. Las cifras históricas de ejecución están en `docs/estado/ESTADO_ACTUAL.md`, no aquí.

| Archivo | Líneas | Casos | Tipo | Requisitos |
|---|---:|---:|---|---|
| `backend/src/test/java/com/incidesec/backend/agentes/AgenteServiceTest.java` | 172 | 9 `@Test` | Unitaria, Mockito, sin Spring ni PostgreSQL | Ninguno (`mvn test`) |
| `backend/src/test/java/com/incidesec/backend/agentes/AgentesIT.java` | 243 | 6 `@Test` | Integración HTTP con MockMvc sobre `Incidesec_test` (hereda `seguridad.IntegracionBase`) | `INCIDESEC_TEST_DB_*`; V5 aplicada (si no, `Assumptions` la **omite**) |
| `backend/src/test/java/com/incidesec/backend/AgentesWazuhMigracionIT.java` | 181 | 8 `@Test` | Integración de la migración en una base **temporal** | `INCIDESEC_TEST_DB_*` y privilegio `CREATE DATABASE` |
| `frontend/src/features/agentes/agentes.test.tsx` | 65 | 4 `it` | Vitest + Testing Library con `fetch` simulado (`simularApi`) | `pnpm test` |

## 1. `AgenteServiceTest` (9 casos)

**Preparación común** (líneas 36–67):
- *mocks* de `AgenteRepositorio`, `FuenteRepositorio`, `AuditoriaService`, `PoliticaAutenticacionService` y `UsuarioAutenticado`;
- `VinculacionWazuh` **real** con `new AsignacionesWazuh("")` (sin asignaciones);
- el constructor de la prueba fija `actor.organizacionId() → org`, `actor.usuarioId() → usuario`, `repo.disponible() → true` y `fuentes.porId(org, fuenteId) → fuente("WAZUH")` **sin endpoint** (comentario: «sin endpoint: sin instancia que asignar»), así que `exigirAsignado` siempre sale en el paso 4;
- auxiliares: `fuente(tipo)` crea un `FuenteRepositorio.Fila`; `agente(estado, agenteId)` crea un `AgenteResponse`; `codigo(Runnable)` devuelve el código de la `ApiException` lanzada.

| # | Caso | Acción y aserciones | Defecto que detecta |
|---:|---|---|---|
| 1 | `sinLaTablaV5TodaOperacionDa503NuncaUnExitoSimulado` | `disponible → false`; `listar` → `503` y `AGENTES_NO_DISPONIBLE`; `solicitar` y `aprobar` → mismo código; `insertar` y `reautenticar` **nunca** llamados | Un método que olvide `exigirDisponible`, o que reautentique antes de comprobarlo |
| 2 | `solicitarExigeFuenteWazuhDeLaOrganizacionYActivoPropio` | Fuente ausente → `404`; fuente `CORREO` → `FUENTE_NO_WAZUH`; activo inexistente → `404`; `insertar` nunca llamado | Aceptar fuentes ajenas o de otro tipo, o activos inexistentes |
| 3 | `solicitarRegistraSolicitudPendienteSinIdTecnicoYAudita` | `solicitar(" pc ", "  ")` → se espera `insertar(org, fuenteId, null, null, "pc", usuario)` (si no coincide, el *mock* devuelve `null` y `porId` no encuentra nada); estado `SOLICITADO`; `registrarDetalle(..., "AGENTE_SOLICITADO", "agente_wazuh", id, …)` verificado | No recortar el nombre, no convertir un id en blanco en `null`, no auditar |
| 4 | `duplicadoVigenteDa409` | `insertar` lanza `DuplicateKeyException` → `AGENTE_DUPLICADO`; `registrarDetalle` nunca | Dejar escapar la excepción como `500` o auditar un alta fallida |
| 5 | `aprobarExigeReautenticacionEstadoPendienteEIdTecnico` | `reautenticar(actor, "mal", …)` lanza `403` → código `REAUTENTICACION_REQUERIDA` y `bloquear` nunca; `bloquear → vacío` → `404`; `APROBADO` → `ESTADO_INVALIDO`; `SOLICITADO` sin id y sin id en la aprobación → `AGENTE_SIN_ID`; `aprobar` del repositorio nunca | Mirar el estado antes de reautenticar; aprobar sin id; aprobar un no pendiente |
| 6 | `unSoloAdministradorPuedeSolicitarYAprobarSinDobleControlPeroQuedaAuditadoConResponsable` | Solicitud con `"007"` del mismo usuario; aprobación sin id → `APROBADO`; `aprobar(org, id, "007", usuario)` y auditoría `AGENTE_APROBADO` verificados | Que se exija sin querer un segundo aprobador, o que no se use el id de la solicitud |
| 7 | `rechazarSoloUnaSolicitudPendienteYRevocarSoloUnaAprobadaConReautenticacion` | Rechazar un `APROBADO` → `409`; revocar un `SOLICITADO` → `409` y `revocar` nunca; revocar un `APROBADO` con `" equipo dado de baja "` → `revocar(org, id, usuario, "equipo dado de baja")`; `reautenticar` llamado **2** veces | Transiciones mal comprobadas, motivo sin recortar, reautenticación omitida o movida después del estado |
| 8 | `unAgenteTerminalNoSeModificaYLaOrganizacionSaleSiempreDeLaSesion` | `fijarActivo` sobre `REVOCADO` → `ESTADO_INVALIDO`; un agente preparado en **otra** organización no se ve (`obtener` → `404`) y `porId(otraOrg, …)` nunca se llama | Modificar estados terminales; usar una organización distinta de la de la sesión |
| 9 | `filtrosInvalidosDan400` | `estado="XX"`, `pagina=-1` y `tamano=101` → `FILTRO_INVALIDO` | Límites de paginación o lista de estados mal escritos |

**Límite:** no cubre `exigirAsignado` con endpoint (lo cubren las IT del bloque 07) ni el éxito de `rechazar` y `fijarActivo` (solo `AgentesIT` cubre el de `rechazar`).

## 2. `AgentesIT` (6 casos)

**Preparación común** (líneas 39–85):
- hereda `IntegracionBase` (contexto Spring completo, `mvc`, `jdbc`, `crearOrg`, `crearRol`, `crearUsuario`, `token`, `tx`, `aleatorio`);
- `exigirV5()`: `Assumptions.assumeTrue(to_regclass('public.agentes_wazuh') IS NOT NULL)`; sin V5 el caso queda **omitido**, no aprobado (Javadoc, línea 37);
- `enviar(req, token, cuerpo)`: añade `Authorization: Bearer <token>` (modo de laboratorio que acepta `SesionCookieFilter` cuando está habilitado; ver `../../01_SEGURIDAD/`) y el JSON;
- `fuente(org, tipo)`: inserta con `FuenteRepositorio.insertar` una fuente **sin endpoint** (`null`), `PULL` si es `WAZUH`;
- `solicitar(...)`: `POST` que exige `201` y `SOLICITADO`, devuelve el id;
- `auditoria(org, accion, entidad)`: cuenta filas de `eventos_auditoria`.

| # | Caso | Acción y aserciones | Defecto que detecta |
|---:|---|---|---|
| 1 | `sinSesionDa401YCadaOperacionExigeSuPermiso` | Sin sesión → `401`; usuario con solo `INCIDENTES_LEER` → `403` en `GET`, `POST` y `aprobar`; usuario con `LEER`+`SOLICITAR` → `403` en `aprobar` y `revocar`; con permiso, id desconocido → `404` (no `503` ni `500`); lista vacía `200` | Un `@PreAuthorize` ausente o con el permiso equivocado |
| 2 | `cicloCompletoSolicitarAprobarRevocarConAuditoriaYReautenticacion` | Solicitar (1 evento); aprobar con contraseña mala → `403` y estado intacto; sin id → `409 AGENTE_SIN_ID`; con `"001"` → `200 APROBADO` (1 evento); segunda aprobación y rechazo → `409`; revocar con contraseña mala → `403`; revocar → `200 REVOCADO` con motivo (1 evento); segunda revocación → `409`; `UPDATE … 'APROBADO'` y `DELETE` directos → excepción del trigger; la contraseña **no** aparece en `eventos_auditoria` | Ciclo roto, auditoría ausente o duplicada, triggers ausentes, contraseña filtrada a la auditoría |
| 3 | `rechazarUnaSolicitudPendienteYValidarEntradas` | `motivo: ""` → `400`; rechazo → `200 RECHAZADO` (1 evento); aprobar después → `409`; id técnico `"a b; DROP"` → `400`; nombre `"  "` → `400`; fuente inexistente → `404`; `?estado=INVENTADO` y `?tamano=1000` → `400` | Validación declarativa o de filtros ausente |
| 4 | `laFuenteDebeSerWazuhYUnAgenteVigenteNoSeDuplica` | Fuente `API` → `400 FUENTE_NO_WAZUH`; `agente-9` dos veces en la misma fuente → `409 AGENTE_DUPLICADO`; en **otra** fuente → `201` | Índice único ausente, o demasiado amplio |
| 5 | `aislamientoEntreOrganizacionesNadaDeOtraOrganizacionEsVisibleNiOperable` | B no ve, aprueba, rechaza ni revoca el agente de A (`404` en todo); B no solicita con la fuente de A (`404`); el estado de A sigue `SOLICITADO`; B tiene 0 filas; un `INSERT` directo con la fuente de A en la organización B falla (FK compuesta) | Fuga entre organizaciones en Java o en la base |
| 6 | `aprobacionesConcurrentesDelMismoAgenteSoloUnaTieneExito` | 4 hilos esperan un `CountDownLatch` y aprueban el mismo agente con la misma contraseña; exactamente 1 × `200`, 3 × `409` y 1 evento `AGENTE_APROBADO` | Falta de `FOR UPDATE`: varias aprobaciones o auditorías duplicadas |

**Límite:** las fuentes no tienen endpoint, así que A1 no se ejercita aquí (lo hace `MultiempresaWazuhIT`). El `503` no se prueba aquí (la tabla existe), sino en `AgenteServiceTest`.

## 3. `AgentesWazuhMigracionIT` (8 casos)

**Preparación** (líneas 45–94):
- `@BeforeEach crearBaseTemporal`: exige las variables y que la URL termine en `/Incidesec_test`; crea `incidesec_fw_it_<12 hex>` desde la base `postgres`; aplica V1–V3 con **Flyway** (`classpath:db/migration`, `cleanDisabled(true)`); ejecuta `sql/propuestas/V5__agentes_wazuh.sql`; inserta 2 organizaciones (A y B), 2 usuarios, 4 fuentes (`FA` y `FA2` Wazuh de A, `FB` Wazuh de B y `FC` correo de A) y 2 activos;
- `@AfterEach destruirBaseTemporal`: `DROP DATABASE IF EXISTS … WITH (FORCE)`, solo si el nombre empieza por `incidesec_fw_it_` (guarda contra borrar otra base);
- auxiliares `ejecutar`, `escalar`, `solicitud(...)` (un `INSERT` en texto) y `rechaza(sql)` (espera `SQLException`).

> Construye SQL concatenando constantes de la propia prueba (no datos externos): no es un riesgo de inyección en producción.

| # | Caso | Qué comprueba |
|---:|---|---|
| 1 | `admiteSolicitudesPendientesSinIdTecnicoYConActivoPropio` | 2 inserciones válidas; valores por defecto `SOLICITADO/DESCONOCIDO`; dos pendientes sin id no chocan |
| 2 | `noPermiteAsociacionesCruzadasEntreOrganizaciones` | Falla con fuente, solicitante, activo o aprobador de B |
| 3 | `laFuenteDebeSerDeTipoWazuh` | Fuente `CORREO` → error del trigger |
| 4 | `evitaDuplicadosVigentesPorFuenteYAgentePeroNoEntreFuentesNiOrganizaciones` | Mismo `010` en la misma fuente falla; en `FA2` y en B pasa; tras `RECHAZADO` se puede solicitar de nuevo (2 filas, historial conservado) |
| 5 | `cicloDeVidaCoherenteYTrazableConAprobacionYRevocacion` | Aprobar sin id o sin aprobador falla; revocar sin motivo falla; `APROBADO → SOLICITADO` o `RECHAZADO` falla; reescribir `aprobado_at`, el id o la fuente falla; revocar con motivo pasa; reactivar y borrar fallan; renombrar el equipo pasa |
| 6 | `unaSolicitudNoSeRevocaSinAprobarseSoloSeRechaza` | `SOLICITADO → REVOCADO` falla; `→ RECHAZADO` pasa |
| 7 | `laConexionConocidaExigeFechaYNoImplicaAprobacion` | `CONECTADO` sin fecha falla; con fecha pasa y queda `SOLICITADO/CONECTADO`; `EN_LINEA` falla; ids con espacios o `'; DROP TABLE` fallan por el `CHECK` |
| 8 | `noHayColumnasParaSecretosYElRollbackLaElimina` | Ninguna columna con `secret`, `password`, `token`, `clave` ni `key` en el nombre; el rollback elimina la tabla y conserva `fuentes_integracion` |

**Defecto que detecta:** cualquier regresión en el SQL de V5 (CHECK, FK, índice, triggers o rollback), con independencia del código Java.

## 4. `agentes.test.tsx` (4 casos)

**Preparación:** `simularApi` responde `GET /api/auth/me` con los permisos del caso, `GET /api/integraciones/fuentes` con una fuente Wazuh y `GET /api/integraciones/agentes-wazuh` con una página de un agente `SOLICITADO`; `montar('/integraciones/agentes')`. Comentario: «Mocks de fetch… NO es Wazuh ni el backend real».

| # | Caso | Aserciones | Defecto que detecta |
|---:|---|---|---|
| 1 | `solo lectura: lista con la advertencia de que no hay conexión real y sin acciones` | Se ve `PC-CONTA-01`, la advertencia y «Desconocida»; no hay botones «Aprobar» ni «Solicitar» | Botones visibles sin permiso; advertencia ausente |
| 2 | `sin AGENTES_LEER la ruta queda protegida y no se consulta la API` | «No tiene acceso» y 0 llamadas a la API de agentes | `RequirePermission` ausente |
| 3 | `aprobar exige el ID de Wazuh y la contraseña actual, y se envían al backend` | Abre el formulario, escribe `001` y la contraseña, envía; la tabla muestra «Aprobado» (relectura tras invalidar); el cuerpo enviado es exactamente `{passwordActual, wazuhAgentId: '001'}`; aparece «Revocar» | Cuerpo mal formado; caché no invalidada |
| 4 | `solicitar: error del backend traducido (fuente que no es WAZUH)` | Respuesta `400 FUENTE_NO_WAZUH` → aparece un `role="alert"` | Errores no mostrados |

## 5. Pruebas de otros bloques que usan el módulo

| Prueba | Qué usa | Documento |
|---|---|---|
| `integraciones/ColectorIngestaIT.elMapeoDeAgentesWazuhSoloLoDaUnaVinculacionAprobadaDeEsaFuenteYOrganizacion` | `AgenteRepositorio.disponible`, `insertar`, `aprobar` y `agenteAprobado` (7 aserciones) | `../../07_INTEGRACIONES/ARCHIVOS/12_PRUEBAS.md` |
| `integraciones/servicio/MultiempresaWazuhIT` | `AgenteService.solicitar` y `aprobar` con el *bean* real y un simulador Wazuh; HTTP de agentes para el aislamiento | Ídem |
| `integraciones/servicio/VerificacionWazuhIT` | `AgenteService.aprobar` en instancias dedicadas (`AGENTE_NO_ASIGNADO`) | Ídem |
| `integraciones/servicio/WazuhPullIT` | Filas de `agentes_wazuh` por SQL directo; `registrarConexion` a través del sondeo | Ídem |

## 6. Huecos de cobertura (sin medir con herramienta)

- `AgenteService.fijarActivo` con éxito y `AgenteController.activo`: sin prueba Java.
- `AgenteRepositorio.registrarConexion`: solo indirecta (`WazuhPullIT`).
- `H-AGE-06` (espacios Unicode): sin prueba.
- Postman: carpeta «Agentes Wazuh» preparada y **no ejecutada** con Newman (lo dice su nombre).

## 7. Cierre para la defensa

**Explicación oral (~1 minuto).** «El módulo tiene pruebas en cuatro niveles. Las unitarias comprueban las reglas del servicio con *mocks*, incluido que sin la tabla todo da 503. Las de integración HTTP recorren el ciclo completo contra PostgreSQL, con permisos, aislamiento entre organizaciones y cuatro aprobaciones concurrentes. Otra prueba aplica la migración V5 en una base temporal y ataca directamente los CHECK y los triggers. Y en el frontend se comprueba que la pantalla respeta los permisos y envía el cuerpo correcto. En esta tarea no se ejecutaron: describo lo que cada una comprueba.»

**Preguntas difíciles.**
1. *Si V5 no está aplicada, ¿`AgentesIT` falla?* No: se omite con `Assumptions`; no cuenta como aprobada.
2. *¿Cómo sabe la prueba de concurrencia que no hubo dos aprobaciones?* Cuenta los `200` (1), los `409` (3) y los eventos `AGENTE_APROBADO` (1).
3. *¿Por qué la prueba de migración no usa `Incidesec_test`?* Para no alterar la base de pruebas compartida: crea y destruye una base `incidesec_fw_it_*`.

**Errores conceptuales a evitar.**
- Decir que estas pruebas se ejecutaron en esta tarea.
- Confundir «omitida» con «aprobada».
- Decir que `AgenteServiceTest` prueba A1 con endpoint.
