# Informe de empaquetado y arranque del JAR (control permanente)

- Fecha de ejecucion: 2026-11-09 (hora local UTC-4, ejecuciones entre 04:02 y 04:04).
- Commit evaluado: `0a522fc` (fix(backend): validar el JAR ejecutable, confirmar el arranque real y detectar regresiones de empaquetado). El arbol de trabajo solo tenia sin seguimiento `.postman/` y `postman/`; no se modifico codigo ni pruebas.
- Alcance: backend (Maven), scripts de arranque y frontend. Ejecutado por el agente `pruebas-incidesec`.
- Todos los datos de este informe provienen de la ejecucion real de los comandos indicados. Lo que no se probo esta en la ultima seccion.

## 1. Causa del fallo original

Un `mvn verify` ejecutado mientras un servidor IncideSec mantenia abierto `target\backend-0.0.1-SNAPSHOT.jar` dejo en `target\` el JAR ordinario de `maven-jar-plugin`: `spring-boot:repackage` no pudo renombrarlo a `.jar.original` porque Windows lo tenia bloqueado. Ese JAR no tiene `Main-Class` ni `BOOT-INF/`, y el arranque fallaba con `no main manifest attribute in backend-0.0.1-SNAPSHOT.jar`. El lanzador solo comprobaba que el archivo existiera, por lo que daba por bueno un artefacto inservible.

## 2. Como se detecta ahora (commit 0a522fc)

| Control | Archivo | Que comprueba | Cuando actua |
|---|---|---|---|
| `Test-JarEjecutable` | `backend/scripts/jar.ps1` | El JAR existe y es un ZIP valido; el manifiesto tiene `Main-Class = org.springframework.boot.loader.launch.JarLauncher` y `Start-Class = com.incidesec.backend.BackendApplication`; existen `BOOT-INF/classes/.../BackendApplication.class` y al menos un `BOOT-INF/lib/*.jar`. Devuelve el motivo del rechazo. `Asegurar-Jar` lo usa (junto con `Test-JarVigente`) para reconstruir con `mvn -DskipTests package` y revalidar. | Antes de cada arranque desde `iniciar-laboratorio.ps1` y `probar-arranque.ps1`. |
| `EmpaquetadoIT` | `backend/src/test/java/com/incidesec/backend/EmpaquetadoIT.java` | Mismas propiedades del JAR (manifiesto, `BOOT-INF/classes`, `BOOT-INF/lib`, `spring-boot-*.jar`, `JarLauncher.class`, `application.properties`) y que el JAR sea mayor que el `.original`. Sin BD ni contexto Spring. | Fase `integration-test` de failsafe, es decir, despues de `package` + `spring-boot:repackage` en `mvn verify -Pintegracion`. |
| `probar-arranque.ps1` | `backend/scripts/probar-arranque.ps1` | Arranca el JAR de verdad (perfil `test`, puerto 18080, sin credenciales de usuarios ni bootstrap), exige proceso vivo, `Started BackendApplication`, ausencia de `APPLICATION FAILED`, y HTTP 401 con el JSON de IncideSec en 4 endpoints sin token. Detiene solo el arbol de procesos que inicio. | Al cerrar un hito que toque backend, dependencias, configuracion, scripts o empaquetado. |

## 3. Verificaciones previas de seguridad

| Verificacion | Resultado real |
|---|---|
| `INCIDESEC_TEST_DB_URL` | `jdbc:postgresql://localhost:5432/Incidesec_test` (termina en `/Incidesec_test`). Usuario y contrasena definidos (valores no impresos). |
| `INCIDESEC_JWT_SECRET` en la sesion | No definida. No hizo falta para `mvn test`/`verify`; `probar-arranque.ps1` genero una clave aleatoria solo para su proceso (no se imprime ni se guarda). |
| Servidor de laboratorio en 8080 / procesos previos | `netstat` no mostro ningun socket en LISTEN en 8080 ni 18080. El unico proceso `java` (PID 40340) es el servidor de lenguaje Java de VS Code, no IncideSec; no se toco. Por tanto el JAR no estaba bloqueado y se uso `mvn verify` completo (no la alternativa sin empaquetado). |
| Bootstrap, migraciones, SQL, `backend/sql` | No ejecutados. |

## 4. Resultados

| # | Comando (desde `backend/` salvo indicacion) | Resultado real | Codigo de salida |
|---|---|---|---|
| 1 | `mvn -B -ntp test` | `Tests run: 173, Failures: 0, Errors: 0, Skipped: 0`. BUILD SUCCESS, 7.0 s. | 0 |
| 2 | `mvn -B -ntp verify -Pintegracion` | `Tests run: 161, Failures: 0, Errors: 0, Skipped: 0` (failsafe, 16 clases `*IT`). BUILD SUCCESS, 24.2 s. En este perfil surefire salto las unitarias (`Tests are skipped`), por eso las 173 unitarias solo constan en el paso 1. `spring-boot:repackage` se ejecuto: `Replacing main artifact ... with repackaged archive` y `The original artifact has been renamed to ...jar.original`. | 0 |
| 2a | `EmpaquetadoIT` (dentro de #2) | `Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.011 s`. Las dos pruebas corrieron y pasaron. | 0 |
| 3 | Inspeccion de `target\` (script PowerShell temporal con `System.IO.Compression.ZipFile` y las funciones de `jar.ps1`) | Ver seccion 5. `Test-JarEjecutable` sobre el JAR: sin motivo de rechazo (valido). Sobre el `.original`: rechazado con `el manifiesto no tiene Main-Class: es un JAR ordinario (falta spring-boot:repackage)`. `Test-JarVigente`: vigente. | 0 |
| 4 | `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-arranque.ps1` | `ARRANQUE VERIFICADO`, 9 lineas OK y 0 FALLA (detalle abajo). | 0 |
| 5 | `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-almacen.ps1` | 19 casos `OK`, `Todos los casos pasaron`. | 0 |
| 6a | `pnpm exec tsc -b` (desde `frontend/`) | Sin errores ni salida. | 0 |
| 6b | `pnpm lint` | `eslint .` sin avisos ni errores. | 0 |
| 6c | `pnpm test` | vitest v5.1.0: `Test Files 10 passed (10)`, `Tests 166 passed (166)`, duracion 28.15 s. Salio el mensaje `Not implemented: navigation to another Document` (2 veces, ruido de jsdom; no es fallo). | 0 |
| 6d | `pnpm build` | Compilado en 562 ms. `dist/assets/index-oeOuOjPp.js` 673.89 kB (gzip 204.10 kB); `index-C1txh1qv.css` 34.10 kB (gzip 9.56 kB). Aviso de Rolldown: chunk mayor de 500 kB tras minificar (no es error; la division de codigo no se aborda aqui). | 0 |

### 4.1 Detalle de `probar-arranque.ps1` (salida literal resumida)

```
OK    base de pruebas: la URL apunta exactamente a Incidesec_test
OK    JAR ejecutable de Spring Boot (manifiesto y estructura verificados)
OK    el servidor responde HTTP en localhost:18080 con el formato de IncideSec (PID 39180)
OK    el proceso Java continua activo
OK    log: "Started BackendApplication"
OK    sin "APPLICATION FAILED" en el log
OK    /api/auth/me -> 401
OK    /api/organizacion/configuracion -> 401
OK    /api/riesgos/modelo -> 401
OK    /api/admin/usuarios -> 401
      proceso de prueba detenido (PID 39180)
ARRANQUE VERIFICADO
```

Los almacenes de logos y evidencias se resolvieron por defecto en `%LOCALAPPDATA%\IncideSec\almacen\...` (fuera del repositorio). Codigo de salida capturado: 0.

Limpieza posterior: ningun socket en LISTEN en 18080 (solo 4 conexiones en `TIME_WAIT`, residuo normal de TCP). El unico proceso `java` es el PID 40340 (servidor de lenguaje de VS Code, anterior a la prueba). No quedaron procesos huerfanos de la prueba.

### 4.2 Clases de integracion ejecutadas (failsafe)

`BackendApplicationIT` 1, `EmpaquetadoIT` 2, `EvidenciasIT` 14, `IncidentesIT` 16, `OrganizacionIT` 15, `RiesgosIT` 19, `AdminIT` 16, `AuditoriaBootstrapIT` 9, `AuthIT` 22, `FuerzaBrutaIT` 6, `InactividadRealIT` 1, `MfaDisponibilidadIT` 4, `PoliticaPrivilegiosIT` 13, `RbacModulosNuevosIT` 5, `RolesAuditoriaIT` 12, `SesionesIT` 6. Total 161 (coincide con el resumen de Maven).

## 5. Inspeccion del artefacto (`backend\target\`)

| Dato | Valor medido |
|---|---|
| `backend-0.0.1-SNAPSHOT.jar` | 59 492 376 bytes (56.7 MB) |
| `backend-0.0.1-SNAPSHOT.jar.original` | 238 805 bytes (233.2 KB), unas 249 veces menor |
| `Main-Class` | `org.springframework.boot.loader.launch.JarLauncher` |
| `Start-Class` | `com.incidesec.backend.BackendApplication` |
| `Spring-Boot-Version` | 4.1.2 |
| `Spring-Boot-Classes` / `Spring-Boot-Lib` | `BOOT-INF/classes/` / `BOOT-INF/lib/` |
| Entradas (archivos) en `BOOT-INF/classes/` | 129 |
| JAR en `BOOT-INF/lib/` | 85 |
| `.original`: lineas `Main-Class` | 0 |
| `.original`: entradas `BOOT-INF/` | 0 (JAR ordinario, como se espera) |

Observacion: la fecha de modificacion del sistema de archivos que mostro PowerShell fue 03:47:14 para el JAR y 03:20:53 para el `.original`, anterior a la ejecucion de #2 (04:02), aunque el log de Maven declara que el JAR se reempaqueto y renombro. Los tamanos antes y despues de #2 son identicos (56.7 MB y 233.2 KB) y la validacion de contenido paso. No se investigo la causa de la marca de tiempo (posible conservacion de la marca por el empaquetado o por el sistema de archivos/OneDrive); no afecta al resultado, pero impide usar la fecha del archivo como prueba de que el JAR se genero en esta ejecucion.

## 6. Archivos modificados por la ejecucion

Ninguno de codigo o pruebas. `git status --short` posterior solo muestra `?? .postman/` y `?? postman/` (ya existian). `target\` y `frontend\dist` son artefactos generados. Se crearon logs temporales fuera del repositorio. Este informe es el unico archivo nuevo.

## 7. Que NO se probo

- Arranque en desarrollo con `mvn spring-boot:run` (solo se arranco el JAR empaquetado con perfil `test`).
- Login real con credenciales de usuarios: `probar-arranque.ps1` solo verifica respuestas 401 sin token.
- Subida y lectura de archivos (logos, evidencias) contra el servidor arrancado; solo se prueba la validacion de rutas del almacen (`probar-almacen.ps1`, 19 casos) y las `*IT` con el contexto de pruebas.
- Navegador / interfaz real contra el backend arrancado, y usabilidad (solo `tsc`, `eslint`, vitest y build).
- Arranques concurrentes (dos lanzadores a la vez) y el caso de otro servicio ocupando 18080 u 8080.
- JAR obsoleto por fuentes posteriores: `Test-JarVigente` devolvio "vigente" pero no se provoco el caso obsoleto ni el caso de JAR bloqueado por un servidor en ejecucion (la regresion original no se reprodujo a proposito, para no tocar un posible servidor del usuario). La deteccion del JAR ordinario se evidencia solo con el `.original`, que `Test-JarEjecutable` rechaza con el motivo esperado.
- Rama de reconstruccion automatica de `Asegurar-Jar` (el JAR ya era valido, por lo que no se ejercito).
- Cobertura de codigo (no se midio; no se declara ninguna cifra).
- Arranque contra `incidesec_dev` (prohibido para pruebas) y el servidor de laboratorio del usuario en 8080 (no estaba en ejecucion; no se toco).
