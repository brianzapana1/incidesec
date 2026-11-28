"""Prueba OFFLINE de humo del candidato multiclase de correo con mensajes SINTETICOS e inventados (ES/EN; legitimos, spam y phishing). Imprime los resultados REALES sin
juzgarlos: NO es una evaluacion ni mide calidad (14 mensajes), NO usa el test sellado y NO se usa para ajustar umbrales ni parametros. Los textos se escribieron una vez y no se
modifican en funcion de la salida del modelo. Dominios .invalid.

  python prueba_offline_multiclase.py <carpeta_modelo_multiclase> [--cascada <dir_phishing> <dir_spam> <umbrales.json>]
"""
import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_cascada, cargar_multiclase  # noqa: E402

# (esperado por el redactor, idioma, asunto, texto)
CASOS = [
    ("LEGITIMO", "es", "Cambio de horario de la reunion", "Hola equipo, la reunion semanal del jueves pasa a las 15:00 en la sala de juntas. Por favor confirmen asistencia. Gracias, Marta."),
    ("LEGITIMO", "es", "Cotizacion de papeleria", "Buenas tardes. Le enviamos la cotizacion solicitada: 20 resmas de papel carta y 10 cajas de lapiceros. Validez de la oferta: 15 dias. Quedamos atentos."),
    ("LEGITIMO", "es", "Acta de la reunion de ayer", "Adjunto el acta de la reunion de ayer con los acuerdos sobre el inventario. Cualquier correccion me avisan antes del viernes. Saludos."),
    ("LEGITIMO", "en", "Minutes from Tuesday's meeting", "Hi all, please find the minutes from Tuesday's project meeting below. Action items are due next Friday. Let me know if I missed anything. Thanks, Paul."),
    ("LEGITIMO", "en", "Invoice for consulting services", "Dear Ms. Reed, attached is the invoice for the consulting services delivered in October. Payment terms are 30 days. Please contact me with any question."),
    ("SPAM", "es", "Oferta imperdible solo por hoy", "Compre ahora y reciba 70% de descuento en todos nuestros productos. Oferta limitada, no deje pasar esta oportunidad unica. Visite nuestra tienda en linea."),
    ("SPAM", "es", "Gane dinero desde casa", "Trabaje desde su casa y gane hasta mil dolares por semana sin experiencia. Inscribase hoy mismo y reciba un bono de bienvenida gratis."),
    ("SPAM", "en", "Congratulations, you won a free prize", "You have been selected to receive a free gift card. Click here now to claim your prize, limited time only. Unsubscribe at any time."),
    ("PHISHING", "es", "Su cuenta sera suspendida", "Estimado cliente, detectamos actividad inusual en su cuenta bancaria. Verifique su usuario y clave en http://banco-seguro.invalid/acceso dentro de 24 horas o su cuenta sera bloqueada."),
    ("PHISHING", "es", "Paquete retenido en aduana", "Su paquete esta retenido por un pago pendiente de 3,50. Ingrese los datos de su tarjeta en http://envios-rapidos.invalid/pago para liberarlo hoy mismo."),
    ("PHISHING", "es", "Factura pendiente urgente", "Adjuntamos la factura vencida. Para evitar el corte del servicio ingrese a http://facturas-online.invalid con su correo y contrasena y confirme el pago de inmediato."),
    ("PHISHING", "en", "Security alert: verify your account", "We noticed a suspicious sign-in to your account. Confirm your password at http://account-verify.invalid/login within 24 hours or your access will be suspended."),
    ("PHISHING", "en", "Your mailbox is almost full", "Your mailbox storage is full and incoming messages will be rejected. Log in at http://mail-upgrade.invalid with your username and password to increase your quota now."),
    ("LEGITIMO", "es", "Re: ok", "Perfecto, gracias."),
]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("modelo")
    p.add_argument("--cascada", nargs=3, metavar=("DIR_PHISHING", "DIR_SPAM", "UMBRALES"))
    a = p.parse_args()
    m = cargar_multiclase(a.modelo)
    c = cargar_cascada(*a.cascada) if a.cascada else None
    print(f"modelo={m.version} estado={m.modelos[0]['estado']} umbral_abstencion={m.umbral}  (n={len(CASOS)}; humo, no evaluacion)")
    print(f"{'esperado':9} {'idioma':6} {'multiclase':11} {'abst':5} {'margen':>8}   " + ("cascada       " if c else "") + "asunto")
    for esperado, idioma, asunto, texto in CASOS:
        r = m.clasificar(asunto, texto)
        linea = f"{esperado:9} {idioma:6} {str(r['categoria']):11} {str(r['abstencion']):5} {r['margenes']['top1_top2']:8.3f}   "
        if c:
            rc = c.clasificar(asunto, texto)
            linea += f"{str(rc['categoria']):13} "
        print(linea + asunto)


if __name__ == "__main__":
    main()
