-- INCIDESEC | O03 CONCEDER SEGURIDAD_LEER / SEGURIDAD_CONFIGURAR AL ROL ADMIN DE LABORATORIO (lab-brian-a.example, lab-brian-b.example)
-- ESTADO: EJECUTADO el 2026-11-09 en Incidesec_test (autorizado por el usuario; respaldo verificado Incidesec_test_20261109_153212.dump, ensayo con ROLLBACK
-- previo; efecto real: +4 filas en rol_permisos, +2 en eventos_auditoria, sin otros cambios). Idempotente: volver a ejecutarlo no duplica nada.
-- Solo datos (sin cambios de esquema), solo Incidesec_test, solo esas dos organizaciones. Idempotente.
-- Motivo: la API no puede asignar permisos al rol ADMIN (ROL_PROTEGIDO) y las BD existentes no reciben los permisos nuevos sin bootstrap.
-- Efecto: el ADMIN de cada organizacion puede consultar (SEGURIDAD_LEER) y modificar (SEGURIDAD_CONFIGURAR) la politica de su propia organizacion.
-- No activa MFA ni rotacion: la politica por defecto no cambia.
-- Ejecutar: psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -f <este archivo>
BEGIN;

DO $$
BEGIN
  IF current_database() <> 'Incidesec_test' THEN
    RAISE EXCEPTION 'Base no permitida: % (se esperaba Incidesec_test)', current_database();
  END IF;
END $$;

-- 1) Catalogo global (descripciones exactas de Permisos.java)
INSERT INTO permisos (codigo, descripcion) VALUES
  ('SEGURIDAD_LEER', 'Consultar la politica de autenticacion de la organizacion'),
  ('SEGURIDAD_CONFIGURAR', 'Modificar la politica de autenticacion de la organizacion')
ON CONFLICT (codigo) DO NOTHING;

-- 2) Concesion + auditoria (solo filas realmente nuevas)
WITH nuevos AS (
  INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
  SELECT o.id, r.id, p.id
    FROM organizaciones o
    JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
    JOIN permisos p ON p.codigo IN ('SEGURIDAD_LEER', 'SEGURIDAD_CONFIGURAR')
   WHERE lower(o.dominio) IN ('lab-brian-a.example', 'lab-brian-b.example') AND o.deleted_at IS NULL
  ON CONFLICT DO NOTHING
  RETURNING organizacion_id, rol_id, permiso_id
)
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id)
SELECT n.organizacion_id, NULL, 'PERMISOS_CONCEDIDOS_SQL', 'roles', n.rol_id,
       jsonb_build_object('permisos', jsonb_agg(p.codigo ORDER BY p.codigo), 'motivo', 'O03 laboratorio'),
       gen_random_uuid()
  FROM nuevos n JOIN permisos p ON p.id = n.permiso_id
 GROUP BY n.organizacion_id, n.rol_id;

-- 3) Verificacion posterior (solo lectura)
SELECT o.dominio, r.codigo AS rol, count(*) FILTER (WHERE p.codigo LIKE 'SEGURIDAD_%') AS permisos_seguridad
  FROM organizaciones o
  JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
  LEFT JOIN rol_permisos rp ON rp.organizacion_id = o.id AND rp.rol_id = r.id
  LEFT JOIN permisos p ON p.id = rp.permiso_id
 WHERE lower(o.dominio) IN ('lab-brian-a.example', 'lab-brian-b.example')
 GROUP BY o.dominio, r.codigo;

COMMIT;

-- REVERSION (aparte, con autorizacion): eliminar de rol_permisos las dos filas por organizacion/rol/permiso; eventos_auditoria es append-only.
