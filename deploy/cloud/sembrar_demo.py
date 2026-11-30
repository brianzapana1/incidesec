#!/usr/bin/env python3
"""Siembra una organizacion de DEMOSTRACION con datos 100 % sinteticos usando solo la API publica de IncideSec (sin tocar la base de datos ni su estructura, D-DB-58).

  INCIDESEC_DEMO_ADMIN_PASSWORD=<clave del administrador> python deploy/cloud/sembrar_demo.py \
      --url https://<su-servicio>.onrender.com --dominio <dominio-de-la-organizacion> --correo-admin <correo-del-administrador> \
      [--evaluadores 2] [--salida <carpeta-fuera-del-repo>] [--simular]

Que crea (todo marcado «[DEMO]» y sintetico; nada se presenta como ataque real):
  - dos roles de menor alcance: EVALUADOR_LECTURA (solo permisos *_LEER) y EVALUADOR_OPERATIVO (lectura + registrar/seguir incidentes + evaluar riesgo);
  - N cuentas de evaluador con contrasena aleatoria, escritas en <salida>/credenciales-demo.txt (modo 600) y NUNCA impresas ni versionadas;
  - 8 incidentes de ejemplo en distintos estados (NUEVO ... CERRADO, FALSO_POSITIVO) con seguimientos, y la asignacion de responsable;
  - evaluaciones de riesgo SOLO si la organizacion ya tiene un modelo vigente (este script no carga ni inventa modelos de riesgo).
Es idempotente: si ya existen incidentes «[DEMO]» o los roles, los reutiliza y no duplica. Con --simular imprime lo que haria sin escribir nada.
No crea SUPERADMIN, no exporta datos de ninguna otra base y no usa credenciales publicadas.
"""
from __future__ import annotations

import argparse
import json
import os
import secrets
import stat
import sys
import urllib.error
import urllib.request
from pathlib import Path

LECTURA = "_LEER"
OPERATIVOS = ("INCIDENTES_CREAR", "INCIDENTES_SEGUIMIENTO", "RIESGOS_EVALUAR")

INCIDENTES = [  # (titulo, descripcion, estados por los que pasa, seguimiento, riesgo (P, I) o None)
    ("[DEMO] Correo sospechoso a contabilidad", "Dato sintetico: un empleado de contabilidad recibio un mensaje que simula ser de un proveedor y pide actualizar datos de pago.",
     ["EN_REVISION", "EN_TRATAMIENTO"], "Se pidio al empleado no responder y se notifico a la persona responsable de TI.", (4, 4)),
    ("[DEMO] Intento de acceso fuera de horario", "Dato sintetico: se detectaron varios intentos de inicio de sesion fallidos sobre la cuenta de un administrador durante la madrugada.",
     ["EN_REVISION"], "Se revisaron los registros de acceso; sin acceso exitoso.", (3, 3)),
    ("[DEMO] Portatil extraviado", "Dato sintetico: un portatil de trabajo no regreso a la oficina tras una visita a un cliente.", ["EN_REVISION", "EN_TRATAMIENTO", "CERRADO"],
     "Se bloqueo la sesion remota y se cambiaron las contrasenas asociadas.", (2, 4)),
    ("[DEMO] Alerta de antivirus en equipo de ventas", "Dato sintetico: el antivirus reporto un archivo adjunto bloqueado en un equipo del area de ventas.", ["EN_REVISION", "FALSO_POSITIVO"],
     "Tras revisar el archivo se confirmo que era una plantilla legitima.", None),
    ("[DEMO] Carpeta compartida con permisos amplios", "Dato sintetico: una carpeta con documentos internos estaba accesible para todo el personal.", ["EN_REVISION", "EN_TRATAMIENTO"],
     "Se restringieron los permisos y se documento la lista de personas autorizadas.", (3, 3)),
    ("[DEMO] Copia de respaldo no verificada", "Dato sintetico: al revisar el procedimiento de respaldos no hay prueba reciente de restauracion.", ["EN_REVISION"],
     "Se programo una prueba de restauracion.", (2, 3)),
    ("[DEMO] Correo enviado al destinatario equivocado", "Dato sintetico: se envio una cotizacion con precios internos a una direccion incorrecta.", [], "", None),
    ("[DEMO] Sitio web con certificado por vencer", "Dato sintetico: el certificado del sitio institucional vence en menos de dos semanas.", ["EN_REVISION", "EN_TRATAMIENTO", "CERRADO"],
     "Se renovo el certificado y se anoto la fecha del proximo vencimiento.", (1, 2)),
]


class Cliente:
    """Cliente minimo con jar de cookies manual (las cookies Secure no viajan por http) y las cabeceras que exige la API (Origin y X-XSRF-TOKEN)."""

    def __init__(self, url: str, simular: bool):
        self.url, self.cookies, self.simular = url.rstrip("/"), {}, simular

    def _cab(self, escribe: bool) -> dict:
        h = {"Content-Type": "application/json", "Origin": self.url, "Accept": "application/json"}
        if self.cookies:
            h["Cookie"] = "; ".join(f"{k}={v}" for k, v in self.cookies.items())
        if escribe and "XSRF-TOKEN" in self.cookies:
            h["X-XSRF-TOKEN"] = self.cookies["XSRF-TOKEN"]
        return h

    def pedir(self, metodo: str, ruta: str, cuerpo=None, esperado=(200, 201, 204)):
        if self.simular and metodo != "GET" and ruta != "/api/auth/login":
            print(f"  [simulado] {metodo} {ruta}")
            return {}
        datos = json.dumps(cuerpo).encode() if cuerpo is not None else None
        req = urllib.request.Request(self.url + ruta, data=datos, method=metodo, headers=self._cab(metodo != "GET"))
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                for c in r.headers.get_all("Set-Cookie") or []:
                    k, _, v = c.split(";", 1)[0].partition("=")
                    self.cookies[k] = v
                texto = r.read().decode() or "{}"
                return json.loads(texto)
        except urllib.error.HTTPError as e:
            if e.code in esperado:
                return {}
            codigo = ""
            try:
                codigo = json.loads(e.read().decode()).get("codigo", "")
            except Exception:  # cuerpo no JSON: se informa solo el estado
                pass
            raise SystemExit(f"{metodo} {ruta} -> HTTP {e.code} {codigo}")


def items(r):
    """La API devuelve a veces una lista y a veces una pagina {contenido: [...]}."""
    return r if isinstance(r, list) else r.get("contenido", [])


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--url", required=True)
    p.add_argument("--dominio", required=True)
    p.add_argument("--correo-admin", required=True)
    p.add_argument("--evaluadores", type=int, default=2)
    p.add_argument("--salida", default=".")
    p.add_argument("--simular", action="store_true")
    a = p.parse_args(argv)
    clave = os.environ.get("INCIDESEC_DEMO_ADMIN_PASSWORD", "")
    if not clave:
        sys.exit("Defina INCIDESEC_DEMO_ADMIN_PASSWORD (no se acepta por argumento: quedaria en el historial).")
    if not 0 <= a.evaluadores <= 10:
        sys.exit("--evaluadores debe estar entre 0 y 10")
    salida = Path(a.salida).resolve()
    repo = Path(__file__).resolve().parents[2]
    if repo in salida.parents or salida == repo:
        sys.exit("--salida debe estar FUERA del repositorio: contendra contrasenas.")
    c = Cliente(a.url, a.simular)
    c.pedir("POST", "/api/auth/login", {"dominio": a.dominio, "correo": a.correo_admin, "password": clave})
    yo = c.pedir("GET", "/api/auth/me")
    if not yo.get("permisos"):
        sys.exit("La sesion no tiene permisos: revise dominio, correo y contrasena (o MFA pendiente).")
    resp = c.pedir("GET", "/api/admin/permisos")
    permisos = {x["codigo"] for x in items(resp)}
    todos = sorted(permisos)
    lectura = [x for x in todos if x.endswith(LECTURA)]
    operativo = sorted(set(lectura) | {x for x in OPERATIVOS if x in permisos})
    resp = c.pedir("GET", "/api/admin/roles")
    roles = {r["codigo"]: r for r in items(resp)}
    ids = {}
    for codigo, nombre, perms in (("EVALUADOR_LECTURA", "Evaluador (solo lectura) [DEMO]", lectura), ("EVALUADOR_OPERATIVO", "Evaluador (operativo) [DEMO]", operativo)):
        if codigo in roles:
            ids[codigo] = roles[codigo]["id"]
            print(f"rol {codigo}: ya existe")
        else:
            r = c.pedir("POST", "/api/admin/roles", {"codigo": codigo, "nombre": nombre, "permisos": perms})
            ids[codigo] = r.get("id")
            print(f"rol {codigo}: creado con {len(perms)} permisos")
    if a.evaluadores and not a.simular:
        salida.mkdir(parents=True, exist_ok=True)
        archivo = salida / "credenciales-demo.txt"
        lineas = []
        existentes = {u["correo"] for u in items(c.pedir("GET", "/api/admin/usuarios?tamano=100"))}
        for n in range(1, a.evaluadores + 1):
            correo = f"evaluador{n}@{a.dominio}"
            if correo in existentes:
                print(f"usuario {correo}: ya existe (su contrasena no se cambia)")
                continue
            pw = secrets.token_urlsafe(18)
            c.pedir("POST", "/api/admin/usuarios", {"correo": correo, "nombre": f"Evaluador {n} [DEMO]", "password": pw, "rolIds": [ids["EVALUADOR_OPERATIVO"]]})
            lineas.append(f"{correo}\t{pw}\n")
            print(f"usuario {correo}: creado")
        if lineas:
            with open(archivo, "a", encoding="utf-8") as f:
                f.writelines(lineas)
            os.chmod(archivo, stat.S_IRUSR | stat.S_IWUSR)
            print(f"contrasenas guardadas en {archivo} (no se imprimen; entreguelas por un canal privado y pida cambiarlas al primer acceso)")
    existentes = {i["titulo"] for i in items(c.pedir("GET", "/api/incidentes?tamano=100"))}
    modelo = c.pedir("GET", "/api/riesgos/modelo", esperado=(404, 409, 422))
    hay_modelo = bool(modelo.get("id"))
    for titulo, desc, estados, seg, riesgo in INCIDENTES:
        if titulo in existentes:
            print(f"incidente '{titulo[:40]}…': ya existe")
            continue
        inc = c.pedir("POST", "/api/incidentes", {"titulo": titulo, "descripcion": desc})
        iid = inc.get("id")
        for e in estados:
            c.pedir("PATCH", f"/api/incidentes/{iid}/estado", {"estado": e, "detalle": "[DEMO] cambio de estado de ejemplo"})
        if seg:
            c.pedir("POST", f"/api/incidentes/{iid}/acciones", {"tipo": "SEGUIMIENTO", "detalle": f"[DEMO] {seg}"})
        if riesgo and hay_modelo:
            c.pedir("POST", f"/api/riesgos/incidentes/{iid}/evaluaciones", {"probabilidad": riesgo[0], "impacto": riesgo[1], "justificacion": "[DEMO] valoracion de ejemplo sobre datos sinteticos"})
        print(f"incidente '{titulo[:40]}…': creado ({estados[-1] if estados else 'NUEVO'})")
    if not hay_modelo:
        print("riesgos: la organizacion no tiene un modelo de riesgo vigente; no se crearon evaluaciones (este script no inventa modelos).")


if __name__ == "__main__":
    main()
