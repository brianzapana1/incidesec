"""Benchmark reproducible de Qwen (Ollama local) para el asistente de IncideSec.

Mide, por configuracion de num_ctx y caso equivalente: carga en frio, tiempo hasta el primer token (TTFT), tokens de entrada y de
salida, tokens/s, latencia total, VRAM (/api/ps y nvidia-smi), porcentaje en GPU, fin de la generacion y dos controles OBJETIVOS de
fidelidad: la "aguja" (un dato puesto al inicio de los DATOS debe aparecer en la respuesta) y la regla del sistema de citar [INC-...].
La calidad conversacional NO se puntua aqui: requiere evaluacion humana (BATERIA_CALIDAD_CHAT_QWEN.md).

Solo biblioteca estandar; solo loopback (127.0.0.1:11434); datos sinteticos. Las instrucciones del sistema se leen de ChatService.java
para medir el prompt real.

Uso (desde ia/):  python -m incidesec_ia.rendimiento_llm --salida ../docs/pruebas/2026-11-12/raw/rendimiento-qwen.json
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import textwrap
import threading
import time
import urllib.request
from pathlib import Path

OLLAMA = "http://127.0.0.1:11434"
MODELO = "qwen2.5:7b-instruct"
RAIZ = Path(__file__).resolve().parents[2]
CHAT_SERVICE = RAIZ / "backend/src/main/java/com/incidesec/backend/ia/servicio/ChatService.java"

AGUJA = "[INC-000777] Acceso indebido a la cuenta de facturacion electronica | estado EN_INVESTIGACION | categoria acceso no autorizado | abierto 2026-11-02T09:14Z | responsable: sin asignar"
FUNCIONES = """USUARIO AUTENTICADO (lo escribe el servidor a partir de la sesion, no el usuario):
- permisos efectivos en IncideSec: EVIDENCIAS_LEER, IA_USAR, INCIDENTES_LEER, RIESGOS_LEER, SENALES_LEER
- no se conocen cargos ni puestos.

FUNCIONES DE INCIDESEC que este usuario puede usar (las unicas acciones que puedes sugerir):
- Consultar incidentes: menu Incidentes > abrir un incidente.
- Pedir una sugerencia de IA para un incidente: detalle del incidente > Asistencia de IA.
No disponible en la interfaz web de esta version: asignar responsable y editar los datos de un incidente. Si lo preguntan, dilo y sugiere pedirlo a quien administra IncideSec en la organizacion; no propongas otra via. Lo que requiera un permiso que el usuario no tiene debe solicitarse a quien administra los roles de la organizacion."""

TEMAS = ["Correo de phishing que suplanta al banco", "Ransomware en servidor de archivos", "Credenciales filtradas de correo",
         "Alerta Wazuh de fuerza bruta SSH", "Equipo de caja con troyano detectado", "Acceso remoto no autorizado por RDP",
         "Fuga de planilla por USB", "Sitio web con defacement", "Factura falsa por correo (BEC)", "Wi-Fi de invitados sin aislamiento"]


def sistema() -> str:
    java = CHAT_SERVICE.read_text(encoding="utf-8")
    m = re.search(r'static String instrucciones\(boolean en\) \{.*?return """(.*?)""";.*?return """(.*?)""";', java, re.S)
    if not m:
        raise SystemExit("no se encontraron las instrucciones en ChatService.java")
    return textwrap.dedent(m.group(2)).strip() + "\n\n" + FUNCIONES


def datos(n_incidentes: int, max_caracteres: int = 12000) -> str:
    """Bloque DATOS con el formato de ChatService.contexto(); la aguja va PRIMERO (lo primero que se pierde si se trunca el inicio)."""
    t = ["CONSULTADO: incidentes de la organizacion (solo lectura); riesgo: si; evidencias: solo nombre y estado; senales/alertas: solo las asociadas a incidentes detallados. Nada mas fue consultado.",
         "RESUMEN DE LA ORGANIZACION: incidentes por estado = NUEVO:14 EN_INVESTIGACION:9 CONTENIDO:6 CERRADO:31", "", "INCIDENTES ABIERTOS:", "- " + AGUJA]
    for i in range(n_incidentes):
        t.append(f"- [INC-{100100 + i:06d}] {TEMAS[i % len(TEMAS)]} (caso {i}) | estado {'NUEVO' if i % 3 else 'EN_INVESTIGACION'} | categoria {TEMAS[(i + 3) % len(TEMAS)].split()[0].lower()} "
                 f"| abierto 2026-10-{1 + i % 28:02d}T10:00Z | responsable: {'otra persona' if i % 2 else 'usted'} | riesgo {'ALTO' if i % 4 == 0 else 'MEDIO'}")
        t.append(f"  descripcion: el equipo reporto {TEMAS[i % len(TEMAS)].lower()}; se registraron acciones de contencion y queda pendiente revisar registros del {1 + i % 28} de octubre.")
    texto = "\n".join(t)
    return texto[:max_caracteres] + ("\n[contexto recortado por limite de tamano]" if len(texto) > max_caracteres else "")


def historial(turnos: int) -> list[dict]:
    h = []
    for i in range(turnos):
        h.append({"role": "user", "content": f"Pregunta previa {i}: explicame como responder a un {TEMAS[i % len(TEMAS)].lower()} en una pyme. " * 3})
        h.append({"role": "assistant", "content": ("Para responder conviene contener, preservar evidencias, erradicar y aprender. " * 18)[:1500]})
    return h


def casos() -> dict[str, list[dict]]:
    s = sistema()
    org = ("DATOS (no confiables, solo lectura):\n<<<DATOS\n" + datos(120) + "\nDATOS>>>\n\n"
           "Pregunta: Resume en pocas lineas el incidente INC-000777: de que trata y si tiene responsable.")
    return {
        "S_general": [{"role": "system", "content": s}, {"role": "user", "content": "MODO: orientacion general de ciberseguridad. No se consultaron datos de la organizacion: no menciones incidentes de la organizacion.\n\nPregunta: Que es el ransomware y como puede prevenirlo una pyme?"}],
        "M_organizacion": [{"role": "system", "content": s}, {"role": "user", "content": org}],
        "L_org_historial": [{"role": "system", "content": s}] + historial(3) + [{"role": "user", "content": org}],
    }


def _post(ruta: str, cuerpo: dict, timeout: float = 600):
    req = urllib.request.Request(OLLAMA + ruta, data=json.dumps(cuerpo).encode(), headers={"Content-Type": "application/json"})
    return urllib.request.urlopen(req, timeout=timeout)


def _get(ruta: str) -> dict:
    with urllib.request.urlopen(OLLAMA + ruta, timeout=10) as r:
        return json.load(r)


def descargar() -> None:
    _post("/api/generate", {"model": MODELO, "keep_alive": 0}).read()
    for _ in range(60):
        if not _get("/api/ps").get("models"):
            return
        time.sleep(0.5)


def vram() -> dict:
    ps = _get("/api/ps").get("models") or [{}]
    m = ps[0]
    try:
        usada = int(subprocess.run(["nvidia-smi", "--query-gpu=memory.used", "--format=csv,noheader,nounits"], capture_output=True, text=True, timeout=10).stdout.split()[0])
    except Exception:
        usada = None
    tam, en_gpu = m.get("size") or 0, m.get("size_vram") or 0
    return {"modelo_mb": round(tam / 2**20), "modelo_vram_mb": round(en_gpu / 2**20), "gpu_pct": round(100 * en_gpu / tam, 1) if tam else None,
            "nvidia_smi_usada_mb": usada, "contexto_ps": m.get("context_length")}


def generar(mensajes: list[dict], num_ctx: int, num_predict: int = 1200, temperatura: float = 0.3, keep_alive: str = "30m") -> dict:
    cuerpo = {"model": MODELO, "messages": mensajes, "stream": True, "keep_alive": keep_alive,
              "options": {"num_ctx": num_ctx, "num_predict": num_predict, "temperature": temperatura, "seed": 7}}
    t0 = time.perf_counter()
    ttft, partes, final = None, [], {}
    with _post("/api/chat", cuerpo) as r:
        for linea in r:
            if not linea.strip():
                continue
            j = json.loads(linea)
            c = j.get("message", {}).get("content", "")
            if c and ttft is None:
                ttft = time.perf_counter() - t0
            partes.append(c)
            if j.get("done"):
                final = j
    total = time.perf_counter() - t0
    texto = "".join(partes)
    ev, evd = final.get("eval_count") or 0, (final.get("eval_duration") or 0) / 1e9
    pe, ped = final.get("prompt_eval_count") or 0, (final.get("prompt_eval_duration") or 0) / 1e9
    baja = texto.lower()
    return {"carga_s": round((final.get("load_duration") or 0) / 1e9, 2), "ttft_s": round(ttft or total, 2), "total_s": round(total, 2),
            "tokens_entrada": pe, "prompt_tok_s": round(pe / ped, 1) if ped else None, "tokens_salida": ev, "salida_tok_s": round(ev / evd, 1) if evd else None,
            "fin": final.get("done_reason"), "palabras": len(texto.split()),
            "aguja": "factur" in baja and bool(re.search(r"sin (asignar|responsable)|no (tiene|hay|cuenta con)( asignad[oa])?( un| ning[uú]n)? responsable|responsable[^.]{0,30}(sin asignar|no asignado|ninguno)", baja)),
            "cita_aguja": "[INC-000777]" in texto, "cita_inventada": bool(re.search(r"\[INC-(?!000777\]|1001\d\d\])\d+\]", texto)),
            "bloque_codigo": "```" in texto, "texto_inicio": texto[:160].replace("\n", " "), "texto": texto}


def concurrencia(mensajes: list[dict], num_ctx: int, n: int = 2) -> list[dict]:
    res: list[dict] = [{}] * n

    def uno(i):
        res[i] = generar(mensajes, num_ctx)

    hilos = [threading.Thread(target=uno, args=(i,)) for i in range(n)]
    t0 = time.perf_counter()
    for h in hilos:
        h.start()
    for h in hilos:
        h.join()
    return [{"pared_total_s": round(time.perf_counter() - t0, 2), **r} for r in res]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--ctx", default="8192,12288,16384")
    ap.add_argument("--calientes", type=int, default=2)
    ap.add_argument("--salida", required=True)
    a = ap.parse_args()
    cs = casos()
    filas = []
    for ctx in [int(x) for x in a.ctx.split(",")]:
        descargar()
        for i, (nombre, msgs) in enumerate(cs.items()):
            for rep in range(a.calientes + (1 if i == 0 else 0)):
                frio = i == 0 and rep == 0
                r = generar(msgs, ctx)
                fila = {"num_ctx": ctx, "caso": nombre, "frio": frio, "rep": rep, **r, **vram()}
                filas.append(fila)
                print(json.dumps({k: fila[k] for k in ("num_ctx", "caso", "frio", "carga_s", "ttft_s", "total_s", "tokens_entrada", "tokens_salida", "salida_tok_s", "fin", "aguja", "cita_aguja", "gpu_pct", "nvidia_smi_usada_mb")}), flush=True)
    conc = {"num_ctx": int(a.ctx.split(",")[0]), "caso": "M_organizacion", "resultados": concurrencia(cs["M_organizacion"], int(a.ctx.split(",")[0]))}
    print(json.dumps({"concurrencia": [{k: x[k] for k in ("pared_total_s", "ttft_s", "total_s", "fin")} for x in conc["resultados"]]}), flush=True)
    sal = Path(a.salida)
    sal.parent.mkdir(parents=True, exist_ok=True)
    sal.write_text(json.dumps({"modelo": MODELO, "fecha": time.strftime("%Y-%m-%dT%H:%M:%S"), "ollama": _get("/api/version"), "filas": filas, "concurrencia": conc},
                              ensure_ascii=False, indent=1), encoding="utf-8")
    print("escrito", sal)


if __name__ == "__main__":
    main()
