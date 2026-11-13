-- Reversion de V6 (PROPUESTA). Solo para una base donde V6 se aplico y SIN datos de plataforma que conservar (respaldo previo obligatorio).
BEGIN;
-- Guarda (auditoria 2026-11-13, A6): con filas, el rollback se niega. En una base con datos el rollback es RESTAURAR el respaldo.
-- Solo el ensayo en una base desechable lo fuerza con: SET incidesec.rollback_destructivo = 'si' (scripts/ensayo-v6-v7.ps1).
DO $guarda$
BEGIN
  IF (EXISTS (SELECT 1 FROM administradores_plataforma) OR EXISTS (SELECT 1 FROM invitaciones_admin) OR EXISTS (SELECT 1 FROM eventos_plataforma) OR EXISTS (SELECT 1 FROM verificaciones_dominio) OR EXISTS (SELECT 1 FROM sesiones_plataforma))
     AND current_setting('incidesec.rollback_destructivo', true) IS DISTINCT FROM 'si' THEN
    RAISE EXCEPTION 'ROLLBACK rechazado: hay datos; restaure el respaldo previo a la migracion';
  END IF;
END
$guarda$;
DROP TABLE IF EXISTS invitaciones_admin, verificaciones_dominio, eventos_plataforma, sesiones_plataforma, administradores_plataforma;
DROP FUNCTION IF EXISTS fn_proteger_ultimo_superadmin();
COMMIT;
