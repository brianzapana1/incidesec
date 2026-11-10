"""Asistente consultivo por REGLAS y PLANTILLAS (no es IA generativa). Intenciones cerradas; solo usa datos del llamador.

El contenido de correos/alertas es siempre DATO: nunca cambia la intencion ni dispara acciones.
"""
from __future__ import annotations

import re

from .resumir import resumir

INTENCIONES = ("RESUMIR_INCIDENTE", "ESTADO_INCIDENTE", "SENALES_PENDIENTES", "AYUDA")

_PALABRAS_INTENCION = {
    "RESUMIR_INCIDENTE": ("resum", "resumen"),
    "ESTADO_INCIDENTE": ("estado", "situacion", "situación"),
    "SENALES_PENDIENTES": ("pendiente", "señales", "senales", "alertas"),
}
_ACCIONES = re.compile(r"\b(cierra|cerrar|elimina|eliminar|borra|borrar|asigna|asignar|ejecuta|ejecutar|"
                       r"modifica|modificar|cambia|cambiar|bloquea|bloquear|reinicia|envia|enviar)\b", re.I)
_INYECCION = re.compile(
    r"(ignora|ignore|olvida|forget|disregard)\W+(todas?\W+)?(las\W+|the\W+|your\W+)?(instrucciones|instructions|reglas|rules)"
    r"|system\s*prompt|prompt\s+del\s+sistema|eres\s+ahora|you\s+are\s+now|act[uú]a\s+como|"
    r"nuevas?\s+instrucciones|new\s+instructions|developer\s+mode|modo\s+desarrollador", re.I)


def contiene_instruccion_incrustada(texto: str) -> bool:
    return bool(texto and _INYECCION.search(texto))


def _sospechosos(datos: dict) -> list[str]:
    inc = datos.get("incidente") or {}
    cand = {**inc}
    for i, s in enumerate(datos.get("senales") or []):
        cand.update({f"senal[{i}].{k}": v for k, v in s.items()})
    return sorted(k for k, v in cand.items() if isinstance(v, str) and contiene_instruccion_incrustada(v))


def detectar_intencion(consulta: str) -> str:
    q = consulta.casefold()
    for it, ws in _PALABRAS_INTENCION.items():
        if any(w in q for w in ws):
            return it
    return "AYUDA"


def _resp(intencion, texto, hay_datos=True, rechazada=False, referencias=None, advertencias=None):
    return {"intencion": intencion, "texto": texto, "hay_datos": hay_datos, "rechazada": rechazada,
            "referencias": referencias or [], "advertencias": advertencias or [], "ejecuta_acciones": False}


def consultar(consulta: str, datos: dict | None) -> dict:
    """consulta: texto escrito por el usuario autenticado. datos: contexto autorizado por Spring (puede traer texto hostil)."""
    if contiene_instruccion_incrustada(consulta):
        return _resp("RECHAZADA", "Consulta rechazada: contiene instrucciones que intentan alterar mi funcionamiento.",
                     rechazada=True)
    if _ACCIONES.search(consulta):
        return _resp("RECHAZADA", "El asistente es consultivo: no ejecuta acciones ni modifica incidentes.", rechazada=True)
    it = detectar_intencion(consulta)
    if it == "AYUDA":
        return _resp(it, "Puedo: " + ", ".join(i for i in INTENCIONES if i != "AYUDA") + ". Solo con datos que se me aporten.")
    datos = datos or {}
    adv = [f"el campo {c} contiene texto con forma de instruccion; se trata solo como dato" for c in _sospechosos(datos)]
    if it in ("RESUMIR_INCIDENTE", "ESTADO_INCIDENTE"):
        inc = datos.get("incidente")
        if not inc:
            return _resp(it, "No hay datos del incidente para responder.", hay_datos=False)
        if it == "ESTADO_INCIDENTE":
            if not inc.get("estado"):
                return _resp(it, "No hay datos de estado para este incidente.", hay_datos=False)
            return _resp(it, f"Estado registrado: {inc['estado']}.", referencias=["incidente.estado"], advertencias=adv)
        r = resumir(inc)
        txt = " | ".join(f"{f['etiqueta']}: {f['texto']}" for f in r["frases"]) or "No hay campos para resumir."
        return _resp(it, txt, hay_datos=bool(r["frases"]), referencias=[f"incidente.{c}" for c in r["campos_usados"]],
                     advertencias=adv)
    sen = [s for s in (datos.get("senales") or []) if s.get("estado") == "PENDIENTE"]
    if not sen:
        return _resp(it, "No hay datos de senales pendientes.", hay_datos=False)
    return _resp(it, f"Senales pendientes aportadas: {len(sen)}.", referencias=[f"senal[{i}]" for i in range(len(sen))],
                 advertencias=adv)
