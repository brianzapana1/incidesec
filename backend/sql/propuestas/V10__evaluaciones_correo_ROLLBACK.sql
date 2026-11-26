-- Reversa de V10. Se ejecuta a mano con psql (aplicar-sql.ps1 rechaza DROP a propósito) y SOLO con un respaldo verificado.
-- Falla a propósito si hay evaluaciones: son evidencia de decisiones de entrega y no se pierden sin decidir qué hacer con ellas.
BEGIN;
DO $pre$
BEGIN
  IF EXISTS (SELECT 1 FROM evaluaciones_correo) THEN
    RAISE EXCEPTION 'V10 ROLLBACK: hay evaluaciones registradas; no se revierte sin decidir que hacer con ellas';
  END IF;
END
$pre$;
DROP TABLE evaluaciones_correo;
DROP FUNCTION IF EXISTS fn_proteger_veredicto_correo();
COMMIT;
