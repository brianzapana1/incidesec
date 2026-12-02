#!/usr/bin/env bash
# Regresion de diagnostico-f9.sh con ejecutables FALSOS (dig, curl, ip, ss) delante del PATH: no toca la red, DNS, router ni firewall.
#   bash smtp/scripts/f9/test-diagnostico-f9.sh      (codigo 0 = todas las comprobaciones pasan)
# Cubre el defecto de `cond && fila PASS || fila FALLA` (fila devolvia 1 y se imprimian PASS y FALLA a la vez).
set -u
AQUI=$(cd "$(dirname "$0")" && pwd)
D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
mkdir -p "$D/bin"; : > "$D/dig.tabla"; : > "$D/args.log"
cat > "$D/bin/dig" <<'EOF'
#!/usr/bin/env bash
echo "dig $*" >> "$FAKE_DIR/args.log"
tipo=""; nombre=""; for a in "$@"; do case "$a" in MX|A|TXT) tipo=$a;; +*|-4|-6|@*) ;; *) [ -z "$nombre" ] && [ -n "$tipo" ] && nombre=$a;; esac; done
[ -z "$nombre" ] && for a in "$@"; do case "$a" in +*|-4|-6|@*|MX|A|TXT) ;; *) nombre=$a;; esac; done
r=$(grep -F "$tipo $nombre =>" "$FAKE_DIR/dig.tabla" | head -1 | sed 's/^[^>]*> *//')
case "$r" in "<ERROR>") exit 9;; "<VACIO>"|"") exit 0;; *) echo "$r"; exit 0;; esac
EOF
cat > "$D/bin/curl" <<'EOF'
#!/usr/bin/env bash
echo "curl $*" >> "$FAKE_DIR/args.log"
if [ -n "${FAKE_EXT:-}" ]; then printf 'fl=1\nip=%s\nloc=BO\n' "$FAKE_EXT"; exit 0; fi
exit 6
EOF
cat > "$D/bin/ip" <<'EOF'
#!/usr/bin/env bash
case "$*" in *"-4"*) echo "2: eth0    inet ${FAKE_IP:-192.168.18.6}/24 brd 192.168.18.255 scope global eth0";; *) :;; esac
EOF
cat > "$D/bin/ss" <<'EOF'
#!/usr/bin/env bash
:
EOF
chmod +x "$D/bin/"*
export FAKE_DIR=$D PATH="$D/bin:/usr/bin:/bin"
ok=0; mal=0
verifica() { if [ "$2" = "$3" ]; then ok=$((ok+1)); else mal=$((mal+1)); echo "  FALLO: $1 (esperado '$3', obtenido '$2')"; fi; }
correr() { SALIDA=$(bash "$AQUI/diagnostico-f9.sh" "$@" 2>&1); CODIGO=$?; }
filas() { printf '%s\n' "$SALIDA" | grep -E "^(PASS|FALLA|MANUAL) .*$1" | awk '{print $1}' | tr '\n' ','; }
fijar() { : > "$D/dig.tabla"; for l in "$@"; do echo "$l" >> "$D/dig.tabla"; done; }
BASE=("MX incidesec.mayecy.com => <VACIO>" "A mx-incidesec.mayecy.com => <VACIO>" "TXT incidesec.mayecy.com => <VACIO>" "TXT _dmarc.incidesec.mayecy.com => <VACIO>" "MX mayecy.com => 10 mx1.mayecy.com.")
export FAKE_EXT=203.0.113.9
echo "== 1 JAR legible: solo PASS"
echo x > "$D/ok.jar"; fijar "${BASE[@]}"; correr --jar "$D/ok.jar"
verifica "fila JAR" "$(filas 'JAR del SMTP')" "PASS,"; verifica "codigo" "$CODIGO" "0"
echo "== 2 JAR ilegible: solo FALLA, contador y codigo"
correr --jar "$D/no-existe.jar"
verifica "fila JAR" "$(filas 'JAR del SMTP')" "FALLA,"; verifica "codigo" "$CODIGO" "1"
verifica "resumen" "$(printf '%s\n' "$SALIDA" | grep -c '^1 FALLA(s)')" "1"
echo "== 3 MX inexistente y 4 A inexistente: solo MANUAL"
correr
verifica "MX" "$(filas 'MX de incidesec')" "MANUAL,"; verifica "A" "$(filas 'A de mx-incidesec')" "MANUAL,"; verifica "codigo" "$CODIGO" "0"
echo "== 5 consulta DNS fallida: estado distinto del vacio"
fijar "MX incidesec.mayecy.com => <ERROR>" "A mx-incidesec.mayecy.com => <ERROR>" "TXT incidesec.mayecy.com => <ERROR>" "TXT _dmarc.incidesec.mayecy.com => <ERROR>" "MX mayecy.com => <ERROR>"
correr
verifica "MX error" "$(printf '%s\n' "$SALIDA" | grep -E '^MANUAL .*MX de incidesec' | grep -c 'consulta DNS fallo')" "1"
verifica "MX vacio no dice fallo" "$(fijar "${BASE[@]}"; correr; printf '%s\n' "$SALIDA" | grep -E '^MANUAL .*MX de incidesec' | grep -c 'consulta DNS fallo')" "0"
echo "== 6 A existente: PASS si coincide, FALLA solo si hay IP publica local distinta"
fijar "MX incidesec.mayecy.com => 10 mx-incidesec.mayecy.com." "A mx-incidesec.mayecy.com => 203.0.113.9" "TXT incidesec.mayecy.com => \"v=spf1 -all\"" "TXT _dmarc.incidesec.mayecy.com => \"v=DMARC1; p=reject\"" "MX mayecy.com => 10 mx1.mayecy.com."
correr
verifica "A coincide" "$(filas 'A de mx-incidesec')" "PASS,"; verifica "MX presente" "$(filas 'MX de incidesec')" "PASS,"; verifica "SPF" "$(filas 'SPF de')" "PASS,"; verifica "DMARC" "$(filas 'DMARC de')" "PASS,"
fijar "A mx-incidesec.mayecy.com => 198.51.100.7" "MX mayecy.com => 10 mx1.mayecy.com."
correr; verifica "A distinta de la salida, equipo tras NAT" "$(filas 'A de mx-incidesec')" "MANUAL,"
FAKE_IP=203.0.113.50 correr; verifica "A distinta de IP publica local" "$(filas 'A de mx-incidesec')" "FALLA,"
echo "== 7 IP privada de Ubuntu no implica CGNAT"
fijar "${BASE[@]}"; correr
verifica "sin FALLA" "$(printf '%s\n' "$SALIDA" | grep -c '^FALLA')" "0"; verifica "codigo" "$CODIGO" "0"
echo "== 8 --wan: CGNAT, privada, igual, distinta"
correr --wan 100.70.1.2;  verifica "wan cgnat" "$(filas 'WAN del router')" "FALLA,"
correr --wan 192.168.1.1; verifica "wan privada" "$(filas 'WAN del router')" "FALLA,"
correr --wan 203.0.113.9; verifica "wan igual" "$(filas 'WAN del router')" "PASS,"; verifica "codigo" "$CODIGO" "0"
correr --wan 198.51.100.1; verifica "wan distinta" "$(filas "WAN 198")" "FALLA,"
echo "== 9 la IP publica se consulta por IPv4"
: > "$D/args.log"; correr
verifica "curl -4" "$(grep -c '^curl -4 ' "$D/args.log")" "1"
FAKE_EXT= correr; verifica "respaldo dig -4" "$(grep -c '^dig -4 .*myip.opendns.com' "$D/args.log")" "1"
echo "== 10 sin filas contradictorias (misma etiqueta con estados distintos)"
fijar "${BASE[@]}"; correr --jar "$D/ok.jar" --wan 203.0.113.9
verifica "etiquetas duplicadas" "$(printf '%s\n' "$SALIDA" | grep -E '^(PASS|FALLA|MANUAL) ' | cut -c11-55 | sed 's/ *$//' | sort | uniq -d | wc -l | tr -d ' ')" "0"
echo
echo "Resultado: $ok correctas, $mal con fallo"
[ "$mal" -eq 0 ]
