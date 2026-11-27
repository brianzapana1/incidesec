package com.incidesec.backend.ia.servicio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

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
