# Guía de arranque local y de despliegue — IncideSec backend

Estado: arranque local **IMPLEMENTADO y verificado** con `-SoloVerificar` (2026-11-08); el arranque completo de `dev` y `lab` con el script **no se ejecutó** en esta sesión. Despliegue en VPS: **DISEÑADO, no probado**.

## 1. Uso diario (dos comandos)

Desde `backend/` en una terminal de VS Code (PowerShell):

```powershell
.\scripts\iniciar.cmd dev      # desarrollo: mvn spring-boot:run en primer plano
.\scripts\iniciar.cmd lab      # laboratorio: jar + perfil test, para Postman
```

Opciones: `-SoloVerificar` (comprueba configuración, secretos y base; no arranca), `-Reconstruir` (recompila el jar, solo `lab`), `-Bootstrap` (solo `lab`, ver §3.11), `-OlvidarSecretos` (borra los secretos guardados), `-Puerto N`.

`iniciar.cmd` llama a `iniciar.ps1` con `powershell -ExecutionPolicy RemoteSigned` **solo para ese proceso**: no se usa `Set-Executionpolicy` y la política de Windows no cambia. `iniciar.ps1` reutiliza `iniciar-laboratorio.ps1` en modo `lab`.

| | `dev` | `lab` |
|---|---|---|
| Arranque | `mvn spring-boot:run` (compila y corre desde el código; puerto 8080) | `java -jar target\backend-0.0.1-SNAPSHOT.jar` con `--spring.profiles.active=test` |
| Perfil | por defecto (BCrypt coste 12; lee `INCIDESEC_DB_*`) | `test` (BCrypt coste 4, `INCIDESEC_TEST_DB_*`, protegido por `PerfilTestGuard`) |
| Base | **`incidesec_dev`** | **`Incidesec_test`** |
| Bootstrap | nunca (el script lo rechaza y `BootstrapRunner` solo acepta `Incidesec_test`) | solo con `-Bootstrap` |
| Variables | `INCIDESEC_DB_URL/USER/PASSWORD` | `INCIDESEC_TEST_DB_URL/USER/PASSWORD` |
| Contraseña guardada en | `%LOCALAPPDATA%\IncideSec\bd-dev.pwd` | `%LOCALAPPDATA%\IncideSec\bd-test.pwd` |
| Uso | programar y ver logs | probar con Postman |

Cada modo apunta a **una sola** base y el script lo impone: `dev` exige exactamente `incidesec_dev` y `lab` exactamente `Incidesec_test` (config `DbNameDev` / `DbName`; cualquier otro valor, o intercambiarlos, aborta). Antes de arrancar se descartan las variables heredadas del otro entorno (`dev` borra `INCIDESEC_TEST_DB_*`; `lab` borra `INCIDESEC_DB_*`) y `VerificarEsquema dev|test` comprueba `current_database()` en una transacción de solo lectura.

**Advertencia sobre `dev`:** el arranque de Spring no escribe (bootstrap apagado, `ddl-auto=validate`), pero cualquier login o POST de la API sí escribe en `incidesec_dev` (`sesiones`, `eventos_auditoria`, `incidentes`). La regla del proyecto es no escribir datos de prueba en esa base: use `dev` para ver el arranque y GET sin datos, y `lab` para probar con Postman. El script imprime este aviso al iniciar `dev`.

## 2. Dónde queda cada cosa

| Qué | Dónde | ¿Versionado? |
|---|---|---|
| Valores no sensibles (host, puerto, nombre de base, usuario, dominios de laboratorio) | `backend/config/local.psd1` (opcional; plantilla `backend/config/local.example.psd1`) | No (`.gitignore`); la plantilla sí |
| Contraseña de PostgreSQL | `%LOCALAPPDATA%\IncideSec\bd-test.pwd`, cifrada con DPAPI | No, fuera del repositorio |
| Clave JWT | `%LOCALAPPDATA%\IncideSec\jwt.key`, generada con 32 bytes aleatorios y cifrada con DPAPI | No, fuera del repositorio |
| Contraseñas de laboratorio (bootstrap) | se piden ocultas en cada `-Bootstrap`; no se guardan | No |

DPAPI (Windows Data Protection API) cifra con una clave ligada a tu usuario de Windows y a este equipo: copiar el archivo a otro equipo o usuario no sirve. Orden de búsqueda de cada secreto: variable de entorno ya definida → archivo DPAPI → pregunta oculta (y se guarda cifrada). Si tenías `INCIDESEC_TEST_DB_PASSWORD` definida en la sesión, el script la respeta y no guarda nada.

No se usa `.env`: así lo fija `CLAUDE.md` y evita que un archivo de texto plano con secretos viva dentro del repositorio. `.gitignore` ya excluye `.env`, `.env.*`, `*.key`, `*.pem` y `backend/config/local.psd1`.

Mensajes ante fallos: base distinta de `Incidesec_test` ("no permitido…"), `java` o `mvn` ausentes en el PATH, driver PostgreSQL no encontrado (ejecutar `mvn -DskipTests package` una vez), contraseña errónea o PostgreSQL apagado ("La base efectiva no es Incidesec_test o no hay conexión…"), secreto que no se puede descifrar (`-OlvidarSecretos`).

## 2.1 Directorios de almacenamiento privado (logotipos y evidencias; 2026-11-09)

| Variable | Valor por defecto que fija el lanzador | Efecto si falta en el servidor |
|---|---|---|
| `INCIDESEC_LOGO_DIR` | `%LOCALAPPDATA%\IncideSec\almacen\logos` | La subida de logotipos responde 503 `ALMACENAMIENTO_NO_CONFIGURADO`; el resto funciona |
| `INCIDESEC_EVIDENCIAS_DIR` | `%LOCALAPPDATA%\IncideSec\almacen\evidencias` | Alta y descarga de evidencias responden 503; listado y detalle funcionan |

- Deben ser **rutas absolutas**, **fuera del repositorio git** y **sin carpetas públicas** (nombres como `static`, `public`, `www`, `htdocs`). Y deben ser **distintas**. La aplicación comprueba las dos primeras condiciones al arrancar (`AlmacenPrivado`, D71); la de distinción la valida el script `backend/scripts/almacen.ps1`.
- `iniciar.ps1` e `iniciar-laboratorio.ps1` cargan `scripts/almacen.ps1`, que define las variables por defecto si no están definidas en la sesión, valida la ruta y muestra la configuración. Con `-SoloVerificar` solo muestra y valida; no arranca.
- **Estado:** `almacen.ps1` se validó solo con el analizador de sintaxis de PowerShell. **El arranque con estos directorios no se ha ejecutado** (POR VERIFICAR).
- Ejemplo manual, solo para la sesión:
  ```powershell
  $env:INCIDESEC_LOGO_DIR      = 'C:\IncideSec\almacen-privado\logos'
  $env:INCIDESEC_EVIDENCIAS_DIR = 'C:\IncideSec\almacen-privado\evidencias'
  ```
- Los archivos no se borran desde la API de evidencias. Los logotipos reemplazados o retirados sí se borran tras confirmar la transacción.

## 3. Cómo funciona el arranque (con ejemplos del proyecto)

**3.1 Qué pasa con `mvn spring-boot:run`.** Maven lee `backend/pom.xml`, descarga dependencias a `~/.m2`, compila `src/main/java` a `target/classes` y, mediante `spring-boot-maven-plugin`, lanza una JVM con `BackendApplication.main`. Sin pasos de empaquetado. Con `mvn package` se genera el jar autocontenido `target/backend-0.0.1-SNAPSHOT.jar`.

**3.2 Maven frente al script PowerShell.** Maven compila, prueba y ejecuta Java; no sabe qué base es la correcta ni de dónde salen las claves. El script prepara el entorno (variables, verificación de base, secretos) y luego invoca a Maven o a `java -jar`. Es la capa de seguridad operativa del laboratorio.

**3.3 Qué hace Spring Boot al iniciar.** Crea el contexto, lee `application.properties` (más `application-test.properties` si el perfil es `test`), resuelve los `${...}` con variables de entorno, abre el pool de conexiones, Hibernate valida que las entidades coincidan con las tablas (`ddl-auto=validate`, no crea ni altera nada), instancia seguridad (`SecurityConfig`, `JwtConfig`), ejecuta los `ApplicationRunner` (el `BootstrapRunner` se salta si `incidesec.bootstrap.enabled=false`) y abre Tomcat en el puerto 8080.

**3.4 Perfiles.** Un perfil es un sufijo de archivo de propiedades. `--spring.profiles.active=test` hace que `application-test.properties` se cargue encima de `application.properties`; allí `spring.datasource.url=${INCIDESEC_TEST_DB_URL}` sustituye la conexión y `incidesec.bcrypt-strength=4` abarata BCrypt. Sin perfil activo se usa solo `application.properties` con `${INCIDESEC_DB_URL}`.

**3.5 Variables de entorno.** `application.properties` no contiene valores: dice `spring.datasource.password=${INCIDESEC_DB_PASSWORD}`. Spring pide a Java la variable del proceso (`System.getenv`). Si no existe y no hay valor por defecto (`${VAR:valor}`), el arranque falla: por eso no hay contraseñas "olvidadas" en el código.

**3.6 Conexión a PostgreSQL.** Spring crea un pool (HikariCP) con la URL, usuario y contraseña, usando el driver `org.postgresql`. Antes de arrancar, el script abre una conexión de solo lectura con `backend/tools/VerificarEsquema.java` y comprueba `SELECT current_database()`; el mismo control existe dentro de la aplicación (`GuardiaBdPruebas`, `PerfilTestGuard`, `BootstrapRunner`).

**3.7 URL JDBC.** `jdbc:postgresql://localhost:5432/Incidesec_test`: protocolo JDBC, subprotocolo PostgreSQL, equipo `localhost`, puerto `5432`, base `Incidesec_test` (la `I` mayúscula importa: el nombre se compara con `equals`). Es una dirección, no un secreto, por eso va en `local.psd1`; la contraseña no.

**3.8 Por qué `$env:` es temporal.** `$env:INCIDESEC_TEST_DB_PASSWORD = '…'` crea la variable solo en el proceso de PowerShell actual (y sus hijos). Al cerrar la terminal desaparece. Es bueno para secretos (no quedan en disco) y malo para comodidad: de ahí el archivo DPAPI, que permite volver a cargarla en cada arranque sin escribirla. Una variable persistente (`setx` o Panel de control) queda en texto legible en el registro de Windows: no se usa.

**3.9 `.env` frente a variable de entorno.** La variable de entorno vive en la memoria de un proceso. `.env` es un archivo de texto en disco que una herramienta lee y convierte en variables; si se versiona o se comparte por error, filtra todo. Aquí se evita el `.env`; se emplean variables más el almacén DPAPI.

**3.10 `Test-Path Env:INCIDESEC_TEST_DB_PASSWORD`.** Comprueba si la variable existe, sin mostrar su valor. Devuelve `True` o `False`. Es la forma segura de verificar la configuración (nunca `echo` de un secreto).

**3.11 Bootstrap.** Es un arranque único que inserta datos iniciales (organización, administrador, permisos del catálogo y roles) mediante `BootstrapRunner` y `BootstrapService`. Es idempotente, escribe en la base y solo corre si `current_database()` es `Incidesec_test`. No debe ejecutarse a diario porque modifica datos y exige contraseñas; basta repetirlo cuando cambie el catálogo de permisos (casos actuales: `INCIDENTES_*` y `RIESGOS_*`; procedimiento de riesgos en `backend/sql/riesgos/README.md` §B) o se recree la base. En `iniciar.ps1` solo ocurre con `lab -Bootstrap`; el arranque final siempre lo apaga (`INCIDESEC_BOOTSTRAP_ENABLED=false`).

**3.12 Backend en un VPS Ubuntu (diseño, no probado).** Instalar Java 21 y PostgreSQL; crear un usuario del sistema `incidesec`; copiar el jar a `/opt/incidesec/`; definir una unidad systemd que ejecute `java -jar /opt/incidesec/backend.jar` con `EnvironmentFile=/etc/incidesec/entorno` (propietario root, permisos `600`); poner Nginx con HTTPS delante (el limitador de login necesita `X-Forwarded-For` de confianza, ver `ESTADO_ACTUAL.md` §10); PostgreSQL escuchando solo en `localhost`; usar el usuario de aplicación con privilegios mínimos (`backend/sql/privilegios_minimos_aplicacion.sql`, hoy no aplicado). Comandos de gestión: `systemctl start|status incidesec`, `journalctl -u incidesec`.

**3.13 Credenciales en producción.** Nada dentro del código ni del jar. Las mismas variables que hoy (`INCIDESEC_DB_URL`, `INCIDESEC_DB_USER`, `INCIDESEC_DB_PASSWORD`, `INCIDESEC_JWT_SECRET`, `INCIDESEC_CORS_ORIGINS`, …) se entregan por el `EnvironmentFile` de systemd o, mejor, por credenciales de systemd o un gestor de secretos. Bootstrap solo la primera vez y con `INCIDESEC_BOOTSTRAP_BD_PERMITIDA` apuntando a esa base; luego se apaga. La base de producción no existe aún en este proyecto.

## 4. Pruebas realizadas del script (2026-11-08)

- Sintaxis: `iniciar.ps1` e `iniciar-laboratorio.ps1` analizados con el parser de PowerShell, 0 errores.
- Corrección posterior (misma fecha): la primera versión de `dev` verificaba `Incidesec_test` (el informe `base=Incidesec_test` era exacto, pero `dev` estaba mal diseñado: no apuntaba a `incidesec_dev`). Ahora cada modo tiene su base.
- `iniciar.cmd lab -SoloVerificar`: `base=Incidesec_test version=18.3 read_only_tx=on`.
- `iniciar.cmd dev -SoloVerificar`: `base=incidesec_dev version=18.3 read_only_tx=on` (se reutilizó la contraseña de la sesión solo para esa lectura).
- Selección: `DbNameDev=Incidesec_test` en `dev` aborta; `DbName=incidesec_dev` en `lab` aborta.
- Rechazo de `-Bootstrap` en modo `dev`: aborta.
- No se ejecutó el arranque completo, ningún bootstrap ni escritura en PostgreSQL.
