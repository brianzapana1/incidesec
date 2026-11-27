-- REVERSION (NO EJECUTADA) de conceder_permisos_correo_f8_admin.sql: retira del ADMIN de UNA organizacion SOLO los permisos que ese script concedio
-- (los que tienen un evento de auditoria 'CONCESION_PERMISO_CORREO_F8' para ese rol). No retira permisos concedidos por otra via, no toca otras
-- organizaciones ni roles y deja un evento 'REVERSION_PERMISO_CORREO_F8'. Es DATOS (filas de rol_permisos), no estructura. Requiere respaldo verificado.
-- Uso: igual que la concesion, con -v ensayo=1 (ROLLBACK) primero.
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
  \echo 'Falta -v ensayo=1 o 0. Nada se escribio.'
  \quit
\endif
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
SELECT set_config('incidesec.base_esperada', :'base_esperada', true);
SELECT set_config('incidesec.dominio', :'dominio', true);
DO $previas$
BEGIN
  IF current_database() <> current_setting('incidesec.base_esperada') OR current_database() <> 'Incidesec_test' THEN RAISE EXCEPTION 'Base efectiva % no admitida', current_database(); END IF;
  IF (SELECT count(*) FROM organizaciones WHERE dominio = current_setting('incidesec.dominio') AND deleted_at IS NULL) <> 1 THEN RAISE EXCEPTION 'Organizacion no unica'; END IF;
END
$previas$;
CREATE TEMP TABLE objetivo ON COMMIT DROP AS
  SELECT o.id AS organizacion_id, r.id AS rol_id FROM organizaciones o JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
   WHERE o.dominio = current_setting('incidesec.dominio') AND o.deleted_at IS NULL;
CREATE TEMP TABLE antes ON COMMIT DROP AS
  SELECT (SELECT count(*) FROM rol_permisos) AS rol_permisos, (SELECT count(*) FROM eventos_auditoria) AS auditoria;
CREATE TEMP TABLE retirar ON COMMIT DROP AS
  SELECT t.organizacion_id, t.rol_id, p.id AS permiso_id, p.codigo
    FROM objetivo t JOIN permisos p ON p.codigo IN ('CORREO_POLITICAS_GESTIONAR','CORREO_POLITICAS_PUBLICAR','CORREO_LIBERAR_SOLICITAR','CORREO_LIBERAR_APROBAR')
   WHERE EXISTS (SELECT 1 FROM rol_permisos rp WHERE rp.rol_id = t.rol_id AND rp.permiso_id = p.id)
     AND EXISTS (SELECT 1 FROM eventos_auditoria e WHERE e.organizacion_id = t.organizacion_id AND e.entidad_id = t.rol_id
                    AND e.accion = 'CONCESION_PERMISO_CORREO_F8' AND e.despues -> 'agregados' ? p.codigo);
DELETE FROM rol_permisos rp USING retirar r WHERE rp.rol_id = r.rol_id AND rp.permiso_id = r.permiso_id;
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT r.organizacion_id, NULL, 'REVERSION_PERMISO_CORREO_F8', 'rol', r.rol_id, NULL,
       jsonb_build_object('motivo', 'REVERSION_PERMISO_CORREO_F8', 'agregados', '[]'::jsonb, 'retirados', jsonb_build_array(r.codigo)), gen_random_uuid() FROM retirar r;
DO $posteriores$
DECLARE a antes%ROWTYPE; n int;
BEGIN
  SELECT * INTO a FROM antes; SELECT count(*) INTO n FROM retirar;
  IF (SELECT count(*) FROM rol_permisos) <> a.rol_permisos - n THEN RAISE EXCEPTION 'rol_permisos cambio mas de lo retirado'; END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + n THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
END
$posteriores$;
SELECT current_setting('incidesec.dominio') AS organizacion, (SELECT count(*) FROM retirar) AS retirados_ahora;
SELECT :'ensayo' = '1' AS es_ensayo \gset
\if :es_ensayo
  \echo 'ENSAYO: ROLLBACK (no se guardo nada)'
  ROLLBACK;
\else
  \echo 'COMMIT'
  COMMIT;
\endif
