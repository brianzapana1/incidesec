#!/usr/bin/env bash
# Diagnostico IPv6 de SOLO LECTURA (Ubuntu) para F9 (recepcion publica por IPv6). No instala, no abre puertos, no cambia DNS, router ni firewall.
#   bash diagnostico-ipv6.sh [--iface wlp4s0] [--mx mx-incidesec.mayecy.com] [--muestras 3] [--cada 20]
# Imprime la direccion NO temporal candidata, si su prefijo se mantiene entre muestras, que direccion usa el equipo para SALIR (la temporal: cuenta para SPF
# al ENVIAR, no para recibir), el AAAA del MX, quien escucha en 25/2530 y el estado del firewall local (sin sudo solo lo que se pueda leer).
# NUNCA imprime nada que no sea de red local; la direccion que se publicara es SOLO la no temporal (la temporal es de salida y rota).
set -u
IFACE=""; MX=mx-incidesec.mayecy.com; N=3; CADA=20
while [ $# -gt 0 ]; do case "$1" in --iface) IFACE=$2; shift 2;; --mx) MX=$2; shift 2;; --muestras) N=$2; shift 2;; --cada) CADA=$2; shift 2;; *) echo "opcion desconocida: $1"; exit 2;; esac; done
if [ -z "$IFACE" ]; then IFACE=$(ip -6 route show default 2>/dev/null | awk '/default/ {for(i=1;i<=NF;i++) if($i=="dev") {print $(i+1); exit}}'); fi
echo "== Interfaz IPv6: ${IFACE:-NO ENCONTRADA}"
[ -n "$IFACE" ] || { echo "sin ruta por defecto IPv6: no hay conectividad IPv6"; exit 1; }
echo "== Direcciones globales (flags: temporary = privacidad/salida; mngtmpaddr = estable, candidata)"
ip -6 -o addr show dev "$IFACE" scope global | awk '{printf "%s  %s\n", $4, substr($0, index($0,$5))}'
estable=$(ip -6 -o addr show dev "$IFACE" scope global | grep -v temporary | awk '{print $4}' | cut -d/ -f1 | head -1)
echo "candidata (no temporal): ${estable:-ninguna}"
echo "== Ruta por defecto y vecino"
ip -6 route show default
echo "== Direccion con que SALE el equipo (informativo; es la temporal salvo configuracion)"
if command -v curl >/dev/null 2>&1; then curl -6 -fsS --max-time 8 https://www.cloudflare.com/cdn-cgi/trace 2>/dev/null | sed -n 's/^ip=//p' | sed 's/^/salida IPv6: /' ; else echo "curl no disponible"; fi
echo "== Estabilidad del prefijo: $N muestras cada ${CADA}s (una renovacion o cambio de prefijo rompe el AAAA publicado)"
i=1; while [ "$i" -le "$N" ]; do printf '%s ' "$(date +%H:%M:%S)"; ip -6 -o addr show dev "$IFACE" scope global | grep -v temporary | awk '{print $4, $0}' | grep -o '[0-9a-f:]*/[0-9]* .*valid_lft [0-9a-z]* preferred_lft [0-9a-z]*' | head -1; i=$((i+1)); [ "$i" -le "$N" ] && sleep "$CADA"; done
echo "== AAAA de $MX (lectura DNS; vacio = aun no se publico, correcto antes del GO)"
if command -v dig >/dev/null 2>&1; then dig -6 +short +time=3 +tries=1 AAAA "$MX" 2>/dev/null || dig +short AAAA "$MX"; else echo "dig no disponible"; fi
echo "== Quien escucha en 25 y 2530 (solo lectura; si hay otro proceso en 25, el JAR no podra usarlo)"
ss -ltn '( sport = :25 or sport = :2530 )' 2>/dev/null
echo "== Firewall local (lectura; requiere sudo sin contrasena para ufw/nft: si no, quedara como MANUAL)"
if sudo -n true 2>/dev/null; then sudo -n ufw status verbose 2>/dev/null | head -20; sudo -n nft list ruleset 2>/dev/null | grep -nE "dport (25|2530)" | head; else echo "MANUAL: ejecute 'sudo ufw status verbose' usted mismo"; fi
echo
echo "Esto NO prueba la recepcion desde Internet: falta una prueba TCP desde OTRA red (ver IPV6.md, secciones 3 y 4)."
