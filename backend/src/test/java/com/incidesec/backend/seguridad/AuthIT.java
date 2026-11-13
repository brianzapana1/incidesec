package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/** RF-01 / RNF-02: login, perfil, logout, sesion revocable, errores uniformes y limite de intentos. */
class AuthIT extends IntegracionBase {

    private String bearer(String t) {
        return "Bearer " + t;
    }

    @Test
    void loginPorDominioDevuelveTokenYGuardaSoloElHash() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);

        String cuerpo = login(u.dominio(), u.correo(), u.password(), ipAleatoria())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(28800))
                .andReturn().getResponse().getContentAsString();
        String token = JSON.readTree(cuerpo).get("accessToken").asString();

        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT token_hash, revocada_at, expira_at > now() AS vigente FROM sesiones WHERE usuario_id = ?", u.id());
        assertEquals(1, filas.size());
        String hash = (String) filas.get(0).get("token_hash");
        assertEquals(64, hash.length());
        assertNotEquals(token, hash);
        assertFalse(hash.contains(token));
        assertEquals(null, filas.get(0).get("revocada_at"));
        assertEquals(true, filas.get(0).get("vigente"));
    }

    @Test
    void unTokenCaducadoORevocadoNoImpideIniciarSesionDeNuevo() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String viejo = token(u);
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + viejo)).andExpect(status().isNoContent());
        // El cliente reenvia por error el token ya revocado en la cabecera del login: debe poder entrar igual.
        mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer " + viejo)
                .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; })
                .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer basura.total.x")
                .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; })
                .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()))))
                .andExpect(status().isOk());
    }

    @Test
    void elCaracterNulEnLasEntradasDa400EnLugarDeError500() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        login(u.dominio(), "a\u0000b@x.example", u.password(), ipAleatoria()).andExpect(status().isBadRequest());
        login(u.dominio() + "\u0000", u.correo(), u.password(), ipAleatoria()).andExpect(status().isBadRequest());
        login(u.dominio(), u.correo(), "clave\u0000x", ipAleatoria()).andExpect(status().isBadRequest());
    }

    @Test
    void loginPorOrganizacionIdTambienFunciona() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; })
                .content(JSON.writeValueAsString(Map.of("organizacionId", org.id().toString(),
                        "correo", u.correo(), "password", u.password()))))
                .andExpect(status().isOk());
    }

    @Test
    void loginExigeExactamenteUnIdentificadorDeOrganizacion() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        for (Map<String, String> cuerpo : List.of(
                Map.of("dominio", org.dominio(), "organizacionId", org.id().toString(), "correo", u.correo(), "password", u.password()),
                Map.of("correo", u.correo(), "password", u.password()))) {
            mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                    .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; })
                    .content(JSON.writeValueAsString(cuerpo)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.codigo").value("VALIDACION_FALLIDA"));
        }
    }

    @Test
    void erroresDeCredencialesSonIndistinguibles() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        String claveMala = login(u.dominio(), u.correo(), "otra-clave-incorrecta", ip).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String usuarioInexistente = login(u.dominio(), "nadie@" + u.dominio(), u.password(), ip).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String orgInexistente = login("no-existe-" + aleatorio() + ".example", u.correo(), u.password(), ip)
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString();
        for (String r : List.of(claveMala, usuarioInexistente, orgInexistente)) {
            assertEquals("CREDENCIALES_INVALIDAS", JSON.readTree(r).get("codigo").asString());
            assertEquals("Credenciales invalidas.", JSON.readTree(r).get("mensaje").asString());
        }
    }

    @Test
    void usuarioInactivoYOrganizacionInactivaNoPuedenEntrar() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba inactivo = crearUsuario(org);
        jdbc.update("UPDATE usuarios SET activo = false WHERE id = ?", inactivo.id());
        login(inactivo.dominio(), inactivo.correo(), inactivo.password(), ipAleatoria()).andExpect(status().isUnauthorized());

        OrgPrueba org2 = crearOrg();
        UsuarioPrueba u2 = crearUsuario(org2);
        jdbc.update("UPDATE organizaciones SET activa = false WHERE id = ?", org2.id());
        login(u2.dominio(), u2.correo(), u2.password(), ipAleatoria()).andExpect(status().isUnauthorized());
    }

    @Test
    void usuarioEliminadoLogicamenteNoPuedeEntrar() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        jdbc.update("UPDATE usuarios SET deleted_at = now() WHERE id = ?", u.id());
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isUnauthorized());
    }

    @Test
    void mismoCorreoEnDosOrganizacionesResuelveLaCorrecta() throws Exception {
        OrgPrueba a = crearOrg();
        OrgPrueba b = crearOrg();
        String correo = "compartido" + aleatorio() + "@mail.example";
        String claveA = "Pw-" + UUID.randomUUID();
        String claveB = "Pw-" + UUID.randomUUID();
        tx(() -> {
            usuarios.saveAndFlush(new com.incidesec.backend.seguridad.entidad.Usuario(a.id(), correo, "A", encoder.encode(claveA)));
            usuarios.saveAndFlush(new com.incidesec.backend.seguridad.entidad.Usuario(b.id(), correo, "B", encoder.encode(claveB)));
            return null;
        });
        String tokenA = JSON.readTree(login(a.dominio(), correo, claveA, ipAleatoria()).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(tokenA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizacionId").value(a.id().toString()))
                .andExpect(jsonPath("$.nombre").value("A"));
        // La clave de B no sirve en la organizacion A.
        login(a.dominio(), correo, claveB, ipAleatoria()).andExpect(status().isUnauthorized());
    }

    @Test
    void perfilDevuelveRolesPermisosYNuncaHashNiToken() throws Exception {
        OrgPrueba org = crearOrg();
        Rol rol = crearRol(org, "LECTOR", Permisos.USUARIOS_LEER, Permisos.ROLES_LEER);
        UsuarioPrueba u = crearUsuario(org, rol);
        String token = token(u);
        String cuerpo = mvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correo").value(u.correo()))
                .andExpect(jsonPath("$.permisos[0]").value("ROLES_LEER"))
                .andExpect(jsonPath("$.permisos[1]").value("USUARIOS_LEER"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains(token));
        // Los campos cambioPasswordRequerido y passwordVenceEn son estado, no secretos: se prohiben claves y hashes, no esas palabras.
        assertFalse(cuerpo.toLowerCase().contains("\"password\"") || cuerpo.toLowerCase().contains("passwordhash") || cuerpo.toLowerCase().contains("password_hash"));
        assertTrue(cuerpo.contains("\"cambioPasswordRequerido\":false") && cuerpo.contains("\"passwordVenceEn\":null"));
        assertFalse(cuerpo.contains("$2"));
    }

    @Test
    void perfilIndicaPrimerAccesoSoloEnElPrimerLoginCompletado() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String primero = token(u);
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(primero)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.primerAcceso").value(true));
        String segundo = token(u);
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(segundo)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.primerAcceso").value(false));
    }

    @Test
    void sinTokenOTokenInvalidoDa401EnJson() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer abc.def.ghi")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
    }

    @Test
    void tokenAlteradoEsRechazado() throws Exception {
        OrgPrueba org = crearOrg();
        String token = token(crearUsuario(org));
        String alterado = token.substring(0, token.length() - 3) + (token.endsWith("AAA") ? "BBB" : "AAA");
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(alterado))).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevocaLaSesionDeVerdad() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").header("Authorization", bearer(token))).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        Integer revocadas = jdbc.queryForObject(
                "SELECT count(*) FROM sesiones WHERE usuario_id = ? AND revocada_at IS NOT NULL", Integer.class, u.id());
        assertEquals(1, revocadas);
    }

    @Test
    void sesionExpiradaEnBdEsRechazadaAunqueElTokenSigaVigente() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        // Vencida hace 59 min segun la BD (antes: creada_at + 1 ms, por debajo de la resolucion ~15 ms del reloj de la JVM en Windows:
        // para la aplicacion aun no habia vencido y la prueba fallaba al azar; reproducido 54/200 el 2026-11-13).
        jdbc.update("UPDATE sesiones SET creada_at = creada_at - interval '1 hour', expira_at = creada_at - interval '59 minutes' WHERE usuario_id = ?", u.id());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
    }

    @Test
    void usuarioDesactivadoDespuesDelLoginPierdeAccesoDeInmediato() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        jdbc.update("UPDATE usuarios SET activo = false WHERE id = ?", u.id());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
    }

    @Test
    void organizacionDesactivadaDespuesDelLoginPierdeAccesoDeInmediato() throws Exception {
        OrgPrueba org = crearOrg();
        String token = token(crearUsuario(org));
        jdbc.update("UPDATE organizaciones SET activa = false WHERE id = ?", org.id());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
    }

    @Test
    void quintoFallo_pasaYSextoIntentoDa429ConRetryAfter() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        for (int i = 0; i < 5; i++) {
            login(u.dominio(), u.correo(), "mala-" + i, ip).andExpect(status().isUnauthorized());
        }
        login(u.dominio(), u.correo(), "mala-6", ip).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("DEMASIADOS_INTENTOS"))
                .andExpect(header().exists("Retry-After"));
        // Aunque la clave sea correcta, la cuenta sigue bloqueada durante la ventana.
        login(u.dominio(), u.correo(), u.password(), ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void cabeceraXForwardedForFalsaNoEvitaElLimite() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                    .header("X-Forwarded-For", "203.0.113." + i)
                    .with(r -> { r.setRemoteAddr(ip); return r; })
                    .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", "x" + i))))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", "198.51.100.77")
                .with(r -> { r.setRemoteAddr(ip); return r; })
                .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", "otra"))))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void loginsConcurrentesNoSuperanElMaximoDeIntentosPorCuenta() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        int total = 40;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(20);
        java.util.concurrent.CountDownLatch salida = new java.util.concurrent.CountDownLatch(1);
        List<java.util.concurrent.Future<Integer>> resultados = new java.util.ArrayList<>();
        for (int i = 0; i < total; i++) {
            final int n = i;
            resultados.add(pool.submit(() -> {
                salida.await();
                return login(u.dominio(), u.correo(), "mala-" + n, ip).andReturn().getResponse().getStatus();
            }));
        }
        salida.countDown();
        int c401 = 0, c429 = 0;
        for (var f : resultados) {
            int s = f.get();
            if (s == 401) c401++;
            else if (s == 429) c429++;
        }
        pool.shutdown();
        // Solo 5 llegaron a comprobar la clave (cupo reservado antes de BCrypt); el resto fue rechazado sin comprobarla.
        assertEquals(5, c401);
        assertEquals(total - 5, c429);
    }

    @Test
    void loginExitosoReiniciaElContadorDeLaCuenta() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        for (int i = 0; i < 4; i++) login(u.dominio(), u.correo(), "mala-" + i, ip).andExpect(status().isUnauthorized());
        login(u.dominio(), u.correo(), u.password(), ip).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) login(u.dominio(), u.correo(), "mala-" + i, ip).andExpect(status().isUnauthorized());
    }

    @Test
    void auditoriaRegistraLoginLogoutYFalloSinSecretos() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String ip = ipAleatoria();
        login(u.dominio(), u.correo(), "clave-equivocada-secreta", ip).andExpect(status().isUnauthorized());
        String token = JSON.readTree(login(u.dominio(), u.correo(), u.password(), ip).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(post("/api/auth/logout").header("Authorization", bearer(token))).andExpect(status().isNoContent());

        List<Map<String, Object>> eventos = jdbc.queryForList(
                "SELECT accion, actor_id, despues::text AS despues FROM eventos_auditoria WHERE organizacion_id = ? ORDER BY creado_at",
                org.id());
        List<Object> acciones = eventos.stream().map(e -> e.get("accion")).toList();
        assertEquals(List.of("LOGIN_FALLIDO", "LOGIN_EXITOSO", "LOGOUT"), acciones);
        assertTrue(eventos.get(0).get("despues").toString().contains("CLAVE_INCORRECTA"));
        for (Map<String, Object> e : eventos) {
            String texto = e.toString();
            assertFalse(texto.contains(token));
            assertFalse(texto.contains("clave-equivocada-secreta"));
            assertFalse(texto.contains(u.password()));
            assertNotNull(e.get("actor_id"));
        }
    }

    @Test
    void metodoInexistenteYJsonIlegibleNoFiltranDetalles() throws Exception {
        mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON).content("{no es json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
    }

    @Test
    void conLaPlataformaApagadaSusRutasNoExistenNiSiquieraConSesionDeOrganizacion() throws Exception {
        // Configuracion por defecto (incidesec.plataforma.habilitada=false, V6 no aplicada): 404, nunca 401/200; la UI lo muestra como "no habilitada".
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        String token = JSON.readTree(login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
        mvc.perform(get("/api/plataforma/auth/yo")).andExpect(status().isNotFound()).andExpect(header().string("Referrer-Policy", "no-referrer"));
        mvc.perform(get("/api/plataforma/organizaciones").header("Authorization", bearer(token))).andExpect(status().isNotFound());
        mvc.perform(post("/api/invitaciones/aceptar").header("Origin", "http://localhost:5173").header("X-Incidesec-Plataforma", "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"x\",\"password\":\"y\"}")).andExpect(status().isNotFound());
    }
}
