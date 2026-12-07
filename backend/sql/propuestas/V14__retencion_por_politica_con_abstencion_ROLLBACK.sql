-- ROLLBACK de V14: restaura evaluaciones_correo_check3 original. FALLA si existen filas DECIDIDA/INCIERTO/RETENER_LIBERABLE (las creadas con V14): antes hay que
-- exportarlas y decidir que hacer con ellas (p. ej. pasarlas a INCIERTA sin veredicto). Contiene DROP: NO lo ejecuta aplicar-sql.ps1; se corre a mano con psql tras respaldo.
BEGIN;
SET LOCAL lock_timeout = '10s';
ALTER TABLE public.evaluaciones_correo DROP CONSTRAINT evaluaciones_correo_check3;
ALTER TABLE public.evaluaciones_correo ADD CONSTRAINT evaluaciones_correo_check3 CHECK (
    veredicto IS NULL
    OR (veredicto::text IN ('ENTREGAR', 'RETENER_LIBERABLE') AND categoria::text = 'LEGITIMO')
    OR (veredicto::text = 'RETENER_NO_LIBERABLE' AND categoria::text = 'SPAM')
    OR (veredicto::text = 'BLOQUEAR' AND categoria::text IN ('PHISHING', 'MALWARE_INDICIO'))
);
COMMIT;
