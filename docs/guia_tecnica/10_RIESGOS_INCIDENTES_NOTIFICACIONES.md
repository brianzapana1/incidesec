# 10. Incidentes, riesgos y notificaciones: visión transversal

Resumen de punta a punta (interfaz → API → PostgreSQL → interfaz) de tres dominios. El detalle de clases está en [02_backend/05_incidentes_evidencias_acciones.md](02_backend/05_incidentes_evidencias_acciones.md) y [02_backend/06_riesgos_notificaciones_auditoria.md](02_backend/06_riesgos_notificaciones_auditoria.md); la interfaz, en [03_FRONTEND.md](03_FRONTEND.md). Otros: [índice](00_INDICE.md) · [arquitectura](01_ARQUITECTURA_GENERAL.md) · [seguridad](04_SEGURIDAD.md) · [base de datos](05_BASE_DE_DATOS.md) · [Wazuh](06_WAZUH.md).

## 1. Propósito

Mostrar cómo se conectan el registro de incidentes (con evidencias e historial), la evaluación de riesgo y los avisos, y dónde queda la huella de auditoría en cada paso.

## 2. Arquitectura

```mermaid
flowchart TD
    subgraph Frontend [frontend/src/features]
      I[incidents: pages + api/incidentsApi]
      EV[evidencias: EvidenciasPanel + api]
      RI[riesgos: RiesgoPanel, MatrizRiesgo + api]
      NO[notificaciones: Campana + api]
    end
    I --> IC[IncidenteController]
    EV --> EC[EvidenciaController]
    RI --> RC[RiesgoController]
    NO --> NC[NotificacionController]
    IC --> IS[IncidenteService] --> IR[IncidenteRepository / AccionSeguimientoRepository]
    EC --> ES[EvidenciaService] --> ER[EvidenciaRepository + EvidenciaAlmacen]
    RC --> RS[RiesgoService] --> RR[RiesgoRepositorio JDBC]
    NC --> NS[NotificacionService] --> NR[NotificacionRepositorio JDBC]
    IS & ES & RS & NS --> AU[AuditoriaService]
    IR --> T1[(incidentes, acciones_seguimiento)]
    ER --> T2[(evidencias + disco privado)]
    RR --> T3[(modelos_riesgo, matriz_riesgo_celdas, evaluaciones_riesgo)]
    NR --> T4[(notificaciones)]
    AU --> T5[(eventos_auditoria)]
```

## 3. Estructura de carpetas

Backend: `backend/src/main/java/com/incidesec/backend/{incidentes,evidencias,riesgos,notificaciones}/` más `seguridad/servicio/AuditoriaService`. Frontend: `frontend/src/features/{incidents,evidencias,riesgos,notificaciones}/`. Esquema: `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql`.

## 4. Archivos relevantes

Ver las fichas por clase en los dos documentos de backend. Frontend verificado: `incidents/pages/{IncidentListPage,IncidentFormPage,IncidentDetailPage}.tsx`, `incidents/api/incidentsApi.ts`, `incidents/schemas/incidentSchemas.ts`, `incidents/utils/estados.ts`; `evidencias/components/EvidenciasPanel.tsx`; `riesgos/components/{RiesgoPanel,MatrizRiesgo,NivelBadge}.tsx`, `riesgos/pages/RiesgosPage.tsx`; `notificaciones/components/Campana.tsx`, `notificaciones/pages/NotificacionesPage.tsx`.

## 5. Responsabilidades

| Dominio | Backend decide | Frontend hace |
|---|---|---|
| Incidentes | Código correlativo, transiciones válidas, aislamiento, historial | Formularios, filtros, presentación del estado |
| Evidencias | Tipo por contenido, hash, almacenamiento, integridad | Selección y envío del archivo, descarga |
| Riesgos | Nivel oficial desde el modelo vigente | Capturar P, I y justificación; mostrar matriz y leyenda |
| Notificaciones | Qué avisos existen y para quién | Campana, conteo, marcar leída |
| Auditoría | Registro inmodificable | Sin escritura propia |

## 6. Flujo entre clases (extremo a extremo)

```mermaid
sequenceDiagram
    participant U as Usuario (navegador)
    participant IC as IncidenteController
    participant RC as RiesgoController
    participant GN as GeneradorNotificaciones
    participant NC as NotificacionController
    participant DB as PostgreSQL
    U->>IC: 1. POST /api/incidentes
    IC->>DB: incidentes + acciones_seguimiento + eventos_auditoria
    U->>RC: 2. POST /api/riesgos/incidentes/{id}/evaluaciones
    RC->>DB: evaluaciones_riesgo + eventos_auditoria
    GN->>DB: 3. regla SENAL_RELEVANTE -> notificaciones
    U->>NC: 4. GET /api/notificaciones (campana)
    NC->>DB: SELECT notificaciones (propias, con permiso)
    DB-->>U: 5. DTO JSON
```

1. **Registro**: `IncidenteController.crear` → `IncidenteService.crear` → `IncidenteRepository` → `incidentes`; historial `CREACION` en `acciones_seguimiento`; auditoría `INCIDENTE_CREADO`.
2. **Tratamiento**: `cambiarEstado` (máquina de estados `EstadoIncidente`), `asignarResponsable`, `registrarAccion`, y `EvidenciaController.registrar` para adjuntos (tabla `evidencias` y archivo privado). Todo deja una fila en `acciones_seguimiento` (salvo acciones libres que son la propia fila) y en `eventos_auditoria`.
3. **Riesgo**: `RiesgoController.evaluar` → `RiesgoService.evaluar` → `RiesgoRepositorio.insertar` → `evaluaciones_riesgo`. El nivel viene de `matriz_riesgo_celdas`; la evaluación vigente es la más reciente y el historial no se sobrescribe.
4. **Avisos**: la regla `SENAL_RELEVANTE` actúa sobre **señales** (no sobre incidentes ni evaluaciones de riesgo): `GeneradorNotificaciones` → `NotificacionService` → `NotificacionRepositorio` → `notificaciones`. Ningún aviso crea ni confirma un incidente. El correo urgente (`CorreoAvisos`) es opcional y usa la misma tabla como cola.
5. **Lectura**: la campana consulta `NotificacionController` y la interfaz presenta el DTO; solo se ven las notificaciones propias.

Importante: en el código actual, registrar un incidente, cambiar su estado o evaluar su riesgo **no genera** notificaciones; esos tipos (`ASIGNACION`, `RIESGO`, `ESTADO`) existen en el CHECK de la tabla pero no tienen regla implementada.

## 7. Flujo de datos

Formulario → JSON validado (DTO) → servicio transaccional → fila SQL → DTO de respuesta → componente React. Los identificadores son UUID; las fechas, `Instant`/`TIMESTAMPTZ`. La organización efectiva sale siempre de la sesión.

## 8. Dependencias

Los tres dominios dependen de `seguridad` (`UsuarioAutenticado`, `AuditoriaService`, `ApiException`). `riesgos` depende de la tabla `incidentes` (por SQL). `evidencias` depende de `incidentes` (repositorios y `EstadoIncidente`). `notificaciones` depende de `senales`/`senales_wazuh` (por SQL) y de la configuración SMTP del módulo de seguridad para el correo.

## 9. Validaciones

En capas: DTO (Bean Validation) → servicio (reglas de dominio) → PostgreSQL (CHECK, FK compuestas, triggers de solo inserción). Un valor inválido recibe 400; una transición inválida o modelo incoherente, 409; un recurso ajeno, 404.

## 10. Seguridad

Permisos por operación (`INCIDENTES_*`, `EVIDENCIAS_*`, `RIESGOS_*`); notificaciones solo propias. Adjuntos privados y verificados por SHA-256. Auditoría de cada operación en `eventos_auditoria`. Detalles en [04_SEGURIDAD.md](04_SEGURIDAD.md).

## 11. Persistencia

Tablas: `incidentes`, `acciones_seguimiento`, `evidencias`, `modelos_riesgo`, `matriz_riesgo_celdas`, `evaluaciones_riesgo`, `notificaciones`, `eventos_auditoria`. Triggers de solo inserción en `eventos_auditoria`, `evaluaciones_riesgo` y `acciones_seguimiento`.

## 12. Pruebas

Backend: `EstadoIncidenteTest`, `IncidenteServiceTest`, `EvidenciaValidadorTest`, `EvidenciaAlmacenTest`, `RiesgoServiceTest`, `AuditoriaServiceTest` (unitarias); `IncidentesIT`, `EvidenciasIT`, `RiesgosIT`, `NotificacionesIT`, `RolesAuditoriaIT`, `AuditoriaBootstrapIT` (integración contra `Incidesec_test`). Frontend: `incidents.test.tsx`, `evidencias.test.tsx`, `riesgos.test.tsx`, `notificaciones.test.tsx`. No se reejecutó nada para este documento; los resultados vigentes están en `docs/pruebas/`.

## 13. Estado real

- Implementado y con pruebas de integración: registro y seguimiento de incidentes, evidencias, evaluación de riesgo con matriz 5×5, campana y regla de señales, auditoría.
- Apagado por defecto (configuración): planificador de la regla y correo urgente.
- Pendiente: aprobación académica de los criterios del modelo de riesgo (la interfaz lo indica y no presenta ningún modelo como aprobado); validación con usuarios; envío real de correo.

## 14. Limitaciones

Solo una regla de notificación; notificaciones sin vínculo con eventos de incidentes o riesgo; el riesgo oficial depende de que exista un único modelo vigente con 25 celdas; adjuntos en disco local sin antivirus.

## 15. Próximos pasos

Reglas de aviso por asignación y por cambio de riesgo; validación con usuarios; cierre de la aprobación del modelo de riesgo; ver [11_DESPLIEGUE_Y_OPERACION.md](11_DESPLIEGUE_Y_OPERACION.md) para operar los planificadores.
