package com.incidesec.backend.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.CorreoIngestaService;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.LoteCorreoRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * Dashboard de Inicio contra PostgreSQL real (base desechable): las consultas corren sobre el esquema congelado, los conteos salen de datos sembrados por los mismos caminos que usa la
 * aplicacion (ingesta de correo, API de incidentes y de riesgos), cada seccion respeta el permiso y una organizacion no ve la de otra. Datos SINTETICOS.
 */
class DashboardIT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;
    @Autowired CorreoIngestaService correo;

    private record Persona(UsuarioPrueba u, String token) {
    }

    private Persona persona(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "D", permisos));
        // Con V12 aplicada, evaluar riesgos exige un cuestionario finalizado: fixture minimo (igual que RiesgosIT; la logica real se prueba en PerfilOrganizacionalIT).
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class))) {
            jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, respuestas_cifradas,"
                    + " clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 1, 'fixture', 'FINALIZADO', 'fixture', now(), ?, ?, 'fixture', ?, ?, now(), ?)"
                    + " ON CONFLICT DO NOTHING", org.id(), u.id(), new byte[40], u.id(), u.id(), u.id());
        }
        return new Persona(u, token(u));
    }

    private ResultActions llamar(String ruta, Persona p) throws Exception {
        return mvc.perform(get(ruta).header("Authorization", "Bearer " + p.token()));
    }

    private JsonNode resumen(Persona p, String query) throws Exception {
        return JSON.readTree(llamar("/api/dashboard/resumen" + query, p).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private UUID fuente(OrgPrueba org) {
        return tx(() -> {
            UUID f = fuentes.insertar(org.id(), "CORREO", "gw-" + aleatorio(), "Gateway IT", "PUSH", null, "{}", "vault:it/ref", null);
            fuentes.fijarActiva(org.id(), f, true);
            return f;
        });
    }

    private static String cola() {
        return "Q" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    private void retenido(OrgPrueba org, UUID f, String cola) {
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid", "d@lab.invalid", "SINTETICO", "FILTRADO",
                Instant.now().minusSeconds(120), null, null, null, new BigDecimal("2.05"), null, "no action", "RETENER", null, null, null, null, null, null))));
    }

    /** Como el SMTP real: primero el evento FILTRADO con la accion ENTREGAR y despues el evento de ENTREGA confirmada. */
    private void entregado(OrgPrueba org, UUID f, String cola) {
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, "r@lab.invalid", "d@lab.invalid", "SINTETICO", "FILTRADO",
                Instant.now().minusSeconds(90), null, null, null, null, null, "no action", "ENTREGAR", null, null, null, null, null, null))));
        correo.ingerir(new ContextoFuente(org.id(), f), new LoteCorreoRequest(null, List.of(new EventoCorreo(cola, null, null, null, "d@lab.invalid", null, "ENTREGA",
                Instant.now().minusSeconds(60), null, null, null, null, null, null, "ENTREGAR", 250, "ENTREGADO", null, null, null, null))));
    }

    private void modeloVigente(OrgPrueba org) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO modelos_riesgo (id, organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)"
                + " VALUES (?, ?, 'FIXTURE_IT', 1, 'fixture de prueba', '{\"1\":\"p1\"}'::jsonb, '{\"1\":\"i1\"}'::jsonb, true)", id, org.id());
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                int v = p * i;
                jdbc.update("INSERT INTO matriz_riesgo_celdas VALUES (?, ?, ?, ?, ?, ?)", id, p, i, v, v <= 4 ? "BAJO" : v <= 9 ? "MEDIO" : v <= 16 ? "ALTO" : "CRITICO", 1);
            }
        }
    }

    private String incidente(Persona p, String titulo) throws Exception {
        String r = mvc.perform(post("/api/incidentes").header("Authorization", "Bearer " + p.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("titulo", titulo, "descripcion", "d")))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    @Test
    void losConteosSalenDeDatosRealesPorOrganizacionYPermiso() throws Exception {
        OrgPrueba a = crearOrg();
        OrgPrueba b = crearOrg();
        modeloVigente(a);
        Persona admin = persona(a, Permisos.SENALES_LEER, Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR, Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.CORREO_LIBERAR_SOLICITAR,
                Permisos.CORREO_LIBERAR_APROBAR, Permisos.AGENTES_LEER);
        UUID f = fuente(a);
        for (int i = 0; i < 3; i++) retenido(a, f, cola());
        entregado(a, f, cola());
        String i1 = incidente(admin, "Inc A1");
        incidente(admin, "Inc A2");
        mvc.perform(post("/api/riesgos/incidentes/" + i1 + "/evaluaciones").header("Authorization", "Bearer " + admin.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("probabilidad", 5, "impacto", 4, "justificacion", "j")))).andExpect(status().isCreated());
        // una solicitud de liberacion pendiente creada por OTRA persona de la misma organizacion
        Persona solicitante = persona(a, Permisos.SENALES_LEER, Permisos.CORREO_LIBERAR_SOLICITAR);
        UUID senal = jdbc.queryForObject("SELECT senal_id FROM senales_correo WHERE organizacion_id = ? AND accion_smtp = 'RETENER' LIMIT 1", UUID.class, a.id());
        mvc.perform(post("/api/correo/senales/" + senal + "/liberar").header("Authorization", "Bearer " + solicitante.token()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("motivo", "prueba")))).andExpect(status().isCreated());

        JsonNode r = resumen(admin, "?periodo=MES");
        assertEquals("OK", r.at("/correo/estado").asString());
        JsonNode c = r.at("/correo/datos");
        assertEquals(4, c.get("recibidos").asLong());
        assertEquals(3, c.get("retenciones").asLong());
        assertEquals(1, c.get("entregadosDirectos").asLong());
        assertEquals(3, c.get("retenidosAhora").asLong());
        assertEquals(0, c.get("liberados").asLong()); // una solicitud o una orden aprobada NO es una liberacion ejecutada ni una entrega
        assertEquals(0, c.get("entregadosTrasLiberacion").asLong());
        assertTrue(c.get("serie").size() >= 1 && c.get("serie").size() <= java.time.LocalDate.now(java.time.ZoneOffset.UTC).getDayOfMonth() + 1); // un punto por dia TRANSCURRIDO: nunca cubos futuros
        assertTrue(r.at("/anterior/periodo/desde").isString() && r.at("/anterior/correoRecibidos").isNumber(), "periodo anterior para comparar");
        assertTrue(r.at("/wazuh/datos/reglas").isObject() && r.at("/wazuh/datos/serieSospecha").isArray());
        JsonNode inc = r.at("/incidentes/datos");
        assertEquals(2, inc.get("abiertos").asLong());
        assertEquals(2, inc.at("/porEstado/NUEVO").asLong());
        assertEquals(1, inc.get("criticosAbiertos").asLong());
        assertEquals("CRITICO", inc.at("/graves/0/nivel").asString());
        assertEquals(2, inc.get("sinResponsable").asLong());
        JsonNode rie = r.at("/riesgos/datos");
        assertEquals(1, rie.at("/porNivel/CRITICO").asLong());
        assertEquals(1, rie.get("sinEvaluar").asLong());
        assertEquals(5, rie.at("/celdas/0/probabilidad").asInt());
        assertEquals(4, rie.at("/celdas/0/impacto").asInt());
        assertEquals(0, r.at("/wazuh/datos/alertasPeriodo").asLong());
        long aprobar = 0;
        for (JsonNode p : r.get("atencion")) if ("SOLICITUDES_POR_APROBAR".equals(p.get("codigo").asString())) aprobar = p.get("cantidad").asLong();
        assertEquals(1, aprobar);

        // otra organizacion: nada de lo anterior
        Persona ajeno = persona(b, Permisos.SENALES_LEER, Permisos.INCIDENTES_LEER, Permisos.RIESGOS_LEER);
        JsonNode rb = resumen(ajeno, "?periodo=MES");
        assertEquals(0, rb.at("/correo/datos/recibidos").asLong());
        assertEquals(0, rb.at("/incidentes/datos/abiertos").asLong());
        assertEquals(0, rb.at("/riesgos/datos/porNivel").size());

        // permisos por seccion: solo incidentes
        Persona soloInc = persona(a, Permisos.INCIDENTES_LEER);
        JsonNode rp = resumen(soloInc, "?periodo=HOY");
        assertEquals("SIN_PERMISO", rp.at("/correo/estado").asString());
        assertEquals("SIN_PERMISO", rp.at("/wazuh/estado").asString());
        assertEquals("SIN_PERMISO", rp.at("/riesgos/estado").asString());
        assertEquals("OK", rp.at("/incidentes/estado").asString());
        assertEquals("HORA", rp.at("/periodo/granularidad").asString());
        assertTrue(rp.at("/incidentes/datos/serie").size() >= 1 && rp.at("/incidentes/datos/serie").size() <= 24, "una hora por cada hora TRANSCURRIDA de hoy, sin horas futuras");
        for (JsonNode p : rp.get("atencion")) assertTrue(p.get("codigo").asString().startsWith("INCIDENTES_"), p.get("codigo").asString());
        assertFalse(rp.get("atencion").isEmpty());
    }

    @Test
    void periodosInvalidosYSesionObligatoria() throws Exception {
        OrgPrueba a = crearOrg();
        Persona p = persona(a, Permisos.INCIDENTES_LEER);
        mvc.perform(get("/api/dashboard/resumen")).andExpect(status().isUnauthorized());
        llamar("/api/dashboard/resumen?periodo=ANIO", p).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("PERIODO_INVALIDO"));
        llamar("/api/dashboard/resumen?periodo=PERSONALIZADO", p).andExpect(status().isBadRequest());
        llamar("/api/dashboard/resumen?periodo=PERSONALIZADO&desde=2026-01-01&hasta=2027-06-01", p).andExpect(status().isBadRequest());
        llamar("/api/dashboard/resumen?periodo=PERSONALIZADO&desde=2026-12-05&hasta=2026-12-01", p).andExpect(status().isBadRequest());
        JsonNode ok = resumen(p, "?periodo=PERSONALIZADO&desde=2026-12-01&hasta=2026-12-07");
        assertEquals(7, ok.at("/incidentes/datos/serie").size());
    }
}
