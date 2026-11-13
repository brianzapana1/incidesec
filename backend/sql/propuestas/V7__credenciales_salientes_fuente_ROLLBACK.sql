-- ROLLBACK de la PROPUESTA V7 (no aplicada). Solo es seguro si la tabla esta vacia o sus datos ya no se necesitan (contiene secretos cifrados).
BEGIN;
-- Guarda (auditoria 2026-11-13, A6): con filas, el rollback se niega. En una base con datos el rollback es RESTAURAR el respaldo.
-- Solo el ensayo en una base desechable lo fuerza con: SET incidesec.rollback_destructivo = 'si' (scripts/ensayo-v6-v7.ps1).
DO $guarda$
BEGIN
  IF (EXISTS (SELECT 1 FROM credenciales_salientes_fuente))
     AND current_setting('incidesec.rollback_destructivo', true) IS DISTINCT FROM 'si' THEN
    RAISE EXCEPTION 'ROLLBACK rechazado: hay datos; restaure el respaldo previo a la migracion';
  END IF;
END
$guarda$;
DROP TABLE IF EXISTS credenciales_salientes_fuente;
DROP FUNCTION IF EXISTS fn_proteger_credencial_saliente();
DROP FUNCTION IF EXISTS fn_validar_credencial_saliente();
COMMIT;
