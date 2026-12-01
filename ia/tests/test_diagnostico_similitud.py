"""El diagnostico de similitud: la configuracion 'actual' replica exactamente a Recuperador y la 'revisada' distingue la negacion que 'actual' ignora."""
from incidesec_ia import diagnostico_similitud as d


def test_la_configuracion_actual_replica_al_recuperador():
    d._verificar_equivalencia_con_recuperador()


def test_conservar_negaciones_hace_visible_la_polaridad():
    a = "Inicio de sesion con autorizacion del responsable"
    o = "Inicio de sesion sin autorizacion del responsable"
    assert d._sim(d.CONFIGS["actual (coseno-2)"], a, [o])[0] > 0.999999  # defecto conocido: 'sin' se descarta
    assert d._sim(d.CONFIGS["revisada (conserva negaciones)"], a, [o])[0] < 0.999999
