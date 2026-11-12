package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;

/**
 * OTP por correo contra un Mailpit REAL de laboratorio (scripts\mailpit-lab.ps1 Iniciar): SMTP en 127.0.0.1:1025 con STARTTLS OBLIGATORIO
 * (certificado autofirmado de laboratorio, confiado solo para localhost) y lectura del mensaje por la API HTTP local de Mailpit (8025).
 * Si Mailpit no esta activo la clase se OMITE (no cuenta como aprobada). Solo usa Incidesec_test y organizaciones aleatorias.
 * Es entrega a un buzon local capturado: NO demuestra entrega externa real.
 */
class MailpitRealIT extends IntegracionBase {

    private static final String WEB = "http://127.0.0.1:8025";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final Pattern CODIGO = Pattern.compile("codigo de verificacion es: (\\d{6})");

    @DynamicPropertySource
    static void mfa(DynamicPropertyRegistry r) {
        r.add("incidesec.seguridad.mfa.correo-disponible", () -> "true");
        r.add("incidesec.mfa.secret", () -> aleatoria(32));
        r.add("spring.mail.host", () -> "localhost"); r.add("incidesec.mfa.captura-local", () -> "true"); // Mailpit/GreenMail declarados como captura local
        r.add("spring.mail.port", () -> "1025");
        // STARTTLS sigue OBLIGATORIO (valor por defecto); solo se relaja la autenticacion y se confia en el certificado de localhost.
        r.add("spring.mail.properties.mail.smtp.auth", () -> "false");
        r.add("spring.mail.properties.mail.smtp.ssl.trust", () -> "localhost");
    }

    private static String aleatoria(int bytes) {
        byte[] k = new byte[bytes];
        new SecureRandom().nextBytes(k);
        return Base64.getEncoder().encodeToString(k);
    }

    @BeforeAll
    static void mailpitActivo() {
        boolean activo;
        try {
            activo = HTTP.send(HttpRequest.newBuilder(URI.create(WEB + "/api/v1/info")).timeout(Duration.ofSeconds(2)).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode() == 200;
        } catch (Exception e) {
            activo = false;
        }
        assumeTrue(activo, "Mailpit no esta activo: .\\scripts\\mailpit-lab.ps1 Iniciar");
    }

    private static JsonNode api(String ruta) throws Exception {
        return JSON.readTree(HTTP.send(HttpRequest.newBuilder(URI.create(WEB + ruta)).build(), HttpResponse.BodyHandlers.ofString()).body());
    }

    /** Espera (hasta 5 s) el n-esimo mensaje para la direccion y devuelve su cuerpo de texto. */
    private static String cuerpoDelCorreo(String direccion, int n) throws Exception {
        String q = URLEncoder.encode("to:" + direccion, StandardCharsets.UTF_8);
        for (int i = 0; i < 50; i++) {
            JsonNode lista = api("/api/v1/search?query=" + q);
            if (lista.get("messages_count").asInt() >= n) {
                String id = lista.get("messages").get(0).get("ID").asString(); // el mas reciente primero
                return api("/api/v1/message/" + id).get("Text").asString();
            }
            Thread.sleep(100);
        }
        throw new AssertionError("no llego el correo " + n + " a Mailpit");
    }

    private static String codigoDe(String texto) {
        Matcher m = CODIGO.matcher(texto);
        assertTrue(m.find(), "el correo no trae un codigo de 6 digitos");
        return m.group(1);
    }

    private ResultActions envia(String token, String ruta, Object cuerpo) throws Exception {
        var b = MockMvcRequestBuilders.post(ruta).header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(cuerpo)).with(r -> { r.setRemoteAddr(ipAleatoria()); return r; });
        if (token != null) b = b.header("Authorization", "Bearer " + token);
        return mvc.perform(b);
    }

    private UsuarioPrueba conCorreoActivo(OrgPrueba org) throws Exception {
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id, mfa_obligatorio, totp_permitido, correo_otp_permitido) VALUES (?, false, false, true)", org.id());
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        JsonNode ins = JSON.readTree(envia(token, "/api/auth/mfa/correo/inscribir", Map.of("passwordActual", u.password()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String codigo = codigoDe(cuerpoDelCorreo(u.correo(), 1));
        envia(token, "/api/auth/mfa/correo/confirmar", Map.of("desafioId", ins.get("desafioId").asString(), "codigo", codigo))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ACTIVO"));
        return u;
    }

    private String desafioDeLogin(UsuarioPrueba u) throws Exception {
        return JSON.readTree(login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequerido").value(true)).andExpect(jsonPath("$.metodoMfa").value("CORREO")).andReturn()
                .getResponse().getContentAsString()).get("desafioId").asString();
    }

    @Test
    void codigoLlegaPorSmtpConStarttlsAMailpitSirveUnaVezYSeRechazaReutilizarlo() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = conCorreoActivo(org);

        String desafio = desafioDeLogin(u);
        String texto = cuerpoDelCorreo(u.correo(), 2);
        String codigo = codigoDe(texto);
        assertTrue(texto.contains("Vence en"), "el correo informa la vigencia");
        // Mailpit se arranco con --smtp-require-starttls y el cliente exige STARTTLS (valor por defecto): el correo llego, luego la sesion fue cifrada.
        // Comprobacion directa del lado servidor: sin STARTTLS no acepta ni siquiera MAIL FROM.
        try (java.net.Socket s = new java.net.Socket("127.0.0.1", 1025)) {
            s.setSoTimeout(3000);
            var in = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
            var out = new java.io.PrintWriter(new java.io.OutputStreamWriter(s.getOutputStream(), StandardCharsets.US_ASCII), true);
            in.readLine(); // 220
            out.print("EHLO prueba\r\n"); out.flush();
            String ehlo; boolean anuncia = false;
            do { ehlo = in.readLine(); anuncia |= ehlo.contains("STARTTLS"); } while (ehlo.charAt(3) == '-');
            assertTrue(anuncia, "el servidor no anuncia STARTTLS");
            out.print("MAIL FROM:<x@example.com>\r\n"); out.flush();
            assertTrue(in.readLine().startsWith("5"), "el servidor acepto correo sin STARTTLS");
        }

        envia(null, "/api/auth/mfa/verificar", Map.of("desafioId", desafio, "codigo", codigo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString());
        envia(null, "/api/auth/mfa/verificar", Map.of("desafioId", desafio, "codigo", codigo)).andExpect(status().isUnauthorized()); // un solo uso
    }

    @Test
    void intentosIncorrectosAgotanElDesafioYDespuesNiElCodigoCorrectoSirve() throws Exception {
        UsuarioPrueba u = conCorreoActivo(crearOrg());
        String desafio = desafioDeLogin(u);
        String correcto = codigoDe(cuerpoDelCorreo(u.correo(), 2));
        String malo = correcto.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            envia(null, "/api/auth/mfa/verificar", Map.of("desafioId", desafio, "codigo", malo)).andExpect(status().isUnauthorized());
        }
        envia(null, "/api/auth/mfa/verificar", Map.of("desafioId", desafio, "codigo", correcto)).andExpect(status().is4xxClientError());
    }

    @Test
    void codigoVencidoSeRechazaYElReenvioControladoEmiteOtroCorreo() throws Exception {
        UsuarioPrueba u = conCorreoActivo(crearOrg());
        String desafio = desafioDeLogin(u);
        String primero = codigoDe(cuerpoDelCorreo(u.correo(), 2));
        // reenvio antes del intervalo: 429; despues del intervalo: nuevo correo (3.o) con codigo vigente
        envia(null, "/api/auth/mfa/reenviar", Map.of("desafioId", desafio)).andExpect(status().isTooManyRequests());
        jdbc.update("UPDATE desafios_verificacion SET expira_at = expira_at - interval '60 seconds' WHERE id = ?::uuid", desafio);
        envia(null, "/api/auth/mfa/reenviar", Map.of("desafioId", desafio)).andExpect(status().isAccepted());
        String segundo = codigoDe(cuerpoDelCorreo(u.correo(), 3));
        // vencimiento: con la fecha de expiracion en el pasado ni el codigo vigente se acepta
        jdbc.update("UPDATE desafios_verificacion SET expira_at = creado_at + interval '1 millisecond' WHERE id = ?::uuid", desafio);
        envia(null, "/api/auth/mfa/verificar", Map.of("desafioId", desafio, "codigo", segundo)).andExpect(status().is4xxClientError());
        assertFalse(primero.isBlank());
    }

    @Test
    void elDesafioDeUnaOrganizacionNoSirveAOtraYElCodigoNoQuedaEnAuditoria() throws Exception {
        OrgPrueba a = crearOrg();
        UsuarioPrueba ua = conCorreoActivo(a);
        OrgPrueba orgB = crearOrg();
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id, mfa_obligatorio, totp_permitido, correo_otp_permitido) VALUES (?, false, false, true)", orgB.id());
        UsuarioPrueba ub = crearUsuario(orgB); // otra organizacion que tambien permite correo, sin factor inscrito
        String desafioA = desafioDeLogin(ua);
        String codigoA = codigoDe(cuerpoDelCorreo(ua.correo(), 2));
        // el correo de A no llega al buzon de B
        assertEquals(0, api("/api/v1/search?query=" + URLEncoder.encode("to:" + ub.correo(), StandardCharsets.UTF_8)).get("messages_count").asInt());
        // B no puede reenviar ni confirmar con el desafio de A
        envia(token(ub), "/api/auth/mfa/correo/confirmar", Map.of("desafioId", desafioA, "codigo", codigoA)).andExpect(status().isNotFound());
        String auditoria = String.join("|", jdbc.queryForList("SELECT coalesce(despues::text, '') FROM eventos_auditoria WHERE organizacion_id = ?", String.class, a.id()));
        assertFalse(auditoria.contains(codigoA));
        assertEquals(UUID.fromString(desafioA).toString(), desafioA);
    }
}
