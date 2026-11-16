#!/usr/bin/env python3
"""Adaptador IncideSec del gateway de correo (opcion A, parte 1: informar eventos).

Corre DENTRO del gateway (Postfix + Rspamd). Traduce lo que el gateway ya hizo al contrato de
POST /api/ingesta/correo y lo entrega con cola en disco, reintentos e idempotencia.

No decide nada sobre el correo, no ejecuta ordenes de IncideSec y no abre puertos hacia fuera:
si IncideSec no responde, el correo sigue fluyendo y los eventos esperan en la cola local.
Solo metadatos: nunca el cuerpo del mensaje ni el contenido de adjuntos.

Solo biblioteca estandar (Python 3.11+; Ubuntu 24.04 trae 3.12). Subcomandos:
  postfix    lee lineas del registro de Postfix por la entrada estandar y encola eventos
  escuchar   recibe en 127.0.0.1 el JSON de metadata_exporter de Rspamd y encola eventos
  enviar     entrega la cola a IncideSec (para un temporizador de systemd, cada minuto)

Estado: PROBADO con muestras sinteticas (test_adaptador.py). NO VALIDADO con Postfix ni Rspamd reales:
los formatos de registro y de metadata_exporter deben comprobarse en el laboratorio.
"""
import argparse
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
from collections import OrderedDict
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

MAX_LOTE = 100  # IngestaDtos.MAX_EVENTOS
MAX_COLAS_EN_MEMORIA = 10_000
ESPERA_MAXIMA_S = 3600


# ---------------------------------------------------------------- cola en disco

def encolar(spool: Path, evento: dict) -> Path:
    """Un archivo por evento, escrito de forma atomica; el nombre ordena por llegada."""
    pendientes = spool / "pendientes"
    pendientes.mkdir(parents=True, exist_ok=True)
    cuerpo = json.dumps(evento, ensure_ascii=False, sort_keys=True)
    nombre = f"{time.time_ns():020d}-{hashlib.sha256(cuerpo.encode()).hexdigest()[:16]}.json"
    tmp = pendientes / (nombre + ".tmp")
    tmp.write_text(cuerpo, encoding="utf-8")
    os.replace(tmp, pendientes / nombre)
    return pendientes / nombre


def _apartar(spool: Path, archivo: Path, motivo: str) -> None:
    """Un evento que IncideSec rechaza de forma definitiva se conserva para diagnostico; no se reintenta."""
    destino = spool / "rechazados"
    destino.mkdir(parents=True, exist_ok=True)
    os.replace(archivo, destino / archivo.name)
    (destino / (archivo.name + ".motivo")).write_text(motivo, encoding="utf-8")


def enviar(spool: Path, url: str, clave: str, timeout: float = 15, abrir=urllib.request.urlopen, ahora=time.time) -> dict:
    """Entrega los pendientes en lotes. Un evento solo sale de la cola con un 2xx o con un rechazo definitivo."""
    res = {"registrados": 0, "duplicados": 0, "rechazados": 0, "pendientes": 0, "error": None}
    estado_f = spool / "estado.json"
    estado = json.loads(estado_f.read_text("utf-8")) if estado_f.exists() else {"fallos": 0, "proximo": 0}
    archivos = sorted((spool / "pendientes").glob("*.json")) if (spool / "pendientes").exists() else []
    if ahora() < estado["proximo"]:  # espera creciente tras un fallo de red o del servidor
        res["pendientes"], res["error"] = len(archivos), "EN_ESPERA"
        return res

    def lote(grupo: list) -> bool:
        """True si el grupo quedo resuelto (enviado o apartado); False si hay que reintentar mas tarde."""
        eventos, validos = [], []
        for p in grupo:
            try:
                eventos.append(json.loads(p.read_text("utf-8")))
                validos.append(p)
            except (ValueError, OSError):
                _apartar(spool, p, "JSON_ILEGIBLE")
                res["rechazados"] += 1
        if not validos:
            return True
        # la misma clave en un reintento del mismo lote: IncideSec devuelve el resultado guardado sin duplicar
        idem = "gw-" + hashlib.sha256("\n".join(p.name for p in validos).encode()).hexdigest()[:40]
        peticion = urllib.request.Request(
            url, data=json.dumps({"idempotenciaClave": idem, "eventos": eventos}).encode(), method="POST",
            headers={"Content-Type": "application/json", "X-Incidesec-Api-Key": clave})
        try:
            with abrir(peticion, timeout=timeout) as r:
                respuesta = json.loads(r.read() or b"{}")
        except urllib.error.HTTPError as e:
            if e.code == 400 and len(validos) > 1:  # un evento malformado no debe arrastrar al resto del lote
                return all([lote([p]) for p in validos])
            if e.code in (400, 413, 422):
                for p in validos:
                    _apartar(spool, p, f"HTTP_{e.code}")
                res["rechazados"] += len(validos)
                return True
            res["error"] = f"HTTP_{e.code}"  # 401/403/429/5xx: no se pierde nada, se reintenta
            return False
        except (urllib.error.URLError, OSError, ValueError) as e:
            res["error"] = type(e).__name__
            return False
        rechazos = {x["indice"]: x.get("motivo") or "RECHAZADA" for x in respuesta.get("resultados", []) if x.get("resultado") == "RECHAZADA"}
        for i, p in enumerate(validos):
            if i in rechazos:
                _apartar(spool, p, rechazos[i])
            else:
                p.unlink()
        res["rechazados"] += len(rechazos)
        res["registrados"] += respuesta.get("registrados", 0)
        res["duplicados"] += respuesta.get("duplicados", 0)
        return True

    for i in range(0, len(archivos), MAX_LOTE):
        if not lote(archivos[i:i + MAX_LOTE]):
            break
    res["pendientes"] = len(list((spool / "pendientes").glob("*.json"))) if archivos else 0
    if res["error"]:
        estado["fallos"] += 1
        estado["proximo"] = ahora() + min(60 * 2 ** (estado["fallos"] - 1), ESPERA_MAXIMA_S)
    else:
        estado = {"fallos": 0, "proximo": 0}
    spool.mkdir(parents=True, exist_ok=True)
    estado_f.write_text(json.dumps(estado), encoding="utf-8")
    return res


# ---------------------------------------------------------------- Postfix

_LINEA = re.compile(
    r"^(?:(?P<iso>\d{4}-\d\d-\d\dT\S+)|(?P<trad>[A-Z][a-z]{2}\s+\d+\s[\d:]{8}))\s+\S+\s+"
    r"(?P<servicio>postfix[\w/-]*)\[\d+\]:\s+(?P<cola>[0-9A-Za-z]{6,20}):\s+(?P<resto>.*)$")
_ENTREGA = re.compile(r"^to=<(?P<to>[^>]*)>,.*?\brelay=(?P<relay>[^,]+),.*?\bdsn=(?P<dsn>[\d.]+),\s+status=(?P<estado>\w+)")
_MILTER = re.compile(r"^(?P<tipo>milter-reject|milter-hold|hold):\s+(?P<detalle>.*?);\s+from=<(?P<from>[^>]*)>(?:\s+to=<(?P<to>[^>]*)>)?")
_RELAY = {"sent": "ENTREGADO", "deferred": "PENDIENTE", "bounced": "FALLIDO", "expired": "FALLIDO"}


def _fecha(m: re.Match, ahora: datetime) -> str:
    if m["iso"]:
        f = datetime.fromisoformat(m["iso"])
    else:  # formato tradicional de syslog: sin anio ni zona; se asume la hora local del gateway
        f = datetime.strptime(f"{ahora.year} {m['trad']}", "%Y %b %d %H:%M:%S").astimezone()
        if f - ahora > timedelta(days=1):  # linea de diciembre leida en enero
            f = f.replace(year=f.year - 1)
    return f.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


class TraductorPostfix:
    """Convierte lineas del registro de Postfix en eventos. Guarda Message-ID y remitente por identificador de cola."""

    def __init__(self, ahora=lambda: datetime.now(timezone.utc)):
        self.colas: OrderedDict[str, dict] = OrderedDict()
        self.ahora = ahora

    def linea(self, texto: str) -> dict | None:
        m = _LINEA.match(texto.rstrip("\n"))
        if not m or m["cola"] == "NOQUEUE":  # limite conocido: los rechazos previos a la cola (NOQUEUE) no se informan
            return None
        cola, resto = m["cola"], m["resto"]
        datos = self.colas.setdefault(cola, {})
        self.colas.move_to_end(cola)
        if len(self.colas) > MAX_COLAS_EN_MEMORIA:
            self.colas.popitem(last=False)
        if resto.startswith("message-id="):
            datos["messageId"] = resto[len("message-id="):].strip()
            return None
        if resto.startswith("from=<"):
            datos["remitente"] = resto[6:resto.index(">")]
            return None
        if resto == "removed":
            self.colas.pop(cola, None)
            return None
        base = {"smtpQueueId": cola, "fechaEvento": _fecha(m, self.ahora()), "referenciaLog": f"{m['servicio']} {cola}"}
        if "messageId" in datos:
            base["messageId"] = datos["messageId"]
        e = _ENTREGA.match(resto)
        if e and e["estado"] in _RELAY:
            # el codigo SMTP de la recepcion no figura en esta linea: no se inventa
            return base | {"fase": "ENTREGA", "accionSmtp": "ENTREGAR", "estadoRelay": _RELAY[e["estado"]],
                           "remitente": datos.get("remitente") or "<>", "destinatario": e["to"],
                           "motivoTecnico": f"status={e['estado']} dsn={e['dsn']} relay={e['relay']}"}
        f = _MILTER.match(resto)
        if f:
            if f["tipo"] == "milter-reject":
                # "from host[ip]: 5.7.1 texto": 5.x.x es rechazo definitivo y 4.x.x diferimiento
                clase = re.search(r":\s+([45])\.\d+\.\d+\s", f["detalle"])
                accion = "DIFERIR" if clase and clase[1] == "4" else "RECHAZAR"
            else:
                accion = "RETENER"
            ev = base | {"fase": "FILTRADO", "accionSmtp": accion, "remitente": f["from"] or "<>",
                         "motivoTecnico": f"{f['tipo']}: {f['detalle']}"[:2000]}
            if f["to"]:
                ev["destinatario"] = f["to"]
            return ev
        return None


# ---------------------------------------------------------------- Rspamd

_SPF = {"R_SPF_ALLOW": "PASS", "R_SPF_FAIL": "FAIL", "R_SPF_SOFTFAIL": "SOFTFAIL", "R_SPF_NEUTRAL": "NEUTRAL",
        "R_SPF_NA": "NONE", "R_SPF_DNSFAIL": "TEMPERROR", "R_SPF_PERMFAIL": "PERMERROR"}
_DKIM = {"R_DKIM_ALLOW": "PASS", "R_DKIM_REJECT": "FAIL", "R_DKIM_NA": "NONE", "R_DKIM_TEMPFAIL": "TEMPERROR",
         "R_DKIM_PERMFAIL": "PERMERROR"}
_DMARC = {"DMARC_POLICY_ALLOW": "PASS", "DMARC_POLICY_REJECT": "FAIL", "DMARC_POLICY_QUARANTINE": "FAIL",
          "DMARC_POLICY_SOFTFAIL": "FAIL", "DMARC_NA": "NONE", "DMARC_DNSFAIL": "TEMPERROR", "DMARC_BAD_POLICY": "PERMERROR"}
_SIMBOLO = re.compile(r"[A-Za-z0-9_.:-]{1,100}")


def traducir_rspamd(d: dict, ahora=lambda: datetime.now(timezone.utc)) -> list[dict]:
    """JSON de metadata_exporter (formatter json) -> un evento FILTRADO por destinatario.

    accionRspamd es lo que Rspamd PROPUSO. La accion SMTP efectiva no se deduce de ella: la informa
    Postfix (TraductorPostfix) y aqui queda ausente (DESCONOCIDA).
    """
    cola = d.get("qid")
    if not cola:
        return []  # sin identificador de cola no se puede relacionar con la entrega
    simbolos = d.get("symbols") or []
    if isinstance(simbolos, dict):
        simbolos = [{"name": k, **(v if isinstance(v, dict) else {"score": v})} for k, v in simbolos.items()]
    nombres = {s.get("name") for s in simbolos}

    def primero(tabla: dict) -> str | None:
        return next((v for k, v in tabla.items() if k in nombres), None)

    base = {"smtpQueueId": cola, "fase": "FILTRADO", "fechaEvento": ahora().strftime("%Y-%m-%dT%H:%M:%SZ"),
            "remitente": d.get("from") or "<>", "referenciaLog": f"rspamd {cola}"}
    opcionales = {
        "messageId": d.get("message_id"), "asunto": d.get("header_subject"), "puntuacionRspamd": d.get("score"),
        "accionRspamd": d.get("action"), "resultadoSpf": primero(_SPF), "resultadoDkim": primero(_DKIM), "resultadoDmarc": primero(_DMARC),
        "simbolosRspamd": [{"nombre": s["name"], "puntuacion": s.get("score")} for s in simbolos
                           if isinstance(s.get("name"), str) and _SIMBOLO.fullmatch(s["name"])][:100] or None,
    }
    base |= {k: v for k, v in opcionales.items() if v not in (None, "")}
    destinatarios = d.get("rcpt") or [None]
    if isinstance(destinatarios, str):
        destinatarios = [destinatarios]
    return [base | ({"destinatario": r} if r else {}) for r in destinatarios]


def escuchar(spool: Path, puerto: int) -> None:
    class Receptor(BaseHTTPRequestHandler):
        def do_POST(self):
            try:
                largo = int(self.headers.get("Content-Length") or 0)
                if not 0 < largo <= 1_000_000:
                    raise ValueError("tamano")
                for evento in traducir_rspamd(json.loads(self.rfile.read(largo))):
                    encolar(spool, evento)
                self.send_response(204)
            except (ValueError, TypeError, AttributeError, KeyError):
                self.send_response(400)
            self.end_headers()

        def log_message(self, *_):  # sin registro por peticion: contendria direcciones de correo
            pass

    HTTPServer(("127.0.0.1", puerto), Receptor).serve_forever()  # solo loopback


# ---------------------------------------------------------------- linea de ordenes

def main(argv=None) -> int:
    p = argparse.ArgumentParser(description="Adaptador IncideSec del gateway de correo")
    p.add_argument("orden", choices=["postfix", "escuchar", "enviar"])
    p.add_argument("--spool", default="/var/spool/incidesec-adaptador")
    p.add_argument("--puerto", type=int, default=8765)
    a = p.parse_args(argv)
    spool = Path(a.spool)
    if a.orden == "postfix":
        t = TraductorPostfix()
        for texto in sys.stdin:
            evento = t.linea(texto)
            if evento:
                encolar(spool, evento)
        return 0
    if a.orden == "escuchar":
        escuchar(spool, a.puerto)
        return 0
    # la clave llega por el entorno (EnvironmentFile de systemd, modo 600); nunca por argumentos ni por archivos versionados
    url, clave = os.environ.get("INCIDESEC_URL"), os.environ.get("INCIDESEC_CLAVE_COLECTOR")
    if not url or not clave or not url.startswith("https://"):
        print("Faltan INCIDESEC_URL (https://.../api/ingesta/correo) o INCIDESEC_CLAVE_COLECTOR", file=sys.stderr)
        return 2
    res = enviar(spool, url, clave)
    print(json.dumps(res))
    return 1 if res["error"] else 0


if __name__ == "__main__":
    sys.exit(main())
