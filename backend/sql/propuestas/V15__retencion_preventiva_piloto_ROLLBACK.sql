-- REVERSA de V15: devuelve check3 a la definicion de V14. SOLO si no hay filas que dependan de V15 (motivos IA1_*_PILOTO con RETENER_LIBERABLE); si las hay, aborta sin cambios.
BEGIN;
SET LOCAL lock_timeout = '10s';
DO $g$
BEGIN
  IF EXISTS (SELECT 1 FROM evaluaciones_correo WHERE veredicto = 'RETENER_LIBERABLE' AND categoria = 'INCIERTO'
             AND NOT (motivos @> '["ABSTENCION"]'::jsonb AND motivos @> '["POLITICA_RETENER"]'::jsonb)) THEN
    RAISE EXCEPTION 'V15 ROLLBACK abortada: existen evaluaciones de retencion preventiva del piloto que dependen de V15.';
  END IF;
END
$g$;
ALTER TABLE evaluaciones_correo DROP CONSTRAINT evaluaciones_correo_check3;
ALTER TABLE evaluaciones_correo ADD CONSTRAINT evaluaciones_correo_check3 CHECK (
    veredicto IS NULL
    OR (veredicto = 'ENTREGAR' AND categoria = 'LEGITIMO')
    OR (veredicto = 'RETENER_LIBERABLE' AND (categoria = 'LEGITIMO'
            OR (categoria = 'INCIERTO' AND motivos @> '["ABSTENCION"]'::jsonb AND motivos @> '["POLITICA_RETENER"]'::jsonb)))
    OR (veredicto = 'RETENER_NO_LIBERABLE' AND categoria = 'SPAM')
    OR (veredicto = 'BLOQUEAR' AND categoria IN ('PHISHING', 'MALWARE_INDICIO')));
COMMIT;
