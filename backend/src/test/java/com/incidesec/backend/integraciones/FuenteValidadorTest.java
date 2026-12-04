package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.FuenteValidador;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;

class FuenteValidadorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static void cfg(String tipo, String json) {
        FuenteValidador.configuracion(tipo, JSON.readTree(json), json);
    }

    @Test
    void tipoYModoCombinados() {
        assertEquals("CORREO", FuenteValidador.tipo(" correo "));
        assertThrows(ApiException.class, () -> FuenteValidador.tipo("FTP"));
        assertThrows(ApiException.class, () -> FuenteValidador.tipo(null));
        assertEquals("PUSH", FuenteValidador.modo("CORREO", "push"));
        assertThrows(ApiException.class, () -> FuenteValidador.modo("CORREO", "PULL"));
        assertThrows(ApiException.class, () -> FuenteValidador.modo("WAZUH", "PUSH"));
        assertEquals("PULL", FuenteValidador.modo("API", "PULL"));
        assertEquals("PUSH", FuenteValidador.modo("API", "PUSH"));
    }

    @Test
    void wazuhAdmiteLaUrlDelManagerSinCredencialesNiConsulta() {
        var mapper = JsonMapper.builder().build();
        String ok = "{\"indice\":\"wazuh-alerts-*\",\"managerUrl\":\"https://wazuh.lab:55000\",\"managerReferencia\":\"env:INCIDESEC_WAZUH_CRED_MGR\"}";
        FuenteValidador.configuracion("WAZUH", mapper.readTree(ok), ok);
        for (String malo : new String[] { "{\"managerUrl\":\"https://u:p@wazuh.lab:55000\"}", "{\"managerUrl\":\"https://wazuh.lab:55000/?token=x\"}" }) {
            assertThrows(ApiException.class, () -> FuenteValidador.configuracion("WAZUH", mapper.readTree(malo), malo), malo);
        }
    }

    @Test
    void intervaloSegunModo() {
        assertNull(FuenteValidador.intervalo("PUSH", null));
        assertThrows(ApiException.class, () -> FuenteValidador.intervalo("PUSH", 60));
        assertEquals(30, FuenteValidador.intervalo("PULL", 30));
        assertThrows(ApiException.class, () -> FuenteValidador.intervalo("PULL", 29));
        assertThrows(ApiException.class, () -> FuenteValidador.intervalo("PULL", null));
        assertThrows(ApiException.class, () -> FuenteValidador.intervalo("PULL", 86401));
    }

    @Test
    void claveYNombre() {
        assertEquals("wazuh-lab_1", FuenteValidador.clave(" wazuh-lab_1 "));
        assertThrows(ApiException.class, () -> FuenteValidador.clave("con espacio"));
        assertThrows(ApiException.class, () -> FuenteValidador.clave(""));
        assertThrows(ApiException.class, () -> FuenteValidador.nombre("  "));
        assertThrows(ApiException.class, () -> FuenteValidador.nombre("a\nb"));
    }

    @Test
    void endpointSinCredencialesNiConsulta() {
        assertNull(FuenteValidador.endpoint(null));
        assertNull(FuenteValidador.endpoint("  "));
        assertEquals("https://wazuh.lab.example:55000", FuenteValidador.endpoint("https://wazuh.lab.example:55000"));
        for (String malo : List.of("ftp://x.example", "https://u:p@x.example", "https://x.example/a?token=1", "https://x.example/#f",
                "no es url", "javascript:alert(1)", "https:///sin-host")) {
            assertThrows(ApiException.class, () -> FuenteValidador.endpoint(malo), malo);
        }
    }

    @Test
    void referenciaSecretoEsSoloUnIdentificador() {
        assertNull(FuenteValidador.referenciaSecreto(" "));
        assertEquals("vault:incidesec/wazuh-lab", FuenteValidador.referenciaSecreto("vault:incidesec/wazuh-lab"));
        assertThrows(ApiException.class, () -> FuenteValidador.referenciaSecreto("con espacios y !"));
        assertThrows(ApiException.class, () -> FuenteValidador.referenciaSecreto("a".repeat(251)));
    }

    private static String codigoDe(String tipo, String json) {
        return assertThrows(ApiException.class, () -> cfg(tipo, json)).getCodigo();
    }

    @Test
    void configuracionAceptaSoloElEsquemaPermitidoPorTipo() {
        cfg("WAZUH", "{\"indice\":\"wazuh-alerts-*\",\"verificarTls\":true,\"etiqueta\":\"lab\"}");
        cfg("CORREO", "{\"gateway\":\"gw-lab\"}");
        cfg("API", "{\"version\":\"1\",\"etiqueta\":\"x\"}");
        cfg("API", "{}");
        FuenteValidador.configuracion("API", null, "{}");
        // legitimos pero fuera del esquema del tipo: rechazados por no permitidos
        assertEquals("FUENTE_INVALIDA", codigoDe("WAZUH", "{\"sesionesMaximas\":\"3\"}"));
        assertEquals("FUENTE_INVALIDA", codigoDe("CORREO", "{\"indice\":\"x\"}")); // campo de otro tipo
        assertEquals("FUENTE_INVALIDA", codigoDe("WAZUH", "{\"Indice\":\"x\"}")); // distingue mayusculas
    }

    @Test
    void configuracionRechazaSecretosEnCualquierForma() {
        for (String k : new String[] {"password", "Password", "PASSWORD", "clave", "Clave", "claveAcceso", "clave_acceso", "apiKey", "api-key",
                "API_KEY", "token", "authToken", "DBPassword", "contrasena", "contraseña", "credenciales", "Authorization", "a\\npassword",
                "pa$$word", "to ken", "secret", "client.secret", "passphrase"}) {
            assertEquals("FUENTE_INVALIDA", codigoDe("API", "{\"" + k + "\":\"valor\"}"), k);
        }
    }

    @Test
    void configuracionRechazaAnidadosTiposIncorrectosYValoresPeligrosos() {
        assertThrows(ApiException.class, () -> cfg("API", "[1]"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":{\"clave\":\"x\"}}")); // anidado con secreto
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":[{\"apiKey\":\"x\"}]}"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":5}"));
        assertThrows(ApiException.class, () -> cfg("WAZUH", "{\"verificarTls\":\"si\"}"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\"https://u:p@host/x\"}"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\"Bearer abc123\"}"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\" basic dXNlcjpwdw==\"}"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\"a\\nb\"}"));
        // secretos escondidos en valores libres de claves permitidas (hallazgo M3)
        for (String v : new String[] {"token=abc", "apikey: X", "password=1", "https://gw.lab/?apikey=X", "https://TOKEN@host", "https://u@host/x",
                "x\\u202Ey", "a\\u2028b"}) {
            assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\"" + v + "\"}"), v);
        }
        cfg("API", "{\"etiqueta\":\"laboratorio: A\"}"); // ':' sin palabra de secreto es legitimo
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\"" + "a".repeat(201) + "\"}"));
        assertThrows(ApiException.class, () -> cfg("API", "{\"etiqueta\":\"" + "a".repeat(9000) + "\"}"));
        assertEquals("http://x.example", FuenteValidador.endpoint("http://x.example"));
    }

    @Test
    void faltantesParaActivar() {
        assertEquals(List.of("referenciaSecreto"), FuenteValidador.faltantesParaActivar("PUSH", null, null, null));
        assertEquals(List.of(), FuenteValidador.faltantesParaActivar("PUSH", null, "ref", null));
        assertEquals(List.of("referenciaSecreto", "endpointPublico", "intervaloSegundos"),
                FuenteValidador.faltantesParaActivar("PULL", null, null, null));
        assertEquals(List.of(), FuenteValidador.faltantesParaActivar("PULL", "https://x.example", "ref", 60));
    }

    @Test
    void correoAdmiteLaConfiguracionPlanaDeLaEvaluacionPreentregaYExigeUuid() {
        String u = "123e4567-e89b-12d3-a456-426614174000";
        cfg("CORREO", "{\"evaluacionObligatoria\":true,\"incidentesAutomaticos\":true,\"incidentesCreadoPor\":\"" + u + "\",\"incidentesCategoriaPhishing\":\"" + u
                + "\",\"incidentesCategoriaMalware\":\"" + u + "\"}");
        cfg("CORREO", "{\"evaluacionObligatoria\":false}");
        for (String malo : List.of("{\"incidentesCreadoPor\":\"no-es-uuid\"}", "{\"incidentesCategoriaPhishing\":\"123\"}", "{\"incidentesCategoriaMalware\":\"" + u + "x\"}",
                "{\"evaluacionObligatoria\":\"si\"}", "{\"incidentesAutomaticos\":\"true\"}", "{\"incidentesAutomaticos\":{\"habilitado\":true}}")) {
            assertThrows(ApiException.class, () -> cfg("CORREO", malo), malo);
        }
        // la evaluacion preentrega es solo de CORREO
        assertThrows(ApiException.class, () -> cfg("API", "{\"evaluacionObligatoria\":true}"));
        assertThrows(ApiException.class, () -> cfg("WAZUH", "{\"evaluacionObligatoria\":true}"));
        assertThrows(ApiException.class, () -> cfg("WAZUH", "{\"incidentesCategoriaPhishing\":\"" + u + "\"}"));
        // WAZUH admite SOLO la configuracion de la creacion automatica de incidentes (revision humana obligatoria), con UUID valido y severidad escalar
        cfg("WAZUH", "{\"incidentesAutomaticos\":true,\"incidentesCreadoPor\":\"" + u + "\",\"incidentesSeveridadMinima\":\"70\"}");
        for (String malo : List.of("{\"incidentesCreadoPor\":\"no-es-uuid\"}", "{\"incidentesAutomaticos\":\"true\"}", "{\"incidentesSeveridadMinima\":{\"n\":70}}")) {
            assertThrows(ApiException.class, () -> cfg("WAZUH", malo), malo);
        }
    }
}
