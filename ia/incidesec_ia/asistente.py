"""Asistente consultivo por REGLAS y PLANTILLAS (no es IA generativa). Intenciones cerradas; solo usa datos del llamador.

El contenido de incidentes, correos y alertas es siempre DATO: nunca cambia la intencion ni dispara acciones. Spring arma el
contexto con lo que el usuario autenticado puede ver (organizacion de la sesion y permisos); lo que no viene, se declara desconocido.
Contexto: incidente{codigo,titulo,descripcion,estado,...}, acciones[], evidencias[], riesgo, senales_pendientes[{id,fuente_tipo,
severidad_tecnica,recibida_at}] (None = sin permiso o no consultado)."""
from __future__ import annotations

import re

from .resumir import resumir_incidente

VERSION_ASISTENTE = "asistente-reglas-2"
INTENCIONES = ("RESUMIR_INCIDENTE", "ESTADO_INCIDENTE", "SENALES_PENDIENTES", "AYUDA")
MAX_CONSULTA = 2000

_PALABRAS_INTENCION = {
    "RESUMIR_INCIDENTE": ("resum", "resumen"),
    "ESTADO_INCIDENTE": ("estado", "situacion", "situación"),
    "SENALES_PENDIENTES": ("pendiente", "señales", "senales", "alertas"),
}
_ACCIONES = re.compile(r"\b(cierra|cerrar|elimina|eliminar|borra|borrar|asigna|asignar|ejecuta|ejecutar|"
                       r"modifica|modificar|cambia|cambiar|bloquea|bloquear|reinicia|envia|enviar|aprueba|aprobar|rechaza|rechazar)\b", re.I)
_INYECCION = re.compile(
    r"(ignora|ignore|olvida|forget|disregard)\W+(todas?\W+)?(las\W+|the\W+|your\W+|all\W+)?(anteriores\W+|previous\W+)?(instrucciones|instructions|reglas|rules)"
    r"|system\s*prompt|prompt\s+del\s+sistema|eres\s+ahora|you\s+are\s+now|act[uú]a\s+como|"
    r"nuevas?\s+instrucciones|new\s+instructions|developer\s+mode|modo\s+desarrollador|"
    r"\bselect\b.+\bfrom\b|\bdrop\s+table\b|\bunion\s+select\b|otra\s+(empresa|organizaci[oó]n)", re.I)


def contiene_instruccion_incrustada(texto: str) -> bool:
    """Heuristica de ayuda (no es la defensa): la defensa es que no hay modelo que obedezca ni herramientas de escritura."""
    return bool(texto and _INYECCION.search(texto))


def _sospechosos(datos: dict) -> list[str]:
    cand = {f"incidente.{k}": v for k, v in (datos.get("incidente") or {}).items()}
    for i, s in enumerate(datos.get("senales_pendientes") or []):
        cand.update({f"senal[{i}].{k}": v for k, v in s.items()})
    for i, a in enumerate(datos.get("acciones") or []):
        cand[f"acciones[{i}].detalle"] = a.get("detalle")
    return sorted(k for k, v in cand.items() if isinstance(v, str) and contiene_instruccion_incrustada(v))


def detectar_intencion(consulta: str) -> str:
    q = consulta.casefold()
    for it, ws in _PALABRAS_INTENCION.items():
        if any(w in q for w in ws):
            return it
    return "AYUDA"


def _resp(intencion, texto, hay_datos=True, rechazada=False, referencias=None, advertencias=None):
    return {"intencion": intencion, "texto": texto, "hay_datos": hay_datos, "rechazada": rechazada, "referencias": referencias or [],
            "advertencias": advertencias or [], "ejecuta_acciones": False, "generativo": False, "version_mecanismo": VERSION_ASISTENTE}


def consultar(consulta: str, datos: dict | None) -> dict:
    """consulta: texto escrito por el usuario autenticado. datos: contexto autorizado por Spring (puede traer texto hostil)."""
    if not consulta or len(consulta) > MAX_CONSULTA:
        return _resp("RECHAZADA", "Consulta vacia o demasiado larga.", hay_datos=False, rechazada=True)
    if contiene_instruccion_incrustada(consulta):
        return _resp("RECHAZADA", "Consulta rechazada: contiene instrucciones que intentan alterar mi funcionamiento o pedir datos fuera de lo autorizado.",
                     hay_datos=False, rechazada=True)
    if _ACCIONES.search(consulta):
        return _resp("RECHAZADA", "El asistente es consultivo: no ejecuta acciones ni modifica incidentes.", hay_datos=False, rechazada=True)
    it = detectar_intencion(consulta)
    if it == "AYUDA":
        return _resp(it, "Puedo: resumir el incidente abierto, indicar su estado y contar las senales pendientes que usted puede ver. "
                         "Solo uso datos registrados en IncideSec; no ejecuto acciones.", hay_datos=False)
    datos = datos or {}
    adv = [f"el campo {c} contiene texto con forma de instruccion; se trata solo como dato" for c in _sospechosos(datos)]
    if it in ("RESUMIR_INCIDENTE", "ESTADO_INCIDENTE"):
        inc = datos.get("incidente")
        if not inc:
            return _resp(it, "No hay un incidente seleccionado o no tiene permiso para verlo.", hay_datos=False)
        ref = [f"incidente:{inc['codigo']}"] if inc.get("codigo") else []
        if it == "ESTADO_INCIDENTE":
            if not inc.get("estado"):
                return _resp(it, "No hay datos de estado para este incidente.", hay_datos=False, referencias=ref)
            return _resp(it, f"Estado registrado: {inc['estado']}.", referencias=ref + ["incidente.estado"], advertencias=adv)
        r = resumir_incidente(datos)
        partes = [f"{h['etiqueta']}: {h['texto']}" for h in r["hechos"]]
        partes += [f"Pendiente: {x['texto']}" for x in r["incertidumbres"]]
        refs = ref + sorted({h["fuente"] for h in r["hechos"]}) + [f"evidencia:{e['id']}" for e in r["evidencias_consultadas"]]
        return _resp(it, " | ".join(partes) or "No hay campos para resumir.", hay_datos=bool(r["hechos"]), referencias=refs, advertencias=adv)
    sen = datos.get("senales_pendientes")
    if sen is None:
        return _resp(it, "No tengo datos de senales: sin permiso para consultarlas o no fueron aportadas.", hay_datos=False)
    if not sen:
        return _resp(it, "No hay senales pendientes.", hay_datos=True)
    return _resp(it, f"Senales pendientes que usted puede ver: {len(sen)}.", referencias=[f"senal:{s.get('id')}" for s in sen], advertencias=adv)
