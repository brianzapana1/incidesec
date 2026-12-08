#!/usr/bin/env bash
# SOLO LECTURA. Comprueba desde CUALQUIER equipo (mejor desde fuera de la VM y de Azure) que la recepcion publica de mayecy.com esta bien montada. No envia correo:
# la prueba SMTP se detiene tras RCPT TO (RSET/QUIT), sin DATA.
#   bash verificar-mayecy-publico.sh [--dominio mayecy.com] [--mx mail.mayecy.com] [--ip <IP_PUBLICA_ESPERADA>]
set -u
DOM="mayecy.com"; MX="mail.mayecy.com"; IP=""
while [ $# -gt 0 ]; do case "$1" in --dominio) DOM="$2"; shift 2;; --mx) MX="$2"; shift 2;; --ip) IP="$2"; shift 2;; *) echo "opcion desconocida $1" >&2; exit 2;; esac; done
ok(){ echo "OK      $*"; }; mal(){ echo "FALLA   $*"; F=1; }; info(){ echo "INFO    $*"; }; F=0
command -v dig >/dev/null || { echo "falta dig (sudo apt install -y dnsutils)"; exit 2; }
echo "== 1. DNS (publico, resolutor del sistema)"
mxs=$(dig +short MX "$DOM"); info "MX $DOM: ${mxs:-<vacio>}"
echo "$mxs" | grep -qi "$MX\.\?$" && ok "el MX de $DOM apunta a $MX" || mal "el MX de $DOM NO apunta a $MX (actual: ${mxs:-vacio})"
a=$(dig +short A "$MX"); info "A $MX: ${a:-<vacio>}"; [ -n "$a" ] && ok "$MX resuelve" || mal "$MX no resuelve (A, DNS-only: el proxy de Cloudflare NO transporta SMTP)"
[ -n "$IP" ] && { echo "$a" | grep -qx "$IP" && ok "A de $MX = $IP" || mal "A de $MX distinto de $IP"; }
spf=$(dig +short TXT "$DOM" | grep -i 'v=spf1' || true); info "SPF: ${spf:-<ninguno>}"
dm=$(dig +short TXT "_dmarc.$DOM" || true); info "DMARC: ${dm:-<ninguno>}"
[ -n "$a" ] && { ptr=$(dig +short -x "$(echo "$a" | head -1)"); info "PTR de $(echo "$a" | head -1): ${ptr:-<ninguno>} (idealmente $MX.; lo fija quien entrega la IP)"; }
echo "== 2. Puerto 25 y banner"
if timeout 8 bash -c "exec 3<>/dev/tcp/$MX/25 && head -c 200 <&3" 2>/dev/null | head -1 | grep -q '^220'; then ok "TCP 25 abierto y banner 220"; else mal "TCP 25 inaccesible desde aqui (NSG, nft, servicio caido o su red bloquea el 25 SALIENTE: pruebe desde otra red)"; fi
echo "== 3. STARTTLS y certificado (verificacion REAL de cadena y nombre; no se usa -k)"
if command -v openssl >/dev/null; then
  s=$(timeout 15 openssl s_client -starttls smtp -connect "$MX:25" -servername "$MX" -verify_hostname "$MX" -verify_return_error </dev/null 2>&1)
  echo "$s" | grep -q "Verification: OK\|Verify return code: 0" && ok "STARTTLS con certificado valido para $MX" || mal "STARTTLS/certificado NO valido: $(echo "$s" | grep -i 'verify\|error' | head -2 | tr '\n' ' ')"
  echo "$s" | grep -i "subject=\|notAfter" | head -2 | sed 's/^/INFO    /'
else info "sin openssl: omitido"; fi
echo "== 4. Antirelay y lista cerrada de destinatarios (RCPT TO sin enviar DATA)"
python3 - "$MX" "$DOM" <<'PY' || F=1
import smtplib, sys
mx, dom = sys.argv[1], sys.argv[2]
def rcpt(dest):
    s = smtplib.SMTP(mx, 25, timeout=20)
    try:
        s.ehlo("verificador.invalid"); s.mail("prueba@verificador.invalid")
        c, m = s.rcpt(dest); s.rset(); return c
    finally:
        try: s.quit()
        except Exception: pass
bien = True
for dest, esperado, texto in [("admin@" + dom, 250, "admin (provisionado)"), ("ventas@" + dom, 250, "ventas (provisionado)"), ("soporte@" + dom, 250, "soporte (provisionado)"),
                              ("noexiste-" + "x1@" + dom, 550, "destinatario NO provisionado (sin catch-all)"), ("prueba@gmail.com", 550, "relay abierto a otro dominio"), ("x@mail." + dom, 550, "subdominio (el dominio piloto es exacto)")]:
    try: c = rcpt(dest)
    except Exception as e: print("FALLA   %s: %s" % (texto, type(e).__name__)); bien = False; continue
    ok = (c == esperado) or (esperado == 550 and 500 <= c < 600)
    print(("OK      " if ok else "FALLA   ") + "%s -> %s (esperado %s)" % (texto, c, esperado)); bien = bien and ok
sys.exit(0 if bien else 1)
PY
echo; [ "$F" -eq 0 ] && echo "RESULTADO: todo lo comprobable desde aqui esta correcto" || { echo "RESULTADO: hay FALLAS (ver arriba)"; exit 1; }
