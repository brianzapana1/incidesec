# 07_INTEGRACIONES — Asignación de agentes, vinculación de instancias y verificación de Wazuh

> Código (17 métodos y constructores explícitos):
> - `servicio/AsignacionesWazuh.java` (111 líneas, 1 tipo, 7);
> - `servicio/VinculacionWazuh.java` (88 líneas, 1 tipo, 7);
> - `servicio/VerificacionWazuhService.java` (107 líneas, 3 tipos, 3).
>
> Verificado el 2026-11-24 en `198693f`. Plantilla A–J: ver `01_CONFIGURACION_Y_CADENA_DEL_COLECTOR.md`.

**El problema que resuelven.** Un Wazuh puede ser **compartido** (un operador lo administra para varias empresas) o **dedicado** (de una sola empresa). Con una credencial válida de un Wazuh compartido se ven **todos** sus agentes. Por eso, **tener una credencial no prueba la propiedad**: hace falta una decisión del operador de la plataforma.

## 1. `AsignacionesWazuh` (`final`, líneas 22–111)

### 1.0 La clase

- **A.** Configuración del operador: `INCIDESEC_WAZUH_ASIGNACIONES` (`WazuhPullConfig.asignacionesWazuh`). Formato `uuid-org@host:puerto=001|002`, con entradas separadas por coma, o `uuid-org@host:puerto=*` para confirmar que la instancia es **dedicada**. Mapas `duenos` (instancia#agente → organización) y `dedicadas` (instancia → organización). `ID = [A-Za-z0-9._-]{1,100}`, el mismo alfabeto que el CHECK de `agentes_wazuh.wazuh_agent_id`.
- **B.** Asignación **administrativa** de agentes a organizaciones (A1, 2026-11-13): la decide el operador, **nunca** un ADMIN de una organización. Escribir el id de un agente ajeno no basta para apropiárselo.
- **H.**
  - Identidad de un agente = (instancia, id). Dos instalaciones distintas pueden repetir `001` sin confundirse.
  - Su Javadoc dice que sustituye provisionalmente a una tabla de la V6 «no autorizada». La V6 se aplicó el 2026-11-13, y la confirmación de dedicadas desde la interfaz ya existe (`PlataformaWazuhService`). La variable sigue vigente como alternativa sin V6 (H-INT-07).

### 1.1 Elementos

| Elemento (líneas) | Resumen A–J |
|---|---|
| `AsignacionesWazuh(String config)` (31–67) | **D:** vacío → ninguna asignación (nada se aprueba ni se importa desde fuentes con endpoint). Por cada entrada: exige `@` y `=` (`invalida`), un UUID válido y una instancia normalizable. `*` → `dedicadas.putIfAbsent`: dos organizaciones → `IllegalStateException`. Si no, cada agente debe cumplir `ID`, y un agente asignado a dos organizaciones → excepción. Al final, una instancia dedicada con agentes asignados a **otra** organización → excepción. **F:** cualquier contradicción **aborta el arranque**. **I:** `AsignacionesWazuhTest.unaConfiguracionContradictoriaOMalFormadaAbortaElArranque` |
| `boolean dedicada(UUID org, String instancia)` (70–72) | El operador confirmó esa instancia como dedicada a esa organización |
| `private static IllegalStateException invalida(String)` (74–76) | Mensaje con el formato esperado |
| `static String instancia(String url)` (79–90) | `host:puerto` de una URL, con el host en minúsculas, sin punto final y 443 por defecto; `null` si no se puede determinar. Lo usan `VinculacionWazuh`, `CredencialSalienteService`, `VerificacionWazuhService`, `AgenteService` y `PlataformaWazuhService`. **I:** `AsignacionesWazuhTest.asignaPorInstanciaYAgenteYNormalizaLaInstancia` |
| `boolean asignado(org, instancia, agenteId)` (93–95) | El operador asignó **ese** agente de **esa** instancia a **esa** organización |
| `boolean asignadaAOtra(org, instancia)` (98–103) | Algún agente de la instancia asignado a **otra** organización, o la instancia dedicada a otra: la instancia es compartida |
| `Set<String> asignados(org, instancia, Set<String> ids)` (106–110) | Filtra los ids a los asignados (`TreeSet` ordenado) |

- **J.** «¿Qué pasa si el operador se equivoca y asigna el agente 001 a dos empresas?» El backend no arranca y el mensaje indica el agente y la instancia.

## 2. `VinculacionWazuh` (líneas 29–88; *bean* en `WazuhPullConfig`)

### 2.0 La clase

- **A.** `COMPARTIDA` y `DEDICADA`; `JsonMapper`; `FuenteRepositorio` y `AsignacionesWazuh`.
- **B.** Decidir **quién puede incorporar** agentes de una instancia (A1 ampliado, D-WZ-11):
  - **COMPARTIDA** (por defecto): cada agente debe estar asignado por el operador;
  - **DEDICADA**: los agentes se incorporan **sin** asignación por agente solo si se cumplen tres condiciones:
    1. la organización la declaró `DEDICADA` (`configuracion.modalidad`);
    2. la fuente superó la verificación de solo lectura (`configuracion.verificacion`, escrita por el servidor con la credencial, el permiso de lectura y el `cluster_uuid` de **esa** instancia);
    3. el operador la **confirmó** (`configuracion.confirmacion`, escrita por el SUPERADMIN, o `org@host:puerto=*` sin V6).

    Además, **ninguna otra** organización demostró acceso a la misma instancia (mismo `host:puerto` o `cluster_uuid`) ni tiene agentes asignados en ella.
- **H.** Si dos organizaciones demuestran acceso, la instancia **es** compartida: `CONFLICTO`, y falla cerrada. Un *proxy* propio podría reescribir el host y el `cluster_uuid`; por eso la verificación prueba el **acceso**, y la **propiedad** la decide el operador (auditoría del 2026-11-13, A-1 y A-3).

### 2.1 Elementos

| Elemento (líneas) | Resumen |
|---|---|
| `VinculacionWazuh(FuenteRepositorio, AsignacionesWazuh)` (38–41) | Inyección |
| `static String modalidad(String configuracion)` (43–45) | `DEDICADA` solo si lo dice la configuración; en cualquier otro caso, `COMPARTIDA` |
| `static boolean confirmada(Fila, String instancia, String cluster)` (64–67) | La `confirmacion` vale solo para la **misma** instancia y el **mismo** `cluster_uuid` de la prueba vigente: si la instalación cambia, hay que confirmar de nuevo |
| `boolean autorizado(org, Fila, agenteId)` (69–72) | Asignado por el operador, o (con un id no nulo) estado `DEDICADA_VERIFICADA`. Lo usan `AgenteService` (aprobar un agente) y `VerificacionWazuhService` (qué agentes mostrar) |
| `Set<String> autorizados(org, Fila, Set<String> ids)` (75–78) | Todos los ids si la instancia está `DEDICADA_VERIFICADA`; si no, los asignados. Lo usa `WazuhPullService` antes de descargar |
| `static JsonNode leer(String json)` (80–87) | Lee la configuración de forma tolerante: si no es un objeto válido, devuelve `{}` |

### 2.2 `String estado(UUID org, Fila f)` (líneas 48–58)

- **D.**
  1. Sin instancia → `SIN_ENDPOINT`.
  2. Sin modalidad `DEDICADA` → `COMPARTIDA`.
  3. Sin `verificacion` de esta instancia o sin `clusterUuid` → `DEDICADA_SIN_VERIFICAR`.
  4. `organizacionesVerificadas(inst, cluster)`. Si `asignadaAOtra` o alguna **otra** organización tiene prueba → `CONFLICTO`.
  5. Confirmación del operador (variable o `confirmacion`) → `DEDICADA_VERIFICADA`; si no → `DEDICADA_SIN_CONFIRMAR`.
- **F.** Uno de los seis estados.
- **I.** `ConsolidacionIntegracionesTest.laModalidadDedicadaSoloAutorizaConPruebaVigenteYSinOtraOrganizacion`, `laAsignacionDelOperadorIndicaSiLaInstanciaEsDeOtra`; `VerificacionWazuhIT.siOtraOrganizacionDemuestraAccesoALaMismaInstanciaEsCompartida…`, `sinConfirmacionDelOperadorLaVerificacionNoBasta…`.
- **J.** «¿Por qué no basta con declararla dedicada?» Porque cualquier ADMIN podría declararlo e incorporar los equipos de otra empresa que use el mismo Wazuh.

## 3. `VerificacionWazuhService` (`@Service`, líneas 30–107)

### 3.0 La clase y sus records

- **A.** `AgenteVerificado(id, nombre, sistemaOperativo, estado, incorporable)` (33–34) y `Resultado(pasos, instancia, versionIndexer, versionManager, modalidad, vinculacion, agentes, agentesNoAutorizados)` (36–38). Un `TransactionTemplate` propio; reloj del sistema.
- **B.** Paso de vinculación del asistente «Integraciones > Wazuh > Conectar servidor».

| Elemento (líneas) | Resumen |
|---|---|
| `VerificacionWazuhService(WazuhPullService, FuenteRepositorio, VinculacionWazuh, AuditoriaService, PlatformTransactionManager)` (49–56) | Inyección; crea el `TransactionTemplate` |

### 3.1 `Resultado verificar(UsuarioAutenticado actor, UUID fuenteId)` (líneas 58–72)

- **D.**
  1. `wazuh.inspeccionar(actor, fuenteId)` **fuera** de transacción: no retiene una conexión de base de datos durante la red.
  2. `tx.execute(registrar(…))`.
  3. Calcula el estado de vinculación.
  4. Muestra **solo** los agentes que esta organización puede incorporar; del resto, solo el número (auditoría A-2: con la credencial de un Wazuh compartido se verían los equipos de otras empresas).
  5. `CONFLICTO` se muestra como `DEDICADA_SIN_CONFIRMAR` (auditoría M-2: revelaría que otra organización usa la misma instancia). La auditoría conserva el estado real.
- **I.** `VerificacionWazuhIT.laVerificacionEsDeSoloLecturaRegistraLaPruebaYPermiteIncorporarAgentesDeLaInstalacionDedicada`, `credencialIncorrectaOTlsNoConfiableFallanSinRegistrarPrueba`, `moduloDeshabilitadoYFuenteAjena`.

### 3.2 `private Fila registrar(actor, fuenteId, Inspeccion i)` (líneas 74–106)

- **D.**
  1. **Orden de bloqueo:** el *advisory* de la instancia y después la fila de la fuente (el mismo orden que la aprobación de agentes y la confirmación del SUPERADMIN, así que no hay ciclo de espera).
  2. Hay **prueba** solo con `cluster_uuid`, paso `INDEXER_LECTURA` en `OK` y endpoint **actual** igual a la instancia inspeccionada (pudo cambiar durante la inspección; auditoría M-1).
  3. Con prueba: escribe `verificacion = {instancia, clusterUuid, versionIndexer?, versionManager?, modalidad, verificadaAt, verificadaPor}` con `fijarConfiguracion` y vuelve a leer la fila.
  4. Audita `WAZUH_VERIFICACION` con `PRUEBA_REGISTRADA` o `SIN_PRUEBA`, la vinculación, los agentes visibles y los pasos no `OK` como `PASO.ESTADO.CODIGO`, todo recortado a 300 caracteres (el patrón del motivo de auditoría).
- **H.** El cliente **no** puede escribir `verificacion` (`FuenteService.configuracion` la descarta), y editar la fuente la borra.
- **I.** `VerificacionWazuhIT.elClienteNoPuedeEscribirLaPruebaYEditarLaFuenteLaBorra`, `sinPermisoDeLecturaNoSeRegistraLaPrueba`.
- **J.** «¿Qué contiene la prueba?» Solo identificadores técnicos y versiones; ningún secreto (ver `03_FUENTES.md` §1.4).

## 4. Preguntas de defensa del archivo

1. **«¿Una empresa puede ver los equipos de otra si comparten el Wazuh?»** No: la verificación muestra solo los agentes autorizados para ella, y el sondeo solo importa esos.
2. **«¿Quién confirma que un Wazuh es de una sola empresa?»** El SUPERADMIN (`11_PLATAFORMA`, flujo P-09) o el operador con `INCIDESEC_WAZUH_ASIGNACIONES`.
3. **«¿Qué pasa si la empresa cambia el endpoint después de confirmar?»** La confirmación deja de valer (otra instancia u otro `cluster_uuid`) y hay que verificar y confirmar de nuevo.
