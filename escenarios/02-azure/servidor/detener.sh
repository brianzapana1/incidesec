#!/usr/bin/env bash
# ESCENARIO 2 (Azure), servidor Linux: usa los MISMOS scripts del laboratorio local (un solo codigo). El perfil de recepcion PUBLICA (puerto 25, dominio, TLS) es la fase F9: NO-GO vigente,
# ver smtp/scripts/f9/README.md. Estos accesos no abren puertos, no tocan DNS/MX/firewall/NSG y no reinstalan Postfix/Rspamd/Dovecot.
RAIZ=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd) || { echo "[ERROR 1] no se encuentra la raiz del repositorio" >&2; exit 1; }
exec bash "$RAIZ/escenarios/01-local/ubuntu/detener.sh" "$@"
