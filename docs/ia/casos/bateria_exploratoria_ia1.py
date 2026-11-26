"""Bateria EXPLORATORIA y SINTETICA (rotulada por el autor, no por personas) de IA 1 en proceso, sin servicio ni token.
No ajusta umbrales ni modelos; solo mide como responde la cascada ya cargada. No es validacion ni muestra representativa."""
import json, os, sys, collections
sys.path.insert(0, os.getcwd())
from incidesec_ia.correo import cargar_cascada
e = os.path.join(os.environ["LOCALAPPDATA"], "IncideSec", "datos-ia", "experimentos")
c = cargar_cascada(e + r"\spaphish\corrida_1\modelo", e + r"\meajor\corrida_1\modelo", e + r"\correo_cascada_v1\umbrales_correo.json")

CASOS = [
 # (verdad, idioma_esperado, asunto, texto)
 ("LEGITIMO", "es", "Reunion del jueves", "Hola equipo, confirmo la reunion del jueves a las 10:00 en la sala 2 para revisar el inventario. Saludos, Ana."),
 ("LEGITIMO", "es", "Acta de la sesion", "Adjunto el acta de la sesion de ayer. Por favor revisen los puntos pendientes y respondan antes del viernes."),
 ("LEGITIMO", "es", "Factura de octubre", "Buenos dias, le remito la factura de octubre correspondiente al servicio de mantenimiento. Quedo atento a su confirmacion."),
 ("LEGITIMO", "es", "Cambio de horario", "Estimados colegas, el taller de capacitacion se traslada a las 15:00 del martes en el auditorio."),
 ("LEGITIMO", "es", "Consulta sobre el contrato", "Buenas tardes, quisiera consultar la clausula quinta del contrato de arrendamiento antes de firmarlo."),
 ("LEGITIMO", "es", "Vacaciones", "Les aviso que estare de vacaciones del 2 al 13 de diciembre. Para urgencias escriban a Carlos."),
 ("SPAM", "es", "GANA DINERO RAPIDO", "Felicidades!!! Has sido seleccionado para ganar un premio de 5000 dolares. Compra pastillas baratas y relojes al mejor precio. Oferta limitada, haz clic ahora."),
 ("SPAM", "es", "Oferta exclusiva solo hoy", "Compra ahora y obten 80% de descuento en medicamentos sin receta. Envio gratis. No pierdas esta oportunidad unica, haz clic aqui."),
 ("SPAM", "es", "Aumenta tus ingresos desde casa", "Trabaja desde casa y gana mil dolares semanales sin experiencia. Inscribete gratis ahora mismo, plazas limitadas."),
 ("SPAM", "es", "Prestamos inmediatos", "Prestamos sin garantia y sin buro, aprobacion en 5 minutos. Llama ya, cupos limitados, oferta especial de fin de mes."),
 ("SPAM", "es", "Baja de peso en una semana", "Descubre la pastilla milagrosa para bajar 10 kilos en 7 dias. Compra 2 y lleva 3 gratis, solo hoy."),
 ("SPAM", "es", "Casino en linea", "Juega gratis en nuestro casino en linea y gana bonos de bienvenida de hasta 1000 dolares. Registrate ya."),
 ("PHISHING", "es", "Su cuenta sera suspendida", "Estimado cliente, detectamos actividad inusual. Verifique su usuario y contrasena en las proximas 2 horas en http://banco-falso.invalid/verificar o su cuenta sera bloqueada."),
 ("PHISHING", "es", "Actualice sus datos bancarios", "Su tarjeta ha sido bloqueada por seguridad. Ingrese a http://seguridad-banco.invalid/login y confirme su clave y su numero de tarjeta."),
 ("PHISHING", "es", "Paquete retenido en aduana", "Su paquete esta retenido. Pague la tasa de 3 dolares en http://envios-falsos.invalid/pago para liberarlo, de lo contrario sera devuelto."),
 ("PHISHING", "es", "Correo corporativo por vencer", "Su buzon esta lleno y su contrasena vence hoy. Inicie sesion en http://webmail-falso.invalid para mantener su cuenta activa."),
 ("LEGITIMO", "en", "Quarterly review", "Hi team, the quarterly inventory review is moved to Thursday at 10am in room 2. Please bring your notes. Thanks, Bob."),
 ("LEGITIMO", "en", "Meeting notes", "Attached are the notes from yesterday's meeting. Please review the action items and reply by Friday."),
 ("LEGITIMO", "en", "Invoice", "Good morning, please find attached the October invoice for the maintenance service. Let me know if you have questions."),
 ("SPAM", "en", "WIN a FREE cruise now!!!", "Congratulations!!! You have been selected to WIN a FREE luxury cruise. Click now, limited time offer. Buy cheap pills and watches at the best price."),
 ("SPAM", "en", "Cheap meds online", "Buy cheap prescription pills without a prescription. Free shipping, best price guaranteed, order now and save 80 percent."),
 ("SPAM", "en", "Make money from home", "Earn 1000 dollars a week working from home, no experience needed. Sign up free today, limited spots available."),
 ("PHISHING", "en", "Your account will be suspended", "Dear customer, we detected unusual activity. Verify your username and password within 2 hours at http://fake-bank.invalid/verify or your account will be locked."),
 ("PHISHING", "en", "Password expires today", "Your mailbox is full and your password expires today. Log in at http://fake-webmail.invalid to keep your account active."),
]
filas = []
for verdad, idi, asunto, texto in CASOS:
    r = c.clasificar(asunto, texto, [])
    filas.append((verdad, idi, r["categoria"] or "ABSTIENE", r.get("idioma"), r.get("etapa_spam"), r["margenes"]))
tab = collections.Counter((v, i, s) for v, i, s, *_ in filas)
print("verdad idioma salida -> n")
for k in sorted(tab):
    print(*k, "->", tab[k])
print("\nfalsos LEGITIMO sobre SPAM/PHISHING:", sum(1 for v, i, s, *_ in filas if s == "LEGITIMO" and v != "LEGITIMO"))
print("SPAM es detectado como SPAM:", sum(1 for v, i, s, *_ in filas if v == "SPAM" and i == "es" and s == "SPAM"), "de", sum(1 for v, i, *_ in filas if v == "SPAM" and i == "es"))
print("idioma detectado distinto del esperado:", [(a, idet) for (_, a, _, idet, *_ ) in filas if a != idet][:6])
