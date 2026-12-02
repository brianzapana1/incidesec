#!/usr/bin/env bash
# Diagnostico F9 de SOLO LECTURA (Ubuntu): no instala, no abre puertos, no cambia DNS, router ni firewall. Imprime una tabla PASS / FALLA / MANUAL y termina
# con 0 solo si no hay FALLA. «MANUAL» = no se puede comprobar desde aqui o no hay dato todavia (p. ej. alcanzabilidad externa del TCP 25: se prueba desde OTRA red).
#   bash diagnostico-f9.sh [--dominio incidesec.mayecy.com] [--mx mx-incidesec.mayecy.com] [--tls /ruta/almacen.p12] [--jar /ruta/incidesec-smtp.jar] [--wan <IPV4_WAN_DEL_ROUTER>]
#   --wan: la IPv4 que el router muestra como WAN/Internet (solo mirar en su panel). Con ella se distingue NAT simple, DOBLE NAT y CGNAT.
# Regla de este script: CADA comprobacion imprime EXACTAMENTE UNA fila. Se usa if/else explicito (nunca `cond && fila PASS || fila FALLA`: si `fila` devolviera
# distinto de 0 se ejecutaria tambien la rama FALLA) y `fila` devuelve siempre 0.
set -u
DOMINIO=incidesec.mayecy.com; MX=mx-incidesec.mayecy.com; TLS=""; JAR=""; WAN=""
while [ $# -gt 0 ]; do case "$1" in --dominio) DOMINIO=$2; shift 2;; --mx) MX=$2; shift 2;; --tls) TLS=$2; shift 2;; --jar) JAR=$2; shift 2;; --wan) WAN=$2; shift 2;; *) echo "opcion desconocida: $1"; exit 2;; esac; done
fallas=0
fila() {
  printf '%-9s %-46s %s\n' "$1" "$2" "$3"
  if [ "$1" = "FALLA" ]; then fallas=$((fallas+1)); fi
  return 0
}
# clase_ip <ipv4>: PRIVADA (RFC1918), CGNAT (100.64.0.0/10) o PUBLICA
clase_ip() { case "$1" in 10.*|192.168.*|172.1[6-9].*|172.2[0-9].*|172.3[01].*) echo PRIVADA;; 100.6[4-9].*|100.[7-9][0-9].*|100.1[01][0-9].*|100.12[0-7].*) echo CGNAT;; *) echo PUBLICA;; esac; }
# dns <tipo> <nombre> [@servidor]: deja DNS_ESTADO = OK (hay respuesta) | VACIO (la consulta funciono y no hay registro) | ERROR (la consulta no se pudo hacer) y DNS_RES
dns() {
  DNS_RES=""; DNS_ESTADO=ERROR
  if ! command -v dig >/dev/null 2>&1; then return 0; fi
  if DNS_RES=$(dig -4 +short +time=3 +tries=1 "$@" 2>/dev/null); then
    if [ -n "$DNS_RES" ]; then DNS_ESTADO=OK; else DNS_ESTADO=VACIO; fi
  else DNS_RES=""; DNS_ESTADO=ERROR; fi
  return 0
}
# fila_dns <rotulo> <detalle_si_vacio>: UNA fila segun DNS_ESTADO
fila_dns() {
  case "$DNS_ESTADO" in
    OK) fila PASS "$1" "$DNS_RES";;
    VACIO) fila MANUAL "$1" "$2";;
    *) fila MANUAL "$1" "la consulta DNS fallo (sin respuesta del resolvedor): no se sabe si existe";;
  esac
}
http4() { # texto de una URL por IPv4; curl y, si no esta, wget
  if command -v curl >/dev/null 2>&1; then curl -4 -fsS --max-time 8 "$1" 2>/dev/null
  elif command -v wget >/dev/null 2>&1; then wget -4 -qO- --timeout=8 "$1" 2>/dev/null
  else return 1; fi
}

echo "== Red local"
ips=$(ip -4 -o addr show scope global 2>/dev/null | awk '{print $4}' | cut -d/ -f1)
if [ -z "$ips" ]; then fila FALLA "IPv4 global del equipo" "ninguna"; fi
publica=""
for ip in $ips; do
  case $(clase_ip "$ip") in
    PRIVADA) fila PASS "IP $ip" "privada: normal detras de un router (NAT). No indica CGNAT por si sola; requiere reenvio de puerto (decision del propietario)";;
    CGNAT) fila FALLA "IP $ip" "100.64.0.0/10 en la propia interfaz: CGNAT; NO se puede recibir en el 25";;
    *) fila PASS "IP $ip" "parece publica"; publica=$ip;;
  esac
done
if ip -6 -o addr show scope global 2>/dev/null | grep -q inet6; then fila PASS "IPv6 global del equipo" "presente (informativo; el SMTP piloto se evalua por IPv4)"; else fila MANUAL "IPv6 global del equipo" "no hay (informativo)"; fi

echo "== IP publica de salida IPv4 y tipo de NAT (solo lectura; HTTPS al rastreo de Cloudflare, con respaldo DNS; siempre IPv4)"
ext=$(http4 https://www.cloudflare.com/cdn-cgi/trace | sed -n 's/^ip=//p')
if [ -z "$ext" ]; then dns A myip.opendns.com @208.67.222.222; ext=$DNS_RES; fi
case "$ext" in *[!0-9.]*) ext="";; esac   # solo una IPv4 valida
if [ -n "$ext" ]; then fila PASS "IP publica de salida (IPv4)" "$ext (informativo: es la de SALIDA; no prueba que se pueda ENTRAR)"; else fila MANUAL "IP publica de salida (IPv4)" "sin respuesta por HTTPS ni DNS (salida filtrada?)"; fi
if command -v tracepath >/dev/null 2>&1; then
  saltos=$(tracepath -4 -n -m 6 1.1.1.1 2>/dev/null | awk '{print $2}' | grep -E '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$' | sort -u)
  priv=0; cg=0
  for h in $saltos; do case $(clase_ip "$h") in PRIVADA) priv=$((priv+1));; CGNAT) cg=$((cg+1));; esac; done
  if [ "$cg" -gt 0 ]; then fila FALLA "salto CGNAT en la ruta" "hay un salto en 100.64.0.0/10: indicio fuerte de CGNAT"; else fila PASS "saltos 100.64.0.0/10 en la ruta" "ninguno"; fi
  if [ "$priv" -ge 2 ]; then fila MANUAL "saltos privados en la ruta" "$priv saltos RFC1918: indicio de DOBLE NAT (router detras de otro router); confirmar con --wan"; else fila PASS "saltos privados en la ruta" "$priv"; fi
else fila MANUAL "ruta (tracepath)" "tracepath no instalado; no se instala nada"; fi
if [ -n "$WAN" ]; then
  case "$WAN" in *[!0-9.]*|"") fila MANUAL "WAN del router" "valor no valido (se espera una IPv4): $WAN";; *)
    case $(clase_ip "$WAN") in
      CGNAT) fila FALLA "WAN del router $WAN" "CGNAT (100.64.0.0/10): el operador comparte la IP; no se puede recibir en el 25";;
      PRIVADA) fila FALLA "WAN del router $WAN" "privada: DOBLE NAT (otro equipo/operador hace NAT antes de Internet); reenviar el puerto solo en su router no basta";;
      *)
        if [ -z "$ext" ]; then fila MANUAL "WAN del router $WAN" "publica, pero no hay IP de salida con la que compararla"
        elif [ "$WAN" != "$ext" ]; then fila FALLA "WAN $WAN distinta de la IP de salida $ext" "el operador traduce direcciones aunque la WAN parezca publica: tratar como CGNAT hasta que el ISP lo descarte"
        else fila PASS "WAN del router $WAN" "publica e igual a la IP de salida IPv4: NAT simple (reenvio de puerto posible)"; fi;;
    esac;;
  esac
else fila MANUAL "WAN del router" "no indicada (--wan): mire la IPv4 WAN en el panel del router (sin cambiar nada); no se asume CGNAT ni su ausencia"; fi

echo "== Puertos locales"
if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE '[:.]25$'; then fila FALLA "TCP 25 local" "ocupado (otro MTA: Postfix/Exim)"; else fila PASS "TCP 25 local" "libre"; fi
if ss -ltn 2>/dev/null | awk '{print $4}' | grep -qE '[:.]2525$'; then fila PASS "TCP 2525" "el SMTP ya escucha"; else fila MANUAL "TCP 2525" "el SMTP aun no esta en marcha"; fi
if command -v nft >/dev/null 2>&1; then
  if sudo -n nft list ruleset 2>/dev/null | grep -q "redirect to :2525"; then fila PASS "redireccion 25 -> 2525" "presente"; else fila MANUAL "redireccion 25 -> 2525" "no presente o sin permiso de lectura (sudo)"; fi
fi

echo "== Certificado TLS"
if [ -n "$TLS" ]; then
  if [ -r "$TLS" ]; then
    perm=$(stat -c %a "$TLS")
    if [ "$perm" = "600" ]; then fila PASS "permisos del almacen" "600"; else fila FALLA "permisos del almacen" "$perm (debe ser 600)"; fi
  else fila FALLA "almacen TLS" "no legible: $TLS"; fi
else fila MANUAL "almacen TLS" "no indicado (--tls)"; fi

echo "== DNS publico (lectura)"
dns MX "$DOMINIO"; fila_dns "MX de $DOMINIO" "no existe todavia (se publica AL FINAL, tras el GO)"
dns A "$MX"; estado_a=$DNS_ESTADO; res_a=$DNS_RES
if [ "$estado_a" = OK ]; then
  if [ -n "$publica" ] && [ "$res_a" != "$publica" ]; then fila FALLA "A de $MX" "$res_a != IP publica del equipo $publica"
  elif [ -z "$publica" ] && [ -n "$ext" ] && [ "$res_a" != "$ext" ]; then fila MANUAL "A de $MX" "$res_a no coincide con la IP de salida $ext (puede ser intencional, p. ej. una VM con IP propia)"
  else fila PASS "A de $MX" "$res_a"; fi
else DNS_ESTADO=$estado_a; DNS_RES=$res_a; fila_dns "A de $MX" "no existe todavia"; fi
dns TXT "$DOMINIO"
if [ "$DNS_ESTADO" = ERROR ]; then fila MANUAL "SPF de $DOMINIO" "la consulta DNS fallo"
elif printf '%s' "$DNS_RES" | grep -q 'v=spf1'; then fila PASS "SPF de $DOMINIO" "presente"; else fila MANUAL "SPF de $DOMINIO" "falta (propuesta: v=spf1 -all)"; fi
dns TXT "_dmarc.$DOMINIO"
if [ "$DNS_ESTADO" = ERROR ]; then fila MANUAL "DMARC de $DOMINIO" "la consulta DNS fallo"
elif printf '%s' "$DNS_RES" | grep -q 'v=DMARC1'; then fila PASS "DMARC de $DOMINIO" "presente"; else fila MANUAL "DMARC de $DOMINIO" "falta (propuesta: v=DMARC1; p=reject)"; fi
dns MX mayecy.com
case "$DNS_ESTADO" in
  OK) fila PASS "MX del dominio RAIZ (solo lectura; no se toca)" "$DNS_RES";;
  VACIO) fila MANUAL "MX del dominio RAIZ (solo lectura; no se toca)" "sin MX";;
  *) fila MANUAL "MX del dominio RAIZ (solo lectura; no se toca)" "la consulta DNS fallo";;
esac

echo "== Artefactos"
if [ -n "$JAR" ]; then
  if [ -r "$JAR" ]; then fila PASS "JAR del SMTP" "$(sha256sum "$JAR" | cut -c1-16)..."; else fila FALLA "JAR del SMTP" "no legible: $JAR"; fi
else fila MANUAL "JAR del SMTP" "no indicado (--jar)"; fi
fila MANUAL "alcanzabilidad externa del TCP 25" "desde OTRA red: nc -vz <IP_PUBLICA> 25 (no se automatiza)"
fila MANUAL "PTR (DNS inverso) de la IP" "lo configura el proveedor de la IP"
echo
if [ "$fallas" -eq 0 ]; then echo "Sin FALLA. Los MANUAL siguen exigiendo evidencia antes del GO."; else echo "$fallas FALLA(s): F9 = NO-GO."; fi
if [ "$fallas" -eq 0 ]; then exit 0; else exit 1; fi
