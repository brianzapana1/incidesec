# IncideSec — Backend (módulo de seguridad)

API REST en **Java 21 + Spring Boot 4.1.2** con Spring Security, JWT y PostgreSQL. Este módulo cubre: **autenticación, autorización por permisos, sesiones revocables, usuarios, roles, auditoría y aislamiento entre organizaciones (multiempresa)**.

> Lea primero la sección *Estado* para saber qué está probado y qué falta.

## 1. Requisitos (Windows)
- JDK 21 (`java -version` debe decir 21).
- Maven 3.9+ (`mvn -version`).
- PostgreSQL con las bases ya creadas: `incidesec_dev` (desarrollo) e **`Incidesec_test`** (pruebas; respete las mayúsculas). Esquema de referencia: 34 tablas (`docs/IncideSec_Esquema_Completo_34_Tablas.sql`). Desde el 2026-11-09 `Incidesec_test` tiene 39 tablas (V36 aplicada); `incidesec_dev` sigue en 34. **No** ejecute ese SQL si las tablas ya existen.
- PowerShell. (Opcional) Postman.

## 2. Reglas de oro
1. Todo lo que **escribe** datos va contra **`Incidesec_test`**. Nunca escriba en `incidesec_dev`.
2. No ponga contraseñas, claves ni tokens en archivos, capturas ni mensajes.
3. El esquema no se modifica desde el código (`ddl-auto=validate`). Los cambios de esquema están en `sql/` y **requieren aprobación**.

## 3. Variables de entorno
| Variable | Para qué | Obligatoria |
|---|---|---|
| `INCIDESEC_TEST_DB_URL` | `jdbc:postgresql://localhost:5432/Incidesec_test` | para pruebas y laboratorio |
| `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD` | usuario/clave de PostgreSQL | idem |
| `INCIDESEC_DB_URL`, `INCIDESEC_DB_USER`, `INCIDESEC_DB_PASSWORD` | base de desarrollo (arranque normal sin perfil `test`) | solo desarrollo |
| `INCIDESEC_JWT_SECRET` | clave JWT: Base64 de ≥ 32 bytes aleatorios | sí, para arrancar |
| `INCIDESEC_JWT_SECRET_ANTERIOR` | clave anterior, solo durante una rotación (solo verifica) | no |
| `INCIDESEC_CORS_ORIGINS` | orígenes permitidos, p. ej. `http://localhost:5173` | no |
| `INCIDESEC_LOGO_DIR` | directorio **absoluto y privado** para logotipos de organización (fuera del repositorio y de cualquier carpeta pública). Vacío = la subida responde 503 `ALMACENAMIENTO_NO_CONFIGURADO`; una ruta relativa impide arrancar | no para arrancar; sí para subir logotipos |
| `INCIDESEC_EVIDENCIAS_DIR` | directorio **absoluto y privado**, distinto de `INCIDESEC_LOGO_DIR`, para evidencias de incidentes (mismas reglas: fuera del repositorio y de carpetas públicas). Los lanzadores `scripts\iniciar.*` definen ambas por defecto en `%LOCALAPPDATA%\IncideSec\almacen\{logos,evidencias}` | no para arrancar; sí para el módulo de evidencias |
| `INCIDESEC_MFA_SECRET`, `INCIDESEC_MFA_TOTP_KEY`, `SPRING_MAIL_*` (+ `incidesec.seguridad.mfa.totp-disponible` / `correo-disponible`) | segundo factor TOTP / correo (solo si la bandera del metodo esta activa) | no (apagado) |
| `INCIDESEC_BOOTSTRAP_*` | crear organización + administrador inicial (ver §5) | solo la primera vez |

Generar una clave JWT segura en PowerShell:
```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
$env:INCIDESEC_JWT_SECRET = [Convert]::ToBase64String($b)     # solo esta sesión
```

## 4. Compilar y probar
```powershell
cd backend
mvn -B -ntp test                          # pruebas unitarias (no usan PostgreSQL)
mvn -B -ntp verify -Pintegracion          # pruebas de integración contra Incidesec_test (exige INCIDESEC_TEST_DB_*)
```
Los informes quedan en `target/surefire-reports/` (unitarias) y `target/failsafe-reports/` (integración). Antes de cualquier prueba de integración, `GuardiaBdPruebas` comprueba `SELECT current_database()` y **aborta** si la base no es exactamente `Incidesec_test`.

## 5. Arrancar el servidor para probar con Postman (laboratorio)
Atajo diario (guarda la contraseña de PostgreSQL y la clave JWT cifradas con DPAPI; ver `../docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`):
```powershell
cd backend
.\scripts\iniciar.cmd dev      # mvn spring-boot:run contra incidesec_dev (no escribir datos de prueba)
.\scripts\iniciar.cmd lab      # laboratorio con perfil test (Postman); -Bootstrap solo si hace falta
```
Método manual (equivalente):
```powershell
cd backend
.\scripts\iniciar-laboratorio.ps1 -Bootstrap     # la primera vez: crea datos ficticios en Incidesec_test
.\scripts\iniciar-laboratorio.ps1                # las siguientes
```

Verificar la configuración de almacenamiento sin arrancar: `.\scripts\iniciar.cmd lab -SoloVerificar`. Validador del almacén privado (22 casos, solo carpetas temporales): `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-almacen.ps1` (desde `backend/`). Ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §2.1.

El script verifica la base por JDBC, ejecuta el bootstrap **una vez** (y lo apaga) y, tras confirmar que IncideSec responde HTTP, deja el servidor en `http://localhost:8080`. Si otro servidor de IncideSec está en ejecución, deténgalo antes de empaquetar: Windows bloquea su JAR. Guía completa paso a paso, datos de ejemplo y evidencias: [`../docs/pruebas/GUIA_POSTMAN_WINDOWS.md`](../docs/pruebas/GUIA_POSTMAN_WINDOWS.md).

## 5.1 JAR ejecutable y arranque verificado (2026-11-09)
- **JAR ordinario**: solo las clases del proyecto. `java -jar` no puede arrancarlo.
- **JAR ejecutable de Spring Boot**: además trae `BOOT-INF/classes/` (clases), `BOOT-INF/lib/` (librerías) y el cargador `JarLauncher`. Su manifiesto declara `Main-Class: org.springframework.boot.loader.launch.JarLauncher` y `Start-Class: com.incidesec.backend.BackendApplication`.
- `mvn package` crea primero el ordinario; `spring-boot:repackage` lo convierte en ejecutable y guarda el original como `backend-0.0.1-SNAPSHOT.jar.original`. Si otro proceso tiene el JAR abierto, Windows impide ese cambio: detenga antes el servidor.
- Comandos (desde `backend/`):
  - `mvn -B -ntp -DskipTests package`: reconstruye el JAR.
  - `.\scripts\iniciar.cmd lab`: valida el JAR, lo reconstruye si hace falta y anuncia el servidor solo tras confirmar HTTP.
  - `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-arranque.ps1`: prueba real en el puerto 18080; código 0 = `ARRANQUE VERIFICADO`.
- Diagnóstico rápido: `no main manifest attribute` = JAR ordinario; `Unable to rename ... jar.original` = JAR bloqueado por otro proceso; `Java termino con codigo N` = revisar los logs en `%TEMP%`. Tabla completa en `../docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §3.14.
- `EmpaquetadoIT` (3 pruebas) comprueba el JAR en `mvn verify -Pintegracion`. Un `BUILD SUCCESS` no prueba que el servidor arranque.

## 6. API
Todas bajo `/api`. Con `Authorization: Bearer <accessToken>` salvo las públicas.

| Método y ruta | Permiso | Qué hace |
|---|---|---|
| `POST /auth/login` | pública | Login por `dominio` **o** `organizacionId` (exactamente uno). Devuelve JWT (o pide MFA) |
| `GET /auth/me` | autenticado | Perfil, roles y permisos |
| `POST /auth/logout` | autenticado | Revoca la sesión |
| `POST /auth/mfa/verificar`, `/auth/mfa/reenviar` | pública, **solo con MFA habilitado** | Segundo factor |
| `GET/POST /admin/usuarios` | `USUARIOS_LEER` / `USUARIOS_CREAR` | Listar / crear usuarios |
| `PATCH /admin/usuarios/{id}/estado` | `USUARIOS_EDITAR` | Activar/desactivar (revoca sesiones) |
| `PUT /admin/usuarios/{id}/roles` | `ROLES_ASIGNAR` | Reemplazar roles del usuario |
| `GET /admin/roles`, `GET /admin/roles/{id}` | `ROLES_LEER` | Roles con sus permisos |
| `POST /admin/roles`, `PUT /admin/roles/{id}`, `PUT /admin/roles/{id}/permisos` | `ROLES_GESTIONAR` | Crear, renombrar, fijar permisos |
| `GET /admin/permisos` | `ROLES_LEER` | Catálogo global (solo lectura) |
| `GET /organizacion/configuracion` | autenticado | Nombre visible, colores, modo, idioma y zona horaria de la organización (valores de plataforma si no hay fila) |
| `PUT /organizacion/configuracion` | `ORGANIZACION_CONFIGURAR` | Sustituye la configuración (colores `#RRGGBB`, modo `CLARO`/`OSCURO`/`SISTEMA`, zona horaria IANA) |
| `GET /organizacion/logo` | autenticado | Bytes del logotipo privado (PNG, JPEG o WebP) con `Content-Type` fijo y CSP sandbox |
| `POST /organizacion/logo` (multipart `archivo`), `DELETE /organizacion/logo` | `ORGANIZACION_CONFIGURAR` | Subir (máx. 512 KB, 2048×2048 px, validación por contenido y saneado de metadatos) o retirar el logotipo. Requiere `INCIDESEC_LOGO_DIR` |
| `GET /admin/auditoria?pagina&tamano&accion&entidad&actorId&entidadId&desde&hasta` | `AUDITORIA_LEER` | Eventos de la propia organización |
| `GET /riesgos/modelo`, `GET /riesgos/matriz` | `RIESGOS_LEER` | Modelo vigente y sus 25 celdas (409 si no hay modelo, es ambiguo o está incompleto) |
| `POST /riesgos/incidentes/{id}/evaluaciones` | `RIESGOS_EVALUAR` | Evaluar un incidente con probabilidad e impacto (1 a 5); el nivel sale de la matriz guardada en BD. Responde 201 |
| `GET /riesgos/incidentes/{id}/evaluacion-vigente`, `GET /riesgos/incidentes/{id}/evaluaciones` | `RIESGOS_LEER` | Evaluación vigente e historial paginado |
| `GET /riesgos/incidentes?nivel=BAJO\|MEDIO\|ALTO\|CRITICO` | `RIESGOS_LEER` **y** `INCIDENTES_LEER` | Incidentes cuya evaluación vigente tiene ese nivel |
| `POST /incidentes/{id}/evidencias` (multipart `archivo`) | `EVIDENCIAS_GESTIONAR` | Registrar una evidencia (201). Validación por contenido, máx. 10 MB; 409 si el incidente está cerrado; 503 sin `INCIDESEC_EVIDENCIAS_DIR` |
| `GET /incidentes/{id}/evidencias`, `GET /incidentes/{id}/evidencias/{eid}` | `EVIDENCIAS_LEER` | Listado (sin paginación) y detalle, sin ruta privada |
| `GET /incidentes/{id}/evidencias/{eid}/archivo` | `EVIDENCIAS_LEER` | Descarga como adjunto `application/octet-stream` con `X-Evidencia-Sha256`; verifica SHA-256 y tamaño; cada descarga queda auditada |
| `PATCH /incidentes/{id}/evidencias/{eid}/estado` | `EVIDENCIAS_GESTIONAR` | Cambiar `VIGENTE`, `RETENIDA` o `ARCHIVADA`; fecha de retención solo con `RETENIDA` y futura |

Los endpoints de incidentes (`/incidentes`, permisos `INCIDENTES_*`) se documentan en `../docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md` §7. Los de evidencias, en `../docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §7. Los permisos `RIESGOS_*` y `EVIDENCIAS_*` solo llegan a la BD con el bootstrap o con el script O02 (no ejecutado).

Errores: JSON `{codigo, mensaje, timestamp, correlacion}`. `401` no autenticado, `403` sin permiso, `404` recurso inexistente **o de otra organización**, `409` conflicto, `429` demasiados intentos (cabecera `Retry-After`).

## 7. Segundo factor por correo (MFA)
**Implementado en código y probado con un repositorio en memoria y un SMTP local; NO validado contra PostgreSQL**: la tabla `desafios_verificacion` existe en `Incidesec_test` desde la migración `sql/V36__autenticacion_politicas_mfa.sql` (aplicada 2026-11-09), pero `JdbcDesafioRepositorio` no es compatible con ella (columna `enviado_at`; `finalidad` obligatoria) y debe corregirse antes de activar el MFA (ver `sql/README.md`; V35 es obsoleta). Mientras tanto está **apagado** (`incidesec.mfa.enabled=false`) y el login funciona sin él.

## 8. Estructura (`src/main/java/com/incidesec/backend/seguridad`)
| Paquete | Responsabilidad |
|---|---|
| `config` | Propiedades, JWT (con rotación), Spring Security, CORS |
| `entidad`, `repositorio` | Entidades JPA y repositorios (sin FK compuestas mapeadas: las impone PostgreSQL) |
| `seguridad` | Convierte el JWT en autenticación **verificando la sesión en BD en cada petición** |
| `servicio` | Login, sesiones, auditoría, usuarios, roles, limitador de intentos, bootstrap |
| `mfa` | Desafíos, envío SMTP, verificación del código |
| `web`, `web/dto` | Controladores REST, DTO y manejo uniforme de errores |

Otros paquetes de `src/main/java/com/incidesec/backend/`: `incidentes` (registro, estados e historial), `riesgos` (RF-07 y RF-08), `organizaciones` (configuración y logotipo privado; `LogoSanitizador`, `LogoValidador`, `LogoAlmacen`, `AlmacenPrivado`) y `evidencias` (`EvidenciaController`, `EvidenciaService`, `EvidenciaValidador`, `EvidenciaAlmacen`; tabla `evidencias`).

## 9. Seguridad: lo esencial
- Contraseñas con BCrypt (coste 12 en producción; el perfil `test` lo baja a 4 y **no arranca** fuera de `Incidesec_test`).
- JWT HS256 firmado por Spring Security; solo se guarda el **hash** del token. Una sesión se revoca al instante (logout, desactivar usuario).
- Sesión: vida absoluta 8 h e **inactividad de 30 min** (ventana deslizante).
- La organización sale siempre de la sesión, nunca del cliente. Un recurso de otra organización responde `404`.
- Política de privilegios: solo un ADMIN asigna ADMIN; nadie concede permisos que no posee; la organización siempre conserva un administrador activo.
- Límite de intentos por IP+organización, cuenta+IP y cuenta global (en memoria: ver limitaciones).
- Auditoría append-only en PostgreSQL (trigger); consulta paginada con permiso propio.

## 10. Estado y limitaciones
Resultados reales y clasificación completa: [`../docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`](../docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md). Limitaciones principales: el limitador de intentos es de una sola instancia; el MFA espera la migración; la colección Postman no se ha ejecutado en Postman y **no contiene todavía la carpeta de evidencias**. Evidencias (2026-11-09): sin procedencia u origen en el esquema, sin cuota ni paginación, archivo completo en memoria (10 MB), sin prueba HTTP real ni en navegador; detalle en `../docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §14. Arranque (2026-11-09): el JAR ejecutable se valida antes de arrancar y `probar-arranque.ps1` verifica el arranque real (ARRANQUE VERIFICADO); el arranque de `dev` no se ha probado (§5.1). Riesgos (RF-07 y RF-08, guía [`../docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`](../docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md)): implementados y probados de forma automatizada; los umbrales del nivel no están aprobados y la carpeta `8d` no se ha ejecutado.
