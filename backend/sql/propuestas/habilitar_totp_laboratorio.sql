-- PROPUESTA (NO EJECUTADA sobre Incidesec_test): habilitar TOTP (totp_permitido = TRUE) SOLO para las organizaciones
-- lab-brian-a.example y lab-brian-b.example. NO toca mfa_obligatorio (debe seguir FALSE), ni correo_otp_permitido, ni otras
-- organizaciones ni otras columnas (salvo updated_at). No crea filas de politica: si falta la de A, aborta.
-- A (lab-brian-a.example) es OBLIGATORIA: 1 fila de politica y mfa_obligatorio FALSE o aborta. B (lab-brian-b.example) es OPCIONAL:
-- sin fila se omite con RAISE NOTICE (sin abortar ni crear); con fila y mfa_obligatorio TRUE aborta.
-- Requiere autorizacion expresa y respaldo verificado (docs/arquitectura/PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md).
--
-- Uso (base esperada = parametro OBLIGATORIO; sin el, psql falla antes de escribir):
--   psql -h localhost -U postgres -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f habilitar_totp_laboratorio.sql
-- Una transaccion; idempotente (segunda ejecucion: 0 filas cambiadas y 0 eventos de auditoria).
--
-- REVERSION (ejecutar aparte, con autorizacion): ver el bloque al final del archivo (comentado).

\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
SELECT set_config('incidesec.base_esperada', :'base_esperada', true);

DO $previas$
DECLARE d text; n int; v_org uuid; v_mfa boolean;
BEGIN
  IF current_database() <> current_setting('incidesec.base_esperada') THEN
    RAISE EXCEPTION 'Base efectiva % distinta de la esperada %', current_database(), current_setting('incidesec.base_esperada');
  END IF;
  IF current_database() = 'incidesec_dev' THEN RAISE EXCEPTION 'Prohibido sobre incidesec_dev'; END IF;
  IF to_regclass('public.politicas_autenticacion') IS NULL OR to_regclass('public.eventos_auditoria') IS NULL THEN
    RAISE EXCEPTION 'Faltan tablas politicas_autenticacion o eventos_auditoria';
  END IF;
  FOREACH d IN ARRAY ARRAY['lab-brian-a.example','lab-brian-b.example'] LOOP
    SELECT count(*) INTO n FROM organizaciones WHERE dominio = d AND deleted_at IS NULL;
    IF n <> 1 THEN RAISE EXCEPTION 'Organizacion % : se esperaba 1 vigente y hay %', d, n; END IF;
    SELECT id INTO v_org FROM organizaciones WHERE dominio = d AND deleted_at IS NULL;
    SELECT count(*) INTO n FROM politicas_autenticacion WHERE organizacion_id = v_org;
    IF n = 0 AND d = 'lab-brian-b.example' THEN
      RAISE NOTICE 'Organizacion % sin fila de politica: se omite (no se crea; rige el valor por defecto totp_permitido=false)', d;
      CONTINUE;
    END IF;
    IF n <> 1 THEN RAISE EXCEPTION 'Organizacion % : se esperaba exactamente 1 fila de politica y hay % (este script no la crea)', d, n; END IF;
    SELECT mfa_obligatorio INTO v_mfa FROM politicas_autenticacion WHERE organizacion_id = v_org;
    IF v_mfa THEN RAISE EXCEPTION 'Organizacion % tiene mfa_obligatorio = TRUE: no se modifica', d; END IF;
  END LOOP;
END
$previas$;

CREATE TEMP TABLE objetivo ON COMMIT DROP AS
  SELECT o.dominio, o.id AS organizacion_id FROM organizaciones o
  JOIN politicas_autenticacion p0 ON p0.organizacion_id = o.id
   WHERE o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND o.deleted_at IS NULL;
-- Huella de todo lo ajeno (otras organizaciones) y de las columnas que no se deben tocar
CREATE TEMP TABLE antes ON COMMIT DROP AS
  SELECT (SELECT count(*) FROM politicas_autenticacion) AS filas,
         (SELECT count(*) FROM eventos_auditoria) AS auditoria,
         (SELECT md5(coalesce(string_agg(pa::text, ',' ORDER BY pa.organizacion_id), '')) FROM politicas_autenticacion pa
           WHERE pa.organizacion_id NOT IN (SELECT organizacion_id FROM objetivo)) AS huella_otras,
         (SELECT md5(coalesce(string_agg(pa.organizacion_id::text||pa.mfa_obligatorio::text||pa.correo_otp_permitido::text, ',' ORDER BY pa.organizacion_id), ''))
            FROM politicas_autenticacion pa WHERE pa.organizacion_id IN (SELECT organizacion_id FROM objetivo)) AS huella_cols;

CREATE TEMP TABLE cambiado ON COMMIT DROP AS
  WITH upd AS (
    UPDATE politicas_autenticacion pa SET totp_permitido = TRUE, updated_at = now()
     WHERE pa.organizacion_id IN (SELECT organizacion_id FROM objetivo) AND pa.totp_permitido IS DISTINCT FROM TRUE
    RETURNING pa.organizacion_id)
  SELECT organizacion_id FROM upd;

CREATE TEMP TABLE correlacion ON COMMIT DROP AS SELECT gen_random_uuid() AS id;
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT c.organizacion_id, NULL, 'HABILITAR_TOTP_LABORATORIO', 'politica_autenticacion', c.organizacion_id,
       '{"totp_permitido":false}'::jsonb, '{"totp_permitido":true}'::jsonb, (SELECT id FROM correlacion)
  FROM cambiado c;

DO $posteriores$
DECLARE a antes%ROWTYPE; n int;
BEGIN
  SELECT * INTO a FROM antes;
  SELECT count(*) INTO n FROM objetivo o JOIN politicas_autenticacion pa ON pa.organizacion_id = o.organizacion_id
   WHERE pa.totp_permitido AND NOT pa.mfa_obligatorio;
  IF n <> (SELECT count(*) FROM objetivo) THEN RAISE EXCEPTION 'Se esperaban % politicas con totp_permitido y sin mfa_obligatorio y hay %', (SELECT count(*) FROM objetivo), n; END IF;
  IF NOT EXISTS (SELECT 1 FROM objetivo WHERE dominio = 'lab-brian-a.example') THEN RAISE EXCEPTION 'Falta lab-brian-a.example en el objetivo'; END IF;
  IF (SELECT count(*) FROM politicas_autenticacion) <> a.filas THEN RAISE EXCEPTION 'Cambio el numero de politicas'; END IF;
  IF (SELECT md5(coalesce(string_agg(pa::text, ',' ORDER BY pa.organizacion_id), '')) FROM politicas_autenticacion pa
       WHERE pa.organizacion_id NOT IN (SELECT organizacion_id FROM objetivo)) <> a.huella_otras THEN
    RAISE EXCEPTION 'Cambiaron politicas de otras organizaciones';
  END IF;
  IF (SELECT md5(coalesce(string_agg(pa.organizacion_id::text||pa.mfa_obligatorio::text||pa.correo_otp_permitido::text, ',' ORDER BY pa.organizacion_id), ''))
        FROM politicas_autenticacion pa WHERE pa.organizacion_id IN (SELECT organizacion_id FROM objetivo)) <> a.huella_cols THEN
    RAISE EXCEPTION 'Cambiaron mfa_obligatorio o correo_otp_permitido';
  END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + (SELECT count(*) FROM cambiado) THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
END
$posteriores$;

SELECT o.dominio, pa.totp_permitido, pa.mfa_obligatorio, pa.correo_otp_permitido,
       (SELECT count(*) FROM cambiado c WHERE c.organizacion_id = o.organizacion_id) AS cambiada_ahora
  FROM objetivo o JOIN politicas_autenticacion pa ON pa.organizacion_id = o.organizacion_id ORDER BY o.dominio;
COMMIT;

-- ===================== REVERSION (ejecutar como archivo aparte o pegar; misma forma de invocacion) =====================
-- Solo A y B (las que tengan fila): totp_permitido = FALSE (respeta ck_politicas_auth_mfa_posible: aborta si mfa_obligatorio = TRUE y no hay otro factor).
-- \set ON_ERROR_STOP on
-- BEGIN;
-- SELECT set_config('incidesec.base_esperada', :'base_esperada', true);
-- DO $r$ BEGIN
--   IF current_database() <> current_setting('incidesec.base_esperada') OR current_database() = 'incidesec_dev' THEN RAISE EXCEPTION 'Base inesperada'; END IF;
-- END $r$;
-- CREATE TEMP TABLE correlacion_r ON COMMIT DROP AS SELECT gen_random_uuid() AS id;
-- CREATE TEMP TABLE revertido ON COMMIT DROP AS
--   WITH upd AS (
--     UPDATE politicas_autenticacion pa SET totp_permitido = FALSE, updated_at = now()
--       FROM organizaciones o
--      WHERE o.id = pa.organizacion_id AND o.deleted_at IS NULL
--        AND o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND pa.totp_permitido
--     RETURNING pa.organizacion_id)
--   SELECT organizacion_id FROM upd;
-- INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
-- SELECT organizacion_id, NULL, 'REVERTIR_TOTP_LABORATORIO', 'politica_autenticacion', organizacion_id,
--        '{"totp_permitido":true}'::jsonb, '{"totp_permitido":false}'::jsonb, (SELECT id FROM correlacion_r) FROM revertido;
-- SELECT count(*) AS revertidas FROM revertido;
-- COMMIT;
