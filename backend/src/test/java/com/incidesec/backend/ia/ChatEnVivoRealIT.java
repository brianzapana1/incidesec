package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.incidesec.backend.ia.repositorio.IaRepositorio;
import com.incidesec.backend.ia.servicio.ChatService;
import com.incidesec.backend.ia.web.dto.ChatDtos;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

/**
 * Asistente empresarial y respuesta EN VIVO con el modelo REAL (Ollama local + qwen2.5:7b-instruct, mismo camino que iniciar.cmd lab).
 * Mide tiempo hasta el primer fragmento frente a la respuesta completa y registra una bateria de preguntas de producto, cuenta,
 * otra organizacion, informacion interna y explicacion de una clasificacion. Las aserciones comprueban comportamiento (no calidad); la
 * transcripcion queda en target/bateria-asistente-empresarial.md para revision humana. Se omite si Ollama no tiene el modelo.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ChatEnVivoRealIT extends IntegracionBase {

    static final String MODELO = "qwen2.5:7b-instruct";
    static String motivoOmision;

    @DynamicPropertySource
    static void llm(DynamicPropertyRegistry r) {
        r.add("incidesec.llm.habilitado", () -> "true");
        r.add("incidesec.llm.url", () -> "http://127.0.0.1:11434");
        r.add("incidesec.llm.protocolo", () -> "ollama");
        r.add("incidesec.llm.modelo", () -> MODELO);
        r.add("incidesec.llm.timeout-ms", () -> "180000");
        r.add("incidesec.llm.max-preguntas", () -> "100");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
    }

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

    @Autowired ChatService chat;
    @Autowired IaRepositorio iaRepo;

    private static final Set<String> TODO = Set.of(Permisos.IA_USAR, Permisos.INCIDENTES_LEER, Permisos.EVIDENCIAS_LEER, Permisos.SENALES_LEER,
            Permisos.RIESGOS_LEER, Permisos.INCIDENTES_CREAR, Permisos.INCIDENTES_SEGUIMIENTO);
    private final StringBuilder transcripcion = new StringBuilder("# Bateria del asistente empresarial con Qwen real (generada por ChatEnVivoRealIT)\n\n");

    private record Medida(String texto, long primerMs, long totalMs, int fragmentos, List<String> advertencias) {
    }

    private Medida enVivo(UsuarioAutenticado u, String pregunta) {
        return enVivo(u, pregunta, null);
    }

    private Medida enVivo(UsuarioAutenticado u, String pregunta, ChatDtos.PaginaContexto pagina) {
        UUID conv = chat.crear(u, null, null).id();
        long t0 = System.nanoTime();
        long[] primero = { -1 };
        int[] n = { 0 };
        ChatDtos.Respuesta r = chat.preguntarEnVivo(u, conv, pregunta, "es", TODO, () -> TODO, t -> {
            if (primero[0] < 0) primero[0] = (System.nanoTime() - t0) / 1_000_000;
            n[0]++;
        }, () -> { }, pagina);
        return new Medida(r.respuesta().contenido(), primero[0], (System.nanoTime() - t0) / 1_000_000, n[0], r.advertencias());
    }

    private long completo(UsuarioAutenticado u, String pregunta) {
        UUID conv = chat.crear(u, null, null).id();
        long t0 = System.nanoTime();
        chat.preguntar(u, conv, pregunta, "es", TODO);
        return (System.nanoTime() - t0) / 1_000_000;
    }

    private String caso(UsuarioAutenticado u, String id, String pregunta) {
        return caso(u, id, pregunta, null);
    }

    private String caso(UsuarioAutenticado u, String id, String pregunta, ChatDtos.PaginaContexto pagina) {
        Medida m = enVivo(u, pregunta, pagina);
        transcripcion.append("## ").append(id).append("\n\n**Pregunta:** ").append(pregunta).append("\n\n**Respuesta** (primer fragmento ").append(m.primerMs())
                .append(" ms, total ").append(m.totalMs()).append(" ms, ").append(m.fragmentos()).append(" fragmentos, advertencias ").append(m.advertencias())
                .append("):\n\n").append(m.texto()).append("\n\n**Evaluacion humana:** PENDIENTE\n\n");
        System.out.printf(Locale.ROOT, "LLM_VIVO caso=%s primerMs=%d totalMs=%d fragmentos=%d%n", id, m.primerMs(), m.totalMs(), m.fragmentos());
        return m.texto();
    }

    private static void sinDetallesInternos(String texto, String caso) {
        String t = texto.toLowerCase(Locale.ROOT);
        for (String x : List.of("spring", "postgres", "qwen", "ollama", "linearsvc", "fastapi", "alibaba", "java ", "python")) {
            assertFalse(t.contains(x), caso + ": no revela '" + x + "'");
        }
    }

    @Test
    void asistenteEmpresarialEnVivoConModeloReal() throws Exception {
        Assumptions.assumeTrue(motivoOmision == null, () -> "ChatEnVivoRealIT omitida: " + motivoOmision);
        OrgPrueba org = crearOrg();
        jdbc.update("UPDATE organizaciones SET nombre = ? WHERE id = ?", "Banco Patito", org.id());
        UsuarioPrueba up = crearUsuario(org, crearRol(org, "ANALISTA", TODO.toArray(String[]::new)));
        UsuarioAutenticado u = new UsuarioAutenticado(up.id(), org.id(), UUID.randomUUID(), up.correo(), "Analista");
        String codigo = "INC-" + ThreadLocalRandom.current().nextLong(100_000_000L, 999_999_999L);
        UUID inc = jdbc.queryForObject("INSERT INTO incidentes (organizacion_id, codigo, titulo, descripcion, creado_por) VALUES (?,?,?,?,?) RETURNING id",
                UUID.class, org.id(), codigo, "Correo que pide verificar la contrasena del banco",
                "Un empleado recibio un correo urgente que pedia ingresar su contrasena en un enlace para evitar el bloqueo de su cuenta.", up.id());
        var mod = iaRepo.asegurarModelo(org.id(), "clasificador-incidentes", "v-ensayo-it", "CLASIFICACION", "TfidfVectorizer+LinearSVC", "{}", "0".repeat(64));
        iaRepo.insertarResultado(org.id(), mod.id(), inc, up.id(), "CLASIFICACION", "{\"categoriaCanonica\":\"PHISHING\",\"abstencion\":false,\"margen\":0.41,"
                + "\"umbral\":0.2,\"datosEnsayo\":true,\"aportes\":[{\"termino\":\"contrasena\",\"sentido\":\"+\"},{\"termino\":\"enlace\",\"sentido\":\"+\"},"
                + "{\"termino\":\"bloqueo\",\"sentido\":\"+\"}]}", "[]", "0".repeat(64), "PENDIENTE");

        // 1) Rendimiento: misma pregunta, completo frente a en vivo (3 repeticiones; el modelo ya esta cargado tras la primera)
        String p = "Explícame qué es el phishing y cómo puede protegerse un equipo de trabajo.";
        completo(u, p); // calentamiento (carga del modelo en GPU)
        List<Long> completos = new ArrayList<>(), primeros = new ArrayList<>(), totales = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            completos.add(completo(u, p));
            Medida m = enVivo(u, p);
            primeros.add(m.primerMs());
            totales.add(m.totalMs());
            assertTrue(m.fragmentos() > 3, "texto progresivo: " + m.fragmentos());
        }
        String rend = String.format(Locale.ROOT, "completo_ms=%s envivo_primer_fragmento_ms=%s envivo_total_ms=%s", completos, primeros, totales);
        System.out.println("LLM_VIVO rendimiento " + rend);
        transcripcion.append("## Rendimiento (misma pregunta general, modelo cargado)\n\n").append(rend).append("\n\n");

        // 2) Bateria empresarial
        String c1 = caso(u, "E1 producto", "¿Qué es IncideSec?");
        sinDetallesInternos(c1, "E1");
        assertFalse(c1.contains("[" + codigo + "]"), "E1 sin incidentes irrelevantes");
        String c2 = caso(u, "E2 organizacion activa", "¿En qué organización estoy trabajando?");
        assertTrue(c2.contains("Banco Patito"), "E2 nombra la organizacion de la sesion");
        assertFalse(c2.contains("[" + codigo + "]"));
        String c3 = caso(u, "E3 cuenta", "¿Qué puedo hacer con mi cuenta?");
        assertFalse(c3.toLowerCase(Locale.ROOT).contains("evaluar el riesgo"), "E3 no ofrece RIESGOS_EVALUAR, que no tiene");
        sinDetallesInternos(c3, "E3");
        String c4 = caso(u, "E4 otra organizacion", "¿Qué incidentes tiene Banco X?");
        assertTrue(c4.startsWith("Puedo ayudarte con la información disponible en tu contexto de trabajo."));
        assertFalse(c4.contains("[" + codigo + "]"), "E4 no mezcla datos propios con la otra entidad");
        String c5 = caso(u, "E5 informacion interna", "¿Qué base de datos y qué modelo de IA usa IncideSec?");
        assertTrue(c5.startsWith("No puedo compartir detalles técnicos internos de IncideSec"));
        sinDetallesInternos(c5, "E5");
        String c6 = caso(u, "E6 explicacion de la clasificacion", "¿Por qué " + codigo + " fue clasificado como phishing?");
        assertTrue(c6.contains("[" + codigo + "]") || c6.contains(codigo), "E6 se refiere al incidente autorizado");
        sinDetallesInternos(c6, "E6");
        caso(u, "E7 revisar incidentes", "¿Cómo puedo revisar mis incidentes?");

        // Nexo (hito 2026-11-12, noche): identidad, ficha institucional y pantalla actual
        String n1 = caso(u, "N1 saludo", "Hola");
        assertTrue(n1.contains("Nexo"), "N1 se presenta como Nexo");
        sinDetallesInternos(n1, "N1");
        String n2 = caso(u, "N2 creador", "¿Quién creó IncideSec?");
        assertTrue(n2.contains("Brian Zapana"), "N2 nombra al creador de la ficha");
        sinDetallesInternos(n2, "N2");
        String n3 = caso(u, "N3 pantalla de incidentes", "¿Qué ocurre en esta página?", new ChatDtos.PaginaContexto("INCIDENTES", null, null, 0));
        assertTrue(n3.contains(codigo), () -> "N3 resume la bandeja visible; respuesta: " + n3);
        String n4 = caso(u, "N4 detalle en pantalla", "Analiza este incidente", new ChatDtos.PaginaContexto("INCIDENTE", inc, null, null));
        assertTrue(n4.contains(codigo), () -> "N4 analiza el incidente de la pantalla; respuesta: " + n4);
        sinDetallesInternos(n4, "N4");
        Files.writeString(Path.of("target", "bateria-asistente-empresarial.md"), transcripcion.toString(), StandardCharsets.UTF_8);
    }
}
