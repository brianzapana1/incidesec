package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.AdjuntoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.SimboloRspamd;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.IngestaResponse;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * C3 a nivel de SERVICIO contra Incidesec_test, con eventos SINTETICOS (no provienen de un Postfix/Rspamd real).
 * No cubre HTTP ni la autenticacion del colector (pendiente de la migracion de credenciales).
 */
class CorreoIngestaIT extends IntegracionBase {

    @Autowired CorreoIngestaService correo;
    @Autowired FuenteRepositorio fuentes;

    private record Fuente(OrgPrueba org, UUID id, String clave, ContextoFuente ctx) {
    }

    private Fuente fuente(OrgPrueba org, String tipo) {
        String clave = "gw-" + aleatorio();
        UUID id = tx(() -> {
            UUID f = fuentes.insertar(org.id(), tipo, clave, "Fuente IT", "PUSH", null, "{}", "vault:it/ref", null);
            fuentes.fijarActiva(org.id(), f, true);
            return f;
        });
        return new Fuente(org, id, clave, new ContextoFuente(org.id(), id));
    }

    private static EventoCorreo rechazado(String cola, String dest) {
        return new EventoCorreo(cola, null, "<sintetico@lab.invalid>", "malo@lab.invalid", dest, "SINTETICO asunto", "FILTRADO",
                Instant.now().minusSeconds(60), "FAIL", "NONE", "FAIL", new BigDecimal("15.2"),
                List.of(new SimboloRspamd("R_SPF_FAIL", new BigDecimal("1.0")), new SimboloRspamd("DMARC_POLICY_REJECT", null)), "reject", "RECHAZAR", 550,
                null, "rechazado por politica sintetica", "log:sintetico", 80, null);
    }

    private static LoteCorreoRequest lote(String idem, EventoCorreo... e) {
        return new LoteCorreoRequest(idem, List.of(e));
    }

    private Map<String, Object> ext(Fuente f, String cola) {
        return jdbc.queryForMap("SELECT sc.* FROM senales_correo sc WHERE sc.organizacion_id = ? AND sc.smtp_queue_id = ?", f.org().id(), cola);
    }

    @Test
    void registraSenalConExtensionDistinguiendoPropuestaYAccionEjecutada() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        IngestaResponse r = correo.ingerir(f.ctx(), lote(null, rechazado(cola, "dest@lab.invalid")));
        assertEquals("COMPLETADA", r.estado());
        Map<String, Object> x = ext(f, cola);
        assertEquals("reject", x.get("accion_rspamd")); // lo que propuso Rspamd
        assertEquals("RECHAZAR", x.get("accion_smtp")); // lo que ejecuto el servidor
        assertEquals(550, ((Number) x.get("codigo_respuesta_smtp")).intValue());
        assertEquals("NO_APLICA", x.get("estado_relay")); // un rechazo no se reenvia
        assertEquals("FAIL", x.get("resultado_spf"));
        assertEquals("NONE", x.get("resultado_dkim"));
        assertEquals("FAIL", x.get("resultado_dmarc"));
        assertEquals(0, new BigDecimal("15.2").compareTo((BigDecimal) x.get("puntuacion_rspamd")));
        assertEquals(f.id(), x.get("fuente_id"));
        var s = jdbc.queryForMap("SELECT fuente_tipo, fuente_clave, estado, severidad_tecnica, payload_original::text AS p FROM senales WHERE organizacion_id = ? AND id = ?",
                f.org().id(), x.get("senal_id"));
        assertEquals("CORREO", s.get("fuente_tipo"));
        assertEquals(f.clave(), s.get("fuente_clave"));
        assertEquals("PENDIENTE", s.get("estado")); // una senal de correo no es un incidente
        assertEquals(80, ((Number) s.get("severidad_tecnica")).intValue());
        assertFalse(((String) s.get("p")).contains("lab.invalid")); // el resumen tecnico no duplica direcciones
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, f.org().id()));
        assertEquals(2, jdbc.queryForObject("SELECT jsonb_array_length(simbolos_rspamd) FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?",
                Integer.class, f.org().id(), cola));
    }

    @Test
    void sinAccionSmtpInformadaQuedaDesconocidaYNoSeInventaLaEntrega() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        EventoCorreo e = new EventoCorreo(cola, null, null, null, "d@lab.invalid", null, "FILTRADO", Instant.now().minusSeconds(5), null, null, null,
                new BigDecimal("2"), null, "no action", null, null, null, null, null, null, null);
        correo.ingerir(f.ctx(), lote(null, e));
        Map<String, Object> x = ext(f, cola);
        assertEquals("DESCONOCIDA", x.get("accion_smtp"));
        assertEquals("NO_APLICA", x.get("estado_relay"));
        assertEquals("no action", x.get("accion_rspamd"));
        assertEquals(null, x.get("message_id")); // no se inventan datos que el gateway no envio
        assertEquals(null, x.get("asunto"));
    }

    @Test
    void deduplicaPorColaDestinatarioFaseYHoraPeroNoFusionaDestinatariosDistintos() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        Instant t = Instant.now().minusSeconds(300);
        EventoCorreo a = conFecha(rechazado(cola, "uno@lab.invalid"), t);
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, a)).registrados());
        IngestaResponse repetido = correo.ingerir(f.ctx(), lote(null, a));
        assertEquals(0, repetido.registrados());
        assertEquals(1, repetido.duplicados());
        // misma cola, otro destinatario: otra senal (un mensaje con varios destinatarios no es un duplicado)
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, conFecha(rechazado(cola, "dos@lab.invalid"), t))).registrados());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?", Integer.class, f.org().id(), cola));
        // la extension no se duplica ni se sobrescribe en el reenvio
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_clave = ?", Integer.class, f.org().id(), f.clave()));
    }

    private static EventoCorreo conFecha(EventoCorreo e, Instant t) {
        return new EventoCorreo(e.smtpQueueId(), e.smtpSesionId(), e.messageId(), e.remitente(), e.destinatario(), e.asunto(), e.fase(), t,
                e.resultadoSpf(), e.resultadoDkim(), e.resultadoDmarc(), e.puntuacionRspamd(), e.simbolosRspamd(), e.accionRspamd(), e.accionSmtp(),
                e.codigoRespuestaSmtp(), e.estadoRelay(), e.motivoTecnico(), e.referenciaLog(), e.severidadTecnica(), e.adjuntos());
    }

    @Test
    void laMismaColaEnOtraInstanciaOOrganizacionEsOtraSenal() {
        OrgPrueba o1 = crearOrg();
        Fuente a = fuente(o1, "CORREO");
        Fuente b = fuente(o1, "CORREO"); // otro gateway de la misma organizacion
        Fuente c = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        Instant t = Instant.now().minusSeconds(100);
        for (Fuente f : List.of(a, b, c)) assertEquals(1, correo.ingerir(f.ctx(), lote(null, conFecha(rechazado(cola, "d@lab.invalid"), t))).registrados());
    }

    @Test
    void guardaAdjuntosSoloComoMetadatos() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        EventoCorreo base = rechazado(cola, "d@lab.invalid");
        EventoCorreo e = new EventoCorreo(base.smtpQueueId(), null, null, null, base.destinatario(), null, "FILTRADO", base.fechaEvento(), null, null, null,
                null, null, null, "RETENER", null, "NO_APLICA", null, null, null,
                List.of(new AdjuntoCorreo("factura final.exe", "application/octet-stream", 1234L, "B".repeat(64))));
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, e)).registrados());
        var a = jdbc.queryForMap("SELECT a.* FROM adjuntos_correo a JOIN senales_correo c ON c.senal_id = a.senal_id AND c.organizacion_id = a.organizacion_id WHERE c.smtp_queue_id = ? AND a.organizacion_id = ?",
                cola, f.org().id());
        assertEquals("factura final.exe", a.get("nombre_original"));
        assertEquals("factura_final.exe", a.get("nombre_normalizado"));
        assertEquals("b".repeat(64), ((String) a.get("sha256")).trim());
        assertEquals(null, a.get("ruta_privada")); // C3 no conserva contenido
        assertEquals("RETENER", ext(f, cola).get("accion_smtp"));
    }

    @Test
    void ingestaParcialConRechazosPorIncoherenciaConCodigosFijos() {
        Fuente f = fuente(crearOrg(), "CORREO");
        EventoCorreo bueno = rechazado("SINT" + aleatorio(), "d@lab.invalid");
        EventoCorreo incoherente = new EventoCorreo("SINT" + aleatorio(), null, null, null, "d@lab.invalid", null, "FILTRADO", Instant.now().minusSeconds(9),
                null, null, null, null, null, null, "RECHAZAR", 550, "ENTREGADO", null, null, null, null);
        EventoCorreo sinId = new EventoCorreo(null, null, null, null, "d@lab.invalid", null, "FILTRADO", Instant.now().minusSeconds(9),
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        IngestaResponse r = correo.ingerir(f.ctx(), lote(null, bueno, incoherente, sinId));
        assertEquals("PARCIAL", r.estado());
        assertEquals(1, r.registrados());
        assertEquals("RELAY_INCONSISTENTE", r.resultados().get(1).motivo());
        assertEquals("SIN_IDENTIFICADOR", r.resultados().get(2).motivo());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM senales WHERE organizacion_id = ? AND fuente_clave = ?", Integer.class, f.org().id(), f.clave()));
    }

    private static EventoCorreo entrega(String cola, String dest, Instant t) {
        return new EventoCorreo(cola, null, null, null, dest, null, "ENTREGA", t, null, null, null, null, null, null, "ENTREGAR", 250, "ENTREGADO",
                null, null, null, null);
    }

    private static EventoCorreo filtrado(String cola, String dest, Instant t, String accion, Integer codigo) {
        return new EventoCorreo(cola, null, null, null, dest, null, "FILTRADO", t, null, null, null, null, null, null, accion, codigo, null,
                null, null, null, null);
    }

    @Test
    void mismaIdentidadConContenidoDistintoEsConflictoYNoSobrescribeLaSenalOriginal() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        Instant t = Instant.now().minusSeconds(200);
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, filtrado(cola, "d@lab.invalid", t, "RECHAZAR", 550))).registrados());
        // un emisor intenta ocultar el rechazo enviando antes/despues un ADVERTIR con la misma identidad exacta
        IngestaResponse r = correo.ingerir(f.ctx(), lote(null, filtrado(cola, "d@lab.invalid", t, "ADVERTIR", 250)));
        assertEquals("CONFLICTO_IDENTIDAD", r.resultados().get(0).motivo());
        assertEquals(0, r.registrados());
        assertEquals(1, r.fallidos());
        assertEquals("RECHAZAR", ext(f, cola).get("accion_smtp")); // la senal original queda intacta
        // el reenvio identico sigue siendo un duplicado normal
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, filtrado(cola, "d@lab.invalid", t, "RECHAZAR", 550))).duplicados());
    }

    @Test
    void laEntregaExigeUnFiltradoPrevioYNoContradiceRechazosNiDescartes() {
        Fuente f = fuente(crearOrg(), "CORREO");
        Instant t = Instant.now().minusSeconds(500);
        String sin = "SINT" + aleatorio();
        assertEquals("SIN_FILTRADO_PREVIO", correo.ingerir(f.ctx(), lote(null, entrega(sin, "d@lab.invalid", t))).resultados().get(0).motivo());
        for (String accion : new String[] {"RECHAZAR", "DESCARTAR"}) {
            String cola = "SINT" + aleatorio();
            correo.ingerir(f.ctx(), lote(null, filtrado(cola, "d@lab.invalid", t, accion, accion.equals("RECHAZAR") ? 550 : 250)));
            assertEquals("CONTRADICE_FILTRADO", correo.ingerir(f.ctx(), lote(null, entrega(cola, "d@lab.invalid", t.plusSeconds(60)))).resultados().get(0).motivo(), accion);
        }
        // aceptado: entrega tras un FILTRADO que acepto el mensaje (incluso en el mismo lote), y tras RETENER (liberacion de cuarentena)
        String ok = "SINT" + aleatorio();
        IngestaResponse r = correo.ingerir(f.ctx(), lote(null, filtrado(ok, "d@lab.invalid", t, "ADVERTIR", 250), entrega(ok, "d@lab.invalid", t.plusSeconds(60))));
        assertEquals(2, r.registrados());
        String ret = "SINT" + aleatorio();
        correo.ingerir(f.ctx(), lote(null, filtrado(ret, "d@lab.invalid", t, "RETENER", 250)));
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, entrega(ret, "d@lab.invalid", t.plusSeconds(3600)))).registrados());
        // otro destinatario de la misma cola no hereda el FILTRADO del primero
        assertEquals("SIN_FILTRADO_PREVIO", correo.ingerir(f.ctx(), lote(null, entrega(ok, "otro@lab.invalid", t.plusSeconds(60)))).resultados().get(0).motivo());
        // el FILTRADO de otra fuente (otro gateway) tampoco cuenta
        Fuente g = fuente(f.org(), "CORREO");
        assertEquals("SIN_FILTRADO_PREVIO", correo.ingerir(g.ctx(), lote(null, entrega(ok, "d@lab.invalid", t.plusSeconds(60)))).resultados().get(0).motivo());
    }

    @Test
    void laPropuestaDeRspamdYLaAccionEfectivaDelMismoSegundoSonDosEventosEnCualquierOrden() {
        Fuente f = fuente(crearOrg(), "CORREO");
        Instant t = Instant.now().minusSeconds(400);
        for (boolean propuestaPrimero : new boolean[] {true, false}) {
            String cola = "SINT" + aleatorio();
            // SMTP-04 del laboratorio: Rspamd propuso "no action" y Postfix retuvo (HOLD) en el mismo segundo
            EventoCorreo propuesta = new EventoCorreo(cola, null, null, null, "d@lab.invalid", null, "FILTRADO", t, null, null, null,
                    new BigDecimal("2.05"), null, "no action", null, null, null, null, null, null, null);
            EventoCorreo efectiva = filtrado(cola, "d@lab.invalid", t, "RETENER", null);
            IngestaResponse r = correo.ingerir(f.ctx(), propuestaPrimero ? lote(null, propuesta, efectiva) : lote(null, efectiva, propuesta));
            assertEquals(2, r.registrados());
            assertEquals(2, correo.ingerir(f.ctx(), lote(null, propuesta, efectiva)).duplicados()); // reintento: ninguno se duplica
            assertEquals(List.of("DESCONOCIDA", "RETENER"), jdbc.queryForList(
                    "SELECT accion_smtp FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ? ORDER BY accion_smtp", String.class, f.org().id(), cola));
        }
    }

    @Test
    void unaColaReutilizadaNoHeredaElRechazoDeUnMensajeAntiguo() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String cola = "SINT" + aleatorio();
        Instant t = Instant.now().minusSeconds(600);
        correo.ingerir(f.ctx(), lote(null, filtrado(cola, "d@lab.invalid", t.minusSeconds(10 * 86400), "RECHAZAR", 550)));
        correo.ingerir(f.ctx(), lote(null, filtrado(cola, "d@lab.invalid", t, "ADVERTIR", 250)));
        assertEquals(1, correo.ingerir(f.ctx(), lote(null, entrega(cola, "d@lab.invalid", t.plusSeconds(30)))).registrados());
    }

    @Test
    void soloAceptaFuentesDeTipoCorreoActivasDeLaOrganizacion() {
        OrgPrueba o = crearOrg();
        Fuente api = fuente(o, "API");
        Fuente waz = fuente(o, "WAZUH");
        Fuente ajena = fuente(crearOrg(), "CORREO");
        for (ContextoFuente c : List.of(api.ctx(), waz.ctx(), new ContextoFuente(o.id(), ajena.id()), new ContextoFuente(o.id(), UUID.randomUUID()))) {
            ApiException e = assertThrows(ApiException.class, () -> correo.ingerir(c, lote(null, rechazado("SINT" + aleatorio(), "d@lab.invalid"))));
            assertEquals("FUENTE_NO_AUTORIZADA", e.getCodigo());
        }
        Fuente inactiva = fuente(o, "CORREO");
        tx(() -> { fuentes.fijarActiva(o.id(), inactiva.id(), false); return null; });
        assertEquals("FUENTE_NO_AUTORIZADA", assertThrows(ApiException.class, () -> correo.ingerir(inactiva.ctx(), lote(null, rechazado("SINT" + aleatorio(), "d@lab.invalid")))).getCodigo());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM senales_correo WHERE organizacion_id = ?", Integer.class, o.id()));
    }

    @Test
    void reintentoDelLoteConLaMismaClaveNoReprocesa() {
        Fuente f = fuente(crearOrg(), "CORREO");
        String idem = "lote-" + aleatorio();
        IngestaResponse a = correo.ingerir(f.ctx(), lote(idem, rechazado("SINT" + aleatorio(), "d@lab.invalid")));
        IngestaResponse b = correo.ingerir(f.ctx(), lote(idem, rechazado("SINT" + aleatorio(), "d@lab.invalid")));
        assertTrue(b.repetida());
        assertEquals(a.ejecucionId(), b.ejecucionId());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM senales_correo WHERE organizacion_id = ?", Integer.class, f.org().id()));
    }
}
