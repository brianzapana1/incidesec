package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.incidesec.backend.seguridad.mfa.Base32;
import com.incidesec.backend.seguridad.mfa.Desafio;
import com.incidesec.backend.seguridad.mfa.DesafioRepositorio;
import com.incidesec.backend.seguridad.mfa.FactorMfaRepositorio;
import com.incidesec.backend.seguridad.mfa.MfaCripto;
import com.incidesec.backend.seguridad.mfa.Totp;

import jakarta.mail.internet.MimeMessage;
import tools.jackson.databind.JsonNode;

/**
 * Segundo factor FUNCIONAL sobre el esquema V36 real (solo Incidesec_test): TOTP y OTP por correo disponibles, claves
 * aleatorias por ejecucion y un servidor SMTP de laboratorio EN PROCESO (GreenMail, entrega real por SMTP a un buzon de
 * laboratorio; NO prueba un SMTP de produccion). Los codigos TOTP se calculan en la prueba a partir del secreto de la
 * inscripcion; los pasos se fijan en valores absolutos para que el resultado no dependa de cuando cae el cambio de paso.
 */
class MfaFuncionalIT extends IntegracionBase {

    private static final GreenMail SMTP = new GreenMail(ServerSetupTest.SMTP.dynamicPort());

    static {
        SMTP.start();
    }

    @DynamicPropertySource
    static void mfa(DynamicPropertyRegistry r) {
        r.add("incidesec.seguridad.mfa.totp-disponible", () -> "true");
        r.add("incidesec.seguridad.mfa.correo-disponible", () -> "true");
        r.add("incidesec.mfa.secret", () -> aleatoria(32));
        r.add("incidesec.mfa.totp-key", () -> aleatoria(32));
        r.add("spring.mail.host", () -> "localhost"); r.add("incidesec.mfa.captura-local", () -> "true"); // Mailpit/GreenMail declarados como captura local
        r.add("spring.mail.port", () -> String.valueOf(SMTP.getSmtp().getPort()));
        // GreenMail es SMTP de laboratorio sin TLS ni autenticacion: solo aqui se relajan los requisitos de produccion
        r.add("spring.mail.properties.mail.smtp.starttls.required", () -> "false");
        r.add("spring.mail.properties.mail.smtp.starttls.enable", () -> "false");
        r.add("spring.mail.properties.mail.smtp.auth", () -> "false");
    }

    private static String aleatoria(int bytes) {
        byte[] k = new byte[bytes];
        new SecureRandom().nextBytes(k);
        return Base64.getEncoder().encodeToString(k);
    }

    @Autowired DesafioRepositorio desafios;
    @Autowired FactorMfaRepositorio factores;
    @Autowired MfaCripto cripto;
    @Autowired org.springframework.transaction.PlatformTransactionManager tm;

    @BeforeEach
    void limpiarBuzon() throws Exception {
        SMTP.purgeEmailFromAllMailboxes();
    }

    // ------------------------------------------------------------------ ayudas

    private ResultActions envia(String token, String ruta, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = MockMvcRequestBuilders.post(ruta).header("X-Incidesec-Token-Mode", "body").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(cuerpo)).with(r -> { r.setRemoteAddr(ipAleatoria()); return r; });
        if (token != null) b = b.header("Authorization", "Bearer " + token);
        return mvc.perform(b);
    }

    private static JsonNode json(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private void politica(OrgPrueba org, boolean obligatorio, boolean totp, boolean correo) {
        jdbc.update("INSERT INTO politicas_autenticacion (organizacion_id, mfa_obligatorio, totp_permitido, correo_otp_permitido) VALUES (?, ?, ?, ?)",
                org.id(), obligatorio, totp, correo);
    }

    private static long pasoAhora() {
        return Totp.paso(Instant.now());
    }

    private static String codigo(byte[] secreto, long paso) {
        return Totp.generar(secreto, paso);
    }

    /** Un codigo de 6 digitos que NO es valido en ninguno de los pasos de la ventana. */
    private static String incorrecto(byte[] secreto) {
        long p = pasoAhora();
        Set<String> validos = new HashSet<>();
        for (long d = -3; d <= 3; d++) validos.add(codigo(secreto, p + d));
        for (int i = 0; ; i++) {
            String c = String.format("%06d", i);
            if (!validos.contains(c)) return c;
        }
    }

    /** TOTP activo: secreto, factor, codigos de recuperacion y el paso con el que se confirmo (queda como ultimo uso). */
    private record Totp3(UUID factorId, byte[] secreto, List<String> recuperacion, long pasoConfirmacion) {
    }

    private Totp3 activarTotp(UsuarioPrueba u, String token) throws Exception {
        JsonNode i = json(envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isOk()));
        byte[] secreto = Base32.decodificar(i.get("secreto").asString());
        UUID factor = UUID.fromString(i.get("factorId").asString());
        long paso = pasoAhora();
        JsonNode c = json(envia(token, "/api/auth/mfa/totp/confirmar", Map.of("factorId", factor.toString(), "codigo", codigo(secreto, paso)))
                .andExpect(status().isOk()));
        return new Totp3(factor, secreto, lista(c.get("codigosRecuperacion")), paso);
    }

    private JsonNode loginMfa(UsuarioPrueba u, String metodo) throws Exception {
        ResultActions r = login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequerido").value(true)).andExpect(jsonPath("$.metodoMfa").value(metodo))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(header().doesNotExist("Set-Cookie")); // antes del segundo factor no existe cookie de sesion
        return json(r);
    }

    private ResultActions verificar(String desafioId, String codigo) throws Exception {
        return envia(null, "/api/auth/mfa/verificar", Map.of("desafioId", desafioId, "codigo", codigo));
    }

    private int sesiones(UUID usuario) {
        return jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ?", Integer.class, usuario);
    }

    private int auditoria(UUID org, String accion) {
        return jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ?", Integer.class, org, accion);
    }

    private String estadoFactor(UUID factor) {
        return jdbc.queryForObject("SELECT estado FROM factores_mfa WHERE id = ?", String.class, factor);
    }

    private UsuarioPrueba usuario(OrgPrueba org, String rol, String... permisos) {
        return crearUsuario(org, crearRol(org, rol, permisos));
    }

    // ------------------------------------------------------------------ TOTP

    @Test
    void inscripcionYConfirmacionTotpCompletaConSecretoCifradoYCodigosDeRecuperacion() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, true);
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);

        envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", "no-es-la-clave-1")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM factores_mfa WHERE usuario_id = ?", Integer.class, u.id()));

        JsonNode ins = json(envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isOk()));
        String secretoB32 = ins.get("secreto").asString();
        UUID factor = UUID.fromString(ins.get("factorId").asString());
        assertTrue(secretoB32.matches("[A-Z2-7]{32}"));
        assertTrue(ins.get("otpauthUri").asString().startsWith("otpauth://totp/IncideSec:"));
        assertTrue(ins.get("otpauthUri").asString().contains("secret=" + secretoB32 + "&issuer=IncideSec&digits=6&period=30"));

        // El secreto NO esta en claro en BD: BYTEA = nonce(12) + cifrado(20) + tag(16), version de clave v1
        Map<String, Object> fila = jdbc.queryForMap("SELECT estado, secreto_cifrado, clave_cifrado_version, confirmado_at FROM factores_mfa WHERE id = ?", factor);
        byte[] guardado = (byte[]) fila.get("secreto_cifrado");
        assertEquals("PENDIENTE", fila.get("estado"));
        assertTrue(((String) fila.get("clave_cifrado_version")).matches("v1:[0-9a-f]{12}")); // huella no reversible de la clave AES: detecta cambios de clave entre arranques
        assertEquals(48, guardado.length);
        assertFalse(new String(guardado, StandardCharsets.ISO_8859_1).contains(secretoB32));
        assertNull(fila.get("confirmado_at"));

        // Un factor PENDIENTE no cuenta como MFA activo: el login sigue directo
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequerido").value(false));

        byte[] secreto = Base32.decodificar(secretoB32);
        envia(token, "/api/auth/mfa/totp/confirmar", Map.of("factorId", factor.toString(), "codigo", incorrecto(secreto))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("MFA_CODIGO_INCORRECTO"));
        assertEquals("PENDIENTE", estadoFactor(factor));

        JsonNode conf = json(envia(token, "/api/auth/mfa/totp/confirmar", Map.of("factorId", factor.toString(), "codigo", codigo(secreto, pasoAhora())))
                .andExpect(status().isOk()));
        List<String> codigos = lista(conf.get("codigosRecuperacion"));
        assertEquals(10, codigos.size());
        assertEquals(10, new HashSet<>(codigos).size());
        codigos.forEach(c -> assertTrue(c.matches("[A-Z2-7]{5}-[A-Z2-7]{5}"), c));

        Map<String, Object> activo = jdbc.queryForMap("SELECT estado, confirmado_at, ultimo_uso_at FROM factores_mfa WHERE id = ?", factor);
        assertEquals("ACTIVO", activo.get("estado"));
        assertNotNull(activo.get("confirmado_at"));
        assertNotNull(activo.get("ultimo_uso_at"));
        List<String> hashes = jdbc.queryForList("SELECT codigo_hash FROM codigos_recuperacion_mfa WHERE factor_id = ?", String.class, factor);
        assertEquals(10, hashes.size());
        hashes.forEach(h -> assertTrue(h.matches("[0-9a-f]{64}")));
        codigos.forEach(c -> assertFalse(hashes.contains(c.replace("-", ""))));

        // Estado propio sin secretos
        String estado = mvc.perform(get("/api/auth/mfa/factores").header("Authorization", "Bearer " + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.factores.length()").value(1)).andExpect(jsonPath("$.factores[0].tipo").value("TOTP"))
                .andExpect(jsonPath("$.factores[0].estado").value("ACTIVO")).andExpect(jsonPath("$.codigosRecuperacionDisponibles").value(10))
                .andReturn().getResponse().getContentAsString();
        assertFalse(estado.contains(secretoB32));

        // Auditoria sin secretos, codigos, URI ni hashes
        assertEquals(1, auditoria(org.id(), "MFA_FACTOR_INSCRITO"));
        assertEquals(1, auditoria(org.id(), "MFA_FACTOR_CONFIRMADO"));
        String todo = String.join("|", jdbc.queryForList("SELECT coalesce(despues::text, '') FROM eventos_auditoria WHERE organizacion_id = ?", String.class, org.id()));
        assertFalse(todo.contains(secretoB32));
        assertFalse(todo.contains("otpauth"));
        codigos.forEach(c -> assertFalse(todo.contains(c)));
        hashes.forEach(h -> assertFalse(todo.contains(h)));
    }

    @Test
    void confirmarConUnSecretoPendienteIlegibleDaUnErrorControladoSinDetalles() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, true);
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        JsonNode ins = json(envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isOk()));
        UUID factor = UUID.fromString(ins.get("factorId").asString());
        // simula un cambio de clave AES: el secreto guardado ya no se puede descifrar con la clave vigente
        byte[] basura = new byte[48];
        new java.security.SecureRandom().nextBytes(basura);
        jdbc.update("UPDATE factores_mfa SET secreto_cifrado = ? WHERE id = ?", basura, factor);
        String cuerpo = envia(token, "/api/auth/mfa/totp/confirmar", Map.of("factorId", factor.toString(), "codigo", "123456")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("MFA_FACTOR_ILEGIBLE")).andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains("AES") || cuerpo.contains("GCM") || cuerpo.contains("Exception"), cuerpo);
        assertEquals("PENDIENTE", estadoFactor(factor)); // el factor no se activa
    }

    @Test
    void loginConTotpNoEmiteSesionAntesYSiDespuesYElMismoCodigoNoSeReutiliza() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        Totp3 t = activarTotp(u, token(u));
        int antes = sesiones(u.id());

        JsonNode l = loginMfa(u, "TOTP");
        String desafio = l.get("desafioId").asString();
        assertEquals(antes, sesiones(u.id()), "ninguna sesion antes de completar el segundo factor");
        Map<String, Object> d = jdbc.queryForMap("SELECT finalidad, factor_id, codigo_hash FROM desafios_verificacion WHERE id = ?::uuid", desafio);
        assertEquals("MFA_LOGIN", d.get("finalidad"));
        assertEquals(t.factorId(), d.get("factor_id"));

        // El codigo ya aceptado al confirmar (mismo paso) no sirve para iniciar sesion
        verificar(desafio, codigo(t.secreto(), t.pasoConfirmacion())).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("MFA_INVALIDO"));
        assertEquals(antes, sesiones(u.id()));

        // Un paso posterior (dentro de la ventana) si
        String valido = codigo(t.secreto(), t.pasoConfirmacion() + 1);
        String tokenMfa = json(verificar(desafio, valido).andExpect(status().isOk()).andExpect(header().exists("Set-Cookie")).andExpect(jsonPath("$.mfaRequerido").value(false))).get("accessToken").asString();
        assertEquals(antes + 1, sesiones(u.id()));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenMfa)).andExpect(status().isOk());
        assertNotNull(jdbc.queryForObject("SELECT consumido_at FROM desafios_verificacion WHERE id = ?::uuid", java.sql.Timestamp.class, desafio));
        assertEquals(1, auditoria(org.id(), "MFA_VERIFICADO"));

        // El desafio es de un solo uso y el mismo codigo no vale en un desafio nuevo
        verificar(desafio, valido).andExpect(status().isUnauthorized());
        String desafio2 = loginMfa(u, "TOTP").get("desafioId").asString();
        verificar(desafio2, valido).andExpect(status().isUnauthorized());
        assertEquals(antes + 1, sesiones(u.id()));
        // Un desafio nuevo invalida el anterior
        String desafio3 = loginMfa(u, "TOTP").get("desafioId").asString();
        assertNotNull(jdbc.queryForObject("SELECT invalidado_at FROM desafios_verificacion WHERE id = ?::uuid", java.sql.Timestamp.class, desafio2));
        assertNotEquals(desafio2, desafio3);
    }

    @Test
    void dosPeticionesConcurrentesConElMismoCodigoSoloUnaGana() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        Totp3 t = activarTotp(u, token(u));
        Instant ahora = Instant.now();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            UUID id = UUID.randomUUID();
            desafios.crear(new Desafio(id, org.id(), u.id(), t.factorId(), Desafio.MFA_LOGIN, cripto.relleno(), ahora, ahora.plus(Duration.ofMinutes(10)),
                    0, 5, 0, 3, null, null));
            ids.add(id);
        }
        String valido = codigo(t.secreto(), t.pasoConfirmacion() + 1);
        CountDownLatch salida = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> r = new ArrayList<>();
            for (UUID id : ids) {
                r.add(pool.submit(() -> {
                    salida.await();
                    return verificar(id.toString(), valido).andReturn().getResponse().getStatus();
                }));
            }
            salida.countDown();
            List<Integer> estados = new ArrayList<>();
            for (Future<Integer> f : r) estados.add(f.get());
            assertEquals(1, estados.stream().filter(e -> e == 200).count(), estados.toString());
            assertEquals(1, estados.stream().filter(e -> e == 401).count(), estados.toString());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void intentosLimitadosPorDesafio() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        Totp3 t = activarTotp(u, token(u));
        String desafio = loginMfa(u, "TOTP").get("desafioId").asString();
        int antes = sesiones(u.id());
        for (int i = 0; i < 5; i++) {
            verificar(desafio, incorrecto(t.secreto())).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("MFA_INVALIDO"));
        }
        assertEquals(5, jdbc.queryForObject("SELECT intentos FROM desafios_verificacion WHERE id = ?::uuid", Integer.class, desafio));
        // Agotados los intentos, ni el codigo correcto abre
        verificar(desafio, codigo(t.secreto(), t.pasoConfirmacion() + 1)).andExpect(status().isUnauthorized());
        assertEquals(antes, sesiones(u.id()));
        assertTrue(auditoria(org.id(), "MFA_FALLIDO") >= 5);
        // Un desafio desconocido da el MISMO error
        verificar(UUID.randomUUID().toString(), "123456").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("MFA_INVALIDO"));
    }

    @Test
    void desafioVencidoSeRechazaAunConCodigoCorrecto() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        Totp3 t = activarTotp(u, token(u));
        int antes = sesiones(u.id());
        String desafio = loginMfa(u, "TOTP").get("desafioId").asString();
        jdbc.update("UPDATE desafios_verificacion SET expira_at = creado_at + interval '1 millisecond' WHERE id = ?::uuid", desafio);
        verificar(desafio, codigo(t.secreto(), t.pasoConfirmacion() + 1)).andExpect(status().isUnauthorized());
        assertEquals(antes, sesiones(u.id()));
    }

    @Test
    void codigoDeRecuperacionEsDeUnSoloUsoYSeAceptaEnMinusculasSinGuion() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        Totp3 t = activarTotp(u, token(u));
        String r1 = t.recuperacion().get(0), r2 = t.recuperacion().get(1);

        String d1 = loginMfa(u, "TOTP").get("desafioId").asString();
        verificar(d1, r1.replace("-", "").toLowerCase()).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isString());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE factor_id = ? AND usado_at IS NOT NULL", Integer.class, t.factorId()));
        assertEquals(1, auditoria(org.id(), "MFA_RECUPERACION_USADA"));

        String d2 = loginMfa(u, "TOTP").get("desafioId").asString();
        verificar(d2, r1).andExpect(status().isUnauthorized());
        verificar(d2, r2).andExpect(status().isOk());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE factor_id = ? AND usado_at IS NOT NULL", Integer.class, t.factorId()));
        // Un codigo con formato valido pero inventado: mismo error
        String d3 = loginMfa(u, "TOTP").get("desafioId").asString();
        verificar(d3, "AAAAA-BBBBB").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("MFA_INVALIDO"));
    }

    @Test
    void contrasenaCambiadaTrasCrearElDesafioLoInvalida() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        Totp3 t = activarTotp(u, token(u));
        int antes = sesiones(u.id());
        String desafio = loginMfa(u, "TOTP").get("desafioId").asString();
        jdbc.update("UPDATE usuarios SET password_cambiada_at = clock_timestamp() + interval '1 second' WHERE id = ?", u.id());
        verificar(desafio, codigo(t.secreto(), t.pasoConfirmacion() + 1)).andExpect(status().isUnauthorized());
        assertEquals(antes, sesiones(u.id()));
        assertNotNull(jdbc.queryForObject("SELECT invalidado_at FROM desafios_verificacion WHERE id = ?::uuid", java.sql.Timestamp.class, desafio));
    }

    // ------------------------------------------------------------------ politica y sesion restringida

    @Test
    void mfaObligatorioSinFactorEmiteSesionRestringidaQueSoloPermiteInscribir() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, true, true, false);
        UsuarioPrueba u = usuario(org, "LECTOR", Permisos.INCIDENTES_LEER);
        // Sin factor usable: se emite una sesion RESTRINGIDA (no hay desafio) ...
        String token = token(u);
        JsonNode me = json(mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk()));
        assertTrue(me.get("mfaInscripcionRequerida").asBoolean());
        assertEquals(0, me.get("permisos").size());
        // ... que no sirve para ninguna otra ruta
        mvc.perform(get("/api/incidentes").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/usuarios").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        envia(token, "/api/auth/mfa/codigos-recuperacion/regenerar", Map.of("passwordActual", u.password(), "codigo", "123456")).andExpect(status().isForbidden());
        envia(token, "/api/auth/mfa/factores/" + UUID.randomUUID() + "/revocar", Map.of("passwordActual", u.password())).andExpect(status().isForbidden());
        // ... salvo estado e inscripcion
        mvc.perform(get("/api/auth/mfa/factores").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        Totp3 t = activarTotp(u, token);
        // Con el factor activo la MISMA sesion deja de estar restringida
        JsonNode me2 = json(mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk()));
        assertFalse(me2.get("mfaInscripcionRequerida").asBoolean());
        mvc.perform(get("/api/incidentes").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        // y el siguiente login ya exige el segundo factor
        loginMfa(u, "TOTP");
        // El ultimo factor usable no se puede revocar mientras la politica lo exija
        envia(token, "/api/auth/mfa/factores/" + t.factorId() + "/revocar", Map.of("passwordActual", u.password(), "codigo", t.recuperacion().get(0)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("ULTIMO_FACTOR_OBLIGATORIO"));
        assertEquals("ACTIVO", estadoFactor(t.factorId()));
    }

    @Test
    void laPoliticaDecideQueMetodosSePermiten() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, false, true); // solo correo
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("METODO_MFA_NO_PERMITIDO"));
        OrgPrueba sinPolitica = crearOrg(); // politica por defecto: nada permitido
        UsuarioPrueba v = crearUsuario(sinPolitica);
        envia(token(v), "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", v.password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("METODO_MFA_NO_PERMITIDO"));
    }

    @Test
    void inscribirDeNuevoReemplazaElPendienteYConUnFactorActivoNoSePermite() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        UUID f1 = UUID.fromString(json(envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isOk())).get("factorId").asString());
        JsonNode i2 = json(envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isOk()));
        UUID f2 = UUID.fromString(i2.get("factorId").asString());
        assertEquals("REVOCADO", estadoFactor(f1));
        assertEquals("PENDIENTE", estadoFactor(f2));
        envia(token, "/api/auth/mfa/totp/confirmar", Map.of("factorId", f1.toString(), "codigo", "123456")).andExpect(status().isNotFound());
        envia(token, "/api/auth/mfa/totp/confirmar", Map.of("factorId", f2.toString(), "codigo", codigo(Base32.decodificar(i2.get("secreto").asString()), pasoAhora())))
                .andExpect(status().isOk());
        envia(token, "/api/auth/mfa/totp/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("FACTOR_YA_ACTIVO"));
        assertEquals("ACTIVO", estadoFactor(f2));
    }

    // ------------------------------------------------------------------ gestion

    @Test
    void regenerarCodigosYRevocarExigenReautenticacionYSegundoFactor() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);
        Totp3 t = activarTotp(u, token);
        String ruta = "/api/auth/mfa/codigos-recuperacion/regenerar";

        envia(token, ruta, Map.of("passwordActual", "no-es-la-clave-1", "codigo", t.recuperacion().get(0))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        envia(token, ruta, Map.of("passwordActual", u.password(), "codigo", incorrecto(t.secreto()))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SEGUNDO_FACTOR_INVALIDO"));
        // con un codigo TOTP de un paso posterior
        List<String> nuevos = lista(json(envia(token, ruta, Map.of("passwordActual", u.password(), "codigo", codigo(t.secreto(), t.pasoConfirmacion() + 1)))
                .andExpect(status().isOk())).get("codigosRecuperacion"));
        assertEquals(10, nuevos.size());
        assertTrue(nuevos.stream().noneMatch(t.recuperacion()::contains));
        assertEquals(10, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE factor_id = ? AND revocado_at IS NULL AND usado_at IS NULL", Integer.class, t.factorId()));
        assertEquals(10, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE factor_id = ? AND revocado_at IS NOT NULL", Integer.class, t.factorId()));
        assertEquals(1, auditoria(org.id(), "MFA_RECUPERACION_REGENERADA"));
        // Los codigos anteriores ya no sirven para iniciar sesion; los nuevos si
        String d1 = loginMfa(u, "TOTP").get("desafioId").asString();
        verificar(d1, t.recuperacion().get(2)).andExpect(status().isUnauthorized());
        verificar(d1, nuevos.get(0)).andExpect(status().isOk());

        // Revocar: reautenticacion + segundo factor (aqui un codigo de recuperacion)
        String rev = "/api/auth/mfa/factores/" + t.factorId() + "/revocar";
        envia(token, rev, Map.of("passwordActual", "no-es-la-clave-1", "codigo", nuevos.get(1))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        envia(token, rev, Map.of("passwordActual", u.password())).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("SEGUNDO_FACTOR_INVALIDO"));
        assertEquals("ACTIVO", estadoFactor(t.factorId()));
        envia(token, rev, Map.of("passwordActual", u.password(), "codigo", nuevos.get(1))).andExpect(status().isNoContent());
        assertEquals("REVOCADO", estadoFactor(t.factorId()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE factor_id = ? AND revocado_at IS NULL AND usado_at IS NULL", Integer.class, t.factorId()));
        assertEquals(1, auditoria(org.id(), "MFA_FACTOR_REVOCADO"));
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequerido").value(false));
    }

    @Test
    void unUsuarioSoloVeYOperaSusFactoresYOtraOrganizacionDa404() throws Exception {
        OrgPrueba orgA = crearOrg(), orgB = crearOrg();
        politica(orgA, false, true, false);
        politica(orgB, false, true, false);
        UsuarioPrueba a = crearUsuario(orgA), a2 = crearUsuario(orgA), b = crearUsuario(orgB);
        Totp3 ta = activarTotp(a, token(a));
        String tokenA2 = token(a2), tokenB = token(b);
        for (String ajeno : new String[] { tokenA2, tokenB }) {
            UsuarioPrueba yo = ajeno == tokenA2 ? a2 : b;
            envia(ajeno, "/api/auth/mfa/factores/" + ta.factorId() + "/revocar", Map.of("passwordActual", yo.password(), "codigo", ta.recuperacion().get(0)))
                    .andExpect(status().isNotFound());
            envia(ajeno, "/api/auth/mfa/totp/confirmar", Map.of("factorId", ta.factorId().toString(), "codigo", "123456")).andExpect(status().isNotFound());
            mvc.perform(get("/api/auth/mfa/factores").header("Authorization", "Bearer " + ajeno)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.factores.length()").value(0));
        }
        assertEquals("ACTIVO", estadoFactor(ta.factorId()));
    }

    @Test
    void restablecimientoPorAdministradorRevocaFactoresCodigosYSesionesConSusProtecciones() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        String[] operador = { Permisos.USUARIOS_EDITAR, Permisos.SEGURIDAD_CONFIGURAR };
        UsuarioPrueba op = usuario(org, "OPER", operador);
        UsuarioPrueba objetivo = usuario(org, "OBJ");
        String tokenObjetivo = token(objetivo);
        Totp3 t = activarTotp(objetivo, tokenObjetivo);
        String ruta = "/api/admin/usuarios/" + objetivo.id() + "/restablecer-mfa";
        String tokenOp = token(op);

        envia(tokenOp, ruta, Map.of("passwordActual", "no-es-la-clave-1")).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        assertEquals("ACTIVO", estadoFactor(t.factorId()));
        envia(tokenObjetivo, ruta, Map.of("passwordActual", objetivo.password())).andExpect(status().isForbidden()); // sin permisos
        envia(tokenOp, ruta, Map.of("passwordActual", op.password())).andExpect(status().isNoContent());

        assertEquals("REVOCADO", estadoFactor(t.factorId()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE factor_id = ? AND revocado_at IS NULL", Integer.class, t.factorId()));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenObjetivo)).andExpect(status().isUnauthorized());
        assertEquals(1, auditoria(org.id(), "MFA_RESTABLECIDO_POR_ADMIN"));
        login(objetivo.dominio(), objetivo.correo(), objetivo.password(), ipAleatoria()).andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequerido").value(false));
        String auditoriaTexto = String.join("|", jdbc.queryForList("SELECT coalesce(despues::text, '') FROM eventos_auditoria WHERE organizacion_id = ?", String.class, org.id()));
        t.recuperacion().forEach(c -> assertFalse(auditoriaTexto.contains(c)));

        // Protecciones: a uno mismo, a administradores, techo de permisos y otra organizacion
        envia(tokenOp, "/api/admin/usuarios/" + op.id() + "/restablecer-mfa", Map.of("passwordActual", op.password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("AUTO_OPERACION"));
        UsuarioPrueba admin = crearUsuario(org, crearRol(org, "ADMIN", operador));
        envia(tokenOp, "/api/admin/usuarios/" + admin.id() + "/restablecer-mfa", Map.of("passwordActual", op.password())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        UsuarioPrueba conMas = usuario(org, "MAS", Permisos.INCIDENTES_LEER);
        envia(tokenOp, "/api/admin/usuarios/" + conMas.id() + "/restablecer-mfa", Map.of("passwordActual", op.password())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ELEVACION_NO_PERMITIDA"));
        UsuarioPrueba ajeno = crearUsuario(crearOrg());
        envia(tokenOp, "/api/admin/usuarios/" + ajeno.id() + "/restablecer-mfa", Map.of("passwordActual", op.password())).andExpect(status().isNotFound());
        envia(tokenOp, "/api/admin/usuarios/" + UUID.randomUUID() + "/restablecer-mfa", Map.of("passwordActual", op.password())).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ correo

    private String codigoDelCorreo(String destinatario, int esperadosEnElBuzon) throws Exception {
        assertTrue(SMTP.waitForIncomingEmail(5000, esperadosEnElBuzon), "no llego el correo al buzon de laboratorio");
        MimeMessage ultimo = null;
        for (MimeMessage m : SMTP.getReceivedMessages()) {
            if (m.getAllRecipients()[0].toString().equals(destinatario)) ultimo = m;
        }
        assertNotNull(ultimo, "ningun correo para " + destinatario);
        Matcher mt = Pattern.compile("\\b(\\d{6})\\b").matcher(GreenMailUtil.getBody(ultimo));
        assertTrue(mt.find());
        return mt.group(1);
    }

    @Test
    void otpPorCorreoSeInscribeLlegaAlBuzonYSirveParaElLogin() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, false, true);
        UsuarioPrueba u = crearUsuario(org);
        String token = token(u);

        envia(token, "/api/auth/mfa/correo/inscribir", Map.of("passwordActual", "no-es-la-clave-1")).andExpect(status().isForbidden());
        assertEquals(0, SMTP.getReceivedMessages().length);
        JsonNode ins = json(envia(token, "/api/auth/mfa/correo/inscribir", Map.of("passwordActual", u.password())).andExpect(status().isOk()));
        UUID factor = UUID.fromString(ins.get("factorId").asString());
        String desafioAlta = ins.get("desafioId").asString();
        String codigoAlta = codigoDelCorreo(u.correo(), 1);
        assertEquals("PENDIENTE", estadoFactor(factor));
        assertNull(jdbc.queryForObject("SELECT secreto_cifrado FROM factores_mfa WHERE id = ?", byte[].class, factor));
        String hash = jdbc.queryForObject("SELECT codigo_hash FROM desafios_verificacion WHERE id = ?::uuid", String.class, desafioAlta);
        assertFalse(hash.contains(codigoAlta));
        assertEquals("MFA_ALTA", jdbc.queryForObject("SELECT finalidad FROM desafios_verificacion WHERE id = ?::uuid", String.class, desafioAlta));

        // El codigo de OTRO usuario/desafio no confirma; el correcto si
        UsuarioPrueba otro = crearUsuario(org);
        envia(token(otro), "/api/auth/mfa/correo/confirmar", Map.of("desafioId", desafioAlta, "codigo", codigoAlta)).andExpect(status().isNotFound());
        String malo = codigoAlta.equals("000000") ? "111111" : "000000";
        envia(token, "/api/auth/mfa/correo/confirmar", Map.of("desafioId", desafioAlta, "codigo", malo)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("MFA_CODIGO_INCORRECTO"));
        envia(token, "/api/auth/mfa/correo/confirmar", Map.of("desafioId", desafioAlta, "codigo", codigoAlta)).andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("CORREO")).andExpect(jsonPath("$.estado").value("ACTIVO"));
        envia(token, "/api/auth/mfa/correo/confirmar", Map.of("desafioId", desafioAlta, "codigo", codigoAlta)).andExpect(status().isBadRequest()); // un solo uso

        // Login: desafio por correo, sin token; el codigo llega al buzon
        int antes = sesiones(u.id());
        JsonNode l = loginMfa(u, "CORREO");
        String desafio = l.get("desafioId").asString();
        String codigoLogin = codigoDelCorreo(u.correo(), 2);
        assertEquals(antes, sesiones(u.id()));
        // El formato de un codigo de recuperacion no vale para un factor de correo
        verificar(desafio, "AAAAA-BBBBB").andExpect(status().isUnauthorized());
        String malo2 = codigoLogin.equals("000000") ? "111111" : "000000";
        verificar(desafio, malo2).andExpect(status().isUnauthorized());

        // Reenvio acotado: antes del intervalo 429; tras el intervalo se sustituye el codigo (no se reinician los intentos)
        envia(null, "/api/auth/mfa/reenviar", Map.of("desafioId", desafio)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("REENVIO_NO_PERMITIDO"));
        jdbc.update("UPDATE desafios_verificacion SET expira_at = expira_at - interval '60 seconds' WHERE id = ?::uuid", desafio);
        envia(null, "/api/auth/mfa/reenviar", Map.of("desafioId", desafio)).andExpect(status().isAccepted());
        String codigoNuevo = codigoDelCorreo(u.correo(), 3);
        assertNotEquals(hash, jdbc.queryForObject("SELECT codigo_hash FROM desafios_verificacion WHERE id = ?::uuid", String.class, desafio));
        for (int i = 2; i <= 3; i++) {
            jdbc.update("UPDATE desafios_verificacion SET expira_at = expira_at - interval '60 seconds' WHERE id = ?::uuid", desafio);
            envia(null, "/api/auth/mfa/reenviar", Map.of("desafioId", desafio)).andExpect(status().isAccepted());
        }
        jdbc.update("UPDATE desafios_verificacion SET expira_at = expira_at - interval '60 seconds' WHERE id = ?::uuid", desafio);
        envia(null, "/api/auth/mfa/reenviar", Map.of("desafioId", desafio)).andExpect(status().isTooManyRequests()); // maximo de reenvios (3)
        assertEquals(3, jdbc.queryForObject("SELECT reenvios FROM desafios_verificacion WHERE id = ?::uuid", Integer.class, desafio));
        String codigoFinal = codigoDelCorreo(u.correo(), 5);

        // El codigo anterior ya no vale; el vigente si, y solo una vez
        if (!codigoFinal.equals(codigoNuevo) && !codigoFinal.equals(codigoLogin)) verificar(desafio, codigoLogin).andExpect(status().isUnauthorized());
        verificar(desafio, codigoFinal).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isString());
        verificar(desafio, codigoFinal).andExpect(status().isUnauthorized());
        assertEquals(antes + 1, sesiones(u.id()));
        // Ni el codigo ni el hash llegaron a la auditoria
        String auditoriaTexto = String.join("|", jdbc.queryForList("SELECT coalesce(despues::text, '') FROM eventos_auditoria WHERE organizacion_id = ?", String.class, org.id()));
        assertFalse(auditoriaTexto.contains(codigoAlta));
        assertFalse(auditoriaTexto.contains(codigoFinal));
    }

    // ------------------------------------------------------------------ repositorio sobre el esquema real

    @Test
    void repositorioDeDesafiosFuncionaSobreV36() {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        UUID factor = UUID.randomUUID();
        Instant ahora = Instant.now();
        factores.crearPendiente(factor, org.id(), u.id(), "CORREO", null, ahora);
        assertTrue(factores.activar(org.id(), u.id(), factor, ahora));
        assertFalse(factores.activar(org.id(), u.id(), factor, ahora), "ya no esta pendiente");

        UUID id = UUID.randomUUID();
        Duration vig = Duration.ofMinutes(10);
        desafios.crear(new Desafio(id, org.id(), u.id(), factor, Desafio.MFA_LOGIN, "h1", ahora, ahora.plus(vig), 0, 3, 0, 2, null, null));
        Desafio d = desafios.buscar(id).orElseThrow();
        assertEquals("MFA_LOGIN", d.finalidad());
        assertEquals(factor, d.factorId());
        assertEquals(3, d.maxIntentos());
        assertEquals(2, d.maxReenvios());
        assertTrue(d.activo(ahora));

        // intentos: nunca pasan de max_intentos
        assertEquals(1, desafios.registrarIntento(id, ahora));
        assertEquals(2, desafios.registrarIntento(id, ahora));
        assertEquals(3, desafios.registrarIntento(id, ahora));
        assertEquals(-1, desafios.registrarIntento(id, ahora));

        // reenvio: el ultimo envio se deriva de expira_at - vigencia
        assertFalse(desafios.reemplazarCodigo(id, "h2", ahora.plus(vig), ahora, ahora.minusSeconds(30), vig), "envio demasiado reciente");
        for (int i = 1; i <= 2; i++) {
            jdbc.update("UPDATE desafios_verificacion SET expira_at = expira_at - interval '60 seconds' WHERE id = ?", id);
            assertTrue(desafios.reemplazarCodigo(id, "h" + (i + 1), ahora.plus(vig), ahora, ahora.minusSeconds(30), vig));
        }
        jdbc.update("UPDATE desafios_verificacion SET expira_at = expira_at - interval '60 seconds' WHERE id = ?", id);
        assertFalse(desafios.reemplazarCodigo(id, "h9", ahora.plus(vig), ahora, ahora.minusSeconds(30), vig), "maximo de reenvios");
        assertEquals("h3", desafios.buscar(id).orElseThrow().codigoHash());
        assertEquals(3, desafios.buscar(id).orElseThrow().intentos(), "los reenvios no reinician los intentos");

        // consumir: una sola vez
        assertTrue(desafios.consumir(id, ahora));
        assertFalse(desafios.consumir(id, ahora));
        assertFalse(desafios.reemplazarCodigo(id, "h9", ahora.plus(vig), ahora, ahora.minusSeconds(30), vig));

        // invalidar por finalidad y vencidos no se revive
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        desafios.crear(new Desafio(a, org.id(), u.id(), factor, Desafio.MFA_LOGIN, "h", ahora, ahora.plus(vig), 0, 5, 0, 3, null, null));
        desafios.crear(new Desafio(b, org.id(), u.id(), factor, Desafio.MFA_ALTA, "h", ahora, ahora.plus(vig), 0, 5, 0, 3, null, null));
        desafios.invalidarPendientes(org.id(), u.id(), Desafio.MFA_LOGIN, ahora);
        assertNotNull(desafios.buscar(a).orElseThrow().invalidadoAt());
        assertNull(desafios.buscar(b).orElseThrow().invalidadoAt());
        jdbc.update("UPDATE desafios_verificacion SET expira_at = creado_at + interval '1 millisecond' WHERE id = ?", b);
        assertFalse(desafios.consumir(b, ahora.plusSeconds(1)));
        assertFalse(desafios.reemplazarCodigo(b, "h", ahora.plus(vig), ahora.plusSeconds(1), ahora, vig));
        desafios.invalidarTodos(org.id(), u.id(), ahora);
        assertNotNull(desafios.buscar(b).orElseThrow().invalidadoAt());
    }

    @Test
    void dosRegeneracionesSimultaneasDeCodigosDejanExactamenteUnJuegoVigente() throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        UUID factor = UUID.randomUUID();
        Instant ahora = Instant.now();
        factores.crearPendiente(factor, org.id(), u.id(), "CORREO", null, ahora);
        assertTrue(factores.activar(org.id(), u.id(), factor, ahora));
        var tx = new org.springframework.transaction.support.TransactionTemplate(tm);
        CountDownLatch t1DentroDelBloqueo = new CountDownLatch(1);
        CountDownLatch t2Termino = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> f1 = pool.submit(() -> tx.executeWithoutResult(s -> {
                factores.reemplazarCodigos(org.id(), u.id(), factor, List.of("a1", "a2", "a3"), ahora);
                t1DentroDelBloqueo.countDown();
                // T1 retiene su transaccion hasta que T2 haya terminado (sin bloqueo de fila) o este esperando el bloqueo en PostgreSQL.
                long limite = System.nanoTime() + Duration.ofSeconds(15).toNanos();
                while (t2Termino.getCount() > 0 && System.nanoTime() < limite && jdbc.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class) == 0) {
                    Thread.onSpinWait();
                }
            }));
            Future<?> f2 = pool.submit(() -> {
                try {
                    t1DentroDelBloqueo.await();
                    tx.executeWithoutResult(s -> factores.reemplazarCodigos(org.id(), u.id(), factor, List.of("b1", "b2", "b3"), ahora));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    t2Termino.countDown();
                }
            });
            f1.get();
            f2.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(3, factores.contarCodigosDisponibles(org.id(), u.id()), "exactamente un juego vigente");
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM codigos_recuperacion_mfa WHERE usuario_id = ? AND revocado_at IS NULL AND usado_at IS NULL "
                + "AND codigo_hash LIKE 'b%'", Integer.class, u.id()), "el vigente es el del ultimo en entrar");
    }

    private ResultActions ponerPolitica(String token, UsuarioPrueba u, boolean totp) throws Exception {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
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
        m.put("totpPermitido", totp);
        m.put("correoOtpPermitido", false);
        m.put("passwordActual", u.password());
        return mvc.perform(MockMvcRequestBuilders.put("/api/seguridad/politica").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(m)));
    }

    @Test
    void noSePuedeRetirarUnMetodoConFactoresActivosPeroSiSinFactores() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba op = usuario(org, "OPER", Permisos.SEGURIDAD_CONFIGURAR);
        UsuarioPrueba objetivo = usuario(org, "OBJ");
        activarTotp(objetivo, token(objetivo));

        ponerPolitica(token(op), op, false).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("METODO_MFA_EN_USO"));
        assertTrue(jdbc.queryForObject("SELECT totp_permitido FROM politicas_autenticacion WHERE organizacion_id = ?", Boolean.class, org.id()),
                "la politica no cambia");

        // Otra organizacion sin factores activos: retirar el metodo si se permite (los factores de la primera no la afectan).
        OrgPrueba libre = crearOrg();
        politica(libre, false, true, false);
        UsuarioPrueba opLibre = usuario(libre, "OPER", Permisos.SEGURIDAD_CONFIGURAR);
        ponerPolitica(token(opLibre), opLibre, false).andExpect(status().isOk());
        assertFalse(jdbc.queryForObject("SELECT totp_permitido FROM politicas_autenticacion WHERE organizacion_id = ?", Boolean.class, libre.id()));
    }

    @Test
    void retirarTotpExigeReautenticacionNoExponeUsuariosYSeAutorizaSoloSinFactoresActivosConAuditoria() throws Exception {
        OrgPrueba org = crearOrg();
        politica(org, false, true, false);
        UsuarioPrueba op = usuario(org, "OPER", Permisos.SEGURIDAD_CONFIGURAR);
        UsuarioPrueba objetivo = usuario(org, "OBJ");
        String tokenObjetivo = token(objetivo); // sesion previa a la inscripcion: despues del TOTP un login nuevo exige el segundo factor
        Totp3 t = activarTotp(objetivo, tokenObjetivo);
        String tokenOp = token(op);

        // contrasena incorrecta: 403 de reautenticacion (no 401, no 500) y la politica no cambia
        UsuarioPrueba conClaveMala = new UsuarioPrueba(op.id(), op.orgId(), op.dominio(), op.correo(), "no-es-la-clave-1");
        ponerPolitica(tokenOp, conClaveMala, false).andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("REAUTENTICACION_REQUERIDA"));
        // con factores activos: 409 de negocio, sin identidades ni cifras de otros usuarios en el cuerpo
        String cuerpo = ponerPolitica(tokenOp, op, false).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("METODO_MFA_EN_USO"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(cuerpo.contains(objetivo.correo()) || cuerpo.contains(objetivo.id().toString()) || cuerpo.contains("Usuario IT"), cuerpo);
        assertEquals(0, auditoria(org.id(), "POLITICA_AUTENTICACION_ACTUALIZADA")); // un intento rechazado no genera evento de actualizacion

        // factor REVOCADO (revocado de forma autorizada): ya no cuenta como uso y el metodo puede retirarse; queda auditado
        envia(tokenObjetivo, "/api/auth/mfa/factores/" + t.factorId() + "/revocar", Map.of("passwordActual", objetivo.password(), "codigo", t.recuperacion().get(0)))
                .andExpect(status().isNoContent());
        assertEquals("REVOCADO", estadoFactor(t.factorId()));
        int antes = auditoria(org.id(), "POLITICA_AUTENTICACION_ACTUALIZADA");
        ponerPolitica(tokenOp, op, false).andExpect(status().isOk());
        assertFalse(jdbc.queryForObject("SELECT totp_permitido FROM politicas_autenticacion WHERE organizacion_id = ?", Boolean.class, org.id()));
        assertEquals(antes + 1, auditoria(org.id(), "POLITICA_AUTENTICACION_ACTUALIZADA"));
    }

    @Test
    void elIndiceUnicoParcialImpideDosFactoresVigentesDelMismoTipoPeroPermiteUnoPorTipo() {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        Instant ahora = Instant.now();
        factores.crearPendiente(UUID.randomUUID(), org.id(), u.id(), "CORREO", null, ahora);
        DuplicateKeyException e = assertThrows(DuplicateKeyException.class,
                () -> factores.crearPendiente(UUID.randomUUID(), org.id(), u.id(), "CORREO", null, ahora));
        assertNotNull(e);
        assertEquals(1, factores.revocarPendientes(org.id(), u.id(), "CORREO", ahora));
        factores.crearPendiente(UUID.randomUUID(), org.id(), u.id(), "CORREO", null, ahora);
        assertEquals(1, factores.vigentes(org.id(), u.id()).size());
    }
}
