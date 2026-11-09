-- INCIDESEC | REVERSION DE V36 (DESTRUCTIVA). Solo para laboratorio y SOLO si las tablas nuevas estan vacias.
-- Requiere autorizacion explicita y respaldo verificable previo. Se detiene si alguna tabla nueva contiene filas
-- o si algun usuario tiene datos en las columnas nuevas distintos de los valores por defecto.
BEGIN;
SET LOCAL lock_timeout = '5s';
DO $guarda$
DECLARE t text; n bigint;
BEGIN
  FOREACH t IN ARRAY ARRAY['codigos_recuperacion_mfa','desafios_verificacion','factores_mfa','historial_contrasenas','politicas_autenticacion'] LOOP
    IF to_regclass('public.' || t) IS NOT NULL THEN
      EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
      IF n > 0 THEN RAISE EXCEPTION 'BLOQUEADO: % contiene % filas; no se revierte (perderia datos)', t, n; END IF;
    END IF;
  END LOOP;
  IF EXISTS (SELECT 1 FROM public.usuarios WHERE password_cambiada_at IS NOT NULL OR cambio_password_obligatorio) THEN
    RAISE EXCEPTION 'BLOQUEADO: usuarios tiene datos en las columnas nuevas';
  END IF;
END;
$guarda$;
DROP TABLE IF EXISTS public.codigos_recuperacion_mfa;
DROP TABLE IF EXISTS public.desafios_verificacion;
DROP TABLE IF EXISTS public.factores_mfa;
DROP TABLE IF EXISTS public.historial_contrasenas;
DROP TABLE IF EXISTS public.politicas_autenticacion;
ALTER TABLE public.usuarios DROP COLUMN IF EXISTS password_cambiada_at, DROP COLUMN IF EXISTS cambio_password_obligatorio;
COMMIT;
