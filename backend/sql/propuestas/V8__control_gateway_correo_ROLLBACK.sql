-- Reversión de V8. SOLO si ordenes_correo está vacía y ninguna credencial usa un ámbito distinto de INGESTA; con datos, la reversión real
-- es restaurar el respaldo tomado antes de aplicar V8. Los 5 permisos se retiran solo si ningún rol los tiene.
BEGIN;
DO $g$
BEGIN
  IF EXISTS (SELECT 1 FROM ordenes_correo) THEN RAISE EXCEPTION 'V8 ROLLBACK: ordenes_correo tiene filas; restaure el respaldo'; END IF;
  IF EXISTS (SELECT 1 FROM credenciales_fuente WHERE ambito <> 'INGESTA') THEN RAISE EXCEPTION 'V8 ROLLBACK: hay credenciales POLITICAS/ORDENES'; END IF;
  IF EXISTS (SELECT 1 FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id WHERE p.codigo LIKE 'CORREO\_%') THEN
    RAISE EXCEPTION 'V8 ROLLBACK: hay roles con permisos CORREO_*';
  END IF;
END
$g$;
DROP TABLE ordenes_correo;
DROP INDEX ix_credenciales_fuente_ambito;
ALTER TABLE credenciales_fuente DROP COLUMN ambito;
DELETE FROM permisos WHERE codigo IN ('CORREO_POLITICAS_GESTIONAR', 'CORREO_POLITICAS_PUBLICAR', 'CORREO_RETENER', 'CORREO_LIBERAR_SOLICITAR', 'CORREO_LIBERAR_APROBAR');
COMMIT;
