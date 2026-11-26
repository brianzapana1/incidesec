# 05_EVIDENCIAS — Índice de métodos y cobertura documental

> Creado el 2026-11-25 sobre `main` en `2709d22`.
>
> **Criterio:** `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J (los triviales, A–J condensado), y cada uno tiene su fila. Criterio de recuento: `01_INVENTARIO_Y_RESPONSABILIDADES.md` §1.

## 0. Cómo se verificó el inventario

1. **Fechas:** las clases de `backend/target/classes/com/incidesec/backend/evidencias/**` tienen fecha 2026-11-17 20:48; las 7 fuentes, 2026-11-09 (01:35 a 01:44). El último commit que toca el paquete es `f885f93` (2026-11-09). Como las clases son **más recientes** que las fuentes, `javap` es una fuente válida. **Método usado:** `javap -p` (JDK 21, `C:\Program Files\Java\jdk-21\bin\javap.exe`), solo lectura de `.class`; no se compiló nada.
2. **`javap -p`** sobre 12 `.class`: `Evidencia`, `EvidenciaRepository`, `EvidenciaAlmacen`, `EvidenciaService`, `EvidenciaService$Archivo`, `EvidenciaService$1`, `EvidenciaValidador`, `EvidenciaValidador$Tipo`, `EvidenciaController`, `EvidenciaDtos`, `EvidenciaDtos$EvidenciaResponse` y `EvidenciaDtos$CambiarEstadoRequest`.
3. **Comparación** nombre a nombre con el código fuente (`cat -n`). Diferencias esperadas, **no** contadas como explícitas:
   - 4 records (`Tipo`, `Archivo`, `EvidenciaResponse`, `CambiarEstadoRequest`): 4 constructores canónicos, 17 accesores (1 + 3 + 11 + 2) y 12 `toString`/`hashCode`/`equals` implícitos;
   - 7 lambdas sintéticas: `EvidenciaService.lambda$registrar$0`, `lambda$listar$1`, `lambda$incidente$2`, `lambda$evidencia$3`, `lambda$respuesta$4` y `lambda$respuesta$5`, y `EvidenciaValidador.lambda$nombreSeguro$0`;
   - los bloques `static {}` de `EvidenciaAlmacen`, `EvidenciaService` y `EvidenciaValidador`;
   - los métodos heredados de `JpaRepository` (`save`, `saveAndFlush`, `findById`…), que no aparecen en `javap` del repositorio.
4. **Resultado:** ningún método explícito de `javap` falta en este índice, y ninguna fila del índice falta en `javap`.

## 1. Totales

| Medida | Total | Explicado completo | Cobertura documental |
|---|---:|---:|---:|
| Archivos de producción (Java) | 7 | 7 | 100 % |
| Tipos nombrados (clases, interfaz y records) | 11 (+ 1 clase anónima) | 11 (+ 1) | 100 % |
| Métodos y constructores explícitos del backend | 53 | 53 | 100 % |
| Lambdas sintéticas (explicadas dentro de su método) | 7 | 7 | 100 % |
| Funciones y componentes del frontend | 17 (en 4 archivos con código; `types.ts` solo tiene tipos) | 17 | 100 % |
| Tablas de V1 del módulo | 1 | 1 | 100 % |
| Propiedades y variable de configuración | 5 + 1 variable | 6 | 100 % |
| Archivos de prueba | 4 (+ Postman) | 4 | 100 % |
| Casos de prueba descritos | 39 (4 + 4 + 14 + 17) + 7 peticiones de Postman | 39 + 7 | 100 % |
| Flujos de punta a punta | 9 (E-00 a E-08) | 9 | 100 % |

**Fórmula:** cobertura = elementos completamente documentados / elementos totales × 100 = 53 / 53 × 100 = **100 %** de métodos y constructores del backend; 17 / 17 del frontend.

**Lo que esta cifra NO significa:**
- **No** es cobertura de pruebas: no se midió con ninguna herramienta (sin JaCoCo ni `vitest --coverage`).
- **No** certifica una ejecución: las pruebas no se ejecutaron en esta tarea.
- **Exactitud técnica:** los puntos no comprobados están marcados `POR_VERIFICAR`:
  - el código exacto cuando falta la parte `archivo` del multipart (`ARCHIVOS/05` §2);
  - el origen exacto de `X-Content-Type-Options` en toda la configuración de cabeceras (H-EVI-19);
  - si Hibernate evita las consultas repetidas de `UsuarioRepository.findById` (H-EVI-01);
  - el SQL exacto del `UPDATE` (`ARCHIVOS/06` §1.3);
  - si algún limitador de peticiones cubre el alta (H-EVI-14);
  - la cookie y el CSRF en el alta (las pruebas usan `Bearer`);
  - la concordancia con `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` (no comparada).

## 2. Tipos (11 + 1)

| # | Tipo | Archivo | Línea | Estado | Documento |
|---:|---|---|---:|---|---|
| 1 | `class Evidencia` (`@Entity`) | `entidad/Evidencia.java` | 24 | EXPLICADO_COMPLETO | `ARCHIVOS/01` §0 |
| 2 | `interface EvidenciaRepository` | `repositorio/EvidenciaRepository.java` | 12 | EXPLICADO_COMPLETO | `ARCHIVOS/01` §4 |
| 3 | `class EvidenciaAlmacen` (`@Component`, con `static {}`) | `servicio/EvidenciaAlmacen.java` | 28 | EXPLICADO_COMPLETO | `ARCHIVOS/02` §0 |
| 4 | `final class EvidenciaValidador` (con `static {}`) | `servicio/EvidenciaValidador.java` | 21 | EXPLICADO_COMPLETO | `ARCHIVOS/03` §0 |
| 5 | `record EvidenciaValidador.Tipo` | ídem | 25 | EXPLICADO_COMPLETO | `ARCHIVOS/03` §0.2 |
| 6 | `class EvidenciaService` (`@Service`, con `static {}`) | `servicio/EvidenciaService.java` | 39 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §0 |
| 7 | `record EvidenciaService.Archivo` | ídem | 43 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §0.2 |
| 8 | clase anónima `EvidenciaService$1` (`TransactionSynchronization`) | ídem | 171 | EXPLICADO_COMPLETO | `ARCHIVOS/04` §12 y §13 |
| 9 | `class EvidenciaController` (`@RestController`) | `web/EvidenciaController.java` | 40 | EXPLICADO_COMPLETO | `ARCHIVOS/05` §0 |
| 10 | `final class EvidenciaDtos` | `web/dto/EvidenciaDtos.java` | 10 | EXPLICADO_COMPLETO | `ARCHIVOS/05` §7 |
| 11 | `record EvidenciaDtos.EvidenciaResponse` | ídem | 15 | EXPLICADO_COMPLETO | `ARCHIVOS/05` §7.1 |
| 12 | `record EvidenciaDtos.CambiarEstadoRequest` | ídem | 20 | EXPLICADO_COMPLETO | `ARCHIVOS/05` §7.2 |

(Los números 1–7 y 9–12 son los 11 tipos nombrados; el número 8 es la clase anónima.)

## 3. Métodos y constructores del backend (53)

### 3.1 `Evidencia` (16)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 1 | 64 | CONSTRUCTOR | `protected Evidencia()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/01` §1 |
| 2 | 67 | CONSTRUCTOR | `Evidencia(UUID, UUID, UUID, String, String, String, long, String)` | EXPLICADO_COMPLETO | §2 |
| 3 | 79 | METODO | `getId()` | EXPLICADO_COMPLETO (trivial) | §3.1 |
| 4 | 80 | METODO | `getOrganizacionId()` | EXPLICADO_COMPLETO (trivial) | §3.2 |
| 5 | 81 | METODO | `getIncidenteId()` | EXPLICADO_COMPLETO (trivial) | §3.3 |
| 6 | 82 | METODO | `getSubidaPor()` | EXPLICADO_COMPLETO (trivial) | §3.4 |
| 7 | 83 | METODO | `getNombreOriginal()` | EXPLICADO_COMPLETO (trivial) | §3.5 |
| 8 | 84 | METODO | `getRutaPrivada()` | EXPLICADO_COMPLETO (trivial) | §3.6 |
| 9 | 85 | METODO | `getMime()` | EXPLICADO_COMPLETO (trivial) | §3.7 |
| 10 | 86 | METODO | `getTamanoBytes()` | EXPLICADO_COMPLETO (trivial) | §3.8 |
| 11 | 87 | METODO | `getSha256()` | EXPLICADO_COMPLETO (trivial) | §3.9 |
| 12 | 88 | METODO | `getEstado()` | EXPLICADO_COMPLETO (trivial) | §3.10 |
| 13 | 89 | METODO | `setEstado(String)` | EXPLICADO_COMPLETO (trivial) | §3.11 |
| 14 | 90 | METODO | `getCreadaAt()` | EXPLICADO_COMPLETO (trivial) | §3.12 |
| 15 | 91 | METODO | `getRetencionHasta()` | EXPLICADO_COMPLETO (trivial) | §3.13 |
| 16 | 92 | METODO | `setRetencionHasta(Instant)` | EXPLICADO_COMPLETO (trivial) | §3.14 |

### 3.2 `EvidenciaRepository` (2)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 17 | 14 | METODO | `findByOrganizacionIdAndIncidenteIdOrderByCreadaAtDesc(UUID, UUID)` | EXPLICADO_COMPLETO | `ARCHIVOS/01` §4.1 |
| 18 | 16 | METODO | `findByIdAndOrganizacionIdAndIncidenteId(UUID, UUID, UUID)` | EXPLICADO_COMPLETO | §4.2 |

### 3.3 `EvidenciaAlmacen` (7)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 19 | 35 | CONSTRUCTOR | `EvidenciaAlmacen(String)` | EXPLICADO_COMPLETO | `ARCHIVOS/02` §1 |
| 20 | 39 | METODO | `static validarBase(String)` | EXPLICADO_COMPLETO | §2 |
| 21 | 45 | METODO | `configurado()` | EXPLICADO_COMPLETO (trivial) | §3 |
| 22 | 49 | METODO | `guardar(UUID, UUID, byte[])` | EXPLICADO_COMPLETO | §4 |
| 23 | 78 | METODO | `leer(UUID, UUID, String, long)` | EXPLICADO_COMPLETO | §5 |
| 24 | 94 | METODO | `borrar(UUID, UUID, String)` | EXPLICADO_COMPLETO | §7 |
| 25 | 103 | METODO | `private resolver(UUID, UUID, String)` | EXPLICADO_COMPLETO | §6 |

### 3.4 `EvidenciaValidador` (8)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 26 | 31 | CONSTRUCTOR | `private EvidenciaValidador()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/03` §1 |
| 27 | 34 | METODO | `static analizar(byte[], String)` | EXPLICADO_COMPLETO | §2 |
| 28 | 52 | METODO | `static nombreSeguro(String)` | EXPLICADO_COMPLETO | §3 |
| 29 | 65 | METODO | `static extension(String)` | EXPLICADO_COMPLETO | §4 |
| 30 | 71 | METODO | `private static empieza(byte[], String)` | EXPLICADO_COMPLETO (trivial) | §5 |
| 31 | 75 | METODO | `private static empieza(byte[], int, String)` | EXPLICADO_COMPLETO | §6 |
| 32 | 81 | METODO | `private static esPcap(byte[])` | EXPLICADO_COMPLETO | §7 |
| 33 | 87 | METODO | `private static esTextoUtf8(byte[])` | EXPLICADO_COMPLETO | §8 |

### 3.5 `EvidenciaService` (13)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 34 | 53 | CONSTRUCTOR | `EvidenciaService(6 colaboradores)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/04` §1 |
| 35 | 64 | METODO | `registrar(UsuarioAutenticado, UUID, byte[], String)` | EXPLICADO_COMPLETO | §2 |
| 36 | 90 | METODO | `listar(UsuarioAutenticado, UUID)` | EXPLICADO_COMPLETO | §3 |
| 37 | 97 | METODO | `obtener(UsuarioAutenticado, UUID, UUID)` | EXPLICADO_COMPLETO | §4 |
| 38 | 103 | METODO | `descargar(UsuarioAutenticado, UUID, UUID)` | EXPLICADO_COMPLETO | §5 |
| 39 | 121 | METODO | `cambiarEstado(UsuarioAutenticado, UUID, UUID, String, Instant)` | EXPLICADO_COMPLETO | §6 |
| 40 | 142 | METODO | `private incidente(UUID, UUID)` | EXPLICADO_COMPLETO | §7 |
| 41 | 146 | METODO | `private evidencia(UUID, UUID, UUID)` | EXPLICADO_COMPLETO | §8 |
| 42 | 151 | METODO | `private historial(UsuarioAutenticado, UUID, String, String)` | EXPLICADO_COMPLETO | §9 |
| 43 | 155 | METODO | `private respuesta(Evidencia, UsuarioAutenticado)` | EXPLICADO_COMPLETO | §10 |
| 44 | 162 | METODO | `static sha256(byte[])` | EXPLICADO_COMPLETO | §11 |
| 45 | 170 | METODO | `private static alTerminar(IntConsumer)` | EXPLICADO_COMPLETO | §12 |
| 46 | 173 | METODO | `EvidenciaService$1.afterCompletion(int)` (clase anónima) | EXPLICADO_COMPLETO (trivial) | §13 |

### 3.6 `EvidenciaController` (6)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 47 | 44 | CONSTRUCTOR | `EvidenciaController(EvidenciaService)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/05` §1 |
| 48 | 51 | METODO | `registrar(...)`: `POST /` | EXPLICADO_COMPLETO | §2 |
| 49 | 66 | METODO | `listar(...)`: `GET /` | EXPLICADO_COMPLETO | §3 |
| 50 | 72 | METODO | `obtener(...)`: `GET /{id}` | EXPLICADO_COMPLETO | §4 |
| 51 | 79 | METODO | `descargar(...)`: `GET /{id}/archivo` | EXPLICADO_COMPLETO | §5 |
| 52 | 94 | METODO | `cambiarEstado(...)`: `PATCH /{id}/estado` | EXPLICADO_COMPLETO | §6 |

### 3.7 `EvidenciaDtos` (1)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 53 | 12 | CONSTRUCTOR | `private EvidenciaDtos()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/05` §7 |

### 3.8 Records (0 explícitos)

Los 4 records (`Tipo`, `Archivo`, `EvidenciaResponse`, `CambiarEstadoRequest`) solo tienen miembros implícitos. No cuentan.

**Recuento:** 16 + 2 + 7 + 8 + 13 + 6 + 1 = **53**. Coincide con `javap -p`, una vez quitados los miembros implícitos de los records, las 7 lambdas y los 3 bloques `static {}`.

## 4. Frontend (17 funciones) — `frontend/src/features/evidencias/`

| # | Archivo | Línea | Elemento | Estado | Documento |
|---:|---|---:|---|---|---|
| F1 | `api/evidenciasApi.ts` | 4 | `base(incidenteId)` | EXPLICADO_COMPLETO | `ARCHIVOS/07` §2.1 |
| F2 | ídem | 8 | `evidenciasApi.listar` | EXPLICADO_COMPLETO | §2.2 |
| F3 | ídem | 9 | `evidenciasApi.subir` | EXPLICADO_COMPLETO | §2.3 |
| F4 | ídem | 15 | `evidenciasApi.descargar` | EXPLICADO_COMPLETO | §2.4 |
| F5 | ídem | 16 | `evidenciasApi.cambiarEstado` | EXPLICADO_COMPLETO | §2.5 |
| F6 | `hooks/useEvidencias.ts` | 5 | `clave(incidenteId)` | EXPLICADO_COMPLETO | §3.1 |
| F7 | ídem | 8 | `useEvidencias` | EXPLICADO_COMPLETO | §3.2 |
| F8 | ídem | 12 | `useMut` | EXPLICADO_COMPLETO | §3.3 |
| F9 | ídem | 23 | `useSubirEvidencia` | EXPLICADO_COMPLETO | §3.4 |
| F10 | ídem | 24 | `useEstadoEvidencia` | EXPLICADO_COMPLETO | §3.5 |
| F11 | `components/EvidenciasPanel.tsx` | 18 | `tamano` | EXPLICADO_COMPLETO | §4.2 |
| F12 | ídem | 23 | `huella` | EXPLICADO_COMPLETO | §4.3 |
| F13 | ídem | 38 | `EvidenciasPanel` | EXPLICADO_COMPLETO | §4.4 |
| F14 | ídem | 49 | `elegir` (interna) | EXPLICADO_COMPLETO | §4.5 |
| F15 | ídem | 102 | `Tarjeta` | EXPLICADO_COMPLETO | §4.6 |
| F16 | ídem | 111 | `descargar` (interna de `Tarjeta`) | EXPLICADO_COMPLETO | §4.6.1 |
| F17 | ídem | 136 | `aplicar` (interna de `Tarjeta`) | EXPLICADO_COMPLETO | §4.6.2 |

**Verificación del frontend:** por lectura del código fuente (`cat -n`), sin herramienta de análisis (no hay `javap` equivalente). Las funciones anónimas en línea (manejadores `onChange`/`onClick`, `map`) se explican dentro de su componente y no se cuentan.

## 5. SQL, configuración y pruebas

| Elemento | Estado | Documento |
|---|---|---|
| Tabla `evidencias` (12 columnas, 2 FK compuestas, 1 FK a organizaciones, 5 `CHECK`, índice `ix_evidencias_incidente`; sin triggers) | EXPLICADO_COMPLETO | `ARCHIVOS/06` §1 |
| `spring.servlet.multipart.*` (3), `incidesec.evidencias.directorio`, `INCIDESEC_EVIDENCIAS_DIR` y lanzadores | EXPLICADO_COMPLETO | `ARCHIVOS/06` §2 |
| `EvidenciaAlmacenTest` (4), `EvidenciaValidadorTest` (4), `EvidenciasIT` (14), `evidencias.test.tsx` (17) y Postman (7 peticiones) | EXPLICADO_COMPLETO (descritos; **no ejecutados**) | `ARCHIVOS/08` |

## 6. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-25 | Creación del bloque completo sobre `2709d22`: 7 archivos, 11 tipos y 53 métodos `EXPLICADO_COMPLETO` verificados con `javap -p`; 17 funciones de frontend; tabla de V1 y configuración; 39 casos de prueba descritos (no ejecutados); 9 flujos; H-EVI-01 a H-EVI-19 sin corregir. Sin cambios de código |

## 7. Cómo explicarlo en voz alta (1 minuto)

«Este índice demuestra que no se dejó nada sin explicar: siete archivos, once tipos y 53 métodos y constructores del backend, más 17 funciones del frontend, contrastados con lo que el compilador realmente generó usando `javap` sobre clases más recientes que el código. Lo que el compilador añade por su cuenta, como los accesores de los records o las lambdas, se explica dentro del método que lo contiene pero no se cuenta. Cien por ciento aquí es cobertura de documentación, no de pruebas: las pruebas no se midieron ni se ejecutaron.»

## 8. Preguntas difíciles

1. *¿Cómo sabes que `javap` describe el código actual?* Las clases son del 2026-11-17 y las fuentes no cambian desde el 2026-11-09 (`f885f93`).
2. *¿Por qué 53 y no 54?* Se cuentan los constructores y el único método de la clase anónima, y no los accesores de los 4 records ni las lambdas.
3. *¿El 100 % significa que todo está probado?* No: hay huecos de pruebas (H-EVI-13) y ninguna prueba se ejecutó en esta tarea.
4. *¿Cómo se verificó el frontend sin `javap`?* Por lectura directa del código; es una verificación manual, menos fuerte que la del backend.

## 9. Errores conceptuales a evitar

- Confundir cobertura documental con cobertura de pruebas.
- Contar las lambdas sintéticas o los accesores de records como métodos.
- Afirmar que los 17 casos de frontend prueban el servidor: usan `fetch` simulado.
