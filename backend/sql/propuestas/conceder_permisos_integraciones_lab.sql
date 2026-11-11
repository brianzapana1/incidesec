-- PROPUESTA (NO EJECUTADA sobre Incidesec_test): conceder 9 permisos de integraciones -- FUENTES_LEER, FUENTES_GESTIONAR, SENALES_LEER,
-- SENALES_REVISAR, SENALES_ASOCIAR, SENALES_LEER_CONTENIDO, AGENTES_LEER, AGENTES_SOLICITAR y AGENTES_APROBAR (catalogo final de 29) -- SOLO a
-- los roles ADMIN de lab-brian-a.example y lab-brian-b.example (sustituye a conceder_permisos_fuentes.sql, que no cubria AGENTES_*).
-- NO es un bootstrap ni una concesion general: no toca usuarios, contrasenas, sesiones, organizaciones ni otros roles, y no concede nada a otras organizaciones.
-- Estado real el 2026-11-10: el catalogo ya tiene los 29 codigos (los crearon las pruebas); los 2 ADMIN tienen 20 permisos base cada uno.
-- Hito IA (2026-11-10): las pruebas agregan IA_USAR e IA_DECIDIR al catalogo (31); se excluyen de los permisos 'base' y este script no los concede.
-- Efecto esperado en Incidesec_test: +18 filas en rol_permisos (9 por ADMIN), 0 filas nuevas en permisos, +2 eventos de auditoria (actor NULL).
-- Uso (la base esperada es un parametro OBLIGATORIO; sin el, psql falla antes de escribir):
--   psql -h localhost -U <usuario> -d Incidesec_test -X -v ON_ERROR_STOP=1 -v base_esperada=Incidesec_test -f conceder_permisos_integraciones_lab.sql
-- Una sola transaccion: cualquier verificacion que falle hace ROLLBACK total. Idempotente: la segunda ejecucion no cambia nada.

\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
SELECT set_config('incidesec.base_esperada', :'base_esperada', true);

-- 1) Verificaciones previas: abortan si el estado no es el esperado
-- Permisos "base" = los que NO son FUENTES_* ni SENALES_* (20).
DO $previas$
DECLARE
  d text; n int; v_org uuid; v_rol uuid; v_base int;
BEGIN
  IF current_database() <> current_setting('incidesec.base_esperada') THEN
    RAISE EXCEPTION 'Base efectiva % distinta de la esperada %', current_database(), current_setting('incidesec.base_esperada');
  END IF;
  IF current_database() = 'incidesec_dev' THEN RAISE EXCEPTION 'Prohibido sobre incidesec_dev'; END IF;
  IF to_regclass('public.rol_permisos') IS NULL OR to_regclass('public.eventos_auditoria') IS NULL THEN
    RAISE EXCEPTION 'Faltan tablas del esquema de seguridad';
  END IF;
  SELECT count(*) INTO n FROM permisos WHERE codigo !~ '^(FUENTES|SENALES|AGENTES|IA)_';
  IF n <> 20 THEN RAISE EXCEPTION 'Se esperaban 20 permisos base y hay %', n; END IF;
  FOREACH d IN ARRAY ARRAY['lab-brian-a.example','lab-brian-b.example'] LOOP
    SELECT count(*) INTO n FROM organizaciones WHERE dominio = d AND deleted_at IS NULL;
    IF n <> 1 THEN RAISE EXCEPTION 'Organizacion % : se esperaba 1 vigente y hay %', d, n; END IF;
    SELECT id INTO v_org FROM organizaciones WHERE dominio = d AND deleted_at IS NULL;
    SELECT count(*) INTO n FROM roles WHERE organizacion_id = v_org AND upper(codigo) = 'ADMIN' AND deleted_at IS NULL;
    IF n <> 1 THEN RAISE EXCEPTION 'Organizacion % : se esperaba 1 rol ADMIN vigente y hay %', d, n; END IF;
    SELECT id INTO v_rol FROM roles WHERE organizacion_id = v_org AND upper(codigo) = 'ADMIN' AND deleted_at IS NULL;
    SELECT count(*) INTO v_base FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id
     WHERE rp.organizacion_id = v_org AND rp.rol_id = v_rol AND p.codigo !~ '^(FUENTES|SENALES|AGENTES|IA)_';
    IF v_base <> 20 THEN RAISE EXCEPTION 'ADMIN de % : se esperaban 20 permisos base y tiene %', d, v_base; END IF;
  END LOOP;
END
$previas$;

-- 2) Instantanea de lo que NO debe cambiar (todo rol_permisos de roles que no sean los 2 ADMIN objetivo)
CREATE TEMP TABLE objetivo ON COMMIT DROP AS
  SELECT o.dominio, o.id AS organizacion_id, r.id AS rol_id
    FROM organizaciones o JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
   WHERE o.dominio IN ('lab-brian-a.example','lab-brian-b.example') AND o.deleted_at IS NULL;
CREATE TEMP TABLE antes_otros ON COMMIT DROP AS
  SELECT count(*) AS filas, md5(coalesce(string_agg(rol_id::text||permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) AS huella
    FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo);
CREATE TEMP TABLE antes_global ON COMMIT DROP AS
  SELECT (SELECT count(*) FROM permisos) AS permisos, (SELECT count(*) FROM rol_permisos) AS rol_permisos,
         (SELECT count(*) FROM eventos_auditoria) AS auditoria, (SELECT count(*) FROM usuarios) AS usuarios,
         (SELECT count(*) FROM usuario_roles) AS usuario_roles, (SELECT count(*) FROM roles) AS roles,
         (SELECT count(*) FROM organizaciones) AS organizaciones;

-- 3) Catalogo global: solo los permisos que falten (ON CONFLICT DO NOTHING).
--    VERIFICAR que las descripciones coincidan con Permisos.java; la de SENALES_LEER_CONTENIDO es provisional si aun no existe alli.
INSERT INTO permisos (codigo, descripcion) VALUES
  ('FUENTES_LEER', 'Consultar las fuentes de integracion de la organizacion'),
  ('FUENTES_GESTIONAR', 'Registrar, modificar, activar y desactivar fuentes de integracion'),
  ('SENALES_LEER', 'Consultar la bandeja y el detalle tecnico de las senales de la organizacion'),
  ('SENALES_REVISAR', 'Marcar senales como revisadas, descartarlas, marcarlas como falso positivo o reabrirlas'),
  ('SENALES_ASOCIAR', 'Asociar y desasociar senales de incidentes de la organizacion'),
  ('SENALES_LEER_CONTENIDO', 'Ver el contenido sensible de las senales: remitentes, destinatarios, asuntos, payload y detalle tecnico completo'),
  ('AGENTES_LEER', 'Consultar los agentes Wazuh de la organizacion y su estado de vinculacion'),
  ('AGENTES_SOLICITAR', 'Solicitar la vinculacion de un agente Wazuh y asociarlo a un activo'),
  ('AGENTES_APROBAR', 'Aprobar, rechazar o revocar la vinculacion de agentes Wazuh')
ON CONFLICT (codigo) DO NOTHING;

-- 4) Concesion de los 6 permisos solo a los 2 roles ADMIN objetivo, con auditoria (actor NULL) solo si realmente se inserto algo
CREATE TEMP TABLE concedido ON COMMIT DROP AS
  WITH ins AS (
    INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
    SELECT t.organizacion_id, t.rol_id, p.id FROM objetivo t CROSS JOIN permisos p
     WHERE p.codigo IN ('FUENTES_LEER','FUENTES_GESTIONAR','SENALES_LEER','SENALES_REVISAR','SENALES_ASOCIAR','SENALES_LEER_CONTENIDO','AGENTES_LEER','AGENTES_SOLICITAR','AGENTES_APROBAR')
    ON CONFLICT DO NOTHING
    RETURNING organizacion_id, rol_id, permiso_id)
  SELECT i.organizacion_id, i.rol_id, p.codigo FROM ins i JOIN permisos p ON p.id = i.permiso_id;

CREATE TEMP TABLE correlacion ON COMMIT DROP AS SELECT gen_random_uuid() AS id;
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT c.organizacion_id, NULL, 'CONCESION_PERMISOS_INTEGRACIONES', 'rol', c.rol_id, NULL,
       jsonb_build_object('motivo', 'CONCESION_PERMISOS_INTEGRACIONES', 'agregados', jsonb_agg(c.codigo ORDER BY c.codigo), 'retirados', '[]'::jsonb),
       (SELECT id FROM correlacion)
  FROM concedido c GROUP BY c.organizacion_id, c.rol_id;

-- 5) Verificaciones posteriores (dentro de la misma transaccion; si fallan, ROLLBACK total)
DO $posteriores$
DECLARE n int; a antes_global%ROWTYPE; o antes_otros%ROWTYPE; hoy_o record; nuevos int;
BEGIN
  SELECT * INTO a FROM antes_global; SELECT * INTO o FROM antes_otros;
  SELECT count(*) INTO nuevos FROM concedido;
  FOR hoy_o IN SELECT t.dominio, count(*) FILTER (WHERE p.codigo !~ '^IA_') AS total, count(*) FILTER (WHERE p.codigo ~ '^(FUENTES|SENALES|AGENTES)_') AS fuentes
                 FROM objetivo t JOIN rol_permisos rp ON rp.rol_id = t.rol_id JOIN permisos p ON p.id = rp.permiso_id GROUP BY t.dominio LOOP
    IF hoy_o.total <> 29 OR hoy_o.fuentes <> 9 THEN RAISE EXCEPTION 'ADMIN de %: total % y FUENTES/SENALES % (se esperaba 29 y 9)', hoy_o.dominio, hoy_o.total, hoy_o.fuentes; END IF;
  END LOOP;
  -- Desde el hito IA el catalogo puede tener tambien IA_USAR e IA_DECIDIR (los insertan las pruebas): solo se exige que no se agregue nada ajeno.
  IF (SELECT count(*) FROM permisos) NOT BETWEEN a.permisos AND a.permisos + 9 THEN RAISE EXCEPTION 'El catalogo cambio mas de lo esperado'; END IF;
  IF (SELECT count(*) FROM rol_permisos) <> a.rol_permisos + nuevos THEN RAISE EXCEPTION 'rol_permisos cambio mas de lo concedido'; END IF;
  IF (SELECT count(*) FROM rol_permisos WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> o.filas
     OR (SELECT md5(coalesce(string_agg(rol_id::text||permiso_id::text, ',' ORDER BY rol_id, permiso_id), '')) FROM rol_permisos
          WHERE rol_id NOT IN (SELECT rol_id FROM objetivo)) <> o.huella THEN
    RAISE EXCEPTION 'Cambiaron permisos de roles que no son los ADMIN objetivo';
  END IF;
  IF (SELECT count(*) FROM eventos_auditoria) <> a.auditoria + (SELECT count(DISTINCT rol_id) FROM concedido) THEN RAISE EXCEPTION 'Auditoria inesperada'; END IF;
  IF (SELECT count(*) FROM usuarios) <> a.usuarios OR (SELECT count(*) FROM usuario_roles) <> a.usuario_roles
     OR (SELECT count(*) FROM roles) <> a.roles OR (SELECT count(*) FROM organizaciones) <> a.organizaciones THEN
    RAISE EXCEPTION 'Cambiaron usuarios, usuario_roles, roles u organizaciones';
  END IF;
END
$posteriores$;

SELECT t.dominio, t.rol_id, (SELECT count(*) FROM rol_permisos rp WHERE rp.rol_id = t.rol_id) AS permisos_del_admin,
       (SELECT count(*) FROM concedido c WHERE c.rol_id = t.rol_id) AS concedidos_ahora
  FROM objetivo t ORDER BY t.dominio;
COMMIT;
