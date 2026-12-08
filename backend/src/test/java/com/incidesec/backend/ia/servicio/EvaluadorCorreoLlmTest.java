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

    // ---------------------------------------------------------------------------- explicacion de Nexo (motor-correo-v2): explica, no decide

    private static tools.jackson.databind.node.ObjectNode entradaMinima() {
        var e = new tools.jackson.databind.json.JsonMapper().createObjectNode();
        e.put("asunto", "a").put("texto", "t").put("accionPolitica", "ENTREGAR");
        e.putArray("urls");
        e.putArray("adjuntos");
        e.putObject("autenticacion");
        e.putArray("indicadores").add("ISC_ADJUNTO_EJECUTABLE");
        return e;
    }

    private static final EvaluadorCorreoLlm.Decision BLOQUEADA = new EvaluadorCorreoLlm.Decision("DECIDIDA", "PHISHING", "BLOQUEAR", java.util.List.of("IA1_PHISHING"), "PHISHING");

    @Test
    void explicarDevuelveSoloTextoYNoPuedeAlterarLaDecision() {
        var llm = org.mockito.Mockito.mock(ProveedorLlm.class);
        org.mockito.Mockito.doReturn(new ProveedorLlm.Generacion("{\"explicacion\":\"Se bloqueo porque IncideSec lo clasifico como phishing.\",\"recomendaciones\":[\"No abra enlaces.\"]}",
                "qwen2.5:7b-instruct", 10, 10, "stop", 5L)).when(llm).generar(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyDouble());
        var x = new EvaluadorCorreoLlm(llm, 0.1).explicar(entradaMinima(), BLOQUEADA);
        assertEquals("Se bloqueo porque IncideSec lo clasifico como phishing.", x.explicacion());
        assertEquals(java.util.List.of("No abra enlaces."), x.recomendaciones());
        assertEquals("qwen2.5:7b-instruct", x.modelo());
        // la decision viaja al modelo como HECHO, y el resultado no tiene categoria ni veredicto que puedan sustituirla
        String ctx = EvaluadorCorreoLlm.contextoDecision(entradaMinima(), BLOQUEADA);
        assertTrue(ctx.contains("Categoria asignada: PHISHING") && ctx.contains("Accion operativa: BLOQUEAR") && ctx.contains("IA1_PHISHING"));
        assertTrue(java.util.Arrays.stream(EvaluadorCorreoLlm.Explicacion.class.getRecordComponents()).noneMatch(c -> c.getName().matches("categoria|veredicto")));
    }

    @Test
    void explicarConOllamaOcupadoSenalaOcupadaSinTocarLaDecision() {
        var llm = org.mockito.Mockito.mock(ProveedorLlm.class);
        org.mockito.Mockito.doThrow(new com.incidesec.backend.seguridad.web.ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "LLM_OCUPADO", "x"))
                .when(llm).generar(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyDouble());
        ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> new EvaluadorCorreoLlm(llm, 0.1).explicar(entradaMinima(), BLOQUEADA));
        assertEquals(ErrorEvaluacionIa.OCUPADA, e.motivo()); // el proceso que llama reintenta la explicacion; el veredicto ya esta cerrado
    }

    @Test
    void validarExplicacionEsEstrictaConClavesLongitudesYControl() {
        assertEquals("ok", EvaluadorCorreoLlm.validarExplicacion("{\"explicacion\":\"ok\",\"recomendaciones\":[]}").explicacion());
        assertEquals("ok", EvaluadorCorreoLlm.validarExplicacion("```json\n{\"explicacion\":\"ok\",\"recomendaciones\":[]}\n```").explicacion());
        for (String mala : new String[] { "", "no es json", "{\"explicacion\":\"ok\"}", "{\"explicacion\":\"ok\",\"recomendaciones\":[],\"categoria\":\"LEGITIMO\"}",
                "{\"explicacion\":\"\",\"recomendaciones\":[]}", "{\"explicacion\":\"" + "x".repeat(601) + "\",\"recomendaciones\":[]}",
                "{\"explicacion\":\"ok\",\"recomendaciones\":[\"a\",\"b\",\"c\",\"d\"]}", "{\"explicacion\":\"ok\",\"recomendaciones\":[\"" + "y".repeat(201) + "\"]}",
                "{\"explicacion\":\"a\\u0000b\",\"recomendaciones\":[]}", "{\"explicacion\":1,\"recomendaciones\":[]}" }) {
            ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> EvaluadorCorreoLlm.validarExplicacion(mala), mala);
            assertEquals(ErrorEvaluacionIa.SALIDA_INVALIDA, e.motivo());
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

    @Test
    void respuestaDelClasificadorMulticlaseCumpleElContratoYQuedaNoValidadaMientrasSeaBorrador() {
        JsonMapper j = JsonMapper.builder().build();
        String modelo = "{\"version_modelo\":\"propio-asistido-multiclase-1\",\"sha256_modelo\":\"" + "a".repeat(64) + "\",\"estado\":\"BORRADOR\",\"version_taxonomia\":\"multiclase-correo-propio-v1\"}";
        String r = "{\"categoria\":\"PHISHING\",\"abstencion\":false,\"margenes\":{\"top1_top2\":1.2,\"puntaje_legitimo\":-1.0,\"puntaje_spam\":-0.8,\"puntaje_phishing\":0.4,\"phishing\":1.2},"
                + "\"umbrales\":{\"abstencion\":0.83},\"modelos\":[" + modelo + "],\"version_cascada\":\"propio-asistido-multiclase-1\",\"idioma\":\"es\",\"etapa_spam\":\"NO_APLICA_MULTICLASE\",\"tipo_clasificador\":\"multiclase\"}";
        ClasificacionCorreo c = ClienteIa.validarClasificacionCorreo(j.readTree(r));
        assertEquals("PHISHING", c.categoria());
        assertEquals("propio-asistido-multiclase-1", c.versionCascada());
        assertFalse(c.validado()); // BORRADOR: sin el permiso de laboratorio, MotorCorreoV2 la deja INCIERTA (MODELO_NO_VALIDADO)
        ClasificacionCorreo abst = ClienteIa.validarClasificacionCorreo(j.readTree(r.replace("\"categoria\":\"PHISHING\"", "\"categoria\":null").replace("\"abstencion\":false", "\"abstencion\":true")));
        assertEquals(null, abst.categoria());
        assertTrue(abst.abstencion());
    }
    // ---------------------------------------------------------------------------- fundamentacion causal (defecto observado 2026-12-02)

    private static tools.jackson.databind.node.ObjectNode entradaPoliticaRetener() {
        var e = new tools.jackson.databind.json.JsonMapper().createObjectNode();
        e.put("asunto", "Cotizacion de sillas").put("texto", "Buenos dias").put("accionPolitica", "RETENER");
        e.putArray("urls");
        e.putArray("adjuntos");
        e.putObject("autenticacion");
        e.putArray("indicadores").add("ISC_SIN_DATE").add("ISC_SIN_MESSAGE_ID");
        return e;
    }

    private static final EvaluadorCorreoLlm.Decision RETENIDA_POR_POLITICA = new EvaluadorCorreoLlm.Decision("DECIDIDA", "LEGITIMO", "RETENER_LIBERABLE",
            java.util.List.of("POLITICA_RETENER"), "LEGITIMO");

    @Test
    void elContextoSeparaElMotivoDeterminanteDeLasObservacionesTecnicas() {
        String ctx = EvaluadorCorreoLlm.contextoDecision(entradaPoliticaRetener(), RETENIDA_POR_POLITICA);
        int determinante = ctx.indexOf("MOTIVO DETERMINANTE"), observaciones = ctx.indexOf("OBSERVACIONES TECNICAS");
        assertTrue(determinante >= 0 && observaciones > determinante);
        String seccionCausa = ctx.substring(determinante, observaciones);
        assertTrue(seccionCausa.contains("POLITICA_RETENER") && seccionCausa.contains("la politica de la organizacion pide retener"));
        // los indicadores ISC_* son observaciones: NUNCA aparecen en la seccion de la causa y la seccion que los trae dice que no son la causa
        assertFalse(seccionCausa.contains("ISC_SIN_DATE") || seccionCausa.contains("ISC_SIN_MESSAGE_ID"));
        String seccionObs = ctx.substring(observaciones);
        assertTrue(seccionObs.contains("ISC_SIN_DATE") && seccionObs.contains("ISC_SIN_MESSAGE_ID") && seccionObs.contains("NO son la causa"));
    }

    @Test
    void conAbstencionYPoliticaRetenerElContextoExplicaLaPrecedenciaSinDecirQueFaltaDecision() {
        var d = new EvaluadorCorreoLlm.Decision("INCIERTA", "INCIERTO", null, java.util.List.of("ABSTENCION", "POLITICA_RETENER"), null);
        String ctx = EvaluadorCorreoLlm.contextoDecision(entradaPoliticaRetener(), d);
        assertTrue(ctx.contains("PRECEDENCIA") && ctx.contains("NO pudo determinar") && ctx.contains("politica de la organizacion establece que estos mensajes deben retenerse"), ctx);
        assertTrue(ctx.contains("la decision es retener") && ctx.contains("RETENIDO por la politica") && !ctx.contains("SIN DECISION"), ctx);
        // sin la combinacion no aparece
        assertFalse(EvaluadorCorreoLlm.contextoDecision(entradaPoliticaRetener(), RETENIDA_POR_POLITICA).contains("PRECEDENCIA"));
    }

    @Test
    void motivoDesconocidoSeMuestraSinInventarSuSignificado() {
        var d = new EvaluadorCorreoLlm.Decision("DECIDIDA", "LEGITIMO", "ENTREGAR", java.util.List.of("MOTIVO_NUEVO_X"), "LEGITIMO");
        String ctx = EvaluadorCorreoLlm.contextoDecision(entradaPoliticaRetener(), d);
        assertTrue(ctx.contains("MOTIVO_NUEVO_X: motivo registrado por IncideSec"));
    }

    @Test
    void laExplicacionDebeNombrarElMotivoDeterminante() {
        // anclada en la politica (con o sin tilde, mayusculas): valida
        EvaluadorCorreoLlm.exigirAnclaCausal("Se retuvo porque la política de la organización lo pide.", java.util.List.of("POLITICA_RETENER"));
        EvaluadorCorreoLlm.exigirAnclaCausal("SE RETUVO POR POLITICA.", java.util.List.of("POLITICA_RETENER"));
        // la que atribuye la retencion solo a los indicadores observados se descarta como salida invalida (se reintenta; no se guarda)
        ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> EvaluadorCorreoLlm.exigirAnclaCausal(
                "El correo fue retenido porque no incluia fecha ni identificador de mensaje.", java.util.List.of("POLITICA_RETENER")));
        assertEquals(ErrorEvaluacionIa.SALIDA_INVALIDA, e.motivo());
        // con varios motivos basta nombrar uno; con un motivo desconocido no se inventa una regla
        EvaluadorCorreoLlm.exigirAnclaCausal("Fallo la comprobacion DMARC.", java.util.List.of("POLITICA_RETENER", "DMARC_FAIL"));
        EvaluadorCorreoLlm.exigirAnclaCausal("cualquier texto", java.util.List.of("MOTIVO_NUEVO_X"));
    }

    @Test
    void explicarRechazaLaRespuestaQueCulpaALosIndicadoresYAceptaLaAnclada() {
        var llm = org.mockito.Mockito.mock(ProveedorLlm.class);
        org.mockito.Mockito.doReturn(new ProveedorLlm.Generacion("{\"explicacion\":\"Fue retenido porque no incluia fecha ni identificador de mensaje.\",\"recomendaciones\":[]}",
                "qwen2.5:7b-instruct", 10, 10, "stop", 5L)).when(llm).generar(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyDouble());
        var evaluador = new EvaluadorCorreoLlm(llm, 0.1);
        ErrorEvaluacionIa e = assertThrows(ErrorEvaluacionIa.class, () -> evaluador.explicar(entradaPoliticaRetener(), RETENIDA_POR_POLITICA));
        assertEquals(ErrorEvaluacionIa.SALIDA_INVALIDA, e.motivo());
        org.mockito.Mockito.doReturn(new ProveedorLlm.Generacion("{\"explicacion\":\"La política de su organización pide retener este mensaje.\",\"recomendaciones\":[]}",
                "qwen2.5:7b-instruct", 10, 10, "stop", 5L)).when(llm).generar(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyDouble());
        assertTrue(evaluador.explicar(entradaPoliticaRetener(), RETENIDA_POR_POLITICA).explicacion().contains("política"));
    }

    @Test
    void lasInstruccionesV2ExigenLaJerarquiaCausal() throws Exception {
        String t = new String(new org.springframework.core.io.ClassPathResource("ia/" + EvaluadorCorreoLlm.VERSION_EXPLICADOR + ".txt").getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertEquals("explicador-correo-v2", EvaluadorCorreoLlm.VERSION_EXPLICADOR);
        assertTrue(t.contains("MOTIVO DETERMINANTE") && t.contains("JERARQUIA CAUSAL") && t.contains("OBSERVACIONES TECNICAS"));
    }

    @Test
    void modoSombraSeResumeSoloConEscalaresValidadosYMarcaElDesacuerdo() throws Exception {
        JsonMapper j = JsonMapper.builder().build();
        String modelo = "{\"version_modelo\":\"m1\",\"sha256_modelo\":\"abc\",\"estado\":\"BORRADOR\",\"version_taxonomia\":\"t1\"}";
        String sombra = "{\"categoria\":\"PHISHING\",\"abstencion\":false,\"margenes\":{\"top1_top2\":0.7,\"puntaje_phishing\":1.2},\"umbrales\":{},\"modelos\":[" + modelo
                + "],\"version\":\"s77-L-C\",\"latencia_ms\":3.5}";
        String base = "{\"categoria\":null,\"abstencion\":true,\"margenes\":{},\"umbrales\":{},\"modelos\":[" + modelo + "],\"version_cascada\":\"principal\",\"sombra\":" + sombra + "}";
        ClasificacionCorreo c = ClienteIa.validarClasificacionCorreo(j.readTree(base));
        assertEquals("s77-L-C", c.sombra().path("version").asString());
        assertEquals("abc", c.sombra().path("sha256Modelo").asString());
        assertEquals(0.7, c.sombra().path("margen").asDouble());
        assertFalse(c.sombra().has("margenes")); // no se guardan los puntajes por clase
        String json = com.incidesec.backend.integraciones.servicio.EvaluacionCorreoProgramado.jsonClasificador(c);
        assertTrue(j.readTree(json).path("sombra").path("desacuerdo").asBoolean()); // principal se abstiene, la sombra dice PHISHING
        // sombra ilegible o ausente: se descarta sin invalidar al principal
        assertEquals(null, ClienteIa.validarClasificacionCorreo(j.readTree(base.replace("\"abstencion\":false", "\"abstencion\":\"x\""))).sombra());
        assertEquals(null, ClienteIa.validarClasificacionCorreo(j.readTree(base.replace(",\"sombra\":" + sombra, ""))).sombra());
    }
}
