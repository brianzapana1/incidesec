"""Escenarios de laboratorio F6-F7 contra el JAR (127.0.0.1). Sin dependencias: smtplib, ssl y socket de Python 3.

Uso: python3 -I escenarios_f5_f7.py PUERTO CERTIFICADO_PEM
  El servidor debe arrancar con --tls-almacen, --tls-obligatorio=true, --dns-zona=zona-laboratorio.txt,
  --politicas=politica-f7.properties y --buzones. Solo dominios reservados; no se envia nada fuera de loopback.
Salida 0 si todos los escenarios dan lo esperado; 1 si alguno falla.
"""
import smtplib
import socket
import ssl
import sys

PUERTO = int(sys.argv[1])
CA = sys.argv[2]
fallos = 0


def contexto(confiar=True):
    c = ssl.create_default_context(cafile=CA if confiar else None)
    c.check_hostname = False  # el certificado es de smtp.lab.invalid y se conecta a 127.0.0.1; la cadena SI se verifica
    return c


def caso(nombre, esperado, real):
    global fallos
    ok = str(real).startswith(esperado)
    fallos += 0 if ok else 1
    print(("OK    " if ok else "FALLO ") + nombre + " -> " + str(real))


def mensaje(desde, asunto):
    return ("From: " + desde + "\r\nTo: buzon@lab.invalid\r\nDate: Wed, 25 Nov 2026 10:00:00 -0400\r\n"
            "Message-ID: <" + asunto + "@lab.invalid>\r\nSubject: " + asunto + "\r\n\r\nhola\r\n")


def enviar(desde, asunto):
    s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=10)
    s.starttls(context=contexto())
    s.ehlo("cliente.test")
    try:
        s.sendmail(desde, ["buzon@lab.invalid"], mensaje(desde, asunto))
        r = "250"
    except smtplib.SMTPResponseException as e:
        r = str(e.smtp_code) + " " + e.smtp_error.decode()
    except smtplib.SMTPDataError as e:
        r = str(e.smtp_code)
    s.quit()
    return r


s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=10)
s.ehlo("cliente.test")
caso("F7 STARTTLS anunciado", "True", s.has_extn("starttls"))
caso("F7 MAIL sin TLS (obligatorio)", "530", s.docmd("MAIL FROM:<a@bueno.test>")[0])
s.starttls(context=contexto())
s.ehlo("cliente.test")
caso("F7 sin STARTTLS dentro de TLS", "False", s.has_extn("starttls"))
s.quit()

caso("F7 SPF+DMARC pass entregado", "250", enviar("a@bueno.test", "legitimo"))
caso("F7 DMARC fail rechazado", "550", enviar("a@ejemplo.test", "suplantado"))
caso("F7 SPF temperror diferido", "451", enviar("a@caido.test", "temporal"))

try:
    s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=10)
    s.ehlo("cliente.test")
    s.starttls(context=contexto(confiar=False))
    caso("F7 certificado no confiable rechazado", "SSLError", "aceptado")
except ssl.SSLError as e:
    caso("F7 certificado no confiable rechazado", "SSLError", type(e).__name__.replace("SSLCertVerificationError", "SSLError"))

c = socket.create_connection(("127.0.0.1", PUERTO), timeout=10)
f = c.makefile("rb")
f.readline()
c.sendall(b"EHLO cliente.test\r\n")
while not f.readline().startswith(b"250 "):
    pass
c.sendall(b"STARTTLS\r\nMAIL FROM:<inyectado@x.test>\r\n")  # texto plano detras de STARTTLS
caso("F7 inyeccion tras STARTTLS", "554", f.readline().decode().strip())
c.close()

print("\nEscenarios con fallo: %d" % fallos)
sys.exit(1 if fallos else 0)
