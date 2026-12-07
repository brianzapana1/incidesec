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
    void retenidoUneLaPropuestaDeRspamdYLaRetencionRealDePostfixSinMezclarlasNiInventarDatos() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario ve = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO);
        UUID f = fuente(org);
        String cola = cola();
        Instant t = Instant.now().minusSeconds(60);
        // Rspamd: PROPUESTA (accion, puntuacion, asunto, politica aplicada), sin accion SMTP efectiva
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid", "d@lab.invalid",
                "Asunto de prueba", "FILTRADO", t, null, null, null, new BigDecimal("9.50"), null, "quarantine", null, null, null,
                "POLITICA lab-hold:3 ACCION_SOLICITADA", "rspamd " + cola, null, null))));
        // Postfix: ACCION REAL (milter-hold), sin datos de Rspamd
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid", "d@lab.invalid",
                null, "FILTRADO", t.plusSeconds(1), null, null, null, null, null, null, "RETENER", null, null, "milter-hold", "postfix/cleanup " + cola, null, null))));

        web(get("/api/correo/retenidos"), ve, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].smtpQueueId").value(cola)).andExpect(jsonPath("$[0].fuenteNombre").isNotEmpty())
                .andExpect(jsonPath("$[0].accionRspamd").value("quarantine")).andExpect(jsonPath("$[0].puntuacionRspamd").value(9.5))
                .andExpect(jsonPath("$[0].asunto").value("Asunto de prueba")).andExpect(jsonPath("$[0].motivoTecnico").value("milter-hold"))
                .andExpect(jsonPath("$[0].politica").value("POLITICA lab-hold:3 ACCION_SOLICITADA")).andExpect(jsonPath("$[0].entregaConfirmada").value(false));
    }

    /** S97: las ordenes se paginan en el SERVIDOR (7 por pagina), mas recientes primero, orden estable, con localizacion de una orden y sin revelar las de otra organizacion. */
    @Test
    void ordenesPaginadasDesdeElServidor() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario u = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID f = fuente(org);
        List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            UUID senal = mensaje(org, f, cola(), "RETENER", Instant.now().minusSeconds(600));
            ids.add(cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), u, Map.of("motivo", "orden " + i)).andExpect(status().isCreated())).get("id").asString());
            Thread.sleep(15); // solicitada_at distinto
        }
        JsonNode p0 = cuerpo(web(get("/api/correo/ordenes/pagina"), u, null).andExpect(status().isOk()));
        assertEquals(7, p0.get("contenido").size());
        assertEquals(9, p0.get("total").asInt());
        assertEquals(7, p0.get("tamano").asInt());
        assertEquals(ids.get(8), p0.get("contenido").get(0).get("id").asString(), "la mas reciente primero");
        JsonNode p1 = cuerpo(web(get("/api/correo/ordenes/pagina").param("pagina", "1"), u, null).andExpect(status().isOk()));
        assertEquals(2, p1.get("contenido").size());
        assertEquals(ids.get(0), p1.get("contenido").get(1).get("id").asString(), "la mas antigua al final de la ultima pagina");
        assertEquals(0, cuerpo(web(get("/api/correo/ordenes/pagina").param("pagina", "5"), u, null)).get("contenido").size(), "pagina vacia");
        // localizar una orden: devuelve la pagina que la contiene
        JsonNode c = cuerpo(web(get("/api/correo/ordenes/pagina").param("contiene", ids.get(0)), u, null).andExpect(status().isOk()));
        assertEquals(1, c.get("pagina").asInt());
        // una orden de otra organizacion no se localiza: pagina pedida, sin revelar nada
        OrgPrueba otra = crearOrg();
        Usuario v = usuario(otra, Permisos.SENALES_LEER);
        JsonNode ajena = cuerpo(web(get("/api/correo/ordenes/pagina").param("contiene", ids.get(0)), v, null).andExpect(status().isOk()));
        assertEquals(0, ajena.get("total").asInt());
        assertEquals(0, ajena.get("contenido").size());
        // tamano acotado
        assertEquals(50, cuerpo(web(get("/api/correo/ordenes/pagina").param("tamano", "999"), u, null)).get("tamano").asInt());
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
        // liberar de HOLD no es entregar: sin evento de entrega no hay estado de entrega
        web(get("/api/correo/ordenes?senalId=" + senal), solicita, null).andExpect(jsonPath("$[0].entrega").doesNotExist());
        // Postfix informa primero un diferido (status=deferred -> estadoRelay PENDIENTE): se muestra DIFERIDO, nunca entregado
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, null, "d@lab.invalid",
                null, "ENTREGA", Instant.now().minusSeconds(5), null, null, null, null, null, null, "DIFERIR", 450, "PENDIENTE", "status=deferred dsn=4.4.1", null, null, null))));
        web(get("/api/correo/ordenes?senalId=" + senal), solicita, null).andExpect(jsonPath("$[0].entrega").value("DIFERIDO"))
                .andExpect(jsonPath("$[0].entregaConfirmada").value(false));
        // la entrega real llega despues como evento del gateway
        entrega(org, f, cola, Instant.now());
        web(get("/api/correo/ordenes?senalId=" + senal), solicita, null).andExpect(jsonPath("$[0].entregaConfirmada").value(true))
                .andExpect(jsonPath("$[0].entrega").value("ENTREGADO"));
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
        // la expiracion disparada por una persona deja a esa persona como actor (la del barrido y la del gateway, null)
        assertEquals(solicita.u().id(), jdbc.queryForObject("SELECT actor_id FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion = 'CORREO_ORDEN_EXPIRADA'",
                UUID.class, org.id(), retenido));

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

    @Autowired com.incidesec.backend.integraciones.servicio.OrdenCorreoService ordenes;

    private static List<Integer> paralelo(List<java.util.concurrent.Callable<Integer>> tareas) throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(tareas.size());
        var salida = new java.util.concurrent.CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Integer>> fs = new java.util.ArrayList<>();
            for (var t : tareas) fs.add(pool.submit(() -> { salida.await(); return t.call(); }));
            salida.countDown();
            List<Integer> r = new java.util.ArrayList<>();
            for (var f : fs) r.add(f.get(60, java.util.concurrent.TimeUnit.SECONDS));
            return r;
        } finally {
            pool.shutdownNow();
        }
    }

    private int codigo(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private String estado(String orden) {
        return jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, orden);
    }

    @Test
    void concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        Usuario a1 = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        Usuario a2 = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String clave = clave(a1, f);
        Instant t = Instant.now().minusSeconds(300);

        // dos aprobadores a la vez: exactamente uno aprueba, el otro recibe 409; la orden queda APROBADA una sola vez
        UUID s1 = mensaje(org, f, cola(), "RETENER", t);
        String o1 = cuerpo(web(post("/api/correo/senales/" + s1 + "/liberar"), solicita, Map.of("motivo", "m"))).get("id").asString();
        List<Integer> r1 = paralelo(List.of(() -> codigo(web(post("/api/correo/ordenes/" + o1 + "/aprobar"), a1, null)),
                () -> codigo(web(post("/api/correo/ordenes/" + o1 + "/aprobar"), a2, null))));
        assertEquals(List.of(200, 409), r1.stream().sorted().toList());
        assertEquals("APROBADA", estado(o1));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion = 'CORREO_LIBERACION_APROBADA'",
                Integer.class, org.id(), s1));

        // cancelar contra aprobar: nunca 500 y el estado final es coherente con las respuestas
        UUID s2 = mensaje(org, f, cola(), "RETENER", t);
        String o2 = cuerpo(web(post("/api/correo/senales/" + s2 + "/liberar"), solicita, Map.of("motivo", "m"))).get("id").asString();
        List<Integer> r2 = paralelo(List.of(() -> codigo(web(post("/api/correo/ordenes/" + o2 + "/aprobar"), a1, null)),
                () -> codigo(web(post("/api/correo/ordenes/" + o2 + "/cancelar"), solicita, Map.of("motivo", "ya no")))));
        assertEquals(true, r2.stream().noneMatch(c -> c >= 500), r2.toString());
        String fin2 = estado(o2);
        assertEquals(true, fin2.equals("CANCELADA") || fin2.equals("APROBADA"), fin2); // aprobar->cancelar seria CANCELADA con dos 200
        if (fin2.equals("APROBADA")) assertEquals(true, r2.get(1) == 409 || r2.get(1) == 404, "cancelar perdio: " + r2); // cancelar no pudo ganar
        else assertEquals(200, r2.get(1));

        // dos sondeos del gateway a la vez: la orden pasa a EN_PROCESO una sola vez (tomada_at fijo) y ambos reciben la misma orden
        List<Integer> r3 = paralelo(List.of(() -> codigo(gw(get("/api/ingesta/correo/ordenes"), clave, null)),
                () -> codigo(gw(get("/api/ingesta/correo/ordenes"), clave, null))));
        assertEquals(List.of(200, 200), r3);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ordenes_correo WHERE id = ?::uuid AND estado = 'EN_PROCESO' AND tomada_at IS NOT NULL", Integer.class, o1));
        // resultado concurrente: uno gana, el otro (mismo resultado) es idempotente (200); uno distinto seria 409
        String res = "/api/ingesta/correo/ordenes/" + o1 + "/resultado";
        List<Integer> r4 = paralelo(List.of(() -> codigo(gw(post(res), clave, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA"))),
                () -> codigo(gw(post(res), clave, Map.of("estado", "FALLIDA", "codigo", "NO_EN_HOLD")))));
        assertEquals(1, r4.stream().filter(c -> c == 200).count(), r4.toString());
        assertEquals(1, r4.stream().filter(c -> c == 409).count(), r4.toString());
    }

    @Test
    void barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar() throws Exception {
        OrgPrueba org = crearOrg();
        OrgPrueba otra = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_RETENER);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        Usuario ajeno = usuario(otra, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String clave = clave(aprueba, f);
        Instant t = Instant.now().minusSeconds(300);

        UUID s1 = mensaje(org, f, cola(), "RETENER", t);
        String vencida = cuerpo(web(post("/api/correo/senales/" + s1 + "/liberar"), solicita, Map.of("motivo", "m"))).get("id").asString();
        UUID s2 = mensaje(org, f, cola(), "ADVERTIR", t);
        String atascada = cuerpo(web(post("/api/correo/senales/" + s2 + "/retener"), solicita, Map.of("motivo", "m"))).get("id").asString();
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(1)); // EN_PROCESO
        web(get("/api/correo/ordenes?senalId=" + s2), solicita, null).andExpect(jsonPath("$[0].atascada").value(false)); // recien tomada
        web(post("/api/correo/ordenes/" + atascada + "/reconciliar"), aprueba, Map.of("resultado", "FALLIDA", "motivo", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ORDEN_NO_ATASCADA")); // no se reconcilia una orden que el gateway aun puede confirmar
        jdbc.update("UPDATE ordenes_correo SET tomada_at = now() - interval '31 minutes' WHERE id = ?::uuid", atascada);
        jdbc.update("UPDATE ordenes_correo SET solicitada_at = now() - interval '30 hours' WHERE id = ?::uuid", vencida); // despues del sondeo del gateway, que tambien expira

        int[] r = ordenes.barrer(); // el barrido es de todas las organizaciones: puede traer filas de otras pruebas
        assertEquals(true, r[0] >= 1 && r[1] >= 1, java.util.Arrays.toString(r));
        assertEquals("CANCELADA", estado(vencida));
        assertEquals("EXPIRADA", jdbc.queryForObject("SELECT resultado_codigo FROM ordenes_correo WHERE id = ?::uuid", String.class, vencida));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'CORREO_ORDEN_EXPIRADA' AND actor_id IS NULL", Integer.class, org.id()));
        assertEquals("EN_PROCESO", estado(atascada)); // una atascada nunca se cancela sola
        ordenes.barrer();
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'CORREO_ORDEN_ATASCADA'", Integer.class, org.id())); // una sola alerta
        web(get("/api/correo/ordenes?senalId=" + s2), solicita, null).andExpect(jsonPath("$[0].atascada").value(true));

        // reconciliacion: permiso, aislamiento (404), resultado observado, sin segunda vez
        web(post("/api/correo/ordenes/" + atascada + "/reconciliar"), solicita, Map.of("resultado", "FALLIDA", "motivo", "x")).andExpect(status().isForbidden());
        web(post("/api/correo/ordenes/" + atascada + "/reconciliar"), ajeno, Map.of("resultado", "FALLIDA", "motivo", "x")).andExpect(status().isNotFound());
        web(post("/api/correo/ordenes/" + vencida + "/cancelar"), ajeno, Map.of("motivo", "x")).andExpect(status().isNotFound()); // cancelar tambien es 404 entre organizaciones
        web(post("/api/correo/ordenes/" + atascada + "/aprobar"), ajeno, null).andExpect(status().isNotFound());
        web(post("/api/correo/ordenes/" + atascada + "/reconciliar"), aprueba, Map.of("resultado", "OTRA", "motivo", "x")).andExpect(status().isBadRequest());
        web(post("/api/correo/ordenes/" + atascada + "/reconciliar"), aprueba, Map.of("resultado", "EJECUTADA", "motivo", "postqueue -j: ya no esta en hold")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EJECUTADA")).andExpect(jsonPath("$.resultadoCodigo").value("RECONCILIADA_MANUAL")).andExpect(jsonPath("$.atascada").value(false));
        web(post("/api/correo/ordenes/" + atascada + "/reconciliar"), aprueba, Map.of("resultado", "FALLIDA", "motivo", "x")).andExpect(status().isConflict());
        gw(post("/api/ingesta/correo/ordenes/" + atascada + "/resultado"), clave, Map.of("estado", "FALLIDA", "codigo", "NO_EN_COLA")).andExpect(status().isConflict()); // el gateway tardio no pisa lo reconciliado
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'CORREO_ORDEN_RECONCILIADA' AND actor_id = ?::uuid",
                Integer.class, org.id(), aprueba.u().id()));
    }

    @Autowired com.incidesec.backend.integraciones.repositorio.OrdenCorreoRepositorio repoOrdenes;

    @Test
    void lasGuardasDeEstadoDevuelvenCeroFilasCuandoLaOrdenYaCambio() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_RETENER);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String clave = clave(aprueba, f);
        Instant t = Instant.now().minusSeconds(300);
        UUID s1 = mensaje(org, f, cola(), "ADVERTIR", t);
        UUID id = UUID.fromString(cuerpo(web(post("/api/correo/senales/" + s1 + "/retener"), solicita, Map.of("motivo", "m"))).get("id").asString()); // APROBADA
        UUID yo = solicita.u().id();
        assertEquals(0, repoOrdenes.decidir(org.id(), id, "APROBADA", yo, null), "decidir solo desde SOLICITADA");
        assertEquals(0, repoOrdenes.finalizar(org.id(), id, "EJECUTADA", "X"), "finalizar solo desde EN_PROCESO");
        assertEquals(0, repoOrdenes.reconciliar(org.id(), id, "FALLIDA"), "reconciliar solo desde EN_PROCESO");
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(1)); // EN_PROCESO
        assertEquals(0, repoOrdenes.cancelar(org.id(), id), "cancelar no toca EN_PROCESO");
        assertEquals(0, repoOrdenes.decidir(org.id(), id, "RECHAZADA", yo, "x"));
        assertEquals(1, repoOrdenes.finalizar(org.id(), id, "EJECUTADA", "RETENIDA")); // la unica transicion valida desde EN_PROCESO
        assertEquals(0, repoOrdenes.finalizar(org.id(), id, "FALLIDA", "OTRA"), "un resultado ya registrado no se pisa");
        assertEquals(0, repoOrdenes.cancelar(org.id(), id), "cancelar no toca EJECUTADA");
        assertEquals(0, repoOrdenes.reconciliar(org.id(), id, "FALLIDA"));
    }

    @Test
    void estresDeBloqueosTomarExpirarCancelarYAprobarNoDanErrores() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String clave = clave(aprueba, f);
        Instant t = Instant.now().minusSeconds(300);
        for (int i = 0; i < 12; i++) {
            UUID senal = mensaje(org, f, cola(), "RETENER", t);
            String id = cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "m"))).get("id").asString();
            boolean aprobada = i % 2 == 0;
            if (aprobada) { // APROBADA vencida (61 min): el sondeo del gateway, el barrido y la cancelacion se disputan la misma fila
                web(post("/api/correo/ordenes/" + id + "/aprobar"), aprueba, null).andExpect(status().isOk());
                jdbc.update("UPDATE ordenes_correo SET decidida_at = now() - interval '61 minutes' WHERE id = ?::uuid", id);
            } else {
                jdbc.update("UPDATE ordenes_correo SET solicitada_at = now() - interval '25 hours' WHERE id = ?::uuid", id); // SOLICITADA vencida
            }
            List<Integer> r = paralelo(List.of(
                    () -> codigo(gw(get("/api/ingesta/correo/ordenes"), clave, null)),
                    () -> { ordenes.barrer(); return 200; },
                    () -> codigo(web(post("/api/correo/ordenes/" + id + "/cancelar"), solicita, Map.of("motivo", "ya no"))),
                    () -> codigo(web(post("/api/correo/ordenes/" + id + "/aprobar"), aprueba, null))));
            assertEquals(true, r.stream().noneMatch(c -> c >= 500), "iteracion " + i + ": " + r);
            String fin = estado(id);
            assertEquals(true, fin.equals("CANCELADA") || fin.equals("APROBADA") || fin.equals("EN_PROCESO"), "iteracion " + i + ": " + fin);
        }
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
