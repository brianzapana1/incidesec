package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.mockito.ArgumentMatchers;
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
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm.EvaluacionLlm;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm.Indicador;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.EvaluacionCorreoProgramado;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * F8 de extremo a extremo (doc 22) contra Incidesec_test: entrada del gateway (INGESTA) -> senal FILTRADO -> proceso programado con las DOS IA SIMULADAS
 * (@MockitoBean: no son modelos reales; esta prueba no valida la calidad de las IA) -> motor -> veredicto -> el gateway lo toma y confirma (ORDENES) ->
 * guardia de liberacion -> incidente automatico. Se omite si la tabla evaluaciones_correo (V10) aun no existe. Datos SINTETICOS; no hay Postfix real.
 * El asunto decide lo que responden las IA simuladas: LEG, PHI, SPA, FAL (la IA falla), DES (desacuerdo).
 */
@TestPropertySource(properties = { "incidesec.correo.evaluacion.habilitada=true", "incidesec.correo.evaluacion.permitir-modelo-no-validado=true",
        "incidesec.correo.evaluacion.motor=v1" }) // regresion de motor-correo-v1 (consenso de las dos IA); motor-correo-v2: MotorCorreoV2Test + pruebas de explicacion
class EvaluacionCorreoIT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;
    @Autowired CorreoIngestaService correo;
    @Autowired EvaluacionCorreoProgramado programado;
    @MockitoBean ClienteIa clienteIa;
    @MockitoBean EvaluadorCorreoLlm evaluadorLlm;

    private static final String SHA = "b".repeat(64);

    private record Usuario(UsuarioPrueba u, String token) {
    }

    @BeforeEach
    void preparar() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.evaluaciones_correo') IS NOT NULL", Boolean.class)),
                "V10 (evaluaciones_correo) no esta aplicada en esta base");
        when(clienteIa.clasificarCorreo(any(), any(), any())).thenAnswer(i -> {
            String asunto = i.getArgument(0);
            if (asunto.startsWith("FAL")) throw new ErrorEvaluacionIa(ErrorEvaluacionIa.NO_DISPONIBLE);
            String cat = asunto.startsWith("PHI") ? "PHISHING" : asunto.startsWith("SPA") ? "SPAM" : "LEGITIMO";
            var modelo = new ClasificacionCorreo.Modelo("it-modelo-1", "c".repeat(64), "BORRADOR", "tax-1");
            return new ClasificacionCorreo(cat, false, JSON.createObjectNode().put("phishing", 0.5).put("spam", 0.25), JSON.createObjectNode().put("phishing", 0.1).put("spam", 0.1), List.of(modelo), "correo-cascada-v1");
        });
        when(evaluadorLlm.evaluar(any(), any())).thenAnswer(i -> {
            JsonNode entrada = i.getArgument(0);
            String asunto = entrada.path("asunto").asString("");
            if (asunto.startsWith("FAL")) throw new ErrorEvaluacionIa(ErrorEvaluacionIa.SALIDA_INVALIDA);
            String cat = asunto.startsWith("PHI") ? "PHISHING" : asunto.startsWith("SPA") ? "SPAM" : asunto.startsWith("DES") ? "SPAM" : "LEGITIMO";
            List<Indicador> ind = cat.equals("LEGITIMO") ? List.of() : List.of(new Indicador("TEXTO", "texto sintetico"));
            return new EvaluacionLlm(cat, ind, "explicacion simulada", "llm-simulado");
        });
    }

    // ------------------------------------------------------------------------------------------------------------------------ ayudas

    private Usuario usuario(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "EVAL", permisos));
        return new Usuario(u, token(u));
    }

    private UUID fuente(OrgPrueba org, String configuracion) {
        return tx(() -> {
            UUID f = fuentes.insertar(org.id(), "CORREO", "gw-" + aleatorio(), "Gateway IT", "PUSH", null, configuracion, "vault:it/ref", null);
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

    private static JsonNode cuerpo(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static String cola() {
        return "Q" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    /** Lo que informaria el gateway tras aceptar el mensaje (F5): FILTRADO con accion SMTP RETENER. Devuelve la senal. */
    private UUID senal(OrgPrueba org, UUID fuente, String cola) {
        correo.ingerir(new ContextoFuente(org.id(), fuente), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid", "d@lab.invalid",
                "SINTETICO", "FILTRADO", Instant.now().minusSeconds(30), null, null, null, new BigDecimal("2.05"), null, "no action", "RETENER", null, null, null, null,
                null, null))));
        return jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?", UUID.class, org.id(), cola);
    }

    private Map<String, Object> entrada(String cola, String asunto, String accion, List<String> isc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("smtpQueueId", cola);
        m.put("sha256", SHA);
        m.put("remitente", "a@b.test");
        m.put("destinatarios", List.of("d@lab.invalid"));
        m.put("asunto", asunto);
        m.put("texto", "texto sintetico del correo");
        m.put("urls", List.of("http://ejemplo.invalid/x"));
        m.put("adjuntos", List.of(Map.of("nombre", "f.pdf", "tipo", "application/pdf", "tamano", 1234)));
        m.put("autenticacion", Map.of("spf", "PASS", "dkim", "NONE", "dmarc", "PASS"));
        m.put("indicadores", isc);
        m.put("accionPolitica", accion);
        m.put("versionPolitica", "local");
        m.put("truncado", false);
        m.put("fechaAceptacion", Instant.now().toString());
        return m;
    }

    private UUID enviar(String claveIngesta, Map<String, Object> e) throws Exception {
        return UUID.fromString(cuerpo(gw(post("/api/ingesta/correo/evaluaciones"), claveIngesta, e).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))).get("id").asString());
    }

    /** Procesa evaluaciones vencidas (puede haber ajenas en la base de pruebas) hasta que la indicada deja de estar en espera. */
    private String procesar(UUID id) {
        for (int i = 0; i < 100; i++) {
            programado.procesarSiguiente();
            String estado = jdbc.queryForObject("SELECT estado FROM evaluaciones_correo WHERE id = ?", String.class, id);
            boolean vencida = Boolean.TRUE.equals(jdbc.queryForObject("SELECT proximo_intento_at <= now() FROM evaluaciones_correo WHERE id = ?", Boolean.class, id));
            if (!estado.equals("PENDIENTE") && !estado.equals("EN_PROCESO") || (estado.equals("PENDIENTE") && !vencida)) return estado;
        }
        throw new AssertionError("la evaluacion no se proceso");
    }

    private void hacerVencida(UUID id, int intentos) {
        jdbc.update("UPDATE evaluaciones_correo SET proximo_intento_at = now() - interval '1 second', intentos = ? WHERE id = ?", intentos, id);
    }

    // ------------------------------------------------------------------------------------------------------------------------ pruebas

    @Test
    void entradaValidaIdempotenciaConflictoYAislamiento() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        UUID f = fuente(org, "{}");
        String ingesta = clave(admin, f, "INGESTA");
        String ordenes = clave(admin, f, "ORDENES");
        String cola = cola();
        Map<String, Object> e = entrada(cola, "LEG normal", "ENTREGAR", List.of("ISC_URL"));
        UUID id = enviar(ingesta, e);
        // repeticion con el mismo sha256: 200 con la misma fila
        gw(post("/api/ingesta/correo/evaluaciones"), ingesta, e).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()));
        // mismo mensaje con otro contenido: 409
        Map<String, Object> otro = new LinkedHashMap<>(e);
        otro.put("sha256", "d".repeat(64));
        gw(post("/api/ingesta/correo/evaluaciones"), ingesta, otro).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CONFLICTO_IDENTIDAD"));
        // validacion
        Map<String, Object> mala = new LinkedHashMap<>(e);
        mala.put("smtpQueueId", "x");
        gw(post("/api/ingesta/correo/evaluaciones"), ingesta, mala).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("ENTRADA_INVALIDA"));
        mala = new LinkedHashMap<>(e);
        mala.put("accionPolitica", "RECHAZAR");
        gw(post("/api/ingesta/correo/evaluaciones"), ingesta, mala).andExpect(status().isBadRequest());
        // una clave ORDENES no sirve para enviar evaluaciones, ni una INGESTA para tomar veredictos
        gw(post("/api/ingesta/correo/evaluaciones"), ordenes, e).andExpect(status().isForbidden());
        gw(get("/api/ingesta/correo/ordenes/veredictos"), ingesta, null).andExpect(status().isForbidden());
        // organizacion y fuente salen de la clave: la fila queda en la organizacion de la clave
        assertEquals(org.id(), jdbc.queryForObject("SELECT organizacion_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id));
        assertEquals(f, jdbc.queryForObject("SELECT fuente_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id));
        // otra organizacion: no ve la evaluacion de esta senal (404)
        UUID senal = senal(org, f, cola);
        OrgPrueba otraOrg = crearOrg();
        Usuario ajeno = usuario(otraOrg, Permisos.SENALES_LEER);
        web(get("/api/correo/senales/" + senal + "/evaluacion"), ajeno, null).andExpect(status().isNotFound());
        // una fuente de otro tipo / inactiva no recibe evaluaciones
        tx(() -> {
            fuentes.fijarActiva(org.id(), f, false);
            return null;
        });
        gw(post("/api/ingesta/correo/evaluaciones"), ingesta, entrada(cola(), "LEG", "ENTREGAR", List.of())).andExpect(status().is4xxClientError());
    }

    @Test
    void flujoCompletoRetenerLiberableGatewayYGuardia() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID f = fuente(org, "{\"evaluacionObligatoria\":true}");
        String ingesta = clave(admin, f, "INGESTA");
        String ordenes = clave(admin, f, "ORDENES");
        String cola = cola();
        UUID senal = senal(org, f, cola);

        // fuente con evaluacionObligatoria y sin evaluacion todavia: no se libera
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("EVALUACION_PENDIENTE"));
        UUID id = enviar(ingesta, entrada(cola, "LEG hola", "RETENER", List.of("ISC_URL")));
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "x")).andExpect(jsonPath("$.codigo").value("EVALUACION_PENDIENTE"));
        web(get("/api/correo/senales/" + senal + "/evaluacion"), solicita, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.veredicto").doesNotExist());
        gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(jsonPath("$.veredictos.length()").value(0)); // sin veredicto no hay nada que entregar

        // las dos IA coinciden (LEGITIMO) pero la politica pidio RETENER: RETENER_LIBERABLE
        assertEquals("DECIDIDA", procesar(id));
        assertEquals("RETENER_LIBERABLE", jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertEquals("motor-correo-v1", jdbc.queryForObject("SELECT version_motor FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertEquals(senal, jdbc.queryForObject("SELECT senal_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id));
        assertFalse(jdbc.queryForObject("SELECT modelo_validado FROM evaluaciones_correo WHERE id = ?", Boolean.class, id)); // el modelo simulado es BORRADOR
        assertEquals("PENDIENTE", jdbc.queryForObject("SELECT gateway_estado FROM evaluaciones_correo WHERE id = ?", String.class, id));
        // privacidad: al decidir se eliminan texto y urls; quedan hash y metadatos
        assertFalse(jdbc.queryForObject("SELECT jsonb_exists(entrada, 'texto') OR jsonb_exists(entrada, 'urls') FROM evaluaciones_correo WHERE id = ?", Boolean.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_correo WHERE id = ? AND (entrada::text LIKE '%texto sintetico%' OR entrada::text LIKE '%ejemplo.invalid%')",
                Integer.class, id));
        assertEquals(SHA, jdbc.queryForObject("SELECT sha256 FROM evaluaciones_correo WHERE id = ?", String.class, id).strip());

        // lo que ve la persona: sin texto
        String ev = web(get("/api/correo/senales/" + senal + "/evaluacion"), solicita, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("DECIDIDA"))
                .andExpect(jsonPath("$.veredicto").value("RETENER_LIBERABLE")).andExpect(jsonPath("$.categoria").value("LEGITIMO"))
                .andExpect(jsonPath("$.motivos[0]").value("POLITICA_RETENER")).andExpect(jsonPath("$.versionMotor").value("motor-correo-v1"))
                .andExpect(jsonPath("$.modeloValidado").value(false)).andExpect(jsonPath("$.gatewayEstado").value("PENDIENTE"))
                .andExpect(jsonPath("$.clasificador.categoria").value("LEGITIMO")).andExpect(jsonPath("$.clasificador.margen").doesNotExist()).andExpect(jsonPath("$.llm.categoria").value("LEGITIMO"))
                .andExpect(jsonPath("$.llm.modelo").value("llm-simulado")).andReturn().getResponse().getContentAsString();
        assertFalse(ev.contains("texto sintetico del correo"));
        assertFalse(ev.contains("\"texto\""));

        // retenidos: veredicto y liberable calculados por el servidor
        web(get("/api/correo/retenidos"), solicita, null).andExpect(status().isOk()).andExpect(jsonPath("$[0].evaluacionVeredicto").value("RETENER_LIBERABLE"))
                .andExpect(jsonPath("$[0].liberable").value(true)).andExpect(jsonPath("$[0].evaluacionCategoria").value("LEGITIMO"))
                .andExpect(jsonPath("$[0].evaluacionMotivos[0]").value("POLITICA_RETENER"));

        // gateway: toma, reintento de la misma clave, otra clave no lo ve ni lo cierra, resultado idempotente
        JsonNode v = cuerpo(gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(status().isOk()).andExpect(jsonPath("$.veredictos.length()").value(1)));
        assertEquals(id.toString(), v.get("veredictos").get(0).get("id").asString());
        assertEquals(cola, v.get("veredictos").get(0).get("smtpQueueId").asString());
        assertEquals(SHA, v.get("veredictos").get(0).get("sha256").asString());
        assertEquals("RETENER_LIBERABLE", v.get("veredictos").get(0).get("veredicto").asString());
        assertEquals("motor-correo-v1", v.get("veredictos").get(0).get("versionMotor").asString());
        gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(jsonPath("$.veredictos.length()").value(1));
        // una segunda clave ORDENES solo existe por rotacion (GATEWAY_YA_REGISTRADO): la anterior sigue vigente durante el solapamiento
        String idOrdenes = jdbc.queryForObject("SELECT id::text FROM credenciales_fuente WHERE organizacion_id = ? AND fuente_id = ? AND ambito = 'ORDENES'", String.class, org.id(), f);
        String otraClave = cuerpo(web(post("/api/integraciones/fuentes/" + f + "/credenciales/" + idOrdenes + "/rotar"), admin,
                Map.of("passwordActual", admin.u().password(), "solapamientoHoras", 1))).get("claveApi").asString();
        gw(get("/api/ingesta/correo/ordenes/veredictos"), otraClave, null).andExpect(jsonPath("$.veredictos.length()").value(0));
        String res = "/api/ingesta/correo/ordenes/veredictos/" + id + "/resultado";
        gw(post(res), otraClave, Map.of("estado", "APLICADO", "codigo", "APLICADO")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("GATEWAY_DISTINTO"));
        gw(post(res), ordenes, Map.of("estado", "OTRO", "codigo", "APLICADO")).andExpect(status().isBadRequest());
        gw(post(res), ordenes, Map.of("estado", "APLICADO", "codigo", "INVENTADO")).andExpect(status().isBadRequest());
        gw(post(res), ordenes, Map.of("estado", "APLICADO", "codigo", "APLICADO")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APLICADO"));
        gw(post(res), ordenes, Map.of("estado", "APLICADO", "codigo", "APLICADO")).andExpect(status().isOk()); // idempotente
        gw(post(res), ordenes, Map.of("estado", "FALLIDO", "codigo", "HASH_DISTINTO")).andExpect(status().isConflict());
        gw(get("/api/ingesta/correo/ordenes/veredictos"), ordenes, null).andExpect(jsonPath("$.veredictos.length()").value(0));
        gw(post("/api/ingesta/correo/ordenes/veredictos/" + UUID.randomUUID() + "/resultado"), ordenes, Map.of("estado", "APLICADO", "codigo", "APLICADO"))
                .andExpect(status().isNotFound());

        // RETENER_LIBERABLE si se puede liberar (la guardia no lo impide); sigue rigiendo el flujo de ordenes de siempre
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "revisado")).andExpect(status().isCreated());
        // auditoria en la senal
        assertTrue(jdbc.queryForList("SELECT accion FROM eventos_auditoria WHERE organizacion_id = ? AND entidad = 'senal' AND entidad_id = ?", String.class, org.id(), senal)
                .contains("CORREO_EVALUACION_DECIDIDA"));
    }

    /** Decision definitiva (2026-12-08): el CORREO NO crea incidentes automaticos, ni siquiera con la configuracion heredada incidentesAutomaticos=true. */
    @Test
    void phishingBloqueaYNoCreaIncidenteAutomaticoAunqueLaFuenteTengaLaConfiguracionHeredada() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID responsable = admin.u().id();
        UUID categoria = jdbc.queryForObject("INSERT INTO categorias_incidente (organizacion_id, codigo, nombre) VALUES (?, 'PHISHING', 'Phishing') RETURNING id", UUID.class, org.id());
        UUID f = fuente(org, "{\"incidentesAutomaticos\":true,\"incidentesCreadoPor\":\"" + responsable + "\",\"incidentesCategoriaPhishing\":\"" + categoria + "\"}");
        String ingesta = clave(admin, f, "INGESTA");
        String cola = cola();
        UUID senal = senal(org, f, cola);
        UUID id = enviar(ingesta, entrada(cola, "PHI cuenta bloqueada", "ENTREGAR", List.of()));
        assertEquals("DECIDIDA", procesar(id));
        assertEquals("BLOQUEAR", jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertEquals("PHISHING", jdbc.queryForObject("SELECT categoria FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertNull(jdbc.queryForObject("SELECT incidente_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id));
        assertNull(jdbc.queryForObject("SELECT incidente_motivo FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, org.id()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ? AND senal_id = ?", Integer.class, org.id(), senal));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion IN ('CORREO_INCIDENTE_AUTOMATICO','CORREO_INCIDENTE_OMITIDO')", Integer.class, org.id()));
        programado.procesarSiguiente(); // un reproceso tampoco crea nada
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, org.id()));
        // la senal sigue sin asociar (la persona decide si registra un incidente) y un BLOQUEAR nunca se libera; la lista lo marca
        assertNotEquals("ASOCIADA", jdbc.queryForObject("SELECT estado FROM senales WHERE id = ?", String.class, senal));
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "x")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("NO_LIBERABLE"));
        web(get("/api/correo/retenidos"), solicita, null).andExpect(jsonPath("$[0].evaluacionVeredicto").value("BLOQUEAR")).andExpect(jsonPath("$[0].liberable").value(false))
                .andExpect(jsonPath("$[0].evaluacionClasificacionIa").value("PHISHING")); // lo que predijo IA 1 (no la categoria persistida)
        web(get("/api/correo/senales/" + senal + "/evaluacion"), solicita, null).andExpect(jsonPath("$.incidenteId").doesNotExist())
                .andExpect(jsonPath("$.clasificador.margen").value(0.5)); // margen del clasificador de phishing (no es una probabilidad)
    }

    @Test
    void spamYPhishingNuncaCreanIncidenteYElSpamNoEsLiberable() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        UUID f = fuente(org, "{\"incidentesAutomaticos\":true,\"incidentesCreadoPor\":\"" + admin.u().id() + "\"}");
        String ingesta = clave(admin, f, "INGESTA");
        String colaP = cola(), colaS = cola();
        senal(org, f, colaP);
        senal(org, f, colaS);
        UUID phi = enviar(ingesta, entrada(colaP, "PHI x", "ENTREGAR", List.of()));
        UUID spa = enviar(ingesta, entrada(colaS, "SPA x", "ENTREGAR", List.of()));
        assertEquals("DECIDIDA", procesar(phi));
        assertEquals("DECIDIDA", procesar(spa));
        assertEquals("RETENER_NO_LIBERABLE", jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, spa));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_correo WHERE organizacion_id = ? AND incidente_id IS NOT NULL", Integer.class, org.id()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, org.id()));
    }

    @Test
    void fallosDeLasIaReintentanYAlAgotarseQuedanInciertasSinVeredicto() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID f = fuente(org, "{}");
        String ingesta = clave(admin, f, "INGESTA");
        String cola = cola();
        UUID senal = senal(org, f, cola);
        UUID id = enviar(ingesta, entrada(cola, "FAL la IA no responde", "ENTREGAR", List.of()));
        assertEquals("PENDIENTE", procesar(id)); // primer fallo: reintento en 1 minuto
        assertEquals(1, jdbc.queryForObject("SELECT intentos FROM evaluaciones_correo WHERE id = ?", Integer.class, id));
        assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT proximo_intento_at > now() + interval '30 seconds' FROM evaluaciones_correo WHERE id = ?", Boolean.class, id)));
        assertNull(jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
        for (int intento = 2; intento <= 5; intento++) {
            hacerVencida(id, intento - 1);
            assertEquals("PENDIENTE", procesar(id));
            assertEquals(intento, jdbc.queryForObject("SELECT intentos FROM evaluaciones_correo WHERE id = ?", Integer.class, id));
        }
        // espera 1, 2, 4, 8 y 16 minutos
        assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT proximo_intento_at > now() + interval '15 minutes' FROM evaluaciones_correo WHERE id = ?", Boolean.class, id)));
        hacerVencida(id, 5);
        assertEquals("INCIERTA", procesar(id));
        assertEquals("NO_APLICA", jdbc.queryForObject("SELECT gateway_estado FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertNull(jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertEquals("[\"IA_NO_DISPONIBLE\"]", jdbc.queryForObject("SELECT motivos::text FROM evaluaciones_correo WHERE id = ?", String.class, id).replace(" ", ""));
        web(get("/api/correo/senales/" + senal + "/evaluacion"), solicita, null).andExpect(jsonPath("$.estado").value("INCIERTA")).andExpect(jsonPath("$.veredicto").doesNotExist());
        // INCIERTA solo por falta de IA: no hay veredicto ni entrega automatica, pero una persona puede pedir la liberacion (la aprueba otra: no queda indefinidamente pendiente)
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "x")).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("SOLICITADA"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_correo WHERE id = ? AND entrada::text LIKE '%texto sintetico%'", Integer.class, id));
    }

    @Test
    void desacuerdoEsIncierto() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        UUID f = fuente(org, "{}");
        String cola = cola();
        senal(org, f, cola);
        UUID id = enviar(clave(admin, f, "INGESTA"), entrada(cola, "DES opiniones distintas", "ENTREGAR", List.of()));
        assertEquals("INCIERTA", procesar(id)); // clasificador LEGITIMO, LLM SPAM
        assertEquals("[\"DESACUERDO\"]", jdbc.queryForObject("SELECT motivos::text FROM evaluaciones_correo WHERE id = ?", String.class, id).replace(" ", ""));
    }

    @Test
    void laRegla1TecnicaBloqueaAunqueLasIaFallen() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        UUID f = fuente(org, "{}");
        String cola = cola();
        senal(org, f, cola);
        UUID id = enviar(clave(admin, f, "INGESTA"), entrada(cola, "FAL con adjunto", "ENTREGAR", List.of("ISC_ADJUNTO_EJECUTABLE")));
        assertEquals("DECIDIDA", procesar(id));
        assertEquals("BLOQUEAR", jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertEquals("MALWARE_INDICIO", jdbc.queryForObject("SELECT categoria FROM evaluaciones_correo WHERE id = ?", String.class, id));
    }

    @Test
    void sinSenalNoSeDecideYSePosponeSinGastarIntentos() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR); // ORDENES exige APROBAR (CredencialFuenteService)
        UUID f = fuente(org, "{}");
        String cola = cola();
        UUID id = enviar(clave(admin, f, "INGESTA"), entrada(cola, "LEG sin senal", "ENTREGAR", List.of()));
        assertEquals("PENDIENTE", procesar(id));
        assertEquals(0, jdbc.queryForObject("SELECT intentos FROM evaluaciones_correo WHERE id = ?", Integer.class, id));
        assertNull(jdbc.queryForObject("SELECT senal_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id));
        // la senal llega despues: ya se decide
        UUID senal = senal(org, f, cola);
        hacerVencida(id, 0);
        assertEquals("DECIDIDA", procesar(id));
        assertEquals(senal, jdbc.queryForObject("SELECT senal_id FROM evaluaciones_correo WHERE id = ?", UUID.class, id));
        assertEquals("ENTREGAR", jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
    }

    /** Referencia interna vencida/inexistente/manipulada (p. ej. el backend estuvo caido mas de 3 min): el mensaje NO va a la IA, no se conserva su texto, queda retenido y no es liberable. */
    @Test
    void mensajeQueSePresentaComoInternoPeroNoSePuedeVerificarNoVaALaIaYQuedaRetenido() throws Exception {
        OrgPrueba org = crearOrg();
        Usuario admin = usuario(org, Permisos.SENALES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_LIBERAR_APROBAR);
        Usuario solicita = usuario(org, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID f = fuente(org, "{}");
        String ingesta = clave(admin, f, "INGESTA");
        String cola = cola();
        UUID senal = senal(org, f, cola);
        Map<String, Object> e = entrada(cola, "IncideSec: codigo de verificacion [ref:AAAAAAAAAAAAAAAAAAAAAA]", "ENTREGAR", List.of());
        e.put("texto", "Su codigo de verificacion es: 482913 https://x.local/activar#t=SECRETO");
        UUID id = enviar(ingesta, e);
        assertEquals("INCIERTA", procesar(id));
        assertEquals("[\"INTERNO_NO_VERIFICABLE\"]", jdbc.queryForObject("SELECT motivos::text FROM evaluaciones_correo WHERE id = ?", String.class, id).replace(" ", ""));
        assertNull(jdbc.queryForObject("SELECT veredicto FROM evaluaciones_correo WHERE id = ?", String.class, id));
        assertNull(jdbc.queryForObject("SELECT resultado_clasificador::text FROM evaluaciones_correo WHERE id = ?", String.class, id), "sin IA 1");
        verify(clienteIa, never()).clasificarCorreo(contains("codigo de verificacion"), any(), any());
        verify(evaluadorLlm, never()).evaluar(ArgumentMatchers.<JsonNode>argThat(n -> n != null && (n.toString().contains("482913") || n.toString().contains("SECRETO"))), any());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_correo WHERE id = ? AND (entrada::text LIKE '%482913%' OR entrada::text LIKE '%SECRETO%')", Integer.class, id), "el codigo y el enlace no se conservan");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Integer.class, org.id()));
        web(post("/api/correo/senales/" + senal + "/liberar"), solicita, Map.of("motivo", "x")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("NO_LIBERABLE"));
    }
}
