package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.Resumen;
import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoService;
import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoValidador;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.AdjuntoEvaluacion;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.AutenticacionEvaluacion;
import com.incidesec.backend.integraciones.web.dto.EvaluacionCorreoDtos.EvaluacionRequest;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.node.ObjectNode;

/** Validacion de la entrada (sec. 5.1) y guardia de liberacion (sec. 8, item 2). Sin Spring ni base de datos. */
class EvaluacionCorreoUnitariasTest {

    private static final String SHA = "a".repeat(64);

    private static EvaluacionRequest valida() {
        return new EvaluacionRequest("0123456789ABCDEFGHIJ", SHA, "a@b.test", List.of("x@lab.invalid"), "Asunto", "texto", List.of("http://x.test"),
                List.of(new AdjuntoEvaluacion("f.pdf", "application/pdf", 1234L, SHA)), new AutenticacionEvaluacion("PASS", "NONE", "FAIL"),
                List.of("ISC_URL", "ISC_REPLY_TO_DISTINTO"), "ENTREGAR", "local", false, null);
    }

    private static void invalida(EvaluacionRequest r) {
        ApiException e = assertThrows(ApiException.class, () -> EvaluacionCorreoValidador.entrada(r));
        assertEquals(HttpStatus.BAD_REQUEST, e.getEstado());
        assertEquals("ENTRADA_INVALIDA", e.getCodigo());
    }

    private static EvaluacionRequest con(java.util.function.UnaryOperator<EvaluacionRequest> f) {
        return f.apply(valida());
    }

    private static EvaluacionRequest conTexto(String cola, String sha, String remitente, List<String> dest, String asunto, String texto, List<String> urls,
            List<AdjuntoEvaluacion> adj, AutenticacionEvaluacion aut, List<String> ind, String accion) {
        return new EvaluacionRequest(cola, sha, remitente, dest, asunto, texto, urls, adj, aut, ind, accion, "local", false, null);
    }

    @Test
    void entradaValidaSeNormalizaSinOrganizacionNiFuente() {
        ObjectNode n = EvaluacionCorreoValidador.entrada(valida());
        assertEquals("texto", n.get("texto").asString());
        assertEquals(1, n.get("urls").size());
        assertEquals("FAIL", n.get("autenticacion").get("dmarc").asString());
        assertEquals("ENTREGAR", n.get("accionPolitica").asString());
        assertTrue(!n.has("organizacionId") && !n.has("fuenteId"));
    }

    @Test
    void adjuntoConShaNombreYTipoOpcionales() {
        EvaluacionCorreoValidador.entrada(con(r -> conTexto(r.smtpQueueId(), SHA, "a@b.test", r.destinatarios(), "a", "t", List.of(),
                List.of(new AdjuntoEvaluacion(null, null, null, null)), null, List.of(), "RETENER")));
        invalida(conTexto("0123456789ABCDEFGHIJ", SHA, null, List.of("x@lab.invalid"), "a", "t", List.of(),
                List.of(new AdjuntoEvaluacion("f", "t", 1L, "XYZ")), null, List.of(), "RETENER")); // sha256 presente pero invalido
        invalida(conTexto("0123456789ABCDEFGHIJ", SHA, null, List.of("x@lab.invalid"), "a", "t", List.of(),
                List.of(new AdjuntoEvaluacion("n".repeat(256), "t", 1L, null)), null, List.of(), "RETENER"));
        invalida(conTexto("0123456789ABCDEFGHIJ", SHA, null, List.of("x@lab.invalid"), "a", "t", List.of(),
                List.of(new AdjuntoEvaluacion("f", "t".repeat(256), 1L, null)), null, List.of(), "RETENER"));
        invalida(conTexto("0123456789ABCDEFGHIJ", SHA, null, List.of("x@lab.invalid"), "a", "t", List.of(),
                List.of(new AdjuntoEvaluacion("f", "t", -1L, null)), null, List.of(), "RETENER"));
    }

    @Test
    void identidadYEnumerados() {
        String ok = "0123456789ABCDEFGHIJ";
        List<String> d = List.of("x@lab.invalid");
        invalida(conTexto("corto", SHA, null, d, "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto("A".repeat(21), SHA, null, d, "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto("ab-cdefgh", SHA, null, d, "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, "A".repeat(64), null, d, "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR")); // mayusculas no
        invalida(conTexto(ok, "a".repeat(63), null, d, "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), null, List.of(), "RECHAZAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), null, List.of(), null));
        invalida(conTexto(ok, SHA, null, List.of(), "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR")); // 1..100 destinatarios
        invalida(conTexto(ok, SHA, null, null, "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, java.util.Collections.nCopies(101, "x@lab.invalid"), "a", "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        EvaluacionCorreoValidador.entrada(conTexto(ok, SHA, null, java.util.Collections.nCopies(100, "x@lab.invalid"), "a", "t", List.of(), List.of(), null, List.of(), "ADVERTIR"));
    }

    @Test
    void limitesDeTamano() {
        String ok = "0123456789ABCDEFGHIJ";
        List<String> d = List.of("x@lab.invalid");
        EvaluacionCorreoValidador.entrada(conTexto(ok, SHA, null, d, "a".repeat(998), "t".repeat(20_000), java.util.Collections.nCopies(50, "u".repeat(2048)),
                java.util.Collections.nCopies(50, new AdjuntoEvaluacion("f", "t", 0L, null)), null, java.util.Collections.nCopies(64, "ISC_URL"), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a".repeat(999), "t", List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t".repeat(20_001), List.of(), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", java.util.Collections.nCopies(51, "u"), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of("u".repeat(2049)), List.of(), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), java.util.Collections.nCopies(51, new AdjuntoEvaluacion("f", "t", 0L, null)), null, List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), null, java.util.Collections.nCopies(65, "ISC_URL"), "ENTREGAR"));
    }

    @Test
    void indicadoresYAutenticacionConFormatoEstricto() {
        String ok = "0123456789ABCDEFGHIJ";
        List<String> d = List.of("x@lab.invalid");
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), null, List.of("URL"), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), null, List.of("ISC_url"), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), null, List.of("ISC_"), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), new AutenticacionEvaluacion("pass", null, null), List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), new AutenticacionEvaluacion("P", null, null), List.of(), "ENTREGAR"));
        invalida(conTexto(ok, SHA, null, d, "a", "t", List.of(), List.of(), new AutenticacionEvaluacion(null, null, "A".repeat(13)), List.of(), "ENTREGAR"));
    }

    @Test
    void elCaracterNulSeEliminaParaQuePostgresAcepteElJsonb() {
        ObjectNode n = EvaluacionCorreoValidador.entrada(con(r -> conTexto(r.smtpQueueId(), SHA, "a@b.test", r.destinatarios(), "as\u0000unto", "te\u0000xto", List.of(),
                List.of(), null, List.of(), "ENTREGAR")));
        assertEquals("asunto", n.get("asunto").asString());
        assertEquals("texto", n.get("texto").asString());
    }

    // ------------------------------------------------------------------------------------------------ guardia de liberacion

    private static Resumen eval(String estado, String veredicto) {
        return new Resumen(UUID.randomUUID(), UUID.randomUUID(), "Q123456", SHA, estado, veredicto);
    }

    @Test
    void sinEvaluacionYSinExigenciaNoCambiaNada() {
        assertNull(EvaluacionCorreoService.bloqueo(false, null));
    }

    @Test
    void conEvaluacionObligatoriaSinEvaluacionEsPendiente() {
        assertEquals("EVALUACION_PENDIENTE", EvaluacionCorreoService.bloqueo(true, null));
    }

    private static Resumen incierta(String motivos) {
        return new Resumen(UUID.randomUUID(), UUID.randomUUID(), "Q123456", SHA, "INCIERTA", null, "INCIERTO", motivos);
    }

    @Test
    void incertidumbrePorFaltaDeCertezaLaResuelveUnaPersonaPeroNuncaSeEntregaSola() {
        for (boolean obligatoria : new boolean[] { false, true }) {
            assertNull(EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"ABSTENCION\"]")));
            assertNull(EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"ABSTENCION\",\"POLITICA_RETENER\"]"))); // retenido por politica: liberable
            assertNull(EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"IA_NO_DISPONIBLE\"]")));
            // piloto de IA 1 (S107.6): los tres correos pendientes de antes de V15 (INCIERTA, sin veredicto) los puede resolver una persona autorizada por la cadena de incertidumbre revisable
            assertNull(EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"IA1_PHISHING_PILOTO\"]")));
            assertNull(EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"IA1_SPAM_PILOTO\"]")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"ENTRADA_INCOMPLETA\"]")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, incierta("[\"ABSTENCION\",\"ENTRADA_INCOMPLETA\"]")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, incierta("[]")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, incierta(null)));
        }
        assertTrue(EvaluacionCorreoService.incertidumbreRevisable(incierta("[\"ABSTENCION\"]")));
        assertTrue(!EvaluacionCorreoService.incertidumbreRevisable(new Resumen(UUID.randomUUID(), UUID.randomUUID(), "Q1", SHA, "DECIDIDA", "BLOQUEAR", "PHISHING", "[\"ABSTENCION\"]")));
        assertTrue(!EvaluacionCorreoService.incertidumbreRevisable(null));
    }

    @Test
    void soloRetenerLiberableSeLibera() {
        for (boolean obligatoria : new boolean[] { false, true }) {
            assertNull(EvaluacionCorreoService.bloqueo(obligatoria, eval("DECIDIDA", "RETENER_LIBERABLE")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, eval("DECIDIDA", "BLOQUEAR")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, eval("DECIDIDA", "RETENER_NO_LIBERABLE")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, eval("DECIDIDA", "ENTREGAR")));
            assertEquals("NO_LIBERABLE", EvaluacionCorreoService.bloqueo(obligatoria, eval("INCIERTA", null)));
            assertEquals("EVALUACION_PENDIENTE", EvaluacionCorreoService.bloqueo(obligatoria, eval("PENDIENTE", null)));
            assertEquals("EVALUACION_PENDIENTE", EvaluacionCorreoService.bloqueo(obligatoria, eval("EN_PROCESO", null)));
        }
    }
}
