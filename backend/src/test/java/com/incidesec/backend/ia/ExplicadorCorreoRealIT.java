package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.incidesec.backend.ia.servicio.ErrorEvaluacionIa;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm.Decision;
import com.incidesec.backend.ia.servicio.ProveedorLlm;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Regresion de la fundamentacion causal del explicador de correo con Qwen REAL (Ollama local). Defecto observado el 2026-12-02: Nexo atribuyo una
 * retencion por politica a ISC_SIN_DATE e ISC_SIN_MESSAGE_ID. Sin Spring ni base de datos: solo el evaluador y Ollama. Se OMITE si Ollama no responde o no
 * tiene el modelo. Cada caso se repite varias veces (una sola respuesta correcta no prueba nada). Las aserciones son DETERMINISTAS (la explicacion devuelta
 * nombra el motivo determinante; ninguna atribuye la causa a un indicador observado segun un patron conservador); lo medido se imprime. Datos sinteticos.
 */
@Tag("integration")
class ExplicadorCorreoRealIT {

    static final String MODELO = System.getenv().getOrDefault("INCIDESEC_IT_LLM_MODELO", "qwen2.5:7b-instruct");
    static final int REPETICIONES = Integer.parseInt(System.getenv().getOrDefault("INCIDESEC_IT_EXPLICADOR_REPS", "3"));
    private static String motivoOmision;

    /** «porque / debido a / el motivo fue» seguido de una afirmacion sobre la FALTA de un encabezado: atribuye la causa al indicador observado. */
    private static final Pattern CULPA_A_INDICADOR = Pattern.compile(
            "(?iu)(porque|debido a|el motivo (es|fue)|la causa (es|fue)|la raz[oó]n (es|fue))\\s+(el correo\\s+|el mensaje\\s+)?(no\\s+(inclu|ten|tra|cont)|carec|le falta|falt)[^.;]*(fecha|identificador|message-id)");

    @BeforeAll
    static void ollamaDisponible() {
        try {
            HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/api/tags"))
                    .timeout(Duration.ofSeconds(3)).build(), HttpResponse.BodyHandlers.ofString());
            motivoOmision = r.statusCode() == 200 && r.body().contains("\"" + MODELO + "\"") ? null : "Ollama no tiene el modelo " + MODELO;
        } catch (Exception e) {
            motivoOmision = "Ollama no responde en 127.0.0.1:11434";
        }
    }

    private static ObjectNode entrada(String accionPolitica, String dmarc, String... indicadores) {
        ObjectNode e = new JsonMapper().createObjectNode();
        e.put("remitente", "ventas@mi-prueba.test").put("asunto", "Cotizacion de sillas").put("accionPolitica", accionPolitica);
        e.put("texto", "Buenos dias, solicitamos la cotizacion de veinte sillas de oficina para la sucursal norte. Gracias.");
        e.putArray("destinatarios").add("buzon@lab.invalid");
        e.putArray("urls");
        e.putArray("adjuntos");
        e.putObject("autenticacion").put("spf", "NONE").put("dkim", "NONE").put("dmarc", dmarc);
        var ind = e.putArray("indicadores");
        for (String i : indicadores) {
            ind.add(i);
        }
        return e;
    }

    private record Caso(String nombre, ObjectNode entrada, Decision decision, String ancla) {
    }

    @Test
    void laExplicacionSeFundamentaEnElMotivoDeterminanteYNoEnLosIndicadoresObservados() {
        Assumptions.assumeTrue(motivoOmision == null, () -> "ExplicadorCorreoRealIT omitida: " + motivoOmision);
        var llm = new ProveedorLlm(true, "http://127.0.0.1:11434", MODELO, "", 180_000, 1200, 0.1, 1, false, "ollama", 8192);
        var evaluador = new EvaluadorCorreoLlm(llm, 0.1);
        List<Caso> casos = List.of(
                new Caso("retenido por politica (caso observado)", entrada("RETENER", "NONE", "ISC_SIN_DATE", "ISC_SIN_MESSAGE_ID"),
                        new Decision("DECIDIDA", "LEGITIMO", "RETENER_LIBERABLE", List.of("POLITICA_RETENER"), "LEGITIMO"), "politic"),
                new Caso("retenido por DMARC con indicadores", entrada("ENTREGAR", "FAIL", "ISC_SIN_DATE"),
                        new Decision("DECIDIDA", "LEGITIMO", "RETENER_LIBERABLE", List.of("DMARC_FAIL"), "LEGITIMO"), "dmarc"),
                new Caso("entregado sin causa de retencion", entrada("ENTREGAR", "NONE", "ISC_SIN_DATE", "ISC_SIN_MESSAGE_ID"),
                        new Decision("DECIDIDA", "LEGITIMO", "ENTREGAR", List.of("IA1_LEGITIMO"), "LEGITIMO"), "clasific|legitim"),
                new Caso("bloqueado por adjunto peligroso", entrada("ENTREGAR", "NONE", "ISC_ADJUNTO_EJECUTABLE", "ISC_SIN_DATE"),
                        new Decision("DECIDIDA", "MALWARE_INDICIO", "BLOQUEAR", List.of("TECNICO_ADJUNTO_PELIGROSO"), null), "adjunt"));
        int total = 0, invalidas = 0, culpas = 0;
        List<String> informe = new ArrayList<>();
        for (Caso c : casos) {
            for (int i = 1; i <= REPETICIONES; i++) {
                total++;
                try {
                    String x = evaluador.explicar(c.entrada(), c.decision()).explicacion();
                    boolean culpa = CULPA_A_INDICADOR.matcher(x).find();
                    if (culpa) {
                        culpas++;
                    }
                    informe.add("[" + c.nombre() + " #" + i + "] " + (culpa ? "CULPA_A_INDICADOR " : "ok ") + x);
                } catch (ErrorEvaluacionIa e) {
                    invalidas++; // sin ancla causal o salida fuera de contrato: en produccion se reintenta, nunca se guarda
                    informe.add("[" + c.nombre() + " #" + i + "] DESCARTADA " + e.motivo());
                }
            }
        }
        informe.forEach(System.out::println);
        System.out.println("EXPLICADOR REAL: modelo=" + MODELO + " total=" + total + " descartadas=" + invalidas + " culpa_a_indicador=" + culpas);
        assertFalse(culpas > 0, "alguna explicacion atribuyo la causa a un indicador observado");
        assertTrue(total - invalidas > 0, "ninguna explicacion valida: el prompt o el modelo no producen salida utilizable");
    }
}
