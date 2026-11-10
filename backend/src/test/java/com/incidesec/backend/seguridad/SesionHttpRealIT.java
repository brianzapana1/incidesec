package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Sesion por cookie sobre HTTP REAL (Tomcat en puerto aleatorio + java.net.http, SIN cookie manager automatico): comprueba los
 * encabezados que de verdad salen por el cable. NO es una prueba de navegador: no valida el comportamiento de SameSite/Secure del
 * navegador ni la interfaz. Solo Incidesec_test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "incidesec.sesion.bearer-habilitado=false")
class SesionHttpRealIT extends IntegracionBase {

    @LocalServerPort int puerto;
    @Autowired SeguridadProperties props;

    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private HttpResponse<String> enviar(String metodo, String ruta, String cuerpo, String... cabeceras) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta))
                .method(metodo, cuerpo == null ? BodyPublishers.noBody() : BodyPublishers.ofString(cuerpo));
        if (cuerpo != null) b.header("Content-Type", "application/json");
        for (int i = 0; i < cabeceras.length; i += 2) b.header(cabeceras[i], cabeceras[i + 1]);
        return http.send(b.build(), BodyHandlers.ofString());
    }

    private static String cookie(HttpResponse<String> r, String nombre) {
        return r.headers().allValues("Set-Cookie").stream().filter(c -> c.startsWith(nombre + "=")).findFirst().orElse(null);
    }

    private static String valor(String setCookie) {
        return setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
    }

    @Test
    void loginEmiteCookiesConAtributosRealesYLaSesionFuncionaSoloConCsrfYOrigen() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "R", Permisos.INCIDENTES_LEER));
        String origen = props.cors().origins().get(0);
        String login = JSON.writeValueAsString(Map.of("dominio", u.dominio(), "correo", u.correo(), "password", u.password()));

        HttpResponse<String> r = enviar("POST", "/api/auth/login", login, "Origin", origen);
        assertEquals(200, r.statusCode());
        assertFalse(r.body().contains("\"accessToken\":\"") , "el token no viaja en el cuerpo");
        String sid = cookie(r, "__Host-incidesec_sid");
        String xsrf = cookie(r, "XSRF-TOKEN");
        assertNotNull(sid);
        assertNotNull(xsrf);
        assertTrue(sid.contains("HttpOnly") && sid.contains("Secure") && sid.contains("SameSite=Strict") && sid.contains("Path=/"), sid);
        assertFalse(sid.toLowerCase().contains("domain="), "__Host- prohibe Domain");
        assertFalse(xsrf.contains("HttpOnly"), "la XSRF la lee el frontend");
        assertTrue(xsrf.contains("Secure") && xsrf.contains("SameSite=Strict"), xsrf);
        String ck = "__Host-incidesec_sid=" + valor(sid);

        // Restauracion de sesion (GET) con solo la cookie
        assertEquals(200, enviar("GET", "/api/auth/me", null, "Cookie", ck).statusCode());
        // Sin cookie: 401
        assertEquals(401, enviar("GET", "/api/auth/me", null).statusCode());
        // POST sin X-XSRF-TOKEN, con Origin correcto
        HttpResponse<String> sinCsrf = enviar("POST", "/api/auth/logout", null, "Cookie", ck, "Origin", origen);
        assertEquals(403, sinCsrf.statusCode());
        assertTrue(sinCsrf.body().contains("CSRF_INVALIDO"));
        // POST con CSRF correcto pero Origin ajeno
        HttpResponse<String> otroOrigen = enviar("POST", "/api/auth/logout", null, "Cookie", ck, "Origin", "https://evil.example",
                "X-XSRF-TOKEN", valor(xsrf));
        assertEquals(403, otroOrigen.statusCode());
        // El rechazo puede venir del filtro CORS ("Invalid CORS request") o del filtro de Origen; ambos son 403 y no ejecutan la accion.
        // Login desde Origin ajeno: rechazado
        HttpResponse<String> loginAjeno = enviar("POST", "/api/auth/login", login, "Origin", "https://evil.example");
        assertEquals(403, loginAjeno.statusCode());
        assertTrue(loginAjeno.headers().allValues("Set-Cookie").isEmpty(), "un login rechazado no emite cookies");
        // Tras los rechazos la accion no se ejecuto: la sesion sigue viva
        assertEquals(200, enviar("GET", "/api/auth/me", null, "Cookie", ck).statusCode());
        // Logout correcto y la cookie queda inutilizable
        HttpResponse<String> out = enviar("POST", "/api/auth/logout", null, "Cookie", ck, "Origin", origen, "X-XSRF-TOKEN", valor(xsrf));
        assertEquals(204, out.statusCode());
        List<String> expiradas = out.headers().allValues("Set-Cookie");
        assertTrue(expiradas.stream().anyMatch(c -> c.startsWith("__Host-incidesec_sid=") && c.contains("Max-Age=0")), expiradas.toString());
        assertEquals(401, enviar("GET", "/api/auth/me", null, "Cookie", ck).statusCode());
    }

    @Test
    void corsConCredencialesSoloParaOrigenesPermitidos() throws Exception {
        String origen = props.cors().origins().get(0);
        HttpResponse<String> ok = enviar("OPTIONS", "/api/auth/me", null, "Origin", origen, "Access-Control-Request-Method", "GET");
        assertEquals(origen, ok.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
        assertEquals("true", ok.headers().firstValue("Access-Control-Allow-Credentials").orElse(null));
        HttpResponse<String> ajeno = enviar("OPTIONS", "/api/auth/me", null, "Origin", "https://evil.example", "Access-Control-Request-Method", "GET");
        assertTrue(ajeno.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
    }
}
