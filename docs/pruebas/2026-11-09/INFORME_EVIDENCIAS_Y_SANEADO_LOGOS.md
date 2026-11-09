# Informe de pruebas: módulo de Evidencias y saneado de logotipos

Fecha de ejecución: 9 de noviembre de 2026 (ejecuciones entre 01:46 y 01:48, hora local UTC-04:00).
Responsable: ingeniero de pruebas de IncideSec (agente `pruebas-incidesec`).
Entrega prioritaria: Etapa 3, jueves 12 de noviembre de 2026.

Todas las cifras de este informe provienen de la salida real de los comandos listados. No se modificó código ni pruebas. No se ejecutó bootstrap, migraciones, SQL ni scripts de `backend/sql/`.

## 1. Alcance

Se ejecutaron las suites completas (no solo los archivos nuevos) para detectar regresiones tras:

- Módulo de Evidencias (`com.incidesec.backend.evidencias`): registro, consulta, descarga privada, estado de conservación, auditoría e historial. Commits `e90f0de`, `6444a41` (panel en la interfaz) y `f885f93` (auditoría de descargas, historial sin nombre de archivo, endurecimiento del almacenamiento).
- Saneado de logotipos (módulo `organizaciones`): eliminación de EXIF/XMP y datos anexos, validación del directorio de almacenamiento. Commit `0a01499`.

Estado del repositorio al ejecutar: rama `main`, último commit `f885f93`. `git status` solo mostraba `.postman/` y `postman/` sin seguimiento (previo a este trabajo). Este informe es el único archivo nuevo.

## 2. Entorno

| Elemento | Valor |
|---|---|
| Sistema | Windows 11 Pro 10.0.26200 |
| Java | 21.0.9 LTS |
| Maven | 3.9.14 |
| Spring Boot | 4.1.2 (plugin `spring-boot:4.1.2`) |
| Surefire / Failsafe | 3.5.6 |
| Node | v24.18.0 |
| pnpm | 11.3.0 |
| Vitest | v5.1.0 |
| Base de datos de integración | `jdbc:postgresql://localhost:5432/Incidesec_test` (usuario `postgres`) |

Verificación del destino antes de ejecutar: `INCIDESEC_TEST_DB_URL` apuntaba a `Incidesec_test`; la contraseña estaba definida (no se imprimió). En el log de la integración, cada contexto Spring muestra `Database JDBC URL [jdbc:postgresql://localhost:5432/Incidesec_test]` y `Default catalog/schema: Incidesec_test/public`. La cadena `incidesec_dev` no aparece en ningún log (0 coincidencias en el log de unitarias ni en el de integración).

`INCIDESEC_JWT_SECRET` no estaba definida en la sesión. Las pruebas de integración pasaron igualmente (el secreto solo se exige para arrancar el servidor, según `backend/README.md` §3). No se arrancó el servidor.

## 3. Comandos y resultados reales

| # | Comando (directorio) | Resultado | Conteo real | Esperado de referencia | Duración |
|---|---|---|---|---|---|
| 1 | `mvn -B -ntp test` (`backend/`) | BUILD SUCCESS | 171 pruebas, 0 fallos, 0 errores, 0 omitidas, 27 clases | 171 | 5.633 s |
| 2 | `mvn -B -ntp verify -Pintegracion` (`backend/`) | BUILD SUCCESS | 154 pruebas, 0 fallos, 0 errores, 0 omitidas, 14 clases | 154 | 25.398 s |
| 3 | `pnpm exec tsc -b` (`frontend/`) | código de salida 0, sin errores | n/a | n/a | n/d |
| 4 | `pnpm lint` (`frontend/`, `eslint .`) | código de salida 0, sin avisos | n/a | n/a | n/d |
| 5 | `pnpm test` (`frontend/`, `vitest run`) | 8 archivos pasan de 8; 135 pruebas pasan de 135 | 135 | 135 | 28.27 s |
| 6 | `pnpm build` (`frontend/`) | código de salida 0, 2295 módulos transformados | n/a | n/a | 593 ms |

Los conteos coinciden con los esperados de referencia (171, 154, 135). Total verificado: 460 pruebas automáticas, todas en verde.

En `verify -Pintegracion`, Surefire reporta "Tests are skipped" y solo Failsafe ejecuta las `*IT`; los 154 son exclusivamente de integración.

### 3.1 Unitarias del backend por clase (171)

| Clase | Pruebas |
|---|---|
| `evidencias.EvidenciaAlmacenTest` | 4 |
| `evidencias.EvidenciaValidadorTest` | 4 |
| `GuardiaBdPruebasTest` | 5 |
| `incidentes.servicio.EstadoIncidenteTest` | 3 |
| `incidentes.servicio.IncidenteServiceTest` | 16 |
| `organizaciones.LogoAlmacenTest` | 2 |
| `organizaciones.LogoSanitizadorTest` | 5 |
| `organizaciones.LogoValidadorTest` | 5 |
| `riesgos.servicio.RiesgoServiceTest` | 13 |
| `seguridad.config.JwtConfigTest` | 6 |
| `seguridad.config.SecurityConfigTest` | 5 |
| `seguridad.mfa.MfaServiceTest` | 22 |
| `seguridad.mfa.SmtpMfaMailerTest` | 2 |
| `seguridad.PermisosCatalogoTest` | 1 |
| `seguridad.seguridad.SesionJwtConverterTest` | 7 |
| `seguridad.servicio.AuditoriaServiceTest` | 2 |
| `seguridad.servicio.AuthServiceTest` | 13 |
| `seguridad.servicio.BootstrapRunnerTest` | 3 |
| `seguridad.servicio.EmisorSesionTest` | 1 |
| `seguridad.servicio.LimitadorLoginTest` | 9 |
| `seguridad.servicio.PerfilTestGuardTest` | 2 |
| `seguridad.servicio.PoliticaPasswordTest` | 4 |
| `seguridad.servicio.RolAdminServiceTest` | 8 |
| `seguridad.servicio.SesionServiceTest` | 6 |
| `seguridad.servicio.UsuarioAdminServiceTest` | 18 |
| `seguridad.web.FugasDeSecretosTest` | 3 |
| `seguridad.web.LoginRequestValidationTest` | 2 |

Nota: el log contiene líneas `ERROR` (por ejemplo `EVIDENCIA_TAMANO_EXCESIVO`, `MFA: fallo de envio SMTP`, `Error no controlado correlacion=...`). Son registros esperados de pruebas que fuerzan rutas de error; la suite terminó sin fallos.

### 3.2 Integración por clase (154)

| Clase | Pruebas |
|---|---|
| `BackendApplicationIT` | 1 |
| `evidencias.EvidenciasIT` | 14 |
| `incidentes.IncidentesIT` | 16 |
| `organizaciones.OrganizacionIT` | 15 |
| `riesgos.RiesgosIT` | 19 |
| `seguridad.AdminIT` | 16 |
| `seguridad.AuditoriaBootstrapIT` | 9 |
| `seguridad.AuthIT` | 22 |
| `seguridad.FuerzaBrutaIT` | 6 |
| `seguridad.InactividadRealIT` | 1 |
| `seguridad.MfaDisponibilidadIT` | 4 |
| `seguridad.PoliticaPrivilegiosIT` | 13 |
| `seguridad.RolesAuditoriaIT` | 12 |
| `seguridad.SesionesIT` | 6 |

### 3.3 Frontend por archivo (135)

| Archivo | Pruebas |
|---|---|
| `src/features/admin/admin.test.tsx` | 28 |
| `src/features/organizacion/organizacion.test.tsx` | 28 |
| `src/features/auth/auth.test.tsx` | 27 |
| `src/features/evidencias/evidencias.test.tsx` | 17 |
| `src/features/incidents/incidents.test.tsx` | 16 |
| `src/shared/prefs.test.tsx` | 11 |
| `src/shared/lib/errores.test.ts` | 5 |
| `src/shared/ui/BackButton.test.tsx` | 3 |

Los conteos por archivo salieron de una segunda ejecución de `pnpm exec vitest run --reporter=json` (mismo conjunto de pruebas: 135 de 135 pasadas), porque la salida resumida de `pnpm test` no desglosa por archivo.

Bundle de `pnpm build`:

| Recurso | Tamaño | gzip |
|---|---|---|
| `dist/index.html` | 1.19 kB | 0.64 kB |
| `dist/assets/index-DQW1uRth.js` | 649.34 kB | 198.40 kB |
| `dist/assets/index-1sauq0hJ.css` | 33.21 kB | 9.44 kB |
| Fuentes `.woff2` (JetBrains Mono x5, Schibsted Grotesk x2) | 7.50 a 46.75 kB cada una | n/a |

Aviso real de Vite/Rolldown: el chunk JS supera 500 kB tras minificar (recomienda code-splitting). No es un fallo; queda como observación de rendimiento.

Mensajes `Not implemented: navigation to another Document` (2 veces) en `pnpm test`: provienen de jsdom al simular la descarga; no hicieron fallar ninguna prueba.

## 4. Cobertura funcional

La correspondencia nombre de prueba a requisito sale del código fuente de las pruebas ejecutadas. "Cubierto" significa que existe una aserción en una prueba que pasó; no se midió cobertura de líneas (no se ejecutó JaCoCo ni equivalente), por lo que no se informa porcentaje.

### 4.1 `EvidenciasIT` (14 pruebas, todas pasan)

| Prueba | Requisito evaluado |
|---|---|
| `sinTokenDa401` | Autenticación obligatoria: GET y POST sin token responden 401. |
| `registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria` | Asociación al incidente (`incidenteId`), SHA-256 en respuesta y en BD, MIME y tamaño, estado inicial `VIGENTE`, ruta privada y `organizacionId` no expuestos, un archivo en disco, una fila en `acciones_seguimiento` (`EVIDENCIA_REGISTRADA`) y una en `eventos_auditoria`. Lectura de lista y de detalle. |
| `descargaElArchivoIntactoComoAdjuntoSinInterpretarlo` | Descarga con bytes idénticos (cadena de custodia), `Content-Type: application/octet-stream`, `Content-Disposition: attachment`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, `X-Evidencia-Sha256`. |
| `lectoresNoGestionanYQuienNoTienePermisoNoVeNada` | Permisos: lector (`EVIDENCIAS_LEER`) lista y descarga, pero subir y cambiar estado dan 403; sin `EVIDENCIAS_LEER` listar y descargar dan 403; no se escribió archivo. |
| `unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` | Aislamiento A/B: la organización B recibe 404 al listar, leer, descargar, subir y cambiar estado sobre el incidente de A. Cruce incidente-evidencia: incidente propio de B con id de evidencia de A da 404, y evidencia de otro incidente de la misma organización A tampoco se alcanza por la URL de otro incidente. B no tiene archivos en disco. |
| `rechazaTiposNoPermitidosVaciosYDemasiadoGrandesSinDejarArchivos` | Tipos: ejecutable `MZ` con nombre `.pdf`, SVG con script, binario con NUL en `.txt` dan 415 (`TIPO_NO_PERMITIDO`); vacío da 400; 11 MB menos 1 byte da 413. Sin archivos ni filas residuales. Un `auth.log` de texto sí se acepta (`text/plain`). |
| `elNombreDelClienteNuncaDefineLaRutaDeAlmacenamiento` | Traversal: el nombre `../../../../etc/passwd.pdf` se reduce a `passwd.pdf`; la ruta en BD cumple `org/incidente/uuid.dat`. |
| `noSeAgreganEvidenciasAUnIncidenteCerradoPeroSePuedenConsultar` | Incidente cerrado (falso positivo): subir da 409 `INCIDENTE_CERRADO`; descarga y archivado siguen permitidos. |
| `cambiaElEstadoDeConservacionConValidacionesHistorialYAuditoria` | Estado de conservación: `RETENIDA` con fecha futura OK; `retencionHasta` con `ARCHIVADA` da 400; fecha pasada da 400; estado inválido (`BORRADA`) da 400; `ARCHIVADA` OK. Dos eventos de auditoría `EVIDENCIA_ESTADO_CAMBIADO` y dos acciones `EVIDENCIA_ESTADO`. |
| `unUsuarioNoPuedeFalsificarEntradasDelHistorialDeEvidencias` | Un usuario no puede crear acciones de tipo reservado `EVIDENCIA_REGISTRADA` o `EVIDENCIA_ESTADO` por la API de acciones (400 `TIPO_RESERVADO`). |
| `detectaArchivoAlteradoRutaManipuladaYArchivoFaltante` | Integridad: archivo alterado en disco da 500 `EVIDENCIA_NO_DISPONIBLE`; ruta manipulada (`../../secreto.dat`) da 500 sin filtrar la ruta; archivo ausente da 500 (pérdida de datos, no 404). |
| `cadaDescargaQuedaAuditadaYElHistorialNoRevelaElNombreDelArchivo` | Dos descargas generan dos eventos `EVIDENCIA_DESCARGADA` con el actor correcto. El historial visible para quien solo tiene `INCIDENTES_LEER` muestra `EVIDENCIA_REGISTRADA` pero no el nombre ni el prefijo del hash; ese usuario recibe 403 en el listado de evidencias. |
| `aceptaExactamente10MBYRechazaUnByteMasYLosExcesosDelContenedor` | Límite de tamaño: 10 MB exactos (10 x 1024 x 1024) se acepta con 201; 10 MB + 1 byte da 413; 12 MB da 413 con código `ARCHIVO_DEMASIADO_GRANDE`. Solo queda un archivo en disco. |
| `elNombreConCaracteresEspecialesSeEntregaCodificadoEnContentDisposition` | `Content-Disposition` con nombre con comillas y emoji: empieza por `attachment`, sin CR/LF, usa `filename*=`. |

La prueba de 12 MB corre contra MockMvc; no es una subida HTTP real a un servidor en escucha (ver sección 5).

### 4.2 `EvidenciaValidadorTest` (4) y `EvidenciaAlmacenTest` (4)

| Prueba | Requisito evaluado |
|---|---|
| `EvidenciaValidadorTest.clasificaPorContenido` | Clasificación por firma/contenido: PDF, PNG, JPEG, pcap, texto (`.LOG`), CSV, correo `.eml`. |
| `EvidenciaValidadorTest.rechazaEjecutablesScriptsYContenidoQueMiente` | Rechazo de `MZ`, SVG con extensión `.png`, script `#!/bin/sh`, NUL en `.txt`, UTF-8 inválido, ZIP. |
| `EvidenciaValidadorTest.validaVacioYTamano` | Vacío da `ARCHIVO_INVALIDO`; `MAX_BYTES + 1` da `ARCHIVO_DEMASIADO_GRANDE`. |
| `EvidenciaValidadorTest.nombreSeguroQuitaRutasControlYCaracteresPeligrosos` | Saneado de nombre: rutas Unix y Windows, `../..`, null, carácter bidireccional U+202E, caracteres de control y `<>`, tope de 255 caracteres sin partir pares sustitutos. |
| `EvidenciaAlmacenTest.rechazaDirectoriosRelativosDentroDelRepositorioOPublicos` | Directorio relativo, dentro del repositorio o bajo carpeta pública lanza `IllegalStateException`; vacío significa no configurado. |
| `EvidenciaAlmacenTest.guardaLeeBorraYNoPermiteLeerFueraDeSuOrganizacionEIncidente` | Guardar, leer y borrar (idempotente); la ruta no se lee con otra organización u otro incidente; traversal, ruta nula y fuera de patrón rechazados; tope de memoria da `ALMACENAMIENTO_FALLIDO`. |
| `EvidenciaAlmacenTest.sinDirectorioResponde503` | Sin directorio configurado, guardar da `ALMACENAMIENTO_NO_CONFIGURADO`. |
| `EvidenciaAlmacenTest.noDejaTemporalesTrasGuardar` | No quedan archivos `.part` tras guardar. |

### 4.3 Saneado de logotipos

`LogoSanitizadorTest` (5 pruebas):

| Prueba | Requisito evaluado |
|---|---|
| `jpegPierdeExifPeroConservaLaImagenYSusDimensiones` | EXIF (marcador GPS de prueba) y cadena `Exif` eliminados; imagen 120x80 decodifica y sigue siendo `image/jpeg`. |
| `pngPierdeDatosAnexosTrasIend` | Datos anexos tras IEND (`<script>`) eliminados; sigue siendo `image/png`. |
| `webpPierdeExifXmpYDatosPosterioresAlRiff` | WebP: sin EXIF, `XMP `, ni datos tras el RIFF; dimensiones 40x30 conservadas; banderas EXIF/XMP de VP8X apagadas. |
| `rechazaImagenesQueSoloTienenCabeceraValidaOCorrupta` | PNG con solo firma e IHDR da `ARCHIVO_INVALIDO`. |
| `rechazaWebpAnimadoOSinImagen` | WebP con bandera de animación da `TIPO_NO_PERMITIDO`. |

`LogoAlmacenTest` (2 pruebas): directorio relativo (`logos`, `../logos`) y dentro del repositorio o bajo carpeta `public` lanzan `IllegalStateException`; vacío significa deshabilitado; un directorio absoluto fuera del repositorio queda configurado.

`LogoValidadorTest` (5 pruebas) corre en la misma suite y pasa; no se detalla porque no es parte del cambio.

`OrganizacionIT` (15 pruebas, todas pasan). Relevantes para este alcance:

| Prueba | Requisito evaluado |
|---|---|
| `elLogoGuardadoNoConservaExifNiDatosAnexos` | A través de la API, el archivo guardado en disco (JPEG y PNG) no contiene la marca de GPS ni `<script>`; un PNG solo con cabecera da 400; solo queda 1 archivo por organización. |
| `subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas` | Ciclo completo de logotipo con auditoría, hash y sin filtrar rutas. |
| `rechazaSvgHtmlDisfrazadosVaciosYDemasiadoGrandes` | SVG/HTML disfrazados, vacíos y excesivos rechazados. |
| `unaOrganizacionNoVeNiHeredaElLogoDeOtra` | Aislamiento de logotipos entre organizaciones. |
| `rutaManipuladaOArchivoAlteradoNoSeSirven` | Integridad del logotipo servido. |
| `filaConRutaSinHashNoRompeLaLecturaYNoSeSirve` | Filas heredadas sin hash no se sirven. |

Las demás pruebas de `OrganizacionIT` (permisos, valores inválidos, CORS DELETE, preferencias MFA, aislamiento de configuración) también pasaron. En integración el directorio de logotipos es un directorio temporal del sistema (`Files.createTempDirectory`), fuera del repositorio; la regla "directorio fuera del repositorio" se verifica por separado en `LogoAlmacenTest`. El caso WebP se prueba solo a nivel unitario, no a través de la API.

### 4.4 `evidencias.test.tsx` (17 pruebas, todas pasan)

| Prueba (resumen) | Requisito evaluado |
|---|---|
| Sin permiso de lectura no muestra el panel ni consulta la API | Permisos en la interfaz. |
| Con lectura muestra solo las evidencias de la API, sin acciones de gestión | Panel de solo lectura. |
| Estado vacío; error de API traducido con reintento | Estados de carga y error. |
| Sube un archivo como multipart, confirma y relee la lista sin recargar | Flujo de subida. |
| Rechaza en el cliente archivos vacíos o mayores de 10 MB sin llamar al servidor | Validación de cliente. |
| Traduce los errores 415, 413, 503, 403, 404 y 409 al subir (6 pruebas) | Errores traducidos. |
| En incidente cerrado no ofrece agregar pero muestra las existentes | Regla de incidente cerrado. |
| Descarga con Bearer, verifica el SHA-256 localmente y avisa si no coincide | Verificación de integridad en el cliente. |
| Advierte cuando la huella descargada NO coincide con la registrada | Detección de manipulación. |
| Traduce el fallo de integridad (500 `EVIDENCIA_NO_DISPONIBLE`) al descargar | Error de integridad del servidor. |
| Cambia el estado de conservación: retener con fecha futura y archivar | Gestión de conservación. |
| Cambia de idioma sin recargar y conserva las evidencias | ES/EN sin recarga. |

Estas pruebas corren sin backend real (no se arrancó ningún servidor); las respuestas de la API son simuladas por la propia prueba.

## 5. LO QUE NO SE PROBÓ

Estas áreas no tienen evidencia ejecutada en esta corrida. No deben presentarse como validadas.

1. Navegador real: ninguna prueba de interfaz corrió en Chrome, Edge o Firefox. Vitest usa jsdom; la descarga real de un archivo (`Blob`, guardado) no se verificó. Existe una guía manual (`docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md`) que no se ejecutó.
2. Subida real de archivos grandes: los casos de 10 MB, 10 MB + 1 byte y 12 MB corren con MockMvc en memoria, no por un servidor HTTP en escucha con Tomcat, límites multipart del contenedor y red real. El "rechazo del contenedor" se simula, no se midió con una subida real.
3. Concurrencia: no hay pruebas de subidas, cambios de estado o descargas simultáneas ni de condiciones de carrera sobre el archivo y la fila de BD.
4. JPEG CMYK: no hay prueba con JPEG en espacio de color CMYK en el saneador de logotipos.
5. WebP con dimensiones incoherentes: no hay prueba de cabecera VP8X que declare dimensiones distintas a las del bitstream.
6. Pruebas de extremo a extremo (E2E): no hay pruebas que unan navegador, frontend, backend y base de datos.
7. Inicio de sesión real con los usuarios de laboratorio `lab-brian-a` y `lab-brian-b`: las pruebas de integración crean organizaciones, roles y usuarios propios; no se usaron esas cuentas ni se validó el aislamiento A/B con ellas.
8. Permisos `EVIDENCIAS_*` en los roles reales de `Incidesec_test`: las pruebas crean roles temporales con permisos explícitos. No se comprobó que los roles existentes de la base de laboratorio contengan `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR`. Esto depende de la migración/SQL propuesto y no fue verificado aquí.
9. Cuota por organización: no existe prueba de límite acumulado de almacenamiento ni de número de evidencias por organización (no se verificó si la funcionalidad existe).
10. Multipart en `%TEMP%` sin cifrar: no se evaluó dónde deja el contenedor los archivos temporales de la subida ni si se borran o se cifran. Adicionalmente, las clases `EvidenciasIT` y `OrganizacionIT` crean directorios con `Files.createTempDirectory` y no se observó limpieza posterior; al terminar había 19 entradas con prefijo `incidesec` en el directorio temporal del usuario (el recuento incluye el resultado de todas las corridas anteriores, no solo esta).

Otras limitaciones:

- No se midió cobertura de código (sin JaCoCo ni equivalente). No se reporta ningún porcentaje.
- No hay pruebas de usabilidad ni de accesibilidad automatizadas en esta corrida.
- No se probó rendimiento ni carga. El aviso de chunk de 649 kB queda sin atender.
- Las pruebas de integración escriben datos (organizaciones, usuarios, incidentes, evidencias) en `Incidesec_test`, que es la base autorizada para ello. No se verificó si esos datos se limpian después; no se tocó `incidesec_dev`.
- Persistencia de resultados: los logs completos de Maven y pnpm quedaron en el directorio temporal de la sesión (no versionados). Los resultados de este informe son reproducibles con los comandos de la sección 3. Los reportes de Surefire/Failsafe están en `backend/target/` (generados, normalmente no versionados).

## 6. Fallos encontrados

Ninguno en esta corrida: 0 fallos, 0 errores, 0 pruebas omitidas en las tres suites. No se modificó ninguna prueba ni regla de negocio.

## 7. Reproducción

```powershell
# backend/ (INCIDESEC_TEST_DB_URL debe apuntar a Incidesec_test; verificarlo antes)
mvn -B -ntp test
mvn -B -ntp verify -Pintegracion

# frontend/
pnpm exec tsc -b
pnpm lint
pnpm test
pnpm build
```
