package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.AsignacionesWazuh;

class AsignacionesWazuhTest {

    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();

    @Test
    void asignaPorInstanciaYAgenteYNormalizaLaInstancia() {
        AsignacionesWazuh s = new AsignacionesWazuh(a + "@Wazuh.Incidesec.Internal.:9200=001|003, " + b + "@wazuh.incidesec.internal:9200=002,"
                + b + "@otra.sede:9200=001");
        String inst = AsignacionesWazuh.instancia("https://WAZUH.incidesec.internal.:9200/ruta");
        assertEquals("wazuh.incidesec.internal:9200", inst);
        assertTrue(s.asignado(a, inst, "001"));
        assertFalse(s.asignado(b, inst, "001"), "el 001 de esta instancia no es de B");
        assertTrue(s.asignado(b, inst, "002"));
        assertTrue(s.asignado(b, "otra.sede:9200", "001"), "otra instalacion puede repetir el id");
        assertFalse(s.asignado(a, "otra.sede:9200", "001"));
        assertFalse(s.asignado(a, "wazuh.incidesec.internal:443", "001"), "otro puerto es otra instancia");
        assertEquals(Set.of("001", "003"), s.asignados(a, inst, Set.of("001", "002", "003", "999")));
        assertEquals("h:443", AsignacionesWazuh.instancia("https://h"));
        assertNull(AsignacionesWazuh.instancia("no es url"));
        assertFalse(new AsignacionesWazuh("").asignado(a, inst, "001"), "sin configuracion no hay nada asignado");
    }

    @Test
    void unaConfiguracionContradictoriaOMalFormadaAbortaElArranque() {
        assertThrows(IllegalStateException.class, () -> new AsignacionesWazuh(a + "@w:9200=001," + b + "@W.:9200=001"), "un agente en dos organizaciones");
        for (String malo : new String[] {"no-uuid@w:9200=001", a + "w:9200=001", a + "@w:9200=", a + "@w:9200=00 1", a + "@w:9200=a;b"}) {
            assertThrows(IllegalStateException.class, () -> new AsignacionesWazuh(malo), malo);
        }
        new AsignacionesWazuh(a + "@w:9200=001," + a + "@w:9200=001"); // repetir la misma asignacion no es contradiccion
    }
}
