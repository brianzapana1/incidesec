package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Credenciales SALIENTES (V7) por HTTP contra Incidesec_test CON la tabla credenciales_salientes_fuente real (V6+V7 aplicadas el
 * 2026-11-13). Clave maestra TEMPORAL generada para esta ejecucion (nunca una clave real). Sin servicios externos: no consulta Wazuh.
 * Contexto propio (clave temporal): se cierra al terminar para no retener su pool de conexiones (53300 en la suite completa).
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CredencialesSalientesIT extends IntegracionBase {

    private static final String CLAVE = clave();

    @DynamicPropertySource
    static void claveMaestra(DynamicPropertyRegistry r) {
        r.add("incidesec.integraciones.credenciales.clave", () -> CLAVE);
    }

    private static String clave() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    @Autowired private CredencialSalienteService credenciales;
    @Autowired private CredencialSalienteRepositorio repo;
    @Autowired private FuenteRepositorio fuentes;
    @Autowired private AuditoriaService auditoria;
    @Autowired private PoliticaAutenticacionService politicas;

    @BeforeEach
    void v7Aplicada() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.credenciales_salientes_fuente') IS NOT NULL", Boolean.class)),
                "V7 no aplicada en esta base");
    }

    private record Gestor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Gestor gestor(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "FUENTES", permisos));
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

    private UUID fuente(Gestor g, String tipo) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("tipo", tipo);
        m.put("clave", "cs-" + aleatorio());
        m.put("nombre", "Fuente credenciales IT");
        if (tipo.equals("WAZUH")) {
            m.put("modo", "PULL");
            m.put("endpointPublico", "https://wz-" + aleatorio() + ".lab.example:9200");
            m.put("configuracion", Map.of("indice", "wazuh-alerts-*"));
            m.put("intervaloSegundos", 300);
        } else {
            m.put("modo", "PUSH");
        }
        String r = enviar(post("/api/integraciones/fuentes"), g.token(), m).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JSON.readTree(r).get("id").asString());
    }

    private static Map<String, Object> cuerpo(String proposito, String usuario, String secreto, String password) {
        Map<String, Object> m = new HashMap<>();
        m.put("proposito", proposito);
        m.put("usuario", usuario);
        m.put("secreto", secreto);
        m.put("passwordActual", password);
        return m;
    }

    private String url(UUID fuente) {
        return "/api/integraciones/fuentes/" + fuente + "/credenciales-salientes";
    }

    private int filas(UUID fuente, String estado) {
        return jdbc.queryForObject("SELECT count(*) FROM credenciales_salientes_fuente WHERE fuente_id = ? AND estado = ?", Integer.class, fuente, estado);
    }

    private FuenteRepositorio.Fila fila(Gestor g, UUID f) {
        return fuentes.porId(g.org().id(), f).orElseThrow();
    }

    @Test
    void registraRotaYRevocaSinExponerElSecretoYSobreviveAlReinicio() throws Exception {
        Gestor g = completo();
        UUID f = fuente(g, "WAZUH");
        String s1 = "s1-" + UUID.randomUUID(), s2 = "s2-" + UUID.randomUUID();

        String r = enviar(post(url(f)), g.token(), cuerpo("indexer", "lector-it", s1, g.usuario().password())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proposito").value("INDEXER")).andExpect(jsonPath("$[0].estado").value("ACTIVA"))
                .andExpect(jsonPath("$[0].usuario").value("lector-it")).andReturn().getResponse().getContentAsString();
        assertFalse(r.contains(s1), "la respuesta nunca lleva el secreto");
        assertFalse(r.contains("secreto"), "ni un campo de secreto");
        String listado = enviar(get(url(f)), g.token(), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(listado.contains(s1));
        // en la base: solo cifrado autenticado con version de clave; en la auditoria: solo el proposito
        assertFalse(jdbc.queryForObject("SELECT encode(secreto_cifrado, 'escape') FROM credenciales_salientes_fuente WHERE fuente_id = ?", String.class, f).contains(s1));
        assertTrue(jdbc.queryForObject("SELECT clave_version FROM credenciales_salientes_fuente WHERE fuente_id = ?", String.class, f).matches("v1:[0-9a-f]{12}"));
        String aud = jdbc.queryForObject("SELECT string_agg(e::text, ' ') FROM eventos_auditoria e WHERE organizacion_id = ?", String.class, g.org().id());
        assertTrue(aud.contains("CREDENCIAL_SALIENTE_REGISTRADA"));
        assertFalse(aud.contains(s1), "la auditoria no contiene el secreto");

        // "reinicio": otra instancia con la MISMA clave maestra descifra; con otra clave, no
        CredencialSalienteService reiniciado = new CredencialSalienteService(repo, fuentes, new CifradoCredenciales(CLAVE, null), auditoria, politicas);
        assertEquals(s1, reiniciado.buscar(g.org().id(), fila(g, f), "INDEXER").orElseThrow().password());
        assertTrue(new CredencialSalienteService(repo, fuentes, new CifradoCredenciales(clave(), null), auditoria, politicas)
                .buscar(g.org().id(), fila(g, f), "INDEXER").isEmpty(), "otra clave maestra no descifra");

        // rotacion: una sola ACTIVA y el uso posterior toma la nueva
        enviar(post(url(f)), g.token(), cuerpo("INDEXER", "lector-it2", s2, g.usuario().password())).andExpect(status().isOk());
        assertEquals(1, filas(f, "ACTIVA"));
        assertEquals(1, filas(f, "REVOCADA"));
        assertEquals(s2, credenciales.buscar(g.org().id(), fila(g, f), "INDEXER").orElseThrow().password());

        // revocar exige la contrasena actual (403, sin cambios) y despues corta el uso sin volver a una referencia del operador
        enviar(post(url(f) + "/INDEXER/revocar"), g.token(), Map.of("passwordActual", "incorrecta")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        assertEquals(1, filas(f, "ACTIVA"));
        enviar(post(url(f) + "/INDEXER/revocar"), g.token(), Map.of("passwordActual", g.usuario().password())).andExpect(status().isOk());
        assertEquals(0, filas(f, "ACTIVA"));
        assertTrue(credenciales.buscar(g.org().id(), fila(g, f), "INDEXER").isEmpty());
        assertTrue(credenciales.gestiona(g.org().id(), fila(g, f), "INDEXER"), "revocada: el cliente PULL falla con CREDENCIAL_NO_DISPONIBLE");
        enviar(post(url(f) + "/INDEXER/revocar"), g.token(), Map.of("passwordActual", g.usuario().password())).andExpect(status().isNotFound());
        // historial inmutable: no se borra ni se reactiva
        assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update("DELETE FROM credenciales_salientes_fuente WHERE fuente_id = ?", f));
        assertThrows(org.springframework.dao.DataAccessException.class,
                () -> jdbc.update("UPDATE credenciales_salientes_fuente SET estado = 'ACTIVA', revocada_at = NULL, revocada_por = NULL WHERE fuente_id = ?", f));
    }

    @Test
    void otraOrganizacionNoVeNiUsaLaCredencial() throws Exception {
        Gestor a = completo(), b = completo();
        UUID fa = fuente(a, "WAZUH"), fb = fuente(b, "WAZUH");
        String s = "sa-" + UUID.randomUUID();
        enviar(post(url(fa)), a.token(), cuerpo("INDEXER", "lector-a", s, a.usuario().password())).andExpect(status().isOk());

        enviar(get(url(fa)), b.token(), null).andExpect(status().isNotFound());
        enviar(post(url(fa)), b.token(), cuerpo("INDEXER", "intruso", "x", b.usuario().password())).andExpect(status().isNotFound());
        enviar(post(url(fa) + "/INDEXER/revocar"), b.token(), Map.of("passwordActual", b.usuario().password())).andExpect(status().isNotFound());
        assertEquals(1, filas(fa, "ACTIVA"));
        // el cifrado de A copiado por SQL a la fuente de B no se descifra (datos asociados: organizacion, fuente, proposito, destino)
        jdbc.update("""
                INSERT INTO credenciales_salientes_fuente (organizacion_id, fuente_id, proposito, usuario, secreto_cifrado, clave_version, creada_por)
                SELECT ?, ?, 'INDEXER', 'copiada', secreto_cifrado, clave_version, ? FROM credenciales_salientes_fuente WHERE fuente_id = ? AND estado = 'ACTIVA'
                """, b.org().id(), fb, b.usuario().id(), fa);
        assertTrue(credenciales.buscar(b.org().id(), fila(b, fb), "INDEXER").isEmpty());
        // ni con la fila de A pero el destino de B (Indexer de A contra otro servidor)
        assertTrue(credenciales.buscar(a.org().id(), new FuenteRepositorio.Fila(fa, "WAZUH", null, null, "PULL", fila(b, fb).endpointPublico(), "{}", null, true,
                300, null, null), "INDEXER").isEmpty());
        assertEquals(s, credenciales.buscar(a.org().id(), fila(a, fa), "INDEXER").orElseThrow().password());
        // la FK compuesta (y el trigger de V7) impiden asociar la credencial a una fuente de otra organizacion
        assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update("""
                INSERT INTO credenciales_salientes_fuente (organizacion_id, fuente_id, proposito, usuario, secreto_cifrado, clave_version, creada_por)
                VALUES (?, ?, 'MANAGER', 'x', '\\x00000000000000000000000000000000000000000000000000000000000000'::bytea, 'v1:000000000000', ?)
                """, b.org().id(), fa, b.usuario().id()));
    }

    @Test
    void permisosYEntradasManipuladas() throws Exception {
        Gestor g = completo();
        UUID f = fuente(g, "WAZUH");
        Gestor lector = gestor(g.org(), Permisos.FUENTES_LEER);
        enviar(get(url(f)), lector.token(), null).andExpect(status().isOk());
        enviar(post(url(f)), lector.token(), cuerpo("INDEXER", "x", "y", lector.usuario().password())).andExpect(status().isForbidden());
        mvc.perform(get(url(f))).andExpect(status().isUnauthorized());
        String pw = g.usuario().password();
        enviar(post(url(f)), g.token(), cuerpo("ROOT", "x", "y", pw)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("CREDENCIAL_INVALIDA"));
        enviar(post(url(f)), g.token(), cuerpo("INDEXER", "usr:pw", "y", pw)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("CREDENCIAL_INVALIDA"));
        enviar(post(url(f)), g.token(), cuerpo("INDEXER", "x", "a" + (char) 0 + "b", pw)).andExpect(status().isBadRequest());
        enviar(post(url(f)), g.token(), cuerpo("INDEXER", "x", "y".repeat(1025), pw)).andExpect(status().isBadRequest());
        enviar(post(url(f)), g.token(), cuerpo("INDEXER", "x", "y", null)).andExpect(status().isBadRequest());
        enviar(post(url(f)), g.token(), cuerpo("MANAGER", "x", "y", pw)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("FUENTE_SIN_DESTINO"));
        enviar(post(url(fuente(g, "CORREO"))), g.token(), cuerpo("INDEXER", "x", "y", pw)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("FUENTE_NO_VERIFICABLE"));
        enviar(post(url(UUID.randomUUID())), g.token(), cuerpo("INDEXER", "x", "y", pw)).andExpect(status().isNotFound());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM credenciales_salientes_fuente WHERE organizacion_id = ?", Integer.class, g.org().id()));
    }

    @Test
    void sinClaveMaestraFallaDeFormaSegura() throws Exception {
        Gestor g = completo();
        UUID f = fuente(g, "WAZUH");
        CredencialSalienteService sin = new CredencialSalienteService(repo, fuentes, new CifradoCredenciales(null, null), auditoria, politicas);
        var actor = new com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado(g.usuario().id(), g.org().id(), UUID.randomUUID(), g.usuario().correo(), "IT");
        ApiException e = assertThrows(ApiException.class, () -> sin.registrar(actor, f, "INDEXER", "x", "y".toCharArray(), g.usuario().password()));
        assertEquals("CREDENCIALES_SALIENTES_NO_DISPONIBLE", e.getCodigo());
        assertEquals(503, e.getEstado().value());
        assertEquals(0, filas(f, "ACTIVA"));
        // una credencial cifrada con la clave del servidor no se descifra sin clave (ni cae a otra fuente de secretos)
        enviar(post(url(f)), g.token(), cuerpo("INDEXER", "x", "s-" + aleatorio(), g.usuario().password())).andExpect(status().isOk());
        assertTrue(sin.buscar(g.org().id(), fila(g, f), "INDEXER").isEmpty());
        // auditoria M1: sin clave, una fuente con credenciales V7 sigue "gestionada" -> el PULL falla con CREDENCIAL_NO_DISPONIBLE en vez de
        // recaer en la referencia del operador; tambien despues de revocarla
        assertTrue(sin.gestiona(g.org().id(), fila(g, f), "INDEXER"));
        enviar(post(url(f) + "/INDEXER/revocar"), g.token(), Map.of("passwordActual", g.usuario().password())).andExpect(status().isOk());
        assertTrue(sin.gestiona(g.org().id(), fila(g, f), "INDEXER"));
        assertFalse(sin.gestiona(g.org().id(), fila(g, f), "MANAGER"), "un proposito sin filas V7 conserva la referencia del operador");
    }

    @Test
    void registrosConcurrentesDejanUnaSolaActiva() throws Exception {
        Gestor g = completo();
        UUID f = fuente(g, "WAZUH");
        ExecutorService ex = Executors.newFixedThreadPool(4);
        try {
            List<Future<Integer>> rs = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                String s = "c" + i + "-" + aleatorio();
                rs.add(ex.submit(() -> enviar(post(url(f)), g.token(), cuerpo("INDEXER", "lector", s, g.usuario().password())).andReturn().getResponse().getStatus()));
            }
            for (Future<Integer> r : rs) assertEquals(200, r.get());
        } finally {
            ex.shutdownNow();
        }
        assertEquals(1, filas(f, "ACTIVA"));
        assertEquals(3, filas(f, "REVOCADA"));
    }
}
