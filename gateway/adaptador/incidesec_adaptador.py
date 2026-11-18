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
  politicas  tira de IncideSec las politicas publicadas, comprueba su huella, las instala para Rspamd y confirma el resultado real
             (parte 2, D-GW-05). Solo ejecuta las ordenes fijas de ORDENES_APLICAR; nunca una orden recibida de la API.
  ordenes    tira las ordenes aprobadas de retener o liberar UN mensaje (H-13), comprueba la cola real con `postqueue -j` y ejecuta
             solo el envoltorio incidesec-postsuper sobre esa cola. Ademas atiende las consultas de CONTENIDO de un retenido (D): lee
             esa cola con el envoltorio incidesec-postcat (solo lectura) y devuelve cabeceras, texto, HTML, URLs y metadatos de adjuntos.
             Clave propia (INCIDESEC_CLAVE_ORDENES).

Estado: PROBADO con muestras sinteticas (test_adaptador.py). NO VALIDADO con Postfix ni Rspamd reales:
los formatos de registro y de metadata_exporter deben comprobarse en el laboratorio.
Limites conocidos: gateway/README.md.
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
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

def _escribir(destino: Path, texto: str, modo: int | None = None, gid: int | None = None) -> None:
    """Escritura atomica y persistente: tras un corte no queda un archivo a medias.

    Con `modo` (y `gid`) el archivo TEMPORAL nace ya con ese modo y grupo, antes del reemplazo: `os.replace` conserva los del temporal, asi que
    cada version nueva queda legible para quien debe leerla (p. ej. Rspamd) sin chmod/chgrp manuales. fchmod evita que el umask quite el bit de
    grupo. Si el servicio no pertenece a `gid`, fchown falla y el archivo hereda el grupo del directorio (setgid, lo prepara el instalador);
    lectura_rspamd() lo comprueba despues y no se confirma nada sin ella.
    """
    tmp = destino.with_name(destino.name + ".tmp")
    if modo is None and gid is None:
        f = open(tmp, "w", encoding="utf-8")
    else:
        fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, modo if modo is not None else 0o600)
        try:
            if modo is not None and hasattr(os, "fchmod"):
                os.fchmod(fd, modo)
            if gid is not None and hasattr(os, "fchown"):
                try:
                    os.fchown(fd, -1, gid)
                except OSError:
                    pass
        except BaseException:
            os.close(fd)
            raise
        f = os.fdopen(fd, "w", encoding="utf-8")
    with f:
        f.write(texto)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, destino)


def lectura_rspamd(archivo: Path, grupo: str) -> str | None:
    """None si el proceso de Rspamd (grupo `grupo`, p. ej. _rspamd) puede LEER `archivo`: lectura del archivo y paso por todos sus directorios.

    Mira propietario, grupo y modo (no concede nada). Rechaza un archivo que otros puedan ESCRIBIR: quien lo escriba controla las politicas.
    Fuera de Linux (sin modulo grp) no comprueba. Motivos: GRUPO_RSPAMD_INEXISTENTE, PERMISOS_RSPAMD, PERMISOS_ESCRITURA_AJENA.
    """
    try:
        import grp
    except ImportError:
        return None
    try:
        gid = grp.getgrnam(grupo).gr_gid
    except KeyError:
        return "GRUPO_RSPAMD_INEXISTENTE"
    try:
        st = archivo.stat()
        if st.st_mode & 0o022:
            return "PERMISOS_ESCRITURA_AJENA"
        if not ((st.st_gid == gid and st.st_mode & 0o040) or st.st_mode & 0o004):
            return "PERMISOS_RSPAMD"
        for d in archivo.resolve().parents:
            m = d.stat()
            if not ((m.st_gid == gid and m.st_mode & 0o010) or m.st_mode & 0o001):
                return "PERMISOS_RSPAMD"
    except OSError:
        return "PERMISOS_RSPAMD"
    return None


def _PERMISOS_POLITICAS(grupo: str | None) -> tuple:
    """(modo, gid) del archivo de politicas: 0640 para el propietario (escribe) y el grupo de Rspamd (lee); nada para el resto."""
    return (0o640, gid_de(grupo)) if grupo else (None, None)


def gid_de(grupo: str | None) -> int | None:
    if not grupo:
        return None
    try:
        import grp
        return grp.getgrnam(grupo).gr_gid
    except (ImportError, KeyError):
        return None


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
_CF_VALOR = re.compile(r"[A-Za-z0-9._-]{8,256}")
# Cloudflare rechaza (403, error 1010 browser_signature_banned) el User-Agent por defecto de urllib: toda peticion tecnica lleva el propio.
_UA = {"User-Agent": "IncideSec-Gateway/1.0"}


def cabeceras_acceso() -> dict:
    """Service Token de Cloudflare Access (opcional): INCIDESEC_CF_ACCESS_CLIENT_ID e INCIDESEC_CF_ACCESS_CLIENT_SECRET, del entorno.

    Solo permite llegar a IncideSec a traves de Cloudflare Access; la autenticacion y los permisos siguen siendo la clave tecnica de
    la fuente (X-Incidesec-Api-Key). Ambos o ninguno; con la forma validada (sin saltos de linea) para que no se inyecten cabeceras.
    Nunca se registran ni se imprimen. Lanza ValueError("ACCESS_INCOMPLETO") si solo hay uno o tienen forma invalida.
    """
    ident, secreto = os.environ.get("INCIDESEC_CF_ACCESS_CLIENT_ID", ""), os.environ.get("INCIDESEC_CF_ACCESS_CLIENT_SECRET", "")
    if not ident and not secreto:
        return {}
    if not (_CF_VALOR.fullmatch(ident) and _CF_VALOR.fullmatch(secreto)):
        raise ValueError("ACCESS_INCOMPLETO")
    return {"CF-Access-Client-Id": ident, "CF-Access-Client-Secret": secreto}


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
            headers={"Content-Type": "application/json", "X-Incidesec-Api-Key": clave} | _UA | cabeceras_acceso())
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


def seguir_registro(archivo: Path, posicion: Path, spool: Path, traductor: TraductorPostfix | None = None, desde_inicio: bool = False,
                    sondeo: float = 1.0, dormir=time.sleep, parar=lambda: False, tope_lineas: int = 500) -> dict:
    """Sigue el registro de Postfix SIN perder lineas entre reinicios: guarda (inodo, desplazamiento) tras cada tanda.

    Entrega al menos una vez: si el proceso cae entre encolar y guardar la posicion, esas lineas se relen y los eventos repetidos los
    descarta IncideSec (idempotencia por identidad del evento). Una linea incompleta (sin salto de linea) no se consume hasta que se complete.
    Sin posicion guardada empieza al final del archivo, o al principio con `desde_inicio` (primera instalacion: recupera lo ya registrado).
    Rotacion: si el inodo cambia o el archivo se acorta, se lee el nuevo desde el principio (la cola del archivo rotado se pierde; limite
    conocido). Limite: el traductor guarda Message-ID y remitente en memoria; tras un reinicio, la ENTREGA de un mensaje cuyo `from=` se
    leyo antes carece de esos dos campos.
    """
    traductor = traductor or TraductorPostfix()
    res = {"lineas": 0, "errores": 0}
    try:
        guardada = json.loads(posicion.read_text("utf-8"))
        ino, off = int(guardada["ino"]), int(guardada["off"])
    except (OSError, ValueError, KeyError, TypeError):
        ino, off = None, None
    f = None
    try:
        while True:
            if f is None:
                try:
                    f = open(archivo, "rb")
                except OSError:
                    if parar():
                        break
                    dormir(sondeo)
                    continue
                st = os.fstat(f.fileno())
                nuevo = ino is None
                if nuevo:  # sin posicion previa
                    off = 0 if desde_inicio else st.st_size
                elif st.st_ino != ino or st.st_size < off:  # rotado o truncado
                    off = 0
                ino = st.st_ino
                f.seek(off)
                if nuevo:  # la posicion inicial tambien se guarda: un reinicio antes de la primera linea no debe saltarse lo que llegue
                    spool.mkdir(parents=True, exist_ok=True)
                    _escribir(posicion, json.dumps({"ino": ino, "off": off}))
            hechas = 0
            while hechas < tope_lineas:
                inicio = f.tell()
                cruda = f.readline()
                if not cruda or not cruda.endswith(b"\n"):
                    f.seek(inicio)  # incompleta o fin: se vuelve a leer cuando Postfix termine de escribirla
                    break
                try:
                    evento = traductor.linea(cruda.decode("utf-8", errors="replace"))
                    if evento:
                        encolar(spool, evento)
                except Exception:  # noqa: BLE001 - el registro lo escriben terceros
                    res["errores"] += 1
                hechas += 1
                res["lineas"] += 1
            if hechas:
                off = f.tell()
                spool.mkdir(parents=True, exist_ok=True)
                _escribir(posicion, json.dumps({"ino": ino, "off": off}))
                continue
            if parar():
                break
            dormir(sondeo)
            try:  # el archivo fue rotado mientras esperabamos
                actual = os.stat(archivo)
                if actual.st_ino != ino or actual.st_size < off:
                    f.close()
                    f, ino = None, None
            except OSError:
                pass
    finally:
        if f is not None:
            f.close()
    return res


# ---------------------------------------------------------------- Rspamd

_SPF = {"R_SPF_ALLOW": "PASS", "R_SPF_FAIL": "FAIL", "R_SPF_SOFTFAIL": "SOFTFAIL", "R_SPF_NEUTRAL": "NEUTRAL",
        "R_SPF_NA": "NONE", "R_SPF_DNSFAIL": "TEMPERROR", "R_SPF_PERMFAIL": "PERMERROR"}
_DKIM = {"R_DKIM_ALLOW": "PASS", "R_DKIM_REJECT": "FAIL", "R_DKIM_NA": "NONE", "R_DKIM_TEMPFAIL": "TEMPERROR",
         "R_DKIM_PERMFAIL": "PERMERROR"}
_DMARC = {"DMARC_POLICY_ALLOW": "PASS", "DMARC_POLICY_REJECT": "FAIL", "DMARC_POLICY_QUARANTINE": "FAIL",
          "DMARC_POLICY_SOFTFAIL": "FAIL", "DMARC_NA": "NONE", "DMARC_DNSFAIL": "TEMPERROR", "DMARC_BAD_POLICY": "PERMERROR"}
_SIMBOLO = re.compile(r"[A-Za-z0-9_.:-]{1,100}")
_COLA = re.compile(r"[0-9A-Za-z]{6,20}")
_POLITICA_VERSION = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,79}:[0-9]{1,9}")
_POLITICA_ESTADOS = {"ACCION_SOLICITADA", "FALLO_APLICAR", "FALLO_APLICAR_DIFERIDO"}


def politica_aplicada(simbolos: list[dict]) -> str | None:
    """Motivo tecnico "POLITICA codigo:version ESTADO" del simbolo INCIDESEC_POLITICA del Lua, o None.

    ESTADO es lo que IncideSec PIDIO a Rspamd (ACCION_SOLICITADA) o el fallo al pedirlo (FALLO_APLICAR*). No prueba retencion: la
    accion efectiva la informa Postfix (milter-hold) como otro evento. Las opciones se reconocen por forma, no por posicion.
    """
    for s in simbolos:
        if s["name"] != "INCIDESEC_POLITICA":
            continue
        opciones = [o for o in (s.get("options") or []) if isinstance(o, str)]
        version = next((o for o in opciones if _POLITICA_VERSION.fullmatch(o)), None)
        estado = next((o for o in opciones if o in _POLITICA_ESTADOS), None)
        if version and estado:
            return f"POLITICA {version} {estado}"
    return None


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
    if motivo := politica_aplicada(simbolos):
        base["motivoTecnico"] = motivo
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


# ---------------------------------------------------------------- politicas (parte 2: tirar, comprobar, instalar y confirmar)

_ACCIONES_POLITICA = {"ENTREGAR", "ADVERTIR", "RETENER", "RECHAZAR", "DIFERIR"}
_CLAVES_CONFIG = {"accion", "activa", "codigo", "condiciones", "politicaId", "prioridad", "version"}
_CLAVES_CONDICION = {"dominiosDestino", "remitentes", "simbolos", "spf", "dkim", "dmarc", "adjuntosSha256", "puntuacionMinima"}
# Unicas ordenes que el adaptador ejecuta, fijas en el codigo: nunca llegan de IncideSec. La recarga necesita una regla de sudoers
# limitada a esta orden exacta (el servicio no corre como root).
ORDENES_APLICAR = [["rspamadm", "configtest"], ["sudo", "-n", "systemctl", "reload", "rspamd"]]


def validar_despliegue(d: dict) -> dict:
    """La configuracion solo se instala si su huella coincide y respeta el esquema cerrado; cualquier otra cosa es FALLIDO."""
    if not isinstance(d, dict) or not all(isinstance(d.get(k), str) for k in ("id", "tipo", "politicaId", "config", "hash")):
        raise ValueError("DESPLIEGUE_MALFORMADO")
    if hashlib.sha256(d["config"].encode("utf-8")).hexdigest() != d["hash"]:
        raise ValueError("HASH_NO_COINCIDE")
    cfg = json.loads(d["config"])
    if not isinstance(cfg, dict) or set(cfg) != _CLAVES_CONFIG or cfg["politicaId"] != d["politicaId"]:
        raise ValueError("CONFIG_INVALIDA")
    if cfg["accion"] not in _ACCIONES_POLITICA or cfg["activa"] is not (d["tipo"] == "PUBLICAR") or d["tipo"] not in ("PUBLICAR", "DESACTIVAR"):
        raise ValueError("CONFIG_INVALIDA")
    cond = cfg["condiciones"]
    if not isinstance(cond, dict) or not cond or not set(cond) <= _CLAVES_CONDICION:
        raise ValueError("CONFIG_INVALIDA")
    # tipos: es el ultimo filtro antes de Rspamd; un valor de otro tipo romperia la carga del modulo Lua
    enteros = all(isinstance(cfg[k], int) and not isinstance(cfg[k], bool) for k in ("prioridad", "version"))
    listas = all(isinstance(v, list) and v and all(isinstance(x, str) and x for x in v) for k, v in cond.items() if k != "puntuacionMinima")
    punt = cond.get("puntuacionMinima", 0)
    if not (enteros and listas and isinstance(cfg["codigo"], str) and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,79}", cfg["codigo"])
            and isinstance(punt, (int, float)) and not isinstance(punt, bool)):
        raise ValueError("CONFIG_INVALIDA")
    return cfg


# Linea que escribe el modulo Lua al cargar (gateway/rspamd/incidesec_politicas.lua): "incidesec: N politicas cargadas: codigo:version,codigo:version"
_CARGA = re.compile(r"incidesec: (\d+) politicas cargadas(?:: (\S+))?\s*$")


def cargadas_segun_registro(registro: Path, tope: int = 262144) -> list | None:
    """codigo:version (ordenados) de la ULTIMA carga del modulo Lua que consta en el registro de Rspamd; [] si cargo sin politicas.

    None si el registro no se puede leer o no tiene ninguna linea del modulo. Solo se lee el final del archivo (`tope` bytes).
    """
    try:
        with open(registro, "rb") as f:
            f.seek(0, os.SEEK_END)
            f.seek(max(0, f.tell() - tope))
            texto = f.read().decode("utf-8", errors="replace")
    except OSError:
        return None
    ultima = None
    for linea in texto.splitlines():
        m = _CARGA.search(linea)
        if m:
            ultima = sorted(m[2].split(",")) if m[2] else []
    return ultima


def esperadas(politicas: dict) -> list:
    return sorted(f"{p['config']['codigo']}:{p['config']['version']}" for p in politicas.values())


def comprobar_carga(registro: Path, politicas: dict, espera: float = 10.0, dormir=time.sleep, ahora=time.monotonic) -> str | None:
    """None si Rspamd cargo EXACTAMENTE las politicas esperadas (versiones incluidas); si no, un motivo corto sin contenido del registro.

    `recargar` correcto y el servicio activo no prueban que el modulo Lua leyo el archivo: la prueba es su propia linea de carga en el registro.
    """
    meta, limite = esperadas(politicas), ahora() + espera
    while True:
        vistas = cargadas_segun_registro(registro)
        if vistas == meta:
            return None
        motivo = "CARGA_NO_VERIFICABLE" if vistas is None else "CARGA_DISTINTA"
        if ahora() >= limite:
            return motivo
        dormir(1)


# Acciones efectivas de Rspamd (SMTP-06A, 2026-11-16): sin "quarantine" registrada, set_pre_result lanza "unknown action quarantine" y el mensaje se entrega.
COMANDO_ACCIONES = ["rspamadm", "configdump", "actions"]
_ACCION_QUARANTINE = re.compile(r"(?m)^\s*quarantine\b")


def accion_quarantine_registrada(ejecutar, comando=COMANDO_ACCIONES) -> str | None:
    """None si `rspamadm configdump actions` lista `quarantine`; si no, un motivo corto (sin contenido de la salida)."""
    try:
        r = ejecutar(comando, capture_output=True, timeout=60)
    except (OSError, subprocess.SubprocessError):
        return "NO_EJECUTABLE:" + comando[0]
    salida = r.stdout.decode("utf-8", errors="replace") if isinstance(getattr(r, "stdout", None), bytes) else str(getattr(r, "stdout", "") or "")
    if r.returncode != 0:
        return "FALLO:" + " ".join(comando[:2])
    return None if _ACCION_QUARANTINE.search(salida) else "ACCION_QUARANTINE_NO_REGISTRADA"


def _ejecutar_ordenes(ordenes, ejecutar) -> str | None:
    """None si todas terminaron bien; si no, el nombre de la orden que fallo (sin su salida: puede contener datos)."""
    for orden in ordenes:
        try:
            if ejecutar(orden, capture_output=True, timeout=60).returncode != 0:
                return "FALLO:" + " ".join(orden[:2])
        except (OSError, subprocess.SubprocessError):
            return "NO_EJECUTABLE:" + orden[0]
    return None


def sincronizar(archivo: Path, url: str, clave: str, ordenes=None, timeout: float = 15, abrir=_ABRIR, ejecutar=None,
                registro_rspamd: Path | None = None, espera_carga: float = 10.0, dormir=time.sleep,
                comando_acciones: list | None = None, grupo_lectura: str | None = None) -> dict:
    """Tira los despliegues pendientes de esta fuente, los instala uno a uno en `archivo` (lo lee el modulo Lua de Rspamd) y confirma.

    Instalar = escribir el archivo, comprobar la configuracion de Rspamd, recargarlo y (si se indica `registro_rspamd`) comprobar en su registro
    que el modulo Lua cargo exactamente las politicas esperadas. Si algo falla se restaura el archivo anterior y se confirma FALLIDO: una
    politica nunca figura como aplicada sin haberlo sido. Si IncideSec no responde, Rspamd sigue con las politicas
    instaladas. Un despliegue ya instalado (confirmacion perdida) solo se vuelve a confirmar.
    """
    ordenes = ORDENES_APLICAR if ordenes is None else ordenes
    ejecutar = ejecutar or subprocess.run
    base = url.rstrip("/") + "/politicas"
    res = {"confirmados": 0, "fallidos": 0, "error": None}
    cabeceras = {"X-Incidesec-Api-Key": clave} | _UA | cabeceras_acceso()

    def pedir(ruta, cuerpo=None):
        datos = None if cuerpo is None else json.dumps(cuerpo).encode()
        h = cabeceras | ({"Content-Type": "application/json"} if datos else {})
        with abrir(urllib.request.Request(ruta, data=datos, method="POST" if datos else "GET", headers=h), timeout=timeout) as r:
            return json.loads(r.read() or b"{}")

    def verificar(politicas):
        # Rspamd corre con otro usuario: si no puede leer el archivo, carga 0 politicas y la recarga "correcta" no lo delata
        if grupo_lectura and (e := lectura_rspamd(archivo, grupo_lectura)):
            return e
        # una politica RETENER activa solo es aplicable si Rspamd conoce la accion quarantine; si no, FALLIDO (no se confirma lo que no retendria)
        if comando_acciones and any(p["config"]["accion"] == "RETENER" and p["config"]["activa"] for p in politicas.values()):
            fallo = accion_quarantine_registrada(ejecutar, comando_acciones)
            if fallo:
                return fallo
        return comprobar_carga(registro_rspamd, politicas, espera_carga, dormir) if registro_rspamd else None

    def confirmar(d, estado, error=None):
        cuerpo = {"estado": estado} | ({"hashAplicado": d["hash"]} if estado == "CONFIRMADO" else {}) | ({"error": error} if error else {})
        try:
            pedir(f"{base}/{d['id']}/resultado", cuerpo)
        except urllib.error.HTTPError as e:
            # 409: IncideSec ya registro OTRO resultado (p. ej. otro gateway de la misma fuente): no se reintenta, pero se avisa
            res["error"] = "DESPLIEGUE_CERRADO" if e.code == 409 else f"HTTP_{e.code}"
        except (urllib.error.URLError, OSError, ValueError) as e:
            res["error"] = type(e).__name__  # el despliegue sigue EN_PROCESO: en la proxima vuelta solo se reconfirma
        res["confirmados" if estado == "CONFIRMADO" else "fallidos"] += 1

    try:
        despliegues = pedir(base).get("despliegues") or []
    except urllib.error.HTTPError as e:
        res["error"] = f"HTTP_{e.code}"
        return res
    except (urllib.error.URLError, OSError, ValueError) as e:
        res["error"] = type(e).__name__
        return res
    try:
        vigentes = json.loads(archivo.read_text("utf-8"))
        if not isinstance(vigentes, dict) or not isinstance(vigentes.get("politicas"), dict):
            raise ValueError
    except FileNotFoundError:
        vigentes = {"politicas": {}}
    except (OSError, ValueError):
        res["error"] = "ARCHIVO_LOCAL_ILEGIBLE"  # no se sobrescribe lo que Rspamd aplica hoy
        return res
    for d in despliegues:
        try:
            cfg = validar_despliegue(d)
        except (ValueError, KeyError, TypeError) as e:
            if isinstance(d, dict) and isinstance(d.get("id"), str):
                confirmar(d | {"hash": ""}, "FALLIDO", str(e) if isinstance(e, ValueError) else "CONFIG_INVALIDA")
            continue
        pid, actual = d["politicaId"], vigentes["politicas"].get(d["politicaId"])
        if (d["tipo"] == "PUBLICAR" and actual and actual.get("hash") == d["hash"]) or (d["tipo"] == "DESACTIVAR" and actual is None):
            # ya esta en el archivo (confirmacion perdida o caida antes de recargar): se recarga igualmente para no confirmar algo que
            # Rspamd quiza aun no aplica (auditoria 2026-11-16, ALTO-3)
            if grupo_lectura and lectura_rspamd(archivo, grupo_lectura):
                # archivo de una instalacion anterior con otro modo/grupo: se reescribe el MISMO contenido con el modo y grupo correctos
                _escribir(archivo, archivo.read_text("utf-8"), *_PERMISOS_POLITICAS(grupo_lectura))
            fallo = _ejecutar_ordenes(ordenes, ejecutar) or verificar(vigentes["politicas"])
            confirmar(d, "FALLIDO", fallo) if fallo else confirmar(d, "CONFIRMADO")
            continue
        nuevo = {"politicas": dict(vigentes["politicas"])}
        if d["tipo"] == "PUBLICAR":
            nuevo["politicas"][pid] = {"hash": d["hash"], "config": cfg}
        else:
            nuevo["politicas"].pop(pid, None)
        anterior = archivo.read_text("utf-8") if archivo.exists() else None
        archivo.parent.mkdir(parents=True, exist_ok=True)
        _escribir(archivo, json.dumps(nuevo, ensure_ascii=False, sort_keys=True), *_PERMISOS_POLITICAS(grupo_lectura))
        fallo = _ejecutar_ordenes(ordenes, ejecutar) or verificar(nuevo["politicas"])
        if fallo:
            if anterior is None:
                archivo.unlink(missing_ok=True)
            else:
                _escribir(archivo, anterior, *_PERMISOS_POLITICAS(grupo_lectura))
            _ejecutar_ordenes(ordenes, ejecutar)  # mejor esfuerzo: Rspamd vuelve a la configuracion anterior
            confirmar(d, "FALLIDO", fallo)
        else:
            vigentes = nuevo
            confirmar(d, "CONFIRMADO")
    return res


# ---------------------------------------------------------------- ordenes (H-13: retener o liberar UN mensaje)

_COLA_ORDEN = re.compile(r"[0-9A-Za-z]{6,20}")
_ID_ORDEN = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
# Unica orden privilegiada: un envoltorio de root (gateway/scripts/incidesec-postsuper) que vuelve a validar la cola y solo ejecuta
# `postsuper -H <cola>` o `postsuper -h <cola>`. sudoers autoriza ese archivo y nada mas; nunca `postsuper` directamente (admitiria ALL).
ORDEN_POSTSUPER = ["sudo", "-n", "/usr/local/sbin/incidesec-postsuper"]
_ACCION_ORDEN = {"LIBERAR": "liberar", "RETENER": "retener"}


def estado_cola(cola: str, ejecutar) -> dict | None:
    """Estado REAL del mensaje en Postfix (`postqueue -j`, una linea JSON por mensaje). None si la cola ya no existe."""
    r = ejecutar(["postqueue", "-j"], capture_output=True, timeout=60)
    if r.returncode != 0:
        raise OSError("postqueue")
    for linea in (r.stdout or b"").decode("utf-8", errors="replace").splitlines():
        try:
            m = json.loads(linea)
        except ValueError:
            continue
        if isinstance(m, dict) and m.get("queue_id") == cola:
            return m
    return None


def ejecutar_ordenes(spool: Path, url: str, clave: str, timeout: float = 15, abrir=_ABRIR, ejecutar=None) -> dict:
    """Tira las ordenes aprobadas de esta fuente, comprueba el estado real de cada mensaje y ejecuta solo esa orden sobre esa cola.

    Comprobaciones antes de ejecutar: id y cola con formato estricto; LIBERAR exige que el mensaje este en la cola hold; RETENER, que este en
    cola y aun no retenido; si IncideSec informa el destinatario, debe figurar en el mensaje (una cola reutilizada por Postfix es OTRO mensaje).
    El resultado se guarda en disco antes de confirmarlo: si la confirmacion se pierde, la siguiente vuelta solo reconfirma (no repite postsuper).
    EJECUTADA = Postfix acepto la orden; la entrega la demuestra despues el registro de Postfix (status=sent) que informa `postfix`.
    """
    ejecutar = ejecutar or subprocess.run
    base = url.rstrip("/") + "/ordenes"
    res = {"ejecutadas": 0, "fallidas": 0, "error": None}
    hechas_f = spool / "ordenes-resueltas.json"
    try:
        hechas = json.loads(hechas_f.read_text("utf-8"))
        if not isinstance(hechas, dict):
            raise ValueError
    except FileNotFoundError:
        hechas = {}
    except (OSError, ValueError):
        res["error"] = "ARCHIVO_LOCAL_ILEGIBLE"  # sin el registro local no se sabe que ya se ejecuto: no se ejecuta nada
        return res
    cab = {"X-Incidesec-Api-Key": clave} | _UA | cabeceras_acceso()

    def pedir(ruta, cuerpo=None):
        datos = None if cuerpo is None else json.dumps(cuerpo).encode()
        h = cab | ({"Content-Type": "application/json"} if datos else {})
        with abrir(urllib.request.Request(ruta, data=datos, method="POST" if datos else "GET", headers=h), timeout=timeout) as r:
            return json.loads(r.read() or b"{}")

    try:
        ordenes = pedir(base).get("ordenes") or []
    except urllib.error.HTTPError as e:
        res["error"] = f"HTTP_{e.code}"
        return res
    except (urllib.error.URLError, OSError, ValueError) as e:
        res["error"] = type(e).__name__
        return res
    for o in ordenes:
        if not isinstance(o, dict) or not isinstance(o.get("id"), str) or not _ID_ORDEN.fullmatch(o["id"]):
            continue  # sin id valido no hay a quien informar
        oid = o["id"]
        if oid not in hechas:
            hechas[oid] = _resolver_orden(o, ejecutar)
            spool.mkdir(parents=True, exist_ok=True)
            _escribir(hechas_f, json.dumps(hechas, sort_keys=True))
        estado, codigo = hechas[oid]
        try:
            pedir(f"{base}/{oid}/resultado", {"estado": estado, "codigo": codigo})
        except urllib.error.HTTPError as e:
            res["error"] = "ORDEN_CERRADA" if e.code == 409 else f"HTTP_{e.code}"
        except (urllib.error.URLError, OSError, ValueError) as e:
            res["error"] = type(e).__name__  # se reconfirma en la proxima vuelta, sin volver a ejecutar
        res["ejecutadas" if estado == "EJECUTADA" else "fallidas"] += 1
    return res


def _resolver_orden(o: dict, ejecutar) -> list:
    tipo, cola, dest = o.get("tipo"), o.get("smtpQueueId"), o.get("destinatario")
    if tipo not in _ACCION_ORDEN or not isinstance(cola, str) or not _COLA_ORDEN.fullmatch(cola):
        return ["FALLIDA", "ORDEN_INVALIDA"]
    try:
        actual = estado_cola(cola, ejecutar)
    except (OSError, subprocess.SubprocessError):
        return ["FALLIDA", "POSTQUEUE_NO_DISPONIBLE"]
    if actual is None:
        return ["FALLIDA", "NO_EN_COLA"]
    if isinstance(dest, str) and dest:
        direcciones = {str(r.get("address", "")).lower() for r in actual.get("recipients") or [] if isinstance(r, dict)}
        if dest.lower() not in direcciones:
            return ["FALLIDA", "MENSAJE_DISTINTO"]
    if tipo == "LIBERAR" and actual.get("queue_name") != "hold":
        return ["FALLIDA", "NO_EN_HOLD"]
    if tipo == "RETENER" and actual.get("queue_name") == "hold":
        return ["FALLIDA", "YA_EN_HOLD"]
    try:
        r = ejecutar(ORDEN_POSTSUPER + [_ACCION_ORDEN[tipo], cola], capture_output=True, timeout=60)
    except (OSError, subprocess.SubprocessError):
        return ["FALLIDA", "POSTSUPER_NO_EJECUTABLE"]
    if r.returncode != 0:
        return ["FALLIDA", "FALLO_POSTSUPER"]
    return ["EJECUTADA", "LIBERADA" if tipo == "LIBERAR" else "RETENIDA"]


def tomar_cerrojo(archivo: Path):
    """Una sola instancia de `ordenes` a la vez: dos procesos podrian ejecutar postsuper sobre la misma cola antes de guardar el resultado.

    Devuelve el archivo abierto (el cerrojo vive mientras siga abierto) o None si otra instancia lo tiene. fcntl solo existe en POSIX (el
    gateway es Ubuntu); en Windows no hay cerrojo y se devuelve True (laboratorio).
    """
    try:
        import fcntl
    except ImportError:
        return True
    archivo.parent.mkdir(parents=True, exist_ok=True)
    f = open(archivo, "a")
    try:
        fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        f.close()
        return None
    return f


def sincronizar_exclusivo(archivo: Path, url: str, clave: str, bloqueo: Path, **kw) -> dict:
    """sincronizar bajo el cerrojo de una sola instancia: dos vueltas a la vez podrian pisar el archivo de politicas y confirmar a ciegas."""
    cerrojo = tomar_cerrojo(bloqueo)
    if cerrojo is None:
        return {"confirmados": 0, "fallidos": 0, "error": None, "omitida": "YA_EN_EJECUCION"}
    try:
        return sincronizar(archivo, url, clave, **kw)
    finally:
        if cerrojo is not True:
            cerrojo.close()


def ejecutar_ordenes_exclusivo(spool: Path, url: str, clave: str, **kw) -> dict:
    """ejecutar_ordenes bajo el cerrojo de una sola instancia: si otro proceso `ordenes` esta en curso, no ejecuta nada y lo informa."""
    cerrojo = tomar_cerrojo(spool / "ordenes.lock")
    if cerrojo is None:
        return {"ejecutadas": 0, "fallidas": 0, "error": None, "omitida": "YA_EN_EJECUCION"}
    try:
        return ejecutar_ordenes(spool, url, clave, **kw)
    finally:
        if cerrojo is not True:
            cerrojo.close()


# ---------------------------------------------------------------- contenido bajo demanda (D: ver UN correo retenido)

# Unica lectura privilegiada: un envoltorio de root (gateway/scripts/incidesec-postcat) que valida la cola y solo ejecuta `postcat -q <cola>`
# (lectura; nunca modifica la cola) con la salida acotada. sudoers autoriza ese archivo y nada mas.
ORDEN_POSTCAT = ["sudo", "-n", "/usr/local/sbin/incidesec-postcat"]
MAX_LECTURA = 2 * 1024 * 1024
MAX_TEXTO = 200_000       # ContenidoCorreoDtos.MAX_TEXTO
MAX_HTML = 400_000        # ContenidoCorreoDtos.MAX_HTML
MAX_URLS, MAX_ADJUNTOS, MAX_PARTES = 200, 50, 300
MAX_CUERPO_JSON = 1_800_000  # el canal del gateway acepta 2 MiB (ColectorSecurityConfig.MAX_CUERPO_BYTES)
_CABECERAS_VISIBLES = ("from", "to", "cc", "reply-to", "return-path", "sender", "subject", "date", "message-id", "received-spf",
                       "authentication-results", "x-mailer", "user-agent", "content-type", "mime-version", "x-originating-ip")
_URL = re.compile(r"https?://[^\s<>\"'()\[\]{}\\]+", re.IGNORECASE)
_CONTROL_TEXTO = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")
_CONTROL_LINEA = re.compile(r"[\x00-\x1f\x7f]")


def cuerpo_de_postcat(salida: bytes) -> bytes | None:
    """Mensaje tal como lo guardo Postfix: lo que hay entre `*** MESSAGE CONTENTS` y `*** HEADER EXTRACTED` de `postcat -q`. None si no hay marca."""
    dentro, res = False, []
    for linea in salida.split(b"\n"):
        if linea.startswith(b"*** MESSAGE CONTENTS"):
            dentro = True
            continue
        if dentro and (linea.startswith(b"*** HEADER EXTRACTED") or linea.startswith(b"*** MESSAGE FILE END")):
            break
        if dentro:
            res.append(linea)
    return b"\n".join(res) if dentro else None


def _linea(v, tope: int) -> str:
    return _CONTROL_LINEA.sub(" ", str(v))[:tope]


def _texto_de_parte(p) -> str:
    datos = p.get_payload(decode=True) or b""
    try:
        return datos.decode(p.get_content_charset() or "utf-8", errors="replace")
    except LookupError:  # charset declarado inexistente
        return datos.decode("utf-8", errors="replace")


def analizar_mensaje(crudo: bytes) -> dict:
    """Extrae del mensaje solo lo que la pantalla muestra: cabeceras de una lista blanca, texto, HTML, URLs (texto) y METADATOS de adjuntos.
    Nunca devuelve el contenido de un adjunto ni lo ejecuta. Todo tamano esta acotado; el resultado es NO CONFIABLE para quien lo reciba."""
    import email
    from email import policy
    msg = email.message_from_bytes(crudo, policy=policy.compat32)
    cabeceras = {}
    for nombre in _CABECERAS_VISIBLES:
        valores = msg.get_all(nombre) or []
        if valores:
            cabeceras[nombre] = _linea(" | ".join(str(v) for v in valores[:3]), 2000)
    recibidas = msg.get_all("received") or []
    if recibidas:
        cabeceras["received"] = _linea(" | ".join(str(v) for v in recibidas[:5]), 2000)
    texto = html = None
    adjuntos, truncado = [], False
    for n, p in enumerate(msg.walk()):
        if n >= MAX_PARTES:
            truncado = True
            break
        if p.is_multipart():
            continue
        tipo = p.get_content_type()
        nombre = p.get_filename()
        if nombre or (p.get("content-disposition") or "").lower().startswith("attachment"):
            if len(adjuntos) < MAX_ADJUNTOS:
                adjuntos.append({"nombre": _linea(nombre or "(sin nombre)", 255) or "(sin nombre)", "tipo": _linea(tipo, 120),
                                 "tamano": len(p.get_payload(decode=True) or b"")})
            else:
                truncado = True
        elif tipo == "text/plain" and texto is None:
            texto = _texto_de_parte(p)
        elif tipo == "text/html" and html is None:
            html = _texto_de_parte(p)
    texto = _CONTROL_TEXTO.sub("", texto or "")
    html = _CONTROL_TEXTO.sub("", html or "")
    urls, vistas = [], set()
    for fuente in (texto, html):
        for u in _URL.findall(fuente):
            u = _linea(u.rstrip(".,;:!?"), 2000)
            if u and u not in vistas:
                vistas.add(u)
                urls.append(u)
    if len(urls) > MAX_URLS:
        urls, truncado = urls[:MAX_URLS], True
    if len(texto) > MAX_TEXTO:
        texto, truncado = texto[:MAX_TEXTO], True
    if len(html) > MAX_HTML:
        html, truncado = html[:MAX_HTML], True
    return {"cabeceras": cabeceras, "texto": texto or None, "html": html or None, "urls": urls, "adjuntos": adjuntos, "truncado": truncado}


def _resolver_contenido(o: dict, ejecutar) -> tuple:
    """Devuelve (estado, codigo, contenido|None). Antes de leer comprueba con `postqueue -j` que la cola existe y que el destinatario esperado
    figura en ella: Postfix reutiliza identificadores y la solicitud puede referirse a un mensaje que ya salio."""
    cola, dest = o.get("smtpQueueId"), o.get("destinatario")
    if not isinstance(cola, str) or not _COLA_ORDEN.fullmatch(cola):
        return "ERROR", "ORDEN_INVALIDA", None
    try:
        actual = estado_cola(cola, ejecutar)
    except (OSError, subprocess.SubprocessError):
        return "ERROR", "POSTQUEUE_NO_DISPONIBLE", None
    if actual is None:
        return "ERROR", "NO_EN_COLA", None
    if isinstance(dest, str) and dest:
        direcciones = {str(r.get("address", "")).lower() for r in actual.get("recipients") or [] if isinstance(r, dict)}
        if dest.lower() not in direcciones:
            return "ERROR", "MENSAJE_DISTINTO", None
    try:
        r = ejecutar(ORDEN_POSTCAT + [cola], capture_output=True, timeout=30)
    except (OSError, subprocess.SubprocessError):
        return "ERROR", "POSTCAT_NO_EJECUTABLE", None
    if r.returncode != 0:
        return "ERROR", "FALLO_POSTCAT", None
    salida = r.stdout or b""
    recortada = len(salida) > MAX_LECTURA
    crudo = cuerpo_de_postcat(salida[:MAX_LECTURA])
    if crudo is None:
        return "ERROR", "FORMATO_POSTCAT_DESCONOCIDO", None
    contenido = analizar_mensaje(crudo)
    contenido["truncado"] = contenido["truncado"] or recortada
    if len(json.dumps(contenido)) > MAX_CUERPO_JSON:  # escapes JSON de un mensaje hostil: se omite el HTML antes que perder la respuesta
        contenido["html"], contenido["truncado"] = None, True
    if len(json.dumps(contenido)) > MAX_CUERPO_JSON:
        return "ERROR", "MENSAJE_DEMASIADO_GRANDE", None
    return "LISTO", "LEIDO", contenido


def ejecutar_contenido(url: str, clave: str, timeout: float = 15, abrir=_ABRIR, ejecutar=None) -> dict:
    """Tira las solicitudes de contenido de ESTA fuente (clave ORDENES) y devuelve a IncideSec lo leido de la cola. Solo lectura: no libera, no
    retiene, no borra y no guarda nada en disco (el contenido no se persiste en el gateway ni en el spool). Sin estado local: una solicitud ya
    tomada que no se confirma vence en IncideSec (90 s) y la persona la vuelve a pedir."""
    ejecutar = ejecutar or subprocess.run
    base = url.rstrip("/") + "/ordenes/contenido"
    res = {"leidos": 0, "fallidos": 0, "error": None}
    cab = {"X-Incidesec-Api-Key": clave} | _UA | cabeceras_acceso()

    def pedir(ruta, cuerpo=None):
        datos = None if cuerpo is None else json.dumps(cuerpo).encode()
        h = cab | ({"Content-Type": "application/json"} if datos else {})
        with abrir(urllib.request.Request(ruta, data=datos, method="POST" if datos else "GET", headers=h), timeout=timeout) as r:
            return json.loads(r.read() or b"{}")

    try:
        solicitudes = pedir(base).get("solicitudes") or []
    except urllib.error.HTTPError as e:
        res["error"] = f"HTTP_{e.code}"
        return res
    except (urllib.error.URLError, OSError, ValueError) as e:
        res["error"] = type(e).__name__
        return res
    for o in solicitudes[:20]:
        if not isinstance(o, dict) or not isinstance(o.get("id"), str) or not _ID_ORDEN.fullmatch(o["id"]):
            continue
        estado, codigo, contenido = _resolver_contenido(o, ejecutar)
        cuerpo = {"estado": estado, "codigo": codigo}
        if contenido is not None:
            cuerpo["contenido"] = contenido
        try:
            pedir(f"{base}/{o['id']}", cuerpo)
        except urllib.error.HTTPError as e:
            res["error"] = f"HTTP_{e.code}"
        except (urllib.error.URLError, OSError, ValueError) as e:
            res["error"] = type(e).__name__
        res["leidos" if estado == "LISTO" else "fallidos"] += 1
    return res


# ---------------------------------------------------------------- linea de ordenes

def main(argv=None) -> int:
    p = argparse.ArgumentParser(description="Adaptador IncideSec del gateway de correo")
    p.add_argument("orden", choices=["postfix", "escuchar", "enviar", "politicas", "ordenes"])
    p.add_argument("--spool", default="/var/spool/incidesec-adaptador")
    p.add_argument("--puerto", type=int, default=8765)
    p.add_argument("--politicas", default="/var/lib/incidesec-adaptador/politicas.json", help="archivo que lee el modulo Lua de Rspamd")
    p.add_argument("--registro-rspamd", default="/var/log/rspamd/rspamd.log",
                   help="registro de Rspamd donde se comprueba la carga del modulo Lua tras recargar (cadena vacia: no comprobar; NO recomendado)")
    p.add_argument("--archivo", default="", help="postfix: sigue este registro (p. ej. /var/log/mail.log) con posicion persistente, en vez de leer la entrada estandar")
    p.add_argument("--posicion", default="", help="postfix --archivo: archivo de posicion (por defecto <spool>/postfix.pos)")
    p.add_argument("--desde-inicio", action="store_true", help="postfix --archivo: sin posicion guardada, empieza por el principio (primera instalacion)")
    p.add_argument("--grupo-rspamd", default="_rspamd",
                   help="grupo del proceso de Rspamd: el archivo de politicas queda 0640 con ese grupo y se comprueba que puede leerlo (vacio: no comprobar)")
    a = p.parse_args(argv)
    spool = Path(a.spool)
    if a.orden == "postfix" and a.archivo:
        seguir_registro(Path(a.archivo), Path(a.posicion) if a.posicion else spool / "postfix.pos", spool, desde_inicio=a.desde_inicio)
        return 0
    if a.orden == "postfix":
        errores = leer_postfix(sys.stdin.buffer, spool)
        if errores:
            print(f"lineas no procesadas: {errores}", file=sys.stderr)
        return 0
    if a.orden == "escuchar":
        crear_receptor(spool, a.puerto).serve_forever()
        return 0
    # la clave llega por el entorno (EnvironmentFile de systemd, modo 600); nunca por argumentos ni por archivos versionados.
    # H-14: una clave por funcion; la de ingesta no sirve para politicas ni para ordenes (IncideSec responde 403).
    variable = {"enviar": "INCIDESEC_CLAVE_COLECTOR", "politicas": "INCIDESEC_CLAVE_POLITICAS", "ordenes": "INCIDESEC_CLAVE_ORDENES"}[a.orden]
    url, clave = os.environ.get("INCIDESEC_URL"), os.environ.get(variable)
    if not url or not clave or not url.startswith("https://"):
        print(f"Faltan INCIDESEC_URL (https://.../api/ingesta/correo) o {variable}", file=sys.stderr)
        return 2
    try:
        cabeceras_acceso()
    except ValueError:
        print("INCIDESEC_CF_ACCESS_CLIENT_ID e INCIDESEC_CF_ACCESS_CLIENT_SECRET: se necesitan los dos, con valores validos", file=sys.stderr)
        return 2
    if a.orden == "politicas":
        res = sincronizar_exclusivo(Path(a.politicas), url, clave, spool / "politicas.lock", registro_rspamd=Path(a.registro_rspamd) if a.registro_rspamd else None,
                                    comando_acciones=COMANDO_ACCIONES, grupo_lectura=a.grupo_rspamd or None)
    elif a.orden == "ordenes":
        res = ejecutar_ordenes_exclusivo(spool, url, clave)
        res["contenido"] = ejecutar_contenido(url, clave)  # solo lectura de la cola; el error propio no oculta el de las ordenes
    else:
        res = enviar(spool, url, clave)
    print(json.dumps(res))
    return 1 if res["error"] not in (None, "EN_ESPERA") else 0


if __name__ == "__main__":
    sys.exit(main())
