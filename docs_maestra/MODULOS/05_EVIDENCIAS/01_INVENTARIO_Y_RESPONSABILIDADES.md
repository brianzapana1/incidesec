# 05_EVIDENCIAS — Inventario y responsabilidades

> Verificado el 2026-11-25 en `main` (`2709d22`) con `Glob`, lectura de cada fuente y `javap -p` (clases del 2026-11-17 20:48, posteriores a las fuentes del 2026-11-09). Detalle de cada método: `ARCHIVOS/`.

## 1. Criterio de recuento

- **Método explícito:** constructor o método **escrito** en el código fuente y presente en `javap -p`. Se cuentan los constructores (también los privados y los `protected`) y el método de la clase anónima `EvidenciaService$1`.
- **No se cuentan:** miembros implícitos de los *records* (constructor canónico, accesores, `toString`, `hashCode`, `equals`), métodos heredados de `JpaRepository`, lambdas sintéticas (`lambda$…`, explicadas dentro de su método) ni los bloques `static {}`.

## 2. Archivos de producción del backend (7) — `backend/src/main/java/com/incidesec/backend/evidencias/`

| # | Archivo | Líneas | Tipos | Métodos explícitos | Responsabilidad | Documento |
|--:|---|---:|---|---:|---|---|
| 1 | `entidad/Evidencia.java` | 93 | `class Evidencia` (`@Entity`) | 16 (2 ctor + 14 getters/setters) | Fila de metadatos | `ARCHIVOS/01` |
| 2 | `repositorio/EvidenciaRepository.java` | 17 | `interface` (Spring Data) | 2 | Consultas con organización e incidente | `ARCHIVOS/01` |
| 3 | `servicio/EvidenciaAlmacen.java` | 118 | `@Component class` | 7 | Disco privado | `ARCHIVOS/02` |
| 4 | `servicio/EvidenciaValidador.java` | 97 | `final class` + `record Tipo` | 8 | Tipo por contenido y nombre seguro | `ARCHIVOS/03` |
| 5 | `servicio/EvidenciaService.java` | 178 | `@Service class` + `record Archivo` + clase anónima `$1` | 13 | Orquestación transaccional | `ARCHIVOS/04` |
| 6 | `web/EvidenciaController.java` | 98 | `@RestController class` | 6 | 5 endpoints | `ARCHIVOS/05` |
| 7 | `web/dto/EvidenciaDtos.java` | 22 | `final class` + `record EvidenciaResponse` + `record CambiarEstadoRequest` | 1 | DTO | `ARCHIVOS/05` |
| | **Total** | **623** | **11 tipos nombrados + 1 anónima** | **53** | | |

No hay paquete `config` ni `mfa` propios: la configuración (`incidesec.evidencias.directorio`) se lee con `@Value` en `EvidenciaAlmacen`.

## 3. Responsabilidades (una por clase)

| Clase | Hace | **No** hace |
|---|---|---|
| `Evidencia` | Mapear la tabla; exponer solo dos setters (estado y retención) | No valida; no sale por la API |
| `EvidenciaRepository` | Consultar siempre por organización e incidente | No escribe SQL a mano; no pagina |
| `EvidenciaAlmacen` | Guardar, leer y borrar bytes con ruta generada y validada | No conoce la base ni al usuario; no cifra |
| `EvidenciaValidador` | Clasificar por firma y sanear el nombre | No analiza malware ni la estructura del archivo |
| `EvidenciaService` | Comprobar incidente, validar, guardar, registrar historial y auditoría, verificar la huella | No decide permisos (los pone el controlador) |
| `EvidenciaController` | Autorizar, cortar tamaños excesivos, fijar cabeceras de descarga | Sin lógica de negocio |
| `EvidenciaDtos` | Definir la salida (sin ruta ni organización) y la entrada de estado | Sin lógica |

## 4. Base de datos

| Tabla | Uso | Documento |
|---|---|---|
| `evidencias` (V1, líneas 328–348) | Metadatos: lectura, `INSERT` y `UPDATE` de `estado`/`retencion_hasta` | `ARCHIVOS/06` |
| `incidentes` | Lectura (existencia, estado, `deleted_at`) | `../` módulo `incidentes` |
| `acciones_seguimiento` | `INSERT` de `EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` | ídem |
| `eventos_auditoria` | `INSERT` de `EVIDENCIA_REGISTRADA`, `EVIDENCIA_DESCARGADA`, `EVIDENCIA_ESTADO_CAMBIADO` | `../01_SEGURIDAD/` |
| `usuarios` | Lectura del nombre de quien subió (`findById`) | ídem |

## 5. Permisos

| Permiso | Código | Descripción (`Permisos.java:93-94`) | Endpoints |
|---|---|---|---|
| `EVIDENCIAS_LEER` | `PERM_EVIDENCIAS_LEER` | Consultar y descargar evidencias de los incidentes | `GET` ×3 |
| `EVIDENCIAS_GESTIONAR` | `PERM_EVIDENCIAS_GESTIONAR` | Registrar evidencias y cambiar su estado de conservación | `POST`, `PATCH` |

Ningún endpoint exige `INCIDENTES_LEER` (H-EVI-15). Acciones reservadas del sistema en el historial: `EVIDENCIA_REGISTRADA` y `EVIDENCIA_ESTADO` (`IncidenteService.java:45-46`).

## 6. Configuración y almacenamiento

| Elemento | Valor |
|---|---|
| Propiedad | `incidesec.evidencias.directorio=${INCIDESEC_EVIDENCIAS_DIR:}` (`application.properties:99`) |
| Límites | 10 MB funcional (`EvidenciaValidador.MAX_BYTES`), 11 MB por archivo y 12 MB por petición (líneas 92–93), umbral de archivo temporal 12 MB (línea 95) |
| Estructura en disco | `{base}/{organizacionId}/{incidenteId}/{uuid}.dat` (y temporales `.tmp-*.part` efímeros) |
| Lanzadores | `backend/scripts/almacen.ps1` (`Preparar-Almacen`), `iniciar.ps1`, `iniciar-laboratorio.ps1`; `deploy/demo-windows/iniciar-demo.ps1:61`; `deploy/staging/docker-compose.yml:43` |

## 7. Frontend (`frontend/src/features/evidencias/`)

| Archivo | Líneas | Contenido |
|---|---:|---|
| `types.ts` | 18 | `EstadoEvidencia`, `Evidencia` |
| `api/evidenciasApi.ts` | 18 | 4 llamadas (`listar`, `subir`, `descargar`, `cambiarEstado`) |
| `hooks/useEvidencias.ts` | 26 | `useEvidencias`, `useSubirEvidencia`, `useEstadoEvidencia` |
| `components/EvidenciasPanel.tsx` | 189 | `EvidenciasPanel`, `Tarjeta` y funciones internas |
| `evidencias.test.tsx` | 206 | 17 casos |

Montaje: `features/incidents/pages/IncidentDetailPage.tsx:89`. Textos: `i18n/locales/{es,en}.ts` (`evid.*`, `errors.*`). Documento: `ARCHIVOS/07`.

## 8. Pruebas y Postman

| Archivo | Casos | Documento |
|---|---:|---|
| `EvidenciaAlmacenTest` | 4 | `ARCHIVOS/08` §1 |
| `EvidenciaValidadorTest` | 4 | `ARCHIVOS/08` §2 |
| `EvidenciasIT` | 14 | `ARCHIVOS/08` §3 |
| `evidencias.test.tsx` | 17 | `ARCHIVOS/08` §4 |
| Postman, carpeta «Evidencias» | 7 peticiones | `ARCHIVOS/08` §5 |

Otra documentación existente del módulo (no reverificada): `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` y `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md`.

## 9. Cómo explicarlo en voz alta (1 minuto)

«Son siete archivos de producción y 623 líneas: una entidad, un repositorio de dos consultas, tres clases de servicio —el almacén en disco, el validador de contenido y el servicio que orquesta—, un controlador de cinco endpoints y dos DTO. Cada clase tiene una sola responsabilidad: el validador no toca disco, el almacén no sabe de usuarios y el servicio es el único que une todo dentro de una transacción. Hay 53 métodos explícitos, comprobados contra el compilador con `javap`, más el panel de React que vive dentro del detalle del incidente.»

## 10. Preguntas difíciles

1. *¿Por qué `EvidenciaAlmacen` es `@Component` y no `@Service`?* No es transaccional ni contiene reglas de negocio de incidentes: solo opera sobre el sistema de archivos.
2. *¿Por qué hay tres clases en `servicio` y no un solo servicio?* Para separar tres razones de cambio: el disco, el formato de los archivos y la orquestación transaccional; el validador y el almacén se prueban sin Spring ni base.
3. *¿Dónde se guarda la organización de la evidencia?* En `evidencias.organizacion_id` y en la ruta del archivo; siempre sale de la sesión.
4. *¿Cuántos métodos hay y cómo lo sabes?* 53 explícitos, contados con `javap -p` y comparados con el código fuente.

## 11. Errores conceptuales a evitar

- Decir que los archivos se guardan en la base de datos (solo los metadatos).
- Confundir una evidencia (archivo) con una señal de correo o de Wazuh.
- Contar los accesores de los *records* o las lambdas como métodos escritos.
