# SQL preparado (NO ejecutado automáticamente)

Nada de esta carpeta lo ejecuta la aplicación ni las pruebas. Son scripts **preparados** para revisión y aprobación.
El SQL de referencia sigue siendo `docs/IncideSec_Esquema_Completo_34_Tablas.sql` (34 tablas, 394 columnas, 80 FK; no modificado). Desde el 2026-11-09 **`Incidesec_test` tiene 39 tablas, 453 columnas, 92 FK y 118 índices** (V36 aplicada, consulta de solo lectura). **`incidesec_dev` sigue con 34 tablas** (sin V36).

**Estado vigente (2026-11-13):** `Incidesec_test` tiene **47 tablas, 547 columnas, 115 FK, 144 índices y 29 triggers**. V6 y V7 están **APLICADAS** en `Incidesec_test` el 2026-11-13 con `backend/scripts/aplicar-v6-v7.ps1` (una transacción, respaldo verificado). **V3 NO aplicada** (`db/migration/V3__politicas_longitud_minima_15.sql`; decisión Q9). Línea base: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`. Las cifras de 34, 39 y 41 tablas de este README son históricas. `incidesec_dev` sigue en 34 tablas.

Flyway está **preparado pero apagado** (`spring.flyway.enabled=false`; migraciones en `src/main/resources/db/migration`, probadas solo en bases temporales; ninguna base real tiene `flyway_schema_history`): ver `docs/arquitectura/ESTRATEGIA_FLYWAY.md`. Estos V35/V36 se conservan como historial y Flyway no los ve. Desde M8 (2026-11-09) la aplicación marca `usuarios.cambio_password_obligatorio` (columna de V36) al crear un usuario por la API; eso es un cambio de datos de la aplicación, no un script de esta carpeta (D110). Hoy las migraciones se aplican a mano con `backend/scripts/aplicar-sql.ps1` (ensayo con `ROLLBACK` por defecto; `-Aplicar` confirma; respaldo verificado de menos de 60 minutos fuera del repositorio; solo `Incidesec_test`). Decisiones D93 y D94 en `docs/estado/DECISIONES_TECNICAS.md`. V6 y V7 se aplicaron con `backend/scripts/aplicar-v6-v7.ps1` (2026-11-13; D-DB-52), no con `aplicar-sql.ps1`.

| Archivo | Qué hace | Estado |
|---|---|---|
| `propuestas/V6__plataforma_superadmin_PROPUESTA.sql` (y `propuestas/V6__plataforma_superadmin_ROLLBACK.sql`) | Plano de plataforma (SUPERADMIN): 5 tablas (`administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`, `verificaciones_dominio`, `invitaciones_admin`). El nombre `_PROPUESTA` se conserva por trazabilidad | **APLICADA en `Incidesec_test` el 2026-11-13** con `aplicar-v6-v7.ps1` (una transacción con V7; SHA-256 `255731fd…3738`). Tablas vacías; no hay SUPERADMIN creado. El `_ROLLBACK` no debe usarse con datos persistentes (`ESQUEMA_ACADEMICO_1_0.md` §5) |
| `propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql` (y `propuestas/V7__credenciales_salientes_fuente_ROLLBACK.sql`) | Tabla `credenciales_salientes_fuente` (secretos salientes cifrados con AES-256-GCM) | **APLICADA en `Incidesec_test` el 2026-11-13** con `aplicar-v6-v7.ps1` (SHA-256 `aaeeeb19…bb59`). Clave maestra del laboratorio: paso manual pendiente (`ESQUEMA_ACADEMICO_1_0.md` §6) |
| `V35__desafios_verificacion.sql` | Versión provisional de `desafios_verificacion` (segundo factor por correo). Aditiva. | **OBSOLETA: sustituida por V36. Nunca se aplicó** (no aplicar; V36 se detiene si V35 existiera). Se conserva por trazabilidad |
| `V35__desafios_verificacion_ROLLBACK.sql` | Elimina esa tabla (destructiva). | Preparada, **no aplicada** |
| `V36__autenticacion_politicas_mfa.sql` | Politicas de autenticacion por organizacion, historial de contrasenas, factores MFA, desafios y codigos de recuperacion (5 tablas + 2 columnas en `usuarios`; 34 a 39 tablas, 394 a 453 columnas, 80 a 92 FK). **SUSTITUYE a V35** (desafios_verificacion con la forma definitiva). | **APLICADA en Incidesec_test el 2026-11-09** con `scripts/aplicar-sql.ps1` (respaldo verificado + ensayo con ROLLBACK + aserciones); no aplicada en incidesec_dev |
| `V36__autenticacion_politicas_mfa_ROLLBACK.sql` | Reversion destructiva de V36 (solo con tablas vacias). | Preparada, **no ejecutada** |
| `privilegios_minimos_aplicacion.sql` | Trigger contra `TRUNCATE` de la auditoría y rol de aplicación con privilegios mínimos. | Preparado, **no aplicado** |

| `organizacion/O01_permiso_organizacion_configurar_PROPUESTO.sql` | Inserta el permiso `ORGANIZACION_CONFIGURAR` en el catálogo (idempotente), verifica en solo lectura los ADMIN sin el permiso y deja **comentada** la concesión a un ADMIN de una organización concreta. Salvaguarda: aborta si la base no es `Incidesec_test`. Sin cambios de esquema | Preparado, **no ejecutado**; requiere aprobación y respaldo |
| `organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` | Inserta `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` en el catálogo (idempotente) y los concede al rol ADMIN de `lab-brian-a.example` y `lab-brian-b.example`, con auditoría `PERMISOS_CONCEDIDOS_SQL`. Sin cambios de esquema; no activa MFA ni rotación. Aborta si la base no es `Incidesec_test` | **EJECUTADO el 2026-11-09** en `Incidesec_test`, con respaldo verificado `Incidesec_test_20261109_153212.dump` y ensayo previo con `ROLLBACK`. Efecto: +4 filas en `rol_permisos`, +2 en `eventos_auditoria`; ADMIN de A y B de 18 a 20 permisos. Su encabezado dice EJECUTADO. Idempotente. No aplicar en `incidesec_dev` sin aprobación |
| `organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` | Concede `RIESGOS_LEER`, `RIESGOS_EVALUAR` y `ORGANIZACION_CONFIGURAR` solo al rol ADMIN de `lab-brian-a.example` y `lab-brian-b.example` (idempotente, con auditoría `PERMISOS_CONCEDIDOS_SQL`, verificación previa/posterior y ROLLBACK documentado; bloque `EVIDENCIAS_*` comentado). Salvaguarda: aborta si la base no es `Incidesec_test` | **Ejecutado el 2026-11-09** en `Incidesec_test` con respaldo previo y aserciones (procedimiento `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §8). El encabezado del SQL dice EJECUTADO (verificado el 2026-11-09) |
| `riesgos/` (R01–R06) | Carga controlada del modelo de riesgo 5×5, verificaciones de solo lectura, permisos `RIESGOS_*` y propuesta anti-`TRUNCATE` del historial. Ver `riesgos/README.md`. | Preparados, **no ejecutados**; criterios pendientes de aprobación |

## Cómo se aplicó V36 (2026-11-09; referencia, no repetir)

V36 se aplicó en `Incidesec_test` con `backend/scripts/aplicar-sql.ps1`: ensayo con `ROLLBACK`, luego `-Aplicar` con un respaldo `pg_dump -Fc` de menos de 60 minutos fuera del repositorio. El respaldo previo es `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261109_141507.dump` (fuera de Git). La restauración de prueba no se ha hecho. **`incidesec_dev` no se ha tocado**: aplicar V36 allí requiere una aprobación independiente.

Trazabilidad: el archivo original se borró por un error de `aplicar-sql.ps1` tras `-Aplicar` (corregido en `a0487d0`) y se recuperó de la transcripción de la sesión. La comparación semántica con el catálogo real coincide; la identidad byte a byte con lo que ejecutó `psql` no puede demostrarse. Informe: `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_A_POLITICAS_PASSWORD.md`.

Comando (desde `backend/`, PowerShell): `.\scripts\aplicar-sql.ps1 -Archivo V36__autenticacion_politicas_mfa.sql -Respaldo <ruta.dump>` (ensayo) y con `-Aplicar` para confirmar. Requiere `INCIDESEC_TEST_DB_USER` e `INCIDESEC_TEST_DB_PASSWORD` en la sesión.

## Cómo aplicar V35 (OBSOLETO: no aplicar; conservado por trazabilidad)

1. Confirmar la base: `SELECT current_database();` debe devolver exactamente `Incidesec_test`.
2. **Respaldo verificable** antes de tocar nada:
   ```powershell
   pg_dump -h localhost -U <usuario> -Fc -f "respaldo_Incidesec_test_$(Get-Date -Format yyyyMMdd_HHmm).dump" Incidesec_test
   pg_restore --list "respaldo_Incidesec_test_<fecha>.dump" | Select-Object -First 20   # el respaldo debe poder listarse
   ```
3. `psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -f backend/sql/V35__desafios_verificacion.sql`
4. Verificar con `backend/tools/VerificarEsquema.java test` (debe mostrar 35 tablas / 406 columnas) y actualizar esos números en el informe y en `docs/`.
5. (Obsoleto; no seguir.) El MFA ya no usa `INCIDESEC_MFA_ENABLED` ni la bandera `mfa_correo`; el código no la lee. Se activa con `incidesec.seguridad.mfa.correo-disponible` y `totp-disponible` (ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §2.1).
6. Ejecutar las pruebas de integración del flujo completo (están por escribir contra la tabla real: ver `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`, §15).

Aplicar la migración en `incidesec_dev` requiere una aprobación independiente.

## Cómo aplicar O01 (permiso de organización; solo con aprobación y en `Incidesec_test`)

1. `SELECT current_database();` debe devolver exactamente `Incidesec_test`.
2. Respaldo verificable (`pg_dump -Fc` y `pg_restore --list`, como en V35).
3. Revisar el script: la concesión a un ADMIN está comentada y se descomenta **una organización por vez**, sustituyendo el dominio (`lab-brian-a` o `lab-brian-b`, según el caso).
4. Ejecutar `psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -f backend/sql/organizacion/O01_permiso_organizacion_configurar_PROPUESTO.sql`.
5. Verificar que el bloque de solo lectura no devuelve ADMIN sin permiso en la organización objetivo, y que `ORGANIZACION_CONFIGURAR` figura en `permisos`.

Estado: **no ejecutado** (2026-11-09). No aplicar en `incidesec_dev`. Ver D66 y `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md` §13.

## Por qué este cambio es necesario
Un código de un solo uso con caducidad, límite de intentos y de reenvíos necesita estado por desafío. `sesiones` no tiene columnas para ello y `notificaciones` no puede guardar hash, intentos ni uso único. Una variante en memoria se perdería al reiniciar y no sería auditable.
