"""S110: ejemplos SINTETICOS en espanol (correo empresarial legitimo cotidiano, spam comercial, phishing simulado benigno) para ampliar el corpus de IA 1.

Procedencia: escritos por el asistente (Claude) a partir de plantillas por FAMILIA con huecos (nombres, dias, montos, productos, ciudades de Bolivia). NO son correo real ni
independiente: comparten autor y estilo. Sin enlaces activos (solo dominios .example), sin credenciales ni marcas reales. Etiqueta del AUTOR.
Particion por FAMILIA (grupo_escenario): las familias de ENTRENAMIENTO se unen al corpus; las de RESERVA (reserva) se escriben aparte y NO se entrenan ni se usan para elegir nada.
Uso: python generar_corpus_es_s110.py <salida_dir>   (semilla fija 110; reproducible)
"""
import csv
import hashlib
import random
import sys
from pathlib import Path

R = random.Random(110)
NOMBRES = ["Brian", "Carla", "Marco", "Lucia", "Jorge", "Patricia", "Rodrigo", "Daniela", "Ernesto", "Valeria", "Luis", "Andrea", "Fabian", "Silvia", "Gonzalo", "Mariela"]
DIAS = ["lunes", "martes", "miercoles", "jueves", "viernes", "manana", "el proximo lunes", "el viernes por la tarde"]
HORAS = ["08:30", "09:00", "10:00", "11:30", "14:00", "15:30", "16:00"]
TEMAS = ["el proyecto de inventarios", "la auditoria interna", "el plan de capacitacion", "la renovacion del contrato de servicios", "el informe trimestral", "la migracion del sistema contable",
         "la campana de ventas de fin de ano", "el cronograma de entregas", "la actualizacion del manual de procedimientos", "el presupuesto del proximo semestre"]
CIUDADES = ["La Paz", "El Alto", "Cochabamba", "Santa Cruz", "Sucre", "Oruro", "Tarija", "Potosi"]
EMPRESAS = ["Comercial Andina", "Distribuidora del Valle", "Servicios Integrales Altiplano", "Textiles Illimani", "Ferreteria El Constructor", "Imprenta Moderna", "Agroindustrial Oriente"]
PRODUCTOS = ["relojes", "zapatillas", "celulares", "perfumes", "electrodomesticos", "ropa de marca", "laptops", "juguetes", "muebles", "bicicletas"]
MONTOS = ["350", "1.200", "2.450", "780", "5.000", "960", "3.150"]
DOCS = ["la factura", "la cotizacion", "el informe", "el acta", "el contrato", "la planilla de asistencia", "el reporte de ventas"]
DOM = ["verifica-cuenta.example", "acceso-seguro.example", "soporte-clientes.example", "actualiza-datos.example", "portal-pagos.example"]


def pick(xs):
    return R.choice(xs)


def llenar(plantilla):
    d = {"n": pick(NOMBRES), "n2": pick(NOMBRES), "dia": pick(DIAS), "h": pick(HORAS), "tema": pick(TEMAS), "ciu": pick(CIUDADES), "emp": pick(EMPRESAS), "prod": pick(PRODUCTOS),
         "monto": pick(MONTOS), "doc": pick(DOCS), "dom": pick(DOM), "pct": pick(["50", "60", "70", "80", "90"]), "nro": str(R.randint(1000, 9999))}
    return plantilla.format(**d)


# familia -> lista de (asuntos, cuerpos); cada variante combina un asunto y un cuerpo al azar y llena los huecos
LEGITIMO = {
    "reunion": (["Reunion de seguimiento {dia}", "Confirmacion de reunion: {tema}", "Agenda de la reunion del {dia}"],
                ["Buenos dias, {n}:\n\nTe confirmo la reunion de {dia} a las {h} para revisar {tema}. Llevaremos los avances del equipo y los pendientes.\n\nPor favor confirma tu asistencia.\n\nSaludos cordiales,\n{n2}",
                 "Hola {n}, quedamos en vernos {dia} a las {h} en la oficina de {ciu} para hablar de {tema}. Si necesitas cambiar el horario, avisame con tiempo. Gracias."]),
    "documento": (["Envio de {doc}", "{doc} correspondiente al mes", "Adjunto {doc}"],
                  ["Estimado {n}:\n\nAdjunto {doc} que me solicitaste. Cualquier observacion me la haces llegar y la corregimos.\n\nAtentamente,\n{n2}\n{emp}",
                   "Hola {n}, te remito {doc} de {emp}. Quedo atento a tus comentarios para cerrar este tema esta semana."]),
    "pedido": (["Su pedido {nro} fue despachado", "Entrega programada {dia}", "Pedido {nro}: confirmacion de despacho"],
               ["Estimado cliente:\n\nSu pedido {nro} salio de nuestro almacen y llegara a {ciu} {dia}. El monto cancelado fue de Bs. {monto}. Gracias por su compra.\n\n{emp}",
                "Buenas tardes {n}, le informamos que su pedido {nro} esta en camino. Para consultas sobre la entrega responda este correo indicando el numero de pedido."]),
    "soporte": (["Re: consulta sobre el servicio", "Respuesta a su solicitud {nro}", "Seguimiento de su caso {nro}"],
                ["Estimado {n}:\n\nHemos revisado su solicitud {nro}. El inconveniente quedo resuelto y el servicio funciona con normalidad. Si vuelve a presentarse, escribanos con una captura de pantalla.\n\nEquipo de soporte de {emp}",
                 "Hola {n}, gracias por escribirnos. Ya aplicamos la correccion que nos pidio y puede ingresar normalmente. Quedamos atentos."]),
    "capacitacion": (["Convocatoria a capacitacion", "Taller de {tema}", "Curso interno: {tema}"],
                     ["Estimados colegas:\n\nSe convoca al taller sobre {tema}, que se realizara {dia} a las {h}. La asistencia es obligatoria para el personal de {ciu}. Traigan sus laptops.\n\nRecursos Humanos",
                      "Hola equipo, les recuerdo que {dia} a las {h} tenemos la capacitacion sobre {tema}. Por favor confirmen asistencia respondiendo este correo."]),
    "permiso": (["Solicitud de permiso", "Vacaciones del {dia}", "Aviso de ausencia"],
                ["Estimado {n}:\n\nMe permito solicitar permiso para ausentarme {dia}, por un tramite personal. Dejo avanzado {tema} y {n2} puede apoyar en mi ausencia.\n\nGracias por su comprension.",
                 "Hola {n}, te aviso que {dia} no estare en la oficina. Cualquier urgencia sobre {tema} la puedes coordinar con {n2}. Saludos."]),
    "avance": (["Avance de {tema}", "Resumen semanal del proyecto", "Acta de la reunion anterior"],
               ["Buenos dias a todos:\n\nCompartimos el resumen de avances de {tema}. Se completo el 70 % de las tareas previstas y quedan pendientes dos entregables para {dia}.\n\nSaludos,\n{n}",
                "Hola equipo, adjunto el acta de la reunion donde acordamos los plazos de {tema}. Revisenla y avisen si falta algo."]),
    "cita": (["Confirmacion de cita {dia}", "Reserva confirmada", "Recordatorio de su cita"],
             ["Estimado {n}:\n\nLe confirmamos su cita para {dia} a las {h} en nuestra sucursal de {ciu}. Si no puede asistir, comuniquese con anticipacion para reprogramarla.\n\n{emp}",
              "Hola {n}, tu reserva para {dia} a las {h} esta confirmada. Te esperamos."]),
    "agradecimiento": (["Gracias por su atencion", "Agradecimiento", "Re: propuesta"],
                       ["Estimado {n}:\n\nMuchas gracias por la atencion brindada y por el tiempo dedicado a nuestra propuesta sobre {tema}. Quedamos a su disposicion para lo que necesite.\n\nCordialmente,\n{n2}",
                        "Hola {n}, solo para agradecerte la ayuda con {tema}. Fue muy util. Un abrazo."]),
    "horario": (["Cambio de horario de atencion", "Aviso: oficina cerrada el {dia}", "Horarios de atencion"],
                ["Estimados clientes:\n\nLes informamos que nuestra oficina en {ciu} atendera de lunes a viernes de 08:30 a 16:30. El {dia} no habra atencion por mantenimiento del local.\n\n{emp}",
                 "Aviso a los usuarios: por trabajos en el edificio, el {dia} la atencion en {ciu} sera solo por correo."]),
    "cotizacion": (["Cotizacion {nro}", "Propuesta economica", "Presupuesto solicitado"],
                   ["Estimado {n}:\n\nEn atencion a su solicitud, remitimos la cotizacion {nro} por Bs. {monto}, valida por 15 dias. Incluye entrega en {ciu}.\n\nQuedamos atentos,\n{emp}",
                    "Hola {n}, te paso el presupuesto de {tema}: Bs. {monto}. Si te parece bien, coordinamos el inicio para {dia}."]),
    "breve": (["Re: confirmacion", "Recibido", "Gracias"],
              ["Recibido, gracias.", "Perfecto, nos vemos {dia}.", "Hola {n}, listo, quedamos asi. Saludos.", "Gracias por el aviso, lo reviso hoy y te respondo."]),
    "recordatorio_pago": (["Recordatorio de vencimiento", "Estado de cuenta del mes", "Saldo pendiente {nro}"],
                          ["Estimado cliente:\n\nLe recordamos que el saldo de Bs. {monto} de su cuenta vence {dia}. Puede cancelarlo en nuestras oficinas de {ciu} o con transferencia a la cuenta que figura en su contrato. Si ya pago, ignore este mensaje.\n\n{emp}",
                           "Hola {n}, te escribo por el saldo de Bs. {monto} del mes pasado. Avisame cuando lo hayas depositado para actualizar el registro."]),
    "rrhh": (["Resultados de la evaluacion", "Boleta de pago del mes", "Comunicado de Recursos Humanos"],
             ["Estimado {n}:\n\nSu boleta de pago del mes ya esta disponible en el sistema interno. Ante cualquier diferencia comuniquese con Recursos Humanos de {emp}.\n\nSaludos,\n{n2}",
              "Estimados colaboradores:\n\nRecordamos que {dia} se realizara la evaluacion de desempeno. Cada jefatura enviara el cronograma por area."]),
}
LEGITIMO_RESERVA = {
    "mantenimiento_sistema": (["Mantenimiento programado del sistema", "Aviso de corte temporal"],
                              ["Estimado equipo:\n\nEl {dia} de {h} a 20:00 el sistema interno no estara disponible por mantenimiento. Guarden su trabajo antes de esa hora. Gracias por su comprension.\n\nArea de Sistemas de {emp}",
                               "Hola, les aviso que {dia} habra un corte breve del servidor para aplicar actualizaciones. Cualquier duda me escriben. {n}"]),
    "felicitacion": (["Felicitaciones por el resultado", "Buen trabajo en {tema}"],
                     ["Estimado {n}:\n\nQuiero felicitarte por el trabajo realizado en {tema}. El cliente quedo muy conforme y lo menciono en la reunion de {dia}.\n\nUn saludo,\n{n2}",
                      "Hola {n}, excelente presentacion de {tema}. Gracias por el esfuerzo del equipo."]),
    "entrega_documentos": (["Documentacion para el tramite", "Requisitos pendientes"],
                           ["Estimado {n}:\n\nPara continuar con el tramite necesitamos que nos envie {doc} firmada y una copia de su carnet. Puede entregarlas {dia} en nuestra oficina de {ciu} o escanearlas y responder este correo.\n\n{emp}",
                            "Hola {n}, falta {doc} para cerrar el expediente. Me la puedes mandar esta semana?"]),
    "encuesta": (["Encuesta de satisfaccion", "Su opinion nos importa"],
                 ["Estimado cliente:\n\nGracias por usar los servicios de {emp}. Nos gustaria conocer su opinion sobre la atencion recibida; la encuesta toma dos minutos y es opcional. Puede responder directamente este correo con sus comentarios.\n\nAtentamente,\n{n}",
                  "Hola {n}, quisiera saber como te fue con el servicio de {dia}. Cualquier sugerencia es bienvenida."]),
    "traslado_oficina": (["Nuevo local en {ciu}", "Traslado de oficinas"],
                         ["Estimados clientes y proveedores:\n\nA partir del {dia} nuestras oficinas funcionaran en la nueva direccion de {ciu}. Los telefonos y correos se mantienen igual.\n\n{emp}",
                          "Hola {n}, te cuento que nos mudamos de oficina. Desde {dia} nos encuentras en {ciu}. Te espero."]),
    "licitacion": (["Invitacion a presentar propuesta", "Consulta de precios para {tema}"],
                   ["Estimado proveedor:\n\n{emp} esta consultando precios para {tema}. Si desea participar, envie su propuesta hasta {dia}; las especificaciones estan en el documento adjunto.\n\nCordialmente,\n{n}",
                    "Hola {n}, podrias cotizarnos {tema}? Necesitamos la respuesta para {dia}. Gracias."]),
}
SPAM = {
    "descuento": (["¡¡OFERTA IMPERDIBLE!! {pct}% DE DESCUENTO", "SOLO HOY: hasta {pct}% en {prod}", "¡LIQUIDACION TOTAL! {pct}% OFF"],
                  ["¡¡COMPRE AHORA!!\n\nAprovecha descuentos de hasta el {pct}% en {prod}. Oferta limitada, ultimas unidades. ¡No pierdas esta oportunidad unica! Compartela con tus amigos y familiares.",
                   "¡¡GRAN PROMOCION!! {prod} con {pct}% de descuento solo por hoy. Envio gratis a todo el pais. ¡Compra ya antes de que se agoten!"]),
    "sorteo": (["¡¡FELICITACIONES!! Ganaste un premio", "Eres el ganador del sorteo {nro}", "Premio exclusivo para ti"],
               ["¡Felicidades! Has sido seleccionado entre miles de participantes para recibir un premio de Bs. {monto}. Reclama tu regalo ahora, la oferta vence hoy. Responde este mensaje con tus datos para el envio.",
                "¡¡GANASTE!! Tu numero resulto favorecido en nuestro gran sorteo. Premios especiales y regalos gratuitos para todos los participantes. ¡Participa ya!"]),
    "prestamos": (["Prestamos rapidos sin garantia", "Credito aprobado al instante", "Necesitas dinero? Bs. {monto} hoy"],
                  ["¿Necesitas dinero urgente? Te prestamos hasta Bs. {monto} en 10 minutos, sin garantia y sin tramites. Aprobacion inmediata para todos. ¡Solicita ahora!",
                   "Credito facil y rapido: sin buro, sin garantes, desembolso el mismo dia. Escribenos ya y recibe tu dinero. Oferta por tiempo limitado."]),
    "dinero_facil": (["Gana dinero desde casa", "Trabaja pocas horas y gana mas", "Ingresos extra garantizados"],
                     ["¡Gana hasta Bs. {monto} semanales trabajando desde casa! Sin experiencia, sin inversion inicial. Cientos de personas ya lo hacen. ¡Registrate hoy y empieza ya!",
                      "Oportunidad unica de negocio: inversion minima y resultados garantizados. Unete a nuestro equipo y cambia tu vida. Cupos limitados, responde ahora."]),
    "salud": (["Producto milagro para bajar de peso", "Pierde 10 kilos en un mes", "Tratamiento natural garantizado"],
              ["¡Descubre el secreto para bajar de peso rapido! Producto 100% natural aprobado por miles de clientes. Pide el tuyo hoy con {pct}% de descuento y envio gratis. Resultados garantizados o te devolvemos tu dinero.",
               "Tratamiento natural que elimina el dolor en pocos dias. Sin efectos secundarios. Oferta exclusiva por tiempo limitado, ¡compralo ahora!"]),
    "viajes": (["Paquete de viaje en oferta", "Vacaciones soñadas con {pct}% de descuento", "Ultimos cupos: viaje a {ciu}"],
               ["¡Viaja a un precio increible! Paquetes todo incluido con {pct}% de descuento. Reserva hoy, cupos limitados y regalos para los primeros compradores.",
                "Promocion exclusiva de turismo: hoteles, pasajes y tours a precios nunca vistos. ¡Reserva ya y ahorra mucho dinero!"]),
    "seguidores": (["Consigue seguidores y likes", "Haz crecer tu negocio en redes", "Publicidad masiva para tu empresa"],
                   ["¿Quieres mas clientes? Te damos mil seguidores y likes reales en 24 horas por solo Bs. {monto}. Publicidad masiva a miles de correos de {ciu}. ¡Contratanos ya!",
                    "Envio masivo de publicidad a toda Bolivia. Base de datos de 100.000 correos por solo Bs. {monto}. Promocion valida hasta agotar stock."]),
    "catalogo": (["Catalogo mayorista de {prod}", "Venta por mayor de {prod}", "Ofertas de la semana"],
                 ["Somos importadores directos. Ofrecemos {prod} al por mayor con precios de fabrica y {pct}% de descuento en compras grandes. ¡Escribenos y recibe el catalogo completo! Stock limitado.",
                  "Aproveche nuestras increibles ofertas en {prod}: precios bajisimos, garantia y entrega inmediata. ¡No se lo pierda!"]),
    "cripto": (["Invierte y multiplica tu dinero", "Ganancias aseguradas con criptomonedas", "Duplica tu inversion en 7 dias"],
               ["¡Invierte solo Bs. {monto} y recibe el doble en una semana! Sistema automatico con ganancias aseguradas. Miles de inversionistas ya ganaron. ¡Ultimos cupos!",
                "Oportunidad exclusiva de inversion en criptomonedas con retorno garantizado. No pierdas la oportunidad de ser millonario. Responde ahora."]),
    "recargas": (["Recargas y paquetes con bonos", "Bono gratis de datos", "Promocion de telefonia"],
                 ["¡Recarga hoy y recibe bono doble! Paquetes de datos ilimitados con {pct}% de descuento. Promocion valida solo esta semana. ¡Aprovecha ya!",
                  "Regalo especial: minutos y datos gratis para nuevos clientes. Activa tu promocion respondiendo este mensaje. Cupos limitados."]),
}
SPAM_RESERVA = {
    "remate": (["REMATE de {prod}: todo a mitad de precio", "¡Ultimos dias de venta especial!"],
               ["¡¡REMATE TOTAL!! Liquidamos {prod} a mitad de precio por cierre de temporada. Compra ahora y llevate un regalo gratis. ¡Corre que se acaban!",
                "Gran venta especial en {ciu}: {prod} desde Bs. {monto}. Solo por esta semana, no te quedes sin el tuyo."]),
    "casino": (["Bono de bienvenida de casino en linea", "Gira gratis y gana"],
               ["¡Registrate hoy y recibe Bs. {monto} de bono gratis! Juega, gana y retira tus premios al instante. Oferta por tiempo limitado, ¡empieza ya!",
                "Gana premios increibles jugando desde tu celular. Primer deposito con bono del {pct}%. ¡No dejes pasar esta oportunidad!"]),
    "cursos": (["Curso intensivo con certificado inmediato", "Aprende ingles en 30 dias garantizado"],
               ["¡Inscribete ya! Curso 100% online con certificado en 7 dias, sin examenes. Precio de promocion: Bs. {monto}. Cupos limitados, aprovecha la oferta.",
                "Aprende rapido y sin esfuerzo con nuestro metodo exclusivo. Resultados garantizados o devolvemos tu dinero. ¡Matriculate hoy!"]),
    "belleza": (["Cremas y tratamientos de belleza con descuento", "Luce 10 años mas joven"],
                ["¡Oferta exclusiva! Cremas antiarrugas y tratamientos de belleza con {pct}% de descuento. Resultados visibles en una semana. Compra ya y recibe un regalo gratis.",
                 "Elimina las arrugas sin cirugia. Producto natural y garantizado. Pide el tuyo hoy, stock limitado y envio gratis."]),
    "autos": (["Autos usados con financiamiento facil", "Tu auto nuevo hoy mismo"],
              ["¡Estrena auto sin cuota inicial! Financiamiento facil y rapido, sin garantes. Visita nuestra feria en {ciu} o escribenos ahora. Oferta limitada.",
               "Los mejores precios en autos usados de {ciu}. Aprovecha las promociones de esta semana y llevate un regalo exclusivo."]),
}
PHISHING = {
    "cuenta_suspendida": (["URGENTE: su cuenta sera suspendida", "Aviso de suspension de su cuenta", "Accion requerida: cuenta corporativa"],
                          ["Estimado usuario:\n\nDetectamos actividad inusual y su cuenta sera suspendida en 24 horas. Para evitarlo verifique sus datos ahora ingresando a http://{dom}/verificar y confirme su contrasena.\n\nDepartamento de Seguridad",
                           "Su cuenta ha sido bloqueada temporalmente. Debe confirmar su identidad de inmediato en http://{dom}/acceso para no perder el acceso a su correo."]),
    "banco": (["Verificacion de seguridad de su cuenta bancaria", "Alerta: movimiento sospechoso", "Confirme sus datos bancarios"],
              ["Estimado cliente:\n\nHemos detectado un movimiento sospechoso en su cuenta. Verifique su identidad ingresando su usuario, clave y numero de tarjeta en http://{dom}/banco antes de 12 horas o su cuenta sera bloqueada.",
               "Por seguridad, su banca en linea sera suspendida. Actualice sus datos personales y su clave en http://{dom}/clientes lo antes posible."]),
    "password": (["Su contrasena expira hoy", "Actualice su contrasena", "Caducidad de clave de correo"],
                 ["Su contrasena de correo vence hoy. Para mantener su acceso haga clic en http://{dom}/clave e ingrese su contrasena actual y la nueva. De lo contrario perdera sus mensajes.\n\nSoporte tecnico",
                  "Aviso del administrador: debe renovar su contrasena inmediatamente en http://{dom}/renovar. El enlace caduca en pocas horas."]),
    "paquete": (["Su paquete esta retenido en aduana", "Pago pendiente por envio {nro}", "No pudimos entregar su paquete"],
                ["Su paquete {nro} esta retenido. Para liberarlo debe pagar una tasa de Bs. {monto} ingresando sus datos de tarjeta en http://{dom}/envio hoy mismo, o sera devuelto.",
                 "Intentamos entregar su envio sin exito. Confirme su direccion y pague el cargo aduanero en http://{dom}/rastreo para reprogramar la entrega."]),
    "factura": (["Factura impaga {nro}", "Ultimo aviso de pago", "Deuda pendiente: accion inmediata"],
                ["Estimado cliente:\n\nTiene una factura impaga por Bs. {monto}. Descargue el detalle y pague hoy en http://{dom}/factura para evitar el corte del servicio y recargos.",
                 "Ultimo aviso: su deuda de Bs. {monto} sera enviada a cobranza. Ingrese a http://{dom}/pagar y confirme sus datos de pago de inmediato."]),
    "impuestos": (["Notificacion tributaria: deuda pendiente", "Aviso de impuestos nacionales", "Regularice su situacion fiscal"],
                  ["Se le notifica que mantiene una deuda tributaria. Para evitar sanciones y el bloqueo de su NIT debe regularizar su situacion ingresando a http://{dom}/impuestos con su usuario y clave fiscal.",
                   "Aviso oficial: tiene observaciones en su declaracion. Ingrese sus credenciales en http://{dom}/declaracion en las proximas 48 horas."]),
    "buzon": (["Su buzon esta lleno", "Almacenamiento de correo agotado", "Actualizacion obligatoria del buzon"],
              ["Su buzon de correo ha alcanzado el limite y dejara de recibir mensajes. Amplie su espacio ahora ingresando su usuario y contrasena en http://{dom}/buzon.",
               "Aviso del sistema: su cuenta de correo sera desactivada por falta de espacio. Confirme su cuenta en http://{dom}/almacenamiento para evitarlo."]),
    "acceso_inusual": (["Alerta de inicio de sesion inusual", "Nuevo acceso desde un dispositivo desconocido", "Verifique que fue usted"],
                       ["Detectamos un inicio de sesion desde un dispositivo desconocido. Si no fue usted, proteja su cuenta de inmediato confirmando su contrasena en http://{dom}/seguridad.",
                        "Alguien intento acceder a su cuenta. Verifique su identidad ahora en http://{dom}/verificar o su cuenta sera restringida."]),
    "reembolso": (["Reembolso pendiente a su favor", "Tiene un deposito por reclamar", "Devolucion de Bs. {monto}"],
                  ["Tiene un reembolso de Bs. {monto} pendiente. Para recibirlo ingrese los datos de su tarjeta y su clave en http://{dom}/reembolso antes de que venza el plazo.",
                   "Le debemos una devolucion. Confirme su numero de cuenta y su contrasena en http://{dom}/devolucion para acreditar el dinero hoy."]),
    "ceo": (["Necesito un favor urgente", "Transferencia urgente", "Tarjetas de regalo para clientes"],
            ["{n}, estoy en una reunion y no puedo llamar. Necesito que hagas una transferencia urgente de Bs. {monto} y me envies el comprobante. Es confidencial, no lo comentes con nadie. Te explico luego.",
             "Hola, necesito que compres tarjetas de regalo por Bs. {monto} para unos clientes y me envies los codigos por este medio hoy mismo. Es urgente y confidencial."]),
}
PHISHING_RESERVA = {
    "encuesta_premio": (["Complete la encuesta y reciba un premio", "Verificacion de cliente premium"],
                        ["Para recibir su obsequio por ser cliente fiel complete esta verificacion en http://{dom}/encuesta con su numero de cuenta y su clave. La oferta caduca hoy.",
                         "Estimado cliente: hemos preparado un beneficio exclusivo. Confirme sus datos de acceso en http://{dom}/beneficio para activarlo."]),
    "documento_compartido": (["Documento compartido con usted", "Ver factura adjunta"],
                             ["{n} compartio un documento importante con usted. Para verlo inicie sesion con su correo y contrasena en http://{dom}/documento. El enlace expira en 24 horas.",
                              "Tiene un archivo pendiente de revision. Ingrese a http://{dom}/archivo con sus credenciales corporativas para descargarlo."]),
    "actualizacion_datos": (["Actualice sus datos para evitar el bloqueo", "Verificacion anual obligatoria"],
                            ["Es obligatorio actualizar sus datos personales y su clave este mes. Ingrese ahora a http://{dom}/datos; las cuentas no verificadas seran bloqueadas.",
                             "Aviso importante: su perfil requiere verificacion. Confirme su identidad en http://{dom}/perfil de inmediato para conservar el servicio."]),
    "soporte_falso": (["Soporte tecnico: su equipo esta infectado", "Alerta de virus en su computadora"],
                      ["Detectamos un virus en su equipo. Descargue la herramienta de limpieza y ejecute el programa que se indica en http://{dom}/limpieza, e ingrese su clave de administrador para repararlo.",
                       "Su computadora esta en riesgo. Llame al soporte y siga las instrucciones de http://{dom}/soporte con su contrasena."]),
    "envio_falso": (["Confirme su direccion de entrega", "Su compra no pudo procesarse"],
                    ["No pudimos procesar el pago de su compra {nro}. Actualice su tarjeta ingresando todos los datos en http://{dom}/compra o el pedido sera cancelado.",
                     "Hay un problema con su entrega. Confirme su direccion y los datos de su tarjeta en http://{dom}/entrega antes de hoy."]),
}


def generar(familias, n_variantes, etiqueta, corpus, prefijo):
    filas = []
    for i, (fam, (asuntos, cuerpos)) in enumerate(sorted(familias.items())):
        vistos = set()
        intentos = 0
        while len(vistos) < n_variantes and intentos < 200:
            intentos += 1
            t = llenar(pick(asuntos)) + "\n\n" + llenar(pick(cuerpos))
            if t in vistos:
                continue
            vistos.add(t)
        for j, t in enumerate(sorted(vistos)):
            filas.append({"id_ejemplo": f"{prefijo}-{etiqueta[:3]}-{fam}-{j:02d}", "texto": t, "etiqueta": etiqueta, "fuente": "CORREO", "tipo_ejemplo": "SINTETICO",
                          "procedencia": "SINTETICO_ES_S110 (" + corpus + "); escrito por el asistente (Claude) a partir de plantillas por familia; sin enlaces activos; NO es correo real ni independiente",
                          "grupo_escenario": f"s110-{fam}", "estado": "CATEGORIA_CONOCIDA", "corpus": "E"})
    return filas


def escribir(ruta, filas):
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"])
        w.writeheader()
        w.writerows(filas)
    return hashlib.sha256(Path(ruta).read_bytes()).hexdigest()


if __name__ == "__main__":
    salida = Path(sys.argv[1])
    salida.mkdir(parents=True, exist_ok=True)
    ent = generar(LEGITIMO, 8, "LEGITIMO", "s110_es_train", "E") + generar(SPAM, 8, "SPAM", "s110_es_train", "E") + generar(PHISHING, 8, "PHISHING", "s110_es_train", "E")
    res = generar(LEGITIMO_RESERVA, 8, "LEGITIMO", "s110_es_reserva", "R") + generar(SPAM_RESERVA, 8, "SPAM", "s110_es_reserva", "R") + generar(PHISHING_RESERVA, 8, "PHISHING", "s110_es_reserva", "R")
    print("entrenamiento", len(ent), escribir(salida / "es_s110_entrenamiento.csv", ent))
    print("reserva", len(res), escribir(salida / "es_s110_reserva.csv", res))
