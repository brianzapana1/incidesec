package com.incidesec.backend.riesgos.servicio;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.incidesec.backend.ia.servicio.ProveedorLlm;
import com.incidesec.backend.ia.servicio.ProveedorLlm.Mensaje;
import com.incidesec.backend.riesgos.perfil.ResumenPerfil;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.RespuestaRequest;

/**
 * MIDE por causa por que el validador de la explicacion del perfil rechaza la salida de Qwen REAL (hallazgo HM-07 del 2026-12-02: «El modelo devolvio una respuesta vacia o no valida;
 * no se guardo nada»). Cada intento es UNA llamada sin reintentos ni correccion, con el mismo prompt y contexto que {@link PerfilNexoService#explicar}; se clasifica con
 * {@link PerfilNexoService#causaRechazo}. No cambia ni relaja ningun validador. Se OMITE si Ollama no responde. Datos sinteticos; el texto libre usado es inventado.
 * Resultado en target/perfil-nexo-diagnostico.md.
 */
@Tag("integration")
class PerfilNexoDiagnosticoRealIT {

    static final String MODELO = System.getenv().getOrDefault("INCIDESEC_IT_LLM_MODELO", "qwen2.5:7b-instruct");
    static final int REPETICIONES = Integer.parseInt(System.getenv().getOrDefault("INCIDESEC_IT_PERFIL_REPS", "3"));
    private static String motivoOmision;

    @BeforeAll
    static void ollamaDisponible() {
        try {
            HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/api/tags")).timeout(Duration.ofSeconds(3)).build(),
                    HttpResponse.BodyHandlers.ofString());
            motivoOmision = r.statusCode() == 200 && r.body().contains("\"" + MODELO + "\"") ? null : "Ollama no tiene el modelo " + MODELO;
        } catch (Exception e) {
            motivoOmision = "Ollama no responde en 127.0.0.1:11434";
        }
    }

    private final PerfilRiesgoService perfil = new PerfilRiesgoService();

    /** Recorrido completo: elige la opcion por indice (acotado) en las cerradas y el texto dado en las abiertas. */
    private PerfilRequest recorrido(int opcion, String textoLibre) {
        Map<String, RespuestaRequest> m = new HashMap<>();
        for (int i = 0; i < 25; i++) {
            var r = perfil.recorrido(new PerfilRequest(m));
            if (r.completo()) {
                return new PerfilRequest(m);
            }
            var it = r.items().stream().filter(x -> x.posicion().equals(r.siguiente())).findFirst().orElseThrow();
            m.put(it.posicion(), it.tipo().equals("TEXTO") ? new RespuestaRequest(it.varianteId(), List.of(), textoLibre)
                    : new RespuestaRequest(it.varianteId(), List.of(it.opciones().get(Math.min(opcion, it.opciones().size() - 1))), null));
        }
        throw new AssertionError("recorrido sin terminar");
    }

    private static String fragmento(String texto) {
        var m = PerfilNexoService.NIVEL.matcher(texto);
        return m.find() ? "[" + m.group().replace((char) 10, (char) 32) + "]" : "?";
    }

    @Test
    void midePorCausaLosRechazosDelValidadorConQwenReal() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "PerfilNexoDiagnosticoRealIT omitida: " + motivoOmision);
        var llm = new ProveedorLlm(true, "http://127.0.0.1:11434", MODELO, "", 180_000, 1200, 0.3, 1, false, "ollama", 8192);
        Map<String, Integer> causas = new TreeMap<>();
        StringBuilder md = new StringBuilder("# Rechazos del validador por causa (Qwen real, una llamada por intento, sin reintentos)\n\nModelo: " + MODELO + ".\n");
        int total = 0, validas = 0;
        for (String idioma : new String[] { "es", "en" }) {
            for (int opcion = 0; opcion < 4; opcion++) {
                for (int rep = 1; rep <= REPETICIONES; rep++) {
                    var req = recorrido(opcion, "Texto libre sintetico de prueba");
                    var resumen = perfil.resumen(req);
                    Map<String, com.incidesec.backend.riesgos.perfil.RecorridoPerfil.Respuesta> r = PerfilRiesgoService.convertir(req);
                    String contexto = PerfilNexoService.contexto(resumen.dimensiones().stream().map(d -> new ResumenPerfil.Dimension(d.dimension(), d.evaluable(), d.declarado())).toList(), r,
                            resumen.orientaciones());
                    String inicio = "<<<DATOS_diagnostico>>>", fin = "<<<FIN_DATOS_diagnostico>>>";
                    var g = llm.generar(List.of(new Mensaje("system", PerfilNexoService.instrucciones(inicio, fin, "en".equals(idioma))),
                            new Mensaje("user", inicio + "\n" + contexto + "\n" + fin + "\n")), 0.2);
                    String causa = PerfilNexoService.causaRechazo(g.texto());
                    total++;
                    if (causa == null) {
                        validas++;
                    }
                    causas.merge(causa == null ? "VALIDA" : causa, 1, Integer::sum);
                    md.append("\n- idioma=").append(idioma).append(" opcion=").append(opcion).append(" rep=").append(rep).append(" causa=").append(causa == null ? "VALIDA" : causa)
                            .append(" longitud=").append(g.texto() == null ? 0 : g.texto().length()).append(" tokens_salida=").append(g.tokensSalida()).append(" fin=").append(g.fin())
                            .append(" fragmento=").append(causa != null && causa.equals("NIVEL_DE_RIESGO") ? fragmento(g.texto()) : "-");
                }
            }
        }
        md.append("\n\nTotal: ").append(total).append(" intentos; validas ").append(validas).append("; por causa: ").append(causas).append('\n');
        Files.writeString(Path.of("target", "perfil-nexo-diagnostico.md"), md.toString(), StandardCharsets.UTF_8);
        System.out.println("PERFIL-NEXO DIAGNOSTICO modelo=" + MODELO + " total=" + total + " validas=" + validas + " causas=" + causas);
        assertTrue(total > 0);
    }

    /** Tasa de fallo de extremo a extremo de explicar() (con sus reintentos): lo que ve la persona. Se mide antes y despues de cada correccion. */
    @Test
    void tasaDeFalloDeExplicarDeExtremoAExtremo() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "PerfilNexoDiagnosticoRealIT omitida: " + motivoOmision);
        var llm = new ProveedorLlm(true, "http://127.0.0.1:11434", MODELO, "", 180_000, 1200, 0.3, 1, false, "ollama", 8192);
        var nexo = new PerfilNexoService(llm, perfil);
        int total = 0, fallos = 0;
        StringBuilder md = new StringBuilder("# explicar() de extremo a extremo (Qwen real)\n");
        for (String idioma : new String[] { "es", "en" }) {
            for (int opcion = 0; opcion < 4; opcion++) {
                for (int rep = 1; rep <= REPETICIONES; rep++) {
                    total++;
                    try {
                        nexo.explicar(new com.incidesec.backend.riesgos.web.dto.PerfilDtos.ExplicacionRequest(recorrido(opcion, "Texto libre sintetico de prueba"), idioma, true));
                    } catch (com.incidesec.backend.seguridad.web.ApiException e) {
                        fallos++;
                        md.append("\n- FALLO idioma=").append(idioma).append(" opcion=").append(opcion).append(" rep=").append(rep).append(" codigo=").append(e.getCodigo());
                    }
                }
            }
        }
        md.append("\n\nTotal ").append(total).append("; fallos que veria la persona ").append(fallos).append(".\n");
        Files.writeString(Path.of("target", "perfil-nexo-extremo-a-extremo.md"), md.toString(), StandardCharsets.UTF_8);
        System.out.println("PERFIL-NEXO EXTREMO-A-EXTREMO modelo=" + MODELO + " total=" + total + " fallos=" + fallos);
        assertTrue(total > 0);
    }

    /** Traza cada intento (hasta 6) con el recordatorio de la causa anterior, en un perfil que suele fallar: que frase vuelve a escribir el modelo. */
    @Test
    void trazaDeReintentosEnUnPerfilQueFalla() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "PerfilNexoDiagnosticoRealIT omitida: " + motivoOmision);
        var llm = new ProveedorLlm(true, "http://127.0.0.1:11434", MODELO, "", 180_000, 1200, 0.3, 1, false, "ollama", 8192);
        var req = recorrido(1, "Texto libre sintetico de prueba");
        var resumen = perfil.resumen(req);
        Map<String, com.incidesec.backend.riesgos.perfil.RecorridoPerfil.Respuesta> r = PerfilRiesgoService.convertir(req);
        String contexto = PerfilNexoService.contexto(resumen.dimensiones().stream().map(d -> new ResumenPerfil.Dimension(d.dimension(), d.evaluable(), d.declarado())).toList(), r,
                resumen.orientaciones());
        String inicio = "<<<DATOS_traza>>>", fin = "<<<FIN_DATOS_traza>>>";
        StringBuilder md = new StringBuilder("# Traza de reintentos (es, opcion 1)\n");
        for (int rep = 1; rep <= 3; rep++) {
            String recordatorio = "";
            for (int intento = 1; intento <= 6; intento++) {
                var g = llm.generar(List.of(new Mensaje("system", PerfilNexoService.instrucciones(inicio, fin, false) + recordatorio),
                        new Mensaje("user", inicio + "\n" + contexto + "\n" + fin + "\n")), 0.2);
                String causa = PerfilNexoService.causaRechazo(g.texto());
                md.append("\n- rep=").append(rep).append(" intento=").append(intento).append(" causa=").append(causa == null ? "VALIDA" : causa)
                        .append(" fragmento=").append("NIVEL_DE_RIESGO".equals(causa) ? fragmento(g.texto()) : "-");
                if (causa == null) {
                    break;
                }
                recordatorio = PerfilNexoService.recordatorio(causa, g.texto(), false);
            }
        }
        Files.writeString(Path.of("target", "perfil-nexo-traza.md"), md.toString(), StandardCharsets.UTF_8);
        System.out.println("PERFIL-NEXO TRAZA escrita en target/perfil-nexo-traza.md");
        assertTrue(md.length() > 0);
    }

    /** Vuelca el contexto que recibe el modelo para dos perfiles (datos sinteticos; sin llamar al modelo) para poder compararlos. */
    @Test
    void volcarContextoDeDosPerfiles() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int opcion : new int[] { 0, 1 }) {
            var req = recorrido(opcion, "Texto libre sintetico de prueba");
            var resumen = perfil.resumen(req);
            Map<String, com.incidesec.backend.riesgos.perfil.RecorridoPerfil.Respuesta> r = PerfilRiesgoService.convertir(req);
            sb.append("===== opcion ").append(opcion).append(" =====\n").append(PerfilNexoService.contexto(resumen.dimensiones().stream()
                    .map(d -> new ResumenPerfil.Dimension(d.dimension(), d.evaluable(), d.declarado())).toList(), r, resumen.orientaciones())).append('\n');
        }
        Files.writeString(Path.of("target", "perfil-contexto.txt"), sb.toString(), StandardCharsets.UTF_8);
        assertTrue(sb.length() > 0);
    }
}
