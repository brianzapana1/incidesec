package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * Registro persistente de riesgos (V13) sobre Incidesec_test: valor y nivel calculados por el backend con la matriz, aprobacion por otra persona, residual solo con control VERIFICADO,
 * separacion de funciones en la verificacion, vinculacion a incidentes, paginacion de 7 y aislamiento entre organizaciones. El modelo es un FIXTURE de prueba (no una decision aprobada).
 */
class RegistroRiesgoIT extends IntegracionBase {

    private record Persona(UsuarioPrueba u, String token) {
    }

    private Persona persona(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "RR", permisos));
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class))) {
            jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, respuestas_cifradas,"
                    + " clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 1, 'fixture', 'FINALIZADO', 'fixture', now(), ?, ?, 'fixture', ?, ?, now(), ?)"
                    + " ON CONFLICT DO NOTHING", org.id(), u.id(), new byte[40], u.id(), u.id(), u.id());
        }
        return new Persona(u, token(u));
    }

    private void modeloVigente(OrgPrueba org) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)"
                + " VALUES (?, ?, 'FIXTURE_RR', 1, 'fixture de prueba', '{\"1\":\"p1\"}'::jsonb, '{\"1\":\"i1\"}'::jsonb, true)", id, org.id());
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                int v = p * i;
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", id, p, i, v, v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO", 1);
            }
        }
    }

    private String nombre(Persona p) {
        return jdbc.queryForObject("SELECT nombre FROM usuarios WHERE id = ?", String.class, p.u().id());
    }

    private ResultActions enviar(MockHttpServletRequestBuilder r, Persona p, Object cuerpo) throws Exception {
        r = r.header("Authorization", "Bearer " + p.token());
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private static JsonNode cuerpo(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> nuevo(String titulo, int p, int i) {
        return Map.of("titulo", titulo, "amenaza", "Ransomware en el servidor de archivos", "vulnerabilidad", "Sin copias fuera de linea", "consecuencia", "Perdida de informacion contable",
                "probabilidad", p, "impacto", i);
    }

    private UUID incidente(Persona p) throws Exception {
        return UUID.fromString(cuerpo(enviar(post("/api/incidentes"), p, Map.of("titulo", "Inc " + aleatorio(), "descripcion", "d")).andExpect(status().isCreated())).get("id").asString());
    }

    @Test
    void altasConcurrentesGeneranCodigosDistintosSinColisionNiConflictoEnRiesgosYControlesYSinMezclarOrganizaciones() throws Exception {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL", Boolean.class)), "V13 no esta aplicada en esta base");
        OrgPrueba a = crearOrg(), b = crearOrg();
        modeloVigente(a);
        modeloVigente(b);
        String[] permisos = { Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR };
        Persona pa = persona(a, permisos), pb = persona(b, permisos);
        int n = 8;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(n * 2);
        var listos = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<Integer>> fs = new java.util.ArrayList<>();
        java.util.List<java.util.concurrent.Future<String>> codigos = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            final int k = i;
            for (Persona quien : java.util.List.of(pa, pb)) {
                java.util.concurrent.Future<String> f = pool.submit(() -> {
                    listos.await();
                    var res = enviar(post("/api/riesgos/registro"), quien, nuevo("Concurrente " + k, 3, 3)).andReturn().getResponse();
                    return res.getStatus() == 201 ? JSON.readTree(res.getContentAsString()).get("codigo").asString() : "HTTP" + res.getStatus();
                });
                codigos.add(f);
            }
        }
        listos.countDown();
        java.util.Set<String> deA = new java.util.TreeSet<>(), deB = new java.util.TreeSet<>();
        for (int i = 0; i < codigos.size(); i++) (i % 2 == 0 ? deA : deB).add(codigos.get(i).get());
        pool.shutdown();
        var esperados = new java.util.TreeSet<String>();
        for (int i = 1; i <= n; i++) esperados.add("RR-" + String.format("%06d", i));
        assertEquals(esperados, deA, "organizacion A: " + n + " codigos distintos y correlativos, sin HTTP 409/500");
        assertEquals(esperados, deB, "organizacion B: su propia secuencia, sin mezclar con A");
        // controles concurrentes sobre un mismo riesgo
        String riesgoId = cuerpo(enviar(post("/api/riesgos/registro"), pa, nuevo("Para controles", 2, 2)).andExpect(status().isCreated())).get("id").asString();
        var pool2 = java.util.concurrent.Executors.newFixedThreadPool(6);
        var go = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<String>> cs = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            final int k = i;
            cs.add(pool2.submit(() -> {
                go.await();
                var res = enviar(post("/api/riesgos/registro/" + riesgoId + "/controles"), pa, Map.of("descripcion", "Control " + k, "tipo", "PREVENTIVO")).andReturn().getResponse();
                return res.getStatus() == 201 ? JSON.readTree(res.getContentAsString()).get("codigo").asString() : "HTTP" + res.getStatus();
            }));
        }
        go.countDown();
        java.util.Set<String> ctrl = new java.util.TreeSet<>();
        for (var f : cs) ctrl.add(f.get());
        pool2.shutdown();
        assertEquals(java.util.Set.of("C-01", "C-02", "C-03", "C-04", "C-05", "C-06"), ctrl);
    }

    @Test
    void recorridoCompletoDelRegistroDeRiesgos() throws Exception {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL", Boolean.class)), "V13 no esta aplicada en esta base");
        OrgPrueba org = crearOrg();
        modeloVigente(org);
        String[] permisos = { Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR };
        Persona autor = persona(org, permisos), aprobador = persona(org, permisos), responsable = persona(org, permisos);
        Persona soloLee = persona(org, Permisos.RIESGOS_LEER);

        // el cliente solo envia P e I: el valor y el nivel los calcula el backend (aunque envie otros)
        JsonNode r = cuerpo(enviar(post("/api/riesgos/registro"), autor, Map.of("titulo", "Ransomware", "amenaza", "a", "vulnerabilidad", "v", "consecuencia", "c", "probabilidad", 4, "impacto", 4,
                "valor", 1, "nivel", "BAJO")).andExpect(status().isCreated()));
        String id = r.get("id").asString();
        assertEquals("RR-000001", r.get("codigo").asString());
        assertEquals(16, r.get("inherente").get("valor").asInt());
        assertEquals("ALTO", r.get("inherente").get("nivel").asString());
        assertEquals("PROPUESTO", r.get("estado").asString());
        enviar(post("/api/riesgos/registro"), soloLee, nuevo("x", 1, 1)).andExpect(status().isForbidden());
        enviar(post("/api/riesgos/registro"), autor, nuevo("fuera de rango", 6, 1)).andExpect(status().isBadRequest());

        // aprobar: no quien lo propuso
        enviar(post("/api/riesgos/registro/" + id + "/aprobar"), autor, null).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("MISMO_USUARIO"));
        // el residual exige riesgo aprobado y control verificado
        enviar(put("/api/riesgos/registro/" + id + "/residual"), autor, Map.of("probabilidad", 2, "impacto", 2)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RIESGO_NO_APROBADO"));
        enviar(post("/api/riesgos/registro/" + id + "/aprobar"), aprobador, Map.of("motivo", "revisado")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADO"));
        enviar(put("/api/riesgos/registro/" + id + "/residual"), autor, Map.of("probabilidad", 2, "impacto", 2)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RESIDUAL_SIN_CONTROL_VERIFICADO"));

        // control: recomendado -> planificado -> implementado (con evidencia) -> verificado por OTRA persona
        JsonNode c = cuerpo(enviar(post("/api/riesgos/registro/" + id + "/controles"), autor, Map.of("descripcion", "Copias fuera de linea semanales", "tipo", "PREVENTIVO")).andExpect(status().isCreated()));
        String cid = c.get("id").asString();
        assertEquals("RECOMENDADO", c.get("estado").asString());
        assertEquals("C-01", c.get("codigo").asString());
        String plan = "/api/riesgos/registro/" + id + "/controles/" + cid + "/estado";
        enviar(put(plan), autor, Map.of("estado", "PLANIFICADO")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PLAN_INCOMPLETO"));
        enviar(put(plan), autor, Map.of("estado", "PLANIFICADO", "responsableId", responsable.u().id().toString(), "fechaObjetivo", LocalDate.now().plusDays(30).toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PLANIFICADO"));
        enviar(put(plan), autor, Map.of("estado", "IMPLEMENTADO")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EVIDENCIA_REQUERIDA"));
        UUID inc = incidente(autor);
        UUID evidencia = UUID.randomUUID();
        jdbc.update("INSERT INTO evidencias (id, organizacion_id, incidente_id, subida_por, nombre_original, ruta_privada, tamano_bytes, sha256) VALUES (?,?,?,?,?,?,?,?)", evidencia, org.id(), inc,
                autor.u().id(), "prueba-copia.txt", "privado/" + aleatorio(), 10, "e".repeat(64));
        // integridad (S98): la evidencia debe ser de un incidente VINCULADO al riesgo; sin vinculo, 400 aunque exista en la organizacion
        enviar(put(plan), autor, Map.of("estado", "IMPLEMENTADO", "evidenciaId", evidencia.toString())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("EVIDENCIA_INVALIDA"));
        enviar(get("/api/riesgos/registro/" + id + "/evidencias"), autor, null).andExpect(status().isForbidden()); // sin EVIDENCIAS_LEER no se listan evidencias
        enviar(post("/api/riesgos/registro/" + id + "/incidentes/" + inc), autor, null).andExpect(status().isOk()).andExpect(jsonPath("$[0]").value(inc.toString()));
        enviar(put(plan), autor, Map.of("estado", "IMPLEMENTADO", "evidenciaId", evidencia.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("IMPLEMENTADO"));
        enviar(put(plan), responsable, Map.of("estado", "VERIFICADO")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("SEPARACION_DE_FUNCIONES"));
        enviar(put(plan), aprobador, Map.of("estado", "VERIFICADO")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("VERIFICADO"));
        enviar(put("/api/riesgos/registro/" + id + "/controles/" + UUID.randomUUID() + "/estado"), autor, Map.of("estado", "RECHAZADO")).andExpect(status().isNotFound());

        // residual con control verificado; nunca mayor que el inherente; el objetivo igual
        enviar(put("/api/riesgos/registro/" + id + "/residual"), autor, Map.of("probabilidad", 5, "impacto", 5)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("RESIDUAL_MAYOR_QUE_INHERENTE"));
        enviar(put("/api/riesgos/registro/" + id + "/residual"), autor, Map.of("probabilidad", 2, "impacto", 3)).andExpect(status().isOk())
                .andExpect(jsonPath("$.residual.valor").value(6)).andExpect(jsonPath("$.residual.nivel").value("MEDIO")).andExpect(jsonPath("$.controlesVerificados").value(1));
        enviar(put("/api/riesgos/registro/" + id + "/objetivo"), autor, Map.of("probabilidad", 1, "impacto", 2)).andExpect(status().isOk()).andExpect(jsonPath("$.objetivo.valor").value(2));

        // incidente ya vinculado arriba; el de otra organizacion no existe para esta
        OrgPrueba otra = crearOrg();
        modeloVigente(otra);
        Persona ajeno = persona(otra, permisos);
        UUID incAjeno = incidente(ajeno);
        enviar(post("/api/riesgos/registro/" + id + "/incidentes/" + incAjeno), autor, null).andExpect(status().isNotFound());
        // aislamiento: la otra organizacion no ve ni este riesgo ni sus controles, y su lista esta vacia
        enviar(get("/api/riesgos/registro/" + id), ajeno, null).andExpect(status().isNotFound());
        enviar(put("/api/riesgos/registro/" + id + "/controles/" + cid + "/estado"), ajeno, Map.of("estado", "RECHAZADO")).andExpect(status().isNotFound());
        enviar(get("/api/riesgos/registro"), ajeno, null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        // selectores (S98): personas activas de la propia organizacion, buscables; nunca las de otra
        enviar(get("/api/riesgos/registro/responsables?q=" + nombre(responsable).substring(0, 4)), soloLee, null).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='" + responsable.u().id() + "')]").exists());
        enviar(get("/api/riesgos/registro/responsables?q=" + nombre(ajeno).substring(0, 4)), soloLee, null).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='" + ajeno.u().id() + "')]").doesNotExist());
        enviar(get("/api/riesgos/registro/responsables?q=%25"), soloLee, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0)); // el comodin del cliente se escapa
        // informe consolidado: valoracion, controles con nombres, evidencias del incidente vinculado e historial de auditoria
        enviar(get("/api/riesgos/registro/" + id + "/informe"), soloLee, null).andExpect(status().isOk()).andExpect(jsonPath("$.riesgo.inherente.valor").value(16))
                .andExpect(jsonPath("$.riesgo.residual.valor").value(6)).andExpect(jsonPath("$.riesgo.objetivo.valor").value(2)).andExpect(jsonPath("$.aprobadoPorNombre").value(nombre(aprobador)))
                .andExpect(jsonPath("$.controles[0].responsable").value(nombre(responsable))).andExpect(jsonPath("$.controles[0].evidencia").value("prueba-copia.txt"))
                .andExpect(jsonPath("$.incidentes.length()").value(1)).andExpect(jsonPath("$.historial[?(@.accion=='RIESGO_APROBADO')]").exists())
                .andExpect(jsonPath("$.historial[?(@.accion=='CONTROL_RIESGO_ESTADO')]").exists());
        enviar(get("/api/riesgos/registro/" + id + "/informe"), ajeno, null).andExpect(status().isNotFound());
        // el selector de evidencias (con EVIDENCIAS_LEER) lista solo la del incidente vinculado
        Persona conEvidencias = persona(org, Permisos.RIESGOS_LEER, Permisos.EVIDENCIAS_LEER);
        enviar(get("/api/riesgos/registro/" + id + "/evidencias"), conEvidencias, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].nombre").value("prueba-copia.txt"));
        // propuesta de Nexo: permisos de IA e incidente, autorizacion expresa y aislamiento; sin modelo habilitado en la prueba no inventa nada
        enviar(post("/api/riesgos/registro/propuesta-nexo"), autor, Map.of("incidenteId", inc.toString(), "autorizo", true, "idioma", "es")).andExpect(status().isForbidden()); // falta IA_USAR
        Persona conIa = persona(org, Permisos.RIESGOS_EVALUAR, Permisos.IA_USAR, Permisos.INCIDENTES_LEER);
        enviar(post("/api/riesgos/registro/propuesta-nexo"), conIa, Map.of("incidenteId", inc.toString(), "autorizo", false, "idioma", "es")).andExpect(status().isBadRequest());
        Persona ajenoIa = persona(otra, Permisos.RIESGOS_EVALUAR, Permisos.IA_USAR, Permisos.INCIDENTES_LEER);
        enviar(post("/api/riesgos/registro/propuesta-nexo"), ajenoIa, Map.of("incidenteId", inc.toString(), "autorizo", true, "idioma", "es")).andExpect(status().isNotFound());
        // regresion hallada en el navegador (S98): aprobar SIN motivo y rechazar con un motivo con acentos no deben dar 500 (el motivo es texto libre acotado)
        String sinMotivo = cuerpo(enviar(post("/api/riesgos/registro"), autor, nuevo("sin motivo", 2, 2)).andExpect(status().isCreated())).get("id").asString();
        enviar(post("/api/riesgos/registro/" + sinMotivo + "/aprobar"), aprobador, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADO"));
        String conAcentos = cuerpo(enviar(post("/api/riesgos/registro"), autor, nuevo("con acentos", 2, 2)).andExpect(status().isCreated())).get("id").asString();
        enviar(post("/api/riesgos/registro/" + conAcentos + "/rechazar"), aprobador, Map.of("motivo", "No aplica: duplicado del riesgo de ransomware (revisión de diciembre)")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RECHAZADO"));
        // detalle completo
        enviar(get("/api/riesgos/registro/" + id), soloLee, null).andExpect(status().isOk()).andExpect(jsonPath("$.controles.length()").value(1)).andExpect(jsonPath("$.incidentes.length()").value(1));
        // S105: si el ultimo control verificado pierde la verificacion, el residual pierde su sustento: se retira (pendiente de reevaluacion) y lo que valia queda en la auditoria
        enviar(put(plan), autor, Map.of("estado", "EN_CURSO")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EN_CURSO"));
        enviar(get("/api/riesgos/registro/" + id), autor, null).andExpect(status().isOk()).andExpect(jsonPath("$.riesgo.residual").doesNotExist()).andExpect(jsonPath("$.riesgo.objetivo.valor").value(2))
                .andExpect(jsonPath("$.riesgo.inherente.valor").value(16));
        assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE accion = 'RIESGO_RESIDUAL_INVALIDADO' AND entidad_id = ?", Long.class, UUID.fromString(id)));
    }

    @Test
    void laListaSePaginaDeATresPorSieteYSePuedeFiltrarPorEstado() throws Exception {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.riesgos_registro') IS NOT NULL", Boolean.class)), "V13 no esta aplicada en esta base");
        OrgPrueba org = crearOrg();
        modeloVigente(org);
        Persona p = persona(org, Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR);
        for (int i = 1; i <= 9; i++) enviar(post("/api/riesgos/registro"), p, nuevo("Riesgo " + i, (i % 5) + 1, 2)).andExpect(status().isCreated());
        enviar(get("/api/riesgos/registro"), p, null).andExpect(jsonPath("$.contenido.length()").value(7)).andExpect(jsonPath("$.total").value(9)).andExpect(jsonPath("$.tamano").value(7));
        enviar(get("/api/riesgos/registro?pagina=1"), p, null).andExpect(jsonPath("$.contenido.length()").value(2));
        enviar(get("/api/riesgos/registro?estado=APROBADO"), p, null).andExpect(jsonPath("$.total").value(0));
        enviar(get("/api/riesgos/registro?estado=XX"), p, null).andExpect(status().isBadRequest());
    }
}
