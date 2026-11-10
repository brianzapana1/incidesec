package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.NormalizadorSenal;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Normalizada;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.EventoEntrada;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NormalizadorSenalTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant AHORA = Instant.parse("2026-11-09T12:00:00Z");
    private static final Clock RELOJ = Clock.fixed(AHORA, ZoneOffset.UTC);

    private static EventoEntrada ev(String id, String titulo, String desc, Instant f, Integer sev, String meta) {
        JsonNode m = meta == null ? null : JSON.readTree(meta);
        return new EventoEntrada(id, titulo, desc, f, sev, m);
    }

    private static EventoEntrada ok() {
        return ev(" alerta-1 ", "  Titulo  ", "desc", AHORA.minusSeconds(60), 40, "{\"regla\":\"5710\"}");
    }

    private static String codigo(EventoEntrada e) {
        return assertThrows(Rechazo.class, () -> NormalizadorSenal.normalizar(e, RELOJ)).codigo();
    }

    @Test
    void normalizaRecortandoYCalculandoHuella() {
        Normalizada n = NormalizadorSenal.normalizar(ok(), RELOJ);
        assertEquals("alerta-1", n.identificadorExterno());
        assertEquals("Titulo", n.titulo());
        assertEquals(40, n.severidadTecnica());
        assertEquals("{\"regla\":\"5710\"}", n.payloadJson());
        assertTrue(n.hashOrigen().matches("[0-9a-f]{64}"));
        assertEquals(n.hashOrigen(), NormalizadorSenal.normalizar(ok(), RELOJ).hashOrigen());
    }

    @Test
    void camposOpcionalesPuedenFaltar() {
        Normalizada n = NormalizadorSenal.normalizar(ev("x", "t", " ", AHORA, null, null), RELOJ);
        assertNull(n.descripcion());
        assertNull(n.severidadTecnica());
        assertNull(n.payloadJson());
    }

    @Test
    void rechazaConCodigosFijos() {
        assertEquals("EVENTO_VACIO", codigo(null));
        assertEquals("SIN_IDENTIFICADOR", codigo(ev(null, "t", null, AHORA, null, null)));
        assertEquals("SIN_IDENTIFICADOR", codigo(ev("  ", "t", null, AHORA, null, null)));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(ev("a".repeat(256), "t", null, AHORA, null, null)));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(ev("a\nb", "t", null, AHORA, null, null)));
        assertEquals("TITULO_INVALIDO", codigo(ev("i", " ", null, AHORA, null, null)));
        assertEquals("TITULO_INVALIDO", codigo(ev("i", "x".repeat(251), null, AHORA, null, null)));
        assertEquals("DESCRIPCION_INVALIDA", codigo(ev("i", "t", "a\u0000b", AHORA, null, null)));
        assertEquals("DESCRIPCION_INVALIDA", codigo(ev("i", "t", "x".repeat(8001), AHORA, null, null)));
        assertEquals("FECHA_INVALIDA", codigo(ev("i", "t", null, null, null, null)));
        assertEquals("FECHA_INVALIDA", codigo(ev("i", "t", null, Instant.parse("1999-12-31T23:59:59Z"), null, null)));
        assertEquals("FECHA_INVALIDA", codigo(ev("i", "t", null, AHORA.plusSeconds(24 * 3600 + 1), null, null)));
        assertEquals("SEVERIDAD_INVALIDA", codigo(ev("i", "t", null, AHORA, 101, null)));
        assertEquals("SEVERIDAD_INVALIDA", codigo(ev("i", "t", null, AHORA, -1, null)));
        assertEquals("METADATOS_INVALIDOS", codigo(ev("i", "t", null, AHORA, null, "[1]")));
        assertEquals("METADATOS_INVALIDOS", codigo(ev("i", "t", null, AHORA, null, "{\"a\":\"x\\u0000y\"}")));
        assertEquals("METADATOS_INVALIDOS", codigo(ev("i", "t", null, AHORA, null, "{\"a\\u0000b\":\"x\"}")));
        assertEquals("METADATOS_INVALIDOS", codigo(ev("i", "t", null, AHORA, null, "{\"l\":[{\"a\":\"\\u0000\"}]}")));
        assertEquals("METADATOS_DEMASIADO_ANIDADOS", codigo(ev("i", "t", null, AHORA, null, "{\"a\":{\"b\":{\"c\":{\"d\":{\"e\":{\"f\":1}}}}}}")));
        assertEquals("METADATOS_DEMASIADO_GRANDES", codigo(ev("i", "t", null, AHORA, null, "{\"x\":\"" + "a".repeat(17000) + "\"}")));
    }

    @Test
    void permiteSaltosDeLineaEnLaDescripcion() {
        assertEquals("a\nb", NormalizadorSenal.normalizar(ev("i", "t", "a\nb", AHORA, null, null), RELOJ).descripcion());
    }

    @Test
    void redactaValoresBajoNombresSecretosEnCualquierNivelYConservaElEvento() {
        Normalizada n = NormalizadorSenal.normalizar(ev("i", "t", null, AHORA, null,
                "{\"usuario\":\"ana\",\"password\":\"p4ss\",\"anidado\":{\"apiKey\":\"k\",\"claveAcceso\":\"ok\"},\"lista\":[{\"token\":\"t\"}]}"), RELOJ);
        JsonNode p = JSON.readTree(n.payloadJson());
        assertEquals("ana", p.get("usuario").asString());
        assertEquals("[REDACTADO]", p.get("password").asString());
        assertEquals("[REDACTADO]", p.get("anidado").get("apiKey").asString());
        assertEquals("[REDACTADO]", p.get("anidado").get("claveAcceso").asString());
        assertEquals("[REDACTADO]", p.get("lista").get(0).get("token").asString());
        assertFalse(n.payloadJson().contains("p4ss"));
    }
}
