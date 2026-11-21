package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * D de extremo a extremo por HTTP contra Incidesec_test: la persona pide el contenido de UN correo retenido -> el gateway (clave ORDENES) lo tira
 * y devuelve lo leido de la cola -> la persona lo consulta. Comprueba permisos, aislamiento por organizacion y persona, un solo cierre,
 * auditoria SIN contenido y que nada del correo llega a PostgreSQL. Datos SINTETICOS; no hay Postfix real.
 */
class ContenidoCorreoIT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;
    @Autowired CorreoIngestaService correo;

    private record Usuario(UsuarioPrueba u, String token) {
    }

    private Usuario usuario(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "CORREO", permisos));
        return new Usuario(u, token(u));
    }

    private UUID fuente(OrgPrueba org) {
        return tx(() -> {
            UUID f = fuentes.insertar(org.id(), "CORREO", "gw-" + aleatorio(), "Gateway IT", "PUSH", null, "{}", "vault:it/ref", null);
            fuentes.fijarActiva(org.id(), f, true);
            return f;
        });
    }

    private ResultActions web(MockHttpServletRequestBuilder r, Usuario a, Object cuerpo) throws Exception {
        r = r.header("Authorization", "Bearer " + a.token());
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private ResultActions gw(MockHttpServletRequestBuilder r, String clave, Object cuerpo) throws Exception {
        r = r.header("X-Incidesec-Api-Key", clave).with(x -> { x.setRemoteAddr(ipAleatoria()); return x; });
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private String clave(Usuario a, UUID fuente, String ambito) throws Exception {
        return JSON.readTree(web(post("/api/integraciones/fuentes/" + fuente + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", ambito))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("claveApi").asString();
    }

    private static JsonNode cuerpo(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private UUID retenido(OrgPrueba org, UUID fuente, String cola) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid",
                "d@lab.invalid", "SINTETICO", "FILTRADO", Instant.now().minusSeconds(60), null, null, null, new BigDecimal("9.5"), null, "quarantine", "RETENER",
                null, null, "milter-hold", null, null, null))));
        return jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?", UUID.class, org.id(), cola);
    }

    private static String cola() {
        return "Q" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    private static Map<String, Object> contenido(String texto) {
        return Map.of("cabeceras", Map.of("subject", "Verifique su cuenta"), "texto", texto, "html", "<p>hola</p><script>x()</script>",
                "urls", List.of("https://banco-falso.invalid/login"), "adjuntos", List.of(Map.of("nombre", "factura.zip", "tipo", "application/zip", "tamano", 10)),
                "truncado", false);
    }

    @Test
    void cicloCompletoPedirTirarResponderConsultarConAuditoriaSinContenidoYSinPersistirlo() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario ve = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO);
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String clave = clave(admin, f, "ORDENES");
        String cola = cola();
        UUID senal = retenido(org, f, cola);
        String secreto = "TEXTO-SECRETO-" + aleatorio();

        String id = cuerpo(web(post("/api/correo/senales/" + senal + "/contenido"), ve, null).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.contenido").doesNotExist())).get("id").asString();
        // pulsar otra vez no duplica la lectura: la misma solicitud
        assertEquals(id, cuerpo(web(post("/api/correo/senales/" + senal + "/contenido"), ve, null)).get("id").asString());

        JsonNode p = cuerpo(gw(get("/api/ingesta/correo/ordenes/contenido"), clave, null)).get("solicitudes");
        assertEquals(1, p.size());
        assertEquals(cola, p.get(0).get("smtpQueueId").asString());
        assertEquals("d@lab.invalid", p.get(0).get("destinatario").asString());
        assertEquals(0, cuerpo(gw(get("/api/ingesta/correo/ordenes/contenido"), clave, null)).get("solicitudes").size()); // se entrega una sola vez
        web(get("/api/correo/contenido/" + id), ve, null).andExpect(jsonPath("$.estado").value("EN_PROCESO")).andExpect(jsonPath("$.contenido").doesNotExist());

        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), clave, Map.of("estado", "LISTO", "codigo", "LEIDO", "contenido", contenido(secreto))).andExpect(status().isOk());
        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), clave, Map.of("estado", "ERROR", "codigo", "FALLO_POSTCAT")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("SOLICITUD_CERRADA")); // un solo cierre

        web(get("/api/correo/contenido/" + id), ve, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("LISTO"))
                .andExpect(jsonPath("$.contenido.texto").value(secreto)).andExpect(jsonPath("$.contenido.cabeceras.subject").value("Verifique su cuenta"))
                .andExpect(jsonPath("$.contenido.urls[0]").value("https://banco-falso.invalid/login")).andExpect(jsonPath("$.contenido.adjuntos[0].nombre").value("factura.zip"));
        web(get("/api/correo/contenido/" + id), ve, null).andExpect(status().isOk()); // releer no vuelve a auditar

        // auditoria: solicitado, entregado por el gateway y consultado UNA vez; ningun evento lleva el contenido
        List<String> acciones = jdbc.queryForList("SELECT accion FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion LIKE 'CORREO_CONTENIDO_%' ORDER BY creado_at",
                String.class, org.id(), senal);
        assertEquals(List.of("CORREO_CONTENIDO_SOLICITADO", "CORREO_CONTENIDO_ENTREGADO", "CORREO_CONTENIDO_CONSULTADO"), acciones);
        Integer filtradas = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND despues::text LIKE ?", Integer.class, org.id(), "%" + secreto + "%");
        assertEquals(0, filtradas);
        // nada del correo llega a PostgreSQL (senales, payload ni auditoria)
        Integer enSenales = jdbc.queryForObject("SELECT count(*) FROM senales WHERE organizacion_id = ? AND payload_original::text LIKE ?", Integer.class, org.id(), "%" + secreto + "%");
        assertEquals(0, enSenales);
    }

    @Test
    void permisosAislamientoPorOrganizacionYPersona() throws Exception {
        OrgPrueba org = crearOrg();
        OrgPrueba ajena = crearOrg();
        Usuario ve = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO);
        Usuario otraPersona = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO);
        Usuario sinContenido = usuario(org, Permisos.SENALES_LEER);
        Usuario deAjena = usuario(ajena, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO);
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        UUID fAjena = fuente(ajena);
        UUID senal = retenido(org, f, cola());

        web(post("/api/correo/senales/" + senal + "/contenido"), sinContenido, null).andExpect(status().isForbidden()); // SENALES_LEER no basta
        web(post("/api/correo/senales/" + senal + "/contenido"), deAjena, null).andExpect(status().isNotFound()); // senal de otra organizacion
        String id = cuerpo(web(post("/api/correo/senales/" + senal + "/contenido"), ve, null).andExpect(status().isAccepted())).get("id").asString();
        web(get("/api/correo/contenido/" + id), otraPersona, null).andExpect(status().isNotFound()); // solo quien lo pidio, aunque tenga el permiso
        web(get("/api/correo/contenido/" + id), deAjena, null).andExpect(status().isNotFound());
        web(get("/api/correo/contenido/" + id), sinContenido, null).andExpect(status().isForbidden());

        // el gateway de otra organizacion (o de otra fuente) no ve ni cierra la solicitud; una clave de INGESTA no abre este canal
        String claveAjena = clave(usuario(ajena, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR), fAjena, "ORDENES");
        assertEquals(0, cuerpo(gw(get("/api/ingesta/correo/ordenes/contenido"), claveAjena, null)).get("solicitudes").size());
        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), claveAjena, Map.of("estado", "ERROR", "codigo", "X")).andExpect(status().isNotFound());
        String claveIngesta = clave(admin, f, "INGESTA");
        gw(get("/api/ingesta/correo/ordenes/contenido"), claveIngesta, null).andExpect(status().isForbidden());
        web(get("/api/ingesta/correo/ordenes/contenido"), ve, null).andExpect(status().is4xxClientError()); // la sesion web tampoco
    }

    @Test
    void resultadoInvalidoOExcesivoSeRechazaYUnErrorDelGatewayLlegaALaPersona() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario ve = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO);
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String clave = clave(admin, f, "ORDENES");
        UUID senal = retenido(org, f, cola());
        String id = cuerpo(web(post("/api/correo/senales/" + senal + "/contenido"), ve, null)).get("id").asString();
        gw(get("/api/ingesta/correo/ordenes/contenido"), clave, null).andExpect(status().isOk());

        // LISTO sin contenido, texto mayor que el tope y codigo con caracteres no permitidos: 400
        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), clave, Map.of("estado", "LISTO", "codigo", "LEIDO")).andExpect(status().isBadRequest());
        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), clave, Map.of("estado", "LISTO", "codigo", "LEIDO", "contenido", contenido("a".repeat(200_001)))).andExpect(status().isBadRequest());
        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), clave, Map.of("estado", "ERROR", "codigo", "x;rm -rf")).andExpect(status().isBadRequest());
        assertFalse(cuerpo(web(get("/api/correo/contenido/" + id), ve, null)).get("estado").asString().equals("LISTO"));

        gw(post("/api/ingesta/correo/ordenes/contenido/" + id), clave, Map.of("estado", "ERROR", "codigo", "NO_EN_COLA")).andExpect(status().isOk());
        JsonNode r = cuerpo(web(get("/api/correo/contenido/" + id), ve, null).andExpect(status().isOk()));
        assertEquals("ERROR", r.get("estado").asString());
        assertEquals("NO_EN_COLA", r.get("codigo").asString());
        assertTrue(r.get("contenido").isNull() || r.get("contenido").isMissingNode());
        // tras un ERROR se puede volver a pedir
        assertFalse(id.equals(cuerpo(web(post("/api/correo/senales/" + senal + "/contenido"), ve, null)).get("id").asString()));
    }
}
