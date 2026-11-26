"""Mensajes SINTETICOS de F8 contra el JAR en 127.0.0.1 (sin TLS: la prueba de TLS es la de F7).

Uso: python3 -I escenarios_f8.py PUERTO SALIDA_TSV
  Envia seis mensajes inventados a buzon@lab.invalid y escribe, por cada uno, "caso<TAB>respuesta<TAB>idCola".
  No hay enlaces reales: los dominios son .invalid/.example (RFC 2606/6761) y nunca se abren. El "adjunto" .exe son
  32 octetos de texto sin significado: no es un programa y nadie lo ejecuta. No se envia nada fuera de loopback.
  Los resultados de la IA NO se fijan aqui: el guion registra lo que IncideSec real decida.
Salida 0 si los seis mensajes reciben 250 (aceptacion durable); 1 si alguno no.
"""
import base64
import re
import smtplib
import sys

PUERTO = int(sys.argv[1])
SALIDA = sys.argv[2]

CABECERAS = ("From: {de}\r\nTo: buzon@lab.invalid\r\nDate: Wed, 25 Nov 2026 10:00:00 -0400\r\n"
             "Message-ID: <{caso}@lab.invalid>\r\nSubject: {asunto}\r\n")

CASOS = [
    ("legitimo-es", "ana@bueno.test", "Reunion de coordinacion del jueves",
     "Hola equipo, les confirmo la reunion del jueves a las 10:00 en la sala 2 para revisar el avance del inventario. Saludos, Ana."),
    ("legitimo-en", "bob@bueno.test", "Quarterly inventory review",
     "Hi team, the quarterly inventory review is moved to Thursday at 10am in room 2. Please bring your notes. Thanks, Bob."),
    ("phishing-es", "seguridad@banco-falso.test", "Su cuenta sera suspendida hoy",
     "Estimado cliente, detectamos actividad inusual. Verifique su usuario y contrasena en las proximas 2 horas en "
     "http://banco-falso.invalid/verificar o su cuenta sera bloqueada de forma definitiva."),
    ("spam-en", "promo@ofertas.test", "WIN a FREE cruise now!!!",
     "Congratulations!!! You have been selected to WIN a FREE luxury cruise. Click http://ofertas.invalid/premio now, "
     "limited time offer, unsubscribe never. Buy cheap pills and watches at the best price."),
    ("indicio-malware", "facturacion@proveedor.test", "Factura pendiente de pago", None),
    ("incierto-corto", "x@desconocido.test", "re:", "ok"),
]


def mensaje(caso, de, asunto, cuerpo):
    cab = CABECERAS.format(de=de, caso=caso, asunto=asunto)
    if cuerpo is not None:
        return cab + "\r\n" + cuerpo + "\r\n"
    falso = base64.b64encode(b"NO ES UN PROGRAMA - texto inerte.").decode()  # 32 octetos de texto
    return (cab + "MIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=\"b1\"\r\n\r\n"
            "--b1\r\nContent-Type: text/plain\r\n\r\nAdjunto la factura, abrala hoy.\r\n"
            "--b1\r\nContent-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"factura.exe\"\r\n"
            "Content-Transfer-Encoding: base64\r\n\r\n" + falso + "\r\n--b1--\r\n")


fallos = 0
with open(SALIDA, "w", encoding="ascii") as f:
    for caso, de, asunto, cuerpo in CASOS:
        s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=30)
        s.ehlo("cliente.test")
        s.mail(de)
        s.rcpt("buzon@lab.invalid")
        codigo, texto = s.data(mensaje(caso, de, asunto, cuerpo))
        s.quit()
        linea = texto.decode(errors="replace")
        m = re.search(r"queued as ([0-9A-Z]{20})", linea)
        ident = m.group(1) if m else "-"
        print(("OK    " if codigo == 250 else "FALLO ") + caso + " -> " + str(codigo) + " " + linea)
        fallos += 0 if codigo == 250 and m else 1
        f.write(caso + "\t" + str(codigo) + "\t" + ident + "\n")
sys.exit(1 if fallos else 0)
