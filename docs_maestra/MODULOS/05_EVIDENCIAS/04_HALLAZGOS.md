# 05_EVIDENCIAS — Hallazgos de arquitectura y seguridad

> **Sin corregir:** esta tarea no modifica código. Cada hallazgo se verificó leyendo el código de `main` en `2709d22` el 2026-11-25 (el paquete `evidencias` no cambia desde `f885f93`, 2026-11-09). Ningún hallazgo se reprodujo ejecutando el sistema.
>
> Escala de severidad (la de `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`):
> - **Alta:** riesgo de seguridad o de pérdida de datos explotable;
> - **Media:** riesgo real acotado, o deuda que bloquea la evolución;
> - **Baja:** mejora o coherencia;
> - **Información:** observación sin riesgo.
>
> **Verificación:** CONFIRMADO (visto en el código) o PLAUSIBLE (deducido sin ejecución).

**No se encontró ningún hallazgo de severidad Alta ni Media.** Están presentes y probados (por lectura de las pruebas, no por ejecución): aislamiento por organización (principal + consultas derivadas + FK compuestas + 404 uniforme), autorización por método, tipo por contenido, ruta generada por el servidor con doble barrera, verificación del SHA-256 al descargar, descarga siempre como adjunto con cuatro cabeceras defensivas, y auditoría atómica de alta, descarga y cambio de estado.

**Estado operativo (no es un hallazgo de código):** el módulo está IMPLEMENTADO y PROBADO (automatizado); **no está VALIDADO** con HTTP real ni en navegador (`docs/estado/PLAN_TRABAJO_PENDIENTE.md` línea 663). Sin `INCIDESEC_EVIDENCIAS_DIR` el alta responde 503.

| Id | Severidad | Verificación | Hallazgo |
|---|---|---|---|
| H-EVI-01 | Baja (rendimiento) | CONFIRMADO | `listar` sin paginación y con una consulta de usuario por fila (N+1) |
| H-EVI-02 | Baja (usabilidad) | CONFIRMADO | Mensajes de error del frontend redactados para logotipos se muestran al subir evidencias |
| H-EVI-03 | Baja (seguridad en el cliente) | PLAUSIBLE | El nombre conserva cualquier extensión: un archivo `.bat` con cabecera `%PDF-` se acepta y se descarga como `.bat` |
| H-EVI-04 | Baja (integridad) | CONFIRMADO | La inmutabilidad de metadatos es solo de JPA (`updatable = false`); sin trigger en la base |
| H-EVI-05 | Información (custodia) | CONFIRMADO | El SHA-256 vive en la misma base que el archivo al que protege: sin ancla externa |
| H-EVI-06 | Información (reglas de negocio) | CONFIRMADO | La retención y el estado son solo metadatos; sin máquina de estados ni purga |
| H-EVI-07 | Información (confidencialidad) | CONFIRMADO | Archivos `.dat` en claro; la protección en reposo depende del sistema operativo |
| H-EVI-08 | Baja (consistencia) | PLAUSIBLE | Una caída entre escribir el archivo y confirmar la transacción deja un archivo huérfano |
| H-EVI-09 | Información (concurrencia) | PLAUSIBLE | `cambiarEstado` sin bloqueo optimista: gana el último |
| H-EVI-10 | Información (documentación) | CONFIRMADO | Comentario obsoleto «con el Bearer» en `evidenciasApi.ts` |
| H-EVI-11 | Información (recursos) | CONFIRMADO | Archivo completo en memoria y tres límites de tamaño distintos |
| H-EVI-12 | Baja (acoplamiento) | CONFIRMADO | El módulo `ia` lee `evidencias` con SQL propio |
| H-EVI-13 | Información (pruebas) | CONFIRMADO | Huecos de pruebas: rollback, idempotencia, concurrencia, WebP, pcapng, CSRF/cookie |
| H-EVI-14 | Baja (disponibilidad) | CONFIRMADO | Sin cuota de cantidad ni de espacio por incidente u organización |
| H-EVI-15 | Información (autorización) | CONFIRMADO | Ningún endpoint exige `INCIDENTES_LEER` |
| H-EVI-16 | Información (interfaz) | CONFIRMADO | `min` del selector de fecha usa la fecha UTC |
| H-EVI-17 | Baja (validación) | CONFIRMADO | PDF, PNG, JPEG y WebP se reconocen solo por la cabecera |
| H-EVI-18 | Información (requisitos) | POR_VERIFICAR | La lista blanca rechaza ejecutables y comprimidos, que podrían ser evidencia legítima |
| H-EVI-19 | Información (documentación) | CONFIRMADO | El comentario del controlador atribuye `nosniff` a un método que no lo fija |

## H-EVI-01. Lista sin paginación y N+1

- **Evidencia:** `EvidenciaService.java:93` (`.stream().map(e -> respuesta(e, actor)).toList()`) y `:155-160` (`usuarios.findById(e.getSubidaPor())` por fila); `EvidenciaRepository.java:14` (devuelve `List`, sin `Pageable`); `EvidenciaController.java:64-68`.
- **Consecuencia:** un incidente con *n* evidencias hace 1 + *n* consultas (menos si Hibernate resuelve `findById` desde su caché de la sesión: POR_VERIFICAR) y devuelve todas las filas.
- **Recomendación:** paginar como `incidentes`/`riesgos` y resolver los nombres con una sola consulta `IN`. Sin cambios en esta tarea.

## H-EVI-02. Mensajes de error de logotipos para evidencias

- **Evidencia:** `frontend/src/i18n/locales/es.ts:77-79,83` y `en.ts:80-82,86`: `ARCHIVO_INVALIDO` «no es una imagen válida», `TIPO_NO_PERMITIDO` «Use PNG, JPG o WebP», `ARCHIVO_DEMASIADO_GRANDE` «(512 KB)», `ALMACENAMIENTO_FALLIDO` «No se pudo guardar el logotipo». `EvidenciasPanel.tsx:60` usa `mensajeDeError(e, t)`, que mapea por `errors.<codigo>` sin contexto de módulo (`shared/lib/errores.ts:14-15`). El servidor devuelve esos mismos códigos para evidencias (`EvidenciaValidador.java:35-48`).
- **Consecuencia:** subir un `.exe` muestra «Use PNG, JPG o WebP» (se aceptan PDF, pcap y texto); un archivo de 10,5 MB muestra «512 KB» (el límite es 10 MB). Un cliente con `ALMACENAMIENTO_FALLIDO` lee «logotipo». `evidencias.test.tsx:112-113` **fija** esos textos como correctos.
- **Recomendación:** claves específicas (`evid.errors.*`) usadas por el panel. Sin cambios.

## H-EVI-03. Extensión del nombre sin alinear con el tipo detectado

- **Evidencia:** `EvidenciaValidador.nombreSeguro` (`:51-63`) no filtra extensiones; `analizar` (`:34-49`) acepta `%PDF-` seguido de cualquier contenido; `EvidenciaController.java:85` entrega `filename = nombreOriginal`.
- **Escenario (no ejecutado):** un usuario con `EVIDENCIAS_GESTIONAR` sube `x.bat` con contenido `%PDF-1.7\r\n<comandos>`: se acepta como `application/pdf` y se descarga como `x.bat`. Un intérprete por lotes ignora la primera línea fallida y ejecuta las siguientes, si alguien lo abre.
- **Mitigaciones existentes:** descarga siempre como adjunto, `octet-stream`, CSP `sandbox`; requiere un permiso privilegiado y que otra persona ejecute el archivo.
- **Recomendación:** descargar con extensión derivada del tipo detectado o rechazar extensiones ejecutables. Sin cambios.

## H-EVI-04. Inmutabilidad solo en la capa JPA

- **Evidencia:** `Evidencia.java:30-59` (`updatable = false` en 9 columnas); V1 `:328-348`: sin trigger ni regla; `Grep` de `evidencias` en V1 solo da la tabla y el índice. `EvidenciasIT.java:270` hace `UPDATE evidencias SET ruta_privada = …` para simular manipulación (y lo detecta la descarga).
- **Consecuencia:** quien tenga acceso de escritura a la base puede cambiar `sha256`, `tamano_bytes`, `ruta_privada` o `nombre_original`. Compárese con `eventos_auditoria`, descrita como *append-only* en V1 (línea 350) para usuarios de aplicación.
- **Recomendación:** trigger que rechace el `UPDATE` de esas columnas (cambio de esquema: requiere aprobación, `CLAUDE.md`). Sin cambios.

## H-EVI-05. Hash sin ancla externa

- **Evidencia:** `EvidenciaService.java:80-81,112`: el SHA-256 se guarda en `evidencias.sha256` y se compara con lo que lee de `ruta_privada`; el evento de auditoría de alta lleva solo `bytes`, no la huella (`:84-85`).
- **Consecuencia:** la verificación detecta una alteración del **archivo**; no detecta que alguien cambie el archivo **y** la fila (H-EVI-04). Para una prueba pericial más fuerte haría falta registrar la huella en un medio independiente.
- **Recomendación:** incluir la huella en el evento de auditoría o en una firma/almacén externo. Sin cambios.

## H-EVI-06. Estado y retención como metadatos

- **Evidencia:** `EvidenciaService.java:120-140` permite cualquier transición (VIGENTE ↔ RETENIDA ↔ ARCHIVADA) con la sola regla de la fecha; `Grep` de `retencion_hasta|retencionHasta` en `backend/src/main`: solo V1, `Evidencia`, DTO, servicio y controlador (ningún trabajo, bloqueo ni purga). No existe endpoint de borrado.
- **Consecuencia:** `RETENIDA` y su fecha no impiden nada; una evidencia `ARCHIVADA` se puede volver `VIGENTE`. Nunca se borra nada (ni el archivo en disco ni la fila).
- **Recomendación:** definir con el requisito académico qué significa conservar; hasta entonces documentarlo como «solo informativo». Sin cambios.

## H-EVI-07. Sin cifrado en reposo

- **Evidencia:** `EvidenciaAlmacen.java:56` (`Files.write`) guarda los bytes sin cifrar; `AlmacenPrivado.java:17-18`: «que el sistema operativo la proteja (permisos del usuario del servicio) es responsabilidad del despliegue». `application.properties:94` reconoce «contenido sin validar y sin cifrar».
- **Consecuencia:** quien lea el volumen lee las evidencias; el respaldo del volumen (`docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md` fila 21) las incluye en claro.
- **Recomendación:** cifrado del volumen o cifrado de aplicación con clave por organización. Sin cambios.

## H-EVI-08. Archivo huérfano tras una caída

- **Evidencia:** `EvidenciaService.java:76-79`: el archivo se escribe **antes** de confirmar la transacción y se borra solo en `afterCompletion(STATUS_ROLLED_BACK)`; `EvidenciaAlmacen.java:66-74` (`.part` residual posible). Si el proceso muere entre ambos puntos, no hay quien borre.
- **Consecuencia:** archivos sin fila en `evidencias`; ocupan espacio y no son alcanzables por la API. No hay tarea de conciliación en el código.
- **Recomendación:** tarea de conciliación disco ↔ base. Sin cambios.

## H-EVI-09. Cambios de estado concurrentes

- **Evidencia:** `Evidencia` sin `@Version` (`Evidencia.java`); `EvidenciaService.java:132-136` lee, compara y escribe sin bloqueo.
- **Consecuencia:** dos cambios simultáneos: gana el último y ambos aparecen en historial y auditoría con su valor «de» leído (posiblemente inconsistente). Sin prueba.
- **Recomendación:** `@Version` o `SELECT … FOR UPDATE`. Sin cambios.

## H-EVI-10. Comentario obsoleto sobre el Bearer

- **Evidencia:** `evidenciasApi.ts:14` «Bytes con el Bearer (un enlace directo no puede enviarlo)»; `shared/api/http.ts:3` y `evidencias.test.tsx:139,150-151` confirman que la sesión es una cookie HttpOnly y que no se envía `Authorization`.
- **Recomendación:** corregir el comentario. Sin cambios. (Afecta solo a la documentación del código.)

## H-EVI-11. Memoria y límites de tamaño

- **Evidencia:** `EvidenciaController.java:58` (`archivo.getBytes()`), `EvidenciaAlmacen.java:85` (`readAllBytes`), `EvidenciaService.java:112` (hash sobre todo el arreglo); límites: 10 MB funcional (`EvidenciaValidador.MAX_BYTES`), 11 MB por archivo y 12 MB por petición (`application.properties:92-93`), umbral 12 MB (línea 95).
- **Consecuencia:** hasta ~10 MB en memoria por petición concurrente (y el doble en `descargar` con la copia del `ResponseEntity`: POR_VERIFICAR). Tres umbrales distintos para el mismo concepto, con dos puntos que producen `413 ARCHIVO_DEMASIADO_GRANDE`.
- **Recomendación:** documentar la relación entre los límites; si crece el tope, usar *streaming* y cálculo incremental del hash. Sin cambios.

## H-EVI-12. Lectura de `evidencias` desde `ia`

- **Evidencia:** `ia/repositorio/IaRepositorio.java:85-91` (SQL propio: `nombre_original`, `estado`); `ia/servicio/ChatService.java:736,811` solo con `EVIDENCIAS_LEER`; `ia/servicio/IaService.java:264,284,428`.
- **Consecuencia:** un cambio en la tabla obliga a revisar `ia`. El control de permisos de `EVIDENCIAS_LEER` está duplicado en el módulo de IA.
- **Recomendación:** un método de lectura expuesto por `evidencias`. Sin cambios.

## H-EVI-13. Huecos de pruebas

- **Evidencia:** `ARCHIVOS/08_PRUEBAS.md` §2 y §3.
- **Resumen:** sin prueba del `rollback` que borra el archivo, de la rama idempotente de `cambiarEstado`, de la concurrencia, de WebP positivo, de los números mágicos de pcapng, de la cookie/CSRF, del `ETag`, del incidente con borrado lógico ni de `EvidenciaService` con *mocks*. Nada se ejecutó en esta tarea.

## H-EVI-14. Sin cuota

- **Evidencia:** `EvidenciaService.registrar` (`:63-87`) no cuenta ni suma lo ya almacenado; no hay otra comprobación en el controlador.
- **Consecuencia:** un usuario con `EVIDENCIAS_GESTIONAR` (o una sesión robada) puede subir archivos de 10 MB sin límite de cantidad ni de espacio hasta llenar el disco. No se revisó si algún limitador de peticiones de `seguridad` cubre este endpoint (POR_VERIFICAR).
- **Recomendación:** cuota por organización e incidente. Sin cambios.

## H-EVI-15. Autorización sin `INCIDENTES_LEER`

- **Evidencia:** `EvidenciaController.java:50,65,71,78,93`: solo `PERM_EVIDENCIAS_*`. Análogo a H-RIE-06 de `../06_RIESGOS/04_HALLAZGOS.md`.
- **Consecuencia:** quien tenga `EVIDENCIAS_LEER` y conozca el UUID de un incidente propio puede listar y descargar sus evidencias sin ver el incidente. Se necesita conocer el UUID; la lista no devuelve datos del incidente.

## H-EVI-16. `min` del selector de fecha

- **Evidencia:** `EvidenciasPanel.tsx:177` (`min={new Date().toISOString().slice(0, 10)}`) frente a `:139` (`new Date(\`${hasta}T23:59:59\`)`, hora local).
- **Consecuencia:** cerca de la medianoche, la fecha UTC de hoy puede ser mañana o ayer en Bolivia (UTC−4): se puede ofrecer o impedir elegir «hoy» de forma incorrecta. El servidor valida «futura» de todos modos.

## H-EVI-17. Validación de contenido superficial

- **Evidencia:** `EvidenciaValidador.java:38-43`: PDF (`%PDF-`), PNG (8 bytes), JPEG (3 bytes), WebP (`RIFF`+`WEBP`) se reconocen solo por la cabecera.
- **Consecuencia:** un archivo con cabecera válida y cuerpo arbitrario se acepta (*polyglot*); no se analiza estructura ni contenido activo del PDF. La defensa es la entrega como adjunto (H-EVI-03).

## H-EVI-18. Lista blanca y evidencia legítima

- **Evidencia:** `EvidenciaValidador.java:14-20` y `:47-48`; `EvidenciasIT.java:198-202` (rechazo de `MZ`), `EvidenciaValidadorTest` (`PK\3\4`).
- **Observación:** muestras de malware, ejecutables y comprimidos (habituales en la respuesta a incidentes) no se pueden adjuntar. Es una decisión de seguridad coherente con los riesgos de H-EVI-03/17; **POR_VERIFICAR** si los requisitos académicos exigen soportarlos.

## H-EVI-19. Comentario sobre `nosniff`

- **Evidencia:** `EvidenciaController.java:76` dice «octet-stream + attachment + nosniff + CSP sandbox», pero el método (líneas 82–89) fija las otras tres; `X-Content-Type-Options` lo añade Spring Security por defecto (`SecurityConfig.java:58` solo configura `referrerPolicy`; `EvidenciasIT.java:150` comprueba que la cabecera llega con un único valor).
- **Consecuencia:** si alguien desactiva las cabeceras por defecto, la descarga perdería `nosniff` sin que el controlador lo advierta. POR_VERIFICAR la configuración completa de cabeceras.

## Discrepancias código ↔ documentación previa

- `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` **no se comparó** con el código en esta tarea (POR_VERIFICAR).
- No se detectó discrepancia entre el código y los comentarios de las clases salvo H-EVI-10 y H-EVI-19.

## Cómo explicarlo en voz alta (1 minuto)

«Revisé el módulo de evidencias sin cambiar código y encontré 19 observaciones: ninguna Alta ni Media. Los controles principales están: aislamiento por organización, tipo detectado por contenido, ruta que genera el servidor, huella SHA-256 que se verifica al descargar y descarga siempre como adjunto. Lo que queda son mejoras: la lista no pagina y hace una consulta por fila, los mensajes de error del frontend están escritos para logotipos, la inmutabilidad de los metadatos no está en la base, la retención es solo informativa y falta una cuota. Todo está sin corregir y con su evidencia de archivo y línea.»

## Preguntas difíciles

1. *¿Qué es lo más grave que encontraste?* Nada Alto ni Medio. Lo más relevante es H-EVI-04/H-EVI-05: la huella y los metadatos no están protegidos contra quien escriba directamente en la base, y H-EVI-03: el nombre puede conservar una extensión ejecutable.
2. *¿Por qué H-EVI-03 es solo Baja?* Exige un permiso privilegiado y que otra persona ejecute el archivo descargado; la entrega como adjunto y el CSP impiden que se ejecute en el navegador.
3. *¿Probaste los hallazgos?* No: se verificaron leyendo el código y las pruebas; los marcados PLAUSIBLE no se ejecutaron.
4. *¿La retención no hace nada?* Hoy es metadato: ni bloquea ni purga (H-EVI-06). Eso es lo que hace el código.

## Errores conceptuales a evitar

- Decir que el módulo está «validado» o que las pruebas se ejecutaron en esta tarea.
- Afirmar que el hash prueba autenticidad frente a quien controla la base (H-EVI-05).
- Presentar H-EVI-02 como un error del servidor: el servidor devuelve el código correcto; el defecto está en el texto del cliente.
