# Informe de pruebas: configuracion de organizacion y pulido del frontend

Fecha de ejecucion: 2026-11-09. Responsable: agente `pruebas-incidesec`.
Commit base: `bb6a221` (`feat(organizaciones): configuracion de organizacion y logotipo privado`). El arbol de trabajo tenia cambios del frontend sin confirmar (ver estado en `git status`: AppLayout, routes, navigation, i18n, http.ts, ThemeProvider, themeContext, admin.test.tsx y la carpeta nueva `frontend/src/features/organizacion/`). Las pruebas se ejecutaron sobre ese arbol tal como estaba.

## 1. Alcance

- Backend: modulo `organizaciones` (configuracion de apariencia y logotipo privado), pruebas unitarias y de integracion, mas la suite completa existente como regresion.
- Frontend: pantalla de configuracion de organizacion (`organizacion.test.tsx`), pruebas del menu movil/barra lateral (`admin.test.tsx`) y la suite completa como regresion.
- No se modifico codigo de produccion ni pruebas. No se ejecuto bootstrap, migraciones, SQL ni scripts de `backend/sql/`.

## 2. Entorno

| Elemento | Valor |
|---|---|
| Fecha | 2026-11-09 |
| SO | Windows 11 Pro 10.0.26200 |
| JDK | Java 21.0.9 LTS (Oracle) |
| Maven | 3.9.14 |
| Node / pnpm | v24.18.0 / 11.3.0 |
| Vitest | `^5.1.0` (declarado en `package.json`) |
| Base de integracion | `INCIDESEC_TEST_DB_URL=jdbc:postgresql://localhost:5432/Incidesec_test`, usuario `postgres` (contrasena definida; no se registra). Verificado antes de ejecutar. |
| Evidencia del destino | La salida de `verify -Pintegracion` menciona `Incidesec_test` (8 veces) y ninguna vez `incidesec_dev`. |
| Directorio de logos en IT | Carpeta temporal `incidesec-logos-it-*` creada por la propia prueba, fuera del repositorio. |

## 3. Comandos y resultados reales

| # | Comando (directorio) | Resultado |
|---|---|---|
| 1 | `mvn -B -ntp test` (`backend/`) | exit 0, `BUILD SUCCESS`. Tests run: 157, Failures 0, Errors 0, Skipped 0 (24 clases) |
| 2 | `mvn -B -ntp verify -Pintegracion` (`backend/`) | exit 0, `BUILD SUCCESS`. Tests run: 139, Failures 0, Errors 0, Skipped 0 (13 clases *IT) |
| 3 | `pnpm exec tsc -b` (`frontend/`) | exit 0, sin salida |
| 4 | `pnpm lint` (`frontend/`) | exit 0 (`eslint .`), sin avisos |
| 5 | `pnpm exec vitest run --reporter=verbose` (`frontend/`) | exit 0. Test Files 7 passed (7), Tests 110 passed (110), duracion 28.45 s |
| 6 | `pnpm build` (`frontend/`) | exit 0 (`tsc -b && vite build`), 2292 modulos, build en 578 ms |

Notas:
- En el comando 2 el plugin surefire reporta "Tests are skipped" (el perfil `integracion` solo ejecuta failsafe). Las 157 unitarias provienen del comando 1; no se suman a las 139.
- `pnpm test` no se ejecuto por separado: se uso `vitest run --reporter=verbose`, que es el mismo runner con salida detallada (110/110).
- Registros completos de la sesion (no versionados): carpeta temporal de la sesion del agente (`mvn_test.log`, `mvn_it.log`, `vitest.log`, `build.log`).

### 3.1 Backend: conteos por clase

Unitarias (comando 1), clases del hito:

| Clase | Tests | Resultado |
|---|---|---|
| `organizaciones.LogoValidadorTest` | 5 | 5 OK |
| `organizaciones.LogoAlmacenTest` | 1 | 1 OK |
| Resto de la suite (22 clases) | 151 | OK |
| Total | 157 | 0 fallos, 0 errores, 0 omitidas |

Integracion (comando 2):

| Clase | Tests |
|---|---|
| `BackendApplicationIT` | 1 |
| `incidentes.IncidentesIT` | 16 |
| `organizaciones.OrganizacionIT` | 14 |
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
| Total | 139 (0 fallos, 0 errores, 0 omitidas) |

### 3.2 Frontend: conteos por archivo (Vitest)

| Archivo | Tests |
|---|---|
| `features/admin/admin.test.tsx` | 28 |
| `features/auth/auth.test.tsx` | 27 |
| `features/incidents/incidents.test.tsx` | 16 |
| `features/organizacion/organizacion.test.tsx` | 20 |
| `shared/lib/errores.test.ts` | 5 |
| `shared/prefs.test.tsx` | 11 |
| `shared/ui/BackButton.test.tsx` | 3 |
| Total | 110 (7 archivos, todos OK) |

Salida de `stderr` en Vitest: aparecen avisos de React del tipo "An update to RouterProvider inside a test was not wrapped in act(...)" (visto en `BackButton.test.tsx`; el resto de bloques `stderr` no se inspecciono uno por uno). No provocaron fallos. Se registran como ruido de pruebas, no corregido.

### 3.3 Bundle de produccion (`pnpm build`)

| Archivo | Tamano | gzip |
|---|---|---|
| `dist/assets/index-BE2sx34v.js` | 636.77 kB | 195.08 kB |
| `dist/assets/index-4D6lwYA7.css` | 33.08 kB | 9.40 kB |
| `dist/index.html` | 1.19 kB | 0.64 kB |
| Fuentes woff2 (7 archivos listados) | 7.50 a 46.75 kB cada una | n/a |

Aviso real de Vite: "Some chunks are larger than 500 kB after minification" (el JS principal, 636.77 kB). No hay code-splitting. No es un fallo; es una limitacion de rendimiento pendiente.

## 4. Cobertura funcional

### 4.1 `OrganizacionIT` (14 pruebas, API real con MockMvc sobre PostgreSQL `Incidesec_test`)

| Prueba | Requisito evaluado |
|---|---|
| `sinTokenDa401` | GET/PUT configuracion y GET logo exigen autenticacion (401) |
| `sinFilaDevuelveValoresDeLaPlataformaYElNombreDeLaOrganizacionAunSinPermisos` | Fallback: sin fila guardada devuelve colores `#1769E0`/`#0FB5CE`, modo `CLARO`, idioma `es-BO`, `personalizada=false`, nombre de la organizacion; leer no exige permiso |
| `actualizarExigePermisoYNoLoOtorgaALosLectores` | Permisos: usuario con solo `INCIDENTES_LEER` recibe 403 al guardar, subir y borrar logo; puede leer |
| `adminAutorizadoActualizaYQuedaAuditadoConElUsuario` | Guardado con `ORGANIZACION_CONFIGURAR`; `actualizada_por` = usuario; auditoria `CONFIGURACION_ORGANIZACION_ACTUALIZADA` (1); sin cambios reales no duplica auditoria; un cambio real la sube a 2; normaliza espacios del nombre |
| `nombreVisibleVacioVuelveAlNombreDeLaOrganizacion` | Nombre visible en blanco cae al nombre de la organizacion |
| `conservaPreferenciasExistentesComoElMfa` | Guardar no pisa `preferencias` (clave `mfa_correo`) |
| `rechazaValoresInvalidosSinTocarLaConfiguracion` | 400 para: color no hex, 5 digitos, `#GGGGGG`, inyeccion CSS (`#fff;}body{display:none`, `url(javascript:...)`), modo `AUTO`, idioma invalido o vacio, zona horaria inexistente, nombre de 161 caracteres, caracter de control, bidi override, espacio de ancho cero, color primario ausente. No se crea fila ni auditoria |
| `elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra` | Aislamiento A/B: `organizacionId` enviado en el cuerpo se ignora; B conserva valores de plataforma y sin fila; guardados independientes |
| `corsPermiteDeleteParaQuitarElLogoDesdeElOrigenConfigurado` | Preflight `OPTIONS` desde `http://localhost:5173` permite `DELETE` |
| `filaConRutaSinHashNoRompeLaLecturaYNoSeSirve` | Fila con ruta pero sin SHA-256: lectura 200 con `tieneLogo=false`; descarga 404 |
| `subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas` | Subida PNG 200 con nombre hostil `../../etc/passwd.png`; el servidor genera `<orgId>/<uuid>.png`; respuesta sin ruta ni nombre original ni orgId; mime guardado; 1 archivo; descarga con `Content-Type`, `X-Content-Type-Options: nosniff` (un solo valor), `Content-Security-Policy: default-src 'none'; sandbox`, `Content-Disposition: inline; filename="logo"` y `ETag`; bytes identicos; reemplazo por JPEG deja 1 archivo; auditoria `LOGO_ORGANIZACION_ACTUALIZADO` x2; borrado elimina el archivo (0), descarga 404, auditoria `LOGO_ORGANIZACION_RETIRADO` |
| `rechazaSvgHtmlDisfrazadosVaciosYDemasiadoGrandes` | SVG con script y HTML declarados como PNG: 415 `TIPO_NO_PERMITIDO`; PNG real con nombre `.svg` y tipo `image/svg+xml`: se acepta (manda el contenido); vacio 400; 600 KB: 413; ancho 5000: 422; los rechazados no dejan archivos |
| `unaOrganizacionNoVeNiHeredaElLogoDeOtra` | Aislamiento A/B del logo: B recibe 404; si la fila de B apunta al archivo de A, la comprobacion de pertenencia da 500 sin filtrar la ruta |
| `rutaManipuladaOArchivoAlteradoNoSeSirven` | Integridad SHA-256: archivo alterado en disco da 500 `LOGO_NO_DISPONIBLE`; path traversal en la columna (`../../secreto.png`) da 500 sin filtrar la ruta; archivo borrado da 404 |

Cobertura unitaria de apoyo:
- `LogoValidadorTest` (5): acepta PNG/JPEG/WebP por contenido y lee dimensiones; rechaza SVG, HTML, GIF, PDF; rechaza vacio, mayor a `MAX_BYTES`, dimensiones sobre `MAX_LADO` (PNG y JPEG), ancho 0; rechaza cabeceras truncadas o corruptas (PNG, JPEG, WebP); extension y content-type del cliente no influyen.
- `LogoAlmacenTest` (1): rechaza directorio relativo (`logos`, `../logos`); directorio vacio deshabilita la subida.

### 4.2 `organizacion.test.tsx` (20 pruebas, Vitest + Testing Library, API simulada)

Logica de identidad (2): calculo de contraste WCAG con umbral AA 4.5:1; conversion idioma/modo de BD con fallback seguro.

Configuracion (15):
- Solo lectura: sin permiso de edicion no hay boton de guardar ni campos editables.
- Fallback: sin configuracion guardada usa la apariencia estandar y no toca los tokens.
- Colores y contraste: aplica solo colores de marca con contraste suficiente y deja los semanticos intactos; un color sin contraste no se aplica; muestra el contraste y avisa; valida el hex en el cliente sin llamar al servidor.
- Idioma/tema por defecto: el nombre y el idioma de la organizacion se usan una vez y prevalece la eleccion guardada del usuario; si el usuario ya eligio idioma, no se cambia.
- Guardado sin recarga: guarda sin enviar `organizacionId`, confirma y actualiza el encabezado sin recargar ni cerrar sesion.
- Errores: 400, 403, 404 traducidos; 401 cierra sesion y vuelve al inicio de sesion; error al cargar permite reintentar.
- ES/EN: la pantalla cambia de idioma sin perder lo escrito.

Logotipo (3): rechaza en el cliente un formato no permitido sin enviar nada; sube un PNG como multipart, muestra vista previa autorizada y confirma; traduce el rechazo del servidor y pide confirmacion antes de quitar.

### 4.3 `admin.test.tsx`: menu movil (5 de las 28 pruebas)

El elemento probado es el menu movil de la barra lateral implementado como `<dialog>` modal (el enunciado lo llamo "drawer"):
- Es un dialogo modal, enfoca "Cerrar" y Escape lo cierra devolviendo el foco.
- Tab y Shift+Tab ciclan dentro del menu.
- Bloquea el scroll mientras esta abierto y lo restaura al cerrar.
- Se cierra al pulsar el fondo y al elegir un enlace.
- Barra lateral de escritorio: se contrae a iconos, conserva enlaces accesibles, persiste y se expande.

Las otras pruebas de `admin.test.tsx` (permisos 403, usuarios, roles, auditoria, etiquetas de permisos ES/EN) son regresion previa y pasaron.

## 5. Evidencia disponible

- Salidas completas de Maven y Vitest en la sesion de ejecucion (carpeta temporal, no versionada). Reproducibles con los comandos de la seccion 3.
- Fuentes de las pruebas: `backend/src/test/java/com/incidesec/backend/organizaciones/` y `frontend/src/features/organizacion/organizacion.test.tsx`, `frontend/src/features/admin/admin.test.tsx`.
- No se generaron reportes de cobertura (JaCoCo/v8). No se informa porcentaje de cobertura.

## 6. Errores y limitaciones observadas

- Ningun fallo en las 6 ejecuciones.
- Aviso de Vite por chunk de 636.77 kB (>500 kB).
- Avisos `act(...)` de React en stderr durante Vitest.
- Se observo que `IntegracionBase` no contiene limpieza evidente (no se encontro `@AfterEach`, `@AfterAll` ni `DELETE`); las IT crean organizaciones y usuarios nuevos en `Incidesec_test` en cada ejecucion. No se verifico el volumen acumulado ni se limpio nada. La base `incidesec_dev` no se uso.
- Varias pruebas de `OrganizacionIT` usan `MockMvc`, no un servidor HTTP real.
- Los conteos de las IT de logo usan cabeceras de imagen sinteticas (PNG de 33 bytes, JPEG minimo), no imagenes decodificables reales.
- La IT valida PNG y JPEG; WebP solo se prueba en `LogoValidadorTest` (cabecera VP8L sintetica), no por la API.
- La IT no comprueba auditoria en los intentos rechazados con 403 (solo el codigo de estado).

## 7. LO QUE NO SE PROBO

- Navegador real: ninguna prueba corre en Chrome/Firefox/Safari; Vitest usa jsdom.
- Responsive real en pixeles: el menu movil se probo por comportamiento en jsdom, no con anchos de pantalla reales ni capturas.
- Accesibilidad automatizada: no se ejecuto axe, Lighthouse ni lector de pantalla. Solo hay comprobaciones puntuales de foco, Tab, Escape y roles en pruebas unitarias.
- E2E: no hay pruebas de extremo a extremo (frontend contra backend real).
- Login real contra Spring Boot con `lab-brian-a` / `lab-brian-b`: no se hizo; las IT crean sus propios usuarios y tokens, y el frontend se probo con API simulada.
- Concurrencia: no hay pruebas de guardados o subidas simultaneas ni de condiciones de carrera.
- EXIF o archivos polyglot en logos: no hay casos; el validador solo lee la cabecera. Un archivo con cabecera valida y contenido malicioso posterior no esta cubierto.
- Subida real desde navegador (selector de archivos, `FormData` real, progreso): solo simulada en jsdom y `MockMultipartFile`.
- Permiso `ORGANIZACION_CONFIGURAR` en roles reales de `Incidesec_test`: las IT crean roles propios con ese permiso; no se verifico que los roles sembrados (por ejemplo ADMIN) lo incluyan en la base.
- Cobertura de codigo medida (JaCoCo, v8): no se midio.
- Carga/rendimiento, y revision de seguridad dinamica (pentest): fuera de alcance.
- Prueba de `pnpm test` por separado (se uso `vitest run`, equivalente).

## 8. Nota final de cifras (añadida por el documentador, 2026-11-09)

Esta nota no reejecuta nada ni reescribe las secciones anteriores. Las cifras finales del hito, comunicadas por el agente principal tras las últimas correcciones, son:
- Frontend (`pnpm test`): **118 pruebas en 7 archivos** (no 110). `organizacion.test.tsx` **28** (en el §3.2 figuraba 20, de una ejecución anterior a las correcciones) y `admin.test.tsx` **28**. Resto sin cambios: `auth.test.tsx` 27, `incidents.test.tsx` 16, `prefs.test.tsx` 11, `errores.test.ts` 5, `BackButton.test.tsx` 3. Suma: 118.
- Backend: sin cambios respecto al §3 (157 unitarias y 139 de integración, 0 fallos).
- `pnpm build`: bundle JS de ~637 kB (informe: 636.77 kB) con el aviso de más de 500 kB.
- Comprobación estática del documentador (solo lectura): `organizacion.test.tsx` tiene 23 llamadas `it(`/`it.each`, de las que dos son `it.each` de 3 y 4 casos; expandidas suman 21 + 3 + 4 = **28**, consistente con la cifra. `admin.test.tsx` tiene 26 llamadas estáticas; la cifra de 28 implica expansiones de `it.each` no verificadas (**POR VERIFICAR**). No se reejecutó Vitest.
- Lo que sigue sin probarse es el listado de la sección 7 de este informe, más HTTP real del módulo y Postman (no ejecutada).
