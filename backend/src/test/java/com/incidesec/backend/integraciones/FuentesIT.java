package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

/** Fuentes de integracion (C1). Solo Incidesec_test; sin servicios externos reales. */
class FuentesIT extends IntegracionBase {

    private record Gestor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Gestor gestor(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "FUENTES", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Gestor(org, u, token(u));
    }

    private Gestor completo() throws Exception {
        return gestor(crearOrg(), Permisos.FUENTES_LEER, Permisos.FUENTES_GESTIONAR);
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private static Map<String, Object> wazuh(String clave) {
        Map<String, Object> m = new HashMap<>();
        m.put("tipo", "WAZUH");
        m.put("clave", clave);
        m.put("nombre", "Wazuh laboratorio");
        m.put("modo", "PULL");
        m.put("endpointPublico", "https://wazuh.lab.example:9200");
        m.put("configuracion", Map.of("indice", "wazuh-alerts-*"));
        m.put("referenciaSecreto", "vault:incidesec/wazuh-lab");
        m.put("intervaloSegundos", 60);
        return m;
    }

    private String crear(Gestor g, Map<String, Object> cuerpo) throws Exception {
        String r = enviar(post("/api/integraciones/fuentes"), g.token(), cuerpo).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    @Test
    void sinTokenDa401SinPermisoDa403() throws Exception {
        mvc.perform(get("/api/integraciones/fuentes")).andExpect(status().isUnauthorized());
        Gestor ninguno = gestor(crearOrg(), Permisos.INCIDENTES_LEER);
        enviar(get("/api/integraciones/fuentes"), ninguno.token(), null).andExpect(status().isForbidden());
        Gestor soloLeer = gestor(crearOrg(), Permisos.FUENTES_LEER);
        enviar(get("/api/integraciones/fuentes"), soloLeer.token(), null).andExpect(status().isOk());
        enviar(post("/api/integraciones/fuentes"), soloLeer.token(), wazuh("w1")).andExpect(status().isForbidden());
        enviar(post("/api/integraciones/fuentes/" + UUID.randomUUID() + "/activar"), soloLeer.token(), null).andExpect(status().isForbidden());
    }

    @Test
    void creaInactivaNoDevuelveSecretoYAudita() throws Exception {
        Gestor g = completo();
        String clave = "w-" + aleatorio();
        String id = crear(g, wazuh(clave));
        enviar(get("/api/integraciones/fuentes/" + id), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(false)).andExpect(jsonPath("$.tieneReferenciaSecreto").value(true))
                .andExpect(jsonPath("$.referenciaSecreto").doesNotExist()).andExpect(jsonPath("$.configuracion.indice").value("wazuh-alerts-*"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'FUENTE_CREADA' AND entidad_id = ?",
                Integer.class, g.org().id(), UUID.fromString(id)));
        enviar(get("/api/integraciones/fuentes/" + id), g.token(), null).andExpect(jsonPath("$.intervaloSegundos").value(60)); // el valor explicito se respeta
        // PULL sin intervalo: nace con una hora
        Map<String, Object> sinIntervalo = wazuh("h-" + aleatorio());
        sinIntervalo.remove("intervaloSegundos");
        enviar(get("/api/integraciones/fuentes/" + crear(g, sinIntervalo)), g.token(), null).andExpect(jsonPath("$.intervaloSegundos").value(3600));
    }

    @Test
    void rechazaConfiguracionInvalida() throws Exception {
        Gestor g = completo();
        Map<String, Object> conSecreto = wazuh("s-" + aleatorio());
        conSecreto.put("configuracion", Map.of("password", "x"));
        enviar(post("/api/integraciones/fuentes"), g.token(), conSecreto).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("FUENTE_INVALIDA"));
        Map<String, Object> modoMalo = wazuh("m-" + aleatorio());
        modoMalo.put("modo", "PUSH");
        modoMalo.put("intervaloSegundos", null);
        enviar(post("/api/integraciones/fuentes"), g.token(), modoMalo).andExpect(status().isBadRequest());
        Map<String, Object> urlMala = wazuh("u-" + aleatorio());
        urlMala.put("endpointPublico", "https://usr:pw@host.example");
        enviar(post("/api/integraciones/fuentes"), g.token(), urlMala).andExpect(status().isBadRequest());
        Map<String, Object> tipoMalo = wazuh("t-" + aleatorio());
        tipoMalo.put("tipo", "FTP");
        enviar(post("/api/integraciones/fuentes"), g.token(), tipoMalo).andExpect(status().isBadRequest());
    }

    @Test
    void claveDuplicadaDa409YOtraOrganizacionPuedeUsarla() throws Exception {
        Gestor a = completo();
        Gestor b = completo();
        String clave = "dup-" + aleatorio();
        crear(a, wazuh(clave));
        enviar(post("/api/integraciones/fuentes"), a.token(), wazuh(clave.toUpperCase())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("FUENTE_DUPLICADA"));
        crear(b, wazuh(clave));
    }

    @Test
    void activarExigeConfiguracionCompletaYDesactivarPermiteEditar() throws Exception {
        Gestor g = completo();
        Map<String, Object> correo = new HashMap<>();
        correo.put("tipo", "CORREO");
        correo.put("clave", "c-" + aleatorio());
        correo.put("nombre", "Colector correo");
        correo.put("modo", "PUSH");
        String id = crear(g, correo);
        enviar(post("/api/integraciones/fuentes/" + id + "/activar"), g.token(), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("FUENTE_INCOMPLETA")).andExpect(jsonPath("$.motivos[0]").value("referenciaSecreto"));
        Map<String, Object> act = new HashMap<>();
        act.put("nombre", "Colector correo v2");
        act.put("modo", "PUSH");
        act.put("configuracion", Map.of());
        act.put("referenciaSecreto", "vault:incidesec/colector");
        enviar(put("/api/integraciones/fuentes/" + id), g.token(), act).andExpect(status().isOk());
        enviar(post("/api/integraciones/fuentes/" + id + "/activar"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(true));
        enviar(put("/api/integraciones/fuentes/" + id), g.token(), act).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("FUENTE_ACTIVA"));
        enviar(post("/api/integraciones/fuentes/" + id + "/desactivar"), g.token(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(false));
        enviar(put("/api/integraciones/fuentes/" + id), g.token(), act).andExpect(status().isOk());
        for (String accion : new String[] {"FUENTE_CREADA", "FUENTE_ACTUALIZADA", "FUENTE_ACTIVADA", "FUENTE_DESACTIVADA"}) {
            assertTrue(jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ? AND entidad_id = ?",
                    Integer.class, g.org().id(), accion, UUID.fromString(id)) >= 1, accion);
        }
    }

    @Test
    void ajustarSondeoConservaConfirmacionYNoExigeDesactivar() throws Exception {
        Gestor g = completo();
        String id = crear(g, wazuh("aj-" + aleatorio()));
        // simula la prueba de acceso que escribe el servidor: el ajuste NO debe borrarla (a diferencia de la edicion completa)
        jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = configuracion_no_secreta || '{\"confirmacion\":{\"instancia\":\"x\"}}'::jsonb WHERE id = ?", UUID.fromString(id));
        enviar(patch("/api/integraciones/fuentes/" + id + "/sondeo"), g.token(), Map.of("intervaloSegundos", 120, "incidentesAutomaticos", true, "severidadMinima", 60))
                .andExpect(status().isOk()).andExpect(jsonPath("$.intervaloSegundos").value(120))
                .andExpect(jsonPath("$.configuracion.incidentesAutomaticos").value(true))
                .andExpect(jsonPath("$.configuracion.incidentesCreadoPor").value(g.usuario().id().toString()))
                .andExpect(jsonPath("$.configuracion.incidentesSeveridadMinima").value("60"))
                .andExpect(jsonPath("$.configuracion.confirmacion.instancia").value("x"))
                .andExpect(jsonPath("$.configuracion.indice").value("wazuh-alerts-*"));
        enviar(patch("/api/integraciones/fuentes/" + id + "/sondeo"), g.token(), Map.of("intervaloSegundos", 10, "incidentesAutomaticos", false)).andExpect(status().isBadRequest());
        enviar(patch("/api/integraciones/fuentes/" + id + "/sondeo"), g.token(), Map.of("intervaloSegundos", 300, "incidentesAutomaticos", false))
                .andExpect(status().isOk()).andExpect(jsonPath("$.configuracion.incidentesAutomaticos").value(false));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'FUENTE_SONDEO_AJUSTADO' AND entidad_id = ?",
                Integer.class, g.org().id(), UUID.fromString(id)));
        Map<String, Object> correo = new HashMap<>();
        correo.put("tipo", "CORREO");
        correo.put("clave", "c-" + aleatorio());
        correo.put("nombre", "Colector");
        correo.put("modo", "PUSH");
        enviar(patch("/api/integraciones/fuentes/" + crear(g, correo) + "/sondeo"), g.token(), Map.of("intervaloSegundos", 120, "incidentesAutomaticos", false)).andExpect(status().isConflict());
        Gestor soloLeer = gestor(g.org(), Permisos.FUENTES_LEER);
        enviar(patch("/api/integraciones/fuentes/" + id + "/sondeo"), soloLeer.token(), Map.of("intervaloSegundos", 120, "incidentesAutomaticos", false)).andExpect(status().isForbidden());
    }

    @Test
    void filtraPorTipoYNoVeFuentesDeOtraOrganizacion() throws Exception {
        Gestor a = completo();
        Gestor b = completo();
        String idA = crear(a, wazuh("a-" + aleatorio()));
        crear(b, wazuh("b-" + aleatorio()));
        enviar(get("/api/integraciones/fuentes?tipo=WAZUH"), a.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        enviar(get("/api/integraciones/fuentes?tipo=CORREO"), a.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        enviar(get("/api/integraciones/fuentes?tipo=XX"), a.token(), null).andExpect(status().isBadRequest());
        enviar(get("/api/integraciones/fuentes?activa=true"), a.token(), null).andExpect(jsonPath("$.length()").value(0));
        enviar(get("/api/integraciones/fuentes?activa=false"), a.token(), null).andExpect(jsonPath("$.length()").value(1));
        // mass assignment: activa y tipo en el cuerpo se ignoran
        Map<String, Object> intento = new HashMap<>();
        intento.put("nombre", "n");
        intento.put("modo", "PULL");
        intento.put("configuracion", Map.of());
        intento.put("intervaloSegundos", 60);
        intento.put("activa", true);
        intento.put("tipo", "CORREO");
        enviar(put("/api/integraciones/fuentes/" + idA), a.token(), intento).andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(false)).andExpect(jsonPath("$.tipo").value("WAZUH"));
        // recurso de otra organizacion: 404 en todas las operaciones
        enviar(get("/api/integraciones/fuentes/" + idA), b.token(), null).andExpect(status().isNotFound());
        enviar(post("/api/integraciones/fuentes/" + idA + "/activar"), b.token(), null).andExpect(status().isNotFound());
        enviar(post("/api/integraciones/fuentes/" + idA + "/desactivar"), b.token(), null).andExpect(status().isNotFound());
        Map<String, Object> act = new HashMap<>();
        act.put("nombre", "x");
        act.put("modo", "PULL");
        act.put("configuracion", Map.of());
        act.put("intervaloSegundos", 60);
        enviar(put("/api/integraciones/fuentes/" + idA), b.token(), act).andExpect(status().isNotFound());
        // un organizacionId enviado por el cliente se ignora: la fuente se crea en la organizacion de la sesion
        Map<String, Object> ajena = wazuh("z-" + aleatorio());
        ajena.put("organizacionId", a.org().id().toString());
        String idB = crear(b, ajena);
        assertEquals(b.org().id(), jdbc.queryForObject("SELECT organizacion_id FROM fuentes_integracion WHERE id = ?", UUID.class, UUID.fromString(idB)));
    }

    @Test
    void creacionConcurrenteConLaMismaClaveSoloCreaUna() throws Exception {
        Gestor g = completo();
        String clave = "conc-" + aleatorio();
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            java.util.List<Future<Integer>> fs = new java.util.ArrayList<>();
            for (int i = 0; i < 6; i++) {
                Callable<Integer> c = () -> enviar(post("/api/integraciones/fuentes"), g.token(), wazuh(clave)).andReturn().getResponse().getStatus();
                fs.add(pool.submit(c));
            }
            int creadas = 0;
            for (Future<Integer> f : fs) {
                int s = f.get();
                if (s == 201) creadas++; else assertEquals(409, s);
            }
            assertEquals(1, creadas);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM fuentes_integracion WHERE organizacion_id = ? AND lower(clave) = lower(?)",
                Integer.class, g.org().id(), clave));
    }
}
