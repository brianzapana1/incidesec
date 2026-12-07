-- ENSAYO de comportamiento de V14: se ejecuta DENTRO de una transaccion que se revierte (BEGIN ... ROLLBACK), con V14 aplicada DENTRO de esa misma transaccion.
-- Usa una tabla TEMPORAL con las mismas restricciones CHECK (sin FK): no toca datos reales. 23514 = la restriccion actuo; OK(sin error) = acepto.
CREATE TEMP TABLE t14 (LIKE public.evaluaciones_correo INCLUDING CONSTRAINTS INCLUDING DEFAULTS);
CREATE TEMP TABLE resultado (n serial, caso text, esperado text, obtenido text);
CREATE FUNCTION pg_temp.p(caso text, esperado text, categoria text, veredicto text, motivos text) RETURNS void LANGUAGE plpgsql AS $f$
DECLARE c text; BEGIN
  BEGIN
    INSERT INTO t14 (organizacion_id, fuente_id, senal_id, smtp_queue_id, sha256, entrada, estado, categoria, veredicto, motivos, decidida_at, version_motor)
    VALUES (gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 'ABCDEF1', repeat('a', 64), '{}', 'DECIDIDA', categoria, veredicto, motivos::jsonb, now(), 'motor-correo-v2');
    c := 'OK(sin error)';
  EXCEPTION WHEN OTHERS THEN c := SQLSTATE; END;
  INSERT INTO resultado(caso, esperado, obtenido) VALUES (caso, esperado, c);
END $f$;
SELECT pg_temp.p('INCIERTO RETENER_LIBERABLE con ABSTENCION+POLITICA_RETENER', 'OK(sin error)', 'INCIERTO', 'RETENER_LIBERABLE', '["ABSTENCION","POLITICA_RETENER"]');
SELECT pg_temp.p('INCIERTO RETENER_LIBERABLE sin POLITICA_RETENER', '23514', 'INCIERTO', 'RETENER_LIBERABLE', '["ABSTENCION"]');
SELECT pg_temp.p('INCIERTO RETENER_LIBERABLE sin ABSTENCION', '23514', 'INCIERTO', 'RETENER_LIBERABLE', '["POLITICA_RETENER"]');
SELECT pg_temp.p('INCIERTO con ENTREGAR sigue prohibido', '23514', 'INCIERTO', 'ENTREGAR', '["ABSTENCION","POLITICA_RETENER"]');
SELECT pg_temp.p('INCIERTO con BLOQUEAR sigue prohibido', '23514', 'INCIERTO', 'BLOQUEAR', '["ABSTENCION","POLITICA_RETENER"]');
SELECT pg_temp.p('INCIERTO con RETENER_NO_LIBERABLE sigue prohibido', '23514', 'INCIERTO', 'RETENER_NO_LIBERABLE', '["ABSTENCION","POLITICA_RETENER"]');
SELECT pg_temp.p('LEGITIMO RETENER_LIBERABLE (caso original) sigue valido', 'OK(sin error)', 'LEGITIMO', 'RETENER_LIBERABLE', '["POLITICA_RETENER"]');
SELECT pg_temp.p('LEGITIMO ENTREGAR (caso original) sigue valido', 'OK(sin error)', 'LEGITIMO', 'ENTREGAR', '["IA1_LEGITIMO"]');
SELECT pg_temp.p('SPAM RETENER_LIBERABLE sigue prohibido', '23514', 'SPAM', 'RETENER_LIBERABLE', '["IA1_SPAM"]');
SELECT pg_temp.p('SPAM RETENER_NO_LIBERABLE (caso original) sigue valido', 'OK(sin error)', 'SPAM', 'RETENER_NO_LIBERABLE', '["IA1_SPAM"]');
SELECT pg_temp.p('PHISHING BLOQUEAR (caso original) sigue valido', 'OK(sin error)', 'PHISHING', 'BLOQUEAR', '["IA1_PHISHING"]');
SELECT pg_temp.p('PHISHING RETENER_LIBERABLE sigue prohibido', '23514', 'PHISHING', 'RETENER_LIBERABLE', '["IA1_PHISHING"]');
SELECT caso, esperado, obtenido, CASE WHEN esperado = obtenido THEN 'OK' ELSE '*** DISCREPA ***' END AS veredicto FROM resultado ORDER BY n;
