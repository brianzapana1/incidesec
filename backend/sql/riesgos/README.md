# SQL del módulo de riesgos (PREPARADO, NO EJECUTADO)

Nada de esta carpeta lo ejecuta la aplicación ni las pruebas. No crea tablas: usa `modelos_riesgo`, `matriz_riesgo_celdas` y `evaluaciones_riesgo` del esquema vigente. **Los criterios y umbrales son una propuesta** (`docs/academico/PROPUESTA_MODELO_RIESGO.md`) y no deben cargarse hasta su aprobación explícita. Los scripts no se probaron contra PostgreSQL (no estaba `psql` en el equipo de trabajo); revisar la sintaxis en el primer uso, sobre `Incidesec_test`.

| Archivo | Efecto | Escribe |
|---|---|---|
| `R01_cargar_modelo_riesgo_v1_PROPUESTO.sql` | Inserta el modelo `RIESGO_5X5` v1 y sus 25 celdas, **sin activarlo** | Sí (INSERT) |
| `R02_activar_modelo_riesgo.sql` | Activa una versión y desactiva las demás del mismo código | Sí (UPDATE `vigente`) |
| `R03_verificar_modelo_riesgo_SOLO_LECTURA.sql` | Comprobaciones de integridad (25 celdas, R = P×I, monotonía, vigentes, evaluaciones) | No |
| `R04_retirar_modelo_no_usado.sql` | Elimina una versión **no vigente, sin evaluaciones y que no sea el modelo predeterminado** | Sí (DELETE acotado) |
| `R05_verificar_permisos_riesgos_SOLO_LECTURA.sql` | Estado de `RIESGOS_*` por organización | No |
| `R06_proteger_evaluaciones_truncate_PROPUESTA.sql` | Trigger `BEFORE TRUNCATE` sobre `evaluaciones_riesgo` | Sí (DDL, requiere aprobación) |

Todos los que escriben abortan si `current_database()` no es exactamente `Incidesec_test` y usan una sola transacción.

## A. Procedimiento de carga del modelo (tras la aprobación)
1. Confirmar la aprobación escrita de criterios y umbrales y, si cambiaron, ajustar R01.
2. Respaldo verificable de `Incidesec_test` (ver `backend/sql/README.md`, paso 2).
3. Por **cada** organización de laboratorio (UUID desde `SELECT id, dominio FROM organizaciones;`):
   ```powershell
   psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -v org_id=<UUID> -f backend/sql/riesgos/R01_cargar_modelo_riesgo_v1_PROPUESTO.sql
   psql -h localhost -U <usuario> -d Incidesec_test -v org_id=<UUID> -f backend/sql/riesgos/R03_verificar_modelo_riesgo_SOLO_LECTURA.sql
   ```
   Esperado en R03: 25 celdas / 25 combinaciones, 0 filas en las comprobaciones 3 y 5, distribución 8/7/7/3, ninguna versión vigente todavía.
4. Activar solo cuando R03 sea correcto:
   ```powershell
   psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -v org_id=<UUID> -v version=1 -f backend/sql/riesgos/R02_activar_modelo_riesgo.sql
   ```
5. Repetir R03 (debe mostrar la versión 1 como vigente) y llamar a `GET /api/riesgos/matriz` (25 celdas).
6. Una versión nueva (v2) se carga con un script análogo (`version_modelo = 2`), se verifica y se activa; **la v1 no se edita ni se borra** si tiene evaluaciones.
7. Marcar el modelo como cargado en `ESTADO_ACTUAL.md` con fecha y organizaciones.

Garantías de integridad que ya impone el esquema: `UNIQUE (organizacion_id, codigo, version_modelo)`, índice único parcial de un solo vigente por código, `PRIMARY KEY (modelo_id, probabilidad, impacto)`, `CHECK (valor = probabilidad × impacto)`, `CHECK` de nivel y prioridad, FK `RESTRICT` y FK compuesta de las evaluaciones a la celda de su modelo. R01 añade la comprobación de 25 celdas y el modelo sin activar dentro de la transacción.

## B. Procedimiento de asignación de permisos `RIESGOS_LEER` / `RIESGOS_EVALUAR`
Cómo funciona el bootstrap (`BootstrapService`, comprobado en el código): es **idempotente**. Inserta en `permisos` solo los códigos del catálogo que faltan (por eso agrega `RIESGOS_*`), reutiliza la organización por UUID o dominio, no crea el rol `ADMIN` si ya existe y le asigna **todos** los permisos con `INSERT … ON CONFLICT DO NOTHING`; el usuario administrador existente no se modifica salvo que recupere el rol `ADMIN` si la organización quedó sin administradores activos. Solo corre si `current_database()` es `Incidesec_test`.

Para actualizar **únicamente organizaciones ya existentes** sin duplicar organizaciones, roles ni usuarios:
1. Ejecutar `R05_verificar_permisos_riesgos_SOLO_LECTURA.sql`: la consulta 3 lista las organizaciones cuyo `ADMIN` aún no tiene `RIESGOS_*`.
2. **Con autorización explícita**, desde `backend/`: `.\scripts\iniciar.cmd lab -Bootstrap`. Ese script (`iniciar-laboratorio.ps1`) ya está fijado a las dos organizaciones de laboratorio `lab-a.example` y `lab-b.example` (administradores `admin@lab-a.example` y `admin@lab-b.example`) y al usuario `sinpermisos@lab-a.example`: reutiliza las organizaciones por dominio, el rol `ADMIN` y los administradores existentes (no los modifica ni los duplica) y trata el 409 del usuario sin permisos como "ya existe". Pide tres contraseñas ocultas (o usa `LAB_ADMIN_A_PASSWORD`, `LAB_ADMIN_B_PASSWORD`, `LAB_SINPERMISOS_PASSWORD`); con usuarios ya existentes esas contraseñas solo se validan y **no cambian** las de la base. Las organizaciones de prueba automática (`it-*.example`) no se actualizan: no hace falta. El arranque final apaga el bootstrap. *Verificado por lectura del código; el bootstrap no se ejecutó en esta sesión.*
3. Repetir R05: cada `ADMIN` debe mostrar `permisos_riesgos = 2`.
4. Los usuarios que no son `ADMIN` reciben `RIESGOS_*` asignando los permisos a su rol con `PUT /api/admin/roles/{id}/permisos` por un usuario con `ROLES_GESTIONAR`.
5. Los tokens ya emitidos recargan los permisos en cada petición (la sesión se revalida en BD): no hace falta cerrar sesión.

`incidesec_dev` **no se toca**: el bootstrap lo rechaza por diseño. Habilitarlo allí exigiría una aprobación y un procedimiento aparte.
