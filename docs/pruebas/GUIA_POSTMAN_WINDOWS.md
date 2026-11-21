# Guía — Probar el backend de IncideSec con Postman (Windows)

Todo se ejecuta contra **`Incidesec_test`**. Nunca contra `incidesec_dev`: el script lo comprueba y el bootstrap aborta si la base efectiva no es exactamente `Incidesec_test`.

Requisitos: JDK 21, Maven, PostgreSQL con `Incidesec_test` ya creada (47 tablas desde el 2026-11-13: V1 consolidado + V4, V5, V6 y V7 aplicadas; V3 no aplicada; `incidesec_dev` sigue en 34; antes del 2026-11-13 eran 41 tablas), Postman, PowerShell. Directorio de trabajo: `InsideSec\backend`.

**Estado y verificación (2026-11-08).** Esta guía se contrastó con el código y la colección del repositorio, sin ejecutar nada: los endpoints coinciden con `AuthController`/`AdminController`/`MfaController`; el puerto es 8080 (valor por defecto de Spring Boot, `server.port` no se fija; el script usa `-Puerto 8080`); la colección tiene 99 peticiones en 12 carpetas (incluye `8b` y `8c` de incidentes, con la precondición de la sección 4.4, y `8d` de riesgos, con sus precondiciones en la misma sección); el bootstrap lo hace `iniciar-laboratorio.ps1 -Bootstrap`. La colección **sigue sin haberse ejecutado en Postman** (ver `docs/estado/ESTADO_ACTUAL.md` §8): hasta que lo haga y guarde evidencias, su estado es "implementada, no validada". Explicación de cada paso interno: `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md` (secciones H, I y M).

**Inicio rápido (desde 2026-11-08).**
```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
.\scripts\iniciar.cmd lab                # a diario: pide la contraseña de PostgreSQL solo la primera vez (se guarda cifrada)
.\scripts\iniciar.cmd lab -Bootstrap     # solo cuando haga falta (p. ej. para que el ADMIN reciba INCIDENTES_*)
# en Postman: importar colección y entorno (sección 3) y "Run collection" en orden
```
Detalle del arranque, dónde se guardan los secretos y qué hace cada paso: `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`. Las secciones 1 y 2 siguientes describen el método manual anterior, que sigue siendo válido.

**Aviso de sincronización (2026-11-18; liberación directa V9):** la colección tiene **341 peticiones en 31 carpetas** (recuento con `node` y `JSON.parse`, recorriendo `item` de forma recursiva; la carpeta `8s` tiene 22). Las cifras de los avisos siguientes son HISTÓRICAS. Quien tenga importada una versión anterior debe **reimportarla** (Import → reemplazar): Postman no la sincroniza sola. **NO EJECUTADA** con Postman ni con Newman. El JSON se editó a mano sin reserializar; su validez se comprobó con `JSON.parse` el 2026-11-18.

**Aviso de sincronización (2026-11-14; Nexo y notificaciones):** la colección tiene **310 peticiones en 29 carpetas** (HEAD: 299 en 28). Recuento con `node` y `JSON.parse`, recorriendo `item` recursivamente: 310 hojas, todas con `request`. Un recuento de texto del marcador `"request": {` da menos porque omite las peticiones en formato compacto; no es válido. Cambios: carpeta `8q. Notificaciones internas` (9 peticiones) y 2 peticiones nuevas en `8l` (chat con `pagina.filtros` y ubicación respondida por el servidor); variable `notificacionId`. **NO EJECUTADA** con Postman ni Newman. Una colección importada antes no contiene estas peticiones: reimpórtela.

**HITO D (2026-11-10): la colección tiene 242 peticiones** (recuento por búsqueda de `"request":`; `JSON.parse` POR VERIFICAR). Reemplazar la versión importada antes. Nueva carpeta `8j` (credenciales de colector e ingesta, §4.14) y carpeta `Agentes Wazuh` reescrita para V5 aplicada (§4.12). **Ninguna carpeta ejecutada.** Precondiciones: V4 y V5 ya están aplicadas en `Incidesec_test`; los permisos `FUENTES_*`, `SENALES_*` y `AGENTES_*` a los ADMIN de laboratorio dependen de `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` (**no ejecutado**).

**Cambios de la colección y ejecución con Newman (Hito P, 2026-11-11).** La colección sigue con **256 peticiones** y sin endpoints nuevos. Cambios: `disableCookies` a nivel de colección (true; la carpeta de cookie lo desactiva); los 4 logins negativos de `1. Autenticacion` llevan la cabecera `X-Incidesec-Token-Mode: body` (sin ella el login exige `Origin` y responde 403 `ORIGEN_NO_PERMITIDO`); `Perfil (me)` usa `pm.variables` y comprueba claves exactas. **Newman 6.2.3 se ejecutó solo en subconjunto** (carpetas 1, 4, 5, 6, 8b, 8c, Evidencias y 9): primera corrida 61 peticiones y 96 aserciones con 20 fallidas (análisis en `docs/pruebas/2026-11-11/INFORME_HITO_P_STAGING_E2E.md` §2); tras corregir las carpetas 1 y 9, **17/17** aserciones. Carpetas 2, 3, 7, MFA, riesgos, integraciones e IA **no** se ejecutaron con Newman. El comando de Newman no consta en el repositorio (POR VERIFICAR). **Una colección importada antes de este hito debe reimportarse (reemplazar la anterior); Postman no se sincroniza solo.**

**Importante: Postman no se sincroniza solo.** Una colección importada antes conserva su versión antigua. La versión actual (117 peticiones, con las carpetas `8d` de riesgos, `Organizacion` y `Evidencias`, estas dos añadidas el 2026-11-09) hay que reimportarla; la colección no se sincroniza sola. Una colección importada antes del 2026-11-09 no contiene las peticiones de organización. Tras cada cambio en `backend/postman/`, vuelva a importar `IncideSec.postman_collection.json` (Import → reemplazar) y el entorno si cambió.

## 1. Variables de entorno (en la misma ventana de PowerShell que arrancará el servidor)

| Variable | Valor | Obligatoria |
|---|---|---|
| `INCIDESEC_TEST_DB_URL` | `jdbc:postgresql://localhost:5432/Incidesec_test` (respete mayúsculas) | sí |
| `INCIDESEC_TEST_DB_USER` | su usuario de PostgreSQL | sí |
| `INCIDESEC_TEST_DB_PASSWORD` | su contraseña de PostgreSQL | sí |
| `INCIDESEC_JWT_SECRET` | **Retirada** (2026-11-09): ya no se usa ni se genera. La sesión es opaca en cookie o en el modo de laboratorio | no |
| `INCIDESEC_MFA_TOTP_KEY` | Solo si se prueba TOTP (Base64 de 32 bytes). Solo en la sesión; nunca en archivos | no (solo para la prueba de §4.8) |
| `LAB_ADMIN_A_PASSWORD`, `LAB_ADMIN_B_PASSWORD`, `LAB_SINPERMISOS_PASSWORD` | contraseñas de laboratorio ≥ 12 caracteres (si no existen, el script las pide de forma oculta) | solo con `-Bootstrap` |

```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"

$env:INCIDESEC_TEST_DB_URL  = "jdbc:postgresql://localhost:5432/Incidesec_test"
$env:INCIDESEC_TEST_DB_USER = "<su usuario>"
$p = Read-Host "Password de PostgreSQL" -AsSecureString          # no se muestra
$env:INCIDESEC_TEST_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($p))

# (Ya no hay clave JWT. Para TOTP: INCIDESEC_MFA_TOTP_KEY, solo en esta sesión)
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
$env:INCIDESEC_MFA_TOTP_KEY = [Convert]::ToBase64String($b)
```

No escriba contraseñas en archivos ni en capturas. No defina `INCIDESEC_DB_*` (la base de desarrollo) en esta ventana.

## 2. Arranque con el script (recomendado)

Primera vez (crea datos ficticios en `Incidesec_test`: 2 organizaciones, 2 administradores y 1 usuario sin permisos):

```powershell
.\scripts\iniciar-laboratorio.ps1 -Bootstrap
```

Siguientes veces (sin tocar datos):

```powershell
.\scripts\iniciar-laboratorio.ps1
```

El script, en orden: (1) comprueba variables y que la URL sea `…/Incidesec_test`; (2) genera la clave JWT si falta; (3) **verifica por JDBC de solo lectura que `current_database()` sea `Incidesec_test`** y muestra 34 tablas / 394 columnas / 80 FK; (4) valida que el jar sea ejecutable de Spring Boot y lo reconstruye si falta, es ordinario u obsoleto (`-Reconstruir` fuerza; `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §3.14); (5) con `-Bootstrap`, arranca **una vez** con el bootstrap encendido, lo ejecuta y apaga ese arranque; (6) arranca Spring Boot con `INCIDESEC_BOOTSTRAP_ENABLED=false` y deja el servidor en primer plano. Detener: `Ctrl+C`. Opciones: `-Puerto 8080`, `-DominioA lab-brian-a.example`, `-DominioB lab-brian-b.example` (valores por defecto actuales del lanzador; ver la nota de dominios de §3).

Al terminar imprime los valores no sensibles que va a necesitar en Postman (dominios y correos). Las contraseñas son las que usted escribió.

### Equivalente manual (si prefiere no usar el script)

```powershell
# a) Compilar
mvn -B -ntp -DskipTests package

# b) Verificar la base efectiva (solo lectura; aborta con código 3 si no es Incidesec_test)
$pg = (Get-ChildItem "$env:USERPROFILE\.m2\repository\org\postgresql\postgresql" -Recurse -Filter "postgresql-*.jar" | Sort-Object FullName | Select-Object -Last 1).FullName
java -cp $pg tools\VerificarEsquema.java test | Select-Object -First 6

# c) Bootstrap UNA vez (apagado por defecto); solo se ejecuta si current_database() = Incidesec_test
$env:INCIDESEC_BOOTSTRAP_ENABLED = "true"
$env:INCIDESEC_BOOTSTRAP_ORG_DOMINIO = "lab-a.example"
$env:INCIDESEC_BOOTSTRAP_ORG_NOMBRE = "Laboratorio A"
$env:INCIDESEC_BOOTSTRAP_ADMIN_CORREO = "admin@lab-a.example"
$env:INCIDESEC_BOOTSTRAP_ADMIN_PASSWORD = "<contraseña ≥ 12>"
java -jar target\backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=test --server.port=8080
#   espere "Bootstrap completado" y detenga con Ctrl+C. Repita c) con lab-b.example para la organización B.

# d) APAGAR el bootstrap y borrar sus variables
$env:INCIDESEC_BOOTSTRAP_ENABLED = "false"
"ORG_DOMINIO","ORG_NOMBRE","ADMIN_CORREO","ADMIN_PASSWORD" | ForEach-Object { Remove-Item "Env:INCIDESEC_BOOTSTRAP_$_" -ErrorAction SilentlyContinue }

# e) Arranque normal
java -jar target\backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=test --server.port=8080
#   alternativa: mvn spring-boot:run "-Dspring-boot.run.profiles=test"
```

Con el equivalente manual debe crear usted el usuario sin permisos (paso 4.3).

Nota: el perfil `test` solo selecciona las variables `INCIDESEC_TEST_DB_*` y usa BCrypt barato (fuerza 4) y 1000 intentos por IP. Es válido para laboratorio, **no para producción**.

## 3. Importar en Postman

1. *Import* → `backend\postman\IncideSec.postman_collection.json` y `IncideSec_local.postman_environment.json`. Si ya tenía una versión de la colección, reemplácela (§4.23).
2. Seleccione el entorno **IncideSec local** (arriba a la derecha) y complete:

| Variable | Valor de ejemplo (no sensible) |
|---|---|
| `baseUrl` | `http://localhost:8080` |
| `dominio` | `lab-a.example` |
| `correo` | `admin@lab-a.example` |
| `password` | *(la de LAB_ADMIN_A_PASSWORD)* |
| `dominioB` | `lab-b.example` |
| `correoB` | `admin@lab-b.example` |
| `passwordB` | *(la de LAB_ADMIN_B_PASSWORD)* |
| `correoSinPermisos` | `sinpermisos@lab-a.example` |
| `passwordSinPermisos` | *(la de LAB_SINPERMISOS_PASSWORD)* |
| `mfaHabilitado` | `false` (déjelo así: el MFA no está operativo. `JdbcDesafioRepositorio` ya es compatible con V36 (2026-11-09); el MFA sigue apagado en la configuración versionada (`totp-disponible=false`, `correo-disponible=false`); ver `ESTADO_ACTUAL.md` §7) |

Las variables `password*` están marcadas como *secret*. No exporte el entorno con valores.

> **Nota de dominios de laboratorio (2026-11-08, POR VERIFICAR):** los valores `lab-a.example` y `lab-b.example` de esta guía son los que usan por defecto `iniciar-laboratorio.ps1` y el bootstrap. El usuario indicó que su laboratorio usa `lab-brian-a.example` y `lab-brian-b.example`. Si es así, sustituya `dominio`, `correo`, `dominioB` y `correoB` por esos dominios. Los valores de esta guía no se han cambiado. **El procedimiento de permisos `RIESGOS_*` para esas organizaciones reales no se ha ejecutado.** No escriba contraseñas en esta guía.

**Variables de colección (se rellenan solas, no las escriba):** `accessToken`, `accessTokenB`, `accessTokenSinPermisos`, `accessTokenNuevo` (tokens que devuelve cada login), `miUsuarioId`, `usuarioIdB`, `usuarioNuevoId`, `usuarioNuevoCorreo`, `usuarioNuevoPassword` (generada con un GUID), `rolPostmanId`, `rolPostmanCodigo`, `rolAdminId`, `correoBloqueo`, `correoBVisto`, `incidenteId`, `incidenteCodigo` (estas dos las fija la carpeta 8b al crear un incidente). La colección usa autenticación *Bearer* a nivel de colección con `{{accessToken}}`; las carpetas 5, 6 y 3 cambian al token que corresponda en cada petición. Por eso hay que ejecutar **en orden** y no una carpeta suelta sin haber hecho antes el login de la carpeta 1.

**Carpetas `postman/` y `.postman/` en la raíz del repositorio**: las crea la aplicación Postman (workspace y *globals* vacíos). No contienen la colección de IncideSec ni deben usarse para guardar contraseñas.

## 4. Qué probar y qué debe responder

Ejecute la colección en orden (*Run collection*) o petición por petición.

La colección tiene **166 peticiones en 18 carpetas** (2026-11-09; incluye `Evidencias` §4.6, `8e` §4.7, `8f` y `8g` §4.8 y «Sesión por cookie» §4.9), todas con `pm.test` (las carpetas 1 a 9 son las de seguridad, con 54 peticiones; `8b` y `8c` son de incidentes, con 27; `8d` es de riesgos, con 18; `Organizacion` es de configuración y logotipo, con 11, ver §4.5). El recuento de 110 es el de las peticiones añadidas al JSON; la validación del JSON **POR VERIFICAR** con `JSON.parse` antes de importar:

| Carpeta | Qué comprueba | Esperado |
|---|---|---|
| 1. Autenticación | login por dominio, errores indistinguibles, 400 por identificador de organización, perfil, sin token / token falso | 200; 401 `CREDENCIALES_INVALIDAS`; 400; 401 `NO_AUTENTICADO` |
| 2. Roles y permisos | catálogo (solo lectura), crear/duplicado/reservado ADMIN/permiso inexistente, consultar, renombrar, fijar permisos, ADMIN inmutable | 200/201; 405; 409; 404 |
| 3. Usuarios y sesiones | listar, crear (clave débil 400, duplicado 409), asignar rol, **login del nuevo, desactivarlo y comprobar que su token muere (401)**, reactivar, autodesactivación, último admin | 200/201; 401 tras desactivar; 409 `ULTIMO_ADMIN` |
| 4. Auditoría | consulta paginada, filtro por acción, tamaño excesivo, filtro con inyección | 200; 400 `FILTRO_INVALIDO` |
| 5. Aislamiento | A no ve usuarios ni eventos de B; A (y B) no modifican ni leen recursos ajenos | 200 sin datos ajenos; **404** |
| 6. Permisos por recurso | usuario sin permisos: usuarios, crear rol, auditoría | 403 `ACCESO_DENEGADO` |
| 7. Fuerza bruta | sexto intento fallido | 429 + `Retry-After` |
| 8. Segundo factor (OBSOLETA) | Sustituida por `8f` (§4.8); se conserva con `mfaHabilitado`. No usarla como referencia | 401 `MFA_INVALIDO` / 400 |
| 9. Logout | logout y reuso del token | 204; luego 401 |
| 8b. Incidentes - flujo principal (17) | alta, listados, detalle, edición, cambios de estado válidos e inválidos, responsable, acciones, tipo reservado, cierre con y sin motivo, edición de cerrado | 201/200; 400 `VALIDACION_FALLIDA`, `FILTRO_INVALIDO`, `ESTADO_INVALIDO`, `SOLICITUD_INVALIDA`, `TIPO_RESERVADO`; 409 `TRANSICION_INVALIDA`, `INCIDENTE_CERRADO` |
| 8c. Incidentes - permisos y aislamiento (10) | 403 sin permiso; organización B no ve ni modifica incidentes de A | 403 `ACCESO_DENEGADO`; 200 sin datos ajenos; **404** `NO_ENCONTRADO` |
| 8d. Riesgos - evaluacion y matriz 5x5 (18) | modelo y matriz, evaluar, vigente, reevaluar, historial, incidentes por nivel; negativos de validación (incluye decimal `2.5` en `probabilidad`); 403 sin permiso; 401 sin token; 404 entre organizaciones | 200/201; 400 `VALIDACION_FALLIDA`, `FILTRO_INVALIDO`; 401; 403 `ACCESO_DENEGADO`; **404** `NO_ENCONTRADO` / `NO_EVALUADO`; 409 `MODELO_NO_CONFIGURADO` si falta modelo |

Orden: la carpeta `8b` debe ir después de la `8` y antes de la `9`, que cierra la sesión.

### 4.4 Incidentes (carpetas 8b y 8c)

**Precondición bloqueante.** Los administradores creados antes de este módulo no tienen los permisos `INCIDENTES_*`. Hasta repetir el bootstrap idempotente, la mayoría de peticiones de `8b` darán **403** y las de `8c` que esperan 404 también darán 403. Repetir el bootstrap requiere autorización explícita del responsable del laboratorio:

```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
# variables de la sección 1 definidas en esta ventana
.\scripts\iniciar-laboratorio.ps1 -Bootstrap
```

El script repite el bootstrap para las organizaciones A y B: añade los permisos nuevos al rol ADMIN existente y no duplica organizaciones ni administradores. Después, `.\scripts\iniciar-laboratorio.ps1` para arrancar.

**Flujo de la carpeta 8b (ejemplo).** Cada paso usa el token del administrador A (`{{accessToken}}`):

| Paso | Petición | Cuerpo (JSON) | Esperado |
|---|---|---|---|
| 1 | `POST {{baseUrl}}/api/incidentes` | `{"titulo":"Phishing a contabilidad","descripcion":"Correo que suplanta al banco."}` | 201; código `INC-` correlativo; estado `NUEVO`; guarda `incidenteId` |
| 2 | `PATCH {{baseUrl}}/api/incidentes/{{incidenteId}}/estado` | `{"estado":"CERRADO","detalle":"..."}` desde `NUEVO` | 409 `TRANSICION_INVALIDA` (NUEVO no pasa a CERRADO) |
| 3 | `PATCH .../{{incidenteId}}/estado` | `{"estado":"EN_REVISION","detalle":"Triage inicial"}` | 200 |
| 4 | `POST .../{{incidenteId}}/acciones` | `{"tipo":"CAMBIO_ESTADO","detalle":"falsificado"}` | 400 `TIPO_RESERVADO` |
| 5 | `PATCH .../{{incidenteId}}/estado` | `{"estado":"EN_TRATAMIENTO","detalle":"Plan de respuesta iniciado"}` | 200 |
| 6 | `PATCH .../{{incidenteId}}/estado` | `{"estado":"CERRADO"}` sin motivo | 400 `SOLICITUD_INVALIDA` |
| 7 | `PATCH .../{{incidenteId}}/estado` | `{"estado":"CERRADO","detalle":"Credenciales restablecidas, sin impacto."}` | 200; `cerrado_at` con valor |
| 8 | `PATCH .../{{incidenteId}}` | `{"titulo":"no deberia"}` | 409 `INCIDENTE_CERRADO` |
| 9 | `GET .../{{incidenteId}}/acciones?pagina=0&tamano=50` | — | 200; historial con `CREACION`, `CAMBIO_ESTADO`, etc. |

La carpeta 8b completa tiene 17 peticiones (incluye asignación de responsable y registro de acciones); esta tabla resume el recorrido. Transiciones válidas: `NUEVO → EN_REVISION | FALSO_POSITIVO`; `EN_REVISION → EN_TRATAMIENTO | FALSO_POSITIVO`; `EN_TRATAMIENTO → CERRADO | EN_REVISION`; `CERRADO` y `FALSO_POSITIVO` solo `→ EN_REVISION`.

**Carpeta 8d (riesgos).** Precondiciones: (1) bootstrap con `RIESGOS_LEER` y `RIESGOS_EVALUAR` asignados al ADMIN de la organización A (autorización pendiente); (2) un modelo vigente de 25 celdas cargado en la organización A por SQL aprobado (**pendiente**: sin él, las peticiones de modelo, matriz y evaluación dan 409 `MODELO_NO_CONFIGURADO`); (3) ejecutar `8b` antes para fijar `{{incidenteId}}`. Recorrido: consultar modelo y matriz → evaluar (P=4, I=4) → evaluación vigente → reevaluar (P=2, I=2) → historial → incidentes por nivel (`?nivel=BAJO`) → negativos (nivel `EXTREMO`, P=6, I=0, decimal `2.5`, justificación vacía; todos 400) → 403 sin permiso → 401 sin token → 404 con `{{accessTokenB}}` sobre un incidente de A. Las peticiones de 403 usan `{{accessTokenSinPermisos}}` (verificar en la colección cada petición).

**Recorrido manual de riesgos (no ejecutado en Postman todavía).** Login con el admin A → `8b` paso 1 (crea un incidente y fija `incidenteId`) → `8d` (evaluar, vigente, reevaluar, historial, incidentes por nivel) → `9` (logout). Antes, compruebe `GET {{baseUrl}}/api/riesgos/modelo`: 200 indica modelo vigente; 409 `MODELO_NO_CONFIGURADO` indica que falta el modelo (la carga por SQL aprobado no se ha hecho); 403 indica que falta el bootstrap de `RIESGOS_*`.

**Carpeta 8c.** Usa tres tokens: `{{accessTokenSinPermisos}}` (403), `{{accessTokenB}}` (organización B: listado sin datos de A y 404 en consulta, edición, estado, responsable y acciones) y `{{accessToken}}` con un GUID inexistente (404).

Recorrido mínimo a mano (login → perfil → permisos → logout), sin correr toda la colección:

| Paso | Petición | Esperado |
|---|---|---|
| 1 | `POST {{baseUrl}}/api/auth/login` con dominio, correo y clave del admin A, y cabecera `X-Incidesec-Token-Mode: body` (modo laboratorio) | 200, `accessToken`, `tokenType: Bearer`, `expiresIn: 28800`; sin la cabecera no hay `accessToken` (la sesión viaja en cookie HttpOnly) |
| 2 | `GET {{baseUrl}}/api/auth/me` con `Authorization: Bearer <token>` | 200, roles `ADMIN`, 7 permisos antes del re-bootstrap, 13 tras el bootstrap con incidentes o 15 tras el bootstrap con incidentes y riesgos (cifras de hitos anteriores); el catálogo actual tiene 22 permisos (los 18 de D75 más `SEGURIDAD_*` y `FUENTES_*`), así que un ADMIN recién creado por el bootstrap actual debería tener 22 (POR VERIFICAR con una ejecución), sin hash ni token |
| 3 | `GET {{baseUrl}}/api/admin/usuarios` con el token del admin | 200 |
| 4 | El mismo `GET` con el token del usuario sin permisos | 403 `ACCESO_DENEGADO` |
| 5 | `POST {{baseUrl}}/api/auth/logout` | 204 |
| 6 | `GET {{baseUrl}}/api/auth/me` con el mismo token | 401 `NO_AUTENTICADO` |

Pruebas manuales adicionales de la política de privilegios (cree antes un usuario "gestor" con un rol que tenga `ROLES_ASIGNAR`, `USUARIOS_LEER`, `USUARIOS_EDITAR`, pero que no sea ADMIN):

- Gestor → `PUT /api/admin/usuarios/{suId}/roles` con el rol ADMIN → **403 `ELEVACION_NO_PERMITIDA`**.
- Gestor → `PATCH /api/admin/usuarios/{idAdmin}/estado` `{"activo":false}` → **403**.
- Admin único → `PUT /api/admin/usuarios/{suId}/roles` con `{"rolIds":[]}` → **409 `ULTIMO_ADMIN`**.

### 4.3 Usuario sin permisos (solo si no usó el script)
Con el token del admin A: `POST /api/admin/usuarios` con
```json
{ "correo": "sinpermisos@lab-a.example", "nombre": "Sin permisos", "password": "<≥12 caracteres>", "rolIds": [] }
```

### Datos de ejemplo para peticiones sueltas
```json
POST /api/auth/login        { "dominio": "lab-a.example", "correo": "admin@lab-a.example", "password": "<su clave>" }
POST /api/admin/usuarios    { "correo": "ana.perez@lab-a.example", "nombre": "Ana Pérez", "password": "<≥12 caracteres>", "rolIds": [] }
PUT  /api/admin/usuarios/{id}/roles   { "rolIds": ["<uuid de un rol de GET /api/admin/roles>"] }
PATCH /api/admin/usuarios/{id}/estado { "activo": false }
```
Cabecera de las peticiones autenticadas: `Authorization: Bearer {{accessToken}}`.

### 4.5 Organización (carpeta `Organizacion`, 11 peticiones)

Se ejecuta después de `1.` (usa `{{accessToken}}`, y `{{accessTokenSinPermisos}}` para los 403) y antes de `9.` (logout).

**Precondiciones:**
- El servidor arranca con `INCIDESEC_LOGO_DIR` definido (ruta absoluta fuera del repositorio). Sin ella, la subida responde 503.
- El ADMIN del token tiene `ORGANIZACION_CONFIGURAR`. Los ADMIN de organizaciones existentes no lo tienen hasta ejecutar el SQL O01 aprobado (`backend/sql/organizacion/`) o un bootstrap autorizado.
- Las peticiones 6 y 7 son de tipo `form-data` con la parte `archivo` de tipo *File*: hay que **adjuntar un PNG pequeño** (la colección no incluye archivos).

| Petición | Resultado esperado |
|---|---|
| Obtener configuración (`{{accessToken}}`) | 200; sin `organizacionId` ni ruta privada |
| Configuración sin token | 401 |
| Actualizar configuración (`#1769E0`) | 200 y `colorPrimario` = `#1769E0` |
| Actualizar con color no válido (`rojo`) | 400 |
| Actualizar sin permiso (`{{accessTokenSinPermisos}}`) | 403 |
| Subir logotipo sin permiso (con archivo) | 403 |
| Subir logotipo PNG | 200 y `tieneLogo` = true |
| Leer logotipo | 200 y `Content-Type` de imagen permitido |
| Logotipo sin token | 401 |
| Retirar logotipo | 200 y `tieneLogo` = false |
| Leer logotipo tras retirarlo | 404 |

Estado: **no ejecutada** (2026-11-09). Registro de resultados en §5.1.

### 4.6 Evidencias de incidentes (carpeta `Evidencias` incluida; no ejecutada en Postman)

La colección del repositorio (166 peticiones desde el 2026-11-09) incluye la carpeta `Evidencias` (antes de `9. Logout`) con estas peticiones, más dos negativas (403 sin permiso y 404 entre organizaciones), todas con `{{baseUrl}}` y `{{accessToken}}` (ADMIN con `EVIDENCIAS_GESTIONAR` y `EVIDENCIAS_LEER`):

| # | Petición (prevista) | Resultado esperado |
|---|---|---|
| 1 | `POST /api/incidentes/{{incidenteId}}/evidencias` con `form-data`, parte `archivo` de tipo *File* (adjuntar un PDF, PNG, TXT o similar pequeño; sin ruta local fija en la colección) | 201 |
| 2 | `GET /api/incidentes/{{incidenteId}}/evidencias` | 200 (lista) |
| 3 | `GET /api/incidentes/{{incidenteId}}/evidencias/{{evidenciaId}}` | 200 |
| 4 | `GET /api/incidentes/{{incidenteId}}/evidencias/{{evidenciaId}}/archivo` | 200; cabecera `X-Evidencia-Sha256` |
| 5 | `PATCH /api/incidentes/{{incidenteId}}/evidencias/{{evidenciaId}}/estado` con `{"estado":"RETENIDA","retencionHasta":"<fecha futura ISO-8601>"}` | 200 |

**Precondiciones:** servidor con `INCIDESEC_EVIDENCIAS_DIR` definido (ruta absoluta fuera del repositorio); el ADMIN con `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR` (script O02 aprobado y ejecutado, o bootstrap autorizado); un incidente **no cerrado** (`{{incidenteId}}`, fijada en `8b`). `{{evidenciaId}}` sería una variable nueva que la petición 1 debe fijar; hoy no existe en el entorno.

**Casos negativos previstos (no están en la colección):** 409 `INCIDENTE_CERRADO` al subir a un incidente cerrado; 415 `TIPO_NO_PERMITIDO`; 413 `ARCHIVO_DEMASIADO_GRANDE`; 404 entre organizaciones; 503 `ALMACENAMIENTO_NO_CONFIGURADO` sin directorio.

**Estado:** **no ejecutada**. Pendiente: añadir la carpeta, validar el JSON, reimportar la colección completa (Postman no se sincroniza solo) y registrar el resultado en §5.1. Detalle del módulo: `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §12.

### 4.7 Política de autenticación y cambio de contraseña (carpeta `8e`, 24 peticiones; no ejecutada)

Carpeta añadida el 2026-11-09 (Hito A) y ampliada en el bloque MFA: longitud mínima **15** en los cuerpos y cuatro peticiones de rotación (400 `ROTACION_FUERA_DE_LIMITES` con 3 días; 409 `CONFIRMACION_REQUERIDA` con 7 días sin confirmación; 200 con `confirmarRotacionCorta=true`; restauración sin rotación). La rotación de 7 días deja la política activa hasta la restauración. Total de la colección: **166 peticiones en 18 carpetas**. Una colección importada antes **no contiene `8e`, `Organizacion`, `8f`, `8g` ni «Sesión por cookie»**: reimpórtela, reemplazando la anterior (Postman no se sincroniza solo).

**Variables** (colección; todas vacías; no escriba contraseñas en el repositorio ni en el entorno exportado):

| Variable | Qué debe contener | Quién la rellena |
|---|---|---|
| `passwordActual` | Contraseña actual del ADMIN (la misma que `password`) | Usted, a mano |
| `passwordNueva` | Nueva contraseña, de 12 o más caracteres, que cumpla la política | Usted, a mano |
| `accessTokenNuevoAnterior` | Token vigente del usuario de prueba capturado **antes** del cambio | **Manual.** Ningún script lo rellena. Sin valor, la petición «Sesion anterior revocada (401)» da 401 aunque la revocación no funcione: no prueba nada |

La contraseña del usuario de prueba no se escribe a mano: la carpeta `2` la genera en `usuarioNuevoPassword`, y `8e` la usa. Desde M8 (2026-11-09), el usuario que crea `POST /api/admin/usuarios` debe cambiar su contraseña en el primer acceso: con su token solo responden `/api/auth/me`, `/api/auth/password`, `/api/auth/logout` y la inscripción de MFA; el resto responde 403. Una colección importada antes no tiene esta nota: reimportar. No ejecutado (F5 de `PLAN_TRABAJO_PENDIENTE.md`).

`accessTokenNuevo` (usuario de prueba, carpeta `2`, script de «Login del usuario nuevo») debe ser un token vigente de ese usuario. La carpeta `2` desactiva y reactiva ese usuario; si la desactivación revoca sus sesiones, hace falta un nuevo login antes de `8e`. Esto se verifica **en una ejecución** (POR VERIFICAR).

**Precondiciones**
- El ADMIN tiene `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR`. Hoy no los tiene: el SQL `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` está **propuesto y no ejecutado**. Sin él, `GET /api/seguridad/politica` responde 403 y casi toda la carpeta falla.
- Servidor `lab` en marcha (perfil test; modo Bearer de laboratorio) (`.\scripts\iniciar.cmd lab`, sin `-Bootstrap`).
- Orden: después de `2.` (usuario de prueba) y antes de `9. Logout`.

| Grupo | Peticiones | Resultado esperado |
|---|---|---|
| Política (`GET`/`PUT /api/seguridad/politica`) | 13: consulta 200; sin token 401; sin `SEGURIDAD_LEER` 403; actualización con valores por defecto 200; sin `SEGURIDAD_CONFIGURAR` 403; sin token 401; contraseña actual incorrecta 403 `REAUTENTICACION_REQUERIDA`; sin contraseña actual 400; longitud 8 con 400; unidad `SEMANAS` 400; historial 11 con 400; MFA obligatorio sin método 409/400; otra organización solo ve la suya 200 | Según la lista |
| Cambio de contraseña (`POST /api/auth/password`) | 7: sin token 401; contraseña actual incorrecta 400 `PASSWORD_ACTUAL_INCORRECTA`; nueva débil 400 `PASSWORD_DEBIL`; cambio correcto 204; sesión actual válida 200 con `cambioPasswordRequerido=false`; sesión anterior 401; reutilizar la vigente 409 `PASSWORD_REUTILIZADA` | Según la lista |

**Observaciones de la colección (2026-11-09; lectura estática, no ejecutada):**
- `accessTokenNuevoAnterior` es manual: si no se rellena, la petición del 401 de sesión anterior pasa sin comprobar la revocación (ver arriba).
- La petición «Reutilizar la contraseña vigente» usa `passwordNueva` como contraseña actual; solo es coherente si el cambio anterior (204) se ejecutó.
- Pendiente: verificar por ejecución toda la carpeta `8e` (orden, tokens y resultados esperados).

**Estado:** **no ejecutada** (2026-11-09). Antes de ejecutarla hay que corregir las variables y decidir el orden. Registro de resultados en §5.1.

### 4.8 MFA y recuperación (carpeta `8f`, 12 peticiones) y exigir cambio o restablecer MFA (carpeta `8g`, 9 peticiones); no ejecutadas

- **Precondiciones:** servidor `lab`; ADMIN con `SEGURIDAD_LEER`, `SEGURIDAD_CONFIGURAR` y `USUARIOS_EDITAR` (O03 y bootstrap); `passwordActual` = contraseña del ADMIN (a mano); `usuarioNuevoId` de la carpeta `2`; `usuarioAdminId` = **otro administrador de la misma organización** (a mano; sin él, el 403 `ELEVACION_NO_PERMITIDA` no se puede ejecutar).
- **Por defecto** (configuración versionada: `totp-disponible=false`): la inscripción responde 409 `MFA_NO_DISPONIBLE` y los 200 de `8f` se omiten (`pm.test.skip`).
- **Para probar los 200:** poner `totpDisponible=true` en la colección solo en esa ejecución y definir `INCIDESEC_MFA_SECRET` e `INCIDESEC_MFA_TOTP_KEY` en la sesión. **No activar `mfaObligatorio`.** Al terminar, volver a `totpDisponible` vacío y revocar el factor de prueba (último paso de `8f`).
- **Códigos (a mano):**
  - `codigoTotp`: un código vigente de la app del probador, **distinto** en cada petición que lo pide (ventana de 30 s; un código ya usado se rechaza).
  - `codigoRecuperacion`: uno de los 10 códigos que muestra la confirmación o la regeneración; se consume al usarse.
  - `factorId` y `desafioId`: los rellenan los scripts de «Inscribir TOTP» y «Login con segundo factor, paso 1».
  - La colección no guarda secretos ni códigos.
- **Orden de `8f`:** consultar; inscribir; confirmar (200, 10 códigos que no se guardan); regenerar (200); regenerar con contraseña incorrecta (403 `REAUTENTICACION_REQUERIDA`); login paso 1; verificar con TOTP (200); login paso 1 de nuevo; verificar con recuperación (200); verificar con código `000000` (401 `MFA_INVALIDO`); inscribir sin método disponible (409 `MFA_NO_DISPONIBLE`); revocar (204).
- **`8g`:** exigir cambio y restablecer MFA sobre `usuarioNuevoId` (204; revoca sus sesiones, así que su siguiente petición da 401); sin permisos con `accessTokenSinPermisos` (403); a un administrador con `usuarioAdminId` (403 `ELEVACION_NO_PERMITIDA`); a la propia cuenta (409 `AUTO_OPERACION`); a otra organización con `usuarioIdB` (404); con contraseña incorrecta (403 `REAUTENTICACION_REQUERIDA`).
- Los valores de `codigoTotp`, `codigoRecuperacion` y `passwordActual` son sensibles: no exporte el entorno con valores.
- **Prueba manual en el navegador (inscripción, login con código, recuperación, cookies y aislamiento):** `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md`. Esta carpeta no la sustituye. Para los 200 de `8f` basta con `iniciar.cmd lab`, que habilita TOTP por defecto desde el 2026-11-12, y con que la política de la organización permita TOTP (ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §2.3).

### 4.9 Sesión por cookie (carpeta «Sesión por cookie», 4 peticiones; informativa)

- El navegador usa la cookie HttpOnly `__Host-incidesec_sid` (en modo local, `incidesec_sid`) y la cabecera `X-XSRF-TOKEN`. Postman no es el cliente de referencia de esta parte.
- **Login sin cabecera de modo:** 200 y **sin** `accessToken`; debe llegar `Set-Cookie` (comprobación en la prueba, POR VERIFICAR en Postman). Requiere `Origin: http://localhost:5173`: sin Origin permitido responde 403 `ORIGEN_NO_PERMITIDO`.
- **Perfil con la cookie sin `Authorization`:** Postman puede no reenviar una cookie `Secure` sobre HTTP local (POR VERIFICAR). La prueba acepta 200 o 401 y lo deja registrado.
- **Logout** con `X-XSRF-TOKEN` (204) y **perfil posterior** (401).
- El valor de `xsrfToken` queda en una variable de colección: es sensible y no debe exportarse.

### 4.10 Fuentes de integración (carpeta `8h. Integraciones - fuentes`, 17 peticiones; C1; no ejecutada)

- **Precondición:** el ADMIN necesita `FUENTES_LEER` y `FUENTES_GESTIONAR`. Los ADMIN ya creados no los tienen hasta el bootstrap autorizado (`iniciar-laboratorio.ps1 -Bootstrap`) o un SQL aprobado. Sin ello, las peticiones dan 403. Además se usan `accessTokenB` (carpeta 5) y `accessTokenSinPermisos` (carpeta 6).
- **Orden:** la carpeta va antes de `9. Logout`. Crea la fuente WAZUH (guarda `fuenteId`, `fuenteClave`), la fuente CORREO, la fuente incompleta (`fuenteIncompletaId`), y después activa, modifica y desactiva.
- **Esperado:** alta inactiva sin el valor del secreto (201); CORREO con PULL (400 `FUENTE_INVALIDA`); clave de configuración con apariencia de secreto (400); sin token (401); sin `FUENTES_GESTIONAR` (403); listado y filtros (200); otra organización (404); clave duplicada (409 `FUENTE_DUPLICADA`); activar una fuente incompleta (409 `FUENTE_INCOMPLETA` con `motivos`); activar la completa (200); modificar una activa (409 `FUENTE_ACTIVA`); desactivar (200).
- **Datos:** la API no tiene `DELETE`. Las fuentes creadas quedan en la organización de laboratorio con sufijos de marca de tiempo.
- Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §12.

### 4.11 Bandeja de señales (carpeta `8i. Bandeja de senales (C5; ...)`, 29 peticiones; C5 y ajustes de 2026-11-10; no ejecutada)

- **Ajustes de 2026-11-10:** se añaden 5 peticiones: «Detalle sin SENALES_LEER_CONTENIDO» (usa `{{accessTokenSinContenido}}`, token manual de un usuario con `SENALES_LEER` y sin `SENALES_LEER_CONTENIDO`; `payloadOriginal` nulo y sin remitente, destinatario ni asunto) y cuatro de **desasociar** (`POST /api/senales/{{senalId}}/asociaciones/{{incidenteId}}/desasociar`): 400 sin motivo, 200 con motivo, 404 si se repite, 403 sin `SENALES_ASOCIAR`. El detalle comprueba claves camelCase (`accionSmtp`, `wazuhAlertId`). **La colección importada antes de estos cambios debe reemplazarse.**
- **Precondición:** el ADMIN necesita `SENALES_LEER`, `SENALES_REVISAR` y `SENALES_ASOCIAR` (y `INCIDENTES_LEER` e `INCIDENTES_SEGUIMIENTO` para asociar y desasociar; D-C5-14). Para el contenido sensible, `SENALES_LEER_CONTENIDO`. Los ADMIN ya creados no los tienen hasta el bootstrap autorizado o un SQL aprobado (`conceder_permisos_fuentes.sql` los incluye desde 2026-11-10, sin ejecutar). Sin ello, las peticiones dan 403.
- **Datos:** debe existir al menos una señal `CORREO` en `PENDIENTE` en la organización de laboratorio. **La API no tiene endpoint para crear señales**: la carpeta no las genera. El origen de los datos de laboratorio está por definir (POR VERIFICAR).
- **Incidente:** `{{incidenteId}}` debe ser un incidente no final (NUEVO, EN_REVISION o EN_TRATAMIENTO). Si la carpeta `8b` lo dejó en CERRADO o FALSO_POSITIVO, la asociación responde 409 `INCIDENTE_FINAL`.
- **Orden:** listar (guarda `senalId` de la primera fila `CORREO` `PENDIENTE`), detalle, detalle sin contenido, revisar, descartar, reabrir, falso positivo, reabrir, asociar, repetir la asociación, revisar una señal asociada, asociar a un incidente inexistente, asociar sin permiso, listado desde el incidente, desasociar (400, 200, 404 y 403). La desasociación va después del listado desde el incidente, que exige la asociación.
- **Esperado:** 401 sin token; 403 sin permiso; 200 y 201 en las transiciones válidas; 400 `FILTRO_INVALIDO` (estado `FOO`, `tamano=101`) y `VALIDACION_FALLIDA` (descartar sin motivo); 409 `ESTADO_INVALIDO`, `SENAL_YA_ASOCIADA`, `SENAL_ASOCIADA`; 404 `NO_ENCONTRADO` (detalle de otra organización e incidente inexistente).
- **Estado:** preparada, **NO EJECUTADA**. Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md` §12.

### 4.12 Agentes Wazuh (carpeta `Agentes Wazuh (V5 APLICADA en Incidesec_test el 2026-11-10: ...)`, 16 peticiones; reescrita en HITO D y ampliada el 2026-11-13; NO ejecutada)

- **Reimportación (2026-11-13):** la colección pasa de 289 a 290 peticiones. Una colección importada antes no tiene la petición nueva: reimportar `backend/postman/IncideSec.postman_collection.json` (o sincronizar) antes de usarla.
- **Petición nueva (A1, 2026-11-13): «Aprobar agente no asignado por el operador (409 AGENTE_NO_ASIGNADO)».** Envía `POST {{baseUrl}}/api/integraciones/agentes-wazuh/{{agenteId}}/aprobar` con `passwordActual` a mano y `wazuhAgentId` `002`, desde la organización A. Esperado: 409 `AGENTE_NO_ASIGNADO` si `002` no está asignado a la organización en esa instancia (`INCIDESEC_WAZUH_ASIGNACIONES`, D-WZ-06). Con `passwordActual` incorrecto, 403 antes de llegar a la asignación.
  - **Precondición:** `{{agenteId}}` debe ser una solicitud en estado SOLICITADO **creada sin `wazuhAgentId`**. La carpeta no la crea: hay que hacer a mano un `POST /api/integraciones/agentes-wazuh` sin ese campo, con `fuenteId` de la `8h`. Si `{{agenteId}}` está vacío, la petición no es válida.
- **Discrepancia A1 (no corregida en este hito):** «Solicitar agente Wazuh de la fuente» y «Solicitar otro agente para rechazarlo» envían `wazuhAgentId` `ag-{{$timestamp}}`. Con la fuente de la `8h` (tiene `endpointPublico`) y sin asignación, responden **409 `AGENTE_NO_ASIGNADO`**, no 201 como dice su nombre. Por eso la cadena Solicitar → «Aprobar solicitud» no llega a sus 201 y 200 en la ejecución actual. Corregirlo exige ids asignados (`001` o `002` según la organización) o solicitudes sin `wazuhAgentId`. POR VERIFICAR en el entorno.
- **Dato corregido:** la línea de precondiciones de abajo dice que ninguna base concede los permisos. La consulta de solo lectura del 2026-11-13 (`ESTADO_ACTUAL.md` §0.WZ) muestra que los ADMIN de Laboratorio A y B ya los tienen; su origen no está determinado.

- **Estado de V5:** la tabla `agentes_wazuh` **existe** en `Incidesec_test` desde el 2026-11-10 (estrategia C). El 503 `AGENTES_NO_DISPONIBLE` solo aparece si la tabla no existe (otra base); no es el resultado esperado aquí. Versiones anteriores de esta carpeta esperaban 503: sustituir.
- **Esperado:** 401 sin token; 200 o 201 en listado, solicitud, consulta, activo, aprobar, rechazar y revocar según permisos y estado; 403 `ACCESO_DENEGADO` al solicitar sin `AGENTES_SOLICITAR` y al aprobar sin `AGENTES_APROBAR` (la comprobación de permiso precede a la lógica del servicio). Los códigos esperados aparecen en el nombre de cada petición.
- **Solicitud y reautenticación:** la solicitud guarda `agenteId`; el rechazo guarda `agenteIdRechazo`. Aprobar y revocar exigen el `passwordActual` real del ADMIN; un id inexistente responde 404 `NO_ENCONTRADO`. POR VERIFICAR que ninguna ruta de la carpeta use todavía el UUID de ceros de la versión anterior.
- **Precondiciones:** `AGENTES_LEER`, `AGENTES_SOLICITAR` y `AGENTES_APROBAR` en el ADMIN. **Hoy ninguna base los concede:** requieren `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` (**no ejecutado**; D-DB-43); `{{fuenteId}}` de la carpeta `8h` (fuente de tipo `WAZUH`); `passwordActual` escrito a mano (no se guarda en la colección); `accessTokenSinPermisos`.
- **Sin secretos:** el `passwordActual` de la petición de 403 es un marcador (`placeholder-no-verificado`) que no se usa para autenticar nada.
- **Estado:** preparada, **NO EJECUTADA**. Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md` §12.

### 4.13 Auditoría con identidad legible (carpeta `4. Auditoria`, petición «Consultar auditoria (paginada)»; 2026-11-10; NO ejecutada)
- Precondición: `accessToken` de la carpeta `1` y permiso `AUDITORIA_LEER`. Petición: `GET {{baseUrl}}/api/admin/auditoria?pagina=0&tamano=10`.
- Su script (commit `70e5137`) comprueba 200, página con `total` mayor que 0, que `actorTipo` vale USUARIO, SISTEMA o INTEGRACION, los campos del actor que el script indica y que la respuesta no contiene la palabra `password` ni el token de la colección. Es la única petición de la colección que prueba la identidad legible; no se ha ejecutado en Postman ni en Newman.
- `primerAcceso` de `GET /api/auth/me` no tiene petición ni aserción propia (POR VERIFICAR si se añade).
- Una colección importada antes de este cambio debe reemplazarse (Postman no se sincroniza sola).

### 4.14 Credenciales de colector e ingesta máquina a máquina (carpeta `8j`, 14 peticiones; HITO D, 2026-11-10; NO ejecutada)

- **Precondiciones:** `FUENTES_LEER` y `FUENTES_GESTIONAR` en el ADMIN (**concesión pendiente**: `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql`, no ejecutado); `{{fuenteApiId}}` = una fuente de tipo API, **activa** y en modo PUSH (crearla y activarla con la carpeta `8h`); `passwordActual` escrito a mano.
- **Variables vacías:** `fuenteApiId`, `credencialId`, `credencialIdAnterior` y `claveApiColector`. La clave se guarda en `claveApiColector` solo en ejecución: **nunca exporte la colección con ese valor**.
- **Secuencia:** alta de la credencial (201; la clave se muestra una vez) → contrasena incorrecta (403) → sin `FUENTES_GESTIONAR` (403) → listado (200, sin clave ni huella) → ingesta de eventos con la clave (200 `COMPLETADA`) → reintento del mismo lote (200, `repetida=true`) → ingesta sin clave (401) y con clave inválida (401) → la sesión web no sirve en el colector (401) → lote vacío (400) → contrato de correo con clave de fuente API (403 `FUENTE_NO_AUTORIZADA`) → rotación con solapamiento de 24 h (201) → revocar la anterior (200) → revocar la vigente (200) y la ingesta posterior (401) → ingesta con clave revocada (401).
- **Cabecera:** `X-Incidesec-Api-Key` (nunca en la URL). La organización sale de la clave, no del cuerpo.
- **Esperado de los códigos:** los que indica el nombre de cada petición. Las respuestas de error usan el código `CLAVE_API_INVALIDA` para todo 401 del colector.
- **Límites de la guía:** las pruebas de Postman usan HTTP real del servidor; las pruebas automatizadas de HITO D (`ColectorIngestaIT`, `ClaveApiTest`) usan MockMvc. Una ejecución de esta carpeta **no** equivale a esas pruebas y no está hecha.
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §22.

### 4.15 Asistencia de IA (carpeta `8k. Asistencia de IA`, 14 peticiones; hito IA integral, 2026-11-10; NO ejecutada)

- **Precondiciones:** (a) el ADMIN con `IA_USAR`, `IA_DECIDIR` e `INCIDENTES_LEER` (script `backend/sql/propuestas/conceder_permisos_ia_lab.sql`, probado en restauración temporal y **NO ejecutado** en `Incidesec_test`, o bootstrap autorizado); (b) servidor con `INCIDESEC_IA_HABILITADA=true`, `INCIDESEC_IA_TOKEN` e `INCIDESEC_IA_URL` en loopback; (c) servicio Python en `127.0.0.1` (`docs/ia/INTEGRACION_SPRING_PYTHON.md` §7); (d) `{{incidenteId}}` de un incidente de la organización A.
- **Variables:** `sugerenciaId` (clasificación o similares) y `sugerenciaResumenId` (resumen), de colección, vacías; las fijan las pruebas en ejecución. El token del servicio Python nunca va a la colección.
- **Secuencia y códigos esperados:** estado de la IA (200; no inventa disponibilidad) → resumen estructurado (201; `generativo` = false) → similares de la misma organización (201; umbral provisional sin validar) → clasificación sugerida (201 con modelo; 503 `MODELO_NO_DISPONIBLE` o `MODELO_NO_VALIDADO` sin él) → sugerencias del incidente (200) → rechazar sin motivo (400 `DECISION_INVALIDA`) → aceptar el resumen (200; no cambia el incidente) → segunda decisión (409 `SUGERENCIA_YA_RESUELTA`) → modificar la clasificación con otra categoría v2 (200 si hubo clasificación `PENDIENTE`) → asistente: resumen del incidente (200, por reglas, con referencias) → asistente: instrucción maliciosa (200, rechazada) → asistente: consulta demasiado larga (400) → otra organización pide el resumen (404) → sin `IA_USAR` (403).
- **Límites de la guía:** las pruebas automatizadas `IaIT` (13) e `IaPythonRealIT` (5) cubren el comportamiento con MockMvc y con el servicio Python real; no sustituyen la ejecución de esta carpeta.
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md` §12.

### 4.16 Asistente conversacional LLM + RAG (carpeta `8l. Asistente conversacional LLM + RAG`, 12 peticiones; 2026-11-11; NO ejecutada)

- **Petición nueva (2026-11-13, Nexo; cambios SIN COMMIT):** «Preguntar con contexto de pantalla» (`POST {{baseUrl}}/api/ia/conversaciones/{{conversacionId}}/mensajes`) con cuerpo `{"pregunta": "¿Qué ocurre en esta página?", "idioma": "es", "pagina": {"tipo": "INCIDENTES", "pagina": 0}}`. El campo `pagina` es opcional (`PaginaContexto`: `tipo` en `[A-Z_]{2,30}`, `id` UUID opcional, `filtro` opcional, `pagina` 0 a 100000). El servidor ignora los tipos desconocidos o sin permiso y solo usa la pantalla como orientación. El script acepta 201 o 503 `LLM_DESHABILITADO` y no comprueba el texto. Estado: **NO EJECUTADA** con Postman ni Newman. Guía técnica: `docs/ia/CHAT_LLM_RAG.md` §11.

- **Petición nueva (2026-11-12, noche tardía; cambios SIN COMMIT):** «Preguntar en vivo» (`POST {{baseUrl}}/api/ia/conversaciones/{{conversacionId}}/mensajes/flujo`, cuerpo igual que «Preguntar»). Si responde 200, el script comprueba `Content-Type` `application/x-ndjson`, que cada línea sea JSON con `tipo` (`fragmento`, `latido`, `fin` o `error`) y que la última línea sea `fin` o `error`. Un error antes del primer fragmento es HTTP normal (503, 429, 404 y similares) y el script lo acepta como código de estado. Sin secretos en la colección. Mismas precondiciones que el resto de la carpeta (`IA_USAR` e `INCIDENTES_LEER`). Estado: **NO EJECUTADA** con Postman ni Newman. Guía técnica: `docs/ia/CHAT_LLM_RAG.md` §10.

- **Precondiciones:** usuario con `IA_USAR` e `INCIDENTES_LEER` (la concesión en `Incidesec_test` no está ejecutada); servidor arrancado. Sin `INCIDESEC_LLM_HABILITADO=true` el LLM está apagado (valor por defecto).
- **Variable:** `conversacionId`, de colección, la fija «Crear conversacion» (`pm.collectionVariables.set`). No hay secretos en la colección.
- **Respuesta esperada con el LLM apagado:** «Preguntar» responde **503 `LLM_DESHABILITADO`**. La carpeta acepta 201 o 503 `LLM_DESHABILITADO`, y 409 `CONVERSACION_CERRADA` o 503 en la pregunta posterior al cierre.
- **Con un modelo real:** requiere Ollama y las variables de `docs/ia/CHAT_LLM_RAG.md` §6. No hay modelo instalado; la respuesta real no está probada.
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md` §17.
- **Peticiones nuevas (2026-11-14; NO ejecutadas):** «Preguntar con la pantalla actual y sus filtros» (bandeja de señales con `pagina.filtros`; la pantalla solo orienta) y «Preguntar en que pagina estoy» (respuesta del servidor con `generado=false`, sin modelo). Guía técnica: `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md`.

- **Reimportar:** la colección tenía **286 peticiones en 26 carpetas** según la cifra de 2026-11-13 (recuento verificado de 2026-11-14 con `node` y `JSON.parse`: 310 peticiones en 29 carpetas) (recontado con `node` y `JSON.parse` el 2026-11-13, que validó la sintaxis). `8l` tiene 12 peticiones: la de contexto de pantalla (2026-11-13) y «Preguntar en vivo» (2026-11-12) se suman a las 10 anteriores. Antes de la de pantalla eran 285; el texto del 2026-11-12 decía 284 y era un error de recuento. Reemplace la colección importada antes: Postman no se sincroniza sola, y una colección ya importada sin «Preguntar en vivo» no tiene esa petición hasta reimportarla.

### 4.17 Plataforma SUPERADMIN e invitaciones (carpeta `8m`, 16 peticiones; 2026-11-12; NO ejecutada; V6 APLICADA en `Incidesec_test` el 2026-11-13, sin SUPERADMIN creado)

- **Requisito:** `INCIDESEC_PLATAFORMA_HABILITADA=true` (`incidesec.plataforma.habilitada=true`) sobre una base con la V6 aplicada. Sin ellos, todas las peticiones de la carpeta responden **404**. En `Incidesec_test` la V6 **sí** está aplicada desde el 2026-11-13, pero no existe ningún SUPERADMIN: el login no puede completarse hasta un bootstrap autorizado. No ejecutar contra esa base sin autorización, porque crea datos de plataforma.
- **Sesión:** la plataforma tiene su propia cookie HttpOnly, distinta de la de las organizaciones. Estas peticiones reactivan las cookies de Postman (la colección las desactiva a nivel de carpeta). Usan `Origin` permitido y la cabecera `X-Incidesec-Plataforma: 1`.
- **Variables nuevas, vacías en la colección:** `platCorreo`, `platPassword`, `platDominio`, `platCorreoAdmin`, `platOrgId`, `invitacionToken`. El `invitacionToken` es el valor que aparece tras `#t=` en el enlace de la invitación (Mailpit), copiado a mano. No se guarda en la colección.
- **Código TOTP:** el del SUPERADMIN es distinto en cada login; un código ya usado se rechaza.
- **Casos:** sesión sin cookie; CSRF sin cabecera propia; origen ajeno; login con TOTP; reutilización del código; perfil; listado; alta de organización; dominio duplicado; reenvío de invitación; suspender una organización pendiente; validar y aceptar la invitación; contraseña corta; reutilización del enlace; cierre de sesión.
- **Estado:** preparada, **no ejecutada** con Postman ni con Newman. Guía de la funcionalidad: `docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md`.

### 4.18 Wazuh PULL a pedido (carpeta `8n`, 5 peticiones; 2026-11-12, ampliada el 2026-11-13; NO ejecutada)

- **Requisito:** `FUENTES_GESTIONAR` y el `fuenteId` de una fuente WAZUH en modo PULL, activa y con endpoint (la carpeta `8h` la crea). La petición de capacidades requiere `FUENTES_LEER`.
- **Por defecto** (`INCIDESEC_WAZUH_PULL_HABILITADO=false`): **503** `WAZUH_PULL_DESHABILITADO`. Es la respuesta esperada en una instalación normal.
- **Para habilitarlo** hace falta un Wazuh o un simulador accesible, el destino en `INCIDESEC_SALIENTES_CONFIABLES` (con IP fijada, `host:puerto=ip`, D-WZ-01) y la credencial `INCIDESEC_WAZUH_CRED_*` ligada a la organización y al destino. Sin esos datos no se debe encender en ningún entorno.
- **Peticiones:**
  1. «Sondear fuente Wazuh» (2026-11-12): 503 por defecto; 200 con conteos si se habilitó.
  2. «Sondear sin FUENTES_GESTIONAR (403)».
  3. **«Capacidades del servidor» (2026-11-13):** `GET /api/integraciones/fuentes/capacidades`, 200 con `wazuhPullHabilitado` booleano. Con `FUENTES_LEER`; sin ese permiso, 403.
  4. **«Sondear con recuperación de 24 h» (2026-11-13):** `POST .../sondear?recuperarHoras=24`. Por defecto, 503 `WAZUH_PULL_DESHABILITADO`; habilitada, 200 con `recuperadas`, `hayMas`, `paginas` y `agentes`.
  5. **«recuperarHoras fuera de rango» (2026-11-13):** `recuperarHoras=73`. Con la bandera encendida, 400 `PARAMETRO_INVALIDO`; con la bandera apagada, 503 `WAZUH_PULL_DESHABILITADO` (la bandera se comprueba antes).
- **Resultado esperado:** el sondeo crea señales PENDIENTES; nunca incidentes.
- **Reimportación:** la colección importada antes de este cambio no contiene las peticiones 3 a 5. Vuelva a importar `backend/postman/IncideSec.postman_collection.json` (Import, reemplazar la colección anterior). Recuento: **286 peticiones antes y 289 después** (Node, `JSON.parse` correcto). Las cifras de «256» y «242» de secciones anteriores son históricas. Las peticiones usan `{{accessToken}}` como las demás carpetas, obtenido por el login con cabecera `X-Incidesec-Token-Mode: body`.
- **Estado:** preparada, **no ejecutada** con Postman ni con Newman. Detalle: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §23 y §24.8.

### 4.19 Asistente de verificación de fuentes (carpeta `8o`, 2 peticiones; 2026-11-13; NO ejecutada)

- **Requisito:** `FUENTES_GESTIONAR` en el ADMIN (403 sin él). Solo lectura: no escribe en Wazuh, en el DNS ni en el gateway.
- **Variables:** `fuenteId` = una fuente WAZUH (carpeta `8h`); `fuenteCorreoId` = una fuente CORREO de la organización. Es una variable de la colección con valor vacío: hay que rellenarla a mano y no exportar la colección con su valor.
- **Peticiones:**
  1. **«Verificar conexion Wazuh»:** `POST {{baseUrl}}/api/integraciones/fuentes/{{fuenteId}}/wazuh/verificar`. Por defecto (`INCIDESEC_WAZUH_PULL_HABILITADO=false`): **503** `WAZUH_PULL_DESHABILITADO`. Con el PULL activo: 200 con `pasos`, `modalidad`, `vinculacion`, `agentes` (solo los que la organización puede incorporar) y `agentesNoAutorizados` (número).
  2. **«Verificar conexion del gateway de correo»:** `POST {{baseUrl}}/api/integraciones/fuentes/{{fuenteCorreoId}}/correo/verificar`. 200 con `estado` (PENDIENTE_CONFIGURACION, DNS_NO_VALIDO, ESPERANDO_EVENTOS, OPERATIVO o DEGRADADO), `pasos` y `registrosMx`; 409 `FUENTE_NO_VERIFICABLE` si la fuente no es CORREO; 404 si la variable está vacía o la fuente es de otra organización.
- **Resultado esperado:** ninguna respuesta contiene contraseñas ni tokens (la prueba lo comprueba). El estado del gateway no se guarda.
- **Reimportación:** la colección importada antes de este cambio no contiene las peticiones de `8o`. Vuelva a importar `backend/postman/IncideSec.postman_collection.json`.
- **Estado:** preparada, **NO ejecutada** con Postman ni con Newman. Con Wazuh real y con el gateway real no se ha probado nada (ver `docs/estado/ESTADO_ACTUAL.md` §0.CONS).

### 4.20 Credenciales de servicio V7 y confirmación de Wazuh dedicadas (carpeta `8p`, 7 peticiones; 2026-11-13; NO ejecutada)

- **Credenciales salientes (3):** `GET`, `POST` (registrar; si ya hay una ACTIVA del mismo propósito, la rota) y `POST .../revocar`. Requieren `FUENTES_LEER` y `FUENTES_GESTIONAR` en el ADMIN, un `fuenteId` de una fuente WAZUH (carpeta `8h`) y, a mano, `credUsuario`, `credSecreto` y `passwordActual`. Las respuestas solo traen metadatos: el secreto nunca vuelve.
- **Plataforma Wazuh (4):** `GET /api/plataforma/wazuh/dedicadas`, `POST .../confirmar`, `POST .../descartar-acceso` y `POST .../retirar`. Requieren una sesión de plataforma (login de la carpeta `8m`), V6 aplicada, `incidesec.plataforma.habilitada=true`, la cabecera `X-Incidesec-Plataforma: 1` y `Origin`. `wazuhInstancia` (`host:puerto`) y `wazuhClusterUuid` se rellenan a mano.
- **Respuestas esperadas:** registrar devuelve 200 con metadatos, o 503 `CREDENCIALES_SALIENTES_NO_DISPONIBLE` sin clave maestra. Confirmar devuelve 204, o 409 `PRUEBA_CAMBIADA` o `INSTANCIA_COMPARTIDA`. Descartar devuelve 204, o 409 `FUENTE_ACTIVA`. Retirar devuelve 204, o 404 si no hay confirmación. Las 404 y 409 de descartar y retirar son esperadas según el estado de la fuente.
- **Variables:** `credUsuario`, `credSecreto`, `wazuhInstancia` y `wazuhClusterUuid` están vacías en la colección. No exporte la colección con valores.
- **Importación:** una colección importada antes no tiene estas 7 peticiones; reimpórtela. Pasa de 292 a 299 peticiones. La colección del 2026-11-13 (299 peticiones) requiere reimportación: sus descripciones de `8m` y `8p` ya no dicen que V6 y V7 no están aplicadas.
- **Estado:** preparada, NO ejecutada con Newman. V6 y V7 están aplicadas en `Incidesec_test` desde el 2026-11-13, pero sin SUPERADMIN creado no hay evidencia de respuesta real de `8m` ni de `8p`.

### 4.21 Notificaciones internas (carpeta `8q. Notificaciones internas`, 9 peticiones; 2026-11-14; NO ejecutada)

- **Precondiciones:** `accessToken` de un usuario de la organización A y `accessTokenB` a mano (sesión de otra organización) para la prueba de aislamiento. La regla `SENAL_RELEVANTE` está apagada por defecto: sin `INCIDESEC_NOTIFICACIONES_SENALES=true` la lista puede estar vacía.
- **Peticiones:** 401 sin token; listar (guarda `notificacionId` si hay alguna); solo no leídas; conteo; `tamano=500` (400 `FILTRO_INVALIDO`); marcar una inexistente (404); otra organización no puede marcar la notificación (404); marcar (204, idempotente, o 404 sin `notificacionId`); leer todas (`noLeidas` = 0).
- **Variables:** `notificacionId` (de colección, vacía; la fija «Listar mis notificaciones»); `accessTokenB` (a mano; no exportar la colección con su valor).
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. Guía técnica: `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md` §12.

### 4.22 Fuentes: PULL sin intervalo (carpeta `8h`, petición nueva; 2026-11-15; NO ejecutada)

- **Petición:** `Crear WAZUH en modo PULL sin intervalo (201, nace con 3600 s)`. `POST {{baseUrl}}/api/integraciones/fuentes` sin `intervaloSegundos`. Comprueba 201 y `intervaloSegundos = 3600`. La fuente nace inactiva y sin referencia de secreto.
- **Precondición:** la misma que `8h` (`FUENTES_GESTIONAR` en el ADMIN y `accessToken`).
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. Cifra de la colección el 2026-11-15: **311 peticiones en 29 carpetas**. Detalle técnico: `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.S2.

### 4.23 Cómo actualizar una colección ya importada sin perder entornos

1. En Postman: *Import* → elija `backend\postman\IncideSec.postman_collection.json` → **Replace** la colección existente. Si Postman no ofrece reemplazar, importe la colección como copia y elimine la antigua cuando la nueva funcione.
2. Los entornos (`IncideSec local`), sus variables de entorno, las credenciales y los ajustes personales viven en el *Environment* y en el *Vault*, no en la colección. Al reemplazar la colección no se tocan. Reimporte `IncideSec_local.postman_environment.json` solo si ese archivo del repositorio cambió.
3. Las **variables de colección** que rellenó a mano sí se sobrescriben. Antes de reemplazar, anote sus valores (por ejemplo `accessTokenB`, `senalId` o `accessTokenSinContenido`) y escríbalos de nuevo después. No copie tokens a ningún archivo del repositorio.
4. No añada `.postman/` ni `postman/` al repositorio: contienen exportaciones y datos personales.
5. Esta actualización no ejecuta nada: la colección sigue **NO EJECUTADA** con Postman y con Newman.

### 4.24 Políticas de correo del gateway (carpeta `8r`, 8 peticiones: 6 de 2026-11-16 y 2 nuevas de 2026-11-17, simular y conflictos; D-GW-05, D-GW-12; NO ejecutada)

- **Precondición:** `FUENTES_LEER` para leer; `CORREO_POLITICAS_GESTIONAR` para crear y editar borradores; `CORREO_POLITICAS_PUBLICAR` para publicar y desactivar (ya no basta `FUENTES_GESTIONAR`, D-SEC-CORREO); `fuenteCorreoId` de una fuente CORREO activa; `claveApiPoliticas` de esa misma fuente (clave de ámbito POLITICAS, creada con `CORREO_POLITICAS_PUBLICAR`; carpeta `8j`). `claveApiColector` no sirve para el gateway de políticas. Sin gateway real nada pasa a APLICADA.
- **Peticiones:** crear política (201 en BORRADOR, versión 1; 409 `POLITICA_DUPLICADA`; 400 `POLITICA_CORREO_INVALIDA`); listar (200; `versionVigente` es la que confirmó el gateway); publicar (200 PENDIENTE; 409 `DESPLIEGUE_EN_CURSO`); historial de despliegues (200); gateway tira despliegues pendientes con `claveApiPoliticas` (200; 401 sin clave); gateway confirma resultado (200; `FALLIDO` si la huella no coincide; 409 si ya tenía otro resultado).
- **Endpoints:** `/api/integraciones/fuentes/{fuenteId}/politicas-correo` (GET, POST, PUT `/{id}`, POST `/{id}/publicar`, POST `/{id}/desactivar`, GET `/{id}/despliegues`), simular (POST `/simular`, `CORREO_POLITICAS_GESTIONAR`) y conflictos (GET `/conflictos`, `FUENTES_LEER`) y `/api/ingesta/correo/politicas` (GET, POST `/{id}/resultado`).
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. Cifra de la colección el 2026-11-16 (primera parte): 317 peticiones en 30 carpetas; con `8s` (segunda parte) son **323 peticiones en 31 carpetas**. Hay que reimportar la colección. El script `gateway/rspamd/incidesec_politicas.lua` no está probado y la pantalla de políticas no se ha visto en navegador. Detalle técnico: `docs/estado/ESTADO_ACTUAL.md` §0.S5 y §0.S6.
- **Pendiente en la colección JSON (no corregido por este documento):** la descripción de `8r` todavía cita `FUENTES_LEER/FUENTES_GESTIONAR` y el código `POLITICA_INVALIDA`; la correcta es la de esta sección.

### 4.25 Correo retenido y órdenes de liberación (carpeta `8s`, 22 peticiones desde 2026-11-18; H-13, D-GW-06, D-GW-08, D-GW-09, D-GW-14 y D-GW-15 a D-GW-17 (V9); 2026-11-16 a 2026-11-18; NO ejecutada)

- **Precondición:** `SENALES_LEER` para ver la lista (`SENALES_LEER_CONTENIDO` para ver remitente y asunto); `CORREO_LIBERAR_SOLICITAR` para pedir; `CORREO_LIBERAR_APROBAR` en OTRA persona de la misma organización (`accessTokenB`) para aprobar; `senalCorreoId` de una señal de correo retenida y `ordenCorreoId` de la orden creada; `claveApiOrdenes` de la fuente CORREO (ámbito ORDENES, carpeta `8j`).
- **Peticiones:** correos retenidos (200); solicitar liberación (201 SOLICITADA; 409 `ORDEN_EN_CURSO`, `YA_LIBERADO`, `MENSAJE_NO_RETENIDO`); aprobar con otra sesión (200 APROBADA; 409 `MISMO_SOLICITANTE` si la aprueba quien la pidió); órdenes de la organización (200); gateway tira órdenes aprobadas con `claveApiOrdenes` (200; 403 con otra clave); gateway informa resultado (200; 409 `GATEWAY_DISTINTO` u `ORDEN_CERRADA`). Nuevas el 2026-11-17 (contenido bajo demanda, D-GW-14; `contenidoSolicitudId` se fija al pedirlo): solicitar contenido (202; 403, 404, 409 `MENSAJE_SIN_COLA`, 429 `DEMASIADAS_SOLICITUDES`), consultar contenido (200; 404 `SOLICITUD_NO_ENCONTRADA`), gateway tira solicitudes de contenido (200; `claveApiOrdenes`) e informa contenido (200; 400 `CONTENIDO_REQUERIDO`, 404, 409 `SOLICITUD_CERRADA`), con un cuerpo SINTETICO de ejemplo. La prueba de `retenidos` comprueba `fuenteNombre`, `motivoTecnico` y `politica`; la de «Ordenes de la organizacion», `entrega` y `atascada`.
- **No cubierto por `8s`:** retener (`POST /api/correo/senales/{senalId}/retener`, `CORREO_RETENER`) y rechazar (`POST /api/correo/ordenes/{id}/rechazar`). Pendiente de añadir, con su precondición.
- **Endpoints:** `/api/correo/retenidos`, `/api/correo/ordenes`, `/api/correo/senales/{senalId}/liberar`, `/api/correo/ordenes/{id}/aprobar` y `/api/ingesta/correo/ordenes` (GET) y `/api/ingesta/correo/ordenes/{id}/resultado` (POST). Desde 2026-11-17 también `/api/correo/senales/{senalId}/contenido` (POST), `/api/correo/contenido/{id}` (GET), `/api/ingesta/correo/ordenes/contenido` (GET) y `/api/ingesta/correo/ordenes/contenido/{id}` (POST).
- **Estado:** preparada, **NO EJECUTADA** con Postman ni Newman. `EJECUTADA` no es entrega: la entrega se confirma con el evento ENTREGA posterior, no con esta petición.
- **Reconciliar (añadida en la fase A, 2026-11-16; NO ejecutada con Postman ni Newman):** `POST /api/correo/ordenes/{id}/reconciliar` con cuerpo `{"resultado": "EJECUTADA" o "FALLIDA", "motivo": "..."}`. Precondición: `CORREO_LIBERAR_APROBAR`; la orden debe ser EN_PROCESO y llevar más de 30 minutos sin confirmar. Fije `ordenCorreoReconciliarId` a mano (fuera del flujo del runner). Respuestas: 200 con la orden en EJECUTADA o FALLIDA y `resultado_codigo` `RECONCILIADA_MANUAL`; 409 `ORDEN_NO_ATASCADA`; 400 si el resultado no es EJECUTADA ni FALLIDA; 403 sin permiso. La reconciliación no ejecuta nada en Postfix.
- **Colección JSON (2026-11-17):** la descripción de `8s` cita `CORREO_RETENER` y el contenido bajo demanda. La colección se editó a mano, sin reserializar; su validez como JSON no se ha comprobado con un parser (POR VERIFICAR). Quien tenga importada una versión anterior debe reimportarla o sincronizarla.
- **Política de liberación (añadida 2026-11-18, V9; NO ejecutada con Postman ni Newman):** `GET /api/correo/liberacion/politica` (200; `SENALES_LEER`) y `PUT /api/correo/liberacion/politica` con `{"modo": "DOBLE" o "DIRECTA", "maxPuntuacion": n, "sinTope": true}` (`CORREO_POLITICAS_PUBLICAR`; 403 sin ese permiso). En DIRECTA hay que decidir el tope: `maxPuntuacion` o `sinTope: true`. Si falta los dos, si vienen ambos o si `maxPuntuacion` es negativa: 400. Un campo ausente nunca borra el tope. Cada cambio queda en `CORREO_LIBERACION_POLITICA_CAMBIADA` con antes y después. Las peticiones dejan la política en DOBLE al final.
- **Liberar con DIRECTA (añadida 2026-11-18; manual, fuera del flujo del runner; NO usar con un correo real):** `POST /api/correo/senales/{senalId}/liberar` con `CORREO_LIBERAR_DIRECTO`. V9 no asigna ese permiso a ningún rol: se concede con `backend/sql/propuestas/conceder_liberar_directo_admin.sql` (no ejecutado en staging). Con política DIRECTA, puntaje dentro del tope y correo retenido: 201 con `estado` APROBADA, `aprobacion` DIRECTA y `decididaPor` igual a `solicitadaPor`. En otro caso: 201 SOLICITADA con `aprobacion` DOBLE. Una APROBADA la toma el gateway y ejecuta `postsuper`: si el gateway está activo, el correo se libera de verdad.
- **Campos nuevos (2026-11-18):** `GET /api/correo/ordenes` añade `aprobacion` y `gatewayRetrasado`; `GET /api/correo/retenidos` añade `liberacionDirecta` (por persona). Las peticiones solo comprueban que el campo existe, no su valor en un caso concreto.
- **Límite:** la petición de liberación depende de la política y del permiso del token; la colección no los fija. Para un resultado determinista, ejecute antes la política DIRECTA con tope o `sinTope`. POR VERIFICAR: en DOBLE, `sinTope: true` conserva el tope (lectura del código; ninguna petición lo prueba).
- **Cancelar (añadida 2026-11-16, D-GW-08; NO ejecutada con Postman ni Newman):** `POST /api/correo/ordenes/{id}/cancelar` con cuerpo `{"motivo": "..."}`. Precondición según el tipo de orden: RETENER con `CORREO_RETENER`; LIBERAR con `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_APROBAR`; fije `ordenCorreoCancelarId` a mano (fuera del flujo del runner). Respuestas: 200 CANCELADA; 409 `ORDEN_NO_CANCELABLE` si la orden ya es EN_PROCESO o está cerrada; 403 `ACCESO_DENEGADO` si el permiso no corresponde al tipo de orden. La petición tiene un script que acepta 200, 403 o 409. Las SOLICITADA y APROBADA vencidas se cancelan solas (EXPIRADA) al tocar la señal o cuando el gateway pide órdenes; una EN_PROCESO no expira y su cancelación da 409.

## 5. Guardar resultados y capturas para el capítulo de pruebas

1. Cree la carpeta `docs\pruebas\<fecha>\postman\`.
2. Tras *Run collection*, capture la **pantalla de resumen** (peticiones y `pm.test` aprobados/fallidos) y, de peticiones clave (login, 403, 404, 429, logout→401), la pestaña *Test Results*.
3. **Antes de capturar o exportar, oculte los tokens**: la respuesta del login contiene `accessToken`. El *Export Results* de Postman **incluye cuerpos con tokens**: guárdelo solo en `docs\pruebas\<fecha>\raw\` (está en `.gitignore`) o no lo versione.
4. Evidencia de base de datos (solo lectura), sin valores secretos:
   ```powershell
   java -cp $pg tools\VerificarEsquema.java test | Select-Object -First 6      # base; Incidesec_test: 47/547/115 desde el 2026-11-13 (V6 y V7; antes 39/453/92 desde V36), incidesec_dev: 34/394/80
   ```
5. Anote fecha, commit (`git rev-parse --short HEAD`), resultado de cada carpeta y las desviaciones.

### 5.1 Registro de pruebas (clasificadas por origen de la evidencia)

| Categoría | Qué hay | Evidencia |
|---|---|---|
| Automatizadas ejecutadas | Seguridad 117 unitarias + 90 integración; con incidentes 136 unitarias + 106 integración; 0 fallos (2026-11-08, anterior a riesgos); cierre de riesgos (tras las correcciones): unitarias 151/0 y suite completa de integración 125/0 (`RiesgosIT` 19/19); la ejecución de 118 con 1 fallo (`InactividadRealIT`) es anterior a la corrección | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/` |
| Manuales reportadas por el usuario | El usuario informó (2026-11-08) haber probado el módulo de incidentes con Postman. No indicó carpetas, cantidades ni resultados | Sin evidencia en el repositorio |
| Respaldadas por capturas o export | Ninguna | `docs/pruebas/2026-11-08/postman/` no existe |
| Pendientes | Ejecución completa de las peticiones con resumen (incluida `Organizacion`); añadir y ejecutar la carpeta de evidencias (§4.6); HTTP real de incidentes, riesgos y evidencias; usabilidad | — |

Mientras no se registren resultados, el módulo de incidentes sigue en **PROBADO** (automatizadas) y no pasa a VALIDADO. Complete esta tabla al terminar:

| Fecha | Quién | Carpeta | Peticiones | pm.test OK / fallidos | Desviaciones | Evidencia (ruta) |
|---|---|---|---|---|---|---|
| _pendiente_ | | 8b | 17 | | | |
| _pendiente_ | | 8c | 10 | | | |
| _pendiente_ | | 8d | 18 | | | |
| _pendiente_ | | organizacion | 11 | | | |
| _pendiente_ | | evidencias (no añadida a la colección) | 5 | | | |
| _pendiente_ | | 8e (política, cambio de contraseña y rotación) | 24 | | | |
| _pendiente_ | | 8f (MFA), 8g (exigir cambio y restablecer MFA) y sesión por cookie | 25 | | | |
| _pendiente_ | | 8h (fuentes de integración, C1) | 17 | | | |
| _pendiente_ | | 8o (asistente de verificación de fuentes) | 2 | | | |
| _pendiente_ | | 8r (políticas de correo) y 8s (correo retenido y órdenes) | 6 + 6 | | | |
| _pendiente_ | | colección completa (2026-11-16, segunda parte) | 323 (cifra del agente principal; 31 carpetas; no reverificada con `node`) | | | |
| _pendiente_ | | colección completa (2026-11-15) | 311 (`node` con `JSON.parse`; 29 carpetas) | | | |
| _pendiente_ | | colección completa (histórico, 2026-11-13) | 299 (conteo de `backend/postman/IncideSec.postman_collection.json` el 2026-11-13; esta tabla no lista todas las carpetas) | | | |

Cobertura de permisos en la colección: `8b` usa el ADMIN con `INCIDENTES_LEER/CREAR/EDITAR/CAMBIAR_ESTADO/ASIGNAR/SEGUIMIENTO`; `8c` prueba 403 sin permisos (usuario sin rol), 404 entre organizaciones A/B y 404 de id inexistente. Los JSON de ejemplo se contrastaron el 2026-11-08 con los DTO de `IncidenteDtos` (campos `titulo`, `descripcion`, `estado`, `detalle`, `responsableId`, `tipo`).

## 6. Si algo falla

| Síntoma | Causa probable |
|---|---|
| `INCIDESEC_TEST_DB_URL no apunta exactamente a Incidesec_test` | mayúsculas o nombre de BD distintos |
| `FATAL: database "…" does not exist` | el nombre debe ser exactamente `Incidesec_test` |
| `Bootstrap abortado: la base efectiva es …` | la URL apunta a otra base; nada se escribió |
| 401 en todo | token caducado (8 h o 30 min de inactividad), revocado, o login sin cabecera `X-Incidesec-Token-Mode: body` (no hay `accessToken`): vuelva a hacer login en modo laboratorio |
| 429 en el login | límite de intentos (15 min); reinicie el servidor |
| `El puerto 8080 ya está en uso` | use `-Puerto 8081` y cambie `baseUrl` |
| El servidor no arranca con un mensaje sobre `INCIDESEC_SESION_*` o `INCIDESEC_MFA_*` | revise la combinación de variables en `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §2.1 (por ejemplo, con `secure=true` el nombre de cookie debe empezar por `__Host-`) |
| 403 `ORIGEN_NO_PERMITIDO` en el login sin cabecera de modo | falta `Origin: http://localhost:5173` en la petición; en modo laboratorio con `X-Incidesec-Token-Mode: body` no se exige Origin |
| `Test-Path Env:...` devuelve `True` pero falla la conexión | `True` solo indica que la variable existe; revise usuario/contraseña, que PostgreSQL esté activo en el puerto 5432 y que la base sea `Incidesec_test` |
| 400 `VALIDACION_FALLIDA` en el login | envíe `dominio` **o** `organizacionId`, no ambos ni ninguno |
| Carpeta 8 omitida (`skip`) | normal: la carpeta 8 es obsoleta y depende de `mfaHabilitado`. Los 200 de `8f` requieren `totpDisponible=true` |
| 403 en `8e` con `SEGURIDAD_*` | el ADMIN no tiene `SEGURIDAD_LEER` o `SEGURIDAD_CONFIGURAR`: O03 ejecutado el 2026-11-09 solo para el ADMIN de A y B; otra organización necesita un procedimiento equivalente aprobado |
| 401 en `8e` al cambiar la contraseña | el token `accessTokenNuevo` del usuario de prueba está revocado: volver a iniciar sesión con ese usuario |
| 409 `MODELO_NO_CONFIGURADO` en `8d` | no hay modelo vigente de 25 celdas en la organización A (carga por SQL aprobado pendiente) |
| 403 en `8b`, `8c` u `8d` | el ADMIN no tiene `INCIDENTES_*` o `RIESGOS_*`: repetir el bootstrap con autorización explícita |

## 7. Limpieza

Los datos de laboratorio quedan en `Incidesec_test` (no se borran: la auditoría es append-only y las FK son `RESTRICT`). No hay nada que limpiar en `incidesec_dev`.
