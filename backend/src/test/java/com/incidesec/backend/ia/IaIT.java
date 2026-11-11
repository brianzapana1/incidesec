package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * Asistencia de IA por HTTP contra Incidesec_test (tablas reales modelos_ia/resultados_ia con sus triggers) y un DOBLE del servicio Python
 * (StubIa). Cubre RBAC por funcion, aislamiento entre organizaciones, permisos que limitan lo enviado, modelo no validado, abstencion,
 * fallos del proceso Python (caido, lento, malformado, 500, ids ajenos), inmutabilidad de la propuesta, decisiones, concurrencia y
 * auditoria sin textos. El servicio Python real se prueba en IaPythonRealIT.
 * Contexto propio (propiedades de IA): se cierra al terminar la clase para no retener conexiones de PostgreSQL (53300 en la suite).
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class IaIT extends IntegracionBase {

    @DynamicPropertySource
    static void ia(DynamicPropertyRegistry r) {
        int puerto = StubIa.iniciar();
        r.add("incidesec.ia.habilitada", () -> "true");
        r.add("incidesec.ia.url", () -> "http://127.0.0.1:" + puerto);
        r.add("incidesec.ia.timeout-ms", () -> "1000");
        r.add("incidesec.ia.clasificacion.permitir-no-validado", () -> "false");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        r.add("incidesec.ia.token", () -> "token-de-prueba-it");
    }

    private record Actor(UsuarioPrueba u, String token) {
    }

    private static final String[] TODO = { Permisos.IA_USAR, Permisos.IA_DECIDIR, Permisos.INCIDENTES_LEER, Permisos.EVIDENCIAS_LEER,
            Permisos.RIESGOS_LEER, Permisos.SENALES_LEER };

    @BeforeEach
    void limpiar() {
        StubIa.reiniciar();
        StubIa.versionModelo = "stub-" + aleatorio(); // version propia por prueba: el registro en modelos_ia no se comparte
    }

    private Actor actor(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "IA", permisos));
        return new Actor(u, token(u));
    }

    private UUID incidente(Actor a, String titulo, String descripcion) {
        return jdbc.queryForObject("INSERT INTO incidentes (organizacion_id, codigo, titulo, descripcion, creado_por) VALUES (?,?,?,?,?) RETURNING id",
                UUID.class, a.u().orgId(), "INC-IA-" + aleatorio(), titulo, descripcion, a.u().id());
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, Actor a, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + a.token());
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private JsonNode json(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private void validarModelo(UUID org) {
        jdbc.update("UPDATE modelos_ia SET estado = 'VALIDADO', validado_at = now(), activo = true WHERE organizacion_id = ? AND codigo = 'clasificador-incidentes' AND version_modelo = ?",
                org, StubIa.versionModelo);
    }

    @Test
    void lectorConMenosPermisosNoVeLoQueVioQuienPidio() throws Exception {
        OrgPrueba org = crearOrg();
        Actor completo = actor(org, TODO);
        Actor minimo = actor(org, Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.IA_DECIDIR);
        UUID inc = incidente(completo, "Ransomware", "Archivos cifrados");
        jdbc.update("INSERT INTO evidencias (organizacion_id, incidente_id, subida_por, nombre_original, ruta_privada, tamano_bytes, sha256) VALUES (?,?,?,?,?,?,?)",
                org.id(), inc, completo.u().id(), "nomina-secreta.xlsx", "privado/y", 10, "e".repeat(64));
        String id = json(enviar(post("/api/incidentes/" + inc + "/ia/resumen"), completo, null).andExpect(status().isCreated())).get("id").asString();
        String visto = enviar(get("/api/incidentes/" + inc + "/ia/sugerencias"), completo, null).andReturn().getResponse().getContentAsString();
        assertTrue(visto.contains("nomina-secreta.xlsx"), "quien tiene EVIDENCIAS_LEER si la ve");
        String lista = enviar(get("/api/incidentes/" + inc + "/ia/sugerencias"), minimo, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(lista.contains("nomina-secreta.xlsx"), "sin EVIDENCIAS_LEER no ve el nombre de la evidencia guardada");
        assertTrue(lista.contains("seccionesOcultas"));
        String decidida = enviar(post("/api/ia/sugerencias/" + id + "/decision"), minimo, Map.of("decision", "ACEPTADA")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(decidida.contains("nomina-secreta.xlsx"));
        String chat = json(enviar(post("/api/ia/asistente"), completo, Map.of("consulta", "senales", "incidenteId", inc.toString()))).get("resultadoId").asString();
        String guardado = jdbc.queryForObject("SELECT salida::text FROM resultados_ia WHERE id = ?", String.class, UUID.fromString(chat));
        assertTrue(guardado.contains("SENALES_LEER"), "el registro guarda que permisos uso su contexto");
    }

    @Test
    void similaresSinAntecedentesNoLlamaALaComparacion() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        UUID inc = incidente(a, "Unico", "Primer incidente de la organizacion");
        JsonNode s = json(enviar(post("/api/incidentes/" + inc + "/ia/similares"), a, null).andExpect(status().isCreated()));
        assertTrue(s.path("salida").path("sinAntecedentes").asBoolean() && s.path("salida").path("resultados").isEmpty());
        assertTrue(StubIa.recibidos("/v1/similares").isEmpty());
    }

    @Test
    void cuerpoDemasiadoGrandeSeRechazaAntesDeLeerlo() throws Exception {
        Actor a = actor(crearOrg(), TODO);
        enviar(post("/api/ia/asistente"), a, Map.of("consulta", "x", "relleno", "y".repeat(70_000))).andExpect(status().is(413));
        assertTrue(StubIa.RECIBIDOS.isEmpty());
    }

    @Test
    void modeloValidadoPeroNoActivoNoSeUsa() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        UUID inc = incidente(a, "Correo", "Texto");
        enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null); // registra BORRADOR
        jdbc.update("UPDATE modelos_ia SET estado = 'VALIDADO', validado_at = now() WHERE organizacion_id = ? AND version_modelo = ?", org.id(), StubIa.versionModelo);
        enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("MODELO_NO_VALIDADO"));
    }

    private int resultados(UUID org) {
        return jdbc.queryForObject("SELECT count(*) FROM resultados_ia WHERE organizacion_id = ?", Integer.class, org);
    }

    @Test
    void rbacPorFuncion() throws Exception {
        OrgPrueba org = crearOrg();
        Actor sinIa = actor(org, Permisos.INCIDENTES_LEER);
        Actor sinIncidentes = actor(org, Permisos.IA_USAR);
        Actor sinDecidir = actor(org, Permisos.IA_USAR, Permisos.INCIDENTES_LEER);
        UUID inc = incidente(sinIa, "Correo raro", "Descripcion");
        for (String r : List.of("clasificacion", "similares", "resumen")) {
            enviar(post("/api/incidentes/" + inc + "/ia/" + r), sinIa, null).andExpect(status().isForbidden());
            enviar(post("/api/incidentes/" + inc + "/ia/" + r), sinIncidentes, null).andExpect(status().isForbidden());
        }
        enviar(get("/api/ia/estado"), sinIa, null).andExpect(status().isForbidden());
        enviar(post("/api/ia/asistente"), sinIa, Map.of("consulta", "ayuda")).andExpect(status().isForbidden());
        enviar(get("/api/incidentes/" + inc + "/ia/sugerencias"), sinIncidentes, null).andExpect(status().isForbidden());
        UUID id = UUID.fromString(json(enviar(post("/api/incidentes/" + inc + "/ia/resumen"), sinDecidir, null).andExpect(status().isCreated())).get("id").asString());
        enviar(post("/api/ia/sugerencias/" + id + "/decision"), sinDecidir, Map.of("decision", "ACEPTADA")).andExpect(status().isForbidden());
        assertTrue(StubIa.RECIBIDOS.size() == 1, "solo la llamada autorizada llego al servicio de IA");
    }

    @Test
    void aislamientoEntreOrganizaciones() throws Exception {
        OrgPrueba orgA = crearOrg(), orgB = crearOrg();
        Actor a = actor(orgA, TODO), b = actor(orgB, TODO);
        UUID incA = incidente(a, "Phishing A", "Texto de A");
        UUID otroA = incidente(a, "Otro A", "Mas texto de A");
        UUID incB = incidente(b, "Secreto B", "Texto confidencial de la organizacion B");
        for (String r : List.of("clasificacion", "similares", "resumen")) enviar(post("/api/incidentes/" + incB + "/ia/" + r), a, null).andExpect(status().isNotFound());
        enviar(get("/api/incidentes/" + incB + "/ia/sugerencias"), a, null).andExpect(status().isNotFound());
        enviar(post("/api/ia/asistente"), a, Map.of("consulta", "estado del incidente", "incidenteId", incB.toString())).andExpect(status().isNotFound());
        assertTrue(StubIa.RECIBIDOS.isEmpty(), "nada de B se envio al servicio de IA");

        enviar(post("/api/incidentes/" + incA + "/ia/similares"), a, null).andExpect(status().isCreated());
        Set<String> enviados = new java.util.HashSet<>();
        StubIa.recibidos("/v1/similares").get(0).path("documentos").forEach(d -> enviados.add(d.path("id").asString()));
        assertTrue(enviados.contains(otroA.toString()) && !enviados.contains(incB.toString()) && !enviados.contains(incA.toString()));
        assertFalse(StubIa.RECIBIDOS.toString().contains("confidencial"), "ningun texto de B en lo enviado");

        UUID sugB = UUID.fromString(json(enviar(post("/api/incidentes/" + incB + "/ia/resumen"), b, null).andExpect(status().isCreated())).get("id").asString());
        enviar(post("/api/ia/sugerencias/" + sugB + "/decision"), a, Map.of("decision", "ACEPTADA")).andExpect(status().isNotFound());
    }

    @Test
    void permisosLimitanLoQueSeEnviaALaIa() throws Exception {
        OrgPrueba org = crearOrg();
        Actor completo = actor(org, TODO);
        Actor minimo = actor(org, Permisos.IA_USAR, Permisos.INCIDENTES_LEER);
        UUID inc = incidente(completo, "Ransomware", "Archivos cifrados");
        jdbc.update("INSERT INTO evidencias (organizacion_id, incidente_id, subida_por, nombre_original, ruta_privada, tamano_bytes, sha256) VALUES (?,?,?,?,?,?,?)",
                org.id(), inc, completo.u().id(), "captura.png", "privado/x", 10, "d".repeat(64));
        enviar(post("/api/incidentes/" + inc + "/ia/resumen"), minimo, null).andExpect(status().isCreated());
        JsonNode ctx = StubIa.recibidos("/v1/resumen").get(0).path("contexto");
        assertTrue(ctx.path("evidencias").isMissingNode() && ctx.path("riesgo").isMissingNode() && ctx.path("senales").isMissingNode());
        JsonNode r = json(enviar(post("/api/incidentes/" + inc + "/ia/resumen"), completo, null).andExpect(status().isCreated()));
        JsonNode ctx2 = StubIa.recibidos("/v1/resumen").get(1).path("contexto");
        assertEquals(1, ctx2.path("evidencias").size());
        assertFalse(ctx2.toString().contains("privado/x"), "nunca se envia la ruta privada del archivo");
        assertTrue(r.path("referencias").toString().contains("evidencia"));
        StubIa.MODOS.put("/v1/resumen", StubIa.Modo.ID_AJENO); // evidencia que Spring no envio: se rechaza y no se guarda
        int antes = resultados(org.id());
        enviar(post("/api/incidentes/" + inc + "/ia/resumen"), completo, null).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.codigo").value("IA_RESPUESTA_INVALIDA"));
        StubIa.MODOS.put("/v1/resumen", StubIa.Modo.GENERATIVO);
        enviar(post("/api/incidentes/" + inc + "/ia/resumen"), completo, null).andExpect(status().isBadGateway());
        assertEquals(antes, resultados(org.id()));
    }

    @Test
    void clasificacionExigeModeloValidadoYRegistraAbstencion() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        UUID inc = incidente(a, "Correo del banco", "Piden la clave en un enlace");
        enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("MODELO_NO_VALIDADO"));
        assertEquals("BORRADOR", jdbc.queryForObject("SELECT estado FROM modelos_ia WHERE organizacion_id = ? AND codigo = 'clasificador-incidentes'",
                String.class, org.id()));
        assertEquals(0, resultados(org.id()), "sin modelo validado no se guarda ninguna prediccion");

        validarModelo(org.id()); // simula la decision humana de validar el modelo para esta organizacion
        JsonNode s = json(enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(status().isCreated()));
        assertEquals("PENDIENTE", s.get("decision").asString());
        assertEquals("PHISHING", s.path("salida").path("categoriaCanonica").asString());
        assertFalse(s.path("salida").path("aplicable").asBoolean(), "la organizacion no tiene una categoria PHISHING: no aplicable");
        assertTrue(s.path("salida").path("datosEnsayo").asBoolean() && s.path("salida").path("metodo").asString().contains("no probabilidad"));
        assertEquals(64, jdbc.queryForObject("SELECT length(hash_contexto) FROM resultados_ia WHERE id = ?", Integer.class, UUID.fromString(s.get("id").asString())));

        jdbc.update("INSERT INTO categorias_incidente (organizacion_id, codigo, nombre) VALUES (?, 'phishing', 'Suplantacion')", org.id());
        JsonNode s2 = json(enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(status().isCreated()));
        assertTrue(s2.path("salida").path("aplicable").asBoolean() && s2.path("salida").path("categoriaNombre").asString().equals("Suplantacion"));

        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        JsonNode ab = json(enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(status().isCreated()));
        assertEquals("NO_APLICA", ab.get("decision").asString());
        assertTrue(ab.path("salida").path("categoriaCanonica").isNull() && ab.path("salida").path("abstencion").asBoolean());
        enviar(post("/api/ia/sugerencias/" + ab.get("id").asString() + "/decision"), a, Map.of("decision", "ACEPTADA")).andExpect(status().isConflict());

        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.SHA_DISTINTO);
        enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(jsonPath("$.codigo").value("MODELO_INCONSISTENTE"));
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.SIN_MODELO);
        enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("MODELO_NO_DISPONIBLE"));
    }

    @Test
    void fallosDelProcesoPythonNoGuardanNada() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        UUID inc = incidente(a, "Alerta", "Texto");
        incidente(a, "Antecedente", "Texto previo");
        Map<StubIa.Modo, String> esperado = Map.of(StubIa.Modo.CAIDO, "IA_NO_DISPONIBLE", StubIa.Modo.LENTO, "IA_NO_DISPONIBLE",
                StubIa.Modo.MALFORMADO, "IA_NO_DISPONIBLE", StubIa.Modo.ERROR_500, "IA_RESPUESTA_INVALIDA", StubIa.Modo.ID_AJENO, "IA_RESPUESTA_INVALIDA");
        for (var e : esperado.entrySet()) {
            StubIa.MODOS.put("/v1/similares", e.getKey());
            enviar(post("/api/incidentes/" + inc + "/ia/similares"), a, null).andExpect(jsonPath("$.codigo").value(e.getValue()));
        }
        assertEquals(0, resultados(org.id()));
        StubIa.MODOS.put("/v1/estado", StubIa.Modo.CAIDO);
        JsonNode est = json(enviar(get("/api/ia/estado"), a, null).andExpect(status().isOk()));
        assertFalse(est.get("servicioDisponible").asBoolean());
        assertFalse(est.get("clasificadorDisponible").asBoolean());
    }

    @Test
    void decisionesInmutabilidadYAuditoriaSinTextos() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        String marca = "MARCA-" + aleatorio();
        UUID inc = incidente(a, "Fuerza bruta " + marca, "Intentos fallidos " + marca);
        incidente(a, "Antecedente", "Intentos fallidos previos");
        String id = json(enviar(post("/api/incidentes/" + inc + "/ia/similares"), a, null).andExpect(status().isCreated())).get("id").asString();
        String sinMotivo = json(enviar(post("/api/incidentes/" + inc + "/ia/resumen"), a, null)).get("id").asString();
        enviar(post("/api/ia/sugerencias/" + sinMotivo + "/decision"), a, Map.of("decision", "RECHAZADA")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DECISION_INVALIDA"));
        enviar(post("/api/ia/sugerencias/" + sinMotivo + "/decision"), a, Map.of("decision", "ACEPTADA", "salidaModificada", Map.of("x", 1)))
                .andExpect(status().isBadRequest());
        enviar(post("/api/ia/sugerencias/" + sinMotivo + "/decision"), a, Map.of("decision", "OTRA")).andExpect(status().isBadRequest());

        String original = jdbc.queryForObject("SELECT salida::text FROM resultados_ia WHERE id = ?", String.class, UUID.fromString(id));
        String motivo = "No es util " + marca;
        JsonNode d = json(enviar(post("/api/ia/sugerencias/" + id + "/decision"), a, Map.of("decision", "MODIFICADA", "motivo", motivo,
                "salidaModificada", Map.of("relevantes", List.of()))).andExpect(status().isOk()));
        assertEquals("MODIFICADA", d.get("decision").asString());
        assertEquals(a.u().id().toString(), d.get("decisionPor").asString());
        assertEquals(original, jdbc.queryForObject("SELECT salida::text FROM resultados_ia WHERE id = ?", String.class, UUID.fromString(id)));
        enviar(post("/api/ia/sugerencias/" + id + "/decision"), a, Map.of("decision", "ACEPTADA")).andExpect(status().isConflict());
        assertThrows(Exception.class, () -> jdbc.update("UPDATE resultados_ia SET salida = '{}'::jsonb WHERE id = ?", UUID.fromString(id)));
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM resultados_ia WHERE id = ?", UUID.fromString(id)));

        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'DECISION_IA' AND entidad_id = ?",
                Integer.class, org.id(), UUID.fromString(id)));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'IA_SUGERENCIA_DECIDIDA' AND entidad_id = ?",
                Integer.class, org.id(), UUID.fromString(id)));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND (coalesce(antes::text,'') || coalesce(despues::text,'')) LIKE ?",
                Integer.class, org.id(), "%" + marca + "%"), "la auditoria no copia textos de incidentes ni motivos");

        JsonNode lista = json(enviar(get("/api/incidentes/" + inc + "/ia/sugerencias"), a, null).andExpect(status().isOk()));
        assertEquals(2, lista.size());
    }

    @Test
    void modificarClasificacionSoloConTaxonomiaV2() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        UUID inc = incidente(a, "Correo", "Texto");
        enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null); // registra el modelo BORRADOR
        validarModelo(org.id());
        String id = json(enviar(post("/api/incidentes/" + inc + "/ia/clasificacion"), a, null)).get("id").asString();
        enviar(post("/api/ia/sugerencias/" + id + "/decision"), a, Map.of("decision", "MODIFICADA", "motivo", "m", "salidaModificada", Map.of("categoriaCanonica", "SPAM")))
                .andExpect(status().isBadRequest());
        enviar(post("/api/ia/sugerencias/" + id + "/decision"), a, Map.of("decision", "MODIFICADA", "motivo", "m", "salidaModificada", Map.of("estado", "FUERA_DE_ALCANCE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.salidaModificada.estado").value("FUERA_DE_ALCANCE"))
                .andExpect(jsonPath("$.salida.categoriaCanonica").value("PHISHING"));
    }

    @Test
    void decisionesConcurrentesSoloUnaGana() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        UUID inc = incidente(a, "Concurrencia", "Texto");
        String id = json(enviar(post("/api/incidentes/" + inc + "/ia/resumen"), a, null)).get("id").asString();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Integer>> f = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            f.add(pool.submit(() -> {
                salida.await();
                return enviar(post("/api/ia/sugerencias/" + id + "/decision"), a, Map.of("decision", "ACEPTADA")).andReturn().getResponse().getStatus();
            }));
        }
        salida.countDown();
        Map<Integer, Integer> conteo = new HashMap<>();
        for (Future<Integer> x : f) conteo.merge(x.get(), 1, Integer::sum);
        pool.shutdown();
        assertEquals(Map.of(200, 1, 409, 3), conteo);
    }

    @Test
    void asistenteValidaReferenciasYLimites() throws Exception {
        OrgPrueba org = crearOrg();
        Actor a = actor(org, TODO);
        Actor sinSenales = actor(org, Permisos.IA_USAR);
        enviar(post("/api/ia/asistente"), a, Map.of("consulta", "x".repeat(2001))).andExpect(status().isBadRequest());
        JsonNode r = json(enviar(post("/api/ia/asistente"), a, Map.of("consulta", "senales pendientes")).andExpect(status().isOk()));
        assertEquals("SENALES_PENDIENTES", r.get("intencion").asString());
        assertTrue(StubIa.recibidos("/v1/asistente").get(0).path("contexto").has("senales_pendientes"));
        assertEquals("NO_APLICA", jdbc.queryForObject("SELECT decision FROM resultados_ia WHERE id = ?", String.class, UUID.fromString(r.get("resultadoId").asString())));
        UUID inc = incidente(a, "Incidente", "Texto");
        enviar(post("/api/ia/asistente"), sinSenales, Map.of("consulta", "estado", "incidenteId", inc.toString())).andExpect(status().isOk());
        JsonNode ctx = StubIa.recibidos("/v1/asistente").get(1).path("contexto");
        assertTrue(ctx.path("incidente").isMissingNode() && ctx.path("senales_pendientes").isMissingNode(), "sin INCIDENTES_LEER ni SENALES_LEER no se envia nada");
        StubIa.MODOS.put("/v1/asistente", StubIa.Modo.ID_AJENO);
        enviar(post("/api/ia/asistente"), a, Map.of("consulta", "senales")).andExpect(status().isBadGateway());
    }
}
