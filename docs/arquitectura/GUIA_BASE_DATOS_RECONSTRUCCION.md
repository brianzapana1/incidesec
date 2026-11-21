# Guía de base de datos: instalación desde cero, datos maestros, primer acceso y recuperación

Fecha: 2026-11-16. Estado: **VERIFICADA por ejecución** en una base desechable (`incidesec_recon_kmazeurr`, informe `docs/pruebas/2026-11-16/reconstruccion/INFORME_incidesec_recon_kmazeurr.txt`). Lo que no se ejecutó está marcado NO EJECUTADO.

## 1. Fuente de verdad del esquema

| Capa | Archivo | Qué es |
|---|---|---|
| Esquema base (47 tablas, Esquema Académico 1.0) | `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` | V1 + V4 + V5 + V6 + V7 en una transacción. Solo para una base nueva y vacía (se niega en `Incidesec_test` e `incidesec_dev`) |
| Migración V8 (48 tablas) | `backend/sql/propuestas/V8__control_gateway_correo.sql` (+ `_ROLLBACK.sql`) | H-13 y H-14: `credenciales_fuente.ambito`, tabla `ordenes_correo`, 5 permisos. Aditiva, con pre y poscondiciones |
| Datos maestros | `backend/sql/reconstruccion/01_DATOS_MAESTROS.sql` | Catálogo global de 36 permisos (V9 añade `CORREO_LIBERAR_DIRECTO`: 37 tras V9). Repetible. Sin cuentas ni secretos |
| Datos iniciales por organización | `backend/sql/reconstruccion/02_DATOS_INICIALES_PROPUESTO.sql` | Categorías de incidente (taxonomía pendiente, H-07) |
| Modelo de riesgo 5×5 | `backend/sql/riesgos/R01`, `R02` | Umbrales pendientes de aprobación (H-02) |

**Flyway no es hoy la fuente ejecutable.** Está preparado y apagado (`spring.flyway.enabled=false`); `db/migration` solo tiene V1 a V3 y ninguna base tiene `flyway_schema_history`. Las versiones V4 a V8 viven en `backend/sql/propuestas/` y se aplican con `backend/scripts/aplicar-sql.ps1` (respaldo verificado, ensayo con ROLLBACK, `-Aplicar`). Adoptar Flyway es una decisión aparte (`docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md`). El SQL de 47 tablas no contradice las versiones: es su consolidación hasta V7, y V8 se aplica encima sin tocarlo.

## 2. Catálogo verificado

| Base | Tablas | Columnas | FK | Índices | Triggers | Funciones |
|---|---|---|---|---|---|---|
| Instalación nueva (SQL 47 + V8), 2026-11-16 | **48** | **566** | **121** | **150** | **30** | **11** |
| `Incidesec_test` tras aplicar V8, 2026-11-16 | 48 | 566 | 121 | 150 | 30 | 11 |
| Reconstrucción desde cero con V9, 2026-11-18 (`reconstruir-bd.ps1 -SinJar`) | 48 | 569 | 121 | 150 | 31 | 12 |
| `incidesec_dev` | 34 (sin cambios; no se toca) | | | | | |

Diferencias de catálogo entre una instalación nueva y `Incidesec_test` (26 líneas de `extraer_catalogo_SOLO_LECTURA.sql`), ninguna de lógica:

- 16: orden de columnas de `usuarios` (en `Incidesec_test` se añadieron con `ALTER TABLE`).
- 6: V3 sin aplicar en `Incidesec_test` (`longitud_minima` 15, su CHECK y el valor por defecto 30 de `rotacion_intervalo_valor`; P-BD-13).
- 4: comentarios dentro de `fn_proteger_credencial_saliente` y `fn_validar_credencial_saliente` (cuerpo idéntico sin comentarios ni espacios).

### Estructuras nuevas de V8

| Estructura | Responsabilidad | Por qué |
|---|---|---|
| `credenciales_fuente.ambito` (`INGESTA`, `POLITICAS`, `ORDENES`) | Cada clave del gateway sirve para una sola función | H-14: la clave que envía eventos no debe poder confirmar políticas ni órdenes. Se reutiliza la tabla V4 (hash, rotación, revocación, vencimiento) en lugar de otra tabla |
| `ordenes_correo` | Una orden de retener o liberar **un** mensaje: quién la pidió, quién la aprobó, qué credencial del gateway la tomó, resultado y fechas | H-13. No existía nada que modelara una orden con aprobación. El historial va a `eventos_auditoria` (no se duplicó la auditoría) |
| `ux_ordenes_correo_abierta` | A lo sumo una orden abierta del mismo tipo por mensaje | Doble orden y doble ejecución |
| CHECK `decidida_por <> solicitada_por` | Cuatro ojos en la liberación | Lo impone la base aunque se salte el servicio |
| `trg_proteger_ordenes_correo` | Prohíbe borrar órdenes | Trazabilidad |

Correspondencia Java: `integraciones/repositorio/OrdenCorreoRepositorio` (JDBC, sin entidad JPA), `CredencialFuenteRepositorio` (`ambito`), `integraciones/servicio/OrdenCorreoService`, `CredencialFuenteService`, `seguridad/Permisos`.

## 3. Requisitos

- PostgreSQL 13 o posterior (`gen_random_uuid()` sin extensiones). Verificado con 18.3.
- Java 21, Maven, `psql` (en este equipo `D:\Program Files\bin\psql.exe`).
- Bases: `incidesec_dev` (desarrollo, **no se escribe**), `Incidesec_test` (pruebas y laboratorio; mayúscula inicial), `incidesec_staging` (staging privado), `incidesec_recon_xxxxxxxx` (desechable de la prueba de reconstrucción).
- Variables (solo en la sesión, nunca en archivos versionados): `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER`, `INCIDESEC_TEST_DB_PASSWORD` (cargadas por `backend\scripts\entorno-pruebas.ps1` desde DPAPI); para la aplicación `INCIDESEC_DB_URL`, `INCIDESEC_DB_USER`, `INCIDESEC_DB_PASSWORD`; para el bootstrap `INCIDESEC_BOOTSTRAP_*` y `INCIDESEC_PLATAFORMA_BOOTSTRAP*`.

## 4. Prueba automática de reconstrucción (recomendada)

```powershell
cd backend
. .\scripts\entorno-pruebas.ps1
mvn -B -ntp "-Dincidesec.build.dir=$env:LOCALAPPDATA\IncideSec\build-aislado" -DskipTests package
.\scripts\reconstruir-bd.ps1            # -Conservar para no borrar la base; -SinJar para omitir el arranque
```

Hace todo lo de las secciones 5 a 8 en una base nueva `incidesec_recon_<8 aleatorios>` y la borra al final solo si su OID coincide. Las contraseñas de los administradores de prueba se generan al azar en memoria, no se imprimen y desaparecen con la base. El informe (sin secretos) queda en `%LOCALAPPDATA%\IncideSec\reconstruccion\`.

Resultado del 2026-11-16: **RECONSTRUCCIÓN VERIFICADA** (esquema, V8, datos maestros dos veces, catálogo 48/566/121/150/30/11, 36 permisos, ninguna cuenta antes del bootstrap, `PlataformaBdTemporalIT` 6/6, JAR real con login 200, 36 permisos en `/api/auth/me`, 401 con contraseña errónea, aislamiento entre dos organizaciones, bootstrap repetido sin cambiar la contraseña ni duplicar al administrador).

## 5. Instalación manual paso a paso

1. Crear la base vacía y anotar su OID:
   ```powershell
   $psql = 'D:\Program Files\bin\psql.exe'; $base = 'incidesec_staging'
   & $psql -h localhost -U postgres -d postgres -c "CREATE DATABASE $base"
   ```
2. Esquema 47: `& $psql -h localhost -U postgres -d $base -v ON_ERROR_STOP=1 -f docs\sql\IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` → aviso `47 tablas, 547 columnas, 115 FK, 144 indices, 29 triggers`.
3. V8: `-f backend\sql\propuestas\V8__control_gateway_correo.sql` → aviso `V8 aplicada: 48 tablas`.
4. Datos maestros: `-f backend\sql\reconstruccion\01_DATOS_MAESTROS.sql` → `36 permisos`.
5. Integridad: catálogo con la consulta de `reconstruir-bd.ps1` (`$CATALOGO`) o `backend\sql\flyway\extraer_catalogo_SOLO_LECTURA.sql`.

## 6. Primer SUPERADMIN (plano de plataforma)

Mecanismo existente, sin cuentas por defecto (`plataforma/servicio/PlataformaService`). Solo nace si se cumplen todas: `INCIDESEC_PLATAFORMA_HABILITADA=true`, `INCIDESEC_PLATAFORMA_BOOTSTRAP=true`, `INCIDESEC_PLATAFORMA_BOOTSTRAP_CORREO` válido, `INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD` que cumple la política (se define en la sesión, nunca en archivos), TOTP disponible (`INCIDESEC_MFA_SECRET`/`INCIDESEC_MFA_TOTP_KEY`) y **ningún** administrador de plataforma existente.

1. Arrancar una vez con esas variables. La cuenta queda `PENDIENTE_MFA` con una ventana de 60 minutos.
2. En `/plataforma`: iniciar sesión con la contraseña temporal, inscribir TOTP (aplicación autenticadora), confirmar con un código y cambiar la contraseña. El hash lo genera la aplicación (BCrypt, `PasswordEncoder`); nunca se escribe a mano.
3. **Retirar** `INCIDESEC_PLATAFORMA_BOOTSTRAP` y `INCIDESEC_PLATAFORMA_BOOTSTRAP_PASSWORD` de la sesión. Mientras sigan definidas y la cuenta no esté activa, cada reinicio reabre la ventana y reemplaza la contraseña pendiente (S2). Con un SUPERADMIN ACTIVO el bootstrap ya no hace nada.

Verificado en la base desechable por `PlataformaBdTemporalIT` (servicios reales; cifrado y limitador dobles). La cuenta SUPERADMIN real del laboratorio **no existe** (H-04).

## 7. Organización y su administrador

Dos caminos existentes; ninguno inserta contraseñas por SQL.

- **Con SUPERADMIN (recomendado para instalaciones reales):** `/plataforma` → alta de organización (nombre y dominio) → invitación al administrador (correo con enlace de un solo uso; en laboratorio, Mailpit) → la persona abre `/activar`, define su contraseña e inscribe MFA si la política lo exige → inicia sesión. El rol ADMIN nace con el catálogo completo (36 permisos). Verificación de dominio: la tabla `verificaciones_dominio` existe pero **no tiene código** (P-BD-12): el dominio se registra, no se verifica.
- **Bootstrap de organización (laboratorio y staging):** `INCIDESEC_BOOTSTRAP_ENABLED=true`, `INCIDESEC_BOOTSTRAP_ORG_DOMINIO`, `_ORG_NOMBRE`, `_ADMIN_CORREO`, `_ADMIN_PASSWORD` en un arranque aparte; después `INCIDESEC_BOOTSTRAP_ENABLED=false`. Solo corre en `Incidesec_test`, `incidesec_staging` o `incidesec_recon_xxxxxxxx`. Es idempotente: un administrador existente no cambia de contraseña (verificado por HTTP).

Comprobaciones: `GET /api/auth/me` muestra organización y permisos; `GET /api/admin/usuarios` solo devuelve usuarios de la propia organización (verificado por HTTP con dos organizaciones).

## 8. MFA

- TOTP y OTP por correo se activan por política de la organización (`/seguridad`) y requieren `INCIDESEC_MFA_SECRET` (y SMTP para el correo). `GuardiaTotpLaboratorio` limita el TOTP de laboratorio al perfil `test`.
- Probado: `MfaFuncionalIT` (Incidesec_test) y la inscripción TOTP del SUPERADMIN en `PlataformaBdTemporalIT` (base desechable).
- **NO EJECUTADO** en la base desechable por HTTP: el JAR corre allí sin el perfil `test` y sin claves MFA de laboratorio.

## 9. Usuarios de demostración

No hay script de usuarios demo ni cuentas públicas. En laboratorio se crean con `backend\scripts\iniciar.cmd lab -Bootstrap` sobre `Incidesec_test` (contraseñas pedidas de forma oculta, nunca guardadas) y se desactivan desde Usuarios. En producción el bootstrap está apagado por defecto.

## 10. Recuperación

- Respaldo: `pg_dump -Fc` fuera del repositorio y de OneDrive (`%LOCALAPPDATA%\IncideSec\respaldos\`), con SHA-256 y `pg_restore --list`.
- Restauración: base nueva + `pg_restore`. Los `_ROLLBACK.sql` solo valen con las tablas nuevas vacías.
- Respaldo previo a V8 en `Incidesec_test`: `Incidesec_test_20261116_040952_antes_V8.dump` (SHA-256 `A01A50102EBA…1D9A`).

## 11. Errores habituales

| Síntoma | Causa | Qué hacer |
|---|---|---|
| `INCIDESEC: instalacion bloqueada` | El SQL de 47 tablas se lanzó en una base existente | Usar una base nueva y vacía |
| `V8: se esperaban 47 tablas` | V8 antes del esquema, o dos veces | Aplicar en orden; V8 una sola vez |
| `Bootstrap abortado: la base efectiva es ...` | Nombre de base no permitido | `Incidesec_test`, `incidesec_staging` o `incidesec_recon_xxxxxxxx` |
| Login 403 `ORIGEN_NO_PERMITIDO` | Falta `Origin` permitido (`INCIDESEC_CORS_ORIGINS`) | Mismo origen que el frontend |
| `Unable to rename ... .jar.original` | Un servidor usa el JAR de `target\` | Build aislado (`-Dincidesec.build.dir`) o detener el servidor; los scripts ya arrancan desde una copia |
