-- Reversa de V13__registro_riesgos_PROPUESTA.sql. Elimina riesgo_incidente, controles_riesgo, riesgos_registro, su trigger y su funcion. Destruye el registro guardado:
-- respaldar antes (pg_dump -t public.riesgos_registro -t public.controles_riesgo -t public.riesgo_incidente). Revocar tambien los 2 permisos si se crearon.
SET LOCAL lock_timeout = '10s';
DROP TABLE IF EXISTS public.riesgo_incidente;
DROP TABLE IF EXISTS public.controles_riesgo;
DROP TRIGGER IF EXISTS trg_riesgos_registro_residual ON public.riesgos_registro;
DROP TABLE IF EXISTS public.riesgos_registro;
DROP FUNCTION IF EXISTS public.fn_riesgos_registro_residual_con_control();
ALTER TABLE public.evidencias DROP CONSTRAINT IF EXISTS uq_evidencias_organizacion_id;
