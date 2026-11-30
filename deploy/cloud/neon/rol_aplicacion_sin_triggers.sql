-- =====================================================================================================================
-- IncideSec - Rol de aplicacion con privilegios MINIMOS para la base cloud (Neon), SIN modificar la estructura (D-DB-58).
-- Es 06_ROL_APLICACION.sql con UNA diferencia: NO crea el trigger trg_proteger_auditoria_truncate (la estructura congelada tiene 33 triggers, no 34).
-- La proteccion contra TRUNCATE de la auditoria queda cubierta por privilegios: el rol incidesec_app NO tiene TRUNCATE (se le revoca abajo).
-- Uso (como el propietario de la base, DESPUES de 01_ESQUEMA_COMPLETO.sql y 02_DATOS_INICIALES.sql). La contrasena entra por STDIN:
--   ("\set app_pwd '<contrasena-larga>'", "\i rol_aplicacion_sin_triggers.sql") | psql -X -v ON_ERROR_STOP=1 "<cadena-de-conexion-del-propietario>"
-- Salida esperada: 49 tablas, 37 permisos y triggers = 33.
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
COMMIT;
SELECT current_database() AS base, (SELECT count(*) FROM pg_tables WHERE schemaname = 'public') AS tablas,
       (SELECT count(*) FROM permisos) AS permisos, (SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal) AS triggers;
