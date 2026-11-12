"""Pruebas de LOGICA (no evaluacion cientifica). Ver aviso en conftest.py."""
from conftest import fila
from incidesec_ia.limpieza import agrupar_relacionados, deduplicar, normalizar
from incidesec_ia.particion import dividir, verificar_fuga


def test_normalizar():
    assert normalizar("  Hola   MUNDO ") == "hola mundo"


def test_deduplica_exacto_casi_y_reporta_conflicto():
    filas = [
        fila("A1", "Correo urgente pide verificar cuenta bancaria ahora mismo en banco.invalid"),
        fila("A2", "correo  URGENTE pide verificar cuenta bancaria ahora mismo en banco.invalid"),
        fila("A3", "Correo urgente pide verificar cuenta bancaria ahora mismo en banco.invalid hoy", etiqueta="MALWARE"),
        fila("B1", "Intentos de fuerza bruta contra escritorio remoto", etiqueta="ACCESO_NO_AUTORIZADO"),
    ]
    unicas, inf = deduplicar(filas, umbral=0.9)
    assert [f["id_ejemplo"] for f in unicas] == ["A1", "B1"]
    assert inf["exactos"] == ["A2"] and inf["casi_duplicados"] == ["A3"]
    assert ("A1", "A3") in inf["conflictos_etiqueta"]
    assert deduplicar(filas, umbral=0.9)[1] == inf  # determinista


def test_grupos_unen_declarados_y_similares():
    filas = [
        fila("X1", "alerta de troyano en ejecutable", "MALWARE", grupo="GA"),
        fila("X2", "texto completamente distinto sobre otra cosa", "MALWARE", grupo="GA"),
        fila("X3", "alerta de troyano en ejecutable descargado", "MALWARE", grupo="GB"),
        fila("X4", "mensaje aislado sin relacion alguna", "PHISHING", grupo="GC"),
    ]
    g = agrupar_relacionados(filas, umbral=0.6)
    assert g["X1"] == g["X2"] == g["X3"]  # GA declarado + similitud X1~X3
    assert g["X4"] != g["X1"]


def test_minhash_lsh_da_lo_mismo_que_la_comparacion_exacta(monkeypatch, filas):
    """Por encima de LIMITE_EXACTO se usa MinHash-LSH + Jaccard exacto: en este conjunto coincide con todos los pares."""
    import incidesec_ia.limpieza as limp
    exacto_u, exacto_i = deduplicar(filas, umbral=0.9)
    exacto_g = agrupar_relacionados(exacto_u, umbral=0.6)
    monkeypatch.setattr(limp, "LIMITE_EXACTO", 0)
    lsh_u, lsh_i = limp.deduplicar(filas, umbral=0.9)
    assert [f["id_ejemplo"] for f in lsh_u] == [f["id_ejemplo"] for f in exacto_u] and lsh_i == exacto_i
    lsh_g = limp.agrupar_relacionados(lsh_u, umbral=0.6)
    particion = lambda g: sorted(sorted(i for i in g if g[i] == r) for r in set(g.values()))
    assert particion(lsh_g) == particion(exacto_g)
    assert limp.deduplicar(filas, umbral=0.9)[1] == lsh_i  # determinista


def test_conflictos_de_etiqueta_excluyen_ambos_miembros_sin_elegir_etiqueta():
    from incidesec_ia.corpus.tarea import excluir_conflictos
    filas = [fila("A1", "Oferta exclusiva gane dinero rapido haga clic aqui ahora", etiqueta="NO_DESEADO"),
             fila("A2", "oferta exclusiva gane dinero rapido haga clic aqui ahora", etiqueta="DESEADO"),
             fila("B1", "Reunion del equipo el martes a las diez en la sala", etiqueta="DESEADO")]
    for f in filas:
        f["estado"] = "CATEGORIA_CONOCIDA"
    assert excluir_conflictos(filas) == ["A1", "A2"]


def test_particion_sin_fuga_determinista_y_completa(filas):
    grupos = agrupar_relacionados(filas)
    a = dividir(filas, grupos, semilla=7)
    b = dividir(filas, grupos, semilla=7)
    ids = lambda p: {k: [f["id_ejemplo"] for f in v] for k, v in p.items()}
    assert ids(a) == ids(b)
    assert sum(len(v) for v in a.values()) == len(filas)
    assert len({i for v in ids(a).values() for i in v}) == len(filas)
    f = verificar_fuga(a, grupos)
    assert f["grupos_en_varias_particiones"] == [] and f["textos_duplicados_entre_particiones"] == 0


def test_verificador_detecta_fuga_inyectada(filas):
    grupos = agrupar_relacionados(filas)
    p = dividir(filas, grupos, semilla=1)
    donante = next(k for k in ("val", "test") if p[k])
    p["train"].append(p[donante][0])  # fuga artificial
    assert verificar_fuga(p, grupos)["grupos_en_varias_particiones"]
