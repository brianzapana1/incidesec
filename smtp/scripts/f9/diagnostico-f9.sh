#!/usr/bin/env bash
# Diagnostico F9 de SOLO LECTURA (Ubuntu): no instala, no abre puertos, no cambia DNS ni firewall. Imprime una tabla PASS / FALLA / MANUAL y termina con
# 0 solo si no hay FALLA. «MANUAL» = no se puede comprobar desde aqui (p. ej. alcanzabilidad externa del TCP 25: se prueba desde OTRA red con `nc -vz <IP> 25`).
#   bash diagnostico-f9.sh [--dominio incidesec.mayecy.com] [--mx mx-incidesec.mayecy.com] [--tls /ruta/almacen.p12] [--jar /ruta/incidesec-smtp.jar] [--wan <IP_WAN_DEL_ROUTER>]
#   --wan: la IP que el router muestra como WAN/Internet (solo mirar en su panel). Con ella se distingue NAT simple, DOBLE NAT y CGNAT.
set -u
DOMINIO=incidesec.mayecy.com; MX=mx-incidesec.mayecy.com; TLS=""; JAR=""; WAN=""
while [ $# -gt 0 ]; do case "$1" in --dominio) DOMINIO=$2; shift 2;; --mx) MX=$2; shift 2;; --tls) TLS=$2; shift 2;; --jar) JAR=$2; shift 2;; --wan) WAN=$2; shift 2;; *) echo "opcion desconocida: $1"; exit 2;; esac; done
fallas=0
fila() { printf '%-9s %-46s %s\n' "$1" "$2" "$3"; [ "$1" = "FALLA" ] && fallas=$((fallas+1)); }
# clase_ip <ip>: PRIVADA (RFC1918), CGNAT (100.64.0.0/10), PUBLICA
clase_ip() { case "$1" in 10.*|192.168.*|172.1[6-9].*|172.2[0-9].*|172.3[01].*) echo PRIVADA;; 100.6[4-9].*|100.[7-9][0-9].*|100.1[01][0-9].*|100.12[0-7].*) echo CGNAT;; *) echo PUBLICA;; esac; }
dig_corto() { dig +short +time=3 +tries=1 "$@" 2>/dev/null; }

echo "== Red local"
ips=$(ip -4 -o addr show scope global 2>/dev/null | awk '{print $4}' | cut -d/ -f1)
[ -n "$ips" ] || fila FALLA "IPv4 global del equipo" "ninguna"
publica=""; for ip in $ips; do
  case "$ip" in
    10.*|192.168.*|172.1[6-9].*|172.2[0-9].*|172.3[01].*) fila PASS "IP $ip" "privada (NAT): requiere reenvio de puerto en el router (decision del propietario)";;
    100.6[4-9].*|100.[7-9][0-9].*|100.1[01][0-9].*|100.12[0-7].*) fila FALLA "IP $ip" "CGNAT (100.64.0.0/10): el operador comparte la IP; NO se puede recibir en el 25";;
    *) fila PASS "IP $ip" "parece publica"; publica=$ip;;
  esac
done
echo "== IP publica vista desde Internet y tipo de NAT (solo lectura; sin dig: HTTPS al rastreo de Cloudflare, con respaldo DNS)"
ext=$(curl -fsS --max-time 6 https://1.1.1.1/cdn-cgi/trace 2>/dev/null | sed -n 's/^ip=//p')
[ -n "$ext" ] || ext=$(dig_corto TXT o-o.myaddr.l.google.com @ns1.google.com | tr -d '"')
if [ -n "$ext" ]; then fila PASS "IP publica de salida" "$ext (solo informativo: es la de SALIDA, no prueba que se pueda ENTRAR)"; else fila MANUAL "IP publica de salida" "sin respuesta por HTTPS ni DNS (salida filtrada?)"; fi
if command -v tracepath >/dev/null 2>&1; then
  saltos=$(tracepath -n -m 6 1.1.1.1 2>/dev/null | awk '{print $2}' | grep -E '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$' | sort -u)
  priv=0; cg=0; for h in $saltos; do case $(clase_ip "$h") in PRIVADA) priv=$((priv+1));; CGNAT) cg=$((cg+1));; esac; done
  [ "$cg" -gt 0 ] && fila FALLA "salto CGNAT en la ruta" "hay un salto en 100.64.0.0/10: indicio fuerte de CGNAT" || fila PASS "saltos 100.64.0.0/10 en la ruta" "ninguno"
  [ "$priv" -ge 2 ] && fila MANUAL "saltos privados en la ruta" "$priv saltos RFC1918: indicio de DOBLE NAT (router detras de otro router); confirmar con --wan" || fila PASS "saltos privados en la ruta" "$priv"
else fila MANUAL "ruta (tracepath)" "tracepath no instalado; no se instala nada"; fi
if [ -n "$WAN" ]; then
  case $(clase_ip "$WAN") in
    CGNAT) fila FALLA "WAN del router $WAN" "CGNAT (100.64.0.0/10): el operador comparte la IP; no se puede recibir en el 25";;
    PRIVADA) fila FALLA "WAN del router $WAN" "privada: DOBLE NAT (otro equipo/operador hace NAT antes de Internet); reenviar el puerto solo en su router no basta";;
    PUBLICA) if [ -n "$ext" ] && [ "$WAN" != "$ext" ]; then fila FALLA "WAN $WAN != IP de salida $ext" "el operador traduce direcciones aunque la WAN parezca publica: tratar como CGNAT hasta que el ISP lo descarte"; else fila PASS "WAN del router $WAN" "publica e igual a la IP de salida: NAT simple (reenvio de puerto posible)"; fi;;
  esac
else fila MANUAL "WAN del router" "no indicada (--wan): mire la IP WAN en el panel del router (sin cambiar nada)"; fi
echo "== Puertos locales"
if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE '[:.]25$'; then fila FALLA "TCP 25 local" "ocupado (otro MTA: Postfix/Exim)"; else fila PASS "TCP 25 local" "libre"; fi
if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE '[:.]2525$'; then fila PASS "TCP 2525" "el SMTP ya escucha"; else fila MANUAL "TCP 2525" "el SMTP aun no esta en marcha"; fi
if command -v nft >/dev/null 2>&1; then
  if sudo -n nft list ruleset 2>/dev/null | grep -q "redirect to :2525"; then fila PASS "redireccion 25 -> 2525" "presente"; else fila MANUAL "redireccion 25 -> 2525" "no presente o sin permiso de lectura (sudo)"; fi
fi
echo "== Certificado TLS"
if [ -n "$TLS" ]; then
  if [ -r "$TLS" ]; then
    perm=$(stat -c %a "$TLS"); [ "$perm" = "600" ] && fila PASS "permisos del almacen" "600" || fila FALLA "permisos del almacen" "$perm (debe ser 600)"
  else fila FALLA "almacen TLS" "no legible: $TLS"; fi
else fila MANUAL "almacen TLS" "no indicado (--tls)"; fi
echo "== DNS publico (lectura)"
mxr=$(dig_corto MX "$DOMINIO"); aa=$(dig_corto A "$MX")
[ -z "$mxr" ] && fila MANUAL "MX de $DOMINIO" "no existe todavia (se publica AL FINAL, tras el GO)" || fila PASS "MX de $DOMINIO" "$mxr"
[ -z "$aa" ] && fila MANUAL "A de $MX" "no existe todavia" || { fila PASS "A de $MX" "$aa"; [ -n "$publica" ] && [ "$aa" != "$publica" ] && fila FALLA "A de $MX vs IP del equipo" "$aa != $publica"; }
spf=$(dig_corto TXT "$DOMINIO" | grep -c 'v=spf1'); [ "$spf" -gt 0 ] && fila PASS "SPF de $DOMINIO" "presente" || fila MANUAL "SPF de $DOMINIO" "falta (propuesta: v=spf1 -all)"
dm=$(dig_corto TXT "_dmarc.$DOMINIO" | grep -c 'v=DMARC1'); [ "$dm" -gt 0 ] && fila PASS "DMARC de $DOMINIO" "presente" || fila MANUAL "DMARC de $DOMINIO" "falta (propuesta: v=DMARC1; p=reject)"
raiz=$(dig_corto MX mayecy.com); fila PASS "MX del dominio RAIZ (no se toca)" "${raiz:-sin MX}"
echo "== Artefactos"
if [ -n "$JAR" ]; then [ -r "$JAR" ] && fila PASS "JAR del SMTP" "$(sha256sum "$JAR" | cut -c1-16)…" || fila FALLA "JAR del SMTP" "no legible"; else fila MANUAL "JAR del SMTP" "no indicado (--jar)"; fi
fila MANUAL "alcanzabilidad externa del TCP 25" "desde OTRA red: nc -vz <IP_PUBLICA> 25 (no se automatiza)"
fila MANUAL "PTR (DNS inverso) de la IP" "lo configura el proveedor de la IP"
echo
if [ "$fallas" -eq 0 ]; then echo "Sin FALLA. Los MANUAL siguen exigiendo evidencia antes del GO."; else echo "$fallas FALLA(s): F9 = NO-GO."; fi
exit $([ "$fallas" -eq 0 ] && echo 0 || echo 1)
