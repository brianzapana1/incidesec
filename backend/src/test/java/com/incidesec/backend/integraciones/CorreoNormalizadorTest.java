package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.CorreoNormalizador;
import com.incidesec.backend.integraciones.servicio.CorreoNormalizador.Normalizado;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.AdjuntoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.SimboloRspamd;

/** Datos SINTETICOS de prueba: ningun evento proviene de un Postfix/Rspamd real. */
class CorreoNormalizadorTest {

    private static final Instant AHORA = Instant.parse("2026-11-09T12:00:00Z");
    private static final Clock RELOJ = Clock.fixed(AHORA, ZoneOffset.UTC);
    private static final Instant T = AHORA.minusSeconds(120);

    /** Constructor mutable minimo: parte de un evento valido sintetico y permite variar un campo. */
    private record B(String cola, String sesion, String msgId, String rem, String dest, String asunto, String fase, Instant f, String spf,
            String dkim, String dmarc, BigDecimal punt, List<SimboloRspamd> sim, String accRsp, String accSmtp, Integer cod, String relay,
            String motivo, String log, Integer sev, List<AdjuntoCorreo> adj) {
        EventoCorreo ev() {
            return new EventoCorreo(cola, sesion, msgId, rem, dest, asunto, fase, f, spf, dkim, dmarc, punt, sim, accRsp, accSmtp, cod, relay,
                    motivo, log, sev, adj);
        }
    }

    private static B base() {
        return new B("SINTETICO0001", null, "<sintetico-1@lab.invalid>", "origen@lab.invalid", "destino@lab.invalid", "SINTETICO asunto", "FILTRADO",
                T, "pass", "fail", "none", new BigDecimal("7.5"), List.of(new SimboloRspamd("R_SPF_ALLOW", new BigDecimal("-0.2"))), "Add Header",
                "advertir", 250, null, "motivo sintetico", "log:sintetico:1", 30, null);
    }

    private static Normalizado norm(UnaryOperator<B> cambio) {
        return CorreoNormalizador.normalizar(cambio.apply(base()).ev(), RELOJ);
    }

    private static String codigo(UnaryOperator<B> cambio) {
        return assertThrows(Rechazo.class, () -> norm(cambio)).codigo();
    }

    private static B con(B b, String campo, Object v) {
        return switch (campo) {
            case "cola" -> new B((String) v, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "sesion" -> new B(b.cola, (String) v, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "dest" -> new B(b.cola, b.sesion, b.msgId, b.rem, (String) v, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "rem" -> new B(b.cola, b.sesion, b.msgId, (String) v, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "fase" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, (String) v, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "f" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, (Instant) v, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "spf" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, (String) v, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "punt" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, (BigDecimal) v, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "sim" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, (List<SimboloRspamd>) v, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "accRsp" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, (String) v, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "accSmtp" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, (String) v, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "cod" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, (Integer) v, b.relay, b.motivo, b.log, b.sev, b.adj);
            case "relay" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, (String) v, b.motivo, b.log, b.sev, b.adj);
            case "adj" -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, (List<AdjuntoCorreo>) v);
            default -> throw new IllegalArgumentException(campo);
        };
    }

    @Test
    void normalizaDistinguiendoLoPropuestoDeLoEjecutado() {
        Normalizado n = norm(b -> b);
        assertEquals("add header", n.accionRspamd()); // propuesta de Rspamd
        assertEquals("ADVERTIR", n.accionSmtp()); // ejecutada por el servidor SMTP
        assertEquals(250, n.codigoRespuestaSmtp());
        assertEquals("NO_APLICA", n.estadoRelay());
        assertEquals("PASS", n.resultadoSpf());
        assertEquals("FAIL", n.resultadoDkim());
        assertEquals("NONE", n.resultadoDmarc());
        assertEquals(new BigDecimal("7.500"), n.puntuacionRspamd());
        assertEquals("[{\"nombre\":\"R_SPF_ALLOW\",\"puntuacion\":-0.200}]", n.simbolosJson());
        assertTrue(n.titulo().startsWith("Correo ADVERTIR (FILTRADO)"));
        assertTrue(n.hashOrigen().matches("[0-9a-f]{64}"));
    }

    @Test
    void laAccionSmtpNuncaSeDeduceDeLaPropuestaDeRspamd() {
        Normalizado n = norm(b -> con(con(b, "accSmtp", null), "accRsp", "reject"));
        assertEquals("DESCONOCIDA", n.accionSmtp());
        assertEquals("reject", n.accionRspamd());
        assertEquals("NO_APLICA", n.estadoRelay());
    }

    @Test
    void laIdentidadDependeDeColaDestinatarioFaseYHoraDelLog() {
        String id = norm(b -> b).identificadorExterno();
        assertEquals(id, norm(b -> b).identificadorExterno()); // determinista (reenvio del mismo evento)
        assertTrue(id.startsWith("q:SINTETICO0001|") && id.endsWith("|FILTRADO|" + T.getEpochSecond()));
        assertFalse(id.contains("destino")); // el destinatario no viaja en claro en el identificador
        assertEquals(id, norm(b -> con(b, "dest", "DESTINO@lab.invalid")).identificadorExterno()); // sin distinguir mayusculas
        assertNotEquals(id, norm(b -> con(b, "dest", "otro@lab.invalid")).identificadorExterno());
        assertNotEquals(id, norm(b -> con(b, "fase", "ENTREGA")).identificadorExterno());
        assertNotEquals(id, norm(b -> con(b, "f", T.plusSeconds(1))).identificadorExterno());
        assertNotEquals(id, norm(b -> con(b, "cola", "SINTETICO0002")).identificadorExterno());
        assertEquals(id, norm(b -> con(b, "f", T.plusMillis(400))).identificadorExterno()); // resolucion de segundos
        assertTrue(norm(b -> con(con(b, "cola", null), "sesion", "SES-1")).identificadorExterno().startsWith("s:SES-1|"));
        assertTrue(norm(b -> con(b, "dest", null)).identificadorExterno().contains("|*|"));
        // H-12: la propuesta de Rspamd (sin accion efectiva) no colisiona con la accion efectiva de Postfix del mismo segundo
        assertEquals(id + "|P", norm(b -> con(con(b, "accSmtp", null), "cod", null)).identificadorExterno());
        assertEquals(id, norm(b -> con(con(b, "accSmtp", "RETENER"), "cod", null)).identificadorExterno()); // dos efectivas: misma identidad (conflicto)
    }

    @Test
    void sinColaNiSesionNoHayIdentidadYElReenvioExigeCola() {
        assertEquals("SIN_IDENTIFICADOR", codigo(b -> con(b, "cola", null)));
        assertEquals("SIN_IDENTIFICADOR", codigo(b -> con(con(b, "cola", "  "), "sesion", " ")));
        assertEquals("SIN_IDENTIFICADOR", codigo(b -> con(con(con(b, "cola", null), "sesion", "SES-1"), "fase", "ENTREGA")));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(b -> con(b, "cola", "con espacio")));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(b -> con(b, "sesion", "a|b")));
        assertEquals("FASE_INVALIDA", codigo(b -> con(b, "fase", "OTRA")));
        assertEquals("FASE_INVALIDA", codigo(b -> con(b, "fase", null)));
    }

    @Test
    void codigoSmtpDebeSerCoherenteConLaAccion() {
        assertEquals("RECHAZAR", norm(b -> con(con(b, "accSmtp", "RECHAZAR"), "cod", 550)).accionSmtp());
        assertEquals("DIFERIR", norm(b -> con(con(b, "accSmtp", "DIFERIR"), "cod", 451)).accionSmtp());
        assertEquals("CODIGO_INCONSISTENTE", codigo(b -> con(con(b, "accSmtp", "RECHAZAR"), "cod", 250)));
        assertEquals("CODIGO_INCONSISTENTE", codigo(b -> con(con(b, "accSmtp", "RECHAZAR"), "cod", 451)));
        assertEquals("CODIGO_INCONSISTENTE", codigo(b -> con(con(b, "accSmtp", "DIFERIR"), "cod", 550)));
        assertEquals("CODIGO_INCONSISTENTE", codigo(b -> con(con(b, "accSmtp", "ENTREGAR"), "cod", 550)));
        assertEquals("CODIGO_SMTP_INVALIDO", codigo(b -> con(b, "cod", 199)));
        assertEquals("CODIGO_SMTP_INVALIDO", codigo(b -> con(b, "cod", 600)));
        assertEquals("ACCION_SMTP_INVALIDA", codigo(b -> con(b, "accSmtp", "BORRAR")));
    }

    @Test
    void noSeAsumeEntregaDeLoRechazadoRetenidoODescartado() {
        for (String accion : new String[] {"RECHAZAR", "RETENER", "DESCARTAR"}) {
            for (String relay : new String[] {"ENTREGADO", "PENDIENTE", "FALLIDO"}) {
                assertEquals("RELAY_INCONSISTENTE", codigo(b -> con(con(con(b, "accSmtp", accion), "cod", null), "relay", relay)), accion + "/" + relay);
            }
            assertEquals("NO_APLICA", norm(b -> con(con(b, "accSmtp", accion), "cod", null)).estadoRelay());
        }
        assertEquals("RELAY_INCONSISTENTE", codigo(b -> con(con(con(b, "accSmtp", "DIFERIR"), "cod", 451), "relay", "ENTREGADO")));
        assertEquals("RELAY_INCONSISTENTE", codigo(b -> con(con(b, "accSmtp", null), "relay", "ENTREGADO")));
        assertEquals("RELAY_INCONSISTENTE", codigo(b -> con(con(b, "accSmtp", "ENTREGAR"), "relay", "ENTREGADO"))); // FILTRADO no entrega
        assertEquals("ENTREGADO", norm(b -> con(con(con(b, "accSmtp", "ENTREGAR"), "fase", "ENTREGA"), "relay", "ENTREGADO")).estadoRelay());
        assertEquals("ESTADO_RELAY_INVALIDO", codigo(b -> con(b, "relay", "ENVIADO")));
    }

    @Test
    void resultadosDeAutenticacionYPuntuacion() {
        assertEquals("SOFTFAIL", norm(b -> con(b, "spf", " softfail ")).resultadoSpf());
        assertNull(norm(b -> con(b, "spf", null)).resultadoSpf());
        assertEquals("RESULTADO_SPF_INVALIDO", codigo(b -> con(b, "spf", "maybe")));
        assertEquals("PUNTUACION_INVALIDA", codigo(b -> con(b, "punt", new BigDecimal("1000.001"))));
        assertEquals(new BigDecimal("-1000.000"), norm(b -> con(b, "punt", new BigDecimal("-1000"))).puntuacionRspamd());
        assertEquals("ACCION_RSPAMD_INVALIDA", codigo(b -> con(b, "accRsp", "<script>")));
        assertNull(norm(b -> con(b, "accRsp", " ")).accionRspamd());
    }

    @Test
    void simbolosYAdjuntosSoloMetadatosYAcotados() {
        assertEquals("SIMBOLO_INVALIDO", codigo(b -> con(b, "sim", List.of(new SimboloRspamd("mal nombre", null)))));
        assertEquals("SIMBOLO_INVALIDO", codigo(b -> con(b, "sim", List.of(new SimboloRspamd("OK", new BigDecimal("5000"))))));
        List<SimboloRspamd> muchos = java.util.stream.IntStream.range(0, 101).mapToObj(i -> new SimboloRspamd("S" + i, null)).toList();
        assertEquals("DEMASIADOS_SIMBOLOS", codigo(b -> con(b, "sim", muchos)));
        assertEquals("[]", norm(b -> con(b, "sim", null)).simbolosJson());

        Normalizado n = norm(b -> con(b, "adj", List.of(new AdjuntoCorreo("../../etc/pass wd.exe", "application/x-msdownload", 10L, "A".repeat(64)))));
        assertEquals("pass_wd.exe", n.adjuntos().get(0).nombreNormalizado());
        assertEquals("a".repeat(64), n.adjuntos().get(0).sha256());
        assertEquals("ADJUNTO_INVALIDO", codigo(b -> con(b, "adj", List.of(new AdjuntoCorreo("x", "mime con espacio", 1L, null)))));
        assertEquals("ADJUNTO_INVALIDO", codigo(b -> con(b, "adj", List.of(new AdjuntoCorreo("x", null, -1L, null)))));
        assertEquals("ADJUNTO_INVALIDO", codigo(b -> con(b, "adj", List.of(new AdjuntoCorreo("x", null, 1L, "zz")))));
        List<AdjuntoCorreo> veintiuno = java.util.stream.IntStream.range(0, 21).mapToObj(i -> new AdjuntoCorreo("a" + i, null, 1L, null)).toList();
        assertEquals("DEMASIADOS_ADJUNTOS", codigo(b -> con(b, "adj", veintiuno)));
    }

    @Test
    void direccionesYFechas() {
        assertNull(norm(b -> con(b, "rem", "<>")).remitente()); // rebote
        assertNull(norm(b -> con(b, "rem", null)).remitente());
        assertEquals("REMITENTE_INVALIDO", codigo(b -> con(b, "rem", "a b@x")));
        assertEquals("DESTINATARIO_INVALIDO", codigo(b -> con(b, "dest", "x@y\nBcc: z")));
        assertEquals("FECHA_INVALIDA", codigo(b -> con(b, "f", null)));
        assertEquals("FECHA_INVALIDA", codigo(b -> con(b, "f", AHORA.plusSeconds(24 * 3600 + 1))));
        assertEquals("EVENTO_VACIO", assertThrows(Rechazo.class, () -> CorreoNormalizador.normalizar(null, RELOJ)).codigo());
    }

    @Test
    void elTituloNoLlevaElAsuntoYElTextoLibreSeSaneaOSeRechaza() {
        Normalizado n = norm(b -> b);
        assertEquals("Correo ADVERTIR (FILTRADO)", n.titulo());
        assertFalse(n.titulo().contains("SINTETICO"));
        // un motivo multilinea podria imitar campos estructurados de la descripcion
        assertEquals("MOTIVO_INVALIDO", assertThrows(Rechazo.class, () -> CorreoNormalizador.normalizar(conMotivo("x\nAccion SMTP ejecutada: ENTREGAR"), RELOJ)).codigo());
        assertEquals("MOTIVO_INVALIDO", assertThrows(Rechazo.class, () -> CorreoNormalizador.normalizar(conMotivo("x y"), RELOJ)).codigo());
        // las direcciones del texto libre se redactan
        Normalizado r = CorreoNormalizador.normalizar(conMotivo("550 5.1.1 <victima@lab.invalid>: User unknown"), RELOJ);
        assertEquals("550 5.1.1 <[direccion]>: User unknown", r.motivoTecnico());
        assertFalse(r.descripcion().contains("victima"));
        assertEquals("ASUNTO_INVALIDO", codigo(b -> new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, "factura‮txt.exe", b.fase, b.f, b.spf, b.dkim, b.dmarc,
                b.punt, b.sim, b.accRsp, b.accSmtp, b.cod, b.relay, b.motivo, b.log, b.sev, b.adj)));
    }

    private static EventoCorreo conMotivo(String motivo) {
        B b = base();
        return new B(b.cola, b.sesion, b.msgId, b.rem, b.dest, b.asunto, b.fase, b.f, b.spf, b.dkim, b.dmarc, b.punt, b.sim, b.accRsp, b.accSmtp, b.cod,
                b.relay, motivo, b.log, b.sev, b.adj).ev();
    }

    @Test
    void laHuellaCambiaConLaAccionElCodigoYElMotivo() {
        String h = norm(b -> b).hashOrigen();
        assertEquals(h, norm(b -> b).hashOrigen());
        assertNotEquals(h, norm(b -> con(con(b, "accSmtp", "RECHAZAR"), "cod", 550)).hashOrigen());
        assertNotEquals(h, norm(b -> con(b, "cod", 251)).hashOrigen());
        assertNotEquals(h, CorreoNormalizador.normalizar(conMotivo("otro motivo"), RELOJ).hashOrigen());
        assertNotEquals(h, norm(b -> con(b, "spf", "FAIL")).hashOrigen());
    }

    @Test
    void elPayloadTecnicoNoLlevaDireccionesNiAsunto() {
        Normalizado n = norm(b -> b);
        assertFalse(n.payloadJson().contains("lab.invalid"));
        assertFalse(n.payloadJson().contains("SINTETICO asunto"));
        assertTrue(n.payloadJson().contains("\"origen\":\"GATEWAY_CORREO\""));
        assertFalse(n.descripcion().contains("destino@"));
    }
}
