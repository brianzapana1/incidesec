# 05_EVIDENCIAS — Pruebas

> Verificado el 2026-11-25 en `main` (`2709d22`). Se **leyeron los cuerpos** de los cuatro archivos de pruebas del módulo; **ninguna prueba se ejecutó en esta tarea** (no se invocó Maven ni `pnpm`, ni se tocó PostgreSQL). Las clases compiladas de prueba (`backend/target/test-classes/.../evidencias/`) son del 2026-11-18 00:28, posteriores a las fuentes (último commit del directorio de pruebas: `5728ce7`, 2026-11-09).
>
> **Tres niveles que no se mezclan:**
> 1. **Descrita:** existe la prueba y se leyó su cuerpo (todas las de este documento).
> 2. **Ejecutada en esta tarea:** ninguna.
> 3. **Resultado histórico documentado por el proyecto** (no reverificado aquí): `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.2 y `docs/estado/ESTADO_ACTUAL.md` línea 1235 registran la integración del 2026-11-09 (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`): 154 ejecutadas, 0 fallos, 0 errores, 0 omitidas, con `EvidenciasIT` 14. `docs/estado/PLAN_TRABAJO_PENDIENTE.md` línea 663: «con pruebas automatizadas (`EvidenciasIT` 14, unitarias 8, `evidencias.test.tsx` 17); **no con HTTP real ni en navegador**». Esas cifras coinciden con el recuento de este documento (14, 8 y 17).

| Archivo | Tipo | Casos | Requiere |
|---|---|---:|---|
| `backend/src/test/java/com/incidesec/backend/evidencias/EvidenciaAlmacenTest.java` (68 líneas) | unitaria `*Test` | 4 | Sistema de archivos temporal (`@TempDir`); sin PostgreSQL |
| `.../EvidenciaValidadorTest.java` (65 líneas) | unitaria `*Test` | 4 | Nada |
| `.../EvidenciasIT.java` (321 líneas) | integración `*IT` sobre `IntegracionBase` | 14 | `Incidesec_test` (variables `INCIDESEC_TEST_DB_*`); directorio temporal propio |
| `frontend/src/features/evidencias/evidencias.test.tsx` (206 líneas) | Vitest + Testing Library con `fetch` simulado | 17 (11 `it` + `it.each` de 6) | Nada: **no es una prueba contra Spring Boot** (comentario de la línea 7) |
| Postman (`backend/postman/IncideSec.postman_collection.json`, carpeta «Evidencias», líneas 5505–5800) | 7 peticiones con *tests* de Postman | 7 | Servidor y credenciales; **no ejecutadas** |
| `RbacModulosNuevosIT` y `frontend/src/features/auth/rbac.test.tsx` | RBAC transversal | — | solo se citan (no se describen caso por caso): en `RbacModulosNuevosIT` las líneas 32–33, 76–97, 121–125 y 138–144 mencionan los permisos y los endpoints de evidencias (403 sin permiso, 401 sin token) |

## 1. `EvidenciaAlmacenTest` (4)

| # | Método | Qué comprueba | Cubre |
|--:|---|---|---|
| 1 | `rechazaDirectoriosRelativosDentroDelRepositorioOPublicos` | `new EvidenciaAlmacen("evidencias")` (relativa), una ruta bajo el directorio de trabajo (repositorio) y una bajo `.../www/ev` lanzan `IllegalStateException`; `new EvidenciaAlmacen("").configurado()` es `false` | ctor, `validarBase`, `configurado` |
| 2 | `guardaLeeBorraYNoPermiteLeerFueraDeSuOrganizacionEIncidente` | La ruta devuelta cumple `{org}/{inc}/{uuid}.dat`; `leer` devuelve los mismos bytes; otra organización, otro incidente, `../../x.dat`, `../../etc/passwd` y `null` → `ApiException`; con `maxBytes = 2` → código `ALMACENAMIENTO_FALLIDO`; tras `borrar`, `leer` → `null`; `borrar` repetido no falla | `guardar`, `leer`, `borrar`, `resolver` |
| 3 | `sinDirectorioResponde503` | `new EvidenciaAlmacen("").guardar(...)` → `ApiException` con código `ALMACENAMIENTO_NO_CONFIGURADO` | `guardar`, `resolver` |
| 4 | `noDejaTemporalesTrasGuardar` | Ningún archivo `.part` queda en la carpeta del incidente | `guardar` (`finally`) |

## 2. `EvidenciaValidadorTest` (4)

| # | Método | Qué comprueba |
|--:|---|---|
| 1 | `clasificaPorContenido` | `%PDF-1.7 …` con nombre `x.bin` → `application/pdf`; cabecera PNG → `image/png`; `FF D8 FF E0` → `image/jpeg`; cabecera pcap `D4 C3 B2 A1` (24 bytes) → `application/vnd.tcpdump.pcap`; `auth.LOG` → `text/plain`; `t.csv` → `text/csv`; `m.eml` → `message/rfc822` |
| 2 | `rechazaEjecutablesScriptsYContenidoQueMiente` | `MZ…` (`malware.exe`), SVG llamado `logo.png`, `#!/bin/sh` (`script.sh`), NUL en `.txt`, UTF-8 inválido en `.txt` y `PK\3\4` (`archivo.zip`) → `TIPO_NO_PERMITIDO` |
| 3 | `validaVacioYTamano` | `byte[0]` → `ARCHIVO_INVALIDO`; `MAX_BYTES + 1` → `ARCHIVO_DEMASIADO_GRANDE` |
| 4 | `nombreSeguroQuitaRutasControlYCaracteresPeligrosos` | `../../etc/passwd.pdf` → `passwd.pdf`; `C:\Users\a\x.pdf` → `x.pdf`; `../..` y `null` → `evidencia`; U+202E eliminado; carácter de control y `<>` eliminados; 400 caracteres → 255; recorte con emoji sin partir el par sustituto |

**No cubierto:** WebP (positivo), los otros cuatro números mágicos de pcap/pcapng, la extensión `json`, `extension()` de un nombre sin punto como prueba propia y un PNG/JPEG de menos de 8/3 bytes (H-EVI-13).

## 3. `EvidenciasIT` (14)

Configuración: un directorio temporal propio (`incidesec-evidencias-it-`) por clase, inyectado con `@DynamicPropertySource` en `incidesec.evidencias.directorio`; actores con `GESTOR = {INCIDENTES_LEER, INCIDENTES_CREAR, INCIDENTES_CAMBIAR_ESTADO, INCIDENTES_SEGUIMIENTO, EVIDENCIAS_LEER, EVIDENCIAS_GESTIONAR}`. Las peticiones llevan `Authorization: Bearer <token>` (el helper `token(u)` de `IntegracionBase`): la prueba no ejercita la **cookie HttpOnly** ni el CSRF (POR_VERIFICAR el código que acepta ambos; fuera del alcance del módulo).

| # | Método | Qué comprueba |
|--:|---|---|
| 1 | `sinTokenDa401` | `GET` y `POST` sin token → 401 |
| 2 | `registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria` | 201 con `incidenteId`, `nombreOriginal`, `mime=application/pdf`, `tamanoBytes`, `sha256` (calculado en la prueba), `estado=VIGENTE`, `subidaPor`, `subidaPorNombre`; **sin** `rutaPrivada` ni `organizacionId` y sin la ruta del directorio ni `.dat` ni el id de organización en el JSON; `sha256` en BD; 1 archivo en disco; 1 acción `EVIDENCIA_REGISTRADA` y 1 evento de auditoría; el listado y el detalle devuelven la evidencia |
| 3 | `descargaElArchivoIntactoComoAdjuntoSinInterpretarlo` | 200, `Content-Type: application/octet-stream`, `Content-Disposition` empieza con `attachment`, `X-Content-Type-Options: nosniff` (un valor), `Content-Security-Policy: default-src 'none'; sandbox`, `X-Evidencia-Sha256` y bytes idénticos |
| 4 | `lectoresNoGestionanYQuienNoTienePermisoNoVeNada` | Lector (`INCIDENTES_LEER` + `EVIDENCIAS_LEER`): lista y descarga 200; subir y cambiar estado → 403. Sin `EVIDENCIAS_LEER`: lista y descarga → 403. Sigue habiendo 1 archivo |
| 5 | `unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` | Otra organización: listar, detalle, archivo, subir y cambiar estado → 404; con su propio incidente y el id ajeno → 404 y lista vacía; 0 archivos de esa organización; evidencia de otro incidente de la misma organización → 404 |
| 6 | `rechazaTiposNoPermitidosVaciosYDemasiadoGrandesSinDejarArchivos` | `MZ…` con nombre `.pdf` → 415 `TIPO_NO_PERMITIDO`; SVG con `<script>` como `.png` → 415; NUL en `.txt` → 415; vacío → 400; `11 MiB - 1` → 413; sin archivos ni filas; un `auth.log` válido → 201 `text/plain` |
| 7 | `elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento` | `../../../../etc/passwd.pdf` → 201 con `nombreOriginal = passwd.pdf` y `ruta_privada` con la forma `{org}/{inc}/{uuid}.dat` |
| 8 | `noSeAgreganEvidenciasAUnIncidenteCerradoPeroSePuedenConsultar` | Incidente → `FALSO_POSITIVO`: subir → 409 `INCIDENTE_CERRADO`; descargar → 200; archivar → 200 |
| 9 | `cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria` | `RETENIDA` + fecha futura → 200; `ARCHIVADA` + fecha → 400; `RETENIDA` + fecha pasada → 400; `BORRADA` → 400; `ARCHIVADA` → 200 sin `retencionHasta`; 2 eventos `EVIDENCIA_ESTADO_CAMBIADO` y 2 acciones `EVIDENCIA_ESTADO` |
| 10 | `unUsuarioNoPuedeFalsificarEntradasDelHistorialDeEvidencias` | `POST /api/incidentes/{id}/acciones` con tipo `EVIDENCIA_REGISTRADA` o `EVIDENCIA_ESTADO` → 400 `TIPO_RESERVADO` |
| 11 | `detectaArchivoAlteradoRutaManipuladaYArchivoFaltante` | Archivo reescrito → 500 `EVIDENCIA_NO_DISPONIBLE`; `UPDATE` de `ruta_privada` a `../../secreto.dat` → 500 sin `secreto` ni la ruta base en el cuerpo; archivo borrado → 500 `EVIDENCIA_NO_DISPONIBLE` |
| 12 | `cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo` | 2 descargas → 2 eventos `EVIDENCIA_DESCARGADA` (con `actor_id`); quien solo tiene `INCIDENTES_LEER` ve `EVIDENCIA_REGISTRADA` en `/acciones` pero ni el nombre `nomina…` ni los 12 primeros caracteres del SHA-256; lista → 403 |
| 13 | `aceptaExactamente10MBYRechazaUnByteMasYLosExcesosDelContenedor` | 10 MiB exactos (con firma PDF) → 201; 10 MiB + 1 → 413; 12 MiB → 413 con `ARCHIVO_DEMASIADO_GRANDE`; 1 archivo en disco |
| 14 | `elNombreConCaracteresEspecialesSeEntregaCodificadoEnContentDisposition` | Nombre `informe "final" 😀.pdf` → `Content-Disposition` con `attachment`, sin `\r`/`\n` y con `filename*=` |

**No cubierto (H-EVI-13):** restauración del archivo huérfano tras `rollback` (`afterCompletion`); rama idempotente de `cambiarEstado`; concurrencia; `subidaPorNombre` nulo con datos reales; falta de la parte `archivo`; `retencionHasta` mal formado; CSRF y cookie; cabecera `ETag`; incidente con borrado lógico; `EVIDENCIAS_LEER` sin `INCIDENTES_LEER` con acceso permitido (H-EVI-15).

## 4. `evidencias.test.tsx` (17)

Ayudantes (`@/test/helpers`): `montar`, `simularApi`, `respuesta`, `perfilDe`, `LOGIN_OK`. Cada caso inicia sesión con un `fetch` simulado y navega a `/incidentes/i-1`. **Son pruebas del contrato en el cliente, no de Spring Boot.**

| # | Caso | Qué comprueba |
|--:|---|---|
| 1 | sin permiso de lectura no muestra el panel ni consulta la API | No hay región «Evidencias» y ninguna llamada a `/evidencias` |
| 2 | con lectura muestra solo las evidencias reales de la API | 2 tarjetas, SHA-256 completo, `2 KB`, «Subida por Ana Pérez» y «usuario no disponible», «Retenida»; sin botón de agregar ni selector; sin «ruta» ni «.dat» en el texto |
| 3 | estado vacío y error con reintento | 404 traducido «No se encontró lo que busca.»; «Reintentar» muestra «Este incidente aún no tiene evidencias.» |
| 4 | sube un archivo como multipart | `FormData` con la parte `archivo` (un `File`); sin `Content-Type` manual; mensaje «Evidencia registrada.»; la lista pasa a `(1)` sin recargar; un solo `login` |
| 5 | rechaza en el cliente vacíos y > 10 MB | «El archivo está vacío.» y «El archivo supera los 10 MB.»; 0 llamadas `POST` |
| 6–11 | `it.each` (6) traduce errores al subir | 415 `TIPO_NO_PERMITIDO`, 413 `ARCHIVO_DEMASIADO_GRANDE`, 503 `ALMACENAMIENTO_NO_CONFIGURADO`, 403 `ACCESO_DENEGADO`, 404 `NO_ENCONTRADO`, 409 `INCIDENTE_CERRADO`. **Los textos esperados de 415 y 413 son los de logotipos** («Use PNG, JPG o WebP», «512 KB»): la prueba fija el defecto H-EVI-02 |
| 12 | incidente cerrado | No ofrece agregar; muestra la nota «reábralo para agregar evidencias» y las evidencias existentes |
| 13 | descarga con cookies y verificación local | Sin `Authorization`, con `credentials: 'include'`; mensaje «La huella SHA-256 coincide» (el SHA se calcula en la prueba con `crypto.subtle`) |
| 14 | huella distinta | «NO coincide con la registrada» |
| 15 | 500 `EVIDENCIA_NO_DISPONIBLE` | «integridad no pudo verificarse» |
| 16 | cambia estado | `RETENIDA` con `2099-01-31` (envía `estado` y `retencionHasta` ≥ 2099); «Aplicar» deshabilitado sin cambios; luego `ARCHIVADA` sin `retencionHasta` |
| 17 | cambia de idioma sin recargar | «Evidence (1)», «Add evidence», conserva `captura.pdf` y «Current» |

(Los casos 6–11 son las seis filas del `it.each`; 11 `it` + 6 = 17.)

## 5. Postman (carpeta «Evidencias»; descrita, no ejecutada)

Requisitos del propio nombre de la carpeta: `EVIDENCIAS_LEER`/`EVIDENCIAS_GESTIONAR` y un `{{incidenteId}}` de un incidente **abierto**. Siete peticiones: «Subir evidencia (adjuntar un PDF o .txt pequeño)», «Listar evidencias del incidente», «Detalle de evidencia», «Descargar archivo (adjunto; se audita EVIDENCIA_DESCARGADA)» (con un *test* de `X-Evidencia-Sha256`), «Archivar evidencia», «Listar evidencias sin permiso (403)» y «Aislamiento: otra organizacion no ve la evidencia (404)». La variable `evidenciaId` se declara en la línea 66. No se ejecutó; cuando haya una ejecución real, registrarla aquí.

## 6. Cobertura documental vs. cobertura de pruebas

| Medida | Resultado | Significado |
|---|---|---|
| Cobertura **documental** de métodos | ver `../06_INDICE_METODOS_Y_COBERTURA.md` (53/53 del backend y 17/17 del frontend) | Todo método tiene sección A–J. **No** mide pruebas |
| Casos de prueba descritos | 4 + 4 + 14 + 17 = **39**, más 7 peticiones de Postman | Se leyeron los cuerpos |
| Cobertura de pruebas **medida** (JaCoCo, `vitest --coverage`) | **no medida** | No se ejecutó ninguna herramienta |
| Pruebas ejecutadas en esta tarea | **0** | — |
| Validado con HTTP real, navegador o Postman | **NO** (`PLAN_TRABAJO_PENDIENTE.md` línea 663) | — |

## 7. Cómo explicarlo en voz alta (1 minuto)

«Hay 39 casos automatizados del módulo: 4 del almacén, 4 del validador, 14 de integración contra la base de pruebas y 17 del panel con `fetch` simulado, además de siete peticiones de Postman. Las de integración cubren permisos, aislamiento entre organizaciones, tipos rechazados, límites de 10 MB, integridad, historial y auditoría. En esta tarea solo se leyeron: no se ejecutó ninguna. El proyecto documenta que la integración del 9 de noviembre dio 154 pruebas sin fallos, pero el módulo no está validado con HTTP real ni en navegador.»

## 8. Preguntas difíciles

1. *¿Qué prueba que las evidencias de otra organización no se leen?* `EvidenciasIT.unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` (cinco rutas con 404) y `EvidenciaAlmacenTest` (ruta de otra organización rechazada); descritas, no ejecutadas aquí.
2. *¿Por qué las pruebas de integración usan `Bearer` si el sistema usa cookie?* Es el mecanismo del *helper* `IntegracionBase`; la cookie y el CSRF no se ejercitan en este módulo (POR_VERIFICAR el soporte de ambos en el filtro).
3. *¿Qué no está probado?* `rollback` que borra el archivo, rama idempotente, concurrencia, WebP positivo, pcapng, `ETag` (H-EVI-13).
4. *¿Los 17 casos del frontend prueban el backend?* No: el comentario de la línea 7 lo aclara; usan `fetch` simulado.

## 9. Errores conceptuales a evitar

- Decir «las pruebas pasan» sin haberlas ejecutado: aquí se distinguen descrita, ejecutada e histórica.
- Confundir cobertura documental con cobertura de pruebas.
- Afirmar que Postman se ejecutó.
