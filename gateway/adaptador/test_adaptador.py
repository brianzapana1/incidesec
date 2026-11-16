"""Pruebas sinteticas del adaptador (sin red, sin Postfix ni Rspamd). Ejecutar: python -m unittest -v test_adaptador
Dominios .invalid y .test e IP de documentacion (RFC 5737): ningun dato real.
"""
import io
import json
import re
import tempfile
import unittest
import urllib.error
from datetime import datetime, timezone
from pathlib import Path

import incidesec_adaptador as ad

AHORA = lambda: datetime(2026, 11, 15, 12, 0, 0, tzinfo=timezone.utc)  # noqa: E731

# Reglas de CorreoNormalizador.java que un evento debe cumplir para no ser RECHAZADO por IncideSec.
CAMPOS = {"smtpQueueId", "smtpSesionId", "messageId", "remitente", "destinatario", "asunto", "fase", "fechaEvento", "resultadoSpf",
          "resultadoDkim", "resultadoDmarc", "puntuacionRspamd", "simbolosRspamd", "accionRspamd", "accionSmtp", "codigoRespuestaSmtp",
          "estadoRelay", "motivoTecnico", "referenciaLog", "severidadTecnica", "adjuntos"}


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
    for campo in ("motivoTecnico", "referenciaLog"):
        assert "\n" not in e.get(campo, "")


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


class EnvioTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.spool = Path(self.tmp.name)
        self.addCleanup(self.tmp.cleanup)

    def encolar(self, n):
        return [ad.encolar(self.spool, {"smtpQueueId": f"Q{i}", "fase": "FILTRADO"}) for i in range(n)]

    def pendientes(self):
        return sorted(p.name for p in (self.spool / "pendientes").glob("*.json"))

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
        motivos = [p.read_text() for p in (self.spool / "rechazados").glob("*.motivo")]
        self.assertEqual(motivos, ["FECHA_INVALIDA"])

    def test_un_400_del_lote_se_divide_para_no_arrastrar_a_los_eventos_validos(self):
        self.encolar(3)
        s = Servidor(http(400), "ok", http(400), "ok")
        res = self.enviar(s)
        self.assertEqual((res["registrados"], res["rechazados"], res["pendientes"], res["error"]), (2, 1, 0, None))
        self.assertEqual([len(c["eventos"]) for _, c in s.peticiones], [3, 1, 1, 1])

    def test_lotes_de_cien_y_archivo_ilegible(self):
        self.encolar(101)
        (self.spool / "pendientes" / "00000000000000000000-roto.json").write_text("{", encoding="utf-8")
        s = Servidor()
        res = self.enviar(s)
        self.assertEqual([len(c["eventos"]) for _, c in s.peticiones], [99, 2])
        self.assertEqual((res["registrados"], res["rechazados"], res["pendientes"]), (101, 1, 0))


class PostfixTest(unittest.TestCase):
    def traducir(self, *lineas):
        t = ad.TraductorPostfix(ahora=AHORA)
        eventos = [e for e in map(t.linea, lineas) if e]
        for e in eventos:
            cumple_contrato(e)
        return eventos

    PREVIAS = ("2026-11-15T11:59:58.120000+00:00 gw postfix/cleanup[900]: 4F1A2B3C4D: message-id=<m1@remitente.invalid>",
               "2026-11-15T11:59:58.130000+00:00 gw postfix/qmgr[901]: 4F1A2B3C4D: from=<ana@remitente.invalid>, size=2048, nrcpt=1 (queue active)")

    def test_mensaje_legitimo_entregado(self):
        (e,) = self.traducir(*self.PREVIAS,
                             "2026-11-15T11:59:59.500000+00:00 gw postfix/lmtp[902]: 4F1A2B3C4D: to=<luis@lab.test>, relay=127.0.0.1[127.0.0.1]:24, "
                             "delay=0.4, delays=0.1/0/0.1/0.2, dsn=2.0.0, status=sent (250 2.0.0 <luis@lab.test> Saved)")
        self.assertEqual((e["fase"], e["accionSmtp"], e["estadoRelay"]), ("ENTREGA", "ENTREGAR", "ENTREGADO"))
        self.assertEqual((e["messageId"], e["remitente"], e["destinatario"]), ("<m1@remitente.invalid>", "ana@remitente.invalid", "luis@lab.test"))
        self.assertEqual(e["fechaEvento"], "2026-11-15T11:59:59Z")
        self.assertNotIn("codigoRespuestaSmtp", e)  # el codigo de la recepcion no esta en la linea: no se inventa
        self.assertNotIn("@", e["motivoTecnico"])

    def test_diferido_y_rebotado(self):
        linea = ("2026-11-15T11:00:00+00:00 gw postfix/smtp[9]: AAAAAA1111: to=<x@destino.invalid>, relay=none, delay=30, delays=0/0/30/0, "
                 "dsn=4.4.1, status={} (connect to destino.invalid[192.0.2.9]:25: Connection timed out)")
        diferido, rebotado = self.traducir(linea.format("deferred"), linea.format("bounced"))
        self.assertEqual(diferido["estadoRelay"], "PENDIENTE")
        self.assertEqual(rebotado["estadoRelay"], "FALLIDO")
        self.assertEqual(diferido["remitente"], "<>")  # sin linea from= previa no se supone un remitente

    def test_rechazo_diferimiento_y_retencion_del_milter(self):
        base = "Nov 15 11:00:00 gw postfix/cleanup[7]: {}: {}: END-OF-MESSAGE from unknown[203.0.113.5]: {}; from=<phish@malo.invalid> to=<luis@lab.test> proto=ESMTP helo=<malo.invalid>"
        rechazo, diferido, retenido = self.traducir(
            base.format("BBBBBB2222", "milter-reject", "5.7.1 Spam message rejected"),
            base.format("CCCCCC3333", "milter-reject", "4.7.1 Try again later"),
            base.format("DDDDDD4444", "milter-hold", "milter triggers HOLD action"))
        self.assertEqual([e["accionSmtp"] for e in (rechazo, diferido, retenido)], ["RECHAZAR", "DIFERIR", "RETENER"])
        for e in (rechazo, diferido, retenido):
            self.assertEqual((e["fase"], e["destinatario"], e.get("estadoRelay")), ("FILTRADO", "luis@lab.test", None))
        self.assertTrue(rechazo["fechaEvento"].startswith("2026-11-15T"))  # formato tradicional de syslog: anio en curso

    def test_lineas_ajenas_noqueue_y_removed_no_generan_eventos(self):
        self.assertEqual(self.traducir(
            "2026-11-15T11:00:00+00:00 gw postfix/smtpd[5]: NOQUEUE: reject: RCPT from unknown[203.0.113.5]: 554 5.7.1 <x@otro.invalid>: Relay access denied; from=<a@b.invalid> to=<x@otro.invalid> proto=ESMTP helo=<h>",
            "2026-11-15T11:00:00+00:00 gw postfix/smtpd[5]: connect from unknown[203.0.113.5]",
            "2026-11-15T11:00:00+00:00 gw sshd[1]: algo que no es de postfix",
            "2026-11-15T11:00:01+00:00 gw postfix/qmgr[901]: 4F1A2B3C4D: removed"), [])


class RspamdTest(unittest.TestCase):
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

    def test_sin_identificador_de_cola_no_se_informa_y_simbolos_como_diccionario(self):
        self.assertEqual(ad.traducir_rspamd({"from": "a@b.invalid"}), [])
        (e,) = ad.traducir_rspamd({"qid": "EEEEEE5555", "symbols": {"R_SPF_ALLOW": {"score": -0.2}}}, ahora=AHORA)
        cumple_contrato(e)
        self.assertEqual((e["resultadoSpf"], e["remitente"]), ("PASS", "<>"))


if __name__ == "__main__":
    unittest.main()
