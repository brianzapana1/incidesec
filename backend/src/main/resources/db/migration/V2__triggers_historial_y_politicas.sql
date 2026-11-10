-- FLYWAY V2 | Triggers presentes en la BD real (V36 aplicada) y ausentes del consolidado de referencia.
-- Hallazgo de la comparacion de catalogos (2026-11-09): sin ellos una instalacion nueva dejaria el historial de
-- contrasenas modificable (append-only) y sin updated_at automatico en politicas_autenticacion.
-- Idempotente: en una BD existente que ya los tiene no cambia nada.
SET LOCAL lock_timeout = '10s';
DO $v2$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_proteger_historial_contrasenas'
                   AND tgrelid = 'public.historial_contrasenas'::regclass) THEN
    CREATE TRIGGER trg_proteger_historial_contrasenas BEFORE DELETE OR UPDATE ON public.historial_contrasenas
      FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_politicas_autenticacion_updated'
                   AND tgrelid = 'public.politicas_autenticacion'::regclass) THEN
    CREATE TRIGGER trg_politicas_autenticacion_updated BEFORE UPDATE ON public.politicas_autenticacion
      FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
  END IF;
END
$v2$;
