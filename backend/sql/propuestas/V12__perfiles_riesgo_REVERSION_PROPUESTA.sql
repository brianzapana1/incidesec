-- REVERSION PROPUESTA de V12 (NO EJECUTADA). NO es un DROP ordinario: protege datos empresariales.
-- Regla: si perfiles_riesgo tiene FILAS, esta reversion se NIEGA (no se pierde nada). La via normal ante un problema es DESACTIVAR la funcion
-- (propiedad de configuracion que apaga la API del perfil y/o retirar el permiso RIESGOS_GESTIONAR de los roles) y conservar la tabla y el respaldo.
-- Solo si la tabla esta VACIA (migracion recien aplicada y sin uso) se permite retirar la estructura. Requiere respaldo verificado y orden expresa.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
DO $$
BEGIN
  IF current_database() <> 'Incidesec_test' THEN RAISE EXCEPTION 'Solo Incidesec_test (base efectiva %)', current_database(); END IF;
  IF to_regclass('public.perfiles_riesgo') IS NULL THEN RAISE EXCEPTION 'perfiles_riesgo no existe'; END IF;
  IF EXISTS (SELECT 1 FROM public.perfiles_riesgo) THEN
    RAISE EXCEPTION 'perfiles_riesgo tiene % fila(s): NO se elimina. Desactive la funcion y conserve los datos (respaldo + exportacion cifrada).', (SELECT count(*) FROM public.perfiles_riesgo);
  END IF;
END $$;
-- Tabla vacia: se retira la concesion del permiso (datos de rol_permisos), el permiso y la tabla, y se audita.
INSERT INTO public.eventos_auditoria (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues, correlacion_id)
SELECT rp.organizacion_id, NULL, 'REVERSION_PERMISO_RIESGOS_GESTIONAR', 'rol', rp.rol_id, NULL,
       jsonb_build_object('motivo', 'REVERSION_V12', 'agregados', '[]'::jsonb, 'retirados', jsonb_build_array('RIESGOS_GESTIONAR')), gen_random_uuid()
  FROM public.rol_permisos rp JOIN public.permisos p ON p.id = rp.permiso_id WHERE p.codigo = 'RIESGOS_GESTIONAR';
DELETE FROM public.rol_permisos rp USING public.permisos p WHERE p.id = rp.permiso_id AND p.codigo = 'RIESGOS_GESTIONAR';
DELETE FROM public.permisos WHERE codigo = 'RIESGOS_GESTIONAR';
DROP TABLE public.perfiles_riesgo; -- vacia (verificado arriba); sus restricciones e indices caen con ella
COMMIT;
