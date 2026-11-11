"""Prueba de carga ACOTADA y de solo lectura contra el backend de LABORATORIO (perfil test, Incidesec_test).

Uso:  python backend/scripts/prueba-carga.py [--url http://localhost:8080] [--peticiones 400] [--concurrencia 1,5,10,20]
Credenciales: cuenta adminA de %LOCALAPPDATA%\\IncideSec\\e2e\\cuentas.json (la crea SemillaE2E). Nunca se imprimen.
Un solo login (respeta el limitador de intentos); despues solo GET. Solo biblioteca estandar.
No es una prueba de capacidad del servidor de staging: mide el portatil del estudiante con el JAR de laboratorio.
"""
import argparse, json, os, statistics, time, urllib.error, urllib.request
from concurrent.futures import ThreadPoolExecutor

ap = argparse.ArgumentParser()
ap.add_argument("--url", default="http://localhost:8080")
ap.add_argument("--peticiones", type=int, default=400)
ap.add_argument("--concurrencia", default="1,5,10,20")
a = ap.parse_args()
if not a.url.startswith(("http://localhost", "http://127.0.0.1")):
    raise SystemExit("Solo laboratorio local (localhost).")

c = json.load(open(os.path.join(os.environ["LOCALAPPDATA"], "IncideSec", "e2e", "cuentas.json"), encoding="utf-8"))["adminA"]
req = urllib.request.Request(a.url + "/api/auth/login", method="POST",
                             data=json.dumps({"dominio": c["dominio"], "correo": c["correo"], "password": c["password"]}).encode(),
                             headers={"Content-Type": "application/json", "X-Incidesec-Token-Mode": "body"})
token = json.load(urllib.request.urlopen(req, timeout=10))["accessToken"]


def get(ruta):
    t = time.perf_counter()
    try:
        r = urllib.request.urlopen(urllib.request.Request(a.url + ruta, headers={"Authorization": "Bearer " + token}), timeout=15)
        r.read(); codigo = r.status
    except urllib.error.HTTPError as e:
        codigo = e.code
    except Exception:
        codigo = 0
    return codigo, (time.perf_counter() - t) * 1000


def pct(v, p):
    return v[min(len(v) - 1, int(round(p / 100 * (len(v) - 1))))]


print(f"fecha={time.strftime('%Y-%m-%dT%H:%M:%S%z')} url={a.url} peticiones_por_escenario={a.peticiones}")
print("ruta | concurrencia | ok | error | rps | p50_ms | p95_ms | p99_ms | max_ms")
for ruta in ("/api/auth/me", "/api/incidentes?size=20"):
    for n in map(int, a.concurrencia.split(",")):
        t0 = time.perf_counter()
        with ThreadPoolExecutor(n) as ex:
            res = list(ex.map(lambda _: get(ruta), range(a.peticiones)))
        dur = time.perf_counter() - t0
        ms = sorted(x[1] for x in res)
        ok = sum(1 for x in res if x[0] == 200)
        print(f"{ruta} | {n} | {ok} | {len(res) - ok} | {len(res) / dur:.0f} | {statistics.median(ms):.1f} | {pct(ms, 95):.1f} | {pct(ms, 99):.1f} | {ms[-1]:.1f}")
# Cierra la sesion usada (Bearer no usa cookie: logout sin CSRF)
urllib.request.urlopen(urllib.request.Request(a.url + "/api/auth/logout", method="POST", headers={"Authorization": "Bearer " + token}), timeout=10)
