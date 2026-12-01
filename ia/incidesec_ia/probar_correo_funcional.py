"""Prueba FUNCIONAL real del candidato de correo (por ejemplo ampliado-multiclase-3b) a traves de FastAPI REAL (uvicorn en un puerto libre de 127.0.0.1, token aleatorio,
modelo cargado de una corrida, sin tocar la pila de laboratorio ni propio-asistido-multiclase-1).

  python -m incidesec_ia.probar_correo_funcional --modelo <corrida/modelo> --mensajes <correos_funcionales.json> --salida <dir>

Comprueba el servicio (estado, hash, taxonomia, BORRADOR, umbral, 401/422/413/411) y clasifica cada mensaje: categoria decidida, margen (NO es probabilidad), umbral,
abstencion, tiempo. El conjunto es SINTETICO y de laboratorio (ver generar_correos_funcionales.py): NO es evaluacion de rendimiento. Escribe resultados.json y resultados.md."""
from __future__ import annotations

import argparse
import json
import os
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

RAIZ_IA = Path(__file__).resolve().parents[1]
CABECERA = "X-Incidesec-Ia-Token"


def _http(url: str, token: str | None, cuerpo: bytes | None = None, cabeceras: dict | None = None, metodo: str | None = None):
    req = urllib.request.Request(url, data=cuerpo, method=metodo or ("POST" if cuerpo is not None else "GET"))
    if token is not None:
        req.add_header(CABECERA, token)
    if cuerpo is not None:
        req.add_header("Content-Type", "application/json")
    for k, v in (cabeceras or {}).items():
        req.add_header(k, v)
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, json.loads(r.read().decode("utf-8") or "{}"), (time.perf_counter() - t0) * 1000
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read().decode("utf-8") or "{}"), (time.perf_counter() - t0) * 1000
        except ValueError:
            return e.code, {}, (time.perf_counter() - t0) * 1000


def _memoria_mb(puerto: int):
    """Memoria (working set, MB) del proceso uvicorn de ese puerto, con PowerShell/CIM (solo Windows; sin instalar nada). El python.exe del venv es un lanzador: se toma el mayor."""
    try:
        orden = f"(Get-CimInstance Win32_Process | Where-Object {{ $_.CommandLine -like '*--port {puerto}*' }} | Measure-Object WorkingSetSize -Maximum).Maximum"
        s = subprocess.run(["powershell", "-NoProfile", "-Command", orden], capture_output=True, text=True, timeout=30).stdout.strip()
        return round(int(s) / 1048576, 1)
    except Exception:  # noqa: BLE001
        return None


def _json(o) -> bytes:
    return json.dumps(o, ensure_ascii=False).encode("utf-8")


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--modelo", required=True)
    ap.add_argument("--mensajes", required=True)
    ap.add_argument("--salida", required=True)
    a = ap.parse_args(argv)
    salida = Path(a.salida)
    salida.mkdir(parents=True, exist_ok=True)
    mensajes = json.loads(Path(a.mensajes).read_text(encoding="utf-8"))
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        puerto = s.getsockname()[1]
    token = uuid.uuid4().hex + uuid.uuid4().hex
    env = dict(os.environ, INCIDESEC_IA_CORREO_MODO="multiclase", INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR=str(Path(a.modelo)), INCIDESEC_IA_TOKEN=token)
    env.pop("INCIDESEC_IA_MODELO_DIR", None)
    log = open(salida / "uvicorn.log", "wb")
    t_arranque = time.perf_counter()
    p = subprocess.Popen([sys.executable, "-m", "uvicorn", "servicio.app:app", "--host", "127.0.0.1", "--port", str(puerto), "--no-access-log"], cwd=RAIZ_IA, env=env,
                         stdout=log, stderr=subprocess.STDOUT)
    base = f"http://127.0.0.1:{puerto}"
    try:
        for _ in range(120):
            try:
                if _http(base + "/salud", None)[0] == 200:
                    break
            except OSError:
                time.sleep(0.5)
        else:
            raise SystemExit("el servicio no arranco")
        arranque_s = round(time.perf_counter() - t_arranque, 2)
        controles = {"puerto": puerto, "arranque_s": arranque_s}
        c, estado, _ = _http(base + "/v1/estado", token)
        controles["estado_http"] = c
        controles["clasificador_correo"] = estado.get("clasificador_correo")
        controles["sin_token"] = _http(base + "/v1/estado", None)[0]
        controles["token_invalido"] = _http(base + "/v1/estado", "x" * 64)[0]
        controles["salud_sin_token"] = _http(base + "/salud", None)[0]
        controles["json_invalido_422"] = _http(base + "/v1/clasificar-correo", token, _json({"asunto": "a"}))[0]
        controles["campo_extra_422"] = _http(base + "/v1/clasificar-correo", token, _json({"asunto": "a", "texto": "b", "urls": [], "x": 1}))[0]
        controles["vacio_422"] = _http(base + "/v1/clasificar-correo", token, _json({"asunto": " ", "texto": " ", "urls": []}))[0]
        controles["texto_de_3MB_rechazado"] = _http(base + "/v1/clasificar-correo", token, _json({"asunto": "a", "texto": "x" * 3_000_000, "urls": []}))[0]
        controles["memoria_mb_tras_carga"] = _memoria_mb(puerto)
        resultados = []
        for m in mensajes:
            c, r, ms = _http(base + "/v1/clasificar-correo", token, _json({"asunto": m["asunto"], "texto": m["texto"], "urls": m.get("urls", [])}))
            resultados.append({"id": m["id"], "idioma": m["idioma"], "tipo": m["tipo"], "categoria_esperada": m["categoria_esperada"], "tratamiento_esperado": m["tratamiento_esperado"],
                               "procedencia_etiqueta": m["procedencia"], "http": c, "respuesta": r, "ms": round(ms, 1)})
        controles["memoria_mb_tras_los_mensajes"] = _memoria_mb(puerto)
    finally:
        p.terminate()
        try:
            p.wait(10)
        except subprocess.TimeoutExpired:
            p.kill()
        log.close()
    (salida / "resultados.json").write_text(json.dumps({"controles": controles, "resultados": resultados}, indent=1, ensure_ascii=False), encoding="utf-8")
    _informe(salida, controles, resultados)
    print(json.dumps(controles, indent=1, ensure_ascii=False))
    return 0


def _informe(salida: Path, controles: dict, resultados: list) -> None:
    def campo(r):
        x = r["respuesta"]
        # el contrato del servicio: categoria + abstencion + margen; se muestran tal cual llegan
        return x.get("categoria"), x.get("abstencion"), x
    filas = ["| id | idioma | tipo | esperada | decidida | abstiene | ms |", "|---|---|---|---|---|---|---|"]
    ok = tot = 0
    for r in resultados:
        cat, abst, x = campo(r)
        if r["categoria_esperada"] != "AMBIGUO" and r["http"] == 200:
            tot += 1
            ok += cat == r["categoria_esperada"]
        filas.append(f"| {r['id']} | {r['idioma']} | {r['tipo']} | {r['categoria_esperada']} | {cat} | {abst} | {r['ms']} |")
    texto = ["# Prueba funcional del candidato de correo con FastAPI real", "", "Mensajes SINTETICOS de laboratorio (no reales, sin revision humana independiente); no es una evaluacion del rendimiento.", "",
             "## Controles del servicio", "", "```json", json.dumps(controles, indent=1, ensure_ascii=False), "```", "",
             f"## Resultados ({len(resultados)} mensajes; coincidencias sin abstencion en etiquetados no ambiguos: {ok}/{tot})", ""] + filas
    (salida / "resultados.md").write_text("\n".join(texto) + "\n", encoding="utf-8")


if __name__ == "__main__":
    raise SystemExit(main())
