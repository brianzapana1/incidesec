package com.incidesec.smtp.analisis;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resultado del análisis local de un mensaje (F4). No contiene el asunto ni el texto: solo indicadores, recuentos y
 * huellas, para que el estado de la cola y el registro no copien contenido.
 *
 * @param indicadores indicadores encontrados
 * @param puntuacion  suma de los pesos de los indicadores (propia; no es la puntuación de Rspamd)
 * @param partes      partes MIME recorridas (el mensaje cuenta como una)
 * @param adjuntos    adjuntos encontrados, como mucho {@link AnalizadorMensaje#MAX_ADJUNTOS}
 * @param urls        enlaces http/https contados en las partes de texto (nunca se abren)
 */
public record Analisis(Set<Indicador> indicadores, int puntuacion, int partes, List<Adjunto> adjuntos, int urls, String asunto, String messageId) {

    /** Sin cabeceras de identificacion (asunto y Message-ID no informados). */
    public Analisis(Set<Indicador> indicadores, int puntuacion, int partes, List<Adjunto> adjuntos, int urls) {
        this(indicadores, puntuacion, partes, adjuntos, urls, null, null);
    }

    /**
     * Texto de cabecera apto para viajar como atributo ASCII (unico texto del contenido que llega al backend; visible solo con SENALES_LEER_CONTENIDO). Si ya es ASCII
     * imprimible (incluidas las palabras codificadas RFC 2047) pasa tal cual, recortado; si trae octetos de 8 bit (asunto UTF-8 o Latin-1 sin codificar) se reenvia como
     * palabra codificada UTF-8 en Base64, que el backend decodifica. Sin caracteres de control.
     */
    static String ascii(String v, int max) {
        if (v == null) {
            return null;
        }
        String s = v.strip().replaceAll("\\p{Cntrl}", "");
        if (s.isBlank()) {
            return null;
        }
        if (s.chars().allMatch(c -> c >= 0x20 && c <= 0x7E)) {
            return s.length() > max ? s.substring(0, max) : s;
        }
        byte[] crudo = s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1); // el analizador leyo los octetos como ISO-8859-1
        String texto;
        try {
            texto = java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(crudo)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            texto = s; // no era UTF-8: se toma como Latin-1
        }
        texto = texto.length() > 100 ? texto.substring(0, 100) : texto;
        return "=?UTF-8?B?" + java.util.Base64.getEncoder().encodeToString(texto.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "?=";
    }


    /**
     * @param nombre  nombre de archivo saneado ({@code [A-Za-z0-9._-]}, como mucho 100); vacío si no tenía
     * @param tipo    tipo MIME en minúsculas
     * @param octetos tamaño decodificado
     * @param sha256  huella del contenido decodificado, en hexadecimal en minúsculas
     */
    public record Adjunto(String nombre, String tipo, long octetos, String sha256) {
    }

    public Analisis {
        indicadores = indicadores.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(indicadores));
        adjuntos = List.copyOf(adjuntos);
    }

    /** Huellas de los adjuntos, en orden de aparición. */
    public List<String> adjuntosSha256() {
        return adjuntos.stream().map(Adjunto::sha256).toList();
    }

    /** Atributos {@code analisis.*} para el estado de la cola: valores ASCII sin datos personales del contenido. */
    public Map<String, String> comoAtributos() {
        Map<String, String> a = new LinkedHashMap<>();
        a.put("analisis.indicadores", indicadores.stream().map(Enum::name).sorted().collect(Collectors.joining(",")));
        a.put("analisis.puntuacion", Integer.toString(puntuacion));
        a.put("analisis.partes", Integer.toString(partes));
        a.put("analisis.urls", Integer.toString(urls));
        a.put("analisis.adjuntos", Integer.toString(adjuntos.size()));
        a.put("analisis.adjuntosSha256", String.join(",", adjuntosSha256()));
        a.put("analisis.adjuntosNombres", adjuntos.stream().map(Adjunto::nombre).collect(Collectors.joining(",")));
        String as = ascii(asunto, 600), mi = ascii(messageId, 250);
        if (as != null) {
            a.put("analisis.asunto", as);
        }
        if (mi != null) {
            a.put("analisis.messageId", mi);
        }
        return a;
    }
}
