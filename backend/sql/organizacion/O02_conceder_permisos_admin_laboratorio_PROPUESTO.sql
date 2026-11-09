-- INCIDESEC | O02 CONCEDER PERMISOS AL ROL ADMIN DE LABORATORIO (lab-brian-a.example, lab-brian-b.example)
-- ESTADO: PREPARADO, NO EJECUTADO. Requiere autorizacion expresa y respaldo verificable previo
-- (ver docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md). No modifica el esquema: solo datos.
-- Motivo: la API no puede asignar permisos al rol ADMIN (ROL_PROTEGIDO en RolAdminService) y el bootstrap
-- concede TODO el catalogo; esta via SQL concede solo los codigos listados, solo a esas dos organizaciones.
-- Ejecutar: psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -f <este archivo>
-- Idempotente: re-ejecutarlo no duplica permisos ni auditoria.
BEGIN;

-- 0) Salvaguarda: aborta si la base no es Incidesec_test
DO $$
BEGIN
  IF current_database() <> 'Incidesec_test' THEN
    RAISE EXCEPTION 'Base no permitida: % (se esperaba Incidesec_test)', current_database();
  END IF;
END $$;

-- 1) Catalogo global (descripciones exactas de Permisos.java)
INSERT INTO permisos (codigo, descripcion) VALUES
  ('RIESGOS_LEER', 'Consultar modelo, matriz y evaluaciones de riesgo'),
  ('RIESGOS_EVALUAR', 'Registrar evaluaciones de riesgo de incidentes'),
  ('ORGANIZACION_CONFIGURAR', 'Modificar nombre visible, colores, preferencias y logotipo de la organizacion')
ON CONFLICT (codigo) DO NOTHING;
-- Descomentar cuando el modulo de evidencias este desplegado Y Permisos.java tenga estos codigos;
-- copiar ALLI las descripciones exactas (las de abajo son provisionales) y agregar los codigos a la lista del paso 3.
-- INSERT INTO permisos (codigo, descripcion) VALUES
--   ('EVIDENCIAS_LEER', '<copiar de Permisos.java>'),
--   ('EVIDENCIAS_GESTIONAR', '<copiar de Permisos.java>')
-- ON CONFLICT (codigo) DO NOTHING;

-- 2) VERIFICACION PREVIA (solo lectura)
SELECT o.dominio, o.deleted_at IS NULL AS vigente, r.id AS rol_id, r.codigo AS rol,
       (SELECT count(*) FROM usuarios u WHERE u.organizacion_id = o.id AND u.deleted_at IS NULL) AS usuarios,
       coalesce((SELECT string_agg(p.codigo, ', ' ORDER BY p.codigo)
                   FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id
                  WHERE rp.organizacion_id = o.id AND rp.rol_id = r.id), '(ninguno)') AS permisos_actuales
  FROM organizaciones o
  LEFT JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
 WHERE lower(o.dominio) IN ('lab-brian-a.example', 'lab-brian-b.example');

-- 3) CONCESION + AUDITORIA (solo filas realmente nuevas)
WITH objetivo(codigo) AS (
  VALUES ('RIESGOS_LEER'), ('RIESGOS_EVALUAR'), ('ORGANIZACION_CONFIGURAR')
  -- , ('EVIDENCIAS_LEER'), ('EVIDENCIAS_GESTIONAR')   -- descomentar con el bloque del paso 1
),
nuevos AS (
  INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
  SELECT o.id, r.id, p.id
    FROM organizaciones o
    JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
    JOIN permisos p ON p.codigo IN (SELECT codigo FROM objetivo)
   WHERE lower(o.dominio) IN ('lab-brian-a.example', 'lab-brian-b.example') AND o.deleted_at IS NULL
  ON CONFLICT DO NOTHING
  RETURNING organizacion_id, rol_id, permiso_id
)
INSERT INTO eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, despues, correlacion_id)
SELECT n.organizacion_id, NULL, 'PERMISOS_CONCEDIDOS_SQL', 'roles', n.rol_id,
       jsonb_build_object('permisos', jsonb_agg(p.codigo ORDER BY p.codigo), 'motivo', 'O02 laboratorio'),
       gen_random_uuid()
  FROM nuevos n JOIN permisos p ON p.id = n.permiso_id
 GROUP BY n.organizacion_id, n.rol_id;

-- 4) VERIFICACION POSTERIOR (solo lectura)
SELECT o.dominio, r.codigo AS rol,
       string_agg(p.codigo, ', ' ORDER BY p.codigo) AS permisos_actuales
  FROM organizaciones o
  JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
  LEFT JOIN rol_permisos rp ON rp.organizacion_id = o.id AND rp.rol_id = r.id
  LEFT JOIN permisos p ON p.id = rp.permiso_id
 WHERE lower(o.dominio) IN ('lab-brian-a.example', 'lab-brian-b.example')
 GROUP BY o.dominio, r.codigo;

COMMIT;

-- ROLLBACK (solo si hay que revertir; ejecutar aparte, con autorizacion, dentro de BEGIN/COMMIT en Incidesec_test):
-- DELETE FROM rol_permisos rp
--  USING organizaciones o, roles r, permisos p
--  WHERE rp.organizacion_id = o.id AND rp.rol_id = r.id AND rp.permiso_id = p.id
--    AND lower(o.dominio) IN ('lab-brian-a.example', 'lab-brian-b.example') AND upper(r.codigo) = 'ADMIN'
--    AND p.codigo IN ('RIESGOS_LEER', 'RIESGOS_EVALUAR', 'ORGANIZACION_CONFIGURAR');
-- NOTA: eventos_auditoria es append-only (trigger bloquea UPDATE/DELETE): los eventos PERMISOS_CONCEDIDOS_SQL
-- permanecen; si se revierte, registrar un evento aparte (p. ej. 'PERMISOS_REVOCADOS_SQL') en lugar de borrarlos.
-- Revocar permisos puede dejar al ADMIN sin acceso a pantallas; las sesiones vigentes lo reflejan en la siguiente peticion.
