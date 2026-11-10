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
