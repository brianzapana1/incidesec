package com.incidesec.backend.riesgos;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/** Asistente temporal del perfil de riesgo: autorizacion y contrato HTTP. No escribe nada propio (sin persistencia, D-DB-58). Solo Incidesec_test. */
class PerfilRiesgoIT extends IntegracionBase {

    private String token(String... permisos) throws Exception {
        OrgPrueba org = crearOrg();
        Rol rol = crearRol(org, "R" + aleatorio(), permisos);
        return token(crearUsuario(org, rol));
    }

    private org.springframework.test.web.servlet.ResultActions recorrido(String token, Object cuerpo) throws Exception {
        var b = post("/api/riesgos/perfil/recorrido").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(token == null ? b : b.header("Authorization", "Bearer " + token));
    }

    @Test
    void sinSesion_401() throws Exception {
        recorrido(null, Map.of("respuestas", Map.of())).andExpect(status().isUnauthorized());
    }

    @Test
    void soloRiesgosLeer_403_porqueOrientarUnaEvaluacionExigeEvaluar() throws Exception {
        recorrido(token(Permisos.RIESGOS_LEER), Map.of("respuestas", Map.of())).andExpect(status().isForbidden());
    }

    @Test
    void conRiesgosEvaluar_devuelveElRecorridoInicial_sinEcoDeRespuestas() throws Exception {
        recorrido(token(Permisos.RIESGOS_EVALUAR), Map.of("respuestas", Map.of())).andExpect(status().isOk())
                .andExpect(jsonPath("$.siguiente").value("Q01")).andExpect(jsonPath("$.total").value(20)).andExpect(jsonPath("$.completo").value(false));
    }

    @Test
    void posicionDesconocida_400_ySinEco() throws Exception {
        recorrido(token(Permisos.RIESGOS_EVALUAR), Map.of("respuestas", Map.of("Q99", Map.of("varianteId", "Q99A", "codigos", java.util.List.of("dato-privado")))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("dato-privado"))));
    }

    @Test
    void resumenIncompleto_409() throws Exception {
        var b = post("/api/riesgos/perfil/resumen").contentType(MediaType.APPLICATION_JSON).content("{\"respuestas\":{}}")
                .header("Authorization", "Bearer " + token(Permisos.RIESGOS_EVALUAR));
        mvc.perform(b).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PERFIL_INCOMPLETO"));
    }

    private org.springframework.test.web.servlet.ResultActions explicacion(String token, Object cuerpo) throws Exception {
        return mvc.perform(post("/api/riesgos/perfil/explicacion").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo)).header("Authorization", "Bearer " + token));
    }

    @Test
    void explicacion_exigeIaUsarAdemasDeRiesgosEvaluar() throws Exception {
        explicacion(token(Permisos.RIESGOS_EVALUAR), Map.of("perfil", Map.of("respuestas", Map.of()), "idioma", "es", "autorizo", true)).andExpect(status().isForbidden());
    }

    @Test
    void explicacion_sinAutorizacionExpresa_400_ConRecorridoIncompleto_409() throws Exception {
        String t = token(Permisos.RIESGOS_EVALUAR, Permisos.IA_USAR);
        explicacion(t, Map.of("perfil", Map.of("respuestas", Map.of()), "idioma", "es", "autorizo", false)).andExpect(status().isBadRequest());
        explicacion(t, Map.of("perfil", Map.of("respuestas", Map.of()), "idioma", "es", "autorizo", true)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PERFIL_INCOMPLETO"));
        explicacion(t, Map.of("perfil", Map.of("respuestas", Map.of()), "idioma", "fr", "autorizo", true)).andExpect(status().isBadRequest());
    }
}
