"""S111: correo CORTO en espanol (legitimo empresarial/administrativo, spam comercial, phishing simulado benigno) generado con una GRAMATICA de frases, con variacion natural
(saludo/cierre/firma opcionales, sin tildes, minusculas, errores ortograficos leves, informal). Objetivo: romper la correlacion del corpus publico entre «espanol corto» y PHISHING
(mediana de 235 caracteres en PHISHING-es frente a 721 en LEGITIMO-es y solo 245 SPAM-es).
Procedencia: SINTETICO, escrito por el asistente (Claude); NO es correo real ni independiente (un solo autor). Sin enlaces activos (.example), sin marcas ni credenciales reales.
Particion por INTENCION (grupo_escenario): las intenciones de ENTRENAMIENTO y las de RESERVA son distintas y la reserva usa ademas otros saludos y cierres. Semilla 111.
Uso: python generar_corpus_es_s111.py <salida_dir>
"""
import csv
import hashlib
import random
import sys
from pathlib import Path

R = random.Random(111)
N = ["Brian", "Carla", "Marco", "Lucía", "Jorge", "Patricia", "Rodrigo", "Daniela", "Ernesto", "Valeria", "Luis", "Andrea", "Fabián", "Silvia", "Gonzalo", "Mariela", "Ximena", "Raúl", "Paola", "Álvaro"]
AP = ["Zapana", "Quispe", "Mamani", "Flores", "Choque", "Condori", "Salinas", "Vargas", "Rojas", "Camacho", "Aguilar", "Mendoza"]
PER = ["de este mes", "de la semana", "del trimestre", "de octubre", "de noviembre", "del primer semestre", "de ayer", "de la quincena"]
DIA = ["mañana", "el lunes", "el martes", "el jueves", "el viernes", "esta tarde", "hoy", "la próxima semana"]
HORA = ["a las 10:00", "a las 15:00", "a las 9:30", "a las 16:30", "por la mañana", "después del almuerzo"]
CIU = ["La Paz", "El Alto", "Cochabamba", "Santa Cruz", "Sucre", "Oruro", "Tarija", "Potosí"]
MONTO = ["350", "1.200", "2.450", "780", "5.000", "960", "3.150", "12.800"]
PROD = ["relojes", "zapatillas", "celulares", "perfumes", "electrodomésticos", "ropa", "laptops", "juguetes", "muebles", "bicicletas"]
DOM = ["verifica-cuenta.example", "acceso-seguro.example", "soporte-clientes.example", "actualiza-datos.example", "portal-pagos.example", "banca-segura.example"]
SALUDO = ["Buenos días", "Buenas tardes", "Buenas noches", "Hola", "Estimado", "Estimada", "Estimados", "Apreciado", "Buen día", "Muy buenas", "Saludos", "Hola {n}", "Estimado {n}", "Buenas tardes estimado", "Buenos días {n}"]
CIERRE = ["Saludos cordiales", "Muy atentamente", "Atentamente", "Atte.", "Gracias", "Muchas gracias", "Un saludo", "Quedo atento", "Cordialmente", "Saludos", "Que tenga buen día", "Gracias de antemano", "Un abrazo"]
SALUDO_R = ["Estimado señor", "Distinguidos colegas", "Qué tal", "Buen inicio de semana", "Reciba un cordial saludo", "Respetado", "Apreciada {n}"]
CIERRE_R = ["Con aprecio", "Le saluda atentamente", "Sin otro particular", "Reciba mis saludos", "Gracias por su gentileza", "Hasta pronto", "Mis mejores deseos"]
COMPL = ["Estoy atento a cualquier observación.", "Quedo a la espera de sus comentarios.", "Cualquier consulta me avisa.", "Si hay algún cambio me comenta.", "Avíseme si necesita algo más.",
         "Por favor confirme la recepción.", "Quedo atento a su respuesta.", "Gracias por su apoyo.", "Me confirma cuando lo revise.", "Lo vemos en la reunión si le parece."]
COMPL_R = ["Le agradeceré su pronta respuesta.", "Cualquier duda, con gusto la aclaro.", "Espero que le sirva.", "Quedo a su disposición para lo que necesite.", "Le escribo nuevamente si surge algo."]

# intencion -> frases (con huecos {n} {ap} {per} {dia} {hora} {ciu} {monto} {nro})
LEG = {
    "informe_ventas": ["aquí le envío el informe de ventas {per}", "le adjunto el reporte de ventas {per}", "te mando el informe de ventas {per} para tu revisión", "le hago llegar el resumen de ventas {per}"],
    "cotizacion": ["le envío la cotización solicitada por Bs. {monto}", "adjunto la cotización {nro} con los precios actualizados", "le remito el presupuesto para el pedido que conversamos", "necesito una cotización de papelería para la oficina de {ciu}"],
    "factura": ["adjunto la factura {nro} por Bs. {monto}", "le remito la factura correspondiente al servicio {per}", "por favor revise la factura {nro}, hay un monto que no coincide", "ya recibimos su factura y la pagamos {dia}"],
    "comprobante": ["le envío el comprobante de la transferencia de Bs. {monto}", "adjunto el comprobante de pago {nro}", "ya realicé el depósito, le mando el comprobante", "confirmo que recibimos el pago de Bs. {monto}, gracias"],
    "reunion": ["confirmamos la reunión {dia} {hora}", "le recuerdo que tenemos reunión {dia} {hora} en la oficina de {ciu}", "podemos reunirnos {dia} para ver el avance del proyecto", "cambio la reunión para {dia} {hora}, avíseme si le sirve"],
    "coordinacion": ["necesito coordinar la entrega de los documentos {dia}", "le escribo para coordinar la visita a {ciu} {dia}", "quedamos en revisar el cronograma {dia}", "por favor coordine con {n} la agenda de {dia}"],
    "solicitud_info": ["quisiera saber si ya está lista la documentación", "podría enviarme el listado de proveedores", "me puede indicar el estado de mi trámite {nro}", "necesito información sobre los horarios de atención"],
    "documentos": ["le envío los documentos que me pidió", "adjunto el contrato firmado para su archivo", "le mando la planilla de asistencia {per}", "adjunto las copias solicitadas, cualquier cosa me avisa"],
    "pedido": ["su pedido {nro} ya fue despachado y llega {dia}", "le confirmo el pedido de {monto} unidades para {dia}", "el despacho a {ciu} sale {dia}, le aviso cuando llegue", "recibimos su orden de compra {nro}"],
    "agradecimiento": ["muchas gracias por su ayuda con el trámite", "le agradezco la atención brindada ayer", "gracias por enviarme la información tan rápido", "quería agradecerle por el apoyo en el proyecto"],
    "seguimiento": ["le escribo para hacer seguimiento a la solicitud {nro}", "cómo va el avance de la tarea que quedamos {dia}?", "todavía no recibimos respuesta sobre el informe, ¿lo pudo revisar?", "le recuerdo la entrega pendiente de {dia}"],
    "inventario": ["adjunto el inventario {per} de la bodega de {ciu}", "faltan {monto} unidades en el inventario, revisemos {dia}", "le mando el control de stock actualizado", "el conteo de almacén quedó listo {dia}"],
    "capacitacion": ["los invito a la capacitación {dia} {hora}", "confirme su asistencia al taller de {dia}", "se suspende el curso de {dia}, avisaremos la nueva fecha", "adjunto el material de la capacitación"],
    "permiso": ["quisiera solicitar permiso para ausentarme {dia}", "le aviso que {dia} no estaré en la oficina", "solicito vacaciones desde {dia} por una semana", "me enfermé y hoy no podré asistir, disculpe"],
}
LEG_R = {
    "minuta": ["adjunto la minuta de la reunión {per}", "le comparto el acta con los acuerdos de ayer", "estas son las conclusiones de la sesión del comité"],
    "obra": ["el avance de la obra en {ciu} va según el cronograma", "le informo que la entrega del material se retrasó hasta {dia}", "adjunto fotos del avance {per}"],
    "contrato": ["le envío el borrador del contrato para su revisión", "revisé la cláusula quinta y propongo un ajuste", "le devuelvo el contrato firmado por nuestra parte"],
    "cierre": ["estamos preparando el cierre contable {per}", "falta la conciliación bancaria para cerrar el mes", "le remito el balance preliminar {per}"],
    "soporte": ["ya quedó resuelto el problema con su computadora", "reinicié el servidor y el sistema funciona con normalidad", "le instalé la actualización que me pidió"],
    "muestras": ["le enviamos las muestras del producto por courier", "las muestras llegarán a {ciu} {dia}", "confirme si recibió las muestras de {nro}"],
    "evento": ["lo invitamos al aniversario de la empresa {dia} {hora}", "se realizará la feria empresarial en {ciu} {dia}", "confirme su participación en el almuerzo de trabajo"],
    "orden_compra": ["adjunto la orden de compra {nro} para su aprobación", "autorizamos la compra de materiales por Bs. {monto}", "necesito la aprobación del gerente para esta orden"],
}
SPM = {
    "descuento": ["¡¡OFERTA IMPERDIBLE!! hasta 80% de descuento en {prod}", "SOLO HOY: {prod} con 70% de descuento, ¡compra ahora!", "¡¡LIQUIDACIÓN TOTAL!! todo a mitad de precio, últimas unidades"],
    "sorteo": ["¡¡FELICITACIONES!! ganaste un premio de Bs. {monto}, reclámalo ahora", "eres el ganador de nuestro sorteo, responde y recibe tu regalo gratis", "has sido seleccionado para un premio exclusivo, ¡no pierdas esta oportunidad!"],
    "prestamo": ["préstamos rápidos hasta Bs. {monto} sin garantía ni trámites", "¿necesitas dinero hoy? crédito aprobado al instante, solicítalo ya", "crédito fácil sin buró, desembolso en 10 minutos"],
    "dinero": ["gana dinero desde casa, hasta Bs. {monto} por semana, sin experiencia", "invierte hoy y duplica tu dinero en 7 días, ganancias garantizadas", "oportunidad única de negocio, cupos limitados, regístrate ya"],
    "salud": ["baja de peso rápido con nuestro producto 100% natural, resultados garantizados", "elimina las arrugas sin cirugía, pide el tuyo con envío gratis", "tratamiento natural aprobado por miles de clientes, ¡compra ya!"],
    "viaje": ["¡paquetes de viaje a {ciu} con 60% de descuento, reserva hoy!", "vacaciones soñadas a precios increíbles, últimos cupos", "tour todo incluido en oferta especial solo esta semana"],
    "redes": ["consigue mil seguidores y likes reales por solo Bs. {monto}", "publicidad masiva a 50.000 correos de Bolivia por Bs. {monto}", "haz crecer tu negocio con nuestras campañas, ¡contrátanos ya!"],
    "mayorista": ["venta por mayor de {prod}, precios de fábrica, catálogo gratis", "somos importadores directos de {prod}, descuentos por volumen, stock limitado", "aproveche nuestras increíbles ofertas en {prod}, no se lo pierda"],
    "cripto": ["invierte en criptomonedas y recibe el doble en una semana", "ganancias aseguradas con nuestro sistema automático, últimos cupos", "hazte millonario con una inversión mínima, responde ahora"],
    "recargas": ["recarga hoy y recibe bono doble de datos, promoción limitada", "regalo especial: minutos y datos gratis para nuevos clientes", "activa tu bono gratis respondiendo este mensaje"],
}
SPM_R = {
    "remate": ["¡REMATE TOTAL de {prod}! todo a mitad de precio, corre que se acaban", "gran venta especial en {ciu}, {prod} desde Bs. {monto}", "liquidamos stock por cierre de temporada, compra ya"],
    "casino": ["regístrate y recibe Bs. {monto} de bono gratis, juega y gana", "gira gratis y gana premios increíbles desde tu celular", "primer depósito con bono del 100%, ¡empieza ya!"],
    "cursos": ["curso online con certificado inmediato, sin exámenes, cupos limitados", "aprende inglés en 30 días garantizado, matricúlate hoy", "diplomado express con título en una semana, ¡inscríbete ahora!"],
    "autos": ["estrena auto sin cuota inicial, financiamiento fácil y rápido", "los mejores precios en autos usados de {ciu}, aprovecha hoy", "feria de autos con regalos exclusivos esta semana"],
    "belleza": ["cremas antiarrugas con 60% de descuento, resultados en una semana", "luce 10 años más joven con nuestro tratamiento exclusivo", "pide tu kit de belleza con envío gratis, stock limitado"],
}
PHI = {
    "cuenta": ["su cuenta será suspendida en 24 horas, verifique sus datos en http://{dom}/verificar", "detectamos actividad inusual, confirme su contraseña en http://{dom}/acceso para evitar el bloqueo", "URGENTE: acción requerida en su cuenta corporativa, ingrese a http://{dom}/cuenta"],
    "banco": ["movimiento sospechoso en su cuenta, verifique su clave y tarjeta en http://{dom}/banco", "su banca en línea será suspendida, actualice sus datos en http://{dom}/clientes", "confirme su identidad en http://{dom}/seguridad o su cuenta será bloqueada"],
    "password": ["su contraseña vence hoy, renuévela en http://{dom}/clave para no perder el acceso", "el administrador le pide actualizar su contraseña ahora: http://{dom}/renovar", "caducidad de su clave de correo, ingrese a http://{dom}/correo"],
    "paquete": ["su paquete {nro} está retenido, pague Bs. {monto} en http://{dom}/envio para liberarlo", "no pudimos entregar su envío, confirme su dirección y pague la tasa en http://{dom}/rastreo", "cargo aduanero pendiente, ingrese sus datos de tarjeta en http://{dom}/aduana"],
    "factura": ["tiene una factura impaga por Bs. {monto}, pague hoy en http://{dom}/factura", "último aviso de pago, su deuda será enviada a cobranza: http://{dom}/pagar", "deuda pendiente, regularice su situación en http://{dom}/deuda"],
    "impuestos": ["deuda tributaria pendiente, regularice con su usuario y clave fiscal en http://{dom}/impuestos", "aviso de Impuestos: su NIT será bloqueado, ingrese a http://{dom}/declaracion", "tiene observaciones en su declaración, confirme sus credenciales en http://{dom}/nit"],
    "buzon": ["su buzón está lleno, amplíe su espacio ingresando su contraseña en http://{dom}/buzon", "su cuenta de correo será desactivada por falta de espacio, confirme en http://{dom}/almacenamiento", "actualización obligatoria del buzón: http://{dom}/actualizar"],
    "acceso": ["inicio de sesión inusual desde un dispositivo desconocido, verifique en http://{dom}/seguridad", "alguien intentó acceder a su cuenta, confirme su identidad en http://{dom}/verificar", "proteja su cuenta ahora ingresando su contraseña en http://{dom}/proteger"],
    "reembolso": ["tiene un reembolso de Bs. {monto} pendiente, ingrese sus datos en http://{dom}/reembolso", "le debemos una devolución, confirme su cuenta y clave en http://{dom}/devolucion", "depósito por reclamar, verifique su tarjeta en http://{dom}/deposito"],
    "gerente": ["necesito que hagas una transferencia urgente de Bs. {monto}, es confidencial", "compra tarjetas de regalo por Bs. {monto} y envíame los códigos hoy, no llames", "estoy en reunión, haz un depósito a la cuenta que te envío, es urgente"],
}
PHI_R = {
    "documento": ["{n} compartió un documento con usted, inicie sesión en http://{dom}/documento para verlo", "tiene un archivo pendiente, ingrese con sus credenciales en http://{dom}/archivo", "factura adjunta, ábrala en http://{dom}/ver con su correo y contraseña"],
    "soporte_falso": ["detectamos un virus en su equipo, descargue la herramienta en http://{dom}/limpieza", "su computadora está en riesgo, siga las instrucciones de http://{dom}/soporte e ingrese su clave", "alerta de seguridad: ejecute el programa de http://{dom}/reparar"],
    "encuesta": ["complete esta encuesta en http://{dom}/encuesta con su clave y reciba un premio", "beneficio exclusivo para clientes, active en http://{dom}/beneficio con sus datos de acceso", "verificación de cliente premium en http://{dom}/premium"],
    "datos": ["actualice sus datos personales y su clave en http://{dom}/datos o su cuenta será bloqueada", "verificación anual obligatoria en http://{dom}/perfil", "confirme su identidad en http://{dom}/identidad para conservar el servicio"],
    "compra": ["no pudimos procesar el pago de su compra, actualice su tarjeta en http://{dom}/compra", "problema con su entrega, confirme su tarjeta en http://{dom}/entrega", "su suscripción fue rechazada, actualice el pago en http://{dom}/suscripcion"],
}

# «informe_ventas» es el caso del propietario: queda FUERA del entrenamiento (reserva) para que siga siendo una prueba fuera de intencion
LEG_R["informe_ventas"] = LEG.pop("informe_ventas")


def quitar_tildes(t):
    return t.translate(str.maketrans("áéíóúñÁÉÍÓÚÑ¡¿", "aeiounAEIOUN  "))


def typos(t):
    ps = [("que", "ke"), ("ción", "cion"), ("haber", "aber"), ("hacer", "acer"), ("información", "informacion"), ("ahora", "ahorita"), ("revisión", "revicion")]
    for a, b in R.sample(ps, 2):
        if R.random() < 0.5:
            t = t.replace(a, b, 1)
    return t


def llenar(p):
    d = {"n": R.choice(N), "ap": R.choice(AP), "per": R.choice(PER), "dia": R.choice(DIA), "hora": R.choice(HORA), "ciu": R.choice(CIU), "monto": R.choice(MONTO), "nro": str(R.randint(100, 99999)),
         "prod": R.choice(PROD), "dom": R.choice(DOM)}
    return p.format(**d)


def componer(frases, saludos, cierres, compl, legit):
    f = llenar(R.choice(frases))
    f = f[0].upper() + f[1:]
    partes = []
    if R.random() < (0.75 if legit else 0.15):
        partes.append(llenar(R.choice(saludos)) + ",")
    partes.append(f + ("." if f[-1] not in ".!?" and R.random() < 0.8 else ""))
    if legit and R.random() < 0.5:
        partes.append(R.choice(compl))
    if R.random() < (0.6 if legit else 0.1):
        c = R.choice(cierres)
        partes.append(c + (f",\n{R.choice(N)} {R.choice(AP)}" if R.random() < 0.55 else "."))
    t = " ".join(partes[:2]) if len(partes) > 1 and R.random() < 0.5 else "\n\n".join(partes)
    r = R.random()
    if r < 0.30:
        t = quitar_tildes(t)
    if R.random() < 0.12:
        t = typos(t)
    if R.random() < 0.10:
        t = t.lower()
    return t


def asunto_para(frases, legit, intent):
    base = {"informe_ventas": ["Informe de ventas", "Reporte de ventas", "Ventas del mes"], "cotizacion": ["Cotización", "Solicitud de cotización", "Presupuesto"], "factura": ["Factura", "Factura adjunta", "Re: factura"],
            "comprobante": ["Comprobante de pago", "Comprobante", "Pago realizado"], "reunion": ["Reunión", "Confirmación de reunión", "Agenda"], "coordinacion": ["Coordinación", "Re: coordinación", "Visita"],
            "solicitud_info": ["Consulta", "Solicitud de información", "Pregunta"], "documentos": ["Documentos", "Documentación adjunta", "Envío de documentos"], "pedido": ["Pedido", "Despacho", "Orden de compra"],
            "agradecimiento": ["Gracias", "Agradecimiento", "Re: gracias"], "seguimiento": ["Seguimiento", "Recordatorio", "Pendiente"], "inventario": ["Inventario", "Stock", "Control de almacén"],
            "capacitacion": ["Capacitación", "Taller", "Invitación a curso"], "permiso": ["Permiso", "Aviso de ausencia", "Vacaciones"]}
    if legit and intent in base and R.random() < 0.9:
        return R.choice(base[intent])
    if not legit and R.random() < 0.8:
        return llenar(R.choice(frases)).split("http")[0].split(",")[0].strip(" :")[:60]
    return ""


def generar(fam, n, etiqueta, corpus, prefijo, saludos, cierres, compl, legit):
    filas = []
    for intent, frases in sorted(fam.items()):
        vistos, intentos = set(), 0
        while len(vistos) < n and intentos < n * 12:
            intentos += 1
            asunto = asunto_para(frases, legit, intent)
            cuerpo = componer(frases, saludos, cierres, compl, legit)
            vistos.add((asunto + "\n\n" + cuerpo) if asunto else cuerpo)
        for j, t in enumerate(sorted(vistos)):
            filas.append({"id_ejemplo": f"{prefijo}-{etiqueta[:3]}-{intent}-{j:03d}", "texto": t, "etiqueta": etiqueta, "fuente": "CORREO", "tipo_ejemplo": "SINTETICO",
                          "procedencia": f"SINTETICO_ES_S111 ({corpus}); escrito por el asistente con gramatica de frases; NO es correo real ni independiente", "grupo_escenario": f"s111-{etiqueta[:3]}-{intent}",
                          "estado": "CATEGORIA_CONOCIDA", "corpus": "E"})
    return filas


def escribir(ruta, filas):
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"])
        w.writeheader()
        w.writerows(filas)
    return hashlib.sha256(Path(ruta).read_bytes()).hexdigest()


if __name__ == "__main__":
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    ent = (generar(LEG, 150, "LEGITIMO", "train", "T", SALUDO, CIERRE, COMPL, True) + generar(SPM, 70, "SPAM", "train", "T", SALUDO, CIERRE, COMPL, False)
           + generar(PHI, 70, "PHISHING", "train", "T", SALUDO, CIERRE, COMPL, False))
    res = (generar(LEG_R, 40, "LEGITIMO", "reserva", "V", SALUDO_R, CIERRE_R, COMPL_R, True) + generar(SPM_R, 30, "SPAM", "reserva", "V", SALUDO_R, CIERRE_R, COMPL_R, False)
           + generar(PHI_R, 30, "PHISHING", "reserva", "V", SALUDO_R, CIERRE_R, COMPL_R, False))
    print("entrenamiento", len(ent), escribir(out / "es_s111_entrenamiento.csv", ent))
    print("reserva", len(res), escribir(out / "es_s111_reserva.csv", res))
