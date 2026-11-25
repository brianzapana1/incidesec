"""Backend SIMULADO de IncideSec para validar F5 en laboratorio (NO es IncideSec real; solo loopback).

Uso: python3 -I backend_simulado_f5.py PUERTO ARCHIVO_REGISTRO
- Responde la API del colector de correo con listas vacias de politicas, ordenes y contenido.
- POST /api/ingesta/correo: devuelve REGISTRADA para cada evento y anota el lote recibido (JSON por linea).
- Registra si llego la cabecera X-Incidesec-Api-Key, NUNCA su valor.
Termina con SIGTERM (lo detiene el guion que lo arranco).
"""
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

PUERTO = int(sys.argv[1])
REGISTRO = sys.argv[2]
BASE = "/api/ingesta/correo"


class Manejador(BaseHTTPRequestHandler):
    def responder(self, codigo, cuerpo):
        datos = json.dumps(cuerpo).encode()
        self.send_response(codigo)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(datos)))
        self.end_headers()
        self.wfile.write(datos)

    def do_GET(self):
        respuestas = {BASE + "/politicas": {"despliegues": []}, BASE + "/ordenes": {"ordenes": []},
                      BASE + "/ordenes/contenido": {"solicitudes": []}}
        if self.path in respuestas:
            self.responder(200, respuestas[self.path])
        else:
            self.responder(404, {"codigo": "NO_ENCONTRADO"})

    def do_POST(self):
        largo = int(self.headers.get("Content-Length") or 0)
        cuerpo = json.loads(self.rfile.read(largo) or b"{}")
        if self.path != BASE:
            self.responder(404, {"codigo": "NO_ENCONTRADO"})
            return
        eventos = cuerpo.get("eventos", [])
        with open(REGISTRO, "a", encoding="utf-8") as f:
            f.write(json.dumps({"clave_presente": bool(self.headers.get("X-Incidesec-Api-Key")),
                                "idempotenciaClave": cuerpo.get("idempotenciaClave"), "eventos": eventos}) + "\n")
        self.responder(200, {"estado": "COMPLETADA", "resultados": [{"indice": i, "resultado": "REGISTRADA"} for i in range(len(eventos))]})

    def log_message(self, *_):  # sin registro por peticion
        pass


HTTPServer(("127.0.0.1", PUERTO), Manejador).serve_forever()
