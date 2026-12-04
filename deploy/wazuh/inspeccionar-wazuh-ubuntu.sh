#!/usr/bin/env bash
# SOLO LECTURA. Evidencia fisica de Wazuh en Ubuntu para decidir la integracion local con IncideSec: puertos que escuchan, certificados (SAN/emisor/vigencia),
# y cuantas alertas hay en alerts.json por agente/canal (lectura TOLERANTE a la codificacion: alerts.json puede tener bytes no UTF-8 y eso NO indica dano).
# No modifica Wazuh, no lee credenciales, no imprime el contenido de las alertas. Uso:  sudo bash deploy/wazuh/inspeccionar-wazuh-ubuntu.sh [agente_id]
set -u
AGENTE="${1:-001}"
ALERTAS=/var/ossec/logs/alerts/alerts.json
echo "== Servicios"; for s in wazuh-manager wazuh-indexer wazuh-dashboard filebeat; do printf '%-18s %s\n' "$s" "$(systemctl is-active "$s" 2>&1)"; done
echo "== Puertos que escuchan (1514 agentes, 9200 Indexer, 55000 API, 443 Dashboard)"
ss -ltnH 2>/dev/null | awk '{print $4}' | grep -E ':(1514|1515|9200|55000|443)$' | sort -u
echo "== Certificados (Indexer 9200 y API 55000, por el puerto local; SAN y vigencia)"
for p in 9200 55000; do
  echo "-- puerto $p"
  echo | openssl s_client -connect 127.0.0.1:$p -servername localhost 2>/dev/null | openssl x509 -noout -subject -issuer -dates -fingerprint -sha256 -ext subjectAltName 2>/dev/null || echo "no se pudo leer"
done
echo "== CA del Indexer y certificado de la API (la API suele usar OTRA CA/autofirmado): huella SHA-256 para verificar por OTRO canal antes de crear el truststore"
for f in /etc/wazuh-indexer/certs/root-ca.pem /var/ossec/etc/rootca.pem /var/ossec/api/configuration/ssl/server.crt; do [ -r "$f" ] && { echo "$f"; openssl x509 -in "$f" -noout -subject -dates -fingerprint -sha256; }; done
echo "== alerts.json (lectura tolerante; agente $AGENTE)"
if [ -r "$ALERTAS" ]; then
  ls -l "$ALERTAS"
  python3 - "$ALERTAS" "$AGENTE" <<'PY'
import collections, json, sys
ruta, ag = sys.argv[1], sys.argv[2]
n = malas = invalidas = 0
canal = collections.Counter(); regla = collections.Counter(); ultimo = {}
with open(ruta, 'rb') as f:
    for crudo in f:
        n += 1
        linea = crudo.decode('utf-8', errors='replace')   # tolerante: el byte invalido se sustituye, no se aborta
        if '�' in linea: invalidas += 1
        try: d = json.loads(linea)
        except ValueError: malas += 1; continue
        if d.get('agent', {}).get('id') != ag: continue
        ch = d.get('data', {}).get('win', {}).get('system', {}).get('channel', '-')
        canal[ch] += 1; regla[d.get('rule', {}).get('id', '?')] += 1; ultimo[ch] = d.get('timestamp', '')
print(f"lineas={n} con_bytes_no_utf8={invalidas} json_invalidas={malas}")
print("agente", ag, "por canal:", dict(canal))
print("reglas mas frecuentes:", regla.most_common(8))
print("ultimo timestamp por canal:", ultimo)
PY
else
  echo "no se puede leer $ALERTAS (ejecute con sudo)"
fi
echo "== Fin (nada fue modificado)."
