#!/usr/bin/env bash
# Crea la base NUEVA incidesec_staging (esquema OFICIAL de 49 tablas, BD FINAL, + datos iniciales) y el rol de privilegios minimos incidesec_app.
# Ejecutar UNA vez en el VPS, desde deploy/staging, con el contenedor db en marcha:  ./preparar-bd.sh
# Lee contrasenas de .env (nunca de la linea de comandos). Aborta si la base ya existe (no es una migracion ni toca datos existentes).
set -euo pipefail
cd "$(dirname "$0")"
if grep -q 'CAMBIAR-' .env; then echo 'Quedan valores CAMBIAR- sin reemplazar en .env: abortado.' >&2; exit 1; fi
set -a; . ./.env; set +a
PSQL=(docker compose exec -T -e PGPASSWORD="$PG_SUPERUSUARIO_PASSWORD" db psql -X -v ON_ERROR_STOP=1 -U "$PG_SUPERUSUARIO")

if "${PSQL[@]}" -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='incidesec_staging'" | grep -q 1; then
  echo "La base incidesec_staging ya existe: abortado (no se toca)." >&2; exit 1
fi
"${PSQL[@]}" -d postgres -c "CREATE DATABASE incidesec_staging"
docker compose exec -T -e PGPASSWORD="$PG_SUPERUSUARIO_PASSWORD" db psql -X -v ON_ERROR_STOP=1 -U "$PG_SUPERUSUARIO" -d incidesec_staging \
  < '../../backend/sql/propuestas/BD FINAL/01_ESQUEMA_COMPLETO.sql'
docker compose exec -T -e PGPASSWORD="$PG_SUPERUSUARIO_PASSWORD" db psql -X -v ON_ERROR_STOP=1 -U "$PG_SUPERUSUARIO" -d incidesec_staging \
  < '../../backend/sql/propuestas/BD FINAL/02_DATOS_INICIALES.sql'

# Rol de la aplicacion (contrasena por variable psql, no en el texto del comando ni en el historial)
"${PSQL[@]}" -d incidesec_staging -v app_pwd="$INCIDESEC_APP_PASSWORD" <<'SQL'
-- Rol GLOBAL del servidor: solo se fija la contrasena al CREARLO; si ya existe (quiza para otra base) se conserva.
SELECT NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'incidesec_app') AS rol_nuevo \gset
\if :rol_nuevo
  CREATE ROLE incidesec_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'app_pwd';
\else
  \echo 'incidesec_app ya existe: se conserva su contrasena'
\endif
ALTER ROLE incidesec_app NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS NOREPLICATION;
GRANT CONNECT ON DATABASE incidesec_staging TO incidesec_app;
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
SELECT current_database() AS base, (SELECT count(*) FROM pg_tables WHERE schemaname = 'public') AS tablas;
SQL
echo "OK: incidesec_staging creada (49 tablas, 37 permisos) y rol incidesec_app con privilegios minimos."
echo "Siguiente: arranque UNICO de bootstrap con el rol propietario (docs/despliegue/GUIA_STAGING_PRIVADO.md, paso 5)."
