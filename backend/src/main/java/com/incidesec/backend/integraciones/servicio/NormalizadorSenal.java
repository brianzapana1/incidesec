package com.incidesec.backend.integraciones.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;

import com.incidesec.backend.integraciones.web.dto.IngestaDtos.EventoEntrada;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Normaliza un evento externo a los campos de `senales` (sin BD). Todo rechazo lleva un codigo fijo: nunca se devuelve
 * ni se registra el dato recibido. Los valores bajo nombres con apariencia de secreto se REDACTAN (el evento se conserva).
 * Sin identificador externo estable no hay deduplicacion fiable: el evento se rechaza (SIN_IDENTIFICADOR).
 */
public final class NormalizadorSenal {

    public static final int MAX_IDENTIFICADOR = 255;
    public static final int MAX_TITULO = 250;
    public static final int MAX_DESCRIPCION = 8000;
    public static final int MAX_METADATOS_BYTES = 16384;
    static final int PROFUNDIDAD_MAXIMA = 5;
    static final Duration FUTURO_TOLERADO = Duration.ofHours(24);
    static final Instant FECHA_MINIMA = Instant.parse("2000-01-01T00:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Control (Cc), formato bidi/invisible (Cf) y separadores de linea/parrafo Unicode (Zl, Zp). */
    private static final Pattern CONTROL = Pattern.compile(".*[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}].*", Pattern.DOTALL);
    private static final Pattern CONTROL_SALVO_SALTOS = Pattern.compile(".*[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F\\p{Cf}\\p{Zl}\\p{Zp}].*", Pattern.DOTALL);
    static final String REDACTADO = "[REDACTADO]";

    /** Resultado normalizado listo para insertar. */
    public record Normalizada(String identificadorExterno, String titulo, String descripcion, Instant fechaEvento,
            Integer severidadTecnica, String payloadJson, String hashOrigen) {
    }

    /** Evento no aceptable; el codigo es el motivo expuesto al emisor. */
    public static final class Rechazo extends RuntimeException {
        private final String codigo;

        Rechazo(String codigo) {
            super(codigo, null, false, false);
            this.codigo = codigo;
        }

        public String codigo() {
            return codigo;
        }
    }

    private NormalizadorSenal() {
    }

    public static Normalizada normalizar(EventoEntrada e, Clock reloj) {
        if (e == null) throw new Rechazo("EVENTO_VACIO");
        String id = e.identificadorExterno() == null ? "" : e.identificadorExterno().trim();
        if (id.isEmpty()) throw new Rechazo("SIN_IDENTIFICADOR");
        if (id.length() > MAX_IDENTIFICADOR || CONTROL.matcher(id).matches()) throw new Rechazo("IDENTIFICADOR_INVALIDO");
        String titulo = e.titulo() == null ? "" : e.titulo().trim();
        if (titulo.isEmpty() || titulo.length() > MAX_TITULO || CONTROL.matcher(titulo).matches()) throw new Rechazo("TITULO_INVALIDO");
        String desc = e.descripcion() == null || e.descripcion().isBlank() ? null : e.descripcion().strip();
        if (desc != null && (desc.length() > MAX_DESCRIPCION || CONTROL_SALVO_SALTOS.matcher(desc).matches())) throw new Rechazo("DESCRIPCION_INVALIDA");
        Instant f = e.fechaEvento();
        if (f == null || f.isBefore(FECHA_MINIMA) || f.isAfter(reloj.instant().plus(FUTURO_TOLERADO))) throw new Rechazo("FECHA_INVALIDA");
        Integer sev = e.severidadTecnica();
        if (sev != null && (sev < 0 || sev > 100)) throw new Rechazo("SEVERIDAD_INVALIDA");
        String payload = null;
        JsonNode m = e.metadatos();
        if (m != null && !m.isNull()) {
            if (!m.isObject()) throw new Rechazo("METADATOS_INVALIDOS");
            // el tamano se acota ANTES de redactar (la redaccion recorre y copia todo el arbol)
            if (JSON.writeValueAsString(m).getBytes(StandardCharsets.UTF_8).length > MAX_METADATOS_BYTES) throw new Rechazo("METADATOS_DEMASIADO_GRANDES");
            payload = JSON.writeValueAsString(redactar(m, 1));
            if (payload.getBytes(StandardCharsets.UTF_8).length > MAX_METADATOS_BYTES) throw new Rechazo("METADATOS_DEMASIADO_GRANDES");
        }
        return new Normalizada(id, titulo, desc, f, sev, payload, hash(id, titulo, f, payload));
    }

    private static JsonNode redactar(JsonNode n, int nivel) {
        if (nivel > PROFUNDIDAD_MAXIMA) throw new Rechazo("METADATOS_DEMASIADO_ANIDADOS");
        if (n.isObject()) {
            ObjectNode o = JSON.createObjectNode();
            for (Map.Entry<String, JsonNode> en : n.properties()) {
                if (en.getKey().indexOf('\u0000') >= 0) throw new Rechazo("METADATOS_INVALIDOS"); // jsonb no admite NUL
                o.set(en.getKey(), ClavesSecretas.parece(en.getKey()) ? JSON.getNodeFactory().stringNode(REDACTADO) : redactar(en.getValue(), nivel + 1));
            }
            return o;
        }
        if (n.isArray()) {
            ArrayNode a = JSON.createArrayNode();
            n.forEach(x -> a.add(redactar(x, nivel + 1)));
            return a;
        }
        if (n.isString() && n.asString().indexOf('\u0000') >= 0) throw new Rechazo("METADATOS_INVALIDOS");
        return n;
    }

    /** Huella informativa de integridad del evento tal como se guardo; NO es la clave de deduplicacion. */
    static String hash(String id, String titulo, Instant f, String payload) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest((id + "\n" + titulo + "\n" + f + "\n" + (payload == null ? "" : payload)).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
