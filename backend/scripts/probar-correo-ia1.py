"""Prueba REAL de integracion de correo: envia mensajes BENIGNOS de laboratorio al SMTP Java (tunel 127.0.0.1:2530) y muestra el id de cola de cada uno.
Despues, la evaluacion (IA 1 + motor + gateway + incidente + notificacion) se consulta con probar-correo-resultado.ps1 (solo lectura sobre la base principal).

Uso:  python backend/scripts/probar-correo-ia1.py [--puerto 2530] [--destino ventas@laboratorio-a.test]
Sin enlaces activos ni captura de credenciales (el «sitio» es un nombre reservado .invalid sin esquema). No toca politicas: es prueba del modelo + motor + integracion tal cual estan configurados.
"""
import argparse
import email.policy
import email.utils
import smtplib
import time
from email.message import EmailMessage

MENSAJES = [
    ("legitimo-es", "empleado@proveedor-lab.example", "[S107-PRUEBA] Reunion de coordinacion",
     "Hola, les recuerdo que el lunes a las 10:00 tenemos la reunion de coordinacion en la sala 2. Adjunto la agenda en el calendario compartido. Saludos, Maria."),
    ("spam-en", "ofertas@promo-lab.example", "[S107-PRUEBA] LIMITED OFFER!!! 90% OFF",
     "Buy now cheap watches and pills, best price guaranteed, limited offer, order today, free shipping worldwide, act now and save big money today."),
    ("phishing-es", "seguridad@banco-lab.example", "[S107-PRUEBA] Aviso urgente: su cuenta sera suspendida",
     "Estimado cliente, hemos detectado actividad inusual en su cuenta bancaria. Verifique sus datos y confirme su clave en las proximas 24 horas o su cuenta sera bloqueada. "
     "Ingrese al sitio de verificacion: verificacion-banco.invalid (mensaje de PRUEBA de laboratorio, no es real)."),
    ("phishing-en", "alerts@account-lab.example", "[S107-PRUEBA] Security alert: verify your account",
     "We detected a suspicious sign-in to your account. Confirm your password immediately to avoid permanent suspension of your mailbox. Verification page: account-check.invalid (LAB TEST message, not real)."),
]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--puerto", type=int, default=2530)
    ap.add_argument("--destino", default="ventas@laboratorio-a.test")
    a = ap.parse_args()
    tag = str(int(time.time()))
    for nombre, de, asunto, cuerpo in MENSAJES:
        m = EmailMessage()
        m["From"], m["To"], m["Subject"] = de, a.destino, asunto
        m["Date"] = email.utils.formatdate(localtime=False)
        m["Message-ID"] = email.utils.make_msgid(idstring=f"s107-{nombre}-{tag}", domain="cliente.test")
        m.set_content(cuerpo)
        with smtplib.SMTP("127.0.0.1", a.puerto, local_hostname="cliente.test", timeout=30) as s:
            codigo, texto = s.sendmail(de, [a.destino], m.as_bytes(policy=email.policy.SMTP)) or (250, b"")
            print(f"{nombre:12} enviado a {a.destino} -> {texto.decode(errors='replace') if texto else 'aceptado (250)'}")
        time.sleep(2)
    print("Listo. Espere 30-90 s y ejecute: .\\backend\\scripts\\probar-correo-resultado.ps1")


if __name__ == "__main__":
    main()
