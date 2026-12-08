package com.incidesec.backend.seguridad.mfa;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Reconocimiento de los mensajes INTERNOS de autenticacion (codigo OTP) que el propio backend entrega por el SMTP propio. NO se basa en el remitente (From / MAIL FROM se
 * falsifican): el backend reserva, al enviar, una referencia aleatoria de 128 bits de UN SOLO USO, con vigencia corta y ligada a UN unico destinatario, y la incluye en el asunto.
 * Cuando el SMTP pide la evaluacion de ese mensaje, solo se reconoce si la referencia existe, no vencio y los destinatarios son exactamente ese; se consume en el acto (una
 * repeticion o un mensaje externo con otra referencia o destinatario NO se reconoce y sigue el camino normal de evaluacion). La referencia viaja unicamente por el tunel
 * de loopback hacia el SMTP propio: un tercero no puede conocerla antes de que se use. Vive en memoria (una instancia del backend); tras un reinicio las referencias pendientes se pierden
 * y el mensaje se evalua con normalidad (falla hacia el lado seguro).
 */
@Component
public class InternoAutenticacion {

    static final Pattern REF = Pattern.compile("\\[ref:([A-Za-z0-9_-]{22})]");
    private static final Duration VIGENCIA = Duration.ofMinutes(3);
    private static final SecureRandom AZAR = new SecureRandom();

    private record Reserva(String destino, Instant vence) {
    }

    private final Map<String, Reserva> pendientes = new ConcurrentHashMap<>();

    /** Devuelve la referencia para el asunto. Un destinatario vacio no se reserva. */
    public String reservar(String destino) {
        if (destino == null || destino.isBlank()) throw new IllegalArgumentException("destino vacio");
        Instant ahora = Instant.now();
        pendientes.values().removeIf(r -> r.vence().isBefore(ahora));
        byte[] b = new byte[16];
        AZAR.nextBytes(b);
        String ref = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        pendientes.put(ref, new Reserva(destino.trim().toLowerCase(Locale.ROOT), ahora.plus(VIGENCIA)));
        return ref;
    }

    /**
     * true si el asunto DECLARA una referencia interna (tenga o no vigencia). Se usa para el caso en que {@link #consumir} falla (vencida por caida prolongada del backend o reinicio,
     * inexistente, manipulada, reutilizada o de otro destinatario): un mensaje que se presenta como interno de autenticacion NUNCA debe pasar a la IA como correo ordinario, porque
     * puede llevar un codigo o un enlace de activacion. Declarar la marca no otorga ningun privilegio: solo hace que el contenido no se analice ni se conserve y que el mensaje quede retenido.
     */
    public static boolean declaraReferencia(String asunto) {
        return asunto != null && REF.matcher(asunto).find();
    }

    /** Quita la referencia del asunto (no se guarda ni se muestra mas alla del buzon). */
    public static String asuntoSinReferencia(String asunto) {
        return asunto == null ? "" : REF.matcher(asunto).replaceAll("").trim();
    }

    /** true UNA sola vez, si el asunto lleva una referencia vigente y los destinatarios son exactamente el reservado. */
    public boolean consumir(String asunto, List<String> destinatarios) {
        if (asunto == null || destinatarios == null || destinatarios.size() != 1) return false;
        Matcher m = REF.matcher(asunto);
        if (!m.find()) return false;
        Reserva r = pendientes.remove(m.group(1)); // remove: un solo uso, incluso si luego no coincide el destinatario
        return r != null && r.vence().isAfter(Instant.now()) && r.destino().equals(destinatarios.get(0).trim().toLowerCase(Locale.ROOT));
    }
}
