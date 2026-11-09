package com.incidesec.backend.seguridad.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cookie;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Sesion;
import com.incidesec.backend.seguridad.servicio.TokenService;

/** Logica del filtro sin contexto Spring: Origin, CSRF, exencion de laboratorio y autenticacion por cookie. */
class SesionCookieFilterTest {

    static final String ORIGEN = "http://localhost:5173";

    SesionAutenticador aut = mock(SesionAutenticador.class);
    String token = TokenService.generar();

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private SesionCookieFilter filtro(boolean bearer) {
        var props = PropsTest.props(new Sesion(1800, false, 30, 480, bearer, false, new Cookie(true, null)), List.of(ORIGEN));
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test");
        return new SesionCookieFilter(aut, new SesionCookies(props, env), props);
    }

    private MockHttpServletRequest req(String metodo, String ruta) {
        var r = new MockHttpServletRequest(metodo, ruta);
        r.setRequestURI(ruta);
        return r;
    }

    private MockHttpServletRequest conCookie(MockHttpServletRequest r) {
        r.setCookies(new jakarta.servlet.http.Cookie("__Host-incidesec_sid", token));
        return r;
    }

    private MockHttpServletResponse ejecutar(SesionCookieFilter f, MockHttpServletRequest r, MockFilterChain cadena) throws Exception {
        var res = new MockHttpServletResponse();
        f.doFilter(r, res, cadena);
        return res;
    }

    @Test
    void postConCookieSinOriginEsOrigenNoPermitido() throws Exception {
        var cadena = new MockFilterChain();
        var res = ejecutar(filtro(false), conCookie(req("POST", "/api/incidentes")), cadena);
        assertEquals(403, res.getStatus());
        assertTrue(res.getContentAsString().contains("\"ORIGEN_NO_PERMITIDO\""));
        assertNull(cadena.getRequest(), "la cadena no debe continuar");
    }

    @Test
    void postConOriginAjenoEsOrigenNoPermitido() throws Exception {
        var r = conCookie(req("POST", "/api/incidentes"));
        r.addHeader("Origin", "https://evil.example");
        assertEquals(403, ejecutar(filtro(false), r, new MockFilterChain()).getStatus());
    }

    @Test
    void postConOriginValidoSinCsrfEsCsrfInvalido() throws Exception {
        var r = conCookie(req("POST", "/api/incidentes"));
        r.addHeader("Origin", ORIGEN);
        var res = ejecutar(filtro(false), r, new MockFilterChain());
        assertEquals(403, res.getStatus());
        assertTrue(res.getContentAsString().contains("\"CSRF_INVALIDO\""));
        verify(aut, never()).autenticar(any());
    }

    @Test
    void csrfDeOtraSesionEsInvalido() throws Exception {
        var r = conCookie(req("DELETE", "/api/incidentes/1"));
        r.addHeader("Origin", ORIGEN);
        r.addHeader("X-XSRF-TOKEN", ProteccionCsrf.token(TokenService.generar()));
        assertTrue(ejecutar(filtro(false), r, new MockFilterChain()).getContentAsString().contains("CSRF_INVALIDO"));
    }

    @Test
    void postConOriginYCsrfValidosAutenticaPorCookie() throws Exception {
        var auth = mock(SesionAuthentication.class);
        when(aut.autenticar(token)).thenReturn(Optional.of(auth));
        var r = conCookie(req("POST", "/api/incidentes"));
        r.addHeader("Origin", ORIGEN);
        r.addHeader("X-XSRF-TOKEN", ProteccionCsrf.token(token));
        var cadena = new MockFilterChain();
        var res = ejecutar(filtro(false), r, cadena);
        assertEquals(200, res.getStatus());
        assertEquals(Boolean.TRUE, r.getAttribute(SesionCookies.ATTR_VIA_COOKIE));
    }

    @Test
    void refererValidoSustituyeAOrigin() throws Exception {
        var r = conCookie(req("POST", "/api/incidentes"));
        r.addHeader("Referer", ORIGEN + "/app");
        r.addHeader("X-XSRF-TOKEN", ProteccionCsrf.token(token));
        assertEquals(200, ejecutar(filtro(false), r, new MockFilterChain()).getStatus());
    }

    @Test
    void getNoExigeOriginNiCsrfPeroSiAutentica() throws Exception {
        when(aut.autenticar(token)).thenReturn(Optional.of(mock(SesionAuthentication.class)));
        var r = conCookie(req("GET", "/api/auth/me"));
        assertEquals(200, ejecutar(filtro(false), r, new MockFilterChain()).getStatus());
        verify(aut).autenticar(token);
    }

    @Test
    void loginPublicoExigeOriginPeroNoCsrfNiAutentica() throws Exception {
        var sinOrigin = req("POST", "/api/auth/login");
        var res = ejecutar(filtro(false), sinOrigin, new MockFilterChain());
        assertEquals(403, res.getStatus());
        assertTrue(res.getContentAsString().contains("ORIGEN_NO_PERMITIDO"));
        var conOrigin = req("POST", "/api/auth/login");
        conOrigin.addHeader("Origin", ORIGEN);
        assertEquals(200, ejecutar(filtro(false), conOrigin, new MockFilterChain()).getStatus());
        var mfa = req("POST", "/api/auth/mfa/verificar");
        assertEquals(403, ejecutar(filtro(false), mfa, new MockFilterChain()).getStatus());
        verify(aut, never()).autenticar(any());
    }

    @Test
    void sinCookieNiBearerElPostPasaAlPuntoDeEntrada401() throws Exception {
        var cadena = new MockFilterChain();
        assertEquals(200, ejecutar(filtro(false), req("POST", "/api/incidentes"), cadena).getStatus());
        assertEquals(null, SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void conBearerApagadoLaCabeceraAuthorizationSeIgnora() throws Exception {
        var r = req("POST", "/api/incidentes");
        r.addHeader("Authorization", "Bearer " + token);
        assertEquals(200, ejecutar(filtro(false), r, new MockFilterChain()).getStatus());
        verify(aut, never()).autenticar(any());
    }

    @Test
    void conBearerHabilitadoQuedaExentoYSeAutenticaSinMarcarCookie() throws Exception {
        when(aut.autenticar(token)).thenReturn(Optional.of(mock(SesionAuthentication.class)));
        var r = req("POST", "/api/incidentes");
        r.addHeader("Authorization", "Bearer " + token);
        assertEquals(200, ejecutar(filtro(true), r, new MockFilterChain()).getStatus());
        verify(aut).autenticar(token);
        assertEquals(Boolean.FALSE, r.getAttribute(SesionCookies.ATTR_VIA_COOKIE));
    }

    @Test
    void elLoginDeLaboratorioConCabeceraDeModoQuedaExentoSoloSiEstaHabilitado() throws Exception {
        var r = req("POST", "/api/auth/login");
        r.addHeader(SesionCookies.CABECERA_MODO, "body");
        assertEquals(200, ejecutar(filtro(true), r, new MockFilterChain()).getStatus());
        var r2 = req("POST", "/api/auth/login");
        r2.addHeader(SesionCookies.CABECERA_MODO, "body");
        assertEquals(403, ejecutar(filtro(false), r2, new MockFilterChain()).getStatus());
    }

    @Test
    void unJwtAntiguoEnLaCookieNoAutentica() throws Exception {
        var r = req("GET", "/api/auth/me");
        r.setCookies(new jakarta.servlet.http.Cookie("__Host-incidesec_sid", "aaa.bbb.ccc"));
        assertEquals(200, ejecutar(filtro(false), r, new MockFilterChain()).getStatus());
        verify(aut, never()).autenticar(any());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
