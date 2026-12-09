"""S112: igual que evaluar_s111 mas la bateria de REGRESION de 16 correos fisicos del propietario (L07, L15, L16, S03-S12, P03-P11, P06).
Esos 16 son de REGRESION: NO se usan para entrenar ni para elegir; las etiquetas PHISHING son descripciones benignas de simulaciones (no phishing real).
Uso (desde ia/): python datos/propio/evaluar_s112.py <salida.md> nombre=ruta_modelo ... [--barrido nombre]"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import evaluar_s111 as e  # noqa: E402

L, S, P = "LEGITIMO", "SPAM", "PHISHING"
R = {
    "L07": (L, "Oferta recibida del proveedor", "Buenos días. La oferta de material de oficina que solicitamos ayer está dentro del presupuesto. Revisaremos la propuesta en la reunión del viernes antes de aprobarla."),
    "L15": (L, "Delivery schedule", "Hello, the delivery is scheduled for Thursday morning. Please confirm the warehouse opening time. Thank you."),
    "L16": (L, "Project update", "Hi team, I finished the monthly report and will discuss the results at our next meeting. Best regards."),
    "S03": (S, "Paquete turístico en promoción", "¡Escápate de la rutina! Paquetes vacacionales para miles de clientes. Tarifas promocionales, descuentos y cupos limitados. Difunde esta oferta entre tus contactos."),
    "S04": (S, "Catálogo de cursos en oferta", "Tenemos cientos de cursos con descuentos especiales para nuevos compradores. Aprovecha la promoción de temporada y recomienda nuestro catálogo a toda tu lista de contactos."),
    "S05": (S, "Promoción de productos para el hogar", "Anuncio comercial distribuido a nuestra lista de correos: muebles y electrodomésticos en liquidación. Ofertas por volumen y promociones para toda la familia."),
    "S07": (S, "Boletín publicitario no solicitado", "Presentamos nuestro catálogo semanal de productos de belleza y accesorios. Grandes descuentos por temporada. Este anuncio se distribuye masivamente a direcciones comerciales."),
    "S08": (S, "Publicidad de servicios de impresión", "Ofrecemos impresión de folletos, tarjetas y carteles con descuentos de lanzamiento. Este mensaje promocional se envía a múltiples empresas sin solicitud previa."),
    "S09": (S, "Anuncio: venta de equipos", "Computadoras y accesorios con rebajas especiales. Aprovecha nuestro catálogo de temporada y comparte este mensaje publicitario con todos tus contactos."),
    "S12": (S, "Seasonal promotion", "Mass promotional announcement: huge discounts on home accessories this week. Share this advertisement with your entire contact list."),
    "P03": (P, "Alerta ficticia de acceso desconocido", "Simulación de phishing: el aviso inventa un inicio de sesión extraño y utiliza presión para que el usuario revele un código de autenticación. No se solicita ningún código real."),
    "P06": (P, "Aviso de nómina ficticio", "Simulación: un mensaje imita al área de personal y pide confirmar datos confidenciales para evitar un supuesto retraso de la nómina. No proporcionar ningún dato."),
    "P07": (P, "Verificación bancaria de laboratorio", "Ejercicio benigno: un aviso se hace pasar por un banco ficticio y amenaza con bloquear la cuenta si no se revelan datos de acceso. No incluye instrucciones operativas ni enlace."),
    "P08": (P, "Falsa actualización de seguridad", "Simulación de phishing: un aviso afirma que la cuenta está desactualizada y que el usuario debe entregar sus credenciales a un supuesto técnico. Es un caso de entrenamiento sin solicitud real."),
    "P11": (P, "Solicitud de datos de acceso ficticia", "Simulación interna: una identidad falsa se presenta como el equipo de sistemas y pide datos de autenticación para una supuesta auditoría. Ningún dato debe ser enviado."),
}
e.CASOS.clear()
for k, v in R.items():
    e.CASOS["REG-" + k] = v

if __name__ == "__main__":
    e.main()
