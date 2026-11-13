package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.servicio.AsignacionesWazuh;
import com.incidesec.backend.integraciones.servicio.FuenteValidador;
import com.incidesec.backend.integraciones.servicio.OperacionesWazuh;
import com.incidesec.backend.integraciones.servicio.VinculacionWazuh;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;

/** Lista de operaciones de solo lectura, modalidades DEDICADA/COMPARTIDA y validacion de la configuracion del asistente (2026-11-13). */
class ConsolidacionIntegracionesTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();

    @Test
    void soloSePermitenLasOperacionesDeLectura() {
        assertTrue(OperacionesWazuh.permitida("POST", "/security/user/authenticate"));
        assertTrue(OperacionesWazuh.permitida("GET", "/"));
        assertTrue(OperacionesWazuh.permitida("GET", "/agents?select=id,status,lastKeepAlive&limit=100&agents_list=001,002"));
        String cien = String.join(",", java.util.Collections.nCopies(100, "a".repeat(100)));
        assertTrue(OperacionesWazuh.permitida("GET", "/agents?select=id&limit=100&agents_list=" + cien), "lote maximo de ids largos (auditoria B-2)");
        assertTrue(OperacionesWazuh.permitida("POST", "/wazuh-alerts-*/_search"));
        for (String[] op : new String[][] {
                { "DELETE", "/agents?agents_list=001" }, { "PUT", "/agents/001/group/x" }, { "PUT", "/active-response" },
                { "POST", "/active-response" }, { "PUT", "/agents/restart" }, { "POST", "/agents" }, { "GET", "/agents/../security/users" },
                { "GET", "/agents?x=/../security" }, { "DELETE", "/wazuh-alerts-4.x-2026.11.13" }, { "POST", "/wazuh-alerts-*/_delete_by_query" },
                { "POST", "/_bulk" }, { "POST", "/wazuh-alerts-*/_doc" }, { "PUT", "/wazuh-alerts-*/_settings" }, { "GET", "/manager/configuration" },
                { "POST", "/security/user/authenticate/run_as" }, { "GET", null }, { "POST", "/*/_search" }, { "POST", "/.security/_search" },
                { "POST", "/wazuh-archives-*/_search" }, { "GET", "/agents?q=name=x&limit=10" }, { "GET", "/agents?select=id&limit=10&wait_for_complete=true" } }) {
            assertFalse(OperacionesWazuh.permitida(op[0], op[1]), op[0] + " " + op[1]);
        }
    }

    private static Fila fila(String endpoint, String cfg) {
        return new Fila(UUID.randomUUID(), "WAZUH", "wz", "Wazuh", "PULL", endpoint, cfg, "env:X", true, 300, Instant.EPOCH, Instant.EPOCH);
    }

    private static final String VERIFICADA = "{\"modalidad\":\"DEDICADA\",\"verificacion\":{\"instancia\":\"wazuh.a.bo:9200\",\"clusterUuid\":\"c1\"}}";

    @Test
    void laModalidadDedicadaSoloAutorizaConPruebaVigenteYSinOtraOrganizacion() {
        FuenteRepositorio repo = mock(FuenteRepositorio.class);
        when(repo.organizacionesVerificadas(anyString(), any())).thenReturn(Set.of(a));
        VinculacionWazuh v = new VinculacionWazuh(repo, new AsignacionesWazuh(a + "@wazuh.a.bo:9200=*"));
        assertEquals("DEDICADA_SIN_CONFIRMAR", new VinculacionWazuh(repo, new AsignacionesWazuh("")).estado(a, fila("https://wazuh.a.bo:9200", VERIFICADA)),
                "sin confirmacion del operador la verificacion no prueba la propiedad");

        assertEquals("DEDICADA_VERIFICADA", v.estado(a, fila("https://wazuh.a.bo:9200", VERIFICADA)));
        assertTrue(v.autorizado(a, fila("https://wazuh.a.bo:9200", VERIFICADA), "001"));
        assertEquals(Set.of("001", "007"), v.autorizados(a, fila("https://wazuh.a.bo:9200", VERIFICADA), Set.of("001", "007")));
        // la prueba es de OTRA instancia (se cambio el endpoint): no vale
        assertEquals("DEDICADA_SIN_VERIFICAR", v.estado(a, fila("https://otro.bo:9200", VERIFICADA)));
        assertEquals("DEDICADA_SIN_VERIFICAR", v.estado(a, fila("https://wazuh.a.bo:9200", "{\"modalidad\":\"DEDICADA\"}")));
        assertEquals("COMPARTIDA", v.estado(a, fila("https://wazuh.a.bo:9200", "{}")), "por defecto, compartida (A1)");
        assertFalse(v.autorizado(a, fila("https://wazuh.a.bo:9200", "{}"), "001"));
        assertEquals("SIN_ENDPOINT", v.estado(a, fila(null, VERIFICADA)));

        // otra organizacion demostro acceso a la misma instancia: compartida, falla cerrada
        when(repo.organizacionesVerificadas(anyString(), any())).thenReturn(Set.of(a, b));
        assertEquals("CONFLICTO", v.estado(a, fila("https://wazuh.a.bo:9200", VERIFICADA)));
        assertFalse(v.autorizado(a, fila("https://wazuh.a.bo:9200", VERIFICADA), "001"));
        assertTrue(v.autorizados(a, fila("https://wazuh.a.bo:9200", VERIFICADA), Set.of("001")).isEmpty());

        // el operador asigno agentes de esa instancia a otra organizacion: tambien compartida
        when(repo.organizacionesVerificadas(anyString(), any())).thenReturn(Set.of(a));
        VinculacionWazuh conOperador = new VinculacionWazuh(repo, new AsignacionesWazuh(b + "@wazuh.a.bo:9200=002"));
        assertEquals("CONFLICTO", conOperador.estado(a, fila("https://wazuh.a.bo:9200", VERIFICADA)));
        assertTrue(conOperador.autorizado(b, fila("https://wazuh.a.bo:9200", "{}"), "002"), "la asignacion del operador sigue rigiendo");
    }

    @Test
    void laConfiguracionDelAsistenteSeValida() {
        FuenteValidador.configuracion("WAZUH", JSON.readTree("{\"modalidad\":\"DEDICADA\"}"), "{}");
        FuenteValidador.configuracion("CORREO", JSON.readTree("{\"dominio\":\"correo.mayecy-ejemplo.bo\",\"gatewayHost\":\"mx1.ejemplo.bo\"}"), "{}");
        for (String[] c : new String[][] { { "WAZUH", "{\"modalidad\":\"PROPIA\"}" }, { "CORREO", "{\"dominio\":\"Ejemplo.BO\"}" },
                { "CORREO", "{\"gatewayHost\":\"mx..bo\"}" }, { "CORREO", "{\"dominio\":\"localhost\"}" }, { "WAZUH", "{\"verificacion\":{}}" },
                { "WAZUH", "{\"dominio\":\"a.bo\"}" }, { "WAZUH", "{\"indice\":\"*\"}" }, { "WAZUH", "{\"indice\":\".security\"}" } }) {
            ApiException e = assertThrows(ApiException.class, () -> FuenteValidador.configuracion(c[0], JSON.readTree(c[1]), c[1]), c[1]);
            assertEquals("FUENTE_INVALIDA", e.getCodigo());
        }
    }

    @Test
    void laAsignacionDelOperadorIndicaSiLaInstanciaEsDeOtra() {
        AsignacionesWazuh s = new AsignacionesWazuh(a + "@wazuh.a.bo:9200=001");
        assertFalse(s.asignadaAOtra(a, "wazuh.a.bo:9200"));
        assertTrue(s.asignadaAOtra(b, "wazuh.a.bo:9200"));
        assertFalse(s.asignadaAOtra(b, "wazuh.a.bo:92"), "el prefijo no confunde puertos");
        assertFalse(s.asignadaAOtra(b, null));
        AsignacionesWazuh d = new AsignacionesWazuh(a + "@wazuh.a.bo:9200=*");
        assertTrue(d.dedicada(a, "wazuh.a.bo:9200"));
        assertFalse(d.dedicada(b, "wazuh.a.bo:9200"));
        assertTrue(d.asignadaAOtra(b, "wazuh.a.bo:9200"), "una instancia dedicada a A es de otra para B");
        assertThrows(IllegalStateException.class, () -> new AsignacionesWazuh(a + "@w.bo:9200=*, " + b + "@w.bo:9200=*"));
        assertThrows(IllegalStateException.class, () -> new AsignacionesWazuh(a + "@w.bo:9200=*, " + b + "@w.bo:9200=002"));
        assertNull(AsignacionesWazuh.instancia(null));
    }
}
