-- Reversa de V9. Se ejecuta a mano con psql (aplicar-sql.ps1 rechaza DELETE/DROP a proposito) y SOLO con un respaldo verificado. Solo es posible si NO existe ninguna orden con aprobacion = 'DIRECTA' (se perdería su evidencia): en ese caso falla a propósito.
BEGIN;
DO $pre$
BEGIN
  IF EXISTS (SELECT 1 FROM ordenes_correo WHERE aprobacion = 'DIRECTA') THEN
    RAISE EXCEPTION 'V9 ROLLBACK: hay ordenes DIRECTA; no se revierte sin decidir que hacer con ellas';
  END IF;
END
$pre$;
DROP TRIGGER IF EXISTS trg_proteger_evidencia_ordenes_correo ON ordenes_correo;
DROP FUNCTION IF EXISTS fn_proteger_evidencia_orden_correo();
ALTER TABLE ordenes_correo DROP CONSTRAINT IF EXISTS ck_ordenes_correo_directa;
ALTER TABLE ordenes_correo DROP CONSTRAINT IF EXISTS ck_ordenes_correo_liberar_decidida;
ALTER TABLE ordenes_correo DROP CONSTRAINT IF EXISTS ck_ordenes_correo_cuatro_ojos;
ALTER TABLE ordenes_correo
    ADD CHECK (decidida_por IS NULL OR decidida_por <> solicitada_por),
    ADD CHECK (tipo <> 'LIBERAR' OR estado IN ('SOLICITADA', 'CANCELADA') OR decidida_por IS NOT NULL);
ALTER TABLE ordenes_correo DROP COLUMN aprobacion;
ALTER TABLE configuracion_organizacion DROP COLUMN liberacion_directa_max_puntuacion, DROP COLUMN liberacion_correo;
DELETE FROM permisos WHERE codigo = 'CORREO_LIBERAR_DIRECTO' AND NOT EXISTS (SELECT 1 FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id WHERE p.codigo = 'CORREO_LIBERAR_DIRECTO');
COMMIT;
