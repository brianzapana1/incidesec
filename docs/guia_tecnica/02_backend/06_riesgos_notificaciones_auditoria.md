# 06. Riesgos, notificaciones y auditoría de operaciones

Paquetes: `backend/src/main/java/com/incidesec/backend/riesgos/`, `.../notificaciones/` y, para auditoría, `.../seguridad/` (`servicio/AuditoriaService`, `servicio/AuditoriaConsultaService`, `entidad/EventoAuditoria`, `repositorio/EventoAuditoriaRepository`).
Relacionados: [índice](../00_INDICE.md) · [arquitectura](../01_ARQUITECTURA_GENERAL.md) · [incidentes y evidencias](05_incidentes_evidencias_acciones.md) · [seguridad](../04_SEGURIDAD.md) · [base de datos](../05_BASE_DE_DATOS.md) · [Wazuh](../06_WAZUH.md) · [transversal](../10_RIESGOS_INCIDENTES_NOTIFICACIONES.md) · [frontend](../03_FRONTEND.md).

## 1. Propósito

- **Riesgos**: evaluar el riesgo de un incidente (probabilidad × impacto, escala 1 a 5) y mostrar la matriz 5×5. El nivel oficial lo determina el backend con el modelo vigente guardado en PostgreSQL.
- **Notificaciones**: avisar a las personas que deben revisar señales relevantes (campana interna y correo urgente opcional).
- **Auditoría**: dejar constancia inmodificable de las operaciones.

## 2. Arquitectura

Capas habituales (`web`, `servicio`, `repositorio`). Particularidad: `riesgos` y `notificaciones` usan `JdbcTemplate` (SQL explícito, claves compuestas y JSONB) en lugar de entidades JPA; por eso no tienen paquete `entidad`.

## 3. Estructura de carpetas

```
riesgos/         repositorio/RiesgoRepositorio.java · servicio/RiesgoService.java
                 web/RiesgoController.java · web/dto/RiesgoDtos.java
notificaciones/  repositorio/NotificacionRepositorio.java
                 servicio/NotificacionService.java, GeneradorNotificaciones.java, CorreoAvisos.java
                 web/NotificacionController.java · web/dto/NotificacionDtos.java
seguridad/       servicio/AuditoriaService.java, AuditoriaConsultaService.java
                 entidad/EventoAuditoria.java · repositorio/EventoAuditoriaRepository.java
```

## 4. Archivos relevantes (ficha por clase)

### 4.1 `RiesgoController`
- **Archivo**: `riesgos/web/RiesgoController.java`, base `/api/riesgos`.
- **Métodos**: `modelo` (GET `/modelo`), `matriz` (GET `/matriz`), `porNivel` (GET `/incidentes?nivel=`; exige `RIESGOS_LEER` e `INCIDENTES_LEER`), `evaluar` (POST `/incidentes/{id}/evaluaciones`, 201, `RIESGOS_EVALUAR`), `vigente` (GET `/incidentes/{id}/evaluacion-vigente`), `historial` (GET `/incidentes/{id}/evaluaciones`).
- **Seguridad**: `@PreAuthorize` por método; `RIESGOS_LEER` para lectura.
- **Dependencias**: `RiesgoService`. **Pruebas**: `RiesgosIT.sinTokenDa401YSinPermisoDa403`, `consultaPorNivelExigeRiesgosLeerEIncidentesLeer`.
- **Estado**: implementado y con pruebas de integración.

### 4.2 `RiesgoDtos`
`EvaluarRequest(probabilidad @Min(1) @Max(5), impacto @Min(1) @Max(5), justificacion @NotBlank ≤4000 sin NUL)`; respuestas `ModeloResponse`, `CeldaResponse(probabilidad, impacto, valor, nivel, prioridad)`, `MatrizResponse`, `EvaluacionResponse`, `IncidenteRiesgoResumen`. El cliente no envía nivel ni valor.

### 4.3 `RiesgoService`
- **Archivo**: `riesgos/servicio/RiesgoService.java`
- **Responsabilidad**: evaluación de riesgo (RF-07) y matriz 5×5 (RF-08). **El nivel nunca se calcula en Java**: sale de `matriz_riesgo_celdas` del modelo vigente. Java calcula solo `R = P × I` y lo contrasta con el `valor` de la celda; si no coincide, 409 `MODELO_INCOHERENTE`.
- **Métodos relevantes**:
  - `evaluar`: valida justificación no vacía; `bloquearIncidente` (`SELECT ... FOR UPDATE`) serializa evaluaciones concurrentes; `modeloVigenteDe(org)` (409 `MODELO_AMBIGUO` si hay más de un modelo vigente, 409 `MODELO_NO_CONFIGURADO` si ninguno); busca la celda `(p, i)` (409 `MODELO_INCOMPLETO` si falta); inserta con `RiesgoRepositorio.insertar`; audita `RIESGO_EVALUADO`.
  - `matriz`/`modeloVigente`: devuelven el modelo y exactamente 25 celdas (`CELDAS_ESPERADAS`); otro número da 409 y no se completa ni se inventa.
  - `vigente`: la evaluación más reciente; 404 `NO_EVALUADO` si no hay.
  - `historial` y `porNivel`: `Isolation.REPEATABLE_READ` para que lista y total salgan de la misma instantánea; nivel válido `BAJO|MEDIO|ALTO|CRITICO` (si no, 400 `FILTRO_INVALIDO`); página máxima 100.
- **Persistencia**: `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo`, `eventos_auditoria`.
- **Pruebas**: `RiesgoServiceTest` (14 casos: `usaPuntuacionPxIYElNivelDeLaCeldaDelModelo`, `limitesUnoYCincoSonValidos`, `celdaFaltanteDa409ModeloIncompleto`, `masDeUnModeloVigenteDa409Ambiguo`, `celdaConValorIncoherenteSeRechaza`, etc.), `RiesgosIT.elNivelSaleDeLaBDNoDeJava`, `reevaluarConservaElHistorialYLaVigenteEsLaUltima`.
- **Estado**: implementado y probado (unit + IT).

### 4.4 `RiesgoRepositorio`
JDBC. `modeloVigente` (`vigente` = true, más reciente), `celdas`, `celda`, `incidenteExiste`, `bloquearIncidente`, `contarModelosVigentes`, `insertar` (`evaluada_at = clock_timestamp()` para que el orden siga el orden de commit), `porId`, `vigenteDe` (`ORDER BY evaluada_at DESC, id LIMIT 1`), `historial`, `contarHistorial`, `porNivel` (JOIN LATERAL con la última evaluación de cada incidente) y `contarPorNivel`. Toda consulta lleva `organizacion_id`. La tabla `evaluaciones_riesgo` es append-only por trigger, por eso solo hay `INSERT`.

### 4.5 Modelos de riesgo aprobados y no aprobados
- El backend **no** tiene una columna ni una bandera "aprobado" en `modelos_riesgo` (V1, tabla de la línea 249: `codigo`, `version_modelo`, `descripcion`, criterios JSONB, `vigente`, `vigente_desde`). "Vigente" solo significa el modelo que el servicio usa; no certifica aprobación académica.
- Regla del proyecto (CLAUDE.md): los modelos no aprobados no se presentan como aprobados en la interfaz. La implementación está en el frontend: la nota `officialNote` de `frontend/src/i18n/locales/es.ts` (línea 395) dice "El nivel oficial lo calcula el servidor con el modelo vigente ({{code}}, versión {{version}}). Los criterios definitivos están sujetos a aprobación académica: ningún modelo se presenta aquí como aprobado." La prueba `frontend/src/features/riesgos/riesgos.test.tsx` (línea 84) comprueba esa leyenda.
- El cálculo oficial lo hace el backend; la interfaz no calcula riesgo propio (`frontend/src/features/riesgos/utils/riesgo.ts` y componentes solo presentan).

### 4.6 `NotificacionController`
- **Archivo**: `notificaciones/web/NotificacionController.java`, base `/api/notificaciones`.
- **Métodos**: `listar` (GET, filtros `soloNoLeidas`, `pagina`, `tamano`), `conteo` (GET `/conteo`), `leer` (POST `/{id}/leer`, 204), `leerTodas` (POST `/leer-todas`).
- **Seguridad**: sin permiso propio; exige sesión (regla global de `SecurityConfig` para `/api`). Cada usuario solo ve las suyas: el controlador extrae los permisos `PERM_*` de la autenticación y el servicio los usa como lista blanca. Ningún endpoint recibe `organizacionId` ni `usuarioId`.
- **Pruebas**: `NotificacionesIT.sinSesionEs401`, `quienPierdeElPermisoDeLaEntidadDejaDeVerElAvisoYLeerTodasSoloTocaLasPropias`.

### 4.7 `NotificacionService`
- **Responsabilidad**: lectura y marcado de notificaciones internas; ejecución de la regla generadora `SENAL_RELEVANTE`.
- **Métodos**: `listar` (tamaño máximo 50, página ≤ 1000), `conteo`, `leer` (idempotente; 404 si no es propia), `leerTodas`, `generarSenalesRelevantes` (llama a `NotificacionRepositorio.generarSenalesRelevantes` y audita por organización `NOTIFICACIONES_GENERADAS` con `registrarDetalle`).
- **Configuración**: `incidesec.notificaciones.wazuh-nivel-minimo` (1 a 15, por defecto 10; fuera de rango el arranque falla) y `ventana-horas` (acotada de 1 a 168).
- Una notificación nunca crea ni confirma un incidente; no usa IA.
- **Pruebas**: `NotificacionesIT.laReglaAvisaSoloAQuienRevisaSenalesEnLaMismaOrganizacionAgrupaYNoDuplica`.

### 4.8 `NotificacionRepositorio`
JDBC sobre la tabla `notificaciones` (V1 línea 902, sin cambios de esquema). Para el canal `IN_APP`: `PENDIENTE` = sin leer; `ENVIADA` = leída (`enviada_at` = momento de lectura; hay un `shortcut` documentado en el código). Consulta `PROPIAS`: organización y usuario de la sesión, canal `IN_APP`, `contenido->>'permiso' = ANY(permisos)` y, si el aviso es de una señal, que la señal siga `PENDIENTE` y vigente. `generarSenalesRelevantes`: un `INSERT ... SELECT` único e idempotente (`ON CONFLICT (organizacion_id, idempotencia_clave) DO NOTHING`) que agrupa señales Wazuh pendientes por regla, agente y hora (`md5`), y crea un aviso por usuario activo de la misma organización con `SENALES_REVISAR` y `SENALES_LEER`; la prioridad sale del nivel Wazuh (≥15 `CRITICA`, ≥12 `ALTA`, resto `MEDIA`). Para el correo: `encolarCorreos`, `tomarCorreos` (`FOR UPDATE SKIP LOCKED`, recupera lo `PROCESANDO` de más de 10 minutos), `destinatario` (revalida usuario, organización, permisos y señal al enviar), `cerrarCorreo`, `prohibirBaseDeDesarrollo`.

### 4.9 `GeneradorNotificaciones`
`@Component` condicionado a `incidesec.notificaciones.senales-relevantes=true` (variable `INCIDESEC_NOTIFICACIONES_SENALES`, apagado por defecto). Método `revisar` con `@Scheduled` (`fixedDelay`, `revision-ms` 60000): llama a `NotificacionService.generarSenalesRelevantes`; captura excepciones y reintenta en el siguiente ciclo. Su constructor llama a `prohibirBaseDeDesarrollo()`: no arranca contra `incidesec_dev`. `shortcut` en código: una sola instancia del backend.

### 4.10 `CorreoAvisos`
- **Responsabilidad**: aviso urgente por correo, apagado por defecto (`incidesec.notificaciones.correo=true`, `INCIDESEC_NOTIFICACIONES_CORREO`). Exige el SMTP saliente configurado y un remitente real (salvo captura local de laboratorio).
- **Métodos**: `ciclo` (`@Scheduled`), `encolar`, `despachar` (lote de 20), `enviar`, `cerrar`, `mensaje`, `espera` (espera doble por intento con tope de 60 minutos).
- **Estados de la cola** (filas `canal='EMAIL'`): `PENDIENTE → PROCESANDO → ENVIADA | FALLIDA (reintento hasta max_intentos) | CANCELADA`. Entrega "al menos una vez".
- **Seguridad**: el mensaje no incluye título ni contenido de la alerta, solo la prioridad y un enlace que obliga a iniciar sesión; la URL pública se configura (`incidesec.plataforma.url-publica`), nunca se deriva de la cabecera Host; los códigos de error no incluyen texto del servidor SMTP; se audita el resultado final (`NOTIFICACION_CORREO_ENVIADA|FALLIDA|CANCELADA`) sin dirección ni contenido.
- **Pruebas**: `NotificacionesIT.elCorreoUrgenteSeEncolaUnaVezReintentaRevalidaAlEnviarYNoLlevaContenidoDeLaAlerta`.
- **Estado**: implementado y probado con SMTP simulado; envío real a buzones externos no verificado aquí. Ver [11_DESPLIEGUE_Y_OPERACION.md](../11_DESPLIEGUE_Y_OPERACION.md) y [07_GATEWAY_SMTP.md](../07_GATEWAY_SMTP.md) para el contexto de correo.

### 4.11 `NotificacionDtos`
`Notificacion(id, tipo, subtipo, prioridad, titulo, equipo, enlace, leida, creadaAt, leidaAt)` y `Conteo(noLeidas)`. La `prioridad` es de revisión técnica de la fuente, no riesgo de negocio ni clasificación de IA.

## 5. Auditoría de operaciones

### 5.1 Dónde se audita
Tabla `eventos_auditoria` (V1, línea 351): `id`, `organizacion_id`, `actor_id`, `accion`, `entidad`, `entidad_id`, `antes` JSONB, `despues` JSONB, `creado_at`, `correlacion_id`. Es append-only: el trigger `trg_proteger_auditoria` (función `fn_impedir_modificacion_historial`) rechaza `UPDATE` y `DELETE`. Índices `ix_auditoria_entidad` e `ix_auditoria_correlacion`. Mapeada por `EventoAuditoria` y escrita por `EventoAuditoriaRepository`.

### 5.2 Cómo se audita (`AuditoriaService`)
| Método | Transacción | Uso |
|---|---|---|
| `registrar` | `REQUIRES_NEW`; si falla, solo log `AUDITORIA_NO_PERSISTIDA` y el flujo sigue | eventos de autenticación (un rollback del llamador no borra el evento) |
| `registrarAtomico` | participa en la del llamador; si falla, se revierte todo | operaciones administrativas y de dominio (incidentes, evidencias, riesgos) |
| `registrarDetalle` | del llamador; JSON construido con serializador, valores ≤ 1000 caracteres | notificaciones, descartes con motivo |
| `registrarCambio` | del llamador | cambios de roles y permisos (`ref`, `agregados`, `retirados`) |

El `motivo` de `registrar`/`registrarAtomico` se valida con la expresión `[A-Za-z0-9_,:. -]{1,300}` y se guarda como `{"motivo":"..."}` en `despues`: nunca texto libre del cliente (anti inyección JSON). Prueba: `AuditoriaServiceTest` (`construyeJsonSoloConLiteralesPermitidos`, `rechazaCualquierCosaQuePermitaInyectarJson`).

### 5.3 Eventos de estos dominios (verificados en el código)
`INCIDENTE_CREADO`, `INCIDENTE_ACTUALIZADO`, `INCIDENTE_ESTADO_CAMBIADO`, `INCIDENTE_ASIGNADO`, `INCIDENTE_ACCION_REGISTRADA`, `EVIDENCIA_REGISTRADA`, `EVIDENCIA_DESCARGADA`, `EVIDENCIA_ESTADO_CAMBIADO`, `RIESGO_EVALUADO`, `NOTIFICACIONES_GENERADAS`, `NOTIFICACION_CORREO_ENVIADA/FALLIDA/CANCELADA`. Los eventos de autenticación y administración viven en el módulo `seguridad` ([04_SEGURIDAD.md](../04_SEGURIDAD.md)).

### 5.4 Historial funcional frente a auditoría
Son dos registros distintos: `acciones_seguimiento` es el historial visible del incidente (lo lee quien tiene `INCIDENTES_LEER`; no incluye datos sensibles como nombres de archivo); `eventos_auditoria` es la bitácora de seguridad. `evaluaciones_riesgo` es además su propio historial append-only (`trg_proteger_evaluaciones`).

### 5.5 Consulta
`GET /api/admin/auditoria` (`AdminController.auditoria`, `PERM_AUDITORIA_LEER`) con filtros `accion`, `entidad`, `actorId`, `entidadId`, `desde`, `hasta` y paginación, vía `AuditoriaConsultaService.consultar` → `AuditoriaResponse`. Pruebas relacionadas: `RolesAuditoriaIT`, `AuditoriaBootstrapIT` (paquete `seguridad`).

## 6. Flujo entre clases

### 6.1 Evaluación de riesgo

```mermaid
sequenceDiagram
    participant UI as RiesgoPanel (React)
    participant C as RiesgoController
    participant S as RiesgoService
    participant R as RiesgoRepositorio
    participant A as AuditoriaService
    participant DB as PostgreSQL
    UI->>C: POST /api/riesgos/incidentes/{id}/evaluaciones
    C->>C: RIESGOS_EVALUAR, @Valid EvaluarRequest
    C->>S: evaluar(actor, id, req)
    S->>R: bloquearIncidente (FOR UPDATE)
    S->>R: contarModelosVigentes, modeloVigente
    S->>R: celda(modeloId, p, i)
    R->>DB: SELECT matriz_riesgo_celdas
    S->>S: valor == P x I ?
    S->>R: insertar(...)
    R->>DB: INSERT evaluaciones_riesgo (clock_timestamp)
    S->>A: registrarAtomico RIESGO_EVALUADO
    A->>DB: INSERT eventos_auditoria
    S-->>C: EvaluacionResponse (porId)
```

Cadena exacta: `RiesgoController.evaluar` → `EvaluarRequest` → `RiesgoService.evaluar` → `RiesgoRepositorio` (`bloquearIncidente`, `modeloVigente`, `celda`, `insertar`, `porId`) → tablas `incidentes` (bloqueo), `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo`; `AuditoriaService.registrarAtomico` → `eventos_auditoria`. La FK compuesta `(modelo_id, probabilidad, impacto, valor, nivel)` hacia `matriz_riesgo_celdas` impide en la BD guardar un nivel incoherente con el modelo.

### 6.2 Generación de aviso y lectura

```mermaid
flowchart TD
    G[GeneradorNotificaciones.revisar @Scheduled] --> NS[NotificacionService.generarSenalesRelevantes]
    NS --> NR[NotificacionRepositorio.generarSenalesRelevantes]
    NR --> T[(notificaciones IN_APP)]
    NS --> AU[AuditoriaService.registrarDetalle] --> E[(eventos_auditoria)]
    T --> CA[CorreoAvisos.encolar] --> TE[(notificaciones EMAIL)]
    TE --> CD[CorreoAvisos.despachar] --> SMTP[JavaMailSender]
    UI[Campana React] --> NC[NotificacionController] --> NS2[NotificacionService.listar / leer] --> NR2[NotificacionRepositorio.PROPIAS] --> T
```

Cadena de lectura: `NotificacionController.listar` → `NotificacionService.listar` → `NotificacionRepositorio.listar` → tabla `notificaciones` (más `senales` en el `EXISTS`). Cadena de generación: `GeneradorNotificaciones.revisar` → `NotificacionService.generarSenalesRelevantes` → `NotificacionRepositorio.generarSenalesRelevantes` → `notificaciones` (lee `senales`, `senales_wazuh`, `usuarios`, `usuario_roles`, `roles`, `rol_permisos`, `permisos`, `organizaciones`).

## 7. Flujo de datos

Riesgo: (P, I, justificación) → celda del modelo → fila inmutable con `valor` y `nivel` → DTO. Notificación: señal Wazuh pendiente con nivel ≥ umbral → fila `IN_APP` con JSON (`subtipo`, `prioridad`, `senalId`, `titulo`, `equipo`, `enlace`, `permiso`, `regla`) → DTO `Notificacion` → campana. Auditoría: literal controlado → JSON `{"motivo":...}` → fila inmutable.

## 8. Dependencias

`riesgos`: `JdbcTemplate`, `AuditoriaService`, Jackson (`tools.jackson`) para los criterios JSONB. `notificaciones`: `JdbcTemplate`, `AuditoriaService`, `JavaMailSender`, `MfaMailer` y `SeguridadProperties` (para remitente y captura local), tablas del módulo `senales`/`integraciones` (solo lectura SQL). Auditoría: `PlatformTransactionManager`.

## 9. Validaciones

Riesgo: rangos 1–5, justificación obligatoria y sin NUL, nivel de filtro en lista blanca, modelo único, 25 celdas, `valor = P×I`. Notificaciones: umbral 1–15, ventana 1–168 h, tamaño ≤ 50, prioridades de correo en `CRITICA|ALTA|MEDIA`, URL pública `https://host` o `http://localhost`, remitente real con SMTP real.

## 10. Seguridad

Permisos de riesgos (`RIESGOS_LEER`, `RIESGOS_EVALUAR`); `porNivel` exige además `INCIDENTES_LEER`. Notificaciones: aislamiento por usuario y organización de la sesión, lista blanca de permisos, avisos retirados si la señal ya no está pendiente, correo sin contenido de la alerta. Las tareas automáticas no corren contra `incidesec_dev`. Ver [04_SEGURIDAD.md](../04_SEGURIDAD.md).

## 11. Persistencia

`modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo`, `notificaciones` (cola persistente con índices `ux_notificaciones_idempotencia`, `ix_notificaciones_cola`, `ix_notificaciones_destino`), `eventos_auditoria`. Detalle: [05_BASE_DE_DATOS.md](../05_BASE_DE_DATOS.md).

## 12. Pruebas

Unitarias: `RiesgoServiceTest`, `AuditoriaServiceTest`. Integración: `RiesgosIT` (19 métodos de prueba), `NotificacionesIT`, `RolesAuditoriaIT`, `AuditoriaBootstrapIT`. Frontend: `frontend/src/features/riesgos/riesgos.test.tsx`, `frontend/src/features/notificaciones/notificaciones.test.tsx`. No hay prueba unitaria `*Test` para `NotificacionService` ni `CorreoAvisos`: se cubren solo por `NotificacionesIT`. No se reejecutó ninguna prueba para este documento.

## 13. Estado real

| Elemento | Implementado | Probado | Validado con usuarios |
|---|---|---|---|
| Evaluación y matriz 5×5 | Sí | Sí (unit + IT) | No verificado |
| Criterios de modelo aprobados académicamente | No hay indicador en BD; criterios sujetos a aprobación | n/a | Pendiente |
| Campana de notificaciones | Sí | Sí (IT) | No verificado |
| Regla `SENAL_RELEVANTE` (planificador) | Sí, apagada por defecto | Sí (IT) | No verificado |
| Correo urgente | Sí, apagado por defecto | Sí (IT con SMTP simulado) | Envío real no verificado |
| Auditoría append-only | Sí (trigger) | Sí | n/a |

## 14. Limitaciones

- Una sola regla generadora; los tipos `ASIGNACION`, `RIESGO`, `ESTADO`, `RECORDATORIO` existen en el CHECK de la tabla pero el código solo crea `OTRA`.
- "Leída" reutiliza `estado`/`enviada_at` (atajo documentado en el código).
- `RiesgoRepositorio.celda` carga las 25 celdas y filtra en memoria.
- Sin preferencias de notificación por usuario (el esquema no tiene dónde guardarlas).
- Los planificadores asumen una sola instancia del backend.
- La auditoría `registrar` (autenticación) puede perder el evento si falla la BD (queda solo en log).

## 15. Próximos pasos

Aprobación académica de los criterios del modelo (y, si se decide, un indicador explícito); más reglas de notificación (asignación, cambio de riesgo) con pruebas propias; pruebas unitarias de `NotificacionService`; validación del correo con SMTP real.
