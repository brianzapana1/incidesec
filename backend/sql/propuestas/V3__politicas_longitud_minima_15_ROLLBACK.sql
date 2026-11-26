-- ROLLBACK de la propuesta V3 (solo estructura): restaura CHECK 12..128 y DEFAULT 12. Los datos elevados a 15 solo se recuperan desde el respaldo.
SET LOCAL lock_timeout = '10s';
ALTER TABLE public.politicas_autenticacion DROP CONSTRAINT IF EXISTS politicas_autenticacion_longitud_minima_check;
ALTER TABLE public.politicas_autenticacion ADD CONSTRAINT politicas_autenticacion_longitud_minima_check
  CHECK (longitud_minima BETWEEN 12 AND 128);
ALTER TABLE public.politicas_autenticacion ALTER COLUMN longitud_minima SET DEFAULT 12;
