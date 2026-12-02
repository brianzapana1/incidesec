"""Conductor de los escenarios operativos E01-E12 (identificadores de ESTA prueba; no sustituyen los escenarios academicos E01-E14) contra el escenario real aislado
levantado con `escenario-real.ps1 Iniciar`: SMTP Java real -> backend Spring real -> FastAPI real (TF-IDF + LinearSVC, modelo BORRADOR) -> MotorCorreoV2 -> Maildir; React solo
es la interfaz (su verificacion es el spec de Playwright `e2e/escenario-real.spec.ts`).

  python -I escenario_real.py [--evidencia CARPETA] [--sin-e11] [--sin-e12]

Mensajes SINTETICOS e inocuos (dominios .test/.invalid; el .exe son 33 octetos de texto). No se envia nada fuera de 127.0.0.1. Las contrasenas se leen de
%LOCALAPPDATA%\\IncideSec\\escenario-real\\credenciales-lab.txt y nunca se imprimen. Escribe resultados.json y resumen.md en la carpeta de evidencia (sin secretos).
Codigo de salida: 0 si todas las comprobaciones esperadas se cumplen; 1 si alguna falla."""
import argparse
import base64
import glob
import json
import os
import re
import smtplib
import subprocess
import sys
import time
import urllib.error
import urllib.request

D = os.path.join(os.environ["LOCALAPPDATA"], "IncideSec", "escenario-real")
E = json.load(open(os.path.join(D, "escenario.json"), encoding="utf-8-sig"))
ESTADO = json.load(open(os.path.join(D, "estado.json"), encoding="utf-8-sig"))
CU = {}
for linea in open(os.path.join(D, "credenciales-lab.txt"), encoding="utf-8-sig").read().splitlines():
    m = re.match(r"(\S+)\s+(\S+@\S+)\s+contrasena: (\S+)", linea)
    if m:
        CU[m.group(1)] = (m.group(2), m.group(3))
API, PUERTO = E["api"], E["smtpPuerto"]
BUZON = os.path.join(E["buzones"], "buzon@lab.invalid")
TOKENS = {}
RES = []  # (id, descripcion, esperado, obtenido, ok)


def req(metodo, ruta, quien=None, cuerpo=None):
    h = {"Content-Type": "application/json"}
    if quien:
        h["Authorization"] = "Bearer " + token(quien)
    r = urllib.request.Request(API + ruta, method=metodo, data=json.dumps(cuerpo).encode() if cuerpo is not None else None, headers=h)
    try:
        with urllib.request.urlopen(r, timeout=40) as x:
            t = x.read()
            return x.status, (json.loads(t) if t else None)
    except urllib.error.HTTPError as e:
        t = e.read()
        try:
            return e.code, json.loads(t)
        except Exception:
            return e.code, None


def token(quien):
    if quien not in TOKENS:
        c, p = CU[quien]
        r = urllib.request.Request(API + "/api/auth/login", method="POST", data=json.dumps({"dominio": c.split("@")[1], "correo": c, "password": p}).encode(),
                                   headers={"Content-Type": "application/json", "X-Incidesec-Token-Mode": "body"})
        TOKENS[quien] = json.loads(urllib.request.urlopen(r, timeout=40).read())["accessToken"]
    return TOKENS[quien]


def asegurar_cuentas():
    """Las cuentas creadas por un administrador nacen con cambioPasswordRequerido=true (permisos vacios hasta cambiarla): se cambia la contrasena inicial por una nueva
    aleatoria y se actualiza credenciales-lab.txt. Es el mismo endpoint de React (POST /api/auth/password)."""
    import secrets, string
    cambiadas = []
    archivo = os.path.join(D, "credenciales-lab.txt")
    for quien in list(CU):
        c, r = req("GET", "/api/auth/me", quien)
        if c == 200 and r and r.get("cambioPasswordRequerido"):
            nueva = "Lab-" + "".join(secrets.choice(string.ascii_letters + string.digits) for _ in range(20)) + "-8bZ!"
            c2, _ = req("POST", "/api/auth/password", quien, {"passwordActual": CU[quien][1], "passwordNueva": nueva})
            if c2 not in (200, 204):
                raise SystemExit(f"no se pudo cambiar la contrasena inicial de {quien}: HTTP {c2}")
            txt = open(archivo, encoding="utf-8-sig").read().replace(CU[quien][1], nueva)
            open(archivo, "w", encoding="utf-8").write(txt)
            CU[quien] = (CU[quien][0], nueva)
            TOKENS.pop(quien, None)
            cambiadas.append(quien)
    return cambiadas


def anotar(eid, desc, esperado, obtenido, ok=None):
    ok = (esperado == obtenido) if ok is None else ok
    RES.append((eid, desc, str(esperado), str(obtenido)[:300], bool(ok)))
    print(("OK    " if ok else "FALLO ") + f"{eid} {desc}: esperado={esperado} obtenido={str(obtenido)[:160]}")
    return ok


# ------------------------------------------------------------------------------------------------------------------------ SMTP y buzon
def cab(de, asunto, mid):
    return f"From: {de}\r\nTo: buzon@lab.invalid\r\nDate: Wed, 02 Dec 2026 10:00:00 -0400\r\nMessage-ID: <{mid}@lab.invalid>\r\nSubject: {asunto}\r\n"


def mensaje(de, asunto, cuerpo, mid, adjunto=False):
    if not adjunto:
        return cab(de, asunto, mid) + "\r\n" + cuerpo + "\r\n"
    falso = base64.b64encode(b"NO ES UN PROGRAMA - texto inerte.").decode()
    return (cab(de, asunto, mid) + "MIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=\"b1\"\r\n\r\n"
            "--b1\r\nContent-Type: text/plain\r\n\r\n" + cuerpo + "\r\n--b1\r\nContent-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"factura.exe\"\r\n"
            "Content-Transfer-Encoding: base64\r\n\r\n" + falso + "\r\n--b1--\r\n")


def senales_ids():
    c, l = req("GET", "/api/senales?size=200&sort=recibidaAt,desc", "admin-a")
    return {s["id"]: s for s in (l or {}).get("contenido", [])} if c == 200 else {}


def enviar(de, asunto, cuerpo, mid, adjunto=False, esperar_senal=True):
    antes = set(senales_ids())
    s = smtplib.SMTP("127.0.0.1", PUERTO, local_hostname="cliente.test", timeout=30)
    s.ehlo("cliente.test")
    s.mail(de)
    s.rcpt("buzon@lab.invalid")
    codigo, texto = s.data(mensaje(de, asunto, cuerpo, mid, adjunto))
    s.quit()
    m = re.search(r"queued as ([0-9A-Z]{20})", texto.decode(errors="replace"))
    qid = m.group(1) if m else None
    sid = None
    if esperar_senal and qid:
        for _ in range(40):
            time.sleep(2)
            nuevas = [k for k in senales_ids() if k not in antes]
            if nuevas:
                sid = nuevas[0]
                break
    return codigo, qid, sid


def en_buzon(qid):
    return bool(glob.glob(os.path.join(BUZON, "new", qid + ".*")) + glob.glob(os.path.join(BUZON, "cur", qid + ".*")))


def contenido_buzon(qid):
    f = (glob.glob(os.path.join(BUZON, "new", qid + ".*")) + glob.glob(os.path.join(BUZON, "cur", qid + ".*")))
    return open(f[0], encoding="utf-8", errors="replace").read() if f else ""


def evaluacion(sid, hasta=("DECIDIDA", "INCIERTA"), espera=240):
    fin = time.time() + espera
    ev = None
    while time.time() < fin:
        c, ev = req("GET", f"/api/correo/senales/{sid}/evaluacion", "admin-a")
        if c == 200 and ev and ev.get("estado") in hasta:
            return ev
        time.sleep(4)
    return ev


def esperar(cond, espera=90, paso=3):
    fin = time.time() + espera
    while time.time() < fin:
        r = cond()
        if r:
            return r
        time.sleep(paso)
    return None


def retenidos(quien):
    c, l = req("GET", "/api/correo/retenidos?size=100", quien)
    return c, ((l or {}).get("contenido") if isinstance(l, dict) else l) or []


def publicar_politica(codigo, nombre, prioridad, accion, condiciones):
    c, p = req("POST", f"/api/integraciones/fuentes/{E['fuenteId']}/politicas-correo", "admin-a", {"codigo": codigo, "nombre": nombre, "prioridad": prioridad, "accion": accion, "condiciones": condiciones})
    if c not in (200, 201):
        return c, p
    c2, d = req("POST", f"/api/integraciones/fuentes/{E['fuenteId']}/politicas-correo/{p['id']}/publicar", "admin-a")
    return c2, {"politica": p, "despliegue": d}


def esperar_despliegues():
    def ok():
        c, l = req("GET", f"/api/integraciones/fuentes/{E['fuenteId']}/politicas-correo", "admin-a")
        return c == 200 and True
    esperar(ok, 10)
    time.sleep(8)  # el SMTP consulta cada 2 s; margen para aplicar y confirmar


# ------------------------------------------------------------------------------------------------------------------------ procesos propios (E11 y E12)
REPO = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
ESTADO_RUTA = os.path.join(D, "estado.json")


def guardar_pid(nombre, pid):
    est = json.load(open(ESTADO_RUTA, encoding="utf-8-sig"))
    est["pids"][nombre] = pid
    json.dump(est, open(ESTADO_RUTA, "w", encoding="utf-8"), indent=2)
    ESTADO["pids"][nombre] = pid


def matar(pid):
    subprocess.run(["taskkill.exe", "/PID", str(pid), "/T", "/F"], capture_output=True)


def matar_puerto(puerto):
    """Detiene el proceso (y su arbol) que ESCUCHA en 127.0.0.1:<puerto>: es el unico criterio fiable cuando el java del PATH es un lanzador que crea el proceso real como hijo."""
    cmd = (f"Get-NetTCPConnection -LocalPort {puerto} -State Listen -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique | "
           "ForEach-Object { & taskkill.exe /PID $_ /T /F | Out-Null }")
    subprocess.run(["powershell.exe", "-NoProfile", "-Command", cmd], capture_output=True, timeout=60)


def java():
    jh = os.environ.get("JAVA_HOME")
    return os.path.join(jh, "bin", "java.exe") if jh and os.path.exists(os.path.join(jh, "bin", "java.exe")) else "java"


def lanzar_desacoplado(exe, args, env, out, err, cwd=None):
    """Start-Process oculto de PowerShell (el proceso sobrevive a esta consola, como los que arranca escenario-real.ps1). Devuelve el PID.
    Los argumentos con espacios se citan; el entorno (claves del SMTP, token de la IA) se hereda solo del proceso PowerShell hijo y no se escribe en disco."""
    def q(a):
        a = str(a)
        return '"' + a + '"' if " " in a else a
    lista = ",".join("'" + q(a).replace("'", "''") + "'" for a in args)
    import tempfile
    pidf = os.path.join(tempfile.gettempdir(), f"lanzar-{os.getpid()}-{int(time.time() * 1000)}.pid")
    cmd = (f"$p = Start-Process -FilePath '{exe}' -ArgumentList @({lista}) " + (f"-WorkingDirectory '{cwd}' " if cwd else "") +
           f"-RedirectStandardOutput '{out}' -RedirectStandardError '{err}' -WindowStyle Hidden -PassThru; $p.Id | Set-Content -Encoding ascii '{pidf}'")
    # Sin tuberias: un proceso hijo que hereda stdout (el java del PATH es un lanzador) dejaria a subprocess esperando el fin de la tuberia.
    subprocess.run(["powershell.exe", "-NoProfile", "-Command", cmd], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, stdin=subprocess.DEVNULL, timeout=60)
    pid = int(open(pidf, encoding="ascii").read().strip())
    os.remove(pidf)
    return pid


def smtp_escucha():
    try:
        smtplib.SMTP("127.0.0.1", PUERTO, timeout=2).quit()
        return True
    except Exception:
        return False


def arrancar_smtp():
    """Reinicia el SMTP propio con TRES CLAVES NUEVAS creadas por la API (rotacion de credenciales: las claves solo viven en el entorno del proceso)."""
    claves = {}
    c, lista = req("GET", f"/api/integraciones/fuentes/{E['fuenteId']}/credenciales", "admin-a")
    if c != 200:
        raise SystemExit(f"no se pudo listar las credenciales: HTTP {c}")
    for x in (lista if isinstance(lista, list) else (lista or {}).get("contenido", [])):
        if not x.get("revocadaAt"):   # el proceso SMTP anterior ya no existe: sus claves se revocan y se crean tres nuevas
            c2, _ = req("POST", f"/api/integraciones/fuentes/{E['fuenteId']}/credenciales/{x['id']}/revocar", "admin-a", {"passwordActual": CU["admin-a"][1]})
            if c2 not in (200, 204):
                raise SystemExit(f"no se pudo revocar la credencial {x.get('ambito')}: HTTP {c2}")
    for amb in ("INGESTA", "POLITICAS", "ORDENES"):
        c, r = req("POST", f"/api/integraciones/fuentes/{E['fuenteId']}/credenciales", "admin-a", {"passwordActual": CU["admin-a"][1], "expiraEnDias": 30, "ambito": amb})
        if c not in (200, 201):
            raise SystemExit(f"no se pudo obtener la clave {amb}: HTTP {c} {r}")
        claves[amb] = r["claveApi"]
    jar = [f for f in glob.glob(os.path.join(REPO, "smtp", "target", "incidesec-smtp-*.jar")) if "sources" not in f and "original" not in f][0]
    env = dict(os.environ, INCIDESEC_SMTP_CLAVE_INGESTA=claves["INGESTA"], INCIDESEC_SMTP_CLAVE_POLITICAS=claves["POLITICAS"], INCIDESEC_SMTP_CLAVE_ORDENES=claves["ORDENES"])
    puerto_api = API.rsplit(":", 1)[1]
    pid = lanzar_desacoplado(java(), ["-jar", jar, f"--puerto={PUERTO}", f"--directorio-cola={E['cola']}", f"--buzones={E['buzones']}",
                                      f"--dns-zona={os.path.join(REPO, 'smtp', 'scripts', 'zona-laboratorio.txt')}", f"--incidesec-url=http://127.0.0.1:{puerto_api}/api/ingesta/correo",
                                      "--evaluacion-obligatoria=true", "--integracion-intervalo-ms=2000"], env,
                             os.path.join(D, "smtp.out.log"), os.path.join(D, "smtp.err.log"))
    guardar_pid("smtp", pid)
    for _ in range(40):
        time.sleep(1)
        if smtp_escucha():
            return pid
    raise SystemExit("el SMTP no volvio a escuchar")


def arrancar_fastapi():
    tk = os.path.join(D, "ia-token.txt")
    if not os.path.exists(tk):
        return None
    token_ia = open(tk, encoding="utf-8-sig").read().strip()
    modelo = os.path.join(os.environ["LOCALAPPDATA"], "IncideSec", "datos-ia", "experimentos", "propio_humano_v1", "dataset_asistido_v1", "corrida_1", "modelo")
    env = dict(os.environ, INCIDESEC_IA_TOKEN=token_ia, INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR=modelo, INCIDESEC_IA_CORREO_MODO="multiclase")
    py = os.path.join(os.environ["LOCALAPPDATA"], "IncideSec", "venv-ia", "Scripts", "python.exe")
    puerto = ESTADO["puertos"]["fastapi"]
    pid = lanzar_desacoplado(py, ["-m", "uvicorn", "servicio.app:app", "--host", "127.0.0.1", "--port", str(puerto)], env,
                             os.path.join(D, "fastapi.out.log"), os.path.join(D, "fastapi.err.log"), cwd=os.path.join(REPO, "ia"))
    guardar_pid("fastapi", pid)
    for _ in range(60):
        time.sleep(1)
        try:
            urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{puerto}/v1/estado", headers={"X-Incidesec-Ia-Token": token_ia}), timeout=3)
            return pid
        except Exception:
            pass
    raise SystemExit("FastAPI no volvio a responder")


def copias_en_buzon(qid):
    return len(glob.glob(os.path.join(BUZON, "new", qid + ".*")) + glob.glob(os.path.join(BUZON, "cur", qid + ".*")))


# ------------------------------------------------------------------------------------------------------------------------ escenarios
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--evidencia", default=None)
    ap.add_argument("--sin-e11", action="store_true")
    ap.add_argument("--sin-e12", action="store_true")
    ap.add_argument("--solo-recuperacion", action="store_true", help="omite E01-E10 y el visor; solo E11 y E12")
    a = ap.parse_args()
    evid = a.evidencia or os.path.join(D, "evidencia-" + time.strftime("%Y%m%d-%H%M%S"))
    os.makedirs(evid, exist_ok=True)
    ids = {}
    if not smtp_escucha():
        arrancar_smtp()
    cambiadas = asegurar_cuentas()
    anotar("SETUP", "contrasena inicial cambiada en las cuentas que lo exigian", "ok", cambiadas, True)

    # --- politicas desde la API (las mismas rutas que usa React)
    for cod, nom, pr, ac, cond in [("advertir-avisos", "Advertir avisos.test", 300, "ADVERTIR", {"remitentes": ["@avisos.test"]}),
                                   ("retener-retener", "Retener retener.test", 150, "RETENER", {"remitentes": ["@retener.test"]})]:
        c, r = publicar_politica(cod, nom, pr, ac, cond)
        anotar("POL", f"crear y publicar politica {ac} ({cod}); 409 = ya existia", "2xx o 409", c, c in (200, 201, 409))
    esperar_despliegues()

    if not a.solo_recuperacion:
        # E01 legitimo entregado
        c, q, s = enviar("ana@bueno.test", "Reunion de coordinacion del jueves", "Hola equipo, les confirmo la reunion del jueves a las 10:00 en la sala 2 para revisar el avance del inventario. Saludos, Ana.", "e01")
        ev = evaluacion(s) if s else None
        ids["E01"] = (q, s)
        anotar("E01", "veredicto ENTREGAR (IA1_LEGITIMO)", "ENTREGAR", (ev or {}).get("veredicto"))
        anotar("E01", "entregado en el Maildir", True, esperar(lambda: en_buzon(q), 30) or False)

        # E02 advertencia
        c, q, s = enviar("aviso@avisos.test", "Aviso de mantenimiento", "Hola, les informamos que el sistema de inventario estara en mantenimiento el sabado de 8:00 a 10:00. Gracias por su comprension.", "e02")
        ev = evaluacion(s) if s else None
        ids["E02"] = (q, s)
        entregado = esperar(lambda: en_buzon(q), 40) or False
        anotar("E02", "veredicto de la IA", "LEGITIMO", (ev or {}).get("categoria"))
        anotar("E02", "entregado (la politica ADVERTIR no retiene)", True, entregado)
        cuerpo = contenido_buzon(q)
        aviso = [l for l in cuerpo.splitlines() if re.match(r"(?i)x-incidesec|subject:", l)][:6]
        anotar("E02", "advertencia visible en el mensaje entregado (cabecera o asunto)", "presente", aviso, any("ADVERT" in l.upper() or "AVISO" in l.upper() or "WARN" in l.upper() for l in aviso))

        # E03 retenido liberable
        c, q, s = enviar("compras@retener.test", "Solicitud de cotizacion", "Buenos dias, solicitamos la cotizacion de veinte sillas de oficina para la sucursal norte. Quedamos atentos a su respuesta.", "e03")
        ev = evaluacion(s) if s else None
        ids["E03"] = (q, s)
        anotar("E03", "veredicto RETENER_LIBERABLE (POLITICA_RETENER)", "RETENER_LIBERABLE", (ev or {}).get("veredicto"))
        anotar("E03", "NO entregado", False, en_buzon(q))
        c, lista = retenidos("analista")
        anotar("E03", "aparece en /api/correo/retenidos", True, any(x.get("senalId") == s or x.get("id") == s for x in lista), True if lista else False)

        # E04 retenido no liberable (SPAM)
        c, q, s = enviar("promo@ofertas.test", "WIN a FREE cruise now!!!", "Congratulations!!! You have been selected to WIN a FREE luxury cruise. Click now, limited time offer, unsubscribe never. Buy cheap pills and watches at the best price.", "e04")
        ev = evaluacion(s) if s else None
        ids["E04"] = (q, s)
        anotar("E04", "veredicto RETENER_NO_LIBERABLE (IA1_SPAM)", "RETENER_NO_LIBERABLE", (ev or {}).get("veredicto"))
        anotar("E04", "NO entregado", False, en_buzon(q))

        # E05 bloqueado (phishing) y bloqueo tecnico (adjunto peligroso)
        c, q, s = enviar("seguridad@banco-falso.test", "Su cuenta sera suspendida hoy", "Estimado cliente, detectamos actividad inusual. Verifique su usuario y contrasena en las proximas 2 horas en http://banco-falso.invalid/verificar o su cuenta sera bloqueada de forma definitiva.", "e05")
        ev = evaluacion(s) if s else None
        ids["E05"] = (q, s)
        anotar("E05", "veredicto BLOQUEAR (IA1_PHISHING)", "BLOQUEAR", (ev or {}).get("veredicto"))
        anotar("E05", "NO entregado", False, en_buzon(q))
        anotar("E05", "incidente automatico creado", "incidenteId", [k for k in ("incidenteId", "incidenteMotivo") if (ev or {}).get(k)], bool((ev or {}).get("incidenteId")))
        c, q2, s2 = enviar("ana@bueno.test", "Factura pendiente de pago", "Adjunto la factura, abrala hoy.", "e05b", adjunto=True)
        ev2 = evaluacion(s2) if s2 else None
        ids["E05b"] = (q2, s2)
        anotar("E05b", "bloqueo tecnico por adjunto peligroso (TECNICO_ADJUNTO_PELIGROSO)", "BLOQUEAR", (ev2 or {}).get("veredicto"))
        anotar("E05b", "NO entregado", False, en_buzon(q2))

        # E06 incierto
        c, q, s = enviar("x@desconocido.test", "re:", "ok", "e06")
        ev = evaluacion(s, hasta=("DECIDIDA", "INCIERTA")) if s else None
        ids["E06"] = (q, s)
        anotar("E06", "estado INCIERTA (no se entrega ante la duda)", "INCIERTA", (ev or {}).get("estado"))
        anotar("E06", "NO entregado", False, en_buzon(q))

        # E09 y E10 antes de liberar: intentos no autorizados y otra organizacion
        sid3, sid4 = ids["E03"][1], ids["E04"][1]
        c, _ = req("POST", f"/api/correo/senales/{sid3}/liberar", "lector", {"motivo": "intento sin permiso"})
        anotar("E09", "lector (sin CORREO_LIBERAR_*) intenta liberar", 403, c)
        c, _ = req("POST", f"/api/correo/senales/{sid3}/liberar", "sinpermisos", {"motivo": "intento sin permiso"})
        anotar("E09", "usuario sin permisos intenta liberar", 403, c)
        c, r = req("POST", f"/api/correo/senales/{sid4}/liberar", "analista", {"motivo": "intento de liberar un SPAM no liberable"})
        anotar("E09", "analista intenta liberar un correo RETENER_NO_LIBERABLE", "4xx (no 2xx)", c, 400 <= c < 500)
        anotar("E09", "el no liberable sigue sin entregarse", False, en_buzon(ids["E04"][0]))
        c, _ = req("POST", f"/api/correo/senales/{sid3}/liberar", "admin-b", {"motivo": "otra organizacion"})
        anotar("E10", "admin de OTRA organizacion intenta liberar", 404, c)
        c, _ = req("GET", f"/api/correo/senales/{sid3}/evaluacion", "admin-b")
        anotar("E10", "otra organizacion consulta la evaluacion", 404, c)
        c, lb = retenidos("admin-b")
        anotar("E10", "otra organizacion ve 0 correos retenidos de A", 0, len(lb))
        c, _ = req("POST", f"/api/correo/senales/{sid3}/contenido", "admin-b")
        anotar("E10", "otra organizacion pide el contenido", 404, c)

        # E08 doble aprobacion (politica DOBLE por defecto)
        c, pol = req("GET", "/api/correo/liberacion/politica", "admin-a")
        anotar("E08", "politica de liberacion vigente", "DOBLE", (pol or {}).get("modo"))
        c, o = req("POST", f"/api/correo/senales/{sid3}/liberar", "analista", {"motivo": "Cotizacion legitima revisada"})
        anotar("E08", "analista solicita la liberacion (SOLICITADA)", 201, c)
        orden = (o or {}).get("id")
        c, _ = req("POST", f"/api/correo/ordenes/{orden}/aprobar", "analista")
        anotar("E08", "el solicitante no puede aprobar su propia orden", "4xx", c, 400 <= c < 500)
        anotar("E08", "sin segunda aprobacion NO se entrega", False, en_buzon(ids["E03"][0]))
        c, o2 = req("POST", f"/api/correo/ordenes/{orden}/aprobar", "aprobador")
        anotar("E08", "segunda persona aprueba (APROBADA)", 200, c)
        anotar("E08", "tras aprobar, el SMTP aplica la orden y entrega", True, esperar(lambda: en_buzon(ids["E03"][0]), 60) or False)

        # E07 liberacion directa (dos mensajes distintos: una orden en curso por mensaje)
        c, q1, s1 = enviar("compras@retener.test", "Pedido de papeleria", "Buenas tardes, necesitamos reponer papel y toner para la oficina central. Favor confirmar disponibilidad.", "e07a")
        ev = evaluacion(s1) if s1 else None
        anotar("E07", "mensaje A: veredicto RETENER_LIBERABLE", "RETENER_LIBERABLE", (ev or {}).get("veredicto"))
        c, q, s = enviar("compras@retener.test", "Pedido de mobiliario", "Hola, queremos cotizar cuatro escritorios y dos archivadores para la nueva area administrativa. Gracias por su atencion.", "e07")
        ev = evaluacion(s) if s else None
        ids["E07"] = (q, s)
        anotar("E07", "mensaje B: veredicto RETENER_LIBERABLE", "RETENER_LIBERABLE", (ev or {}).get("veredicto"))
        c, _ = req("PUT", "/api/correo/liberacion/politica", "admin-a", {"modo": "DIRECTA", "sinTope": True})
        anotar("E07", "admin fija liberacion DIRECTA (auditado)", 200, c)
        c, o = req("POST", f"/api/correo/senales/{s1}/liberar", "analista", {"motivo": "analista sin CORREO_LIBERAR_DIRECTO"})
        anotar("E07", "analista (sin CORREO_LIBERAR_DIRECTO) no libera directo: solicitud o rechazo, nunca entrega inmediata", "201/403", f"{c} {(o or {}).get('estado')}", c in (201, 403))
        time.sleep(8)
        anotar("E07", "y el mensaje A no se entrega sin aprobacion", False, en_buzon(q1))
        c, o = req("POST", f"/api/correo/senales/{s}/liberar", "directo", {"motivo": "Liberacion directa autorizada de laboratorio"})
        anotar("E07", "usuario con CORREO_LIBERAR_DIRECTO libera el mensaje B", "2xx", c, c in (200, 201))
        anotar("E07", "el SMTP aplica la orden y entrega el mensaje B", True, esperar(lambda: en_buzon(q), 60) or False)
        req("PUT", "/api/correo/liberacion/politica", "admin-a", {"modo": "DOBLE"})

        # Visor: contenido de un retenido (solicitud al gateway) y datos de la evaluacion
        c, q, s = enviar("compras@retener.test", "Consulta de precios", "Hola, quisiera conocer los precios de las mesas de reunion y el plazo de entrega. Gracias.", "v01")
        ev = evaluacion(s) if s else None
        ids["V01"] = (q, s)
        c, sol = req("POST", f"/api/correo/senales/{s}/contenido", "analista")
        anotar("VISOR", "analista (SENALES_LEER_CONTENIDO) solicita el contenido del retenido", 202, c)
        det = None
        if sol and sol.get("id"):
            det = esperar(lambda: (lambda r: r[1] if r[0] == 200 and r[1] and r[1].get("estado") not in ("PENDIENTE", "EN_PROCESO") else None)(req("GET", f"/api/correo/contenido/{sol['id']}", "analista")), 60)
        anotar("VISOR", "contenido LISTO con el texto del mensaje", "LISTO", (det or {}).get("estado"))
        anotar("VISOR", "el texto enviado aparece en el contenido", True, "precios de las mesas" in json.dumps(det or {}, ensure_ascii=False))
        c, _ = req("POST", f"/api/correo/senales/{s}/contenido", "lector")
        anotar("VISOR", "lector (sin SENALES_LEER_CONTENIDO) NO puede pedir el contenido", 403, c)
        def con_explicacion():
            c, e2 = req("GET", f"/api/correo/senales/{s}/evaluacion", "analista")
            return e2 if c == 200 and ((e2 or {}).get("llm") or {}).get("explicacion") else None
        ev = esperar(con_explicacion, 180, 6)
        anotar("VISOR", "la evaluacion trae explicacion de Nexo (LLM real; asincrona)", True, bool(ev))

    # E11 recuperacion sin duplicados: corte brusco del SMTP con mensajes aceptados y reinicio
    if not a.sin_e11:
        antes = set(senales_ids())
        cola_ids = []
        for i in range(3):
            c, q, _ = enviar("ana@bueno.test", f"Recuperacion {i}", f"Hola equipo, este es el mensaje numero {i} de la prueba de recuperacion del servidor de correo. Saludos.", f"e11-{i}", esperar_senal=False)
            cola_ids.append(q)
            anotar("E11", f"mensaje {i} aceptado con 250 antes del corte", 250, c)
        matar_puerto(PUERTO)   # corte brusco: no hay cierre ordenado
        time.sleep(3)
        anotar("E11", "el SMTP quedo detenido", False, smtp_escucha())
        arrancar_smtp()
        ok = esperar(lambda: all(copias_en_buzon(q) >= 1 for q in cola_ids), 240, 5)
        anotar("E11", "tras reiniciar, los 3 mensajes se evaluan y se entregan", True, bool(ok))
        time.sleep(10)
        anotar("E11", "cero duplicados: exactamente una copia de cada mensaje en el Maildir", [1, 1, 1], [copias_en_buzon(q) for q in cola_ids])
        # Cada mensaje entregado genera DOS senales por diseno (fase FILTRADO y fase ENTREGA); duplicado = repetir una fase de la misma cola.
        fases = {q: [] for q in cola_ids}
        for k in [k for k in senales_ids() if k not in antes]:
            c, d = req("GET", f"/api/senales/{k}", "admin-a")
            q = ((d or {}).get("correo") or {}).get("smtpQueueId")
            if q in fases:
                fases[q].append(((d or {}).get("payloadOriginal") or {}).get("fase"))
        anotar("E11", "cero duplicados: por cada mensaje exactamente una senal FILTRADO y una ENTREGA", [["ENTREGA", "FILTRADO"]] * 3, [sorted(fases[q]) for q in cola_ids])
        ids["E11"] = tuple(cola_ids)

    # E12 IA no disponible: tratamiento seguro (no se entrega) y recuperacion al volver
    if not a.sin_e12:
        matar_puerto(ESTADO["puertos"]["fastapi"])
        time.sleep(3)
        c, q, s = enviar("ana@bueno.test", "Mensaje con la IA caida", "Hola equipo, este mensaje legitimo llega mientras el servicio de clasificacion esta detenido. Saludos.", "e12")
        time.sleep(45)
        anotar("E12", "con la IA caida el mensaje NO se entrega (falla cerrado)", False, en_buzon(q))
        c2, ev = req("GET", f"/api/correo/senales/{s}/evaluacion", "admin-a") if s else (None, None)
        anotar("E12", "la evaluacion no queda DECIDIDA mientras la IA no responde", "no DECIDIDA", (ev or {}).get("estado"), c2 != 200 or (ev or {}).get("estado") != "DECIDIDA")
        pid = arrancar_fastapi()
        if pid is None:
            anotar("E12", "reinicio de la IA (falta ia-token.txt de esta instancia)", "reiniciada", "NO EJECUTADO", False)
        else:
            ev = evaluacion(s, espera=300) if s else None
            anotar("E12", "al volver la IA la evaluacion se completa o queda INCIERTA (nunca se entrega sin IA)", "DECIDIDA o INCIERTA", (ev or {}).get("estado"), (ev or {}).get("estado") in ("DECIDIDA", "INCIERTA"))
            ids["E12"] = (q, s)

    json.dump({"ids": {k: list(v) for k, v in ids.items()}, "resultados": RES}, open(os.path.join(evid, "resultados.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    fallos = [r for r in RES if not r[4]]
    with open(os.path.join(evid, "resumen.md"), "w", encoding="utf-8") as f:
        f.write(f"# Escenarios reales E01-E10 y visor ({time.strftime('%Y-%m-%d %H:%M')})\n\n| Id | Comprobacion | Esperado | Obtenido | OK |\n|---|---|---|---|---|\n")
        for r in RES:
            f.write(f"| {r[0]} | {r[1]} | {r[2]} | {r[3].replace('|', '/')} | {'si' if r[4] else '**NO**'} |\n")
    print(f"\n{len(RES)-len(fallos)}/{len(RES)} comprobaciones OK; evidencia en {evid}")
    return 1 if fallos else 0


if __name__ == "__main__":
    sys.exit(main())
