"""S111: sonda de 24 mensajes en espanol escritos a mano DESPUES de entrenar H-C/H-E (n=24, NO validacion; un solo autor). Cortos, informales, sin tildes, con palabras que tambien
aparecen en spam/phishing. Uso (desde ia/): python datos/propio/sonda_nueva_s111.py nombre=ruta_modelo ..."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase  # noqa: E402

S = [
    ("LEGITIMO", "Reporte semanal", "Hola Ana, te paso el reporte semanal de produccion. Avisame si falta algun dato."),
    ("LEGITIMO", "Pago a proveedores", "Buenos dias, confirmo que el pago a proveedores se realizo ayer. Adjunto el comprobante del banco."),
    ("LEGITIMO", "reunion de directorio", "estimados, la reunion de directorio sera el jueves a las 9. por favor traigan los balances"),
    ("LEGITIMO", "Re: oferta de alquiler", "Estimada señora Quispe, le envío nuestra oferta de alquiler del local para su evaluación. Quedamos atentos."),
    ("LEGITIMO", "Urgente firma de contrato", "Dr. Rojas, necesitamos su firma en el contrato antes del miercoles. Gracias por su pronta atencion."),
    ("LEGITIMO", "Planilla de sueldos", "Buenas tardes, adjunto la planilla de sueldos del mes para su aprobacion. Saludos, Contabilidad"),
    ("LEGITIMO", "Visita tecnica", "Le confirmo la visita tecnica para el martes por la mañana. El tecnico llevara el equipo de medicion."),
    ("LEGITIMO", "gracias", "gracias por la informacion, ya la revise y todo esta correcto"),
    ("LEGITIMO", "Solicitud de vacaciones", "Estimado jefe, solicito mis vacaciones del 15 al 22 de diciembre. Dejo todo al dia. Gracias."),
    ("LEGITIMO", "Consulta de saldo", "Buenas tardes, quisiera consultar el saldo pendiente de mi cuenta con la empresa. Muchas gracias."),
    ("LEGITIMO", "Entrega de mercaderia", "Le informamos que la mercaderia llegara el lunes a su almacen en El Alto. Favor tener personal para descargar."),
    ("LEGITIMO", "Informe de gastos", "hola carlos, adjunto el informe de gastos de la comision. cualquier duda me dices"),
    ("SPAM", "SUPER PROMO", "¡¡SUPER PROMO!! Compra 2 y llévate 3, solo por hoy. Entra ya y aprovecha antes que se acabe."),
    ("SPAM", "gana premios", "Participa y gana un viaje gratis, solo responde este mensaje. Ultimos cupos, no pierdas esta oportunidad."),
    ("SPAM", "Dinero rapido", "Consigue dinero rapido sin salir de casa, resultados garantizados. Escribenos ahora."),
    ("SPAM", "Descuento en celulares", "Celulares nuevos con 60% de descuento, envio gratis a todo el pais, oferta limitada."),
    ("SPAM", "Invierte ya", "Invierte Bs. 500 y recibe Bs. 1000 en una semana, sistema garantizado, ultimos lugares."),
    ("SPAM", "Cupon gratis", "Tienes un cupon gratis de Bs. 100 para tus compras, activalo ahora antes de que venza."),
    ("PHISHING", "Cuenta bloqueada", "Su cuenta fue bloqueada. Ingrese a http://reactivar.example/acceso y confirme su clave para recuperarla."),
    ("PHISHING", "Verifique su identidad", "Para continuar usando su cuenta verifique su identidad ahora en http://verificar-id.example con su usuario y contraseña."),
    ("PHISHING", "Pago pendiente de envio", "Su envio esta detenido, pague Bs. 30 en http://aduana-pago.example para recibirlo."),
    ("PHISHING", "Actualice su banca", "Su banca digital sera desactivada hoy. Actualice sus datos en http://banco-actualiza.example"),
    ("PHISHING", "Alerta de seguridad", "Detectamos un acceso desde otro pais. Cambie su contraseña ahora en http://seguridad-cuenta.example"),
    ("PHISHING", "Urgente del director", "Necesito que me envies hoy los datos de la cuenta de la empresa y hagas un deposito urgente, es confidencial."),
]
if __name__ == "__main__":
    for a in sys.argv[1:]:
        nombre, ruta = a.split("=", 1)
        m = cargar_multiclase(ruta, permitir_ensayo=True)
        ok = ab = 0
        mal = []
        por = {"LEGITIMO": [0, 0, 0], "SPAM": [0, 0, 0], "PHISHING": [0, 0, 0]}
        for real, asunto, texto in S:
            c = m.clasificar(asunto, texto)["categoria"] or "ABSTIENE"
            por[real][0] += 1
            por[real][1] += c == real
            por[real][2] += c == "ABSTIENE"
            if c != real:
                mal.append(f"{real[:3]}->{c[:4]}({asunto[:18]})")
        tot = sum(v[1] for v in por.values())
        print(f"{nombre}: acierto {tot}/{len(S)} | " + " ".join(f"{k[:3]} {v[1]}/{v[0]} (abst {v[2]})" for k, v in por.items()) + " | fallos: " + "; ".join(mal))
