"""Semilla SINTETICA del dataset propio de correo (LEGITIMO / SPAM / PHISHING), en espanol e ingles, escrita por el autor del proyecto.
NO es dato real ni esta revisada por personas: cada fila lleva tipo_ejemplo=SINTETICO y procedencia con ETIQUETA_DEL_AUTOR. Sirve para demostrar y
probar el pipeline reproducible (python -m incidesec_ia.experimento) y como punto de partida de ejemplos; NO permite afirmar eficacia ni validar un modelo.
Cada clase tiene ambos idiomas para que el idioma no prediga la clase. Los enlaces usan el TLD reservado .invalid y no se abren.
Uso (desde ia/):  python datos/propio/generar_semilla_sintetica.py <carpeta_salida>      -> dataset_propio_sintetico.csv + manifiesto"""
import csv
import hashlib
import json
import sys
from pathlib import Path

ES = {
    "LEGITIMO": [
        "Buenos dias, le confirmo que el pedido de 40 cajas de papel bond sale manana a las 8:00. Adjunto la nota de entrega. Saludos, Rosa.",
        "Estimado cliente, adjuntamos la factura de octubre por el servicio de mantenimiento de equipos. Cualquier consulta quedamos atentos.",
        "Hola equipo, la reunion de coordinacion se traslada al jueves a las 15:00 en la sala 2. Por favor confirmen asistencia.",
        "Don Carlos, le envio la cotizacion de las dos vitrinas que me pidio, con entrega en 10 dias habiles. Quedo a su disposicion.",
        "Recordatorio: el pago del alquiler del local vence el dia 5. Puede depositar en la cuenta indicada en el contrato.",
        "Le informamos que su solicitud de vacaciones del 2 al 13 de diciembre fue aprobada. Que descanse.",
        "Adjunto el acta de la reunion de ayer. Revisen los puntos pendientes y respondan hasta el viernes.",
        "Buenas tardes, quisiera consultar el plazo de entrega del repuesto que cotizamos la semana pasada. Gracias.",
        "Estimados socios, la asamblea ordinaria sera el sabado a las 10:00. El orden del dia esta en el documento adjunto.",
        "Confirmo la recepcion de su pago de Bs 1.250 por la mensualidad de noviembre. Se emitira el recibo manana.",
        "Hola, soy del taller. Su vehiculo ya esta listo; puede recogerlo hasta las 18:00 o manana por la manana.",
        "Le escribo para coordinar la visita tecnica a su oficina el martes. Necesitamos acceso a la sala de servidores.",
        "Se adjunta el reporte de inventario del almacen al cierre de semana. Hay tres productos bajo el minimo.",
        "Gracias por su compra. Su pedido 4581 fue despachado y llegara en 2 a 3 dias habiles.",
        "Estimada Maria, el contrato revisado esta adjunto. Cambiamos la clausula quinta como conversamos. Saludos.",
        "Aviso de cambio de horario: la clinica atendera de 8:00 a 14:00 el lunes por feriado local.",
        "ok, gracias",
        "Reenvio la lista de precios actualizada. Los descuentos por volumen estan en la hoja dos.",
        "Buen dia. Necesito la factura a nombre de la empresa para el pedido del lunes. Mi NIT esta en el correo anterior.",
        "Les recordamos que la capacitacion de seguridad informatica es obligatoria para todo el personal esta semana.",
    ],
    "SPAM": [
        "GANA DINERO RAPIDO!!! Trabaja desde casa y gana 1000 dolares por semana sin experiencia. Inscribete gratis hoy mismo.",
        "Felicidades, has sido seleccionado para recibir un premio de 5000 dolares. Haz clic aqui para reclamarlo ahora, oferta limitada.",
        "Compra pastillas baratas sin receta, envio gratis a todo el pais. Solo hoy 80% de descuento. No pierdas esta oportunidad.",
        "Prestamos inmediatos sin garantia y sin buro. Aprobacion en 5 minutos. Llama ya, cupos limitados.",
        "Casino en linea: registrate y recibe un bono de bienvenida de 1000 dolares. Juega gratis ahora.",
        "Baja 10 kilos en una semana con nuestra pastilla milagrosa. Compra 2 y lleva 3 gratis, solo por hoy.",
        "Aumenta tus seguidores y ventas con nuestro paquete de marketing. 70% de descuento solo esta semana, escribenos ya.",
        "Oferta exclusiva!!! Relojes de lujo al mejor precio. Compra ahora y recibe un regalo sorpresa. No te lo pierdas.",
        "Invierte en criptomonedas y duplica tu dinero en 7 dias. Ganancias aseguradas, sin riesgo. Unete hoy.",
        "Urgente: ultima oportunidad para obtener tu tarjeta sin costo. Haz clic y solicitala en un minuto, aprobacion garantizada.",
        "Vendemos bases de datos de correos de empresas de Bolivia, 100000 contactos por solo 50 dolares. Escribenos.",
        "Mejora tu vida sexual con nuestro producto natural. Resultados garantizados o te devolvemos el dinero. Compra aqui.",
        "Gana un viaje todo pagado participando en nuestro sorteo gratis. Solo debes dar tus datos y compartir este mensaje.",
        "Abre tu tienda en linea hoy y vende sin limites. Primer mes gratis, hosting regalado, oferta termina manana.",
        "Cursos para ser rico: aprende el secreto de los millonarios por 9 dolares. Cupos casi agotados, compra ya.",
        "Descuento del 90% en zapatillas de marca, solo 24 horas. Haz clic en el enlace y llevate tu par.",
        "Tu empresa merece mas clientes: enviamos 50000 correos publicitarios por solo 20 dolares. Pide tu cotizacion.",
        "Haz dinero con tu telefono: descarga la aplicacion y gana por cada anuncio que veas. Registrate gratis.",
        "Oferta de ultimo minuto en seguros de vida, cotiza gratis y ahorra hasta 60%. Llama ahora al numero indicado.",
        "Super promocion: dos por uno en toda la tienda, solo hoy. Corre antes de que se agote!!!",
    ],
    "PHISHING": [
        "Estimado cliente, detectamos actividad inusual en su cuenta. Verifique su usuario y contrasena en http://banco-seguro.invalid/verificar o sera bloqueada hoy.",
        "Impuestos Nacionales: su NIT presenta una observacion. Regularice ahora ingresando sus credenciales en http://sin-regulariza.invalid antes de 24 horas.",
        "Su paquete esta retenido en aduana. Pague una tasa de 3 dolares en http://envios-bolivia.invalid/pago para liberarlo o sera devuelto.",
        "Su buzon de correo esta lleno y su contrasena vence hoy. Inicie sesion aqui http://webmail-soporte.invalid para mantener su cuenta activa.",
        "Alerta de seguridad: se intento acceder a su tarjeta. Confirme su numero de tarjeta y clave en http://tarjeta-alerta.invalid inmediatamente.",
        "Atencion: su linea sera suspendida por falta de pago. Actualice su metodo de pago en http://recarga-linea.invalid ahora mismo.",
        "Hemos bloqueado su cuenta de banca por internet por motivos de seguridad. Para desbloquearla ingrese su clave en http://banca-web.invalid/desbloqueo.",
        "Factura pendiente: abra el archivo adjunto y habilite el contenido para ver el detalle del cobro. Responda hoy para evitar mora.",
        "Soporte tecnico: su equipo tiene un virus. Llame al numero indicado y entregue el codigo que recibira por mensaje para solucionarlo.",
        "Su cuenta de empresa sera cerrada. Verifique su identidad subiendo una foto de su carnet en http://verifica-cuenta.invalid hoy.",
        "Aviso del gerente: necesito que hagas una transferencia urgente a esta cuenta para un proveedor. No llames, estoy en reunion. Confirma cuando la hagas.",
        "Premio de lealtad: confirme su identidad con su usuario y clave de banca en http://premio-cliente.invalid para recibir su bono.",
        "Se cambio la clave de su correo corporativo. Si no fue usted, restablezcala ya en http://correo-corporativo.invalid/restablecer.",
        "Notificacion de multa de transito: pague en http://multas-pago.invalid en las proximas 48 horas para evitar recargos.",
        "Estimado usuario, su certificado de firma digital vence hoy. Renueve ingresando sus datos en http://firma-digital.invalid.",
        "Pago rechazado: su suscripcion no se pudo renovar. Actualice los datos de su tarjeta en http://suscripcion-pago.invalid hoy.",
        "Se ha detectado un inicio de sesion desde otro pais. Confirme que fue usted entrando a http://acceso-seguro.invalid con su contrasena.",
        "Su billetera digital esta limitada. Para restablecerla verifique su numero de cuenta y PIN en http://billetera-segura.invalid.",
        "Oferta de empleo: envienos copia de su carnet y datos de su cuenta bancaria para el deposito de su primer sueldo.",
        "Urgente: orden de pago adjunta, abra el documento con la clave que le enviamos por otro medio y confirme sus credenciales.",
    ],
}
EN = {
    "LEGITIMO": [
        "Hi team, the quarterly inventory review is moved to Thursday at 10am in room 2. Please bring your notes.",
        "Attached is the invoice for October maintenance services. Let me know if you have any questions.",
        "Good morning, please find the signed contract attached. We changed clause five as discussed. Regards, Anna.",
        "Reminder: the supplier meeting is tomorrow at 3pm. The agenda is in the shared folder.",
        "Thanks for your order. It shipped today and should arrive in two to three business days.",
        "Could you send me the updated price list? I need it before our call on Friday.",
        "The warehouse report for this week is attached. Three items are below the minimum stock level.",
        "Your vacation request for December 2 to 13 was approved. Enjoy the time off.",
        "Please confirm your attendance at the safety training. It is mandatory for all staff this week.",
        "Thanks, got it.",
    ],
    "SPAM": [
        "Congratulations!!! You have been selected to WIN a FREE cruise. Click now, limited time offer.",
        "Buy cheap prescription pills without a prescription. Free shipping, best price guaranteed, order now.",
        "Earn 1000 dollars a week working from home, no experience needed. Sign up free today, limited spots.",
        "Make money fast with this secret method. Double your investment in seven days, guaranteed. Join now!",
        "Get a loan with no credit check, approved in five minutes. Call now, offer ends today.",
        "Luxury watches at 90 percent off, today only. Click the link and claim your gift.",
        "Grow your business: we will send 50000 promotional emails for only 20 dollars. Order today.",
        "You won a free vacation! Just share this message and give us your details to claim it.",
        "Lose 10 pounds in a week with our miracle pill. Buy two and get three free.",
        "Online casino welcome bonus of 1000 dollars. Register now and play for free.",
    ],
    "PHISHING": [
        "Dear customer, we detected unusual activity. Verify your username and password at http://secure-bank.invalid/verify or your account will be locked.",
        "Your package is held at customs. Pay a 3 dollar fee at http://parcel-pay.invalid to release it or it will be returned.",
        "Your mailbox is full and your password expires today. Log in at http://webmail-help.invalid to keep your account active.",
        "Security alert: someone tried to access your card. Confirm your card number and PIN at http://card-alert.invalid immediately.",
        "Your account will be closed. Verify your identity by uploading your ID at http://verify-account.invalid today.",
        "Payment declined: your subscription could not be renewed. Update your card details at http://subscription-pay.invalid now.",
        "A sign-in from another country was detected. Confirm it was you at http://safe-login.invalid with your password.",
        "Your digital wallet is limited. Restore it by verifying your account number and PIN at http://wallet-safe.invalid.",
        "Invoice attached: open the file and enable content to see the charge details. Reply today to avoid late fees.",
        "Urgent request from the CEO: wire funds to this supplier account today. Do not call, I am in a meeting. Confirm once done.",
    ],
}
COLUMNAS = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]

if __name__ == "__main__":
    salida = Path(sys.argv[1])
    salida.mkdir(parents=True, exist_ok=True)
    filas = []
    for idioma, banco in (("es", ES), ("en", EN)):
        for clase, textos in banco.items():
            for n, t in enumerate(textos, 1):
                i = f"PROPIO-SINT-{idioma.upper()}-{clase[:3]}-{n:02d}"
                filas.append({"id_ejemplo": i, "texto": t, "etiqueta": clase, "fuente": "CORREO", "tipo_ejemplo": "SINTETICO",
                              "procedencia": f"ETIQUETA_DEL_AUTOR; sintetico; idioma={idioma}; generar_semilla_sintetica.py v1",
                              "grupo_escenario": i, "estado": "CATEGORIA_CONOCIDA", "corpus": "E"})
    ruta = salida / "dataset_propio_sintetico.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=COLUMNAS)
        w.writeheader()
        w.writerows(filas)
    sha = hashlib.sha256(ruta.read_bytes()).hexdigest()
    cuenta = {}
    for f in filas:
        cuenta[f"{f['etiqueta']}|{f['procedencia'].split('idioma=')[1][:2]}"] = cuenta.get(f"{f['etiqueta']}|{f['procedencia'].split('idioma=')[1][:2]}", 0) + 1
    (salida / "manifiesto_dataset_propio_sintetico.json").write_text(json.dumps(
        {"archivo": ruta.name, "sha256": sha, "filas": len(filas), "por_clase_idioma": cuenta, "tipo_ejemplo": "SINTETICO",
         "etiquetas": "del autor (no humanas independientes)", "uso": "demostrar el pipeline; NO validar eficacia"}, ensure_ascii=False, indent=1), encoding="utf-8")
    print(ruta, sha, len(filas), cuenta)
