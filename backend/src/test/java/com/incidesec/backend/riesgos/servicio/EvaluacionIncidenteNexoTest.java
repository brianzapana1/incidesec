package com.incidesec.backend.riesgos.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** Validacion estricta de las salidas de Nexo para la evaluacion de un incidente: datos insuficientes explicitos (sin relleno) y revision de justificacion. */
class EvaluacionIncidenteNexoTest {

    private static String sug(String json) {
        return EvaluacionIncidenteNexoService.causaSugerencia(EvaluacionIncidenteNexoService.leer(json));
    }

    private static String rev(String json) {
        return EvaluacionIncidenteNexoService.causaRevision(EvaluacionIncidenteNexoService.leer(json));
    }

    @Test
    void unaSugerenciaCompletaEsValida() {
        assertNull(sug("{\"probabilidad\":4,\"impacto\":2,\"justificacion\":\"Cinco fallos en 10 min.\",\"faltantes\":[]}"));
    }

    @Test
    void datosInsuficientesExigenDecirQueFalta_yNuncaUnValorDeRelleno() {
        assertNull(sug("{\"probabilidad\":null,\"impacto\":3,\"justificacion\":\"Falta la exposicion.\",\"faltantes\":[\"Se desconoce si el equipo esta expuesto a internet\"]}"));
        assertNull(sug("{\"probabilidad\":null,\"impacto\":null,\"justificacion\":\"Sin evidencia.\",\"faltantes\":[\"Activos afectados\",\"Alcance\"]}"));
        assertEquals("VALOR_NULO_SIN_FALTANTES", sug("{\"probabilidad\":null,\"impacto\":3,\"justificacion\":\"x\",\"faltantes\":[]}"));
    }

    @Test
    void valoresFueraDeEscalaOFormaInesperadaSeRechazan() {
        assertEquals("PROBABILIDAD_O_IMPACTO_FUERA_DE_1_A_5", sug("{\"probabilidad\":6,\"impacto\":3,\"justificacion\":\"x\",\"faltantes\":[]}"));
        assertEquals("PROBABILIDAD_O_IMPACTO_FUERA_DE_1_A_5", sug("{\"probabilidad\":\"3\",\"impacto\":3,\"justificacion\":\"x\",\"faltantes\":[]}"));
        assertEquals("FORMA_INESPERADA", sug("{\"probabilidad\":3,\"impacto\":3,\"justificacion\":\"x\",\"faltantes\":[],\"nivel\":\"ALTO\"}")); // Nexo no decide el nivel
        assertEquals("JUSTIFICACION", sug("{\"probabilidad\":3,\"impacto\":3,\"justificacion\":\"\",\"faltantes\":[]}"));
        assertNotNull(EvaluacionIncidenteNexoService.leer("```json\n{\"a\":1}\n```"));
        assertNull(EvaluacionIncidenteNexoService.leer("no es json"));
    }

    @Test
    void laRevisionExigeVeredictoConocidoYNoAdmiteCamposDeValoracion() {
        assertNull(rev("{\"veredicto\":\"INSUFICIENTE\",\"faltantes\":[\"Hechos del incidente\"],\"contradicciones\":[],\"propuesta\":\"\"}"));
        assertNull(rev("{\"veredicto\":\"COHERENTE\",\"faltantes\":[],\"contradicciones\":[],\"propuesta\":\"Texto alternativo basado en los datos.\"}"));
        assertEquals("VEREDICTO", rev("{\"veredicto\":\"APROBADA\",\"faltantes\":[],\"contradicciones\":[],\"propuesta\":\"\"}"));
        assertEquals("FORMA_INESPERADA", rev("{\"veredicto\":\"COHERENTE\",\"faltantes\":[],\"contradicciones\":[],\"propuesta\":\"\",\"probabilidad\":5}")); // no cambia P ni I
    }
}
