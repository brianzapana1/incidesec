"""Prueba FUNCIONAL SUPLEMENTARIA de F8 (D-F8-SUPL-01): tres mensajes legitimos en espanol, SINTETICOS e inventados, enviados a un SMTP propio ya en marcha.
NO sustituye ni corrige los resultados del guion original (validar-f8-real.sh) y NO es una medicion de eficacia: se identificaron DESPUES de ver que la cascada
actual los acepta (docs/ia/casos/bateria_exploratoria_ia1.py), asi que solo sirven para comprobar el camino de entrega fisica, retencion y liberacion
cuando IA 1 (TF-IDF+LinearSVC) clasifica LEGITIMO. Si IA 1 se abstiene el mensaje queda INCIERTA (no se entrega) y asi se informa; Nexo solo explica. Dominios .invalid; no se abre ningun enlace.
Uso:  python3 -I escenarios_f8_suplementarios.py PUERTO SALIDA_TSV [REMITENTE_DE_POLITICA]
  PUERTO: el del SMTP en marcha (p. ej. 2530). REMITENTE_DE_POLITICA (opcional): remitente que una politica RETENER publicada en React debe retener
  (por ejemplo ana@bueno.test): se envia ademas el caso 'retener-politica' (mismo texto legitimo) para comprobar que la politica se respeta aunque IA 1 diga LEGITIMO.
Salida: 'caso<TAB>respuesta<TAB>idCola'. Codigo 0 si todos reciben 250."""
import re
import smtplib
import sys

PUERTO, SALIDA = int(sys.argv[1]), sys.argv[2]
RETENER = sys.argv[3] if len(sys.argv) > 3 else None
CAB = "From: {de}\r\nTo: buzon@lab.invalid\r\nDate: Fri, 27 Nov 2026 10:00:00 -0400\r\nMessage-ID: <{caso}@lab.invalid>\r\nSubject: {asunto}\r\n"
CASOS = [
    ("supl-cambio-horario", "dir@bueno.test", "Cambio de horario",
     "Estimados colegas, el taller de capacitacion se traslada a las 15:00 del martes en el auditorio. Por favor confirmen su asistencia."),
    ("supl-contrato", "legal@bueno.test", "Consulta sobre el contrato",
     "Buenas tardes, quisiera consultar la clausula quinta del contrato de arrendamiento antes de firmarlo. Quedo atento a su respuesta."),
    ("supl-vacaciones", "rrhh@bueno.test", "Vacaciones",
     "Les aviso que estare de vacaciones del 2 al 13 de diciembre. Para urgencias escriban a Carlos. Gracias."),
]
if RETENER:
    CASOS.append(("supl-retener-politica", RETENER, "Cambio de horario", CASOS[0][3]))

fallos = 0
with open(SALIDA, "w", encoding="ascii") as f:
    for caso, de, asunto, cuerpo in CASOS:
        s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=30)
        s.ehlo("cliente.test")
        s.mail(de)
        s.rcpt("buzon@lab.invalid")
        codigo, texto = s.data(CAB.format(de=de, caso=caso, asunto=asunto) + "\r\n" + cuerpo + "\r\n")
        s.quit()
        linea = texto.decode(errors="replace")
        m = re.search(r"queued as ([0-9A-Z]{20})", linea)
        print(("OK    " if codigo == 250 else "FALLO ") + caso + " -> " + str(codigo) + " " + linea)
        fallos += 0 if codigo == 250 and m else 1
        f.write(caso + "\t" + str(codigo) + "\t" + (m.group(1) if m else "-") + "\n")
sys.exit(1 if fallos else 0)
