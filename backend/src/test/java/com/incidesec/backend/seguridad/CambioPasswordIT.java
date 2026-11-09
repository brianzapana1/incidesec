package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;

/** Cambio de contrasena, historial, revocacion de sesiones y vencimiento por peticion. Solo Incidesec_test. */
class CambioPasswordIT extends IntegracionBase {

    private static String clave() {
        return "Clave-" + UUID.randomUUID();
    }

    private UsuarioPrueba usuario(OrgPrueba org, String... permisos) {
        return crearUsuario(org, crearRol(org, "CAMBIO", permisos));
    }

    private ResultActions con(String token, MockHttpServletRequestBuilder b, Object cuerpo) throws Exception {
        if (token != null) b = b.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private ResultActions cambiar(String token, String actual, String nueva) throws Exception {
        return con(token, post("/api/auth/password"), Map.of("passwordActual", actual, "passwordNueva", nueva));
    }

    private JsonNode me(String token) throws Exception {
        return JSON.readTree(con(token, get("/api/auth/me"), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    /** Fixture directo en la base de pruebas: politica de la organizacion. */
    private void politica(UUID org, String asignaciones) {
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id) VALUES (?)", org);
        jdbc.update("UPDATE politicas_autenticacion SET " + asignaciones + " WHERE organizacion_id = ?", org);
    }

    private String hashDe(UUID usuario) {
        return jdbc.queryForObject("SELECT password_hash FROM usuarios WHERE id = ?", String.class, usuario);
    }

    private int historial(UUID usuario) {
        return jdbc.queryForObject("SELECT count(*) FROM historial_contrasenas WHERE usuario_id = ?", Integer.class, usuario);
    }

    private int auditoria(UUID org, String accion) {
        return jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ?", Integer.class, org, accion);
    }

    // ---------- Cambio ----------

    @Test
    void sinTokenDa401YCuerpoVacioDa400() throws Exception {
        con(null, post("/api/auth/password"), Map.of("passwordActual", "x", "passwordNueva", "y")).andExpect(status().isUnauthorized());
        UsuarioPrueba u = usuario(crearOrg());
        con(token(u), post("/api/auth/password"), Map.of("passwordActual", "")).andExpect(status().isBadRequest());
    }

    @Test
    void cambioCorrectoPermiteEntrarConLaNuevaYNoConLaAnteriorYConservaElHashAnterior() throws Exception {
        UsuarioPrueba u = usuario(crearOrg()); // sin ningun permiso: el endpoint no exige permiso especifico
        String t = token(u);
        String hashAntes = hashDe(u.id());
        String nueva = clave();
        cambiar(t, u.password(), nueva).andExpect(status().isNoContent());
        login(u.dominio(), u.correo(), nueva, ipAleatoria()).andExpect(status().isOk());
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isUnauthorized());
        assertEquals(1, historial(u.id()));
        assertEquals(hashAntes, jdbc.queryForObject("SELECT password_hash FROM historial_contrasenas WHERE usuario_id = ?", String.class, u.id()));
        assertNotNull(jdbc.queryForObject("SELECT password_cambiada_at FROM usuarios WHERE id = ?", java.sql.Timestamp.class, u.id()));
        assertFalse(jdbc.queryForObject("SELECT cambio_password_obligatorio FROM usuarios WHERE id = ?", Boolean.class, u.id()));
        assertEquals(1, auditoria(u.orgId(), "CAMBIO_PASSWORD"));
        // Ninguna clave en claro en ninguna tabla tocada
        for (String claro : List.of(u.password(), nueva)) {
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM usuarios WHERE password_hash = ?", Integer.class, claro));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM historial_contrasenas WHERE password_hash = ?", Integer.class, claro));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND despues::text LIKE ?",
                    Integer.class, u.orgId(), "%" + claro + "%"));
        }
    }

    @Test
    void claveActualIncorrectaDa400NuncaDa401NiCambiaNadaYSeAudita() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        String t = token(u);
        String hash = hashDe(u.id());
        cambiar(t, "no-es-la-clave-actual-1", clave()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PASSWORD_ACTUAL_INCORRECTA"));
        assertEquals(hash, hashDe(u.id()));
        assertEquals(0, historial(u.id()));
        assertEquals(1, auditoria(u.orgId(), "CAMBIO_PASSWORD_FALLIDO"));
        me(t); // la sesion sigue valida
    }

    @Test
    void sinPoliticaRechazaCortaPredecibleYMasDe72BytesConMotivos() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        String t = token(u);
        String corta = "Corta-1";
        String body = cambiar(t, u.password(), corta).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("PASSWORD_DEBIL"))
                .andExpect(jsonPath("$.motivos[0]").value("LONGITUD")).andReturn().getResponse().getContentAsString();
        assertFalse(body.contains(corta));
        cambiar(t, u.password(), "aaaaaaaaaaaaaaaa").andExpect(status().isBadRequest()).andExpect(jsonPath("$.motivos[0]").value("PREDECIBLE"));
        cambiar(t, u.password(), "ñ".repeat(40)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.motivos").value(org.hamcrest.Matchers.hasItem("BYTES")));
    }

    @Test
    void laPoliticaDeLaOrganizacionExigeLongitudYClases() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org.id(), "longitud_minima = 20, exigir_mayusculas = true, exigir_numeros = true, exigir_simbolos = true");
        UsuarioPrueba u = usuario(org);
        String t = token(u);
        cambiar(t, u.password(), "abcdefghijklmnopqr").andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("PASSWORD_DEBIL"))
                .andExpect(jsonPath("$.motivos.length()").value(4)); // LONGITUD, MAYUSCULA, NUMERO, SIMBOLO
        cambiar(t, u.password(), "Abcdefghijklmnopqrs-1234").andExpect(status().isNoContent());
    }

    @Test
    void repetirLaVigenteSiempreDa409() throws Exception {
        UsuarioPrueba u = usuario(crearOrg()); // sin politica
        cambiar(token(u), u.password(), u.password()).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PASSWORD_REUTILIZADA"));
    }

    @Test
    void conBloqueoActivoSeRechazanLosUltimosNHashes() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org.id(), "bloquear_reutilizacion = true, historial_cantidad = 1");
        UsuarioPrueba u = usuario(org);
        String t = token(u);
        String a = u.password(), b = clave(), c = clave();
        cambiar(t, a, b).andExpect(status().isNoContent());
        cambiar(t, b, c).andExpect(status().isNoContent());
        cambiar(t, c, b).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PASSWORD_REUTILIZADA")); // B es el ultimo reemplazado
        cambiar(t, c, a).andExpect(status().isNoContent()); // A queda fuera de la ventana de 1
        assertEquals(3, historial(u.id()));
    }

    @Test
    void conBloqueoApagadoSePermiteReutilizar() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org.id(), "bloquear_reutilizacion = false");
        UsuarioPrueba u = usuario(org);
        String t = token(u);
        String b = clave();
        cambiar(t, u.password(), b).andExpect(status().isNoContent());
        cambiar(t, b, u.password()).andExpect(status().isNoContent());
        assertEquals(2, historial(u.id())); // el historial se conserva aunque el bloqueo este apagado
    }

    @Test
    void elHistorialEsAppendOnly() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        cambiar(token(u), u.password(), clave()).andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataAccessException.class,
                () -> jdbc.update("DELETE FROM historial_contrasenas WHERE usuario_id = ?", u.id()));
    }

    @Test
    void dosCambiosSimultaneosUnoGanaYElOtroFallaDeFormaControlada() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        String t = token(u);
        String n1 = clave(), n2 = clave();
        CountDownLatch salida = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> r = new ArrayList<>();
            for (String nueva : List.of(n1, n2)) {
                r.add(pool.submit(() -> {
                    salida.await();
                    return cambiar(t, u.password(), nueva).andReturn().getResponse().getStatus();
                }));
            }
            salida.countDown();
            List<Integer> estados = new ArrayList<>();
            for (Future<Integer> f : r) estados.add(f.get());
            estados.sort(Integer::compare);
            assertEquals(List.of(204, 400), estados); // el segundo ve la clave ya cambiada: PASSWORD_ACTUAL_INCORRECTA
        } finally {
            pool.shutdownNow();
        }
        String hash = hashDe(u.id());
        assertTrue(encoder.matches(n1, hash) ^ encoder.matches(n2, hash)); // exactamente una de las dos
        assertEquals(1, historial(u.id()));
    }

    @Test
    void revocaLasDemasSesionesYConservaLaActual() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        String actual = token(u);
        String otra = token(u);
        cambiar(actual, u.password(), clave()).andExpect(status().isNoContent());
        con(otra, get("/api/auth/me"), null).andExpect(status().isUnauthorized());
        me(actual);
    }

    @Test
    void despuesDeVariosIntentosFallidosElLimiteDa429() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        String t = token(u);
        for (int i = 0; i < 5; i++) cambiar(t, "incorrecta-" + i + "-xxxxxx", clave()).andExpect(status().isBadRequest());
        cambiar(t, u.password(), clave()).andExpect(status().isTooManyRequests());
    }

    // ---------- Vencimiento y cambio obligatorio ----------

    @Test
    void contrasenaVencidaBloqueaEndpointsNormalesPeroPermiteMeCambiarYLuegoAcceder() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = usuario(org, Permisos.USUARIOS_LEER);
        String t = token(u); // token emitido ANTES de que la clave venza
        con(t, get("/api/admin/usuarios"), null).andExpect(status().isOk());
        politica(org.id(), "rotacion_habilitada = true, rotacion_intervalo_valor = 1, rotacion_intervalo_unidad = 'DIAS', rotacion_activada_at = now() - interval '10 days'");
        jdbc.update("UPDATE usuarios SET password_cambiada_at = now() - interval '2 days' WHERE id = ?", u.id());

        con(t, get("/api/admin/usuarios"), null).andExpect(status().isForbidden());
        con(t, get("/api/organizacion/configuracion"), null).andExpect(status().isForbidden()); // tambien los endpoints sin @PreAuthorize
        JsonNode perfil = me(t);
        assertTrue(perfil.get("cambioPasswordRequerido").asBoolean());
        assertEquals(0, perfil.get("permisos").size());
        assertNotNull(perfil.get("passwordVenceEn"));

        cambiar(t, u.password(), clave()).andExpect(status().isNoContent());
        con(t, get("/api/admin/usuarios"), null).andExpect(status().isOk());
        JsonNode despues = me(t);
        assertFalse(despues.get("cambioPasswordRequerido").asBoolean());
        assertTrue(despues.get("permisos").size() > 0);
    }

    @Test
    void conLaClavePendienteSePuedeCerrarSesion() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = usuario(org, Permisos.USUARIOS_LEER);
        String t = token(u);
        jdbc.update("UPDATE usuarios SET cambio_password_obligatorio = true WHERE id = ?", u.id());
        con(t, get("/api/admin/usuarios"), null).andExpect(status().isForbidden());
        con(t, post("/api/auth/logout"), null).andExpect(status().isNoContent());
        con(t, get("/api/auth/me"), null).andExpect(status().isUnauthorized());
    }

    @Test
    void elCambioObligatorioSeLevantaAlCambiarLaClave() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.USUARIOS_LEER);
        String t = token(u);
        jdbc.update("UPDATE usuarios SET cambio_password_obligatorio = true WHERE id = ?", u.id());
        assertTrue(me(t).get("cambioPasswordRequerido").asBoolean());
        assertTrue(me(t).get("passwordVenceEn").isNull()); // sin rotacion no hay fecha de vencimiento
        cambiar(t, u.password(), clave()).andExpect(status().isNoContent());
        assertFalse(me(t).get("cambioPasswordRequerido").asBoolean());
    }

    @Test
    void usuarioMigradoSinFechaNoVenceHastaLaActivacionMasElIntervalo() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = usuario(org, Permisos.USUARIOS_LEER); // password_cambiada_at = NULL (cuenta migrada)
        String t = token(u);
        politica(org.id(), "rotacion_habilitada = true, rotacion_intervalo_valor = 30, rotacion_intervalo_unidad = 'DIAS', rotacion_activada_at = now()");
        JsonNode perfil = me(t);
        assertFalse(perfil.get("cambioPasswordRequerido").asBoolean()); // no se inventa una fecha historica
        Instant vence = Instant.parse(perfil.get("passwordVenceEn").asString());
        assertTrue(vence.isAfter(Instant.now().plusSeconds(29L * 86400)) && vence.isBefore(Instant.now().plusSeconds(31L * 86400)));
        con(t, get("/api/admin/usuarios"), null).andExpect(status().isOk());
        // Simula el paso del tiempo moviendo la activacion al pasado
        jdbc.update("UPDATE politicas_autenticacion SET rotacion_activada_at = now() - interval '31 days' WHERE organizacion_id = ?", org.id());
        assertTrue(me(t).get("cambioPasswordRequerido").asBoolean());
        con(t, get("/api/admin/usuarios"), null).andExpect(status().isForbidden());
    }

    // ---------- Altas ----------

    @Test
    void lasAltasAplicanLaPoliticaDeLaOrganizacionYFijanLaFechaDeCambio() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org.id(), "exigir_numeros = true");
        UsuarioPrueba admin = usuario(org, Permisos.USUARIOS_CREAR);
        String t = token(admin);
        String correo = "n" + aleatorio() + "@" + org.dominio();
        con(t, post("/api/admin/usuarios"), Map.of("correo", correo, "nombre", "Nuevo", "password", "SinNumerosAqui-xx"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("PASSWORD_NO_VALIDA"));
        con(t, post("/api/admin/usuarios"), Map.of("correo", correo, "nombre", "Nuevo", "password", "ConNumeros-12345")).andExpect(status().isCreated());
        assertNotNull(jdbc.queryForObject("SELECT password_cambiada_at FROM usuarios WHERE organizacion_id = ? AND correo = ?",
                java.sql.Timestamp.class, org.id(), correo));
    }
}
