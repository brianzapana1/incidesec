#!/usr/bin/env bash
# Diagnostico F9 de SOLO LECTURA (Ubuntu): no instala, no abre puertos, no cambia DNS ni firewall. Imprime una tabla PASS / FALLA / MANUAL y termina con
# 0 solo si no hay FALLA. «MANUAL» = no se puede comprobar desde aqui (p. ej. alcanzabilidad externa del TCP 25: se prueba desde OTRA red con `nc -vz <IP> 25`).
#   bash diagnostico-f9.sh [--dominio incidesec.mayecy.com] [--mx mx-incidesec.mayecy.com] [--tls /ruta/almacen.p12] [--jar /ruta/incidesec-smtp.jar]
set -u
DOMINIO=incidesec.mayecy.com; MX=mx-incidesec.mayecy.com; TLS=""; JAR=""
while [ $# -gt 0 ]; do case "$1" in --dominio) DOMINIO=$2; shift 2;; --mx) MX=$2; shift 2;; --tls) TLS=$2; shift 2;; --jar) JAR=$2; shift 2;; *) echo "opcion desconocida: $1"; exit 2;; esac; done
fallas=0
fila() { printf '%-9s %-46s %s\n' "$1" "$2" "$3"; [ "$1" = "FALLA" ] && fallas=$((fallas+1)); }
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
