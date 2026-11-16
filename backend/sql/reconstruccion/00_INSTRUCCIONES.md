# Reconstrucción de IncideSec desde cero

> **Vigente desde el 2026-11-16:** `docs/arquitectura/GUIA_BASE_DATOS_RECONSTRUCCION.md` y `backend/scripts/reconstruir-bd.ps1` (VERIFICADO en base desechable). El orden es: SQL de 47 tablas → `backend/sql/propuestas/V8__control_gateway_correo.sql` (48 tablas) → `01_DATOS_MAESTROS.sql` (36 permisos) → bootstrap. Lo que sigue queda como historial; las cifras de 47 tablas corresponden a antes de V8.

Estado: **PREPARADO, NO EJECUTADO** (revisado el 2026-11-15). [HISTÓRICO] Cada paso que escribe en PostgreSQL requiere autorización del responsable. No se ejecuta nada sobre `Incidesec_test` ni `incidesec_dev`.

Las cuatro capas se mantienen separadas:

| Capa | Qué contiene | Dónde está | Estado |
|---|---|---|---|
| 1. Esquema | 47 tablas, sin datos | `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` | Verificado por ejecución el 2026-11-13 en base temporal. El 2026-11-14 se corrigió el `BEGIN;` (estaba dentro de un comentario); **esa corrección no se ha vuelto a ejecutar**. Revisión estática del 2026-11-15: `BEGIN;` y `COMMIT;` reales, sin claves foráneas hacia tablas posteriores, funciones antes de sus triggers, sin extensiones (requiere PostgreSQL 13 o posterior por `gen_random_uuid()`) |
| 2. Configuración inicial | Organización, catálogo de permisos, rol ADMIN y primer administrador | Bootstrap de la aplicación (`INCIDESEC_BOOTSTRAP_*`, `BootstrapService`) | Implementado y probado; sin contraseñas por defecto |
| 3. Datos maestros | Categorías de incidente por organización | `02_DATOS_INICIALES_PROPUESTO.sql` | Preparado; la taxonomía está pendiente de aprobación (H-07) |
| 4. Datos DEMO | Incidentes y señales ficticios | No existe | Pendiente; debe ir en un script aparte y nunca mezclarse con datos reales |

El esquema no inserta ningún dato. No se creó un `01_ESQUEMA_COMPLETO.sql`: duplicaría el archivo de la capa 1.

En este equipo `psql` no está en el PATH: se usa `D:\Program Files\bin\psql.exe`. Los ejemplos suponen PowerShell en la raíz del repositorio y la contraseña en `$env:PGPASSWORD` solo durante la sesión.

```powershell
$psql = 'D:\Program Files\bin\psql.exe'
```

## A. Ensayo del esquema (base temporal; no llega al bootstrap)

Sirve para reverificar el SQL de la capa 1. El bootstrap **no** corre en esta base: `BootstrapRunner` solo acepta `Incidesec_test` o `incidesec_staging`.

1. Crear la base y anotar su OID (se usa para no eliminar otra por error):
   ```powershell
   $base = 'incidesec_reconstruccion_AAAAMMDD'
   & $psql -X -h localhost -U postgres -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE $base"
   $oid = (& $psql -X -A -t -h localhost -U postgres -d postgres -c "SELECT oid FROM pg_database WHERE datname = '$base'").Trim()
   ```
2. Esquema. El script se niega a correr en `Incidesec_test`, en `incidesec_dev` o en una base cuyo esquema `public` tenga tablas:
   ```powershell
   & $psql -X -h localhost -U postgres -d $base -v ON_ERROR_STOP=1 -f docs\sql\IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql
   ```
   Debe terminar con el aviso `IncideSec Esquema Academico 1.0 validado: 47 tablas, 547 columnas, 115 FK, 144 indices, 29 triggers`. Si falla, la transacción se revierte entera.
3. Comparar el catálogo con el de `Incidesec_test` (solo lectura en ambas):
   ```powershell
   & $psql -X -A -t -h localhost -U postgres -d $base -f backend\sql\flyway\extraer_catalogo_SOLO_LECTURA.sql > $env:TEMP\catalogo_nuevo.txt
   & $psql -X -A -t -h localhost -U postgres -d Incidesec_test -f backend\sql\flyway\extraer_catalogo_SOLO_LECTURA.sql > $env:TEMP\catalogo_test.txt
   Compare-Object (Get-Content $env:TEMP\catalogo_nuevo.txt) (Get-Content $env:TEMP\catalogo_test.txt)
   ```
   Diferencia esperada: las 6 líneas de V3 (`longitud_minima` 15, sin aplicar en `Incidesec_test`; pendiente P-BD-13). Cualquier otra diferencia es un hallazgo.
4. Eliminar la base de ensayo solo si su OID es el anotado:
   ```powershell
   if ((& $psql -X -A -t -h localhost -U postgres -d postgres -c "SELECT oid FROM pg_database WHERE datname = '$base'").Trim() -eq $oid) {
       & $psql -X -h localhost -U postgres -d postgres -c "DROP DATABASE $base"
   }
   ```

## B. Instalación nueva completa

1. Crear la base con el nombre **`incidesec_staging`**: es el único nombre de base nueva que acepta el bootstrap (D-DEP-01). Para otro nombre hay que cambiar la guarda de `BootstrapRunner`, y eso requiere una decisión; no se cambió.
2. Esquema y comparación de catálogo: pasos A.2 y A.3 con `$base = 'incidesec_staging'`.
3. Configuración inicial: arrancar la aplicación una vez con el perfil `staging` y las variables `INCIDESEC_BOOTSTRAP_*` (lista en `backend/README.md` §3). Crea el catálogo de permisos, el rol ADMIN, la organización y el primer administrador. Apagar el bootstrap en el siguiente arranque.
4. Datos maestros, una vez por organización (cuando la taxonomía esté aprobada):
   ```powershell
   & $psql -X -h localhost -U postgres -d incidesec_staging -v ON_ERROR_STOP=1 -v org_id=<UUID> -f backend\sql\reconstruccion\02_DATOS_INICIALES_PROPUESTO.sql
   ```
5. Modelo de riesgo, cuando los umbrales estén aprobados (H-02): `backend/sql/riesgos/R01` y `R02`. Ambos solo aceptan `Incidesec_test` (lo comprueban al inicio): para `incidesec_staging` hay que revisar esa guarda antes.
6. Arrancar el JAR contra la base y ejecutar `backend\scripts\probar-arranque.ps1`.

## Cuentas y contraseñas

Ningún script contiene contraseñas.

- **Primer administrador de una organización.** Nace del bootstrap con la contraseña que el operador define en la sesión. El bootstrap **no** marca el cambio obligatorio de contraseña (`BootstrapService` no llama a `setCambioPasswordObligatorio`): quien define la contraseña debe ser la persona que usará la cuenta, o debe cambiarla en el primer acceso. Exigir el cambio en el bootstrap es una decisión pendiente (afecta al arranque del laboratorio y a las pruebas E2E).
- **Usuarios siguientes.** Los crea un administrador desde la interfaz; nacen con cambio obligatorio de contraseña.
- **SUPERADMIN (plano de plataforma, apagado por defecto).** Solo nace si se cumplen todas: `incidesec.plataforma.habilitada=true`, `INCIDESEC_PLATAFORMA_BOOTSTRAP=true`, correo válido, contraseña que cumple la política, TOTP disponible y **ningún** administrador de plataforma existente. Queda `PENDIENTE_MFA` y tiene 60 minutos para inscribir TOTP y cambiar la contraseña. No existe ninguna cuenta SUPERADMIN real y crearla requiere autorización (H-04).
  - **Apagar `INCIDESEC_PLATAFORMA_BOOTSTRAP` y borrar `INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD` de la sesión en cuanto la cuenta quede ACTIVA.** Mientras sigan definidas y la cuenta no esté activa, cada reinicio reabre la ventana de 60 minutos y reemplaza la contraseña pendiente.
- **Recuperación.** La de una cuenta de organización la hace otro administrador (restablecer MFA y exigir cambio de contraseña).
- **Organizaciones y usuarios DEMO.** No hay script. Los datos de prueba viven solo en `Incidesec_test` (organizaciones `it-*` de las pruebas y la organización del laboratorio).

## Lo que este procedimiento no hace

No restaura datos: para eso se usa un respaldo (`pg_dump -Fc`). No adopta Flyway. No crea datos DEMO.
