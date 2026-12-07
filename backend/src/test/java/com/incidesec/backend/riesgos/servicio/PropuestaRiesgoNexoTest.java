package com.incidesec.backend.riesgos.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;


/** La salida del modelo se acepta solo si cumple el contrato: enteros 1 a 5 (nunca valor ni nivel), longitudes y tipos de control cerrados. */
class PropuestaRiesgoNexoTest {

    private static String ok(String p, String i, String controles) {
        return "{\"titulo\":\"Ransomware\",\"amenaza\":\"a\",\"vulnerabilidad\":\"v\",\"consecuencia\":\"c\",\"probabilidad\":" + p + ",\"impacto\":" + i + ",\"justificacion\":\"j\",\"controles\":" + controles + "}";
    }

    @Test
    void aceptaUnaSalidaCompletaYValida() {
        assertNull(PropuestaRiesgoNexoService.causa(ok("4", "3", "[{\"descripcion\":\"Copias\",\"tipo\":\"PREVENTIVO\"}]")));
        assertNull(PropuestaRiesgoNexoService.causa("```json\n" + ok("1", "5", "[]") + "\n```"));
    }

    @Test
    void rechazaEnterosFueraDeRangoTextoNoEnteroOControlesInvalidos() {
        assertEquals("PROBABILIDAD_O_IMPACTO_FUERA_DE_1_A_5", PropuestaRiesgoNexoService.causa(ok("6", "3", "[]")));
        assertEquals("PROBABILIDAD_O_IMPACTO_FUERA_DE_1_A_5", PropuestaRiesgoNexoService.causa(ok("0", "3", "[]")));
        assertEquals("PROBABILIDAD_O_IMPACTO_FUERA_DE_1_A_5", PropuestaRiesgoNexoService.causa(ok("\"alta\"", "3", "[]")));
        assertEquals("CONTROL_INVALIDO", PropuestaRiesgoNexoService.causa(ok("2", "3", "[{\"descripcion\":\"x\",\"tipo\":\"OTRO\"}]")));
        assertEquals("CONTROLES", PropuestaRiesgoNexoService.causa(ok("2", "3", "[" + "{\"descripcion\":\"x\",\"tipo\":\"DETECTIVO\"},".repeat(4) + "{\"descripcion\":\"x\",\"tipo\":\"DETECTIVO\"}]")));
        assertEquals("JSON_INVALIDO", PropuestaRiesgoNexoService.causa("no es json"));
    }

    @Test
    void rechazaCamposAdicionalesComoValorONivelQueDecideElServidor() {
        String conNivel = ok("2", "3", "[]").replace("}", ",\"nivel\":\"ALTO\"}");
        assertEquals("FORMA_INESPERADA", PropuestaRiesgoNexoService.causa(conNivel));
    }
}
