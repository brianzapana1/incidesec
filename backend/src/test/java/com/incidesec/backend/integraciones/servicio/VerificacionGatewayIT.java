package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.incidesec.backend.integraciones.repositorio.CredencialFuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;

/** Gateway de correo sobre Incidesec_test: estado derivado de las ejecuciones reales del colector. DNS simulado (sin consultas de red). */
class VerificacionGatewayIT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;
    @Autowired CredencialFuenteRepositorio credenciales;
    @Autowired IngestaRepositorio ingestas;
    @Autowired AuditoriaService auditoria;

    @Test
    void delGatewayConfiguradoSinEventosAOperativoYLaOtraOrganizacionNoLoVe() {
        OrgPrueba org = crearOrg(), otra = crearOrg();
        UsuarioPrueba admin = crearUsuario(org, crearRol(org, "ADMIN", "FUENTES_LEER", "FUENTES_GESTIONAR"));
        UUID fuente = jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, configuracion_no_secreta, activa)
                VALUES (?, 'CORREO', ?, 'Gateway', 'PUSH', '{"dominio":"empresa-prueba.bo","gatewayHost":"mx1.gateway-prueba.bo"}'::jsonb, true) RETURNING id
                """, UUID.class, org.id(), "gw-" + aleatorio());
        credenciales.insertar(org.id(), fuente, "Pub" + UUID.randomUUID().toString().replace("-", "").substring(0, 20), "0".repeat(64), admin.id(), null);
        VerificacionGatewayService s = new VerificacionGatewayService(fuentes, credenciales, ingestas, auditoria, d -> List.of("mx1.gateway-prueba.bo"),
                Clock.systemUTC());
        UsuarioAutenticado actor = new UsuarioAutenticado(admin.id(), org.id(), UUID.randomUUID(), admin.correo(), "Admin");

        assertEquals("ESPERANDO_EVENTOS", s.verificar(actor, fuente).estado());

        UUID ej = ingestas.iniciar(org.id(), fuente, "lote-" + aleatorio()).orElseThrow().id();
        ingestas.finalizar(org.id(), ej, "COMPLETADA", 2, 2, 0, 0);
        var r = s.verificar(actor, fuente);
        assertEquals("OPERATIVO", r.estado());
        assertEquals(2, r.eventosRecientes());
        assertNotNull(r.ultimoEvento());

        // la otra organizacion: 404 (la fuente no existe para ella)
        UsuarioAutenticado ajeno = new UsuarioAutenticado(UUID.randomUUID(), otra.id(), UUID.randomUUID(), "x@otra.bo", "Admin");
        assertEquals(404, assertThrows(com.incidesec.backend.seguridad.web.ApiException.class,
                () -> s.verificar(ajeno, fuente)).getEstado().value());
    }

    @Test
    void losEndpointsDelAsistenteExigenGestionarYNoCruzanOrganizaciones() throws Exception {
        OrgPrueba org = crearOrg(), otra = crearOrg();
        UsuarioPrueba lector = crearUsuario(org, crearRol(org, "LECTOR", "FUENTES_LEER"));
        UsuarioPrueba gestorOtra = crearUsuario(otra, crearRol(otra, "ADMIN", "FUENTES_LEER", "FUENTES_GESTIONAR"));
        UsuarioPrueba gestor = crearUsuario(org, crearRol(org, "ADMIN", "FUENTES_LEER", "FUENTES_GESTIONAR"));
        UUID correo = jdbc.queryForObject("INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo) VALUES (?, 'CORREO', ?, 'Gateway', 'PUSH') RETURNING id",
                UUID.class, org.id(), "gw-" + aleatorio());
        UUID wazuh = jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, endpoint_publico, intervalo_segundos)
                VALUES (?, 'WAZUH', ?, 'Wazuh', 'PULL', 'https://wazuh.ejemplo.bo:9200', 300) RETURNING id""", UUID.class, org.id(), "wz-" + aleatorio());
        String tl = token(lector), tg = token(gestor), to = token(gestorOtra);
        for (String ruta : List.of("/api/integraciones/fuentes/" + correo + "/correo/verificar", "/api/integraciones/fuentes/" + wazuh + "/wazuh/verificar")) {
            mvc.perform(post(ruta).header("Authorization", "Bearer " + tl)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/integraciones/fuentes/" + correo + "/correo/verificar").header("Authorization", "Bearer " + to)).andExpect(status().isNotFound());
        // la configuracion vacia no consulta DNS: queda pendiente
        mvc.perform(post("/api/integraciones/fuentes/" + correo + "/correo/verificar").header("Authorization", "Bearer " + tg)).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE_CONFIGURACION"));
        // el cliente PULL esta apagado por defecto: el asistente lo informa sin contactar ningun servidor
        mvc.perform(post("/api/integraciones/fuentes/" + wazuh + "/wazuh/verificar").header("Authorization", "Bearer " + tg))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.codigo").value("WAZUH_PULL_DESHABILITADO"));
    }
}
