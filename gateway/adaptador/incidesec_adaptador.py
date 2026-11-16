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
  enviar     entrega la cola a IncideSec (temporizador de systemd, cada minuto; una sola instancia a la vez)

Estado: PROBADO con muestras sinteticas (test_adaptador.py). NO VALIDADO con Postfix ni Rspamd reales:
los formatos de registro y de metadata_exporter deben comprobarse en el laboratorio.
Limites conocidos: gateway/README.md.
"""
import argparse
import hashlib
import json
import os
import re
import sys
import time
import unicodedata
import urllib.error
import urllib.request
from collections import OrderedDict
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

MAX_LOTE = 100  # IngestaDtos.MAX_EVENTOS
MAX_COLAS_EN_MEMORIA = 10_000
ESPERA_MAXIMA_S = 3600
ESPERA_FILTRADO_S = 3600  # cuanto se reintenta una ENTREGA cuyo FILTRADO aun no llego a IncideSec


# ---------------------------------------------------------------- saneado (reglas de CorreoNormalizador)

_TOPES = {"messageId": 998, "asunto": 998, "motivoTecnico": 2000, "referenciaLog": 500}
_DIRECCION = re.compile(r"[^\s<>\x00-\x1f\x7f]{1,320}")
_ACCION_RSPAMD = re.compile(r"[a-z0-9 _-]{1,80}")


def _texto(valor, tope: int) -> str:
    """Sin caracteres de control, de formato (bidi, invisibles) ni separadores de linea: IncideSec rechazaria el evento entero."""
    return "".join(" " if unicodedata.category(c) in ("Cc", "Cf", "Zl", "Zp") else c for c in str(valor))[:tope].strip()


def sanear(e: dict) -> dict:
    """Un campo que IncideSec no aceptaria se recorta o se omite: es preferible a perder el evento (y a que un remitente lo provoque)."""
    for campo, tope in _TOPES.items():
        if campo in e:
            e[campo] = _texto(e[campo], tope)
            if not e[campo]:
                del e[campo]
    for campo in ("remitente", "destinatario"):
        if campo in e and e[campo] != "<>" and not _DIRECCION.fullmatch(str(e[campo])):
            del e[campo]
    if "accionRspamd" in e:
        e["accionRspamd"] = str(e["accionRspamd"]).strip().lower()
        if not _ACCION_RSPAMD.fullmatch(e["accionRspamd"]):
            del e["accionRspamd"]
    p = e.get("puntuacionRspamd")
    if p is not None and (isinstance(p, bool) or not isinstance(p, (int, float)) or abs(p) > 1000):
        del e["puntuacionRspamd"]
    return e


# ---------------------------------------------------------------- cola en disco

def _escribir(destino: Path, texto: str) -> None:
    """Escritura atomica y persistente: tras un corte no queda un archivo a medias."""
    tmp = destino.with_name(destino.name + ".tmp")
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(texto)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, destino)


def encolar(spool: Path, evento: dict) -> Path:
    """Un archivo por evento; el nombre ordena por llegada y guarda la hora de encolado."""
    pendientes = spool / "pendientes"
    pendientes.mkdir(parents=True, exist_ok=True)
    cuerpo = json.dumps(evento, ensure_ascii=False, sort_keys=True)
    destino = pendientes / f"{time.time_ns():020d}-{hashlib.sha256(cuerpo.encode()).hexdigest()[:16]}.json"
    _escribir(destino, cuerpo)
    return destino


def _apartar(spool: Path, archivo: Path, motivo) -> None:
    """Un evento que IncideSec rechaza de forma definitiva se conserva para diagnostico; no se reintenta."""
    destino = spool / "rechazados"
    destino.mkdir(parents=True, exist_ok=True)
    try:
        os.replace(archivo, destino / archivo.name)
    except FileNotFoundError:
        return
    (destino / (archivo.name + ".motivo")).write_text(str(motivo), encoding="utf-8")


def _reintentar_luego(archivo: Path) -> None:
    """Nombre nuevo = clave de idempotencia nueva: IncideSec vuelve a evaluar el evento en lugar de repetir su respuesta anterior."""
    base, _, n = archivo.name[:-len(".json")].partition(".r")
    os.replace(archivo, archivo.with_name(f"{base}.r{int(n or 0) + 1}.json"))


class _SinRedireccion(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *_, **__):  # la clave del colector nunca sigue una redireccion
        return None


_ABRIR = urllib.request.build_opener(_SinRedireccion).open


def enviar(spool: Path, url: str, clave: str, timeout: float = 15, abrir=_ABRIR, ahora=time.time) -> dict:
    """Entrega los pendientes en lotes. Un evento solo sale de la cola con un 2xx o con un rechazo definitivo."""
    res = {"registrados": 0, "duplicados": 0, "rechazados": 0, "pendientes": 0, "error": None}
    estado_f = spool / "estado.json"
    try:
        estado = json.loads(estado_f.read_text("utf-8"))
        estado["fallos"], estado["proximo"] = int(estado["fallos"]), float(estado["proximo"])
    except (OSError, ValueError, KeyError, TypeError):
        estado = {"fallos": 0, "proximo": 0}
    pendientes = spool / "pendientes"
    archivos = sorted(pendientes.glob("*.json")) if pendientes.exists() else []
    if ahora() < estado["proximo"]:  # espera creciente tras un fallo de red o del servidor
        res["pendientes"], res["error"] = len(archivos), "EN_ESPERA"
        return res

    def uno_a_uno(grupo: list) -> bool:
        return all([lote([p]) for p in grupo])

    def lote(grupo: list) -> bool:
        """True si el grupo quedo resuelto (enviado, apartado o aplazado); False si hay que reintentar mas tarde."""
        eventos, validos = [], []
        for p in grupo:
            try:
                eventos.append(json.loads(p.read_text("utf-8")))
                validos.append(p)
            except ValueError:  # contenido ilegible: definitivo
                _apartar(spool, p, "JSON_ILEGIBLE")
                res["rechazados"] += 1
            except OSError as e:  # fallo de lectura: puede ser transitorio, no se descarta
                res["error"] = type(e).__name__
                return False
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
            if not isinstance(respuesta, dict):
                raise ValueError("respuesta")
        except urllib.error.HTTPError as e:
            if e.code in (400, 413) and len(validos) > 1:  # un evento malformado o enorme no arrastra al resto del lote
                return uno_a_uno(validos)
            if e.code in (400, 413, 422):
                for p in validos:
                    _apartar(spool, p, f"HTTP_{e.code}")
                res["rechazados"] += len(validos)
                return True
            res["error"] = f"HTTP_{e.code}"  # 3xx/401/403/429/5xx: no se pierde nada, se reintenta
            return False
        except (urllib.error.URLError, OSError, ValueError) as e:
            res["error"] = type(e).__name__
            return False
        if respuesta.get("repetida") and respuesta.get("fallidos"):
            # respuesta guardada de un intento anterior: no dice QUE evento se rechazo. Uno a uno, cada evento recibe su propio resultado
            if len(validos) > 1:
                return uno_a_uno(validos)
            _apartar(spool, validos[0], "RECHAZADA_EN_INTENTO_ANTERIOR")
            res["rechazados"] += 1
            return True
        rechazos = {x.get("indice"): str(x.get("motivo") or "RECHAZADA") for x in respuesta.get("resultados") or []
                    if isinstance(x, dict) and x.get("resultado") == "RECHAZADA"}
        for i, p in enumerate(validos):
            if i not in rechazos:
                p.unlink(missing_ok=True)
            elif rechazos[i] == "SIN_FILTRADO_PREVIO" and ahora() - int(p.name[:20]) / 1e9 < ESPERA_FILTRADO_S:
                _reintentar_luego(p)  # el FILTRADO de Rspamd puede llegar despues que la entrega: no es definitivo todavia
            else:
                _apartar(spool, p, rechazos[i])
                res["rechazados"] += 1
        res["registrados"] += int(respuesta.get("registrados") or 0)
        res["duplicados"] += int(respuesta.get("duplicados") or 0)
        return True

    for i in range(0, len(archivos), MAX_LOTE):
        if not lote(archivos[i:i + MAX_LOTE]):
            break
    res["pendientes"] = len(list(pendientes.glob("*.json"))) if archivos else 0
    if res["error"]:
        estado["fallos"] += 1
        estado["proximo"] = ahora() + min(60 * 2 ** (estado["fallos"] - 1), ESPERA_MAXIMA_S)
    else:
        estado = {"fallos": 0, "proximo": 0}
    spool.mkdir(parents=True, exist_ok=True)
    _escribir(estado_f, json.dumps(estado))
    return res


# ---------------------------------------------------------------- Postfix

_LINEA = re.compile(
    r"^(?:(?P<iso>\d{4}-\d\d-\d\dT\S+)|(?P<trad>[A-Z][a-z]{2}\s+\d+\s[\d:]{8}))\s+\S+\s+"
    r"(?P<servicio>postfix[\w/-]*)\[\d+\]:\s+(?P<cola>[0-9A-Za-z]{6,20}):\s+(?P<resto>.*)$")
_ENTREGA = re.compile(r"^to=<(?P<to>[^>\s]*)>,.*?\brelay=(?P<relay>[^,]+),.*?\bdsn=(?P<dsn>[\d.]+),\s+status=(?P<estado>\w+)")
# Postfix escribe "; from=<..> to=<..> proto=.. helo=<..>" al FINAL de la linea. Se ancla ahi (detalle codicioso): un asunto o un texto
# controlado por el remitente que contenga "; from=<" no puede suplantar el remitente ni el destinatario del evento.
_MILTER = re.compile(r"^(?P<tipo>milter-reject|milter-hold|hold):\s+(?P<detalle>.*);\s+from=<(?P<from>[^>\s]*)>"
                     r"(?:\s+to=<(?P<to>[^>\s]*)>)?\s+proto=\S+\s+helo=<\S*>$")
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
        m = _LINEA.match(texto.rstrip("\r\n"))
        if not m or m["cola"] == "NOQUEUE":  # limite conocido: los rechazos previos a la cola (NOQUEUE) no se informan
            return None
        cola, resto = m["cola"], m["resto"]
        datos = self.colas.setdefault(cola, {})
        self.colas.move_to_end(cola)
        if len(self.colas) > MAX_COLAS_EN_MEMORIA:
            self.colas.popitem(last=False)
        if resto.startswith("message-id="):
            datos["messageId"] = _texto(resto[len("message-id="):], 998)
            return None
        if resto.startswith("from=<") and ">" in resto:
            datos["remitente"] = resto[6:resto.index(">")][:320] or "<>"  # from=<> es un rebote: remitente vacio de verdad
            return None
        if resto == "removed":
            self.colas.pop(cola, None)
            return None
        base = {"smtpQueueId": cola, "fechaEvento": _fecha(m, self.ahora()), "referenciaLog": f"{m['servicio']} {cola}"}
        if "messageId" in datos:
            base["messageId"] = datos["messageId"]
        e = _ENTREGA.match(resto)
        if e and e["estado"] in _RELAY:
            # ni el codigo SMTP de la recepcion ni la accion figuran en esta linea: solo "sent" prueba que el mensaje se entrego
            ev = base | {"fase": "ENTREGA", "estadoRelay": _RELAY[e["estado"]], "destinatario": e["to"],
                         "motivoTecnico": f"status={e['estado']} dsn={e['dsn']} relay={e['relay']}"}
            if e["estado"] == "sent":
                ev["accionSmtp"] = "ENTREGAR"
            if "remitente" in datos:  # sin linea from= previa el remitente es desconocido: se omite, no se informa como rebote
                ev["remitente"] = datos["remitente"]
            return sanear(ev)
        f = _MILTER.match(resto)
        if f:
            ev = base | {"fase": "FILTRADO", "remitente": f["from"] or "<>"}
            if f["tipo"] == "milter-reject":
                # "from host[ip]: 5.7.1 texto": 5.x.x es rechazo definitivo y 4.x.x diferimiento; sin clase no se supone ninguna
                clase = re.search(r":\s+([45])\.\d+\.\d+\s", f["detalle"])
                if clase:
                    ev["accionSmtp"] = "DIFERIR" if clase[1] == "4" else "RECHAZAR"
                ev["motivoTecnico"] = f"milter-reject: {f['detalle']}"
            else:
                ev["accionSmtp"] = "RETENER"
                # "hold: header ..." trae el texto de la cabecera (contenido del mensaje): no se copia
                ev["motivoTecnico"] = "milter-hold" if f["tipo"] == "milter-hold" else "hold: header_checks"
            if f["to"]:
                ev["destinatario"] = f["to"]
            return sanear(ev)
        return None


def leer_postfix(flujo, spool: Path, traductor: TraductorPostfix | None = None) -> int:
    """Consume un flujo binario de lineas. Una linea ilegible o inesperada se cuenta y se salta: nunca detiene el proceso."""
    traductor, errores = traductor or TraductorPostfix(), 0
    for cruda in flujo:
        try:
            evento = traductor.linea(cruda.decode("utf-8", errors="replace"))
            if evento:
                encolar(spool, evento)
        except Exception:  # noqa: BLE001 - el registro lo escriben terceros; el adaptador no debe morir por una linea
            errores += 1
    return errores


# ---------------------------------------------------------------- Rspamd

_SPF = {"R_SPF_ALLOW": "PASS", "R_SPF_FAIL": "FAIL", "R_SPF_SOFTFAIL": "SOFTFAIL", "R_SPF_NEUTRAL": "NEUTRAL",
        "R_SPF_NA": "NONE", "R_SPF_DNSFAIL": "TEMPERROR", "R_SPF_PERMFAIL": "PERMERROR"}
_DKIM = {"R_DKIM_ALLOW": "PASS", "R_DKIM_REJECT": "FAIL", "R_DKIM_NA": "NONE", "R_DKIM_TEMPFAIL": "TEMPERROR",
         "R_DKIM_PERMFAIL": "PERMERROR"}
_DMARC = {"DMARC_POLICY_ALLOW": "PASS", "DMARC_POLICY_REJECT": "FAIL", "DMARC_POLICY_QUARANTINE": "FAIL",
          "DMARC_POLICY_SOFTFAIL": "FAIL", "DMARC_NA": "NONE", "DMARC_DNSFAIL": "TEMPERROR", "DMARC_BAD_POLICY": "PERMERROR"}
_SIMBOLO = re.compile(r"[A-Za-z0-9_.:-]{1,100}")
_COLA = re.compile(r"[0-9A-Za-z]{6,20}")


def traducir_rspamd(d: dict, ahora=lambda: datetime.now(timezone.utc)) -> list[dict]:
    """JSON de metadata_exporter (formatter json) -> un evento FILTRADO por destinatario.

    accionRspamd es lo que Rspamd PROPUSO. La accion SMTP efectiva no se deduce de ella: la informa
    Postfix (TraductorPostfix) y aqui queda ausente (DESCONOCIDA).
    """
    cola = d.get("qid")
    if not isinstance(cola, str) or not _COLA.fullmatch(cola):
        return []  # sin identificador de cola no se puede relacionar con la entrega
    simbolos = d.get("symbols") or []
    if isinstance(simbolos, dict):
        simbolos = [{"name": k, **(v if isinstance(v, dict) else {"score": v})} for k, v in simbolos.items()]
    simbolos = [s for s in simbolos if isinstance(s, dict) and isinstance(s.get("name"), str) and _SIMBOLO.fullmatch(s["name"])]
    nombres = {s["name"] for s in simbolos}

    def primero(tabla: dict) -> str | None:
        return next((v for k, v in tabla.items() if k in nombres), None)

    base = {"smtpQueueId": cola, "fase": "FILTRADO", "fechaEvento": ahora().strftime("%Y-%m-%dT%H:%M:%SZ"), "referenciaLog": f"rspamd {cola}"}
    if "from" in d:  # ausente = desconocido (se omite); cadena vacia = rebote
        base["remitente"] = d["from"] or "<>"
    opcionales = {
        "messageId": d.get("message_id"), "asunto": d.get("header_subject"), "puntuacionRspamd": d.get("score"),
        "accionRspamd": d.get("action"), "resultadoSpf": primero(_SPF), "resultadoDkim": primero(_DKIM), "resultadoDmarc": primero(_DMARC),
        "simbolosRspamd": [{"nombre": s["name"], "puntuacion": s["score"] if isinstance(s.get("score"), (int, float)) else None}
                           for s in simbolos][:100] or None,
    }
    base |= {k: v for k, v in opcionales.items() if v not in (None, "")}
    destinatarios = d.get("rcpt") or [None]
    if isinstance(destinatarios, str):
        destinatarios = [destinatarios]
    return [sanear(base | ({"destinatario": r} if r else {})) for r in destinatarios[:MAX_LOTE]]


def crear_receptor(spool: Path, puerto: int) -> HTTPServer:
    class Receptor(BaseHTTPRequestHandler):
        timeout = 5  # un cliente local que no envia el cuerpo no bloquea el receptor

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
            except OSError:  # no se pudo escribir en la cola: que Rspamd lo sepa
                self.send_response(503)
            self.end_headers()

        def log_message(self, *_):  # sin registro por peticion: contendria direcciones de correo
            pass

    # solo loopback y sin autenticacion: cualquier proceso local puede encolar eventos, por eso el gateway es una maquina dedicada
    return HTTPServer(("127.0.0.1", puerto), Receptor)


# ---------------------------------------------------------------- linea de ordenes

def main(argv=None) -> int:
    p = argparse.ArgumentParser(description="Adaptador IncideSec del gateway de correo")
    p.add_argument("orden", choices=["postfix", "escuchar", "enviar"])
    p.add_argument("--spool", default="/var/spool/incidesec-adaptador")
    p.add_argument("--puerto", type=int, default=8765)
    a = p.parse_args(argv)
    spool = Path(a.spool)
    if a.orden == "postfix":
        errores = leer_postfix(sys.stdin.buffer, spool)
        if errores:
            print(f"lineas no procesadas: {errores}", file=sys.stderr)
        return 0
    if a.orden == "escuchar":
        crear_receptor(spool, a.puerto).serve_forever()
        return 0
    # la clave llega por el entorno (EnvironmentFile de systemd, modo 600); nunca por argumentos ni por archivos versionados
    url, clave = os.environ.get("INCIDESEC_URL"), os.environ.get("INCIDESEC_CLAVE_COLECTOR")
    if not url or not clave or not url.startswith("https://"):
        print("Faltan INCIDESEC_URL (https://.../api/ingesta/correo) o INCIDESEC_CLAVE_COLECTOR", file=sys.stderr)
        return 2
    res = enviar(spool, url, clave)
    print(json.dumps(res))
    return 1 if res["error"] not in (None, "EN_ESPERA") else 0


if __name__ == "__main__":
    sys.exit(main())
