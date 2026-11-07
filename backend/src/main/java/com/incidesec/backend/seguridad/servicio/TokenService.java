package com.incidesec.backend.seguridad.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

@Service
public class TokenService {

    /** Token emitido y su expiracion (precision de segundos, igual que el claim exp). */
    public record TokenEmitido(String valor, Instant emitidoAt, Instant expiraAt) {
    }

    private final JwtEncoder encoder;
    private final long ttlMinutos;

    public TokenService(JwtEncoder encoder, SeguridadProperties props) {
        this.encoder = encoder;
        this.ttlMinutos = props.jwt().ttlMinutos();
    }

    public TokenEmitido emitir(UUID usuarioId, UUID organizacionId, UUID sesionId) {
        Instant emitido = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expira = emitido.plus(ttlMinutos, ChronoUnit.MINUTES);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(usuarioId.toString())
                .claim("org", organizacionId.toString())
                .id(sesionId.toString())
                .issuedAt(emitido)
                .expiresAt(expira)
                .build();
        String valor = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new TokenEmitido(valor, emitido, expira);
    }

    public long ttlSegundos() {
        return ttlMinutos * 60;
    }

    /** SHA-256 en hex (64 caracteres): lo unico del token que se guarda en BD. */
    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
