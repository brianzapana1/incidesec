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

    private static void cfg(String json) {
        FuenteValidador.configuracion(JSON.readTree(json), json);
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

    @Test
    void configuracionRechazaSecretosYExcesos() {
        cfg("{\"indice\":\"wazuh-alerts-*\",\"anidado\":{\"lista\":[1,2]}}");
        FuenteValidador.configuracion(null, "{}");
        assertThrows(ApiException.class, () -> cfg("[1]"));
        assertThrows(ApiException.class, () -> cfg("{\"password\":\"x\"}"));
        assertThrows(ApiException.class, () -> cfg("{\"a\":{\"b\":[{\"apiKey\":\"x\"}]}}"));
        assertThrows(ApiException.class, () -> cfg("{\"Authorization\":\"Bearer abc\"}"));
        assertThrows(ApiException.class, () -> cfg("{\"a\\npassword\":\"x\"}"));
        assertThrows(ApiException.class, () -> cfg("{\"contrasena\":\"x\"}"));
        assertEquals("http://x.example", FuenteValidador.endpoint("http://x.example"));
        assertThrows(ApiException.class, () -> cfg("{\"url\":\"https://u:p@host/x\"}"));
        assertThrows(ApiException.class, () -> cfg("{\"a\":{\"b\":{\"c\":{\"d\":{\"e\":{\"f\":1}}}}}}"));
        String grande = "{\"x\":\"" + "a".repeat(9000) + "\"}";
        assertThrows(ApiException.class, () -> cfg(grande));
    }

    @Test
    void faltantesParaActivar() {
        assertEquals(List.of("referenciaSecreto"), FuenteValidador.faltantesParaActivar("PUSH", null, null, null));
        assertEquals(List.of(), FuenteValidador.faltantesParaActivar("PUSH", null, "ref", null));
        assertEquals(List.of("referenciaSecreto", "endpointPublico", "intervaloSegundos"),
                FuenteValidador.faltantesParaActivar("PULL", null, null, null));
        assertEquals(List.of(), FuenteValidador.faltantesParaActivar("PULL", "https://x.example", "ref", 60));
    }
}
