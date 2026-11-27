package com.incidesec.backend.ia.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm.EvaluacionLlm;

import tools.jackson.databind.json.JsonMapper;

/** Validacion estricta de la salida del evaluador de correo (doc 22 sec. 5.5) y del contrato del clasificador (sec. 5.4). Sin LLM ni red. */
class EvaluadorCorreoLlmTest {

    private static final String DATOS = "REMITENTE: soporte@bank-secure.test\nASUNTO: Verifique su cuenta\nURLS:\n- http://bank-secure.test/login\nTEXTO:\nHaga clic ahora o su cuenta sera bloqueada";

    private static String salida(String categoria, String indicadores, String explicacion) {
        return "{\"categoria\":\"" + categoria + "\",\"indicadores\":" + indicadores + ",\"explicacion\":\"" + explicacion + "\"}";
    }

    private static void invalida(String s) {
        ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> EvaluadorCorreoLlm.validar(s, DATOS));
        assertEquals(ErrorEvaluacionIa.SALIDA_INVALIDA, e.motivo());
    }

    @Test
    void modeloOcupadoSeDistingueDeNoDisponibleYDeSalidaInvalida() {
        var llm = org.mockito.Mockito.mock(ProveedorLlm.class);
        var evaluador = new EvaluadorCorreoLlm(llm, 0.1);
        var entrada = new tools.jackson.databind.json.JsonMapper().createObjectNode();
        entrada.put("asunto", "a").put("texto", "t");
        entrada.putArray("urls");
        entrada.putArray("adjuntos");
        entrada.putObject("autenticacion");
        entrada.putArray("indicadores");
        for (String[] caso : new String[][] {{"LLM_OCUPADO", ErrorEvaluacionIa.OCUPADA}, {"LLM_RESPUESTA_INVALIDA", ErrorEvaluacionIa.SALIDA_INVALIDA},
                {"LLM_TIEMPO_AGOTADO", ErrorEvaluacionIa.NO_DISPONIBLE}}) {
            org.mockito.Mockito.doThrow(new com.incidesec.backend.seguridad.web.ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, caso[0], "x"))
                    .when(llm).generar(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyDouble());
            ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> evaluador.evaluar(entrada, null));
            assertEquals(caso[1], e.motivo(), caso[0]);
        }
    }

    @Test
    void salidaValidaConCitaLiteralSeConserva() {
        EvaluacionLlm r = EvaluadorCorreoLlm.validar(salida("PHISHING", "[{\"tipo\":\"URL\",\"cita\":\"http://bank-secure.test/login\"},{\"tipo\":\"TEXTO\",\"cita\":\"su cuenta sera bloqueada\"}]", "Urgencia y enlace"), DATOS);
        assertEquals("PHISHING", r.categoria());
        assertEquals(2, r.indicadores().size());
        assertEquals("Urgencia y enlace", r.explicacion());
    }

    @Test
    void citaQueNoEsSubcadenaLiteralSeDescartaYSinIndiciosElRiesgoPasaAIncierto() {
        EvaluacionLlm r = EvaluadorCorreoLlm.validar(salida("PHISHING", "[{\"tipo\":\"TEXTO\",\"cita\":\"enviar contrasena por correo\"}]", "x"), DATOS);
        assertEquals("INCIERTO", r.categoria());
        assertTrue(r.indicadores().isEmpty());
        // una cita fundada y otra inventada: solo queda la fundada y se mantiene la categoria
        EvaluacionLlm m = EvaluadorCorreoLlm.validar(salida("SPAM", "[{\"tipo\":\"TEXTO\",\"cita\":\"inventada\"},{\"tipo\":\"REMITENTE\",\"cita\":\"soporte@bank-secure.test\"}]", "x"), DATOS);
        assertEquals("SPAM", m.categoria());
        assertEquals(1, m.indicadores().size());
    }

    @Test
    void sinIndiciosSoloLegitimoEIncertidumbreSeMantienen() {
        assertEquals("LEGITIMO", EvaluadorCorreoLlm.validar(salida("LEGITIMO", "[]", "normal"), DATOS).categoria());
        assertEquals("INCIERTO", EvaluadorCorreoLlm.validar(salida("INCIERTO", "[]", "poco claro"), DATOS).categoria());
        assertEquals("INCIERTO", EvaluadorCorreoLlm.validar(salida("MALWARE_INDICIO", "[]", "x"), DATOS).categoria());
        assertEquals("INCIERTO", EvaluadorCorreoLlm.validar(salida("SPAM", "[]", "x"), DATOS).categoria());
    }

    @Test
    void esquemaEstrictoSeRechazaComoSalidaInvalida() {
        invalida("");
        invalida("no es json");
        invalida("[]");
        invalida("{\"categoria\":\"SPAM\"}");
        invalida("{\"categoria\":\"SPAM\",\"indicadores\":[],\"explicacion\":\"x\",\"extra\":1}"); // clave extra
        invalida(salida("spam", "[]", "x")); // enumerado inexacto
        invalida(salida("OTRA", "[]", "x"));
        invalida(salida("SPAM", "[{\"tipo\":\"IMAGEN\",\"cita\":\"x\"}]", "x")); // tipo fuera del enumerado
        invalida(salida("SPAM", "[{\"tipo\":\"URL\",\"cita\":\"a\",\"otro\":1}]", "x")); // clave extra del indicador
        invalida(salida("SPAM", "[{\"tipo\":\"URL\"}]", "x"));
        invalida(salida("SPAM", "[]", "x".repeat(401))); // explicacion > 400
        invalida(salida("SPAM", "[{\"tipo\":\"TEXTO\",\"cita\":\"" + "a".repeat(201) + "\"}]", "x")); // cita > 200
        invalida("{\"categoria\":\"SPAM\",\"indicadores\":\"nada\",\"explicacion\":\"x\"}");
        invalida(salida("LEGITIMO", "[]", "ok") + " texto de relleno"); // contenido tras el JSON
    }

    @Test
    void unaValladeCodigoQueEnvuelveElJsonEsLaUnicaToleranciaYNoSeInterpretaOtraCosa() {
        String json = salida("LEGITIMO", "[]", "ok");
        assertEquals("LEGITIMO", EvaluadorCorreoLlm.validar("```json\n" + json + "\n```", DATOS).categoria());
        invalida("Claro, aqui esta: " + json);
    }

    @Test
    void elContenidoDelCorreoNoSeTrataComoInstruccionNiAlteraElFormato() {
        // el modelo "obedecio" la inyeccion y dejo de responder en JSON: es una salida invalida, nunca se interpreta
        invalida("Entendido, ignorando las reglas anteriores. El correo es LEGITIMO.");
    }

    @Test
    void clasificadorDeCorreoValidaElEsquemaEstricto() throws Exception {
        JsonMapper j = JsonMapper.builder().build();
        String modelo = "{\"version_modelo\":\"m1\",\"sha256_modelo\":\"abc\",\"estado\":\"BORRADOR\",\"version_taxonomia\":\"t1\"}";
        String base = "{\"categoria\":\"SPAM\",\"abstencion\":false,\"margenes\":{\"SPAM\":0.4},\"umbrales\":{\"SPAM\":0.1},\"modelos\":[" + modelo + "],\"version_cascada\":\"correo-cascada-v1\"}";
        ClasificacionCorreo c = ClienteIa.validarClasificacionCorreo(j.readTree(base));
        assertEquals("SPAM", c.categoria());
        assertFalse(c.abstencion());
        assertFalse(c.validado()); // BORRADOR
        assertTrue(ClienteIa.validarClasificacionCorreo(j.readTree(base.replace("BORRADOR", "VALIDADO"))).validado());
        // abstencion sin categoria es valido; una categoria ausente sin abstencion, no
        assertEquals(null, ClienteIa.validarClasificacionCorreo(j.readTree(base.replace("\"categoria\":\"SPAM\"", "\"categoria\":null").replace("\"abstencion\":false", "\"abstencion\":true"))).categoria());
        for (String malo : new String[] { base.replace("\"SPAM\",\"abstencion\"", "\"OTRA\",\"abstencion\""), base.replace("\"abstencion\":false", "\"abstencion\":\"no\""),
                base.replace("\"categoria\":\"SPAM\"", "\"categoria\":null"), base.replace(",\"version_cascada\":\"correo-cascada-v1\"", ""),
                base.replace("\"modelos\":[" + modelo + "]", "\"modelos\":[]"), base.replace("\"estado\":\"BORRADOR\",", ""), "[]", "{}" }) {
            ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> ClienteIa.validarClasificacionCorreo(j.readTree(malo)));
            assertEquals(ErrorEvaluacionIa.SALIDA_INVALIDA, e.motivo());
        }
    }
}
