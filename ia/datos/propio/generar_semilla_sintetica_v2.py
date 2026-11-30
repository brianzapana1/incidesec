"""Semilla SINTETICA v2 (LEGITIMO / SPAM / PHISHING, espanol e ingles) por plantillas con huecos, para probar si ejemplos diversos de dominios poco cubiertos (facturas,
renovaciones, soporte, mensajes breves, comercial legitimo, urgencia legitima, publicidad no solicitada, suplantacion) ayudan al clasificador.

  python datos/propio/generar_semilla_sintetica_v2.py <carpeta_salida>      -> dataset_sintetico_v2.csv + manifiesto_sintetico_v2.json

NO es dato real ni esta revisado por personas: tipo_ejemplo=SINTETICO y procedencia con ETIQUETA_DEL_AUTOR. REGLAS DE USO: solo para ENTRENAR (nunca en val ni test: la evaluacion se hace con
mensajes reales); no se presenta como dato independiente; no sustituye la revision humana. Los textos son plantillas combinatorias: un modelo puede memorizar la plantilla, por eso cada
experimento que los use se compara con el mismo experimento sin ellos. Los enlaces usan el TLD reservado .invalid y no se abren. Determinista (semilla fija)."""
from __future__ import annotations

import csv
import hashlib
import itertools
import json
import random
import sys
from pathlib import Path

SEMILLA = 7
ES = {
    "LEGITIMO": [
        "Buenos dias {n}, adjunto la factura {f} por {s}. El pago vence el {d}. Cualquier duda con gusto la aclaramos. Saludos, {p}.",
        "Estimado {n}: su suscripcion a {s} se renueva el {d}. No necesita hacer nada si desea continuar; puede revisar su plan desde su cuenta en nuestro sitio oficial.",
        "Hola {n}, soy {p} de soporte tecnico. Recibimos su solicitud {f} sobre {s}. Le escribo para coordinar una visita el {d}. Confirme el horario que le conviene.",
        "URGENTE: la reunion de {s} se adelanta al {d} a las 8:00. Por favor confirmen asistencia a la brevedad. {p}",
        "{n}, te recuerdo que el {d} vence el plazo para entregar el informe de {s}. Si necesitas mas tiempo avisame hoy.",
        "Le informamos que su pedido {f} de {s} fue despachado y llegara el {d}. Gracias por su compra, {p}.",
        "Gracias por contactarnos, {n}. Hemos registrado su consulta {f}. Un asesor le respondera antes del {d}.",
        "Buen dia {n}. Necesito la cotizacion de {s} para el {d}. Quedo atento. {p}",
        "{n}: confirmo recepcion de su pago correspondiente a {s}. El recibo {f} se emitira el {d}.",
        "ok, gracias {n}",
        "Recibido, lo reviso y te respondo el {d}.",
        "Aviso del area administrativa: el {d} se realizara el mantenimiento programado de {s}. Guarde su trabajo antes de esa hora. {p}",
    ],
    "SPAM": [
        "OFERTA IMPERDIBLE!!! {s} con {x}% de descuento solo hasta el {d}. Compra ahora en http://ofertas-{f}.invalid y recibe envio gratis. No respondas a este mensaje.",
        "Felicidades {n}, ganaste un bono de {x} dolares. Reclamalo hoy en http://premio-{f}.invalid. Oferta limitada, no pierdas esta oportunidad.",
        "Gana dinero desde casa con {s}: {x} dolares por semana sin experiencia. Inscribete gratis ya. Cupos limitados hasta el {d}.",
        "Baja de peso rapido con {s}. Resultados garantizados en {x} dias. Pide el tuyo hoy mismo y paga al recibir.",
        "Prestamos inmediatos de hasta {x} mil sin garantia, aprobacion en minutos. Llama ya. Para no recibir mas mensajes responda BAJA.",
        "Liquidacion total de {s}: hasta {x}% de descuento. Visita nuestra tienda en linea http://tienda-{f}.invalid. Solo por tiempo limitado.",
        "{n}, aumenta tus ventas con {s}. Te enviamos {x} clientes potenciales esta semana. Agenda tu demostracion gratis.",
    ],
    "PHISHING": [
        "Estimado {n}, detectamos un acceso inusual a su cuenta. Para evitar el bloqueo verifique sus datos en http://seguridad-{f}.invalid/ingresar antes del {d} e ingrese su usuario y contrasena.",
        "Aviso: su {s} vence hoy. Actualice su informacion de pago en http://pagos-{f}.invalid y confirme el numero de su tarjeta para no perder el servicio.",
        "Soy {p}, gerente general. Necesito que hagas una transferencia urgente de {x} mil a la cuenta que te envio. Es confidencial, no llames, responde solo por este correo.",
        "Soporte tecnico: hemos detectado un virus en su equipo. Descargue la herramienta de limpieza desde http://soporte-{f}.invalid y ejecutela con permisos de administrador. Ticket {f}.",
        "Su factura {f} de {s} esta pendiente. Abra el archivo adjunto o ingrese a http://factura-{f}.invalid para ver el detalle y confirmar con su clave del banco.",
        "{n}, su cuenta sera suspendida el {d} por falta de verificacion. Confirme su identidad con su numero de documento y codigo de seguridad aqui: http://verifica-{f}.invalid",
        "Notificacion de {s}: tiene un reembolso de {x} dolares pendiente. Para recibirlo responda con su numero de cuenta y el codigo que le llego por mensaje.",
    ],
}
EN = {
    "LEGITIMO": [
        "Hello {n}, please find attached invoice {f} for {s}. Payment is due on {d}. Let us know if you have any questions. Regards, {p}.",
        "Dear {n}, your subscription to {s} renews on {d}. No action is needed if you want to continue; you can review your plan from your account on our official site.",
        "Hi {n}, this is {p} from technical support. We received your request {f} about {s}. I am writing to schedule a visit on {d}. Please confirm a time.",
        "URGENT: the {s} meeting has been moved to {d} at 8:00 am. Please confirm attendance as soon as possible. {p}",
        "{n}, a reminder that the report on {s} is due on {d}. If you need more time let me know today.",
        "Your order {f} for {s} has shipped and will arrive on {d}. Thank you for your purchase, {p}.",
        "Thanks for contacting us, {n}. We have logged your inquiry {f}. An advisor will reply before {d}.",
        "Good morning {n}. I need the quote for {s} by {d}. Thanks. {p}",
        "{n}: payment received for {s}. Receipt {f} will be issued on {d}.",
        "ok thanks {n}",
        "Got it, I will review it and reply on {d}.",
        "Notice from administration: scheduled maintenance of {s} will take place on {d}. Please save your work beforehand. {p}",
    ],
    "SPAM": [
        "AMAZING DEAL!!! {s} with {x}% off until {d} only. Buy now at http://deals-{f}.invalid and get free shipping. Do not reply to this message.",
        "Congratulations {n}, you won a ${x} bonus. Claim it today at http://prize-{f}.invalid. Limited offer, do not miss it.",
        "Make money from home with {s}: ${x} a week, no experience. Sign up free now. Limited spots until {d}.",
        "Lose weight fast with {s}. Guaranteed results in {x} days. Order yours today and pay on delivery.",
        "Instant loans up to ${x}k, no collateral, approval in minutes. Call now. Reply STOP to unsubscribe.",
        "Clearance sale on {s}: up to {x}% off. Visit our online store http://shop-{f}.invalid. Limited time only.",
        "{n}, grow your sales with {s}. We will send you {x} leads this week. Book your free demo.",
    ],
    "PHISHING": [
        "Dear {n}, we detected unusual access to your account. To avoid suspension verify your details at http://security-{f}.invalid/login before {d} and enter your username and password.",
        "Notice: your {s} expires today. Update your payment information at http://billing-{f}.invalid and confirm your card number to keep the service.",
        "This is {p}, the CEO. I need you to make an urgent transfer of ${x}k to the account I am sending. It is confidential, do not call, reply only to this email.",
        "Tech support: we detected a virus on your computer. Download the cleaning tool from http://support-{f}.invalid and run it as administrator. Ticket {f}.",
        "Your invoice {f} for {s} is pending. Open the attachment or visit http://invoice-{f}.invalid to see the details and confirm with your bank password.",
        "{n}, your account will be suspended on {d} due to missing verification. Confirm your identity with your ID number and security code here: http://verify-{f}.invalid",
        "{s} notification: you have a ${x} refund pending. To receive it reply with your account number and the code you received by text message.",
    ],
}
NOMBRES_ES = ["Carlos", "Maria", "Don Luis", "Estimada Rosa", "Ana", "Jorge", "Patricia", "Mario"]
NOMBRES_EN = ["John", "Maria", "Mr. Smith", "Anna", "David", "Laura", "Peter", "Susan"]
ASUNTOS_ES = ["mantenimiento de equipos", "servicio de internet", "licencias de oficina", "pedido de papeleria", "capacitacion del personal", "cuenta bancaria", "seguro del local", "plataforma de facturacion"]
ASUNTOS_EN = ["equipment maintenance", "internet service", "office licenses", "stationery order", "staff training", "bank account", "store insurance", "billing platform"]
FECHAS_ES = ["lunes 4", "miercoles 13", "viernes 22", "15 de diciembre", "fin de mes", "manana"]
FECHAS_EN = ["Monday the 4th", "Wednesday the 13th", "Friday the 22nd", "December 15", "end of the month", "tomorrow"]
FIRMAS = ["Rosa", "Pedro", "Lucia", "Andres", "Marta"]


def generar(n_por_plantilla: int = 8) -> list[dict]:
    rng = random.Random(SEMILLA)
    filas, vistos = [], set()
    for idioma, banco, nombres, asuntos, fechas in (("es", ES, NOMBRES_ES, ASUNTOS_ES, FECHAS_ES), ("en", EN, NOMBRES_EN, ASUNTOS_EN, FECHAS_EN)):
        for clase, plantillas in banco.items():
            for t, plantilla in enumerate(plantillas):
                combos = list(itertools.product(nombres, asuntos, fechas))
                rng.shuffle(combos)
                hechos = 0
                for n, s, d in combos:
                    texto = plantilla.format(n=n, s=s, d=d, f=f"{rng.randint(1000, 99999)}", p=rng.choice(FIRMAS), x=rng.choice([20, 30, 50, 70, 100, 250, 500]))
                    if texto in vistos:
                        continue
                    vistos.add(texto)
                    filas.append({"id_ejemplo": f"S2{len(filas) + 1:05d}", "texto": texto, "etiqueta": clase, "fuente": "CORREO", "tipo_ejemplo": "SINTETICO",
                                  "procedencia": f"SINTETICO_V2_NO_REAL; ETIQUETA_DEL_AUTOR; plantilla={idioma}-{clase}-{t}; idioma={idioma}; origen=SINTETICO_V2",
                                  "grupo_escenario": f"SINTETICO_V2:{idioma}-{clase}-{t}", "estado": "CATEGORIA_CONOCIDA", "corpus": "A"})
                    hechos += 1
                    if hechos >= n_por_plantilla:
                        break
    return filas


def main(argv=None) -> int:
    salida = Path((argv or sys.argv[1:])[0])
    salida.mkdir(parents=True, exist_ok=True)
    filas = generar()
    ruta = salida / "dataset_sintetico_v2.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=list(filas[0]))
        w.writeheader()
        w.writerows(filas)
    cuenta: dict[str, int] = {}
    for f in filas:
        k = f"{f['etiqueta']}|{'es' if 'idioma=es' in f['procedencia'] else 'en'}"
        cuenta[k] = cuenta.get(k, 0) + 1
    man = {"archivo": ruta.name, "sha256": hashlib.sha256(ruta.read_bytes()).hexdigest(), "mensajes": len(filas), "por_clase_idioma": cuenta, "semilla": SEMILLA,
           "uso": "SOLO ENTRENAMIENTO; nunca val ni test; no es dato real ni revisado por personas"}
    (salida / "manifiesto_sintetico_v2.json").write_text(json.dumps(man, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(man, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
