"""S110: sonda de 18 mensajes en espanol ESCRITOS A MANO por el asistente DESPUES del entrenamiento (redaccion distinta de las plantillas). n=18: NO es validacion estadistica; solo
detecta regresiones evidentes. Incluye legitimos que contienen palabras de spam/urgencia (oferta, urgente, descuento) para comprobar falsos positivos.
Uso (desde ia/): python datos/propio/sonda_independiente_s110.py nombre=ruta_modelo ..."""
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase  # noqa: E402

S = [
    ("LEGITIMO", "Oferta de servicios de mantenimiento", "Estimado ingeniero Salinas: le hacemos llegar nuestra oferta de mantenimiento preventivo para sus equipos de aire acondicionado, con descuento del 5 % si contrata el año completo. Quedamos a su disposición para una visita técnica."),
    ("LEGITIMO", "Urgente: documentos para el viernes", "Hola Marcela, necesito con urgencia los formularios firmados antes del viernes para presentarlos en la alcaldía. Si tienes dudas llámame al interno 214. Gracias."),
    ("LEGITIMO", "Re: factura de noviembre", "Buenas tardes. Recibimos su factura 0458 y la programamos para pago el 15. Por favor confirme que los datos bancarios no cambiaron. Saludos, Contabilidad."),
    ("LEGITIMO", "Cambio de sala", "La reunión de coordinación de mañana pasa a la sala 3, mismo horario. Traigan el avance de sus tareas."),
    ("LEGITIMO", "Entrega de uniformes", "Compañeros: los uniformes llegaron al almacén. Pueden recogerlos con su carnet de lunes a miércoles de 9 a 12. Atte. Recursos Humanos."),
    ("LEGITIMO", "Consulta sobre el contrato", "Dr. Camacho, adjunto el borrador del contrato de arrendamiento para su revisión. Le agradeceré sus observaciones hasta el jueves. Cordialmente, Rosa Quispe."),
    ("SPAM", "Gana dinero fácil hoy", "Hazte rico invirtiendo desde tu celular, sin experiencia. Miles de bolivianos ya ganan Bs. 2000 al día. Entra ya, cupos limitados, promoción especial solo esta semana."),
    ("SPAM", "REGALO GRATIS para ti", "Tienes un regalo gratis esperándote: celular último modelo, solo paga el envío. ¡Aprovecha ahora, últimas unidades, no dejes pasar esta oferta única!"),
    ("SPAM", "Mega liquidación de zapatos", "Liquidamos todo el stock de zapatos y zapatillas con hasta 70 % de descuento. Compra hoy y llévate el segundo par gratis. Envíos a todo el país."),
    ("SPAM", "Bajá de peso en 15 días", "Descubrí la pastilla natural que quema grasa sin dieta. Resultados garantizados o te devolvemos tu dinero. Pedila ahora con envío gratis."),
    ("SPAM", "Publicidad para tu negocio", "Enviamos tu publicidad a 50.000 correos de Bolivia por solo Bs. 300. Aumenta tus ventas ya. Promoción por tiempo limitado, contáctanos."),
    ("SPAM", "Préstamo inmediato", "¿Necesitas efectivo hoy? Préstamos de hasta Bs. 10.000 sin garantía ni trámites, aprobación en minutos. Solicítalo ahora mismo."),
    ("PHISHING", "Seguridad de su cuenta", "Hemos bloqueado su cuenta por seguridad. Para reactivarla ingrese ahora a http://reactivar-cuenta.example/login e introduzca su usuario y contraseña."),
    ("PHISHING", "Notificación de su banca en línea", "Su acceso a la banca en línea caduca hoy. Actualice su clave y los datos de su tarjeta en http://banca-segura.example/actualizar para no perder el servicio."),
    ("PHISHING", "Pago rechazado", "No pudimos cobrar su suscripción. Confirme su método de pago ingresando los datos de su tarjeta en http://pagos-cliente.example/suscripcion en las próximas 24 horas."),
    ("PHISHING", "Su paquete no fue entregado", "El courier no pudo entregar su paquete. Pague Bs. 25 de tasa en http://envio-pendiente.example/tasa con su tarjeta para reprogramar la entrega."),
    ("PHISHING", "Aviso de Impuestos", "Se detectaron inconsistencias en su declaración. Regularice ahora ingresando su NIT y clave en http://impuestos-regulariza.example/ o su cuenta será bloqueada."),
    ("PHISHING", "Favor urgente del gerente", "Necesito que envíes hoy mismo una transferencia de Bs. 8.000 a una cuenta que te indicaré. Es confidencial, no llames, estoy en una reunión."),
]
if __name__ == "__main__":
    for a in sys.argv[1:]:
        nombre, ruta = a.split("=", 1)
        m = cargar_multiclase(ruta, permitir_ensayo=True)
        ok = ab = 0
        errs = []
        for real, asunto, texto in S:
            r = m.clasificar(asunto, texto)
            c = r["categoria"] or "ABSTIENE"
            ok += c == real
            ab += c == "ABSTIENE"
            if c != real:
                errs.append(f"{real}->{c}({asunto[:28]})")
        print(f"{nombre}: acierto {ok}/{len(S)}, abstenciones {ab}; fallos: {'; '.join(errs) or 'ninguno'}")
