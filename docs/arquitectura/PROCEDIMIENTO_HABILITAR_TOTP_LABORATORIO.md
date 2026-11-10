# Procedimiento preparado: habilitar TOTP en las organizaciones de laboratorio

Estado: **PREPARADO, NO EJECUTADO** sobre `Incidesec_test`. Fecha: 2026-11-10. SQL: `backend/sql/propuestas/habilitar_totp_laboratorio.sql`. **Requiere autorización expresa del usuario** (escribe en `politicas_autenticacion` y `eventos_auditoria`) y respaldo previo. Probado solo en bases temporales `incidesec_fw_it_*` (ya eliminadas).

## 1. Qué hace

Una transacción (`lock_timeout` 10 s, `statement_timeout` 60 s). Base esperada como parámetro obligatorio (`-v base_esperada=...`; distinta de `incidesec_dev`).
- **Guardas**: `lab-brian-a.example` es **OBLIGATORIA**: 1 organización vigente, exactamente 1 fila de política y `mfa_obligatorio = FALSE`, o aborta. `lab-brian-b.example` es **OPCIONAL**: si no tiene fila de política **no aborta ni la crea**: emite `RAISE NOTICE` y la omite (sin fila rige el valor por defecto `totp_permitido = false`; la fila la crea un admin con `SEGURIDAD_CONFIGURAR` al guardar la política). Si B tiene fila y `mfa_obligatorio = TRUE`, aborta.
- `UPDATE politicas_autenticacion SET totp_permitido = TRUE, updated_at = now()` solo para las organizaciones objetivo con fila (A, y B si la tiene) y solo si aún no es TRUE. No toca `mfa_obligatorio`, `correo_otp_permitido`, otras columnas ni otras organizaciones.
- Tabla temporal `objetivo`, verificaciones, auditoría y cifras tratan solo las organizaciones con fila. Auditoría por fila cambiada: `accion = HABILITAR_TOTP_LABORATORIO`, `entidad = politica_autenticacion`, `entidad_id = organizacion_id`, `actor_id` NULL, un solo `correlacion_id`, `antes {"totp_permitido":false}`, `despues {"totp_permitido":true}`.
- Verificaciones posteriores (rollback si fallan): tantas políticas objetivo como filas (1 o 2) con `totp_permitido` y sin `mfa_obligatorio`, y A siempre presente; mismo número de filas; huella de las políticas ajenas intacta; `mfa_obligatorio`/`correo_otp_permitido` de A y B intactos; auditoría creció solo lo cambiado.
- Idempotente: segunda ejecución = 0 filas cambiadas, 0 eventos.

## 2. Estado real comprobado (SELECT de solo lectura, Incidesec_test, 2026-11-10)

| Dato | Valor |
|---|---|
| Filas en `politicas_autenticacion` | 706 (344 con `totp_permitido = TRUE`) |
| `lab-brian-a.example` | **1 fila**: `totp_permitido = false`, `mfa_obligatorio = false`, `correo_otp_permitido = false` |
| `lab-brian-b.example` | **0 filas** (no tiene política) |
| Eventos previos `HABILITAR_TOTP_LABORATORIO`/`REVERTIR_TOTP_LABORATORIO` | 0 |
| Trigger | `trg_politicas_autenticacion_updated` (actualiza `updated_at`) |

**Consecuencia:** B se omite con `NOTICE` (sin fila no hay nada que habilitar y el script no la crea); el script **no aborta** por B. Resultado esperado hoy: solo A cambia.

## 3. Pruebas realizadas (base temporal: V1-V3, organizaciones A, B y una ajena; reprobadas el 2026-11-10 tras el ajuste de B opcional)

| Caso | Resultado |
|---|---|
| Sin `-v base_esperada` | Error de sintaxis antes de escribir |
| A sin fila de política | Aborta ("se esperaba exactamente 1 fila ... hay 0"); nada cambia |
| A con fila, B sin fila | `NOTICE` por B; solo A cambia (`totp` t, `mfa_obligatorio` f, `correo_otp` f); **1 evento**, actor NULL, 1 `correlacion_id`; B no se crea; la ajena no cambia |
| Idempotencia | `cambiada_ahora = 0`; sin eventos nuevos |
| Ambas con fila (ajena con `correo_otp = true`) | A y B en `totp` t; 2 eventos con 1 `correlacion_id` y actor NULL; ajena intacta |
| B con fila y `mfa_obligatorio = TRUE` | Aborta ("no se modifica") |
| Reversión (caso A sola y caso ambas) | A (o A y B) a `totp_permitido = FALSE`; 1 o 2 eventos `REVERTIR_TOTP_LABORATORIO`, actor NULL y **un único `correlacion_id` por ejecución**; segunda reversión = 0 filas y sin eventos |
| Reversión con `mfa_obligatorio = TRUE` y sin otro factor | La BD la rechaza con `ck_politicas_auth_mfa_posible` (rollback; nada cambia) |

No se probó: ejecución sobre `Incidesec_test`, inscripción TOTP real desde la aplicación tras habilitar.

## 4. Respaldo previo y comandos exactos

```powershell
$PG  = 'D:\Program Files\bin'
$env:PGPASSWORD = $env:INCIDESEC_TEST_DB_PASSWORD         # no imprimir
$H   = @('-h','localhost','-U',$env:INCIDESEC_TEST_DB_USER)
$SQL = "<repo>\backend\sql\propuestas\habilitar_totp_laboratorio.sql"
$dir = "D:\respaldos_incidesec\totp_lab_$(Get-Date -Format 'yyyyMMdd_HHmmss')"; New-Item -ItemType Directory -Force $dir | Out-Null

& "$PG\pg_dump.exe" @H -d Incidesec_test -Fc -f "$dir\Incidesec_test.dump"
& "$PG\pg_restore.exe" --list "$dir\Incidesec_test.dump" | Select-Object -First 20
(Get-FileHash "$dir\Incidesec_test.dump" -Algorithm SHA256).Hash | Out-File "$dir\SHA256.txt"

$estado = "select o.dominio, count(pa.*) filas, bool_or(pa.totp_permitido) totp, bool_or(pa.mfa_obligatorio) mfa_oblig, bool_or(pa.correo_otp_permitido) correo_otp from organizaciones o left join politicas_autenticacion pa on pa.organizacion_id=o.id where o.dominio in ('lab-brian-a.example','lab-brian-b.example') and o.deleted_at is null group by o.dominio order by 1"
& "$PG\psql.exe" @H -d Incidesec_test -X -c $estado -o "$dir\ANTES.txt"; Get-Content "$dir\ANTES.txt"

# Ejecucion (una transaccion; cualquier error = rollback total)
& "$PG\psql.exe" @H -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f $SQL
```

## 5. Resultado esperado y verificación posterior

**Cifra esperada hoy (A con fila, B sin fila):** `NOTICE` por B; tabla final con solo `lab-brian-a.example | t | f | f | 1`; `COMMIT`; A: `totp_permitido` false -> true; B: omitida; auditoría +1; políticas con TOTP 344 -> 345. Si B tuviera fila (con `mfa_obligatorio = false`): también pasaría a true y la auditoría sería +2.

```powershell
& "$PG\psql.exe" @H -d Incidesec_test -X -c $estado                     # A y B: totp t, mfa_oblig f, correo_otp sin cambios
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select organizacion_id, entidad_id, actor_id is null, correlacion_id from eventos_auditoria where accion='HABILITAR_TOTP_LABORATORIO'"   # hoy 1 fila (A); 2 si B tuviera fila
& "$PG\psql.exe" @H -d Incidesec_test -X -A -t -c "select count(*) from politicas_autenticacion where totp_permitido"      # 344 + cambios de A y B
```

## 6. Rollback

El bloque de REVERSIÓN está al final del SQL, comentado (un único `correlacion_id` para toda la ejecución) (se prueba copiándolo a un archivo sin los prefijos `-- `; se invoca igual, con `-v base_esperada=Incidesec_test`). Pone `totp_permitido = FALSE` solo para A y B si estaban en TRUE y audita `REVERTIR_TOTP_LABORATORIO`. `eventos_auditoria` es append-only: el evento de habilitación permanece. Si alguna organización tuviera `mfa_obligatorio = TRUE` sin `correo_otp_permitido`, la BD rechaza la reversión (CHECK) y hace rollback. Reversión total: restaurar el respaldo (con autorización). Nota: revertir no deshace factores TOTP que los usuarios hayan inscrito mientras estuvo habilitado.

## 7. Autorización requerida (pendiente)

1. Ejecutar `habilitar_totp_laboratorio.sql` sobre `Incidesec_test` (UPDATE de hasta 2 filas y hasta 2 eventos), con backend y pruebas detenidos.
2. Aceptar que B se omite mientras no tenga fila de política (§2).
3. El respaldo previo (escribe un dump fuera del repositorio y de OneDrive).
