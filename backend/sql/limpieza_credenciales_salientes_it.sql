-- LIMPIEZA SELECTIVA de credenciales_salientes_fuente (PREPARADA, NO EJECUTADA; requiere autorizacion expresa del estudiante).
-- Alcance: SOLO las filas que dejo CredencialesSalientesIT en Incidesec_test: organizacion it-*.example, fuente 'Fuente credenciales IT'
-- con clave cs-*. Cifradas con claves temporales ya inexistentes (ilegibles para siempre). No toca ninguna otra tabla.
-- trg_proteger_credencial_saliente impide DELETE (historial inmutable): se desactiva SOLO dentro de esta transaccion y se comprueba
-- reactivado antes de terminar. Por defecto es ENSAYO (ROLLBACK). Las filas creadas por la aplicacion o en organizaciones reales nunca coinciden.
--
-- 1) Respaldo previo de la tabla (fuera del repositorio, guardar el SHA-256):
--    pg_dump -h localhost -U postgres -d Incidesec_test -Fc -t public.credenciales_salientes_fuente -f "%LOCALAPPDATA%\IncideSec\respaldos\csf_antes_limpieza_<fecha>.dump"
-- 2) Ensayo:  psql -X -h localhost -U postgres -d Incidesec_test -v esperadas=<N> -f backend/sql/limpieza_credenciales_salientes_it.sql
-- 3) Aplicar: lo mismo con -v confirmar=1. N es el conteo que mostro el ensayo (36 el 2026-11-13); si difiere, aborta.
\set ON_ERROR_STOP on
\if :{?esperadas}
\else
  \echo 'ABORTADO: indique -v esperadas=<N>'
  \quit
\endif
BEGIN;
SET LOCAL lock_timeout = '10s';
DO $$ BEGIN
  IF current_database() <> 'Incidesec_test' THEN RAISE EXCEPTION 'ABORTADO: base %, solo Incidesec_test', current_database(); END IF;
END $$;

CREATE TEMP TABLE objetivo ON COMMIT DROP AS
SELECT c.id FROM public.credenciales_salientes_fuente c
  JOIN public.organizaciones o ON o.id = c.organizacion_id
  JOIN public.fuentes_integracion f ON f.organizacion_id = c.organizacion_id AND f.id = c.fuente_id
 WHERE o.dominio LIKE 'it-%.example' AND f.nombre = 'Fuente credenciales IT' AND f.clave LIKE 'cs-%';

SELECT count(*) AS objetivo, (SELECT count(*) FROM public.credenciales_salientes_fuente) AS total_antes FROM objetivo;
SELECT (count(*) = :esperadas) AS conteo_ok FROM objetivo \gset
\if :conteo_ok
\else
  \echo 'ABORTADO: el conteo no coincide con -v esperadas'
  ROLLBACK;
  \quit
\endif

ALTER TABLE public.credenciales_salientes_fuente DISABLE TRIGGER trg_proteger_credencial_saliente;
DELETE FROM public.credenciales_salientes_fuente WHERE id IN (SELECT id FROM objetivo);
ALTER TABLE public.credenciales_salientes_fuente ENABLE TRIGGER trg_proteger_credencial_saliente;

SELECT (tgenabled = 'O') AS trigger_ok FROM pg_trigger
 WHERE tgrelid = 'public.credenciales_salientes_fuente'::regclass AND tgname = 'trg_proteger_credencial_saliente' \gset
\if :trigger_ok
\else
  \echo 'ABORTADO: el trigger de proteccion no quedo activo'
  ROLLBACK;
  \quit
\endif
SELECT (SELECT count(*) FROM public.credenciales_salientes_fuente) AS total_despues,
       (SELECT count(*) FROM public.credenciales_salientes_fuente WHERE id IN (SELECT id FROM objetivo)) AS objetivo_restante;

\if :{?confirmar}
  COMMIT;
  \echo 'APLICADO: filas de ensayo eliminadas; trigger de proteccion activo'
\else
  ROLLBACK;
  \echo 'ENSAYO: ROLLBACK, nada cambio'
\endif
