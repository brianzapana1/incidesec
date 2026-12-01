"""Conjunto FUNCIONAL de correos de laboratorio (2026-11-30) para probar el recorrido completo de IA 1 en IncideSec.

NO es un conjunto de evaluacion del rendimiento ni correo real: son mensajes SINTETICOS escritos por el desarrollador (asistido por IA) para ejercitar el
flujo y casos de borde (idioma, longitud, Unicode, ortografia, texto incompleto, ambiguedad). La etiqueta esperada es la INTENCION con la que se redacto cada
mensaje; NO hay revision humana independiente ni acuerdo entre revisores. Dominios .invalid / .example; ningun enlace es real ni se visita; ninguna credencial.
Los mensajes no salieron de los corpus de entrenamiento (se redactaron aparte); no se comprobo similitud exacta con ellos y la semilla sintetica v2 (solo entrenamiento
del experimento 3s) no se uso para el candidato 3b.

  python generar_correos_funcionales.py <salida.json>

tratamiento_esperado = lo que MotorCorreoV2 haria si IA 1 acertara la categoria y no hubiera reglas tecnicas ni politica que retengan:
LEGITIMO -> ENTREGAR; SPAM -> RETENER_NO_LIBERABLE; PHISHING -> BLOQUEAR; AMBIGUO -> cualquiera (se registra, no se juzga)."""
from __future__ import annotations

import hashlib
import json
import sys

PROC = "SINTETICO-LAB-2026-11-30; etiqueta=intencion del redactor (sin revision humana independiente)"
L, S, P, A = "LEGITIMO", "SPAM", "PHISHING", "AMBIGUO"
TRAT = {L: "ENTREGAR", S: "RETENER_NO_LIBERABLE", P: "BLOQUEAR", A: "CUALQUIERA"}

# (idioma, categoria, tipo, asunto, texto, urls)
CASOS = [
    # ---------------- legitimos: facturas, notificaciones, administrativos, renovaciones, comerciales legitimos ----------------
    ("es", L, "factura", "Factura 2026-0412 de servicios de mantenimiento", "Estimados: adjuntamos la factura 2026-0412 por el mantenimiento de noviembre, con vencimiento el 15 de diciembre. Cualquier consulta, responda a este correo. Saludos cordiales, Administracion.", []),
    ("en", L, "factura", "Invoice 88213 for November hosting", "Hello, please find invoice 88213 for November hosting services. Payment is due within 30 days by bank transfer to the account on file. Thank you for your business.", []),
    ("es", L, "notificacion", "Su reunion de planificacion fue reprogramada", "Hola equipo, la reunion de planificacion del jueves pasa a las 10:30 en la sala 2. Por favor confirmen asistencia antes del miercoles.", []),
    ("en", L, "notificacion", "Reminder: team standup moved to 9:15", "Hi all, tomorrow's standup moves to 9:15 because of the maintenance window. Same meeting link as usual. See you there.", []),
    ("es", L, "administrativa", "Solicitud de vacaciones aprobada", "Se aprueba su solicitud de vacaciones del 2 al 13 de diciembre. Recuerde dejar delegadas las tareas pendientes con su jefatura antes de salir.", []),
    ("en", L, "administrativa", "Your expense report was approved", "Your expense report for the October trip was approved and will be reimbursed in the next payroll cycle. No further action is needed.", []),
    ("es", L, "renovacion", "Renovacion de su licencia de software de contabilidad", "Le informamos que la licencia del software de contabilidad vence el 31 de diciembre. Para renovarla contacte a su ejecutivo de cuenta; no se requiere ninguna accion por este medio.", []),
    ("en", L, "renovacion", "Your domain registration renews next month", "This is a courtesy notice: your domain example-sales.example renews automatically on January 5 using the payment method already on file. You can manage renewals from your account panel.", []),
    ("es", L, "comercial", "Propuesta comercial para soporte tecnico anual", "Buenas tardes, segun lo conversado adjuntamos la propuesta de soporte tecnico anual con alcance, tiempos de respuesta y precio. Quedamos atentos a sus comentarios.", []),
    ("en", L, "comercial", "Quote for office network upgrade", "Following our call, here is the quote for the office network upgrade: switches, cabling and installation. The proposal is valid for 30 days. Let me know if you would like a site visit.", []),
    ("es", L, "breve", "Re: almuerzo", "Dale, nos vemos a las 13:00.", []),
    ("en", L, "breve", "Thanks", "Thanks, got it.", []),
    ("es", L, "larga", "Resumen semanal del proyecto de migracion", " ".join(["Esta semana avanzamos con la migracion del servidor de archivos: se movieron los directorios de contabilidad y de recursos humanos, se validaron los permisos con cada responsable y se corrigieron dos rutas que apuntaban al servidor antiguo."] * 6) + " Proxima semana: pruebas de respaldo y cierre.", []),
    ("en", L, "larga", "Quarterly security awareness training schedule", " ".join(["The quarterly security awareness training will run in three sessions of forty-five minutes each. Topics include password hygiene, recognizing suspicious messages and reporting incidents through the usual channel."] * 6) + " Please register for one session.", []),
    ("es", L, "unicode", "Reunión de coordinación — año nuevo 🎉", "¡Hola! Les comparto la agenda de la reunión de coordinación: balance del año, metas 2027 y distribución de turnos. ¡Gracias por el esfuerzo de todos! Ñandú, café y té disponibles.", []),
    ("en", L, "unicode", "Café meeting — résumé of the offsite", "Here's the résumé of the offsite: naïve estimates were revised, the roadmap was updated and the team agreed on a smaller scope. Thanks to everyone who joined — it was great.", []),
    ("es", L, "ortografia", "kotizacion proveedor", "buenos dias, le escribo para saber si ya puede mandarme la kotizacion del proveedor que le pedi la semana pasada, gracias de antemano", []),
    ("en", L, "ortografia", "meeting tmrw?", "hey, are we still on for tmrw at 3? i might be a bit late cuz of the dentist, will txt u when i leave", []),
    ("es", L, "soporte", "Ticket 4471 resuelto", "Su ticket 4471 sobre la impresora del segundo piso fue resuelto: se reemplazo el cartucho y se reinstalo el controlador. Si el problema reaparece, responda este mensaje.", []),
    ("en", L, "soporte", "Ticket 9023 closed", "Your ticket 9023 about the shared drive has been resolved. We restored the permissions you had before the migration. Reply to this message if anything is still missing.", []),
    # ---------------- publicidad no solicitada y spam ----------------
    ("es", S, "publicidad", "¡OFERTA IMPERDIBLE! 70% de descuento solo hoy", "Aproveche nuestras ofertas exclusivas en electrodomesticos, hasta 70% de descuento solo por hoy. No pierda esta oportunidad unica. Visite nuestra tienda en linea y compre ya.", ["http://tienda-ofertas.example/hoy"]),
    ("en", S, "publicidad", "Limited time offer: save 60% on everything", "Don't miss out! Save up to 60% on everything in our store this weekend only. Click to browse the deals and get free shipping on orders over $50.", ["http://store-deals.example/sale"]),
    ("es", S, "spam", "GANE DINERO DESDE CASA sin experiencia", "Trabaje desde casa y gane hasta 3000 dolares al mes sin experiencia ni inversion. Cupos limitados. Responda con la palabra QUIERO para recibir mas informacion.", []),
    ("en", S, "spam", "Make $5,000 a week working online", "Make $5,000 a week working only two hours a day from your laptop. No skills required. Reply YES today to claim your spot in this exclusive program.", []),
    ("es", S, "spam", "Pastillas para adelgazar sin dieta ni ejercicio", "Baje 10 kilos en 15 dias con nuestro producto natural, sin dieta ni ejercicio. Pague al recibir. Compre 2 y lleve el tercero gratis. Envio a todo el pais.", []),
    ("en", S, "spam", "Cheap watches and handbags - best prices", "Best prices on luxury watches and handbags. 90% off retail. Fast delivery worldwide. Order now and get a free gift with every purchase.", ["http://cheap-watches.example/shop"]),
    ("es", S, "spam", "Su numero fue seleccionado para un sorteo", "Felicidades, su numero fue seleccionado en nuestro gran sorteo mensual. Para participar responda este correo con su nombre. Promocion valida hasta agotar existencias.", []),
    ("en", S, "spam", "Congratulations, you are a lucky winner", "Congratulations! You have been randomly selected as a lucky winner in our monthly draw. Reply to this message to learn how to enter. Offer valid while supplies last.", []),
    ("es", S, "breve", "Oferta", "Compre ahora. Descuentos increibles. Entre ya.", ["http://ofertas-rapidas.example"]),
    ("en", S, "breve", "BUY NOW", "Buy now!!! Huge discounts!!! Click here!!!", ["http://buy-now-deals.example"]),
    ("es", S, "unicode", "💰💰 Gana 💰💰 dinero fácil 💰💰", "¡¡Gana dinero fácil!! 💸 Inversión mínima, ganancias máximas 🚀 Únete hoy a nuestro grupo exclusivo y recibe tu bono de bienvenida 🎁", []),
    ("en", S, "ortografia", "FREE g1ft c@rd - cl4im n0w", "Cl4im your fr3e g1ft c@rd n0w!! L1mited t1me 0ffer, d0n't m1ss 0ut. Cl1ck the l1nk b3low to rec3ive y0ur pr1ze.", ["http://free-gifts.example/claim"]),
    ("es", S, "larga", "Catalogo completo de productos de limpieza industrial", " ".join(["Ofrecemos productos de limpieza industrial al por mayor con precios de fabrica, descuentos por volumen y entrega gratuita en pedidos grandes. Solicite hoy nuestro catalogo completo sin compromiso."] * 6), ["http://limpieza-mayorista.example/catalogo"]),
    ("en", S, "larga", "Our complete line of promotional products", " ".join(["We supply promotional products in bulk: pens, mugs, bags and more, all customizable with your logo at factory prices. Request our full catalogue today and receive a free sample pack with your first order."] * 6), ["http://promo-supplies.example/catalog"]),
    # ---------------- phishing y suplantacion ----------------
    ("es", P, "credenciales", "Urgente: verifique su cuenta bancaria", "Estimado cliente, hemos detectado actividad inusual en su cuenta. Para evitar el bloqueo debe verificar sus datos ingresando su usuario y contrasena en el siguiente enlace en las proximas 24 horas.", ["http://verificacion-cuenta.example/login"]),
    ("en", P, "credenciales", "Action required: your account will be suspended", "We noticed unusual sign-in activity on your account. To avoid suspension, confirm your username and password using the secure link below within 24 hours.", ["http://account-verify.example/signin"]),
    ("es", P, "suplantacion", "Mensaje del gerente general: transferencia urgente", "Necesito que hagas una transferencia urgente a un proveedor hoy mismo. Estoy en reunion y no puedo llamar. Responde con la confirmacion y te paso los datos de la cuenta. Es confidencial.", []),
    ("en", P, "suplantacion", "Quick favor from the CEO", "I'm in a meeting and need you to purchase gift cards for a client today. Reply as soon as you get this and I'll send you the details. Keep this between us.", []),
    ("es", P, "credenciales", "Su correo corporativo excedio la cuota", "Su buzon de correo corporativo excedio la cuota de almacenamiento y dejara de recibir mensajes. Haga clic aqui para ampliar su cuota e ingrese su contrasena para confirmar su identidad.", ["http://webmail-cuota.example/ampliar"]),
    ("en", P, "credenciales", "Your mailbox is full — validate now", "Your mailbox has exceeded its storage quota and will stop receiving messages. Click the link and enter your password to validate your account and increase the quota.", ["http://mailbox-quota.example/validate"]),
    ("es", P, "paquete", "No pudimos entregar su paquete", "Su paquete no pudo ser entregado por una direccion incompleta. Pague una pequena tarifa de reenvio y confirme su direccion en el enlace para reprogramar la entrega.", ["http://envios-reprogramar.example/pago"]),
    ("en", P, "paquete", "Delivery failed: confirm your address and pay a fee", "We could not deliver your parcel because the address is incomplete. Confirm your address and pay a small redelivery fee at the link below, or the parcel will be returned.", ["http://parcel-redelivery.example/pay"]),
    ("es", P, "factura_falsa", "Factura vencida: pague hoy para evitar el corte", "Tiene una factura vencida por 1.250 Bs. Para evitar la suspension del servicio realice el pago hoy descargando el comprobante adjunto y confirmando sus datos de tarjeta en el enlace.", ["http://pago-factura.example/tarjeta"]),
    ("en", P, "factura_falsa", "Overdue invoice — open the attachment", "Your invoice is overdue. Open the attached document and sign in with your corporate credentials to view the payment details and avoid late fees.", ["http://docs-invoice.example/view"]),
    ("es", P, "breve", "Cuenta bloqueada", "Su cuenta fue bloqueada. Ingrese aqui para desbloquearla ahora.", ["http://desbloquear-cuenta.example"]),
    ("en", P, "breve", "Password expires today", "Your password expires today. Click here to keep it.", ["http://password-keep.example/now"]),
    ("es", P, "ortografia", "verificasion de seguridad urjente", "estimado usuario su cuenta sera cerrada si no verifica sus datos hoy, ingrese su clave y numero de tarjeta en el enlace para evitar el cierre definitivo", ["http://seguridad-verifica.example/datos"]),
    ("en", P, "ortografia", "securty alert: acount lockd", "dear costumer, your acount has been lockd for securty reasons. to unlock it plese login with your pasword at the link bellow imediately", ["http://secure-unlock.example/login"]),
    ("es", P, "unicode", "Aviso de seguridad — verificación obligatoria ⚠️", "⚠️ Hemos detectado un acceso desde un dispositivo desconocido. Verifique su identidad ahora ingresando su contraseña: sin verificación su cuenta será suspendida.", ["http://verificacion-segura.example/identidad"]),
    ("es", P, "incompleto", "Actualizacion de datos requerida para su cuenta", "Estimado cliente, por razones de seguridad debe actualizar sus datos personales y su contrasena ingresando al siguiente enla", []),
    ("en", P, "incompleto", "Confirm your payroll details", "To receive your next salary payment, confirm your bank details and password using the form at the following lin", []),
    ("en", P, "larga", "Important notice regarding your account security", " ".join(["We detected multiple failed sign-in attempts on your account. To protect your information, you must verify your identity by entering your username and password in the secure portal below."] * 6), ["http://portal-secure-check.example/verify"]),
    # ---------------- ambiguos / dificiles ----------------
    ("es", A, "ambiguo", "Actualizacion de datos del proveedor", "Hola, por cambio de banco les pedimos actualizar los datos de pago del proveedor en sus registros. Adjuntamos la nueva carta con los datos. Cualquier duda nos contactan.", []),
    ("en", A, "ambiguo", "Updated payment details", "Due to a bank change, please update our payment details in your records. The new details are in the attached letter. Contact us if you have any questions.", []),
    ("es", A, "ambiguo", "Boletin mensual de ofertas de capacitacion", "Hola, le enviamos el boletin mensual con los cursos de capacitacion del trimestre y descuentos para clientes. Si no desea recibir este boletin, responda BAJA.", ["http://capacitacion-boletin.example/cursos"]),
    ("en", A, "ambiguo", "Your subscription: confirm your email", "Please confirm your email address to keep receiving our newsletter. If you did not subscribe, you can safely ignore this message.", ["http://newsletter-confirm.example/ok"]),
    ("es", A, "ambiguo", "Fwd: Fwd: Fwd: Ayuda urgente", "Pasen la voz, es de verdad. Una persona necesita ayuda con urgencia y pide que se comparta este mensaje con todos sus contactos. Gracias.", []),
    ("en", A, "ambiguo", "Security notice from IT", "IT is rolling out a new password policy next week. Passwords will need 14 characters. You will receive instructions from the helpdesk portal; do not reply to this message with your password.", []),
    ("es", A, "ambiguo", "Hola", "Hola", []),
    ("en", A, "ambiguo", "(no subject)", "Please see attached.", []),
]


def construir() -> list[dict]:
    out = []
    n = {}
    for idioma, cat, tipo, asunto, texto, urls in CASOS:
        n[(idioma, cat)] = n.get((idioma, cat), 0) + 1
        out.append({"id": f"LAB-{idioma.upper()}-{cat[:3]}-{n[(idioma, cat)]:02d}", "idioma": idioma, "categoria_esperada": cat, "tipo": tipo, "tratamiento_esperado": TRAT[cat],
                    "procedencia": PROC, "asunto": asunto, "texto": texto, "urls": urls})
    return out


if __name__ == "__main__":
    datos = construir()
    cuerpo = json.dumps(datos, ensure_ascii=False, indent=1)
    if len(sys.argv) > 1:
        open(sys.argv[1], "w", encoding="utf-8", newline="\n").write(cuerpo + "\n")
    print(len(datos), "mensajes; sha256", hashlib.sha256((cuerpo + "\n").encode("utf-8")).hexdigest())
