"""Auditoria de datos con un corpus SINTETICO minimo: matriz por fuente/clase/particion, gemelos entre particiones y etiquetas en conflicto."""
from incidesec_ia.auditar_datos import auditar, normalizar


def _fila(i, texto, clase, origen):
    return {"id_ejemplo": i, "texto": texto, "etiqueta": clase, "fuente": "CORREO", "procedencia": f"x; origen={origen}; idioma=es"}


def test_cuenta_por_fuente_clase_y_particion_y_detecta_gemelos_con_etiqueta_distinta():
    filas = [
        _fila("1", "Su paquete esta esperando, confirme ahora mismo en el enlace", "PHISHING", "A"),
        _fila("2", "SU PAQUETE ESTA ESPERANDO!!! confirme ahora mismo en el enlace", "LEGITIMO", "B"),
        _fila("3", "Reunion el lunes para revisar el informe trimestral de ventas", "LEGITIMO", "B"),
    ]
    r = auditar(filas, {"train": ["1", "3"], "val": ["2"], "test": []})
    assert r["por_particion"] == {"train": 2, "val": 1}
    assert {(c["fuente"], c["clase"], c["particion"]): c["n"] for c in r["matriz"]}[("A", "PHISHING", "train")] == 1
    d = r["duplicados_exactos_normalizados"]
    assert d["grupos"] == 1 and d["grupos_que_cruzan_particiones"] == 1 and d["grupos_con_etiquetas_distintas"] == 1
    assert d["mensajes_val_o_test_con_gemelo_en_train"] == 1


def test_normalizar_ignora_mayusculas_y_signos():
    assert normalizar("Hola,  MUNDO!!") == normalizar("hola mundo")
