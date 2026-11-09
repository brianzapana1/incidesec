# Informe: arranque del laboratorio, validación del almacén, respaldo y consultas de permisos

Fecha: 2026-11-09. Commits de referencia: `7f0796b` (fix laboratorio) y `7cc94c5` (fix organizaciones), sobre `f885f93`. Sin push. Ejecutor de las pruebas y de las consultas: agente principal. Documentación: `documentador-incidesec`, que **no reejecutó** ninguna prueba ni consulta; registra lo comunicado y lo ejecutado según el encargo.

## 1. Estado por parte

| Parte | Estado | Evidencia |
|---|---|---|
| Corrección de la validación de rutas del almacén (`almacen.ps1`) | IMPLEMENTADO y PROBADO (ejecución real) | `probar-almacen.ps1` 19/19 (sección 3) |
| Arranque `lab -SoloVerificar` y `dev -SoloVerificar` | PROBADO (ejecución real) | Sección 4.1 |
| Arranque real de `lab` sin `-Bootstrap` | PROBADO (ejecución real, parada tras la comprobación) | Sección 4.2 |
| Respaldo de `Incidesec_test` (`pg_dump -Fc`) | EJECUTADO y comprobado con `pg_restore --list` y SHA-256 | Sección 6 |
| Restauración de prueba del respaldo | **NO REALIZADA** | Sección 9 |
| Consultas de solo lectura sobre permisos de laboratorio | EJECUTADAS (sesión de solo lectura) | Sección 7.1 |
| O02 (concesión de permisos al ADMIN de laboratorio) | DISEÑADO y PREPARADO; **EXPLAIN** sin ejecutar; **NO EJECUTADO** | Sección 7.2 |
| Pruebas unitarias, integración y frontend tras `7cc94c5` | PROBADO (comunicado por el agente principal; no reejecutado por el documentador) | Sección 8 |
| Login, subida y descarga contra el servidor real | **NO PROBADO** | Sección 9 |
| Pruebas manuales en navegador | **NO EJECUTADAS**; guía en estado PENDIENTE | `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` |

Ninguna parte de este informe está VALIDADA. VALIDADO exige ejecución manual en navegador o criterio académico confirmado; hoy no hay ninguno de los dos.

## 2. Causa del error y corrección

En `backend/scripts/almacen.ps1`, la validación de la ruta absoluta usaba `-notmatch '^[A-Za-z]:\'`. La expresión termina en una barra invertida sin escapar. PowerShell la rechazó en tiempo de ejecución con el mensaje «analizando '^[A-Za-z]:\' - \ no valida al final del patrón» y abortó `.\scripts\iniciar.cmd lab` en el paso «2b. Almacen privado».

- El analizador de sintaxis no lo detecta porque la expresión es una cadena que solo se evalúa al ejecutar.
- La verificación previa había analizado el script y probado la expresión de las carpetas públicas, pero no la de la ruta absoluta.
- Corrección (`7f0796b`): se elimina la expresión. La unidad y el separador se comprueban explícitamente: `C:\...` o `C:/...`. `C:`, `C:carpeta`, rutas relativas y UNC se rechazan.
- Otras expresiones revisadas y consideradas válidas: `iniciar.ps1` línea 116; `iniciar-laboratorio.ps1` línea 111 (`sources|javadoc`) y línea 89 (`\?.*$` y `/Incidesec_test$`); la lista `$publicas` de `almacen.ps1` (`\\(wwwroot|public|public_html|htdocs|www|static|inetpub)(\\|$)`).
- Endurecimientos en el mismo commit: una ruta que es un archivo se rechaza; las carpetas anidadas se rechazan; los directorios de logotipos y evidencias se comparan **antes** de crear nada; la escritura se comprueba con un archivo temporal propio (`.sonda-*`); `-SoloVerificar` no crea nada.
- Decisión registrada: D76.

## 3. Validador `probar-almacen.ps1` (19 casos)

Comando: `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\probar-almacen.ps1` (desde `backend/`). Resultado: **19/19 OK**. El script no arranca el servidor ni toca la base. Crea carpetas solo bajo `%TEMP%\incidesec-prueba-almacen-*` y las borra al terminar. Fecha de ejecución: 2026-11-09 (hora no registrada por el agente principal).

Casos:
1. rutas absolutas válidas, fuera del repositorio y distintas
2. las carpetas se crean
3. la barra normal `C:/...` es válida
4. una ruta inexistente con `-SoloVerificar` no se crea
5. `-SoloVerificar` no crea carpetas (comprobación explícita)
6. ruta relativa rechazada
7. ruta relativa con `..` rechazada
8. `C:logos` (unidad sin separador) rechazada
9. `C:` a secas rechazada
10. ruta UNC rechazada
11. carpeta dentro del repositorio rechazada
12. raíz del repositorio rechazada
13. carpeta pública `wwwroot` rechazada
14. carpeta pública `public` rechazada
15. carpeta pública `inetpub` rechazada
16. nombre parecido a público (`staticfiles`) **no** se rechaza
17. logotipos y evidencias en la misma carpeta rechazados
18. misma carpeta con otra forma (mayúsculas y barra final) rechazada
19. ruta que es un archivo rechazada

Coherencia PowerShell y Java: ambos exigen ruta absoluta, fuera del repositorio git y sin carpetas públicas. Diferencias: la lista de carpetas públicas de Java (`static`, `public`, `webapp`, `www`, `wwwroot`, `htdocs`, `html`, `resources`) no es idéntica a la de PowerShell (`wwwroot`, `public`, `public_html`, `htdocs`, `www`, `static`, `inetpub`). La distinción entre logotipos y evidencias y la prueba de escritura solo las hace el script; el backend valida cada propiedad por separado.

## 4. Arranque

### 4.1 Solo verificación (`-SoloVerificar`)

- `.\scripts\iniciar.cmd lab -SoloVerificar`: configuración sin `local.psd1` (valores por defecto); base `jdbc:postgresql://localhost:5432/Incidesec_test`; usuario `postgres`; puerto 8080; contraseña tomada de `INCIDESEC_TEST_DB_PASSWORD`, ya definida en la sesión (no se imprimió); `INCIDESEC_LOGO_DIR` = `%LOCALAPPDATA%\IncideSec\almacen\logos` y `INCIDESEC_EVIDENCIAS_DIR` = `%LOCALAPPDATA%\IncideSec\almacen\evidencias` (valores por defecto); verificación JDBC `base=Incidesec_test version=18.3 read_only_tx=on`.
- `.\scripts\iniciar.cmd dev -SoloVerificar`: `base=incidesec_dev version=18.3 read_only_tx=on`. La selección de entornos se mantiene.

### 4.2 Arranque real de `lab` (sin `-Bootstrap`)

Comando: `.\scripts\iniciar.cmd lab` (desde `backend/`). Resultado observado:
- Hibernate `ddl-auto=validate` correcto con las entidades nuevas.
- HikariPool conectado a `Incidesec_test` (PostgreSQL 18.3).
- "Tomcat started on port 8080"; "Started BackendApplication in 5.934 seconds".
- `GET /api/auth/me` sin token responde **401** (el servidor responde).
- Sin errores de almacenamiento en el log.
- Al arrancar se crearon las carpetas `logos` y `evidencias` bajo `%LOCALAPPDATA%\IncideSec\almacen`.
- El agente principal detuvo el proceso al terminar; el puerto 8080 quedó libre.
- **No** se probó login ni subida de archivos contra este servidor.
- El arranque real de `dev` no se ejecutó (esa base no debe recibir datos de prueba).

## 5. Herramientas PostgreSQL

- Servicio `postgresql-x64-18` en ejecución. Binarios en `D:\Program Files\bin`: `psql.exe`, `pg_dump.exe`, `pg_restore.exe`, `pg_ctl.exe` (versión 18.3). pgAdmin 4 en `D:\Program Files\pgAdmin 4`.
- No están en el `PATH`. La búsqueda previa en `C:\Program Files\PostgreSQL` no las halló. Corregido en `PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §1.

## 6. Respaldo de `Incidesec_test`

| Dato | Valor |
|---|---|
| Comando | `pg_dump -Fc` sobre `Incidesec_test` (la base se verificó con `SELECT current_database()`) |
| Ruta | `C:\Users\zapan\AppData\Local\IncideSec\respaldos\Incidesec_test_20261109_022051.dump` |
| Ubicación | Fuera del repositorio. El script comprobó que no queda dentro. No está en Git |
| Tamaño | 2 331 817 bytes |
| Inventario | `pg_restore --list` legible: 285 entradas; 34 tablas con datos (`TABLE DATA`); incluye `configuracion_organizacion`, `eventos_auditoria`, `evidencias`, `permisos` y `rol_permisos` |
| SHA-256 | `912DFD9D4463952D947A7EECBCE920BCF87934FF4123238A2354E021C188EDC0` |
| Sobrescritura | No se sobrescribió nada |
| Contraseña | No se imprimió. `PGPASSWORD` existió solo en el proceso |
| Restauración | **No realizada** (sección 9) |

El respaldo contiene datos de laboratorio y hashes de contraseñas. Por eso no se versiona (D77).

## 7. Consultas de permisos y EXPLAIN de O02

### 7.1 Consultas de solo lectura (2026-11-09)

Sesión con `default_transaction_read_only=on`, confirmada. Base `Incidesec_test`.

- Organizaciones `lab-brian-a.example` (2 usuarios, 2 roles) y `lab-brian-b.example` (1 usuario, 1 rol): existen, vigentes y activas. No tienen fila en `configuracion_organizacion`.
- Usuarios activos: `admin@lab-brian-a.example`, `sinpermisos@lab-brian-a.example`, `admin@lab-brian-b.example`.
- Rol ADMIN de cada organización: **13 permisos** (`AUDITORIA_LEER`, `INCIDENTES_ASIGNAR`, `INCIDENTES_CAMBIAR_ESTADO`, `INCIDENTES_CREAR`, `INCIDENTES_EDITAR`, `INCIDENTES_LEER`, `INCIDENTES_SEGUIMIENTO`, `ROLES_ASIGNAR`, `ROLES_GESTIONAR`, `ROLES_LEER`, `USUARIOS_CREAR`, `USUARIOS_EDITAR`, `USUARIOS_LEER`).
- **Faltan 5:** `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR`. Las filas de esos códigos ya existen en el catálogo `permisos` (las sembraron las pruebas de integración).
- Contexto: 2 719 organizaciones en total; 2 623 con dominio `it-*` (residuo de pruebas de integración) y algunas `lab-a-*`/`lab-b-*` de pruebas automáticas. **No se ha limpiado nada.**

### 7.2 O02 (preparado, no ejecutado)

- Archivo: `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql`. Solo filtra `lower(o.dominio) IN ('lab-brian-a.example','lab-brian-b.example')` y el rol ADMIN vigente. No crea organizaciones ni usuarios, no toca contraseñas ni roles de otras organizaciones. Salvaguarda: `current_database() = 'Incidesec_test'`. Transacción única. Idempotente (`ON CONFLICT DO NOTHING`).
- Inserta los 5 códigos en `permisos`, concede los 5 a los dos ADMIN y escribe `eventos_auditoria` con `PERMISOS_CONCEDIDOS_SQL` solo para filas nuevas.
- `EXPLAIN` sin ejecutar en sesión de solo lectura: plan correcto (código de salida de `psql` 0) y afecta a 2 organizaciones.
- Efecto esperado si se ejecuta: 10 filas nuevas en `rol_permisos` (2 roles × 5) y 2 eventos de auditoría. Después, cada ADMIN debe listar 18 permisos.
- Comando preparado (**no ejecutar sin autorización final**): `& 'D:\Program Files\bin\psql.exe' -h localhost -p 5432 -U postgres -d Incidesec_test -X -v ON_ERROR_STOP=1 -f 'backend\sql\organizacion\O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql'`, con `PGPASSWORD` tomado de `INCIDESEC_TEST_DB_PASSWORD` solo en el proceso.
- Después: cerrar sesión y volver a entrar (el perfil de la sesión lleva los permisos) y repetir las consultas de verificación.
- O01 no se ejecutará: O02 cubre su permiso (`ORGANIZACION_CONFIGURAR`), D78.

## 8. Pruebas tras `7cc94c5`

Hallazgos del auditor de backend cerrados en `7cc94c5`:
- **M5:** las dimensiones se leen de la cabecera (`ImageReader.getWidth/getHeight`), deben ser ≤ 2048 y coincidir **antes** de decodificar píxeles.
- **M6:** en WebP las dimensiones de VP8/VP8L se acotan a 2048 y deben coincidir con el lienzo VP8X; los trozos truncados o sin imagen se rechazan.
- **M1:** `spring.servlet.multipart.file-size-threshold=12MB`. Las subidas se mantienen en memoria y no se escriben en el directorio temporal del sistema. Coste: hasta 12 MB de memoria por subida concurrente. Verificado en `application.properties`; el comportamiento en ejecución **no se probó** (POR VERIFICAR).

Cifras comunicadas por el agente principal:
- Unitarias (`mvn -B -ntp test`): **173**, 0 fallos. `LogoSanitizadorTest` tiene 7 casos (antes 5).
- Integración (`mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`): **154**, 0 fallos. `EvidenciasIT` 14; `OrganizacionIT` 15.
- Frontend (`pnpm test`): **135**, sin cambios desde el hito de evidencias.

Aclaraciones:
- El documentador **no** reejecutó estas suites.
- POR VERIFICAR: fecha y hora exactas de la ejecución y el archivo de salida de origen; no hay informe guardado en `docs/pruebas/2026-11-09/` con estas cifras (el informe `INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` recoge 171/154/135 antes del commit `7cc94c5`).
- Las cifras de 171 y 157 del hito anterior se conservan en los documentos como histórico.

## 9. Lo que NO se hizo

- Restauración de prueba del respaldo: no se ejecutó. Procedimiento en `PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §6.5 (solo en base temporal distinta de `Incidesec_test` e `incidesec_dev`).
- O02 (y O01): no ejecutados. Requieren autorización final.
- Login, subida y descarga contra el servidor real: no probados.
- Navegador: ninguna prueba manual. La guía `GUIA_PRUEBA_MANUAL_NAVEGADOR.md` queda en PENDIENTE/BLOQUEADO.
- Postman: la colección tiene 117 peticiones y las carpetas `Organizacion` y `Evidencias`, pero no se ha ejecutado.
- Limpieza de las organizaciones de prueba (`it-*`, `lab-a-*`, `lab-b-*`): no se hizo.
- Restauración de `incidesec_dev`: no aplica (no se tocó).

## 10. Discrepancias y POR VERIFICAR

- Documentos que decían que O02 concedía 3 permisos o dejaba `EVIDENCIAS_*` comentado: corregido. El script real concede 5.
- Documentos que decían que la colección tenía 110 peticiones o no tenía la carpeta `Evidencias`: corregido. El JSON tiene 117 peticiones y esa carpeta.
- Documentos que daban 171 unitarias como cifra vigente: corregido a 173 tras `7cc94c5`.
- Documentos que decían que `psql`/`pg_dump` no estaban instalados: corregido, están en `D:\Program Files\bin`.
- POR VERIFICAR: comportamiento en ejecución del umbral multipart de 12 MB (M1) y de subidas mayores.
- POR VERIFICAR: fecha y hora de las pruebas tras `7cc94c5` y su informe de origen.
- POR VERIFICAR: que el mapeo fila–ID de la matriz (RF-10, RF-15, E08, E09, RNF-03, RNF-05) sea el que el usuario quiere. Los IDs los confirmó el usuario el 2026-11-09; la redacción del documento académico no se ha contrastado.
- POR VERIFICAR: si O01 se aplicó alguna vez en `Incidesec_test`.
- POR VERIFICAR: que el validador PowerShell y el backend Java usen la misma lista de carpetas públicas (no lo son; ver sección 3).
