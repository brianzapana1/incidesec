package com.incidesec.backend.seguridad.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("incidesec")
public record SeguridadProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue Sesion sesion,
        @DefaultValue Cors cors,
        @DefaultValue Login login,
        @DefaultValue Mfa mfa,
        @DefaultValue Bootstrap bootstrap,
        @DefaultValue("12") int bcryptStrength) {

    /**
     * secret: Base64 de al menos 32 bytes aleatorios; solo por variable de entorno.
     * secretAnterior: clave anterior durante una rotacion; solo VERIFICA tokens, nunca firma.
     * ttlMinutos: vida ABSOLUTA maxima de una sesion (la inactividad se controla en Sesion).
     */
    public record Jwt(String secret, String secretAnterior, @DefaultValue("480") long ttlMinutos) {
        @Override
        public String toString() {
            return "Jwt[secret=***, secretAnterior=***, ttlMinutos=" + ttlMinutos + "]";
        }
    }

    /** inactividadSegundos: una sesion sin uso durante este tiempo deja de ser valida. */
    public record Sesion(@DefaultValue("1800") long inactividadSegundos, @DefaultValue("false") boolean limpiezaActiva,
            @DefaultValue("30") long retencionDias) {
    }

    public record Cors(@DefaultValue("http://localhost:5173") List<String> origins) {
    }

    /**
     * maxIntentosCuenta: fallos por (cuenta + IP). maxIntentosCuentaGlobal: fallos por cuenta desde cualquier IP
     * (tope contra ataques distribuidos). maxIntentosIp: fallos por (IP + organizacion).
     * maxAuditoriaFallos: filas LOGIN_FALLIDO por organizacion y ventana (el exceso se agrega en un solo evento).
     */
    public record Login(@DefaultValue("5") int maxIntentosCuenta, @DefaultValue("20") int maxIntentosIp,
            @DefaultValue("15") long ventanaMinutos, @DefaultValue("10000") int maxClaves,
            @DefaultValue("30") int maxIntentosCuentaGlobal, @DefaultValue("100") int maxAuditoriaFallos) {
    }

    /**
     * Segundo factor. secret: Base64 de >= 32 bytes (HMAC de codigos de correo y de recuperacion). totpKey: Base64 de
     * EXACTAMENTE 32 bytes (AES-256-GCM del secreto TOTP), distinta de las demas claves. Ambas solo por variable de entorno.
     * La disponibilidad por despliegue (incidesec.seguridad.mfa.*-disponible) la resuelve MfaDisponibilidad.
     */
    public record Mfa(String secret, String totpKey, @DefaultValue("10") long ttlMinutos,
            @DefaultValue("5") int maxIntentos, @DefaultValue("3") int maxReenvios,
            @DefaultValue("30") long intervaloReenvioSegundos, @DefaultValue("noreply@incidesec.local") String remitente) {
        @Override
        public String toString() {
            return "Mfa[secret=***, totpKey=***, ttlMinutos=" + ttlMinutos + "]";
        }
    }

    /** Apagado por defecto. Los valores llegan solo por variables de entorno. */
    public record Bootstrap(@DefaultValue("false") boolean enabled, String orgDominio, String orgId,
            String orgNombre, String adminCorreo, String adminNombre, String adminPassword) {
        @Override
        public String toString() {
            return "Bootstrap[enabled=" + enabled + ", orgDominio=" + orgDominio + ", adminCorreo=" + adminCorreo + ", adminPassword=***]";
        }
    }
}
