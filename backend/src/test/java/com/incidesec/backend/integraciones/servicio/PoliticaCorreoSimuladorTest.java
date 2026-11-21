package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.PoliticaCorreoSimulador.Conflicto;
import com.incidesec.backend.integraciones.servicio.PoliticaCorreoSimulador.Mensaje;
import com.incidesec.backend.integraciones.servicio.PoliticaCorreoSimulador.Regla;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Paridad con el Lua (casos compartidos en JSON) y deteccion de conflictos. Sin BD ni Spring. */
class PoliticaCorreoSimuladorTest {

    private static final JsonMapper JSON = JsonMapper.builder().enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    private static List<String> texto(JsonNode n) {
        List<String> r = new ArrayList<>();
        n.forEach(x -> r.add(x.asString()));
        return r;
    }

    private static Regla regla(String codigo, int prioridad, String accion, String condiciones) {
        // pasa por el validador: el simulador solo ve condiciones canonicas, igual que el gateway
        return new Regla(codigo, prioridad, accion, PoliticaCorreoValidador.condiciones(JSON.readTree(condiciones)));
    }

    @Test
    void casosDeParidadConElLua() throws Exception {
        JsonNode raiz;
        try (InputStream in = getClass().getResourceAsStream("/politicas/casos-paridad.json")) {
            raiz = JSON.readTree(in);
        }
        List<Regla> reglas = new ArrayList<>();
        for (JsonNode p : raiz.get("politicas")) {
            reglas.add(new Regla(p.get("codigo").asString(), p.get("prioridad").asInt(), p.get("accion").asString(),
                    PoliticaCorreoValidador.condiciones(p.get("condiciones"))));
        }
        int n = 0;
        for (JsonNode c : raiz.get("casos")) {
            JsonNode m = c.get("mensaje");
            Mensaje msg = new Mensaje(texto(m.path("destinatarios")), m.path("remitente").asString(null), texto(m.path("simbolos")),
                    m.has("puntuacion") ? m.get("puntuacion").decimalValue() : null, m.path("spf").asString(null), m.path("dkim").asString(null),
                    m.path("dmarc").asString(null), texto(m.path("adjuntosSha256")));
            String esperado = c.get("esperado").isNull() ? null : c.get("esperado").asString();
            String real = PoliticaCorreoSimulador.primera(reglas, msg).map(Regla::codigo).orElse(null);
            assertEquals(esperado, real, c.get("nombre").asString());
            n++;
        }
        assertTrue(n >= 10);
    }

    @Test
    void empateDePrioridadGanaElCodigoMenor() {
        var a = regla("B", 10, "ADVERTIR", "{\"spf\":[\"FAIL\"]}");
        var b = regla("A", 10, "RETENER", "{\"spf\":[\"FAIL\"]}");
        var m = new Mensaje(List.of("x@mayecy.com"), "r@s.example", List.of(), BigDecimal.ZERO, "FAIL", null, null, List.of());
        assertEquals("A", PoliticaCorreoSimulador.primera(List.of(a, b), m).orElseThrow().codigo());
        assertEquals(2, PoliticaCorreoSimulador.coincidentes(List.of(a, b), m).size());
    }

    @Test
    void conflictoSombreada() {
        var amplia = regla("AMPLIA", 10, "ENTREGAR", "{\"dominiosDestino\":[\"mayecy.com\",\"otra.example\"]}");
        var estrecha = regla("ESTRECHA", 20, "RETENER", "{\"dominiosDestino\":[\"mayecy.com\"]}");
        var c = PoliticaCorreoSimulador.conflictos(List.of(estrecha, amplia));
        assertEquals(List.of(new Conflicto("SOMBREADA", "ESTRECHA", "AMPLIA")), c);
    }

    @Test
    void conflictoRedundante() {
        var a = regla("A", 10, "ADVERTIR", "{\"spf\":[\"FAIL\",\"SOFTFAIL\"]}");
        var b = regla("B", 20, "ADVERTIR", "{\"spf\":[\"FAIL\"],\"dkim\":[\"FAIL\"]}");
        assertEquals(List.of(new Conflicto("REDUNDANTE", "B", "A")), PoliticaCorreoSimulador.conflictos(List.of(a, b)));
    }

    @Test
    void sinConflictoCuandoLaAnteriorEsMasEstrecha() {
        var estrecha = regla("ESTRECHA", 10, "RETENER", "{\"spf\":[\"FAIL\"],\"dkim\":[\"FAIL\"]}");
        var amplia = regla("AMPLIA", 20, "ADVERTIR", "{\"spf\":[\"FAIL\"]}");
        assertTrue(PoliticaCorreoSimulador.conflictos(List.of(estrecha, amplia)).isEmpty());
    }

    @Test
    void remitenteDeDireccionCubiertoPorSuDominio() {
        var dominio = regla("DOM", 10, "ADVERTIR", "{\"remitentes\":[\"@lab.example\"]}");
        var direccion = regla("DIR", 20, "RETENER", "{\"remitentes\":[\"a@lab.example\"]}");
        assertEquals("SOMBREADA", PoliticaCorreoSimulador.conflictos(List.of(dominio, direccion)).get(0).tipo());
    }

    @Test
    void puntuacionMinimaMasAltaImplicaALaMasBaja() {
        var baja = regla("BAJA", 10, "ADVERTIR", "{\"puntuacionMinima\":3}");
        var alta = regla("ALTA", 20, "RETENER", "{\"puntuacionMinima\":8}");
        assertEquals("SOMBREADA", PoliticaCorreoSimulador.conflictos(List.of(baja, alta)).get(0).tipo());
    }

    @Test
    void prioridadIgualConAccionesDistintas() {
        var a = regla("A", 10, "ADVERTIR", "{\"spf\":[\"FAIL\"]}");
        var b = regla("B", 10, "RETENER", "{\"dkim\":[\"FAIL\"]}");
        assertEquals(List.of(new Conflicto("PRIORIDAD_IGUAL", "B", "A")), PoliticaCorreoSimulador.conflictos(List.of(a, b)));
    }

    @Test
    void prioridadIgualSinSolapamientoNoEsConflicto() {
        var a = regla("A", 10, "RETENER", "{\"dominiosDestino\":[\"a.example\"]}");
        var b = regla("B", 10, "ENTREGAR", "{\"dominiosDestino\":[\"b.example\"]}");
        assertTrue(PoliticaCorreoSimulador.conflictos(List.of(a, b)).isEmpty());
    }
}
