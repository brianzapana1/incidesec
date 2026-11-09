package com.incidesec.backend.seguridad.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cookie;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Sesion;
import com.incidesec.backend.seguridad.servicio.ResultadoLogin;
import com.incidesec.backend.seguridad.servicio.TokenService;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

class SesionCookiesTest {

    static final List<String> LOCAL = List.of("http://localhost:5173");

    private static SeguridadProperties p(boolean secure, String nombre, boolean modoLocal, boolean bearer, List<String> origenes) {
        return PropsTest.props(new Sesion(1800, false, 30, 480, bearer, modoLocal, new Cookie(secure, nombre)), origenes);
    }

    private static MockEnvironment test() {
        MockEnvironment e = new MockEnvironment();
        e.setActiveProfiles("test");
        return e;
    }

    @Test
    void valoresPorDefectoSonSeguros() {
        assertEquals("__Host-incidesec_sid", SesionCookies.validar(p(true, null, false, false, List.of("https://a.example")), false));
        assertEquals("__Host-incidesec_sid", SesionCookies.validar(p(true, " ", false, false, LOCAL), false));
    }

    @Test
    void modoLocalUsaNombreSinPrefijoHost() {
        assertEquals("incidesec_sid", SesionCookies.validar(p(false, null, true, false, LOCAL), false));
    }

    @Test
    void secureFalseSinModoLocalImpideElArranque() {
        var e = assertThrows(IllegalStateException.class, () -> SesionCookies.validar(p(false, null, false, false, LOCAL), false));
        assertTrue(e.getMessage().contains("modo-local"));
    }

    @Test
    void modoLocalConOrigenesNoLocalesImpideElArranque() {
        assertThrows(IllegalStateException.class, () -> SesionCookies.validar(p(false, null, true, false, List.of("https://app.example")), false));
        assertThrows(IllegalStateException.class,
                () -> SesionCookies.validar(p(true, null, true, false, List.of("http://localhost:5173", "https://app.example")), false));
    }

    @Test
    void sinSecureNoPuedeLlevarElPrefijoHost() {
        assertThrows(IllegalStateException.class, () -> SesionCookies.validar(p(false, "__Host-x", true, false, LOCAL), false));
    }

    @Test
    void nombreInvalidoOTtlInvalidoImpidenElArranque() {
        assertThrows(IllegalStateException.class, () -> SesionCookies.validar(p(true, "a;b", false, false, LOCAL), false));
        var sesion = new Sesion(1800, false, 30, 0, false, false, new Cookie(true, null));
        assertThrows(IllegalStateException.class, () -> SesionCookies.validar(PropsTest.props(sesion, LOCAL), false));
    }

    @Test
    void conSecureElNombreDebeLlevarElPrefijoHost() {
        var e = assertThrows(IllegalStateException.class, () -> SesionCookies.validar(p(true, "incidesec_sid", false, false, LOCAL), false));
        assertTrue(e.getMessage().contains("__Host-"), e.getMessage());
        assertEquals("__Host-otra", SesionCookies.validar(p(true, "__Host-otra", false, false, LOCAL), false));
    }

    @Test
    void inactividadOTtlNoPositivosImpidenElArranque() {
        for (long v : new long[] { 0, -5 }) {
            var inactividad = new Sesion(v, false, 30, 480, false, false, new Cookie(true, null));
            var e1 = assertThrows(IllegalStateException.class, () -> SesionCookies.validar(PropsTest.props(inactividad, LOCAL), false));
            assertTrue(e1.getMessage().contains("inactividad-segundos"), e1.getMessage());
            var ttl = new Sesion(1800, false, 30, v, false, false, new Cookie(true, null));
            var e2 = assertThrows(IllegalStateException.class, () -> SesionCookies.validar(PropsTest.props(ttl, LOCAL), false));
            assertTrue(e2.getMessage().contains("ttl-minutos"), e2.getMessage());
        }
    }

    @Test
    void bearerSoloConElPerfilTest() {
        assertThrows(IllegalStateException.class, () -> SesionCookies.validar(p(true, null, false, true, LOCAL), false));
        assertEquals("__Host-incidesec_sid", SesionCookies.validar(p(true, null, false, true, LOCAL), true));
    }

    @Test
    void emiteCookieDeSesionHttpOnlyYXsrfLegibleConLosMismosAtributos() {
        var cookies = new SesionCookies(p(true, null, false, false, LOCAL), new MockEnvironment());
        var res = new MockHttpServletResponse();
        String token = TokenService.generar();
        cookies.emitir(res, token, 28800);
        List<String> sc = res.getHeaders("Set-Cookie");
        assertEquals(2, sc.size());
        String sesion = sc.get(0), xsrf = sc.get(1);
        assertTrue(sesion.startsWith("__Host-incidesec_sid=" + token + ";"), sesion);
        for (String c : sc) {
            assertTrue(c.contains("Secure") && c.contains("Path=/") && c.contains("SameSite=Strict") && c.contains("Max-Age=28800"), c);
            assertFalse(c.contains("Domain"), c);
        }
        assertTrue(sesion.contains("HttpOnly"));
        assertTrue(xsrf.startsWith("XSRF-TOKEN=" + ProteccionCsrf.token(token) + ";"), xsrf);
        assertFalse(xsrf.contains("HttpOnly"), "el frontend debe poder leer XSRF-TOKEN");
    }

    @Test
    void modoLocalEmiteSinSecureYBorrarUsaMaxAgeCero() {
        var cookies = new SesionCookies(p(false, null, true, false, LOCAL), new MockEnvironment());
        var res = new MockHttpServletResponse();
        cookies.emitir(res, TokenService.generar(), 60);
        assertTrue(res.getHeaders("Set-Cookie").get(0).startsWith("incidesec_sid="));
        assertFalse(res.getHeaders("Set-Cookie").get(0).contains("Secure"));
        var borrado = new MockHttpServletResponse();
        cookies.borrar(borrado);
        assertEquals(2, borrado.getHeaders("Set-Cookie").size());
        for (String c : borrado.getHeaders("Set-Cookie")) {
            assertTrue(c.contains("Max-Age=0") && c.contains("Path=/") && c.contains("SameSite=Strict"), c);
        }
    }

    @Test
    void leeLaCookieDeSesionPorNombreExacto() {
        var cookies = new SesionCookies(p(true, null, false, false, LOCAL), new MockEnvironment());
        var req = new MockHttpServletRequest();
        assertTrue(cookies.leer(req).isEmpty());
        req.setCookies(new jakarta.servlet.http.Cookie("incidesec_sid", "x"), new jakarta.servlet.http.Cookie("XSRF-TOKEN", "y"));
        assertTrue(cookies.leer(req).isEmpty(), "otro nombre no cuenta");
        req.setCookies(new jakarta.servlet.http.Cookie("otra", "z"), new jakarta.servlet.http.Cookie("__Host-incidesec_sid", "valor"));
        assertEquals("valor", cookies.leer(req).orElseThrow());
        req.setCookies(new jakarta.servlet.http.Cookie("__Host-incidesec_sid", ""));
        assertTrue(cookies.leer(req).isEmpty());
    }

    @Test
    void elTokenSoloEntraAlCuerpoEnModoLaboratorio() {
        var sinBearer = new SesionCookies(p(true, null, false, false, LOCAL), new MockEnvironment());
        var conBearer = new SesionCookies(p(true, null, false, true, LOCAL), test());
        var r = new ResultadoLogin(LoginResponse.completo(null, 100), "tok", 100);
        assertNull(sinBearer.responder(new MockHttpServletResponse(), r, "body").accessToken(), "propiedad apagada: nunca");
        assertNull(sinBearer.responder(new MockHttpServletResponse(), r, null).accessToken());
        assertNull(conBearer.responder(new MockHttpServletResponse(), r, null).accessToken(), "sin cabecera: nunca");
        assertNull(conBearer.responder(new MockHttpServletResponse(), r, "otro").accessToken());
        var res = new MockHttpServletResponse();
        assertEquals("tok", conBearer.responder(res, r, "body").accessToken());
        assertEquals(2, res.getHeaders("Set-Cookie").size(), "la cookie se emite tambien en modo laboratorio");
    }

    @Test
    void sinSesionEmitidaNoSePoneNingunaCookie() {
        var cookies = new SesionCookies(p(true, null, false, false, LOCAL), new MockEnvironment());
        var res = new MockHttpServletResponse();
        var mfa = ResultadoLogin.sinSesion(LoginResponse.requiereMfa(UUID.randomUUID(), "TOTP"));
        assertTrue(cookies.responder(res, mfa, "body").mfaRequerido());
        assertTrue(res.getHeaders("Set-Cookie").isEmpty());
    }
}
