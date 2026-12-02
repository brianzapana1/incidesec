package com.incidesec.backend.agentes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/**
 * Agentes Wazuh por HTTP contra Incidesec_test CON la tabla agentes_wazuh real (V5 aplicada con la estrategia C, D-DB-41).
 * Cubre RBAC, ciclo completo, reautenticacion, aislamiento entre organizaciones, duplicados, concurrencia, restricciones del
 * trigger y auditoria. El 503 AGENTES_NO_DISPONIBLE (tabla ausente) se prueba en AgenteServiceTest con repositorio simulado.
 * Si la base aun no tiene V5, estas pruebas se omiten (no se presentan como aprobadas).
 */
class AgentesIT extends IntegracionBase {

    private static final String BASE = "/api/integraciones/agentes-wazuh";

    @Autowired FuenteRepositorio fuentes;

    private record Actor(UsuarioPrueba usuario, String token) {
    }

    private void exigirV5() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.agentes_wazuh') IS NOT NULL", Boolean.class)),
                "V5 no esta aplicada en esta base: prueba omitida");
    }

    private ResultActions enviar(MockHttpServletRequestBuilder req, String token, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private Actor actor(OrgPrueba org, String... permisos) throws Exception {
        Rol rol = crearRol(org, "AGENTES", permisos);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Actor(u, token(u));
    }

    private Actor admin(OrgPrueba org) throws Exception {
        return actor(org, Permisos.AGENTES_LEER, Permisos.AGENTES_SOLICITAR, Permisos.AGENTES_APROBAR);
    }

    private UUID fuente(OrgPrueba org, String tipo) {
        String modo = tipo.equals("WAZUH") ? "PULL" : "PUSH";
        return tx(() -> fuentes.insertar(org.id(), tipo, "f-" + aleatorio(), "Fuente IT", modo, null, "{}", "vault:it/ref", modo.equals("PULL") ? 60 : null));
    }

    private UUID solicitar(Actor a, UUID fuenteId, String nombre, String agenteId) throws Exception {
        Map<String, Object> c = new java.util.HashMap<>(Map.of("fuenteId", fuenteId.toString(), "nombreEquipo", nombre));
        if (agenteId != null) c.put("wazuhAgentId", agenteId);
        JsonNode r = JSON.readTree(enviar(post(BASE), a.token(), c).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estadoVinculacion").value("SOLICITADO")).andReturn().getResponse().getContentAsString());
        return UUID.fromString(r.get("id").asString());
    }

    private int auditoria(OrgPrueba org, String accion, UUID entidad) {
        return jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ? AND entidad_id = ?", Integer.class,
                org.id(), accion, entidad);
    }

    @Test
    void sinSesionDa401YCadaOperacionExigeSuPermiso() throws Exception {
        exigirV5();
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        OrgPrueba org = crearOrg();
        Actor ninguno = actor(org, Permisos.INCIDENTES_LEER);
        UUID id = UUID.randomUUID();
        enviar(get(BASE), ninguno.token(), null).andExpect(status().isForbidden());
        enviar(post(BASE), ninguno.token(), Map.of("fuenteId", id.toString(), "nombreEquipo", "pc")).andExpect(status().isForbidden());
        enviar(post(BASE + "/" + id + "/aprobar"), ninguno.token(), Map.of("passwordActual", "x")).andExpect(status().isForbidden());
        Actor solicitante = actor(org, Permisos.AGENTES_LEER, Permisos.AGENTES_SOLICITAR);
        enviar(post(BASE + "/" + id + "/aprobar"), solicitante.token(), Map.of("passwordActual", "x")).andExpect(status().isForbidden()); // solicitar no es aprobar
        enviar(post(BASE + "/" + id + "/revocar"), solicitante.token(), Map.of("passwordActual", "x", "motivo", "m")).andExpect(status().isForbidden());
        // con permiso, un id desconocido es 404 (no 503 ni 500)
        enviar(get(BASE + "/" + id), solicitante.token(), null).andExpect(status().isNotFound());
        enviar(get(BASE), solicitante.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.contenido").isEmpty());
    }

    @Test
    void cicloCompletoSolicitarAprobarRevocarConAuditoriaYReautenticacion() throws Exception {
        exigirV5();
        OrgPrueba org = crearOrg();
        Actor a = admin(org);
        UUID f = fuente(org, "WAZUH");
        UUID id = solicitar(a, f, "servidor-contabilidad", null);
        assertEquals(1, auditoria(org, "AGENTE_SOLICITADO", id));
        // reautenticacion incorrecta: 403 y no cambia el estado; sin id tecnico no se aprueba
        enviar(post(BASE + "/" + id + "/aprobar"), a.token(), Map.of("passwordActual", "incorrecta", "wazuhAgentId", "001")).andExpect(status().isForbidden());
        assertEquals("SOLICITADO", jdbc.queryForObject("SELECT estado_vinculacion FROM agentes_wazuh WHERE id = ?", String.class, id));
        enviar(post(BASE + "/" + id + "/aprobar"), a.token(), Map.of("passwordActual", a.usuario().password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("AGENTE_SIN_ID"));
        enviar(post(BASE + "/" + id + "/aprobar"), a.token(), Map.of("passwordActual", a.usuario().password(), "wazuhAgentId", "001")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estadoVinculacion").value("APROBADO")).andExpect(jsonPath("$.wazuhAgentId").value("001"));
        assertEquals(1, auditoria(org, "AGENTE_APROBADO", id));
        // una segunda aprobacion y un rechazo posterior son conflictos de estado
        enviar(post(BASE + "/" + id + "/aprobar"), a.token(), Map.of("passwordActual", a.usuario().password(), "wazuhAgentId", "001")).andExpect(status().isConflict());
        enviar(post(BASE + "/" + id + "/rechazar"), a.token(), Map.of("motivo", "tarde")).andExpect(status().isConflict());
        enviar(post(BASE + "/" + id + "/revocar"), a.token(), Map.of("passwordActual", "incorrecta", "motivo", "baja")).andExpect(status().isForbidden());
        enviar(post(BASE + "/" + id + "/revocar"), a.token(), Map.of("passwordActual", a.usuario().password(), "motivo", "equipo dado de baja")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estadoVinculacion").value("REVOCADO")).andExpect(jsonPath("$.motivoRevocacion").value("equipo dado de baja"));
        assertEquals(1, auditoria(org, "AGENTE_REVOCADO", id));
        // estado terminal: no se revoca de nuevo, y el trigger impide reactivar por SQL
        enviar(post(BASE + "/" + id + "/revocar"), a.token(), Map.of("passwordActual", a.usuario().password(), "motivo", "otra")).andExpect(status().isConflict());
        boolean rechazadoPorTrigger = false;
        try {
            jdbc.update("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO' WHERE id = ?", id);
        } catch (org.springframework.dao.DataAccessException e) {
            rechazadoPorTrigger = true;
        }
        assertTrue(rechazadoPorTrigger, "el trigger debe impedir REVOCADO -> APROBADO");
        boolean borradoRechazado = false;
        try {
            jdbc.update("DELETE FROM agentes_wazuh WHERE id = ?", id);
        } catch (org.springframework.dao.DataAccessException e) {
            borradoRechazado = true;
        }
        assertTrue(borradoRechazado, "agentes_wazuh conserva el historial");
        // la auditoria no contiene la contrasena de reautenticacion
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE entidad_id = ? AND (coalesce(antes::text, '') || coalesce(despues::text, '')) LIKE ?", Integer.class, id,
                "%" + a.usuario().password() + "%"));
    }

    @Test
    void rechazarUnaSolicitudPendienteYValidarEntradas() throws Exception {
        exigirV5();
        OrgPrueba org = crearOrg();
        Actor a = admin(org);
        UUID f = fuente(org, "WAZUH");
        UUID id = solicitar(a, f, "pc-ventas", "agente-7");
        enviar(post(BASE + "/" + id + "/rechazar"), a.token(), Map.of("motivo", "")).andExpect(status().isBadRequest());
        enviar(post(BASE + "/" + id + "/rechazar"), a.token(), Map.of("motivo", "equipo desconocido")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estadoVinculacion").value("RECHAZADO"));
        assertEquals(1, auditoria(org, "AGENTE_RECHAZADO", id));
        enviar(post(BASE + "/" + id + "/aprobar"), a.token(), Map.of("passwordActual", a.usuario().password())).andExpect(status().isConflict());
        // entradas invalidas: id tecnico con caracteres no permitidos, nombre vacio, fuente inexistente
        enviar(post(BASE), a.token(), Map.of("fuenteId", f.toString(), "nombreEquipo", "pc", "wazuhAgentId", "a b; DROP")).andExpect(status().isBadRequest());
        enviar(post(BASE), a.token(), Map.of("fuenteId", f.toString(), "nombreEquipo", "  ")).andExpect(status().isBadRequest());
        enviar(post(BASE), a.token(), Map.of("fuenteId", UUID.randomUUID().toString(), "nombreEquipo", "pc")).andExpect(status().isNotFound());
        enviar(get(BASE + "?estado=INVENTADO"), a.token(), null).andExpect(status().isBadRequest());
        enviar(get(BASE + "?tamano=1000"), a.token(), null).andExpect(status().isBadRequest());
    }

    @Test
    void laFuenteDebeSerWazuhYUnAgenteVigenteNoSeDuplica() throws Exception {
        exigirV5();
        OrgPrueba org = crearOrg();
        Actor a = admin(org);
        UUID api = fuente(org, "API");
        enviar(post(BASE), a.token(), Map.of("fuenteId", api.toString(), "nombreEquipo", "pc")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("FUENTE_NO_WAZUH"));
        UUID f = fuente(org, "WAZUH");
        solicitar(a, f, "pc-1", "agente-9");
        enviar(post(BASE), a.token(), Map.of("fuenteId", f.toString(), "nombreEquipo", "pc-2", "wazuhAgentId", "agente-9")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("AGENTE_DUPLICADO"));
        // el mismo id tecnico en OTRA fuente es una identidad distinta
        UUID f2 = fuente(org, "WAZUH");
        solicitar(a, f2, "pc-3", "agente-9");
    }

    @Test
    void aislamientoEntreOrganizacionesNadaDeOtraOrganizacionEsVisibleNiOperable() throws Exception {
        exigirV5();
        OrgPrueba orgA = crearOrg();
        OrgPrueba orgB = crearOrg();
        Actor a = admin(orgA);
        Actor b = admin(orgB);
        UUID fa = fuente(orgA, "WAZUH");
        UUID id = solicitar(a, fa, "pc-a", "001");
        enviar(get(BASE + "/" + id), b.token(), null).andExpect(status().isNotFound());
        enviar(get(BASE), b.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.contenido").isEmpty());
        enviar(post(BASE + "/" + id + "/aprobar"), b.token(), Map.of("passwordActual", b.usuario().password(), "wazuhAgentId", "001")).andExpect(status().isNotFound());
        enviar(post(BASE + "/" + id + "/rechazar"), b.token(), Map.of("motivo", "intento")).andExpect(status().isNotFound());
        enviar(post(BASE + "/" + id + "/revocar"), b.token(), Map.of("passwordActual", b.usuario().password(), "motivo", "x")).andExpect(status().isNotFound());
        // PUT /{id}/activo (hueco de la matriz de cobertura IDOR 2026-12-02): el agente de A no se modifica desde B
        enviar(put(BASE + "/" + id + "/activo"), b.token(), Map.of("activoId", UUID.randomUUID().toString())).andExpect(status().isNotFound());
        assertEquals(null, jdbc.queryForObject("SELECT activo_id FROM agentes_wazuh WHERE id = ?", UUID.class, id));
        // la fuente de A no sirve para solicitar desde B, aunque se conozca su UUID
        enviar(post(BASE), b.token(), Map.of("fuenteId", fa.toString(), "nombreEquipo", "pc-b")).andExpect(status().isNotFound());
        assertEquals("SOLICITADO", jdbc.queryForObject("SELECT estado_vinculacion FROM agentes_wazuh WHERE id = ?", String.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ?", Integer.class, orgB.id()));
        // ni siquiera por SQL directo se asocia una fuente de otra organizacion (FK compuesta)
        boolean cruzada = false;
        try {
            jdbc.update("INSERT INTO agentes_wazuh (organizacion_id, fuente_id, nombre_equipo, solicitado_por) VALUES (?, ?, 'x', ?)", orgB.id(), fa, b.usuario().id());
        } catch (org.springframework.dao.DataAccessException e) {
            cruzada = true;
        }
        assertTrue(cruzada, "la FK compuesta debe impedir asociaciones entre organizaciones");
    }

    @Test
    void aprobacionesConcurrentesDelMismoAgenteSoloUnaTieneExito() throws Exception {
        exigirV5();
        OrgPrueba org = crearOrg();
        Actor a = admin(org);
        UUID id = solicitar(a, fuente(org, "WAZUH"), "pc-concurrente", "c-1");
        int hilos = 4;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Integer>> futuros = new ArrayList<>();
        for (int i = 0; i < hilos; i++) {
            futuros.add(pool.submit(() -> {
                salida.await();
                return enviar(post(BASE + "/" + id + "/aprobar"), a.token(), Map.of("passwordActual", a.usuario().password())).andReturn().getResponse().getStatus();
            }));
        }
        salida.countDown();
        int exitos = 0;
        int conflictos = 0;
        for (Future<Integer> f : futuros) {
            int s = f.get();
            if (s == 200) exitos++;
            else if (s == 409) conflictos++;
        }
        pool.shutdown();
        assertEquals(1, exitos, "solo una aprobacion puede prevalecer");
        assertEquals(hilos - 1, conflictos);
        assertEquals(1, auditoria(org, "AGENTE_APROBADO", id));
    }
}
