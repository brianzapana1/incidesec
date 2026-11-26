-- PROPUESTA V3 (2026-11-26) | politicas_autenticacion: longitud minima del sistema 15 (la aplicacion ya la impone; ver PoliticaAutenticacion.getLongitudMinima).
-- Basada en backend/src/main/resources/db/migration/V3__... SIN la linea de rotacion: el DEFAULT de rotacion_intervalo_valor (90 vs 30) lo decide el estudiante.
-- Modifica DATOS (filas con longitud_minima < 15 pasan a 15) y la restriccion CHECK. Idempotente. Requiere respaldo y autorizacion.
-- Reversion: V3__politicas_longitud_minima_15_ROLLBACK.sql restaura CHECK 12..128 y DEFAULT 12; las filas elevadas NO se recuperan sin el respaldo.
SET LOCAL lock_timeout = '10s';
UPDATE public.politicas_autenticacion SET longitud_minima = 15 WHERE longitud_minima < 15;
ALTER TABLE public.politicas_autenticacion DROP CONSTRAINT IF EXISTS politicas_autenticacion_longitud_minima_check;
ALTER TABLE public.politicas_autenticacion ADD CONSTRAINT politicas_autenticacion_longitud_minima_check
  CHECK (longitud_minima BETWEEN 15 AND 128);
ALTER TABLE public.politicas_autenticacion ALTER COLUMN longitud_minima SET DEFAULT 15;
-- Pendiente de decision (no aplicado): ALTER TABLE public.politicas_autenticacion ALTER COLUMN rotacion_intervalo_valor SET DEFAULT 30;
