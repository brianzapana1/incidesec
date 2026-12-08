package com.incidesec.backend.ia.servicio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.incidesec.backend.ia.servicio.ProveedorLlm.Mensaje;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Evaluador de correo de Nexo (F8, doc 22 sec. 5.5): el LLM local clasifica UN correo y cita sus indicios. Sin herramientas, sin streaming, con
 * temperatura baja. El contenido del correo viaja entre marcas con un identificador aleatorio por llamada (no se puede falsificar el cierre) y se
 * declara dato no confiable (backend/src/main/resources/ia/evaluador-correo-v1.txt). La salida se valida en Java: claves y enumerados exactos, cada
 * cita debe ser subcadena literal de lo enviado (si no, se descarta), una categoria de riesgo sin indicios citados pasa a INCIERTO y una salida
 * que no se puede analizar es un ERROR (SALIDA_INVALIDA) que se reintenta, nunca se interpreta. Nunca registra el cuerpo ni la respuesta.
 */
@Component
public class EvaluadorCorreoLlm {

    public static final String VERSION_INSTRUCCIONES = "evaluador-correo-v1";
    static final Set<String> CATEGORIAS = Set.of("LEGITIMO", "SPAM", "PHISHING", "MALWARE_INDICIO", "INCIERTO");
    static final Set<String> TIPOS = Set.of("URL", "REMITENTE", "ADJUNTO", "TEXTO", "AUTENTICACION");
    static final int MAX_CITA = 200, MAX_EXPLICACION = 400, MAX_INDICADORES = 20, MAX_TEXTO_ENVIADO = 12_000, MAX_SALIDA = 8_000;
    private static final Logger log = LoggerFactory.getLogger(EvaluadorCorreoLlm.class);
    private static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final SecureRandom AZAR = new SecureRandom();

    public record Indicador(String tipo, String cita) {
    }

    /** modelo: el modelo que respondio el proveedor. */
    public record EvaluacionLlm(String categoria, List<Indicador> indicadores, String explicacion, String modelo) {
    }

    private final ProveedorLlm llm;
    private final double temperatura;
    private final String instrucciones;

    public EvaluadorCorreoLlm(ProveedorLlm llm, @Value("${incidesec.correo.evaluacion.llm-temperatura:0.1}") double temperatura) {
        this.llm = llm;
        this.temperatura = Math.max(0.0, Math.min(temperatura, 0.5));
        try {
            this.instrucciones = new String(new ClassPathResource("ia/" + VERSION_INSTRUCCIONES + ".txt").getContentAsByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Falta el recurso de instrucciones del evaluador de correo.");
        }
    }

    /** entrada: el jsonb de evaluaciones_correo.entrada (datos NO confiables). clasificacion: lo que respondio el clasificador (contexto informativo; null si fallo). */
    public EvaluacionLlm evaluar(JsonNode entrada, ClasificacionCorreo clasificacion) {
        byte[] azar = new byte[12];
        AZAR.nextBytes(azar);
        String nonce = HexFormat.of().formatHex(azar);
        String inicio = "<<<DATOS_NO_CONFIABLES_" + nonce + ">>>";
        String fin = "<<<FIN_DATOS_NO_CONFIABLES_" + nonce + ">>>";
        String datos = bloqueDatos(entrada);
        String sistema = instrucciones.replace("{{INICIO}}", inicio).replace("{{FIN}}", fin);
        String usuario = contexto(entrada, clasificacion) + "\n" + inicio + "\n" + datos + "\n" + fin + "\n";
        ProveedorLlm.Generacion g;
        try {
            g = llm.generar(List.of(new Mensaje("system", sistema), new Mensaje("user", usuario)), temperatura);
        } catch (ApiException e) {
            log.warn("evaluador de correo: el LLM no respondio ({})", e.getCodigo()); // sin cuerpo ni respuesta
            throw new ErrorEvaluacionIa(switch (e.getCodigo()) {
                case "LLM_RESPUESTA_INVALIDA" -> ErrorEvaluacionIa.SALIDA_INVALIDA;
                case "LLM_OCUPADO" -> ErrorEvaluacionIa.OCUPADA;
                default -> ErrorEvaluacionIa.NO_DISPONIBLE;
            });
        }
        EvaluacionLlm r = validar(g.texto(), datos);
        return new EvaluacionLlm(r.categoria(), r.indicadores(), r.explicacion(), g.modelo());
    }

    // ---------------------------------------------------------------------------------------------- explicacion (motor-correo-v2)

    public static final String VERSION_EXPLICADOR = "explicador-correo-v2";
    static final int MAX_EXPLICACION_V2 = 600, MAX_RECOMENDACION = 200, MAX_RECOMENDACIONES = 3;

    /** La decision YA TOMADA por el motor determinista (hechos para Nexo; no es una entrada que pueda cambiar). ia1Categoria null = IA 1 se abstuvo o fallo. */
    public record Decision(String estado, String categoria, String veredicto, List<String> motivos, String ia1Categoria) {
    }

    public record Explicacion(String explicacion, List<String> recomendaciones, String modelo) {
    }

    private String instruccionesExplicador;

    /**
     * Pide a Nexo que EXPLIQUE una decision ya tomada. No devuelve categoria ni veredicto: no puede alterarlos. Los fallos (modelo ocupado = OCUPADA, error,
     * salida invalida) se señalan con {@link ErrorEvaluacionIa} y el proceso que lo llama reintenta sin afectar a la decision operativa.
     */
    public Explicacion explicar(JsonNode entrada, Decision decision) {
        if (instruccionesExplicador == null) {
            try {
                instruccionesExplicador = new String(new ClassPathResource("ia/" + VERSION_EXPLICADOR + ".txt").getContentAsByteArray(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException("Falta el recurso de instrucciones del explicador de correo.");
            }
        }
        byte[] azar = new byte[12];
        AZAR.nextBytes(azar);
        String nonce = HexFormat.of().formatHex(azar);
        String inicio = "<<<DATOS_NO_CONFIABLES_" + nonce + ">>>", fin = "<<<FIN_DATOS_NO_CONFIABLES_" + nonce + ">>>";
        String sistema = instruccionesExplicador.replace("{{INICIO}}", inicio).replace("{{FIN}}", fin);
        String usuario = contextoDecision(entrada, decision) + "\n" + inicio + "\n" + bloqueDatos(entrada) + "\n" + fin + "\n";
        ProveedorLlm.Generacion g;
        try {
            g = llm.generar(List.of(new Mensaje("system", sistema), new Mensaje("user", usuario)), temperatura);
        } catch (ApiException e) {
            log.warn("explicador de correo: el LLM no respondio ({})", e.getCodigo()); // sin cuerpo ni respuesta
            throw new ErrorEvaluacionIa(switch (e.getCodigo()) {
                case "LLM_RESPUESTA_INVALIDA" -> ErrorEvaluacionIa.SALIDA_INVALIDA;
                case "LLM_OCUPADO" -> ErrorEvaluacionIa.OCUPADA;
                default -> ErrorEvaluacionIa.NO_DISPONIBLE;
            });
        }
        Explicacion x = validarExplicacion(g.texto());
        exigirAnclaCausal(x.explicacion(), decision.motivos());
        return new Explicacion(x.explicacion(), x.recomendaciones(), g.modelo());
    }

    /** Motivos que registra {@code MotorCorreoV2} y su frase en lenguaje llano. Un codigo desconocido se muestra tal cual (no se inventa su significado). */
    static final Map<String, String> FRASES_MOTIVO = Map.ofEntries(
            Map.entry("TECNICO_ADJUNTO_PELIGROSO", "el servidor detecto un adjunto de tipo peligroso (regla tecnica obligatoria)"),
            Map.entry("POLITICA_RETENER", "la politica de la organizacion pide retener este mensaje"),
            Map.entry("DMARC_FAIL", "la comprobacion DMARC del remitente fallo"),
            Map.entry("IA1_PHISHING", "el clasificador estadistico (IA 1) lo clasifico como phishing"),
            Map.entry("IA1_SPAM", "el clasificador estadistico (IA 1) lo clasifico como spam"),
            Map.entry("IA1_LEGITIMO", "el clasificador estadistico (IA 1) lo clasifico como legitimo"),
            Map.entry("ABSTENCION", "el clasificador se abstuvo por falta de certeza"),
            Map.entry("MODELO_NO_VALIDADO", "el modelo clasificador aun no esta validado"),
            Map.entry("ENTRADA_INCOMPLETA", "el analisis tecnico quedo incompleto o el mensaje fue truncado"),
            Map.entry("SALIDA_INVALIDA", "el clasificador no entrego una respuesta valida"),
            Map.entry("ENTREGA_ABSTENCION_RIESGO_BAJO", "el clasificador se abstuvo, pero no hay indicadores tecnicos de riesgo, la autenticacion no fallo y ninguna clase de amenaza tiene un puntaje relevante: la politica segura permitio entregarlo"),
            Map.entry("IA1_PHISHING_PILOTO", "el clasificador asistido (en uso controlado, aun sin validar) sospecho phishing y el mensaje se retuvo de forma preventiva para revision humana; no es una amenaza confirmada"),
            Map.entry("IA1_SPAM_PILOTO", "el clasificador asistido (en uso controlado, aun sin validar) sospecho correo no deseado y el mensaje se retuvo de forma preventiva para revision humana"),
            Map.entry("SOSPECHA_SOSPECHOSO", "hay indicios tecnicos de sospecha moderada en el mensaje"),
            Map.entry("SOSPECHA_ALTA", "hay indicios tecnicos de sospecha alta en el mensaje"));

    /** Raices que la explicacion debe nombrar para anclarse en el motivo determinante (comprobacion determinista; minusculas, sin tildes). */
    private static final Map<String, Pattern> ANCLAS_MOTIVO = Map.ofEntries(
            Map.entry("TECNICO_ADJUNTO_PELIGROSO", Pattern.compile("adjunt")),
            Map.entry("POLITICA_RETENER", Pattern.compile("politic")),
            Map.entry("DMARC_FAIL", Pattern.compile("dmarc")),
            Map.entry("IA1_PHISHING", Pattern.compile("clasific|phishing")),
            Map.entry("IA1_SPAM", Pattern.compile("clasific|spam")),
            Map.entry("IA1_LEGITIMO", Pattern.compile("clasific|legitim")),
            Map.entry("ABSTENCION", Pattern.compile("certeza|abstu")),
            Map.entry("MODELO_NO_VALIDADO", Pattern.compile("validad")),
            Map.entry("ENTRADA_INCOMPLETA", Pattern.compile("incomplet|trunc")),
            Map.entry("SALIDA_INVALIDA", Pattern.compile("respuesta|valid")),
            Map.entry("ENTREGA_ABSTENCION_RIESGO_BAJO", Pattern.compile("abstu|certeza|riesgo|entreg")),
            Map.entry("IA1_PHISHING_PILOTO", Pattern.compile("phishing|sospech|preventiv")),
            Map.entry("IA1_SPAM_PILOTO", Pattern.compile("spam|no deseado|sospech|preventiv")),
            Map.entry("SOSPECHA_SOSPECHOSO", Pattern.compile("indicio|sospech")),
            Map.entry("SOSPECHA_ALTA", Pattern.compile("indicio|sospech")));

    /**
     * Hechos de IncideSec (no del correo), con JERARQUIA CAUSAL explicita: el MOTIVO DETERMINANTE (lo que registra el motor) es la unica causa de la accion;
     * los indicadores ISC_* y la accion de la politica son OBSERVACIONES que no se presentan como causa (defecto observado el 2026-12-02: Nexo atribuyo la
     * retencion a ISC_SIN_DATE e ISC_SIN_MESSAGE_ID cuando el motivo determinante era POLITICA_RETENER).
     */
    static String contextoDecision(JsonNode entrada, Decision d) {
        StringBuilder sb = new StringBuilder("DECISION DE INCIDESEC (hecho; no la discutas ni la cambies):\n");
        boolean retenidaPorPolitica = "INCIERTA".equals(d.estado()) && d.motivos().contains("ABSTENCION") && d.motivos().contains("POLITICA_RETENER");
        String estadoPilotoOEntrega = null;
        if ("RETENER_LIBERABLE".equals(d.veredicto()) && (d.motivos().contains("IA1_PHISHING_PILOTO") || d.motivos().contains("IA1_SPAM_PILOTO"))) {
            estadoPilotoOEntrega = "RETENIDO de forma PREVENTIVA y liberable por una persona autorizada, porque el clasificador asistido (en uso controlado, aun sin validar) sospecho "
                    + (d.motivos().contains("IA1_PHISHING_PILOTO") ? "phishing" : "correo no deseado") + "; es una SOSPECHA, no una amenaza confirmada (la categoria INCIERTO es solo la representacion interna de esta retencion)";
        } else if ("ENTREGAR".equals(d.veredicto()) && d.motivos().contains("ENTREGA_ABSTENCION_RIESGO_BAJO")) {
            estadoPilotoOEntrega = "ENTREGADO: el clasificador se abstuvo, pero no hubo indicadores tecnicos de riesgo ni fallo de autenticacion ni un puntaje relevante de phishing o spam; la abstencion no es evidencia de amenaza";
        }
        sb.append("- Estado: ").append(estadoPilotoOEntrega != null ? estadoPilotoOEntrega : retenidaPorPolitica ? "RETENIDO por la politica de la organizacion para revision humana (la categoria del mensaje sigue incierta porque la IA no tuvo certeza; no es un ataque confirmado; una persona autorizada decide si se libera)\n" : "INCIERTA".equals(d.estado()) ? "SIN DECISION por falta de certeza (el mensaje no se entrega solo ni es un ataque; queda en Correo retenido como Incierta: requiere revision y una persona autorizada decide si se libera)" : "DECIDIDA").append('\n');
        sb.append("- Categoria asignada: ").append(d.categoria() == null ? "ninguna" : d.categoria()).append('\n');
        sb.append("- Accion operativa: ").append(d.veredicto() == null ? "ninguna (queda en revision humana)" : d.veredicto()).append('\n');
        sb.append("- MOTIVO DETERMINANTE (es la UNICA causa de la accion operativa; presentalo como la causa):\n");
        if (d.motivos().isEmpty()) {
            sb.append("  * no hay motivo registrado\n");
        }
        for (String m : d.motivos()) {
            sb.append("  * ").append(m).append(": ").append(FRASES_MOTIVO.getOrDefault(m, "motivo registrado por IncideSec")).append('\n');
        }
        if (d.motivos().contains("ABSTENCION") && d.motivos().contains("POLITICA_RETENER")) {
            sb.append("- PRECEDENCIA (explicala con estas ideas): la inteligencia artificial NO pudo determinar con suficiente certeza la categoria del mensaje (sigue siendo incierta); ")
                    .append("sin embargo la politica de la organizacion establece que estos mensajes deben retenerse, y por eso el motor determinista decidio retenerlo para revision humana. ")
                    .append("La causa de la retencion es la politica, no un ataque confirmado ni una clasificacion de la IA. No digas que falta una decision: la decision es retener.\n");
        }
        sb.append("- Clasificador estadistico (IA 1): ").append(d.ia1Categoria() == null ? "se abstuvo o no estuvo disponible" : "categoria " + d.ia1Categoria())
                .append(" (contexto: solo es causa si figura arriba como motivo determinante)\n");
        List<String> isc = new ArrayList<>();
        entrada.path("indicadores").forEach(i -> isc.add(i.asString("")));
        sb.append("- OBSERVACIONES TECNICAS (NO son la causa de la accion operativa; no las presentes como motivo; si las mencionas, di que son datos observados): ")
                .append("indicadores del servidor SMTP = ").append(isc.isEmpty() ? "ninguno" : String.join(", ", isc))
                .append("; accion de la politica de la organizacion = ").append(entrada.path("accionPolitica").asString("?")).append('\n');
        return sb.toString();
    }

    /**
     * Comprobacion determinista de fundamentacion: la explicacion debe nombrar al menos uno de los motivos determinantes (por su raiz: politica, DMARC,
     * adjunto, clasificador...). Sin esa ancla se descarta como SALIDA_INVALIDA y se reintenta. No prueba que el texto sea correcto, solo que no ignora la causa.
     */
    static void exigirAnclaCausal(String explicacion, List<String> motivos) {
        List<Pattern> anclas = motivos.stream().map(ANCLAS_MOTIVO::get).filter(java.util.Objects::nonNull).toList();
        if (anclas.isEmpty()) {
            return; // motivos desconocidos: no se puede comprobar sin inventar una regla
        }
        String t = java.text.Normalizer.normalize(explicacion, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
        if (anclas.stream().noneMatch(p -> p.matcher(t).find())) {
            throw invalida();
        }
    }

    /** Validacion estricta de la salida del explicador (testeable sin LLM): claves exactas, longitudes y sin caracteres de control. */
    static Explicacion validarExplicacion(String salida) {
        String s = salida == null ? "" : salida.strip();
        if (s.startsWith("```")) {
            s = s.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("\\s*```$", "").strip();
        }
        if (s.isEmpty() || s.length() > MAX_SALIDA) throw invalida();
        JsonNode n;
        try {
            n = JSON.readTree(s);
        } catch (JacksonException e) {
            throw invalida();
        }
        if (n == null || !n.isObject() || n.size() != 2 || !n.has("explicacion") || !n.has("recomendaciones")) throw invalida();
        JsonNode exp = n.path("explicacion"), rec = n.path("recomendaciones");
        if (!exp.isString() || exp.asString().isBlank() || exp.asString().length() > MAX_EXPLICACION_V2 || tieneControl(exp.asString())
                || !rec.isArray() || rec.size() > MAX_RECOMENDACIONES) {
            throw invalida();
        }
        List<String> recs = new ArrayList<>();
        for (JsonNode r : rec) {
            if (!r.isString() || r.asString().isBlank() || r.asString().length() > MAX_RECOMENDACION || tieneControl(r.asString())) throw invalida();
            recs.add(r.asString());
        }
        return new Explicacion(exp.asString(), List.copyOf(recs), null);
    }

    private static boolean tieneControl(String t) {
        return t.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\t');
    }

    /** Contexto TECNICO (de IncideSec, no del correo): indicadores ISC_* con su procedencia y el resultado del clasificador. */
    static String contexto(JsonNode entrada, ClasificacionCorreo c) {
        StringBuilder sb = new StringBuilder("CONTEXTO TECNICO DE INCIDESEC (informativo, no es dato del correo):\n");
        List<String> isc = new ArrayList<>();
        entrada.path("indicadores").forEach(i -> isc.add(i.asString("")));
        sb.append("- Indicadores del servidor SMTP (analisis tecnico local): ").append(isc.isEmpty() ? "ninguno" : String.join(", ", isc)).append('\n');
        sb.append("- Accion de la politica de la organizacion: ").append(entrada.path("accionPolitica").asString("?")).append('\n');
        sb.append("- Clasificador TF-IDF+LinearSVC: ").append(c == null ? "no disponible" : c.abstencion() ? "se abstiene" : "categoria " + c.categoria()).append('\n');
        return sb.toString();
    }

    /** Campos del correo, en texto plano (para que una cita literal sea una subcadena): lo unico que el modelo puede citar. */
    static String bloqueDatos(JsonNode e) {
        StringBuilder sb = new StringBuilder();
        sb.append("REMITENTE: ").append(e.path("remitente").asString("")).append('\n');
        List<String> d = new ArrayList<>();
        e.path("destinatarios").forEach(x -> d.add(x.asString("")));
        sb.append("DESTINATARIOS: ").append(String.join(", ", d)).append('\n');
        sb.append("ASUNTO: ").append(e.path("asunto").asString("")).append('\n');
        JsonNode a = e.path("autenticacion");
        sb.append("AUTENTICACION: SPF=").append(a.path("spf").asString("NONE")).append(" DKIM=").append(a.path("dkim").asString("NONE"))
                .append(" DMARC=").append(a.path("dmarc").asString("NONE")).append('\n');
        sb.append("URLS:\n");
        e.path("urls").forEach(u -> sb.append("- ").append(u.asString("")).append('\n'));
        sb.append("ADJUNTOS:\n");
        e.path("adjuntos").forEach(x -> sb.append("- ").append(x.path("nombre").asString("")).append(" | ").append(x.path("tipo").asString("")).append('\n'));
        String t = e.path("texto").asString("");
        sb.append("TEXTO:\n").append(t.length() > MAX_TEXTO_ENVIADO ? t.substring(0, MAX_TEXTO_ENVIADO) : t);
        return sb.toString();
    }

    /** Validacion estricta de la salida del modelo (testeable sin LLM). {@code datos} es exactamente lo que se le envio como correo. */
    static EvaluacionLlm validar(String salida, String datos) {
        String s = salida == null ? "" : salida.strip();
        if (s.startsWith("```")) { // unica tolerancia: una valla de codigo que envuelve el JSON
            s = s.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("\\s*```$", "").strip();
        }
        if (s.isEmpty() || s.length() > MAX_SALIDA) throw invalida();
        JsonNode n;
        try {
            n = JSON.readTree(s);
        } catch (JacksonException e) {
            throw invalida();
        }
        if (n == null || !n.isObject() || n.size() != 3 || !n.has("categoria") || !n.has("indicadores") || !n.has("explicacion")) throw invalida();
        JsonNode cat = n.path("categoria"), ind = n.path("indicadores"), exp = n.path("explicacion");
        if (!cat.isString() || !CATEGORIAS.contains(cat.asString()) || !ind.isArray() || ind.size() > MAX_INDICADORES || !exp.isString()
                || exp.asString().length() > MAX_EXPLICACION) {
            throw invalida();
        }
        List<Indicador> fundados = new ArrayList<>();
        for (JsonNode i : ind) {
            if (!i.isObject() || i.size() != 2 || !i.path("tipo").isString() || !TIPOS.contains(i.path("tipo").asString()) || !i.path("cita").isString()
                    || i.path("cita").asString().length() > MAX_CITA) {
                throw invalida();
            }
            String cita = i.path("cita").asString();
            if (!cita.isBlank() && datos.contains(cita)) fundados.add(new Indicador(i.path("tipo").asString(), cita)); // si no es subcadena literal, se descarta
        }
        String categoria = cat.asString();
        if (!"LEGITIMO".equals(categoria) && !"INCIERTO".equals(categoria) && fundados.isEmpty()) categoria = "INCIERTO";
        return new EvaluacionLlm(categoria, List.copyOf(fundados), exp.asString(), null);
    }

    private static ErrorEvaluacionIa invalida() {
        return new ErrorEvaluacionIa(ErrorEvaluacionIa.SALIDA_INVALIDA);
    }
}
