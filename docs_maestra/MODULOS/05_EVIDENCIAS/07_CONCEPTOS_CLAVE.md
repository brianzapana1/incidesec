# 05_EVIDENCIAS — Conceptos clave

> Glosario del bloque. Cada concepto tiene definición **simple**, definición **técnica** y su **aplicación en IncideSec** con la ruta del código. Primera aparición en negrita en el documento indicado. Verificado el 2026-11-25 en `main` (`2709d22`).

| # | Concepto | Definición simple | Definición técnica | En IncideSec | Primera aparición |
|--:|---|---|---|---|---|
| 1 | **Evidencia** | Un archivo que respalda lo ocurrido en un incidente | Fila de metadatos en `evidencias` + archivo en disco privado | `Evidencia`; no es una señal de correo o Wazuh | `ARCHIVOS/01` §0 |
| 2 | **Cadena de custodia** | Poder demostrar que nadie cambió la evidencia | Registro de quién, cuándo y con qué huella se guardó y se accedió | Archivo sin modificar, SHA-256, auditoría de alta y de cada descarga | `ARCHIVOS/04` §0.3 |
| 3 | **SHA-256** | Una «huella digital» de 64 caracteres del contenido | Función hash criptográfica de 256 bits; mismo contenido, misma huella | `EvidenciaService.sha256`; se calcula al subir y al descargar | `ARCHIVOS/04` §0.3 |
| 4 | **Metadatos** | Datos que describen el archivo | Nombre, tipo, tamaño, huella, estado, ruta | Tabla `evidencias` | `ARCHIVOS/01` §0.4 |
| 5 | **Entidad JPA** | Una clase que representa una fila | Clase `@Entity` que Hibernate persiste | `Evidencia`; nunca sale por la API | `ARCHIVOS/01` §0.4 |
| 6 | **`updatable = false`** | Campo que no se actualiza | Hibernate omite la columna en el `UPDATE` | 9 de las 12 columnas de `Evidencia` (las otras: `id`, `estado`, `retencion_hasta`); no es un trigger (H-EVI-04) | `ARCHIVOS/01` §0.4 |
| 7 | **Repositorio Spring Data / consulta derivada** | La consulta se escribe en el nombre del método | `findBy…And…OrderBy…Desc` se traduce a SQL | `EvidenciaRepository` | `ARCHIVOS/01` §0.4 |
| 8 | **Aislamiento por organización** | Cada empresa ve solo lo suyo | Organización de la sesión + filtro en consultas + FK compuestas + ruta del archivo | Cuatro cierres, `03_FLUJOS` E-08 | `ARCHIVOS/01` §0.4 |
| 9 | **404 uniforme** | «No existe» para lo ajeno y lo inexistente | No revelar la existencia de recursos de otra organización | `ApiException.noEncontrado` | `ARCHIVOS/04` §0.3 |
| 10 | **Almacenamiento privado** | Una carpeta que no es accesible desde la web | Directorio fuera del repositorio y de carpetas públicas | `INCIDESEC_EVIDENCIAS_DIR`, validado por `AlmacenPrivado` | `ARCHIVOS/02` §0.3 |
| 11 | **Ruta relativa generada por el servidor** | El cliente no elige dónde se guarda | `{org}/{inc}/{uuid}.dat` | `EvidenciaAlmacen.guardar` | `ARCHIVOS/02` §0.3 |
| 12 | **Path traversal** | Colar `../` para salir de la carpeta | Ruta que normaliza fuera del directorio permitido | Regex + `normalize()` + `startsWith` | `ARCHIVOS/02` §0.3 |
| 13 | **Movimiento atómico** | El archivo aparece completo o no aparece | `Files.move(..., ATOMIC_MOVE)` desde un temporal en la misma carpeta | `EvidenciaAlmacen.guardar` | `ARCHIVOS/02` §0.3 |
| 14 | **Fail-fast** | Fallar al arrancar si algo está mal | Excepción en el constructor que impide iniciar | Directorio relativo, dentro del repositorio o público | `ARCHIVOS/02` §0.3 |
| 15 | **Idempotente** | Repetirlo da el mismo resultado | Ejecutar varias veces equivale a una | `borrar`; la rama sin cambios de `cambiarEstado` | `ARCHIVOS/02` §0.3 |
| 16 | **Firma de archivo (*magic bytes*)** | Los primeros bytes delatan el formato | Secuencia fija al inicio del contenido | `%PDF-`, PNG, JPEG, WebP, pcap | `ARCHIVOS/03` §0.3 |
| 17 | **Lista blanca** | Solo se acepta lo permitido expresamente | Todo formato no reconocido se rechaza | `EvidenciaValidador.analizar` | `ARCHIVOS/03` §0.3 |
| 18 | **pcap / pcapng** | Captura de tráfico de red | Formatos de `tcpdump`/Wireshark con número mágico | `esPcap` | `ARCHIVOS/03` §0.3 |
| 19 | **UTF-8 válido** | Texto bien codificado | Decodificación estricta (`CodingErrorAction.REPORT`) | `esTextoUtf8` | `ARCHIVOS/03` §0.3 |
| 20 | **Punto de código Unicode** | Un carácter real | Entero Unicode; un emoji usa dos `char` | `nombreSeguro` recorta sin partir pares sustitutos | `ARCHIVOS/03` §0.3 |
| 21 | **Transacción (`@Transactional`)** | Todo se guarda o nada | Unidad atómica de la base gestionada por Spring | `registrar`, `descargar`, `cambiarEstado` | `ARCHIVOS/04` §0.3 |
| 22 | **`afterCompletion`** | Código que corre al terminar la transacción | `TransactionSynchronization` con `STATUS_COMMITTED/ROLLED_BACK/UNKNOWN` | Borra el archivo si hubo *rollback* | `ARCHIVOS/04` §0.3 |
| 23 | **Auditoría atómica** | Registrar el hecho dentro de la misma operación | `AuditoriaService.registrarAtomico` participa en la transacción del llamador | Tres eventos de evidencias | `ARCHIVOS/04` §0.3 |
| 24 | **Historial del incidente** | La bitácora que ve el equipo | `acciones_seguimiento` | `EVIDENCIA_REGISTRADA`, `EVIDENCIA_ESTADO` (sin nombre ni huella) | `ARCHIVOS/04` §0.3 |
| 25 | **Principal** | El usuario autenticado de la petición | `UsuarioAutenticado` | Fuente de la organización | `ARCHIVOS/04` §0.3 |
| 26 | **Flush** | Enviar los cambios a la base ya | `saveAndFlush` | Hace aflorar errores de FK/`CHECK` antes del historial | `ARCHIVOS/04` §0.3 |
| 27 | **DTO** | Un paquete de datos para la API | `record` inmutable distinto de la entidad | `EvidenciaResponse`, `CambiarEstadoRequest` | `ARCHIVOS/05` §0.4 |
| 28 | **`multipart/form-data`** | La forma de enviar archivos | Cuerpo HTTP en partes con nombre | Parte `archivo` | `ARCHIVOS/05` §0.4 |
| 29 | **`@PreAuthorize`** | Permiso exigido antes de entrar al método | Expresión SpEL sobre autoridades | `PERM_EVIDENCIAS_LEER` / `GESTIONAR` | `ARCHIVOS/05` §0.4 |
| 30 | **`Content-Disposition: attachment`** | «Descarga, no abras» | Cabecera que obliga a guardar el archivo | `EvidenciaController.descargar` | `ARCHIVOS/05` §0.4 |
| 31 | **`nosniff`** | El navegador no adivina el tipo | `X-Content-Type-Options: nosniff` | Lo añade Spring Security (H-EVI-19) | `ARCHIVOS/05` §0.4 |
| 32 | **CSP `sandbox`** | Aísla el documento descargado | `Content-Security-Policy: default-src 'none'; sandbox` | Defensa en profundidad | `ARCHIVOS/05` §0.4 |
| 33 | **`Cache-Control: no-store`** | No guardar en caché | Prohíbe almacenar la respuesta | Evidencias no quedan en cachés compartidas | `ARCHIVOS/05` §0.4 |
| 34 | **Bean Validation** | Reglas declarativas sobre el cuerpo | `@NotNull`, `@Pattern` con `@Valid` | `estado` en `CambiarEstadoRequest` | `ARCHIVOS/05` §0.4 |
| 35 | **FK compuesta** | Referencia con dos columnas | `FOREIGN KEY (a,b) REFERENCES t(a,b)` | `(organizacion_id, incidente_id)` | `ARCHIVOS/06` §2.3 |
| 36 | **`ON DELETE RESTRICT`** | No se borra lo que está en uso | La base rechaza el `DELETE` | Protege la evidencia | `ARCHIVOS/06` §2.3 |
| 37 | **`CHECK`** | Regla que la base obliga | Restricción evaluada en `INSERT`/`UPDATE` | Estado, huella, tamaño, retención | `ARCHIVOS/06` §2.3 |
| 38 | **`ddl-auto=validate`** | Hibernate solo comprueba | Verifica el mapeo contra el esquema | Detecta desajustes de `Evidencia` | `ARCHIVOS/06` §2.3 |
| 39 | **Umbral de archivo temporal** | Cuánto se procesa en memoria antes de ir a disco | `spring.servlet.multipart.file-size-threshold` | 12 MB > máximo: nada sin validar en el disco temporal | `ARCHIVOS/06` §2.3 |
| 40 | **TanStack Query** | Biblioteca que pide datos y los recuerda | `useQuery`/`useMutation` con caché por clave | `useEvidencias` | `ARCHIVOS/07` §0.2 |
| 41 | **Invalidar caché** | Pedir de nuevo | `invalidateQueries` | Tras alta o cambio de estado | `ARCHIVOS/07` §0.2 |
| 42 | **`FormData`** | Datos de un formulario con archivos | Objeto que se envía como multipart | `evidenciasApi.subir` | `ARCHIVOS/07` §0.2 |
| 43 | **`Blob` y `URL.createObjectURL`** | Bytes locales y una dirección temporal | Objeto binario y URL `blob:` | Descarga en el navegador | `ARCHIVOS/07` §0.2 |
| 44 | **Web Crypto (`crypto.subtle.digest`)** | Hash del navegador | API estándar de SHA-256 | `huella` | `ARCHIVOS/07` §0.2 |
| 45 | **Retención** | Hasta cuándo conservar | Campo `retencion_hasta` (solo metadato) | No bloquea nada (H-EVI-06) | `00_MAPA` §1 |
| 46 | **Estado de conservación** | Qué tan «viva» está la evidencia | `VIGENTE`, `RETENIDA`, `ARCHIVADA` | Sin máquina de estados | `00_MAPA` §4 |

## Cómo explicarlo en voz alta (1 minuto)

«Los conceptos centrales son tres. Cadena de custodia: poder demostrar que la evidencia no cambió, con la huella SHA-256 que se calcula al subir y se verifica al descargar. Aislamiento por organización: la organización sale de la sesión, no del cliente, y se impone en la consulta, en la base y en el disco. Y defensa en profundidad al entregar el archivo: siempre como adjunto, sin interpretación en el navegador. Cada concepto tiene su lugar exacto en el código.»

## Preguntas difíciles

1. *¿Diferencia entre `updatable = false` y un trigger?* El primero solo afecta a los `UPDATE` que genera Hibernate; un `UPDATE` por SQL lo ignora. El trigger lo impone la base para cualquier cliente (H-EVI-04).
2. *¿Por qué el temporal se crea en la misma carpeta del destino?* Para que `ATOMIC_MOVE` sea un renombrado dentro del mismo volumen; entre volúmenes no sería atómico.
3. *¿Qué es un *polyglot* y cómo se relaciona con la lista blanca?* Un archivo válido en dos formatos; como solo se mira la cabecera, un archivo con `%PDF-` y contenido arbitrario se acepta (H-EVI-17).
4. *¿Por qué `afterCompletion` y no `try/catch`?* Porque la transacción puede revertirse después de que el método termine, por ejemplo en el `COMMIT`.

## Errores conceptuales a evitar

- Decir que el hash es una firma o prueba de autoría.
- Decir que la retención «protege» la evidencia.
- Confundir *rollback* de la base con *rollback* del disco: el disco se compensa borrando.
