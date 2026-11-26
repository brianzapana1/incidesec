-- =====================================================================================================================
-- IncideSec - 06_ROL_APLICACION.sql (mantenimiento; esquema OFICIAL de 49 tablas, BD FINAL) - Rol con privilegios MINIMOS (incidesec_app)
-- sobre una base NUEVA ya creada con BD FINAL/01 y 02. Version anterior: historica en docs/sql/BASE DE DATOS FINAL 48 TABLAS/.
-- Uso (como superusuario o con CREATEROLE). La contrasena entra por STDIN, no por argumentos (visibles en la lista de procesos):
--   ("\set app_pwd '<contrasena>'", "\i 06_ROL_APLICACION.sql") | psql -X -v ON_ERROR_STOP=1 -d <base_nueva>
-- Misma politica que deploy/staging/preparar-bd.sh (D-DEP-06). Agrega el trigger contra TRUNCATE de la auditoria: tras este script la base
-- tiene 34 triggers (05_VERIFICACION_INTEGRIDAD.sql espera 33 -> 34 en la fila 01).
-- ROL GLOBAL: incidesec_app existe a nivel de servidor y puede servir a OTRAS bases. Si YA existe, este script NO cambia su contrasena
-- (cambiarla dejaria sin acceso a las otras bases): solo concede privilegios en esta base. La contrasena se fija unicamente al crearlo.
-- =====================================================================================================================
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
    IF current_database() IN ('Incidesec_test', 'incidesec_dev') THEN
        RAISE EXCEPTION 'Base % protegida: este script es para una base nueva.', current_database();
    END IF;
END
$$;
SELECT NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'incidesec_app') AS rol_nuevo \gset
\if :rol_nuevo
    CREATE ROLE incidesec_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'app_pwd';
\else
    \echo 'incidesec_app ya existe: se conserva su contrasena (rol global compartido); solo se conceden privilegios en esta base'
\endif
-- El rol es global al servidor: si ya existia, se le quitan atributos privilegiados que pudiera tener.
ALTER ROLE incidesec_app NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS NOREPLICATION;
SELECT format('GRANT CONNECT ON DATABASE %I TO incidesec_app', current_database()) \gexec
GRANT USAGE ON SCHEMA public TO incidesec_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO incidesec_app;
REVOKE TRUNCATE, REFERENCES, TRIGGER ON ALL TABLES IN SCHEMA public FROM incidesec_app;
REVOKE ALL ON eventos_auditoria FROM incidesec_app;
GRANT SELECT, INSERT ON eventos_auditoria TO incidesec_app;
REVOKE DELETE ON credenciales_fuente, agentes_wazuh, resultados_ia, evaluaciones_correo FROM incidesec_app;
-- INSERT se conserva: el alta de organizaciones (plataforma) completa el catalogo con INSERT ... ON CONFLICT DO NOTHING
REVOKE UPDATE, DELETE ON permisos FROM incidesec_app;
-- V6/V7: historiales que sus triggers ya declaran inmutables (defensa en profundidad)
REVOKE UPDATE, DELETE ON eventos_plataforma FROM incidesec_app;
REVOKE DELETE ON credenciales_salientes_fuente, administradores_plataforma, sesiones_plataforma, invitaciones_admin FROM incidesec_app;
CREATE TRIGGER trg_proteger_auditoria_truncate BEFORE TRUNCATE ON eventos_auditoria
  FOR EACH STATEMENT EXECUTE FUNCTION fn_impedir_modificacion_historial();
COMMIT;
SELECT current_database() AS base, (SELECT count(*) FROM pg_tables WHERE schemaname = 'public') AS tablas,
       (SELECT count(*) FROM permisos) AS permisos;
