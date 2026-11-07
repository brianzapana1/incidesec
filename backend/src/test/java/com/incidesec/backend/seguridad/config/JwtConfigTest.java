package com.incidesec.backend.seguridad.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.BadJwtException;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.servicio.TokenService;

class JwtConfigTest {

    private static String claveAleatoria() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return Base64.getEncoder().encodeToString(k);
    }

    private static SeguridadProperties props(String secret, long ttl) {
        return PropsTest.props(secret, ttl, 15, 100, 1800);
    }

    @Test
    void rechazaClaveAusenteNoBase64CortaODegenerada() {
        assertThrows(IllegalStateException.class, () -> JwtConfig.claveDesdeBase64(null));
        assertThrows(IllegalStateException.class, () -> JwtConfig.claveDesdeBase64("  "));
        assertThrows(IllegalStateException.class, () -> JwtConfig.claveDesdeBase64("esto no es base64 !!"));
        assertThrows(IllegalStateException.class,
                () -> JwtConfig.claveDesdeBase64(Base64.getEncoder().encodeToString(new byte[31])));
        byte[] iguales = new byte[32];
        java.util.Arrays.fill(iguales, (byte) 7);
        assertThrows(IllegalStateException.class, () -> JwtConfig.claveDesdeBase64(Base64.getEncoder().encodeToString(iguales)));
        assertNotNull(JwtConfig.claveDesdeBase64(claveAleatoria()));
    }

    @Test
    void emiteYValidaUnTokenConSusClaims() {
        SeguridadProperties p = props(claveAleatoria(), 30);
        JwtConfig cfg = new JwtConfig();
        SecretKey k = cfg.claveJwt(p);
        TokenService ts = new TokenService(cfg.jwtEncoder(k), p);
        UUID u = UUID.randomUUID(), o = UUID.randomUUID(), s = UUID.randomUUID();
        TokenService.TokenEmitido t = ts.emitir(u, o, s);

        Jwt jwt = cfg.jwtDecoder(k, p).decode(t.valor());
        assertEquals(u.toString(), jwt.getSubject());
        assertEquals(o.toString(), jwt.getClaimAsString("org"));
        assertEquals(s.toString(), jwt.getId());
        assertEquals(t.expiraAt(), jwt.getExpiresAt());
    }

    @Test
    void rotacionDeClaveAceptaTokensFirmadosConLaAnteriorPeroSoloFirmaConLaNueva() {
        String vieja = claveAleatoria(), nueva = claveAleatoria();
        JwtConfig cfg = new JwtConfig();
        SeguridadProperties conAnterior = new SeguridadProperties(
                new SeguridadProperties.Jwt(nueva, vieja, 30), props(nueva, 30).sesion(), props(nueva, 30).cors(),
                props(nueva, 30).login(), props(nueva, 30).mfa(), props(nueva, 30).bootstrap(), 4);
        JwtDecoder decoder = cfg.jwtDecoder(cfg.claveJwt(conAnterior), conAnterior);

        // token firmado con la clave vieja: valido durante la rotacion
        SeguridadProperties soloVieja = props(vieja, 30);
        String tokenViejo = new TokenService(cfg.jwtEncoder(cfg.claveJwt(soloVieja)), soloVieja)
                .emitir(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()).valor();
        assertNotNull(decoder.decode(tokenViejo));

        // token firmado con la nueva: valido
        String tokenNuevo = new TokenService(cfg.jwtEncoder(cfg.claveJwt(conAnterior)), conAnterior)
                .emitir(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()).valor();
        assertNotNull(decoder.decode(tokenNuevo));

        // una clave ajena sigue rechazada
        SeguridadProperties ajena = props(claveAleatoria(), 30);
        String tokenAjeno = new TokenService(cfg.jwtEncoder(cfg.claveJwt(ajena)), ajena)
                .emitir(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()).valor();
        assertThrows(BadJwtException.class, () -> decoder.decode(tokenAjeno));

        // sin clave anterior configurada, el token viejo deja de valer (fin de la rotacion)
        SeguridadProperties sinAnterior = props(nueva, 30);
        assertThrows(BadJwtException.class, () -> cfg.jwtDecoder(cfg.claveJwt(sinAnterior), sinAnterior).decode(tokenViejo));
    }

    @Test
    void claveAnteriorMalformadaImpideArrancar() {
        SeguridadProperties p = new SeguridadProperties(new SeguridadProperties.Jwt(claveAleatoria(), "no-es-base64!!", 30),
                props(null, 30).sesion(), props(null, 30).cors(), props(null, 30).login(), props(null, 30).mfa(),
                props(null, 30).bootstrap(), 4);
        JwtConfig cfg = new JwtConfig();
        assertThrows(IllegalStateException.class, () -> cfg.jwtDecoder(cfg.claveJwt(p), p));
    }

    @Test
    void elHashDelTokenNoEsElTokenYTiene64Hex() {
        String h = TokenService.hash("abc.def.ghi");
        assertEquals(64, h.length());
        assertNotEquals("abc.def.ghi", h);
        assertEquals(h, TokenService.hash("abc.def.ghi"));
        assertNotEquals(h, TokenService.hash("abc.def.ghj"));
    }

    @Test
    void rechazaTokenExpiradoAlteradoYFirmadoConOtraClave() {
        SeguridadProperties p = props(claveAleatoria(), 30);
        JwtConfig cfg = new JwtConfig();
        SecretKey k = cfg.claveJwt(p);
        JwtDecoder decoder = cfg.jwtDecoder(k, p);

        Instant pasado = Instant.now().minusSeconds(1200);
        String vencido = cfg.jwtEncoder(k).encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject("x").issuedAt(pasado).expiresAt(pasado.plusSeconds(600)).build())).getTokenValue();
        assertThrows(JwtValidationException.class, () -> decoder.decode(vencido));

        String valido = new TokenService(cfg.jwtEncoder(k), p).emitir(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()).valor();
        String alterado = valido.substring(0, valido.length() - 2) + (valido.endsWith("AA") ? "BB" : "AA");
        assertThrows(BadJwtException.class, () -> decoder.decode(alterado));

        SecretKey otra = cfg.claveJwt(props(claveAleatoria(), 30));
        String deOtraClave = new TokenService(cfg.jwtEncoder(otra), p).emitir(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()).valor();
        assertThrows(BadJwtException.class, () -> decoder.decode(deOtraClave));

        // alg=none sin firma
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
        String cuerpo = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"x\",\"exp\":" + Instant.now().plusSeconds(600).getEpochSecond() + "}").getBytes());
        assertThrows(BadJwtException.class, () -> decoder.decode(header + "." + cuerpo + "."));
    }
}
