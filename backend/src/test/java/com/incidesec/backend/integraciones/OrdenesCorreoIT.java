package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import org.springframework.dao.DataAccessException;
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
 * H-13 de extremo a extremo por HTTP contra Incidesec_test (V8 aplicada): correo retenido registrado por el gateway -> solicitud de
 * liberacion -> aprobacion por otra persona -> el gateway la tira con su clave ORDENES -> resultado -> entrega confirmada por el evento
 * posterior. Datos SINTETICOS; no hay Postfix real.
 */
class OrdenesCorreoIT extends IntegracionBase {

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

    private String clave(Usuario a, UUID fuente) throws Exception {
        return JSON.readTree(web(post("/api/integraciones/fuentes/" + fuente + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", "ORDENES"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("claveApi").asString();
    }

    private static JsonNode cuerpo(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Registra lo que informaria el gateway: FILTRADO con la accion indicada (y opcionalmente la entrega). Devuelve el id de la senal. */
    private UUID mensaje(OrgPrueba org, UUID fuente, String cola, String accion, Instant t) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid",
                "d@lab.invalid", "SINTETICO", "FILTRADO", t, null, null, null, new BigDecimal("2.05"), null, "no action", accion, null, null, null, null, null, null))));
        return jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ? AND accion_smtp = ?", UUID.class, org.id(), cola, accion);
    }

    private void entrega(OrgPrueba org, UUID fuente, String cola, Instant t) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, null, "d@lab.invalid",
                null, "ENTREGA", t, null, null, null, null, null, null, "ENTREGAR", 250, "ENTREGADO", null, null, null, null))));
    }

    private static String cola() {
        return "Q" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    @Test
    void liberacionConCuatroOjosGatewayResultadoYEntregaConfirmada() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String cola = cola();
        Instant t = Instant.now().minusSeconds(300);
        UUID senal = mensaje(org, f, cola, "RETENER", t);
        String clave = clave(aprueba, f);

        web(get("/api/correo/retenidos"), solicita, null).andExpect(status().isOk()).andExpect(jsonPath("$[0].senalId").value(senal.toString()))
                .andExpect(jsonPath("$[0].remitente").doesNotExist()); // sin SENALES_LEER_CONTENIDO no se ve el remitente

        String orden = cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "Falso positivo confirmado"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("SOLICITADA"))).get("id").asString();
        // sin aprobar, el gateway no recibe nada; una segunda solicitud abierta es 409
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(0));
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "otra vez")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORDEN_EN_CURSO"));
        // quien pide no aprueba (aunque tuviera el permiso)
        Usuario ambos = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_LIBERAR_APROBAR);
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), solicita, null).andExpect(status().isForbidden());
        UUID otro = mensaje(org, f, cola(), "RETENER", t);
        String propia = cuerpo(web(post("/api/correo/senales/" + otro + "/liberar"), ambos, Map.of("motivo", "mia"))).get("id").asString();
        web(post("/api/correo/ordenes/" + propia + "/aprobar"), ambos, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MISMO_SOLICITANTE"));
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), aprueba, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADA"));

        JsonNode o = cuerpo(gw(get("/api/ingesta/correo/ordenes"), clave, null)).get("ordenes").get(0);
        assertEquals("LIBERAR", o.get("tipo").asString());
        assertEquals(cola, o.get("smtpQueueId").asString());
        assertEquals(1, cuerpo(gw(get("/api/ingesta/correo/ordenes"), clave, null)).get("ordenes").size()); // reintento de la misma credencial
        String res = "/api/ingesta/correo/ordenes/" + orden + "/resultado";
        gw(post(res), clave, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EJECUTADA")).andExpect(jsonPath("$.entregaConfirmada").value(false)); // ejecutada no es entregada
        gw(post(res), clave, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA")).andExpect(status().isOk()); // confirmacion duplicada
        gw(post(res), clave, Map.of("estado", "FALLIDA", "codigo", "NO_EN_HOLD")).andExpect(status().isConflict());
        // doble liberacion
        web(post("/api/correo/senales/" + senal + "/liberar"), ambos, Map.of("motivo", "de nuevo")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("YA_LIBERADO"));
        // la entrega real llega despues como evento del gateway
        entrega(org, f, cola, Instant.now());
        web(get("/api/correo/ordenes?senalId=" + senal), solicita, null).andExpect(jsonPath("$[0].entregaConfirmada").value(true));
        // historial auditable en la senal
        assertEquals(List.of("CORREO_LIBERACION_SOLICITADA", "CORREO_LIBERACION_APROBADA", "CORREO_ORDEN_EJECUTADA"), jdbc.queryForList(
                "SELECT accion FROM eventos_auditoria WHERE organizacion_id = ? AND entidad = 'senal' AND entidad_id = ? ORDER BY creado_at, id", String.class, org.id(), senal));
        // la base impone los cuatro ojos aunque se salte el servicio
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE ordenes_correo SET decidida_por = solicitada_por WHERE id = ?::uuid", orden));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM ordenes_correo WHERE id = ?::uuid", orden));
    }

    @Test
    void rechazoRetencionYReglasDelMensaje() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_RETENER);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        Instant t = Instant.now().minusSeconds(200);
        UUID retenido = mensaje(org, f, cola(), "RETENER", t);
        String orden = cuerpo(web(post("/api/correo/senales/" + retenido + "/liberar"), solicita, Map.of("motivo", "revisar"))).get("id").asString();
        web(post("/api/correo/ordenes/" + orden + "/rechazar"), aprueba, Map.of()).andExpect(status().isBadRequest()); // rechazar exige motivo
        web(post("/api/correo/ordenes/" + orden + "/rechazar"), aprueba, Map.of("motivo", "es phishing")).andExpect(jsonPath("$.estado").value("RECHAZADA"));
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), aprueba, null).andExpect(status().isConflict());
        // tras un rechazo se puede volver a pedir
        web(post("/api/correo/senales/" + retenido + "/liberar"), solicita, Map.of("motivo", "nueva evidencia")).andExpect(status().isCreated());

        // solo se libera lo retenido; solo se retiene lo aceptado y no entregado
        UUID aceptado = mensaje(org, f, cola(), "ADVERTIR", t);
        web(post("/api/correo/senales/" + aceptado + "/liberar"), solicita, Map.of("motivo", "x")).andExpect(jsonPath("$.codigo").value("MENSAJE_NO_RETENIDO"));
        web(post("/api/correo/senales/" + retenido + "/retener"), solicita, Map.of("motivo", "x")).andExpect(jsonPath("$.codigo").value("MENSAJE_NO_RETENIBLE"));
        String r = cuerpo(web(post("/api/correo/senales/" + aceptado + "/retener"), solicita, Map.of("motivo", "sospechoso"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("APROBADA"))).get("id").asString(); // retener no necesita aprobacion
        String clave = clave(aprueba, f);
        JsonNode o = cuerpo(gw(get("/api/ingesta/correo/ordenes"), clave, null)).get("ordenes").get(0);
        assertEquals(r, o.get("id").asString());
        assertEquals("RETENER", o.get("tipo").asString());
        gw(post("/api/ingesta/correo/ordenes/" + r + "/resultado"), clave, Map.of("estado", "FALLIDA", "codigo", "NO_EN_COLA"))
                .andExpect(jsonPath("$.estado").value("FALLIDA"));
        UUID entregado = mensaje(org, f, cola(), "ENTREGAR", t);
        entrega(org, f, jdbc.queryForObject("SELECT smtp_queue_id FROM senales_correo WHERE senal_id = ?", String.class, entregado), t.plusSeconds(5));
        web(post("/api/correo/senales/" + entregado + "/retener"), solicita, Map.of("motivo", "tarde")).andExpect(jsonPath("$.codigo").value("YA_ENTREGADO"));
    }

    @Test
    void ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_RETENER);
        Usuario lector = usuario(org, Permisos.SENALES_LEER);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String clave = clave(aprueba, f);
        Instant t = Instant.now().minusSeconds(300);

        // SOLICITADA sin decision > 24 h: la nueva solicitud la cancela (EXPIRADA) en lugar de chocar con ORDEN_EN_CURSO
        UUID retenido = mensaje(org, f, cola(), "RETENER", t);
        String vieja = cuerpo(web(post("/api/correo/senales/" + retenido + "/liberar"), solicita, Map.of("motivo", "primera"))).get("id").asString();
        jdbc.update("UPDATE ordenes_correo SET solicitada_at = now() - interval '25 hours' WHERE id = ?::uuid", vieja);
        String nueva = cuerpo(web(post("/api/correo/senales/" + retenido + "/liberar"), solicita, Map.of("motivo", "segunda")).andExpect(status().isCreated())).get("id").asString();
        assertEquals("CANCELADA", jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, vieja));
        assertEquals("EXPIRADA", jdbc.queryForObject("SELECT resultado_codigo FROM ordenes_correo WHERE id = ?::uuid", String.class, vieja));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion = 'CORREO_ORDEN_EXPIRADA'",
                Integer.class, org.id(), retenido));

        // cancelar: exige permiso de correo; solo SOLICITADA o APROBADA; queda auditado
        web(post("/api/correo/ordenes/" + nueva + "/cancelar"), lector, Map.of("motivo", "x")).andExpect(status().isForbidden());
        web(post("/api/correo/ordenes/" + nueva + "/cancelar"), solicita, Map.of("motivo", "ya no hace falta")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"));
        web(post("/api/correo/ordenes/" + nueva + "/cancelar"), solicita, Map.of("motivo", "otra vez")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORDEN_NO_CANCELABLE"));
        web(post("/api/correo/ordenes/" + nueva + "/aprobar"), aprueba, null).andExpect(status().isConflict()); // cancelada: no se aprueba

        // APROBADA sin tomar > 60 min: el gateway no la recibe y queda CANCELADA
        UUID aceptado = mensaje(org, f, cola(), "ADVERTIR", t);
        String r = cuerpo(web(post("/api/correo/senales/" + aceptado + "/retener"), solicita, Map.of("motivo", "sospechoso"))).get("id").asString();
        jdbc.update("UPDATE ordenes_correo SET solicitada_at = now() - interval '2 hours' WHERE id = ?::uuid", r);
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(0));
        assertEquals("CANCELADA", jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, r));

        // EN_PROCESO nunca expira ni se cancela: el gateway puede haber ejecutado postsuper y su resultado debe aceptarse
        UUID otro = mensaje(org, f, cola(), "ADVERTIR", t);
        String p = cuerpo(web(post("/api/correo/senales/" + otro + "/retener"), solicita, Map.of("motivo", "otra"))).get("id").asString();
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(1)); // la toma: EN_PROCESO
        jdbc.update("UPDATE ordenes_correo SET tomada_at = now() - interval '25 hours' WHERE id = ?::uuid", p);
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(1));
        web(post("/api/correo/ordenes/" + p + "/cancelar"), solicita, Map.of("motivo", "tarde")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORDEN_NO_CANCELABLE"));
        gw(post("/api/ingesta/correo/ordenes/" + p + "/resultado"), clave, Map.of("estado", "EJECUTADA", "codigo", "RETENIDA")).andExpect(status().isOk());

        // separacion de funciones: quien solo puede pedir liberaciones no cancela una retencion (CORREO_RETENER)
        Usuario soloLiberar = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID tercero = mensaje(org, f, cola(), "ADVERTIR", t);
        String ret = cuerpo(web(post("/api/correo/senales/" + tercero + "/retener"), solicita, Map.of("motivo", "x"))).get("id").asString();
        web(post("/api/correo/ordenes/" + ret + "/cancelar"), soloLiberar, Map.of("motivo", "x")).andExpect(status().isForbidden());

        // aprobar una liberacion cuyo correo ya se entrego: 409 YA_ENTREGADO
        String cq = cola();
        UUID retenido2 = mensaje(org, f, cq, "RETENER", t);
        String lib = cuerpo(web(post("/api/correo/senales/" + retenido2 + "/liberar"), solicita, Map.of("motivo", "revisar"))).get("id").asString();
        entrega(org, f, cq, Instant.now());
        web(post("/api/correo/ordenes/" + lib + "/aprobar"), aprueba, null).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("YA_ENTREGADO"));
    }

    @Test
    void permisosAislamientoYOtroGateway() throws Exception {
        OrgPrueba a = crearOrg();
        OrgPrueba b = crearOrg();
        Usuario solicitaA = usuario(a, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        Usuario apruebaA = usuario(a, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        Usuario todoB = usuario(b, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID fa = fuente(a);
        UUID fb = fuente(b);
        UUID senal = mensaje(a, fa, cola(), "RETENER", Instant.now().minusSeconds(100));
        // FUENTES_GESTIONAR no concede retener ni liberar
        Usuario fuentesSolo = usuario(a, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR);
        web(post("/api/correo/senales/" + senal + "/liberar"), fuentesSolo, Map.of("motivo", "x")).andExpect(status().isForbidden());
        web(post("/api/correo/senales/" + senal + "/retener"), fuentesSolo, Map.of("motivo", "x")).andExpect(status().isForbidden());
        String orden = cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), solicitaA, Map.of("motivo", "x"))).get("id").asString();
        // otra organizacion: la senal y la orden no existen para ella
        web(post("/api/correo/senales/" + senal + "/liberar"), todoB, Map.of("motivo", "x")).andExpect(status().isNotFound());
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), todoB, null).andExpect(status().isNotFound());
        web(get("/api/correo/ordenes?senalId=" + senal), todoB, null).andExpect(status().isNotFound());
        web(get("/api/correo/retenidos"), todoB, null).andExpect(jsonPath("$.length()").value(0));
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), apruebaA, null).andExpect(status().isOk());
        // el gateway de otra organizacion no la ve ni la cierra
        String claveB = clave(todoB, fb);
        gw(get("/api/ingesta/correo/ordenes"), claveB, null).andExpect(jsonPath("$.ordenes.length()").value(0));
        gw(post("/api/ingesta/correo/ordenes/" + orden + "/resultado"), claveB, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA")).andExpect(status().isNotFound());
        // la toma la clave de A; tras rotarla, la clave nueva no la recibe ni la cierra (solo quien la tomo)
        String claveA = clave(apruebaA, fa);
        assertEquals(1, cuerpo(gw(get("/api/ingesta/correo/ordenes"), claveA, null)).get("ordenes").size());
        String id = jdbc.queryForObject("SELECT id::text FROM credenciales_fuente WHERE organizacion_id = ? AND fuente_id = ? AND ambito = 'ORDENES'", String.class, a.id(), fa);
        String claveA2 = cuerpo(web(post("/api/integraciones/fuentes/" + fa + "/credenciales/" + id + "/rotar"), apruebaA,
                Map.of("passwordActual", apruebaA.u().password(), "solapamientoHoras", 1))).get("claveApi").asString();
        gw(get("/api/ingesta/correo/ordenes"), claveA2, null).andExpect(jsonPath("$.ordenes.length()").value(0));
        gw(post("/api/ingesta/correo/ordenes/" + orden + "/resultado"), claveA2, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("GATEWAY_DISTINTO"));
        // un codigo con caracteres de shell no se acepta
        gw(post("/api/ingesta/correo/ordenes/" + orden + "/resultado"), claveA, Map.of("estado", "EJECUTADA", "codigo", "x; postsuper -H ALL"))
                .andExpect(status().isBadRequest());
    }
}
