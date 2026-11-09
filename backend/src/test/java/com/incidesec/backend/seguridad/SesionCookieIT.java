package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.seguridad.SesionCookies;
import com.incidesec.backend.seguridad.servicio.TokenService;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * Flujo REAL de navegador con la sesion opaca en cookie HttpOnly: el modo laboratorio (Bearer / token en el cuerpo) esta APAGADO.
 * Solo Incidesec_test.
 */
@TestPropertySource(properties = "incidesec.sesion.bearer-habilitado=false")
class SesionCookieIT extends IntegracionBase {

    private static final String SID = "__Host-incidesec_sid";

    @Autowired SeguridadProperties props;

    /** Valores de cookie de una respuesta de login/rotacion. */
    private record Cookies(String sid, String xsrf) {
    }

    private String origen() {
        return props.cors().origins().get(0);
    }

    private String valorDe(MvcResult r, String nombre) {
        return r.getResponse().getHeaders("Set-Cookie").stream().filter(c -> c.startsWith(nombre + "="))
                .map(c -> c.substring(nombre.length() + 1, c.indexOf(';'))).findFirst().orElse(null);
    }

    private Cookies cookies(MvcResult r) {
        return new Cookies(valorDe(r, SID), valorDe(r, SesionCookies.COOKIE_CSRF));
    }

    private MvcResult loginCookie(UsuarioPrueba u) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).header("Origin", origen())
                .with(r -> { r.setRemoteAddr(ipAleatoria()); return r; })
                .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()))))
                .andExpect(status().isOk()).andReturn();
    }

    private Cookies sesion(UsuarioPrueba u) throws Exception {
        return cookies(loginCookie(u));
    }

    /** POST tal como lo haria el navegador: cookie de sesion, Origin propio y X-XSRF-TOKEN. */
    private MockHttpServletRequestBuilder navegador(MockHttpServletRequestBuilder b, Cookies c) {
        return b.cookie(new Cookie(SID, c.sid())).header("Origin", origen()).header(SesionCookies.CABECERA_CSRF, c.xsrf());
    }

    private MockHttpServletRequestBuilder soloCookie(MockHttpServletRequestBuilder b, Cookies c) {
        return b.cookie(new Cookie(SID, c.sid()));
    }

    private UsuarioPrueba usuario(OrgPrueba org, String... permisos) {
        return crearUsuario(org, crearRol(org, "R", permisos));
    }

    @Test
    void loginNoLlevaTokenEnElCuerpoYEmiteLaCookieHttpOnlyYLaXsrf() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        MvcResult r = loginCookie(u);
        String cuerpo = r.getResponse().getContentAsString();
        JsonNode n = JSON.readTree(cuerpo);
        assertTrue(n.path("accessToken").isNull() || n.path("accessToken").isMissingNode(), cuerpo);
        assertFalse(n.path("mfaRequerido").asBoolean());
        assertEquals(28800, n.get("expiresIn").asInt());
        Cookies c = cookies(r);
        assertNotNull(c.sid());
        assertEquals(43, c.sid().length());
        assertFalse(cuerpo.contains(c.sid()), "el token jamas va en el cuerpo");

        List<String> sc = r.getResponse().getHeaders("Set-Cookie");
        String sid = sc.stream().filter(x -> x.startsWith(SID + "=")).findFirst().orElseThrow();
        String xsrf = sc.stream().filter(x -> x.startsWith("XSRF-TOKEN=")).findFirst().orElseThrow();
        for (String x : List.of(sid, xsrf)) {
            assertTrue(x.contains("Secure") && x.contains("Path=/") && x.contains("SameSite=Strict") && x.contains("Max-Age=28800"), x);
            assertFalse(x.contains("Domain"), x);
        }
        assertTrue(sid.contains("HttpOnly"));
        assertFalse(xsrf.contains("HttpOnly"));
        // en BD solo existe el hash
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ? AND token_hash = ?", Integer.class,
                u.id(), TokenService.hash(c.sid())));
    }

    @Test
    void meFuncionaConSoloLaCookie() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies c = sesion(u);
        mvc.perform(soloCookie(get("/api/auth/me"), c)).andExpect(status().isOk())
                .andExpect(jsonPath("$.correo").value(u.correo())).andExpect(jsonPath("$.organizacionId").value(u.orgId().toString()));
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
    }

    @Test
    void postAutenticadoPorCookieSinCsrfOSinOrigenOConOrigenAjenoEs403() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies c = sesion(u);
        // sin X-XSRF-TOKEN
        mvc.perform(post("/api/auth/logout").cookie(new Cookie(SID, c.sid())).header("Origin", origen()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
        // X-XSRF-TOKEN de otra sesion
        Cookies otra = sesion(usuario(crearOrg()));
        mvc.perform(post("/api/auth/logout").cookie(new Cookie(SID, c.sid())).header("Origin", origen())
                .header(SesionCookies.CABECERA_CSRF, otra.xsrf())).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
        // sin Origin ni Referer
        mvc.perform(post("/api/auth/logout").cookie(new Cookie(SID, c.sid())).header(SesionCookies.CABECERA_CSRF, c.xsrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ORIGEN_NO_PERMITIDO"));
        // Origin ajeno
        mvc.perform(post("/api/auth/logout").cookie(new Cookie(SID, c.sid())).header("Origin", "https://evil.example")
                .header(SesionCookies.CABECERA_CSRF, c.xsrf())).andExpect(status().isForbidden());
        // Referer propio sustituye a Origin
        mvc.perform(post("/api/auth/password").cookie(new Cookie(SID, c.sid())).header("Referer", origen() + "/perfil")
                .header(SesionCookies.CABECERA_CSRF, c.xsrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        // todo lo anterior dejo la sesion intacta
        mvc.perform(soloCookie(get("/api/auth/me"), c)).andExpect(status().isOk());
    }

    @Test
    void loginYVerificacionMfaExigenOrigenPropio() throws Exception {
        UsuarioPrueba u = usuario(crearOrg());
        var cuerpo = JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ORIGEN_NO_PERMITIDO"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).header("Origin", "https://evil.example").content(cuerpo))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/mfa/verificar").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("desafioId", UUID.randomUUID().toString(), "codigo", "123456"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ORIGEN_NO_PERMITIDO"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ?", Integer.class, u.id()));
    }

    @Test
    void elBearerSeRechazaConLaPropiedadApagadaYElCuerpoNuncaLlevaToken() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies c = sesion(u);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + c.sid())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + c.sid())).andExpect(status().isUnauthorized());
        // la cabecera de laboratorio se ignora: sigue exigiendo Origin y nunca devuelve el token
        mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()))))
                .andExpect(status().isForbidden());
        MvcResult r = mvc.perform(post("/api/auth/login").header("X-Incidesec-Token-Mode", "body").header("Origin", origen())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()))))
                .andExpect(status().isOk()).andReturn();
        JsonNode n = JSON.readTree(r.getResponse().getContentAsString());
        assertTrue(n.path("accessToken").isNull() || n.path("accessToken").isMissingNode());
    }

    @Test
    void unJwtAntiguoOUnValorMalformadoComoCookieNoAutentica() throws Exception {
        String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIiwib3JnIjoiMiJ9.firmaFalsaDeUnJwtEmitidoAntesDeLaMigracion";
        for (String malo : List.of(jwt, "x", "", "a".repeat(43) + ".", "a".repeat(44), TokenService.generar())) {
            mvc.perform(get("/api/auth/me").cookie(new Cookie(SID, malo))).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jwt)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevocaEnBdBorraLasCookiesYLaCookieAnteriorYaNoSirve() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies c = sesion(u);
        MvcResult r = mvc.perform(navegador(post("/api/auth/logout"), c)).andExpect(status().isNoContent()).andReturn();
        List<String> sc = r.getResponse().getHeaders("Set-Cookie");
        assertEquals(2, sc.size());
        for (String x : sc) {
            assertTrue(x.contains("Max-Age=0") && x.contains("Path=/") && x.contains("SameSite=Strict") && x.contains("Secure"), x);
        }
        assertTrue(sc.stream().anyMatch(x -> x.startsWith(SID + "=;")));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ? AND revocada_at IS NOT NULL", Integer.class, u.id()));
        mvc.perform(soloCookie(get("/api/auth/me"), c)).andExpect(status().isUnauthorized());
    }

    @Test
    void elCambioDeContrasenaRotaElIdentificadorYElValorAnteriorDejaDeServir() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies vieja = sesion(u);
        Cookies otraSesion = sesion(u);
        String nueva = "Clave-" + UUID.randomUUID();
        MvcResult r = mvc.perform(navegador(post("/api/auth/password"), vieja).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("passwordActual", u.password(), "passwordNueva", nueva))))
                .andExpect(status().isNoContent()).andReturn();
        Cookies nuevaCk = cookies(r);
        assertNotNull(nuevaCk.sid());
        assertNotEquals(vieja.sid(), nuevaCk.sid());
        assertNotEquals(vieja.xsrf(), nuevaCk.xsrf());
        assertTrue(r.getResponse().getHeaders("Set-Cookie").stream().allMatch(x -> x.contains("SameSite=Strict")));
        // el valor anterior deja de servir de inmediato; el nuevo sigue siendo la MISMA sesion
        mvc.perform(soloCookie(get("/api/auth/me"), vieja)).andExpect(status().isUnauthorized());
        mvc.perform(soloCookie(get("/api/auth/me"), nuevaCk)).andExpect(status().isOk());
        // y el CSRF anterior tampoco vale con la cookie nueva
        mvc.perform(post("/api/auth/logout").cookie(new Cookie(SID, nuevaCk.sid())).header("Origin", origen())
                .header(SesionCookies.CABECERA_CSRF, vieja.xsrf())).andExpect(status().isForbidden());
        // las otras sesiones del usuario se revocan (comportamiento previo)
        mvc.perform(soloCookie(get("/api/auth/me"), otraSesion)).andExpect(status().isUnauthorized());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ? AND revocada_at IS NULL", Integer.class, u.id()));
    }

    @Test
    void sesionRevocadaOExpiradaOUsuarioDesactivadoSeRechazan() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies c = sesion(u);
        mvc.perform(soloCookie(get("/api/auth/me"), c)).andExpect(status().isOk());
        jdbc.update("UPDATE sesiones SET expira_at = creada_at + interval '1 millisecond' WHERE usuario_id = ?", u.id());
        mvc.perform(soloCookie(get("/api/auth/me"), c)).andExpect(status().isUnauthorized());

        Cookies c2 = sesion(u);
        jdbc.update("UPDATE sesiones SET revocada_at = now() WHERE usuario_id = ?", u.id());
        mvc.perform(soloCookie(get("/api/auth/me"), c2)).andExpect(status().isUnauthorized());

        Cookies c3 = sesion(u);
        mvc.perform(soloCookie(get("/api/auth/me"), c3)).andExpect(status().isOk());
        jdbc.update("UPDATE usuarios SET activo = false WHERE id = ?", u.id());
        mvc.perform(soloCookie(get("/api/auth/me"), c3)).andExpect(status().isUnauthorized());
    }

    @Test
    void unaCookieValidaNoOmiteElVencimientoDeLaContrasena() throws Exception {
        UsuarioPrueba u = usuario(crearOrg(), Permisos.INCIDENTES_LEER);
        Cookies c = sesion(u);
        mvc.perform(soloCookie(get("/api/incidentes"), c)).andExpect(status().isOk());
        jdbc.update("UPDATE usuarios SET cambio_password_obligatorio = true WHERE id = ?", u.id());
        mvc.perform(soloCookie(get("/api/incidentes"), c)).andExpect(status().isForbidden());
        JsonNode me = JSON.readTree(mvc.perform(soloCookie(get("/api/auth/me"), c)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertTrue(me.get("cambioPasswordRequerido").asBoolean());
        assertEquals(0, me.get("permisos").size());
    }

    @Test
    void laCookieDeUnaOrganizacionNoVeDatosDeOtra() throws Exception {
        OrgPrueba a = crearOrg(), b = crearOrg();
        UsuarioPrueba ua = usuario(a, Permisos.USUARIOS_LEER);
        UsuarioPrueba ub = usuario(b, Permisos.USUARIOS_LEER);
        Cookies c = sesion(ua);
        String lista = mvc.perform(soloCookie(get("/api/admin/usuarios"), c)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(lista.contains(ua.correo()));
        assertFalse(lista.contains(ub.correo()), "usuario de otra organizacion visible");
    }

    @Test
    void corsRechazaOrigenesAjenosYPermiteCredencialesSoloAlPropio() throws Exception {
        String pedidas = "content-type,x-xsrf-token";
        MvcResult ajeno = mvc.perform(options("/api/auth/login").header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", pedidas)).andReturn();
        assertEquals(403, ajeno.getResponse().getStatus());
        assertNull(ajeno.getResponse().getHeader("Access-Control-Allow-Origin"));
        assertNull(ajeno.getResponse().getHeader("Access-Control-Allow-Credentials"));

        MvcResult propio = mvc.perform(options("/api/auth/login").header("Origin", origen())
                .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", pedidas)).andReturn();
        assertEquals(200, propio.getResponse().getStatus());
        assertEquals(origen(), propio.getResponse().getHeader("Access-Control-Allow-Origin"));
        assertEquals("true", propio.getResponse().getHeader("Access-Control-Allow-Credentials"));
        String permitidas = propio.getResponse().getHeader("Access-Control-Allow-Headers").toLowerCase();
        assertTrue(permitidas.contains("x-xsrf-token") && permitidas.contains("content-type"), permitidas);

        // una peticion real con Origin ajeno tampoco recibe cabeceras CORS
        MvcResult real = mvc.perform(get("/api/auth/me").header("Origin", "https://evil.example")).andReturn();
        assertNull(real.getResponse().getHeader("Access-Control-Allow-Origin"));
    }
}
