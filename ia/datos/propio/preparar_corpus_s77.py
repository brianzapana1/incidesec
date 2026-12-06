"""Corpus F (S77): ampliado v3 + dataset asistido de 143 + COMPLEMENTO COTIDIANO SINTETICO (72 mensajes distintos, escritos para esta sesion).

El corpus ampliado descarto 298 mensajes por cortos (mediana 763 caracteres) y su correo legitimo es de empresa (Enron, en ingles) o de campanas; el correo cotidiano breve
en espanol (confirmaciones, facturas, saludos) casi no existe. El complemento cubre ese hueco CON HONESTIDAD:
  * tipo_ejemplo = SINTETICO, corpus = E (propio; el validador solo admite A-E), procedencia declara que lo escribio el asistente (etiqueta del AUTOR, NO humana independiente, no sirve para kappa ni P5);
  * incluye tambien PHISHING/SPAM que usan el mismo vocabulario (reuniones, facturas, saludos): ese vocabulario no implica legitimidad;
  * NO contiene ningun mensaje de la bateria exploratoria (sensibilidad_abstencion.py): se comprueba aqui (exacto y Jaccard) y aborta si hay solape;
  * son 72 mensajes distintos, sin variaciones casi identicas para inflar el tamano.
Uso:  python preparar_corpus_s77.py <ampliado.csv> <asistido.csv> <salida_dir>   (escribe corpus_s77.csv + manifiesto_corpus_s77.json con SHA-256 y conteos)
"""
import csv
import hashlib
import json
import re
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sensibilidad_abstencion import BATERIA  # noqa: E402

L, P, S = "LEGITIMO", "PHISHING", "SPAM"
# (idioma, etiqueta, texto)
MENSAJES = [
    ("es", L, "Hola Carla, confirmo la reunión de mañana a las 15:00 en la oficina de Equipetrol. Llevo el informe impreso. Saludos."),
    ("es", L, "Buenos días. La reunión del comité se pasa del martes al jueves a las 9:30. Por favor confirmen asistencia."),
    ("es", L, "Estimado Marcelo, adjunto la factura 0345 por Bs. 2.450 correspondiente a noviembre. Cualquier observación me avisa."),
    ("es", L, "Recibimos su pago de la cuota de diciembre. Gracias, el comprobante queda registrado en nuestra contabilidad."),
    ("es", L, "Hola jefe, quisiera solicitar vacaciones del 22 al 29 de diciembre. Dejo todo al día antes de salir."),
    ("es", L, "Buenas tardes, necesitamos cotización de 3 impresoras multifunción con entrega en La Paz. Gracias de antemano."),
    ("es", L, "Informamos que el sistema de facturación estará en mantenimiento el sábado de 22:00 a 23:30. Disculpen las molestias."),
    ("es", L, "Ok, gracias. Lo reviso hoy y te respondo."),
    ("es", L, "Gracias por tu ayuda con el reporte, quedó perfecto."),
    ("es", L, "Feliz cumpleaños Jorge! Que tengas un excelente día, te esperamos con torta en la oficina."),
    ("es", L, "Les comunicamos que el 24 y 31 de diciembre trabajaremos hasta el mediodía. Feliz Navidad a todos."),
    ("es", L, "Su pedido 8821 salió del almacén y llegará mañana entre las 10 y las 14 horas. Gracias por comprar con nosotros."),
    ("es", L, "Adjunto el acta de la reunion firmada por ambas partes para su archivo."),
    ("es", L, "Hola equipo, les paso el resumen de ventas de la semana: subimos 8% frente a la anterior. Detalle en el adjunto."),
    ("es", L, "Recordatorio: mañana a las 8:30 inicia la capacitación sobre atención al cliente en la sala 3."),
    ("es", L, "Hola, ¿me puedes pasar el número de contacto del proveedor de papel? Gracias."),
    ("es", L, "Se emite la orden de compra 117 por 40 resmas de papel carta. Favor confirmar fecha de entrega."),
    ("es", L, "Te envío el borrador del contrato de alquiler para tu revisión. Si estás de acuerdo lo firmamos el viernes."),
    ("es", L, "Estamos de acuerdo con el presupuesto. Pueden empezar la próxima semana."),
    ("es", L, "Buen día, los resultados de la auditoría interna están listos; los comentamos el lunes en la reunión de gerencia."),
    ("es", L, "Disculpa la demora en responder, estuve de viaje. El lunes te mando los documentos."),
    ("es", L, "Les presento a Daniela, quien se une desde hoy al área de contabilidad. Denle la bienvenida."),
    ("es", L, "Adjunto el cierre de caja del día. La diferencia de Bs. 15 ya fue conciliada."),
    ("es", L, "Hola, el viernes almorzamos con el equipo en el restaurante de siempre, ¿te sumas?"),
    ("es", L, "Quedó listo el certificado de trabajo que solicitó; puede pasar a recogerlo en recursos humanos."),
    ("es", L, "ola , te mando la factura q me pidieron ayer. avisame si llego bien"),
    ("en", L, "Hi all, attaching the notes from today's meeting. Please send corrections by Wednesday."),
    ("en", L, "Can we move our call to 3 pm tomorrow? Something came up this morning."),
    ("en", L, "Hello, invoice 2290 for the November hosting is attached. Payment terms are 30 days."),
    ("en", L, "Thanks for sending the files, I'll take a look this afternoon."),
    ("en", L, "Welcome to the team, Mark! Your laptop will be ready on Monday morning."),
    ("en", L, "Your order 55012 has shipped and should arrive on Thursday. Thank you for your purchase."),
    ("en", L, "The office will be closed on Friday for the national holiday. Normal hours resume Monday."),
    ("en", L, "Quick question: do you have the latest version of the price list? Thanks."),
    ("en", L, "Please review the attached contract and let me know if the payment clause is acceptable."),
    ("en", L, "Agenda for Monday's planning session: roadmap, budget, hiring. Twenty minutes each."),
    ("en", L, "Sure, noon works for me. See you at the usual place."),
    ("en", L, "I am out of the office until January 8 with limited access to email. For urgent matters contact Anna."),
    ("en", L, "Thank you for your payment of $120. This email is your receipt; no further action is needed."),
    ("en", L, "Your annual review is scheduled for Tuesday at 11 am. Please bring your self-assessment."),
    ("es", P, "Estimado cliente, su factura 0788 está vencida. Para evitar la suspensión del servicio ingrese a nuestro portal con su usuario y contraseña y confirme el pago hoy."),
    ("es", P, "Se ha programado una reunión urgente de dirección. Para ver la invitación inicie sesión con su correo y clave en el enlace adjunto."),
    ("es", P, "Impuestos Nacionales le informa que tiene una deuda tributaria. Regularice hoy ingresando su NIT y clave en el siguiente formulario o se bloqueará su cuenta."),
    ("es", P, "Detectamos movimientos sospechosos en su tarjeta. Verifique su número de tarjeta y el código de seguridad para evitar el bloqueo."),
    ("es", P, "Adjuntamos su recibo de pago. Para descargarlo, ingrese su contraseña de correo en la página de verificación."),
    ("es", P, "Su buzón está lleno y dejará de recibir mensajes. Actualice su contraseña ahora en este enlace para conservar su cuenta."),
    ("es", P, "Buen día, soy del área de finanzas. Por favor deposite los pagos pendientes a la nueva cuenta bancaria que le indico abajo; es urgente y confidencial, no lo comente con nadie."),
    ("es", P, "Revise la orden de compra adjunta y confirme con su usuario y contraseña de la empresa para acceder al documento."),
    ("es", P, "Fue seleccionado para recibir una compensación. Envíe su cédula y datos de su cuenta para depositar el monto."),
    ("es", P, "Recursos Humanos: actualización salarial. Ingrese sus credenciales para ver su nueva boleta de pago."),
    ("es", P, "No pudimos entregar su paquete. Pague Bs. 15 de tasa de aduana en el enlace para reprogramar la entrega."),
    ("es", P, "Para continuar usando su cuenta debe verificar su identidad enviando su clave y el código que le llegó por SMS."),
    ("es", P, "Hola, necesito que compres tarjetas de regalo hoy para un cliente y me envíes los códigos por aquí. Estoy en reunión y no puedo llamar."),
    ("es", P, "Soporte técnico: su equipo tiene un virus. Instale el archivo adjunto y ejecute con permisos de administrador de inmediato."),
    ("en", P, "A colleague shared a document with you. Sign in with your email password to view the invoice."),
    ("en", P, "You have a missed meeting invite. Log in with your corporate credentials to reschedule."),
    ("en", P, "Payroll update: confirm your bank account number and password to receive this month's salary."),
    ("en", P, "Your invoice is overdue and your account will be suspended. Verify your card details at the link below."),
    ("en", P, "I need a quick favor. Are you available? Reply and I'll send the wire transfer details, keep this confidential."),
    ("en", P, "Your package is on hold. Pay the customs fee with your card to release delivery."),
    ("en", P, "Unusual sign-in detected. Confirm your password within 12 hours or your mailbox will be closed."),
    ("en", P, "You are eligible for a tax refund. Submit your social security number and bank login to receive it."),
    ("es", S, "Aprovecha! 3x2 en todos los productos este fin de semana. Visita nuestra tienda en línea y compra ya."),
    ("es", S, "Crédito inmediato sin requisitos, aprobado en 5 minutos. Llámanos ahora y recibe tu dinero hoy."),
    ("es", S, "Gana dinero desde casa con solo 2 horas al día. Inscríbete hoy en nuestro curso y cambia tu vida."),
    ("es", S, "Baje de peso 10 kilos en 15 días con nuestro producto natural. Pida el suyo con envío gratis."),
    ("es", S, "Compra seguidores y likes para tu negocio, precios bajos, entrega inmediata."),
    ("es", S, "Liquidación total por cierre de local! Hasta 70% de descuento en electrodomésticos. Solo esta semana."),
    ("en", S, "Big sale this weekend: up to 60% off all items. Shop now before stock runs out."),
    ("en", S, "Fast cash loans approved in minutes, no credit check. Apply today and get paid tomorrow."),
    ("en", S, "We can put your website on the first page of Google in 7 days. Contact us for a special offer."),
    ("en", S, "Luxury watches at unbeatable prices, free worldwide shipping. Order yours today."),
]
CAB = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]


def _tok(t):
    return set(re.findall(r"\w+", t.lower()))


def main(ampliado, asistido, salida):
    salida = Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    # el complemento no puede solapar con la bateria exploratoria
    for a, t, _ in BATERIA:
        for _, _, m in MENSAJES:
            j = len(_tok(t) & _tok(m)) / max(1, len(_tok(t) | _tok(m)))
            if t.strip().lower() == m.strip().lower() or j >= 0.6:
                raise SystemExit(f"solape con la bateria exploratoria (Jaccard {j:.2f}): {m[:60]}")
    filas = []
    for ruta in (ampliado, asistido):
        with open(ruta, encoding="utf-8", newline="") as f:
            filas += list(csv.DictReader(f))
    # conflicto de etiquetas detectado por el experimento: casi duplicado de M083 (PHISHING, asistido) etiquetado LEGITIMO por la fuente publica; se excluye el de la fuente no revisada
    EXCLUIDOS = {"A07329": "casi duplicado de M083 con etiqueta contraria; texto de verificacion de cuenta", "A07566": "idem (misma plantilla de verificacion SSL)"}
    filas = [r for r in filas if r["id_ejemplo"] not in EXCLUIDOS]
    n_base = len(filas)
    for i, (idi, et, tx) in enumerate(MENSAJES, 1):
        filas.append({"id_ejemplo": f"S77-{i:03d}", "texto": tx, "etiqueta": et, "fuente": "CORREO", "tipo_ejemplo": "SINTETICO",
                      "procedencia": f"SINTETICO_ESCRITO_POR_EL_ASISTENTE_S77; etiqueta del AUTOR, no humana independiente; idioma={idi}; complemento cotidiano breve; sin datos reales",
                      "grupo_escenario": f"S77-{i:03d}", "estado": "CATEGORIA_CONOCIDA", "corpus": "E"})
    ids = [f["id_ejemplo"] for f in filas]
    assert len(ids) == len(set(ids)), "ids repetidos"
    destino = salida / "corpus_s77.csv"
    with open(destino, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=CAB, lineterminator="\n")
        w.writeheader()
        w.writerows({k: r.get(k, "") for k in CAB} for r in filas)
    sha = hashlib.sha256(destino.read_bytes()).hexdigest()
    man = {"archivo": "corpus_s77.csv", "sha256_dataset": sha, "mensajes": len(filas), "de_ampliado_y_asistido": n_base, "complemento_sintetico": len(MENSAJES),
           "complemento_por_idioma_clase": dict(Counter(f"{i}|{e}" for i, e, _ in MENSAJES)),
           "por_corpus_etiqueta": dict(Counter(f"{r['corpus']}{'(S77)' if r['id_ejemplo'].startswith('S77-') else ''}|{r['etiqueta']}" for r in filas)),
           "estado_etiquetas": "MIXTO: fuente publica no revisada por IncideSec + asistidas + complemento del autor; NINGUNA revision humana independiente",
           "apto_para_validar_un_modelo": False, "bateria_exploratoria_excluida": True, "excluidos_por_conflicto": EXCLUIDOS}
    (salida / "manifiesto_corpus_s77.json").write_text(json.dumps(man, indent=1, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(man, indent=1, ensure_ascii=False))


if __name__ == "__main__":
    main(*sys.argv[1:4]) if len(sys.argv) == 4 else sys.exit(__doc__)
