package com.incidesec.backend.ia.servicio;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Guias APROBADAS de integraciones (recurso ia/guias-integraciones.json, D-IA-42): Wazuh, agentes, credenciales de servicio, TLS,
 * conectividad, errores del modulo, gateway Postfix/Rspamd, DNS/MX, SPF/DKIM/DMARC y senal frente a incidente. Es documentacion
 * institucional (no datos de ninguna organizacion) y entra en el bloque CONFIABLE del sistema solo cuando la pregunta trata el tema
 * (como maximo MAX_GUIAS, para acotar el contexto). Los enlaces son oficiales y verificados; el modelo no puede citar otros.
 */
record GuiasIntegracion(String verificadas, List<Guia> guias) {

    record Enlace(String titulo, String url) {
    }

    record Guia(String id, Pattern patron, String es, String en, List<Enlace> enlaces) {
    }

    static final int MAX_GUIAS = 3;
    static final int MAX_TEXTO = 900;
    /** Solo sitios oficiales verificados (documentacion del fabricante y RFC). */
    private static final Set<String> SITIOS = Set.of("documentation.wazuh.com", "docs.rspamd.com", "www.rfc-editor.org");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    static final GuiasIntegracion GUIAS = cargar();

    static GuiasIntegracion cargar() {
        try (var in = GuiasIntegracion.class.getResourceAsStream("/ia/guias-integraciones.json")) {
            if (in == null) throw new IllegalStateException("Falta el recurso ia/guias-integraciones.json");
            JsonNode n = JSON.readTree(in);
            List<Guia> guias = new ArrayList<>();
            for (JsonNode g : n.path("guias")) {
                List<Enlace> enlaces = new ArrayList<>();
                for (JsonNode e : g.path("enlaces")) {
                    String url = e.path("url").asString("");
                    java.net.URI u = java.net.URI.create(url);
                    if (!"https".equals(u.getScheme()) || !SITIOS.contains(u.getHost()) || e.path("titulo").asString("").isBlank()) {
                        throw new IllegalStateException("ia/guias-integraciones.json: enlace no oficial o invalido en " + g.path("id").asString(""));
                    }
                    enlaces.add(new Enlace(e.get("titulo").asString(), url));
                }
                Guia guia = new Guia(g.path("id").asString(""), Pattern.compile(g.path("patron").asString("")), g.path("es").asString(""),
                        g.path("en").asString(""), List.copyOf(enlaces));
                for (String t : List.of(guia.id(), guia.es(), guia.en())) {
                    if (t.isBlank() || t.length() > MAX_TEXTO || t.contains("\n")) throw new IllegalStateException("ia/guias-integraciones.json incompleta: " + guia.id());
                }
                guias.add(guia);
            }
            if (guias.isEmpty()) throw new IllegalStateException("ia/guias-integraciones.json sin guias");
            return new GuiasIntegracion(n.path("verificadas").asString(""), List.copyOf(guias));
        } catch (java.io.IOException | IllegalArgumentException e) {
            throw new IllegalStateException("ia/guias-integraciones.json ilegible");
        }
    }

    /** Guias pertinentes a la pregunta; en la pantalla de fuentes, el asistente de conexion aunque la pregunta no lo nombre. */
    List<Guia> pertinentes(String pregunta, String pantalla) {
        List<Guia> r = new ArrayList<>();
        for (Guia g : guias) if (r.size() < MAX_GUIAS && g.patron().matcher(pregunta).find()) r.add(g);
        if (r.isEmpty() && "FUENTES".equals(pantalla)) guias.stream().filter(g -> g.id().equals("wazuh_asistente")).findFirst().ifPresent(r::add);
        return r;
    }

    /** Bloque confiable para el mensaje de sistema, o "" si ninguna guia aplica. */
    String bloque(String pregunta, String pantalla, boolean en) {
        List<Guia> sel = pertinentes(pregunta == null ? "" : pregunta, pantalla);
        if (sel.isEmpty()) return "";
        StringBuilder t = new StringBuilder(en
                ? "APPROVED INTEGRATION GUIDES (institutional documentation, not data of any organization; links verified on " + verificadas + "). "
                        + "Use them to guide the user; cite ONLY these links, written as plain text (no Markdown links), never others; IncideSec and you do not install, configure or change Wazuh, "
                        + "the mail gateway or DNS, and you never ask for passwords, tokens or keys:\n"
                : "GUIAS APROBADAS DE INTEGRACIONES (documentacion institucional, no son datos de ninguna organizacion; enlaces verificados el " + verificadas + "). "
                        + "Usalas para orientar; cita SOLO estos enlaces, escritos como texto plano (sin enlaces Markdown), nunca otros; ni IncideSec ni tu instalan, configuran ni cambian Wazuh, el gateway de "
                        + "correo ni el DNS, y nunca pides contrasenas, tokens ni claves:\n");
        for (Guia g : sel) {
            t.append("- ").append(en ? g.en() : g.es());
            // texto plano "titulo: url": la interfaz no convierte en enlace nada que escriba el modelo (TextoMarkdown)
            for (Enlace e : g.enlaces()) t.append(" | ").append(e.titulo()).append(": ").append(e.url());
            t.append('\n');
        }
        return t.toString();
    }
}
