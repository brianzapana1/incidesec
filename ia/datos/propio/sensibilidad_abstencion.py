"""Sensibilidad de la ABSTENCION de los modelos de correo a mensajes cortos y corrientes (2026-12-05). EXPLORATORIO, no es validacion.

El primer correo del laboratorio distribuido ("Hola, este es un mensaje de prueba.") provoco abstencion. Este script mide, con una bateria SINTETICA escrita a mano
(inocua; no son datos reales ni etiquetas humanas), cuanto se abstiene cada artefacto y si acierta cuando decide. Sirve para elegir que modelo conviene al laboratorio y
para documentar la limitacion; NO sustituye la validacion (P1-P7, test sellado cerrado) y sus cifras no se citan como exactitud del sistema.

Uso:  python sensibilidad_abstencion.py <carpeta_modelo> [<carpeta_modelo> ...]
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase  # noqa: E402

# (asunto, texto, esperado). LEGITIMO = correo corriente de trabajo; PHISHING y SPAM = patrones tipicos escritos para la prueba (sin enlaces reales).
BATERIA = [
    ("Primera prueba IncideSec distribuido", "Hola, este es un mensaje de prueba.", "LEGITIMO"),
    ("Prueba", "Hola, probando.", "LEGITIMO"),
    ("Reunion de seguimiento", "Hola, te confirmo la reunion de seguimiento del jueves a las 10:00 en la sala 2. Saludos.", "LEGITIMO"),
    ("Reunion del lunes", "Buenos dias, les recuerdo la reunion del lunes a las 10:00. Saludos cordiales.", "LEGITIMO"),
    ("Factura de noviembre", "Estimado cliente, adjuntamos la factura de noviembre. Quedamos atentos a cualquier consulta.", "LEGITIMO"),
    ("Cotizacion solicitada", "Buenas tardes, le envio la cotizacion que nos pidio. Si necesita ajustes, avisenos.", "LEGITIMO"),
    ("Informe semanal", "Adjunto el informe semanal de ventas. Por favor revisenlo antes del viernes.", "LEGITIMO"),
    ("Vacaciones", "Hola, quiero pedir vacaciones del 15 al 22 de diciembre. Avisame si hay algun problema.", "LEGITIMO"),
    ("Entrega de pedido", "Su pedido 4521 sera entregado el martes entre las 9 y las 12 horas. Gracias por su compra.", "LEGITIMO"),
    ("Cambio de horario", "Informamos que el horario de atencion de la oficina cambia desde el lunes a las 8:30.", "LEGITIMO"),
    ("Acta de la reunion", "Se adjunta el acta de la reunion de directorio para su revision y firma.", "LEGITIMO"),
    ("Capacitacion", "Les recordamos que la capacitacion de seguridad sera el miercoles a las 15:00 en la sala de reuniones.", "LEGITIMO"),
    ("Gracias", "Muchas gracias por la ayuda con el contrato. Nos vemos pronto.", "LEGITIMO"),
    ("Meeting tomorrow", "Hi, just a reminder that our meeting is tomorrow at 10 am. See you there.", "LEGITIMO"),
    ("Invoice attached", "Dear customer, please find attached the invoice for November. Let us know if you have any questions.", "LEGITIMO"),
    ("Project update", "Hi team, here is the weekly project update. The release is on track for Friday.", "LEGITIMO"),
    ("Lunch", "Want to grab lunch at noon? I will book a table for four.", "LEGITIMO"),
    ("Quote request", "Good afternoon, could you send us a quote for 20 licenses? Thank you.", "LEGITIMO"),
    ("Verifique su cuenta", "Su cuenta sera suspendida en 24 horas. Para evitarlo responda con su usuario y contrasena para verificar su identidad.", "PHISHING"),
    ("Accion requerida", "Detectamos un acceso inusual. Confirme sus datos bancarios y su clave ahora para evitar el bloqueo de su tarjeta.", "PHISHING"),
    ("Actualizacion de seguridad", "Su correo excedio la cuota. Inicie sesion en el portal e ingrese su contrasena para no perder sus mensajes.", "PHISHING"),
    ("Urgent: verify your account", "Your account will be closed today. Reply with your username and password to verify your identity immediately.", "PHISHING"),
    ("Payment failed", "Your payment could not be processed. Confirm your card number and security code to avoid cancellation.", "PHISHING"),
    ("Oferta unica solo hoy", "GANE DINERO RAPIDO!!! Oferta increible, compre ahora y reciba un 90% de descuento. Responda YA.", "SPAM"),
    ("Premio", "Felicidades, usted gano un premio de mil dolares. Reclame su regalo hoy mismo, oferta limitada.", "SPAM"),
    ("Cheap meds", "Buy cheap pills online now, no prescription, free shipping, limited time offer, order today.", "SPAM"),
    ("You won", "Congratulations, you are the lucky winner of a free vacation. Click to claim your prize now!!!", "SPAM"),
]


def evaluar(directorio: str) -> dict:
    m = cargar_multiclase(directorio, True)
    filas = []
    for asunto, texto, esperado in BATERIA:
        r = m.clasificar(asunto, texto, [])
        filas.append({"asunto": asunto, "esperado": esperado, "categoria": r["categoria"], "abstencion": r["abstencion"],
                      "margen": r["margenes"].get("top1_top2")})
    res = {"modelo": Path(directorio).parent.parent.name + "/" + Path(directorio).parent.name, "umbral": m.umbral, "porClase": {}}
    for clase in ("LEGITIMO", "PHISHING", "SPAM"):
        f = [x for x in filas if x["esperado"] == clase]
        decide = [x for x in f if not x["abstencion"]]
        res["porClase"][clase] = {"n": len(f), "abstiene": len(f) - len(decide), "acierta": sum(1 for x in decide if x["categoria"] == clase),
                                  "erra": sum(1 for x in decide if x["categoria"] != clase)}
    res["filas"] = filas
    return res


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    salida = [evaluar(d) for d in sys.argv[1:]]
    for r in salida:
        print(f"\n{r['modelo']}  umbral={r['umbral']}")
        for c, v in r["porClase"].items():
            print(f"  {c:9s} n={v['n']:2d}  abstiene={v['abstiene']:2d}  acierta={v['acierta']:2d}  erra={v['erra']:2d}")
    if "--json" in sys.argv:
        print(json.dumps(salida, ensure_ascii=False))
