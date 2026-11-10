package com.incidesec.backend.agentes;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/**
 * Agentes Wazuh por HTTP contra Incidesec_test: SOLO se prueba RBAC y la degradacion controlada mientras la migracion V5 no este aplicada
 * (la tabla agentes_wazuh no existe en esa base). El flujo completo se prueba en el servicio con repositorio simulado y el esquema V5 en base temporal.
 */
class AgentesIT extends IntegracionBase {

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private String token(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "AGENTES", permisos);
        return token(crearUsuario(org, rol));
    }

    @Test
    void sinTokenDa401CadaOperacionExigeSuPermisoYSinV5Da503() throws Exception {
        Assumptions.assumeFalse(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.agentes_wazuh') IS NOT NULL", Boolean.class)),
                "V5 ya esta aplicada en esta base: este caso solo cubre la degradacion sin la tabla");
        mvc.perform(get("/api/integraciones/agentes-wazuh")).andExpect(status().isUnauthorized());
        OrgPrueba org = crearOrg();
        String ninguno = token(org, Permisos.INCIDENTES_LEER);
        enviar(get("/api/integraciones/agentes-wazuh"), ninguno, null).andExpect(status().isForbidden());
        enviar(post("/api/integraciones/agentes-wazuh"), ninguno, Map.of("fuenteId", UUID.randomUUID().toString(), "nombreEquipo", "pc")).andExpect(status().isForbidden());
        String id = UUID.randomUUID().toString();
        enviar(post("/api/integraciones/agentes-wazuh/" + id + "/aprobar"), ninguno, Map.of("passwordActual", "x")).andExpect(status().isForbidden());
        String solicitante = token(org, Permisos.AGENTES_LEER, Permisos.AGENTES_SOLICITAR);
        enviar(post("/api/integraciones/agentes-wazuh/" + id + "/aprobar"), solicitante, Map.of("passwordActual", "x")).andExpect(status().isForbidden()); // solicitar no es aprobar
        enviar(post("/api/integraciones/agentes-wazuh/" + id + "/revocar"), solicitante, Map.of("passwordActual", "x", "motivo", "m")).andExpect(status().isForbidden());
        // con permiso, y mientras la tabla no exista: 503 controlado, nunca un 500 ni un exito simulado
        enviar(get("/api/integraciones/agentes-wazuh"), solicitante, null).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("AGENTES_NO_DISPONIBLE"));
        enviar(post("/api/integraciones/agentes-wazuh"), solicitante, Map.of("fuenteId", UUID.randomUUID().toString(), "nombreEquipo", "pc")).andExpect(status().isServiceUnavailable());
        String aprobador = token(org, Permisos.AGENTES_LEER, Permisos.AGENTES_APROBAR);
        enviar(post("/api/integraciones/agentes-wazuh/" + id + "/aprobar"), aprobador, Map.of("passwordActual", "x")).andExpect(status().isServiceUnavailable());
    }
}
