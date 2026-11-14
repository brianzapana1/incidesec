package com.incidesec.backend.plataforma;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.plataforma.servicio.PlataformaService;
import com.incidesec.backend.plataforma.web.PlataformaSesionFilter;

import jakarta.servlet.http.Cookie;

/** Filtro de la sesion de plataforma (CSRF por Origin + cabecera propia) y URL publica de los enlaces (nunca de la cabecera Host). */
class PlataformaUnitariasTest {

    private final PlataformaService servicio = mock(PlataformaService.class);
    private final PlataformaSesionFilter filtro = new PlataformaSesionFilter(servicio, List.of("https://demo.incidesec.invalid"), true);

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse ejecutar(MockHttpServletRequest req) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        filtro.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void postSinOrigenOSinCabeceraPropiaSeRechazaAntesDeTocarLaSesion() throws Exception {
        var sinOrigen = new MockHttpServletRequest("POST", "/api/plataforma/organizaciones");
        sinOrigen.addHeader(PlataformaSesionFilter.CABECERA, "1");
        assertEquals(403, ejecutar(sinOrigen).getStatus());
        var sinCabecera = new MockHttpServletRequest("POST", "/api/invitaciones/aceptar");
        sinCabecera.addHeader("Origin", "https://demo.incidesec.invalid");
        var r = ejecutar(sinCabecera);
        assertEquals(403, r.getStatus());
        assertTrue(r.getContentAsString().contains("CSRF_INVALIDO"));
        var ajeno = new MockHttpServletRequest("POST", "/api/plataforma/auth/login");
        ajeno.addHeader("Origin", "https://atacante.example");
        ajeno.addHeader(PlataformaSesionFilter.CABECERA, "1");
        assertEquals(403, ejecutar(ajeno).getStatus());
        verify(servicio, never()).sesion(any());
    }

    @Test
    void cookieValidaAutenticaSoloComoPlataformaYNoAplicaFueraDeSusRutas() throws Exception {
        Admin a = new Admin(UUID.randomUUID(), "op@incidesec.invalid", "Op", "h", "s", true, "ACTIVO", 1, java.time.Instant.now());
        when(servicio.sesion("tok")).thenReturn(Optional.of(a));
        var req = new MockHttpServletRequest("GET", "/api/plataforma/organizaciones");
        req.setCookies(new Cookie("__Host-incidesec_plat", "tok"));
        MockFilterChain cadena = new MockFilterChain();
        filtro.doFilter(req, new MockHttpServletResponse(), cadena);
        assertEquals(PlataformaSesionFilter.AUTORIDAD, SecurityContextHolder.getContext().getAuthentication().getAuthorities().iterator().next().getAuthority());
        SecurityContextHolder.clearContext();
        var incidentes = new MockHttpServletRequest("GET", "/api/incidentes");
        incidentes.setCookies(new Cookie("__Host-incidesec_plat", "tok"));
        filtro.doFilter(incidentes, new MockHttpServletResponse(), new MockFilterChain());
        assertNull(SecurityContextHolder.getContext().getAuthentication(), "la sesion de plataforma no existe en rutas de organizacion");
        assertTrue(filtro.cookie("tok", 60).toString().contains("HttpOnly") && filtro.cookie("tok", 60).toString().contains("SameSite=Strict")
                && filtro.cookie("tok", 60).toString().contains("Secure"));
    }

    @Test
    void laUrlPublicaEsUnOrigenHttpsConfiguradoNoLaCabeceraHost() {
        assertEquals("https://incidesec.example.bo", PlataformaConfig.validarUrl("https://incidesec.example.bo", false));
        assertEquals("http://localhost:5173", PlataformaConfig.validarUrl("http://localhost:5173", true));
        for (String mala : new String[] { "http://incidesec.example.bo", "http://localhost:5173", "https://x.bo/ruta", "https://x.bo?a=1", "", "javascript:alert(1)", "https://usuario:clave@x.bo" }) {
            assertThrows(IllegalStateException.class, () -> PlataformaConfig.validarUrl(mala, false), mala);
        }
    }
}
