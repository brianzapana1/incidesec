package com.incidesec.backend.notificaciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio;
import com.incidesec.backend.notificaciones.servicio.CorreoAvisos;
import com.incidesec.backend.notificaciones.servicio.NotificacionService;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/**
 * Notificaciones internas por HTTP contra Incidesec_test. Las senales son fixtures de prueba (no detecciones reales). La regla corre con
 * nivel minimo 15 (el maximo de Wazuh) para que la sentencia, que abarca todas las organizaciones de la base, solo alcance a estos fixtures.
 */
@TestPropertySource(properties = "incidesec.notificaciones.wazuh-nivel-minimo=15")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificacionesIT extends IntegracionBase {

    @Autowired NotificacionService servicio;
    @Autowired com.incidesec.backend.notificaciones.servicio.EventosNotificacion eventos;

    private record Op(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Op op(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "NOTIF", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Op(org, u, token(u));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, Op o) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + o.token()));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private UUID senalWazuh(OrgPrueba org, String titulo, int nivel, String regla, String agente) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO senales (id, organizacion_id, fuente_tipo, identificador_externo, titulo, fecha_evento, severidad_tecnica) VALUES (?, ?, 'WAZUH', ?, ?, now(), ?)",
                id, org.id(), "ext-" + id, titulo, Math.round(nivel * 100f / 15));
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id, wazuh_agent_name) VALUES (?, ?, ?, ?, ?, ?, ?)",
                org.id(), id, "al-" + id, regla, nivel, agente, "PC-" + agente);
        return id;
    }

    private long filas(Op o) {
        return jdbc.queryForObject("SELECT count(*) FROM notificaciones WHERE organizacion_id = ? AND usuario_destino_id = ?", Long.class, o.org().id(), o.usuario().id());
    }

    @Test
    void unIncidenteRegistradoAvisaAQuienAsignaSinAvisarAlAutorNiAOtraOrganizacionYNoDuplica() throws Exception {
        OrgPrueba a = crearOrg(), b = crearOrg();
        Op autor = op(a, Permisos.INCIDENTES_CREAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR);
        Op responsable = op(a, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR);
        Op soloLector = op(a, Permisos.INCIDENTES_LEER);
        Op deOtra = op(b, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR);
        String r = mvc.perform(post("/api/incidentes").header("Authorization", "Bearer " + autor.token()).contentType("application/json")
                .content("{\"titulo\":\"Prueba de aviso\",\"descripcion\":\"d\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JSON.readTree(r).get("id").asString();
        assertEquals(1, json(enviar(get("/api/notificaciones/conteo"), responsable)).get("noLeidas").asInt());
        JsonNode lista = json(enviar(get("/api/notificaciones"), responsable)).get("contenido");
        assertEquals("INCIDENTE_REGISTRADO", lista.get(0).get("subtipo").asString());
        assertEquals("/incidentes/" + id, lista.get(0).get("enlace").asString());
        assertEquals(0, json(enviar(get("/api/notificaciones/conteo"), autor)).get("noLeidas").asInt()); // quien lo registro no se avisa a si mismo
        assertEquals(0, json(enviar(get("/api/notificaciones/conteo"), soloLector)).get("noLeidas").asInt()); // sin INCIDENTES_ASIGNAR no es destinatario
        assertEquals(0, json(enviar(get("/api/notificaciones/conteo"), deOtra)).get("noLeidas").asInt()); // aislamiento entre organizaciones
        // idempotencia: repetir el mismo evento no duplica
        int antes = jdbc.queryForObject("SELECT count(*) FROM notificaciones WHERE organizacion_id = ?", Integer.class, a.id());
        eventos.incidenteRegistrado(a.id(), UUID.fromString(id), autor.usuario().id());
        assertEquals(antes, jdbc.queryForObject("SELECT count(*) FROM notificaciones WHERE organizacion_id = ?", Integer.class, a.id()));
    }

    @Test
    void elAvisoDeUnIncidenteAutomaticoSaleUnaVezPorCorreoSinContenidoYSoloAQuienCorresponde() throws Exception {
        OrgPrueba a = crearOrg();
        Op responsable = op(a, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR);
        Op sinPermiso = op(a, Permisos.SENALES_LEER);
        UUID incidente = UUID.randomUUID();
        eventos.incidenteAutomatico(a.id(), incidente);
        SmtpDoble smtp = new SmtpDoble();
        CorreoAvisos correo = new CorreoAvisos(repo, auditoria, smtp, "noreply@incidesec.example", "https://incidesec.example/", true, "CRITICA", 24);
        correo.encolar();
        correo.encolar(); // repetir no encola dos veces
        vaciar(correo);
        assertEquals(1, para(smtp, responsable).size());
        assertEquals(0, para(smtp, sinPermiso).size());
        SimpleMailMessage m = para(smtp, responsable).get(0);
        assertTrue(m.getText().contains("https://incidesec.example/incidentes/" + incidente) && m.getSubject().contains("incidente automatico"), m.toString());
        assertTrue(m.getText().contains("no incluye el contenido"), "sin contenido de correos ni alertas");
    }

    @Test
    void sinSesionEs401() throws Exception {
        mvc.perform(get("/api/notificaciones")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/notificaciones/conteo")).andExpect(status().isUnauthorized());
    }

    @Test
    void laReglaAvisaSoloAQuienRevisaSenalesEnLaMismaOrganizacionAgrupaYNoDuplica() throws Exception {
        OrgPrueba a = crearOrg(), b = crearOrg(), suspendida = crearOrg();
        Op revisor = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        Op lector = op(a, Permisos.SENALES_LEER);
        Op revisorB = op(b, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        Op revisorSuspendida = op(suspendida, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        // 3 alertas iguales (misma regla, agente y hora) = 1 aviso; otra de nivel 14 queda bajo el umbral de esta prueba (15)
        for (int i = 0; i < 3; i++) senalWazuh(a, "Malware detectado en el equipo", 15, "554", "001");
        senalWazuh(a, "Evento bajo el umbral", 14, "100", "001");
        senalWazuh(suspendida, "Alerta en organizacion suspendida", 15, "554", "001");
        jdbc.update("UPDATE organizaciones SET activa = false WHERE id = ?", suspendida.id());

        servicio.generarSenalesRelevantes();
        servicio.generarSenalesRelevantes(); // repetir no duplica (idempotencia por organizacion y clave)
        assertEquals(1, filas(revisor), "tres alertas repetidas en la misma hora son un solo aviso");
        assertEquals(0, filas(lector), "sin SENALES_REVISAR no es destinatario");
        assertEquals(0, filas(revisorB), "otra organizacion no recibe nada");
        assertEquals(0, filas(revisorSuspendida), "una organizacion suspendida no genera avisos");
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'NOTIFICACIONES_GENERADAS'", Long.class, a.id()));

        enviar(get("/api/notificaciones/conteo"), revisor).andExpect(status().isOk()).andExpect(jsonPath("$.noLeidas").value(1));
        JsonNode lista = json(enviar(get("/api/notificaciones"), revisor).andExpect(status().isOk()));
        JsonNode n = lista.path("contenido").path(0);
        assertEquals(1, lista.path("total").asInt());
        assertEquals("SENAL_RELEVANTE", n.path("subtipo").asString());
        assertEquals("CRITICA", n.path("prioridad").asString());
        assertEquals("Malware detectado en el equipo", n.path("titulo").asString());
        assertEquals("PC-001", n.path("equipo").asString());
        assertTrue(n.path("enlace").asString().startsWith("/senales/") && !n.path("leida").asBoolean(), n.toString());
        String id = n.path("id").asString();

        // de otro usuario (misma organizacion) o de otra organizacion: 404, y sus listas no la muestran
        enviar(post("/api/notificaciones/" + id + "/leer"), lector).andExpect(status().isNotFound());
        enviar(post("/api/notificaciones/" + id + "/leer"), revisorB).andExpect(status().isNotFound());
        enviar(get("/api/notificaciones"), revisorB).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        enviar(post("/api/notificaciones/" + UUID.randomUUID() + "/leer"), revisor).andExpect(status().isNotFound());
        enviar(get("/api/notificaciones/conteo"), revisor).andExpect(jsonPath("$.noLeidas").value(1));

        enviar(post("/api/notificaciones/" + id + "/leer"), revisor).andExpect(status().isNoContent());
        enviar(post("/api/notificaciones/" + id + "/leer"), revisor).andExpect(status().isNoContent()); // idempotente
        enviar(get("/api/notificaciones/conteo"), revisor).andExpect(jsonPath("$.noLeidas").value(0));
        enviar(get("/api/notificaciones"), revisor).andExpect(jsonPath("$.contenido[0].leida").value(true)).andExpect(jsonPath("$.contenido[0].leidaAt").isNotEmpty());
        enviar(get("/api/notificaciones?soloNoLeidas=true"), revisor).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void quienPierdeElPermisoDeLaEntidadDejaDeVerElAvisoYLeerTodasSoloTocaLasPropias() throws Exception {
        OrgPrueba a = crearOrg();
        Op revisor = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        Op otro = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        Op sinLectura = op(a, Permisos.SENALES_REVISAR); // sin SENALES_LEER no podria abrir la senal: no es destinatario
        senalWazuh(a, "Alerta del equipo uno", 15, "554", "001");
        UUID dos = senalWazuh(a, "Alerta del equipo dos", 15, "554", "002"); // otro agente = otro grupo
        servicio.generarSenalesRelevantes();
        assertEquals(2, filas(revisor));
        assertEquals(0, filas(sinLectura), "no nace una fila que su destinatario no podria ver");
        enviar(get("/api/notificaciones"), sinLectura).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        enviar(get("/api/notificaciones/conteo"), sinLectura).andExpect(jsonPath("$.noLeidas").value(0));

        enviar(get("/api/notificaciones?tamano=500"), revisor).andExpect(status().isBadRequest());
        enviar(post("/api/notificaciones/leer-todas"), revisor).andExpect(status().isOk()).andExpect(jsonPath("$.noLeidas").value(0));
        enviar(get("/api/notificaciones/conteo"), otro).andExpect(jsonPath("$.noLeidas").value(2));

        // una senal que deja de estar PENDIENTE (revisada, descartada, asociada o borrada) retira su aviso sin leer; reabrirla lo devuelve
        jdbc.update("UPDATE senales SET estado = 'DESCARTADA' WHERE id = ?", dos);
        enviar(get("/api/notificaciones/conteo"), otro).andExpect(jsonPath("$.noLeidas").value(1));
        enviar(get("/api/notificaciones"), otro).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].titulo").value("Alerta del equipo uno"));
        enviar(get("/api/notificaciones"), revisor).andExpect(jsonPath("$.total").value(2)); // las ya leidas siguen en el historial
        jdbc.update("UPDATE senales SET estado = 'PENDIENTE' WHERE id = ?", dos);
        enviar(get("/api/notificaciones/conteo"), otro).andExpect(jsonPath("$.noLeidas").value(2));
        // lista blanca: una fila sin la clave permiso, o con un permiso que el usuario no tiene (o ya perdio), no se le muestra
        for (String contenido : java.util.List.of("{\"titulo\":\"sin permiso declarado\"}", "{\"titulo\":\"exige otro permiso\",\"permiso\":\"AUDITORIA_LEER\"}")) {
            jdbc.update("INSERT INTO notificaciones (organizacion_id, usuario_destino_id, tipo, canal, contenido) VALUES (?, ?, 'OTRA', 'IN_APP', ?::jsonb)",
                    a.id(), otro.usuario().id(), contenido);
        }
        enviar(get("/api/notificaciones/conteo"), otro).andExpect(jsonPath("$.noLeidas").value(2));
    }

    // ------------------------------------------------------------------------------------------------ correo (cola persistente)

    @Autowired NotificacionRepositorio repo;
    @Autowired AuditoriaService auditoria;

    /** Doble del SMTP: guarda lo que "acepta" y falla con el destinatario indicado. No sale ningun correo de la maquina. */
    private static final class SmtpDoble extends JavaMailSenderImpl {
        final List<SimpleMailMessage> aceptados = new ArrayList<>();
        String falla = "";

        @Override
        public void send(SimpleMailMessage m) {
            if (m.getTo()[0].equals(falla)) throw new MailSendException("rechazado por el doble");
            aceptados.add(m);
        }
    }

    private String estadoCorreo(Op o) {
        return jdbc.queryForObject("SELECT string_agg(estado || ':' || intentos || ':' || coalesce(ultimo_error_redactado, '-'), ',') FROM notificaciones "
                + "WHERE organizacion_id = ? AND usuario_destino_id = ? AND canal = 'EMAIL'", String.class, o.org().id(), o.usuario().id());
    }

    private List<SimpleMailMessage> para(SmtpDoble smtp, Op o) {
        return smtp.aceptados.stream().filter(m -> m.getTo()[0].equals(o.usuario().correo())).toList();
    }

    /** La cola es global: delante de las filas de esta prueba puede haber otras de corridas anteriores (organizaciones it-*). */
    private void vaciar(CorreoAvisos c) {
        for (int i = 0; i < 100 && jdbc.queryForObject("SELECT count(*) FROM notificaciones WHERE canal = 'EMAIL' AND intentos < max_intentos "
                + "AND estado IN ('PENDIENTE', 'FALLIDA') AND coalesce(proximo_intento_at, programada_at) <= now()", Long.class) > 0; i++) {
            c.despachar();
        }
    }

    @Test
    void elCorreoUrgenteSeEncolaUnaVezReintentaRevalidaAlEnviarYNoLlevaContenidoDeLaAlerta() throws Exception {
        OrgPrueba a = crearOrg(), ingles = crearOrg();
        Op revisor = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR), caido = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        Op retirado = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR), yaLeyo = op(a, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        Op english = op(ingles, Permisos.SENALES_LEER, Permisos.SENALES_REVISAR);
        jdbc.update("INSERT INTO configuracion_organizacion (organizacion_id, idioma) VALUES (?, 'en') ON CONFLICT (organizacion_id) DO UPDATE SET idioma = 'en'", ingles.id());
        UUID senal = senalWazuh(a, "TITULO-RESERVADO de la alerta", 15, "554", "001");
        senalWazuh(ingles, "Alert in the english organization", 15, "554", "001");
        servicio.generarSenalesRelevantes();
        enviar(post("/api/notificaciones/leer-todas"), yaLeyo).andExpect(status().isOk()); // quien ya lo leyo en la interfaz no recibe correo

        SmtpDoble smtp = new SmtpDoble();
        smtp.falla = caido.usuario().correo();
        CorreoAvisos correo = new CorreoAvisos(repo, auditoria, smtp, "noreply@incidesec.example", "https://incidesec.example/", true, "CRITICA", 24);
        correo.encolar();
        correo.encolar(); // repetir no encola dos veces
        assertEquals("PENDIENTE:0:-", estadoCorreo(revisor));
        assertEquals(null, estadoCorreo(yaLeyo), "aviso ya leido: sin correo");
        // deja de revisar senales entre encolar y enviar (conserva SENALES_LEER): el correo se cancela, no se envia
        jdbc.update("DELETE FROM rol_permisos WHERE permiso_id = (SELECT id FROM permisos WHERE codigo = ?) AND rol_id IN (SELECT rol_id FROM usuario_roles WHERE usuario_id = ?)",
                Permisos.SENALES_REVISAR, retirado.usuario().id());
        vaciar(correo);

        assertEquals("ENVIADA:1:-", estadoCorreo(revisor));
        assertEquals("CANCELADA:1:YA_NO_CORRESPONDE", estadoCorreo(retirado));
        assertEquals("FALLIDA:1:SMTP_ERROR", estadoCorreo(caido), "el fallo guarda un codigo, nunca el texto del servidor");
        assertEquals(0, para(smtp, retirado).size() + para(smtp, yaLeyo).size());
        SimpleMailMessage m = para(smtp, revisor).get(0);
        assertEquals(1, para(smtp, revisor).size());
        assertTrue(m.getSubject().equals("IncideSec: senal de prioridad CRITICA pendiente de revision") && m.getText().contains("https://incidesec.example/senales/" + senal), m.toString());
        assertTrue(!m.getText().contains("TITULO-RESERVADO") && !m.getText().contains("PC-001") && m.getText().contains("no es el riesgo para el negocio"), "sin contenido de la alerta: " + m);
        assertTrue(para(smtp, english).get(0).getSubject().equals("IncideSec: CRITICAL priority signal pending review"), "idioma de la organizacion");
        // la campana no cuenta las filas de correo, y la cola no toca los avisos internos
        enviar(get("/api/notificaciones"), revisor).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].leida").value(false));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'NOTIFICACION_CORREO_ENVIADA'", Long.class, ingles.id()));

        // reintento: antes de su hora no se toma; vencida la espera y recuperado el SMTP, se envia una sola vez
        smtp.falla = "";
        vaciar(correo);
        assertEquals("FALLIDA:1:SMTP_ERROR", estadoCorreo(caido));
        jdbc.update("UPDATE notificaciones SET proximo_intento_at = now() - interval '1 second' WHERE organizacion_id = ? AND usuario_destino_id = ? AND canal = 'EMAIL'",
                a.id(), caido.usuario().id());
        vaciar(correo);
        vaciar(correo);
        assertEquals("ENVIADA:2:-", estadoCorreo(caido));
        assertEquals(1, para(smtp, caido).size());

        // por un SMTP real (sin captura local) no se envia a dominios reservados de prueba; y sin SMTP el componente no arranca
        senalWazuh(a, "Otra alerta", 15, "777", "009");
        servicio.generarSenalesRelevantes();
        SmtpDoble real = new SmtpDoble();
        String remitente = "avisos@incidesec-lab.org";
        CorreoAvisos sinCaptura = new CorreoAvisos(repo, auditoria, real, remitente, "", false, "CRITICA", 24);
        sinCaptura.encolar();
        vaciar(sinCaptura);
        assertEquals(0, para(real, revisor).size());
        assertTrue(estadoCorreo(revisor).contains("CANCELADA:1:SMTP_DESTINO_RESERVADO"), estadoCorreo(revisor));
        assertThrows(IllegalStateException.class, () -> new CorreoAvisos(repo, auditoria, null, remitente, "", false, "CRITICA", 24));
        assertThrows(IllegalStateException.class, () -> new CorreoAvisos(repo, auditoria, real, remitente, "http://evil.example/x", false, "CRITICA", 24));
        assertThrows(IllegalStateException.class, () -> new CorreoAvisos(repo, auditoria, real, remitente, "", false, "TODAS", 24));
        // con un SMTP real el remitente de ejemplo no sirve: cada aviso agotaria sus intentos rechazado
        assertThrows(IllegalStateException.class, () -> new CorreoAvisos(repo, auditoria, real, "noreply@incidesec.local", "", false, "CRITICA", 24));

        // caida a mitad del ultimo intento: la fila no queda tomada para siempre; una fila cuyo contenido no identifica una senal se cancela
        jdbc.update("UPDATE notificaciones SET estado = 'PROCESANDO', intentos = max_intentos, tomada_por = 'otra-instancia', tomada_at = now() - interval '11 minutes' "
                + "WHERE organizacion_id = ? AND usuario_destino_id = ? AND canal = 'EMAIL'", a.id(), caido.usuario().id());
        jdbc.update("UPDATE notificaciones SET estado = 'PENDIENTE', intentos = 0, proximo_intento_at = NULL, contenido = contenido || '{\"senalId\": 5}'::jsonb "
                + "WHERE organizacion_id = ? AND usuario_destino_id = ? AND canal = 'EMAIL' AND estado = 'ENVIADA'", a.id(), revisor.usuario().id());
        vaciar(correo);
        assertTrue(estadoCorreo(caido).contains("FALLIDA:5:SIN_CIERRE"), estadoCorreo(caido));
        assertTrue(estadoCorreo(revisor).contains("CANCELADA:1:YA_NO_CORRESPONDE"), "contenido alterado: se cancela, no se envia: " + estadoCorreo(revisor));
    }
}
