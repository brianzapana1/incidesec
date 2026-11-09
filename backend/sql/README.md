# SQL preparado (NO ejecutado automáticamente)

Nada de esta carpeta lo ejecuta la aplicación ni las pruebas. Son scripts **preparados** para revisión y aprobación.
El esquema vigente sigue siendo el de `docs/IncideSec_Esquema_Completo_34_Tablas.sql` (34 tablas, 394 columnas, 80 FK).

| Archivo | Qué hace | Estado |
|---|---|---|
| `V35__desafios_verificacion.sql` | Agrega la tabla `desafios_verificacion` (segundo factor por correo). Aditiva. | **OBSOLETA: sustituida por V36** (no aplicar; V36 se detiene si V35 existiera) |
| `V35__desafios_verificacion_ROLLBACK.sql` | Elimina esa tabla (destructiva). | Preparada, **no aplicada** |
| `V36__autenticacion_politicas_mfa.sql` | Politicas de autenticacion por organizacion, historial de contrasenas, factores MFA, desafios y codigos de recuperacion (5 tablas + 2 columnas en `usuarios`; 34 a 39 tablas, 394 a 453 columnas, 80 a 92 FK). **SUSTITUYE a V35** (desafios_verificacion con la forma definitiva). | **APLICADA en Incidesec_test el 2026-11-09** con `scripts/aplicar-sql.ps1` (respaldo verificado + ensayo con ROLLBACK + aserciones); no aplicada en incidesec_dev |
| `V36__autenticacion_politicas_mfa_ROLLBACK.sql` | Reversion destructiva de V36 (solo con tablas vacias). | Preparada, **no ejecutada** |
| `privilegios_minimos_aplicacion.sql` | Trigger contra `TRUNCATE` de la auditoría y rol de aplicación con privilegios mínimos. | Preparado, **no aplicado** |

| `organizacion/O01_permiso_organizacion_configurar_PROPUESTO.sql` | Inserta el permiso `ORGANIZACION_CONFIGURAR` en el catálogo (idempotente), verifica en solo lectura los ADMIN sin el permiso y deja **comentada** la concesión a un ADMIN de una organización concreta. Salvaguarda: aborta si la base no es `Incidesec_test`. Sin cambios de esquema | Preparado, **no ejecutado**; requiere aprobación y respaldo |
| `organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` | Concede `RIESGOS_LEER`, `RIESGOS_EVALUAR` y `ORGANIZACION_CONFIGURAR` solo al rol ADMIN de `lab-brian-a.example` y `lab-brian-b.example` (idempotente, con auditoría `PERMISOS_CONCEDIDOS_SQL`, verificación previa/posterior y ROLLBACK documentado; bloque `EVIDENCIAS_*` comentado). Salvaguarda: aborta si la base no es `Incidesec_test` | Preparado, **no ejecutado**; requiere autorización y respaldo |
| `riesgos/` (R01–R06) | Carga controlada del modelo de riesgo 5×5, verificaciones de solo lectura, permisos `RIESGOS_*` y propuesta anti-`TRUNCATE` del historial. Ver `riesgos/README.md`. | Preparados, **no ejecutados**; criterios pendientes de aprobación |

## Cómo aplicar V35 (solo con aprobación y solo en `Incidesec_test`)

1. Confirmar la base: `SELECT current_database();` debe devolver exactamente `Incidesec_test`.
2. **Respaldo verificable** antes de tocar nada:
   ```powershell
   pg_dump -h localhost -U <usuario> -Fc -f "respaldo_Incidesec_test_$(Get-Date -Format yyyyMMdd_HHmm).dump" Incidesec_test
   pg_restore --list "respaldo_Incidesec_test_<fecha>.dump" | Select-Object -First 20   # el respaldo debe poder listarse
   ```
3. `psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -f backend/sql/V35__desafios_verificacion.sql`
4. Verificar con `backend/tools/VerificarEsquema.java test` (debe mostrar 35 tablas / 406 columnas) y actualizar esos números en el informe y en `docs/`.
5. Para activar el MFA: `INCIDESEC_MFA_ENABLED=true`, `INCIDESEC_MFA_SECRET` (Base64 ≥ 32 bytes) y SMTP saliente (`SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`…); activar la bandera por organización con
   `UPDATE configuracion_organizacion SET preferencias = preferencias || '{"mfa_correo": true}'` (o `INSERT` si la fila no existe).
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
