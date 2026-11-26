# 05_EVIDENCIAS — Mapa de dependencias

> Verificado el 2026-11-25 en `main` (`2709d22`) con las líneas `import` de cada fuente y `Grep` de `incidesec.backend.evidencias` sobre `backend/src` y de `features/evidencias` sobre `frontend/src`.

## 1. Dependencias internas (dentro del paquete)

```mermaid
flowchart TD
  C[EvidenciaController] --> S[EvidenciaService]
  C --> V[EvidenciaValidador]
  C --> D[EvidenciaDtos]
  S --> R[EvidenciaRepository]
  S --> A[EvidenciaAlmacen]
  S --> V
  S --> D
  S --> E[Evidencia]
  R --> E
```

| Origen | Destino | Cómo | Para qué |
|---|---|---|---|
| `EvidenciaController` | `EvidenciaService` | campo `servicio` (ctor) | los 5 métodos |
| `EvidenciaController` | `EvidenciaValidador` | `MAX_BYTES` (líneas 53, 55) | corte temprano por tamaño |
| `EvidenciaController` | `EvidenciaDtos` | `EvidenciaResponse`, `CambiarEstadoRequest` | tipos de entrada y salida |
| `EvidenciaController` | `EvidenciaService.Archivo` | resultado de `descargar` | cabeceras y cuerpo |
| `EvidenciaService` | `EvidenciaRepository` | `saveAndFlush`, 2 consultas derivadas | metadatos |
| `EvidenciaService` | `EvidenciaAlmacen` | `configurado`, `guardar`, `leer`, `borrar` | bytes |
| `EvidenciaService` | `EvidenciaValidador` | `nombreSeguro`, `analizar`, `MAX_BYTES` | validación |
| `EvidenciaService` | `Evidencia`, `EvidenciaResponse` | construye y convierte | entidad → DTO |

Sin ciclos. `EvidenciaValidador` y `EvidenciaAlmacen` no dependen de la base ni de otras clases del paquete.

## 2. Dependencias salientes (otros módulos)

| Desde | Hacia | Qué usa | Línea |
|---|---|---|---|
| `EvidenciaService` | `incidentes.repositorio.IncidenteRepository` | `findByIdAndOrganizacionIdAndDeletedAtIsNull` | 143 |
| `EvidenciaService` | `incidentes.repositorio.AccionSeguimientoRepository` y `incidentes.entidad.AccionSeguimiento` | `save(new AccionSeguimiento(...))` (historial) | 152 |
| `EvidenciaService` | `incidentes.entidad.Incidente`, `incidentes.servicio.EstadoIncidente` | estado final del incidente (`de`, `esFinal`) | 66–67 |
| `EvidenciaService` | `seguridad.repositorio.UsuarioRepository` | `findById` (nombre de quien subió) | 156 |
| `EvidenciaService` | `seguridad.servicio.AuditoriaService` | `registrarAtomico` (3 eventos) | 84, 116, 138 |
| `EvidenciaService`, `EvidenciaAlmacen`, `EvidenciaValidador`, `EvidenciaController` | `seguridad.web.ApiException` | errores de negocio con código | varias |
| `EvidenciaService`, `EvidenciaController` | `seguridad.seguridad.UsuarioAutenticado` | principal de la sesión | — |
| `EvidenciaAlmacen` | `organizaciones.servicio.AlmacenPrivado` | `validarFueraDeRepositorioYPublico` | 42 |
| `EvidenciaController` (anotación) | `Permisos` (por cadena `PERM_EVIDENCIAS_*`) | autoridad exigida | 50, 65, 71, 78, 93 |
| Spring | `spring-data-jpa`, `hibernate`, `spring-tx`, `jakarta.validation`, `spring-web` | persistencia, transacciones y MVC | — |

## 3. Dependencias entrantes (quién usa el módulo)

| Quién | Qué usa | Evidencia |
|---|---|---|
| `frontend/.../IncidentDetailPage.tsx` | `EvidenciasPanel` (línea 89) | `Grep` |
| `frontend/.../features/evidencias/api/evidenciasApi.ts` | los 4 endpoints (`obtener` no) | lectura |
| `ia/repositorio/IaRepositorio.evidencias` | **tabla** `evidencias` con SQL propio (`:85-91`) | H-EVI-12 |
| `ia/servicio/ChatService`, `IaService` | permiso `EVIDENCIAS_LEER` y lectura vía `IaRepositorio` | `ChatService.java:736,811`; `IaService.java:264,284,428` |
| `IncidenteService.TIPOS_RESERVADOS` | cadenas `EVIDENCIA_REGISTRADA`, `EVIDENCIA_ESTADO` (no importa clases de evidencias) | `IncidenteService.java:45-46` |
| `frontend/.../features/incidents` (tipos de acción) | claves `incidents.actionTypes.EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` para mostrar esas acciones | `es.ts:238`, `en.ts:241`; uso en `IncidentDetailPage.tsx:76` |
| Pruebas | `EvidenciaAlmacenTest`, `EvidenciaValidadorTest`, `EvidenciasIT`; `RbacModulosNuevosIT`; `rbac.test.tsx` | `Grep` |

**Ningún otro paquete de `backend/src/main` importa clases de `evidencias`** (el `Grep` de `incidesec.backend.evidencias` solo devuelve archivos del propio paquete y de sus pruebas).

## 4. Dependencias de datos y de sistema de archivos

| Recurso | Quién | Acceso |
|---|---|---|
| Tabla `evidencias` | JPA (`Evidencia`), `ia` (JDBC) | lectura/escritura (JPA); lectura (`ia`) |
| `acciones_seguimiento`, `eventos_auditoria` | `EvidenciaService` (JPA y `AuditoriaService`) | escritura |
| `INCIDESEC_EVIDENCIAS_DIR` | `EvidenciaAlmacen` | lectura/escritura/borrado de archivos |
| Archivos temporales `.tmp-*.part` | `EvidenciaAlmacen.guardar` | efímeros, en la carpeta del incidente |

## 5. Cómo explicarlo en voz alta (1 minuto)

«Dentro del paquete la dependencia es de arriba abajo y sin ciclos: el controlador llama al servicio; el servicio usa el repositorio, el almacén y el validador. Hacia fuera, el servicio necesita cuatro cosas de otros módulos: el incidente y su historial, el usuario y la auditoría. Hacia dentro, casi nadie lo usa: solo el frontend por HTTP y el módulo de IA, que lee la tabla con su propio SQL, lo cual anoto como hallazgo.»

## 6. Preguntas difíciles

1. *¿Qué pasa si cambia `AuditoriaService.registrarAtomico`?* Se ve afectado el alta, la descarga y el cambio de estado, porque los tres lo usan dentro de su transacción (`EvidenciaService.java:84, 116, 138`).
2. *¿Quién más toca la tabla `evidencias`?* El módulo `ia` con SQL propio (`IaRepositorio.java:85-91`); si cambia la tabla hay que revisarlo.
3. *¿Hay dependencias circulares con `incidentes`?* No se encontró ninguna: `evidencias` depende de `incidentes`; `incidentes` solo conoce dos cadenas (`TIPOS_RESERVADOS`), no clases.
4. *¿Por qué el servicio usa un repositorio de otro módulo?* El incidente y el historial pertenecen a `incidentes`; el módulo no los duplica, los consulta.

## 7. Errores conceptuales a evitar

- Decir que `evidencias` es independiente: depende de `incidentes` y `seguridad`.
- Decir que `IncidenteService` conoce el módulo: solo comparte dos cadenas.
