package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.PoliticaCorreoValidador;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;

/** Datos SINTETICOS (.invalid / .test). */
class PoliticaCorreoValidadorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static String cond(String json) {
        return PoliticaCorreoValidador.condiciones(JSON.readTree(json)).toString();
    }

    private static String error(String json) {
        return assertThrows(ApiException.class, () -> cond(json)).getCodigo();
    }

    @Test
    void lasCondicionesQuedanEnFormaCanonicaYEstable() {
        String a = cond("{\"spf\":[\"fail\",\"softfail\",\"FAIL\"],\"dominiosDestino\":[\"Ventas.Lab.Invalid\"],\"puntuacionMinima\":7.5}");
        assertEquals("{\"dominiosDestino\":[\"ventas.lab.invalid\"],\"puntuacionMinima\":7.500,\"spf\":[\"FAIL\",\"SOFTFAIL\"]}", a);
        assertEquals(a, cond("{\"puntuacionMinima\":7.5,\"dominiosDestino\":[\"ventas.lab.invalid\"],\"spf\":[\"SOFTFAIL\",\"fail\"]}"));
        assertEquals("{\"remitentes\":[\"@spam.test\",\"x@lab.invalid\"]}", cond("{\"remitentes\":[\"X@lab.invalid\",\"@spam.test\"]}"));
    }

    @Test
    void elEsquemaEsCerrado() {
        assertEquals("POLITICA_CORREO_INVALIDA", error("{}")); // sin condiciones afectaria a todo el correo
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"comando\":[\"postsuper -H ALL\"]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"dominiosDestino\":[]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"dominiosDestino\":\"lab.invalid\"}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"dominiosDestino\":[\"lab invalid\"]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"spf\":[\"OK\"]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"puntuacionMinima\":\"5\"}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"puntuacionMinima\":5000}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"adjuntosSha256\":[\"abc\"]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"simbolos\":[\"A;os.execute()\"]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", assertThrows(ApiException.class, () -> PoliticaCorreoValidador.accion("BORRAR")).getCodigo());
    }

    @Test
    void niTodoElCorreoNiUnaListaBlancaPorRemitenteSinDmarc() {
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"puntuacionMinima\":-1000}")); // abarcaria todo el correo
        cond("{\"puntuacionMinima\":-1000,\"dominiosDestino\":[\"lab.invalid\"]}"); // acotada por destinatario: valida
        var remitente = PoliticaCorreoValidador.condiciones(JSON.readTree("{\"remitentes\":[\"@socio.test\"]}"));
        assertEquals("POLITICA_CORREO_INVALIDA", assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("ENTREGAR", remitente)).getCodigo());
        PoliticaCorreoValidador.coherente("RETENER", remitente);
        PoliticaCorreoValidador.coherente("ENTREGAR", PoliticaCorreoValidador.condiciones(JSON.readTree("{\"remitentes\":[\"@socio.test\"],\"dmarc\":[\"PASS\"]}")));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"remitentes\":[\"a​@lab.invalid\"]}")); // caracter invisible
        // ida y vuelta por JSONB conserva el decimal
        assertEquals("{\"puntuacionMinima\":5.000}", PoliticaCorreoValidador.leer(cond("{\"puntuacionMinima\":5,\"simbolos\":[\"X\"]}")).toString()
                .replace(",\"simbolos\":[\"X\"]", ""));
    }

    @Test
    void laConfiguracionPublicadaTieneOrdenFijo() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        String c = PoliticaCorreoValidador.configuracion(id, "p1", 2, 10, "RETENER", true, JSON.readTree("{\"simbolos\":[\"GTUBE\"]}"));
        assertEquals("{\"accion\":\"RETENER\",\"activa\":true,\"codigo\":\"p1\",\"condiciones\":{\"simbolos\":[\"GTUBE\"]},"
                + "\"politicaId\":\"00000000-0000-0000-0000-000000000001\",\"prioridad\":10,\"version\":2}", c);
        // como lo devuelve PostgreSQL (JSONB reordena por longitud de clave y anade espacios): la forma canonica es la misma
        assertEquals(c, PoliticaCorreoValidador.canonica("{\"accion\": \"RETENER\", \"codigo\": \"p1\", \"activa\": true, \"version\": 2, "
                + "\"prioridad\": 10, \"politicaId\": \"00000000-0000-0000-0000-000000000001\", \"condiciones\": {\"simbolos\": [\"GTUBE\"]}}"));
        assertEquals("{\"puntuacionMinima\":7.500}", PoliticaCorreoValidador.canonica("{\"puntuacionMinima\": 7.500}")); // el decimal no se reescribe
    }

    @Test
    void politicaAsistidaPorIaSoloRetieneOEntregaConCondicionesAcotadas() {
        var retener = PoliticaCorreoValidador.condiciones(JSON.readTree("{\"sospechaIa\":[\"ALTA\",\"SOSPECHOSO\"]}"));
        assertEquals("[\"ALTA\",\"SOSPECHOSO\"]", retener.path("sospechaIa").toString());
        PoliticaCorreoValidador.coherente("RETENER", retener);
        assertEquals(true, PoliticaCorreoValidador.usaIa(retener));
        // NORMAL + RETENER retendria todo el correo; otras acciones no tienen sentido tras la clasificacion
        assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("RETENER", PoliticaCorreoValidador.condiciones(JSON.readTree("{\"sospechaIa\":[\"NORMAL\"]}"))));
        assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("RECHAZAR", retener));
        assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("ADVERTIR", retener));
        // una condicion que el gateway evaluaria y IncideSec no: se rechaza en vez de aplicarse a medias
        assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("RETENER", PoliticaCorreoValidador.condiciones(JSON.readTree("{\"sospechaIa\":[\"ALTA\"],\"dominiosDestino\":[\"a.bo\"]}"))));
        assertEquals("POLITICA_CORREO_INVALIDA", error("{\"sospechaIa\":[\"MUCHA\"]}"));
        // entregar con IA: NORMAL, remitentes concretos y DMARC PASS
        PoliticaCorreoValidador.coherente("ENTREGAR", PoliticaCorreoValidador.condiciones(JSON.readTree("{\"sospechaIa\":[\"NORMAL\"],\"remitentes\":[\"@socio.bo\"],\"dmarc\":[\"PASS\"]}")));
        assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("ENTREGAR", PoliticaCorreoValidador.condiciones(JSON.readTree("{\"sospechaIa\":[\"NORMAL\"]}"))));
        assertThrows(ApiException.class, () -> PoliticaCorreoValidador.coherente("ENTREGAR", PoliticaCorreoValidador.condiciones(JSON.readTree("{\"sospechaIa\":[\"NORMAL\",\"ALTA\"],\"remitentes\":[\"@socio.bo\"],\"dmarc\":[\"PASS\"]}"))));
        assertEquals(false, PoliticaCorreoValidador.usaIa(PoliticaCorreoValidador.condiciones(JSON.readTree("{\"simbolos\":[\"GTUBE\"]}"))));
    }
}
