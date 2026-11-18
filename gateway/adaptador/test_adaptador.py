"""Pruebas sinteticas del adaptador (sin Postfix ni Rspamd; la red se limita a 127.0.0.1). Ejecutar: python -m unittest -v test_adaptador
Dominios .invalid y .test e IP de documentacion (RFC 5737): ningun dato real.
"""
import io
import json
import multiprocessing
import os
import re
import tempfile
import threading
import time
import unicodedata
import unittest
import unittest.mock
import urllib.error
import urllib.request
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import incidesec_adaptador as ad

AHORA = lambda: datetime(2026, 11, 15, 12, 0, 0, tzinfo=timezone.utc)  # noqa: E731

# Reglas de CorreoNormalizador.java que un evento debe cumplir para no ser RECHAZADO por IncideSec.
CAMPOS = {"smtpQueueId", "smtpSesionId", "messageId", "remitente", "destinatario", "asunto", "fase", "fechaEvento", "resultadoSpf",
          "resultadoDkim", "resultadoDmarc", "puntuacionRspamd", "simbolosRspamd", "accionRspamd", "accionSmtp", "codigoRespuestaSmtp",
          "estadoRelay", "motivoTecnico", "referenciaLog", "severidadTecnica", "adjuntos"}
TOPES = {"messageId": 998, "asunto": 998, "motivoTecnico": 2000, "referenciaLog": 500}


def cumple_contrato(e: dict) -> None:
    assert set(e) <= CAMPOS, set(e) - CAMPOS
    assert e["fase"] in {"FILTRADO", "ENTREGA"}
    assert re.fullmatch(r"[A-Za-z0-9._-]{1,160}", e["smtpQueueId"])
    assert re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ", e["fechaEvento"])
    accion, relay = e.get("accionSmtp", "DESCONOCIDA"), e.get("estadoRelay", "NO_APLICA")
    assert accion in {"ENTREGAR", "ADVERTIR", "RETENER", "RECHAZAR", "DIFERIR", "DESCARTAR", "DESCONOCIDA"}
    assert relay in {"NO_APLICA", "PENDIENTE", "ENTREGADO", "FALLIDO"}
    if accion in {"RECHAZAR", "DESCARTAR", "RETENER"}:
        assert relay == "NO_APLICA"  # no se asume entrega de lo rechazado o retenido
    if relay == "ENTREGADO":
        assert accion in {"ENTREGAR", "ADVERTIR"} and e["fase"] == "ENTREGA"
    for campo in ("resultadoSpf", "resultadoDkim", "resultadoDmarc"):
        assert e.get(campo) in {None, "PASS", "FAIL", "SOFTFAIL", "NEUTRAL", "NONE", "TEMPERROR", "PERMERROR"}
    if "accionRspamd" in e:
        assert re.fullmatch(r"[a-z0-9 _-]{1,80}", e["accionRspamd"])
    for campo, tope in TOPES.items():  # sin control, formato ni separadores de linea, y dentro del tope
        if campo in e:
            assert 0 < len(e[campo]) <= tope
            assert not any(unicodedata.category(c) in ("Cc", "Cf", "Zl", "Zp") for c in e[campo]), campo
    for campo in ("remitente", "destinatario"):
        if campo in e and e[campo] != "<>":
            assert re.fullmatch(r"[^\s<>\x00-\x1f\x7f]{1,320}", e[campo]), campo
    if "puntuacionRspamd" in e:
        assert abs(e["puntuacionRspamd"]) <= 1000


class Servidor:
    """Doble de urlopen: guarda las peticiones y responde lo que se le programe."""

    def __init__(self, *respuestas):
        self.respuestas, self.peticiones = list(respuestas), []

    def __call__(self, peticion, timeout):
        cuerpo = json.loads(peticion.data)
        self.peticiones.append((dict(peticion.header_items()), cuerpo))
        r = self.respuestas.pop(0) if self.respuestas else "ok"
        if isinstance(r, Exception):
            raise r
        if r == "ok":
            r = {"registrados": len(cuerpo["eventos"]), "duplicados": 0, "resultados": []}
        return io.BytesIO(json.dumps(r).encode())


def http(codigo):
    return urllib.error.HTTPError("https://incidesec.invalid", codigo, "x", {}, io.BytesIO(b""))


def rechazo(indice, motivo):
    return {"registrados": 0, "duplicados": 0, "fallidos": 1, "resultados": [{"indice": indice, "resultado": "RECHAZADA", "motivo": motivo}]}


class ConSpool(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.spool = Path(self.tmp.name)
        self.addCleanup(self.tmp.cleanup)

    def pendientes(self):
        return sorted(p.name for p in (self.spool / "pendientes").glob("*.json"))

    def motivos(self):
        return sorted(p.read_text() for p in (self.spool / "rechazados").glob("*.motivo"))


class EnvioTest(ConSpool):
    def encolar(self, n):
        return [ad.encolar(self.spool, {"smtpQueueId": f"Q{i}", "fase": "FILTRADO"}) for i in range(n)]

    def enviar(self, servidor, ahora=lambda: 1000.0):
        return ad.enviar(self.spool, "https://incidesec.invalid/api/ingesta/correo", "clave-de-prueba", abrir=servidor, ahora=ahora)

    def test_entrega_y_vacia_la_cola_con_la_clave_en_la_cabecera(self):
        self.encolar(3)
        s = Servidor()
        res = self.enviar(s)
        self.assertEqual((res["registrados"], res["pendientes"], res["error"]), (3, 0, None))
        cabeceras, cuerpo = s.peticiones[0]
        self.assertEqual(cabeceras["X-incidesec-api-key"], "clave-de-prueba")
        self.assertRegex(cuerpo["idempotenciaClave"], r"^[A-Za-z0-9_.:-]{1,180}$")
        self.assertEqual(self.pendientes(), [])

    def test_sin_conectividad_no_pierde_eventos_y_reintenta_con_la_misma_clave(self):
        self.encolar(2)
        caido = Servidor(urllib.error.URLError("sin ruta"))
        res = self.enviar(caido)
        self.assertEqual((res["pendientes"], res["error"]), (2, "URLError"))
        self.assertEqual(self.enviar(Servidor())["error"], "EN_ESPERA")  # espera creciente: aun no toca
        s = Servidor()
        res = self.enviar(s, ahora=lambda: 1000.0 + 61)
        self.assertEqual((res["registrados"], res["pendientes"]), (2, 0))
        # deduplicacion: el reintento del mismo lote lleva la misma clave de idempotencia
        self.assertEqual(caido.peticiones[0][1]["idempotenciaClave"], s.peticiones[0][1]["idempotenciaClave"])

    def test_error_del_servidor_o_credencial_rechazada_conserva_la_cola(self):
        for codigo in (503, 401, 429):
            with self.subTest(codigo):
                (self.spool / "estado.json").unlink(missing_ok=True)
                self.encolar(1)
                n = len(self.pendientes())
                res = self.enviar(Servidor(http(codigo)))
                self.assertEqual((res["error"], res["pendientes"]), (f"HTTP_{codigo}", n))

    def test_evento_rechazado_por_incidesec_se_aparta_y_el_resto_se_entrega(self):
        self.encolar(3)
        res = self.enviar(Servidor({"registrados": 2, "duplicados": 0,
                                    "resultados": [{"indice": 1, "resultado": "RECHAZADA", "motivo": "FECHA_INVALIDA"}]}))
        self.assertEqual((res["registrados"], res["rechazados"], res["pendientes"]), (2, 1, 0))
        self.assertEqual(self.motivos(), ["FECHA_INVALIDA"])

    def test_un_400_o_413_del_lote_se_divide_para_no_arrastrar_a_los_eventos_validos(self):
        for codigo in (400, 413):
            with self.subTest(codigo):
                self.encolar(3)
                s = Servidor(http(codigo), "ok", http(codigo), "ok")
                res = self.enviar(s)
                self.assertEqual((res["registrados"], res["rechazados"], res["pendientes"], res["error"]), (2, 1, 0, None))
                self.assertEqual([len(c["eventos"]) for _, c in s.peticiones], [3, 1, 1, 1])

    def test_lotes_de_cien_y_archivo_ilegible(self):
        self.encolar(101)
        (self.spool / "pendientes" / "00000000000000000000-roto.json").write_text("{", encoding="utf-8")
        (self.spool / "estado.json").write_text("no es json", encoding="utf-8")  # un estado corrupto no detiene el envio
        s = Servidor()
        res = self.enviar(s)
        self.assertEqual([len(c["eventos"]) for _, c in s.peticiones], [99, 2])
        self.assertEqual((res["registrados"], res["rechazados"], res["pendientes"]), (101, 1, 0))

    def test_respuesta_repetida_con_rechazos_se_reenvia_uno_a_uno(self):
        # tras un timeout, IncideSec repite el resultado guardado SIN decir que evento rechazo: no se puede borrar el lote a ciegas
        self.encolar(2)
        repetida = {"repetida": True, "registrados": 1, "fallidos": 1, "resultados": []}
        s = Servidor(repetida, {"registrados": 0, "duplicados": 1, "resultados": []}, rechazo(0, "ASUNTO_INVALIDO"))
        res = self.enviar(s)
        self.assertEqual([len(c["eventos"]) for _, c in s.peticiones], [2, 1, 1])
        self.assertEqual((res["duplicados"], res["rechazados"], res["pendientes"]), (1, 1, 0))
        self.assertEqual(self.motivos(), ["ASUNTO_INVALIDO"])

    def test_fallo_de_lectura_no_descarta_el_evento(self):
        self.encolar(1)
        (self.spool / "pendientes" / "00000000000000000000-ilegible.json").mkdir()  # leerlo da OSError, no JSON invalido
        s = Servidor()
        res = self.enviar(s)
        self.assertIsNotNone(res["error"])
        self.assertEqual((len(s.peticiones), res["pendientes"], res["rechazados"]), (0, 2, 0))

    def test_entrega_sin_filtrado_previo_se_reintenta_y_solo_despues_se_aparta(self):
        self.encolar(1)
        antes = self.pendientes()
        res = self.enviar(Servidor(rechazo(0, "SIN_FILTRADO_PREVIO")), ahora=time.time)
        self.assertEqual((res["pendientes"], res["rechazados"], res["error"]), (1, 0, None))
        self.assertNotEqual(self.pendientes(), antes)  # nombre nuevo: clave de idempotencia nueva en el siguiente intento
        res = self.enviar(Servidor(rechazo(0, "SIN_FILTRADO_PREVIO")), ahora=lambda: time.time() + ad.ESPERA_FILTRADO_S + 1)
        self.assertEqual((res["pendientes"], res["rechazados"]), (0, 1))
        self.assertEqual(self.motivos(), ["SIN_FILTRADO_PREVIO"])

    def test_la_clave_no_sigue_una_redireccion(self):
        visitas = []

        class Redirige(BaseHTTPRequestHandler):
            def do_POST(self):
                visitas.append((self.path, self.headers.get("X-Incidesec-Api-Key")))
                self.send_response(302)
                self.send_header("Location", f"http://127.0.0.1:{self.server.server_port}/otro")
                self.end_headers()

            def log_message(self, *_):
                pass

        srv = HTTPServer(("127.0.0.1", 0), Redirige)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        self.addCleanup(srv.server_close)
        self.addCleanup(srv.shutdown)
        self.encolar(1)
        res = ad.enviar(self.spool, f"http://127.0.0.1:{srv.server_port}/api", "clave-de-prueba")
        self.assertEqual((res["error"], res["pendientes"]), ("HTTP_302", 1))
        self.assertEqual([ruta for ruta, _ in visitas], ["/api"])


class PostfixTest(ConSpool):
    def traducir(self, *lineas):
        t = ad.TraductorPostfix(ahora=AHORA)
        eventos = [e for e in map(t.linea, lineas) if e]
        for e in eventos:
            cumple_contrato(e)
        return eventos

    PREVIAS = ("2026-11-15T11:59:58.120000+00:00 gw postfix/cleanup[900]: 4F1A2B3C4D: message-id=<m1@remitente.invalid>",
               "2026-11-15T11:59:58.130000+00:00 gw postfix/qmgr[901]: 4F1A2B3C4D: from=<ana@remitente.invalid>, size=2048, nrcpt=1 (queue active)")
    ENTREGADO = ("2026-11-15T11:59:59.500000+00:00 gw postfix/lmtp[902]: 4F1A2B3C4D: to=<luis@lab.test>, relay=127.0.0.1[127.0.0.1]:24, "
                 "delay=0.4, delays=0.1/0/0.1/0.2, dsn=2.0.0, status=sent (250 2.0.0 <luis@lab.test> Saved)")
    MILTER = "Nov 15 11:00:00 gw postfix/cleanup[7]: {}: {}: END-OF-MESSAGE from unknown[203.0.113.5]: {}; from=<phish@malo.invalid> to=<luis@lab.test> proto=ESMTP helo=<malo.invalid>"

    def test_mensaje_legitimo_entregado(self):
        (e,) = self.traducir(*self.PREVIAS, self.ENTREGADO)
        self.assertEqual((e["fase"], e["accionSmtp"], e["estadoRelay"]), ("ENTREGA", "ENTREGAR", "ENTREGADO"))
        self.assertEqual((e["messageId"], e["remitente"], e["destinatario"]), ("<m1@remitente.invalid>", "ana@remitente.invalid", "luis@lab.test"))
        self.assertEqual(e["fechaEvento"], "2026-11-15T11:59:59Z")
        self.assertNotIn("codigoRespuestaSmtp", e)  # el codigo de la recepcion no esta en la linea: no se inventa
        self.assertNotIn("@", e["motivoTecnico"])

    def test_diferido_y_rebotado_no_afirman_una_accion_ni_un_remitente_que_el_registro_no_dice(self):
        linea = ("2026-11-15T11:00:00+00:00 gw postfix/smtp[9]: AAAAAA1111: to=<x@destino.invalid>, relay=none, delay=30, delays=0/0/30/0, "
                 "dsn=4.4.1, status={} (connect to destino.invalid[192.0.2.9]:25: Connection timed out)")
        diferido, rebotado = self.traducir(linea.format("deferred"), linea.format("bounced"))
        self.assertEqual((diferido["estadoRelay"], rebotado["estadoRelay"]), ("PENDIENTE", "FALLIDO"))
        for e in (diferido, rebotado):
            self.assertNotIn("accionSmtp", e)
            self.assertNotIn("remitente", e)  # desconocido no es lo mismo que rebote ("<>")

    def test_remitente_vacio_del_registro_si_es_un_rebote(self):
        (e,) = self.traducir("2026-11-15T11:59:58+00:00 gw postfix/qmgr[901]: 4F1A2B3C4D: from=<>, size=900, nrcpt=1 (queue active)", self.ENTREGADO)
        self.assertEqual(e["remitente"], "<>")

    def test_rechazo_diferimiento_y_retencion_del_milter(self):
        rechazo_, diferido, retenido, sin_clase = self.traducir(
            self.MILTER.format("BBBBBB2222", "milter-reject", "5.7.1 Spam message rejected"),
            self.MILTER.format("CCCCCC3333", "milter-reject", "4.7.1 Try again later"),
            self.MILTER.format("DDDDDD4444", "milter-hold", "milter triggers HOLD action"),
            self.MILTER.format("EEEEEE5555", "milter-reject", "texto sin clase"))
        self.assertEqual([e.get("accionSmtp") for e in (rechazo_, diferido, retenido, sin_clase)], ["RECHAZAR", "DIFERIR", "RETENER", None])
        for e in (rechazo_, diferido, retenido):
            self.assertEqual((e["fase"], e["destinatario"], e.get("estadoRelay")), ("FILTRADO", "luis@lab.test", None))
        self.assertTrue(rechazo_["fechaEvento"].startswith("2026-11-15T"))  # formato tradicional de syslog: anio en curso

    def test_un_asunto_malicioso_no_suplanta_remitente_ni_destinatario_ni_llega_al_motivo(self):
        (e,) = self.traducir(
            "2026-11-15T11:00:00+00:00 gw postfix/cleanup[7]: FFFFFF6666: hold: header Subject: oferta; from=<forjado@victima.invalid> "
            "to=<jefe@lab.test> proto=ESMTP helo=<x> from unknown[203.0.113.5]; from=<real@malo.invalid> to=<luis@lab.test> proto=ESMTP helo=<malo.invalid>")
        self.assertEqual((e["accionSmtp"], e["remitente"], e["destinatario"]), ("RETENER", "real@malo.invalid", "luis@lab.test"))
        self.assertEqual(e["motivoTecnico"], "hold: header_checks")  # el texto de la cabecera es contenido del mensaje

    def test_lineas_ajenas_noqueue_y_removed_no_generan_eventos(self):
        self.assertEqual(self.traducir(
            "2026-11-15T11:00:00+00:00 gw postfix/smtpd[5]: NOQUEUE: reject: RCPT from unknown[203.0.113.5]: 554 5.7.1 <x@otro.invalid>: Relay access denied; from=<a@b.invalid> to=<x@otro.invalid> proto=ESMTP helo=<h>",
            "2026-11-15T11:00:00+00:00 gw postfix/smtpd[5]: connect from unknown[203.0.113.5]",
            "2026-11-15T11:00:00+00:00 gw sshd[1]: algo que no es de postfix",
            "2026-11-15T11:00:01+00:00 gw postfix/qmgr[901]: 4F1A2B3C4D: removed"), [])

    def test_una_linea_ilegible_o_con_fecha_imposible_no_detiene_la_lectura(self):
        flujo = io.BytesIO(b"\xff\xfe basura que no es UTF-8\n"
                           + self.ENTREGADO.replace("2026-11-15T11:59:59.500000+00:00", "2026-13-45T99:99:99").encode() + b"\n"
                           + "\n".join(self.PREVIAS + (self.ENTREGADO,)).encode() + b"\n")
        self.assertEqual(ad.leer_postfix(flujo, self.spool, ad.TraductorPostfix(ahora=AHORA)), 1)
        self.assertEqual(len(self.pendientes()), 1)


class RspamdTest(ConSpool):
    MUESTRA = {"qid": "4F1A2B3C4D", "message_id": "m1@remitente.invalid", "from": "ana@remitente.invalid",
               "rcpt": ["luis@lab.test", "eva@lab.test"], "header_subject": "Factura", "action": "add header", "score": 7.5,
               "symbols": [{"name": "R_SPF_FAIL", "score": 1.0}, {"name": "R_DKIM_NA", "score": 0}, {"name": "DMARC_POLICY_QUARANTINE", "score": 1.5},
                           {"name": "nombre invalido con espacios", "score": 1}]}

    def test_un_evento_por_destinatario_con_la_propuesta_separada_de_la_accion_smtp(self):
        eventos = ad.traducir_rspamd(self.MUESTRA, ahora=AHORA)
        self.assertEqual([e["destinatario"] for e in eventos], ["luis@lab.test", "eva@lab.test"])
        e = eventos[0]
        cumple_contrato(e)
        self.assertEqual((e["resultadoSpf"], e["resultadoDkim"], e["resultadoDmarc"]), ("FAIL", "NONE", "FAIL"))
        self.assertEqual((e["accionRspamd"], e["puntuacionRspamd"]), ("add header", 7.5))
        self.assertNotIn("accionSmtp", e)  # la propuesta de Rspamd no es la accion efectiva
        self.assertEqual([s["nombre"] for s in e["simbolosRspamd"]], ["R_SPF_FAIL", "R_DKIM_NA", "DMARC_POLICY_QUARANTINE"])

    def test_politica_aplicada_se_informa_como_motivo_tecnico_sin_inventar_retencion(self):
        for estado in ("ACCION_SOLICITADA", "FALLO_APLICAR"):
            muestra = self.MUESTRA | {"symbols": [{"name": "INCIDESEC_POLITICA", "score": 0, "options": ["SMTP-06-HOLD:1", estado]}]}
            e = ad.traducir_rspamd(muestra, ahora=AHORA)[0]
            cumple_contrato(e)
            self.assertEqual(e["motivoTecnico"], f"POLITICA SMTP-06-HOLD:1 {estado}")
            self.assertNotIn("accionSmtp", e)
        # opciones desordenadas se reconocen por forma; opciones raras o incompletas no producen motivo
        orden = self.MUESTRA | {"symbols": [{"name": "INCIDESEC_POLITICA", "options": ["ACCION_SOLICITADA", "A:2"]}]}
        self.assertEqual(ad.traducir_rspamd(orden, ahora=AHORA)[0]["motivoTecnico"], "POLITICA A:2 ACCION_SOLICITADA")
        for opciones in (["A:2"], ["A:2", "OTRO"], ["x y:2", "FALLO_APLICAR"], None):
            raro = self.MUESTRA | {"symbols": [{"name": "INCIDESEC_POLITICA", "options": opciones}]}
            self.assertNotIn("motivoTecnico", ad.traducir_rspamd(raro, ahora=AHORA)[0])

    def test_sin_identificador_de_cola_no_se_informa_y_simbolos_como_diccionario(self):
        self.assertEqual(ad.traducir_rspamd({"from": "a@b.invalid"}), [])
        self.assertEqual(ad.traducir_rspamd({"qid": "../../etc/passwd"}), [])
        (e,) = ad.traducir_rspamd({"qid": "EEEEEE5555", "from": "", "symbols": {"R_SPF_ALLOW": {"score": -0.2}}}, ahora=AHORA)
        cumple_contrato(e)
        self.assertEqual((e["resultadoSpf"], e["remitente"]), ("PASS", "<>"))
        (sin_remitente,) = ad.traducir_rspamd({"qid": "EEEEEE5555"}, ahora=AHORA)
        self.assertNotIn("remitente", sin_remitente)

    def test_contenido_hostil_del_remitente_no_hace_que_incidesec_descarte_el_evento(self):
        hostil = self.MUESTRA | {"header_subject": "Fac\u202etura\nfase: ENTREGA\x00" + "A" * 2000, "message_id": "m" * 3000,
                                 "from": "con espacio@malo.invalid", "action": "ACCION <rara>", "score": "muy alto", "rcpt": "luis@lab.test"}
        (e,) = ad.traducir_rspamd(hostil, ahora=AHORA)
        cumple_contrato(e)
        self.assertEqual((len(e["messageId"]), len(e["asunto"])), (998, 998))
        for omitido in ("remitente", "accionRspamd", "puntuacionRspamd"):
            self.assertNotIn(omitido, e)

    def test_receptor_local_encola_y_rechaza_lo_que_no_es_json(self):
        srv = ad.crear_receptor(self.spool, 0)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        self.addCleanup(srv.server_close)
        self.addCleanup(srv.shutdown)
        self.assertEqual(srv.server_address[0], "127.0.0.1")

        def post(cuerpo: bytes) -> int:
            try:
                with urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{srv.server_port}/", data=cuerpo, method="POST"), timeout=5) as r:
                    return r.status
            except urllib.error.HTTPError as e:
                return e.code

        self.assertEqual(post(json.dumps(self.MUESTRA).encode()), 204)
        self.assertEqual(post(b"no es json"), 400)
        self.assertEqual(len(self.pendientes()), 2)  # uno por destinatario


def despliegue(tipo="PUBLICAR", accion="RETENER", pid="p-1", version=1, alterar=None):
    """Como lo entrega IncideSec: config es el texto exacto de la huella (claves ordenadas, sin espacios)."""
    cfg = {"accion": accion, "activa": tipo == "PUBLICAR", "codigo": "retener-gtube", "condiciones": {"simbolos": ["GTUBE"]},
           "politicaId": pid, "prioridad": 10, "version": version}
    texto = json.dumps(cfg, sort_keys=True, separators=(",", ":"))
    d = {"id": f"d-{tipo}-{pid}-{version}", "tipo": tipo, "politicaId": pid, "config": texto,
         "hash": __import__("hashlib").sha256(texto.encode()).hexdigest()}
    return d | (alterar or {})


class IncideSecPoliticas:
    """Doble de IncideSec para el canal de politicas: GET devuelve los pendientes; POST guarda las confirmaciones."""

    def __init__(self, *despliegues, fallar_confirmacion=False):
        self.despliegues, self.confirmaciones, self.fallar = list(despliegues), [], fallar_confirmacion

    def __call__(self, peticion, timeout):
        assert peticion.get_header("X-incidesec-api-key") == "clave"
        if peticion.get_method() == "GET":
            return io.BytesIO(json.dumps({"despliegues": self.despliegues}).encode())
        if self.fallar:
            raise urllib.error.URLError("caido")
        self.confirmaciones.append((peticion.full_url.rsplit("/", 2)[-2], json.loads(peticion.data)))
        return io.BytesIO(b"{}")


class Ordenes:
    def __init__(self, *codigos):
        self.codigos, self.llamadas = list(codigos), []

    def __call__(self, orden, **_):
        self.llamadas.append(orden)
        return type("R", (), {"returncode": self.codigos.pop(0) if self.codigos else 0})()


class PoliticasTest(ConSpool):
    URL = "https://incidesec.invalid/api/ingesta/correo"

    def setUp(self):
        super().setUp()
        self.archivo = self.spool / "politicas.json"

    def sync(self, servidor, ordenes=None, registro=None):
        return ad.sincronizar(self.archivo, self.URL, "clave", abrir=servidor, ejecutar=ordenes or Ordenes(),
                              ordenes=[["rspamadm", "configtest"], ["sudo", "-n", "systemctl", "reload", "rspamd"]],
                              registro_rspamd=registro, espera_carga=0, dormir=lambda _: None)

    def instaladas(self):
        return json.loads(self.archivo.read_text())["politicas"]

    def test_instala_comprueba_recarga_y_confirma_con_la_huella(self):
        s, o = IncideSecPoliticas(despliegue()), Ordenes()
        self.assertEqual(self.sync(s, o)["confirmados"], 1)
        self.assertEqual(self.instaladas()["p-1"]["config"]["accion"], "RETENER")
        self.assertEqual(o.llamadas, [["rspamadm", "configtest"], ["sudo", "-n", "systemctl", "reload", "rspamd"]])
        self.assertEqual(s.confirmaciones, [("d-PUBLICAR-p-1-1", {"estado": "CONFIRMADO", "hashAplicado": despliegue()["hash"]})])

    def test_si_rspamd_rechaza_la_configuracion_se_restaura_la_anterior_y_se_informa_fallido(self):
        self.sync(IncideSecPoliticas(despliegue()))
        antes = self.archivo.read_text()
        s = IncideSecPoliticas(despliegue(accion="RECHAZAR", version=2))
        self.assertEqual(self.sync(s, Ordenes(1))["fallidos"], 1)  # configtest falla
        self.assertEqual(self.archivo.read_text(), antes)  # Rspamd sigue con la version 1
        self.assertEqual(s.confirmaciones[0][1], {"estado": "FALLIDO", "error": "FALLO:rspamadm configtest"})

    def test_una_huella_alterada_o_un_esquema_ajeno_no_se_instalan(self):
        malos = [despliegue(alterar={"hash": "0" * 64}), despliegue(pid="p-2", alterar={"politicaId": "otra"})]
        cfg = json.loads(despliegue(pid="p-3")["config"]) | {"comando": "postsuper -H ALL"}
        texto = json.dumps(cfg, sort_keys=True, separators=(",", ":"))
        malos.append(despliegue(pid="p-3", alterar={"config": texto, "hash": __import__("hashlib").sha256(texto.encode()).hexdigest()}))
        s, o = IncideSecPoliticas(*malos), Ordenes()
        self.assertEqual(self.sync(s, o)["fallidos"], 3)
        self.assertFalse(self.archivo.exists())
        self.assertEqual(o.llamadas, [])  # nada se ejecuto
        self.assertEqual([c[1]["error"] for c in s.confirmaciones], ["HASH_NO_COINCIDE", "CONFIG_INVALIDA", "CONFIG_INVALIDA"])

    def test_confirmacion_perdida_o_caida_antes_de_recargar_recarga_y_reconfirma(self):
        self.assertEqual(self.sync(IncideSecPoliticas(despliegue(), fallar_confirmacion=True))["error"], "URLError")
        antes = self.archivo.read_text()
        s, o = IncideSecPoliticas(despliegue()), Ordenes()  # IncideSec lo vuelve a entregar (sigue EN_PROCESO)
        self.sync(s, o)
        self.assertEqual(self.archivo.read_text(), antes)  # no se reescribe
        self.assertEqual(len(o.llamadas), 2)  # pero se comprueba y recarga: el proceso pudo morir antes de recargar
        self.assertEqual(s.confirmaciones[0][1]["estado"], "CONFIRMADO")
        s = IncideSecPoliticas(despliegue())
        self.sync(s, Ordenes(0, 1))  # la recarga falla: no se confirma algo que Rspamd no aplica
        self.assertEqual(s.confirmaciones[0][1], {"estado": "FALLIDO", "error": "FALLO:sudo -n"})

    def test_tipos_invalidos_y_archivo_local_no_objeto(self):
        cfg = json.loads(despliegue()["config"]) | {"prioridad": "10"}
        texto = json.dumps(cfg, sort_keys=True, separators=(",", ":"))
        s = IncideSecPoliticas(despliegue(alterar={"config": texto, "hash": __import__("hashlib").sha256(texto.encode()).hexdigest()}))
        self.sync(s)
        self.assertEqual(s.confirmaciones[0][1]["error"], "CONFIG_INVALIDA")
        self.archivo.write_text("[]")
        self.assertEqual(self.sync(IncideSecPoliticas(despliegue()))["error"], "ARCHIVO_LOCAL_ILEGIBLE")
        self.assertEqual(self.archivo.read_text(), "[]")  # no se sobrescribe

    def test_desactivar_retira_la_politica(self):
        self.sync(IncideSecPoliticas(despliegue(), despliegue(pid="p-2")))
        self.sync(IncideSecPoliticas(despliegue(tipo="DESACTIVAR")))
        self.assertEqual(list(self.instaladas()), ["p-2"])

    def registro(self, *lineas):
        r = self.spool / "rspamd.log"
        r.write_text("\n".join(lineas) + "\n")
        return r

    def test_confirma_solo_si_el_registro_de_rspamd_prueba_la_carga_de_esa_version(self):
        ok = self.registro("2026-11-16 rspamd[1]: <a>; lua; incidesec: 0 politicas cargadas",
                           "2026-11-16 rspamd[1]: <b>; lua; incidesec: 1 politicas cargadas: retener-gtube:1")
        s = IncideSecPoliticas(despliegue())
        self.assertEqual(self.sync(s, registro=ok)["confirmados"], 1)
        self.assertEqual(s.confirmaciones[0][1]["estado"], "CONFIRMADO")

    def test_recarga_correcta_pero_modulo_con_otra_version_no_se_confirma_y_se_restaura(self):
        self.sync(IncideSecPoliticas(despliegue()))  # version 1 instalada (sin comprobar el registro)
        antes = self.archivo.read_text()
        viejo = self.registro("incidesec: 1 politicas cargadas: retener-gtube:1")  # Rspamd sigue con la 1
        s = IncideSecPoliticas(despliegue(accion="RECHAZAR", version=2))
        self.assertEqual(self.sync(s, registro=viejo)["fallidos"], 1)
        self.assertEqual(s.confirmaciones[0][1], {"estado": "FALLIDO", "error": "CARGA_DISTINTA"})
        self.assertEqual(self.archivo.read_text(), antes)  # se restauro lo anterior

    def test_sin_registro_legible_no_se_puede_probar_la_carga_y_no_se_confirma(self):
        s = IncideSecPoliticas(despliegue())
        self.assertEqual(self.sync(s, registro=self.spool / "no-existe.log")["fallidos"], 1)
        self.assertEqual(s.confirmaciones[0][1]["error"], "CARGA_NO_VERIFICABLE")
        self.assertFalse(self.archivo.exists())

    def test_la_confirmacion_perdida_tambien_exige_la_prueba_de_carga(self):
        self.sync(IncideSecPoliticas(despliegue(), fallar_confirmacion=True))  # instalada, confirmacion perdida
        s = IncideSecPoliticas(despliegue())
        self.sync(s, registro=self.registro("incidesec: 0 politicas cargadas"))  # Rspamd no la cargo (p. ej. murio antes de recargar)
        self.assertEqual(s.confirmaciones[0][1], {"estado": "FALLIDO", "error": "CARGA_DISTINTA"})

    def test_retener_exige_quarantine_registrada_en_rspamd(self):
        """SMTP-06A: sin la accion quarantine, set_pre_result falla en Lua y el correo se entrega; por eso no se confirma RETENER."""
        def con_acciones(texto):
            class E(Ordenes):
                def __call__(self, orden, **kw):
                    r = super().__call__(orden, **kw)
                    return type("R", (), {"returncode": r.returncode, "stdout": texto.encode()})() if orden[:2] == ["rspamadm", "configdump"] else r
            return E()
        cmd = ["rspamadm", "configdump", "actions"]
        ordenes = [["rspamadm", "configtest"]]
        falta = IncideSecPoliticas(despliegue())
        r = ad.sincronizar(self.archivo, self.URL, "clave", abrir=falta, ejecutar=con_acciones("reject = 15;\nadd_header = 6;\n"),
                           ordenes=ordenes, comando_acciones=cmd)
        self.assertEqual((r["fallidos"], falta.confirmaciones[0][1]["error"]), (1, "ACCION_QUARANTINE_NO_REGISTRADA"))
        self.assertFalse(self.archivo.exists())
        ok = IncideSecPoliticas(despliegue())
        r = ad.sincronizar(self.archivo, self.URL, "clave", abrir=ok, ejecutar=con_acciones('reject = 15;\nquarantine {\n  flags = ["no_threshold"];\n}\n'),
                           ordenes=ordenes, comando_acciones=cmd)
        self.assertEqual((r, ok.confirmaciones), ({"confirmados": 1, "fallidos": 0, "error": None}, ok.confirmaciones))
        # una politica que no es RETENER no depende de quarantine
        otra = IncideSecPoliticas(despliegue(accion="RECHAZAR", pid="p-2"))
        r = ad.sincronizar(self.spool / "otro.json", self.URL, "clave", abrir=otra, ejecutar=con_acciones("reject = 15;"), ordenes=ordenes, comando_acciones=cmd)
        self.assertEqual(r["confirmados"], 1)

    def test_lectura_del_registro_ultima_carga_gana_y_solo_el_final(self):
        r = self.registro("incidesec: 2 politicas cargadas: b:2,a:1", "ruido", "incidesec: 0 politicas cargadas")
        self.assertEqual(ad.cargadas_segun_registro(r), [])
        r = self.registro("incidesec: 2 politicas cargadas: b:2,a:1")
        self.assertEqual(ad.cargadas_segun_registro(r), ["a:1", "b:2"])
        self.assertIsNone(ad.cargadas_segun_registro(self.registro("nada de incidesec")))
        self.assertIsNone(ad.cargadas_segun_registro(self.spool / "falta.log"))

    def test_incidesec_caido_no_toca_lo_instalado(self):
        self.sync(IncideSecPoliticas(despliegue()))
        antes = self.archivo.read_text()

        def caido(*_, **__):
            raise urllib.error.URLError("sin red")
        self.assertEqual(self.sync(caido)["error"], "URLError")
        self.assertEqual(self.archivo.read_text(), antes)


class Gateway:
    """Doble de subprocess.run: `postqueue -j` devuelve la cola programada; el envoltorio de postsuper registra la llamada."""

    def __init__(self, cola=None, postsuper=0):
        self.cola, self.postsuper, self.llamadas = cola or [], postsuper, []

    def __call__(self, orden, **_):
        self.llamadas.append(orden)
        if orden[:2] == ["postqueue", "-j"]:
            return type("R", (), {"returncode": 0, "stdout": "\n".join(json.dumps(m) for m in self.cola).encode()})()
        return type("R", (), {"returncode": self.postsuper, "stdout": b""})()


class IncideSecOrdenes:
    def __init__(self, *ordenes, fallar=False):
        self.ordenes, self.resultados, self.fallar = list(ordenes), [], fallar

    def __call__(self, peticion, timeout):
        assert peticion.get_header("X-incidesec-api-key") == "clave"
        if peticion.get_method() == "GET":
            return io.BytesIO(json.dumps({"ordenes": self.ordenes}).encode())
        if self.fallar:
            raise urllib.error.URLError("caido")
        self.resultados.append((peticion.full_url.rsplit("/", 2)[-2], json.loads(peticion.data)))
        return io.BytesIO(b"{}")


OID = "0f2b6a3e-1c4d-4e5f-8a9b-0c1d2e3f4a5b"


def orden(tipo="LIBERAR", cola="497B4405AE", dest="d@lab.invalid", oid=OID):
    return {"id": oid, "tipo": tipo, "smtpQueueId": cola, "destinatario": dest}


def en_cola(cola="497B4405AE", nombre="hold", dest="d@lab.invalid"):
    return {"queue_name": nombre, "queue_id": cola, "sender": "r@lab.invalid", "recipients": [{"address": dest}]}


class OrdenesTest(ConSpool):
    URL = "https://incidesec.invalid/api/ingesta/correo"

    def run_(self, servidor, gateway):
        return ad.ejecutar_ordenes(self.spool, self.URL, "clave", abrir=servidor, ejecutar=gateway)

    def test_libera_solo_ese_mensaje_si_esta_en_hold_y_confirma(self):
        s, g = IncideSecOrdenes(orden()), Gateway([en_cola()])
        self.assertEqual(self.run_(s, g)["ejecutadas"], 1)
        self.assertEqual(g.llamadas[-1], ["sudo", "-n", "/usr/local/sbin/incidesec-postsuper", "liberar", "497B4405AE"])
        self.assertEqual(s.resultados, [(OID, {"estado": "EJECUTADA", "codigo": "LIBERADA"})])

    def test_no_ejecuta_si_el_estado_real_no_corresponde(self):
        casos = [(orden(), [], "NO_EN_COLA"), (orden(), [en_cola(nombre="deferred")], "NO_EN_HOLD"),
                 (orden(), [en_cola(dest="otro@lab.invalid")], "MENSAJE_DISTINTO"),  # cola reutilizada: es otro mensaje
                 (orden(tipo="RETENER"), [en_cola()], "YA_EN_HOLD"), (orden(cola="ALL"), [en_cola(cola="ALL")], "ORDEN_INVALIDA"),
                 (orden(cola="497B4405AE -H ALL"), [], "ORDEN_INVALIDA"), (orden(tipo="BORRAR"), [en_cola()], "ORDEN_INVALIDA")]
        for o, cola, codigo in casos:
            with self.subTest(codigo=codigo, o=o):
                (self.spool / "ordenes-resueltas.json").unlink(missing_ok=True)
                s, g = IncideSecOrdenes(o), Gateway(cola)
                self.run_(s, g)
                self.assertEqual(s.resultados[0][1], {"estado": "FALLIDA", "codigo": codigo})
                self.assertFalse(any("incidesec-postsuper" in " ".join(c) for c in g.llamadas))

    def test_retener_un_mensaje_en_cola_y_fallo_de_postsuper(self):
        s, g = IncideSecOrdenes(orden(tipo="RETENER")), Gateway([en_cola(nombre="deferred")])
        self.run_(s, g)
        self.assertEqual(g.llamadas[-1][-2:], ["retener", "497B4405AE"])
        self.assertEqual(s.resultados[0][1]["codigo"], "RETENIDA")
        (self.spool / "ordenes-resueltas.json").unlink()
        s, g = IncideSecOrdenes(orden()), Gateway([en_cola()], postsuper=1)
        self.run_(s, g)
        self.assertEqual(s.resultados[0][1], {"estado": "FALLIDA", "codigo": "FALLO_POSTSUPER"})

    def test_confirmacion_perdida_no_repite_postsuper(self):
        g = Gateway([en_cola()])
        self.assertEqual(self.run_(IncideSecOrdenes(orden(), fallar=True), g)["error"], "URLError")
        s, g2 = IncideSecOrdenes(orden()), Gateway([])  # IncideSec la vuelve a entregar; el mensaje ya salio del hold
        self.run_(s, g2)
        self.assertEqual(g2.llamadas, [])  # no se consulta ni se ejecuta otra vez
        self.assertEqual(s.resultados[0][1], {"estado": "EJECUTADA", "codigo": "LIBERADA"})

    def test_id_invalido_se_ignora_y_registro_local_ilegible_no_ejecuta(self):
        s, g = IncideSecOrdenes(orden(oid="../../etc")), Gateway([en_cola()])
        self.run_(s, g)
        self.assertEqual((s.resultados, g.llamadas), ([], []))
        (self.spool / "ordenes-resueltas.json").write_text("[]")
        s, g = IncideSecOrdenes(orden()), Gateway([en_cola()])
        self.assertEqual(self.run_(s, g)["error"], "ARCHIVO_LOCAL_ILEGIBLE")
        self.assertEqual(g.llamadas, [])



@unittest.skipUnless(__import__("importlib").util.find_spec("fcntl") and hasattr(os, "fork"), "fcntl y fork solo existen en POSIX: NO PROBADO en Windows")
class DosProcesosTest(ConSpool):
    """Dos adaptadores `ordenes` a la vez sobre el MISMO spool. Todo es doble (servidor y Postfix): no toca ninguna cola real."""
    URL = "https://incidesec.invalid/api/ingesta/correo"

    def test_dos_procesos_a_la_vez_ejecutan_postsuper_una_sola_vez(self):
        contexto = multiprocessing.get_context("fork")
        marcas = self.spool / "postsuper.log"

        def trabajador(cola_resultados):
            gateway = Gateway([en_cola()])

            def ejecutar(cmd, **kw):
                if cmd[:3] == ["sudo", "-n", "/usr/local/sbin/incidesec-postsuper"]:
                    with open(marcas, "a") as f:
                        f.write("x\n")
                    time.sleep(1.5)  # mientras uno ejecuta, el otro llega
                return gateway(cmd, **kw)
            cola_resultados.put(ad.ejecutar_ordenes_exclusivo(self.spool, self.URL, "clave", abrir=IncideSecOrdenes(orden()), ejecutar=ejecutar))

        q = contexto.Queue()
        ps = [contexto.Process(target=trabajador, args=(q,)) for _ in range(2)]
        for p in ps:
            p.start()
        resultados = [q.get(timeout=30) for _ in ps]
        for p in ps:
            p.join(30)
        self.assertEqual(marcas.read_text().count("x"), 1)  # postsuper corrio UNA vez
        self.assertEqual(sorted(bool(r.get("omitida")) for r in resultados), [False, True])  # el otro proceso se omitio
        self.assertEqual(sum(r["ejecutadas"] for r in resultados), 1)

    def test_una_vuelta_posterior_no_repite_lo_ya_ejecutado_tras_un_reinicio(self):
        g = Gateway([en_cola()])
        s = IncideSecOrdenes(orden())
        self.assertEqual(ad.ejecutar_ordenes_exclusivo(self.spool, self.URL, "clave", abrir=s, ejecutar=g)["ejecutadas"], 1)
        g2 = Gateway([en_cola()])  # "reinicio": proceso nuevo, mismo spool; IncideSec repite la orden (confirmacion perdida)
        s2 = IncideSecOrdenes(orden(), fallar=False)
        ad.ejecutar_ordenes_exclusivo(self.spool, self.URL, "clave", abrir=s2, ejecutar=g2)
        self.assertEqual([c for c in g2.llamadas if c[:3] == ["sudo", "-n", "/usr/local/sbin/incidesec-postsuper"]], [])


@unittest.skipUnless(__import__("importlib").util.find_spec("fcntl"), "fcntl solo existe en POSIX: cerrojo NO PROBADO en Windows")
class CerrojoTest(ConSpool):
    def test_una_sola_instancia_de_ordenes(self):
        archivo = self.spool / "ordenes.lock"
        primero = ad.tomar_cerrojo(archivo)
        self.assertIsNotNone(primero)
        self.assertIsNone(ad.tomar_cerrojo(archivo))  # la segunda instancia no ejecuta nada
        primero.close()
        segundo = ad.tomar_cerrojo(archivo)
        self.assertIsNotNone(segundo)  # liberado al terminar la primera
        segundo.close()

@unittest.skipIf(os.name == "nt", "permisos POSIX: se ejecutan en Linux (Ubuntu del gateway)")
class PermisosPoliticasTest(ConSpool):
    """Rspamd corre con otro usuario: el archivo de politicas debe quedar legible para su grupo en CADA version, sin chmod/chgrp manuales."""

    URL = "https://incidesec.invalid/api/ingesta/correo"

    def setUp(self):
        import grp
        super().setUp()
        self.archivo = self.spool / "politicas.json"
        os.chmod(self.spool, 0o750)  # mkdtemp crea 0700: el grupo debe poder entrar, como en /var/lib/incidesec-adaptador (2750)
        self.gid = os.getgid()
        self.grupo = grp.getgrgid(self.gid).gr_name  # el grupo propio hace de "grupo de Rspamd" en la prueba

    def sync_g(self, servidor, ordenes=None):
        return ad.sincronizar(self.archivo, self.URL, "clave", abrir=servidor, ejecutar=ordenes or Ordenes(),
                              ordenes=[["rspamadm", "configtest"], ["sudo", "-n", "systemctl", "reload", "rspamd"]],
                              registro_rspamd=None, espera_carga=0, dormir=lambda _: None, grupo_lectura=self.grupo)

    def test_cada_version_nace_0640_con_el_grupo_aunque_el_umask_sea_estricto(self):
        antes = os.umask(0o077)
        try:
            self.assertEqual(self.sync_g(IncideSecPoliticas(despliegue()))["confirmados"], 1)
            self.assertEqual(self.sync_g(IncideSecPoliticas(despliegue(version=2)))["confirmados"], 1)  # reemplazo atomico: conserva modo y grupo
        finally:
            os.umask(antes)
        st = self.archivo.stat()
        self.assertEqual(st.st_mode & 0o777, 0o640)
        self.assertEqual(st.st_gid, self.gid)
        self.assertFalse((self.spool / "politicas.json.tmp").exists())

    def test_un_archivo_previo_con_modo_incorrecto_se_repara_sin_cambiar_su_contenido(self):
        self.sync_g(IncideSecPoliticas(despliegue()))
        contenido = self.archivo.read_text()
        os.chmod(self.archivo, 0o600)
        os.chmod(self.archivo.parent, 0o755)
        r = self.sync_g(IncideSecPoliticas(despliegue()))  # misma huella: confirmacion perdida
        self.assertEqual((r["confirmados"], r["fallidos"]), (1, 0))
        self.assertEqual(self.archivo.stat().st_mode & 0o777, 0o640)
        self.assertEqual(self.archivo.read_text(), contenido)

    def test_lectura_rspamd_rechaza_lo_que_el_grupo_no_puede_leer_y_lo_que_otros_pueden_escribir(self):
        self.sync_g(IncideSecPoliticas(despliegue()))
        self.assertIsNone(ad.lectura_rspamd(self.archivo, self.grupo))
        os.chmod(self.archivo, 0o600)
        self.assertEqual(ad.lectura_rspamd(self.archivo, self.grupo), "PERMISOS_RSPAMD")
        os.chmod(self.archivo, 0o666)
        self.assertEqual(ad.lectura_rspamd(self.archivo, self.grupo), "PERMISOS_ESCRITURA_AJENA")  # nunca 777
        os.chmod(self.archivo, 0o640)
        os.chmod(self.archivo.parent, 0o700)
        self.assertEqual(ad.lectura_rspamd(self.archivo, self.grupo), "PERMISOS_RSPAMD")  # el directorio no deja pasar al grupo
        os.chmod(self.archivo.parent, 0o755)
        self.assertEqual(ad.lectura_rspamd(self.archivo, "grupo-que-no-existe-xyz"), "GRUPO_RSPAMD_INEXISTENTE")

    def test_si_rspamd_no_puede_leer_no_se_confirma_y_se_restaura(self):
        self.sync_g(IncideSecPoliticas(despliegue()))
        antes = self.archivo.read_text()
        os.chmod(self.archivo.parent, 0o700)  # el directorio no deja entrar al grupo, aunque el archivo si sea legible
        s = IncideSecPoliticas(despliegue(version=2))
        self.assertEqual(self.sync_g(s)["fallidos"], 1)
        self.assertEqual(s.confirmaciones[0][1], {"estado": "FALLIDO", "error": "PERMISOS_RSPAMD"})
        self.assertEqual(self.archivo.read_text(), antes)

    def test_dos_vueltas_a_la_vez_no_se_pisan(self):
        cerrojo = ad.tomar_cerrojo(self.spool / "politicas.lock")
        try:
            r = ad.sincronizar_exclusivo(self.archivo, self.URL, "clave", self.spool / "politicas.lock", abrir=IncideSecPoliticas(despliegue()), ejecutar=Ordenes())
        finally:
            cerrojo.close()
        self.assertEqual((r["omitida"], r["confirmados"]), ("YA_EN_EJECUCION", 0))
        self.assertFalse(self.archivo.exists())


class EscrituraAtomicaTest(ConSpool):
    def test_escribir_con_modo_y_grupo_reemplaza_sin_dejar_temporales(self):
        destino = self.spool / "x.json"
        ad._escribir(destino, "uno", 0o640, os.getgid() if hasattr(os, "getgid") else None)
        ad._escribir(destino, "dos", 0o640, None)
        self.assertEqual(destino.read_text(), "dos")
        self.assertEqual(sorted(p.name for p in self.spool.iterdir() if p.name.startswith("x")), ["x.json"])


class SeguirRegistroTest(ConSpool):
    """Seguimiento del registro de Postfix con posicion persistente: sin perder lineas tras un reinicio y sin consumir lineas a medias."""

    P = PostfixTest
    HOLD = PostfixTest.MILTER.format("DDDDDD4444", "milter-hold", "milter triggers HOLD action")

    def setUp(self):
        super().setUp()
        self.log, self.pos = self.spool / "mail.log", self.spool / "postfix.pos"

    def correr(self, **kw):
        return ad.seguir_registro(self.log, self.pos, self.spool, parar=lambda: True, dormir=lambda _: None, **kw)

    def acciones(self):
        return sorted(json.loads(p.read_text()).get("accionSmtp", "-") + ":" + json.loads(p.read_text())["fase"] for p in (self.spool / "pendientes").glob("*.json"))

    def test_primera_vez_desde_inicio_recupera_lo_ya_registrado_y_guarda_la_posicion(self):
        self.log.write_text("\n".join([*self.P.PREVIAS, self.P.ENTREGADO, self.HOLD]) + "\n")
        r = self.correr(desde_inicio=True)
        self.assertEqual(r["lineas"], 4)
        self.assertEqual(self.acciones(), ["ENTREGAR:ENTREGA", "RETENER:FILTRADO"])
        self.assertEqual(json.loads(self.pos.read_text())["off"], self.log.stat().st_size)

    def test_sin_posicion_y_sin_desde_inicio_solo_mira_lo_nuevo(self):
        self.log.write_text(self.HOLD + "\n")
        self.correr()
        self.assertEqual(self.acciones(), [])
        with open(self.log, "a") as f:
            f.write(self.HOLD.replace("DDDDDD4444", "EEEEEE5555") + "\n")
        self.correr()
        self.assertEqual(len(self.acciones()), 1)

    def test_tras_un_reinicio_retoma_donde_quedo_sin_repetir(self):
        self.log.write_text(self.HOLD + "\n")
        self.correr(desde_inicio=True)
        self.assertEqual(len(self.acciones()), 1)
        with open(self.log, "a") as f:  # el servicio estuvo caido mientras Postfix escribia esto
            f.write(self.HOLD.replace("DDDDDD4444", "EEEEEE5555") + "\n")
        r = self.correr(desde_inicio=True)  # la posicion guardada manda sobre desde_inicio
        self.assertEqual(r["lineas"], 1)
        self.assertEqual(len(self.acciones()), 2)

    def test_una_linea_incompleta_no_se_consume_hasta_que_termina(self):
        self.log.write_text(self.HOLD)  # sin salto de linea: Postfix aun la esta escribiendo
        self.assertEqual(self.correr(desde_inicio=True)["lineas"], 0)
        self.assertEqual(self.acciones(), [])
        with open(self.log, "a") as f:
            f.write("\n")
        self.assertEqual(self.correr(desde_inicio=True)["lineas"], 1)
        self.assertEqual(len(self.acciones()), 1)

    def test_rotacion_o_truncado_se_lee_el_archivo_nuevo_desde_el_principio(self):
        self.log.write_text(self.HOLD + "\n" + self.HOLD.replace("DDDDDD4444", "EEEEEE5555") + "\n")
        self.correr(desde_inicio=True)
        self.log.write_text(self.HOLD.replace("DDDDDD4444", "FFFFFF6666") + "\n")  # mas corto: rotado
        self.assertEqual(self.correr()["lineas"], 1)
        self.assertEqual(len(self.acciones()), 3)

    def test_lineas_basura_se_cuentan_y_no_detienen_el_seguimiento(self):
        self.log.write_bytes(b"\xff\xfe basura\n" + self.HOLD.encode() + b"\n")
        r = self.correr(desde_inicio=True)
        self.assertEqual(r["lineas"], 2)
        self.assertEqual(len(self.acciones()), 1)

    def test_archivo_inexistente_espera_sin_fallar(self):
        self.assertEqual(self.correr(desde_inicio=True), {"lineas": 0, "errores": 0})


class UserAgentTest(ConSpool):
    """Cloudflare bloquea el User-Agent por defecto de urllib (403, error 1010): toda peticion tecnica lleva el propio, tambien las confirmaciones."""

    URL = "https://incidesec.invalid/api/ingesta/correo"

    def servidor(self, cuerpos):
        vistos = []

        def abrir(peticion, timeout):
            vistos.append((peticion.get_method(), peticion.full_url.rsplit("/", 2)[-1], peticion.get_header("User-agent")))
            return io.BytesIO(json.dumps(cuerpos.get((peticion.get_method(), peticion.full_url.rsplit("/", 2)[-1]), {})).encode())
        return abrir, vistos

    def test_enviar_politicas_y_ordenes_incluidas_las_confirmaciones_usan_el_user_agent_propio(self):
        abrir, vistos = self.servidor({("GET", "politicas"): {"despliegues": [despliegue()]},
                                       ("GET", "ordenes"): {"ordenes": [{"id": "11111111-1111-1111-1111-111111111111", "accion": "LIBERAR", "cola": "ABC123"}]}})
        ad.encolar(self.spool, {"smtpQueueId": "Q1", "fase": "FILTRADO"})
        ad.enviar(self.spool, self.URL, "k", abrir=abrir)
        ad.sincronizar(self.spool / "politicas.json", self.URL, "k", abrir=abrir, ejecutar=lambda *a, **k: None, ordenes=[])
        ad.ejecutar_ordenes(self.spool, self.URL, "k", abrir=abrir, ejecutar=lambda *a, **k: None)
        metodos = {(m, u) for m, u, _ in vistos}
        self.assertIn(("POST", "correo"), metodos)
        self.assertIn(("GET", "politicas"), metodos)
        self.assertIn(("POST", "resultado"), metodos)  # confirmacion de la politica
        self.assertIn(("GET", "ordenes"), metodos)
        self.assertTrue(all(ua == "IncideSec-Gateway/1.0" for _, _, ua in vistos), vistos)
        self.assertNotIn("Python-urllib", {ua for _, _, ua in vistos})


class AccesoCloudflareTest(ConSpool):
    """Service Token de Cloudflare Access: se agrega a las tres funciones (enviar, politicas, ordenes) sin sustituir la clave tecnica."""

    URL = "https://incidesec.invalid/api/ingesta/correo"
    ENTORNO = {"INCIDESEC_CF_ACCESS_CLIENT_ID": "abc123def456.access", "INCIDESEC_CF_ACCESS_CLIENT_SECRET": "s" * 64}

    class Registro:
        def __init__(self):
            self.cabeceras = []

        def __call__(self, peticion, timeout):
            self.cabeceras.append(dict(peticion.header_items()))
            return io.BytesIO(b'{"despliegues": [], "ordenes": [], "registrados": 1, "duplicados": 0, "resultados": []}')

    def test_sin_variables_no_se_envia_ninguna_cabecera_de_access(self):
        with unittest.mock.patch.dict(os.environ, {}, clear=False):
            for k in self.ENTORNO:
                os.environ.pop(k, None)
            self.assertEqual(ad.cabeceras_acceso(), {})

    def test_con_token_viaja_en_enviar_politicas_y_ordenes_junto_con_la_clave_tecnica(self):
        with unittest.mock.patch.dict(os.environ, self.ENTORNO):
            reg = self.Registro()
            ad.encolar(self.spool, {"smtpQueueId": "Q1", "fase": "FILTRADO"})
            ad.enviar(self.spool, self.URL, "clave-tecnica", abrir=reg)
            ad.sincronizar(self.spool / "politicas.json", self.URL, "clave-tecnica", abrir=reg, ejecutar=lambda *a, **k: None, ordenes=[])
            ad.ejecutar_ordenes(self.spool, self.URL, "clave-tecnica", abrir=reg, ejecutar=lambda *a, **k: None)
        self.assertGreaterEqual(len(reg.cabeceras), 3)
        for h in reg.cabeceras:
            self.assertEqual(h["X-incidesec-api-key"], "clave-tecnica")
            self.assertEqual(h["Cf-access-client-id"], self.ENTORNO["INCIDESEC_CF_ACCESS_CLIENT_ID"])
            self.assertEqual(h["Cf-access-client-secret"], self.ENTORNO["INCIDESEC_CF_ACCESS_CLIENT_SECRET"])

    def test_incompleto_o_con_forma_invalida_se_rechaza(self):
        casos = [{"INCIDESEC_CF_ACCESS_CLIENT_ID": "abc123def456.access"}, {"INCIDESEC_CF_ACCESS_CLIENT_SECRET": "s" * 64},
                 self.ENTORNO | {"INCIDESEC_CF_ACCESS_CLIENT_SECRET": "x" * 20 + chr(13) + chr(10) + "X-Otra: 1"},
                 self.ENTORNO | {"INCIDESEC_CF_ACCESS_CLIENT_ID": "corto"}]
        for caso in casos:
            with unittest.mock.patch.dict(os.environ, caso):
                for k in self.ENTORNO:
                    if k not in caso:
                        os.environ.pop(k, None)
                with self.assertRaises(ValueError, msg=str(list(caso))):
                    ad.cabeceras_acceso()

    def test_main_no_arranca_con_token_incompleto_y_no_imprime_el_secreto(self):
        entorno = {"INCIDESEC_URL": self.URL, "INCIDESEC_CLAVE_COLECTOR": "clave-tecnica", "INCIDESEC_CF_ACCESS_CLIENT_ID": "abc123def456.access"}
        err = io.StringIO()
        with unittest.mock.patch.dict(os.environ, entorno), unittest.mock.patch("sys.argv", ["x", "--spool", str(self.spool), "enviar"]),                 unittest.mock.patch("sys.stderr", err):
            os.environ.pop("INCIDESEC_CF_ACCESS_CLIENT_SECRET", None)
            self.assertEqual(ad.main(), 2)
        self.assertNotIn("abc123def456", err.getvalue())


class LuaSintaxisTest(unittest.TestCase):
    """Sin interprete Lua en Windows: detecta el defecto de Azure (`]]]` cierra el comentario largo y deja un `]` suelto,
    "unexpected symbol near ']'" en rspamadm configtest). La prueba real es `rspamadm configtest` en Ubuntu."""

    @staticmethod
    def buscar(nombre):
        """Distribucion del repositorio (gateway/rspamd) o despliegue plano de pruebas (el .lua junto a este archivo, p. ej. ~/incidesec-stage)."""
        from pathlib import Path
        aqui = Path(__file__).resolve().parent
        return next((c for c in (aqui.parent / "rspamd" / nombre, aqui / nombre) if c.is_file()), None)

    def test_los_comentarios_largos_cierran_sin_corchetes_sueltos(self):
        principal = self.buscar("incidesec_politicas.lua")
        self.assertIsNotNone(principal, "falta incidesec_politicas.lua: junto a test_adaptador.py o en ../rspamd (ver docs/pruebas/2026-11-17/PROCEDIMIENTO_SINCRONIZACION_AUTOMATICA_POLITICAS.md, paquete de pruebas)")
        for nombre in ("incidesec_politicas.lua", "test_incidesec_politicas.lua"):
            ruta = self.buscar(nombre)
            if ruta is None:  # el Lua de prueba es opcional en el paquete plano
                continue
            texto = ruta.read_text(encoding="utf-8")
            i = 0
            while (a := texto.find("--[[", i)) != -1:
                b = texto.find("]]", a + 4)
                self.assertNotEqual(b, -1, f"{nombre}: comentario largo sin cerrar")
                resto = texto[b + 2:].splitlines()[0].strip()
                self.assertEqual(resto, "", f"{nombre}: texto tras el cierre del comentario: {resto!r}")
                i = b + 2


# ---------------------------------------------------------------- contenido bajo demanda (D)

def postcat_de(mime: str, cola="497B4405AE") -> bytes:
    """Salida con la forma de `postcat -q`: registros de sobre, contenido del mensaje y cabeceras extraidas."""
    return (f"*** ENVELOPE RECORDS hold/{cola} ***\nmessage_size:           1234\nsender: r@lab.invalid\nrecipient: d@lab.invalid\n"
            f"*** MESSAGE CONTENTS hold/{cola} ***\n{mime}\n*** HEADER EXTRACTED ***\n*** MESSAGE FILE END hold/{cola} ***\n").encode()


MIME = ("From: Soporte <soporte@lab.invalid>\nTo: d@lab.invalid\nSubject: Verifique su cuenta\nDate: Tue, 17 Nov 2026 10:00:00 +0000\n"
        "Message-ID: <abc@lab.invalid>\nReceived: from a.lab.invalid by b.lab.invalid\nX-Secreto-Interno: no-debe-salir\n"
        "MIME-Version: 1.0\nContent-Type: multipart/mixed; boundary=\"B\"\n\n"
        "--B\nContent-Type: text/plain; charset=utf-8\n\nEntre en https://banco-falso.invalid/login ahora.\n"
        "--B\nContent-Type: text/html; charset=utf-8\n\n<p>Hola <a href=\"https://otro.invalid/x\">https://banco.invalid</a><script>alert(1)</script></p>\n"
        "--B\nContent-Type: application/zip\nContent-Disposition: attachment; filename=\"factura.zip\"\n"
        "Content-Transfer-Encoding: base64\n\nUEsDBAoAAAAA\n--B--\n")


class PostcatGateway:
    """Doble de subprocess.run: `postqueue -j` y el envoltorio incidesec-postcat."""

    def __init__(self, cola=None, salida=b"", postcat=0):
        self.cola, self.salida, self.postcat, self.llamadas = cola if cola is not None else [en_cola()], salida, postcat, []

    def __call__(self, orden, **_):
        self.llamadas.append(orden)
        if orden[:2] == ["postqueue", "-j"]:
            return type("R", (), {"returncode": 0, "stdout": "\n".join(json.dumps(m) for m in self.cola).encode()})()
        return type("R", (), {"returncode": self.postcat, "stdout": self.salida})()

    def lecturas(self):
        return [c for c in self.llamadas if c[:3] == ["sudo", "-n", "/usr/local/sbin/incidesec-postcat"]]


class IncideSecContenido:
    def __init__(self, *solicitudes, error_get=None):
        self.solicitudes, self.resultados, self.error_get = list(solicitudes), [], error_get

    def __call__(self, peticion, timeout):
        assert peticion.get_header("X-incidesec-api-key") == "clave"
        if peticion.get_method() == "GET":
            if self.error_get:
                raise urllib.error.HTTPError(peticion.full_url, self.error_get, "x", {}, None)
            return io.BytesIO(json.dumps({"solicitudes": self.solicitudes}).encode())
        self.resultados.append((peticion.full_url.rsplit("/", 1)[-1], json.loads(peticion.data)))
        return io.BytesIO(b"")


def pedido(cola="497B4405AE", dest="d@lab.invalid", oid=OID):
    return {"id": oid, "smtpQueueId": cola, "destinatario": dest}


class ContenidoTest(ConSpool):
    URL = "https://incidesec.invalid/api/ingesta/correo"

    def run_(self, servidor, gateway):
        return ad.ejecutar_contenido(self.URL, "clave", abrir=servidor, ejecutar=gateway)

    def test_lee_cabeceras_texto_html_urls_y_solo_metadatos_de_adjuntos(self):
        s, g = IncideSecContenido(pedido()), PostcatGateway(salida=postcat_de(MIME))
        self.assertEqual(self.run_(s, g), {"leidos": 1, "fallidos": 0, "error": None})
        self.assertEqual(g.lecturas(), [["sudo", "-n", "/usr/local/sbin/incidesec-postcat", "497B4405AE"]])
        oid, cuerpo = s.resultados[0]
        self.assertEqual((oid, cuerpo["estado"], cuerpo["codigo"]), (OID, "LISTO", "LEIDO"))
        c = cuerpo["contenido"]
        self.assertEqual(c["cabeceras"]["subject"], "Verifique su cuenta")
        self.assertIn("received", c["cabeceras"])
        self.assertNotIn("x-secreto-interno", c["cabeceras"])  # lista blanca: no se reenvian todas las cabeceras
        self.assertIn("banco-falso.invalid/login", c["texto"])
        self.assertIn("<script>", c["html"])  # el adaptador NO sanea el HTML: es contenido no confiable y la pantalla lo aisla
        self.assertEqual(c["urls"], ["https://banco-falso.invalid/login", "https://otro.invalid/x", "https://banco.invalid"])
        self.assertEqual([(a["nombre"], a["tipo"]) for a in c["adjuntos"]], [("factura.zip", "application/zip")])
        self.assertGreater(c["adjuntos"][0]["tamano"], 0)
        self.assertNotIn("UEsDBAoAAAAA", json.dumps(c))  # jamas el contenido de un adjunto
        self.assertFalse(c["truncado"])

    def test_no_persiste_el_contenido_en_el_spool(self):
        antes = sorted(p.name for p in self.spool.rglob("*"))
        self.run_(IncideSecContenido(pedido()), PostcatGateway(salida=postcat_de(MIME)))
        self.assertEqual(sorted(p.name for p in self.spool.rglob("*")), antes)

    def test_no_lee_si_la_cola_no_existe_o_es_otro_mensaje_o_la_orden_es_invalida(self):
        casos = [(pedido(), [], "NO_EN_COLA"), (pedido(dest="otro@lab.invalid"), [en_cola()], "MENSAJE_DISTINTO"),  # cola reutilizada
                 (pedido(cola="ALL"), [en_cola(cola="ALL")], "ORDEN_INVALIDA"), (pedido(cola="497B4405AE -x"), [], "ORDEN_INVALIDA"),
                 (pedido(cola="../etc/passwd"), [], "ORDEN_INVALIDA")]
        for p, cola, codigo in casos:
            with self.subTest(codigo=codigo, p=p):
                s, g = IncideSecContenido(p), PostcatGateway(cola=cola, salida=postcat_de(MIME))
                self.assertEqual(self.run_(s, g)["fallidos"], 1)
                self.assertEqual(s.resultados[0][1], {"estado": "ERROR", "codigo": codigo})
                self.assertEqual(g.lecturas(), [])  # nunca se invoco la lectura privilegiada

    def test_errores_de_postcat_y_formato_desconocido(self):
        s, g = IncideSecContenido(pedido()), PostcatGateway(salida=postcat_de(MIME), postcat=1)
        self.run_(s, g)
        self.assertEqual(s.resultados[0][1], {"estado": "ERROR", "codigo": "FALLO_POSTCAT"})
        s, g = IncideSecContenido(pedido()), PostcatGateway(salida=b"salida inesperada\n")
        self.run_(s, g)
        self.assertEqual(s.resultados[0][1], {"estado": "ERROR", "codigo": "FORMATO_POSTCAT_DESCONOCIDO"})

    def test_acota_tamanos_y_limpia_caracteres_de_control(self):
        grande = "From: a@lab.invalid\nSubject: x\x07y\nContent-Type: text/plain\n\n" + ("a" * (ad.MAX_TEXTO + 50)) + "\x00fin"
        s, g = IncideSecContenido(pedido()), PostcatGateway(salida=postcat_de(grande))
        self.run_(s, g)
        c = s.resultados[0][1]["contenido"]
        self.assertEqual(len(c["texto"]), ad.MAX_TEXTO)
        self.assertTrue(c["truncado"])
        self.assertNotIn("\x00", c["texto"])
        self.assertNotIn("\x07", c["cabeceras"]["subject"])
        muchos = "From: a@lab.invalid\nContent-Type: text/plain\n\n" + " ".join(f"https://u{i}.invalid/" for i in range(ad.MAX_URLS + 20))
        s, g = IncideSecContenido(pedido()), PostcatGateway(salida=postcat_de(muchos))
        self.run_(s, g)
        c = s.resultados[0][1]["contenido"]
        self.assertEqual(len(c["urls"]), ad.MAX_URLS)
        self.assertTrue(c["truncado"])

    def test_http_error_en_la_consulta_se_informa_sin_leer_nada(self):
        g = PostcatGateway(salida=postcat_de(MIME))
        self.assertEqual(self.run_(IncideSecContenido(pedido(), error_get=403), g)["error"], "HTTP_403")
        self.assertEqual(g.llamadas, [])

    def test_ignora_solicitudes_sin_id_valido(self):
        s, g = IncideSecContenido(pedido(oid="no-es-uuid"), {"smtpQueueId": "497B4405AE"}), PostcatGateway(salida=postcat_de(MIME))
        self.assertEqual(self.run_(s, g)["leidos"], 0)
        self.assertEqual(s.resultados, [])


if __name__ == "__main__":
    unittest.main()
