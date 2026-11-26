-- PROPUESTA V3 (2026-11-26) | politicas_autenticacion: longitud minima del sistema 15 (la aplicacion ya la impone; ver PoliticaAutenticacion.getLongitudMinima).
-- Basada en backend/src/main/resources/db/migration/V3__... SIN la linea de rotacion: decision del estudiante (2026-11-26) = CONSERVAR DEFAULT 90 DIAS (rotacion deshabilitada por defecto; el servicio acepta 7..1095 dias).
-- No toca contrasenas, hashes, usuarios ni rotacion_habilitada. Antes de aplicar: respaldo verificable y ensayo ROLLBACK (backend/scripts/aplicar-sql.ps1).
-- Modifica DATOS (filas con longitud_minima < 15 pasan a 15) y la restriccion CHECK. Idempotente. Requiere respaldo y autorizacion.
-- Reversion: V3__politicas_longitud_minima_15_ROLLBACK.sql restaura CHECK 12..128 y DEFAULT 12; las filas elevadas NO se recuperan sin el respaldo.
SET LOCAL lock_timeout = '10s';
UPDATE public.politicas_autenticacion SET longitud_minima = 15 WHERE longitud_minima < 15;
ALTER TABLE public.politicas_autenticacion DROP CONSTRAINT IF EXISTS politicas_autenticacion_longitud_minima_check;
ALTER TABLE public.politicas_autenticacion ADD CONSTRAINT politicas_autenticacion_longitud_minima_check
  CHECK (longitud_minima BETWEEN 15 AND 128);
ALTER TABLE public.politicas_autenticacion ALTER COLUMN longitud_minima SET DEFAULT 15;
