-- INCIDESEC | PRIVILEGIOS MINIMOS DE POSTGRESQL PARA LA APLICACION
-- ESTADO: PREPARADO, NO EJECUTADO. Cambia roles y permisos de la base: requiere aprobacion explicita del DBA/responsable.
-- NO desactiva ni modifica el trigger append-only existente (trg_proteger_auditoria). Solo AGREGA un trigger contra TRUNCATE
-- (el trigger existente es por fila y no cubre TRUNCATE) y restringe lo que puede hacer el usuario de la aplicacion.
--
-- Sustituya :base por incidesec_dev / Incidesec_test segun corresponda y la contrasena por una real (no la guarde en este archivo).
-- Ejecutar como superusuario o propietario de la base, conectado a la base objetivo.
-- Comprobacion previa:  SELECT current_database();

-- 1) Trigger contra TRUNCATE de la auditoria (reutiliza la funcion existente, que siempre lanza una excepcion)
CREATE TRIGGER trg_proteger_auditoria_truncate
BEFORE TRUNCATE ON eventos_auditoria
FOR EACH STATEMENT EXECUTE FUNCTION fn_impedir_modificacion_historial();

-- 2) Rol de la aplicacion sin privilegios de propietario
--    CREATE ROLE incidesec_app LOGIN PASSWORD '<definir-fuera-de-este-archivo>' NOSUPERUSER NOCREATEDB NOCREATEROLE;
--    GRANT CONNECT ON DATABASE :base TO incidesec_app;
--    GRANT USAGE ON SCHEMA public TO incidesec_app;

-- 3) Permisos generales: lectura y escritura de datos, nunca DDL ni TRUNCATE
--    GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO incidesec_app;
--    REVOKE TRUNCATE, REFERENCES, TRIGGER ON ALL TABLES IN SCHEMA public FROM incidesec_app;

-- 4) Auditoria: solo SELECT e INSERT (sin UPDATE, DELETE ni TRUNCATE aunque el trigger faltara)
--    REVOKE ALL ON eventos_auditoria FROM incidesec_app;
--    GRANT SELECT, INSERT ON eventos_auditoria TO incidesec_app;

-- 4b) Tablas que se agreguen despues (p. ej. V35 desafios_verificacion) heredan solo lo necesario:
--    ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM incidesec_app;
--    (V35 concede explicitamente SELECT, INSERT, UPDATE sobre su tabla si el rol existe.)

-- 4c) Tablas V4 y V5 (aplicadas en Incidesec_test el 2026-11-10): SIN DELETE. credenciales_fuente conserva el historial de claves
--     (D-C2-01 §5) y agentes_wazuh ya lo impide con trg_proteger_agente_wazuh; revocar un privilegio no sustituye al trigger.
--    REVOKE DELETE ON credenciales_fuente, agentes_wazuh FROM incidesec_app;
--    Plan de verificacion (en una restauracion temporal, nunca primero en Incidesec_test): conectar como incidesec_app y comprobar que
--    solicitar/aprobar/revocar agentes, crear/rotar/revocar credenciales y la ingesta funcionan, y que DELETE/TRUNCATE fallan.

-- 5) El catalogo global de permisos no lo modifica la aplicacion en operacion normal (solo el bootstrap, con otro rol)
--    REVOKE INSERT, UPDATE, DELETE ON permisos FROM incidesec_app;

-- Nota: la limpieza de sesiones (DELETE sobre sesiones) y la gestion de roles/usuarios requieren DELETE/UPDATE en sus tablas.
-- El bootstrap necesita INSERT en permisos: ejecutelo con un rol de administracion, no con incidesec_app.
