> **ARCHIVADO el 2026-11-16 (histórico).** Se adoptó la estrategia C en vez de este procedimiento; vigente: docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md y docs/pruebas/2026-11-10/INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md. Índice: `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`.

# Procedimiento preparado: aplicar V4 (credenciales_fuente) a Incidesec_test y adoptar Flyway

Estado: **PREPARADO, NO EJECUTADO** sobre `Incidesec_test` ni `incidesec_dev`.

**Orden con V5 (2026-11-10):** la propuesta V5 de `agentes_wazuh` (`backend/sql/propuestas/V5__agentes_wazuh.sql`, NO APLICADA) no depende de V4. El orden previsto de versiones es V4 y después V5. Si Flyway se adopta y V5 se aplica antes que V4, Flyway puede rechazar la V4 posterior por estar fuera de orden (POR VERIFICAR). Ver `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` §11. Fecha de preparación: 2026-11-09. Todo lo que dice "probado" se probó **solo en bases temporales `incidesec_fw_it_*`** (ya eliminadas). Nada de lo siguiente se ejecuta sin autorización explícita del usuario (lista en §10).

## 1. Hechos comprobados por SELECT de solo lectura en Incidesec_test (2026-11-09)

| Comprobación | Resultado |
|---|---|
| Servidor | PostgreSQL 18.3; el usuario de conexión es `postgres` (superusuario). **No existe el rol `incidesec_app`** (único rol no `pg_*`: `postgres`) |
| `flyway_schema_history` | **No existe** |
| `credenciales_fuente` | **No existe** |
| Conteos (tablas/columnas/FK/índices/triggers de usuario) | **39 / 453 / 92 / 118 / 21** (idéntico a lo descrito en `ESTRATEGIA_FLYWAY.md`); 6 funciones, 1 extensión (`plpgsql`; `gen_random_uuid()` es nativa), 0 vistas, 0 secuencias |
| Triggers V2 ya presentes | `trg_proteger_historial_contrasenas` y `trg_politicas_autenticacion_updated`: sí (V2 será no-op) |
| CHECK `longitud_minima` | `12..128`, default 12; `rotacion_intervalo_valor` default 90 (V3 los cambiará) |
| `politicas_autenticacion` | **~490 filas, de las cuales ~405 tienen `longitud_minima` < 15** (401 con 12, 4 con 14 en la última lectura). **V3 las eleva a 15 con un `UPDATE`** (y dispara `trg_politicas_autenticacion_updated`). Las cifras varían: otras pruebas escriben a la vez en esa base |
| Destinos de las FK de V4 | `organizaciones_pkey (id)`; `uq_usuarios_organizacion_id UNIQUE (organizacion_id, id)`; `uq_fuentes_integracion_tenant_id UNIQUE (organizacion_id, id)`: todos existen con esa forma |
| Tamaño de la base | 55 088 831 bytes (~53 MB); `eventos_auditoria` ~27 700 filas; `rol_permisos` ~57 500; `sesiones` ~10 200 |

Advertencia: `Incidesec_test` recibe escrituras de las pruebas de integración mientras se prepara esto (los contadores subieron entre dos lecturas). **Antes de ejecutar, detener backend y pruebas.**

## 2. Análisis de opciones para registrar V4 en Flyway

El SQL de V4 (`backend/sql/propuestas/V4__credenciales_fuente.sql`, SHA-256 `acfd496826239f93520140e70c2b68606ba4e435104b48e3564660919a47dca2`) **no** está en `db/migration`. Se probaron tres caminos en bases temporales que emulan el estado real (clon con V1+V2+V3, historial borrado, CHECK 12..128, defaults 12/90, mismos conteos 39/453/92/118/21 y 21 triggers; igual que hace `FlywayMigracionesIT`):

| Opción | Qué hace | Resultado probado | Riesgos |
|---|---|---|---|
| **A. baseline 1 + migrate (V2, V3, V4)** con V4 movida a `db/migration` | Registra V1 como aplicada sin ejecutarla; Flyway ejecuta V2 (no-op), V3 y V4 | Historial: `1 BASELINE`, `2`, `3`, `4`, todas `SUCCESS`; conteos finales **40/465/96/121/21** (sin contar `flyway_schema_history`); V3 aplicada | Aplica además V3 (UPDATE de ~405 filas + cambio de CHECK y defaults), que ya estaba previsto en `ESTRATEGIA_FLYWAY.md` §6.3 pero amplía el alcance de esta autorización. Cada migración es una transacción propia: si V4 falla tras V3, V3 queda aplicada (recuperable repitiendo) |
| B. V4 manual (mismo SQL) + baseline en 4 | Se ejecuta el SQL a mano y se declara el esquema "en V4" | **Flyway marca V1, V2 y V3 como `BELOW_BASELINE`: nunca se aplican.** El CHECK sigue en `12..128` y los defaults en 12/90 para siempre | El historial afirma "versión 4" aunque el esquema no converge con V1-V3 (afirmación falsa, justo lo que la estrategia prohíbe). No recomendada |
| C. V4 manual y dejar Flyway apagado | Sin historial | Sin trazabilidad; V4 no figuraría en `db/migration` ni en el historial | Deriva entre repositorio y base; no sirve para instalaciones nuevas |

Instalación nueva (base vacía) con V1-V4 en `db/migration`: `migrate` aplica 4 migraciones, conteos 40/465/96/121/21. Probado.

### Recomendación: opción A, **sin atajos**

Mover (`git mv` no, copiar byte a byte) `V4__credenciales_fuente.sql` a `backend/src/main/resources/db/migration/` **solo tras autorización**, con SHA-256 idéntico al de la propuesta (comprobarlo), reconstruir el JAR y ejecutar **una sola vez** baseline 1 + migrate. Es el único camino que deja historial veraz (`BASELINE 1`, `V2`, `V3`, `V4`), converge V3 (ya aprobada en la estrategia) y mantiene a V4 como migración versionada para instalaciones nuevas. Si el usuario **no** quiere que V3 se aplique ahora, la única alternativa honesta es la opción C (V4 manual, Flyway apagado) y dejar la adopción de Flyway para después; la B queda descartada.

Efectos colaterales de mover V4 que el agente de código debe resolver **antes** (no se tocó código Java aquí):
- `FlywayMigracionesIT` espera `migrationsExecuted == 3`, versión máxima `3` y conteos `39/453/92/118/21`: con V4 serían 4, `4` y `40/465/96/121/21`; el caso de adopción (baseline 1) aplicaría V2, V3 y V4.
- `PropuestaCredencialesFuenteIT` lee `sql/propuestas/V4__credenciales_fuente.sql`: debe apuntar a `db/migration` o retirarse, porque V1-V3 ya no darían una base "sin credenciales_fuente".
- `FlywayConfiguracionTest` fija solo el hash de V1 (no cambia). `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` y `ESTRATEGIA_FLYWAY.md` dicen "V1 a V3": actualizar tras ejecutar.

## 3. Validación del SQL de V4 (probada en base temporal; sin editar el archivo)

Con V4 aplicada a un clon temporal con 2 organizaciones, usuarios y una fuente, estas pruebas dieron el resultado esperado (todas `t`):

- Alta ACTIVA válida: acepta. `identificador_publico` corto (<16): rechazado. Duplicado: rechazado (UNIQUE). `secreto_hash` en mayúsculas: rechazado (solo `[0-9a-f]{64}`).
- Fuente de otra organización, `creada_por` de otra organización y `revocada_por` de otra organización: rechazados (FK compuestas).
- `expira_at` anterior a `creada_at`: rechazado.
- **REVOCADA sin `revocada_por`: rechazada** (CHECK `estado <> 'REVOCADA' OR (revocada_at IS NOT NULL AND revocada_por IS NOT NULL)`); sin `revocada_at`: rechazada; ACTIVA con datos de revocación: rechazada. Por tanto `revocada_por` **es obligatorio al revocar**.
- **`expira_at` no cambia `estado`**: una credencial vencida sigue con `estado = 'ACTIVA'`. La consulta de autenticación **debe** filtrar: `estado = 'ACTIVA' AND (expira_at IS NULL OR expira_at > now())` y unir con `fuentes_integracion` (`activa` y `deleted_at IS NULL`), porque borrar o desactivar la fuente no revoca sus credenciales. (Ya está dicho en `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` §Autenticación; la capa que lo hará aún no existe.)
- `DELETE` de una fuente con credenciales: rechazado (RESTRICT; PostgreSQL lanza `restrict_violation`, no `foreign_key_violation`: pruebas deben esperar ambas).

Defectos / debilidades encontrados:

1. **Una credencial revocada puede reactivarse** con un `UPDATE` (`estado='ACTIVA', revocada_at=NULL, revocada_por=NULL` cumple ambos CHECK). Probado.
2. **`secreto_hash` y `identificador_publico` son modificables** por `UPDATE`; no hay protección de inmutabilidad ni de `DELETE` (a diferencia de `eventos_auditoria`, que tiene trigger). La aplicación no tendrá `DELETE`, pero la base no lo impone para el rol superusuario.
3. Faltan los `GRANT` (§7). Hoy no importa (la aplicación usa `postgres`); importa en cuanto exista `incidesec_app` con `ALTER DEFAULT PRIVILEGES ... REVOKE ALL`.
4. Menor: no hay `updated_at` (la trazabilidad la dan `revocada_at`, `ultimo_uso_at` y auditoría) y no hay `reemplazada_por` (ya registrado como pendiente en la propuesta).

Diff propuesto (**no aplicado**; añadir al final de V4 antes de aprobarla, o como V5). Probado en base temporal: permite actualizar `ultimo_uso_at` y revocar; rechaza cambiar el hash, reactivar y borrar.

```sql
CREATE OR REPLACE FUNCTION fn_proteger_credenciales_fuente() RETURNS trigger LANGUAGE plpgsql AS $f$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'credenciales_fuente: no se eliminan filas (se revocan)';
  END IF;
  IF NEW.id <> OLD.id OR NEW.organizacion_id <> OLD.organizacion_id OR NEW.fuente_id <> OLD.fuente_id
     OR NEW.identificador_publico <> OLD.identificador_publico OR NEW.secreto_hash <> OLD.secreto_hash
     OR NEW.creada_at <> OLD.creada_at OR NEW.creada_por <> OLD.creada_por OR NEW.expira_at IS DISTINCT FROM OLD.expira_at THEN
    RAISE EXCEPTION 'credenciales_fuente: columnas inmutables (rote creando otra credencial)';
  END IF;
  IF OLD.estado = 'REVOCADA' AND (NEW.estado <> 'REVOCADA' OR NEW.revocada_at IS DISTINCT FROM OLD.revocada_at
     OR NEW.revocada_por IS DISTINCT FROM OLD.revocada_por) THEN
    RAISE EXCEPTION 'credenciales_fuente: una credencial revocada no se reactiva ni se modifica';
  END IF;
  RETURN NEW;
END $f$;
CREATE TRIGGER trg_proteger_credenciales_fuente BEFORE UPDATE OR DELETE ON credenciales_fuente
  FOR EACH ROW EXECUTE FUNCTION fn_proteger_credenciales_fuente();
```

Consecuencias del trigger: las pruebas de integración no podrán borrar filas de `credenciales_fuente` para limpiar (usar base temporal o `DROP TABLE`), y `expira_at` pasa a ser inmutable (acortar vigencia = revocar y crear otra). Si el usuario prefiere poder ajustar `expira_at`, quitar esa condición. **Decisión del usuario**; si se adopta, es una decisión técnica nueva para `DECISIONES_TECNICAS.md`. Si se incorpora al V4 antes de aplicarlo, el SHA-256 y el checksum de Flyway cambian: el SHA-256 de §2 deja de valer.

## 4. Variables y herramientas (PowerShell)

Las herramientas de PostgreSQL **no están en el PATH**: están en `D:\Program Files\bin` (`psql`, `pg_dump`, `pg_restore`, v18.3). Credenciales siempre por entorno de la sesión (`INCIDESEC_TEST_DB_*`); nunca se escriben en comandos ni archivos.

```powershell
$PG  = 'D:\Program Files\bin'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD      # solo en esta sesión; no imprimir
$H   = @('-h','localhost','-U',$env:INCIDESEC_TEST_DB_USER)
$dir = "D:\respaldos_incidesec\$(Get-Date -Format 'yyyyMMdd_HHmmss')"   # FUERA del repositorio y fuera de OneDrive
New-Item -ItemType Directory -Force $dir | Out-Null
```

Consulta de conteos (la misma fórmula que `FlywayMigracionesIT`), guardada en el directorio de respaldo:

```powershell
@'
SELECT (SELECT count(*) FROM pg_class c WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('r','p') AND c.relname <> 'flyway_schema_history') AS tablas,
 (SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped AND c.relname <> 'flyway_schema_history') AS columnas,
 (SELECT count(*) FROM pg_constraint WHERE contype='f' AND connamespace='public'::regnamespace) AS fk,
 (SELECT count(*) FROM pg_class c WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('i','I') AND c.relname NOT LIKE 'flyway_schema_history%') AS indices,
 (SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid WHERE c.relnamespace='public'::regnamespace AND NOT t.tgisinternal) AS triggers;
'@ | Set-Content -Encoding ascii "$dir\conteos.sql"
```

## 5. Respaldo verificable (obligatorio antes de ejecutar nada)

Probado el flujo completo (dump, list, restauración, conteos) sobre una base temporal; **no** se hizo el respaldo de `Incidesec_test` real. Detener antes el backend y cualquier prueba (`pg_dump` es consistente por instantánea, pero la comparación de filas exige que nadie escriba).

```powershell
# 5.1 Confirmar base y estado de partida (esperado: Incidesec_test; sin flyway_schema_history ni credenciales_fuente)
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select current_database(), to_regclass('flyway_schema_history'), to_regclass('credenciales_fuente')"
& "$PG\psql.exe" @H -d Incidesec_test -X -f "$dir\conteos.sql"            # esperado: 39 453 92 118 21
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -f "<repo>\backend\sql\flyway\extraer_catalogo_SOLO_LECTURA.sql" -o "$dir\catalogo_ANTES.txt"
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select (select count(*) from permisos),(select count(*) from rol_permisos),(select count(*) from eventos_auditoria),(select count(*) from usuarios),(select count(*) from politicas_autenticacion),(select count(*) from politicas_autenticacion where longitud_minima<15)" -o "$dir\filas_ANTES.txt"

# 5.2 Respaldos (completo y solo esquema), formato custom
& "$PG\pg_dump.exe" @H -d Incidesec_test -Fc -f "$dir\Incidesec_test_completo.dump";  if ($LASTEXITCODE) { throw 'pg_dump completo fallo' }
& "$PG\pg_dump.exe" @H -d Incidesec_test -Fc --schema-only -f "$dir\Incidesec_test_esquema.dump"; if ($LASTEXITCODE) { throw 'pg_dump esquema fallo' }

# 5.3 Verificacion: tabla de contenido legible y con datos
& "$PG\pg_restore.exe" --list "$dir\Incidesec_test_completo.dump" > "$dir\completo.toc"; if ($LASTEXITCODE) { throw 'pg_restore --list fallo' }
(Select-String -Path "$dir\completo.toc" -Pattern 'TABLE DATA public (rol_permisos|permisos|eventos_auditoria|usuarios)').Count   # esperado: 4

# 5.4 Restauracion de prueba en base temporal propia
$tmp = 'incidesec_fw_it_' + (-join ((48..57)+(97..102) | Get-Random -Count 8 | ForEach-Object {[char]$_}))
& "$PG\psql.exe" @H -d postgres -X -c "CREATE DATABASE $tmp"
& "$PG\pg_restore.exe" @H -d $tmp --exit-on-error --no-owner "$dir\Incidesec_test_completo.dump"; if ($LASTEXITCODE) { throw 'restauracion de prueba fallo' }
& "$PG\psql.exe" @H -d $tmp -X -f "$dir\conteos.sql"                         # esperado: igual a 5.1
& "$PG\psql.exe" @H -d $tmp -X -A -t -c "select (select count(*) from permisos),(select count(*) from rol_permisos),(select count(*) from eventos_auditoria),(select count(*) from usuarios),(select count(*) from politicas_autenticacion),(select count(*) from politicas_autenticacion where longitud_minima<15)"   # igual a filas_ANTES.txt
& "$PG\psql.exe" @H -d postgres -X -c "DROP DATABASE $tmp WITH (FORCE)"       # solo la base temporal propia

# 5.5 Huellas
Get-FileHash -Algorithm SHA256 "$dir\*.dump" | ForEach-Object { "$($_.Hash)  $(Split-Path $_.Path -Leaf)" } | Set-Content "$dir\SHA256.txt"
```

**Criterio de éxito:** todos los comandos con código 0; 4 coincidencias en el TOC; conteos restaurados `39 453 92 118 21`; filas restauradas = `filas_ANTES.txt`; `SHA256.txt` creado. **Abortar** ante cualquier diferencia: no continuar a §6.

## 6. Ejecución (opción A) — solo con autorización

Prerrequisitos: §5 aprobado; V4 copiada a `db/migration` con SHA-256 `acfd49...a2` (o el nuevo si se añadió el trigger); pruebas del §2 actualizadas por el agente de código; JAR reconstruido (`mvn -B -ntp -DskipTests package` desde `backend/`) y `EmpaquetadoIT` en verde; backend y pruebas detenidos.

Flyway solo para esta ejecución, con el JAR directamente (`scripts\jar.ps1` e `iniciar.ps1` rechazan `SPRING_FLYWAY_*` a propósito). Nota: probé el equivalente con la API de Flyway (baseline 1 explícito y luego migrate); **no** probé el arranque de la aplicación con estas variables.

```powershell
cd "<repo>\backend"
$env:SPRING_FLYWAY_ENABLED='true'; $env:SPRING_FLYWAY_BASELINE_ON_MIGRATE='true'; $env:SPRING_FLYWAY_BASELINE_VERSION='1'
$env:INCIDESEC_BOOTSTRAP_ENABLED='false'
$out="$env:TEMP\flyway-adopcion.out.log"; $err="$env:TEMP\flyway-adopcion.err.log"
$p = Start-Process java -ArgumentList @('-jar','target\backend-0.0.1-SNAPSHOT.jar','--spring.profiles.active=test','--server.port=18081') -RedirectStandardOutput $out -RedirectStandardError $err -WindowStyle Hidden -PassThru
# esperar el resultado de Flyway (no hace falta que la app siga viva)
1..90 | ForEach-Object { Start-Sleep 2; if (Select-String -Path $out,$err -Pattern 'Successfully applied|Migration .* failed|APPLICATION FAILED' -Quiet) { break } }
Stop-Process -Id $p.Id -Force
'SPRING_FLYWAY_ENABLED','SPRING_FLYWAY_BASELINE_ON_MIGRATE','SPRING_FLYWAY_BASELINE_VERSION' | ForEach-Object { Remove-Item "Env:$_" }
Select-String -Path $out,$err -Pattern 'Successfully applied|Migrating schema|failed|ERROR' | Select-Object -First 10
```

Resultado esperado en el log: "Creating Schema History table", "Successfully baselined schema with version: 1", migraciones a las versiones 2, 3 y 4, "Successfully applied 3 migrations ... now at version v4".
**Criterio de éxito:** esa línea y ninguna con `failed`. **Abort:** cualquier `failed`/`APPLICATION FAILED`: no reintentar; ir a §9 (rollback) tras revisar el log.

## 7. Verificaciones posteriores (SELECT)

```powershell
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select installed_rank, version, description, type, success from flyway_schema_history order by 1"
# esperado: 1|1|<< Flyway Baseline >>|BASELINE|t  2|2|triggers historial y politicas|SQL|t  3|3|politicas longitud minima 15|SQL|t  4|4|credenciales fuente|SQL|t
& "$PG\psql.exe" @H -d Incidesec_test -X -f "$dir\conteos.sql"          # esperado: 40 465 96 121 21  (39+1 tabla, +12 columnas, +4 FK, +3 indices, mismos 21 triggers)
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select count(*) from credenciales_fuente; select count(*) from politicas_autenticacion where longitud_minima<15; select pg_get_constraintdef(oid) from pg_constraint where conname='politicas_autenticacion_longitud_minima_check'"
# esperado: 0 ; 0 ; CHECK (((longitud_minima >= 15) AND (longitud_minima <= 128)))
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -f "<repo>\backend\sql\flyway\extraer_catalogo_SOLO_LECTURA.sql" -o "$dir\catalogo_DESPUES.txt"
Compare-Object (Get-Content "$dir\catalogo_ANTES.txt") (Get-Content "$dir\catalogo_DESPUES.txt")
```

La diferencia de catálogo debe ser **solo**: líneas `COL|credenciales_fuente|...` (12), `CON|credenciales_fuente|...`, `IDX|credenciales_fuente|...` (3), y la restricción y los defaults de `politicas_autenticacion` (V3: CHECK 15..128, defaults 15 y 30). Cualquier otra línea: abortar y revisar. Luego arrancar con `.\scripts\probar-arranque.ps1` (Flyway apagado; HTTP 401) y confirmar que `ddl-auto=validate` no se queja.

Privilegios (`backend/sql/privilegios_minimos_aplicacion.sql`): hoy no hay `incidesec_app`, así que **no hace falta GRANT** (la aplicación usa `postgres`). Cuando se cree ese rol, añadir al archivo (no ejecutado): `GRANT SELECT, INSERT, UPDATE ON credenciales_fuente TO incidesec_app;` y **sin DELETE ni TRUNCATE** (con `ALTER DEFAULT PRIVILEGES ... REVOKE ALL`, no se hereda nada). Si se adopta el trigger de §3, el `DELETE` queda además bloqueado por la propia base.

## 8. Comparación de esquema antes/después (resumen esperado)

| Métrica | Antes | Después (sin contar `flyway_schema_history`) |
|---|---|---|
| Tablas | 39 | 40 |
| Columnas | 453 | 465 |
| FK | 92 | 96 |
| Índices | 118 | 121 |
| Triggers de usuario | 21 | 21 (22 si se adopta el trigger de §3) |
| `flyway_schema_history` | no existe | existe (10 columnas, 2 índices, 4 filas) |

## 9. Rollback

Orden de preferencia:
1. **V4 solamente** (si V4 se aplicó y no hay credenciales que conservar): `backend/sql/propuestas/V4__credenciales_fuente_ROLLBACK.sql` (`DROP TABLE IF EXISTS credenciales_fuente`) y `DELETE FROM flyway_schema_history WHERE version='4'`. Probado en temporal: `validate` queda "migración 4 pendiente" (correcto: un `migrate` la reaplicaría). Con el trigger de §3 se elimina junto con la tabla; borrar también `fn_proteger_credenciales_fuente`.
2. **Reversión completa** (V3 modificó datos y restricción, que el rollback de V4 no deshace): detener la aplicación, crear `Incidesec_test` desde el respaldo `Incidesec_test_completo.dump` (`pg_restore --clean --if-exists` o recrear la base con autorización expresa, porque implica `DROP DATABASE`) y volver a comprobar conteos 39/453/92/118/21 y que no exista `flyway_schema_history`. Flyway Community no trae rollback automático.
3. Si falla Flyway a mitad: no usar `repair` ni `clean` sin autorización; revisar el log y decidir entre 1 y 2.

## 10. Lo que el usuario debe autorizar (todo pendiente)

1. Respaldo de `Incidesec_test` (§5): escribe archivos fuera del repositorio con hashes de contraseñas.
2. Decisión sobre el alcance: opción A (incluye V3: UPDATE de ~405 filas de `politicas_autenticacion`) u opción C (solo V4, sin Flyway). La B queda descartada.
3. Copiar V4 a `db/migration` (y que el agente de código actualice `FlywayMigracionesIT`, `PropuestaCredencialesFuenteIT` y reconstruya el JAR) y, opcionalmente, incorporar el trigger de §3.
4. Una ejecución de Flyway sobre `Incidesec_test` (§6), con el backend y las pruebas detenidos.
5. Tras el éxito: actualizar `ESTADO_ACTUAL.md`, `DECISIONES_TECNICAS.md`, `ESTRATEGIA_FLYWAY.md`, `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md` y la matriz de trazabilidad.

## 11. Límites de lo probado

- Las bases temporales emulan el estado real por construcción (mismos conteos 39/453/92/118/21, 21 triggers, sin historial, CHECK 12..128), pero no son una copia de `Incidesec_test`; con `pg_dump` del real se podría clonar el estado exacto tras el respaldo (§5.4 ya restaura en temporal: ahí conviene ensayar §6 una vez más).
- No se midió el tiempo de `pg_dump` sobre la base real (~53 MB; el ensayo con una base casi vacía tardó menos de 1 s).
- No se probó el arranque de la aplicación con Flyway habilitado ni `probar-arranque.ps1`.
