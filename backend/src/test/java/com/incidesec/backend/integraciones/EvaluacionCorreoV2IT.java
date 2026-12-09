package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.ia.servicio.ClasificacionCorreo;
import com.incidesec.backend.ia.servicio.ClienteIa;
import com.incidesec.backend.ia.servicio.ErrorEvaluacionIa;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoProgramado;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * motor-correo-v2 contra Incidesec_test (D-IA-ARQ-01): IA 1 decide sin consultar a Nexo; la explicacion se genera despues, se persiste, no cambia el veredicto,
 * se recupera tras un reclamo abandonado, soporta hilos concurrentes sin duplicar trabajo y elimina el texto al generarse o vencer. IA 1 y Nexo SIMULADOS
 * (@MockitoBean): no se valida la calidad de ningun modelo. Escribe en Incidesec_test: NO ejecutar durante una corrida F8 sin coordinar. Se omite si V10 no existe.
 * El asunto decide la respuesta de IA 1: LEG (legitimo), PHI (phishing), ABS (abstencion).
 */
@TestPropertySource(properties = { "incidesec.correo.evaluacion.habilitada=true", "incidesec.correo.evaluacion.permitir-modelo-no-validado=true",
        "incidesec.correo.evaluacion.motor=v2" })
class EvaluacionCorreoV2IT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;
    @Autowired EvaluacionCorreoProgramado programado;
    @MockitoBean ClienteIa clienteIa;
    @MockitoBean EvaluadorCorreoLlm evaluadorLlm;

    private record Usuario(UsuarioPrueba u, String token) {
    }

    @BeforeEach
    void preparar() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.evaluaciones_correo') IS NOT NULL", Boolean.class)),
                "V10 (evaluaciones_correo) no esta aplicada en esta base");
        when(clienteIa.clasificarCorreo(any(), any(), any())).thenAnswer(i -> {
            String asunto = i.getArgument(0);
            boolean abst = asunto.startsWith("ABS");
            String cat = abst ? null : asunto.startsWith("PHI") ? "PHISHING" : "LEGITIMO";
            var modelo = new ClasificacionCorreo.Modelo("it-modelo-1", "c".repeat(64), "BORRADOR", "tax-1");
            return new ClasificacionCorreo(cat, abst, JSON.createObjectNode().put("phishing", 0.5), JSON.createObjectNode().put("phishing", 0.1), List.of(modelo), "correo-cascada-v1");
        });
    }

    // ------------------------------------------------------------------------------------------------------------------------ ayudas

    private Usuario usuario(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "EVAL2", permisos));
        return new Usuario(u, token(u));
    }

    private UUID fuente(OrgPrueba org) {
        return tx(() -> {
            UUID f = fuentes.insertar(org.id(), "CORREO", "gw-" + aleatorio(), "Gateway IT v2", "PUSH", null, "{}", "vault:it/ref", null);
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
        r = r.header("X-Incidesec-Api-Key", clave).with(x -> {
            x.setRemoteAddr("10." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250) + "." + (1 + (int) (Math.random() * 250)));
            return x;
        });
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private String clave(Usuario a, UUID fuente, String ambito) throws Exception {
        return JSON.readTree(web(post("/api/integraciones/fuentes/" + fuente + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", ambito))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("claveApi").asString();
    }

    private static String cola() {
        return "Q" + UUID.randomUUID().toString().replace("-", "").substring(0, 19).toUpperCase();
    }

    private UUID enviar(String claveIngesta, String cola, String asunto) throws Exception {
        return enviar(claveIngesta, cola, asunto, "a@b.test", List.of("ISC_URL"));
    }

    private UUID enviar(String claveIngesta, String cola, String asunto, String remitente, List<String> indicadores) throws Exception {
        return enviar(claveIngesta, cola, asunto, remitente, indicadores, "ENTREGAR");
    }

    private UUID enviar(String claveIngesta, String cola, String asunto, String remitente, List<String> indicadores, String accionPolitica) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("smtpQueueId", cola);
        m.put("sha256", (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "").substring(0, 64));
        m.put("remitente", remitente);
        m.put("destinatarios", List.of("d@lab.invalid"));
        m.put("asunto", asunto);
        m.put("texto", "texto sintetico del correo");
        m.put("urls", List.of("http://ejemplo.invalid/x"));
        m.put("adjuntos", List.of());
        m.put("autenticacion", Map.of("spf", "PASS", "dkim", "NONE", "dmarc", "PASS"));
        m.put("indicadores", indicadores);
        m.put("accionPolitica", accionPolitica);
        m.put("versionPolitica", "local");
        m.put("truncado", false);
        m.put("fechaAceptacion", java.time.Instant.now().toString());
        String cuerpo = gw(post("/api/ingesta/correo/evaluaciones"), claveIngesta, m).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(cuerpo).get("id").asString());
        // la asociacion con la senal la hace el planificador: la evaluacion necesita una senal para cerrarse
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second' WHERE id = ?", id);
        return id;
    }

    /** Decide la evaluacion indicada (senal creada como lo hace el gateway al informar el mensaje FILTRADO). */
    private String decidir(OrgPrueba org, UUID fuente, UUID id, String cola) {
        return decidir(org, fuente, id, cola, "RETENER");
    }

    /** Igual, con la decision TECNICA inicial del gateway indicada (ENTREGAR = la politica local no retuvo; la retencion llega despues, por el veredicto). */
    private String decidir(OrgPrueba org, UUID fuente, UUID id, String cola, String accionSmtp) {
        crearSenalCorreo(org, fuente, cola, accionSmtp);
        for (int i = 0; i < 100; i++) {
            programado.procesarSiguiente();
            String estado = jdbc.queryForObject("SELECT estado FROM evaluaciones_correo WHERE id = ?", String.class, id);
            if (!estado.equals("PENDIENTE") && !estado.equals("EN_PROCESO")) return estado;
        }
        throw new AssertionError("la evaluacion no se decidio: " + jdbc.queryForMap("SELECT estado, intentos, proximo_intento_at > now() AS futura, senal_id IS NOT NULL AS con_senal, motivos::text AS m FROM evaluaciones_correo WHERE id = ?", id));
    }

    private void crearSenalCorreo(OrgPrueba org, UUID fuente, String cola) {
        crearSenalCorreo(org, fuente, cola, "RETENER");
    }

    private void crearSenalCorreo(OrgPrueba org, UUID fuente, String cola, String accionSmtp) {
        correo.ingerir(new com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente(org.id(), fuente),
                new com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest(null, List.of(new com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo(
                        cola, null, null, "r@lab.invalid", "d@lab.invalid", "SINTETICO", "FILTRADO", java.time.Instant.now().minusSeconds(30), null, null, null,
                        new java.math.BigDecimal("2.05"), null, "no action", accionSmtp, null, null, null, null, null, null))));
    }

    @Autowired com.incidesec.backend.integraciones.servicio.CorreoIngestaService correo;

    private String col(UUID id, String sql) {
        return jdbc.queryForObject("SELECT " + sql + " FROM evaluaciones_correo WHERE id = ?", String.class, id);
    }

    private void explicarHasta(UUID id) {
        for (int i = 0; i < 100 && "PENDIENTE".equals(col(id, "resultado_llm->>'explicacion_estado'")); i++) programado.explicarSiguiente();
    }

    private void nexoResponde() {
        org.mockito.Mockito.doAnswer(i -> new EvaluadorCorreoLlm.Explicacion("Explicacion simulada.", List.of("No abra enlaces."), "nexo-simulado")).when(evaluadorLlm).explicar(any(), any());
    }

    // ------------------------------------------------------------------------------------------------------------------------ pruebas

    @Test
    void laDecisionNoDependeDeOllamaYLaExplicacionOcupadaQuedaPendiente() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA"), ordenes = clave(admin, f, "ORDENES");
        when(evaluadorLlm.explicar(any(), any())).thenThrow(new ErrorEvaluacionIa(ErrorEvaluacionIa.OCUPADA)); // Ollama ocupado todo el tiempo
        String cola = cola();
        UUID id = enviar(ingesta, cola, "LEG hola");
        assertEquals("DECIDIDA", decidir(org, f, id, cola));
        assertEquals("ENTREGAR", col(id, "veredicto"));
        assertEquals("motor-correo-v2", col(id, "version_motor"));
        assertEquals("PENDIENTE", col(id, "resultado_llm->>'explicacion_estado'"));
        verify(evaluadorLlm, never()).evaluar(any(), any()); // la decision no consulta a Nexo
        // el gateway ya recibe el veredicto aunque la explicacion siga pendiente
        gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(status().isOk()).andExpect(jsonPath("$.veredictos[?(@.smtpQueueId=='" + cola + "')].veredicto").value("ENTREGAR"));
        // estado por cola (ORDENES): DECIDIDA con veredicto no nulo
        gw(get("/api/ingesta/correo/ordenes/evaluaciones/estado").param("cola", cola), ordenes, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluaciones[0].estado").value("DECIDIDA")).andExpect(jsonPath("$.evaluaciones[0].veredicto").value("ENTREGAR"));
        // Nexo ocupado: la explicacion se reintenta pronto, el veredicto no cambia y el texto sigue hasta explicar
        programado.explicarSiguiente();
        assertEquals("PENDIENTE", col(id, "resultado_llm->>'explicacion_estado'"));
        assertEquals("ENTREGAR", col(id, "veredicto"));
        assertTrue(Boolean.parseBoolean(col(id, "jsonb_exists(entrada, 'texto')::text")));
        assertTrue(Boolean.parseBoolean(col(id, "(proximo_intento_at > now())::text"))); // espera antes de reintentar
    }

    @Autowired com.incidesec.backend.seguridad.mfa.InternoAutenticacion internos;

    @Test
    void otpInternoConReferenciaVigenteSeEntregaSinIaSinTextoYUnaReferenciaFalsaNoSeReconoce() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA");
        // 1) referencia reservada por el backend para ese unico destinatario (d@lab.invalid, el de la ayuda enviar)
        String cola = cola();
        UUID id = enviar(ingesta, cola, "IncideSec: codigo de verificacion [ref:" + internos.reservar("d@lab.invalid") + "]");
        assertEquals("DECIDIDA", decidir(org, f, id, cola));
        assertEquals("ENTREGAR", col(id, "veredicto"));
        assertEquals("interno-auth-1", col(id, "version_motor"));
        assertEquals("AUTENTICACION_INTERNA", col(id, "motivos->>0"));
        assertEquals("IncideSec: codigo de verificacion", col(id, "entrada->>'asunto'"), "la referencia no se conserva");
        assertEquals("false", col(id, "jsonb_exists(entrada, 'texto')::text"), "el texto (con el codigo) se elimina al cerrar");
        verify(clienteIa, never()).clasificarCorreo(any(), any(), any()); // nada del OTP llega a IA 1
        // 2) una referencia inventada NO se reconoce: sigue el camino normal (se guarda el texto y se consulta a IA 1)
        String cola2 = cola();
        UUID id2 = enviar(ingesta, cola2, "IncideSec: codigo de verificacion [ref:AAAAAAAAAAAAAAAAAAAAAA]");
        assertEquals("false", col(id2, "jsonb_exists(entrada, 'internoAuth')::text"), "una referencia que el backend no reservo no marca el mensaje como interno");
        assertEquals("true", col(id2, "jsonb_exists(entrada, 'texto')::text"));
    }

    @Test
    void politicaIaPublicadaRetieneUnLegitimoSospechosoDelRemitenteYSoloEse() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR, Permisos.CORREO_POLITICAS_GESTIONAR, Permisos.CORREO_POLITICAS_PUBLICAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA");
        nexoResponde();
        // sin politica: un legitimo con enlace a IP (SOSPECHOSO) se entrega
        String c0 = cola();
        UUID e0 = enviar(ingesta, c0, "LEG hola", "ventas@proveedor.bo", List.of("ISC_URL_IP"));
        assertEquals("DECIDIDA", decidir(org, f, e0, c0));
        assertEquals("ENTREGAR", col(e0, "veredicto"));
        // politica de IA publicada: retener sospechosos de @proveedor.bo
        String pid = JSON.readTree(web(post("/api/integraciones/fuentes/" + f + "/politicas-correo"), admin, Map.of("codigo", "ia-prov", "nombre", "Retener sospechosos del proveedor",
                "prioridad", 10, "accion", "RETENER", "condiciones", Map.of("sospechaIa", List.of("SOSPECHOSO", "ALTA"), "remitentes", List.of("@proveedor.bo"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asString();
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo/" + pid + "/publicar"), admin, null).andExpect(status().isOk());
        String c1 = cola();
        UUID e1 = enviar(ingesta, c1, "LEG hola", "Ventas <ventas@proveedor.bo>", List.of("ISC_URL_IP"));
        assertEquals("DECIDIDA", decidir(org, f, e1, c1));
        assertEquals("RETENER_LIBERABLE", col(e1, "veredicto"));
        assertEquals("LEGITIMO", col(e1, "categoria"));
        assertTrue(col(e1, "motivos::text").contains("POLITICA_IA_RETENER:ia-prov"));
        // otro remitente o sin sospecha: se entrega como siempre
        String c2 = cola();
        UUID e2 = enviar(ingesta, c2, "LEG hola", "otro@dominio.bo", List.of("ISC_URL_IP"));
        assertEquals("DECIDIDA", decidir(org, f, e2, c2));
        assertEquals("ENTREGAR", col(e2, "veredicto"));
        String c3 = cola();
        UUID e3 = enviar(ingesta, c3, "LEG hola", "ventas@proveedor.bo", List.of("ISC_URL"));
        assertEquals("DECIDIDA", decidir(org, f, e3, c3));
        assertEquals("ENTREGAR", col(e3, "veredicto"));
        // la desactivan: vuelve a entregarse
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo/" + pid + "/desactivar"), admin, null).andExpect(status().isOk());
        String c4 = cola();
        UUID e4 = enviar(ingesta, c4, "LEG hola", "ventas@proveedor.bo", List.of("ISC_URL_IP"));
        assertEquals("DECIDIDA", decidir(org, f, e4, c4));
        assertEquals("ENTREGAR", col(e4, "veredicto"));
    }

    @Test
    void explicacionGeneradaSePersisteNoCambiaElVeredictoYEliminaElTexto() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA");
        nexoResponde();
        String cola = cola();
        UUID id = enviar(ingesta, cola, "PHI factura");
        assertEquals("DECIDIDA", decidir(org, f, id, cola));
        assertEquals("BLOQUEAR", col(id, "veredicto"));
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second' WHERE id = ?", id);
        explicarHasta(id);
        assertEquals("GENERADA", col(id, "resultado_llm->>'explicacion_estado'"));
        assertEquals("Explicacion simulada.", col(id, "resultado_llm->>'explicacion'"));
        assertEquals("BLOQUEAR", col(id, "veredicto")); // Nexo no altera la decision
        assertEquals("PHISHING", col(id, "categoria"));
        assertFalse(Boolean.parseBoolean(col(id, "(jsonb_exists(entrada, 'texto') OR jsonb_exists(entrada, 'urls'))::text"))); // minimizacion tras explicar
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_correo WHERE id = ? AND (entrada::text LIKE '%texto sintetico%' OR entrada::text LIKE '%ejemplo.invalid%')",
                Integer.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE accion = 'CORREO_EXPLICACION_GENERADA' AND entidad = 'evaluacion_correo' AND entidad_id = ?", Integer.class, id));
        // lo que ve la persona: explicacion y recomendaciones, nunca el texto
        UUID senal = jdbc.queryForObject("SELECT senal_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id);
        Usuario lector = usuario(org, Permisos.SENALES_LEER);
        web(get("/api/correo/senales/" + senal + "/evaluacion"), lector, null).andExpect(status().isOk()).andExpect(jsonPath("$.versionMotor").value("motor-correo-v2"))
                .andExpect(jsonPath("$.llm.explicacionEstado").value("GENERADA")).andExpect(jsonPath("$.llm.explicacion").value("Explicacion simulada."))
                .andExpect(jsonPath("$.llm.recomendaciones[0]").value("No abra enlaces.")).andExpect(jsonPath("$.llm.categoria").doesNotExist());
    }

    @Test
    void explicacionVencidaMarcaVencidaEliminaElTextoYConservaLaDecision() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA");
        String cola = cola();
        UUID id = enviar(ingesta, cola, "LEG hola");
        assertEquals("DECIDIDA", decidir(org, f, id, cola));
        jdbc.update("UPDATE evaluaciones_correo SET creada_at = now() - interval '3 hours', decidida_at = now() - interval '2 hours', proximo_intento_at = now() - interval '1 second' WHERE id = ?", id);
        explicarHasta(id);
        assertEquals("VENCIDA", col(id, "resultado_llm->>'explicacion_estado'"));
        assertEquals("ENTREGAR", col(id, "veredicto"));
        assertFalse(Boolean.parseBoolean(col(id, "(jsonb_exists(entrada, 'texto') OR jsonb_exists(entrada, 'urls'))::text")));
        verify(evaluadorLlm, never()).explicar(any(), any());
    }

    @Test
    void reclamoAbandonadoSeRecuperaSinDuplicarLaExplicacion() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA");
        String cola = cola();
        UUID id = enviar(ingesta, cola, "LEG hola");
        assertEquals("DECIDIDA", decidir(org, f, id, cola));
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second' WHERE id = ?", id);
        // un proceso que cae tras reclamar deja el arrendamiento: nadie mas la toma mientras dure (aqui, un fallo inesperado tras reclamar)
        when(evaluadorLlm.explicar(any(), any())).thenThrow(new IllegalStateException("el proceso cayo")); // primer intento: falla inesperada
        programado.explicarSiguiente();
        assertEquals("PENDIENTE", col(id, "resultado_llm->>'explicacion_estado'"));
        assertTrue(Boolean.parseBoolean(col(id, "(proximo_intento_at > now())::text")));
        programado.explicarSiguiente(); // aun en espera: no vuelve a intentarla
        // vencido el arrendamiento se recupera y se genera UNA sola vez
        nexoResponde();
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second' WHERE id = ?", id);
        explicarHasta(id);
        assertEquals("GENERADA", col(id, "resultado_llm->>'explicacion_estado'"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE accion = 'CORREO_EXPLICACION_GENERADA' AND entidad = 'evaluacion_correo' AND entidad_id = ?", Integer.class, id));
    }

    @Test
    void hilosConcurrentesNoDuplicanNiPierdenExplicaciones() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA");
        Map<String, AtomicInteger> llamadas = new ConcurrentHashMap<>();
        when(evaluadorLlm.explicar(any(), any())).thenAnswer(i -> {
            String asunto = ((JsonNode) i.getArgument(0)).path("asunto").asString("");
            llamadas.computeIfAbsent(asunto, k -> new AtomicInteger()).incrementAndGet();
            Thread.sleep(50);
            return new EvaluadorCorreoLlm.Explicacion("ok", List.of(), "nexo-simulado");
        });
        List<UUID> ids = new ArrayList<>();
        String marca = "CONC" + aleatorio();
        for (int n = 0; n < 6; n++) {
            String cola = cola();
            UUID id = enviar(ingesta, cola, "LEG " + marca + " " + n);
            assertEquals("DECIDIDA", decidir(org, f, id, cola));
            ids.add(id);
        }
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second' WHERE organizacion_id = ?", org.id());
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (int t = 0; t < 4; t++) fs.add(pool.submit(() -> {
                for (int i = 0; i < 12; i++) programado.explicarSiguiente();
            }));
            for (Future<?> x : fs) x.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        for (UUID id : ids) assertEquals("GENERADA", col(id, "resultado_llm->>'explicacion_estado'"));
        for (int n = 0; n < 6; n++) assertEquals(1, llamadas.get("LEG " + marca + " " + n).get(), "cada explicacion se genera exactamente una vez"); // FOR UPDATE SKIP LOCKED
    }

    /** S96: con IA 1 abstenida y una politica fija de RETENER, el correo queda retenido POR LA POLITICA (motivo POLITICA_RETENER), liberable, con la categoria sin falsear. */
    @Test
    void abstencionDeIa1ConPoliticaRetenerQuedaRetenidoPorPoliticaSinFalsearLaCategoria() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        clave(admin, f, "ORDENES");
        String ingesta = clave(admin, f, "INGESTA");
        nexoResponde();
        String cola = cola(), colaSinPolitica = cola();
        UUID con = enviar(ingesta, cola, "ABS dudoso con politica", "proveedor@empresa-externa.test", List.of(), "RETENER");
        UUID sin = enviar(ingesta, colaSinPolitica, "ABS dudoso sin politica");
        assertEquals("INCIERTA", decidir(org, f, con, cola));
        assertEquals("INCIERTO", col(con, "categoria"), "la categoria no se falsea");
        assertNull(col(con, "veredicto"));
        assertTrue(col(con, "motivos::text").contains("ABSTENCION") && col(con, "motivos::text").contains("POLITICA_RETENER"), col(con, "motivos::text"));
        assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT true FROM evaluaciones_correo WHERE id = ?", Boolean.class, con)));
        // sin politica de retener la abstencion es solo ABSTENCION
        assertEquals("INCIERTA", decidir(org, f, sin, colaSinPolitica));
        assertEquals("[\"ABSTENCION\"]", col(sin, "motivos"));
        // no dejar explicaciones vencidas en la base compartida: otras pruebas toman «la siguiente» pendiente
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + interval '1 hour' WHERE id IN (?, ?)", con, sin);
    }

    /**
     * S98 (V14): con la propiedad retencion-por-politica-decide=true Y V14 aplicada, la abstencion de IA 1 con politica RETENER queda DECIDIDA / RETENER_LIBERABLE con la categoria INCIERTO
     * (sin falsearla) y los motivos ABSTENCION + POLITICA_RETENER. Sin V14 la base lo rechaza (check3): la prueba se omite. La propiedad se restablece al terminar.
     */
    @Test
    void conV14LaAbstencionConPoliticaRetenerQuedaDecididaYLiberableSinFalsearLaCategoria() throws Exception {
        String def = jdbc.queryForObject("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'evaluaciones_correo_check3'", String.class);
        Assumptions.assumeTrue(def != null && def.contains("POLITICA_RETENER"), "V14 no esta aplicada en esta base");
        org.springframework.test.util.ReflectionTestUtils.setField(programado, "decidirRetencionPorPolitica", true);
        try {
            OrgPrueba org = crearOrg();
            Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
            UUID f = fuente(org);
            clave(admin, f, "ORDENES");
            String ingesta = clave(admin, f, "INGESTA");
            nexoResponde();
            String cola = cola(), colaSin = cola();
            UUID con = enviar(ingesta, cola, "ABS dudoso con politica", "proveedor@empresa-externa.test", List.of(), "RETENER");
            UUID sin = enviar(ingesta, colaSin, "ABS dudoso sin politica");
            assertEquals("DECIDIDA", decidir(org, f, con, cola));
            assertEquals("INCIERTO", col(con, "categoria"), "la categoria no se falsea");
            assertEquals("RETENER_LIBERABLE", col(con, "veredicto"));
            assertTrue(col(con, "motivos::text").contains("ABSTENCION") && col(con, "motivos::text").contains("POLITICA_RETENER"), col(con, "motivos::text"));
            // sin politica de retener la abstencion sigue siendo INCIERTA, sin veredicto
            assertEquals("INCIERTA", decidir(org, f, sin, colaSin));
            assertNull(col(sin, "veredicto"));
            jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + interval '1 hour' WHERE id IN (?, ?)", con, sin);
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(programado, "decidirRetencionPorPolitica", false);
        }
    }

    /**
     * S107.14: una retencion EFECTIVA decidida DESPUES de una decision tecnica inicial ENTREGAR (accion_smtp = ENTREGAR; veredicto RETENER_* ya APLICADO por el gateway) debe aparecer
     * UNA vez en «Correo retenido». Un veredicto aun PENDIENTE de aplicar, un correo entregado y otra organizacion no la ven.
     */
    @Test
    void unaRetencionEfectivaPosteriorALaDecisionInicialEntregarApareceUnaVezEnCorreoRetenido() throws Exception {
        String def = jdbc.queryForObject("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'evaluaciones_correo_check3'", String.class);
        Assumptions.assumeTrue(def != null && def.contains("POLITICA_RETENER"), "V14 no esta aplicada en esta base");
        org.springframework.test.util.ReflectionTestUtils.setField(programado, "decidirRetencionPorPolitica", true);
        try {
            OrgPrueba org = crearOrg();
            Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
            Usuario ajeno = usuario(crearOrg(), Permisos.SENALES_LEER);
            UUID f = fuente(org);
            String ordenes = clave(admin, f, "ORDENES");
            String ingesta = clave(admin, f, "INGESTA");
            nexoResponde();
            String colaRet = cola(), colaEnt = cola();
            UUID ret = enviar(ingesta, colaRet, "ABS dudoso con politica", "proveedor@empresa-externa.test", List.of(), "RETENER");
            UUID ent = enviar(ingesta, colaEnt, "LEG correo normal");
            assertEquals("DECIDIDA", decidir(org, f, ret, colaRet, "ENTREGAR"));
            assertEquals("DECIDIDA", decidir(org, f, ent, colaEnt, "ENTREGAR"));
            assertEquals("RETENER_LIBERABLE", col(ret, "veredicto"));
            assertEquals("ENTREGAR", col(ent, "veredicto"));
            // veredicto de retencion todavia NO aplicado por el gateway: no es una retencion fisica y no se lista
            Assumptions.assumeFalse("APLICADO".equals(col(ret, "gateway_estado")), "el gateway ya lo aplico");
            web(get("/api/correo/retenidos"), admin, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
            // el gateway acusa recibo del veredicto (lo que hace el SMTP al aplicarlo)
            for (JsonNode v : JSON.readTree(gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("veredictos")) {
                gw(post("/api/ingesta/correo/ordenes/veredictos/" + v.get("id").asString() + "/resultado"), ordenes, Map.of("estado", "APLICADO", "codigo", "APLICADO")).andExpect(status().isOk());
            }
            assertEquals("APLICADO", col(ret, "gateway_estado"));
            web(get("/api/correo/retenidos"), admin, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].smtpQueueId").value(colaRet)).andExpect(jsonPath("$[0].evaluacionVeredicto").value("RETENER_LIBERABLE"))
                    .andExpect(jsonPath("$[0].liberable").value(true)).andExpect(jsonPath("$[0].evaluacionCategoria").value("INCIERTO"))
                    .andExpect(jsonPath("$[0].entregaConfirmada").value(false)); // el entregado (LEG) no aparece
            web(get("/api/correo/retenidos"), ajeno, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0)); // otra organizacion
            // Senales: el estado EFECTIVO (veredicto + aplicacion) acompana a la decision tecnica inicial, que no se altera
            web(get("/api/senales?tamano=50"), admin, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.contenido[?(@.correoVeredicto=='RETENER_LIBERABLE')].correoGateway").value("APLICADO"))
                    .andExpect(jsonPath("$.contenido[?(@.correoVeredicto=='RETENER_LIBERABLE')].titulo").value("Correo ENTREGAR (FILTRADO)"));
            jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + interval '1 hour' WHERE id IN (?, ?)", ret, ent);
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(programado, "decidirRetencionPorPolitica", false);
        }
    }

    // ------------------------------------------------------------------------------------------------ S107.15: liberacion de la retencion efectiva y plazo de 24 horas

    @Autowired com.incidesec.backend.integraciones.servicio.OrdenCorreoService ordenesSvc;

    private record Ret(UUID eval, String cola, UUID senal, java.time.Instant desde) {
    }

    /** Retencion EFECTIVA: decision tecnica inicial ENTREGAR, el motor decide RETENER_LIBERABLE y el gateway lo aplica (aplicada_at = inicio del plazo). */
    private Ret retenidoEfectivo(OrgPrueba org, UUID f, String ingesta, String ordenes) throws Exception {
        String cola = cola();
        UUID ev = enviar(ingesta, cola, "ABS dudoso con politica", "proveedor@empresa-externa.test", List.of(), "RETENER");
        assertEquals("DECIDIDA", decidir(org, f, ev, cola, "ENTREGAR"));
        for (JsonNode v : JSON.readTree(gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("veredictos")) {
            gw(post("/api/ingesta/correo/ordenes/veredictos/" + v.get("id").asString() + "/resultado"), ordenes, Map.of("estado", "APLICADO", "codigo", "APLICADO")).andExpect(status().isOk());
        }
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + interval '1 hour' WHERE id = ?", ev);
        return new Ret(ev, cola, UUID.fromString(jdbc.queryForObject("SELECT senal_id::text FROM evaluaciones_correo WHERE id = ?", String.class, ev)),
                jdbc.queryForObject("SELECT aplicada_at FROM evaluaciones_correo WHERE id = ?", java.sql.Timestamp.class, ev).toInstant());
    }

    private void reloj(java.time.Instant i) {
        ordenesSvc.setReloj(java.time.Clock.fixed(i, java.time.ZoneOffset.UTC));
    }

    private String ordenDe(UUID senal) {
        return jdbc.queryForObject("SELECT estado || '/' || coalesce(resultado_codigo, '-') FROM ordenes_correo WHERE senal_id = ? ORDER BY solicitada_at DESC LIMIT 1", String.class, senal);
    }

    /**
     * S107.15: un correo con decision inicial ENTREGAR y retencion efectiva aplicada se puede liberar (directo y delegado); el plazo de 24 h se cuenta desde aplicada_at y se
     * valida en el backend con un reloj controlado: dentro del plazo, en el limite exacto, orden aprobada sin tomar al vencer, aprobacion tardia y aislamiento entre organizaciones.
     */
    @Test
    void laRetencionEfectivaSeLiberaDentroDelPlazoDe24HorasYElBackendRechazaFueraDeEl() throws Exception {
        String def = jdbc.queryForObject("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'evaluaciones_correo_check3'", String.class);
        Assumptions.assumeTrue(def != null && def.contains("POLITICA_RETENER"), "V14 no esta aplicada en esta base");
        org.springframework.test.util.ReflectionTestUtils.setField(programado, "decidirRetencionPorPolitica", true);
        try {
            OrgPrueba org = crearOrg();
            Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.SENALES_LEER_CONTENIDO, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR,
                    Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_LIBERAR_SOLICITAR);
            Usuario aprobador = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_APROBAR);
            Usuario ajeno = usuario(crearOrg(), Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CORREO_LIBERAR_SOLICITAR);
            UUID f = fuente(org);
            String ordenes = clave(admin, f, "ORDENES");
            String ingesta = clave(admin, f, "INGESTA");
            nexoResponde();
            Ret a = retenidoEfectivo(org, f, ingesta, ordenes), b = retenidoEfectivo(org, f, ingesta, ordenes), c = retenidoEfectivo(org, f, ingesta, ordenes);
            java.time.Duration h24 = java.time.Duration.ofHours(24);
            try {
                // A: liberacion DIRECTA un segundo antes del limite
                reloj(a.desde().plus(h24).minusSeconds(1));
                web(post("/api/correo/senales/" + a.senal() + "/liberar"), admin, Map.of("motivo", "Falso positivo confirmado")).andExpect(status().isCreated())
                        .andExpect(jsonPath("$.estado").value("APROBADA")).andExpect(jsonPath("$.aprobacion").value("DIRECTA"));
                web(post("/api/correo/senales/" + a.senal() + "/liberar"), ajeno, Map.of("motivo", "otra organizacion")).andExpect(status().isNotFound());
                // C: solicitud DELEGADA dentro del plazo
                reloj(c.desde().plus(java.time.Duration.ofHours(23)));
                web(post("/api/correo/senales/" + c.senal() + "/liberar"), admin, Map.of("motivo", "Delego la liberacion", "delegar", true)).andExpect(status().isCreated())
                        .andExpect(jsonPath("$.estado").value("SOLICITADA"));
                // B: en el INSTANTE EXACTO del limite ya esta vencido (directo)
                reloj(b.desde().plus(h24));
                web(post("/api/correo/senales/" + b.senal() + "/liberar"), admin, Map.of("motivo", "Tarde")).andExpect(status().isConflict())
                        .andExpect(jsonPath("$.codigo").value("PLAZO_LIBERACION_VENCIDO"));
                assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ordenes_correo WHERE senal_id = ?", Integer.class, b.senal()), "no se creo ninguna orden fuera de plazo");
                // A: orden APROBADA que el gateway no tomo antes de vencer el plazo: no se entrega fuera de plazo
                gw(get("/api/ingesta/correo/ordenes"), ordenes, null).andExpect(status().isOk()).andExpect(jsonPath("$.ordenes.length()").value(0));
                assertEquals("CANCELADA/PLAZO_VENCIDO", ordenDe(a.senal()));
                // C: aprobacion tardia rechazada; el barrido deja la orden cancelada por plazo (sin entregar, sin borrar)
                java.time.Instant ahora = c.desde().plus(h24);
                reloj(ahora);
                String ordenC = jdbc.queryForObject("SELECT id::text FROM ordenes_correo WHERE senal_id = ?", String.class, c.senal());
                web(post("/api/correo/ordenes/" + ordenC + "/aprobar"), aprobador, Map.of()).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PLAZO_LIBERACION_VENCIDO"));
                ordenesSvc.barrer();
                assertEquals("CANCELADA/PLAZO_VENCIDO", ordenDe(c.senal()));
                // la lista conserva los tres, con el limite persistido (aplicada_at + 24 h) y el plazo vencido; las acciones las decide el backend
                var lista = JSON.readTree(web(get("/api/correo/retenidos"), admin, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
                int vistos = 0;
                for (JsonNode r : lista) {
                    for (Ret x : List.of(a, b, c)) {
                        if (!x.cola().equals(r.get("smtpQueueId").asString())) continue;
                        vistos++;
                        assertEquals(x.desde().plus(h24), java.time.Instant.parse(r.get("liberableHasta").asString()));
                        assertEquals(!ahora.isBefore(x.desde().plus(h24)), r.get("plazoVencido").asBoolean());
                    }
                }
                assertEquals(3, vistos);
            } finally {
                ordenesSvc.setReloj(java.time.Clock.systemUTC());
            }
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(programado, "decidirRetencionPorPolitica", false);
        }
    }

    @Test
    void abstencionDeIa1EsIncierta_SinVeredictoNiEntregaYElEstadoLoDistingue() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org);
        String ingesta = clave(admin, f, "INGESTA"), ordenes = clave(admin, f, "ORDENES");
        nexoResponde();
        String colaAbs = cola(), colaPend = cola();
        UUID abs = enviar(ingesta, colaAbs, "ABS dudoso");
        UUID pend = enviar(ingesta, colaPend, "LEG aun no procesado");
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() + interval '1 hour' WHERE id = ?", pend); // pendiente real: aun no vence
        assertEquals("INCIERTA", decidir(org, f, abs, colaAbs));
        assertNull(col(abs, "veredicto"));
        assertEquals("[\"ABSTENCION\"]", col(abs, "motivos"));
        gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(jsonPath("$.veredictos[?(@.smtpQueueId=='" + colaAbs + "')]").isEmpty());
        // la INCIERTA tambien se explica (por que no se entrego) sin cambiar su estado
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second' WHERE id = ?", abs);
        explicarHasta(abs);
        assertEquals("GENERADA", col(abs, "resultado_llm->>'explicacion_estado'"));
        assertEquals("INCIERTA", col(abs, "estado"));
        // consulta autorizada (ORDENES): INCIERTA es terminal; PENDIENTE no; otra cola no existe
        gw(get("/api/ingesta/correo/ordenes/evaluaciones/estado").param("cola", colaAbs).param("cola", colaPend).param("cola", cola()), ordenes, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.evaluaciones[0].estado").value("INCIERTA")).andExpect(jsonPath("$.evaluaciones[0].veredicto").doesNotExist())
                .andExpect(jsonPath("$.evaluaciones[1].estado").value("PENDIENTE")).andExpect(jsonPath("$.evaluaciones[2].estado").value("SIN_EVALUACION"));
        // permisos: la clave INGESTA no la consulta; ids invalidos o demasiados: 400
        gw(get("/api/ingesta/correo/ordenes/evaluaciones/estado").param("cola", colaAbs), ingesta, null).andExpect(status().isForbidden());
        gw(get("/api/ingesta/correo/ordenes/evaluaciones/estado").param("cola", "x"), ordenes, null).andExpect(status().isBadRequest());
        gw(get("/api/ingesta/correo/ordenes/evaluaciones/estado"), ordenes, null).andExpect(status().isBadRequest());
        // aislamiento: otra organizacion con su propia clave no ve estas colas
        OrgPrueba otra = crearOrg();
        Usuario adminOtra = usuario(otra, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        String ordenesOtra = clave(adminOtra, fuente(otra), "ORDENES");
        gw(get("/api/ingesta/correo/ordenes/evaluaciones/estado").param("cola", colaAbs), ordenesOtra, null).andExpect(jsonPath("$.evaluaciones[0].estado").value("SIN_EVALUACION"));
    }
}
