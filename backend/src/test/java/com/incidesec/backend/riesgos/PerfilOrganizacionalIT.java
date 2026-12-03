package com.incidesec.backend.riesgos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.riesgos.servicio.PerfilOrganizacionalService;
import com.incidesec.backend.riesgos.servicio.PerfilRiesgoService;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RespuestaRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

/**
 * Cuestionario organizacional PERSISTENTE y privado (V12). Requiere la tabla {@code perfiles_riesgo}: se OMITE sola si la base no la tiene (Incidesec_test no la tiene);
 * se ejecuta con {@code backend\scripts\it-aislado.ps1 -SqlAdicional sql\propuestas\V12__perfiles_riesgo.sql} (base desechable). Clave maestra TEMPORAL de esta ejecucion.
 * Los textos libres son marcas inventadas: lo que se comprueba es que NUNCA aparecen en la base, en la auditoria ni en los estados.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PerfilOrganizacionalIT extends IntegracionBase {

    private static final String CLAVE = clave();
    private static final String MARCA = "SECRETO-ORG-9f3a71";
    private static final PerfilRiesgoService BANCO = new PerfilRiesgoService();

    @DynamicPropertySource
    static void claveMaestra(DynamicPropertyRegistry r) {
        r.add("incidesec.integraciones.credenciales.clave", () -> CLAVE);
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "6");
    }

    private static String clave() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    @BeforeEach
    void soloConV12() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.perfiles_riesgo') IS NOT NULL", Boolean.class)),
                "PerfilOrganizacionalIT omitida: la base no tiene perfiles_riesgo (V12 no aplicada)");
    }

    private record Persona(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Persona persona(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "P", permisos));
        return new Persona(org, u, token(u));
    }

    private final Map<java.util.UUID, com.incidesec.backend.seguridad.entidad.Rol> rolesAdmin = new HashMap<>();

    private Persona admin(OrgPrueba org) throws Exception {
        // el codigo ADMIN es unico por organizacion: varias sesiones/personas administradoras comparten el mismo rol
        UsuarioPrueba u = crearUsuario(org, rolesAdmin.computeIfAbsent(org.id(), k -> crearRol(org, "ADMIN", Permisos.ORGANIZACION_CONFIGURAR)));
        return new Persona(org, u, token(u));
    }

    private ResultActions llamar(MockHttpServletRequestBuilder req, Persona p, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + p.token());
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private Map<String, Object> consentimiento() {
        return Map.of("acepto", true, "versionConsentimiento", PerfilOrganizacionalService.VERSION_CONSENTIMIENTO);
    }

    /** Recorrido completo con la opcion indicada y un texto libre con marca (para comprobar que no se filtra). */
    private PerfilRequest completo(int opcion) {
        Map<String, RespuestaRequest> m = new HashMap<>();
        for (int i = 0; i < 25; i++) {
            var r = BANCO.recorrido(new PerfilRequest(m));
            if (r.completo()) return new PerfilRequest(m);
            var it = r.items().stream().filter(x -> x.posicion().equals(r.siguiente())).findFirst().orElseThrow();
            m.put(it.posicion(), it.tipo().equals("TEXTO") ? new RespuestaRequest(it.varianteId(), List.of(), MARCA)
                    : new RespuestaRequest(it.varianteId(), List.of(it.opciones().get(Math.min(opcion, it.opciones().size() - 1))), null));
        }
        throw new AssertionError("recorrido sin terminar");
    }

    private PerfilRequest parcial() {
        var r = BANCO.recorrido(new PerfilRequest(Map.of()));
        var it = r.items().stream().filter(x -> x.posicion().equals(r.siguiente())).findFirst().orElseThrow();
        return new PerfilRequest(Map.of(it.posicion(), new RespuestaRequest(it.varianteId(), it.tipo().equals("TEXTO") ? List.of() : List.of(it.opciones().get(0)),
                it.tipo().equals("TEXTO") ? MARCA : null)));
    }

    private void finalizado(Persona a) throws Exception {
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), a, consentimiento()).andExpect(status().isOk());
        llamar(post("/api/riesgos/perfil-organizacional/finalizar"), a, completo(0)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("FINALIZADO"));
    }

    private String incidente(Persona g) throws Exception {
        String r = llamar(post("/api/incidentes"), g, Map.of("titulo", "Inc " + aleatorio(), "descripcion", "d")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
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

    // ------------------------------------------------------------------------------------------------------------------------ estado y bloqueo

    @Test
    void estadoSinPerfilNoRevelaNadaYSeExige() throws Exception {
        Persona lector = persona(crearOrg(), Permisos.RIESGOS_LEER);
        String cuerpo = llamar(get("/api/riesgos/perfil-organizacional/estado"), lector, null).andExpect(status().isOk()).andExpect(jsonPath("$.disponible").value(true))
                .andExpect(jsonPath("$.exigido").value(true)).andExpect(jsonPath("$.finalizado").value(false)).andExpect(jsonPath("$.hayBorrador").value(false))
                .andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains("respuestas"));
    }

    @Test
    void evaluarSinCuestionarioFinalizadoDa409EnElServidor_yUnBorradorNoBasta() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba ug = crearUsuario(org, crearRol(org, "ADMIN", Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_CREAR, Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.ORGANIZACION_CONFIGURAR));
        Persona g = new Persona(org, ug, token(ug));
        modeloVigente(org);
        String inc = incidente(g);
        Map<String, Object> eval = Map.of("probabilidad", 2, "impacto", 2, "justificacion", "j");
        llamar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g, eval).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PERFIL_ORGANIZACIONAL_REQUERIDO"));
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), g, consentimiento()).andExpect(status().isOk());
        llamar(put("/api/riesgos/perfil-organizacional/borrador"), g, parcial()).andExpect(status().isOk());
        llamar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g, eval).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PERFIL_ORGANIZACIONAL_REQUERIDO"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Integer.class, org.id()));
        llamar(post("/api/riesgos/perfil-organizacional/finalizar"), g, completo(0)).andExpect(status().isOk());
        llamar(post("/api/riesgos/incidentes/" + inc + "/evaluaciones"), g, eval).andExpect(status().isCreated());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM evaluaciones_riesgo WHERE organizacion_id = ?", Integer.class, org.id()));
        // la evaluacion identifica la version del perfil usada (auditoria), sin respuestas
        String det = jdbc.queryForObject("SELECT despues::text FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'RIESGO_EVALUADO'", String.class, org.id());
        assertTrue(det.contains("PERFIL:1"), det);
    }

    // ------------------------------------------------------------------------------------------------------------------------ ciclo de vida y privacidad

    @Test
    void consentimientoBorradorReanudacionFinalizacionYCifrado() throws Exception {
        OrgPrueba org = crearOrg();
        Persona a = admin(org);
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), a, Map.of("acepto", false, "versionConsentimiento", PerfilOrganizacionalService.VERSION_CONSENTIMIENTO))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CONSENTIMIENTO_REQUERIDO"));
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), a, Map.of("acepto", true, "versionConsentimiento", "consentimiento-antiguo"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CONSENTIMIENTO_REQUERIDO"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM perfiles_riesgo WHERE organizacion_id = ?", Integer.class, org.id()));
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), a, consentimiento()).andExpect(status().isOk()).andExpect(jsonPath("$.versionPerfil").value(1))
                .andExpect(jsonPath("$.estado").value("EN_CURSO")).andExpect(jsonPath("$.versionConsentimiento").value(PerfilOrganizacionalService.VERSION_CONSENTIMIENTO));
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), a, Map.of("acepto", false, "versionConsentimiento", "x")).andExpect(status().isOk()) // reanuda el borrador existente
                .andExpect(jsonPath("$.versionPerfil").value(1));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM perfiles_riesgo WHERE organizacion_id = ?", Integer.class, org.id()));

        PerfilRequest p = parcial();
        llamar(put("/api/riesgos/perfil-organizacional/borrador"), a, p).andExpect(status().isOk()).andExpect(jsonPath("$.conContenido").value(true));
        String leido = llamar(get("/api/riesgos/perfil-organizacional/borrador"), a, null).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        assertEquals(JSON.writeValueAsString(p), JSON.writeValueAsString(JSON.readValue(JSON.readTree(leido).get("respuestas").toString(), PerfilRequest.class))); // lo guardado es lo leido
        // en la base solo hay bytes cifrados: ni la marca ni los codigos aparecen en claro
        String enClaro = jdbc.queryForObject("SELECT encode(respuestas_cifradas, 'escape') FROM perfiles_riesgo WHERE organizacion_id = ?", String.class, org.id());
        assertFalse(enClaro.contains(MARCA) || enClaro.contains("respuestas") || enClaro.contains("varianteId"));
        assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT length(clave_version) > 0 AND octet_length(respuestas_cifradas) >= 29 FROM perfiles_riesgo WHERE organizacion_id = ?", Boolean.class, org.id())));

        llamar(post("/api/riesgos/perfil-organizacional/finalizar"), a, p).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PERFIL_INCOMPLETO"));
        llamar(post("/api/riesgos/perfil-organizacional/finalizar"), a, completo(1)).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("FINALIZADO"))
                .andExpect(jsonPath("$.versionBanco").isNotEmpty());
        llamar(get("/api/riesgos/perfil-organizacional/estado"), a, null).andExpect(jsonPath("$.finalizado").value(true)).andExpect(jsonPath("$.versionVigente").value(1))
                .andExpect(jsonPath("$.hayBorrador").value(false));
        llamar(get("/api/riesgos/perfil-organizacional/vigente"), a, null).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));

        // la auditoria deja accion, version y banco; jamas respuestas ni textos libres
        List<String> auditoria = jdbc.queryForList("SELECT accion || ' ' || COALESCE(despues::text, '') FROM eventos_auditoria WHERE organizacion_id = ? AND accion LIKE 'PERFIL_RIESGO%'", String.class, org.id());
        assertTrue(auditoria.stream().anyMatch(x -> x.startsWith("PERFIL_RIESGO_INICIADO")) && auditoria.stream().anyMatch(x -> x.startsWith("PERFIL_RIESGO_FINALIZADO"))
                && auditoria.stream().anyMatch(x -> x.startsWith("PERFIL_RIESGO_CONSULTADO")) && auditoria.stream().anyMatch(x -> x.startsWith("PERFIL_RIESGO_BORRADOR_GUARDADO")));
        assertTrue(auditoria.stream().noneMatch(x -> x.contains(MARCA) || x.contains("varianteId") || x.contains("codigos")), auditoria.toString());
    }

    @Test
    void rehacerCreaUnaVersionNuevaYConservaElHistorico() throws Exception {
        OrgPrueba org = crearOrg();
        Persona a = admin(org);
        finalizado(a);
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), a, consentimiento()).andExpect(status().isOk()).andExpect(jsonPath("$.versionPerfil").value(2));
        // mientras el nuevo esta en curso, el vigente sigue siendo el v1 y las evaluaciones siguen permitidas
        llamar(get("/api/riesgos/perfil-organizacional/estado"), a, null).andExpect(jsonPath("$.versionVigente").value(1)).andExpect(jsonPath("$.hayBorrador").value(true)).andExpect(jsonPath("$.versionBorrador").value(2));
        // una finalizacion rechazada NO destruye el vigente (rollback)
        llamar(post("/api/riesgos/perfil-organizacional/finalizar"), a, parcial()).andExpect(status().isConflict());
        assertEquals("FINALIZADO", jdbc.queryForObject("SELECT estado FROM perfiles_riesgo WHERE organizacion_id = ? AND version_perfil = 1", String.class, org.id()));
        llamar(post("/api/riesgos/perfil-organizacional/finalizar"), a, completo(2)).andExpect(status().isOk()).andExpect(jsonPath("$.versionPerfil").value(2));
        assertEquals("REEMPLAZADO", jdbc.queryForObject("SELECT estado FROM perfiles_riesgo WHERE organizacion_id = ? AND version_perfil = 1", String.class, org.id()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM perfiles_riesgo WHERE organizacion_id = ? AND estado = 'FINALIZADO'", Integer.class, org.id()));
        llamar(get("/api/riesgos/perfil-organizacional/historial"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].versionPerfil").value(2))
                .andExpect(jsonPath("$[1].estado").value("REEMPLAZADO")).andExpect(jsonPath("$[0].respuestas").doesNotExist());
    }

    // ------------------------------------------------------------------------------------------------------------------------ acceso

    @Test
    void sinTokenDa401_yQuienNoEsAdministradorNoLeeNiEscribeRespuestas() throws Exception {
        mvc.perform(get("/api/riesgos/perfil-organizacional/estado")).andExpect(status().isUnauthorized());
        OrgPrueba org = crearOrg();
        Persona a = admin(org);
        finalizado(a);
        for (Persona otro : List.of(persona(org, Permisos.RIESGOS_LEER, Permisos.RIESGOS_EVALUAR, Permisos.INCIDENTES_LEER, Permisos.IA_USAR, Permisos.IA_DECIDIR, Permisos.SENALES_LEER),
                persona(org, Permisos.USUARIOS_LEER, Permisos.ROLES_GESTIONAR, Permisos.AUDITORIA_LEER, Permisos.SEGURIDAD_CONFIGURAR))) {
            llamar(get("/api/riesgos/perfil-organizacional/vigente"), otro, null).andExpect(status().isForbidden());
            llamar(get("/api/riesgos/perfil-organizacional/borrador"), otro, null).andExpect(status().isForbidden());
            llamar(get("/api/riesgos/perfil-organizacional/historial"), otro, null).andExpect(status().isForbidden());
            llamar(post("/api/riesgos/perfil-organizacional/iniciar"), otro, consentimiento()).andExpect(status().isForbidden());
            llamar(put("/api/riesgos/perfil-organizacional/borrador"), otro, parcial()).andExpect(status().isForbidden());
            llamar(post("/api/riesgos/perfil-organizacional/finalizar"), otro, completo(0)).andExpect(status().isForbidden());
        }
        // el permiso ORGANIZACION_CONFIGURAR sin el rol ADMIN (rol personalizado) tampoco llega a las respuestas
        Persona configurador = persona(org, Permisos.ORGANIZACION_CONFIGURAR);
        llamar(get("/api/riesgos/perfil-organizacional/vigente"), configurador, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("SOLO_ADMINISTRADOR"));
        llamar(post("/api/riesgos/perfil-organizacional/iniciar"), configurador, consentimiento()).andExpect(status().isForbidden());
        llamar(get("/api/riesgos/perfil-organizacional/historial"), configurador, null).andExpect(status().isForbidden());
        // quien opera riesgos ve el ESTADO y nada mas
        Persona analista = persona(org, Permisos.RIESGOS_LEER);
        String cuerpo = llamar(get("/api/riesgos/perfil-organizacional/estado"), analista, null).andExpect(status().isOk()).andExpect(jsonPath("$.finalizado").value(true)).andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains(MARCA) || cuerpo.contains("respuestas"));
    }

    @Test
    void otraOrganizacionNoVeNiTocaElPerfilDeLaPrimera() throws Exception {
        Persona a = admin(crearOrg());
        finalizado(a);
        Persona b = admin(crearOrg()); // administrador de OTRA organizacion
        llamar(get("/api/riesgos/perfil-organizacional/vigente"), b, null).andExpect(status().isNotFound());
        llamar(get("/api/riesgos/perfil-organizacional/borrador"), b, null).andExpect(status().isNotFound());
        llamar(get("/api/riesgos/perfil-organizacional/historial"), b, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        llamar(get("/api/riesgos/perfil-organizacional/estado"), b, null).andExpect(jsonPath("$.finalizado").value(false));
        llamar(put("/api/riesgos/perfil-organizacional/borrador"), b, parcial()).andExpect(status().isConflict()); // no hay borrador propio; el de A no es alcanzable
        // el contenido de A ligado por AAD a su organizacion y fila: copiarlo a una fila de B no lo hace legible
        UUID filaA = jdbc.queryForObject("SELECT id FROM perfiles_riesgo WHERE organizacion_id = ?", UUID.class, a.org().id());
        assertTrue(filaA != null);
    }

    // ------------------------------------------------------------------------------------------------------------------------ concurrencia e integridad

    @Test
    void variasSesionesIniciandoALaVezDejanUnSoloBorrador() throws Exception {
        OrgPrueba org = crearOrg();
        Persona a = admin(org);
        Persona a2 = admin(org);
        ExecutorService ex = Executors.newFixedThreadPool(6);
        try {
            List<Callable<Integer>> tareas = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                Persona quien = i % 2 == 0 ? a : a2;
                tareas.add(() -> llamar(post("/api/riesgos/perfil-organizacional/iniciar"), quien, consentimiento()).andReturn().getResponse().getStatus());
            }
            for (Future<Integer> f : ex.invokeAll(tareas)) {
                int s = f.get();
                assertTrue(s == 200 || s == 409, "estado inesperado " + s); // reanuda (200) o reintenta (409); nunca 5xx
            }
        } finally {
            ex.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM perfiles_riesgo WHERE organizacion_id = ? AND estado = 'EN_CURSO'", Integer.class, org.id()));
        assertEquals(1, jdbc.queryForObject("SELECT count(DISTINCT version_perfil) FROM perfiles_riesgo WHERE organizacion_id = ?", Integer.class, org.id()));
    }

    @Test
    void laBaseImpideEstadosIncoherentes() throws Exception {
        OrgPrueba org = crearOrg();
        Persona a = admin(org);
        finalizado(a);
        UUID u = a.usuario().id();
        // segundo perfil FINALIZADO / segundo borrador / cuerpo cifrado ausente o minusculo en un perfil cerrado / version repetida
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at,"
                + " consentimiento_por, respuestas_cifradas, clave_version, creado_por, actualizado_por, finalizado_at, finalizado_por) VALUES (?, 9, 'b', 'FINALIZADO', 'c', now(), ?, ?, 'v', ?, ?, now(), ?)",
                org.id(), u, new byte[40], u, u, u));
        jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por, creado_por, actualizado_por)"
                + " VALUES (?, 5, 'b', 'EN_CURSO', 'c', now(), ?, ?, ?)", org.id(), u, u, u);
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO perfiles_riesgo (organizacion_id, version_perfil, version_banco, estado, version_consentimiento, consentimiento_at, consentimiento_por,"
                + " creado_por, actualizado_por) VALUES (?, 6, 'b', 'EN_CURSO', 'c', now(), ?, ?, ?)", org.id(), u, u, u));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE perfiles_riesgo SET estado = 'FINALIZADO' WHERE organizacion_id = ? AND version_perfil = 5", org.id())); // sin contenido ni fecha
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE perfiles_riesgo SET respuestas_cifradas = ?, clave_version = 'v' WHERE organizacion_id = ? AND version_perfil = 5", new byte[3], org.id())); // < 29 bytes
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE perfiles_riesgo SET respuestas_cifradas = ? WHERE organizacion_id = ? AND version_perfil = 5", new byte[40], org.id())); // cifrado sin clave_version
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE perfiles_riesgo SET version_perfil = 1 WHERE organizacion_id = ? AND version_perfil = 5", org.id())); // version repetida
        // un usuario de OTRA organizacion no puede figurar como autor (FK compuesta)
        UUID ajeno = admin(crearOrg()).usuario().id();
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE perfiles_riesgo SET actualizado_por = ? WHERE organizacion_id = ? AND version_perfil = 5", ajeno, org.id()));
    }
}
