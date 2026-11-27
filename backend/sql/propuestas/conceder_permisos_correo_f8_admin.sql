-- PROPUESTA (NO EJECUTADA): conceder 4 permisos de correo al rol ADMIN de UNA organizacion para poder generar las claves POLITICAS y ORDENES de F8.
-- Permisos (lista FIJA, no parametrizable): CORREO_POLITICAS_GESTIONAR, CORREO_POLITICAS_PUBLICAR, CORREO_LIBERAR_SOLICITAR, CORREO_LIBERAR_APROBAR.
-- NO concede CORREO_LIBERAR_DIRECTO (D-GW-17 lo exige por script aparte y orden expresa) ni CORREO_RETENER, ni nada de otras organizaciones.
-- POR QUE SQL: el rol ADMIN es inmutable por la API y rige el techo de privilegios (nadie puede dar a un rol permisos que no posee); el ADMIN de
-- Laboratorio A se creo antes de V8/V9 y no tiene estos 4. No hay tablas ni permisos nuevos: solo filas de rol_permisos existentes + eventos de auditoria.
--
-- Uso (TRES parametros OBLIGATORIOS; sin ellos psql se detiene antes de escribir). Primero ENSAYO (ensayo=1 termina con ROLLBACK):
--   psql -h localhost -U <usuario> -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -v dominio=lab-brian-a.example -v ensayo=1 -f conceder_permisos_correo_f8_admin.sql
-- Solo con orden expresa y respaldo verificado, el mismo comando con -v ensayo=0 (COMMIT).
-- Una transaccion; idempotente (si ya estan concedidos no cambia ni audita); solo escribe filas de rol_permisos del ADMIN de ESA organizacion y auditoria.
\set ON_ERROR_STOP on
\if :{?base_esperada}
\else
  \echo 'Falta -v base_esperada=Incidesec_test. Nada se escribio.'
  \quit
\endif
\if :{?dominio}
\else
  \echo 'Falta -v dominio=<dominio de la organizacion>. Nada se escribio.'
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
  IF current_database() <> current_setting('incidesec.base_esperada') THEN RAISE EXCEPTION 'Base efectiva % distinta de la esperada %', current_database(), current_setting('incidesec.base_esperada'); END IF;
  IF current_database() <> 'Incidesec_test' THEN RAISE EXCEPTION 'Solo se admite Incidesec_test (base efectiva %)', current_database(); END IF;
  SELECT count(*) INTO n FROM permisos WHERE codigo IN ('CORREO_POLITICAS_GESTIONAR','CORREO_POLITICAS_PUBLICAR','CORREO_LIBERAR_SOLICITAR','CORREO_LIBERAR_APROBAR');
  IF n <> 4 THEN RAISE EXCEPTION 'Faltan permisos en el catalogo (hay % de 4): aplique antes V8/V9', n; END IF;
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
         (SELECT count(*) FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id WHERE rp.rol_id IN (SELECT rol_id FROM objetivo) AND p.codigo = 'CORREO_LIBERAR_DIRECTO') AS admin_directo,
         (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) AS otros_filas,
         (SELECT md5(coalesce(string_agg(rol_id::text || permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) AS otros_huella;

\echo '--- ANTES: permisos CORREO_* del ADMIN de la organizacion'
SELECT p.codigo, EXISTS (SELECT 1 FROM rol_permisos rp JOIN objetivo t ON t.rol_id = rp.rol_id WHERE rp.permiso_id = p.id) AS lo_tiene
  FROM permisos p WHERE p.codigo LIKE 'CORREO\_%' ORDER BY 1;

CREATE TEMP TABLE concedido ON COMMIT DROP AS
  WITH ins AS (
    INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
    SELECT t.organizacion_id, t.rol_id, p.id FROM objetivo t CROSS JOIN permisos p
     WHERE p.codigo IN ('CORREO_POLITICAS_GESTIONAR','CORREO_POLITICAS_PUBLICAR','CORREO_LIBERAR_SOLICITAR','CORREO_LIBERAR_APROBAR')
    ON CONFLICT DO NOTHING RETURNING organizacion_id, rol_id, permiso_id)
  SELECT i.organizacion_id, i.rol_id, p.codigo FROM ins i JOIN permisos p ON p.id = i.permiso_id;

INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT c.organizacion_id, NULL, 'CONCESION_PERMISO_CORREO_F8', 'rol', c.rol_id, NULL,
       jsonb_build_object('motivo', 'CONCESION_PERMISO_CORREO_F8', 'agregados', jsonb_build_array(c.codigo), 'retirados', '[]'::jsonb), gen_random_uuid()
  FROM concedido c;

DO $posteriores$
DECLARE a antes%ROWTYPE; nuevos int;
BEGIN
  SELECT * INTO a FROM antes; SELECT count(*) INTO nuevos FROM concedido;
  IF (SELECT count(*) FROM rol_permisos) <> a.rol_permisos + nuevos THEN RAISE EXCEPTION 'rol_permisos cambio mas de lo concedido'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id IN (SELECT rol_id FROM objetivo)) <> a.admin_permisos + nuevos THEN RAISE EXCEPTION 'Los permisos del ADMIN no suben exactamente lo concedido'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> a.otros_filas
     OR (SELECT md5(coalesce(string_agg(rol_id::text || permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> a.otros_huella
     THEN RAISE EXCEPTION 'Cambio algun otro rol u otra organizacion'; END IF;
  IF (SELECT count(*) FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id WHERE rp.rol_id IN (SELECT rol_id FROM objetivo) AND p.codigo = 'CORREO_LIBERAR_DIRECTO') <> a.admin_directo
     THEN RAISE EXCEPTION 'CORREO_LIBERAR_DIRECTO no debe cambiar'; END IF;
  IF (SELECT count(*) FROM permisos) <> a.permisos OR (SELECT count(*) FROM roles) <> a.roles OR (SELECT count(*) FROM usuarios) <> a.usuarios
     OR (SELECT count(*) FROM usuario_roles) <> a.usuario_roles OR (SELECT count(*) FROM organizaciones) <> a.organizaciones
     THEN RAISE EXCEPTION 'Cambio el catalogo, los roles, los usuarios o las organizaciones'; END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + nuevos THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
END
$posteriores$;

\echo '--- DESPUES: permisos CORREO_* del ADMIN de la organizacion'
SELECT p.codigo, EXISTS (SELECT 1 FROM rol_permisos rp JOIN objetivo t ON t.rol_id = rp.rol_id WHERE rp.permiso_id = p.id) AS lo_tiene
  FROM permisos p WHERE p.codigo LIKE 'CORREO\_%' ORDER BY 1;
SELECT current_setting('incidesec.dominio') AS organizacion, (SELECT count(*) FROM concedido) AS concedidos_ahora,
       (SELECT count(*) FROM rol_permisos WHERE rol_id IN (SELECT rol_id FROM objetivo)) AS permisos_del_admin;

SELECT :'ensayo' = '1' AS es_ensayo \gset
\if :es_ensayo
  \echo 'ENSAYO: ROLLBACK (no se guardo nada)'
  ROLLBACK;
\else
  \echo 'COMMIT'
  COMMIT;
\endif
