-- PROPUESTA (NO EJECUTADA sobre Incidesec_test): conceder IA_USAR e IA_DECIDIR (hito IA, D-IA-12) SOLO a los roles ADMIN de
-- lab-brian-a.example y lab-brian-b.example, para probar la asistencia de IA en el laboratorio.
-- NO es un bootstrap ni una concesion general: no toca usuarios, contrasenas, sesiones, organizaciones ni otros roles.
-- Efecto esperado: +2 filas en rol_permisos por ADMIN (+4 en total), 0 o 2 filas nuevas en permisos (las crean tambien las pruebas),
-- +2 eventos de auditoria (actor NULL). Idempotente: la segunda ejecucion no cambia nada.
-- Uso (base esperada OBLIGATORIA):
--   psql -h localhost -U <usuario> -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f conceder_permisos_ia_lab.sql

\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
SELECT set_config('incidesec.base_esperada', :'base_esperada', true);

DO $previas$
DECLARE d text; n int;
BEGIN
  IF current_database() <> current_setting('incidesec.base_esperada') THEN
    RAISE EXCEPTION 'Base efectiva % distinta de la esperada %', current_database(), current_setting('incidesec.base_esperada');
  END IF;
  IF current_database() = 'incidesec_dev' THEN RAISE EXCEPTION 'Prohibido sobre incidesec_dev'; END IF;
  FOREACH d IN ARRAY ARRAY['lab-brian-a.example','lab-brian-b.example'] LOOP
    SELECT count(*) INTO n FROM organizaciones o JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
     WHERE o.dominio = d AND o.deleted_at IS NULL;
    IF n <> 1 THEN RAISE EXCEPTION 'Organizacion % : se esperaba 1 rol ADMIN vigente y hay %', d, n; END IF;
  END LOOP;
END
$previas$;

CREATE TEMP TABLE objetivo ON COMMIT DROP AS
  SELECT o.dominio, o.id AS organizacion_id, r.id AS rol_id
    FROM organizaciones o JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
   WHERE o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND o.deleted_at IS NULL;
CREATE TEMP TABLE antes ON COMMIT DROP AS
  SELECT (SELECT count(*) FROM rol_permisos) AS rol_permisos, (SELECT count(*) FROM eventos_auditoria) AS auditoria,
         (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) AS otros,
         (SELECT md5(coalesce(string_agg(rol_id::text||permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos
           WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) AS huella_otros,
         (SELECT count(*) FROM usuarios) AS usuarios, (SELECT count(*) FROM roles) AS roles, (SELECT count(*) FROM organizaciones) AS organizaciones;

-- Descripciones identicas a Permisos.java
INSERT INTO permisos (codigo, descripcion) VALUES
  ('IA_USAR', 'Solicitar sugerencias de IA (clasificacion, similares, resumen) y usar el asistente sobre datos autorizados'),
  ('IA_DECIDIR', 'Aceptar, modificar o rechazar sugerencias de IA con motivo registrado')
ON CONFLICT (codigo) DO NOTHING;

CREATE TEMP TABLE concedido ON COMMIT DROP AS
  WITH ins AS (
    INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
    SELECT t.organizacion_id, t.rol_id, p.id FROM objetivo t CROSS JOIN permisos p WHERE p.codigo IN ('IA_USAR','IA_DECIDIR')
    ON CONFLICT DO NOTHING RETURNING organizacion_id, rol_id, permiso_id)
  SELECT i.organizacion_id, i.rol_id, p.codigo FROM ins i JOIN permisos p ON p.id = i.permiso_id;

INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT c.organizacion_id, NULL, 'CONCESION_PERMISOS_IA', 'rol', c.rol_id, NULL,
       jsonb_build_object('motivo', 'CONCESION_PERMISOS_IA', 'agregados', jsonb_agg(c.codigo ORDER BY c.codigo), 'retirados', '[]'::jsonb), gen_random_uuid()
  FROM concedido c GROUP BY c.organizacion_id, c.rol_id;

DO $posteriores$
DECLARE a antes%ROWTYPE; nuevos int;
BEGIN
  SELECT * INTO a FROM antes;
  SELECT count(*) INTO nuevos FROM concedido;
  IF (SELECT count(*) FROM objetivo t JOIN rol_permisos rp ON rp.rol_id = t.rol_id JOIN permisos p ON p.id = rp.permiso_id
       WHERE p.codigo IN ('IA_USAR','IA_DECIDIR')) <> 4 THEN RAISE EXCEPTION 'Cada ADMIN objetivo debe quedar con IA_USAR e IA_DECIDIR'; END IF;
  IF (SELECT count(*) FROM rol_permisos) <> a.rol_permisos + nuevos THEN RAISE EXCEPTION 'rol_permisos cambio mas de lo concedido'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> a.otros
     OR (SELECT md5(coalesce(string_agg(rol_id::text||permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos
          WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> a.huella_otros THEN
    RAISE EXCEPTION 'Cambiaron permisos de roles que no son los ADMIN objetivo';
  END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + (SELECT count(DISTINCT rol_id) FROM concedido) THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
  IF (SELECT count(*) FROM usuarios) <> a.usuarios OR (SELECT count(*) FROM roles) <> a.roles OR (SELECT count(*) FROM organizaciones) <> a.organizaciones THEN
    RAISE EXCEPTION 'Cambiaron usuarios, roles u organizaciones';
  END IF;
END
$posteriores$;

SELECT t.dominio, (SELECT count(*) FROM concedido c WHERE c.rol_id = t.rol_id) AS concedidos_ahora FROM objetivo t ORDER BY t.dominio;
COMMIT;
