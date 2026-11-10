"""Esquema y validacion del dataset. Los mensajes de error nunca incluyen el texto de los ejemplos."""
from __future__ import annotations

ABSTENCION = "DESCONOCIDA"
# PROPUESTA (ver docs/ia/TAXONOMIA_PROPUESTA.md). No aprobada ni alineada aun con categorias_incidente de una organizacion.
ETIQUETAS_PROPUESTAS = (
    "PHISHING",
    "MALWARE",
    "ACCESO_NO_AUTORIZADO",
    "VULNERABILIDAD_CONFIGURACION",
    "USO_INDEBIDO_DE_DATOS",
    "EVENTO_BENIGNO",
    ABSTENCION,
)
COLUMNAS = ("id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario")
FUENTES = ("CORREO", "WAZUH", "REPORTE_PUBLICO")  # REPORTE_PUBLICO: resumenes de incidentes publicos (VCDB); no es un canal de IncideSec
TIPOS_EJEMPLO = ("SINTETICO", "PUBLICO", "REAL_AUTORIZADO", "SINTETICO_PRUEBA")
TIPO_PRUEBA = "SINTETICO_PRUEBA"  # solo para pruebas de logica; nunca para entrenar/evaluar de verdad


def validar_filas(filas, etiquetas=ETIQUETAS_PROPUESTAS, permitir_prueba=False, permitir_sin_etiqueta=False):
    """Devuelve lista de errores (vacia = valido). permitir_sin_etiqueta: solo datasets pendientes de anotacion humana."""
    if not filas:
        return ["dataset vacio"]
    errores = [f"falta columna obligatoria: {c}" for c in COLUMNAS if c not in filas[0]]
    if errores:
        return errores
    ids = set()
    for i, f in enumerate(filas, start=1):
        for col in COLUMNAS:
            v = f.get(col)
            if col == "etiqueta" and permitir_sin_etiqueta and v == "":
                continue
            if not isinstance(v, str) or not v.strip():
                errores.append(f"fila {i}: {col} vacio o no es texto")
        if f.get("id_ejemplo") in ids:
            errores.append(f"fila {i}: id_ejemplo repetido")
        ids.add(f.get("id_ejemplo"))
        if f.get("etiqueta") not in etiquetas and not (permitir_sin_etiqueta and f.get("etiqueta") == ""):
            errores.append(f"fila {i}: etiqueta fuera del conjunto permitido")
        if f.get("fuente") not in FUENTES:
            errores.append(f"fila {i}: fuente no permitida")
        t = f.get("tipo_ejemplo")
        if t not in TIPOS_EJEMPLO:
            errores.append(f"fila {i}: tipo_ejemplo no permitido")
        elif t == TIPO_PRUEBA and not permitir_prueba:
            errores.append(f"fila {i}: SINTETICO_PRUEBA no se acepta fuera de pruebas de logica")
    return errores


def exigir_valido(filas, **kw):
    errores = validar_filas(filas, **kw)
    if errores:
        raise ValueError("dataset invalido: " + "; ".join(errores[:20]))
