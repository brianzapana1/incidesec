#!/usr/bin/env bash
# Respaldo de incidesec_staging (pg_dump -Fc) + volumen de evidencias/logos, con SHA-256 y verificacion pg_restore --list.
# Conserva los ultimos 14. Programar con cron (p. ej. 03:00 diario). Los respaldos quedan en ./respaldos (fuera del repo; no se suben).
set -euo pipefail
cd "$(dirname "$0")"
set -a; . ./.env; set +a
f="$(date -u +%Y%m%dT%H%M%SZ)"
docker compose exec -T -e PGPASSWORD="$PG_SUPERUSUARIO_PASSWORD" db pg_dump -U "$PG_SUPERUSUARIO" -d incidesec_staging -Fc -f "/respaldos/bd_$f.dump"
docker compose exec -T db pg_restore --list "/respaldos/bd_$f.dump" > /dev/null
docker run --rm -v incidesec-staging_datos:/datos:ro -v "$PWD/respaldos:/r" alpine tar czf "/r/archivos_$f.tgz" -C /datos .
( cd respaldos && sha256sum "bd_$f.dump" "archivos_$f.tgz" > "sha256_$f.txt" )
ls -1t respaldos/bd_*.dump | tail -n +15 | while read -r v; do t="${v#respaldos/bd_}"; t="${t%.dump}"; rm -f "$v" "respaldos/archivos_$t.tgz" "respaldos/sha256_$t.txt"; done
echo "OK respaldo $f"
