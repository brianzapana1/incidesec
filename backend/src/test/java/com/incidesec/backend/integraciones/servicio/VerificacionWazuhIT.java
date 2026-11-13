package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.agentes.servicio.AgenteService;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.SolicitarRequest;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.ActualizarFuenteRequest;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asistente "Conectar servidor Wazuh" (2026-11-13) contra un Wazuh SIMULADO (no es Wazuh real): verificacion de solo lectura, prueba de
 * acceso registrada por el servidor, instalacion DEDICADA autogestionada y deteccion de instalacion compartida (falla cerrada).
 */
class VerificacionWazuhIT extends IntegracionBase {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path dir;

    @Autowired FuenteRepositorio fuentes;
    @Autowired FuenteService fuenteService;
    @Autowired IngestaRepositorio ingestaRepo;
    @Autowired IngestaService ingesta;
    @Autowired AgenteRepositorio agentesRepo;
    @Autowired AuditoriaService auditoria;
    @Autowired PoliticaAutenticacionService politicas;
    @Autowired PlatformTransactionManager tm;

    private static final String[] PERMISOS = {"AGENTES_LEER", "AGENTES_SOLICITAR", "AGENTES_APROBAR", "FUENTES_LEER", "FUENTES_GESTIONAR"};

    private final Map<String, String> entorno = new HashMap<>();
    private volatile boolean sinLectura;
    /** Instancia propia de cada prueba: la base de pruebas conserva fuentes verificadas de corridas anteriores (de otras organizaciones). */
    private final String cluster = "sim-" + UUID.randomUUID();
    private final String host = "wz" + UUID.randomUUID().toString().substring(0, 12) + ".lab";
    private SimuladorWazuh sim;
    private OrgPrueba orgA, orgB;
    private UsuarioPrueba adminA, adminB;
    private UUID fuenteA;
    /** Configuracion del operador: confirma la instancia de cada prueba como DEDICADA a la organizacion A ("=*"). */
    private AsignacionesWazuh operador = new AsignacionesWazuh("");

    private VinculacionWazuh vinculacion() {
        return new VinculacionWazuh(fuentes, operador);
    }

    private UUID fuente(OrgPrueba org, String ref, String modalidad) {
        String cfg = "{\"modalidad\":\"" + modalidad + "\",\"managerUrl\":\"https://" + host + ":55000\",\"managerReferencia\":\"" + ref + "\"}";
        return jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, endpoint_publico, configuracion_no_secreta, referencia_secreto,
                       activa, intervalo_segundos)
                VALUES (?, 'WAZUH', ?, 'Wazuh propio', 'PULL', ?, ?::jsonb, ?, false, 300) RETURNING id
                """, UUID.class, org.id(), "wz-" + aleatorio(), "https://" + host + ":9200", cfg, ref);
    }

    private void credencial(String nombre, OrgPrueba org, String destino, String password) {
        entorno.put(nombre, "{\"organizacion\":\"%s\",\"destino\":\"%s\",\"usuario\":\"lector\",\"password\":\"%s\"}".formatted(org.id(), destino, password));
    }

    @BeforeEach
    void preparar() throws Exception {
        orgA = crearOrg();
        orgB = crearOrg();
        adminA = crearUsuario(orgA, crearRol(orgA, "ADMIN", PERMISOS));
        adminB = crearUsuario(orgB, crearRol(orgB, "ADMIN", PERMISOS));
        fuenteA = fuente(orgA, "env:INCIDESEC_WAZUH_CRED_A", "DEDICADA");
        operador = new AsignacionesWazuh(orgA.id() + "@" + host + ":9200=*");
        for (String p : List.of("A", "B")) {
            OrgPrueba o = p.equals("A") ? orgA : orgB;
            credencial("INCIDESEC_WAZUH_CRED_" + p, o, host + ":9200", "pw-sintetica");
        }
        // La credencial del Manager se liga a su propio destino (host:55000), igual que en produccion.
        credencial("INCIDESEC_WAZUH_CRED_AM", orgA, host + ":55000", "pw-sintetica");
        jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = jsonb_set(configuracion_no_secreta, '{managerReferencia}', '\"env:INCIDESEC_WAZUH_CRED_AM\"') WHERE id = ?", fuenteA);

        sim = new SimuladorWazuh(dir, host);
        String basic = "Basic " + Base64.getEncoder().encodeToString("lector:pw-sintetica".getBytes(StandardCharsets.UTF_8));
        sim.ruta("/", (ex, cuerpo) -> {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                SimuladorWazuh.json(ex, 200, "{\"data\":{\"title\":\"Wazuh API REST\",\"api_version\":\"4.14.0\"},\"error\":0}");
            } else if (basic.equals(auth)) {
                SimuladorWazuh.json(ex, 200, "{\"name\":\"node-1\",\"cluster_uuid\":\"" + cluster + "\",\"version\":{\"number\":\"7.10.2\"}}");
            } else {
                SimuladorWazuh.json(ex, 401, "{}");
            }
        });
        sim.ruta("/wazuh-alerts-*/_search", (ex, cuerpo) -> {
            if (!basic.equals(ex.getRequestHeaders().getFirst("Authorization"))) { SimuladorWazuh.json(ex, 401, "{}"); return; }
            if (sinLectura) { SimuladorWazuh.json(ex, 403, "{}"); return; }
            SimuladorWazuh.json(ex, 200, "{\"hits\":{\"hits\":[]}}");
        });
        sim.ruta("/security/user/authenticate", (ex, cuerpo) -> {
            if (!basic.equals(ex.getRequestHeaders().getFirst("Authorization"))) { SimuladorWazuh.json(ex, 401, "{}"); return; }
            SimuladorWazuh.json(ex, 200, "{\"data\":{\"token\":\"jwt.sintetico.0123456789\"}}");
        });
        sim.ruta("/agents", (ex, cuerpo) -> SimuladorWazuh.json(ex, 200, """
                {"data":{"affected_items":[{"id":"000","name":"wazuh-manager","status":"active"},
                 {"id":"001","name":"BRIANPC","os":{"name":"Microsoft Windows 11 Pro","version":"10.0.26200"},"status":"active"},
                 {"id":"002","name":"BRIAN\\u202eexe","os":{"name":"Microsoft Windows 11 Home"},"status":"disconnected"}]}}"""));
    }

    @AfterEach
    void cerrar() {
        if (sim != null) sim.close();
    }

    private WazuhPullService pull(boolean habilitado) throws Exception {
        return new WazuhPullService(habilitado, fuentes, ingestaRepo, ingesta, agentesRepo, auditoria, destinos(), sim.cliente(), entorno::get,
                Clock.systemUTC(), vinculacion(), WazuhPullService.AlmacenCredenciales.NINGUNO);
    }

    private DestinoSaliente destinos() {
        return new DestinoSaliente(java.util.Set.of(9200, 55000), java.util.Set.of(new DestinoSaliente.Confiable(host, 9200),
                new DestinoSaliente.Confiable(host, 55000)), h -> {
                    try {
                        return List.of(java.net.InetAddress.getByAddress(h, SimuladorWazuh.IP_FIJADA));
                    } catch (java.net.UnknownHostException e) {
                        return List.of();
                    }
                });
    }

    private VerificacionWazuhService verificador(WazuhPullService w) {
        return new VerificacionWazuhService(w, fuentes, vinculacion(), auditoria, tm);
    }

    private static UsuarioAutenticado actor(UsuarioPrueba u) {
        return new UsuarioAutenticado(u.id(), u.orgId(), UUID.randomUUID(), u.correo(), "Admin");
    }

    private JsonNode verificacionGuardada(OrgPrueba org, UUID fuente) {
        return JSON.readTree(fuentes.porId(org.id(), fuente).orElseThrow().configuracion()).path("verificacion");
    }

    private void aprobar(UsuarioPrueba u, UUID fuente, String id) {
        AgenteService agentes = new AgenteService(agentesRepo, fuentes, auditoria, politicas, vinculacion());
        var a = tx(() -> agentes.solicitar(actor(u), new SolicitarRequest(fuente, "equipo-" + id, null, null)));
        tx(() -> agentes.aprobar(actor(u), a.id(), u.password(), id));
    }

    @Test
    void laVerificacionEsDeSoloLecturaRegistraLaPruebaYPermiteIncorporarAgentesDeLaInstalacionDedicada() throws Exception {
        var r = verificador(pull(true)).verificar(actor(adminA), fuenteA);

        assertTrue(r.pasos().stream().allMatch(p -> p.estado().equals("OK")), "todos los pasos OK: " + r.pasos());
        assertEquals("DEDICADA_VERIFICADA", r.vinculacion());
        assertEquals("7.10.2", r.versionIndexer());
        assertEquals("4.14.0", r.versionManager());
        assertEquals(List.of("001", "002"), r.agentes().stream().map(VerificacionWazuhService.AgenteVerificado::id).toList(), "sin el 000 del Manager");
        assertTrue(r.agentes().stream().allMatch(VerificacionWazuhService.AgenteVerificado::incorporable));
        assertFalse(r.agentes().get(1).nombre().indexOf(0x202E) >= 0, "el texto remoto llega sin caracteres de formato");
        JsonNode v = verificacionGuardada(orgA, fuenteA);
        assertEquals(cluster, v.path("clusterUuid").asString());
        assertEquals(host + ":9200", v.path("instancia").asString());

        // Solo operaciones de la lista de lectura; la busqueda de prueba no pide documentos.
        assertFalse(sim.recibidas.isEmpty());
        for (var q : sim.recibidas) {
            String ruta = q.ruta();
            assertTrue(OperacionesWazuh.permitida(q.metodo(), ruta), "operacion fuera de la lista: " + q.metodo() + " " + q.ruta());
            if (ruta.endsWith("/_search")) assertEquals(0, JSON.readTree(q.cuerpo()).path("size").asInt(-1));
        }

        // Instalacion dedicada verificada: la organizacion incorpora su agente sin asignacion del operador.
        aprobar(adminA, fuenteA, "001");
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM agentes_wazuh WHERE organizacion_id = ? AND estado_vinculacion = 'APROBADO'",
                Integer.class, orgA.id()));
        Integer auditados = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_VERIFICACION'",
                Integer.class, orgA.id());
        assertEquals(1, auditados);
    }

    @Test
    void siOtraOrganizacionDemuestraAccesoALaMismaInstanciaEsCompartidaYNadieIncorporaSinAsignacion() throws Exception {
        verificador(pull(true)).verificar(actor(adminA), fuenteA);
        UUID fuenteB = fuente(orgB, "env:INCIDESEC_WAZUH_CRED_B", "DEDICADA");
        credencial("INCIDESEC_WAZUH_CRED_B", orgB, host + ":9200", "pw-sintetica");
        credencial("INCIDESEC_WAZUH_CRED_BM", orgB, host + ":55000", "pw-sintetica");
        jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = jsonb_set(configuracion_no_secreta, '{managerReferencia}', '\"env:INCIDESEC_WAZUH_CRED_BM\"') WHERE id = ?", fuenteB);
        var rb = verificador(pull(true)).verificar(actor(adminB), fuenteB);

        assertEquals("DEDICADA_SIN_CONFIRMAR", rb.vinculacion(), "hacia el cliente no se revela que otra organizacion usa la instancia");
        assertTrue(rb.agentes().isEmpty(), "B no ve los equipos de la instancia");
        assertEquals(2, rb.agentesNoAutorizados());
        assertEquals("CONFLICTO", vinculacion().estado(orgA.id(), fuentes.porId(orgA.id(), fuenteA).orElseThrow()), "la dedicada de A tambien falla cerrada");
        ApiException e = assertThrows(ApiException.class, () -> aprobar(adminA, fuenteA, "001"));
        assertEquals("AGENTE_NO_ASIGNADO", e.getCodigo());
        e = assertThrows(ApiException.class, () -> aprobar(adminB, fuenteB, "002"));
        assertEquals("AGENTE_NO_ASIGNADO", e.getCodigo());
    }

    @Test
    void elClienteNoPuedeEscribirLaPruebaYEditarLaFuenteLaBorra() throws Exception {
        verificador(pull(true)).verificar(actor(adminA), fuenteA);
        JsonNode cfg = JSON.readTree("{\"modalidad\":\"DEDICADA\",\"verificacion\":{\"instancia\":\"otra:9200\",\"clusterUuid\":\"falso\"}}");
        tx(() -> fuenteService.actualizar(actor(adminA), fuenteA,
                new ActualizarFuenteRequest("Wazuh propio", "PULL", "https://" + host + ":9200", cfg, null, 300)));
        assertTrue(verificacionGuardada(orgA, fuenteA).isMissingNode(), "la verificacion enviada por el cliente se descarta");
        assertEquals("DEDICADA_SIN_VERIFICAR", vinculacion().estado(orgA.id(), fuentes.porId(orgA.id(), fuenteA).orElseThrow()));
        assertEquals("AGENTE_NO_ASIGNADO", assertThrows(ApiException.class, () -> aprobar(adminA, fuenteA, "001")).getCodigo());
    }

    @Test
    void credencialIncorrectaOTlsNoConfiableFallanSinRegistrarPrueba() throws Exception {
        credencial("INCIDESEC_WAZUH_CRED_A", orgA, host + ":9200", "incorrecta");
        var r = verificador(pull(true)).verificar(actor(adminA), fuenteA);
        var auth = r.pasos().stream().filter(p -> p.paso().equals("INDEXER_AUTENTICACION")).findFirst().orElseThrow();
        assertEquals("FALLO", auth.estado());
        assertEquals("HTTP_401", auth.codigo());
        assertEquals("OMITIDO", r.pasos().stream().filter(p -> p.paso().equals("INDEXER_LECTURA")).findFirst().orElseThrow().estado());
        assertTrue(verificacionGuardada(orgA, fuenteA).isMissingNode());
        assertEquals("DEDICADA_SIN_VERIFICAR", r.vinculacion());

        // Certificado de otro emisor: el cliente no confia (nunca trust-all).
        credencial("INCIDESEC_WAZUH_CRED_A", orgA, host + ":9200", "pw-sintetica");
        try (SimuladorWazuh otro = new SimuladorWazuh(java.nio.file.Files.createDirectories(dir.resolve("otro")), "otro.lab")) {
            WazuhPullService w = new WazuhPullService(true, fuentes, ingestaRepo, ingesta, agentesRepo, auditoria, destinos(),
                    sim.cliente(otro.confianza, 1024 * 1024, 5_000), entorno::get, Clock.systemUTC(), vinculacion(), WazuhPullService.AlmacenCredenciales.NINGUNO);
            var t = verificador(w).verificar(actor(adminA), fuenteA);
            var paso = t.pasos().stream().filter(p -> p.paso().equals("INDEXER_AUTENTICACION")).findFirst().orElseThrow();
            assertEquals("FALLO", paso.estado());
            assertTrue(paso.codigo().startsWith("TLS"), "codigo TLS: " + paso.codigo());
        }
        assertTrue(verificacionGuardada(orgA, fuenteA).isMissingNode());
    }

    @Test
    void moduloDeshabilitadoYFuenteAjena() throws Exception {
        ApiException e = assertThrows(ApiException.class, () -> verificador(pull(false)).verificar(actor(adminA), fuenteA));
        assertEquals("WAZUH_PULL_DESHABILITADO", e.getCodigo());
        e = assertThrows(ApiException.class, () -> verificador(pull(true)).verificar(actor(adminB), fuenteA));
        assertEquals(404, e.getEstado().value());
        assertTrue(verificacionGuardada(orgA, fuenteA).isMissingNode());
    }

    @Test
    void sinConfirmacionDelOperadorLaVerificacionNoBastaNiMuestraEquiposAjenos() throws Exception {
        operador = new AsignacionesWazuh(""); // el ADMIN declaro DEDICADA y verifico, pero el operador no confirmo la propiedad
        var r = verificador(pull(true)).verificar(actor(adminA), fuenteA);
        assertEquals("DEDICADA_SIN_CONFIRMAR", r.vinculacion());
        assertTrue(r.agentes().isEmpty());
        assertEquals(2, r.agentesNoAutorizados());
        assertEquals("AGENTE_NO_ASIGNADO", assertThrows(ApiException.class, () -> aprobar(adminA, fuenteA, "002")).getCodigo(),
                "poseer una credencial no prueba la propiedad (auditoria A-1)");
    }

    @Test
    void sinPermisoDeLecturaNoSeRegistraLaPrueba() throws Exception {
        sinLectura = true;
        var r = verificador(pull(true)).verificar(actor(adminA), fuenteA);
        var lectura = r.pasos().stream().filter(p -> p.paso().equals("INDEXER_LECTURA")).findFirst().orElseThrow();
        assertEquals("SIN_PERMISO_LECTURA", lectura.codigo());
        assertTrue(verificacionGuardada(orgA, fuenteA).isMissingNode());
        assertEquals("DEDICADA_SIN_VERIFICAR", r.vinculacion());
    }
}
