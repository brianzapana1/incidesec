package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/**
 * Modulo de riesgos. Solo Incidesec_test. Los umbrales del modelo son un FIXTURE de prueba (no una decision aprobada):
 * lo que se verifica es que el nivel sale de la celda de la BD y no de Java.
 */
class RiesgosIT extends IntegracionBase {

    private record Gestor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Gestor gestor(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "GESTOR", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        // Con V12 aplicada (base desechable) evaluar exige un cuestionario finalizado: fixture minimo (contenido NO descifrable; solo estos ITs de la matriz lo usan).
        // Sin la tabla (Incidesec_test) no hace falta. La logica real del cuestionario se prueba en PerfilOrganizacionalIT.
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class))) {
            jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, respuestas_cifradas,"
                    + " clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 1, 'fixture', 'FINALIZADO', 'fixture', now(), ?, ?, 'fixture', ?, ?, now(), ?)"
                    + " ON CONFLICT DO NOTHING", org.id(), u.id(), new byte[40], u.id(), u.id(), u.id());
        }
        return new Gestor(org, u, token(u));
    }

    private Gestor completo() throws Exception {
        return gestor(crearOrg(), Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR, Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR);
    }

    /** Fixture: nivel segun valor <=4 BAJO, <=9 MEDIO, <=16 ALTO, resto CRITICO. celdas = cuantas se insertan (25 = completo). */
    private UUID modelo(OrgPrueba org, int celdas, boolean vigente, String nivelFijo) {
        return modelo(org, celdas, vigente, nivelFijo, "FIXTURE_IT");
    }

    private UUID modelo(OrgPrueba org, int celdas, boolean vigente, String nivelFijo, String codigo) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)"
                + " VALUES (?, ?, ?, 1, 'fixture de prueba', '{\"1\":\"p1\"}'::jsonb, '{\"1\":\"i1\"}'::jsonb, ?)", id, org.id(), codigo, vigente);
        int n = 0;
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                if (n++ >= celdas) return id;
                int v = p * i;
                String nivel = nivelFijo != null ? nivelFijo : v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO";
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", id, p, i, v, nivel, 1);
            }
        }
        return id;
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private String incidente(Gestor g) throws Exception {
        String r = enviar(post("/api/incidentes"), g.token(), Map.of("titulo", "Inc " + aleatorio(), "descripcion", "d"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    private ResultActions evaluar(Gestor g, String inc, Object p, Object i, String just) throws Exception {
        return enviar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g.token(),
                Map.of("probabilidad", p, "impacto", i, "justificacion", just));
    }

    @Test
    void sinTokenDa401YSinPermisoDa403() throws Exception {
        mvc.perform(get("/api/riesgos/matriz")).andExpect(status().isUnauthorized());
        Gestor sinPermisos = gestor(crearOrg(), Permisos.INCIDENTES_LEER);
        enviar(get("/api/riesgos/matriz"), sinPermisos.token(), null).andExpect(status().isForbidden());
        evaluar(sinPermisos, UUID.randomUUID().toString(), 1, 1, "j").andExpect(status().isForbidden());
        Gestor soloLeer = gestor(crearOrg(), Permisos.RIESGOS_LEER);
        evaluar(soloLeer, UUID.randomUUID().toString(), 1, 1, "j").andExpect(status().isForbidden());
    }

    @Test
    void sinModeloVigenteDa409() throws Exception {
        Gestor g = completo();
        enviar(get("/api/riesgos/modelo"), g.token(), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MODELO_NO_CONFIGURADO"));
        evaluar(g, incidente(g), 2, 2, "j").andExpect(status().isConflict());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Integer.class, g.org().id()));
    }

    @Test
    void modeloYMatrizDevuelven25CeldasConCriteriosYVersion() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        enviar(get("/api/riesgos/modelo"), g.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.criteriosProbabilidad['1']").value("p1"));
        enviar(get("/api/riesgos/matriz"), g.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.celdas.length()").value(25))
                .andExpect(jsonPath("$.modelo.codigo").value("FIXTURE_IT"));
    }

    @Test
    void modeloIncompletoSeRechazaEnMatrizYEvaluacion() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 24, true, null);
        enviar(get("/api/riesgos/matriz"), g.token(), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MODELO_INCOMPLETO"));
        evaluar(g, incidente(g), 5, 5, "j").andExpect(status().isConflict()); // la celda 5x5 no existe
    }

    @Test
    void consultaPorNivelExigeRiesgosLeerEIncidentesLeer() throws Exception {
        Gestor soloRiesgos = gestor(crearOrg(), Permisos.RIESGOS_LEER);
        enviar(get("/api/riesgos/incidentes?nivel=ALTO"), soloRiesgos.token(), null).andExpect(status().isForbidden());
    }

    @Test
    void dosModelosVigentesDan409Ambiguo() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null, "A_IT");
        modelo(g.org(), 25, true, null, "B_IT");
        enviar(get("/api/riesgos/matriz"), g.token(), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MODELO_AMBIGUO"));
        evaluar(g, incidente(g), 2, 2, "j").andExpect(status().isConflict());
    }

    @Test
    void justificacionSoloConControlesDa400() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        evaluar(g, incidente(g), 2, 2, "\u0001").andExpect(status().isBadRequest());
    }

    @Test
    void cuerposYParametrosMalformadosDan400() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        String inc = incidente(g);
        String url = "/api/riesgos/incidentes/" + inc + "/evaluaciones";
        for (String cuerpo : new String[] { "{\"probabilidad\":\"abc\",\"impacto\":2,\"justificacion\":\"j\"}",
                "{\"probabilidad\":2.5,\"impacto\":2,\"justificacion\":\"j\"}", "{no es json", "[]" }) {
            mvc.perform(post(url).header("Authorization", "Bearer " + g.token()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest());
        }
        enviar(get("/api/riesgos/incidentes/no-es-uuid/evaluaciones"), g.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/riesgos/incidentes?nivel=alto"), g.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/riesgos/incidentes?nivel=ALTO&tamano=101"), g.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/riesgos/incidentes?nivel=ALTO&pagina=-1"), g.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones?tamano=0"), g.token(), null).andExpect(status().isBadRequest());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Integer.class, g.org().id()));
    }

    @Test
    void incidenteEliminadoLogicamenteDa404YNoApareceEnLaConsultaPorNivel() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        String inc = incidente(g);
        evaluar(g, inc, 4, 4, "j").andExpect(status().isCreated());
        jdbc.update("UPDATE incidentes SET deleted_at = now(), deleted_by = ?, motivo_eliminacion = 'prueba' WHERE id = ?",
                g.usuario().id(), UUID.fromString(inc));
        evaluar(g, inc, 1, 1, "j").andExpect(status().isNotFound());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g.token(), null).andExpect(status().isNotFound());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluacion-vigente"), g.token(), null).andExpect(status().isNotFound());
        enviar(get("/api/riesgos/incidentes?nivel=ALTO"), g.token(), null).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void historialPaginadoConservaOrdenYTotal() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        String inc = incidente(g);
        for (int k = 1; k <= 3; k++) evaluar(g, inc, k, k, "eval " + k).andExpect(status().isCreated());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones?pagina=0&tamano=2"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.contenido.length()").value(2))
                .andExpect(jsonPath("$.contenido[0].justificacion").value("eval 3"));
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones?pagina=1&tamano=2"), g.token(), null)
                .andExpect(jsonPath("$.contenido.length()").value(1)).andExpect(jsonPath("$.contenido[0].justificacion").value("eval 1"));
    }

    @Test
    void incidenteSinEvaluacionNoApareceEnLaConsultaPorNivel() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        incidente(g);
        for (String n : new String[] { "BAJO", "MEDIO", "ALTO", "CRITICO" }) {
            enviar(get("/api/riesgos/incidentes?nivel=" + n), g.token(), null).andExpect(jsonPath("$.total").value(0));
        }
    }

    @Test
    void modeloNoVigenteNoSeUsa() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, false, null);
        enviar(get("/api/riesgos/matriz"), g.token(), null).andExpect(status().isConflict());
    }

    @Test
    void evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion() throws Exception {
        Gestor g = completo();
        UUID modelo = modelo(g.org(), 25, true, null);
        String r = evaluar(g, incidente(g), 4, 5, "  Servidor critico expuesto  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.valor").value(20)).andExpect(jsonPath("$.nivel").value("CRITICO"))
                .andExpect(jsonPath("$.evaluadorId").value(g.usuario().id().toString()))
                .andExpect(jsonPath("$.justificacion").value("Servidor critico expuesto"))
                .andExpect(jsonPath("$.modeloId").value(modelo.toString())).andExpect(jsonPath("$.versionModelo").value(1))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(r).get("id").asString());
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'RIESGO_EVALUADO' AND entidad_id = ?",
                Integer.class, g.org().id(), id));
    }

    @Test
    void elNivelSaleDeLaBDNoDeJava() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, "BAJO"); // fixture deliberadamente distinto: todo es BAJO
        evaluar(g, incidente(g), 5, 5, "j").andExpect(status().isCreated()).andExpect(jsonPath("$.nivel").value("BAJO"))
                .andExpect(jsonPath("$.valor").value(25));
    }

    @Test
    void limitesValidosEInvalidos() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        String inc = incidente(g);
        evaluar(g, inc, 1, 1, "j").andExpect(status().isCreated());
        evaluar(g, inc, 5, 5, "j").andExpect(status().isCreated());
        evaluar(g, inc, 0, 3, "j").andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        evaluar(g, inc, 3, 6, "j").andExpect(status().isBadRequest());
        evaluar(g, inc, -1, 3, "j").andExpect(status().isBadRequest());
        evaluar(g, inc, 3, 3, "   ").andExpect(status().isBadRequest());
        evaluar(g, inc, 3, 3, "x".repeat(4001)).andExpect(status().isBadRequest());
        evaluar(g, inc, 3, 3, "a\u0000b").andExpect(status().isBadRequest());
        enviar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g.token(), Map.of("impacto", 3, "justificacion", "j"))
                .andExpect(status().isBadRequest());
        enviar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g.token(), Map.of("probabilidad", 3, "impacto", 3))
                .andExpect(status().isBadRequest());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Integer.class, g.org().id()));
    }

    @Test
    void reevaluarConservaElHistorialYLaVigenteEsLaUltima() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        String inc = incidente(g);
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluacion-vigente"), g.token(), null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("NO_EVALUADO"));
        String a = JSON.readTree(evaluar(g, inc, 2, 2, "inicial").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .get("id").asString();
        evaluar(g, inc, 5, 4, "reevaluacion").andExpect(status().isCreated());
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluacion-vigente"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.probabilidad").value(5)).andExpect(jsonPath("$.nivel").value("CRITICO"));
        enviar(get("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.contenido[0].justificacion").value("reevaluacion"))
                .andExpect(jsonPath("$.contenido[1].id").value(a)).andExpect(jsonPath("$.contenido[1].nivel").value("BAJO"));
    }

    @Test
    void elHistorialNoSePuedeModificarNiBorrar() throws Exception {
        Gestor g = completo();
        modelo(g.org(), 25, true, null);
        evaluar(g, incidente(g), 3, 3, "j").andExpect(status().isCreated());
        UUID id = jdbc.queryForObject("SELECT id FROM evaluaciones_riesgo WHERE organizacion_id = ?", UUID.class, g.org().id());
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE evaluaciones_riesgo SET justificacion = 'x' WHERE id = ?", id));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM evaluaciones_riesgo WHERE id = ?", id));
    }

    @Test
    void incidenteInexistenteOAjenoDa404() throws Exception {
        Gestor a = completo();
        Gestor b = completo();
        modelo(a.org(), 25, true, null);
        modelo(b.org(), 25, true, null);
        String incB = incidente(b);
        evaluar(b, incB, 3, 3, "de B").andExpect(status().isCreated());
        evaluar(a, incB, 3, 3, "intruso").andExpect(status().isNotFound());
        enviar(get("/api/riesgos/incidentes/" + incB + "/evaluacion-vigente"), a.token(), null).andExpect(status().isNotFound());
        enviar(get("/api/riesgos/incidentes/" + incB + "/evaluaciones"), a.token(), null).andExpect(status().isNotFound());
        evaluar(a, UUID.randomUUID().toString(), 3, 3, "j").andExpect(status().isNotFound());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE incidente_id = ?", Integer.class, UUID.fromString(incB)));
    }

    @Test
    void consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones() throws Exception {
        Gestor a = completo();
        Gestor b = completo();
        modelo(a.org(), 25, true, null);
        modelo(b.org(), 25, true, null);
        String alto = incidente(a);
        String reevaluado = incidente(a);
        evaluar(a, alto, 4, 4, "j").andExpect(status().isCreated());
        evaluar(a, reevaluado, 4, 4, "j").andExpect(status().isCreated());
        evaluar(a, reevaluado, 1, 1, "baja").andExpect(status().isCreated());
        evaluar(b, incidente(b), 4, 4, "otra org").andExpect(status().isCreated());
        enviar(get("/api/riesgos/incidentes?nivel=ALTO"), a.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.contenido[0].incidenteId").value(alto));
        enviar(get("/api/riesgos/incidentes?nivel=BAJO"), a.token(), null).andExpect(jsonPath("$.contenido[0].incidenteId").value(reevaluado));
        enviar(get("/api/riesgos/incidentes?nivel=EXTREMO"), a.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/riesgos/incidentes"), a.token(), null).andExpect(status().isBadRequest());
    }
}
