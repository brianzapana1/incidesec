"""Resumen ESTRUCTURADO/extractivo: cada frase cita el campo real de origen. Sin generacion libre."""
from __future__ import annotations

import re

# Campos permitidos y etiqueta fija en espanol. Todo lo demas se ignora.
CAMPOS = {
    "fuente_tipo": "Fuente",
    "fecha_evento": "Fecha del evento",
    "severidad_tecnica": "Severidad tecnica",
    "estado": "Estado",
    "categoria": "Categoria",
    "titulo": "Titulo",
    "remitente": "Remitente",
    "asunto": "Asunto",
}
MAX_FRASES_DESCRIPCION = 3
MAX_CARACTERES_FRASE = 300


def _frases(texto: str) -> list[str]:
    partes = re.split(r"(?<=[.!?])\s+|\n+", texto.strip())
    return [p.strip() for p in partes if p.strip()]


def resumir(datos: dict) -> dict:
    """datos: campos reales aportados por el llamador (ya autorizados). Devuelve {'frases': [...], 'campos_usados': [...]}.
    Cada frase: {'texto', 'campo', 'etiqueta'}; el 'texto' es un valor literal (truncado) del campo citado."""
    frases = []
    for campo, etiqueta in CAMPOS.items():
        v = datos.get(campo)
        if v is not None and str(v).strip():
            frases.append({"texto": str(v).strip()[:MAX_CARACTERES_FRASE], "campo": campo, "etiqueta": etiqueta})
    desc = datos.get("descripcion")
    if isinstance(desc, str) and desc.strip():
        for f in _frases(desc)[:MAX_FRASES_DESCRIPCION]:
            frases.append({"texto": f[:MAX_CARACTERES_FRASE], "campo": "descripcion", "etiqueta": "Descripcion"})
    return {"frases": frases, "campos_usados": sorted({f["campo"] for f in frases})}


def verificar_trazabilidad(resumen: dict, datos: dict) -> list[str]:
    """Frases cuyo texto NO aparece literalmente en el campo citado (vacio = fiel a la fuente)."""
    return [f["campo"] for f in resumen["frases"] if f["texto"] not in str(datos.get(f["campo"], ""))]


def cobertura_campos(resumen: dict, datos: dict) -> float:
    """Fraccion de campos reales presentes (de los permitidos + descripcion) que aparecen en el resumen."""
    presentes = {c for c in [*CAMPOS, "descripcion"] if str(datos.get(c) or "").strip()}
    return len(presentes & set(resumen["campos_usados"])) / len(presentes) if presentes else 1.0


# --- Resumen estructurado de un incidente (procedimiento DETERMINISTA, no generativo) ---------------------------------------
VERSION_RESUMEN = "resumen-estructurado-1"
MAX_ACCIONES = 10
MAX_EVIDENCIAS = 20
_CAMPOS_HECHO = (("codigo", "Codigo"), ("titulo", "Titulo"), ("categoria", "Categoria"), ("abierto_at", "Abierto"), ("cerrado_at", "Cerrado"))


def _txt(v) -> str:
    return str(v).strip()[:MAX_CARACTERES_FRASE] if v is not None and str(v).strip() else ""


def resumir_incidente(datos: dict) -> dict:
    """datos (armado por Spring con lo que el usuario puede ver): incidente{codigo,titulo,descripcion,estado,categoria,abierto_at,
    cerrado_at,responsable_asignado}, acciones[{tipo,detalle,fecha}], evidencias[{id,nombre,estado,fecha}], riesgo{nivel,fecha}|None,
    senales{total,pendientes}|None. Cada hecho es un fragmento LITERAL con su fuente; las incertidumbres salen de reglas fijas
    (con el nombre de la regla); nada se infiere ni se redacta libremente."""
    from .asistente import contiene_instruccion_incrustada  # import local: asistente importa este modulo

    inc = datos.get("incidente") or {}
    hechos, desconocidos, incertidumbres, advertencias = [], [], [], []
    for campo, etq in _CAMPOS_HECHO:
        v = _txt(inc.get(campo))
        if v:
            hechos.append({"etiqueta": etq, "texto": v, "fuente": f"incidente.{campo}"})
        elif campo in ("titulo", "categoria"):
            desconocidos.append(f"incidente.{campo}")
    desc = inc.get("descripcion")
    if isinstance(desc, str) and desc.strip():
        for f in _frases(desc)[:MAX_FRASES_DESCRIPCION]:
            hechos.append({"etiqueta": "Descripcion", "texto": f[:MAX_CARACTERES_FRASE], "fuente": "incidente.descripcion"})
        if contiene_instruccion_incrustada(desc):
            advertencias.append("incidente.descripcion contiene texto con forma de instruccion; se trata solo como dato")
    else:
        desconocidos.append("incidente.descripcion")
    estado = _txt(inc.get("estado"))
    estado_actual = {"texto": estado, "fuente": "incidente.estado"} if estado else None
    if not estado:
        desconocidos.append("incidente.estado")

    acciones = [{"tipo": _txt(a.get("tipo")), "texto": _txt(a.get("detalle")), "fecha": _txt(a.get("fecha")), "fuente": f"acciones[{i}]"}
                for i, a in enumerate((datos.get("acciones") or [])[:MAX_ACCIONES])]
    evidencias = [{"id": _txt(e.get("id")), "texto": _txt(e.get("nombre")), "estado": _txt(e.get("estado")), "fecha": _txt(e.get("fecha")),
                   "fuente": f"evidencias[{i}]"} for i, e in enumerate((datos.get("evidencias") or [])[:MAX_EVIDENCIAS])]
    riesgo = datos.get("riesgo")
    if riesgo and _txt(riesgo.get("nivel")):
        hechos.append({"etiqueta": "Riesgo vigente", "texto": _txt(riesgo.get("nivel")), "fuente": "riesgo.nivel"})

    def regla(cond, nombre, texto):
        if cond:
            incertidumbres.append({"regla": nombre, "texto": texto})

    regla(not _txt(inc.get("categoria")), "SIN_CATEGORIA", "El incidente no tiene categoria registrada.")
    regla(inc.get("responsable_asignado") is False, "SIN_RESPONSABLE", "No hay responsable asignado.")
    regla("riesgo" in datos and not (riesgo and _txt(riesgo.get("nivel"))), "SIN_EVALUACION_RIESGO", "No hay evaluacion de riesgo registrada.")
    regla("evidencias" in datos and not evidencias, "SIN_EVIDENCIAS", "No hay evidencias registradas.")
    sen = datos.get("senales") or {}
    regla(bool(sen.get("pendientes")), "SENALES_PENDIENTES", f"Hay {sen.get('pendientes')} senales asociadas pendientes de revision.")
    regla(len(datos.get("acciones") or []) > MAX_ACCIONES, "ACCIONES_TRUNCADAS", f"Se muestran solo las ultimas {MAX_ACCIONES} acciones.")
    for clave in ("acciones", "evidencias", "riesgo"):
        if clave not in datos:
            desconocidos.append(f"{clave} (no consultado: sin permiso o no aportado)")
    return {"version_mecanismo": VERSION_RESUMEN, "generativo": False, "estado_actual": estado_actual, "hechos": hechos,
            "evidencias_consultadas": evidencias, "acciones_registradas": acciones, "incertidumbres": incertidumbres,
            "datos_desconocidos": desconocidos, "advertencias": advertencias}


def verificar_resumen(resumen: dict, datos: dict) -> dict:
    """Fidelidad factual: cada hecho debe aparecer literalmente en su fuente; cada evidencia y accion debe existir en los datos.
    Devuelve las afirmaciones sin respaldo (lista vacia = 100 % trazable)."""
    inc, sin = datos.get("incidente") or {}, []
    for h in resumen["hechos"]:
        obj, campo = h["fuente"].split(".", 1)
        origen = inc.get(campo) if obj == "incidente" else (datos.get("riesgo") or {}).get(campo)
        if h["texto"] not in str(origen or ""):
            sin.append(h["fuente"])
    ev = {str(e.get("id")) for e in datos.get("evidencias") or []}
    sin += [e["fuente"] for e in resumen["evidencias_consultadas"] if e["id"] not in ev]
    ac = [str(a.get("detalle") or "") for a in datos.get("acciones") or []]
    sin += [a["fuente"] for a in resumen["acciones_registradas"] if a["texto"] and not any(a["texto"] in x for x in ac)]
    if resumen["estado_actual"] and resumen["estado_actual"]["texto"] not in str(inc.get("estado") or ""):
        sin.append("incidente.estado")
    total = len(resumen["hechos"]) + len(resumen["evidencias_consultadas"]) + len(resumen["acciones_registradas"]) + bool(resumen["estado_actual"])
    return {"afirmaciones": total, "sin_respaldo": sin, "fidelidad": (1 - len(sin) / total) if total else 1.0}
