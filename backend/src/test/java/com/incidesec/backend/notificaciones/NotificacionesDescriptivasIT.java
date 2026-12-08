package com.incidesec.backend.notificaciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

import com.incidesec.backend.notificaciones.servicio.EventosNotificacion;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/** Avisos descriptivos (S107.12): los datos reales del evento viajan en el aviso, solo con claves de una lista cerrada y sin contenido sensible; los avisos genericos siguen funcionando. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificacionesDescriptivasIT extends IntegracionBase {

    @Autowired EventosNotificacion eventos;

    private JsonNode lista(UsuarioPrueba u) throws Exception {
        return JSON.readTree(mvc.perform(get("/api/notificaciones").header("Authorization", "Bearer " + token(u))).andReturn().getResponse().getContentAsString());
    }

    private UUID incidente(OrgPrueba org, UsuarioPrueba creador) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO incidentes (id, organizacion_id, titulo, descripcion, creado_por, estado, codigo) VALUES (?, ?, 'Alerta Wazuh: prueba', 'd', ?, 'NUEVO', ?)",
                id, org.id(), creador.id(), "INC-" + (900000 + (int) (Math.random() * 99999)));
        return id;
    }

    @Test
    void elAvisoDeUnIncidenteAutomaticoLlevaCodigoEquipoYMotivoRealesYSoloClavesPermitidas() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba revisor = crearUsuario(org, crearRol(org, "NOTIF", Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR));
        UUID inc = incidente(org, revisor);
        String codigo = jdbc.queryForObject("SELECT codigo FROM incidentes WHERE id = ?", String.class, inc);
        eventos.incidenteAutomatico(org.id(), inc, "FALLOS_AUTENTICACION_REPETIDOS", "windows-escritorio", null);
        JsonNode n = lista(revisor).path("contenido").get(0);
        assertEquals("INCIDENTE_AUTOMATICO", n.path("subtipo").asString());
        assertEquals(codigo, n.path("datos").path("codigo").asString());
        assertEquals("windows-escritorio", n.path("datos").path("equipo").asString());
        assertEquals("FALLOS_AUTENTICACION_REPETIDOS", n.path("datos").path("motivo").asString());
        assertFalse(n.path("datos").has("amenaza"), "sin amenaza no se inventa");
        assertEquals("/incidentes/" + inc, n.path("enlace").asString());
    }

    @Test
    void valoresConCaracteresPeligrososNoSeGuardanYUnAvisoSinDatosSigueSiendoGenerico() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba revisor = crearUsuario(org, crearRol(org, "NOTIF", Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR));
        UUID inc = incidente(org, revisor);
        eventos.incidenteAutomatico(org.id(), inc, "DEFENDER_DETECCION", "pc1", "<script>alert(1)</script>"); // un nombre de amenaza con marcado se descarta
        JsonNode datos = lista(revisor).path("contenido").get(0).path("datos");
        assertFalse(datos.has("amenaza"), datos.toString());
        assertEquals("DEFENDER_DETECCION", datos.path("motivo").asString());
        UUID inc2 = incidente(org, revisor);
        eventos.incidenteAutomatico(org.id(), inc2); // forma antigua
        boolean generico = false;
        for (JsonNode n : lista(revisor).path("contenido")) {
            if (n.path("enlace").asString().endsWith(inc2.toString())) generico = n.path("datos").path("motivo").isMissingNode();
        }
        assertTrue(generico, "la forma sin datos conserva el aviso generico (sin motivo)");
    }
}
