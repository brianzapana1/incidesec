package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * El cuestionario organizacional FINALIZADO es requisito de TODA valoracion nueva (evaluacion de incidente manual o asistida, riesgo organizacional, residual y objetivo), aplicado en el
 * servidor. Sin el, los incidentes siguen funcionando y el historial y la matriz existente siguen consultables. Datos de laboratorio en organizaciones desechables.
 */
class CuestionarioObligatorioIT extends IntegracionBase {

    private record Persona(UsuarioPrueba u, String token) {
    }

    @BeforeEach
    void requisitos() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL AND to_regclass('public.riesgos_registro') IS NOT NULL", Boolean.class)), "V12/V13 no aplicadas");
    }

    private Persona persona(OrgPrueba org) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "CQ", Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR));
        return new Persona(u, token(u));
    }

    private void perfil(OrgPrueba org, Persona p, String estado) {
        boolean fin = "FINALIZADO".equals(estado);
        jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, respuestas_cifradas,"
                + " clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 1, 'fixture', ?, 'fixture', now(), ?, ?, 'fixture', ?, ?, " + (fin ? "now(), ?" : "NULL, NULL") + ")",
                fin ? new Object[] { org.id(), estado, p.u().id(), new byte[40], p.u().id(), p.u().id(), p.u().id() } : new Object[] { org.id(), estado, p.u().id(), new byte[40], p.u().id(), p.u().id() });
    }

    private void modelo(OrgPrueba org, int celdas) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)"
                + " VALUES (?, ?, 'FIXTURE_CQ', 1, 'fixture', '{\"1\":\"p1\"}'::jsonb, '{\"1\":\"i1\"}'::jsonb, true)", id, org.id());
        int n = 0;
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                if (++n > celdas) return;
                int v = p * i;
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", id, p, i, v, v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO", 1);
            }
        }
    }

    private ResultActions enviar(MockHttpServletRequestBuilder r, Persona p, Object cuerpo) throws Exception {
        r = r.header("Authorization", "Bearer " + p.token());
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private UUID incidente(Persona p) throws Exception {
        JsonNode j = JSON.readTree(enviar(post("/api/incidentes"), p, Map.of("titulo", "Inc " + aleatorio(), "descripcion", "d")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        return UUID.fromString(j.get("id").asString());
    }

    private void todoBloqueado(Persona p, UUID inc, String codigo) throws Exception {
        enviar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), p, Map.of("probabilidad", 2, "impacto", 2, "justificacion", "intento manual")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
        enviar(post("/api/riesgos/registro/evaluacion-nexo"), p, Map.of("incidenteId", inc.toString(), "autorizo", true, "idioma", "es")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
        enviar(post("/api/riesgos/registro/revision-justificacion-nexo"), p, Map.of("incidenteId", inc.toString(), "probabilidad", 2, "impacto", 2, "justificacion", "das", "autorizo", true, "idioma", "es"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
        enviar(post("/api/riesgos/registro/propuesta-nexo"), p, Map.of("incidenteId", inc.toString(), "autorizo", true, "idioma", "es")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value(codigo));
        enviar(post("/api/riesgos/registro"), p, Map.of("titulo", "RR", "amenaza", "a", "vulnerabilidad", "v", "consecuencia", "c", "probabilidad", 2, "impacto", 2)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value(codigo));
    }

    @Test
    void sinCuestionarioOEnCursoSeBloqueanLasValoracionesNuevasPeroLosIncidentesYElHistorialSiguen() throws Exception {
        OrgPrueba org = crearOrg();
        modelo(org, 25);
        Persona p = persona(org);
        UUID inc = incidente(p); // el incidente manual se crea sin cuestionario
        todoBloqueado(p, inc, "PERFIL_ORGANIZACIONAL_REQUERIDO");
        enviar(get("/api/riesgos/matriz"), p, null).andExpect(status().isOk()); // consultar la matriz existente sigue permitido
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones"), p, null).andExpect(status().isOk());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluacion-vigente"), p, null).andExpect(status().isNotFound());
        enviar(get("/api/incidentes/" + inc), p, null).andExpect(status().isOk());
        perfil(org, p, "EN_CURSO"); // un borrador no equivale a un perfil finalizado
        todoBloqueado(p, inc, "PERFIL_ORGANIZACIONAL_REQUERIDO");
        enviar(put("/api/riesgos/registro/" + UUID.randomUUID() + "/residual"), p, Map.of("probabilidad", 1, "impacto", 1)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PERFIL_ORGANIZACIONAL_REQUERIDO"));
    }

    @Test
    void conCuestionarioFinalizadoLaEvaluacionManualFuncionaAunSinAsistente_yLaMatrizIncompletaBloquea() throws Exception {
        OrgPrueba ok = crearOrg();
        modelo(ok, 25);
        Persona p = persona(ok);
        perfil(ok, p, "FINALIZADO");
        UUID inc = incidente(p);
        enviar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), p, Map.of("probabilidad", 2, "impacto", 3, "justificacion", "Hechos del incidente")).andExpect(status().isCreated()).andExpect(jsonPath("$.valor").value(6));
        // el asistente apagado (LLM no habilitado en esta prueba) no impide la evaluacion manual
        enviar(post("/api/riesgos/registro/evaluacion-nexo"), p, Map.of("incidenteId", inc.toString(), "autorizo", true, "idioma", "es")).andExpect(status().isServiceUnavailable());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones"), p, null).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)); // historial conservado

        OrgPrueba incompleta = crearOrg();
        modelo(incompleta, 24); // falta la celda 5x5
        Persona q = persona(incompleta);
        perfil(incompleta, q, "FINALIZADO");
        UUID i2 = incidente(q);
        enviar(post("/api/riesgos/incidentes/" + i2 + "/evaluaciones"), q, Map.of("probabilidad", 5, "impacto", 5, "justificacion", "x")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("MODELO_INCOMPLETO"));
        enviar(post("/api/riesgos/registro/evaluacion-nexo"), q, Map.of("incidenteId", i2.toString(), "autorizo", true, "idioma", "es")).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("MODELO_INCOMPLETO"));
        // aislamiento: el incidente de otra organizacion no existe para quien llama
        enviar(post("/api/riesgos/registro/revision-justificacion-nexo"), p, Map.of("incidenteId", i2.toString(), "probabilidad", 2, "impacto", 2, "justificacion", "x", "autorizo", true, "idioma", "es"))
                .andExpect(status().isNotFound());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Long.class, incompleta.id()));
    }
}
