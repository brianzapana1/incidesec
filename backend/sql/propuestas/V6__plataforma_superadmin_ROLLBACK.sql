-- Reversion de V6 (PROPUESTA). Solo para una base donde V6 se aplico y SIN datos de plataforma que conservar (respaldo previo obligatorio).
BEGIN;
DROP TABLE IF EXISTS invitaciones_admin, verificaciones_dominio, eventos_plataforma, sesiones_plataforma, administradores_plataforma;
DROP FUNCTION IF EXISTS fn_proteger_ultimo_superadmin();
COMMIT;
