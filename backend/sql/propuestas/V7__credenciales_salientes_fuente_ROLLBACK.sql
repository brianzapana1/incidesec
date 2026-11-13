-- ROLLBACK de la PROPUESTA V7 (no aplicada). Solo es seguro si la tabla esta vacia o sus datos ya no se necesitan (contiene secretos cifrados).
BEGIN;
DROP TABLE IF EXISTS credenciales_salientes_fuente;
DROP FUNCTION IF EXISTS fn_proteger_credencial_saliente();
DROP FUNCTION IF EXISTS fn_validar_credencial_saliente();
COMMIT;
