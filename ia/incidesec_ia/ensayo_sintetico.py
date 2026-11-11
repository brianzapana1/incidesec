"""Generador de un dataset SINTETICO DE ENSAYO (formato v2) para demostrar que el pipeline funciona de punta a punta.

NO es un corpus: frases de plantilla inventadas por el autor del codigo, todas marcadas tipo_ejemplo=SINTETICO_PRUEBA y corpus=ENSAYO.
Las cifras obtenidas con el NO son resultados cientificos (las plantillas hacen la tarea artificialmente facil).
Cada plantilla es un grupo_escenario: sus variantes nunca se reparten entre particiones (demuestra la particion sin fuga).

  python -m incidesec_ia.ensayo_sintetico --salida <dir> [--semilla 42] [--variantes 4]"""
from __future__ import annotations

import argparse
import csv
import json
import random
from pathlib import Path

from .esquema import COLUMNAS_V2
from .importar import sha256_archivo

RELLENOS = {
    "area": ["contabilidad", "ventas", "almacen", "gerencia", "recursos humanos", "soporte"],
    "equipo": ["PC-CAJA-01", "LAPTOP-VENTAS-3", "SRV-ARCHIVOS", "PC-GERENCIA", "NB-ALMACEN-2"],
    "banco": ["el banco", "la entidad financiera", "el proveedor de pagos", "la billetera movil"],
    "cantidad": ["40", "120", "300", "850", "1500"],
    "hora": ["02:10", "03:45", "23:30", "04:05", "01:20"],
}
# (estado, categoria, fuente, plantillas). Texto en espanol, dominios .invalid (RFC 2606), sin datos reales.
PLANTILLAS = [
    ("CATEGORIA_CONOCIDA", "PHISHING", "CORREO", [
        "Llego un correo que dice ser de {banco} y pide confirmar la clave en un enlace de pago.invalid; una persona de {area} hizo clic.",
        "Mensaje urgente suplanta al gerente y solicita una transferencia a una cuenta nueva antes del cierre; lo recibio {area}.",
        "Aviso falso de suspension de cuenta pide ingresar usuario y contrasena en portal-seguro.invalid; reportado por {area}.",
        "Correo con factura falsa enlaza a un formulario que pide credenciales del correo corporativo de {area}.",
        "Remitente parecido al de {banco} pide actualizar datos de tarjeta en un sitio externo; lo detecto {area}.",
        "Se recibio un correo de premio que pide datos personales y numero de cuenta a empleados de {area}."]),
    ("CATEGORIA_CONOCIDA", "MALWARE", "WAZUH", [
        "El antivirus de {equipo} bloqueo un ejecutable que intento cifrar archivos de la carpeta compartida.",
        "Se detecto un troyano en {equipo} que se comunica con un servidor externo cada pocos minutos.",
        "Defender puso en cuarentena una macro maliciosa de un documento de Office abierto en {equipo}.",
        "Proceso desconocido en {equipo} modifico el registro de inicio y crea copias de si mismo.",
        "Ransomware detectado en {equipo}: aparecieron archivos con extension cambiada y una nota de rescate.",
        "Wazuh alerto sobre spyware que captura pulsaciones de teclado en {equipo}."]),
    ("CATEGORIA_CONOCIDA", "ACCESO_NO_AUTORIZADO", "WAZUH", [
        "Se registraron {cantidad} intentos fallidos de inicio de sesion en {equipo} desde una misma direccion en pocos minutos.",
        "Inicio de sesion exitoso en {equipo} a las {hora} con una cuenta de {area} cuyo titular estaba de vacaciones.",
        "Se creo una cuenta de administrador nueva en {equipo} sin solicitud registrada.",
        "Una cuenta de {area} obtuvo privilegios de administrador local en {equipo} sin autorizacion.",
        "Acceso por escritorio remoto a {equipo} a las {hora} desde un pais donde la empresa no opera.",
        "Uso de credenciales robadas para entrar al correo de {area} desde un dispositivo desconocido."]),
    ("CATEGORIA_CONOCIDA", "USO_INDEBIDO_DE_DATOS", "CORREO", [
        "Una persona de {area} envio por error la planilla de sueldos a toda la lista de clientes.",
        "Un empleado de {area} copio la base de clientes a una memoria USB personal antes de renunciar.",
        "Se compartio un enlace publico a la carpeta de contratos de {area} con un tercero no autorizado.",
        "Personal de {area} reenvio datos de tarjetas de clientes a su correo personal.",
        "Un trabajador de {area} publico en redes sociales una captura con datos de clientes.",
        "Desde {area} se adjunto el listado de proveedores con cuentas bancarias a un correo equivocado."]),
    ("CATEGORIA_CONOCIDA", "VULNERABILIDAD_CONFIGURACION", "WAZUH", [
        "El escaneo mostro que {equipo} usa una version del servicio de archivos con falla conocida; no hay senales de explotacion.",
        "La evaluacion de configuracion de {equipo} indica el firewall desactivado y contrasenas sin caducidad.",
        "{equipo} tiene el puerto de escritorio remoto expuesto a internet sin restriccion; no se observaron accesos.",
        "Se encontro en {equipo} un certificado vencido y el protocolo SMB1 habilitado.",
        "Wazuh SCA reporta en {equipo} cuentas sin contrasena y permisos amplios en carpetas del sistema.",
        "Faltan parches criticos del sistema operativo en {equipo} segun el inventario de vulnerabilidades."]),
    ("CATEGORIA_CONOCIDA", "EVENTO_BENIGNO", "WAZUH", [
        "La alerta de archivo sospechoso en {equipo} correspondia al instalador legitimo de contabilidad, verificado con el proveedor.",
        "Los inicios de sesion de madrugada en {equipo} eran la tarea programada de respaldo, confirmada por soporte.",
        "El cambio de archivos del sistema en {equipo} fue la actualizacion mensual autorizada.",
        "El correo marcado como sospechoso por {area} era un aviso real del proveedor, confirmado por telefono.",
        "La conexion externa de {equipo} era la sincronizacion del antivirus con su servidor oficial.",
        "El nuevo usuario en {equipo} lo creo soporte segun la solicitud registrada de {area}."]),
    ("EVIDENCIA_INSUFICIENTE", "", "CORREO", [
        "Se reporta un problema de seguridad en {area}; no se dan mas detalles.",
        "Algo raro paso con {equipo} ayer.",
        "Hubo una alerta pero no se sabe de que tipo.",
        "Un cliente dice que vio datos extranos; {area} no confirma nada."]),
    ("FUERA_DE_ALCANCE", "", "CORREO", [
        "Un corte de energia apago {equipo} durante dos horas.",
        "Se robaron una impresora del deposito de {area}.",
        "Una inundacion dano los papeles archivados de {area}.",
        "El proveedor de internet tuvo una caida general en la ciudad."]),
]


def generar(semilla: int = 42, variantes: int = 4) -> list[dict]:
    rng = random.Random(semilla)
    filas, n = [], 0
    for estado, categoria, fuente, textos in PLANTILLAS:
        for t_i, plantilla in enumerate(textos):
            grupo = f"ENS-{estado[:3]}-{categoria or 'NA'}-{t_i:02d}"
            for v in range(variantes):
                n += 1
                texto = plantilla.format(**{k: rng.choice(vs) for k, vs in RELLENOS.items()})
                filas.append({"id_ejemplo": f"ENS-{n:04d}", "texto": texto, "etiqueta": categoria, "estado": estado, "fuente": fuente,
                              "tipo_ejemplo": "SINTETICO_PRUEBA", "corpus": "ENSAYO",
                              "procedencia": f"ensayo_sintetico.py semilla={semilla} plantilla={t_i} variante={v}", "grupo_escenario": grupo})
    return filas


def escribir(salida, semilla: int = 42, variantes: int = 4) -> dict:
    salida = Path(salida)
    salida.mkdir(parents=True, exist_ok=True)
    filas = generar(semilla, variantes)
    ruta = salida / "dataset_ensayo_v2.csv"
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(COLUMNAS_V2), lineterminator="\n")
        w.writeheader()
        w.writerows(filas)
    sha = sha256_archivo(ruta)
    cfg = {"nombre": "ensayo-sintetico", "dataset": ruta.name, "sha256_dataset": sha, "semillas": [42, 7, 1234], "cv_pliegues": 5,
           "criterio_abstencion": {"riesgo_max": 0.2}, "bootstrap": 1000, "version_modelo": "ensayo-sintetico-0",
           "aviso": "Configuracion de ENSAYO: solo demuestra el pipeline."}
    (salida / "config_ensayo.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")
    return {"filas": len(filas), "sha256": sha, "dataset": str(ruta), "config": str(salida / "config_ensayo.json")}


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--salida", required=True)
    p.add_argument("--semilla", type=int, default=42)
    p.add_argument("--variantes", type=int, default=4)
    a = p.parse_args(argv)
    r = escribir(a.salida, a.semilla, a.variantes)
    print(f"OK filas={r['filas']} sha256={r['sha256']} (SINTETICO_PRUEBA: no es un corpus)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
