-- V15 (PROPUESTA, NO APLICADA): la retencion preventiva del PILOTO de IA 1 como DECISION operativa ejecutable (S107.4).
-- Problema: un correo que un modelo no validado clasifica PHISHING/SPAM sin evidencia tecnica queda INCIERTA sin veredicto; el SMTP lo mantiene PENDIENTE_EVALUACION
-- (no se entrega, pero no figura como RETENIDO ni como decision). check3 solo admite (INCIERTO, RETENER_LIBERABLE) con motivos ABSTENCION + POLITICA_RETENER.
-- Cambio MINIMO: check3 admite ademas (INCIERTO, RETENER_LIBERABLE) cuando los motivos incluyen IA1_PHISHING_PILOTO o IA1_SPAM_PILOTO. La categoria NO se falsea (sigue INCIERTO),
-- la clase predicha queda en resultado_clasificador, y el SMTP lo aplica como RETENIDO (Evaluaciones.resolver ya acepta INCIERTO). No cambia tablas, columnas, indices ni triggers (catalogo 53/669/149/176/34/14).
-- No toca filas: las existentes cumplen la restriccion anterior, que es un subconjunto de la nueva.
-- REVERSA: restaurar la definicion de V14 (ver V13_V14__agrupada_PROPUESTA.sql) SOLO si no existen filas con motivos IA1_*_PILOTO y veredicto RETENER_LIBERABLE.
BEGIN;
SET LOCAL lock_timeout = '10s';
ALTER TABLE evaluaciones_correo DROP CONSTRAINT evaluaciones_correo_check3;
ALTER TABLE evaluaciones_correo ADD CONSTRAINT evaluaciones_correo_check3 CHECK (
    veredicto IS NULL
    OR (veredicto = 'ENTREGAR' AND categoria = 'LEGITIMO')
    OR (veredicto = 'RETENER_LIBERABLE' AND (
            categoria = 'LEGITIMO'
            OR (categoria = 'INCIERTO' AND (
                    (motivos @> '["ABSTENCION"]'::jsonb AND motivos @> '["POLITICA_RETENER"]'::jsonb)
                    OR motivos @> '["IA1_PHISHING_PILOTO"]'::jsonb
                    OR motivos @> '["IA1_SPAM_PILOTO"]'::jsonb))))
    OR (veredicto = 'RETENER_NO_LIBERABLE' AND categoria = 'SPAM')
    OR (veredicto = 'BLOQUEAR' AND categoria IN ('PHISHING', 'MALWARE_INDICIO')));
COMMIT;
