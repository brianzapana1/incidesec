# Guía — Probar el backend de IncideSec con Postman (Windows)

Todo se ejecuta contra **`Incidesec_test`**. Nunca contra `incidesec_dev`: el script lo comprueba y el bootstrap aborta si la base efectiva no es exactamente `Incidesec_test`.

Requisitos: JDK 21, Maven, PostgreSQL con `Incidesec_test` ya creada (34 tablas), Postman, PowerShell. Directorio de trabajo: `InsideSec\backend`.

## 1. Variables de entorno (en la misma ventana de PowerShell que arrancará el servidor)

| Variable | Valor | Obligatoria |
|---|---|---|
| `INCIDESEC_TEST_DB_URL` | `jdbc:postgresql://localhost:5432/Incidesec_test` (respete mayúsculas) | sí |
| `INCIDESEC_TEST_DB_USER` | su usuario de PostgreSQL | sí |
| `INCIDESEC_TEST_DB_PASSWORD` | su contraseña de PostgreSQL | sí |
| `INCIDESEC_JWT_SECRET` | Base64 de ≥ 32 bytes aleatorios (el script la genera si falta) | sí |
| `LAB_ADMIN_A_PASSWORD`, `LAB_ADMIN_B_PASSWORD`, `LAB_SINPERMISOS_PASSWORD` | contraseñas de laboratorio ≥ 12 caracteres (si no existen, el script las pide de forma oculta) | solo con `-Bootstrap` |

```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"

$env:INCIDESEC_TEST_DB_URL  = "jdbc:postgresql://localhost:5432/Incidesec_test"
$env:INCIDESEC_TEST_DB_USER = "<su usuario>"
$p = Read-Host "Password de PostgreSQL" -AsSecureString          # no se muestra
$env:INCIDESEC_TEST_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($p))

# Clave JWT segura (solo para esta sesión; al cambiarla los tokens anteriores dejan de valer)
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
$env:INCIDESEC_JWT_SECRET = [Convert]::ToBase64String($b)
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

El script, en orden: (1) comprueba variables y que la URL sea `…/Incidesec_test`; (2) genera la clave JWT si falta; (3) **verifica por JDBC de solo lectura que `current_database()` sea `Incidesec_test`** y muestra 34 tablas / 394 columnas / 80 FK; (4) compila el jar si no existe (`-Reconstruir` fuerza); (5) con `-Bootstrap`, arranca **una vez** con el bootstrap encendido, lo ejecuta y apaga ese arranque; (6) arranca Spring Boot con `INCIDESEC_BOOTSTRAP_ENABLED=false` y deja el servidor en primer plano. Detener: `Ctrl+C`. Opciones: `-Puerto 8080`, `-DominioA lab-a.example`, `-DominioB lab-b.example`.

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

1. *Import* → `backend\postman\IncideSec.postman_collection.json` y `IncideSec_local.postman_environment.json`.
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
| `mfaHabilitado` | `false` (déjelo así hasta aplicar la migración V35 y activar el MFA) |

Las variables `password*` están marcadas como *secret*. No exporte el entorno con valores.

## 4. Qué probar y qué debe responder

Ejecute la colección en orden (*Run collection*) o petición por petición.

La colección tiene **54 peticiones en 9 carpetas**, todas con `pm.test`:

| Carpeta | Qué comprueba | Esperado |
|---|---|---|
| 1. Autenticación | login por dominio, errores indistinguibles, 400 por identificador de organización, perfil, sin token / token falso | 200; 401 `CREDENCIALES_INVALIDAS`; 400; 401 `NO_AUTENTICADO` |
| 2. Roles y permisos | catálogo (solo lectura), crear/duplicado/reservado ADMIN/permiso inexistente, consultar, renombrar, fijar permisos, ADMIN inmutable | 200/201; 405; 409; 404 |
| 3. Usuarios y sesiones | listar, crear (clave débil 400, duplicado 409), asignar rol, **login del nuevo, desactivarlo y comprobar que su token muere (401)**, reactivar, autodesactivación, último admin | 200/201; 401 tras desactivar; 409 `ULTIMO_ADMIN` |
| 4. Auditoría | consulta paginada, filtro por acción, tamaño excesivo, filtro con inyección | 200; 400 `FILTRO_INVALIDO` |
| 5. Aislamiento | A no ve usuarios ni eventos de B; A (y B) no modifican ni leen recursos ajenos | 200 sin datos ajenos; **404** |
| 6. Permisos por recurso | usuario sin permisos: usuarios, crear rol, auditoría | 403 `ACCESO_DENEGADO` |
| 7. Fuerza bruta | sexto intento fallido | 429 + `Retry-After` |
| 8. Segundo factor | solo con `mfaHabilitado=true` en el entorno (requiere migración V35); si no, `pm.test.skip` | 401 `MFA_INVALIDO` / 400 |
| 9. Logout | logout y reuso del token | 204; luego 401 |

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

## 5. Guardar resultados y capturas para el capítulo de pruebas

1. Cree la carpeta `docs\pruebas\<fecha>\postman\`.
2. Tras *Run collection*, capture la **pantalla de resumen** (peticiones y `pm.test` aprobados/fallidos) y, de peticiones clave (login, 403, 404, 429, logout→401), la pestaña *Test Results*.
3. **Antes de capturar o exportar, oculte los tokens**: la respuesta del login contiene `accessToken`. El *Export Results* de Postman **incluye cuerpos con tokens**: guárdelo solo en `docs\pruebas\<fecha>\raw\` (está en `.gitignore`) o no lo versione.
4. Evidencia de base de datos (solo lectura), sin valores secretos:
   ```powershell
   java -cp $pg tools\VerificarEsquema.java test | Select-Object -First 6      # base, 34/394/80
   ```
5. Anote fecha, commit (`git rev-parse --short HEAD`), resultado de cada carpeta y las desviaciones.

## 6. Si algo falla

| Síntoma | Causa probable |
|---|---|
| `INCIDESEC_TEST_DB_URL no apunta exactamente a Incidesec_test` | mayúsculas o nombre de BD distintos |
| `FATAL: database "…" does not exist` | el nombre debe ser exactamente `Incidesec_test` |
| `Bootstrap abortado: la base efectiva es …` | la URL apunta a otra base; nada se escribió |
| 401 en todo tras reiniciar | cambió `INCIDESEC_JWT_SECRET`: vuelva a hacer login |
| 429 en el login | límite de intentos (15 min); reinicie el servidor |
| `El puerto 8080 ya está en uso` | use `-Puerto 8081` y cambie `baseUrl` |

## 7. Limpieza

Los datos de laboratorio quedan en `Incidesec_test` (no se borran: la auditoría es append-only y las FK son `RESTRICT`). No hay nada que limpiar en `incidesec_dev`.
