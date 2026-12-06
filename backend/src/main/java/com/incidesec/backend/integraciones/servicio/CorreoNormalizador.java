package com.incidesec.backend.integraciones.servicio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.AdjuntoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.EventoCorreo;
import com.incidesec.backend.integraciones.web.dto.CorreoDtos.SimboloRspamd;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Normaliza un evento del gateway de correo a `senales` + `senales_correo` (sin BD). Reglas de honestidad:
 * - la accion SMTP efectiva NUNCA se deduce de la propuesta de Rspamd: si no llega, queda DESCONOCIDA;
 * - un mensaje rechazado, descartado o retenido no puede tener relay (no se asume entrega) y ENTREGADO exige ENTREGAR o ADVERTIR;
 * - el codigo SMTP debe ser coherente con la accion (RECHAZAR 5xx, DIFERIR 4xx, resto 2xx);
 * - identidad del evento = instancia (clave de la fuente) + cola o sesion SMTP + huella del destinatario + fase + hora del log
 *   (+ "|P" si es solo la propuesta de Rspamd, sin accion efectiva).
 *   Postfix puede reutilizar identificadores de cola y una cola tiene varios destinatarios: por eso ningun identificador solo basta.
 * Todo rechazo lleva un codigo fijo; nunca se devuelve el dato recibido.
 */
public final class CorreoNormalizador {

    static final Set<String> FASES = Set.of("FILTRADO", "ENTREGA");
    static final Set<String> RESULTADOS = Set.of("PASS", "FAIL", "SOFTFAIL", "NEUTRAL", "NONE", "TEMPERROR", "PERMERROR");
    static final Set<String> ACCIONES = Set.of("ENTREGAR", "ADVERTIR", "RETENER", "RECHAZAR", "DIFERIR", "DESCARTAR", "DESCONOCIDA");
    static final Set<String> RELAY = Set.of("NO_APLICA", "PENDIENTE", "ENTREGADO", "FALLIDO");
    static final int MAX_SIMBOLOS = 100;
    static final int MAX_ADJUNTOS = 20;
    static final BigDecimal LIMITE_PUNTUACION = BigDecimal.valueOf(1000);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern ID_SMTP = Pattern.compile("[A-Za-z0-9._-]{1,160}");
    private static final Pattern DIRECCION = Pattern.compile("[^\\s<>\\p{Cntrl}]{1,320}");
    /** Control (Cc), formato bidi/invisible (Cf) y separadores Unicode de linea/parrafo (Zl, Zp). */
    private static final Pattern CONTROL = Pattern.compile(".*[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}].*", Pattern.DOTALL);
    private static final Pattern DIRECCION_EN_TEXTO = Pattern.compile("[^\\s<>\"',;()]+@[^\\s<>\"',;()]+");
    private static final Pattern SIMBOLO = Pattern.compile("[A-Za-z0-9_.:-]{1,100}");
    private static final Pattern ACCION_RSPAMD = Pattern.compile("[a-z0-9 _-]{1,80}");
    private static final Pattern MIME = Pattern.compile("[A-Za-z0-9!#$&^_.+/-]{1,120}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-fA-F]{64}");

    public record Adjunto(String nombreOriginal, String nombreNormalizado, String mime, Long tamanoBytes, String sha256) {
    }

    /** Resultado normalizado: campos de `senales` mas los de `senales_correo`. */
    public record Normalizado(String identificadorExterno, String titulo, String descripcion, Instant fechaEvento, Integer severidadTecnica,
            String payloadJson, String hashOrigen, String smtpQueueId, String smtpSesionId, String messageId, String remitente,
            String destinatario, String asunto, String resultadoSpf, String resultadoDkim, String resultadoDmarc, BigDecimal puntuacionRspamd,
            String simbolosJson, String accionRspamd, String accionSmtp, Integer codigoRespuestaSmtp, String estadoRelay,
            String motivoTecnico, String referenciaLog, List<Adjunto> adjuntos) {
    }

    private CorreoNormalizador() {
    }

    private static Rechazo no(String codigo) {
        return new Rechazo(codigo);
    }

    public static Normalizado normalizar(EventoCorreo e, Clock reloj) {
        if (e == null) throw no("EVENTO_VACIO");
        String fase = e.fase() == null ? "" : e.fase().trim().toUpperCase(Locale.ROOT);
        if (!FASES.contains(fase)) throw no("FASE_INVALIDA");
        String cola = limpio(e.smtpQueueId());
        String sesion = limpio(e.smtpSesionId());
        if ((cola != null && !ID_SMTP.matcher(cola).matches()) || (sesion != null && !ID_SMTP.matcher(sesion).matches())) throw no("IDENTIFICADOR_INVALIDO");
        if (cola == null && sesion == null) throw no("SIN_IDENTIFICADOR");
        if (fase.equals("ENTREGA") && cola == null) throw no("SIN_IDENTIFICADOR"); // el reenvio siempre ocurre sobre un mensaje en cola
        Instant f = e.fechaEvento();
        if (f == null || f.isBefore(NormalizadorSenal.FECHA_MINIMA) || f.isAfter(reloj.instant().plus(NormalizadorSenal.FUTURO_TOLERADO))) throw no("FECHA_INVALIDA");
        String messageId = limpio(e.messageId());
        if (messageId != null && (messageId.length() > 998 || CONTROL.matcher(messageId).matches())) throw no("MESSAGE_ID_INVALIDO");
        String remitente = direccion(e.remitente(), "REMITENTE_INVALIDO");
        String destinatario = direccion(e.destinatario(), "DESTINATARIO_INVALIDO");
        String asunto = decodificarMime(limpio(e.asunto()));
        if (asunto != null && (asunto.length() > 998 || CONTROL.matcher(asunto).matches())) throw no("ASUNTO_INVALIDO");
        String spf = resultado(e.resultadoSpf(), "RESULTADO_SPF_INVALIDO");
        String dkim = resultado(e.resultadoDkim(), "RESULTADO_DKIM_INVALIDO");
        String dmarc = resultado(e.resultadoDmarc(), "RESULTADO_DMARC_INVALIDO");
        BigDecimal puntuacion = puntuacion(e.puntuacionRspamd(), "PUNTUACION_INVALIDA");
        String simbolos = simbolos(e.simbolosRspamd());
        String accionRspamd = e.accionRspamd() == null || e.accionRspamd().isBlank() ? null : e.accionRspamd().trim().toLowerCase(Locale.ROOT);
        if (accionRspamd != null && !ACCION_RSPAMD.matcher(accionRspamd).matches()) throw no("ACCION_RSPAMD_INVALIDA");
        String accion = e.accionSmtp() == null || e.accionSmtp().isBlank() ? "DESCONOCIDA" : e.accionSmtp().trim().toUpperCase(Locale.ROOT);
        if (!ACCIONES.contains(accion)) throw no("ACCION_SMTP_INVALIDA");
        Integer codigo = e.codigoRespuestaSmtp();
        if (codigo != null && (codigo < 200 || codigo > 599)) throw no("CODIGO_SMTP_INVALIDO");
        if (codigo != null && !coherente(accion, codigo)) throw no("CODIGO_INCONSISTENTE");
        String relay = e.estadoRelay() == null || e.estadoRelay().isBlank() ? "NO_APLICA" : e.estadoRelay().trim().toUpperCase(Locale.ROOT);
        if (!RELAY.contains(relay)) throw no("ESTADO_RELAY_INVALIDO");
        boolean noReenviado = Set.of("RECHAZAR", "DESCARTAR", "RETENER").contains(accion);
        if (noReenviado && !relay.equals("NO_APLICA")) throw no("RELAY_INCONSISTENTE"); // no se asume entrega de lo rechazado o retenido
        if (relay.equals("ENTREGADO") && !Set.of("ENTREGAR", "ADVERTIR").contains(accion)) throw no("RELAY_INCONSISTENTE");
        if (relay.equals("ENTREGADO") && !fase.equals("ENTREGA")) throw no("RELAY_INCONSISTENTE");
        String motivo = limpio(e.motivoTecnico());
        // una sola linea: un motivo con saltos podria imitar los campos estructurados de la descripcion
        if (motivo != null && (motivo.length() > 2000 || CONTROL.matcher(motivo).matches())) throw no("MOTIVO_INVALIDO");
        String log = limpio(e.referenciaLog());
        if (log != null && (log.length() > 500 || CONTROL.matcher(log).matches())) throw no("REFERENCIA_LOG_INVALIDA");
        // las direcciones de correo son datos personales: no deben circular en texto libre (los mensajes de Postfix suelen traer el destinatario)
        if (motivo != null) motivo = DIRECCION_EN_TEXTO.matcher(motivo).replaceAll("[direccion]");
        if (log != null) log = DIRECCION_EN_TEXTO.matcher(log).replaceAll("[direccion]");
        Integer sev = e.severidadTecnica();
        if (sev != null && (sev < 0 || sev > 100)) throw no("SEVERIDAD_INVALIDA");
        List<Adjunto> adjuntos = adjuntos(e.adjuntos());

        String base = cola != null ? "q:" + cola : "s:" + sesion;
        // H-12: la propuesta de Rspamd (sin accion efectiva) y la accion efectiva de Postfix son dos hechos del mismo mensaje y suelen caer en
        // el mismo segundo: la propuesta lleva "|P". Dos acciones efectivas distintas con la misma identidad siguen siendo CONFLICTO_IDENTIDAD.
        String id = base + "|" + (destinatario == null ? "*" : sha256(destinatario.toLowerCase(Locale.ROOT)).substring(0, 32)) + "|" + fase + "|" + f.getEpochSecond()
                + (fase.equals("FILTRADO") && accion.equals("DESCONOCIDA") ? "|P" : "");
        String titulo = "Correo " + accion + " (" + fase + ")"; // sin asunto: es contenido del mensaje y dato personal
        String descripcion = descripcion(fase, accion, codigo, accionRspamd, puntuacion, spf, dkim, dmarc, relay, motivo);
        String payload = payload(fase, cola, sesion, accion, accionRspamd, relay, puntuacion, e.simbolosRspamd(), adjuntos.size(), codigo, spf, dkim, dmarc);
        Instant segundos = f.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        // la huella cubre accion, codigo, relay, resultados y motivo: sirve para detectar un reenvio con la misma identidad pero contenido distinto
        return new Normalizado(id, titulo, descripcion, segundos, sev, payload,
                NormalizadorSenal.hash(id, titulo, segundos, payload + "\n" + descripcion), cola, sesion, messageId, remitente, destinatario, asunto, spf, dkim, dmarc,
                puntuacion, simbolos, accionRspamd, accion, codigo, relay, motivo, log, adjuntos);
    }

    private static boolean coherente(String accion, int codigo) {
        return switch (accion) {
            case "RECHAZAR" -> codigo >= 500;
            case "DIFERIR" -> codigo >= 400 && codigo < 500;
            case "DESCONOCIDA" -> true;
            default -> codigo < 300; // ENTREGAR, ADVERTIR, RETENER, DESCARTAR: aceptado por el servidor (2xx)
        };
    }

    /**
     * El gateway envia el asunto en ASCII; un asunto con tildes o enie viaja como palabra codificada RFC 2047 («=?UTF-8?B?...?=») y aqui se guarda ya decodificado
     * (Unicode). Si la codificacion es invalida se conserva el texto recibido, nunca se rechaza el evento por eso.
     */
    public static String decodificarMime(String s) {
        if (s == null || !s.contains("=?")) return s;
        try {
            String d = jakarta.mail.internet.MimeUtility.decodeText(s).strip();
            return d.isEmpty() ? s : d;
        } catch (java.io.UnsupportedEncodingException | RuntimeException e) {
            return s;
        }
    }

    private static String limpio(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String direccion(String s, String codigo) {
        String d = limpio(s);
        if (d == null || d.equals("<>")) return null; // remitente vacio (rebote) o ausente
        if (!DIRECCION.matcher(d).matches()) throw no(codigo);
        return d;
    }

    private static String resultado(String s, String codigo) {
        String r = limpio(s);
        if (r == null) return null;
        r = r.toUpperCase(Locale.ROOT);
        if (!RESULTADOS.contains(r)) throw no(codigo);
        return r;
    }

    private static BigDecimal puntuacion(BigDecimal p, String codigo) {
        if (p == null) return null;
        if (p.abs().compareTo(LIMITE_PUNTUACION) > 0) throw no(codigo);
        return p.setScale(3, RoundingMode.HALF_UP);
    }

    private static String simbolos(List<SimboloRspamd> lista) {
        ArrayNode a = JSON.createArrayNode();
        if (lista == null) return a.toString();
        if (lista.size() > MAX_SIMBOLOS) throw no("DEMASIADOS_SIMBOLOS");
        for (SimboloRspamd s : lista) {
            if (s == null || s.nombre() == null || !SIMBOLO.matcher(s.nombre()).matches()) throw no("SIMBOLO_INVALIDO");
            ObjectNode o = a.addObject().put("nombre", s.nombre());
            BigDecimal p = puntuacion(s.puntuacion(), "SIMBOLO_INVALIDO");
            if (p != null) o.put("puntuacion", p);
        }
        return a.toString();
    }

    private static List<Adjunto> adjuntos(List<AdjuntoCorreo> lista) {
        List<Adjunto> out = new ArrayList<>();
        if (lista == null) return out;
        if (lista.size() > MAX_ADJUNTOS) throw no("DEMASIADOS_ADJUNTOS");
        for (AdjuntoCorreo a : lista) {
            if (a == null) throw no("ADJUNTO_INVALIDO");
            String nombre = limpio(a.nombreOriginal());
            if (nombre != null && (nombre.length() > 255 || CONTROL.matcher(nombre).matches())) throw no("ADJUNTO_INVALIDO");
            String mime = limpio(a.mime());
            if (mime != null && !MIME.matcher(mime).matches()) throw no("ADJUNTO_INVALIDO");
            if (a.tamanoBytes() != null && a.tamanoBytes() < 0) throw no("ADJUNTO_INVALIDO");
            String sha = limpio(a.sha256());
            if (sha != null && !SHA256.matcher(sha).matches()) throw no("ADJUNTO_INVALIDO");
            String normalizado = nombre == null ? null
                    : nombre.substring(Math.max(nombre.lastIndexOf('/'), nombre.lastIndexOf('\\')) + 1).replaceAll("[^A-Za-z0-9._-]", "_");
            out.add(new Adjunto(nombre, normalizado == null || normalizado.isEmpty() ? null : normalizado, mime, a.tamanoBytes(),
                    sha == null ? null : sha.toLowerCase(Locale.ROOT)));
        }
        return out;
    }

    private static String descripcion(String fase, String accion, Integer codigo, String accionRspamd, BigDecimal puntuacion, String spf,
            String dkim, String dmarc, String relay, String motivo) {
        StringBuilder sb = new StringBuilder();
        sb.append("Fase: ").append(fase).append('\n');
        sb.append("Accion SMTP ejecutada: ").append(accion).append(codigo == null ? "" : " (codigo " + codigo + ")").append('\n');
        sb.append("Accion propuesta por Rspamd: ").append(accionRspamd == null ? "no informada" : accionRspamd).append('\n');
        sb.append("Puntuacion Rspamd: ").append(puntuacion == null ? "no informada" : puntuacion.toPlainString()).append('\n');
        sb.append("SPF: ").append(spf == null ? "no informado" : spf).append("; DKIM: ").append(dkim == null ? "no informado" : dkim)
                .append("; DMARC: ").append(dmarc == null ? "no informado" : dmarc).append('\n');
        sb.append("Estado de relay: ").append(relay);
        if (motivo != null) sb.append('\n').append("Motivo tecnico: ").append(motivo);
        return sb.toString();
    }

    /** Resumen tecnico SIN direcciones ni asunto (datos personales): solo identificadores tecnicos y resultados. */
    private static String payload(String fase, String cola, String sesion, String accion, String accionRspamd, String relay,
            BigDecimal puntuacion, List<SimboloRspamd> simbolos, int adjuntos, Integer codigo, String spf, String dkim, String dmarc) {
        ObjectNode o = JSON.createObjectNode().put("origen", "GATEWAY_CORREO").put("fase", fase);
        if (codigo != null) o.put("codigoRespuestaSmtp", codigo);
        if (spf != null) o.put("spf", spf);
        if (dkim != null) o.put("dkim", dkim);
        if (dmarc != null) o.put("dmarc", dmarc);
        if (cola != null) o.put("smtpQueueId", cola);
        if (sesion != null) o.put("smtpSesionId", sesion);
        o.put("accionSmtp", accion);
        if (accionRspamd != null) o.put("accionRspamd", accionRspamd);
        o.put("estadoRelay", relay);
        if (puntuacion != null) o.put("puntuacionRspamd", puntuacion);
        o.put("simbolos", simbolos == null ? 0 : simbolos.size()).put("adjuntos", adjuntos);
        return o.toString();
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
