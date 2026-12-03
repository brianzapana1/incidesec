-- Reversa de V12__perfiles_riesgo.sql (2026-12-03). Elimina SOLO la tabla perfiles_riesgo (con sus indices y restricciones). Destruye los perfiles guardados:
-- hacer antes un respaldo (pg_dump -t public.perfiles_riesgo) si la tabla contiene datos. No toca ninguna otra tabla.
SET LOCAL lock_timeout = '10s';
DROP TABLE IF EXISTS public.perfiles_riesgo;
