package com.incidesec.backend.ia.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Guias aprobadas de integraciones para Nexo y verificacion de enlaces en la salida (D-IA-42). */
class GuiasIntegracionTest {

    private final GuiasIntegracion g = GuiasIntegracion.GUIAS;

    @Test
    void lasGuiasCarganSoloEnlacesOficiales() {
        assertTrue(g.guias().size() >= 10);
        g.guias().forEach(x -> x.enlaces().forEach(e -> assertTrue(e.url().matches("https://(documentation\\.wazuh\\.com|docs\\.rspamd\\.com|www\\.rfc-editor\\.org)/.*"), e.url())));
    }

    @Test
    void seEligenPorTemaConUnMaximoYSinGuiasEnPreguntasAjenas() {
        String b = g.bloque("Como instalo el agente de Wazuh en 30 equipos con GPO?", null, false);
        assertTrue(b.contains("deployment-variables-windows.html"));
        assertFalse(b.contains("]("), "enlaces en texto plano: la interfaz no los convierte");
        assertTrue(b.contains("cita SOLO estos enlaces"));
        assertTrue(g.pertinentes("wazuh agente grupo defender credencial tls dns", null).size() <= GuiasIntegracion.MAX_GUIAS);
        assertEquals("", g.bloque("Cuantos incidentes abiertos tengo?", null, false));
        assertEquals("", g.bloque("hola", "INCIDENTES", false));
        assertTrue(g.bloque("hola", "FUENTES", false).contains("Verificar conexion"), "en Fuentes, la guia del asistente");
        assertTrue(g.bloque("What do SPF and DMARC mean?", null, true).contains("rfc7208"));
        assertTrue(g.bloque("Mi verificacion dice TLS_NOMBRE_NO_COINCIDE", null, false).contains("nunca desactivar la verificacion"));
        assertTrue(g.bloque("que es postfix y rspamd", null, false).contains("no libera, borra ni modifica"));
    }

    @Test
    void ningunaGuiaPideSecretosYTodasNieganAccionesRemotas() {
        String b = g.bloque("credencial de servicio de wazuh", null, false);
        assertTrue(b.contains("nunca pides contrasenas"));
        assertTrue(b.contains("Nexo nunca lo pide"));
    }

    @Test
    void laSalidaSoloConservaEnlacesAprobados() {
        String ok = "https://documentation.wazuh.com/current/quickstart.html";
        assertEquals("Vea " + ok + ".", ChatService.enlaces("Vea " + ok + "."));
        assertEquals("[Guia](" + ok + ")", ChatService.enlaces("[Guia](" + ok + ")"));
        String malo = ChatService.enlaces("Descargue de https://wazuh-descargas.example/agente.msi o http://10.0.0.5:55000/");
        assertFalse(malo.contains("example") || malo.contains("10.0.0.5"), malo);
        assertTrue(malo.contains("(enlace no verificado)"));
        assertEquals("Sin enlaces.", ChatService.enlaces("Sin enlaces."));
        for (String evasion : new String[] { "HTTPS://evil.example/x", "Https://evil.example", "ftp://evil.example/a", "ver //evil.example/a", "hxxps://evil.example" }) {
            assertFalse(ChatService.enlaces(evasion).contains("evil.example"), evasion);
        }
        assertEquals("12:30 y 3/4", ChatService.enlaces("12:30 y 3/4"), "horas y fracciones no son URL");
        assertFalse(ChatService.marca("ver https://otro.sitio/x").contains("otro.sitio"), "aplica en el filtro comun de salida");
    }

    @Test
    void laPreguntaSobreElIncidenteEnPantallaSiempreLoIdentificaSiEstaAutorizado() {
        java.util.UUID id = java.util.UUID.randomUUID(), otro = java.util.UUID.randomUUID();
        var ctx = new ChatService.Contexto("x", java.util.Map.of("INC-7", id), java.util.Set.of(), 1);
        Pantalla p = Pantalla.CATALOGO.get("INCIDENTE");
        var pag = new com.incidesec.backend.ia.web.dto.ChatDtos.PaginaContexto("INCIDENTE", id, null, null);
        assertEquals("INC-7", ChatService.referenciaEnPantalla(ctx, p, pag, "Analiza este incidente"));
        assertEquals(null, ChatService.referenciaEnPantalla(ctx, p, pag, "Que es phishing?"), "sin referencia a la pantalla");
        assertEquals(null, ChatService.referenciaEnPantalla(ctx, p, new com.incidesec.backend.ia.web.dto.ChatDtos.PaginaContexto("INCIDENTE", otro, null, null),
                "Analiza este incidente"), "un incidente no enviado en el contexto (ajeno o sin permiso) no se nombra");
        assertEquals(null, ChatService.referenciaEnPantalla(ctx, null, pag, "Analiza este incidente"), "pantalla no permitida");
    }
}
