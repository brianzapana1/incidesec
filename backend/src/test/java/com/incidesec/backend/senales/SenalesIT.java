package com.incidesec.backend.senales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/** Bandeja de senales (C5) por HTTP contra Incidesec_test. Las senales se insertan como fixtures de prueba (no son detecciones reales). */
class SenalesIT extends IntegracionBase {

    private record Op(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Op op(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "SENALES", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Op(org, u, token(u));
    }

    private Op completo(OrgPrueba org) throws Exception {
        return op(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO, Permisos.SENALES_REVISAR, Permisos.SENALES_ASOCIAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_SEGUIMIENTO, Permisos.INCIDENTES_CREAR);
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private UUID senal(OrgPrueba org, String tipo, String clave, String titulo, int severidad, String estado, String fecha) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO senales (id, organizacion_id, fuente_tipo, fuente_clave, identificador_externo, titulo, descripcion, fecha_evento, severidad_tecnica, estado, payload_original) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'descripcion de prueba', ?::timestamptz, ?, ?, '{\"k\":\"v\"}'::jsonb)", id, org.id(), tipo, clave, "ext-" + id, titulo, fecha, severidad, estado);
        return id;
    }

    private UUID senal(OrgPrueba org) {
        return senal(org, "API", "api-it", "Senal " + aleatorio(), 50, "PENDIENTE", "2026-11-01T10:00:00Z");
    }

    private String incidente(Op o) throws Exception {
        String r = enviar(post("/api/incidentes"), o.token(), Map.of("titulo", "Inc " + aleatorio(), "descripcion", "d")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private String estado(UUID id) {
        return jdbc.queryForObject("SELECT estado FROM senales WHERE id = ?", String.class, id);
    }

    @Test
    void sinTokenDa401YCadaAccionExigeSuPermiso() throws Exception {
        mvc.perform(get("/api/senales")).andExpect(status().isUnauthorized());
        OrgPrueba org = crearOrg();
        UUID s = senal(org);
        Op ninguno = op(org, Permisos.INCIDENTES_LEER);
        enviar(get("/api/senales"), ninguno.token(), null).andExpect(status().isForbidden());
        Op soloLeer = op(org, Permisos.SENALES_LEER, Permisos.INCIDENTES_LEER);
        enviar(get("/api/senales"), soloLeer.token(), null).andExpect(status().isOk());
        enviar(get("/api/senales/" + s), soloLeer.token(), null).andExpect(status().isOk());
        enviar(post("/api/senales/" + s + "/revisar"), soloLeer.token(), null).andExpect(status().isForbidden());
        enviar(post("/api/senales/" + s + "/descartar"), soloLeer.token(), Map.of("motivo", "x")).andExpect(status().isForbidden());
        enviar(post("/api/senales/" + s + "/falso-positivo"), soloLeer.token(), Map.of("motivo", "x")).andExpect(status().isForbidden());
        enviar(post("/api/senales/" + s + "/reabrir"), soloLeer.token(), Map.of("motivo", "x")).andExpect(status().isForbidden());
        enviar(post("/api/senales/" + s + "/asociaciones"), soloLeer.token(), Map.of("incidenteId", UUID.randomUUID().toString(), "motivo", "x")).andExpect(status().isForbidden());
        Op revisor = op(org, Permisos.SENALES_REVISAR);
        enviar(get("/api/senales"), revisor.token(), null).andExpect(status().isForbidden()); // revisar no implica leer
        // asociar exige tambien poder ver incidentes
        Op asociadorSinIncidentes = op(org, Permisos.SENALES_LEER, Permisos.SENALES_ASOCIAR);
        enviar(post("/api/senales/" + s + "/asociaciones"), asociadorSinIncidentes.token(), Map.of("incidenteId", UUID.randomUUID().toString(), "motivo", "x"))
                .andExpect(status().isForbidden());
        enviar(get("/api/incidentes/" + UUID.randomUUID() + "/senales"), asociadorSinIncidentes.token(), null).andExpect(status().isForbidden());
    }

    @Test
    void lasMutacionesNoDevuelvenContenidoYSinIncidentesLeerNoSeVeElTituloDelIncidente() throws Exception {
        OrgPrueba org = crearOrg();
        Op admin = completo(org);
        UUID s = senal(org, "CORREO", "gw-a1", "Correo A1", 40, "PENDIENTE", "2026-11-01T10:00:00Z");
        jdbc.update("INSERT INTO senales_correo (organizacion_id, senal_id, remitente, destinatario, accion_smtp) VALUES (?, ?, 'secreto@lab.invalid', 'victima@lab.invalid', 'RECHAZAR')", org.id(), s);
        Op revisor = op(org, Permisos.SENALES_REVISAR); // sin SENALES_LEER
        String cuerpo = enviar(post("/api/senales/" + s + "/revisar"), revisor.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("REVISADA"))
                .andReturn().getResponse().getContentAsString();
        assertTrue(!cuerpo.contains("lab.invalid") && !cuerpo.contains("payloadOriginal") && !cuerpo.contains("historial"), cuerpo);
        Op asociador = op(org, Permisos.SENALES_ASOCIAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_SEGUIMIENTO); // sin SENALES_LEER
        String inc = incidente(admin);
        String r = enviar(post("/api/senales/" + s + "/asociaciones"), asociador.token(), Map.of("incidenteId", inc, "motivo", "m")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertTrue(!r.contains("lab.invalid") && !r.contains("payloadOriginal"), r);
        // quien lee senales pero no incidentes ve que hay una asociacion, sin codigo ni titulo del incidente
        Op soloSenales = op(org, Permisos.SENALES_LEER);
        enviar(get("/api/senales/" + s), soloSenales.token(), null).andExpect(jsonPath("$.asociaciones[0].incidenteId").value(inc))
                .andExpect(jsonPath("$.asociaciones[0].incidenteTitulo").doesNotExist()).andExpect(jsonPath("$.asociaciones[0].incidenteCodigo").doesNotExist());
        enviar(get("/api/senales/" + s + "/asociaciones"), soloSenales.token(), null).andExpect(jsonPath("$[0].incidenteTitulo").doesNotExist());
        enviar(get("/api/senales/" + s), admin.token(), null).andExpect(jsonPath("$.asociaciones[0].incidenteTitulo").exists());
    }

    @Test
    void asociarYDesasociarExigenSeguimientoDeIncidentesAdemasDeLosOtrosPermisos() throws Exception {
        OrgPrueba org = crearOrg();
        Op admin = completo(org);
        UUID s = senal(org);
        String inc = incidente(admin);
        Op sinSeguimiento = op(org, Permisos.SENALES_LEER, Permisos.SENALES_ASOCIAR, Permisos.INCIDENTES_LEER);
        enviar(post("/api/senales/" + s + "/asociaciones"), sinSeguimiento.token(), Map.of("incidenteId", inc, "motivo", "m")).andExpect(status().isForbidden());
        Op conTodo = op(org, Permisos.SENALES_LEER, Permisos.SENALES_ASOCIAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_SEGUIMIENTO);
        enviar(post("/api/senales/" + s + "/asociaciones"), conTodo.token(), Map.of("incidenteId", inc, "motivo", "m")).andExpect(status().isCreated());
        enviar(post("/api/senales/" + s + "/asociaciones/" + inc + "/desasociar"), sinSeguimiento.token(), Map.of("motivo", "x")).andExpect(status().isForbidden());
        enviar(post("/api/senales/" + s + "/asociaciones/" + inc + "/desasociar"), conTodo.token(), Map.of("motivo", "x")).andExpect(status().isOk());
        assertEquals("PENDIENTE", estado(s));
    }

    @Test
    void lecturaGeneralNoExponeContenidoSensibleSoloConSenalesLeerContenido() throws Exception {
        OrgPrueba org = crearOrg();
        Op conContenido = completo(org);
        Op general = op(org, Permisos.SENALES_LEER);
        UUID c = senal(org, "CORREO", "gw-c", "Correo C", 40, "PENDIENTE", "2026-11-01T10:00:00Z");
        jdbc.update("INSERT INTO senales_correo (organizacion_id, senal_id, smtp_queue_id, smtp_sesion_id, message_id, remitente, destinatario, asunto, accion_smtp, accion_rspamd, "
                + "codigo_respuesta_smtp, motivo_tecnico, referencia_log) VALUES (?, ?, 'SINTQ9', 'SES9', '<m@lab.invalid>', 'rem@lab.invalid', 'dest@lab.invalid', 'Asunto secreto', 'RECHAZAR', 'reject', 550, 'motivo', 'log:1')", org.id(), c);
        jdbc.update("INSERT INTO adjuntos_correo (organizacion_id, senal_id, nombre_original, nombre_normalizado, mime, tamano_bytes) VALUES (?, ?, 'factura.exe', 'factura.exe', 'application/octet-stream', 9)", org.id(), c);
        String cuerpo = enviar(get("/api/senales/" + c), general.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.correo.accionSmtp").value("RECHAZAR"))
                .andExpect(jsonPath("$.correo.codigoRespuestaSmtp").value(550)).andExpect(jsonPath("$.correo.smtpQueueId").value("SINTQ9"))
                .andExpect(jsonPath("$.adjuntos[0].mime").value("application/octet-stream")).andReturn().getResponse().getContentAsString();
        for (String prohibido : new String[] {"lab.invalid", "Asunto secreto", "factura.exe", "SES9", "log:1", "\"k\":\"v\"", "\"payloadOriginal\":{"}) {
            assertTrue(!cuerpo.contains(prohibido), prohibido + " no debe aparecer sin SENALES_LEER_CONTENIDO: " + cuerpo);
        }
        enviar(get("/api/senales/" + c), conContenido.token(), null).andExpect(jsonPath("$.correo.remitente").value("rem@lab.invalid"))
                .andExpect(jsonPath("$.correo.destinatario").value("dest@lab.invalid")).andExpect(jsonPath("$.correo.asunto").value("Asunto secreto"))
                .andExpect(jsonPath("$.adjuntos[0].nombreOriginal").value("factura.exe")).andExpect(jsonPath("$.payloadOriginal.k").value("v"));
        // la descripcion y el identificador externo (hash del destinatario) tambien son contenido; buscar en la descripcion seria un oraculo
        jdbc.update("UPDATE senales SET descripcion = 'Motivo tecnico: 550 <[direccion]> victima-unica-xyz' WHERE id = ?", c);
        enviar(get("/api/senales/" + c), general.token(), null).andExpect(jsonPath("$.descripcion").value(nullValue()))
                .andExpect(jsonPath("$.identificadorExterno").value(nullValue()));
        enviar(get("/api/senales?q=victima-unica-xyz"), general.token(), null).andExpect(jsonPath("$.total").value(0));
        enviar(get("/api/senales?q=victima-unica-xyz"), conContenido.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales/" + c), conContenido.token(), null).andExpect(jsonPath("$.descripcion").exists()).andExpect(jsonPath("$.identificadorExterno").exists());
        UUID w = senal(org, "WAZUH", "wz-c", "Alerta C", 60, "PENDIENTE", "2026-11-01T11:00:00Z");
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id, ip_origen, indexer_documento_id) VALUES (?, ?, 'al-9', '62123', 12, '001', '203.0.113.7', 'doc-9')", org.id(), w);
        String wz = enviar(get("/api/senales/" + w), general.token(), null).andExpect(jsonPath("$.wazuh.reglaNivel").value(12)).andReturn().getResponse().getContentAsString();
        assertTrue(!wz.contains("203.0.113.7") && !wz.contains("doc-9"), wz);
        enviar(get("/api/senales/" + w), conContenido.token(), null).andExpect(jsonPath("$.wazuh.ipOrigen").value("203.0.113.7")).andExpect(jsonPath("$.wazuh.indexerDocumentoId").value("doc-9"));
    }

    @Test
    void desasociarConMotivoConservaElHistorialYRecalculaElEstado() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        UUID s = senal(org);
        String i1 = incidente(o);
        String i2 = incidente(o);
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i1, "motivo", "a")).andExpect(status().isCreated());
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i2, "motivo", "b")).andExpect(status().isCreated());
        enviar(post("/api/senales/" + s + "/asociaciones/" + i1 + "/desasociar"), o.token(), Map.of("motivo", " ")).andExpect(status().isBadRequest());
        enviar(post("/api/senales/" + s + "/asociaciones/" + i1 + "/desasociar"), o.token(), Map.of("motivo", "asociada por error")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ASOCIADA")).andExpect(jsonPath("$.asociaciones").value(1)); // aun queda otra
        enviar(post("/api/senales/" + s + "/asociaciones/" + i1 + "/desasociar"), o.token(), Map.of("motivo", "otra vez")).andExpect(status().isNotFound()); // ya no existe
        enviar(post("/api/senales/" + s + "/asociaciones/" + i2 + "/desasociar"), o.token(), Map.of("motivo", "tampoco corresponde")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.asociaciones").value(0)); // sin asociaciones vuelve a revision humana
        // el historial de la senal conserva asociaciones y desasociaciones con actor y motivo
        enviar(get("/api/senales/" + s), o.token(), null).andExpect(jsonPath("$.historial.length()").value(4)).andExpect(jsonPath("$.historial[2].accion").value("SENAL_DESASOCIADA"))
                .andExpect(jsonPath("$.historial[2].motivo").value("asociada por error")).andExpect(jsonPath("$.historial[3].actorId").value(o.usuario().id().toString()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SENAL_DESASOCIADA' AND entidad = 'incidente' AND entidad_id = ?::uuid AND despues->>'motivo' = 'asociada por error'", Integer.class, org.id(), i1));
        // reasociar es posible; incidente final no admite desasociar; permisos y aislamiento
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i1, "motivo", "ahora si")).andExpect(status().isCreated());
        jdbc.update("UPDATE incidentes SET estado = 'CERRADO', cerrado_at = now() WHERE id = ?::uuid", i1);
        enviar(post("/api/senales/" + s + "/asociaciones/" + i1 + "/desasociar"), o.token(), Map.of("motivo", "x")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("INCIDENTE_FINAL"));
        Op soloLeer = op(org, Permisos.SENALES_LEER, Permisos.INCIDENTES_LEER);
        enviar(post("/api/senales/" + s + "/asociaciones/" + i1 + "/desasociar"), soloLeer.token(), Map.of("motivo", "x")).andExpect(status().isForbidden());
        Op ajeno = completo(crearOrg());
        enviar(post("/api/senales/" + s + "/asociaciones/" + i1 + "/desasociar"), ajeno.token(), Map.of("motivo", "x")).andExpect(status().isNotFound());
    }

    @Test
    void busquedaConBarraInvertidaYLimitesDeMotivoYPagina() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        String tag = aleatorio();
        senal(org, "API", "api-bs", "Ruta " + tag + " C:\\temp\\x", 10, "PENDIENTE", "2026-11-01T10:00:00Z");
        enviar(get("/api/senales?q={q}", tag + " C:\\temp"), o.token(), null).andExpect(jsonPath("$.total").value(1)); // la barra se busca literal
        enviar(get("/api/senales?q={q}", "\\"), o.token(), null).andExpect(jsonPath("$.total").value(1));
        UUID s = senal(org);
        enviar(post("/api/senales/" + s + "/descartar"), o.token(), Map.of("motivo", "a".repeat(1000))).andExpect(status().isOk()); // borde aceptado
        enviar(get("/api/senales?pagina=1000&tamano=100"), o.token(), null).andExpect(status().isOk());
        enviar(get("/api/senales?pagina=1001"), o.token(), null).andExpect(status().isBadRequest());
    }

    @Test
    void soloLasRelevantesSeListanYElTraficoRutinarioExigeLeerContenido() throws Exception {
        OrgPrueba org = crearOrg();
        Op completo = completo(org);
        Op sinContenido = op(org, Permisos.SENALES_LEER);
        String tag = aleatorio();
        UUID relevante = senal(org, "WAZUH", "w-" + tag, "Alerta " + tag + " alta", 80, "PENDIENTE", "2026-11-05T10:00:00Z");
        UUID rutina = senal(org, "CORREO", "gw-" + tag, "Correo " + tag + " rutinario", 20, "PENDIENTE", "2026-11-05T11:00:00Z"); // el filtro rutinario es solo del correo
        // sin SENALES_LEER_CONTENIDO: solo lo relevante; pedir lo rutinario es 403 y su detalle, el mismo 404 que una senal inexistente (controlado en el backend, no en la interfaz)
        enviar(get("/api/senales?q=" + tag), sinContenido.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].relevante").value(true));
        enviar(get("/api/senales?q=" + tag + "&relevancia=TODAS"), sinContenido.token(), null).andExpect(status().isForbidden());
        enviar(get("/api/senales/" + rutina), sinContenido.token(), null).andExpect(status().isNotFound());
        enviar(get("/api/senales/" + relevante), sinContenido.token(), null).andExpect(status().isOk());
        // con contenido se puede ver todo como trazabilidad tecnica, y la rutinaria queda marcada
        // pero NO sin declarar la finalidad: Ver contenido no es una licencia general
        enviar(get("/api/senales?q=" + tag + "&relevancia=TODAS"), completo.token(), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("MOTIVO_REQUERIDO"));
        enviar(get("/api/senales?q=" + tag + "&relevancia=TODAS&motivo=corto"), completo.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/senales?q=" + tag + "&relevancia=TODAS&motivo=Revision operativa de trafico rutinario"), completo.token(), null).andExpect(jsonPath("$.total").value(2));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SENALES_RUTINA_CONSULTADA' AND despues->>'finalidad' = 'Revision operativa de trafico rutinario' AND despues->>'busqueda' = 'si'", Integer.class, org.id()));
        enviar(get("/api/senales?q=" + tag), completo.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales/" + rutina), completo.token(), null).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SENAL_RUTINA_LEIDA' AND entidad_id = ?::uuid", Integer.class, org.id(), rutina.toString()), "leer una senal rutinaria queda auditado");
        enviar(get("/api/senales/" + relevante), completo.token(), null).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SENAL_RUTINA_LEIDA' AND entidad_id = ?::uuid", Integer.class, org.id(), relevante.toString()), "lo relevante no se audita como rutina");
        enviar(get("/api/senales?relevancia=otra"), completo.token(), null).andExpect(status().isBadRequest());
        // una persona que la revisa la vuelve parte del trabajo: ya no es rutina
        enviar(post("/api/senales/" + rutina + "/revisar"), completo.token(), Map.of()).andExpect(status().isOk());
        enviar(get("/api/senales?q=" + tag), sinContenido.token(), null).andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void todaAlertaWazuhEsVisibleSinPermisoDeContenidoYSeClasificaPorSospecha() throws Exception {
        OrgPrueba org = crearOrg();
        Op sinContenido = op(org, Permisos.SENALES_LEER);
        String tag = aleatorio();
        UUID info = senal(org, "WAZUH", "w-" + tag, "Wazuh " + tag + " inicio de sesion", 20, "PENDIENTE", "2026-11-05T11:00:00Z");
        UUID alta = senal(org, "WAZUH", "w-" + tag, "Wazuh " + tag + " Defender", 80, "PENDIENTE", "2026-11-05T10:00:00Z");
        UUID correo = senal(org, "CORREO", "gw-" + tag, "Correo " + tag + " rutinario", 20, "PENDIENTE", "2026-11-05T09:00:00Z");
        // la alerta informativa de Wazuh se lista y se abre sin permiso de contenido; el correo rutinario no
        enviar(get("/api/senales?q=" + tag), sinContenido.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        enviar(get("/api/senales/" + info), sinContenido.token(), null).andExpect(status().isOk());
        enviar(get("/api/senales/" + correo), sinContenido.token(), null).andExpect(status().isNotFound());
        enviar(get("/api/senales?q=" + tag + "&fuenteTipo=WAZUH&sospecha=INFORMATIVA"), sinContenido.token(), null).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.contenido[0].sospecha").value("INFORMATIVA")).andExpect(jsonPath("$.contenido[0].relevante").value(true));
        enviar(get("/api/senales?q=" + tag + "&sospecha=ALTA"), sinContenido.token(), null).andExpect(jsonPath("$.total").value(0)); // sin extension Wazuh no hay criterios tecnicos de ALTA
        enviar(get("/api/senales?sospecha=XX"), sinContenido.token(), null).andExpect(status().isBadRequest());
        // con la extension tecnica (Defender con amenaza) la misma alerta es ALTA y la informativa sigue informativa
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_agent_id, wazuh_rule_id, wazuh_rule_level, defender_amenaza) VALUES (?, ?, '001', '62123', 12, 'Virus:DOS/EICAR_Test_File')", org.id(), alta);
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_agent_id, wazuh_rule_id, wazuh_rule_level, windows_event_id) VALUES (?, ?, '001', '67022', 3, '4624')", org.id(), info);
        enviar(get("/api/senales?q=" + tag + "&sospecha=ALTA"), sinContenido.token(), null).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].id").value(alta.toString()));
        enviar(get("/api/senales?q=" + tag + "&sospecha=INFORMATIVA"), sinContenido.token(), null).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].id").value(info.toString()));
    }

    @Test
    void listaConFiltrosPaginacionYBusquedaLiteral() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        String tag = aleatorio();
        senal(org, "WAZUH", "wz-" + tag, "Alerta " + tag + " Defender", 80, "PENDIENTE", "2026-11-05T10:00:00Z");
        senal(org, "CORREO", "gw-" + tag, "Correo " + tag + " rechazado", 20, "REVISADA", "2026-11-03T10:00:00Z");
        senal(org, "API", "api-" + tag, "Manual " + tag + " 100%_real", 50, "DESCARTADA", "2026-11-01T10:00:00Z");
        enviar(get("/api/senales?q=" + tag), o.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.contenido[0].fuenteTipo").value("WAZUH")); // mas reciente primero
        enviar(get("/api/senales?q=" + tag + "&fuenteTipo=correo"), o.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales?q=" + tag + "&estado=DESCARTADA"), o.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales?q=" + tag + "&fuenteClave=wz-" + tag), o.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales?q=" + tag + "&severidadMin=50"), o.token(), null).andExpect(jsonPath("$.total").value(2));
        enviar(get("/api/senales?q=" + tag + "&severidadMin=30&severidadMax=60"), o.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales?q=" + tag + "&desde=2026-11-02T00:00:00Z&hasta=2026-11-04T00:00:00Z"), o.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales?q=" + tag + "&tamano=2&pagina=1"), o.token(), null).andExpect(jsonPath("$.contenido.length()").value(1)).andExpect(jsonPath("$.total").value(3));
        // los comodines de LIKE se buscan como texto literal
        enviar(get("/api/senales?q={q}", "100%_real"), o.token(), null).andExpect(jsonPath("$.total").value(1));
        enviar(get("/api/senales?q={q}", "%"), o.token(), null).andExpect(jsonPath("$.total").value(1)); // solo el titulo que contiene '%'
        enviar(get("/api/senales?q={q}", tag.substring(0, 3) + "' OR '1'='1"), o.token(), null).andExpect(jsonPath("$.total").value(0)); // sin inyeccion
    }

    @Test
    void filtrosInvalidosDan400() throws Exception {
        Op o = completo(crearOrg());
        for (String q : new String[] {"fuenteTipo=XX", "estado=NOPE", "severidadMin=101", "severidadMin=-1", "severidadMin=50&severidadMax=10", "tamano=101", "tamano=0",
                "pagina=-1", "desde=2026-11-05T00:00:00Z&hasta=2026-11-01T00:00:00Z", "q=" + "a".repeat(101), "desde=ayer"}) {
            enviar(get("/api/senales?" + q), o.token(), null).andExpect(status().isBadRequest());
        }
    }

    @Test
    void aislamientoEntreOrganizaciones() throws Exception {
        OrgPrueba a = crearOrg();
        OrgPrueba b = crearOrg();
        Op oa = completo(a);
        Op ob = completo(b);
        UUID sa = senal(a);
        UUID sb = senal(b);
        String incB = incidente(ob);
        String incA = incidente(oa);
        enviar(get("/api/senales"), oa.token(), null).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].id").value(sa.toString()));
        enviar(get("/api/senales/" + sb), oa.token(), null).andExpect(status().isNotFound());
        enviar(get("/api/senales/" + sb + "/asociaciones"), oa.token(), null).andExpect(status().isNotFound());
        enviar(post("/api/senales/" + sb + "/revisar"), oa.token(), null).andExpect(status().isNotFound());
        enviar(post("/api/senales/" + sb + "/descartar"), oa.token(), Map.of("motivo", "x")).andExpect(status().isNotFound());
        // senal propia + incidente ajeno, y senal ajena + incidente propio: 404 en ambos
        enviar(post("/api/senales/" + sa + "/asociaciones"), oa.token(), Map.of("incidenteId", incB, "motivo", "x")).andExpect(status().isNotFound());
        enviar(post("/api/senales/" + sb + "/asociaciones"), oa.token(), Map.of("incidenteId", incA, "motivo", "x")).andExpect(status().isNotFound());
        enviar(get("/api/incidentes/" + incB + "/senales"), oa.token(), null).andExpect(status().isNotFound());
        assertEquals("PENDIENTE", estado(sa));
        assertEquals("PENDIENTE", estado(sb));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE senal_id IN (?, ?)", Integer.class, sa, sb));
        // un organizacionId enviado por el cliente se ignora
        enviar(post("/api/senales/" + sa + "/descartar"), oa.token(), Map.of("motivo", "m", "organizacionId", b.id().toString())).andExpect(status().isOk());
        assertEquals("PENDIENTE", estado(sb));
    }

    @Test
    void detalleIncluyeExtensionTecnicaProcedenciaYNoMuestraOrganizacion() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        UUID c = senal(org, "CORREO", "gw-it", "Correo de prueba", 40, "PENDIENTE", "2026-11-01T10:00:00Z");
        jdbc.update("INSERT INTO senales_correo (organizacion_id, senal_id, smtp_queue_id, remitente, destinatario, accion_smtp, accion_rspamd, codigo_respuesta_smtp, estado_relay) "
                + "VALUES (?, ?, 'SINTQ1', 'a@lab.invalid', 'b@lab.invalid', 'RECHAZAR', 'reject', 550, 'NO_APLICA')", org.id(), c);
        jdbc.update("INSERT INTO adjuntos_correo (organizacion_id, senal_id, nombre_original, mime, tamano_bytes) VALUES (?, ?, 'x.exe', 'application/octet-stream', 5)", org.id(), c);
        enviar(get("/api/senales/" + c), o.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.correo.accionSmtp").value("RECHAZAR"))
                .andExpect(jsonPath("$.correo.accionRspamd").value("reject")).andExpect(jsonPath("$.correo.organizacion_id").doesNotExist())
                .andExpect(jsonPath("$.correo.senal_id").doesNotExist()).andExpect(jsonPath("$.wazuh").doesNotExist())
                .andExpect(jsonPath("$.adjuntos[0].nombreOriginal").value("x.exe")).andExpect(jsonPath("$.payloadOriginal.k").value("v"))
                .andExpect(jsonPath("$.identificadorExterno").exists()).andExpect(jsonPath("$.organizacionId").doesNotExist());
        UUID w = senal(org, "WAZUH", "wz-it", "Alerta de prueba", 60, "PENDIENTE", "2026-11-01T11:00:00Z");
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id) VALUES (?, ?, 'al-1', '62123', 12, '001')", org.id(), w);
        enviar(get("/api/senales/" + w), o.token(), null).andExpect(jsonPath("$.wazuh.agenteId").value("001")).andExpect(jsonPath("$.correo").doesNotExist());
    }

    @Test
    void transicionesDeEstadoConMotivoYHistorialAuditado() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        UUID s = senal(org);
        enviar(post("/api/senales/" + s + "/revisar"), o.token(), Map.of("nota", "vista")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("REVISADA"));
        enviar(post("/api/senales/" + s + "/revisar"), o.token(), null).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ESTADO_INVALIDO"));
        enviar(post("/api/senales/" + s + "/descartar"), o.token(), Map.of("motivo", "  ")).andExpect(status().isBadRequest()); // motivo obligatorio
        enviar(post("/api/senales/" + s + "/descartar"), o.token(), Map.of("motivo", "ruido de prueba\nlinea 2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("DESCARTADA")).andExpect(jsonPath("$.payloadOriginal").doesNotExist()); // la mutacion no devuelve contenido
        enviar(get("/api/senales/" + s), o.token(), null).andExpect(jsonPath("$.historial.length()").value(2))
                .andExpect(jsonPath("$.historial[1].accion").value("SENAL_DESCARTADA")).andExpect(jsonPath("$.historial[1].motivo").value("ruido de prueba\nlinea 2"))
                .andExpect(jsonPath("$.historial[1].actorId").value(o.usuario().id().toString()));
        enviar(post("/api/senales/" + s + "/falso-positivo"), o.token(), Map.of("motivo", "x")).andExpect(status().isConflict());
        enviar(post("/api/senales/" + s + "/reabrir"), o.token(), Map.of("motivo", "fue un error")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"));
        enviar(post("/api/senales/" + s + "/reabrir"), o.token(), Map.of("motivo", "x")).andExpect(status().isConflict());
        enviar(post("/api/senales/" + s + "/falso-positivo"), o.token(), Map.of("motivo", "regla ruidosa")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("FALSO_POSITIVO"));
        // un motivo con caracteres de control o excesivo se rechaza
        UUID t = senal(org);
        enviar(post("/api/senales/" + t + "/descartar"), o.token(), Map.of("motivo", "a\u0000b")).andExpect(status().isBadRequest());
        enviar(post("/api/senales/" + t + "/descartar"), o.token(), Map.of("motivo", "a".repeat(1001))).andExpect(status().isBadRequest());
        assertEquals("PENDIENTE", estado(t));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, org.id())); // nada se convierte en incidente
    }

    @Test
    void asociarConMotivoMultiplesIncidentesYSinDuplicados() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        UUID s = senal(org);
        String i1 = incidente(o);
        String i2 = incidente(o);
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i1, "motivo", " ")).andExpect(status().isBadRequest());
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i1, "motivo", "mismo equipo afectado")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("ASOCIADA")).andExpect(jsonPath("$.asociaciones").value(1)).andExpect(jsonPath("$.correo").doesNotExist());
        enviar(get("/api/senales/" + s), o.token(), null).andExpect(jsonPath("$.asociaciones[0].motivo").value("mismo equipo afectado"))
                .andExpect(jsonPath("$.asociaciones[0].vinculadaPor").value(o.usuario().id().toString())).andExpect(jsonPath("$.asociaciones[0].incidenteEstado").value("NUEVO"));
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i1, "motivo", "otra vez")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("SENAL_YA_ASOCIADA"));
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", i2, "motivo", "tambien relacionada")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.asociaciones").value(2));
        enviar(get("/api/senales/" + s + "/asociaciones"), o.token(), null).andExpect(jsonPath("$.length()").value(2));
        enviar(get("/api/incidentes/" + i1 + "/senales"), o.token(), null).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].senal.id").value(s.toString()))
                .andExpect(jsonPath("$.contenido[0].motivo").value("mismo equipo afectado"));
        // asociada: no se descarta por la via de estados
        enviar(post("/api/senales/" + s + "/descartar"), o.token(), Map.of("motivo", "x")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("SENAL_ASOCIADA"));
        // auditoria en la senal y en el incidente
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SENAL_ASOCIADA' AND entidad = 'senal' AND entidad_id = ?", Integer.class, org.id(), s));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SENAL_ASOCIADA' AND entidad = 'incidente' AND entidad_id = ?::uuid", Integer.class, org.id(), i1));
    }

    @Test
    void noSeAsociaAIncidenteFinalNiSenalDescartadaYElIncidenteNoCambia() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        String inc = incidente(o);
        jdbc.update("UPDATE incidentes SET estado = 'CERRADO', cerrado_at = now() WHERE id = ?::uuid", inc);
        UUID s = senal(org);
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", inc, "motivo", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("INCIDENTE_FINAL"));
        String vivo = incidente(o);
        enviar(post("/api/senales/" + s + "/descartar"), o.token(), Map.of("motivo", "ruido")).andExpect(status().isOk());
        enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", vivo, "motivo", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ESTADO_INVALIDO"));
        assertEquals("DESCARTADA", estado(s));
        assertEquals("NUEVO", jdbc.queryForObject("SELECT estado FROM incidentes WHERE id = ?::uuid", String.class, vivo)); // la senal no altera el incidente
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE senal_id = ?", Integer.class, s));
    }

    @Test
    void asociacionesConcurrentesDeLaMismaParejaCreanUnaSolaYTransicionesConcurrentesGanaUna() throws Exception {
        OrgPrueba org = crearOrg();
        Op o = completo(org);
        UUID s = senal(org);
        String inc = incidente(o);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Integer>> fs = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                fs.add(pool.submit(() -> {
                    salida.await();
                    return enviar(post("/api/senales/" + s + "/asociaciones"), o.token(), Map.of("incidenteId", inc, "motivo", "concurrente")).andReturn().getResponse().getStatus();
                }));
            }
            salida.countDown();
            int creadas = 0;
            for (Future<Integer> f : fs) {
                int st = f.get();
                if (st == 201) creadas++; else assertEquals(409, st);
            }
            assertEquals(1, creadas);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE senal_id = ?", Integer.class, s));
        assertEquals("ASOCIADA", estado(s));
        // descartar y marcar falso positivo a la vez: solo una transicion se aplica
        UUID t = senal(org);
        ExecutorService pool2 = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            Future<Integer> a = pool2.submit(() -> { salida.await(); return enviar(post("/api/senales/" + t + "/descartar"), o.token(), Map.of("motivo", "a")).andReturn().getResponse().getStatus(); });
            Future<Integer> b = pool2.submit(() -> { salida.await(); return enviar(post("/api/senales/" + t + "/falso-positivo"), o.token(), Map.of("motivo", "b")).andReturn().getResponse().getStatus(); });
            salida.countDown();
            List<Integer> sts = List.of(a.get(), b.get());
            assertTrue(sts.contains(200) && sts.contains(409), sts.toString());
        } finally {
            pool2.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion IN ('SENAL_DESCARTADA','SENAL_FALSO_POSITIVO')", Integer.class, org.id(), t));
    }
}
