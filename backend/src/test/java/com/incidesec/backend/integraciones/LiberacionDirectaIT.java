package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
 * Liberacion DIRECTA (V9, aplicada en Incidesec_test) por HTTP: el modo lo elige la organizacion, el permiso CORREO_LIBERAR_DIRECTO lo concede cada rol, y
 * el gateway (simulado con su clave ORDENES) ejecuta la orden una sola vez. Datos SINTETICOS; no hay Postfix real ni se libera ningun mensaje real.
 */
class LiberacionDirectaIT extends IntegracionBase {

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

    /** Lo que informaria el gateway: FILTRADO de una cola con la accion indicada y la puntuacion de Rspamd (null = no informada). */
    private UUID mensaje(OrgPrueba org, UUID fuente, String cola, String puntuacion) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid",
                "d@lab.invalid", "SINTETICO", "FILTRADO", Instant.now().minusSeconds(300), null, null, null, puntuacion == null ? null : new BigDecimal(puntuacion),
                null, "no action", "RETENER", null, null, null, null, null, null))));
        return jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ? AND accion_smtp = 'RETENER'", UUID.class, org.id(), cola);
    }

    private void evento(OrgPrueba org, UUID fuente, String cola, String estadoRelay, Instant t) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, null, "d@lab.invalid",
                null, "ENTREGA", t, null, null, null, null, null, null, "ENTREGADO".equals(estadoRelay) ? "ENTREGAR" : "DIFERIR", "ENTREGADO".equals(estadoRelay) ? 250 : 450,
                estadoRelay, null, null, null, null))));
    }

    private static String cola() {
        return "Q" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    private void modo(Usuario admin, String modo, String tope) throws Exception {
        Object cuerpo = tope != null ? Map.of("modo", modo, "maxPuntuacion", new BigDecimal(tope)) : "DIRECTA".equals(modo) ? Map.of("modo", modo, "sinTope", true) : Map.of("modo", modo);
        web(put("/api/correo/liberacion/politica"), admin, cuerpo)
                .andExpect(status().isOk()).andExpect(jsonPath("$.modo").value(modo));
    }

    @Test
    void adminAutorizadoLiberaDirectoSinSegundaAprobacionYElGatewayLaEjecutaUnaSolaVezSoloEseMensaje() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_POLITICAS_PUBLICAR,
                Permisos.CORREO_LIBERAR_APROBAR, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.FUENTES_GESTIONAR);
        UUID f = fuente(org);
        String clave = clave(admin, f);
        String colaA = cola(), colaB = cola();
        UUID senalA = mensaje(org, f, colaA, "2.05");
        UUID senalB = mensaje(org, f, colaB, "2.05");

        // D-F8-PERM-04: sin tocar el modo global (DOBLE por defecto), el permiso CORREO_LIBERAR_DIRECTO basta para liberar directo
        web(get("/api/correo/liberacion/politica"), admin, null).andExpect(jsonPath("$.modo").value("DOBLE"));
        web(get("/api/correo/retenidos"), admin, null).andExpect(jsonPath("$[0].liberacionDirecta").value(true));
        // delegar: pide la liberacion a OTRA persona aunque pudiera liberar directo (solicitud y orden existentes, sin segunda tabla)
        String doble = cuerpo(web(post("/api/correo/senales/" + senalB + "/liberar"), admin, Map.of("motivo", "delego la liberacion", "delegar", true)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("SOLICITADA")).andExpect(jsonPath("$.aprobacion").value("DOBLE"))).get("id").asString();
        web(post("/api/correo/ordenes/" + doble + "/aprobar"), admin, null).andExpect(status().isConflict()); // nadie se autoaprueba lo que pidio
        web(post("/api/correo/ordenes/" + doble + "/cancelar"), admin, Map.of("motivo", "solo era la prueba")).andExpect(status().isOk());
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(0));
        // quien solo puede liberar directo (sin permiso de solicitar) no puede delegar
        Usuario soloDirecto = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO);
        web(post("/api/correo/senales/" + senalB + "/liberar"), soloDirecto, Map.of("motivo", "intento delegar", "delegar", true)).andExpect(status().isForbidden());

        // la organizacion elige DIRECTA (queda auditado)
        modo(admin, "DIRECTA", null);
        web(get("/api/correo/retenidos"), admin, null).andExpect(jsonPath("$[0].liberacionDirecta").value(true));

        // un clic: la orden nace aprobada, decidida por la misma persona, sin segunda aprobacion
        JsonNode o = cuerpo(web(post("/api/correo/senales/" + senalA + "/liberar"), admin, Map.of("motivo", "Falso positivo confirmado")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("APROBADA")).andExpect(jsonPath("$.aprobacion").value("DIRECTA")).andExpect(jsonPath("$.gatewayRetrasado").value(false)));
        String orden = o.get("id").asString();
        assertEquals(admin.u().id().toString(), o.get("solicitadaPor").asString());
        assertEquals(admin.u().id().toString(), o.get("decididaPor").asString());
        web(post("/api/correo/senales/" + senalA + "/liberar"), admin, Map.of("motivo", "otra vez")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ORDEN_EN_CURSO"));

        // el gateway recibe EXACTAMENTE esa orden: la cola A y nada de la cola B (que sigue retenida y sin orden)
        JsonNode pend = cuerpo(gw(get("/api/ingesta/correo/ordenes"), clave, null)).get("ordenes");
        assertEquals(1, pend.size());
        assertEquals(orden, pend.get(0).get("id").asString());
        assertEquals(colaA, pend.get(0).get("smtpQueueId").asString());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ordenes_correo WHERE organizacion_id = ? AND smtp_queue_id = ? AND estado IN ('APROBADA', 'EN_PROCESO', 'EJECUTADA')",
                Integer.class, org.id(), colaB));

        // ejecucion: se cierra una vez; el resultado repetido es idempotente y uno distinto, 409; tampoco se vuelve a entregar al gateway
        String res = "/api/ingesta/correo/ordenes/" + orden + "/resultado";
        gw(post(res), clave, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EJECUTADA"))
                .andExpect(jsonPath("$.entregaConfirmada").value(false)).andExpect(jsonPath("$.aprobacion").value("DIRECTA"));
        gw(post(res), clave, Map.of("estado", "EJECUTADA", "codigo", "LIBERADA")).andExpect(status().isOk());
        gw(post(res), clave, Map.of("estado", "FALLIDA", "codigo", "NO_EN_HOLD")).andExpect(status().isConflict());
        gw(get("/api/ingesta/correo/ordenes"), clave, null).andExpect(jsonPath("$.ordenes.length()").value(0));
        web(post("/api/correo/senales/" + senalA + "/liberar"), admin, Map.of("motivo", "de nuevo")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("YA_LIBERADO"));

        // la interfaz refleja lo que Postfix informa: liberar de HOLD no es entregar; luego diferido; luego entregado
        web(get("/api/correo/ordenes?senalId=" + senalA), admin, null).andExpect(jsonPath("$[0].entrega").doesNotExist());
        evento(org, f, colaA, "PENDIENTE", Instant.now().minusSeconds(5));
        web(get("/api/correo/ordenes?senalId=" + senalA), admin, null).andExpect(jsonPath("$[0].entrega").value("DIFERIDO")).andExpect(jsonPath("$[0].entregaConfirmada").value(false));
        evento(org, f, colaA, "ENTREGADO", Instant.now());
        web(get("/api/correo/ordenes?senalId=" + senalA), admin, null).andExpect(jsonPath("$[0].entrega").value("ENTREGADO")).andExpect(jsonPath("$[0].entregaConfirmada").value(true));

        // trazabilidad: quien (actor) y cuando; ninguna «aprobacion» inventada de otra persona
        assertEquals(List.of("CORREO_LIBERACION_DIRECTA", "CORREO_ORDEN_EJECUTADA"), jdbc.queryForList(
                "SELECT accion FROM eventos_auditoria WHERE organizacion_id = ? AND entidad = 'senal' AND entidad_id = ? ORDER BY creado_at, id", String.class, org.id(), senalA));
        assertEquals(admin.u().id(), jdbc.queryForObject("SELECT actor_id FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'CORREO_LIBERACION_DIRECTA'", UUID.class, org.id()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'CORREO_LIBERACION_POLITICA_CAMBIADA' AND actor_id = ?",
                Integer.class, org.id(), admin.u().id()));
    }

    @Test
    void sinElPermisoOSinLaPoliticaNoHayLiberacionDirectaYLaOrganizacionAjenaNoSeToca() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_POLITICAS_PUBLICAR);
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR);
        Usuario lector = usuario(org, Permisos.SENALES_LEER);
        Usuario sinPoliticas = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        UUID senal = mensaje(org, f, cola(), "2.05");
        modo(admin, "DIRECTA", null);

        // sin ningun permiso de liberar: 403 aunque la politica sea DIRECTA; el permiso de aprobar tampoco libera directo
        web(post("/api/correo/senales/" + senal + "/liberar"), lector, Map.of("motivo", "x")).andExpect(status().isForbidden());
        web(post("/api/correo/senales/" + senal + "/liberar"), aprueba, Map.of("motivo", "x")).andExpect(status().isForbidden());
        // quien solo puede PEDIR sigue necesitando a otra persona aunque la organizacion sea DIRECTA
        String pedida = cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "pido la liberacion")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("SOLICITADA")).andExpect(jsonPath("$.aprobacion").value("DOBLE"))).get("id").asString();
        web(post("/api/correo/ordenes/" + pedida + "/aprobar"), solicita, null).andExpect(status().isForbidden()); // sin permiso de aprobar
        web(post("/api/correo/ordenes/" + pedida + "/aprobar"), sinPoliticas, null).andExpect(status().isOk()).andExpect(jsonPath("$.aprobacion").value("DOBLE"));
        // cambiar el modo exige su propio permiso (el de liberar directo no basta, ni el de aprobar)
        web(put("/api/correo/liberacion/politica"), aprueba, Map.of("modo", "DOBLE")).andExpect(status().isForbidden());
        web(put("/api/correo/liberacion/politica"), lector, Map.of("modo", "DIRECTA")).andExpect(status().isForbidden());
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "AUTOMATICA")).andExpect(status().isBadRequest());

        // otra organizacion: no ve ni libera mensajes ajenos (404), aunque tenga el permiso; y su politica es la suya (DOBLE por defecto)
        OrgPrueba otra = crearOrg();
        Usuario ajeno = usuario(otra, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_POLITICAS_PUBLICAR);
        web(get("/api/correo/liberacion/politica"), ajeno, null).andExpect(jsonPath("$.modo").value("DOBLE"));
        UUID otraSenal = mensaje(org, f, cola(), "2.05");
        web(post("/api/correo/senales/" + otraSenal + "/liberar"), ajeno, Map.of("motivo", "intento ajeno")).andExpect(status().isNotFound());
        web(post("/api/correo/ordenes/" + pedida + "/cancelar"), ajeno, Map.of("motivo", "intento ajeno")).andExpect(status().isNotFound());
        modo(ajeno, "DIRECTA", null);
        web(post("/api/correo/senales/" + otraSenal + "/liberar"), ajeno, Map.of("motivo", "intento ajeno")).andExpect(status().isNotFound());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ordenes_correo WHERE senal_id = ?", Integer.class, otraSenal)); // ni en la organizacion ajena ni en la dueña de la senal
        assertEquals("DIRECTA", cuerpo(web(get("/api/correo/liberacion/politica"), admin, null)).get("modo").asString());
        // volver a DOBLE devuelve el control por defecto
        modo(admin, "DOBLE", null);
        web(get("/api/correo/retenidos"), admin, null).andExpect(jsonPath("$[0].liberacionDirecta").value(true)); // el permiso basta (D-F8-PERM-04)
        web(get("/api/correo/retenidos"), solicita, null).andExpect(jsonPath("$[0].liberacionDirecta").value(false)); // quien solo puede pedir, no
    }

    @Test
    void elTopeDePuntuacionMantieneLaDobleAprobacionDeLoMasRiesgosoYFallaCerradoSinPuntuacion() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_POLITICAS_PUBLICAR);
        UUID f = fuente(org);
        UUID bajo = mensaje(org, f, cola(), "2.05");
        UUID alto = mensaje(org, f, cola(), "12.50");
        UUID sinPuntaje = mensaje(org, f, cola(), null);
        modo(admin, "DIRECTA", "5.00");
        web(post("/api/correo/senales/" + bajo + "/liberar"), admin, Map.of("motivo", "bajo el tope")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("APROBADA")).andExpect(jsonPath("$.aprobacion").value("DIRECTA"));
        // por encima del tope (alto riesgo) y sin puntaje conocido: se exige la aprobacion de otra persona
        web(post("/api/correo/senales/" + alto + "/liberar"), admin, Map.of("motivo", "sobre el tope")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("SOLICITADA")).andExpect(jsonPath("$.aprobacion").value("DOBLE"));
        web(post("/api/correo/senales/" + sinPuntaje + "/liberar"), admin, Map.of("motivo", "sin puntaje")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("SOLICITADA"));
        // el indicador de la lista habla solo del puntaje: bajo el tope si, sobre el tope o sin puntaje no
        for (JsonNode r : cuerpo(web(get("/api/correo/retenidos"), admin, null))) {
            assertEquals(r.get("senalId").asString().equals(bajo.toString()), r.get("liberacionDirecta").asBoolean());
        }
    }

    @Test
    void laBaseSoloAdmiteLaMismaPersonaCuandoLaFilaDeclaraDirectaYNuncaLaDejaSolicitada() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario a = usuario(org, Permisos.SENALES_LEER);
        Usuario b = usuario(org, Permisos.SENALES_LEER);
        UUID f = fuente(org);
        UUID senal = mensaje(org, f, cola(), "2.05");
        String cola = jdbc.queryForObject("SELECT smtp_queue_id FROM senales_correo WHERE senal_id = ?", String.class, senal);
        String insertar = "INSERT INTO ordenes_correo (organizacion_id, fuente_id, senal_id, tipo, smtp_queue_id, destinatario, estado, motivo, solicitada_por, decidida_por, decidida_at, aprobacion) "
                + "VALUES (?, ?, ?, 'LIBERAR', ?, 'd@lab.invalid', ?, 'x', ?, ?, ?, ?)";
        java.sql.Timestamp ahora = java.sql.Timestamp.from(Instant.now());
        // DOBLE con la misma persona: rechazado (cuatro ojos intactos)
        assertThrows(DataAccessException.class, () -> jdbc.update(insertar, org.id(), f, senal, cola, "APROBADA", a.u().id(), a.u().id(), ahora, "DOBLE"));
        // DIRECTA con personas distintas, o sin fecha de decision, o ya no «aprobada de una vez»: rechazado
        assertThrows(DataAccessException.class, () -> jdbc.update(insertar, org.id(), f, senal, cola, "APROBADA", a.u().id(), b.u().id(), ahora, "DIRECTA"));
        assertThrows(DataAccessException.class, () -> jdbc.update(insertar, org.id(), f, senal, cola, "APROBADA", a.u().id(), a.u().id(), null, "DIRECTA"));
        assertThrows(DataAccessException.class, () -> jdbc.update(insertar, org.id(), f, senal, cola, "SOLICITADA", a.u().id(), null, null, "DIRECTA"));
        // valor desconocido
        assertThrows(DataAccessException.class, () -> jdbc.update(insertar, org.id(), f, senal, cola, "APROBADA", a.u().id(), a.u().id(), ahora, "AUTOMATICA"));
        // DIRECTA correcta
        assertEquals(1, jdbc.update(insertar, org.id(), f, senal, cola, "APROBADA", a.u().id(), a.u().id(), ahora, "DIRECTA"));
        // sin ningun permiso de liberar no se crea orden alguna
        UUID otra = mensaje(org, f, cola(), "2.05");
        web(post("/api/correo/senales/" + otra + "/liberar"), a, Map.of("motivo", "x")).andExpect(status().isForbidden());
    }

    @Test
    void siElGatewayNoTomaLaOrdenSeMarcaRetrasadaYNoSeFingeLiberacion() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_POLITICAS_PUBLICAR);
        UUID f = fuente(org);
        UUID senal = mensaje(org, f, cola(), "2.05");
        modo(admin, "DIRECTA", null);
        String orden = cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), admin, Map.of("motivo", "gateway apagado"))).get("id").asString();
        jdbc.update("UPDATE ordenes_correo SET decidida_at = now() - interval '5 minutes', solicitada_at = now() - interval '5 minutes' WHERE id = ?::uuid", orden);
        // nadie la tomo: sigue APROBADA (no ejecutada), sin entrega, y la interfaz puede decir que NO se completo todavia
        web(get("/api/correo/ordenes?senalId=" + senal), admin, null).andExpect(jsonPath("$[0].estado").value("APROBADA")).andExpect(jsonPath("$[0].gatewayRetrasado").value(true))
                .andExpect(jsonPath("$[0].entregaConfirmada").value(false)).andExpect(jsonPath("$[0].tomadaAt").doesNotExist());
        // pasada la ventana (60 min) la orden vieja se cancela y NO se ejecuta nunca de forma tardia
        jdbc.update("UPDATE ordenes_correo SET decidida_at = now() - interval '2 hours', solicitada_at = now() - interval '2 hours' WHERE id = ?::uuid", orden);
        web(post("/api/correo/senales/" + senal + "/liberar"), admin, Map.of("motivo", "reintento")).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("APROBADA"));
        assertEquals("EXPIRADA", jdbc.queryForObject("SELECT resultado_codigo FROM ordenes_correo WHERE id = ?::uuid", String.class, orden));
        assertEquals("CANCELADA", jdbc.queryForObject("SELECT estado FROM ordenes_correo WHERE id = ?::uuid", String.class, orden)); // jamas se ejecuto
    }

    /** Evento de Rspamd (propuesta, sin accion SMTP) de una cola, con puntuacion. */
    private void rspamd(OrgPrueba org, UUID fuente, String cola, String puntuacion, Instant t) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid",
                "d@lab.invalid", "SINTETICO", "FILTRADO", t, null, null, null, new BigDecimal(puntuacion), null, "quarantine", null, null, null, null, null, null, null))));
    }

    @Test
    void elTopeNoSeBorraEnSilencioYElPutValidaSusLimites() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_POLITICAS_PUBLICAR);
        modo(admin, "DIRECTA", "5.00");
        // sin decidir el tope en DIRECTA: 400 (jamas «sin tope» por omision); contradiccion: 400; fuera de rango: 400
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "DIRECTA")).andExpect(status().isBadRequest());
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "DIRECTA", "sinTope", true, "maxPuntuacion", 5)).andExpect(status().isBadRequest());
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "DIRECTA", "maxPuntuacion", -1)).andExpect(status().isBadRequest());
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "DIRECTA", "maxPuntuacion", 12345)).andExpect(status().isBadRequest());
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "DIRECTA", "maxPuntuacion", 1.234)).andExpect(status().isBadRequest());
        web(get("/api/correo/liberacion/politica"), admin, null).andExpect(jsonPath("$.modo").value("DIRECTA")).andExpect(jsonPath("$.maxPuntuacion").value(5.0));
        // volver a DOBLE sin tope en el cuerpo conserva el que habia
        web(put("/api/correo/liberacion/politica"), admin, Map.of("modo", "DOBLE")).andExpect(status().isOk()).andExpect(jsonPath("$.maxPuntuacion").value(5.0));
        web(get("/api/correo/liberacion/politica"), admin, null).andExpect(jsonPath("$.modo").value("DOBLE")).andExpect(jsonPath("$.maxPuntuacion").value(5.0));
    }

    @Test
    void laPuntuacionDeUnaColaReutilizadaNoSirveParaElTopeYLaAuditoriaDejaLaEvidenciaUsada() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_POLITICAS_PUBLICAR);
        UUID f = fuente(org);
        modo(admin, "DIRECTA", "5.00");
        // Postfix reutiliza la cola: un evento de Rspamd de hace 5 h (puntaje bajo) NO vale para la retencion nueva sin puntaje -> falla cerrado (DOBLE)
        String reutilizada = cola();
        rspamd(org, f, reutilizada, "1.00", Instant.now().minusSeconds(5 * 3600));
        UUID nueva = mensaje(org, f, reutilizada, null);
        web(post("/api/correo/senales/" + nueva + "/liberar"), admin, Map.of("motivo", "cola reutilizada")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("SOLICITADA")).andExpect(jsonPath("$.aprobacion").value("DOBLE"));
        web(get("/api/correo/retenidos"), admin, null).andExpect(jsonPath("$[?(@.senalId=='" + nueva + "')].liberacionDirecta").value(false)); // la lista usa la misma regla
        // el evento de Rspamd del MISMO mensaje (segundos antes de la retencion) si vale
        String propia = cola();
        rspamd(org, f, propia, "1.00", Instant.now().minusSeconds(310));
        UUID senal = mensaje(org, f, propia, null);
        web(get("/api/correo/retenidos"), admin, null).andExpect(jsonPath("$[?(@.senalId=='" + senal + "')].liberacionDirecta").value(true));
        web(post("/api/correo/senales/" + senal + "/liberar"), admin, Map.of("motivo", "evento propio")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("APROBADA")).andExpect(jsonPath("$.aprobacion").value("DIRECTA"));
        // auditoria: politica, tope, puntuacion usada y cola
        JsonNode d = JSON.readTree(jdbc.queryForObject("SELECT despues::text FROM eventos_auditoria WHERE organizacion_id = ? AND entidad_id = ? AND accion = 'CORREO_LIBERACION_DIRECTA'",
                String.class, org.id(), senal));
        assertEquals("DIRECTA", d.get("politica").asString());
        assertEquals("5.00", d.get("tope").asString());
        assertEquals(0, new BigDecimal(d.get("puntuacion").asString()).compareTo(new BigDecimal("1.00"))); // la columna guarda 3 decimales
        assertEquals(propia, d.get("cola").asString());
    }

    @Test
    void laEvidenciaDeComoSeAutorizoNoSeReescribePorUpdate() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        Usuario aprueba = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        UUID senal = mensaje(org, f, cola(), "2.05");
        String orden = cuerpo(web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "doble"))).get("id").asString();
        web(post("/api/correo/ordenes/" + orden + "/aprobar"), aprueba, null).andExpect(status().isOk()); // decidir sigue funcionando (decidida_por pasa de NULL a un valor)
        // convertir una DOBLE aprobada por otra persona en DIRECTA de una sola persona, o cambiar solicitante/decisor: rechazado por la base
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE ordenes_correo SET aprobacion = 'DIRECTA', decidida_por = solicitada_por WHERE id = ?::uuid", orden));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE ordenes_correo SET aprobacion = 'DIRECTA' WHERE id = ?::uuid", orden));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE ordenes_correo SET decidida_por = ? WHERE id = ?::uuid", solicita.u().id(), orden));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE ordenes_correo SET solicitada_por = ? WHERE id = ?::uuid", aprueba.u().id(), orden));
        assertEquals("DOBLE", jdbc.queryForObject("SELECT aprobacion FROM ordenes_correo WHERE id = ?::uuid", String.class, orden));
    }
}
