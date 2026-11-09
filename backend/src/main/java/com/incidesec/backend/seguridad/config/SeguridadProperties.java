package com.incidesec.backend.seguridad.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("incidesec")
public record SeguridadProperties(
        @DefaultValue Sesion sesion,
        @DefaultValue Cors cors,
        @DefaultValue Login login,
        @DefaultValue Mfa mfa,
        @DefaultValue Bootstrap bootstrap,
        @DefaultValue("12") int bcryptStrength) {

    /**
     * inactividadSegundos: una sesion sin uso durante este tiempo deja de ser valida. ttlMinutos: vida ABSOLUTA maxima.
     * bearerHabilitado: SOLO laboratorio/pruebas (perfil test): permite pedir el token en el cuerpo del login
     * (cabecera X-Incidesec-Token-Mode: body) y aceptar Authorization: Bearer. modoLocal: permite la cookie sin Secure
     * (http://localhost) y exige origenes CORS locales.
     */
    public record Sesion(@DefaultValue("1800") long inactividadSegundos, @DefaultValue("false") boolean limpiezaActiva,
            @DefaultValue("30") long retencionDias, @DefaultValue("480") long ttlMinutos,
            @DefaultValue("false") boolean bearerHabilitado, @DefaultValue("false") boolean modoLocal,
            @DefaultValue Cookie cookie) {
    }

    /** nombre vacio = por defecto (__Host-incidesec_sid con secure, incidesec_sid sin secure). */
    public record Cookie(@DefaultValue("true") boolean secure, String nombre) {
    }

    public record Cors(@DefaultValue("http://localhost:5173") List<String> origins) {
    }

    /**
     * maxIntentosCuenta: fallos por (cuenta + IP). maxIntentosCuentaGlobal: fallos por cuenta desde cualquier IP
     * (tope contra ataques distribuidos). maxIntentosIp: fallos por (IP + organizacion).
     * maxAuditoriaFallos: filas LOGIN_FALLIDO por organizacion y ventana (el exceso se agrega en un solo evento).
     */
    public record Login(@DefaultValue("5") int maxIntentosCuenta, @DefaultValue("100") int maxIntentosIp,
            @DefaultValue("15") long ventanaMinutos, @DefaultValue("10000") int maxClaves,
            @DefaultValue("30") int maxIntentosCuentaGlobal, @DefaultValue("100") int maxAuditoriaFallos) {
        /** maxIntentosIp es un tope de ROCIADO masivo: tras un NAT o proxy muchos usuarios legitimos comparten IP. */
        public Login {
            if (maxIntentosCuenta < 1 || maxIntentosIp < 1 || maxIntentosCuentaGlobal < 1) {
                throw new IllegalStateException("incidesec.login.max-intentos-* debe ser al menos 1.");
            }
        }
    }

    /**
     * Segundo factor. secret: Base64 de >= 32 bytes (HMAC de codigos de correo y de recuperacion). totpKey: Base64 de
     * EXACTAMENTE 32 bytes (AES-256-GCM del secreto TOTP), distinta de las demas claves. Ambas solo por variable de entorno.
     * La disponibilidad por despliegue (incidesec.seguridad.mfa.*-disponible) la resuelve MfaDisponibilidad.
     */
    public record Mfa(String secret, String totpKey, @DefaultValue("10") long ttlMinutos,
            @DefaultValue("5") int maxIntentos, @DefaultValue("3") int maxReenvios,
            @DefaultValue("30") long intervaloReenvioSegundos, @DefaultValue("noreply@incidesec.local") String remitente,
            @DefaultValue("100") int maxVerificacionesIp) {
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
