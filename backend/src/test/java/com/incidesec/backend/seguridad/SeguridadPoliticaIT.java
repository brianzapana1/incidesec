package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.entidad.Rol;

/** Politica de autenticacion por organizacion: permisos, aislamiento, validacion, reautenticacion y auditoria. Solo Incidesec_test. */
class SeguridadPoliticaIT extends IntegracionBase {

    private record Actor(OrgPrueba org, UsuarioPrueba usuario, String token) {
    }

    private Actor actor(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "SEG", permisos));
        return new Actor(org, u, token(u));
    }

    private Actor admin() throws Exception {
        return actor(crearOrg(), Permisos.SEGURIDAD_LEER, Permisos.SEGURIDAD_CONFIGURAR);
    }

    private ResultActions con(String token, MockHttpServletRequestBuilder b, Object cuerpo) throws Exception {
        if (token != null) b = b.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private static Map<String, Object> cuerpo(Actor a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rotacionHabilitada", false);
        m.put("rotacionIntervaloValor", 90);
        m.put("rotacionIntervaloUnidad", "DIAS");
        m.put("longitudMinima", 15);
        m.put("exigirMayusculas", false);
        m.put("exigirMinusculas", false);
        m.put("exigirNumeros", false);
        m.put("exigirSimbolos", false);
        m.put("bloquearReutilizacion", false);
        m.put("historialCantidad", 3);
        m.put("mfaObligatorio", false);
        m.put("totpPermitido", false);
        m.put("correoOtpPermitido", false);
        m.put("passwordActual", a.usuario().password());
        return m;
    }

    private static Map<String, Object> con(Map<String, Object> base, String campo, Object valor) {
        Map<String, Object> m = new LinkedHashMap<>(base);
        m.put(campo, valor);
        return m;
    }

    private int filas(UUID org) {
        return jdbc.queryForObject("SELECT count(*) FROM politicas_autenticacion WHERE organizacion_id = ?", Integer.class, org);
    }

    private Instant activadaAt(UUID org) {
        java.sql.Timestamp t = jdbc.queryForObject("SELECT rotacion_activada_at FROM politicas_autenticacion WHERE organizacion_id = ?",
                java.sql.Timestamp.class, org);
        return t == null ? null : t.toInstant();
    }

    // ---------- Acceso ----------

    @Test
    void sinTokenDa401() throws Exception {
        con(null, get("/api/seguridad/politica"), null).andExpect(status().isUnauthorized());
        con(null, put("/api/seguridad/politica"), cuerpo(admin())).andExpect(status().isUnauthorized());
    }

    @Test
    void sinPermisoDa403YConSoloLeerNoSePuedeEscribir() throws Exception {
        Actor otro = actor(crearOrg(), Permisos.ORGANIZACION_CONFIGURAR);
        con(otro.token(), get("/api/seguridad/politica"), null).andExpect(status().isForbidden());
        con(otro.token(), put("/api/seguridad/politica"), cuerpo(otro)).andExpect(status().isForbidden());
        Actor lector = actor(crearOrg(), Permisos.SEGURIDAD_LEER);
        con(lector.token(), get("/api/seguridad/politica"), null).andExpect(status().isOk());
        con(lector.token(), put("/api/seguridad/politica"), cuerpo(lector)).andExpect(status().isForbidden());
        assertEquals(0, filas(lector.org().id()));
    }

    // ---------- Lectura ----------

    @Test
    void sinFilaDevuelveLaPoliticaPorDefectoVirtualSinInsertar() throws Exception {
        Actor a = admin();
        con(a.token(), get("/api/seguridad/politica"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.rotacionHabilitada").value(false)).andExpect(jsonPath("$.longitudMinima").value(15))
                .andExpect(jsonPath("$.exigirMayusculas").value(false)).andExpect(jsonPath("$.bloquearReutilizacion").value(false))
                .andExpect(jsonPath("$.historialCantidad").value(3)).andExpect(jsonPath("$.mfaObligatorio").value(false))
                .andExpect(jsonPath("$.personalizada").value(false)).andExpect(jsonPath("$.metodosDisponibles.totp").value(false))
                .andExpect(jsonPath("$.metodosDisponibles.correo").value(false)).andExpect(jsonPath("$.usuariosActivos").value(1))
                .andExpect(jsonPath("$.usuariosSinFechaDeCambio").value(1)).andExpect(jsonPath("$.actualizadaAt").doesNotExist())
                .andExpect(jsonPath("$.rotacionActivadaAt").doesNotExist());
        assertEquals(0, filas(a.org().id())); // leer nunca inserta
    }

    // ---------- Escritura, reautenticacion y auditoria ----------

    @Test
    void actualizaPersisteYAuditaElDiffSinValoresSensibles() throws Exception {
        Actor a = admin();
        Map<String, Object> c = con(con(cuerpo(a), "longitudMinima", 16), "exigirNumeros", true);
        con(a.token(), put("/api/seguridad/politica"), c).andExpect(status().isOk()).andExpect(jsonPath("$.longitudMinima").value(16))
                .andExpect(jsonPath("$.exigirNumeros").value(true)).andExpect(jsonPath("$.personalizada").value(true))
                .andExpect(jsonPath("$.actualizadaAt").isNotEmpty());
        con(a.token(), get("/api/seguridad/politica"), null).andExpect(jsonPath("$.longitudMinima").value(16));
        assertEquals(1, filas(a.org().id()));
        assertEquals(a.usuario().id(), jdbc.queryForObject("SELECT actualizada_por FROM politicas_autenticacion WHERE organizacion_id = ?",
                UUID.class, a.org().id()));
        String detalle = jdbc.queryForObject("SELECT despues::text FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'POLITICA_AUTENTICACION_ACTUALIZADA'",
                String.class, a.org().id());
        assertTrue(detalle.contains("longitudMinima:16") && detalle.contains("longitudMinima:15") && detalle.contains("exigirNumeros:true"), detalle);
        assertFalse(detalle.contains(a.usuario().password()));
        // Mismo contenido otra vez: sin cambios, sin nueva auditoria
        con(a.token(), put("/api/seguridad/politica"), c).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'POLITICA_AUTENTICACION_ACTUALIZADA'",
                Integer.class, a.org().id()));
    }

    @Test
    void reautenticacionIncorrectaDa403SinCambiosYSeAudita() throws Exception {
        Actor a = admin();
        con(a.token(), put("/api/seguridad/politica"), con(cuerpo(a), "passwordActual", "otra-clave-cualquiera-1"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        assertEquals(0, filas(a.org().id()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'REAUTENTICACION_FALLIDA'",
                Integer.class, a.org().id()));
        con(a.token(), get("/api/seguridad/politica"), null).andExpect(status().isOk()); // la sesion sigue valida (no fue 401)
    }

    @Test
    void valoresInvalidosDan400() throws Exception {
        Actor a = admin();
        for (Map<String, Object> c : List.of(con(cuerpo(a), "longitudMinima", 11), con(cuerpo(a), "longitudMinima", 14), con(cuerpo(a), "longitudMinima", 129),
                con(cuerpo(a), "rotacionIntervaloUnidad", "XX"), con(cuerpo(a), "rotacionIntervaloValor", 0),
                con(cuerpo(a), "rotacionIntervaloValor", 3651), con(cuerpo(a), "historialCantidad", 0), con(cuerpo(a), "historialCantidad", 11),
                con(cuerpo(a), "rotacionHabilitada", null))) {
            con(a.token(), put("/api/seguridad/politica"), c).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        }
        assertEquals(0, filas(a.org().id()));
    }

    @Test
    void mfaObligatorioYMetodosNoDisponiblesDan409() throws Exception {
        Actor a = admin();
        con(a.token(), put("/api/seguridad/politica"), con(cuerpo(a), "mfaObligatorio", true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MFA_NO_DISPONIBLE"));
        con(a.token(), put("/api/seguridad/politica"), con(cuerpo(a), "totpPermitido", true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("METODO_MFA_NO_DISPONIBLE"));
        con(a.token(), put("/api/seguridad/politica"), con(cuerpo(a), "correoOtpPermitido", true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("METODO_MFA_NO_DISPONIBLE"));
        assertEquals(0, filas(a.org().id()));
    }

    // ---------- Rotacion ----------

    @Test
    void rotacionActivadaAtSoloCambiaEnLaTransicionDeApagadoAEncendido() throws Exception {
        Actor a = admin();
        Map<String, Object> on = con(con(cuerpo(a), "rotacionHabilitada", true), "rotacionIntervaloValor", 30);
        con(a.token(), put("/api/seguridad/politica"), on).andExpect(status().isOk()).andExpect(jsonPath("$.rotacionActivadaAt").isNotEmpty());
        Instant primera = activadaAt(a.org().id());
        assertNotNull(primera);
        Thread.sleep(20);
        con(a.token(), put("/api/seguridad/politica"), con(on, "longitudMinima", 20)).andExpect(status().isOk());
        assertEquals(primera, activadaAt(a.org().id())); // ya estaba activada: no se reinicia
        con(a.token(), put("/api/seguridad/politica"), con(on, "rotacionHabilitada", false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.rotacionActivadaAt").doesNotExist());
        assertNull(activadaAt(a.org().id()));
        Thread.sleep(20);
        con(a.token(), put("/api/seguridad/politica"), on).andExpect(status().isOk());
        assertTrue(activadaAt(a.org().id()).isAfter(primera)); // apagar y encender reinicia la transicion
    }

    @Test
    void limitesDeRotacionYConfirmacionReforzadaMenorDe30Dias() throws Exception {
        Actor a = admin();
        Map<String, Object> on = con(cuerpo(a), "rotacionHabilitada", true);
        // Fuera de limites (7 dias .. 3 anios): 400 con codigo propio y sin escribir nada
        for (Object[] caso : new Object[][] { { 6, "DIAS" }, { 1096, "DIAS" }, { 37, "MESES" }, { 4, "ANIOS" } }) {
            con(a.token(), put("/api/seguridad/politica"), con(con(on, "rotacionIntervaloValor", caso[0]), "rotacionIntervaloUnidad", caso[1]))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("ROTACION_FUERA_DE_LIMITES"));
        }
        assertEquals(0, filas(a.org().id()));
        // Menor de 30 dias: exige confirmacion reforzada
        Map<String, Object> corta = con(on, "rotacionIntervaloValor", 7);
        con(a.token(), put("/api/seguridad/politica"), corta).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFIRMACION_REQUERIDA"));
        con(a.token(), put("/api/seguridad/politica"), con(corta, "confirmarRotacionCorta", false)).andExpect(status().isConflict());
        assertEquals(0, filas(a.org().id()));
        con(a.token(), put("/api/seguridad/politica"), con(corta, "confirmarRotacionCorta", true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.rotacionIntervaloValor").value(7));
        // Limites validos sin confirmacion
        con(a.token(), put("/api/seguridad/politica"), con(on, "rotacionIntervaloValor", 1095)).andExpect(status().isOk());
        con(a.token(), put("/api/seguridad/politica"), con(con(on, "rotacionIntervaloValor", 1), "rotacionIntervaloUnidad", "MESES")).andExpect(status().isOk());
        con(a.token(), put("/api/seguridad/politica"), con(con(on, "rotacionIntervaloValor", 3), "rotacionIntervaloUnidad", "ANIOS")).andExpect(status().isOk());
        // Con la rotacion apagada no se validan los limites (valores guardados)
        con(a.token(), put("/api/seguridad/politica"), con(cuerpo(a), "rotacionIntervaloValor", 3)).andExpect(status().isOk());
    }

    // ---------- Aislamiento ----------

    @Test
    void laPoliticaDeUnaOrganizacionNoCambiaLaDeOtra() throws Exception {
        Actor a = admin();
        Actor b = admin();
        Map<String, Object> c = con(cuerpo(a), "longitudMinima", 30);
        c.put("organizacionId", b.org().id().toString()); // campo ajeno: se ignora, la organizacion sale de la sesion
        con(a.token(), put("/api/seguridad/politica"), c).andExpect(status().isOk());
        con(b.token(), get("/api/seguridad/politica"), null).andExpect(jsonPath("$.longitudMinima").value(15))
                .andExpect(jsonPath("$.personalizada").value(false));
        assertEquals(0, filas(b.org().id()));
        assertEquals(1, filas(a.org().id()));
        String cuerpoB = con(b.token(), get("/api/seguridad/politica"), null).andReturn().getResponse().getContentAsString();
        assertFalse(cuerpoB.contains(a.org().id().toString()));
    }

    // ---------- Permisos ----------

    @Test
    void elCatalogoTiene37PermisosYNingunRolSinAsignacionExplicitaGanaLosDeSeguridad() throws Exception {
        assertEquals(37, Permisos.CATALOGO.size());
        OrgPrueba org = crearOrg();
        String[] todosMenosSeguridad = Permisos.CATALOGO.keySet().stream().filter(p -> !p.startsWith("SEGURIDAD_")).toArray(String[]::new);
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "ADMIN", todosMenosSeguridad));
        String t = token(u);
        List<String> permisos = lista(JSON.readTree(con(t, get("/api/auth/me"), null).andReturn().getResponse().getContentAsString()).get("permisos"));
        assertEquals(35, permisos.size()); // 37 del catalogo menos los 2 SEGURIDAD_*
        assertFalse(permisos.contains(Permisos.SEGURIDAD_LEER) || permisos.contains(Permisos.SEGURIDAD_CONFIGURAR));
        con(t, get("/api/seguridad/politica"), null).andExpect(status().isForbidden());
        con(t, get("/api/admin/permisos"), null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(37));
    }

    @Test
    void unGestorSinSeguridadConfigurarNoPuedeAsignarEseTechoDePermisos() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba gestor = crearUsuario(org, crearRol(org, "GESTOR", Permisos.ROLES_LEER, Permisos.ROLES_GESTIONAR, Permisos.ROLES_ASIGNAR,
                Permisos.USUARIOS_LEER, Permisos.SEGURIDAD_LEER));
        Rol objetivo = crearRol(org, "OBJ", Permisos.USUARIOS_LEER);
        String t = token(gestor);
        con(t, put("/api/admin/roles/" + objetivo.getId() + "/permisos"),
                Map.of("permisos", Arrays.asList(Permisos.USUARIOS_LEER, Permisos.SEGURIDAD_CONFIGURAR)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        // Lo que si posee (SEGURIDAD_LEER) se puede delegar
        con(t, put("/api/admin/roles/" + objetivo.getId() + "/permisos"),
                Map.of("permisos", Arrays.asList(Permisos.USUARIOS_LEER, Permisos.SEGURIDAD_LEER))).andExpect(status().isOk());
    }
}
