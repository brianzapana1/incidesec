-- INCIDESEC | PERMISO ORGANIZACION_CONFIGURAR
-- ESTADO: PREPARADO, NO EJECUTADO. Requiere aprobacion explicita y respaldo verificable previo
-- (pg_dump -Fc + pg_restore --list, ver backend/sql/README.md). No modifica el esquema: solo datos del catalogo. Idempotente.
-- Nota: BootstrapService concede TODO el catalogo al ADMIN de la organizacion que ejecute el bootstrap; para organizaciones
-- ya existentes la concesion es explicita y por organizacion (paso 3).
BEGIN;

-- 0) Salvaguarda: aborta si la base no es Incidesec_test (cambie el nombre solo con aprobacion expresa para otra base)
DO $$
BEGIN
  IF current_database() <> 'Incidesec_test' THEN
    RAISE EXCEPTION 'Base no permitida: % (se esperaba Incidesec_test)', current_database();
  END IF;
END $$;

-- 1) Catalogo global de permisos (equivale a lo que hace el bootstrap con Permisos.CATALOGO)
INSERT INTO permisos (codigo, descripcion)
VALUES ('ORGANIZACION_CONFIGURAR', 'Modificar nombre visible, colores, preferencias y logotipo de la organizacion')
ON CONFLICT (codigo) DO NOTHING;

-- 2) VERIFICACION (solo lectura): organizaciones vigentes cuyo rol ADMIN aun NO tiene el permiso
SELECT o.dominio, r.codigo AS rol
  FROM organizaciones o
  JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
 WHERE o.deleted_at IS NULL
   AND NOT EXISTS (
       SELECT 1 FROM rol_permisos rp JOIN permisos p ON p.id = rp.permiso_id
        WHERE rp.organizacion_id = o.id AND rp.rol_id = r.id AND p.codigo = 'ORGANIZACION_CONFIGURAR');

-- 3) CONCESION al rol ADMIN de UNA organizacion concreta (descomente y sustituya el dominio; una organizacion por vez).
--    No concede el permiso a ningun otro rol ni a otras organizaciones.
-- INSERT INTO rol_permisos (organizacion_id, rol_id, permiso_id)
-- SELECT o.id, r.id, p.id
--   FROM organizaciones o
--   JOIN roles r ON r.organizacion_id = o.id AND upper(r.codigo) = 'ADMIN' AND r.deleted_at IS NULL
--   JOIN permisos p ON p.codigo = 'ORGANIZACION_CONFIGURAR'
--  WHERE lower(o.dominio) = lower('<dominio-de-la-organizacion>') AND o.deleted_at IS NULL
-- ON CONFLICT DO NOTHING;

COMMIT;
