# Guía de arranque local y de despliegue — IncideSec backend

Estado: arranque local **IMPLEMENTADO y verificado**. Desde 2026-11-09 (commits `0a522fc` y `e95dea6`) el lanzador valida el JAR ejecutable antes de arrancar y solo anuncia el servidor tras confirmar HTTP (§3.14). Verificaciones anteriores: `-SoloVerificar` para `dev` y `lab` (2026-11-08, y `lab` de nuevo el 2026-11-09), y arranque real de `lab` sin `-Bootstrap` el 2026-11-09 (se detuvo después de la comprobación). El arranque real de `dev` **no se ha ejecutado** (esa base no debe recibir datos de prueba). Despliegue en VPS: **DISEÑADO, no probado**.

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
| Clave JWT | **Ya no existe** desde 2026-11-09 (sesión opaca en cookie). `iniciar.ps1` borra un `jwt.key` antiguo si lo encuentra. Las claves MFA no se guardan con DPAPI: van solo en variables de la sesión (ver §2.1) | No |
| Contraseñas de laboratorio (bootstrap) | se piden ocultas en cada `-Bootstrap`; no se guardan | No |

DPAPI (Windows Data Protection API) cifra con una clave ligada a tu usuario de Windows y a este equipo: copiar el archivo a otro equipo o usuario no sirve. Orden de búsqueda de cada secreto: variable de entorno ya definida → archivo DPAPI → pregunta oculta (y se guarda cifrada). Si tenías `INCIDESEC_TEST_DB_PASSWORD` definida en la sesión, el script la respeta y no guarda nada.

No se usa `.env`: así lo fija `CLAUDE.md` y evita que un archivo de texto plano con secretos viva dentro del repositorio. `.gitignore` ya excluye `.env`, `.env.*`, `*.key`, `*.pem` y `backend/config/local.psd1`.

### 2.1 Sesión por cookie, modo local y segundo factor (2026-11-09)

| Variable | Por defecto | Uso |
|---|---|---|
| `INCIDESEC_SESION_COOKIE_SECURE` | `true` | Cookie `Secure`. Con `false` exige `INCIDESEC_SESION_MODO_LOCAL=true` y orígenes localhost. `iniciar.ps1 dev\|lab` lo fija en modo local |
| `INCIDESEC_SESION_COOKIE_NOMBRE` | vacío (`__Host-incidesec_sid` con Secure; `incidesec_sid` sin Secure) | Con `secure=true` debe empezar por `__Host-`; sin Secure no puede llevarlo |
| `INCIDESEC_SESION_MODO_LOCAL` | `false` | Permite la cookie sin Secure en `http://localhost` |
| `INCIDESEC_SESION_BEARER_HABILITADO` | `false` | Solo con perfil `test` (`lab`); fuera de ese perfil el arranque falla. Habilita `X-Incidesec-Token-Mode: body` para Postman |
| `INCIDESEC_CORS_ORIGINS` | `http://localhost:5173` | Orígenes exactos para Origin y Referer y para CORS con credenciales |
| `INCIDESEC_MFA_TOTP_KEY` | vacío | Base64 de 32 bytes para TOTP. Distinta de `INCIDESEC_MFA_SECRET`. Solo con `incidesec.seguridad.mfa.totp-disponible=true` |
| `INCIDESEC_MFA_SECRET` | vacío | Base64 de al menos 32 bytes para códigos de recuperación y OTP. Obligatoria si hay TOTP o correo activos |
| `INCIDESEC_NOTIFICACIONES_CORREO` | `false` | Aviso urgente por correo (sesión 2, 2026-11-15). Con `true` exige SMTP (`SPRING_MAIL_*`) y remitente real; no usar contra `incidesec_dev`. Detalle: `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md` §10 y §13 |
| `INCIDESEC_NOTIFICACIONES_CORREO_PRIORIDADES` | `CRITICA` | Prioridades que generan correo (`CRITICA`, `ALTA`, `MEDIA`). Solo con el correo encendido |
| `INCIDESEC_PLATAFORMA_URL_PUBLICA` | vacío | Base de los enlaces del correo (`https://host` o `http://localhost`). Sin ella, el correo no lleva enlace |
| `incidesec.planificador.habilitado` | `true` (propiedad, no variable de entorno; `false` en el perfil `test`) | Enciende las tareas programadas (sondeo Wazuh, regla de notificaciones, correo y limpieza de sesiones). Ver D-PLAN-01 |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, … | vacío | Solo con `incidesec.seguridad.mfa.correo-disponible=true`. Bloqueado para producción (STARTTLS pendiente, M7) |

No existen `INCIDESEC_JWT_SECRET` ni `INCIDESEC_MFA_ENABLED`. En la configuración versionada `totp-disponible` y `correo-disponible` valen `false`. Para una prueba manual, activarlas solo en la sesión y nunca versionarlas. Si se activa un método sin su clave o sin SMTP, el arranque falla con un mensaje claro. Las claves MFA se definen en la sesión de PowerShell; no van a archivos.

Mensajes ante fallos: base distinta de `Incidesec_test` ("no permitido…"), `java` o `mvn` ausentes en el PATH, driver PostgreSQL no encontrado (ejecutar `mvn -DskipTests package` una vez), contraseña errónea o PostgreSQL apagado ("La base efectiva no es Incidesec_test o no hay conexión…"), secreto que no se puede descifrar (`-OlvidarSecretos`).

## 2.1 Directorios de almacenamiento privado (logotipos y evidencias; 2026-11-09)

| Variable | Valor por defecto que fija el lanzador | Efecto si falta en el servidor |
|---|---|---|
| `INCIDESEC_LOGO_DIR` | `%LOCALAPPDATA%\IncideSec\almacen\logos` | La subida de logotipos responde 503 `ALMACENAMIENTO_NO_CONFIGURADO`; el resto funciona |
| `INCIDESEC_EVIDENCIAS_DIR` | `%LOCALAPPDATA%\IncideSec\almacen\evidencias` | Alta y descarga de evidencias responden 503; listado y detalle funcionan |

- Deben ser **rutas absolutas**, **fuera del repositorio git** y **sin carpetas públicas** (nombres como `static`, `public`, `www`, `htdocs`). Y deben ser **distintas**. La aplicación comprueba las dos primeras condiciones al arrancar (`AlmacenPrivado`, D71); la de distinción la valida el script `backend/scripts/almacen.ps1`.
- `iniciar.ps1` e `iniciar-laboratorio.ps1` cargan `scripts/almacen.ps1`, que define las variables por defecto si no están definidas en la sesión, valida la ruta y muestra la configuración. Con `-SoloVerificar` solo muestra y valida; no arranca.
- **Estado:** `almacen.ps1` se validó con `probar-almacen.ps1` (22 casos, 19/19 el 2026-11-09) y el arranque real de `lab` con estos directorios se ejecutó el 2026-11-09 (se crearon `logos` y `evidencias` bajo `%LOCALAPPDATA%\IncideSec\almacen`; sin errores de almacenamiento en el log). No se probó subida ni descarga contra ese servidor.
- **Causa del fallo corregido (`7f0796b`):** la comprobación de ruta absoluta usaba `-notmatch '^[A-Za-z]:\'`. Su barra final sin escapar hacía fallar la expresión en tiempo de ejecución (`\ no valida al final del patrón`) y abortaba `.\scripts\iniciar.cmd lab` en el paso «2b. Almacen privado». El analizador de sintaxis no lo detecta, porque la expresión es una cadena que solo se evalúa al ejecutar. Ahora se comprueban unidad y separador explícitamente (`C:\...` o `C:/...`; `C:`, `C:carpeta`, rutas relativas y UNC se rechazan; decisión D76).
- **Validador:** `backend/scripts/probar-almacen.ps1` (el informe del 2026-11-09 cita 19 casos; el recuento final tras `e95dea6` está POR VERIFICAR; crea y borra solo carpetas bajo `%TEMP%\incidesec-prueba-almacen-*`). Ejecución: `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-almacen.ps1` desde `backend/`.
- Ejemplo manual, solo para la sesión:
  ```powershell
  $env:INCIDESEC_LOGO_DIR      = 'C:\IncideSec\almacen-privado\logos'
  $env:INCIDESEC_EVIDENCIAS_DIR = 'C:\IncideSec\almacen-privado\evidencias'
  ```
- Los archivos no se borran desde la API de evidencias. Los logotipos reemplazados o retirados sí se borran tras confirmar la transacción.

## 2.2 Herramientas PostgreSQL (2026-11-09)

- `psql.exe`, `pg_dump.exe`, `pg_restore.exe` y `pg_ctl.exe` (PostgreSQL 18.3) están en `D:\Program Files\bin`. No están en el `PATH`: se invocan con la ruta completa.
- Ejemplo de sesión: `$PGBIN = 'D:\Program Files\bin'` y después `& "$PGBIN\psql.exe" --version`.
- Ninguna contraseña se escribe en archivos: `PGPASSWORD` existe solo en el proceso (procedimiento en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §5).

## 2.3 MFA TOTP de laboratorio (actualizado 2026-11-12: habilitado por defecto)
> **Vigente desde 2026-11-12:**
> - `.\scripts\iniciar.cmd lab` carga siempre las claves MFA (DPAPI, nunca se regeneran) y habilita TOTP.
> - Si los factores de `DominioA`/`DominioB` fueron cifrados con otra clave, el backend **aborta** con diagnóstico, sin tocar nada.
> - `-Totp` se acepta por compatibilidad. `-SinTotp` lo apaga. `-Correo` añade el OTP por correo con Mailpit local.
> - Si Ollama local (127.0.0.1:11434) tiene el modelo (`LlmModelo` en `config\local.psd1`, por defecto `qwen2.5:7b-instruct`), también se habilita el asistente LLM. `-SinLlm` lo apaga.
>
> El texto de abajo describe el comportamiento anterior (con `-Totp` opcional) y se conserva como historial.

### Comportamiento anterior (2026-11-10)

Solo en modo `lab`. Habilita el TOTP **únicamente en esa ejecución**. No activa `mfaObligatorio` ni el OTP por correo. `application.properties` conserva `totp-disponible=false` y `correo-disponible=false`.

- Carga las claves con `scripts\mfa-lab.ps1 Cargar`: `INCIDESEC_MFA_SECRET` e `INCIDESEC_MFA_TOTP_KEY`, Base64 de 32 bytes aleatorios y distintos. Se generan **una sola vez**, se guardan con DPAPI en `%LOCALAPPDATA%\IncideSec\mfa-secret.key` y `mfa-totp.key`, y nunca se regeneran. Si falta una de las dos, el script aborta.
- Fija `INCIDESEC_SEGURIDAD_MFA_TOTP_DISPONIBLE=true` solo en el proceso del servidor.
- Sin `-Totp` el script elimina de su entorno esas variables y también `INCIDESEC_MFA_SECRET` e `INCIDESEC_MFA_TOTP_KEY`, así que el TOTP queda apagado.
- Con `-Totp`, las claves se retiran del entorno al detener el servidor (bloque `finally`).
- `GuardiaTotpLaboratorio`: si `totp-disponible=true` y el perfil activo no es `test`, el arranque **falla**. El TOTP es exclusivo de laboratorio.
- Para habilitar TOTP en la política de A no hace falta SQL: se hace en `/seguridad` como ADMIN de A (`docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` §4.1). El SQL `habilitar_totp_laboratorio.sql` queda como alternativa con autorización y respaldo.
- Las claves nunca se imprimen ni se registran. `mfa-lab.ps1 Estado` muestra solo existencia y una huella corta.
- **Perder `mfa-totp.key` deja inservibles los secretos TOTP ya inscritos.** Para recuperar: restablecer el factor desde Administración (acción de restablecer MFA) o restaurar una copia con `mfa-lab.ps1 Importar`.
- `iniciar.ps1 -OlvidarSecretos` **no** borra las claves MFA. Se borran solo con `.\scripts\mfa-lab.ps1 Olvidar -Confirmo`, que deja inservibles los factores inscritos.
- Copia de respaldo: `.\scripts\mfa-lab.ps1 Exportar -Ruta <archivo absoluto fuera del repositorio y de OneDrive>`. Formato `INCIDESEC-MFA-BACKUP-V2`: PBKDF2-HMAC-SHA256 con 600 000 iteraciones, 64 bytes (32 AES + 32 HMAC-SHA256), cifrar y autenticar. Frase de 14 caracteres como mínimo. `Importar` verifica el MAC en tiempo constante antes de descifrar y rechaza frase incorrecta o copia alterada. El parámetro `-Frase` existe solo para pruebas.
- `Cargar` usa el mutex `Local\IncideSecMfaLab`: cuatro cargas simultáneas producen un solo par de claves.
- Probado en Windows PowerShell 5.1 (5.1.26100) con el script en directorio temporal: exportar e importar, frase incorrecta y copia alterada rechazadas, restauración idéntica y cuatro cargas simultáneas.

Procedimientos: prueba manual en `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md`; habilitación de TOTP en la base y reversión en `docs/arquitectura/PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md`.

Estado: el arranque con TOTP habilitado se verificó con `probar-arranque.ps1` (ARRANQUE VERIFICADO, ejecución registrada en el informe `docs/pruebas/2026-11-10/INFORME_CIERRE_MFA_LAB_Y_C6.md`). Tras los últimos cambios (guardia de perfil, retirada de claves al detener, copia V2, mutex) el arranque **no se repitió**: el JAR está bloqueado por el servidor de laboratorio en marcha. POR VERIFICAR con `probar-arranque.ps1` después de detener ese servidor. La prueba manual con usuarios reales **no está ejecutada**.

## 3. Cómo funciona el arranque (con ejemplos del proyecto)

**3.1 Qué pasa con `mvn spring-boot:run`.** Maven lee `backend/pom.xml`, descarga dependencias a `~/.m2`, compila `src/main/java` a `target/classes` y, mediante `spring-boot-maven-plugin`, lanza una JVM con `BackendApplication.main`. Sin pasos de empaquetado. Con `mvn package` se genera `target/backend-0.0.1-SNAPSHOT.jar`: primero un JAR ordinario (`maven-jar-plugin`) y después, por `spring-boot:repackage`, el JAR ejecutable autocontenido (§3.14).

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

**3.13 Credenciales en producción.** Nada dentro del código ni del jar. Las mismas variables que hoy (`INCIDESEC_DB_URL`, `INCIDESEC_DB_USER`, `INCIDESEC_DB_PASSWORD`, `INCIDESEC_CORS_ORIGINS`, `INCIDESEC_SESION_COOKIE_SECURE`, `INCIDESEC_MFA_SECRET` si hay MFA, …) se entregan por el `EnvironmentFile` de systemd o, mejor, por credenciales de systemd o un gestor de secretos. El bootstrap solo escribe en `Incidesec_test` (guarda fija, D107; no hay propiedad para cambiarla). Se ejecuta solo la primera vez y luego se apaga. La base de producción no existe aún en este proyecto.

## 3.14 JAR ejecutable: qué es, cómo se genera y por qué falla

**Qué es un JAR.** Un JAR es un archivo ZIP con clases Java compiladas y un manifiesto (`META-INF/MANIFEST.MF`) con metadatos. `java -jar archivo.jar` lee ese manifiesto para saber qué arrancar.

**JAR ordinario frente a JAR ejecutable de Spring Boot.**
- Un **JAR ordinario** solo contiene las clases del proyecto. No lleva las librerías (Spring, PostgreSQL, etc.) y no declara una clase inicial completa, así que `java -jar` no puede arrancar la aplicación.
- Un **JAR ejecutable** de Spring Boot contiene además:
  - `BOOT-INF/classes/`: las clases de IncideSec.
  - `BOOT-INF/lib/`: las librerías, como JAR anidados (85 en la medición del 2026-11-09).
  - el cargador `org.springframework.boot.loader.launch.JarLauncher`, que sabe leer esas carpetas anidadas.

**Qué hace cada paso.**
1. `mvn package` compila el código y `maven-jar-plugin` crea el JAR ordinario en `target\backend-0.0.1-SNAPSHOT.jar`.
2. `spring-boot:repackage` se ejecuta en la misma fase porque el `spring-boot-starter-parent` lo enlaza así; el `pom.xml` del proyecto no lo configura. Renombra el JAR ordinario a `backend-0.0.1-SNAPSHOT.jar.original` y escribe el ejecutable con el nombre original. El `.original` se conserva (238 805 bytes en la medición); el ejecutable pesa 59 492 376 bytes.
3. Si Windows no permite el renombrado del paso 2, el JAR ordinario queda en `target\` y el fallo aparece después, al arrancar.

**Por qué falla con el JAR abierto.** Windows no permite renombrar ni reemplazar un archivo que otro proceso tiene abierto. Un servidor IncideSec en ejecución mantiene abierto su JAR. Por eso, antes de `mvn package` o `mvn verify`, hay que detener ese servidor. Caso real: `docs/pruebas/2026-11-09/INFORME_EMPAQUETADO_Y_ARRANQUE.md` §1.

**Main-Class y Start-Class.** Son atributos del manifiesto. Extracto medido en el JAR ejecutable (informe del 2026-11-09):

```
Main-Class: org.springframework.boot.loader.launch.JarLauncher
Start-Class: com.incidesec.backend.BackendApplication
Spring-Boot-Version: 4.1.2
Spring-Boot-Classes: BOOT-INF/classes/
Spring-Boot-Lib: BOOT-INF/lib/
```

- `Main-Class` es la clase que Java ejecuta primero: el cargador de Spring Boot, que prepara las librerías a partir de `BOOT-INF/`.
- `Start-Class` es la clase real de la aplicación (`com.incidesec.backend.BackendApplication`), que el cargador invoca después.
- El JAR ordinario no tiene `Main-Class` ni `Start-Class`. Por eso Java responde `no main manifest attribute, in ...`.

**Cómo ejecutar IncideSec correctamente.**

```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
.\scripts\iniciar.cmd lab
```

```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\frontend"
pnpm dev
```

Con `lab`, el lanzador: (1) comprueba las variables `INCIDESEC_TEST_DB_*` y que la URL sea `Incidesec_test`; (2) prepara el almacén privado (no hay clave JWT desde 2026-11-09); (3) verifica la base por JDBC de solo lectura; (4) valida el JAR y lo reconstruye si hace falta; (5) arranca Java y espera una respuesta HTTP 401 con formato de IncideSec; (6) solo entonces escribe `Servidor DISPONIBLE en http://localhost:8080 (PID ...)`. Para detenerlo use Ctrl+C. El lanzador detiene el árbol de procesos que inició; el comportamiento de Ctrl+C no se ha probado (POR VERIFICAR). No use `dev` para pruebas que escriban datos.

**Cómo diagnosticar un arranque fallido.**

| Síntoma (texto del error) | Causa | Acción |
|---|---|---|
| `no main manifest attribute, in ...backend-0.0.1-SNAPSHOT.jar` | JAR ordinario: `repackage` no se completó | Ejecutar `.\scripts\iniciar.cmd lab` (reconstruye) o `mvn -B -ntp -DskipTests package` con el servidor detenido |
| `Unable to rename ...backend-0.0.1-SNAPSHOT.jar` a `...jar.original` | Otro proceso (un servidor IncideSec en ejecución) tiene el JAR abierto | Detener ese servidor (su ventana o Ctrl+C) y repetir `mvn package` |
| `JAR no utilizable: ...` seguido de `Reconstruyendo` | El lanzador detectó un JAR ordinario, obsoleto o dañado | Esperar. Si aparece `Fallo "mvn package"`, revisar el bloqueo del JAR |
| `El puerto 8080 ya esta en uso` | Otro proceso o un servidor IncideSec anterior | Detener el proceso anterior, o usar `-Puerto N` (el proxy de `pnpm dev` apunta a 8080) |
| `El puerto 8080 lo atiende otro proceso` | Un servicio distinto de IncideSec escucha en el puerto | Detener ese servicio. El lanzador no da el arranque por bueno |
| `Java termino con codigo N antes de estar disponible` | Java terminó durante el arranque (configuración, base o bean) | Leer las últimas líneas que muestra el lanzador y los logs de `%TEMP%` |
| `responde HTTP N sin el formato de IncideSec` | Otro servicio responde en el puerto | Igual que la fila anterior |
| `Sin respuesta HTTP en 120 s` | Arranque bloqueado o muy lento; el puerto no responde | Revisar los logs de `%TEMP%` |
| `La variable SPRING_DATASOURCE_... esta definida` | Variable de Spring en la sesión que prevalece sobre `INCIDESEC_*` | Ejecutar `Remove-Item Env:NOMBRE` y repetir |
| `401` con `{"codigo":"NO_AUTENTICADO",...}` en `/api/auth/me` | Correcto: el servidor responde y exige autenticación | Ninguna. No prueba el login |
| Error de conexión (sin respuesta) | El servidor no escucha | No es un 401. Revisar logs |
| `Servidor DISPONIBLE en ...` | Proceso vivo y respuesta HTTP de IncideSec confirmadas | Ninguna |

**Logs.** Con `lab`: `%TEMP%\incidesec-lab-servidor.out.log` y `.err.log`. `probar-arranque.ps1` usa `%TEMP%\incidesec-prueba-arranque.*.log`. Las últimas líneas enmascaran `password`, `secret` y `token`. Los logs pueden contener el correo del administrador de laboratorio y no se rotan: bórrelos cuando no los necesite (decisión pendiente de la auditoría; ver `docs/estado/ESTADO_ACTUAL.md` §10).

**Pruebas de empaquetado y arranque.**
- `EmpaquetadoIT` (3 pruebas; `backend/src/test/java/com/incidesec/backend/EmpaquetadoIT.java`): se ejecuta en la fase `integration-test` de failsafe, después de `package` y `repackage`, con `mvn -B -ntp verify -Pintegracion`. Comprueba el manifiesto, `BOOT-INF/`, que el JAR sea mayor que el `.original` y que no sea anterior a `pom.xml` ni a `src/main`. Sin `package` previo, no prueba el empaquetado.
- `probar-arranque.ps1` (desde `backend/`): `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-arranque.ps1`. Arranca el JAR con el perfil `test` en el puerto 18080, sin credenciales de usuario ni bootstrap. Exige `INCIDESEC_TEST_DB_*` apuntando a `Incidesec_test`, proceso vivo, `Started BackendApplication`, ausencia de `APPLICATION FAILED` y HTTP 401 con formato de IncideSec en `/api/auth/me`, `/api/organizacion/configuracion`, `/api/riesgos/modelo` y `/api/admin/usuarios`. Código 0 = `ARRANQUE VERIFICADO`; 1 = fallo. Detiene solo su proceso.
- Un `BUILD SUCCESS` o la existencia del JAR no demuestran que la aplicación arranque. El 401 prueba que el servidor responde; no prueba el login ni el acceso a datos.

**Límites y pendientes.** No probado: el arranque de `dev`, el login contra el servidor arrancado, y el caso de un JAR bloqueado por un servidor vivo (no se reprodujo a propósito). Pendientes de la auditoría de scripts: ver `docs/estado/ESTADO_ACTUAL.md` §10 y `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §1.

## 4. Pruebas realizadas del script (2026-11-08)

- Sintaxis: `iniciar.ps1` e `iniciar-laboratorio.ps1` analizados con el parser de PowerShell, 0 errores.
- Corrección posterior (misma fecha): la primera versión de `dev` verificaba `Incidesec_test` (el informe `base=Incidesec_test` era exacto, pero `dev` estaba mal diseñado: no apuntaba a `incidesec_dev`). Ahora cada modo tiene su base.
- `iniciar.cmd lab -SoloVerificar`: `base=Incidesec_test version=18.3 read_only_tx=on`.
- `iniciar.cmd dev -SoloVerificar`: `base=incidesec_dev version=18.3 read_only_tx=on` (se reutilizó la contraseña de la sesión solo para esa lectura).
- Selección: `DbNameDev=Incidesec_test` en `dev` aborta; `DbName=incidesec_dev` en `lab` aborta.
- Rechazo de `-Bootstrap` en modo `dev`: aborta.
- No se ejecutó el arranque completo, ningún bootstrap ni escritura en PostgreSQL.

### 2026-11-09
- `iniciar.cmd lab -SoloVerificar`: sin `local.psd1` (valores por defecto); base `jdbc:postgresql://localhost:5432/Incidesec_test`, usuario `postgres`, puerto 8080; contraseña tomada de `INCIDESEC_TEST_DB_PASSWORD` ya definida (no se imprime); `INCIDESEC_LOGO_DIR` e `INCIDESEC_EVIDENCIAS_DIR` por defecto bajo `%LOCALAPPDATA%\IncideSec\almacen`; verificación JDBC `base=Incidesec_test version=18.3 read_only_tx=on`.
- `iniciar.cmd dev -SoloVerificar`: `base=incidesec_dev version=18.3 read_only_tx=on`.
- Arranque real `iniciar.cmd lab` (sin `-Bootstrap`): Hibernate `ddl-auto=validate` correcto con las entidades nuevas; HikariPool a `Incidesec_test` (PostgreSQL 18.3); Tomcat en el puerto 8080; arranque en 5.934 s; `GET /api/auth/me` sin token responde 401. El proceso se detuvo al terminar. No se probó login ni subida de archivos.
- `probar-almacen.ps1`: 19/19 OK (lista de casos en `docs/pruebas/2026-11-09/INFORME_ARRANQUE_LABORATORIO_Y_RESPALDO.md`).
- Error corregido y causa: §2.1 (commit `7f0796b`, decisión D76).

### 2026-11-09 (JAR ejecutable y arranque verificado; commits `0a522fc` y `e95dea6`)
- Informe `docs/pruebas/2026-11-09/INFORME_EMPAQUETADO_Y_ARRANQUE.md` (escrito por `pruebas-incidesec`; **previo al commit `e95dea6`**): `mvn -B -ntp test` 173/0 fallos; `mvn -B -ntp verify -Pintegracion` 161/0 fallos (`EmpaquetadoIT` 2/2); `probar-arranque.ps1` ARRANQUE VERIFICADO (código 0; HTTP 401 en 4 endpoints).
- Comunicado por el agente principal tras `e95dea6` (no reejecutado por el documentador): integración 162/0 fallos (`EmpaquetadoIT` 3); `probar-almacen.ps1` con 22 casos (POR VERIFICAR: el informe cita 19); arranque real de `.\scripts\iniciar.cmd lab` sin `-Bootstrap`: «Servidor DISPONIBLE» tras confirmar, `GET /api/auth/me` con 401 `NO_AUTENTICADO`, proceso detenido y puerto 8080 libre.
- Antes de este hito, el lanzador escribía «Servidor en http://localhost:8080» antes de arrancar Java, y `java -jar` fallaba con `no main manifest attribute`. Ahora el anuncio va después de la confirmación HTTP (D87 y D88).
- No ejecutado: arranque de `dev`; login real contra el servidor arrancado; subidas de archivos.
