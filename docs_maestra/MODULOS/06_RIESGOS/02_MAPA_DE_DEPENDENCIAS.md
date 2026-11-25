# 06_RIESGOS — Mapa de dependencias

> Verificado el 2026-11-25 en `main` (`356406a`):
> - con los `import` de los 4 archivos del paquete (ninguno usa nombres completamente calificados de otros módulos);
> - con `grep -rn "RiesgoRepositorio\|RiesgoService\|RiesgoController\|RiesgoDtos\|evaluaciones_riesgo\|matriz_riesgo_celdas\|modelos_riesgo\|api/riesgos"` sobre `backend/src`, `frontend/src`, `backend/sql` y `backend/postman`.
>
> No se dibujan llamadas que no existan en el código.

## 1. Dependencias internas

```mermaid
flowchart TD
  RC[RiesgoController] -->|"modeloVigente, matriz, porNivel, evaluar, vigente, historial"| RS[RiesgoService]
  RC -.->|"tipos de parámetro y retorno"| DTO["RiesgoDtos.EvaluarRequest, ModeloResponse,<br>MatrizResponse, EvaluacionResponse,<br>IncidenteRiesgoResumen"]
  RS -->|"modeloVigente, contarModelosVigentes, celdas, celda,<br>incidenteExiste, bloquearIncidente, insertar, porId,<br>vigenteDe, historial, contarHistorial, porNivel, contarPorNivel"| RR[RiesgoRepositorio]
  RS -.->|"lee EvaluarRequest y ModeloFila;<br>construye ModeloResponse y MatrizResponse"| DTO
  RR -.->|"construye CeldaResponse, EvaluacionResponse,<br>IncidenteRiesgoResumen (H-RIE-03) y ModeloFila"| DTO
```

- Los DTO son **records de datos**: no ejecutan lógica.
- `RiesgoRepositorio` solo llama a `JdbcTemplate`.
- `RiesgoRepositorio.celda` llama a `celdas` del mismo repositorio.
- Todos los métodos públicos del repositorio se usan desde el servicio; no hay código muerto en el paquete.

## 2. Dependencias salientes (de `riesgos` hacia otros módulos)

| Módulo destino | Elemento | Usado en | Para qué |
|---|---|---|---|
| `seguridad` | `seguridad.UsuarioAutenticado` (`organizacionId()`, `usuarioId()`) | `RiesgoController` (los 6 métodos) y `RiesgoService` | Organización y evaluador de la sesión |
| `seguridad` | `servicio.AuditoriaService.registrarAtomico` | `RiesgoService.evaluar` (línea 77) | Evento `RIESGO_EVALUADO` en la misma transacción |
| `seguridad` | `web.ApiException` (constructor y `noEncontrado`) | `RiesgoService` | Errores con estado HTTP y código |
| `seguridad` | `web.dto.Dtos.PaginaResponse` | `RiesgoController`, `RiesgoService` | Páginas `(contenido, pagina, tamano, total)` |
| Spring / Jackson | `JdbcTemplate`, `@Transactional`, `@PreAuthorize`, `JsonMapper` (Jackson 3) | Las tres clases | Infraestructura |
| Base de datos | `incidentes` (lectura y `FOR UPDATE`) | `RiesgoRepositorio.incidenteExiste`, `bloquearIncidente`, `porNivel`, `contarPorNivel` | Existencia, bloqueo y datos del resumen; tabla del módulo `incidentes` |

**No depende de** `incidentes` en Java: lee su tabla por SQL, sin importar `IncidenteService` ni sus repositorios.

## 3. Dependencias entrantes (de otros módulos hacia `riesgos`)

| Origen | Elemento | Tipo | Detalle |
|---|---|---|---|
| Ninguna clase Java | — | — | `grep` no encuentra `RiesgoRepositorio`, `RiesgoService` ni `RiesgoDtos` fuera del paquete y sus pruebas |
| `ia/repositorio/ChatRepositorio` (líneas 130–137 y 258–264) | Tabla `evaluaciones_riesgo` | SQL propio | Nivel y detalle de la evaluación vigente para el asistente (H-RIE-02) |
| `ia/repositorio/IaRepositorio` (líneas 93–97) | Tabla `evaluaciones_riesgo` | SQL propio | Nivel vigente para el contexto de IA |
| `ia/servicio/ChatService` (725), `IaService` (265, 288, 433), `Pantalla` (29) | Permiso `RIESGOS_LEER` | Permiso | Solo con ese permiso la IA incluye riesgos |
| `seguridad/Permisos` (líneas 25–26 y 91–92) | `RIESGOS_LEER`, `RIESGOS_EVALUAR` | Catálogo | Definición y descripción de los permisos |
| `organizaciones` (`configuracion_organizacion.modelo_riesgo_predeterminado_id`) | Tabla `modelos_riesgo` | FK en V1 | Sin uso en Java (H-RIE-07) |
| Frontend | `features/riesgos/*`, `IncidentDetailPage` (91), `routes.tsx` (53), `permisos.ts` (40), `usePaginaActual.ts` (23) | HTTP / composición | `ARCHIVOS/06_FRONTEND.md` |
| Postman | Carpeta `8d` (línea 4157) | HTTP | 18 peticiones, no ejecutada |

No hay ciclos de paquetes: `riesgos` depende de `seguridad` y nadie depende en Java de `riesgos`.

## 4. Mapa general

```mermaid
flowchart LR
  FE["frontend/features/riesgos<br>(riesgosApi, useRiesgos, RiesgosPage, RiesgoPanel)"] -- "HTTP /api/riesgos/*" --> RC
  subgraph RIE["Paquete riesgos (4 archivos)"]
    RC[RiesgoController] --> RS[RiesgoService] --> RR[RiesgoRepositorio]
  end
  RS -- "registrarAtomico, ApiException, PaginaResponse, UsuarioAutenticado" --> SEG["seguridad"]
  RR -- JDBC --> DB[("modelos_riesgo, matriz_riesgo_celdas,<br>evaluaciones_riesgo; lectura de incidentes")]
  IA["ia (ChatRepositorio, IaRepositorio)"] -- "SQL directo" --> DB
  SQL["backend/sql/riesgos R01–R06 (psql manual)"] -. "[PSQL] no ejecutados" .-> DB
```

## 5. Cierre para la defensa

**Explicación oral (~1 minuto).** «`riesgos` es un módulo muy cohesivo: controlador, servicio y repositorio en línea recta, y solo depende de `seguridad` para la sesión, la auditoría y los errores. Ningún otro módulo Java lo importa. Lo que sí ocurre es que el asistente de IA lee directamente la tabla de evaluaciones con su propio SQL, sin pasar por este módulo; es un acoplamiento por tabla, no por código, y por eso no aparece en los `import`.»

**Preguntas difíciles.**
1. *¿Hay ciclos como en `agentes`?* No.
2. *¿Por qué lee `incidentes` por SQL y no por el servicio de incidentes?* Para bloquear la fila en la misma transacción con una sola sentencia; el coste es otro acoplamiento por tabla.
3. *¿Qué rompería un cambio en `evaluaciones_riesgo`?* Este repositorio y los tres SQL del módulo `ia`.

**Errores conceptuales a evitar.**
- Decir que nadie usa los datos de riesgos fuera del módulo: los usa `ia`.
- Dibujar a los DTO llamando a servicios.
