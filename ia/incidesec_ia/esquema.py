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
TIPOS_EJEMPLO = ("SINTETICO", "PUBLICO", "REAL_AUTORIZADO", "SINTETICO_PRUEBA", "SIMULADO_LABORATORIO")  # SIMULADO_LABORATORIO: testbeds (AIT-ADS)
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


# --- Taxonomia v2 (dos ejes; PROPUESTA no aprobada, docs/ia/TAXONOMIA_RECOMENDADA_V2.md) ---------------------------------
VERSION_TAXONOMIA = "v2-PROPUESTA-no-aprobada"
CATEGORIAS_V2 = ("PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS", "VULNERABILIDAD_CONFIGURACION", "EVENTO_BENIGNO")
CATEGORIA_CONOCIDA, EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE = "CATEGORIA_CONOCIDA", "EVIDENCIA_INSUFICIENTE", "FUERA_DE_ALCANCE"
ESTADOS_V2 = (CATEGORIA_CONOCIDA, EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE)  # la abstencion la produce SOLO el modelo
ABSTENCION_V2 = "ABSTENCION"  # salida del modelo; nunca etiqueta de entrenamiento
# Desde el hito IA-DATA (docs/ia/COMPARACION_CORPUS.md): A=incidentes publicos (VCDB, EuRepoC), B=SpaPhish, C=MeAJOR, D=AIT-ADS (simulado),
# E=laboratorio propio IncideSec (antes "C"), ENSAYO=sintetico de prueba de logica. Cada letra tiene un unico significado.
CORPUS = ("A", "B", "C", "D", "E", "ENSAYO")
COLUMNAS_V2 = COLUMNAS + ("estado", "corpus")


def validar_filas_v2(filas, permitir_prueba=False, categorias=CATEGORIAS_V2):
    """Formato v2: etiqueta = categoria del eje A solo si estado = CATEGORIA_CONOCIDA; en otro caso etiqueta vacia.
    categorias: conjunto permitido; por defecto la taxonomia v2. Una tarea independiente (p. ej. binaria con etiquetas ORIGINALES de una
    fuente publica) declara el suyo: nunca se mezcla con la taxonomia IncideSec."""
    if not filas:
        return ["dataset vacio"]
    errores = [f"falta columna obligatoria: {c}" for c in COLUMNAS_V2 if c not in filas[0]]
    if errores:
        return errores
    ids = set()
    for i, f in enumerate(filas, start=1):
        for col in COLUMNAS_V2:
            if col == "etiqueta":
                continue
            v = f.get(col)
            if not isinstance(v, str) or not v.strip():
                errores.append(f"fila {i}: {col} vacio o no es texto")
        if f.get("id_ejemplo") in ids:
            errores.append(f"fila {i}: id_ejemplo repetido")
        ids.add(f.get("id_ejemplo"))
        es, et = f.get("estado"), (f.get("etiqueta") or "")
        if es not in ESTADOS_V2:
            errores.append(f"fila {i}: estado fuera del conjunto v2")
        elif es == CATEGORIA_CONOCIDA and et not in categorias:
            errores.append(f"fila {i}: CATEGORIA_CONOCIDA exige una categoria del conjunto declarado")
        elif es != CATEGORIA_CONOCIDA and et:
            errores.append(f"fila {i}: con estado {es} la etiqueta va vacia")
        if f.get("fuente") not in FUENTES:
            errores.append(f"fila {i}: fuente no permitida")
        if f.get("corpus") not in CORPUS:
            errores.append(f"fila {i}: corpus no permitido")
        t = f.get("tipo_ejemplo")
        if t not in TIPOS_EJEMPLO:
            errores.append(f"fila {i}: tipo_ejemplo no permitido")
        elif t == TIPO_PRUEBA and not permitir_prueba:
            errores.append(f"fila {i}: SINTETICO_PRUEBA no se acepta fuera de pruebas de logica")
        elif (t == TIPO_PRUEBA) != (f.get("corpus") == "ENSAYO"):
            errores.append(f"fila {i}: SINTETICO_PRUEBA y corpus ENSAYO van siempre juntos")
    return errores


def exigir_valido_v2(filas, **kw):
    errores = validar_filas_v2(filas, **kw)
    if errores:
        raise ValueError("dataset v2 invalido: " + "; ".join(errores[:20]))


def etiqueta_combinada(f) -> str:
    """Categoria si CATEGORIA_CONOCIDA; si no, el estado (se usa para estratificar y para el acuerdo)."""
    return f["etiqueta"] if f["estado"] == CATEGORIA_CONOCIDA else f["estado"]
