# IncideSec — Etapa 3: Capítulo de pruebas y guía de evidencias

**Proyecto:** Sistema web para el registro, evaluación de riesgo y seguimiento trazable de incidentes tecnológicos de seguridad (IncideSec).
**Asignatura:** Taller de Grado II — Ingeniería de Sistemas, Universidad Católica Boliviana «San Pablo».
**Fecha de preparación y ejecución:** 2026-11-14.
**Base de pruebas:** `Incidesec_test` (PostgreSQL 18.3, localhost). No se utilizó `incidesec_dev`.

---

## 0. Ficha de control del documento

### 0.1 Estado de Git sobre el que se calcularon las líneas

- Rama `main`, último commit `0414eb5` (`docs(wazuh): corrige procedimiento del piloto Azure antes de ejecutarlo`).
- **Advertencia:** el árbol de trabajo contiene cambios **sin commit** del 2026-11-14 (sondeo automático de Wazuh y botón «Actualizar» del frontend) en: `WazuhPullService.java`, `FuenteRepositorio.java`, `SondeoWazuhProgramado.java` (nuevo), `application.properties`, `WazuhPullIT.java`, `SenalesPage.tsx`, `IncidentListPage.tsx`, `useSenales.ts`, `useIncidents.ts`, `FuenteFormDialog.tsx`, `Actualizar.tsx` (nuevo), `es.ts`, `en.ts`. Las líneas indicadas corresponden a ese árbol de trabajo. Si esos cambios se modifican o se confirman de otra forma, **las líneas de `WazuhPullService.java`, `WazuhPullIT.java`, `SenalesPage.tsx` e `IncidentListPage.tsx` pueden desplazarse**; las del resto de archivos no fueron modificadas.
- Las líneas se calcularon automáticamente (inicio = anotación `@Test` o declaración; fin = llave de cierre) y se revisaron por muestreo.

### 0.2 Inventario de pruebas existentes en el repositorio (no se documentan individualmente)

| Tipo | Cantidad existente | Ubicación |
|---|---:|---|
| Clases de prueba unitaria backend (`*Test.java`) | 61 | `backend/src/test/java` |
| Clases de prueba de integración backend (`*IT.java`) | 48 | `backend/src/test/java` |
| Métodos anotados `@Test`/`@ParameterizedTest` (backend, total) | 784 | `backend/src/test/java` |
| Archivos de prueba frontend (Vitest) | 23 | `frontend/src/**/*.test.ts(x)` |
| Especificaciones E2E (Playwright) | 5 | `frontend/e2e/*.spec.ts` |

De este universo se seleccionaron **45 casos** (15 unitarios, 10 de integración, 10 de regresión y 10 de usabilidad) con el criterio de la sección 5.

### 0.3 Ejecuciones reales realizadas el 2026-11-14 para este documento

| Ejecución | Comando real (desde la carpeta indicada) | Hora | Ejecutadas | Exitosas | Fallidas | Omitidas |
|---|---|---|---:|---:|---:|---:|
| E-1 Unitarias seleccionadas (15 PU + 4 métodos de regresión) | `backend`: `mvn -B -ntp test "-Dtest=<selección>" "-Dsurefire.failIfNoSpecifiedTests=false"` | 03:48 | 19 | 19 | 0 | 0 |
| E-2 Integración seleccionada (10 PI + 6 métodos de regresión) contra `Incidesec_test` | `backend`: `. .\scripts\entorno-pruebas.ps1` y `mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify "-Dit.test=<selección>"` | ≈03:49 | 16 | 16 | 0 | 0 |
| E-3 Suite unitaria completa del backend | `backend`: `mvn -B -ntp test` | 2026-11-14 (madrugada, antes de E-1) | 363 | 363 | 0 | 0 |
| E-4 Suite completa del frontend (Vitest) + `tsc -b` + `lint` | `frontend`: `pnpm exec tsc -b`, `pnpm lint`, `pnpm test -- --run` | 2026-11-14 (madrugada) | 319 | 319 | 0 | 0 |
| E-5 Vitest de incidentes, señales y fuentes | `frontend`: `pnpm exec vitest run src/features/incidents/incidents.test.tsx src/features/senales/senales.test.tsx src/features/fuentes/fuentes.test.tsx` | ≈03:49 | 40 | 40 | 0 | 0 |
| E-6 E2E de humo (Chromium, sin backend) | `frontend`: `pnpm exec playwright test e2e/humo.spec.ts --reporter=line` | 03:49 | 4 | 4 | 0 | 0 |
| E-7 WazuhPullIT completo (tras el cambio del sondeo automático) | `backend`: failsafe con `-Dit.test=WazuhPullIT` | 2026-11-14 (madrugada) | 9 | 9 | 0 | 0 |

**No ejecutado hoy:** suite completa de integración (`mvn -B -ntp verify -Pintegracion`; referencia anterior 406/406 del 2026-11-13), prueba de arranque del JAR (`probar-arranque.ps1`: el JAR estaba bloqueado por un backend de laboratorio en ejecución), E2E `real.spec.ts` (referencia 10/10 del 2026-11-13), `asistente.spec.ts`, `mfa-totp.spec.ts`, `plataforma.spec.ts` y Newman.

Las selecciones exactas de E-1 y E-2 figuran en el Anexo B.

---

# PARTE I — REDACCIÓN ACADÉMICA DEL CAPÍTULO

## 1. Introducción

El presente capítulo documenta el proceso de verificación funcional del sistema IncideSec, plataforma web multiempresa orientada al registro, la evaluación de riesgo y el seguimiento trazable de incidentes tecnológicos de seguridad en MYPES y PYMES bolivianas. La verificación se organiza en cuatro niveles complementarios: pruebas unitarias, pruebas de integración, pruebas de regresión y pruebas de usabilidad. Cada caso se vincula con un componente real del código fuente, con su ubicación exacta y, cuando está documentado, con el requisito funcional (RF) o no funcional (RNF) correspondiente.

El capítulo distingue de manera explícita cinco estados: **diseñado** (el caso está especificado), **implementado** (existe el código de prueba o la funcionalidad), **ejecutado** (se corrió y se registró su resultado), **validado** (se confirmó en condiciones reales o con usuarios) y **pendiente** (falta ejecución o validación). Esta distinción evita presentar como validadas funcionalidades que solo fueron probadas con datos sintéticos o simuladores.

## 2. Objetivo general de la validación

Verificar, mediante evidencia reproducible, que los componentes centrales de IncideSec —autenticación y sesiones, control de acceso por permisos, aislamiento entre organizaciones, registro y seguimiento de incidentes, evaluación de riesgo, gestión de evidencias, procesamiento de señales Wazuh y protección de credenciales— se comportan conforme a lo especificado, y que dicho comportamiento se conserva tras las modificaciones recientes del código.

### 2.1 Objetivos específicos

1. Comprobar de forma aislada las reglas de negocio y de seguridad de las clases críticas (pruebas unitarias).
2. Comprobar la cooperación entre controladores REST, servicios, repositorios y la base de datos PostgreSQL de pruebas (pruebas de integración).
3. Confirmar que comportamientos verificados previamente, en especial correcciones de defectos, no se degradaron tras los cambios del 2026-11-13 y 2026-11-14 (pruebas de regresión).
4. Preparar y sustentar escenarios de interacción del usuario con la interfaz real, distinguiendo la inspección heurística de la evaluación con usuarios (pruebas de usabilidad).

## 3. Alcance y entorno de pruebas

| Elemento | Valor verificado |
|---|---|
| Sistema operativo | Windows 11 Pro 10.0.26200 |
| Java | 21.0.9 (LTS) |
| Spring Boot | 4.1.2 (`ddl-auto=validate`, Flyway apagado) |
| Base de datos | PostgreSQL 18.3, base `Incidesec_test` (Esquema Académico 1.0: 47 tablas, 547 columnas, 115 FK, 144 índices, 29 triggers, verificado con consulta de solo lectura el 2026-11-13) |
| Frontend | React + TypeScript 6.0 + Vite, gestor pnpm |
| Pruebas backend | JUnit 5, Mockito, Spring Boot Test (MockMvc), Maven Surefire (`*Test`) y Failsafe (`*IT`, perfil `integracion`) |
| Pruebas frontend | Vitest + Testing Library (API simulada) y Playwright (Chromium) |
| Guardas de seguridad del entorno | `GuardiaBdPruebas` y `PerfilTestGuard` abortan si la base efectiva no es exactamente `Incidesec_test`; `entorno-pruebas.ps1` rechaza otro nombre |

**Fuera del alcance de esta ejecución:** el gateway SMTP real (no instalado), la evaluación cuantitativa del clasificador de IA (no existe un modelo validado ni etiquetas humanas), la evaluación con usuarios reales y pruebas de carga.

## 4. Herramientas utilizadas

| Herramienta | Uso en el capítulo |
|---|---|
| Maven 3 (Surefire/Failsafe) | Ejecución de pruebas unitarias y de integración del backend |
| JUnit 5 y Mockito | Aserciones y dobles de prueba en pruebas unitarias |
| Spring Boot Test / MockMvc | Peticiones HTTP a los controladores reales dentro del contexto Spring |
| PostgreSQL 18.3 | Persistencia real en pruebas de integración (`Incidesec_test`) |
| `SimuladorWazuh` (servidor HTTPS de prueba del proyecto) | Sustituye a Wazuh Indexer/Manager en `WazuhPullIT` (no es Wazuh real) |
| Vitest + Testing Library | Pruebas de componentes React con API simulada |
| Playwright (Chromium) | Pruebas extremo a extremo en navegador real |
| VS Code y PowerShell | Inspección de código y captura de evidencias |

## 5. Metodología de selección de casos

La selección no se basó en la facilidad de ejecución, sino en la criticidad funcional y de seguridad:

1. **Criticidad:** se priorizaron autenticación, MFA, sesiones, control de acceso, aislamiento multiempresa, incidentes, riesgo, evidencias, señales Wazuh y credenciales cifradas.
2. **Correspondencia con requisitos:** se vinculó cada caso con los identificadores de `docs/academico/MATRIZ_TRAZABILIDAD.md` (RF-01, RF-02, RF-07, RF-08, RF-10, RNF-01 a RNF-05, RNF-07, RNF-08). Cuando la matriz no asigna identificador, se indica «Pendiente de vinculación documental».
3. **Ejecutabilidad verificable:** todos los casos unitarios, de integración y de regresión se ejecutaron el 2026-11-14 con comandos registrados.
4. **No duplicación:** las pruebas de regresión protegen defectos corregidos o cambios concretos y no repiten los casos de integración.
5. **Honestidad del estado:** los escenarios de usabilidad se presentan como inspección heurística con apoyo de pruebas automatizadas de interacción; la evaluación con participantes queda pendiente.

## 6. Pruebas unitarias — introducción

Las pruebas unitarias verifican el comportamiento de una unidad de código (una clase o un método) aislada de sus dependencias externas. En IncideSec se utilizan para comprobar reglas criptográficas, validación de destinos de red, normalización de alertas, máquina de estados de incidentes, cálculo de riesgo, políticas de contraseñas, TOTP, limitación de intentos, protección CSRF y validación de archivos de evidencia. Ninguno de los 15 casos seleccionados requiere PostgreSQL ni servicios externos: los que tienen dependencias usan dobles de prueba (Mockito) o resolutores DNS simulados, lo que se indica en cada caso.

## 7. Pruebas de integración — introducción

Las pruebas de integración verifican la cooperación entre componentes: controlador REST, servicio transaccional, repositorio JPA/JDBC y base de datos PostgreSQL. En IncideSec se ejecutan contra la base `Incidesec_test` mediante MockMvc o un servidor HTTP real (`SesionHttpRealIT`). Cada prueba crea su propia organización de ensayo (`it-<aleatorio>.example`), lo que permite comprobar el aislamiento entre organizaciones sin datos compartidos. Las pruebas de Wazuh usan un simulador HTTPS (`SimuladorWazuh`), por lo que validan la integración interna, no la conexión con el servidor Wazuh real.

## 8. Pruebas de regresión — introducción

Las pruebas de regresión comprueban que funcionalidades ya verificadas siguen funcionando después de modificaciones. En este capítulo se documentan dos tipos: (a) pruebas que protegen correcciones de defectos específicos ya registrados (por ejemplo, la corrección M1 del commit `a85352a` o la corrección IA-01 del commit `7083a4e`), y (b) reejecuciones de suites completas cuyo resultado se compara con la línea base documentada del 2026-11-13 (`docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md` §10). Cuando no existe una referencia histórica verificable se declara como «reejecución actual».

## 9. Pruebas de usabilidad — introducción

Las pruebas de usabilidad evalúan si el usuario puede completar tareas reales con eficacia y comprensión. **En esta etapa no se realizaron sesiones con participantes**; por ello no se reportan tiempos, tasas de éxito ni satisfacción. Los diez escenarios se presentan como **inspección heurística preparada** sobre la interfaz real, apoyada en pruebas automatizadas de interacción (Vitest y Playwright) que sí se ejecutaron. La validación con usuarios queda pendiente y se proporciona una ficha de observación (§13.4).

---

# PARTE II — DESARROLLO DE LOS CASOS

Convenciones de rutas: `T/` = `backend/src/test/java/com/incidesec/backend/`; `M/` = `backend/src/main/java/com/incidesec/backend/`. Los comandos `code -g` usan la ruta completa relativa a la raíz del proyecto y deben ejecutarse desde la raíz (`C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec`).

**Comando base para ejecutar una prueba unitaria individual** (desde `backend`):
```powershell
mvn -B -ntp test "-Dtest=NombreClase#nombreMetodo" "-Dsurefire.failIfNoSpecifiedTests=false"
```
**Comando base para una prueba de integración individual** (desde `backend`, en la misma ventana):
```powershell
. .\scripts\entorno-pruebas.ps1
mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify "-Dit.test=NombreClase#nombreMetodo"
```
(Si no hay un backend en ejecución que bloquee `target\*.jar`, también sirve `mvn -B -ntp verify -Pintegracion "-Dit.test=NombreClase#nombreMetodo"`.)

**Captura del resultado de Maven:** debe verse la línea `Tests run: N, Failures: 0, Errors: 0, Skipped: 0 ... -- in com.incidesec...` y `BUILD SUCCESS`. Para la integración, la consola de PowerShell muestra el resumen; también puede capturarse `backend\target\failsafe-reports\failsafe-summary.xml`.

## 10. Sección A — Pruebas unitarias (15)

### PU-01 — Rechazo de credenciales V7 alteradas, con clave incorrecta o sustituidas entre filas

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que una credencial técnica cifrada (Wazuh Indexer/Manager) no puede descifrarse si el texto cifrado se altera, si se usa otra clave maestra o si se copia a otra organización, fuente, propósito o destino |
| Requisito | Pendiente de vinculación documental (fila «Credenciales de servicio salientes cifradas (V7; D-SEC-V7)», `MATRIZ_TRAZABILIDAD.md`); relacionado con RNF-01 |
| Componente | `CifradoCredenciales` (AES-256-GCM con datos asociados) |
| Técnica | Caja blanca; casos negativos de integridad criptográfica |
| Datos de entrada | Clave aleatoria de 32 bytes, secreto sintético, identificadores UUID aleatorios |
| Procedimiento | Cifrar; alterar un byte; descifrar con otra clave; descifrar con otro organización/fuente/propósito/destino |
| Resultado esperado | Excepción `Ilegible` en todos los casos negativos, sin revelar la causa |
| Resultado obtenido | Aprobado en E-1 (`CifradoCredencialesTest`: 3/3 métodos seleccionados, 0 fallos) |
| Estado | **Aprobado** |
| Interpretación | Demuestra que la etiqueta GCM y los datos asociados ligan cada secreto a su contexto: una credencial de la empresa A no puede reutilizarse para la empresa B ni enviarse a otro servidor, lo que materializa el aislamiento multiempresa en la capa criptográfica |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/servicio/CifradoCredencialesTest.java` · clase `CifradoCredencialesTest` · método `alteracionClaveIncorrectaYSustitucionEntreFilasFallan()` · **líneas 47–69** |
| Producción | `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CifradoCredenciales.java` · `descifrar()` **119–130**; `cifrar()` **104–117** |
| Ejecutar | `mvn -B -ntp test "-Dtest=CifradoCredencialesTest#alteracionClaveIncorrectaYSustitucionEntreFilasFallan" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/CifradoCredencialesTest.java:47"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/CifradoCredenciales.java:119"` |

**¿De dónde saco la captura?** Dos capturas. (1) VS Code: archivo de prueba, líneas 47–69, mostrando los `assertThrows` de cada caso negativo. (2) PowerShell en `backend`: ejecutar el comando y capturar `Tests run: 1, Failures: 0 ... CifradoCredencialesTest` y `BUILD SUCCESS`. No hay datos sensibles (claves aleatorias de la prueba). Nombre: `PU-01-cifrado-v7-integridad.png` (código) y `PU-01-cifrado-v7-integridad-ejecucion.png`. Carpeta: `docs/pruebas/evidencias/unitarias/`.

### PU-02 — Sin clave maestra no hay cifrado y una clave inválida aborta el arranque

| Campo | Contenido |
|---|---|
| Objetivo | Verificar el fallo seguro de V7: sin clave el servicio declara «no disponible»; una clave que no es base64 de 32 bytes impide arrancar |
| Requisito | Pendiente de vinculación documental (V7); RNF-01 |
| Componente | Constructor de `CifradoCredenciales` y validación de la clave |
| Técnica | Valores límite y entradas inválidas |
| Datos de entrada | Clave nula/vacía; cadenas no base64; base64 de longitud distinta de 32 bytes |
| Procedimiento | Construir el componente con cada entrada y comprobar disponibilidad o excepción |
| Resultado esperado | `disponible()==false` sin clave; `IllegalStateException` con clave inválida (sin incluir el valor) |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Garantiza que un error de configuración no se convierte en un almacenamiento de secretos débil: el sistema prefiere no arrancar a cifrar con una clave incorrecta |
| Prueba | `.../integraciones/servicio/CifradoCredencialesTest.java` · `sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque()` · **88–97** |
| Producción | `.../integraciones/servicio/CifradoCredenciales.java` · constructor `CifradoCredenciales(String, String)` **55–70** |
| Ejecutar | `mvn -B -ntp test "-Dtest=CifradoCredencialesTest#sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/CifradoCredencialesTest.java:88"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/CifradoCredenciales.java:55"` |

**¿De dónde saco la captura?** Una captura de VS Code con las líneas 88–97 y, si cabe en pantalla dividida, el constructor (55–70). La ejecución puede compartirse con PU-01 (misma clase). Nombre: `PU-02-clave-maestra-fallo-seguro.png`. **No abrir ni mostrar** `%LOCALAPPDATA%\IncideSec\credenciales-salientes.key`.

### PU-03 — Protección SSRF: rechazo de direcciones internas, metadatos de nube y formas engañosas

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que un administrador no puede hacer que el backend consulte loopback, redes privadas, 169.254.169.254, IPv6 locales o direcciones mapeadas |
| Requisito | RNF-01 (control de acceso; protección del servidor) |
| Componente | `DestinoSaliente.validar()` |
| Técnica | Partición de equivalencia sobre clases de direcciones prohibidas; resolutor DNS simulado |
| Datos de entrada | 13 nombres que resuelven a direcciones internas y 6 literales IP (`127.0.0.1`, `10.0.0.1:9200`, `169.254.169.254`, `[::1]`, `[fd00::1]`, `[::ffff:10.0.0.1]`) |
| Procedimiento | Validar cada URL y comprobar el código de rechazo |
| Resultado esperado | `DESTINO_INTERNO` para todos; `DESTINO_NO_RESUELVE` para un nombre inexistente |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Evidencia una defensa contra Server-Side Request Forgery, riesgo crítico en un sistema que se conecta a servidores Wazuh configurados por los clientes |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/DestinoSalienteTest.java` · `rechazaDireccionesInternasMetadatosYFormasEngananosas()` · **90–103** |
| Producción | `backend/src/main/java/com/incidesec/backend/integraciones/servicio/DestinoSaliente.java` · `validar()` **122–148** |
| Ejecutar | `mvn -B -ntp test "-Dtest=DestinoSalienteTest#rechazaDireccionesInternasMetadatosYFormasEngananosas" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/DestinoSalienteTest.java:90"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/DestinoSaliente.java:122"` |

**¿De dónde saco la captura?** Dos capturas: (1) VS Code, líneas 90–103 (lista de direcciones y aserciones); (2) VS Code, `DestinoSaliente.java` 122–148 (validación de esquema, puerto y dirección). Ejecución: PowerShell con el comando. Nombres: `PU-03-ssrf-direcciones-internas.png`, `PU-03-ssrf-validar-produccion.png`.

### PU-04 — Destino de laboratorio con IP fijada (Tailscale/CGNAT) sin DNS y con verificación TLS por nombre

| Campo | Contenido |
|---|---|
| Objetivo | Verificar la excepción controlada del operador: un destino `host:puerto=ip` se admite sin consultar DNS y conserva la verificación del certificado por nombre |
| Requisito | Pendiente de vinculación documental (D-WZ-01) |
| Componente | `DestinoSaliente.validar()` y `Confiable.de()` |
| Técnica | Caja blanca, caso positivo con restricción |
| Datos de entrada | Configuración `nombre:puerto=100.x.x.x` del operador |
| Procedimiento | Validar el destino configurado y comprobar dirección fijada y bandera de recurso administrado |
| Resultado esperado | Se devuelve la IP fijada; el nombre original se conserva para TLS |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Justifica técnicamente cómo IncideSec alcanza un Wazuh privado (red Tailscale) sin desactivar SSRF ni TLS, y sin exposición a DNS rebinding |
| Prueba | `.../integraciones/DestinoSalienteTest.java` · `unDestinoConIpFijadaCgnatSeAdmiteSinDnsYVerificaTlsContraElNombre()` · **189–197** |
| Producción | `.../integraciones/servicio/DestinoSaliente.java` · `validar()` **122–148** (líneas 138–145: recurso confiable e IP fijada) |
| Ejecutar | `mvn -B -ntp test "-Dtest=DestinoSalienteTest#unDestinoConIpFijadaCgnatSeAdmiteSinDnsYVerificaTlsContraElNombre" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/DestinoSalienteTest.java:189"` |

**¿De dónde saco la captura?** Una captura de VS Code, líneas 189–197. La ejecución se comparte con PU-03 (misma clase): capturar `Tests run: 2 ... DestinoSalienteTest`. Nombre: `PU-04-destino-ip-fijada.png`. No mostrar IP reales de la red Tailscale fuera de las que aparecen en el código de prueba.

### PU-05 — Normalización de una alerta Wazuh/Defender y escala de severidad técnica

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que una alerta de Wazuh se transforma en una señal con título, regla, agente, fecha y severidad técnica 0–100 derivada de `rule.level` (0–15) |
| Requisito | Pendiente de vinculación documental (fila «Ingesta de señales, núcleo», `MATRIZ_TRAZABILIDAD.md`) |
| Componente | `WazuhNormalizador.normalizar()` |
| Técnica | Caja negra con alerta de ejemplo del laboratorio |
| Datos de entrada | JSON de alerta Defender sintético |
| Procedimiento | Normalizar y comparar cada campo |
| Resultado esperado | Campos técnicos correctos; severidad = `round(nivel × 100 / 15)` (código, línea 88) |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Explica por qué en la interfaz aparecen severidades como 20 (nivel 3) o 47 (nivel 7): es la escala técnica de Wazuh reescalada, **no** el riesgo P × I de la empresa |
| Prueba | `.../integraciones/WazuhNormalizadorTest.java` · `normalizaUnaAlertaDeDefenderConSusCamposTecnicos()` · **70–87** |
| Producción | `.../integraciones/servicio/WazuhNormalizador.java` · `normalizar()` **52–99** (línea 88: escala) |
| Ejecutar | `mvn -B -ntp test "-Dtest=WazuhNormalizadorTest#normalizaUnaAlertaDeDefenderConSusCamposTecnicos" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java:70"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhNormalizador.java:88"` |

**¿De dónde saco la captura?** Dos capturas de VS Code: prueba (70–87) y producción con la línea 88 visible. Nombre: `PU-05-normalizacion-wazuh.png`, `PU-05-escala-severidad.png`.

### PU-06 — Identidad estable de la alerta para deduplicación

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que la identidad de una señal es el identificador de la alerta y no el agente, la regla ni el nombre |
| Requisito | Pendiente de vinculación documental («Ingesta de señales, núcleo… deduplicación e idempotencia») |
| Componente | `WazuhNormalizador.normalizar()` |
| Técnica | Comparación de alertas que difieren en un solo atributo |
| Datos de entrada | Pares de alertas con mismo/distinto `id` |
| Procedimiento | Normalizar y comparar el identificador externo |
| Resultado esperado | Mismo `id` ⇒ misma identidad; otro `id` ⇒ otra identidad |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Fundamenta la deduplicación de señales: reconsultar Wazuh no duplica registros, lo que es indispensable para el sondeo periódico |
| Prueba | `.../integraciones/WazuhNormalizadorTest.java` · `laIdentidadEsElIdDeLaAlertaYNoElAgenteNiLaReglaNiElNombre()` · **102–113** |
| Producción | `.../integraciones/servicio/WazuhNormalizador.java` · `normalizar()` **52–99** |
| Ejecutar | `mvn -B -ntp test "-Dtest=WazuhNormalizadorTest#laIdentidadEsElIdDeLaAlertaYNoElAgenteNiLaReglaNiElNombre" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java:102"` |

**¿De dónde saco la captura?** Una captura de VS Code, líneas 102–113. Ejecución compartida con PU-05. Nombre: `PU-06-identidad-deduplicacion.png`.

### PU-07 — Máquina de estados del incidente: transiciones prohibidas

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que un incidente no salta etapas (NUEVO → CERRADO), no retrocede desde CERRADO y no transita a sí mismo |
| Requisito | Pendiente de vinculación documental (fila «Registro de incidentes de seguridad», `MATRIZ_TRAZABILIDAD.md:35`) |
| Componente | `EstadoIncidente.puedePasarA()` |
| Técnica | Tabla de decisión de transiciones |
| Datos de entrada | Pares (estado origen, estado destino) |
| Procedimiento | Evaluar `puedePasarA` para pares prohibidos y para cada estado consigo mismo |
| Resultado esperado | `false` en todos los casos |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Asegura la coherencia del ciclo de vida del incidente y, por tanto, la trazabilidad del seguimiento |
| Prueba | `.../incidentes/servicio/EstadoIncidenteTest.java` · `transicionesProhibidasYNingunEstadoPasaASiMismo()` · **22–28** |
| Producción | `.../incidentes/servicio/EstadoIncidente.java` · `puedePasarA()` **24–26** |
| Ejecutar | `mvn -B -ntp test "-Dtest=EstadoIncidenteTest#transicionesProhibidasYNingunEstadoPasaASiMismo" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/incidentes/servicio/EstadoIncidenteTest.java:22"` · `code -g "backend/src/main/java/com/incidesec/backend/incidentes/servicio/EstadoIncidente.java:15"` |

**¿De dónde saco la captura?** Una captura en pantalla dividida: prueba (22–28) y `EstadoIncidente.java` desde la línea 15 (`siguientes()` y `puedePasarA()`). Nombre: `PU-07-estados-incidente.png`.

### PU-08 — Cálculo de riesgo P × I y nivel tomado del modelo

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que la evaluación guarda puntuación = probabilidad × impacto y el nivel de la celda del modelo, con auditoría |
| Requisito | RF-07 (evaluación de riesgo), RF-08 (matriz 5×5) |
| Componente | `RiesgoService.evaluar()` |
| Técnica | Prueba con dobles (Mockito) del repositorio y de la auditoría |
| Datos de entrada | P = 4, I = 5, justificación con espacios |
| Procedimiento | Evaluar y verificar la llamada al repositorio y a la auditoría |
| Resultado esperado | `insertar(..., 4, 5, 20, "CRITICO", "Justificacion")` y evento `RIESGO_EVALUADO` con `NIVEL:CRITICO,P:4,I:5` |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Demuestra que el riesgo oficial lo calcula el backend y que el nivel sale del modelo versionado, no de un valor fijo en el código |
| Prueba | `.../riesgos/servicio/RiesgoServiceTest.java` · `usaPuntuacionPxIYElNivelDeLaCeldaDelModelo()` · **62–68** |
| Producción | `.../riesgos/servicio/RiesgoService.java` · `evaluar()` **61–80** |
| Ejecutar | `mvn -B -ntp test "-Dtest=RiesgoServiceTest#usaPuntuacionPxIYElNivelDeLaCeldaDelModelo" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/riesgos/servicio/RiesgoServiceTest.java:62"` · `code -g "backend/src/main/java/com/incidesec/backend/riesgos/servicio/RiesgoService.java:61"` |

**¿De dónde saco la captura?** Dos capturas de VS Code (prueba 62–68 y producción 61–80). Nombre: `PU-08-riesgo-pxi.png`, `PU-08-riesgo-evaluar-produccion.png`.

### PU-09 — Sin modelo de riesgo vigente la evaluación responde 409

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que no se evalúa riesgo con un modelo inexistente |
| Requisito | RF-07, RF-08 |
| Componente | `RiesgoService.evaluar()` y `matriz()` |
| Técnica | Caso negativo con doble del repositorio |
| Datos de entrada | `modeloVigente` vacío |
| Procedimiento | Evaluar y consultar la matriz |
| Resultado esperado | HTTP 409 con código `MODELO_NO_CONFIGURADO` |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Explica el estado observado en la interfaz: la organización Laboratorio A no tiene un modelo cargado y el módulo Riesgos informa «no configurado» en lugar de mostrar una matriz decorativa (ver hallazgo H-02) |
| Prueba | `.../riesgos/servicio/RiesgoServiceTest.java` · `sinModeloVigenteDa409()` · **85–92** |
| Producción | `.../riesgos/servicio/RiesgoService.java` · `matriz()` **55–59**; `evaluar()` **61–80** |
| Ejecutar | `mvn -B -ntp test "-Dtest=RiesgoServiceTest#sinModeloVigenteDa409" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/riesgos/servicio/RiesgoServiceTest.java:85"` |

**¿De dónde saco la captura?** Una captura de VS Code (85–92); ejecución compartida con PU-08. Nombre: `PU-09-riesgo-sin-modelo.png`.

### PU-10 — Longitud mínima de contraseña de 15 caracteres no relajable

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que el mínimo del sistema (15) prevalece aunque una fila antigua de la política tenga 12 |
| Requisito | RNF-03 (seguridad de contraseñas; marcado «POR VERIFICAR» en la matriz) |
| Componente | `PoliticaPassword.validar()` |
| Técnica | Valores límite (14, 15) |
| Datos de entrada | Política con `longitud_minima = 12`; contraseñas de 14 y 15 caracteres |
| Procedimiento | Validar ambas |
| Resultado esperado | 14 rechazada; 15 aceptada |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Demuestra que la regla de seguridad la impone la aplicación aunque la base todavía admita 12 (diferencia V3 documentada, D-DB-44) |
| Prueba | `.../seguridad/servicio/PoliticaPasswordTest.java` · `elMinimoDelSistemaEs15YNoLoBajaUnaFilaAntiguaConValor12()` · **61–69** |
| Producción | `.../seguridad/servicio/PoliticaPassword.java` · `validar()` **56–68** |
| Ejecutar | `mvn -B -ntp test "-Dtest=PoliticaPasswordTest#elMinimoDelSistemaEs15YNoLoBajaUnaFilaAntiguaConValor12" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/servicio/PoliticaPasswordTest.java:61"` · `code -g "backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaPassword.java:56"` |

**¿De dónde saco la captura?** Dos capturas de VS Code (prueba y producción) más la ejecución en PowerShell. Las contraseñas del código son sintéticas. Nombre: `PU-10-politica-password-15.png`.

### PU-11 — TOTP conforme a los vectores oficiales RFC 6238

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que el generador TOTP produce los códigos de los vectores de prueba de la RFC 6238 (SHA-1) |
| Requisito | RF-01 (segundo factor: TOTP) |
| Componente | `Totp.generar()` |
| Técnica | Pruebas por vectores normativos |
| Datos de entrada | Secreto y marcas de tiempo del anexo B de la RFC 6238 |
| Procedimiento | Generar cada código y comparar |
| Resultado esperado | Códigos idénticos a los publicados |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Garantiza la interoperabilidad con aplicaciones autenticadoras estándar sin criptografía propia |
| Prueba | `.../seguridad/mfa/TotpTest.java` · `vectoresRfc6238Sha1()` · **19–29** |
| Producción | `.../seguridad/mfa/Totp.java` · `generar(byte[], long, int)` **41–54** |
| Ejecutar | `mvn -B -ntp test "-Dtest=TotpTest#vectoresRfc6238Sha1" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/mfa/TotpTest.java:19"` · `code -g "backend/src/main/java/com/incidesec/backend/seguridad/mfa/Totp.java:41"` |

**¿De dónde saco la captura?** Una captura de VS Code (19–29) y la ejecución. Los secretos del vector son públicos (RFC). Nombre: `PU-11-totp-rfc6238.png`.

### PU-12 — Un código TOTP ya usado no se acepta de nuevo

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar la protección contra reutilización de un código dentro de su ventana |
| Requisito | RF-01 (TOTP); RNF-02 (sesiones seguras) |
| Componente | `Totp.verificar()` |
| Técnica | Secuencia de estados (último paso usado) |
| Datos de entrada | Código válido y último paso consumido |
| Procedimiento | Verificar el mismo código dos veces; verificar uno de un paso posterior |
| Resultado esperado | Segundo uso rechazado; solo se acepta un paso estrictamente mayor |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Mitiga ataques de repetición de un código interceptado |
| Prueba | `.../seguridad/mfa/TotpTest.java` · `unPasoYaUsadoNoSeAceptaDeNuevoSoloUnoEstrictamenteMayor()` · **43–52** |
| Producción | `.../seguridad/mfa/Totp.java` · `verificar()` **65–74** |
| Ejecutar | `mvn -B -ntp test "-Dtest=TotpTest#unPasoYaUsadoNoSeAceptaDeNuevoSoloUnoEstrictamenteMayor" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/mfa/TotpTest.java:43"` · `code -g "backend/src/main/java/com/incidesec/backend/seguridad/mfa/Totp.java:65"` |

**¿De dónde saco la captura?** Una captura de VS Code en pantalla dividida (prueba 43–52 y `verificar()` 65–74). Nombre: `PU-12-totp-no-reutilizable.png`.

### PU-13 — Tope global por cuenta frente a fuerza bruta distribuida

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que un ataque desde 100 IP distintas no supera el máximo de intentos de la cuenta |
| Requisito | RNF-02 (sesiones seguras); RF-01 (autenticación) |
| Componente | `LimitadorLogin.reservarTodos()` |
| Técnica | Simulación de ataque distribuido |
| Datos de entrada | 100 IP; cupos: 20 por IP, 5 por cuenta+IP, 30 por cuenta |
| Procedimiento | Reservar intentos desde cada IP y contar los concedidos |
| Resultado esperado | Exactamente 30 concedidos |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Demuestra que la protección no depende solo de la dirección de origen, que un atacante puede rotar |
| Prueba | `.../seguridad/servicio/LimitadorLoginTest.java` · `elTopeGlobalDeLaCuentaFrenaUnAtaqueDistribuidoDesdeMuchasIp()` · **77–85** |
| Producción | `.../seguridad/servicio/LimitadorLogin.java` · `reservarTodos()` **73–84** |
| Ejecutar | `mvn -B -ntp test "-Dtest=LimitadorLoginTest#elTopeGlobalDeLaCuentaFrenaUnAtaqueDistribuidoDesdeMuchasIp" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/servicio/LimitadorLoginTest.java:77"` · `code -g "backend/src/main/java/com/incidesec/backend/seguridad/servicio/LimitadorLogin.java:73"` |

**¿De dónde saco la captura?** Una captura de VS Code (77–85 con el `assertEquals(30, concedidos)`) y la ejecución. Nombre: `PU-13-limitador-fuerza-bruta.png`.

### PU-14 — Protección CSRF: origen en lista exacta

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que solo se aceptan peticiones no seguras desde orígenes exactamente permitidos |
| Requisito | RNF-02 (cookie HttpOnly con CSRF) |
| Componente | `ProteccionCsrf.origenPermitido()` |
| Técnica | Partición de equivalencia (origen exacto, subdominio, puerto distinto, esquema distinto) |
| Datos de entrada | Cabeceras `Origin` variadas |
| Procedimiento | Evaluar cada origen contra la lista |
| Resultado esperado | Solo el origen exacto es aceptado |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Protege la sesión basada en cookie contra solicitudes forjadas desde sitios de terceros |
| Prueba | `.../seguridad/seguridad/ProteccionCsrfTest.java` · `originDebeEstarEnLaListaExacta()` · **24–33** |
| Producción | `.../seguridad/seguridad/ProteccionCsrf.java` · `origenPermitido()` **49–61** |
| Ejecutar | `mvn -B -ntp test "-Dtest=ProteccionCsrfTest#originDebeEstarEnLaListaExacta" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrfTest.java:24"` · `code -g "backend/src/main/java/com/incidesec/backend/seguridad/seguridad/ProteccionCsrf.java:49"` |

**¿De dónde saco la captura?** Una captura de VS Code (24–33) y la ejecución. Nombre: `PU-14-csrf-origen.png`.

### PU-15 — Validación de evidencias: ejecutables, scripts y contenido que miente

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que la clasificación de un archivo se basa en su contenido y no en la extensión declarada |
| Requisito | RF-10 (seguimiento de acciones y evidencias); RNF-05 (integridad) |
| Componente | `EvidenciaValidador.analizar()` |
| Técnica | Archivos maliciosos sintéticos |
| Datos de entrada | Ejecutable con nombre `.pdf`, scripts, contenido incoherente |
| Procedimiento | Analizar cada archivo |
| Resultado esperado | Rechazo con excepción controlada |
| Resultado obtenido | Aprobado en E-1 |
| Estado | **Aprobado** |
| Interpretación | Evita que el repositorio de evidencias se convierta en un vector de distribución de malware entre los usuarios de la organización |
| Prueba | `backend/src/test/java/com/incidesec/backend/evidencias/EvidenciaValidadorTest.java` · `rechazaEjecutablesScriptsYContenidoQueMiente()` · **35–43** |
| Producción | `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaValidador.java` · `analizar()` **34–49** |
| Ejecutar | `mvn -B -ntp test "-Dtest=EvidenciaValidadorTest#rechazaEjecutablesScriptsYContenidoQueMiente" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/evidencias/EvidenciaValidadorTest.java:35"` · `code -g "backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaValidador.java:34"` |

**¿De dónde saco la captura?** Una captura de VS Code (35–43) y la ejecución. Nombre: `PU-15-evidencias-contenido.png`.

**Captura de síntesis recomendada (unitarias):** ejecutar en `backend` el comando completo de E-1 (Anexo B) y capturar las 12 líneas `Tests run: ... -- in com.incidesec...` junto con `Tests run: 19, Failures: 0, Errors: 0, Skipped: 0` y `BUILD SUCCESS`. Nombre: `PU-00-ejecucion-unitarias-seleccionadas.png`.

## 11. Sección B — Pruebas de integración (10)

Todas se ejecutaron en E-2 contra **PostgreSQL real** (`Incidesec_test`) con el contexto Spring completo. PI-10 sustituye Wazuh por `SimuladorWazuh`. Precondición común: ejecutar `. .\scripts\entorno-pruebas.ps1` en `backend` (carga la contraseña cifrada con DPAPI sin imprimirla y verifica que la base sea `Incidesec_test`).

### PI-01 — Inicio de sesión por dominio con almacenamiento exclusivo del hash de la sesión

| Campo | Contenido |
|---|---|
| Objetivo | Verificar el flujo completo de login y que la base guarda solo el hash del token de sesión |
| Módulos integrados | `AuthController` → `AuthService` → repositorios de usuarios y sesiones → PostgreSQL |
| Requisitos | RF-01, RNF-02 |
| Precondiciones | Organización y usuario de prueba creados por la propia prueba |
| Entrada | Dominio, correo y contraseña sintéticos |
| Procedimiento | `POST` de login; consulta de la tabla de sesiones |
| Esperado | 200, token emitido; en BD solo el hash |
| Obtenido | Aprobado (E-2, `AuthIT` 3/3 seleccionados) |
| Estado | **Aprobado** |
| Interpretación | Si la base de datos se filtrara, los tokens de sesión no serían reutilizables |
| Prueba | `backend/src/test/java/com/incidesec/backend/seguridad/AuthIT.java` · `loginPorDominioDevuelveTokenYGuardaSoloElHash()` · **32–53** |
| Producción | `backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuthService.java` · `login()` **62–118** |
| Ejecutar | `mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify "-Dit.test=AuthIT#loginPorDominioDevuelveTokenYGuardaSoloElHash"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/AuthIT.java:32"` · `code -g "backend/src/main/java/com/incidesec/backend/seguridad/servicio/AuthService.java:62"` |

**¿De dónde saco la captura?** (1) VS Code, prueba 32–53; (2) PowerShell con el resultado `Tests run: 1 ... AuthIT` y `BUILD SUCCESS`. No mostrar la línea donde `entorno-pruebas.ps1` pide contraseña (no la imprime, pero conviene recortar). Nombre: `PI-01-login-hash-sesion.png`, `PI-01-ejecucion.png`. Carpeta: `docs/pruebas/evidencias/integracion/`.

### PI-02 — Bloqueo tras cinco fallos con HTTP 429 y `Retry-After`

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar la limitación de intentos de autenticación a través de la API real |
| Módulos | Filtro/limitador de login → `AuthService` → respuesta HTTP |
| Requisitos | RF-01, RNF-02 |
| Entrada | Seis intentos con contraseña incorrecta |
| Esperado | Quinto fallo con 401; sexto intento con 429 y cabecera `Retry-After` |
| Obtenido | Aprobado (E-2) |
| Estado | **Aprobado** |
| Interpretación | Complementa PU-13 a nivel de sistema: la protección actúa en la frontera HTTP |
| Prueba | `.../seguridad/AuthIT.java` · `quintoFallo_pasaYSextoIntentoDa429ConRetryAfter()` · **253–266** |
| Producción | `.../seguridad/servicio/LimitadorLogin.java` · `reservarTodos()` **73–84**; `AuthService.login()` **62–118** |
| Ejecutar | `... "-Dit.test=AuthIT#quintoFallo_pasaYSextoIntentoDa429ConRetryAfter"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/AuthIT.java:253"` |

**¿De dónde saco la captura?** VS Code (253–266) y ejecución. Nombre: `PI-02-bloqueo-429.png`.

### PI-03 — Cookies de sesión reales: HttpOnly, CSRF y origen

| Campo | Contenido |
|---|---|
| Objetivo | Verificar sobre un servidor HTTP real que la cookie de sesión tiene atributos seguros y que las peticiones no seguras exigen token CSRF y origen permitido |
| Módulos | Servidor embebido real → filtros de sesión y CSRF → `AuthService` |
| Requisitos | RNF-02 |
| Entrada | Login y peticiones con/sin `X-XSRF-TOKEN` y `Origin` |
| Esperado | Cookie `HttpOnly`; sin CSRF u origen válido, rechazo |
| Obtenido | Aprobado (E-2) |
| Estado | **Aprobado** |
| Interpretación | Es la prueba más cercana al navegador: no usa MockMvc sino un puerto HTTP real |
| Prueba | `.../seguridad/SesionHttpRealIT.java` · `loginEmiteCookiesConAtributosRealesYLaSesionFuncionaSoloConCsrfYOrigen()` · **55–100** |
| Producción | `.../seguridad/seguridad/ProteccionCsrf.java` · `origenPermitido()` **49–61** |
| Ejecutar | `... "-Dit.test=SesionHttpRealIT#loginEmiteCookiesConAtributosRealesYLaSesionFuncionaSoloConCsrfYOrigen"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/SesionHttpRealIT.java:55"` |

**¿De dónde saco la captura?** VS Code (55–100, puede requerir dos capturas por longitud) y ejecución. Nombre: `PI-03-cookies-csrf.png`.

### PI-04 — Registro de incidente con código correlativo, historial y auditoría

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar el alta de incidente extremo a extremo en el backend |
| Módulos | `IncidenteController` → `IncidenteService.crear()` → JPA → tablas de incidentes, acciones de seguimiento y auditoría |
| Requisitos | Pendiente de vinculación documental («Registro de incidentes de seguridad», `MATRIZ_TRAZABILIDAD.md:35`); RNF-04 |
| Entrada | Título y descripción válidos |
| Esperado | 201; código `INC-xxxxxx`; estado `NUEVO`; historial y evento de auditoría |
| Obtenido | Aprobado (E-2, `IncidentesIT` 3/3 seleccionados) |
| Estado | **Aprobado** |
| Interpretación | Demuestra la trazabilidad desde el primer instante del ciclo de vida del incidente |
| Prueba | `.../incidentes/IncidentesIT.java` · `registrarIncidenteDevuelveCodigoEstadoNuevoYGeneraHistorialYAuditoria()` · **69–84** |
| Producción | `.../incidentes/servicio/IncidenteService.java` · `crear()` **63–75** |
| Ejecutar | `... "-Dit.test=IncidentesIT#registrarIncidenteDevuelveCodigoEstadoNuevoYGeneraHistorialYAuditoria"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/incidentes/IncidentesIT.java:69"` · `code -g "backend/src/main/java/com/incidesec/backend/incidentes/servicio/IncidenteService.java:63"` |

**¿De dónde saco la captura?** VS Code prueba + producción, y ejecución. Nombre: `PI-04-registro-incidente.png`.

### PI-05 — Aislamiento: un incidente de otra organización responde 404 en todas las operaciones

| Campo | Contenido |
|---|---|
| Objetivo | Verificar que un usuario no puede leer, modificar, cambiar de estado ni registrar acciones sobre incidentes ajenos |
| Módulos | Controlador → servicio (organización de la sesión) → repositorio filtrado por organización |
| Requisitos | RNF-01 |
| Entrada | Incidente de la organización A; usuario de la organización B |
| Esperado | 404 en cada operación, sin revelar existencia |
| Obtenido | Aprobado (E-2) |
| Estado | **Aprobado** |
| Interpretación | Es la evidencia central del modelo multiempresa: la organización efectiva sale de la sesión, nunca del cliente |
| Prueba | `.../incidentes/IncidentesIT.java` · `incidenteInexistenteODeOtraOrganizacionDa404EnTodasLasOperaciones()` · **131–146** |
| Producción | `.../incidentes/servicio/IncidenteService.java` · `obtener()` **94–97** |
| Ejecutar | `... "-Dit.test=IncidentesIT#incidenteInexistenteODeOtraOrganizacionDa404EnTodasLasOperaciones"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/incidentes/IncidentesIT.java:131"` |

**¿De dónde saco la captura?** VS Code (131–146) y ejecución. Nombre: `PI-05-aislamiento-incidentes-404.png`.

### PI-06 — Evidencia asociada al incidente con hash SHA-256, historial y auditoría

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar el registro de una evidencia digital con integridad verificable |
| Módulos | `EvidenciaController` (multipart) → `EvidenciaService.registrar()` → almacén privado en disco → PostgreSQL |
| Requisitos | RF-10, RNF-05 |
| Entrada | Archivo de texto sintético |
| Esperado | 201; SHA-256 calculado; historial de custodia y auditoría |
| Obtenido | Aprobado (E-2) |
| Estado | **Aprobado** |
| Interpretación | Sustenta la cadena de custodia: la huella permite demostrar que la evidencia no fue alterada |
| Prueba | `backend/src/test/java/com/incidesec/backend/evidencias/EvidenciasIT.java` · `registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria()` · **119–140** |
| Producción | `backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaService.java` · `registrar()` **63–87** |
| Ejecutar | `... "-Dit.test=EvidenciasIT#registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/evidencias/EvidenciasIT.java:119"` · `code -g "backend/src/main/java/com/incidesec/backend/evidencias/servicio/EvidenciaService.java:63"` |

**¿De dónde saco la captura?** VS Code prueba + producción y ejecución. Nombre: `PI-06-evidencia-sha256.png`.

### PI-07 — Evaluación de riesgo persistida con puntuación, nivel, evaluador, justificación y versión del modelo

| Campo | Contenido |
|---|---|
| Objetivo | Verificar la evaluación 5×5 con persistencia real y trazabilidad |
| Módulos | `RiesgoController` → `RiesgoService.evaluar()` → `evaluaciones_riesgo`, `modelos_riesgo`, `matriz_riesgo_celdas`, auditoría |
| Requisitos | RF-07, RF-08, RNF-04 |
| Precondición | La propia prueba crea un modelo vigente de 25 celdas en su organización de ensayo |
| Entrada | Probabilidad, impacto y justificación |
| Esperado | Evaluación guardada con P × I, nivel de la celda, evaluador, justificación, versión y evento de auditoría |
| Obtenido | Aprobado (E-2) |
| Estado | **Aprobado** (en organización de ensayo; ver H-02 para Laboratorio A) |
| Interpretación | Demuestra que el módulo Riesgos está implementado y probado; su habilitación en una organización real depende de cargar y aprobar el modelo |
| Prueba | `backend/src/test/java/com/incidesec/backend/riesgos/RiesgosIT.java` · `evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion()` · **204–218** |
| Producción | `.../riesgos/servicio/RiesgoService.java` · `evaluar()` **61–80** |
| Ejecutar | `... "-Dit.test=RiesgosIT#evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/riesgos/RiesgosIT.java:204"` |

**¿De dónde saco la captura?** VS Code (204–218) y ejecución. Nombre: `PI-07-evaluacion-riesgo.png`.

### PI-08 — Aislamiento de señales entre organizaciones

| Campo | Contenido |
|---|---|
| Objetivo | Comprobar que la bandeja y el detalle de señales solo muestran datos de la organización de la sesión |
| Módulos | `SenalController` → `SenalService.listar()`/`detalle()` → `senales` |
| Requisitos | RNF-01 |
| Entrada | Señales en dos organizaciones de ensayo |
| Esperado | Cada usuario ve solo las suyas; detalle ajeno 404 |
| Obtenido | Aprobado (E-2, `SenalesIT` 2/2 seleccionados) |
| Estado | **Aprobado** |
| Interpretación | Las alertas técnicas de una empresa (equipos, IP, eventos) no se exponen a otra |
| Prueba | `backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java` · `aislamientoEntreOrganizaciones()` · **241–266** |
| Producción | `backend/src/main/java/com/incidesec/backend/senales/servicio/SenalService.java` · `listar()` **70–90**; `detalle()` **92–99** |
| Ejecutar | `... "-Dit.test=SenalesIT#aislamientoEntreOrganizaciones"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java:241"` · `code -g "backend/src/main/java/com/incidesec/backend/senales/servicio/SenalService.java:70"` |

**¿De dónde saco la captura?** VS Code prueba + producción y ejecución. Nombre: `PI-08-aislamiento-senales.png`.

### PI-09 — Credencial V7 de otra organización: no se ve ni se usa

| Campo | Contenido |
|---|---|
| Objetivo | Verificar sobre la tabla real `credenciales_salientes_fuente` que una organización no lista ni utiliza credenciales de otra, ni siquiera copiando el cifrado |
| Módulos | `FuenteController` → `CredencialSalienteService` → `CifradoCredenciales` → PostgreSQL (V7 aplicada) |
| Requisitos | RNF-01; pendiente de vinculación documental (V7) |
| Entrada | Credencial registrada por A; intentos de B (listar, usar, insertar cifrado copiado) |
| Esperado | 404 para B; el cifrado copiado no se descifra; la FK compuesta impide asociar a fuente ajena |
| Obtenido | Aprobado (E-2) |
| Estado | **Aprobado** |
| Interpretación | Integra los controles de PU-01 con la base real y la API |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/servicio/CredencialesSalientesIT.java` · `otraOrganizacionNoVeNiUsaLaCredencial()` · **177–203** |
| Producción | `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CredencialSalienteService.java` · `buscar()` **139–157** |
| Ejecutar | `... "-Dit.test=CredencialesSalientesIT#otraOrganizacionNoVeNiUsaLaCredencial"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/CredencialesSalientesIT.java:177"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/CredencialSalienteService.java:139"` |

**¿De dónde saco la captura?** VS Code prueba + producción y ejecución. La prueba usa una clave maestra **temporal** generada en memoria; no se muestra ninguna clave real. Nombre: `PI-09-credencial-v7-aislamiento.png`.

### PI-10 — Sondeo Wazuh: paginación, incremento, deduplicación, solo agentes aprobados y sin crear incidentes

| Campo | Contenido |
|---|---|
| Objetivo | Verificar el flujo Wazuh Indexer/Manager → normalización → persistencia de señales |
| Módulos | `WazuhPullService` → `ClienteHttpsFijado` → **`SimuladorWazuh`** (HTTPS de prueba) → `IngestaService` → `senales`, `senales_wazuh`, `agentes_wazuh`, auditoría |
| Requisitos | Pendiente de vinculación documental («Ingesta de señales, núcleo») |
| Entrada | 125 alertas sintéticas (agente 001 aprobado, 002 solo solicitado, 099 inexistente) y una reentrega duplicada |
| Esperado | 123 registradas, 1 duplicada, solo agente 001 consultado; segundo sondeo sin nuevas; alertas tardías recuperadas; ningún incidente creado |
| Obtenido | Aprobado (E-2 y E-7) |
| Estado | **Aprobado con simulador** — no constituye validación contra Wazuh real (ver evidencia complementaria EXT-01) |
| Interpretación | Prueba la lógica de integración completa con persistencia real; la alerta es una señal pendiente, no un incidente confirmado (decisión humana preservada) |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/servicio/WazuhPullIT.java` · `sondeoPaginadoIncrementalDeduplicadoSoloDeAgentesAprobadosYSinIncidentes()` · **180–224** |
| Producción | `backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhPullService.java` · `sondearUnico()` **317–389**; `barrer()` **396–415** (líneas del árbol con cambios sin commit) |
| Ejecutar | `... "-Dit.test=WazuhPullIT#sondeoPaginadoIncrementalDeduplicadoSoloDeAgentesAprobadosYSinIncidentes"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/WazuhPullIT.java:180"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhPullService.java:317"` |

**¿De dónde saco la captura?** Dos capturas de VS Code (prueba 180–224 y `sondearUnico()`), más la ejecución. Nombre: `PI-10-sondeo-wazuh-simulador.png`, `PI-10-ejecucion.png`.

**Captura de síntesis recomendada (integración):** ejecutar el comando E-2 del Anexo B y capturar las 8 líneas por clase y `Tests run: 16, Failures: 0, Errors: 0, Skipped: 0`. Alternativa: abrir `backend\target\failsafe-reports\failsafe-summary.xml` (muestra `completed 16, errors 0, failures 0, skipped 0`). Nombre: `PI-00-ejecucion-integracion-seleccionada.png`.

### Evidencia complementaria EXT-01 — Piloto real Wazuh Azure (integración externa; no cuenta entre las 10)

- **Qué es:** importación real de alertas desde Wazuh 4.14.10 (Azure, red privada) hacia la organización «Laboratorio A» (`lab-brian-a.example`) el 2026-11-14.
- **Evidencia verificada (consulta de solo lectura a `Incidesec_test`, 2026-11-14):** 860 señales del agente `001` y **31 del agente `002`**; reglas más frecuentes 19007 (nivel 7 → severidad 47), 19008 (nivel 3 → 20), 750 (nivel 5 → 33), 62128 (nivel 3 → 20).
- **Captura sugerida (pgAdmin o psql, solo lectura):**
  ```sql
  SELECT w.wazuh_agent_id, count(*) FROM senales_wazuh w
   WHERE w.organizacion_id = 'dfd55363-ff54-42da-9040-d47cea8e66a4' GROUP BY 1;
  ```
  y la pantalla Señales del navegador filtrada por origen Wazuh. Ocultar la barra de direcciones si muestra datos de la red privada. Nombre: `EXT-01-piloto-wazuh-real.png` (carpeta `integracion`).
- **Limitación:** no se ejecutó un sondeo en vivo durante la redacción de este documento; la evidencia es el resultado persistido. Ver hallazgo H-01 sobre el agente 002.

## 12. Sección C — Pruebas de regresión (10)

### PR-01 — Autenticación tras la incorporación del módulo de incidentes

| Campo | Contenido |
|---|---|
| Funcionalidad protegida | Login, perfil y logout (RF-01) |
| Cambio que podía afectarla | Incorporación de rutas, permisos y filtros del módulo de incidentes sobre la cadena de seguridad común |
| Comportamiento base | Login 200, perfil con permisos, logout que revoca la sesión |
| Procedimiento | Reejecución de la prueba de regresión explícita incluida en `IncidentesIT` |
| Esperado / Actual | Mismo comportamiento / Aprobado (E-2) |
| Estado | **Aprobado** (reejecución actual) |
| Prueba | `backend/src/test/java/com/incidesec/backend/incidentes/IncidentesIT.java` · `regresionDeAutenticacionLoginPerfilYLogoutSiguenFuncionando()` · **285–292** |
| Ejecutar | `... "-Dit.test=IncidentesIT#regresionDeAutenticacionLoginPerfilYLogoutSiguenFuncionando"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/incidentes/IncidentesIT.java:285"` |
| Interpretación | Garantiza que la ampliación funcional no degradó la puerta de entrada del sistema |

**¿De dónde saco la captura?** VS Code (285–292) y la ejecución E-2. Nombre: `PR-01-regresion-autenticacion.png`. Carpeta: `docs/pruebas/evidencias/regresion/`.

### PR-02 — Corrección M1: credencial V7 revocada sin recaída en la referencia del operador

| Campo | Contenido |
|---|---|
| Funcionalidad protegida | Fallo seguro de credenciales salientes |
| Cambio verificable | Defecto M1 detectado por la auditoría y corregido en el commit `a85352a` (`INFORME_HITO_CIERRE_BD.md` §11): sin clave maestra, una fuente con credencial V7 revocada volvía a usar la referencia del operador |
| Comportamiento base | Tras la corrección, `gestiona()` depende solo de la tabla y no hay recaída |
| Procedimiento | Reejecución del método que reproduce el defecto |
| Esperado / Actual | Sin recaída / Aprobado (E-1) |
| Estado | **Aprobado** |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/servicio/CifradoCredencialesTest.java` · `unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador()` · **99–123** |
| Producción | `backend/src/main/java/com/incidesec/backend/integraciones/servicio/CredencialSalienteService.java` · `gestiona()` **159–163** |
| Ejecutar | `mvn -B -ntp test "-Dtest=CifradoCredencialesTest#unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/CifradoCredencialesTest.java:99"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/CredencialSalienteService.java:159"` |
| Interpretación | Una revocación debe ser definitiva; esta prueba impide que el defecto reaparezca |

**¿De dónde saco la captura?** VS Code con prueba y `gestiona()` (comentario «auditoria 2026-11-13, M1» visible) y la ejecución. Nombre: `PR-02-regresion-m1-v7.png`.

### PR-03 — Avance del cursor con más de mil alertas pendientes

| Funcionalidad protegida | Sondeo incremental de Wazuh |
|---|---|
| Cambio verificable | El comentario de `sondearUnico()` (barrido de solape, «antes el solape lo hacía retroceder y con más de 1000 alertas se estancaba») documenta el defecto corregido |
| Comportamiento base | El cursor solo avanza y no se pierden alertas |
| Procedimiento | Reejecución con más de 1000 alertas simuladas |
| Esperado / Actual | Avance sin pérdida / Aprobado (E-2) |
| Estado | **Aprobado** (con simulador) |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/servicio/WazuhPullIT.java` · `masDeMilAlertasPendientesAvanzanSinEstancarseNiPerderNada()` · **355–370** |
| Producción | `.../WazuhPullService.java` · `sondearUnico()` **317–389**; `barrer()` **396–415** |
| Ejecutar | `... "-Dit.test=WazuhPullIT#masDeMilAlertasPendientesAvanzanSinEstancarseNiPerderNada"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/WazuhPullIT.java:355"` |
| Interpretación | Con 2.068 alertas en el Indexer real, un estancamiento dejaría señales sin importar |

**¿De dónde saco la captura?** VS Code (355–370) y ejecución. Nombre: `PR-03-regresion-cursor-wazuh.png`.

### PR-04 — Exclusión de sondeos simultáneos tras incorporar el sondeo automático

| Funcionalidad protegida | Una sola ejecución por fuente a la vez |
|---|---|
| Cambio verificable | 2026-11-14 (sin commit): se añadió `sondearProgramadas()` y `SondeoWazuhProgramado`, que invocan el mismo `sondear()` que el botón «Consultar ahora» |
| Comportamiento base | Un segundo sondeo concurrente responde `SONDEO_EN_CURSO` |
| Procedimiento | Reejecución después del cambio; además, el método nuevo `sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos()` (**250–290**) cubre intervalo, ausencia de duplicados, espera tras fallos y recuperación |
| Esperado / Actual | `SONDEO_EN_CURSO` y 123 registradas / Aprobado (E-2 y E-7) |
| Estado | **Aprobado** (con simulador) |
| Prueba | `.../WazuhPullIT.java` · `dosSondeosSimultaneosDeLaMismaFuenteNoSeSolapan()` · **292–301** |
| Producción | `.../WazuhPullService.java` · `sondearProgramadas()` **152–169** |
| Ejecutar | `... "-Dit.test=WazuhPullIT#dosSondeosSimultaneosDeLaMismaFuenteNoSeSolapan+sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/servicio/WazuhPullIT.java:292"` · `code -g "backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhPullService.java:152"` |
| Interpretación | El sondeo automático y el manual comparten el mecanismo de exclusión; el cambio no introdujo ejecuciones duplicadas |

**¿De dónde saco la captura?** VS Code con ambos métodos de prueba y `sondearProgramadas()`; ejecución. Nombre: `PR-04-regresion-sondeo-concurrente.png`.

### PR-05 — Caracteres nulos en la entrada producen 400 y no 500

| Funcionalidad protegida | Validación de entradas del login |
|---|---|
| Cambio verificable | No se localizó el commit de origen; se declara como reejecución actual del caso que protege ese defecto |
| Comportamiento base | Respuesta 400 controlada |
| Esperado / Actual | 400 / Aprobado (E-2) |
| Estado | **Aprobado** (reejecución actual) |
| Prueba | `backend/src/test/java/com/incidesec/backend/seguridad/AuthIT.java` · `elCaracterNulEnLasEntradasDa400EnLugarDeError500()` · **71–78** |
| Ejecutar | `... "-Dit.test=AuthIT#elCaracterNulEnLasEntradasDa400EnLugarDeError500"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/seguridad/AuthIT.java:71"` |
| Interpretación | Un error 500 revela detalles internos y es una señal de validación insuficiente en la frontera de confianza |

**¿De dónde saco la captura?** VS Code (71–78) y ejecución. Nombre: `PR-05-regresion-caracter-nul.png`.

### PR-06 — Corrección IA-01: datos enviados a Nexo sin caracteres de control

| Funcionalidad protegida | Aislamiento del bloque de datos del asistente (prevención de inyección) |
|---|---|
| Cambio verificable | Commit `7083a4e` (`fix(ia): Nexo recibe los datos sin caracteres de control ni de formato (IA-01)`) |
| Comportamiento base | Saltos de línea y tabuladores conservados; caracteres de control y de formato eliminados |
| Esperado / Actual | Igual / Aprobado (E-1) |
| Estado | **Aprobado** |
| Prueba | `backend/src/test/java/com/incidesec/backend/ia/servicio/ChatUnitariasTest.java` · `losDatosLleganSinCaracteresDeControlNiDeFormatoPeroConservanSaltosYTabuladores()` · **338–348** |
| Producción | `backend/src/main/java/com/incidesec/backend/ia/servicio/ChatService.java` · `limpiarControl()` **980–982** |
| Ejecutar | `mvn -B -ntp test "-Dtest=ChatUnitariasTest#losDatosLleganSinCaracteresDeControlNiDeFormatoPeroConservanSaltosYTabuladores" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/ia/servicio/ChatUnitariasTest.java:338"` · `code -g "backend/src/main/java/com/incidesec/backend/ia/servicio/ChatService.java:980"` |
| Interpretación | Un texto de alerta o correo con caracteres invisibles podría alterar la estructura del contexto entregado al modelo |

**¿De dónde saco la captura?** VS Code prueba + `limpiarControl()`; ejecución. Nombre: `PR-06-regresion-ia01.png`.

### PR-07 — Fechas de Wazuh con desfase y zona Zulu equivalentes

| Funcionalidad protegida | Interpretación de marcas de tiempo de alertas |
|---|---|
| Cambio verificable | No se localizó el commit de origen; reejecución actual |
| Comportamiento base | `…-04:00` y su equivalente `Z` representan el mismo instante |
| Esperado / Actual | Igual / Aprobado (E-1) |
| Estado | **Aprobado** (reejecución actual) |
| Prueba | `backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java` · `laFechaAceptaDesfaseConDosPuntosYZuluComoElMismoInstante()` · **265–272** |
| Producción | `.../WazuhNormalizador.java` · `normalizar()` **52–99** |
| Ejecutar | `mvn -B -ntp test "-Dtest=WazuhNormalizadorTest#laFechaAceptaDesfaseConDosPuntosYZuluComoElMismoInstante" "-Dsurefire.failIfNoSpecifiedTests=false"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java:265"` |
| Interpretación | Un error de zona horaria alteraría el orden cronológico de la trazabilidad (Bolivia, UTC−4) |

**¿De dónde saco la captura?** VS Code (265–272) y ejecución. Nombre: `PR-07-regresion-fechas-wazuh.png`.

### PR-08 — Asociaciones concurrentes señal–incidente sin duplicados

| Funcionalidad protegida | Integridad del vínculo señal–incidente |
|---|---|
| Cambio verificable | Reejecución actual (sin commit de origen localizado) |
| Comportamiento base | Dos asociaciones simultáneas de la misma pareja crean una sola; de dos transiciones concurrentes gana una |
| Esperado / Actual | Igual / Aprobado (E-2) |
| Estado | **Aprobado** (reejecución actual) |
| Prueba | `backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java` · `asociacionesConcurrentesDeLaMismaParejaCreanUnaSolaYTransicionesConcurrentesGanaUna()` · **355–397** |
| Ejecutar | `... "-Dit.test=SenalesIT#asociacionesConcurrentesDeLaMismaParejaCreanUnaSolaYTransicionesConcurrentesGanaUna"` |
| Abrir | `code -g "backend/src/test/java/com/incidesec/backend/senales/SenalesIT.java:355"` |
| Interpretación | Con sondeo automático y varios analistas trabajando a la vez, las condiciones de carrera son un riesgo real |

**¿De dónde saco la captura?** VS Code (355–397, dos capturas si no cabe) y ejecución. Nombre: `PR-08-regresion-concurrencia-senales.png`.

### PR-09 — Suite unitaria completa del backend frente a la línea base

| Campo | Contenido |
|---|---|
| Funcionalidad protegida | Todas las reglas unitarias del backend |
| Cambio | Sondeo automático Wazuh (2026-11-14, sin commit) |
| Referencia | 363/363 el 2026-11-13 (`docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md` §10) |
| Resultado actual | 363/363, 0 fallos, 0 errores, 0 omitidas (E-3, 2026-11-14) |
| Estado | **Aprobado** — comparación histórica verificable |
| Ejecutar | `cd backend; mvn -B -ntp test` |
| Interpretación | El cambio no alteró ninguna de las 363 verificaciones existentes |

**¿De dónde saco la captura?** PowerShell en `backend`: ejecutar `mvn -B -ntp test` y capturar el final con `Tests run: 363, Failures: 0, Errors: 0, Skipped: 0` y `BUILD SUCCESS`. Segunda captura opcional: la tabla §10 del informe del 2026-11-13 en VS Code (`code -g "docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md:83"`). Nombre: `PR-09-regresion-unitarias-363.png`.

### PR-10 — Suite completa del frontend frente a la línea base

| Campo | Contenido |
|---|---|
| Funcionalidad protegida | Componentes React, i18n, permisos en interfaz |
| Cambio | Botón «Actualizar» y refresco automático en Señales e Incidentes; intervalo por defecto 3600 en el formulario de fuentes (2026-11-14, sin commit) |
| Referencia | 319/319 (23 archivos) el 2026-11-13 (`INFORME_HITO_CIERRE_BD.md` §10) |
| Resultado actual | 319/319, `tsc -b` y `lint` sin errores (E-4); confirmación focalizada 40/40 en incidentes, señales y fuentes (E-5) |
| Estado | **Aprobado** — comparación histórica verificable |
| Ejecutar | `cd frontend; pnpm exec tsc -b; pnpm lint; pnpm test -- --run` |
| Interpretación | La mejora de interfaz no rompió los comportamientos verificados previamente |

**¿De dónde saco la captura?** PowerShell en `frontend`: capturar `Test Files 23 passed (23)` y `Tests 319 passed (319)`. Nombre: `PR-10-regresion-frontend-319.png`.

## 13. Sección D — Pruebas de usabilidad (10)

**Naturaleza:** inspección heurística preparada sobre la interfaz real, con apoyo de pruebas automatizadas de interacción. **No se realizaron sesiones con participantes**; no se informan tiempos ni satisfacción. Estado general: **Preparado — validación manual pendiente** (con apoyo automatizado ejecutado cuando se indica).

Perfil de usuario de referencia: administrador o analista de seguridad de una PYME, con conocimientos básicos de informática. Entorno: `.\scripts\iniciar.cmd lab` (backend) y `pnpm dev` (frontend, `http://localhost:5173`), cuenta de la organización de laboratorio. **Ocultar en todas las capturas:** contraseñas, códigos TOTP, correo personal si no es de laboratorio, URL privadas de Tailscale y cualquier dato de empresa real.

### PUS-01 — Iniciar sesión

| Campo | Contenido |
|---|---|
| Objetivo de usabilidad | Que el usuario identifique organización, correo y contraseña y entienda los errores sin texto técnico (RNF-07) |
| Tarea | Iniciar sesión en la organización de laboratorio |
| Condición inicial | Sesión cerrada; ruta `/login` |
| Pasos | 1. Abrir `/login`. 2. Completar dominio, correo y contraseña. 3. Pulsar «Ingresar». 4. Repetir con contraseña errónea |
| Criterio de éxito | Acceso al panel; error genérico comprensible ante credenciales inválidas |
| Resultado observado | Pendiente de observación manual. Apoyo automatizado: E2E `el login renderiza` 4/4 en E-6; E2E `login, restauracion de sesion…` 10/10 el 2026-11-13 (no reejecutado hoy) |
| Dificultades | Pendiente |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/login` |
| Componente | `frontend/src/features/auth/pages/LoginPage.tsx` · `LoginPage` **15–62** |
| E2E relacionado | `frontend/e2e/humo.spec.ts` · `el login renderiza` **12–18**; `frontend/e2e/real.spec.ts` · `login, restauracion de sesion al recargar y cookie HttpOnly invisible para JS` **39–46** |
| Abrir | `code -g "frontend/src/features/auth/pages/LoginPage.tsx:15"` |
| Interpretación | Es la primera interacción; errores indistinguibles protegen frente a enumeración de usuarios sin perder claridad |

**¿De dónde saco la captura?** Navegador en `http://localhost:5173/login`: (1) formulario vacío; (2) mensaje de error con contraseña errónea. **No** capturar el campo con la contraseña visible. Nombre: `PUS-01-login.png`, `PUS-01-login-error.png`. Carpeta: `docs/pruebas/evidencias/usabilidad/`.

### PUS-02 — Protección de rutas y cierre de sesión

| Campo | Contenido |
|---|---|
| Objetivo | Que el usuario sin sesión sea llevado al login y que «Cerrar sesión» sea definitivo (RNF-02, RNF-07) |
| Pasos | 1. Sin sesión, abrir `/incidentes`. 2. Iniciar sesión. 3. Cerrar sesión. 4. Pulsar «Atrás» del navegador |
| Criterio de éxito | Redirección a `/login` en los pasos 1 y 4 |
| Resultado observado | Pendiente manual. Apoyo: E2E `sin sesion una ruta protegida redirige a /login` aprobado en E-6; `logout revoca la sesion…` 10/10 el 2026-11-13 |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/incidentes` → `/login` |
| Componente | `frontend/src/app/guards.tsx` · `RequireAuth` **10–21** |
| E2E | `frontend/e2e/humo.spec.ts` · **65–69** |
| Abrir | `code -g "frontend/src/app/guards.tsx:10"` |
| Interpretación | Refuerza la confianza del usuario en equipos compartidos de una PYME |

**¿De dónde saco la captura?** Navegador: URL `/incidentes` escrita y pantalla de login resultante. Nombre: `PUS-02-ruta-protegida.png`.

### PUS-03 — Cambiar idioma y tema sin recargar

| Campo | Contenido |
|---|---|
| Objetivo | Accesibilidad e internacionalización ES/EN; tema claro/oscuro como preferencia (RNF-07, RNF-08) |
| Pasos | 1. Cambiar a English. 2. Cambiar a tema oscuro. 3. Verificar que no se pierde la pantalla ni los filtros |
| Criterio de éxito | Textos traducidos y tema aplicado sin recarga |
| Resultado observado | Pendiente manual. Apoyo: E2E `idioma y tema cambian sin recargar; el tema es solo preferencia` aprobado en E-6 |
| Estado | **Preparado / pendiente de validación manual** |
| Componentes | `frontend/src/shared/components/LanguageSwitcher.tsx` **8–22**; `frontend/src/shared/components/ThemeSwitcher.tsx` **6–16** |
| E2E | `frontend/e2e/humo.spec.ts` · **20–47** |
| Abrir | `code -g "frontend/src/shared/components/LanguageSwitcher.tsx:8"` |
| Interpretación | Reduce barreras para usuarios con distintas preferencias visuales e idioma |

**¿De dónde saco la captura?** Navegador: misma pantalla (por ejemplo Señales) en ES/tema claro y en EN/tema oscuro. Nombre: `PUS-03-idioma-tema-es.png`, `PUS-03-idioma-tema-en.png`.

### PUS-04 — Registrar un incidente

| Campo | Contenido |
|---|---|
| Objetivo | Que el usuario registre un incidente con validación clara de campos obligatorios |
| Pasos | 1. Incidentes → «Registrar incidente». 2. Enviar vacío y observar mensajes. 3. Completar título y descripción. 4. Guardar |
| Criterio de éxito | Mensajes de validación comprensibles; apertura del detalle con código `INC-xxxxxx` |
| Resultado observado | Pendiente manual. Apoyo: Vitest `valida, envia titulo y descripcion y abre el detalle del incidente creado` aprobado (E-5); E2E `registrar un incidente…` 10/10 el 2026-11-13 |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/incidentes/nuevo` |
| Componente | `frontend/src/features/incidents/pages/IncidentFormPage.tsx` · **14–59** |
| Prueba automatizada | `frontend/src/features/incidents/incidents.test.tsx` · **100–117**; `frontend/e2e/real.spec.ts` · **48–61** |
| Abrir | `code -g "frontend/src/features/incidents/pages/IncidentFormPage.tsx:14"` |
| Interpretación | Es la función central del sistema; su facilidad condiciona la adopción por una PYME |

**¿De dónde saco la captura?** Navegador: (1) formulario con errores de validación; (2) detalle del incidente creado con su código. Usar datos ficticios. Nombre: `PUS-04-registro-incidente.png`, `PUS-04-incidente-creado.png`.

### PUS-05 — Consultar y filtrar incidentes con actualización visible

| Campo | Contenido |
|---|---|
| Objetivo | Que el usuario filtre por estado, recorra páginas y sepa cuándo se actualizó la lista |
| Pasos | 1. Abrir Incidentes. 2. Filtrar por estado. 3. Pulsar «Actualizar» y observar «Actualizado: …» |
| Criterio de éxito | Filtro conservado en la URL; hora de última lectura visible |
| Resultado observado | Pendiente manual. Apoyo: Vitest `envia el filtro de estado a la API y permite reintentar tras un error` aprobado (E-5) |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/incidentes?estado=...` |
| Componente | `frontend/src/features/incidents/pages/IncidentListPage.tsx` · **14–107** (incluye el botón «Actualizar» del 2026-11-14, sin commit); `frontend/src/shared/ui/Actualizar.tsx` |
| Prueba automatizada | `frontend/src/features/incidents/incidents.test.tsx` · **79–90** |
| Abrir | `code -g "frontend/src/features/incidents/pages/IncidentListPage.tsx:14"` |
| Interpretación | La retroalimentación del estado de actualización responde a la necesidad observada de saber si llegaron datos nuevos |

**¿De dónde saco la captura?** Navegador: lista filtrada con el botón «Actualizar» y la hora visible. Nombre: `PUS-05-lista-incidentes.png`.

### PUS-06 — Detalle del incidente y registro de una acción de seguimiento

| Campo | Contenido |
|---|---|
| Objetivo | Que el usuario entienda estado, historial y cómo registrar una acción |
| Pasos | 1. Abrir un incidente. 2. Registrar una acción. 3. Verificar el historial |
| Criterio de éxito | Acción visible en el historial; campo vaciado |
| Resultado observado | Pendiente manual. Apoyo: Vitest `registra una accion de seguimiento y vacia el campo` aprobado (E-5) |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/incidentes/:id` |
| Componente | `frontend/src/features/incidents/pages/IncidentDetailPage.tsx` · **23–112** |
| Prueba automatizada | `frontend/src/features/incidents/incidents.test.tsx` · **161–172** |
| Abrir | `code -g "frontend/src/features/incidents/pages/IncidentDetailPage.tsx:23"` |
| Interpretación | La trazabilidad solo es útil si el usuario puede leerla y alimentarla con facilidad |

**¿De dónde saco la captura?** Navegador: detalle con historial y la acción recién registrada. Nombre: `PUS-06-detalle-incidente.png`.

### PUS-07 — Consultar y filtrar señales (Wazuh)

| Campo | Contenido |
|---|---|
| Objetivo | Que el analista localice señales por origen, estado, fecha o severidad técnica entre cientos de registros |
| Pasos | 1. Abrir Señales. 2. Filtrar origen = Wazuh. 3. Aplicar severidad mínima. 4. Abrir una señal |
| Criterio de éxito | Filtros aplicados y conservados; detalle con procedencia técnica |
| Resultado observado | Pendiente manual. Apoyo: Vitest `lista señales reales de la API y envia los filtros como parametros (sin organizacion)` aprobado (E-5) |
| Dificultad conocida (inspección) | Con 891 señales de Wazuh en Laboratorio A no existe agrupación de eventos repetitivos; la escala de severidad técnica (0–100) no se explica en pantalla (ver H-04) |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/senales?origen=WAZUH` |
| Componente | `frontend/src/features/senales/pages/SenalesPage.tsx` · **18–162** (con cambio sin commit) |
| Prueba automatizada | `frontend/src/features/senales/senales.test.tsx` · **38–52** |
| Abrir | `code -g "frontend/src/features/senales/pages/SenalesPage.tsx:18"` |
| Interpretación | Distingue señal técnica de incidente confirmado; la decisión de crear incidente sigue siendo humana |

**¿De dónde saco la captura?** Navegador: bandeja filtrada por Wazuh mostrando total y paginación. Ocultar nombres de equipos personales si se desea. Nombre: `PUS-07-senales-wazuh.png`.

### PUS-08 — Adjuntar una evidencia y verificar su huella

| Campo | Contenido |
|---|---|
| Objetivo | Que el usuario adjunte un archivo y comprenda la huella SHA-256 como garantía de integridad |
| Pasos | 1. Abrir un incidente. 2. Subir un `.txt` de prueba. 3. Observar tipo, tamaño y huella |
| Criterio de éxito | Evidencia listada con SHA-256 |
| Resultado observado | Pendiente manual. Apoyo: E2E `evidencia: se sube un archivo de texto y queda con su huella SHA-256` 10/10 el 2026-11-13 (no reejecutado hoy) |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/incidentes/:id` (sección Evidencias) |
| Componente | `frontend/src/features/incidents/pages/IncidentDetailPage.tsx` · **23–112** (monta la sección de evidencias) |
| E2E | `frontend/e2e/real.spec.ts` · **63–70** |
| Abrir | `code -g "frontend/e2e/real.spec.ts:63"` |
| Interpretación | La comprensión de la integridad de la evidencia es requisito para su valor probatorio |

**¿De dónde saco la captura?** Navegador: sección de evidencias con la huella. Usar un archivo de texto sin datos reales. Nombre: `PUS-08-evidencia-sha256.png`.

### PUS-09 — Configurar y verificar una fuente Wazuh

| Campo | Contenido |
|---|---|
| Objetivo | Que el administrador registre credenciales de servicio, verifique la conexión y entienda cada paso |
| Pasos | 1. Integraciones › Fuentes. 2. Abrir «Credenciales de servicio» (solo observar). 3. Pulsar «Verificar conexión». 4. Revisar pasos y agentes |
| Criterio de éxito | Pasos con estado comprensible; el secreto nunca se vuelve a mostrar |
| Resultado observado | Pendiente manual. Apoyo: Vitest `el asistente Wazuh verifica en solo lectura…` y `las credenciales de servicio se envian una vez…` aprobados (E-5). Uso real confirmado por el estudiante el 2026-11-14 (EXT-01) |
| Estado | **Preparado / pendiente de validación manual** |
| Ruta | `/integraciones/fuentes` |
| Componentes | `frontend/src/features/fuentes/pages/FuentesPage.tsx` · **15–208**; `frontend/src/features/fuentes/components/CredencialesDialog.tsx` · **18–93** |
| Pruebas automatizadas | `frontend/src/features/fuentes/fuentes.test.tsx` · **161–178** y **205–227** |
| Abrir | `code -g "frontend/src/features/fuentes/components/CredencialesDialog.tsx:18"` |
| Interpretación | Traslada una tarea técnica (conectar un SIEM) a un asistente guiado para personal no especializado |

**¿De dónde saco la captura?** Navegador: resultado de «Verificar conexión». **Ocultar** la URL `*.ts.net`, usuarios técnicos y cualquier contraseña; **no** abrir el diálogo con un secreto escrito. Nombre: `PUS-09-fuente-wazuh-verificacion.png`.

### PUS-10 — Consultar a Nexo desde una pantalla

| Campo | Contenido |
|---|---|
| Objetivo | Que el usuario obtenga orientación contextual sin que el asistente invente datos |
| Pasos | 1. Abrir el asistente flotante en Señales. 2. Preguntar «¿Qué pantalla estoy viendo?» y «¿Qué incidentes tengo pendientes?» |
| Criterio de éxito | Respuesta coherente con la pantalla y con datos de la propia organización, o aviso de servicio no disponible |
| Resultado observado | **Pendiente**: depende del LLM local de laboratorio; el 2026-11-14 se observó que Nexo no reconocía correctamente la pantalla Señales y mostraba `[REDACTADO]` en algunas respuestas (H-03). No se ejecutó `asistente.spec.ts` |
| Estado | **Pendiente de validación** |
| Ruta | Cualquier pantalla autenticada (por ejemplo `/senales`) |
| Componente | `frontend/src/features/ia/components/AsistenteFlotante.tsx` · `AsistenteFlotante` **23–28**, `Panel` **30–122**; contexto de pantalla en `frontend/src/features/ia/hooks/usePaginaActual.ts` |
| Abrir | `code -g "frontend/src/features/ia/components/AsistenteFlotante.tsx:23"` |
| Interpretación | La utilidad de un asistente de IA depende de su fidelidad; mientras no exista evaluación humana no se presenta como validado |

**¿De dónde saco la captura?** Navegador, solo si el LLM está disponible: panel de Nexo con la pregunta y la respuesta. No incluir datos personales en la pregunta. Nombre: `PUS-10-nexo.png`.

**Escenario excluido:** «Evaluar riesgos» no se incluyó porque en Laboratorio A no hay modelo de riesgo cargado (H-02); incluirlo mostraría solo el aviso «no configurado».

### 13.4 Ficha de observación para la evaluación con usuarios (pendiente)

| Campo | Registro |
|---|---|
| Participante (código anónimo) | P-__ |
| Perfil (cargo, experiencia en TI) | |
| Escenario (PUS-xx) | |
| Fecha y entorno | |
| ¿Completó la tarea? (Sí / Con ayuda / No) | |
| Tiempo (mm:ss, medido con cronómetro) | |
| Errores cometidos | |
| Comentarios textuales del participante | |
| Dificultades observadas | |
| Severidad del problema (0 a 4, escala de Nielsen) | |
| Observador | |

---

# PARTE III — SÍNTESIS, TRAZABILIDAD Y CONCLUSIONES

## 14. Síntesis de resultados por categoría

| Categoría | Documentadas | Ejecutadas hoy | Aprobadas | Fallidas | Pendientes de validación manual |
|---|---:|---:|---:|---:|---:|
| Unitarias | 15 | 15 | 15 | 0 | 0 |
| Integración | 10 | 10 | 10 (PI-10 con simulador) | 0 | 0 |
| Regresión | 10 | 10 | 10 | 0 | 0 |
| Usabilidad | 10 | 0 escenarios manuales (9 con apoyo automatizado ejecutado o de referencia) | — | — | 10 |
| **Total** | **45** | **35** | **35** | **0** | **10** |

Tabla sugerida para Word: «Tabla X. Resumen de resultados de pruebas por categoría (2026-11-14)».

## 15. Matriz de trazabilidad

| Prueba | Categoría | Requisito relacionado | Componente | Evidencia | Resultado | Estado |
|---|---|---|---|---|---|---|
| PU-01 | Unitaria | Pendiente de vinculación documental (V7); RNF-01 | `CifradoCredenciales.descifrar` | PU-01-*.png | 0 fallos | Aprobado |
| PU-02 | Unitaria | Pendiente de vinculación documental (V7) | `CifradoCredenciales` (constructor) | PU-02-*.png | 0 fallos | Aprobado |
| PU-03 | Unitaria | RNF-01 | `DestinoSaliente.validar` | PU-03-*.png | 0 fallos | Aprobado |
| PU-04 | Unitaria | Pendiente de vinculación documental (D-WZ-01) | `DestinoSaliente.validar` | PU-04-*.png | 0 fallos | Aprobado |
| PU-05 | Unitaria | Pendiente de vinculación documental (ingesta) | `WazuhNormalizador.normalizar` | PU-05-*.png | 0 fallos | Aprobado |
| PU-06 | Unitaria | Pendiente de vinculación documental (ingesta) | `WazuhNormalizador.normalizar` | PU-06-*.png | 0 fallos | Aprobado |
| PU-07 | Unitaria | Pendiente de vinculación documental (registro de incidentes) | `EstadoIncidente.puedePasarA` | PU-07-*.png | 0 fallos | Aprobado |
| PU-08 | Unitaria | RF-07, RF-08 | `RiesgoService.evaluar` | PU-08-*.png | 0 fallos | Aprobado |
| PU-09 | Unitaria | RF-07, RF-08 | `RiesgoService.evaluar/matriz` | PU-09-*.png | 0 fallos | Aprobado |
| PU-10 | Unitaria | RNF-03 (por verificar) | `PoliticaPassword.validar` | PU-10-*.png | 0 fallos | Aprobado |
| PU-11 | Unitaria | RF-01 | `Totp.generar` | PU-11-*.png | 0 fallos | Aprobado |
| PU-12 | Unitaria | RF-01, RNF-02 | `Totp.verificar` | PU-12-*.png | 0 fallos | Aprobado |
| PU-13 | Unitaria | RF-01, RNF-02 | `LimitadorLogin.reservarTodos` | PU-13-*.png | 0 fallos | Aprobado |
| PU-14 | Unitaria | RNF-02 | `ProteccionCsrf.origenPermitido` | PU-14-*.png | 0 fallos | Aprobado |
| PU-15 | Unitaria | RF-10, RNF-05 | `EvidenciaValidador.analizar` | PU-15-*.png | 0 fallos | Aprobado |
| PI-01 | Integración | RF-01, RNF-02 | `AuthService.login` + BD | PI-01-*.png | 0 fallos | Aprobado |
| PI-02 | Integración | RF-01, RNF-02 | Limitador + API | PI-02-*.png | 0 fallos | Aprobado |
| PI-03 | Integración | RNF-02 | Servidor HTTP real + CSRF | PI-03-*.png | 0 fallos | Aprobado |
| PI-04 | Integración | Pendiente de vinculación documental; RNF-04 | `IncidenteService.crear` + BD | PI-04-*.png | 0 fallos | Aprobado |
| PI-05 | Integración | RNF-01 | `IncidenteService` + BD | PI-05-*.png | 0 fallos | Aprobado |
| PI-06 | Integración | RF-10, RNF-05 | `EvidenciaService.registrar` + BD + disco | PI-06-*.png | 0 fallos | Aprobado |
| PI-07 | Integración | RF-07, RF-08, RNF-04 | `RiesgoService.evaluar` + BD | PI-07-*.png | 0 fallos | Aprobado |
| PI-08 | Integración | RNF-01 | `SenalService` + BD | PI-08-*.png | 0 fallos | Aprobado |
| PI-09 | Integración | RNF-01; pendiente (V7) | `CredencialSalienteService` + BD | PI-09-*.png | 0 fallos | Aprobado |
| PI-10 | Integración | Pendiente de vinculación documental (ingesta) | `WazuhPullService` + simulador + BD | PI-10-*.png | 0 fallos | Aprobado (simulador) |
| PR-01 | Regresión | RF-01 | Autenticación | PR-01-*.png | 0 fallos | Aprobado |
| PR-02 | Regresión | Pendiente (V7) | `CredencialSalienteService.gestiona` | PR-02-*.png | 0 fallos | Aprobado |
| PR-03 | Regresión | Pendiente (ingesta) | `WazuhPullService.barrer` | PR-03-*.png | 0 fallos | Aprobado |
| PR-04 | Regresión | Pendiente (ingesta) | `WazuhPullService.sondearProgramadas` | PR-04-*.png | 0 fallos | Aprobado |
| PR-05 | Regresión | RF-01 | Validación de login | PR-05-*.png | 0 fallos | Aprobado |
| PR-06 | Regresión | RF-13 (por verificar) | `ChatService.limpiarControl` | PR-06-*.png | 0 fallos | Aprobado |
| PR-07 | Regresión | Pendiente (ingesta) | `WazuhNormalizador` | PR-07-*.png | 0 fallos | Aprobado |
| PR-08 | Regresión | Pendiente (señales) | Asociación señal–incidente | PR-08-*.png | 0 fallos | Aprobado |
| PR-09 | Regresión | Transversal | Suite unitaria backend | PR-09-*.png | 363/363 | Aprobado |
| PR-10 | Regresión | RNF-07, RNF-08 | Suite frontend | PR-10-*.png | 319/319 | Aprobado |
| PUS-01 | Usabilidad | RF-01, RNF-07 | `LoginPage` | PUS-01-*.png | Pendiente | Preparado |
| PUS-02 | Usabilidad | RNF-02, RNF-07 | `RequireAuth` | PUS-02-*.png | Pendiente | Preparado |
| PUS-03 | Usabilidad | RNF-07, RNF-08 | `LanguageSwitcher`, `ThemeSwitcher` | PUS-03-*.png | Pendiente | Preparado |
| PUS-04 | Usabilidad | Pendiente de vinculación documental (registro de incidentes) | `IncidentFormPage` | PUS-04-*.png | Pendiente | Preparado |
| PUS-05 | Usabilidad | RNF-07 | `IncidentListPage` | PUS-05-*.png | Pendiente | Preparado |
| PUS-06 | Usabilidad | Pendiente de vinculación documental (trazabilidad) | `IncidentDetailPage` | PUS-06-*.png | Pendiente | Preparado |
| PUS-07 | Usabilidad | RNF-07 | `SenalesPage` | PUS-07-*.png | Pendiente | Preparado |
| PUS-08 | Usabilidad | RF-10, RNF-05 | `IncidentDetailPage` (evidencias) | PUS-08-*.png | Pendiente | Preparado |
| PUS-09 | Usabilidad | Pendiente de vinculación documental (asistente Wazuh) | `FuentesPage`, `CredencialesDialog` | PUS-09-*.png | Pendiente | Preparado |
| PUS-10 | Usabilidad | RF-13 (por verificar) | `AsistenteFlotante` | PUS-10-*.png | Pendiente | Pendiente |

Fuente de los identificadores: `docs/academico/MATRIZ_TRAZABILIDAD.md` (la propia matriz advierte, línea 175, que el texto de RF-01…RF-13 debe contrastarse con el documento académico).

## 16. Hallazgos, limitaciones y pendientes

| Id | Hallazgo | Impacto | Acción sugerida |
|---|---|---|---|
| H-01 | En la fuente `wazuh_azure_lab` existen dos registros del agente `002`: «Brian» **RECHAZADO** (02:22) y «BrianLaptop» **APROBADO** (02:37 del 2026-11-14). Se importaron 31 señales del agente 002 | Contradice la intención declarada de no autorizar el agente 002 | Decisión del responsable: revocar el registro aprobado desde Integraciones › Agentes; las señales ya registradas se conservan |
| H-02 | Laboratorio A no tiene modelo de riesgo cargado (0 modelos, 0 celdas); los umbrales del modelo 5×5 son una propuesta pendiente de aprobación (`backend/sql/riesgos/R01…R02`) | El módulo Riesgos está implementado y probado (PU-08, PU-09, PI-07), pero no demostrable en la interfaz de Laboratorio A | Aprobar los umbrales y cargar el modelo con autorización |
| H-03 | Nexo: reconocimiento de pantalla y apariciones de `[REDACTADO]` observadas por el estudiante; causa no reproducida | PUS-10 no puede declararse aprobado | Reproducir con la pregunta exacta antes de corregir |
| H-04 | Señales Wazuh sin agrupación y escala de severidad técnica sin explicación en pantalla | Carga cognitiva con cientos de señales | Mejora de interfaz posterior |
| H-05 | Cambios del 2026-11-14 sin commit | Las líneas de 4 archivos pueden desplazarse | Confirmar el commit y recalcular líneas si cambian |
| H-06 | No se ejecutó hoy la suite completa de integración ni la prueba de arranque del JAR | La regresión completa del backend en integración se basa en la referencia del 2026-11-13 (406/406) | Ejecutar `mvn -B -ntp verify -Pintegracion` y `probar-arranque.ps1` con el backend detenido |
| H-07 | La IA de clasificación no tiene modelo validado; el panel del incidente muestra «IA no habilitada» por configuración (`INCIDESEC_IA_HABILITADA=false`) | No se reportan métricas de IA | Evaluación experimental posterior (precision, recall, F1) |
| H-08 | No hubo participantes en usabilidad | No hay datos de eficacia, eficiencia ni satisfacción | Aplicar la ficha §13.4 |
| H-09 | Gateway SMTP real no instalado | Recorrido de correo no validado | Etapa posterior |

## 17. Conclusiones del capítulo

1. Se seleccionaron 45 casos representativos de un universo de 784 métodos de prueba backend, 23 archivos de prueba frontend y 5 especificaciones E2E, priorizando seguridad, aislamiento multiempresa, incidentes, riesgo, evidencias y señales.
2. Los 35 casos automatizados (15 unitarios, 10 de integración y 10 de regresión) se **ejecutaron** el 2026-11-14 y resultaron **aprobados**, sin fallos ni omisiones; las suites completas unitaria (363/363) y de frontend (319/319) mantienen el resultado de la línea base del 2026-11-13.
3. Las pruebas de integración se ejecutaron contra PostgreSQL real en la base de pruebas `Incidesec_test`; la integración con Wazuh se verificó con un simulador y, de forma complementaria, existe una importación real desde Wazuh en Azure cuyo resultado persistido se documentó (EXT-01), sin presentarla como una prueba ejecutada durante este registro.
4. Los diez escenarios de usabilidad quedan **preparados** y con apoyo de pruebas automatizadas de interacción; su **validación con usuarios está pendiente**.
5. Se identificaron hallazgos que no invalidan los resultados, pero condicionan la demostración: la autorización del agente 002 (H-01), el modelo de riesgo pendiente de aprobación (H-02) y el comportamiento de Nexo (H-03).
6. Los resultados permiten afirmar que las funciones centrales están **implementadas y verificadas en entorno de pruebas**; no permiten afirmar que IncideSec esté **validado para producción**.

---

## Anexo A — Lista priorizada de capturas para hoy

| Prioridad | Captura | Fuente | Carpeta |
|---:|---|---|---|
| 1 | `PU-00-ejecucion-unitarias-seleccionadas.png` | PowerShell, comando E-1 | unitarias |
| 2 | `PI-00-ejecucion-integracion-seleccionada.png` | PowerShell, comando E-2 (o `failsafe-summary.xml`) | integracion |
| 3 | `PR-09-regresion-unitarias-363.png` | PowerShell, `mvn -B -ntp test` | regresion |
| 4 | `PR-10-regresion-frontend-319.png` | PowerShell, `pnpm test -- --run` | regresion |
| 5 | `PI-05-aislamiento-incidentes-404.png` | VS Code `IncidentesIT.java:131` | integracion |
| 6 | `PI-10-sondeo-wazuh-simulador.png` | VS Code `WazuhPullIT.java:180` | integracion |
| 7 | `PU-01-cifrado-v7-integridad.png` | VS Code `CifradoCredencialesTest.java:47` | unitarias |
| 8 | `PU-03-ssrf-direcciones-internas.png` | VS Code `DestinoSalienteTest.java:90` | unitarias |
| 9 | `PU-08-riesgo-pxi.png` | VS Code `RiesgoServiceTest.java:62` | unitarias |
| 10 | `PI-06-evidencia-sha256.png` | VS Code `EvidenciasIT.java:119` | integracion |
| 11 | `PUS-01-login.png`, `PUS-04-*.png`, `PUS-07-senales-wazuh.png`, `PUS-09-*.png` | Navegador | usabilidad |
| 12 | `EXT-01-piloto-wazuh-real.png` | pgAdmin/psql (solo lectura) + navegador | integracion |
| 13 | Resto de capturas de código PU/PI/PR | VS Code | según categoría |

## Anexo B — Selecciones exactas ejecutadas

**E-1 (desde `backend`):**
```powershell
$sel = 'CifradoCredencialesTest#alteracionClaveIncorrectaYSustitucionEntreFilasFallan+sinClaveNoHayCifradoYUnaClaveInvalidaAbortaElArranque+unaCredencialV7RevocadaNoCaeALaReferenciaDelOperador,DestinoSalienteTest#rechazaDireccionesInternasMetadatosYFormasEngananosas+unDestinoConIpFijadaCgnatSeAdmiteSinDnsYVerificaTlsContraElNombre,WazuhNormalizadorTest#normalizaUnaAlertaDeDefenderConSusCamposTecnicos+laIdentidadEsElIdDeLaAlertaYNoElAgenteNiLaReglaNiElNombre+laFechaAceptaDesfaseConDosPuntosYZuluComoElMismoInstante,EstadoIncidenteTest#transicionesProhibidasYNingunEstadoPasaASiMismo,RiesgoServiceTest#usaPuntuacionPxIYElNivelDeLaCeldaDelModelo+sinModeloVigenteDa409,PoliticaPasswordTest#elMinimoDelSistemaEs15YNoLoBajaUnaFilaAntiguaConValor12,TotpTest#vectoresRfc6238Sha1+unPasoYaUsadoNoSeAceptaDeNuevoSoloUnoEstrictamenteMayor,LimitadorLoginTest#elTopeGlobalDeLaCuentaFrenaUnAtaqueDistribuidoDesdeMuchasIp,ProteccionCsrfTest#originDebeEstarEnLaListaExacta,EvidenciaValidadorTest#rechazaEjecutablesScriptsYContenidoQueMiente,ChatUnitariasTest#losDatosLleganSinCaracteresDeControlNiDeFormatoPeroConservanSaltosYTabuladores+redactaSecretosYConservaTextoDeNegocio'
mvn -B -ntp test "-Dtest=$sel" "-Dsurefire.failIfNoSpecifiedTests=false"
```
Resultado: `Tests run: 19, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (incluye `redactaSecretosYConservaTextoDeNegocio`, ejecutado como apoyo y no documentado como caso).

**E-2 (desde `backend`, en la misma ventana):**
```powershell
. .\scripts\entorno-pruebas.ps1
$sel = 'AuthIT#loginPorDominioDevuelveTokenYGuardaSoloElHash+quintoFallo_pasaYSextoIntentoDa429ConRetryAfter+elCaracterNulEnLasEntradasDa400EnLugarDeError500,SesionHttpRealIT#loginEmiteCookiesConAtributosRealesYLaSesionFuncionaSoloConCsrfYOrigen,IncidentesIT#registrarIncidenteDevuelveCodigoEstadoNuevoYGeneraHistorialYAuditoria+incidenteInexistenteODeOtraOrganizacionDa404EnTodasLasOperaciones+regresionDeAutenticacionLoginPerfilYLogoutSiguenFuncionando,EvidenciasIT#registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria,RiesgosIT#evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion,SenalesIT#aislamientoEntreOrganizaciones+asociacionesConcurrentesDeLaMismaParejaCreanUnaSolaYTransicionesConcurrentesGanaUna,CredencialesSalientesIT#otraOrganizacionNoVeNiUsaLaCredencial,WazuhPullIT#sondeoPaginadoIncrementalDeduplicadoSoloDeAgentesAprobadosYSinIncidentes+sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos+dosSondeosSimultaneosDeLaMismaFuenteNoSeSolapan+masDeMilAlertasPendientesAvanzanSinEstancarseNiPerderNada'
mvn -B -ntp -Pintegracion test-compile failsafe:integration-test failsafe:verify "-Dit.test=$sel"
```
Resultado (`failsafe-summary.xml`): completadas 16, errores 0, fallos 0, omitidas 0. Por clase: `AuthIT` 3, `SesionHttpRealIT` 1, `IncidentesIT` 3, `EvidenciasIT` 1, `RiesgosIT` 1, `SenalesIT` 2, `CredencialesSalientesIT` 1, `WazuhPullIT` 4. Nota: PowerShell 5.1 muestra un aviso `NativeCommandError` por la advertencia de Mockito en stderr; no indica un fallo (el resumen lo confirma).

## Anexo C — Títulos sugeridos de figuras

- Figura X. Prueba unitaria de integridad del cifrado AES-256-GCM de credenciales técnicas (PU-01).
- Figura X. Validación de destinos salientes contra SSRF (PU-03).
- Figura X. Escala de severidad técnica de alertas Wazuh (PU-05).
- Figura X. Cálculo de riesgo P × I con nivel del modelo 5×5 (PU-08).
- Figura X. Resultado de la ejecución de pruebas unitarias seleccionadas (PU-00).
- Figura X. Aislamiento de incidentes entre organizaciones (PI-05).
- Figura X. Registro de evidencia con huella SHA-256 (PI-06).
- Figura X. Sondeo Wazuh con deduplicación y agentes aprobados (PI-10).
- Figura X. Resultado de la ejecución de pruebas de integración (PI-00).
- Figura X. Regresión de la suite unitaria del backend (PR-09) y del frontend (PR-10).
- Figura X. Pantalla de señales Wazuh en IncideSec (PUS-07).
