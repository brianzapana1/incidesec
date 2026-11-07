package com.incidesec.backend.seguridad.config;

import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * HS256 con los componentes oficiales de Spring Security: la firma, el algoritmo y exp los valida Spring.
 *
 * Rotacion planificada: 1) generar una clave nueva; 2) arrancar con INCIDESEC_JWT_SECRET=<nueva> e
 * INCIDESEC_JWT_SECRET_ANTERIOR=<vieja> (la vieja solo VERIFICA, nunca firma); 3) cuando todas las sesiones
 * emitidas con la vieja hayan expirado (maximo ttl-minutos), quitar la anterior. Ademas, cada token solo vale
 * mientras exista su sesion en BD, asi que revocar sesiones sigue funcionando durante la rotacion.
 */
@Configuration
public class JwtConfig {

    @Bean
    SecretKey claveJwt(SeguridadProperties props) {
        return claveDesdeBase64(props.jwt().secret(), "INCIDESEC_JWT_SECRET");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey clave) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(clave));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey clave, SeguridadProperties props) {
        NimbusJwtDecoder actual = decoder(clave);
        String anterior = props.jwt().secretAnterior();
        if (anterior == null || anterior.isBlank()) {
            return actual;
        }
        NimbusJwtDecoder previo = decoder(claveDesdeBase64(anterior, "INCIDESEC_JWT_SECRET_ANTERIOR"));
        return token -> decodificarConRotacion(actual, previo, token);
    }

    static Jwt decodificarConRotacion(JwtDecoder actual, JwtDecoder previo, String token) {
        try {
            return actual.decode(token);
        } catch (BadJwtException e) {
            // Solo si la firma/estructura no corresponde a la clave vigente se intenta con la anterior;
            // un token expirado con la clave vigente tambien llega aqui y la anterior lo rechazara igual.
            try {
                return previo.decode(token);
            } catch (JwtException e2) {
                throw e;
            }
        }
    }

    private static NimbusJwtDecoder decoder(SecretKey clave) {
        return NimbusJwtDecoder.withSecretKey(clave).macAlgorithm(MacAlgorithm.HS256).build();
    }

    static SecretKey claveDesdeBase64(String base64) {
        return claveDesdeBase64(base64, "INCIDESEC_JWT_SECRET");
    }

    /** Rechaza clave ausente, no Base64, menor de 32 bytes o degenerada (bytes repetidos / periodo corto). */
    public static SecretKey claveDesdeBase64(String base64, String nombre) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("Falta " + nombre + " (Base64 de >= 32 bytes aleatorios).");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(nombre + " no es Base64 valido.");
        }
        if (bytes.length < 32) {
            throw new IllegalStateException(nombre + " debe decodificar a al menos 32 bytes.");
        }
        if (distintos(bytes) < 8) {
            throw new IllegalStateException(nombre + " es degenerado (muy pocos valores distintos): genere uno aleatorio.");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    /** Cantidad de valores de byte distintos: una clave aleatoria de 32 bytes tiene ~29; un patron repetido muy pocos. */
    private static int distintos(byte[] bytes) {
        boolean[] vistos = new boolean[256];
        int n = 0;
        for (byte b : bytes) {
            if (!vistos[b & 0xff]) {
                vistos[b & 0xff] = true;
                n++;
            }
        }
        return n;
    }
}
