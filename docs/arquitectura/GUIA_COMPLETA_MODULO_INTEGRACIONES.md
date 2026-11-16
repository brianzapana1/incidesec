# Guía del módulo Integraciones (C1: fuentes de integración; C2: núcleo de ingesta; C3: adaptador de señales de correo; preparación de C4: normalizador Wazuh y validador de destinos; HITO D: colector por API y correo con claves de API, §22; cliente PULL de Wazuh a pedido, apagado por defecto, §23)

Fecha: 2026-11-10 · Commit de C1: `a22be65` · Commit de C2: `70d8cff` · Commit de C3: `cd6d4e6` · Preparación de C4 (Wazuh): sin commit al redactar; su hash se registrará al commitear. Estado global: **C1 implementado y probado (automatizado)**; **C2 núcleo implementado y probado a nivel de servicio (automatizado)**; **C3 implementado y probado a nivel de servicio con datos sintéticos (automatizado)**; **preparación de C4 (normalizador y validador de destinos) implementada y probada en unitarias con datos sintéticos (§19)**; **ninguno validado con infraestructura real**. **HITO D (2026-11-10, commit `329c67d`): endpoints `POST /api/ingesta/eventos` y `POST /api/ingesta/correo` y autenticación del colector por clave de API: IMPLEMENTADOS y PROBADOS con MockMvc (no con HTTP real de Tomcat). Migración V4 aplicada en `Incidesec_test` (D-DB-41). Ver §22.** C4 (Wazuh) y C5 **no implementados como funcionalidad** (hay código preparatorio de C4 sin commit: §14.14). **Cliente PULL de Wazuh a pedido (2026-11-12, commit `1430836`, apagado por defecto): IMPLEMENTADO y PROBADO contra un simulador HTTPS propio; NO VALIDADO contra Wazuh real (no instalado). Ver §23.** Detalle de C2 en §17 y de C3 en §18.

> **Nota de actualización (2026-11-13, cierre de BD):** V7 (`credenciales_salientes_fuente`) y V6 están **APLICADAS en `Incidesec_test`** desde el 2026-11-13 (47 tablas). Las menciones «no aplicada» de este documento (por ejemplo, las del módulo V7 en la sección de Wazuh PULL) son históricas. Vigente: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`. La integración con Wazuh real y con el gateway de correo sigue NO VALIDADA.

## 1. Propósito y alcance
- **Problema que resuelve:** una PYME necesita declarar qué orígenes de señales de seguridad autoriza (correo entrante, alertas de Wazuh, otra API) y en qué modo llegan (PUSH: el origen empuja; PULL: IncideSec consulta). Cada fuente queda registrada por organización, con su configuración no secreta y una **referencia** a un gestor de secretos, sin guardar nunca el secreto.
- **Incluye (C1):** alta, consulta (con filtros), actualización, activación y desactivación de fuentes; validación de entrada; auditoría de cada cambio; permisos `FUENTES_LEER` y `FUENTES_GESTIONAR`.
- **No incluye:**
  - **C2 (núcleo de ingesta): implementado a nivel de servicio** (§17). Endpoint y autenticación del colector: añadidos en HITO D (§22); antes estaban bloqueados por D-C2-01, hoy aplicada.
  - **C3 (correo): solo servicio** (§18): sin HTTP y sin gateway real. **C4: solo preparación (§19; sin cliente HTTP ni conexión a Wazuh). C5: no implementado.** La auditoría indica que C4 incluye la petición saliente a `endpointPublico` (§14.1). El alcance de C5 no figura en la documentación (POR VERIFICAR con el plan).
  - Conector real de Postfix/Rspamd y recepción de alertas de Wazuh. El PULL de Wazuh existe desde 2026-11-12, apagado por defecto y solo a pedido (§23). El colector de §22 solo acepta lo que envía un cliente con su clave de API. La tabla `senales_wazuh` no tiene uso. `senales`, `senales_correo` y `adjuntos_correo` las escriben C2 y C3 mediante los mismos servicios. No hay gateway Postfix/Rspamd conectado.
  - Peticiones salientes a `endpointPublico` (la auditoría prevé su implementación en C4 con protección SSRF).
  - Asociación de señales con incidentes (`incidente_senal`).
  - Borrado de fuentes (no hay `DELETE`), paginación y pantalla de interfaz.

## 2. Correspondencia con requisitos académicos
| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Integraciones de la sección 4 (señales de correo), sección 5 (Wazuh) y sección 6 (normalización) de `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §2 | Solo la **configuración** de fuentes (`fuentes_integracion`). La recepción y normalización no existen | D Sí · I Parcial (C1) · P Sí (automatizado) · V No | `FuentesIT` (7), `FuenteValidadorTest` (7) |
| Aislamiento por organización y auditoría (RNF-01 y RNF-04 en la matriz; IDs por confirmar) | Organización desde la sesión; 404 entre organizaciones; `FUENTE_*` en `eventos_auditoria` | D Sí · I Sí · P Sí · V No | `FuentesIT.filtraPorTipoYNoVeFuentesDeOtraOrganizacion`, `creaInactivaNoDevuelveSecretoYAudita` |
| Sección 6 del alcance (normalización de señales) y auditoría de ingesta (C2; IDs por confirmar) | Núcleo de ingesta a nivel de servicio: normalización, redacción de metadatos, deduplicación por identificador externo, ingesta parcial, idempotencia de lote e `INGESTA_REGISTRADA`. Sin endpoint HTTP | D Sí · I Parcial (C2 núcleo) · P Sí (automatizado, servicio) · V No | `IngestaIT` (13), `NormalizadorSenalTest` (5), `ClavesSecretasTest` (2), `FuenteServiceTest` (5) |
| Sección 4 del alcance (señales de correo) de `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §2 (ID por confirmar) | Adaptador de correo a nivel de servicio (C3): contrato de evento, reglas de honestidad, identidad y conflicto, correlación ENTREGA/FILTRADO y adjuntos solo como metadatos. Sin controlador | D Sí · I Parcial (servicio) · P Sí (automatizado a nivel de servicio, datos sintéticos) · V No | `CorreoIngestaIT` (10), `CorreoNormalizadorTest` (12); `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md` |

No se verificó la redacción de los requisitos contra el documento académico (el PDF no está en el repositorio). Los identificadores RF/RNF de esta tabla **no se asignan** en C1; la correspondencia queda como POR VERIFICAR en `docs/academico/MATRIZ_TRAZABILIDAD.md`.

## 3. Fundamentos necesarios
- **Fuente de integración:** un origen autorizado de señales por organización. Se identifica por `tipo` (`CORREO`, `WAZUH`, `API`) y `clave` (identificador legible, único por organización y tipo sin distinguir mayúsculas).
- **Modo PUSH / PULL:** en PUSH el origen envía los datos a IncideSec; en PULL IncideSec consulta al origen cada `intervaloSegundos`. Decisión: `CORREO` solo PUSH, `WAZUH` solo PULL, `API` ambos (`FuenteValidador.MODOS_POR_TIPO`).
- **Referencia a secreto:** el sistema guarda solo un **identificador** (p. ej. `lab/wazuh/api`) que apunta a un gestor de secretos. El valor del secreto nunca entra en la base de datos ni en la API.
- **Configuración no secreta:** objeto JSON acotado (8192 bytes UTF-8, profundidad 5) en el que se rechazan claves con apariencia de secreto y URL con credenciales.
- **Activación condicionada:** una fuente nace **inactiva**. Activarla exige `referenciaSecreto` y, si es PULL, `endpointPublico` e `intervaloSegundos`. Una fuente activa no se edita: primero se desactiva.
- **Transacciones y auditoría:** cada cambio se hace en una transacción de Spring y su evento `FUENTE_*` se registra en la misma transacción (`AuditoriaService.registrarAtomico`).
- **Señal (C2):** registro técnico recibido de una fuente autorizada. **No es un incidente**: nace `PENDIENTE`. Se identifica dentro de su fuente por el `identificadorExterno` que envía el origen; sin él no se acepta.
- **Lote e ingesta parcial (C2):** un lote de 1 a 100 eventos se procesa en una transacción y cada evento se acepta o se rechaza por separado. Estado de la ejecución: `COMPLETADA` (sin rechazos), `PARCIAL` (algún evento aceptado y algún rechazo) o `FALLIDA` (ninguno aceptado).
- **Evento de correo (C3):** hecho que declara el gateway de correo sobre un mensaje en una fase (`FILTRADO` o `ENTREGA`). IncideSec lo registra; no decide ni aplica el tratamiento SMTP.
- **Acción SMTP ejecutada frente a propuesta de Rspamd (C3):** `accionSmtp` es lo que el MTA hizo; `accionRspamd` es solo la propuesta de Rspamd (texto). Si falta `accionSmtp` queda `DESCONOCIDA`; nunca se deduce de la propuesta.
- **Identidad del evento de correo (C3):** instancia de la fuente, cola o sesión SMTP, huella del destinatario, fase y hora del log. Ningún identificador por sí solo (cola o `Message-ID`) es único.
- **Lista blanca de configuración (C3):** la configuración no secreta solo admite claves del esquema de su tipo (§9).

## 4. Arquitectura
- Paquete raíz: `backend/src/main/java/com/incidesec/backend/integraciones/`.
  - `web` y `web/dto`: `FuenteController` (REST, `@PreAuthorize`) y `FuentesDtos` (records; respuesta sin el valor de la referencia).
  - `servicio`: `FuenteService` (transacciones, auditoría, organización desde el principal) y `FuenteValidador` (reglas puras, sin BD).
  - `repositorio`: `FuenteRepositorio` (JDBC con `JdbcTemplate`, consultas con `organizacion_id` y `deleted_at IS NULL`).
  - C2 (núcleo de ingesta, sin controlador): `servicio/IngestaService` (record `ContextoFuente` como frontera de confianza; transacción por lote), `servicio/NormalizadorSenal` (normalización sin BD), `servicio/ClavesSecretas` (regla de nombres con apariencia de secreto; la usan también `FuenteValidador` y `NormalizadorSenal`), `repositorio/IngestaRepositorio` (JDBC sobre `ejecuciones_ingesta` y `senales`) y `web/dto/IngestaDtos` (contrato del lote y de la respuesta). C3 (correo, sin controlador): `servicio/CorreoIngestaService` (adaptador; llama a `IngestaService.procesarLote` con el tipo `CORREO`), `servicio/CorreoNormalizador` (contrato y reglas sin BD), `repositorio/CorreoRepositorio` (JDBC sobre `senales_correo` y `adjuntos_correo`) y `web/dto/CorreoDtos` (`EventoCorreo`, `SimboloRspamd`, `AdjuntoCorreo`, `LoteCorreoRequest`).
- Dependencias reales (constructores y llamadas): `FuenteController` → `FuenteService` → `FuenteRepositorio`, `AuditoriaService` (`seguridad/servicio`), `ApiException` (`seguridad/web`), `UsuarioAutenticado` (`seguridad/seguridad`). `FuenteService` llama a `FuenteValidador` (métodos estáticos).

```plantuml
@startuml
package "integraciones.web" { class FuenteController }
package "integraciones.servicio" { class FuenteService class FuenteValidador }
package "integraciones.repositorio" { class FuenteRepositorio }
package "seguridad" { class AuditoriaService class ApiException class UsuarioAutenticado }
FuenteController --> FuenteService
FuenteService --> FuenteValidador
FuenteService --> FuenteRepositorio
FuenteService --> AuditoriaService
FuenteService ..> ApiException
FuenteController ..> UsuarioAutenticado
@enduml
```

## 5. Inventario de archivos
| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Por qué es necesario |
|---|---|---|---|---|---|---|---|
| `integraciones/web/FuenteController.java` | `FuenteController` | Endpoints REST bajo `/api/integraciones/fuentes` | `listar`, `obtener`, `crear`, `actualizar`, `activar`, `desactivar` | `FuenteService`, `UsuarioAutenticado` | Spring MVC (cliente HTTP) | — | Entrada HTTP y autorización por permiso |
| `integraciones/web/dto/FuentesDtos.java` | `CrearFuenteRequest`, `ActualizarFuenteRequest`, `FuenteResponse` | Contrato de entrada y salida, separado de la base | — | Bean Validation, `JsonNode` | `FuenteController`, `FuenteService` | — | No exponer el valor de la referencia ni el esquema interno |
| `integraciones/servicio/FuenteService.java` | `FuenteService` | Reglas transaccionales y auditoría | `listar`, `obtener`, `crear`, `actualizar`, `activar`, `desactivar`, `configuracion` (privado), `aRespuesta` (privado) | `FuenteRepositorio`, `FuenteValidador`, `AuditoriaService`, `ApiException` | `FuenteController` | `fuentes_integracion` (R/W) vía repositorio; `eventos_auditoria` (W) vía auditoría | Lógica de negocio fuera del controlador |
| `integraciones/servicio/FuenteValidador.java` | `FuenteValidador` | Validación de tipo, clave, nombre, modo, intervalo, endpoint, referencia, configuración y requisitos para activar | `tipo`, `clave`, `nombre`, `modo`, `intervalo`, `endpoint`, `referenciaSecreto`, `configuracion`, `faltantesParaActivar` | `ApiException`, `ClavesSecretas` (C2) | `FuenteService` | — | Reglas probables sin base de datos |
| `integraciones/repositorio/FuenteRepositorio.java` | `FuenteRepositorio` (`record Fila`) | Acceso JDBC a `fuentes_integracion` | `listar`, `porId`, `bloquear` (`FOR UPDATE`), `compartir` (`FOR SHARE`, C2), `insertar`, `actualizar`, `fijarActiva` | `JdbcTemplate` | `FuenteService` | `fuentes_integracion` (R/W) | Consultas con aislamiento por organización |
| `src/test/.../integraciones/FuenteValidadorTest.java` | Unitaria | Reglas de validación | 7 `@Test` | `FuenteValidador` | Maven Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/FuentesIT.java` | Integración | HTTP (MockMvc) con permisos, aislamiento, auditoría y concurrencia | 7 `@Test` | `IntegracionBase` (guarda de `Incidesec_test`), JDBC para auditoría | Maven Failsafe (`-Pintegracion`) | `fuentes_integracion`, `eventos_auditoria` (lectura) | Comprobación end-to-end del backend |
| `integraciones/servicio/IngestaService.java` (C2) | `IngestaService`, `ContextoFuente` (record) | Procesa un lote de una fuente ya autenticada: relee la fuente, idempotencia, normalización, inserción y auditoría | `ingerir`, constructor con `Clock` (pruebas) | `FuenteRepositorio.compartir`, `IngestaRepositorio`, `NormalizadorSenal`, `AuditoriaService`, `ApiException` | Ningún controlador (C2 bloqueado); `IngestaIT` | `fuentes_integracion` (R, `FOR SHARE`), `ejecuciones_ingesta` (R/W), `senales` (W vía repositorio), `eventos_auditoria` (W) | Núcleo de la ingesta; frontera de confianza |
| `integraciones/servicio/NormalizadorSenal.java` (C2) | `NormalizadorSenal`, `Normalizada`, `Rechazo` | Valida y normaliza un evento sin BD; redacta metadatos; calcula la huella informativa | `normalizar`, `redactar`, `hash` | `ClavesSecretas`, Jackson | `IngestaService` | — | Reglas del evento con códigos de rechazo fijos |
| `integraciones/servicio/ClavesSecretas.java` (C2) | `ClavesSecretas` | Decide si un nombre parece secreto, comparando por palabras (camelCase, snake_case, tildes) | `parece` | — | `NormalizadorSenal`, `FuenteValidador` | — | Una sola regla para C1 y C2 (ver §14.11) |
| `integraciones/repositorio/IngestaRepositorio.java` (C2) | `IngestaRepositorio` (`record Ejecucion`) | JDBC de ejecuciones y señales; deduplicación e idempotencia por índices únicos | `iniciar`, `porIdempotencia`, `finalizar`, `insertarSiNueva` | `JdbcTemplate` | `IngestaService` | `ejecuciones_ingesta` (R/W), `senales` (W) | Inserción atómica (`ON CONFLICT DO NOTHING`) |
| `integraciones/web/dto/IngestaDtos.java` (C2) | `EventoEntrada`, `LoteRequest`, `ResultadoEvento`, `IngestaResponse`, `MAX_EVENTOS` = 100 | Contrato del lote y de la respuesta; sin organización ni fuente en el cuerpo | — | Bean Validation (solo `@NotEmpty` y `@Size` del lote) | `IngestaService` | — | Separar contrato y entidad |
| `src/test/.../integraciones/NormalizadorSenalTest.java` (C2) | Unitaria | Normalización, códigos de rechazo, límites y redacción | 5 `@Test` | `NormalizadorSenal` | Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/ClavesSecretasTest.java` (C2) | Unitaria | Regla por palabras | 2 `@Test` | `ClavesSecretas` | Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/FuenteServiceTest.java` (C2) | Unitaria | Activación, actualización, duplicados y validación sin llegar al repositorio (repositorio simulado) | 5 `@Test` | `FuenteService` | Surefire | — | Cubre el hueco de C1 (§14.5), solo parcialmente |
| `src/test/.../integraciones/IngestaIT.java` (C2) | Integración (servicio, `Incidesec_test`) | Registro, duplicados, ingesta parcial, redacción, idempotencia, fuente inactiva o ajena, NUL, lote vacío o excesivo, desactivación concurrente y lotes concurrentes | 12 `@Test` | `IntegracionBase` (guarda), `IngestaService` | Failsafe (`-Pintegracion`) | `senales`, `ejecuciones_ingesta`, `eventos_auditoria` (lectura) | Prueba del núcleo sin HTTP |
| `src/test/.../PropuestaCredencialesFuenteIT.java` (C2) | Integración (base temporal) | DDL de la propuesta V4 y su rollback | 3 `@Test` | Flyway, `backend/sql/propuestas/` | Failsafe | temporal (`incidesec_fw_it_*`) | Ver `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` |
| `backend/sql/propuestas/V4__credenciales_fuente.sql` y `_ROLLBACK.sql` (C2) | SQL propuesto | Tabla `credenciales_fuente` | — | — | Solo con aprobación | — | **APLICADO en `Incidesec_test` el 2026-11-10** (D-DB-41; D-C2-01 IMPLEMENTADA) |
| `seguridad/Permisos.java` (**modificado**) | `Permisos` | Catálogo de permisos | `FUENTES_LEER`, `FUENTES_GESTIONAR` en `CATALOGO` (20 → 22) | — | `BootstrapService`, pruebas | — | Permisos nuevos del módulo |
| `src/test/.../seguridad/PermisosCatalogoTest.java` (**modificado**) | Unitaria | Cifra del catálogo | `elCatalogoTiene22PermisosYIncluyeLosDeSeguridad` | `Permisos` | Surefire | — | Cifra actualizada |
| `src/test/.../seguridad/SeguridadPoliticaIT.java` (**modificado**) | Integración | Cifras de permisos del ADMIN de prueba | catálogo 22; ADMIN sin seguridad 18 → 20; `/api/admin/permisos` 22 | `Permisos` | Failsafe | — | Cifras actualizadas |
| `backend/postman/IncideSec.postman_collection.json` (**modificado**) | Colección | Carpeta `8h. Integraciones - fuentes` (17 peticiones) | — | Variables de colección | Postman (manual) | — | Verificación HTTP manual |
| `integraciones/web/dto/CorreoDtos.java` (C3, nuevo) | `EventoCorreo`, `SimboloRspamd`, `AdjuntoCorreo`, `LoteCorreoRequest` | Contrato del evento de correo y del lote; sin cuerpo del mensaje | — | Bean Validation (`@NotEmpty`, `@Size` del lote e `idempotenciaClave`) | `CorreoIngestaService` | — | Separar contrato y entidad |
| `integraciones/servicio/CorreoNormalizador.java` (C3, nuevo) | `CorreoNormalizador`, `Normalizado`, `Adjunto` | Valida y normaliza un evento sin BD: honestidad, identidad, huella, redacción de direcciones y adjuntos | `normalizar`; privados `coherente`, `direccion`, `adjuntos`, `descripcion`, `payload` | `NormalizadorSenal` (`Rechazo`, `hash`, límites de fecha), Jackson | `CorreoIngestaService` | — | Reglas de correo con códigos de rechazo fijos |
| `integraciones/servicio/CorreoIngestaService.java` (C3, nuevo) | `CorreoIngestaService` | Adaptador: lote de correo sobre el núcleo común; correlación ENTREGA/FILTRADO; escribe señal, extensión y adjuntos | `ingerir`; privado `verificarCorrelacion` | `IngestaService.procesarLote`, `IngestaRepositorio`, `CorreoRepositorio`, `CorreoNormalizador` | Ningún controlador (sin endpoint); `CorreoIngestaIT` | `senales` (W vía repositorio), `senales_correo` y `adjuntos_correo` (W), `senales` y `senales_correo` (R en la correlación) | Contrato propio de correo sobre el núcleo común |
| `integraciones/repositorio/CorreoRepositorio.java` (C3, nuevo) | `CorreoRepositorio` | JDBC de la extensión de correo y de los adjuntos | `insertarExtension`, `accionesFiltrado` (`starts_with`), `insertarAdjunto` | `JdbcTemplate` | `CorreoIngestaService` | `senales_correo` (W), `adjuntos_correo` (W), `senales` (R) | Acceso aislado por organización |
| `integraciones/repositorio/IngestaRepositorio.java` (C3, modificado) | `IngestaRepositorio` | `insertarSiNueva` devuelve `Optional<UUID>`; nuevo `hashExistente` | `insertarSiNueva`, `hashExistente` | `JdbcTemplate` | `IngestaService`, `CorreoIngestaService` | `senales` (R/W) | Detectar el conflicto de identidad sin sobrescribir |
| `integraciones/servicio/IngestaService.java` (C3, modificado) | `IngestaService`, `procesarLote` | `ingerir` (genérico) solo acepta fuentes `API`; `procesarLote` es el núcleo común (autorización, idempotencia, eventos y auditoría) | `ingerir`, `procesarLote`, interfaz `Procesador` | `FuenteRepositorio.compartir`, `IngestaRepositorio`, `NormalizadorSenal`, `AuditoriaService` | `ingerir` (API); `CorreoIngestaService` | `fuentes_integracion` (R), `ejecuciones_ingesta` (R/W), `senales` (W), `eventos_auditoria` (W) | Un único flujo para API y correo |
| `integraciones/servicio/FuenteValidador.java` (C3, modificado) | `FuenteValidador.configuracion` | Lista blanca de claves por tipo (`CONFIG_COMUN`, `CONFIG_POR_TIPO`); valores escalares; sin credenciales en los valores | `configuracion` | `ClavesSecretas`, `ApiException` | `FuenteService` | — | Esquema cerrado (D-C3-01) |
| `integraciones/servicio/FuenteService.java` (C3, modificado) | `FuenteService` | Pasa la configuración a la validación de la lista blanca | `configuracion` (privado) | `FuenteValidador` | Métodos de alta y edición de la fuente (POR VERIFICAR cuáles) | — | Ajuste de la configuración |
| `integraciones/servicio/ClavesSecretas.java` (C3, modificado) | `ClavesSecretas` | Regla conservadora para nombres con apariencia de secreto | `parece` | — | `NormalizadorSenal`, `FuenteValidador` | — | Cierra la discrepancia de D-C2-04 (D-C3-02) |
| `integraciones/servicio/NormalizadorSenal.java` (C3, modificado) | `NormalizadorSenal` | Redacción de metadatos: tamaño bruto acotado antes de redactar; NUL en metadatos → `METADATOS_INVALIDOS` | `normalizar`, `redactar`, `hash` | `ClavesSecretas` | `IngestaService`, `CorreoNormalizador` | — | Metadatos sin secretos y sin lote tumbado |
| `src/test/.../integraciones/CorreoNormalizadorTest.java` (C3, nuevo) | Unitaria | Contrato, honestidad, identidad, adjuntos, redacción, huella y payload | 12 `@Test` | `CorreoNormalizador` | Surefire | — | Pruebas sin base de datos |
| `src/test/.../integraciones/CorreoIngestaIT.java` (C3, nuevo) | Integración (servicio, `Incidesec_test`) | Registro con extensión, identidad y conflicto, correlación ENTREGA/FILTRADO, fuente ajena o de otro tipo, adjuntos e idempotencia | 10 `@Test` | `IntegracionBase` (guarda), `CorreoIngestaService` | Failsafe (`-Pintegracion`) | `senales`, `senales_correo`, `adjuntos_correo`, `ejecuciones_ingesta` (lectura) | Prueba del adaptador sin HTTP |
| `src/test/.../integraciones/FuenteValidadorTest.java`, `ClavesSecretasTest.java`, `NormalizadorSenalTest.java`, `IngestaIT.java` (C3, modificados) | Unitarias e integración | Lista blanca, regla conservadora, redacción y límites actualizados | 9, 2, 5 y 13 `@Test` (recuento estático de 2026-11-10) | — | Surefire / Failsafe | — | Cifras de la tabla §11 |

Sin cambios de esquema ni de dependencias en C1 ni en C2. En C3 tampoco hay cambios de esquema (usa `senales`, `senales_correo` y `adjuntos_correo` de V1) ni de dependencias (`pom.xml` no aparece en el diff). El SQL de la propuesta V4 está en `backend/sql/propuestas/`, sin aplicar.

## 6. Modelo de datos
- **Tabla usada:** `fuentes_integracion`. Definición en `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` (líneas 412–434) y en el SQL oficial `docs/IncideSec_Esquema_Completo_34_Tablas.sql` (líneas 418–440). Columnas que usa C1: `id`, `organizacion_id`, `tipo`, `clave`, `nombre`, `modo`, `endpoint_publico`, `configuracion_no_secreta` (JSONB), `referencia_secreto`, `activa`, `intervalo_segundos`, `creada_at`, `updated_at`, `deleted_at` (solo se filtra; C1 no lo escribe).
- **Restricciones en la base de datos:** `tipo` ∈ {CORREO, WAZUH, API}; `modo` ∈ {PUSH, PULL}; `clave` y `nombre` no vacíos; `intervalo_segundos` ≥ 30 o nulo; `configuracion_no_secreta` es un objeto JSON; `endpoint_publico` no vacío si existe; índice único parcial `ux_fuentes_clave_vigente` sobre `(organizacion_id, tipo, lower(clave))` con `deleted_at IS NULL`; FK compuesta `uq_fuentes_integracion_tenant_id (organizacion_id, id)`; trigger `trg_fuentes_updated` para `updated_at`.
- **Reglas solo en la aplicación (sin CHECK en el esquema):** intervalo máximo de 86400 s; modo válido para el tipo (CORREO solo PUSH, WAZUH solo PULL); `activa` exige `referencia_secreto` y, si PULL, endpoint e intervalo; intervalo nulo en PUSH; límite de 8192 bytes y profundidad 5 de la configuración; endpoint sin userinfo, consulta ni fragmento.
- **Eliminación lógica:** la columna `deleted_at` existe y se filtra, pero C1 no ofrece borrado.
- **Tablas que referencian `fuentes_integracion`:** cuatro claves foráneas de V1 (líneas 458, 502, 567 y 601) la usan; C1 no escribe en ellas.
- **Cambios propuestos al esquema:** **ninguno en C1.** Los CHECK que faltan (modo por tipo, activa exige referencia) requerirían una migración con aprobación; no se propone en C1. La propuesta de C2 es solo la tabla `credenciales_fuente` (D-C2-01, `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`), no aplicada.
- **C2 usa tablas existentes de V1, sin DDL:**
  - `senales` (V1, líneas 201–228): `organizacion_id`, `fuente_tipo` (CHECK `CORREO`, `WAZUH`, `MANUAL`, `API`), `fuente_clave` (VARCHAR(100)), `identificador_externo` (VARCHAR(255)), `titulo` (VARCHAR(250), no vacío), `descripcion`, `fecha_evento`, `severidad_tecnica` (0 a 100), `estado` (por defecto `PENDIENTE`), `hash_origen` (CHAR(64) hexadecimal), `payload_original` (JSONB objeto). Índice único `ux_senales_externas` sobre `(organizacion_id, fuente_tipo, fuente_clave, identificador_externo)` con `WHERE identificador_externo IS NOT NULL`: es la clave de deduplicación.
  - `ejecuciones_ingesta` (V1, líneas 437–468): `estado` (`INICIADA`, `COMPLETADA`, `PARCIAL`, `FALLIDA`), contadores `recibidos`, `registrados`, `duplicados`, `fallidos`, `idempotencia_clave` (VARCHAR(180)), `correlacion_id`, `iniciada_at`, `finalizada_at`. Índice único `ux_ingestas_idempotencia` sobre `(organizacion_id, fuente_id, idempotencia_clave)` con `WHERE idempotencia_clave IS NOT NULL`. FK compuesta a `fuentes_integracion`.
  - Invariantes del esquema que C2 cumple: longitudes de `titulo`, `identificador` y `fuente_clave`; severidad 0 a 100; `payload_original` objeto JSON.
  - Límites conocidos: `senales` no tiene clave foránea a `fuentes_integracion` (`fuente_tipo` y `fuente_clave` solo se copian) y el índice no filtra `deleted_at` (§14.10.e).
  - **C3 usa tablas existentes de V1, sin DDL:** `senales_correo` (V1, línea 471): PK `(organizacion_id, senal_id)`, FK compuesta a `senales` y a `fuentes_integracion` (`fuente_id`), CHECK de dominio de `accion_smtp` (ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR, DESCARTAR, DESCONOCIDA) y de `estado_relay`, código SMTP entre 200 y 599, código 5xx con RECHAZAR y 4xx con DIFERIR, dominio de SPF, DKIM y DMARC, y `simbolos_rspamd` como array JSON. `adjuntos_correo` (V1, línea 522): `sha256` CHAR(64) hexadecimal, `ruta_privada` NULL en C3 (no se conserva contenido), `analisis` objeto JSON con valor por defecto `{}`. **No hay CHECK de coherencia entre `estado_relay` y `accion_smtp`** (`RELAY_INCONSISTENTE`) ni de `ENTREGA` con cola: esas reglas solo están en Java (M5, §14.13).

## 7. API
Base: `/api/integraciones/fuentes`. La organización sale siempre de la sesión; ningún endpoint recibe `organizacionId`. Sin token: 401. Sin permiso: 403.

**C2 y C3 no añaden endpoints.** La ingesta (`IngestaService.ingerir`) y la de correo (`CorreoIngestaService.ingerir`) no tienen ruta HTTP. El endpoint de ingesta y la autenticación del colector (credencial de máquina) están BLOQUEADOS hasta aprobar la migración de D-C2-01. Hasta entonces, ninguna petición externa puede enviar señales.

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/integraciones/fuentes?tipo=&activa=` | `FUENTES_LEER` | `listar` → `FuenteService.listar` (valida `tipo`) → `FuenteRepositorio.listar` | `fuentes_integracion` (R) | 200; 400 `FUENTE_INVALIDA` (tipo no permitido) |
| `GET /api/integraciones/fuentes/{id}` | `FUENTES_LEER` | `obtener` → `FuenteService.obtener` → `porId` | R | 200; 404 `NO_ENCONTRADO` (inexistente u otra organización) |
| `POST /api/integraciones/fuentes` | `FUENTES_GESTIONAR` | `crear` → `FuenteService.crear` → `FuenteValidador` → `insertar` + auditoría | W `fuentes_integracion`, W `eventos_auditoria` | 201; 400 `FUENTE_INVALIDA`; 409 `FUENTE_DUPLICADA`; 400 por validación de DTO (código de `GlobalExceptionHandler`, POR VERIFICAR para este endpoint) |
| `PUT /api/integraciones/fuentes/{id}` | `FUENTES_GESTIONAR` | `actualizar` → `FuenteService.actualizar` → `bloquear` (`FOR UPDATE`) → `actualizar` + auditoría | R/W `fuentes_integracion`, W `eventos_auditoria` | 200; 400 `FUENTE_INVALIDA`; 404 `NO_ENCONTRADO`; 409 `FUENTE_ACTIVA` |
| `POST /api/integraciones/fuentes/{id}/activar` | `FUENTES_GESTIONAR` | `activar` → `FuenteService.activar` → `bloquear` → `fijarActiva(true)` + auditoría | R/W `fuentes_integracion`, W `eventos_auditoria` | 200; 404; 409 `FUENTE_INCOMPLETA` con `motivos[]` |
| `POST /api/integraciones/fuentes/{id}/desactivar` | `FUENTES_GESTIONAR` | `desactivar` → `FuenteService.desactivar` → `bloquear` → `fijarActiva(false)` + auditoría | R/W, W `eventos_auditoria` | 200; 404 |

Forma de la respuesta (`FuenteResponse`): `id`, `tipo`, `clave`, `nombre`, `modo`, `endpointPublico`, `configuracion`, `tieneReferenciaSecreto` (booleano), `activa`, `intervaloSegundos`, `creadaAt`, `updatedAt`. **No incluye `referenciaSecreto`.** Los errores usan `ApiError` (`codigo`, `mensaje`, `timestamp`, `correlacion` y `motivos` solo en `FUENTE_INCOMPLETA`).

## 8. Flujos extremo a extremo

### 8.1 Alta de una fuente
1. `FuenteController.crear` recibe `CrearFuenteRequest` (Bean Validation) y exige `PERM_FUENTES_GESTIONAR`.
2. `FuenteService.crear` valida con `FuenteValidador`: `tipo`, `clave`, `modo` (según tipo), configuración, `nombre`, `endpoint`, `referenciaSecreto` e `intervalo` (según modo). Cualquier fallo lanza `FUENTE_INVALIDA` antes de tocar la base.
3. `FuenteRepositorio.insertar` inserta con `activa = FALSE`. Una violación del índice único (`DuplicateKeyException`) se traduce a `FUENTE_DUPLICADA` (409).
4. `AuditoriaService.registrarAtomico` registra `FUENTE_CREADA` con motivo `TIPO:<tipo>,CLAVE:<clave>` (sin secretos).
5. Se relee la fila con `porId` y se devuelve `FuenteResponse` (201).

```plantuml
@startuml
actor Cliente
participant FuenteController
participant FuenteService
participant FuenteValidador
participant FuenteRepositorio
participant AuditoriaService
Cliente -> FuenteController: POST /api/integraciones/fuentes
FuenteController -> FuenteService: crear(actor, req)
FuenteService -> FuenteValidador: tipo, clave, modo, configuracion...
FuenteService -> FuenteRepositorio: insertar(...)
FuenteService -> AuditoriaService: registrarAtomico(FUENTE_CREADA)
FuenteService -> FuenteRepositorio: porId(org, id)
FuenteController --> Cliente: 201 FuenteResponse
@enduml
```

### 8.2 Actualización (solo fuentes inactivas)
1. `FuenteService.actualizar` bloquea la fila (`bloquear`, `FOR UPDATE`) dentro de la organización.
2. Si `activa` es verdadero: `FUENTE_ACTIVA` (409). No se modifica nada.
3. Valida modo, nombre, endpoint, configuración, referencia e intervalo; actualiza y audita `FUENTE_ACTUALIZADA`. El `tipo` y la `clave` no cambian.

### 8.3 Activación
1. `FuenteService.activar` bloquea la fila.
2. Si ya está activa, responde 200 sin cambios ni auditoría nueva.
3. Si no, `FuenteValidador.faltantesParaActivar` devuelve `referenciaSecreto` (siempre que falte) y, si PULL, `endpointPublico` e `intervaloSegundos`. Si la lista no está vacía: 409 `FUENTE_INCOMPLETA` con `motivos`.
4. Si está completa: `fijarActiva(true)` y auditoría `FUENTE_ACTIVADA`.

```plantuml
@startuml
actor Cliente
participant FuenteService
participant FuenteRepositorio
participant FuenteValidador
participant AuditoriaService
Cliente -> FuenteService: POST .../{id}/activar
FuenteService -> FuenteRepositorio: bloquear(org, id)
alt ya activa
  FuenteService --> Cliente: 200 sin cambios
else inactiva
  FuenteService -> FuenteValidador: faltantesParaActivar(...)
  alt faltan datos
    FuenteService --> Cliente: 409 FUENTE_INCOMPLETA + motivos
  else completa
    FuenteService -> FuenteRepositorio: fijarActiva(true)
    FuenteService -> AuditoriaService: FUENTE_ACTIVADA
    FuenteService --> Cliente: 200 activa=true
  end
end
@enduml
```

### 8.4 Desactivación
`FuenteService.desactivar` bloquea la fila; si estaba activa, `fijarActiva(false)` y auditoría `FUENTE_DESACTIVADA`. Desde esta situación la fuente puede editarse.

### 8.5 Ingesta de un lote (C2; solo servicio, sin HTTP)
1. `IngestaService.ingerir(ContextoFuente, LoteRequest)`, transaccional: **una transacción por lote**. Solo acepta fuentes de tipo `API` (desde C3); el correo usa su propio contrato (§8.6).
2. Relee la fuente con `FuenteRepositorio.compartir` (`FOR SHARE`), filtrando organización, `id` y `deleted_at IS NULL`. Si no existe, es ajena o está inactiva, lanza 403 `FUENTE_NO_AUTORIZADA` con el mismo mensaje en los tres casos. El `FOR SHARE` hace que una desactivación concurrente (`FOR UPDATE`) espere al commit de la ingesta en curso (auditoría: carrera ingesta/desactivar, corregida).
3. Valida el lote: entre 1 y 100 eventos (400 `LOTE_INVALIDO`). `idempotenciaClave` es opcional y admite de 1 a 180 caracteres de `[A-Za-z0-9_.:-]`.
4. Idempotencia: `IngestaRepositorio.iniciar` inserta la ejecución con `ON CONFLICT ... DO NOTHING`. Si la clave ya se usó con esa fuente, devuelve el resultado guardado con `repetida = true` y no reprocesa nada.
5. Por cada evento: `NormalizadorSenal.normalizar` (puede lanzar un `Rechazo` con código fijo) y después `insertarSiNueva` (`ON CONFLICT DO NOTHING` sobre `ux_senales_externas`). Resultado por evento: `REGISTRADA`, `DUPLICADA` o `RECHAZADA` (con su código).
6. Estado final: `COMPLETADA` (sin rechazos), `PARCIAL` (aceptados y rechazados) o `FALLIDA` (ninguno aceptado). `finalizar` actualiza la ejecución.
7. Auditoría `INGESTA_REGISTRADA` (entidad `ejecucion_ingesta`, actor NULL, motivo con estado y contadores), en la misma transacción.
8. Un error inesperado revierte todo el lote, incluida la ejecución. El emisor puede reintentar sin duplicar señales.

Códigos de rechazo por evento (fijos; nunca se devuelve el dato recibido): `EVENTO_VACIO`, `SIN_IDENTIFICADOR`, `IDENTIFICADOR_INVALIDO` (más de 255 caracteres o de control), `TITULO_INVALIDO` (vacío o más de 250), `DESCRIPCION_INVALIDA` (más de 8000 caracteres o caracteres de control, salvo saltos de línea, retornos de carro y tabulador; los caracteres C1 de 0x80 a 0x9F no se comprueban), `FECHA_INVALIDA` (antes de 2000-01-01 o más de 24 h en el futuro), `SEVERIDAD_INVALIDA` (fuera de 0 a 100), `METADATOS_INVALIDOS` (no es objeto o contiene NUL), `METADATOS_DEMASIADO_GRANDES` (más de 16384 bytes UTF-8 tras redactar) y `METADATOS_DEMASIADO_ANIDADOS` (profundidad mayor que 5).

### 8.6 Ingesta de correo (C3; solo servicio, sin HTTP)
1. `CorreoIngestaService.ingerir(ContextoFuente, LoteCorreoRequest)`, transaccional. Si el lote es nulo: 400 `LOTE_INVALIDO`. Delega en `IngestaService.procesarLote(ctx, "CORREO", ...)`.
2. `procesarLote` autoriza la fuente con `FuenteRepositorio.compartir` (`FOR SHARE`): debe existir en la organización, estar activa y ser de tipo `CORREO`. Si no, 403 `FUENTE_NO_AUTORIZADA` (mismo mensaje en todos los casos). Después valida 1 a 100 eventos e idempotencia, como en §8.5.
3. Por cada evento, `CorreoNormalizador.normalizar`: fase, identificadores, fecha (límites de `NormalizadorSenal`), resultados, puntuación, símbolos, acciones y reglas de honestidad (D-C3-03), adjuntos (solo metadatos), motivo y referencia (direcciones sustituidas por `[direccion]`), identidad, título y huella.
4. `verificarCorrelacion` (solo `ENTREGA`): `CorreoRepositorio.accionesFiltrado` busca los `FILTRADO` de la misma fuente, cola y destinatario. Sin `FILTRADO`: `SIN_FILTRADO_PREVIO`. Con `RECHAZAR` o `DESCARTAR`: `CONTRADICE_FILTRADO`.
5. `IngestaRepositorio.insertarSiNueva` (`ON CONFLICT DO NOTHING` sobre `ux_senales_externas`). Si no inserta: `hashExistente`; si la huella guardada difiere, `CONFLICTO_IDENTIDAD` (la señal original no se toca); si coincide, `DUPLICADA`.
6. Si inserta: `CorreoRepositorio.insertarExtension` (`senales_correo`) e `insertarAdjunto` por cada adjunto, en la misma transacción.
7. Resultado por evento: `REGISTRADA`, `DUPLICADA` o `RECHAZADA` con su código. Estado final, `finalizar` e `INGESTA_REGISTRADA` como en §8.5.
8. Un error inesperado revierte todo el lote.

```plantuml
@startuml
participant "Colector (futuro, sin HTTP)" as Gw
participant CorreoIngestaService
participant IngestaService
participant FuenteRepositorio
participant CorreoNormalizador
participant CorreoRepositorio
participant IngestaRepositorio
Gw -> CorreoIngestaService: ingerir(ctx, lote)
CorreoIngestaService -> IngestaService: procesarLote(ctx, "CORREO", ...)
IngestaService -> FuenteRepositorio: compartir (FOR SHARE)
loop cada evento
  IngestaService -> CorreoNormalizador: normalizar(evento)
  IngestaService -> CorreoIngestaService: procesador(evento)
  CorreoIngestaService -> CorreoRepositorio: accionesFiltrado (solo ENTREGA)
  CorreoIngestaService -> IngestaRepositorio: insertarSiNueva
  alt insertada
    CorreoIngestaService -> CorreoRepositorio: insertarExtension, insertarAdjunto
  else ya existe
    CorreoIngestaService -> IngestaRepositorio: hashExistente
  end
end
IngestaService --> Gw: IngestaResponse
@enduml
```

## 9. Seguridad
- **Autenticación y autorización:** `@PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")` en las consultas y `PERM_FUENTES_GESTIONAR` en alta, edición, activación y desactivación. Sin token: 401; sin permiso: 403.
- **Aislamiento:** la organización sale de `UsuarioAutenticado.organizacionId()`. Todas las consultas filtran por `organizacion_id`; una fuente de otra organización responde 404 (`NO_ENCONTRADO`). Cubierto por `FuentesIT`.
- **Validación de entrada:** Bean Validation en los DTO (tamaños máximos) y `FuenteValidador` (formatos, listas blancas de tipo y modo, rango de intervalo, endpoint http/https sin credenciales, consulta ni fragmento, referencia con caracteres `[A-Za-z0-9_./:-]`, configuración por lista blanca de claves por tipo, con valores escalares y sin credenciales en los valores; desde C3, D-C3-01). Los `DTO` están separados de la entidad (no hay entidad JPA: el acceso es JDBC).
- **Secretos:** el valor del secreto nunca se guarda ni se devuelve. `referenciaSecreto` solo admite un identificador. La respuesta muestra `tieneReferenciaSecreto`. La auditoría registra `TIPO` y `CLAVE`, sin configuración ni endpoint.
- **Errores sin fugas:** `ApiException` con mensajes fijos en español; no se devuelven trazas.
- **Auditoría:** `FUENTE_CREADA`, `FUENTE_ACTUALIZADA`, `FUENTE_ACTIVADA` y `FUENTE_DESACTIVADA` en `eventos_auditoria` (`entidad = fuente_integracion`), en la misma transacción que el cambio.
- **Ingesta (C2, núcleo):** la organización y la fuente salen solo de `ContextoFuente`, nunca del payload. Ese contexto lo producirá la futura capa de credenciales (D-C2-01; hoy no existe). Fuente ajena, inexistente o inactiva: mismo 403. Metadatos: los valores bajo nombres con apariencia de secreto se guardan como `[REDACTADO]` (se inspeccionan los nombres, no los valores). `payload_original` guarda los metadatos ya redactados. `hash_origen` (SHA-256) es informativo y **no** es la clave de deduplicación. Los rechazos devuelven códigos fijos; el dato recibido nunca se devuelve ni se registra.
- **Correo (C3):** el remitente, el destinatario y el asunto se guardan solo en `senales_correo` (esquema existente); el título y el payload técnico no los llevan. Las direcciones de correo dentro de `motivoTecnico` y `referenciaLog` se sustituyen por `[direccion]`. Los adjuntos son solo metadatos (nombre, MIME, tamaño y SHA-256): `ruta_privada` queda NULL y no se conserva el cuerpo ni el contenido de los adjuntos. Sin autenticación del colector: la organización y la fuente salen de `ContextoFuente`, que hoy solo producen las pruebas (bloqueado por D-C2-01).
- **Límites conocidos:** la auditoría no guarda valores antes y después; no hay límite de tamaño de cuerpo específico para `/api/integraciones/**`; el `endpointPublico` se acepta sin comprobar redirecciones ni direcciones internas (SSRF, ver §14). Un secreto escrito como valor de texto dentro de la configuración (no como clave) no se detecta (limitación de diseño).

## 10. Configuración
- **Propiedades nuevas:** ninguna. No hay variables de entorno nuevas. C2 y C3 tampoco añaden propiedades ni variables; no hay bootstrap nuevo. Flyway sigue apagado y `ddl-auto=validate` no revisa esta tabla (es JDBC).
- **Permisos:** `FUENTES_LEER` y `FUENTES_GESTIONAR` se conceden a los roles ADMIN **solo al ejecutar el bootstrap**. Los ADMIN ya creados en `Incidesec_test` no los tienen hasta que se autorice un re-bootstrap (`iniciar-laboratorio.ps1 -Bootstrap`) o un SQL aprobado. Sin ello, las peticiones dan 403.
- **Si falta algo:** la tabla `fuentes_integracion` debe existir en la base (esquema V1). Que el arranque falle o no sin ella no está comprobado (POR VERIFICAR, porque `ddl-auto=validate` no revisa las consultas JDBC). No hay valores por defecto que cambiar.

## 11. Pruebas
| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `FuenteValidadorTest` | Unitaria | Tipo y modo, intervalo, clave y nombre, endpoint, referencia, lista blanca de configuración (C3), requisitos para activar | 9 | Dentro de `mvn test` (2026-11-09: 7). Recuento estático de 2026-11-10: 9; la cifra de C3 no se comunicó por separado | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md`; `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md` |
| `FuentesIT` | Integración (MockMvc, `SpringBootTest`, `Incidesec_test`) | 401/403; alta inactiva sin secreto y auditada; configuración inválida; duplicado 409 y otra organización puede usar la clave; activar exige configuración y desactivar permite editar; filtros y aislamiento; creación concurrente con la misma clave | 7 | 7/7 en `mvn verify -Pintegracion` (2026-11-09) | Ídem |
| `NormalizadorSenalTest` (C2) | Unitaria | Normalización, códigos de rechazo, límites y redacción | 5 | Dentro de `mvn verify -Pintegracion` (2026-11-09; cifra por clase no comunicada) | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md` |
| `ClavesSecretasTest` (C2) | Unitaria | Regla por palabras para nombres con apariencia de secreto | 2 | Ídem | Ídem |
| `FuenteServiceTest` (C2) | Unitaria | Activación, actualización, duplicados y validación con repositorio simulado | 5 | Ídem | Ídem |
| `IngestaIT` (C2) | Integración (servicio, `Incidesec_test`) | Registro, duplicados, ingesta parcial, redacción, idempotencia, fuente inactiva o ajena, NUL en metadatos, lote vacío o excesivo, desactivación concurrente, lotes concurrentes con el mismo evento y con la misma clave | 13 | Dentro de los 274 de `mvn verify -Pintegracion` (comunicado 2026-11-10), 0 fallos | Ídem. Recuento estático de 2026-11-10: 13 `@Test` (la guía de C2 decía 12) |
| `CorreoNormalizadorTest` (C3) | Unitaria | Contrato del evento de correo, honestidad, identidad, adjuntos, redacción y huella | 12 | Dentro de `mvn verify -Pintegracion` (comunicado 2026-11-10; cifra por clase no comunicada) | `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md` |
| `CorreoIngestaIT` (C3) | Integración (servicio, `Incidesec_test`) | Registro con extensión, identidad y conflicto, correlación ENTREGA/FILTRADO, fuente ajena o de otro tipo, adjuntos e idempotencia | 10 | Dentro de los 274 (comunicado 2026-11-10), 0 fallos | Ídem |
| `PropuestaCredencialesFuenteIT` (C2) | Integración (base temporal) | DDL de la propuesta V4 y su rollback | 3 | Ídem | Ídem; `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` |
| `EmpaquetadoIT` | Integración | JAR ejecutable | 3 | 3/3 (2026-11-09) | Ídem |
| `FlywayMigracionesIT` | Integración | Migraciones en base temporal (regresión) | 5 | 5/5 (2026-11-09) | Ídem |
| Suite de integración | Integración | Todo el backend contra `Incidesec_test` | 248 | 248 pruebas, 0 fallos (2026-11-09) | Ídem |
| Suite de integración tras C3 | Integración | Todo el backend contra `Incidesec_test`, `mvn -B -ntp verify -Pintegracion` | 274 | BUILD SUCCESS, 274 pruebas, 0 fallos (comunicado el 2026-11-10; fecha exacta de la ejecución POR VERIFICAR) | `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md` |
| Arranque del JAR | Operación | `probar-arranque.ps1 -Puerto 18080` | — | ARRANQUE VERIFICADO: proceso vivo, HTTP 401 en los endpoints sondeados. `/api/integraciones/fuentes` no se sondeó | Ídem |

**Comandos para reproducir** (desde `backend\`, PowerShell; requieren las variables `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER` e `INCIDESEC_TEST_DB_PASSWORD` en la sesión):
```powershell
mvn -B -ntp test
mvn -B -ntp verify -Pintegracion
.\scripts\probar-arranque.ps1 -Puerto 18080
```
Base usada: `Incidesec_test`. Nunca `incidesec_dev`.

**Qué NO se probó:** Postman (colección preparada, **no ejecutada**); navegador y E2E (no hay interfaz de C1); SSRF y redirecciones (no hay peticiones salientes); paginación (no existe); `FuenteService` solo con 5 pruebas unitarias (`FuenteServiceTest`, desde C2); en C2: ningún endpoint HTTP de ingesta, ni autenticación del colector, ni prueba de la ingesta a través de HTTP, ni concurrencia entre procesos (solo hilos en `IngestaIT`); concurrencia de actualización y activación (solo se prueba la creación concurrente); la auditoría antes y después; el arranque de `dev`; la consulta de `/api/integraciones/fuentes` con el JAR en marcha. En C3: ningún gateway Postfix/Rspamd real ni infraestructura de correo (NO VALIDADO), ningún endpoint de correo ni HTTP de ingesta. Los datos de prueba son sintéticos (prefijo `SINT`, dominio `lab.invalid`).

## 12. Postman
- Carpeta `8h. Integraciones - fuentes (C1; ...)` en `backend/postman/IncideSec.postman_collection.json`, colocada **antes de `9. Logout`**. Contiene **17 peticiones**: crear WAZUH PULL y CORREO PUSH; CORREO con PULL (400); configuración con clave de apariencia secreta (400); sin token (401); sin `FUENTES_GESTIONAR` (403); listar (200); listar con filtros; consultar por id (200); consultar de otra organización (404); actualizar inactiva (200); clave duplicada (409); crear WAZUH sin referencia (201); activar incompleta (409 con `motivos`); activar completa (200); actualizar activa (409); desactivar (200).
- Variables nuevas, vacías: `fuenteId`, `fuenteClave`, `fuenteIncompletaId` (se rellenan durante la ejecución).
- **Precondición:** el ADMIN debe tener `FUENTES_LEER` y `FUENTES_GESTIONAR` (bootstrap o SQL aprobado), `accessTokenB` (carpeta 5) y `accessTokenSinPermisos` (carpeta 6).
- **Estado:** **preparada, NO ejecutada** en Postman ni en Newman. Validación del JSON: **POR VERIFICAR** (no se ejecutó un parser en esta sesión; el balance de llaves se revisó a mano).
- Recuento: 183 peticiones en 19 carpetas (166 en 18 antes de C1). **C2 y C3 no añaden ni modifican peticiones** (no hay endpoints nuevos).
- Las pruebas no borran datos (la API no tiene `DELETE`): las fuentes creadas quedan en la organización de laboratorio con sufijos de marca de tiempo.
- Una colección ya importada en Postman no contiene `8h`: debe reimportarse (reemplazar la anterior).

## 13. Operación y laboratorio
- Arranque del laboratorio: `.\scripts\iniciar.cmd lab` (sin `-Bootstrap`); la colección exige el modo laboratorio (perfil `test`, Bearer habilitado).
- Permisos nuevos: solo con autorización explícita, re-bootstrap o SQL aprobado (ver §10).
- No usar `incidesec_dev` para estas pruebas. No hay limpieza por API; cualquier limpieza requiere SQL aprobado con respaldo.

## 14. Limitaciones, riesgos y pendientes
Hallazgos del auditor (`auditor-incidesec`, lectura estática, 2026-11-09). Sin hallazgos de aislamiento, autorización, inyección SQL, secretos ni condiciones de carrera. Pendientes:
1. **SSRF por `endpointPublico` (Bajo en C1; Medio cuando C4 haga la petición).** Hoy se aceptan `localhost`, IP privadas, `169.254.169.254` y `http` sin cifrar. En C4 habrá que resolver el host al conectar, rechazar loopback, link-local y direcciones privadas, no seguir redirecciones, poner timeouts y exigir `https` fuera de pruebas.
2. Auditoría sin valores antes y después de los campos cambiados.
3. Sin límite de tamaño de cuerpo específico para `/api/integraciones/**` (el límite general de la aplicación aplica).
4. Secretos escritos como valor de cadena (no como clave ni como URL) no se detectan: limitación de diseño.
5. `FuenteService` tiene 5 pruebas unitarias (`FuenteServiceTest`, C2) con repositorio simulado; no cubren todas las ramas.
6. Invariantes (activa exige referencia; PUSH sin intervalo; intervalo máximo; modo por tipo) solo en la aplicación. Añadir CHECK requiere una migración aprobada.
7. Operativo: los permisos `FUENTES_*` solo llegan a los ADMIN de la base al ejecutar el bootstrap (ver §10). No se ejecutó bootstrap en ninguna base.
8. Interfaz: `frontend/src/i18n/locales/es.ts` y `en.ts` no tienen etiquetas para `FUENTES_*`. Un permiso sin traducción se muestra con su código (comportamiento ya previsto en la interfaz). C1 no cambia el frontend.
9. Postman no ejecutada; JSON sin validar con parser.
10. **C2 (núcleo, implementado a nivel de servicio):**
    - (a) [SUPERADO en HITO D, §22] Falta el endpoint HTTP de ingesta y la autenticación del colector. BLOQUEADOS hasta aprobar la migración D-C2-01 (`docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`).
    - (b) El límite del cuerpo JSON antes de parsear es requisito del futuro controlador (100 eventos de hasta 16 KB de metadatos son unos 1,6 MB).
    - (c) `ContextoFuente` es un `record` público: la frontera de confianza es solo por convención (fábrica restringida o prueba ArchUnit, pendiente).
    - (d) La redacción se hace solo por nombre, no por valor.
    - (e) `ux_senales_externas` no filtra `deleted_at`, y `senales.fuente_tipo`/`fuente_clave` no tienen clave foránea a `fuentes_integracion`.
    - (f) SSRF de `endpointPublico` sigue pendiente para C4.
    - (g) La descripción no rechaza los caracteres C1 (0x80 a 0x9F). Menor.
    - (h) Un lote totalmente rechazado queda `FALLIDA` y consume su clave de idempotencia: un reintento idéntico devuelve el mismo resultado (diseño). Un lote con error inesperado no consume la clave.
    - (i) C1: sin auditoría antes y después de los cambios, y sin límite de cuerpo específico en `/api/integraciones/**`.
11. **Regla compartida por C1, C2 y C3 (`ClavesSecretas`): cerrada en C3** (D-C3-02). Es conservadora: `clave`, `claveAcceso`, `password`, `apiKey` y `token` cuentan como secreto; `sesionesMaximas`, `agent_id` y `hostname` no. Falsos positivos aceptados (p. ej. `tokenizer`, `secretaria`, `otpEnabled`). La discrepancia previa con D118 (`clave` y `sesion` sueltas) queda resuelta. Límite: no inspecciona valores. Pruebas: `ClavesSecretasTest` (2) y `FuenteValidadorTest`.
12. Pendientes de C4 y C5 (no implementados; alcance de C5 POR VERIFICAR). Para C3, ver el punto 13.
13. **C3 (adaptador de correo, solo servicio; detalle en §18):**
    - (a) No se ha validado con Postfix ni Rspamd reales. Las cifras son de datos sintéticos (`SINT`, `lab.invalid`).
    - (b) [SUPERADO en HITO D, §22] Endpoint HTTP de correo y autenticación del colector: implementados (bloqueo D-C2-01 / V4 resuelto).
    - (c) **M5:** las reglas de coherencia entre `estado_relay` y `accion_smtp` (`RELAY_INCONSISTENTE`), la de `ENTREGADO` (solo con `ENTREGAR` o `ADVERTIR`, y solo con fase `ENTREGA`) y la de `ENTREGA` con cola están solo en Java. V1 sí tiene CHECK de dominio de ambos campos, de rango de código y de códigos 5xx con RECHAZAR y 4xx con DIFERIR. Añadir el CHECK que falta exige migración aprobada.
    - (d) **B4:** un `ENTREGADO` sin `codigoRespuestaSmtp` se acepta. Decisión de contrato por confirmar.
    - (e) **B6:** una dirección sin `@` se acepta (`DIRECCION` solo excluye espacios, `<>` y caracteres de control). Por confirmar.
    - (f) **B7:** la identidad y `ux_senales_externas` usan `fuente_clave` (texto) y no `fuente_id`. C1 no borra fuentes; si una clave se reutilizara tras un borrado lógico, la deduplicación seguiría activa (POR VERIFICAR).
    - (g) La huella de contenido cubre acción, código, relay, resultados y motivo. No cubre asunto, remitente ni adjuntos: un reenvío que solo cambie esos campos se marca `DUPLICADA`. El hash de la identidad del destinatario se trunca a 128 bits.
    - (h) Una `ENTREGA` que llegue antes que su `FILTRADO` se rechaza con `SIN_FILTRADO_PREVIO`; el emisor debe reenviarla.
    - (i) Adjuntos: solo metadatos. No hay análisis antivirus ni de contenido; `analisis` queda `{}`.
    - (j) Sin límite de cuerpo JSON específico (requisito del futuro controlador). `ContextoFuente` es un `record` público (frontera por convención).
    - (k) SSRF de `endpointPublico` pendiente para C4; C3 no lo cambia.
    - (l) Auditoría sin valores antes y después.
14. **Preparación de C4 (Wazuh) sin commit:** `WazuhNormalizador.java` y `DestinoSaliente.java` (`backend/src/main/java/com/incidesec/backend/integraciones/servicio/`), con sus pruebas unitarias `WazuhNormalizadorTest.java` y `DestinoSalienteTest.java`, y el análisis `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md`. Documentados en §19. No tienen endpoint ni cliente HTTP. Su pertenencia a C4 la decide Claude principal; la discrepancia de IPv4 confiable está en §19.4. `DestinoSaliente` (validación de destinos salientes) es relevante para el SSRF de `endpointPublico` (punto 13.k).

## 15. Defensa académica
1. **¿Qué problema resuelve C1?** Declarar, por organización, qué orígenes de señales están autorizados y cómo llegan, sin guardar secretos.
2. **¿Por qué una fuente nace inactiva?** Para que nada se active sin una configuración completa y sin revisión explícita. La activación es un paso deliberado.
3. **¿Por qué CORREO solo PUSH y WAZUH solo PULL?** Refleja cómo funciona cada origen: el colector de correo empuja los datos y Wazuh se consulta. La API admite ambos. Decisión en `docs/estado/DECISIONES_TECNICAS.md` (D116).
4. **¿Dónde se guarda el secreto?** En ningún sitio del sistema. Se guarda un identificador (`referenciaSecreto`) que apunta a un gestor de secretos externo; la API nunca lo devuelve.
5. **¿Qué impide guardar una contraseña dentro de la configuración?** Se rechazan claves con apariencia de secreto a cualquier profundidad, URL con credenciales y configuraciones grandes o demasiado anidadas. Es una barrera razonable, no una garantía absoluta (limitación §14.4).
6. **¿Cómo se protege una organización de otra?** La organización sale de la sesión, nunca del cliente. Una fuente ajena responde 404 igual que una inexistente.
7. **¿Por qué no se puede editar una fuente activa?** Para no cambiar el origen de una ingesta en curso. Primero se desactiva.
8. **¿Cómo se evitan dos fuentes iguales?** Índice único parcial en la base de datos sobre organización, tipo y clave sin distinguir mayúsculas. La aplicación responde 409 `FUENTE_DUPLICADA`.
9. **¿Qué pasa si dos peticiones activan la misma fuente a la vez?** La fila se bloquea con `FOR UPDATE` y las operaciones se serializan.
10. **¿Qué queda sin verificar?** Las peticiones salientes (SSRF), la interfaz y la colección en Postman. Están anotados como pendientes.
11. **¿Por qué no hay DELETE?** En C1 no se pidió y el esquema tiene `deleted_at` para una eliminación lógica futura. Sin borrado no se pierde auditoría.
12. **¿Qué es VALIDADO y qué no?** C1 está implementado y probado de forma automatizada. No está validado: falta ejecutar Postman y comprobarlo en navegador.
13. **¿Por qué una señal no es un incidente?** Una señal es un dato técnico que aún no se ha evaluado. Nace `PENDIENTE` y solo un analista la convierte en incidente (paso fuera de C2). Así una alerta automática no genera incidentes sin revisión.
14. **¿Cómo se evitan duplicados si el mismo evento llega dos veces?** El origen debe dar un identificador estable. El índice único `ux_senales_externas` rechaza la segunda copia de forma atómica, aunque lleguen lotes en paralelo. Un evento sin identificador se rechaza, porque una huella del contenido cambiaría con cualquier edición.
15. **¿Qué pasa si el emisor reintenta un lote entero?** Con la misma `idempotenciaClave` se devuelve el resultado guardado y no se reprocesa. Si el fallo fue inesperado, toda la transacción se revierte y el reintento es seguro.
16. **¿Por qué el correo no usa el endpoint genérico de ingesta?** Cada origen tiene su contrato. El correo exige fase, identificadores y reglas para no afirmar entregas que no constan, y el contrato genérico no las tiene. El genérico solo acepta fuentes `API`.
17. **¿IncideSec decide si un correo se rechaza?** No. Documenta lo que declara el gateway. Si no llega la acción SMTP, queda `DESCONOCIDA` y nunca se deduce de la propuesta de Rspamd.
18. **¿Qué pasa si un mismo mensaje llega con datos distintos?** Con la misma identidad y otro contenido, el evento se rechaza como `CONFLICTO_IDENTIDAD` y la señal original no se sobrescribe, para no ocultar un rechazo real.
19. **¿Qué está VALIDADO en C3?** Nada todavía. C3 está implementado y probado a nivel de servicio con datos sintéticos. No hay gateway Postfix/Rspamd real ni HTTP.

## 16. Checklist de cierre del módulo
- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias e integración ejecutadas (cifras en §11; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md`)
- [ ] Salida de consola guardada en `docs/pruebas/2026-11-09/` (POR VERIFICAR; no consta en el encargo)
- [x] Colección Postman actualizada (preparada y **no ejecutada**)
- [x] Sin secretos en archivos, logs ni capturas (las referencias son identificadores)
- [x] Esquema respetado (sin columnas ni relaciones inventadas; sin migraciones)
- [x] Commit de C1: `a22be65`
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D116 a D121; D-C2-01 a D-C2-04 en C2)
- [x] C2 (núcleo): esta guía (§17), `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`, informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md`
- [ ] C2: endpoint HTTP de ingesta y autenticación del colector (BLOQUEADOS por D-C2-01)
- [x] C2: commit `70d8cff`
- [x] C2: colección Postman sin cambios (correcto: no hay endpoints nuevos)
- [x] C3: guía (§18) e informe `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md`
- [x] C3: colección Postman sin cambios (correcto: C3 no añade endpoints)
- [ ] C3: commit (el hash se registrará al commitear)
- [ ] C3: salida de consola guardada en `docs/pruebas/2026-11-10/` (POR VERIFICAR; no consta en el encargo)
- [ ] C3: decisiones pendientes B4, B6 y B7, y CHECK de coherencia de M5 (requiere migración aprobada)

## 17. Hito C2: núcleo de ingesta de señales (2026-11-09)

**Estado: IMPLEMENTADO y PROBADO a nivel de servicio (automatizado); NO VALIDADO. Endpoint HTTP y autenticación del colector: en §22 (HITO D).**

- **Qué hace:** recibe un lote de eventos de una fuente ya identificada (`ContextoFuente`), normaliza cada evento, registra señales `PENDIENTE`, descarta duplicados por identificador externo, aplica idempotencia de lote y deja auditoría `INGESTA_REGISTRADA`.
- **Qué NO hace:** no tiene ruta HTTP; no valida credenciales (no existe la capa); no crea incidentes; no consulta orígenes (PULL, C4); no asocia señales a incidentes (`incidente_senal`).
- **Archivos:** §4 y §5 (filas C2). **Flujo:** §8.5. **Modelo de datos:** §6 (tablas `senales` y `ejecuciones_ingesta`, sin DDL). **Seguridad:** §9. **Pruebas:** §11. **Pendientes:** §14, puntos 10 y 11.
- **Decisiones:** D-C2-01 (credenciales de máquina; **pendiente de migración**), D-C2-02 (frontera de confianza y lote parcial), D-C2-03 (deduplicación e idempotencia), D-C2-04 (redacción y normalización), en `docs/estado/DECISIONES_TECNICAS.md`.
- **[SUPERADO en HITO D, §22: V4 aplicada y capa de credenciales implementada.] Bloqueo histórico:** el endpoint y la autenticación del colector esperaban la aprobación de la migración V4 (tabla `credenciales_fuente`, aplicada a `Incidesec_test` con respaldo) y la implementación de la capa de credenciales. Sin ellos, `ContextoFuente` no puede producirse fuera de pruebas.
- **Cifras:** `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test`: BUILD SUCCESS, 263 pruebas de integración, 0 fallos, tras las correcciones de la auditoría (incluye la suite de C1 de 248). Antes de las correcciones: unitarias 234 con 0 fallos y 261 de integración con 0 fallos. Arranque: `probar-arranque.ps1` verificado antes de las correcciones; **no repetido después** (los cambios posteriores son de servicio, repositorio, pruebas y SQL propuesto). Commit de C2: `70d8cff`. **Discrepancia:** esta sección dice que el arranque no se repitió tras las correcciones, y `docs/estado/ESTADO_ACTUAL.md` §5 dice que sí; POR VERIFICAR con el informe de C2.
- **Postman:** sin cambios. **Navegador y E2E:** no ejecutados.

## 18. Hito C3: adaptador de señales de correo (2026-11-10)

**Estado: IMPLEMENTADO y PROBADO a nivel de servicio (automatizado, datos SINTÉTICOS); NO VALIDADO con Postfix ni Rspamd reales; sin endpoint HTTP; sin autenticación del colector.** Commit: `cd6d4e6` (verificado con `git log`).

- **Qué hace:** recibe lotes de eventos que el gateway de correo declara (cada evento es un hecho sobre un mensaje en fase `FILTRADO` o `ENTREGA`). Valida el contrato, correlaciona cada entrega con su filtrado previo y registra la señal `PENDIENTE` con su extensión de correo y sus adjuntos (solo metadatos) en una única transacción. Audita la ingesta con `INGESTA_REGISTRADA`.
- **Qué NO hace:** no decide ni aplica el tratamiento SMTP (no rechaza ni reenvía); no conserva el cuerpo del mensaje ni el contenido de los adjuntos; no crea incidentes; no tiene ruta HTTP; no autentica al colector; no está conectado a ningún Postfix ni Rspamd.
- **Archivos:** §4 y §5 (filas C3). **Flujo:** §8.6. **Datos:** §6. **Seguridad:** §9. **Pruebas:** §11. **Pendientes:** §14, punto 13. **Decisiones:** D-C3-01 a D-C3-07 en `docs/estado/DECISIONES_TECNICAS.md`.

### 18.1 Contrato del evento (`CorreoDtos.EventoCorreo`)
| Campo | Obligatorio | Regla (código de rechazo) |
|---|---|---|
| `fase` | Sí | `FILTRADO` o `ENTREGA` (`FASE_INVALIDA`) |
| `smtpQueueId` / `smtpSesionId` | Al menos uno | Cola: `[A-Za-z0-9._-]{1,160}` (`IDENTIFICADOR_INVALIDO`). Sin ninguno: `SIN_IDENTIFICADOR`. `ENTREGA` exige cola |
| `fechaEvento` | Sí | Hora del log del MTA, resolución de segundos; entre 2000-01-01 y 24 h en el futuro (`FECHA_INVALIDA`) |
| `messageId`, `asunto` | No | ≤ 998 caracteres y sin control (`MESSAGE_ID_INVALIDO`, `ASUNTO_INVALIDO`) |
| `remitente`, `destinatario` | No | Sin espacios, `<>` ni control, ≤ 320 (`REMITENTE_INVALIDO`, `DESTINATARIO_INVALIDO`). Remitente `<>` (rebote) queda ausente. No se exige `@` (B6). Sin destinatario, la identidad usa `*` |
| `resultadoSpf` / `Dkim` / `Dmarc` | No | PASS, FAIL, SOFTFAIL, NEUTRAL, NONE, TEMPERROR o PERMERROR (`RESULTADO_*_INVALIDO`) |
| `puntuacionRspamd` | No | \|x\| ≤ 1000; 3 decimales (`PUNTUACION_INVALIDA`) |
| `simbolosRspamd` | No | ≤ 100 (`DEMASIADOS_SIMBOLOS`); nombre `[A-Za-z0-9_.:-]{1,100}`; puntuación opcional (`SIMBOLO_INVALIDO`) |
| `accionRspamd` | No | Texto `[a-z0-9 _-]{1,80}`; solo informativo (`ACCION_RSPAMD_INVALIDA`) |
| `accionSmtp` | No (ausente = `DESCONOCIDA`) | ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR, DESCARTAR o DESCONOCIDA (`ACCION_SMTP_INVALIDA`) |
| `codigoRespuestaSmtp` | No | 200 a 599 (`CODIGO_SMTP_INVALIDO`), coherente con la acción (`CODIGO_INCONSISTENTE`) |
| `estadoRelay` | No (ausente = `NO_APLICA`) | NO_APLICA, PENDIENTE, ENTREGADO o FALLIDO (`ESTADO_RELAY_INVALIDO`) |
| `motivoTecnico` | No | Una sola línea, ≤ 2000 (`MOTIVO_INVALIDO`); direcciones → `[direccion]` |
| `referenciaLog` | No | ≤ 500 (`REFERENCIA_LOG_INVALIDA`); direcciones → `[direccion]` |
| `severidadTecnica` | No | 0 a 100 (`SEVERIDAD_INVALIDA`) |
| `adjuntos` | No | ≤ 20 (`DEMASIADOS_ADJUNTOS`); nombre ≤ 255; MIME `[A-Za-z0-9!#$&^_.+/-]{1,120}`; tamaño ≥ 0; SHA-256 de 64 hexadecimales (`ADJUNTO_INVALIDO`). Sin contenido |
| Lote | — | 1 a 100 eventos (`LOTE_INVALIDO`); `idempotenciaClave` ≤ 180 |

Otros códigos fijos: `EVENTO_VACIO`, `FECHA_INVALIDA` (límites de `NormalizadorSenal`), `RELAY_INCONSISTENTE`, `CONFLICTO_IDENTIDAD`, `SIN_FILTRADO_PREVIO` y `CONTRADICE_FILTRADO` (§18.2 a §18.4).

### 18.2 Reglas de honestidad (D-C3-03)
- `accionSmtp` ausente → `DESCONOCIDA`. Nunca se deduce de `accionRspamd`.
- `RECHAZAR`, `DESCARTAR` o `RETENER` con un relay distinto de `NO_APLICA` → `RELAY_INCONSISTENTE`.
- `ENTREGADO` exige acción `ENTREGAR` o `ADVERTIR` y fase `ENTREGA` → `RELAY_INCONSISTENTE`.
- Código coherente: RECHAZAR 5xx, DIFERIR 4xx, ENTREGAR, ADVERTIR, RETENER y DESCARTAR 2xx. `DESCONOCIDA` acepta cualquiera. Si no → `CODIGO_INCONSISTENTE`.
- Sin cola ni sesión → `SIN_IDENTIFICADOR`. `ENTREGA` sin cola → `SIN_IDENTIFICADOR`.

### 18.3 Identidad, duplicados y conflicto (D-C3-04)
- Identidad: clave de la fuente (instancia) + `q:<cola>` (o `s:<sesión>`) + SHA-256 del destinatario en minúsculas, truncado a 32 hexadecimales (o `*`) + fase + epoch en segundos. Un mensaje con varios destinatarios no se fusiona.
- Misma identidad y misma huella → `DUPLICADA`.
- Misma identidad y huella distinta → `RECHAZADA` con `CONFLICTO_IDENTIDAD`. La señal original no se sobrescribe.
- La misma cola en otra fuente u organización es otra señal.
- Límite: la huella cubre acción, código, relay, resultados y motivo; no cubre asunto, remitente ni adjuntos (§14.13.g).

### 18.4 Correlación ENTREGA y FILTRADO (D-C3-05)
| Situación de la ENTREGA (misma fuente, cola y destinatario) | Resultado |
|---|---|
| Sin `FILTRADO` previo | `SIN_FILTRADO_PREVIO` |
| `FILTRADO` previo con `RECHAZAR` o `DESCARTAR` | `CONTRADICE_FILTRADO` |
| `FILTRADO` previo con `RETENER`, `ENTREGAR`, `ADVERTIR` o `DIFERIR` | Se registra (`RETENER` permite una entrega posterior, liberación de cuarentena) |

La consulta usa `starts_with` (no `LIKE`, porque `_` sería comodín).

### 18.5 Datos personales (D-C3-07)
- El título es `Correo <ACCION> (<FASE>)`, sin asunto.
- Las direcciones de correo en texto libre se sustituyen por `[direccion]`.
- El motivo es de una sola línea. Se rechazan caracteres de control, formato bidi (Cf) y separadores Zl y Zp.
- El payload técnico no lleva direcciones ni asunto.
- Remitente, destinatario y asunto se guardan solo en `senales_correo`.

### 18.6 Pruebas de C3
- `CorreoNormalizadorTest` (12) y `CorreoIngestaIT` (10): casos, con su cifra, en §11.
- Comando: `mvn -B -ntp verify -Pintegracion` desde `backend\`, con `INCIDESEC_TEST_DB_*` en la sesión (base `Incidesec_test`).
- Cifras comunicadas: 274 de integración, 0 fallos; arranque `probar-arranque.ps1` verificado tras las correcciones. No hay cifra de unitarias por separado (§5 de `ESTADO_ACTUAL.md`).

## 19. Preparación de C4: normalizador Wazuh y validador de destinos (2026-11-10)

**Estado: IMPLEMENTADO y PROBADO a nivel unitario (automatizado; documentos SINTÉTICOS y resolutor DNS simulado); NO VALIDADO. Sin commit al redactar (su hash se registrará al commitear). Sin cliente HTTP, sin persistencia de señales Wazuh, sin endpoint, sin autenticación y sin conexión a ningún Wazuh.** Sin cambios en Postman: no hay endpoint nuevo.

- **Qué hace:** `WazuhNormalizador.normalizar` convierte una alerta (campo `_source` del Wazuh Indexer) y su `_id` en los campos de `senales` y `senales_wazuh`. Es puro: sin red ni BD. `DestinoSaliente.validar` valida una URL de destino antes de cualquier petición saliente.
- **Qué NO hace:** no consulta Wazuh; no escribe en BD; no crea incidentes; no calcula riesgo; no atribuye organización a partir de la alerta.
- **Archivos:** `backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhNormalizador.java` y `DestinoSaliente.java`; pruebas `backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java` (13 anotaciones `@Test`) y `DestinoSalienteTest.java` (9). Análisis: `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md`.
- **Decisiones:** D-C4-01 a D-C4-06 en `docs/estado/DECISIONES_TECNICAS.md`.

### 19.1 Normalizador (`WazuhNormalizador`)
| Campo de la alerta | Regla | Código de rechazo |
|---|---|---|
| `id` | Obligatorio; texto ≤ 255 (un número perdería ceros o precisión) | `SIN_IDENTIFICADOR` (ausente o vacío), `IDENTIFICADOR_INVALIDO` |
| `rule.id` | Obligatorio; texto ≤ 80 | `REGLA_INVALIDA` |
| `rule.level` | Opcional. Entero exacto de 0 a 15 (o texto de 1 o 2 dígitos) | `NIVEL_INVALIDO` |
| `rule.description` | Texto ≤ 500 | `CAMPO_INVALIDO` |
| `agent.id` | Obligatorio; texto ≤ 100. El `000` (Manager) se acepta | `AGENTE_INVALIDO` (incluye alerta sin `agent`) |
| `agent.name` | Texto ≤ 200 | `CAMPO_INVALIDO` |
| `data.win.system.eventID`, `channel`, `providerName` | Texto ≤ 80, ≤ 250 y ≤ 250 | `CAMPO_INVALIDO` |
| `data.win.eventdata.threatName`, `severityName` | Solo si `providerName` contiene «windows defender»; ≤ 255 y ≤ 80 | `CAMPO_INVALIDO` |
| `data.srcip` | Literal IPv4 sin ceros a la izquierda, o IPv6 literal. Si no lo es, se descarta el campo y la alerta sigue | — |
| `timestamp` | Fecha de Wazuh con desfase o `Instant`; desde 2000-01-01 hasta 24 h en el futuro | `FECHA_INVALIDA` |
| `rule.groups` | Hasta 20 se conservan (el resto se ignora); cada uno texto ≤ 64 | `CAMPO_INVALIDO` |
| `decoder.name`, `location`, `manager.name` | Texto ≤ 100, ≤ 250 y ≤ 200 (van al detalle técnico) | `CAMPO_INVALIDO` |
| Documento | No es un objeto | `ALERTA_INVALIDA` |
| `indexerDocumentoId` (opcional) | ≤ 512 y sin caracteres de control; si no, se rechaza la alerta | `CAMPO_INVALIDO` |

Reglas de salida:
- **Identidad (D-C4-01):** el `id` de la alerta, dentro de la clave de la fuente. La deduplicación es la de `senales` (`ux_senales_externas`).
- **Organización (D-C4-02):** no se lee de ningún campo de la alerta. Los campos `agent.name`, `agent.ip`, grupos, `manager.name` y hostname no atribuyen organización.
- **Título:** `Wazuh regla <rule.id>: <description>`, recortado a 250 puntos de código. Se trunca; no se rechaza.
- **`severidadTecnica` (D-C4-03):** `round(nivel × 100 / 15)`, de 0 a 100; nulo si no hay nivel. **No es el riesgo de IncideSec.**
- **`detalleJson`:** subconjunto técnico acotado (`grupos`, `decoder`, `location`, `manager` y, si aplica, `defenderSeveridad`). Nunca `full_log` ni el documento completo. `location` y `manager` no se redactan (pendiente, §19.5).
- **`descripcion`:** regla y nivel, agente, amenaza de Defender si la hay, y evento y canal de Windows si los hay.
- **`hashOrigen`:** SHA-256 informativo, no clave.

### 19.2 Validador de destinos (`DestinoSaliente`)
Orden de comprobación de `validar(url)`:
1. La URL se parsea. Debe ser `https`, con host, sin usuario, sin consulta, sin fragmento y sin puerto vacío (`DESTINO_INVALIDO`).
2. El puerto (443 por defecto) debe estar en la lista permitida (`PUERTO_NO_PERMITIDO`).
3. Un host numérico no canónico (`0177.0.0.1`, `0x7f.1`, `2130706433`, `127.1`) se rechaza (`DESTINO_INVALIDO`). **Hallazgo real de las pruebas:** cada pila de red lee estas formas de forma distinta.
4. El host se resuelve con plazo de 3 s. Si no hay direcciones, `DESTINO_NO_RESUELVE`.
5. **Toda** dirección resuelta debe ser pública (`DESTINO_INTERNO`). Se rechazan: `any`, loopback, link-local (incluido `169.254.169.254`), multicast, RFC1918 y ULA, CGNAT 100.64/10, 0/8, 127/8, 224 y superior, rangos de documentación y benchmarking, `192.0.0.0/24`, `192.88.99.0/24`, IPv6 `::/96`, IPv4 mapeada, NAT64 (`64:ff9b::/96` y `64:ff9b:1::/48`), Teredo `2001::/32`, `2001:db8::/32`, 6to4 `2002::/16`, y todo lo que esté fuera de `2000::/3`. Una respuesta DNS mixta se rechaza.
6. **Recursos confiables administrados** (par `host:puerto` exacto configurado por el operador, nunca por un usuario): solo relajan la dirección privada RFC1918 y ULA. Loopback, `any`, link-local, multicast, reservadas, `https` y la lista de puertos se mantienen. **Ver discrepancia §19.4.1.**
7. `validarRedireccion` es igual que `validar`. Se recomienda no seguir redirecciones.

El resultado es `Validado(uri, direccion, puerto, confiableAdministrado)`. La dirección es la primera resuelta. El llamador debe conectar a esa IP sin volver a resolver (todavía no hay llamador). Los códigos de rechazo son para auditoría; al usuario debe devolverse un único error genérico.

### 19.3 Pruebas
- `WazuhNormalizadorTest` (13) y `DestinoSalienteTest` (9): unitarias, sin PostgreSQL y sin red. Se ejecutan con `mvn -B -ntp test`. Usan documentos de alerta sintéticos y un resolutor DNS simulado.
- Regresión comunicada: `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test`, 274 pruebas de integración, 0 fallos, BUILD SUCCESS (cifra igual a la de C3: no hay ITs nuevos de C4). Fecha de la ejecución: POR VERIFICAR.
- **No probado:** una alerta real de Wazuh; el Indexer; DNS real en `DestinoSaliente.resolutorSistema` (POR VERIFICAR); redirecciones reales; cliente HTTP (no existe).
- Arranque (`backend\scripts\probar-arranque.ps1`): ARRANQUE VERIFICADO el 2026-11-10 tras la preparación de C4 (y tras corregir la rama IPv4 de recursos confiables: solo RFC1918 o públicas).

### 19.4 Discrepancias código ↔ documentos
1. **Recursos confiables IPv4 (histórico; RESUELTA en código, verificado 2026-11-13).** Nota 2026-11-13: `DestinoSaliente.admitidaParaConfiable` ya solo admite RFC1918 o direcciones públicas (`publicaIpv4` excluye CGNAT, documentación y reservadas); la excepción de CGNAT solo aplica a la IP fijada exacta (D-WZ-01). Cubierto por `DestinoSalienteTest` (`laExcepcionConfiableSoloRelajaDireccionPrivadaYNoLoopbackMetadatosMulticastOMixtas`). **D-C4-04 sigue diciendo «discrepancia abierta»: pendiente de actualizar por el estudiante o por Claude principal.** Texto original: En `DestinoSaliente.admitidaParaConfiable`, la rama IPv4 devuelve `true` para cualquier dirección que no sea 0/8, 224 o superior, 127/8, ni 169.254/16, ni loopback, `any`, link-local o multicast. Por tanto admite CGNAT (100.64/10), `192.0.2.0/24`, `198.18.0.0/15`, `192.88.99.0/24` y otros rangos reservados o de documentación. La política escrita (Javadoc y D-C4-04) solo admite RFC1918. La rama IPv6 confiable sí usa `publica()` salvo ULA. **Debe corregirse o decidirse antes de cualquier cliente.** No se modificó el código.
2. **`FuenteValidador.endpoint` no usa `DestinoSaliente`.** Confirmado por búsqueda: ningún código de `backend/src/main` referencia `DestinoSaliente` ni `WazuhNormalizador`. La validación de `FuenteValidador` (línea de `https`/`http`) acepta `http` y hosts internos, como indicaba D119. Pendiente (§19.5 a).
3. **Commit de C3.** La documentación decía «sin commit». `git log` muestra `cd6d4e6` (feat integraciones, C3). Corregido en los documentos.
4. **Redacción pendiente.** `location` y `manager` del detalle técnico se guardan sin redactar (ver §19.5 d). El Javadoc de `WazuhNormalizador` no lo advierte.
5. **`indexerDocumentoId`.** Se describe como opcional, pero un valor no válido rechaza la alerta completa (`CAMPO_INVALIDO`). Así está en código y en la tabla de §19.1.

### 19.5 Pendientes antes de un cliente HTTP hacia Wazuh (C4 de conectividad)
a. La activación de fuentes PULL (y el guardado de `endpointPublico` cuando proceda) pasa por `DestinoSaliente`.
b. Cliente HTTP: conexión a la IP validada sin volver a resolver (cierre de DNS rebinding), `Redirect.NEVER` o validación de cada redirección, TLS con verificación de identidad, timeouts y límite de tamaño de respuesta.
c. Pruebas con servidor local simulado (no es Wazuh real).
d. Redacción de `location` y `manager` por lista blanca, y no solo por nombre.
e. Detección de Windows Defender por `providerName` declarado: no verificada contra un Wazuh real.
f. Decisión del estudiante sobre `agentes_wazuh` (D-C4-05). Sin ella, el PULL desde un Manager compartido no tiene atribución por organización.
g. Corregir la discrepancia §19.4.1.
h. Validar con un Wazuh de laboratorio, que todavía no está instalado (`PLAN_TRABAJO_PENDIENTE.md` §3). **[SUPERADO 2026-11-13: Wazuh 4.14.10 existe en Azure; la validación real sigue NO EJECUTADA. Ver §24.]**

### 19.6 Correspondencia académica
- Fila «Alertas de Wazuh» de `docs/academico/MATRIZ_TRAZABILIDAD.md`: **I Parcial, P Unitario, V No.** El ID académico está por confirmar.
- La severidad técnica no es el nivel de riesgo. Los umbrales de riesgo siguen sin aprobar (`ESTADO_ACTUAL.md` §4).
- Para la entrega del 12 de noviembre de 2026, el flujo de ingesta PULL de Wazuh **no está implementado**. Solo el contrato, la normalización y la validación de destinos.

## 20. Hito C5: bandeja de señales (2026-11-10)

- **Qué es:** la revisión humana de las señales ya registradas por este módulo (CORREO, WAZUH, API): listado, detalle, revisar, descartar, falso positivo, reabrir y asociación a incidentes. Una señal **nunca** crea ni cambia un incidente.
- **Dónde está:** paquete `backend/src/main/java/com/incidesec/backend/senales/` (`SenalController`, `SenalService`, `SenalRepositorio`, `SenalDtos`). Permisos `SENALES_LEER`, `SENALES_REVISAR`, `SENALES_ASOCIAR` en `Permisos.java`.
- **Estado:** IMPLEMENTADO y PROBADO por HTTP simulado (`SenalesIT` 11, MockMvc, `Incidesec_test`; comunicado). **NO VALIDADO**: sin frontend, sin navegador, sin datos reales.
- **Guía completa:** `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md`. Informe: `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C5_SENALES.md`.
- **Sin cambios de esquema.** Usa las tablas de V1 (`senales`, `incidente_senal`, extensiones de correo y Wazuh, `eventos_auditoria`).
- **Límites abiertos:** M2 (el contenido de la señal es visible a quien tiene `SENALES_LEER`), M3 (no hay desasociación), M4 (sin índice `pg_trgm`). Decisiones pendientes del estudiante.

## 21. Referencia: propuesta V5 `agentes_wazuh` (2026-11-10; NO APLICADA)

- La tabla `agentes_wazuh` (registro de agentes Wazuh por organización y fuente) está **aplicada en `Incidesec_test`** desde el 2026-11-10 (estrategia C, D-DB-41), con su DDL en `backend/sql/propuestas/V5__agentes_wazuh.sql` y su rollback. No está en `db/migration`, no se aplicó a `incidesec_dev` y tiene capa de aplicación en el backend (`agentes/`, sin frontend).
- Pruebas: `AgentesWazuhMigracionIT` 8/8 (base temporal) y `AgentesIT` 6/6 (tabla real), informe HITO D. La discrepancia D1 (un `APROBADO` que vuelve a `SOLICITADO`) está RESUELTA por `trg_proteger_agente_wazuh` (D-V5-09).
- Impacto, reversibilidad, orden respecto a V4 y autorizaciones pendientes: `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md`.
- Esta propuesta sustituye la afirmación de D-C4-05 («sin DDL») en cuanto al diseño. La decisión de crear la tabla la tomó el estudiante y se aplicó el 2026-11-10 (D-DB-41).

## 22. Colector de señales por API y correo (HITO D, 2026-11-10; commit `329c67d`)

- **Qué es:** entrada HTTP máquina a máquina para fuentes en modo PUSH. `POST /api/ingesta/eventos` (fuente de tipo API → `IngestaService`) y `POST /api/ingesta/correo` (fuente de tipo CORREO → `CorreoIngestaService`). Clases: `integraciones/web/IngestaController`, `integraciones/config/ColectorSecurityConfig`, `integraciones/servicio/ClaveApi`, `AutenticadorColector`, `LimitadorColector`, `CredencialFuenteService`, `integraciones/repositorio/CredencialFuenteRepositorio`, `integraciones/web/CredencialFuenteController`, `integraciones/web/dto/CredencialesDtos`.
- **Autenticación:** clave de API por fuente en la cabecera `X-Incidesec-Api-Key`, con formato `isc_<24 alfanuméricos>.<43 base64url>`. La tabla `credenciales_fuente` guarda solo la huella SHA-256 del secreto. El secreto se muestra una sola vez, al crear o rotar. Rotación con solapamiento (`solapamientoHoras` de 0 a 168; 0 revoca de inmediato). Revocación. Máximo 2 credenciales vigentes por fuente (409 `LIMITE_CREDENCIALES`). Solo fuentes en modo PUSH (409 `FUENTE_NO_PUSH`).
- **Administración** (sesión por cookie y CSRF normales; `/api/integraciones/fuentes/{fuenteId}/credenciales`): `GET` con `FUENTES_LEER`; `POST` (crear), `POST /{id}/rotar` y `POST /{id}/revocar` con `FUENTES_GESTIONAR`. Crear, rotar y revocar exigen reautenticación con `passwordActual`. Cada acción se audita (`CREDENCIAL_FUENTE_CREADA`, `CREDENCIAL_FUENTE_ROTADA`, `CREDENCIAL_FUENTE_REVOCADA`) sin secretos.
- **Cadena de seguridad propia:** `ColectorSecurityConfig` con `@Order(1)` y `securityMatcher("/api/ingesta/**")`. No usa cookie de sesión, CSRF ni CORS (no es para navegadores). El 401 es único, `CLAVE_API_INVALIDA`, para formato malo, identificador desconocido, secreto erróneo, credencial revocada o vencida.
- **Límites:** cuerpo de 2 MiB (`MAX_CUERPO_BYTES`), comprobado con `Content-Length` antes de leer: sin esa cabecera o con `Transfer-Encoding`, 411 `LONGITUD_REQUERIDA`; si supera el máximo, 413 `CUERPO_DEMASIADO_GRANDE`. Frecuencia: 120 peticiones por minuto por credencial (`incidesec.colector.max-peticiones-minuto`) y 20 fallos por minuto por IP (`incidesec.colector.max-fallos-ip-minuto`), con 429 `DEMASIADAS_PETICIONES`. El limitador vive en memoria de una sola instancia y se niega (fail-closed) si se llena. Error de BD: 503.
- **Organización:** sale siempre de la credencial, nunca del cliente. Una fuente ajena responde 404.
- **Auditoría:** `COLECTOR_AUTENTICACION_FALLIDA` se registra como máximo una vez por minuto y credencial.
- **Permisos:** `FUENTES_LEER` y `FUENTES_GESTIONAR` existen en el catálogo. Su concesión a los ADMIN de laboratorio A y B **no está ejecutada** (`backend/sql/propuestas/conceder_permisos_integraciones_lab.sql`, D-DB-43).
- **Estado:** IMPLEMENTADO y PROBADO con MockMvc contra `Incidesec_test`: `ClaveApiTest` 3/3 y `ColectorIngestaIT` 11/11 (re-ejecutadas tras las correcciones del auditor). La regresión de integración 317/0 se ejecutó antes de esas correcciones. **NO VALIDADO**: sin HTTP real de Tomcat, sin pantalla de credenciales, sin Postfix, Rspamd ni Wazuh reales.
- **Hallazgos del auditor corregidos:** organización inactiva que seguía ingiriendo; bloqueo por IP que afectaba a claves válidas; `Transfer-Encoding` no tratado; limitador que dejaba pasar al fallar; `toString` con secretos; excepción de BD.
- **Pendientes del auditor (no corregidos):** pruebas con HTTP real (framing de Tomcat, rutas con barra final o mayúsculas); IP tras proxy (`server.forward-headers-strategy` sin configurar); listado de credenciales sin paginar; dos cabeceras `X-Incidesec-Api-Key`; concurrencia de crear y rotar sin prueba; claves no ligadas al usuario creador. Frontend: solo se añadieron 4 códigos de error a i18n (`CLAVE_API_INVALIDA`, `DEMASIADAS_PETICIONES`, `FUENTE_NO_PUSH`, `LIMITE_CREDENCIALES`); no hay pantalla de credenciales.
- **Postman:** carpeta `8j` en `backend/postman/IncideSec.postman_collection.json`; **no ejecutada** con Newman (ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.14).

## 23. Cliente PULL de Wazuh a pedido (2026-11-12; commit `1430836`; apagado por defecto)

- **Qué es:** IncideSec consulta a Wazuh solo cuando un operador lo pide (`POST /api/integraciones/fuentes/{id}/sondear`). No hay sondeo automático ni planificador. Lee dos cosas: las alertas del **Wazuh Indexer** (`POST {endpoint}/{indice}/_search`) y el estado de los agentes **APROBADOS** de la fuente en el **Wazuh Manager API** (`GET .../agents`, en lotes de 100). Cada alerta se guarda como señal en estado PENDIENTE (`senales` y `senales_wazuh`). **Nunca** crea incidentes ni usa su nivel como riesgo P×I.
- **Dónde está:** `integraciones/servicio/WazuhPullService.java` (orquestación, cursor, agentes); `integraciones/servicio/ClienteHttpsFijado.java` (transporte); `integraciones/servicio/WazuhNormalizador.java` (§19); `integraciones/servicio/DestinoSaliente.java` (validación del destino); `integraciones/config/WazuhPullConfig.java` (beans, truststore, puertos); `integraciones/web/FuenteController.java` (endpoint); `integraciones/repositorio/IngestaRepositorio.java` (`ultimoCursor`, `fijarCursor`, `insertarWazuh`). `integraciones/servicio/FuenteValidador.java` acepta `managerUrl` y `managerReferencia` en la configuración WAZUH.
- **Activación:** `incidesec.integraciones.wazuh.pull-habilitado=false` (variable `INCIDESEC_WAZUH_PULL_HABILITADO`). Con la bandera apagada, 503 `WAZUH_PULL_DESHABILITADO`. Destinos permitidos: `incidesec.integraciones.salientes.confiables` (variable `INCIDESEC_SALIENTES_CONFIABLES`, formato `host:puerto`); puertos `incidesec.integraciones.salientes.puertos` con valor por defecto 443, 9200 y 55000. Truststore PKCS12 opcional: `incidesec.integraciones.wazuh.truststore` y `incidesec.integraciones.wazuh.truststore-password`.
- **Permisos:** sondear exige `FUENTES_GESTIONAR` (D-C4-07). **Decisión pendiente B15:** el sondeo no exige `SENALES_*`; el estudiante debe confirmarlo. **Discrepancia 2026-11-13:** la consulta de solo lectura muestra que los ADMIN de Laboratorio A y B ya tienen `FUENTES_*`, `AGENTES_*`, `SENALES_*` e `IA_*`, aunque `ESTADO_ACTUAL.md` daba `conceder_permisos_integraciones_lab.sql` como no ejecutado. Origen no determinado (`ESTADO_ACTUAL.md` §0.WZ).
- **Credencial:** referencia `env:INCIDESEC_WAZUH_CRED_<NOMBRE>` (patrón `[A-Z0-9_]{1,60}`). La variable de entorno del operador contiene un JSON `{organizacion, destino, usuario, password}`. Se usa solo si la organización y el destino coinciden con la fuente; si no coinciden, 409 `CREDENCIAL_NO_DISPONIBLE` con el mismo texto en todos los casos. No se guarda en la base de datos; se lee de la variable en cada sondeo. Ningún valor va al repositorio ni a esta guía.
- **Flujo extremo a extremo:**
  1. Petición autenticada con cookie de sesión y CSRF; `FUENTES_GESTIONAR`.
  2. Bandera apagada: 503. Bandera encendida: la fuente debe ser WAZUH, modo PULL, activa y con endpoint (si no, 409 `FUENTE_NO_SONDEABLE`).
  3. Candado por fuente en memoria (un sondeo a la vez; otro responde 409 `SONDEO_EN_CURSO`).
  4. Validación del destino (`DestinoSaliente`) y transporte con IP fijada (`ClienteHttpsFijado`).
  5. Token del Manager con la credencial; lectura de los agentes APROBADOS de la fuente en lotes de 100 (`select=id,status,lastKeepAlive`).
  6. Indexer: primera página desde (último cursor − 10 minutos) o desde hace 24 h si no hay cursor; orden por `timestamp` y `id` ascendente; páginas siguientes con `search_after`. Máximo 10 páginas de 100.
  7. Cada alerta: solo si su agente está APROBADO para esa fuente; se normaliza (C4) y se guarda como señal PENDIENTE. La deduplicación la hace el índice único de la base.
  8. El cursor se guarda en `ejecuciones_ingesta` (`cursor_inicio`, `cursor_final`) después de cada página. Respuesta con los conteos del sondeo (`SondeoResponse`).
- **Seguridad del transporte (`ClienteHttpsFijado`):** conecta a la IP ya validada, sin segunda resolución DNS (sin DNS rebinding); verifica el nombre del certificado; TLS 1.3 y 1.2; sin redirecciones (3xx: `REDIRECCION_NO_PERMITIDA`); cabeceras de respuesta de máximo 16 KB y cuerpo de máximo 2 MB; plazos de 5 s de conexión, 15 s de lectura y 30 s total, con un vigía que cierra el socket. No añade ninguna dependencia HTTP nueva (D-C4-09).
- **Límites de la ventana:** primera ventana de 24 h; solape de 10 minutos (`SOLAPE_SEGUNDOS = 600`) para recoger alertas indexadas tarde; máximo 1 000 alertas por sondeo (10 páginas de 100). **[SUPERADO 2026-11-13 por §24.1: barrido de solape con exclusión, recuperación de hasta 72 h y presupuesto de 120 s.]**
- **Estado:** IMPLEMENTADO con apagado por defecto. PROBADO contra un **simulador HTTPS propio** (`SimuladorWazuh`, certificados con keytool, en `backend/src/test/java/com/incidesec/backend/integraciones/servicio/`): `ClienteHttpsFijadoTest` 5/5, `WazuhPullIT` 4/4, `FuentesIT` 7/7, `FuenteValidadorTest` 10/10 (regresión comunicada del 2026-11-12). **NO VALIDADO**: Wazuh no está instalado en el entorno; el contrato real de la API (orden `sort` por `id` como keyword, `agents_list`, `lastKeepAlive`) está **POR VERIFICAR**.
- **Auditoría (`auditor-incidesec`):** 0 hallazgos críticos. Corregidos A1, M1 a M5, B1 a B6 y B11.
- **Limitaciones abiertas (no corregidas):**
  - **A2:** una alerta de un agente aprobado que llega después de que el cursor avanzó se pierde. **[Estado 2026-11-13: PARCIALMENTE atendido: el barrido de solape con exclusión y `recuperarHoras` (§24.1) la recuperan a mano. El matiz de que el `timestamp` lo fija el Manager al analizar el evento es POR VERIFICAR con alertas reales.]**
  - Las alertas anteriores a la ventana de 24 h no se recogen en la primera ejecución.
  - Más de 1 000 alertas dentro del solape de 10 minutos pueden no recogerse en un sondeo (POR VERIFICAR el comportamiento exacto).
  - **B10:** un recurso confiable puede resolver a una IP pública. **[Estado 2026-11-13: RESUELTO solo para destinos con IP fijada (`host:puerto=ip`, D-WZ-01). Sigue ABIERTO para recursos confiables sin IP fijada, que usan el resolutor DNS.]**
  - **B12:** los códigos finos de error de conexión no se registran en la auditoría. **[Estado 2026-11-13: RESUELTO (D-WZ-04): `INDEXER:<código>` y `MANAGER:<código>` en `WAZUH_SONDEO_FALLIDO`.]**
  - **B13:** el normalizador rechaza caracteres de control; no hay muestra real para comprobarlo. **[Estado 2026-11-13: RESUELTO con documentos de estructura sintética de las reglas 62107, 62130, 62154 y 60110 (`WazuhNormalizadorTest` 16). Sin capturas reales: no hay muestra del Wazuh del laboratorio.]**
  - **B15:** el permiso de sondeo (`FUENTES_GESTIONAR`) está pendiente de confirmar. **[Estado 2026-11-13: ABIERTO, decisión del estudiante (M7/B15 del informe).]**
  - El candado de sondeo vive en memoria: vale para una sola instancia.
- **Interfaz:** no hay pantalla de sondeo; solo API. El frontend no cambió en este hito. **[SUPERADO 2026-11-13 por §24.5: hay botones «Consultar ahora» y «Recuperar 24 h» en Fuentes.]**
- **Postman:** carpeta `8n. Wazuh PULL a pedido` (2 peticiones: sondeo con 503 por defecto o 200 con conteos, y 403 sin `FUENTES_GESTIONAR`). **No ejecutada** con Postman ni Newman (`docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.18).
- **Para validar:** un Wazuh instalado o de laboratorio con Indexer y Manager accesibles; certificados de confianza en el truststore; una fuente WAZUH PULL activa; `INCIDESEC_WAZUH_PULL_HABILITADO=true` solo en ese entorno. Hasta entonces, el PULL no está validado.
- **Lo que NO debe afirmarse:** que IncideSec se conecta a un Wazuh real; que el sondeo es automático; que la API real de Wazuh coincide con el contrato simulado; que la detección de Wazuh es fiable.
- **Postman (2026-11-13):** la carpeta `8n` pasa de 2 a 5 peticiones (§24.8). Colección sin ejecutar.

## 24. Hito Wazuh real (2026-11-13; código `358a13c`, pruebas `0daa50c`)

- **Qué es:** endurecimiento del cliente PULL de §23 para conectarlo al Wazuh del laboratorio (Azure, 4.14.10). Reutiliza `POST /api/integraciones/fuentes/{id}/sondear`. No hay conector nuevo, migración ni DDL.
- **Estado:** IMPLEMENTADO y PROBADO con `SimuladorWazuh`. **Integración extremo a extremo con el Wazuh real: NO EJECUTADA.** No VALIDADO.
- **Informes:** `docs/pruebas/2026-11-13/INFORME_HITO_WAZUH_REAL.md` (fuente de verdad de resultados). Procedimiento PREPARADO, NO EJECUTADO: `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md`.

### 24.1 Cambios en el PULL (`WazuhPullService`, `IngestaRepositorio`)

| Aspecto | Antes (§23) | Ahora (2026-11-13) |
|---|---|---|
| Consulta al Indexer | Sin filtro por agente; el filtro era solo la comprobación en `guardar` | `terms` sobre `agent.id` con los agentes APROBADOS de la fuente. Sin agentes aprobados no se consulta el Indexer. La comprobación en `guardar` (`AGENTE_NO_APROBADO`) se mantiene (D-WZ-02) |
| Campos de la consulta | Orden por `timestamp` e `id` | `exists` sobre `id` y `timestamp`: un documento sin ellos no bloquea la fuente (M2 del auditor) |
| Rango temporal | Sin formato explícito | `range` sobre `timestamp` con `format: epoch_millis` |
| Solape y recuperación | Ventana `[cursor − 10 min, ...]`; el solape retrocedía el cursor | Barrido sobre `[cursor − max(10 min, recuperarHoras), cursor]`. **No mueve el cursor.** Excluye con `must_not` los `id` ya registrados (`identificadoresEnVentana`, máx. 10 000). Máx. 10 páginas; 50 con `recuperarHoras` |
| Avance | `search_after` | `search_after` desde el cursor; el cursor solo avanza (`fijarCursor` por página). Máx. 10 páginas |
| `recuperarHoras` | No existía | Opcional, 1 a 72. Fuera de rango: 400 `PARAMETRO_INVALIDO` con la bandera encendida; con la bandera apagada, 503 `WAZUH_PULL_DESHABILITADO` antes |
| Presupuesto | No existía | 120 s por sondeo (`PRESUPUESTO_MS`); lo que no cabe queda para el siguiente sondeo (M3 del auditor) |
| `hayMas` | Indicaba límite de páginas | Verdadero si se agotó el límite (páginas o presupuesto) con la última página llena. Puede ser falso positivo si la última página coincide con el final (B7) |
| Auditoría `WAZUH_SONDEO` | `PAGINAS`, `NUEVAS`, `DUPLICADAS`, `RECHAZADAS`, `APROBADOS`, `AGENTES` | Añade `RECUPERADAS`, `HAY_MAS` y `RECUPERAR_HORAS` (si se pidió). Los rechazos de destino y de credencial registran el actor (`WAZUH_DESTINO_RECHAZADO`, `WAZUH_CREDENCIAL_RECHAZADA`) |
| Respuesta `SondeoResponse` | Conteos y `hayMas` | Añade `recuperadas` (señales nuevas halladas por el solape o la recuperación) |

### 24.2 Destino administrado con IP fijada (D-WZ-01; `DestinoSaliente`, `WazuhPullConfig`)

- Formato de `INCIDESEC_SALIENTES_CONFIABLES`: `host:puerto` o `host:puerto=ip`. Con `=ip` no hay consulta DNS: `ClienteHttpsFijado` conecta a esa IP y verifica el certificado contra el nombre.
- Solo la IP exacta declarada puede ser CGNAT 100.64/10. Otra IP de ese rango sigue rechazada (`DESTINO_INTERNO`).
- Ni con IP fijada se admiten loopback, `any`, link-local, metadatos, multicast, `0.0.0.0`, `::1` ni rangos reservados o de documentación.
- Configuración estricta: `=` sin IP válida, octal, valor vacío o duplicados impiden crear el bean al arrancar (`IllegalStateException`).
- Motivación: el laboratorio usa Tailscale (CGNAT). **No es un requisito del producto** (`PROCEDIMIENTO_WAZUH_REAL_AZURE.md` §E).

### 24.3 Diagnóstico de fallos (D-WZ-04)

El usuario recibe 502 `WAZUH_NO_DISPONIBLE` con un texto genérico. El código fino se guarda solo en la auditoría (`WAZUH_SONDEO_FALLIDO`, campo `despues`), sin URL, IP ni credenciales. Un fallo del Manager solo deja `FALLIDO` en el estado de agentes.

| Código en auditoría | Causa probable | Acción (procedimiento §B) |
|---|---|---|
| `INDEXER:CONEXION_RECHAZADA` | El Indexer no escucha en esa interfaz, o un cortafuegos lo rechaza | B2 |
| `INDEXER:SIN_RUTA` o `TIEMPO_AGOTADO` | Tailscale caído, ACL o NSG | Revisar conectividad (A.4) |
| `INDEXER:TLS_CA_NO_CONFIABLE` | La CA del certificado no está en el truststore | B4 |
| `INDEXER:TLS_NOMBRE_NO_COINCIDE` | El certificado no contiene `wazuh.incidesec.internal` | B1 |
| `INDEXER:TLS_CERTIFICADO_VENCIDO` | Certificado vencido o aún no vigente | Reemitir (B1) |
| `INDEXER:TLS_NO_VERIFICADO` | Error TLS no clasificado | POR VERIFICAR: la clasificación depende de textos de excepciones del JDK 21 (B6) |
| `INDEXER:HTTP_401` o `HTTP_403` | Usuario o permisos del Indexer | B3 |
| `INDEXER:RESPUESTA_INVALIDA` | El contrato no coincide (p. ej. `sort` distinto) | A.3 |
| `MANAGER:...` | Igual para el Manager API; el sondeo de alertas continúa | B1 a B3 |
| `CREDENCIAL_NO_DISPONIBLE` (409, al usuario) | Variable ausente, o organización o destino distintos | B4 |
| `DESTINO_NO_PERMITIDO` (409, al usuario) | La URL no coincide con `INCIDESEC_SALIENTES_CONFIABLES` | B4 o B5 |

Los dos últimos códigos sí llegan al usuario, porque son errores de configuración y no de red.

### 24.4 `GET /api/integraciones/fuentes/capacidades`

- Permiso `FUENTES_LEER`. Responde `200 {"wazuhPullHabilitado": boolean}`; sin el permiso, 403. No contiene datos de fuentes.
- La interfaz lo usa para ocultar el botón de consulta y mostrar el aviso con la bandera apagada. Revela la bandera a quien tiene `FUENTES_LEER` (B8 del informe, aceptado).

### 24.5 Frontend (`frontend/src/features/fuentes/`)

- Botones «Consultar ahora» (POST `sondear`) y «Recuperar 24 h» (POST `sondear?recuperarHoras=24`), solo en fuentes WAZUH en modo PULL activas y con la bandera encendida.
- Aviso «Consulta no disponible en este servidor» cuando la bandera está apagada, visible también para quien solo lee.
- Una sola petición mientras corre. Conteos traducidos. Aviso «Quedan alertas por leer» cuando `hayMas`. Un 502 se muestra como error, sin éxito falso.
- Formulario WAZUH: `indice`, `managerUrl` y `managerReferencia` (referencia `env:...`, nunca el secreto). `verificarTls` ya no se ofrece: el backend siempre verifica TLS (`types.ts`). Queda la etiqueta `verificarTls` en `i18n/locales/es.ts` y `en.ts`; POR VERIFICAR si quedó sin uso.
- i18n: `es.ts` es la base; `en.ts` está tipado por ella. Sin texto fuera de `i18n/locales`.

### 24.6 Pruebas (2026-11-13)

| Prueba | Resultado | Nota |
|---|---|---|
| `mvn -B -ntp test` | 342/342, 0 fallos | Unitarias |
| `WazuhNormalizadorTest` | 16 | Incluye estructura sintética de las reglas 62107, 62130, 62154 y 60110 y fechas con `+0000`, `+00:00`, `Z`, `-0400` y `-04:00` |
| `DestinoSalienteTest` | 12 | Incluye IP fijada sin DNS, CGNAT solo para la dirección exacta y configuración estricta |
| `ClienteHttpsFijadoTest` | 6 | Códigos TLS y de conexión; hoja firmada por CA propia, como Wazuh |
| `WazuhPullIT` (`Incidesec_test` y simulador HTTPS) | 8/8 | Paginación, incremental, deduplicación, solape, recuperación, filtro por agentes, Indexer que ignora el filtro, presupuesto, 1 050 alertas pendientes, aislamiento, 409, 502, 503 y `GET /capacidades` |
| `FuentesIT` / `AgentesIT` | 7/7 / 6/6 | Regresión |
| `mvn -B -ntp verify -Pintegracion` | 387 ejecutadas, 384 aprobadas, **3 fallos** | Fallos intermitentes ajenos al hito: `AuthIT` (2) y `SenalesIT` (1). Ver `ESTADO_ACTUAL.md` §0.WZ. **Superado el 2026-11-13:** 392/392 y causa en la prueba (`39ff396`; §25 y `ESTADO_ACTUAL.md` §0.MO) |
| `probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO | Código 0; 401 en endpoints protegidos |
| Vitest `features/fuentes` / total | 10/10 / 315/315 | `tsc -b`, `lint` y `build` sin errores |
| Wazuh real (R1 a R11) | R1 y R2 FALLIDAS; R3 a R11 NO EJECUTADAS | Ver el informe §4 |

### 24.7 Limitaciones y pendientes

- **Abiertos:** A1 **RESUELTO en IncideSec** (2026-11-13, §25; no en Wazuh: la DLS por organización sigue DISEÑADA y pendiente de autorización); A2 parcial (matiz del timestamp POR VERIFICAR); B1, B2, B3, B6 y B7 del informe §6; M7/B15 (permiso de sondeo, decisión del estudiante).
- **Resueltos:** A1 en IncideSec (§25); B10 solo con IP fijada; B12; B13 con documentos sintéticos (sin capturas reales).
- **Contrato real POR VERIFICAR:** `sort` del Indexer como `[long, string]` (procedimiento A.3); `agents_list`, `select` y valores de `status` del Manager; duración del token (900 s por defecto según la documentación).
- **Identidad TLS:** el certificado actual no verifica el nombre del laboratorio. La propuesta `wazuh.incidesec.internal` es D-WZ-05 y requiere autorización.
- **Lo que NO debe afirmarse:** que IncideSec ya lee alertas del Wazuh real; que el Indexer del laboratorio es accesible (9200 rechazado); que los agentes generan señales en IncideSec; que la API real coincide con el simulador.

### 24.8 Postman y permisos

- Carpeta `8n. Wazuh PULL a pedido`: 2 peticiones previas más 3 nuevas (capacidades, sondeo con `recuperarHoras=24`, `recuperarHoras=73`). Total de la colección: 286 antes y 289 después (recuento de `request` con Node); 290 tras la petición de agente no asignado (§25.5, 2026-11-13). **NO ejecutada** con Postman ni Newman. Hay que reimportar la colección. Detalle en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.18.
- Permisos: los ADMIN de Laboratorio A y B ya tienen `FUENTES_*`, `AGENTES_*`, `SENALES_*` e `IA_*` según la consulta de solo lectura del 2026-11-13. El origen no está determinado. No hace falta ejecutar `conceder_permisos_integraciones_lab.sql` para este hito.

---

## 25. Multiempresa: asignación de agentes Wazuh (A1; 2026-11-13; commits locales `9120e93` y `7791907`)

- **Qué es:** un Wazuh compartido puede servir a varias organizaciones de IncideSec. Antes, el ADMIN de una organización podía solicitar y aprobar el id de un agente de otra. Ahora la pertenencia la asigna el operador de la plataforma y se exige en tres puntos: solicitar, aprobar y sondear. Sin DDL ni migración.
- **Estado:** IMPLEMENTADO y PROBADO con simulador HTTPS. **Wazuh real: NO EJECUTADO.** La DLS por organización en Wazuh es DISEÑADA. Diseño completo: `docs/arquitectura/MULTIEMPRESA_WAZUH.md` (fuente de verdad del diseño). Informe: `docs/pruebas/2026-11-13/INFORME_HITO_MULTIEMPRESA.md`. Decisiones: D-WZ-06 y D-WZ-07 en `docs/estado/DECISIONES_TECNICAS.md`.

### 25.1 Archivos y piezas

| Clase o archivo | Pieza | Función |
|---|---|---|
| `integraciones/servicio/AsignacionesWazuh` | constructor; `instancia(url)`; `asignado`; `asignados` | Parsea `uuid-org@host:puerto=001,002`; normaliza la instancia (minúsculas, sin punto final, 443 por defecto); decide si un agente está asignado a una organización |
| `integraciones/config/WazuhPullConfig` | `asignacionesWazuh(...)` | Crea el bean desde `incidesec.integraciones.wazuh.asignaciones` |
| `agentes/servicio/AgenteService` | `exigirAsignado`, llamado desde `solicitar` y `aprobar` | 409 `AGENTE_NO_ASIGNADO` y auditoría `AGENTE_NO_ASIGNADO_RECHAZADO` |
| `agentes/repositorio/AgenteRepositorio` | `bloquearIdentidad`; `endpointsVigentes` | `pg_advisory_xact_lock` por identidad hasta el commit; detección de duplicados en la misma instancia |
| `integraciones/servicio/WazuhPullService` | `sondear` (filtro por asignación) | Importa solo lo APROBADO y asignado para la instancia; cuenta `SIN_ASIGNAR:n` en la auditoría `WAZUH_SONDEO` |
| `application.properties` | `incidesec.integraciones.wazuh.asignaciones=${INCIDESEC_WAZUH_ASIGNACIONES:}` | Variable de entorno; vacía = ningún agente asignado |

### 25.2 Reglas y respuestas

- **Solicitar con `wazuhAgentId` y aprobar** (`POST /api/integraciones/agentes-wazuh` y `POST .../{id}/aprobar`): 409 `AGENTE_NO_ASIGNADO` si la identidad (instancia + id) no está asignada a la organización. El mensaje es genérico: no revela si el agente existe ni a quién pertenece. Si la identidad ya está vigente en otra fuente de la misma organización, el motivo auditado es `DUPLICADO_EN_INSTANCIA`.
- **Aprobar exige reautenticación antes** de la comprobación de asignación: con `passwordActual` incorrecto responde 403 y no llega a `exigirAsignado`.
- **Solicitar sin `wazuhAgentId`** se permite (no hay identidad que comprobar). La asignación se exige al aprobar, cuando se indica el id.
- **Fuente sin endpoint:** no tiene instancia, así que no hay asignación que comprobar. Se puede registrar, pero el sondeo no importa nada de ella.
- **Sondeo:** solo se consulta e importa lo APROBADO y asignado para esa instancia. Un registro APROBADO heredado o insertado por SQL, sin asignación, no importa nada. Un agente revocado deja de importarse en el sondeo siguiente.
- **Auditoría:** `AGENTE_NO_ASIGNADO_RECHAZADO` se registra en una transacción propia, con el actor, para que el rechazo quede aunque la operación se revierta.

### 25.3 Configuración

- `INCIDESEC_WAZUH_ASIGNACIONES`: vacía por defecto. Entradas separadas por coma, con el formato `uuid-org@host:puerto=001,002`. La instancia es el `host:puerto` del endpoint de la fuente.
- Si una identidad de una instancia aparece en dos organizaciones, o una entrada está mal formada, el arranque aborta (`IllegalStateException`).
- Tras cambiarla, reiniciar el backend. No contiene secretos.

### 25.4 Pruebas

| Prueba | Resultado | Nota |
|---|---|---|
| `MultiempresaWazuhIT` | 5/5 | Simulador HTTPS de un Wazuh compartido; A = BRIANPC (`001`), B = BRIAN (`002`) |
| `AsignacionesWazuhTest` | 2/2 | Normalización, mismo id en dos instancias, otro puerto, configuración contradictoria o mal formada, configuración vacía |
| Prueba de mutación | falla 3/3 sin `pg_advisory_xact_lock` | Se restauró el código |
| `mvn -B -ntp verify -Pintegracion` (HEAD `7791907`) | 392/392 | Incluye `MultiempresaWazuhIT`; ver `docs/estado/ESTADO_ACTUAL.md` §0.MO |
| Wazuh real | NO EJECUTADO | Ver `PLAN_TRABAJO_PENDIENTE.md` §0.MO |

### 25.5 Postman

- Carpeta «Agentes Wazuh»: nueva petición «Aprobar agente no asignado por el operador (409 AGENTE_NO_ASIGNADO)», que aprueba el `002` desde la organización A. La colección pasa de 289 a 290 peticiones. No ejecutada con Newman. Precondiciones y discrepancias en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.12.

### 25.6 Límites

- Quien tiene una credencial de Indexer que lee todo el índice puede consultar Wazuh fuera de IncideSec. La defensa en Wazuh es la DLS por organización (diseñada, no aplicada).
- La asignación es configuración de plataforma. Se reemplazará por una tabla del SUPERADMIN con auditoría de alta, cambio y baja cuando se autorice V6 (`MULTIEMPRESA_WAZUH.md` §5).
- El bloqueo es de BD y sirve con varias réplicas. La configuración de asignaciones debe ser idéntica en cada réplica (POR VERIFICAR: no hay prueba con varias réplicas).
- El `MarcaTiempo` del orden de auditoría (`39ff396`) es monótono solo dentro de una JVM; no es parte de A1.

## 26. Asistentes de verificación: Wazuh y gateway de correo (consolidación, 2026-11-13; SIN COMMIT)

- **Estado:** IMPLEMENTADO y PROBADO con simulador de Wazuh y DNS simulado. **Wazuh real y gateway real: NO EJECUTADOS.** Diseño y decisiones: `docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` (D-WZ-10, D-WZ-11, D-GW-01, D-PROD-02). Informe: `docs/pruebas/2026-11-13/INFORME_HITO_CONSOLIDACION.md`.

### 26.1 Endpoints

| Método y ruta | Permiso | Respuesta | Notas |
|---|---|---|---|
| `POST /api/integraciones/fuentes/{id}/wazuh/verificar` | `FUENTES_GESTIONAR` | 200 con `pasos`, `instancia`, `versionIndexer`, `versionManager`, `modalidad`, `vinculacion`, `agentes` (solo incorporables), `agentesNoAutorizados` (número) | 503 `WAZUH_PULL_DESHABILITADO` con el PULL apagado; 404 fuente ajena; 403 sin permiso |
| `POST /api/integraciones/fuentes/{id}/correo/verificar` | `FUENTES_GESTIONAR` | 200 con `dominio`, `gatewayHost`, `registrosMx`, `pasos`, `ultimoEvento`, `eventosRecientes`, `horasVentana` (24), `estado` | 409 `FUENTE_NO_VERIFICABLE` si la fuente no es CORREO; 404 fuente ajena; 403 sin permiso |

Ambos son de solo lectura respecto de Wazuh, del DNS y del gateway. Escriben solo en `eventos_auditoria` (`WAZUH_VERIFICACION` y `GATEWAY_VERIFICACION`) y, en el caso de Wazuh, en `configuracion.verificacion` de la propia fuente.

### 26.2 Clases

| Clase | Pieza | Función |
|---|---|---|
| `integraciones/web/FuenteController` | `verificarWazuh`, `verificarGateway` | Delegan en los servicios; `@PreAuthorize` `FUENTES_GESTIONAR` |
| `integraciones/servicio/VerificacionWazuhService` | `verificar`, `registrar` | Inspección (`WazuhPullService.inspeccionar`), registro de la prueba bajo bloqueo por instancia, estado de vinculación y filtro de agentes |
| `integraciones/servicio/VinculacionWazuh` | `estado`, `autorizado`, `modalidad` | Estados `SIN_ENDPOINT`, `COMPARTIDA`, `DEDICADA_SIN_VERIFICAR`, `CONFLICTO`, `DEDICADA_SIN_CONFIRMAR`, `DEDICADA_VERIFICADA` |
| `integraciones/servicio/AsignacionesWazuh` | `dedicada`, `asignadaAOtra`, `asignado` | Lee `uuid-org@host:puerto=*` (confirmación) y `=001,002` (asignación por agente) |
| `integraciones/servicio/OperacionesWazuh` | `permitida`, `exigir` | Lista cerrada de 4 operaciones; el resto falla con `OPERACION_NO_PERMITIDA` |
| `integraciones/servicio/ClienteHttpsFijado` | `enviar` | Solo GET y POST; rechaza rutas con `..` y prohibidas |
| `integraciones/servicio/VerificacionGatewayService` | `verificar` | MX por JNDI DNS (`destinoMx`), credencial vigente del colector, fuente activa y eventos de 24 h; deriva el estado |
| `integraciones/servicio/FuenteRepositorio` | `organizacionesVerificadas`, `fijarConfiguracion`, `bloquearInstancia` | Solo ids de otras organizaciones; actualiza la prueba; serializa por instancia |
| `ia/servicio/GuiasIntegracion` | `cargar`, `pertinentes` | Carga `resources/ia/guias-integraciones.json`; máximo 3 guías por pregunta o en la pantalla Fuentes |
| `ia/servicio/ChatService` | `enlaces` | Sustituye cualquier URL no aprobada por «(enlace no verificado)» (D-IA-42) |

### 26.3 Flujo extremo a extremo (Wazuh)

1. El ADMIN (con `FUENTES_GESTIONAR`) pulsa **Verificar conexión** en Fuentes; el frontend hace `POST …/wazuh/verificar`.
2. Con el PULL apagado, responde 503. Con el PULL activo, `WazuhPullService.inspeccionar` ejecuta 9 pasos: `INDEXER_DESTINO`, `INDEXER_CREDENCIAL`, `INDEXER_AUTENTICACION`, `INDEXER_LECTURA` (`_search` con `size:0`), `MANAGER_DESTINO`, `MANAGER_CREDENCIAL`, `MANAGER_AUTENTICACION`, `MANAGER_INFO`, `MANAGER_AGENTES` (hasta 500, sin el `000`). Sin `managerUrl`, el Manager figura como `OMITIDO`.
3. Si el Indexer autenticó, `INDEXER_LECTURA` salió OK, hay `cluster_uuid` y la instancia coincide con el endpoint, la prueba se guarda en `configuracion.verificacion` bajo `pg_advisory_xact_lock`. El cliente nunca puede escribir esa clave; editar la fuente la borra.
4. `VinculacionWazuh.estado` calcula la modalidad. Un `CONFLICTO` se audita como tal, pero el cliente recibe `DEDICADA_SIN_CONFIRMAR` (M-2).
5. La respuesta lista solo los agentes que la organización puede incorporar. La solicitud y la aprobación siguen en Agentes, con reautenticación.

### 26.4 Flujo (gateway)

Pasos en orden: `CONFIGURACION` (dominio y `gatewayHost` válidos), `DNS_MX` (consulta pública; si no hay MX o no apunta al gateway, `SIN_MX` o `MX_NO_APUNTA_AL_GATEWAY`; si el DNS no responde, `DNS_NO_DISPONIBLE`), `CREDENCIAL_COLECTOR`, `FUENTE_ACTIVA` y `EVENTOS` (eventos en las últimas 24 h). El estado se deriva en cada consulta: `PENDIENTE_CONFIGURACION` si falta algo, `DNS_NO_VALIDO`, `ESPERANDO_EVENTOS`, `OPERATIVO` o `DEGRADADO`. **No se guarda** y no hay acciones remotas (D-GW-01).

### 26.5 Seguridad

- Permiso `FUENTES_GESTIONAR` en el servidor; la organización sale de la sesión; una fuente ajena responde 404.
- `OperacionesWazuh`: lista cerrada. `/agents` solo admite `select`, `limit` y hasta 100 ids; el índice solo puede ser `wazuh-alerts-*` (también al guardar la fuente).
- Ningún secreto en respuestas, auditoría ni logs. El texto remoto se limpia de caracteres de control y de formato.
- Códigos de diagnóstico TLS y de conexión solo en auditoría (D-WZ-04).
- Nexo: guías aprobadas, sin herramientas de escritura, sin peticiones de secretos; enlaces solo de dominios aprobados.

### 26.6 Pruebas (2026-11-13)

| Prueba | Resultado |
|---|---|
| `ConsolidacionIntegracionesTest` | 4 (operaciones de solo lectura, modalidad dedicada, configuración del asistente, asignación contradictoria) |
| `VerificacionWazuhIT` | 7/7 |
| `VerificacionGatewayIT` | 2/2 |
| `VerificacionGatewayServiceTest` | 3 |
| `GuiasIntegracionTest` | 4 |
| `fuentes.test.tsx` | +3 (Vitest total 318/318) |

Regresión: unitarias 357/357; integración 400/401 (un fallo intermitente de `ChatEnVivoRealIT`, no relacionado con este módulo, causa no explicada; ver `docs/estado/ESTADO_ACTUAL.md` §0.CONS).

### 26.7 Postman

Carpeta `8o. Asistente de verificacion de fuentes` (2 peticiones) en `backend/postman/IncideSec.postman_collection.json`, con la variable `fuenteCorreoId` (vacía, a rellenar a mano). Preparada, NO EJECUTADA con Newman. Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.19.

### 26.8 Límites

- Quien tiene una credencial válida prueba acceso, no propiedad; la confirmación del operador es la barrera (D-WZ-11).
- Un Wazuh compartido sin DLS en el Indexer no aísla a las organizaciones en el origen.
- Con V7 pendiente, la credencial sigue viniendo de una variable de entorno del operador (`env:INCIDESEC_WAZUH_CRED_*`).
- `MarcaTiempo` no garantiza orden con varias réplicas.

## 27. Precongelación: credenciales salientes V7 y confirmación de instalaciones Wazuh dedicadas (2026-11-13; commits `5eced53` y `a47d9e2`)

**Estado:** IMPLEMENTADO y ENSAYADO en base temporal desechable. V7 y V6 NO están aplicadas en `Incidesec_test`. Documento de referencia: `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md`. Informe: `docs/pruebas/2026-11-13/INFORME_HITO_PRECONGELACION.md`.

### 27.1 Archivos y piezas

- `integraciones/servicio/CifradoCredenciales`: AES-256-GCM de la JCA; datos asociados `organizacion|fuente|proposito|instancia|version`; versión de clave `v<n>:<12 hex>`; `toString` enmascarado.
- `integraciones/servicio/CredencialSalienteService`: registrar (rota la ACTIVA del mismo propósito), revocar con reautenticación, buscar para el PULL y recifrar pendientes. `recifrarPendientes` es un procedimiento del operador, sin endpoint.
- `integraciones/repositorio/CredencialSalienteRepositorio`: record `Metadatos` (sin secreto).
- `integraciones/servicio/WazuhPullService` y `WazuhPullConfig`: el PULL prefiere V7.
- `integraciones/servicio/FuenteService`: `activar` acepta la credencial V7 activa del Indexer; quita `verificacion` y `confirmacion` del JSON del cliente (línea 136) y `confirmadaPor` de las respuestas (línea 146).
- `integraciones/servicio/VinculacionWazuh`: `DEDICADA_VERIFICADA` también con confirmación.
- `integraciones/web/FuenteController` (3 endpoints) y `integraciones/web/dto/FuentesDtos` (`CredencialSalienteRequest`, `ReautenticacionRequest`).
- `plataforma/servicio/PlataformaWazuhService` y `plataforma/web/PlataformaWazuhController` (4 endpoints).
- Frontend: `features/fuentes/components/CredencialesDialog.tsx`; `features/plataforma/components/DedicadasWazuh.tsx`.
- SQL (no aplicado): `backend/sql/propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql` y su `_ROLLBACK`.

### 27.2 Endpoints

| Método y ruta | Permiso o acceso | Respuesta |
|---|---|---|
| `GET /api/integraciones/fuentes/{id}/credenciales-salientes` | `FUENTES_LEER` | Lista de metadatos |
| `POST /api/integraciones/fuentes/{id}/credenciales-salientes` `{proposito, usuario, secreto, passwordActual}` | `FUENTES_GESTIONAR` y reautenticación | Lista de metadatos; 503 `CREDENCIALES_SALIENTES_NO_DISPONIBLE` sin clave maestra |
| `POST /api/integraciones/fuentes/{id}/credenciales-salientes/{proposito}/revocar` `{passwordActual}` | `FUENTES_GESTIONAR` y reautenticación | Lista de metadatos (REVOCADA) |
| `GET /api/plataforma/wazuh/dedicadas` | Sesión SUPERADMIN (V6) | Lista de metadatos técnicos |
| `POST /api/plataforma/wazuh/fuentes/{id}/confirmar` `{instancia, clusterUuid}` | SUPERADMIN | 204; 409 `PRUEBA_CAMBIADA` o `INSTANCIA_COMPARTIDA` |
| `POST /api/plataforma/wazuh/fuentes/{id}/retirar` | SUPERADMIN | 204; 404 sin confirmación |
| `POST /api/plataforma/wazuh/fuentes/{id}/descartar-acceso` | SUPERADMIN | 204; 409 `FUENTE_ACTIVA`; 404 sin prueba |

Las respuestas de credenciales solo contienen metadatos. El secreto se recibe, se cifra y no vuelve a salir.

### 27.3 Reglas de negocio

- V7: una sola credencial ACTIVA por fuente y propósito (`INDEXER` o `MANAGER`). Registrar otra revoca la anterior en la misma transacción. La fuente debe ser WAZUH y de la misma organización (fuente ajena: 404).
- PULL: si la fuente tiene una credencial V7 del propósito, en cualquier estado, no vuelve a la referencia `env:` del operador (corrección A5). Cambiar el destino de la fuente invalida sus credenciales V7.
- 6A: confirmar exige la misma instancia y el mismo `cluster_uuid` que la prueba vigente, y que ninguna otra organización tenga acceso o confirmación. Retirar quita la confirmación. Sin transferencias silenciosas (D-PLAT-04).
- 6B: desactivar una fuente NO borra su prueba de acceso. Solo el SUPERADMIN la descarta, con la fuente inactiva y con auditoría (D-PLAT-05).
- Auditoría: `eventos_plataforma` con `WAZUH_DEDICADA_CONFIRMADA`, `WAZUH_DEDICADA_RETIRADA` y `WAZUH_ACCESO_DESCARTADO`. La organización no ve `confirmadaPor`.

### 27.4 Pruebas (2026-11-13)

- Unitarias: `CifradoCredencialesTest` (nonce distinto por cifrado, datos asociados cruzados ilegibles, destino cambiado ilegible, clave inválida aborta; la columna Prueba de `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` §5 detalla los casos). Regresión unitaria: 363/363.
- Temporal: `PrecongelacionBdTemporalIT` 2/2 y `PlataformaBdTemporalIT` 5/5 en base temporal (`backend/scripts/ensayo-v6-v7.ps1`), en dos aplicaciones.
- Integración afectada tras las correcciones: 91/91 (`FuentesIT`, `VerificacionWazuhIT`, `VerificacionGatewayIT`, `WazuhPullIT`, `MultiempresaWazuhIT`, `AgentesIT`, `ChatIT`, `AuthIT`).
- Frontend: Vitest 319/319 (incluye `fuentes.test.tsx`).
- NO EJECUTADO: Wazuh real, E2E de plataforma con HTTP real, Newman sobre la carpeta `8p`.

### 27.5 Postman

Carpeta `8p` (7 peticiones: 3 de credenciales y 4 de plataforma). La colección pasa de 292 a 299 peticiones. Variables vacías: `credUsuario`, `credSecreto`, `wazuhInstancia`, `wazuhClusterUuid`. No hay secretos. Una colección importada antes debe reimportarse. Detalle en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.20.

### 27.6 Límites y riesgos

- V6 y V7 no están aplicadas. `scripts/iniciar.ps1` todavía no carga la clave maestra V7 desde DPAPI (pendiente).
- Sin Wazuh real ni gateway real: VM de Azure apagada.
- La confirmación es una decisión de confianza: si se confirma por error, la organización ve toda la instancia (`docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md` §9).
- Registrados sin cambio: DoS por `cluster_uuid` ajeno (falla cerrada); sin reautenticación en acciones de plataforma (la sesión exige TOTP); editar una fuente borra la confirmación sin evento de plataforma; el secreto viaja como `String` y queda en el heap de la JVM hasta el recolector.
- `verificaciones_dominio` está solo diseñada: ningún código la usa.
