-- Concede CORREO_LIBERAR_DIRECTO (V9) al rol ADMIN de UNA organizacion. NO EJECUTADO. Requiere V9 aplicada y autorizacion expresa.
-- POR QUE SQL: el rol ADMIN es inmutable por la API y un operador no puede dar permisos que el mismo no tiene (techo de privilegios): ni ADMIN ni un rol nuevo
-- pueden recibir desde React un permiso que nadie tiene aun. Por eso este script, acotado a 1 rol de 1 organizacion.
--
-- Uso (ambos parametros OBLIGATORIOS; sin ellos psql falla antes de escribir):
--   psql -h localhost -U postgres -d incidesec_staging -X -v ON_ERROR_STOP=1 -v base_esperada=incidesec_staging -v dominio=<dominio-de-la-organizacion> -f conceder_liberar_directo_admin.sql
-- Una transaccion; idempotente (la segunda ejecucion no cambia nada ni audita); toca solo la fila rol_permisos del ADMIN de ESA organizacion y deja un evento de auditoria.
\set ON_ERROR_STOP on
BEGIN;
SELECT set_config('incidesec.base_esperada', :'base_esperada', true);
SELECT set_config('incidesec.dominio', :'dominio', true);

DO $previas$
DECLARE n int;
BEGIN
  IF current_database() <> current_setting('incidesec.base_esperada') THEN RAISE EXCEPTION 'Base efectiva % distinta de la esperada %', current_database(), current_setting('incidesec.base_esperada'); END IF;
  IF current_database() = 'incidesec_dev' THEN RAISE EXCEPTION 'Prohibido sobre incidesec_dev'; END IF;
  IF NOT EXISTS (SELECT 1 FROM permisos WHERE codigo = 'CORREO_LIBERAR_DIRECTO') THEN RAISE EXCEPTION 'Falta el permiso CORREO_LIBERAR_DIRECTO: aplique antes V9'; END IF;
  SELECT count(*) INTO n FROM organizaciones WHERE dominio = current_setting('incidesec.dominio') AND deleted_at IS NULL;
  IF n <> 1 THEN RAISE EXCEPTION 'Organizacion %: se esperaba 1 vigente y hay %', current_setting('incidesec.dominio'), n; END IF;
  SELECT count(*) INTO n FROM roles r JOIN organizaciones o ON o.id = r.organizacion_id
   WHERE o.dominio = current_setting('incidesec.dominio') AND o.deleted_at IS NULL AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL;
  IF n <> 1 THEN RAISE EXCEPTION 'Se esperaba 1 rol ADMIN vigente y hay %', n; END IF;
END
$previas$;

CREATE TEMP TABLE antes ON COMMIT DROP AS
  SELECT (SELECT count(*) FROM rol_permisos) AS rol_permisos, (SELECT count(*) FROM permisos) AS permisos, (SELECT count(*) FROM eventos_auditoria) AS auditoria;

CREATE TEMP TABLE concedido ON COMMIT DROP AS
  WITH objetivo AS (
    SELECT o.id AS organizacion_id, r.id AS rol_id FROM organizaciones o JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
     WHERE o.dominio = current_setting('incidesec.dominio') AND o.deleted_at IS NULL),
  ins AS (
    INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
    SELECT t.organizacion_id, t.rol_id, p.id FROM objetivo t CROSS JOIN permisos p WHERE p.codigo = 'CORREO_LIBERAR_DIRECTO'
    ON CONFLICT DO NOTHING RETURNING organizacion_id, rol_id)
  SELECT organizacion_id, rol_id FROM ins;

INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT c.organizacion_id, NULL, 'CONCESION_PERMISO_LIBERAR_DIRECTO', 'rol', c.rol_id, NULL,
       jsonb_build_object('motivo', 'CONCESION_PERMISO_LIBERAR_DIRECTO', 'agregados', jsonb_build_array('CORREO_LIBERAR_DIRECTO'), 'retirados', '[]'::jsonb), gen_random_uuid()
  FROM concedido c;

DO $posteriores$
DECLARE a antes%ROWTYPE; nuevos int;
BEGIN
  SELECT * INTO a FROM antes; SELECT count(*) INTO nuevos FROM concedido;
  IF (SELECT count(*) FROM rol_permisos) <> a.rol_permisos + nuevos THEN RAISE EXCEPTION 'rol_permisos cambio mas de lo concedido'; END IF;
  IF (SELECT count(*) FROM permisos) <> a.permisos THEN RAISE EXCEPTION 'El catalogo de permisos cambio'; END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + nuevos THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
END
$posteriores$;

SELECT current_setting('incidesec.dominio') AS organizacion, (SELECT count(*) FROM concedido) AS concedidos_ahora;
COMMIT;
