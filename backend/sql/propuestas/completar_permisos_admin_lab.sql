-- PROPUESTA (NO EJECUTADA): completar al rol ADMIN de UNA organizacion TODOS los permisos del catalogo que le falten (decision del propietario 2026-11-27:
-- el ADMIN de cada organizacion posee todos los permisos empresariales; sustituye la exclusion de CORREO_LIBERAR_DIRECTO). El catalogo `permisos` no contiene
-- permisos de plataforma (SUPERADMIN es otra identidad); el script lo comprueba. Poseer CORREO_LIBERAR_DIRECTO NO habilita la liberacion directa: la politica
-- de la organizacion (doble aprobacion o directa) sigue siendo una configuracion explicita y los guardias del backend y del SMTP no cambian.
-- Efecto esperado hoy en Laboratorio A: +2 filas en rol_permisos (CORREO_LIBERAR_DIRECTO y CORREO_RETENER; ADMIN 35 -> 37), +2 eventos de auditoria.
-- No crea tablas ni permisos; solo escribe rol_permisos del ADMIN de ESA organizacion y auditoria. Una transaccion, idempotente.
-- Uso (3 parametros OBLIGATORIOS). Primero ENSAYO (ensayo=1 termina con ROLLBACK):
--   psql -h localhost -U <usuario> -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -v dominio=lab-brian-a.example -v ensayo=1 -f completar_permisos_admin_lab.sql
\set ON_ERROR_STOP on
\if :{?base_esperada}
\else
  \echo 'Falta -v base_esperada=Incidesec_test. Nada se escribio.'
  \quit
\endif
\if :{?dominio}
\else
  \echo 'Falta -v dominio=<dominio>. Nada se escribio.'
  \quit
\endif
\if :{?ensayo}
\else
  \echo 'Falta -v ensayo=1 (ROLLBACK) o -v ensayo=0 (COMMIT). Nada se escribio.'
  \quit
\endif
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
SELECT set_config('incidesec.base_esperada', :'base_esperada', true);
SELECT set_config('incidesec.dominio', :'dominio', true);

DO $previas$
DECLARE n int;
BEGIN
  IF current_database() <> current_setting('incidesec.base_esperada') OR current_database() <> 'Incidesec_test' THEN RAISE EXCEPTION 'Base efectiva % no admitida (solo Incidesec_test)', current_database(); END IF;
  SELECT count(*) INTO n FROM permisos WHERE codigo ~* '(PLATAFORMA|SUPERADMIN)';
  IF n <> 0 THEN RAISE EXCEPTION 'El catalogo contiene % permiso(s) de plataforma: revisar antes de conceder todo', n; END IF;
  SELECT count(*) INTO n FROM organizaciones WHERE dominio = current_setting('incidesec.dominio') AND deleted_at IS NULL;
  IF n <> 1 THEN RAISE EXCEPTION 'Organizacion %: se esperaba 1 vigente y hay %', current_setting('incidesec.dominio'), n; END IF;
  SELECT count(*) INTO n FROM roles r JOIN organizaciones o ON o.id = r.organizacion_id
   WHERE o.dominio = current_setting('incidesec.dominio') AND o.deleted_at IS NULL AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL;
  IF n <> 1 THEN RAISE EXCEPTION 'Se esperaba 1 rol ADMIN vigente y hay %', n; END IF;
END
$previas$;

CREATE TEMP TABLE objetivo ON COMMIT DROP AS
  SELECT o.id AS organizacion_id, r.id AS rol_id FROM organizaciones o
    JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
   WHERE o.dominio = current_setting('incidesec.dominio') AND o.deleted_at IS NULL;

CREATE TEMP TABLE antes ON COMMIT DROP AS
  SELECT (SELECT count(*) FROM rol_permisos) AS rol_permisos, (SELECT count(*) FROM permisos) AS permisos,
         (SELECT count(*) FROM eventos_auditoria) AS auditoria, (SELECT count(*) FROM roles) AS roles, (SELECT count(*) FROM usuarios) AS usuarios,
         (SELECT count(*) FROM usuario_roles) AS usuario_roles, (SELECT count(*) FROM organizaciones) AS organizaciones,
         (SELECT count(*) FROM rol_permisos WHERE rol_id IN (SELECT rol_id FROM objetivo)) AS admin_permisos,
         (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) AS otros_filas,
         (SELECT md5(coalesce(string_agg(rol_id::text || permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) AS otros_huella;

\echo '--- ANTES: permisos del catalogo que NO tiene el ADMIN'
SELECT p.codigo FROM permisos p WHERE NOT EXISTS (SELECT 1 FROM rol_permisos rp JOIN objetivo t ON t.rol_id = rp.rol_id WHERE rp.permiso_id = p.id) ORDER BY 1;

CREATE TEMP TABLE concedido ON COMMIT DROP AS
  WITH ins AS (
    INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
    SELECT t.organizacion_id, t.rol_id, p.id FROM objetivo t CROSS JOIN permisos p
    ON CONFLICT DO NOTHING RETURNING organizacion_id, rol_id, permiso_id)
  SELECT i.organizacion_id, i.rol_id, p.codigo FROM ins i JOIN permisos p ON p.id = i.permiso_id;

INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT c.organizacion_id, NULL, 'CONCESION_PERMISO_ADMIN_COMPLETO', 'rol', c.rol_id, NULL,
       jsonb_build_object('motivo', 'CONCESION_PERMISO_ADMIN_COMPLETO', 'agregados', jsonb_build_array(c.codigo), 'retirados', '[]'::jsonb), gen_random_uuid()
  FROM concedido c;

DO $posteriores$
DECLARE a antes%ROWTYPE; nuevos int;
BEGIN
  SELECT * INTO a FROM antes; SELECT count(*) INTO nuevos FROM concedido;
  IF (SELECT count(*) FROM rol_permisos) <> a.rol_permisos + nuevos THEN RAISE EXCEPTION 'rol_permisos cambio mas de lo concedido'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id IN (SELECT rol_id FROM objetivo)) <> a.admin_permisos + nuevos THEN RAISE EXCEPTION 'Los permisos del ADMIN no suben exactamente lo concedido'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id IN (SELECT rol_id FROM objetivo)) <> (SELECT count(*) FROM permisos) THEN RAISE EXCEPTION 'El ADMIN no queda con todo el catalogo'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> a.otros_filas
     OR (SELECT md5(coalesce(string_agg(rol_id::text || permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> a.otros_huella
     THEN RAISE EXCEPTION 'Cambio algun otro rol u otra organizacion'; END IF;
  IF (SELECT count(*) FROM permisos) <> a.permisos OR (SELECT count(*) FROM roles) <> a.roles OR (SELECT count(*) FROM usuarios) <> a.usuarios
     OR (SELECT count(*) FROM usuario_roles) <> a.usuario_roles OR (SELECT count(*) FROM organizaciones) <> a.organizaciones
     THEN RAISE EXCEPTION 'Cambio el catalogo, los roles, los usuarios o las organizaciones'; END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + nuevos THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
END
$posteriores$;

\echo '--- DESPUES'
SELECT current_setting('incidesec.dominio') AS organizacion, (SELECT count(*) FROM concedido) AS concedidos_ahora,
       (SELECT count(*) FROM rol_permisos WHERE rol_id IN (SELECT rol_id FROM objetivo)) AS permisos_del_admin, (SELECT count(*) FROM permisos) AS catalogo;
SELECT codigo AS concedido FROM concedido ORDER BY 1;

SELECT :'ensayo' = '1' AS es_ensayo \gset
\if :es_ensayo
  \echo 'ENSAYO: ROLLBACK (no se guardo nada)'
  ROLLBACK;
\else
  \echo 'COMMIT'
  COMMIT;
\endif
