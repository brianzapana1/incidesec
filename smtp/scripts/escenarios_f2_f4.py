#!/usr/bin/env python3
"""Escenarios manuales F2-F4 contra el receptor IncideSec en 127.0.0.1 (solo biblioteca estandar de Python).

Uso: python3 -I escenarios_f2_f4.py PUERTO
Cada escenario imprime una linea "OK|FALLO <nombre> -> <respuesta>". Codigo de salida 0 si todos pasan.
Solo usa direcciones de dominios reservados (.test, .invalid) y contenido sintetico. No abre enlaces.
"""
import base64
import smtplib
import socket
import sys

PUERTO = int(sys.argv[1])
FALLOS = []

CABECERAS = (
    "From: Ana <ana@origen.test>\r\nTo: buzon@lab.invalid\r\n"
    "Date: Wed, 25 Nov 2026 10:00:00 -0400\r\nMessage-ID: <1@origen.test>\r\n"
)


def comprobar(nombre, obtenido, esperado_prefijo):
    ok = str(obtenido).startswith(esperado_prefijo)
    print(("OK    " if ok else "FALLO ") + nombre + " -> " + str(obtenido))
    if not ok:
        FALLOS.append(nombre)


def enviar(remitente, contenido):
    """Una transaccion completa; devuelve 'codigo texto' de la respuesta a DATA."""
    s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=10)
    try:
        s.ehlo()
        s.mail(remitente)
        s.rcpt("buzon@lab.invalid")
        codigo, texto = s.data(contenido.encode("ascii"))
        return "%d %s" % (codigo, texto.decode("ascii"))
    except smtplib.SMTPResponseException as e:
        return "%d %s" % (e.smtp_code, e.smtp_error.decode("ascii"))
    finally:
        try:
            s.quit()
        except smtplib.SMTPException:
            pass


# F2: aceptacion durable con identificador de cola.
comprobar("F2 mensaje valido aceptado y encolado",
          enviar("remitente@origen.test", CABECERAS + "Subject: f2\r\n\r\nhola\r\n.linea con punto\r\n"),
          "250 2.0.0 OK queued as ")

# F2: NUL rechazado antes de aceptar.
sock = socket.create_connection(("127.0.0.1", PUERTO), timeout=10)
f = sock.makefile("rb")


def orden(linea):
    if linea is not None:
        sock.sendall(linea)
    r = f.readline().decode().rstrip()
    while r[3:4] == "-":
        r = f.readline().decode().rstrip()
    return r


orden(None)
orden(b"EHLO cliente.test\r\n")
orden(b"MAIL FROM:<remitente@origen.test>\r\n")
orden(b"RCPT TO:<buzon@lab.invalid>\r\n")
orden(b"DATA\r\n")
comprobar("F2 octeto NUL rechazado", orden(b"a\x00b\r\n.\r\n"), "550 5.6.0")
# F3: abuso de comandos dentro del tope -> sigue respondiendo
comprobar("F3 NOOP dentro del tope", orden(b"NOOP\r\n"), "250")
orden(b"QUIT\r\n")
sock.close()

# F3: relay y %-hack con la cola activa.
s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=10)
s.ehlo()
s.mail("remitente@origen.test")
comprobar("F3 relay a dominio externo", "%d" % s.rcpt("victima@externo.test")[0], "550")
comprobar("F3 %-hack", "%d" % s.rcpt("victima%externo.test@lab.invalid")[0], "550")
s.quit()

# F4: adjunto ejecutable con doble extension -> RETENER (politica de ejemplo) -> 250 y estado RETENIDO.
adjunto = base64.b64encode(b"MZ sintetico").decode("ascii")
mime = (CABECERAS + "Subject: f4\r\nMIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=b1\r\n\r\n"
        "--b1\r\nContent-Type: text/plain\r\n\r\nver adjunto\r\n"
        "--b1\r\nContent-Type: application/octet-stream; name=factura.pdf.exe\r\n"
        "Content-Transfer-Encoding: base64\r\nContent-Disposition: attachment; filename=factura.pdf.exe\r\n\r\n"
        + adjunto + "\r\n--b1--\r\n")
comprobar("F4 adjunto ejecutable aceptado (se retiene)", enviar("remitente@origen.test", mime), "250 2.0.0 OK queued as ")
comprobar("F4 remitente de dominio vetado rechazado", enviar("malo@spam.test", CABECERAS + "\r\nhola\r\n"), "550 5.7.1")
comprobar("F4 puntuacion alta diferida",
          enviar("remitente@origen.test", "Subject: sin cabeceras\r\n\r\nver http://10.1.1.1/\r\n"), "451 4.7.1")
comprobar("F4 html advertido (se acepta)",
          enviar("remitente@origen.test", CABECERAS + "Content-Type: text/html\r\n\r\n<p>hola</p>\r\n"), "250 2.0.0 OK queued as ")

print("\nEscenarios con fallo: %d" % len(FALLOS))
sys.exit(1 if FALLOS else 0)
