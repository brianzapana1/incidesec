-- FLYWAY V3 | Converge politicas_autenticacion a la regla vigente (longitud minima del sistema 15; rotacion por defecto 30).
-- La BD real (V36) admitia 12..128 con defaults 12 y 90; la aplicacion ya impone 15 y trata las filas de 12 como 15.
-- En una BD EXISTENTE esta migracion modifica datos y restricciones: requiere autorizacion y respaldo. Idempotente.
SET LOCAL lock_timeout = '10s';
UPDATE public.politicas_autenticacion SET longitud_minima = 15 WHERE longitud_minima < 15;
ALTER TABLE public.politicas_autenticacion DROP CONSTRAINT IF EXISTS politicas_autenticacion_longitud_minima_check;
ALTER TABLE public.politicas_autenticacion ADD CONSTRAINT politicas_autenticacion_longitud_minima_check
  CHECK (longitud_minima BETWEEN 15 AND 128);
ALTER TABLE public.politicas_autenticacion ALTER COLUMN longitud_minima SET DEFAULT 15;
ALTER TABLE public.politicas_autenticacion ALTER COLUMN rotacion_intervalo_valor SET DEFAULT 30;
