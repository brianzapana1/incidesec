package com.incidesec.backend.ia.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.ia.web.dto.ChatDtos;
import com.incidesec.backend.seguridad.Permisos;

/** Las referencias de la bandeja visible las pone el servidor: no dependen de que el modelo decida citar, y solo salen codigos del contexto autorizado. */
class ReferenciasBandejaTest {

    private static final String TEXTO = "RESUMEN\n\nBANDEJA DE INCIDENTES QUE VE EL USUARIO: filtro ninguno; pagina 1 de 1; VISIBLES en esta pagina: 2 de un TOTAL de 2 incidentes:\n"
            + "- [INC-111] Uno | estado NUEVO\n- [INC-222] Dos | estado NUEVO\n\nOTRO BLOQUE\n- [INC-333] No visible en la bandeja\n";

    private static ChatService.Contexto ctx() {
        return new ChatService.Contexto(TEXTO, Map.of("INC-111", UUID.randomUUID(), "INC-222", UUID.randomUUID(), "INC-333", UUID.randomUUID()), Set.of(), 3);
    }

    private static final Pantalla P = Pantalla.de("INCIDENTES", Set.of(Permisos.INCIDENTES_LEER));

    @Test
    void listaSoloLoVisibleDeLaBandejaCuandoLaPreguntaEsDeLaPantalla() {
        assertEquals("[INC-111], [INC-222]", ChatService.referenciasBandeja(ctx(), P, new ChatDtos.PaginaContexto("INCIDENTES", null, null, 0), "¿Qué ocurre en esta página?"));
    }

    @Test
    void noAplicaSinPreguntaDeicticaNiEnOtraPantalla() {
        assertNull(ChatService.referenciasBandeja(ctx(), P, new ChatDtos.PaginaContexto("INCIDENTES", null, null, 0), "Explícame qué es el phishing"));
        assertNull(ChatService.referenciasBandeja(ctx(), Pantalla.de("INICIO", Set.of()), new ChatDtos.PaginaContexto("INICIO", null, null, 0), "¿Qué ocurre en esta página?"));
    }

    @Test
    void unCodigoFueraDelContextoAutorizadoNuncaSale() {
        ChatService.Contexto c = new ChatService.Contexto(TEXTO, Map.of("INC-111", UUID.randomUUID()), Set.of(), 1);
        assertEquals("[INC-111]", ChatService.referenciasBandeja(c, P, new ChatDtos.PaginaContexto("INCIDENTES", null, null, 0), "¿Qué ocurre en esta página?"));
    }
}
