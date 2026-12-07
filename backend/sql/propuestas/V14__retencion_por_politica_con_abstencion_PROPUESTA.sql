-- V14 (PROPUESTA 2026-12-07): permitir que una evaluacion con IA 1 ABSTENIDA y una politica concluyente de RETENER quede DECIDIDA / RETENER_LIBERABLE con categoria INCIERTO (sin falsear la categoria).
-- Hoy evaluaciones_correo_check3 solo admite RETENER_LIBERABLE con categoria LEGITIMO. V14 la AMPLIA de forma estricta (no se elimina): RETENER_LIBERABLE tambien con categoria INCIERTO,
-- unicamente si los motivos incluyen ABSTENCION y POLITICA_RETENER. ENTREGAR sigue exigiendo LEGITIMO; RETENER_NO_LIBERABLE, SPAM; BLOQUEAR, PHISHING o MALWARE_INDICIO.
-- Compatibilidad: es un SUPERCONJUNTO de la restriccion actual (las filas existentes siguen validas) y el codigo solo emite la combinacion nueva con la propiedad
-- incidesec.correo.evaluacion.retencion-por-politica-decide=true. NO APLICAR a ninguna base sin autorizacion expresa, respaldo verificado y ensayo con ROLLBACK.
-- Sin cambios de tablas, columnas, indices, triggers, funciones ni permisos (50/613/131/162/33/13/37 -> iguales; con V12+V13: 53/669/149/176/34/14/37 iguales).
BEGIN;
SET LOCAL lock_timeout = '10s';
ALTER TABLE public.evaluaciones_correo DROP CONSTRAINT evaluaciones_correo_check3;
ALTER TABLE public.evaluaciones_correo ADD CONSTRAINT evaluaciones_correo_check3 CHECK (
    veredicto IS NULL
    OR (veredicto::text = 'ENTREGAR' AND categoria::text = 'LEGITIMO')
    OR (veredicto::text = 'RETENER_LIBERABLE' AND (categoria::text = 'LEGITIMO'
         OR (categoria::text = 'INCIERTO' AND motivos @> '["ABSTENCION"]'::jsonb AND motivos @> '["POLITICA_RETENER"]'::jsonb)))
    OR (veredicto::text = 'RETENER_NO_LIBERABLE' AND categoria::text = 'SPAM')
    OR (veredicto::text = 'BLOQUEAR' AND categoria::text IN ('PHISHING', 'MALWARE_INDICIO'))
);
COMMIT;
